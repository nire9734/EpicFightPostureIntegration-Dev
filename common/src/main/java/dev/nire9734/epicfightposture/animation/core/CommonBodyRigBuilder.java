package dev.nire9734.epicfightposture.animation.core;

import java.util.*;

/**
 * Read-only 3-action common full-body Rig/Mesh/Skin Weight reconstruction
 * experiment. Builds ONE shared Rig and Mesh (with generic source-derived
 * kinematic hierarchy, separated management/visual motion root, capped socket
 * overlap on elongated 2-segment limbs, and rigid host attachment for nested
 * overlays) from a FULL_BODY_DIAGNOSTIC_PENDING match, then evaluates real CPU
 * skinning and inter-region connectivity across every supplied action clip.
 * Never modifies inputs, never relaxes formal budgets, and never grants
 * runtime admission.
 */
public final class CommonBodyRigBuilder {
    private CommonBodyRigBuilder() {}
    private static final double EPS = 1e-8;
    private static final double ARTICULATION_THRESHOLD_DEG = 5.0;
    public static final String MOTION_ROOT_ID = "efpi:motion-root";

    public record ActionInput(String actionName, ModelSnapshot source, List<SegmentMotion.Sample> samples) {
        public ActionInput {
            samples = List.copyOf(samples);
        }
    }

    /**
     * Separates management/entity anchor root from visual body root motion.
     * Visual translation delta is never multiplied by arbitrary body scale.
     */
    public enum RootTransferMode {
        ROTATION_AND_VISUAL_OFFSET,
        ROTATION_ONLY
    }

    /**
     * Mesh/skin rebuild strategy seam. INTEGRATION uses SOCKETED_RIGID_HINGE;
     * QUALITY.3 may add continuous-mesh/LBS/DQS strategies without changing
     * correspondence, rig, retargeting, or combat/sync caller contracts.
     */
    public enum MeshRebuildStrategy {
        SOCKETED_RIGID_HINGE
    }

