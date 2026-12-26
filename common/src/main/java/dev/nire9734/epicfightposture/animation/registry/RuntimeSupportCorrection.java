package dev.nire9734.epicfightposture.animation.registry;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.registry.SupportContactAnalyzer.*;

/** Conservative runtime policy. Geometric evidence is not authored contact intent. */
final class RuntimeSupportCorrection {
    private static final double MIN_DURATION=.10, FADE=.08, DEAD_ZONE=.008;
    private static final double GUARD_LIMIT=.10, PAIR_LIMIT=.035;
    record Candidate(String region,String point,double start,double end) {
        double weight(double time){
            double x=Math.max(0,Math.min(1,Math.min(time-start,end-time)/FADE));
            return x*x*(3-2*x);
        }
    }
    static List<Candidate> candidates(Result evidence){
        if(evidence==null||!evidence.analyzed())return List.of();
        Map<String,Candidate> active=new HashMap<>();
        List<Candidate> result=new ArrayList<>();
        for(var s:evidence.segments()){
            var previous=active.remove(s.region());
            boolean usable=s.phase()==Phase.UNKNOWN&&s.evidence()==Evidence.MESH_SURFACE
                    &&!s.penetrating()&&s.contactPoint()!=null&&s.tangentSpeed()>=0
                    &&s.tangentSpeed()<=evidence.options().tangentSpeed();
            if(usable&&previous!=null&&previous.point().equals(s.contactPoint())
                    &&Math.abs(previous.end()-s.start())<1e-6){
                active.put(s.region(),new Candidate(s.region(),s.contactPoint(),previous.start(),s.end()));
            }else{
                finish(result,previous);
                if(usable)active.put(s.region(),new Candidate(s.region(),s.contactPoint(),s.start(),s.end()));
            }
        }
        active.values().forEach(c->finish(result,c));
        result.sort(Comparator.comparingDouble(Candidate::start).thenComparing(Candidate::region));
        return List.copyOf(result);
    }
    private static void finish(List<Candidate> result,Candidate c){
        if(c!=null&&c.end()-c.start()>=MIN_DURATION)result.add(c);
    }
    /** Legacy model-space policy retained as a regression reference.
     * Lowest surface point for each matching dominant joint, relative to its bind floor.
     * All mesh vertices also participate in the global penetration guard. */
    static double offset(List<Candidate> candidates,double time,Map<String,Double> heights,
                         double globalMin,boolean paired,double clipWeight){
        if(!Double.isFinite(time)||!Double.isFinite(globalMin)||!Double.isFinite(clipWeight)
                ||clipWeight<=0||clipWeight>1)return 0;
        double limit=paired?PAIR_LIMIT:GUARD_LIMIT;
        // A deeply intersecting pose is not suitable for a small visual correction.
        if(globalMin< -limit)return 0;
        double weight=0,lowest=Double.POSITIVE_INFINITY;
        for(var c:candidates){
            double w=c.weight(time);
            Double h=heights.get(c.region());
            if(w<=0||h==null||!Double.isFinite(h))continue;
            lowest=Math.min(lowest,h);
            weight=Math.max(weight,w);
        }
        if(weight==0||Math.abs(lowest)>limit||Math.abs(lowest)<DEAD_ZONE)return 0;
        double delta=-lowest;
        if(delta<0){
            // Unknown pair intent: never pull a possibly lifted victim downward.
            if(paired)return 0;
            // Lowering cannot create new sampled penetration anywhere on the body.
            delta=Math.max(delta,-Math.max(0,globalMin));
        }
        return delta*weight*clipWeight;
    }
    /** Actual world-plane correction for a verified flat footprint and measured render frame.
     * Source supports must be observed continuously; no target min-Y alone implies intent.
     * Large corrections require a sustained source support, a compatible lowest target
     * region, and an anatomical bound. A conflict is not solved by moving the whole body. */
    static double worldOffset(List<Candidate> candidates,double time,Map<String,Double> heights,
                              double globalMin,double bodyHeight,boolean pairedFit,double clipWeight){
        if(!Double.isFinite(time)||!Double.isFinite(globalMin)||!Double.isFinite(bodyHeight)
                ||bodyHeight<.25||bodyHeight>24||!Double.isFinite(clipWeight)||clipWeight<=0||clipWeight>1)return 0;
        double lowest=Double.POSITIVE_INFINITY,highest=Double.NEGATIVE_INFINITY,weight=0;
        boolean sustained=false;
        for(var c:candidates){
            double w=c.weight(time);
            if(w<=0)continue;
            Double h=heights.get(c.region());
            if(h==null||!Double.isFinite(h))return 0;
            lowest=Math.min(lowest,h);
            highest=Math.max(highest,h);
            weight=Math.max(weight,w);
            sustained|=c.end()-c.start()>=.20;
        }
        if(weight==0)return 0;
        double tolerance=Math.min(.20,Math.max(.035,bodyHeight*.035));
        double limit=pairedFit?.035:sustained?Math.min(2.5,Math.max(.10,bodyHeight*.45)):.10;
        // A lower, unrelated region blocks downward movement. If another
        // region is already buried, translating the body down is not a repair.
        if(lowest-globalMin>tolerance)return 0;
        double delta;
        if(lowest>DEAD_ZONE){
            if(globalMin<=DEAD_ZONE)return 0;
            delta=-Math.min(lowest,globalMin);
        }else if(globalMin< -DEAD_ZONE){
            // Lifting a buried point must not pull a different intended support
            // further off the floor. Such poses need joint-level correction.
            if(highest>tolerance)return 0;
            delta=-globalMin;
        }else return 0;
        if(Math.abs(delta)>limit)return 0;
        return delta*weight*clipWeight;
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
    private RuntimeSupportCorrection(){}
}
