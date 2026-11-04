"""Synthesises the Blight bosses' own lead voices (polish package P6). A Hegemon's and a Sovereign's cues
(entity/BlightVoices) were all vanilla layers led by the Warden's heartbeat and the Ravager's roar, so the biggest
things in the Works sounded like other mobs. These take the lead layer: the Works' grain (resonant glass, light, chain,
a vast low hum), with the other layers kept under them. Two takes each, mono.

  blight/hegemon_{idle,hurt,death}_1..2
  blight/sovereign_{idle,hurt,roar,death}_1..2

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_blight_boss_sounds.py [hegemon|sovereign ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, exp_env, bells, thud  # noqa: E402
from gen_level_moods import mix, hit, rattle, ring  # noqa: E402
from gen_leviathan_sounds import moan, groan  # noqa: E402

CUES = {"hegemon": ["idle", "hurt", "death"], "sovereign": ["idle", "hurt", "roar", "death"]}


def glass_drone(d, f, rng, shimmer=5.0):
    """A huge struck-glass resonance: inharmonic partials beating against each other."""
    t = t_(d)
    x = sum(a * np.sin(2 * np.pi * f * r * t * (1 + 0.002 * np.sin(2 * np.pi * shimmer * t + i))) for i, (r, a) in
            enumerate(((1, 1), (2.32, 0.5), (4.25, 0.3), (6.63, 0.15))))
    return x * (1 + 0.3 * filt(rng.standard_normal(len(t)), None, 6))


def chitin(rng, d, rate=40):
    return rattle(rng, d, rate, 1500, 7000)


def out(name, parts, d, room=2.2, wet=0.4, seed=1, rms=-18):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, 30, 9000), at)
    buf = reverb(buf, room, wet, seed, 5000, predelay=0.03)
    save("blight/" + name, buf, rms_db=rms, mono=True)


def cue(boss, kind, rng, v):
    if boss == "hegemon":
        if kind == "idle":  # the whole Work breathing light: a glass hum swelling, chitin settling
            d = 3.0
            return [(0.0, glass_drone(d, 82 * v, rng) * np.sin(np.pi * t_(d) / d) * 0.5), (0.8, chitin(rng, 1.4, 25) * 0.25)], d, {}
        if kind == "hurt":  # a pane cracking deep in it
            return [(0.0, mix(hit(rng, 0.3, 800, 8000, 20), ring(1.2, [(410 * v, 0.5), (950 * v, 0.3), (2210 * v, 0.15)], 4))),
                    (0.0, thud(rng, 0.6, 48 * v, 6) * 0.6), (0.1, chitin(rng, 0.5, 60) * 0.3)], 1.6, dict(room=1.8, wet=0.35)
        # death: the hum fails downward, glass cascading, a last deep toll
        d = 4.5
        hum = glass_drone(d, 82 * v, rng) * np.linspace(1, 0, n_(d)) ** 1.5
        hum = filt(hum * (1 + 0.5 * np.sin(2 * np.pi * np.linspace(3, 0.5, n_(d)) * t_(d))), None, 3000)
        shards = [(rng.uniform(0.3, 3.0), ring(0.6, [(rng.uniform(1200, 3600), 0.4)], 8) * rng.uniform(0.3, 0.8)) for _ in range(14)]
        return [(0.0, hum * 0.6), (0.0, groan(90 * v, 40 * v, 3.5, rng) * 0.2), (3.2, bells(2.5, 55 * v, k=1.2) * 0.5)] + shards, d + 1.5, dict(room=3.0, wet=0.45)
    # the Sovereign: a Throne's weight, chain and chitin under a low bellow
    if kind == "idle":
        return [(0.0, moan([(0, 48 * v), (0.5, 56 * v), (1, 45 * v)], 2.6, rng, 7, ((240, 1.0), (620, 0.4)), 0.2) * 0.45),
                (0.6, rattle(rng, 1.2, 18, 400, 3000) * 0.25)], 3.0, dict(room=2.0, wet=0.35)
    if kind == "hurt":
        return [(0.0, moan([(0, 90 * v), (1, 70 * v)], 0.8, rng, 14, ((320, 1.0), (900, 0.5)), 0.3) * 0.6),
                (0.0, mix(hit(rng, 0.2, 300, 5000, 25), ring(0.8, [(300 * v, 0.4), (780 * v, 0.2)], 6)))], 1.2, dict(room=1.6, wet=0.3)
    if kind == "roar":
        return [(0.0, moan([(0, 60 * v), (0.3, 110 * v), (0.7, 95 * v), (1, 52 * v)], 3.0, rng, 16, ((300, 1.0), (850, 0.6)), 0.4) * 0.6),
                (0.2, glass_drone(2.4, 164 * v, rng) * np.sin(np.pi * t_(2.4) / 2.4) * 0.25), (0.3, chitin(rng, 2.0, 50) * 0.3)], 3.4, dict(room=2.6, wet=0.4)
    # death
    return [(0.0, moan([(0, 70 * v), (0.4, 60 * v), (1, 30 * v)], 4.0, rng, 10, ((260, 1.0), (700, 0.4)), 0.3) * 0.55),
            (1.0, rattle(rng, 2.5, 30, 300, 3000) * np.linspace(1, 0, n_(2.5)) * 0.4), (3.0, thud(rng, 1.5, 40 * v, 3) * 0.8)], 5.0, dict(room=3.0, wet=0.45)


def build(boss):
    for kind in CUES[boss]:
        for k in (1, 2):
            rng = np.random.default_rng(len(boss) * 97 + CUES[boss].index(kind) * 13 + k)
            parts, d, kw = cue(boss, kind, rng, 1.0 + (k - 1.5) * 0.08)
            out(f"{boss}_{kind}_{k}", parts, d, seed=k, **kw)


if __name__ == "__main__":
    for b in (sys.argv[1:] or list(CUES)):
        build(b)
