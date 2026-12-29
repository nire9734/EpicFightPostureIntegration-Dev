package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only diagnostic decomposition separating proper rotation FK from
 * diagonal scale, shear, and dynamic local translation on a local region.
 * Never relaxes AffineBindMotion budgets, never modifies inputs, and never
 * produces a runtime binding or admission certificate.
 */
public final class RegionMotionDecomposition {
    private RegionMotionDecomposition() {}
    private static final double EPS = 1e-8;
    private static final double SHEAR_TOL = 1e-10;
    private static final double TRANS_TOL = 1e-4;
    private static final double SCALE_DEV_TOL = 1e-3;
    private static final double SCALE_VERT_TOL = 2e-4;

    public enum ResidualKind {
        PURE_RIGID,
        SCALE_ONLY_SMALL,
        HELPER_TRANSLATION,
        SHEAR_OR_NONRIGID,
        PENDING
    }

    public record CarrierStats(
        String jointId,
        String parentId,
        int skinVertices,
        double maxLocalScaleDev,
        double maxAxisSpread,
        double maxShear,
        double maxLocalTranslation,
        double maxWorldScaleDev,
        double maxWorldLinearResidual,
        boolean exceedsLocalBudget,
        boolean exceedsMotionBudget,
        double maxRelativeAngleDeg
    ) {}

    public record Result(
        String state,
        String reason,
        ResidualKind dominantResidual,
        int samples,
        int carrierCount,
        int supportVertices,
        double maxLocalScaleDev,
        double maxShear,
        double maxLocalTranslation,
        double maxWorldScaleDev,
        double maxAffVsRotVertDisp,
        double maxRotationLengthDrift,
        List<CarrierStats> carriers
    ) {
        public Result {
            carriers = List.copyOf(carriers);
        }
    }

    private static double linearDistance(AffineTransform a, AffineTransform b) {
        return Math.hypot(
            Math.hypot(a.columnX().subtract(b.columnX()).length(), a.columnY().subtract(b.columnY()).length()),
            a.columnZ().subtract(b.columnZ()).length());
    }

    private static AffineTransform linearOnly(AffineTransform m) {
        return AffineTransform.fromColumns(m.columnX(), m.columnY(), m.columnZ(), Vec3.ZERO);
    }

    private static double shearOf(AffineTransform m, AffineTransform rot) {
        double sx = m.columnX().length(), sy = m.columnY().length(), sz = m.columnZ().length();
        if (!(sx > EPS && sy > EPS && sz > EPS)) return Double.NaN;
        var unit = AffineTransform.fromColumns(
            m.columnX().scale(1.0 / sx), m.columnY().scale(1.0 / sy), m.columnZ().scale(1.0 / sz), Vec3.ZERO);
        return linearDistance(unit, rot);
    }

    private static double scaleDevOf(AffineTransform m) {
        double sx = m.columnX().length(), sy = m.columnY().length(), sz = m.columnZ().length();
        return Math.max(Math.abs(sx - 1.0), Math.max(Math.abs(sy - 1.0), Math.abs(sz - 1.0)));
    }

    private static double spreadOf(AffineTransform m) {
        double sx = m.columnX().length(), sy = m.columnY().length(), sz = m.columnZ().length();
        return Math.max(Math.abs(sx - sy), Math.max(Math.abs(sy - sz), Math.abs(sx - sz)));
    }

