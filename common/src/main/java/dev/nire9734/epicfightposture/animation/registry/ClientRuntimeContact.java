package dev.nire9734.epicfightposture.animation.registry;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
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
    private static final int MAX_WORLD_CELLS=1024,MAX_IK_WORK=160000;
    private static final boolean IK_DISABLED=Boolean.getBoolean("efpi.disableRuntimeFullBodyIk");
    // Default smooth minimum contact; explicit raw/all/IK modes remain for comparison.
    private static final String CONTACT_MODE=System.getProperty("efpi.runtimeContactMode","minimum");
    private static final boolean MINIMUM_ALL="minimum-all".equalsIgnoreCase(CONTACT_MODE);
    private static final boolean MINIMUM_SMOOTH="minimum".equalsIgnoreCase(CONTACT_MODE);
    private static final boolean MINIMUM_MODE=MINIMUM_SMOOTH||MINIMUM_ALL||"minimum-raw".equalsIgnoreCase(CONTACT_MODE);
    private static final Map<AnimationClip,Optional<Source>> sources=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Geometry> meshes=new IdentityHashMap<>();
    private static final Map<SkinnedMesh,Armature> rejected=new IdentityHashMap<>();
    private static final Set<String> diagnosticGates=new HashSet<>(), temporalDiagnostics=new HashSet<>();
    private static long tick=Long.MIN_VALUE;
    private static int work,builds,ikWork;
    private static Level world;
    private static final Map<LivingEntityPatch<?>,History> histories=new IdentityHashMap<>();
    private record MinimumHistory(AnimationClip clip,Geometry geometry,SkinnedMesh mesh,boolean paired,float time,long seen,double offset){}
    private static final Map<LivingEntityPatch<?>,MinimumHistory> minimumHistories=new IdentityHashMap<>();
    private static final class History {
        final AnimationClip clip; final Geometry geometry; final SkinnedMesh mesh; final boolean paired;
        float time; long tick=Long.MIN_VALUE; long seen;
        Map<String,RuntimeContactContinuity.Delta> desired=Map.of(), applied=Map.of();
        History(AnimationClip clip,Geometry geometry,SkinnedMesh mesh,boolean paired,float time,long seen){
            this.clip=clip;this.geometry=geometry;this.mesh=mesh;this.paired=paired;this.time=time;this.seen=seen;
        }
    }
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
    private record Source(List<RuntimeSupportCorrection.Candidate> candidates,RuntimeSupportCorrection.ClearanceCurve clearance,
                          Map<String,RuntimeSupportCorrection.ClearanceCurve> regional,SkeletonFeatures features,double height){}
    private record Geometry(Armature rig,Surface surface,String[] regions,double floor,
                            SkeletonFeatures.Basis rootBasis,double height,SkeletonFeatures features,List<String> ikJoints,boolean[] supportWithoutArms,int excludedArmVertices){}
    private record Heights(Map<String,Double> regions,double minimum,double maxY,double minX,double maxX,double minZ,double maxZ,
                           Map<String,Integer> lowest,double[] vertices){}
    static synchronized void clear(){sources.clear();meshes.clear();rejected.clear();histories.clear();minimumHistories.clear();diagnosticGates.clear();temporalDiagnostics.clear();cells.clear();world=null;FRAME.remove();tick=Long.MIN_VALUE;work=builds=ikWork=0;}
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
            var point=new Point("v"+i,p,ws);points.add(point);
            supportWithoutArms[i]=!RuntimeMinimumContact.armDominated(point.weights(),armJoints);
            if(!supportWithoutArms[i])excludedArmVertices++;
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
        var jointSet=new TreeSet<String>();
        for(var point:points)for(String name:point.weights().keySet()){
            String joint=name;
            while(joint!=null&&jointSet.add(joint))joint=features.node(joint).parent();
        }
        return new Geometry(rig,Surface.byDominantJoint(profile.fingerprint(),points),regions,floor,root.localBasis(),top-floor,
                features,List.copyOf(jointSet),supportWithoutArms,excludedArmVertices);
    }
    private static Heights heights(SkinnedMesh mesh,Geometry g,Pose pose,WorldFrame frame){
        var matrices=g.rig().getPoseAsTransformMatrix(pose,true);
        var result=new HashMap<String,Double>();var lowest=new HashMap<String,Integer>();double[] vertices=new double[g.regions().length];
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
            String region=g.regions()[i];
            if(!result.containsKey(region)||h<result.get(region)){result.put(region,h);lowest.put(region,i);}
        }
        return new Heights(result,min,maxY,minX,maxX,minZ,maxZ,lowest,vertices);
    }
    static synchronized Pose apply(LivingEntityPatch<?> patch,Armature sourceRig,SkeletonProfile sourceProfile,
                                   PoseRetargeter.Clip channels,AnimationClip clip,Armature targetRig,
                                   SkeletonProfile targetProfile,SkinnedMesh mesh,float time,float partial,boolean paired,boolean pairedFit,Pose pose){
        if(DISABLED||pose==null||mesh==null||!Float.isFinite(time)){histories.remove(patch);minimumHistories.remove(patch);return pose;}
        var frame=ground(patch,partial);
        if(frame==null){
            var f=FRAME.get();
            gate(patch,targetProfile,time,f==null?"NO_RENDER_SCOPE":f.patch!=patch||Float.compare(f.partial,partial)!=0
                    ?"FRAME_IDENTITY_MISMATCH":f.relative==null?f.rejection:"GROUND_MOTION_UNVERIFIED",null);
            histories.remove(patch);minimumHistories.remove(patch);return pose;
        }
        if(channels.seconds()>20||Armatures.BIPED.isEmpty()||sourceRig!=Armatures.BIPED.get()||Meshes.BIPED.isEmpty()){histories.remove(patch);minimumHistories.remove(patch);return pose;}
        boolean minimumMode=MINIMUM_MODE&&!pairedFit&&!sourceProfile.fingerprint().equals(targetProfile.fingerprint());
        double clipWeight=GuardBreakVisualPlan.weight(time,clip.getClipTime());
        if(minimumMode?time<0||time>clip.getClipTime():clipWeight==0){histories.remove(patch);minimumHistories.remove(patch);return pose;}
        long now=patch.getOriginal().level().getGameTime();
        if(world!=patch.getOriginal().level()||now<tick){histories.clear();minimumHistories.clear();}
        if(now!=tick||world!=patch.getOriginal().level()){tick=now;world=patch.getOriginal().level();work=builds=ikWork=0;cells.clear();
            histories.values().removeIf(h->now-h.seen>3);minimumHistories.values().removeIf(h->now-h.seen()>3);}
        if(minimumMode){
            histories.remove(patch);
            var g=targetGeometry(patch,targetRig,targetProfile,mesh);
            if(g==null){minimumHistories.remove(patch);return pose;}
            int cost=g.regions().length*2;
            if(work+cost>MAX_FRAME_WORK){minimumHistories.remove(patch);gate(patch,targetProfile,time,"MINIMUM_BUDGET",null);return pose;}
            work+=cost;
            var before=heights(mesh,g,pose,frame);
            return minimumPose(patch,targetProfile,g,mesh,pose,frame,before,time,paired,clip,now);
        }
        minimumHistories.remove(patch);
        boolean temporal=!IK_DISABLED&&!pairedFit&&!sourceProfile.fingerprint().equals(targetProfile.fingerprint());
        if(!temporal)histories.remove(patch);
        var prior=histories.get(patch);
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
                source=!result.analyzed()?Optional.empty():Optional.of(new Source(candidates,clearance,regionalCurves(result),g.features(),g.height()));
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
        boolean ikPossible=!IK_DISABLED&&!pairedFit&&source.map(s->s.regional().values().stream().anyMatch(curve->curve.nearFloorWeight(time)>0)).orElse(false)
                &&!sourceProfile.fingerprint().equals(targetProfile.fingerprint());
        // In diagnostics only, measure a rejected pose once per half-second so
        // airborne-at-source vs wrong support-region cases can be separated.
        if(prior==null&&!ikPossible&&!envelopePossible&&inactive!=null&&(!DIAGNOSTICS||diagnosticGates.size()>=128
                ||diagnosticGates.contains(gateKey(patch,targetProfile,time,inactive))))return pose;
        var g=targetGeometry(patch,targetRig,targetProfile,mesh);
        if(g==null)return pose;
        int cost=g.regions().length*2;
        if(work+cost>MAX_FRAME_WORK){histories.remove(patch);gate(patch,targetProfile,time,"TEMPORAL_BASE_BUDGET",null);return pose;}
        work+=cost;
        var before=heights(mesh,g,pose,frame);
        if(!temporal)return candidate(patch,targetProfile,source,g,mesh,pose,frame,before,time,clipWeight,paired,pairedFit,active,inactive,sourceMin,ikPossible);
        History h=prior;
        if(h==null||h.clip!=clip||h.geometry!=g||h.mesh!=mesh||h.paired!=paired
                ||!RuntimeContactContinuity.continuous(h.time,time)){
            if(histories.size()>=MAX_TARGETS&&!histories.containsKey(patch))return pose;
            h=new History(clip,g,mesh,paired,time,now);histories.put(patch,h);
        }
        double dt=Math.max(0,time-h.time);h.time=time;h.seen=now;
        // Recompute at most once per world tick; validate every final rendered pose.
        if(h.tick!=now){
            h.tick=now;
            var raw=candidate(patch,targetProfile,source,g,mesh,pose,frame,before,time,clipWeight,paired,pairedFit,active,inactive,sourceMin,ikPossible);
            h.desired=correction(g,pose,raw);
        }
        var desired=RuntimeContactContinuity.advance(h.applied,h.desired,dt);
        if(desired.isEmpty()){h.applied=Map.of();return pose;}
        if(!flat(world,frame,before,0)){histories.remove(patch);gate(patch,targetProfile,time,"TEMPORAL_FOOTPRINT_UNVERIFIED",before);return pose;}
        // Never reuse a prior pose without testing it against the current mesh.
        for(int trial=0;trial<5;trial++){
            double weight=trial==0?1:trial==1?-1:Math.pow(.5,trial-1);
            var delta=trial==1?h.applied:RuntimeContactContinuity.mix(Map.of(),desired,weight);
            if(delta.isEmpty())continue;
            var corrected=applyCorrection(pose,delta);
            if(corrected==null)break;
            if(work+g.regions().length>MAX_FRAME_WORK)break;
            work+=g.regions().length;
            var after=heights(mesh,g,corrected,frame);
            if(!safeSurface(frame,g,before,after))continue;
            h.applied=delta;
            if(DIAGNOSTICS&&temporalDiagnostics.size()<128&&temporalDiagnostics.add(gateKey(patch,targetProfile,time,"TEMPORAL_DRAW")))
                LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] draw confirmed TEMPORAL entityId={} time={} desiredJoints={} appliedJoints={} safetyWeight={} rootLocalY={} beforeMin={} afterMin={}",
                    patch.getOriginal().getId(),time,h.desired.size(),delta.size(),weight,delta.getOrDefault(g.features().root(),RuntimeContactContinuity.Delta.ZERO).y(),before.minimum(),after.minimum());
            return corrected;
        }
        h.applied=Map.of();
        if(DIAGNOSTICS&&temporalDiagnostics.size()<128&&temporalDiagnostics.add(gateKey(patch,targetProfile,time,"TEMPORAL_NO_SAFE_BLEND")))
            LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] draw native TEMPORAL_NO_SAFE_BLEND entityId={} time={} minimum={}",patch.getOriginal().getId(),time,before.minimum());
        return pose;
    }
    private static Geometry targetGeometry(LivingEntityPatch<?> patch,Armature targetRig,SkeletonProfile targetProfile,SkinnedMesh mesh){
        var g=meshes.get(mesh);
        if(g==null||g.rig()!=targetRig){
            if(rejected.get(mesh)==targetRig){histories.remove(patch);return null;}
            if(builds>=1){histories.remove(patch);return null;}
            builds++;
            try{g=geometry(mesh,targetRig,targetProfile,false);}
            catch(RuntimeException|LinkageError failure){
                if(rejected.size()>=MAX_TARGETS)rejected.clear();
                rejected.put(mesh,targetRig);histories.remove(patch);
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
    /** Translate the rendered body along world Y. Smooth mode approaches
     * the minimum-height target; raw modes retain exact comparison behavior. */
    private static Pose minimumPose(LivingEntityPatch<?> patch,SkeletonProfile profile,Geometry g,SkinnedMesh mesh,
                                    Pose pose,WorldFrame frame,Heights before,float time,boolean paired,AnimationClip clip,long now){
        boolean[] support=MINIMUM_ALL?null:g.supportWithoutArms();
        int lowest=RuntimeMinimumContact.lowestIndex(before.vertices(),support);
        if(lowest<0){gate(patch,profile,time,"MINIMUM_NO_SUPPORT_VERTICES",before);minimumHistories.remove(patch);return pose;}
        double supportBefore=before.vertices()[lowest];
        var shift=RuntimeMinimumContact.offset(supportBefore);
        if(shift.isEmpty()){gate(patch,profile,time,"MINIMUM_OFFSET_UNSUPPORTED",before);minimumHistories.remove(patch);return pose;}
        double desired=shift.getAsDouble(),offset=desired,previous=0,dt=0;
        if(MINIMUM_SMOOTH){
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
        if(!(MINIMUM_SMOOTH?RuntimeMinimumContact.validUniformShift(before.vertices(),after.vertices(),offset,support)
                :RuntimeMinimumContact.validShift(before.vertices(),after.vertices(),offset,support))
                ||Math.abs(after.minX()-before.minX())>.002||Math.abs(after.maxX()-before.maxX())>.002
                ||Math.abs(after.minZ()-before.minZ())>.002||Math.abs(after.maxZ()-before.maxZ())>.002
                ||!flat(world,frame,after,0)){
            gate(patch,profile,time,"MINIMUM_SHIFT_UNVERIFIED",before);minimumHistories.remove(patch);return pose;
        }
        if(MINIMUM_SMOOTH)minimumHistories.put(patch,new MinimumHistory(clip,g,mesh,paired,time,now,offset));
        if(DIAGNOSTICS&&temporalDiagnostics.size()<128&&temporalDiagnostics.add(gateKey(patch,profile,time,"MINIMUM_DRAW")))
            LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] draw confirmed MESH_MINIMUM entity={} entityId={} paired={} time={} mode={} targetOffset={} previousOffset={} offset={} dt={} beforeMin={} afterMin={} allBeforeMin={} allAfterMin={} excludedArmVertices={} lowestRegion={} plane={}",
                    patch.getOriginal().getType(),patch.getOriginal().getId(),paired,time,MINIMUM_ALL?"ALL":MINIMUM_SMOOTH?"WITHOUT_ARMS_SMOOTH":"WITHOUT_ARMS_RAW",desired,previous,offset,dt,
                    supportBefore,after.vertices()[RuntimeMinimumContact.lowestIndex(after.vertices(),support)],before.minimum(),after.minimum(),
                    MINIMUM_ALL?0:g.excludedArmVertices(),g.regions()[lowest],frame.plane());
        return out;
    }
    private static Pose candidate(LivingEntityPatch<?> patch,SkeletonProfile targetProfile,Optional<Source> source,
                                  Geometry g,SkinnedMesh mesh,Pose pose,WorldFrame frame,Heights before,float time,
                                  double clipWeight,boolean paired,boolean pairedFit,List<RuntimeSupportCorrection.Candidate> active,
                                  String inactive,double sourceMin,boolean ikPossible){
        var targetRig=g.rig();
        if(ikPossible&&source.isPresent()){
            var solved=fullBodyIk(patch,targetProfile,source.get(),g,mesh,pose,frame,before,time,clipWeight,paired);
            if(solved!=null)return solved;
        }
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
                "[EFPI-RUNTIME-CONTACT] candidate accepted WORLD_SUPPORT entity={} entityId={} paired={} time={} offset={} mode={} sourceMin={} support={} beforeMin={} afterMin={} plane={} renderScale={}",
                patch.getOriginal().getType(),patch.getOriginal().getId(),paired,time,offset,envelopeUsed?"SOURCE_CLEARANCE":"STATIONARY_SUPPORT",sourceMin,active.stream().map(RuntimeSupportCorrection.Candidate::region).toList(),
                before.minimum(),after.minimum(),frame.plane(),frame.scale());
        return out;
    }
    private static JointTransform identity(){
        return JointTransform.fromPrimitives(0,0,0,0,0,0,1,1,1,1);
    }
    private static Map<String,RuntimeContactContinuity.Delta> correction(Geometry g,Pose nativePose,Pose corrected){
        if(nativePose==corrected)return Map.of();
        var result=new TreeMap<String,RuntimeContactContinuity.Delta>();
        for(String name:g.ikJoints()){
            var a=nativePose.getJointTransformData().get(name);var b=corrected.getJointTransformData().get(name);
            if(a==b||b==null)continue;
            if(a==null)a=identity();
            if(!EpicFightClipAdapter.plain(a)||!EpicFightClipAdapter.plain(b))return Map.of();
            var ap=a.translation();var bp=b.translation();var aq=a.rotation();var bq=b.rotation();
            var q=new SkeletonQuat(aq.x(),aq.y(),aq.z(),aq.w()).inverse().multiply(new SkeletonQuat(bq.x(),bq.y(),bq.z(),bq.w()));
            result.put(name,new RuntimeContactContinuity.Delta(bp.x-ap.x,bp.y-ap.y,bp.z-ap.z,q));
        }
        return Map.copyOf(result);
    }
    private static Pose applyCorrection(Pose nativePose,Map<String,RuntimeContactContinuity.Delta> offsets){
        var out=new Pose();out.getJointTransformData().putAll(nativePose.getJointTransformData());
        for(var e:offsets.entrySet()){
            var old=nativePose.getJointTransformData().get(e.getKey());
            if(old==null)old=identity();
            if(!EpicFightClipAdapter.plain(old)||!positiveScale(old))return null;
            var d=e.getValue();var p=old.translation();var s=old.scale();var q=old.rotation();
            var r=new SkeletonQuat(q.x(),q.y(),q.z(),q.w()).multiply(d.rotation());
            out.getJointTransformData().put(e.getKey(),JointTransform.fromPrimitives(p.x+d.x(),p.y+d.y(),p.z+d.z(),r.x(),r.y(),r.z(),r.w(),s.x,s.y,s.z));
        }
        return out;
    }
    private static boolean safeSurface(WorldFrame frame,Geometry g,Heights before,Heights after){
        double limit=Math.min(.75,g.height()*frame.scale()*.15);
        if(Math.abs(after.minX()-before.minX())>limit||Math.abs(after.maxX()-before.maxX())>limit
                ||Math.abs(after.minZ()-before.minZ())>limit||Math.abs(after.maxZ()-before.maxZ())>limit)return false;
        for(int i=0;i<before.vertices().length;i++)
            if(after.vertices()[i]<Math.min(-.025,before.vertices()[i])-.003)return false;
        return flat(world,frame,after,0);
    }
    private static Map<String,RuntimeSupportCorrection.ClearanceCurve> regionalCurves(Result result){
        if(!result.analyzed())return Map.of();
        var groups=new TreeMap<String,List<Segment>>();
        for(var seg:result.segments())groups.computeIfAbsent(seg.region(),k->new ArrayList<>()).add(seg);
        var curves=new TreeMap<String,RuntimeSupportCorrection.ClearanceCurve>();
        for(var entry:groups.entrySet()){
            var report=new Result(result.status(),result.skeleton(),result.duration(),result.options(),entry.getValue(),List.of(),result.reason());
            var curve=RuntimeSupportCorrection.clearanceCurve(report);
            if(!curve.samples().isEmpty())curves.put(entry.getKey(),curve);
        }
        return Collections.unmodifiableMap(curves);
    }
    private record IkAnchor(String region,int vertex,RuntimeFullBodyIk.Goal goal){}
    private record Intent(double height,double weight){}
    /** Solve all supported body chains together against the posed target surface.
     * A source region can support even when a different source limb penetrates.
     * Root vertical displacement and all selected joint rotation vectors are
     * unknowns of the same solve. This is normal-direction IK, not a foot lock. */
    private static Pose fullBodyIk(LivingEntityPatch<?> patch,SkeletonProfile profile,Source source,Geometry g,
                                  SkinnedMesh mesh,Pose pose,WorldFrame frame,Heights before,float time,double clipWeight,boolean paired){
        double height=g.height()*frame.scale(),ratio=height/source.height();
        if(ratio<.5||ratio>4||g.ikJoints().isEmpty()||g.ikJoints().size()>RuntimeFullBodyIk.MAX_JOINTS)return null;
        var intents=new TreeMap<String,Intent>();
        for(var e:source.regional().entrySet()){
            double w=e.getValue().nearFloorWeight(time)*clipWeight;
            if(w<=.01)continue;
            var mapped=RuntimeFullBodyIk.mapRegion(source.features(),g.features(),e.getKey(),before.regions().keySet());
            if(mapped.isEmpty())continue;
            double expected=Math.max(0,e.getValue().at(time))*ratio;
            if(!Double.isFinite(expected))continue;
            Intent intent=new Intent(expected,w);
            intents.merge(mapped.get(),intent,(a,b)->a.weight()>=b.weight()?a:b);
        }
        if(intents.isEmpty())return null;
        double blend=intents.values().stream().mapToDouble(Intent::weight).max().orElse(0);
        var anchors=new ArrayList<IkAnchor>();
        for(var e:intents.entrySet()){
            double h=before.regions().get(e.getKey());var intent=e.getValue();
            double desired=h+(intent.height()-h)*intent.weight();
            anchors.add(new IkAnchor(e.getKey(),before.lowest().get(e.getKey()),new RuntimeFullBodyIk.Goal(desired,1.5,false)));
        }
        // Inequality constraints on the lowest vertex of EVERY region, even
        // one that is not intended to touch the ground. All vertices are
        // independently rechecked after solving, not just these anchors.
        for(String region:new TreeSet<>(before.regions().keySet())){
            double h=before.regions().get(region);
            double desired=h<-.025?Math.min(-.025,h+blend*(-h)):-.025;
            anchors.add(new IkAnchor(region,before.lowest().get(region),new RuntimeFullBodyIk.Goal(desired,4,true)));
        }
        if(anchors.size()>RuntimeFullBodyIk.MAX_GOALS)return null;
        var joints=new ArrayList<String>();
        var data=pose.getJointTransformData();
        for(String name:g.ikJoints()){
            var t=data.get(name);
            // An absent channel is an explicit identity offset. Any unknown
            // auxiliary or nonpositive scale on a mesh dependency rejects IK.
            if(t!=null&&(!EpicFightClipAdapter.plain(t)||!positiveScale(t))){
                ikGate(patch,profile,time,"IK_TRANSFORM_UNSUPPORTED",before);return null;
            }
            joints.add(name);
        }
        if(!flat(world,frame,before,0)){ikGate(patch,profile,time,"IK_FOOTPRINT_UNVERIFIED",before);return null;}
        var goals=anchors.stream().map(IkAnchor::goal).toList();
        double[] initial=anchors.stream().mapToDouble(a->before.vertices()[a.vertex()]).toArray();
        if(RuntimeFullBodyIk.loss(goals,initial)<.0025)return null;
        // Reserve the worst-case solver work before starting. Mesh trial
        // sampling is limited to the fixed anchor set, full skinning only for
        // baseline and accepted-candidate validation.
        int evaluations=1+RuntimeFullBodyIk.ITERATIONS*(1+3*joints.size()+3);
        int cost=evaluations*(g.features().jointCount()*3+anchors.size()*8)+g.regions().length*2;
        if(ikWork+cost>MAX_IK_WORK){ikGate(patch,profile,time,"IK_BUDGET",before);return null;}
        ikWork+=cost;
        double rootLimit=Math.min(2.5,height*.45)*blend;
        double angleLimit=.40*blend;
        var fit=RuntimeFullBodyIk.solve(joints.size(),goals,parameters->{
            var trial=ikPose(g,pose,frame,joints,parameters,rootLimit,angleLimit);
            var matrices=g.rig().getPoseAsTransformMatrix(trial,true);
            var v=new Vector4f();var p=new Vector3f();
            double[] y=new double[anchors.size()];
            for(int i=0;i<anchors.size();i++){
                mesh.getVertexPosition(anchors.get(i).vertex(),v,matrices);
                p.set(v.x,v.y,v.z);frame.model().transformPosition(p);
                y[i]=frame.origin().y+p.y-frame.plane();
            }
            return y;
        });
        if(fit.isEmpty()){ikGate(patch,profile,time,"IK_NO_FIT",before);return null;}
        var solution=fit.get();
        var out=ikPose(g,pose,frame,joints,solution.parameters(),rootLimit,angleLimit);
        var after=heights(mesh,g,out,frame);
        if(!flat(world,frame,after,0)){ikGate(patch,profile,time,"IK_FOOTPRINT_UNVERIFIED",before);return null;}
        double horizontalLimit=Math.min(.75,height*.15);
        if(Math.abs(after.minX()-before.minX())>horizontalLimit||Math.abs(after.maxX()-before.maxX())>horizontalLimit
                ||Math.abs(after.minZ()-before.minZ())>horizontalLimit||Math.abs(after.maxZ()-before.maxZ())>horizontalLimit){
            ikGate(patch,profile,time,"IK_HORIZONTAL_LIMIT",before);return null;
        }
        for(int i=0;i<before.vertices().length;i++)
            if(after.vertices()[i]<Math.min(-.025,before.vertices()[i])-.003){
                ikGate(patch,profile,time,"IK_SURFACE_PENETRATION",before);return null;
            }
        double[] validated=anchors.stream().mapToDouble(a->after.regions().get(a.region())).toArray();
        double error=RuntimeFullBodyIk.loss(goals,validated),baseline=RuntimeFullBodyIk.loss(goals,initial);
        if(error>=baseline*.98||!RuntimeFullBodyIk.safe(goals,initial,validated)){
            ikGate(patch,profile,time,"IK_REGION_VALIDATION_FAILED",before);return null;
        }
        if(DIAGNOSTICS&&diagnosticGates.size()<128&&diagnosticGates.add(gateKey(patch,profile,time,"IK_DRAW")))
            LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] candidate accepted FULL_BODY_IK entity={} entityId={} paired={} time={} rootOffset={} joints={} supports={} beforeMin={} afterMin={} residualBefore={} residualAfter={} evaluations={}",
                    patch.getOriginal().getType(),patch.getOriginal().getId(),paired,time,solution.parameters()[0]*rootLimit,
                    joints.size(),intents.keySet(),before.minimum(),after.minimum(),baseline,error,solution.evaluations());
        return out;
    }
    private static boolean positiveScale(JointTransform t){
        var s=t.scale();return s.x>=.125f&&s.y>=.125f&&s.z>=.125f&&s.x<=8&&s.y<=8&&s.z<=8;
    }
    private static Pose ikPose(Geometry g,Pose original,WorldFrame frame,List<String> joints,double[] parameters,double rootLimit,double angleLimit){
        var out=new Pose();out.getJointTransformData().putAll(original.getJointTransformData());
        var data=out.getJointTransformData();
        var root=g.features().root();
        var local=g.rootBasis().inverseTransform(new SkeletonFeatures.Vec(0,parameters[0]*rootLimit/frame.scale(),0));
        for(int i=0;i<joints.size();i++){
            String name=joints.get(i);int d=1+3*i;
            double limit=name.equals(root)?angleLimit*.5:angleLimit;
            double ax=parameters[d]*limit,ay=parameters[d+1]*limit,az=parameters[d+2]*limit;
            double angle=Math.hypot(Math.hypot(ax,ay),az);
            boolean isRoot=name.equals(root);
            if(angle<1e-8&&(!isRoot||local.length()<1e-8))continue;
            var old=data.get(name);
            if(old==null)old=JointTransform.fromPrimitives(0,0,0,0,0,0,1,1,1,1);
            var tr=old.translation();var q=old.rotation();var s=old.scale();
            var rotation=PoseRetargeter.checkedRotation(q.x(),q.y(),q.z(),q.w());
            if(angle>1e-8){
                double k=Math.sin(angle*.5)/angle;
                var correction=new SkeletonQuat((float)(ax*k),(float)(ay*k),(float)(az*k),(float)Math.cos(angle*.5));
                // Same stored-inverse EF convention as ContactPoseOverlay.
                rotation=rotation.multiply(correction.inverse());
            }
            data.put(name,JointTransform.fromPrimitives((float)(tr.x+(isRoot?local.x():0)),
                    (float)(tr.y+(isRoot?local.y():0)),(float)(tr.z+(isRoot?local.z():0)),
                    rotation.x(),rotation.y(),rotation.z(),rotation.w(),s.x,s.y,s.z));
        }
        return out;
    }
    private static void ikGate(LivingEntityPatch<?> patch,SkeletonProfile profile,float time,String reason,Heights before){
        if(DIAGNOSTICS&&diagnosticGates.size()<128&&diagnosticGates.add(gateKey(patch,profile,time,reason)))
            LogUtils.getLogger().info("[EFPI-RUNTIME-CONTACT] result=IK_REJECTED reason={} entity={} entityId={} time={} minimum={} (legacy fallback eligible)",
                    reason,patch.getOriginal().getType(),patch.getOriginal().getId(),time,before.minimum());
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
                "[EFPI-RUNTIME-CONTACT] result=CANDIDATE_NATIVE reason={} entity={} entityId={} time={} onGround={} y={} minimum={} sourceMin={} regions={}",
                reason,e.getType(),e.getId(),time,e.onGround(),e.getY(),heights==null?"unknown":heights.minimum(),sourceMin,
                heights==null?Map.of():heights.regions());
    }
    private ClientRuntimeContact(){}
}
