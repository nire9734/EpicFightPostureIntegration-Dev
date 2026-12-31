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
    /** Skeleton payload version appending renderer scale (sx, sy, sz) float32 triple. */
    public static final int FORMAT_VERSION_WITH_SCALE = 2;
    public static final int JOINT_COUNT = HumanoidTopology.ORDER.size();
    public static final int FLOAT_COUNT = JOINT_COUNT * 3;
    public static final int COORD_WIRE_BYTES = FLOAT_COUNT * Float.BYTES;
    public static final int SCALE_WIRE_BYTES = 3 * Float.BYTES;
    public static final int ENTRY_WIRE_BYTES_V3 = COORD_WIRE_BYTES + SCALE_WIRE_BYTES;

    /** Maximum per-joint Euclidean disagreement tolerated between two OP reports. */
    public static final float MATCH_EPSILON = 0.02F;

    public static final float MIN_HEIGHT = 0.2F;
    public static final float MAX_HEIGHT = 20.0F;
    public static final float MAX_ABS_COORD = 64.0F;
    public static final float MIN_RENDER_SCALE = 0.1F;
    public static final float MAX_RENDER_SCALE = 10.0F;

    /** Bounds comparing the world-scaled synced joint skeleton to the server's EntityType hitbox. */
    public static final float MIN_ENTITY_HEIGHT_RATIO = 0.45F;
    public static final float MAX_ENTITY_HEIGHT_RATIO = 1.60F;
    public static final float MIN_SPAN_TO_ENTITY_RATIO = 0.30F;
    public static final float MIN_HEAD_HEIGHT_RATIO = 0.40F;
    public static final float MAX_HEAD_HEIGHT_RATIO = 1.60F;
    public static final float MAX_MIN_Y_TO_ENTITY_RATIO = 0.50F;
    public static final float MAX_HORIZONTAL_TO_SIZE_RATIO = 3.0F;

    private final float[] coords;
    private final float renderScaleX;
    private final float renderScaleY;
    private final float renderScaleZ;
    private final String hash;

    public HumanoidJointPositions(float[] rawCoords) {
        this(rawCoords, 1.0F, 1.0F, 1.0F);
    }

    public HumanoidJointPositions(float[] rawCoords, float renderScaleX, float renderScaleY, float renderScaleZ) {
        Objects.requireNonNull(rawCoords, "rawCoords");
        if (rawCoords.length != FLOAT_COUNT) {
            throw new IllegalArgumentException(
                    "Expected " + FLOAT_COUNT + " joint coordinates, got " + rawCoords.length);
        }
        if (!Float.isFinite(renderScaleX) || !Float.isFinite(renderScaleY) || !Float.isFinite(renderScaleZ)) {
            throw new IllegalArgumentException("Non-finite render scale: ("
                    + renderScaleX + ", " + renderScaleY + ", " + renderScaleZ + ")");
        }
        this.coords = new float[FLOAT_COUNT];
        for (int i = 0; i < FLOAT_COUNT; i++) {
            float v = rawCoords[i];
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("Non-finite joint coordinate at index " + i);
            }
            this.coords[i] = v == 0.0F ? 0.0F : v;
        }
        this.renderScaleX = renderScaleX == 0.0F ? 0.0F : renderScaleX;
        this.renderScaleY = renderScaleY == 0.0F ? 0.0F : renderScaleY;
        this.renderScaleZ = renderScaleZ == 0.0F ? 0.0F : renderScaleZ;
        this.hash = computeHash(this.coords);
    }

    public float renderScaleX() { return renderScaleX; }
    public float renderScaleY() { return renderScaleY; }
    public float renderScaleZ() { return renderScaleZ; }

    public HumanoidJointPositions withRenderScale(float scaleX, float scaleY, float scaleZ) {
        return new HumanoidJointPositions(this.coords, scaleX, scaleY, scaleZ);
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
        if (!isValidRenderScale(renderScaleX)
                || !isValidRenderScale(renderScaleY)
                || !isValidRenderScale(renderScaleZ)) {
            return "render scale out of bounds: (" + renderScaleX + ", " + renderScaleY + ", " + renderScaleZ + ")";
        }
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
        float rawHeight = bounds.height();
        float scaledHeight = rawHeight * renderScaleY;
        if (scaledHeight < MIN_HEIGHT || scaledHeight > MAX_HEIGHT) {
            return "scaled skeleton height " + scaledHeight + " (raw=" + rawHeight
                    + ", scaleY=" + renderScaleY + ") out of bounds";
        }
        // FIX.4 (Plan B): Compare model-origin maximum pivot height and head pivot height
        // to the hitbox height so legless/floating humanoids (whose ankle pivots do not sit
        // at y=0) are not falsely rejected, while keeping strict span, upper/lower offset,
        // and horizontal sanity bounds.
        float rawTopY = bounds.max().y();
        float scaledTopY = rawTopY * renderScaleY;
        float topRatio = scaledTopY / entityHeight;
        if (topRatio < MIN_ENTITY_HEIGHT_RATIO || topRatio > MAX_ENTITY_HEIGHT_RATIO) {
            return "skeleton top pivot y=" + rawTopY + " (scaleY=" + renderScaleY
                    + ", scaled=" + scaledTopY + ") inconsistent with entity height " + entityHeight
                    + " (ratio=" + topRatio + ")";
        }
        float spanRatio = scaledHeight / entityHeight;
        if (spanRatio < MIN_SPAN_TO_ENTITY_RATIO || spanRatio > MAX_ENTITY_HEIGHT_RATIO) {
            return "skeleton height " + rawHeight + " (scaleY=" + renderScaleY
                    + ", scaled=" + scaledHeight + ") inconsistent with entity height " + entityHeight
                    + " (spanRatio=" + spanRatio + ")";
        }
        float rawHeadY = position(HumanoidJoint.HEAD).y();
        float scaledHeadY = rawHeadY * renderScaleY;
        float headRatio = scaledHeadY / entityHeight;
        if (headRatio < MIN_HEAD_HEIGHT_RATIO || headRatio > MAX_HEAD_HEIGHT_RATIO) {
            return "head pivot y=" + rawHeadY + " (scaleY=" + renderScaleY
                    + ", scaled=" + scaledHeadY + ") inconsistent with entity height " + entityHeight
                    + " (ratio=" + headRatio + ")";
        }
        float scaledMinY = bounds.min().y() * renderScaleY;
        float minAllowedY = -Math.max(1.0F, entityHeight * 0.5F);
        float maxAllowedMinY = Math.max(0.50F, entityHeight * MAX_MIN_Y_TO_ENTITY_RATIO);
        if (scaledMinY < minAllowedY || scaledMinY > maxAllowedMinY) {
            return "skeleton minY " + bounds.min().y() + " (scaleY=" + renderScaleY
                    + ", scaled=" + scaledMinY + ") inconsistent with entity height " + entityHeight;
        }
        float maxHoriz = Math.max(bounds.width() * renderScaleX, bounds.depth() * renderScaleZ);
        float maxAllowedHoriz = Math.max(entityWidth, entityHeight) * MAX_HORIZONTAL_TO_SIZE_RATIO;
        if (maxHoriz > maxAllowedHoriz) {
            return "skeleton horizontal span " + maxHoriz + " exceeds entity bound " + maxAllowedHoriz;
        }
        return null;
    }

    public static boolean isValidRenderScale(float s) {
        return Float.isFinite(s) && s >= MIN_RENDER_SCALE && s <= MAX_RENDER_SCALE;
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
        max = Math.max(max, Math.abs(renderScaleX - other.renderScaleX));
        max = Math.max(max, Math.abs(renderScaleY - other.renderScaleY));
        max = Math.max(max, Math.abs(renderScaleZ - other.renderScaleZ));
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
        return Float.compare(renderScaleX, other.renderScaleX) == 0
                && Float.compare(renderScaleY, other.renderScaleY) == 0
                && Float.compare(renderScaleZ, other.renderScaleZ) == 0
                && Arrays.equals(coords, other.coords);
    }

    @Override
    public int hashCode() {
        int result = Arrays.hashCode(coords);
        result = 31 * result + Float.hashCode(renderScaleX);
        result = 31 * result + Float.hashCode(renderScaleY);
        result = 31 * result + Float.hashCode(renderScaleZ);
        return result;
    }

    @Override
    public String toString() {
        return "HumanoidJointPositions[hash=" + hash + ", height=" + bounds().height()
                + ", scale=(" + renderScaleX + "," + renderScaleY + "," + renderScaleZ + ")]";
    }
}
