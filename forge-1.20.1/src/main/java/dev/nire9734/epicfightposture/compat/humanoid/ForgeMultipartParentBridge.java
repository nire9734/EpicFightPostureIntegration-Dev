package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.MultipartParentObserver;
import dev.nire9734.epicfightposture.MultipartParentPolicy;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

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

    private ForgeMultipartParentBridge() {}

    /**
     * Evaluates a structural-multipart {@link LivingEntity} parent under
     * {@link MultipartParentPolicy.AdmissionMode#DIAGNOSTIC} only.
     *
     * <p>Returns {@code false} whenever the diagnostic opt-in property is not
     * enabled, or whenever any ownership/AABB/stability invariant fails.</p>
     */
    public static boolean evaluateDiagnostic(LivingEntity parent, boolean externallyOwned) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || parent == null) {
            return false;
        }
        String levelKey = parent.level() == null ? "null" : parent.level().dimension().location().toString();
        long tick = parent.level() == null ? 0L : parent.level().getGameTime();
        int generation = parent.level() == null ? 0 : System.identityHashCode(parent.level());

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
                            && child.level() == parent.level()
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
                levelKey,
                parent.getUUID(),
                snap,
                externallyOwned,
                false, // generalProdApproved is ALWAYS false here
                true
        );

        if (PatchAdmissionDiagnostics.first("multipart-diag " + parent.getUUID() + " " + decision)) {
            LOGGER.info("EFPI MULTIPART DIAG id={} uuid={} level={} tick={} parts={} stable={} decision={}",
                    parent.getId(), parent.getUUID(), levelKey, tick, parts.size(),
                    OBSERVER.consecutiveStableTicks(levelKey, parent.getUUID()), decision);
        }
        return decision == MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY;
    }

    public static void onEntityLeave(Entity entity) {
        if (entity == null || entity.level() == null) return;
        OBSERVER.invalidate(entity.level().dimension().location().toString(), entity.getUUID());
    }

    public static void clearAll() {
        OBSERVER.clearAll();
    }
}
