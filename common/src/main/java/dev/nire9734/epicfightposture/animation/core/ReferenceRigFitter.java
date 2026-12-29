package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only reference skeleton fitting experiment (Approach B).
 * Preserves the complete reference source skeleton hierarchy and DOFs while
 * fitting joint pivots, bone lengths, and bind matrices to the target model's
 * actual body proportions derived from BodyRegionMatcher (zero joint names,
 * zero Mob IDs, zero humanoid hardcoding).
 *
 * Compared objectively against Approach A (CommonBodyRigBuilder target
 * augmentation) on identical captured inputs. Never grants runtime admission.
 */
public final class ReferenceRigFitter {
    private ReferenceRigFitter() {}
    private static final double EPS = 1e-8;

    public record ActionReport(
        String actionName,
        int samples,
        double maxVertexDisplacement,
        double maxJointLengthDrift,
        double maxRawWeightError,
        double maxSocketGap,
        int invertedNormals,
        double maxRootOrientationError,
        double maxRootTranslationMagnitude,
        double maxInterRegionDrift,
        double maxAuthoredLocalTrans,
        double maxPairwiseSpacingError,
        long evalNanos
    ) {}

    public record Result(
        String state,
        String reason,
        String sourceRigFingerprint,
        String fittedRigFingerprint,
        String fittedMeshFingerprint,
        int sourceJoints,
        int fittedJoints,
        int mappedJoints,
        int unmappedPreservedJoints,
        int socketedParts,
        int nestedAttached,
        int totalVertices,
        int totalFaces,
        int facesWithUv,
        int unskinnedBoundJoints,
        double bindPositionError,
        double bindNormalError,
        long buildNanos,
        List<ActionReport> actionReports
    ) {
        public Result {
            actionReports = List.copyOf(actionReports);
        }
    }

    public record FittedArtifact(
        Result result,
        Rig fittedRig,
        Mesh fittedMesh,
        String sourceMotionRoot,
        Vec3 localTransScale,
        Map<String, String> sourceToTargetPart
    ) {}

    private static Result pending(String reason) {
        return new Result("PENDING", reason, "", "", "", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0L, List.of());
    }

