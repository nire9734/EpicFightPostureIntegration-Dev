#!/usr/bin/env python3
"""Local EFPI development entry point; Python 3.10+, standard library only."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone

from run_minecraft_integration import structure, MOD, MAX_LOG

ROOT = Path(__file__).resolve().parents[1]
LOADERS = {"forge": ("forge-1.20.1", 17, 3465, "structures"),
           "neoforge": ("neoforge-1.21.1", 21, 3955, "structure")}
LOCAL = ROOT / ".efpi-local"
WIN = os.name == "nt"


def jdk(major):
    key = f"EFPI_JAVA{major}_HOME"
    candidates = [os.environ[key]] if os.environ.get(key) else [
        os.environ.get("JAVA_HOME"), shutil.which("java")]
    for value in filter(None, candidates):
        path = Path(value).resolve()
        if path.is_file():
            path = path.parent.parent
        bin_dir = path / "bin"
        java = bin_dir / ("java.exe" if WIN else "java")
        javac = bin_dir / ("javac.exe" if WIN else "javac")
        if not java.is_file() or not javac.is_file():
            continue
        result = subprocess.run([str(java), "-version"], capture_output=True, text=True, timeout=15)
        match = re.search(r'version "(\d+)', result.stderr + result.stdout)
        if result.returncode == 0 and match and int(match[1]) == major:
            return path
    raise RuntimeError(f"JDK {major} not found; set {key} to its installation directory")


def environment(major):
    home = jdk(major)
    env = os.environ.copy()
    env["JAVA_HOME"] = str(home)
    env["PATH"] = str(home / "bin") + os.pathsep + env.get("PATH", "")
    return env


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True, check=True).stdout.strip()


def safe_local():
    if LOCAL.is_symlink() or (LOCAL.exists() and LOCAL.resolve() != LOCAL):
        raise RuntimeError(".efpi-local must be a regular repository-local directory")
    LOCAL.mkdir(exist_ok=True)
    return LOCAL


def session(kind):
    base = safe_local() / "runs"
    if base.is_symlink():
        raise RuntimeError("local runs directory must not be a symlink")
    base.mkdir(exist_ok=True)
    path = base / (datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ") + "-" + kind + "-" + str(time.time_ns()))
    path.mkdir()
    return path


def sha256(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def meta(out, **details):
    data = {"commit": git("rev-parse", "HEAD"), "branch": git("branch", "--show-current"),
            "dirty": bool(git("status", "--porcelain")), "utc": datetime.now(timezone.utc).isoformat(),
            "publication": "NOT_AUTHORIZED", **details}
    (out / "run.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    return data


def launch(script, args, cwd, env, **kwargs):
    tokens = [str(script), *map(str, args)]
    if WIN:
        # Explicit cmd quoting; refuse shell expansion/metacharacters including the
        # apostrophe used by the existing PowerShell bootstrap. Spaces are supported.
        if any(re.search(r'[%!&|<>^"\'()\r\n]', token) for token in [*tokens, str(cwd), env["JAVA_HOME"]]):
            raise RuntimeError("unsupported Windows shell character in path or argument")
        command = 'cmd.exe /d /v:off /s /c "' + " ".join('"' + x + '"' for x in tokens) + '"'
    else:
        command = ["sh", *tokens]
    return subprocess.run(command, cwd=cwd, env=env, **kwargs).returncode


def wrapper(project):
    return project / ("gradlew.bat" if WIN else "gradlew")


def gradle_flags(args):
    flags = ["--console=plain", "--max-workers=2", "--daemon" if args.daemon else "--no-daemon"]
    if args.offline:
        flags.append("--offline")
    return flags


def gradle_binary(project):
    match = re.search(r"^GRADLE_VERSION=([0-9.]+)$", (project/"gradlew").read_text(encoding="utf-8"), re.M)
    if not match:
        raise RuntimeError("pinned Gradle bootstrap version not found")
    return project/".gradle-bootstrap"/("gradle-"+match.group(1))/"bin"/("gradle.bat" if WIN else "gradle")


def lab(args, task, extra, **kwargs):
    env = environment(17)
    forge = ROOT / LOADERS["forge"][0]
    gradle = gradle_binary(forge)
    if not gradle.is_file():
        if args.offline:
            raise RuntimeError("Gradle not bootstrapped; run without --offline once")
        if launch(wrapper(forge), ["--version"], forge, env):
            return 1
    project = ROOT / "tools" / "core-lab"
    return launch(gradle, [*gradle_flags(args), task, *extra], project, env, **kwargs)


def doctor():
    failed = False
    print("Python", sys.version.split()[0], "platform", sys.platform)
    try:
        print("Git", git("--version"), "HEAD", git("rev-parse", "HEAD"))
        print("Working tree", "DIRTY" if git("status", "--porcelain") else "clean")
    except (OSError, subprocess.CalledProcessError):
        print("Git or repository unavailable"); failed = True
    for major in (17, 21):
        try:
            jdk(major); print(f"JDK {major}: OK")
        except (OSError, RuntimeError, subprocess.SubprocessError) as e:
            print(e); failed = True
    for folder, _, _, _ in LOADERS.values():
        result = wrapper(ROOT / folder).is_file()
        print(folder, "wrapper", "OK" if result else "MISSING")
        failed |= not result
    print("Free disk GiB:", round(shutil.disk_usage(ROOT).free / 1024**3, 1))
    print("Dependency download / Minecraft / GPU not tested by doctor.")
    return int(failed)


def run(args):
    if args.command == "doctor":
        return doctor()
    out = session(args.command)
    started = time.monotonic()
    details = {"mode": args.command, "loader": getattr(args, "loader", None),
               "tests": getattr(args, "tests", None)}
    initial = meta(out, **details, result="STARTED")
    print("Local session:", out, flush=True)
    rc = 1
    try:
        if args.command == "core":
            extra = ["--tests", args.tests] if args.tests else []
            rc = lab(args, "test", extra)
        elif args.command == "replay":
            fixture = args.fixture.resolve()
            if not fixture.is_relative_to(safe_local().resolve()) or fixture.suffix != ".efpireplay" or not fixture.is_file():
                raise RuntimeError("fixture must be an existing .efpireplay under .efpi-local")
            if fixture.stat().st_size > 16 * 1024**2:
                raise RuntimeError("fixture byte budget")
            details["fixture_sha256"] = sha256(fixture)
            with (out / "replay.log").open("wb") as log:
                rc = lab(args, "replay", ["-Pfixture="+str(fixture)], stdout=log, stderr=subprocess.STDOUT)
            print("Replay output:", out/"replay.log")
        else:
            folder, major, version, structures = LOADERS[args.loader]
            project = ROOT / folder
            env = environment(major)
            if args.offline and not gradle_binary(project).is_file():
                raise RuntimeError("Gradle not bootstrapped; run without --offline once")
            if args.command == "test":
                extra = ["--tests", args.tests] if args.tests else []
                rc = launch(wrapper(project), [*gradle_flags(args), "test", *extra], project, env)
            else:
                if shutil.disk_usage(ROOT).free < 2 * 1024**3:
                    raise RuntimeError("less than 2 GiB free; no client started")
                game, resources = out / "game", out / "resources"
                game.mkdir()
                if args.loader == "forge":
                    # Avoid Forge 1.20.1 fmlearlydisplay SimpleFont FileSystemNotFoundException crash on Windows.
                    cfg = game / "config"
                    cfg.mkdir()
                    (cfg / "fml.toml").write_text(
                        'earlyWindowHeight = 480\nversionCheck = true\nearlyWindowControl = false\n'
                        'earlyWindowFBScale = 1\nearlyWindowProvider = "fmlearlywindow"\nearlyWindowWidth = 854\n'
                        'earlyWindowMaximized = false\ndefaultConfigPath = "defaultconfigs"\n'
                        'disableOptimizedDFU = true\nearlyWindowSkipGLVersions = []\n'
                        'earlyWindowLogHelpMessage = false\nmaxThreads = -1\n'
                        'earlyWindowSquir = false\nearlyWindowShowCPU = false\n',
                        encoding="utf-8",
                    )
                structure(resources / "data" / MOD / structures / "efpi_integration_empty.nbt", version)
                flags = ["--console=plain", "--max-workers=2", "--no-daemon"]
                if args.offline: flags.append("--offline")
                flags += ["-PefpiIntegrationDir="+str(game), "-PefpiIntegrationResources="+str(resources),
                          "-PefpiIntegrationClient=true"]
                if args.capture:
                    flags.append("-PefpiLocalReplayDir="+str(out/"fixtures"))
                print("Native desktop diagnostic; close the game / Ctrl+C on failure. No unattended timeout.", flush=True)
                with (out/"console.log").open("wb") as log:
                    process_rc = launch(wrapper(project), [*flags, "runClient"], project, env, stdout=log, stderr=subprocess.STDOUT)
                details["process_exit"] = process_rc
                logpath = out/"console.log"
                lines = logpath.read_text(encoding="utf-8",errors="replace").splitlines() if logpath.stat().st_size<=MAX_LOG else []
                evidence = [line.split("[EFPI-INTEGRATION] ",1)[1] for line in lines if "[EFPI-INTEGRATION] " in line]
                (out/"evidence.txt").write_text("\n".join(evidence)+"\n",encoding="utf-8")
                results=[line for line in evidence if line.startswith("RESULT ")]
                passed=(process_rc==0 and any(line.startswith("LIFECYCLE reached=CLIENT ") for line in evidence)
                        and len(results)==1 and "PASS client registered-assets raw evidence only" in evidence)
                details["raw_validation_passed"]=passed
                captured=sorted((out/"fixtures").glob("*.efpireplay")) if args.capture else []
                details["fixtures"]=[{"file": p.name, "sha256":sha256(p)} for p in captured]
                rc=0 if passed and (not args.capture or captured) else 1
    except KeyboardInterrupt:
        rc=130
        print("Interrupted. Confirm the local Java/Gradle process has exited before deleting its session.", file=sys.stderr)
    except (OSError, RuntimeError, subprocess.SubprocessError) as e:
        print(e, file=sys.stderr)
    finally:
        meta(out, **details, start_commit=initial["commit"], start_dirty=initial["dirty"], elapsed_seconds=round(time.monotonic()-started,2), exit_code=rc,
             result="LOCAL_PASS" if rc==0 else "LOCAL_FAIL_OR_PENDING")
    return rc


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    commands=parser.add_subparsers(dest="command",required=True)
    commands.add_parser("doctor")
    for name in ("core","test","client","replay"):
        p=commands.add_parser(name)
        if name in ("test","client"): p.add_argument("loader",choices=LOADERS)
        if name=="replay": p.add_argument("fixture",type=Path)
        if name in ("core","test"): p.add_argument("--tests")
        if name=="client": p.add_argument("--capture",action="store_true",help="opt-in local-only geometry/pose capture")
        p.add_argument("--offline",action="store_true")
        p.add_argument("--daemon",action="store_true",help="reuse Gradle daemon for local core/test/replay (not client)")
    args=parser.parse_args()
    if getattr(args,"tests",None) and not re.fullmatch(r"[A-Za-z0-9_.$*?]+",args.tests):
        parser.error("unsupported test pattern")
    if args.command=="client" and args.daemon: parser.error("client must run without Gradle daemon")
    try: return run(args)
    except (OSError,RuntimeError,subprocess.SubprocessError) as e:
        print(e,file=sys.stderr);return 1

if __name__=="__main__":
    raise SystemExit(main())
