package dev.nire9734.epicfightposture.compat.humanoid;

import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidTopology;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HumanoidJointPositionsTest {
    /** Builds a realistic upright humanoid scaled by heightFactor (1.0 == ~1.8m player). */
    static HumanoidJointPositions upright(float heightFactor) {
        float[] coords = new float[HumanoidJointPositions.FLOAT_COUNT];
        put(coords, HumanoidJoint.ROOT, 0.0f, 0.90f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.SPINE, 0.0f, 1.05f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.CHEST, 0.0f, 1.25f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.NECK, 0.0f, 1.38f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.HEAD, 0.0f, 1.48f * heightFactor, 0.0f);

        put(coords, HumanoidJoint.SHOULDER_LEFT, -0.28f * heightFactor, 1.28f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.ELBOW_LEFT, -0.32f * heightFactor, 1.00f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.WRIST_LEFT, -0.34f * heightFactor, 0.72f * heightFactor, 0.0f);

        put(coords, HumanoidJoint.SHOULDER_RIGHT, 0.28f * heightFactor, 1.28f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.ELBOW_RIGHT, 0.32f * heightFactor, 1.00f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.WRIST_RIGHT, 0.34f * heightFactor, 0.72f * heightFactor, 0.0f);

        put(coords, HumanoidJoint.HIP_LEFT, -0.14f * heightFactor, 0.85f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.KNEE_LEFT, -0.14f * heightFactor, 0.45f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.ANKLE_LEFT, -0.14f * heightFactor, 0.05f * heightFactor, 0.0f);

        put(coords, HumanoidJoint.HIP_RIGHT, 0.14f * heightFactor, 0.85f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.KNEE_RIGHT, 0.14f * heightFactor, 0.45f * heightFactor, 0.0f);
        put(coords, HumanoidJoint.ANKLE_RIGHT, 0.14f * heightFactor, 0.05f * heightFactor, 0.0f);
        return new HumanoidJointPositions(coords);
    }

    private static void put(float[] coords, HumanoidJoint joint, float x, float y, float z) {
        int base = HumanoidTopology.ORDER.indexOf(joint) * 3;
        coords[base] = x;
        coords[base + 1] = y;
        coords[base + 2] = z;
    }

    @Test
    void roundTripsDescriptorAndNormalizesNegativeZero() {
        HumanoidJointPositions base = upright(2.2f);
        float[] withNegZero = base.toFloatArray();
        withNegZero[0] = -0.0f;
        HumanoidJointPositions normalized = new HumanoidJointPositions(withNegZero);

        assertEquals(base, normalized);
        assertEquals(base.canonicalHash(), normalized.canonicalHash());
        assertEquals(16, base.canonicalHash().length());

        HumanoidSkeletonDescriptor descriptor = base.toDescriptor(new SkeletonKey("test:giant", "sync"));
        HumanoidJointPositions roundTripped = HumanoidJointPositions.fromDescriptor(descriptor);
        assertEquals(base, roundTripped);
        assertEquals(base.canonicalHash(), roundTripped.canonicalHash());
    }

    @Test
    void rejectsMalformedOrNonFiniteCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> new HumanoidJointPositions(new float[10]));
        float[] nan = upright(1.0f).toFloatArray();
        nan[5] = Float.NaN;
        assertThrows(IllegalArgumentException.class, () -> new HumanoidJointPositions(nan));
        float[] inf = upright(1.0f).toFloatArray();
        inf[12] = Float.POSITIVE_INFINITY;
        assertThrows(IllegalArgumentException.class, () -> new HumanoidJointPositions(inf));
    }

    @Test
    void validatesTopologyAndEntityDimensions() {
        HumanoidJointPositions player = upright(1.0f);
        assertNull(player.validateForEntity(0.6f, 1.8f));
        // Spoofed 1.8m player skeleton for a 4.0m boss must be rejected.
        assertNotNull(player.validateForEntity(2.5f, 4.0f));

        HumanoidJointPositions boss = upright(2.22f);
        assertNull(boss.validateForEntity(2.5f, 4.0f));
        // Spoofed giant skeleton for a 1.8m mob must be rejected.
        assertNotNull(boss.validateForEntity(0.6f, 1.8f));

        // Zero or NaN dimensions must fail closed.
        assertNotNull(player.validateForEntity(0.0f, 1.8f));
        assertNotNull(player.validateForEntity(0.6f, Float.NaN));

        // Inverted head below root must fail topology validation.
        float[] inverted = player.toFloatArray();
        put(inverted, HumanoidJoint.HEAD, 0.0f, 0.2f, 0.0f);
        assertNotNull(new HumanoidJointPositions(inverted).validateStructure());

        // Collapsed left/right shoulders must fail topology validation.
        float[] collapsed = player.toFloatArray();
        put(collapsed, HumanoidJoint.SHOULDER_LEFT, 0.0f, 1.28f, 0.0f);
        put(collapsed, HumanoidJoint.SHOULDER_RIGHT, 0.0f, 1.28f, 0.0f);
        assertNotNull(new HumanoidJointPositions(collapsed).validateStructure());
    }

    @Test
    void detectsMatchAndConflictAgainstEpsilon() {
        HumanoidJointPositions a = upright(1.0f);
        float[] near = a.toFloatArray();
        near[3] += 0.01f;
        assertTrue(a.matches(new HumanoidJointPositions(near), HumanoidJointPositions.MATCH_EPSILON));

        float[] far = a.toFloatArray();
        far[3] += 0.05f;
        assertFalse(a.matches(new HumanoidJointPositions(far), HumanoidJointPositions.MATCH_EPSILON));

        // Render scale disagreement MUST be detected by equals() and matches().
        HumanoidJointPositions scaledA = a.withRenderScale(1.75f, 1.75f, 1.75f);
        HumanoidJointPositions scaledB = a.withRenderScale(1.0f, 1.0f, 1.0f);
        assertNotEquals(scaledA, scaledB);
        assertFalse(scaledA.matches(scaledB, HumanoidJointPositions.MATCH_EPSILON));
    }

    @Test
    void validatesWorldScaledProportionsWithoutRelaxingRatioThresholds() {
        // Real Coral Golem proportions: unscaled pivot height 0.99332047, renderer scale 1.75, entity height 2.7.
        // upright(h) has pivot span (1.48 - 0.05) * h = 1.43 * h.
        float heightFactor = 0.99332047f / 1.43f;
        HumanoidJointPositions unscaled = upright(heightFactor);
        assertEquals(0.99332047f, unscaled.bounds().height(), 1e-4f);
        // Unscaled ratio = 0.3679 < 0.45 -> rejected as expected (threshold NOT relaxed!).
        assertNotNull(unscaled.validateForEntity(1.5f, 2.7f));

        // With actual renderer scale 1.75x: scaled height = 1.7383, ratio = 0.6438 -> accepted!
        HumanoidJointPositions scaled = unscaled.withRenderScale(1.75f, 1.75f, 1.75f);
        assertNull(scaled.validateForEntity(1.5f, 2.7f));
        // Unscaled canonical hash is unchanged so ArmatureFactory & client contract stay aligned.
        assertEquals(unscaled.canonicalHash(), scaled.canonicalHash());

        // Out-of-bounds or tampered render scale must fail closed.
        assertNotNull(unscaled.withRenderScale(0.05f, 0.05f, 0.05f).validateStructure());
        assertNotNull(unscaled.withRenderScale(20.0f, 20.0f, 20.0f).validateStructure());
        assertThrows(IllegalArgumentException.class, () -> unscaled.withRenderScale(Float.NaN, 1.0f, 1.0f));
        // Spoofed scale inflating player height beyond hitbox ratio must still be rejected.
        assertNotNull(upright(1.0f).withRenderScale(3.0f, 3.0f, 3.0f).validateForEntity(0.6f, 1.8f));
    }

    @Test
    void acceptsLeglessFloatingProportionsWhileRejectingShiftedCompressedOrInvertedSkeletons() {
        // Real legless/floating humanoid proportions (Ignis-like): pivot span 1.3738556,
        // top/head pivot ~2.62 (model origin at feet), entity hitbox 2.25 x 3.5, scale 1.0.
        float span = 1.3738556f;
        float lift = 1.25f;
        float[] floatingCoords = upright(span / 1.43f).toFloatArray();
        for (int i = 0; i < HumanoidJointPositions.JOINT_COUNT; i++) {
            floatingCoords[i * 3 + 1] += lift;
        }
        HumanoidJointPositions floating = new HumanoidJointPositions(floatingCoords);
        assertEquals(span, floating.bounds().height(), 1e-4f);
        assertNull(floating.validateForEntity(2.25f, 3.5f));

        // Extreme compression (e.g. 0.45m tall pancake lifted into 3.5m hitbox) -> REJECTED!
        float[] compressed = upright(0.45f / 1.43f).toFloatArray();
        for (int i = 0; i < HumanoidJointPositions.JOINT_COUNT; i++) {
            compressed[i * 3 + 1] += 2.0f;
        }
        assertNotNull(new HumanoidJointPositions(compressed).validateForEntity(2.25f, 3.5f));

        // Abnormal upward translation (minY > 0.50 * entityHeight) -> REJECTED!
        float[] shiftedUp = upright(1.40f / 1.43f).toFloatArray();
        for (int i = 0; i < HumanoidJointPositions.JOINT_COUNT; i++) {
            shiftedUp[i * 3 + 1] += 1.90f;
        }
        assertNotNull(new HumanoidJointPositions(shiftedUp).validateForEntity(2.25f, 3.5f));

        // Abnormal downward translation (minY < -max(1.0, 0.5 * entityHeight)) -> REJECTED!
        float[] shiftedDown = upright(1.40f / 1.43f).toFloatArray();
        for (int i = 0; i < HumanoidJointPositions.JOINT_COUNT; i++) {
            shiftedDown[i * 3 + 1] -= 2.10f;
        }
        assertNotNull(new HumanoidJointPositions(shiftedDown).validateForEntity(2.25f, 3.5f));

        // Giant bloat beyond 1.60 * entityHeight -> REJECTED!
        assertNotNull(upright(4.2f).validateForEntity(2.25f, 3.5f));

        // Tiny ground skeleton for tall boss (head/top < 0.45 * entityHeight) -> REJECTED!
        assertNotNull(upright(1.0f).validateForEntity(2.25f, 3.5f));

        // Inverted torso/head -> REJECTED!
        float[] inverted = floating.toFloatArray();
        put(inverted, HumanoidJoint.HEAD, 0.0f, 1.0f, 0.0f);
        assertNotNull(new HumanoidJointPositions(inverted).validateForEntity(2.25f, 3.5f));
    }
}
