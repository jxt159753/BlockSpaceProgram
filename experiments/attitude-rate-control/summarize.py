"""Summarize the Sable trial trace. Times use Minecraft game ticks (20 Hz)."""

import argparse
import csv
from itertools import groupby
from pathlib import Path
from statistics import median


def read_trace(path):
    with path.open(newline="", encoding="utf-8") as stream:
        for row in csv.DictReader(stream):
            case = row.pop("ship"), row.pop("mode"), row.pop("maneuver")
            rebuilt = row.pop("rcs_rebuilt") == "true"
            yield case, {**{key: float(value) for key, value in row.items()}, "rcs_rebuilt": rebuilt}


def crossings(samples):
    """One extremum for each excursion on the other side of the setpoint."""
    arcs = groupby(samples, key=lambda row: row["pitch"] >= 0)
    next(arcs)
    peaks = (max(arc, key=lambda row: abs(row["pitch"]))["pitch"] for _, arc in arcs)
    return [round(peak, 3) for peak in peaks if abs(peak) >= 0.1]


def recovery(samples):
    outside = [row["tick"] for row in samples if abs(row["pitch"]) > 1]
    stable = (outside[-1] + 1) / 20 if outside else 0
    if stable > samples[-1]["tick"] / 20:
        stable = "outside at end"
    else:
        stable = f"{stable:.2f}s"
    overrun = max(0, -min(row["pitch"] for row in samples))
    return f"alpha={samples[0]['alpha']:.5f} stable_1deg={stable} overshoot={overrun:.3f}deg peaks={crossings(samples)}"


def steering(release, after):
    end = after[-1]
    stopped = next((row["tick"] / 20 for row in after[1:] if row["rate"] <= 0.001), float("nan"))
    extra = max(row["release_angle"] for row in after)
    pitch = max(abs(row["pitch"] - release["pitch"]) for row in after)
    yaw = max(abs(row["yaw"] - release["yaw"]) for row in after)
    return (f"alpha={release['alpha']:.5f} rcs={release['rcs_brake_torque']:.1f}Nm "
            f"released={release['pitch']:.2f}deg extra={extra:.3f}deg pitch={pitch:.3f}deg yaw={yaw:.3f}deg "
            f"end_pitch={end['pitch']:.2f}deg stop={stopped:.2f}s")


def ascent(samples, release, after):
    peak = max(samples, key=lambda row: row["pressure"])
    tail = [row["pitch"] for row in after[-100:]]
    return (f"q_max={peak['pressure']:.0f}Pa q_at_hold={release['pressure']:.0f}Pa "
            f"Y={release['altitude']:.0f}m vy={release['vertical_speed']:.1f}m/s "
            f"pitch_peaks={crossings(after)} pitch_last_5s={min(tail):.3f}..{max(tail):.3f}deg "
            f"end_vy={after[-1]['vertical_speed']:.1f}m/s")


def summarize(path):
    cached_cost = []
    rebuild_cost = []
    for case, group in groupby(read_trace(path), key=lambda item: item[0]):
        samples = [row for _, row in group]
        if case[2] == "RECOVER":
            summary = recovery(samples)
        else:
            after = [row for row in samples if row["release_tick"] >= 0]
            if not after:
                raise ValueError(f"Missing release in {case}")
            release = after[0]
            summary = ascent(samples, release, after) if case[2] == "ASCENT" else steering(release, after)
        print("/".join(case), f"mass={samples[0]['mass']:.0f}kg", summary)
        for row in samples:
            cost = row["rcs_nanos"] / 1000
            if cost:
                (rebuild_cost if row["rcs_rebuilt"] else cached_cost).append(cost)
    if cached_cost:
        ordered = sorted(cached_cost)
        print(f"RCS cached ticks={len(ordered)} median={median(ordered):.2f}us p95={ordered[int(len(ordered)*0.95)]:.2f}us")
        print(f"RCS rebuilds={len(rebuild_cost)} costs_us={[round(cost, 2) for cost in rebuild_cost]}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trace", type=Path)
    summarize(parser.parse_args().trace)
