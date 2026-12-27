package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;

/** Finite offline search. A successful composition is not runtime eligibility. */
public final class CommonActionPlanner {
    private CommonActionPlanner(){}
    public enum Status { TECHNICAL_SUCCESS, PROTECTED, PENDING, REJECTED, BUDGET }
    /** Pair allowlists come from the actual selection authority, not similarity.
     * An empty or absent pair set cannot authorize any substitution. */
    public record Policy(long generation,boolean nativeProtected,Map<Action,Set<Key>> allowed) {
        public Policy {
            EnumMap<Action,Set<Key>> copy=new EnumMap<>(Action.class);
            allowed.forEach((a,k)->copy.put(a,Set.copyOf(k)));allowed=Collections.unmodifiableMap(copy);
        }
    }
    public record Budget(int maxCandidates,int maxCombinations,long maxVertexSamples,ClipRetargeter.Options clips) {
        public Budget {
            if(maxCandidates<1||maxCombinations<1||maxVertexSamples<1)throw new IllegalArgumentException("invalid budget");
            Objects.requireNonNull(clips);
        }
        public static Budget defaults(){return new Budget(256,128,10_000_000,ClipRetargeter.Options.defaults(60));}
    }
    public record Failure(List<Key> candidates,String stage,Status status,String reason) {
        public Failure { candidates=List.copyOf(candidates); }
    }
    public record Motion(Choice choice,RigMatch match,ClipRetargeter.Result clip,int cpuSamples,double maxDisplacement) {}
    public record Composition(RigAugmenter.Result rig,MeshSkinner.Result mesh,Map<Action,Motion> motions) {
        public Composition {
            motions=Map.copyOf(motions);
            if(!motions.keySet().equals(EnumSet.allOf(Action.class)))throw new IllegalArgumentException("incomplete composition");
            Rig r=rig.rig().orElseThrow();
            if(mesh.mesh().orElseThrow().rig()!=r||motions.values().stream().anyMatch(m->m.clip().clip().orElseThrow().rig()!=r))
                throw new IllegalArgumentException("different shared rigs");
        }
    }
    public record Result(ActionAssetIndex index,SnapshotFingerprint target,Status status,Optional<Composition> composition,
                         int combinations,long vertexSamples,List<Failure> failures) {
        public Result {failures=List.copyOf(failures);
            if((status==Status.TECHNICAL_SUCCESS)!=composition.isPresent())throw new IllegalArgumentException("non-atomic search");}
    }
    private record Ranked(Choice choice,Canonical source,RigMatch match) {
        RigAugmenter.Request request(){return new RigAugmenter.Request(choice.action(),choice.key().stable(),source.model(),match,choice.required());}
    }
    private static final class Stop extends RuntimeException {
        final Status status;final String stage;
        Stop(Status s,String stage,String reason){super(reason);status=s;this.stage=stage;}
    }
    private static void check(boolean condition,Status s,String stage,String reason){if(!condition)throw new Stop(s,stage,reason);}
    private static final class Search {
        final ActionAssetIndex index;final ModelSnapshot target;final Budget budget;final SnapshotFingerprint fingerprint;
        final List<Failure> failures=new ArrayList<>();int combinations;long vertexSamples;
        Search(ActionAssetIndex index,ModelSnapshot target,Budget budget){
            this.index=index;this.target=target;this.budget=budget;fingerprint=SnapshotFingerprint.of(target);
        }
        Result result(Status s,Composition c){return new Result(index,fingerprint,s,Optional.ofNullable(c),combinations,vertexSamples,failures);}
        void fail(List<Key> keys,String stage,Status status,String reason){failures.add(new Failure(keys,stage,status,reason));}
        List<Ranked> rank(Action action,Policy policy){
            Map<String,Choice> accepted=new HashMap<>();Map<String,Canonical> sources=new HashMap<>();
            List<RigRanker.Candidate> candidates=new ArrayList<>();
            for(PendingChoice candidate:index.pending(action)){
                var allow=policy.allowed().get(action);
                if(action==Action.GUARD_BREAK&&allow==null||allow!=null&&allow.contains(candidate.key()))
                    fail(List.of(candidate.key()),"CONTRACT",Status.PENDING,candidate.reason());
            }
            for(Choice choice:index.choices(action)){
                var allow=policy.allowed().get(action);
                if((action!=Action.GUARD_BREAK||allow!=null)&&(allow==null||!allow.contains(choice.key())))continue;
                String reason=null;
                Asset victim=index.assets().get(choice.victim());
                Asset actor=choice.actor().map(index.assets()::get).orElse(null);
                if(!choice.missing().isEmpty())reason="unknown contract: "+choice.missing();
                else if(victim==null||victim.canonical().isEmpty()||!victim.canonical().orElseThrow().clip().supported())reason="unavailable canonical victim clip";
                else if(action!=Action.GUARD_BREAK&&(actor==null||choice.timing().isEmpty()||
                        (actor.canonical().isEmpty()&&(actor.rawRig().isEmpty()||actor.rawClip().isEmpty()))))reason="unavailable pair actor/timing evidence";
                if(reason!=null){fail(List.of(choice.key()),"CONTRACT",Status.PENDING,reason);continue;}
                Canonical c=victim.canonical().orElseThrow();
                String id=choice.key().stable();accepted.put(id,choice);sources.put(id,c);
                candidates.add(new RigRanker.Candidate(id,c.model()));
            }
            List<Ranked> out=new ArrayList<>();
            for(var tier:RigRanker.rank(target,candidates))for(var row:tier.entries())
                out.add(new Ranked(accepted.get(row.id()),sources.get(row.id()),row.match()));
            if(out.isEmpty())fail(List.of(),"SELECTION",Status.PENDING,"no established allowed "+action+" candidate");
            return out;
        }
        Composition combine(List<Ranked> rows){
            var requests=rows.stream().map(Ranked::request).toList();
            var aug=RigAugmenter.augment(target,requests);
            check(aug.status()==RigAugmenter.Status.SUCCESS,aug.status()==RigAugmenter.Status.PENDING?Status.PENDING:Status.REJECTED,"RIG",aug.reason());
            var mesh=MeshSkinner.build(target,aug);
            check(mesh.status()==MeshSkinner.Status.SUCCESS,switch(mesh.status()){case PENDING->Status.PENDING;case BUDGET->Status.BUDGET;default->Status.REJECTED;},"MESH",mesh.reason());
            Mesh m=mesh.mesh().orElseThrow();Map<Action,Motion> motions=new EnumMap<>(Action.class);
            for(int i=0;i<rows.size();i++){
                var row=rows.get(i);String stage=row.choice.action().name();
                var p=PoseRetargeter.prepare(requests.get(i),aug,row.choice.passiveSource());
                check(p.status()==PoseRetargeter.Status.SUCCESS,p.status()==PoseRetargeter.Status.PENDING?Status.PENDING:Status.REJECTED,stage+"/POSE",p.reason());
                var clip=ClipRetargeter.generate(row.source.clip(),p.plan().orElseThrow(),budget.clips());
                check(clip.status()==ClipRetargeter.Status.SUCCESS,switch(clip.status()){case PENDING->Status.PENDING;case BUDGET->Status.BUDGET;default->Status.REJECTED;},stage+"/CLIP",clip.reason());
                PoseClip c=clip.clip().orElseThrow();
                check(c.time().equals(row.source.clip().time()),Status.REJECTED,stage+"/TIME","changed time contract");
                TreeSet<Double> probes=new TreeSet<>(c.keyTimes());Double prev=null;
                for(double t:c.keyTimes()){if(prev!=null)probes.add(prev+(t-prev)*.5);prev=t;}
                var jumps=c.jumpTimes();
                long count=(long)probes.size()+jumps.size(), vertices=m.vertices().size();
                check(vertices==0||count<=(budget.maxVertexSamples()-vertexSamples)/vertices,Status.BUDGET,stage+"/CPU","vertex sample budget");
                vertexSamples+=count*vertices;double max=0;
                for(double t:probes){
                    max=Math.max(max,CpuSkinner.deform(m,c.sample(t,PoseClip.Side.RIGHT)).maxDisplacement());
                    if(jumps.contains(t))max=Math.max(max,CpuSkinner.deform(m,c.sample(t,PoseClip.Side.LEFT)).maxDisplacement());
                }
                motions.put(row.choice.action(),new Motion(row.choice,row.match,clip,(int)count,max));
            }
            return new Composition(aug,mesh,motions);
        }
    }
    public static Result search(ActionAssetIndex index,ModelSnapshot target,Policy policy,Budget budget){
        Objects.requireNonNull(index);Objects.requireNonNull(target);Objects.requireNonNull(policy);Objects.requireNonNull(budget);
        Search s=new Search(index,target,budget);
        if(policy.generation()!=index.generation()){s.fail(List.of(),"GENERATION",Status.PENDING,"stale selection");return s.result(Status.PENDING,null);}
        if(policy.nativeProtected())return s.result(Status.PROTECTED,null);
        if(!index.complete()){s.fail(List.of(),"INDEX",Status.PENDING,"incomplete registration inventory");return s.result(Status.PENDING,null);}
        long n=0;for(Action a:Action.values())n+=(long)index.choices(a).size()+index.pending(a).size();
        if(n>budget.maxCandidates()){s.fail(List.of(),"INDEX",Status.BUDGET,"candidate budget");return s.result(Status.BUDGET,null);}
        var g=s.rank(Action.GUARD_BREAK,policy);var e=s.rank(Action.EXECUTION,policy);var a=s.rank(Action.ASSASSINATION,policy);
        if(g.isEmpty()||e.isEmpty()||a.isEmpty())return s.result(Status.PENDING,null);
        for(Ranked x:g)for(Ranked y:e)for(Ranked z:a){
            if(s.combinations>=budget.maxCombinations()){s.fail(List.of(),"SEARCH",Status.BUDGET,"combination budget");return s.result(Status.BUDGET,null);}
            s.combinations++;var rows=List.of(x,y,z);var keys=rows.stream().map(r->r.choice.key()).toList();
            try{return s.result(Status.TECHNICAL_SUCCESS,s.combine(rows));}
            catch(Stop f){s.fail(keys,f.stage,f.status,f.getMessage());if(f.status==Status.BUDGET&&f.stage.endsWith("/CPU"))return s.result(Status.BUDGET,null);}
            catch(IllegalArgumentException|ArithmeticException f){s.fail(keys,"NUMERIC",Status.REJECTED,String.valueOf(f.getMessage()));}
        }
        Status status=s.failures.stream().anyMatch(f->f.status()==Status.BUDGET)?Status.BUDGET:
                s.failures.stream().anyMatch(f->f.status()==Status.PENDING)?Status.PENDING:Status.REJECTED;
        return s.result(status,null);
    }
}
