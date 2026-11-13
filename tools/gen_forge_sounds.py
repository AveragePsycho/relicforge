"""Synthesises the workshop's own sounds (Jams 2026-11-13, workshop review item 3: the forge had none of its own; every
cue was a vanilla sound). One family, relicforge:forge.<name>, played by the station minigames (client.workshop.*), the
kiln (workshop.Kilns, CastingService, CastRelease) and the pour (client.workshop.ClientCastFx):

  hammer blows by weight, a whiff, the bellows, the kiln's fire and flare, the pour and its drips, the quench and a
  shorter hiss, the grindstone, a file, the lathe's cut, a treadle, thread and a stitch punched home, wire drawn and a
  die seated, a gem cleaved and a facet polished true, the Attunement Circle's ring and its lock, the Soul Font's
  binding, a casting set and knocked out, a faucet's valve, a work finished, a work shattered, and two kiln stone
  tells (amethyst's chime, nether brick's afterglow).

Pitches are low and neutral so the games' own pitch shifts (0.6 to 1.8) stay in a believable range.
Deterministic; needs numpy and ffmpeg (libvorbis). Run from the repo root: python3 tools/gen_forge_sounds.py
Also rewrites the forge.* block of sounds.json and the subtitles in en_us.json."""
import json, os, re, sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import gen_juice_sounds as j  # noqa: E402
from gen_juice_sounds import RATE, at, band, bell, env, noise, sweep, t_of, tone  # noqa: E402

ROOT = os.path.join(os.path.dirname(__file__), "..")
OUT = os.path.join(ROOT, "src/main/resources/assets/relicforge/sounds/forge")
SOUNDS_JSON = os.path.join(ROOT, "src/main/resources/assets/relicforge/sounds.json")
LANG = os.path.join(ROOT, "src/main/resources/assets/relicforge/lang/en_us.json")


def anvil(t, f, decay, start=0.0):
    """Steel on an anvil: a hard inharmonic ring (a bar's partials), brighter and shorter than a bell."""
    tt, on = at(t, start)
    out = np.zeros_like(t)
    for ratio, amp in ((1, 1), (2.32, 0.7), (3.9, 0.5), (5.83, 0.35), (8.1, 0.2)):
        out += amp * np.sin(2 * np.pi * f * ratio * tt) * np.exp(-tt / (decay / ratio ** 0.7))
    return out * on * np.clip(tt / 0.0008, 0, 1)


def strike(rng):
    """A clean blow on hot metal: the anvil rings under a short crack, the work's dull thud beneath."""
    t = t_of(0.7)
    return anvil(t, 620, 0.22) * 0.9 + noise(t, rng, 1500, 7000, 0.0005, 0.012) * 1.1 + sweep(t, 190, 110, 0.05) * 0.8


def strike_heavy(rng):
    """A heavy blow: lower, longer, more of the thud."""
    t = t_of(0.9)
    return anvil(t, 410, 0.32) * 0.9 + noise(t, rng, 800, 5000, 0.0008, 0.02) * 1.2 + sweep(t, 150, 70, 0.09) * 1.3


def strike_light(rng):
    """A light setting tap: a high tink, almost no body."""
    t = t_of(0.4)
    return anvil(t, 980, 0.12) * 0.8 + noise(t, rng, 3000, 9000, 0.0004, 0.006) * 0.8


def whiff(rng):
    """A blow that glanced: a dull clank on the anvil's face and a scuff."""
    t = t_of(0.35)
    return band(anvil(t, 300, 0.05) * 0.8 + noise(t, rng, 300, 1800, 0.002, 0.05), 80, 2600)


def bellows(rng):
    """One squeeze of the bellows: air pushed through a nozzle, a leathery creak at the end."""
    t = t_of(0.75)
    push = band(rng.standard_normal(len(t)), 250, 1800) * env(t, 0.12, 0.16)
    creak = tone(t, 150, 0.08, start=0.42, harmonics=(1, 0.6, 0.4)) * 0.25 * (1 + 0.5 * np.sin(2 * np.pi * 23 * t))
    return push + creak + noise(t, rng, 2000, 6000, 0.1, 0.1) * 0.25


def crackle(t, rng, rate, lo, hi):
    """Random short pops, {rate} a second."""
    out = np.zeros_like(t)
    n = max(1, int(rate * t[-1]))
    for s in rng.uniform(0, t[-1] * 0.9, n):
        out += noise(t, rng, lo, hi, 0.0005, rng.uniform(0.003, 0.012), start=s) * rng.uniform(0.3, 1.0)
    return out


