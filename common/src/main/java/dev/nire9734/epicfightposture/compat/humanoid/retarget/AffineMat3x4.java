package dev.nire9734.epicfightposture.compat.humanoid.retarget;

import java.util.Objects;

/**
 * Pure Java 17 double-precision 3x4 affine transform with polar rotation
 * extraction. Used by the BIND/RETARGET quality contract so RETARGET can
 * strip small float32 stretch/shear while rejecting singular, reflected, or
 * non-finite motion matrices.
 */
public final class AffineMat3x4 {
    public static final AffineMat3x4 IDENTITY = new AffineMat3x4(
            1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 1, 0
    );

    private static final double NUMERIC_EPS = 1.0E-10;
    private static final double POLAR_CONVERGENCE = 1.0E-14;
    private static final int MAX_POLAR_ITERS = 16;

    // Row-major 3x4: [m00 m01 m02 m03, m10 m11 m12 m13, m20 m21 m22 m23]
    private final double m00, m01, m02, m03;
    private final double m10, m11, m12, m13;
    private final double m20, m21, m22, m23;

    public AffineMat3x4(
            double m00, double m01, double m02, double m03,
            double m10, double m11, double m12, double m13,
            double m20, double m21, double m22, double m23) {
        this.m00 = requireFinite(m00); this.m01 = requireFinite(m01);
        this.m02 = requireFinite(m02); this.m03 = requireFinite(m03);
        this.m10 = requireFinite(m10); this.m11 = requireFinite(m11);
        this.m12 = requireFinite(m12); this.m13 = requireFinite(m13);
        this.m20 = requireFinite(m20); this.m21 = requireFinite(m21);
        this.m22 = requireFinite(m22); this.m23 = requireFinite(m23);
    }

    public static AffineMat3x4 fromColumns(
            double xx, double xy, double xz,
            double yx, double yy, double yz,
            double zx, double zy, double zz,
            double tx, double ty, double tz) {
        return new AffineMat3x4(
                xx, yx, zx, tx,
                xy, yy, zy, ty,
                xz, yz, zz, tz
        );
    }

    public static AffineMat3x4 translation(double tx, double ty, double tz) {
        return new AffineMat3x4(1, 0, 0, tx, 0, 1, 0, ty, 0, 0, 1, tz);
    }

    public static AffineMat3x4 fromArray(double[] m) {
        Objects.requireNonNull(m, "m");
        if (m.length != 12) {
            throw new IllegalArgumentException("Expected 12 row-major entries, got " + m.length);
        }
        return new AffineMat3x4(
                m[0], m[1], m[2], m[3],
                m[4], m[5], m[6], m[7],
                m[8], m[9], m[10], m[11]
        );
    }

    public double[] toArray() {
        return new double[]{m00, m01, m02, m03, m10, m11, m12, m13, m20, m21, m22, m23};
    }

    public double m00() { return m00; } public double m01() { return m01; } public double m02() { return m02; } public double m03() { return m03; }
    public double m10() { return m10; } public double m11() { return m11; } public double m12() { return m12; } public double m13() { return m13; }
    public double m20() { return m20; } public double m21() { return m21; } public double m22() { return m22; } public double m23() { return m23; }

    public double tx() { return m03; }
    public double ty() { return m13; }
    public double tz() { return m23; }

    public AffineMat3x4 linearOnly() {
        return new AffineMat3x4(m00, m01, m02, 0, m10, m11, m12, 0, m20, m21, m22, 0);
    }

    public AffineMat3x4 multiply(AffineMat3x4 b) {
        Objects.requireNonNull(b, "b");
        return new AffineMat3x4(
                m00 * b.m00 + m01 * b.m10 + m02 * b.m20,
                m00 * b.m01 + m01 * b.m11 + m02 * b.m21,
                m00 * b.m02 + m01 * b.m12 + m02 * b.m22,
                m00 * b.m03 + m01 * b.m13 + m02 * b.m23 + m03,
                m10 * b.m00 + m11 * b.m10 + m12 * b.m20,
                m10 * b.m01 + m11 * b.m11 + m12 * b.m21,
                m10 * b.m02 + m11 * b.m12 + m12 * b.m22,
                m10 * b.m03 + m11 * b.m13 + m12 * b.m23 + m13,
                m20 * b.m00 + m21 * b.m10 + m22 * b.m20,
                m20 * b.m01 + m21 * b.m11 + m22 * b.m21,
                m20 * b.m02 + m21 * b.m12 + m22 * b.m22,
                m20 * b.m03 + m21 * b.m13 + m22 * b.m23 + m23
        );
    }

    public AffineMat3x4 withTranslation(double tx, double ty, double tz) {
        return new AffineMat3x4(m00, m01, m02, tx, m10, m11, m12, ty, m20, m21, m22, tz);
    }

    public double[] transformPoint(double x, double y, double z) {
        return new double[]{
                m00 * x + m01 * y + m02 * z + m03,
                m10 * x + m11 * y + m12 * z + m13,
                m20 * x + m21 * y + m22 * z + m23
        };
    }

    public double determinant3x3() {
        return m00 * (m11 * m22 - m12 * m21)
                - m01 * (m10 * m22 - m12 * m20)
                + m02 * (m10 * m21 - m11 * m20);
    }

