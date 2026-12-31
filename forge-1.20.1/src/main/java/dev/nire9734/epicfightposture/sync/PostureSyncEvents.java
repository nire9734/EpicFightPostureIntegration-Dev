package dev.nire9734.epicfightposture.sync;

import dev.nire9734.epicfightposture.EpicFightPostureIntegration;
import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.network.ExecutionProtectionPacket;
import dev.nire9734.epicfightposture.PostureEngine;
import dev.nire9734.epicfightposture.PostureManager;
import dev.nire9734.epicfightposture.PostureSyncTracker;
import dev.nire9734.epicfightposture.PostureTuning;
import dev.nire9734.epicfightposture.network.BridgeNetwork;
import dev.nire9734.epicfightposture.network.PostureSyncPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.Set;

/** Synchronizes server posture state to tracking clients via shared {@link PostureSyncTracker}. */
@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PostureSyncEvents {
    private static final int SYNC_INTERVAL_TICKS = PostureTuning.SYNC_INTERVAL_TICKS;
    private static final PostureSyncTracker<LivingEntity, ServerPlayer> TRACKER = new PostureSyncTracker<>();

    /** Called from the single living-tick handler; does nothing for entities without posture state. */
    public static void syncPeriodic(LivingEntity entity) {
        if (!RuntimeAccess.isServerEntity(entity)) {
            return;
        }
        if (Math.floorMod(entity.tickCount + entity.getId(), SYNC_INTERVAL_TICKS) != 0) {
            return;
        }
        TRACKER.syncPeriodic(entity, snapshot(entity, false),
                () -> PostureManager.canKeepPristineHud(entity),
                PostureSyncEvents::sendTracking);
    }

    /**
     * C-11: Periodic eligibility check when {@code PostureManager.tick()} returned
     * {@code false}. Returns immediately on an O(1) map lookup for untracked mobs
     * and preserves full bars on eligible pristine / fully-regenerated mobs.
     */
    public static void checkTrackedEligibility(LivingEntity entity) {
        if (!RuntimeAccess.isServerEntity(entity)) {
            return;
        }
        if (Math.floorMod(entity.tickCount + entity.getId(), SYNC_INTERVAL_TICKS) != 0) {
            return;
        }
        TRACKER.checkTrackedEligibility(entity,
                () -> PostureManager.canKeepPristineHud(entity),
                PostureSyncEvents::sendTracking);
    }

    /** Sends an immediate state change caused by damage, parry, break, or execution transitions. */
    public static void syncNow(LivingEntity entity) {
        if (!RuntimeAccess.isServerEntity(entity)) {
            return;
        }
        TRACKER.syncIfChanged(entity, snapshot(entity, false),
                PostureSyncTracker.BroadcastKind.ACTIVE, PostureSyncEvents::sendTracking);
    }

    /**
     * Pushes a pristine HUD snapshot after dynamic late patch attachment (when
     * {@code PlayerEvent.StartTracking} already fired before the patch existed).
     */
    public static void syncInitialNow(LivingEntity entity) {
        if (!RuntimeAccess.isServerEntity(entity)) {
            return;
        }
        PostureSyncTracker.Snapshot active = snapshot(entity, false);
        if (active != null) {
            TRACKER.syncIfChanged(entity, active,
                    PostureSyncTracker.BroadcastKind.ACTIVE, PostureSyncEvents::sendTracking);
            return;
        }
        TRACKER.syncIfChanged(entity, snapshot(entity, true),
                PostureSyncTracker.BroadcastKind.PRISTINE, PostureSyncEvents::sendTracking);
    }

    /**
     * Forces an initial Posture HUD resync after approval/re-approval or deferred
     * combat resolution (C-08), even when snapshot values match previous broadcasts.
     * Distinguishes ACTIVE vs PRISTINE explicitly so periodic ticks never erase
     * an undamaged eligible mob's HUD (C-09).
     */
    public static void resyncAfterApproval(LivingEntity entity) {
        if (!RuntimeAccess.isServerEntity(entity)) {
            return;
        }
        PostureSyncTracker.Snapshot active = snapshot(entity, false);
        if (active != null) {
            TRACKER.forceResyncTracking(entity, active,
                    PostureSyncTracker.BroadcastKind.ACTIVE, PostureSyncEvents::sendTracking);
            return;
        }
        TRACKER.forceResyncTracking(entity, snapshot(entity, true),
                PostureSyncTracker.BroadcastKind.PRISTINE, PostureSyncEvents::sendTracking);
    }

    /** Removes a stale client HUD entry when a server-side state becomes ineligible or quarantined. */
    public static void removeNow(LivingEntity entity) {
        if (!RuntimeAccess.isServerEntity(entity)) {
            return;
        }
        TRACKER.removeIfTracked(entity, PostureSyncEvents::sendTracking);
    }

    /**
     * Unconditionally clears client Posture HUDs for loaded mobs whose EntityType
     * lost final approval (C-07). Preserves mid-execution victims covered by
     * {@code keepExcludedExecution}.
     */
    public static void removeWithdrawnTypes(MinecraftServer server, Set<ResourceLocation> withdrawnTypes) {
        if (server == null || withdrawnTypes == null || withdrawnTypes.isEmpty()) {
            return;
        }
        Set<EntityType<?>> types = new HashSet<>();
        for (ResourceLocation id : withdrawnTypes) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type != null) {
                types.add(type);
            }
        }
        if (types.isEmpty()) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof LivingEntity living) || living.isRemoved() || !types.contains(living.getType())) {
                    continue;
                }
                if (snapshot(living, false) != null) {
                    continue;
                }
                TRACKER.forceRemoveTracking(living, PostureSyncEvents::sendTracking);
            }
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        Entity target = event.getTarget();
        if (!(target instanceof LivingEntity livingEntity) || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // Initialize the client's HUD even before the first attack. The
        // pristine snapshot does not create a ticking server combat state and
        // does not overwrite entity-wide broadcast deduplication.
        HookGuard.run("start tracking", () -> {
            if (ExecutionVictimProtection.active(livingEntity))
                BridgeNetwork.sendPlayer(player, new ExecutionProtectionPacket(livingEntity.getId(), livingEntity.getUUID(), true));
            dev.nire9734.epicfightposture.compat.humanoid.ForgeMultipartParentBridge.onStartTracking(player, livingEntity);
            TRACKER.onStartTracking(livingEntity, player, snapshot(livingEntity, true), PostureSyncEvents::sendPlayer);
        });
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity livingEntity)) {
            return;
        }
        TRACKER.forget(livingEntity);
        PostureManager.forgetState(livingEntity, false);
    }

    private static void sendTracking(LivingEntity entity, PostureSyncTracker.Snapshot snapshot, boolean present) {
        BridgeNetwork.sendTracking(entity, packet(entity, snapshot, present));
    }

    private static void sendPlayer(LivingEntity entity, ServerPlayer player,
                                   PostureSyncTracker.Snapshot snapshot, boolean present) {
        BridgeNetwork.sendPlayer(player, packet(entity, snapshot, present));
    }

    private static PostureSyncPacket packet(Entity entity, PostureSyncTracker.Snapshot snapshot, boolean present) {
        return new PostureSyncPacket(
                RuntimeAccess.entityId(entity),
                RuntimeAccess.entityUuid(entity),
                snapshot.current(),
                snapshot.max(),
                snapshot.broken(),
                present
        );
    }

    private static PostureSyncTracker.Snapshot snapshot(LivingEntity entity, boolean includePristine) {
        PostureEngine.SyncState state = PostureManager.syncState(entity, includePristine);
        return state == null ? null : new PostureSyncTracker.Snapshot(state.current(), state.max(), state.broken());
    }

    private PostureSyncEvents() {
    }
}
