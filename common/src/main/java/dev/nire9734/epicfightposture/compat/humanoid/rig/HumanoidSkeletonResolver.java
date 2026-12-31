package dev.nire9734.epicfightposture.compat.humanoid.rig;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.HumanoidBindRefiner;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidTopology;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointOrigin;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigQuality;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Completes and validates a semantic humanoid analysis into the canonical EFPI
 * humanoid skeleton.
 *
 * <p>The resolver intentionally does not know Gecko, Lionfish, Citadel, or Epic
 * Fight classes. Analyzers provide confidently identified anchor joints; this
 * class synthesizes safe interior joints and rejects structurally ambiguous rigs.</p>
 */
public final class HumanoidSkeletonResolver {
    private static final float EPSILON = 1.0E-5F;
    private static final float MIN_RECOVERABLE_LIMB_SPAN = EPSILON * 4.0F;
    private static final float VIRTUAL_CONFIDENCE_FACTOR = 0.85F;
    private static final float GEOMETRY_RECOVERY_CONFIDENCE = 0.72F;
    private static final float ASYMMETRY_THRESHOLD = 0.20F;
    /**
     * Conservative uprightness guard: in an upright humanoid rig the shoulder
     * pivots sit strictly above the hip pivots (all 23 observed vanilla/Cataclysm
     * humanoids measure 0.21–0.53; horizontal quadruped/raptor false positives
     * such as frog/modern_remnant measure <= 0.00).
     */
    private static final float MIN_SHOULDER_ABOVE_HIP_RATIO = 0.05F;

    public static HumanoidSkeletonDescriptor resolve(
            SourceRigSnapshot snapshot,
            HumanoidSemanticAnalysis analysis) {
        EnumMap<HumanoidJoint, SemanticJointCandidate> resolved = new EnumMap<>(HumanoidJoint.class);
        resolved.putAll(analysis.candidates());

        validateSourceReferences(snapshot, resolved);
        recoverCollapsedSourceJoints(snapshot, resolved);
        completeVirtualJoints(resolved);
        repairCollapsedInteriorJoints(resolved);
        recoverInvertedTorsoAxis(resolved);

        List<HumanoidJoint> missing = HumanoidTopology.ORDER.stream()
                .filter(joint -> !resolved.containsKey(joint))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(
                    "Humanoid analysis is missing required anchors/joints: " + missing);
        }

        validateTopology(resolved, snapshot.bounds());

        EnumMap<HumanoidJoint, JointDescriptor> joints = new EnumMap<>(HumanoidJoint.class);
        for (HumanoidJoint joint : HumanoidTopology.ORDER) {
            SemanticJointCandidate candidate = resolved.get(joint);
            joints.put(joint, new JointDescriptor(
                    joint,
                    candidate.bindModelPosition(),
                    candidate.origin(),
                    candidate.confidence()
            ));
        }

