package dev.nire9734.epicfightposture.animation.registry;

import dev.nire9734.epicfightposture.animation.GolemAnimations;
import dev.nire9734.epicfightposture.animation.core.*;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.gameasset.Animations;
import java.util.*;
import static dev.nire9734.epicfightposture.animation.core.ActionAssetIndex.*;
import static dev.nire9734.epicfightposture.animation.core.RigAugmenter.Action;

/** Read-only registration boundary. Call after registration/reload on the owning
 * thread. No resolver invocation, native mutation, runtime registration or playback. */
public final class RegisteredActionReader {
    private RegisteredActionReader(){}
    private static final int MAX_ASSETS=4096,MAX_PAIRS=1024;
    private static final int MAX_PREPARATION_CLIPS=128;
    /** Explicit, independently witnessed source-frame and time contract, pinned to
     * the current raw digest. None is synthesized from a resource name. */
    public record Binding(String rawRig,String rawClip,ModelSnapshot model,Map<String,String> nativeToCore,PoseClip.TimeContract time){
        public Binding {Objects.requireNonNull(rawRig);Objects.requireNonNull(rawClip);Objects.requireNonNull(model);
            nativeToCore=Map.copyOf(nativeToCore);Objects.requireNonNull(time);}
    }
    public static ActionAssetIndex capture(long generation){return capture(generation,Map.of());}
    public record ObservedGuard(AssetAccessor<? extends StaticAnimation> accessor,String witness){
        public ObservedGuard {Objects.requireNonNull(accessor);if(witness==null||witness.isBlank())throw new IllegalArgumentException("missing patch observation");}
    }
    public static ActionAssetIndex capture(long generation,Map<Key,Binding> bindings){
        return capture(generation,bindings,List.of());
    }
    public static ActionAssetIndex capture(long generation,Map<Key,Binding> bindings,List<ObservedGuard> observedGuards){
        return captureInternal(generation,bindings,observedGuards,false,null);
    }
    /** Explicit pre-publication inventory: only declared/registered action participants
     * are inspected, with a separate count cap. No target Patch or resolver required.
     * No bindings or execution contracts are synthesized from registrations. */
    public static ActionAssetIndex captureForPreparation(long generation){
        return capturePreparationEvidence(generation).index();
    }
    /** Detached source data, not an established time or reuse contract. */
    public record NativeSource(ModelSnapshot model,String rawRig,String rawClip,double rawSeconds,int tracks,long keys) {
        public NativeSource {
            Objects.requireNonNull(model);Objects.requireNonNull(rawRig);Objects.requireNonNull(rawClip);
            if(!Double.isFinite(rawSeconds)||rawSeconds<0||tracks<1||keys<tracks)
                throw new IllegalArgumentException("invalid native source metadata");
        }
    }
    public record PreparationEvidence(ActionAssetIndex index,Map<Key,NativeSource> sources) {
        public PreparationEvidence {
            Objects.requireNonNull(index);
            sources=Collections.unmodifiableMap(new TreeMap<>(sources));
            for(var e:sources.entrySet()){
                var a=index.assets().get(e.getKey());var n=e.getValue();
                if(a==null||n.model().generation()!=index.generation()
                        ||!n.model().modelId().equals(e.getKey().id())
                        ||!a.rawRig().equals(Optional.of(n.rawRig()))||!a.rawClip().equals(Optional.of(n.rawClip())))
                    throw new IllegalArgumentException("stale native source evidence");
            }
        }
        /** No provider-authorized selection domain has been established at this boundary.
         * Explicit empty sets for ALL actions (including the guard default) are intentional. */
        public CommonActionPlanner.Result assessWithoutAuthority(ModelSnapshot target,boolean nativeProtected){
            return CommonActionPlanner.search(index,target,new CommonActionPlanner.Policy(index.generation(),nativeProtected,
                    Map.of(Action.GUARD_BREAK,Set.of(),Action.EXECUTION,Set.of(),Action.ASSASSINATION,Set.of())),
                    CommonActionPlanner.Budget.defaults());
        }
    }
    public static PreparationEvidence capturePreparationEvidence(long generation){
        var sources=new TreeMap<Key,NativeSource>();
        var index=captureInternal(generation,Map.of(),List.of(),true,sources);
        return new PreparationEvidence(index,sources);
    }
    private static ActionAssetIndex captureInternal(long generation,Map<Key,Binding> bindings,
            List<ObservedGuard> observedGuards,boolean preparation,Map<Key,NativeSource> sources){
        var assets=new TreeMap<Key,Asset>();var choices=new ArrayList<Choice>();var pending=new ArrayList<PendingChoice>();var issues=new ArrayList<String>();boolean complete=true;
        var refs=new TreeMap<Key,AssetAccessor<? extends StaticAnimation>>();
        try{
            var registered=AnimationManager.getInstance().getAnimations(a->true);
            if(registered.size()>MAX_ASSETS)throw new IllegalArgumentException("EF inventory budget");
            for(var e:registered.entrySet()){
                try{
                    var a=e.getValue();Key k=registeredKey(a);
                    if(!e.getKey().equals(a.registryName())||refs.putIfAbsent(k,a)!=null)throw new IllegalArgumentException("registry identity mismatch");
                }catch(RuntimeException|LinkageError e1){issues.add("EF entry: "+e.getKey()+": "+e1.getClass().getSimpleName());complete=false;}
            }
            if(!preparation)for(var e:refs.entrySet())assets.put(e.getKey(),inspect(e.getKey(),e.getValue(),bindings.get(e.getKey())));
        }catch(RuntimeException|LinkageError ex){issues.add("EF inventory: "+ex.getClass().getSimpleName()+": "+ex.getMessage());complete=false;}
        try{
            var guards=Arrays.<AssetAccessor<? extends StaticAnimation>>asList(Animations.BIPED_COMMON_NEUTRALIZED,Animations.ENDERMAN_NEUTRALIZED,
                    Animations.VEX_NEUTRALIZED,Animations.SPIDER_NEUTRALIZED,Animations.DRAGON_NEUTRALIZED,Animations.WITHER_NEUTRALIZED);
            var names=List.of("BIPED_COMMON_NEUTRALIZED","ENDERMAN_NEUTRALIZED","VEX_NEUTRALIZED","SPIDER_NEUTRALIZED","DRAGON_NEUTRALIZED","WITHER_NEUTRALIZED");
            for(int i=0;i<guards.size();i++)
                guard(guards.get(i),Role.EF_DECLARED,names.get(i),refs,choices,issues);
            guard(GolemAnimations.GOLEM_NEUTRALIZED,Role.EFPI_DECLARED,"GOLEM_NEUTRALIZED",refs,choices,issues);
            for(var g:observedGuards){
                // The owning integration caller supplies the observed NEUTRALIZE
                // selection; never run a patch callback during discovery.
                var k=known(g.accessor(),refs);
                if(choices.stream().noneMatch(c->c.action()==Action.GUARD_BREAK&&c.key().equals(k)))
                    choices.add(new Choice(k,Action.GUARD_BREAK,k,Optional.empty(),Role.PATCH_OBSERVED,
                            Map.of(Fact.ROLE,observed(k.provider(),"observed patch NEUTRALIZE",g.witness())),Optional.empty(),List.of(),Set.of()));
            }
        }catch(RuntimeException|LinkageError ex){issues.add("guard declarations: "+ex.getClass().getSimpleName());complete=false;}
        try{
            var assassination=Set.copyOf(ExecutionTypeManager.getAssassinationTypeKeys());
            var execution=Set.copyOf(ExecutionTypeManager.getExecutionTypeKeys());
            if((long)assassination.size()+execution.size()>MAX_PAIRS)throw new IllegalArgumentException("CE pair inventory budget");
            for(var id:assassination.stream().sorted(Comparator.comparing(Object::toString)).toList()){
                ExecutionTypeManager.Type type=null;
                try{type=ExecutionTypeManager.getAssassinationType(id);choices.add(pair(id,Action.ASSASSINATION,type,refs,!preparation));}
                catch(RuntimeException|LinkageError e){pending.add(unresolved(id,Action.ASSASSINATION,type,e));issues.add("CE assassination "+id+": "+e.getMessage());}
            }
            for(var id:execution.stream().sorted(Comparator.comparing(Object::toString)).toList()){
                if(assassination.contains(id))continue;
                ExecutionTypeManager.Type type=null;
                try{type=ExecutionTypeManager.getExecutionType(id);choices.add(pair(id,Action.EXECUTION,type,refs,!preparation));}
                catch(RuntimeException|LinkageError e){pending.add(unresolved(id,Action.EXECUTION,type,e));issues.add("CE execution "+id+": "+e.getMessage());}
            }
        }catch(RuntimeException|LinkageError ex){issues.add("CE inventory: "+ex.getClass().getSimpleName()+": "+ex.getMessage());complete=false;}
        if(preparation){
            var participants=new TreeSet<Key>();
            for(var choice:choices){participants.add(choice.victim());choice.actor().ifPresent(participants::add);}
            for(var choice:pending){
                choice.victimReference().filter(refs::containsKey).ifPresent(participants::add);
                choice.actorReference().filter(refs::containsKey).ifPresent(participants::add);
            }
            if(participants.size()>MAX_PREPARATION_CLIPS){
                complete=false;issues.add("preparation participant clip budget: "+participants.size());
            }
            for(var e:refs.entrySet()){
                var k=e.getKey();
                if(participants.size()<=MAX_PREPARATION_CLIPS&&participants.contains(k))
                    assets.put(k,inspect(k,e.getValue(),null,generation,sources));
                else assets.put(k,new Asset(k,Optional.empty(),Optional.empty(),Optional.empty(),
                        "EF registration identity; clip inspection deferred"));
            }
        }
        // An uninitialized registry is not evidence of a complete empty asset set.
        if(refs.isEmpty()){issues.add("no registered EF entries observed");complete=false;}
        return new ActionAssetIndex(generation,assets.values(),choices,pending,issues,complete);
    }
    private static Key key(ResourceLocation id){return new Key(id.getNamespace(),id.toString());}
    private static Key registeredKey(AssetAccessor<? extends StaticAnimation> a){
        if(a==null||a.registryName()==null||AnimationManager.byKey(a.registryName().toString())!=a)
            throw new IllegalArgumentException("unresolved registered accessor");
        return key(a.registryName());
    }
    private static Key known(AssetAccessor<? extends StaticAnimation> a,Map<Key,AssetAccessor<? extends StaticAnimation>> refs){
        Key k=registeredKey(a);if(refs.get(k)!=a)throw new IllegalArgumentException("accessor outside captured inventory");return k;
    }
    private static Evidence.Observation<String> observed(String provider,String detail,String value){
        return Evidence.Observation.present(value,new Evidence(Evidence.Origin.AUTHORED,provider,detail));
    }
    private static void guard(AssetAccessor<? extends StaticAnimation> a,Role role,String declaration,
                              Map<Key,AssetAccessor<? extends StaticAnimation>> refs,List<Choice> choices,List<String> issues){
        try{
            var k=known(a,refs);
            if(choices.stream().anyMatch(c->c.action()==Action.GUARD_BREAK&&c.key().equals(k)))return;
            choices.add(new Choice(k,Action.GUARD_BREAK,k,Optional.empty(),role,
                    Map.of(Fact.ROLE,observed(k.provider(),"declared neutralize accessor",role.name())),Optional.empty(),List.of(),Set.of()));
        }catch(RuntimeException|LinkageError e){issues.add("unresolved "+role+" "+declaration+" reference="+reference(a).map(Key::id).orElse("UNKNOWN"));}
    }
    private static Optional<Key> reference(AssetAccessor<? extends StaticAnimation> accessor){
        try{return accessor==null||accessor.registryName()==null?Optional.empty():Optional.of(key(accessor.registryName()));}
        catch(RuntimeException|LinkageError e){return Optional.empty();}
    }
    private static PendingChoice unresolved(ResourceLocation id,Action action,ExecutionTypeManager.Type type,Throwable failure){
        Optional<Key> victim=Optional.empty(),actor=Optional.empty();Optional<PairTiming> timing=Optional.empty();
        if(type!=null){
            try{victim=reference(type.executedAnimation());actor=reference(type.executionAnimation());}catch(RuntimeException|LinkageError ignored){}
            try{timing=Optional.of(timing(type));}catch(RuntimeException|LinkageError ignored){}
        }
        return new PendingChoice(key(id),action,Role.CE_REGISTERED_PAIR,victim,actor,timing,
                "unresolved registered CE type: "+failure.getClass().getSimpleName()+": "+failure.getMessage());
    }
    static Choice pair(ResourceLocation id,Action action,ExecutionTypeManager.Type type,
                       Map<Key,AssetAccessor<? extends StaticAnimation>> refs){
        return pair(id,action,type,refs,true);
    }
    private static Choice pair(ResourceLocation id,Action action,ExecutionTypeManager.Type type,
                       Map<Key,AssetAccessor<? extends StaticAnimation>> refs,boolean inspectDeath){
        if(type==null)throw new IllegalArgumentException("unresolved pair");
        var actor=known(type.executionAnimation(),refs);var victim=known(type.executedAnimation(),refs);
        var k=key(id);var facts=new EnumMap<Fact,Evidence.Observation<String>>(Fact.class);
        facts.put(Fact.ROLE,observed(k.provider(),"CE registered type key set",action.name()));
        facts.put(Fact.PARTICIPANTS,observed(k.provider(),"CE type actor / victim accessors",actor.stable()+" / "+victim.stable()));
        Optional<PairTiming> timing=Optional.empty();
        try{
            var offset=type.offset();
            if(offset!=null){
                var t=timing(type);
                timing=Optional.of(t);facts.put(Fact.REGISTERED_TIMING,observed(k.provider(),"CE type getters",t.toString()));
            }
        }catch(RuntimeException|LinkageError ignored){/* unknown */}
        if(inspectDeath)try{
            var a=type.executedAnimation().get().getArmature();
            if(a!=null&&!a.isEmpty()){
                var death=type.getDeathAnimation(a.get());
                if(death!=null){
                    var d=known(death,refs);
                    facts.put(Fact.SOURCE_DEATH,observed(k.provider(),"CE death lookup for original victim armature",d.stable()));
                }
            }
        }catch(RuntimeException|LinkageError ignored){/* unknown, not absent */}
        // Resolver/weapon selection, reuse, effects, direction and complete time/death
        // contract are NOT implied by registration or the original armature lookup.
        return new Choice(k,action,victim,Optional.of(actor),Role.CE_REGISTERED_PAIR,facts,timing,List.of(),Set.of());
    }
    /** Bounded scalar report, independent of target ownership or actual selection.
     * A registration inventory does not authorize any candidate for execution. */
    public static List<String> preparationSummary(ActionAssetIndex index){
        var lines=new ArrayList<String>();
        lines.add("PREPUBLICATION generation="+index.generation()+" inventoryComplete="+index.complete()
                +" assets="+index.assets().size()+" issues="+index.issues().size()+" publication=NOT_AUTHORIZED");
        for(Action action:Action.values()){
            var choices=index.choices(action);
            int raw=0,canonical=0,contracts=0;
            var missing=EnumSet.noneOf(Fact.class);
            for(var choice:choices){
                var victim=index.assets().get(choice.victim());
                var actor=choice.actor().map(index.assets()::get).orElse(null);
                if(hasRaw(victim)&&(action==Action.GUARD_BREAK||hasRaw(actor)))raw++;
                if(victim!=null&&victim.canonical().filter(x->x.clip().supported()).isPresent())canonical++;
                var facts=choice.missing();missing.addAll(facts);if(facts.isEmpty())contracts++;
            }
            lines.add(action+" resolved="+choices.size()+" unresolved="+index.pending(action).size()
                    +" rawParticipants="+raw+" canonicalVictims="+canonical+" completeFacts="+contracts
                    +" missingFacts="+missing+" runtimeSelection=NOT_EVALUATED");
        }
        return List.copyOf(lines);
    }
    /** Actual EF API fixture and registered path share the same native geometry/time reader.
     * Raw clip seconds do not establish runtime event/timing semantics. */
    public static NativeSource inspectNativeSource(Key key,long generation,yesman.epicfight.api.model.Armature arm,
            yesman.epicfight.api.animation.AnimationClip raw){
        String rig=EpicFightSkeletonReader.inspect(arm).fingerprint();
        var checked=EpicFightClipAdapter.inspect(rig,raw);
        if(!checked.available())throw new IllegalArgumentException(checked.reason());
        return source(key,generation,arm,rig,AnimationEvidenceDigest.clip(checked.clip()),checked);
    }
    private static NativeSource source(Key key,long generation,yesman.epicfight.api.model.Armature arm,String rig,String clip,
            EpicFightClipAdapter.Inspection checked){
        var data=checked.clip();
        var model=GenericArmatureAdapter.captureNative(arm,key.id(),generation);
        if(data.tracks().keySet().stream().anyMatch(name->arm.searchJointByName(name)==null))
            throw new IllegalArgumentException("track outside native bind");
        long keys=data.tracks().values().stream().mapToLong(List::size).sum();
        return new NativeSource(model,rig,clip,data.seconds(),data.tracks().size(),keys);
    }
    /** Bounded detailed evidence for explicit OP audit, not a periodic log. */
    public static List<String> preparationDetails(PreparationEvidence evidence,int limit){
        if(limit<0||limit>128)throw new IllegalArgumentException("detail budget");
        var index=evidence.index();var lines=new ArrayList<String>();
        for(Action action:Action.values()){
            for(var p:index.pending(action)){
                if(lines.size()>=limit)break;
                lines.add(action+" PENDING "+p.key().stable()+" actor="+p.actorReference()+" victim="+p.victimReference()
                        +" registeredTiming="+p.timing()+" reason="+p.reason());
            }
            for(var c:index.choices(action)){
                if(lines.size()>=limit)break;
                lines.add(action+" "+c.key().stable()+" actor="+c.actor()+" victim="+c.victim().stable()
                        +" registeredTiming="+c.timing()+" missing="+c.missing()
                        +" victimEvidence="+assetEvidence(index,c.victim())
                        +" actorEvidence="+c.actor().map(k->assetEvidence(index,k)).orElse("NOT_APPLICABLE"));
            }
        }
        for(var e:evidence.sources().entrySet()){
            if(lines.size()>=limit)break;
            var n=e.getValue();
            lines.add("SOURCE "+e.getKey().stable()+" rawRig="+n.rawRig()+" rawClip="+n.rawClip()
                    +" canonicalBind="+SnapshotFingerprint.rigOf(n.model().rig())+" joints="+n.model().rig().joints().size()
                    +" rawSeconds="+n.rawSeconds()+" tracks="+n.tracks()+" keys="+n.keys()+" runtimeTime=UNKNOWN");
        }
        for(String issue:index.issues()){
            if(lines.size()>=limit)break;
            lines.add("ISSUE "+issue);
        }
        return List.copyOf(lines);
    }
    private static String assetEvidence(ActionAssetIndex index,Key key){
        var a=index.assets().get(key);
        return a==null?"UNKNOWN":a.evidence();
    }
    private static boolean hasRaw(Asset asset){
        return asset!=null&&asset.rawRig().isPresent()&&asset.rawClip().isPresent();
    }
    /** Typed read-only metadata boundary, also usable before any resolver execution. */
    public static PairTiming timing(ExecutionTypeManager.Type type){
        var o=Objects.requireNonNull(type.offset());
        return new PairTiming(new dev.nire9734.epicfightposture.animation.core.Vec3(o.x,o.y,o.z),type.rotationOffset(),type.totalTick());
    }
    private static Asset inspect(Key k,AssetAccessor<? extends StaticAnimation> accessor,Binding binding){
        return inspect(k,accessor,binding,0,null);
    }
    private static Asset inspect(Key k,AssetAccessor<? extends StaticAnimation> accessor,Binding binding,long generation,Map<Key,NativeSource> sources){
        Optional<String> rig=Optional.empty(),clip=Optional.empty();Optional<Canonical> canonical=Optional.empty();String evidence="EF manager registration identity";
        try{
            var a=accessor.get();
            if(a==null||a.isInvalid()||a.getArmature()==null||a.getArmature().isEmpty())throw new IllegalArgumentException("unavailable animation / armature");
            var arm=a.getArmature().get();
            rig=Optional.of(EpicFightSkeletonReader.inspect(arm).fingerprint());
            var raw=a.getAnimationClip();
            var checked=EpicFightClipAdapter.inspect(rig.orElseThrow(),raw);
            if(checked.available())clip=Optional.of(AnimationEvidenceDigest.clip(checked.clip()));
            else evidence+="; "+checked.reason();
            if(sources!=null&&checked.available()){
                try{sources.put(k,source(k,generation,arm,rig.orElseThrow(),clip.orElseThrow(),checked));}
                catch(RuntimeException|LinkageError ex){evidence+="; native bind unavailable: "+ex.getClass().getSimpleName()+": "+ex.getMessage();}
            }
            if(binding!=null){
                if(!rig.equals(Optional.of(binding.rawRig()))||!clip.equals(Optional.of(binding.rawClip())))
                    evidence+="; stale or unavailable canonical binding";
                else{
                    var read=EpicFightCoreClipReader.read(binding.model(),arm.rootJoint,binding.nativeToCore(),k.stable(),raw,binding.time());
                    canonical=read.clip().map(c->new Canonical(binding.model(),c));evidence+="; "+read.reason();
                }
            }
        }catch(RuntimeException|LinkageError ex){evidence+="; unavailable: "+ex.getClass().getSimpleName()+": "+ex.getMessage();}
        return new Asset(k,rig,clip,canonical,evidence);
    }
}
