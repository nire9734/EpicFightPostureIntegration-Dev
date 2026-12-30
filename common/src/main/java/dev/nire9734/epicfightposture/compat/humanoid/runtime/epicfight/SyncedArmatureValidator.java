package dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight;

import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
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

    private SyncedArmatureValidator() {}
}
