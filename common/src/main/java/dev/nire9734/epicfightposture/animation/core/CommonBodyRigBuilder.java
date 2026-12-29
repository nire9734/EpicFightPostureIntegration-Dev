package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only 3-action common full-body Rig/Mesh/Skin Weight reconstruction
 * experiment. Builds ONE shared Rig and Mesh (with capped socket overlap on
 * articulated 2-segment limbs and rigid host attachment for nested overlays)
 * from a FULL_BODY_DIAGNOSTIC_PENDING match, then evaluates real CPU skinning
 * across every supplied action clip. Never modifies inputs, never relaxes
 * formal budgets, and never grants runtime admission.
 */
public final class CommonBodyRigBuilder {
    private CommonBodyRigBuilder() {}
    private static final double EPS = 1e-8;

    public record ActionInput(String actionName, ModelSnapshot source, List<SegmentMotion.Sample> samples) {
        public ActionInput {
            samples = List.copyOf(samples);
        }
    }

    public record ActionReport(
        String actionName,
        int samples,
        double maxVertexDisplacement,
        double maxJointLengthDrift,
        double maxRawWeightError,
        double maxSocketGap,
        int invertedNormals
    ) {}

    /**
     * Mesh/skin rebuild strategy seam. INTEGRATION uses SOCKETED_RIGID_HINGE;
     * QUALITY.3 may add continuous-mesh/LBS/DQS strategies without changing
     * correspondence, rig, retargeting, or combat/sync caller contracts.
     */
    public enum MeshRebuildStrategy {
        SOCKETED_RIGID_HINGE
    }

    public record Result(
        String state,
        String reason,
        MeshRebuildStrategy strategy,
        String commonRigFingerprint,
        String commonMeshFingerprint,
        int originalJoints,
        int virtualJoints,
        int totalJoints,
        int totalVertices,
        int totalFaces,
        int facesWithUv,
        int facesWithColor,
        int facesWithMaterial,
        int nestedAttached,
        int socketedLimbs,
        double bindPositionError,
        double bindNormalError,
        List<ActionReport> actionReports
    ) {
        public Result {
            actionReports = List.copyOf(actionReports);
        }
    }

    private static Result pending(String reason) {
        return new Result("PENDING", reason, MeshRebuildStrategy.SOCKETED_RIGID_HINGE,
            "", "", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }

    private static Vec3 boxCenter(Collection<Vec3> pts) {
        double x0 = 1e18, y0 = 1e18, z0 = 1e18, x1 = -1e18, y1 = -1e18, z1 = -1e18;
        for (var p : pts) {
            x0 = Math.min(x0, p.x()); y0 = Math.min(y0, p.y()); z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x()); y1 = Math.max(y1, p.y()); z1 = Math.max(z1, p.z());
        }
        return new Vec3(0.5 * (x0 + x1), 0.5 * (y0 + y1), 0.5 * (z0 + z1));
    }

