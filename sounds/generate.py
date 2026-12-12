"""Generate the original ship sounds with Python 3 and FFmpeg (libvorbis)."""

import io
import math
from pathlib import Path
import random
import struct
import subprocess
import wave


RATE = 32_000
OUTPUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/blockspaceprogram/sounds/ship"


def lowpass(samples, cutoff):
    decay = math.exp(-math.tau * cutoff / RATE)
    previous = 0
    # Warm up with one full period so the filter also wraps across the loop seam.
    for sample in samples:
        previous = decay * previous + (1 - decay) * sample
    filtered = []
    for sample in samples:
        previous = decay * previous + (1 - decay) * sample
        filtered.append(previous)
    return filtered


def noise_band(samples, low, high):
    high_cut = lowpass(lowpass(samples, high), high)
    low_cut = lowpass(lowpass(high_cut, low), low)
    band = [top - bottom for top, bottom in zip(high_cut, low_cut)]
    rms = math.sqrt(sum(sample * sample for sample in band) / len(band))
    return [sample / rms for sample in band]


def sine(frequency, time, phase=0):
    return math.sin(math.tau * frequency * time + phase)


def attack(time, duration):
    return min(time / duration, 1)


def strike(time, decay):
    return attack(max(0, time), 0.004) * math.exp(-decay * max(0, time))


def chemical(t, bass, fire, crackle):
    pulse = 0.87 + 0.09 * sine(4.5, t) + 0.04 * sine(13.25, t, 0.5)
    return pulse * (0.50 * bass + 0.30 * fire + 0.13 * crackle) + 0.12 * sine(57, t)


def electric(t, air, hiss):
    pulse = 0.84 + 0.12 * sine(6, t) + 0.04 * sine(17, t)
    tone = 0.28 * sine(233, t, 0.3 * sine(13, t)) + 0.16 * sine(466, t) + 0.05 * sine(694, t)
    return pulse * (tone + 0.21 * air + 0.09 * hiss)


def rcs(t, air, hiss):
    return (0.90 + 0.07 * sine(8.5, t) + 0.03 * sine(16, t)) * (0.20 * air + 0.55 * hiss)


def reentry(t, buffeting, wind, edge):
    gust = 0.83 + 0.11 * sine(3.25, t) + 0.06 * sine(7.5, t)
    return gust * (0.43 * buffeting + 0.40 * wind) + 0.14 * edge


def ignition(t, bass, gas, spark):
    flame = attack(t, 0.07) * math.exp(-6.6 * t)
    starter = strike(t - 0.015, 46)
    return flame * (0.58 * bass + 0.54 * gas + 0.14 * sine(86, t)) + 0.48 * starter * spark


def separation(t, bass, crack):
    pop = strike(t, 29) * (0.52 * bass + 0.43 * crack + 0.26 * sine(118, t))
    release = strike(t - 0.065, 17) * (0.36 * bass + 0.20 * sine(347, t) + 0.10 * sine(691, t))
    return pop + release


def parachute(t, cloth, snap):
    flap = attack(t, 0.12) * math.exp(-5.4 * t) * (0.77 + 0.23 * sine(15, t))
    line = strike(t - 0.11, 30) + 0.6 * strike(t - 0.23, 29)
    return 0.64 * flap * cloth + 0.30 * line * snap


def dock(t, impact, metal):
    clank = strike(t, 19) * (0.50 * impact + 0.32 * sine(325, t) + 0.14 * sine(887, t))
    lock = strike(t - 0.091, 24) * (0.26 * metal + 0.26 * sine(463, t) + 0.15 * sine(1201, t))
    return clank + lock


def solar_motor(t, gear, latch, retracting):
    rate = 188 - 38 * t if retracting else 126 + 45 * t
    motor = attack(t, 0.10) * min(1, max(0, (2.8 - t) / 0.23))
    rattle = 0.61 + 0.22 * sine(19, t) + 0.13 * sine(33, t)
    start = strike(t, 23) * (0.32 * latch + 0.26 * sine(589, t))
    stop = strike(t - 2.87, 24) * (0.46 * latch + 0.24 * sine(411, t))
    return start + motor * (0.32 * gear * rattle + 0.21 * sine(rate, t) + 0.10 * sine(rate * 2, t)) + stop


def solar_break(t, metal, glass):
    hinge = strike(t, 32) * (0.55 * metal + 0.33 * sine(224, t) + 0.19 * sine(784, t))
    scatter = sum(strike(t - delay, 21) for delay in (0.024, 0.076, 0.13))
    return hinge + scatter * (0.27 * glass + 0.12 * sine(1717, t))


def joint_motor(t, gears, whine):
    teeth = 0.68 + 0.23 * sine(28, t) + 0.09 * sine(56, t)
    return teeth * (0.19 * gears + 0.12 * whine) + 0.18 * sine(233, t, 0.1 * sine(3, t)) + 0.07 * sine(466, t)


