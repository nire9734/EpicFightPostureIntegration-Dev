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
    /** Sampled global source surface clearance, not a stationary contact claim.
     * Keep both endpoint minima across every mesh region, no per-frame search. */
    record ClearanceCurve(NavigableMap<Double,Double> samples) {
        ClearanceCurve { samples=Collections.unmodifiableNavigableMap(new TreeMap<>(samples)); }
        double at(double time){
            if(!Double.isFinite(time)||samples.isEmpty())return Double.NaN;
            var a=samples.floorEntry(time);var b=samples.ceilingEntry(time);
            if(a==null||b==null)return Double.NaN;
            if(a.getKey().equals(b.getKey()))return a.getValue();
            double t=(time-a.getKey())/(b.getKey()-a.getKey());
            return a.getValue()+(b.getValue()-a.getValue())*t;
        }
        double nearFloorWeight(double time){
            if(samples.isEmpty()||time<samples.firstKey()||time>samples.lastKey())return 0;
            // Reject momentary floor crossings and fade at the boundary of the
            // near-ground band. No requirement that a material point be stationary.
            return Math.min(nearFloor(at(time)),Math.min(nearFloor(at(Math.max(samples.firstKey(),time-.075))),
                    nearFloor(at(Math.min(samples.lastKey(),time+.075)))));
        }
        private static double nearFloor(double height){
            if(!Double.isFinite(height))return 0;
            double x=Math.max(0,Math.min(1,(.18-Math.abs(height))/.14));
            return x*x*(3-2*x);
        }
    }
    static ClearanceCurve clearanceCurve(Result evidence){
        var samples=new TreeMap<Double,Double>();
        if(evidence==null||!evidence.analyzed()||evidence.options()==null)return new ClearanceCurve(samples);
        var plane=evidence.options().plane();
        for(var s:evidence.segments()){
            if(s.evidence()!=Evidence.MESH_SURFACE||s.phase()==Phase.AIRBORNE||s.phase()==Phase.CARRIED
                    ||s.lowestStart()==null||s.lowestEnd()==null
                    ||!Double.isFinite(s.start())||!Double.isFinite(s.end())||s.end()<=s.start())
                return new ClearanceCurve(new TreeMap<>());
            double a=plane.height(ContactPoseSampler.vec(s.lowestStart())),b=plane.height(ContactPoseSampler.vec(s.lowestEnd()));
            if(!Double.isFinite(a)||!Double.isFinite(b))return new ClearanceCurve(new TreeMap<>());
            samples.merge(s.start(),a,Math::min);samples.merge(s.end(),b,Math::min);
        }
        if(samples.size()<2||samples.size()>MAX_SAMPLES||samples.firstKey()!=0
                ||Math.abs(samples.lastKey()-evidence.duration())>1e-5)return new ClearanceCurve(new TreeMap<>());
        return new ClearanceCurve(samples);
    }
    /** Large-body floating correction, independent of stationary-region fit.
     * Preserve the source's positive clearance in proportion to body size;
     * do NOT lower when source is lifted/deeply intersecting, target is already
     * touching/buried, or an independent paired contact fit was applied.
     * This only reduces excess global clearance, not a multi-joint IK solution. */
    static double envelopeOffset(ClearanceCurve curve,double time,double sourceHeight,double targetHeight,
                                 double globalMin,boolean pairedFit,double clipWeight){
        if(curve==null||pairedFit||!Double.isFinite(sourceHeight)||sourceHeight<.25
                ||!Double.isFinite(targetHeight)||targetHeight>24
                ||!Double.isFinite(globalMin)||globalMin<=DEAD_ZONE
                ||!Double.isFinite(clipWeight)||clipWeight<=0||clipWeight>1)return 0;
        double ratio=targetHeight/sourceHeight;
        if(ratio<1.25||ratio>4)return 0;
        double weight=curve.nearFloorWeight(time),source=curve.at(time);
        if(weight<=0||!Double.isFinite(source))return 0;
        double expected=Math.max(0,source)*ratio;
        double excess=globalMin-expected;
        if(excess<=DEAD_ZONE)return 0;
        double bound=Math.min(2.5,targetHeight*.45);
        return -Math.min(excess,bound)*weight*clipWeight;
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
