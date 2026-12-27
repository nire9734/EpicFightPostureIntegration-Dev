package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.*;
import static dev.nire9734.epicfightposture.animation.core.CommonActionPlanner.*;
import static dev.nire9734.epicfightposture.animation.core.CommonActionPlannerTest.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;
import dev.nire9734.epicfightposture.animation.registry.RegisteredActionReader;

class FoundationIntegrationInputTest {
    @Test void actualSpiderCaptureThroughDiagnosticPipelineWithSyntheticClips(){
        var t=RigMatchInputTest.spider();var before=SnapshotFingerprint.of(t);
        String leg=t.rig().joints().stream().filter(j->j.name().contains("leg")).findFirst().orElseThrow().id();
        var as=List.of(asset("victim",t,leg),asset("actor",t,leg));
        var cs=Arrays.stream(Action.values()).map(a->choice(a.name(),a,"victim",leg,"leg")).toList();
        var x=FoundationIntegrationTest.inspect(t,as,cs,Budget.defaults(),512);var c=success(x.result());FoundationIntegrationTest.shared(c);
        assertEquals(264,c.mesh().mesh().orElseThrow().vertices().size());assertEquals(before,SnapshotFingerprint.of(t));
        assertTrue(c.motions().values().stream().allMatch(m->m.maxDisplacement()>0));
        System.out.println("F9_ACTUAL Spider synthetic clips samples="+x.result().vertexSamples()+" bind="+c.mesh().metrics().orElseThrow().maxBindPositionError());
    }
    @Test void realRegistrationInventoryCannotBeReplacedByFixtureAssets(){
        var t=RigMatchInputTest.spider();var i=RegisteredActionReader.capture(9);
        var p=new Policy(9,false,Map.of());var x=CommonActionPlanner.inspect(i,t,p,Budget.defaults(),512);
        assertEquals(Status.PENDING,x.result().status());assertTrue(x.result().composition().isEmpty());assertSame(i,x.result().index());
        System.out.println("F9_ACTUAL real index status="+x.result().status()+" assets="+i.assets().size()+" pendingPairs="+(i.pending(Action.EXECUTION).size()+i.pending(Action.ASSASSINATION).size())+" complete="+i.complete()+" reasons="+x.result().failures());
    }
}
