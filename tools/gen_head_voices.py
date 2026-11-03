"""Synthesises the Department Heads' own voices (polish package P6). Until now each Head spoke through a vanilla mob
pitched down (the Custodian was a villager and a wandering trader, the Principal an evoker, the Archivist an enderman),
so players heard a mob they knew. Each Head now has a voice of its own: a formant voice on a gliding pitch, shaped for
its floor, with a texture only it has. The vanilla foley layers (buckets, pistons, bells) stay as they were.

  boss_voice/<head>_ambient_1..2   a call while it works its room
  boss_voice/<head>_hurt_1..2      a short pained bark
  boss_voice/<head>_death          a long falling cry, then its texture dying away

  custodian       Lobby. A tired, wet, nasal moan; a mop-bucket slosh; the troffer buzz in its throat.
  attendant       Parkade. A low engine-idle growl that revs, a muffler rattle.
  foreman         Boiler Rooms. A barrel-chested bellow through steam hiss.
  lifeguard       Pool Rooms. A gargled voice through water, bubbles, a far whistle in it.
  floorwalker     Mall. A smooth, too-pleasant falsetto with a PA chime and its echo.
  night_manager   Hotel. A low breathy whisper with a far bell.
  principal       School. A stern, clipped voice that falls in steps, a chalk squeal in the top.
  archivist       Library. Whispered breath, pages riffled, a sigh.
  leviathan       Abyss. Hurt and death only (its call is gen_leviathan_sounds.py): a drowned roar, metal giving.
  head_of_security Research Floor. A vocoded, buzzing voice, bit-stepped, a radio squelch.

Deterministic. Needs numpy and ffmpeg (libvorbis), and borrows the plumbing of gen_dimension_music.py and the voice of
gen_leviathan_sounds.py: python3 tools/gen_head_voices.py [head ...]"""
import os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_dimension_music import RATE, filt, reverb, place, env, save  # noqa: E402
from gen_leviathan_sounds import moan, groan, bubbles, underwater  # noqa: E402


def noise(rng, dur, lo=None, hi=None):
    return filt(rng.standard_normal(int(dur * RATE)), lo, hi)


def buzz(dur, f=120.0, amount=1.0):
    """Mains buzz: a 120 Hz-ish square-ish tone, its harmonics thinned."""
    t = np.arange(int(dur * RATE)) / RATE
    x = np.sign(np.sin(2 * np.pi * f * t)) * 0.5 + np.sin(2 * np.pi * f * 2 * t) * 0.3
    return filt(x, 200, 3000) * amount


def slosh(rng, dur):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    w = noise(rng, dur, 150, 1400) * (0.5 + 0.5 * np.sin(2 * np.pi * 2.2 * t) ** 2)
    return w * env(n, 0.05, dur * 0.6)


def hiss(rng, dur, lo=2500):
    n = int(dur * RATE)
    return noise(rng, dur, lo, 9000) * env(n, 0.03, dur * 0.7)


def chime(dur, f=880.0):
    t = np.arange(int(dur * RATE)) / RATE
    return (np.sin(2 * np.pi * f * t) + 0.4 * np.sin(2 * np.pi * f * 2.76 * t)) * np.exp(-t * 3)


def bell(dur, f=420.0):
    t = np.arange(int(dur * RATE)) / RATE
    x = sum(a * np.sin(2 * np.pi * f * r * t) for r, a in ((1, 1), (2.0, 0.5), (2.76, 0.4), (5.4, 0.2)))
    return x * np.exp(-t * 1.2)


def squeal(rng, dur, f0=2600, f1=3400):
    n = int(dur * RATE)
    f = np.linspace(f0, f1, n) * (1 + 0.02 * np.sin(2 * np.pi * 31 * np.arange(n) / RATE))
    return np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(n, 0.02, dur * 0.4) * (0.6 + 0.4 * noise(rng, dur, None, 40))


def rattle(rng, dur, rate=28.0):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    return noise(rng, dur, 80, 900) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * rate * t))) * env(n, 0.05, dur * 0.5)


def whisper(rng, dur, formants=((900, 1.0), (2400, 0.6)), sweep=0.25):
    """Breath shaped by moving formants: band-passed noise per formant, swelling and fading."""
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    x = np.zeros(n)
    for c, g in formants:
        band = noise(rng, dur, c * 0.75, c * 1.3)
        x += g * band * (1 + sweep * np.sin(2 * np.pi * rng.uniform(1.5, 3.5) * t))
    return x * env(n, dur * 0.25, dur * 0.5)


