package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.PoseRetargeterTest.*;

class PoseClipTest {
    static final Vec3 Z=new Vec3(0,0,1);
    static PoseClip.TimeContract time(double d,PoseClip.Event... events){
        return new PoseClip.TimeContract(PoseClip.Clock.SECONDS,d,"fixture-clock","once-start","once-end",false,List.of(events),true);
    }
    static Trs rot(double a){return new Trs(Vec3.ZERO,Quaternion.axisAngle(Z,a),Vec3.ONE);}
    static PoseClip clip(Rig r,String id,PoseClip.Interpolation mode){
        return new PoseClip(r,"fixture",PoseClip.Convention.BIND_POST_DELTA,PoseClip.Missing.BIND,time(1),
                Map.of(id,new PoseClip.Track(List.of(new PoseClip.Key(0,rot(0),mode),new PoseClip.Key(1,rot(2.8),mode)))));
    }
    static ClipRetargeter.Result generate(PoseClip c,PoseRetargeter.Plan p,int hz){
        var out=ClipRetargeter.generate(c,p,ClipRetargeter.Options.defaults(hz));
        assertEquals(ClipRetargeter.Status.SUCCESS,out.status(),out.reason());return out;
    }
    @Test void identityAndExactKnots(){
        var s=chain("s",1,2);var p=plan(s,s,chainMap(),Set.of());var c=clip(s.rig(),"b",PoseClip.Interpolation.SLERP);
        var out=generate(c,p,60);var target=out.clip().orElseThrow();
        for(double t:new double[]{0,.137,.5,1}){
            var err=PoseRetargeter.continuity(c.sample(t,PoseClip.Side.RIGHT),target.sample(t,PoseClip.Side.RIGHT));
            assertEquals(0,err.maxModelTranslation(),1e-8);assertEquals(0,err.maxModelRotation(),1e-7);
        }
        assertEquals(c.time(),target.time());assertEquals(61,out.report().orElseThrow().knots());
    }
    @Test void densitiesCompareAtCommonIndependentProbes(){
        var s=chain("s",1,2);var t=chain("t",2,1);var p=plan(s,t,chainMap(),Set.of());
        var c=clip(s.rig(),"a",PoseClip.Interpolation.NLERP);
        List<Double> probes=new ArrayList<>();for(int i=0;i<480;i++)probes.add((i+.5)/480);
        double previous=Double.POSITIVE_INFINITY;
        for(int hz:new int[]{30,60,120}){
            var out=generate(c,p,hz);var e=ClipRetargeter.measure(c,p,out.clip().orElseThrow(),probes,ClipRetargeter.Options.defaults(hz));
            assertTrue(e.maxModelPosition()<previous);previous=e.maxModelPosition();
            assertEquals(0,e.maxSegmentDrift(),EPS);
            System.out.println("F6_NUMERIC "+hz+"Hz "+e);
        }
    }
    @Test void nativeNlerpNotSlerp(){
        var s=chain("s",1,2);var a=clip(s.rig(),"a",PoseClip.Interpolation.NLERP);var b=clip(s.rig(),"a",PoseClip.Interpolation.SLERP);
        assertTrue(PoseRetargeter.continuity(a.sample(.25,PoseClip.Side.RIGHT),b.sample(.25,PoseClip.Side.RIGHT)).maxModelRotation()>.01);
    }
    @Test void quaternionShortestArcAndSigns(){
        var a=Quaternion.axisAngle(Z,Math.toRadians(179));var b=PoseClip.negate(Quaternion.axisAngle(Z,Math.toRadians(181)));
        var mid=PoseClip.interpolate(a,b,.5,PoseClip.Interpolation.SLERP);
        vector(new Vec3(-1,0,0),mid.rotate(new Vec3(1,0,0)));
        assertTrue(PoseClip.dot(a,mid)>0);
    }
    @Test void allTimesAndEventOrderPreserved(){
        var s=chain("s",1,2);var p=plan(s,s,chainMap(),Set.of());
        var contract=time(1,new PoseClip.Event(.137,"damage","opaque"),new PoseClip.Event(.137,"sound","opaque"),new PoseClip.Event(1,"end","opaque"));
        var c=new PoseClip(s.rig(),"fixture",PoseClip.Convention.BIND_POST_DELTA,PoseClip.Missing.BIND,contract,
                Map.of("a",new PoseClip.Track(List.of(new PoseClip.Key(0,rot(0),PoseClip.Interpolation.SLERP),
                        new PoseClip.Key(.123,rot(.2),PoseClip.Interpolation.SLERP),new PoseClip.Key(1,rot(.9),PoseClip.Interpolation.SLERP)))));
        var target=generate(c,p,60).clip().orElseThrow();
        assertEquals(contract,target.time());assertTrue(target.keyTimes().containsAll(List.of(0.,.123,.137,1.)));
        assertThrows(UnsupportedOperationException.class,()->target.tracks().clear());
    }
    @Test void explicitStepJumpPreserved(){
        var s=chain("s",1,2);var p=plan(s,s,chainMap(),Set.of());
        var c=new PoseClip(s.rig(),"jump",PoseClip.Convention.BIND_POST_DELTA,PoseClip.Missing.BIND,time(1),
                Map.of("a",new PoseClip.Track(List.of(new PoseClip.Key(0,rot(0),PoseClip.Interpolation.STEP),
                        new PoseClip.Key(.137,rot(0),rot(1),PoseClip.Interpolation.STEP),new PoseClip.Key(1,rot(1),PoseClip.Interpolation.STEP)))));
        var out=generate(c,p,30);var target=out.clip().orElseThrow();
        assertTrue(target.jumpTimes().contains(.137));assertEquals(1,out.report().orElseThrow().jumps());
        for(double at:new double[]{.1369,.137,.1371})for(var side:PoseClip.Side.values())
            assertEquals(0,PoseRetargeter.continuity(c.sample(at,side),target.sample(at,side)).maxModelRotation(),1e-7);
    }
    @Test void duplicateAndInvalidTimesRejected(){
        var k=new PoseClip.Key(0,rot(0),PoseClip.Interpolation.SLERP);
        assertThrows(IllegalArgumentException.class,()->new PoseClip.Track(List.of(k,k)));
        assertThrows(IllegalArgumentException.class,()->new PoseClip.Track(List.of(k)).sample(Double.NaN,PoseClip.Side.RIGHT));
        assertThrows(IllegalArgumentException.class,()->new PoseClip.Key(Double.NaN,rot(0),PoseClip.Interpolation.SLERP));
        assertThrows(IllegalArgumentException.class,()->time(-1));
        assertThrows(IllegalArgumentException.class,()->time(1,new PoseClip.Event(2,"x","x")));
        assertThrows(IllegalArgumentException.class,()->new PoseClip.Key(Double.POSITIVE_INFINITY,rot(0),PoseClip.Interpolation.SLERP));
    }
    @Test void unknownInterpolationIsPending(){
        var s=chain("s",1,2);var c=clip(s.rig(),"a",PoseClip.Interpolation.UNKNOWN);
        assertFalse(c.supported());assertEquals(ClipRetargeter.Status.PENDING,
                ClipRetargeter.generate(c,plan(s,s,chainMap(),Set.of()),ClipRetargeter.Options.defaults(60)).status());
    }
    @Test void unknownMissingTrackIsPending(){
        var s=chain("s",1,2);var c=new PoseClip(s.rig(),"unknown",PoseClip.Convention.ABSOLUTE_LOCAL,PoseClip.Missing.UNKNOWN,time(1),Map.of());
        assertFalse(c.supported());
    }
    @Test void scaleCrossingAndAnimatedScaleFailClosed(){
        var s=chain("s",1,2);var k=new PoseClip.Key(0,Trs.IDENTITY,PoseClip.Interpolation.SLERP);
        assertThrows(IllegalArgumentException.class,()->new PoseClip.Track(List.of(k,
                new PoseClip.Key(1,new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(-1,1,1)),PoseClip.Interpolation.SLERP))));
        var c=new PoseClip(s.rig(),"scale",PoseClip.Convention.BIND_POST_DELTA,PoseClip.Missing.BIND,time(1),
                Map.of("a",new PoseClip.Track(List.of(k,new PoseClip.Key(1,new Trs(Vec3.ZERO,Quaternion.IDENTITY,new Vec3(2,2,2)),PoseClip.Interpolation.SLERP)))));
        assertNotEquals(ClipRetargeter.Status.SUCCESS,ClipRetargeter.generate(c,plan(s,s,chainMap(),Set.of()),ClipRetargeter.Options.defaults(60)).status());
    }
    @Test void budgetsAndDeterministicFingerprints(){
        var s=chain("s",1,2);var p=plan(s,s,chainMap(),Set.of());var c=clip(s.rig(),"a",PoseClip.Interpolation.NLERP);
        var a=generate(c,p,30);var b=generate(c,p,30);
        assertEquals(a.identity(),b.identity());assertEquals(a.clip().orElseThrow().tracks(),b.clip().orElseThrow().tracks());
        assertNotEquals(a.identity(),generate(c,p,60).identity());
        assertNotEquals(ClipRetargeter.digest(c),ClipRetargeter.digest(clip(s.rig(),"a",PoseClip.Interpolation.SLERP)));
        assertEquals(ClipRetargeter.Status.BUDGET,ClipRetargeter.generate(c,p,new ClipRetargeter.Options(60,10,100)).status());
    }
    @Test void passiveAuthoredMovementRejects(){
        var s=RigMatcherTest.model("s",RigMatcherTest.j("a",null,0,0,0),RigMatcherTest.j("helper","a",.5,0,0),
                RigMatcherTest.j("b","helper",.5,0,0),RigMatcherTest.j("c","b",1,0,0));
        var t=chain("t",2,1);var p=plan(s,t,chainMap(),Set.of("helper"));
        assertEquals(ClipRetargeter.Status.PENDING,ClipRetargeter.generate(clip(s.rig(),"helper",PoseClip.Interpolation.SLERP),p,ClipRetargeter.Options.defaults(60)).status());
    }
    @Test void virtualJointSamples(){
        var s=RigAugmenterTest.source(.5);var t=RigAugmenterTest.target(true,0);
        var req=RigAugmenterTest.demand(RigAugmenter.Action.GUARD_BREAK,s,t,"bend");var a=RigAugmenter.augment(t,List.of(req));
        var p=PoseRetargeter.prepare(req,a,Set.of()).plan().orElseThrow();
        var out=generate(clip(s.rig(),"mid",PoseClip.Interpolation.SLERP),p,60);
        var pose=out.clip().orElseThrow().sample(.5,PoseClip.Side.RIGHT);
        assertTrue(point(pose,"b").subtract(p.target().modelBind().get("b").translation()).length()>.1);
        assertEquals(0,out.report().orElseThrow().midpointError().maxSegmentDrift(),EPS);
    }
}