def fire(rng):
    """The kiln's fire, a breath of it: a low roar with crackle."""
    t = t_of(1.2)
    roar = band(rng.standard_normal(len(t)), 60, 500) * env(t, 0.25, 0.5) * (1 + 0.3 * np.sin(2 * np.pi * 7 * t))
    return roar * 1.2 + crackle(t, rng, 14, 1500, 6000) * 0.5


def flare(rng):
    """The fire flaring up: a whoosh that climbs and bursts."""
    t = t_of(0.9)
    whoosh = band(rng.standard_normal(len(t)), 150, 2500) * env(t, 0.2, 0.2)
    return whoosh * 1.2 + sweep(t, 90, 260, 0.2) * 0.6 + crackle(t, rng, 20, 2000, 7000) * 0.4


def pour(rng):
    """Molten metal poured: a thick, low glug of a stream with a bright sizzle riding it."""
    t = t_of(1.6)
    stream = band(rng.standard_normal(len(t)), 120, 900) * env(t, 0.15, 0.7) * (1 + 0.5 * np.sin(2 * np.pi * 9 * t + np.sin(2 * np.pi * 2.3 * t)))
    sizzle = band(rng.standard_normal(len(t)), 3500, 9000) * env(t, 0.2, 0.6) * 0.35
    glug = sum(sweep(t, 220, 130, 0.05, start=s) * 0.5 for s in (0.1, 0.38, 0.7, 1.05))
    return stream * 1.3 + sizzle + glug


def drip(rng):
    """A drop of metal landing: a soft blip and a spit."""
    t = t_of(0.18)
    return sweep(t, 520, 240, 0.03) * 0.9 + noise(t, rng, 3000, 8000, 0.001, 0.02) * 0.5


def quench(rng):
    """Hot steel into the bath: a roar of steam that falls away to a simmer."""
    t = t_of(1.8)
    steam = band(rng.standard_normal(len(t)), 1500, 10000) * env(t, 0.02, 0.55)
    low = band(rng.standard_normal(len(t)), 150, 900) * env(t, 0.01, 0.2) * 0.9
    bubbles = sum(sweep(t, 300, 520, 0.02, start=s) * 0.25 for s in rng.uniform(0.15, 1.3, 14))
    return steam * 1.2 + low + bubbles


def hiss(rng):
    """A short hiss of steam: a spark or a drip on water."""
    t = t_of(0.45)
    return band(rng.standard_normal(len(t)), 2500, 11000) * env(t, 0.01, 0.12)


def grind(rng):
    """Steel on the turning stone: a gritty, ringing rasp."""
    t = t_of(0.5)
    rasp = band(rng.standard_normal(len(t)), 1800, 7000) * env(t, 0.03, 0.2) * (1 + 0.6 * np.sin(2 * np.pi * 41 * t))
    ring = (np.sin(2 * np.pi * 2350 * t) + 0.6 * np.sin(2 * np.pi * 3710 * t)) * env(t, 0.03, 0.18) * 0.25
    return rasp + ring + band(rng.standard_normal(len(t)), 150, 500) * env(t, 0.03, 0.2) * 0.4


def file_(rng):
    """One stroke of a file: a short dry rasp, teeth catching."""
    t = t_of(0.28)
    return band(rng.standard_normal(len(t)), 1200, 5000) * env(t, 0.02, 0.07) * (1 + 0.8 * np.sign(np.sin(2 * np.pi * 180 * t)))


def lathe(rng):
    """A chisel on the turning work: a hollow, steady shaving sound."""
    t = t_of(0.4)
    cut = band(rng.standard_normal(len(t)), 700, 3200) * env(t, 0.03, 0.14) * (1 + 0.5 * np.sin(2 * np.pi * 28 * t))
    return cut + tone(t, 240, 0.12, harmonics=(1, 0.4)) * 0.2


def treadle(rng):
    """A treadle or a crank coming round: a wooden knock and a creak."""
    t = t_of(0.3)
    return band(sweep(t, 210, 120, 0.035) * 1.2 + noise(t, rng, 300, 1500, 0.001, 0.02) * 0.8, 70, 2500) \
        + tone(t, 330, 0.05, start=0.09, harmonics=(1, 0.5, 0.3)) * 0.15


def thread(rng):
    """Waxed thread pulled through leather: a soft, rising zip."""
    t = t_of(0.3)
    f = 900 + 1400 * np.clip(t / 0.25, 0, 1)
    zip_ = np.sin(2 * np.pi * np.cumsum(f) / RATE) * env(t, 0.03, 0.1) * 0.15
    return band(rng.standard_normal(len(t)), 1500, 5000) * env(t, 0.04, 0.09) * 0.9 + zip_


