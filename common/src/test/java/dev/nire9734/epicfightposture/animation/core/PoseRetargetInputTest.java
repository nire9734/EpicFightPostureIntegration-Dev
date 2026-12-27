package dev.nire9734.epicfightposture.animation.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PoseRetargetInputTest {
    static PoseRetargeter.Plan plan(ModelSnapshot s,ModelSnapshot t){
        var match=RigMatcher.compare(s,t);
        var req=new RigAugmenter.Request(RigAugmenter.Action.GUARD_BREAK,"actual-model-fixture",s,match,List.of());
        var a=RigAugmenter.augment(t,List.of(req));
        var p=PoseRetargeter.prepare(req,a,Set.of());
        assertEquals(PoseRetargeter.Status.SUCCESS,p.status(),p.reason());return p.plan().orElseThrow();
    }
    @Test void actualSpiderIndependentBakesWithSyntheticPose(){
        var s=RigMatchInputTest.spider();var t=RigMatchInputTest.spider();var p=plan(s,t);
        var source=PoseRetargeterTest.rotate(s.rig(),s.rig().roots().get(0),new Vec3(0,1,0),.3);
        var out=PoseRetargeterTest.solve(p,source);
        assertEquals(source.local(),out.pose().orElseThrow().local());PoseRetargeterTest.metrics(out);
        assertEquals(0,out.metrics().orElseThrow().normalizedPositionRms(),1e-8);
        System.out.println("F5_ACTUAL Spider/self "+out.metrics().orElseThrow());
    }
    @Test void actualEndermanToBipedWithSyntheticPose(){
        var s=RigMatchInputTest.enderman();var t=RigMatchInputTest.biped();var p=plan(s,t);
        var source=PoseRetargeterTest.rotate(s.rig(),s.rig().roots().get(0),new Vec3(0,1,0),.3);
        var out=PoseRetargeterTest.solve(p,source);PoseRetargeterTest.metrics(out);
        assertEquals(8,p.mapping().size());
        assertTrue(out.metrics().orElseThrow().positionSamples()>0);
        System.out.println("F5_ACTUAL Enderman/BIPED "+out.metrics().orElseThrow());
    }
}
