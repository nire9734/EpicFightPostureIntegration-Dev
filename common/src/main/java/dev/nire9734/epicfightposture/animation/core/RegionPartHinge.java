package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only piecewise-rigid seam-split diagnostic hypothesis.
 * Partitions source support into pure proximal/distal triangles (excluding mixed
 * seam transitions), splits the target solid into separate proximal/distal
 * islands at the axial cut plane, drives both with proper rotation FK, and
 * reports intra-part surface error, rigid lever-arm pivot offset, seam gap,
 * normal delta, area delta, and opposed-normal count separately.
 * Never modifies inputs, never relaxes budgets, and never grants admission.
 */
public final class RegionPartHinge {
    private RegionPartHinge() {}
    private static final double EPS = 1e-8;

    public record Result(
        String state,
        String reason,
        int rootTriangles,
        int childTriangles,
        int seamTriangles,
        int samples,
        double bindPosition,
        double lengthDrift,
        double pivotDiff,
        double intraSurface,
        double alignedSurface,
        double normalDelta,
        double areaDelta,
        int opposed,
        double seamGap
    ) {}

    private record Tri(int a, int b, int c) {}
    private record Hit(Tri tri, double u, double v, double w, double d) {}

    private static Vec3 bary(Vec3 a, Vec3 b, Vec3 c, double u, double v, double w) {
        return a.scale(u).add(b.scale(v)).add(c.scale(w));
    }

