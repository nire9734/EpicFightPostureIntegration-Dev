"""Build local 4-way (A/B/C/D) viewer data by running the real Java FourWayExporter.

Keeps viewer code Git-tracked under tools/quality/ while placing all generated
data, textures, and local HTML strictly under .efpi-local/.
"""
import argparse
import base64
import json
import os
import shutil
import subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
LOCAL = REPO / ".efpi-local"


def ensure_local(path: Path) -> Path:
    resolved = path.resolve()
    if resolved == LOCAL or LOCAL not in resolved.parents:
        raise ValueError(f"Output/input path must reside under {LOCAL}: {resolved}")
    return resolved


def find_gson_jar() -> Path:
    gradle_cache = Path.home() / ".gradle" / "caches" / "modules-2" / "files-2.1" / "com.google.code.gson" / "gson"
    jars = sorted(gradle_cache.rglob("gson-*.jar"))
    jars = [j for j in jars if not j.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if not jars:
        raise FileNotFoundError("Could not find gson JAR in ~/.gradle/caches; run a Gradle build first.")
    return jars[-1]


def compile_exporter(classes_dir: Path, gson_jar: Path) -> Path:
    java_home = os.environ.get("EFPI_JAVA17_HOME") or os.environ.get("JAVA_HOME")
    javac = str(Path(java_home) / "bin" / "javac.exe") if java_home else "javac"
    classes_dir.mkdir(parents=True, exist_ok=True)
    sources = [
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/SkeletonVec3.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/HumanoidJoint.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/client/SkinningSubdivision.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/AffineMat3x4.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/RigQualityContracts.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/PoseRetargeting.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidBindRefiner.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/retarget/HumanoidSkinWeightResolver.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/HumanoidSkeletonDescriptor.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/HumanoidTopology.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/JointDescriptor.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/JointOrigin.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/RigQuality.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/BodyBounds.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/BodyMetrics.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/SkeletonKey.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/HumanoidSemanticAnalysis.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/SemanticJointCandidate.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/SourceNodeSnapshot.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/SourceRigSnapshot.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/rig/SourceNodeHeuristics.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/RigidTransform.java",
        REPO / "common/src/main/java/dev/nire9734/epicfightposture/compat/humanoid/skeleton/SkeletonQuat.java",
        HERE / "BaselineCurrentRetargeter.java",
        HERE / "FourWayExporter.java",
    ]
    cmd = [
        javac, "--release", "17", "-encoding", "UTF-8",
        "-cp", str(gson_jar), "-d", str(classes_dir),
        *[str(s) for s in sources],
    ]
    subprocess.run(cmd, check=True)
    return classes_dir


def inline_textures_for_file(capture_dir: Path, payload_path: Path) -> None:
    payload = json.loads(payload_path.read_text(encoding="utf-8"))
    def enc(name: str):
        if not name or name.startswith("data:"):
            return name
        fp = (capture_dir / name).resolve()
        if fp.parent != capture_dir.resolve() or not fp.is_file():
            return name
        return "data:image/png;base64," + base64.b64encode(fp.read_bytes()).decode("ascii")
    if "texture" in payload:
        payload["texture"] = enc(payload["texture"])
    for layer in payload.get("extraLayers") or []:
        if isinstance(layer, dict) and "texture" in layer:
            layer["texture"] = enc(layer["texture"])
    for ref in (payload.get("references") or {}).values():
        if isinstance(ref, dict) and "texture" in ref:
            ref["texture"] = enc(ref["texture"])
    payload_path.write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("capture", type=Path, help="Capture dir under .efpi-local/")
    parser.add_argument("output", type=Path, help="Output dir under .efpi-local/")
    parser.add_argument("--scale", choices=("root", "torso", "shoulder"), default="root")
    parser.add_argument("--skip-java", action="store_true", help="Refresh viewer.html only without re-running Java")
    args = parser.parse_args()

    capture_dir = ensure_local(args.capture)
    output_dir = ensure_local(args.output)
    output_dir.mkdir(parents=True, exist_ok=True)

    if not args.skip_java:
        gson_jar = find_gson_jar()
        classes_dir = output_dir / "_classes"
        compile_exporter(classes_dir, gson_jar)
        java_home = os.environ.get("EFPI_JAVA17_HOME") or os.environ.get("JAVA_HOME")
        java = str(Path(java_home) / "bin" / "java.exe") if java_home else "java"
        cp = f"{classes_dir}{os.pathsep}{gson_jar}"
        subprocess.run(
            [java, "-cp", cp, "dev.nire9734.epicfightposture.quality.FourWayExporter",
             str(capture_dir), str(output_dir), args.scale],
            check=True,
        )
        inv = json.loads((output_dir / "inventory_4way.json").read_text(encoding="utf-8"))
        for row in inv.values():
            if "fourWayFile" in row:
                inline_textures_for_file(capture_dir, output_dir / row["fourWayFile"])
        manifest = {"scaleMode": args.scale, "targets": inv}
        (output_dir / "manifest.json").write_text(
            json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    # Always refresh viewer.html cleanly without touching exported data!
    shutil.copyfile(HERE / "viewer.html", output_dir / "viewer.html")
    print(f"[build_viewer] Ready: {output_dir / 'viewer.html'}")
    print(f"[build_viewer] Serve with: py -3 -m http.server 8765 --directory \"{output_dir}\"")


if __name__ == "__main__":
    main()
