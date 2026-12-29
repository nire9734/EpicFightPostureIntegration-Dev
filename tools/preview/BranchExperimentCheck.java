package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.util.*;

/** Run with the preview classpath. No fixtures or client required. */
public final class BranchExperimentCheck {
    private static void require(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        var x=new Vec3(1,0,0);
        var y=new Vec3(0,1,0);
        var a=Quaternion.axisAngle(x,Math.PI-.01);
        var b=Quaternion.axisAngle(x,-Math.PI+.01);
        require(BranchExperiment.step(a,b).subtract(x.scale(.02)).length()<1e-9,"angle wrap");
        var frame=Quaternion.axisAngle(y,.7);
        require(BranchExperiment.step(frame.multiply(a),frame.multiply(b)).subtract(x.scale(.02)).length()<1e-9,
            "local axis");
        var first=new Vec3[31];
        var second=new Vec3[31];
        var orthogonal=new Vec3[31];
        Arrays.fill(second,Vec3.ZERO);
        var random=new Random(7);
        for (int i=0;i<first.length;i++) {
            double s=random.nextDouble()-.5;
            first[i]=x.scale(s);
            orthogonal[i]=y.scale(s);
            if (i+4<second.length) second[i+4]=first[i].scale(-1);
        }
        var peak=BranchExperiment.peak(first,second,true,8);
        require(peak.lag()==4 && peak.similarity()>.999,"lag and mirrored direction");
        require(BranchExperiment.peak(first,second,true,0).similarity()<.8,"no synchronous peak");
        require(BranchExperiment.peak(first,orthogonal,true,8).similarity()==0,"orthogonal axis");
        require(BranchExperiment.peak(first,orthogonal,false,8).similarity()>.999,"speed control");
        Arrays.fill(second,Vec3.ZERO);
        require(BranchExperiment.peak(first,second,true,8).similarity()==0,"static");
        Arrays.fill(first,0,15,null);
        require(BranchExperiment.peak(first,first,true,8).similarity()==0,"insufficient overlap");
        System.out.println("BranchExperimentCheck OK");
    }
}
