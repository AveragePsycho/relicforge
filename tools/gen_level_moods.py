"""Synthesises each Backrooms level's own mood sounds (polish package P6). Until now every level borrowed vanilla's
cave mood (ambient.cave), so the Hotel and the School sounded like a mineshaft. Each level now has three takes of
something happening out of sight on that floor, heard from a distance: a door far off in the Lobby, a lift chime in the
Hotel, a locker in the School, a pipe knocking in the Boiler Rooms. Mono, so the game can place them; the client plays
them from a spot 8-28 blocks away (client/backrooms/LevelScore), and each is filtered and wet to sound far.

  mood/<level>_1..3

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_level_moods.py [level ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, exp_env, tone, bells, thud, fit  # noqa: E402

LEVELS = ["lobby", "pool_rooms", "hotel", "mall", "school", "parkade", "library", "boiler_rooms", "research_floor",
          "off_plan"]


def mix(*xs):
    """Sums signals of different lengths."""
    n = max(len(x) for x in xs)
    return sum(np.pad(x, (0, n - len(x))) for x in xs)


def hit(rng, d, lo, hi, k):
    """A short struck noise: a click, a knock, a slam's crack."""
    return noise(rng, d, lo, hi) * exp_env(d, k)


def creak(rng, d, f0, f1, rough=0.6):
    """Wood or a hinge under load: a pitched, stuttering rub."""
    t = t_(d)
    f = np.linspace(f0, f1, len(t)) * (1 + 0.04 * np.sin(2 * np.pi * 7 * t))
    ph = 2 * np.pi * np.cumsum(f) / RATE
    stutter = (np.sin(2 * np.pi * rng.uniform(18, 30) * t) > rng.uniform(-0.2, 0.4)).astype(float)
    stutter = filt(stutter, None, 120)
    body = np.sign(np.sin(ph)) * 0.4 + np.sin(ph * 2) * 0.3
    return filt(body * (0.4 + rough * stutter), 150, 2500) * np.sin(np.pi * t / d)


def rattle(rng, d, rate, lo, hi):
    """Loose metal shaking: many tiny hits."""
    x = np.zeros(n_(d))
    at = 0.0
    while at < d - 0.03:
        i = n_(at)
        m = min(n_(0.02), len(x) - i)
        x[i:i + m] += noise(rng, 0.02, lo, hi)[:m] * exp_env(0.02, 160)[:m] * rng.uniform(0.3, 1)
        at += rng.exponential(1 / rate)
    return x * np.sin(np.pi * t_(d) / d) ** 0.5


def ring(d, freqs, k):
    t = t_(d)
    return sum(a * np.sin(2 * np.pi * f * t) * np.exp(-t * k * (1 + i * 0.4)) for i, (f, a) in enumerate(freqs))


def far(name, parts, d, *, hi=2200, lo=60, room=1.6, wet=0.45, seed=1, rms=-24):
    """Lays the parts out, takes the top off (distance), and puts it down a long space."""
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, lo, hi), at)
    buf = reverb(buf, room, wet, seed, min(hi, 4000), predelay=0.03)
    save("mood/" + name, buf, rms_db=rms, mono=True)


def steps(rng, n, gap, lo, hi, k=40, f=90):
    return [(i * gap * rng.uniform(0.9, 1.1), mix(thud(rng, 0.2, f, k) * 0.6, hit(rng, 0.2, lo, hi, k))) for i in range(n)]


