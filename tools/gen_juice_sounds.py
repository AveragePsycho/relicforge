"""Synthesises the juice pass's feedback sounds (rf442, client.juice): the caster's hit tick and kill confirm, a refused
press, a relic coming off cooldown, an overcharge filling, drops landing and being picked up by rank, banners, set
bonuses, an artifact wearing thin or breaking. Short, dry and mixed to sit over combat without masking it.
Deterministic; needs numpy and ffmpeg (libvorbis). Run from the repo root: python3 tools/gen_juice_sounds.py"""
import os, subprocess, sys, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/juice")


def t_of(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def band(x, lo, hi):
    """Band-pass by FFT: keeps lo..hi Hz with soft shoulders."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    X = np.fft.rfft(x)
    w = 1 / (1 + ((f - (lo + hi) / 2) / max(1.0, (hi - lo) / 2)) ** 4)
    return np.fft.irfft(X * w, len(x))


def env(t, attack, decay):
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    return a * np.exp(-np.maximum(t - attack, 0) / decay)


def at(t, start):
    return np.maximum(t - start, 0), t >= start


def tone(t, f, decay, start=0.0, ph=0.0, harmonics=(1.0,)):
    """A struck tone with a few harmonics, from {start}."""
    tt, on = at(t, start)
    out = np.zeros_like(t)
    for i, h in enumerate(harmonics):
        out += h * np.sin(2 * np.pi * f * (i + 1) * tt + ph * i) * np.exp(-tt / (decay / (1 + 0.6 * i)))
    return out * on * np.clip(tt / 0.002, 0, 1)


def bell(t, f, decay, start=0.0):
    """Glassy bell: inharmonic partials."""
    tt, on = at(t, start)
    out = np.zeros_like(t)
    for ratio, amp in ((1, 1), (2.76, 0.45), (5.4, 0.25), (8.93, 0.12)):
        out += amp * np.sin(2 * np.pi * f * ratio * tt) * np.exp(-tt / (decay / ratio ** 0.5))
    return out * on * np.clip(tt / 0.001, 0, 1)


def noise(t, rng, lo, hi, attack, decay, start=0.0):
    tt, on = at(t, start)
    return band(rng.standard_normal(len(t)), lo, hi) * env(tt, attack, decay) * on


def sweep(t, f0, f1, decay, start=0.0):
    tt, on = at(t, start)
    f = f0 + (f1 - f0) * np.clip(tt / max(1e-3, decay * 2), 0, 1)
    return np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.exp(-tt / decay) * on


# --- combat ---------------------------------------------------------------------------------------------------------

def hit(rng):
    """The caster's hit tick: a dry click on a small thump. Pitched by the client with the blow."""
    t = t_of(0.16)
    click = noise(t, rng, 2500, 7000, 0.0004, 0.008) * 1.4
    thump = tone(t, 180, 0.03) * 0.9
    ping = tone(t, 1900, 0.025, harmonics=(1, 0.3)) * 0.25
    return click + thump + ping


def hit_heavy(rng):
    """A heavy blow landing: crunch and a deep body."""
    t = t_of(0.4)
    crunch = noise(t, rng, 600, 5000, 0.001, 0.035) * 1.6
    body = sweep(t, 140, 55, 0.12) * 1.4
    grit = noise(t, rng, 2000, 9000, 0.0005, 0.012) * 0.8
    return crunch + body + grit


def crit(rng):
    """A critical: a bright metallic ting over the tick."""
    t = t_of(0.45)
    return bell(t, 2350, 0.18) * 0.8 + noise(t, rng, 3000, 9000, 0.0005, 0.01) * 0.9 + tone(t, 220, 0.04) * 0.6


def kill(rng):
    """Kill confirm: a low thud, then two quick rising notes."""
    t = t_of(0.6)
    thud = sweep(t, 120, 45, 0.09) * 1.2 + noise(t, rng, 300, 2500, 0.001, 0.03) * 0.8
    a = bell(t, 880, 0.18, start=0.035) * 0.55
    b = bell(t, 1320, 0.28, start=0.11) * 0.6
    return thud + a + b


# --- the core HUD ---------------------------------------------------------------------------------------------------

def refuse(rng):
    """A press refused: a muted, wooden thunk with a short buzz, so it reads as 'no' without being harsh."""
    t = t_of(0.22)
    thunk = sweep(t, 230, 140, 0.04) * 1.2 + noise(t, rng, 200, 1200, 0.001, 0.025) * 0.9
    buzz = np.sign(np.sin(2 * np.pi * 96 * t)) * env(t, 0.004, 0.05) * 0.18
    return band(thunk + buzz, 60, 2200)


def ready(rng):
    """A relic off cooldown: two soft glassy notes, up a fifth."""
    t = t_of(0.7)
    return bell(t, 1046, 0.22) * 0.6 + bell(t, 1568, 0.35, start=0.07) * 0.7 + noise(t, rng, 5000, 11000, 0.002, 0.05) * 0.08


def charge_tick(rng):
    """One beat of an overcharge gathering (pitched up by the client as it fills)."""
    t = t_of(0.09)
    return tone(t, 640, 0.02, harmonics=(1, 0.4, 0.2)) * 0.8 + noise(t, rng, 1500, 5000, 0.001, 0.01) * 0.25


def charge_full(rng):
    """The overcharge at full: a shimmering ping with a rising tail."""
    t = t_of(0.9)
    shimmer = sum(bell(t, f, 0.4, start=s) * a for f, s, a in ((1760, 0, 0.7), (2217, 0.03, 0.5), (2637, 0.06, 0.45)))
    rise = sweep(t, 600, 1800, 0.12) * 0.25
    return shimmer + rise + noise(t, rng, 6000, 12000, 0.002, 0.15) * 0.1


def draw_ready(rng):
    """A bow at full draw: a taut string tink."""
    t = t_of(0.3)
    return tone(t, 1240, 0.06, harmonics=(1, 0.5, 0.3, 0.2)) * 0.7 + noise(t, rng, 2500, 8000, 0.0005, 0.006) * 0.6


# --- loot -----------------------------------------------------------------------------------------------------------

def drop(rank, rng):
    """A drop landing: a bell for Rare, a bell and shimmer for Fabled, a gong and pad for Mythic."""
    if rank == "rare":
        t = t_of(0.9)
        return bell(t, 1318, 0.35) * 0.8 + bell(t, 1975, 0.3, start=0.05) * 0.4
    if rank == "fabled":
        t = t_of(1.4)
        notes = [(1046, 0), (1318, 0.06), (1568, 0.12), (2093, 0.18)]
        return sum(bell(t, f, 0.5, start=s) * 0.55 for f, s in notes) + noise(t, rng, 5000, 12000, 0.05, 0.3) * 0.12
    t = t_of(2.2)
    gong = bell(t, 196, 1.1) * 1.0 + bell(t, 293.7, 0.9, start=0.01) * 0.4
    pad = sum(np.sin(2 * np.pi * f * t) * env(t, 0.35, 0.7) * 0.18 for f in (523.3, 659.3, 784, 1046.5))
    sparkle = sum(bell(t, f, 0.3, start=s) * 0.3 for f, s in ((2093, 0.25), (2637, 0.33), (3136, 0.41), (4186, 0.5)))
    return gong + pad + sparkle


def pickup(rank, rng):
    """Picking one up: an arpeggio that grows with its rank."""
    scale = [784, 988, 1175, 1568, 1976, 2349]
    n = {"uncommon": 2, "rare": 3, "fabled": 4, "mythic": 6}[rank]
    gap = 0.05
    t = t_of(0.35 + n * gap + (0.4 if rank == "mythic" else 0))
    out = sum(bell(t, scale[i], 0.18 + 0.03 * i, start=i * gap) * (0.5 + 0.06 * i) for i in range(n))
    if rank in ("fabled", "mythic"):
        out += noise(t, rng, 5000, 12000, 0.02, 0.2) * 0.12
    if rank == "mythic":
        out += bell(t, 392, 0.8) * 0.5
    return out


# --- moments --------------------------------------------------------------------------------------------------------

def banner(rng):
    """A banner moment (a relic levels, a mutation wakes): a swell into a chord."""
    t = t_of(1.6)
    swell = noise(t, rng, 800, 6000, 0.35, 0.2) * np.clip(t / 0.35, 0, 1) * (t < 0.42) * 0.5
    chord = sum(bell(t, f, 0.7, start=0.38) * a for f, a in ((523.3, 0.6), (659.3, 0.5), (784, 0.5), (1046.5, 0.45)))
    return swell + chord


def set_on(rng):
    """A set bonus coming on: two clinks, then a ringing harmonic."""
    t = t_of(0.9)
    clinks = noise(t, rng, 3000, 9000, 0.0005, 0.01) + noise(t, rng, 3000, 9000, 0.0005, 0.01, start=0.08)
    return clinks * 0.6 + bell(t, 1174.7, 0.4, start=0.08) * 0.6 + bell(t, 1760, 0.5, start=0.14) * 0.5


def set_off(rng):
    """A set bonus lapsing: a muted step down."""
    t = t_of(0.5)
    return band(bell(t, 1174.7, 0.12) * 0.5 + bell(t, 880, 0.18, start=0.08) * 0.5, 200, 3000)


def warn(rng):
    """An artifact wearing thin: two low beeps."""
    t = t_of(0.4)
    return tone(t, 520, 0.05, harmonics=(1, 0.3)) * 0.7 + tone(t, 440, 0.07, start=0.14, harmonics=(1, 0.3)) * 0.7


def shatter(rng):
    """An artifact breaking: glass and metal scattering, a low crack under it."""
    t = t_of(1.2)
    crack = noise(t, rng, 300, 4000, 0.0005, 0.05) * 1.6 + sweep(t, 160, 40, 0.15) * 1.2
    shards = np.zeros_like(t)
    for s in sorted(rng.uniform(0.02, 0.6, 14)):
        shards += bell(t, rng.uniform(2200, 5200), 0.08, start=s) * rng.uniform(0.15, 0.4)
    return crack + shards


SOUNDS = {
    "hit": hit, "hit_heavy": hit_heavy, "crit": crit, "kill": kill,
    "refuse": refuse, "ready": ready, "charge_tick": charge_tick, "charge_full": charge_full, "draw_ready": draw_ready,
    "drop_rare": lambda r: drop("rare", r), "drop_fabled": lambda r: drop("fabled", r), "drop_mythic": lambda r: drop("mythic", r),
    "pickup_uncommon": lambda r: pickup("uncommon", r), "pickup_rare": lambda r: pickup("rare", r),
    "pickup_fabled": lambda r: pickup("fabled", r), "pickup_mythic": lambda r: pickup("mythic", r),
    "banner": banner, "set_on": set_on, "set_off": set_off, "warn": warn, "shatter": shatter,
}


def write(name, x):
    x = x - x.mean()
    tail = int(0.01 * RATE)
    x[-tail:] *= np.linspace(1, 0, tail)
    x = x / max(1e-9, np.abs(x).max()) * 0.85
    pcm = (x * 32767).astype(np.int16)
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, name + ".wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4",
                        os.path.join(OUT, name + ".ogg")], check=True)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    only = set(sys.argv[1:])
    for i, (name, fn) in enumerate(SOUNDS.items()):
        if only and name not in only: continue
        write(name, fn(np.random.default_rng(442 + i * 11)))
    print("wrote", len(SOUNDS), "sounds to", os.path.normpath(OUT))
