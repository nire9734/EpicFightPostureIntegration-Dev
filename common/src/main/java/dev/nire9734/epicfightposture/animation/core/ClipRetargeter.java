package dev.nire9734.epicfightposture.animation.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Offline single-clip precomputation; results own immutable tracks, not EF runtime state. */
public final class ClipRetargeter {
    private ClipRetargeter(){}
    public enum Status { SUCCESS, PENDING, REJECTED, BUDGET }
    public record Options(int hz,int maxSamples,long maxValues){
        public Options{
            if(hz<1||hz>240||maxSamples<1||maxSamples>20_000||maxValues<1||maxValues>2_000_000)
                throw new IllegalArgumentException("invalid sampling budget");
        }
        public static Options defaults(int hz){return new Options(hz,20_000,2_000_000);}
    }
    public record Identity(String sourceDigest,String targetRigDigest,String planDigest,int hz,String schema) {}
    public record Error(int probes,double maxModelPosition,double maxModelRotation,double maxLocalRotation,double maxSegmentDrift) {}
    public record Report(int knots,int jumps,int transformedPoses,Error midpointError,
                         double maxContinuousSamplePosition,double maxContinuousSampleRotation,
                         double maxJumpPosition,double maxJumpRotation) {}
    public record Result(Status status,Optional<PoseClip> clip,Optional<Identity> identity,Optional<Report> report,String reason){}
    private static final class Stop extends IllegalArgumentException {
        final Status status;
        Stop(Status status,String reason){super(reason);this.status=status;}
    }
    private static void require(boolean ok,Status status,String reason){if(!ok)throw new Stop(status,reason);}
    public static Result generate(PoseClip source,PoseRetargeter.Plan plan,Options options){
        try{return compute(source,plan,options);}
        catch(Stop s){return new Result(s.status,Optional.empty(),Optional.empty(),Optional.empty(),s.getMessage());}
        catch(IllegalArgumentException|ArithmeticException e){return new Result(Status.REJECTED,Optional.empty(),Optional.empty(),Optional.empty(),String.valueOf(e.getMessage()));}
    }
    public static SortedSet<Double> schedule(PoseClip clip,Options options){
        TreeSet<Double> times=new TreeSet<>(clip.keyTimes());
        for(var e:clip.time().events())times.add(e.time());
        double count=clip.time().duration()*options.hz();
        require(Double.isFinite(count)&&count<=options.maxSamples(),Status.BUDGET,"regular sample budget");
        // Integer indices: never accumulate floating point interval drift. Exact original
        // times (including near grid times) are never rounded or replaced.
        for(int i=1;i<=Math.floor(count);i++){
            double t=(double)i/options.hz();if(t<clip.time().duration())times.add(t);
        }
        require(times.size()<=options.maxSamples(),Status.BUDGET,"union sample budget");
        return Collections.unmodifiableSortedSet(times);
    }
    private static Pose converted(PoseClip src,PoseRetargeter.Plan plan,double time,PoseClip.Side side){
        var r=PoseRetargeter.transform(plan,src.sample(time,side));
        require(r.status()==PoseRetargeter.Status.SUCCESS,r.status()==PoseRetargeter.Status.PENDING?Status.PENDING:Status.REJECTED,
                "sample "+time+" "+side+": "+r.reason());
        return r.pose().orElseThrow();
    }
    private static Result compute(PoseClip source,PoseRetargeter.Plan plan,Options options){
        require(source.rig()==plan.source(),Status.REJECTED,"source rig does not own plan");
        require(source.supported(),Status.PENDING,"clip clock/interpolation/coordinates/missing track not established");
        // The finite F5 passive contract must hold on the whole source curve, not merely grid samples.
        for(String id:plan.passiveSource()){
            var track=source.tracks().get(id);if(track==null)continue;
            AffineTransform bind=plan.source().byId().get(id).localBind();
            for(var k:track.keys())for(Trs v:List.of(k.left(),k.right())){
                AffineTransform m=source.convention()==PoseClip.Convention.BIND_POST_DELTA?bind.multiply(v.matrix()):v.matrix();
                require(equalMatrix(m,bind),Status.PENDING,"passive source track has authored action: "+id);
            }
        }
        SortedSet<Double> times=schedule(source,options),jumps=source.jumpTimes();
        long poseCount=(long)times.size()+jumps.size();
        require(poseCount<=options.maxSamples()&&poseCount*(plan.source().joints().size()+plan.target().joints().size())<=options.maxValues(),
                Status.BUDGET,"joint/sample value budget");
        Map<String,List<PoseClip.Key>> frames=new TreeMap<>();for(var j:plan.target().joints())frames.put(j.id(),new ArrayList<>());
        Map<String,Quaternion> last=new HashMap<>();
        Pose previous=null;double maxD=0,maxR=0,jumpD=0,jumpR=0;
        for(double time:times){
            Pose right=converted(source,plan,time,PoseClip.Side.RIGHT);
            Pose left=jumps.contains(time)?converted(source,plan,time,PoseClip.Side.LEFT):right;
            if(previous!=null){
                var c=PoseRetargeter.continuity(previous,left);maxD=Math.max(maxD,c.maxModelTranslation());maxR=Math.max(maxR,c.maxModelRotation());
            }
            if(left!=right){
                var c=PoseRetargeter.continuity(left,right);jumpD=Math.max(jumpD,c.maxModelTranslation());jumpR=Math.max(jumpR,c.maxModelRotation());
            }
            for(String id:plan.target().parentFirst()){
                Trs a=Trs.fromMatrix(left.local().get(id)),b=left==right?a:Trs.fromMatrix(right.local().get(id));
                Quaternion q=last.get(id);
                if(q!=null)a=align(a,q);
                b=left==right?a:align(b,a.rotation());
                last.put(id,b.rotation());
                frames.get(id).add(new PoseClip.Key(time,a,b,PoseClip.Interpolation.SLERP));
            }
            previous=right;
        }
        Map<String,PoseClip.Track> tracks=new TreeMap<>();frames.forEach((id,f)->tracks.put(id,new PoseClip.Track(f)));
        Identity key=new Identity(digest(source),SnapshotFingerprint.rigOf(plan.target()),digest(plan),options.hz(),"efpi.f6.clip.v1");
        PoseClip target=new PoseClip(plan.target(),key.sourceDigest()+":"+key.planDigest()+":"+options.hz(),
                PoseClip.Convention.ABSOLUTE_LOCAL,PoseClip.Missing.UNKNOWN,source.time(),tracks);
        List<Double> probes=new ArrayList<>();Double prev=null;
        for(double time:times){
            if(prev!=null){double mid=prev+(time-prev)*.5;if(mid>prev&&mid<time)probes.add(mid);}
            prev=time;
        }
        Error error=measure(source,plan,target,probes,options);
        // Numeric dimension invariant, not a visual quality threshold. For generated local translation,
        // linear interpolation cannot preserve a nonzero constant length between differing vectors.
        for(var j:target.rig().joints()){
            if(j.parentId().isEmpty()||target.rig().byId().get(j.parentId().orElseThrow()).role()==Rig.Role.MANAGEMENT_ROOT)continue;
            var ks=target.tracks().get(j.id()).keys();
            double tolerance=1e-8*Math.max(1,j.localBind().translation().length());
            for(int i=1;i<ks.size();i++)
                require(ks.get(i-1).right().translation().subtract(ks.get(i).left().translation()).length()<=tolerance,
                        Status.PENDING,"interpolated physical joint translation not dimension-certified: "+j.id());
        }
        require(error.maxSegmentDrift()<=1e-8*Math.max(1,maxSegmentLength(plan.target())),Status.PENDING,"interpolated segment length drift");
        return new Result(Status.SUCCESS,Optional.of(target),Optional.of(key),Optional.of(new Report(times.size(),jumps.size(),
                (int)poseCount,error,maxD,maxR,jumpD,jumpR)),"finite precomputed visual clip; no runtime admission");
    }
    private static Trs align(Trs t,Quaternion reference){
        return new Trs(t.translation(),PoseClip.aligned(reference,t.rotation()),t.scale());
    }
    private static boolean equalMatrix(AffineTransform a,AffineTransform b){
        return close(a.columnX(),b.columnX())&&close(a.columnY(),b.columnY())&&close(a.columnZ(),b.columnZ())&&close(a.translation(),b.translation());
    }
    private static boolean close(Vec3 a,Vec3 b){return a.subtract(b).length()<=1e-10*Math.max(1,a.length());}
    private static double length(Rig r,String id){
        return r.modelBind().get(id).translation().subtract(r.modelBind().get(r.byId().get(id).parentId().orElseThrow()).translation()).length();
    }
    private static double maxSegmentLength(Rig r){
        double max=0;for(var j:r.joints())if(j.parentId().isPresent())max=Math.max(max,length(r,j.id()));return max;
    }
    /** Compare generated interpolation to fresh F5 conversion at common independent probe times.
     * Explicit event/keys can be included by caller; both sides of source jumps are evaluated if present. */
    public static Error measure(PoseClip source,PoseRetargeter.Plan plan,PoseClip generated,Collection<Double> probes,Options options){
        require(source.rig()==plan.source()&&generated.rig()==plan.target()&&generated.time().equals(source.time()),Status.REJECTED,"probe clip/plan mismatch");
        require(probes.size()<=options.maxSamples(),Status.BUDGET,"probe budget");
        TreeSet<Double> ordered=new TreeSet<>();
        for(double d:probes){d=PoseClip.finiteTime(d);require(d<=source.time().duration(),Status.REJECTED,"probe outside clip");ordered.add(d);}
        var jumps=source.jumpTimes();long count=(long)ordered.size()+ordered.stream().filter(jumps::contains).count();
        require(count<=options.maxSamples()&&count*(source.rig().joints().size()+generated.rig().joints().size())<=options.maxValues(),Status.BUDGET,"probe value budget");
        int n=0;double d=0,r=0,l=0,drift=0;
        for(double time:ordered)for(PoseClip.Side side:jumps.contains(time)?PoseClip.Side.values():new PoseClip.Side[]{PoseClip.Side.RIGHT}){
            Pose exact=converted(source,plan,time,side),approx=generated.sample(time,side);
            var c=PoseRetargeter.continuity(exact,approx);
            d=Math.max(d,c.maxModelTranslation());r=Math.max(r,c.maxModelRotation());l=Math.max(l,c.maxLocalRotation());n++;
            for(var j:generated.rig().joints())if(j.parentId().isPresent()&&generated.rig().byId().get(j.parentId().orElseThrow()).role()!=Rig.Role.MANAGEMENT_ROOT){
                double len=approx.model().get(j.id()).translation().subtract(approx.model().get(j.parentId().orElseThrow()).translation()).length();
                drift=Math.max(drift,Math.abs(len-length(generated.rig(),j.id())));
            }
        }
        return new Error(n,d,r,l,drift);
    }
    public static String digest(PoseClip clip){
        return hash("efpi.f6.source.v1",w->{
            w.s(clip.identity());w.s(SnapshotFingerprint.rigOf(clip.rig()));w.s(clip.convention().name());w.s(clip.missing().name());
            var t=clip.time();w.s(t.clock().name());w.d(t.duration());w.s(t.authority());w.s(t.start());w.s(t.end());w.b(t.repeat());w.b(t.established());w.i(t.events().size());
            for(var e:t.events()){w.d(e.time());w.s(e.id());w.s(e.contract());}
            w.i(clip.tracks().size());
            for(var e:clip.tracks().entrySet()){w.s(e.getKey());w.i(e.getValue().keys().size());
                for(var k:e.getValue().keys()){w.d(k.time());w.trs(k.left());w.trs(k.right());w.s(k.outgoing().name());}}
        });
    }
    public static String digest(PoseRetargeter.Plan plan){
        return hash("efpi.f5.plan.v1",w->{
            w.s(SnapshotFingerprint.rigOf(plan.source()));w.s(SnapshotFingerprint.rigOf(plan.target()));
            w.i(plan.mapping().size());new TreeMap<>(plan.mapping()).forEach((a,b)->{w.s(a);w.s(b);});
            w.i(plan.passiveSource().size());new TreeSet<>(plan.passiveSource()).forEach(w::s);
            w.i(plan.virtualBases().size());new TreeMap<>(plan.virtualBases()).forEach((id,v)->{
                w.s(id);w.s(v.targetId());w.vec(v.sourceTangent());w.vec(v.targetTangent());w.q(v.sourceFrame());w.q(v.targetFrame());w.s(v.owner());
                w.i(v.faceIndices().size());v.faceIndices().forEach(w::i);
            });
        });
    }
    private static String hash(String domain,java.util.function.Consumer<Writer> consumer){
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(DataOutputStream out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),md))){
                Writer w=new Writer(out);w.s(domain);consumer.accept(w);
            }
            return HexFormat.of().formatHex(md.digest());
        }catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private record Writer(DataOutputStream out){
        void i(int n){try{out.writeInt(n);}catch(IOException e){throw new UncheckedIOException(e);}}
        void b(boolean x){i(x?1:0);}
        void d(double x){try{out.writeLong(Double.doubleToLongBits(x));}catch(IOException e){throw new UncheckedIOException(e);}}
        void s(String s){byte[] b=s.getBytes(StandardCharsets.UTF_8);i(b.length);try{out.write(b);}catch(IOException e){throw new UncheckedIOException(e);}}
        void vec(Vec3 v){d(v.x());d(v.y());d(v.z());}
        void q(Quaternion q){d(q.x());d(q.y());d(q.z());d(q.w());}
        void trs(Trs t){vec(t.translation());q(t.rotation());vec(t.scale());}
    }
}
