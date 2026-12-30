package dev.nire9734.epicfightposture.compat.humanoid;

import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSkeletonResolver;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidTopology;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointOrigin;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigQuality;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

/**
 * Compact, loader-independent snapshot of the 17 canonical {@link HumanoidJoint}
 * bind-model pivot positions in {@link HumanoidTopology#ORDER}.
 *
 * <p>Only canonical (x, y, z) float32 triples (204 wire bytes) cross the
 * authenticated discovery channel. Matrices, weights, meshes, and arbitrary
 * joint identifiers are never accepted; the dedicated server validates all
 * positions against topology and real EntityType dimensions before constructing
 * its own runtime {@code HumanoidArmature}.</p>
 */
public final class HumanoidJointPositions {
    public static final int FORMAT_VERSION = 1;
    public static final int JOINT_COUNT = HumanoidTopology.ORDER.size();
    public static final int FLOAT_COUNT = JOINT_COUNT * 3;
    public static final int COORD_WIRE_BYTES = FLOAT_COUNT * Float.BYTES;

    /** Maximum per-joint Euclidean disagreement tolerated between two OP reports. */
    public static final float MATCH_EPSILON = 0.02F;

    public static final float MIN_HEIGHT = 0.2F;
    public static final float MAX_HEIGHT = 20.0F;
    public static final float MAX_ABS_COORD = 64.0F;

    /** Bounds comparing the synced joint skeleton to the server's EntityType hitbox. */
    public static final float MIN_ENTITY_HEIGHT_RATIO = 0.45F;
    public static final float MAX_ENTITY_HEIGHT_RATIO = 1.60F;
    public static final float MIN_HEAD_HEIGHT_RATIO = 0.40F;
    public static final float MAX_HEAD_HEIGHT_RATIO = 1.60F;
    public static final float MAX_HORIZONTAL_TO_SIZE_RATIO = 3.0F;

    private final float[] coords;
    private final String hash;