def vocode(x, rate=1800):
    """Bit-stepping: holds the signal in blocks and coarsens its levels, a vocoder's look."""
    hold = max(1, int(RATE / rate))
    y = np.repeat(x[::hold], hold)[:len(x)]
    return np.round(y * 12) / 12


def squelch(rng, dur=0.12):
    n = int(dur * RATE)
    return noise(rng, dur, 1200, 6000) * np.exp(-np.arange(n) / RATE * 30)


def mix(dur, parts, wet=0.25, room=1.2, seed=0, bright=4000):
    buf = np.zeros((2, int((dur + 0.4) * RATE)))
    for at, sig in parts:
        place(buf, sig, at)
    return reverb(buf, room, wet, seed, bright) if wet > 0 else buf


# Each Head: (kind) -> mono buffer. Pitch points are (time 0..1, Hz).
def custodian(kind, k, rng):
    form = ((420, 1.0), (1150, 0.8), (2500, 0.25))  # nasal
    if kind == "ambient":
        pts = [(0, 92), (0.4, 98 + 6 * k), (1, 80)]
        return mix(1.8, [(0, moan(pts, 1.6, rng, 9, form, 0.2) * 0.6), (0.1, buzz(1.5, 118) * 0.05 * env(int(1.5 * RATE), 0.3, 0.6)),
                         (0.7 + 0.2 * k, slosh(rng, 0.9) * 0.25)], 0.2, 1.0, 11 + k)
    if kind == "hurt":
        return mix(0.6, [(0, moan([(0, 130 + 15 * k), (1, 96)], 0.5, rng, 14, form, 0.1) * 0.8), (0.05, slosh(rng, 0.3) * 0.3)], 0.15, 0.6, 21 + k)
    return mix(3.0, [(0, moan([(0, 110), (0.3, 104), (1, 52)], 2.6, rng, 11, form, 0.3) * 0.7), (0.4, slosh(rng, 1.6) * 0.3),
                     (0.2, buzz(2.4, 118) * 0.08 * np.linspace(1, 0, int(2.4 * RATE)) ** 2)], 0.3, 1.6, 31)


def attendant(kind, k, rng):
    form = ((300, 1.0), (650, 0.6))
    if kind == "ambient":
        pts = [(0, 48), (0.5, 64 + 6 * k), (1, 46)]
        return mix(1.8, [(0, moan(pts, 1.7, rng, 32, form, 0.15) * 0.6), (0.2, rattle(rng, 1.2, 30 + 6 * k) * 0.2)], 0.3, 1.8, 41 + k, 2500)
    if kind == "hurt":
        return mix(0.6, [(0, moan([(0, 80 + 8 * k), (1, 52)], 0.5, rng, 36, form, 0.1) * 0.8), (0, rattle(rng, 0.3, 40) * 0.3)], 0.25, 1.2, 51 + k, 2500)
    return mix(3.2, [(0, moan([(0, 70), (0.25, 82), (1, 30)], 2.8, rng, 30, form, 0.3) * 0.7), (0.3, rattle(rng, 2.4, 26) * 0.25),
                     (1.6, groan(160, 90, 1.4, rng) * 0.08)], 0.35, 2.2, 61, 2500)


def foreman(kind, k, rng):
    form = ((380, 1.0), (900, 0.7), (2000, 0.3))
    if kind == "ambient":
        pts = [(0, 70), (0.3, 84 + 5 * k), (1, 66)]
        return mix(1.8, [(0, moan(pts, 1.5, rng, 16, form, 0.25) * 0.65), (0.6 + 0.2 * k, hiss(rng, 1.0) * 0.18)], 0.3, 1.6, 71 + k, 3000)
    if kind == "hurt":
        return mix(0.6, [(0, moan([(0, 110 + 12 * k), (1, 74)], 0.5, rng, 20, form, 0.1) * 0.8), (0.02, hiss(rng, 0.4) * 0.2)], 0.25, 1.0, 81 + k, 3000)
    return mix(3.2, [(0, moan([(0, 96), (0.2, 108), (1, 44)], 2.8, rng, 15, form, 0.35) * 0.7), (0.2, hiss(rng, 2.8, 1800) * 0.25)], 0.35, 2.0, 91, 3000)


