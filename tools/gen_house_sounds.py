"""Synthesises the building's own sounds (audit 2026-11-04 finding 7): the secrets layer, the Research Floor, the
Off-Plan floors and the Plenum borrowed vanilla beacons, pistons, bells and doors for the tells players learn the House
by. These are the House's: fluorescent hum dying and coming back, walls grinding, brass latches and bolts, a building
bell far off, a klaxon, steam and pipework. Two takes each, mono, so they place in the world; secret/BuildingSounds plays
them where the vanilla ones stood.

  house/<cue>_1..2   for cue in CUES

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_house_sounds.py [cue ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, exp_env, tone, bells, thud  # noqa: E402
from gen_level_moods import mix, hit, creak, rattle, ring  # noqa: E402

CUES = ["hum_drop", "hum_back", "grind", "settle", "creak", "latch", "bolt", "toll", "chime", "relay", "klaxon",
        "burnout", "breath", "tick", "steam", "clank", "hatch", "shriek", "crack", "glass"]


def hum(d, f=120.0, fall=True):
    """Mains hum through a ballast: 120 Hz and its buzz, sagging away (or coming up)."""
    t = t_(d)
    g = np.linspace(1.0, 0.55, len(t)) if fall else np.linspace(0.55, 1.0, len(t))
    ph = 2 * np.pi * np.cumsum(f * g) / RATE
    x = np.sin(ph) + 0.5 * np.sin(2 * ph) + 0.35 * np.sign(np.sin(3 * ph)) * 0.4
    a = np.linspace(1, 0, len(t)) ** 0.7 if fall else np.linspace(0, 1, len(t)) ** 0.7
    return x * a


def drag(rng, d, lo=80, hi=900):
    """Stone and plaster dragging: rough noise with a slow judder."""
    t = t_(d)
    j = 0.55 + 0.45 * np.abs(np.sin(2 * np.pi * rng.uniform(5, 9) * t + rng.uniform(0, 6)))
    return filt(rng.standard_normal(len(t)), lo, hi) * j * np.sin(np.pi * t / d) ** 0.5


def out(name, parts, d, room=1.4, wet=0.3, seed=1, hi=9000, lo=35, rms=-18):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, lo, hi), at)
    buf = reverb(buf, room, wet, seed, 5000, predelay=0.02)
    save("house/" + name, buf, rms_db=rms, mono=True)


def cue(c, rng, v):
    if c == "hum_drop":  # the lights' hum sags out, a ballast ticking
        return [(0.0, hum(1.6, 120 * v, True) * 0.6), (0.1, rattle(rng, 0.8, 30, 2000, 6000) * 0.15)], 1.9, dict(room=1.6, wet=0.35, hi=4000)
    if c == "hum_back":  # the hum comes back on, a starter's flicker clicks
        clicks = [(rng.uniform(0, 0.5), hit(rng, 0.03, 2000, 8000, 120) * 0.4) for _ in range(4)]
        return clicks + [(0.3, hum(1.4, 120 * v, False) * 0.6)], 1.9, dict(room=1.4, wet=0.3, hi=5000)
    if c == "grind":  # walls sliding: deep stone drag and a groan under it
        return [(0.0, drag(rng, 2.2) * 0.8), (0.0, creak(rng, 2.0, 55 * v, 38 * v, 0.7) * 0.35)], 2.5, dict(room=2.2, wet=0.35, hi=2500)
    if c == "settle":  # a wall settling into place: a heavy thud and dust
        return [(0.0, mix(thud(rng, 1.0, 45 * v, 6), hit(rng, 0.2, 150, 2000, 18) * 0.5)), (0.08, noise(rng, 0.8, 1500, 7000) * exp_env(0.8, 6) * 0.15)], 1.4, dict(room=2.0, wet=0.35)
    if c == "creak":  # a panel refusing: a dull wooden knock with a short creak
        return [(0.0, hit(rng, 0.12, 120, 1500, 35)), (0.05, creak(rng, 0.35, 180 * v, 120 * v, 0.6) * 0.4)], 0.6, dict(room=0.9, wet=0.2)
    if c == "latch":  # a brass latch taking: click, then a small spring ring
        return [(0.0, hit(rng, 0.05, 1500, 9000, 90)), (0.02, ring(0.6, [(1850 * v, 0.4), (3120 * v, 0.2)], 9))], 0.8, dict(room=0.8, wet=0.2)
    if c == "bolt":  # a heavy bolt thrown somewhere deep in the building
        return [(0.0, mix(thud(rng, 0.9, 60 * v, 8), hit(rng, 0.15, 300, 3000, 25) * 0.7)), (0.1, ring(1.6, [(210 * v, 0.4), (540 * v, 0.2)], 3) * 0.6)], 2.0, dict(room=2.6, wet=0.45, hi=4000)
    if c == "toll":  # the building's bell, far off: low, long, through walls
        return [(0.0, bells(4.0, 98 * v, k=0.9) * 0.6), (0.0, bells(3.0, 196 * v, k=1.4) * 0.25)], 4.4, dict(room=3.2, wet=0.55, hi=2500)
    if c == "chime":  # a service bell / lamp chime
        return [(0.0, bells(1.4, 880 * v, k=3.0) * 0.5)], 1.6, dict(room=1.4, wet=0.35)
    if c == "relay":  # a relay clunking over in a wall cabinet
        return [(0.0, hit(rng, 0.06, 400, 5000, 70)), (0.07, hit(rng, 0.05, 300, 3000, 80) * 0.6), (0.0, tone(0.25, 50 * v) * exp_env(0.25, 14) * 0.4)], 0.5, dict(room=0.8, wet=0.2)
    if c == "klaxon":  # a two-tone security klaxon
        t = t_(1.6)
        f = np.where((t * 2.5).astype(int) % 2 == 0, 440 * v, 330 * v)
        x = np.sign(np.sin(2 * np.pi * np.cumsum(f) / RATE)) * 0.5 + np.sin(2 * np.pi * np.cumsum(f * 2) / RATE) * 0.2
        return [(0.0, filt(x, 200, 2500) * np.minimum(1, t * 20) * np.minimum(1, (1.6 - t) * 20))], 1.8, dict(room=1.8, wet=0.35, hi=3500)
    if c == "burnout":  # a tube popping out: a crack and a dying fizz
        return [(0.0, hit(rng, 0.04, 2000, 9000, 150)), (0.02, noise(rng, 0.5, 3000, 9000) * exp_env(0.5, 8) * 0.3), (0.0, hum(0.4, 120 * v, True) * 0.2)], 0.7, dict(room=1.0, wet=0.25)
    if c == "breath":  # someone breathing close behind you
        t = t_(1.8)
        e = np.sin(np.pi * np.clip(t / 0.8, 0, 1)) ** 2 * 0.7 + np.sin(np.pi * np.clip((t - 0.9) / 0.8, 0, 1)) ** 2
        return [(0.0, noise(rng, 1.8, 300, 1800) * e * 0.6)], 2.0, dict(room=0.6, wet=0.12, hi=2400)
    if c == "tick":  # a wall clock's tick
        return [(0.0, hit(rng, 0.03, 1800, 7000, 160)), (0.0, ring(0.15, [(2400 * v, 0.3)], 40))], 0.3, dict(room=1.0, wet=0.25)
    if c == "steam":  # steam venting from pipework
        t = t_(1.6)
        return [(0.0, noise(rng, 1.6, 1200, 9000) * np.minimum(1, t * 12) * np.exp(-t * 1.3) * 0.7), (0.0, thud(rng, 0.3, 70 * v, 12) * 0.3)], 1.8, dict(room=1.4, wet=0.25)
    if c == "clank":  # pipework clanking: two metal knocks and a long ring
        return [(0.0, hit(rng, 0.08, 400, 6000, 40)), (0.11, hit(rng, 0.08, 400, 6000, 40) * 0.6), (0.0, ring(1.4, [(370 * v, 0.4), (1040 * v, 0.25), (2290 * v, 0.1)], 3) * 0.6)], 1.6, dict(room=1.8, wet=0.35)
    if c == "hatch":  # a heavy steel hatch swinging to
        return [(0.0, creak(rng, 0.5, 140 * v, 90 * v, 0.5) * 0.4), (0.45, mix(thud(rng, 0.8, 55 * v, 8), ring(1.2, [(160 * v, 0.4), (430 * v, 0.2)], 4)))], 1.8, dict(room=1.6, wet=0.3)
    if c == "shriek":  # the building screams through its ducts
        t = t_(2.4)
        f = 520 * v * (1 + 0.15 * np.sin(2 * np.pi * 0.7 * t))
        x = np.sin(2 * np.pi * np.cumsum(f) / RATE) + 0.6 * np.sin(2 * np.pi * np.cumsum(f * 1.51) / RATE)
        return [(0.0, x * np.sin(np.pi * t / 2.4) ** 0.6 * 0.4), (0.0, noise(rng, 2.4, 600, 4000) * np.sin(np.pi * t / 2.4) * 0.3)], 2.6, dict(room=2.6, wet=0.45)
    if c == "crack":  # a structural crack running through the building
        return [(0.0, mix(thud(rng, 1.8, 35 * v, 2.5), hit(rng, 0.3, 200, 5000, 14) * 0.8)), (0.05, rattle(rng, 1.2, 40, 400, 3000) * 0.3)], 2.2, dict(room=3.0, wet=0.45, hi=5000)
    if c == "glass":  # lab glass ticking and cracking
        pings = [(rng.uniform(0, 0.25), ring(0.3, [(rng.uniform(2500, 4500) * v, 0.5)], 18) * 0.5) for _ in range(4)]
        return pings + [(0.0, hit(rng, 0.05, 3000, 9000, 100))], 0.7, dict(room=1.2, wet=0.3)
    raise ValueError(c)


def build(c):
    for k in (1, 2):
        rng = np.random.default_rng(CUES.index(c) * 37 + k)
        parts, d, kw = cue(c, rng, 1.0 + (k - 1.5) * 0.08)
        out(f"{c}_{k}", parts, d, seed=k, **kw)


if __name__ == "__main__":
    for c in (sys.argv[1:] or CUES):
        build(c)
