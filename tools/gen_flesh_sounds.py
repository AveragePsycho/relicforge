"""Synthesises the Metamorph's and the Behemoth's own lead layers (polish package P6). Their cues (shape/ShapeCues,
rank/Behemoth) were layered and subtitled, but led by the Warden and the Ravager, so a Metamorph's slam and a Behemoth
rising sounded like those mobs. These take the lead: wet flesh knitting, bone cracking, a throat that isn't a mob's.
Two takes each, mono.

  shape/<cue>_1..2      knit, apex, devastate, slam, pounce
  behemoth/<cue>_1..2   rise, coil, slam, sink

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_flesh_sounds.py [cue ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, exp_env, thud  # noqa: E402
from gen_level_moods import mix, hit, creak  # noqa: E402
from gen_leviathan_sounds import moan  # noqa: E402

CUES = {"shape": ["knit", "apex", "devastate", "slam", "pounce"], "behemoth": ["rise", "coil", "slam", "sink"]}


def squelch(rng, d, f=500):
    """Wet flesh moving: a resonant, wobbling noise burst."""
    t = t_(d)
    x = noise(rng, d, f * 0.5, f * 3) * (1 + 0.8 * np.sin(2 * np.pi * rng.uniform(12, 22) * t))
    return x * np.sin(np.pi * t / d) ** 0.8


def knits(rng, d, rate=14):
    """Many small squelches: tissue knitting."""
    x = np.zeros(n_(d))
    at = 0.0
    while at < d - 0.1:
        s = squelch(rng, 0.09, rng.uniform(300, 900)) * rng.uniform(0.3, 1)
        i = n_(at)
        x[i:i + len(s)] += s[:max(0, min(len(s), len(x) - i))]
        at += rng.exponential(1 / rate)
    return x


def crack(rng, d=0.12):
    """Bone giving: a sharp dry snap."""
    return mix(hit(rng, d, 1200, 9000, 70), hit(rng, d * 0.6, 300, 2500, 40) * 0.5)


def throat(rng, points, d, rattle=20):
    return moan(points, d, rng, rattle, ((380, 1.0), (1100, 0.6)), 0.35)


def out(name, parts, d, room=1.4, wet=0.25, seed=1, rms=-17):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, 30, 10000), at)
    buf = reverb(buf, room, wet, seed, 5000, predelay=0.02)
    save(name, buf, rms_db=rms, mono=True)


def cue(group, c, rng, v):
    if group == "shape":
        if c == "knit":
            return [(0.0, knits(rng, 0.9, 18) * 0.6), (0.1, thud(rng, 0.3, 70 * v, 14) * 0.5), (0.6, crack(rng) * 0.4)], 1.1, {}
        if c == "apex":  # the full shape: bones lock, a throat that isn't a mob's
            return [(0.0, crack(rng)), (0.08, crack(rng) * 0.8), (0.2, throat(rng, [(0, 80 * v), (0.4, 140 * v), (1, 70 * v)], 2.0) * 0.6),
                    (0.0, knits(rng, 1.4, 25) * 0.4)], 2.4, dict(room=1.8, wet=0.3)
        if c == "devastate":  # everything it has, into the ground
            return [(0.0, mix(thud(rng, 1.4, 34 * v, 3.5), noise(rng, 1.0, 60, 2000) * exp_env(1.0, 5) * 0.7)), (0.0, crack(rng, 0.2)),
                    (0.1, squelch(rng, 0.6, 400) * 0.5)], 1.8, dict(room=2.2, wet=0.35)
        if c == "slam":
            return [(0.0, mix(thud(rng, 0.8, 45 * v, 6), hit(rng, 0.2, 200, 3000, 25) * 0.5)), (0.02, squelch(rng, 0.3, 450) * 0.5),
                    (0.1, crack(rng) * 0.4)], 1.2, dict(room=1.6, wet=0.3)
        # pounce: a snarl and the push off
        return [(0.0, throat(rng, [(0, 160 * v), (1, 120 * v)], 0.45, 30) * 0.6), (0.05, squelch(rng, 0.25, 600) * 0.4)], 0.8, dict(room=1.2, wet=0.2)
    if c == "rise":  # a Behemoth heaving up out of the ground
        return [(0.0, mix(noise(rng, 1.6, 40, 600) * np.sin(np.pi * t_(1.6) / 1.6) * 0.6, thud(rng, 1.0, 32 * v, 4) * 0.5)),
                (0.5, throat(rng, [(0, 50 * v), (0.5, 90 * v), (1, 45 * v)], 2.6, 12) * 0.6), (0.3, knits(rng, 1.6, 12) * 0.3)], 3.4, dict(room=2.6, wet=0.35)
    if c == "coil":  # gathering itself: sinew straining
        return [(0.0, creak(rng, 1.0, 60 * v, 85 * v, 0.7) * 0.5), (0.0, knits(rng, 1.0, 20) * 0.4),
                (0.5, throat(rng, [(0, 60 * v), (1, 75 * v)], 0.6, 8) * 0.3)], 1.3, dict(room=1.8, wet=0.3)
    if c == "slam":
        return [(0.0, mix(thud(rng, 1.6, 30 * v, 3), noise(rng, 1.0, 50, 1500) * exp_env(1.0, 4) * 0.7)), (0.0, crack(rng, 0.25)),
                (0.08, squelch(rng, 0.5, 300) * 0.5)], 2.2, dict(room=2.6, wet=0.35)
    # sink: back into the ground
    return [(0.0, noise(rng, 1.8, 40, 500) * np.linspace(1, 0, n_(1.8)) * 0.6), (0.0, knits(rng, 1.4, 10) * 0.35),
            (0.2, throat(rng, [(0, 55 * v), (1, 35 * v)], 1.4, 6) * 0.35)], 2.2, dict(room=2.0, wet=0.35)


def build(group, c):
    for k in (1, 2):
        rng = np.random.default_rng(len(group) * 71 + CUES[group].index(c) * 17 + k)
        parts, d, kw = cue(group, c, rng, 1.0 + (k - 1.5) * 0.08)
        out(f"{group}/{c}_{k}", parts, d, seed=k, **kw)


if __name__ == "__main__":
    want = set(sys.argv[1:])
    for g, cs in CUES.items():
        for c in cs:
            if not want or c in want or g in want:
                build(g, c)
