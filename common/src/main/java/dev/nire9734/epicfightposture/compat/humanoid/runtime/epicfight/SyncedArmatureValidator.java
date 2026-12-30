package dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight;

import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Server-side builder and structural verifier for synced runtime
 * {@link HumanoidArmature} instances constructed from validated
 * {@link HumanoidJointPositions}.
 */
public final class SyncedArmatureValidator {
    private static final float MIN_ABS_DET = 1.0E-6F;

    public record BuildResult(
            AssetAccessor<HumanoidArmature> accessor,
            HumanoidArmature armature,
            String hash,
            String error) {
        public boolean valid() {
            return error == null && accessor != null && armature != null;
        }

        static BuildResult rejected(String reason) {
            return new BuildResult(null, null, null, reason);
        }
    }

    public static BuildResult buildAndValidate(
            ResourceLocation entityId,
            HumanoidJointPositions positions,
            HumanoidArmature canonical) {
        if (entityId == null || positions == null || canonical == null) {
            return BuildResult.rejected("missing armature build input");
        }
        String structural = positions.validateStructure();
        if (structural != null) {
            return BuildResult.rejected(structural);
        }
        try {
            SkeletonKey key = new SkeletonKey(entityId.toString(), "synced:" + positions.canonicalHash());
            HumanoidSkeletonDescriptor descriptor = positions.toDescriptor(key);
            ResourceLocation runtimeId = ResourceLocation.tryParse(
                    "epicfight_posture_integration:runtime_armature/synced/"
                            + entityId.getNamespace() + "/" + entityId.getPath()
            );
            if (runtimeId == null) {
                return BuildResult.rejected("invalid runtime armature id for " + entityId);
            }
            HumanoidArmature built = HumanoidArmatureFactory.create(
                    runtimeId.toString(),
                    descriptor,
                    canonical
            );
            String armError = validateArmature(built, canonical);
            if (armError != null) {
                return BuildResult.rejected(armError);
            }
            AssetAccessor<HumanoidArmature> accessor = HumanoidArmatureFactory.accessor(runtimeId, built);
            return new BuildResult(accessor, built, positions.canonicalHash(), null);
        } catch (RuntimeException | LinkageError failure) {
            return BuildResult.rejected("armature build failed: " + failure.getClass().getSimpleName()
                    + (failure.getMessage() == null ? "" : " (" + failure.getMessage() + ")"));
        }
    }

    public static String validateArmature(HumanoidArmature built, HumanoidArmature canonical) {
        if (built == null || built.rootJoint == null) {
            return "built armature or root joint is null";
        }
        int expected = canonical.getJointNumber();
        if (built.getJointNumber() != expected || expected <= 0) {
            return "joint count mismatch: built=" + built.getJointNumber() + " expected=" + expected;
        }
        Set<Joint> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Integer> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        String treeError = validateNode(built, built.rootJoint, canonical.rootJoint, visited, ids, names, expected);
        if (treeError != null) {
            return treeError;
        }
        if (ids.size() != expected) {
            return "visited joint count mismatch: " + ids.size() + " vs " + expected;
        }
        return null;
    }

    private static String validateNode(
            HumanoidArmature armature,
            Joint joint,
            Joint expected,
            Set<Joint> visited,
            Set<Integer> ids,
            Set<String> names,
            int maxCount) {
        if (joint == null || expected == null) {
            return "null joint in hierarchy";
        }
        if (!visited.add(joint)) {
            return "cycle or shared joint: " + joint.getName();
        }
        if (joint.getId() != expected.getId() || !Objects.equals(joint.getName(), expected.getName())) {
            return "hierarchy mismatch at " + expected.getName() + " (got " + joint.getName() + ")";
        }
        if (joint.getId() < 0 || joint.getId() >= maxCount
                || !ids.add(joint.getId()) || !names.add(joint.getName())) {
            return "invalid or duplicate joint id/name: " + joint.getName();
        }
        if (armature.searchJointById(joint.getId()) != joint
                || armature.searchJointByName(joint.getName()) != joint) {
            return "armature lookup mismatch for " + joint.getName();
        }
        String localErr = validateMatrix(joint.getLocalTransform(), joint.getName() + ".local");
        if (localErr != null) return localErr;
        String invErr = validateMatrix(joint.getToOrigin(), joint.getName() + ".toOrigin");
        if (invErr != null) return invErr;

        List<Joint> children = joint.getSubJoints();
        List<Joint> expectedChildren = expected.getSubJoints();
        if (children == null || expectedChildren == null || children.size() != expectedChildren.size()) {
            return "child count mismatch at " + joint.getName();
        }
        for (int i = 0; i < children.size(); i++) {
            String err = validateNode(armature, children.get(i), expectedChildren.get(i),
                    visited, ids, names, maxCount);
            if (err != null) return err;
        }
        return null;
    }