def lifeguard(kind, k, rng):
    form = ((350, 1.0), (1000, 0.5))
    def wet(x, seed):
        st = underwater(np.stack([x, x]), seed, 0.5, 2.0)
        return st.mean(axis=0)
    if kind == "ambient":
        pts = [(0, 104), (0.5, 116 + 8 * k), (1, 92)]
        x = moan(pts, 1.5, rng, 42, form, 0.3) * 0.6
        x[: len(x)] += np.pad(bubbles(rng, 1.2, 12) * 0.25, (0, len(x) - int(1.2 * RATE)))
        b = mix(1.8, [(0, x), (1.2, chime(0.6, 2900 + 200 * k) * 0.04)], 0.0, 0, 0)
        return wet(b.mean(axis=0), 101 + k)
    if kind == "hurt":
        x = moan([(0, 150 + 14 * k), (1, 110)], 0.5, rng, 50, form, 0.1) * 0.8
        x += np.pad(bubbles(rng, 0.4, 20) * 0.3, (0, len(x) - int(0.4 * RATE)))
        return wet(x, 111 + k)
    x = moan([(0, 120), (0.3, 128), (1, 60)], 2.6, rng, 44, form, 0.35) * 0.7
    x += np.pad(bubbles(rng, 2.4, 16) * 0.3, (0, len(x) - int(2.4 * RATE)))
    return wet(x, 121)


def floorwalker(kind, k, rng):
    form = ((600, 0.8), (1700, 1.0), (3000, 0.4))  # bright, smiling
    if kind == "ambient":
        pts = [(0, 230), (0.3, 262 + 10 * k), (0.7, 247), (1, 220)]
        return mix(1.9, [(0, chime(1.2, 784) * 0.08), (0.12, chime(1.0, 659) * 0.06), (0.35, moan(pts, 1.3, rng, 5, form, 0.1) * 0.5)],
                   0.4, 2.4, 131 + k, 5000)
    if kind == "hurt":
        return mix(0.6, [(0, moan([(0, 320 + 20 * k), (1, 200)], 0.45, rng, 8, form, 0.1) * 0.8)], 0.3, 1.6, 141 + k, 5000)
    return mix(3.4, [(0, moan([(0, 280), (0.25, 300), (1, 110)], 2.8, rng, 6, form, 0.3) * 0.7),
                     (2.2, chime(1.2, 523) * 0.08)], 0.45, 2.8, 151, 5000)


def night_manager(kind, k, rng):
    if kind == "ambient":
        return mix(2.0, [(0, whisper(rng, 1.6, ((700, 1.0), (1900, 0.5))) * 0.5), (0.1, moan([(0, 62), (1, 58)], 1.5, rng, 6, ((300, 1.0),), 0.1) * 0.12),
                         (0.9 + 0.3 * k, bell(1.0, 392 + 40 * k) * 0.04)], 0.4, 2.2, 161 + k, 3000)
    if kind == "hurt":
        return mix(0.6, [(0, whisper(rng, 0.45, ((900, 1.0), (2300, 0.6))) * 0.7), (0, moan([(0, 90 + 8 * k), (1, 66)], 0.4, rng, 10, ((350, 1.0),), 0.1) * 0.3)],
                   0.3, 1.2, 171 + k, 3000)
    return mix(3.6, [(0, whisper(rng, 2.6, ((700, 1.0), (1700, 0.6))) * 0.5), (0, moan([(0, 72), (1, 40)], 2.8, rng, 7, ((280, 1.0), (700, 0.4)), 0.3) * 0.35),
                     (1.6, bell(2.0, 330) * 0.06)], 0.45, 2.8, 181, 3000)


def principal(kind, k, rng):
    form = ((500, 1.0), (1400, 0.7), (2600, 0.3))
    if kind == "ambient":
        pts = [(0, 150), (0.33, 150), (0.34, 134), (0.66, 134), (0.67, 118 - 4 * k), (1, 118 - 4 * k)]  # falls in steps
        return mix(1.7, [(0, moan(pts, 1.4, rng, 4, form, 0.05) * 0.6), (1.0 + 0.2 * k, squeal(rng, 0.25) * 0.05)], 0.3, 1.6, 191 + k, 4500)
    if kind == "hurt":
        return mix(0.55, [(0, moan([(0, 200 + 15 * k), (1, 150)], 0.4, rng, 6, form, 0.05) * 0.8), (0.02, squeal(rng, 0.12, 3200, 3800) * 0.06)],
                   0.25, 1.0, 201 + k, 4500)
    return mix(3.2, [(0, moan([(0, 170), (0.3, 150), (0.31, 132), (0.6, 120), (1, 70)], 2.8, rng, 5, form, 0.2) * 0.7),
                     (0.6, squeal(rng, 0.6, 3000, 2200) * 0.06)], 0.35, 2.0, 211, 4500)