def stitch(rng):
    """A stitch pulled home: an awl's punch and the thread snapping taut."""
    t = t_of(0.3)
    return band(sweep(t, 260, 140, 0.03) * 1.1 + noise(t, rng, 500, 2500, 0.001, 0.02), 90, 3000) \
        + tone(t, 1100, 0.04, start=0.05, harmonics=(1, 0.4)) * 0.35


def wire(rng):
    """Wire drawn through a die: a thin metallic sing under strain."""
    t = t_of(0.45)
    sing = sum(np.sin(2 * np.pi * f * t + 3 * np.sin(2 * np.pi * 6 * t)) * a for f, a in ((1480, 0.5), (2960, 0.3), (4390, 0.2)))
    return sing * env(t, 0.05, 0.16) + band(rng.standard_normal(len(t)), 3000, 9000) * env(t, 0.04, 0.12) * 0.4


def die(rng):
    """A die seated in the draw plate: a small bright click of steel."""
    t = t_of(0.25)
    return anvil(t, 1500, 0.06) * 0.7 + noise(t, rng, 4000, 10000, 0.0004, 0.004)


def cleave(rng):
    """A gem cleaved along its grain: a crisp glassy crack and a bright ring."""
    t = t_of(0.6)
    return noise(t, rng, 3500, 11000, 0.0004, 0.01) * 1.2 + bell(t, 2200, 0.22) * 0.7 + bell(t, 3300, 0.16, start=0.01) * 0.4


def facet(rng):
    """A facet polished true: a clear, singing glass note."""
    t = t_of(0.9)
    return bell(t, 1320, 0.45) * 0.7 + bell(t, 1980, 0.5, start=0.03) * 0.45 + noise(t, rng, 6000, 12000, 0.01, 0.08) * 0.08


def ring(rng):
    """A ring of the Attunement Circle humming: a soft bowed tone (pitched by the game to the ring's note)."""
    t = t_of(0.8)
    hum = sum(np.sin(2 * np.pi * 330 * h * t) * a for h, a in ((1, 1), (2, 0.35), (3, 0.18), (4.02, 0.08)))
    return hum * env(t, 0.12, 0.3) * (1 + 0.08 * np.sin(2 * np.pi * 5 * t))


def ring_true(rng):
    """A ring locking true: the hum resolves into a struck fifth."""
    t = t_of(1.1)
    return bell(t, 440, 0.6) * 0.8 + bell(t, 660, 0.7, start=0.05) * 0.6 + bell(t, 880, 0.5, start=0.1) * 0.3


def soul(rng):
    """The Soul Font binding: breath drawn down into the bowl, a low note left behind."""
    t = t_of(1.4)
    f = 2400 - 1900 * np.clip(t / 0.9, 0, 1)
    X = rng.standard_normal(len(t))
    breath = sum(band(X, lo, lo * 1.6) * np.exp(-((f - lo * 1.3) / 500) ** 2) for lo in (300, 500, 800, 1200, 1800))
    return breath * env(t, 0.25, 0.5) * 1.4 + tone(t, 98, 0.5, start=0.7, harmonics=(1, 0.5, 0.2)) * 0.6


def set_(rng):
    """A casting setting in its mold: the tick and ping of cooling metal."""
    t = t_of(0.9)
    return sum(anvil(t, f, 0.05, start=s) * a for f, s, a in ((1900, 0.0, 0.5), (2400, 0.22, 0.4), (1700, 0.5, 0.35))) \
        + crackle(t, rng, 10, 2500, 8000) * 0.3


def knock_out(rng):
    """A casting knocked out of its mold: a wooden rap, then metal ringing on the table."""
    t = t_of(0.8)
    rap = band(sweep(t, 240, 150, 0.03) + noise(t, rng, 400, 2000, 0.001, 0.015), 100, 2600)
    return rap * 1.1 + anvil(t, 760, 0.25, start=0.07) * 0.8 + noise(t, rng, 2000, 7000, 0.0005, 0.01, start=0.07) * 0.6


def faucet(rng):
    """A faucet's valve thrown: an iron clunk and a short squeal."""
    t = t_of(0.45)
    squeal = tone(t, 880, 0.05, start=0.06, harmonics=(1, 0.5)) * 0.2 * (1 + np.sin(2 * np.pi * 31 * t))
    return band(anvil(t, 260, 0.08) + sweep(t, 160, 90, 0.05) * 1.2 + noise(t, rng, 500, 2500, 0.001, 0.02), 60, 4000) + squeal


