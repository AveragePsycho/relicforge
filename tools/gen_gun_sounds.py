"""Synthesises the Lockwork guns' own sounds (Jams 2026-12-10: "more satisfying sound effects"): a shot per frame class
(compact, rifle, shotgun, heavy, suppressed, coil) in several takes each so a burst never repeats, and the hands' work
(magazine out and in, racking, a shell into a tube, the pump, the selector, a dry click, a jam), a spent case landing and
a round striking. Each shot is built in layers: the crack (a hard broadband snap), the body (a low falling thump and a
band of low noise), the action cycling (metal clacks and a short ring) and the tail (the report rolling off the land,
a few delayed reflections over a long low decay), then driven into a soft clip so it hits hard without going thin.
Mono, so Minecraft places them. Deterministic; needs numpy and ffmpeg (libvorbis).
Run from the repo root: python3 tools/gen_gun_sounds.py  (writes sounds/gun/, then add sounds.json entries by hand)."""
import os, subprocess, sys, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/gun")


def t_of(s):
    return np.arange(int(s * RATE)) / RATE


def filt(x, lo=None, hi=None):
    """FFT band shaping: a soft high-pass at lo and low-pass at hi (Hz)."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    X = np.fft.rfft(x)
    w = np.ones_like(f)
    if lo: w *= 1 / (1 + (lo / np.maximum(f, 1)) ** 4)
    if hi: w *= 1 / (1 + (f / hi) ** 4)
    return np.fft.irfft(X * w, len(x))


def env(t, start, attack, decay):
    tt = np.maximum(t - start, 0)
    return (t >= start) * np.clip(tt / max(attack, 1e-5), 0, 1) * np.exp(-np.maximum(tt - attack, 0) / decay)


def noise(t, rng, lo, hi, start, attack, decay):
    return filt(rng.standard_normal(len(t)), lo, hi) * env(t, start, attack, decay)


def thump(t, f0, f1, decay, start=0.0):
    tt = np.maximum(t - start, 0)
    f = f1 + (f0 - f1) * np.exp(-tt / (decay * 0.5))
    return np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, start, 0.001, decay)


def ring(t, f, decay, start, partials=((1, 1), (2.41, 0.5), (3.93, 0.3), (5.6, 0.15))):
    tt = np.maximum(t - start, 0)
    out = np.zeros_like(t)
    for r, a in partials:
        out += a * np.sin(2 * np.pi * f * r * tt) * np.exp(-tt / (decay / r ** 0.4))
    return out * (t >= start) * np.clip(tt / 0.0005, 0, 1)


def clack(t, rng, start, bright=1.0, f=2400.0, decay=0.012):
    """Metal on metal: a click of bright noise and a short inharmonic ring."""
    return (noise(t, rng, 1500 * bright, 9000, start, 0.0003, 0.004) * 1.2 + ring(t, f * bright, decay, start) * 0.5)


def slide(t, rng, start, length, lo=1200, hi=6000):
    """Metal dragged along metal: a band of noise with a rasp, rising and falling over {length}."""
    tt = np.maximum(t - start, 0)
    shape = np.sin(np.pi * np.clip(tt / length, 0, 1)) * (t >= start)
    rasp = 1 + 0.5 * np.sin(2 * np.pi * 85 * tt)
    return filt(rng.standard_normal(len(t)), lo, hi) * shape * rasp * 0.35


def tail(t, rng, start, decay, hi, taps=((0.0, 1.0), (0.055, 0.5), (0.13, 0.35), (0.21, 0.25), (0.34, 0.15))):
    """The report off the land: low noise decaying long, with a few late reflections of it."""
    out = np.zeros_like(t)
    base = filt(rng.standard_normal(len(t)), 60, hi)
    for d, a in taps:
        out += a * base * env(t, start + d, 0.004, decay)
    return out


def drive(x, k):
    x = x / max(1e-9, np.abs(x).max())
    return np.tanh(x * k) / np.tanh(k)


# --- shots ---------------------------------------------------------------------------------------------------------

def shot(rng, crack, body_hz, body_decay, low_noise, tail_decay, tail_hi, action_at, action_bright, k, length):
    t = t_of(length)
    j = 1 + (rng.random() - 0.5) * 0.08  # each take a little different
    x = noise(t, rng, 2000, 14000, 0, 0.0002, 0.006 * j) * crack
    x += noise(t, rng, 300, 3000, 0, 0.0005, 0.02 * j) * crack * 0.8
    x += thump(t, body_hz * 2.2 * j, body_hz * j, body_decay) * 1.6
    x += noise(t, rng, 40, 500, 0, 0.001, body_decay * 0.9) * low_noise
    x += tail(t, rng, 0.012, tail_decay * j, tail_hi) * 0.22
    if action_at is not None:
        x += clack(t, rng, action_at * j, action_bright) * 0.35
        x += clack(t, rng, action_at * j + 0.035, action_bright * 0.8) * 0.3
    return drive(filt(x, 30, 16000), k)


def shot_compact(rng):
    return shot(rng, 1.3, 130, 0.07, 0.6, 0.45, 2600, 0.045, 1.15, 2.2, 0.9)


def shot_rifle(rng):
    return shot(rng, 1.5, 95, 0.1, 0.9, 0.75, 2200, 0.05, 1.0, 2.5, 1.3)


def shot_shotgun(rng):
    return shot(rng, 1.1, 70, 0.16, 1.5, 0.9, 1700, None, 1.0, 2.8, 1.5)


def shot_heavy(rng):
    return shot(rng, 1.4, 58, 0.18, 1.8, 1.1, 1500, 0.06, 0.85, 3.0, 1.7)


def shot_suppressed(rng):
    """A suppressed shot: no crack, a short cough of mid noise, and the action loud by comparison."""
    t = t_of(0.45)
    j = 1 + (rng.random() - 0.5) * 0.1
    x = noise(t, rng, 250, 1800, 0, 0.001, 0.025 * j) * 1.3
    x += thump(t, 260 * j, 120 * j, 0.03) * 0.8
    x += clack(t, rng, 0.03 * j, 1.1) * 0.7 + clack(t, rng, 0.065 * j, 0.9) * 0.5
    x += tail(t, rng, 0.01, 0.12, 1200) * 0.15
    return drive(filt(x, 80, 9000), 2.0)


def shot_coil(rng):
    """A coil feed's Mana shot: a snap and a falling electric whine, then a crackle."""
    t = t_of(0.8)
    j = 1 + (rng.random() - 0.5) * 0.08
    tt = t
    f = 180 + 2600 * np.exp(-tt / 0.06) * j
    whine = np.sign(np.sin(2 * np.pi * np.cumsum(f) / RATE)) * env(t, 0, 0.001, 0.12)
    x = filt(whine, 100, 7000) * 0.5
    x += noise(t, rng, 2500, 15000, 0, 0.0002, 0.006) * 1.2
    x += thump(t, 220, 80, 0.08) * 1.0
    crackle = (rng.random(len(t)) < 0.004) * rng.standard_normal(len(t)) * env(t, 0.02, 0.01, 0.15)
    x += filt(crackle, 2000, 12000) * 3
    x += tail(t, rng, 0.01, 0.4, 2400) * 0.3
    return drive(filt(x, 40, 15000), 2.6)


