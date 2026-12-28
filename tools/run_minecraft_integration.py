#!/usr/bin/env python3
"""Bounded, isolated Minecraft GameTest runner. No EULA file, no network listener configuration
outside loopback, no third-party binary or world artifact retention. Linux CI only."""
import argparse
import gzip
import os
from pathlib import Path
import shutil
import signal
import struct
import subprocess
import tempfile
import time
import json

REPO = Path(__file__).resolve().parents[1]
MOD = "epicfight_posture_integration"
LIMIT_BYTES = 16 * 1024**3
MIN_FREE = 2 * 1024**3
MAX_LOG = 32 * 1024**2

def name(s):
    b = s.encode("utf-8")
    return struct.pack(">H", len(b)) + b

def tag(t, k, value):
    return bytes([t]) + name(k) + value

def int32(i):
    return struct.pack(">i", i)

def lst(t, values):
    return bytes([t]) + int32(len(values)) + b"".join(values)

def structure(path, version):
    # Original one-air-block test template, no third-party structure content.
    palette = tag(8, "Name", name("minecraft:air")) + b"\x00"
    block = tag(9, "pos", lst(3, [int32(0)] * 3)) + tag(3, "state", int32(0)) + b"\x00"
    root = (b"\x0a\x00\x00" + tag(3, "DataVersion", int32(version))
            + tag(9, "size", lst(3, [int32(1)] * 3))
            + tag(9, "palette", lst(10, [palette]))
            + tag(9, "blocks", lst(10, [block]))
            + tag(9, "entities", lst(10, [])) + b"\x00")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(gzip.compress(root, mtime=0))

def kill_group(proc):
    # The Java game and no-daemon Gradle child inherit this isolated process group.
    try:
        os.killpg(proc.pid, signal.SIGTERM)
    except ProcessLookupError:
        return
    try:
        proc.wait(timeout=10)
    except subprocess.TimeoutExpired:
        pass
    # Also terminate surviving children after the wrapper has exited.
    try:
        os.killpg(proc.pid, signal.SIGKILL)
    except ProcessLookupError:
        pass
    proc.wait(timeout=10)

