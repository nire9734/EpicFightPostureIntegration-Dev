package dev.nire9734.epicfightposture.base;

import com.google.gson.GsonBuilder;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.PostureManager;
import dev.nire9734.epicfightposture.compat.humanoid.LightweightHumanoidPatch;
import dev.nire9734.epicfightposture.compat.humanoid.client.HumanoidBackendRegistry;
import net.minecraft.client.Minecraft;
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
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Isolated live verification probe for newly admitted non-multipart humanoids
 * ({@code cataclysm:kobolediator} and {@code cataclysm:koboleton}).
 * Gated strictly by {@code -Defpi.base.kobole=true}.
 */
@Mod.EventBusSubscriber(modid = "epicfight_posture_integration", value = Dist.CLIENT)
public final class KoboleVerifyProbe {
    private static final List<String> TARGETS = List.of("cataclysm:kobolediator", "cataclysm:koboleton");
    private static final String WORLD = "efpi-kobole-probe";
    private static boolean starting, completed, requested;
    private static volatile boolean serverDone;
    private static int ticks;
    private static int idx;
    private static String phase = "SPAWN";
    private static int phaseTicks;
    private static volatile int currentEntityId = -1;
    private static volatile String currentTargetId = "";
    private static volatile boolean clientOverrideSeen;
    private static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    private static final Map<String, Object> CURRENT = new LinkedHashMap<>();

