package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.registry.RegisteredActionReader;
import dev.nire9734.epicfightposture.animation.registry.EpicFightCoreClipReader;
import yesman.epicfight.api.animation.AnimationManager;
import java.util.*;

/** Finite raw-key geometry witness only. No time interpolation, provider authorization,
 * missing-track guesses, or promotion of an unsupported PoseClip. */
final class GeometricProbe {
    private static void log(ModelSnapshot target,ActionAssetIndex.Choice c,String line){
        System.out.println("[EFPI-INTEGRATION] GEOMETRY "+target.modelId()+" "+c.action()+" "+c.key().id()+" "+line+" scope=UNKNOWN");
    }
    static void run(RegisteredActionReader.PreparationEvidence capture,ModelSnapshot target,ActionAssetIndex.Choice choice,RigMatch match){
        try{
            var src=capture.sources().get(choice.victim());
            var a=AnimationManager.byKey(choice.victim().id()).get();
            var arm=a.getArmature().get();var raw=a.getAnimationClip();
            var observed=RegisteredActionReader.inspectNativeSource(choice.victim(),capture.index().generation(),arm,raw);
            if(!src.rawRig().equals(observed.rawRig())||!src.rawClip().equals(observed.rawClip()))throw new IllegalStateException("stale source evidence");
            if(choice.action()==RigAugmenter.Action.GUARD_BREAK)NativeMeshProbe.run(src.model(),target,arm,raw);
            var map=new TreeMap<String,String>();
            for(var joint:src.model().rig().joints())if(map.put(joint.name(),joint.id())!=null)throw new IllegalArgumentException("duplicate joint name");
            var result=EpicFightCoreClipReader.inspectRawChannels(src.model(),arm.rootJoint,map,choice.victim().stable(),raw);
            if(result.clip().isEmpty()){log(target,choice,"RAW PENDING "+result.reason());return;}
            var clip=result.clip().orElseThrow();
            if(choice.action()!=RigAugmenter.Action.GUARD_BREAK)BindResidualProbe.channels(target.modelId()+" "+choice.key().id(),clip,match);
            if(clip.supported())throw new IllegalStateException("raw audit must not certify temporal contract");
            // Conservative diagnostic demand for every observed raw channel, not a
            // provider's real required-joint contract. One candidate at a time.
            var demands=clip.tracks().keySet().stream().map(id->new RigAugmenter.Required(id,id)).toList();
            var request=new RigAugmenter.Request(choice.action(),choice.key().stable(),src.model(),match,demands);
            var augmentation=RigAugmenter.augmentTerminal(target,List.of(request));
            if(augmentation.status()!=RigAugmenter.Status.SUCCESS){log(target,choice,"AUGMENT "+augmentation.status()+" tracked="+demands.size()+" reason="+augmentation.reason());return;}
            var mesh=MeshSkinner.build(target,augmentation);
            if(mesh.status()!=MeshSkinner.Status.SUCCESS){log(target,choice,"MESH "+mesh.status()+" reason="+mesh.reason());return;}
            if(target.modelId().equals("minecraft:silverfish"))BindResidualProbe.run(target.modelId()+" "+choice.key().id(),src.model().rig(),augmentation.rig().orElseThrow());
            var strict=PoseRetargeter.prepare(request,augmentation,Set.of());
            var plan=clip.convention()==PoseClip.Convention.BIND_POST_DELTA?
                PoseRetargeter.prepareMeasuredBindPostAffine(request,augmentation,Set.of()):strict;
            log(target,choice,"PLAN_COMPARE strict="+strict.status()+" affine="+plan.status()+" affineUsed="+plan.plan().map(PoseRetargeter.Plan::usesAffineSource).orElse(false)+" reason="+plan.reason());
            if(plan.status()!=PoseRetargeter.Status.SUCCESS){log(target,choice,"POSE "+plan.status()+" reason="+plan.reason()+" mesh="+mesh.metrics());return;}
            if(!clip.tracks().keySet().equals(clip.rig().byId().keySet())){log(target,choice,"RAW PENDING missing complete observed pose");return;}
            // Exact shared authored/baked raw knots, never PoseClip.sample() or an
            // invented clock/interpolation/missing-track contract.
            SortedSet<Double> shared=new TreeSet<>(clip.tracks().values().iterator().next().keys().stream().map(PoseClip.Key::time).toList());
            for(var track:clip.tracks().values())shared.retainAll(track.keys().stream().map(PoseClip.Key::time).toList());
            if(shared.isEmpty()){log(target,choice,"RAW PENDING no complete common raw knot");return;}
            var times=new ArrayList<>(shared);var selected=new TreeSet<>(List.of(times.get(0),times.get(times.size()/2),times.get(times.size()-1)));
            if(plan.plan().orElseThrow().usesAffineSource()){
                // Before the first possible pose rejection, measure every selected exact key.
                // Separate native/reader scale from scale recovered through B^-1 * (B * D).
                for(double time:selected){
                    double maxRaw=0,maxRecovered=0,maxSpread=0,maxRecoveryDifference=0;String worst="NONE";
                    for(var joint:clip.rig().joints()){
                        var key=clip.tracks().get(joint.id()).keys().stream().filter(v->v.time()==time).findFirst().orElseThrow();
                        var d=key.right();var b=joint.localBind();
                        var recovered=Trs.fromMatrix(b.inverse().multiply(b.multiply(d.matrix())));
                        double dev=d.scale().subtract(Vec3.ONE).length();
                        if(dev>maxRaw){maxRaw=dev;worst=joint.id();}
                        maxRecovered=Math.max(maxRecovered,recovered.scale().subtract(Vec3.ONE).length());
                        maxSpread=Math.max(maxSpread,Math.max(d.scale().x(),Math.max(d.scale().y(),d.scale().z()))-Math.min(d.scale().x(),Math.min(d.scale().y(),d.scale().z())));
                        maxRecoveryDifference=Math.max(maxRecoveryDifference,d.scale().subtract(recovered.scale()).length());
                        if(dev>1e-8)log(target,choice,"RAW_SCALE time="+time+" joint="+joint.id()+" authored="+d.scale()+" recovered="+recovered.scale());
                    }
                    log(target,choice,"RAW_SCALE_SUMMARY time="+time+" worst="+worst+" rawDeviation="+maxRaw+" recoveredDeviation="+maxRecovered+" spread="+maxSpread+" recoveryDifference="+maxRecoveryDifference);
                }
            }
            if(plan.plan().orElseThrow().usesAffineSource())ScaleSensitivityProbe.run(src.model(),arm,raw,target,match,plan.plan().orElseThrow(),mesh.mesh().orElseThrow());
            int count=0;double maxScaleTarget=0,maxScaleNormal=0,maxDrift=0,maxDirection=0,maxDisplacement=0,maxNative=0,maxInverse=0,maxSkin=0,maxNormal=0,maxArea=0;
            for(double time:selected){
                var local=new LinkedHashMap<String,AffineTransform>();
                for(var joint:clip.rig().joints()){
                    var k=clip.tracks().get(joint.id()).keys().stream().filter(v->v.time()==time).findFirst().orElseThrow();
                    var delta=k.right().matrix();
                    var value=switch(clip.convention()){
                        case BIND_POST_DELTA -> joint.localBind().multiply(delta);
                        case ABSOLUTE_LOCAL -> delta;
                        case UNKNOWN -> throw new IllegalArgumentException("unknown raw convention");
                    };
                    local.put(joint.id(),value);
                }
                var sourcePose=new Pose(clip.rig(),local);
                var nativePose=new yesman.epicfight.api.animation.Pose();
                for(var joint:clip.rig().joints()){
                    var key=java.util.Arrays.stream(raw.getJointTransforms().get(joint.name()).getKeyframes()).filter(k->k.time()==time).findFirst().orElseThrow();
                    nativePose.putJointData(joint.name(),key.transform());
                }
                var nativeModel=arm.getPoseAsTransformMatrix(nativePose,false);
                var nativeSkin=arm.getPoseAsTransformMatrix(nativePose,true);
                for(var joint:clip.rig().joints()){
                    int index=arm.searchJointByName(joint.name()).getId();
                    var sm=sourcePose.model().get(joint.id());
                    var ib=clip.rig().inverseModelBind().get(joint.id());
                    maxNative=Math.max(maxNative,residual(sm,read(nativeModel[index])));
                    maxInverse=Math.max(maxInverse,residual(AffineTransform.IDENTITY,clip.rig().modelBind().get(joint.id()).multiply(ib)));
                    maxSkin=Math.max(maxSkin,residual(sm.multiply(ib),read(nativeSkin[index])));
                }
                log(target,choice,"NATIVE_FK rawKnot="+time+" maxFk="+maxNative+" maxInverse="+maxInverse+" maxSkin="+maxSkin);
                if(Math.max(maxNative,maxSkin)>2e-5)throw new IllegalStateException("native source FK/skin mismatch");
                var pose=PoseRetargeter.transform(plan.plan().orElseThrow(),sourcePose,PoseRetargeter.RootPolicy.LEGACY_CHORD_DIAGNOSTIC);
                if(pose.status()!=PoseRetargeter.Status.SUCCESS){log(target,choice,"POSE "+pose.status()+" rawKnot="+time+" priorSamples="+count+" reason="+pose.reason());return;}
                var metrics=pose.metrics().orElseThrow();
                var deformed=CpuSkinner.deform(mesh.mesh().orElseThrow(),pose.pose().orElseThrow());
                if(plan.plan().orElseThrow().usesAffineSource()){
                    var noScale=new LinkedHashMap<String,AffineTransform>();
                    for(var joint:clip.rig().joints()){
                        var k=clip.tracks().get(joint.id()).keys().stream().filter(v->v.time()==time).findFirst().orElseThrow();
                        var d=k.right();
                        noScale.put(joint.id(),joint.localBind().multiply(new Trs(d.translation(),d.rotation(),Vec3.ONE).matrix()));
                    }
                    var alternative=PoseRetargeter.transform(plan.plan().orElseThrow(),new Pose(clip.rig(),noScale),PoseRetargeter.RootPolicy.LEGACY_CHORD_DIAGNOSTIC);
                    if(alternative.status()!=PoseRetargeter.Status.SUCCESS){log(target,choice,"MOTION_COMPARE PENDING "+alternative.reason());return;}
                    var comparison=CpuSkinner.deform(mesh.mesh().orElseThrow(),alternative.pose().orElseThrow());
                    for(int j=0;j<comparison.vertices().size();j++){
                        var x=deformed.vertices().get(j);var y=comparison.vertices().get(j);
                        maxScaleTarget=Math.max(maxScaleTarget,x.position().subtract(y.position()).length());
                        if(x.normal().value().isPresent()&&y.normal().value().isPresent())
                            maxScaleNormal=Math.max(maxScaleNormal,x.normal().value().orElseThrow().subtract(y.normal().value().orElseThrow()).length());
                    }
                    // A finite observable *target* distortion bound, not a runtime or visual-quality certificate.
                    if(maxScaleTarget>2e-5||maxScaleNormal>2e-5){log(target,choice,"MOTION_COMPARE PENDING target error budget position="+maxScaleTarget+" normal="+maxScaleNormal);return;}
                    log(target,choice,"MOTION_COMPARE exactKnot="+time+" targetPosition="+maxScaleTarget+" targetNormal="+maxScaleNormal+" runtime=NOT_CERTIFIED");
                }
                maxDrift=Math.max(maxDrift,metrics.maxTargetSegmentDrift());
                maxDirection=Math.max(maxDirection,metrics.meanTransportedDirectionError());
                maxDisplacement=Math.max(maxDisplacement,deformed.maxDisplacement());
                var m=mesh.mesh().orElseThrow();
                for(int j=0;j<m.vertices().size();j++){
                    var before=m.vertices().get(j).normal().value();var after=deformed.vertices().get(j).normal().value();
                    if(before.isPresent()&&after.isPresent())maxNormal=Math.max(maxNormal,Math.abs(before.get().length()-after.get().length()));
                }
                for(var face:m.faces()){
                    double area0=area(face.indices(),j->m.vertices().get(j).position());
                    double area1=area(face.indices(),j->deformed.vertices().get(j).position());
                    maxArea=Math.max(maxArea,Math.abs(area0-area1));
                }
                log(target,choice,"RAW_SAMPLE time="+time+" metrics="+metrics+" displacement="+deformed.maxDisplacement()+" normalLengthError="+maxNormal+" areaError="+maxArea);
                count++;
            }
            log(target,choice,"RAW_POSE_WITNESS samples="+count+" virtuals="+augmentation.virtuals().size()+" maxTargetSegmentDrift="+maxDrift
                +" meanTransportedDirectionErrorMax="+maxDirection+" nativeFk="+maxNative+" nativeSkin="+maxSkin+" inverse="+maxInverse+" normalLength="+maxNormal+" area="+maxArea+" maxDisplacement="+maxDisplacement+" mesh="+mesh.metrics()+" runtimeClip=NOT_CERTIFIED");
        }catch(RuntimeException|LinkageError e){log(target,choice,"PENDING "+e.getClass().getSimpleName()+": "+e.getMessage());}
    }
    private static double residual(AffineTransform a,AffineTransform b){
        return Math.max(a.translation().subtract(b.translation()).length(),Math.max(a.columnX().subtract(b.columnX()).length(),Math.max(a.columnY().subtract(b.columnY()).length(),a.columnZ().subtract(b.columnZ()).length())));
    }
    private static AffineTransform read(yesman.epicfight.api.utils.math.OpenMatrix4f m){
        if(m.m03!=0||m.m13!=0||m.m23!=0||Math.abs(m.m33-1)>2e-5)throw new IllegalArgumentException("native non-affine FK row");
        return new AffineTransform(m.m00,m.m10,m.m20,m.m30,m.m01,m.m11,m.m21,m.m31,m.m02,m.m12,m.m22,m.m32);
    }
    private static double area(java.util.List<Integer> indices,java.util.function.IntFunction<Vec3> position){
        Vec3 a=position.apply(indices.get(0));double sum=0;
        for(int i=1;i+1<indices.size();i++)sum+=position.apply(indices.get(i)).subtract(a).cross(position.apply(indices.get(i+1)).subtract(a)).length()/2;
        return sum;
    }
}