    private static Hit nearest(Tri t, Vec3 p, Vec3 a, Vec3 b, Vec3 c) {
        var x = b.subtract(a);
        var y = c.subtract(a);
        var d = p.subtract(a);
        double xx = x.dot(x), xy = x.dot(y), yy = y.dot(y), det = xx * yy - xy * xy;
        if (det <= EPS * EPS) return null;
        double v = (d.dot(x) * yy - d.dot(y) * xy) / det;
        double w = (d.dot(y) * xx - d.dot(x) * xy) / det;
        double u = 1.0 - v - w;
        if (u >= 0 && v >= 0 && w >= 0) {
            return new Hit(t, u, v, w, bary(a, b, c, u, v, w).subtract(p).length());
        }
        Vec3[] vs = {a, b, c};
        Hit best = null;
        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3;
            var e = vs[j].subtract(vs[i]);
            double ee = e.dot(e);
            if (ee <= EPS * EPS) continue;
            double f = Math.max(0.0, Math.min(1.0, p.subtract(vs[i]).dot(e) / ee));
            double[] z = new double[3];
            z[i] = 1.0 - f;
            z[j] = f;
            double dist = bary(a, b, c, z[0], z[1], z[2]).subtract(p).length();
            if (best == null || dist < best.d) best = new Hit(t, z[0], z[1], z[2], dist);
        }
        return best;
    }

    private static double component(Vec3 p, int axis) {
        return axis == 0 ? p.x() : axis == 1 ? p.y() : p.z();
    }

    private static int dominantAxis(Vec3 v) {
        int a = 0;
        for (int i = 1; i < 3; i++) {
            if (Math.abs(component(v, i)) > Math.abs(component(v, a))) a = i;
        }
        return a;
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

    private static boolean pureOwner(Mesh.Vertex v, String jointId) {
        boolean match = false;
        for (var inf : v.skin().influences()) {
            if (inf.weight() <= 0) continue;
            if (!inf.jointId().equals(jointId)) return false;
            match = true;
        }
        return match;
    }

    private static double[] bounds(Collection<Vec3> pts) {
        double[] lo = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        double[] hi = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (var p : pts) {
            for (int k = 0; k < 3; k++) {
                double c = component(p, k);
                lo[k] = Math.min(lo[k], c);
                hi[k] = Math.max(hi[k], c);
            }
        }
        if (Math.min(hi[0] - lo[0], Math.min(hi[1] - lo[1], hi[2] - lo[2])) <= EPS) {
            throw new IllegalArgumentException("degenerate region box");
        }
        return new double[]{lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]};
    }

    private static Vec3 norm(Vec3 p, double[] b) {
        return new Vec3(
            (p.x() - b[0]) / (b[3] - b[0]),
            (p.y() - b[1]) / (b[4] - b[1]),
            (p.z() - b[2]) / (b[5] - b[2]));
    }

    private static Result pending(String reason) {
        return new Result("PENDING", reason, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    public static Result inspect(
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
                || candidate.source().chain().size() < 2 || candidate.target().chain().size() != 1
                || samples.size() < 3 || samples.size() > 64) {
                return pending("identity/graph/sample contract");
            }
            var sm = s.snapshot().mesh().value().orElseThrow();
            var sr = sm.rig();
            var tm = t.snapshot().mesh().value().orElseThrow();
            String root = candidate.source().chain().get(0);
            String child = candidate.source().chain().get(1);
            String owner = candidate.target().chain().get(0);
            var spOpt = sr.byId().get(root).parentId();
            if (spOpt.isEmpty()) return pending("no proximal parent");
            String sourceParent = spOpt.get();
            if (!Objects.equals(sr.byId().get(child).parentId().orElse(null), root)) {
                return pending("non-adjacent chain pair");
            }
            var termRes = TerminalGeometry.inspect(t.snapshot(), owner);
            if (!termRes.independent() || termRes.candidate().isEmpty()) {
                return pending("no independent target terminal solid");
            }
            var term = termRes.candidate().get();
            int axis = dominantAxis(term.end().subtract(term.start()));

            var region = subtree(sr, root);
            var support = new TreeSet<Integer>();
            for (int i = 0; i < sm.vertices().size(); i++) {
                var infs = sm.vertices().get(i).skin().influences();
                boolean any = false;
                for (var inf : infs) if (inf.weight() > 0 && region.contains(inf.jointId())) any = true;
                if (!any) continue;
                for (var inf : infs) if (inf.weight() > 0 && !region.contains(inf.jointId())) {
                    return pending("mixed external support");
                }
                support.add(i);
            }
            if (support.isEmpty()) return pending("empty source support");

            double last = Double.NEGATIVE_INFINITY;
            for (var sample : samples) {
                if (sample.pose().rig() != sr || sample.time() <= last) return pending("foreign pose/time");
                last = sample.time();
            }

            var rootTris = new ArrayList<Tri>();
            var childTris = new ArrayList<Tri>();
            int seamTris = 0;
            for (var f : sm.faces()) {
                if (!support.containsAll(f.indices())) continue;
                for (int k = 1; k + 1 < f.indices().size(); k++) {
                    var tri = new Tri(f.indices().get(0), f.indices().get(k), f.indices().get(k + 1));
                    boolean allR = pureOwner(sm.vertices().get(tri.a), root)
                        && pureOwner(sm.vertices().get(tri.b), root)
                        && pureOwner(sm.vertices().get(tri.c), root);
                    boolean allC = pureOwner(sm.vertices().get(tri.a), child)
                        && pureOwner(sm.vertices().get(tri.b), child)
                        && pureOwner(sm.vertices().get(tri.c), child);
                    if (allR) rootTris.add(tri);
                    else if (allC) childTris.add(tri);
                    else seamTris++;
                }
            }
            if (rootTris.isEmpty() || childTris.isEmpty()) return pending("insufficient pure-part triangles");

            var srcPts = support.stream().map(i -> sm.vertices().get(i).position()).distinct().toList();
            var tIds = new TreeSet<Integer>();
            for (int fi : term.faces()) tIds.addAll(tm.faces().get(fi).indices());
            var tgtPts = tIds.stream().map(i -> tm.vertices().get(i).position()).distinct().toList();
            double[] sb = bounds(srcPts);
            double[] tb = bounds(tgtPts);
            double sx = (tb[3] - tb[0]) / (sb[3] - sb[0]);
            double sy = (tb[4] - tb[1]) / (sb[4] - sb[1]);
            double sz = (tb[5] - tb[2]) / (sb[5] - sb[2]);
            var map = AffineTransform.fromColumns(
                new Vec3(sx, 0, 0), new Vec3(0, sy, 0), new Vec3(0, 0, sz),
                new Vec3(tb[0] - sx * sb[0], tb[1] - sy * sb[1], tb[2] - sz * sb[2]));
            var normS = sm.vertices().stream().map(v -> norm(v.position(), sb)).toList();

            double cut = 0.5;
            double cutWorld = tb[axis] + cut * (tb[axis + 3] - tb[axis]);
            double childSignSum = 0;
            for (var tri : childTris) {
                for (int vi : new int[]{tri.a, tri.b, tri.c}) {
                    childSignSum += component(normS.get(vi), axis) - cut;
                }
            }
            boolean childBelow = childSignSum <= 0.0;

            var split = LocalMeshSubdivision.split(t.snapshot(), owner, List.of(cut));
            var tm2 = split.mesh();
            var tr = tm2.rig();
            var ev = new Evidence(Evidence.Origin.VIRTUAL, "efpi:part-hinge-diagnostic", "piecewise-rigid hinge hypothesis; not admitted");

            var joints = new ArrayList<>(tr.joints());
            var globals = new LinkedHashMap<>(tr.modelBind());
            var binding = new LinkedHashMap<String, String>();
            binding.put(root, owner);
            Vec3 childPivot = map.transformPoint(sr.modelBind().get(child).translation());
            var childRot = AffineBindMotion.factor(sr.modelBind().get(child)).rotation().rotationMatrix();
            var childGlobal = AffineTransform.fromColumns(childRot.columnX(), childRot.columnY(), childRot.columnZ(), childPivot);
            var childLocal = globals.get(owner).inverse().multiply(childGlobal);
            String childVirtId = "efpi:part-hinge/" + child;
            joints.add(new Rig.Joint(childVirtId, "", Optional.of(owner), Rig.Role.JOINT, childLocal,
                Evidence.Observation.present(childLocal.translation(), ev), ev));
            globals.put(childVirtId, childGlobal);
            binding.put(child, childVirtId);
            var vrig = new Rig(joints);

            var newVs = new ArrayList<>(tm2.vertices());
            var newFs = new ArrayList<Mesh.Face>();
            var faceIsChild = new HashMap<Integer, Boolean>();
            var regionFaces = new HashSet<>(split.regionFaces());
            for (int fi = 0; fi < tm2.faces().size(); fi++) {
                var face = tm2.faces().get(fi);
                if (!regionFaces.contains(fi)) {
                    newFs.add(face);
                    continue;
                }
                if (face.indices().size() != 4) return pending("non-quad target face");
                double avg = 0;
                for (int vi : face.indices()) avg += component(tm2.vertices().get(vi).position(), axis);
                avg /= face.indices().size();
                boolean isChild = childBelow ? avg < cutWorld : avg >= cutWorld;
                String jid = isChild ? childVirtId : owner;
                var nix = new ArrayList<Integer>(4);
                for (int vi : face.indices()) {
                    var v = tm2.vertices().get(vi);
                    nix.add(newVs.size());
                    newVs.add(new Mesh.Vertex(v.position(), v.normal(), v.uvSets(), v.color(),
                        new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(jid, 1.0)), ev), ev));
                }
                faceIsChild.put(newFs.size(), isChild);
                newFs.add(new Mesh.Face(nix, face.ownerJoint(), face.material(), face.textureLayer(), ev));
            }
            var vmesh = new Mesh(vrig, newVs, newFs, ev);
            var bindRes = CpuSkinner.deform(vmesh, Pose.bind(vrig));
            double maxBind = 0;
            for (int i = 0; i < newVs.size(); i++) {
                maxBind = Math.max(maxBind, bindRes.vertices().get(i).position().subtract(newVs.get(i).position()).length());
            }

            Vec3 mappedRootPivot = map.transformPoint(sr.modelBind().get(root).translation());
            Vec3 targetRootPivot = vrig.modelBind().get(owner).translation();
            Vec3 deltaP = targetRootPivot.subtract(mappedRootPivot);
            double pivotDiff = deltaP.length();

            double maxIntra = 0, maxAligned = 0, maxNormal = 0, maxArea = 0, maxLen = 0, maxSeamGap = 0;
            int opposed = 0, evalCount = 0;
            for (int k = 1; k < samples.size(); k += 2) {
                evalCount++;
                var sp = samples.get(k).pose();
                var srcRes = CpuSkinner.deform(sm, sp);
                var iso = sr.modelBind().get(sourceParent).multiply(sp.model().get(sourceParent).inverse());
                var model = new LinkedHashMap<>(vrig.modelBind());
                AffineTransform rootRotM = null;
                for (String id : List.of(root, child)) {
                    String tid = binding.get(id);
                    var mot = iso.multiply(sp.model().get(id)).multiply(sr.inverseModelBind().get(id));
                    var rMat = AffineBindMotion.factor(mot).rotation().rotationMatrix();
                    if (id.equals(root)) rootRotM = rMat;
                    var rot = rMat.multiply(vrig.modelBind().get(tid));
                    String par = vrig.byId().get(tid).parentId().orElseThrow();
                    var center = model.get(par).transformPoint(vrig.byId().get(tid).localBind().translation());
                    model.put(tid, AffineTransform.fromColumns(rot.columnX(), rot.columnY(), rot.columnZ(), center));
                }
                var vpose = Pose.fromModel(vrig, model);
                double bindLen = vrig.modelBind().get(childVirtId).translation().subtract(vrig.modelBind().get(owner).translation()).length();
                double curLen = vpose.model().get(childVirtId).translation().subtract(vpose.model().get(owner).translation()).length();
                maxLen = Math.max(maxLen, Math.abs(curLen - bindLen));
                Vec3 pivotShift = deltaP.subtract(rootRotM.transformDirection(deltaP));
                var act = CpuSkinner.deform(vmesh, vpose);

                var proxCut = new ArrayList<Vec3>();
                var distCut = new ArrayList<Vec3>();
                for (var entry : faceIsChild.entrySet()) {
                    var ix = newFs.get(entry.getKey()).indices();
                    for (int vi : ix) {
                        if (Math.abs(component(newVs.get(vi).position(), axis) - cutWorld) < 1e-6) {
                            if (entry.getValue()) distCut.add(act.vertices().get(vi).position());
                            else proxCut.add(act.vertices().get(vi).position());
                        }
                    }
                    boolean isChild = entry.getValue();
                    var refTris = isChild ? childTris : rootTris;
                    for (int[] ti : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
                        int i0 = ix.get(ti[0]), i1 = ix.get(ti[1]), i2 = ix.get(ti[2]);
                        Vec3 a = act.vertices().get(i0).position(), b = act.vertices().get(i1).position(), c = act.vertices().get(i2).position();
                        Vec3 ra = newVs.get(i0).position(), rb = newVs.get(i1).position(), rc = newVs.get(i2).position();
                        Vec3[] pts = {ra, rb, rc, ra.add(rb).scale(0.5), rb.add(rc).scale(0.5), rc.add(ra).scale(0.5), bary(ra, rb, rc, 1.0 / 3, 1.0 / 3, 1.0 / 3)};
                        Vec3[] aps = {a, b, c, a.add(b).scale(0.5), b.add(c).scale(0.5), c.add(a).scale(0.5), bary(a, b, c, 1.0 / 3, 1.0 / 3, 1.0 / 3)};
                        Vec3[] gps = new Vec3[7];
                        for (int pi = 0; pi < 7; pi++) {
                            Vec3 pn = norm(pts[pi], tb);
                            Hit best = null;
                            for (var rt : refTris) {
                                var h = nearest(rt, pn, normS.get(rt.a), normS.get(rt.b), normS.get(rt.c));
                                if (h != null && (best == null || h.d < best.d)) best = h;
                            }
                            if (best == null) return pending("no pure-part source triangle projection");
                            var rest = bary(sm.vertices().get(best.tri.a).position(), sm.vertices().get(best.tri.b).position(), sm.vertices().get(best.tri.c).position(), best.u, best.v, best.w);
                            var posed = bary(srcRes.vertices().get(best.tri.a).position(), srcRes.vertices().get(best.tri.b).position(), srcRes.vertices().get(best.tri.c).position(), best.u, best.v, best.w);
                            gps[pi] = pts[pi].add(map.transformDirection(iso.transformPoint(posed).subtract(rest)));
                            maxIntra = Math.max(maxIntra, aps[pi].subtract(gps[pi]).length());
                            maxAligned = Math.max(maxAligned, aps[pi].subtract(gps[pi].add(pivotShift)).length());
                        }
                        for (int[] subT : new int[][]{{0, 3, 5}, {3, 1, 4}, {5, 4, 2}, {3, 4, 5}}) {
                            var cr = aps[subT[1]].subtract(aps[subT[0]]).cross(aps[subT[2]].subtract(aps[subT[0]]));
                            var gr = gps[subT[1]].subtract(gps[subT[0]]).cross(gps[subT[2]].subtract(gps[subT[0]]));
                            maxArea = Math.max(maxArea, Math.abs(cr.length() - gr.length()) * 0.5);
                            if (cr.length() > EPS && gr.length() > EPS) {
                                maxNormal = Math.max(maxNormal, cr.normalized().subtract(gr.normalized()).length());
                                if (cr.dot(gr) < 0) opposed++;
                            }
                        }
                    }
                }
                for (var pp : proxCut) {
                    double md = Double.POSITIVE_INFINITY;
                    for (var dp : distCut) md = Math.min(md, pp.subtract(dp).length());
                    if (Double.isFinite(md)) maxSeamGap = Math.max(maxSeamGap, md);
                }
            }
            return new Result("PART_HINGE_DIAGNOSTIC_PENDING",
                "read-only piecewise-rigid seam-split rotation FK; seam gap and pivot offset reported separately; not admitted",
                rootTris.size(), childTris.size(), seamTris, evalCount, maxBind, maxLen,
                pivotDiff, maxIntra, maxAligned, maxNormal, maxArea, opposed, maxSeamGap);
        } catch (IllegalArgumentException | ArithmeticException | NoSuchElementException ex) {
            return pending("part-hinge refusal: " + ex.getMessage());
        }
    }
}
