package dev.nire9734.epicfightposture.animation.core;

/** Unit quaternion (x,y,z,w), active right-handed rotation; q and -q represent the same rotation. */
public record Quaternion(double x, double y, double z, double w) {
    public static final Quaternion IDENTITY = new Quaternion(0, 0, 0, 1);

    public Quaternion {
        Vec3.finite(x); Vec3.finite(y); Vec3.finite(z); Vec3.finite(w);
        double max = Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.max(Math.abs(z), Math.abs(w)));
        if (max == 0) throw new IllegalArgumentException("zero quaternion");
        x /= max; y /= max; z /= max; w /= max;
        double length = Math.sqrt(x*x + y*y + z*z + w*w);
        x /= length; y /= length; z /= length; w /= length;
    }

    public static Quaternion axisAngle(Vec3 axis, double radians) {
        Vec3.finite(radians);
        Vec3 n = axis.normalized();
        double s = Math.sin(radians / 2);
        return new Quaternion(n.x()*s, n.y()*s, n.z()*s, Math.cos(radians / 2));
    }

    /** Composition: apply right, then this. */
    public Quaternion multiply(Quaternion right) {
        return new Quaternion(
                w*right.x + x*right.w + y*right.z - z*right.y,
                w*right.y - x*right.z + y*right.w + z*right.x,
                w*right.z + x*right.y - y*right.x + z*right.w,
                w*right.w - x*right.x - y*right.y - z*right.z);
    }

    public Quaternion inverse() { return new Quaternion(-x, -y, -z, w); }

    public Vec3 rotate(Vec3 v) { return rotationMatrix().transformDirection(v); }

    public AffineTransform rotationMatrix() {
        return new AffineTransform(
                1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w), 0,
                2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w), 0,
                2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y), 0);
    }

    /** Input is a verified proper orthonormal basis, with columns x/y/z. */
    static Quaternion fromBasis(Vec3 a, Vec3 b, Vec3 c) {
        double trace = a.x() + b.y() + c.z();
        if (trace > 0) {
            double s = 2 * Math.sqrt(1 + trace);
            return new Quaternion((b.z()-c.y())/s, (c.x()-a.z())/s, (a.y()-b.x())/s, s/4);
        }
        if (a.x() >= b.y() && a.x() >= c.z()) {
            double s = 2 * Math.sqrt(1 + a.x() - b.y() - c.z());
            return new Quaternion(s/4, (a.y()+b.x())/s, (a.z()+c.x())/s, (b.z()-c.y())/s);
        }
        if (b.y() >= c.z()) {
            double s = 2 * Math.sqrt(1 + b.y() - a.x() - c.z());
            return new Quaternion((a.y()+b.x())/s, s/4, (b.z()+c.y())/s, (c.x()-a.z())/s);
        }
        double s = 2 * Math.sqrt(1 + c.z() - a.x() - b.y());
        return new Quaternion((a.z()+c.x())/s, (b.z()+c.y())/s, s/4, (a.y()-b.x())/s);
    }
}
