"""Compare fixed material contacts by clip subset and affected child region."""
from collections import defaultdict
from pathlib import Path
import sys


def report(path):
    raw = path.read_bytes()
    rows = defaultdict(dict)
    losses = defaultdict(lambda: defaultdict(list))
    for line in raw.decode("utf-16" if raw.startswith(b"\xff\xfe") else "utf-8-sig").splitlines():
        if line.startswith("LOSS "):
            _, boss, child, _, _, delta, clip = line.split(maxsplit=6)
            losses[boss][child].append(float(delta))
        if line.startswith("FIXED "):
            _, boss, n, missing, down, up, old, new, inc, clip = line.split(maxsplit=9)
            if int(missing) or clip in rows[boss]:
                raise ValueError(line)
            rows[boss][clip] = int(n), int(down), int(up), float(old), float(new), float(inc)
    if len(rows) != 3:
        raise ValueError("incomplete trial")
    for boss, clips in rows.items():
        if sum(map(len, losses[boss].values())) != sum(row[2] for row in clips.values()):
            raise ValueError("incomplete region detail")
        for prefix, expected in [("EXECUTION ", 6), ("", 9)]:
            subset = [row for name, row in clips.items() if name.startswith(prefix)]
            if len(subset) != expected:
                raise ValueError("unexpected clip split")
            n, down, up, old, new, inc = zip(*subset)
            print(path.stem, boss, expected, sum(n), sum(down), sum(up), max(old), max(new), max(inc))
        for child, values in sorted(losses[boss].items(), key=lambda item: -max(item[1])):
            print(child, len(values), max(values))


if __name__ == "__main__":
    for arg in sys.argv[1:]:
        report(Path(arg))
