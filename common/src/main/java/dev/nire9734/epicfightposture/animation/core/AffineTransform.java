package dev.nire9734.epicfightposture.animation.core;

/**
 * Immutable affine matrix: row-major storage, column-vector application,
 * implicit last row (0,0,0,1). No projective matrices or mutable arrays.
 * Finite shear/reflection is representable; TRS decomposition is a separate operation.
 */
public record AffineTransform(double m00, double m01, double m02, double tx,
                              double m10, double m11, double m12, double ty,
                              double m20, double m21, double m22, double tz) {
    public static final AffineTransform IDENTITY = new AffineTransform(1,0,0,0, 0,1,0,0, 0,0,1,0);
    // Relative pivot limit (scaled partial pivoting), not a body-size or quality cutoff.
    private static final double MIN_RELATIVE_PIVOT = 1e-12;
    private static final double INVERSE_RESIDUAL_LIMIT = 1e-8;

    public AffineTransform {
        for (double n : new double[]{m00,m01,m02,tx,m10,m11,m12,ty,m20,m21,m22,tz}) Vec3.finite(n);
    }
    public static AffineTransform translation(Vec3 t) {
        return fromColumns(new Vec3(1,0,0), new Vec3(0,1,0), new Vec3(0,0,1), t);
    }
    public static AffineTransform fromColumns(Vec3 x, Vec3 y, Vec3 z, Vec3 t) {
        return new AffineTransform(x.x(),y.x(),z.x(),t.x(), x.y(),y.y(),z.y(),t.y(), x.z(),y.z(),z.z(),t.z());
    }
    public Vec3 columnX() { return new Vec3(m00,m10,m20); }
    public Vec3 columnY() { return new Vec3(m01,m11,m21); }
    public Vec3 columnZ() { return new Vec3(m02,m12,m22); }
    public Vec3 translation() { return new Vec3(tx,ty,tz); }
    public Vec3 transformDirection(Vec3 v) {
        return new Vec3(m00*v.x()+m01*v.y()+m02*v.z(),
                m10*v.x()+m11*v.y()+m12*v.z(), m20*v.x()+m21*v.y()+m22*v.z());
    }
    public Vec3 transformPoint(Vec3 v) { return transformDirection(v).add(translation()); }

    /** Apply right first, then this: modelChild = modelParent.multiply(localChild). */
    public AffineTransform multiply(AffineTransform right) {
        return fromColumns(transformDirection(right.columnX()), transformDirection(right.columnY()),
                transformDirection(right.columnZ()), transformPoint(right.translation()));
    }

    /** Fail closed on singular, numerically unresolved or non-finitely representable inverses. */
    public AffineTransform inverse() {
        double[][] a = {{m00,m01,m02,1,0,0},{m10,m11,m12,0,1,0},{m20,m21,m22,0,0,1}};
        double[] scales = new double[3];
        for (int i=0;i<3;i++) {
            scales[i] = Math.max(Math.abs(a[i][0]), Math.max(Math.abs(a[i][1]),Math.abs(a[i][2])));
            if (scales[i] == 0) throw new IllegalArgumentException("singular affine transform");
        }
        for (int c=0;c<3;c++) {
            int pivot = c;
            for (int r=c+1;r<3;r++)
                if (Math.abs(a[r][c])/scales[r] > Math.abs(a[pivot][c])/scales[pivot]) pivot=r;
            if (Math.abs(a[pivot][c])/scales[pivot] <= MIN_RELATIVE_PIVOT)
                throw new IllegalArgumentException("singular or unresolved affine transform");
            double[] row=a[c]; a[c]=a[pivot]; a[pivot]=row;
            double scale=scales[c]; scales[c]=scales[pivot]; scales[pivot]=scale;
            double divisor=a[c][c];
            for(int j=0;j<6;j++) a[c][j]=Vec3.finite(a[c][j]/divisor);
            for(int r=0;r<3;r++) if(r!=c) {
                double factor=a[r][c];
                for(int j=0;j<6;j++) a[r][j]=Vec3.finite(a[r][j]-factor*a[c][j]);
            }
        }
        AffineTransform linear=new AffineTransform(a[0][3],a[0][4],a[0][5],0,
                a[1][3],a[1][4],a[1][5],0,a[2][3],a[2][4],a[2][5],0);
        AffineTransform originalLinear=fromColumns(columnX(),columnY(),columnZ(),Vec3.ZERO);
        requireIdentity(originalLinear.multiply(linear));
        requireIdentity(linear.multiply(originalLinear));
        return fromColumns(linear.columnX(),linear.columnY(),linear.columnZ(),
                linear.transformDirection(translation()).scale(-1));
    }

    private static void requireIdentity(AffineTransform m) {
        if (Math.abs(m.m00-1)>INVERSE_RESIDUAL_LIMIT || Math.abs(m.m11-1)>INVERSE_RESIDUAL_LIMIT
                || Math.abs(m.m22-1)>INVERSE_RESIDUAL_LIMIT || Math.abs(m.m01)>INVERSE_RESIDUAL_LIMIT
                || Math.abs(m.m02)>INVERSE_RESIDUAL_LIMIT || Math.abs(m.m10)>INVERSE_RESIDUAL_LIMIT
                || Math.abs(m.m12)>INVERSE_RESIDUAL_LIMIT || Math.abs(m.m20)>INVERSE_RESIDUAL_LIMIT
                || Math.abs(m.m21)>INVERSE_RESIDUAL_LIMIT)
            throw new IllegalArgumentException("affine inverse residual exceeds numeric tolerance");
    }

    /** Normal uses inverse-transpose, not the position matrix; output is normalized. */
    public Vec3 transformNormal(Vec3 normal) {
        AffineTransform i=inverse();
        return new Vec3(i.columnX().dot(normal),i.columnY().dot(normal),i.columnZ().dot(normal)).normalized();
    }
}
