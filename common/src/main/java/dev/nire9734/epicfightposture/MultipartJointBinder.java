package dev.nire9734.epicfightposture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure, loader-independent, Mob-agnostic geometry binder mapping multipart child
 * {@code PartEntity} hitboxes to fitted skeleton joints.
 *
 * <p>M-10/M-11 invariants:
 * <ul>
 *   <li>Zero Mob IDs, part names, fixed multipliers, or hardcoded fallback joints.</li>
 *   <li>Optional {@code meshOwnerHints} (when supplied from existing Mesh/Skin-Weight
 *       analysis) cross-check geometry; mismatches leave the part {@code unmapped}
 *       instead of blindly overriding.</li>
 *   <li>All 3x3 rotation matrices are validated as proper rotations (orthonormal
 *       columns, {@code det ≈ +1}): scaling, shear, reflection, and degenerate
 *       matrices are rejected.</li>
 *   <li>Duplicate joint IDs are rejected in both {@link #bind} and
 *       {@link #computeFollowTargets}.</li>
 *   <li>Each part is keyed by {@code (partEntityId, instanceToken)} so regeneration
 *       reusing the same Minecraft entity ID immediately invalidates binding.</li>
 *   <li>A {@code skeletonGeneration} token invalidates bindings immediately when
 *       the fitted armature changes.</li>
 *   <li>Never reads or alters damage forwarding, multipliers, invulnerability,
 *       or AI logic.</li>
 * </ul>
 */
public final class MultipartJointBinder {
    private static final double[] IDENTITY_3X3 = {
            1.0, 0.0, 0.0,
            0.0, 1.0, 0.0,
            0.0, 0.0, 1.0
    };
    // Tolerates float32 rounding in Epic Fight armatures (observed 0.9988 on BIPED Tool_R/Tool_L)
    // while strictly rejecting scaling, shear, reflection, and degenerate matrices.
    private static final double ORTHO_EPSILON = 5.0E-3;

    private MultipartJointBinder() {}

    public record Vec3(double x, double y, double z) {
        public boolean isFinite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        }

        public double distanceTo(Vec3 other) {
            double dx = x - other.x, dy = y - other.y, dz = z - other.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        public Vec3 add(Vec3 o) { return new Vec3(x + o.x, y + o.y, z + o.z); }
        public Vec3 sub(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }

        public Vec3 rotateY(double radians) {
            double c = Math.cos(radians), s = Math.sin(radians);
            return new Vec3(x * c + z * s, y, -x * s + z * c);
        }
    }

    public record JointPose(int jointId, Vec3 localPos, double[] rot3x3) {
        public JointPose {
            rot3x3 = rot3x3 == null ? IDENTITY_3X3 : rot3x3.clone();
            if (rot3x3.length != 9) {
                throw new IllegalArgumentException("rot3x3 must have length 9");
            }
        }

        public static JointPose at(int jointId, double x, double y, double z) {
            return new JointPose(jointId, new Vec3(x, y, z), IDENTITY_3X3);
        }

        public boolean isFinite() {
            if (localPos == null || !localPos.isFinite()) return false;
            for (double v : rot3x3) {
                if (!Double.isFinite(v)) return false;
            }
            return true;
        }

        /**
         * Verifies that {@code rot3x3} is a proper rotation matrix in SO(3):
         * unit-length columns, pairwise orthogonal, determinant {@code ≈ +1}.
         * Rejects scaling, shear, reflection, and degenerate matrices.
         */
        public boolean isProperRotation() {
            if (!isFinite()) return false;
            double c0x = rot3x3[0], c0y = rot3x3[3], c0z = rot3x3[6];
            double c1x = rot3x3[1], c1y = rot3x3[4], c1z = rot3x3[7];
            double c2x = rot3x3[2], c2y = rot3x3[5], c2z = rot3x3[8];
            double n0 = c0x * c0x + c0y * c0y + c0z * c0z;
            double n1 = c1x * c1x + c1y * c1y + c1z * c1z;
            double n2 = c2x * c2x + c2y * c2y + c2z * c2z;
            if (Math.abs(n0 - 1.0) > ORTHO_EPSILON
                    || Math.abs(n1 - 1.0) > ORTHO_EPSILON
                    || Math.abs(n2 - 1.0) > ORTHO_EPSILON) {
                return false;
            }
            double d01 = c0x * c1x + c0y * c1y + c0z * c1z;
            double d02 = c0x * c2x + c0y * c2y + c0z * c2z;
            double d12 = c1x * c2x + c1y * c2y + c1z * c2z;
            if (Math.abs(d01) > ORTHO_EPSILON
                    || Math.abs(d02) > ORTHO_EPSILON
                    || Math.abs(d12) > ORTHO_EPSILON) {
                return false;
            }
            double det = c0x * (c1y * c2z - c1z * c2y)
                    - c1x * (c0y * c2z - c0z * c2y)
                    + c2x * (c0y * c1z - c0z * c1y);
            return Math.abs(det - 1.0) <= ORTHO_EPSILON;
        }

        Vec3 mul(Vec3 v) {
            return new Vec3(
                    rot3x3[0] * v.x + rot3x3[1] * v.y + rot3x3[2] * v.z,
                    rot3x3[3] * v.x + rot3x3[4] * v.y + rot3x3[5] * v.z,
                    rot3x3[6] * v.x + rot3x3[7] * v.y + rot3x3[8] * v.z
            );
        }

        Vec3 mulTranspose(Vec3 v) {
            return new Vec3(
                    rot3x3[0] * v.x + rot3x3[3] * v.y + rot3x3[6] * v.z,
                    rot3x3[1] * v.x + rot3x3[4] * v.y + rot3x3[7] * v.z,
                    rot3x3[2] * v.x + rot3x3[5] * v.y + rot3x3[8] * v.z
            );
        }
    }

    public record PartIdentity(int partEntityId, long instanceToken) implements Comparable<PartIdentity> {
        @Override
        public int compareTo(PartIdentity o) {
            int cmp = Integer.compare(this.partEntityId, o.partEntityId);
            return cmp != 0 ? cmp : Long.compare(this.instanceToken, o.instanceToken);
        }
    }

    public record PartSample(
            int partEntityId,
            long instanceToken,
            Vec3 worldCenter,
            double halfX,
            double halfY,
            double halfZ
    ) {
        public PartIdentity identity() {
            return new PartIdentity(partEntityId, instanceToken);
        }

        public boolean isValid() {
            return worldCenter != null && worldCenter.isFinite()
                    && Double.isFinite(halfX) && halfX >= 0.0
                    && Double.isFinite(halfY) && halfY >= 0.0
                    && Double.isFinite(halfZ) && halfZ >= 0.0;
        }

        public double halfDiagonal() {
            return Math.sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ);
        }
    }

    /**
     * Strength of evidence backing a {@link BindingResult}.
     * <ul>
     *   <li>{@link #MESH_HINT_VERIFIED}: every bound part matches an external
     *       Mesh/Skin-Weight owner hint with zero unmapped parts.</li>
     *   <li>{@link #STRICT_GEOMETRY_PROXIMITY}: no mesh hints available (e.g.
     *       Dedicated Server without wire sync), yet every part has positive
     *       non-degenerate bounds, sits strictly within {@code baseReach} of a
     *       unique nearest joint and within the parent body envelope, and zero
     *       parts remain unmapped. Note: this is a strict geometric proximity
     *       and containment check, NOT a semantic body-region or mesh-ownership proof.</li>
     *   <li>{@link #PROXIMITY_ONLY_DIAGNOSTIC}: weaker diagnostic fallback only;
     *       MUST NOT be unconditionally accepted for production part follow.</li>
     * </ul>
     */
    public enum BindingEvidence {
        MESH_HINT_VERIFIED,
        STRICT_GEOMETRY_PROXIMITY,
        PROXIMITY_ONLY_DIAGNOSTIC
    }

    public record Binding(
            int partEntityId,
            long instanceToken,
            int jointId,
            Vec3 bindJointLocalOffset,
            double bindDistance
    ) {}

    public record BindingResult(
            long skeletonGeneration,
            Map<Integer, Binding> bindings,
            Set<Integer> unmappedPartIds,
            List<PartIdentity> topologyKey,
            BindingEvidence evidence
    ) {
        public BindingResult {
            bindings = Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
            unmappedPartIds = Collections.unmodifiableSet(new LinkedHashSet<>(unmappedPartIds));
            topologyKey = List.copyOf(topologyKey);
            evidence = evidence == null ? BindingEvidence.PROXIMITY_ONLY_DIAGNOSTIC : evidence;
        }

        /** True only when binding evidence meets production follow standards. */
        public boolean isProductionFollowEligible() {
            return evidence != BindingEvidence.PROXIMITY_ONLY_DIAGNOSTIC
                    && unmappedPartIds.isEmpty()
                    && !bindings.isEmpty();
        }
    }

    public record FollowTarget(int partEntityId, int jointId, Vec3 worldCenter) {}

    /** Converts a world-space center into model/local space using {@code 180 - yBodyRot}. */
    public static Vec3 worldToLocal(Vec3 worldCenter, Vec3 entityPos, double bodyYawDeg) {
        return worldCenter.sub(entityPos).rotateY(-Math.toRadians(180.0 - bodyYawDeg));
    }

    /** Inverse of {@link #worldToLocal}. */
    public static Vec3 localToWorld(Vec3 localPos, Vec3 entityPos, double bodyYawDeg) {
        return localPos.rotateY(Math.toRadians(180.0 - bodyYawDeg)).add(entityPos);
    }

    /** Convenience overload with no external mesh-owner hints. */
    public static Optional<BindingResult> bind(
            long skeletonGeneration,
            double entityHeight,
            Vec3 entityPos,
            double bodyYawDeg,
            List<PartSample> parts,
            List<JointPose> bindJoints
    ) {
        return bind(skeletonGeneration, entityHeight, entityPos, bodyYawDeg, parts, bindJoints, Map.of());
    }

    /**
     * Computes unambiguous bind-pose part-to-joint bindings purely from geometry
     * (cross-checked against optional {@code meshOwnerHints} when supplied).
     * Distant, ambiguous, or hint-conflicting parts stay {@code unmapped}.
     */
    public static Optional<BindingResult> bind(
            long skeletonGeneration,
            double entityHeight,
            Vec3 entityPos,
            double bodyYawDeg,
            List<PartSample> parts,
            List<JointPose> bindJoints,
            Map<Integer, Integer> meshOwnerHints
    ) {
        if (!Double.isFinite(entityHeight) || entityHeight <= 0.0
                || entityPos == null || !entityPos.isFinite()
                || !Double.isFinite(bodyYawDeg)
                || parts == null || parts.isEmpty()
                || bindJoints == null || bindJoints.isEmpty()) {
            return Optional.empty();
        }
        Set<Integer> seenJoints = new HashSet<>();
        for (JointPose j : bindJoints) {
            if (j == null || !j.isProperRotation() || !seenJoints.add(j.jointId())) {
                return Optional.empty();
            }
        }

        Map<Integer, Integer> hints = meshOwnerHints == null ? Map.of() : meshOwnerHints;
        List<PartIdentity> topology = new ArrayList<>(parts.size());
        Set<Integer> seenParts = new HashSet<>();
        Map<Integer, Binding> bindings = new LinkedHashMap<>();
        Set<Integer> unmapped = new LinkedHashSet<>();

        double baseReach = Math.max(0.5, entityHeight * 0.35);
        double minMargin = Math.max(0.08, entityHeight * 0.04);
        Vec3 bodyCenter = new Vec3(0.0, 0.5 * entityHeight, 0.0);
        double maxBodyEnvelope = entityHeight * 0.75;
        boolean allMatchedMeshHints = !hints.isEmpty();
        boolean allPassedStrictAnatomy = true;

        for (PartSample part : parts) {
            if (part == null || !part.isValid() || !seenParts.add(part.partEntityId())) {
                return Optional.empty();
            }
            topology.add(part.identity());
            Vec3 localCenter = worldToLocal(part.worldCenter(), entityPos, bodyYawDeg);
            double maxAllowed = baseReach + part.halfDiagonal();

            JointPose best = null;
            double bestDist = Double.POSITIVE_INFINITY;
            double secondDist = Double.POSITIVE_INFINITY;

            for (JointPose joint : bindJoints) {
                double d = localCenter.distanceTo(joint.localPos());
                if (d < bestDist) {
                    secondDist = bestDist;
                    bestDist = d;
                    best = joint;
                } else if (d < secondDist) {
                    secondDist = d;
                }
            }

            boolean tooFar = best == null || bestDist > maxAllowed;
            boolean ambiguous = bindJoints.size() > 1 && (secondDist - bestDist) < minMargin;
            Integer hint = hints.get(part.partEntityId());
            boolean hintMismatch = hint != null && (best == null || hint.intValue() != best.jointId());
            if (tooFar || ambiguous || hintMismatch) {
                unmapped.add(part.partEntityId());
                allMatchedMeshHints = false;
                allPassedStrictAnatomy = false;
            } else {
                Vec3 localOffset = best.mulTranspose(localCenter.sub(best.localPos()));
                bindings.put(part.partEntityId(), new Binding(
                        part.partEntityId(), part.instanceToken(), best.jointId(), localOffset, bestDist));
                if (hint == null) {
                    allMatchedMeshHints = false;
                }
                boolean nonDegenerate = part.halfX() > 0.0 && part.halfY() > 0.0 && part.halfZ() > 0.0;
                boolean withinStrictReach = bestDist <= baseReach;
                boolean withinBodyEnvelope = localCenter.distanceTo(bodyCenter) <= maxBodyEnvelope + part.halfDiagonal();
                if (!nonDegenerate || !withinStrictReach || !withinBodyEnvelope) {
                    allPassedStrictAnatomy = false;
                }
            }
        }
        Collections.sort(topology);
        BindingEvidence evidence;
        if (unmapped.isEmpty() && !bindings.isEmpty() && allMatchedMeshHints) {
            evidence = BindingEvidence.MESH_HINT_VERIFIED;
        } else if (unmapped.isEmpty() && !bindings.isEmpty() && allPassedStrictAnatomy) {
            evidence = BindingEvidence.STRICT_GEOMETRY_PROXIMITY;
        } else {
            evidence = BindingEvidence.PROXIMITY_ONLY_DIAGNOSTIC;
        }
        return Optional.of(new BindingResult(skeletonGeneration, bindings, unmapped, topology, evidence));
    }

    /**
     * Evaluates updated world centers for all unambiguously bound parts during a
     * special animation frame. Returns {@link Optional#empty()} if the skeleton
     * generation changed, any part was replaced (even reusing the same entity ID),
     * any joint ID is duplicated or missing, any rotation matrix is non-rigid,
     * or any transformed coordinate is non-finite / out of range.
     */
    public static Optional<List<FollowTarget>> computeFollowTargets(
            long currentSkeletonGeneration,
            BindingResult binding,
            List<PartSample> currentParts,
            List<JointPose> animatedJoints,
            Vec3 entityPos,
            double bodyYawDeg,
            double maxRelativeOffset
    ) {
        if (binding == null
                || binding.skeletonGeneration() != currentSkeletonGeneration
                || currentParts == null || animatedJoints == null
                || entityPos == null || !entityPos.isFinite()
                || !Double.isFinite(bodyYawDeg)
                || !Double.isFinite(maxRelativeOffset) || maxRelativeOffset <= 0.0) {
            return Optional.empty();
        }
        List<PartIdentity> currentTopology = new ArrayList<>(currentParts.size());
        Set<Integer> seenParts = new HashSet<>();
        for (PartSample part : currentParts) {
            if (part == null || !part.isValid() || !seenParts.add(part.partEntityId())) {
                return Optional.empty();
            }
            currentTopology.add(part.identity());
        }
        Collections.sort(currentTopology);
        if (!currentTopology.equals(binding.topologyKey())) {
            return Optional.empty();
        }

        Map<Integer, JointPose> byId = new HashMap<>(animatedJoints.size() * 2);
        for (JointPose j : animatedJoints) {
            if (j == null || !j.isProperRotation() || byId.put(j.jointId(), j) != null) {
                return Optional.empty();
            }
        }

        List<FollowTarget> out = new ArrayList<>(binding.bindings().size());
        for (Binding b : binding.bindings().values()) {
            JointPose anim = byId.get(b.jointId());
            if (anim == null) {
                return Optional.empty();
            }
            Vec3 animLocal = anim.localPos().add(anim.mul(b.bindJointLocalOffset()));
            Vec3 worldCenter = localToWorld(animLocal, entityPos, bodyYawDeg);
            if (!worldCenter.isFinite() || worldCenter.distanceTo(entityPos) > maxRelativeOffset) {
                return Optional.empty();
            }
            out.add(new FollowTarget(b.partEntityId(), b.jointId(), worldCenter));
        }
        return Optional.of(Collections.unmodifiableList(out));
    }
}
