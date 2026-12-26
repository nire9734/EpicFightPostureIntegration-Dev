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
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

/** Client render-only support correction; never changes entity position or registered clips. */
final class ClientRuntimeContact {
    private static final boolean DISABLED=Boolean.getBoolean("efpi.disableRuntimeContact");
    private static final boolean DIAGNOSTICS=Boolean.getBoolean("efpi.runtimeDiagnostics")||Boolean.getBoolean("efpi.runtimeContactDiagnostics");
    private static final int MAX_TARGETS=128,MAX_SOURCES=32,MAX_VERTICES=4096,MAX_FRAME_WORK=65536;
    private static final int MAX_WORLD_CELLS=1024;
    private static final Map<AnimationClip,Optional<Source>> sources=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Geometry> meshes=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Armature> rejected=new IdentityHashMap<>();
    private static final Set<String> diagnosticGates=new HashSet<>();
    private static long tick=Long.MIN_VALUE;
    private static int work,builds;
    private static Level world;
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
    private record Source(List<RuntimeSupportCorrection.Candidate> candidates,RuntimeSupportCorrection.ClearanceCurve clearance,double height){}
    private record Geometry(Armature rig,Surface surface,String[] regions,double floor,
                            SkeletonFeatures.Basis rootBasis,double height){}
    private record Heights(Map<String,Double> regions,double minimum,double maxY,double minX,double maxX,double minZ,double maxZ){}
    static synchronized void clear(){sources.clear();meshes.clear();rejected.clear();diagnosticGates.clear();cells.clear();world=null;FRAME.remove();tick=Long.MIN_VALUE;work=builds=0;}
    static boolean enabled(){return !DISABLED;}
    /** Scope the actual EFPI-owned renderer including vanilla custom scale. The
     * difference of the incoming and final pose stack cancels the camera/base
     * transform. Nested rendering restores its parent. Nonzero external render
     * offsets are deliberately unsupported. */
    static void renderFrame(LivingEntityPatch<?> patch,Matrix4f base,float partial,Supplier<Vec3> offset,Runnable draw){
        Frame prior=FRAME.get();FRAME.remove();
        try{
            if(!DISABLED){
                var f=new Frame(patch,base,partial);FRAME.set(f);
                if(!Float.isFinite(partial)||partial<0||partial>1)f.rejection="INVALID_PARTIAL";
                else try{
                    var external=offset.get();
                    if(external!=null&&external.lengthSqr()<1e-8)f.eligible=true;
                    else f.rejection="EXTERNAL_RENDER_OFFSET";
                }catch(RuntimeException|LinkageError unavailable){f.rejection="RENDER_OFFSET_UNAVAILABLE";}
            }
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
        var footprint=RuntimeSupportCorrection.footprint(h.minX(),h.maxX(),h.minZ(),h.maxZ(),frame.plane(),h.maxY(),offset);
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
    private static Geometry geometry(SkinnedMesh mesh,Armature rig,SkeletonProfile profile,boolean source){
        var xyz=mesh.positions();var counts=mesh.affectingJointCounts();
        var joints=mesh.affectingJointIndices();var indices=mesh.affectingWeightIndices();var weights=mesh.weights();
        if(xyz.length%3!=0||counts.length!=xyz.length/3||counts.length==0||counts.length>MAX_VERTICES
                ||joints.length!=counts.length||indices.length!=counts.length)throw new IllegalArgumentException("mesh budget");
        var points=new ArrayList<Point>();String[] regions=new String[counts.length];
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
            var point=new Point("v"+i,p,ws);points.add(point);
            regions[i]=point.weights().entrySet().stream().sorted(Comparator
                    .<Map.Entry<String,Double>>comparingDouble(x->-x.getValue()).thenComparing(Map.Entry::getKey))
                    .findFirst().orElseThrow().getKey();
            floor=Math.min(floor,p.y());top=Math.max(top,p.y());
        }
        // EF's runtime mesh loader converts Blender Z-up to Minecraft Y-up.
        // Source bind floor must be near the canonical origin. Target bind floor
        // is not ground evidence; use the actual renderer/world frame instead.
        if((source?Math.abs(floor)>.15:Math.abs(floor)>12)||top-floor<.25||top-floor>12)throw new IllegalArgumentException("unverified bind floor: floor="+floor+" top="+top);
        var features=SkeletonFeatures.of(profile);
        var root=features.node(rig.rootJoint.getName());
        if(!features.geometryValid()||root==null||root.parent()!=null||!RetargetPlan.properUniform(root.localBasis()))
            throw new IllegalArgumentException("unsupported root basis");
        return new Geometry(rig,Surface.byDominantJoint(profile.fingerprint(),points),regions,floor,root.localBasis(),top-floor);
    }
    private static Heights heights(SkinnedMesh mesh,Geometry g,Pose pose,WorldFrame frame){
        var matrices=g.rig().getPoseAsTransformMatrix(pose,true);
        var result=new HashMap<String,Double>();double min=Double.POSITIVE_INFINITY,maxY=Double.NEGATIVE_INFINITY;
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
            result.merge(g.regions()[i],h,Math::min);
        }
        return new Heights(result,min,maxY,minX,maxX,minZ,maxZ);
    }
    static synchronized Pose apply(LivingEntityPatch<?> patch,Armature sourceRig,SkeletonProfile sourceProfile,
                                   PoseRetargeter.Clip channels,AnimationClip clip,Armature targetRig,
                                   SkeletonProfile targetProfile,SkinnedMesh mesh,float time,float partial,boolean paired,boolean pairedFit,Pose pose){
        if(DISABLED||pose==null||mesh==null||!Float.isFinite(time))return pose;
        var frame=ground(patch,partial);
        if(frame==null){
            var f=FRAME.get();
            gate(patch,targetProfile,time,f==null?"NO_RENDER_SCOPE":f.patch!=patch||Float.compare(f.partial,partial)!=0
                    ?"FRAME_IDENTITY_MISMATCH":f.relative==null?f.rejection:"GROUND_MOTION_UNVERIFIED",null);
            return pose;
        }
        if(channels.seconds()>20||Armatures.BIPED.isEmpty()||sourceRig!=Armatures.BIPED.get()||Meshes.BIPED.isEmpty())return pose;
        double clipWeight=GuardBreakVisualPlan.weight(time,clip.getClipTime());
        if(clipWeight==0)return pose;
        long now=patch.getOriginal().level().getGameTime();
        if(now!=tick||world!=patch.getOriginal().level()){tick=now;world=patch.getOriginal().level();work=builds=0;cells.clear();}
        var source=sources.get(clip);
        if(source==null){
            if(builds>=1)return pose;
            builds++;
            String sourceReason="SOURCE_ANALYSIS_UNAVAILABLE";
            try{
                var g=geometry(Meshes.BIPED.get(),sourceRig,sourceProfile,true);
                var options=new Options(new Plane(new SkeletonVec3(0,1,0),g.floor()),20,.035,.12,.20,.10,List.of());
                var result=SupportContactAnalyzer.analyzeRuntimeSource(sourceProfile,channels,g.surface(),options);
                var candidates=RuntimeSupportCorrection.candidates(result);
                sourceReason=result.status()+":"+result.reason();
                var clearance=RuntimeSupportCorrection.clearanceCurve(result);
                source=!result.analyzed()?Optional.empty():Optional.of(new Source(candidates,clearance,g.height()));
            }catch(RuntimeException|LinkageError failure){source=Optional.empty();sourceReason=failure.getClass().getSimpleName()+":"+failure.getMessage();}
            if(sources.size()>=MAX_SOURCES)sources.clear();
            sources.put(clip,source);
            if(DIAGNOSTICS)LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] source={} candidates={} sourceReason={} windows={}",
                    sourceProfile.fingerprint(),source.map(s->s.candidates().size()).orElse(0),sourceReason,
                     source.map(s->s.candidates().stream().limit(24).map(c->c.region()+":"+c.start()+"-"+c.end()).toList()).orElse(List.of()));
        }
        var active=source.map(s->s.candidates().stream().filter(c->c.weight(time)>0).toList()).orElse(List.of());
        String inactive=source.isEmpty()?"SOURCE_SUPPORT_NONE":active.isEmpty()?"SUPPORT_WINDOW_INACTIVE":null;
        double sourceMin=source.map(s->s.clearance().at(time)).orElse(Double.NaN);
        boolean envelopePossible=!pairedFit&&source.map(s->s.clearance().nearFloorWeight(time)>0).orElse(false);
        // In diagnostics only, measure a rejected pose once per half-second so
        // airborne-at-source vs wrong support-region cases can be separated.
        if(!envelopePossible&&inactive!=null&&(!DIAGNOSTICS||diagnosticGates.size()>=128
                ||diagnosticGates.contains(gateKey(patch,targetProfile,time,inactive))))return pose;
        var g=meshes.get(mesh);
        if(g==null||g.rig()!=targetRig){
            if(rejected.get(mesh)==targetRig)return pose;
            if(builds>=1)return pose;
            builds++;
            try{g=geometry(mesh,targetRig,targetProfile,false);}
            catch(RuntimeException|LinkageError failure){
                if(rejected.size()>=MAX_TARGETS)rejected.clear();
                rejected.put(mesh,targetRig);
                if(DIAGNOSTICS)LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] target={} result=NATIVE reason={}",
                        targetProfile.fingerprint(),failure.getMessage());
                return pose;
            }
            rejected.remove(mesh);
            if(meshes.size()>=MAX_TARGETS){meshes.clear();}
            meshes.put(mesh,g);
        }
        int cost=g.regions().length*2;
        if(work+cost>MAX_FRAME_WORK)return pose;
        work+=cost;
        var before=heights(mesh,g,pose,frame);
        double envelope=source.isEmpty()?0:RuntimeSupportCorrection.envelopeOffset(source.get().clearance(),time,source.get().height(),
                g.height()*frame.scale(),before.minimum(),pairedFit,clipWeight);
        if(inactive!=null&&Math.abs(envelope)<1e-5){gate(patch,targetProfile,time,inactive,before,sourceMin);return pose;}
        var root=pose.getJointTransformData().get(targetRig.rootJoint.getName());
        if(!EpicFightClipAdapter.plain(root)){gate(patch,targetProfile,time,"ROOT_TRANSFORM_UNSUPPORTED",before);return pose;}
        boolean envelopeUsed=Math.abs(envelope)>=1e-5;
        double offset=envelopeUsed?envelope:RuntimeSupportCorrection.worldOffset(active,time,before.regions(),before.minimum(),
                g.height()*frame.scale(),pairedFit,clipWeight);
        if(!flat(world,frame,before,offset)){
            gate(patch,targetProfile,time,"FLAT_FOOTPRINT_UNVERIFIED",before);return pose;
        }
        if(Math.abs(offset)<1e-5){
            gate(patch,targetProfile,time,"WORLD_SUPPORT_NO_FIT",before,sourceMin);return pose;
        }
        var local=g.rootBasis().inverseTransform(new SkeletonFeatures.Vec(0,offset/frame.scale(),0));
        var p=root.translation();var q=root.rotation();var s=root.scale();
        var out=new Pose();out.getJointTransformData().putAll(pose.getJointTransformData());
        out.getJointTransformData().put(targetRig.rootJoint.getName(),JointTransform.fromPrimitives(
                (float)(p.x+local.x()),(float)(p.y+local.y()),(float)(p.z+local.z()),
                q.x(),q.y(),q.z(),q.w(),s.x,s.y,s.z));
        // Native FK and native skinning must agree with the intended scalar shift.
        var after=heights(mesh,g,out,frame);
        if(Math.abs(after.minimum()-before.minimum()-offset)>.002
                ||Math.abs(after.minX()-before.minX())>.002||Math.abs(after.maxX()-before.maxX())>.002
                ||Math.abs(after.minZ()-before.minZ())>.002||Math.abs(after.maxZ()-before.maxZ())>.002){
            gate(patch,targetProfile,time,"WORLD_SHIFT_MISMATCH",before);return pose;
        }
        if(offset<0&&after.minimum()<-.002){gate(patch,targetProfile,time,"WORLD_SHIFT_PENETRATION",before);return pose;}
        for(var entry:before.regions().entrySet()){
            var h=after.regions().get(entry.getKey());
            if(h==null||Math.abs(h-entry.getValue()-offset)>.002){gate(patch,targetProfile,time,"WORLD_REGION_SHIFT_MISMATCH",before);return pose;}
        }
        if(DIAGNOSTICS&&diagnosticGates.size()<128&&diagnosticGates.add(patch.getOriginal().getUUID()+"|WORLD_DRAW|"+paired+"|"+targetProfile.fingerprint()+"|"+(int)(time*2)))LogUtils.getLogger().info(
                "[EFPI-RUNTIME-CONTACT] draw confirmed WORLD_SUPPORT entity={} entityId={} paired={} time={} offset={} mode={} sourceMin={} support={} beforeMin={} afterMin={} plane={} renderScale={}",
                patch.getOriginal().getType(),patch.getOriginal().getId(),paired,time,offset,envelopeUsed?"SOURCE_CLEARANCE":"STATIONARY_SUPPORT",sourceMin,active.stream().map(RuntimeSupportCorrection.Candidate::region).toList(),
                before.minimum(),after.minimum(),frame.plane(),frame.scale());
        return out;
    }
    private static String gateKey(LivingEntityPatch<?> patch,SkeletonProfile profile,float time,String reason){
        return patch.getOriginal().getUUID()+"|"+reason+"|"+profile.fingerprint()+"|"+(int)(time*2);
    }
    private static void gate(LivingEntityPatch<?> patch,SkeletonProfile profile,float time,String reason,Heights heights){
        gate(patch,profile,time,reason,heights,Double.NaN);
    }
    private static void gate(LivingEntityPatch<?> patch,SkeletonProfile profile,float time,String reason,Heights heights,double sourceMin){
        if(!DIAGNOSTICS||diagnosticGates.size()>=128)return;
        var e=patch.getOriginal();
        String key=gateKey(patch,profile,time,reason);
        if(diagnosticGates.add(key))LogUtils.getLogger().info(
                "[EFPI-RUNTIME-CONTACT] result=NATIVE reason={} entity={} entityId={} time={} onGround={} y={} minimum={} sourceMin={} regions={}",
                reason,e.getType(),e.getId(),time,e.onGround(),e.getY(),heights==null?"unknown":heights.minimum(),sourceMin,
                heights==null?Map.of():heights.regions());
    }
    private ClientRuntimeContact(){}
}
