package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Local-only 60fps/30fps cross-rig research preview exporter:
 *   Left   : EF Source (selected reference rig + animated clip)
 *   Center : Approach B (ReferenceRigFitter) OR explicit hold/reject banner (never a fake model)
 *   Right  : Target Original (unmodified target model in rest/bind pose)
 *
 * Output MUST remain under .efpi-local/ (third-party geometry/pose/texture data is local-only).
 */
public final class PreviewExporter {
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

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    private static String f4(double v) {
        if (Math.abs(v) < 5e-5) return "0";
        String s = String.format(Locale.ROOT, "%.4f", v);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            if (s.endsWith(".")) { s = s.substring(0, s.length() - 1); break; }
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String loadTexDataUri(Path texDir, String filename) throws IOException {
        Path p = texDir.resolve(filename);
        if (!Files.isRegularFile(p)) return "";
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(p));
    }

    private static void appendMat12(StringBuilder sb, AffineTransform m) {
        sb.append('[').append(f4(m.m00())).append(',').append(f4(m.m01())).append(',').append(f4(m.m02())).append(',').append(f4(m.tx())).append(',')
          .append(f4(m.m10())).append(',').append(f4(m.m11())).append(',').append(f4(m.m12())).append(',').append(f4(m.ty())).append(',')
          .append(f4(m.m20())).append(',').append(f4(m.m21())).append(',').append(f4(m.m22())).append(',').append(f4(m.tz())).append(']');
    }

    private static Map<String, Integer> indexJoints(Rig rig) {
        var map = new LinkedHashMap<String, Integer>();
        int i = 0;
        for (var j : rig.joints()) map.put(j.id(), i++);
        return map;
    }

    private static void appendBindMats(StringBuilder sb, Rig rig) {
        sb.append('[');
        var js = rig.joints();
        for (int i = 0; i < js.size(); i++) {
            if (i > 0) sb.append(',');
            appendMat12(sb, rig.modelBind().get(js.get(i).id()));
        }
        sb.append(']');
    }

