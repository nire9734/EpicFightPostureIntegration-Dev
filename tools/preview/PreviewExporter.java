package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Local-only 3-way 60fps/30fps research preview exporter:
 *   Left   : EF Source (reference model + original animation)
 *   Center : Approach B (ReferenceRigFitter auto-generated model + retargeted pose)
 *   Right  : Target Original (unmodified target model in rest/bind pose)
 *
 * Uses compact rest-geometry + per-frame joint-matrix encoding with real
 * Nearest-Neighbor perspective-correct texture sampling and alpha cutout.
 * Approach A (CommonBodyRigBuilder) is excluded from default display while
 * remaining intact in core/regression tests.
 *
 * Output MUST remain under .efpi-local/ (third-party geometry/pose/texture data is local-only).
 */
public final class PreviewExporter {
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
        byte[] bytes = Files.readAllBytes(p);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes);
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
        // Faces: [indices[], dominantJointIdx, [[u0,v0],[u1,v1],...] or null]
        sb.append("],\"faces\":[");
        var fs = mesh.faces();
        for (int i = 0; i < fs.size(); i++) {
            if (i > 0) sb.append(',');
            var f = fs.get(i);
            var ix = f.indices();
            sb.append("[[").append(ix.get(0));
            for (int k = 1; k < ix.size(); k++) sb.append(',').append(ix.get(k));
            String dom = "";
            double bw = -1;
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
            } else {
                sb.append("null");
            }
            sb.append(']');
        }
        sb.append("]}");
    }

    private record DenseClip(String label, double duration, int hz, List<double[]> times, List<List<AffineTransform>> models, List<String> jointOrder) {}

    private static DenseClip readDense(Path file) throws IOException {
        try (var i = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            String magic = i.readUTF();
            if (!"EFPI-DENSE-60FPS-1".equals(magic)) throw new IOException("bad dense magic: " + magic);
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
                double t = i.readDouble();
                times.add(new double[]{t});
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

    private static String refRigRoot(Rig rig) {
        return rig.parentFirst().get(0);
    }

    public static void main(String[] args) throws Exception {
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
        var inputs = new ArrayList<LocalReplay.Input>();
        ModelSnapshot target = null, refSource = null;
        for (int i = 2; i < args.length; i++) {
            var in = LocalReplay.read(Path.of(args[i]));
            if (in.target().modelId().equals("diagnostic:basic") && !in.label().contains("spider")) {
                if (target == null) { target = in.target(); refSource = in.source(); }
                inputs.add(in);
            }
        }
        if (target == null || inputs.isEmpty()) throw new IllegalStateException("No compatible biped->diagnostic:basic fixtures");

        var mobTargets = new LinkedHashMap<String, ModelSnapshot>();
        mobTargets.put("zombie", target);
        Path mobsDir = denseDir.resolve("mobs");
        if (Files.isDirectory(mobsDir)) {
            for (var entry : List.of(
                Map.entry("skeleton", "minecraft_skeleton.efpireplay"),
                Map.entry("enderman", "minecraft_enderman.efpireplay"),
                Map.entry("iron_golem", "minecraft_iron_golem.efpireplay")
            )) {
                Path mp = mobsDir.resolve(entry.getValue());
                if (Files.isRegularFile(mp)) {
                    mobTargets.put(entry.getKey(), LocalReplay.read(mp).target());
                }
            }
        }

        var srcRig = refSource.rig();
        var srcMesh = refSource.mesh().value().orElseThrow();
        String srcTexUri = loadTexDataUri(texDir, "biped_source.png");
        System.out.printf("Loaded textures from %s (src=%s)%n", texDir, srcTexUri.isEmpty() ? "MISSING" : "OK");

        var clipDataList = new ArrayList<LocalReplay.Input>();
        for (var in : inputs) {
            if (denseByLabel.containsKey(in.label())) clipDataList.add(in);
        }

        var json = new StringBuilder(4 * 1024 * 1024);
        json.append("{\"srcTex\":\"").append(srcTexUri).append("\",");
        json.append("\"srcModel\":");
        appendCompactModel(json, srcRig, srcMesh, Set.of(), refRigRoot(srcRig));
        json.append(",\"srcClips\":[");
        int clipIdxOut = 0;
        for (var in : clipDataList) {
            var dc = denseByLabel.get(in.label());
            if (clipIdxOut++ > 0) json.append(',');
            String shortLabel = in.label().replace("9:epicfightepicfight:", "").replace("16:combat_evolutioncombat_evolution:", "");
            json.append("{\"name\":\"").append(esc(shortLabel)).append("\",")
                .append("\"dur\":").append(f4(dc.duration())).append(",")
                .append("\"hz\":").append(dc.hz()).append(",")
                .append("\"t\":[");
            for (int fi = 0; fi < dc.times().size(); fi++) {
                if (fi > 0) json.append(',');
                json.append(f4(dc.times().get(fi)[0]));
            }
            json.append("],\"s\":[");
            var sj = srcRig.joints();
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
        json.append("],\"mobs\":[");

        int totalFrames = 0, mobCount = 0;
        // Unified vertical reference span across all mobs so relative scale is preserved honestly.
        double globalMaxX = 0.55;
        double globalMinY = 0.0, globalMaxY = 2.05;
        for (var mTarget : mobTargets.values()) {
            for (var v : mTarget.mesh().value().orElseThrow().vertices()) {
                globalMinY = Math.min(globalMinY, v.position().y());
                globalMaxY = Math.max(globalMaxY, v.position().y());
                globalMaxX = Math.max(globalMaxX, Math.abs(v.position().x()));
            }
        }
        double unifiedSpan = Math.max(globalMaxY - globalMinY, globalMaxX * 2.0);
        double unifiedCy = 0.5 * (globalMinY + globalMaxY);

        for (var mobEntry : mobTargets.entrySet()) {
            String mobName = mobEntry.getKey();
            ModelSnapshot mTarget = mobEntry.getValue();
            var bm = BodyRegionMatcher.match(refSource, mTarget);
            var actions = inputs.stream().map(in -> new CommonBodyRigBuilder.ActionInput(in.label(), in.source(), in.samples())).toList();
            var artB = ReferenceRigFitter.fit(mTarget, bm, actions,
                CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET);
            if (!"REF_FIT_3ACTION_DIAGNOSTIC_PENDING".equals(artB.result().state())) {
                System.out.printf("Skipping %s: B=%s%n", mobName, artB.result().state());
                continue;
            }
            if (mobCount++ > 0) json.append(',');
            var tMesh = mTarget.mesh().value().orElseThrow();
            String mobTexUri = loadTexDataUri(texDir, mobName + ".png");

            double minX = 1e9, maxX = -1e9;
            for (var v : tMesh.vertices()) {
                minX = Math.min(minX, v.position().x());
                maxX = Math.max(maxX, v.position().x());
            }
            double spacing = Math.max(2.35, (maxX - minX) * 1.45 + 0.90);

            json.append("{\"name\":\"").append(esc(mobName)).append("\",")
                .append("\"cy\":").append(f4(unifiedCy)).append(",")
                .append("\"span\":").append(f4(unifiedSpan)).append(",")
                .append("\"ox\":").append(f4(spacing)).append(",")
                .append("\"tex\":\"").append(mobTexUri).append("\",")
                .append("\"meta\":{")
                .append("\"jB\":").append(artB.result().fittedJoints()).append(",")
                .append("\"jOrig\":").append(mTarget.rig().joints().size()).append(",")
                .append("\"uvB\":\"").append(artB.result().facesWithUv()).append("/").append(artB.result().totalFaces()).append("\",")
                .append("\"buildBms\":").append(String.format(Locale.ROOT, "%.2f", artB.result().buildNanos() / 1e6))
                .append("},\"mB\":");
            appendCompactModel(json, artB.fittedRig(), artB.fittedMesh(), Set.of(), artB.sourceMotionRoot());
            json.append(",\"mOrig\":");
            appendCompactModel(json, mTarget.rig(), tMesh, Set.of(), refRigRoot(mTarget.rig()));
            json.append(",\"clips\":[");

            System.out.printf("=== Mob: %s (tex=%s, spacing=%.2f, buildB=%.2fms) ===%n",
                mobName, mobTexUri.isEmpty() ? "MISSING" : "OK", spacing, artB.result().buildNanos() / 1e6);
            int cIdx = 0;
            for (var in : clipDataList) {
                var dc = denseByLabel.get(in.label());
                if (cIdx++ > 0) json.append(',');
                String shortLabel = in.label().replace("9:epicfightepicfight:", "").replace("16:combat_evolutioncombat_evolution:", "");
                double maxConnB = 0;
                var framesJson = new StringBuilder(dc.times().size() * 520);
                for (int fi = 0; fi < dc.times().size(); fi++) {
                    totalFrames++;
                    if (fi > 0) framesJson.append(',');
                    var sModel = new LinkedHashMap<String, AffineTransform>();
                    var rawList = dc.models().get(fi);
                    for (int j = 0; j < dc.jointOrder().size(); j++) sModel.put(dc.jointOrder().get(j), rawList.get(j));
                    var sp = Pose.fromModel(srcRig, sModel);
                    var pB = ReferenceRigFitter.applySourcePose(artB.fittedRig(), srcRig, sp,
                        artB.sourceMotionRoot(), CommonBodyRigBuilder.RootTransferMode.ROTATION_AND_VISUAL_OFFSET,
                        artB.localTransScale());
                    for (var j : artB.fittedRig().joints()) {
                        if (j.parentId().isEmpty()) continue;
                        String par = j.parentId().get();
                        Vec3 sLocalCur = sp.model().get(par).inverse().multiply(sp.model().get(j.id())).translation();
                        Vec3 sLocalDelta = sLocalCur.subtract(srcRig.byId().get(j.id()).localBind().translation());
                        Vec3 sc = artB.localTransScale();
                        Vec3 scaledDelta = new Vec3(sLocalDelta.x() * sc.x(), sLocalDelta.y() * sc.y(), sLocalDelta.z() * sc.z());
                        double expLen = artB.fittedRig().byId().get(j.id()).localBind().translation().add(scaledDelta).length();
                        double cur = pB.model().get(j.id()).translation().subtract(pB.model().get(par).translation()).length();
                        maxConnB = Math.max(maxConnB, Math.abs(cur - expLen));
                    }
                    framesJson.append('[');
                    var bj = artB.fittedRig().joints();
                    for (int j = 0; j < bj.size(); j++) { if (j > 0) framesJson.append(','); appendMat12(framesJson, pB.model().get(bj.get(j).id())); }
                    framesJson.append(']');
                }
                System.out.printf("  %-44s frames=%3d | B conn=%.1e%n", shortLabel, dc.times().size(), maxConnB);
                json.append("{\"connB\":\"").append(String.format(Locale.ROOT, "%.1e", maxConnB)).append("\",")
                    .append("\"b\":[").append(framesJson).append("]}");
            }
            json.append("]}");
        }
        json.append("]}");

        String html = TEMPLATE.replace("__EFPI_DATA__", json.toString());
        Files.createDirectories(outPath.getParent());
        Files.writeString(outPath, html, StandardCharsets.UTF_8);
        System.out.printf("Wrote textured 60fps preview (EF Source / B / Target Original): %s (%.2f MB, %d mobs, %d clips, %d mob-frames, %.2fs)%n",
            outPath, html.length() / (1024.0 * 1024.0), mobCount, clipDataList.size(), totalFrames, (System.nanoTime() - tStart) / 1e9);
    }

    private static final String TEMPLATE = """
<!doctype html>
<html lang="ja">
<head>
<meta charset="utf-8"/>
<title>EFPI 4.0.0 — EF Source / 方式B / Target Original (60fps Textured)</title>
<style>
  body { margin:0; font-family: system-ui, sans-serif; background:#111418; color:#e6edf3; display:flex; flex-direction:column; height:100vh; overflow:hidden; }
  header { padding:7px 12px; background:#161b22; border-bottom:1px solid #30363d; display:flex; flex-wrap:wrap; gap:7px; align-items:center; font-size:12px; }
  header select, header button, header input[type=range] { background:#21262d; color:#e6edf3; border:1px solid #30363d; border-radius:4px; padding:3px 7px; font-size:12px; }
  header button:hover { background:#30363d; cursor:pointer; }
  #hud { padding:5px 12px; background:#0d1117; border-bottom:1px solid #21262d; font-family: ui-monospace, monospace; font-size:11px; color:#8b949e; display:flex; flex-wrap:wrap; gap:12px; }
  #hud b { color:#58a6ff; }
  #hud .ok { color:#3fb950; }
  main { flex:1; position:relative; min-height:0; }
  canvas { width:100%; height:100%; display:block; cursor:grab; }
  canvas:active { cursor:grabbing; }
  .legend { position:absolute; bottom:8px; left:12px; font-size:11px; background:rgba(13,17,23,.85); padding:5px 9px; border:1px solid #30363d; border-radius:4px; pointer-events:none; }
</style>
</head>
<body>
<header>
  <strong>EFPI 60fps</strong>
  <select id="mobSel"></select>
  <select id="clipSel"></select>
  <button id="prevBtn" title="←">◀</button>
  <button id="playBtn" title="Space">Pause</button>
  <button id="nextBtn" title="→">▶</button>
  <input id="frameRange" type="range" min="0" max="1" value="0" style="width:140px"/>
  <select id="fpsSel">
    <option value="60" selected>60 fps</option>
    <option value="30">30 fps</option>
  </select>
  <select id="speedSel">
    <option value="0.1">0.1x</option>
    <option value="0.25">0.25x</option>
    <option value="0.5">0.5x</option>
    <option value="1" selected>1x</option>
    <option value="2">2x</option>
  </select>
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
  <button id="camFront">F</button>
  <button id="camSide">S</button>
  <button id="camTop">T</button>
  <button id="camReset">Reset</button>
</header>
<div id="hud"></div>
<main>
  <canvas id="cv"></canvas>
  <div class="legend">左: EF Source (20) ／ 中: 方式B ReferenceRigFitter (20) ／ 右: Target Original (静止姿勢)　|　全モデル同一倍率・同一座標基準・Space: 再生/停止・←/→: コマ送り・ドラッグ: 回転</div>
</main>
<script>
const DATA = __EFPI_DATA__;
const cv = document.getElementById('cv');
const ctx = cv.getContext('2d');
const mobSel = document.getElementById('mobSel');
const clipSel = document.getElementById('clipSel');
const playBtn = document.getElementById('playBtn');
const frameRange = document.getElementById('frameRange');
const fpsSel = document.getElementById('fpsSel');
const speedSel = document.getElementById('speedSel');
const shadeSel = document.getElementById('shadeSel');
const bindChk = document.getElementById('bindChk');
const hud = document.getElementById('hud');

const texCache = new Map();
function loadTexture(key, dataUri) {
  if (!dataUri) return null;
  const entry = { ready: false, w: 0, h: 0, data: null };
  texCache.set(key, entry);
  const img = new Image();
  img.onload = () => {
    const oc = document.createElement('canvas');
    oc.width = img.width; oc.height = img.height;
    const octx = oc.getContext('2d');
    octx.imageSmoothingEnabled = false;
    octx.drawImage(img, 0, 0);
    entry.w = img.width; entry.h = img.height;
    entry.data = octx.getImageData(0, 0, img.width, img.height).data;
    entry.ready = true;
  };
  img.src = dataUri;
  return entry;
}
loadTexture('src', DATA.srcTex);
DATA.mobs.forEach((m, i) => {
  loadTexture('mob:' + m.name, m.tex);
  const o = document.createElement('option');
  o.value = i; o.textContent = m.name;
  mobSel.appendChild(o);
});
DATA.srcClips.forEach((c, i) => {
  const o = document.createElement('option');
  o.value = i; o.textContent = `${c.name} (${c.t.length}f/${c.dur.toFixed(2)}s)`;
  clipSel.appendChild(o);
});

let yaw = 0.35, pitch = 0.18, zoom = 165, playing = true, mobIdx = 0, clipIdx = 0, playT = 0, lastNow = performance.now();
let dragging = false, lx = 0, ly = 0, renderMs = 0;

function curStep() { return +fpsSel.value === 30 ? 2 : 1; }
function syncSlider() {
  const n = DATA.srcClips[clipIdx].t.length;
  frameRange.max = Math.max(0, n - 1);
  frameRange.step = curStep();
}
syncSlider();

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
function stepBy(d) {
  pause();
  const n = DATA.srcClips[clipIdx].t.length;
  playT = (Math.floor(playT) + d * curStep() + n) % n;
  frameRange.value = Math.floor(playT);
}
document.getElementById('prevBtn').onclick = () => stepBy(-1);
document.getElementById('nextBtn').onclick = () => stepBy(1);
document.getElementById('camFront').onclick = () => { yaw = 0; pitch = 0.08; };
document.getElementById('camSide').onclick = () => { yaw = Math.PI/2; pitch = 0.08; };
document.getElementById('camTop').onclick = () => { yaw = 0; pitch = 1.35; };
document.getElementById('camReset').onclick = () => { yaw = 0.35; pitch = 0.18; zoom = 165; };
playBtn.onclick = () => { playing = !playing; playBtn.textContent = playing ? 'Pause' : 'Play'; };
mobSel.onchange = () => { mobIdx = +mobSel.value; };
clipSel.onchange = () => { clipIdx = +clipSel.value; playT = 0; syncSlider(); frameRange.value = 0; };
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
  if (shade === 'uv') {
    const u0 = f[2] ? f[2][0] : null;
    return u0 ? [Math.round(((u0[0]%1)+1)%1*255), Math.round(((u0[1]%1)+1)%1*255), 160] : [68, 76, 86];
  }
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
          const wu = ((u % 1) + 1) % 1;
          const wv = ((v % 1) + 1) % 1;
          const tx = Math.min(tex.w - 1, Math.floor(wu * tex.w));
          const ty = Math.min(tex.h - 1, Math.floor(wv * tex.h));
          const to = (ty * tex.w + tx) * 4;
          a = tex.data[to + 3];
          if (a < 16) continue;
          r = Math.round(tex.data[to] * nl);
          g = Math.round(tex.data[to + 1] * nl);
          b = Math.round(tex.data[to + 2] * nl);
        } else {
          const cx = Math.floor((((u % 1) + 1) % 1) * 16);
          const cy = Math.floor((((v % 1) + 1) % 1) * 16);
          const checker = ((cx + cy) & 1) ? 1.0 : 0.55;
          r = Math.round((((u % 1) + 1) % 1) * 255 * checker);
          g = Math.round((((v % 1) + 1) % 1) * 255 * checker);
          b = Math.round(140 * checker);
        }
      }
      const o = idx * 4;
      if (a >= 250) {
        zBuf[idx] = z;
        data[o] = r; data[o+1] = g; data[o+2] = b; data[o+3] = 255;
      } else {
        const al = a / 255;
        data[o] = Math.round(r * al + data[o] * (1 - al));
        data[o+1] = Math.round(g * al + data[o+1] * (1 - al));
        data[o+2] = Math.round(b * al + data[o+2] * (1 - al));
        data[o+3] = 255;
      }
    }
  }
}

function tick(now) {
  requestAnimationFrame(tick);
  const t0 = performance.now();
  try {
    const dt = Math.max(0, Math.min(0.1, (now - lastNow) / 1000)); lastNow = now;
    const mob = DATA.mobs[mobIdx];
    const srcClip = DATA.srcClips[clipIdx];
    const clip = mob.clips[clipIdx];
    const nFrames = srcClip.t.length;
    if (!nFrames) return;
    const step = curStep();
    const isBind = bindChk.checked;
    if (playing && !isBind) {
      playT = ((playT + dt * (+speedSel.value) * srcClip.hz) % nFrames + nFrames) % nFrames;
      frameRange.value = Math.floor(playT / step) * step;
    }
    const fi = Math.max(0, Math.min(nFrames - 1, Math.floor(playT / step) * step));
    const sMats = isBind ? DATA.srcModel.bind : srcClip.s[fi];
    const bMats = isBind ? mob.mB.bind : clip.b[fi];
    if (!sMats || !bMats) return;

    const W = Math.max(1, Math.floor(cv.clientWidth)), H = Math.max(1, Math.floor(cv.clientHeight));
    if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H; zBuf = new Float32Array(W * H); imgData = ctx.createImageData(W, H); }
    // Unified scale & coordinate origin across ALL 3 models (no per-model scaling).
    const fitScale = Math.min(1.0, 2.25 / Math.max(1.0, mob.span));
    const zScale = zoom * fitScale * Math.min(1.0, W / 1020);
    const cyCenter = mob.cy * 0.90;
    const shade = shadeSel.value, useZBuf = document.getElementById('zbufChk').checked;
    const showGround = document.getElementById('groundChk').checked;
    const wire = document.getElementById('wireChk').checked, showBone = document.getElementById('boneChk').checked;
    const light = norm([0.45, 0.85, 0.65]);
    const srcTex = texCache.get('src');
    const mobTex = texCache.get('mob:' + mob.name);

    const active = [];
    if (document.getElementById('srcChk').checked) active.push({def: DATA.srcModel, mats: sMats, ox: -mob.ox, label: 'EF Source (20)', tint: [130, 180, 225], tex: srcTex});
    if (document.getElementById('bChk').checked) active.push({def: mob.mB, mats: bMats, ox: 0.0, label: `方式B: ${mob.name} (${mob.meta.jB})`, tint: [145, 210, 160], tex: mobTex});
    if (document.getElementById('origChk').checked) active.push({def: mob.mOrig, mats: mob.mOrig.bind, ox: mob.ox, label: `Original: ${mob.name} (${mob.meta.jOrig})`, tint: [220, 180, 130], tex: mobTex});

    const skinned = active.map(it => ({...it, verts: skinModel(it.def, it.mats)}));
    if (useZBuf) {
      const data = imgData.data; zBuf.fill(1e9);
      for (let i = 0; i < data.length; i += 4) { data[i] = 17; data[i+1] = 20; data[i+2] = 24; data[i+3] = 255; }
      for (const {def, verts, ox, tint, tex} of skinned) {
        for (const f of def.faces) {
          const ix = f[0];
          const p0 = verts[ix[0]], p1 = verts[ix[1]], p2 = verts[ix[2]];
          const n = norm(cross(sub(p1, p0), sub(p2, p0)));
          const nl = Math.max(0.32, Math.min(1.0, 0.38 + 0.62 * Math.abs(dot(n, light))));
          const rgb = flatFaceColor(f, shade, tint, n, nl);
          const pts = ix.map(vi => project(verts[vi], ox, cyCenter, W, H, zScale));
          const uvs = f[2];
          for (let k = 1; k + 1 < pts.length; k++) {
            rasterTriTextured(data, W, H, pts[0], pts[k], pts[k+1],
              uvs ? uvs[0] : null, uvs ? uvs[k] : null, uvs ? uvs[k+1] : null,
              tex, nl, shade, rgb);
          }
        }
      }
      ctx.putImageData(imgData, 0, 0);
    } else {
      ctx.fillStyle = '#111418'; ctx.fillRect(0, 0, W, H);
      const drawFaces = [];
      for (const {def, verts, ox, tint} of skinned) {
        for (const f of def.faces) {
          const ix = f[0];
          const p0 = verts[ix[0]], p1 = verts[ix[1]], p2 = verts[ix[2]];
          const n = norm(cross(sub(p1, p0), sub(p2, p0)));
          const nl = Math.max(0.32, Math.min(1.0, 0.38 + 0.62 * Math.abs(dot(n, light))));
          const pts = ix.map(vi => project(verts[vi], ox, cyCenter, W, H, zScale));
          const zAvg = pts.reduce((s, p) => s + p[2], 0) / pts.length;
          drawFaces.push({pts, zAvg, rgb: flatFaceColor(f, shade, tint, n, nl)});
        }
      }
      drawFaces.sort((a, b) => b.zAvg - a.zAvg);
      for (const {pts, rgb} of drawFaces) {
        ctx.beginPath(); ctx.moveTo(pts[0][0], pts[0][1]);
        for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
        ctx.closePath(); ctx.fillStyle = `rgb(${rgb[0]},${rgb[1]},${rgb[2]})`; ctx.fill();
      }
    }
    // Draw subtle translucent Y=0 ground plane with 1-block grid (same plane & scale for all 3 models).
    // Drawn with low alpha so parts sinking below Y=0 remain clearly visible.
    if (showGround) {
      const gxHalf = Math.ceil(mob.ox + 2.0);
      const gzHalf = 3;
      const gCorners = [
        project([-gxHalf, 0, -gzHalf], 0, cyCenter, W, H, zScale),
        project([ gxHalf, 0, -gzHalf], 0, cyCenter, W, H, zScale),
        project([ gxHalf, 0,  gzHalf], 0, cyCenter, W, H, zScale),
        project([-gxHalf, 0,  gzHalf], 0, cyCenter, W, H, zScale)
      ];
      ctx.save();
      ctx.fillStyle = 'rgba(56, 189, 248, 0.05)';
      ctx.beginPath();
      ctx.moveTo(gCorners[0][0], gCorners[0][1]);
      for (let i = 1; i < 4; i++) ctx.lineTo(gCorners[i][0], gCorners[i][1]);
      ctx.closePath();
      ctx.fill();
      ctx.lineWidth = 1;
      for (let gx = -gxHalf; gx <= gxHalf; gx++) {
        const a = project([gx, 0, -gzHalf], 0, cyCenter, W, H, zScale);
        const b = project([gx, 0,  gzHalf], 0, cyCenter, W, H, zScale);
        ctx.strokeStyle = gx === 0 ? 'rgba(88,166,255,0.34)' : 'rgba(148,163,184,0.18)';
        ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke();
      }
      for (let gz = -gzHalf; gz <= gzHalf; gz++) {
        const a = project([-gxHalf, 0, gz], 0, cyCenter, W, H, zScale);
        const b = project([ gxHalf, 0, gz], 0, cyCenter, W, H, zScale);
        ctx.strokeStyle = gz === 0 ? 'rgba(88,166,255,0.34)' : 'rgba(148,163,184,0.18)';
        ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(b[0], b[1]); ctx.stroke();
      }
      // Per-model Y=0 center crosshair at (ox, 0, 0).
      ctx.strokeStyle = 'rgba(56, 189, 248, 0.55)'; ctx.lineWidth = 1.4;
      for (const {ox} of skinned) {
        const ax = project([-0.45, 0, 0], ox, cyCenter, W, H, zScale);
        const bx = project([ 0.45, 0, 0], ox, cyCenter, W, H, zScale);
        const az = project([0, 0, -0.45], ox, cyCenter, W, H, zScale);
        const bz = project([0, 0,  0.45], ox, cyCenter, W, H, zScale);
        ctx.beginPath(); ctx.moveTo(ax[0], ax[1]); ctx.lineTo(bx[0], bx[1]); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(az[0], az[1]); ctx.lineTo(bz[0], bz[1]); ctx.stroke();
      }
      ctx.restore();
    }
    for (const {def, verts, mats, ox, label} of skinned) {
      if (wire) {
        ctx.strokeStyle = 'rgba(0,0,0,0.45)'; ctx.lineWidth = 0.7;
        for (const f of def.faces) {
          const pts = f[0].map(vi => project(verts[vi], ox, cyCenter, W, H, zScale));
          ctx.beginPath(); ctx.moveTo(pts[0][0], pts[0][1]);
          for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
          ctx.closePath(); ctx.stroke();
        }
      }
      if (showBone) {
        for (let i = 0; i < def.bones.length; i++) {
          const [p, kind] = def.bones[i];
          const m = mats[i];
          const e = project([m[3], m[7], m[11]], ox, cyCenter, W, H, zScale);
          const col = kind === 2 ? '#22c55e' : (kind === 1 ? '#f59e0b' : '#38bdf8');
          if (p >= 0) {
            const pm = mats[p];
            const a = project([pm[3], pm[7], pm[11]], ox, cyCenter, W, H, zScale);
            ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(e[0], e[1]);
            ctx.strokeStyle = col; ctx.lineWidth = kind ? 2.2 : 1.5; ctx.stroke();
          }
          ctx.beginPath(); ctx.arc(e[0], e[1], kind ? 3.8 : 2.3, 0, Math.PI*2);
          ctx.fillStyle = col; ctx.fill();
        }
      }
      const lp = project([0, -0.35, 0], ox, cyCenter, W, H, zScale);
      ctx.fillStyle = '#e6edf3'; ctx.font = 'bold 12px system-ui, sans-serif'; ctx.textAlign = 'center';
      ctx.fillText(label, lp[0], Math.min(H - 36, lp[1] + 18));
    }
    renderMs = performance.now() - t0;
    const m = mob.meta;
    hud.innerHTML =
      `<span><b>${mob.name}</b></span>` +
      `<span><b>${isBind ? 'BIND POSE' : srcClip.name}</b></span>` +
      `<span>f: <b>${isBind ? 'BIND' : (fi+1)+'/'+nFrames}</b> (${isBind ? 'rest' : srcClip.t[fi].toFixed(3)+'/'+srcClip.dur.toFixed(2)+'s @'+fpsSel.value+'fps'})</span>` +
      `<span>B: <b>${m.jB}j</b> conn=<b class="ok">${clip.connB}</b> uv=${m.uvB}</span>` +
      `<span>Orig: <b>${m.jOrig}j</b></span>` +
      `<span>mode: <b>${shade}</b></span>` +
      `<span>draw: <b>${renderMs.toFixed(1)}ms</b></span>`;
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
