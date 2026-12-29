"""Compare local preview reports. Holdout is by action family, never by frame."""
from collections import defaultdict
import json
from pathlib import Path
import sys


def read(path, method):
    peaks = defaultdict(dict)
    with path.open(encoding="utf8") as stream:
        for line in stream:
            row = json.loads(line)
            if row.get("metric") != "connectionGrowthBlocks":
                continue
            boss, _, trial = row["pair"].partition("|")
            if trial == method:
                key = row["clip"], row["region"]
                if key in peaks[boss]:
                    raise ValueError(f"duplicate {boss} {key}")
                peaks[boss][key] = row["value"]
    if len(peaks) != 3:
        raise ValueError(f"expected three inputs in {path}")
    return peaks


def compare(old, new, method):
    if old.keys() != new.keys():
        raise ValueError("input sets differ")
    for boss, base in old.items():
        trial = new[boss]
        if trial.keys() != base.keys():
            raise ValueError(f"region or clip coverage changed for {boss}")
        for label, test, expected in [("selection", False, 3), ("execution", True, 6)]:
            keys = [k for k in base if k[0].startswith("EXECUTION ") == test]
            if len(set(k[0] for k in keys)) != expected:
                raise ValueError("unexpected clip split")
            up = sum(trial[k] > base[k]+1e-6 for k in keys)
            down = sum(trial[k] < base[k]-1e-6 for k in keys)
            print(method, boss, label, "connections", len(keys), "improved", down, "worse", up,
                  "max", round(max(base[k] for k in keys), 6), "->", round(max(trial[k] for k in keys), 6))


def fixed(path):
    raw = path.read_bytes()
    rows = defaultdict(dict)
    for line in raw.decode("utf-16" if raw.startswith(b"\xff\xfe") else "utf-8-sig").splitlines():
        if not line.startswith("FIXED "):
            continue
        _, boss, count, missing, down, up, before, after, increase, clip = line.split(maxsplit=9)
        if clip in rows[boss] or int(missing):
            raise ValueError(f"duplicate clip or unmatched contacts: {boss} {clip}")
        rows[boss][clip] = (int(count), int(down), int(up), float(before), float(after), float(increase))
    if len(rows) != 3 or any(len(run) != 9 for run in rows.values()):
        raise ValueError("expected three complete nine-clip trials")
    for boss, run in rows.items():
        count, down, up, before, after, increase = zip(*run.values())
        print("fixed", boss, "connections", sum(count), "improved", sum(down), "worse", sum(up),
              "max", max(before), "->", max(after), "largest increase", max(increase))


if __name__ == "__main__":
    root, ordered, branches = map(Path, sys.argv[1:])
    compare(read(ordered, "NAME_EXPAND"), read(root/"pivot_quality.jsonl", "AUTO"), "pivot")
    compare(read(branches, "NAME_HOLD"), read(root/"rebuild_quality.jsonl", "REBUILD"), "rebuild")
    fixed(root/"fixed.log")
