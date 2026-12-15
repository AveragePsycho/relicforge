#!/usr/bin/env python3
"""The Bloom's sounds (outbreak thread G): growth blocks, city ambience, the Bloomed's voices by stage, the Blind's pod
rattle, the answering calls that carry a district's alert, and the infected player's cough. The reel Jams approved
(2026-12-15, v2: "uncanny, I love it") cut into game sounds. Voices are source-filter (tools/bloom_voice.py: jittery
glottal pulses through gliding formants), textures are excited resonators and noise grains.

Deterministic. Needs numpy, scipy and ffmpeg (libvorbis). Run from the repo root:
python3 tools/gen_bloom_sounds.py   -> sounds/bloom/**.ogg and the bloom.* events in sounds.json
"""
import json, os, sys
from collections import OrderedDict
import numpy as np
sys.path.insert(0, os.path.dirname(__file__))
from gen_dimension_music import RATE, filt, reverb, place, env, save
from gen_element_sounds import n_, t_, noise, exp_env, thud
from gen_level_moods import mix, hit, creak, rattle
from gen_leviathan_sounds import moan
import bloom_voice as V

SOUNDS_JSON = os.path.join(os.path.dirname(__file__), '..', 'src/main/resources/assets/relicforge/sounds.json')


def lfo(d, f, depth, rng, base=1.0):
    return base + depth * np.sin(2 * np.pi * f * t_(d) + rng.uniform(0, 6))


def smooth_noise(rng, d, rate):
    """slow random curve 0..1"""
    k = max(2, int(d * rate) + 2)
    pts = rng.uniform(0, 1, k)
    return np.interp(np.linspace(0, k - 1, n_(d)), np.arange(k), pts)


def wind(rng, d, lo=100, hi=900, gust=0.25):
    return noise(rng, d, lo, hi) * (0.4 + smooth_noise(rng, d, gust) * 0.9)


def drip(rng, f=None):
    f = f or rng.uniform(900, 2200)
    d = 0.12; t = t_(d)
    return np.sin(2 * np.pi * f * t * (1 + 0.6 * t / d)) * exp_env(d, 45) * 0.6


def scatter(rng, d, rate, make, gain=1.0, pans=1.0):
    """[(at, sig, pan)] events at Poisson times"""
    ev = []
    at = rng.uniform(0, 1 / rate)
    while at < d:
        ev.append((at, make() * gain * rng.uniform(0.4, 1), rng.uniform(-pans, pans)))
        at += rng.exponential(1 / rate)
    return ev


def breath(rng, d, f=(500, 1500), rasp=0.0):
    t = t_(d)
    b = noise(rng, d, f[0], f[1]) * np.sin(np.pi * t / d) ** 1.5
    if rasp:
        b *= 1 + rasp * np.sin(2 * np.pi * rng.uniform(25, 45) * t)
    return b


def breathing(rng, d, period=3.6, f=(400, 1400), rasp=0.0, gain=1.0):
    x = np.zeros(n_(d)); at = rng.uniform(0, period)
    while at < d - 1.6:
        for part, ln, g in ((0, period * 0.38, 0.7), (period * 0.42, period * 0.45, 1.0)):
            s = breath(rng, ln, f, rasp) * g
            i = n_(at + part); m = min(len(s), len(x) - i)
            if m > 0: x[i:i + m] += s[:m]
        at += period * rng.uniform(0.9, 1.15)
    return x * gain


def voice(points, d, rng, form=((700, 1.0), (1200, 0.6), (2600, 0.25)), rat=0.0, wet=0.35, breathy=0.3):
    v = moan(points, d, rng, rattle=rat or 18, formants=form, sweep=0.15)
    v = v / (np.abs(v).max() + 1e-9)
    if not rat:
        v = moan(points, d, rng, rattle=1e-3, formants=form, sweep=0.15); v = v / (np.abs(v).max() + 1e-9)
    b = sum(noise(rng, d, c * 0.8, c * 1.25) * g for c, g in form) * breathy
    return (v + b * np.sin(np.pi * t_(d) / d)) * env(n_(d), 0.04, d * 0.3)


def gurgle(rng, d, rate=14):
    x = np.zeros(n_(d)); at = 0
    while at < d - 0.08:
        s = noise(rng, 0.06, 200, rng.uniform(600, 1400)) * np.sin(np.pi * t_(0.06) / 0.06)
        i = n_(at); x[i:i + len(s)] += s[:len(x) - i] * rng.uniform(0.3, 1)
        at += rng.exponential(1 / rate)
    return x


def pod_rattle(rng, d, rate=40):
    """dry seed pods shaken: the Blind's tier rattle (papery, not a click)"""
    return rattle(rng, d, rate, 2500, 7000) * 0.8 + rattle(rng, d, rate * 0.5, 900, 2600) * 0.5


