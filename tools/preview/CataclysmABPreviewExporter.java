package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import dev.nire9734.epicfightposture.compat.humanoid.rig.*;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Local-only diagnostic comparison exporter for Cataclysm bosses (Ignis / Maledictus / Scylla):
 *   Left   : EF Source (BIPED, all 9 clips, 60fps)
 *   Center : Test B (3.4.0-derived body-region mapping + 4.0.0 ReferenceRigFitter; DIAGNOSTIC ONLY)
 *   Right  : Test C (4.0.0 auto body-region mapping + 4.0.0 ReferenceRigFitter; DIAGNOSTIC ONLY)
 *
 * Also writes per-part mapping tables (JSON + Markdown) under the output directory.
 * Never modifies BodyRegionMatcher / ReferenceRigFitter or introduces 3.4.0 tables into production.
 */
public final class CataclysmABPreviewExporter {
    private static boolean isAnc(Rig rig, String maybeAnc, String joint) {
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

    private static double[] mat3ToQuat(double m00, double m01, double m02,
                                       double m10, double m11, double m12,
                                       double m20, double m21, double m22) {
        double n0 = Math.sqrt(m00*m00+m10*m10+m20*m20); if (n0>1e-9){m00/=n0;m10/=n0;m20/=n0;}
        double n1 = Math.sqrt(m01*m01+m11*m11+m21*m21); if (n1>1e-9){m01/=n1;m11/=n1;m21/=n1;}
        double n2 = Math.sqrt(m02*m02+m12*m12+m22*m22); if (n2>1e-9){m02/=n2;m12/=n2;m22/=n2;}
        double tr = m00 + m11 + m22;
        double x, y, z, w;
        if (tr > 0) {
            double s = Math.sqrt(tr + 1.0) * 2;
            w = 0.25 * s; x = (m21 - m12) / s; y = (m02 - m20) / s; z = (m10 - m01) / s;
        } else if (m00 > m11 && m00 > m22) {
            double s = Math.sqrt(1.0 + m00 - m11 - m22) * 2;
            w = (m21 - m12) / s; x = 0.25 * s; y = (m01 + m10) / s; z = (m02 + m20) / s;
        } else if (m11 > m22) {
            double s = Math.sqrt(1.0 + m11 - m00 - m22) * 2;
            w = (m02 - m20) / s; x = (m01 + m10) / s; y = 0.25 * s; z = (m12 + m21) / s;
        } else {
            double s = Math.sqrt(1.0 + m22 - m00 - m11) * 2;
            w = (m10 - m01) / s; x = (m02 + m20) / s; y = (m12 + m21) / s; z = 0.25 * s;
        }
        return new double[]{x, y, z, w};
    }

    private static SourceRigSnapshot toSourceRigSnapshot(String bossName, ModelSnapshot snap, Map<String, String> nameOverride) {
        var rig = snap.rig();
        var mesh = snap.mesh().value().orElseThrow();
        Map<String, double[]> boundsByJoint = new LinkedHashMap<>();
        double[] all = {1e18, 1e18, 1e18, -1e18, -1e18, -1e18};
        for (var f : mesh.faces()) {
            String owner = f.ownerJoint().value().orElse(null);
            for (int vi : f.indices()) {
                var p = mesh.vertices().get(vi).position();
                all[0]=Math.min(all[0],p.x()); all[1]=Math.min(all[1],p.y()); all[2]=Math.min(all[2],p.z());
                all[3]=Math.max(all[3],p.x()); all[4]=Math.max(all[4],p.y()); all[5]=Math.max(all[5],p.z());
                if (owner != null) {
                    var b = boundsByJoint.computeIfAbsent(owner, k -> new double[]{1e18,1e18,1e18,-1e18,-1e18,-1e18});
                    b[0]=Math.min(b[0],p.x()); b[1]=Math.min(b[1],p.y()); b[2]=Math.min(b[2],p.z());
                    b[3]=Math.max(b[3],p.x()); b[4]=Math.max(b[4],p.y()); b[5]=Math.max(b[5],p.z());
                }
            }
        }
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        for (String jid : rig.parentFirst()) {
            var j = rig.byId().get(jid);
            String name = nameOverride.getOrDefault(jid, j.name());
            int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf(':'));
            if (slash >= 0 && slash + 1 < name.length()) name = name.substring(slash + 1);
            var bt = rig.modelBind().get(jid);
            var t = bt.translation();
            var c0 = bt.columnX();
            var c1 = bt.columnY();
            var c2 = bt.columnZ();
            double[] q = mat3ToQuat(c0.x(), c1.x(), c2.x(), c0.y(), c1.y(), c2.y(), c0.z(), c1.z(), c2.z());
            var rt = new RigidTransform(
                new SkeletonVec3((float)t.x(), (float)t.y(), (float)t.z()),
                new SkeletonQuat((float)q[0], (float)q[1], (float)q[2], (float)q[3]));
            double[] b = boundsByJoint.get(jid);
            BodyBounds bb = b == null ? null : new BodyBounds(
                new SkeletonVec3((float)b[0], (float)b[1], (float)b[2]),
                new SkeletonVec3((float)b[3], (float)b[4], (float)b[5]));
            nodes.put(jid, new SourceNodeSnapshot(jid, name, j.parentId().orElse(null), rt, bb, b != null));
        }
        BodyBounds total = new BodyBounds(
            new SkeletonVec3((float)all[0], (float)all[1], (float)all[2]),
            new SkeletonVec3((float)all[3], (float)all[4], (float)all[5]));
        return new SourceRigSnapshot(new SkeletonKey("cataclysm:" + bossName, bossName), nodes, total, false);
    }

    private static String mapSemanticToEfJoint(HumanoidJoint j) {
        return switch (j) {
            case ROOT -> "ef:0";
            case CHEST -> "ef:8";
            case HEAD -> "ef:9";
            case SHOULDER_RIGHT -> "ef:11";
            case ELBOW_RIGHT -> "ef:12";
            case SHOULDER_LEFT -> "ef:16";
            case ELBOW_LEFT -> "ef:17";
            case HIP_RIGHT -> "ef:1";
            case KNEE_RIGHT -> "ef:2";
            case HIP_LEFT -> "ef:4";
            case KNEE_LEFT -> "ef:5";
            default -> null;
        };
    }

    private static String nearestSemanticOwner(SourceRigSnapshot snap, Map<String, HumanoidJoint> direct, String id) {
        var cur = snap.node(id);
        while (true) {
            var o = direct.get(cur.id());
            if (o != null) return o.name();
            if (cur.parentId().isEmpty()) return "NONE(->ROOT)";
            cur = snap.node(cur.parentId().orElseThrow());
        }
    }