        RigQuality quality = deriveQuality(snapshot, resolved);
        return new HumanoidSkeletonDescriptor(snapshot.key(), joints, snapshot.bounds(), quality);
    }

    private static void validateSourceReferences(
            SourceRigSnapshot snapshot,
            Map<HumanoidJoint, SemanticJointCandidate> candidates) {
        Map<String, HumanoidJoint> directOwners = new HashMap<>();

        for (SemanticJointCandidate candidate : candidates.values()) {
            candidate.sourceNodeId().ifPresent(sourceId -> {
                snapshot.node(sourceId);
                if (candidate.origin() == JointOrigin.SOURCE) {
                    HumanoidJoint previous = directOwners.putIfAbsent(sourceId, candidate.joint());
                    if (previous != null && previous != candidate.joint()) {
                        throw new IllegalArgumentException(
                                "Source node " + sourceId + " is directly assigned to both "
                                        + previous + " and " + candidate.joint());
                    }
                }
            });
        }
    }

    /**
     * Some exported rigs expose semantically named helper bones whose pivots are
     * intentionally shared with a parent joint. Recover only the collapsed
     * canonical position from shared bind geometry while keeping semantic source
     * ownership intact for skin weighting.
     */
    private static void recoverCollapsedSourceJoints(
            SourceRigSnapshot snapshot,
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints) {
        recoverCollapsedHead(snapshot, joints);
        recoverCollapsedTorso(snapshot, joints);
        recoverCollapsedTerminal(snapshot, joints, HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.WRIST_LEFT);
        recoverCollapsedTerminal(snapshot, joints, HumanoidJoint.SHOULDER_RIGHT, HumanoidJoint.WRIST_RIGHT);
        recoverCollapsedTerminal(snapshot, joints, HumanoidJoint.HIP_LEFT, HumanoidJoint.ANKLE_LEFT);
        recoverCollapsedTerminal(snapshot, joints, HumanoidJoint.HIP_RIGHT, HumanoidJoint.ANKLE_RIGHT);
    }

    private static void recoverCollapsedHead(
            SourceRigSnapshot snapshot,
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints) {
        SemanticJointCandidate chest = joints.get(HumanoidJoint.CHEST);
        SemanticJointCandidate head = joints.get(HumanoidJoint.HEAD);
        if (chest == null || head == null
                || chest.bindModelPosition().distanceTo(head.bindModelPosition()) > EPSILON
                || head.sourceNodeId().isEmpty()) {
            return;
        }

        String sourceId = head.sourceNodeId().orElseThrow();
        Optional<BodyBounds> bounds = HumanoidGeometryInference.subtreeBounds(snapshot, sourceId);
        if (bounds.isEmpty()) {
            return;
        }

        BodyBounds headBounds = bounds.orElseThrow();
        SkeletonVec3 sourcePivot = head.bindModelPosition();
        float recoveredY = (headBounds.min().y() + headBounds.max().y()) * 0.5F;
        if (recoveredY <= chest.bindModelPosition().y() + EPSILON) {
            recoveredY = headBounds.max().y();
        }
        if (recoveredY <= chest.bindModelPosition().y() + EPSILON) {
            return;
        }

        joints.put(HumanoidJoint.HEAD, new SemanticJointCandidate(
                HumanoidJoint.HEAD,
                new SkeletonVec3(sourcePivot.x(), recoveredY, sourcePivot.z()),
                Optional.of(sourceId),
                JointOrigin.INFERRED_FROM_GEOMETRY,
                Math.min(head.confidence(), GEOMETRY_RECOVERY_CONFIDENCE)
        ));
    }

    private static void recoverCollapsedTorso(
            SourceRigSnapshot snapshot,
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints) {
        SemanticJointCandidate chest = joints.get(HumanoidJoint.CHEST);
        SemanticJointCandidate leftHip = joints.get(HumanoidJoint.HIP_LEFT);
        SemanticJointCandidate rightHip = joints.get(HumanoidJoint.HIP_RIGHT);
        if (chest == null || leftHip == null || rightHip == null || chest.sourceNodeId().isEmpty()) {
            return;
        }

        SkeletonVec3 inferredRoot = SkeletonVec3.lerp(
                leftHip.bindModelPosition(),
                rightHip.bindModelPosition(),
                0.5F
        );
        if (chest.bindModelPosition().distanceTo(inferredRoot) > EPSILON) {
            return;
        }

        String sourceId = chest.sourceNodeId().orElseThrow();
        Optional<BodyBounds> bounds = HumanoidGeometryInference.ownOrSubtreeBounds(snapshot, sourceId);
        if (bounds.isEmpty()) {
            return;
        }

        BodyBounds torsoBounds = bounds.orElseThrow();
        SkeletonVec3 sourcePivot = chest.bindModelPosition();
        float recoveredY = (torsoBounds.min().y() + torsoBounds.max().y()) * 0.5F;
        if (recoveredY <= inferredRoot.y() + EPSILON) {
            recoveredY = torsoBounds.max().y();
        }

        SemanticJointCandidate head = joints.get(HumanoidJoint.HEAD);
        if (head != null && recoveredY >= head.bindModelPosition().y() - EPSILON) {
            recoveredY = (inferredRoot.y() + head.bindModelPosition().y()) * 0.5F;
        }
        if (recoveredY <= inferredRoot.y() + EPSILON) {
            return;
        }

        joints.put(HumanoidJoint.CHEST, new SemanticJointCandidate(
                HumanoidJoint.CHEST,
                new SkeletonVec3(sourcePivot.x(), recoveredY, sourcePivot.z()),
                Optional.of(sourceId),
                JointOrigin.INFERRED_FROM_GEOMETRY,
                Math.min(chest.confidence(), GEOMETRY_RECOVERY_CONFIDENCE)
        ));
    }

    private static void recoverCollapsedTerminal(
            SourceRigSnapshot snapshot,
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints,
            HumanoidJoint proximalJoint,
            HumanoidJoint terminalJoint) {
        SemanticJointCandidate proximal = joints.get(proximalJoint);
        SemanticJointCandidate terminal = joints.get(terminalJoint);
        if (proximal == null || terminal == null
                || proximal.bindModelPosition().distanceTo(terminal.bindModelPosition()) > MIN_RECOVERABLE_LIMB_SPAN) {
            return;
        }

        SkeletonVec3 anchor = proximal.bindModelPosition();
        SkeletonVec3 recovered = terminal.sourceNodeId()
                .flatMap(sourceId -> HumanoidGeometryInference.inferDistalCenter(snapshot, sourceId, anchor))
                .orElse(anchor);

        if (recovered.distanceTo(anchor) <= MIN_RECOVERABLE_LIMB_SPAN) {
            recovered = proximal.sourceNodeId()
                    .flatMap(sourceId -> HumanoidGeometryInference.inferDistalCenter(snapshot, sourceId, anchor))
                    .orElse(anchor);
        }

        if (recovered.distanceTo(anchor) <= MIN_RECOVERABLE_LIMB_SPAN) {
            return;
        }

        Optional<String> recoveredSource = terminal.sourceNodeId().isPresent()
                ? terminal.sourceNodeId()
                : proximal.sourceNodeId();
        joints.put(terminalJoint, new SemanticJointCandidate(
                terminalJoint,
                recovered,
                recoveredSource,
                JointOrigin.INFERRED_FROM_GEOMETRY,
                Math.min(terminal.confidence(), GEOMETRY_RECOVERY_CONFIDENCE)
        ));
    }

    private static void completeVirtualJoints(
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints) {
        inferBetween(joints, HumanoidJoint.ROOT, HumanoidJoint.HIP_LEFT, HumanoidJoint.HIP_RIGHT, 0.5F);
        inferBetween(joints, HumanoidJoint.CHEST, HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.SHOULDER_RIGHT, 0.5F);
        inferBetween(joints, HumanoidJoint.SPINE, HumanoidJoint.ROOT, HumanoidJoint.CHEST, 0.5F);
        inferBetween(joints, HumanoidJoint.NECK, HumanoidJoint.CHEST, HumanoidJoint.HEAD, 0.5F);
        inferBetween(joints, HumanoidJoint.ELBOW_LEFT,
                HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.WRIST_LEFT, 0.5F);
        inferBetween(joints, HumanoidJoint.ELBOW_RIGHT,
                HumanoidJoint.SHOULDER_RIGHT, HumanoidJoint.WRIST_RIGHT, 0.5F);
        inferBetween(joints, HumanoidJoint.KNEE_LEFT,
                HumanoidJoint.HIP_LEFT, HumanoidJoint.ANKLE_LEFT, 0.5F);
        inferBetween(joints, HumanoidJoint.KNEE_RIGHT,
                HumanoidJoint.HIP_RIGHT, HumanoidJoint.ANKLE_RIGHT, 0.5F);
    }

    private static void repairCollapsedInteriorJoints(
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints) {
        repairCollapsedInterior(joints,
                HumanoidJoint.ELBOW_LEFT, HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.WRIST_LEFT);
        repairCollapsedInterior(joints,
                HumanoidJoint.ELBOW_RIGHT, HumanoidJoint.SHOULDER_RIGHT, HumanoidJoint.WRIST_RIGHT);
        repairCollapsedInterior(joints,
                HumanoidJoint.KNEE_LEFT, HumanoidJoint.HIP_LEFT, HumanoidJoint.ANKLE_LEFT);
        repairCollapsedInterior(joints,
                HumanoidJoint.KNEE_RIGHT, HumanoidJoint.HIP_RIGHT, HumanoidJoint.ANKLE_RIGHT);
    }

    private static void repairCollapsedInterior(
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints,
            HumanoidJoint interiorJoint,
            HumanoidJoint proximalJoint,
            HumanoidJoint terminalJoint) {
        SemanticJointCandidate interior = joints.get(interiorJoint);
        SemanticJointCandidate proximal = joints.get(proximalJoint);
        SemanticJointCandidate terminal = joints.get(terminalJoint);
        if (interior == null || proximal == null || terminal == null) {
            return;
        }

        SkeletonVec3 proximalPosition = proximal.bindModelPosition();
        SkeletonVec3 terminalPosition = terminal.bindModelPosition();
        if (proximalPosition.distanceTo(terminalPosition) <= EPSILON * 2.0F) {
            return;
        }

        SkeletonVec3 interiorPosition = interior.bindModelPosition();
        if (interiorPosition.distanceTo(proximalPosition) > EPSILON
                && interiorPosition.distanceTo(terminalPosition) > EPSILON) {
            return;
        }

        float confidence = Math.min(proximal.confidence(), terminal.confidence())
                * VIRTUAL_CONFIDENCE_FACTOR;
        joints.put(interiorJoint, SemanticJointCandidate.virtual(
                interiorJoint,
                SkeletonVec3.lerp(proximalPosition, terminalPosition, 0.5F),
                confidence
        ));
    }

    /**
     * Recovers upright CHEST/SPINE pivots when an authored humanoid rig reports
     * CHEST.y <= ROOT.y while both HEAD and the shoulder midpoint sit strictly
     * above ROOT.y (zero Mob IDs; shared by ModelPart, Lionfish, and GeckoLib).
     */
    private static void recoverInvertedTorsoAxis(
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints) {
        HumanoidJoint[] required = {
                HumanoidJoint.ROOT, HumanoidJoint.SPINE, HumanoidJoint.CHEST,
                HumanoidJoint.HEAD, HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.SHOULDER_RIGHT
        };
        EnumMap<HumanoidJoint, SkeletonVec3> positions = new EnumMap<>(HumanoidJoint.class);
        for (HumanoidJoint j : required) {
            SemanticJointCandidate c = joints.get(j);
            if (c == null) return;
            positions.put(j, c.bindModelPosition());
        }
        HumanoidBindRefiner.TorsoCorrection correction =
                HumanoidBindRefiner.correctInvertedTorsoAxis(positions);
        if (!correction.corrected()) {
            return;
        }
        for (HumanoidJoint target : new HumanoidJoint[]{HumanoidJoint.SPINE, HumanoidJoint.CHEST}) {
            SemanticJointCandidate prev = joints.get(target);
            SkeletonVec3 recovered = correction.positions().get(target);
            if (prev == null || recovered == null) continue;
            joints.put(target, new SemanticJointCandidate(
                    target,
                    recovered,
                    prev.sourceNodeId(),
                    prev.origin() == JointOrigin.VIRTUAL ? JointOrigin.VIRTUAL : JointOrigin.INFERRED_FROM_GEOMETRY,
                    Math.min(prev.confidence(), GEOMETRY_RECOVERY_CONFIDENCE)
            ));
        }
    }

    private static void inferBetween(
            EnumMap<HumanoidJoint, SemanticJointCandidate> joints,
            HumanoidJoint target,
            HumanoidJoint first,
            HumanoidJoint second,
            float alpha) {
        if (joints.containsKey(target)) {
            return;
        }
        SemanticJointCandidate a = joints.get(first);
        SemanticJointCandidate b = joints.get(second);
        if (a == null || b == null) {
            return;
        }

        float confidence = Math.min(a.confidence(), b.confidence()) * VIRTUAL_CONFIDENCE_FACTOR;
        joints.put(target, SemanticJointCandidate.virtual(
                target,
                SkeletonVec3.lerp(a.bindModelPosition(), b.bindModelPosition(), alpha),
                confidence
        ));
    }

    private static void validateTopology(
            Map<HumanoidJoint, SemanticJointCandidate> joints,
            BodyBounds bounds) {
        EnumMap<HumanoidJoint, SkeletonVec3> positions = new EnumMap<>(HumanoidJoint.class);
        for (Map.Entry<HumanoidJoint, SemanticJointCandidate> entry : joints.entrySet()) {
            positions.put(entry.getKey(), entry.getValue().bindModelPosition());
        }
        try {
            validateCanonicalPositions(positions, bounds.height());
        } catch (IllegalArgumentException detail) {
            throw new IllegalArgumentException(detail.getMessage(), detail);
        }
    }

    /**
     * Shared topology validation for both resolved local rigs and synced
     * 17-joint canonical bind-model positions received on a dedicated server.
     */
    public static void validateCanonicalPositions(
            Map<HumanoidJoint, SkeletonVec3> positions,
            float boundsHeight) {
        SkeletonVec3 root = requirePosition(positions, HumanoidJoint.ROOT);
        SkeletonVec3 head = requirePosition(positions, HumanoidJoint.HEAD);
        if (head.y() <= root.y() + EPSILON) {
            throw new IllegalArgumentException("Humanoid head must be above the pelvis/root in EFPI model space");
        }

        float avgShoulderY = 0.5F * (
                requirePosition(positions, HumanoidJoint.SHOULDER_LEFT).y()
                + requirePosition(positions, HumanoidJoint.SHOULDER_RIGHT).y());
        float avgHipY = 0.5F * (
                requirePosition(positions, HumanoidJoint.HIP_LEFT).y()
                + requirePosition(positions, HumanoidJoint.HIP_RIGHT).y());
        float minRise = Math.max(EPSILON, boundsHeight * MIN_SHOULDER_ABOVE_HIP_RATIO);
        if (avgShoulderY - avgHipY < minRise) {
            throw new IllegalArgumentException(
                    "Humanoid shoulders must sit upright above the hips (shoulderRise="
                            + (avgShoulderY - avgHipY) + ", minRequired=" + minRise + ")");
        }

        validateLeftRightPos(positions, HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.SHOULDER_RIGHT, "shoulders");
        validateLeftRightPos(positions, HumanoidJoint.HIP_LEFT, HumanoidJoint.HIP_RIGHT, "hips");

        requireSegmentPos(positions, HumanoidJoint.ROOT, HumanoidJoint.CHEST);
        requireSegmentPos(positions, HumanoidJoint.CHEST, HumanoidJoint.HEAD);
        requireSegmentPos(positions, HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.ELBOW_LEFT);
        requireSegmentPos(positions, HumanoidJoint.ELBOW_LEFT, HumanoidJoint.WRIST_LEFT);
        requireSegmentPos(positions, HumanoidJoint.SHOULDER_RIGHT, HumanoidJoint.ELBOW_RIGHT);
        requireSegmentPos(positions, HumanoidJoint.ELBOW_RIGHT, HumanoidJoint.WRIST_RIGHT);
        requireSegmentPos(positions, HumanoidJoint.HIP_LEFT, HumanoidJoint.KNEE_LEFT);
        requireSegmentPos(positions, HumanoidJoint.KNEE_LEFT, HumanoidJoint.ANKLE_LEFT);
        requireSegmentPos(positions, HumanoidJoint.HIP_RIGHT, HumanoidJoint.KNEE_RIGHT);
        requireSegmentPos(positions, HumanoidJoint.KNEE_RIGHT, HumanoidJoint.ANKLE_RIGHT);
    }

    private static void validateLeftRightPos(
            Map<HumanoidJoint, SkeletonVec3> positions,
            HumanoidJoint leftJoint,
            HumanoidJoint rightJoint,
            String label) {
        SkeletonVec3 left = requirePosition(positions, leftJoint);
        SkeletonVec3 right = requirePosition(positions, rightJoint);
        if (left.distanceTo(right) <= EPSILON) {
            throw new IllegalArgumentException("Humanoid " + label + " collapse to the same pivot");
        }
    }

    private static void requireSegmentPos(
            Map<HumanoidJoint, SkeletonVec3> positions,
            HumanoidJoint first,
            HumanoidJoint second) {
        SkeletonVec3 a = requirePosition(positions, first);
        SkeletonVec3 b = requirePosition(positions, second);
        if (a.distanceTo(b) <= EPSILON) {
            throw new IllegalArgumentException(
                    "Humanoid segment has zero length: " + first + " -> " + second
                            + " [" + a + " -> " + b + "]");
        }
    }

    private static SkeletonVec3 requirePosition(
            Map<HumanoidJoint, SkeletonVec3> positions,
            HumanoidJoint joint) {
        SkeletonVec3 pos = positions.get(joint);
        if (pos == null) {
            throw new IllegalArgumentException("Missing semantic joint " + joint);
        }
        return pos;
    }

    private static RigQuality deriveQuality(
            SourceRigSnapshot snapshot,
            Map<HumanoidJoint, SemanticJointCandidate> joints) {
        int source = 0;
        int inferred = 0;
        int virtual = 0;
        float confidenceSum = 0.0F;

        for (SemanticJointCandidate candidate : joints.values()) {
            confidenceSum += candidate.confidence();
            switch (candidate.origin()) {
                case SOURCE -> source++;
                case INFERRED_FROM_HIERARCHY, INFERRED_FROM_GEOMETRY -> inferred++;
                case VIRTUAL -> virtual++;
            }
        }

        float overallConfidence = joints.isEmpty() ? 0.0F : confidenceSum / joints.size();
        boolean asymmetric = isAsymmetric(joints);
        return new RigQuality(
                overallConfidence,
                source,
                inferred,
                virtual,
                asymmetric,
                snapshot.hadNonUniformBindScale()
        );
    }

    private static boolean isAsymmetric(Map<HumanoidJoint, SemanticJointCandidate> joints) {
        List<float[]> pairs = new ArrayList<>();
        pairs.add(lengthPair(joints,
                HumanoidJoint.SHOULDER_LEFT, HumanoidJoint.ELBOW_LEFT,
                HumanoidJoint.SHOULDER_RIGHT, HumanoidJoint.ELBOW_RIGHT));
        pairs.add(lengthPair(joints,
                HumanoidJoint.ELBOW_LEFT, HumanoidJoint.WRIST_LEFT,
                HumanoidJoint.ELBOW_RIGHT, HumanoidJoint.WRIST_RIGHT));
        pairs.add(lengthPair(joints,
                HumanoidJoint.HIP_LEFT, HumanoidJoint.KNEE_LEFT,
                HumanoidJoint.HIP_RIGHT, HumanoidJoint.KNEE_RIGHT));
        pairs.add(lengthPair(joints,
                HumanoidJoint.KNEE_LEFT, HumanoidJoint.ANKLE_LEFT,
                HumanoidJoint.KNEE_RIGHT, HumanoidJoint.ANKLE_RIGHT));

        for (float[] pair : pairs) {
            if (relativeDifference(pair[0], pair[1]) > ASYMMETRY_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private static float[] lengthPair(
            Map<HumanoidJoint, SemanticJointCandidate> joints,
            HumanoidJoint leftA,
            HumanoidJoint leftB,
            HumanoidJoint rightA,
            HumanoidJoint rightB) {
        return new float[] {
                position(joints, leftA).distanceTo(position(joints, leftB)),
                position(joints, rightA).distanceTo(position(joints, rightB))
        };
    }

    private static float relativeDifference(float first, float second) {
        float maximum = Math.max(first, second);
        return maximum <= EPSILON ? 0.0F : Math.abs(first - second) / maximum;
    }

    private static SkeletonVec3 position(
            Map<HumanoidJoint, SemanticJointCandidate> joints,
            HumanoidJoint joint) {
        SemanticJointCandidate candidate = joints.get(joint);
        if (candidate == null) {
            throw new IllegalArgumentException("Missing semantic joint " + joint);
        }
        return candidate.bindModelPosition();
    }

    private HumanoidSkeletonResolver() {
    }
}
