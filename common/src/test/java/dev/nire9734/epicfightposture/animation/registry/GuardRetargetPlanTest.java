package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static dev.nire9734.epicfightposture.animation.registry.AnimationAssetRegistry.Action.*;

class GuardRetargetPlanTest {
    private static SkeletonProfile.Bone bone(int id,String name,String parent,float y,boolean turned){
        return new SkeletonProfile.Bone(id,name,parent,List.of(turned?0f:1f,turned?1f:0f,0f,0f,
                turned?-1f:0f,turned?0f:1f,0f,0f,0f,0f,1f,0f,0f,y,0f,1f));
    }
    private static SkeletonProfile rig(float length,boolean turned,String extra){
        var bones=new ArrayList<>(List.of(bone(0,"Root",null,0,false),
                bone(1,"Head","Root",length,turned),bone(2,"Arm","Root",length,false)));
        if(extra!=null)bones.add(bone(3,extra,"Head",.2f,false));
        return SkeletonProfile.of(bones);
    }
    private static PoseRetargeter.Clip clip(SkeletonProfile rig){
        var map=new TreeMap<String,List<PoseRetargeter.Key>>();
        for(var b:rig.bones()){
            var p=b.name().equals("Head")?new SkeletonVec3(.1f,0,0):SkeletonVec3.ZERO;
            map.put(b.name(),List.of(new PoseRetargeter.Key(0,p,SkeletonQuat.IDENTITY,new SkeletonVec3(1,1,1)),
                    new PoseRetargeter.Key(1,p,SkeletonQuat.IDENTITY,new SkeletonVec3(1,1,1))));
        }
        return new PoseRetargeter.Clip(rig.fingerprint(),1,map);
    }
    private static NativeActionCoverage.Clip nativeClip(String id,SkeletonProfile rig,boolean reviewed){
        var channels=clip(rig);
        return new NativeActionCoverage.Clip(id,rig,channels.tracks().keySet(),reviewed?channels:null);
    }
    @Test void helperProjectionAndDifferentAxesAreConvertedDeterministically(){
        var source=rig(1,true,"Head_Top");var target=rig(1,false,null);
        var original=clip(source);
        var result=GuardRetargetPlan.prepare(source,target,original);
        assertNotNull(result);
        assertEquals(target.fingerprint(),result.converted().clip().skeleton());
        assertEquals(Set.of("Root","Head","Arm"),result.converted().clip().tracks().keySet());
        var p=result.converted().clip().tracks().get("Head").get(0).translation();
        assertEquals(0,p.x(),1e-5);assertEquals(.1,p.y(),1e-5);
        assertTrue(original.tracks().containsKey("Head_Top"));
        assertEquals(1,result.converted().clip().seconds());
    }
    @Test void missingLimbOrUnreviewedClipDoesNotBecomeEligible(){
        var target=rig(1,false,null);var source=rig(1,true,"Head_Top");
        assertNull(GuardRetargetPlan.prepare(rig(1,true,"Wing"),target,clip(rig(1,true,"Wing"))));
        assertNull(GuardRetargetPlan.prepare(source,rig(1,false,"Wing"),clip(source)));
        assertFalse(NativeActionCoverage.guardCompatible(nativeClip("unknown",source,false),target));
        assertTrue(NativeActionCoverage.guardCompatible(nativeClip("reviewed",source,true),target));
        assertFalse(NativeActionCoverage.compatible(nativeClip("reviewed",source,true),target));
    }
    @Test void convertedGuardCanActuallyWinButDoesNotAuthorizePairs(){
        var target=rig(1,false,null);var legacy=rig(.6f,false,null);
        var alternative=rig(1,true,"Head_Top");
        var old=new NativeActionCoverage.Candidate(GUARD_BREAK,"old",null,nativeClip("old",legacy,true));
        var next=new NativeActionCoverage.Candidate(GUARD_BREAK,"next",null,nativeClip("next",alternative,true));
        var pair=new NativeActionCoverage.Candidate(EXECUTION,"pair",nativeClip("actor",target,false),nativeClip("victim",alternative,true));
        var rear=new NativeActionCoverage.Candidate(ASSASSINATION,"rear",nativeClip("actor",target,false),nativeClip("victim",target,false));
        var candidates=List.of(old,next,pair,rear);
        assertEquals("next",NativeActionCoverage.selectGuard(target,"old",candidates));
        var decision=NativeActionCoverage.evaluate(target,target,"next",candidates);
        assertEquals("next",decision.selected().get(GUARD_BREAK));
        assertEquals(Set.of(EXECUTION),decision.missing().keySet());
        assertFalse(decision.supported());
    }
}