    private static List<BodyRegionMatcher.MatchPair> run400Auto(ModelSnapshot target, ModelSnapshot bipedSrc, List<BodyRegionMatcher.SourceRegion> sRegs) {
        var agg = BodyRegionMatcher.analyzeAggregated(target);
        var sr = bipedSrc.rig();
        var tgtRig = target.rig();
        var cands = agg.parts().stream()
            .filter(p -> p.kind() == BodyRegionMatcher.PartKind.PRIMARY_SOLID
                      || p.kind() == BodyRegionMatcher.PartKind.CONFLICTING_VARIANT).toList();
        record E(BodyRegionMatcher.SourceRegion s, BodyRegionMatcher.TargetPart t, double c, double cd, double sd) {}
        var edges = new ArrayList<E>();
        for (var tp : cands) for (var srg : sRegs) {
            boolean opp = Math.abs(tp.normCenter().x()) > 0.12 && Math.abs(srg.normCenter().x()) > 0.12 && tp.normCenter().x() * srg.normCenter().x() < 0;
            boolean ml = (Math.abs(tp.normCenter().x()) < 0.05 && Math.abs(srg.normCenter().x()) > 0.15)
                      || (Math.abs(srg.normCenter().x()) < 0.05 && Math.abs(tp.normCenter().x()) > 0.15);
            if (opp || ml) continue;
            double cd = tp.normCenter().subtract(srg.normCenter()).length(), sd = tp.normSize().subtract(srg.normSize()).length();
            double c = cd + 0.5 * sd;
            if (c <= 0.45) edges.add(new E(srg, tp, c, cd, sd));
        }
        edges.sort(Comparator.comparingDouble(E::c));
        var hubs = new HashSet<String>();
        for (var srg : sRegs) if (srg.subtreeJoints().size() == 1) hubs.add(srg.rootJoint());
        var nonEmptyTgt = new HashSet<String>();
        for (var tp : cands) nonEmptyTgt.add(tp.jointId());
        var tgtHubs = new HashSet<String>();
        for (String tj : tgtRig.parentFirst()) {
            int br = 0;
            for (String ch : tgtRig.children().get(tj)) {
                if (subtreeHasAny(tgtRig, ch, nonEmptyTgt)) br++;
            }
            if (br >= 3) tgtHubs.add(tj);
        }
        var uT = new HashSet<String>(); var uS = new HashSet<String>();
        var ms = new ArrayList<BodyRegionMatcher.MatchPair>();
        for (var e : edges) {
            if (uT.contains(e.t.jointId()) || uS.contains(e.s.rootJoint())) continue;
            boolean split = false;
            for (var pv : ms) {
                boolean a1 = isAnc(sr, e.s.rootJoint(), pv.sourceRoot()), a2 = isAnc(sr, pv.sourceRoot(), e.s.rootJoint());
                if (a1 || a2) {
                    String anc = a1 ? e.s.rootJoint() : pv.sourceRoot();
                    if (!hubs.contains(anc)) {
                        boolean ta = a1 ? isAnc(tgtRig, e.t.jointId(), pv.targetJoint()) : isAnc(tgtRig, pv.targetJoint(), e.t.jointId());
                        if (!ta) { split = true; break; }
                    }
                }
                boolean t1 = isAnc(tgtRig, e.t.jointId(), pv.targetJoint()), t2 = isAnc(tgtRig, pv.targetJoint(), e.t.jointId());
                if (t1 || t2) {
                    String tAnc = t1 ? e.t.jointId() : pv.targetJoint();
                    if (!tgtHubs.contains(tAnc)) {
                        boolean sa = t1 ? isAnc(sr, e.s.rootJoint(), pv.sourceRoot()) : isAnc(sr, pv.sourceRoot(), e.s.rootJoint());
                        if (!sa) { split = true; break; }
                    }
                }
            }
            if (split) continue;
            uT.add(e.t.jointId()); uS.add(e.s.rootJoint());
            ms.add(new BodyRegionMatcher.MatchPair(e.s.rootJoint(), e.s.distalJoint(), e.t.jointId(), e.c, e.cd, e.sd, true));
        }
        return ms;
    }

    private static ReferenceRigFitter.FittedArtifact buildArt(ModelSnapshot tgt, List<CommonBodyRigBuilder.ActionInput> actions,
            List<BodyRegionMatcher.MatchPair> matches, List<BodyRegionMatcher.SourceRegion> sRegs) {
        var usedT = new HashSet<String>();
        for (var m : matches) usedT.add(m.targetJoint());
        var rawParts = BodyRegionMatcher.classifyTarget(tgt);
        var unmatched = new ArrayList<String>();
        var synth = new ArrayList<BodyRegionMatcher.TargetPart>();
        for (var tp : rawParts) {
            if (tp.kind() != BodyRegionMatcher.PartKind.EMPTY && !usedT.contains(tp.jointId())) unmatched.add(tp.jointId());
            synth.add(new BodyRegionMatcher.TargetPart(tp.jointId(), tp.parentId(),
                tp.kind() == BodyRegionMatcher.PartKind.EMPTY ? BodyRegionMatcher.PartKind.EMPTY : BodyRegionMatcher.PartKind.PRIMARY_SOLID,
                "", tp.faces(), tp.min(), tp.max(), tp.normCenter(), tp.normSize(), tp.maxOverlapRatio(), tp.overlapWith()));
        }
        var sBm = new BodyRegionMatcher.Result("PARTIAL_BODY_DIAGNOSTIC_PENDING", "diag-only Test B vs C",
            synth, sRegs, matches, unmatched, List.of(), List.of(), 0.0);
        return ReferenceRigFitter.fitPreservingUnmatched(tgt, sBm, actions, CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
    }

    private record DenseClip(String label, double duration, int hz, List<double[]> times, List<List<AffineTransform>> models, List<String> jointOrder) {}

    private static DenseClip readDense(Path file) throws IOException {
        try (var i = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (!"EFPI-DENSE-60FPS-1".equals(i.readUTF())) throw new IOException("bad dense magic");
            String label = i.readUTF();
            double duration = i.readDouble();
            int hz = i.readInt();
            int frameCount = i.readInt();
            int jc = i.readInt();
            var jOrder = new ArrayList<String>(jc);
            for (int j = 0; j < jc; j++) jOrder.add(i.readUTF());
            var times = new ArrayList<double[]>(frameCount);
            var models = new ArrayList<List<AffineTransform>>(frameCount);
            for (int fi = 0; fi < frameCount; fi++) {
                times.add(new double[]{i.readDouble()});
                var list = new ArrayList<AffineTransform>(jc);
                for (int j = 0; j < jc; j++) {
                    float m00=i.readFloat(), m01=i.readFloat(), m02=i.readFloat(), m03=i.readFloat();
                    float m10=i.readFloat(), m11=i.readFloat(), m12=i.readFloat(), m13=i.readFloat();
                    float m20=i.readFloat(), m21=i.readFloat(), m22=i.readFloat(), m23=i.readFloat();
                    list.add(new AffineTransform(m00,m01,m02,m03, m10,m11,m12,m13, m20,m21,m22,m23));
                }
                models.add(list);
            }
            return new DenseClip(label, duration, hz, times, models, jOrder);
        }
    }

    private static String f4(double v) {
        if (Math.abs(v) < 1e-6) return "0";
        String s = String.format(Locale.ROOT, "%.4f", v);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            if (s.endsWith(".")) { s = s.substring(0, s.length() - 1); break; }
            s = s.substring(0, s.length() - 1);
        }
        return s.equals("-0") ? "0" : s;
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    private static String encodeTexture(Path texFile) throws IOException {
        if (!Files.exists(texFile)) return "";
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(texFile));
    }

    private static void appendMeshJson(StringBuilder sb, Mesh mesh, Rig rig, Map<String, Integer> jIdx) {
        sb.append("{\"v\":[");
        var vs = mesh.vertices();
        for (int i = 0; i < vs.size(); i++) {
            var p = vs.get(i).position();
            if (i > 0) sb.append(',');
            sb.append(f4(p.x())).append(',').append(f4(p.y())).append(',').append(f4(p.z()));
        }
        sb.append("],\"uv\":[");
        for (int i = 0; i < vs.size(); i++) {
            var uvs = vs.get(i).uvSets().value();
            double u = 0, v = 0;
            if (uvs.isPresent() && !uvs.get().isEmpty()) { u = uvs.get().get(0).u(); v = uvs.get().get(0).v(); }
            if (i > 0) sb.append(',');
            sb.append(f4(u)).append(',').append(f4(v));
        }
        sb.append("],\"w\":[");
        for (int i = 0; i < vs.size(); i++) {
            if (i > 0) sb.append(',');
            var infs = vs.get(i).skin().influences();
            int j0 = 0; double w0 = 1.0; int j1 = 0; double w1 = 0.0;
            if (!infs.isEmpty()) { j0 = jIdx.getOrDefault(infs.get(0).jointId(), 0); w0 = infs.get(0).weight(); }
            if (infs.size() > 1) { j1 = jIdx.getOrDefault(infs.get(1).jointId(), 0); w1 = infs.get(1).weight(); }
            sb.append(j0).append(',').append(f4(w0)).append(',').append(j1).append(',').append(f4(w1));
        }
        sb.append("],\"f\":[");
        var fs = mesh.faces();
        for (int i = 0; i < fs.size(); i++) {
            if (i > 0) sb.append(',');
            var idx = fs.get(i).indices();
            sb.append('[');
            for (int k = 0; k < idx.size(); k++) {
                if (k > 0) sb.append(',');
                sb.append(idx.get(k));
            }
            sb.append(']');
        }
        sb.append("],\"j\":[");
        var js = rig.joints();
        for (int i = 0; i < js.size(); i++) {
            if (i > 0) sb.append(',');
            int par = js.get(i).parentId().map(p -> jIdx.getOrDefault(p, -1)).orElse(-1);
            var bp = rig.modelBind().get(js.get(i).id()).translation();
            sb.append("[\"").append(esc(js.get(i).id())).append("\",").append(par).append(',')
              .append(f4(bp.x())).append(',').append(f4(bp.y())).append(',').append(f4(bp.z())).append(']');
        }
        sb.append("],\"inv\":[");
        for (int i = 0; i < js.size(); i++) {
            if (i > 0) sb.append(',');
            var m = rig.inverseModelBind().get(js.get(i).id());
            sb.append(f4(m.m00())).append(',').append(f4(m.m01())).append(',').append(f4(m.m02())).append(',').append(f4(m.tx())).append(',')
              .append(f4(m.m10())).append(',').append(f4(m.m11())).append(',').append(f4(m.m12())).append(',').append(f4(m.ty())).append(',')
              .append(f4(m.m20())).append(',').append(f4(m.m21())).append(',').append(f4(m.m22())).append(',').append(f4(m.tz()));
        }
        sb.append("]}");
    }

