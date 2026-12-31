package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.EpicFightPostureIntegration;
import dev.nire9734.epicfightposture.network.BridgeNetwork;
import dev.nire9734.epicfightposture.network.HumanoidDiscoveryRequestPacket;
import dev.nire9734.epicfightposture.sync.ForgePostureCoverage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PermissionsChangedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import yesman.epicfight.gameasset.Armatures;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Dedicated-server handshake for trusted OP renderer-discovery reports. */
@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HumanoidDiscoveryServer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int REQUIRED_PERMISSION_LEVEL = 2;
    private static final RendererDiscoverySessions SESSIONS = new RendererDiscoverySessions();
    private static final RendererDiscoveryUpload.Assembler<ResourceLocation> UPLOADS =
            new RendererDiscoveryUpload.Assembler<>();

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER
                || !(event.getEntity() instanceof ServerPlayer player)
                || !player.hasPermissions(REQUIRED_PERMISSION_LEVEL)) {
            return;
        }
        requestScan(player);
    }

    /**
     * OP is often granted after the first join. Request the renderer scan on
     * permission elevation so the operator need not reconnect.
     */
    @SubscribeEvent
    public static void onPermissionsChanged(PermissionsChangedEvent event) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER
                || event.isCanceled()
                || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // M-26: immediately revoke pending nonce/uploads when OP permission is lost.
        if (event.getOldLevel() >= REQUIRED_PERMISSION_LEVEL
                && event.getNewLevel() < REQUIRED_PERMISSION_LEVEL) {
            SESSIONS.clear(player.getUUID());
            UPLOADS.clear(player.getUUID());
            LOGGER.info("EFPI cancelled pending renderer discovery session for demoted operator {}",
                    player.getGameProfile().getName());
            return;
        }
        if (event.getOldLevel() >= REQUIRED_PERMISSION_LEVEL
                || event.getNewLevel() < REQUIRED_PERMISSION_LEVEL) {
            return;
        }
        requestScan(player);
    }

    @SubscribeEvent
    public static synchronized void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SESSIONS.clear(player.getUUID());
            UPLOADS.clear(player.getUUID());
        }
    }

    /** A client reload is only a request: authentication and the nonce stay server-owned. */
    public static synchronized void requestReloadScan(ServerPlayer player) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || player == null
                || !player.hasPermissions(REQUIRED_PERMISSION_LEVEL) || player.getServer() == null) {
            return;
        }
        UUID nonce = SESSIONS.issueAfterReload(player.getUUID(), player.getServer().getTickCount());
        if (nonce != null) sendRequest(player, nonce);
    }

    private static synchronized void requestScan(ServerPlayer player) {
        sendRequest(player, SESSIONS.issue(player.getUUID()));
    }

    private static void sendRequest(ServerPlayer player, UUID nonce) {
        LOGGER.info("EFPI requested a renderer discovery report from operator {}", player.getGameProfile().getName());
        BridgeNetwork.sendPlayer(player, new HumanoidDiscoveryRequestPacket(nonce));
    }

    /** Buffers one chunk; the report is processed once every chunk for the nonce has arrived. */
    public static synchronized void handleUpload(
            ServerPlayer sender,
            UUID nonce,
            String environmentFingerprint,
            RendererDiscoveryUpload.Chunk<ResourceLocation> chunk) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER
                || sender == null
                || !sender.hasPermissions(REQUIRED_PERMISSION_LEVEL)) {
            return;
        }

        // Only a nonce this server issued may buffer data.
        if (!SESSIONS.isPending(sender.getUUID(), nonce)) {
            LOGGER.warn("EFPI ignored an unexpected or expired renderer discovery reply from {}",
                    sender.getGameProfile().getName());
            return;
        }
        RendererDiscoveryUpload.Result<ResourceLocation> upload = UPLOADS.accept(
                sender.getUUID(), nonce, environmentFingerprint, chunk.index(), chunk.count(),
                chunk.inspected(), chunk.vanillaHumanoid(), chunk.extendedHumanoid(), chunk.vanillaSpider(),
                chunk.formatVersion(), chunk.skeletons());
        if (upload.status() == RendererDiscoveryUpload.Status.INCOMPLETE) {
            return;
        }
        SESSIONS.consume(sender.getUUID(), nonce);
        if (upload.status() == RendererDiscoveryUpload.Status.REJECTED) {
            LOGGER.warn("EFPI rejected renderer discovery reply from {}: {}",
                    sender.getGameProfile().getName(), upload.rejection());
            sender.sendSystemMessage(OperatorNoticeText.failure());
            return;
        }
        RendererDiscoveryUpload.Report<ResourceLocation> report = upload.report();
        processReport(sender, report.fingerprint(), report.inspected(), report.vanillaHumanoid(),
                report.extendedHumanoid(), report.vanillaSpider(), report.skeletons());
    }

    private static void processReport(
            ServerPlayer sender,
            String environmentFingerprint,
            Set<ResourceLocation> inspected,
            Set<ResourceLocation> vanillaHumanoid,
            Set<ResourceLocation> extendedHumanoid,
            Set<ResourceLocation> vanillaSpider,
            Map<ResourceLocation, HumanoidJointPositions> skeletons) {

        RendererDiscoveryStore.ActiveTargets previous = RendererDiscoveryStore.pendingTargets();
        RendererDiscoveryReportProcessor.Outcome outcome = RendererDiscoveryReportProcessor.process(
                sender.getUUID(), environmentFingerprint, inspected,
                vanillaHumanoid, extendedHumanoid, vanillaSpider,
                skeletons,
                id -> {
                    EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
                    if (type == null) return null;
                    var dims = type.getDimensions();
                    return new float[]{dims.width, dims.height};
                },
                (id, pos) -> {
                    var built = SyncedArmatureValidator.buildAndValidate(id, pos, Armatures.BIPED.get());
                    if (!built.valid()) {
                        LOGGER.warn("EFPI rejected synced armature build for {}: {}", id, built.error());
                    }
                    return built.valid();
                },
                VanillaHumanoidCompat::hasPendingArmatureUpdate,
                id -> {
                    EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
                    return type != null && type != EntityType.PLAYER;
                },
                (id, kind) -> VanillaHumanoidCompat.registerTrustedDedicatedTarget(sender.getServer(), id, kind),
                affected -> ForgeExistingPatchRefresh.refresh(sender.getServer(), affected));
        RendererDiscoveryShared.ValidationError error = outcome.validationError();
        if (error != RendererDiscoveryShared.ValidationError.NONE) {
            LOGGER.warn("EFPI rejected renderer discovery reply from {}: {}",
                    sender.getGameProfile().getName(), error);
            sender.sendSystemMessage(OperatorNoticeText.failure());
            return;
        }

        if (!outcome.accepted()) {
            LOGGER.warn("EFPI ignored renderer discovery report from {} because the cache is full",
                    sender.getGameProfile().getName());
            sender.sendSystemMessage(OperatorNoticeText.failure());
            return;
        }
        // C-07 / C-10: report updates or conflicts that withdraw an EntityType from
        // pendingTargets must also clear stale client Posture HUDs immediately.
        Set<ResourceLocation> withdrawnOnUpdate = withdrawnAll(previous, RendererDiscoveryStore.pendingTargets());
        if (!withdrawnOnUpdate.isEmpty()) {
            dev.nire9734.epicfightposture.sync.PostureSyncEvents.removeWithdrawnTypes(
                    sender.getServer(), withdrawnOnUpdate);
        }
        LOGGER.info("{}", outcome.acceptanceSummary(sender.getGameProfile().getName()));
        ForgePostureCoverage.replaceTrustedRendererScan(
                RendererDiscoveryReportProcessor.diagnosticSnapshot(inspected));
        RendererDiscoveryRuntime.LiveRefresh refresh = outcome.refresh();
        if (refresh.failed() > 0) {
            LOGGER.warn("EFPI could not refresh {} existing mobs after discovery from {}",
                    refresh.failed(), sender.getGameProfile().getName());
        }
        RendererDiscoveryShared.OperatorNotice notice = outcome.operatorNotice();
        if (notice != null) {
            sender.sendSystemMessage(OperatorNoticeText.of(notice));
        }
    }

    // Same loader monitor as acceptReport; no old nonce can pass authentication
    // between durable removal and cancellation.
    private static synchronized RendererDiscoveryReportProcessor.Revoked revokeReport(
            String key, net.minecraft.server.MinecraftServer server) {
        RendererDiscoveryStore.ActiveTargets previous = RendererDiscoveryStore.pendingTargets();
        Set<ResourceLocation> previousExtended = previous.extendedHumanoid();
        var result = RendererDiscoveryReportProcessor.revoke(key, SESSIONS, UPLOADS,
                (id, kind) -> VanillaHumanoidCompat.registerTrustedDedicatedTarget(server, id, kind),
                affected -> ForgeExistingPatchRefresh.refresh(server, affected));
        if (result.status() == RendererDiscoveryStore.Revocation.REMOVED) {
            RendererDiscoveryStore.ActiveTargets current = RendererDiscoveryStore.pendingTargets();
            VanillaHumanoidCompat.reconcileWithdrawnArmatures(
                    server, previousExtended, current.extendedHumanoid());
            // C-07: clear client Posture HUDs only for EntityTypes that lost final
            // approval (partial revocation where another OP still approves is untouched).
            Set<ResourceLocation> withdrawn = withdrawnAll(previous, current);
            if (!withdrawn.isEmpty()) {
                dev.nire9734.epicfightposture.sync.PostureSyncEvents.removeWithdrawnTypes(server, withdrawn);
            }
        }
        return result;
    }

    private static Set<ResourceLocation> withdrawnAll(
            RendererDiscoveryStore.ActiveTargets previous,
            RendererDiscoveryStore.ActiveTargets current) {
        Set<ResourceLocation> prevAll = new java.util.HashSet<>();
        prevAll.addAll(previous.vanillaHumanoid());
        prevAll.addAll(previous.extendedHumanoid());
        prevAll.addAll(previous.vanillaSpider());
        Set<ResourceLocation> currAll = new java.util.HashSet<>();
        currAll.addAll(current.vanillaHumanoid());
        currAll.addAll(current.extendedHumanoid());
        currAll.addAll(current.vanillaSpider());
        return dev.nire9734.epicfightposture.PostureSyncTracker.withdrawnTargets(prevAll, currAll);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER) return;
        event.getDispatcher().register(Commands.literal("efpi_reports")
                .requires(source -> source.hasPermission(4))
                .then(Commands.literal("list").executes(context -> {
                    var keys = RendererDiscoveryStore.reportKeys().stream().sorted().toList();
                    context.getSource().sendSuccess(() -> Component.literal("EFPI stored reports: " + keys.size()), false);
                    for (String key : keys)
                        context.getSource().sendSuccess(() -> Component.literal(key), false);
                    return keys.size();
                }))
                .then(Commands.literal("revoke")
                        .then(Commands.argument("report_key", StringArgumentType.greedyString())
                                .executes(context -> {
                                    String key = StringArgumentType.getString(context, "report_key");
                                    var result = revokeReport(key, context.getSource().getServer());
                                    if (result.status() != RendererDiscoveryStore.Revocation.REMOVED) {
                                        context.getSource().sendFailure(Component.literal("EFPI report revocation: " + result.status()));
                                        return 0;
                                    }
                                    ForgePostureCoverage.replaceTrustedRendererScan(
                                            RendererDiscoveryReportProcessor.diagnosticSnapshot(RendererDiscoveryStore.inspectedTargets()));
                                    context.getSource().sendSuccess(() -> Component.literal(
                                            "EFPI revoked " + key + "; ready=" + result.activation().ready()
                                            + ", skipped=" + result.activation().skipped()
                                            + ", updated=" + result.refresh().updated()
                                            + ", failed=" + result.refresh().failed()), true);
                                    return 1;
                                }))));
    }

    private HumanoidDiscoveryServer() {
    }
}
