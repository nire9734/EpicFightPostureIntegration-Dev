package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.animation.registry.EpicFightCoreClipReader;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Keyframe;
import yesman.epicfight.api.animation.TransformSheet;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EpicFightCoreClipReaderTest {
    static JointTransform key(double a){return JointTransform.fromPrimitives(.2f,0,0,0,0,(float)Math.sin(a/2),(float)Math.cos(a/2),1,1,1);}
    static AnimationClip nativeClip(){
        var c=new AnimationClip();c.setClipTime(1);c.addJointTransform("a",new TransformSheet(List.of(new Keyframe(0,key(0)),new Keyframe(1,key(2.8)))));return c;
    }
    @Test void nativeBoundMatrixAndInterpolation(){
        var bind=new AffineTransform(0,-1,0,2,1,0,0,0,0,0,1,0);
        var raw=RigMatcherTest.j("a",null,2,0,0);
        var s=RigMatcherTest.model("native",new Rig.Joint(raw.id(),raw.name(),raw.parentId(),raw.role(),bind,raw.pivot(),raw.evidence()));
        var m0=OpenMatrix4f.createTranslation(2,0,0);m0.m00=0;m0.m01=1;m0.m10=-1;m0.m11=0;
        Joint j=new Joint("a",0,m0);
        var c=nativeClip();var result=EpicFightCoreClipReader.read(s,j,Map.of("a","a"),"native-fixture",c,PoseClipTest.time(1));
        assertTrue(result.clip().isPresent(),result.reason());var clip=result.clip().orElseThrow();
        double max=0;
        for(float t:new float[]{0,.1f,.25f,.5f,.75f,.99f,1}){
            var n=c.getJointTransforms().get("a").getInterpolatedTransform(t).getAnimationBoundMatrix(j,new OpenMatrix4f());
            var m=clip.sample(t,PoseClip.Side.RIGHT).local().get("a");
            max=Math.max(max,Math.abs(n.m00-m.m00()));max=Math.max(max,Math.abs(n.m01-m.m10()));
            max=Math.max(max,Math.abs(n.m10-m.m01()));max=Math.max(max,Math.abs(n.m30-m.tx()));max=Math.max(max,Math.abs(n.m31-m.ty()));
        }
        assertTrue(max<2e-5,"matrix residual "+max);
        assertEquals(2,c.getJointTransforms().get("a").getKeyframes().length);
        System.out.println("F6_EF raw native NLERP max matrix residual "+max);
    }
    @Test void incorrectMappingOrDurationRejected(){
        var s=RigMatcherTest.model("native",RigMatcherTest.j("a",null,2,0,0));
        Joint j=new Joint("a",0,new OpenMatrix4f());var c=nativeClip();
        assertTrue(EpicFightCoreClipReader.read(s,j,Map.of("a","a"),"native",c,PoseClipTest.time(1)).clip().isEmpty());
        assertTrue(EpicFightCoreClipReader.read(s,j,Map.of("a","a"),"native",c,PoseClipTest.time(2)).clip().isEmpty());
    }
    @Test void rawGeometryIsNeverAUsableRuntimeClip(){
        var s=RigMatcherTest.model("native",RigMatcherTest.j("a",null,2,0,0));
        var j=new Joint("a",0,OpenMatrix4f.createTranslation(2,0,0));
        var result=EpicFightCoreClipReader.inspectRawChannels(s,j,Map.of("a","a"),"raw",nativeClip());
        assertTrue(result.clip().isPresent(),result.reason());
        var clip=result.clip().orElseThrow();
        assertEquals(2,clip.tracks().get("a").keys().size());
        assertFalse(clip.time().established());
        assertEquals(PoseClip.Missing.UNKNOWN,clip.missing());
        assertFalse(clip.supported());
        assertThrows(IllegalArgumentException.class,()->clip.sample(.5,PoseClip.Side.RIGHT));
        assertTrue(EpicFightCoreClipReader.read(s,j,Map.of("a","a"),"raw",nativeClip(),clip.time()).clip().isEmpty());
    }
}