    private static void appendCompactModel(StringBuilder sb, Rig rig, Mesh mesh, Set<String> virtualIds, String motionRootId) {
        var jIdx = indexJoints(rig);
        sb.append("{\"bones\":[");
        var joints = rig.joints();
        for (int i = 0; i < joints.size(); i++) {
            if (i > 0) sb.append(',');
            var j = joints.get(i);
            int p = j.parentId().map(jIdx::get).orElse(-1);
            int kind = j.id().equals(motionRootId) ? 2 : (virtualIds.contains(j.id()) ? 1 : 0);
            sb.append('[').append(p).append(',').append(kind).append(']');
        }
        sb.append("],\"bind\":");
        appendBindMats(sb, rig);
        sb.append(",\"verts\":[");
        var vs = mesh.vertices();
        for (int i = 0; i < vs.size(); i++) {
            if (i > 0) sb.append(',');
            var v = vs.get(i);
            sb.append('[');
            boolean first = true;
            for (var inf : v.skin().influences()) {
                if (inf.weight() <= 0) continue;
                if (!first) sb.append(',');
                first = false;
                int ji = jIdx.get(inf.jointId());
                Vec3 lp = rig.inverseModelBind().get(inf.jointId()).transformPoint(v.position());
                sb.append('[').append(ji).append(',').append(f4(inf.weight())).append(',')
                  .append(f4(lp.x())).append(',').append(f4(lp.y())).append(',').append(f4(lp.z())).append(']');
            }
            sb.append(']');
        }
        sb.append("],\"faces\":[");
        var fs = mesh.faces();
        for (int i = 0; i < fs.size(); i++) {
            if (i > 0) sb.append(',');
            var f = fs.get(i);
            var ix = f.indices();
            sb.append("[[").append(ix.get(0));
            for (int k = 1; k < ix.size(); k++) sb.append(',').append(ix.get(k));
            String dom = ""; double bw = -1;
            for (var inf : vs.get(ix.get(0)).skin().influences()) {
                if (inf.weight() > bw) { bw = inf.weight(); dom = inf.jointId(); }
            }
            sb.append("],").append(jIdx.getOrDefault(dom, 0)).append(',');
            boolean allUv = true;
            for (int vi : ix) {
                var uvs = vs.get(vi).uvSets().value();
                if (uvs.isEmpty() || uvs.get().isEmpty()) { allUv = false; break; }
            }
            if (allUv) {
                sb.append('[');
                for (int k = 0; k < ix.size(); k++) {
                    if (k > 0) sb.append(',');
                    var uv = vs.get(ix.get(k)).uvSets().value().orElseThrow().get(0);
                    sb.append('[').append(f4(uv.u())).append(',').append(f4(uv.v())).append(']');
                }
                sb.append(']');
            } else sb.append("null");
            sb.append(']');
        }
        sb.append("]}");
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

    private record RefBundle(String name, String texFile, ModelSnapshot source, List<LocalReplay.Input> clipInputs, List<DenseClip> denseClips) {}

    public static void main(String[] args) throws Exception {
        if (args.length < 3 || !Boolean.getBoolean("efpi.motionQuality")) {
            export(args, null);
            return;
        }
        Path report = Path.of(args[0]).toAbsolutePath().resolveSibling("matrix_motion_quality.jsonl");
        Files.createDirectories(report.getParent());
        try (var writer = Files.newBufferedWriter(report, StandardCharsets.UTF_8)) {
            export(args, writer);
        }
    }

    private static void export(String[] args, Writer qualityOutput) throws Exception {
        long tStart = System.nanoTime();
        if (args.length < 3) {
            System.err.println("Usage: PreviewExporter <output.html> <denseDir> <fixture1.efpireplay> [fixture2...]");
            System.exit(1);
        }
        Path outPath = Path.of(args[0]);
        Path denseDir = Path.of(args[1]);
        Path texDir = denseDir.getParent() != null ? denseDir.getParent().resolve("textures") : Path.of(".efpi-local/textures");
        var denseByLabel = new LinkedHashMap<String, DenseClip>();
        try (var stream = Files.list(denseDir)) {
            for (var p : stream.filter(x -> x.toString().endsWith(".efpidense")).sorted().toList()) {
                var dc = readDense(p);
                denseByLabel.put(dc.label(), dc);
            }
        }
        var bipedInputs = new ArrayList<LocalReplay.Input>();
        ModelSnapshot zombie = null, bipedSrc = null;
        for (int i = 2; i < args.length; i++) {
            var in = LocalReplay.read(Path.of(args[i]));
            if (in.target().modelId().equals("diagnostic:basic") && !in.label().contains("spider")) {
                if (zombie == null) { zombie = in.target(); bipedSrc = in.source(); }
                bipedInputs.add(in);
            }
        }
        if (zombie == null || bipedInputs.isEmpty()) throw new IllegalStateException("No biped fixtures");
        bipedInputs.sort(Comparator.comparing(LocalReplay.Input::label));

        // Load all 5 reference rigs.
        var refs = new LinkedHashMap<String, RefBundle>();
        var bipedDense = new ArrayList<DenseClip>();
        var bipedMatchedInputs = new ArrayList<LocalReplay.Input>();
        for (var in : bipedInputs) {
            var dc = denseByLabel.get(in.label());
            if (dc != null) { bipedDense.add(dc); bipedMatchedInputs.add(in); }
        }
        refs.put("biped", new RefBundle("biped", "biped_source.png", bipedSrc, bipedMatchedInputs, bipedDense));

        Path srcDir = denseDir.resolve("sources");
        if (Files.isDirectory(srcDir)) {
            for (var entry : List.of(
                Map.entry("enderman", "enderman.png"),
                Map.entry("iron_golem", "iron_golem.png"),
                Map.entry("vex", "vex.png"),
                Map.entry("spider", "spider.png"),
                Map.entry("dragon", "ender_dragon.png"),
                Map.entry("wither", "wither.png")
            )) {
                String rName = entry.getKey();
                Path rp = srcDir.resolve("ref_" + rName + ".efpireplay");
                if (!Files.isRegularFile(rp)) continue;
                var rIn = LocalReplay.read(rp);
                var rDense = denseByLabel.values().stream()
                    .filter(dc -> dc.label().startsWith("REF_" + rName + " ")).findFirst().orElse(null);
                if (rDense != null) {
                    refs.put(rName, new RefBundle(rName, entry.getValue(), rIn.source(), List.of(rIn), List.of(rDense)));
                }
            }
        }

        // Load all 11 target mobs (6 existing + Dragon, Wither, Cataclysm Ignis/Maledictus/Scylla).
        var targets = new LinkedHashMap<String, ModelSnapshot>();
        targets.put("zombie", zombie);
        Path mobsDir = denseDir.resolve("mobs");
        if (Files.isDirectory(mobsDir)) {
            for (String mName : List.of("skeleton", "enderman", "iron_golem", "vex", "spider", "wither")) {
                Path mpPosed = mobsDir.resolve("minecraft_" + mName + "_posed.efpireplay");
                Path mp = (mName.equals("spider") && Files.isRegularFile(mpPosed))
                    ? mpPosed : mobsDir.resolve("minecraft_" + mName + ".efpireplay");
                if (Files.isRegularFile(mp)) targets.put(mName, LocalReplay.read(mp).target());
            }
            Path dp = mobsDir.resolve("minecraft_ender_dragon.efpireplay");
            if (Files.isRegularFile(dp)) {
                targets.put("ender_dragon", dev.nire9734.epicfightposture.compat.humanoid.client.EnderDragonProceduralSnapshotProvider
                    .expand(LocalReplay.read(dp).target()));
            }
            for (String cName : List.of("ignis", "maledictus", "scylla")) {
                Path cp = mobsDir.resolve("cataclysm_" + cName + ".efpireplay");
                if (Files.isRegularFile(cp)) targets.put(cName, LocalReplay.read(cp).target());
            }
        }

        // Unified global bounding span across ALL models for honest scale comparison.
        double gMinY = 0.0, gMaxY = 2.05, gMaxX = 0.6;
        for (var t : targets.values()) {
            for (var v : t.mesh().value().orElseThrow().vertices()) {
                gMinY = Math.min(gMinY, v.position().y()); gMaxY = Math.max(gMaxY, v.position().y());
                gMaxX = Math.max(gMaxX, Math.abs(v.position().x()));
            }
        }
        double unifiedSpan = Math.max(gMaxY - gMinY, gMaxX * 2.0);
        double unifiedCy = 0.5 * (gMinY + gMaxY);

        var json = new StringBuilder(8 * 1024 * 1024);
        json.append("{\"span\":").append(f4(unifiedSpan)).append(",\"cy\":").append(f4(unifiedCy)).append(",");

        // Emit textures map.
        json.append("\"tex\":{");
        int ti = 0;
        for (String fn : List.of("biped_source.png", "zombie.png", "skeleton.png", "enderman.png", "iron_golem.png", "vex.png", "spider.png",
            "ender_dragon.png", "wither.png", "ignis.png", "maledictus.png", "scylla.png")) {
            if (ti++ > 0) json.append(',');
            json.append('"').append(esc(fn)).append("\":\"").append(loadTexDataUri(texDir, fn)).append('"');
        }
        json.append("},\"targets\":{");
        int tIdx = 0;
        for (var te : targets.entrySet()) {
            if (tIdx++ > 0) json.append(',');
            var tm = te.getValue().mesh().value().orElseThrow();
            double minX = 1e9, maxX = -1e9;
            for (var v : tm.vertices()) { minX = Math.min(minX, v.position().x()); maxX = Math.max(maxX, v.position().x()); }
            double spacing = Math.max(2.40, (maxX - minX) * 1.45 + 0.90);
            json.append('"').append(esc(te.getKey())).append("\":{\"texFile\":\"").append(esc(te.getKey() + ".png"))
                .append("\",\"j\":").append(te.getValue().rig().joints().size())
                .append(",\"ox\":").append(f4(spacing)).append(",\"model\":");
            appendCompactModel(json, te.getValue().rig(), tm, Set.of(), te.getValue().rig().parentFirst().get(0));
            json.append('}');
        }
        json.append("},\"refs\":{");
        int rIdx = 0;
        for (var re : refs.entrySet()) {
            if (rIdx++ > 0) json.append(',');
            var rb = re.getValue();
            var sr = rb.source.rig();
            var sm = rb.source.mesh().value().orElseThrow();
            json.append('"').append(esc(rb.name)).append("\":{\"texFile\":\"").append(esc(rb.texFile))
                .append("\",\"j\":").append(sr.joints().size())
                .append(",\"model\":");
            appendCompactModel(json, sr, sm, Set.of(), sr.parentFirst().get(0));
            json.append(",\"clips\":[");
            for (int ci = 0; ci < rb.denseClips.size(); ci++) {
                if (ci > 0) json.append(',');
                var dc = rb.denseClips.get(ci);
                String shortLabel = dc.label()
                    .replace("9:epicfightepicfight:", "")
                    .replace("16:combat_evolutioncombat_evolution:", "")
                    .replace("REF_" + rb.name + " ", "");
                json.append("{\"name\":\"").append(esc(shortLabel))
                    .append("\",\"dur\":").append(f4(dc.duration()))
                    .append(",\"hz\":").append(dc.hz())
                    .append(",\"t\":[");
                for (int fi = 0; fi < dc.times().size(); fi++) {
                    if (fi > 0) json.append(',');
                    json.append(f4(dc.times().get(fi)[0]));
                }
                json.append("],\"s\":[");
                var sj = sr.joints();
                for (int fi = 0; fi < dc.times().size(); fi++) {
                    if (fi > 0) json.append(',');
                    json.append('[');
                    var rawList = dc.models().get(fi);
                    var sMap = new HashMap<String, AffineTransform>();
                    for (int j = 0; j < dc.jointOrder().size(); j++) sMap.put(dc.jointOrder().get(j), rawList.get(j));
                    for (int j = 0; j < sj.size(); j++) { if (j > 0) json.append(','); appendMat12(json, sMap.get(sj.get(j).id())); }
                    json.append(']');
                }
                json.append("]}");
            }
            json.append("]}");
        }

        if (qualityOutput != null) {
            for (var rb : refs.values()) {
                var report = new MotionQualityReport(qualityOutput, rb.name + "|source", rb.source.mesh().value().orElseThrow());
                for (var dc : rb.denseClips) {
                    var qualityClip = report.clip(dc.label());
                    for (int frame = 0; frame < dc.times().size(); frame++) {
                        qualityClip.sample(frame, dc.times().get(frame)[0], sourcePose(rb.source.rig(), dc, frame));
                    }
                    qualityClip.finish();
                }
            }
        }

        // Emit matrix pairs (key = "<ref>|<target>").
        json.append("},\"pairs\":{");
        int pIdx = 0, okPairs = 0, heldPairs = 0, totalFrames = 0;
        for (var re : refs.entrySet()) {
            var rb = re.getValue();
            var sr = rb.source.rig();
            for (var te : targets.entrySet()) {
                if (pIdx++ > 0) json.append(',');
                String key = rb.name + "|" + te.getKey();
                var target = te.getValue();
                var bm = BodyRegionMatcher.match(rb.source, target);
                if (Boolean.getBoolean("efpi.structureExperiment")) StructureExperiment.matrix(key, rb.source, target, bm);
                int primCount = (int) bm.targetParts().stream().filter(tp -> tp.kind() == BodyRegionMatcher.PartKind.PRIMARY_SOLID).count();
                String mapStr = bm.matches().size() + "/" + primCount;
                json.append('"').append(esc(key)).append("\":{\"matchState\":\"").append(esc(bm.state()))
                    .append("\",\"map\":\"").append(mapStr).append('"');
                var actions = rb.clipInputs.stream()
                    .map(in -> new CommonBodyRigBuilder.ActionInput(in.label(), in.source(), in.samples())).toList();
                ReferenceRigFitter.FittedArtifact artB = null;
                boolean diagOnly = false;
                String diagNote = "";
                if ("FULL_BODY_DIAGNOSTIC_PENDING".equals(bm.state())) {
                    artB = ReferenceRigFitter.fit(target, bm, actions, CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
                } else if ("PARTIAL_BODY_DIAGNOSTIC_PENDING".equals(bm.state())
                    && ((rb.name.equals("wither") && te.getKey().equals("wither"))
                        || (rb.name.equals("dragon") && te.getKey().equals("ender_dragon")))) {
                    artB = ReferenceRigFitter.fitPreservingUnmatched(target, bm, actions, CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
                    diagOnly = true;
                    diagNote = "PARTIAL_PRESERVED (extra=" + artB.result().preservedExtraParts() + ")";
                } else if (rb.name.equals("biped")
                    && (te.getKey().equals("ignis") || te.getKey().equals("maledictus") || te.getKey().equals("scylla"))) {
                    // Diagnostic preview only (never alters production BodyRegionMatcher admission).
                    var agg = BodyRegionMatcher.analyzeAggregated(target);
                    var sRegs = BodyRegionMatcher.extractSourceRegions(rb.source);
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
                    var uT = new HashSet<String>(); var uS = new HashSet<String>();
                    var ms = new ArrayList<BodyRegionMatcher.MatchPair>();
                    var tgtRig = target.rig();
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
                    var allUn = new ArrayList<String>();
                    var rawParts = BodyRegionMatcher.classifyTarget(target);
                    var synth = new ArrayList<BodyRegionMatcher.TargetPart>();
                    for (var tp : rawParts) {
                        if (tp.kind() != BodyRegionMatcher.PartKind.EMPTY && !uT.contains(tp.jointId())) allUn.add(tp.jointId());
                        synth.add(new BodyRegionMatcher.TargetPart(tp.jointId(), tp.parentId(),
                            tp.kind() == BodyRegionMatcher.PartKind.EMPTY ? BodyRegionMatcher.PartKind.EMPTY : BodyRegionMatcher.PartKind.PRIMARY_SOLID,
                            "", tp.faces(), tp.min(), tp.max(), tp.normCenter(), tp.normSize(), tp.maxOverlapRatio(), tp.overlapWith()));
                    }
                    var sBm = new BodyRegionMatcher.Result("PARTIAL_BODY_DIAGNOSTIC_PENDING", "diag-only preview",
                        synth, sRegs, ms, allUn, List.of(), List.of(), (double) ms.size() / Math.max(1, cands.size()));
                    artB = ReferenceRigFitter.fitPreservingUnmatched(target, sBm, actions, CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
                    diagOnly = true;
                    diagNote = "DIAG_ONLY aggConf=" + agg.remainingConflicts() + " extra=" + artB.result().preservedExtraParts();
                } else {
                    heldPairs++;
                    json.append(",\"ok\":false,\"reason\":\"").append(esc(bm.reason())).append("\"}");
                    continue;
                }
                boolean fitGood = artB != null && ("REF_FIT_3ACTION_DIAGNOSTIC_PENDING".equals(artB.result().state())
                    || (diagOnly && "REF_FIT_WITH_PRESERVED_EXTRA_PENDING".equals(artB.result().state())));
                if (!fitGood) {
                    heldPairs++;
                    json.append(",\"ok\":false,\"reason\":\"").append(esc(artB == null ? "null fit" : artB.result().reason())).append("\"}");
                    continue;
                }
                if (Boolean.getBoolean("efpi.joint")) {
                    if (!diagOnly) okPairs++;
                    if (Arrays.asList(System.getProperty("efpi.pairs","").split(",")).contains(key)) {
                        if (Boolean.getBoolean("efpi.attach")) {
                            var frames=new ArrayList<AttachmentTrial.Frame>();
                            for (var dc:rb.denseClips) for (int t=0;t<dc.models().size();t++)
                                frames.add(new AttachmentTrial.Frame(dc.label(),sourcePose(sr,dc,t),false));
                            var trial=new AttachmentTrial(key,artB,target,sr,new AttachmentTrial.Series(null));
                            trial.run(target,frames,false);
                            continue;
                        }
                        var trial=new JointTrial(key,artB,sr);
                        for (var dc:rb.denseClips) for (int t=0;t<dc.models().size();t+=5)
                            trial.frame(sourcePose(sr,dc,t),t%20==0);
                        trial.run(target,true);
                    }
                    continue;
                }
                var quality = qualityOutput == null ? null : new MotionQualityReport(qualityOutput, key, artB.fittedMesh());
                if (quality != null) quality.probe(sr, target, artB);
                var pivotTrial = quality != null && key.equals(System.getProperty("efpi.authoredPivotPair"))
                    ? AuthoredPivotExperiment.moveOneToOnePivots(target, artB) : null;
                var pivotQuality = pivotTrial == null ? null
                    : new MotionQualityReport(qualityOutput, key + "|authoredPivot", pivotTrial);
                var baselineFit = artB;
                boolean isolate = pivotTrial != null && Boolean.getBoolean("efpi.structureExperiment");
                var shared = isolate ? new MotionQualityReport(qualityOutput,key+"|rigidShared",
                    AuthoredPivotExperiment.rigidShared(artB)) : null;
                var axes = isolate ? new MotionQualityReport(qualityOutput,key+"|authoredAxes",artB.fittedMesh()) : null;
                var audit = isolate ? new TransferAudit(sr,artB) : null;
                if (isolate) System.out.println("ALIGN "+artB.bindAlignRotations().keySet());
                if (pivotQuality != null) {
                    pivotQuality.probe(sr, target, artB.sourceToTargetPart(),
                        pose -> AuthoredPivotExperiment.transfer(pivotTrial, baselineFit, pose));
                }
                if (!diagOnly) okPairs++;
                json.append(",\"ok\":true,\"diagOnly\":").append(diagOnly)
                    .append(",\"diagNote\":\"").append(esc(diagNote))
                    .append("\",\"jB\":").append(artB.result().fittedJoints())
                    .append(",\"uvB\":\"").append(artB.result().facesWithUv()).append('/').append(artB.result().totalFaces())
                    .append("\",\"mB\":");
                appendCompactModel(json, artB.fittedRig(), artB.fittedMesh(), Set.of(), artB.sourceMotionRoot());
                json.append(",\"clips\":[");
                for (int ci = 0; ci < rb.denseClips.size(); ci++) {
                    if (ci > 0) json.append(',');
                    var dc = rb.denseClips.get(ci);
                    var qualityClip = quality == null ? null : quality.clip(dc.label());
                    var pivotClip = pivotQuality == null ? null : pivotQuality.clip(dc.label());
                    var sharedClip = isolate ? shared.clip(dc.label()) : null;
                    var axisClip = isolate ? axes.clip(dc.label()) : null;
                    double maxConn = 0;
                    var fSb = new StringBuilder(dc.times().size() * 480);
                    for (int fi = 0; fi < dc.times().size(); fi++) {
                        totalFrames++;
                        if (fi > 0) fSb.append(',');
                        var sp = sourcePose(sr, dc, fi);
                        var pB = MotionQualityReport.transfer(artB, sp);
                        if (isolate) {
                            audit.sample(sp,pB);
                            sharedClip.sample(fi,dc.times().get(fi)[0],pB);
                            var plain = AuthoredPivotExperiment.authoredAxes(pB,target.rig(),artB.sourceToTargetPart());
                            axisClip.sample(fi,dc.times().get(fi)[0],plain);
                        }
                        if (qualityClip != null) qualityClip.sample(fi, dc.times().get(fi)[0], pB);
                        if (pivotClip != null) {
                            pivotClip.sample(fi, dc.times().get(fi)[0], AuthoredPivotExperiment.transfer(pivotTrial, artB, sp));
                        }
                        for (var j : artB.fittedRig().joints()) {
                            if (j.parentId().isEmpty() || !sr.byId().containsKey(j.id())) continue;
                            String par = j.parentId().get();
                            Vec3 sLocalCur = sp.model().get(par).inverse().multiply(sp.model().get(j.id())).translation();
                            Vec3 sLocalDelta = sLocalCur.subtract(sr.byId().get(j.id()).localBind().translation());
                            Vec3 sc = artB.localTransScale();
                            Vec3 sd = new Vec3(sLocalDelta.x() * sc.x(), sLocalDelta.y() * sc.y(), sLocalDelta.z() * sc.z());
                            double expLen = artB.fittedRig().byId().get(j.id()).localBind().translation().add(sd).length();
                            double cur = pB.model().get(j.id()).translation().subtract(pB.model().get(par).translation()).length();
                            maxConn = Math.max(maxConn, Math.abs(cur - expLen));
                        }
                        fSb.append('[');
                        var bj = artB.fittedRig().joints();
                        for (int j = 0; j < bj.size(); j++) { if (j > 0) fSb.append(','); appendMat12(fSb, pB.model().get(bj.get(j).id())); }
                        fSb.append(']');
                    }
                    if (qualityClip != null) qualityClip.finish();
                    if (pivotClip != null) pivotClip.finish();
                    if (isolate) { sharedClip.finish(); axisClip.finish(); }
                    json.append("{\"connB\":\"").append(String.format(Locale.ROOT, "%.1e", maxConn))
                        .append("\",\"b\":[").append(fSb).append("]}");
                }
                if (isolate) audit.print(key);
                json.append("]}");
                System.out.printf("  OK %-22s jB=%2d uv=%d/%d%n", key, artB.result().fittedJoints(), artB.result().facesWithUv(), artB.result().totalFaces());
            }
        }
        json.append("}}");

        if (Boolean.getBoolean("efpi.joint")) {
            System.out.printf("MATRIX established=%d held=%d%n",okPairs,heldPairs);
            return;
        }
        String html = TEMPLATE.replace("__EFPI_DATA__", json.toString());
        Files.createDirectories(outPath.getParent());
        Files.writeString(outPath, html, StandardCharsets.UTF_8);
        System.out.printf("Wrote cross-rig 60fps preview: %s (%.2f MB, okPairs=%d, held=%d, frames=%d, %.2fs)%n",
            outPath, html.length() / (1024.0 * 1024.0), okPairs, heldPairs, totalFrames, (System.nanoTime() - tStart) / 1e9);
    }

    private static Pose sourcePose(Rig rig, DenseClip clip, int frame) {
        var model = new LinkedHashMap<String, AffineTransform>();
        var transforms = clip.models().get(frame);
        for (int i = 0; i < clip.jointOrder().size(); i++) model.put(clip.jointOrder().get(i), transforms.get(i));
        return Pose.fromModel(rig, model);
    }

    private static final String TEMPLATE = """
<!doctype html>
<html lang="ja">
<head>
<meta charset="utf-8"/>
<title>EFPI 4.0.0 — Cross-Rig Matrix 60fps Preview (EF Source / 方式B / Target Original)</title>
<style>
  body { margin:0; font-family: system-ui, sans-serif; background:#111418; color:#e6edf3; display:flex; flex-direction:column; height:100vh; overflow:hidden; }
  header { padding:7px 12px; background:#161b22; border-bottom:1px solid #30363d; display:flex; flex-wrap:wrap; gap:6px; align-items:center; font-size:12px; }
  header select, header button, header input[type=range] { background:#21262d; color:#e6edf3; border:1px solid #30363d; border-radius:4px; padding:3px 6px; font-size:12px; }
  header button:hover { background:#30363d; cursor:pointer; }
  #hud { padding:5px 12px; background:#0d1117; border-bottom:1px solid #21262d; font-family: ui-monospace, monospace; font-size:11px; color:#8b949e; display:flex; flex-wrap:wrap; gap:12px; }
  #hud b { color:#58a6ff; }
  #hud .ok { color:#3fb950; }
  #hud .hold { color:#f0883e; }
  main { flex:1; position:relative; min-height:0; }
  canvas { width:100%; height:100%; display:block; cursor:grab; }
  canvas:active { cursor:grabbing; }
  .legend { position:absolute; bottom:8px; left:12px; font-size:11px; background:rgba(13,17,23,.85); padding:5px 9px; border:1px solid #30363d; border-radius:4px; pointer-events:none; }
</style>
</head>
<body>
<header>
  <strong>EFPI 60fps</strong>
  <label>Ref: <select id="refSel"></select></label>
  <label>Target: <select id="tgtSel"></select></label>
  <select id="clipSel"></select>
  <button id="prevBtn" title="←">◀</button>
  <button id="playBtn" title="Space">Pause</button>
  <button id="nextBtn" title="→">▶</button>
  <input id="frameRange" type="range" min="0" max="1" value="0" style="width:120px"/>
  <select id="fpsSel"><option value="60" selected>60 fps</option><option value="30">30 fps</option></select>
  <select id="speedSel"><option value="0.1">0.1x</option><option value="0.25">0.25x</option><option value="0.5">0.5x</option><option value="1" selected>1x</option><option value="2">2x</option></select>
  <select id="shadeSel">
    <option value="texture" selected>Texture</option>
    <option value="solid">Solid</option>
    <option value="weight">Weights</option>
    <option value="uv">UV Checker</option>
    <option value="normal">Normal RGB</option>
  </select>
  <label><input type="checkbox" id="bindChk"/>Bind Pose</label>
  <label><input type="checkbox" id="groundChk" checked/>Ground</label>
  <label><input type="checkbox" id="zbufChk" checked/>Z-Buf</label>
  <label><input type="checkbox" id="wireChk"/>Wire</label>
  <label><input type="checkbox" id="boneChk"/>Bones</label>
  <label><input type="checkbox" id="srcChk" checked/>Src</label>
  <label><input type="checkbox" id="bChk" checked/>B</label>
  <label><input type="checkbox" id="origChk" checked/>Orig</label>
  <button id="camFront">F</button><button id="camSide">S</button><button id="camTop">T</button><button id="camReset">Reset</button>
</header>
<div id="hud"></div>
<main>
  <canvas id="cv"></canvas>
  <div class="legend">左: EF Source ／ 中: 方式B ReferenceRigFitter (保留時は理由表示) ／ 右: Target Original (静止姿勢)　|　全モデル同一地面・倍率・Space: 再生/停止・←/→: コマ送り・ドラッグ: 回転</div>
</main>
<script>
const DATA = __EFPI_DATA__;
const cv = document.getElementById('cv');
const ctx = cv.getContext('2d');
const refSel = document.getElementById('refSel');
const tgtSel = document.getElementById('tgtSel');
const clipSel = document.getElementById('clipSel');
const playBtn = document.getElementById('playBtn');
const frameRange = document.getElementById('frameRange');
const fpsSel = document.getElementById('fpsSel');
const speedSel = document.getElementById('speedSel');
const shadeSel = document.getElementById('shadeSel');
const bindChk = document.getElementById('bindChk');
const hud = document.getElementById('hud');

const texCache = new Map();
for (const [fn, uri] of Object.entries(DATA.tex)) {
  if (!uri) continue;
  const entry = { ready: false, w: 0, h: 0, data: null };
  texCache.set(fn, entry);
  const img = new Image();
  img.onload = () => {
    const oc = document.createElement('canvas'); oc.width = img.width; oc.height = img.height;
    const octx = oc.getContext('2d'); octx.imageSmoothingEnabled = false; octx.drawImage(img, 0, 0);
    entry.w = img.width; entry.h = img.height; entry.data = octx.getImageData(0, 0, img.width, img.height).data; entry.ready = true;
  };
  img.src = uri;
}

const refNames = Object.keys(DATA.refs);
const tgtNames = Object.keys(DATA.targets);
refNames.forEach(n => { const o = document.createElement('option'); o.value = n; o.textContent = n; refSel.appendChild(o); });
tgtNames.forEach(n => { const o = document.createElement('option'); o.value = n; o.textContent = n; tgtSel.appendChild(o); });

let yaw = 0.35, pitch = 0.18, zoom = 165, playing = true, clipIdx = 0, playT = 0, lastNow = performance.now();
let dragging = false, lx = 0, ly = 0, renderMs = 0;

function curStep() { return +fpsSel.value === 30 ? 2 : 1; }
function populateClips() {
  clipSel.innerHTML = '';
  const rDef = DATA.refs[refSel.value];
  rDef.clips.forEach((c, i) => {
    const o = document.createElement('option');
    o.value = i; o.textContent = `${c.name} (${c.t.length}f/${c.dur.toFixed(2)}s)`;
    clipSel.appendChild(o);
  });
  clipIdx = 0; playT = 0;
  syncSlider();
}
function syncSlider() {
  const n = DATA.refs[refSel.value].clips[clipIdx].t.length;
  frameRange.max = Math.max(0, n - 1); frameRange.step = curStep(); frameRange.value = Math.floor(playT);
}
populateClips();

cv.onmousedown = e => { dragging = true; lx = e.clientX; ly = e.clientY; };
window.onmouseup = () => dragging = false;
window.onmousemove = e => {
  if (!dragging) return;
  yaw += (e.clientX - lx) * 0.008;
  pitch = Math.max(-1.45, Math.min(1.45, pitch + (e.clientY - ly) * 0.008));
  lx = e.clientX; ly = e.clientY;
};
cv.onwheel = e => { e.preventDefault(); zoom = Math.max(50, Math.min(520, zoom * (e.deltaY > 0 ? 0.92 : 1.08))); };
function pause() { playing = false; playBtn.textContent = 'Play'; }
function stepBy(d) { pause(); const n = DATA.refs[refSel.value].clips[clipIdx].t.length; playT = (Math.floor(playT) + d * curStep() + n) % n; frameRange.value = Math.floor(playT); }
document.getElementById('prevBtn').onclick = () => stepBy(-1);
document.getElementById('nextBtn').onclick = () => stepBy(1);
document.getElementById('camFront').onclick = () => { yaw = 0; pitch = 0.08; };
document.getElementById('camSide').onclick = () => { yaw = Math.PI/2; pitch = 0.08; };
document.getElementById('camTop').onclick = () => { yaw = 0; pitch = 1.35; };
document.getElementById('camReset').onclick = () => { yaw = 0.35; pitch = 0.18; zoom = 165; };
playBtn.onclick = () => { playing = !playing; playBtn.textContent = playing ? 'Pause' : 'Play'; };
refSel.onchange = () => populateClips();
clipSel.onchange = () => { clipIdx = +clipSel.value; playT = 0; syncSlider(); };
fpsSel.onchange = () => syncSlider();
frameRange.oninput = () => { pause(); playT = +frameRange.value; };
window.addEventListener('keydown', e => {
  if (e.code === 'Space') { e.preventDefault(); playBtn.click(); }
  else if (e.code === 'ArrowLeft') { e.preventDefault(); stepBy(-1); }
  else if (e.code === 'ArrowRight') { e.preventDefault(); stepBy(1); }
});

const PALETTE = ['#4fc3f7','#81c784','#ffb74d','#e57373','#ba68c8','#4db6ac','#fff176','#90a4ae','#f06292','#aed581','#ffd54f','#7986cb','#a1887f','#ff8a65'];
function hashRgb(i) { const h = PALETTE[((i % PALETTE.length) + PALETTE.length) % PALETTE.length]; return [parseInt(h.slice(1,3),16), parseInt(h.slice(3,5),16), parseInt(h.slice(5,7),16)]; }
function sub(a,b){return [a[0]-b[0],a[1]-b[1],a[2]-b[2]];}
function cross(a,b){return [a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];}
function norm(a){const l=Math.hypot(a[0],a[1],a[2]);return l>1e-9?[a[0]/l,a[1]/l,a[2]/l]:[0,0,0];}
function dot(a,b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}

function skinModel(modelDef, mats) {
  const out = new Array(modelDef.verts.length);
  for (let i = 0; i < modelDef.verts.length; i++) {
    const infs = modelDef.verts[i];
    let x = 0, y = 0, z = 0;
    for (let k = 0; k < infs.length; k++) {
      const [ji, w, lx, ly, lz] = infs[k];
      const m = mats[ji];
      x += w * (m[0]*lx + m[1]*ly + m[2]*lz + m[3]);
      y += w * (m[4]*lx + m[5]*ly + m[6]*lz + m[7]);
      z += w * (m[8]*lx + m[9]*ly + m[10]*lz + m[11]);
    }
    out[i] = [x, y, z];
  }
  return out;
}

function project(p, ox, cyCenter, W, H, zScale) {
  const x = p[0] + ox, y = p[1] - cyCenter, z = p[2];
  const cy = Math.cos(yaw), sy = Math.sin(yaw);
  const cp = Math.cos(pitch), sp = Math.sin(pitch);
  const x1 = x * cy - z * sy, z1 = x * sy + z * cy;
  const y2 = y * cp - z1 * sp, z2 = y * sp + z1 * cp + 9.0;
  const f = zScale * (7.2 / Math.max(0.8, z2));
  return [W * 0.5 + x1 * f, H * 0.54 - y2 * f, z2];
}

function flatFaceColor(f, shade, tint, n, nl) {
  if (shade === 'weight') return hashRgb(f[1]);
  if (shade === 'normal') return [Math.round((n[0]*0.5+0.5)*255), Math.round((n[1]*0.5+0.5)*255), Math.round((n[2]*0.5+0.5)*255)];
  if (shade === 'uv') { const u0 = f[2] ? f[2][0] : null; return u0 ? [Math.round(((u0[0]%1)+1)%1*255), Math.round(((u0[1]%1)+1)%1*255), 160] : [68, 76, 86]; }
  return [Math.round(tint[0]*nl), Math.round(tint[1]*nl), Math.round(tint[2]*nl)];
}

let zBuf = new Float32Array(0), imgData = null;
function rasterTriTextured(data, W, H, p0, p1, p2, uv0, uv1, uv2, tex, nl, mode, fallbackRgb) {
  const minX = Math.max(0, Math.floor(Math.min(p0[0], p1[0], p2[0]))), maxX = Math.min(W - 1, Math.ceil(Math.max(p0[0], p1[0], p2[0])));
  const minY = Math.max(0, Math.floor(Math.min(p0[1], p1[1], p2[1]))), maxY = Math.min(H - 1, Math.ceil(Math.max(p0[1], p1[1], p2[1])));
  const area = (p1[0] - p0[0]) * (p2[1] - p0[1]) - (p2[0] - p0[0]) * (p1[1] - p0[1]);
  if (Math.abs(area) < 1e-4) return;
  const invA = 1.0 / area;
  const iz0 = 1.0 / Math.max(0.1, p0[2]), iz1 = 1.0 / Math.max(0.1, p1[2]), iz2 = 1.0 / Math.max(0.1, p2[2]);
  const useTex = (mode === 'texture' && tex && tex.ready && uv0 && uv1 && uv2);
  const useChk = (mode === 'uv' && uv0 && uv1 && uv2);
  for (let y = minY; y <= maxY; y++) {
    const py = y + 0.5, row = y * W;
    for (let x = minX; x <= maxX; x++) {
      const px = x + 0.5;
      const w0 = ((p1[0] - px) * (p2[1] - py) - (p2[0] - px) * (p1[1] - py)) * invA;
      const w1 = ((p2[0] - px) * (p0[1] - py) - (p0[0] - px) * (p2[1] - py)) * invA;
      const w2 = 1.0 - w0 - w1;
      if (w0 < -1e-4 || w1 < -1e-4 || w2 < -1e-4) continue;
      const z = w0 * p0[2] + w1 * p1[2] + w2 * p2[2];
      const idx = row + x;
      if (z >= zBuf[idx]) continue;
      let r = fallbackRgb[0], g = fallbackRgb[1], b = fallbackRgb[2], a = 255;
      if (useTex || useChk) {
        const iz = w0 * iz0 + w1 * iz1 + w2 * iz2;
        const u = (w0 * uv0[0] * iz0 + w1 * uv1[0] * iz1 + w2 * uv2[0] * iz2) / iz;
        const v = (w0 * uv0[1] * iz0 + w1 * uv1[1] * iz1 + w2 * uv2[1] * iz2) / iz;
        if (useTex) {
          const tx = Math.min(tex.w - 1, Math.floor((((u % 1) + 1) % 1) * tex.w));
          const ty = Math.min(tex.h - 1, Math.floor((((v % 1) + 1) % 1) * tex.h));
          const to = (ty * tex.w + tx) * 4;
          a = tex.data[to + 3];
          if (a < 16) continue;
          r = Math.round(tex.data[to] * nl); g = Math.round(tex.data[to + 1] * nl); b = Math.round(tex.data[to + 2] * nl);
        } else {
          const cx = Math.floor((((u % 1) + 1) % 1) * 16), cy = Math.floor((((v % 1) + 1) % 1) * 16);
          const ch = ((cx + cy) & 1) ? 1.0 : 0.55;
          r = Math.round((((u % 1) + 1) % 1) * 255 * ch); g = Math.round((((v % 1) + 1) % 1) * 255 * ch); b = Math.round(140 * ch);
        }
      }
      const o = idx * 4;
      if (a >= 250) { zBuf[idx] = z; data[o] = r; data[o+1] = g; data[o+2] = b; data[o+3] = 255; }
      else { const al = a / 255; data[o] = Math.round(r*al + data[o]*(1-al)); data[o+1] = Math.round(g*al + data[o+1]*(1-al)); data[o+2] = Math.round(b*al + data[o+2]*(1-al)); data[o+3] = 255; }
    }
  }
}

function tick(now) {
  requestAnimationFrame(tick);
  const t0 = performance.now();
  try {
    const dt = Math.max(0, Math.min(0.1, (now - lastNow) / 1000)); lastNow = now;
    const rName = refSel.value, tName = tgtSel.value;
    const rDef = DATA.refs[rName], tDef = DATA.targets[tName];
    const pair = DATA.pairs[rName + '|' + tName];
    const srcClip = rDef.clips[clipIdx];
    const nFrames = srcClip.t.length;
    if (!nFrames) return;
    const step = curStep();
    const isBind = bindChk.checked;
    if (playing && !isBind) {
      playT = ((playT + dt * (+speedSel.value) * srcClip.hz) % nFrames + nFrames) % nFrames;
      frameRange.value = Math.floor(playT / step) * step;
    }
    const fi = Math.max(0, Math.min(nFrames - 1, Math.floor(playT / step) * step));
    const sMats = isBind ? rDef.model.bind : srcClip.s[fi];
    const W = Math.max(1, Math.floor(cv.clientWidth)), H = Math.max(1, Math.floor(cv.clientHeight));
    if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H; zBuf = new Float32Array(W * H); imgData = ctx.createImageData(W, H); }
    const fitScale = Math.min(1.0, 2.25 / Math.max(1.0, DATA.span));
    const zScale = zoom * fitScale * Math.min(1.0, W / 1020);
    const cyCenter = DATA.cy * 0.90;
    const shade = shadeSel.value, showGround = document.getElementById('groundChk').checked;
    const useZBuf = document.getElementById('zbufChk').checked;
    const wire = document.getElementById('wireChk').checked, showBone = document.getElementById('boneChk').checked;
    const light = norm([0.45, 0.85, 0.65]);
    const active = [];
    if (document.getElementById('srcChk').checked) active.push({def: rDef.model, mats: sMats, ox: -tDef.ox, label: `EF Source: ${rName} (${rDef.j})`, tint: [130,180,225], tex: texCache.get(rDef.texFile)});
    if (pair && pair.ok && document.getElementById('bChk').checked) {
      const bMats = isBind ? pair.mB.bind : pair.clips[clipIdx].b[fi];
      active.push({def: pair.mB, mats: bMats, ox: 0.0, label: `方式B: ${rName}→${tName} (${pair.jB})`, tint: [145,210,160], tex: texCache.get(tDef.texFile)});
    }
    if (document.getElementById('origChk').checked) active.push({def: tDef.model, mats: tDef.model.bind, ox: tDef.ox, label: `Original: ${tName} (${tDef.j})`, tint: [220,180,130], tex: texCache.get(tDef.texFile)});

    const skinned = active.map(it => ({...it, verts: skinModel(it.def, it.mats)}));
    if (useZBuf) {
      const data = imgData.data; zBuf.fill(1e9);
      for (let i = 0; i < data.length; i += 4) { data[i] = 17; data[i+1] = 20; data[i+2] = 24; data[i+3] = 255; }
      for (const {def, verts, ox, tint, tex} of skinned) {
        for (const f of def.faces) {
          const ix = f[0], p0 = verts[ix[0]], p1 = verts[ix[1]], p2 = verts[ix[2]];
          const n = norm(cross(sub(p1, p0), sub(p2, p0)));
          const nl = Math.max(0.32, Math.min(1.0, 0.38 + 0.62 * Math.abs(dot(n, light))));
          const rgb = flatFaceColor(f, shade, tint, n, nl);
          const pts = ix.map(vi => project(verts[vi], ox, cyCenter, W, H, zScale));
          const uvs = f[2];
          for (let k = 1; k + 1 < pts.length; k++) {
            rasterTriTextured(data, W, H, pts[0], pts[k], pts[k+1], uvs ? uvs[0] : null, uvs ? uvs[k] : null, uvs ? uvs[k+1] : null, tex, nl, shade, rgb);
          }
        }
      }
      ctx.putImageData(imgData, 0, 0);
    } else {
      ctx.fillStyle = '#111418'; ctx.fillRect(0, 0, W, H);
      const drawFaces = [];
      for (const {def, verts, ox, tint} of skinned) {
        for (const f of def.faces) {
          const ix = f[0], p0 = verts[ix[0]], p1 = verts[ix[1]], p2 = verts[ix[2]];
          const n = norm(cross(sub(p1, p0), sub(p2, p0)));
          const nl = Math.max(0.32, Math.min(1.0, 0.38 + 0.62 * Math.abs(dot(n, light))));
          const pts = ix.map(vi => project(verts[vi], ox, cyCenter, W, H, zScale));
          drawFaces.push({pts, zAvg: pts.reduce((s,p)=>s+p[2],0)/pts.length, rgb: flatFaceColor(f, shade, tint, n, nl)});
        }
      }
      drawFaces.sort((a,b)=>b.zAvg-a.zAvg);
      for (const {pts, rgb} of drawFaces) {
        ctx.beginPath(); ctx.moveTo(pts[0][0], pts[0][1]); for (let i=1;i<pts.length;i++) ctx.lineTo(pts[i][0], pts[i][1]);
        ctx.closePath(); ctx.fillStyle = `rgb(${rgb[0]},${rgb[1]},${rgb[2]})`; ctx.fill();
      }
    }
    if (showGround) {
      const gxHalf = Math.ceil(tDef.ox + 2.0), gzHalf = 3;
      const gC = [project([-gxHalf,0,-gzHalf],0,cyCenter,W,H,zScale), project([gxHalf,0,-gzHalf],0,cyCenter,W,H,zScale),
                  project([gxHalf,0,gzHalf],0,cyCenter,W,H,zScale), project([-gxHalf,0,gzHalf],0,cyCenter,W,H,zScale)];
      ctx.save(); ctx.fillStyle = 'rgba(56,189,248,0.05)'; ctx.beginPath(); ctx.moveTo(gC[0][0],gC[0][1]);
      for (let i=1;i<4;i++) ctx.lineTo(gC[i][0],gC[i][1]); ctx.closePath(); ctx.fill();
      ctx.lineWidth = 1;
      for (let gx=-gxHalf; gx<=gxHalf; gx++) {
        const a=project([gx,0,-gzHalf],0,cyCenter,W,H,zScale), b=project([gx,0,gzHalf],0,cyCenter,W,H,zScale);
        ctx.strokeStyle = gx===0 ? 'rgba(88,166,255,0.34)' : 'rgba(148,163,184,0.18)';
        ctx.beginPath(); ctx.moveTo(a[0],a[1]); ctx.lineTo(b[0],b[1]); ctx.stroke();
      }
      for (let gz=-gzHalf; gz<=gzHalf; gz++) {
        const a=project([-gxHalf,0,gz],0,cyCenter,W,H,zScale), b=project([gxHalf,0,gz],0,cyCenter,W,H,zScale);
        ctx.strokeStyle = gz===0 ? 'rgba(88,166,255,0.34)' : 'rgba(148,163,184,0.18)';
        ctx.beginPath(); ctx.moveTo(a[0],a[1]); ctx.lineTo(b[0],b[1]); ctx.stroke();
      }
      ctx.strokeStyle = 'rgba(56,189,248,0.55)'; ctx.lineWidth = 1.4;
      for (const ox of [-tDef.ox, 0, tDef.ox]) {
        const ax=project([-0.45,0,0],ox,cyCenter,W,H,zScale), bx=project([0.45,0,0],ox,cyCenter,W,H,zScale);
        const az=project([0,0,-0.45],ox,cyCenter,W,H,zScale), bz=project([0,0,0.45],ox,cyCenter,W,H,zScale);
        ctx.beginPath(); ctx.moveTo(ax[0],ax[1]); ctx.lineTo(bx[0],bx[1]); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(az[0],az[1]); ctx.lineTo(bz[0],bz[1]); ctx.stroke();
      }
      ctx.restore();
    }
    for (const {def, verts, mats, ox, label} of skinned) {
      if (wire) {
        ctx.strokeStyle = 'rgba(0,0,0,0.45)'; ctx.lineWidth = 0.7;
        for (const f of def.faces) {
          const pts = f[0].map(vi => project(verts[vi], ox, cyCenter, W, H, zScale));
          ctx.beginPath(); ctx.moveTo(pts[0][0], pts[0][1]); for (let i=1;i<pts.length;i++) ctx.lineTo(pts[i][0], pts[i][1]);
          ctx.closePath(); ctx.stroke();
        }
      }
      if (showBone) {
        for (let i=0;i<def.bones.length;i++) {
          const [p,kind]=def.bones[i], m=mats[i], e=project([m[3],m[7],m[11]],ox,cyCenter,W,H,zScale);
          const col = kind===2?'#22c55e':(kind===1?'#f59e0b':'#38bdf8');
          if (p>=0) { const pm=mats[p], a=project([pm[3],pm[7],pm[11]],ox,cyCenter,W,H,zScale); ctx.beginPath(); ctx.moveTo(a[0],a[1]); ctx.lineTo(e[0],e[1]); ctx.strokeStyle=col; ctx.lineWidth=kind?2.2:1.5; ctx.stroke(); }
          ctx.beginPath(); ctx.arc(e[0],e[1],kind?3.8:2.3,0,Math.PI*2); ctx.fillStyle=col; ctx.fill();
        }
      }
      const lp = project([0,-0.35,0], ox, cyCenter, W, H, zScale);
      ctx.fillStyle = '#e6edf3'; ctx.font = 'bold 12px system-ui, sans-serif'; ctx.textAlign = 'center';
      ctx.fillText(label, lp[0], Math.min(H - 36, lp[1] + 18));
    }
    if (!pair || !pair.ok) {
      const cp = project([0, 0.9, 0], 0, cyCenter, W, H, zScale);
      ctx.save();
      ctx.fillStyle = 'rgba(240,136,62,0.14)'; ctx.strokeStyle = '#f0883e'; ctx.lineWidth = 1.5;
      ctx.beginPath(); ctx.rect(cp[0]-135, cp[1]-34, 270, 68); ctx.fill(); ctx.stroke();
      ctx.fillStyle = '#f0883e'; ctx.font = 'bold 13px system-ui, sans-serif'; ctx.textAlign = 'center';
      ctx.fillText(`保留 / 拒否: ${pair ? pair.matchState : 'MISSING'}`, cp[0], cp[1]-8);
      ctx.fillStyle = '#e6edf3'; ctx.font = '11px ui-monospace, monospace';
      ctx.fillText(`match=${pair ? pair.map : '-'}`, cp[0], cp[1]+10);
      const rTxt = pair ? pair.reason.slice(0, 40) : '';
      ctx.fillStyle = '#8b949e'; ctx.fillText(rTxt, cp[0], cp[1]+26);
      ctx.restore();
    }
    renderMs = performance.now() - t0;
    const statusHtml = pair && pair.ok
      ? `<span class="ok">FIT_OK</span><span>B: <b>${pair.jB}j</b> conn=<b class="ok">${pair.clips[clipIdx].connB}</b> uv=${pair.uvB}</span>`
      : `<span class="hold">${pair ? pair.matchState : 'MISSING'} (${pair ? pair.map : '-'})</span>`;
    hud.innerHTML = `<span><b>${rName} → ${tName}</b></span><span><b>${isBind?'BIND POSE':srcClip.name}</b></span>` +
      `<span>f: <b>${isBind?'BIND':(fi+1)+'/'+nFrames}</b> (${isBind?'rest':srcClip.t[fi].toFixed(3)+'/'+srcClip.dur.toFixed(2)+'s @'+fpsSel.value+'fps'})</span>` +
      statusHtml + `<span>mode: <b>${shade}</b></span><span>draw: <b>${renderMs.toFixed(1)}ms</b></span>`;
  } catch (err) {
    hud.innerHTML = `<span style="color:#f85149">Render error: ${err && err.message ? err.message : err}</span>`;
    console.error(err);
  }
}
requestAnimationFrame(tick);
</script>
</body>
</html>
""";
}
