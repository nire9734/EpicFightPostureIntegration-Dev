package dev.nire9734.epicfightposture.animation.registry;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeMinimumContactTest {
    @Test void lowersFloatingBodyExactlyWithoutPartialClamp(){
        double offset=RuntimeMinimumContact.offset(2.25).orElseThrow();
        assertEquals(-2.25,offset,1e-9);
        assertTrue(RuntimeMinimumContact.validShift(new double[]{4,2.25,3},new double[]{1.75,0,.75},offset));
        assertEquals(-4,RuntimeMinimumContact.offset(4).orElseThrow(),1e-9);
    }
    @Test void liftsPenetratingBodyAndPreservesRelativeHeights(){
        double offset=RuntimeMinimumContact.offset(-1.25).orElseThrow();
        assertEquals(1.25,offset,1e-9);
        assertTrue(RuntimeMinimumContact.validShift(new double[]{-1.25,0,1},new double[]{0,1.25,2.25},offset));
    }
    @Test void zeroContactRemainsUnchangedAndLowestRegionMayChange(){
        assertTrue(RuntimeMinimumContact.validShift(new double[]{0,1},new double[]{0,1},0));
        assertTrue(RuntimeMinimumContact.validShift(new double[]{1,2},new double[]{0,1},-1));
        assertTrue(RuntimeMinimumContact.validShift(new double[]{2,1},new double[]{1,0},-1));
    }
    @Test void rejectsUnverifiedShiftAndInvalidInput(){
        assertTrue(RuntimeMinimumContact.offset(Double.NaN).isEmpty());
        assertTrue(RuntimeMinimumContact.offset(13).isEmpty());
        assertFalse(RuntimeMinimumContact.validShift(new double[]{2,3},new double[]{0,1.1},-2));
        assertFalse(RuntimeMinimumContact.validShift(new double[]{2,3},new double[]{.1,1.1},-1.9));
        assertFalse(RuntimeMinimumContact.validShift(new double[]{2},new double[]{Double.NaN},-2));
        assertFalse(RuntimeMinimumContact.validShift(new double[0],new double[0],0));
    }
    private static SkeletonProfile.Bone bone(int id,String name,String parent){
        return new SkeletonProfile.Bone(id,name,parent,List.of(
                1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f));
    }
    @Test void armsAndDescendantsButNotTorsoHeadOrLegs(){
        var profile=SkeletonProfile.of(List.of(bone(0,"Root",null),bone(1,"Chest","Root"),
                bone(2,"Shoulder_L","Chest"),bone(3,"Arm_L","Shoulder_L"),
                bone(4,"Finger1","Arm_L"),bone(5,"Head","Chest"),bone(6,"Leg_R","Root"),
                bone(7,"RightForeArm","Chest"),bone(8,"Tool_R","RightForeArm")));
        var arms=RuntimeMinimumContact.armJoints(profile);
        assertEquals(Set.of("Shoulder_L","Arm_L","Finger1","RightForeArm","Tool_R"),arms);
        assertTrue(RuntimeMinimumContact.armDominated(Map.of("Arm_L",.3,"Finger1",.3,"Chest",.4),arms));
        assertTrue(RuntimeMinimumContact.armDominated(Map.of("Arm_L",.5,"Chest",.5),arms));
        assertFalse(RuntimeMinimumContact.armDominated(Map.of("Arm_L",.4,"Chest",.6),arms));
    }
    @Test void lowerArmDoesNotStopBodyContactButAllVerticesMustTranslate(){
        boolean[] support={false,true,true};
        double[] before={.1,1.5,2};
        int lowest=RuntimeMinimumContact.lowestIndex(before,support);
        assertEquals(1,lowest);
        double shift=RuntimeMinimumContact.offset(before[lowest]).orElseThrow();
        assertTrue(RuntimeMinimumContact.validShift(before,new double[]{-1.4,0,.5},shift,support));
        assertFalse(RuntimeMinimumContact.validShift(before,new double[]{-1.4,0,.5},shift));
        assertFalse(RuntimeMinimumContact.validShift(before,new double[]{-.8,0,.5},shift,support));
    }
    @Test void noEligibleVertexFailsClosed(){
        assertEquals(-1,RuntimeMinimumContact.lowestIndex(new double[]{1,2},new boolean[]{false,false}));
        assertFalse(RuntimeMinimumContact.validShift(new double[]{1,2},new double[]{0,1},-1,new boolean[]{false,false}));
    }
}
