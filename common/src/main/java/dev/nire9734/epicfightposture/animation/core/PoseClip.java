package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/** Detached canonical clip. All times are seconds; no playback or event execution. */
public final class PoseClip {
    public enum Convention { ABSOLUTE_LOCAL, BIND_POST_DELTA, UNKNOWN }
    public enum Interpolation { SLERP, NLERP, STEP, UNKNOWN }
    public enum Missing { BIND, UNKNOWN }
    public enum Clock { SECONDS, UNKNOWN }
    public enum Side { LEFT, RIGHT }
    public record Event(double time,String id,String contract) {
        public Event {
            time=finiteTime(time); Evidence.requireId(id,"event id"); Evidence.requireId(contract,"event contract");
        }
    }
    /** Opaque native identifiers and event order are preserved, not interpreted.
     * UNKNOWN authority is allowed as metadata but cannot produce a certified converted clip. */
    public record TimeContract(Clock clock,double duration,String authority,String start,String end,
                               boolean repeat,List<Event> events,boolean established) {
        public TimeContract {
            Objects.requireNonNull(clock);duration=finiteTime(duration);
            Evidence.requireId(authority,"clock authority");Evidence.requireId(start,"start contract");Evidence.requireId(end,"end contract");
            events=List.copyOf(events);
            for(Event e:events)if(e.time()>duration)throw new IllegalArgumentException("event outside clip");
        }
    }
    /** The left limit and right value at a knot are explicit, including an instantaneous jump.
     * Interpolation is the outgoing interval's rule. */
    public record Key(double time,Trs left,Trs right,Interpolation outgoing) {
        public Key {
            time=finiteTime(time);Objects.requireNonNull(left);Objects.requireNonNull(right);Objects.requireNonNull(outgoing);
        }
        public Key(double time,Trs value,Interpolation outgoing){this(time,value,value,outgoing);}
    }
    public record Track(List<Key> keys) {
        public Track {
            keys=List.copyOf(keys);
            if(keys.isEmpty())throw new IllegalArgumentException("empty track");
            if(!same(keys.get(0).left(),keys.get(0).right())) {
                // A first-key jump is only meaningful at an explicit interior/last time; no implicit prehistory.
                if(keys.get(0).time()==0)throw new IllegalArgumentException("jump before clip start");
            }
            for(int i=1;i<keys.size();i++){
                Key a=keys.get(i-1),b=keys.get(i);
                if(!(b.time()>a.time()))throw new IllegalArgumentException("non-increasing/duplicate key time");
                if(a.outgoing()==Interpolation.STEP&&!same(a.right(),b.left()))throw new IllegalArgumentException("step left limit mismatch");
                if(a.outgoing()!=Interpolation.STEP&&!compatibleScale(a.right(),b.left()))throw new IllegalArgumentException("scale crosses zero");
            }
        }
        public Trs sample(double time,Side side) {
            time=finiteTime(time);Objects.requireNonNull(side);
            int lo=0,hi=keys.size()-1;
            while(lo<=hi){
                int mid=(lo+hi)>>>1;Key k=keys.get(mid);
                if(time==k.time())return side==Side.LEFT?k.left():k.right();
                if(time<k.time())hi=mid-1;else lo=mid+1;
            }
            if(lo==0)return keys.get(0).left(); // explicit clamp
            if(lo==keys.size())return keys.get(lo-1).right();
            Key a=keys.get(lo-1),b=keys.get(lo);
            double f=(time-a.time())/(b.time()-a.time());
            return switch(a.outgoing()){
                case STEP -> a.right();
                case SLERP,NLERP -> blend(a.right(),b.left(),f,a.outgoing());
                case UNKNOWN -> throw new IllegalArgumentException("unknown interpolation");
            };
        }
    }
    private final Rig rig;
    private final String identity;
    private final Convention convention;
    private final Missing missing;
    private final TimeContract time;
    private final Map<String,Track> tracks;
    private final boolean supported;
    public PoseClip(Rig rig,String identity,Convention convention,Missing missing,TimeContract time,Map<String,Track> tracks){
        this.rig=Objects.requireNonNull(rig);this.identity=Evidence.requireId(identity,"clip identity");
        this.convention=Objects.requireNonNull(convention);this.missing=Objects.requireNonNull(missing);this.time=Objects.requireNonNull(time);
        TreeMap<String,Track> ordered=new TreeMap<>(tracks);
        if(!rig.byId().keySet().containsAll(ordered.keySet()))throw new IllegalArgumentException("unknown track joint");
        long count=0;
        for(Track track:ordered.values()){
            count+=track.keys().size();
            if(count>1_000_000)throw new IllegalArgumentException("clip key budget exceeded");
            if(track.keys().get(track.keys().size()-1).time()>time.duration())throw new IllegalArgumentException("key outside clip");
        }
        this.tracks=Collections.unmodifiableMap(ordered);
        supported=convention!=Convention.UNKNOWN&&time.clock()==Clock.SECONDS&&time.established()
                &&(missing==Missing.BIND||tracks.keySet().equals(rig.byId().keySet()))
                &&tracks.values().stream().flatMap(t->t.keys().stream()).noneMatch(k->k.outgoing()==Interpolation.UNKNOWN);
    }
    public Rig rig(){return rig;} public String identity(){return identity;}
    public Convention convention(){return convention;} public Missing missing(){return missing;}
    public TimeContract time(){return time;} public Map<String,Track> tracks(){return tracks;}
    public SortedSet<Double> keyTimes(){
        SortedSet<Double> times=new TreeSet<>();times.add(0.0);times.add(time.duration());
        tracks.values().forEach(t->t.keys().forEach(k->times.add(k.time())));
        return Collections.unmodifiableSortedSet(times);
    }
    public SortedSet<Double> jumpTimes(){
        SortedSet<Double> times=new TreeSet<>();
        tracks.values().forEach(t->t.keys().forEach(k->{if(!same(k.left(),k.right()))times.add(k.time());}));
        return Collections.unmodifiableSortedSet(times);
    }
    public boolean supported(){
        return supported;
    }
    public Pose sample(double seconds,Side side){
        seconds=finiteTime(seconds);Objects.requireNonNull(side);
        if(seconds>time.duration())throw new IllegalArgumentException("sample outside clip");
        if(!supported())throw new IllegalArgumentException("unestablished clip contract");
        Map<String,AffineTransform> local=new LinkedHashMap<>();
        for(var j:rig.joints()){
            Track track=tracks.get(j.id());
            AffineTransform m=j.localBind();
            if(track!=null){
                AffineTransform value=track.sample(seconds,side).matrix();
                m=convention==Convention.BIND_POST_DELTA?m.multiply(value):value;
            }
            local.put(j.id(),m);
        }
        return new Pose(rig,local);
    }
    static double finiteTime(double t){
        if(!Double.isFinite(t)||t<0)throw new IllegalArgumentException("invalid time");
        return t==0?0:t;
    }
    static boolean same(Trs a,Trs b){
        // Exact numeric values (signed zero is immaterial). q and -q denote the same orientation.
        return sameVector(a.translation(),b.translation())&&sameVector(a.scale(),b.scale())
                &&((a.rotation().x()==b.rotation().x()&&a.rotation().y()==b.rotation().y()&&a.rotation().z()==b.rotation().z()&&a.rotation().w()==b.rotation().w())
                ||(a.rotation().x()==-b.rotation().x()&&a.rotation().y()==-b.rotation().y()
                &&a.rotation().z()==-b.rotation().z()&&a.rotation().w()==-b.rotation().w()));
    }
    private static boolean sameVector(Vec3 a,Vec3 b){return a.x()==b.x()&&a.y()==b.y()&&a.z()==b.z();}
    private static boolean compatibleScale(Trs a,Trs b){
        return Math.signum(a.scale().x())==Math.signum(b.scale().x())&&Math.signum(a.scale().y())==Math.signum(b.scale().y())
                &&Math.signum(a.scale().z())==Math.signum(b.scale().z());
    }
    private static Vec3 lerp(Vec3 a,Vec3 b,double f){return a.scale(1-f).add(b.scale(f));}
    public static double dot(Quaternion a,Quaternion b){return a.x()*b.x()+a.y()*b.y()+a.z()*b.z()+a.w()*b.w();}
    public static Quaternion negate(Quaternion q){return new Quaternion(-q.x(),-q.y(),-q.z(),-q.w());}
    static Quaternion aligned(Quaternion prev,Quaternion next){return dot(prev,next)<0?negate(next):next;}
    static Quaternion interpolate(Quaternion a,Quaternion b,double f,Interpolation mode){
        if(f==0)return a;if(f==1)return aligned(a,b);
        double d=dot(a,b);
        if(d<0){b=negate(b);d=-d;}
        d=Math.max(0,Math.min(1,d));
        double x=1-f,y=f;
        if(mode==Interpolation.SLERP&&d<.9999999999){
            double theta=Math.acos(d),sin=Math.sin(theta);
            x=Math.sin((1-f)*theta)/sin;y=Math.sin(f*theta)/sin;
        }
        return new Quaternion(x*a.x()+y*b.x(),x*a.y()+y*b.y(),x*a.z()+y*b.z(),x*a.w()+y*b.w());
    }
    static Trs blend(Trs a,Trs b,double f,Interpolation mode){
        return new Trs(lerp(a.translation(),b.translation(),f),interpolate(a.rotation(),b.rotation(),f,mode),lerp(a.scale(),b.scale(),f));
    }
}
