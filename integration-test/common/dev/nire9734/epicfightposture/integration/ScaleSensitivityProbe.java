package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import yesman.epicfight.api.animation.AnimationClip;
import java.util.*;

/** Read-only sensitivity experiment. Full native affine matrices stay authoritative.
 * Rigid orientation is a comparison witness, NOT a replacement clip or target pose. */
final class ScaleSensitivityProbe {
    static void run(ModelSnapshot source,yesman.epicfight.api.model.Armature arm,AnimationClip raw,ModelSnapshot target,RigMatch match,PoseRetargeter.Plan plan,Mesh targetMesh){
        var rig=source.rig();var frame=source.sourceFrame().value().orElseThrow();
        double maxNative=0,maxNativeSkin=0,maxScale=0,maxJoint=0,maxLength=0,maxVertex=0,maxNormal=0;
        int samples=0,probes=0,targetSamples=0;double targetPosition=0,targetNormal=0,adjacent=0,targetDisplacement=0;
        Pose previous=null;String targetFailure="NONE";
        Map<String,String> reverse=new HashMap<>();match.mapping().forEach(p->reverse.put(p.targetId(),p.sourceId()));
        for(int i=0;i<=16;i++){
            float time=raw.getClipTime()*i/16;
            var nativePose=new yesman.epicfight.api.animation.Pose();
            Map<String,AffineTransform> full=new LinkedHashMap<>(),rotation=new LinkedHashMap<>();
            for(var j:rig.joints()){
                var t=raw.getJointTransforms().get(j.name()).getInterpolatedTransform(time);
                nativePose.putJointData(j.name(),t);
                // Raw EF matrix with scale retained. Build the alternative by extracting
                // native rotation independently of the scale; no input key is edited.
                var d=frame.toCanonicalLocal(read(t.toMatrix()));
                var q=t.rotation();var axis=frame.basis().transformDirection(new Vec3(q.x(),q.y(),q.z())).scale((frame.reversesHandedness()?1:-1)/frame.blocksPerUnit());
                var r=new Quaternion(axis.x(),axis.y(),axis.z(),q.w()).rotationMatrix();
                var rot=AffineTransform.fromColumns(r.columnX(),r.columnY(),r.columnZ(),d.translation());
                full.put(j.id(),j.localBind().multiply(d));
                rotation.put(j.id(),j.localBind().multiply(rot));
                var sc=t.scale();maxScale=Math.max(maxScale,new Vec3(sc.x,sc.y,sc.z).subtract(Vec3.ONE).length());
            }
            var a=new Pose(rig,full);var b=new Pose(rig,rotation);
            var nativeFk=arm.getPoseAsTransformMatrix(nativePose,false);var nativeSkin=arm.getPoseAsTransformMatrix(nativePose,true);
            for(var j:rig.joints()){
                int id=arm.searchJointByName(j.name()).getId();
                var af=a.model().get(j.id());var bf=b.model().get(j.id());
                var ib=rig.inverseModelBind().get(j.id());
                maxNative=Math.max(maxNative,residual(af,frame.toCanonicalModel(read(nativeFk[id]))));
                maxNativeSkin=Math.max(maxNativeSkin,residual(af.multiply(ib),frame.toCanonicalLocal(read(nativeSkin[id]))));
                maxJoint=Math.max(maxJoint,af.translation().subtract(bf.translation()).length());
                if(j.parentId().isPresent()){
                    String p=j.parentId().orElseThrow();
                    maxLength=Math.max(maxLength,Math.abs(af.translation().subtract(a.model().get(p).translation()).length()-bf.translation().subtract(b.model().get(p).translation()).length()));
                }
            }
            // Actual target vertex positions/normals are sampled in source joint-local
            // coordinates to measure source-matrix sensitivity ONLY, not target LBS.
            if(target.mesh().value().isPresent())for(var v:target.mesh().value().orElseThrow().vertices()){
                if(v.skin().kind()!=Mesh.Skin.Kind.RIGID)continue;
                String tid=v.skin().influences().get(0).jointId(),sid=reverse.get(tid);
                if(sid==null)continue;
                Vec3 point=target.rig().inverseModelBind().get(tid).transformPoint(v.position());
                var af=a.model().get(sid);var bf=b.model().get(sid);
                maxVertex=Math.max(maxVertex,af.transformPoint(point).subtract(bf.transformPoint(point)).length());
                if(v.normal().value().isPresent()){
                    var n=target.rig().inverseModelBind().get(tid).transformNormal(v.normal().value().orElseThrow());
                    maxNormal=Math.max(maxNormal,af.transformNormal(n).subtract(bf.transformNormal(n)).length());
                }
                probes++;
            }
            if(targetFailure.equals("NONE")){
                var pa=PoseRetargeter.transform(plan,a);var pb=PoseRetargeter.transform(plan,b);
                if(pa.status()!=PoseRetargeter.Status.SUCCESS||pb.status()!=PoseRetargeter.Status.SUCCESS){
                    targetFailure=pa.status()+":"+pa.reason()+" / "+pb.status()+":"+pb.reason();
                }else{
                    var pose=pa.pose().orElseThrow();
                    var da=CpuSkinner.deform(targetMesh,pose);var db=CpuSkinner.deform(targetMesh,pb.pose().orElseThrow());
                    for(int v=0;v<da.vertices().size();v++){
                        var x=da.vertices().get(v);var y=db.vertices().get(v);
                        targetPosition=Math.max(targetPosition,x.position().subtract(y.position()).length());
                        if(x.normal().value().isPresent()&&y.normal().value().isPresent())targetNormal=Math.max(targetNormal,x.normal().value().orElseThrow().subtract(y.normal().value().orElseThrow()).length());
                    }
                    if(targetPosition>2e-5||targetNormal>2e-5)targetFailure="target motion error budget";
                    else{
                        if(previous!=null)adjacent=Math.max(adjacent,PoseRetargeter.continuity(previous,pose).maxModelTranslation());
                        previous=pose;targetSamples++;targetDisplacement=Math.max(targetDisplacement,da.maxDisplacement());
                    }
                }
            }
            samples++;
        }
        System.out.println("[EFPI-INTEGRATION] SCALE_SENSITIVITY samples="+samples+" actualVertexProbes="+probes+" maxRawScale="+maxScale+" nativeFk="+maxNative+" nativeSkin="+maxNativeSkin+" orientationOnlyJoint="+maxJoint+" segmentLength="+maxLength+" vertexProbe="+maxVertex+" normalProbe="+maxNormal+" targetPose=NOT_CERTIFIED");
        System.out.println("[EFPI-INTEGRATION] MOTION_SWEEP targetSamples="+targetSamples+"/"+samples+" targetPosition="+targetPosition+" targetNormal="+targetNormal+" adjacentTranslation="+adjacent+" maxDisplacement="+targetDisplacement+" failure="+targetFailure+" runtime=NOT_CERTIFIED");
    }
    private static double residual(AffineTransform a,AffineTransform b){
        return Math.max(a.translation().subtract(b.translation()).length(),Math.max(a.columnX().subtract(b.columnX()).length(),Math.max(a.columnY().subtract(b.columnY()).length(),a.columnZ().subtract(b.columnZ()).length())));
    }
    private static AffineTransform read(yesman.epicfight.api.utils.math.OpenMatrix4f m){
        if(m.m03!=0||m.m13!=0||m.m23!=0||Math.abs(m.m33-1)>2e-5)throw new IllegalArgumentException("native non-affine row");
        return new AffineTransform(m.m00,m.m10,m.m20,m.m30,m.m01,m.m11,m.m21,m.m31,m.m02,m.m12,m.m22,m.m32);
    }
}
