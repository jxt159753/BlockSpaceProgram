#!/usr/bin/env python3
"""Plot one ascent capture and list its >50 ms intervals with matching JFR stacks."""

import argparse
import bisect
import collections
import csv
import json
import math
import statistics
import subprocess
from pathlib import Path


SAMPLE_EVENTS = {"jdk.ExecutionSample", "jdk.NativeMethodSample"}


def load_csv(path):
    with path.open(newline="", encoding="utf-8") as source:
        rows = list(csv.DictReader(source))
    for row in rows:
        row["start_ns"] = int(row["start_ns"])
        row["end_ns"] = int(row["end_ns"])
        row["duration_ms"] = (row["end_ns"] - row["start_ns"]) / 1e6
    return rows


def load_jfr(path, java, properties, start_ns, end_ns):
    extractor = Path(__file__).with_name("JfrSamples.java")
    output = subprocess.check_output([java, str(extractor), str(path), properties["label"], str(start_ns),
                                      str(end_ns), properties["render_thread_id"], properties["server_thread_id"]],
                                     text=True)
    samples = collections.defaultdict(list)
    spans = collections.defaultdict(list)
    terrain = []
    for event in csv.DictReader(output.splitlines()):
        start = int(event["start_ns"])
        thread = event["thread"]
        if event["kind"] == "bsp.AscentTerrainReset":
            terrain.append(event)
        elif event["kind"] in SAMPLE_EVENTS:
            if event["top_method"]:
                samples[thread].append((start, event["top_method"], event["bsp_method"]))
        else:
            spans[thread or None].append((start, int(event["end_ns"]), event["kind"], event["top_method"]))
    return samples, spans, terrain


def write_terrain(output, events, frames):
    fields = ["start_ns", "end_ns", "duration_ms", "handoff_frame", "operation", "dimension", "sections", "allocated_bytes"]
    frame_starts = [row["start_ns"] for row in frames]
    with output.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=fields)
        writer.writeheader()
        for event in sorted(events, key=lambda item: int(item["start_ns"])):
            start, end = int(event["start_ns"]), int(event["end_ns"])
            index = bisect.bisect_right(frame_starts, start) - 1
            frame = frames[index] if index >= 0 and end <= frames[index]["end_ns"] else None
            row = {key: event[key] for key in ("start_ns", "end_ns", "operation", "dimension", "sections", "allocated_bytes")}
            row["duration_ms"] = (end - start) / 1e6
            row["handoff_frame"] = frame["handoff"] if frame else ""
            writer.writerow(row)


def list_hitches(output, frames, ticks, sample_index, spans):
    columns = ["stream", "start_ns", "end_ns", "duration_ms", "handoff", "dimension", "altitude_m",
               "speed_m_s", "dynamic_pressure_pa", "stage", "new_client_chunks", "new_server_chunks",
               "samples", "sampled_methods", "sampled_bsp_methods", "overlapping_events"]
    tick_ends = [tick["end_ns"] for tick in ticks]
    with output.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=columns)
        writer.writeheader()
        for stream, thread, rows in (("frame", "Render thread", frames), ("tick", "Server thread", ticks)):
            samples = sorted(sample_index.get(thread, []))
            sample_times = [sample[0] for sample in samples]
            pauses = spans.get(thread, []) + spans.get(None, [])
            for row in rows:
                if row["duration_ms"] <= 50:
                    continue
                start, end = row["start_ns"], row["end_ns"]
                matching = samples[bisect.bisect_left(sample_times, start):bisect.bisect_left(sample_times, end)]
                top = collections.Counter(sample[1] for sample in matching)
                bsp = collections.Counter(sample[2] for sample in matching if sample[2])
                overlapping = collections.Counter(
                    event + (f" {method}" if method else "")
                    for first, last, event, method in pauses if first < end and start <= last)
                tick_index = bisect.bisect_right(tick_ends, end) - 1
                state = row if stream == "tick" else ticks[tick_index] if tick_index >= 0 else {}
                entry = {key: state.get(key, "") for key in (
                    "dimension", "altitude_m", "speed_m_s", "dynamic_pressure_pa", "stage")}
                entry.update({key: row[key] for key in ("start_ns", "end_ns", "duration_ms", "handoff")})
                entry.update(
                    stream=stream, samples=len(matching), sampled_methods=format_counts(top),
                    sampled_bsp_methods=format_counts(bsp), overlapping_events=format_counts(overlapping),
                    new_client_chunks=row.get("new_client_chunks", ""),
                    new_server_chunks=row.get("new_server_chunks", ""))
                writer.writerow(entry)


def format_counts(counter):
    return " | ".join(f"{method} ({count})" for method, count in counter.most_common())


def summarize(rows):
    durations = sorted(row["duration_ms"] for row in rows)
    hitches = [row for row in rows if row["duration_ms"] > 50]
    transitions = [row["duration_ms"] for row in rows if row["handoff"] == "true"]
    other = [row["duration_ms"] for row in rows if row["handoff"] != "true"]
    gaps = [(current["start_ns"] - previous["start_ns"]) / 1e9 for previous, current in zip(hitches, hitches[1:])]
    return {
        "count": len(rows),
        "median_ms": statistics.median(durations) if durations else None,
        "p95_ms": durations[math.ceil(0.95 * len(durations)) - 1] if durations else None,
        "over_50_ms": len(hitches),
        "over_50_ms_duration_ms": sum(row["duration_ms"] for row in hitches),
        "non_handoff_over_50_ms": sum(value > 50 for value in other),
        "non_handoff_max_ms": max(other, default=None),
        "handoff_ms": transitions,
        "consecutive_hitch_gaps_0_9_to_1_1_s": sum(0.9 <= gap <= 1.1 for gap in gaps),
    }


