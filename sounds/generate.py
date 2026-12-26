"""Edit the original mono recordings in source/ and encode the game's Vorbis assets."""

from array import array
import math
from pathlib import Path
import subprocess
import sys


RATE = 32_000
ROOT = Path(__file__).resolve().parent
OUTPUT = ROOT.parent / "src/main/resources/assets/blockspaceprogram/sounds/ship"
PCM = "f32le" if sys.byteorder == "little" else "f32be"


def clip(source, start, end, low, high, speed=1):
    """Cut in source seconds, change playback rate, then remove rumble and sharp highs."""
    filters = f"asetrate={round(RATE * speed)},aresample={RATE},highpass=f={low},lowpass=f={high}"
    data = subprocess.check_output([
        "ffmpeg", "-v", "error", "-ss", str(start), "-to", str(end), "-i", ROOT / "source" / f"{source}.flac",
        "-af", filters, "-ac", "1", "-f", PCM, "-",
    ])
    return array("f", data)


def level(samples, db, *, rms=False):
    amplitude = (math.sqrt(sum(x * x for x in samples) / len(samples)) if rms else max(map(abs, samples)))
    gain = 10 ** (db / 20) / amplitude
    return [x * gain for x in samples]


def layer(main, detail, delay=0, fade=0):
    start = round(delay * RATE)
    end = min(len(main), start + len(detail))
    for i in range(start, end):
        gain = min(1, (end - 1 - i) / (fade * RATE)) if fade else 1
        main[i] += detail[i - start] * gain
    return main


def write(name, samples):
    path = OUTPUT / f"{name}.ogg"
    path.parent.mkdir(parents=True, exist_ok=True)
    peak = max(map(abs, samples))
    if not 0 < peak < 0.9:
        raise ValueError(f"{name} peak {peak}")
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", "-f", PCM, "-ar", str(RATE), "-ac", "1", "-i", "-",
        "-c:a", "libvorbis", "-q:a", "5", "-bitexact", path,
    ], input=array("f", samples).tobytes(), check=True)
    print(f"{name:24} {len(samples) / RATE:5.2f} s  {20 * math.log10(peak):5.1f} dBFS")


def loop(name, samples, db, overlap=0.55):
    # Crossfade the tail into the head, then wrap at a continuous part of the source.
    n = round(overlap * RATE)
    if len(samples) <= 2 * n:
        raise ValueError(f"Insufficient overlap for {name}")
    body = list(samples[n:])
    for i in range(n):
        angle = math.pi * i / (2 * (n - 1))
        body[i - n] = body[i - n] * math.cos(angle) + samples[i] * math.sin(angle)
    write(name, level(body, db, rms=True))


def shot(name, samples, peak, attack=0.005, tail=0.08):
    for i in range(len(samples)):
        gain = min(1, i / (attack * RATE), (len(samples) - 1 - i) / (tail * RATE))
        samples[i] *= math.sin(gain * math.pi / 2) ** 2
    write(name, level(samples, peak))


def generate():
    # Long layers are balanced by RMS. Transient layers use peak levels.
    loop("joint/motor", clip("servo", 0.55, 6.7, 80, 2400), -24)
    shot("joint/stop", clip("servo", 7.185, 7.54, 100, 3900, 0.90), -9)
    loop("engine/chemical", clip("rocket", 3.6, 9.8, 38, 3700), -19, 0.9)
    electric = level(clip("ion", 2.35, 7.9, 90, 3400), -23, rms=True)
    layer(electric, level(clip("gas", 1, 5.6, 350, 2450, 0.72), -38, rms=True))
    loop("engine/electric", electric, -23)
    shot("engine/ignite", clip("rocket", 1.01, 1.69, 45, 3500), -5, tail=0.40)
    jets = level(clip("gas", 0.5, 3.55, 180, 2550, 0.68), -30, rms=True)
    layer(jets, level(clip("pack", 1, 6, 270, 3000), -27, rms=True))
    loop("rcs", jets, -27)
    air = level(clip("wind", 2.1, 9.75, 50, 3100), -20, rms=True)
    layer(air, level(clip("pack", 0.25, 6.48, 270, 1850, 0.78), -36, rms=True))
    loop("reentry", air, -20, 0.85)
    pack = level(clip("pack", 0.4, 6.1, 140, 1800), -23, rms=True)
    layer(pack, level(clip("ion", 0.75, 7.95, 95, 1300, 1.16), -26, rms=True))
    loop("jetpack", pack, -24)

    release = level(clip("latches", 4.91, 5.62, 65, 4800, 0.84), -6)
    layer(release, level(clip("rocket", 0.095, 0.61, 55, 2200), -9))
    shot("stage_separate", release, -5)
    dock = level(clip("latches", 2.24, 3.08, 65, 4100, 0.78), -6)
    layer(dock, level(clip("hatch", 0.69, 1.25, 60, 720, 0.72), -10))
    shot("dock", dock, -5)
    shot("parachute_open", clip("cloth", 0.21, 1.72, 45, 5500), -5, tail=0.25)
    shot("explosion", clip("blast", 0.04, 2.58, 34, 4400), -4, tail=0.45)

    # The sliding seal and the latch sit near opposite ends of the opening and closing strokes.
    opening = level(clip("hatch", 0.68, 1.28, 85, 3900), -6)
    layer(opening, level(clip("gas", 0.1, 0.48, 190, 2000, 0.8), -23), 0.08, fade=0.30)
    shot("iris_hatch/open", opening, -7, tail=0.25)
    closing = level(clip("hatch", 2.09, 2.69, 75, 3900), -6)
    layer(closing, level(clip("gas", 0.12, 0.43, 160, 1850, 0.79), -24), fade=0.24)
    shot("iris_hatch/close", closing, -7)

    for name, start, end, speed, motor in [
        ("deploy", 0.10, 2.80, 0.9, 0.7),
        ("retract", 4.0, 6.88, 0.96, 3.9),
    ]:
        panel = level(clip("panel", start, end, 90, 3900, speed), -9)
        layer(panel, level(clip("servo", motor, motor + 3, 135, 2000), -28, rms=True), fade=0.35)
        shot(f"solar_panel/{name}", panel, -9, attack=0.14, tail=0.16)
    snap = level(clip("fracture", 0.15, 0.62, 120, 5600, 0.81), -6)
    layer(snap, level(clip("latches", 0.14, 0.49, 80, 2800, 0.68), -9))
    shot("solar_panel/break", snap, -7)


if __name__ == "__main__":
    generate()
