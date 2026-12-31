package dev.nire9734.epicfightposture.neoforge.network;

import java.util.HashSet;
import java.util.Set;
import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import dev.nire9734.epicfightposture.PostureEngine;
import dev.nire9734.epicfightposture.PostureSyncTracker;
import dev.nire9734.epicfightposture.PostureTuning;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Sync only when posture actually changes, via shared {@link PostureSyncTracker}. */
public final class NeoForgePostureSync {
    private static final PostureSyncTracker<LivingEntity, ServerPlayer> TRACKER = new PostureSyncTracker<>();
    private static boolean registered;

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ExecutionVictimProtection.installSync((victim, active) -> PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                victim, new ExecutionProtectionPayload(victim.getId(), victim.getUUID(), active)));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.StartTracking.class,
                event -> HookGuard.run("start tracking", () -> onStartTracking(event)));
        NeoForge.EVENT_BUS.addListener(NeoForgePostureSync::onLeave);
    }

    public static void syncPeriodic(LivingEntity mob, PostureEngine.SyncState state) {
        if (Math.floorMod(mob.tickCount + mob.getId(), PostureTuning.SYNC_INTERVAL_TICKS) != 0) return;
        TRACKER.syncPeriodic(mob, toSnapshot(state),
                () -> NeoForgePostureServerEvents.canKeepPristineHud(mob),
                NeoForgePostureSync::sendTracking);
    }

    /**
     * C-11: Periodic eligibility check when {@code ENGINE.tick()} returned {@code false}.
     * Returns immediately on an O(1) map lookup for untracked mobs and preserves
     * full bars on eligible pristine / fully-regenerated mobs.
     */
    public static void checkTrackedEligibility(LivingEntity mob) {
        if (mob == null || mob.level().isClientSide()) return;
        if (Math.floorMod(mob.tickCount + mob.getId(), PostureTuning.SYNC_INTERVAL_TICKS) != 0) return;
        TRACKER.checkTrackedEligibility(mob,
                () -> NeoForgePostureServerEvents.canKeepPristineHud(mob),
                NeoForgePostureSync::sendTracking);
    }

    /** A null state (blacklisted or untracked mob) has nothing to send. */
    public static void syncNow(LivingEntity mob, PostureEngine.SyncState state) {
        if (state == null || mob.level().isClientSide()) return;
        TRACKER.syncIfChanged(mob, toSnapshot(state),
                PostureSyncTracker.BroadcastKind.ACTIVE, NeoForgePostureSync::sendTracking);
    }

    /** Pushes an initial pristine snapshot immediately after dynamic Server patch attach (M-08). */
    public static void syncInitialNow(LivingEntity mob) {
        if (mob == null || mob.level().isClientSide()) return;
        PostureSyncTracker.Snapshot active = toSnapshot(NeoForgePostureServerEvents.stateForSync(mob));
        if (active != null) {
            TRACKER.syncIfChanged(mob, active,
                    PostureSyncTracker.BroadcastKind.ACTIVE, NeoForgePostureSync::sendTracking);
            return;
        }
        TRACKER.syncIfChanged(mob, toSnapshot(NeoForgePostureServerEvents.stateForTracking(mob)),
                PostureSyncTracker.BroadcastKind.PRISTINE, NeoForgePostureSync::sendTracking);
    }

    /**
     * Forces an initial Posture HUD resync after approval/re-approval or deferred
     * combat resolution (C-08), even when snapshot values match previous broadcasts.
     * Distinguishes ACTIVE vs PRISTINE explicitly so periodic ticks never erase
     * an undamaged eligible mob's HUD (C-09).
     */
    public static void resyncAfterApproval(LivingEntity mob) {
        if (mob == null || mob.level().isClientSide()) return;
        PostureSyncTracker.Snapshot active = toSnapshot(NeoForgePostureServerEvents.stateForSync(mob));
        if (active != null) {
            TRACKER.forceResyncTracking(mob, active,
                    PostureSyncTracker.BroadcastKind.ACTIVE, NeoForgePostureSync::sendTracking);
            return;
        }
        TRACKER.forceResyncTracking(mob, toSnapshot(NeoForgePostureServerEvents.stateForTracking(mob)),
                PostureSyncTracker.BroadcastKind.PRISTINE, NeoForgePostureSync::sendTracking);
    }

    public static void removeNow(LivingEntity mob) {
        if (mob == null || mob.level().isClientSide()) return;
        TRACKER.removeIfTracked(mob, NeoForgePostureSync::sendTracking);
    }

    /**
     * Unconditionally clears client Posture HUDs for loaded mobs whose EntityType
     * lost final approval (C-07). Preserves mid-execution victims covered by
     * {@code keepExcludedExecution}.
     */
    public static void removeWithdrawnTypes(MinecraftServer server, Set<ResourceLocation> withdrawnTypes) {
        if (server == null || withdrawnTypes == null || withdrawnTypes.isEmpty()) return;
        Set<EntityType<?>> types = new HashSet<>();
        for (ResourceLocation id : withdrawnTypes) {
            BuiltInRegistries.ENTITY_TYPE.getOptional(id).ifPresent(types::add);
        }
        if (types.isEmpty()) return;
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (!(entity instanceof LivingEntity living) || living.isRemoved() || !types.contains(living.getType())) {
                    continue;
                }
                if (NeoForgePostureServerEvents.stateForSync(living) != null) {
                    continue;
                }
                TRACKER.forceRemoveTracking(living, NeoForgePostureSync::sendTracking);
            }
        }
    }

    private static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player) ||
                !(event.getTarget() instanceof LivingEntity mob)) return;
        if (ExecutionVictimProtection.active(mob))
            PacketDistributor.sendToPlayer(player, new ExecutionProtectionPayload(mob.getId(), mob.getUUID(), true));
        dev.nire9734.epicfightposture.neoforge.compat.NeoForgeMultipartParentBridge.onStartTracking(player, mob);
        TRACKER.onStartTracking(mob, player, toSnapshot(NeoForgePostureServerEvents.stateForTracking(mob)),
                NeoForgePostureSync::sendPlayer);
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof LivingEntity mob)) return;
        if (event.getLevel().isClientSide()) {
            ClientPostureStore.remove(mob.getId(), mob.getUUID());
            ClientExecutionProtection.remove(mob.getId(), mob.getUUID());
        } else {
            TRACKER.forget(mob);
            NeoForgePostureServerEvents.forget(mob);
        }
        dev.nire9734.epicfightposture.neoforge.compat.NeoForgeMultipartParentBridge.onEntityLeave(mob);
    }

    private static void sendTracking(LivingEntity mob, PostureSyncTracker.Snapshot value, boolean present) {
        if (!mob.level().isClientSide()) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(mob, packet(mob, value, present));
        }
    }

    private static void sendPlayer(LivingEntity mob, ServerPlayer player,
                                   PostureSyncTracker.Snapshot value, boolean present) {
        PacketDistributor.sendToPlayer(player, packet(mob, value, present));
    }

    private static PostureSyncTracker.Snapshot toSnapshot(PostureEngine.SyncState state) {
        return state == null ? null : new PostureSyncTracker.Snapshot(state.current(), state.max(), state.broken());
    }

    private static PostureStatePayload packet(LivingEntity mob, PostureSyncTracker.Snapshot value, boolean present) {
        return new PostureStatePayload(mob.getId(), mob.getUUID(),
                value.current(), value.max(), value.broken(), present);
    }

    private NeoForgePostureSync() {}
}