def puff(rng, d=0.5, lo=300, hi=3500):
    return noise(rng, d, lo, hi) * exp_env(d, 9) * (1 - np.exp(-t_(d) * 200))


def squish(rng, d=0.3, f=500):
    t = t_(d)
    return noise(rng, d, f * 0.5, f * 3) * (1 + 0.8 * np.sin(2 * np.pi * rng.uniform(12, 22) * t)) * np.sin(np.pi * t / d) ** 0.8


def rustle(rng, d, rate=60):
    return rattle(rng, d, rate, 1500, 6000) * 0.6 + noise(rng, d, 2000, 7000) * smooth_noise(rng, d, 6) * 0.15


# ---------------------------------------------------------------- the call --

def call(rng, pitch=1.0, kind='district'):
    """The answering call: a rising hollow hoot that breaks into a wet rattle on the fall. ~1.6 s."""
    p = pitch
    if kind == 'fruiting':
        pts = [(0, 70 * p), (0.25, 95 * p), (0.6, 88 * p), (1, 55 * p)]
        v = voice(pts, 3.2, rng, ((300, 1.0), (650, 0.7), (1500, 0.25)), rat=22, breathy=0.2)
        return mix(v, puff(rng, 0.9, 150, 1500) * 0.5, np.pad(gurgle(rng, 1.2, 18) * 0.3, (n_(1.8), 0)))
    pts = [(0, 140 * p), (0.35, 230 * p), (0.55, 215 * p), (1, 120 * p)]
    v = voice(pts, 1.7, rng, ((520, 1.0), (980, 0.7), (2400, 0.2)), breathy=0.35)
    r = np.pad(gurgle(rng, 0.7, 22) * np.linspace(0, 1, n_(0.7)) * 0.5, (n_(0.95), 0))
    return mix(v, r)


def distant(sig, dist, room=2.2, seed=1):
    """dist 0..1: louder/brighter near, darker and wetter far"""
    hi = 5000 * (1 - dist) + 700 * dist
    s = filt(sig, 60, hi) * (1.0 - 0.8 * dist)
    st = np.stack([s, s])
    st = reverb(st, room, 0.25 + 0.5 * dist, seed, bright=2500)
    return st.mean(axis=0)


# ------------------------------------------------------------------------------------------------ helpers

def stereo(d):
    return np.zeros((2, n_(d)))


def loop(st, d, xfade=2.0):
    """A seamless loop of d seconds from a piece at least d + xfade long: its tail crossfaded into its head."""
    L, X = n_(d), n_(xfade)
    out = st[:, :L].copy()
    a = np.linspace(0, 1, X)
    out[:, :X] = st[:, :X] * a + st[:, L:L + X] * (1 - a)
    return out


def mono(x):
    return x.mean(axis=0) if x.ndim == 2 else x


def dry(x, room=0.8, wet=0.18, seed=1):
    """a little room on a mono positional sound (the world adds the rest)"""
    st = reverb(np.stack([x, x]), room, wet, seed)
    return st.mean(axis=0)


OUT = []   # (event, [files], subtitle or None, kind) kind: 'block'|'ambient'|'voice'|'call'|'cough'


def out(event, files, subtitle, kind='block', stream=False):
    OUT.append((event, files, subtitle, kind, stream))


def write(name, x, rms_db=-20.0, mono_=True):
    save('bloom/' + name, x, rms_db=rms_db, mono=mono_)
    return 'relicforge:bloom/' + name


# ------------------------------------------------------------------------------------------------ blocks

def blocks():
    files = []
    for i in range(3):
        rng = np.random.default_rng(10 + i)
        d = rng.uniform(0.7, 1.1)
        x = rustle(rng, d, rng.uniform(70, 110)) * np.sin(np.pi * t_(d) / d) ** 0.6
        files.append(write(f'block/curtain_rustle_{i}', dry(x, seed=i), -24))
    out('bloom.curtain_rustle', files, 'subtitles.relicforge.bloom.curtain_rustle')

    files = []
    for i in range(2):
        rng = np.random.default_rng(20 + i)
        x = mix(squish(rng, 0.25, 500 * rng.uniform(0.85, 1.15)) * 0.9, puff(rng, 1.0, 200, 3000) * 0.8, thud(rng, 0.4, 70, 14) * 0.4)
        files.append(write(f'block/sac_burst_{i}', dry(x, seed=20 + i), -17))
    out('bloom.sac_burst', files, 'subtitles.relicforge.bloom.sac_burst')

    files = []
    for i in range(2):
        rng = np.random.default_rng(30 + i)
        x = mix(hit(rng, 0.05, 300, 2000, 60) * 0.5, puff(rng, 0.7, 400, 5000) * 0.7)
        files.append(write(f'block/puffball_pop_{i}', dry(x, seed=30 + i), -18))
    out('bloom.puffball_pop', files, 'subtitles.relicforge.bloom.puffball_pop')

    rng = np.random.default_rng(40)
    x = rattle(rng, 1.4, 30, 400, 1500) * np.linspace(0.2, 1, n_(1.4)) * 0.5 + noise(rng, 1.4, 2500, 8000) * np.linspace(0, 0.2, n_(1.4))
    out('bloom.stalk_flare', [write('block/stalk_flare', dry(x, seed=40), -21)], 'subtitles.relicforge.bloom.stalk_flare')
    rng = np.random.default_rng(41)
    hiss = noise(rng, 2.2, 1500, 8000) * np.concatenate([np.ones(n_(0.4)), np.exp(-np.linspace(0, 4, n_(2.2) - n_(0.4)))])
    x = hiss * 0.6 + puff(rng, 2.2, 200, 2500) * 0.6
    out('bloom.stalk_vent', [write('block/stalk_vent', dry(x, seed=41), -17)], 'subtitles.relicforge.bloom.stalk_vent')


