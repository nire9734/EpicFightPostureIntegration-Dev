package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.MultipartParentObserver;
import dev.nire9734.epicfightposture.MultipartParentPolicy;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
import org.slf4j.Logger;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forge bridge connecting live multipart parent entities to
 * {@link MultipartParentObserver}.
 *
 * <p>Strictly gated by {@link MultipartParentPolicy#DIAGNOSTIC_ALLOW_PROPERTY}
 * ({@code -Defpi.diagnosticMultipartParent=true}). When disabled (the default),
 * production behavior remains completely unchanged and rejects structural
 * multipart entities conservatively.</p>
 */
public final class ForgeMultipartParentBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_PARTS = 64;
    private static final MultipartParentObserver OBSERVER = new MultipartParentObserver();
    private static final Set<UUID> FAILED_ATTACH = ConcurrentHashMap.newKeySet();

    private ForgeMultipartParentBridge() {}

    /**
     * Evaluates a structural-multipart {@link LivingEntity} parent under
     * {@link MultipartParentPolicy.AdmissionMode#DIAGNOSTIC} only.
     */
    public static boolean evaluateDiagnostic(LivingEntity parent, boolean externallyOwned) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || parent == null) {
            return false;
        }
        var level = parent.level();
        boolean clientSide = level != null && level.isClientSide();
        String levelKey = level == null ? "null" : level.dimension().location().toString();
        long tick = level == null ? 0L : level.getGameTime();
        int generation = level == null ? 0 : System.identityHashCode(level);

        List<MultipartParentPolicy.PartObservation> parts = new ArrayList<>();
        try {
            PartEntity<?>[] rawParts = parent.getParts();
            if (rawParts != null && rawParts.length > 0 && rawParts.length <= MAX_PARTS) {
                for (PartEntity<?> child : rawParts) {
                    if (child == null) {
                        parts.clear();
                        break;
                    }
                    Entity asEntity = child;
                    boolean owned = !(asEntity instanceof LivingEntity)
                            && child.getParent() == parent
                            && child.level() == level
                            && !child.isRemoved()
                            && !child.isMultipartEntity();
                    AABB box = child.getBoundingBox();
                    parts.add(new MultipartParentPolicy.PartObservation(
                            child.getId(),
                            owned ? parent.getId() : -1,
                            owned,
                            box.minX, box.minY, box.minZ,
                            box.maxX, box.maxY, box.maxZ
                    ));
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            parts.clear();
        }

        var snap = new MultipartParentPolicy.GenerationSnapshot(
                tick,
                generation,
                parent.getId(),
                true,
                parent.isAlive(),
                parent.isRemoved(),
                parent.getX(),
                parent.getY(),
                parent.getZ(),
                0,
                parts
        );

        var decision = OBSERVER.observe(
                MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                clientSide,
                levelKey,
                parent.getUUID(),
                snap,
                externallyOwned,
                false, // generalProdApproved is ALWAYS false here
                true
        );

        if (PatchAdmissionDiagnostics.first("multipart-diag " + clientSide + " " + parent.getUUID() + " " + decision)) {
            LOGGER.info("EFPI MULTIPART DIAG side={} id={} uuid={} level={} tick={} parts={} stable={} decision={}",
                    clientSide ? "CLIENT" : "SERVER", parent.getId(), parent.getUUID(), levelKey, tick, parts.size(),
                    OBSERVER.consecutiveStableTicks(clientSide, generation, levelKey, parent.getUUID()), decision);
        }
        return decision == MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY;
    }

    /**
     * M-03 / M-04 tick-driven observation for diagnostic opt-in only.
     *
     * <p>When a previously unpatched EFPI-owned structural-multipart parent
     * reaches {@code ALLOWED_DIAGNOSTIC_ONLY} after consecutive stable ticks,
     * attaches EFPI's lightweight patch via {@link ForgeExistingPatchRefresh#refreshSingle}.
     * If an already-attached EFPI-owned multipart parent subsequently violates
     * any safety invariant, logs the anomaly and invalidates its observer state.</p>
     */
    public static void tickDiagnostic(LivingEntity entity) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || entity == null || entity.level() == null) {
            return;
        }
        if (!VanillaHumanoidCompat.isStructuralMultipart(entity.getClass())) {
            return;
        }
        boolean externallyOwned = EpicFightPatchOwnership.state(entity.getType()) != EpicFightPatchOwnership.State.OWNED;
        boolean ok = evaluateDiagnostic(entity, externallyOwned);
        if (entity.level().isClientSide() || !(entity instanceof Mob mob) || !(entity.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
        if (ok && (existing == null || existing.getClass() == yesman.epicfight.world.capabilities.entitypatch.GlobalMobPatch.class)) {
            if (FAILED_ATTACH.contains(mob.getUUID())) {
                return;
            }
            boolean refreshed = ForgeExistingPatchRefresh.refreshSingle(mob, serverLevel);
            if (refreshed) {
                if (PatchAdmissionDiagnostics.first("multipart-attach " + mob.getUUID())) {
                    LOGGER.info("EFPI MULTIPART DIAG ATTACHED live patch to {} ({}) via ForgeExistingPatchRefresh",
                            mob.getType(), mob.getUUID());
                }
            } else {
                FAILED_ATTACH.add(mob.getUUID());
            }
        } else if (!ok && existing instanceof LightweightHumanoidPatch) {
            if (PatchAdmissionDiagnostics.first("multipart-anomaly " + mob.getUUID() + " " + entity.level().getGameTime())) {
                LOGGER.warn("EFPI MULTIPART DIAG ANOMALY on already-patched {} ({}); resetting observer state",
                        mob.getType(), mob.getUUID());
            }
            onEntityLeave(mob);
        }
    }

    public static void onEntityLeave(Entity entity) {
        if (entity == null || entity.level() == null) return;
        FAILED_ATTACH.remove(entity.getUUID());
        var level = entity.level();
        OBSERVER.invalidate(level.isClientSide(), System.identityHashCode(level),
                level.dimension().location().toString(), entity.getUUID());
    }

    public static void clearAll() {
        FAILED_ATTACH.clear();
        OBSERVER.clearAll();
    }
}
