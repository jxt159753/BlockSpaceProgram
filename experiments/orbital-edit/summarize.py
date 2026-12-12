"""Summarize the uncompressed layout sizes and nearest-rank p95 from bsp_edit_probe bench."""
import json
import math
import re
from pathlib import Path
from statistics import median
from sys import argv

SAMPLE = re.compile(
    r"Edit probe (\w+) blocks=(\d+) layout=(\d+) delta=(\d+) wallNs=(\[[^\]]+\]) cpuNs=(\[[^\]]+\])"
)


def timings(raw):
    values = sorted(n / 1e6 for n in json.loads(raw))
    assert len(values) == 24 and values[0] > 0
    return f"{median(values):.3f} / {values[math.ceil(0.95 * len(values)) - 1]:.3f}"


def report(path):
    print(f"## {path.name}")
    print("| Trial | Cells | Layout B | Delta B | Wall median / p95 ms | CPU median / p95 ms |")
    print("| --- | ---: | ---: | ---: | ---: | ---: |")
    found = set()
    for row in path.read_text(encoding="utf-8", errors="replace").splitlines():
        match = SAMPLE.search(row)
        if not match:
            continue
        task, cells, layout, delta, wall, cpu = match.groups()
        found.add(task)
        print(f"| {task} | {cells} | {layout} | {delta} | {timings(wall)} | {timings(cpu)} |")
    if found != {"place", "remove", "batch20"}:
        raise ValueError(f"Incomplete benchmark in {path}")


if __name__ == "__main__":
    for argument in argv[1:] or ["runs/orbitalEdit/logs/latest.log"]:
        report(Path(argument))