def traps():
    """v3 (Jams V3 A): the traps and lantern caps. Deepened and unsynthed like the voices (Jams 2026-12-15):
    throats are the source-filter voices of bloom_voice, everything else physical (fibre creak, sacs, bubbles)."""
    files = []
    for i in range(2):   # tripstrand: a taut fibre snaps, the host it was rooted in lets out a strained throat cry, beads rattle after
        rng = np.random.default_rng(50 + i)
        p = rng.uniform(0.92, 1.08)
        snap = filt(V.creak(rng, 0.09, (260, 700, 1900), (400, 900), dry=0.5), 120, 6000) * np.linspace(1, 0.2, n_(0.09))
        cry = V.voice(rng, 1.1, [(0, 170 * p), (0.2, 260 * p), (0.55, 290 * p), (1.1, 140 * p)],
                      [(0, 520, 900, 2300), (0.3, 650, 1050, 2400), (1.1, 430, 780, 2200)],
                      breath=0.9, jitter=0.12, fry=0.3, breaks=0.2, rough=0.8)
        x = mix(snap * 0.9, np.pad(cry * 0.75, (n_(0.05), 0)), np.pad(pod_rattle(rng, 0.6) * 0.3, (n_(0.25), 0)))
        files.append(write(f'block/tripstrand_{i}', dry(x, seed=50 + i), -16))
    out('bloom.tripstrand', files, 'subtitles.relicforge.bloom.tripstrand')

    files = []
    for i in range(2):   # spore mine: a dull underfoot thump, then a sac's long heavy exhale with wet pops
        rng = np.random.default_rng(60 + i)
        ex = filt(V.wet_breath(rng, 1.8, inhale=0.06, depth=1.0), 60, 2200)
        x = mix(thud(rng, 0.5, 55, 10) * 0.8, squish(rng, 0.3, 260) * 0.6, np.pad(ex * 0.9, (n_(0.04), 0)),
                np.pad(filt(V.bubbles(rng, 1.0, 7), 150, 2500) * np.linspace(1, 0, n_(1.0)) * 0.35, (n_(0.3), 0)))
        files.append(write(f'block/spore_mine_{i}', dry(x, seed=60 + i), -15))
    out('bloom.spore_mine', files, 'subtitles.relicforge.bloom.spore_mine')

    files = []
    for i in range(2):   # snare: root loops cinch: fibre drawn tight, a slow wet creak
        rng = np.random.default_rng(70 + i)
        k = rng.uniform(0.9, 1.1)
        cr = filt(V.creak(rng, 0.7, (140 * k, 330 * k, 800 * k), (25, 70), dry=0.05), 60, 3000)
        x = mix(cr * 0.75, squish(rng, 0.45, 220) * 0.6, filt(rustle(rng, 0.5, 90), None, 2200) * 0.3)
        files.append(write(f'block/snare_{i}', dry(x, seed=70 + i), -18))
    out('bloom.snare', files, 'subtitles.relicforge.bloom.snare')

    rng = np.random.default_rng(80)   # crier swell: flesh stretching, a low throat filling with air
    d = 1.0
    hum = V.voice(rng, d, [(0, 48), (1, 78)], [(0, 320, 650, 2000), (1, 420, 760, 2100)],
                  breath=0.7, jitter=0.1, fry=0.6, rough=0.5) * np.linspace(0.15, 1, n_(d))
    inh = filt(V.wet_breath(rng, d, inhale=0.95, depth=1.0), 60, 1800)
    x = mix(hum * 0.6, inh * 0.5, squish(rng, d, 240) * 0.45, gurgle(rng, d, 8) * 0.2)
    out('bloom.crier_swell', [write('block/crier_swell', dry(x, seed=80), -19)], 'subtitles.relicforge.bloom.crier_swell')

    files = []
    for i in range(2):   # crier cry: a wavering howl from a swollen throat that breaks into a wet rattle; carries far
        rng = np.random.default_rng(90 + i)
        p = rng.uniform(0.94, 1.06)
        pts = [(0, 95 * p), (0.25, 200 * p), (0.8, 180 * p), (1.3, 215 * p), (2.2, 90 * p)]
        v = V.voice(rng, 2.2, pts, [(0, 520, 880, 2300), (0.4, 700, 1100, 2450), (1.4, 640, 1000, 2400), (2.2, 420, 760, 2150)],
                    breath=0.8, jitter=0.09, shimmer=0.35, fry=0.35, breaks=0.15, rough=0.7, wet=0.12)
        r = np.pad(gurgle(rng, 0.8, 16) * np.linspace(0, 1, n_(0.8)) * 0.4, (n_(1.5), 0))
        x = mix(v, r)
        files.append(write(f'block/crier_cry_{i}', dry(x, room=1.4, wet=0.3, seed=90 + i), -14))
    out('bloom.crier_cry', files, 'subtitles.relicforge.bloom.crier_cry')

    files = []
    for i in range(2):   # lantern pop: a soft wet sac pop, a drop and a few sinking bubbles of glowing spores
        rng = np.random.default_rng(100 + i)
        x = mix(squish(rng, 0.12, 420) * 0.7, thud(rng, 0.15, 400, 140) * 0.4, np.pad(V.drip(rng) * 0.4, (n_(0.03), 0)),
                np.pad(filt(V.bubbles(rng, 0.7, 12), 200, 3000) * np.linspace(1, 0, n_(0.7)) * 0.3, (n_(0.06), 0)))
        files.append(write(f'block/lantern_pop_{i}', dry(x, seed=100 + i), -20))
    out('bloom.lantern_pop', files, 'subtitles.relicforge.bloom.lantern_pop')


