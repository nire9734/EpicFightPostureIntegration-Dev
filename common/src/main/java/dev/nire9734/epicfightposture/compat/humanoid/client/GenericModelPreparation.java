package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter;
import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter.Owner;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import java.util.*;
import java.util.function.LongFunction;
import yesman.epicfight.gameasset.Armatures;

/** Read-only renderer discovery, before legacy semantic/humanoid admission.
 * Snapshots are static observations, not live variant or server authority proofs.
 * No patch, meshes, animator or HUD is registered here. */
public final class GenericModelPreparation {

    public enum State { PREPARED, PROTECTED, PENDING, REJECTED, BUDGET }
    public record Entry(String id,long generation,Owner owner,State state,
                        Optional<ModelSnapshot> snapshot,Optional<SnapshotFingerprint> fingerprint,
                        int joints,OptionalDouble bindError,OptionalDouble inverseError,String reason) {}
    private static final int MAX_MODELS=512;
    private static final long MAX_VERTICES=1_000_000;
    private static final Map<String,Entry> entries=new LinkedHashMap<>();
    private static long generation,vertices,overBudget;
    private GenericModelPreparation(){}
    public static synchronized long begin() {
        entries.clear();vertices=0;overBudget=0;return ++generation;
    }
    public static synchronized long generation(){return generation;}
    public static synchronized Map<String,Entry> entries(){return Map.copyOf(entries);}
    public static Evidence.Observation<String> staticVariant(String description) {
        // A renderer's static bake does not establish which per-entity variant is used.
        return Evidence.Observation.unknown(new Evidence(Evidence.Origin.UNKNOWN,"renderer",description));
    }
    public static ModelSnapshot captureModel(Object model,String id,long gen) {
        var variant=staticVariant("static renderer model: "+(model==null?"null":model.getClass().getName()));
        if(model instanceof HierarchicalModel<?> hierarchical)
            return ModelPartSnapshotAdapter.capture(hierarchical,id,variant,gen);
        // HumanoidModel does not expose a common root on these MC versions.
        // Only these actual public part roots, not a fabricated BIPED topology.
        if(model instanceof HumanoidModel<?> h)
            return ModelPartSnapshotAdapter.captureParts(Map.of("head",h.head,"hat",h.hat,"body",h.body,
                    "right_arm",h.rightArm,"left_arm",h.leftArm,"right_leg",h.rightLeg,"left_leg",h.leftLeg),id,variant,gen);
        throw new IllegalArgumentException("no supported static ModelPart roots");
    }
    /** Always records selection outcome; stale observations cannot replace the current generation. */
    public static synchronized Entry observe(String id,long gen,Owner owner,LongFunction<ModelSnapshot> read) {
        Objects.requireNonNull(id);Objects.requireNonNull(owner);Objects.requireNonNull(read);
        if(gen!=generation)return failure(id,gen,owner,State.PENDING,"stale generation");
        if(entries.containsKey(id))return entries.get(id);
        if(entries.size()>=MAX_MODELS||vertices>=MAX_VERTICES){
            overBudget++;
            return failure(id,gen,owner,State.BUDGET,"static discovery budget");
        }
        Entry result;
        ModelSnapshot snapshot=null;
        try {
            snapshot=read.apply(gen);
            if(snapshot.generation()!=gen||!snapshot.modelId().equals(id))
                throw new IllegalArgumentException("capture identity/generation mismatch");
            long count=snapshot.mesh().value().map(m->(long)m.vertices().size()).orElse(0L);
            if(count>MAX_VERTICES-vertices)result=failure(id,gen,owner,State.BUDGET,"vertex budget");
            else {
                vertices+=count;var fp=SnapshotFingerprint.of(snapshot);
                if(owner!=Owner.UNOWNED)result=new Entry(id,gen,owner,State.PROTECTED,Optional.of(snapshot),Optional.of(fp),
                        snapshot.rig().joints().size(),OptionalDouble.empty(),OptionalDouble.empty(),"existing or unverified provider; read only");
                else if(snapshot.mesh().value().filter(m->!m.faces().isEmpty()).isEmpty())result=new Entry(id,gen,owner,State.PENDING,Optional.of(snapshot),Optional.of(fp),
                        snapshot.rig().joints().size(),OptionalDouble.empty(),OptionalDouble.empty(),"mesh unavailable");
                else {
                    try {
                        var built=GenericArmatureAdapter.create("efpi:staged/"+fp.rig(),snapshot);
                        result=new Entry(id,gen,owner,State.PREPARED,Optional.of(snapshot),Optional.of(fp),built.armature().getJointNumber(),
                                OptionalDouble.of(built.maxBindError()),OptionalDouble.of(built.maxInverseError()),"detached EF armature verified; live variant, ownership and execution pending");
                    }catch(RuntimeException|LinkageError ex) {
                        result=new Entry(id,gen,owner,State.REJECTED,Optional.of(snapshot),Optional.of(fp),snapshot.rig().joints().size(),
                                OptionalDouble.empty(),OptionalDouble.empty(),"EF armature rejected: "+ex.getMessage());
                    }
                }
            }
        }catch(RuntimeException|LinkageError|StackOverflowError ex){
            result=failure(id,gen,owner,State.PENDING,ex.getClass().getSimpleName()+": "+Objects.toString(ex.getMessage(),"capture unavailable"));
        }
        entries.put(id,result);return result;
    }
    public static synchronized Optional<GenericArmatureAdapter.Built> instantiate(String id,long gen,SnapshotFingerprint fingerprint,Owner currentOwner) {
        Entry e=entries.get(id);
        if(gen!=generation||e==null||e.generation()!=gen||e.state()!=State.PREPARED||currentOwner!=Owner.UNOWNED||
                !e.fingerprint().filter(fingerprint::equals).isPresent())return Optional.empty();
        return Optional.of(GenericArmatureAdapter.create("efpi:staged/"+fingerprint.rig(),e.snapshot().orElseThrow()));
    }
    /** Registered native assets, not a type->entity assignment or geometry proof. */
    public static void captureNativeAssets(long gen) {
        try {
            var assets=new ArrayList<>(Armatures.entry());
            assets.sort(Comparator.comparing(p->p.getFirst().toString()));
            if(assets.isEmpty())observe("efasset:inventory",gen,Owner.UNKNOWN,g->{throw new IllegalArgumentException("native EF armature inventory empty");});
            for(var pair:assets){
                String id="efasset:"+pair.getFirst();
                observe(id,gen,Owner.PROTECTED,g->GenericArmatureAdapter.captureNative(pair.getSecond().get(),id,g));
            }
        }catch(RuntimeException|LinkageError unavailable){
            observe("efasset:inventory",gen,Owner.UNKNOWN,g->{throw new IllegalArgumentException("native EF armature inventory unavailable",unavailable);});
        }
    }
    public static synchronized void logDiagnostics(org.slf4j.Logger logger) {
        if(!Boolean.getBoolean("efpi.runtimeDiagnostics"))return;
        Map<State,Long> counts=new EnumMap<>(State.class);
        entries.values().forEach(e->counts.merge(e.state(),1L,Long::sum));
        logger.info("EFPI I1 static generation={} models={} vertices={} states={} omittedBudget={}",generation,entries.size(),vertices,counts,overBudget);
        for(Entry e:entries.values())logger.info("EFPI I1 MODEL id={} generation={} owner={} state={} fingerprint={} joints={} bind={} inverse={} reason={}",
                e.id(),e.generation(),e.owner(),e.state(),e.fingerprint().map(Object::toString).orElse("unknown"),e.joints(),e.bindError(),e.inverseError(),e.reason());
    }
    private static Entry failure(String id,long gen,Owner owner,State state,String reason) {
        return new Entry(id,gen,owner,state,Optional.empty(),Optional.empty(),0,OptionalDouble.empty(),OptionalDouble.empty(),reason);
    }
}
