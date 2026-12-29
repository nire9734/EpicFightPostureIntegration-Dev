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
            inventoryArmatures(capture);
            // Native ownership is observed but never changed. Only the isolated
            // mathematical fixture treats this baked layer as unknown.
            var zombieOwner=GenericModelPreparation.entries().get("minecraft:zombie");
            log("BASIC_OWNER minecraft:zombie staticOwner="+(zombieOwner==null?"UNKNOWN":zombieOwner.owner())+" liveOwnership=UNKNOWN publication=FORBIDDEN");
            captureMultiMobSnapshots(mc,capture);
            try{
                var basic=ModelPartSnapshotAdapter.capture(mc.getEntityModels().bakeLayer(ModelLayers.ZOMBIE),
                    "diagnostic:basic",GenericModelPreparation.staticVariant("isolated baked vanilla layer; renderer variant unverified"),1);
                BasicPositiveProbe.run(capture,basic);
            }catch(RuntimeException|LinkageError e){log("BASIC PENDING "+e);}

            var target=ModelPartSnapshotAdapter.capture(new SilverfishModel<>(mc.getEntityModels().bakeLayer(ModelLayers.SILVERFISH)),
                "minecraft:silverfish",Evidence.Observation.unknown(new Evidence(Evidence.Origin.UNKNOWN,"client-probe","baked vanilla layer; live renderer variant unverified")),1);
            BasicPositiveProbe.run(capture,target,true);
            var result=inspect(capture,target,false);
            // Read the actual existing discovery ownership, not inferred from a mob name.
            // A baked layer is only geometry evidence and never authorizes attachment.
            for(String id:java.util.List.of("minecraft:pillager")){
                var entry=GenericModelPreparation.entries().get(id);
                log("CANDIDATE "+id+" staticOwner="+(entry==null?"UNKNOWN":entry.owner())+" state="+(entry==null?"UNKNOWN":entry.state())+" liveOwnership=UNKNOWN");
                try {
                    var layer=id.endsWith(":pillager")?ModelLayers.PILLAGER:ModelLayers.VINDICATOR;
                    var candidate=ModelPartSnapshotAdapter.capture(new IllagerModel<>(mc.getEntityModels().bakeLayer(layer)),id,
                        GenericModelPreparation.staticVariant("vanilla baked illager layer; live variant unverified"),1);
                    inspect(capture,candidate,entry!=null&&entry.owner()!=dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter.Owner.UNOWNED);
                } catch(RuntimeException|LinkageError e){log("CANDIDATE "+id+" PENDING "+e);}
            }
            var illusioner=GenericModelPreparation.entries().get("minecraft:illusioner");
            if(illusioner==null||illusioner.snapshot().isEmpty())log("PRIMARY minecraft:illusioner PENDING snapshot unavailable");
            else{
                log("PRIMARY minecraft:illusioner staticOwner="+illusioner.owner()+" liveOwnership=UNKNOWN");
                BasicPositiveProbe.run(capture,illusioner.snapshot().orElseThrow(),true);
                inspect(capture,illusioner.snapshot().orElseThrow(),illusioner.owner()!=dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter.Owner.UNOWNED);
            }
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
    /** Enumerate actual registered accessor armature identities, never derive action
     * or reuse permission from names/classes. Dragon is a read-only research target. */
    private static void inventoryArmatures(RegisteredActionReader.PreparationEvidence capture){
        var registered=AnimationManager.getInstance().getAnimations(a->true);
        if(registered.size()>1024){log("ARMATURE_INVENTORY PENDING budget");return;}
        var dragonChoice=capture.index().choices(RigAugmenter.Action.GUARD_BREAK).stream()
            .filter(c->c.victim().id().equals("epicfight:dragon/neutralized")).findFirst();
        if(dragonChoice.isEmpty()){log("DRAGON_INVENTORY PENDING declared guard not resolved");return;}
        var dragon=AnimationManager.byKey(dragonChoice.orElseThrow().victim().id()).get().getArmature().get();
        var groups=new java.util.IdentityHashMap<Object,Integer>();
        int missing=0,resolved=0,dragonAssets=0,dragonRaw=0;
        var entries=new java.util.ArrayList<>(registered.entrySet());
        entries.sort(java.util.Comparator.comparing(e->e.getKey().toString()));
        for(var e:entries){
            try{
                var a=e.getValue().get();
                if(a==null||a.isInvalid()||a.getArmature()==null||a.getArmature().isEmpty()){missing++;continue;}
                var arm=a.getArmature().get();
                groups.merge(arm,1,Integer::sum);resolved++;
                if(arm==dragon){
                    dragonAssets++;
                    try{
                        var clip=a.getAnimationClip();
                        log("DRAGON_ASSET "+e.getKey()+" class="+a.getClass().getSimpleName()+" tracks="+clip.getJointTransforms().size()+" duration="+clip.getClipTime()+" reuse=UNKNOWN");
                        dragonRaw++;
                    }catch(RuntimeException|LinkageError ex){log("DRAGON_ASSET "+e.getKey()+" PENDING "+ex.getClass().getSimpleName());}
                }
            }catch(RuntimeException|LinkageError ex){missing++;}
        }
        var counts=new java.util.ArrayList<>(groups.values());java.util.Collections.sort(counts);
        log("ARMATURE_INVENTORY registered="+registered.size()+" resolved="+resolved+" missing="+missing+" distinctIdentity="+groups.size()+" groupCounts="+counts);
        var source=capture.sources().get(dragonChoice.orElseThrow().victim());
        log("DRAGON_INVENTORY registeredSameArmature="+dragonAssets+" rawReadable="+dragonRaw+" guardSourceJoints="+(source==null?"UNKNOWN":source.model().rig().joints().size())+" providerReuse=UNKNOWN");
    }
    private static CommonActionPlanner.Result inspect(RegisteredActionReader.PreparationEvidence capture,ModelSnapshot target,boolean protectedOwner){
            var fp=SnapshotFingerprint.of(target);
            log("MODEL "+target.modelId()+" rig="+fp.rig()+" mesh="+fp.mesh()+" joints="+target.rig().joints().size()+" liveRenderer=false");
            for(var choice:capture.index().choices(RigAugmenter.Action.GUARD_BREAK)){
                var src=capture.sources().get(choice.victim());if(src==null)continue;
                var match=RigMatcher.compare(src.model(),target);
                if(target.modelId().equals("minecraft:illusioner")&&choice.victim().id().contains("biped/skill/guard_break1"))
                    SegmentProbe.run(src.model(),target,match);
                log("MATCH "+target.modelId()+" "+choice.victim().stable()+" confirmed="+match.mapping().size()+" total="+match.total()+" sourceNodes="+match.sourceNodes().stream().map(n->n.state().name()).toList()+" notes="+match.notes());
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
    /** Opt-in multi-mob baked layer capture for local ReferenceRigFitter research;
     * active only when efpi.densePreviewDir is explicitly passed. */
    private static void captureMultiMobSnapshots(Minecraft mc, RegisteredActionReader.PreparationEvidence capture) {
        String denseDir = System.getProperty("efpi.densePreviewDir");
        if (denseDir == null || denseDir.isBlank()) return;
        try {
            var mobDir = java.nio.file.Path.of(denseDir).resolve("mobs");
            java.nio.file.Files.createDirectories(mobDir);
            var refSource = capture.sources().values().stream().findFirst().orElse(null);
            if (refSource == null) { log("MULTIMOB SKIP no capture source available"); return; }
            // Also list any registered EF/CE neutralized/execution/assassination clips for our targets.
            for (var action : RigAugmenter.Action.values()) {
                for (var choice : capture.index().choices(action)) {
                    String vid = choice.victim().id();
                    if (vid.contains("iron_golem") || vid.contains("enderman") || vid.contains("skeleton")
                            || vid.contains("spider") || vid.contains("vex")) {
                        log("MULTIMOB_ACTION " + action + " key=" + choice.key().stable() + " victim=" + vid
                                + " sourcePresent=" + capture.sources().containsKey(choice.victim()));
                    }
                }
            }
            var targets = java.util.List.of(
                java.util.Map.entry("minecraft:skeleton", ModelLayers.SKELETON),
                java.util.Map.entry("minecraft:enderman", ModelLayers.ENDERMAN),
                java.util.Map.entry("minecraft:iron_golem", ModelLayers.IRON_GOLEM),
                java.util.Map.entry("minecraft:vex", ModelLayers.VEX),
                java.util.Map.entry("minecraft:spider", ModelLayers.SPIDER)
            );
            for (var entry : targets) {
                String id = entry.getKey();
                var layer = entry.getValue();
                var owner = GenericModelPreparation.entries().get(id);
                log("MULTIMOB_OWNER " + id + " staticOwner=" + (owner == null ? "UNKNOWN" : owner.owner())
                        + " state=" + (owner == null ? "UNKNOWN" : owner.state()));
                try {
                    var snap = ModelPartSnapshotAdapter.capture(
                        mc.getEntityModels().bakeLayer(layer),
                        "diagnostic:" + id.substring(id.indexOf(':') + 1),
                        GenericModelPreparation.staticVariant("isolated baked vanilla layer; renderer variant unverified"),
                        1
                    );
                    var safeName = id.replace(':', '_') + ".efpireplay";
                    var outPath = mobDir.resolve(safeName);
                    java.nio.file.Files.deleteIfExists(outPath);
                    LocalReplay.write(outPath, new LocalReplay.Input(id, refSource.model(), snap, java.util.List.of()));
                    var m = snap.mesh().value().orElseThrow();
                    log("MULTIMOB_CAPTURED " + safeName + " joints=" + snap.rig().joints().size()
                            + " verts=" + m.vertices().size() + " faces=" + m.faces().size());
                } catch (Exception | LinkageError ex) {
                    log("MULTIMOB_PENDING " + id + " " + ex);
                }
            }
        } catch (Exception | LinkageError ex) {
            log("MULTIMOB_ERROR " + ex);
        }
    }
}