def run(args):
    loader = args.loader
    project = REPO / ("forge-1.20.1" if loader == "forge" else "neoforge-1.21.1")
    data_version = 3465 if loader == "forge" else 3955
    folder = "structures" if loader == "forge" else "structure"
    out = args.output.resolve()
    out.mkdir(parents=True, exist_ok=True)
    logfile = out / "console.log"
    start = time.monotonic()
    reason = "UNKNOWN"
    exit_code = None
    proc = None
    with tempfile.TemporaryDirectory(prefix="efpi-gametest-") as scratch:
        root = Path(scratch)
        game = root / "game"
        resources = root / "resources"
        game.mkdir()
        structure(resources / "data" / MOD / folder / "efpi_integration_empty.nbt", data_version)
        # GameTestServer does not need an externally accessible dedicated listener.
        # Belt-and-braces configuration if the launcher consults server.properties.
        (game / "server.properties").write_text(
            "server-ip=127.0.0.1\nserver-port=0\nenable-rcon=false\nenable-query=false\n"
            "view-distance=2\nsimulation-distance=2\nmax-players=1\n", encoding="ascii")
        cmd = ["bash", "gradlew", "--no-daemon", "--console=plain", "--max-workers=2",
               "-PefpiIntegrationDir="+str(game), "-PefpiIntegrationResources="+str(resources),
               "runGameTestServer"]
        if args.client:
            cmd[-1:] = ["-PefpiIntegrationClient=true", "runClient"]
            cmd = ["xvfb-run", "-a", "-s", "-screen 0 1280x720x24", *cmd]
        free = shutil.disk_usage(root).free
        try:
            if free < MIN_FREE:
                reason = "DISK_BELOW_MINIMUM"
            else:
                with logfile.open("wb") as log:
                    proc = subprocess.Popen(cmd, cwd=project, stdin=subprocess.DEVNULL,
                                            stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
                    # Live lifecycle milestones are printed by the test, but the full output remains bounded.
                    cursor = 0
                    while proc.poll() is None:
                        elapsed = time.monotonic()-start
                        avail = shutil.disk_usage(root).free
                        if elapsed > args.timeout:
                            reason = "TIMEOUT"
                            break
                        if avail < MIN_FREE or free-avail > LIMIT_BYTES:
                            reason = "DISK_LIMIT"
                            break
                        if logfile.stat().st_size > MAX_LOG:
                            reason = "LOG_LIMIT"
                            break
                        if args.client:
                            with logfile.open("rb") as observed:
                                observed.seek(cursor)
                                segment = observed.read(65536)
                                end = segment.rfind(b"\n")
                                if end >= 0:
                                    cursor += end + 1
                                    for line in segment[:end].decode("utf-8", errors="replace").splitlines():
                                        if "[EFPI-INTEGRATION] CLIENT_WAIT " in line:
                                            print(line, flush=True)
                        time.sleep(2)
                    else:
                        reason = "PROCESS_EXIT"
                    exit_code = proc.poll()
        except Exception as exc:
            reason = "RUNNER_EXCEPTION:"+type(exc).__name__
            print(reason, exc, flush=True)
        finally:
            if proc is not None:
                kill_group(proc)
                exit_code = proc.returncode
            latest = game / "logs" / "latest.log"
            if latest.is_file() and latest.stat().st_size <= MAX_LOG:
                shutil.copyfile(latest, out / "latest.log")
            # Do not export unbounded crash dumps, savegames, or dependency JARs.
            crash = game / "crash-reports"
            if crash.is_dir():
                for path in sorted(crash.glob("*.txt"))[:2]:
                    if path.stat().st_size <= MAX_LOG:
                        shutil.copyfile(path, out / path.name)
    raw = logfile.read_bytes()[-MAX_LOG:] if logfile.exists() and logfile.stat().st_size <= MAX_LOG else b""
    lines = raw.decode("utf-8", errors="replace").splitlines()
    evidence = [line.split("[EFPI-INTEGRATION] ", 1)[1] for line in lines if "[EFPI-INTEGRATION] " in line]
    reached = any(line.startswith("LIFECYCLE reached=GAMETEST ") for line in evidence)
    results = [line for line in evidence if line.startswith("RESULT ")]
    if args.client:
        reached = any(line.startswith("LIFECYCLE reached=CLIENT ") for line in evidence)
    expected = "PASS client registered-assets raw evidence only" if args.client else "PASS registered-assets raw evidence only"
    passed = (reason == "PROCESS_EXIT" and exit_code == 0 and reached and len(results)==1
              and any(line == expected for line in evidence))
    summary = {"loader": loader, "elapsed_seconds": round(time.monotonic()-start, 2),
               "exit_code": exit_code, "termination": reason, "mode": "client" if args.client else "gametest", "lifecycle_reached": reached,
               "gametest_reached": reached if not args.client else False,
               "asset_audit": results, "raw_validation_passed": passed,
               "publication": "NOT_AUTHORIZED"}
    (out/"summary.json").write_text(json.dumps(summary, indent=2)+"\n", encoding="utf-8")
    (out/"evidence.txt").write_text("\n".join(evidence)+"\n", encoding="utf-8")
    for line in evidence:
        print("[EFPI-INTEGRATION] "+line)
    if not passed:
        for line in lines[-100:]:
            print(line)
    print(json.dumps(summary), flush=True)
    return 0 if passed else 1

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("loader", choices=["forge", "neoforge"])
    parser.add_argument("--client", action="store_true")
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--timeout", default=720, type=int)
    a = parser.parse_args()
    if not 30 <= a.timeout <= 1200:
        parser.error("timeout must be 30–1200 seconds")
    raise SystemExit(run(a))
