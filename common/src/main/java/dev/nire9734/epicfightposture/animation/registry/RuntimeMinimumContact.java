package dev.nire9734.epicfightposture.animation.registry;

import java.util.OptionalDouble;

/** Experimental exact lowest-vertex contact, not source contact intent. */
final class RuntimeMinimumContact {
    static final double TOLERANCE=.002;
    // Deliberately reject extreme poses instead of partially clamping them.
    static OptionalDouble offset(double minimum){
        return Double.isFinite(minimum)&&Math.abs(minimum)<=12
                ?OptionalDouble.of(-minimum):OptionalDouble.empty();
    }
    static boolean validShift(double[] before,double[] after,double offset){
        if(before==null||after==null||before.length==0||before.length!=after.length
                ||!Double.isFinite(offset)||Math.abs(offset)>12)return false;
        double minBefore=Double.POSITIVE_INFINITY,minAfter=Double.POSITIVE_INFINITY;
        for(int i=0;i<before.length;i++){
            if(!Double.isFinite(before[i])||!Double.isFinite(after[i])
                    ||Math.abs(after[i]-before[i]-offset)>TOLERANCE)return false;
            minBefore=Math.min(minBefore,before[i]);minAfter=Math.min(minAfter,after[i]);
        }
        return Math.abs(minBefore+offset)<=TOLERANCE&&Math.abs(minAfter)<=TOLERANCE;
    }
    private RuntimeMinimumContact(){}
}