# ------------------------------------------------------------------------------------------------ ambience
# Loops, stereo, played by the client where the player stands (G6 A: in place of the cave ambience).

LOOP = 24.0


def a_street_day(rng, d):
    b = stereo(d)
    place(b, wind(rng, d, 90, 700) * 0.5, 0, -0.3); place(b, wind(rng, d, 120, 900) * 0.5, 0, 0.3)
    place(b, rustle(rng, d, 25) * 0.25, 0, 0.5)
    for at, s, p in scatter(rng, d - 1, 0.5, lambda: np.sin(2 * np.pi * rng.uniform(4200, 6000) * t_(0.6)) * (np.sin(2 * np.pi * 38 * t_(0.6)) > 0) * env(n_(0.6), 0.05, 0.2) * 0.06):
        place(b, s, at, p)
    for at in (5.2, 5.6, 16.8, 17.1):
        place(b, filt(hit(rng, 0.12, 200, 1800, 30), None, 1500) * 0.35, at, -0.7)
    return reverb(b, 1.2, 0.2, 2)


def a_street_day_ashen(rng, d):
    b = stereo(d)
    place(b, wind(rng, d, 200, 1600) * 0.45, 0, -0.4); place(b, wind(rng, d, 250, 2200) * 0.4, 0, 0.4)
    place(b, noise(rng, d, 3000, 9000) * smooth_noise(rng, d, 1.5) * 0.08, 0, 0)
    for at in (4.0, 13.5, 19.0):
        place(b, rattle(rng, 1.2, 50, 1200, 5000) * 0.35, at, rng.uniform(-0.6, 0.6))
    return reverb(b, 1.0, 0.18, 3)


def a_street_night(rng, d):
    b = stereo(d)
    place(b, wind(rng, d, 60, 400) * 0.5, 0, 0)
    steps = np.zeros(n_(d))
    for at in np.cumsum(rng.uniform(0.25, 0.6, 90)):
        if at < d - 0.2:
            s = filt(hit(rng, 0.15, 80, 600, 25), None, 500)
            i = n_(at); steps[i:i + len(s)] += s[:len(steps) - i] * rng.uniform(0.2, 0.6) * (0.3 + smooth_noise(rng, 0.01, 1)[0])
    place(b, distant(steps, 0.7, seed=4) * 0.5, 0, -0.5)
    place(b, distant(voice([(0, 120), (0.5, 105), (1, 90)], 2.2, rng, rat=14), 0.85, seed=5) * 0.5, 13.0, 0.6)
    return b


def a_indoor_turned(rng, d):
    b = stereo(d)
    place(b, wind(rng, d, 60, 260) * 0.3, 0, 0)
    for at, s, p in scatter(rng, d - 0.5, 0.7, lambda: V.drip(rng)): place(b, s * 0.35, at, p)
    for at in (4.3, 14.0):
        place(b, filt(V.creak(rng, 1.1, (95, 240, 610), (15, 45)), None, 2500) * 0.3, at, -0.4)
    place(b, filt(V.creak(rng, 0.5, (140, 330, 900), (25, 60)), None, 2500) * 0.15, 19.6, 0.5)
    return reverb(b, 1.4, 0.35, 6)


