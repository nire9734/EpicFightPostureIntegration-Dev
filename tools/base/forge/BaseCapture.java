package dev.nire9734.epicfightposture.base;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.nire9734.epicfightposture.AutomaticPatchSafety;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.compat.humanoid.client.HumanoidBackendRegistry;
import dev.nire9734.epicfightposture.compat.humanoid.client.LionfishSourceRigAdapter;
import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSourceRigAdapter;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.HumanoidArmatureFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import net.shelmarow.combat_evolution.execution.ExecutionTypeManager;
import org.joml.Vector4f;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.client.model.Mesh;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.ClientEngine;
import yesman.epicfight.client.renderer.patched.entity.PatchedEntityRenderer;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Mod.EventBusSubscriber(modid = "epicfight_posture_integration", value = Dist.CLIENT)
public final class BaseCapture {
    private static final Gson JSON = new Gson();
    private static final String WORLD = "efpi-base-observation";
    private static final int MAX_FRAMES = 1801;
    private static final List<String> TARGETS = List.of("minecraft:zombie", "minecraft:skeleton",
        "minecraft:enderman", "minecraft:iron_golem", "minecraft:spider", "cataclysm:ignis",
        "cataclysm:maledictus", "cataclysm:scylla", "cataclysm:coral_golem", "cataclysm:netherite_monstrosity");
    private static volatile Map<String, Selection> selections;
    private static final Map<String, MultipartObservation.Snapshot> earlyClientParts = new HashMap<>();
    private static volatile Map<String, MultipartObservation.Snapshot> settledServerParts;
    private static boolean starting, completed, settling;
    private static int ticksInWorld;

    private record Selection(int entityId, String serverPatch, boolean multipart, boolean structuralMultipart,
                             boolean executionTarget, boolean assassinationEligible,
                             AssetAccessor<? extends StaticAnimation> guard,
                             AssetAccessor<? extends StaticAnimation> execution,
                             AssetAccessor<? extends StaticAnimation> assassination,
                             MultipartObservation.Snapshot serverParts) {}

    private record SourceRig(String id, Armature armature, SkinnedMesh mesh, ResourceLocation texture) {}

