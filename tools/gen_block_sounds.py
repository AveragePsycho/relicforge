"""Plan 07 (block feel, 2026-11-15): six own block sound sets, so placing, walking on, hitting and breaking the mod's
blocks sounds like the mod rather than vanilla stone, metal or wool:

  seared         dense fired brick (the kiln family, casting basin and table, chimney): a short dull clack, a little grit
  brassware      small bright fittings (faucet, valves, draw plate, ratchet...): a tight tick with a brief sweet ring
  office_carpet  Backrooms and Hotel carpet: a muffled, slightly synthetic thump, a faint scuff on steps
  ceiling_tile   ceiling tiles, wallpaper panels, partitions: a light chalky crunch, hollow behind
  chitin         Blight chitin, comb, Works casings: a dry clicky crack with a short woody resonance, never wet
  glassware      lab glass (alembic, flasks, drip cooler, loupes): a high short clink; breaking is a small tinkle

Each set has break, step, place, hit and fall (step and hit three variants, the others two), as relicforge:block.<set>.<kind>,
each with its own subtitle. Mono, dry (the pack runs Sound Physics Remastered, which adds the room), under 0.6 s,
peak-normalised to the forge family's level; steps at half the level of places. Pitched so the game's 0.8-1.2 random
pitch stays believable. registry.ModSoundTypes builds the SoundTypes from these events.
Deterministic; needs numpy and ffmpeg (libvorbis). Run from the repo root: python3 tools/gen_block_sounds.py
Also rewrites the block.* block of sounds.json and the matching subtitles in en_us.json."""
import json, os, re, subprocess, sys, tempfile, wave

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
from gen_juice_sounds import RATE, at, band, env, noise, t_of, tone  # noqa: E402

ROOT = os.path.join(os.path.dirname(__file__), "..")
OUT = os.path.join(ROOT, "src/main/resources/assets/relicforge/sounds/block")
SOUNDS_JSON = os.path.join(ROOT, "src/main/resources/assets/relicforge/sounds.json")
LANG = os.path.join(ROOT, "src/main/resources/assets/relicforge/lang/en_us.json")

KINDS = ("break", "step", "place", "hit", "fall")
VARIANTS = {"break": 2, "step": 3, "place": 2, "hit": 3, "fall": 2}
# How loud each kind is against a place (1.0 = the forge family's peak).
LEVEL = {"break": 1.0, "place": 1.0, "step": 0.5, "hit": 0.6, "fall": 0.8}


def partial(t, f, decay, start=0.0):
    tt, on = at(t, start)
    return np.sin(2 * np.pi * f * tt) * np.exp(-tt / decay) * on * np.clip(tt / 0.0006, 0, 1)


def grains(t, rng, n, lo, hi, span, start=0.0, size=(0.002, 0.007)):
    """n tiny noise grains scattered over {span} seconds from {start}."""
    out = np.zeros_like(t)
    for s in rng.uniform(start, start + span, n):
        out += noise(t, rng, lo, hi, 0.0004, rng.uniform(*size), start=s) * rng.uniform(0.35, 1.0)
    return out


def click(t, rng, start=0.0, lo=2000, hi=9000, decay=0.0015):
    return noise(t, rng, lo, hi, 0.0002, decay, start=start)


# ---- the six materials: each (kind, rng) -> samples ----------------------------------------------------------------

def seared(kind, rng):
    """Dense fired brick: band-passed clack, a low thud, sparse grit after. No ring."""
    big = kind in ("break", "fall")
    t = t_of(0.45 if big else 0.25)
    clack = noise(t, rng, 300, 1800, 0.0005, 0.025 if kind != "step" else 0.012) * 1.3
    thud = tone(t, 180 * rng.uniform(0.92, 1.08) * (0.8 if kind == "fall" else 1), 0.05 if big else 0.03, harmonics=(1, 0.3)) * 0.9
    grit = grains(t, rng, 14 if kind == "break" else 6, 1500, 6000, 0.04 if kind != "break" else 0.12, start=0.02) * 0.35
    if kind == "break":
        grit += grains(t, rng, 8, 400, 2000, 0.15, start=0.05, size=(0.006, 0.02)) * 0.5  # crumbling chunks
    return clack + thud + grit