# --- the hands' work -----------------------------------------------------------------------------------------------

def mag_out(rng):
    t = t_of(0.4)
    x = clack(t, rng, 0.01, 1.3, 3000, 0.008) * 0.9          # the catch
    x += slide(t, rng, 0.03, 0.12, 900, 5000)               # the magazine drawn out
    x += thump(t, 400, 260, 0.02, 0.15) * 0.15
    return drive(filt(x, 120, 12000), 1.5)


def mag_in(rng):
    t = t_of(0.45)
    x = slide(t, rng, 0.0, 0.1, 900, 5000)                  # pushed up the well
    x += clack(t, rng, 0.11, 0.9, 1900, 0.02) * 1.2           # seated: a firm clack
    x += thump(t, 300, 150, 0.03, 0.11) * 0.5
    x += noise(t, rng, 200, 1200, 0.11, 0.001, 0.02) * 0.6
    return drive(filt(x, 80, 12000), 2.0)


def rack(rng):
    t = t_of(0.5)
    x = slide(t, rng, 0.0, 0.09, 1500, 7000)                # back
    x += clack(t, rng, 0.09, 1.2, 2800, 0.015) * 0.9
    x += slide(t, rng, 0.16, 0.05, 1500, 7000) * 0.8        # and forward
    x += clack(t, rng, 0.21, 0.95, 2100, 0.03) * 1.3          # slammed home
    x += thump(t, 280, 140, 0.03, 0.21) * 0.4
    return drive(filt(x, 120, 13000), 2.0)