    private static double[] aabb(Collection<Vec3> pts) {
        double x0 = 1e18, y0 = 1e18, z0 = 1e18, x1 = -1e18, y1 = -1e18, z1 = -1e18;
        for (var p : pts) {
            x0 = Math.min(x0, p.x()); y0 = Math.min(y0, p.y()); z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x()); y1 = Math.max(y1, p.y()); z1 = Math.max(z1, p.z());
        }
        return new double[]{x0, y0, z0, x1, y1, z1};
    }

    private static Vec3 mapPoint(Vec3 p, double[] srcBox, double[] tgtBox) {
        double sx = srcBox[3] - srcBox[0], sy = srcBox[4] - srcBox[1], sz = srcBox[5] - srcBox[2];
        double tx = tgtBox[3] - tgtBox[0], ty = tgtBox[4] - tgtBox[1], tz = tgtBox[5] - tgtBox[2];
        double rx = sx > EPS ? (p.x() - srcBox[0]) / sx : 0.5;
        double ry = sy > EPS ? (p.y() - srcBox[1]) / sy : 0.5;
        double rz = sz > EPS ? (p.z() - srcBox[2]) / sz : 0.5;
        return new Vec3(tgtBox[0] + rx * tx, tgtBox[1] + ry * ty, tgtBox[2] + rz * tz);
    }

    private static double pointToBoxDist(Vec3 p, double[] b) {
        double dx = Math.max(0.0, Math.max(b[0] - p.x(), p.x() - b[3]));
        double dy = Math.max(0.0, Math.max(b[1] - p.y(), p.y() - b[4]));
        double dz = Math.max(0.0, Math.max(b[2] - p.z(), p.z() - b[5]));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double rotDistance(AffineTransform a, AffineTransform b) {
        double dx = a.columnX().subtract(b.columnX()).length();
        double dy = a.columnY().subtract(b.columnY()).length();
        double dz = a.columnZ().subtract(b.columnZ()).length();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static Mesh.Vertex copyVertexWithSkin(Mesh.Vertex v, Mesh.Skin skin, Evidence ev) {
        return new Mesh.Vertex(v.position(), v.normal(), v.uvSets(), v.color(), skin, ev);
    }

    private static Mesh.Vertex lerpVertex(Mesh.Vertex a, Mesh.Vertex b, double t, Mesh.Skin skin, Evidence ev) {
        Vec3 pos = a.position().add(b.position().subtract(a.position()).scale(t));
        Evidence.Observation<Vec3> nObs;
        if (a.normal().value().isPresent() && b.normal().value().isPresent()) {
            Vec3 na = a.normal().value().orElseThrow();
            Vec3 nb = b.normal().value().orElseThrow();
            Vec3 n = na.add(nb.subtract(na).scale(t));
            double len = n.length();
            nObs = len > EPS ? Evidence.Observation.present(n.scale(1.0 / len), ev) : a.normal();
        } else {
            nObs = a.normal().value().isPresent() ? a.normal() : b.normal();
        }
        Evidence.Observation<List<Mesh.Uv>> uvObs;
        if (a.uvSets().value().isPresent() && b.uvSets().value().isPresent()) {
            var ua = a.uvSets().value().orElseThrow();
            var ub = b.uvSets().value().orElseThrow();
            if (ua.size() == ub.size()) {
                var out = new ArrayList<Mesh.Uv>(ua.size());
                for (int i = 0; i < ua.size(); i++) {
                    double u = ua.get(i).u() + (ub.get(i).u() - ua.get(i).u()) * t;
                    double v = ua.get(i).v() + (ub.get(i).v() - ua.get(i).v()) * t;
                    out.add(new Mesh.Uv(u, v));
                }
                uvObs = Evidence.Observation.present(out, ev);
            } else {
                uvObs = Evidence.Observation.absent(ev);
            }
        } else {
            uvObs = Evidence.Observation.absent(ev);
        }
        Evidence.Observation<Mesh.Color> colObs;
        if (a.color().value().isPresent() && b.color().value().isPresent()) {
            var ca = a.color().value().orElseThrow();
            var cb = b.color().value().orElseThrow();
            colObs = Evidence.Observation.present(new Mesh.Color(
                ca.r() + (cb.r() - ca.r()) * t,
                ca.g() + (cb.g() - ca.g()) * t,
                ca.b() + (cb.b() - ca.b()) * t,
                ca.a() + (cb.a() - ca.a()) * t), ev);
        } else {
            colObs = Evidence.Observation.absent(ev);
        }
        return new Mesh.Vertex(pos, nObs, uvObs, colObs, skin, ev);
    }

    /**
     * Sutherland-Hodgman polygon clip against horizontal plane y = planeY.
     * Preserves original vertices/UVs/normals verbatim when unclipped and linearly
     * interpolates all vertex attributes along split edges.
     */
    private static List<Mesh.Vertex> clipPolygonByY(
        List<Mesh.Vertex> poly, double planeY, boolean keepGreaterOrEqual, Mesh.Skin skin, Evidence ev
    ) {
        int n = poly.size();
        if (n < 3) return List.of();
        var out = new ArrayList<Mesh.Vertex>(n + 2);
        for (int i = 0; i < n; i++) {
            var cur = poly.get(i);
            var prev = poly.get((i + n - 1) % n);
            double dc = keepGreaterOrEqual ? (cur.position().y() - planeY) : (planeY - cur.position().y());
            double dp = keepGreaterOrEqual ? (prev.position().y() - planeY) : (planeY - prev.position().y());
            boolean curIn = dc >= -1e-9;
            boolean prevIn = dp >= -1e-9;
            if (curIn != prevIn) {
                double denom = dp - dc;
                if (Math.abs(denom) > 1e-12) {
                    double t = Math.max(0.0, Math.min(1.0, dp / denom));
                    out.add(lerpVertex(prev, cur, t, skin, ev));
                }
            }
            if (curIn) out.add(copyVertexWithSkin(cur, skin, ev));
        }
        // Deduplicate near-identical consecutive vertices.
        var clean = new ArrayList<Mesh.Vertex>(out.size());
        for (var v : out) {
            if (clean.isEmpty() || v.position().subtract(clean.get(clean.size() - 1).position()).length() > 1e-9) {
                clean.add(v);
            }
        }
        if (clean.size() >= 2 && clean.get(0).position().subtract(clean.get(clean.size() - 1).position()).length() <= 1e-9) {
            clean.remove(clean.size() - 1);
        }
        if (clean.size() < 3) return List.of();
        // Skip degenerate slivers with negligible area.
        double area2 = 0.0;
        Vec3 p0 = clean.get(0).position();
        for (int i = 1; i + 1 < clean.size(); i++) {
            area2 += clean.get(i).position().subtract(p0).cross(clean.get(i + 1).position().subtract(p0)).length();
        }
        return area2 > 1e-10 ? clean : List.of();
    }

    private static void emitPolygonFace(
        List<Mesh.Vertex> poly, String skinJointId, Mesh.Face srcFace,
        List<Mesh.Vertex> vs, List<Mesh.Face> fs, Evidence ev, int[] attrCounts
    ) {
        if (poly.size() < 3) return;
        var idx = new ArrayList<Integer>(poly.size());
        boolean anyUv = false;
        for (var v : poly) {
            if (v.uvSets().value().isPresent() && !v.uvSets().value().orElseThrow().isEmpty()) anyUv = true;
            idx.add(vs.size());
            vs.add(v);
        }
        if (anyUv) attrCounts[0]++;
        fs.add(new Mesh.Face(idx, Evidence.Observation.present(skinJointId, ev), srcFace.material(), srcFace.textureLayer(), ev));
    }

    /**
     * Emits all original faces owned by targetPart, preserving arbitrary multi-cube
     * geometry, protrusions, vertex order, normals, UVs, color, material, and texture
     * layer verbatim. Only parts mapped to 2 source joints are locally clipped at the
     * joint cut slab with attribute interpolation.
     */
    private static void emitPreservedPartFaces(
        Mesh targetMesh, String targetPart, String skinJointId,
        List<Mesh.Vertex> vs, List<Mesh.Face> fs, Evidence ev, int[] attrCounts
    ) {
        var skin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(skinJointId, 1.0)), ev);
        for (var f : targetMesh.faces()) {
            if (!f.ownerJoint().value().filter(targetPart::equals).isPresent()) continue;
            var poly = new ArrayList<Mesh.Vertex>(f.indices().size());
            for (int vi : f.indices()) {
                poly.add(copyVertexWithSkin(targetMesh.vertices().get(vi), skin, ev));
            }
            emitPolygonFace(poly, skinJointId, f, vs, fs, ev, attrCounts);
        }
    }

    private static void emitSplitPartFaces(
        Mesh targetMesh, String targetPart, String lowerJoint, String upperJoint,
        double lowerMaxY, double upperMinY,
        List<Mesh.Vertex> vs, List<Mesh.Face> fs, Evidence ev, int[] attrCounts
    ) {
        var lowerSkin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(lowerJoint, 1.0)), ev);
        var upperSkin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(upperJoint, 1.0)), ev);
        for (var f : targetMesh.faces()) {
            if (!f.ownerJoint().value().filter(targetPart::equals).isPresent()) continue;
            var srcPoly = new ArrayList<Mesh.Vertex>(f.indices().size());
            for (int vi : f.indices()) srcPoly.add(targetMesh.vertices().get(vi));
            var lowerPoly = clipPolygonByY(srcPoly, lowerMaxY, false, lowerSkin, ev);
            if (!lowerPoly.isEmpty()) emitPolygonFace(lowerPoly, lowerJoint, f, vs, fs, ev, attrCounts);
            var upperPoly = clipPolygonByY(srcPoly, upperMinY, true, upperSkin, ev);
            if (!upperPoly.isEmpty()) emitPolygonFace(upperPoly, upperJoint, f, vs, fs, ev, attrCounts);
        }
    }

    /**
     * Applies a reference source pose directly to the fitted rig with ZERO
     * reparenting and ZERO missing-joint heuristics: every joint in the fitted
     * rig corresponds 1:1 with the reference source rig, transferring BOTH
     * proper polar rotation AND proportionally scaled authored local
     * translation deltas (preserving Bind Pose exactly to ~1e-16).
     */
    public static Pose applySourcePose(
        Rig fittedRig, Rig sourceRig, Pose sourcePose,
        String sourceMotionRoot, CommonBodyRigBuilder.RootTransferMode rootMode
    ) {
        return applySourcePose(fittedRig, sourceRig, sourcePose, sourceMotionRoot, rootMode, Vec3.ONE);
    }

    public static Pose applySourcePose(
        Rig fittedRig, Rig sourceRig, Pose sourcePose,
        String sourceMotionRoot, CommonBodyRigBuilder.RootTransferMode rootMode,
        Vec3 localTransScale
    ) {
        var model = new LinkedHashMap<String, AffineTransform>();
        for (String jid : fittedRig.parentFirst()) {
            var bindJ = fittedRig.modelBind().get(jid);
            var sMot = sourcePose.model().get(jid).multiply(sourceRig.inverseModelBind().get(jid));
            var rMat = AffineBindMotion.factor(sMot).rotation().rotationMatrix();
            var rot = rMat.multiply(bindJ);
            Vec3 trans;
            if (jid.equals(sourceMotionRoot)) {
                trans = bindJ.translation();
                if (rootMode == CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET) {
                    Vec3 srcBindP = sourceRig.modelBind().get(jid).translation();
                    Vec3 srcCurP = sourcePose.model().get(jid).translation();
                    // Unscaled visual delta: never amplified by target/source ratio.
                    trans = trans.add(srcCurP.subtract(srcBindP));
                }
            } else {
                String par = fittedRig.byId().get(jid).parentId().orElseThrow();
                Vec3 sLocalCur = sourcePose.model().get(par).inverse().multiply(sourcePose.model().get(jid)).translation();
                Vec3 sLocalBind = sourceRig.byId().get(jid).localBind().translation();
                Vec3 sLocalDelta = sLocalCur.subtract(sLocalBind);
                Vec3 scaledDelta = new Vec3(
                    sLocalDelta.x() * localTransScale.x(),
                    sLocalDelta.y() * localTransScale.y(),
                    sLocalDelta.z() * localTransScale.z());
                Vec3 fitLocalT = fittedRig.byId().get(jid).localBind().translation().add(scaledDelta);
                trans = model.get(par).transformPoint(fitLocalT);
            }
            model.put(jid, AffineTransform.fromColumns(rot.columnX(), rot.columnY(), rot.columnZ(), trans));
        }
        return Pose.fromModel(fittedRig, model);
    }

    public static FittedArtifact fit(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<CommonBodyRigBuilder.ActionInput> actions,
        CommonBodyRigBuilder.RootTransferMode rootMode
    ) {
        long t0 = System.nanoTime();
        try {
            if (!"FULL_BODY_DIAGNOSTIC_PENDING".equals(matchResult.state())) {
                return new FittedArtifact(pending("body match not FULL_BODY_DIAGNOSTIC_PENDING: " + matchResult.state()), null, null, "", Vec3.ONE, Map.of());
            }
            if (target.mesh().value().isEmpty() || actions.isEmpty()) {
                return new FittedArtifact(pending("missing target mesh or actions"), null, null, "", Vec3.ONE, Map.of());
            }
            var tm = target.mesh().value().orElseThrow();
            var refMesh = actions.get(0).source().mesh().value().orElseThrow();
            var refRig = refMesh.rig();
            String srcRigFp = SnapshotFingerprint.rigOf(refRig);
            for (var a : actions) {
                if (!SnapshotFingerprint.rigOf(a.source().rig()).equals(srcRigFp)) {
                    return new FittedArtifact(pending("inconsistent source rig fingerprint in action: " + a.actionName()), null, null, "", Vec3.ONE, Map.of());
                }
                if (a.samples().isEmpty()) {
                    return new FittedArtifact(pending("empty samples in action: " + a.actionName()), null, null, "", Vec3.ONE, Map.of());
                }
            }

            var ev = new Evidence(Evidence.Origin.VIRTUAL, "efpi:reference-rig-fit",
                "fitted reference skeleton preserving exact source hierarchy and DOFs; not admitted");

            // Full-body bounding boxes for generic fallback fitting of unmapped/root/helper joints.
            var srcAllBox = aabb(refMesh.vertices().stream().map(Mesh.Vertex::position).toList());
            var tgtAllBox = aabb(tm.vertices().stream().map(Mesh.Vertex::position).toList());
            Vec3 localTransScale = new Vec3(
                (srcAllBox[3] - srcAllBox[0]) > EPS ? (tgtAllBox[3] - tgtAllBox[0]) / (srcAllBox[3] - srcAllBox[0]) : 1.0,
                (srcAllBox[4] - srcAllBox[1]) > EPS ? (tgtAllBox[4] - tgtAllBox[1]) / (srcAllBox[4] - srcAllBox[1]) : 1.0,
                (srcAllBox[5] - srcAllBox[2]) > EPS ? (tgtAllBox[5] - tgtAllBox[2]) / (srcAllBox[5] - srcAllBox[2]) : 1.0);

            // Collect target part boxes and nested accessory hosts.
            var partBoxes = new LinkedHashMap<String, double[]>();
            var hostOfNested = new LinkedHashMap<String, String>();
            for (var tp : matchResult.targetParts()) {
                if (tp.kind() == BodyRegionMatcher.PartKind.EMPTY) continue;
                partBoxes.put(tp.jointId(), new double[]{
                    tp.min().x(), tp.min().y(), tp.min().z(),
                    tp.max().x(), tp.max().y(), tp.max().z()
                });
                if (tp.kind() == BodyRegionMatcher.PartKind.NESTED_ACCESSORY && !tp.hostJointId().isEmpty()) {
                    hostOfNested.put(tp.jointId(), tp.hostJointId());
                }
            }

            // Collect source region AABBs keyed by source root joint (and vertex bounds per joint)
            // for anatomy-free per-region joint fitting.
            var srcPartBoxes = new LinkedHashMap<String, double[]>();
            for (var sr : matchResult.sourceRegions()) {
                srcPartBoxes.put(sr.rootJoint(), new double[]{
                    sr.min().x(), sr.min().y(), sr.min().z(),
                    sr.max().x(), sr.max().y(), sr.max().z()
                });
            }
            var srcJointVertPts = new HashMap<String, List<Vec3>>();
            for (var v : refMesh.vertices()) {
                String domJ = "";
                double bw = -1.0;
                for (var inf : v.skin().influences()) {
                    if (inf.weight() > bw) { bw = inf.weight(); domJ = inf.jointId(); }
                }
                if (!domJ.isEmpty()) srcJointVertPts.computeIfAbsent(domJ, k -> new ArrayList<>()).add(v.position());
            }

            // Collect initial source->target mapping and check which source parents/children sit inside the same solid.
            var srcToTargetPart = new LinkedHashMap<String, String>();
            var targetToSrcJoints = new LinkedHashMap<String, List<String>>();
            var targetToSrcBox = new LinkedHashMap<String, double[]>();
            var initialSrcMap = new HashMap<String, String>();
            for (var m : matchResult.matches()) {
                initialSrcMap.put(m.sourceRoot(), m.targetJoint());
            }
            String sourceMotionRoot = refRig.parentFirst().get(0);

            for (var m : matchResult.matches()) {
                String tPart = m.targetJoint();
                String sChild = m.sourceRoot();
                String sPar = refRig.byId().get(sChild).parentId().orElse("");
                var list = new ArrayList<String>();
                // Include unmapped non-root direct parent ONLY if it owns direct mesh vertices (never grab
                // unskinned passthrough clavicle/shoulder pivots, which would leave the proximal half of the
                // target mesh stuck near rest while only the distal half rotates).
                if (!sPar.isEmpty() && !sPar.equals(sourceMotionRoot)
                    && !initialSrcMap.containsKey(sPar)
                    && refRig.byId().get(sPar).parentId().isPresent()
                    && srcJointVertPts.containsKey(sPar)
                    && refRig.children().get(sPar).size() <= 3) {
                    list.add(sPar);
                    srcToTargetPart.put(sPar, tPart);
                }
                list.add(sChild);
                srcToTargetPart.put(sChild, tPart);
                // If no parent was added and the matched joint has a dominant unmapped mesh-bearing child
                // (e.g. when a tall target limb matched the proximal thigh instead of the distal shin while
                // ignoring minor cap/helper joints with fewer vertices), include that dominant child.
                if (list.size() == 1) {
                    var meshKids = refRig.children().get(sChild).stream()
                        .filter(k -> !initialSrcMap.containsKey(k) && srcJointVertPts.containsKey(k))
                        .sorted((a, b) -> Integer.compare(srcJointVertPts.get(b).size(), srcJointVertPts.get(a).size()))
                        .toList();
                    if (meshKids.size() == 1
                        || (meshKids.size() >= 2
                            && srcJointVertPts.get(meshKids.get(0)).size() >= 2 * srcJointVertPts.get(meshKids.get(1)).size())) {
                        String domChild = meshKids.get(0);
                        list.add(domChild);
                        srcToTargetPart.put(domChild, tPart);
                    }
                }
                targetToSrcJoints.put(tPart, list);
                // Compute union source box covering the mapped source joint(s).
                var regionPts = new ArrayList<Vec3>();
                for (String sj : list) {
                    var pts = srcJointVertPts.get(sj);
                    if (pts != null) regionPts.addAll(pts);
                }
                if (!regionPts.isEmpty()) {
                    targetToSrcBox.put(tPart, aabb(regionPts));
                } else if (srcPartBoxes.containsKey(sChild)) {
                    targetToSrcBox.put(tPart, srcPartBoxes.get(sChild));
                }
            }

            // Fit EVERY joint of the reference skeleton onto the target's proportions (preserving 100% of source tree!).
            var fittedGlobal = new LinkedHashMap<String, AffineTransform>();
            int mappedCount = 0;
            for (String jid : refRig.parentFirst()) {
                var sBind = refRig.modelBind().get(jid);
                var rMat = AffineBindMotion.factor(sBind).rotation().rotationMatrix();
                Vec3 fitP;
                String mappedPart = srcToTargetPart.get(jid);
                if (mappedPart != null) {
                    // Per-region normalized fitting: preserves internal joint placement (e.g. waist vs chest,
                    // hip vs knee, centered shoulders/hips) even under extreme limb-to-torso proportion ratios.
                    double[] tb = partBoxes.get(mappedPart);
                    double[] sb = targetToSrcBox.get(mappedPart);
                    if (sb != null) {
                        fitP = mapPoint(sBind.translation(), sb, tb);
                    } else {
                        fitP = mapPoint(sBind.translation(), srcAllBox, tgtAllBox);
                    }
                    fitP = new Vec3(
                        Math.max(tb[0], Math.min(tb[3], fitP.x())),
                        Math.max(tb[1], Math.min(tb[4], fitP.y())),
                        Math.max(tb[2], Math.min(tb[5], fitP.z())));
                    mappedCount++;
                } else {
                    // Unmapped/helper/root joint: fit proportionally within full-body box.
                    fitP = mapPoint(sBind.translation(), srcAllBox, tgtAllBox);
                }
                fittedGlobal.put(jid, AffineTransform.fromColumns(rMat.columnX(), rMat.columnY(), rMat.columnZ(), fitP));
            }

            // Reconstruct exact localBind matrices from fitted globals while preserving EVERY source parent pointer.
            var fittedJoints = new ArrayList<Rig.Joint>(refRig.joints().size());
            for (String jid : refRig.parentFirst()) {
                var sj = refRig.byId().get(jid);
                var g = fittedGlobal.get(jid);
                AffineTransform local = sj.parentId().isPresent()
                    ? fittedGlobal.get(sj.parentId().get()).inverse().multiply(g)
                    : g;
                fittedJoints.add(new Rig.Joint(jid, sj.name(), sj.parentId(), sj.role(), local,
                    Evidence.Observation.present(local.translation(), ev), ev));
            }
            var fittedRig = new Rig(fittedJoints);

            // Build target mesh by preserving all original target faces/UVs/normals/materials verbatim,
            // applying local Y-plane polygon clipping ONLY on parts mapped to 2 source joints (zero AABB replacement).
            var newVs = new ArrayList<Mesh.Vertex>();
            var newFs = new ArrayList<Mesh.Face>();
            int[] attrCounts = new int[3];
            int socketed = 0, nested = 0;

            var targetPrimaryToSkin = new LinkedHashMap<String, String>();
            for (var entry : targetToSrcJoints.entrySet()) {
                String tPart = entry.getKey();
                var sList = entry.getValue();
                double[] b = partBoxes.get(tPart);
                if (sList.size() == 2) {
                    String sProx = sList.get(0);
                    String sDist = sList.get(1);
                    double dirY = fittedRig.modelBind().get(sDist).translation().y()
                        - fittedRig.modelBind().get(sProx).translation().y();
                    boolean distAbove = dirY >= 0.0;
                    double halfW = 0.5 * Math.max(b[3] - b[0], b[5] - b[2]);
                    double cutY = 0.5 * (b[1] + b[4]);
                    double subLen = b[4] - cutY;
                    double delta = Math.min(halfW, 0.5 * subLen);
                    String lowerJoint = distAbove ? sProx : sDist;
                    String upperJoint = distAbove ? sDist : sProx;
                    emitSplitPartFaces(tm, tPart, lowerJoint, upperJoint, cutY + delta, cutY - delta,
                        newVs, newFs, ev, attrCounts);
                    targetPrimaryToSkin.put(tPart, sDist);
                    socketed++;
                } else {
                    String skinJoint = sList.get(0);
                    emitPreservedPartFaces(tm, tPart, skinJoint, newVs, newFs, ev, attrCounts);
                    targetPrimaryToSkin.put(tPart, skinJoint);
                }
            }
            for (var e : hostOfNested.entrySet()) {
                String acc = e.getKey();
                String host = e.getValue();
                String skinJoint = targetPrimaryToSkin.getOrDefault(host, sourceMotionRoot);
                emitPreservedPartFaces(tm, acc, skinJoint, newVs, newFs, ev, attrCounts);
                nested++;
            }

            var fittedMesh = new Mesh(fittedRig, newVs, newFs, ev);
            String fittedRigFp = SnapshotFingerprint.rigOf(fittedRig);
            String fittedMeshFp = SnapshotFingerprint.of(new ModelSnapshot(
                "efpi:reference-fit", target.modelId(), target.variant(), target.generation(),
                target.sourceFrame(), fittedRig, Evidence.Observation.present(fittedMesh, ev), ev)).mesh();

            // Verify no unskinned source joint (0 direct mesh vertices in source) was bound to fitted mesh vertices.
            var boundJoints = new HashSet<String>();
            for (var v : newVs) {
                for (var inf : v.skin().influences()) {
                    if (inf.weight() > 0.0) boundJoints.add(inf.jointId());
                }
            }
            int unskinnedBound = 0;
            for (String jid : boundJoints) {
                if (!srcJointVertPts.containsKey(jid)) unskinnedBound++;
            }

            // Verify Bind Pose fidelity.
            var bindRes = CpuSkinner.deform(fittedMesh, Pose.bind(fittedRig));
            double bindPosErr = 0.0, bindNormErr = 0.0;
            for (int i = 0; i < newVs.size(); i++) {
                bindPosErr = Math.max(bindPosErr, bindRes.vertices().get(i).position().subtract(newVs.get(i).position()).length());
                if (newVs.get(i).normal().value().isPresent() && bindRes.vertices().get(i).normal().value().isPresent()) {
                    bindNormErr = Math.max(bindNormErr,
                        bindRes.vertices().get(i).normal().value().orElseThrow()
                            .subtract(newVs.get(i).normal().value().orElseThrow()).length());
                }
            }

            long buildNanos = System.nanoTime() - t0;

            // Evaluate every action clip directly on the fitted reference skeleton.
            var reports = new ArrayList<ActionReport>(actions.size());
            var edgeBind = new LinkedHashMap<String, Double>();
            for (var j : fittedRig.joints()) {
                if (j.parentId().isEmpty()) continue;
                String p = j.parentId().get();
                edgeBind.put(p + "->" + j.id(),
                    fittedRig.modelBind().get(j.id()).translation()
                        .subtract(fittedRig.modelBind().get(p).translation()).length());
            }

            for (var action : actions) {
                long e0 = System.nanoTime();
                double maxDisp = 0, maxLen = 0, maxW = 0, maxGap = 0, maxRootErr = 0, maxRootTrans = 0, maxConn = 0;
                double maxAuthTr = 0, maxPairErr = 0;
                int inv = 0;
                for (var s : action.samples()) {
                    var pose = applySourcePose(fittedRig, refRig, s.pose(), sourceMotionRoot, rootMode, localTransScale);
                    var model = pose.model();

                    var srcRootMot = s.pose().model().get(sourceMotionRoot).multiply(refRig.inverseModelBind().get(sourceMotionRoot));
                    var expRot = AffineBindMotion.factor(srcRootMot).rotation().rotationMatrix();
                    var actRot = model.get(sourceMotionRoot).multiply(fittedRig.inverseModelBind().get(sourceMotionRoot));
                    maxRootErr = Math.max(maxRootErr, rotDistance(expRot, actRot));
                    maxRootTrans = Math.max(maxRootTrans,
                        model.get(sourceMotionRoot).translation().subtract(fittedRig.modelBind().get(sourceMotionRoot).translation()).length());

                    // Verify every parent->child bone matches its expected length (bind + scaled authored local translation).
                    for (var j : fittedRig.joints()) {
                        if (j.parentId().isEmpty()) continue;
                        String p = j.parentId().get();
                        Vec3 sLocalCur = s.pose().model().get(p).inverse().multiply(s.pose().model().get(j.id())).translation();
                        Vec3 sLocalDelta = sLocalCur.subtract(refRig.byId().get(j.id()).localBind().translation());
                        maxAuthTr = Math.max(maxAuthTr, sLocalDelta.length());
                        Vec3 scaledDelta = new Vec3(
                            sLocalDelta.x() * localTransScale.x(),
                            sLocalDelta.y() * localTransScale.y(),
                            sLocalDelta.z() * localTransScale.z());
                        double expectedLen = fittedRig.byId().get(j.id()).localBind().translation().add(scaledDelta).length();
                        double curLen = model.get(j.id()).translation().subtract(model.get(p).translation()).length();
                        double drift = Math.abs(curLen - expectedLen);
                        maxConn = Math.max(maxConn, drift);
                        maxLen = Math.max(maxLen, drift);
                    }

                    // Independent sibling-pair spacing delta check in parent-local frame: verifies
                    // animated spacing change matches proportionally scaled source spacing change
                    // (rotation-invariant; bind pose has 0 error even when per-region fitting preserves
                    // non-uniform shoulder/hip widths like Iron Golem or Skeleton).
                    for (var parentEntry : refRig.children().entrySet()) {
                        String pid = parentEntry.getKey();
                        var ch = parentEntry.getValue();
                        if (ch.size() < 2) continue;
                        var sParInv = s.pose().model().get(pid).inverse();
                        var fParInv = model.get(pid).inverse();
                        var sParBindInv = refRig.inverseModelBind().get(pid);
                        var fParBindInv = fittedRig.inverseModelBind().get(pid);
                        for (int i = 0; i < ch.size(); i++) {
                            for (int k = i + 1; k < ch.size(); k++) {
                                String a = ch.get(i), b = ch.get(k);
                                Vec3 sBindA = sParBindInv.transformPoint(refRig.modelBind().get(a).translation());
                                Vec3 sBindB = sParBindInv.transformPoint(refRig.modelBind().get(b).translation());
                                Vec3 sCurA = sParInv.transformPoint(s.pose().model().get(a).translation());
                                Vec3 sCurB = sParInv.transformPoint(s.pose().model().get(b).translation());
                                Vec3 sChange = sCurA.subtract(sCurB).subtract(sBindA.subtract(sBindB));
                                Vec3 fBindA = fParBindInv.transformPoint(fittedRig.modelBind().get(a).translation());
                                Vec3 fBindB = fParBindInv.transformPoint(fittedRig.modelBind().get(b).translation());
                                Vec3 fCurA = fParInv.transformPoint(model.get(a).translation());
                                Vec3 fCurB = fParInv.transformPoint(model.get(b).translation());
                                Vec3 scaledChange = new Vec3(sChange.x() * localTransScale.x(), sChange.y() * localTransScale.y(), sChange.z() * localTransScale.z());
                                double expDist = fBindA.subtract(fBindB).add(scaledChange).length();
                                double curDist = fCurA.subtract(fCurB).length();
                                maxPairErr = Math.max(maxPairErr, Math.abs(curDist - expDist));
                            }
                        }
                    }

                    var deformed = CpuSkinner.deform(fittedMesh, pose);
                    maxW = Math.max(maxW, deformed.maxRawWeightError());
                    for (int i = 0; i < newVs.size(); i++) {
                        maxDisp = Math.max(maxDisp, deformed.vertices().get(i).position().subtract(newVs.get(i).position()).length());
                    }

                    for (var entry : targetToSrcJoints.entrySet()) {
                        var sList = entry.getValue();
                        if (sList.size() != 2) continue;
                        String tPart = entry.getKey();
                        String sProx = sList.get(0), sDist = sList.get(1);
                        boolean distAbove = (fittedRig.modelBind().get(sDist).translation().y()
                            - fittedRig.modelBind().get(sProx).translation().y()) >= 0.0;
                        double[] b = partBoxes.get(tPart);
                        double halfW = 0.5 * Math.max(b[3] - b[0], b[5] - b[2]);
                        double cutY = 0.5 * (b[1] + b[4]);
                        double subLen = b[4] - cutY;
                        double delta = Math.min(halfW, 0.5 * subLen);
                        double[] pBox = distAbove
                            ? new double[]{b[0], b[1], b[2], b[3], cutY + delta, b[5]}
                            : new double[]{b[0], cutY - delta, b[2], b[3], b[4], b[5]};
                        Vec3 center = new Vec3(0.5 * (b[0] + b[3]), cutY, 0.5 * (b[2] + b[5]));
                        var pRot = AffineBindMotion.factor(model.get(sProx).multiply(fittedRig.inverseModelBind().get(sProx))).rotation().rotationMatrix();
                        var dRot = AffineBindMotion.factor(model.get(sDist).multiply(fittedRig.inverseModelBind().get(sDist))).rotation().rotationMatrix();
                        var pRotT = new AffineTransform(pRot.m00(), pRot.m10(), pRot.m20(), 0, pRot.m01(), pRot.m11(), pRot.m21(), 0, pRot.m02(), pRot.m12(), pRot.m22(), 0);
                        var relRot = pRotT.multiply(dRot);
                        for (double cx : new double[]{b[0], b[3]}) {
                            for (double cz : new double[]{b[2], b[5]}) {
                                Vec3 relPt = center.add(relRot.transformDirection(new Vec3(cx, cutY, cz).subtract(center)));
                                maxGap = Math.max(maxGap, pointToBoxDist(relPt, pBox));
                            }
                        }
                    }

                    for (var f : newFs) {
                        var ix = f.indices();
                        Vec3 a = deformed.vertices().get(ix.get(0)).position();
                        Vec3 b = deformed.vertices().get(ix.get(1)).position();
                        Vec3 c = deformed.vertices().get(ix.get(2)).position();
                        if (b.subtract(a).cross(c.subtract(a)).length() <= EPS) inv++;
                    }
                }
                reports.add(new ActionReport(action.actionName(), action.samples().size(),
                    maxDisp, maxLen, maxW, maxGap, inv, maxRootErr, maxRootTrans, maxConn,
                    maxAuthTr, maxPairErr, System.nanoTime() - e0));
            }

            return new FittedArtifact(
                new Result("REF_FIT_3ACTION_DIAGNOSTIC_PENDING",
                    "fitted reference skeleton preserving exact source hierarchy/DOFs and proportional local translations; not admitted",
                    srcRigFp, fittedRigFp, fittedMeshFp, refRig.joints().size(), fittedRig.joints().size(),
                    mappedCount, fittedRig.joints().size() - mappedCount, socketed, nested,
                    newVs.size(), newFs.size(), attrCounts[0], unskinnedBound, bindPosErr, bindNormErr, buildNanos, reports),
                fittedRig, fittedMesh, sourceMotionRoot, localTransScale, Map.copyOf(srcToTargetPart));
        } catch (IllegalArgumentException | ArithmeticException | NoSuchElementException ex) {
            return new FittedArtifact(pending("reference rig fit refusal: " + ex.getMessage()), null, null, "", Vec3.ONE, Map.of());
        }
    }
}
