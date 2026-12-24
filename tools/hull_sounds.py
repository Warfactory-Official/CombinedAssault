"""Submarine hull sounds from maths alone: pressure groans, implosion.

python3 tools/hull_sounds.py [out dir]
"""
import subprocess
import sys
from pathlib import Path

import numpy as np

RATE = 44100
# Seconds from Implosion's start to its burst: 7 ticks.
CLOSED = 0.35
OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/combinedassault/sounds/hull"


def convolve(x, ir):
    n = len(x) + len(ir) - 1
    size = 1 << (n - 1).bit_length()
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:n]


def band(x, low, high):
    """Second-order slopes, zero phase."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    gain = 1 / (1 + (f / high) ** 4)
    if low:
        gain *= f ** 4 / (f ** 4 + low ** 4)
    return np.fft.irfft(np.fft.rfft(x) * gain, len(x))


def wander(rng, n, knots, low, high):
    at = np.linspace(0, n - 1, knots)
    values = rng.uniform(low, high, knots)
    t = np.arange(n)
    i = np.clip(np.searchsorted(at, t, side="right") - 1, 0, knots - 2)
    u = (t - at[i]) / (at[i + 1] - at[i])
    return values[i] + (values[i + 1] - values[i]) * u * u * (3 - 2 * u)


def modes(rng, base, count, decay, tilt):
    """Ring of a stiff shell: inharmonic, high modes die first."""
    t = np.arange(int(RATE * decay * 5)) / RATE
    out = np.zeros(len(t))
    for k in range(count):
        ratio = (1 + 0.58 * k) * (1 + 0.012 * k * k) * rng.uniform(0.96, 1.04)
        f = base * ratio
        if f < 9000:
            out += ratio ** -tilt * np.sin(2 * np.pi * f * t + rng.uniform(0, 6.28)) * np.exp(-t / (decay / ratio ** 0.6))
    return out


def slips(rng, rate, jitter):
    """Stick-slip: one kick per release, rate in Hz per sample."""
    phase = np.cumsum(rate / RATE)
    at = np.flatnonzero(np.diff(np.floor(phase)) > 0)
    at = at + (rng.normal(0, jitter, len(at)) * RATE / rate[at]).astype(int)
    out = np.zeros(len(rate))
    np.add.at(out, np.clip(at, 0, len(rate) - 1), rng.uniform(0.6, 1, len(at)))
    return out


def tail(rng, seconds, high):
    t = np.arange(int(RATE * seconds)) / RATE
    ir = band(rng.normal(0, 1, len(t)) * np.exp(-6 * t / seconds), 40, high)
    return ir / np.sqrt(np.sum(ir ** 2))


def put(out, x, at, gain):
    i = int(at * RATE)
    n = min(len(x), len(out) - i)
    out[i:i + n] += gain * x[:n]


def unit(x):
    return x / np.max(np.abs(x))


def finish(x, peak, fade):
    x = np.tanh(1.4 * unit(x))
    n = int(fade * RATE)
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return peak * unit(x)


def groan(seed):
    rng = np.random.default_rng(seed)
    seconds = rng.uniform(2.6, 4.2)
    n = int(seconds * RATE)
    t = np.arange(n) / n
    swell = np.sin(np.pi * t ** rng.uniform(0.6, 1.3)) ** 1.5
    pitch = wander(rng, n, 6, 55, 190) * (1 + 0.03 * wander(rng, n, 40, -1, 1))
    breath = np.clip(wander(rng, n, 8, 0.1, 1.1), 0, 1)
    moan = convolve(slips(rng, pitch, 0.03), modes(rng, rng.uniform(130, 210), 14, 0.055, 0.45))[:n]
    creak = convolve(slips(rng, wander(rng, n, 7, 7, 34), 0.25), modes(rng, rng.uniform(210, 340), 12, 0.05, 0.6))[:n]
    dry = unit(moan) * swell * breath + 0.3 * unit(creak) * swell * np.clip(wander(rng, n, 9, -0.6, 1), 0, 1)
    for _ in range(rng.integers(1, 4)):
        put(dry, unit(modes(rng, rng.uniform(150, 420), 12, 0.12, 0.7)), rng.uniform(0.1, 0.8) * seconds, rng.uniform(0.25, 0.6))
    out = np.zeros(n + int(1.2 * RATE))
    out[:n] = dry
    wet = convolve(dry, tail(rng, 1.2, 900))
    out[:len(wet)] += 0.5 * unit(wet)[:len(out)]
    return finish(band(out, 85, 2400), 0.8, 0.4)


def implosion(seed):
    rng = np.random.default_rng(seed)
    n = int(5.5 * RATE)
    t = np.arange(n) / RATE
    after = np.clip(t - CLOSED, 0, None)
    met = t >= CLOSED
    out = np.zeros(n)
    # Frames buckle one after another, faster and faster.
    for u in np.sort(rng.uniform(0, 1, 26)) ** 0.55:
        put(out, unit(modes(rng, rng.uniform(90, 380), 14, 0.09, 0.5)), u * CLOSED, 0.15 + 0.45 * u)
    rush = band(rng.normal(0, 1, n), 60, 1800) * np.clip(t / CLOSED, 0, 1) ** 3 * ~met
    out += 0.5 * unit(rush)
    # Water meets water; the bubble springs back twice.
    for delay, gain in ((0, 1), (0.31, 0.5), (0.53, 0.25)):
        s = np.clip(after - delay, 0, None)
        on = after > delay
        sweep = np.sin(2 * np.pi * (30 * s + 75 * 0.09 * (1 - np.exp(-s / 0.09)))) * np.exp(-s / 0.42)
        crack = rng.normal(0, 1, n) * np.exp(-s / 0.018)
        out += gain * on * (1.5 * sweep + 0.9 * band(crack, 80, 7000))
    for u in rng.exponential(0.33, 60):
        if u < 2.2:
            put(out, unit(modes(rng, rng.uniform(70, 520), 14, 0.11, 0.6)), CLOSED + u, 0.4 * np.exp(-u / 0.6))
    out += 0.45 * unit(band(rng.normal(0, 1, n), 300, 2600) * met * np.exp(-after / 0.4))
    out += 0.7 * unit(band(rng.normal(0, 1, n), 22, 110) * met * np.exp(-after / 1.1))
    for u in rng.uniform(0.5, 4.2, 70):
        s = np.arange(int(rng.uniform(0.02, 0.07) * RATE)) / RATE
        f = rng.uniform(260, 1100)
        put(out, np.sin(2 * np.pi * (f * s + 3 * f * s * s)) * np.exp(-s / 0.018), CLOSED + u, 0.07 * np.exp(-u / 2.5))
    wet = convolve(out, tail(rng, 2.2, 700))[:n]
    return finish(band(out + 0.35 * unit(wet), 22, 6500), 0.95, 0.8)


def save(path, x):
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-map_metadata", "-1",
                    "-fflags", "+bitexact", "-flags:a", "+bitexact", "-c:a", "libvorbis", "-q:a", "5", str(path)],
                   input=x.astype("<f4").tobytes(), check=True)


if __name__ == "__main__":
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    for i in range(6):
        save(out / f"groan_{i + 1:02}.ogg", groan(100 + i))
    for i in range(3):
        save(out / f"implosion_{i + 1:02}.ogg", implosion(200 + i))
