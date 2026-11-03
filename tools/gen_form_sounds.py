"""Synthesises the sounds of the forms written as data (rf252, core.conjure.FormSpec "sound"): each form's own moment,
a weapon's trick going off, a throw leaving the hand, a trap springing. Deterministic; needs numpy and ffmpeg (libvorbis).
Run from the repo root: python3 tools/gen_form_sounds.py"""
import os, subprocess, sys, tempfile, wave
import numpy as np

RATE = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/sounds/form")


def t_of(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def band(x, lo, hi):
    """Band-pass by FFT: keeps lo..hi Hz with soft shoulders."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    X = np.fft.rfft(x)
    w = 1 / (1 + ((f - (lo + hi) / 2) / max(1.0, (hi - lo) / 2)) ** 4)
    return np.fft.irfft(X * w, len(x))


def env(t, attack, decay):
    """A quick rise and an exponential fall."""
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    return a * np.exp(-np.maximum(t - attack, 0) / decay)


def ring(t, freqs, decay, rng, start=0.0):
    """A struck metal body: inharmonic partials, each fading at its own rate."""
    out = np.zeros_like(t)
    tt = np.maximum(t - start, 0)
    on = t >= start
    for i, f in enumerate(freqs):
        ph = rng.uniform(0, 2 * np.pi)
        out += on * np.sin(2 * np.pi * f * tt + ph) * np.exp(-tt / (decay / (1 + 0.4 * i))) / (1 + 0.5 * i)
    return out


def whoosh(t, rng, lo, hi, centre, width):
    """Air moved by something swung: noise in a band, swelling and falling round {centre} seconds."""
    n = band(rng.standard_normal(len(t)), lo, hi)
    return n * np.exp(-((t - centre) / width) ** 2)


def clicks(t, rng, times, freqs, decay):
    out = np.zeros_like(t)
    for c in times:
        out += ring(t, [f * rng.uniform(0.92, 1.08) for f in freqs], decay, rng, start=c) * rng.uniform(0.5, 1.0)
    return out


def nodachi(rng):
    t = t_of(1.0)
    swing = whoosh(t, rng, 250, 1400, 0.16, 0.09) * 1.4
    steel = ring(t, [1240, 2930, 4410, 6020], 0.35, rng, start=0.12) * 0.35
    return swing + steel


def war_fan(rng):
    t = t_of(0.5)
    flutter = band(rng.standard_normal(len(t)), 900, 5000) * (0.6 + 0.4 * np.sin(2 * np.pi * 55 * t)) * env(t, 0.03, 0.09)
    snap = band(rng.standard_normal(len(t)), 2500, 9000) * env(t - 0.11, 0.001, 0.012) * (t > 0.11)
    return flutter * 1.2 + snap * 2.0


def hatchet(rng):
    t = t_of(0.7)
    rate = 11 + 6 * t
    whirr = band(rng.standard_normal(len(t)), 300, 1800) * (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(rate) / RATE) ** 2)
    return whirr * env(t, 0.05, 0.3) * 1.5


def caltrops(rng):
    t = t_of(0.6)
    times = sorted(rng.uniform(0.0, 0.32, 9))
    return clicks(t, rng, times, [3100, 5200, 7400], 0.05) * 0.5 + band(rng.standard_normal(len(t)), 3000, 9000) * env(t, 0.002, 0.04) * 0.4


def earthsplitter(rng):
    t = t_of(1.3)
    crack = band(rng.standard_normal(len(t)), 600, 4000) * env(t, 0.002, 0.03) * 2.0
    rumble = band(rng.standard_normal(len(t)), 30, 160) * env(t, 0.04, 0.45) * 4.0
    gravel = clicks(t, rng, sorted(rng.uniform(0.05, 0.7, 26)), [900, 1700], 0.012) * 0.35
    return crack + rumble + gravel


def kusarigama(rng):
    t = t_of(0.8)
    links = clicks(t, rng, sorted(rng.uniform(0.02, 0.4, 22)), [2600, 4100, 6300], 0.02) * 0.45
    swing = whoosh(t, rng, 300, 1600, 0.12, 0.08)
    hook = ring(t, [1800, 3900], 0.15, rng, start=0.42) * 0.5
    return links + swing + hook


def sai(rng):
    t = t_of(0.7)
    clang = band(rng.standard_normal(len(t)), 2000, 8000) * env(t, 0.001, 0.01) * 1.5
    return clang + ring(t, [2410, 5330, 7900], 0.22, rng) * 0.45


def cestus(rng):
    t = t_of(0.4)
    f = 95 * np.exp(-t * 9) + 45
    thud = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, 0.003, 0.08) * 1.2
    slap = band(rng.standard_normal(len(t)), 400, 3500) * env(t, 0.001, 0.02) * 1.3
    studs = ring(t, [1900, 3300], 0.05, rng, start=0.004) * 0.25
    return thud + slap + studs


def throwing_knives(rng):
    t = t_of(0.35)
    out = np.zeros_like(t)
    for k, at in enumerate([0.0, 0.045, 0.09]):  # three, a fan's worth
        out += whoosh(t, rng, 1500, 7000, 0.05 + at, 0.025) * (1 - 0.2 * k)
    return out * 1.3


def shuriken(rng):
    t = t_of(0.6)
    whir = band(rng.standard_normal(len(t)), 1200, 6000) * (0.4 + 0.6 * np.abs(np.sin(2 * np.pi * 28 * t))) * env(t, 0.02, 0.2)
    ting = ring(t, [3150, 6800], 0.12, rng, start=0.01) * 0.3
    return whir + ting


def bear_trap(rng):
    t = t_of(0.8)
    snap = band(rng.standard_normal(len(t)), 800, 7000) * env(t, 0.0005, 0.015) * 2.5
    clang = ring(t, [880, 2140, 3560, 5010], 0.25, rng, start=0.002) * 0.6
    spring = np.sin(2 * np.pi * 140 * t) * (0.5 + 0.5 * np.sin(2 * np.pi * 31 * t)) * env(t - 0.01, 0.01, 0.2) * (t > 0.01) * 0.25
    return snap + clang + spring


def minefield(rng):
    t = t_of(0.45)
    ticks = clicks(t, rng, [0.0, 0.09], [4200, 6900], 0.008) * 0.8
    f = 900 + 1800 * np.clip((t - 0.17) / 0.2, 0, 1)
    whine = np.sin(2 * np.pi * np.cumsum(f) / RATE) * ((t > 0.17) * env(t - 0.17, 0.02, 0.2)) * 0.25
    return ticks + whine


SOUNDS = {"nodachi": nodachi, "war_fan": war_fan, "hatchet": hatchet, "caltrops": caltrops, "earthsplitter": earthsplitter,
          "kusarigama": kusarigama, "sai": sai, "cestus": cestus, "throwing_knives": throwing_knives, "shuriken": shuriken,
          "bear_trap": bear_trap, "minefield": minefield}


# --- Backrooms floor relics: the plain things each floor is made of -----------------------------

def light_tube(rng):
    t = t_of(0.7)
    pop = band(rng.standard_normal(len(t)), 1500, 9000) * env(t, 0.0005, 0.02) * 2.2
    glass = clicks(t, rng, sorted(rng.uniform(0.01, 0.3, 18)), [4300, 7100, 9800], 0.03) * 0.5
    hum = np.sin(2 * np.pi * 120 * t) * env(t, 0.005, 0.12) * 0.15
    return pop + glass + hum


def wet_mop(rng):
    t = t_of(0.6)
    swing = whoosh(t, rng, 200, 1200, 0.12, 0.08) * 0.9
    slop = band(rng.standard_normal(len(t)), 150, 1800) * env(t - 0.2, 0.004, 0.09) * (t > 0.2) * 2.0
    drips = clicks(t, rng, sorted(rng.uniform(0.28, 0.55, 6)), [1100, 2300], 0.015) * 0.3
    return swing + slop + drips


def wheel_clamp(rng):
    t = t_of(0.8)
    clunk = band(rng.standard_normal(len(t)), 120, 1400) * env(t, 0.001, 0.05) * 2.4
    ratchet = clicks(t, rng, [0.12 + 0.045 * k for k in range(6)], [2700, 4400], 0.01) * 0.6
    lock = ring(t, [1500, 3300], 0.12, rng, start=0.45) * 0.5
    return clunk + ratchet + lock


def tyre_iron(rng):
    t = t_of(0.9)
    swing = whoosh(t, rng, 250, 1400, 0.1, 0.07)
    clang = ring(t, [620, 1490, 2730, 4010], 0.4, rng, start=0.16) * 0.7
    return swing + clang


def meat_hook(rng):
    t = t_of(0.8)
    links = clicks(t, rng, sorted(rng.uniform(0.0, 0.35, 16)), [2200, 3600, 5800], 0.02) * 0.45
    swing = whoosh(t, rng, 250, 1300, 0.1, 0.08)
    thunk = band(rng.standard_normal(len(t)), 90, 700) * env(t - 0.42, 0.002, 0.06) * (t > 0.42) * 2.2
    return links + swing + thunk


def saw_blade(rng):
    t = t_of(0.8)
    f = 1400 + 900 * np.exp(-t * 3)
    whine = np.sin(2 * np.pi * np.cumsum(f) / RATE) * (0.6 + 0.4 * np.sin(2 * np.pi * 37 * t)) * env(t, 0.02, 0.35) * 0.45
    teeth = band(rng.standard_normal(len(t)), 2500, 8000) * (0.5 + 0.5 * np.sign(np.sin(2 * np.pi * 90 * t))) * env(t, 0.02, 0.3) * 0.5
    return whine + teeth


def pool_skimmer(rng):
    t = t_of(0.9)
    swing = whoosh(t, rng, 200, 1100, 0.12, 0.09) * 0.8
    splash = band(rng.standard_normal(len(t)), 300, 6000) * env(t - 0.18, 0.01, 0.16) * (t > 0.18) * 1.6
    drops = clicks(t, rng, sorted(rng.uniform(0.3, 0.8, 14)), [900, 1600, 2600], 0.02) * 0.3
    return swing + splash + drops


def life_ring(rng):
    t = t_of(0.6)
    swish = whoosh(t, rng, 200, 1500, 0.1, 0.07)
    f = 110 * np.exp(-t * 6) + 60
    whump = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t - 0.25, 0.004, 0.1) * (t > 0.25) * 1.2
    return swish + whump


def mannequin_arm(rng):
    t = t_of(0.7)
    swing = whoosh(t, rng, 250, 1500, 0.1, 0.07)
    knock = ring(t, [310, 720, 1180], 0.12, rng, start=0.17) * 0.9  # hollow fibreglass
    rattle = clicks(t, rng, [0.2, 0.235, 0.27], [1900, 2900], 0.02) * 0.3
    return swing + knock + rattle


def roller_shutter(rng):
    t = t_of(1.0)
    times = list(np.linspace(0.0, 0.7, 26) + rng.uniform(-0.006, 0.006, 26))
    slats = clicks(t, rng, times, [1300, 2400, 3900], 0.03) * 0.45
    rumble = band(rng.standard_normal(len(t)), 60, 400) * env(t, 0.05, 0.6) * 1.2
    slam = band(rng.standard_normal(len(t)), 100, 2500) * env(t - 0.74, 0.002, 0.06) * (t > 0.74) * 2.0
    return slats + rumble + slam


def room_key(rng):
    t = t_of(0.5)
    jingle = clicks(t, rng, sorted(rng.uniform(0.0, 0.18, 8)), [3400, 5100, 7300], 0.06) * 0.5
    return jingle + whoosh(t, rng, 1500, 6000, 0.08, 0.03) * 0.8


def service_bell(rng):
    t = t_of(1.4)
    plunger = band(rng.standard_normal(len(t)), 2000, 8000) * env(t, 0.0005, 0.006) * 1.0
    ding = ring(t, [2093, 4990, 7880, 10370], 0.9, rng, start=0.003) * 0.8
    return plunger + ding


def geometry_compass(rng):
    t = t_of(0.5)
    scratch = band(rng.standard_normal(len(t)), 2500, 9000) * env(t, 0.01, 0.12) * (0.5 + 0.5 * np.sin(2 * np.pi * 60 * t)) * 1.4
    tink = ring(t, [3800, 6900], 0.08, rng, start=0.0) * 0.35
    return scratch + tink


def metre_stick(rng):
    t = t_of(0.4)
    swish = whoosh(t, rng, 600, 4000, 0.06, 0.035)
    rap = ring(t, [820, 1730, 2650], 0.04, rng, start=0.1) * 1.0
    return swish + rap


def hardback(rng):
    t = t_of(0.6)
    f = 90 * np.exp(-t * 8) + 50
    thump = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, 0.003, 0.09) * 1.2
    pages = band(rng.standard_normal(len(t)), 1500, 7000) * env(t - 0.03, 0.01, 0.12) * (t > 0.03) * 0.7
    return thump + pages


def bookend(rng):
    t = t_of(0.8)
    swing = whoosh(t, rng, 200, 1300, 0.1, 0.07)
    knock = band(rng.standard_normal(len(t)), 200, 2600) * env(t - 0.16, 0.001, 0.03) * (t > 0.16) * 2.2
    stone = ring(t, [1150, 2470], 0.06, rng, start=0.16) * 0.4
    return swing + knock + stone


FLOOR_SOUNDS = {"light_tube": light_tube, "wet_mop": wet_mop, "wheel_clamp": wheel_clamp, "tyre_iron": tyre_iron,
                "meat_hook": meat_hook, "saw_blade": saw_blade, "pool_skimmer": pool_skimmer, "life_ring": life_ring,
                "mannequin_arm": mannequin_arm, "roller_shutter": roller_shutter, "room_key": room_key,
                "service_bell": service_bell, "geometry_compass": geometry_compass, "metre_stick": metre_stick,
                "hardback": hardback, "bookend": bookend}


# --- Nether/End step 7: the plant's and the Interstice's forms ---------------------------------

def vent(rng):
    t = t_of(0.9)
    hiss = band(rng.standard_normal(len(t)), 1800, 9000) * env(t - 0.08, 0.03, 0.35) * (t > 0.08) * 1.3
    thump = np.sin(2 * np.pi * np.cumsum(70 * np.exp(-t * 6) + 40) / RATE) * env(t, 0.004, 0.08) * 0.9
    return hiss + thump


def valve(rng):
    t = t_of(1.0)
    squeal = np.sin(2 * np.pi * np.cumsum(520 + 160 * np.sin(2 * np.pi * 3 * t)) / RATE) * env(t, 0.05, 0.35) * 0.25
    clank = ring(t, [410, 980, 1630], 0.25, rng, start=0.32) * 0.7
    gush = band(rng.standard_normal(len(t)), 900, 5000) * env(t - 0.4, 0.05, 0.4) * (t > 0.4) * 0.8
    return squeal + clank + gush


def pipe_run(rng):
    t = t_of(1.0)
    knocks = clicks(t, rng, [0.0, 0.11, 0.21, 0.3], [220, 530, 910], 0.18) * 0.9
    rumble = band(rng.standard_normal(len(t)), 50, 300) * env(t, 0.05, 0.5) * 0.9
    return knocks + rumble


def strand(rng):
    t = t_of(1.1)
    f = 55 + 25 * np.clip(t / 0.8, 0, 1)
    thrum = (np.sin(2 * np.pi * np.cumsum(f) / RATE) + 0.5 * np.sin(2 * np.pi * np.cumsum(f * 2.01) / RATE)) * env(t, 0.1, 0.6) * 0.6
    creak = band(rng.standard_normal(len(t)), 300, 1600) * (0.5 + 0.5 * np.sin(2 * np.pi * 7 * t)) * env(t, 0.05, 0.5) * 0.5
    return thrum + creak


def strand_knot(rng):
    t = t_of(0.7)
    whirl = whoosh(t, rng, 200, 1200, 0.1, 0.06) + whoosh(t, rng, 200, 1200, 0.22, 0.06) * 0.7
    snap = band(rng.standard_normal(len(t)), 400, 3000) * env(t - 0.42, 0.002, 0.05) * (t > 0.42) * 1.8
    return whirl + snap


PLANT_SOUNDS = {"vent": vent, "valve": valve, "pipe_run": pipe_run, "strand": strand, "strand_knot": strand_knot}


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


# ---- P6: the 33 built-in forms (blade .. totem), which until now had only their trick's sound -------------------------

def _swing(rng, dur, lo, hi, centre, width, steel=None, at=0.1, decay=0.25, gain=1.3):
    t = t_of(dur)
    x = whoosh(t, rng, lo, hi, centre, width) * gain
    if steel:
        x = x + ring(t, steel, decay, rng, start=at) * 0.35
    return x


def _thud(rng, dur, f0, f1, decay, grit=0.0):
    t = t_of(dur)
    f = f0 * np.exp(-t * 9) + f1
    x = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, 0.003, decay) * 1.3
    if grit:
        x = x + clicks(t, rng, sorted(rng.uniform(0.0, dur * 0.5, 14)), [700, 1500], 0.01) * grit
    return x


def _stone(rng, dur=0.9):
    t = t_of(dur)
    return band(rng.standard_normal(len(t)), 40, 300) * env(t, 0.02, dur * 0.35) * 3.5 + \
        clicks(t, rng, sorted(rng.uniform(0.02, dur * 0.6, 20)), [600, 1300], 0.015) * 0.4


def _glass(rng, dur, freqs, decay=0.3):
    t = t_of(dur)
    return ring(t, freqs, decay, rng) * 0.6 + band(rng.standard_normal(len(t)), 4000, 10000) * env(t, 0.001, 0.02) * 0.4


def _twang(rng, dur, f):
    t = t_of(dur)
    s = np.sin(2 * np.pi * f * t) * env(t, 0.002, 0.12) + 0.4 * np.sin(2 * np.pi * f * 2.01 * t) * env(t, 0.002, 0.08)
    return s * (1 + 0.3 * np.sin(2 * np.pi * 7 * t)) + whoosh(t, rng, 1500, 6000, 0.05, 0.03) * 0.8


BUILTIN_SOUNDS = {
    "blade": lambda r: _swing(r, 0.55, 600, 4000, 0.1, 0.05, [2210, 4890, 7300], 0.12, 0.18),
    "blades": lambda r: _swing(r, 0.5, 700, 4500, 0.08, 0.04, [2500, 5200], 0.1, 0.16) + _swing(r, 0.5, 700, 4500, 0.2, 0.04),
    "dagger": lambda r: _swing(r, 0.4, 1200, 6000, 0.06, 0.025, [3100, 6600], 0.08, 0.06),
    "rapier": lambda r: _swing(r, 0.45, 1500, 7000, 0.07, 0.02, [3500, 7400], 0.09, 0.2, 1.0),
    "katana": lambda r: _swing(r, 0.7, 500, 5000, 0.1, 0.035, [1850, 4300, 6900], 0.1, 0.35),
    "greatsword": lambda r: _swing(r, 0.9, 200, 1400, 0.2, 0.1, [980, 2310, 3700], 0.2, 0.3, 1.5),
    "greataxe": lambda r: _swing(r, 0.9, 150, 1200, 0.22, 0.11) + _thud(r, 0.9, 80, 40, 0.2) * 0.4,
    "halberd": lambda r: _swing(r, 0.8, 200, 1600, 0.18, 0.09, [1400, 3300], 0.18, 0.2, 1.4),
    "scythe": lambda r: _swing(r, 0.9, 300, 2500, 0.24, 0.14, [1650, 3900], 0.25, 0.2, 1.2),
    "spear": lambda r: _swing(r, 0.5, 400, 3000, 0.08, 0.03, [2000], 0.07, 0.1),
    "spears": lambda r: _swing(r, 0.55, 400, 3000, 0.07, 0.03) + _swing(r, 0.55, 400, 3000, 0.16, 0.03) * 0.8,
    "javelin": lambda r: _swing(r, 0.7, 500, 3500, 0.12, 0.08, None, 0, 0, 1.4),
    "harpoon": lambda r: _swing(r, 0.8, 400, 3000, 0.1, 0.06) + clicks(t_of(0.8), r, sorted(r.uniform(0.15, 0.5, 18)), [2400, 3900], 0.02) * 0.4,
    "staff": lambda r: _swing(r, 0.7, 150, 1100, 0.15, 0.1, None, 0, 0, 1.5) + _thud(r, 0.7, 200, 120, 0.05) * 0.3,
    "hammer": lambda r: _thud(r, 0.8, 110, 45, 0.12) + ring(t_of(0.8), [620, 1470, 2310], 0.2, r) * 0.25,
    "mace": lambda r: _thud(r, 0.7, 130, 55, 0.09) + ring(t_of(0.7), [880, 2040, 3300], 0.25, r, start=0.002) * 0.35,
    "gauntlet": lambda r: _thud(r, 0.4, 100, 50, 0.06) + ring(t_of(0.4), [1500, 2700], 0.06, r) * 0.25,
    "claws": lambda r: sum(_swing(r, 0.45, 1500, 7000, 0.04 + 0.06 * k, 0.015, None, 0, 0, 0.9) for k in range(3)),
    "shield": lambda r: _thud(r, 0.6, 90, 60, 0.08) + ring(t_of(0.6), [520, 1210, 2050], 0.3, r) * 0.4,
    "chakram": lambda r: band(r.standard_normal(int(0.8 * RATE)), 1500, 6000) * (0.4 + 0.6 * np.abs(np.sin(2 * np.pi * 22 * t_of(0.8)))) * env(t_of(0.8), 0.02, 0.3)
        + ring(t_of(0.8), [2800, 6200], 0.3, r) * 0.3,
    "bow": lambda r: _twang(r, 0.6, 165),
    "boulders": lambda r: _stone(r, 1.0),
    "pillar": lambda r: _stone(r, 1.2) + _thud(r, 1.2, 70, 35, 0.3) * 0.5,
    "barricade": lambda r: _stone(r, 0.9) * 0.8 + clicks(t_of(0.9), r, sorted(r.uniform(0.05, 0.5, 10)), [400, 900], 0.03) * 0.6,
    "bridge": lambda r: _stone(r, 0.9) * 0.6 + clicks(t_of(0.9), r, sorted(r.uniform(0.0, 0.7, 12)), [500, 1100], 0.02) * 0.5,
    "dome": lambda r: _glass(r, 1.2, [420, 630, 945, 1417], 0.6),
    "shards": lambda r: _glass(r, 0.7, [3200, 4700, 6900], 0.15) + clicks(t_of(0.7), r, sorted(r.uniform(0.0, 0.3, 14)), [5000, 7600], 0.02) * 0.4,
    "glyph": lambda r: _glass(r, 1.0, [660, 990, 1320], 0.5) * (1 + 0.5 * np.sin(2 * np.pi * 5 * t_of(1.0))),
    "totem": lambda r: _thud(r, 1.0, 60, 50, 0.3) * 0.6 + ring(t_of(1.0), [220, 330, 440], 0.5, r) * 0.4,
    "flask": lambda r: _glass(r, 0.5, [1800, 3500], 0.08) + band(r.standard_normal(int(0.5 * RATE)), 300, 2000) * env(t_of(0.5) - 0.05, 0.01, 0.15) * (t_of(0.5) > 0.05),
    "grenade": lambda r: clicks(t_of(0.9), r, [0.0, 0.05], [3000, 5000], 0.01) * 0.6
        + np.concatenate([np.zeros(int(0.3 * RATE)), (band(r.standard_normal(int(0.6 * RATE)), 40, 3000) * env(t_of(0.6), 0.002, 0.15) * 2.5)]),
    "mine": lambda r: clicks(t_of(0.6), r, [0.0, 0.12], [2600, 4200], 0.015) * 0.8 + np.sin(2 * np.pi * 1400 * t_of(0.6)) * env(t_of(0.6) - 0.2, 0.005, 0.12) * (t_of(0.6) > 0.2) * 0.3,
    "snare": lambda r: band(r.standard_normal(int(0.6 * RATE)), 700, 4000) * env(t_of(0.6), 0.001, 0.05) * 1.6 + _twang(r, 0.6, 330) * 0.4,
}


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    only = set(sys.argv[1:])  # names to write; all when none are given
    for i, (name, fn) in enumerate(SOUNDS.items()):
        if only and name not in only: continue
        for v in range(2):  # two takes of each, so a sound heard again isn't the same one
            write(f"{name}{v + 1}", fn(np.random.default_rng(252 + i * 7 + v)))
    for i, (name, fn) in enumerate(FLOOR_SOUNDS.items()):
        if only and name not in only: continue
        for v in range(2):
            write(f"{name}{v + 1}", fn(np.random.default_rng(900 + i * 7 + v)))
    for i, (name, fn) in enumerate(PLANT_SOUNDS.items()):
        if only and name not in only: continue
        for v in range(2):
            write(f"{name}{v + 1}", fn(np.random.default_rng(1700 + i * 7 + v)))
    for i, (name, fn) in enumerate(BUILTIN_SOUNDS.items()):
        if only and name not in only: continue
        for v in range(2):
            write(f"{name}{v + 1}", fn(np.random.default_rng(2500 + i * 7 + v)))
    print("wrote sounds to", os.path.normpath(OUT))
