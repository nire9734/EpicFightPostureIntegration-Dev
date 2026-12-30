package dev.nire9734.epicfightposture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Structural and runtime safety contract for parent entities that own Forge/NeoForge
 * multipart child {@code PartEntity} hitboxes (e.g. Netherite Monstrosity).
 *
 * <p>This policy is strictly independent from body-profile recognition:
 * <ul>
 *   <li>Non-living child {@code PartEntity} instances are ALWAYS rejected.</li>
 *   <li>External/native patch ownership is NEVER overridden.</li>
 *   <li>No Mob ID allowlist or blanket bypass of {@code STRUCTURAL_MULTIPART} exists.</li>
 *   <li>Production admission stays conservatively held ({@link EligibilityDecision#HOLD_PRODUCTION_DISABLED})
 *       until live client/server verification approves enabling general multipart parents.</li>
 * </ul>
 */
public final class MultipartParentPolicy {
    /** Explicit opt-in flag for isolated diagnostic verification only. */
    public static final String DIAGNOSTIC_ALLOW_PROPERTY = "efpi.diagnosticMultipartParent";

    /** Sanity bound for parent-relative part AABB distance during initialization. */
    public static final double DEFAULT_MAX_RELATIVE_OFFSET = 16.0;

    private MultipartParentPolicy() {}

    public record PartObservation(
            int entityId,
            int parentEntityId,
            boolean isPartEntity,
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ
    ) {
        public boolean hasFiniteBounds() {
            return Double.isFinite(minX) && Double.isFinite(minY) && Double.isFinite(minZ)
                    && Double.isFinite(maxX) && Double.isFinite(maxY) && Double.isFinite(maxZ)
                    && maxX >= minX && maxY >= minY && maxZ >= minZ;
        }

        public double centerX() { return 0.5 * (minX + maxX); }
        public double centerY() { return 0.5 * (minY + maxY); }
        public double centerZ() { return 0.5 * (minZ + maxZ); }

        public double distanceFromParent(double px, double py, double pz) {
            double dx = centerX() - px, dy = centerY() - py, dz = centerZ() - pz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public record GenerationSnapshot(
            long tick,
            int parentEntityId,
            boolean parentLiving,
            boolean parentAlive,
            boolean parentRemoved,
            double parentX, double parentY, double parentZ,
            List<PartObservation> parts
    ) {
        public GenerationSnapshot {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        /** Deterministic topology key over owned part IDs (sorted) for change detection. */
        public List<Integer> sortedPartIds() {
            List<Integer> ids = new ArrayList<>(parts.size());
            for (PartObservation p : parts) ids.add(p.entityId());
            Collections.sort(ids);
            return List.copyOf(ids);
        }
    }

    public enum EligibilityDecision {
        ALLOWED_DIAGNOSTIC_ONLY,
        HOLD_PRODUCTION_DISABLED,
        REJECT_NOT_LIVING,
        REJECT_EXTERNAL_OWNER,
        REJECT_PARENT_INACTIVE,
        REJECT_NO_PARTS,
        REJECT_OWNERSHIP_MISMATCH,
        REJECT_INVALID_AABB,
        REJECT_OUT_OF_RANGE_OFFSET,
        REJECT_TOPOLOGY_CHANGED
    }

    public static boolean isDiagnosticOptInEnabled() {
        return Boolean.getBoolean(DIAGNOSTIC_ALLOW_PROPERTY);
    }

    /**
     * Evaluates whether a multipart parent entity satisfies every structural,
     * ownership, finite-bounds, and topology-stability invariant.
     *
     * @param current              current-tick observation of parent and owned parts
     * @param previous             optional previous-tick observation for topology stability check
     * @param externallyOwned      true if Epic Fight or another mod already owns the patch
     * @param generalProdApproved  MUST remain false until general multipart approval is granted
     * @param maxRelativeOffset    maximum allowed part center offset from parent (blocks)
     */
    public static EligibilityDecision evaluateParent(
            GenerationSnapshot current,
            GenerationSnapshot previous,
            boolean externallyOwned,
            boolean generalProdApproved,
            double maxRelativeOffset
    ) {
        Objects.requireNonNull(current, "current");
        if (!current.parentLiving()) return EligibilityDecision.REJECT_NOT_LIVING;
        if (externallyOwned) return EligibilityDecision.REJECT_EXTERNAL_OWNER;
        if (!current.parentAlive() || current.parentRemoved()) return EligibilityDecision.REJECT_PARENT_INACTIVE;
        if (current.parts().isEmpty()) return EligibilityDecision.REJECT_NO_PARTS;

        for (PartObservation part : current.parts()) {
            if (!part.isPartEntity() || part.parentEntityId() != current.parentEntityId()) {
                return EligibilityDecision.REJECT_OWNERSHIP_MISMATCH;
            }
            if (!part.hasFiniteBounds()) {
                return EligibilityDecision.REJECT_INVALID_AABB;
            }
            if (!Double.isFinite(maxRelativeOffset)
                    || part.distanceFromParent(current.parentX(), current.parentY(), current.parentZ()) > maxRelativeOffset) {
                return EligibilityDecision.REJECT_OUT_OF_RANGE_OFFSET;
            }
        }

        if (previous != null && previous.parentEntityId() == current.parentEntityId()) {
            if (!previous.sortedPartIds().equals(current.sortedPartIds())) {
                return EligibilityDecision.REJECT_TOPOLOGY_CHANGED;
            }
        }

        if (!generalProdApproved) {
            return EligibilityDecision.HOLD_PRODUCTION_DISABLED;
        }
        return EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY;
    }

    /**
     * Deduplicates forwarded hits originating from multiple child {@code PartEntity}
     * hitboxes within the same attack tick so posture damage or execution triggers
     * cannot be double-applied.
     */
    public static final class DamageForwardingGuard {
        private long lastAcceptedTick = Long.MIN_VALUE;
        private int lastAttackerId = Integer.MIN_VALUE;
        private int lastParentId = Integer.MIN_VALUE;

        public synchronized boolean tryAccept(long tick, int attackerEntityId, int parentEntityId) {
            if (tick == lastAcceptedTick
                    && attackerEntityId == lastAttackerId
                    && parentEntityId == lastParentId) {
                return false;
            }
            lastAcceptedTick = tick;
            lastAttackerId = attackerEntityId;
            lastParentId = parentEntityId;
            return true;
        }

        public synchronized void reset() {
            lastAcceptedTick = Long.MIN_VALUE;
            lastAttackerId = Integer.MIN_VALUE;
            lastParentId = Integer.MIN_VALUE;
        }
    }
}