    private BaseCapture() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        String output = System.getProperty("efpi.base.output");
        if (event.phase != TickEvent.Phase.END || output == null || completed
                || Boolean.getBoolean("efpi.base.combat")
                || Boolean.getBoolean("efpi.base.kobole")) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (!starting && mc.screen != null && mc.getOverlay() == null && mc.level == null
                && !mc.getEntityRenderDispatcher().renderers.isEmpty()) {
                starting = true;
                if (mc.getLevelSource().levelExists(WORLD)) throw new IllegalStateException("Use a fresh observation run directory");
                var rules = new GameRules();
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                    new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(5328, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            }
            if (mc.player == null || mc.getSingleplayerServer() == null) return;
            if (++ticksInWorld == 100) {
                var playerId = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                server.execute(() -> {
                    try {
                        selections = observeServer(server.getPlayerList().getPlayer(playerId));
                    } catch (RuntimeException | LinkageError e) {
                        e.printStackTrace();
                        selections = Map.of();
                    }
                });
            }
            if (selections != null && ticksInWorld >= 145 && !settling) {
                settling = true;
                observedEntities(mc).forEach((id, entity) -> {
                    if (selections.get(id).serverParts != null) earlyClientParts.put(id, MultipartObservation.capture(entity));
                });
                var playerId = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                server.execute(() -> {
                    var parts = new HashMap<String, MultipartObservation.Snapshot>();
                    var refreshed = new LinkedHashMap<>(selections);
                    var player = server.getPlayerList().getPlayer(playerId);
                    if (player != null) {
                        var executor = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
                        selections.forEach((id, initial) -> {
                            if (initial.serverParts != null
                                    && player.serverLevel().getEntity(initial.entityId) instanceof LivingEntity entity) {
                                var latestParts = MultipartObservation.capture(entity);
                                parts.put(id, latestParts);
                                // If a diagnostic live patch attached after spawn, refresh server selection so
                                // inventory.json reflects real serverPatch and action eligibility/assets.
                                if (initial.serverPatch.isEmpty()) {
                                    var livePatch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
                                    if (livePatch != null && livePatch.getArmature() != null && executor != null) {
                                        try {
                                            var execution = ExecutionHandler.getExecutionType(executor, livePatch);
                                            var assassination = ExecutionTypeManager.getAssassinationType(executor, livePatch);
                                            refreshed.put(id, new Selection(
                                                    entity.getId(),
                                                    livePatch.getClass().getName(),
                                                    entity.isMultipartEntity(),
                                                    initial.structuralMultipart,
                                                    ExecutionHandler.isTargetSupported(executor, livePatch),
                                                    ExecutionHandler.canAssassinate(executor, livePatch),
                                                    livePatch.getHitAnimation(StunType.NEUTRALIZE),
                                                    execution == null ? null : execution.executedAnimation(),
                                                    assassination == null ? null : assassination.executedAnimation(),
                                                    latestParts
                                            ));
                                        } catch (RuntimeException | LinkageError e) {
                                            System.out.println("[EFPI-BASE] server re-selection " + id + " " + e);
                                            refreshed.put(id, new Selection(
                                                    entity.getId(),
                                                    livePatch.getClass().getName(),
                                                    entity.isMultipartEntity(),
                                                    initial.structuralMultipart,
                                                    false,
                                                    false,
                                                    livePatch.getHitAnimation(StunType.NEUTRALIZE),
                                                    null,
                                                    null,
                                                    latestParts
                                            ));
                                        }
                                    }
                                }
                            }
                        });
                    }
                    selections = Map.copyOf(refreshed);
                    settledServerParts = Map.copyOf(parts);
                });
            }
            if (ticksInWorld >= 165 && settledServerParts != null) {
                capture(mc, Path.of(output));
                completed = true;
                System.out.println("[EFPI-BASE] capture complete");
                mc.stop();
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            completed = true;
            System.err.println("[EFPI-BASE] capture failed: " + e);
            e.printStackTrace();
            mc.stop();
        }
    }

