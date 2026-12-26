package dev.nire9734.epicfightposture;

import yesman.epicfight.api.animation.property.AnimationProperty.ActionAnimationProperty;
import yesman.epicfight.api.animation.property.MoveCoordFunctions;
import org.slf4j.LoggerFactory;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/**
 * Preserve CE's already-installed model heading when EF's ordinary PlayerPatch
 * tick would release it merely because the current state allows turning.
 * Also preserve CE's startup model heading across EF's ordinary tick fallback
 * and stale client model-yaw packets. Explicit custom yaw providers, camera sync,
 * and all non-startup packet traffic stay native.
 */
public final class ExecutionPlayerHeading {
    private static final Map<LivingEntity, Long> LAST_TRACE = new WeakHashMap<>();
    private ExecutionPlayerHeading() {}

    public static boolean retainOnNativeRelease(PlayerPatch<?> patch, boolean synchronize) {
        if (synchronize || patch == null) return false;
        try {
            var actor = patch.getOriginal();
            if (actor == null || !actor.isAlive() || actor.isRemoved() || actor.isPassenger()
                    || !Float.isFinite(patch.getYRot())) return false;
            var player = patch.getAnimator().getPlayerFor(null);
            if (player == null || player.isEnd()) return false;
            var clip = player.getRealAnimation();
            if (clip == null || clip.isEmpty() || clip.registryName() == null) return false;
            var animation = clip.get();
            // The exact CE executor class is the semantic contract, not its
            // registry namespace. MEA and other providers can instantiate it.
            // Never assume subclass semantics; respect explicit camera sync.
            if (!ExecutionInputAuthority.isNativeExecutorAnimation(animation)
                    || animation.getProperty(ActionAnimationProperty.SYNC_CAMERA).orElse(false)) return false;
            // Server validates the actual adopted task. Client has only EF's
            // synchronized animation and model yaw; never invents a new angle.
            boolean client = actor.level().isClientSide();
            return retain(client, true, !client && ExecutionTaskState.confirmedExecutorClip(actor, clip.registryName().toString()),
                    patch.getEntityState().inaction());
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE player model heading", failure);
            return false;
        }
    }

    // Only the default EF mob-look provider (which returns the existing patch
    // yaw for players) is eligible. An authored custom provider owns its yaw.
    private static boolean startupDefaultHeading(PlayerPatch<?> patch) {
        if (patch == null) return false;
        var actor = patch.getOriginal();
        if (actor == null || !actor.isAlive() || actor.isRemoved() || actor.isPassenger()
                || !Float.isFinite(patch.getYRot())) return false;
        var player = patch.getAnimator().getPlayerFor(null);
        if (player == null || player.isEnd()) return false;
        var clip = player.getRealAnimation();
        if (clip == null || clip.isEmpty() || clip.registryName() == null) return false;
        var animation = clip.get();
        boolean defaultProvider = animation.getProperty(ActionAnimationProperty.ENTITY_YROT_PROVIDER)
                .orElse(null) == MoveCoordFunctions.MOB_ATTACK_TARGET_LOOK;
        boolean client = actor.level().isClientSide();
        return startupEligible(ExecutionInputAuthority.isNativeExecutorAnimation(animation),
                animation.getProperty(ActionAnimationProperty.SYNC_CAMERA).orElse(false),
                defaultProvider, patch.getEntityState().turningLocked(),
                client ? Float.isFinite(player.getElapsedTime()) && player.getElapsedTime() >= 0
                        && player.getElapsedTime() <= 0.15F
                        : ExecutionTaskState.confirmedExecutorStartup(actor, clip.registryName().toString()));
    }

    static boolean startupEligible(boolean exact, boolean syncCamera, boolean defaultProvider,
                                   boolean turningLocked, boolean startup) {
        return exact && !syncCamera && defaultProvider && turningLocked && startup;
    }

    public static float nativeFallbackYaw(PlayerPatch<?> patch, float requested, boolean synchronize) {
        if (synchronize) return requested;
        try {
            if (startupDefaultHeading(patch)) {
                trace("NATIVE_FALLBACK", patch, requested);
                return patch.getYRot();
            }
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE startup model yaw fallback", failure);
        }
        return requested;
    }

    /** Called before EF mutates the server patch OR rebroadcasts the client value.
     * A correction uses the existing EF synchronization path including the owner. */
    public static boolean rejectStartupPacket(PlayerPatch<?> patch, float requested, boolean disable) {
        try {
            if (patch == null || patch.getOriginal().level().isClientSide() || !startupDefaultHeading(patch)
                    || !packetWouldChange(patch.getYRot(), requested, disable)) return false;
            trace(disable ? "PACKET_DISABLE" : "PACKET_YAW", patch, requested);
            patch.setModelYRot(patch.getYRot(), true);
            return true;
        } catch (RuntimeException | LinkageError failure) {
            HookGuard.report("CE startup model yaw packet", failure);
            return false;
        }
    }

    static boolean packetWouldChange(float current, float requested, boolean disable) {
        if (!Float.isFinite(current)) return false;
        return disable || !Float.isFinite(requested)
                || Math.abs(Math.IEEEremainder((double) requested - current, 360.0)) > 0.01;
    }

    private static void trace(String source, PlayerPatch<?> patch, float requested) {
        if (ExecutionDiagnostics.enabled() || Boolean.getBoolean("efpi.executionMotionDiagnostics")) {
            var actor = patch.getOriginal();
            synchronized (LAST_TRACE) {
                long tick = actor.level().getGameTime();
                if (Long.valueOf(tick).equals(LAST_TRACE.put(actor, tick))) return;
            }
            LoggerFactory.getLogger("EFPI Execution Motion").info(
                    "EFPI HEADING source={} side={} id={} tick={} retained={} requested={}",
                    source, actor.level().isClientSide() ? "client" : "server", actor.getId(),
                    actor.level().getGameTime(), patch.getYRot(), requested);
        }
    }

    static boolean retain(boolean client, boolean exactExecutorClass, boolean confirmed, boolean inaction) {
        return exactExecutorClass && inaction && (client || confirmed);
    }
}
