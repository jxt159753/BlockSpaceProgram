"""Reduce /bsp588 dedicated-server logs and their sibling flight-computer/*.csv traces."""

import argparse
import csv
import re
from collections import Counter, defaultdict
from pathlib import Path


def traces(log):
    text = log.read_text(encoding="utf-8", errors="replace")
    root = log.parent.parent if log.parent.name == "logs" else log.parent
    if "BSP588 done restored" in text:
        text = "BSP588 started restored\n" + text
    for part in text.split("BSP588 started ")[1:]:
        mode = part.splitlines()[0].strip()
        if "BSP588 done " + mode not in part:
            raise ValueError(f"{log}: unfinished {mode}")
        saved = re.search(r"BSP588 saved flight-computer[\\/]([\w-]+\.csv)", part)
        rows = []
        if saved:
            with (root / "flight-computer" / saved[1]).open(encoding="utf-8") as source:
                rows = list(csv.DictReader(source))
        yield mode, part, rows


def computers(mode, part):
    for body in part.split("BSP588 connect ")[1:]:
        nbt = body.splitlines()[0]
        boot = re.search(r"lua boot .*?id=(\d+) sinceRebuild=(\d+) value=(\S+) (\d+) (\d+) (\w+)", body)
        resume = re.search(r"lua resume .*?sinceRebuild=(\d+) value=(\w+)", body)
        if not boot:
            raise ValueError(f"Missing boot: {nbt}")
        rebuilt = mode == "restored" or "ComputerId:" in nbt
        dimension = re.search(r"level=(\S+)", nbt)[1]
        event = "launch"
        if rebuilt:
            event = "handoff" if "orbital_space" in dimension else "stage"
            if mode == "restored":
                event = "reload"
        yield dict(kind="advanced" if "computer_advanced" in nbt else "normal", event=event,
                   dimension=dimension, computer_id=int(boot[1]),
                   id_restored=f"ComputerId:{boot[1]}," in nbt and boot[1] == boot[4] if rebuilt else "",
                   label_restored='Label:"bsp588"' in nbt if rebuilt else "", previous_boots=int(boot[5]),
                   mount=boot[3], read_only=boot[6], boot_ticks=int(boot[2]),
                   resume_ticks=int(resume[1]) if resume else "", resumed=resume[2] if resume else "")


def ascent(mode, part, rows, window):
    target = 10000 if mode == "low" else 20000
    end = rows[-1]
    h = next(i for i, row in enumerate(rows) if row["space"] == "true")
    if h < 20 or h + 20 >= len(rows):
        raise ValueError("Handoff window incomplete")
    for index in range(h - 20, h + 21):
        row = rows[index]
        window(dict(offset_ticks=index - h, space=row["space"], altitude_m=float(row["altitude"]),
                    pitch_deg=float(row["pitch"]), throttle_pct=100 * float(row["throttle"])))

    def changes(key, scale):
        values = [float(row[key]) * scale for row in rows[h-20:h+21]]
        return (values[20] - values[19], max(abs(y - x) for x, y in zip(values, values[1:])),
                values[-1] - values[0])

    pitch, pitch_peak, pitch_net = changes("pitch", 1)
    throttle, throttle_peak, throttle_net = changes("throttle", 100)
    times = Counter("burn" if row["phase"] == "circularize" and float(row["throttle"]) > 0
                    else row["phase"] for row in rows[:-1] if row["phase"] != "idle")
    tasks = re.findall(r"#\d+(?: \(unloaded\))?\s+\|\s+([\d.]+)ms\s+\|\s+([\d.]+)ms", part)
    cost = dict(ticks=len(rows), java_ms=sum(int(row["nanos"]) for row in rows) / 1e6)
    if "integrationNanos" in end:
        cost["integration_ms"] = sum(int(row["integrationNanos"]) for row in rows) / 1e6
    if tasks:
        cost.update(computer_ms=sum(float(a) for a, _ in tasks), server_tasks_ms=sum(float(b) for _, b in tasks))
        cost["total_ms_per_tick"] = sum(v for k, v in cost.items() if k.endswith("_ms")) / len(rows)
    return dict(result=re.search(r"lua end .*?value=(\w+)", part)[1],
                target_m=target, ap_m=float(end["ap"]), pe_m=float(end["pe"]),
                ap_error_m=float(end["ap"]) - target, pe_error_m=float(end["pe"]) - target,
                inclination_error_deg=float(end["inclination"]), delta_v_m_s=float(end["deltaV"]),
                max_q_kpa=max(float(row["pressure"]) for row in rows) / 1000,
                duration_s=times.total() / 20, rise_s=times["rise"] / 20, turn_s=times["turn"] / 20,
                coast_s=times["coast"] / 20, circularize_wait_s=times["circularize"] / 20,
                burn_s=times["burn"] / 20, hold_s=times["hold"] / 20,
                pitch_step_deg=pitch, peak_step_deg=pitch_peak, net_deg=pitch_net,
                throttle_step_pp=throttle, peak_step_pp=throttle_peak, net_pp=throttle_net, **cost)