    private static Map<String, Selection> observeServer(ServerPlayer player) {
        if (player == null) throw new IllegalStateException("missing integrated player");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Items.IRON_SWORD.getDefaultInstance());
        var executor = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
        var level = player.serverLevel();
        var results = new LinkedHashMap<String, Selection>();
        for (int i = 0; i < TARGETS.size(); i++) {
            String id = TARGETS.get(i);
            var type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(id));
            if (type == null || !(type.create(level) instanceof LivingEntity entity)) continue;
            entity.setInvulnerable(true);
            // Leave native child positioning active in Multipart observations.
            if (entity instanceof Mob mob && !entity.isMultipartEntity()) mob.setNoAi(true);
            entity.moveTo(player.getX() + (i % 5 - 2) * 5, player.getY(), player.getZ() + 8 + (i / 5) * 8);
            if (!level.addFreshEntity(entity)) continue;
            var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
            boolean structural = AutomaticPatchSafety.hasCustomMultipartContract(entity.getClass(), Entity.class);
            if (patch == null || patch.getArmature() == null || executor == null) {
                var parts = structural && entity.isMultipartEntity() ? MultipartObservation.capture(entity) : null;
                results.put(id, new Selection(entity.getId(), patch == null ? "" : patch.getClass().getName(), entity.isMultipartEntity(),
                    structural, false, false, null, null, null, parts));
                continue;
            }
            try {
                var execution = ExecutionHandler.getExecutionType(executor, patch);
                var assassination = ExecutionTypeManager.getAssassinationType(executor, patch);
                results.put(id, new Selection(entity.getId(), patch.getClass().getName(), entity.isMultipartEntity(), structural,
                    ExecutionHandler.isTargetSupported(executor, patch), ExecutionHandler.canAssassinate(executor, patch),
                    patch.getHitAnimation(StunType.NEUTRALIZE),
                    execution == null ? null : execution.executedAnimation(),
                    assassination == null ? null : assassination.executedAnimation(), null));
            } catch (RuntimeException | LinkageError e) {
                System.out.println("[EFPI-BASE] server selection " + id + " " + e);
                results.put(id, new Selection(entity.getId(), patch.getClass().getName(), entity.isMultipartEntity(), structural,
                    false, false, patch.getHitAnimation(StunType.NEUTRALIZE), null, null, null));
            }
        }
        return results;
    }

    private static Map<String, LivingEntity> observedEntities(Minecraft mc) {
        var entities = new HashMap<String, LivingEntity>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            String id = EntityType.getKey(entity.getType()).toString();
            if (entity instanceof LivingEntity living && selections.containsKey(id) && selections.get(id).entityId == entity.getId()) entities.put(id, living);
        }
        return entities;
    }

    private static void capture(Minecraft mc, Path output) throws IOException {
        if (selections.isEmpty()) throw new IllegalStateException("no server observations");
        Files.createDirectories(output);
        var entities = observedEntities(mc);
        var inventory = new LinkedHashMap<String, Object>();
        for (String id : TARGETS) {
            var row = new LinkedHashMap<String, Object>();
            inventory.put(id, row);
            try {
                observeClient(mc, output, id, entities.get(id), row);
            } catch (IOException | RuntimeException | LinkageError e) {
                row.put("captureError", e.toString());
                System.out.println("[EFPI-BASE] " + id + " " + e);
            }
        }
        Files.writeString(output.resolve("inventory.json"), JSON.toJson(inventory));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void observeClient(Minecraft mc, Path output, String id, LivingEntity entity,
                                      Map<String, Object> row) throws IOException {
        var key = new ResourceLocation(id);
        var type = ForgeRegistries.ENTITY_TYPES.getValue(key);
        var selection = selections.get(id);
        var original = type == null ? null : mc.getEntityRenderDispatcher().renderers.get(type);
        row.put("sourceRenderer", original == null ? "" : original.getClass().getName());
        row.put("externalPatch", VanillaHumanoidCompat.isExternallyPatched(key));
        row.put("efpiRegistered", VanillaHumanoidCompat.isRegisteredByEfpi(key));
        row.put("backendRejection", HumanoidBackendRegistry.rejectionReasons().getOrDefault(key, ""));
        if (selection != null) {
            row.put("serverPatch", selection.serverPatch);
            row.put("multipart", selection.multipart);
            row.put("structuralMultipart", selection.structuralMultipart);
            row.put("executionTarget", selection.executionTarget);
            row.put("assassinationEligible", selection.assassinationEligible);
        }
        var prepared = type == null ? null : HumanoidBackendRegistry.prepared(type);
        if (prepared != null) {
            row.put("backend", prepared.backendId());
            prepared.skeleton().ifPresent(skeleton -> { var bound = new LinkedHashMap<String, Object>(); skeleton.joints().forEach((semantic, descriptor) -> bound.put(semantic.name(), descriptor.toString())); row.put("descriptor", bound); });
        }
        if (original instanceof LivingEntityRenderer<?, ?> renderer) {
            var model = renderer.getModel();
            row.put("sourceModel", model.getClass().getName());
            try {
                var skeletonKey = new SkeletonKey(id, model.getClass().getName());
                if (model instanceof com.github.L_Ender.lionfishapi.client.model.tools.AdvancedEntityModel<?> lion) {
                    row.put("sourceNodes", sourceNodes(LionfishSourceRigAdapter.capture(lion, skeletonKey).snapshot()));
                } else if (model instanceof HierarchicalModel<?> hierarchy) {
                    row.put("sourceNodes", sourceNodes(ModelPartSourceRigAdapter.capture(hierarchy, skeletonKey).snapshot()));
                }
            } catch (RuntimeException | LinkageError e) {
                row.put("sourceNodesReason", e.toString());
            }
        }
        if (entity == null || selection == null) {
            row.put("result", "client_entity_unavailable");
            return;
        }
        String stem = id.replace(':', '_');
        var data = new LinkedHashMap<String, Object>();
        data.put("schema", 1);
        data.put("id", id);
        if (original != null) {
            var texture = ((EntityRenderer) original).getTextureLocation(entity);
            if (saveTexture(mc, output, texture, stem + ".png")) {
                data.put("texture", stem + ".png");
                data.put("textureId", texture.toString());
            }
            try {
                var draw = captureOriginal((EntityRenderer) original, entity, texture);
                if (!draw.isEmpty()) data.put("sourceDraw", draw);
            } catch (RuntimeException | LinkageError e) {
                row.put("sourceDrawReason", e.toString());
            }
        }
        var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
        row.put("clientPatch", patch == null ? "" : patch.getClass().getName());
        PatchedEntityRenderer renderer = ClientEngine.getInstance().renderEngine.getEntityRenderer(type);
        row.put("patchedRenderer", renderer == null ? "" : renderer.getClass().getName());
        if (patch == null || patch.getArmature() == null || renderer == null) {
            row.put("result", "no_attached_armature_mesh_pair");
            if (patch == null && selection.serverParts != null && selection.serverPatch.isEmpty()) {
                var client = MultipartObservation.capture(entity);
                var early = earlyClientParts.get(id);
                var settled = settledServerParts.get(id);
                row.put("multipartServerEarly", selection.serverParts);
                row.put("multipartServer", settled);
                row.put("multipartClientEarly", early);
                row.put("multipartClient", client);
                boolean shapeVerified = client.matchesTopology(early) && client.matchesTopology(settled)
                    && client.matchesTopology(selection.serverParts);
                row.put("multipartTopologyVerified", shapeVerified);
                if (shapeVerified && data.containsKey("sourceDraw") && prepared != null && prepared.skeleton().isPresent()
                        && renderer != null && VanillaHumanoidCompat.isRegisteredByEfpi(key)
                        && !VanillaHumanoidCompat.isExternallyPatched(key)) {
                    try {
                        captureDetachedMultipart(mc, output, data, prepared);
                        row.put("result", "multipart_visual_diagnostic");
                    } catch (RuntimeException | LinkageError e) {
                        row.put("multipartPreviewReason", e.toString());
                    }
                }
            }
            if (data.containsKey("sourceDraw")) save(output, stem, data, row);
            return;
        }
        var meshProvider = renderer.getMeshProvider(patch);
        if (meshProvider == null || meshProvider.isEmpty()) {
            row.put("result", "mesh_provider_unavailable");
            return;
        }
        Armature arm = patch.getArmature();
        SkinnedMesh mesh = (SkinnedMesh) meshProvider.get();
        data.put("mesh", mesh(mesh));
        var joints = new ArrayList<Object>();
        joint(arm.rootJoint, -1, joints);
        data.put("joints", joints);
        data.put("originalClipSampling", "registered clip evaluated through native renderer joint modifier; no gameplay events or blending");
        data.put("bind", frame(mesh, arm, new Pose(), true));
        // Capture additional source RenderLayers generically at Bind Pose via production replay scopes.
        try {
            var bindFrame = (Map<String, Object>) data.get("bind");
            var bindDraw = (List<float[]>) bindFrame.get("nativeDraw");
            var descriptor = prepared == null ? null : prepared.skeleton().orElse(null);
            var primaryTex = original == null ? null : ((EntityRenderer) original).getTextureLocation(entity);
            var extraLayers = dev.nire9734.epicfightposture.compat.humanoid.client.ExtraLayerCaptureBridge.captureLayers(
                    mc, output, stem, entity, original, arm, mesh, descriptor, primaryTex, bindDraw);
            if (!extraLayers.isEmpty()) {
                data.put("extraLayers", extraLayers);
                row.put("extraLayerCount", extraLayers.size());
            }
        } catch (RuntimeException | LinkageError e) {
            row.put("extraLayersError", e.toString());
        }
        var live = patch.getAnimator().getPose(0);
        renderer.setJointTransforms(patch, arm, live, 0);
        data.put("live", frame(mesh, arm, live, true));
        var clips = new LinkedHashMap<String, Object>();
        var references = new LinkedHashMap<String, Object>();
        addClip(clips, references, "guard_break", selection.guard, patch, renderer, arm, mesh, true);
        addClip(clips, references, "execution", selection.execution, patch, renderer, arm, mesh, selection.executionTarget);
        addClip(clips, references, "assassination", selection.assassination, patch, renderer, arm, mesh, selection.assassinationEligible);
        saveReferenceTextures(mc, output, references);
        data.put("references", references);
        data.put("clips", clips);
        save(output, stem, data, row);
        row.put("result", "native_pair_captured");
        var actions = new LinkedHashMap<String, Object>();
        clips.forEach((action, value) -> {
            var result = new LinkedHashMap<>((Map<String, Object>) value);
            result.remove("frames");
            result.remove("sourceFrames");
            actions.put(action, result);
        });
        row.put("actions", actions);
    }

    private static void captureDetachedMultipart(Minecraft mc, Path output, Map<String, Object> data,
                                                 dev.nire9734.epicfightposture.compat.humanoid.client.PreparedHumanoidModel prepared)
            throws IOException {
        var armature = HumanoidArmatureFactory.create("multipart_preview",
            prepared.skeleton().orElseThrow(), Armatures.BIPED.get());
        var mesh = prepared.mesh().get();
        var clips = new LinkedHashMap<String, Object>();
        var references = new LinkedHashMap<String, Object>();
        // Use the lightweight humanoid patch's neutralize asset in the detached view.
        // No patch, animator dispatch, damage, packets, or renderer switch are applied to the observed entity.
        addClip(clips, references, "guard_break", Animations.BIPED_COMMON_NEUTRALIZED,
            null, null, armature, mesh, false);
        var guard = (Map<?, ?>) clips.get("guard_break");
        if (!guard.containsKey("frames") || !guard.containsKey("sourceFrames")) {
            throw new IllegalStateException("detached neutralize sample unavailable: " + guard.get("reason"));
        }
        saveReferenceTextures(mc, output, references);
        var joints = new ArrayList<Object>();
        joint(armature.rootJoint, -1, joints);
        var bind = frame(mesh, armature, new Pose(), true);
        data.put("mesh", mesh(mesh));
        data.put("joints", joints);
        data.put("bind", bind);
        data.put("live", bind);
        data.put("references", references);
        data.put("clips", clips);
        data.put("captureMode", "detached_multipart");
    }

    private static void saveReferenceTextures(Minecraft mc, Path output, Map<String, Object> references) throws IOException {
        for (var reference : references.values()) {
            @SuppressWarnings("unchecked")
            var fields = (Map<String, Object>) reference;
            String file = (String) fields.get("texture");
            if (!saveTexture(mc, output, new ResourceLocation((String) fields.get("textureId")), file)) {
                fields.remove("texture");
            }
        }
    }

    private static boolean saveTexture(Minecraft mc, Path output, ResourceLocation texture, String file) throws IOException {
        Path destination = output.resolve(file);
        if (Files.exists(destination)) return true;
        var resource = mc.getResourceManager().getResource(texture);
        if (resource.isEmpty()) return false;
        try (var input = resource.orElseThrow().open()) {
            byte[] bytes = input.readNBytes(8 * 1024 * 1024 + 1);
            if (bytes.length > 8 * 1024 * 1024) throw new IOException("texture exceeds capture budget");
            Files.write(destination, bytes);
        }
        return true;
    }

    // These are Epic Fight's registered mesh/armature pairs, keyed by the clip's armature identity.
    private static SourceRig sourceRig(Armature armature) {
        if (armature == Armatures.BIPED.get()) {
            return new SourceRig("biped", armature, Meshes.BIPED.get(),
                new ResourceLocation("minecraft", "textures/entity/player/wide/steve.png"));
        }
        if (armature == Armatures.ENDERMAN.get()) {
            return new SourceRig("enderman", armature, Meshes.ENDERMAN.get(),
                new ResourceLocation("minecraft", "textures/entity/enderman/enderman.png"));
        }
        if (armature == Armatures.IRON_GOLEM.get()) {
            return new SourceRig("iron_golem", armature, Meshes.IRON_GOLEM.get(),
                new ResourceLocation("minecraft", "textures/entity/iron_golem/iron_golem.png"));
        }
        if (armature == Armatures.SPIDER.get()) {
            return new SourceRig("spider", armature, Meshes.SPIDER.get(),
                new ResourceLocation("minecraft", "textures/entity/spider/spider.png"));
        }
        return null;
    }

    private static Map<String, Object> sourceGeometry(SourceRig source) {
        var data = new LinkedHashMap<String, Object>();
        var joints = new ArrayList<Object>();
        joint(source.armature.rootJoint, -1, joints);
        data.put("joints", joints);
        data.put("mesh", mesh(source.mesh));
        data.put("bind", jointMatrices(source.armature, new Pose()));
        data.put("texture", "ef_source_" + source.id + ".png");
        data.put("textureId", source.texture.toString());
        return data;
    }

    private static Map<String, Object> jointMatrices(Armature armature, Pose pose) {
        return Map.of("model", Arrays.stream(armature.getPoseAsTransformMatrix(pose, false)).map(BaseCapture::matrix).toList(),
            "skin", Arrays.stream(armature.getPoseAsTransformMatrix(pose, true)).map(BaseCapture::matrix).toList());
    }

    private static void save(Path output, String stem, Map<String, Object> data, Map<String, Object> row)
            throws IOException {
        try (var writer = Files.newBufferedWriter(output.resolve(stem + ".json"))) {
            JSON.toJson(data, writer);
        }
        row.put("file", stem + ".json");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<Object> captureOriginal(EntityRenderer renderer, LivingEntity entity, ResourceLocation texture) {
        var buffers = new LinkedHashMap<RenderType, VertexCapture>();
        var sink = new VertexCapture();
        renderer.render(entity, 0, 0, new PoseStack(), type -> {
            var mode = type.mode();
            if ((mode == VertexFormat.Mode.QUADS || mode == VertexFormat.Mode.TRIANGLES)
                    && type.toString().contains(texture.toString())) {
                return buffers.computeIfAbsent(type, key -> new VertexCapture());
            }
            return sink;
        }, 0xF000F0);
        var draws = new ArrayList<>();
        buffers.forEach((type, capture) -> {
            if (!capture.vertices().isEmpty()) {
                draws.add(Map.of("arity", type.mode() == VertexFormat.Mode.QUADS ? 4 : 3, "vertices", capture.vertices()));
            }
        });
        return draws;
    }

    private static List<Object> sourceNodes(dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot snapshot) {
        var nodes = new ArrayList<Object>();
        snapshot.nodes().values().stream().sorted(Comparator.comparing(n -> n.id())).forEach(node -> {
            var info = new LinkedHashMap<String, Object>();
            info.put("id", node.id());
            info.put("parent", node.parentId().orElse(""));
            info.put("evidence", node.toString());
            nodes.add(info);
        });
        return nodes;
    }

    private static void joint(Joint joint, int parent, List<Object> output) {
        output.add(Map.of("id", joint.getId(), "name", joint.getName(), "parent", parent, "local", matrix(joint.getLocalTransform())));
        for (Joint child : joint.getSubJoints()) joint(child, joint.getId(), output);
    }

    private static Map<String, Object> mesh(SkinnedMesh mesh) {
        if (mesh.positions().length > 60_000) throw new IllegalArgumentException("mesh vertex budget");
        var parts = new LinkedHashMap<String, Object>();
        int corners = 0;
        for (var entry : mesh.getPartEntry()) {
            var part = entry.getValue();
            List<int[]> indices = new ArrayList<>();
            for (var vertex : part.getVertices()) {
                if (++corners > 120_000) throw new IllegalArgumentException("mesh corner budget");
                indices.add(new int[]{vertex.position, vertex.normal, vertex.uv});
            }
            var view = new LinkedHashMap<String, Object>();
            view.put("hidden", part.isHidden());
            view.put("corners", indices);
            var transform = part.getVanillaPartTransform();
            if (transform != null) view.put("partTransform", matrix(transform));
            parts.put(entry.getKey(), view);
        }
        return Map.of("positions", mesh.positions(), "normals", mesh.normals(), "uv", mesh.uvs(), "joints",
            mesh.affectingJointIndices(), "weightIndices", mesh.affectingWeightIndices(), "counts",
            mesh.affectingJointCounts(), "weights", mesh.weights(), "parts", parts);
    }

    private static float[] matrix(OpenMatrix4f m) {
        return new float[]{m.m00, m.m10, m.m20, m.m30, m.m01, m.m11, m.m21, m.m31, m.m02, m.m12, m.m22, m.m32};
    }

    private static Map<String, Object> frame(SkinnedMesh mesh, Armature arm, Pose pose, boolean captureDraw) {
        var models = arm.getPoseAsTransformMatrix(pose, false);
        var skin = arm.getPoseAsTransformMatrix(pose, true);
        int vertexCount = mesh.positions().length / 3;
        int witnessCount = Math.min(vertexCount, 16);
        var probes = new float[witnessCount][4];
        for (int i = 0; i < witnessCount; i++) {
            int vertex = i * vertexCount / witnessCount;
            var point = new Vector4f();
            mesh.getVertexPosition(vertex, point, skin);
            probes[i] = new float[]{vertex, point.x, point.y, point.z};
        }
        var data = new LinkedHashMap<String, Object>();
        data.put("model", Arrays.stream(models).map(BaseCapture::matrix).toList());
        data.put("skin", Arrays.stream(skin).map(BaseCapture::matrix).toList());
        data.put("nativeVertices", probes);
        if (captureDraw) {
            var output = new VertexCapture();
            mesh.drawPosed(new PoseStack(), output, Mesh.DrawingFunction.NEW_ENTITY, 0xF000F0,
                1, 1, 1, 1, OverlayTexture.NO_OVERLAY, arm, models);
            data.put("nativeDraw", output.vertices());
        }
        return data;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void addClip(Map<String, Object> clips, Map<String, Object> references,
                                String action, AssetAccessor<? extends StaticAnimation> asset,
                                LivingEntityPatch patch, PatchedEntityRenderer renderer, Armature arm, SkinnedMesh mesh,
                                boolean eligible) {
        var result = new LinkedHashMap<String, Object>();
        clips.put(action, result);
        result.put("selectionEligible", eligible);
        if (asset == null || asset.isEmpty()) {
            result.put("state", "unassigned");
            return;
        }
        try {
            var anim = asset.get();
            var clip = anim.getAnimationClip();
            result.put("animation", anim.getRegistryName().toString());
            float duration = clip.getClipTime();
            int frames = (int) Math.ceil(duration * 60.0) + 1;
            if (!Float.isFinite(duration) || duration <= 0 || frames > MAX_FRAMES) {
                throw new IllegalArgumentException("clip duration or budget: " + duration);
            }
            var sampled = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < frames; i++) {
                float time = Math.min(duration, i / 60f);
                if (i > 0 && time <= Math.min(duration, (i - 1) / 60f)) break;
                var pose = patch == null ? clip.getPoseInTime(time) : anim.getPoseByTime(patch, time, 0);
                if (renderer != null) renderer.setJointTransforms(patch, arm, pose, 0);
                var frame = new LinkedHashMap<>(frame(mesh, arm, pose, i % 60 == 0));
                frame.put("time", time);
                sampled.add(frame);
            }
            result.put("state", eligible ? "selected_sampled" : "diagnostic_selected_sampled");
            result.put("frames", sampled);
            try {
                var source = sourceRig(anim.getArmature().get());
                if (source != null) {
                    references.computeIfAbsent(source.id, ignored -> sourceGeometry(source));
                    var sourceFrames = new ArrayList<Map<String, Object>>(sampled.size());
                    for (var targetFrame : sampled) {
                        float time = (float) targetFrame.get("time");
                        var sourceFrame = new LinkedHashMap<>(jointMatrices(source.armature, clip.getPoseInTime(time)));
                        sourceFrame.put("time", time);
                        sourceFrames.add(sourceFrame);
                    }
                    result.put("source", source.id);
                    result.put("sourceFrames", sourceFrames);
                }
            } catch (RuntimeException | LinkageError e) {
                result.put("sourceReason", e.toString());
            }
        } catch (RuntimeException | LinkageError e) {
            result.put("state", "capture_failed");
            result.put("reason", e.toString());
        }
    }
}
