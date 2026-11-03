"""Synthesises every relic element's own cast and impact sound (polish package P6). Until now each element borrowed a
vanilla event (fire was a blaze shooting, psychic an illusioner, void an enderman), so the subtitle named a vanilla mob
and the sound told the player the wrong thing. Each element now has two cast and two impact takes of its own, short so
they sit under rapid casting, mono so they place in the world.

  element/<id>_cast_1..2     the power leaving the hand
  element/<id>_impact_1..2   the power landing

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_element_sounds.py [element ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, env, save  # noqa: E402

ELEMENTS = ["fire", "water", "ice", "earth", "corrosive", "force", "psychic", "lightning", "blood", "void", "spatial",
            "necrotic", "verdant", "metal", "radiance", "shadow", "sound", "wind"]


def n_(d):
    return int(d * RATE)


def t_(d):
    return np.arange(n_(d)) / RATE


def noise(rng, d, lo=None, hi=None):
    return filt(rng.standard_normal(n_(d)), lo, hi)


def exp_env(d, k):
    return np.exp(-t_(d) * k)


def swell(d, peak=0.4):
    """Rises to a peak at `peak` of the way, then falls."""
    t = t_(d) / d
    return np.where(t < peak, t / peak, (1 - t) / (1 - peak)) ** 1.5


def tone(d, f0, f1=None, kind="sin"):
    f = np.linspace(f0, f1 if f1 else f0, n_(d))
    ph = 2 * np.pi * np.cumsum(f) / RATE
    return np.sin(ph) if kind == "sin" else np.sign(np.sin(ph))


def crackle(rng, d, rate=60.0, lo=1500):
    x = np.zeros(n_(d))
    at = 0.0
    while at < d - 0.01:
        m = n_(0.006)
        i = n_(at)
        x[i:i + m] += (rng.standard_normal(m) * np.exp(-np.arange(m) / RATE * 900))[:max(0, min(m, len(x) - i))] * rng.uniform(0.3, 1)
        at += rng.exponential(1 / rate)
    return filt(x, lo, 9000)


def pops(rng, d, rate=20.0, f=(600, 1600)):
    x = np.zeros(n_(d))
    at = 0.0
    while at < d - 0.05:
        m = n_(0.04)
        tt = np.arange(m) / RATE
        fr = rng.uniform(*f)
        b = np.sin(2 * np.pi * fr * tt * (1 + 3 * tt)) * np.exp(-tt * 90)
        i = n_(at)
        x[i:i + m] += b[:max(0, min(m, len(x) - i))] * rng.uniform(0.3, 0.8)
        at += rng.exponential(1 / rate)
    return x


def bells(d, f, ratios=((1, 1), (2.76, 0.5), (5.4, 0.3), (8.9, 0.15)), k=6.0):
    t = t_(d)
    return sum(a * np.sin(2 * np.pi * f * r * t) * np.exp(-t * k * (1 + r * 0.2)) for r, a in ratios)


def thud(rng, d, f=60, k=12):
    t = t_(d)
    return np.sin(2 * np.pi * f * t * (1 + 1.2 * np.exp(-t * 30))) * np.exp(-t * k) + noise(rng, d, None, 400) * np.exp(-t * k * 2) * 0.5


def fit(x, d):
    n = n_(d)
    return x[:n] if len(x) >= n else np.pad(x, (0, n - len(x)))


def out(name, parts, d, wet=0.12, room=0.6, seed=1, rms=-17):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, sig, at)
    if wet > 0:
        buf = reverb(buf, room, wet, seed, 6000)
    save(name, buf, rms_db=rms, mono=True)


def cast(e, k, rng):
    d = 0.7
    v = 1 + 0.07 * (k * 2 - 1)  # the two takes sit a little apart in pitch
    if e == "fire":
        return [(0, noise(rng, d, 300, 3000) * swell(d, 0.3) * 0.7), (0.05, crackle(rng, 0.6, 90) * 0.5)], d
    if e == "water":
        return [(0, noise(rng, d, 200, 1800) * swell(d, 0.35) * 0.6), (0.1, pops(rng, 0.5, 30, (400 * v, 1200 * v)) * 0.4)], d
    if e == "ice":
        return [(0, bells(0.7, 1700 * v, k=5) * 0.4), (0.06, bells(0.6, 2300 * v, k=7) * 0.3), (0, noise(rng, 0.3, 4000, 9000) * exp_env(0.3, 12) * 0.2)], d
    if e == "earth":
        return [(0, noise(rng, d, 40, 500) * swell(d, 0.3) * 0.8), (0.05, crackle(rng, 0.5, 40, 300) * 0.4), (0, thud(rng, 0.4, 45 * v) * 0.4)], d
    if e == "corrosive":
        return [(0, noise(rng, d, 3000, 9000) * swell(d, 0.25) * 0.4), (0.05, pops(rng, 0.6, 50, (900, 2400)) * 0.35)], d
    if e == "force":
        return [(0, noise(rng, 0.5, 60, 700) * swell(0.5, 0.2) * 0.8), (0, tone(0.4, 90 * v, 50) * exp_env(0.4, 8) * 0.5)], d
    if e == "psychic":
        t = t_(d)
        fm = np.sin(2 * np.pi * 520 * v * t + 3 * np.sin(2 * np.pi * 7.3 * t)) * swell(d, 0.5)
        return [(0, fm * 0.4), (0, np.sin(2 * np.pi * 780 * v * t + 2 * np.sin(2 * np.pi * 11 * t)) * swell(d, 0.6) * 0.25)], d
    if e == "lightning":
        return [(0, crackle(rng, 0.5, 240, 2500) * 1.2), (0, tone(0.4, 120 * v, kind="sq") * exp_env(0.4, 6) * 0.08)], d
    if e == "blood":
        return [(0, thud(rng, 0.25, 50 * v, 18) * 0.7), (0.28, thud(rng, 0.25, 46 * v, 18) * 0.5), (0, noise(rng, 0.6, 200, 900) * swell(0.6, 0.4) * 0.25)], d
    if e == "void":
        x = noise(rng, d, 80, 1400) * (t_(d) / d) ** 3 * 0.7  # sucked in: swells, then stops dead
        return [(0, x), (0, tone(d, 180 * v, 40) * (t_(d) / d) ** 2 * 0.3)], d
    if e == "spatial":
        t = t_(d)
        x = noise(rng, d, 300, 6000)
        sweep = filt(x * (0.5 + 0.5 * np.sin(2 * np.pi * (1 + 6 * t) * t)), 600, 4000) * swell(d, 0.5)
        return [(0, sweep * 0.7), (0.3, bells(0.4, 1250 * v, k=9) * 0.15)], d
    if e == "necrotic":
        t = t_(d)
        rasp = noise(rng, d, 300, 2500) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 34 * t))) * swell(d, 0.4)
        return [(0, rasp * 0.5), (0, tone(d, 70 * v, 55) * swell(d, 0.4) * 0.2)], d
    if e == "verdant":
        return [(0, noise(rng, d, 1500, 7000) * (0.5 + 0.5 * np.abs(noise(rng, d, None, 25))) * swell(d, 0.35) * 0.6),
                (0.2, tone(0.3, 200 * v, 140) * exp_env(0.3, 9) * 0.15)], d
    if e == "metal":
        return [(0, bells(0.7, 620 * v, ((1, 1), (2.41, 0.6), (3.87, 0.4), (5.9, 0.2)), 5) * 0.35), (0, noise(rng, 0.2, 2000, 8000) * exp_env(0.2, 25) * 0.3)], d
    if e == "radiance":
        t = t_(d)
        ch = sum(np.sin(2 * np.pi * f * v * t) for f in (523, 659, 784, 1046)) * swell(d, 0.5)
        return [(0, ch * 0.18), (0, noise(rng, d, 5000, 10000) * swell(d, 0.5) * 0.1)], d
    if e == "shadow":
        return [(0, noise(rng, d, 100, 900) * swell(d, 0.6) * 0.6), (0, tone(d, 65 * v, 50) * swell(d, 0.6) * 0.3)], d
    if e == "sound":
        t = t_(d)
        return [(0, (np.sin(2 * np.pi * 220 * v * t) + 0.6 * np.sin(2 * np.pi * 330 * v * t)) * swell(d, 0.7) * 0.3 * (1 + 0.5 * np.sin(2 * np.pi * 18 * t)))], d
    if e == "wind":
        return [(0, noise(rng, d, 400, 2500) * swell(d, 0.4) * 0.7)], d
    raise KeyError(e)


def impact(e, k, rng):
    d = 0.5
    v = 1 + 0.08 * (k * 2 - 1)
    if e == "fire":
        return [(0, noise(rng, d, 150, 2500) * exp_env(d, 7) * 0.8), (0.02, crackle(rng, 0.45, 70) * 0.5)], d
    if e == "water":
        return [(0, noise(rng, d, 200, 3000) * exp_env(d, 9) * 0.8), (0.03, pops(rng, 0.4, 40, (500 * v, 1500 * v)) * 0.35)], d
    if e == "ice":
        return [(0, crackle(rng, 0.3, 300, 3000) * 0.8), (0, bells(0.5, 2600 * v, k=10) * 0.25)], d
    if e == "earth":
        return [(0, thud(rng, d, 55 * v, 9) * 0.8), (0.02, crackle(rng, 0.35, 120, 400) * 0.5)], d
    if e == "corrosive":
        return [(0, noise(rng, d, 2500, 9000) * exp_env(d, 4) * 0.5), (0, pops(rng, 0.45, 60, (1200, 3000)) * 0.3)], d
    if e == "force":
        return [(0, thud(rng, d, 70 * v, 10) * 0.9), (0, noise(rng, 0.3, 100, 1500) * exp_env(0.3, 14) * 0.5)], d
    if e == "psychic":
        t = t_(d)
        return [(0, np.sin(2 * np.pi * 900 * v * t + 4 * np.sin(2 * np.pi * 23 * t)) * exp_env(d, 8) * 0.45)], d
    if e == "lightning":
        return [(0, crackle(rng, 0.15, 900, 1500) * 1.4), (0.02, thud(rng, 0.45, 50 * v, 7) * 0.6)], d
    if e == "blood":
        return [(0, noise(rng, 0.3, 150, 1200) * exp_env(0.3, 14) * 0.7), (0, thud(rng, 0.3, 80 * v, 20) * 0.4)], d
    if e == "void":
        t = t_(d)
        return [(0, tone(d, 300 * v, 30) * exp_env(d, 6) * 0.5), (0, noise(rng, d, 80, 800) * exp_env(d, 10) * 0.4)], d
    if e == "spatial":
        return [(0, bells(d, 980 * v, ((1, 1), (1.5, 0.7), (2.25, 0.4)), 8) * 0.3), (0, noise(rng, 0.2, 1500, 7000) * exp_env(0.2, 20) * 0.3)], d
    if e == "necrotic":
        return [(0, crackle(rng, 0.45, 90, 300) * 0.7), (0, noise(rng, d, 200, 1500) * exp_env(d, 6) * 0.3)], d
    if e == "verdant":
        return [(0, crackle(rng, 0.3, 60, 200) * 0.6), (0, thud(rng, 0.35, 90 * v, 14) * 0.4), (0.05, noise(rng, 0.3, 2000, 7000) * exp_env(0.3, 10) * 0.25)], d
    if e == "metal":
        return [(0, bells(d, 430 * v, ((1, 1), (2.41, 0.7), (3.87, 0.5), (6.3, 0.3)), 7) * 0.5), (0, thud(rng, 0.2, 120, 30) * 0.3)], d
    if e == "radiance":
        t = t_(d)
        return [(0, sum(np.sin(2 * np.pi * f * v * t) for f in (784, 1175, 1568)) * exp_env(d, 6) * 0.2), (0, noise(rng, 0.3, 4000, 10000) * exp_env(0.3, 12) * 0.2)], d
    if e == "shadow":
        return [(0, noise(rng, d, 80, 600) * exp_env(d, 7) * 0.8), (0, tone(d, 90 * v, 40) * exp_env(d, 8) * 0.3)], d
    if e == "sound":
        t = t_(d)
        return [(0, np.sin(2 * np.pi * 180 * v * t) * exp_env(d, 5) * (1 + 0.7 * np.sin(2 * np.pi * 30 * t)) * 0.5), (0, thud(rng, 0.2, 70, 25) * 0.3)], d
    if e == "wind":
        return [(0, noise(rng, d, 300, 3500) * exp_env(d, 8) * 0.8)], d
    raise KeyError(e)


def build(e):
    seed = sum(map(ord, e)) * 131
    for kind, fn in (("cast", cast), ("impact", impact)):
        for k in range(2):
            rng = np.random.default_rng(seed + (0 if kind == "cast" else 50) + k)
            parts, d = fn(e, k, rng)
            out(f"element/{e}_{kind}_{k + 1}", [(at, fit(s, d)) for at, s in parts], d, seed=seed + k)


if __name__ == "__main__":
    for e in (sys.argv[1:] or ELEMENTS):
        build(e)