def staging(part, rows):
    ready = next(row for row in rows if int(row["ready"]) >= 0)
    changes = re.findall(r"STAGE_CHANGED tick=(\d+) stage=(\d+) fuel=([\d.]+) fragments=\[(.*?)\]", part)
    burnout = re.search(r"FUEL_DEPLETED tick=(\d+) stage=0", part)
    tick, _, remaining, fragments = changes[0]
    return dict(result=re.search(r"lua end .*?value=(\w+)", part)[1],
                ready_tick=int(ready["tick"]), no_thrust_tick=int(burnout[1]) if burnout else "",
                separation_tick=int(tick), delay_s=(int(tick) - int(ready["tick"])) / 20,
                detached=len(fragments.split(", ")) if fragments else 0, remaining_kg=float(remaining),
                changes=len(changes), final_stage=int(rows[-1]["stage"]),
                empty_ticks=sum(float(row["fuel"]) <= 0 for row in rows))


def docking(part, rows):
    def first(phase):
        return next(row for row in rows if row["phase"] == phase)

    result = re.search(r"BSP588 docked ticks=(\d+) lastGap=(\S+) fuel=(\S+)", part)
    bypass = [float(row["distance"]) for row in rows if row["phase"] in ("detour", "standby")]
    return dict(merged=bool(result), initial_m=float(rows[0]["distance"]), speed_m_s=float(rows[0]["speed"]),
                align_s=int(first("align")["step"]) / 20, settled_speed_m_s=float(first("align")["speed"]),
                settled_distance_m=float(first("align")["distance"]), radius_m=float(rows[0]["radius"]),
                bypass_min_m=min(bypass, default=""), capture_gap_m=float(first("capture")["gap"]),
                min_gap_m=min(float(row["gap"]) for row in rows),
                min_centers_m=min(float(row["distance"]) for row in rows),
                duration_s=int(result[1]) / 20 if result else len(rows) / 20,
                fuel_kg=float(result[3]) if result else float(rows[-1]["rcsFuel"]))


def analyze(logs, output):
    tables = defaultdict(list)
    count = Counter()
    for log in logs:
        for mode, part, rows in traces(log):
            if "Launch rejected:" in part and "BSP588 connect " not in part:
                reason = re.search(r"Launch rejected: (\w+)", part)[1]
                tables["rejected"].append(dict(profile=mode, completed_before=count[mode], launch_result=reason))
                continue
            count[mode] += 1

            def add(table, values):
                tables[table].append(dict(profile=mode, run=count[mode], **values))

            for data in computers(mode, part):
                add("computer", data)
            if mode == "latency":
                for n, loops, ticks in re.findall(r"lua latency .*?value=(\d+) (\d+) (\d+)", part):
                    add("latency", dict(calls=int(n), loops=int(loops), ticks=int(ticks), hz=int(loops)*20/int(ticks)))
            elif mode in ("low", "high"):
                add("ascent", ascent(mode, part, rows, lambda sample: add("handoff", sample)))
            elif mode in ("serial", "parallel"):
                add("staging", staging(part, rows))
            elif mode in ("front", "side", "rear"):
                add("docking", docking(part, rows))

    output.mkdir(parents=True, exist_ok=True)
    for name, table in tables.items():
        keys = dict.fromkeys(key for row in table for key in row)
        with (output / f"{name}.csv").open("w", newline="", encoding="utf-8") as dest:
            writer = csv.DictWriter(dest, keys, lineterminator="\n")
            writer.writeheader()
            for row in table:
                writer.writerow({k: round(v, 8) if isinstance(v, float) else v for k, v in row.items()})
        print(name, len(table))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("logs", nargs="+", type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    analyze(args.logs, args.output)
