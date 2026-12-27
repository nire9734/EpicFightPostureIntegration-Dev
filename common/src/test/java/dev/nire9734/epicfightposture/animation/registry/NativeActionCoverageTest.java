package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action.*;

class NativeActionCoverageTest {
    private static List<Float> bind(float y,boolean reversed){
        return List.of(reversed?-1f:1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,reversed?-1f:1f,0f,0f,y,0f,1f);
    }
    private static SkeletonProfile rig(float length,boolean reversed,String child){
        return SkeletonProfile.of(List.of(new SkeletonProfile.Bone(0,"Root",null,bind(0,false)),
                new SkeletonProfile.Bone(1,child,"Root",bind(length,reversed))));
    }
    private final SkeletonProfile biped=rig(1,false,"Arm");
    private NativeActionCoverage.Clip clip(String id,SkeletonProfile profile){
        return new NativeActionCoverage.Clip(id,profile,Set.of("Root","Arm"));
    }
    private final NativeActionCoverage.Candidate guard=new NativeActionCoverage.Candidate(GUARD_BREAK,"guard",null,clip("guard",biped));
    private final NativeActionCoverage.Candidate execution=new NativeActionCoverage.Candidate(EXECUTION,"normal",clip("player",biped),clip("victim",biped));
    private final NativeActionCoverage.Candidate rear=new NativeActionCoverage.Candidate(ASSASSINATION,"rear",clip("player",biped),clip("victim",biped));
    private final List<NativeActionCoverage.Candidate> all=List.of(guard,execution,rear);
    @Test void exactAndSameAxisDimensionVariantsAreAdmitted(){
        assertTrue(NativeActionCoverage.evaluate(biped,biped,"guard",all).supported());
        assertTrue(NativeActionCoverage.evaluate(rig(1.2f,false,"Arm"),biped,"guard",all).supported());
    }
    @Test void allThreeRolesAreIndependentlyRequired(){
        for(var missing:all){
            var candidates=all.stream().filter(c->c!=missing).toList();
            var result=NativeActionCoverage.evaluate(biped,biped,"guard",candidates);
            assertFalse(result.supported());
            assertEquals(Map.of(missing.action(),NativeActionCoverage.Failure.NO_REGISTERED_ASSET),result.missing());
        }
    }
    @Test void unrelatedGuardDoesNotCount(){
        assertEquals(NativeActionCoverage.Failure.NO_REGISTERED_ASSET,
                NativeActionCoverage.evaluate(biped,biped,"other",all).missing().get(GUARD_BREAK));
    }
    @Test void differentAxesAndMissingJointAreNotPromoted(){
        for(var target:List.of(rig(1,true,"Arm"),rig(1,false,"Leg"))){
            var decision=NativeActionCoverage.evaluate(target,biped,"guard",all);
            assertFalse(decision.supported());
            assertEquals(3,decision.missing().size());
        }
    }
    @Test void wrongActorRigCannotAdmitPairsButDoesNotInvalidateGuard(){
        var decision=NativeActionCoverage.evaluate(biped,rig(1,false,"Leg"),"guard",all);
        assertEquals(Set.of(EXECUTION,ASSASSINATION),decision.missing().keySet());
        assertEquals(Map.of(GUARD_BREAK,"guard"),decision.selected());
    }
    @Test void unknownTrackIsNotAnApplicableClip(){
        var bad=new NativeActionCoverage.Candidate(ASSASSINATION,"bad",clip("player",biped),
                new NativeActionCoverage.Clip("victim",biped,Set.of("Unknown")));
        var decision=NativeActionCoverage.evaluate(biped,biped,"guard",List.of(guard,execution,bad));
        assertEquals(NativeActionCoverage.Failure.INCOMPATIBLE_BIND,decision.missing().get(ASSASSINATION));
    }
    @Test void exactBindWinsIndependentlyOfCandidateOrder(){
        var close=new NativeActionCoverage.Candidate(EXECUTION,"a-close",clip("player",biped),
                clip("victim",rig(1.2f,false,"Arm")));
        var decision=NativeActionCoverage.evaluate(biped,biped,"guard",List.of(close,rear,execution,guard));
        assertEquals("normal",decision.selected().get(EXECUTION));
    }
    @Test void diagnosticRankingKeepsSelectionAndReportsRejectedCandidate(){
        var other=new NativeActionCoverage.Candidate(GUARD_BREAK,"other",null,
                clip("other",rig(1,false,"Leg")));
        var candidates=List.of(guard,other);
        var events=new java.util.HashMap<String,String>();
        assertEquals(NativeActionCoverage.selectGuard(biped,"guard",candidates),
                NativeActionCoverage.selectGuard(biped,"guard",candidates,events::put));
        assertTrue(events.get("guard").startsWith("RANK score="));
        assertEquals("CHANNELS_UNAVAILABLE",events.get("other"));
    }
    @Test void reviewedGuardFollowsExactBindThenClosestSafeProportions(){
        var alternate=new NativeActionCoverage.Candidate(GUARD_BREAK,"other",null,clip("other",rig(1.8f,false,"Arm")));
        assertEquals("guard",NativeActionCoverage.selectGuard(biped,"guard",List.of(alternate,guard)));
        assertEquals("other",NativeActionCoverage.selectGuard(rig(1.8f,false,"Arm"),"guard",List.of(guard,alternate)));
        assertEquals("other",NativeActionCoverage.selectGuard(rig(1.7f,false,"Arm"),"guard",List.of(guard,alternate)));
        assertEquals("other",NativeActionCoverage.selectGuard(rig(1.7f,false,"Arm"),"guard",List.of(alternate,guard)));
    }
    @Test void assignmentSharesActualGuardAndIndependentCoverage(){
        var target=rig(1.8f,false,"Arm");
        var other=new NativeActionCoverage.Candidate(GUARD_BREAK,"other",null,clip("other",target));
        var alternatives=List.of(guard,other,execution,rear);
        var plan=NativeActionCoverage.assign(target,biped,"guard",alternatives,null);
        assertEquals("other",plan.rankedGuard());
        assertEquals("other",plan.guard());
        assertEquals("other",plan.coverage().selected().get(GUARD_BREAK));
        assertTrue(plan.coverage().supported());
        assertTrue(plan.coverage().legacyPair(EXECUTION));
        assertTrue(plan.coverage().legacyPair(ASSASSINATION));
        assertFalse(plan.coverage().legacyPair(GUARD_BREAK));
        var incomplete=NativeActionCoverage.assign(target,biped,"guard",List.of(guard,other,execution),null);
        assertEquals("other",incomplete.rankedGuard());
        assertEquals("guard",incomplete.guard());
        assertFalse(incomplete.coverage().supported());
        assertEquals("guard",incomplete.coverage().selected().get(GUARD_BREAK));
        assertFalse(incomplete.coverage().legacyPair(ASSASSINATION));
    }
    @Test void ownedAlternativeIsExactRigOnlyAndNeverLegacyPassthrough(){
        var other=rig(1,false,"Leg");
        var otherClip=new NativeActionCoverage.Clip("owned",other,Set.of("Root","Leg"),null,true);
        var ownedGuard=new NativeActionCoverage.Candidate(GUARD_BREAK,"owned",null,otherClip,true);
        var ownedNormal=new NativeActionCoverage.Candidate(EXECUTION,"ownedNormal",clip("player",biped),otherClip,true);
        var ownedRear=new NativeActionCoverage.Candidate(ASSASSINATION,"ownedRear",clip("player",biped),otherClip,true);
        var candidates=List.of(guard,execution,rear,ownedGuard,ownedNormal,ownedRear);
        var plan=NativeActionCoverage.assign(other,biped,"guard",candidates,null);
        assertEquals("owned",plan.guard());
        assertTrue(plan.coverage().supported());
        assertFalse(plan.coverage().legacyPair(EXECUTION));
        assertFalse(plan.coverage().legacyPair(ASSASSINATION));
        assertTrue(NativeActionCoverage.allowsExtendedPair(EXECUTION,ownedNormal,other,biped));
        assertFalse(NativeActionCoverage.allowsExtendedPair(ASSASSINATION,ownedNormal,other,biped));
        assertFalse(NativeActionCoverage.allowsExtendedPair(EXECUTION,ownedNormal,rig(1.1f,false,"Leg"),biped));
        assertFalse(NativeActionCoverage.assign(rig(1.1f,false,"Leg"),biped,"guard",candidates,null).coverage().supported());
        assertFalse(NativeActionCoverage.assign(other,biped,"guard",List.of(guard,ownedGuard,ownedNormal),null).coverage().supported());
    }
    @Test void unsupportedGuardNeverReplacesLegacy(){
        var wrong=new NativeActionCoverage.Candidate(GUARD_BREAK,"wrong",null,clip("wrong",rig(1.7f,true,"Arm")));
        var distant=new NativeActionCoverage.Candidate(GUARD_BREAK,"distant",null,clip("distant",rig(10,false,"Arm")));
        var bad=new NativeActionCoverage.Candidate(GUARD_BREAK,"bad",null,new NativeActionCoverage.Clip("bad",biped,Set.of("Unknown")));
        assertEquals("guard",NativeActionCoverage.selectGuard(biped,"guard",List.of(wrong,distant,bad,guard)));
        assertEquals("guard",NativeActionCoverage.selectGuard(rig(1,false,"Leg"),"guard",List.of(wrong,distant,bad)));
    }
}
