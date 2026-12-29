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

    public static List<TargetPart> classifyTarget(ModelSnapshot target) {
        var mesh = target.mesh().value().orElseThrow();
        var rig = mesh.rig();
        var allPts = mesh.vertices().stream().map(Mesh.Vertex::position).toList();
        var frame = boxOf(allPts);

        var boxes = new LinkedHashMap<String, Box>();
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
                faceCounts.put(jid, fc);
            }
        }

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
                double ov = b.overlapVolume(ob);
                if (ov <= EPS) continue;
                double ratioMin = ov / Math.min(vol, oVol);
                double ratioSelf = ov / vol;
                if (ratioMin > maxRatio) {
                    maxRatio = ratioMin;
                    maxWith = other;
                }
                // Check nested overlay/accessory strictly by enclosure or parent/child attachment.
                boolean isChildOfOther = rig.byId().get(jid).parentId().map(other::equals).orElse(false);
                if ((ob.encloses(b, 0.05) && oVol > vol * 1.05)
                    || (b.encloses(ob, 0.05) && vol > oVol * 1.05 && !isChildOfOther && ratioMin >= NESTED_OVERLAP_MIN)) {
                    if (b.encloses(ob, 0.05) && vol > oVol * 1.05) {
                        kind = PartKind.NESTED_ACCESSORY;
                        host = other;
                    }
                } else if (isChildOfOther && ratioSelf < NESTED_OVERLAP_MIN && vol < oVol * 0.5) {
                    kind = PartKind.NESTED_ACCESSORY;
                    host = other;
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
        var frame = boxOf(allPts);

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
            var box = skinnedBranches >= 2 ? boxOf(directPts) : boxOf(subPts);
            var joints = skinnedBranches >= 2 ? List.of(jid) : new ArrayList<>(sub);
            regions.add(new SourceRegion(jid, skinnedBranches >= 2 ? "" : distal, joints,
                skinnedBranches >= 2 ? directPts.size() : subPts.size(),
                box.min(), box.max(), normPoint(box.center(), frame), normSize(box, frame)));
        }
        return regions;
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
                    double cDist = tp.normCenter().subtract(sr.normCenter()).length();
                    double sDist = tp.normSize().subtract(sr.normSize()).length();
                    double cost = cDist + 0.5 * sDist;
                    if (cost <= MAX_MATCH_COST) {
                        edges.add(new Edge(sr, tp, cost, cDist, sDist, true));
                    }
                }
            }
            edges.sort(Comparator.comparingDouble(Edge::cost));

            var hubJoints = new HashSet<String>();
            for (var sr : sRegs) {
                if (sr.subtreeJoints().size() == 1) hubJoints.add(sr.rootJoint());
            }
            var usedT = new HashSet<String>();
            var usedS = new HashSet<String>();
            var matches = new ArrayList<MatchPair>();
            for (var e : edges) {
                if (usedT.contains(e.t.jointId()) || usedS.contains(e.s.rootJoint())) continue;
                // Graph-theoretic invariant: prevent splitting a single non-hub limb chain
                // (ancestor/descendant where the ancestor is NOT a multi-branch hub like chest/pelvis)
                // across two unrelated target parts (e.g. forearm mapped to a leg).
                boolean chainSplit = false;
                for (var prev : matches) {
                    boolean curIsAnc = isAncestor(srcRig, e.s.rootJoint(), prev.sourceRoot());
                    boolean prevIsAnc = isAncestor(srcRig, prev.sourceRoot(), e.s.rootJoint());
                    if (!curIsAnc && !prevIsAnc) continue;
                    String anc = curIsAnc ? e.s.rootJoint() : prev.sourceRoot();
                    if (hubJoints.contains(anc)) continue;
                    boolean tgtAnc = isAncestor(tgtRig, e.t.jointId(), prev.targetJoint())
                        || isAncestor(tgtRig, prev.targetJoint(), e.t.jointId());
                    if (!tgtAnc) { chainSplit = true; break; }
                }
                if (chainSplit) continue;
                usedT.add(e.t.jointId());
                usedS.add(e.s.rootJoint());
                matches.add(new MatchPair(e.s.rootJoint(), e.s.distalJoint(), e.t.jointId(), e.cost, e.cDist, e.sDist, e.sameSide));
            }
            var unmatched = primary.stream().map(TargetPart::jointId).filter(id -> !usedT.contains(id)).toList();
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