def finish(rng):
    """A work finished: one true blow, and the piece ringing clear after it."""
    t = t_of(1.6)
    return anvil(t, 620, 0.2) * 0.6 + noise(t, rng, 1500, 7000, 0.0005, 0.012) * 0.7 \
        + bell(t, 1244, 0.7, start=0.05) * 0.6 + bell(t, 1866, 0.8, start=0.09) * 0.4


def shatter(rng):
    """A work shattering: a crack through hot metal and the pieces scattering."""
    t = t_of(1.0)
    crack = noise(t, rng, 600, 6000, 0.0005, 0.03) * 1.4 + sweep(t, 180, 60, 0.12) * 1.0
    bits = sum(anvil(t, f, 0.06, start=s) * 0.35 for f, s in zip(rng.uniform(900, 3200, 9), rng.uniform(0.05, 0.6, 9)))
    return crack + bits


def chime(rng):
    """Kiln stones: amethyst walls ringing as the kiln holds its stoke."""
    t = t_of(1.4)
    return sum(bell(t, f, 0.6, start=s) * a for f, s, a in ((1568, 0, 0.6), (2093, 0.12, 0.45), (2349, 0.27, 0.35)))


def afterglow(rng):
    """Kiln stones: nether brick walls ticking as they give their heat back."""
    t = t_of(1.0)
    return crackle(t, rng, 9, 900, 3500) + band(rng.standard_normal(len(t)), 80, 300) * env(t, 0.3, 0.4) * 0.5


# name -> (function, subtitle)
SOUNDS = {
    "strike": (strike, "Hammer strikes"), "strike_heavy": (strike_heavy, "Heavy hammer blow"),
    "strike_light": (strike_light, "Hammer taps"), "whiff": (whiff, "Hammer glances off"),
    "bellows": (bellows, "Bellows blow"), "fire": (fire, "Kiln burns"), "flare": (flare, "Kiln flares"),
    "pour": (pour, "Metal pours"), "drip": (drip, "Metal drips"), "quench": (quench, "Steel quenches"), "hiss": (hiss, "Steam hisses"),
    "grind": (grind, "Grindstone grinds"), "file": (file_, "File rasps"), "lathe": (lathe, "Lathe cuts"),
    "treadle": (treadle, "Treadle turns"), "thread": (thread, "Thread pulls"), "stitch": (stitch, "Stitch pulled home"),
    "wire": (wire, "Wire draws"), "die": (die, "Die seats"), "cleave": (cleave, "Gem cleaves"), "facet": (facet, "Facet rings true"),
    "ring": (ring, "Ring hums"), "ring_true": (ring_true, "Ring locks true"), "soul": (soul, "Soul binds"),
    "set": (set_, "Casting sets"), "knock_out": (knock_out, "Casting knocked out"), "faucet": (faucet, "Faucet opens"),
    "finish": (finish, "Work finished"), "shatter": (shatter, "Work shatters"),
    "chime": (chime, "Kiln walls chime"), "afterglow": (afterglow, "Kiln walls tick"),
}


def declare():
    """The forge.* block of sounds.json and the subtitles, rewritten in place."""
    with open(SOUNDS_JSON, encoding="utf-8") as f:
        text = f.read()
    text = re.sub(r',?\n  "forge\.[a-z_]+": \{[^}]*\}', "", text)
    block = "".join(',\n  "forge.%s": {\n    "subtitle": "subtitles.relicforge.forge.%s",\n    "sounds": ["relicforge:forge/%s"]\n  }' % (n, n, n)
                    for n in SOUNDS)
    end = text.rstrip().rfind("}")
    text = text[:end].rstrip() + block + "\n}\n"
    json.loads(text)
    with open(SOUNDS_JSON, "w", encoding="utf-8") as f:
        f.write(text)
    with open(LANG, encoding="utf-8") as f:
        lines = [l for l in f.read().split("\n") if not l.startswith('  "subtitles.relicforge.forge.')]
    last = max(i for i, l in enumerate(lines) if l.startswith('  "'))
    if not lines[last].endswith(","):
        lines[last] += ","
    subs = ['  "subtitles.relicforge.forge.%s": %s,' % (n, json.dumps(s)) for n, (_, s) in SOUNDS.items()]
    subs[-1] = subs[-1][:-1]
    lines[last + 1:last + 1] = subs
    text = "\n".join(lines)
    json.loads(text)
    with open(LANG, "w", encoding="utf-8") as f:
        f.write(text)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    j.OUT = OUT
    only = set(sys.argv[1:])
    for i, (name, (fn, _)) in enumerate(SOUNDS.items()):
        if only and name not in only:
            continue
        j.write(name, fn(np.random.default_rng(813 + i * 7)))
    declare()
    print("wrote", len(SOUNDS), "sounds to", os.path.normpath(OUT))
