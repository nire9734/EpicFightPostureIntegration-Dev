package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.registry.RegisteredActionReader;
import dev.nire9734.epicfightposture.animation.registry.EpicFightCoreClipReader;
import yesman.epicfight.api.animation.AnimationManager;
import java.util.*;

/** Isolated unknown-model diagnostic. Native identities are comparison evidence
 * only, never a target correspondence table or a runtime registration. */
final class BasicPositiveProbe {
    private static void captureDense60fps(String label, PoseClip clip, yesman.epicfight.api.model.Armature arm, yesman.epicfight.api.animation.AnimationClip nativeClip) {
        String dir = System.getProperty("efpi.densePreviewDir");
        if (dir == null || dir.isBlank()) return;
        try {
            float duration = nativeClip.getClipTime();
            if (!(duration > 0f) || !Float.isFinite(duration)) return;
            int hz = 60;
            int frameCount = Math.min(2048, (int) Math.floor(duration * hz) + 1);
            var joints = clip.rig().parentFirst();
            int[] jointIds = new int[joints.size()];
            for (int i = 0; i < joints.size(); i++) {
                var j = clip.rig().byId().get(joints.get(i));
                jointIds[i] = arm.searchJointByName(j.name()).getId();
            }
            var outDir = java.nio.file.Path.of(dir);
            java.nio.file.Files.createDirectories(outDir);
            String safeName = label.replaceAll("[^A-Za-z0-9._-]", "_") + ".efpidense";
            var outFile = outDir.resolve(safeName);
            try (var o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(
                    java.nio.file.Files.newOutputStream(outFile)))) {
                o.writeUTF("EFPI-DENSE-60FPS-1");
                o.writeUTF(label);
                o.writeDouble(duration);
                o.writeInt(hz);
                o.writeInt(frameCount);
                o.writeInt(joints.size());
                for (String jid : joints) o.writeUTF(jid);
                for (int fi = 0; fi < frameCount; fi++) {
                    double t = Math.min(duration, fi / (double) hz);
                    var np = nativeClip.getPoseInTime((float) t);
                    var mats = arm.getPoseAsTransformMatrix(np, false);
                    o.writeDouble(t);
                    for (int ji = 0; ji < joints.size(); ji++) {
                        var m = GeometricProbe.read(mats[jointIds[ji]]);
                        o.writeFloat((float) m.m00()); o.writeFloat((float) m.m01()); o.writeFloat((float) m.m02()); o.writeFloat((float) m.tx());
                        o.writeFloat((float) m.m10()); o.writeFloat((float) m.m11()); o.writeFloat((float) m.m12()); o.writeFloat((float) m.ty());
                        o.writeFloat((float) m.m20()); o.writeFloat((float) m.m21()); o.writeFloat((float) m.m22()); o.writeFloat((float) m.tz());
                    }
                }
            }
            log("DENSE60 captured " + safeName + " frames=" + frameCount + " duration=" + duration);
        } catch (Exception ex) {
            log("DENSE60 SKIP " + label + " " + ex);
        }
    }
    private static void log(String s){System.out.println("[EFPI-INTEGRATION] BASIC "+s);}
    static void run(RegisteredActionReader.PreparationEvidence capture,ModelSnapshot target){
        run(capture,target,false);
    }
    static void run(RegisteredActionReader.PreparationEvidence capture,ModelSnapshot target,boolean segmentOnly){
        var before=SnapshotFingerprint.of(target);
        log("MODEL "+before+" joints="+target.rig().joints().size()+" vertices="+target.mesh().value().orElseThrow().vertices().size());
        for(var j:target.rig().joints())log("TARGET_JOINT "+j.id()+" name="+j.name()+" bind="+target.rig().modelBind().get(j.id()).translation());
        for(var action:RigAugmenter.Action.values()){
            int raw=0,mapped=0,augmented=0,meshed=0,posed=0;
            for(var choice:capture.index().choices(action)){
                String label=action+" "+choice.key().stable();
                if(segmentOnly&&action!=RigAugmenter.Action.GUARD_BREAK)continue;
                try{
                    var src=capture.sources().get(choice.victim());
                    if(src==null){log(label+" SOURCE PENDING absent");continue;}
                    var animation=AnimationManager.byKey(choice.victim().id()).get();
                    var arm=animation.getArmature().get();var nativeClip=animation.getAnimationClip();
                    var observed=RegisteredActionReader.inspectNativeSource(choice.victim(),capture.index().generation(),arm,nativeClip);
                    if(!src.rawRig().equals(observed.rawRig())||!src.rawClip().equals(observed.rawClip()))throw new IllegalStateException("stale evidence");
                    var nativeSource=NativeMeshProbe.run(src.model(),target,arm,nativeClip);
                    if(nativeSource.isEmpty()){log(label+" SOURCE_MESH PENDING unverified native association");continue;}
                    var source=nativeSource.orElseThrow();
                    var names=new TreeMap<String,String>();
                    for(var j:source.rig().joints())if(names.put(j.name(),j.id())!=null)throw new IllegalArgumentException("duplicate name");
                    var read=EpicFightCoreClipReader.inspectRawChannels(source,arm.rootJoint,names,choice.victim().stable(),nativeClip);
                    if(read.clip().isEmpty()){log(label+" RAW PENDING "+read.reason());continue;}
                    var clip=read.clip().orElseThrow();
                    if(clip.supported())throw new IllegalStateException("raw diagnostic unexpectedly supported");
                    raw++;
                    var match=RigMatcher.compare(source,target);
                    log(label+" MATCH confirmed="+match.mapping().size()+" scale="+match.scale()+" score="+match.total());
                    for(var n:match.sourceNodes())log(label+" NODE "+n);
                    for(var pair:match.mapping())log(label+" PAIR "+pair);
                    // Compute native reference independently even if target matching fails.
                    var samples=new LinkedHashMap<Double,Pose>();
                    var segmentSamples=new ArrayList<SegmentMotion.Sample>();
                    if(clip.tracks().keySet().equals(clip.rig().byId().keySet())){
                        var shared=new TreeSet<Double>(clip.tracks().values().iterator().next().keys().stream().map(PoseClip.Key::time).toList());
                        for(var tr:clip.tracks().values())shared.retainAll(tr.keys().stream().map(PoseClip.Key::time).toList());
                        if(!shared.isEmpty()){
                            var times=new ArrayList<>(shared);
                            // Up to 9 exact common knots; no assumed interpolation or event contract.
                            var selected=new TreeSet<Double>();
                            for(int i=0;i<Math.min(9,times.size());i++)selected.add(times.get((int)((long)i*(times.size()-1)/Math.max(1,Math.min(9,times.size())-1))));
                            for(double time:selected){
                                var local=new LinkedHashMap<String,AffineTransform>();
                                var nativePose=new yesman.epicfight.api.animation.Pose();
                                for(var j:clip.rig().joints()){
                                    var k=clip.tracks().get(j.id()).keys().stream().filter(v->v.time()==time).findFirst().orElseThrow();
                                    var d=k.right().matrix();
                                    local.put(j.id(),switch(clip.convention()){
                                        case BIND_POST_DELTA -> j.localBind().multiply(d);
                                        case ABSOLUTE_LOCAL -> d;
                                        case UNKNOWN -> throw new IllegalArgumentException("unknown convention");
                                    });
                                    var nk=Arrays.stream(nativeClip.getJointTransforms().get(j.name()).getKeyframes()).filter(v->v.time()==time).findFirst().orElseThrow();
                                    nativePose.putJointData(j.name(),nk.transform());
                                }
                                var pose=new Pose(clip.rig(),local);
                                var actual=arm.getPoseAsTransformMatrix(nativePose,false);
                                var actualSkin=arm.getPoseAsTransformMatrix(nativePose,true);
                                double fk=0,skin=0;
                                for(var j:clip.rig().joints()){
                                    int id=arm.searchJointByName(j.name()).getId();
                                    var m=pose.model().get(j.id());
                                    fk=Math.max(fk,GeometricProbe.residual(m,GeometricProbe.read(actual[id])));
                                    skin=Math.max(skin,GeometricProbe.residual(m.multiply(clip.rig().inverseModelBind().get(j.id())),GeometricProbe.read(actualSkin[id])));
                                }
                                log(label+" REFERENCE time="+time+" nativeFk="+fk+" nativeSkin="+skin+" commonKnots="+shared.size()+" scope=RAW");
                                if(Math.max(fk,skin)>2e-5)throw new IllegalStateException("native reference mismatch");
                                samples.put(time,pose);segmentSamples.add(new SegmentMotion.Sample(time,pose,Math.max(fk,skin)));
                            }
                        }
                    }
                    SegmentDiagnostic.run(label,source,target,segmentSamples,match);
                    captureDense60fps(label, clip, arm, nativeClip);
                    if(segmentOnly)continue;
                    var demand=clip.tracks().keySet().stream().map(id->new RigAugmenter.Required(id,id)).toList();
                    if(demand.stream().allMatch(d->match.mapping().stream().anyMatch(p->p.sourceId().equals(d.sourceId()))))mapped++;
                    var request=new RigAugmenter.Request(action,choice.key().stable(),source,match,demand);
                    var augmentation=RigAugmenter.augmentTerminal(target,List.of(request));
                    log(label+" AUGMENT "+augmentation.status()+" virtuals="+augmentation.virtuals().size()+" reason="+augmentation.reason()+" demand="+demand.size()+" scope=ALL_RAW_TRACKS");
                    if(augmentation.status()!=RigAugmenter.Status.SUCCESS)continue;
                    augmented++;
                    var mesh=MeshSkinner.build(target,augmentation);
                    log(label+" MESH "+mesh.status()+" metrics="+mesh.metrics()+" reason="+mesh.reason());
                    if(mesh.status()!=MeshSkinner.Status.SUCCESS)continue;
                    meshed++;
                    var plan=clip.convention()==PoseClip.Convention.BIND_POST_DELTA?PoseRetargeter.prepareMeasuredBindPostAffine(request,augmentation,Set.of()):PoseRetargeter.prepare(request,augmentation,Set.of());
                    log(label+" PLAN "+plan.status()+" reason="+plan.reason());
                    if(plan.status()!=PoseRetargeter.Status.SUCCESS)continue;
                    int successful=0;
                    for(var e:samples.entrySet()){
                        var out=PoseRetargeter.transform(plan.plan().orElseThrow(),e.getValue());
                        if(out.status()!=PoseRetargeter.Status.SUCCESS){log(label+" POSE "+out.status()+" time="+e.getKey()+" "+out.reason());continue;}
                        var deformed=CpuSkinner.deform(mesh.mesh().orElseThrow(),out.pose().orElseThrow());
                        log(label+" POSE SUCCESS time="+e.getKey()+" metrics="+out.metrics()+" displacement="+deformed.maxDisplacement()+" weightError="+deformed.maxRawWeightError()+" scope=RAW");
                        successful++;
                    }
                    if(!samples.isEmpty()&&successful==samples.size())posed++;
                    log(label+" CLIP PENDING temporal/provider contract not established; exact raw samples="+successful+"/"+samples.size());
                }catch(RuntimeException|LinkageError e){log(label+" PENDING "+e);}
            }
            log("SUMMARY "+action+" raw="+raw+" allMapped="+mapped+" augmented="+augmented+" mesh="+meshed+" allSelectedPoses="+posed+" admission=PENDING");
        }
        if(segmentOnly){if(!before.equals(SnapshotFingerprint.of(target)))throw new IllegalStateException("snapshot mutated");return;}
        var decision=capture.assessWithoutAuthority(target,false);
        log("ADMISSION status="+decision.status()+" composition="+decision.composition().isPresent()+" failures="+decision.failures()+" nativeOwnershipUnchanged=true");
        if(decision.composition().isPresent()||!before.equals(SnapshotFingerprint.of(target)))throw new IllegalStateException("diagnostic isolation violated");
    }
}