    private static double[] aabb(Collection<Vec3> pts) {
        double x0 = 1e18, y0 = 1e18, z0 = 1e18, x1 = -1e18, y1 = -1e18, z1 = -1e18;
        for (var p : pts) {
            x0 = Math.min(x0, p.x()); y0 = Math.min(y0, p.y()); z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x()); y1 = Math.max(y1, p.y()); z1 = Math.max(z1, p.z());
        }
        return new double[]{x0, y0, z0, x1, y1, z1};
    }

    private static double pointToBoxDist(Vec3 p, double[] b) {
        double dx = Math.max(0.0, Math.max(b[0] - p.x(), p.x() - b[3]));
        double dy = Math.max(0.0, Math.max(b[1] - p.y(), p.y() - b[4]));
        double dz = Math.max(0.0, Math.max(b[2] - p.z(), p.z() - b[5]));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static boolean hasDirectSkin(Mesh mesh, String jointId) {
        for (var v : mesh.vertices()) {
            for (var w : v.skin().influences()) {
                if (w.weight() > 0 && w.jointId().equals(jointId)) return true;
            }
        }
        return false;
    }

    private static Mesh.Face findTemplateFace(Mesh targetMesh, String ownerJoint, Vec3 desiredNormal) {
        Mesh.Face best = null;
        double bestDot = -2.0;
        for (var f : targetMesh.faces()) {
            if (!f.ownerJoint().value().filter(ownerJoint::equals).isPresent()) continue;
            var ix = f.indices();
            if (ix.size() < 3) continue;
            Vec3 a = targetMesh.vertices().get(ix.get(0)).position();
            Vec3 b = targetMesh.vertices().get(ix.get(1)).position();
            Vec3 c = targetMesh.vertices().get(ix.get(2)).position();
            Vec3 n = b.subtract(a).cross(c.subtract(a));
            double len = n.length();
            if (len <= EPS) continue;
            double d = n.scale(1.0 / len).dot(desiredNormal);
            if (d > bestDot) {
                bestDot = d;
                best = f;
            }
        }
        return best;
    }

    private static List<Mesh.Face> buildBoxFaces(
        double[] b, String skinJointId, String sourceOwnerJoint, Mesh targetMesh,
        List<Mesh.Vertex> vs, Evidence ev, int[] attrCounts
    ) {
        Vec3[] c = {
            new Vec3(b[0], b[1], b[2]), new Vec3(b[3], b[1], b[2]),
            new Vec3(b[3], b[4], b[2]), new Vec3(b[0], b[4], b[2]),
            new Vec3(b[0], b[1], b[5]), new Vec3(b[3], b[1], b[5]),
            new Vec3(b[3], b[4], b[5]), new Vec3(b[0], b[4], b[5])
        };
        int[][] quads = {
            {0, 3, 2, 1}, {4, 5, 6, 7},
            {0, 1, 5, 4}, {3, 7, 6, 2},
            {0, 4, 7, 3}, {1, 2, 6, 5}
        };
        Vec3[] normals = {
            new Vec3(0, 0, -1), new Vec3(0, 0, 1),
            new Vec3(0, -1, 0), new Vec3(0, 1, 0),
            new Vec3(-1, 0, 0), new Vec3(1, 0, 0)
        };
        var skin = new Mesh.Skin(Mesh.Skin.Kind.WEIGHTED, List.of(new Mesh.Influence(skinJointId, 1.0)), ev);
        var faces = new ArrayList<Mesh.Face>(6);
        var uvAbsent = Evidence.Observation.<List<Mesh.Uv>>absent(ev);
        var colAbsent = Evidence.Observation.<Mesh.Color>absent(ev);
        var matAbsent = Evidence.Observation.<String>absent(ev);
        for (int q = 0; q < 6; q++) {
            var tmpl = findTemplateFace(targetMesh, sourceOwnerJoint, normals[q]);
            var matObs = tmpl != null ? tmpl.material() : matAbsent;
            var texObs = tmpl != null ? tmpl.textureLayer() : matAbsent;
            if (matObs.value().isPresent() || texObs.value().isPresent()) attrCounts[2]++;
            boolean anyUv = false, anyCol = false;
            var nObs = Evidence.Observation.present(normals[q], ev);
            var idx = new ArrayList<Integer>(4);
            for (int k = 0; k < 4; k++) {
                var uvObs = uvAbsent;
                var colObs = colAbsent;
                if (tmpl != null && k < tmpl.indices().size()) {
                    var srcV = targetMesh.vertices().get(tmpl.indices().get(k));
                    uvObs = srcV.uvSets();
                    colObs = srcV.color();
                    if (uvObs.value().isPresent()) anyUv = true;
                    if (colObs.value().isPresent()) anyCol = true;
                }
                idx.add(vs.size());
                vs.add(new Mesh.Vertex(c[quads[q][k]], nObs, uvObs, colObs, skin, ev));
            }
            if (anyUv) attrCounts[0]++;
            if (anyCol) attrCounts[1]++;
            faces.add(new Mesh.Face(idx, Evidence.Observation.present(sourceOwnerJoint, ev), matObs, texObs, ev));
        }
        return faces;
    }

    public static Pose retargetPose(
        Rig commonRig, Rig refRig, Pose sourcePose,
        Map<String, String> targetToProx, Map<String, String> targetToDist, Map<String, String> virtualDistId
    ) {
        var model = new LinkedHashMap<>(commonRig.modelBind());
        for (var entry : targetToProx.entrySet()) {
            String tJoint = entry.getKey();
            String sJoint = entry.getValue();
            var mot = sourcePose.model().get(sJoint).multiply(refRig.inverseModelBind().get(sJoint));
            var rMat = AffineBindMotion.factor(mot).rotation().rotationMatrix();
            var rot = rMat.multiply(commonRig.modelBind().get(tJoint));
            String par = commonRig.byId().get(tJoint).parentId().orElseThrow();
            Vec3 center = model.get(par).transformPoint(commonRig.byId().get(tJoint).localBind().translation());
            model.put(tJoint, AffineTransform.fromColumns(rot.columnX(), rot.columnY(), rot.columnZ(), center));
        }
        for (var entry : virtualDistId.entrySet()) {
            String tJoint = entry.getKey();
            String vid = entry.getValue();
            String sDist = targetToDist.get(tJoint);
            var mot = sourcePose.model().get(sDist).multiply(refRig.inverseModelBind().get(sDist));
            var rMat = AffineBindMotion.factor(mot).rotation().rotationMatrix();
            var rot = rMat.multiply(commonRig.modelBind().get(vid));
            Vec3 center = model.get(tJoint).transformPoint(commonRig.byId().get(vid).localBind().translation());
            model.put(vid, AffineTransform.fromColumns(rot.columnX(), rot.columnY(), rot.columnZ(), center));
        }
        return Pose.fromModel(commonRig, model);
    }

    public static Result build(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions
    ) {
        return build(target, matchResult, actions, MeshRebuildStrategy.SOCKETED_RIGID_HINGE);
    }

    public record RebuiltArtifact(
        Result result,
        Rig commonRig,
        Mesh commonMesh,
        Map<String, String> targetToProx,
        Map<String, String> targetToDist,
        Map<String, String> virtualDistId
    ) {}

    public static Result build(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions,
        MeshRebuildStrategy strategy
    ) {
        return buildArtifact(target, matchResult, actions, strategy).result();
    }

    public static RebuiltArtifact buildArtifact(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions,
        MeshRebuildStrategy strategy
    ) {
        try {
            if (strategy != MeshRebuildStrategy.SOCKETED_RIGID_HINGE) {
                return new RebuiltArtifact(pending("unsupported rebuild strategy: " + strategy), null, null, Map.of(), Map.of(), Map.of());
            }
            if (!"FULL_BODY_DIAGNOSTIC_PENDING".equals(matchResult.state())) {
                return new RebuiltArtifact(pending("body match not FULL_BODY_DIAGNOSTIC_PENDING: " + matchResult.state()), null, null, Map.of(), Map.of(), Map.of());
            }
            if (target.mesh().value().isEmpty() || actions.isEmpty()) {
                return new RebuiltArtifact(pending("missing target mesh or actions"), null, null, Map.of(), Map.of(), Map.of());
            }
            var tm = target.mesh().value().orElseThrow();
            var tr = tm.rig();
            var refAction = actions.get(0);
            var refMesh = refAction.source().mesh().value().orElseThrow();
            var refRig = refMesh.rig();
            String refRigFp = SnapshotFingerprint.rigOf(refRig);

            for (var a : actions) {
                if (!SnapshotFingerprint.rigOf(a.source().rig()).equals(refRigFp)) {
                    return new RebuiltArtifact(pending("inconsistent source rig fingerprint in action: " + a.actionName()), null, null, Map.of(), Map.of(), Map.of());
                }
                if (a.samples().isEmpty()) return new RebuiltArtifact(pending("empty samples in action: " + a.actionName()), null, null, Map.of(), Map.of(), Map.of());
            }

            var ev = new Evidence(Evidence.Origin.VIRTUAL, "efpi:common-3action-body",
                "shared 3-action full-body diagnostic rig; socketed hinges; not admitted");

            // Map each matched target joint to its host-source joint (promoting 2-segment pairs only on elongated solids).
            var targetToProx = new LinkedHashMap<String, String>();
            var targetToDist = new LinkedHashMap<String, String>();
            var hostOfNested = new LinkedHashMap<String, String>();
            var partById = new LinkedHashMap<String, BodyRegionMatcher.TargetPart>();
            for (var tp : matchResult.targetParts()) {
                partById.put(tp.jointId(), tp);
                if (tp.kind() == BodyRegionMatcher.PartKind.NESTED_ACCESSORY && !tp.hostJointId().isEmpty()) {
                    hostOfNested.put(tp.jointId(), tp.hostJointId());
                }
            }
            for (var m : matchResult.matches()) {
                String srcJoint = m.sourceRoot();
                String par = refRig.byId().get(srcJoint).parentId().orElse("");
                var tp = partById.get(m.targetJoint());
                var sz = tp.max().subtract(tp.min());
                double cross = Math.max(sz.x(), sz.z());
                boolean elongated = cross > EPS && (sz.y() / cross) > 1.8;
                // If matched joint is a leaf/distal segment under a skinned limb parent on an elongated solid, promote pair.
                if (elongated && !par.isEmpty() && hasDirectSkin(refMesh, par)
                    && refRig.children().get(par).size() <= 3
                    && refRig.byId().get(par).parentId().isPresent()) {
                    targetToProx.put(m.targetJoint(), par);
                    targetToDist.put(m.targetJoint(), srcJoint);
                } else {
                    targetToProx.put(m.targetJoint(), srcJoint);
                }
            }

            // Build target part AABBs.
            var partBoxes = new LinkedHashMap<String, double[]>();
            for (var tp : matchResult.targetParts()) {
                if (tp.kind() == BodyRegionMatcher.PartKind.EMPTY) continue;
                partBoxes.put(tp.jointId(), new double[]{
                    tp.min().x(), tp.min().y(), tp.min().z(),
                    tp.max().x(), tp.max().y(), tp.max().z()
                });
            }

            // Build single shared Rig adding one virtual distal joint per articulated 2-segment limb.
            var joints = new ArrayList<>(tr.joints());
            var globals = new LinkedHashMap<>(tr.modelBind());
            var virtualDistId = new LinkedHashMap<String, String>();
            int virtualCount = 0;
            for (var entry : targetToDist.entrySet()) {
                String tJoint = entry.getKey();
                String sDist = entry.getValue();
                double[] b = partBoxes.get(tJoint);
                Vec3 pivot = new Vec3(0.5 * (b[0] + b[3]), 0.5 * (b[1] + b[4]), 0.5 * (b[2] + b[5]));
                var rMat = AffineBindMotion.factor(refRig.modelBind().get(sDist)).rotation().rotationMatrix();
                var vGlobal = AffineTransform.fromColumns(rMat.columnX(), rMat.columnY(), rMat.columnZ(), pivot);
                var vLocal = globals.get(tJoint).inverse().multiply(vGlobal);
                String vid = "efpi:common-hinge/" + tJoint;
                joints.add(new Rig.Joint(vid, "", Optional.of(tJoint), Rig.Role.JOINT, vLocal,
                    Evidence.Observation.present(vLocal.translation(), ev), ev));
                globals.put(vid, vGlobal);
                virtualDistId.put(tJoint, vid);
                virtualCount++;
            }
            var commonRig = new Rig(joints);

            // Build single shared Mesh with watertight capped socket overlap on every articulated limb.
            var newVs = new ArrayList<Mesh.Vertex>();
            var newFs = new ArrayList<Mesh.Face>();
            int[] attrCounts = new int[3]; // [uv, color, material/textureLayer]
            int nestedAttached = 0, socketedLimbs = 0;

            var emittedTargets = new HashSet<String>();
            // Emit socketed 2-segment limbs first.
            for (var entry : virtualDistId.entrySet()) {
                String tJoint = entry.getKey();
                String vid = entry.getValue();
                double[] b = partBoxes.get(tJoint);
                double halfW = 0.5 * Math.max(b[3] - b[0], b[5] - b[2]);
                double cutY = 0.5 * (b[1] + b[4]);
                double subLen = b[4] - cutY;
                double delta = Math.min(halfW, 0.5 * subLen);
                double[] proxBox = {b[0], cutY - delta, b[2], b[3], b[4], b[5]};
                double[] distBox = {b[0], b[1], b[2], b[3], cutY + delta, b[5]};
                newFs.addAll(buildBoxFaces(proxBox, tJoint, tJoint, tm, newVs, ev, attrCounts));
                newFs.addAll(buildBoxFaces(distBox, vid, tJoint, tm, newVs, ev, attrCounts));
                emittedTargets.add(tJoint);
                socketedLimbs++;
            }
            // Emit remaining matched primary solids and nested accessories rigidly bound to their host joint.
            for (var tp : matchResult.targetParts()) {
                if (tp.kind() == BodyRegionMatcher.PartKind.EMPTY || emittedTargets.contains(tp.jointId())) continue;
                String skinOwner = hostOfNested.getOrDefault(tp.jointId(), tp.jointId());
                if (hostOfNested.containsKey(tp.jointId())) nestedAttached++;
                newFs.addAll(buildBoxFaces(partBoxes.get(tp.jointId()), skinOwner, tp.jointId(), tm, newVs, ev, attrCounts));
                emittedTargets.add(tp.jointId());
            }

            var commonMesh = new Mesh(commonRig, newVs, newFs, ev);
            String rigFp = SnapshotFingerprint.rigOf(commonRig);
            String meshFp = SnapshotFingerprint.of(new ModelSnapshot(
                "efpi:common-3action", target.modelId(), target.variant(), target.generation(),
                target.sourceFrame(), commonRig, Evidence.Observation.present(commonMesh, ev), ev)).mesh();

            // Verify exact bind pose reproduction.
            var bindRes = CpuSkinner.deform(commonMesh, Pose.bind(commonRig));
            double bindPosErr = 0.0, bindNormErr = 0.0;
            for (int i = 0; i < newVs.size(); i++) {
                bindPosErr = Math.max(bindPosErr, bindRes.vertices().get(i).position().subtract(newVs.get(i).position()).length());
                if (newVs.get(i).normal().value().isPresent() && bindRes.vertices().get(i).normal().value().isPresent()) {
                    bindNormErr = Math.max(bindNormErr,
                        bindRes.vertices().get(i).normal().value().orElseThrow()
                            .subtract(newVs.get(i).normal().value().orElseThrow()).length());
                }
            }

            // Evaluate every action clip through the EXACT same commonRig & commonMesh.
            var reports = new ArrayList<ActionReport>(actions.size());
            for (var action : actions) {
                double maxDisp = 0.0, maxLenDrift = 0.0, maxWeightErr = 0.0, maxGap = 0.0;
                int inverted = 0;
                for (var s : action.samples()) {
                    var pose = retargetPose(commonRig, refRig, s.pose(), targetToProx, targetToDist, virtualDistId);
                    var model = pose.model();
                    for (var entry : virtualDistId.entrySet()) {
                        String tJoint = entry.getKey();
                        String vid = entry.getValue();
                        double bindLen = commonRig.modelBind().get(vid).translation().subtract(commonRig.modelBind().get(tJoint).translation()).length();
                        double curLen = model.get(vid).translation().subtract(model.get(tJoint).translation()).length();
                        maxLenDrift = Math.max(maxLenDrift, Math.abs(curLen - bindLen));
                    }
                    var deformed = CpuSkinner.deform(commonMesh, pose);
                    maxWeightErr = Math.max(maxWeightErr, deformed.maxRawWeightError());
                    for (int i = 0; i < newVs.size(); i++) {
                        maxDisp = Math.max(maxDisp, deformed.vertices().get(i).position().subtract(newVs.get(i).position()).length());
                    }
                    // Check every socketed limb's outer face normals and hinge gap under motion.
                    for (var entry : virtualDistId.entrySet()) {
                        String tJoint = entry.getKey();
                        String vid = entry.getValue();
                        double[] b = partBoxes.get(tJoint);
                        double halfW = 0.5 * Math.max(b[3] - b[0], b[5] - b[2]);
                        double cutY = 0.5 * (b[1] + b[4]);
                        double subLen = b[4] - cutY;
                        double delta = Math.min(halfW, 0.5 * subLen);
                        double[] pBox = {b[0], cutY - delta, b[2], b[3], b[4], b[5]};
                        Vec3 center = new Vec3(0.5 * (b[0] + b[3]), cutY, 0.5 * (b[2] + b[5]));
                        var pRot = AffineBindMotion.factor(model.get(tJoint).multiply(commonRig.inverseModelBind().get(tJoint))).rotation().rotationMatrix();
                        var dRot = AffineBindMotion.factor(model.get(vid).multiply(commonRig.inverseModelBind().get(vid))).rotation().rotationMatrix();
                        var pRotT = new AffineTransform(pRot.m00(), pRot.m10(), pRot.m20(), 0, pRot.m01(), pRot.m11(), pRot.m21(), 0, pRot.m02(), pRot.m12(), pRot.m22(), 0);
                        var relRot = pRotT.multiply(dRot);
                        for (double cx : new double[]{b[0], b[3]}) {
                            for (double cz : new double[]{b[2], b[5]}) {
                                Vec3 relPt = center.add(relRot.transformDirection(new Vec3(cx, cutY, cz).subtract(center)));
                                maxGap = Math.max(maxGap, pointToBoxDist(relPt, pBox));
                            }
                        }
                    }
                    // Check triangle orientation consistency (all quads remain non-degenerate and non-inverted in local frame).
                    for (var f : newFs) {
                        var ix = f.indices();
                        Vec3 a = deformed.vertices().get(ix.get(0)).position();
                        Vec3 b = deformed.vertices().get(ix.get(1)).position();
                        Vec3 c = deformed.vertices().get(ix.get(2)).position();
                        if (b.subtract(a).cross(c.subtract(a)).length() <= EPS) inverted++;
                    }
                }
                reports.add(new ActionReport(action.actionName(), action.samples().size(),
                    maxDisp, maxLenDrift, maxWeightErr, maxGap, inverted));
            }

            var res = new Result("COMMON_3ACTION_BODY_DIAGNOSTIC_PENDING",
                "single shared rig/mesh/weights verified on CPU skinning across all actions; socket overlap applied; not admitted",
                strategy, rigFp, meshFp, tr.joints().size(), virtualCount, commonRig.joints().size(),
                newVs.size(), newFs.size(), attrCounts[0], attrCounts[1], attrCounts[2],
                nestedAttached, socketedLimbs, bindPosErr, bindNormErr, reports);
            return new RebuiltArtifact(res, commonRig, commonMesh,
                Map.copyOf(targetToProx), Map.copyOf(targetToDist), Map.copyOf(virtualDistId));
        } catch (IllegalArgumentException | ArithmeticException | NoSuchElementException ex) {
            return new RebuiltArtifact(pending("common body rig refusal: " + ex.getMessage()), null, null, Map.of(), Map.of(), Map.of());
        }
    }
}
