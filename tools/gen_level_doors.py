"""Synthesises each Backrooms level's own door sounds (polish package P6). Every door in the Backrooms used vanilla's
iron door, so a Lobby office door and a Boiler Rooms bulkhead sounded the same. Each level's doors now sound like what
they are: a hollow office door in the Lobby, a push-bar fire door in the Parkade, a wheel-locked bulkhead in the
Boiler Rooms, a wired-glass classroom door in the School. Two takes each of opening and closing, mono, close-miked
with a little of the level's room.

  door/<level>_open_1..2, door/<level>_close_1..2

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_level_doors.py [level ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, tone, thud  # noqa: E402
from gen_level_moods import mix, hit, creak, rattle, ring  # noqa: E402

LEVELS = ["lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library", "abyss", "off_plan"]


def latch(rng, k=1.0):
    """A door handle's latch: a two-part metal click."""
    return mix(hit(rng, 0.03, 1800 * k, 8000, 260) * 0.7, np.pad(hit(rng, 0.04, 1200 * k, 6000, 200), (n_(0.05), 0)))


def slab(rng, f, k, crack_hi=2500):
    """A door meeting its frame: the body's thump and the wood or metal's crack."""
    return mix(thud(rng, 0.5, f, k), hit(rng, 0.2, 200, crack_hi, 30) * 0.6)


def out(name, parts, d, room=0.5, wet=0.18, seed=3, hi=9000, rms=-19):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, 40, hi), at)
    buf = reverb(buf, room, wet, seed, 5000, predelay=0.01)
    save("door/" + name, buf, rms_db=rms, mono=True)


def door(level, opening, rng, v):
    """The parts of one take. v nudges each take's pitch a little."""
    if level == "lobby":  # hollow-core office door
        return ([(0.0, latch(rng, v)), (0.12, creak(rng, 0.45, 210 * v, 170 * v, 0.4) * 0.25)] if opening else
                [(0.0, slab(rng, 95 * v, 14)), (0.0, latch(rng, v) * 0.6)]), 1.0, dict(room=0.6, wet=0.2)
    if level == "parkade":  # steel fire door with a push bar
        bar = mix(hit(rng, 0.05, 600, 5000, 120), ring(0.5, [(310 * v, 0.4), (870 * v, 0.2)], 12))
        return ([(0.0, bar), (0.15, noise(rng, 0.5, 200, 1500) * np.exp(-t_(0.5) * 5) * 0.4)] if opening else
                [(0.0, mix(slab(rng, 60 * v, 9, 3500), ring(1.0, [(240 * v, 0.5), (690 * v, 0.25)], 5)))]), 1.4, dict(room=1.6, wet=0.35)
    if level == "boiler_rooms":  # bulkhead with a locking wheel
        wheel = rattle(rng, 0.7, 30, 500, 3000) * 0.6 + creak(rng, 0.7, 90 * v, 120 * v, 0.6) * 0.5
        return ([(0.0, wheel), (0.7, hit(rng, 0.1, 400, 3000, 50)), (0.8, creak(rng, 0.8, 70 * v, 55 * v, 0.5) * 0.6)] if opening else
                [(0.0, mix(slab(rng, 50 * v, 7, 2000), ring(1.4, [(180 * v, 0.6), (510 * v, 0.3)], 3))), (0.5, wheel * 0.8)]), 1.8, dict(room=1.4, wet=0.3, hi=6000)
    if level == "pool_rooms":  # aluminium-framed glass door with a rubber seal
        seal = noise(rng, 0.25, 300, 2500) * np.exp(-t_(0.25) * 12) * 0.5
        return ([(0.0, latch(rng, 1.2 * v) * 0.7), (0.05, seal), (0.1, creak(rng, 0.35, 420 * v, 380 * v, 0.9) * 0.3)] if opening else
                [(0.0, mix(hit(rng, 0.15, 800, 7000, 40), ring(0.5, [(1450 * v, 0.2), (2900 * v, 0.1)], 9))), (0.0, seal)]), 1.6, dict(room=2.2, wet=0.45)
    if level == "mall":  # glass shopfront door, closer arm hissing
        hiss = noise(rng, 0.8, 1500, 7000) * np.sin(np.pi * t_(0.8) / 0.8) * 0.2
        return ([(0.0, hit(rng, 0.05, 1500, 7000, 90) * 0.6), (0.05, hiss)] if opening else
                [(0.0, hiss), (0.75, mix(hit(rng, 0.12, 1000, 8000, 50), ring(0.6, [(1700 * v, 0.25), (3400 * v, 0.1)], 8)))]), 1.6, dict(room=2.4, wet=0.4)
    if level == "hotel":  # a heavy room door on a closer, keycard lock
        beep = tone(0.09, 2200 * v) * 0.2
        return ([(0.0, beep), (0.15, hit(rng, 0.05, 900, 5000, 120)), (0.25, latch(rng, 0.9 * v))] if opening else
                [(0.0, slab(rng, 75 * v, 11)), (0.02, latch(rng, 0.9 * v) * 0.5)]), 1.0, dict(room=0.8, wet=0.2, hi=6000)
    if level == "school":  # classroom door with a wired-glass panel
        glass = rattle(rng, 0.25, 90, 2000, 8000) * 0.4
        return ([(0.0, latch(rng, v)), (0.1, creak(rng, 0.5, 260 * v, 220 * v, 0.6) * 0.3)] if opening else
                [(0.0, slab(rng, 90 * v, 13)), (0.03, glass)]), 1.1, dict(room=1.2, wet=0.3)
    if level == "library":  # old panelled wooden door, long creak
        return ([(0.0, latch(rng, 0.8 * v) * 0.6), (0.1, creak(rng, 1.0, 140 * v, 95 * v, 0.9) * 0.6)] if opening else
                [(0.0, creak(rng, 0.4, 110 * v, 100 * v, 0.8) * 0.4), (0.38, slab(rng, 80 * v, 12, 1800))]), 1.5, dict(room=0.9, wet=0.2, hi=5000)
    if level == "abyss":  # a watertight hatch, under water
        return ([(0.0, rattle(rng, 0.5, 25, 300, 1500)), (0.5, thud(rng, 0.9, 45 * v, 5) * 0.8)] if opening else
                [(0.0, thud(rng, 1.2, 40 * v, 4)), (0.0, ring(1.6, [(120 * v, 0.4), (330 * v, 0.2)], 2))]), 2.0, dict(room=2.0, wet=0.45, hi=900)
    if level == "off_plan":  # an office door that hasn't quite worked out what it is
        parts, d, kw = door("lobby", opening, rng, v * 0.82)
        return [(at, s[::-1] if opening else s) for at, s in parts], d + 0.3, dict(room=2.0, wet=0.45)
    raise ValueError(level)


def build(level):
    for opening in (True, False):
        for k in (1, 2):
            rng = np.random.default_rng(LEVELS.index(level) * 53 + (0 if opening else 7) + k)
            parts, d, kw = door(level, opening, rng, 1.0 + (k - 1.5) * 0.08)
            out(f"{level}_{'open' if opening else 'close'}_{k}", parts, d, seed=k, **kw)


if __name__ == "__main__":
    for lv in (sys.argv[1:] or LEVELS):
        build(lv)
