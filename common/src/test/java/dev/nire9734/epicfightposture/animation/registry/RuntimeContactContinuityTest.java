package dev.nire9734.epicfightposture.animation.registry;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeContactContinuityTest {
    private static Map<String,RuntimeContactContinuity.Delta> root(float y){
        return Map.of("Root",new RuntimeContactContinuity.Delta(0,y,0,SkeletonQuat.IDENTITY));
    }
    @Test void rejectedFrameDecaysRatherThanSnapping(){
        var supported=root(-2);
        var next=RuntimeContactContinuity.advance(supported,Map.of(),.02);
        assertTrue(next.get("Root").y()<-1.5&&next.get("Root").y()>-2);
        var resumed=RuntimeContactContinuity.advance(next,supported,.02);
        assertTrue(resumed.get("Root").y()<next.get("Root").y());
    }
    @Test void timeStepIndependentTranslationAndDuplicateSample(){
        var a=RuntimeContactContinuity.advance(Map.of(),root(-2),.10);
        var b=RuntimeContactContinuity.advance(RuntimeContactContinuity.advance(Map.of(),root(-2),.05),root(-2),.05);
        assertEquals(a.get("Root").y(),b.get("Root").y(),1e-6);
        assertEquals(a,RuntimeContactContinuity.advance(a,Map.of(),0));
    }
    @Test void missingRotationFadesAndEquivalentQuaternionDoesNotFlip(){
        var q=new SkeletonQuat(.2f,0,0,.98f);
        var a=Map.of("Arm",new RuntimeContactContinuity.Delta(0,0,0,q));
        var b=Map.of("Arm",new RuntimeContactContinuity.Delta(0,0,0,new SkeletonQuat(-q.x(),-q.y(),-q.z(),-q.w())));
        var midway=RuntimeContactContinuity.mix(a,b,.5).get("Arm").rotation();
        assertEquals(q.x(),midway.x(),1e-6);
        var decay=RuntimeContactContinuity.advance(a,Map.of(),.05).get("Arm").rotation();
        assertTrue(decay.x()>0&&decay.x()<q.x());
    }
    @Test void resetOnRewindOrGap(){
        assertTrue(RuntimeContactContinuity.continuous(4,4.02f));
        assertTrue(RuntimeContactContinuity.continuous(4,4));
        assertFalse(RuntimeContactContinuity.continuous(4,3.99f));
        assertFalse(RuntimeContactContinuity.continuous(4,4.2f));
    }
}
