package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;

/** Lowest-vertex contact target and bounded render-only height correction. */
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
    // Animation-clock seconds. Two blocks need at least .20s, even for a
    // discontinuous target. Small changes ease in rather than jitter.
    static final double MAX_RATE=10.0, RESPONSE=.045;
    static boolean continuous(float oldTime,float newTime){
        return Float.isFinite(oldTime)&&Float.isFinite(newTime)&&newTime>=oldTime&&newTime-oldTime<=.15f;
    }
    static double smooth(double previous,double target,double dt,double remaining){
        if(!Double.isFinite(previous)||!Double.isFinite(target)||!Double.isFinite(dt)
                ||!Double.isFinite(remaining)||dt<0||dt>.151||Math.abs(previous)>12||Math.abs(target)>12)return 0;
        // Leave enough animation time to return to native at the clip end.
        double cap=Math.min(12,MAX_RATE*Math.max(0,remaining));
        double goal=Math.max(-cap,Math.min(cap,target));
        double want=(goal-previous)*-Math.expm1(-dt/RESPONSE);
        double step=Math.max(-MAX_RATE*dt,Math.min(MAX_RATE*dt,want));
        return Math.max(-cap,Math.min(cap,previous+step));
    }
    static boolean validShift(double[] before,double[] after,double offset){
        return validShift(before,after,offset,null);
    }
    static boolean validShift(double[] before,double[] after,double offset,boolean[] support){
        if(!validUniformShift(before,after,offset,support))return false;
        int a=lowestIndex(before,support),b=lowestIndex(after,support);
        return Math.abs(before[a]+offset)<=TOLERANCE&&Math.abs(after[b])<=TOLERANCE;
    }
    static boolean validUniformShift(double[] before,double[] after,double offset,boolean[] support){
        if(before==null||after==null||before.length==0||before.length!=after.length
                ||!Double.isFinite(offset)||Math.abs(offset)>12)return false;
        if(support!=null&&support.length!=before.length)return false;
        double minBefore=Double.POSITIVE_INFINITY,minAfter=Double.POSITIVE_INFINITY;
        for(int i=0;i<before.length;i++){
            if(!Double.isFinite(before[i])||!Double.isFinite(after[i])
                    ||Math.abs(after[i]-before[i]-offset)>TOLERANCE)return false;
            if(support==null||support[i]){minBefore=Math.min(minBefore,before[i]);minAfter=Math.min(minAfter,after[i]);}
        }
        return Double.isFinite(minBefore)&&Double.isFinite(minAfter)&&Math.abs(minBefore+offset-minAfter)<=TOLERANCE;
    }
    record Footprint(int x0,int x1,int z0,int z1,int floor,int high){}
    static Optional<Footprint> footprint(double minX,double maxX,double minZ,double maxZ,
                                         double plane,double maxY,double offset){
        for(double v:new double[]{minX,maxX,minZ,maxZ,plane,maxY,offset})
            if(!Double.isFinite(v)||Math.abs(v)>30_000_032)return Optional.empty();
        if(minX>maxX||minZ>maxZ||plane!=Math.rint(plane))return Optional.empty();
        int x0=(int)Math.floor(minX),x1=(int)Math.floor(maxX);
        int z0=(int)Math.floor(minZ),z1=(int)Math.floor(maxZ);
        int floor=(int)plane-1,high=(int)Math.floor(Math.max(maxY,maxY+offset)+.01);
        long width=(long)x1-x0+1,depth=(long)z1-z0+1,vertical=(long)high-floor;
        if(width<1||depth<1||width>128||depth>128||width*depth>128||vertical<0||vertical>24)return Optional.empty();
        return Optional.of(new Footprint(x0,x1,z0,z1,floor,high));
    }
    private RuntimeMinimumContact(){}
}