    private static String validateMatrix(OpenMatrix4f m, String label) {
        if (m == null) {
            return "null matrix " + label;
        }
        float[] vals = {
                m.m00, m.m01, m.m02, m.m03,
                m.m10, m.m11, m.m12, m.m13,
                m.m20, m.m21, m.m22, m.m23,
                m.m30, m.m31, m.m32, m.m33
        };
        for (float v : vals) {
            if (!Float.isFinite(v)) {
                return "non-finite value in " + label;
            }
        }
        float det = m.m00 * (m.m11 * m.m22 - m.m12 * m.m21)
                - m.m01 * (m.m10 * m.m22 - m.m12 * m.m20)
                + m.m02 * (m.m10 * m.m21 - m.m11 * m.m20);
        if (!Float.isFinite(det) || Math.abs(det) < MIN_ABS_DET) {
            return "singular matrix " + label + " (det=" + det + ")";
        }
        return null;
    }

    /** Structural and bind-position signature computed directly from a live patch Armature (M-27). */
    public record LiveArmatureSignature(
            int jointCount,
            String hierarchyHash,
            String positionHash,
            boolean finite) {
        public static final LiveArmatureSignature INVALID =
                new LiveArmatureSignature(0, "invalid", "invalid", false);
    }

    /** Computes a diagnostic digest directly from the actual live Armature instance. */
    public static LiveArmatureSignature describeLiveArmature(Armature armature) {
        if (armature == null || armature.rootJoint == null) {
            return LiveArmatureSignature.INVALID;
        }
        try {
            MessageDigest hierarchy = sha256();
            MessageDigest positions = sha256();
            Set<Joint> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            boolean[] finite = {true};
            int[] count = {0};
            hashLiveNode(armature.rootJoint, -1, new OpenMatrix4f(), visited, hierarchy, positions, finite, count);
            HexFormat hex = HexFormat.of();
            return new LiveArmatureSignature(
                    count[0],
                    hex.formatHex(hierarchy.digest(), 0, 8),
                    hex.formatHex(positions.digest(), 0, 8),
                    finite[0] && count[0] == armature.getJointNumber()
            );
        } catch (RuntimeException | LinkageError failure) {
            return LiveArmatureSignature.INVALID;
        }
    }

    /**
     * Checks whether two live Armatures match in joint count, hierarchy, and
     * model-space bind pivot positions within {@code tolerance} (M-29).
     */
    public static float maxBindJointDelta(Armature actualArm, Armature expectedArm) {
        if (actualArm == null || actualArm.rootJoint == null
                || expectedArm == null || expectedArm.rootJoint == null) {
            return Float.POSITIVE_INFINITY;
        }
        try {
            if (actualArm.getJointNumber() != expectedArm.getJointNumber()) {
                return Float.POSITIVE_INFINITY;
            }
            LiveArmatureSignature sigA = describeLiveArmature(actualArm);
            LiveArmatureSignature sigB = describeLiveArmature(expectedArm);
            if (!sigA.finite() || !sigB.finite() || !sigA.hierarchyHash().equals(sigB.hierarchyHash())) {
                return Float.POSITIVE_INFINITY;
            }
            Map<String, SkeletonVec3> actual = new HashMap<>();
            Map<String, SkeletonVec3> expected = new HashMap<>();
            collectBindPositions(actualArm.rootJoint, new OpenMatrix4f(),
                    Collections.newSetFromMap(new IdentityHashMap<>()), actual);
            collectBindPositions(expectedArm.rootJoint, new OpenMatrix4f(),
                    Collections.newSetFromMap(new IdentityHashMap<>()), expected);
            if (actual.size() != expected.size()) {
                return Float.POSITIVE_INFINITY;
            }
            float maxDelta = 0.0F;
            for (Map.Entry<String, SkeletonVec3> entry : expected.entrySet()) {
                float delta = jointDelta(actual, entry.getKey(), entry.getValue());
                if (delta > maxDelta) {
                    maxDelta = delta;
                }
            }
            return maxDelta;
        } catch (RuntimeException | LinkageError failure) {
            return Float.POSITIVE_INFINITY;
        }
    }

