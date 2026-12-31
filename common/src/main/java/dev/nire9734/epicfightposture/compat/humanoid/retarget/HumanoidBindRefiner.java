package dev.nire9734.epicfightposture.compat.humanoid.retarget;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Generalizable, opt-in BIND quality refiners targeting the 3 root causes
 * observed on real captures (zero Mob IDs, zero production default change yet):
 * <ol>
 *   <li><b>Inverted torso axis</b> (observed on Maledictus:
 *       {@code CHEST.y=1.275 < ROOT.y=1.438}): recovers upright CHEST/SPINE
 *       pivots between ROOT and the shoulder midpoint so torso skinning and
 *       chest bending never invert.</li>
 *   <li><b>Horizontal non-leg limb branches</b> (observed on Ignis:
 *       {@code thighplate} produces {@code dy=+0.005, dz=+0.219}): detects
 *       branches that extend horizontally rather than downward and re-routes
 *       their weights to {@link HumanoidSkinWeightResolver#TORSO}.</li>
 *   <li><b>Safe upward-axis torso weighting</b>: guards against inverted
 *       {@code ROOT -> CHEST} axes even if passed an uncorrected descriptor.</li>
 * </ol>
 *
 * <p>Oversized cube adaptive subdivision reuses the existing common
 * {@code SkinningSubdivision} helper (already used by Lionfish, missing from
 * ModelPartHumanoidMeshAdapter for giant ModelPart limbs such as Netherite
 * Monstrosity's 1.81m legs).</p>
 */
public final class HumanoidBindRefiner {
    private static final float EPSILON = 1.0E-5F;
    /** Minimum downward |dy|/length ratio for a branch to be treated as a load-bearing leg. */
    public static final float MIN_LEG_DOWNWARD_RATIO = 0.35F;

    private HumanoidBindRefiner() {}

    public record TorsoCorrection(
            boolean corrected,
            Map<HumanoidJoint, SkeletonVec3> positions,
            float originalRise,
            float correctedRise
    ) {
        public TorsoCorrection {
            positions = Map.copyOf(positions);
        }
    }

    /**
     * Checks whether {@code CHEST.y <= ROOT.y} while both {@code HEAD} and the
     * average shoulder pivot sit strictly above {@code ROOT.y}. If inverted,
     * recovers {@code CHEST} vertically to the midpoint between {@code ROOT}
     * and the shoulder center (preserving X/Z alignment of the torso column) and
     * places {@code SPINE} halfway between {@code ROOT} and the recovered
     * {@code CHEST}.
     */
    public static TorsoCorrection correctInvertedTorsoAxis(
            Map<HumanoidJoint, SkeletonVec3> positions) {
        Objects.requireNonNull(positions, "positions");
        SkeletonVec3 root = require(positions, HumanoidJoint.ROOT);
        SkeletonVec3 chest = require(positions, HumanoidJoint.CHEST);
        SkeletonVec3 head = require(positions, HumanoidJoint.HEAD);
        SkeletonVec3 shL = require(positions, HumanoidJoint.SHOULDER_LEFT);
        SkeletonVec3 shR = require(positions, HumanoidJoint.SHOULDER_RIGHT);

        float origRise = chest.y() - root.y();
        float midShoulderY = 0.5F * (shL.y() + shR.y());
        if (origRise > EPSILON || head.y() <= root.y() + EPSILON || midShoulderY <= root.y() + EPSILON) {
            return new TorsoCorrection(false, positions, origRise, origRise);
        }

        // Recover CHEST to the upright midpoint of ROOT..midShoulder (clamped strictly below head).
        float targetY = 0.5F * (root.y() + midShoulderY);
        if (targetY >= head.y() - EPSILON) {
            targetY = 0.5F * (root.y() + head.y());
        }
        SkeletonVec3 midShoulder = SkeletonVec3.lerp(shL, shR, 0.5F);
        SkeletonVec3 newChest = new SkeletonVec3(
                0.5F * (root.x() + midShoulder.x()),
                targetY,
                0.5F * (root.z() + midShoulder.z())
        );
        SkeletonVec3 newSpine = SkeletonVec3.lerp(root, newChest, 0.5F);

        EnumMap<HumanoidJoint, SkeletonVec3> out = new EnumMap<>(HumanoidJoint.class);
        out.putAll(positions);
        out.put(HumanoidJoint.CHEST, newChest);
        out.put(HumanoidJoint.SPINE, newSpine);
        return new TorsoCorrection(true, out, origRise, newChest.y() - root.y());
    }

    /**
     * Returns {@code true} if the {@code hip -> ankle} branch is predominantly
     * horizontal or upward-pointing (e.g., waist/hip armor plates on a floating
     * humanoid) rather than a downward load-bearing leg.
     *
     * <p>Q-02 multi-factor overload: when {@code torsoSpan > 0}, a branch that
     * still drops meaningfully below the hip ({@code hip.y - ankle.y >= 0.25 * torsoSpan})
     * is retained as a splayed leg even if its horizontal reach is wide.</p>
     */
    public static boolean isHorizontalNonLegBranch(
            SkeletonVec3 hip, SkeletonVec3 ankle, float torsoSpan) {
        Objects.requireNonNull(hip, "hip");
        Objects.requireNonNull(ankle, "ankle");
        float dx = ankle.x() - hip.x();
        float dy = ankle.y() - hip.y();
        float dz = ankle.z() - hip.z();
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!Float.isFinite(len) || len <= EPSILON) {
            return true;
        }
        float drop = -dy;
        if (torsoSpan > EPSILON && drop >= 0.25F * torsoSpan) {
            return false;
        }
        return drop / len < MIN_LEG_DOWNWARD_RATIO;
    }

    public static boolean isHorizontalNonLegBranch(SkeletonVec3 hip, SkeletonVec3 ankle) {
        return isHorizontalNonLegBranch(hip, ankle, 0.0F);
    }

    /**
     * Upward-safe torso skin weight blending between {@code TORSO (7)} and
     * {@code CHEST (8)}. Guarantees the projection axis runs strictly upward
     * (+Y), preventing inverted ribcage/wing splits when {@code chest.y <= root.y}.
     */
    public static HumanoidSkinWeightResolver.SkinWeights safeTorsoWeights(
            SkeletonVec3 position,
            SkeletonVec3 root,
            SkeletonVec3 spine,
            SkeletonVec3 chest) {
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(spine, "spine");
        Objects.requireNonNull(chest, "chest");

        SkeletonVec3 lo = root;
        SkeletonVec3 mid = spine;
        SkeletonVec3 hi = chest;
        if (hi.y() <= lo.y() + EPSILON) {
            // Re-order vertically so lower torso stays on TORSO (7) and upper on CHEST (8).
            lo = chest;
            hi = root;
            if (hi.y() <= lo.y() + EPSILON) {
                return HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.CHEST);
            }
            mid = SkeletonVec3.lerp(lo, hi, 0.5F);
        }

        float distal = HumanoidSkinWeightResolver.distalBlendWeight(position, lo, mid, hi);
        if (distal <= 1.0E-6F) {
            return HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.TORSO);
        }
        if (distal >= 1.0F - 1.0E-6F) {
            return HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.CHEST);
        }
        return HumanoidSkinWeightResolver.SkinWeights.blend(
                HumanoidSkinWeightResolver.TORSO,
                HumanoidSkinWeightResolver.CHEST,
                1.0F - distal,
                distal
        );
    }

    /**
     * Re-routes a vertex's skin weights for BIND C when its matched hip/leg
     * branch is non-leg horizontal armor ({@link #isHorizontalNonLegBranch}).
     */
    public static HumanoidSkinWeightResolver.SkinWeights rerouteHorizontalNonLeg(
            HumanoidSkinWeightResolver.SkinWeights original,
            boolean rightLegHorizontal,
            boolean leftLegHorizontal) {
        Objects.requireNonNull(original, "original");
        if (isJointHorizontalLeg(original.firstJoint(), rightLegHorizontal, leftLegHorizontal)
                && (original.count() == 1
                || isJointHorizontalLeg(original.secondJoint(), rightLegHorizontal, leftLegHorizontal))) {
            return HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.TORSO);
        }
        return original;
    }

    private static boolean isJointHorizontalLeg(
            int jointId, boolean rightHorizontal, boolean leftHorizontal) {
        if (rightHorizontal && (jointId == HumanoidSkinWeightResolver.THIGH_RIGHT
                || jointId == HumanoidSkinWeightResolver.LEG_RIGHT)) {
            return true;
        }
        return leftHorizontal && (jointId == HumanoidSkinWeightResolver.THIGH_LEFT
                || jointId == HumanoidSkinWeightResolver.LEG_LEFT);
    }

    private static SkeletonVec3 require(Map<HumanoidJoint, SkeletonVec3> positions, HumanoidJoint joint) {
        SkeletonVec3 v = positions.get(joint);
        if (v == null) {
            throw new IllegalArgumentException("Missing joint " + joint);
        }
        return v;
    }
}