    private KoboleVerifyProbe() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("efpi.base.kobole") || completed) return;
        String output = System.getProperty("efpi.base.output");
        if (output == null) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (!starting && mc.screen != null && mc.getOverlay() == null && mc.level == null
                    && !mc.getEntityRenderDispatcher().renderers.isEmpty()) {
                starting = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(WORLD,
                        new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7777, false, false),
                        registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            ticks++;
            if (currentEntityId >= 0) {
                Entity ce = mc.level.getEntity(currentEntityId);
                if (ce instanceof LivingEntity le) {
                    var cp = EpicFightCapabilities.getEntityPatch(le, LivingEntityPatch.class);
                    if (cp != null && cp.overrideRender()) {
                        clientOverrideSeen = true;
                    }
                }
            }
            if (!requested && ticks >= 40) {
                requested = true;
                UUID pid = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                // Capture client-side prepared mesh info for both targets on render thread first.
                Map<String, Map<String, Object>> clientInfo = new LinkedHashMap<>();
                for (String idStr : TARGETS) {
                    EntityType<?> t = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(idStr));
                    var prep = t == null ? null : HumanoidBackendRegistry.prepared(t);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("hasPreparedModel", prep != null);
                    if (prep != null) {
                        m.put("backend", prep.backendId());
                        var mesh = prep.mesh() == null ? null : prep.mesh().get();
                        m.put("hasMesh", mesh != null);
                        if (mesh != null) {
                            m.put("vertexCount", mesh.positions().length / 3);
                            m.put("partCount", mesh.getAllParts().size());
                        }
                        m.put("hasDescriptor", prep.skeleton().isPresent());
                    }
                    clientInfo.put(idStr, m);
                    System.out.println("[EFPI-KOBOLE] CLIENT_PREP " + idStr + " " + m);
                }
                server.execute(() -> stepServer(server.getPlayerList().getPlayer(pid), clientInfo));
            } else if (requested && !serverDone) {
                UUID pid = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                server.execute(() -> stepServer(server.getPlayerList().getPlayer(pid), null));
            }
            if (serverDone && !completed) {
                completed = true;
                Path out = Path.of(output).resolve("kobole_verify.json");
                Files.createDirectories(out.getParent());
                Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(RESULTS));
                System.out.println("[EFPI-KOBOLE] REPORT_WRITTEN " + out);
                mc.stop();
            }
        } catch (Throwable t) {
            t.printStackTrace();
            completed = true;
            mc.stop();
        }
    }

    private static Map<String, Map<String, Object>> savedClientInfo = Map.of();

    private static void stepServer(ServerPlayer player, Map<String, Map<String, Object>> clientInfo) {
        if (clientInfo != null) savedClientInfo = clientInfo;
        if (player == null || serverDone) return;
        var level = player.serverLevel();
        phaseTicks++;
        if (idx >= TARGETS.size()) {
            serverDone = true;
            return;
        }
        String idStr = TARGETS.get(idx);
        switch (phase) {
            case "SPAWN" -> {
                CURRENT.clear();
                clientOverrideSeen = false;
                CURRENT.put("id", idStr);
                CURRENT.put("clientPrep", savedClientInfo.getOrDefault(idStr, Map.of()));
                EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(idStr));
                Entity e = type.create(level);
                if (!(e instanceof Mob mob)) {
                    CURRENT.put("error", "not a Mob");
                    RESULTS.add(new LinkedHashMap<>(CURRENT));
                    idx++;
                    return;
                }
                mob.moveTo(player.getX(), player.getY(), player.getZ() + 4.0, 180.0f, 0.0f);
                mob.setNoAi(true);
                mob.yBodyRot = 180.0f;
                mob.yHeadRot = 180.0f;
                level.addFreshEntity(mob);
                currentEntityId = mob.getId();
                currentTargetId = idStr;
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Items.NETHERITE_SWORD.getDefaultInstance());
                var pPatch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
                if (pPatch instanceof ServerPlayerPatch spp) spp.toEpicFightMode(true);
                phase = "INSPECT";
                phaseTicks = 0;
            }
            case "INSPECT" -> {
                if (phaseTicks < 5) return;
                Entity e = level.getEntity(currentEntityId);
                if (!(e instanceof Mob mob)) {
                    phase = "NEXT";
                    return;
                }
                var patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
                var pPatch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
                CURRENT.put("patchClass", patch == null ? "null" : patch.getClass().getSimpleName());
                CURRENT.put("isLightweightHumanoid", patch instanceof LightweightHumanoidPatch);
                CURRENT.put("patchInitialized", patch != null && patch.isInitialized());
                if (patch != null && patch.getArmature() != null) {
                    CURRENT.put("armatureName", patch.getArmature().toString());
                    CURRENT.put("armatureJointCount", patch.getArmature().getJointNumber());
                }
                var ps = PostureManager.syncState(mob, true);
                CURRENT.put("postureInitial", ps == null ? "null" : ps.current() + "/" + ps.max());
                CURRENT.put("maxHp", mob.getMaxHealth());

                // Assassination eligibility check (rear)
                mob.yBodyRot = 180.0f;
                mob.setYRot(180.0f);
                player.teleportTo(mob.getX(), mob.getY(), mob.getZ() + 2.0);
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());
                boolean canAssass = pPatch != null && patch != null && ExecutionHandler.canAssassinate(pPatch, patch);
                boolean tryAssass = ExecutionHandler.tryAssassinate(player);
                CURRENT.put("canAssassinate", canAssass);
                CURRENT.put("tryAssassinate", tryAssass);

                // Trigger guard break cleanly via PostureManager.debugBreak
                try {
                    var m = PostureManager.class.getDeclaredMethod("debugBreak", LivingEntity.class);
                    m.setAccessible(true);
                    CURRENT.put("debugBreakResult", String.valueOf(m.invoke(null, mob)));
                } catch (Throwable t) {
                    CURRENT.put("debugBreakError", t.toString());
                }
                phase = "WAIT_BREAK";
                phaseTicks = 0;
            }
            case "WAIT_BREAK" -> {
                if (phaseTicks < 10) return;
                Entity e = level.getEntity(currentEntityId);
                if (!(e instanceof Mob mob)) {
                    phase = "NEXT";
                    return;
                }
                var ps = PostureManager.syncState(mob, true);
                var patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
                var pPatch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
                CURRENT.put("brokenActive", ps != null && ps.broken());
                CURRENT.put("protDuringBreak", ExecutionVictimProtection.active(mob));
                CURRENT.put("clientOverrideSeen", clientOverrideSeen);

                // Test normal execution eligibility (front)
                mob.yBodyRot = 180.0f;
                player.teleportTo(mob.getX(), mob.getY(), mob.getZ() - 2.2);
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());
                boolean supported = pPatch != null && patch != null && ExecutionHandler.isTargetSupported(pPatch, patch);
                boolean canExec = pPatch != null && patch != null && ExecutionHandler.canExecute(player, pPatch, mob, patch);
                boolean tryExec = ExecutionHandler.tryExecute(player);
                CURRENT.put("execSupported", supported);
                CURRENT.put("canExecute", canExec);
                CURRENT.put("tryExecuteStarted", tryExec);
                phase = "KILL_CLEANUP";
                phaseTicks = 0;
            }
            case "KILL_CLEANUP" -> {
                if (phaseTicks < 15) return;
                Entity e = level.getEntity(currentEntityId);
                if (e instanceof Mob mob) {
                    mob.kill();
                }
                phase = "AFTER_KILL";
                phaseTicks = 0;
            }
            case "AFTER_KILL" -> {
                if (phaseTicks < 10) return;
                Entity e = level.getEntity(currentEntityId);
                if (e instanceof Mob mob) {
                    CURRENT.put("protAfterDeath", ExecutionVictimProtection.active(mob));
                    CURRENT.put("postureAfterDeath", String.valueOf(PostureManager.syncState(mob, true)));
                } else {
                    CURRENT.put("protAfterDeath", false);
                    CURRENT.put("postureAfterDeath", "removed");
                }
                System.out.println("[EFPI-KOBOLE] RESULT " + currentTargetId + " " + CURRENT);
                RESULTS.add(new LinkedHashMap<>(CURRENT));
                currentEntityId = -1;
                idx++;
                phase = "SPAWN";
                phaseTicks = 0;
            }
        }
    }
}
