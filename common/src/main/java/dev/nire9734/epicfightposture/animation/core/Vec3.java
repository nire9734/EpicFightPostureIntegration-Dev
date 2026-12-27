package dev.nire9734.epicfightposture.animation.core;

/** Finite immutable double-precision vector. Coordinates are not normalized by body size. */
public record Vec3(double x, double y, double z) {
    public static final Vec3 ZERO = new Vec3(0, 0, 0);
    public static final Vec3 ONE = new Vec3(1, 1, 1);

    public Vec3 {
        finite(x); finite(y); finite(z);
    }

    static double finite(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("non-finite number");
        return value;
    }

    public Vec3 add(Vec3 v) { return new Vec3(x + v.x, y + v.y, z + v.z); }
    public Vec3 subtract(Vec3 v) { return new Vec3(x - v.x, y - v.y, z - v.z); }
    public Vec3 scale(double factor) {
        finite(factor);
        return new Vec3(x * factor, y * factor, z * factor);
    }
    public double dot(Vec3 v) { return finite(x * v.x + y * v.y + z * v.z); }
    public Vec3 cross(Vec3 v) {
        return new Vec3(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x);
    }
    public double length() { return finite(Math.hypot(Math.hypot(x, y), z)); }
    public Vec3 normalized() {
        double max = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
        if (max == 0) throw new IllegalArgumentException("zero direction");
        Vec3 scaled = new Vec3(x / max, y / max, z / max);
        return scaled.scale(1 / scaled.length());
    }
}
