package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only, anatomy-free full-body solid classification and normalized-frame
 * region matcher. Uses only mesh AABB bounds, normalized centroids, overlap
 * volume ratios, and source skin-support subtrees (never joint names or
 * humanoid ID tables). Never grants runtime admission or modifies inputs.
 */
public final class BodyRegionMatcher {
    private BodyRegionMatcher() {}
    private static final double EPS = 1e-8;
    private static final double TOUCH_OVERLAP_MAX = 0.10;
    private static final double NESTED_OVERLAP_MIN = 0.70;
    private static final double MAX_MATCH_COST = 0.45;

    public enum PartKind {
        PRIMARY_SOLID,
        NESTED_ACCESSORY,
        CONFLICTING_VARIANT,
        EMPTY
    }

    public record TargetPart(
        String jointId,
        String parentId,
        PartKind kind,
        String hostJointId,
        int faces,
        Vec3 min,
        Vec3 max,
        Vec3 normCenter,
        Vec3 normSize,
        double maxOverlapRatio,
        String overlapWith
    ) {}

    public record SourceRegion(
        String rootJoint,
        String distalJoint,
        List<String> subtreeJoints,
        int vertices,
        Vec3 min,
        Vec3 max,
        Vec3 normCenter,
        Vec3 normSize
    ) {
        public SourceRegion {
            subtreeJoints = List.copyOf(subtreeJoints);
        }
    }

    public record MatchPair(
        String sourceRoot,
        String sourceDistal,
        String targetJoint,
        double cost,
        double centerDist,
        double sizeDist,
        boolean sameSide
    ) {}

    public record Result(
        String state,
        String reason,
        List<TargetPart> targetParts,
        List<SourceRegion> sourceRegions,
        List<MatchPair> matches,
        List<String> unmatchedTargets,
        List<String> conflictingVariants,
        List<String> nestedAccessories,
        double coverageRatio
    ) {
        public Result {
            targetParts = List.copyOf(targetParts);
            sourceRegions = List.copyOf(sourceRegions);
            matches = List.copyOf(matches);
            unmatchedTargets = List.copyOf(unmatchedTargets);
            conflictingVariants = List.copyOf(conflictingVariants);
            nestedAccessories = List.copyOf(nestedAccessories);
        }
    }

    private record Box(Vec3 min, Vec3 max) {
        Vec3 size() { return max.subtract(min); }
        Vec3 center() { return min.add(max).scale(0.5); }
        double volume() {
            var s = size();
            return Math.max(0.0, s.x()) * Math.max(0.0, s.y()) * Math.max(0.0, s.z());
        }
        double overlapVolume(Box other) {
            double dx = Math.max(0.0, Math.min(max.x(), other.max.x()) - Math.max(min.x(), other.min.x()));
            double dy = Math.max(0.0, Math.min(max.y(), other.max.y()) - Math.max(min.y(), other.min.y()));
            double dz = Math.max(0.0, Math.min(max.z(), other.max.z()) - Math.max(min.z(), other.min.z()));
            return dx * dy * dz;
        }
        boolean encloses(Box inner, double tol) {
            return min.x() <= inner.min.x() + tol && min.y() <= inner.min.y() + tol && min.z() <= inner.min.z() + tol
                && max.x() >= inner.max.x() - tol && max.y() >= inner.max.y() - tol && max.z() >= inner.max.z() - tol;
        }
    }

    private static double endCapSeparation(Box a, Box b) {
        Vec3 ca = a.center(), cb = b.center();
        Vec3 sa = a.size(), sb = b.size();
        double best = 0.0;
        double sx = 0.5 * (sa.x() + sb.x());
        double sy = 0.5 * (sa.y() + sb.y());
        double sz = 0.5 * (sa.z() + sb.z());
        if (sx > EPS) best = Math.max(best, Math.abs(ca.x() - cb.x()) / sx);
        if (sy > EPS) best = Math.max(best, Math.abs(ca.y() - cb.y()) / sy);
        if (sz > EPS) best = Math.max(best, Math.abs(ca.z() - cb.z()) / sz);
        return best;
    }

    private static boolean isFlatPlane(Box b) {
        var s = b.size();
        return s.x() <= 1e-4 || s.y() <= 1e-4 || s.z() <= 1e-4;
    }

