"""Check and summarize held-frame material-contact peaks from JointTrial logs."""
from collections import defaultdict
from pathlib import Path
import math
import sys


def summarize(path):
    raw = path.read_bytes()
    links = defaultdict(dict)
    totals = {}
    results = {}
    for line in raw.decode("utf-16" if raw.startswith(b"\xff\xfe") else "utf-8-sig").splitlines():
        parts = line.split()
        if not parts:
            continue
        if parts[0] == "LINK":
            _, key, method, child, peak = parts
            row = links[key, method]
            if child in row or not math.isfinite(float(peak)):
                raise ValueError(line)
            row[child] = float(peak)
        if parts[0] == "JOINT" and parts[2] == "test":
            fields = dict(item.split("=") for item in parts[4:])
            totals[parts[1], parts[3].split("@")[0]] = int(fields["links"]), float(fields["sum"])
        if parts[0] == "RESULT":
            results[parts[1]] = parts[2:]
    if not results or set(results) != {k for k, m in totals}:
        raise ValueError("missing trial result")
    for key, result in results.items():
        base = links[key, "base"]
        print(key, *result)
        for method in ("base", "residual", "selected"):
            if method == "residual" and (key, method) not in totals:
                continue
            row = links[key, method]
            count, total = totals[key, method]
            if (not row or row.keys() != base.keys() or len(row) != count or
                    abs(sum(row.values()) - total) > 0.0000051 + count * 0.000000051):
                raise ValueError((key, method))
            changes = {k: row[k] - base[k] for k in row}
            worst = max(changes, key=changes.get)
            print(method, total, "better", sum(d < -1e-6 for d in changes.values()),
                  "worse", sum(d > 1e-6 for d in changes.values()),
                  "max increase", worst, round(changes[worst], 7))


if __name__ == "__main__":
    for arg in sys.argv[1:]:
        summarize(Path(arg))
