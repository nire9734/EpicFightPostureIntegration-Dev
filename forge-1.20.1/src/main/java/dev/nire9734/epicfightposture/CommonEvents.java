package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.sync.PostureSyncEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = EpicFightPostureIntegration.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CommonEvents {
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onExecutionDamageIncoming(LivingAttackEvent event) {
        ExecutionDamageTracker.incoming(event.getEntity(), event.getSource());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onExecutionDamageIncomingEnd(LivingAttackEvent event) {
        ExecutionDamageTracker.incomingEnd(event.getEntity(), event.getSource(), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onExecutionDamageAmount(LivingDamageEvent event) {
        ExecutionDamageTracker.damageEvent(event.getEntity(), event.getSource(), event.getAmount(), event.isCanceled());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVictimAttack(LivingAttackEvent event) {
        HookGuard.run("execution victim damage gate", () -> {
            if (ExecutionVictimProtection.suppressDamage(event.getEntity(), event.getSource()))
                event.setCanceled(true);
        });
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVictimProjectile(EntityJoinLevelEvent event) {
        HookGuard.run("execution victim projectile gate", () -> {
            if (ExecutionVictimProtection.suppressNewProjectile(event.getEntity(), event.loadedFromDisk()))
                event.setCanceled(true);
        });
    }

    @SubscribeEvent
    public static void onExecutionVictimLeave(EntityLeaveLevelEvent event) {
        HookGuard.run("execution victim leave", () -> {
            ExecutionVictimProtection.onLeave(event.getEntity());
            dev.nire9734.epicfightposture.compat.humanoid.ForgeMultipartParentBridge.onEntityLeave(event.getEntity());
        });
    }

    // Only flush already completed hits here. The current event's amount
    // and cancellation are not the HP application boundary.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        HookGuard.run("previous damage", () -> PostureManager.flushPreviousDamage(event.getEntity()));
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        HookGuard.run("tick", () -> {
            LivingEntity entity = event.getEntity();
            dev.nire9734.epicfightposture.compat.humanoid.ForgeMultipartParentBridge.tickDiagnostic(entity);
            ExecutionVictimProtection.tick(entity);
            if (PostureManager.tick(entity)) {
                PostureSyncEvents.syncPeriodic(entity);
            } else {
                // C-11: ensure tracked pristine / regenerated mobs still clear HUD if
                // eligibility is lost via config blacklist, patch loss, or quarantine.
                // Untracked mobs return immediately on a single map lookup.
                PostureSyncEvents.checkTrackedEligibility(entity);
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGuardBreakSoundTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat.setLocalServerRunning(true);
            HookGuard.run("guard break sound flush", () -> GuardBreakSounds.flush(
                    event.getServer()));
            HookGuard.run("deferred synced armature retry", () ->
                    dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat
                            .tickPendingArmatureUpdates(event.getServer()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLevelTickEnd(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            HookGuard.run("multipart diagnostic post-tick follow", () ->
                    dev.nire9734.epicfightposture.compat.humanoid.ForgeMultipartParentBridge.tickPostEntityFollow(event.level));
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof net.minecraft.world.level.Level level) {
            dev.nire9734.epicfightposture.compat.humanoid.ForgeMultipartParentBridge.onLevelUnload(level);
        }
    }

    @SubscribeEvent
    public static void onGuardBreakSoundStop(ServerStoppedEvent event) {
        dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat.setLocalServerRunning(false);
        dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureStatus.CLIENT.clear();
        dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT.clear();
        GuardBreakSounds.clear(event.getServer());
        dev.nire9734.epicfightposture.compat.humanoid.ForgeMultipartParentBridge.clearAll();
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        PostureDebugCommands.register(event.getDispatcher(), PostureManager::debugBreak);
    }

    private CommonEvents() {
    }
}