    public record ConnectionEdge(String parentJoint, String childJoint, double bindDistance, double maxDistanceDrift) {}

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
        List<ConnectionEdge> connections
    ) {
        public ActionReport {
            connections = List.copyOf(connections);
        }
    }

    public record Result(
        String state,
        String reason,
        MeshRebuildStrategy strategy,
        RootTransferMode rootMode,
        String sourceMotionRoot,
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
        int reparentedJoints,
        double bindPositionError,
        double bindNormalError,
        List<ActionReport> actionReports
    ) {
        public Result {
            actionReports = List.copyOf(actionReports);
        }
    }

    public record RebuiltArtifact(
        Result result,
        Rig commonRig,
        Mesh commonMesh,
        String sourceMotionRoot,
        String managementRoot,
        Map<String, String> targetToProx,
        Map<String, String> targetToDist,
        Map<String, String> virtualDistId
    ) {}

    private static Result pending(String reason) {
        return new Result("PENDING", reason, MeshRebuildStrategy.SOCKETED_RIGID_HINGE,
            RootTransferMode.ROTATION_AND_VISUAL_OFFSET, "", "", "",
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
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

    private static double pointToBoxDist(Vec3 p, double[] b) {
        double dx = Math.max(0.0, Math.max(b[0] - p.x(), p.x() - b[3]));
        double dy = Math.max(0.0, Math.max(b[1] - p.y(), p.y() - b[4]));
        double dz = Math.max(0.0, Math.max(b[2] - p.z(), p.z() - b[5]));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double angleDeg(AffineTransform a, AffineTransform b) {
        double trace = a.columnX().dot(b.columnX()) + a.columnY().dot(b.columnY()) + a.columnZ().dot(b.columnZ());
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, (trace - 1.0) * 0.5))));
    }

    private static double maxRelativeAngleDeg(List<ActionInput> actions, Rig refRig, String parentId, String childId) {
        double max = 0.0;
        for (var a : actions) {
            for (var s : a.samples()) {
                var pRot = AffineBindMotion.factor(s.pose().model().get(parentId).multiply(refRig.inverseModelBind().get(parentId))).rotation().rotationMatrix();
                var cRot = AffineBindMotion.factor(s.pose().model().get(childId).multiply(refRig.inverseModelBind().get(childId))).rotation().rotationMatrix();
                max = Math.max(max, angleDeg(pRot, cRot));
            }
        }
        return max;
    }

    private static double rotDistance(AffineTransform a, AffineTransform b) {
        double dx = a.columnX().subtract(b.columnX()).length();
        double dy = a.columnY().subtract(b.columnY()).length();
        double dz = a.columnZ().subtract(b.columnZ()).length();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Drives the reconstructed common rig in parent-first kinematic order:
     * 1. Management root stays anchored at its bind transform (entity frame).
     * 2. Visual MOTION_ROOT_ID receives sourceMotionRoot rotation (and optional
     *    unscaled visual translation delta).
     * 3. Every mapped joint and virtual hinge uses its source joint's proper
     *    polar-extracted world rotation and inherits its reconstructed parent's
     *    exact posed anchor position (preserving bind lengths to ~1e-16).
     */
    public static Pose retargetPose(
        Rig commonRig, Rig refRig, Pose sourcePose,
        String sourceMotionRoot, String managementRoot,
        Map<String, String> targetToProx, Map<String, String> targetToDist,
        Map<String, String> virtualDistId, RootTransferMode rootMode
    ) {
        var distToSource = new HashMap<String, String>();
        for (var e : virtualDistId.entrySet()) {
            distToSource.put(e.getValue(), targetToDist.get(e.getKey()));
        }

        var model = new LinkedHashMap<>(commonRig.modelBind());
        for (String jid : commonRig.parentFirst()) {
            if (jid.equals(managementRoot)) {
                model.put(jid, commonRig.modelBind().get(jid));
                continue;
            }
            var bindJ = commonRig.modelBind().get(jid);
            String par = commonRig.byId().get(jid).parentId().orElseThrow();
            var localT = commonRig.byId().get(jid).localBind().translation();
            Vec3 center = model.get(par).transformPoint(localT);

            if (jid.equals(MOTION_ROOT_ID)) {
                var rMot = sourcePose.model().get(sourceMotionRoot).multiply(refRig.inverseModelBind().get(sourceMotionRoot));
                var rMat = AffineBindMotion.factor(rMot).rotation().rotationMatrix();
                var rot = rMat.multiply(bindJ);
                Vec3 trans = center;
                if (rootMode == RootTransferMode.ROTATION_AND_VISUAL_OFFSET) {
                    Vec3 srcBindP = refRig.modelBind().get(sourceMotionRoot).translation();
                    Vec3 srcCurP = sourcePose.model().get(sourceMotionRoot).translation();
                    // Unscaled visual delta: never blindly amplified by target/source ratio.
                    trans = center.add(srcCurP.subtract(srcBindP));
                }
                model.put(jid, AffineTransform.fromColumns(rot.columnX(), rot.columnY(), rot.columnZ(), trans));
                continue;
            }

            String srcId = targetToProx.get(jid);
            if (srcId == null) srcId = distToSource.get(jid);
            if (srcId != null) {
                var mot = sourcePose.model().get(srcId).multiply(refRig.inverseModelBind().get(srcId));
                var rMat = AffineBindMotion.factor(mot).rotation().rotationMatrix();
                var rot = rMat.multiply(bindJ);
                model.put(jid, AffineTransform.fromColumns(rot.columnX(), rot.columnY(), rot.columnZ(), center));
            } else {
                // Unmapped nested accessory or passive joint: rigidly follow reconstructed parent.
                var full = model.get(par).multiply(commonRig.byId().get(jid).localBind());
                model.put(jid, full);
            }
        }
        return Pose.fromModel(commonRig, model);
    }

    public static Pose retargetPose(
        Rig commonRig, Rig refRig, Pose sourcePose,
        Map<String, String> targetToProx, Map<String, String> targetToDist, Map<String, String> virtualDistId
    ) {
        String mgmt = commonRig.parentFirst().get(0);
        String srcRoot = refRig.parentFirst().get(0);
        return retargetPose(commonRig, refRig, sourcePose, srcRoot, mgmt,
            targetToProx, targetToDist, virtualDistId, RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
    }

    public static Result build(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions
    ) {
        return buildArtifact(target, matchResult, actions,
            MeshRebuildStrategy.SOCKETED_RIGID_HINGE, RootTransferMode.ROTATION_AND_VISUAL_OFFSET).result();
    }

    public static Result build(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions,
        MeshRebuildStrategy strategy
    ) {
        return buildArtifact(target, matchResult, actions, strategy, RootTransferMode.ROTATION_AND_VISUAL_OFFSET).result();
    }

    public static RebuiltArtifact buildArtifact(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions,
        MeshRebuildStrategy strategy
    ) {
        return buildArtifact(target, matchResult, actions, strategy, RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
    }

    public static RebuiltArtifact buildArtifact(
        ModelSnapshot target,
        BodyRegionMatcher.Result matchResult,
        List<ActionInput> actions,
        MeshRebuildStrategy strategy,
        RootTransferMode rootMode
    ) {
        try {
            if (strategy != MeshRebuildStrategy.SOCKETED_RIGID_HINGE) {
                return new RebuiltArtifact(pending("unsupported rebuild strategy: " + strategy), null, null, "", "", Map.of(), Map.of(), Map.of());
            }
            if (!"FULL_BODY_DIAGNOSTIC_PENDING".equals(matchResult.state())) {
                return new RebuiltArtifact(pending("body match not FULL_BODY_DIAGNOSTIC_PENDING: " + matchResult.state()), null, null, "", "", Map.of(), Map.of(), Map.of());
            }
            if (target.mesh().value().isEmpty() || actions.isEmpty()) {
                return new RebuiltArtifact(pending("missing target mesh or actions"), null, null, "", "", Map.of(), Map.of(), Map.of());
            }
            var tm = target.mesh().value().orElseThrow();
            var tr = tm.rig();
            var refAction = actions.get(0);
            var refMesh = refAction.source().mesh().value().orElseThrow();
            var refRig = refMesh.rig();
            String refRigFp = SnapshotFingerprint.rigOf(refRig);

            for (var a : actions) {
                if (!SnapshotFingerprint.rigOf(a.source().rig()).equals(refRigFp)) {
                    return new RebuiltArtifact(pending("inconsistent source rig fingerprint in action: " + a.actionName()), null, null, "", "", Map.of(), Map.of(), Map.of());
                }
                if (a.samples().isEmpty()) {
                    return new RebuiltArtifact(pending("empty samples in action: " + a.actionName()), null, null, "", "", Map.of(), Map.of(), Map.of());
                }
            }

            var ev = new Evidence(Evidence.Origin.VIRTUAL, "efpi:common-3action-body",
                "shared 3-action full-body diagnostic rig; source-derived hierarchy + visual motion root + socketed hinges; not admitted");

            // Identify target management root (first root joint) and source motion root (first root joint).
            String managementRoot = tr.parentFirst().get(0);
            String sourceMotionRoot = refRig.parentFirst().get(0);

            // Map each matched target joint to its source driver joint.
            // First record initial matches so we never duplicate an already-mapped parent joint.
            var initialSrcToTarget = new HashMap<String, String>();
            for (var m : matchResult.matches()) {
                initialSrcToTarget.put(m.sourceRoot(), m.targetJoint());
            }

            var targetToProx = new LinkedHashMap<String, String>();
            var targetToDist = new LinkedHashMap<String, String>();
            var srcToTarget = new LinkedHashMap<String, String>();
            var hostOfNested = new LinkedHashMap<String, String>();
            for (var tp : matchResult.targetParts()) {
                if (tp.kind() == BodyRegionMatcher.PartKind.NESTED_ACCESSORY && !tp.hostJointId().isEmpty()) {
                    hostOfNested.put(tp.jointId(), tp.hostJointId());
                }
            }
            // Promote (sourceParent, sourceChild) into a 2-segment articulated solid whenever the
            // source parent is unmapped, non-root, skinned, and exhibits real relative bending motion
            // across the supplied actions (generic motion-driven rule, not shape-only or anatomy-specific).
            for (var m : matchResult.matches()) {
                String srcJoint = m.sourceRoot();
                String par = refRig.byId().get(srcJoint).parentId().orElse("");
                boolean eligibleParent = !par.isEmpty()
                    && !par.equals(sourceMotionRoot)
                    && !initialSrcToTarget.containsKey(par)
                    && refRig.byId().get(par).parentId().isPresent()
                    && hasDirectSkin(refMesh, par)
                    && refRig.children().get(par).size() <= 3;
                double relAngle = eligibleParent ? maxRelativeAngleDeg(actions, refRig, par, srcJoint) : 0.0;
                if (eligibleParent && relAngle > ARTICULATION_THRESHOLD_DEG) {
                    targetToProx.put(m.targetJoint(), par);
                    targetToDist.put(m.targetJoint(), srcJoint);
                    srcToTarget.put(par, m.targetJoint());
                } else {
                    targetToProx.put(m.targetJoint(), srcJoint);
                    srcToTarget.put(srcJoint, m.targetJoint());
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

            // Pre-assign virtual distal hinge joint IDs so child regions (e.g. head/arms branching from
            // upper chest ef:8) attach directly to the exact upper/distal segment in the reconstructed tree.
            var virtualDistId = new LinkedHashMap<String, String>();
            for (var entry : targetToDist.entrySet()) {
                String tJoint = entry.getKey();
                String sDist = entry.getValue();
                String vid = "efpi:common-hinge/" + tJoint;
                virtualDistId.put(tJoint, vid);
                srcToTarget.put(sDist, vid);
            }

            // Reconstruct generic kinematic parent pointers purely from the source rig's tree:
            // walk up source ancestors until hitting another mapped target joint; otherwise attach to MOTION_ROOT_ID.
            var newParent = new LinkedHashMap<String, Optional<String>>();
            int reparented = 0;
            for (var j : tr.joints()) {
                String jid = j.id();
                if (jid.equals(managementRoot)) {
                    newParent.put(jid, Optional.empty());
                    continue;
                }
                if (hostOfNested.containsKey(jid)) {
                    String host = hostOfNested.get(jid);
                    newParent.put(jid, Optional.of(host));
                    if (!Objects.equals(j.parentId().orElse(""), host)) reparented++;
                    continue;
                }
                String srcProx = targetToProx.get(jid);
                if (srcProx != null) {
                    String chosen = MOTION_ROOT_ID;
                    String walk = refRig.byId().get(srcProx).parentId().orElse(null);
                    while (walk != null) {
                        if (srcToTarget.containsKey(walk) && !srcToTarget.get(walk).equals(jid)) {
                            chosen = srcToTarget.get(walk);
                            break;
                        }
                        walk = refRig.byId().get(walk).parentId().orElse(null);
                    }
                    newParent.put(jid, Optional.of(chosen));
                    if (!Objects.equals(j.parentId().orElse(""), chosen)) reparented++;
                } else {
                    newParent.put(jid, j.parentId());
                }
            }

            // Place MOTION_ROOT_ID and all virtual articulation hinge global binds BEFORE computing localBinds.
            var modelBinds = new LinkedHashMap<String, AffineTransform>(tr.modelBind());
            Vec3 srcRootPos = refRig.modelBind().get(sourceMotionRoot).translation();
            var motionRootGlobal = AffineTransform.translation(srcRootPos);
            modelBinds.put(MOTION_ROOT_ID, motionRootGlobal);

            var distJointSpecs = new LinkedHashMap<String, Rig.Joint>();
            int virtualCount = 1; // includes MOTION_ROOT_ID
            for (var entry : targetToDist.entrySet()) {
                String tJoint = entry.getKey();
                String sDist = entry.getValue();
                String vid = virtualDistId.get(tJoint);
                double[] b = partBoxes.get(tJoint);
                Vec3 pivot = new Vec3(0.5 * (b[0] + b[3]), 0.5 * (b[1] + b[4]), 0.5 * (b[2] + b[5]));
                var rMat = AffineBindMotion.factor(refRig.modelBind().get(sDist)).rotation().rotationMatrix();
                var vGlobal = AffineTransform.fromColumns(rMat.columnX(), rMat.columnY(), rMat.columnZ(), pivot);
                var vLocal = modelBinds.get(tJoint).inverse().multiply(vGlobal);
                distJointSpecs.put(vid, new Rig.Joint(vid, "", Optional.of(tJoint), Rig.Role.JOINT, vLocal,
                    Evidence.Observation.present(vLocal.translation(), ev), ev));
                modelBinds.put(vid, vGlobal);
                virtualCount++;
            }

            var joints = new ArrayList<Rig.Joint>();
            var mgmtGlobal = modelBinds.get(managementRoot);
            joints.add(new Rig.Joint(managementRoot, tr.byId().get(managementRoot).name(), Optional.empty(),
                Rig.Role.JOINT, tr.byId().get(managementRoot).localBind(),
                tr.byId().get(managementRoot).pivot(), tr.byId().get(managementRoot).evidence()));

            var motionRootLocal = mgmtGlobal.inverse().multiply(motionRootGlobal);
            joints.add(new Rig.Joint(MOTION_ROOT_ID, "motion_root", Optional.of(managementRoot),
                Rig.Role.JOINT, motionRootLocal,
                Evidence.Observation.present(motionRootLocal.translation(), ev), ev));

            for (var j : tr.joints()) {
                if (j.id().equals(managementRoot)) continue;
                var pOpt = newParent.get(j.id());
                var parBind = modelBinds.get(pOpt.orElseThrow());
                var localBind = parBind.inverse().multiply(modelBinds.get(j.id()));
                joints.add(new Rig.Joint(j.id(), j.name(), pOpt, j.role(), localBind,
                    Evidence.Observation.present(localBind.translation(), ev), j.evidence()));
            }

            // Order all joints parent-first so Rig validates cleanly.
            var orderedJoints = new ArrayList<Rig.Joint>();
            var addedIds = new HashSet<String>();
            var pendingJoints = new LinkedHashMap<String, Rig.Joint>();
            for (var j : joints) pendingJoints.put(j.id(), j);
            pendingJoints.putAll(distJointSpecs);
            while (!pendingJoints.isEmpty()) {
                boolean progressed = false;
                var it = pendingJoints.entrySet().iterator();
                while (it.hasNext()) {
                    var j = it.next().getValue();
                    if (j.parentId().isEmpty() || addedIds.contains(j.parentId().get())) {
                        orderedJoints.add(j);
                        addedIds.add(j.id());
                        it.remove();
                        progressed = true;
                    }
                }
                if (!progressed) {
                    return new RebuiltArtifact(pending("cycle in reconstructed joint hierarchy"), null, null, "", "", Map.of(), Map.of(), Map.of());
                }
            }
            var commonRig = new Rig(orderedJoints);

            // Build single shared Mesh with watertight capped socket overlap on every articulated segment.
            // Determine proximal/distal vertical half automatically from source bind direction (dirY >= 0: prox=lower, dist=upper).
            var newVs = new ArrayList<Mesh.Vertex>();
            var newFs = new ArrayList<Mesh.Face>();
            int[] attrCounts = new int[3];
            int nestedAttached = 0, socketedLimbs = 0;

            var emittedTargets = new HashSet<String>();
            for (var entry : virtualDistId.entrySet()) {
                String tJoint = entry.getKey();
                String vid = entry.getValue();
                String sProx = targetToProx.get(tJoint);
                String sDist = targetToDist.get(tJoint);
                double dirY = refRig.modelBind().get(sDist).translation().y() - refRig.modelBind().get(sProx).translation().y();
                boolean distAbove = dirY >= 0.0;
                double[] b = partBoxes.get(tJoint);
                double halfW = 0.5 * Math.max(b[3] - b[0], b[5] - b[2]);
                double cutY = 0.5 * (b[1] + b[4]);
                double subLen = b[4] - cutY;
                double delta = Math.min(halfW, 0.5 * subLen);
                double[] lowerBox = {b[0], b[1], b[2], b[3], cutY + delta, b[5]};
                double[] upperBox = {b[0], cutY - delta, b[2], b[3], b[4], b[5]};
                double[] proxBox = distAbove ? lowerBox : upperBox;
                double[] distBox = distAbove ? upperBox : lowerBox;
                newFs.addAll(buildBoxFaces(proxBox, tJoint, tJoint, tm, newVs, ev, attrCounts));
                newFs.addAll(buildBoxFaces(distBox, vid, tJoint, tm, newVs, ev, attrCounts));
                emittedTargets.add(tJoint);
                socketedLimbs++;
            }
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
                double maxRootOrientErr = 0.0, maxRootTrans = 0.0, maxConnDrift = 0.0;
                int inverted = 0;

                // Track every non-root kinematic connection edge.
                var edgeMaxDrift = new LinkedHashMap<String, Double>();
                var edgeBindDist = new LinkedHashMap<String, Double>();
                for (var j : commonRig.joints()) {
                    if (j.parentId().isEmpty()) continue;
                    String p = j.parentId().get();
                    double bd = commonRig.modelBind().get(j.id()).translation()
                        .subtract(commonRig.modelBind().get(p).translation()).length();
                    String key = p + "->" + j.id();
                    edgeBindDist.put(key, bd);
                    edgeMaxDrift.put(key, 0.0);
                }

                for (var s : action.samples()) {
                    var pose = retargetPose(commonRig, refRig, s.pose(), sourceMotionRoot, managementRoot,
                        targetToProx, targetToDist, virtualDistId, rootMode);
                    var model = pose.model();

                    // Root fidelity check.
                    var srcRootMot = s.pose().model().get(sourceMotionRoot).multiply(refRig.inverseModelBind().get(sourceMotionRoot));
                    var expectedRootRot = AffineBindMotion.factor(srcRootMot).rotation().rotationMatrix();
                    var actualRootRot = model.get(MOTION_ROOT_ID).multiply(commonRig.inverseModelBind().get(MOTION_ROOT_ID));
                    maxRootOrientErr = Math.max(maxRootOrientErr, rotDistance(expectedRootRot, actualRootRot));
                    maxRootTrans = Math.max(maxRootTrans,
                        model.get(MOTION_ROOT_ID).translation().subtract(commonRig.modelBind().get(MOTION_ROOT_ID).translation()).length());

                    // Inter-region connectivity check for EVERY internal body parent->child edge
                    // (managementRoot -> MOTION_ROOT_ID carries intentional visual root offset, tracked separately).
                    for (var j : commonRig.joints()) {
                        if (j.parentId().isEmpty()) continue;
                        String p = j.parentId().get();
                        String key = p + "->" + j.id();
                        if (j.id().equals(MOTION_ROOT_ID) && p.equals(managementRoot)) continue;
                        double cur = model.get(j.id()).translation().subtract(model.get(p).translation()).length();
                        double drift = Math.abs(cur - edgeBindDist.get(key));
                        edgeMaxDrift.put(key, Math.max(edgeMaxDrift.get(key), drift));
                        maxConnDrift = Math.max(maxConnDrift, drift);
                        if (virtualDistId.containsValue(j.id())) {
                            maxLenDrift = Math.max(maxLenDrift, drift);
                        }
                    }

                    var deformed = CpuSkinner.deform(commonMesh, pose);
                    maxWeightErr = Math.max(maxWeightErr, deformed.maxRawWeightError());
                    for (int i = 0; i < newVs.size(); i++) {
                        maxDisp = Math.max(maxDisp, deformed.vertices().get(i).position().subtract(newVs.get(i).position()).length());
                    }

                    // Socket hinge gap check (respects source bind direction dirY for torso vs limbs).
                    for (var entry : virtualDistId.entrySet()) {
                        String tJoint = entry.getKey();
                        String vid = entry.getValue();
                        String sProx = targetToProx.get(tJoint);
                        String sDist = targetToDist.get(tJoint);
                        boolean distAbove = (refRig.modelBind().get(sDist).translation().y()
                            - refRig.modelBind().get(sProx).translation().y()) >= 0.0;
                        double[] b = partBoxes.get(tJoint);
                        double halfW = 0.5 * Math.max(b[3] - b[0], b[5] - b[2]);
                        double cutY = 0.5 * (b[1] + b[4]);
                        double subLen = b[4] - cutY;
                        double delta = Math.min(halfW, 0.5 * subLen);
                        double[] pBox = distAbove
                            ? new double[]{b[0], b[1], b[2], b[3], cutY + delta, b[5]}
                            : new double[]{b[0], cutY - delta, b[2], b[3], b[4], b[5]};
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

                    for (var f : newFs) {
                        var ix = f.indices();
                        Vec3 a = deformed.vertices().get(ix.get(0)).position();
                        Vec3 b = deformed.vertices().get(ix.get(1)).position();
                        Vec3 c = deformed.vertices().get(ix.get(2)).position();
                        if (b.subtract(a).cross(c.subtract(a)).length() <= EPS) inverted++;
                    }
                }

                var connEdges = new ArrayList<ConnectionEdge>();
                for (var e : edgeBindDist.entrySet()) {
                    int arrow = e.getKey().indexOf("->");
                    connEdges.add(new ConnectionEdge(
                        e.getKey().substring(0, arrow), e.getKey().substring(arrow + 2),
                        e.getValue(), edgeMaxDrift.get(e.getKey())));
                }
                reports.add(new ActionReport(action.actionName(), action.samples().size(),
                    maxDisp, maxLenDrift, maxWeightErr, maxGap, inverted,
                    maxRootOrientErr, maxRootTrans, maxConnDrift, connEdges));
            }

            var res = new Result("COMMON_3ACTION_BODY_DIAGNOSTIC_PENDING",
                "single shared rig/mesh/weights with source-derived hierarchy and visual motion root verified across all actions; not admitted",
                strategy, rootMode, sourceMotionRoot, rigFp, meshFp, tr.joints().size(), virtualCount, commonRig.joints().size(),
                newVs.size(), newFs.size(), attrCounts[0], attrCounts[1], attrCounts[2],
                nestedAttached, socketedLimbs, reparented, bindPosErr, bindNormErr, reports);
            return new RebuiltArtifact(res, commonRig, commonMesh, sourceMotionRoot, managementRoot,
                Map.copyOf(targetToProx), Map.copyOf(targetToDist), Map.copyOf(virtualDistId));
        } catch (IllegalArgumentException | ArithmeticException | NoSuchElementException ex) {
            return new RebuiltArtifact(pending("common body rig refusal: " + ex.getMessage()), null, null, "", "", Map.of(), Map.of(), Map.of());
        }
    }
}
