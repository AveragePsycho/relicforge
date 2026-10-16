"""Synthesises the Leviathan's own call and the Abyss's own music (polish pass, Leviathan to the Department Head bar).
Until now the call was two vanilla sounds pitched down (subtitled "Elder Guardian curses" and "Warden roars") and the
Abyss borrowed the Pool Rooms' music.

  backrooms/leviathan_call_1  the call: a pressure "whump", then a long moan that falls a fifth, a throat-rattle in its
                              upper partials and a groan of bent metal under it (the building lodged in it). Mono,
                              so it carries and places.
  backrooms/leviathan_call_2  the same voice, rising first and then falling further.
  music/abyss_reservoir       the Abyss: a low D drone that breathes with the pump (the wrap is the pump), muffled
                              bells far below, and now and then something huge calling a long way off.
  music/abyss_sounding        the Abyss: sonar-like pings and their echoes over a slow, low D dorian pad; the depth
                              is being measured, by something.

Deterministic. Needs numpy and ffmpeg (libvorbis), and borrows gen_dimension_music.py's plumbing:
python3 tools/gen_leviathan_sounds.py [name ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, m2f, filt, reverb, place, env, save, bell, pad  # noqa: E402


def glide(points, n):
    """A pitch curve (Hz) through (time 0..1, Hz) points, eased between them."""
    t = np.linspace(0, 1, n)
    xs = [p[0] for p in points]
    ys = np.log([p[1] for p in points])
    return np.exp(np.interp(t, xs, ys))


def moan(points, dur, rng, rattle=18.0, formants=((320, 1.0), (760, 0.5)), sweep=0.35):
    """A huge voice: a harmonic stack on a gliding pitch, shaped by two slowly moving formants, a rattle in the top."""
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    f = glide(points, n) * (1 + 0.004 * np.sin(2 * np.pi * 4.3 * t))
    phase = 2 * np.pi * np.cumsum(f) / RATE
    move = 1 + sweep * np.sin(np.pi * t / dur) - sweep * 0.5
    x = np.zeros(n)
    k = 1
    while k <= 40:
        hk = f * k
        a = np.zeros(n)
        for centre, gain in formants:
            c = centre * move
            a += gain / (1 + ((hk - c) / (c * 0.45)) ** 2)
        a *= 1 / k ** 0.6
        if k >= 5:
            a *= 1 + 0.6 * np.sin(2 * np.pi * rattle * t + rng.uniform(0, 6))  # the throat-rattle
        x += a * np.sin(k * phase + rng.uniform(0, 6))
        k += 1
    return x * env(n, 0.5, dur * 0.45)


def groan(f0, f1, dur, rng):
    """Bent metal: inharmonic partials sliding together, rough."""
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    x = np.zeros(n)
    for r, a in ((1, 1.0), (1.47, 0.6), (2.31, 0.4), (3.62, 0.25)):
        f = np.linspace(f0, f1, n) * r * (1 + 0.01 * rng.standard_normal(n).cumsum() / np.sqrt(n))
        x += a * np.sin(2 * np.pi * np.cumsum(f) / RATE)
    x *= 1 + 0.5 * filt(rng.standard_normal(n), None, 30)
    return x * env(n, 0.8, dur * 0.5)


def whump(rng, length=1.2):
    n = int(length * RATE)
    t = np.arange(n) / RATE
    x = np.sin(2 * np.pi * 34 * t * (1 + 0.8 * np.exp(-t * 6))) * np.exp(-t * 3.5)
    x += filt(rng.standard_normal(n), None, 200) * np.exp(-t * 9) * 0.6
    return x


def bubbles(rng, dur, rate=6.0):
    """A stream of small bubbles rising: short pitched blips."""
    n = int(dur * RATE)
    x = np.zeros(n)
    at = 0.0
    while at < dur - 0.1:
        f = rng.uniform(500, 1400)
        m = int(0.05 * RATE)
        tt = np.arange(m) / RATE
        blip = np.sin(2 * np.pi * f * tt * (1 + 2.5 * tt)) * np.exp(-tt * 70)
        i = int(at * RATE)
        x[i:i + m] += blip[:max(0, min(m, n - i))] * rng.uniform(0.2, 0.6)
        at += rng.exponential(1 / rate)
    return x


def underwater(st, seed, wet=0.7, seconds=5.0):
    return reverb(filt(st, 25, 1600), seconds, wet, seed, 1200, 0.06)


# ---- the call ------------------------------------------------------------------------------------------

def call(name, points, seed, dur=6.5):
    rng = np.random.default_rng(seed)
    buf = np.zeros((2, int((dur + 1.5) * RATE)))
    place(buf, whump(rng) * 0.7, 0.0)
    place(buf, moan(points, dur, rng) * 0.55, 0.25)
    place(buf, moan([(p, f * 2.003) for p, f in points], dur * 0.9, rng, rattle=23, formants=((900, 0.6),)) * 0.12, 0.45)
    place(buf, groan(points[0][1] * 1.9, points[-1][1] * 1.6, dur * 0.8, rng) * 0.1, 0.9)
    place(buf, bubbles(rng, dur * 0.7, 9) * 0.05, 1.0)
    buf = underwater(buf, seed + 1, 0.55, 3.5)
    save(name, buf, rms_db=-15, mono=True)


def leviathan_call_1():
    call("backrooms/leviathan_call_1", [(0, 58), (0.18, 62), (0.7, 41), (1, 38)], 31_01)


def leviathan_call_2():
    call("backrooms/leviathan_call_2", [(0, 46), (0.3, 66), (0.55, 60), (1, 34)], 31_02, dur=7.5)


# ---- the music -----------------------------------------------------------------------------------------

def abyss_reservoir():
    rng = np.random.default_rng(31_10)
    total = 104
    n = int(total * RATE)
    t = np.arange(n) / RATE
    buf = np.zeros((2, n))
    # The pump: a D drone with its fifth, breathing in and out on an eleven-second cycle.
    breath = 0.55 + 0.45 * np.sin(2 * np.pi * t / 11.0 - np.pi / 2) ** 2
    drone = (np.sin(2 * np.pi * m2f(38) * t) + 0.5 * np.sin(2 * np.pi * m2f(45) * t + 1) + 0.25 * np.sin(2 * np.pi * m2f(50) * t + 2))
    drone = filt(drone * breath * env(n, 10, 14), 25, 400) * 0.35
    place(buf, drone, 0, 0.0)
    low = pad([m2f(50), m2f(53), m2f(57)], total - 6, 14, 16, rng, top=600, detune=0.003)
    place(buf, filt(low, 60, 450) * 0.12, 3, 0.0)
    # Bells far below, muffled by everything over them: D minor pentatonic, low and slow.
    pitches = (62, 65, 67, 69, 72, 57, 60)
    at = 8.0
    while at < total - 14:
        m = pitches[rng.integers(len(pitches))]
        place(buf, filt(bell(m2f(m), 7.0, rng.uniform(0.25, 0.4)), None, 900), at, rng.uniform(-0.7, 0.7))
        at += rng.uniform(4.0, 9.0)
    # Something calling a long way off, twice.
    for at, pts in ((30.0, [(0, 52), (0.3, 58), (1, 39)]), (72.0, [(0, 44), (0.4, 60), (1, 36)])):
        v = filt(moan(pts, 7.0, rng), None, 500) * 0.12
        place(buf, v, at, rng.uniform(-0.8, 0.8))
    place(buf, bubbles(rng, total - 10, 0.8) * 0.02, 4)
    buf = underwater(buf, 31_11, 0.7, 7.0)
    save("music/abyss_reservoir", buf, rms_db=-23)


def abyss_sounding():
    rng = np.random.default_rng(31_20)
    total = 92
    buf = np.zeros((2, int(total * RATE)))
    chords = ((38, 45, 50, 53, 57), (36, 43, 50, 52, 57), (41, 48, 50, 55, 57), (38, 45, 52, 53, 59))  # D dorian, low
    for i, ch in enumerate(chords * 2):
        if i * 11 >= total - 14:
            break
        p = pad([m2f(m) for m in ch], 15, 6, 7, rng, top=700, detune=0.003)
        place(buf, filt(p, 40, 500) * 0.16, i * 11, 0.0)

    def ping(f, length=3.5):
        m = int(length * RATE)
        tt = np.arange(m) / RATE
        return np.sin(2 * np.pi * f * tt) * np.exp(-tt * 1.6) * np.minimum(1, tt / 0.004)

    at = 6.0
    notes = (74, 81, 74, 77, 74, 81, 86, 74)
    i = 0
    while at < total - 12:
        f = m2f(notes[i % len(notes)])
        side = rng.uniform(-0.6, 0.6)
        place(buf, ping(f) * 0.32, at, side)
        for k, (d, g) in enumerate(((1.4, 0.14), (2.9, 0.06))):  # its echoes, off something far away
            place(buf, filt(ping(f), None, 1800) * g, at + d + rng.uniform(-0.1, 0.1), -side * (0.5 + 0.3 * k))
        at += rng.uniform(6.5, 10.0)
        i += 1
    buf = underwater(buf, 31_21, 0.65, 6.0)
    save("music/abyss_sounding", buf, rms_db=-23)


PIECES = {f.__name__: f for f in (leviathan_call_1, leviathan_call_2, abyss_reservoir, abyss_sounding)}

if __name__ == "__main__":
    for name in sys.argv[1:] or PIECES:
        PIECES[name]()
