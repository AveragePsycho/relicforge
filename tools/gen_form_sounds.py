"""Synthesises the sounds of the forms written as data (rf252, core.conjure.FormSpec "sound"): each form's own moment,
a weapon's trick going off, a throw leaving the hand, a trap springing. Deterministic; needs numpy and ffmpeg (libvorbis).
Run from the repo root: python3 tools/gen_form_sounds.py"""
import os, subprocess, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/form")


def t_of(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def band(x, lo, hi):
    """Band-pass by FFT: keeps lo..hi Hz with soft shoulders."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    X = np.fft.rfft(x)
    w = 1 / (1 + ((f - (lo + hi) / 2) / max(1.0, (hi - lo) / 2)) ** 4)
    return np.fft.irfft(X * w, len(x))


def env(t, attack, decay):
    """A quick rise and an exponential fall."""
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    return a * np.exp(-np.maximum(t - attack, 0) / decay)


def ring(t, freqs, decay, rng, start=0.0):
    """A struck metal body: inharmonic partials, each fading at its own rate."""
    out = np.zeros_like(t)
    tt = np.maximum(t - start, 0)
    on = t >= start
    for i, f in enumerate(freqs):
        ph = rng.uniform(0, 2 * np.pi)
        out += on * np.sin(2 * np.pi * f * tt + ph) * np.exp(-tt / (decay / (1 + 0.4 * i))) / (1 + 0.5 * i)
    return out


def whoosh(t, rng, lo, hi, centre, width):
    """Air moved by something swung: noise in a band, swelling and falling round {centre} seconds."""
    n = band(rng.standard_normal(len(t)), lo, hi)
    return n * np.exp(-((t - centre) / width) ** 2)


def clicks(t, rng, times, freqs, decay):
    out = np.zeros_like(t)
    for c in times:
        out += ring(t, [f * rng.uniform(0.92, 1.08) for f in freqs], decay, rng, start=c) * rng.uniform(0.5, 1.0)
    return out


def nodachi(rng):
    t = t_of(1.0)
    swing = whoosh(t, rng, 250, 1400, 0.16, 0.09) * 1.4
    steel = ring(t, [1240, 2930, 4410, 6020], 0.35, rng, start=0.12) * 0.35
    return swing + steel


def war_fan(rng):
    t = t_of(0.5)
    flutter = band(rng.standard_normal(len(t)), 900, 5000) * (0.6 + 0.4 * np.sin(2 * np.pi * 55 * t)) * env(t, 0.03, 0.09)
    snap = band(rng.standard_normal(len(t)), 2500, 9000) * env(t - 0.11, 0.001, 0.012) * (t > 0.11)
    return flutter * 1.2 + snap * 2.0


def hatchet(rng):
    t = t_of(0.7)
    rate = 11 + 6 * t
    whirr = band(rng.standard_normal(len(t)), 300, 1800) * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(rate) / RATE) ** 2)
    return whirr * env(t, 0.05, 0.3) * 1.5


def caltrops(rng):
    t = t_of(0.6)
    times = sorted(rng.uniform(0.0, 0.32, 9))
    return clicks(t, rng, times, [3100, 5200, 7400], 0.05) * 0.5 + band(rng.standard_normal(len(t)), 3000, 9000) * env(t, 0.002, 0.04) * 0.4


def earthsplitter(rng):
    t = t_of(1.3)
    crack = band(rng.standard_normal(len(t)), 600, 4000) * env(t, 0.002, 0.03) * 2.0
    rumble = band(rng.standard_normal(len(t)), 30, 160) * env(t, 0.04, 0.45) * 4.0
    gravel = clicks(t, rng, sorted(rng.uniform(0.05, 0.7, 26)), [900, 1700], 0.012) * 0.35
    return crack + rumble + gravel


def kusarigama(rng):
    t = t_of(0.8)
    links = clicks(t, rng, sorted(rng.uniform(0.02, 0.4, 22)), [2600, 4100, 6300], 0.02) * 0.45
    swing = whoosh(t, rng, 300, 1600, 0.12, 0.08)
    hook = ring(t, [1800, 3900], 0.15, rng, start=0.42) * 0.5
    return links + swing + hook


def sai(rng):
    t = t_of(0.7)
    clang = band(rng.standard_normal(len(t)), 2000, 8000) * env(t, 0.001, 0.01) * 1.5
    return clang + ring(t, [2410, 5330, 7900], 0.22, rng) * 0.45


def cestus(rng):
    t = t_of(0.4)
    f = 95 * np.exp(-t * 9) + 45
    thud = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, 0.003, 0.08) * 1.2
    slap = band(rng.standard_normal(len(t)), 400, 3500) * env(t, 0.001, 0.02) * 1.3
    studs = ring(t, [1900, 3300], 0.05, rng, start=0.004) * 0.25
    return thud + slap + studs


def throwing_knives(rng):
    t = t_of(0.35)
    out = np.zeros_like(t)
    for k, at in enumerate([0.0, 0.045, 0.09]):  # three, a fan's worth
        out += whoosh(t, rng, 1500, 7000, 0.05 + at, 0.025) * (1 - 0.2 * k)
    return out * 1.3


def shuriken(rng):
    t = t_of(0.6)
    whir = band(rng.standard_normal(len(t)), 1200, 6000) * (0.4 + 0.6 * np.abs(np.sin(2 * np.pi * 28 * t))) * env(t, 0.02, 0.2)
    ting = ring(t, [3150, 6800], 0.12, rng, start=0.01) * 0.3
    return whir + ting


def bear_trap(rng):
    t = t_of(0.8)
    snap = band(rng.standard_normal(len(t)), 800, 7000) * env(t, 0.0005, 0.015) * 2.5
    clang = ring(t, [880, 2140, 3560, 5010], 0.25, rng, start=0.002) * 0.6
    spring = np.sin(2 * np.pi * 140 * t) * (0.5 + 0.5 * np.sin(2 * np.pi * 31 * t)) * env(t - 0.01, 0.01, 0.2) * (t > 0.01) * 0.25
    return snap + clang + spring


def minefield(rng):
    t = t_of(0.45)
    ticks = clicks(t, rng, [0.0, 0.09], [4200, 6900], 0.008) * 0.8
    f = 900 + 1800 * np.clip((t - 0.17) / 0.2, 0, 1)
    whine = np.sin(2 * np.pi * np.cumsum(f) / RATE) * ((t > 0.17) * env(t - 0.17, 0.02, 0.2)) * 0.25
    return ticks + whine


SOUNDS = {"nodachi": nodachi, "war_fan": war_fan, "hatchet": hatchet, "caltrops": caltrops, "earthsplitter": earthsplitter,
          "kusarigama": kusarigama, "sai": sai, "cestus": cestus, "throwing_knives": throwing_knives, "shuriken": shuriken,
          "bear_trap": bear_trap, "minefield": minefield}


def write(name, x):
    x = x - x.mean()
    tail = int(0.01 * RATE)
    x[-tail:] *= np.linspace(1, 0, tail)
    x = x / max(1e-9, np.abs(x).max()) * 0.85
    pcm = (x * 32767).astype(np.int16)
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4",
                        os.path.join(OUT, name + ".ogg")], check=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for i, (name, fn) in enumerate(SOUNDS.items()):
        for v in range(2):  # two takes of each, so a sound heard again isn't the same one
            write(f"{name}{v + 1}", fn(np.random.default_rng(252 + i * 7 + v)))
    print("wrote", len(SOUNDS) * 2, "sounds to", os.path.normpath(OUT))
