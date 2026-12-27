package dev.nire9734.epicfightposture.animation.core;

import java.util.Objects;

/** Absolute local T * R * S transform; signed nonzero scales are retained. */
public record Trs(Vec3 translation, Quaternion rotation, Vec3 scale) {
    public static final Trs IDENTITY = new Trs(Vec3.ZERO, Quaternion.IDENTITY, Vec3.ONE);
    private static final double BASIS_TOLERANCE = 1e-10;

    public Trs {
        Objects.requireNonNull(translation); Objects.requireNonNull(rotation); Objects.requireNonNull(scale);
        if (scale.x()==0 || scale.y()==0 || scale.z()==0) throw new IllegalArgumentException("zero TRS scale");
    }

    public AffineTransform matrix() {
        AffineTransform r=rotation.rotationMatrix();
        return AffineTransform.fromColumns(r.columnX().scale(scale.x()), r.columnY().scale(scale.y()),
                r.columnZ().scale(scale.z()),translation);
    }

    /** Decompose only a representable no-shear matrix. Reflections use a negative X scale;
     * sign allocation is not unique, but the reconstructed transform must agree. */
    public static Trs fromMatrix(AffineTransform m) {
        m.inverse(); // Also reject numerically unresolvable transforms.
        Vec3 x=m.columnX(), y=m.columnY(), z=m.columnZ();
        double sx=x.length(), sy=y.length(), sz=z.length();
        Vec3 a=x.normalized(), b=y.normalized(), c=z.normalized();
        if (Math.abs(a.dot(b))>BASIS_TOLERANCE || Math.abs(a.dot(c))>BASIS_TOLERANCE
                || Math.abs(b.dot(c))>BASIS_TOLERANCE)
            throw new IllegalArgumentException("shear cannot be represented as TRS");
        double handedness=a.cross(b).dot(c);
        if (Math.abs(Math.abs(handedness)-1)>BASIS_TOLERANCE)
            throw new IllegalArgumentException("unresolved rotation basis");
        if (handedness<0) { sx=-sx; a=a.scale(-1); }
        return new Trs(m.translation(),Quaternion.fromBasis(a,b,c),new Vec3(sx,sy,sz));
    }
}
