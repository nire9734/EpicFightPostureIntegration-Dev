package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** Time-domain filter over additive offsets, never over the native animation. */
final class RuntimeContactContinuity {
    static final double TAU=.10;
    record Delta(float x,float y,float z,SkeletonQuat rotation){
        static final Delta ZERO=new Delta(0,0,0,SkeletonQuat.IDENTITY);
        boolean negligible(){
            return Math.abs(x)+Math.abs(y)+Math.abs(z)<1e-5
                    &&Math.abs(rotation.x())+Math.abs(rotation.y())+Math.abs(rotation.z())<1e-5;
        }
    }
    static boolean continuous(float oldTime,float newTime){
        return Float.isFinite(oldTime)&&Float.isFinite(newTime)&&newTime>=oldTime&&newTime-oldTime<=.15f;
    }
    static Map<String,Delta> advance(Map<String,Delta> previous,Map<String,Delta> desired,double dt){
        return mix(previous,desired,Double.isFinite(dt)&&dt>0?-Math.expm1(-Math.min(.15,dt)/TAU):0);
    }
    static Map<String,Delta> mix(Map<String,Delta> previous,Map<String,Delta> desired,double weight){
        double t=Math.max(0,Math.min(1,weight));
        var keys=new TreeSet<>(previous.keySet());keys.addAll(desired.keySet());
        var result=new TreeMap<String,Delta>();
        for(String name:keys){
            var a=previous.getOrDefault(name,Delta.ZERO);var b=desired.getOrDefault(name,Delta.ZERO);
            var d=new Delta(lerp(a.x(),b.x(),t),lerp(a.y(),b.y(),t),lerp(a.z(),b.z(),t),rotation(a.rotation(),b.rotation(),t));
            if(!d.negligible())result.put(name,d);
        }
        return Map.copyOf(result);
    }
    private static float lerp(float a,float b,double t){return (float)(a+(b-a)*t);}
    private static SkeletonQuat rotation(SkeletonQuat a,SkeletonQuat b,double t){
        // q and -q encode the same rotation; interpolate the short arc.
        double dot=a.x()*b.x()+a.y()*b.y()+a.z()*b.z()+a.w()*b.w();
        if(dot<0)b=new SkeletonQuat(-b.x(),-b.y(),-b.z(),-b.w());
        return new SkeletonQuat(lerp(a.x(),b.x(),t),lerp(a.y(),b.y(),t),lerp(a.z(),b.z(),t),lerp(a.w(),b.w(),t));
    }
    private RuntimeContactContinuity(){}
}