def a_indoor_rooted(rng, d):
    b = a_indoor_turned(rng, d)[:, :n_(d)] * 0.7
    for at in (1.0, 7.8, 12.4, 18.9):
        place(b, filt(V.creak(rng, rng.uniform(0.6, 1.0), (380, 900, 2100), (60, 140), dry=0.05), 200, 4500) * 0.16, at, rng.uniform(-0.7, 0.7))
    for at in np.arange(0.3, d - 3.5, 3.6):
        place(b, filt(V.wet_breath(rng, rng.uniform(2.6, 3.2), 0.45), 60, 2500) * 0.3, at, 0.3)
    return b


def a_indoor_fruiting(rng, d):
    b = stereo(d)
    t = t_(d)
    drone = (np.sin(2 * np.pi * 55 * t) + 0.5 * np.sin(2 * np.pi * 82.5 * t * 1.003) + 0.3 * filt(rng.standard_normal(n_(d)), 40, 200)) * lfo(d, 1 / 13, 0.3, rng)
    place(b, drone * 0.18, 0, 0)
    for k in range(5):
        place(b, V.breathing(rng, d, rng.uniform(3.2, 4.6), (300, 1200), 0.3) * 0.2, 0, rng.uniform(-0.8, 0.8))
    for at, s, p in scatter(rng, d - 1, 0.5, lambda: puff(rng, 0.6)): place(b, s * 0.3, at, p)
    return reverb(b, 1.6, 0.35, 7)


def a_underground(rng, d):
    b = stereo(d)
    place(b, filt(rng.standard_normal(n_(d)), 20, 70) * 1.2 * lfo(d, 1 / 12, 0.4, rng), 0, 0)
    for at, s, p in scatter(rng, d - 0.5, 1.2, lambda: drip(rng, rng.uniform(600, 1400))): place(b, s * 0.35, at, p)
    place(b, pod_rattle(rng, 1.4, 30) * 0.15, 9.5, 0.6)
    return reverb(b, 4.5, 0.55, 8, bright=2200)


def a_hospital(rng, d):
    b = stereo(d)
    place(b, wind(rng, d, 80, 300) * 0.2, 0, 0)
    for at in np.arange(0.5, d - 1.5, 2.6):
        place(b, mix(squish(rng, 1.0, 220) * 0.5, thud(rng, 0.6, 50, 8) * 0.3), at, -0.4)
    for at in np.arange(1.7, d - 1.5, 3.1):
        place(b, squish(rng, 1.1, 260) * 0.4, at, 0.5)
    for at, s, p in scatter(rng, d - 0.5, 0.5, lambda: drip(rng, 2500)): place(b, s * 0.2, at, p)
    return reverb(b, 2.4, 0.45, 9, bright=4500)


def a_industrial(rng, d):
    b = stereo(d)
    place(b, creak(rng, 2.0, 60, 48, 0.4) * 0.3, 0.6, -0.5)
    place(b, creak(rng, 1.5, 70, 55, 0.5) * 0.25, 11.5, 0.6)
    place(b, creak(rng, 2.2, 52, 40, 0.4) * 0.22, 18.0, -0.2)
    for at, s, p in scatter(rng, d - 0.5, 0.4, lambda: drip(rng, rng.uniform(1500, 2500))): place(b, s * 0.2, at, p)
    return reverb(b, 2.8, 0.4, 10, bright=3000)


def a_military(rng, d):
    b = stereo(d)
    t = t_(d)
    whistle = np.sin(2 * np.pi * (880 + 40 * smooth_noise(rng, d, 0.5)) * t) * smooth_noise(rng, d, 0.4) * 0.04
    place(b, wind(rng, d, 150, 1200) * 0.45 + whistle, 0, 0)
    for at in np.cumsum(rng.uniform(0.15, 0.9, 40)):
        if at < d - 0.3:
            place(b, filt(hit(rng, 0.1, 150, 2500, 35), None, 2500) * 0.3 * (0.4 + smooth_noise(rng, 0.01, 1)[0]), at, 0.5)
    return reverb(b, 1.0, 0.2, 11)


AMBIENT = [('street_day', a_street_day), ('street_day_ashen', a_street_day_ashen), ('street_night', a_street_night),
           ('indoor_turned', a_indoor_turned), ('indoor_rooted', a_indoor_rooted), ('indoor_fruiting', a_indoor_fruiting),
           ('underground', a_underground), ('hospital', a_hospital), ('industrial', a_industrial), ('military', a_military)]


def ambience():
    for i, (name, f) in enumerate(AMBIENT):
        rng = np.random.default_rng(200 + i)
        st = f(rng, LOOP + 3.0)
        st = loop(st, LOOP, 2.0)
        # Stereo beds play round the listener like music, not at a spot, so they live with the music (core.StereoSoundsTest).
        save(f'music/bloom_ambient/{name}', st, rms_db=-25, mono=False)
        path = f'relicforge:music/bloom_ambient/{name}'
        out(f'bloom.ambient.{name}', [path], None, 'ambient', stream=True)