    /** Compute normalization frame from non-degenerate 3D solid parts so thin 2D planar
     * appendages (wings/capes/fins) and extreme protruding outliers (e.g. long tails/weapons
     * extending far beyond the core body) do not distort the core aspect ratio or center.
     * Falls back to all vertices if no 3D solid exists. */
    private static Box solidCoreFrame(Mesh mesh, Collection<Box> partBoxes, List<Vec3> allPts) {
        var solids = new ArrayList<Box>();
        for (var b : partBoxes) {
            if (!isFlatPlane(b)) solids.add(b);
        }
        if (solids.isEmpty()) return boxOf(allPts);
        // When enough 3D solids exist, exclude extreme spatial/extent outliers (>3x median spread)
        // so a single long protruding tail or weapon cannot collapse normalized body matching.
        List<Box> core = solids;
        if (solids.size() >= 4) {
            double[] dists = new double[solids.size()];
            double[] cx = new double[solids.size()], cy = new double[solids.size()], cz = new double[solids.size()];
            double[] maxDim = new double[solids.size()];
            for (int i = 0; i < solids.size(); i++) {
                var c = solids.get(i).center();
                var s = solids.get(i).size();
                cx[i] = c.x(); cy[i] = c.y(); cz[i] = c.z();
                maxDim[i] = Math.max(s.x(), Math.max(s.y(), s.z()));
            }
            Vec3 med = new Vec3(median(cx), median(cy), median(cz));
            for (int i = 0; i < solids.size(); i++) {
                dists[i] = solids.get(i).center().subtract(med).length();
            }
            double medDist = Math.max(median(dists), 1e-3);
            double medDim = Math.max(median(maxDim), 1e-3);
            var filtered = new ArrayList<Box>(solids.size());
            for (int i = 0; i < solids.size(); i++) {
                if (dists[i] <= medDist * 3.0 && maxDim[i] <= medDim * 3.0) filtered.add(solids.get(i));
            }
            if (filtered.size() >= 3) core = filtered;
        }
        double x0 = Double.POSITIVE_INFINITY, y0 = Double.POSITIVE_INFINITY, z0 = Double.POSITIVE_INFINITY;
        double x1 = Double.NEGATIVE_INFINITY, y1 = Double.NEGATIVE_INFINITY, z1 = Double.NEGATIVE_INFINITY;
        for (var b : core) {
            x0 = Math.min(x0, b.min().x()); y0 = Math.min(y0, b.min().y()); z0 = Math.min(z0, b.min().z());
            x1 = Math.max(x1, b.max().x()); y1 = Math.max(y1, b.max().y()); z1 = Math.max(z1, b.max().z());
        }
        return new Box(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1));
    }

    private static double median(double[] vals) {
        double[] copy = vals.clone();
        Arrays.sort(copy);
        int n = copy.length;
        return (n % 2 == 1) ? copy[n / 2] : 0.5 * (copy[n / 2 - 1] + copy[n / 2]);
    }

    private static Vec3 sortedVec(Vec3 v) {
        double[] a = {v.x(), v.y(), v.z()};
        Arrays.sort(a);
        return new Vec3(a[0], a[1], a[2]);
    }

    private static Box boxOf(Collection<Vec3> pts) {
        double x0 = Double.POSITIVE_INFINITY, y0 = Double.POSITIVE_INFINITY, z0 = Double.POSITIVE_INFINITY;
        double x1 = Double.NEGATIVE_INFINITY, y1 = Double.NEGATIVE_INFINITY, z1 = Double.NEGATIVE_INFINITY;
        for (var p : pts) {
            x0 = Math.min(x0, p.x()); y0 = Math.min(y0, p.y()); z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x()); y1 = Math.max(y1, p.y()); z1 = Math.max(z1, p.z());
        }
        return new Box(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1));
    }

    private static Vec3 normPoint(Vec3 p, Box frame) {
        var s = frame.size();
        var c = frame.center();
        return new Vec3(
            s.x() > EPS ? (p.x() - c.x()) / s.x() : 0.0,
            s.y() > EPS ? (p.y() - c.y()) / s.y() : 0.0,
            s.z() > EPS ? (p.z() - c.z()) / s.z() : 0.0);
    }

    private static Vec3 normSize(Box b, Box frame) {
        var s = b.size();
        var fs = frame.size();
        return new Vec3(
            fs.x() > EPS ? s.x() / fs.x() : 0.0,
            fs.y() > EPS ? s.y() / fs.y() : 0.0,
            fs.z() > EPS ? s.z() / fs.z() : 0.0);
    }

    private static boolean isAncestor(Rig rig, String maybeAnc, String joint) {
        var cur = rig.byId().get(joint).parentId();
        while (cur.isPresent()) {
            if (cur.get().equals(maybeAnc)) return true;
            cur = rig.byId().get(cur.get()).parentId();
        }
        return false;
    }

    private static boolean subtreeHasAny(Rig rig, String root, Set<String> targets) {
        if (targets.contains(root)) return true;
        for (String ch : rig.children().get(root)) {
            if (subtreeHasAny(rig, ch, targets)) return true;
        }
        return false;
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

    private record Obb(Vec3 center, Vec3[] axes, double[] half) {}

    private static Obb obbOf(Rig rig, String jid, Collection<Vec3> worldPts) {
        var bind = rig.modelBind().get(jid);
        var inv = rig.inverseModelBind().get(jid);
        var localPts = new ArrayList<Vec3>(worldPts.size());
        for (var p : worldPts) localPts.add(inv.transformPoint(p));
        var lb = boxOf(localPts);
        Vec3 lCenter = lb.center();
        Vec3 lHalf = lb.size().scale(0.5);
        Vec3 ax = bind.columnX(), ay = bind.columnY(), az = bind.columnZ();
        double lx = Math.max(ax.length(), EPS), ly = Math.max(ay.length(), EPS), lz = Math.max(az.length(), EPS);
        return new Obb(
            bind.transformPoint(lCenter),
            new Vec3[]{ax.scale(1.0 / lx), ay.scale(1.0 / ly), az.scale(1.0 / lz)},
            new double[]{lHalf.x() * lx, lHalf.y() * ly, lHalf.z() * lz});
    }

    /** 15-axis Separating Axis Theorem test between two oriented bounding boxes.
     * Distinguishes empty-air AABB overlaps of rotated limbs from true 3D intersection. */
    private static boolean obbIntersects(Obb a, Obb b, double tol) {
        Vec3 d = b.center.subtract(a.center);
        for (int i = 0; i < 3; i++) {
            Vec3 axis = a.axes[i];
            double ra = a.half[i];
            double rb = Math.abs(b.axes[0].dot(axis)) * b.half[0]
                + Math.abs(b.axes[1].dot(axis)) * b.half[1]
                + Math.abs(b.axes[2].dot(axis)) * b.half[2];
            if (Math.abs(d.dot(axis)) > ra + rb - tol) return false;
        }
        for (int j = 0; j < 3; j++) {
            Vec3 axis = b.axes[j];
            double rb = b.half[j];
            double ra = Math.abs(a.axes[0].dot(axis)) * a.half[0]
                + Math.abs(a.axes[1].dot(axis)) * a.half[1]
                + Math.abs(a.axes[2].dot(axis)) * a.half[2];
            if (Math.abs(d.dot(axis)) > ra + rb - tol) return false;
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                Vec3 raw = a.axes[i].cross(b.axes[j]);
                double len = raw.length();
                if (len < 1e-6) continue;
                Vec3 axis = raw.scale(1.0 / len);
                double ra = Math.abs(a.axes[0].dot(axis)) * a.half[0]
                    + Math.abs(a.axes[1].dot(axis)) * a.half[1]
                    + Math.abs(a.axes[2].dot(axis)) * a.half[2];
                double rb = Math.abs(b.axes[0].dot(axis)) * b.half[0]
                    + Math.abs(b.axes[1].dot(axis)) * b.half[1]
                    + Math.abs(b.axes[2].dot(axis)) * b.half[2];
                if (Math.abs(d.dot(axis)) > ra + rb - tol) return false;
            }
        }
        return true;
    }

    private static boolean pointInObb(Vec3 p, Obb o, double tol) {
        Vec3 d = p.subtract(o.center);
        return Math.abs(d.dot(o.axes[0])) <= o.half[0] + tol
            && Math.abs(d.dot(o.axes[1])) <= o.half[1] + tol
            && Math.abs(d.dot(o.axes[2])) <= o.half[2] + tol;
    }

    /** Deterministic voxelized OBB intersection volume inside the smaller OBB.
     * Avoids overestimating overlap of rotated diagonal limbs from inflated AABBs. */
    private static double obbOverlapVolume(Obb a, Obb b) {
        double volA = 8.0 * a.half[0] * a.half[1] * a.half[2];
        double volB = 8.0 * b.half[0] * b.half[1] * b.half[2];
        Obb small = volA <= volB ? a : b;
        Obb large = volA <= volB ? b : a;
        double smallVol = Math.min(volA, volB);
        if (smallVol <= EPS) return 0.0;
        final int N = 8;
        int inside = 0;
        int total = N * N * N;
        for (int ix = 0; ix < N; ix++) {
            double ux = ((ix + 0.5) / N * 2.0 - 1.0) * small.half[0];
            Vec3 px = small.center.add(small.axes[0].scale(ux));
            for (int iy = 0; iy < N; iy++) {
                double uy = ((iy + 0.5) / N * 2.0 - 1.0) * small.half[1];
                Vec3 pxy = px.add(small.axes[1].scale(uy));
                for (int iz = 0; iz < N; iz++) {
                    double uz = ((iz + 0.5) / N * 2.0 - 1.0) * small.half[2];
                    if (pointInObb(pxy.add(small.axes[2].scale(uz)), large, 1e-6)) inside++;
                }
            }
        }
        return smallVol * ((double) inside / total);
    }

    public static List<TargetPart> classifyTarget(ModelSnapshot target) {
        var mesh = target.mesh().value().orElseThrow();
        var rig = mesh.rig();
        var allPts = mesh.vertices().stream().map(Mesh.Vertex::position).toList();

        var boxes = new LinkedHashMap<String, Box>();
        var obbs = new LinkedHashMap<String, Obb>();
        var faceCounts = new LinkedHashMap<String, Integer>();
        for (String jid : rig.parentFirst()) {
            var pts = new ArrayList<Vec3>();
            int fc = 0;
            for (var f : mesh.faces()) {
                if (f.ownerJoint().value().filter(jid::equals).isPresent()) {
                    fc++;
                    for (int vi : f.indices()) pts.add(mesh.vertices().get(vi).position());
                }
            }
            if (fc > 0) {
                boxes.put(jid, boxOf(pts));
                obbs.put(jid, obbOf(rig, jid, pts));
                faceCounts.put(jid, fc);
            }
        }
        var frame = solidCoreFrame(mesh, boxes.values(), allPts);

        var parts = new ArrayList<TargetPart>();
        for (String jid : rig.parentFirst()) {
            String par = rig.byId().get(jid).parentId().orElse("");
            if (!boxes.containsKey(jid)) {
                parts.add(new TargetPart(jid, par, PartKind.EMPTY, "", 0,
                    Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0.0, ""));
                continue;
            }
            var b = boxes.get(jid);
            double vol = Math.max(b.volume(), EPS);
            double maxRatio = 0.0;
            String maxWith = "";
            String host = "";
            PartKind kind = PartKind.PRIMARY_SOLID;

            for (var entry : boxes.entrySet()) {
                String other = entry.getKey();
                if (other.equals(jid)) continue;
                var ob = entry.getValue();
                double oVol = Math.max(ob.volume(), EPS);
                double aabbOv = b.overlapVolume(ob);
                if (aabbOv <= EPS) continue;
                // Skip empty-air AABB overlaps of rotated limbs when tight local-frame OBBs are separated.
                if (!obbIntersects(obbs.get(jid), obbs.get(other), 1e-4)) continue;
                double ov = Math.min(aabbOv, obbOverlapVolume(obbs.get(jid), obbs.get(other)));
                if (ov <= EPS) continue;
                var oa = obbs.get(jid); var oob = obbs.get(other);
                double oVolA = Math.max(8.0 * oa.half[0] * oa.half[1] * oa.half[2], EPS);
                double oVolB = Math.max(8.0 * oob.half[0] * oob.half[1] * oob.half[2], EPS);
                double ratioMin = ov / Math.min(oVolA, oVolB);
                double ratioSelf = ov / oVolA;
                if (ratioMin > maxRatio) {
                    maxRatio = ratioMin;
                    maxWith = other;
                }
                // Check nested overlay/accessory strictly by enclosure or parent/child attachment.
                boolean isChildOfOther = rig.byId().get(jid).parentId().map(other::equals).orElse(false);
                boolean isParentOfOther = rig.byId().get(other).parentId().map(jid::equals).orElse(false);
                if ((ob.encloses(b, 0.05) && oVol > vol * 1.05)
                    || (b.encloses(ob, 0.05) && vol > oVol * 1.05 && !isChildOfOther && !isParentOfOther && ratioMin >= NESTED_OVERLAP_MIN)) {
                    if (b.encloses(ob, 0.05) && vol > oVol * 1.05 && !isChildOfOther && !isParentOfOther && ratioMin >= NESTED_OVERLAP_MIN) {
                        kind = PartKind.NESTED_ACCESSORY;
                        host = other;
                    }
                } else if (isChildOfOther && ratioSelf >= 0.35 && ratioSelf < NESTED_OVERLAP_MIN && vol < oVol * 0.5) {
                    kind = PartKind.NESTED_ACCESSORY;
                    host = other;
                } else if ((isChildOfOther || isParentOfOther) && ratioMin < 0.35) {
                    // Small direct parent-child socket overlap (e.g. articulated arm/leg attached to torso),
                    // NOT a competing sibling visibility variant (Illusioner arms/robe, Silverfish layers).
                    continue;
                } else if (isParentOfOther && oVol < vol * 0.25 && rig.children().get(other).isEmpty()) {
                    // Small hinged leaf sub-part tucked inside a larger multi-cube anatomical parent
                    // (e.g. jaw inside a dragon snout), NOT an overlapping visibility variant (Illusioner hat~head).
                    continue;
                } else if (ratioMin < 0.20
                    && Math.abs(oa.axes[0].dot(oob.axes[0])) < 0.96
                    && rig.byId().get(jid).parentId().equals(rig.byId().get(other).parentId())) {
                    // Distinct radial sibling limbs diverging from a shared hub (only touching at the socket),
                    // NOT parallel overlapping variant layers (Illusioner/Silverfish).
                    continue;
                } else if (ratioMin < 0.20 && endCapSeparation(b, ob) >= 0.65) {
                    // Flattened sibling parts whose outer end-caps barely touch/interpenetrate
                    // (centers >= 65% of summed half-extents apart), NOT concentric/interior visibility variants.
                    continue;
                } else if (ratioMin > TOUCH_OVERLAP_MAX) {
                    // Significant non-nested overlap -> mark as potential visibility/variant conflict.
                    if (kind == PartKind.PRIMARY_SOLID) {
                        kind = PartKind.CONFLICTING_VARIANT;
                        host = other;
                    }
                }
            }
            parts.add(new TargetPart(jid, par, kind, host, faceCounts.get(jid),
                b.min(), b.max(), normPoint(b.center(), frame), normSize(b, frame), maxRatio, maxWith));
        }
        return parts;
    }

    public static List<SourceRegion> extractSourceRegions(ModelSnapshot source) {
        var mesh = source.mesh().value().orElseThrow();
        var rig = mesh.rig();
        var allPts = mesh.vertices().stream().map(Mesh.Vertex::position).toList();
        var solidBoxes = new ArrayList<Box>();
        for (String jid : rig.parentFirst()) {
            var ownedPts = new ArrayList<Vec3>();
            for (var f : mesh.faces()) {
                if (f.ownerJoint().value().filter(jid::equals).isPresent()) {
                    for (int vi : f.indices()) ownedPts.add(mesh.vertices().get(vi).position());
                }
            }
            if (!ownedPts.isEmpty()) solidBoxes.add(boxOf(ownedPts));
        }
        var frame = solidCoreFrame(mesh, solidBoxes, allPts);

        // Identify maximal non-overlapping skinning regions rooted at joints with >=1 pure/direct child
        // or single-joint solid regions (strictly anatomy-free: topology + vertex ownership only).
        var regions = new ArrayList<SourceRegion>();
        for (String jid : rig.parentFirst()) {
            var directPts = new ArrayList<Vec3>();
            for (var v : mesh.vertices()) {
                for (var inf : v.skin().influences()) {
                    if (inf.weight() > 0 && inf.jointId().equals(jid)) {
                        directPts.add(v.position());
                        break;
                    }
                }
            }
            if (directPts.isEmpty()) continue;

            // Gather subtree points to form candidate region bounds.
            var sub = subtree(rig, jid);
            var subPts = new ArrayList<Vec3>();
            for (var v : mesh.vertices()) {
                for (var inf : v.skin().influences()) {
                    if (inf.weight() > 0 && sub.contains(inf.jointId())) {
                        subPts.add(v.position());
                        break;
                    }
                }
            }
            // Select the immediate skinned child if unique (for 2-segment limb pairs).
            String distal = "";
            for (String ch : rig.children().get(jid)) {
                boolean hasSkin = false;
                for (var v : mesh.vertices()) {
                    for (var inf : v.skin().influences()) {
                        if (inf.weight() > 0 && inf.jointId().equals(ch)) { hasSkin = true; break; }
                    }
                    if (hasSkin) break;
                }
                if (hasSkin && distal.isEmpty()) distal = ch;
            }
            // Count only substantial skinned child branches (>=20 vertices and >=25% of the largest branch)
            // so minor helper/cap joints (e.g. Elbow_R/Knee_R with ~12-24 verts) do not disguise a limb joint
            // as a multi-branch torso/pelvis hub.
            var branchSizes = new ArrayList<Integer>();
            int maxBranchSize = 0;
            for (String ch : rig.children().get(jid)) {
                var chSub = subtree(rig, ch);
                int bCount = 0;
                for (var v : mesh.vertices()) {
                    for (var inf : v.skin().influences()) {
                        if (inf.weight() > 0 && chSub.contains(inf.jointId())) { bCount++; break; }
                    }
                }
                if (bCount > 0) {
                    branchSizes.add(bCount);
                    maxBranchSize = Math.max(maxBranchSize, bCount);
                }
            }
            int skinnedBranches = 0;
            for (int bCount : branchSizes) {
                if (bCount * 3 >= maxBranchSize) skinnedBranches++;
            }
            var ownedDirectPts = new ArrayList<Vec3>();
            for (var f : mesh.faces()) {
                if (f.ownerJoint().value().filter(jid::equals).isPresent()) {
                    for (int vi : f.indices()) ownedDirectPts.add(mesh.vertices().get(vi).position());
                }
            }
            // Prefer rigid face-owned bounds for leaf parts so minor blended root-seam weights
            // do not inflate a flat 2D planar appendage (e.g. wing/cape/fin) into a fake 3D volume.
            var leafPts = (!ownedDirectPts.isEmpty() && skinnedBranches == 0) ? ownedDirectPts : subPts;
            var box = skinnedBranches >= 2 ? boxOf(directPts) : boxOf(leafPts);
            var joints = skinnedBranches >= 2 ? List.of(jid) : new ArrayList<>(sub);
            regions.add(new SourceRegion(jid, skinnedBranches >= 2 ? "" : distal, joints,
                skinnedBranches >= 2 ? directPts.size() : leafPts.size(),
                box.min(), box.max(), normPoint(box.center(), frame), normSize(box, frame)));
        }
        return regions;
    }

    /**
     * Non-destructive analytical aggregation mapping rotated rigid leaf sub-cubes
     * (Blockbench per-cube rotated armor/blade/horn children) to their owning
     * non-root parent joint. Keeps the original ModelSnapshot, mesh, UVs, and
     * joint hierarchy 100% untouched. Never aggregates unrotated variant layers
     * (Illusioner/Silverfish) or direct children of an empty root (Spider legs).
     */
    public record AggregatedView(
        Map<String, String> subPartToOwner,
        List<TargetPart> parts,
        int aggregatedLeafCount,
        int remainingConflicts
    ) {
        public AggregatedView {
            subPartToOwner = Map.copyOf(subPartToOwner);
            parts = List.copyOf(parts);
        }
    }

    private static boolean hasNonIdentityRotation(AffineTransform loc) {
        double dev = loc.columnX().subtract(new Vec3(1, 0, 0)).length()
            + loc.columnY().subtract(new Vec3(0, 1, 0)).length()
            + loc.columnZ().subtract(new Vec3(0, 0, 1)).length();
        return dev > 1e-3;
    }

    public static AggregatedView analyzeAggregated(ModelSnapshot target) {
        var mesh = target.mesh().value().orElseThrow();
        var rig = mesh.rig();
        var ownFaceCounts = new HashMap<String, Integer>();
        for (var f : mesh.faces()) {
            f.ownerJoint().value().ifPresent(j -> ownFaceCounts.merge(j, 1, Integer::sum));
        }
        var subToOwner = new LinkedHashMap<String, String>();
        for (String jid : rig.parentFirst()) {
            if (!rig.children().get(jid).isEmpty()) continue;
            var parOpt = rig.byId().get(jid).parentId();
            if (parOpt.isEmpty()) continue;
            String par = parOpt.get();
            // Never fold articulated limbs attached to an empty root (e.g. posed Spider legs).
            if (rig.byId().get(par).parentId().isEmpty() && !ownFaceCounts.containsKey(par)) continue;
            if (!hasNonIdentityRotation(rig.byId().get(jid).localBind())) continue;
            if (!ownFaceCounts.containsKey(jid)) continue;
            subToOwner.put(jid, par);
        }
        // Build read-only analytical TargetPart list with aggregated bounds per owner joint.
        var allPts = mesh.vertices().stream().map(Mesh.Vertex::position).toList();
        var boxes = new LinkedHashMap<String, Box>();
        var obbs = new LinkedHashMap<String, Obb>();
        var faceCounts = new LinkedHashMap<String, Integer>();
        for (String jid : rig.parentFirst()) {
            if (subToOwner.containsKey(jid)) continue;
            var pts = new ArrayList<Vec3>();
            int fc = 0;
            for (var f : mesh.faces()) {
                var ownerOpt = f.ownerJoint().value();
                if (ownerOpt.isEmpty()) continue;
                String raw = ownerOpt.get();
                String eff = subToOwner.getOrDefault(raw, raw);
                if (eff.equals(jid)) {
                    fc++;
                    for (int vi : f.indices()) pts.add(mesh.vertices().get(vi).position());
                }
            }
            if (fc > 0) {
                boxes.put(jid, boxOf(pts));
                obbs.put(jid, obbOf(rig, jid, pts));
                faceCounts.put(jid, fc);
            }
        }
        var frame = solidCoreFrame(mesh, boxes.values(), allPts);
        var parts = new ArrayList<TargetPart>();
        int conflicts = 0;
        for (String jid : rig.parentFirst()) {
            if (subToOwner.containsKey(jid)) continue;
            String par = rig.byId().get(jid).parentId().orElse("");
            if (!boxes.containsKey(jid)) {
                parts.add(new TargetPart(jid, par, PartKind.EMPTY, "", 0,
                    Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0.0, ""));
                continue;
            }
            var b = boxes.get(jid);
            double vol = Math.max(b.volume(), EPS);
            double maxRatio = 0.0;
            String maxWith = "";
            String host = "";
            PartKind kind = PartKind.PRIMARY_SOLID;
            for (var entry : boxes.entrySet()) {
                String other = entry.getKey();
                if (other.equals(jid)) continue;
                var ob = entry.getValue();
                double oVol = Math.max(ob.volume(), EPS);
                double aabbOv = b.overlapVolume(ob);
                if (aabbOv <= EPS) continue;
                if (!obbIntersects(obbs.get(jid), obbs.get(other), 1e-4)) continue;
                double ov = Math.min(aabbOv, obbOverlapVolume(obbs.get(jid), obbs.get(other)));
                if (ov <= EPS) continue;
                var oa = obbs.get(jid); var oob = obbs.get(other);
                double oVolA = Math.max(8.0 * oa.half[0] * oa.half[1] * oa.half[2], EPS);
                double oVolB = Math.max(8.0 * oob.half[0] * oob.half[1] * oob.half[2], EPS);
                double ratioMin = ov / Math.min(oVolA, oVolB);
                double ratioSelf = ov / oVolA;
                if (ratioMin > maxRatio) { maxRatio = ratioMin; maxWith = other; }
                boolean isChildOfOther = rig.byId().get(jid).parentId().map(other::equals).orElse(false);
                boolean isParentOfOther = rig.byId().get(other).parentId().map(jid::equals).orElse(false);
                if ((ob.encloses(b, 0.05) && oVol > vol * 1.05)
                    || (b.encloses(ob, 0.05) && vol > oVol * 1.05 && !isChildOfOther && !isParentOfOther && ratioMin >= NESTED_OVERLAP_MIN)) {
                    if (b.encloses(ob, 0.05) && vol > oVol * 1.05 && !isChildOfOther && !isParentOfOther && ratioMin >= NESTED_OVERLAP_MIN) {
                        kind = PartKind.NESTED_ACCESSORY; host = other;
                    }
                } else if (isChildOfOther && ratioSelf >= 0.35 && ratioSelf < NESTED_OVERLAP_MIN && vol < oVol * 0.5) {
                    kind = PartKind.NESTED_ACCESSORY; host = other;
                } else if ((isChildOfOther || isParentOfOther) && ratioMin < 0.35) {
                    continue;
                } else if (isParentOfOther && oVol < vol * 0.25 && rig.children().get(other).isEmpty()) {
                    continue;
                } else if (ratioMin < 0.20
                    && Math.abs(oa.axes[0].dot(oob.axes[0])) < 0.96
                    && rig.byId().get(jid).parentId().equals(rig.byId().get(other).parentId())) {
                    continue;
                } else if (ratioMin < 0.20 && endCapSeparation(b, ob) >= 0.65) {
                    continue;
                } else if (ratioMin > TOUCH_OVERLAP_MAX) {
                    if (kind == PartKind.PRIMARY_SOLID) { kind = PartKind.CONFLICTING_VARIANT; host = other; }
                }
            }
            if (kind == PartKind.CONFLICTING_VARIANT) conflicts++;
            parts.add(new TargetPart(jid, par, kind, host, faceCounts.get(jid),
                b.min(), b.max(), normPoint(b.center(), frame), normSize(b, frame), maxRatio, maxWith));
        }
        return new AggregatedView(subToOwner, parts, subToOwner.size(), conflicts);
    }

    /**
     * Read-only topological breakdown of overlapping CONFLICTING_VARIANT parts.
     * Never relaxes classification; enables callers to distinguish dense rigid child
     * sub-cubes from sibling visibility variants without joint-name heuristics.
     */
    public record ConflictTopology(
        int parentChild,
        int sibling,
        int crossBranch,
        int rotatedLeafChildren
    ) {}

    public static ConflictTopology analyzeConflictTopology(Rig rig, List<TargetPart> parts) {
        int pc = 0, sib = 0, cross = 0, rotLeaf = 0;
        for (var p : parts) {
            if (p.kind() != PartKind.CONFLICTING_VARIANT) continue;
            String o = p.overlapWith();
            if (o.isEmpty() || !rig.byId().containsKey(o)) { cross++; continue; }
            boolean isChild = rig.byId().get(p.jointId()).parentId().map(o::equals).orElse(false);
            boolean isPar = rig.byId().get(o).parentId().map(p.jointId()::equals).orElse(false);
            boolean isSib = rig.byId().get(p.jointId()).parentId().equals(rig.byId().get(o).parentId());
            if (isChild || isPar) {
                pc++;
                if (isChild && rig.children().get(p.jointId()).isEmpty()) {
                    var loc = rig.byId().get(p.jointId()).localBind();
                    double rotDev = loc.columnX().subtract(new Vec3(1, 0, 0)).length()
                        + loc.columnY().subtract(new Vec3(0, 1, 0)).length()
                        + loc.columnZ().subtract(new Vec3(0, 0, 1)).length();
                    if (rotDev > 1e-4) rotLeaf++;
                }
            } else if (isSib) {
                sib++;
            } else {
                cross++;
            }
        }
        return new ConflictTopology(pc, sib, cross, rotLeaf);
    }

    public static Result match(ModelSnapshot source, ModelSnapshot target) {
        try {
            if (source.mesh().value().isEmpty() || target.mesh().value().isEmpty()) {
                return new Result("PENDING", "missing mesh", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 0.0);
            }
            var tParts = classifyTarget(target);
            var sRegs = extractSourceRegions(source);
            var primary = tParts.stream().filter(p -> p.kind() == PartKind.PRIMARY_SOLID).toList();
            var nested = tParts.stream().filter(p -> p.kind() == PartKind.NESTED_ACCESSORY).map(TargetPart::jointId).toList();
            var conflicts = tParts.stream().filter(p -> p.kind() == PartKind.CONFLICTING_VARIANT).map(TargetPart::jointId).toList();

            // Greedy globally-sorted one-to-one assignment over primary target solids using normalized frame cost.
            record Edge(SourceRegion s, TargetPart t, double cost, double cDist, double sDist, boolean sameSide) {}
            var srcRig = source.mesh().value().orElseThrow().rig();
            var tgtRig = target.mesh().value().orElseThrow().rig();
            var edges = new ArrayList<Edge>();
            for (var tp : primary) {
                for (var sr : sRegs) {
                    // Reject opposite lateral sides AND midline-to-lateral mismatches.
                    boolean oppositeSide = Math.abs(tp.normCenter().x()) > 0.12 && Math.abs(sr.normCenter().x()) > 0.12
                        && tp.normCenter().x() * sr.normCenter().x() < 0.0;
                    boolean midLatMismatch = (Math.abs(tp.normCenter().x()) < 0.05 && Math.abs(sr.normCenter().x()) > 0.15)
                        || (Math.abs(sr.normCenter().x()) < 0.05 && Math.abs(tp.normCenter().x()) > 0.15);
                    if (oppositeSide || midLatMismatch) continue;
                    boolean tpFlat = isFlatPlane(new Box(tp.min(), tp.max()));
                    boolean srFlat = isFlatPlane(new Box(sr.min(), sr.max()));
                    if (tpFlat != srFlat) continue;
                    double cDist, sDist, cost;
                    if (tpFlat) {
                        // Two 2D planar appendages (e.g. wings/fins/capes) may be captured at different
                        // yaw fold angles (folded back vs spread open); compare Y height, lateral side sign,
                        // and rotation-invariant sorted normalized extents.
                        double dy = Math.abs(tp.normCenter().y() - sr.normCenter().y());
                        double sidePenalty = (tp.normCenter().x() * sr.normCenter().x() < 0.0) ? 1.0 : 0.0;
                        cDist = dy + sidePenalty;
                        sDist = sortedVec(tp.normSize()).subtract(sortedVec(sr.normSize())).length();
                        cost = cDist + 0.5 * sDist;
                    } else {
                        cDist = tp.normCenter().subtract(sr.normCenter()).length();
                        sDist = tp.normSize().subtract(sr.normSize()).length();
                        cost = cDist + 0.5 * sDist;
                    }
                    if (cost <= MAX_MATCH_COST) {
                        edges.add(new Edge(sr, tp, cost, cDist, sDist, true));
                    }
                }
            }
            edges.sort(Comparator.comparingDouble(Edge::cost));

            // Multi-branch structural hubs: a target joint with >= 3 distinct non-empty child
            // subtrees (e.g. torso/pelvis holding head + left/right limbs) may host multiple
            // unrelated source branches; non-hub limb joints may not.
            var nonEmptyTgtSet = new HashSet<String>();
            for (var tp : tParts) if (tp.kind() != PartKind.EMPTY) nonEmptyTgtSet.add(tp.jointId());
            var tgtHubs = new HashSet<String>();
            for (String tj : tgtRig.parentFirst()) {
                int branches = 0;
                for (String ch : tgtRig.children().get(tj)) {
                    if (subtreeHasAny(tgtRig, ch, nonEmptyTgtSet)) branches++;
                }
                if (branches >= 3) tgtHubs.add(tj);
            }
            var tgtPartById = new HashMap<String, TargetPart>();
            for (var tp : tParts) tgtPartById.put(tp.jointId(), tp);
            var srcRegById = new HashMap<String, SourceRegion>();
            for (var sr : sRegs) srcRegById.put(sr.rootJoint(), sr);

            // For any lateral side hosting multiple anterior/posterior sibling branches at similar height,
            // compute the side's anteroposterior Z midpoint so front/hind limbs prefer in-order pairing
            // instead of letting a slightly cheaper cross-pair lock out the complementary limb chain.
            double[] srcSideZMid = new double[2]; boolean[] srcSideHasAP = new boolean[2];
            double[] tgtSideZMid = new double[2]; boolean[] tgtSideHasAP = new boolean[2];
            for (int side = 0; side < 2; side++) {
                double sgn = side == 0 ? -1.0 : 1.0;
                double sMin = 1e9, sMax = -1e9, tMin = 1e9, tMax = -1e9;
                int sCnt = 0, tCnt = 0;
                for (var sr : sRegs) {
                    if (isFlatPlane(new Box(sr.min(), sr.max()))) continue;
                    if (sr.normCenter().x() * sgn > 0.05 && Math.abs(sr.normCenter().y()) < 0.45) {
                        double z = sr.normCenter().z(); sMin = Math.min(sMin, z); sMax = Math.max(sMax, z); sCnt++;
                    }
                }
                for (var tp : primary) {
                    if (isFlatPlane(new Box(tp.min(), tp.max()))) continue;
                    if (tp.normCenter().x() * sgn > 0.04 && Math.abs(tp.normCenter().y()) < 0.55) {
                        double z = tp.normCenter().z(); tMin = Math.min(tMin, z); tMax = Math.max(tMax, z); tCnt++;
                    }
                }
                if (sCnt >= 2 && (sMax - sMin) > 0.15) { srcSideHasAP[side] = true; srcSideZMid[side] = 0.5 * (sMin + sMax); }
                if (tCnt >= 2 && (tMax - tMin) > 0.12) { tgtSideHasAP[side] = true; tgtSideZMid[side] = 0.5 * (tMin + tMax); }
            }
            edges.sort(Comparator.comparingDouble(e -> {
                double p = 0.0;
                int apSide = (!isFlatPlane(new Box(e.t.min(), e.t.max())) && !isFlatPlane(new Box(e.s.min(), e.s.max())))
                    ? ((e.s.normCenter().x() < -0.05 && e.t.normCenter().x() < -0.04) ? 0
                        : (e.s.normCenter().x() > 0.05 && e.t.normCenter().x() > 0.04) ? 1 : -1)
                    : -1;
                if (apSide >= 0 && srcSideHasAP[apSide] && tgtSideHasAP[apSide]
                    && Math.abs(e.s.normCenter().y()) < 0.45 && Math.abs(e.t.normCenter().y()) < 0.55) {
                    double sd = e.s.normCenter().z() - srcSideZMid[apSide];
                    double td = e.t.normCenter().z() - tgtSideZMid[apSide];
                    if (Math.abs(sd) > 0.03 && Math.abs(td) > 0.03 && sd * td < 0.0) p = 0.25;
                }
                return e.cost + p;
            }));

            var hubJoints = new HashSet<String>();
            for (var sr : sRegs) {
                if (sr.subtreeJoints().size() == 1) hubJoints.add(sr.rootJoint());
            }
            var usedT = new HashSet<String>();
            var usedS = new HashSet<String>();
            var matches = new ArrayList<MatchPair>();
            for (var e : edges) {
                if (usedT.contains(e.t.jointId()) || usedS.contains(e.s.rootJoint())) continue;
                // Graph-theoretic symmetric ancestry invariant:
                // 1) srcAnc => tgtAnc: do not split one non-hub source chain across unrelated target branches.
                // 2) tgtAnc => srcAnc: do not split one non-hub target chain across unrelated source branches
                //    (prevents e.g. Dragon front-leg distal joints stealing hind-leg distal segments).
                // 3) src order == tgt order along Z for distinct same-side sibling limbs (prevents front/hind swap).
                boolean chainSplit = false;
                for (var prev : matches) {
                    boolean curIsSrcAnc = isAncestor(srcRig, e.s.rootJoint(), prev.sourceRoot());
                    boolean prevIsSrcAnc = isAncestor(srcRig, prev.sourceRoot(), e.s.rootJoint());
                    if (curIsSrcAnc || prevIsSrcAnc) {
                        String anc = curIsSrcAnc ? e.s.rootJoint() : prev.sourceRoot();
                        if (!hubJoints.contains(anc)) {
                            boolean tgtAnc = curIsSrcAnc
                                ? isAncestor(tgtRig, e.t.jointId(), prev.targetJoint())
                                : isAncestor(tgtRig, prev.targetJoint(), e.t.jointId());
                            if (!tgtAnc) { chainSplit = true; break; }
                        }
                    }
                    boolean curIsTgtAnc = isAncestor(tgtRig, e.t.jointId(), prev.targetJoint());
                    boolean prevIsTgtAnc = isAncestor(tgtRig, prev.targetJoint(), e.t.jointId());
                    if (curIsTgtAnc || prevIsTgtAnc) {
                        String tAnc = curIsTgtAnc ? e.t.jointId() : prev.targetJoint();
                        if (!tgtHubs.contains(tAnc)) {
                            boolean srcAnc = curIsTgtAnc
                                ? isAncestor(srcRig, e.s.rootJoint(), prev.sourceRoot())
                                : isAncestor(srcRig, prev.sourceRoot(), e.s.rootJoint());
                            if (!srcAnc) { chainSplit = true; break; }
                        }
                    }
                }
                if (chainSplit) continue;
                usedT.add(e.t.jointId());
                usedS.add(e.s.rootJoint());
                matches.add(new MatchPair(e.s.rootJoint(), e.s.distalJoint(), e.t.jointId(), e.cost, e.cDist, e.sDist, e.sameSide));
            }
            var unmatched = primary.stream().map(TargetPart::jointId).filter(id -> !usedT.contains(id)).toList();
            // Pass 2 (residual direct-vertex match): if an unmatched source parent has at least one
            // child already matched in Pass 1 (e.g. Torso whose child Tail matched tail), evaluate
            // that parent using ONLY its own unconsumed direct vertices (never absorbing the child's
            // box). Enables multi-part torso/proximal-limb retargeting (e.g. Wither ribcage -> Torso)
            // without relaxing MAX_MATCH_COST or breaking existing 14 FIT_OK pairs.
            if (!unmatched.isEmpty()) {
                var srcMesh = source.mesh().value().orElseThrow();
                var resFramePts = srcMesh.vertices().stream().map(Mesh.Vertex::position).toList();
                var resSolidBoxes = new ArrayList<Box>();
                for (String sj : srcRig.parentFirst()) {
                    var op = new ArrayList<Vec3>();
                    for (var f : srcMesh.faces()) {
                        if (f.ownerJoint().value().filter(sj::equals).isPresent()) {
                            for (int vi : f.indices()) op.add(srcMesh.vertices().get(vi).position());
                        }
                    }
                    if (!op.isEmpty()) resSolidBoxes.add(boxOf(op));
                }
                var resFrame = solidCoreFrame(srcMesh, resSolidBoxes, resFramePts);
                var unmatchedTargetParts = primary.stream().filter(tp -> !usedT.contains(tp.jointId())).toList();
                var pass2Edges = new ArrayList<Edge>();
                for (String sj : srcRig.parentFirst()) {
                    if (usedS.contains(sj) || srcRig.byId().get(sj).parentId().isEmpty()) continue;
                    boolean hasMatchedChild = false;
                    for (String ch : srcRig.children().get(sj)) {
                        if (usedS.contains(ch)) { hasMatchedChild = true; break; }
                    }
                    if (!hasMatchedChild) continue;
                    var directPts = new ArrayList<Vec3>();
                    for (var f : srcMesh.faces()) {
                        if (f.ownerJoint().value().filter(sj::equals).isPresent()) {
                            for (int vi : f.indices()) directPts.add(srcMesh.vertices().get(vi).position());
                        }
                    }
                    if (directPts.isEmpty()) continue;
                    var dBox = boxOf(directPts);
                    var sr = new SourceRegion(sj, "", List.of(sj), directPts.size(),
                        dBox.min(), dBox.max(), normPoint(dBox.center(), resFrame), normSize(dBox, resFrame));
                    for (var tp : unmatchedTargetParts) {
                        boolean oppositeSide = Math.abs(tp.normCenter().x()) > 0.12 && Math.abs(sr.normCenter().x()) > 0.12
                            && tp.normCenter().x() * sr.normCenter().x() < 0.0;
                        boolean midLatMismatch = (Math.abs(tp.normCenter().x()) < 0.05 && Math.abs(sr.normCenter().x()) > 0.15)
                            || (Math.abs(sr.normCenter().x()) < 0.05 && Math.abs(tp.normCenter().x()) > 0.15);
                        if (oppositeSide || midLatMismatch) continue;
                        if (isFlatPlane(new Box(tp.min(), tp.max())) != isFlatPlane(dBox)) continue;
                        double cDist = tp.normCenter().subtract(sr.normCenter()).length();
                        double sDist = tp.normSize().subtract(sr.normSize()).length();
                        double cost = cDist + 0.5 * sDist;
                        if (cost <= MAX_MATCH_COST) pass2Edges.add(new Edge(sr, tp, cost, cDist, sDist, true));
                    }
                }
                pass2Edges.sort(Comparator.comparingDouble(Edge::cost));
                for (var e : pass2Edges) {
                    if (usedT.contains(e.t.jointId()) || usedS.contains(e.s.rootJoint())) continue;
                    // Enforce the same directed ancestry invariant in Pass 2 so a proximal limb
                    // cannot attach to a branch that is unrelated to its matched distal segment.
                    boolean chainSplit = false;
                    for (var prev : matches) {
                        boolean curIsAnc = isAncestor(srcRig, e.s.rootJoint(), prev.sourceRoot());
                        boolean prevIsAnc = isAncestor(srcRig, prev.sourceRoot(), e.s.rootJoint());
                        if (curIsAnc || prevIsAnc) {
                            String anc = curIsAnc ? e.s.rootJoint() : prev.sourceRoot();
                            if (!hubJoints.contains(anc)) {
                                boolean tgtAnc = curIsAnc
                                    ? isAncestor(tgtRig, e.t.jointId(), prev.targetJoint())
                                    : isAncestor(tgtRig, prev.targetJoint(), e.t.jointId());
                                // Allow flattened vanilla siblings sharing an unskinned root (e.g. Wither ribcage & tail).
                                boolean flatRootSib = tgtRig.byId().get(e.t.jointId()).parentId()
                                    .map(p -> tgtRig.byId().get(p).parentId().isEmpty()
                                        && tgtRig.byId().get(prev.targetJoint()).parentId().map(p::equals).orElse(false))
                                    .orElse(false);
                                if (!tgtAnc && !flatRootSib) { chainSplit = true; break; }
                            }
                        }
                        boolean curIsTgtAnc = isAncestor(tgtRig, e.t.jointId(), prev.targetJoint());
                        boolean prevIsTgtAnc = isAncestor(tgtRig, prev.targetJoint(), e.t.jointId());
                        if (curIsTgtAnc || prevIsTgtAnc) {
                            String tAnc = curIsTgtAnc ? e.t.jointId() : prev.targetJoint();
                            if (!tgtHubs.contains(tAnc)) {
                                boolean srcAnc = curIsTgtAnc
                                    ? isAncestor(srcRig, e.s.rootJoint(), prev.sourceRoot())
                                    : isAncestor(srcRig, prev.sourceRoot(), e.s.rootJoint());
                                if (!srcAnc) { chainSplit = true; break; }
                            }
                        }
                    }
                    if (chainSplit) continue;
                    usedT.add(e.t.jointId());
                    usedS.add(e.s.rootJoint());
                    matches.add(new MatchPair(e.s.rootJoint(), "", e.t.jointId(), e.cost, e.cDist, e.sDist, true));
                }
                unmatched = primary.stream().map(TargetPart::jointId).filter(id -> !usedT.contains(id)).toList();
            }
            double coverage = primary.isEmpty() ? 0.0 : (double) matches.size() / primary.size();

            String state;
            String reason;
            if (!conflicts.isEmpty()) {
                state = "VARIANT_CONFLICT_PENDING";
                reason = "conflicting overlapping target variants detected; partial matches remain diagnostic only";
            } else if (matches.isEmpty() || coverage < 0.5) {
                state = "NON_HOMOLOGOUS_PENDING";
                reason = "insufficient normalized-frame correspondence across primary target solids";
            } else if (!unmatched.isEmpty()) {
                state = "PARTIAL_BODY_DIAGNOSTIC_PENDING";
                reason = "partial primary solid coverage; unmatched solids remain pending";
            } else {
                state = "FULL_BODY_DIAGNOSTIC_PENDING";
                reason = "all primary target solids matched in normalized body frame; motion/semantic proof still required";
            }
            return new Result(state, reason, tParts, sRegs, matches, unmatched, conflicts, nested, coverage);
        } catch (IllegalArgumentException | ArithmeticException | NoSuchElementException ex) {
            return new Result("PENDING", "body matcher refusal: " + ex.getMessage(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 0.0);
        }
    }
}
