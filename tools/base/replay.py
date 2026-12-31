"""Replay native 3.4.1 client captures and build a local-only self-contained preview."""
import argparse
import json
import math
from collections import defaultdict
from pathlib import Path

from geometry import local_basis, region_crossings, signed_rotation

HERE = Path(__file__).resolve().parent
LOCAL = HERE.parents[1] / ".efpi-local"


def local_path(path):
    resolved = path.resolve()
    if resolved == LOCAL or LOCAL not in resolved.parents:
        raise ValueError("use a dedicated folder under the worktree's .efpi-local")
    return resolved


def xyz(values, index):
    return tuple(values[index * 3:index * 3 + 3])


def transform(m, p):
    x, y, z = p
    return (m[0]*x + m[1]*y + m[2]*z + m[3],
            m[4]*x + m[5]*y + m[6]*z + m[7],
            m[8]*x + m[9]*y + m[10]*z + m[11])


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def triangle_area(a, b, c):
    x, y, z = sub(b, a)
    u, v, w = sub(c, a)
    return math.hypot(y*w - z*v, z*u - x*w, x*v - y*u) / 2


def edge_cosine(a, b, c):
    u, v = sub(b, a), sub(c, a)
    scale = math.hypot(*u) * math.hypot(*v)
    return sum(x*y for x, y in zip(u, v, strict=True)) / scale if scale > 1e-10 else None