# ------------------------------------------------------------------------------------------------ voices
# Per stage: idle, alert (sees you), attack, hurt, death. Fruiting's alert is the call itself. The Blind rattle.

def turned(rng, kind):
    if kind == 'idle':
        b = V.breathing(rng, 3.2, 1.2, (550, 1700), 0.35) * 0.6
        sob = V.voice(rng, 0.8, [(0, 250 * rng.uniform(0.9, 1.1)), (0.25, 290), (0.8, 180)], [(0, 600, 1100, 2500), (0.8, 450, 900, 2400)], breath=0.9, jitter=0.07, breaks=0.08)
        return mix(b, np.pad(sob * 0.5, (n_(rng.uniform(1.4, 2.2)), 0)))
    if kind == 'alert':
        p = rng.uniform(0.92, 1.08)
        return V.voice(rng, 1.0, [(0, 380 * p), (0.15, 560 * p), (0.6, 520 * p), (1.0, 330 * p)], [(0, 750, 1300, 2700), (0.2, 950, 1500, 2900), (1, 800, 1250, 2600)], breath=0.8, jitter=0.06, shimmer=0.35, breaks=0.03)
    if kind == 'attack':
        p = rng.uniform(0.9, 1.1)
        return V.voice(rng, 0.55, [(0, 170 * p), (0.55, 130 * p)], [(0, 550, 1000, 2400), (0.55, 500, 900, 2300)], breath=1.0, jitter=0.09, fry=0.25, rough=0.4)
    if kind == 'hurt':
        p = rng.uniform(0.95, 1.1)
        return V.voice(rng, 0.35, [(0, 330 * p), (0.1, 420 * p), (0.35, 260 * p)], [(0, 700, 1200, 2600), (0.35, 600, 1000, 2500)], breath=0.9, jitter=0.08, breaks=0.1)
    # death: a long falling moan that breaks into breath
    v = V.voice(rng, 1.4, [(0, 300), (0.3, 340), (1.4, 120)], [(0, 700, 1200, 2600), (1.4, 450, 850, 2300)], breath=0.9, jitter=0.08, fry=0.3, breaks=0.06)
    return mix(v, np.pad(V.breath(rng, 0.9, (400, 1100)) * 0.4, (n_(1.2), 0)))


def rooted(rng, kind):
    if kind == 'idle':
        b = V.breathing(rng, 3.4, 1.7, (320, 1100), 0.8) * 0.6
        cr = filt(V.creak(rng, 0.6, (380, 900, 2100), (60, 140), dry=0.05), 200, 4500) * 0.25
        return mix(b, np.pad(cr, (n_(rng.uniform(0.8, 2.0)), 0)))
    if kind == 'alert':
        p = rng.uniform(0.92, 1.08)
        return V.voice(rng, 1.3, [(0, 130 * p), (0.4, 190 * p), (1.3, 105 * p)], [(0, 450, 850, 2300), (0.5, 600, 1000, 2400), (1.3, 420, 800, 2200)], breath=0.8, jitter=0.08, fry=0.3, rough=0.7)
    if kind == 'attack':
        p = rng.uniform(0.9, 1.1)
        bark = V.voice(rng, 0.6, [(0, 120 * p), (0.6, 85 * p)], [(0, 500, 900, 2300), (0.6, 400, 750, 2200)], breath=1.0, jitter=0.1, fry=0.45, rough=0.9)
        return mix(bark, np.pad(filt(V.creak(rng, 0.4, (900, 2100, 4200), (80, 160), dry=0.1), 400, 7000) * 0.25, (n_(0.35), 0)))
    if kind == 'hurt':
        return V.voice(rng, 0.4, [(0, 160), (0.1, 200), (0.4, 110)], [(0, 480, 880, 2300), (0.4, 420, 780, 2200)], breath=0.9, jitter=0.1, fry=0.4, rough=0.8)
    v = V.voice(rng, 1.5, [(0, 150), (0.3, 170), (1.5, 70)], [(0, 480, 880, 2300), (1.5, 380, 700, 2100)], breath=0.9, jitter=0.1, fry=0.5, rough=0.9)
    return mix(v, np.pad(filt(V.creak(rng, 0.8, (380, 900, 2100), (40, 90)), 200, 4000) * 0.35, (n_(1.0), 0)))


