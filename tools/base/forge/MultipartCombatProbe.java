package dev.nire9734.epicfightposture.base;

import com.google.gson.GsonBuilder;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.MultipartJointBinder;
import dev.nire9734.epicfightposture.PostureManager;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidRenderState;
import dev.nire9734.epicfightposture.compat.humanoid.LightweightHumanoidPatch;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.shelmarow.combat_evolution.execution.ExecutionHandler;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Isolated live combat verification probe for Netherite Monstrosity under
 * {@code -Defpi.base.combat=true -Defpi.diagnosticMultipartParent=true}.
 * Never touches production behavior or runs outside a dedicated .efpi-local dir.
 */
@Mod.EventBusSubscriber(modid = "epicfight_posture_integration", value = Dist.CLIENT)
public final class MultipartCombatProbe {
    private static final String WORLD = "efpi-combat-probe";
    private static final String TARGET_ID = "cataclysm:netherite_monstrosity";

    private static boolean starting;
    private static boolean completed;
    private static boolean serverSpawnRequested;
    private static volatile int targetId = -1;
    private static volatile UUID targetUuid;
    private static volatile String serverPhase = "INIT";
    private static volatile boolean serverDone;
    private static volatile boolean requestClientCheck;
    private static volatile String pendingClientCheckLabel;

    private static int ticksInWorld;
    private static int serverTick;
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> POSE_SAMPLES = new ArrayList<>();
    private static final List<String> LOG = new ArrayList<>();

    private static volatile boolean clientSawPristineHud;
    private static volatile boolean clientSawBrokenHud;
    private static volatile boolean clientSawProtectionDuringBreak;
    private static volatile boolean clientSawRenderOverrideDuringBreak;
    private static volatile boolean clientSawProtectionDuringExec;
    private static volatile boolean clientClearedAfterDeath;
    private static volatile int clientAttachedTick = -1;

    private MultipartCombatProbe() {}

