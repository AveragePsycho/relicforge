"""Synthesises a sound signature for the cornerstones that sounded alike (polish package P6, audit 09 #5). Prism,
Mindlink, Looking-Glass, Dreamwalker, Barrier Arts, Nullspace and Covenant all spoke in the same amethyst chimes and
beacon hums, so they told the player nothing and their subtitles read "Amethyst chimes". Each now has three sounds of
its own: a cast (the power taking hold), a pulse (it working) and an end (it letting go). Two takes each, mono.

  cornerstone/<name>_{cast,pulse,end}_1..2

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_cornerstone_sounds.py [name ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, exp_env, tone, bells, thud  # noqa: E402
from gen_level_moods import mix, hit, ring  # noqa: E402
from gen_head_voices import whisper  # noqa: E402

NAMES = ["prism", "mindlink", "glass", "dream", "barrier", "nullspace", "covenant"]
MOMENTS = ["cast", "pulse", "end"]


def sine(d, f0, f1=None):
    return tone(d, f0, f1 or f0)


def ringmod(x, f):
    return x * np.sin(2 * np.pi * f * t_(len(x) / RATE))


def music_box(d, f):
    return ring(d, [(f, 1), (f * 2.0, 0.35), (f * 3.97, 0.12)], 5)


def out(name, parts, d, room=1.4, wet=0.35, seed=1, rms=-19):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, 40, 11000), at)
    buf = reverb(buf, room, wet, seed, 7000, predelay=0.015)
    save("cornerstone/" + name, buf, rms_db=rms, mono=True)


def sound(n, m, rng, v):
    t = t_
    if n == "prism":  # refracted light: bright arpeggiated glass
        if m == "cast":
            return [(i * 0.05, bells(0.6, f * v, k=7) * 0.35) for i, f in enumerate((1318.5, 1661.2, 1975.5, 2637.0))], 0.9, {}
        if m == "pulse":
            return [(0.0, mix(bells(0.5, 2093 * v, k=8) * 0.3, bells(0.5, 2093 * v * 1.007, k=8) * 0.3))], 0.7, {}
        return [(i * 0.04, bells(0.4, f * v, k=9) * 0.3) for i, f in enumerate((2637.0, 1975.5, 1661.2, 1318.5, 987.8))] + \
               [(0.0, hit(rng, 0.2, 3000, 10000, 25) * 0.3)], 0.9, {}
    if n == "mindlink":  # a thought carried: hollow ring-modulated tones and a breath of whisper
        if m == "cast":
            s = ringmod(sine(0.7, 300 * v, 900 * v) * np.sin(np.pi * t(0.7) / 0.7), 37)
            return [(0.0, s * 0.4), (0.1, whisper(rng, 0.5, ((1400, 1.0), (3000, 0.6))) * 0.2)], 1.0, {}
        if m == "pulse":
            return [(0.0, sine(0.35, 660 * v) * exp_env(0.35, 9) * (1 + 0.6 * np.sin(2 * np.pi * 18 * t(0.35))) * 0.35)], 0.6, {}
        return [(0.0, ringmod(sine(0.4, 900 * v, 200 * v) * exp_env(0.4, 6), 53) * 0.45), (0.0, hit(rng, 0.04, 2000, 8000, 120) * 0.4)], 0.7, {}
    if n == "glass":  # the mirror: reversed swells, a wet-finger glass, a crack
        if m == "cast":
            sw = (noise(rng, 0.6, 3000, 10000) * np.linspace(0, 1, n_(0.6)) ** 2)
            return [(0.0, sw * 0.4), (0.6, bells(0.6, 1760 * v, k=6) * 0.35)], 1.3, dict(room=1.8, wet=0.4)
        if m == "pulse":
            s = sine(0.8, 1046.5 * v) * np.sin(np.pi * t(0.8) / 0.8) * (1 + 0.15 * np.sin(2 * np.pi * 5 * t(0.8)))
            return [(0.0, s * 0.3)], 1.0, {}
        return [(0.0, mix(hit(rng, 0.3, 2000, 10000, 15), ring(0.8, [(2400 * v, 0.2), (3700 * v, 0.15)], 7))),
                (0.05, hit(rng, 0.2, 1500, 9000, 25) * 0.5)], 1.1, {}
    if n == "dream":  # a music box half-heard, slowing as it lets go
        if m == "cast":
            p = [(i * 0.18, music_box(0.8, f * v) * 0.3) for i, f in enumerate((783.99, 987.77, 1174.66, 987.77))]
            return p + [(0.0, noise(rng, 1.2, 300, 2000) * np.sin(np.pi * t(1.2) / 1.2) * 0.08)], 1.6, dict(room=2.2, wet=0.45)
        if m == "pulse":
            return [(0.0, music_box(0.7, 1174.66 * v) * 0.3), (0.0, whisper(rng, 0.5, ((800, 1.0), (2000, 0.5))) * 0.1)], 0.9, dict(room=2.0, wet=0.45)
        rate = np.linspace(1.0, 0.35, n_(1.2))  # a tape slowing: notes bend down
        x = sum(np.sin(2 * np.pi * np.cumsum(f * v * rate) / RATE) * np.exp(-((t(1.2) - i * 0.25) % 1.2) * 4) for i, f in enumerate((987.77, 783.99, 659.25)))
        return [(0.0, x * np.linspace(1, 0, n_(1.2)) * 0.3)], 1.5, dict(room=2.2, wet=0.45)
    if n == "barrier":  # a ward: a hum that locks, thrums and gives
        if m == "cast":
            hum = (sine(0.8, 110 * v, 165 * v) + 0.5 * sine(0.8, 220 * v, 330 * v)) * np.linspace(0, 1, n_(0.8))
            return [(0.0, hum * 0.35), (0.75, mix(hit(rng, 0.12, 500, 5000, 50), thud(rng, 0.3, 80 * v, 14) * 0.6))], 1.2, {}
        if m == "pulse":
            return [(0.0, (sine(0.5, 165 * v) + 0.4 * sine(0.5, 330 * v)) * np.sin(np.pi * t(0.5) / 0.5) * (1 + 0.5 * np.sin(2 * np.pi * 9 * t(0.5))) * 0.35)], 0.7, {}
        return [(0.0, (sine(0.6, 165 * v, 60 * v) * np.linspace(1, 0, n_(0.6))) * 0.4), (0.0, hit(rng, 0.25, 800, 7000, 18) * 0.4)], 0.9, {}
    if n == "nullspace":  # absence: sound drawn out of the air, then the air coming back
        if m == "cast":
            suck = noise(rng, 0.7, 200, 6000)[::-1] * np.linspace(0, 1, n_(0.7)) ** 3
            return [(0.0, suck * 0.5), (0.7, thud(rng, 0.5, 40 * v, 9) * 0.7)], 1.3, dict(room=0.6, wet=0.15)
        if m == "pulse":
            return [(0.0, filt(hit(rng, 0.08, 100, 2000, 60), None, 900) * 0.6), (0.0, sine(0.2, 55 * v) * exp_env(0.2, 15) * 0.5)], 0.4, dict(room=0.5, wet=0.1)
        return [(0.0, noise(rng, 0.4, 300, 8000) * exp_env(0.4, 10) * 0.5), (0.0, thud(rng, 0.3, 70 * v, 18) * 0.4)], 0.7, dict(room=1.2, wet=0.3)
    if n == "covenant":  # a pact: a held chord, a small bell, the chord settling
        chord = lambda d, fs: sum(sine(d, f * v) * 0.25 for f in fs) * np.sin(np.pi * t(d) / d) ** 0.6
        if m == "cast":
            return [(0.0, chord(1.4, (261.63, 329.63, 392.0, 523.25))), (0.5, bells(1.2, 1046.5 * v, k=3) * 0.3)], 1.8, dict(room=2.4, wet=0.45)
        if m == "pulse":
            return [(0.0, bells(0.9, 1568 * v, k=4) * 0.3)], 1.1, dict(room=2.0, wet=0.4)
        return [(0.0, chord(1.4, (392.0, 311.13, 261.63, 196.0)) * np.linspace(1, 0.3, n_(1.4)))], 1.7, dict(room=2.4, wet=0.45)
    raise ValueError(n)


def build(n):
    for m in MOMENTS:
        for k in (1, 2):
            rng = np.random.default_rng(NAMES.index(n) * 59 + MOMENTS.index(m) * 7 + k)
            parts, d, kw = sound(n, m, rng, 1.0 + (k - 1.5) * 0.06)
            out(f"{n}_{m}_{k}", parts, d, seed=k, **kw)


if __name__ == "__main__":
    for n in (sys.argv[1:] or NAMES):
        build(n)