    private static double angleDeg(AffineTransform a, AffineTransform b) {
        double trace = a.columnX().dot(b.columnX()) + a.columnY().dot(b.columnY()) + a.columnZ().dot(b.columnZ());
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, (trace - 1.0) * 0.5))));
    }

    private static Set<String> subtree(Rig rig, String root) {
        var out = new LinkedHashSet<String>();
        var q = new ArrayDeque<String>();
        q.add(root);
        while (!q.isEmpty()) {
            String j = q.removeFirst();
            out.add(j);
            q.addAll(rig.children().get(j));
        }
        return out;
    }

    public static Result analyze(
        SegmentGraph.Search search,
        SegmentGraph.Candidate candidate,
        RigMatch match,
        List<SegmentMotion.Sample> input
    ) {
        try {
            var s = search.source();
            var t = search.target();
            var samples = List.copyOf(input);
            if (search.exhausted() || !search.candidates().contains(candidate) || !s.complete() || !t.complete()
                || !s.fingerprint().equals(match.source()) || !t.fingerprint().equals(match.target())
                || !s.fingerprint().equals(SnapshotFingerprint.of(s.snapshot()))
                || !t.fingerprint().equals(SnapshotFingerprint.of(t.snapshot()))
                || candidate.source().chain().size() < 2 || samples.size() < 3 || samples.size() > 64) {
                return new Result("PENDING", "identity/graph/sample contract", ResidualKind.PENDING,
                    0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
            }
            var sm = s.snapshot().mesh().value().orElseThrow();
            var sr = sm.rig();
            String root = candidate.source().chain().get(0);
            var spOpt = sr.byId().get(root).parentId();
            if (spOpt.isEmpty()) {
                return new Result("PENDING", "no proximal parent", ResidualKind.PENDING,
                    samples.size(), 0, 0, 0, 0, 0, 0, 0, 0, List.of());
            }
            String sourceParent = spOpt.get();
            var region = subtree(sr, root);
            var support = new TreeSet<Integer>();
            var skinCount = new HashMap<String, Integer>();
            for (int i = 0; i < sm.vertices().size(); i++) {
                var infs = sm.vertices().get(i).skin().influences();
                boolean any = false;
                for (var inf : infs) {
                    if (inf.weight() > 0 && region.contains(inf.jointId())) any = true;
                }
                if (!any) continue;
                for (var inf : infs) {
                    if (inf.weight() > 0 && !region.contains(inf.jointId())) {
                        return new Result("PENDING", "mixed external support", ResidualKind.PENDING,
                            samples.size(), 0, 0, 0, 0, 0, 0, 0, 0, List.of());
                    }
                    if (inf.weight() > 0) skinCount.merge(inf.jointId(), 1, Integer::sum);
                }
                support.add(i);
            }
            var carriers = new ArrayList<String>();
            for (String j : sr.parentFirst()) {
                if (region.contains(j) && skinCount.containsKey(j)) carriers.add(j);
            }
            if (carriers.isEmpty() || support.isEmpty() || carriers.size() > 8) {
                return new Result("PENDING", "carrier/support budget", ResidualKind.PENDING,
                    samples.size(), carriers.size(), support.size(), 0, 0, 0, 0, 0, 0, List.of());
            }
            double last = Double.NEGATIVE_INFINITY;
            for (var sample : samples) {
                if (sample.pose().rig() != sr || sample.time() <= last) {
                    return new Result("PENDING", "foreign pose/time", ResidualKind.PENDING,
                        samples.size(), carriers.size(), support.size(), 0, 0, 0, 0, 0, 0, List.of());
                }
                last = sample.time();
            }

            int nc = carriers.size();
            double[] lScale = new double[nc], lSpread = new double[nc], lShear = new double[nc], lTrans = new double[nc];
            double[] wScale = new double[nc], wLin = new double[nc], maxAng = new double[nc];
            boolean[] overLocal = new boolean[nc], overMotion = new boolean[nc];
            double maxDispDiff = 0, maxLenDrift = 0;

            for (var sample : samples) {
                var pose = sample.pose();
                var srcFull = CpuSkinner.deform(sm, pose);
                var isolate = sr.modelBind().get(sourceParent).multiply(pose.model().get(sourceParent).inverse());
                var rotModel = new LinkedHashMap<String, AffineTransform>();
                AffineTransform rootRot = null;

                for (String id : sr.parentFirst()) {
                    if (!region.contains(id)) continue;
                    var mot = isolate.multiply(pose.model().get(id)).multiply(sr.inverseModelBind().get(id));
                    var mf = AffineBindMotion.factor(mot);
                    var mRot = mf.rotation().rotationMatrix();
                    if (id.equals(root)) rootRot = mRot;
                    var fullRot = mRot.multiply(sr.modelBind().get(id));
                    String par = sr.byId().get(id).parentId().orElseThrow();
                    Vec3 center = rotModel.containsKey(par)
                        ? rotModel.get(par).transformPoint(sr.byId().get(id).localBind().translation())
                        : sr.modelBind().get(id).translation();
                    var placed = AffineTransform.fromColumns(fullRot.columnX(), fullRot.columnY(), fullRot.columnZ(), center);
                    rotModel.put(id, placed);
                    if (rotModel.containsKey(par)) {
                        double bindLen = sr.modelBind().get(id).translation().subtract(sr.modelBind().get(par).translation()).length();
                        double curLen = placed.translation().subtract(rotModel.get(par).translation()).length();
                        maxLenDrift = Math.max(maxLenDrift, Math.abs(curLen - bindLen));
                    }

                    int ci = carriers.indexOf(id);
                    if (ci >= 0) {
                        var ld = sr.byId().get(id).localBind().inverse().multiply(pose.local().get(id));
                        var lf = AffineBindMotion.factor(ld);
                        var lRot = lf.rotation().rotationMatrix();
                        double ldLin = linearDistance(linearOnly(ld), lRot);
                        double mdLin = linearDistance(linearOnly(mot), mRot);
                        lScale[ci] = Math.max(lScale[ci], scaleDevOf(ld));
                        lSpread[ci] = Math.max(lSpread[ci], spreadOf(ld));
                        double sh = shearOf(ld, lRot);
                        lShear[ci] = Double.isNaN(sh) ? Double.NaN : Math.max(lShear[ci], sh);
                        lTrans[ci] = Math.max(lTrans[ci], ld.translation().length());
                        wScale[ci] = Math.max(wScale[ci], scaleDevOf(mot));
                        wLin[ci] = Math.max(wLin[ci], mdLin);
                        if (ldLin > AffineBindMotion.LOCAL_BUDGET) overLocal[ci] = true;
                        if (mdLin > AffineBindMotion.MOTION_BUDGET) overMotion[ci] = true;
                        if (rootRot != null) maxAng[ci] = Math.max(maxAng[ci], angleDeg(rootRot, mRot));
                    }
                }

                for (int vi : support) {
                    var v = sm.vertices().get(vi);
                    Vec3 affP = isolate.transformPoint(srcFull.vertices().get(vi).position());
                    Vec3 rotP = Vec3.ZERO;
                    for (var w : v.skin().influences()) {
                        if (w.weight() <= 0) continue;
                        var m = rotModel.get(w.jointId()).multiply(sr.inverseModelBind().get(w.jointId()));
                        rotP = rotP.add(m.transformPoint(v.position()).scale(w.weight()));
                    }
                    maxDispDiff = Math.max(maxDispDiff, affP.subtract(rotP).length());
                }
            }

            var stats = new ArrayList<CarrierStats>(nc);
            double gScale = 0, gShear = 0, gTrans = 0, gWScale = 0;
            boolean anyOverLocal = false, anyOverMotion = false, anyBadShear = false;
            for (int ci = 0; ci < nc; ci++) {
                String id = carriers.get(ci);
                stats.add(new CarrierStats(
                    id, sr.byId().get(id).parentId().orElse(""), skinCount.getOrDefault(id, 0),
                    lScale[ci], lSpread[ci], lShear[ci], lTrans[ci], wScale[ci], wLin[ci],
                    overLocal[ci], overMotion[ci], maxAng[ci]));
                gScale = Math.max(gScale, lScale[ci]);
                if (Double.isNaN(lShear[ci])) anyBadShear = true;
                else gShear = Math.max(gShear, lShear[ci]);
                gTrans = Math.max(gTrans, lTrans[ci]);
                gWScale = Math.max(gWScale, wScale[ci]);
                anyOverLocal |= overLocal[ci];
                anyOverMotion |= overMotion[ci];
            }

            ResidualKind kind;
            if (anyBadShear || gShear > SHEAR_TOL) {
                kind = ResidualKind.SHEAR_OR_NONRIGID;
            } else if (gTrans > TRANS_TOL) {
                kind = ResidualKind.HELPER_TRANSLATION;
            } else if (!anyOverLocal && !anyOverMotion) {
                kind = ResidualKind.PURE_RIGID;
            } else if (gScale <= SCALE_DEV_TOL && maxDispDiff <= SCALE_VERT_TOL) {
                kind = ResidualKind.SCALE_ONLY_SMALL;
            } else {
                kind = ResidualKind.SHEAR_OR_NONRIGID;
            }

            return new Result("DECOMPOSITION_DIAGNOSTIC_PENDING",
                "read-only separation of rotation FK vs scale/shear/translation; no budget relaxation or admission",
                kind, samples.size(), nc, support.size(), gScale, anyBadShear ? Double.NaN : gShear,
                gTrans, gWScale, maxDispDiff, maxLenDrift, stats);
        } catch (IllegalArgumentException | ArithmeticException | NoSuchElementException ex) {
            return new Result("PENDING", "decomposition refusal: " + ex.getMessage(), ResidualKind.PENDING,
                0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
        }
    }
}