def prepare(mesh):
    points = [xyz(mesh["positions"], i) for i in range(len(mesh["positions"]) // 3)]
    weights = []
    regions = defaultdict(set)
    for i, count in enumerate(mesh["counts"]):
        entries = [(j, mesh["weights"][w]) for j, w in
                   zip(mesh["joints"][i][:count], mesh["weightIndices"][i][:count], strict=True)]
        if not entries or any(w < 0 or not math.isfinite(w) for _, w in entries):
            raise ValueError("invalid native skin")
        regions[max(entries, key=lambda entry: entry[1])[0]].add(i)
        weights.append(entries)
    faces = []
    edges = set()
    for part in mesh["parts"].values():
        if part["hidden"]:
            continue
        corners = part["corners"]
        if len(corners) % 3:
            raise ValueError("invalid triangle stream")
        for i in range(0, len(corners), 3):
            a, b, c = [corner[0] for corner in corners[i:i+3]]
            faces.append((a, b, c, triangle_area(points[a], points[b], points[c])))
            edges.update(tuple(sorted(edge)) for edge in ((a,b), (b,c), (c,a)))
    edge_lengths = [(i, j, math.dist(points[i], points[j])) for i, j in sorted(edges)]
    if len(points) != len(weights):
        raise ValueError("inconsistent position/influence counts")
    return points, weights, faces, edge_lengths, regions


def skin(points, weights, matrices):
    for point, influences in zip(points, weights, strict=True):
        x = y = z = 0.0
        for joint, weight in influences:
            a, b, c = transform(matrices[joint], point)
            x += a * weight
            y += b * weight
            z += c * weight
        yield x, y, z


def verify(points, weights, frame):
    maximum = 0.0
    for index, x, y, z in frame["nativeVertices"]:
        i = int(index)
        predicted = next(skin([points[i]], [weights[i]], frame["skin"]))
        maximum = max(maximum, math.dist(predicted, (x, y, z)))
    return maximum


def verify_draw(points, weights, mesh, frame):
    captured = frame.get("nativeDraw")
    if captured is None:
        return None
    offset = 0
    position_error = uv_error = 0.0
    for part in mesh["parts"].values():
        if part["hidden"]:
            continue
        part_matrix = part.get("partTransform")
        for index, _, uv in part["corners"]:
            point = points[index]
            if part_matrix is not None:
                point = transform(part_matrix, point)
            expected = next(skin([point], [weights[index]], frame["skin"]))
            actual = captured[offset]
            position_error = max(position_error, math.dist(expected, actual[:3]))
            uv_error = max(uv_error, math.dist(mesh["uv"][2*uv:2*uv+2], actual[3:]))
            offset += 1
    if offset != len(captured) or not offset:
        raise ValueError("native CPU draw corner count mismatch")
    return {"corners": offset, "positionError": position_error, "uvError": uv_error}


def sampling_path(root, file):
    if Path(file).name != file or len(file) > 128:
        raise ValueError("invalid capture member")
    member = (root / file).resolve()
    if member.parent != root:
        raise ValueError("capture member escapes local input")
    return member


def quality(data, sample_step=1, skip_crossings=False):
    points, weights, faces, edges, regions = prepare(data["mesh"])
    joints = data["joints"]
    root = next(j["id"] for j in joints if j["parent"] == -1)
    bind = data["bind"]
    rest = list(skin(points, weights, bind["skin"]))
    parent = {j["id"]: j["parent"] for j in joints}
    seams = []
    for joint, vertices in regions.items():
        anchor = parent[joint]
        while anchor >= 0 and anchor not in regions:
            anchor = parent[anchor]
        if anchor >= 0:
            distance, a, b = min((math.dist(rest[a], rest[b]), a, b)
                                  for a in vertices for b in regions[anchor])
            seams.append((joint, anchor, distance, a, b))
    owners = {vertex: owner for owner, vertices in regions.items() for vertex in vertices}
    if skip_crossings:
        bind_crossings, bind_truncated = set(), True
    else:
        bind_crossings, bind_truncated = region_crossings(rest, faces, owners)
    detached = data.get("captureMode") == "detached_multipart"
    result = {"captureMode": "detached_multipart" if detached else "attached",
              "sampleStep": sample_step,
              "crossingsEvaluated": not skip_crossings,
              "nativeBindError": verify(points, weights, bind),
              "nativeLivePoseError": None if detached else verify(points, weights, data["live"]),
              "bindDraw": verify_draw(points, weights, data["mesh"], bind),
              "liveDraw": None if detached else verify_draw(points, weights, data["mesh"], data["live"]),
              "bindCrossings": None if skip_crossings else len(bind_crossings),
              "bindCrossingBudgetExceeded": bind_truncated, "clips": {}}
    for action, clip in data["clips"].items():
        frames = clip.get("frames")
        if not frames:
            continue
        peaks = {}
        root_start = transform(frames[0]["model"][root], (0, 0, 0))
        model_start = frames[0]["model"]
        basis_by_joint = {}
        rotations = {}
        start_bases = {joint: local_basis(model_start, parent, joint) for joint in parent}
        crossing_samples = 0
        crossing_truncated = 0
        draws = 0
        last_time = -1.0
        for sample, frame in enumerate(frames):
            if not math.isfinite(frame["time"]) or frame["time"] <= last_time:
                raise ValueError("invalid sample timeline")
            last_time = frame["time"]
            def record(name, value, witness=None):
                if not math.isfinite(value):
                    raise ValueError("non-finite quality metric")
                if name not in peaks or value > peaks[name]["value"]:
                    peaks[name] = {"value": value, "frame": sample, "time": frame["time"], "witness": witness}

            # Always verify nativeVertexError and nativeDraw on every frame!
            record("nativeVertexError", verify(points, weights, frame))
            draw = verify_draw(points, weights, data["mesh"], frame)
            if draw is not None:
                draws += 1
                record("nativeDrawPositionError", draw["positionError"])
                record("nativeDrawUvError", draw["uvError"])
            if sample % sample_step != 0 and sample != len(frames) - 1:
                continue
            posed = list(skin(points, weights, frame["skin"]))
            record("rootTravel", math.dist(root_start, transform(frame["model"][root], (0, 0, 0))), root)
            if posed:
                floor, vertex = min((y, i) for i, (_, y, _) in enumerate(posed))
                record("belowModelGround", max(0, -floor), vertex)
                record("maximumLowestVertexHeight", floor, vertex)
            for a, b, length in edges:
                if length > 1e-7:
                    record("edgeStretchDeparture", abs(math.dist(posed[a], posed[b]) / length - 1), [a,b])
            for a, b, c, area in faces:
                if area > 1e-10:
                    record("areaDeparture", abs(triangle_area(posed[a], posed[b], posed[c]) / area - 1), [a,b,c])
                    original_cos = edge_cosine(rest[a], rest[b], rest[c])
                    posed_cos = edge_cosine(posed[a], posed[b], posed[c])
                    if original_cos is not None and posed_cos is not None:
                        record("cornerCosineDeparture", abs(original_cos - posed_cos), [a,b,c])
            for joint, anchor, baseline, a, b in seams:
                record("seamGrowth", max(0, math.dist(posed[a], posed[b]) - baseline), [joint, anchor, a, b])
            if not skip_crossings and sample % 15 == 0 and not bind_truncated:
                intersections, truncated = region_crossings(posed, faces, owners)
                if truncated:
                    crossing_truncated += 1
                else:
                    crossing_samples += 1
                    added = intersections - bind_crossings
                    record("newCrossingWitnesses", len(added), min(added) if added else None)
            for j, m in enumerate(frame["model"]):
                angle, axis = signed_rotation(start_bases[j], local_basis(frame["model"], parent, j))
                if j not in rotations or angle > rotations[j]["angleRadians"]:
                    rotations[j] = {"angleRadians": angle, "axis": axis, "frame": sample, "time": frame["time"],
                                    "dominantVertices": len(regions.get(j, ()))}

                # A model-space rotation witness. Parent contribution remains included.
                origin = model_start[j]
                change = math.sqrt(sum((m[k] - origin[k]) ** 2 for k in (0,1,2,4,5,6,8,9,10)))
                if j not in basis_by_joint or change > basis_by_joint[j]["value"]:
                    basis_by_joint[j] = {"value": change, "frame": sample, "time": frame["time"]}
        result["clips"][action] = {"frames": len(frames), "nativeDrawFrames": draws, "peaks": peaks,
                                   "crossingSamples": crossing_samples, "crossingTruncated": crossing_truncated,
                                   "basisByJoint": basis_by_joint, "localRotationByJoint": rotations}
    return result


def inline_textures(capture, model):
    import base64

    for entry in (model, *model.get("references", {}).values()):
        if "texture" in entry:
            raw = sampling_path(capture, entry["texture"]).read_bytes()
            entry["texture"] = "data:image/png;base64," + base64.b64encode(raw).decode("ascii")


def write_preview(output, inventory, models):
    for target, model in models.items():
        for action, clip in model.get("clips", {}).items():
            if "source" not in clip:
                continue
            if clip["source"] not in model.get("references", {}):
                raise ValueError(f"missing EF Source geometry: {target} / {action}")
            if ([frame["time"] for frame in clip["sourceFrames"]]
                    != [frame["time"] for frame in clip["frames"]]):
                raise ValueError(f"EF Source timeline mismatch: {target} / {action}")
    payload = json.dumps({"targets": inventory, "models": models}, ensure_ascii=False,
                         separators=(",", ":"), allow_nan=False).replace("<", "\\u003c")
    template = (HERE / "preview.html").read_text(encoding="utf-8")
    output.write_text(template.replace("__BASE_DATA__", payload), encoding="utf-8")


def build(capture, output, sample_step=1, skip_crossings=False, mobs_filter=None):
    inventory = json.loads((capture / "inventory.json").read_text(encoding="utf-8"))
    models = {}
    report = {}
    for target, row in inventory.items():
        if "file" not in row:
            continue
        if mobs_filter and target not in mobs_filter:
            continue
        source = sampling_path(capture, row["file"])
        model = json.loads(source.read_text(encoding="utf-8"))
        if model["schema"] != 1 or model["id"] != target:
            raise ValueError(f"unexpected fixture identity: {source.name}")
        if "mesh" in model:
            report[target] = quality(model, sample_step=sample_step, skip_crossings=skip_crossings)
            for frame in (model["bind"], model["live"]):
                frame.pop("nativeDraw", None)
            for clip in model["clips"].values():
                for frame in clip.get("frames", ()):
                    frame.pop("nativeDraw", None)
        inline_textures(capture, model)
        models[target] = model
    errors = [v[key] for v in report.values() for key in ("nativeBindError", "nativeLivePoseError")
              if v[key] is not None]
    errors += [c["peaks"]["nativeVertexError"]["value"] for v in report.values() for c in v["clips"].values()]
    comparison = [v[key] for v in report.values() for key in ("bindDraw", "liveDraw") if v[key] is not None]
    draw_errors = [d[field] for d in comparison for field in ("positionError", "uvError")]
    draw_errors += [c["peaks"][field]["value"] for v in report.values() for c in v["clips"].values()
                    for field in ("nativeDrawPositionError", "nativeDrawUvError") if field in c["peaks"]]
    detached_count = sum(v["captureMode"] == "detached_multipart" for v in report.values())
    print(f"targets={len(inventory)} evaluated={len(report)} nativePairs={len(report) - detached_count} detachedPairs={detached_count}"
          f" sampledClips={sum(len(v['clips']) for v in report.values())}"
          f" sampleStep={sample_step} crossings={'off' if skip_crossings else 'on'}"
          f" replayVertexMax={max(errors, default=0):.6g} replayDrawMax={max(draw_errors, default=0):.6g}")
    if not report or max(errors) > 1e-4 or max(draw_errors, default=0) > 1e-4:
        raise ValueError("native replay verification failed or absent")

    output.mkdir(parents=True, exist_ok=True)
    (output / "quality.json").write_text(json.dumps(report, indent=2, allow_nan=False), encoding="utf-8")
    write_preview(output / "index.html", inventory, models)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("capture", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--sample-step", type=int, default=1, help="Stride for heavy edge/face/seam metrics (native vertex/draw parity always checked on every frame)")
    parser.add_argument("--no-crossings", action="store_true", help="Skip triangle-triangle region_crossings (reported as crossingsEvaluated=false)")
    parser.add_argument("--mobs", type=str, default="", help="Comma-separated entity IDs to evaluate")
    args = parser.parse_args()
    if args.sample_step < 1:
        raise ValueError("--sample-step must be >= 1")
    mobs = {m.strip() for m in args.mobs.split(",") if m.strip()} or None
    build(local_path(args.capture), local_path(args.output),
          sample_step=args.sample_step, skip_crossings=args.no_crossings, mobs_filter=mobs)


if __name__ == "__main__":
    main()