def fruiting(rng, kind):
    if kind == 'idle':
        b = V.breathing(rng, 4.0, 3.0, (260, 900), 0.4) * 0.6
        return mix(b, np.pad(puff(rng, 0.7, 200, 1800) * 0.35, (n_(rng.uniform(1.0, 2.5)), 0)), gurgle(rng, 4.0, 6) * 0.08)
    if kind == 'alert':
        return call(rng, rng.uniform(0.92, 1.05), 'fruiting')
    if kind == 'attack':
        p = rng.uniform(0.9, 1.1)
        v = voice([(0, 75 * p), (0.3, 95 * p), (1, 60 * p)], 1.0, rng, ((300, 1.0), (650, 0.7), (1500, 0.25)), rat=22, breathy=0.25)
        return mix(v, puff(rng, 0.8, 150, 1800) * 0.5)
    if kind == 'hurt':
        v = voice([(0, 90), (0.4, 105), (1, 70)], 0.6, rng, ((300, 1.0), (650, 0.7), (1500, 0.25)), rat=20, breathy=0.3)
        return mix(v, gurgle(rng, 0.6, 20) * 0.3)
    v = voice([(0, 80), (0.3, 90), (1, 40)], 2.4, rng, ((300, 1.0), (650, 0.7), (1500, 0.25)), rat=18, breathy=0.25)
    return mix(v, np.pad(puff(rng, 1.6, 120, 1500) * 0.7, (n_(1.2), 0)), np.pad(gurgle(rng, 1.2, 14) * 0.3, (n_(1.6), 0)))


def blind(rng, kind):
    if kind == 'idle':
        return mix(pod_rattle(rng, rng.uniform(0.6, 1.0), 40) * 0.6, np.pad(V.breath(rng, 1.2, (500, 1500)) * 0.3, (n_(0.7), 0)))
    if kind == 'alert':
        # a long listening breath drawn in, then the tiers shaken hard
        br = V.breath(rng, 1.6, (700, 2200)) * np.linspace(0.2, 1, n_(1.6)) * 0.5
        return mix(br, np.pad(pod_rattle(rng, 0.9, 70) * 0.8, (n_(1.5), 0)))
    if kind == 'attack':
        bark = V.voice(rng, 0.5, [(0, 140), (0.5, 95)], [(0, 500, 900, 2300), (0.5, 420, 780, 2200)], breath=1.0, jitter=0.1, fry=0.4, rough=0.8)
        return mix(bark, pod_rattle(rng, 0.5, 80) * 0.5)
    if kind == 'hurt':
        return mix(pod_rattle(rng, 0.4, 90) * 0.7, V.breath(rng, 0.3, (800, 2000)) * 0.4)
    return mix(pod_rattle(rng, 1.6, 35) * np.linspace(1, 0, n_(1.6)) * 0.6, V.voice(rng, 1.2, [(0, 130), (1.2, 70)], [(0, 480, 880, 2300), (1.2, 380, 700, 2100)], breath=1.0, jitter=0.1, fry=0.5, rough=0.8) * 0.6)


VOICES = [('turned', turned), ('rooted', rooted), ('fruiting', fruiting), ('blind', blind)]
KINDS = [('idle', 3, -24), ('alert', 3, -17), ('attack', 3, -17), ('hurt', 2, -18), ('death', 2, -18)]


def voices():
    for si, (stage, f) in enumerate(VOICES):
        for ki, (kind, count, db) in enumerate(KINDS):
            files = []
            for i in range(count):
                rng = np.random.default_rng(1000 + si * 100 + ki * 10 + i)
                x = f(rng, kind)
                files.append(write(f'voice/{stage}_{kind}_{i}', dry(x, 0.8, 0.15, si * 10 + i), db))
            out(f'bloom.voice.{stage}.{kind}', files, f'subtitles.relicforge.bloom.voice.{kind}', 'voice')


# ------------------------------------------------------------------------------------------------ calls

def calls():
    files = []
    for i in range(3):
        rng = np.random.default_rng(300 + i)
        files.append(write(f'call/stir_{i}', distant(call(rng, rng.uniform(0.92, 1.08)), 0.45, seed=20 + i), -18))
    out('bloom.call.stir', files, 'subtitles.relicforge.bloom.call.stir', 'call')

    files = []
    for i in range(2):
        rng = np.random.default_rng(310 + i)
        d = 6.0
        x = np.zeros(n_(d + 2))
        for k, (at, dist, pit) in enumerate(((0.0, 0.5, 1.0), (1.6, 0.6, 0.94), (2.7, 0.65, 1.08), (4.1, 0.55, 0.98))):
            c = distant(call(rng, pit * rng.uniform(0.97, 1.03)), dist, seed=30 + k + 10 * i)
            j = n_(at); m = min(len(c), len(x) - j); x[j:j + m] += c[:m] * rng.uniform(0.6, 1.0)
        files.append(write(f'call/answer_{i}', x, -17))
    out('bloom.call.answer', files, 'subtitles.relicforge.bloom.call.answer', 'call')

    files = []
    for i in range(2):
        rng = np.random.default_rng(320 + i)
        d = 9.0
        x = np.zeros(n_(d + 2))
        at, k = 0.0, 0
        while at < d - 1.5:
            dist = max(0.3, 0.9 - at / 12)
            c = distant(call(rng, rng.uniform(0.85, 1.15)), dist, seed=40 + k + 50 * i)
            j = n_(at); m = min(len(c), len(x) - j); x[j:j + m] += c[:m] * 0.55
            k += 1
            at += max(0.15, 0.9 - at * 0.1) * rng.uniform(0.6, 1.2)
        rumble = filt(rng.standard_normal(len(x)), 30, 260) * np.clip(np.arange(len(x)) / n_(d), 0, 1) ** 1.2
        feet = np.zeros(len(x))
        for at2 in np.cumsum(rng.uniform(0.01, 0.05, 600)):
            if at2 < d:
                s = filt(hit(rng, 0.08, 60, 700, 30), None, 700)
                j = n_(at2); feet[j:j + len(s)] += s[:len(feet) - j] * rng.uniform(0.2, 1) * min(1, at2 / d) ** 1.4
        x = x + rumble * 0.8 + feet * 0.3
        x[-n_(2.5):] *= np.linspace(1, 0, n_(2.5))
        files.append(write(f'call/horde_{i}', x, -16))
    out('bloom.call.horde', files, 'subtitles.relicforge.bloom.call.horde', 'call')


