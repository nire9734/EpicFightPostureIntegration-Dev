package dev.nire9734.epicfightposture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Structural and runtime safety contract for parent entities that own Forge/NeoForge
 * multipart child {@code PartEntity} hitboxes (e.g. Netherite Monstrosity).
 *
 * <p>Strictly separated from body-profile recognition and from general production
 * approval:
 * <ul>
 *   <li>Non-living child {@code PartEntity} instances are ALWAYS rejected.</li>
 *   <li>External/native patch ownership is NEVER overridden.</li>
 *   <li>Non-finite parent/part coordinates, duplicate or self-owned part IDs,
 *       generation changes, and topology changes are rejected.</li>
 *   <li>{@link AdmissionMode#PRODUCTION} and {@link AdmissionMode#DIAGNOSTIC}
 *       are strictly separate: diagnostic opt-in never enables production.</li>
 * </ul>
 */
public final class MultipartParentPolicy {
    /** Explicit opt-in flag for isolated diagnostic verification only. */
    public static final String DIAGNOSTIC_ALLOW_PROPERTY = "efpi.diagnosticMultipartParent";

    /**
     * Explicit opt-in flag for verification builds testing the PRODUCTION
     * multipart admission path (strictly requires {@code STRICT_GEOMETRY_PROXIMITY}
     * or {@code MESH_HINT_VERIFIED} part binding evidence; note that
     * {@code STRICT_GEOMETRY_PROXIMITY} is strict geometric proximity/containment
     * only and NOT semantic body-region or mesh-ownership proof). Shipped default
     * remains {@code false} until final audit approval enables it.
     */
    public static final String PRODUCTION_CANDIDATE_PROPERTY = "efpi.enableMultipartProductionCandidate";

    /** Sanity bound for parent-relative part AABB distance (blocks). */
    public static final double DEFAULT_MAX_RELATIVE_OFFSET = 16.0;

    /** Minimum consecutive stable ticks required before accepting a multipart parent. */
    public static final int DEFAULT_MIN_STABLE_TICKS = 2;

    private MultipartParentPolicy() {}

    public enum AdmissionMode {
        PRODUCTION,
        DIAGNOSTIC
    }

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
            int generation,
            int parentEntityId,
            boolean parentLiving,
            boolean parentAlive,
            boolean parentRemoved,
            double parentX, double parentY, double parentZ,
            int consecutiveStableTicks,
            List<PartObservation> parts
    ) {
        public GenerationSnapshot {
            parts = parts == null ? List.of() : List.copyOf(parts);
        }

        public boolean hasFiniteParentPosition() {
            return Double.isFinite(parentX) && Double.isFinite(parentY) && Double.isFinite(parentZ);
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
        ALLOWED_PRODUCTION,
        ALLOWED_DIAGNOSTIC_ONLY,
        HOLD_PRODUCTION_DISABLED,
        HOLD_DIAGNOSTIC_DISABLED,
        HOLD_STABILIZING,
        REJECT_NOT_LIVING,
        REJECT_EXTERNAL_OWNER,
        REJECT_PARENT_INACTIVE,
        REJECT_INVALID_PARENT_POSITION,
        REJECT_GENERATION_CHANGED,
        REJECT_NO_PARTS,
        REJECT_DUPLICATE_PART_ID,
        REJECT_OWNERSHIP_MISMATCH,
        REJECT_INVALID_AABB,
        REJECT_OUT_OF_RANGE_OFFSET,
        REJECT_TOPOLOGY_CHANGED
    }

    public static boolean isDiagnosticOptInEnabled() {
        return Boolean.getBoolean(DIAGNOSTIC_ALLOW_PROPERTY);
    }

    public static boolean isProductionCandidateEnabled() {
        return Boolean.getBoolean(PRODUCTION_CANDIDATE_PROPERTY);
    }

    /** True when either the production-candidate path or diagnostic opt-in is active. */
    public static boolean isAnyAdmissionEnabled() {
        return isProductionCandidateEnabled() || isDiagnosticOptInEnabled();
    }

    /** Returns {@link AdmissionMode#PRODUCTION} when the production candidate flag is active, else {@link AdmissionMode#DIAGNOSTIC}. */
    public static AdmissionMode activeMode() {
        return isProductionCandidateEnabled() ? AdmissionMode.PRODUCTION : AdmissionMode.DIAGNOSTIC;
    }

    public static boolean isAllowed(EligibilityDecision decision) {
        return decision == EligibilityDecision.ALLOWED_PRODUCTION
                || decision == EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY;
    }

    /**
     * Evaluates whether a multipart parent satisfies every structural, generation,
     * finite-position, ownership, finite-AABB, and topology-stability invariant
     * under the requested {@link AdmissionMode}.
     */
    public static EligibilityDecision evaluateParent(
            AdmissionMode mode,
            GenerationSnapshot current,
            GenerationSnapshot previous,
            boolean externallyOwned,
            boolean generalProdApproved,
            boolean diagnosticOptIn,
            double maxRelativeOffset,
            int minStableTicks
    ) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(current, "current");
        if (!current.parentLiving()) return EligibilityDecision.REJECT_NOT_LIVING;
        if (externallyOwned) return EligibilityDecision.REJECT_EXTERNAL_OWNER;
        if (!current.parentAlive() || current.parentRemoved()) return EligibilityDecision.REJECT_PARENT_INACTIVE;
        if (!current.hasFiniteParentPosition()) return EligibilityDecision.REJECT_INVALID_PARENT_POSITION;
        if (current.generation() < 0) return EligibilityDecision.REJECT_GENERATION_CHANGED;
        if (previous != null && previous.parentEntityId() == current.parentEntityId()
                && previous.generation() != current.generation()) {
            return EligibilityDecision.REJECT_GENERATION_CHANGED;
        }
        if (current.parts().isEmpty()) return EligibilityDecision.REJECT_NO_PARTS;

        Set<Integer> seenIds = new HashSet<>();
        for (PartObservation part : current.parts()) {
            if (!seenIds.add(part.entityId())) {
                return EligibilityDecision.REJECT_DUPLICATE_PART_ID;
            }
            if (!part.isPartEntity()
                    || part.entityId() == current.parentEntityId()
                    || part.parentEntityId() != current.parentEntityId()) {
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

        if (current.consecutiveStableTicks() < Math.max(1, minStableTicks)) {
            return EligibilityDecision.HOLD_STABILIZING;
        }

        return switch (mode) {
            case PRODUCTION -> generalProdApproved
                    ? EligibilityDecision.ALLOWED_PRODUCTION
                    : EligibilityDecision.HOLD_PRODUCTION_DISABLED;
            case DIAGNOSTIC -> diagnosticOptIn
                    ? EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY
                    : EligibilityDecision.HOLD_DIAGNOSTIC_DISABLED;
        };
    }

    /**
     * Deduplicates re-entrant or alternating duplicate deliveries of the SAME
     * forwarded damage invocation (e.g. {@code Netherite_Monstrosity_Part.hurt}
     * forwarding the exact {@code DamageSource} instance to
     * {@code parent.attackEntityFromPart(part, source, amount * 1.5f)}).
     *
     * <p>Legitimate separate attacks within the same tick carry distinct
     * {@code sourceToken}s (e.g. {@code System.identityHashCode(damageSource)}
     * combined with source instance tracking) and are BOTH accepted.
     * Alternating duplicates (A, B, A, B) are BOTH suppressed. Memory is bounded
     * to a small rolling window of recent ticks.</p>
     */
    public static final class DamageForwardingGuard {
        private static final int MAX_TRACKED_TICKS = 4;
        private static final int MAX_KEYS_PER_TICK = 64;

        private record InvocationKey(int parentEntityId, int attackerEntityId, long sourceToken) {}

        private final LinkedHashMap<Long, Set<InvocationKey>> byTick = new LinkedHashMap<>();

        public synchronized boolean tryAccept(long tick, int parentEntityId, int attackerEntityId, long sourceToken) {
            Set<InvocationKey> seen = byTick.get(tick);
            if (seen == null) {
                seen = new HashSet<>();
                byTick.put(tick, seen);
                while (byTick.size() > MAX_TRACKED_TICKS) {
                    var it = byTick.entrySet().iterator();
                    it.next();
                    it.remove();
                }
            }
            InvocationKey key = new InvocationKey(parentEntityId, attackerEntityId, sourceToken);
            if (seen.contains(key)) {
                return false;
            }
            if (seen.size() >= MAX_KEYS_PER_TICK) {
                // Bounded safety fallback: reject unexpected burst overflow rather than leak memory.
                return false;
            }
            seen.add(key);
            return true;
        }

        public synchronized void reset() {
            byTick.clear();
        }
    }
}
