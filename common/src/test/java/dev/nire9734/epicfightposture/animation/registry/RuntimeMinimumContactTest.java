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
    @Test void suddenTargetsAreRateLimitedInBothDirections(){
        assertEquals(-.2,RuntimeMinimumContact.smooth(0,-2,.02,4),1e-9);
        assertEquals(.2,RuntimeMinimumContact.smooth(0,2,.02,4),1e-9);
        assertEquals(-1.8,RuntimeMinimumContact.smooth(-2,2,.02,4),1e-9);
        assertEquals(-2,RuntimeMinimumContact.smooth(-2,0,0,4),1e-9);
    }
    @Test void stableContactConvergesWithoutOvershoot(){
        double y=0;
        for(int i=0;i<100;i++){
            double next=RuntimeMinimumContact.smooth(y,-2,.01,4);
            assertTrue(next<=y&&next>=-2&&Math.abs(next-y)<=.100001);
            y=next;
        }
        assertEquals(-2,y,1e-6);
    }
    @Test void clipEndReleasesWithinRateLimitEvenWithConstantTarget(){
        double y=-2;
        for(int i=1;i<=20;i++){
            double next=RuntimeMinimumContact.smooth(y,-2,.01,Math.max(0,.2-i*.01));
            assertTrue(Math.abs(next-y)<=.100001);
            y=next;
        }
        assertEquals(0,y,1e-9);
    }
    @Test void smoothShiftAllowsTemporaryContactResidualButNotDeformation(){
        double[] before={.1,2,3},after={-.1,1.8,2.8};
        boolean[] support={false,true,true};
        assertTrue(RuntimeMinimumContact.validUniformShift(before,after,-.2,support));
        assertFalse(RuntimeMinimumContact.validShift(before,after,-.2,support));
        assertFalse(RuntimeMinimumContact.validUniformShift(before,new double[]{-.1,1.8,2.6},-.2,support));
        assertFalse(RuntimeMinimumContact.validUniformShift(before,after,-.2,new boolean[]{false,false,false}));
        assertTrue(RuntimeMinimumContact.continuous(1,1.05f));
        assertFalse(RuntimeMinimumContact.continuous(1,.99f));
        assertFalse(RuntimeMinimumContact.continuous(1,1.2f));
    }
    @Test void footprintCoversNegativeCoordinatesAndAdjustedHeightWithoutUnboundedQueries(){
        var f=RuntimeMinimumContact.footprint(-2.1,-.1,-.2,1.1,-60,-54,.2).orElseThrow();
        assertEquals(-3,f.x0());assertEquals(-1,f.x1());
        assertEquals(-1,f.z0());assertEquals(1,f.z1());
        assertEquals(-61,f.floor());assertEquals(-54,f.high());
        assertTrue(RuntimeMinimumContact.footprint(0,30,0,30,0,3,0).isEmpty());
        assertTrue(RuntimeMinimumContact.footprint(0,1,0,1,0,30,0).isEmpty());
        assertTrue(RuntimeMinimumContact.footprint(0,1,0,1,0,Double.NaN,0).isEmpty());
        assertTrue(RuntimeMinimumContact.footprint(0,1,0,1,.5,2,0).isEmpty());
    }
    @Test void rendererRelativeFrameIncludesActualUniformBodyScaleAndCancelsCamera(){
        var camera=new org.joml.Matrix4f().translation(11,-5,20).rotateX(.4f).rotateY(-.7f);
        var body=new org.joml.Matrix4f(camera).translate(0,.25f,0).rotateY(1.2f).scale(2f);
        var actual=ClientRuntimeContact.uprightRelative(camera,body);
        assertNotNull(actual);
        assertEquals(2f,actual.m11(),1e-4);
        assertEquals(.25f,actual.m31(),1e-4);
        assertNotNull(ClientRuntimeContact.uprightRelative(camera,new org.joml.Matrix4f(camera).scale(1.25f)));
        assertNull(ClientRuntimeContact.uprightRelative(camera,new org.joml.Matrix4f(camera).rotateX(.2f)));
        assertNull(ClientRuntimeContact.uprightRelative(camera,new org.joml.Matrix4f(camera).scale(1,-1,1)));
        assertNull(ClientRuntimeContact.uprightRelative(camera,new org.joml.Matrix4f(camera).scale(0)));
    }
}
