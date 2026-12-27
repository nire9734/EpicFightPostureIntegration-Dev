package dev.nire9734.epicfightposture.animation.core;

import java.util.Objects;

/**
 * Source axes expressed in the canonical right-handed XYZ basis (Y up), unit in blocks,
 * and the canonical model origin in source coordinates. Axes are explicit signed cardinal
 * permutations; arbitrary bind orientations belong in the affine matrices.
 */
public record CoordinateFrame(Axis sourceX, Axis sourceY, Axis sourceZ,
                              double blocksPerUnit, Vec3 sourceOrigin) {
    public enum Axis {
        POS_X(1,0,0), NEG_X(-1,0,0), POS_Y(0,1,0), NEG_Y(0,-1,0), POS_Z(0,0,1), NEG_Z(0,0,-1);
        private final Vec3 vector;
        Axis(double x,double y,double z) { vector=new Vec3(x,y,z); }
        public Vec3 vector() { return vector; }
    }
    public static final CoordinateFrame CANONICAL=new CoordinateFrame(Axis.POS_X,Axis.POS_Y,Axis.POS_Z,1,Vec3.ZERO);
    public CoordinateFrame {
        Objects.requireNonNull(sourceX); Objects.requireNonNull(sourceY); Objects.requireNonNull(sourceZ);
        Objects.requireNonNull(sourceOrigin);
        Vec3.finite(blocksPerUnit);
        if (blocksPerUnit<=0 || !Double.isFinite(1/blocksPerUnit))
            throw new IllegalArgumentException("invalid unit");
        if (sourceX.vector.dot(sourceY.vector)!=0 || sourceX.vector.dot(sourceZ.vector)!=0
                || sourceY.vector.dot(sourceZ.vector)!=0) throw new IllegalArgumentException("axes must be independent");
    }
    public boolean reversesHandedness() { return sourceX.vector.cross(sourceY.vector).dot(sourceZ.vector)<0; }
    public AffineTransform basis() {
        return AffineTransform.fromColumns(sourceX.vector.scale(blocksPerUnit),sourceY.vector.scale(blocksPerUnit),
                sourceZ.vector.scale(blocksPerUnit),Vec3.ZERO);
    }
    public Vec3 toCanonicalPoint(Vec3 source) { return basis().transformDirection(source.subtract(sourceOrigin)); }
    public Vec3 fromCanonicalPoint(Vec3 canonical) { return basis().inverse().transformDirection(canonical).add(sourceOrigin); }
    /** Change the basis of a local transform, without reapplying model origin. */
    public AffineTransform toCanonicalLocal(AffineTransform local) {
        AffineTransform b=basis();
        return b.multiply(local).multiply(b.inverse());
    }
    /** For model/global bind, including each root: origin translation is applied exactly once. */
    public AffineTransform toCanonicalModel(AffineTransform model) {
        return AffineTransform.translation(basis().transformDirection(sourceOrigin).scale(-1))
                .multiply(toCanonicalLocal(model));
    }
}