def brassware(kind, rng):
    """A small bright fitting: a 6 ms click over two inharmonic partials near 2.1 and 3.4 kHz, 90 ms. Never a clang."""
    t = t_of(0.3 if kind != "break" else 0.45)
    f = rng.uniform(0.96, 1.04)
    ring = (partial(t, 2100 * f, 0.09) + 0.6 * partial(t, 3400 * f, 0.06)) * (0.5 if kind in ("step", "hit") else 0.8)
    out = click(t, rng, decay=0.006 if kind != "step" else 0.003) * 1.2 + ring
    out += tone(t, 320 * f, 0.02) * 0.35  # the body it is screwed to
    if kind == "break":
        out += 0.6 * (partial(t, 2600 * f, 0.07, start=0.06) + click(t, rng, start=0.06) * 0.8)  # a second part coming loose
    if kind == "fall":
        out = band(out, 200, 6000) + tone(t, 140, 0.05) * 0.6
    return out


def office_carpet(kind, rng):
    """Muffled synthetic thump: low-passed noise under 500 Hz and a soft 110 Hz body; steps add a faint scuff."""
    t = t_of(0.3 if kind in ("break", "fall") else 0.2)
    thump = noise(t, rng, 40, 500, 0.002, 0.06 if kind != "step" else 0.035) * 1.2
    body = tone(t, 110 * rng.uniform(0.94, 1.06), 0.06, harmonics=(1, 0.2)) * 0.7
    out = thump + body
    if kind == "step":
        out += noise(t, rng, 1000, 3000, 0.008, 0.03, start=0.01) * 0.18  # the scuff, very quiet
    if kind == "break":
        out += noise(t, rng, 300, 1600, 0.01, 0.06, start=0.03) * 0.6  # backing tearing up
    return out


def ceiling_tile(kind, rng):
    """Chalky mineral fibre: three to five tiny crunchy grains over 70 ms, a hollow 240 Hz knock under them."""
    t = t_of(0.35 if kind == "break" else 0.22)
    n = int(rng.integers(3, 6)) * (3 if kind == "break" else 1)
    crunch = grains(t, rng, n, 800, 4000, 0.07 if kind != "break" else 0.16, size=(0.003, 0.01)) * 0.9
    knock = tone(t, 240 * rng.uniform(0.94, 1.06), 0.035, harmonics=(1, 0.5, 0.2)) * (0.4 if kind == "step" else 0.7)
    return crunch + knock


def chitin(kind, rng):
    """Dry insect shell: a 3 ms click, a band near 900 Hz (Q about 8) dying in 80 ms; breaking adds a second click."""
    t = t_of(0.3 if kind == "break" else 0.2)
    f = 900 * rng.uniform(0.93, 1.07)
    res = band(click(t, rng, decay=0.003, lo=300, hi=6000) * 6, f - f / 16, f + f / 16) * env(t, 0.0005, 0.08) * 2.5
    out = click(t, rng, decay=0.003) * 1.1 + res + partial(t, f, 0.05) * 0.4
    if kind == "break":
        out += click(t, rng, start=0.02, decay=0.003) * 0.7 + partial(t, f * 1.35, 0.04, start=0.02) * 0.3
    if kind == "fall":
        out += tone(t, 160, 0.04) * 0.5
    return out


def glassware(kind, rng):
    """Thin lab glass: partials at 3.2, 5.1 and 7.4 kHz, 120 ms; breaking is four to six staggered micro-clinks."""
    t = t_of(0.5 if kind == "break" else 0.25)
    f = rng.uniform(0.95, 1.05)

    def clink(start, amp):
        return amp * (partial(t, 3200 * f, 0.12, start) + 0.5 * partial(t, 5100 * f, 0.08, start)
                      + 0.3 * partial(t, 7400 * f, 0.05, start) + click(t, rng, start, 3000, 11000, 0.001) * 0.6)

    if kind == "break":
        out = clink(0, 0.8)
        for s in sorted(rng.uniform(0.02, 0.2, int(rng.integers(4, 7)))):
            g = rng.uniform(1.1, 1.8)
            out += rng.uniform(0.25, 0.6) * (partial(t, 3200 * f * g, 0.04, s) + 0.4 * partial(t, 5100 * f * g, 0.03, s))
        return out
    if kind == "step":
        return clink(0, 0.5)
    if kind == "fall":
        return clink(0, 0.8) + tone(t, 200, 0.03) * 0.4
    return clink(0, 1.0)