    private static void appendPoseFrames(StringBuilder sb, ReferenceRigFitter.FittedArtifact art, Rig srcRig,
                                         DenseClip dc, MotionQualityReport quality) throws IOException {
        var fr = art.fittedRig();
        var qualityClip = quality == null ? null : quality.clip(dc.label());
        sb.append('[');
        for (int fi = 0; fi < dc.times().size(); fi++) {
            if (fi > 0) sb.append(',');
            var rawList = dc.models().get(fi);
            var sMap = new HashMap<String, AffineTransform>();
            for (int ji = 0; ji < dc.jointOrder().size(); ji++) {
                sMap.put(dc.jointOrder().get(ji), rawList.get(ji));
            }
            var sp = Pose.fromModel(srcRig, sMap);
            var fp = MotionQualityReport.transfer(art, sp);
            if (qualityClip != null) qualityClip.sample(fi, dc.times().get(fi)[0], fp);
            sb.append('[');
            var fj = fr.joints();
            for (int ji = 0; ji < fj.size(); ji++) {
                if (ji > 0) sb.append(',');
                var m = fp.model().get(fj.get(ji).id());
                sb.append(f4(m.m00())).append(',').append(f4(m.m01())).append(',').append(f4(m.m02())).append(',').append(f4(m.tx())).append(',')
                  .append(f4(m.m10())).append(',').append(f4(m.m11())).append(',').append(f4(m.m12())).append(',').append(f4(m.ty())).append(',')
                  .append(f4(m.m20())).append(',').append(f4(m.m21())).append(',').append(f4(m.m22())).append(',').append(f4(m.tz()));
            }
            sb.append(']');
        }
        sb.append(']');
        if (qualityClip != null) qualityClip.finish();
    }

    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("efpi.motionQuality")) {
            export(args, null);
            return;
        }
        String filename = System.getProperty("efpi.observations")==null
            ? "cataclysm_motion_quality.jsonl" : "observation_motion_quality.jsonl";
        if (System.getProperty("efpi.observations")!=null && Boolean.getBoolean("efpi.branchExperiment")) filename = "branch_motion_quality.jsonl";
        if (Boolean.getBoolean("efpi.ordered")) filename="ordered_motion_quality.jsonl";
        if (Boolean.getBoolean("efpi.autoPivot")) filename="pivot_quality.jsonl";
        if (Boolean.getBoolean("efpi.rebuild")) filename=Boolean.getBoolean("efpi.localWeights")
            ?"local_weight_quality.jsonl":"rebuild_quality.jsonl";
        Path report = Path.of(args[0]).toAbsolutePath().resolveSibling(filename);
        Files.createDirectories(report.getParent());
        try (var writer = Files.newBufferedWriter(report, StandardCharsets.UTF_8)) {
            export(args, writer);
        }
    }

    private static void export(String[] args, Writer qualityOutput) throws Exception {
        long t0 = System.nanoTime();
        Path outHtml = Path.of(args[0]);
        Path outDir = outHtml.getParent();
        Files.createDirectories(outDir);
        Path denseDir = Path.of(args[1]);
        Path texDir = Path.of(args[2]);
        Path fixturesDir = Path.of(args[3]);
        Path ignisNamesPath = outDir.resolve("ignis_reflected_names.tsv");

        Map<String, String> ignisNames = new LinkedHashMap<>();
        if (Files.exists(ignisNamesPath)) {
            for (String line : Files.readAllLines(ignisNamesPath, StandardCharsets.UTF_8)) {
                var parts = line.split("\t");
                if (parts.length == 2) ignisNames.put(parts[0], parts[1]);
            }
        }

        // Load 9 EF BIPED replay fixtures + matching 60fps dense clips.
        var bipedInputs = new ArrayList<LocalReplay.Input>();
        try (var s = Files.list(fixturesDir)) {
            for (var p : s.filter(x -> x.toString().endsWith(".efpireplay")).sorted().toList()) {
                var in = LocalReplay.read(p);
                if (in.target().modelId().equals("diagnostic:basic") && !in.label().contains("spider")) {
                    bipedInputs.add(in);
                }
            }
        }
        bipedInputs.sort(Comparator.comparing(LocalReplay.Input::label));
        var denseByLabel = new LinkedHashMap<String, DenseClip>();
        try (var s = Files.list(denseDir)) {
            for (var p : s.filter(x -> x.toString().endsWith(".efpidense"))
                          .filter(x -> !x.getFileName().toString().startsWith("REF_"))
                          .filter(x -> !x.getFileName().toString().contains("spider")).sorted().toList()) {
                var dc = readDense(p);
                denseByLabel.put(dc.label(), dc);
            }
        }
        var denseClips = new ArrayList<DenseClip>();
        for (var in : bipedInputs) {
            var dc = denseByLabel.get(in.label());
            if (dc != null) denseClips.add(dc);
        }
        var bipedSrc = bipedInputs.get(0).source();
        var bipedRig = bipedSrc.rig();
        var bipedMesh = bipedSrc.mesh().value().orElseThrow();
        var sRegs = BodyRegionMatcher.extractSourceRegions(bipedSrc);
        var sRegById = new LinkedHashMap<String, BodyRegionMatcher.SourceRegion>();
        for (var sr : sRegs) sRegById.put(sr.rootJoint(), sr);
        var actions = bipedInputs.stream()
            .map(in -> new CommonBodyRigBuilder.ActionInput(in.label(), in.source(), in.samples())).toList();

        // Build per-boss Test B & Test C + per-part mapping table JSON & Markdown.
        String observations = System.getProperty("efpi.observations");
        boolean pivot=Boolean.getBoolean("efpi.autoPivot"), rebuild=Boolean.getBoolean("efpi.rebuild");
        if (Boolean.getBoolean("efpi.localWeights") && !rebuild)
            throw new IllegalArgumentException("localWeights requires rebuild");
        if ((pivot || rebuild) && (observations==null || !Boolean.getBoolean("efpi.branchExperiment")
            || (pivot && !Boolean.getBoolean("efpi.ordered")) || (pivot && rebuild)))
            throw new IllegalArgumentException("select one trial with observations and branchExperiment; autoPivot requires ordered");
        var bossNames = List.of("ignis", "maledictus", "scylla");
        var md = new StringBuilder("# Cataclysm 3体: 3.4.0由来（Test B）vs 4.0.0自動（Test C）パーツ対応表\n\n");
        md.append("※診断専用（ローカル限定・本番未接続）。第三者資産を含まない。\n\n");
        var mapJson = new StringBuilder("{\"bosses\":{");
        var htmlData = new StringBuilder("{\"srcTex\":\"").append(encodeTexture(texDir.resolve("biped_source.png"))).append("\",\"srcMesh\":");
        var sJIdx = new HashMap<String, Integer>();
        for (int i = 0; i < bipedRig.joints().size(); i++) sJIdx.put(bipedRig.joints().get(i).id(), i);
        appendMeshJson(htmlData, bipedMesh, bipedRig, sJIdx);
        var sourceQuality = qualityOutput == null ? null : new MotionQualityReport(qualityOutput, "biped|source", bipedMesh);
        htmlData.append(",\"clips\":[");
        for (int ci = 0; ci < denseClips.size(); ci++) {
            var dc = denseClips.get(ci);
            if (ci > 0) htmlData.append(',');
            String shortName = dc.label()
                .replace("9:epicfightepicfight:", "")
                .replace("16:combat_evolutioncombat_evolution:", "");
            htmlData.append("{\"name\":\"").append(esc(shortName)).append("\",\"dur\":").append(f4(dc.duration()))
                    .append(",\"hz\":").append(dc.hz()).append(",\"t\":[");
            for (int fi = 0; fi < dc.times().size(); fi++) {
                if (fi > 0) htmlData.append(',');
                htmlData.append(f4(dc.times().get(fi)[0]));
            }
            var sourceClip = sourceQuality == null ? null : sourceQuality.clip(dc.label());
            htmlData.append("],\"s\":[");
            for (int fi = 0; fi < dc.times().size(); fi++) {
                if (fi > 0) htmlData.append(',');
                htmlData.append('[');
                var raw = dc.models().get(fi);
                var sMap = new HashMap<String, AffineTransform>();
                for (int ji = 0; ji < dc.jointOrder().size(); ji++) sMap.put(dc.jointOrder().get(ji), raw.get(ji));
                if (sourceClip != null) sourceClip.sample(fi, dc.times().get(fi)[0], Pose.fromModel(bipedRig, sMap));
                for (int ji = 0; ji < bipedRig.joints().size(); ji++) {
                    if (ji > 0) htmlData.append(',');
                    var m = sMap.getOrDefault(bipedRig.joints().get(ji).id(), AffineTransform.IDENTITY);
                    htmlData.append(f4(m.m00())).append(',').append(f4(m.m01())).append(',').append(f4(m.m02())).append(',').append(f4(m.tx())).append(',')
                            .append(f4(m.m10())).append(',').append(f4(m.m11())).append(',').append(f4(m.m12())).append(',').append(f4(m.ty())).append(',')
                            .append(f4(m.m20())).append(',').append(f4(m.m21())).append(',').append(f4(m.m22())).append(',').append(f4(m.tz()));
                }
                htmlData.append(']');
            }
            if (sourceClip != null) sourceClip.finish();
            htmlData.append("]}");
        }
        htmlData.append("],\"bosses\":{");

        for (int bi = 0; bi < bossNames.size(); bi++) {
            String boss = bossNames.get(bi);
            if (bi > 0) { htmlData.append(','); mapJson.append(','); }
            var tgt = LocalReplay.read(denseDir.resolve("mobs/cataclysm_" + boss + ".efpireplay")).target();
            var tm = tgt.mesh().value().orElseThrow();
            var nameMap = boss.equals("ignis") ? ignisNames : Map.<String, String>of();
            var srs = toSourceRigSnapshot(boss, tgt, nameMap);

            // Count direct faces per joint
            Map<String, Integer> facesByJ = new HashMap<>();
            for (var f : tm.faces()) f.ownerJoint().value().ifPresent(id -> facesByJ.merge(id, 1, Integer::sum));

            // Test B: 3.4.0 ConservativeHumanoidSemanticAnalyzer
            HumanoidSemanticAnalysis analysis = null;
            String testBReason = "";
            try {
                analysis = ConservativeHumanoidSemanticAnalyzer.INSTANCE.analyze(srs);
            } catch (IllegalArgumentException ex) {
                testBReason = ex.getMessage();
            }
            var direct340 = new LinkedHashMap<String, HumanoidJoint>();
            var testBMatches = new ArrayList<BodyRegionMatcher.MatchPair>();
            var usedTB = new HashSet<String>();
            var usedSB = new HashSet<String>();
            if (analysis != null) {
                for (var e : analysis.candidates().entrySet()) {
                    var c = e.getValue();
                    if (c.origin() == JointOrigin.SOURCE && c.sourceNodeId().isPresent()) {
                        direct340.putIfAbsent(c.sourceNodeId().get(), e.getKey());
                        String efId = mapSemanticToEfJoint(e.getKey());
                        if (efId != null && sRegById.containsKey(efId)
                            && usedTB.add(c.sourceNodeId().get()) && usedSB.add(efId)) {
                            testBMatches.add(new BodyRegionMatcher.MatchPair(efId, sRegById.get(efId).distalJoint(), c.sourceNodeId().get(), 0, 0, 0, true));
                        }
                    }
                }
            }
            if (observations != null) {
                var input = Path.of(observations,"observe-"+boss+".tsv");
                var evidence = new ObservationExperiment(input,tgt.rig(),
                    Set.of("neutral","look","walk","attack","variant"));
                ObservationExperiment.windows(input,Set.of("neutral","look","walk","attack","variant"),
                    bipedSrc,tgt,nameMap,testBMatches);
                var alternatives = evidence.compare(bipedSrc,tgt,nameMap,testBMatches);
                if (Boolean.getBoolean("efpi.attach")) {
                    var frames=new ArrayList<AttachmentTrial.Frame>();
                    for (var dc:denseClips) {
                        boolean train=!dc.label().startsWith("EXECUTION ");
                        for (int t=0;t<dc.models().size();t+=train?10:5) {
                            var model=new LinkedHashMap<String,AffineTransform>();
                            for (int j=0;j<dc.jointOrder().size();j++) model.put(dc.jointOrder().get(j),dc.models().get(t).get(j));
                            frames.add(new AttachmentTrial.Frame(dc.label(),Pose.fromModel(bipedRig,model),train));
                        }
                    }
                    var series=new AttachmentTrial.Series(input);
                    StructureExperiment.log(boss,"REFERENCE",testBMatches,bipedRig,tgt.rig(),nameMap,0);
                    var control=new ArrayList<BodyRegionMatcher.MatchPair>();
                    // Explicit research controls never enter candidate generation or selection.
                    for (var line:Files.readAllLines(Path.of(System.getProperty("efpi.controls")))) {
                        var fields=line.split("\\s+");
                        if (!fields[0].equals(boss)) continue;
                        var src=bipedRig.joints().stream().filter(j->j.name().equals(fields[1])).toList();
                        var dst=tgt.rig().joints().stream().filter(j->nameMap.getOrDefault(j.id(),j.name()).equals(fields[2])).toList();
                        if (src.size()!=1 || dst.size()!=1) throw new IllegalArgumentException("ambiguous control "+line);
                        var id=src.get(0).id();
                        control.add(new BodyRegionMatcher.MatchPair(id,sRegById.get(id).distalJoint(),dst.get(0).id(),0,0,0,true));
                    }
                    if (control.size()<2) throw new IllegalArgumentException("missing diagnostic controls");
                    StructureExperiment.log(boss,"CONTROL",control,bipedRig,tgt.rig(),nameMap,0);
                    var checked=buildArt(tgt,actions,control,sRegs);
                    var reference=new AttachmentTrial(boss+"/BC",checked,tgt,bipedRig,series);
                    var trials=new LinkedHashMap<String,AttachmentTrial>();
                    AttachmentTrial.Result best=null;
                    String chosen="";
                    int support=-1;
                    for (String mode:List.of("NAME_HOLD","NAME_EXPAND","NAME_PROTECT")) {
                        var pairs=alternatives.get(mode);
                        if (pairs==null || pairs.size()<2) continue;
                        int hits=StructureExperiment.lexicalSupport(pairs,bipedRig,tgt.rig(),nameMap);
                        var trial=new AttachmentTrial(boss+"/"+mode,buildArt(tgt,actions,pairs,sRegs),tgt,bipedRig,series);
                        trials.put(mode,trial);
                        var score=trial.run(tgt,frames,true);
                        // Reopen correspondence on a failed gate. Prefer semantic support before geometric quality.
                        if (best==null || hits>support || (hits==support &&
                            (score.failures()<best.failures() || (score.failures()==best.failures() && score.score()<best.score())))) {
                            best=score; support=hits; chosen=mode;
                        }
                        System.out.println("ITER "+boss+" "+mode+" hits="+hits+" "+score+" retained="+chosen);
                        if (score.failures()==0 && hits==pairs.size()) break;
                    }
                    System.out.println("LOCK "+boss+" "+chosen);
                    trials.get("NAME_HOLD").run(tgt,frames,false);
                    reference.run(tgt,frames,false);
                    if (!chosen.equals("NAME_HOLD")) trials.get(chosen).run(tgt,frames,false);
                    continue;
                }
                if (Boolean.getBoolean("efpi.rebuild")) {
                    var original=buildArt(tgt,actions,alternatives.get("NAME_HOLD"),sRegs);
                    if (Boolean.getBoolean("efpi.joint")) {
                        var trial=new JointTrial(boss,original,bipedRig);
                        for (var dc:denseClips) {
                            boolean training=!dc.label().startsWith("EXECUTION ");
                            for (int t=0;t<dc.models().size();t+=training?10:5) {
                                var model=new LinkedHashMap<String,AffineTransform>();
                                for (int j=0;j<dc.jointOrder().size();j++) model.put(dc.jointOrder().get(j),dc.models().get(t).get(j));
                                trial.frame(Pose.fromModel(bipedRig,model),training);
                            }
                        }
                        trial.run(tgt,true);
                        continue;
                    }
                    var patch=new SurfaceRebuild(boss,tgt,original);
                    if (Boolean.getBoolean("efpi.localWeights")) {
                        var train=new ArrayList<Pose>();
                        for (var dc:denseClips) {
                            if (!(dc.label().startsWith("ASSASSINATION ") || dc.label().startsWith("GUARD_BREAK "))) continue;
                            for (int t=0;t<dc.models().size();t+=10) {
                                var model=new LinkedHashMap<String,AffineTransform>();
                                for (int j=0;j<dc.jointOrder().size();j++) model.put(dc.jointOrder().get(j),dc.models().get(t).get(j));
                                train.add(MotionQualityReport.transfer(original,Pose.fromModel(bipedRig,model)));
                            }
                        }
                        patch.optimize(train);
                    }
                    var assembled=patch.assembled();
                    var fixed=new FixedContact(original.fittedMesh(),assembled.fittedMesh(),original.sourceToTargetPart());
                    for (var dc:denseClips) {
                        for (var frame:dc.models()) {
                            var model=new LinkedHashMap<String,AffineTransform>();
                            for (int i=0;i<dc.jointOrder().size();i++) model.put(dc.jointOrder().get(i),frame.get(i));
                            var pose=Pose.fromModel(bipedRig,model);
                            patch.sample(pose);
                            fixed.sample(MotionQualityReport.transfer(original,pose));
                        }
                        fixed.finish(boss,dc.label());
                    }
                    patch.report();
                    if (qualityOutput!=null) trial(qualityOutput,boss+"|REBUILD",tgt,bipedRig,assembled,denseClips);
                    continue;
                }
                if (Boolean.getBoolean("efpi.autoPivot")) {
                    var train=new ArrayList<Pose>();
                    for (var dc:denseClips) {
                        if (!(dc.label().startsWith("ASSASSINATION ") || dc.label().startsWith("GUARD_BREAK "))) continue;
                        for (int t=0;t<dc.models().size();t+=10) {
                            var model=new LinkedHashMap<String,AffineTransform>();
                            for (int j=0;j<dc.jointOrder().size();j++) model.put(dc.jointOrder().get(j),dc.models().get(t).get(j));
                            train.add(Pose.fromModel(bipedRig,model));
                        }
                    }
                    var fit=buildArt(tgt,actions,alternatives.get("NAME_EXPAND"),sRegs);
                    var winner=new PivotSelection(fit).choose(boss,tgt,train);
                    if (qualityOutput!=null) trial(qualityOutput,boss+"|AUTO",tgt,bipedRig,winner,denseClips);
                    continue;
                }
                String[] probe=System.getProperty("efpi.sharedProbe","").split(",");
                if (probe.length==3 && boss.equals(probe[0])) {
                    var fixed=buildArt(tgt,actions,alternatives.get("NAME_HOLD"),sRegs);
                    var ordered=alternatives.get("NAME_EXPAND");
                    var separate=ordered==null ? null : new SharedSurfaceExperiment(tgt,bipedRig,
                        buildArt(tgt,actions,ordered,sRegs),probe[1],probe[2]);
                    var experiment=new SharedSurfaceExperiment(tgt,bipedRig,fixed,probe[1],probe[2]);
                    for (var dc:denseClips) for (var frame:dc.models()) {
                        var model=new LinkedHashMap<String,AffineTransform>();
                        for (int i=0;i<dc.jointOrder().size();i++) model.put(dc.jointOrder().get(i),frame.get(i));
                        var sourcePose=Pose.fromModel(bipedRig,model);
                        experiment.sample(sourcePose);
                        if (separate!=null) separate.sample(sourcePose);
                    }
                    experiment.report();
                    if (separate!=null) {
                        separate.report();
                        try (var writer=Files.newBufferedWriter(outDir.resolve("distal_trial.jsonl"),StandardCharsets.UTF_8)) {
                            trial(writer,boss+"|DISTAL_ONLY",tgt,bipedRig,separate.distalTrial(),denseClips);
                        }
                    }
                }
                if (qualityOutput != null) {
                    for (var e : alternatives.entrySet()) {
                        boolean selected = Boolean.getBoolean("efpi.branchExperiment")
                            ? e.getKey().endsWith("_COMBINED") || e.getKey().endsWith("_HOLD")
                            : e.getKey().endsWith("_ALL");
                        if (Boolean.getBoolean("efpi.ordered")) {
                            selected=e.getKey().endsWith("_PARTIAL") || e.getKey().endsWith("_EXPAND");
                        }
                        if (!selected || e.getValue().size()<2) continue;
                        var fit = buildArt(tgt,actions,e.getValue(),sRegs);
                        if (fit.fittedMesh()!=null)
                            trial(qualityOutput,boss+"|"+e.getKey(),tgt,bipedRig,fit,denseClips);
                    }
                }
                continue;
            }
            ReferenceRigFitter.FittedArtifact artB = null;
            if (testBMatches.size() >= 2) {
                artB = buildArt(tgt, actions, testBMatches, sRegs);
            }

            // Test C: 4.0.0 auto matching
            var testCMatches = run400Auto(tgt, bipedSrc, sRegs);
            var map400ByTarget = new LinkedHashMap<String, BodyRegionMatcher.MatchPair>();
            for (var mp : testCMatches) map400ByTarget.put(mp.targetJoint(), mp);
            var artC = buildArt(tgt, actions, testCMatches, sRegs);

            System.out.printf("BOSS %-10s | TestB=%s (matches=%d%s) | TestC=OK (matches=%d, j=%d, uv=%d/%d)%n",
                boss, artB != null ? "OK" : "HELD", testBMatches.size(),
                testBReason.isEmpty() ? "" : ", reason=" + testBReason,
                testCMatches.size(), artC.result().fittedJoints(),
                artC.result().facesWithUv(), artC.result().totalFaces());

            // Write Markdown + JSON mapping table
            md.append("## ").append(boss).append("\n\n");
            md.append("- Test B（3.4.0由来）: ").append(artB != null ? "**成立（診断用）**" : "**保留**").append(testBReason.isEmpty() ? "" : " — `" + testBReason + "`").append("\n");
            md.append("- Test C（4.0.0自動）: 診断用プレビュー（").append(testCMatches.size()).append(" primary matches）\n\n");
            md.append("| Part ID | Name | Parent | Faces | 3.4.0 Role | 3.4.0 Owner | 3.4.0 EF | 4.0.0 Auto | Cost |\n");
            md.append("|---|---|---|---|---|---|---|---|---|\n");
            mapJson.append('"').append(boss).append("\":{\"testBStatus\":\"").append(artB != null ? "OK_DIAG" : "HELD")
                   .append("\",\"testBReason\":\"").append(esc(testBReason)).append("\",\"parts\":[");
            int pi = 0;
            for (String jid : tgt.rig().parentFirst()) {
                var n = srs.node(jid);
                int fc = facesByJ.getOrDefault(jid, 0);
                String role340 = analysis == null ? "REJECTED" : (direct340.containsKey(jid) ? "DIRECT" : "FOLLOW");
                String owner340 = analysis == null ? "-" : nearestSemanticOwner(srs, direct340, jid);
                String ef340 = direct340.containsKey(jid) ? String.valueOf(mapSemanticToEfJoint(direct340.get(jid))) : "-";
                var m4 = map400ByTarget.get(jid);
                String ef400 = m4 != null ? m4.sourceRoot() + " (" + bipedRig.byId().get(m4.sourceRoot()).name() + ")" : "-";
                String cost400 = m4 != null ? String.format(Locale.ROOT, "%.3f", m4.cost()) : "-";
                md.append("| `").append(jid).append("` | `").append(n.name()).append("` | `").append(n.parentId().orElse("-"))
                  .append("` | ").append(fc).append(" | ").append(role340).append(" | ").append(owner340)
                  .append(" | ").append(ef340).append(" | ").append(ef400).append(" | ").append(cost400).append(" |\n");
                if (pi++ > 0) mapJson.append(',');
                mapJson.append("{\"id\":\"").append(esc(jid)).append("\",\"name\":\"").append(esc(n.name()))
                       .append("\",\"parent\":\"").append(esc(n.parentId().orElse(""))).append("\",\"faces\":").append(fc)
                       .append(",\"r340\":\"").append(role340).append("\",\"o340\":\"").append(esc(owner340))
                       .append("\",\"ef340\":\"").append(esc(ef340)).append("\",\"ef400\":\"").append(esc(ef400))
                       .append("\",\"cost400\":").append(m4 != null ? f4(m4.cost()) : "null").append('}');
            }
            md.append("\n");
            mapJson.append("]}");

            var qualityB = qualityOutput == null || artB == null ? null
                : new MotionQualityReport(qualityOutput, boss + "|B", artB.fittedMesh());
            var qualityC = qualityOutput == null ? null
                : new MotionQualityReport(qualityOutput, boss + "|C", artC.fittedMesh());
            if (qualityB != null) qualityB.probe(bipedRig, tgt, artB);
            if (qualityC != null) qualityC.probe(bipedRig, tgt, artC);

            if (qualityOutput != null && Boolean.getBoolean("efpi.graphExperiment")) {
                analyzeGraph(qualityOutput, boss, tgt, bipedRig, sRegs, actions, denseClips);
            }

            if (qualityOutput != null && Boolean.getBoolean("efpi.structureExperiment")) {
                StructureExperiment.log(boss,"B",testBMatches,bipedRig,tgt.rig(),nameMap,0);
                StructureExperiment.log(boss,"C",testCMatches,bipedRig,tgt.rig(),nameMap,0);
                var parts = BodyRegionMatcher.analyzeAggregated(tgt).parts();
                var graph = RegionGraphExperiment.search(bipedRig,tgt.rig(),sRegs,parts).get(0);
                StructureExperiment.log(boss,"graph",graph.matches(),bipedRig,tgt.rig(),nameMap,0);
                for (var mode : StructureExperiment.Mode.values()) {
                    long start = System.nanoTime();
                    var pairs = StructureExperiment.solve(bipedRig,tgt.rig(),sRegs,parts,nameMap,mode);
                    StructureExperiment.log(boss,mode.name(),pairs,bipedRig,tgt.rig(),nameMap,System.nanoTime()-start);
                    if (pairs.size() < 2) continue;
                    var fit = buildArt(tgt,actions,pairs,sRegs);
                    if (fit.fittedMesh() != null)
                        trial(qualityOutput,boss+"|"+mode,tgt,bipedRig,fit,denseClips);
                    else System.out.println("HELD "+boss+" "+mode+" "+fit.result().state());
                }
            }

            // Write HTML boss payload
            htmlData.append('"').append(boss).append("\":{\"tex\":\"").append(encodeTexture(texDir.resolve(boss + ".png")))
                    .append("\",\"testBStatus\":\"").append(artB != null ? "OK_DIAG" : "HELD")
                    .append("\",\"testBReason\":\"").append(esc(testBReason)).append("\",\"testB\":");
            if (artB != null) {
                var jB = new HashMap<String, Integer>();
                for (int i = 0; i < artB.fittedRig().joints().size(); i++) jB.put(artB.fittedRig().joints().get(i).id(), i);
                htmlData.append("{\"j\":").append(artB.result().fittedJoints())
                        .append(",\"uv\":\"").append(artB.result().facesWithUv()).append('/').append(artB.result().totalFaces())
                        .append("\",\"trans\":\"").append(f4(artB.localTransScale().x())).append(',').append(f4(artB.localTransScale().y())).append(',').append(f4(artB.localTransScale().z()))
                        .append("\",\"m\":");
                appendMeshJson(htmlData, artB.fittedMesh(), artB.fittedRig(), jB);
                htmlData.append(",\"p\":[");
                for (int ci = 0; ci < denseClips.size(); ci++) {
                    if (ci > 0) htmlData.append(',');
                    appendPoseFrames(htmlData, artB, bipedRig, denseClips.get(ci), qualityB);
                }
                htmlData.append("]}");
            } else {
                htmlData.append("null");
            }
            var jC = new HashMap<String, Integer>();
            for (int i = 0; i < artC.fittedRig().joints().size(); i++) jC.put(artC.fittedRig().joints().get(i).id(), i);
            htmlData.append(",\"testC\":{\"j\":").append(artC.result().fittedJoints())
                    .append(",\"uv\":\"").append(artC.result().facesWithUv()).append('/').append(artC.result().totalFaces())
                    .append("\",\"trans\":\"").append(f4(artC.localTransScale().x())).append(',').append(f4(artC.localTransScale().y())).append(',').append(f4(artC.localTransScale().z()))
                    .append("\",\"m\":");
            appendMeshJson(htmlData, artC.fittedMesh(), artC.fittedRig(), jC);
            htmlData.append(",\"p\":[");
            for (int ci = 0; ci < denseClips.size(); ci++) {
                if (ci > 0) htmlData.append(',');
                appendPoseFrames(htmlData, artC, bipedRig, denseClips.get(ci), qualityC);
            }
            htmlData.append("]}}");
        }
        mapJson.append("}}");
        htmlData.append("}}");

        if (observations != null) return;
        Path outJson = outDir.resolve("cataclysm_340_vs_400_mapping.json");
        Path outMd = outDir.resolve("cataclysm_340_vs_400_mapping.md");
        Files.writeString(outJson, mapJson.toString(), StandardCharsets.UTF_8);
        Files.writeString(outMd, md.toString(), StandardCharsets.UTF_8);
        Files.writeString(outHtml, buildHtml(htmlData.toString()), StandardCharsets.UTF_8);
        double mb = Files.size(outHtml) / (1024.0 * 1024.0);
        System.out.printf("Wrote %s (%.2f MB, %.2fs)%n", outHtml, mb, (System.nanoTime() - t0) / 1e9);
        System.out.printf("Wrote %s & %s%n", outJson, outMd);
    }

    private static void analyzeGraph(Writer output, String boss, ModelSnapshot target, Rig source,
                                     List<BodyRegionMatcher.SourceRegion> regions,
                                     List<CommonBodyRigBuilder.ActionInput> actions, List<DenseClip> clips) throws IOException {
        var hypotheses = RegionGraphExperiment.search(source, target.rig(), regions,
            BodyRegionMatcher.analyzeAggregated(target).parts());
        var best = hypotheses.get(0);
        if (best.matches().size() < 2) {
            System.out.printf("GRAPH %s held with %d matches%n", boss, best.matches().size());
            return;
        }
        var fit = buildArt(target, actions, best.matches(), regions);
        System.out.printf(Locale.ROOT, "GRAPH %s %s matches=%d cost=%.4f next=%.4f%n",
            boss, fit.result().state(), best.matches().size(), best.cost(), hypotheses.get(1).cost());
        if (fit.fittedMesh() == null) return;
        trial(output,boss+"|graph",target,source,fit,clips);
    }

    private static void trial(Writer output, String key, ModelSnapshot target, Rig source,
                              ReferenceRigFitter.FittedArtifact fit, List<DenseClip> clips) throws IOException {
        var audit = new TransferAudit(source,fit);
        var report = new MotionQualityReport(output,key,fit.fittedMesh());
        report.probe(source, target, fit);
        for (var dc : clips) {
            var qualityClip = report.clip(dc.label());
            for (int frame = 0; frame < dc.times().size(); frame++) {
                var model = new LinkedHashMap<String, AffineTransform>();
                for (int j = 0; j < dc.jointOrder().size(); j++) {
                    model.put(dc.jointOrder().get(j), dc.models().get(frame).get(j));
                }
                var pose = Pose.fromModel(source,model);
                var transferred = MotionQualityReport.transfer(fit,pose);
                audit.sample(pose,transferred);
                qualityClip.sample(frame, dc.times().get(frame)[0], transferred);
            }
            qualityClip.finish();
        }
        audit.print(key);
    }

    private static String buildHtml(String dataJson) {
        return """
<!doctype html>
<html lang="ja"><head><meta charset="utf-8">
<title>EFPI 4.0.0 — Cataclysm Test B (3.4.0) vs Test C (4.0.0) 60fps Preview</title>
<style>
  *{box-sizing:border-box}body{margin:0;background:#11161c;color:#e6edf3;font:13px/1.4 system-ui,sans-serif;overflow:hidden}
  #bar{display:flex;flex-wrap:wrap;gap:8px;align-items:center;padding:8px 12px;background:#161b22;border-bottom:1px solid #30363d}
  select,button,input[type=range]{background:#21262d;color:#e6edf3;border:1px solid #30363d;border-radius:6px;padding:4px 8px;font:inherit}
  button{cursor:pointer}button:hover{background:#30363d}button.on{background:#1f6feb;border-color:#388bfd}
  label{display:flex;gap:4px;align-items:center;white-space:nowrap}
  #wrap{position:relative;width:100vw;height:calc(100vh - 90px)}
  canvas{display:block;width:100%;height:100%}
  #hud{position:absolute;left:10px;top:8px;display:flex;gap:12px;flex-wrap:wrap;background:rgba(13,17,23,.82);padding:5px 10px;border-radius:6px;border:1px solid #30363d;pointer-events:none;font-size:12px}
  #legend{padding:5px 12px;background:#161b22;border-top:1px solid #30363d;color:#8b949e;font-size:12px}
</style></head><body>
<div id="bar">
  <label>Mob <select id="mobSel"><option value="maledictus">maledictus</option><option value="scylla">scylla</option><option value="ignis">ignis</option></select></label>
  <label>Clip <select id="clipSel"></select></label>
  <button id="playBtn" class="on">⏸</button>
  <button id="prevBtn">◀</button><button id="nextBtn">▶</button>
  <input id="seek" type="range" min="0" max="1" value="0" style="width:200px">
  <span id="timeLbl">0.000s</span>
  <label>Mode <select id="modeSel"><option value="tex">Texture</option><option value="solid">Solid</option><option value="weight">Weight</option><option value="uv">UV Checker</option><option value="norm">Normal RGB</option></select></label>
  <button id="bindBtn">Bind Pose</button>
  <button id="armBtn">Armature</button>
  <button id="wireBtn">Wire</button>
  <button id="gndBtn" class="on">Ground</button>
</div>
<div id="wrap"><canvas id="cv"></canvas><div id="hud"></div></div>
<div id="legend">左: EF Source (BIPED) ｜ 中: Test B (3.4.0由来 + 4.0.0 retarget・診断専用) ｜ 右: Test C (4.0.0自動 + 4.0.0 retarget・診断専用) ｜ 同一時刻・同一視点・同一縮尺・Y=0地面 ｜ Drag: 回転 / Wheel: Zoom / Space: 再生 / ←→: コマ送り</div>
<script>
const D = %DATA%;
const cv = document.getElementById('cv'), ctx = cv.getContext('2d');
const mobSel = document.getElementById('mobSel'), clipSel = document.getElementById('clipSel');
const seek = document.getElementById('seek'), timeLbl = document.getElementById('timeLbl'), hud = document.getElementById('hud');
const modeSel = document.getElementById('modeSel');
let playing = true, isBind = false, showArm = false, showWire = false, showGnd = true;
let yaw = 0.45, pitch = 0.22, dist = 9.5, frame = 0, acc = 0, lastT = performance.now();
const texCache = new Map();
function getTex(uri) {
  if (!uri) return null;
  if (texCache.has(uri)) return texCache.get(uri);
  const img = new Image(); const rec = {img, data:null, w:0, h:0, ok:false};
  img.onload = () => {
    const c = document.createElement('canvas'); c.width = img.width; c.height = img.height;
    const g = c.getContext('2d'); g.imageSmoothingEnabled = false; g.drawImage(img, 0, 0);
    rec.data = g.getImageData(0, 0, img.width, img.height).data; rec.w = img.width; rec.h = img.height; rec.ok = true;
  };
  img.src = uri; texCache.set(uri, rec); return rec;
}
D.clips.forEach((c, i) => { const o = document.createElement('option'); o.value = i; o.textContent = c.name; clipSel.appendChild(o); });
document.getElementById('playBtn').onclick = e => { playing = !playing; e.target.textContent = playing ? '⏸' : '▶'; e.target.classList.toggle('on', playing); };
document.getElementById('bindBtn').onclick = e => { isBind = !isBind; e.target.classList.toggle('on', isBind); };
document.getElementById('armBtn').onclick = e => { showArm = !showArm; e.target.classList.toggle('on', showArm); };
document.getElementById('wireBtn').onclick = e => { showWire = !showWire; e.target.classList.toggle('on', showWire); };
document.getElementById('gndBtn').onclick = e => { showGnd = !showGnd; e.target.classList.toggle('on', showGnd); };
document.getElementById('prevBtn').onclick = () => { playing = false; step(-1); };
document.getElementById('nextBtn').onclick = () => { playing = false; step(1); };
seek.oninput = () => { frame = +seek.value; };
mobSel.onchange = () => { frame = 0; };
clipSel.onchange = () => { frame = 0; };
let dragging = false, lx = 0, ly = 0;
cv.onmousedown = e => { dragging = true; lx = e.clientX; ly = e.clientY; };
window.onmouseup = () => dragging = false;
window.onmousemove = e => { if (!dragging) return; yaw += (e.clientX - lx) * 0.008; pitch = Math.max(-1.2, Math.min(1.2, pitch + (e.clientY - ly) * 0.008)); lx = e.clientX; ly = e.clientY; };
cv.onwheel = e => { e.preventDefault(); dist = Math.max(2.5, Math.min(28, dist * (1 + e.deltaY * 0.001))); };
window.onkeydown = e => { if (e.code === 'Space') { e.preventDefault(); document.getElementById('playBtn').click(); } if (e.code === 'ArrowLeft') step(-1); if (e.code === 'ArrowRight') step(1); };
function step(d) { const c = D.clips[+clipSel.value]; frame = (frame + d + c.t.length) % c.t.length; }

function skinMesh(mDef, mats, ox) {
  const v = mDef.v, w = mDef.w, inv = mDef.inv, n = v.length / 3;
  const out = new Float32Array(n * 3);
  for (let i = 0; i < n; i++) {
    const x = v[i*3], y = v[i*3+1], z = v[i*3+2];
    const j0 = w[i*4], w0 = w[i*4+1], j1 = w[i*4+2], w1 = w[i*4+3];
    let sx = 0, sy = 0, sz = 0;
    const apply = (ji, wt) => {
      if (wt <= 0) return;
      const io = ji * 12, mo = ji * 12;
      const lx = inv[io]*x + inv[io+1]*y + inv[io+2]*z + inv[io+3];
      const ly = inv[io+4]*x + inv[io+5]*y + inv[io+6]*z + inv[io+7];
      const lz = inv[io+8]*x + inv[io+9]*y + inv[io+10]*z + inv[io+11];
      if (!mats) { sx += x*wt; sy += y*wt; sz += z*wt; return; }
      sx += (mats[mo]*lx + mats[mo+1]*ly + mats[mo+2]*lz + mats[mo+3]) * wt;
      sy += (mats[mo+4]*lx + mats[mo+5]*ly + mats[mo+6]*lz + mats[mo+7]) * wt;
      sz += (mats[mo+8]*lx + mats[mo+9]*ly + mats[mo+10]*lz + mats[mo+11]) * wt;
    };
    apply(j0, w0); apply(j1, w1);
    out[i*3] = sx + ox; out[i*3+1] = sy; out[i*3+2] = sz;
  }
  return out;
}

function render(now) {
  const dt = (now - lastT) / 1000; lastT = now;
  const W = cv.width = cv.clientWidth, H = cv.height = cv.clientHeight;
  const cIdx = +clipSel.value, clip = D.clips[cIdx], bossName = mobSel.value, boss = D.bosses[bossName];
  if (playing && !isBind) { acc += dt; const stepT = 1 / clip.hz; while (acc >= stepT) { acc -= stepT; frame = (frame + 1) % clip.t.length; } }
  seek.max = clip.t.length - 1; seek.value = frame;
  timeLbl.textContent = isBind ? 'BIND' : `${clip.t[frame].toFixed(3)}s (${frame+1}/${clip.t.length})`;

  ctx.fillStyle = '#0d1117'; ctx.fillRect(0, 0, W, H);
  const cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
  const f = Math.min(W, H) * 0.85, tgtY = 1.4;
  const proj = (x, y, z) => {
    const dx = x, dy = y - tgtY, dz = z;
    const rx = dx * cy - dz * sy, rz0 = dx * sy + dz * cy;
    const ry = dy * cp - rz0 * sp, rz = dy * sp + rz0 * cp + dist;
    if (rz < 0.2) return null;
    return [W * 0.5 + rx * f / rz, H * 0.5 - ry * f / rz, rz];
  };

  if (showGnd) {
    ctx.strokeStyle = 'rgba(139,148,158,0.22)'; ctx.lineWidth = 1;
    for (let g = -8; g <= 8; g++) {
      let a = proj(g, 0, -5), b = proj(g, 0, 5); if (a && b) { ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke(); }
      a = proj(-8, 0, g * 0.625); b = proj(8, 0, g * 0.625); if (a && b) { ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke(); }
    }
  }

  const gap = 4.6;
  const models = [{name: 'EF Source', m: D.srcMesh, p: isBind ? null : clip.s[frame], ox: -gap, tex: getTex(D.srcTex), tint: [170,195,235]}];
  if (boss.testB) models.push({name: 'Test B (3.4.0)', m: boss.testB.m, p: isBind ? null : boss.testB.p[cIdx][frame], ox: 0, tex: getTex(boss.tex), tint: [140,220,165]});
  models.push({name: 'Test C (4.0.0)', m: boss.testC.m, p: isBind ? null : boss.testC.p[cIdx][frame], ox: gap, tex: getTex(boss.tex), tint: [235,190,140]});

  const tris = [];
  const mode = modeSel.value;
  for (const mod of models) {
    const pts = skinMesh(mod.m, mod.p, mod.ox);
    const fs = mod.m.f, uvs = mod.m.uv, ws = mod.m.w;
    for (const face of fs) {
      if (face.length < 3) continue;
      for (let k = 1; k < face.length - 1; k++) {
        const i0 = face[0], i1 = face[k], i2 = face[k+1];
        const p0 = proj(pts[i0*3], pts[i0*3+1], pts[i0*3+2]);
        const p1 = proj(pts[i1*3], pts[i1*3+1], pts[i1*3+2]);
        const p2 = proj(pts[i2*3], pts[i2*3+1], pts[i2*3+2]);
        if (!p0 || !p1 || !p2) continue;
        const e1x = pts[i1*3]-pts[i0*3], e1y = pts[i1*3+1]-pts[i0*3+1], e1z = pts[i1*3+2]-pts[i0*3+2];
        const e2x = pts[i2*3]-pts[i0*3], e2y = pts[i2*3+1]-pts[i0*3+1], e2z = pts[i2*3+2]-pts[i0*3+2];
        let nx = e1y*e2z - e1z*e2y, ny = e1z*e2x - e1x*e2z, nz = e1x*e2y - e1y*e2x;
        const nl = Math.hypot(nx, ny, nz) || 1; nx /= nl; ny /= nl; nz /= nl;
        const shade = 0.45 + 0.55 * Math.abs(nx * 0.35 + ny * 0.65 + nz * 0.65);
        let fill;
        if (mode === 'tex' && mod.tex && mod.tex.ok) {
          const u = ((uvs[i0*2] + uvs[i1*2] + uvs[i2*2]) / 3) % 1;
          const v = ((uvs[i0*2+1] + uvs[i1*2+1] + uvs[i2*2+1]) / 3) % 1;
          const tx = Math.max(0, Math.min(mod.tex.w - 1, Math.floor((u < 0 ? u + 1 : u) * mod.tex.w)));
          const ty = Math.max(0, Math.min(mod.tex.h - 1, Math.floor((v < 0 ? v + 1 : v) * mod.tex.h)));
          const o = (ty * mod.tex.w + tx) * 4;
          const a = mod.tex.data[o+3] / 255;
          if (a < 0.08) continue;
          fill = `rgb(${Math.round(mod.tex.data[o]*shade)},${Math.round(mod.tex.data[o+1]*shade)},${Math.round(mod.tex.data[o+2]*shade)})`;
        } else if (mode === 'norm') {
          fill = `rgb(${Math.round((nx*0.5+0.5)*255)},${Math.round((ny*0.5+0.5)*255)},${Math.round((nz*0.5+0.5)*255)})`;
        } else if (mode === 'uv') {
          const u = Math.floor(((uvs[i0*2]+uvs[i1*2]+uvs[i2*2])/3)*16);
          const v = Math.floor(((uvs[i0*2+1]+uvs[i1*2+1]+uvs[i2*2+1])/3)*16);
          fill = ((u+v)&1) ? `rgb(${Math.round(230*shade)},${Math.round(230*shade)},${Math.round(230*shade)})` : `rgb(${Math.round(60*shade)},${Math.round(110*shade)},${Math.round(170*shade)})`;
        } else if (mode === 'weight') {
          const j = ws[i0*4];
          const r = (j * 67 + 90) % 255, g = (j * 131 + 60) % 255, b = (j * 197 + 120) % 255;
          fill = `rgb(${Math.round(r*shade)},${Math.round(g*shade)},${Math.round(b*shade)})`;
        } else {
          fill = `rgb(${Math.round(mod.tint[0]*shade)},${Math.round(mod.tint[1]*shade)},${Math.round(mod.tint[2]*shade)})`;
        }
        tris.push([p0, p1, p2, (p0[2]+p1[2]+p2[2])/3, fill]);
      }
    }
  }
  tris.sort((a, b) => b[3] - a[3]);
  ctx.lineWidth = 0.6;
  for (const t of tris) {
    ctx.beginPath(); ctx.moveTo(t[0][0], t[0][1]); ctx.lineTo(t[1][0], t[1][1]); ctx.lineTo(t[2][0], t[2][1]); ctx.closePath();
    ctx.fillStyle = t[4]; ctx.fill();
    if (showWire) { ctx.strokeStyle = 'rgba(0,0,0,0.45)'; ctx.stroke(); }
  }
  if (showArm) {
    ctx.strokeStyle = '#ffdf5d'; ctx.lineWidth = 1.4;
    for (const mod of models) {
      const js = mod.m.j;
      const gp = i => {
        if (!mod.p) return [js[i][2]+mod.ox, js[i][3], js[i][4]];
        const mo = i * 12; return [mod.p[mo+3]+mod.ox, mod.p[mo+7], mod.p[mo+11]];
      };
      for (let i = 0; i < js.length; i++) {
        if (js[i][1] < 0) continue;
        const a = gp(js[i][1]), b = gp(i);
        const pa = proj(a[0], a[1], a[2]), pb = proj(b[0], b[1], b[2]);
        if (pa && pb) { ctx.beginPath(); ctx.moveTo(pa[0], pa[1]); ctx.lineTo(pb[0], pb[1]); ctx.stroke(); }
      }
    }
  }
  // Labels above each lane
  ctx.font = 'bold 13px system-ui,sans-serif'; ctx.textAlign = 'center';
  const lbls = [['EF Source', -gap, '#9ecbff'], [boss.testB ? 'Test B (3.4.0)' : 'Test B: HELD (no leg nodes)', 0, boss.testB ? '#7ee787' : '#f85149'], ['Test C (4.0.0)', gap, '#ffa657']];
  for (const [txt, x, col] of lbls) { const p = proj(x, 3.6, 0); if (p) { ctx.fillStyle = col; ctx.fillText(txt, p[0], p[1]); } }

  hud.innerHTML = `<span><b>${bossName}</b></span><span><b>${isBind?'BIND POSE':clip.name}</b></span>`
    + `<span>Test B: <b>${boss.testB ? `OK_DIAG j=${boss.testB.j} uv=${boss.testB.uv} trans=(${boss.testB.trans})` : 'HELD ('+boss.testBReason+')'}</b></span>`
    + `<span>Test C: <b>DIAG j=${boss.testC.j} uv=${boss.testC.uv} trans=(${boss.testC.trans})</b></span>`;
  requestAnimationFrame(render);
}
requestAnimationFrame(render);
</script></body></html>
""".replace("%DATA%", dataJson);
    }
}
