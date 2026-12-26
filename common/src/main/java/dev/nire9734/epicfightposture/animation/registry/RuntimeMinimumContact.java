package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Experimental exact lowest-vertex contact, not source contact intent. */
final class RuntimeMinimumContact {
    static final double TOLERANCE=.002;
    // Deliberately reject extreme poses instead of partially clamping them.
    static OptionalDouble offset(double minimum){
        return Double.isFinite(minimum)&&Math.abs(minimum)<=12
                ?OptionalDouble.of(-minimum):OptionalDouble.empty();
    }
    // These are skeletal joint names, not entity IDs. Descendants cover finger,
    // weapon and auxiliary bones without enumerating them individually.
    private static final Set<String> ARM_PARTS=Set.of("shoulder","clavicle","arm","upperarm","forearm","lowerarm","elbow","wrist","hand","tool");
    private static boolean armName(String name){
        String n=name.toLowerCase(Locale.ROOT).replace("_","").replace(".","").replace("-","");
        for(String part:ARM_PARTS)
            for(String side:List.of("l","r","left","right"))
                if(n.equals(part+side)||n.equals(side+part))return true;
        return ARM_PARTS.contains(n);
    }
    static Set<String> armJoints(SkeletonProfile profile){
        var parents=new HashMap<String,String>();
        for(var bone:profile.bones())parents.put(bone.name(),bone.parent());
        var result=new HashSet<String>();
        for(String name:parents.keySet())
            for(String p=name;p!=null;p=parents.get(p))
                if(armName(p)){result.add(name);break;}
        return Set.copyOf(result);
    }
    static boolean armDominated(Map<String,Double> weights,Set<String> arms){
        double arm=0,other=0;
        for(var e:weights.entrySet())
            if(arms.contains(e.getKey()))arm+=e.getValue();else other+=e.getValue();
        return arm>0&&arm>=other;
    }
    static int lowestIndex(double[] vertices,boolean[] support){
        if(vertices==null||(support!=null&&support.length!=vertices.length))return -1;
        int lowest=-1;
        for(int i=0;i<vertices.length;i++){
            if(support!=null&&!support[i])continue;
            if(!Double.isFinite(vertices[i]))return -1;
            if(lowest<0||vertices[i]<vertices[lowest])lowest=i;
        }
        return lowest;
    }
    static boolean validShift(double[] before,double[] after,double offset){
        return validShift(before,after,offset,null);
    }
    static boolean validShift(double[] before,double[] after,double offset,boolean[] support){
        if(before==null||after==null||before.length==0||before.length!=after.length
                ||!Double.isFinite(offset)||Math.abs(offset)>12)return false;
        if(support!=null&&support.length!=before.length)return false;
        double minBefore=Double.POSITIVE_INFINITY,minAfter=Double.POSITIVE_INFINITY;
        for(int i=0;i<before.length;i++){
            if(!Double.isFinite(before[i])||!Double.isFinite(after[i])
                    ||Math.abs(after[i]-before[i]-offset)>TOLERANCE)return false;
            if(support==null||support[i]){minBefore=Math.min(minBefore,before[i]);minAfter=Math.min(minAfter,after[i]);}
        }
        return Math.abs(minBefore+offset)<=TOLERANCE&&Math.abs(minAfter)<=TOLERANCE;
    }
    private RuntimeMinimumContact(){}
}
