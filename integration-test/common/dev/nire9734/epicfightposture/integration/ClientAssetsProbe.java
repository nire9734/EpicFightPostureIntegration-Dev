package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.animation.registry.RegisteredActionReader;
import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.Minecraft;
import yesman.epicfight.api.animation.AnimationManager;
import net.minecraft.client.model.SilverfishModel;
import net.minecraft.client.model.IllagerModel;
import dev.nire9734.epicfightposture.compat.humanoid.client.GenericModelPreparation;
import net.minecraft.client.model.geom.ModelLayers;

/** Opt-in title-screen client audit; no world creation, network connection or gameplay mutation. */
final class ClientAssetsProbe {
    private static boolean done;
    private static String lastStage="";
    private static void log(String line){System.out.println("[EFPI-INTEGRATION] "+line);}
    static void tick(){
        if(done||!Boolean.getBoolean("efpi.integrationClient"))return;
        var mc=Minecraft.getInstance();
        // Initial screens differ by MC version and fresh-install onboarding. Require the
        // actual resource/asset boundary, not a particular visual screen class.
        int registered=AnimationManager.getInstance().getAnimations(a->true).size();
        String screen=mc.screen==null?"NONE":mc.screen.getClass().getName();
        String stage="screen="+screen+" overlay="+(mc.getOverlay()!=null)+" registry="+registered+" world="+(mc.level!=null);
        if(!stage.equals(lastStage)){lastStage=stage;log("CLIENT_WAIT "+stage);}
        if(mc.screen==null||mc.getOverlay()!=null||mc.level!=null||registered==0)return;
        done=true;
        log("LIFECYCLE reached=CLIENT "+stage);
        try{
            // This is an observation epoch, not a server admission generation.
            var capture=RegisteredActionReader.capturePreparationEvidence(1);
            for(String line:RegisteredActionReader.preparationSummary(capture.index()))log("AUDIT "+line);
            for(String line:RegisteredActionReader.preparationDetails(capture,128))log("AUDIT "+line);
            var target=ModelPartSnapshotAdapter.capture(new SilverfishModel<>(mc.getEntityModels().bakeLayer(ModelLayers.SILVERFISH)),
                "minecraft:silverfish",Evidence.Observation.unknown(new Evidence(Evidence.Origin.UNKNOWN,"client-probe","baked vanilla layer; live renderer variant unverified")),1);
            var result=inspect(capture,target,false);
            // Read the actual existing discovery ownership, not inferred from a mob name.
            // A baked layer is only geometry evidence and never authorizes attachment.
            for(String id:java.util.List.of("minecraft:pillager","minecraft:vindicator")){
                var entry=GenericModelPreparation.entries().get(id);
                log("CANDIDATE "+id+" staticOwner="+(entry==null?"UNKNOWN":entry.owner())+" state="+(entry==null?"UNKNOWN":entry.state())+" liveOwnership=UNKNOWN");
                try {
                    var layer=id.endsWith(":pillager")?ModelLayers.PILLAGER:ModelLayers.VINDICATOR;
                    var candidate=ModelPartSnapshotAdapter.capture(new IllagerModel<>(mc.getEntityModels().bakeLayer(layer)),id,
                        GenericModelPreparation.staticVariant("vanilla baked illager layer; live variant unverified"),1);
                    inspect(capture,candidate,entry!=null&&entry.owner()!=dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter.Owner.UNOWNED);
                } catch(RuntimeException|LinkageError e){log("CANDIDATE "+id+" PENDING "+e);}
            }
            // Bounded fallback search of already captured vanilla/installed-mod snapshots.
            // Part names are only an exploratory human-shape filter, never admission.
            int inspected=0;
            var entries=new java.util.TreeMap<>(GenericModelPreparation.entries());
            for(var e:entries.values()){
                if(e.id().startsWith("efasset:")||e.snapshot().isEmpty())continue;
                var snapshot=e.snapshot().orElseThrow();
                var names=snapshot.rig().joints().stream().map(j->j.name().toLowerCase(java.util.Locale.ROOT).replace("_","")).toList();
                boolean humanoidHint=names.stream().anyMatch(n->n.contains("head"))&&
                    names.stream().anyMatch(n->n.contains("leftarm"))&&names.stream().anyMatch(n->n.contains("rightarm"))&&
                    names.stream().anyMatch(n->n.contains("leftleg"))&&names.stream().anyMatch(n->n.contains("rightleg"));
                if(e.id().startsWith("minecraft:")||humanoidHint)
                    log("FALLBACK_INVENTORY "+e.id()+" owner="+e.owner()+" state="+e.state()+" humanPartHint="+humanoidHint+" joints="+snapshot.rig().joints().size());
            }
            for(boolean vanilla:java.util.List.of(true,false)){
                for(var e:entries.values()){
                    if(e.id().startsWith("efasset:")||e.id().startsWith("minecraft:")!=vanilla||e.snapshot().isEmpty()
                        ||e.owner()!=dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter.Owner.UNOWNED)continue;
                    var snapshot=e.snapshot().orElseThrow();
                    var names=snapshot.rig().joints().stream().map(j->j.name().toLowerCase(java.util.Locale.ROOT).replace("_","")).toList();
                    if(!names.stream().anyMatch(n->n.contains("head"))||!names.stream().anyMatch(n->n.contains("leftarm"))
                        ||!names.stream().anyMatch(n->n.contains("rightarm"))||!names.stream().anyMatch(n->n.contains("leftleg"))
                        ||!names.stream().anyMatch(n->n.contains("rightleg")))continue;
                    if(inspected>=4)break;
                    // Use already captured actual geometry. Observation generation is not server authority.
                    log("FALLBACK_CANDIDATE "+e.id()+" staticOwner="+e.owner()+" generation="+e.generation()+" liveOwnership=UNKNOWN");
                    try {inspect(capture,snapshot,false);inspected++;}catch(RuntimeException|LinkageError failure){log("FALLBACK_CANDIDATE "+e.id()+" PENDING "+failure);}
                }
                if(inspected>0)break;
            }
            log("FALLBACK_SUMMARY inspected="+inspected+" selection=NOT_AUTHORIZED");
            boolean all=java.util.Arrays.stream(RigAugmenter.Action.values()).allMatch(a->capture.index().choices(a).stream().anyMatch(c->capture.sources().containsKey(c.victim())&&c.actor().map(capture.sources()::containsKey).orElse(true)));
            log("RESULT registry="+capture.index().assets().size()+" sources="+capture.sources().size()+" threeRaw="+all+" admission="+result.status()+" publication=NOT_AUTHORIZED");
            if(!all||capture.sources().isEmpty())throw new IllegalStateException("Client registry not complete at tested lifecycle");
            if(result.composition().isPresent())throw new IllegalStateException("unexpected admission");
            RawChannelProbe.runCaptured(capture,true);
            log("PASS client registered-assets raw evidence only");
        }catch(RuntimeException|LinkageError e){
            log("CLIENT_FAILURE "+e);e.printStackTrace();
        }finally{mc.stop();}
    }
    private static CommonActionPlanner.Result inspect(RegisteredActionReader.PreparationEvidence capture,ModelSnapshot target,boolean protectedOwner){
            var fp=SnapshotFingerprint.of(target);
            log("MODEL "+target.modelId()+" rig="+fp.rig()+" mesh="+fp.mesh()+" joints="+target.rig().joints().size()+" liveRenderer=false");
            for(var choice:capture.index().choices(RigAugmenter.Action.GUARD_BREAK)){
                var src=capture.sources().get(choice.victim());if(src==null)continue;
                var match=RigMatcher.compare(src.model(),target);
                log("MATCH "+target.modelId()+" "+choice.victim().stable()+" confirmed="+match.mapping().size()+" total="+match.total()+" sourceNodes="+match.sourceNodes().stream().map(n->n.state().name()).toList());
                GeometricProbe.run(capture,target,choice,match);
            }
            for(var action:java.util.List.of(RigAugmenter.Action.EXECUTION,RigAugmenter.Action.ASSASSINATION)){
                for(var choice:capture.index().choices(action)){
                    var src=capture.sources().get(choice.victim());if(src==null)continue;
                    var match=RigMatcher.compare(src.model(),target);
                    log("MATCH "+target.modelId()+" "+action+" "+choice.key().stable()+" confirmed="+match.mapping().size()+" total="+match.total()+" sourceNodes="+match.sourceNodes().stream().map(n->n.state().name()).toList());
                    GeometricProbe.run(capture,target,choice,match);
                }
            }
            var result=capture.assessWithoutAuthority(target,protectedOwner);
            log("ADMISSION "+target.modelId()+" status="+result.status()+" composition="+result.composition().isPresent()+" failures="+result.failures());
        if(result.composition().isPresent())throw new IllegalStateException("unexpected admission");
        return result;
    }
}