def archivist(kind, k, rng):
    def pages(dur, rate=10):
        n = int(dur * RATE)
        x = np.zeros(n)
        at = 0.0
        while at < dur - 0.05:
            m = int(0.04 * RATE)
            i = int(at * RATE)
            x[i:i + m] += (rng.standard_normal(m) * np.exp(-np.arange(m) / RATE * 60))[:max(0, min(m, n - i))]
            at += rng.exponential(1 / rate)
        return filt(x, 1500, 8000)
    if kind == "ambient":
        return mix(2.0, [(0, whisper(rng, 1.7, ((1100, 1.0), (2900, 0.7)), 0.4) * 0.5), (0.5 + 0.2 * k, pages(0.8, 14) * 0.25)], 0.45, 2.6, 221 + k, 6000)
    if kind == "hurt":
        return mix(0.6, [(0, whisper(rng, 0.45, ((1300, 1.0), (3200, 0.7))) * 0.7), (0, pages(0.3, 30) * 0.3)], 0.35, 1.6, 231 + k, 6000)
    return mix(3.6, [(0, whisper(rng, 3.0, ((900, 1.0), (2400, 0.6)), 0.5) * 0.55), (0.3, pages(2.6, 22) * 0.3),
                     (0.2, moan([(0, 80), (1, 44)], 2.8, rng, 4, ((300, 1.0),), 0.2) * 0.12)], 0.5, 3.0, 241, 6000)


def leviathan(kind, k, rng):
    if kind == "ambient":
        return None  # its call is its own already (gen_leviathan_sounds.py)
    if kind == "hurt":
        x = moan([(0, 62 + 5 * k), (1, 44)], 0.8, rng, 18, ((320, 1.0), (760, 0.5)), 0.1) * 0.8
        x += np.pad(groan(140, 110, 0.6, rng) * 0.15, (0, len(x) - int(0.6 * RATE)))
        return underwater(np.stack([x, x]), 251 + k, 0.5, 2.5).mean(axis=0)
    x = moan([(0, 58), (0.2, 64), (1, 26)], 4.0, rng, 16, ((300, 1.0), (700, 0.5)), 0.35) * 0.7
    x += np.pad(groan(160, 60, 3.0, rng) * 0.2, (0, len(x) - int(3.0 * RATE)))
    x += np.pad(bubbles(rng, 3.0, 10) * 0.1, (0, len(x) - int(3.0 * RATE)))
    return underwater(np.stack([x, x]), 261, 0.6, 4.0).mean(axis=0)


def head_of_security(kind, k, rng):
    form = ((700, 1.0), (1600, 0.8), (2800, 0.4))
    if kind == "ambient":
        pts = [(0, 140), (0.5, 140 + 10 * k), (1, 132)]
        v = vocode(moan(pts, 1.2, rng, 3, form, 0.05) * 0.6)
        return mix(1.7, [(0, squelch(rng) * 0.15), (0.1, v), (0.1, buzz(1.2, 240) * 0.04)], 0.2, 0.8, 271 + k, 6000)
    if kind == "hurt":
        v = vocode(moan([(0, 200 + 20 * k), (1, 150)], 0.4, rng, 3, form, 0.05) * 0.8, 1200)
        return mix(0.55, [(0, v), (0.35, squelch(rng, 0.08) * 0.2)], 0.15, 0.6, 281 + k, 6000)
    v = vocode(moan([(0, 160), (0.3, 170), (1, 60)], 2.6, rng, 3, form, 0.2) * 0.7, 900)
    n = len(v)
    v *= np.clip(1 - np.arange(n) / n, 0, 1) ** 0.5
    return mix(3.0, [(0, squelch(rng) * 0.2), (0.05, v), (2.6, squelch(rng, 0.3) * 0.2)], 0.2, 1.0, 291, 6000)


HEADS = {"custodian": custodian, "attendant": attendant, "foreman": foreman, "lifeguard": lifeguard,
         "floorwalker": floorwalker, "night_manager": night_manager, "principal": principal, "archivist": archivist,
         "leviathan": leviathan, "head_of_security": head_of_security}


def build(head):
    fn = HEADS[head]
    seed = sum(map(ord, head)) * 97
    for kind, variants in (("ambient", 2), ("hurt", 2), ("death", 1)):
        for k in range(variants):
            rng = np.random.default_rng(seed + len(kind) * 13 + k)
            x = fn(kind, k, rng)
            if x is None:
                continue
            name = f"boss_voice/{head}_{kind}" + (f"_{k + 1}" if variants > 1 else "")
            save(name, x, rms_db=-16 if kind != "ambient" else -18, mono=True)


if __name__ == "__main__":
    for h in (sys.argv[1:] or HEADS):
        build(h)
