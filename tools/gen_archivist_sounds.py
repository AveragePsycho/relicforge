"""Synthesises the Archivist finale's own cues (polish package P6). The fight's sounds were all vanilla (the Warden's
heartbeat, the Ravager's roar, a beacon), so its subtitles named other mobs at the climax. These are the Archivist's:
paper, ink, bindings, seals and a whispering throat, matching its voice (gen_head_voices.py archivist). Two takes each,
mono, so they place in the world; archivist/ArchivistSounds plays them where the fight used the vanilla ones.

  archivist/<cue>_1..2   for cue in CUES

Deterministic. Needs numpy and ffmpeg (libvorbis): python3 tools/gen_archivist_sounds.py [cue ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, save  # noqa: E402
from gen_element_sounds import n_, t_, noise, exp_env, tone, bells, thud  # noqa: E402
from gen_level_moods import mix, hit, creak, rattle, ring  # noqa: E402
from gen_leviathan_sounds import moan, groan  # noqa: E402
from gen_head_voices import whisper  # noqa: E402

CUES = ["heartbeat", "pages", "burst", "seal_wake", "seal_mark", "tome", "strike", "press", "roar", "seal_sleep",
        "quill", "inhale", "bellow", "recoil", "ward", "ink"]


def pages(rng, d, rate=12.0, lo=1500, hi=8000):
    """Paper: many short flutters."""
    x = np.zeros(n_(d))
    at = 0.0
    while at < d - 0.05:
        m = n_(0.05)
        i = n_(at)
        x[i:i + m] += (rng.standard_normal(m) * np.exp(-np.arange(m) / RATE * 50))[:max(0, min(m, len(x) - i))] * rng.uniform(0.3, 1)
        at += rng.exponential(1 / rate)
    return filt(x, lo, hi)


def drone(d, f, rise=True):
    """A seal's choir-ish drone: a few detuned partials gliding up (waking) or down (sleeping)."""
    t = t_(d)
    g = np.linspace(0.8, 1.0, len(t)) if rise else np.linspace(1.0, 0.7, len(t))
    x = sum(a * np.sin(2 * np.pi * np.cumsum(f * r * g * (1 + 0.003 * i)) / RATE) for i, (r, a) in enumerate(((1, 1), (1.5, 0.5), (2, 0.4), (3.01, 0.2))))
    return x * np.sin(np.pi * t / d) ** (0.7 if rise else 1.3)


def out(name, parts, d, room=1.4, wet=0.3, seed=1, hi=9000, rms=-18):
    buf = np.zeros((2, n_(d + 0.1)))
    for at, sig in parts:
        place(buf, filt(sig, 35, hi), at)
    buf = reverb(buf, room, wet, seed, 5000, predelay=0.02)
    save("archivist/" + name, buf, rms_db=rms, mono=True)


