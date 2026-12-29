"""Local trial summary. Names measure baseline agreement only, never semantic truth."""
import collections
import json
import pathlib
import statistics
import sys

def trials(path):
    data = path.read_bytes()
    rows = collections.defaultdict(dict)
    times = collections.defaultdict(list)
    for line in data.decode("utf-16" if data.startswith(b"\xff\xfe") else "utf-8-sig").splitlines():
        if line.startswith("TRIAL\t"):
            _, key, method, elapsed, pairs = line.split("\t")
            rows[key][method] = set(filter(None, pairs.split(",")))
            if int(elapsed):
                times[method].append(int(elapsed)/1e6)
    for method, values in times.items():
        print(method, "median/max ms", round(statistics.median(values),3),round(max(values),3))
    return rows

def peaks(path):
    clips = collections.defaultdict(set)
    gaps = collections.defaultdict(dict)
    with path.open(encoding="utf8") as f:
        for line in f:
            row = json.loads(line)
            if row.get("metric") != "connectionGrowthBlocks":
                continue
            key = row["pair"]
            clips[key].add(row["clip"])
            region = row["region"]
            gaps[key][region] = max(gaps[key].get(region,0),row["value"])
    return clips,gaps

def compare(matrix, cat):
    rows = trials(matrix/"matrix.log")
    full = [r for r in rows.values() if "FULL_BODY_DIAGNOSTIC_PENDING" in r]
    if len(rows) != 77 or len(full) != 14:
        raise ValueError("expected 77 matrix entries and 14 full matches")
    print("matrix/full",len(rows),len(full))
    for method in ("graph","SHAPE","TREE","NAME","FUSION"):
        ref = "FULL_BODY_DIAGNOSTIC_PENDING"
        print(method,"same/missed/extra",sum(len(r[ref]&r[method]) for r in full),
              sum(len(r[ref]-r[method]) for r in full),sum(len(r[method]-r[ref]) for r in full))
    _,gaps = peaks(matrix/"matrix_motion_quality.jsonl")
    for key, values in gaps.items():
        if key.startswith("dragon|ender_dragon"):
            print(key, [round(max(values["ef:"+str(i)] for i in group if "ef:"+str(i) in values),3)
                        for group in (range(1,4),range(4,7),range(20,23),range(23,26))])
    bosses = trials(cat/"cat.log")
    clips,gaps = peaks(cat/"cataclysm_motion_quality.jsonl")
    if len(bosses) != 3:
        raise ValueError("missing comparison")
    methods = ("B","C","graph","SHAPE","TREE","NAME","FUSION")
    for name, row in bosses.items():
        best = min(methods[2:], key=lambda method: max(gaps[name+"|"+method].values()))
        print(name, "gap-only winner", best, "B agreement", len(row["B"] & row[best]))
    for method in methods:
        result = []
        for name, r in bosses.items():
            key = name+"|"+method
            if len(clips[key]) != 9:
                raise ValueError(key)
            result.append((len(r["B"]&r[method]),round(max(gaps[key].values()),3)))
        print(method, result)

if __name__ == "__main__":
    compare(*map(pathlib.Path,sys.argv[1:]))