    /**
     * Checks whether a live patch's Armature model-space bind pivots actually
     * match the consensus {@link HumanoidJointPositions} within {@code tolerance}.
     */
    public static float maxBindJointDelta(Armature armature, HumanoidJointPositions expected) {
        if (armature == null || armature.rootJoint == null || expected == null) {
            return Float.POSITIVE_INFINITY;
        }
        try {
            Map<String, SkeletonVec3> actual = new HashMap<>();
            Set<Joint> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            collectBindPositions(armature.rootJoint, new OpenMatrix4f(), visited, actual);
            float maxDelta = 0.0F;
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Root", expected.position(HumanoidJoint.ROOT)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Torso", expected.position(HumanoidJoint.SPINE)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Chest", expected.position(HumanoidJoint.CHEST)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Head", expected.position(HumanoidJoint.HEAD)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Arm_R", expected.position(HumanoidJoint.SHOULDER_RIGHT)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Arm_L", expected.position(HumanoidJoint.SHOULDER_LEFT)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Thigh_R", expected.position(HumanoidJoint.HIP_RIGHT)));
            maxDelta = Math.max(maxDelta, jointDelta(actual, "Thigh_L", expected.position(HumanoidJoint.HIP_LEFT)));
            if (actual.containsKey("Hand_R")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Hand_R", expected.position(HumanoidJoint.ELBOW_RIGHT)));
            } else if (actual.containsKey("Elbow_R")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Elbow_R", expected.position(HumanoidJoint.ELBOW_RIGHT)));
            }
            if (actual.containsKey("Hand_L")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Hand_L", expected.position(HumanoidJoint.ELBOW_LEFT)));
            } else if (actual.containsKey("Elbow_L")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Elbow_L", expected.position(HumanoidJoint.ELBOW_LEFT)));
            }
            if (actual.containsKey("Leg_R")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Leg_R", expected.position(HumanoidJoint.KNEE_RIGHT)));
            } else if (actual.containsKey("Knee_R")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Knee_R", expected.position(HumanoidJoint.KNEE_RIGHT)));
            }
            if (actual.containsKey("Leg_L")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Leg_L", expected.position(HumanoidJoint.KNEE_LEFT)));
            } else if (actual.containsKey("Knee_L")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Knee_L", expected.position(HumanoidJoint.KNEE_LEFT)));
            }
            if (actual.containsKey("Tool_R")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Tool_R", expected.position(HumanoidJoint.WRIST_RIGHT)));
            }
            if (actual.containsKey("Tool_L")) {
                maxDelta = Math.max(maxDelta, jointDelta(actual, "Tool_L", expected.position(HumanoidJoint.WRIST_LEFT)));
            }
            return maxDelta;
        } catch (RuntimeException | LinkageError failure) {
            return Float.POSITIVE_INFINITY;
        }
    }

    private static void hashLiveNode(
            Joint joint,
            int parentId,
            OpenMatrix4f parentModel,
            Set<Joint> visited,
            MessageDigest hierarchy,
            MessageDigest positions,
            boolean[] finite,
            int[] count) {
        if (joint == null || !visited.add(joint)) {
            finite[0] = false;
            return;
        }
        count[0]++;
        String desc = joint.getId() + ":" + joint.getName() + ":" + parentId + ";";
        hierarchy.update(desc.getBytes(StandardCharsets.UTF_8));
        OpenMatrix4f local = joint.getLocalTransform();
        if (local == null) {
            finite[0] = false;
            return;
        }
        OpenMatrix4f model = OpenMatrix4f.mul(parentModel, local, null);
        if (!Float.isFinite(model.m30) || !Float.isFinite(model.m31) || !Float.isFinite(model.m32)) {
            finite[0] = false;
            return;
        }
        ByteBuffer buf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN);
        buf.putInt(joint.getId());
        buf.putFloat(model.m30 == 0.0F ? 0.0F : model.m30);
        buf.putFloat(model.m31 == 0.0F ? 0.0F : model.m31);
        buf.putFloat(model.m32 == 0.0F ? 0.0F : model.m32);
        positions.update(buf.array());
        List<Joint> children = joint.getSubJoints();
        if (children != null) {
            for (Joint child : children) {
                hashLiveNode(child, joint.getId(), model, visited, hierarchy, positions, finite, count);
            }
        }
    }

    private static void collectBindPositions(
            Joint joint,
            OpenMatrix4f parentModel,
            Set<Joint> visited,
            Map<String, SkeletonVec3> output) {
        if (joint == null || !visited.add(joint) || joint.getLocalTransform() == null) {
            return;
        }
        OpenMatrix4f model = OpenMatrix4f.mul(parentModel, joint.getLocalTransform(), null);
        output.put(joint.getName(), new SkeletonVec3(model.m30, model.m31, model.m32));
        List<Joint> children = joint.getSubJoints();
        if (children != null) {
            for (Joint child : children) {
                collectBindPositions(child, model, visited, output);
            }
        }
    }

    private static float jointDelta(Map<String, SkeletonVec3> actual, String name, SkeletonVec3 expected) {
        SkeletonVec3 got = actual.get(name);
        if (got == null || expected == null) {
            return Float.POSITIVE_INFINITY;
        }
        return got.distanceTo(expected);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private SyncedArmatureValidator() {}
}