    public AffineMat3x4 inverse() {
        double c00 = m11 * m22 - m12 * m21;
        double c01 = m12 * m20 - m10 * m22;
        double c02 = m10 * m21 - m11 * m20;
        double det = m00 * c00 + m01 * c01 + m02 * c02;
        if (!Double.isFinite(det) || Math.abs(det) <= 1.0E-15) {
            throw new IllegalArgumentException("Singular affine matrix (det=" + det + ")");
        }
        double inv = 1.0 / det;
        double r00 = c00 * inv;
        double r01 = (m02 * m21 - m01 * m22) * inv;
        double r02 = (m01 * m12 - m02 * m11) * inv;
        double r10 = c01 * inv;
        double r11 = (m00 * m22 - m02 * m20) * inv;
        double r12 = (m02 * m10 - m00 * m12) * inv;
        double r20 = c02 * inv;
        double r21 = (m01 * m20 - m00 * m21) * inv;
        double r22 = (m00 * m11 - m01 * m10) * inv;
        return new AffineMat3x4(
                r00, r01, r02, -(r00 * m03 + r01 * m13 + r02 * m23),
                r10, r11, r12, -(r10 * m03 + r11 * m13 + r12 * m23),
                r20, r21, r22, -(r20 * m03 + r21 * m13 + r22 * m23)
        );
    }

    public AffineMat3x4 transposeLinear() {
        return new AffineMat3x4(
                m00, m10, m20, 0,
                m01, m11, m21, 0,
                m02, m12, m22, 0
        );
    }

    public double linearFrobeniusDistance(AffineMat3x4 other) {
        double d00 = m00 - other.m00, d01 = m01 - other.m01, d02 = m02 - other.m02;
        double d10 = m10 - other.m10, d11 = m11 - other.m11, d12 = m12 - other.m12;
        double d20 = m20 - other.m20, d21 = m21 - other.m21, d22 = m22 - other.m22;
        return Math.sqrt(d00 * d00 + d01 * d01 + d02 * d02
                + d10 * d10 + d11 * d11 + d12 * d12
                + d20 * d20 + d21 * d21 + d22 * d22);
    }

    public double rotationAngleRadians(AffineMat3x4 other) {
        double trace = (m00 * other.m00 + m10 * other.m10 + m20 * other.m20)
                + (m01 * other.m01 + m11 * other.m11 + m21 * other.m21)
                + (m02 * other.m02 + m12 * other.m12 + m22 * other.m22);
        double cos = Math.max(-1.0, Math.min(1.0, (trace - 1.0) * 0.5));
        return Math.acos(cos);
    }

    /**
     * Extracts the nearest proper rotation via Higham polar iteration
     * (selective port of legacy 4.0.0 AffineBindMotion.factor).
     * Rejects singular or reflected matrices (det <= 0).
     */
    public PolarFactor factorPolar() {
        AffineMat3x4 m = linearOnly();
        double det = m.determinant3x3();
        if (!Double.isFinite(det) || !(det > 1.0E-15)) {
            throw new IllegalArgumentException("Reflected or singular basis (det=" + det + ")");
        }
        double cxLen = len(m.m00, m.m10, m.m20);
        double cyLen = len(m.m01, m.m11, m.m21);
        double czLen = len(m.m02, m.m12, m.m22);
        double approxScale = (cxLen + cyLen + czLen) / 3.0;
        if (!(approxScale > 1.0E-15)) {
            throw new IllegalArgumentException("Degenerate linear scale");
        }
        AffineMat3x4 q = scaleLinear(m, 1.0 / approxScale);
        for (int i = 0; i < MAX_POLAR_ITERS; i++) {
            AffineMat3x4 invT = q.inverse().transposeLinear();
            AffineMat3x4 next = new AffineMat3x4(
                    0.5 * (q.m00 + invT.m00), 0.5 * (q.m01 + invT.m01), 0.5 * (q.m02 + invT.m02), 0,
                    0.5 * (q.m10 + invT.m10), 0.5 * (q.m11 + invT.m11), 0.5 * (q.m12 + invT.m12), 0,
                    0.5 * (q.m20 + invT.m20), 0.5 * (q.m21 + invT.m21), 0.5 * (q.m22 + invT.m22), 0
            );
            double diff = q.linearFrobeniusDistance(next);
            q = next;
            if (diff < POLAR_CONVERGENCE) {
                break;
            }
        }
        if (!(q.determinant3x3() > 0.0)) {
            throw new IllegalArgumentException("Polar iteration yielded improper rotation");
        }
        AffineMat3x4 rem = q.transposeLinear().multiply(m);
        double meanScale = (rem.m00 + rem.m11 + rem.m22) / 3.0;
        if (!(meanScale > 0.0) || !Double.isFinite(meanScale)) {
            throw new IllegalArgumentException("Non-positive polar residual scale: " + meanScale);
        }
        double distortion = scaleLinear(rem, 1.0 / meanScale).linearFrobeniusDistance(IDENTITY);
        double reconstruction = q.multiply(rem).linearFrobeniusDistance(m) / meanScale;
        if (reconstruction > NUMERIC_EPS) {
            throw new IllegalArgumentException("Polar reconstruction failed: " + reconstruction);
        }
        return new PolarFactor(q, meanScale, distortion, reconstruction);
    }

    private static AffineMat3x4 scaleLinear(AffineMat3x4 m, double k) {
        return new AffineMat3x4(
                m.m00 * k, m.m01 * k, m.m02 * k, 0,
                m.m10 * k, m.m11 * k, m.m12 * k, 0,
                m.m20 * k, m.m21 * k, m.m22 * k, 0
        );
    }

    private static double len(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double requireFinite(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Non-finite matrix entry: " + value);
        }
        return value;
    }

    public record PolarFactor(
            AffineMat3x4 rotation,
            double meanScale,
            double distortion,
            double reconstructionError
    ) {
        public PolarFactor {
            Objects.requireNonNull(rotation, "rotation");
        }
    }
}