def build(level):
    rng = np.random.default_rng(LEVELS.index(level) * 31 + 7)
    for k in (1, 2, 3):
        name = f"{level}_{k}"
        if level == "lobby":
            if k == 1:  # a heavy door, a long way off
                far(name, [(0.0, thud(rng, 1.2, 48, 5)), (0.02, hit(rng, 0.3, 200, 1500, 25))], 2.0, hi=900, room=2.2)
            elif k == 2:  # a ballast giving out and catching: tick, buzz, pop
                b = tone(1.0, 120, 120, "sq") * 0.15 * np.sin(np.pi * t_(1.0)) ** 0.3
                far(name, [(0.0, hit(rng, 0.05, 1500, 6000, 200)), (0.1, b + noise(rng, 1.0, 2000, 5000) * 0.05),
                           (1.15, hit(rng, 0.08, 800, 5000, 90))], 1.6, hi=4000, room=1.2, wet=0.35)
            else:  # someone walking on carpet, two rooms over, then stopping
                far(name, steps(rng, 5, 0.55, 80, 700, 50, 70), 3.4, hi=700, room=1.4)
        elif level == "pool_rooms":
            if k == 1:  # one drip into a still pool, ringing off tile
                p = [(i * 0.9, ring(0.25, [(rng.uniform(900, 1400), 1)], 30)) for i in range(3)]
                far(name, p, 2.6, hi=5000, room=2.8, wet=0.55)
            elif k == 2:  # a splash somewhere: something got in, or out
                s = noise(rng, 0.9, 300, 4000) * np.exp(-t_(0.9) * 5) * (1 + 0.5 * np.sin(2 * np.pi * 9 * t_(0.9)))
                far(name, [(0.0, s), (0.05, thud(rng, 0.4, 70, 10) * 0.5)], 2.6, hi=3000, room=3.0, wet=0.6)
            else:  # the filter gulping
                far(name, [(i * 0.17 + rng.uniform(0, 0.05), ring(0.12, [(rng.uniform(160, 340), 1)], 25)) for i in range(9)],
                    2.4, hi=1800, room=2.4, wet=0.5)
        elif level == "hotel":
            if k == 1:  # a lift arriving on another floor
                far(name, [(0.0, bells(1.8, 1046.5, k=2.2) * 0.5), (0.35, bells(1.8, 830.6, k=2.2) * 0.5)], 2.6, hi=3500, room=1.8)
            elif k == 2:  # a room door latching shut down the corridor
                far(name, [(0.0, hit(rng, 0.06, 1500, 6000, 150)), (0.08, thud(rng, 0.5, 75, 14)),
                           (0.1, hit(rng, 0.15, 400, 3000, 40))], 1.5, hi=1800, room=1.6)
            else:  # the dumbwaiter rattling up its shaft
                r = rattle(rng, 2.2, 22, 600, 4000) * np.linspace(0.6, 1, n_(2.2))
                far(name, [(0.0, r), (0.0, creak(rng, 2.2, 90, 130, 0.3) * 0.3), (2.2, hit(rng, 0.2, 200, 2000, 30))],
                    2.8, hi=2500, room=1.4, wet=0.4)
        elif level == "mall":
            if k == 1:  # the PA chime, before an announcement that never comes
                far(name, [(0.0, bells(1.6, 784.0, k=2.5) * 0.5), (0.45, bells(1.6, 659.3, k=2.5) * 0.5),
                           (0.9, bells(2.0, 523.3, k=2.0) * 0.5)], 3.2, hi=3200, lo=300, room=3.2, wet=0.6)
            elif k == 2:  # a trolley rolling on its own
                far(name, [(0.0, rattle(rng, 2.6, 35, 1000, 5000) * 0.7 + filt(rng.standard_normal(n_(2.6)), 60, 300) * 0.4
                            * np.sin(np.pi * t_(2.6) / 2.6))], 3.0, hi=3000, room=2.6, wet=0.55)
            else:  # a shop's roller shutter coming down
                s = rattle(rng, 1.8, 60, 400, 3000) + creak(rng, 1.8, 70, 55, 0.4) * 0.3
                far(name, [(0.0, s), (1.8, mix(thud(rng, 0.6, 60, 9), hit(rng, 0.3, 300, 3000, 25)))], 2.8, hi=2600, room=2.8, wet=0.55)
        elif level == "school":
            if k == 1:  # a locker slammed
                far(name, [(0.0, mix(hit(rng, 0.4, 300, 4500, 18), ring(0.6, [(420, 0.4), (1130, 0.2), (2210, 0.1)], 9))),
                           (0.03, thud(rng, 0.3, 90, 16))], 2.2, hi=3000, room=2.2, wet=0.55)
            elif k == 2:  # a chair dragged across a classroom floor
                far(name, [(0.0, creak(rng, 0.9, 380, 300, 0.9)), (1.2, creak(rng, 0.5, 340, 280, 0.9) * 0.7)], 2.1,
                    hi=2600, room=1.5, wet=0.4)
            else:  # the bell, two corridors away, cut short
                b = tone(1.3, 1900, 1900, "sq") * (np.sin(2 * np.pi * 22 * t_(1.3)) > 0) * 0.3
                far(name, [(0.0, mix(filt(b, 700, 3000), ring(1.3, [(950, 0.3)], 2) * 0.4))], 2.4, hi=2400, lo=500, room=2.4, wet=0.5)
        elif level == "parkade":
            if k == 1:  # a car door, a deck below
                far(name, [(0.0, mix(thud(rng, 0.7, 55, 8), hit(rng, 0.2, 200, 2000, 30)))], 2.6, hi=1000, room=3.0, wet=0.6)
            elif k == 2:  # an alarm being locked: two chirps
                c = tone(0.12, 2600, 2900, "sq") * 0.3
                far(name, [(0.0, c), (0.2, c)], 2.4, hi=3200, lo=600, room=3.0, wet=0.55)
            else:  # tyres turning on painted concrete
                t = t_(1.4)
                sq = np.sin(2 * np.pi * np.cumsum(np.linspace(900, 1300, len(t)) * (1 + 0.03 * np.sin(2 * np.pi * 13 * t))) / RATE)
                far(name, [(0.0, (sq * 0.3 + noise(rng, 1.4, 600, 3000) * 0.3) * np.sin(np.pi * t / 1.4))], 3.0, hi=2500, room=3.2, wet=0.6)
        elif level == "library":
            if k == 1:  # a book falling off a shelf
                far(name, [(0.0, hit(rng, 0.05, 1000, 4000, 80) * 0.5), (0.35, mix(thud(rng, 0.4, 110, 22), hit(rng, 0.2, 300, 2500, 35)))],
                    1.6, hi=1500, room=1.2, wet=0.35)
            elif k == 2:  # a shelf settling
                far(name, [(0.0, creak(rng, 1.4, 160, 120, 0.8)), (1.6, creak(rng, 0.6, 140, 110, 0.8) * 0.6)], 2.6,
                    hi=1300, room=1.2, wet=0.35)
            else:  # pages turning, somebody reading
                p = [(i * 1.1 + rng.uniform(0, 0.3), noise(rng, 0.25, 1500, 7000) * np.sin(np.pi * t_(0.25) / 0.25) ** 2 * 0.6)
                     for i in range(3)]
                far(name, p, 3.8, hi=1500, room=1.0, wet=0.3)
        elif level == "boiler_rooms":
            if k == 1:  # the pipes knocking
                p = [(i * rng.uniform(0.18, 0.4), mix(ring(0.5, [(rng.uniform(220, 320), 1), (rng.uniform(700, 900), 0.4)], 10),
                          hit(rng, 0.05, 500, 3000, 90))) for i in range(5)]
                far(name, [(sum(q[0] for q in p[:i + 1]), q[1]) for i, q in enumerate(p)], 2.8, hi=2200, room=2.0, wet=0.5)
            elif k == 2:  # steam let off somewhere
                s = noise(rng, 2.2, 1500, 8000) * np.minimum(1, t_(2.2) * 8) * np.exp(-t_(2.2) * 1.2)
                far(name, [(0.0, s)], 2.6, hi=3500, room=2.0, wet=0.45)
            else:  # a valve groaning under pressure
                far(name, [(0.0, creak(rng, 1.8, 70, 95, 0.5) + ring(1.8, [(64, 0.5)], 1) * 0.5)], 2.8, hi=900, room=2.4, wet=0.5)
        elif level == "research_floor":
            if k == 1:  # a keycard reader accepting someone
                far(name, [(0.0, tone(0.08, 1760) * 0.4), (0.12, tone(0.16, 2349) * 0.4),
                           (0.4, noise(rng, 0.8, 800, 6000) * np.exp(-t_(0.8) * 4) * 0.4)], 2.0, hi=6000, room=1.4, wet=0.4)
            elif k == 2:  # a servo turning to look
                t = t_(1.0)
                w = np.sin(2 * np.pi * np.cumsum(np.interp(t, [0, 0.5, 1], [300, 520, 380])) / RATE) * np.sin(np.pi * t)
                far(name, [(0.0, w * 0.4 + filt(np.sign(w), 1000, 4000) * 0.05)], 1.8, hi=5000, room=1.2, wet=0.35)
            else:  # a sealed door cycling
                far(name, [(0.0, noise(rng, 1.0, 300, 3000) * np.exp(-t_(1.0) * 3)), (0.9, thud(rng, 0.5, 65, 12))], 2.2,
                    hi=2500, room=1.6, wet=0.45)
        elif level == "off_plan":
            if k == 1:  # a door, but backwards
                d = thud(rng, 1.2, 48, 5)[::-1]
                far(name, [(0.0, d)], 2.0, hi=900, room=2.6, wet=0.6)
            elif k == 2:  # a chime that bends down out of tune
                t = t_(2.4)
                c = np.sin(2 * np.pi * np.cumsum(np.linspace(880, 610, len(t))) / RATE) * np.exp(-t * 1.6)
                far(name, [(0.0, c * 0.5)], 3.0, hi=3000, room=3.4, wet=0.6)
            else:  # footsteps that don't keep time
                p = steps(rng, 6, 0.4, 80, 700, 50, 70)
                far(name, [(at * (1 + 0.5 * i * i / 25), s) for i, (at, s) in enumerate(p)], 4.0, hi=700, room=2.4, wet=0.5)


if __name__ == "__main__":
    for lv in (sys.argv[1:] or LEVELS):
        build(lv)