def cue(c, rng, v):
    if c == "heartbeat":  # the Witness body's heart: two dry thumps through a ream of paper
        beat = lambda: mix(thud(rng, 0.45, 42 * v, 9), pages(rng, 0.2, 40, 600, 3000) * 0.25)
        return [(0.0, beat()), (0.28, beat() * 0.7)], 1.2, dict(room=1.0, wet=0.2, hi=2500)
    if c == "pages":  # a storm of pages turning over
        p = pages(rng, 1.4, 26) * np.sin(np.pi * t_(1.4) / 1.4) ** 0.6
        return [(0.0, p)], 1.6, dict(room=1.6, wet=0.3)
    if c == "burst":  # an ink-charged blast: a low boom, a slap, and paper raining down
        boom = mix(thud(rng, 1.6, 38 * v, 3.5), noise(rng, 1.2, 60, 1800) * exp_env(1.2, 4) * 0.8)
        return [(0.0, boom), (0.0, hit(rng, 0.2, 400, 6000, 25)), (0.3, pages(rng, 1.4, 18) * 0.35 * np.linspace(1, 0, n_(1.4)))], 2.0, dict(room=2.4, wet=0.35)
    if c == "seal_wake":  # a seal opening: the drone rises, a bell under it
        return [(0.0, drone(2.0, 196 * v, True) * 0.5), (1.4, bells(1.8, 392 * v, k=2.0) * 0.4)], 3.2, dict(room=2.8, wet=0.45)
    if c == "seal_mark":  # a glyph inked into a seal: a bright ping with a pen-stroke
        return [(0.0, bells(1.0, 1174.7 * v, k=4.0) * 0.4), (0.0, noise(rng, 0.18, 2500, 9000) * np.sin(np.pi * t_(0.18) / 0.18) * 0.3)], 1.4, dict(room=1.6, wet=0.35)
    if c == "tome":  # a heavy book set down
        return [(0.0, mix(thud(rng, 0.5, 85 * v, 14), hit(rng, 0.15, 300, 3000, 40) * 0.6)), (0.02, pages(rng, 0.15, 60) * 0.25)], 0.9, dict(room=0.9, wet=0.2)
    if c == "strike":  # the Archivist's blow landing: weight, a crack, ink spray
        return [(0.0, mix(thud(rng, 0.7, 50 * v, 7), hit(rng, 0.25, 250, 5000, 22))), (0.05, noise(rng, 0.4, 1200, 6000) * exp_env(0.4, 9) * 0.4)], 1.1, dict(room=1.4, wet=0.25)
    if c == "press":  # a binding press coming down
        return [(0.0, creak(rng, 0.25, 90 * v, 70 * v, 0.4) * 0.3), (0.22, mix(thud(rng, 0.8, 55 * v, 8), ring(1.2, [(330 * v, 0.4), (910 * v, 0.2)], 4)))], 1.6, dict(room=1.6, wet=0.3)
    if c == "roar":  # the throat: a whispered roar over a huge low groan, pages shaking
        return [(0.0, moan([(0, 70 * v), (0.4, 95 * v), (1, 50 * v)], 2.4, rng, 9, ((300, 1.0), (900, 0.5)), 0.3) * 0.5),
                (0.0, whisper(rng, 2.2, ((900, 1.0), (2600, 0.7)), 0.5) * 0.6), (0.2, pages(rng, 1.8, 20) * 0.25)], 2.8, dict(room=2.2, wet=0.35)
    if c == "seal_sleep":  # a seal closing: the drone falls away
        return [(0.0, drone(2.2, 220 * v, False) * 0.5)], 2.8, dict(room=2.6, wet=0.45)
    if c == "quill":  # a quill scratching, fast
        t = t_(0.9)
        s = noise(rng, 0.9, 2500, 9000) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * rng.uniform(9, 14) * t))) * np.sin(np.pi * t / 0.9)
        return [(0.0, s * 0.5)], 1.1, dict(room=0.8, wet=0.2)
    if c == "inhale":  # drawing breath for the blast: pages sucked in, a rising whisper
        w = whisper(rng, 1.4, ((700, 1.0), (2200, 0.6)), 0.6) * np.linspace(0.2, 1, n_(1.4))
        return [(0.0, w * 0.6), (0.0, pages(rng, 1.4, 30) * np.linspace(0, 0.5, n_(1.4)))], 1.6, dict(room=1.8, wet=0.35)
    if c == "bellow":  # lower and longer than the roar
        return [(0.0, moan([(0, 55 * v), (0.3, 70 * v), (1, 38 * v)], 3.2, rng, 6, ((260, 1.0), (700, 0.4)), 0.25) * 0.6),
                (0.1, whisper(rng, 2.8, ((700, 1.0), (2000, 0.6)), 0.4) * 0.45), (0.0, groan(60 * v, 45 * v, 3.0, rng) * 0.15)], 3.6, dict(room=2.8, wet=0.4)
    if c == "recoil":  # it's hurt: a sharp whispered gasp and torn paper
        return [(0.0, whisper(rng, 0.5, ((1300, 1.0), (3200, 0.7))) * 0.7), (0.0, noise(rng, 0.3, 1000, 7000) * exp_env(0.3, 12) * 0.5)], 0.8, dict(room=1.4, wet=0.3)
    if c == "ward":  # a blow turned on a hard binding: leather and brass
        return [(0.0, mix(hit(rng, 0.2, 400, 4000, 30), ring(0.8, [(620 * v, 0.4), (1580 * v, 0.2)], 7)))], 1.0, dict(room=1.2, wet=0.25)
    if c == "ink":  # wet ink spattering
        p = [(rng.uniform(0, 0.3), ring(0.08, [(rng.uniform(300, 700), 1)], 50) * 0.5) for _ in range(5)]
        return p + [(0.0, noise(rng, 0.3, 200, 2500) * exp_env(0.3, 14) * 0.4)], 0.7, dict(room=0.9, wet=0.2)
    raise ValueError(c)


def build(c):
    for k in (1, 2):
        rng = np.random.default_rng(CUES.index(c) * 41 + k)
        parts, d, kw = cue(c, rng, 1.0 + (k - 1.5) * 0.08)
        out(f"{c}_{k}", parts, d, seed=k, **kw)


if __name__ == "__main__":
    for c in (sys.argv[1:] or CUES):
        build(c)