SETS = {
    "seared": (seared, "Seared brick"), "brassware": (brassware, "Brass fitting"), "office_carpet": (office_carpet, "Carpet"),
    "ceiling_tile": (ceiling_tile, "Ceiling tile"), "chitin": (chitin, "Chitin"), "glassware": (glassware, "Lab glass"),
}
# Subtitles: the material in the mod's words, then what happened to it.
VERB = {"break": "breaks", "step": "underfoot", "place": "placed", "hit": "struck", "fall": "landed on"}
CRACK = {"chitin": {"break": "cracks"}, "glassware": {"break": "tinkles apart"}, "ceiling_tile": {"break": "crumbles"}}


def subtitle(s, kind):
    return SETS[s][1] + " " + CRACK.get(s, {}).get(kind, VERB[kind])


def write(path, x, level):
    x = x - x.mean()
    x = x[: int(0.6 * RATE) - 1]
    tail = int(0.01 * RATE)
    x[-tail:] *= np.linspace(1, 0, tail)
    x = x / max(1e-9, np.abs(x).max()) * 0.85 * level
    pcm = (x * 32767).astype(np.int16)
    with tempfile.TemporaryDirectory() as d:
        wav = os.path.join(d, "s.wav")
        with wave.open(wav, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", "-ac", "1",
                        "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact", path], check=True)


def events():
    return [(s, k) for s in SETS for k in KINDS]


def declare():
    with open(SOUNDS_JSON, encoding="utf-8") as f:
        text = f.read()
    text = re.sub(r',?\n  "block\.[a-z_]+\.[a-z]+": \{[^}]*\}', "", text)
    block = ""
    for s, k in events():
        files = ", ".join('"relicforge:block/%s/%s%d"' % (s, k, i + 1) for i in range(VARIANTS[k]))
        block += ',\n  "block.%s.%s": {\n    "subtitle": "subtitles.relicforge.block.%s.%s",\n    "sounds": [%s]\n  }' % (s, k, s, k, files)
    end = text.rstrip().rfind("}")
    text = text[:end].rstrip() + block + "\n}\n"
    json.loads(text)
    with open(SOUNDS_JSON, "w", encoding="utf-8") as f:
        f.write(text)
    with open(LANG, encoding="utf-8") as f:
        lines = [l for l in f.read().split("\n") if not l.startswith('  "subtitles.relicforge.block.')]
    last = max(i for i, l in enumerate(lines) if l.startswith('  "'))
    if not lines[last].endswith(","):
        lines[last] += ","
    subs = ['  "subtitles.relicforge.block.%s.%s": %s,' % (s, k, json.dumps(subtitle(s, k))) for s, k in events()]
    subs[-1] = subs[-1][:-1]
    lines[last + 1:last + 1] = subs
    text = "\n".join(lines)
    json.loads(text)
    with open(LANG, "w", encoding="utf-8") as f:
        f.write(text)


if __name__ == "__main__":
    for si, (s, (fn, _)) in enumerate(SETS.items()):
        os.makedirs(os.path.join(OUT, s), exist_ok=True)
        for ki, k in enumerate(KINDS):
            for v in range(VARIANTS[k]):
                rng = np.random.default_rng(4071 + si * 100 + ki * 10 + v)
                write(os.path.join(OUT, s, "%s%d.ogg" % (k, v + 1)), fn(k, rng), LEVEL[k])
    declare()
    print("wrote", sum(VARIANTS.values()) * len(SETS), "sounds in", len(SETS), "sets to", os.path.normpath(OUT))