# ------------------------------------------------------------------------------------------------ the cough

def cough_burst(rng, d, f0, pitch_fall=0.7, wet=0.0):
    """One cough: a hard glottal onset into a burst of breath through an open throat, voiced at the start."""
    v = V.voice(rng, d, [(0, f0), (d, f0 * pitch_fall)], [(0, 650, 1150, 2500), (d, 550, 1000, 2400)],
                breath=1.6, jitter=0.12, shimmer=0.5, fry=0.35, breaks=0.15, wet=wet, rough=0.3)
    shape = np.exp(-np.linspace(0, 5, n_(d))) * (1 - np.exp(-np.arange(n_(d)) / n_(0.004)))
    burst = V.breath(rng, d, (700, 1900)) * shape
    return v * shape * 0.6 + burst * 0.9


def cough():
    files = []
    for i in range(4):
        rng = np.random.default_rng(400 + i)
        f0 = rng.uniform(160, 230)
        n = int(rng.integers(2, 4))
        x = np.zeros(n_(2.6))
        at = 0.05
        for k in range(n):
            d = rng.uniform(0.22, 0.34)
            s = cough_burst(rng, d, f0 * rng.uniform(0.9, 1.1), wet=0.25 if i % 2 else 0.1) * (1.0 - 0.18 * k)
            j = n_(at); x[j:j + len(s)] += s[:len(x) - j]
            at += d + rng.uniform(0.08, 0.2)
        # a wet catch on the way back in
        inh = V.breath(rng, 0.45, (500, 1400)) * 0.25
        j = n_(at + 0.05)
        if j + len(inh) < len(x): x[j:j + len(inh)] += inh
        files.append(write(f'cough_{i}', dry(x, 0.6, 0.12, 400 + i), -17))
    out('bloom.cough', files, 'subtitles.relicforge.bloom.cough', 'cough')


# ------------------------------------------------------------------------------------------------ sounds.json

def sounds_json():
    """Replaces our events in sounds.json in place (each on one line at the end), leaving the rest of the file as written."""
    text = open(SOUNDS_JSON, encoding='utf-8').read()
    names = [e[0] for e in OUT]
    for name in names:
        key = '"' + name + '":'
        i = text.find('\n  ' + key)
        if i < 0:
            continue
        j = text.index('{', i)
        depth, k = 0, j
        while True:
            if text[k] == '{': depth += 1
            elif text[k] == '}':
                depth -= 1
                if depth == 0: break
            k += 1
        k += 1
        # take the entry and the comma that joins it to its neighbour
        rest = text[k:]
        if rest.lstrip().startswith(','):
            k += len(rest) - len(rest.lstrip()) + 1
            text = text[:i] + text[k:]
        else:
            before = text[:i].rstrip()
            assert before.endswith(',')
            text = before[:-1] + text[k:]
    entries = []
    for event, files, sub, kind, stream in OUT:
        entry = OrderedDict()
        if sub:
            entry['subtitle'] = sub
        sounds = []
        for path in files:
            snd = OrderedDict(name=path)
            if stream:
                snd['stream'] = True
            if kind == 'call':
                snd['attenuation_distance'] = 64
            sounds.append(snd)
        entry['sounds'] = sounds
        entries.append(f'  "{event}": {json.dumps(entry)}')
    text = text.rstrip()
    assert text.endswith('}')
    text = text[:-1].rstrip() + ',\n' + ',\n'.join(entries) + '\n}\n'
    json.loads(text)
    open(SOUNDS_JSON, 'w', encoding='utf-8').write(text)


def main():
    if sys.argv[1:] == ['traps']:   # only the v3 traps (leaves every other file as it is)
        traps()
        sounds_json()
        print(len(OUT), 'events')
        return
    blocks()
    traps()
    ambience()
    voices()
    calls()
    cough()
    sounds_json()
    print(len(OUT), 'events')


if __name__ == '__main__':
    main()