def pump(rng):
    t = t_of(0.45)
    x = slide(t, rng, 0.0, 0.08, 600, 3500) * 1.4
    x += clack(t, rng, 0.08, 0.7, 1500, 0.02) * 1.0
    x += slide(t, rng, 0.15, 0.07, 600, 3500) * 1.4
    x += clack(t, rng, 0.22, 0.8, 1700, 0.025) * 1.2
    x += thump(t, 220, 110, 0.04, 0.22) * 0.5
    return drive(filt(x, 80, 11000), 2.0)


def shell_in(rng):
    t = t_of(0.3)
    x = slide(t, rng, 0.0, 0.05, 800, 4000) * 0.7
    x += thump(t, 260, 160, 0.03, 0.05) * 0.7
    x += clack(t, rng, 0.055, 0.6, 1300, 0.012) * 0.7
    return drive(filt(x, 80, 10000), 1.6)


def select(rng):
    t = t_of(0.15)
    return drive(filt(clack(t, rng, 0.005, 1.5, 3600, 0.006) + clack(t, rng, 0.03, 1.2, 3000, 0.005) * 0.6, 400, 14000), 1.5)


def dry(rng):
    """The trigger falling on nothing: a hollow tick."""
    t = t_of(0.2)
    x = clack(t, rng, 0.005, 0.8, 1600, 0.01) + thump(t, 500, 380, 0.015, 0.005) * 0.4
    return drive(filt(x, 200, 9000), 1.4)


def jam(rng):
    t = t_of(0.45)
    x = clack(t, rng, 0.005, 0.7, 1400, 0.03) * 1.2
    x += slide(t, rng, 0.04, 0.06, 400, 2500) * 1.2
    x += ring(t, 620, 0.15, 0.05, ((1, 1), (2.7, 0.6), (4.1, 0.4))) * 0.4
    return drive(filt(x, 100, 9000), 2.2)


def casing(rng):
    """A spent case on the ground: a bright ting and two smaller bounces."""
    t = t_of(0.5)
    f = 3800 + rng.random() * 1400
    x = np.zeros_like(t)
    for at_, a in ((0.0, 1.0), (0.09 + rng.random() * 0.03, 0.5), (0.16 + rng.random() * 0.04, 0.25)):
        x += ring(t, f, 0.05, at_, ((1, 1), (1.73, 0.6), (2.9, 0.4), (4.4, 0.2))) * a
        x += noise(t, rng, 3000, 12000, at_, 0.0002, 0.002) * a * 0.5
    return filt(x, 1500, 15000)


def impact(rng):
    """A round into something solid: a dull thud with a crumble of grit."""
    t = t_of(0.35)
    x = thump(t, 220, 90, 0.04) * 1.2
    x += noise(t, rng, 300, 4000, 0, 0.0005, 0.015) * 1.2
    grit = (rng.random(len(t)) < 0.01) * rng.standard_normal(len(t)) * env(t, 0.01, 0.005, 0.08)
    x += filt(grit, 1500, 9000) * 2.5
    return drive(filt(x, 60, 12000), 1.8)


# The firearm shots come from Vunsunta's pack now (tools/import_gun_pack.py, Jams 2026-12-11: the synthesised ones
# weren't good enough); only the coil shot and the hands' work are made here.
TAKES = {"shot_coil": (shot_coil, 3),
         "mag_out": (mag_out, 2), "mag_in": (mag_in, 2), "rack": (rack, 2), "pump": (pump, 2), "shell_in": (shell_in, 3),
         "select": (select, 1), "dry": (dry, 2), "jam": (jam, 1), "casing": (casing, 4), "impact": (impact, 3)}


def write(name, x):
    x = x - x.mean()
    fade = int(0.02 * RATE)
    x[-fade:] *= np.linspace(1, 0, fade)
    x = x / max(1e-9, np.abs(x).max()) * 0.9
    pcm = (x * 32767).astype(np.int16)
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "5",
                        os.path.join(OUT, name + ".ogg")], check=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    only = set(sys.argv[1:])
    n = 0
    for i, (name, (fn, takes)) in enumerate(TAKES.items()):
        if only and name not in only: continue
        for k in range(takes):
            write(f"{name}_{k + 1}", fn(np.random.default_rng(1210 + i * 31 + k * 7)))
            n += 1
    print("wrote", n, "takes to", os.path.normpath(OUT))
