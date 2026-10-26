"""Synthesises the Plenum's sounds (Nether expansion step 2, design 5.6 and 3.2): the plant drone (a seamless loop the
client sits on the nearest Main: a low boiler roar, pipes knocking now and then, a far valve sighing), a Blowdown's
burst (a roar of steam heard from far off), the rising whistle that comes before each of its jets, and a jet itself.
Deep and metal; nothing like the Interstice's fibre. Deterministic; needs numpy and ffmpeg (libvorbis).
Run from the repo root: python3 tools/gen_plenum_sounds.py"""
import os, subprocess, sys, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/plenum")


def t_of(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def band(x, lo, hi):
    """Band-pass by FFT: keeps lo..hi Hz with soft shoulders (circular, so loops stay seamless)."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    X = np.fft.rfft(x)
    w = 1 / (1 + ((f - (lo + hi) / 2) / max(1.0, (hi - lo) / 2)) ** 4)
    return np.fft.irfft(X * w, len(x))


def env(t, attack, decay):
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    return a * np.exp(-np.maximum(t - attack, 0) / decay)


def knock(t, at, f, decay, rng):
    """A pipe knocking: a dull ringing clank starting at {at} seconds (wrapped round the loop)."""
    d = np.mod(t - at, t[-1] + 1 / RATE)
    e = np.exp(-d / decay) * (d < decay * 8)
    ring = np.sin(2 * np.pi * f * d) + 0.5 * np.sin(2 * np.pi * f * 2.76 * d) + 0.25 * np.sin(2 * np.pi * f * 5.4 * d)
    return ring * e


def drone(rng):
    """Twelve seconds that loop clean: a deep boiler roar (partials whole cycles in the loop), a band of rushing steam
    breathing over it, three pipe knocks and one far valve sigh."""
    L = 12.0
    t = t_of(L)
    out = np.zeros_like(t)
    for f, a in ((32.75, 1.0), (49.0, 0.45), (65.5, 0.4), (98.25, 0.15)):
        out += a * np.sin(2 * np.pi * f * t)
    out *= 0.8 + 0.2 * np.sin(2 * np.pi * (1 / 6) * t)
    rush = band(rng.standard_normal(len(t)), 120, 700) * (0.6 + 0.4 * np.sin(2 * np.pi * (1 / 4) * t + 0.7))
    out += rush * 0.5
    for at, f in ((1.7, 180), (5.1, 140), (9.4, 220)):
        out += knock(t, at, f, 0.05, rng) * 0.9
    sigh_t = np.mod(t - 7.0, L)
    sigh = band(rng.standard_normal(len(t)), 1500, 4500) * np.clip(sigh_t / 0.6, 0, 1) * np.exp(-np.maximum(sigh_t - 0.6, 0) / 0.5) * (sigh_t < 3)
    out += sigh * 0.35
    return out, False


def burst(rng):
    """A Main blowing: a hard crack, then a long tearing roar of steam that settles into a hiss."""
    t = t_of(4.0)
    crack = band(rng.standard_normal(len(t)), 60, 2400) * env(t, 0.002, 0.08) * 2.0
    boom = np.sin(2 * np.pi * 38 * t) * env(t, 0.004, 0.5) * 1.5
    roar = band(rng.standard_normal(len(t)), 200, 3500) * np.clip(t / 0.15, 0, 1) * np.exp(-np.maximum(t - 0.4, 0) / 1.6)
    return crack + boom + roar * 1.1, True


def whistle(rng):
    """A jet's tell: a steam whistle rising for a second, breathy, then cut."""
    t = t_of(1.0)
    f = 520 + 900 * (t / t[-1]) ** 1.6
    tone = np.sin(2 * np.pi * np.cumsum(f) / RATE) + 0.3 * np.sin(2 * np.pi * np.cumsum(f * 2) / RATE)
    breath = band(rng.standard_normal(len(t)), 1200, 3800) * 0.6
    shape = np.clip(t / 0.4, 0, 1) ** 2
    return (tone + breath) * shape, True


def jet(rng):
    """A jet firing: a thump and a hard rush of steam, a second and a half."""
    t = t_of(1.5)
    thump = np.sin(2 * np.pi * 55 * t) * env(t, 0.003, 0.07) * 1.4
    rush = band(rng.standard_normal(len(t)), 500, 6000) * np.clip(t / 0.03, 0, 1) * np.exp(-np.maximum(t - 0.9, 0) / 0.2)
    return thump + rush, True


SOUNDS = {"drone": drone, "burst": burst, "whistle": whistle, "jet": jet}


def write(name, x, fade):
    x = x - x.mean()
    if fade:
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
    only = set(sys.argv[1:])
    for i, (name, fn) in enumerate(SOUNDS.items()):
        if only and name not in only: continue
        x, fade = fn(np.random.default_rng(5200 + i * 17))
        write(name, x, fade)
    print("wrote", len(SOUNDS), "sounds to", os.path.normpath(OUT))
