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
                java.util.Map.entry("minecraft:spider", ModelLayers.SPIDER),
                java.util.Map.entry("minecraft:ender_dragon", ModelLayers.ENDER_DRAGON),
                java.util.Map.entry("minecraft:wither", ModelLayers.WITHER)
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
            captureReferenceSources(capture, java.nio.file.Path.of(denseDir).resolve("sources"));
            capturePosedNonHumanoids(mc, refSource.model(), mobDir);
            captureCataclysmLocalModels(refSource.model(), mobDir);
        } catch (Exception | LinkageError ex) {
            log("MULTIMOB_ERROR " + ex);
        }
    }
    /** Opt-in neutral setupAnim-posed capture for non-humanoid targets (Spider/Vex)
     * to distinguish unposed bakeLayer overlaps from true variant conflicts. */
    private static void capturePosedNonHumanoids(Minecraft mc, ModelSnapshot refSource, java.nio.file.Path mobDir) {
        try {
            var spModel = new net.minecraft.client.model.SpiderModel<>(mc.getEntityModels().bakeLayer(ModelLayers.SPIDER));
            boolean spPosed = false;
            try { spModel.setupAnim(null, 0f, 0f, 0f, 0f, 0f); spPosed = true; }
            catch (Throwable t) { log("POSED spider setupAnim(null) failed: " + t); }
            var spSnap = ModelPartSnapshotAdapter.captureCurrentPose(spModel.root(), "diagnostic:spider_posed",
                GenericModelPreparation.staticVariant("vanilla spider model; live PartPose setupAnim(0)=" + spPosed), 1);
            var spOut = mobDir.resolve("minecraft_spider_posed.efpireplay");
            java.nio.file.Files.deleteIfExists(spOut);
            LocalReplay.write(spOut, new LocalReplay.Input("minecraft:spider (posed)", refSource, spSnap, java.util.List.of()));
            log("POSED_CAPTURED spider posed=" + spPosed + " joints=" + spSnap.rig().joints().size()
                + " faces=" + spSnap.mesh().value().orElseThrow().faces().size());
        } catch (Exception | LinkageError ex) { log("POSED_ERROR spider " + ex); }

        try {
            var vexModel = new net.minecraft.client.model.VexModel(mc.getEntityModels().bakeLayer(ModelLayers.VEX));
            boolean vexPosed = false;
            try { vexModel.setupAnim(null, 0f, 0f, 0f, 0f, 0f); vexPosed = true; }
            catch (Throwable t) { log("POSED vex setupAnim(null) failed: " + t); }
            var vexSnap = ModelPartSnapshotAdapter.capture(vexModel, "diagnostic:vex_posed",
                GenericModelPreparation.staticVariant("vanilla vex model; setupAnim(0)=" + vexPosed), 1);
            var vexOut = mobDir.resolve("minecraft_vex_posed.efpireplay");
            java.nio.file.Files.deleteIfExists(vexOut);
            LocalReplay.write(vexOut, new LocalReplay.Input("minecraft:vex (posed)", refSource, vexSnap, java.util.List.of()));
            log("POSED_CAPTURED vex posed=" + vexPosed + " joints=" + vexSnap.rig().joints().size()
                + " faces=" + vexSnap.mesh().value().orElseThrow().faces().size());
        } catch (Exception | LinkageError ex) { log("POSED_ERROR vex " + ex); }
    }
    /** Opt-in reflective capture of local-only Cataclysm bosses (Ignis via LionfishSnapshotAdapter;
     * Maledictus & Scylla via ModelPartSnapshotAdapter). Zero compile dependency on Cataclysm. */
    private static void captureCataclysmLocalModels(ModelSnapshot refSource, java.nio.file.Path mobDir) {
        String pkg = "com.github.L_Ender.cataclysm.client.model.entity.";
        // 1. Ignis (Lionfish AdvancedEntityModel)
        try {
            Class<?> cls = Class.forName(pkg + "Ignis_Model");
            var model = (com.github.L_Ender.lionfishapi.client.model.tools.AdvancedEntityModel<?>) cls.getDeclaredConstructor().newInstance();
            // Walk complete reachable childModels tree to detect boxes omitted from manual getAllParts().
            // Only invoke Lionfish's own updateCurrentPose/setDefaultPose contract on boxes that already
            // hold finite positive scales (never guessing uninitialized transforms).
            var visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart, Boolean>());
            var allReachable = new java.util.ArrayList<com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox>();
            var stack = new java.util.ArrayDeque<com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart>();
            if (model.root() != null) stack.push(model.root());
            for (var p : model.getAllParts()) if (p != null) stack.push(p);
            while (!stack.isEmpty()) {
                var cur = stack.pop();
                if (!visited.add(cur)) continue;
                if (cur instanceof com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox ab) {
                    allReachable.add(ab);
                    if (ab.childModels != null) for (var ch : ab.childModels) if (ch != null) stack.push(ch);
                }
            }
            int omitted = 0, initializedOmitted = 0;
            var listed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox, Boolean>());
            for (var p : model.getAllParts()) if (p != null) listed.add(p);
            for (var ab : allReachable) {
                if (ab.defaultscaleX == 0 && ab.defaultscaleY == 0 && ab.defaultscaleZ == 0) {
                    if (!listed.contains(ab)) omitted++;
                    if (Float.isFinite(ab.xScale) && Float.isFinite(ab.yScale) && Float.isFinite(ab.zScale)
                        && ab.xScale > 0 && ab.yScale > 0 && ab.zScale > 0
                        && Float.isFinite(ab.rotationPointX) && Float.isFinite(ab.rotationPointY) && Float.isFinite(ab.rotationPointZ)
                        && Float.isFinite(ab.rotateAngleX) && Float.isFinite(ab.rotateAngleY) && Float.isFinite(ab.rotateAngleZ)) {
                        ab.updateDefaultPose();
                        initializedOmitted++;
                    }
                }
            }
            log("CATACLYSM_DIAG ignis reachable=" + allReachable.size() + " listed=" + listed.size()
                + " omittedZeroDefault=" + omitted + " capturedViaFullTree=" + initializedOmitted);
            var snap = dev.nire9734.epicfightposture.compat.humanoid.client.LionfishSnapshotAdapter.captureFullTree(
                model, "diagnostic:cataclysm_ignis",
                GenericModelPreparation.staticVariant("local-only Cataclysm Ignis_Model via LionfishSnapshotAdapter.captureFullTree"), 1);
            var out = mobDir.resolve("cataclysm_ignis.efpireplay");
            java.nio.file.Files.deleteIfExists(out);
            LocalReplay.write(out, new LocalReplay.Input("cataclysm:ignis", refSource, snap, java.util.List.of()));
            var m = snap.mesh().value().orElseThrow();
            log("CATACLYSM_CAPTURED ignis adapter=lionfish joints=" + snap.rig().joints().size()
                + " verts=" + m.vertices().size() + " faces=" + m.faces().size());
        } catch (ClassNotFoundException e) {
            log("CATACLYSM_SKIP ignis (Cataclysm jar not on runtime classpath)");
        } catch (Throwable t) {
            log("CATACLYSM_PENDING ignis " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        // 2. Maledictus & Scylla (vanilla HierarchicalModel via createBodyLayer().bakeRoot())
        for (String[] entry : java.util.List.of(
            new String[]{"maledictus", "Maledictus_Model"},
            new String[]{"scylla", "Scylla_Model"}
        )) {
            String shortName = entry[0], simpleCls = entry[1];
            try {
                Class<?> cls = Class.forName(pkg + simpleCls);
                var layerDef = (net.minecraft.client.model.geom.builders.LayerDefinition) cls.getMethod("createBodyLayer").invoke(null);
                var root = layerDef.bakeRoot();
                var snap = ModelPartSnapshotAdapter.capture(root, "diagnostic:cataclysm_" + shortName,
                    GenericModelPreparation.staticVariant("local-only Cataclysm " + simpleCls + " via ModelPartSnapshotAdapter"), 1);
                var out = mobDir.resolve("cataclysm_" + shortName + ".efpireplay");
                java.nio.file.Files.deleteIfExists(out);
                LocalReplay.write(out, new LocalReplay.Input("cataclysm:" + shortName, refSource, snap, java.util.List.of()));
                var m = snap.mesh().value().orElseThrow();
                log("CATACLYSM_CAPTURED " + shortName + " adapter=modelpart joints=" + snap.rig().joints().size()
                    + " verts=" + m.vertices().size() + " faces=" + m.faces().size());
            } catch (ClassNotFoundException e) {
                log("CATACLYSM_SKIP " + shortName + " (Cataclysm jar not on runtime classpath)");
            } catch (Throwable t) {
                log("CATACLYSM_PENDING " + shortName + " " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }
    /** Opt-in capture of registered non-Biped EF reference rig+mesh+clip pairs for
     * cross-rig research; active only when efpi.densePreviewDir is set. */
    private static void captureReferenceSources(RegisteredActionReader.PreparationEvidence capture, java.nio.file.Path srcDir) {
        try {
            java.nio.file.Files.createDirectories(srcDir);
            var pairs = java.util.List.of(
                new Object[]{"enderman", "epicfight:enderman/neutralized", yesman.epicfight.gameasset.Armatures.ENDERMAN, yesman.epicfight.api.client.model.Meshes.ENDERMAN},
                new Object[]{"iron_golem", "epicfight_posture_integration:iron_golem/neutralized", yesman.epicfight.gameasset.Armatures.IRON_GOLEM, yesman.epicfight.api.client.model.Meshes.IRON_GOLEM},
                new Object[]{"vex", "epicfight:vex/neutralized", yesman.epicfight.gameasset.Armatures.VEX, yesman.epicfight.api.client.model.Meshes.VEX},
                new Object[]{"spider", "epicfight:spider/neutralized", yesman.epicfight.gameasset.Armatures.SPIDER, yesman.epicfight.api.client.model.Meshes.SPIDER},
                new Object[]{"dragon", "epicfight:dragon/neutralized", yesman.epicfight.gameasset.Armatures.DRAGON, yesman.epicfight.api.client.model.Meshes.DRAGON},
                new Object[]{"wither", "epicfight:wither/neutralized", yesman.epicfight.gameasset.Armatures.WITHER, yesman.epicfight.api.client.model.Meshes.WITHER}
            );
            for (var p : pairs) {
                String shortName = (String) p[0];
                String clipId = (String) p[1];
                try {
                    var choice = capture.index().choices(RigAugmenter.Action.GUARD_BREAK).stream()
                        .filter(c -> c.victim().id().equals(clipId)).findFirst().orElse(null);
                    if (choice == null) { log("REFSRC SKIP " + shortName + " choice absent"); continue; }
                    var src = capture.sources().get(choice.victim());
                    if (src == null) { log("REFSRC SKIP " + shortName + " source absent"); continue; }
                    var anim = AnimationManager.byKey(clipId).get();
                    var arm = anim.getArmature().get();
                    var nativeClip = anim.getAnimationClip();
                    @SuppressWarnings("unchecked")
                    var meshAcc = (yesman.epicfight.api.asset.AssetAccessor<yesman.epicfight.api.client.model.SkinnedMesh>) p[3];
                    var nativeMesh = meshAcc.get();
                    var frame = src.model().sourceFrame().value().orElseThrow();
                    var positions = nativeMesh.positions(); var normals = nativeMesh.normals(); var uvs = nativeMesh.uvs();
                    var counts = nativeMesh.affectingJointCounts(); var joints = nativeMesh.affectingJointIndices();
                    var weights = nativeMesh.weights(); var wi = nativeMesh.affectingWeightIndices();
                    var byIndex = new java.util.TreeMap<Integer, String>();
                    for (var j : src.model().rig().joints()) byIndex.put(arm.searchJointByName(j.name()).getId(), j.id());
                    var bind = arm.getPoseAsTransformMatrix(new yesman.epicfight.api.animation.Pose(), true);
                    var evAuth = new Evidence(Evidence.Origin.AUTHORED, "epicfight", "opt-in cross-rig reference capture; read-only");
                    var evUnk = new Evidence(Evidence.Origin.UNKNOWN, "epicfight", "material/owner/visibility not established");
                    var skins = new java.util.ArrayList<Mesh.Skin>();
                    double bindError = 0;
                    for (int i = 0; i < counts.length; i++) {
                        var infs = new java.util.ArrayList<Mesh.Influence>();
                        for (int j = 0; j < counts[i]; j++) infs.add(new Mesh.Influence(java.util.Objects.requireNonNull(byIndex.get(joints[i][j])), weights[wi[i][j]]));
                        boolean rigid = infs.size() == 1 && infs.get(0).weight() == 1;
                        skins.add(new Mesh.Skin(rigid ? Mesh.Skin.Kind.RIGID : Mesh.Skin.Kind.WEIGHTED, infs, evAuth));
                        var posed = new org.joml.Vector4f();
                        nativeMesh.getVertexPosition(i, posed, bind);
                        var pos = frame.toCanonicalPoint(new Vec3(positions[3*i], positions[3*i+1], positions[3*i+2]));
                        var act = frame.toCanonicalPoint(new Vec3(posed.x, posed.y, posed.z));
                        bindError = Math.max(bindError, pos.subtract(act).length());
                    }
                    var vs = new java.util.ArrayList<Mesh.Vertex>();
                    var fs = new java.util.ArrayList<Mesh.Face>();
                    var parts = new java.util.ArrayList<>(nativeMesh.getPartEntry());
                    parts.sort(java.util.Comparator.comparing(e -> e.getKey()));
                    for (var part : parts) {
                        var corners = part.getValue().getVertices();
                        for (int i = 0; i < corners.size(); i += 3) {
                            var ids = new java.util.ArrayList<Integer>(3);
                            String owner = null; boolean owned = true;
                            for (int k = 0; k < 3; k++) {
                                var vi = corners.get(i + k);
                                var sk = skins.get(vi.position);
                                String j = sk.kind() == Mesh.Skin.Kind.RIGID ? sk.influences().get(0).jointId() : null;
                                if (j == null || (owner != null && !owner.equals(j))) owned = false; else owner = j;
                                var pos = frame.toCanonicalPoint(new Vec3(positions[3*vi.position], positions[3*vi.position+1], positions[3*vi.position+2]));
                                var nrm = frame.basis().transformNormal(new Vec3(normals[3*vi.normal], normals[3*vi.normal+1], normals[3*vi.normal+2]));
                                var uv = new Mesh.Uv(uvs[2*vi.uv], uvs[2*vi.uv+1]);
                                ids.add(vs.size());
                                vs.add(new Mesh.Vertex(pos, Evidence.Observation.present(nrm, evAuth),
                                    Evidence.Observation.present(java.util.List.of(uv), evAuth),
                                    Evidence.Observation.absent(evUnk), sk, evAuth));
                            }
                            if (frame.reversesHandedness()) java.util.Collections.reverse(ids);
                            fs.add(new Mesh.Face(ids,
                                owned ? Evidence.Observation.present(owner, evAuth) : Evidence.Observation.absent(evUnk),
                                Evidence.Observation.absent(evUnk), Evidence.Observation.absent(evUnk), evAuth));
                        }
                    }
                    var mesh = new Mesh(src.model().rig(), vs, fs, evAuth);
                    var sourceSnap = new ModelSnapshot(src.model().provider(), "ref:" + shortName, src.model().variant(),
                        src.model().generation(), src.model().sourceFrame(), src.model().rig(),
                        Evidence.Observation.present(mesh, evAuth), evAuth);
                    // Read clip and sample up to 9 exact common knots.
                    var names = new java.util.TreeMap<String, String>();
                    for (var j : sourceSnap.rig().joints()) names.put(j.name(), j.id());
                    var read = dev.nire9734.epicfightposture.animation.registry.EpicFightCoreClipReader
                        .inspectRawChannels(sourceSnap, arm.rootJoint, names, choice.victim().stable(), nativeClip);
                    var samples = new java.util.ArrayList<SegmentMotion.Sample>();
                    if (read.clip().isPresent()) {
                        var clip = read.clip().orElseThrow();
                        if (clip.tracks().keySet().equals(clip.rig().byId().keySet())) {
                            var shared = new java.util.TreeSet<Double>(clip.tracks().values().iterator().next().keys().stream().map(PoseClip.Key::time).toList());
                            for (var tr : clip.tracks().values()) shared.retainAll(tr.keys().stream().map(PoseClip.Key::time).toList());
                            var times = new java.util.ArrayList<>(shared);
                            var sel = new java.util.TreeSet<Double>();
                            for (int i = 0; i < Math.min(9, times.size()); i++) sel.add(times.get((int)((long)i*(times.size()-1)/Math.max(1,Math.min(9,times.size())-1))));
                            for (double time : sel) {
                                var local = new java.util.LinkedHashMap<String, AffineTransform>();
                                for (var j : clip.rig().joints()) {
                                    var k = clip.tracks().get(j.id()).keys().stream().filter(v -> v.time() == time).findFirst().orElseThrow();
                                    var d = k.right().matrix();
                                    local.put(j.id(), clip.convention() == PoseClip.Convention.BIND_POST_DELTA ? j.localBind().multiply(d) : d);
                                }
                                samples.add(new SegmentMotion.Sample(time, new Pose(clip.rig(), local), 0.0));
                            }
                        }
                        BasicPositiveProbe.captureDense60fps("REF_" + shortName + " " + clipId, clip, arm, nativeClip);
                    }
                    var outPath = srcDir.resolve("ref_" + shortName + ".efpireplay");
                    java.nio.file.Files.deleteIfExists(outPath);
                    LocalReplay.write(outPath, new LocalReplay.Input("ref:" + shortName + " " + clipId, sourceSnap, sourceSnap, samples));
                    log("REFSRC_CAPTURED " + shortName + " joints=" + sourceSnap.rig().joints().size()
                        + " verts=" + vs.size() + " faces=" + fs.size() + " samples=" + samples.size()
                        + " bindErr=" + bindError + " clipRead=" + read.clip().isPresent());
                } catch (Exception | LinkageError ex) {
                    log("REFSRC_PENDING " + shortName + " " + ex);
                }
            }
        } catch (Exception | LinkageError ex) {
            log("REFSRC_ERROR " + ex);
        }
    }
}

