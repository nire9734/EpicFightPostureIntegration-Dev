package dev.nire9734.epicfightposture.animation.core;

import java.util.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;

/** Detached inventory. Registration evidence is not a transferable execution contract. */
public final class ActionAssetIndex {
    public record Key(String provider,String id) implements Comparable<Key> {
        public Key { Evidence.requireId(provider,"provider"); Evidence.requireId(id,"registry id"); }
        public String stable(){return provider.length()+":"+provider+id;}
        @Override public int compareTo(Key b){int c=provider.compareTo(b.provider);return c!=0?c:id.compareTo(b.id);}
    }
    public record Canonical(ModelSnapshot model,PoseClip clip) {
        public Canonical { Objects.requireNonNull(model);Objects.requireNonNull(clip);
            if(clip.rig()!=model.rig())throw new IllegalArgumentException("clip rig identity mismatch"); }
        public String rigFingerprint(){return SnapshotFingerprint.rigOf(model.rig());}
        public String clipFingerprint(){return ClipRetargeter.digest(clip);}
    }
    public record Asset(Key key,Optional<String> rawRig,Optional<String> rawClip,
                        Optional<Canonical> canonical,String evidence) {
        public Asset { Objects.requireNonNull(key);Objects.requireNonNull(rawRig);Objects.requireNonNull(rawClip);
            Objects.requireNonNull(canonical);Evidence.requireId(evidence,"registration evidence");
            rawRig.ifPresent(x->Evidence.requireId(x,"raw rig"));rawClip.ifPresent(x->Evidence.requireId(x,"raw clip")); }
    }
    public enum Role { EF_DECLARED, EFPI_DECLARED, PATCH_OBSERVED, CE_REGISTERED_PAIR, EXPLICIT_PROVIDER }
    public enum Fact { ROLE, SELECTION, PARTICIPANTS, CONDITIONS, TIME, EVENTS, DIRECTION, DAMAGE, DEATH, REUSE, REQUIREMENTS, REGISTERED_TIMING, SOURCE_DEATH }
    public record PairTiming(Vec3 offset,double rotationOffset,int totalTicks) {
        public PairTiming {Objects.requireNonNull(offset);if(!Double.isFinite(rotationOffset)||totalTicks<0)
            throw new IllegalArgumentException("invalid pair timing");}
    }
    public record Choice(Key key,Action action,Key victim,Optional<Key> actor,Role role,
                         Map<Fact,Evidence.Observation<String>> facts,Optional<PairTiming> timing,
                         List<RigAugmenter.Required> required,Set<String> passiveSource) {
        public Choice {
            Objects.requireNonNull(key);Objects.requireNonNull(action);Objects.requireNonNull(victim);
            Objects.requireNonNull(actor);Objects.requireNonNull(role);Objects.requireNonNull(timing);
            facts=Map.copyOf(facts);required=List.copyOf(required);passiveSource=Set.copyOf(passiveSource);
            if(action==Action.GUARD_BREAK?(actor.isPresent()||timing.isPresent()||role==Role.CE_REGISTERED_PAIR):
                    (actor.isEmpty()||role!=Role.CE_REGISTERED_PAIR&&role!=Role.EXPLICIT_PROVIDER))
                throw new IllegalArgumentException("role/pair mismatch");
        }
        public Evidence.Observation<String> fact(Fact f){
            return facts.getOrDefault(f,Evidence.Observation.unknown(new Evidence(Evidence.Origin.UNKNOWN,key.provider(),"not established: "+f)));
        }
        public List<Fact> missing(){
            return Arrays.stream(Fact.values()).filter(f->f!=Fact.REGISTERED_TIMING&&f!=Fact.SOURCE_DEATH).filter(f->{var x=fact(f);return x.state()!=Evidence.Observation.State.PRESENT
                    ||x.evidence().origin()!=Evidence.Origin.AUTHORED||x.value().orElse("").isBlank();}).toList();
        }
    }
    /** A registered role/type whose participant references have not resolved.
     * Never promoted to a runnable Choice by fabricating placeholder asset IDs. */
    public record PendingChoice(Key key,Action action,Role role,Optional<Key> victimReference,
                                Optional<Key> actorReference,Optional<PairTiming> timing,String reason) {
        public PendingChoice {
            Objects.requireNonNull(key);Objects.requireNonNull(action);Objects.requireNonNull(role);
            Objects.requireNonNull(victimReference);Objects.requireNonNull(actorReference);Objects.requireNonNull(timing);
            Evidence.requireId(reason,"pending reason");
        }
    }
    private final long generation;
    private final Map<Key,Asset> assets;
    private final Map<Action,List<Choice>> choices;
    private final List<PendingChoice> pending;
    private final List<String> issues;
    private final boolean complete;
    public ActionAssetIndex(long generation,Collection<Asset> assets,Collection<Choice> choices,List<String> issues,boolean complete){
        this(generation,assets,choices,List.of(),issues,complete);
    }
    public ActionAssetIndex(long generation,Collection<Asset> assets,Collection<Choice> choices,
                            Collection<PendingChoice> pending,List<String> issues,boolean complete){
        if(generation<0)throw new IllegalArgumentException("negative generation");
        this.generation=generation;this.issues=List.copyOf(issues);this.complete=complete;
        TreeMap<Key,Asset> a=new TreeMap<>();
        for(Asset x:assets)if(a.putIfAbsent(x.key(),x)!=null)throw new IllegalArgumentException("duplicate asset "+x.key());
        this.assets=Collections.unmodifiableMap(a);
        EnumMap<Action,List<Choice>> c=new EnumMap<>(Action.class);
        for(Action action:Action.values()){
            TreeMap<Key,Choice> ordered=new TreeMap<>();
            for(Choice x:choices)if(x.action()==action&&ordered.putIfAbsent(x.key(),x)!=null)
                throw new IllegalArgumentException("duplicate choice "+x.key());
            c.put(action,List.copyOf(ordered.values()));
        }
        this.choices=Collections.unmodifiableMap(c);
        this.pending=pending.stream().sorted(Comparator.comparing(PendingChoice::action).thenComparing(PendingChoice::key)).toList();
        for(Action action:Action.values()){
            Set<Key> keys=new HashSet<>();c.get(action).forEach(x->keys.add(x.key()));
            for(PendingChoice x:this.pending)if(x.action()==action&&!keys.add(x.key()))
                throw new IllegalArgumentException("duplicate pending choice "+x.key());
        }
    }
    public long generation(){return generation;}
    public Map<Key,Asset> assets(){return assets;}
    public List<Choice> choices(Action a){return choices.get(a);}
    public List<PendingChoice> pending(Action a){return pending.stream().filter(x->x.action()==a).toList();}
    public List<String> issues(){return issues;}
    public boolean complete(){return complete;}
    /** Enrichment is an explicit, same-generation authority operation performed before
     * publication. It cannot add or change the observed role, participants or pair timing.
     * The original index instance is the witness; caller must not carry facts across reloads. */
    public ActionAssetIndex withContract(Choice observed,Map<Fact,Evidence.Observation<String>> supplied,
                                         List<RigAugmenter.Required> required,Set<String> passive){
        if(choices(observed.action()).stream().noneMatch(x->x==observed))
            throw new IllegalArgumentException("foreign/stale observed candidate");
        var facts=new EnumMap<Fact,Evidence.Observation<String>>(Fact.class);facts.putAll(observed.facts());
        for(var e:supplied.entrySet()){
            var old=facts.get(e.getKey());
            if(old!=null&&old.state()!=Evidence.Observation.State.UNKNOWN&&!old.equals(e.getValue()))
                throw new IllegalArgumentException("cannot rewrite observed fact "+e.getKey());
            facts.put(e.getKey(),e.getValue());
        }
        var all=new ArrayList<Choice>();
        for(Action a:Action.values())for(Choice x:choices(a))all.add(x==observed?
                new Choice(x.key(),x.action(),x.victim(),x.actor(),x.role(),facts,x.timing(),required,passive):x);
        return new ActionAssetIndex(generation,assets.values(),all,pending,issues,complete);
    }
    /** Publication boundary for an integration caller; no runtime hooks in FOUNDATION. */
    public static final class Catalog {
        private ActionAssetIndex current;
        public synchronized void publish(ActionAssetIndex next){
            Objects.requireNonNull(next);
            if(current!=null&&next.generation<=current.generation)throw new IllegalArgumentException("stale generation");
            current=next;
        }
        public synchronized Optional<ActionAssetIndex> current(){return Optional.ofNullable(current);}
        public synchronized boolean isCurrent(ActionAssetIndex index){return current==index;}
        public synchronized boolean isCurrent(CommonActionPlanner.Result result){return current!=null&&result.index()==current;}
    }
}
