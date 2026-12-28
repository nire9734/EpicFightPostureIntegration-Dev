package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.RigMatcherTest.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenterTest.anchors;

class PoseRetargeterTest {
    static final double EPS=1e-8;
    static RigAugmenter.Request request(ModelSnapshot s,RigMatch m,List<RigAugmenter.Required> needs){
        return new RigAugmenter.Request(RigAugmenter.Action.GUARD_BREAK,"fixture",s,m,needs);
    }
    static PoseRetargeter.Preparation prepare(ModelSnapshot s,ModelSnapshot t,Map<String,String> pairs,Set<String> passive){
        var req=request(s,anchors(s,t,pairs,Set.of()),List.of());
        return PoseRetargeter.prepare(req,RigAugmenter.augment(t,List.of(req)),passive);
    }
    static PoseRetargeter.Plan plan(ModelSnapshot s,ModelSnapshot t,Map<String,String> pairs,Set<String> passive){
        var result=prepare(s,t,pairs,passive);
        assertEquals(PoseRetargeter.Status.SUCCESS,result.status(),result.reason());return result.plan().orElseThrow();
    }
    static PoseRetargeter.Output solve(PoseRetargeter.Plan p,Pose src){
        var result=PoseRetargeter.transform(p,src);
        assertEquals(PoseRetargeter.Status.SUCCESS,result.status(),result.reason());return result;
    }
    static Pose rotate(Rig r,String id,Vec3 axis,double angle){
        var local=new LinkedHashMap<>(Pose.bind(r).local());var b=Trs.fromMatrix(local.get(id));
        local.put(id,new Trs(b.translation(),b.rotation().multiply(Quaternion.axisAngle(axis,angle)),b.scale()).matrix());
        return new Pose(r,local);
    }
    static Pose translate(Rig r,String id,Vec3 delta){
        var local=new LinkedHashMap<>(Pose.bind(r).local());var b=Trs.fromMatrix(local.get(id));
        local.put(id,new Trs(b.translation().add(delta),b.rotation(),b.scale()).matrix());return new Pose(r,local);
    }
    static ModelSnapshot chain(String name,double a,double b){
        return model(name,j("a",null,0,0,0),j("b","a",a,0,0),j("c","b",b,0,0));
    }
    static Map<String,String> chainMap(){return Map.of("a","a","b","b","c","c");}
    static void vector(Vec3 expected,Vec3 actual){assertEquals(expected.x(),actual.x(),EPS);assertEquals(expected.y(),actual.y(),EPS);assertEquals(expected.z(),actual.z(),EPS);}
    static Vec3 point(Pose p,String id){return p.model().get(id).translation();}
    static void metrics(PoseRetargeter.Output o){assertEquals(0,o.metrics().orElseThrow().maxTargetSegmentDrift(),EPS);}
    @Test void identicalRigPreservesAuthoredPose(){
        var s=chain("s",1,2);var p=plan(s,s,chainMap(),Set.of());var pose=rotate(s.rig(),"b",new Vec3(0,0,1),.7);
        var r=solve(p,pose);assertEquals(pose.local(),r.pose().orElseThrow().local());metrics(r);
        assertEquals(0,r.metrics().orElseThrow().normalizedPositionRms(),EPS);
    }
    @Test void dimensionsIndependentFromSource(){
        var s=chain("s",1,2);var t=chain("t",2,1);var p=plan(s,t,chainMap(),Set.of());
        var r=solve(p,rotate(s.rig(),"b",new Vec3(0,0,1),Math.PI/2));var out=r.pose().orElseThrow();
        vector(new Vec3(2,0,0),point(out,"b"));vector(new Vec3(2,1,0),point(out,"c"));metrics(r);
        assertEquals(0,r.metrics().orElseThrow().meanDirectionError(),EPS);
        assertTrue(r.metrics().orElseThrow().normalizedPositionRms()>0);
    }
    @Test void differentBindAxesRequireConjugation(){
        var s=chain("s",1,1);
        var rot=Quaternion.axisAngle(new Vec3(0,0,1),Math.PI/2);
        var rj=new Rig.Joint("a","a",Optional.empty(),Rig.Role.COMPONENT_ROOT,rot.rotationMatrix(),Evidence.Observation.present(Vec3.ZERO,E),E);
        var t=model("rotated",rj,j("b","a",0,-1,0),j("c","b",0,-1,0));
        var p=plan(s,t,chainMap(),Set.of());
        var src=rotate(s.rig(),"a",new Vec3(0,1,0),Math.PI/2);
        var out=solve(p,src);vector(new Vec3(0,0,-1),point(out.pose().orElseThrow(),"b"));
        vector(new Vec3(0,0,-2),point(out.pose().orElseThrow(),"c"));metrics(out);
        assertEquals(0,out.metrics().orElseThrow().meanDirectionError(),EPS);
    }
    @Test void bindMapsToTargetBindEvenWhenAxesAndShapeDiffer(){
        var s=chain("s",1,2);var t=model("t",j("a",null,3,1,0),j("b","a",0,2,0),j("c","b",0,1,1));
        var p=plan(s,t,chainMap(),Set.of());var r=solve(p,Pose.bind(s.rig()));
        assertEquals(Pose.bind(t.rig()).local(),r.pose().orElseThrow().local());metrics(r);
    }
    @Test void targetOnlyIntermediateAndAppendageFollow(){
        var s=chain("s",1,1);var t=model("t",j("a",null,0,0,0),j("helper","a",.5,0,0),
                j("b","helper",1.5,0,0),j("c","b",1,0,0),j("tail","b",0,-.5,0));
        var p=plan(s,t,chainMap(),Set.of());var r=solve(p,rotate(s.rig(),"a",new Vec3(0,0,1),Math.PI/2));var out=r.pose().orElseThrow();
        vector(new Vec3(0,2,0),point(out,"b"));vector(new Vec3(0,3,0),point(out,"c"));
        assertEquals(t.rig().byId().get("helper").localBind(),out.local().get("helper"));
        assertEquals(t.rig().byId().get("tail").localBind(),out.local().get("tail"));metrics(r);
    }
    @Test void sourceOnlyPassiveAllowedButActiveRejected(){
        var s=model("s",j("a",null,0,0,0),j("helper","a",.5,0,0),j("b","helper",.5,0,0),j("c","b",1,0,0));
        var t=chain("t",2,1);
        assertEquals(PoseRetargeter.Status.PENDING,prepare(s,t,chainMap(),Set.of()).status());
        var p=plan(s,t,chainMap(),Set.of("helper"));metrics(solve(p,rotate(s.rig(),"a",new Vec3(0,0,1),.3)));
        var rejected=PoseRetargeter.transform(p,rotate(s.rig(),"helper",new Vec3(0,0,1),.3));
        assertEquals(PoseRetargeter.Status.PENDING,rejected.status());assertTrue(rejected.pose().isEmpty());
    }
    @Test void asymmetricNonhumanBranchesRemainIndependent(){
        var s=model("s",j("a",null,0,0,0),j("l","a",-1,0,0),j("lt","l",-1,0,0),j("r","a",2,0,0),j("rt","r",1,0,0));
        var t=model("t",j("a",null,0,0,0),j("l","a",-3,0,0),j("lt","l",-2,0,0),j("r","a",1,0,0),j("rt","r",4,0,0));
        var m=Map.of("a","a","l","l","lt","lt","r","r","rt","rt");var p=plan(s,t,m,Set.of());
        var res=solve(p,rotate(s.rig(),"l",new Vec3(0,0,1),Math.PI/2));var out=res.pose().orElseThrow();
        vector(new Vec3(-3,-2,0),point(out,"lt"));vector(new Vec3(5,0,0),point(out,"rt"));metrics(res);
    }
    @Test void spiderLikeEightLegsDifferentLengths(){
        List<Rig.Joint> sj=new ArrayList<>(),tj=new ArrayList<>();sj.add(j("a",null,0,0,0));tj.add(j("a",null,0,0,0));
        Map<String,String> m=new HashMap<>();m.put("a","a");
        for(int i=0;i<8;i++){String a="leg"+i,b="tip"+i;double x=i<4?-1:1,z=i%4-1.5;
            sj.add(j(a,"a",x,0,z));sj.add(j(b,a,x,0,.2));tj.add(j(a,"a",x*2,0,z));tj.add(j(b,a,x*3,0,.6));m.put(a,a);m.put(b,b);}
        var s=model("s",sj.toArray(Rig.Joint[]::new));var t=model("t",tj.toArray(Rig.Joint[]::new));
        var r=solve(plan(s,t,m,Set.of()),rotate(s.rig(),"leg0",new Vec3(0,0,1),.4));metrics(r);
        assertEquals(16,r.metrics().orElseThrow().directionSamples());
    }
    @Test void virtualJointReceivesMotionWithObservedBasis(){
        var s=RigAugmenterTest.source(.5);var t=RigAugmenterTest.target(true,0);
        var req=RigAugmenterTest.demand(RigAugmenter.Action.GUARD_BREAK,s,t,"bend");var a=RigAugmenter.augment(t,List.of(req));
        var result=PoseRetargeter.prepare(req,a,Set.of());assertEquals(PoseRetargeter.Status.SUCCESS,result.status(),result.reason());
        var p=result.plan().orElseThrow();assertEquals(1,p.virtualBases().size());assertEquals(6,p.virtualBases().get("mid").faceIndices().size());
        var r=solve(p,rotate(s.rig(),"mid",new Vec3(0,0,1),Math.PI/2));
        vector(new Vec3(1,1,0),point(r.pose().orElseThrow(),"b"));metrics(r);
        assertEquals(t.rig().modelBind().get("b"),p.target().modelBind().get("b"));
        System.out.println("F5_NUMERIC virtual "+r.metrics().orElseThrow());
    }
    @Test void rootVisualTranslationScalesAndLocalTranslationBecomesDirection(){
        var s=chain("s",1,1);var t=chain("t",2,2);var p=plan(s,t,chainMap(),Set.of());
        var moving=translate(s.rig(),"a",new Vec3(1,0,0));
        assertEquals(PoseRetargeter.Status.PENDING,PoseRetargeter.transform(p,moving).status());
        var r=PoseRetargeter.transform(p,moving,PoseRetargeter.RootPolicy.LEGACY_CHORD_DIAGNOSTIC);
        assertEquals(PoseRetargeter.Status.SUCCESS,r.status());vector(new Vec3(2,0,0),point(r.pose().orElseThrow(),"a"));metrics(r);
        var c=solve(p,translate(s.rig(),"b",new Vec3(-1,1,0)));
        vector(new Vec3(0,2,0),point(c.pose().orElseThrow(),"b"));metrics(c);
        assertEquals(1,c.metrics().orElseThrow().translatedSourceJoints());
    }
    @Test void bodyFrameExcludesRootOffsetsAndKeepsUnknownPending(){
        var s=model("s",j("a",null,0,0,0),j("b","a",1,0,0),j("c","b",2,0,0));
        var t=model("t",j("a",null,100,0,0),j("b","a",-90,0,0),j("c","b",4,0,0));
        var p=plan(s,t,chainMap(),Set.of());
        var cmp=PoseRetargeter.rootComparison(p).orElseThrow();
        assertEquals(2,cmp.bodyScale(),EPS);
        assertEquals(94.0/3,cmp.legacyScale(),EPS);
        var moving=translate(s.rig(),"a",new Vec3(1,0,0));
        assertEquals(PoseRetargeter.Status.PENDING,PoseRetargeter.transform(p,moving).status());
        var out=PoseRetargeter.transform(p,moving,PoseRetargeter.RootPolicy.BODY_FRAME_DIAGNOSTIC);
        assertEquals(PoseRetargeter.Status.SUCCESS,out.status(),out.reason());
        vector(new Vec3(102,0,0),point(out.pose().orElseThrow(),"a"));
        metrics(out);
    }
    @Test void bodyReferenceTracksRotatedOffsetNotRootOrigin(){
        var s=chain("s",1,2);var t=chain("t",2,4);var p=plan(s,t,chainMap(),Set.of());
        var cmp=PoseRetargeter.rootComparison(p).orElseThrow();
        var src=rotate(s.rig(),"a",new Vec3(0,0,1),.3);
        var out=PoseRetargeter.transform(p,src,PoseRetargeter.RootPolicy.BODY_FRAME_DIAGNOSTIC);
        assertEquals(PoseRetargeter.Status.SUCCESS,out.status(),out.reason());
        var expected=cmp.targetBody().center().add(PoseRetargeter.carriedBodyCenter(src,"a",cmp.sourceBody()).subtract(cmp.sourceBody().center()).scale(cmp.bodyScale()));
        vector(expected,PoseRetargeter.carriedBodyCenter(out.pose().orElseThrow(),"a",cmp.targetBody()));
        metrics(out);
    }
    @Test void branchUsesOneOrientationAndReportsResidual(){
        var s=model("s",j("a",null,0,0,0),j("b","a",2,0,0),j("c","a",0,1,0));
        var t=model("t",j("a",null,0,0,0),j("b","a",4,0,0),j("c","a",0,2,0));
        var p=plan(s,t,chainMap(),Set.of());var r=solve(p,translate(s.rig(),"b",new Vec3(-2,2,0)));metrics(r);
        assertTrue(r.metrics().orElseThrow().meanTransportedDirectionError()>.5);
        assertEquals(Math.PI/2,r.metrics().orElseThrow().maxRotationCorrection(),EPS);
    }
    @Test void animatedScaleAndRadialIdentityStretchNotCertified(){
        var s=chain("s",1,1);var t=chain("t",2,2);var p=plan(s,t,chainMap(),Set.of());
        var local=new LinkedHashMap<>(Pose.bind(s.rig()).local());
        local.put("b",new Trs(new Vec3(1,0,0),Quaternion.IDENTITY,new Vec3(2,2,2)).matrix());
        assertEquals(PoseRetargeter.Status.PENDING,PoseRetargeter.transform(p,new Pose(s.rig(),local)).status());
        assertEquals(PoseRetargeter.Status.PENDING,PoseRetargeter.transform(plan(s,s,chainMap(),Set.of()),translate(s.rig(),"b",new Vec3(1,0,0))).status());
    }
    @Test void wrongRigUnknownFrameAndNonfiniteRejected(){
        var s=chain("s",1,1);var t=chain("t",2,2);var p=plan(s,t,chainMap(),Set.of());
        assertEquals(PoseRetargeter.Status.REJECTED,PoseRetargeter.transform(p,Pose.bind(t.rig())).status());
        var unknown=new ModelSnapshot(t.provider(),t.modelId(),t.variant(),t.generation(),Evidence.Observation.unknown(U),t.rig(),t.mesh(),t.evidence());
        assertEquals(PoseRetargeter.Status.PENDING,prepare(s,unknown,chainMap(),Set.of()).status());
        assertThrows(IllegalArgumentException.class,()->new Vec3(Double.NaN,0,0));
        var local=new LinkedHashMap<>(Pose.bind(s.rig()).local());
        local.put("b",new AffineTransform(0,0,0,1,0,0,0,0,0,0,0,0));
        assertThrows(IllegalArgumentException.class,()->new Pose(s.rig(),local));
    }
    @Test void adjacentSamplesContinuity(){
        var s=chain("s",1,1);var t=chain("t",2,2);var p=plan(s,t,chainMap(),Set.of());
        var a=solve(p,rotate(s.rig(),"b",new Vec3(0,0,1),.30));var b=solve(p,rotate(s.rig(),"b",new Vec3(0,0,1),.31));
        var c=PoseRetargeter.continuity(a.pose().orElseThrow(),b.pose().orElseThrow());
        assertEquals(.01,c.maxModelRotation(),EPS);assertEquals(.01,c.maxLocalRotation(),EPS);
        assertEquals(4*Math.sin(.005),c.maxModelTranslation(),EPS);
        System.out.println("F5_NUMERIC continuity "+c);
    }
    @Test void unresolvedVirtualTransverseAxesAreNotInvented(){
        var s=model("diagonal",j("a",null,0,0,0),j("mid","a",.5,.5,.5),j("b","mid",.5,.5,.5));
        var t=RigAugmenterTest.target(true,0);
        var req=RigAugmenterTest.demand(RigAugmenter.Action.GUARD_BREAK,s,t,"bend");var a=RigAugmenter.augment(t,List.of(req));
        assertEquals(RigAugmenter.Status.SUCCESS,a.status(),a.reason());
        var result=PoseRetargeter.prepare(req,a,Set.of());
        assertEquals(PoseRetargeter.Status.PENDING,result.status(),result.reason());assertTrue(result.plan().isEmpty());
    }
    @Test void staticUniformScalePreservedAndNonuniformRejected(){
        var s=chain("s",1,1);
        var scaled=new Rig.Joint("a","a",Optional.empty(),Rig.Role.COMPONENT_ROOT,
            new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(2,2,2)).matrix(),Evidence.Observation.present(Vec3.ZERO,E),E);
        var t=model("t",scaled,j("b","a",1,0,0),j("c","b",1,0,0));
        var r=solve(plan(s,t,chainMap(),Set.of()),rotate(s.rig(),"a",new Vec3(0,0,1),Math.PI/2));
        vector(new Vec3(0,4,0),point(r.pose().orElseThrow(),"c"));metrics(r);
        var bad=new Rig.Joint("a","a",Optional.empty(),Rig.Role.COMPONENT_ROOT,
            new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(2,1,1)).matrix(),Evidence.Observation.present(Vec3.ZERO,E),E);
        var u=model("u",bad,j("b","a",1,0,0),j("c","b",1,0,0));
        assertEquals(PoseRetargeter.Status.PENDING,prepare(s,u,chainMap(),Set.of()).status());
    }
    @Test void virtualTransportDoesNotRotateInheritedMotionTwice(){
        var s=RigAugmenterTest.source(.5);var raw=RigAugmenterTest.target(true,0);
        var c=new SnapshotCapture("fixture","rotated-segment",Evidence.Observation.absent(E),0,CoordinateFrame.CANONICAL,E);
        var q=Quaternion.axisAngle(new Vec3(0,0,1),Math.PI/2).rotationMatrix();
        for(String id:raw.rig().parentFirst()){
            var j=raw.rig().byId().get(id);
            c.joint(id,j.name(),j.parentId().orElse(null),q.multiply(raw.rig().modelBind().get(id)),E);
        }
        var mesh=raw.mesh().value().orElseThrow();
        for(var f:mesh.faces()){
            var corners=f.indices().stream().map(i->new SnapshotCapture.Corner(q.transformPoint(mesh.vertices().get(i).position()),
                    Evidence.Observation.<Vec3>unknown(U),Evidence.Observation.<List<Mesh.Uv>>unknown(U))).toList();
            c.face(f.ownerJoint().value().orElseThrow(),corners,Evidence.Observation.unknown(U),Evidence.Observation.unknown(U),E);
        }
        var t=c.finish();var req=RigAugmenterTest.demand(RigAugmenter.Action.GUARD_BREAK,s,t,"bend");
        var a=RigAugmenter.augment(t,List.of(req));var prep=PoseRetargeter.prepare(req,a,Set.of());
        assertEquals(PoseRetargeter.Status.SUCCESS,prep.status(),prep.reason());var p=prep.plan().orElseThrow();
        var result=solve(p,rotate(s.rig(),"a",new Vec3(0,1,0),Math.PI/2));metrics(result);
        vector(new Vec3(0,2,0),point(result.pose().orElseThrow(),"b"));
        var own=solve(p,rotate(s.rig(),"mid",new Vec3(0,0,1),Math.PI/2));
        vector(new Vec3(-1,1,0),point(own.pose().orElseThrow(),"b"));metrics(own);
    }

    private static ModelSnapshot nativeFixture(AffineTransform root){
        var j0=new Rig.Joint("a","a",Optional.empty(),Rig.Role.COMPONENT_ROOT,root,Evidence.Observation.present(root.translation(),E),E);
        var s=model("affine",j0,j("b","a",1,0,0),j("c","b",1,0,0));
        return new ModelSnapshot("epicfight",s.modelId(),s.variant(),s.generation(),s.sourceFrame(),s.rig(),s.mesh(),s.evidence());
    }
    private static PoseRetargeter.Preparation affinePrepare(ModelSnapshot s,ModelSnapshot t){
        var req=request(s,anchors(s,t,chainMap(),Set.of()),List.of());
        return PoseRetargeter.prepareBindPostAffine(req,RigAugmenter.augment(t,List.of(req)),Set.of());
    }
    @Test void optInAffineLeavesStrictTrsResultIdentical(){
        var s=nativeFixture(Quaternion.axisAngle(new Vec3(0,1,0),.23).rotationMatrix());var t=chain("t",2,1);
        var strict=plan(s,t,chainMap(),Set.of());var opt=affinePrepare(s,t).plan().orElseThrow();
        assertFalse(opt.usesAffineSource());
        var pose=rotate(s.rig(),"b",new Vec3(0,0,1),.6);
        assertEquals(solve(strict,pose).pose().orElseThrow().local(),solve(opt,pose).pose().orElseThrow().local());
    }
    @Test void affineBindPostRetainsSourceAndReconstructsTarget(){
        var root=new AffineTransform(1,4e-7,0,0,0,1,0,0,0,0,1,0);
        var s=nativeFixture(root);var t=chain("t",2,1);
        assertEquals(PoseRetargeter.Status.REJECTED,prepare(s,t,chainMap(),Set.of()).status());
        var prep=affinePrepare(s,t);assertEquals(PoseRetargeter.Status.SUCCESS,prep.status(),prep.reason());
        var p=prep.plan().orElseThrow();assertTrue(p.usesAffineSource());assertSame(s.rig(),p.source());
        assertEquals(root,s.rig().byId().get("a").localBind());
        assertEquals(Pose.bind(t.rig()).local(),solve(p,Pose.bind(s.rig())).pose().orElseThrow().local());
        var raw=new LinkedHashMap<>(Pose.bind(s.rig()).local());
        raw.put("a",root.multiply(Quaternion.axisAngle(new Vec3(0,0,1),.4).rotationMatrix()));
        var src=new Pose(s.rig(),raw);var out=solve(p,src);metrics(out);
        assertEquals(root,s.rig().byId().get("a").localBind());
        assertEquals(0,src.model().get("a").translation().length(),EPS);
        var factor=AffineBindMotion.factor(root);
        assertTrue(factor.distortion()>0&&factor.distortion()<AffineBindMotion.LOCAL_BUDGET);
        assertTrue(factor.reconstruction()<1e-12);
        assertTrue(point(out.pose().orElseThrow(),"c").y()>0.5);
    }
    @Test void affineRejectsExcessiveShearNonUniformReflectionAndSingular(){
        var t=chain("t",2,1);
        for(var m:List.of(new AffineTransform(1,.01,0,0,0,1,0,0,0,0,1,0),
                          new AffineTransform(1,0,0,0,0,1.01,0,0,0,0,1,0),
                          new AffineTransform(-1,0,0,0,0,1,0,0,0,0,1,0))){
            assertNotEquals(PoseRetargeter.Status.SUCCESS,affinePrepare(nativeFixture(m),t).status());
        }
        assertThrows(IllegalArgumentException.class,()->AffineBindMotion.factor(new AffineTransform(1,0,0,0,0,0,0,0,0,0,1,0)));
    }
    @Test void affineRejectsAnimatedScaleEvenWhenStaticResidualIsSmall(){
        var root=new AffineTransform(1,4e-7,0,0,0,1,0,0,0,0,1,0);
        var s=nativeFixture(root);var t=chain("t",2,1);var p=affinePrepare(s,t).plan().orElseThrow();
        var raw=new LinkedHashMap<>(Pose.bind(s.rig()).local());
        raw.put("a",root.multiply(new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(1.01,1.01,1.01)).matrix()));
        assertNotEquals(PoseRetargeter.Status.SUCCESS,PoseRetargeter.transform(p,new Pose(s.rig(),raw)).status());
    }
    @Test void measuredAffineMotionIsOptInAndBounded(){
        var root=new AffineTransform(1,4e-7,0,0,0,1,0,0,0,0,1,0);
        var s=nativeFixture(root);var t=chain("t",2,1);
        var req=request(s,anchors(s,t,chainMap(),Set.of()),List.of());
        var aug=RigAugmenter.augment(t,List.of(req));
        var p=PoseRetargeter.prepareMeasuredBindPostAffine(req,aug,Set.of()).plan().orElseThrow();
        var strict=affinePrepare(s,t).plan().orElseThrow();
        var raw=new LinkedHashMap<>(Pose.bind(s.rig()).local());
        raw.put("a",root.multiply(new Trs(Vec3.ZERO,Quaternion.axisAngle(new Vec3(0,0,1),.4),new Vec3(1+8e-7,1,1-3e-7)).matrix()));
        var pose=new Pose(s.rig(),raw);
        assertNotEquals(PoseRetargeter.Status.SUCCESS,PoseRetargeter.transform(strict,pose).status());
        assertEquals(PoseRetargeter.Status.SUCCESS,PoseRetargeter.transform(p,pose).status());
        assertEquals(raw,pose.local());
        raw.put("a",root.multiply(new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(1.001,1,1)).matrix()));
        assertNotEquals(PoseRetargeter.Status.SUCCESS,PoseRetargeter.transform(p,new Pose(s.rig(),raw)).status());
    }
}