def joint_stop(t, brake, catch):
    return strike(t, 23) * (0.40 * brake + 0.23 * sine(242 - 220 * t, t)) + strike(t - 0.063, 35) * (0.48 * catch + 0.16 * sine(710, t))


def jetpack(t, gas, hiss):
    valve = 0.92 + 0.06 * sine(4, t) + 0.02 * sine(11, t)
    return valve * (0.28 * gas + 0.37 * hiss + 0.1 * sine(418, t, 0.12 * sine(6, t)))


def hatch(t, gear, metal, closing):
    tone = 385 - 212 * t if closing else 205 + 140 * t
    motor = attack(t, 0.018) * attack(max(0, 0.47 - t), 0.11)
    ratchet = 0.6 + 0.4 * sine(36 - 26 * t, t)
    latch = strike(t, 35) + strike(t - 0.445, 30) * (1.3 if closing else 0.75)
    return motor * (0.25 * sine(tone, t) + 0.34 * ratchet * gear) + latch * (0.53 * metal + 0.4 * sine(155, t))


def explosion(t, bass, blast, crackle):
    shock = strike(t, 23) * (0.47 * blast + 0.38 * crackle)
    tail = attack(t, 0.025) * math.exp(-3.8 * t)
    rumble = 0.66 * bass + 0.23 * blast + 0.20 * sine(63, t, 1.8 * math.exp(-6 * t))
    return shock + tail * rumble


def generate(path, seconds, seed, bands, blend, loop, peak):
    count = round(seconds * RATE)
    rng = random.Random(seed)
    white = [rng.uniform(-1, 1) for _ in range(count)]
    layers = [noise_band(white, low, high) for low, high in bands]
    signal = [math.tanh(blend(index / RATE, *parts)) for index, parts in enumerate(zip(*layers))]
    if not loop:
        fade = round(0.035 * RATE)
        for index in range(fade):
            signal[-1 - index] *= index / fade
    scale = peak * 32767 / max(abs(sample) for sample in signal)
    pcm = struct.pack(f"<{count}h", *(round(sample * scale) for sample in signal))
    wav = io.BytesIO()
    with wave.open(wav, "wb") as audio:
        audio.setparams((1, 2, RATE, count, "NONE", "not compressed"))
        audio.writeframes(pcm)
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-f", "wav", "-i", "pipe:0", "-map_metadata", "-1",
         "-c:a", "libvorbis", "-q:a", "5", "-fflags", "+bitexact", str(path)],
        input=wav.getvalue(), check=True,
    )


def main():
    clips = [
        ("engine/chemical", 4.0, 18601, [(18, 130), (115, 740), (580, 2850)], chemical, True, 0.91),
        ("engine/electric", 3.0, 18602, [(150, 1040), (780, 4700)], electric, True, 0.72),
        ("engine/ignite", 0.59, 18603, [(24, 220), (180, 970), (1200, 5200)], ignition, False, 0.88),
        ("rcs", 2.0, 18604, [(180, 1150), (790, 5700)], rcs, True, 0.72),
        ("reentry", 4.0, 18605, [(23, 140), (110, 1100), (780, 4100)], reentry, True, 0.82),
        ("stage_separate", 0.48, 18606, [(40, 390), (570, 5000)], separation, False, 0.88),
        ("parachute_open", 0.82, 18607, [(180, 2100), (880, 4800)], parachute, False, 0.79),
        ("dock", 0.59, 18608, [(55, 440), (400, 3500)], dock, False, 0.80),
        ("solar_panel/deploy", 3.08, 46901, [(76, 1100), (570, 3900)],
         lambda t, gear, latch: solar_motor(t, gear, latch, False), False, 0.63),
        ("solar_panel/retract", 3.08, 46902, [(76, 1100), (570, 3900)],
         lambda t, gear, latch: solar_motor(t, gear, latch, True), False, 0.63),
        ("solar_panel/break", 0.44, 46903, [(120, 2100), (1300, 7800)], solar_break, False, 0.81),
        ("joint/motor", 2.0, 49001, [(90, 680), (700, 1750)], joint_motor, True, 0.53),
        ("joint/stop", 0.38, 49002, [(90, 680), (620, 3600)], joint_stop, False, 0.77),
        ("jetpack", 2.0, 52701, [(300, 1750), (1450, 5250)], jetpack, True, 0.6),
        ("iris_hatch/open", 0.59, 53101, [(170, 1700), (730, 4800)],
         lambda t, gear, metal: hatch(t, gear, metal, False), False, 0.73),
        ("iris_hatch/close", 0.59, 53102, [(170, 1500), (730, 4800)],
         lambda t, gear, metal: hatch(t, gear, metal, True), False, 0.78),
        ("explosion", 1.64, 18609, [(18, 155), (120, 720), (570, 4050)], explosion, False, 0.94),
    ]
    for name, *parameters in clips:
        generate(OUTPUT / (name + ".ogg"), *parameters)


if __name__ == "__main__":
    main()
