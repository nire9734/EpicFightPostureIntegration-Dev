package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PoseClipInputTest {
    @Test void spiderActualModelSyntheticClip(){
        var s=RigMatchInputTest.spider();var t=RigMatchInputTest.spider();var p=PoseRetargetInputTest.plan(s,t);
        var c=PoseClipTest.clip(s.rig(),s.rig().roots().get(0),PoseClip.Interpolation.NLERP);
        var out=PoseClipTest.generate(c,p,60);
        assertEquals(0,out.report().orElseThrow().midpointError().maxSegmentDrift(),1e-8);
        System.out.println("F6_ACTUAL Spider/self "+out.report().orElseThrow().midpointError());
    }
    @Test void endermanBipedActualModelSyntheticClip(){
        var s=RigMatchInputTest.enderman();var t=RigMatchInputTest.biped();var p=PoseRetargetInputTest.plan(s,t);
        var c=PoseClipTest.clip(s.rig(),s.rig().roots().get(0),PoseClip.Interpolation.NLERP);
        var out=PoseClipTest.generate(c,p,60);
        assertEquals(0,out.report().orElseThrow().midpointError().maxSegmentDrift(),1e-8);
        System.out.println("F6_ACTUAL Enderman/BIPED "+out.report().orElseThrow().midpointError());
    }
}
