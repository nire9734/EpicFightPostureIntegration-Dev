package dev.nire9734.epicfightposture.integration;

import dev.nire9734.epicfightposture.animation.core.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Local-only research preview exporter. Reads captured .efpireplay fixtures
 * and writes a self-contained, offline HTML5 Canvas 3D viewer comparing:
 *   1. Source EF reference mesh + armature
 *   2. Original target mesh + armature (bind reference)
 *   3. Reconstructed CommonBodyRigBuilder mesh + armature (with UV/normal/weight overlays)
 *
 * Output MUST remain under .efpi-local/ (third-party geometry/pose data is local-only).
 */
public final class PreviewExporter {
    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.5f", v);
    }

    private static void appendVec(StringBuilder sb, Vec3 v) {
        sb.append('[').append(fmt(v.x())).append(',').append(fmt(v.y())).append(',').append(fmt(v.z())).append(']');
    }

    private static void appendRigBones(StringBuilder sb, Rig rig, Map<String, AffineTransform> model, Set<String> virtualIds) {
        sb.append('[');
        boolean first = true;
        for (var j : rig.joints()) {
            if (!first) sb.append(',');
            first = false;
            Vec3 p = model.get(j.id()).translation();
            Vec3 pp = j.parentId().map(pid -> model.get(pid).translation()).orElse(p);
            sb.append("{\"id\":\"").append(esc(j.id())).append("\",\"v\":").append(virtualIds.contains(j.id()) ? 1 : 0).append(",\"a\":");
            appendVec(sb, pp);
            sb.append(",\"b\":");
            appendVec(sb, p);
            sb.append('}');
        }
        sb.append(']');
    }

    private static void appendMeshFaces(StringBuilder sb, Mesh mesh, List<CpuSkinner.Vertex> verts, Map<String, Integer> jointIndex) {
        sb.append('[');
        boolean first = true;
        for (var f : mesh.faces()) {
            var ix = f.indices();
            if (ix.size() < 3) continue;
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"p\":[");
            for (int k = 0; k < ix.size(); k++) {
                if (k > 0) sb.append(',');
                appendVec(sb, verts.get(ix.get(k)).position());
            }
            sb.append("],\"uv\":[");
            for (int k = 0; k < ix.size(); k++) {
                if (k > 0) sb.append(',');
                var uvs = mesh.vertices().get(ix.get(k)).uvSets().value();
                if (uvs.isPresent() && !uvs.get().isEmpty()) {
                    sb.append('[').append(fmt(uvs.get().get(0).u())).append(',').append(fmt(uvs.get().get(0).v())).append(']');
                } else {
                    sb.append("null");
                }
            }
            String dom = "";
            double bw = -1;
            for (var inf : mesh.vertices().get(ix.get(0)).skin().influences()) {
                if (inf.weight() > bw) { bw = inf.weight(); dom = inf.jointId(); }
            }
            int ji = jointIndex.getOrDefault(dom, 0);
            String owner = f.ownerJoint().value().orElse("");
            sb.append("],\"j\":").append(ji)
              .append(",\"jn\":\"").append(esc(dom))
              .append("\",\"o\":\"").append(esc(owner)).append("\"}");
        }
        sb.append(']');
    }

    private static Map<String, Integer> indexJoints(Rig rig) {
        var map = new LinkedHashMap<String, Integer>();
        int i = 0;
        for (var j : rig.joints()) map.put(j.id(), i++);
        return map;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: PreviewExporter <output.html> <fixture1.efpireplay> [fixture2...]");
            System.exit(1);
        }
        Path outPath = Path.of(args[0]);
        var inputs = new ArrayList<LocalReplay.Input>();
        ModelSnapshot target = null;
        ModelSnapshot refSource = null;
        for (int i = 1; i < args.length; i++) {
            var in = LocalReplay.read(Path.of(args[i]));
            if (in.target().modelId().equals("diagnostic:basic") && !in.label().contains("spider")) {
                if (target == null) { target = in.target(); refSource = in.source(); }
                inputs.add(in);
            }
        }
        if (target == null || inputs.isEmpty()) {
            throw new IllegalStateException("No compatible biped->diagnostic:basic fixtures supplied");
        }

        var bm = BodyRegionMatcher.match(refSource, target);
        var actions = inputs.stream()
            .map(in -> new CommonBodyRigBuilder.ActionInput(in.label(), in.source(), in.samples()))
            .toList();
        var art = CommonBodyRigBuilder.buildArtifact(target, bm, actions, CommonBodyRigBuilder.MeshRebuildStrategy.SOCKETED_RIGID_HINGE);
        if (!"COMMON_3ACTION_BODY_DIAGNOSTIC_PENDING".equals(art.result().state())) {
            throw new IllegalStateException("Build failed: " + art.result().state() + " / " + art.result().reason());
        }

        var srcRig = refSource.rig();
        var srcMesh = refSource.mesh().value().orElseThrow();
        var tgtMesh = target.mesh().value().orElseThrow();
        var tgtRig = target.rig();
        var rebRig = art.commonRig();
        var rebMesh = art.commonMesh();
        var srcIdx = indexJoints(srcRig);
        var tgtIdx = indexJoints(tgtRig);
        var rebIdx = indexJoints(rebRig);
        var virtualIds = new HashSet<>(art.virtualDistId().values());

        var json = new StringBuilder(512 * 1024);
        json.append("{\"meta\":{")
            .append("\"state\":\"").append(esc(art.result().state())).append("\",")
            .append("\"strategy\":\"").append(esc(art.result().strategy().name())).append("\",")
            .append("\"rigFp\":\"").append(esc(art.result().commonRigFingerprint())).append("\",")
            .append("\"meshFp\":\"").append(esc(art.result().commonMeshFingerprint())).append("\",")
            .append("\"origJoints\":").append(art.result().originalJoints()).append(",")
            .append("\"virtJoints\":").append(art.result().virtualJoints()).append(",")
            .append("\"faces\":").append(art.result().totalFaces()).append(",")
            .append("\"facesUv\":").append(art.result().facesWithUv()).append(",")
            .append("\"facesColor\":").append(art.result().facesWithColor()).append(",")
            .append("\"facesMat\":").append(art.result().facesWithMaterial()).append(",")
            .append("\"socketed\":").append(art.result().socketedLimbs()).append(",")
            .append("\"nested\":").append(art.result().nestedAttached())
            .append("},\"targetBind\":{\"faces\":");
        appendMeshFaces(json, tgtMesh, CpuSkinner.deform(tgtMesh, Pose.bind(tgtRig)).vertices(), tgtIdx);
        json.append(",\"bones\":");
        appendRigBones(json, tgtRig, tgtRig.modelBind(), Set.of());
        json.append("},\"clips\":[");

        for (int ci = 0; ci < inputs.size(); ci++) {
            var in = inputs.get(ci);
            var rep = art.result().actionReports().get(ci);
            if (ci > 0) json.append(',');
            String shortLabel = in.label()
                .replace("9:epicfightepicfight:", "")
                .replace("16:combat_evolutioncombat_evolution:", "");
            json.append("{\"name\":\"").append(esc(shortLabel)).append("\",")
                .append("\"maxDisp\":").append(fmt(rep.maxVertexDisplacement())).append(",")
                .append("\"lenDrift\":\"").append(String.format(Locale.ROOT, "%.1e", rep.maxJointLengthDrift())).append("\",")
                .append("\"socketGap\":").append(fmt(rep.maxSocketGap())).append(",")
                .append("\"inv\":").append(rep.invertedNormals()).append(",\"frames\":[");
            for (int fi = 0; fi < in.samples().size(); fi++) {
                var s = in.samples().get(fi);
                if (fi > 0) json.append(',');
                var sp = s.pose();
                var clipSrcMesh = in.source().mesh().value().orElseThrow();
                var srcDeform = CpuSkinner.deform(clipSrcMesh, sp);
                var rp = CommonBodyRigBuilder.retargetPose(rebRig, srcRig, sp, art.targetToProx(), art.targetToDist(), art.virtualDistId());
                var rebDeform = CpuSkinner.deform(rebMesh, rp);
                json.append("{\"t\":").append(fmt(s.time())).append(",\"src\":{\"faces\":");
                appendMeshFaces(json, clipSrcMesh, srcDeform.vertices(), srcIdx);
                json.append(",\"bones\":");
                appendRigBones(json, clipSrcMesh.rig(), sp.model(), Set.of());
                json.append("},\"reb\":{\"faces\":");
                appendMeshFaces(json, rebMesh, rebDeform.vertices(), rebIdx);
                json.append(",\"bones\":");
                appendRigBones(json, rebRig, rp.model(), virtualIds);
                json.append("}}");
            }
            json.append("]}");
        }
        json.append("]}");

        String html = TEMPLATE.replace("__EFPI_DATA__", json.toString());
        Files.createDirectories(outPath.getParent());
        Files.writeString(outPath, html, StandardCharsets.UTF_8);
        System.out.printf("Wrote local preview: %s (%d bytes, %d clips, facesUv=%d/%d)%n",
            outPath, html.length(), inputs.size(), art.result().facesWithUv(), art.result().totalFaces());
    }

    private static final String TEMPLATE = """
<!doctype html>
<html lang="ja">
<head>
<meta charset="utf-8"/>
<title>EFPI 4.0.0 — Local 3-Action Research Preview</title>
<style>
  body { margin:0; font-family: system-ui, sans-serif; background:#111418; color:#e6edf3; display:flex; flex-direction:column; height:100vh; overflow:hidden; }
  header { padding:8px 14px; background:#161b22; border-bottom:1px solid #30363d; display:flex; flex-wrap:wrap; gap:10px; align-items:center; font-size:13px; }
  header select, header button, header input[type=range] { background:#21262d; color:#e6edf3; border:1px solid #30363d; border-radius:4px; padding:4px 8px; }
  header button:hover { background:#30363d; cursor:pointer; }
  #hud { padding:6px 14px; background:#0d1117; border-bottom:1px solid #21262d; font-family: ui-monospace, monospace; font-size:12px; color:#8b949e; display:flex; flex-wrap:wrap; gap:16px; }
  #hud b { color:#58a6ff; }
  #hud .warn { color:#f85149; }
  #hud .ok { color:#3fb950; }
  main { flex:1; position:relative; }
  canvas { width:100%; height:100%; display:block; cursor:grab; }
  canvas:active { cursor:grabbing; }
  .legend { position:absolute; bottom:10px; left:14px; font-size:12px; background:rgba(13,17,23,.82); padding:6px 10px; border:1px solid #30363d; border-radius:4px; pointer-events:none; }
</style>
</head>
<body>
<header>
  <strong>EFPI I1 Research Preview</strong>
  <select id="clipSel"></select>
  <button id="playBtn">Pause</button>
  <input id="frameRange" type="range" min="0" max="8" value="0" style="width:140px"/>
  <select id="speedSel">
    <option value="0.25">0.25x</option>
    <option value="0.5">0.5x</option>
    <option value="1" selected>1x</option>
    <option value="2">2x</option>
  </select>
  <select id="shadeSel">
    <option value="solid">Solid (Shaded)</option>
    <option value="weight">Skin Weights</option>
    <option value="uv">UV Checker</option>
    <option value="normal">Normal RGB</option>
  </select>
  <label><input type="checkbox" id="wireChk" checked/>Wire</label>
  <label><input type="checkbox" id="boneChk" checked/>Armature</label>
  <label><input type="checkbox" id="srcChk" checked/>EF Source</label>
  <label><input type="checkbox" id="tgtChk" checked/>Target Orig</label>
  <label><input type="checkbox" id="rebChk" checked/>Rebuilt Socket</label>
  <button id="camFront">Front</button>
  <button id="camSide">Side</button>
  <button id="camTop">Top</button>
  <button id="camReset">Reset</button>
</header>
<div id="hud"></div>
<main>
  <canvas id="cv"></canvas>
  <div class="legend">左: EF Source ／ 中: Target Original (Bind) ／ 右: Rebuilt Common Rig (Socket)　|　ドラッグ: 回転・ホイール: 拡大　|　<span style="color:#38bdf8">■</span>元関節 <span style="color:#f59e0b">■</span>仮想ヒンジ関節</div>
</main>
<script>
const DATA = __EFPI_DATA__;
const cv = document.getElementById('cv');
const ctx = cv.getContext('2d');
const clipSel = document.getElementById('clipSel');
const playBtn = document.getElementById('playBtn');
const frameRange = document.getElementById('frameRange');
const speedSel = document.getElementById('speedSel');
const shadeSel = document.getElementById('shadeSel');
const hud = document.getElementById('hud');

DATA.clips.forEach((c, i) => {
  const o = document.createElement('option');
  o.value = i; o.textContent = c.name;
  clipSel.appendChild(o);
});

let yaw = 0.55, pitch = 0.25, zoom = 190, playing = true, clipIdx = 0, playT = 0, lastNow = performance.now();
let dragging = false, lx = 0, ly = 0;

cv.onmousedown = e => { dragging = true; lx = e.clientX; ly = e.clientY; };
window.onmouseup = () => dragging = false;
window.onmousemove = e => {
  if (!dragging) return;
  yaw += (e.clientX - lx) * 0.008;
  pitch = Math.max(-1.45, Math.min(1.45, pitch + (e.clientY - ly) * 0.008));
  lx = e.clientX; ly = e.clientY;
};
cv.onwheel = e => { e.preventDefault(); zoom = Math.max(60, Math.min(500, zoom * (e.deltaY > 0 ? 0.92 : 1.08))); };

document.getElementById('camFront').onclick = () => { yaw = 0; pitch = 0.1; };
document.getElementById('camSide').onclick = () => { yaw = Math.PI/2; pitch = 0.1; };
document.getElementById('camTop').onclick = () => { yaw = 0; pitch = 1.35; };
document.getElementById('camReset').onclick = () => { yaw = 0.55; pitch = 0.25; zoom = 190; };
playBtn.onclick = () => { playing = !playing; playBtn.textContent = playing ? 'Pause' : 'Play'; };
clipSel.onchange = () => { clipIdx = +clipSel.value; playT = 0; frameRange.max = DATA.clips[clipIdx].frames.length - 1; };
frameRange.oninput = () => { playing = false; playBtn.textContent = 'Play'; playT = +frameRange.value; };

const PALETTE = ['#4fc3f7','#81c784','#ffb74d','#e57373','#ba68c8','#4db6ac','#fff176','#90a4ae','#f06292','#aed581','#ffd54f','#7986cb','#a1887f','#ff8a65'];
function hashColor(i) { return PALETTE[((i % PALETTE.length) + PALETTE.length) % PALETTE.length]; }

function project(p, ox, oy, oz, W, H) {
  const x = p[0] + ox, y = p[1] - 0.95 + oy, z = p[2] + oz;
  const cy = Math.cos(yaw), sy = Math.sin(yaw);
  const cp = Math.cos(pitch), sp = Math.sin(pitch);
  const x1 = x * cy - z * sy;
  const z1 = x * sy + z * cy;
  const y2 = y * cp - z1 * sp;
  const z2 = y * sp + z1 * cp + 6.5;
  const f = zoom * (6.0 / Math.max(1.0, z2));
  return [W * 0.5 + x1 * f, H * 0.54 - y2 * f, z2];
}

function sub(a,b){return [a[0]-b[0],a[1]-b[1],a[2]-b[2]];}
function cross(a,b){return [a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];}
function norm(a){const l=Math.hypot(a[0],a[1],a[2]);return l>1e-9?[a[0]/l,a[1]/l,a[2]/l]:[0,0,0];}
function dot(a,b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}

function drawModel(model, ox, label, tint, W, H) {
  const shade = shadeSel.value;
  const wire = document.getElementById('wireChk').checked;
  const showBone = document.getElementById('boneChk').checked;
  const light = norm([0.45, 0.85, 0.65]);
  const drawFaces = [];
  for (const f of model.faces) {
    const pts = f.p.map(p => project(p, ox, 0, 0, W, H));
    const zAvg = pts.reduce((s, p) => s + p[2], 0) / pts.length;
    const n = norm(cross(sub(f.p[1], f.p[0]), sub(f.p[2], f.p[0])));
    const nl = Math.max(0.18, Math.min(1.0, 0.25 + 0.75 * Math.abs(dot(n, light))));
    drawFaces.push({f, pts, zAvg, n, nl});
  }
  drawFaces.sort((a, b) => b.zAvg - a.zAvg);
  for (const {f, pts, n, nl} of drawFaces) {
    ctx.beginPath();
    ctx.moveTo(pts[0][0], pts[0][1]);
    for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
    ctx.closePath();
    if (shade === 'weight') {
      ctx.fillStyle = hashColor(f.j);
    } else if (shade === 'normal') {
      const r = Math.round((n[0]*0.5+0.5)*255), g = Math.round((n[1]*0.5+0.5)*255), b = Math.round((n[2]*0.5+0.5)*255);
      ctx.fillStyle = `rgb(${r},${g},${b})`;
    } else if (shade === 'uv') {
      if (f.uv && f.uv[0]) {
        const u = Math.round(((f.uv[0][0]%1)+1)%1 * 255), v = Math.round(((f.uv[0][1]%1)+1)%1 * 255);
        ctx.fillStyle = `rgb(${u},${v},160)`;
      } else {
        ctx.fillStyle = '#444c56';
      }
    } else {
      const r = Math.round(tint[0]*nl), g = Math.round(tint[1]*nl), b = Math.round(tint[2]*nl);
      ctx.fillStyle = `rgb(${r},${g},${b})`;
    }
    ctx.globalAlpha = 0.90;
    ctx.fill();
    if (wire) {
      ctx.strokeStyle = 'rgba(0,0,0,0.45)';
      ctx.lineWidth = 0.8;
      ctx.stroke();
    }
  }
  ctx.globalAlpha = 1;
  if (showBone) {
    for (const b of model.bones) {
      const a = project(b.a, ox, 0, 0, W, H);
      const e = project(b.b, ox, 0, 0, W, H);
      ctx.beginPath(); ctx.moveTo(a[0], a[1]); ctx.lineTo(e[0], e[1]);
      ctx.strokeStyle = b.v ? '#f59e0b' : '#38bdf8';
      ctx.lineWidth = b.v ? 2.4 : 1.6;
      ctx.stroke();
      ctx.beginPath(); ctx.arc(e[0], e[1], b.v ? 4 : 2.5, 0, Math.PI*2);
      ctx.fillStyle = b.v ? '#f59e0b' : '#38bdf8';
      ctx.fill();
    }
  }
  const lp = project([0, -0.25, 0], ox, 0, 0, W, H);
  ctx.fillStyle = '#e6edf3';
  ctx.font = 'bold 12px system-ui, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText(label, lp[0], lp[1] + 18);
}

function tick(now) {
  requestAnimationFrame(tick);
  try {
    const dt = Math.max(0, Math.min(0.1, (now - lastNow) / 1000));
    lastNow = now;
    const clip = DATA.clips[clipIdx];
    const nFrames = clip.frames.length;
    if (!nFrames) return;
    if (playing) {
      playT = ((playT + dt * (+speedSel.value) * 2.2) % nFrames + nFrames) % nFrames;
      frameRange.value = Math.floor(playT);
    }
    const fi = Math.max(0, Math.min(nFrames - 1, Math.floor(playT)));
    const fr = clip.frames[fi];
    if (!fr) return;

    const dpr = window.devicePixelRatio || 1;
    const W = cv.clientWidth, H = cv.clientHeight;
    if (W <= 0 || H <= 0) return;
    if (cv.width !== Math.round(W * dpr) || cv.height !== Math.round(H * dpr)) {
      cv.width = Math.round(W * dpr);
      cv.height = Math.round(H * dpr);
    }
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, W, H);

    const savedZoom = zoom;
    zoom = zoom * Math.min(1.0, W / 900);
    if (document.getElementById('srcChk').checked) drawModel(fr.src, -1.85, 'EF Source', [120, 175, 220], W, H);
    if (document.getElementById('tgtChk').checked) drawModel(DATA.targetBind, 0, 'Target Original (Bind)', [150, 185, 140], W, H);
    if (document.getElementById('rebChk').checked) drawModel(fr.reb, 1.85, 'Rebuilt Common Rig (Socket)', [220, 170, 120], W, H);
    zoom = savedZoom;

    const m = DATA.meta;
    hud.innerHTML =
      `<span>clip: <b>${clip.name}</b></span>` +
      `<span>frame: <b>${fi+1}/${nFrames}</b> (t=${fr.t.toFixed(3)}s)</span>` +
      `<span>strategy: <b>${m.strategy}</b></span>` +
      `<span>joints: <b>${m.origJoints}+${m.virtJoints}v</b></span>` +
      `<span>UV継承: <b>${m.facesUv}/${m.faces}</b></span>` +
      `<span>socketGap: <b class="${clip.socketGap<=0.001?'ok':'warn'}">${clip.socketGap.toFixed(5)}</b></span>` +
      `<span>maxDisp: <b>${clip.maxDisp.toFixed(4)}</b></span>` +
      `<span>lenDrift: <b>${clip.lenDrift}</b></span>` +
      `<span>inv: <b class="${clip.inv===0?'ok':'warn'}">${clip.inv}</b></span>`;
  } catch (err) {
    hud.innerHTML = `<span class="warn">Render error: ${err && err.message ? err.message : err}</span>`;
    console.error(err);
  }
}
requestAnimationFrame(tick);
</script>
</body>
</html>
""";
}