    public HumanoidJointPositions(float[] rawCoords) {
        Objects.requireNonNull(rawCoords, "rawCoords");
        if (rawCoords.length != FLOAT_COUNT) {
            throw new IllegalArgumentException(
                    "Expected " + FLOAT_COUNT + " joint coordinates, got " + rawCoords.length);
        }
        this.coords = new float[FLOAT_COUNT];
        for (int i = 0; i < FLOAT_COUNT; i++) {
            float v = rawCoords[i];
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("Non-finite joint coordinate at index " + i);
            }
            this.coords[i] = v == 0.0F ? 0.0F : v;
        }
        this.hash = computeHash(this.coords);
    }

    public static HumanoidJointPositions fromDescriptor(HumanoidSkeletonDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        float[] values = new float[FLOAT_COUNT];
        for (int i = 0; i < JOINT_COUNT; i++) {
            SkeletonVec3 pos = descriptor.bindModelPosition(HumanoidTopology.ORDER.get(i));
            int base = i * 3;
            values[base] = pos.x();
            values[base + 1] = pos.y();
            values[base + 2] = pos.z();
        }
        return new HumanoidJointPositions(values);
    }

    public SkeletonVec3 position(HumanoidJoint joint) {
        int index = HumanoidTopology.ORDER.indexOf(Objects.requireNonNull(joint, "joint"));
        if (index < 0) {
            throw new IllegalArgumentException("Unknown humanoid joint: " + joint);
        }
        int base = index * 3;
        return new SkeletonVec3(coords[base], coords[base + 1], coords[base + 2]);
    }

    public float[] toFloatArray() {
        return coords.clone();
    }

    public Map<HumanoidJoint, SkeletonVec3> toPositionMap() {
        EnumMap<HumanoidJoint, SkeletonVec3> map = new EnumMap<>(HumanoidJoint.class);
        for (int i = 0; i < JOINT_COUNT; i++) {
            int base = i * 3;
            map.put(HumanoidTopology.ORDER.get(i),
                    new SkeletonVec3(coords[base], coords[base + 1], coords[base + 2]));
        }
        return map;
    }

    public BodyBounds bounds() {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < JOINT_COUNT; i++) {
            int base = i * 3;
            float x = coords[base], y = coords[base + 1], z = coords[base + 2];
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (z < minZ) minZ = z;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
            if (z > maxZ) maxZ = z;
        }
        return new BodyBounds(new SkeletonVec3(minX, minY, minZ), new SkeletonVec3(maxX, maxY, maxZ));
    }

    /**
     * Validates standalone coordinate bounds and canonical humanoid topology.
     * Returns {@code null} when valid, or a short rejection reason otherwise.
     */
    public String validateStructure() {
        for (int i = 0; i < FLOAT_COUNT; i++) {
            float v = coords[i];
            if (!Float.isFinite(v) || Math.abs(v) > MAX_ABS_COORD) {
                return "coordinate out of bounds at index " + i + ": " + v;
            }
        }
        BodyBounds bounds = bounds();
        float height = bounds.height();
        if (!Float.isFinite(height) || height < MIN_HEIGHT || height > MAX_HEIGHT) {
            return "skeleton height out of bounds: " + height;
        }
        if (bounds.min().y() < -2.0F || bounds.max().y() > 24.0F) {
            return "skeleton vertical range out of bounds: [" + bounds.min().y() + ", " + bounds.max().y() + "]";
        }
        if (bounds.width() > MAX_HEIGHT * 2.0F || bounds.depth() > MAX_HEIGHT * 2.0F) {
            return "skeleton horizontal span out of bounds: (" + bounds.width() + ", " + bounds.depth() + ")";
        }
        try {
            HumanoidSkeletonResolver.validateCanonicalPositions(toPositionMap(), height);
        } catch (IllegalArgumentException invalid) {
            return "invalid topology: " + invalid.getMessage();
        }
        return null;
    }

    /**
     * Validates structure AND consistency against the dedicated server's real
     * {@code EntityType} dimensions. Never trusts OP permission alone.
     */
    public String validateForEntity(float entityWidth, float entityHeight) {
        if (!Float.isFinite(entityWidth) || !Float.isFinite(entityHeight)
                || entityWidth <= 0.0F || entityHeight <= 0.0F) {
            return "invalid entity dimensions: " + entityWidth + "x" + entityHeight;
        }
        String structural = validateStructure();
        if (structural != null) {
            return structural;
        }
        BodyBounds bounds = bounds();
        float skelHeight = bounds.height();
        float heightRatio = skelHeight / entityHeight;
        if (heightRatio < MIN_ENTITY_HEIGHT_RATIO || heightRatio > MAX_ENTITY_HEIGHT_RATIO) {
            return "skeleton height " + skelHeight + " inconsistent with entity height " + entityHeight
                    + " (ratio=" + heightRatio + ")";
        }
        float headY = position(HumanoidJoint.HEAD).y();
        float headRatio = headY / entityHeight;
        if (headRatio < MIN_HEAD_HEIGHT_RATIO || headRatio > MAX_HEAD_HEIGHT_RATIO) {
            return "head pivot y=" + headY + " inconsistent with entity height " + entityHeight
                    + " (ratio=" + headRatio + ")";
        }
        float minAllowedY = -Math.max(1.0F, entityHeight * 0.5F);
        float maxAllowedMinY = Math.max(0.75F, entityHeight * 0.75F);
        if (bounds.min().y() < minAllowedY || bounds.min().y() > maxAllowedMinY) {
            return "skeleton minY " + bounds.min().y() + " inconsistent with entity height " + entityHeight;
        }
        float maxHoriz = Math.max(bounds.width(), bounds.depth());
        float maxAllowedHoriz = Math.max(entityWidth, entityHeight) * MAX_HORIZONTAL_TO_SIZE_RATIO;
        if (maxHoriz > maxAllowedHoriz) {
            return "skeleton horizontal span " + maxHoriz + " exceeds entity bound " + maxAllowedHoriz;
        }
        return null;
    }

    /** Reconstructs a validated descriptor suitable for {@code HumanoidArmatureFactory}. */
    public HumanoidSkeletonDescriptor toDescriptor(SkeletonKey key) {
        Objects.requireNonNull(key, "key");
        String error = validateStructure();
        if (error != null) {
            throw new IllegalArgumentException("Invalid synced humanoid joint positions: " + error);
        }
        BodyBounds bounds = bounds();
        EnumMap<HumanoidJoint, JointDescriptor> joints = new EnumMap<>(HumanoidJoint.class);
        for (int i = 0; i < JOINT_COUNT; i++) {
            HumanoidJoint joint = HumanoidTopology.ORDER.get(i);
            int base = i * 3;
            joints.put(joint, new JointDescriptor(
                    joint,
                    new SkeletonVec3(coords[base], coords[base + 1], coords[base + 2]),
                    JointOrigin.SOURCE,
                    1.0F
            ));
        }
        RigQuality quality = new RigQuality(1.0F, JOINT_COUNT, 0, 0, false, false);
        return new HumanoidSkeletonDescriptor(key, joints, bounds, quality);
    }

    public boolean matches(HumanoidJointPositions other, float epsilon) {
        return other != null && maxJointDelta(other) <= epsilon;
    }

    public float maxJointDelta(HumanoidJointPositions other) {
        if (other == null) {
            return Float.POSITIVE_INFINITY;
        }
        float max = 0.0F;
        for (int i = 0; i < JOINT_COUNT; i++) {
            int base = i * 3;
            float dx = coords[base] - other.coords[base];
            float dy = coords[base + 1] - other.coords[base + 1];
            float dz = coords[base + 2] - other.coords[base + 2];
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > max) {
                max = dist;
            }
        }
        return max;
    }

    /** Deterministic 16-hex-char SHA-256 digest of the canonical 51 IEEE-754 float32 coordinates. */
    public String canonicalHash() {
        return hash;
    }

    private static String computeHash(float[] values) {
        ByteBuffer buffer = ByteBuffer.allocate(COORD_WIRE_BYTES).order(ByteOrder.BIG_ENDIAN);
        for (float v : values) {
            buffer.putFloat(v);
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] digest = sha.digest(buffer.array());
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof HumanoidJointPositions other)) return false;
        return Arrays.equals(coords, other.coords);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(coords);
    }

    @Override
    public String toString() {
        return "HumanoidJointPositions[hash=" + hash + ", height=" + bounds().height() + "]";
    }
}
