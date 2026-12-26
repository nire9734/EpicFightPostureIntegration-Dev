package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import java.util.function.Supplier;
import yesman.epicfight.api.animation.*;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.util.*;

/** Client render-only support correction; never changes entity position or registered clips. */
final class ClientRuntimeContact {
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.runtimeDiagnostics");
    private static final int MAX_TARGETS=128,MAX_VERTICES=4096,MAX_FRAME_WORK=65536;
    private static final int MAX_WORLD_CELLS=1024;
    private static final Map<SkinnedMesh,Geometry> meshes=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Armature> rejected=new IdentityHashMap<>();
    private static final Set<String> diagnosticGates=new HashSet<>(), temporalDiagnostics=new HashSet<>();
    private static long tick=Long.MIN_VALUE;
    private static int work,builds;
    private static Level world;
    private record MinimumHistory(AnimationClip clip,Geometry geometry,SkinnedMesh mesh,boolean paired,float time,long seen,double offset){}
    private static final Map<LivingEntityPatch<?>,MinimumHistory> minimumHistories=new IdentityHashMap<>();
    private record Cell(BlockPos pos,boolean floor){}
    private static final Map<Cell,Boolean> cells=new HashMap<>();
    private static final ThreadLocal<Frame> FRAME=new ThreadLocal<>();
    private static final class Frame {
        final LivingEntityPatch<?> patch; final Matrix4f base; final float partial;
        Matrix4f relative;
        String rejection="FRAME_NOT_CAPTURED";
        boolean eligible;
        Frame(LivingEntityPatch<?> patch,Matrix4f base,float partial){this.patch=patch;this.base=new Matrix4f(base);this.partial=partial;}
    }
    private record WorldFrame(Matrix4f model,Vec3 origin,double plane,double scale){}
    private record Geometry(Armature rig,String[] regions,SkeletonFeatures.Basis rootBasis,boolean[] supportWithoutArms,int excludedArmVertices){}
    private record Heights(double minimum,double maxY,double minX,double maxX,double minZ,double maxZ,double[] vertices){}
    static synchronized void clear(){meshes.clear();rejected.clear();minimumHistories.clear();diagnosticGates.clear();temporalDiagnostics.clear();cells.clear();world=null;FRAME.remove();tick=Long.MIN_VALUE;work=builds=0;}
    /** Scope the actual EFPI-owned renderer including vanilla custom scale. The
     * difference of the incoming and final pose stack cancels the camera/base
     * transform. Nested rendering restores its parent. Nonzero external render
     * offsets are deliberately unsupported. */
    static void renderFrame(LivingEntityPatch<?> patch,Matrix4f base,float partial,Supplier<Vec3> offset,Runnable draw){
        Frame prior=FRAME.get();FRAME.remove();
        try{
            var f=new Frame(patch,base,partial);FRAME.set(f);
            if(!Float.isFinite(partial)||partial<0||partial>1)f.rejection="INVALID_PARTIAL";
            else try{
                    var external=offset.get();
                    if(external!=null&&external.lengthSqr()<1e-8)f.eligible=true;
                    else f.rejection="EXTERNAL_RENDER_OFFSET";
            }catch(RuntimeException|LinkageError unavailable){f.rejection="RENDER_OFFSET_UNAVAILABLE";}
            draw.run();
        }finally{if(prior==null)FRAME.remove();else FRAME.set(prior);}
    }
    static void captureFrame(LivingEntityPatch<?> patch,Matrix4f actual,float partial){
        Frame f=FRAME.get();
        if(f==null||!f.eligible)return;
        f.relative=null;
        if(f.patch!=patch||Float.compare(f.partial,partial)!=0){f.rejection="FRAME_IDENTITY_MISMATCH";return;}
        try{
            f.relative=uprightRelative(f.base,actual);
            f.rejection=f.relative==null?"FRAME_MATRIX_UNSUPPORTED":"VERIFIED";
        }catch(RuntimeException|LinkageError unavailable){f.rejection="FRAME_MATRIX_UNAVAILABLE";}
    }
    /** Pure frame math, also tested for translated/rotated camera base and
     * source renderer scale. A tilted or degenerate body is not authorized. */
    static Matrix4f uprightRelative(Matrix4f base,Matrix4f actual){
        var m=new Matrix4f(base).invert().mul(actual);
        if(!Float.isFinite(m.determinant())||Math.abs(m.determinant())<1e-6
                ||!Float.isFinite(m.m11())||m.m11()<.125f||m.m11()>8
                ||Math.abs(m.m01())>1e-4||Math.abs(m.m21())>1e-4
                ||Math.abs(m.m10())>1e-4||Math.abs(m.m12())>1e-4
                ||Math.abs(m.m03())>1e-4||Math.abs(m.m13())>1e-4||Math.abs(m.m23())>1e-4
                ||Math.abs(m.m33()-1)>1e-4
                ||!Float.isFinite(m.m30())||!Float.isFinite(m.m31())||!Float.isFinite(m.m32()))return null;
        return m;
    }
    private static WorldFrame ground(LivingEntityPatch<?> patch,float partial){
        Frame f=FRAME.get();
        if(f==null||f.patch!=patch||f.relative==null||Float.compare(f.partial,partial)!=0)return null;
        var e=patch.getOriginal();
        if(e.isBaby()||e.isPassenger()||e.isInWater()||e.isInLava()||e.isNoGravity()
                ||Math.abs(e.getDeltaMovement().y)>.10||Math.abs(e.getY()-e.yOld)>.05)return null;
        var origin=new Vec3(e.xOld+(e.getX()-e.xOld)*partial,e.yOld+(e.getY()-e.yOld)*partial,e.zOld+(e.getZ()-e.zOld)*partial);
        double plane=Math.rint(origin.y);
        if(!Double.isFinite(origin.x)||!Double.isFinite(origin.y)||!Double.isFinite(origin.z)
                ||Math.abs(origin.y-plane)>.04)return null;
        return new WorldFrame(f.relative,origin,plane,f.relative.m11());
    }
    // Full-block support and empty space over the complete projected footprint,
    // not merely the block under the entity. Never force-load a chunk.
    private static boolean flat(Level level,WorldFrame frame,Heights h,double offset){
        var footprint=RuntimeMinimumContact.footprint(h.minX(),h.maxX(),h.minZ(),h.maxZ(),frame.plane(),h.maxY(),offset);
        if(footprint.isEmpty())return false;
        var f=footprint.get();
        for(int x=f.x0();x<=f.x1();x++)for(int z=f.z0();z<=f.z1();z++){
            if(!cell(level,new BlockPos(x,f.floor(),z),true))return false;
            for(int y=f.floor()+1;y<=f.high();y++)if(!cell(level,new BlockPos(x,y,z),false))return false;
        }
        return true;
    }
    private static boolean cell(Level level,BlockPos pos,boolean floor){
        var key=new Cell(pos,floor);
        var cached=cells.get(key);
        if(cached!=null)return cached;
        if(cells.size()>=MAX_WORLD_CELLS||!level.hasChunkAt(pos))return false;
        var state=level.getBlockState(pos);
        boolean pass=state.getFluidState().isEmpty()&&(floor?state.isCollisionShapeFullBlock(level,pos)
                :state.getCollisionShape(level,pos).isEmpty());
        cells.put(key,pass);return pass;
    }
    private static Geometry geometry(SkinnedMesh mesh,Armature rig,SkeletonProfile profile){
        var xyz=mesh.positions();var counts=mesh.affectingJointCounts();
        var joints=mesh.affectingJointIndices();var indices=mesh.affectingWeightIndices();var weights=mesh.weights();
        if(xyz.length%3!=0||counts.length!=xyz.length/3||counts.length==0||counts.length>MAX_VERTICES
                ||joints.length!=counts.length||indices.length!=counts.length)throw new IllegalArgumentException("mesh budget");
        String[] regions=new String[counts.length];
        var armJoints=RuntimeMinimumContact.armJoints(profile);
        boolean[] supportWithoutArms=new boolean[counts.length];int excludedArmVertices=0;
        double floor=Double.POSITIVE_INFINITY,top=Double.NEGATIVE_INFINITY;
        for(int i=0;i<counts.length;i++){
            if(counts[i]<1||counts[i]>8||joints[i].length<counts[i]||indices[i].length<counts[i])
                throw new IllegalArgumentException("invalid influences");
            Map<String,Double> ws=new TreeMap<>();
            for(int k=0;k<counts[i];k++){
                var joint=rig.searchJointById(joints[i][k]);double w=weights[indices[i][k]];
                if(joint==null||!Double.isFinite(w)||w<0)throw new IllegalArgumentException("invalid influence");
                if(w>0)ws.merge(joint.getName(),w,Double::sum);
            }
            var p=new SkeletonVec3(xyz[3*i],xyz[3*i+1],xyz[3*i+2]);
            if(!Float.isFinite(p.x())||!Float.isFinite(p.y())||!Float.isFinite(p.z()))throw new IllegalArgumentException("invalid point");
            double total=ws.values().stream().mapToDouble(Double::doubleValue).sum();
            if(!Double.isFinite(total)||Math.abs(total-1)>.005||Math.abs(p.x())>32||Math.abs(p.y())>32||Math.abs(p.z())>32)
                throw new IllegalArgumentException("invalid or unnormalized vertex");
            supportWithoutArms[i]=!RuntimeMinimumContact.armDominated(ws,armJoints);
            if(!supportWithoutArms[i])excludedArmVertices++;
            regions[i]=ws.entrySet().stream().sorted(Comparator
                    .<Map.Entry<String,Double>>comparingDouble(x->-x.getValue()).thenComparing(Map.Entry::getKey))
                    .findFirst().orElseThrow().getKey();
            floor=Math.min(floor,p.y());top=Math.max(top,p.y());
        }
        // EF's runtime mesh loader converts Blender Z-up to Minecraft Y-up.
        // Target bind floor is not ground evidence; use the actual renderer/world frame instead.
        if(Math.abs(floor)>12||top-floor<.25||top-floor>12)throw new IllegalArgumentException("unverified bind floor: floor="+floor+" top="+top);
        var features=SkeletonFeatures.of(profile);
        var root=features.node(rig.rootJoint.getName());
        if(!features.geometryValid()||root==null||root.parent()!=null||!RetargetPlan.properUniform(root.localBasis()))
            throw new IllegalArgumentException("unsupported root basis");
        for(String name:regions)if(features.node(name)==null)throw new IllegalArgumentException("unknown influence");
        return new Geometry(rig,regions,root.localBasis(),supportWithoutArms,excludedArmVertices);
    }
    private static Heights heights(SkinnedMesh mesh,Geometry g,Pose pose,WorldFrame frame){
        var matrices=g.rig().getPoseAsTransformMatrix(pose,true);
        double[] vertices=new double[g.regions().length];
        double min=Double.POSITIVE_INFINITY,maxY=Double.NEGATIVE_INFINITY;
        double minX=Double.POSITIVE_INFINITY,maxX=Double.NEGATIVE_INFINITY,minZ=Double.POSITIVE_INFINITY,maxZ=Double.NEGATIVE_INFINITY;
        var v=new Vector4f();var p=new Vector3f();
        for(int i=0;i<g.regions().length;i++){
            mesh.getVertexPosition(i,v,matrices);
            p.set(v.x,v.y,v.z);frame.model().transformPosition(p);
            if(!Float.isFinite(p.x)||!Float.isFinite(p.y)||!Float.isFinite(p.z)
                    ||Math.abs(p.x)>32||Math.abs(p.y)>32||Math.abs(p.z)>32)throw new IllegalArgumentException("invalid posed vertex");
            double x=frame.origin().x+p.x,y=frame.origin().y+p.y,z=frame.origin().z+p.z;
            double h=y-frame.plane();min=Math.min(min,h);maxY=Math.max(maxY,y);
            minX=Math.min(minX,x);maxX=Math.max(maxX,x);minZ=Math.min(minZ,z);maxZ=Math.max(maxZ,z);
            vertices[i]=h;
        }
        return new Heights(min,maxY,minX,maxX,minZ,maxZ,vertices);
    }
    static synchronized Pose apply(LivingEntityPatch<?> patch,Armature sourceRig,SkeletonProfile sourceProfile,
                                   PoseRetargeter.Clip channels,AnimationClip clip,Armature targetRig,
                                   SkeletonProfile targetProfile,SkinnedMesh mesh,float time,float partial,boolean paired,Pose pose){
        if(pose==null||mesh==null||!Float.isFinite(time)){minimumHistories.remove(patch);return pose;}
        var frame=ground(patch,partial);
        if(frame==null){
            var f=FRAME.get();
            gate(patch,targetProfile,time,f==null?"NO_RENDER_SCOPE":f.patch!=patch||Float.compare(f.partial,partial)!=0
                    ?"FRAME_IDENTITY_MISMATCH":f.relative==null?f.rejection:"GROUND_MOTION_UNVERIFIED",null);
            minimumHistories.remove(patch);return pose;
        }
        if(channels.seconds()>20||(paired&&(Armatures.BIPED.isEmpty()||sourceRig!=Armatures.BIPED.get()||Meshes.BIPED.isEmpty()))){minimumHistories.remove(patch);return pose;}
        if(sourceProfile.fingerprint().equals(targetProfile.fingerprint())||time<0||time>clip.getClipTime()){
            minimumHistories.remove(patch);return pose;
        }
        long now=patch.getOriginal().level().getGameTime();
        if(world!=patch.getOriginal().level()||now<tick){minimumHistories.clear();}
        if(now!=tick||world!=patch.getOriginal().level()){tick=now;world=patch.getOriginal().level();work=builds=0;cells.clear();
            minimumHistories.values().removeIf(h->now-h.seen()>3);}
        var g=targetGeometry(patch,targetRig,targetProfile,mesh);
        if(g==null){minimumHistories.remove(patch);return pose;}
        int cost=g.regions().length*2;
        if(work+cost>MAX_FRAME_WORK){minimumHistories.remove(patch);gate(patch,targetProfile,time,"MINIMUM_BUDGET",null);return pose;}
        work+=cost;
        var before=heights(mesh,g,pose,frame);
        return minimumPose(patch,targetProfile,g,mesh,pose,frame,before,time,paired,clip,now);
    }
    private static Geometry targetGeometry(LivingEntityPatch<?> patch,Armature targetRig,SkeletonProfile targetProfile,SkinnedMesh mesh){
        var g=meshes.get(mesh);
        if(g==null||g.rig()!=targetRig){
            if(rejected.get(mesh)==targetRig){return null;}
            if(builds>=1){return null;}
            builds++;
            try{g=geometry(mesh,targetRig,targetProfile);}
            catch(RuntimeException|LinkageError failure){
                if(rejected.size()>=MAX_TARGETS)rejected.clear();
                rejected.put(mesh,targetRig);
                if(DIAGNOSTICS)LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] target={} result=NATIVE reason={}",
                        targetProfile.fingerprint(),failure.getMessage());
                return null;
            }
            rejected.remove(mesh);
            if(meshes.size()>=MAX_TARGETS){meshes.clear();}
            meshes.put(mesh,g);
        }
        return g;
    }
    /** Translate the rendered body along world Y. Approaches the minimum-height target gradually. */
    private static Pose minimumPose(LivingEntityPatch<?> patch,SkeletonProfile profile,Geometry g,SkinnedMesh mesh,
                                    Pose pose,WorldFrame frame,Heights before,float time,boolean paired,AnimationClip clip,long now){
        boolean[] support=g.supportWithoutArms();
        int lowest=RuntimeMinimumContact.lowestIndex(before.vertices(),support);
        if(lowest<0){gate(patch,profile,time,"MINIMUM_NO_SUPPORT_VERTICES",before);minimumHistories.remove(patch);return pose;}
        double supportBefore=before.vertices()[lowest];
        var shift=RuntimeMinimumContact.offset(supportBefore);
        if(shift.isEmpty()){gate(patch,profile,time,"MINIMUM_OFFSET_UNSUPPORTED",before);minimumHistories.remove(patch);return pose;}
        double desired=shift.getAsDouble(),offset=desired,previous=0,dt=0;
        {
            var h=minimumHistories.get(patch);
            if(h!=null&&h.clip()==clip&&h.geometry()==g&&h.mesh()==mesh&&h.paired()==paired
                    &&RuntimeMinimumContact.continuous(h.time(),time)){
                previous=h.offset();dt=time-h.time();
            }
            if(h==null&&minimumHistories.size()>=MAX_TARGETS){gate(patch,profile,time,"MINIMUM_HISTORY_BUDGET",before);minimumHistories.remove(patch);return pose;}
            offset=RuntimeMinimumContact.smooth(previous,desired,dt,clip.getClipTime()-time);
        }
        if(!flat(world,frame,before,offset)){gate(patch,profile,time,"MINIMUM_FOOTPRINT_UNVERIFIED",before);minimumHistories.remove(patch);return pose;}
        var root=pose.getJointTransformData().get(g.rig().rootJoint.getName());
        if(!EpicFightClipAdapter.plain(root)||!positiveScale(root)){
            gate(patch,profile,time,"MINIMUM_ROOT_UNSUPPORTED",before);minimumHistories.remove(patch);return pose;
        }
        var local=g.rootBasis().inverseTransform(new SkeletonFeatures.Vec(0,offset/frame.scale(),0));
        var p=root.translation();var q=root.rotation();var s=root.scale();
        var out=new Pose();out.getJointTransformData().putAll(pose.getJointTransformData());
        out.getJointTransformData().put(g.rig().rootJoint.getName(),JointTransform.fromPrimitives(
                (float)(p.x+local.x()),(float)(p.y+local.y()),(float)(p.z+local.z()),
                q.x(),q.y(),q.z(),q.w(),s.x,s.y,s.z));
        var after=heights(mesh,g,out,frame);
        if(!RuntimeMinimumContact.validUniformShift(before.vertices(),after.vertices(),offset,support)
                ||Math.abs(after.minX()-before.minX())>.002||Math.abs(after.maxX()-before.maxX())>.002
                ||Math.abs(after.minZ()-before.minZ())>.002||Math.abs(after.maxZ()-before.maxZ())>.002
                ||!flat(world,frame,after,0)){
            gate(patch,profile,time,"MINIMUM_SHIFT_UNVERIFIED",before);minimumHistories.remove(patch);return pose;
        }
        minimumHistories.put(patch,new MinimumHistory(clip,g,mesh,paired,time,now,offset));
        if(DIAGNOSTICS&&temporalDiagnostics.size()<128&&temporalDiagnostics.add(gateKey(patch,profile,time,"MINIMUM_DRAW")))
            LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] draw confirmed MESH_MINIMUM entity={} entityId={} paired={} time={} mode={} targetOffset={} previousOffset={} offset={} dt={} beforeMin={} afterMin={} allBeforeMin={} allAfterMin={} excludedArmVertices={} lowestRegion={} plane={}",
                    patch.getOriginal().getType(),patch.getOriginal().getId(),paired,time,"WITHOUT_ARMS_SMOOTH",desired,previous,offset,dt,
                    supportBefore,after.vertices()[RuntimeMinimumContact.lowestIndex(after.vertices(),support)],before.minimum(),after.minimum(),
                    g.excludedArmVertices(),g.regions()[lowest],frame.plane());
        return out;
    }
    private static boolean positiveScale(JointTransform t){
        var s=t.scale();return s.x>=.125f&&s.y>=.125f&&s.z>=.125f&&s.x<=8&&s.y<=8&&s.z<=8;
    }
    private static String gateKey(LivingEntityPatch<?> patch,SkeletonProfile profile,float time,String reason){
        return patch.getOriginal().getUUID()+"|"+reason+"|"+profile.fingerprint();
    }
    private static void gate(LivingEntityPatch<?> patch,SkeletonProfile profile,float time,String reason,Heights heights){
        if(!DIAGNOSTICS||diagnosticGates.size()>=128)return;
        var e=patch.getOriginal();
        String key=gateKey(patch,profile,time,reason);
        if(diagnosticGates.add(key))LogUtils.getLogger().info(
                "[EFPI-RUNTIME-CONTACT] result=CANDIDATE_NATIVE reason={} entity={} entityId={} time={} onGround={} y={} minimum={}",
                reason,e.getType(),e.getId(),time,e.onGround(),e.getY(),heights==null?"unknown":heights.minimum());
    }
    private ClientRuntimeContact(){}
}