    private static void note(String msg) {
        System.out.println("[EFPI-COMBAT] " + msg);
        synchronized (LOG) {
            LOG.add(msg);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("efpi.base.combat") || completed) return;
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
                        new WorldOptions(4242, false, false),
                        registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            ticksInWorld++;

            if (!serverSpawnRequested && ticksInWorld >= 40) {
                RigProportionAudit.dumpOnce(mc, output);
                serverSpawnRequested = true;
                UUID playerId = mc.player.getUUID();
                var server = mc.getSingleplayerServer();
                server.execute(() -> runServerStep(server.getPlayerList().getPlayer(playerId)));
            }

            if (targetId >= 0 && targetUuid != null) {
                Entity ce = mc.level.getEntity(targetId);
                if (ce instanceof LivingEntity living) {
                    var cPatch = EpicFightCapabilities.getEntityPatch(living, LivingEntityPatch.class);
                    if (clientAttachedTick < 0 && cPatch instanceof LightweightHumanoidPatch) {
                        clientAttachedTick = ticksInWorld;
                        note("CLIENT attached LightweightHumanoidPatch at clientTick=" + ticksInWorld);
                    }
                    var hud = ClientPostureStore.get(targetId, targetUuid);
                    boolean prot = ClientExecutionProtection.active(targetId, targetUuid);
                    boolean ovr = HumanoidRenderState.shouldOverride(living);
                    if (hud != null && !hud.broken && !clientSawPristineHud) {
                        clientSawPristineHud = true;
                        note("CLIENT saw pristine HUD before hit: " + hud.current + "/" + hud.max);
                    }
                    if (hud != null && hud.broken && !clientSawBrokenHud) {
                        clientSawBrokenHud = true;
                        note("CLIENT saw broken HUD: " + hud.current + "/" + hud.max);
                    }
                    if (prot && "WAIT_BREAK".equals(serverPhase) && !clientSawProtectionDuringBreak) {
                        clientSawProtectionDuringBreak = true;
                        note("CLIENT saw protection active during guard break");
                    }
                    if (ovr && "WAIT_BREAK".equals(serverPhase) && !clientSawRenderOverrideDuringBreak) {
                        clientSawRenderOverrideDuringBreak = true;
                        note("CLIENT saw overrideRender=true during guard break");
                    }
                    if (prot && "WAIT_EXEC_END".equals(serverPhase) && !clientSawProtectionDuringExec) {
                        clientSawProtectionDuringExec = true;
                        note("CLIENT saw protection active during execution");
                    }
                    if (requestClientCheck && pendingClientCheckLabel != null) {
                        String label = pendingClientCheckLabel;
                        requestClientCheck = false;
                        samplePose(label, "CLIENT", living, cPatch);
                    }
                    if ("POST_DEATH".equals(serverPhase) && hud == null && !prot) {
                        clientClearedAfterDeath = true;
                    }
                } else if ("POST_DEATH".equals(serverPhase)) {
                    var hud = ClientPostureStore.get(targetId, targetUuid);
                    boolean prot = ClientExecutionProtection.active(targetId, targetUuid);
                    if (hud == null && !prot) clientClearedAfterDeath = true;
                }
            }

            if (serverDone || ticksInWorld > 1200) {
                if (!serverDone) note("TIMEOUT at clientTick=" + ticksInWorld + " phase=" + serverPhase);
                completed = true;
                REPORT.put("clientAttachedTick", clientAttachedTick);
                REPORT.put("clientSawPristineHud", clientSawPristineHud);
                REPORT.put("clientSawBrokenHud", clientSawBrokenHud);
                REPORT.put("clientSawProtectionDuringBreak", clientSawProtectionDuringBreak);
                REPORT.put("clientSawRenderOverrideDuringBreak", clientSawRenderOverrideDuringBreak);
                REPORT.put("clientSawProtectionDuringExec", clientSawProtectionDuringExec);
                REPORT.put("clientClearedAfterDeath", clientClearedAfterDeath);
                REPORT.put("poseSamples", POSE_SAMPLES);
                REPORT.put("log", LOG);
                Path out = Path.of(output);
                Files.createDirectories(out);
                Files.writeString(out.resolve("combat_probe.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(REPORT));
                note("combat probe complete -> " + out.resolve("combat_probe.json"));
                mc.stop();
            }
        } catch (Throwable t) {
            completed = true;
            System.err.println("[EFPI-COMBAT] failed: " + t);
            t.printStackTrace();
            mc.stop();
        }
    }

    private static List<MultipartJointBinder.JointPose> snapshotJoints(Armature arm, Pose pose) {
        OpenMatrix4f[] models = arm.getPoseAsTransformMatrix(pose, false);
        List<MultipartJointBinder.JointPose> out = new ArrayList<>();
        collectJoints(arm.rootJoint, models, out);
        return out;
    }

    private static void collectJoints(Joint j, OpenMatrix4f[] models, List<MultipartJointBinder.JointPose> out) {
        OpenMatrix4f m = models[j.getId()];
        double[] rot = {
                m.m00, m.m10, m.m20,
                m.m01, m.m11, m.m21,
                m.m02, m.m12, m.m22
        };
        out.add(new MultipartJointBinder.JointPose(j.getId(), new MultipartJointBinder.Vec3(m.m30, m.m31, m.m32), rot));
        for (Joint child : j.getSubJoints()) collectJoints(child, models, out);
    }

    private static List<MultipartJointBinder.PartSample> snapshotParts(LivingEntity living) {
        PartEntity<?>[] parts = living.getParts();
        if (parts == null || parts.length == 0) return List.of();
        List<MultipartJointBinder.PartSample> out = new ArrayList<>(parts.length);
        for (PartEntity<?> p : parts) {
            if (p == null) continue;
            var box = p.getBoundingBox();
            var c = box.getCenter();
            out.add(new MultipartJointBinder.PartSample(
                    p.getId(), System.identityHashCode(p),
                    new MultipartJointBinder.Vec3(c.x, c.y, c.z),
                    0.5 * box.getXsize(),
                    0.5 * box.getYsize(),
                    0.5 * box.getZsize()
            ));
        }
        return out;
    }

    private static void samplePose(String label, String side, LivingEntity living, LivingEntityPatch<?> patch) {
        if (patch == null || patch.getArmature() == null) return;
        PartEntity<?>[] parts = living.getParts();
        if (parts == null || parts.length == 0 || parts[0] == null) return;
        Armature arm = patch.getArmature();
        Joint head = arm.searchJointByName("Head");
        if (head == null) return;
        Pose pose = label.equals("BIND") ? new Pose() : patch.getAnimator().getPose(0);
        OpenMatrix4f[] models = arm.getPoseAsTransformMatrix(pose, false);
        OpenMatrix4f hm = models[head.getId()];
        // Model-space Head joint position -> world space via entity yaw (180 - yBodyRot)
        double mx = hm.m30, my = hm.m31, mz = hm.m32;
        double rad = Math.toRadians(180.0 - living.yBodyRot);
        double cos = Math.cos(rad), sin = Math.sin(rad);
        double wx = living.getX() + (mx * cos + mz * sin);
        double wy = living.getY() + my;
        double wz = living.getZ() + (-mx * sin + mz * cos);
        Vec3 pc = parts[0].getBoundingBox().getCenter();
        double dx = wx - pc.x, dy = wy - pc.y, dz = wz - pc.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("label", label);
        row.put("side", side);
        row.put("yBodyRot", living.yBodyRot);
        row.put("yHeadRot", living.yHeadRot);
        row.put("xRot", living.getXRot());
        row.put("modelHead", List.of(round(mx), round(my), round(mz)));
        row.put("worldHead", List.of(round(wx), round(wy), round(wz)));
        row.put("worldPartCenter", List.of(round(pc.x), round(pc.y), round(pc.z)));
        row.put("delta", List.of(round(dx), round(dy), round(dz)));
        row.put("dist", round(dist));
        row.put("relPartOffset", List.of(round(pc.x - living.getX()), round(pc.y - living.getY()), round(pc.z - living.getZ())));
        synchronized (POSE_SAMPLES) {
            POSE_SAMPLES.add(row);
        }
        note(String.format("POSE %s/%s yBody=%.1f modelHead=(%.2f,%.2f,%.2f) worldHead=(%.2f,%.2f,%.2f) part=(%.2f,%.2f,%.2f) dist=%.2f",
                label, side, living.yBodyRot, mx, my, mz, wx, wy, wz, pc.x, pc.y, pc.z, dist));
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private static State activeState;

    private static void runServerStep(ServerPlayer player) {
        if (player == null) {
            REPORT.put("error", "missing server player");
            serverDone = true;
            return;
        }
        var level = player.serverLevel();
        var type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(TARGET_ID));
        if (type == null || !(type.create(level) instanceof Mob mob)) {
            REPORT.put("error", "cannot create " + TARGET_ID);
            serverDone = true;
            return;
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, Items.IRON_SWORD.getDefaultInstance());
        mob.moveTo(player.getX(), player.getY(), player.getZ() + 4.0, 180.0f, 0.0f);
        mob.yBodyRot = 180.0f;
        mob.yHeadRot = 180.0f;
        mob.setNoAi(false);
        mob.setInvulnerable(false);
        level.addFreshEntity(mob);
        targetId = mob.getId();
        targetUuid = mob.getUUID();
        note("SERVER spawned " + TARGET_ID + " id=" + targetId + " hp=" + mob.getHealth() + "/" + mob.getMaxHealth());

        // Advance deterministically at 1 step per real server tick.
        serverTick = 0;
        activeState = new State(player, mob);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("efpi.base.combat")) return;
        State s = activeState;
        if (s == null || completed || serverDone) return;
        stepState(s);
    }