def draw(output, label, frames, ticks):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from matplotlib.ticker import ScalarFormatter

    figure, (frame_axis, tick_axis, altitude_axis) = plt.subplots(3, 1, sharex=True, figsize=(12, 8))
    for axis, rows, name, color in (
            (frame_axis, frames, "Frame time (ms)", "#1b67aa"),
            (tick_axis, ticks, "Integrated tick (ms)", "#15734e")):
        seconds = [row["end_ns"] / 1e9 for row in rows]
        elapsed = [row["duration_ms"] for row in rows]
        axis.plot(seconds, elapsed, color=color, lw=0.65)
        axis.axhline(50, color="#937323", lw=0.8, ls="--")
        axis.axhline(150, color="#a53643", lw=0.8, ls=":")
        axis.set_ylabel(name)
        axis.set_yscale("symlog", linthresh=50)
        highest = max(150, max(elapsed, default=0))
        ticks_ms = [value for value in (0, 25, 50, 100, 150, 300, 600, 1200, 2400, 4800, 9600) if value <= highest]
        axis.set_yticks(ticks_ms)
        axis.yaxis.set_major_formatter(ScalarFormatter())
        axis.set_ylim(0, highest * 1.1)
        axis.grid(axis="y", alpha=0.2)

    time = [tick["end_ns"] / 1e9 for tick in ticks]
    altitude_axis.plot(time, [float(tick["altitude_m"]) for tick in ticks], color="#425079", label="Altitude")
    altitude_axis.set_ylabel("Altitude (m)", color="#425079")
    pressure_axis = altitude_axis.twinx()
    pressure_axis.plot(time, [float(tick["dynamic_pressure_pa"]) for tick in ticks], color="#bd6842", alpha=0.8)
    pressure_axis.set_ylabel("Dynamic pressure (Pa)", color="#bd6842")
    altitude_axis.set_xlabel("Time since capture start (s)")
    for previous, tick in zip(ticks, ticks[1:]):
        changed_stage = tick["stage"] != previous["stage"] and int(tick["stage"]) >= 0
        if tick["handoff"] == "true" or changed_stage:
            color = "#a53643" if tick["handoff"] == "true" else "#735c91"
            for axis in (frame_axis, tick_axis, altitude_axis):
                axis.axvline(tick["end_ns"] / 1e9, color=color, lw=0.8, alpha=0.65)
    figure.suptitle(label)
    figure.tight_layout()
    figure.savefig(output, dpi=150)
    plt.close(figure)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("capture", type=Path)
    parser.add_argument("--jfr", required=True, type=Path)
    parser.add_argument("--java", default="java", help="Java 21 executable used to read the recording")
    args = parser.parse_args()
    if not args.jfr.is_file():
        parser.error(f"JFR file missing: {args.jfr}")
    properties = dict(line.split("=", 1) for line in (args.capture / "capture.properties").read_text().splitlines())
    if int(properties["dropped_frames"]) or int(properties["dropped_ticks"]):
        parser.error("Capture overflowed. Shorten the capture before comparing budgets.")
    frames = load_csv(args.capture / "frames.csv")
    ticks = load_csv(args.capture / "ticks.csv")
    streams = [rows for rows in (frames, ticks) if rows]
    if not streams:
        parser.error("Capture contains no complete frame or integrated-server tick.")
    label = properties["label"]
    first_ns = min(rows[0]["start_ns"] for rows in streams)
    last_ns = max(rows[-1]["end_ns"] for rows in streams)
    samples, spans, terrain = load_jfr(args.jfr, args.java, properties, first_ns, last_ns)
    list_hitches(args.capture / "hitches.csv", frames, ticks, samples, spans)
    write_terrain(args.capture / "terrain.csv", terrain, frames)
    draw(args.capture / "timeline.png", label, frames, ticks)
    altitudes = [float(tick["altitude_m"]) for tick in ticks]
    hitches = {"frames": summarize(frames), "ticks": summarize(ticks),
               "highest_altitude_m": max((value for value in altitudes if math.isfinite(value)), default=None)}
    pressure = [float(tick["dynamic_pressure_pa"]) for tick in ticks]
    hitches["peak_dynamic_pressure_pa"] = max((value for value in pressure if math.isfinite(value)), default=None)
    handoff = next((tick for tick in ticks if tick["handoff"] == "true"), None)
    if handoff:
        hitches["before_handoff"] = {
            stream: summarize([row for row in rows if row["start_ns"] < handoff["start_ns"] and row["handoff"] == "false"])
            for stream, rows in (("frames", frames), ("ticks", ticks))
        }
    summary = json.dumps(hitches, indent=2) + "\n"
    (args.capture / "summary.json").write_text(summary, encoding="utf-8")
    print(summary, end="")


if __name__ == "__main__":
    main()
