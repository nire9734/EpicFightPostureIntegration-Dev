package dev.nire9734.epicfightposture.animation.registry;
import org.junit.jupiter.api.Test;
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
}