    private static final class State {
        final ServerPlayer player;
        final Mob mob;
        int phaseTicks;
        float hpBeforePart;
        float postureBeforePart;
        float partHpLoss;
        float partPostureLoss;
        float hpBeforeBody;
        float bodyHpLoss;
        float bodyPostureLoss;
        float postureBeforeBody;
        int execWaitTicks;
        boolean execStarted;
        boolean execProtSeen;
        int naturalHitCount;
        boolean naturalBreakAchieved;
        int spacedHitCount;
        float spacedHpLossSum;
        float spacedPostureLossSum;
        float spacedHpBefore;
        float spacedPostureBefore;
        boolean midExecKilled;
        MultipartJointBinder.BindingResult binderResult;

        State(ServerPlayer player, Mob mob) {
            this.player = player;
            this.mob = mob;
        }
    }

    private static void stepState(State s) {
        if (completed || serverDone) return;
        serverTick++;
        s.phaseTicks++;
        Mob mob = s.mob;
        ServerPlayer player = s.player;
        var level = player.serverLevel();
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, LivingEntityPatch.class);
        LivingEntityPatch<?> pPatch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);

        switch (serverPhase) {
            case "INIT" -> {
                if (patch instanceof LightweightHumanoidPatch && clientAttachedTick >= 0) {
                    REPORT.put("serverAttachedTick", serverTick);
                    note("SERVER attached LightweightHumanoidPatch at serverTick=" + serverTick);
                    serverPhase = "WAIT_PRISTINE_SYNC";
                    s.phaseTicks = 0;
                } else if (serverTick > 200) {
                    REPORT.put("error", "attach timeout srv=" + (patch == null ? "null" : patch.getClass().getSimpleName()) + " cliTick=" + clientAttachedTick);
                    serverDone = true;
                    return;
                }
            }
            case "WAIT_PRISTINE_SYNC" -> {
                if (s.phaseTicks >= 5) {
                    samplePose("BIND", "SERVER", mob, patch);
                    samplePose("IDLE", "SERVER", mob, patch);
                    if (patch != null && patch.getArmature() != null) {
                        var bindJoints = snapshotJoints(patch.getArmature(), new Pose());
                        var bindParts = snapshotParts(mob);
                        var entityVec = new MultipartJointBinder.Vec3(mob.getX(), mob.getY(), mob.getZ());
                        long skelGen = System.identityHashCode(patch.getArmature());
                        var boundOpt = MultipartJointBinder.bind(skelGen, mob.getBbHeight(), entityVec, mob.yBodyRot, bindParts, bindJoints);
                        if (boundOpt.isPresent()) {
                            s.binderResult = boundOpt.get();
                            var summary = new ArrayList<String>();
                            s.binderResult.bindings().forEach((pid, b) -> {
                                Joint j = patch.getArmature().searchJointById(b.jointId());
                                summary.add("part#" + pid + "->joint#" + b.jointId() + "(" + (j == null ? "?" : j.getName()) + ") d=" + round(b.bindDistance()));
                            });
                            REPORT.put("binderMatches", summary);
                            REPORT.put("binderUnmappedCount", s.binderResult.unmappedPartIds().size());
                            note("BINDER matched=" + summary + " unmapped=" + s.binderResult.unmappedPartIds().size());
                        }
                    }
                    pendingClientCheckLabel = "IDLE";
                    requestClientCheck = true;
                    s.hpBeforePart = mob.getHealth();
                    var ps = PostureManager.syncState(mob, true);
                    s.postureBeforePart = ps == null ? -1f : ps.current();
                    REPORT.put("postureInitial", s.postureBeforePart);
                    REPORT.put("postureMax", ps == null ? -1f : ps.max());
                    PartEntity<?>[] parts = mob.getParts();
                    if (parts != null && parts.length > 0 && parts[0] != null) {
                        mob.invulnerableTime = 0;
                        boolean hit = parts[0].hurt(level.damageSources().playerAttack(player), 10.0f);
                        note("PART HIT result=" + hit + " hpBefore=" + s.hpBeforePart + " postureBefore=" + s.postureBeforePart);
                        REPORT.put("partHitAccepted", hit);
                    }
                    serverPhase = "AFTER_PART_HIT";
                    s.phaseTicks = 0;
                }
            }
            case "AFTER_PART_HIT" -> {
                if (s.phaseTicks >= 5) {
                    s.partHpLoss = s.hpBeforePart - mob.getHealth();
                    var ps = PostureManager.syncState(mob, true);
                    s.partPostureLoss = ps == null ? -1f : (s.postureBeforePart - ps.current());
                    REPORT.put("partHpLoss", s.partHpLoss);
                    REPORT.put("partPostureLoss", s.partPostureLoss);
                    note("AFTER_PART_HIT hpLoss=" + s.partHpLoss + " postureLoss=" + s.partPostureLoss);

                    s.hpBeforeBody = mob.getHealth();
                    s.postureBeforeBody = ps == null ? -1f : ps.current();
                    mob.invulnerableTime = 0;
                    boolean hit = mob.hurt(level.damageSources().playerAttack(player), 10.0f);
                    REPORT.put("bodyHitAccepted", hit);
                    note("BODY HIT result=" + hit + " hpBefore=" + s.hpBeforeBody + " postureBefore=" + s.postureBeforeBody);
                    serverPhase = "AFTER_BODY_HIT";
                    s.phaseTicks = 0;
                }
            }
            case "AFTER_BODY_HIT" -> {
                if (s.phaseTicks >= 5) {
                    s.bodyHpLoss = s.hpBeforeBody - mob.getHealth();
                    var ps = PostureManager.syncState(mob, true);
                    s.bodyPostureLoss = ps == null ? -1f : (s.postureBeforeBody - ps.current());
                    double ratio = s.bodyHpLoss > 0f ? s.partHpLoss / s.bodyHpLoss : Double.NaN;
                    REPORT.put("bodyHpLoss", s.bodyHpLoss);
                    REPORT.put("bodyPostureLoss", s.bodyPostureLoss);
                    REPORT.put("partVsBodyHpRatio", round(ratio));
                    note("AFTER_BODY_HIT hpLoss=" + s.bodyHpLoss + " postureLoss=" + s.bodyPostureLoss + " ratio=" + round(ratio));

                    // Test Cataclysm invulnerability (getAttackState() == 4)
                    try {
                        var getAS = mob.getClass().getMethod("getAttackState");
                        var setAS = mob.getClass().getMethod("setAttackState", int.class);
                        int prevAS = (int) getAS.invoke(mob);
                        float hpInv = mob.getHealth();
                        setAS.invoke(mob, 4);
                        mob.invulnerableTime = 0;
                        boolean invHit = mob.hurt(level.damageSources().playerAttack(player), 10.0f);
                        float hpAfterInv = mob.getHealth();
                        setAS.invoke(mob, prevAS);
                        REPORT.put("invulnState4Blocked", !invHit && hpAfterInv == hpInv);
                        note("INVULN attackState=4 blocked=" + (!invHit && hpAfterInv == hpInv) + " hit=" + invHit);
                    } catch (Throwable t) {
                        REPORT.put("invulnTestError", t.toString());
                    }

                    // Put player into Epic Fight battle mode so CE tryAssassinate/tryExecute evaluate real player paths.
                    if (pPatch instanceof yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch spp) {
                        spp.toEpicFightMode(true);
                        REPORT.put("playerEpicFightMode", spp.isEpicFightMode());
                    }

                    // Test behind-assassination eligibility (boss rule must stay false!)
                    mob.yBodyRot = 180.0f;
                    mob.setYRot(180.0f);
                    player.teleportTo(mob.getX(), mob.getY(), mob.getZ() + 2.2);
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());
                    boolean canAssass = pPatch != null && patch != null && ExecutionHandler.canAssassinate(pPatch, patch);
                    boolean tryAssass = ExecutionHandler.tryAssassinate(player);
                    REPORT.put("canAssassinate", canAssass);
                    REPORT.put("tryAssassinate", tryAssass);
                    note("ASSASSINATION boss check (EF mode): canAssassinate=" + canAssass + " tryAssassinate=" + tryAssass);

                    // Quantitative dpsCap measurement: 5 real playerAttack(19.0f) hits spaced 20 ticks (1.0s) apart
                    // (strictly under Cataclysm dpsCap=20.0, zero formula changes).
                    player.teleportTo(mob.getX(), mob.getY(), mob.getZ() - 2.5);
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());
                    s.spacedHitCount = 0;
                    s.spacedHpLossSum = 0.0f;
                    s.spacedPostureLossSum = 0.0f;
                    s.spacedHpBefore = mob.getHealth();
                    var psSpaced = PostureManager.syncState(mob, true);
                    s.spacedPostureBefore = psSpaced == null ? -1f : psSpaced.current();
                    serverPhase = "DPS_CAP_PROBE";
                    s.phaseTicks = 0;
                }
            }
            case "DPS_CAP_PROBE" -> {
                if (s.phaseTicks == 1 && s.spacedHitCount < 5) {
                    s.spacedHpBefore = mob.getHealth();
                    var ps = PostureManager.syncState(mob, true);
                    s.spacedPostureBefore = ps == null ? -1f : ps.current();
                    mob.invulnerableTime = 0;
                    mob.hurt(level.damageSources().playerAttack(player), 19.0f);
                } else if (s.phaseTicks == 5 && s.spacedHitCount < 5) {
                    float hpLoss = s.spacedHpBefore - mob.getHealth();
                    var ps = PostureManager.syncState(mob, true);
                    float postLoss = ps == null ? 0f : (s.spacedPostureBefore - ps.current());
                    s.spacedHpLossSum += hpLoss;
                    s.spacedPostureLossSum += Math.max(0f, postLoss);
                    s.spacedHitCount++;
                    note(String.format("SPACED_HIT #%d (19.0f/1.0s) hpLoss=%.3f postureLoss=%.4f",
                            s.spacedHitCount, hpLoss, postLoss));
                } else if (s.phaseTicks >= 20) {
                    if (s.spacedHitCount >= 5) {
                        float avgHp = s.spacedHpLossSum / 5.0f;
                        float avgPost = s.spacedPostureLossSum / 5.0f;
                        float maxPost = PostureManager.syncState(mob, true) == null ? 48.44f : PostureManager.syncState(mob, true).max();
                        double hitsToKill = avgHp > 0f ? mob.getMaxHealth() / avgHp : Double.POSITIVE_INFINITY;
                        double hitsToBreak = avgPost > 0f ? maxPost / avgPost : Double.POSITIVE_INFINITY;
                        Map<String, Object> dpsReport = new LinkedHashMap<>();
                        dpsReport.put("spacedHits", 5);
                        dpsReport.put("rawDamagePerHit", 19.0);
                        dpsReport.put("intervalTicks", 20);
                        dpsReport.put("avgHpLossPerHit", round(avgHp));
                        dpsReport.put("avgPostureLossPerHit", round(avgPost));
                        dpsReport.put("hitsToKill", round(hitsToKill));
                        dpsReport.put("hitsToBreak", round(hitsToBreak));
                        dpsReport.put("canBreakBeforeDeathVanillaHit", hitsToBreak < hitsToKill);
                        REPORT.put("dpsCapQuant", dpsReport);
                        note(String.format("DPS_CAP_QUANT avgHp=%.3f avgPost=%.4f hitsToKill=%.1f hitsToBreak=%.1f breakBeforeDeath=%s",
                                avgHp, avgPost, hitsToKill, hitsToBreak, hitsToBreak < hitsToKill));
                        try {
                            var m = PostureManager.class.getDeclaredMethod("debugBreak", LivingEntity.class);
                            m.setAccessible(true);
                            Object res = m.invoke(null, mob);
                            REPORT.put("debugBreakResult", String.valueOf(res));
                            note("GUARD_BREAK fallback triggered: " + res);
                        } catch (Throwable t) {
                            REPORT.put("debugBreakError", t.toString());
                        }
                        serverPhase = "WAIT_BREAK";
                    }
                    s.phaseTicks = 0;
                }
            }
            case "WAIT_BREAK" -> {
                if (s.phaseTicks == 10) {
                    var ps = PostureManager.syncState(mob, true);
                    boolean prot = ExecutionVictimProtection.active(mob);
                    REPORT.put("serverBrokenDuringBreak", ps != null && ps.broken());
                    REPORT.put("serverProtDuringBreak", prot);
                    note("WAIT_BREAK tick=10 broken=" + (ps != null && ps.broken()) + " prot=" + prot);
                    samplePose("GUARD_BREAK_10", "SERVER", mob, patch);
                    pendingClientCheckLabel = "GUARD_BREAK_10";
                    requestClientCheck = true;
                }
                if (s.phaseTicks == 25) {
                    samplePose("GUARD_BREAK_25", "SERVER", mob, patch);
                    if (s.binderResult != null && patch != null && patch.getArmature() != null) {
                        var animJoints = snapshotJoints(patch.getArmature(), patch.getAnimator().getPose(0));
                        var curParts = snapshotParts(mob);
                        var entityVec = new MultipartJointBinder.Vec3(mob.getX(), mob.getY(), mob.getZ());
                        long skelGen = System.identityHashCode(patch.getArmature());
                        var followOpt = MultipartJointBinder.computeFollowTargets(
                                skelGen, s.binderResult, curParts, animJoints, entityVec, mob.yBodyRot, 16.0);
                        if (followOpt.isPresent()) {
                            var targets = followOpt.get();
                            for (var t : targets) {
                                note(String.format("BINDER_FOLLOW GUARD_BREAK_25 part#%d->joint#%d target=(%.2f,%.2f,%.2f)",
                                        t.partEntityId(), t.jointId(), t.worldCenter().x(), t.worldCenter().y(), t.worldCenter().z()));
                            }
                            REPORT.put("binderFollowGuardBreak25Count", targets.size());
                        } else {
                            REPORT.put("binderFollowGuardBreak25Count", -1);
                        }
                    }
                    // Attempt real CE execution from directly in front of mob's current position!
                    double rad = Math.toRadians(mob.yBodyRot);
                    double fx = -Math.sin(rad);
                    double fz = Math.cos(rad);
                    player.teleportTo(mob.getX() + fx * 3.0, mob.getY(), mob.getZ() + fz * 3.0);
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());
                    if (pPatch instanceof yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch spp) {
                        spp.toEpicFightMode(true);
                    }
                    Entity lookedAt = ExecutionHandler.getEntityLookedAt(player, 4.0);
                    boolean isGb = false;
                    String animName = "null";
                    if (patch != null && patch.getAnimator().getPlayerFor(null) != null) {
                        var anim = patch.getAnimator().getPlayerFor(null).getRealAnimation();
                        animName = anim == null ? "null" : String.valueOf(anim.registryName());
                        isGb = ExecutionHandler.isTargetGuardBreak(anim, patch);
                    }
                    boolean inRange = ExecutionHandler.targetIsInRange(player, mob, 0.0, 4.0, 180.0);
                    boolean supported = pPatch != null && patch != null && ExecutionHandler.isTargetSupported(pPatch, patch);
                    boolean canExec = pPatch != null && patch != null && ExecutionHandler.canExecute(player, pPatch, mob, patch);
                    boolean playerReady = pPatch != null && (pPatch.getEntityState().canUseSkill() || pPatch.getEntityState().canBasicAttack());
                    var execType = (pPatch != null && patch != null) ? ExecutionHandler.getExecutionType(pPatch, patch) : null;
                    var rawOffset = execType == null ? null : execType.offset();
                    var adjOffset = rawOffset == null ? null : ExecutionRange.executionOffset(mob, rawOffset);
                    boolean diagPlacement = execType != null && ExecutionRange.usesDiagnosticMultipartPlacement(player, mob, execType);
                    var rawTransform = execType == null ? null : ExecutionHandler.calculateExecutionPosition(level, player, mob, rawOffset);
                    var adjTransform = execType == null ? null : ExecutionHandler.calculateExecutionPosition(level, player, mob, adjOffset);
                    boolean adjAllowed = adjTransform != null && ExecutionRange.executionDestinationAllowed(player, adjTransform.position());
                    note("EXEC_PRECOND lookedAt=" + (lookedAt == null ? "null" : lookedAt.getClass().getSimpleName() + "#" + lookedAt.getId())
                            + " anim=" + animName + " isTargetGB=" + isGb + " inRange=" + inRange
                            + " playerReady=" + playerReady + " supported=" + supported + " canExec=" + canExec
                            + " diagPlacement=" + diagPlacement + " rawOffset=" + rawOffset + " adjOffset=" + adjOffset
                            + " rawTransform=" + (rawTransform != null) + " adjTransform=" + (adjTransform != null)
                            + " adjAllowed=" + adjAllowed + " bbWidth=" + round(mob.getBbWidth()));
                    Map<String, Object> precond = new LinkedHashMap<>();
                    precond.put("lookedAt", lookedAt == null ? "null" : lookedAt.getClass().getSimpleName());
                    precond.put("anim", animName);
                    precond.put("isTargetGuardBreak", isGb);
                    precond.put("inRange", inRange);
                    precond.put("playerReady", playerReady);
                    precond.put("supported", supported);
                    precond.put("canExec", canExec);
                    precond.put("diagPlacement", diagPlacement);
                    precond.put("rawTransformNonNull", rawTransform != null);
                    precond.put("adjTransformNonNull", adjTransform != null);
                    precond.put("adjDestinationAllowed", adjAllowed);
                    precond.put("bbWidth", round(mob.getBbWidth()));
                    REPORT.put("execPrecond", precond);
                    boolean started = ExecutionHandler.tryExecute(player);
                    s.execStarted = started;
                    REPORT.put("execTargetSupported", supported);
                    REPORT.put("canExecute", canExec);
                    REPORT.put("tryExecuteStarted", started);
                    note("EXECUTION attempt (EF mode + diag placement): supported=" + supported + " canExecute=" + canExec + " started=" + started);
                    serverPhase = started ? "WAIT_EXEC_END" : "DEATH_CLEANUP";
                    s.phaseTicks = 0;
                }
            }
            case "WAIT_EXEC_END" -> {
                s.execWaitTicks++;
                boolean executing = ExecutionHandler.isExecutingTarget(mob, mob);
                boolean prot = ExecutionVictimProtection.active(mob);
                if (prot) s.execProtSeen = true;
                if (s.phaseTicks == 30) {
                    samplePose("EXECUTION_30", "SERVER", mob, patch);
                    pendingClientCheckLabel = "EXECUTION_30";
                    requestClientCheck = true;
                    note("EXECUTION mid-check tick=30 executing=" + executing + " prot=" + prot);
                    if (executing && prot && !s.midExecKilled) {
                        s.midExecKilled = true;
                        mob.kill();
                        REPORT.put("midExecKilled", true);
                        note("MID_EXEC_DEATH triggered during active execution (executing=true prot=true)");
                        serverPhase = "POST_DEATH";
                        s.phaseTicks = 0;
                        return;
                    }
                }
                if ((!executing && !prot && s.phaseTicks > 20) || s.execWaitTicks > 360) {
                    REPORT.put("execProtSeen", s.execProtSeen);
                    REPORT.put("execEndedCleanly", !executing && !prot);
                    REPORT.put("execDurationTicks", s.execWaitTicks);
                    note("EXECUTION end tick=" + s.execWaitTicks + " executing=" + executing + " prot=" + prot);
                    serverPhase = "DEATH_CLEANUP";
                    s.phaseTicks = 0;
                }
            }
            case "DEATH_CLEANUP" -> {
                if (s.phaseTicks == 5) {
                    mob.kill();
                    note("DEATH triggered on monstrosity");
                    serverPhase = "POST_DEATH";
                    s.phaseTicks = 0;
                }
            }
            case "POST_DEATH" -> {
                if (s.phaseTicks >= 20) {
                    boolean protAfter = ExecutionVictimProtection.active(mob);
                    var psAfter = PostureManager.syncState(mob, false);
                    REPORT.put("serverProtAfterDeath", protAfter);
                    REPORT.put("serverPostureAfterDeath", psAfter == null ? "null" : String.valueOf(psAfter.current()));
                    note("POST_DEATH prot=" + protAfter + " posture=" + (psAfter == null ? "null" : psAfter.current()));
                    serverDone = true;
                    return;
                }
            }
        }
    }
}
