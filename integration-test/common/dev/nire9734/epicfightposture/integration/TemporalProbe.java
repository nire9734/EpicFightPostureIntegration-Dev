package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.registry.EpicFightClipAdapter;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.TransformSheet;
import java.util.*;

/** Observe EF's own bake/interpolation on independent malformed-resource copies.
 * No sort, repair, candidate certification, or third-party key material in output. */
final class TemporalProbe {
    private static int reversals(TransformSheet track){
        var keys=track.getKeyframes();int n=0;
        for(int i=1;i<keys.length;i++)if(keys[i].time()<=keys[i-1].time())n++;
        return n;
    }
    static boolean hasNonIncreasing(AnimationClip clip){
        return clip.getJointTransforms().values().stream().anyMatch(t->reversals(t)>0);
    }
    private static double[] values(JointTransform t){
        var p=t.translation();var q=t.rotation();var s=t.scale();
        return new double[]{p.x,p.y,p.z,q.x(),q.y(),q.z(),q.w(),s.x,s.y,s.z};
    }
    private static double error(double[] a,double[] b){
        double m=0,plus=0,minus=0;
        for(int i=0;i<a.length;i++){
            if(!Double.isFinite(a[i])||!Double.isFinite(b[i]))return Double.POSITIVE_INFINITY;
            if(i>=3&&i<=6){plus=Math.max(plus,Math.abs(a[i]-b[i]));minus=Math.max(minus,Math.abs(a[i]+b[i]));}
            else m=Math.max(m,Math.abs(a[i]-b[i]));
        }
        return Math.max(m,Math.min(plus,minus));
    }
    static void run(String id,AnimationClip registered,AnimationClip independent,String rig){
        var bad=new TreeMap<String,Integer>();
        independent.getJointTransforms().forEach((name,t)->{int n=reversals(t);if(n>0)bad.put(name,n);});
        var samples=new TreeMap<String,List<double[]>>();
        float duration=independent.getClipTime();
        if(!Float.isFinite(duration)||duration<=0||bad.size()>128)throw new IllegalArgumentException("invalid temporal probe bounds");
        for(String name:bad.keySet()){
            var t=independent.getJointTransform(name);var v=new ArrayList<double[]>();
            for(int i=0;i<=16;i++)v.add(values(t.getInterpolatedTransform(duration*i/16)));
            samples.put(name,v);
        }
        independent.bakeKeyframes();
        int comparisons=0,registeredComparisons=0;double max=0,registeredMax=0;
        for(String name:bad.keySet()){
            var t=independent.getJointTransform(name);var actual=registered.getJointTransform(name);
            for(int i=0;i<=16;i++){
                float time=duration*i/16;
                var v=values(t.getInterpolatedTransform(time));
                max=Math.max(max,error(samples.get(name).get(i),v));comparisons++;
                if(actual!=null){registeredMax=Math.max(registeredMax,error(v,values(actual.getInterpolatedTransform(time))));registeredComparisons++;}
            }
        }
        var baked=EpicFightClipAdapter.inspect(rig,independent);
        System.out.println("[EFPI-INTEGRATION] TIME "+id+" rawNonIncreasing="+bad+" bakedNonIncreasing="+hasNonIncreasing(independent)
            +" bakedValidated="+baked.available()+" samples="+comparisons+" rawVsBakedMaxComponent="+max
            +" registeredSamples="+registeredComparisons+" registeredVsBakedMaxComponent="+(registeredComparisons==0?"UNKNOWN":registeredMax)
            +" contract=PENDING");
    }
}
