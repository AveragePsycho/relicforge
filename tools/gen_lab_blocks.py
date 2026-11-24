"""The Research Floor's alien lab (Jams 2026-11-02, step 1): the House's dark alloy and its twelve pieces of lab
equipment (secret/lab/LabRegistry). Blocky, like every model in the mod: the strangeness is in the proportions (tall,
narrow, octagonal), the dark violet-grey alloy and the light that pools out of the machines, cyan-white from the House
and amber from its runes. Things that move are animated textures (the belt, the loom's script, the lathe's drum, the
vat's bubbles, the conduit's pulse, the console's screen, the grinder's teeth).

Writes textures, block models (through zfight.tidy), blockstates, item models and English names.
Run from the repo root: python3 tools/gen_lab_blocks.py   (then python3 tools/lab_preview.py for the contact sheet)
"""
import json, math, os, random, sys
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import zfight
from pixel_kit import Tex, ramp

ROOT = "src/main/resources/assets/relicforge"
TEX = f"{ROOT}/textures/block"
ALLOY = (54, 51, 66)          # the House's alloy: dark, a little violet
SEAM = (26, 24, 33)
EDGE = (70, 66, 84)
GLOW = (120, 236, 220)        # the House's own light
AMBER = (255, 176, 84)        # its runes when they work
FLUID = (86, 132, 92)         # the vats' murk


def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(v * k) for v in c[:3])


def mix(a, b, t):
    return tuple(clamp(a[i] * (1 - t) + b[i] * t) for i in range(3))


def rgba(c, a=255):
    return tuple(c[:3]) + (a,)


def save(img, name, frametime=None):
    img.save(f"{TEX}/{name}.png")
    meta = f"{TEX}/{name}.png.mcmeta"
    if frametime:
        with open(meta, "w") as f:
            json.dump({"animation": {"frametime": frametime, "interpolate": False}}, f)
    elif os.path.exists(meta):
        os.remove(meta)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=1)
        f.write("\n")


# ---------------------------------------------------------------------------------------------- textures

def noise_fill(img, base, seed, amp=0.05, x0=0, y0=0, w=16, h=16, grain=True):
    r = random.Random(seed)
    px = img.load()
    rows = [1 + r.uniform(-amp, amp) for _ in range(h)]
    for y in range(h):
        for x in range(w):
            k = (rows[y] if grain else 1) * (1 + r.uniform(-amp * 0.6, amp * 0.6))
            px[x0 + x, y0 + y] = rgba(shade(base, k))


def bevel(img, x0, y0, x1, y1, base=ALLOY, hi=1.3, lo=0.62):
    """A raised plate's lit top-left edge and dark bottom-right edge (inclusive pixel box)."""
    px = img.load()
    for x in range(x0, x1 + 1):
        px[x, y0] = rgba(shade(base, hi))
        px[x, y1] = rgba(shade(base, lo))
    for y in range(y0, y1 + 1):
        px[x0, y] = rgba(shade(base, hi * 0.95))
        px[x1, y] = rgba(shade(base, lo * 1.05))


# Jams 2026-11-02: the first panels (cut corners, two lit pins, one seam) read as faces when tiled. The House's alloy
# is now laid in staggered plates of different cuts, with no paired lights and nothing symmetric, in four variants the
# block picks between at random so no grid of the same plate builds up.
ALLOY_CUTS = (("h", 6), ("v", 10), ("hv", (10, 5)), ("none", None))


def plate_edges(px, x0, y0, x1, y1):
    """One plate's seam (top/left) and soft bevel inside it."""
    for x in range(x0, x1 + 1):
        px[x, y0] = rgba(SEAM)
        if y0 + 1 <= y1:
            px[x, y0 + 1] = rgba(shade(ALLOY, 1.14))
    for y in range(y0, y1 + 1):
        px[x0, y] = rgba(SEAM)
        if x0 + 1 <= x1 and y > y0:
            px[x0 + 1, y] = rgba(shade(ALLOY, 1.08))
    for x in range(x0 + 1, x1 + 1):
        px[x, y1] = rgba(shade(ALLOY, 0.8))
    for y in range(y0 + 1, y1 + 1):
        px[x1, y] = rgba(shade(ALLOY, 0.84))


def alloy(seed=1, variant=0):
    """A wall panel: alloy plates cut one of four ways, a run of rivets along one seam, a scuff or two."""
    r = random.Random(seed * 31 + variant)
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, ALLOY, seed * 7 + variant, 0.045)
    px = img.load()
    cut, at = ALLOY_CUTS[variant % 4]
    plates = [(0, 0, 15, 15)]
    if cut == "h":
        plates = [(0, 0, 15, at - 1), (0, at, 15, 15)]
    elif cut == "v":
        plates = [(0, 0, at - 1, 15), (at, 0, 15, 15)]
    elif cut == "hv":
        h, v = at
        plates = [(0, 0, 15, h - 1), (0, h, v - 1, 15), (v, h, 15, 15)]
    for pl in plates:
        plate_edges(px, *pl)
    # Sometimes a run of four rivets along one wide plate's top edge (never a pair: pairs read as eyes).
    x0, y0, x1, y1 = plates[r.randrange(len(plates))]
    if x1 - x0 >= 10 and y1 - y0 >= 5 and r.random() < 0.6:
        start = x0 + 2 + r.randrange((x1 - x0) - 8)
        for k in range(4):
            px[start + k * 2, y0 + 3] = rgba(shade(ALLOY, 0.55))
            px[start + k * 2, y0 + 2] = rgba(shade(ALLOY, 1.2))
    # Scuffs: faint short diagonal scratches, placed off any centre.
    for _ in range(1 + r.randrange(2)):
        sx, sy = r.randrange(2, 13), r.randrange(2, 13)
        for k in range(r.randrange(2, 4)):
            if sx + k < 15 and sy + k < 15 and px[sx + k, sy + k][:3] != SEAM:
                px[sx + k, sy + k] = rgba(shade(ALLOY, 1.1))
    return img


def alloy_floor():
    """The floor: four plates to a block, each with a ridged tread, dark grooves between."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, shade(ALLOY, 0.92), 3, 0.04, grain=False)
    px = img.load()
    for q in (0, 8):
        for i in range(16):
            px[q, i] = rgba(SEAM)
            px[i, q] = rgba(SEAM)
        for i in range(16):
            if i % 8:
                px[q + 1, i] = rgba(shade(ALLOY, 1.15)) if i % 8 else px[q + 1, i]
                px[i, q + 1] = rgba(shade(ALLOY, 1.2)) if i % 8 else px[i, q + 1]
    for (ox, oy) in ((0, 0), (8, 8)):
        for y in range(3, 7, 2):
            for x in range(3, 7):
                px[ox + x, oy + y] = rgba(shade(ALLOY, 1.08))
                px[ox + x, oy + y + 1] = rgba(shade(ALLOY, 0.78))
    for (ox, oy) in ((8, 0), (0, 8)):
        for x in range(3, 7, 2):
            for y in range(3, 7):
                px[ox + x, oy + y] = rgba(shade(ALLOY, 1.08))
                px[ox + x + 1, oy + y] = rgba(shade(ALLOY, 0.78))
    return img


def trim():
    """The trim band: a plate above and below the channel the glow strip sits in, their seams staggered, no lights."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, ALLOY, 7, 0.045)
    px = img.load()
    plate_edges(px, 0, 0, 15, 5)
    plate_edges(px, 0, 10, 15, 15)
    for y in range(0, 6):
        px[11, y] = rgba(SEAM)
        px[12, y] = rgba(shade(ALLOY, 1.08))
    for y in range(10, 16):
        px[4, y] = rgba(SEAM)
        px[5, y] = rgba(shade(ALLOY, 1.08))
    for x in range(16):
        px[x, 6] = rgba(SEAM)
        px[x, 9] = rgba(SEAM)
        px[x, 7] = rgba(shade(ALLOY, 0.6))
        px[x, 8] = rgba(shade(ALLOY, 0.6))
    return img


def glow_strip(frames=1, colour=GLOW, pulse=False):
    """A lit strip, bright in the middle; with pulse, a brighter knot runs along it."""
    img = Image.new("RGBA", (16, 16 * frames))
    px = img.load()
    for f in range(frames):
        for y in range(16):
            for x in range(16):
                k = 0.78 + 0.22 * (1 - abs(y - 7.5) / 8)
                if pulse:
                    d = min(abs(x - f * 16 / frames), 16 - abs(x - f * 16 / frames))
                    k += 0.35 * max(0, 1 - d / 3)
                px[x, f * 16 + y] = rgba(mix(colour, (255, 255, 255), max(0, k - 0.95) * 2) if k > 0.95 else shade(colour, k))
    return img


def lamp():
    """The pool lamp: an octagonal lens in an alloy rim, white-cyan at the heart."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, ALLOY, 11, 0.04)
    px = img.load()
    for y in range(16):
        for x in range(16):
            dx, dy = abs(x - 7.5), abs(y - 7.5)
            d = max(dx, dy, (dx + dy) / 1.35)
            if d < 5.6:
                px[x, y] = rgba(mix(GLOW, (245, 255, 252), max(0, 1 - d / 5.6) ** 0.7))
            elif d < 6.6:
                px[x, y] = rgba(shade(ALLOY, 1.35))
    bevel(img, 0, 0, 15, 15)
    return img


def glass():
    """Vat glass: nearly clear, a pale edge and two highlight streaks."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = (170, 230, 220, 34)
        px[0, y] = px[15, y] = (190, 240, 232, 120)
    for y in range(1, 15):
        px[3, y] = (230, 255, 250, 110)
        if 3 < y < 12:
            px[5, y] = (230, 255, 250, 70)
    return img


def fluid(frames=16):
    """The vats' murk, bubbles rising through it."""
    r = random.Random(41)
    bubbles = [(r.randrange(1, 15), r.uniform(0, 16), r.uniform(0.6, 1.4)) for _ in range(7)]
    img = Image.new("RGBA", (16, 16 * frames))
    px = img.load()
    for f in range(frames):
        rr = random.Random(5)
        for y in range(16):
            for x in range(16):
                k = 0.82 + 0.18 * math.sin((x * 0.7 + y * 0.3 + f * 0.4)) * 0.5 + rr.uniform(-0.04, 0.04)
                px[x, f * 16 + y] = rgba(shade(FLUID, k), 150)
        for bx, by, sp in bubbles:
            y = int((by - f * sp * 16 / frames * 2) % 16)
            px[bx, f * 16 + y] = (200, 240, 205, 230)
            if y + 1 < 16:
                px[bx, f * 16 + y + 1] = (150, 200, 160, 220)
    return img


def specimen():
    """The thing in the vat: blocky, pale, a seam of stitches, one dark eye socket."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, (176, 168, 150), 13, 0.06, grain=False)
    px = img.load()
    for y in range(16):
        px[8, y] = rgba((120, 92, 86))
        if y % 3 == 0:
            px[7, y] = px[9, y] = rgba((96, 70, 66))
    px[4, 4] = px[5, 4] = px[4, 5] = px[5, 5] = rgba((24, 20, 22))
    return img


def rune_stone(frames=8):
    """The lathe's drum: a band of rune stone, its etched glyphs turning past (amber where the cutter has been)."""
    r = random.Random(17)
    glyphs = [[(r.randrange(16), r.random() < 0.5) for _ in range(16)] for _ in range(4)]
    img = Image.new("RGBA", (16, 16 * frames))
    px = img.load()
    for f in range(frames):
        for y in range(16):
            for x in range(16):
                px[x, f * 16 + y] = rgba(shade((92, 96, 104), 0.9 + 0.1 * math.cos((y + f * 2) * 0.8)))
        for g in range(4):
            gy = (g * 4 + f * 2) % 16
            for x in range(2, 14):
                if (x + g) % 3 == 0 or (x * 7 + g) % 5 == 0:
                    px[x, f * 16 + gy] = rgba(AMBER if x < 9 else shade(AMBER, 0.55))
            px[2 + g * 3, f * 16 + (gy + 1) % 16] = rgba(shade(AMBER, 0.7))
    return img


def script(frames=12):
    """The loom's weave: lit House Script threads, one row of glyphs written per frame and scrolling up."""
    r = random.Random(23)
    rows = []
    for _ in range(16):
        row = [0] * 16
        x = r.randrange(0, 2)
        while x < 16:
            w = r.randrange(1, 4)
            for k in range(w):
                if x + k < 16: row[x + k] = 1
            x += w + r.randrange(1, 3)
        rows.append(row)
    img = Image.new("RGBA", (16, 16 * frames), (0, 0, 0, 0))
    px = img.load()
    for f in range(frames):
        for y in range(16):
            row = rows[(y + f) % 16]
            for x in range(16):
                if y % 2 == 0 and row[x]:
                    px[x, f * 16 + y] = rgba(GLOW if y > 2 else (240, 255, 252))
                elif x % 4 == 0:
                    px[x, f * 16 + y] = (60, 110, 104, 160)   # the warp
    return img


def screen(frames=8):
    """The console's screen: a glyph readout scrolling, a sweep line."""
    r = random.Random(29)
    lines = [[r.random() < 0.55 for _ in range(12)] for _ in range(24)]
    img = Image.new("RGBA", (16, 16 * frames))
    px = img.load()
    for f in range(frames):
        for y in range(16):
            for x in range(16):
                px[x, f * 16 + y] = rgba((10, 28, 30))
        for y in range(2, 14, 2):
            line = lines[(y // 2 + f) % 24]
            for x in range(2, 14):
                if line[x - 2]:
                    px[x, f * 16 + y] = rgba(GLOW)
        sy = (f * 2) % 16
        for x in range(16):
            px[x, f * 16 + sy] = rgba(mix(px[x, f * 16 + sy], (200, 255, 248), 0.35))
    return img


def keys():
    """The console's desk: rows of glyph keys, a few lit."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, shade(ALLOY, 0.85), 31, 0.03)
    px = img.load()
    r = random.Random(31)
    for y in range(2, 15, 3):
        for x in range(1, 15, 3):
            lit = r.random() < 0.35
            c = GLOW if lit else shade(ALLOY, 1.4)
            px[x, y] = px[x + 1, y] = rgba(c)
            px[x, y + 1] = px[x + 1, y + 1] = rgba(shade(c, 0.7))
    bevel(img, 0, 0, 15, 15, shade(ALLOY, 0.85))
    return img


def teeth(frames=4):
    """A grinder roller: rows of steel teeth turning."""
    img = Image.new("RGBA", (16, 16 * frames))
    px = img.load()
    for f in range(frames):
        for y in range(16):
            for x in range(16):
                ph = (y + f) % 4
                c = (150, 150, 158) if ph == 0 else (110, 110, 118) if ph == 1 else (64, 62, 70)
                if (x // 2) % 2 == 1 and ph == 0:
                    c = (186, 184, 190)
                px[x, f * 16 + y] = rgba(c)
    return img


def gauge():
    """A tank's gauge: a round dial, a needle in the red."""
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 6:
                px[x, y] = rgba((170, 166, 148))
            elif d < 7.6:
                px[x, y] = rgba((168, 128, 60))
            else:
                px[x, y] = rgba(ALLOY)
    for a in range(-120, 121, 30):
        t = math.radians(a - 90)
        px[int(7.5 + 5 * math.cos(t)), int(7.5 + 5 * math.sin(t))] = rgba((40, 40, 40))
    for i in range(5):
        t = math.radians(40 - 90)
        px[int(7.5 + i * math.cos(t)), int(7.5 + i * math.sin(t))] = rgba((190, 40, 30))
    return img


def tank():
    """The pressure tank's riveted body."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, shade(ALLOY, 1.05), 37, 0.04)
    px = img.load()
    for x in range(16):
        k = 0.82 + 0.3 * math.sin(x / 15 * math.pi)
        for y in range(16):
            px[x, y] = rgba(shade(px[x, y], k))
    for y in (2, 13):
        for x in range(1, 16, 3):
            px[x, y] = rgba(shade(ALLOY, 1.6))
            px[x, y + 1] = rgba(shade(ALLOY, 0.6))
    return img


def brass():
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, (150, 116, 62), 43, 0.05)
    px = img.load()
    for x in range(16):
        px[x, 0] = rgba((190, 156, 92))
        px[x, 15] = rgba((96, 72, 38))
    return img


def limb():
    """A half-built defender limb: bright plate, a seam, open bays showing cabling."""
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, (150, 154, 162), 47, 0.04)
    px = img.load()
    for y in range(16):
        px[3, y] = rgba((90, 92, 100))
    for y in range(5, 11):
        for x in range(6, 13):
            px[x, y] = rgba((40, 32, 44) if (x + y) % 3 else (170, 70, 60))
    bevel(img, 0, 0, 15, 15, (150, 154, 162))
    return img


def slate():
    img = Image.new("RGBA", (16, 16))
    noise_fill(img, (52, 58, 64), 53, 0.05)
    px = img.load()
    for y in range(3, 14, 3):
        for x in range(3, 13):
            if (x * 3 + y) % 4:
                px[x, y] = rgba(mix((52, 58, 64), GLOW, 0.55))
    return img


# ---------------------------------------------------------------------------------------------- plan 09 phase B: soft repaints
# Plan 09 revision 2 (2026-11-15, Jams approved the triage): these eight were dead flat beside their vanilla references
# (netherite block, shroomlight, sea lantern, black wool, glass). Painted in vanilla's soft manner: broad clumps a step up
# and down with smaller ones inside, single pixels at their edges, light from the top left. Same names, sizes and frames.

def soften(img, seed, k=0.07, big=(9, 9), small=(4, 4), skip=()):
    """Lay soft clumps over a painted texture: each pixel moves up or down by k per step, a lit step leaning warm and a
    dark one cool, so a flat fill gains vanilla's broad tonal patches while every seam and edge stays where it was.
    `skip`: colours (rgb) to leave alone, such as the dark seams."""
    t = Tex(seed=seed, fill=0, w=img.width, h=img.height)
    t.clumps(big[0], 1, (8, 18), rel=True)
    t.clumps(big[1], -1, (8, 18), rel=True)
    t.clumps(small[0], 1, (3, 6), rel=True)
    t.clumps(small[1], -1, (3, 6), rel=True)
    t.scatter(5, 1, only=0)
    t.scatter(5, -1, only=0)
    out = img.copy()
    px = out.load()
    for y in range(img.height):
        for x in range(img.width):
            c = px[x, y]
            d = max(-2, min(2, t.get(x, y)))
            if d == 0 or c[3] == 0 or c[:3] in skip:
                continue
            tone = mix(c, (255, 236, 200) if d > 0 else (40, 40, 90), 0.05 * abs(d))
            px[x, y] = rgba(shade(tone, 1 + k * d), c[3])
    return out


def alloy_dark_soft():
    """The darker alloy (the same plates as house_alloy's second cut, a third darker), with soft patches in the plates."""
    img = Image.eval(alloy(2, 1), lambda v: int(v * 0.72))
    img.putalpha(255)
    return soften(img, 61, k=0.09, skip=(shade(SEAM, 0.72),))


def glow_soft(colour, seed):
    """A lit panel strip: brightest along the middle as before, now in soft clumps of light like a sea lantern's or a
    shroomlight's, a few near-white flecks in the core and darker pockets toward the edges."""
    R = [shade(colour, 0.66), shade(colour, 0.72), shade(colour, 0.79), shade(colour, 0.86), shade(colour, 0.93),
         tuple(colour), mix(colour, (255, 255, 255), 0.14), mix(colour, (255, 255, 255), 0.3),
         mix(colour, (255, 255, 240), 0.48), mix(colour, (255, 255, 240), 0.66)]
    t = Tex(seed=seed, fill=4)
    for y in range(16):
        d = abs(y - 7.5)
        t.hline(0, 15, y, 6 if d < 2 else 5 if d < 4 else 4 if d < 6 else 3)
    t.clumps(8, 1, (8, 16), rel=True)
    t.clumps(8, -1, (8, 16), rel=True)
    t.clumps(4, 1, (3, 6), region=(0, 5, 15, 10), rel=True)
    t.clumps(4, -1, (3, 6), region=(0, 0, 15, 3), rel=True)
    t.clumps(3, -1, (3, 6), region=(0, 12, 15, 15), rel=True)
    t.scatter(6, 9, only=(6, 7))
    t.scatter(5, 2, only=(3, 4))
    return t.image(R)


def belt_soft(frames=8):
    """The belt: one soft-worn length of dark rubber with a slat every four rows, worn paler down the middle; each frame
    moves the whole length on two rows, so the wear runs with the slats."""
    R = ramp((50, 48, 56), 10, shadow_hue=-0.04, light_hue=0.02, contrast=0.75, sat_shift=0.1)
    t = Tex(seed=71, fill=5)
    t.clumps(8, 1, (8, 18), rel=True)
    t.clumps(8, -1, (8, 18), rel=True)
    t.clumps(4, 1, (3, 6), region=(5, 0, 10, 15), rel=True)
    t.scatter(6, 4, only=5)
    t.scatter(6, 6, only=5)
    for y in range(0, 16, 4):
        for x in range(16):
            t.set(x, y, max(0, t.get(x, y) - 3))
        for x in range(16):
            t.nudge(x, y + 1, 1, hi=9)
    for y in range(16):
        for x in range(5, 11):
            if y % 4:
                t.nudge(x, y, 1, hi=9)
    one = t.image(R)
    img = Image.new("RGBA", (16, 16 * frames))
    for f in range(frames):
        for y in range(16):
            src = (y + f * 2) % 16
            img.paste(one.crop((0, src, 16, src + 1)), (0, f * 16 + y))
    return img


def jars_soft():
    """Sample jar glass with a coloured fill, four colours: the alloy rim, pale glass above the fill, the fill in soft
    clumps lit on the left with a bright meniscus, a bubble or two, and the glass's highlight down one side."""
    out = []
    for i, c in enumerate(((150, 60, 70), (86, 150, 96), (90, 120, 190), (200, 170, 80))):
        F = ramp(c, 10, contrast=0.7, sat_shift=0.12)
        G = ramp((190, 205, 210), 10, shadow_hue=-0.02, light_hue=0.01, contrast=0.22, sat_shift=0.1)
        Rim = ramp((70, 66, 80), 10, contrast=0.8)
        t = Tex(seed=80 + i, fill=4, r=1)
        t.rect(0, 5, 15, 15, 4, 0)
        for y in range(5, 16):
            for x in range(16):
                t.set(x, y, 5 if x < 6 else 4 if x < 12 else 3, 0)
        t.clumps(6, 1, (8, 16), region=(0, 6, 15, 15), rel=True)
        t.clumps(6, -1, (8, 16), region=(0, 6, 15, 15), rel=True)
        t.clumps(3, -1, (3, 5), region=(0, 12, 15, 15), rel=True)
        t.hline(0, 15, 5, 7, 0)
        for x in range(10, 16):
            t.set(x, 5, 6, 0)
        for (bx, by) in ((8 + i, 9 + i % 3), (12 - i, 13 - i % 2)):
            t.set(bx, by, 8, 0)
            t.set(bx + 1, by + 1, 3, 0)
        t.clumps(3, 1, (3, 6), region=(0, 2, 15, 4), rel=True)
        t.clumps(2, -1, (3, 6), region=(6, 2, 15, 4), rel=True)
        t.hline(0, 15, 0, 5, 2)
        t.hline(0, 15, 1, 3, 2)
        for x in range(0, 16, 5):
            t.set(x + i % 3, 0, 7, 2)
        for y in range(2, 16):
            t.set(3, y, 9 if y < 5 else 8, 0 if y >= 5 else 1)
        t.set(4, 2, 7, 1)
        out.append(t.image(F, G, Rim))
    return out


def all_textures():
    for v in range(1, 4):
        save(alloy(1, v), f"house_alloy_{v}")
    for i, name in enumerate(("house_alloy", "lab_alloy_dark")):
        save(alloy(1, 0) if i == 0 else alloy_dark_soft(), name)
    save(alloy_floor(), "house_alloy_floor")
    save(trim(), "house_alloy_trim")
    save(glow_soft(GLOW, 63), "lab_glow")
    save(glow_strip(8, GLOW, pulse=True), "lab_pulse", 2)
    save(glow_soft(AMBER, 64), "lab_amber")
    save(lamp(), "house_lamp")
    save(glass(), "lab_glass")
    save(fluid(), "lab_fluid", 3)
    save(specimen(), "lab_specimen")
    save(rune_stone(), "lab_rune_drum", 2)
    save(script(), "lab_script", 4)
    save(screen(), "lab_screen", 6)
    save(keys(), "lab_keys")
    save(belt_soft(), "lab_belt", 1)
    save(teeth(), "lab_teeth", 2)
    save(gauge(), "lab_gauge")
    save(tank(), "lab_tank")
    save(brass(), "lab_brass")
    save(limb(), "lab_limb")
    for i, img in enumerate(jars_soft()):
        save(img, f"lab_jar_{i}")
    save(slate(), "lab_slate")


# ---------------------------------------------------------------------------------------------- models

def uv(face, f, t):
    x0, y0, z0 = f
    x1, y1, z1 = t
    return {
        "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0],
        "south": [x0, 16 - y1, x1, 16 - y0],
        "west": [z0, 16 - y1, z1, 16 - y0],
        "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0],
        "up": [x0, z0, x1, z1],
        "down": [x0, 16 - z1, x1, 16 - z0],
    }[face]


def clampuv(u):
    return [round(max(0.0, min(16.0, v)), 3) for v in u]


def box(f, t, tex, faces=("north", "south", "west", "east", "up", "down"), glow=False, rot=None, cull=False):
    """An element: tex is a texture key, or a dict face -> key (missing faces skipped)."""
    out = {"from": list(f), "to": list(t), "faces": {}}
    for face in faces:
        k = tex.get(face) if isinstance(tex, dict) else tex
        if not k:
            continue
        spec = {"uv": clampuv(uv(face, f, t)), "texture": "#" + k}
        if cull:
            spec["cullface"] = face
        out["faces"][face] = spec
    if rot:
        out["rotation"] = rot
    if glow:
        out["shade"] = False
        out["forge_data"] = {"block_light": 15, "sky_light": 15}
    return out


PREVIEW = {}   # name -> elements, for tools/research_preview (lab_models.txt)


def model(name, textures, elements, render="cutout", particle="alloy"):
    PREVIEW[name] = (dict(textures), elements)
    tex = {k: f"relicforge:block/{v}" for k, v in textures.items()}
    tex["particle"] = tex.get(particle, "relicforge:block/house_alloy")
    m = {"parent": "minecraft:block/block", "render_type": f"minecraft:{render}", "textures": tex, "elements": elements}
    zfight.tidy(m)
    write(f"{ROOT}/models/block/{name}.json", m)


T = {"alloy": "house_alloy", "dark": "lab_alloy_dark", "glow": "lab_glow", "pulse": "lab_pulse", "amber": "lab_amber",
     "floor": "house_alloy_floor"}


def t(**extra):
    d = dict(T)
    d.update(extra)
    return d


def octo(x0, z0, x1, z1, y0, y1, tex, cut=2, faces=("north", "south", "west", "east", "up", "down"), glow=False):
    """An octagon-ish column out of two crossed boxes (the House never builds round)."""
    return [box((x0 + cut, y0, z0), (x1 - cut, y1, z1), tex, faces, glow),
            box((x0, y0, z0 + cut), (x1, y1, z1 - cut), tex, faces, glow)]


def models():
    # --- the palette ---
    write(f"{ROOT}/models/block/house_alloy.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/house_alloy"}})
    for v in range(1, 4):
        write(f"{ROOT}/models/block/house_alloy_{v}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"relicforge:block/house_alloy_{v}"}})
    write(f"{ROOT}/models/block/house_alloy_floor.json", {"parent": "minecraft:block/cube_column",
          "textures": {"end": "relicforge:block/house_alloy_floor", "side": "relicforge:block/house_alloy"}})
    write(f"{ROOT}/models/block/house_lamp.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/house_lamp"}})
    m = {"parent": "minecraft:block/block", "render_type": "minecraft:solid",
         "textures": {"particle": "relicforge:block/house_alloy_trim", "trim": "relicforge:block/house_alloy_trim",
                      "top": "relicforge:block/house_alloy", "glow": "relicforge:block/lab_glow"},
         "elements": [box((0, 0, 0), (16, 16, 16), {"north": "trim", "south": "trim", "west": "trim", "east": "trim", "up": "top", "down": "top"}, cull=True),
                      box((-0.05, 7, -0.05), (16.05, 9, 16.05), "glow", ("north", "south", "west", "east"), glow=True, cull=True)]}
    for e in m["elements"][1:]:
        for face, spec in e["faces"].items():
            spec["uv"] = [0, 7, 16, 9]
    write(f"{ROOT}/models/block/house_alloy_trim.json", m)

    # --- specimen vat: base plinth, octagonal glass round the murk, the specimen hanging in it, a lidded cap above ---
    vt = t(glass="lab_glass", fluid="lab_fluid", spec="lab_specimen")
    low = [box((0, 0, 0), (16, 3, 16), "dark"),
           box((1, 3, 1), (15, 4, 15), {"north": "glow", "south": "glow", "west": "glow", "east": "glow", "up": "alloy"}, glow=True)]
    low += octo(3, 3, 13, 13, 4, 16, "fluid", cut=2, faces=("north", "south", "west", "east"))
    low += octo(2, 2, 14, 14, 4, 16, "glass", cut=3, faces=("north", "south", "west", "east"))
    low += [box((6, 6, 6), (10, 16, 10), "spec"), box((5, 9, 5.5), (11, 12, 6.0), "spec")]
    model("specimen_vat_lower", vt, low, render="translucent")
    up = octo(3, 3, 13, 13, 0, 12, "fluid", cut=2, faces=("north", "south", "west", "east", "up"))
    up += octo(2, 2, 14, 14, 0, 12, "glass", cut=3, faces=("north", "south", "west", "east"))
    up += [box((6, 0, 6), (10, 4, 10), "spec"), box((6.5, 4, 6.5), (9.5, 7, 9.5), "spec"),
           box((1, 12, 1), (15, 15, 15), "dark"),
           box((3, 15, 3), (13, 16, 13), "alloy"),
           box((0.5, 12.5, 0.5), (15.5, 13.5, 15.5), {"north": "glow", "south": "glow", "west": "glow", "east": "glow"}, glow=True),
           box((7, 16, 2), (9, 16.01, 14), "pulse", ("up",), glow=True)]
    model("specimen_vat_upper", vt, up, render="translucent")

    # --- rune lathe: a bed, two headstocks, the turning drum of rune stone, the cutter with a lit tip ---
    lt = t(drum="lab_rune_drum")
    lat = [box((1, 0, 3), (15, 2, 13), "dark"), box((2, 2, 4), (14, 6, 12), "alloy"),
           box((1, 6, 5), (4, 12, 11), "alloy"), box((12, 6, 5), (15, 12, 11), "alloy"),
           box((4, 7, 6), (12, 11, 10), "drum"),
           box((4.5, 7.5, 5.5), (11.5, 10.5, 10.5), "drum", ("north", "south")),
           box((7, 6, 2), (9, 8, 6), "dark"), box((7.5, 8, 4.8), (8.5, 9, 5.8), "amber", glow=True),
           box((2, 12, 7), (3, 14, 9), "pulse", glow=True), box((13, 12, 7), (14, 14, 9), "pulse", glow=True)]
    model("rune_lathe", lt, lat)

    # --- glyph loom: a tall frame, its weave of lit House Script, the shuttle bar ---
    lo = t(script="lab_script")
    loom = [box((0, 0, 5), (2, 16, 11), "alloy"), box((14, 0, 5), (16, 16, 11), "alloy"),
            box((2, 14, 6), (14, 16, 10), "dark"), box((2, 0, 6), (14, 2, 10), "dark"),
            box((2, 2, 7.5), (14, 14, 8.5), "script", ("north", "south"), glow=True),
            box((2, 9, 5), (14, 10, 6), "alloy"), box((2, 9, 10), (14, 10, 11), "alloy"),
            box((6, 9, 4), (10, 10, 5), "amber", glow=True)]
    model("glyph_loom", lo, loom)

    # --- assembly cradle: a base, two arms, a clamp, a half-built defender limb, a welding arm ---
    ct = t(limb="lab_limb")
    cr = [box((2, 0, 2), (14, 2, 14), "dark"), box((2, 2, 7), (4, 13, 9), "alloy"), box((12, 2, 7), (14, 13, 9), "alloy"),
          box((2, 13, 6), (14, 14, 10), "dark"),
          box((6, 3, 6), (10, 12, 10), "limb"), box((5.5, 9, 5.5), (10.5, 11, 10.5), "alloy"),
          box((4, 6, 7.5), (6, 7, 8.5), "dark"), box((10, 6, 7.5), (12, 7, 8.5), "dark"),
          box((7, 2, 7), (9, 3, 9), "amber", glow=True),
          box((12, 9, 3), (13, 10, 7), "alloy"), box((10.5, 9, 3), (12, 10, 4), "alloy"),
          box((10, 9.2, 3.2), (10.5, 9.8, 3.8), "amber", glow=True)]
    model("assembly_cradle", ct, cr)

    # --- conduit junction: an octagonal node with a lit core, pipe stubs out of every side ---
    jn = octo(3, 3, 13, 13, 4, 12, "alloy", cut=2)
    jn += octo(2.5, 2.5, 13.5, 13.5, 7, 9, {"north": "pulse", "south": "pulse", "west": "pulse", "east": "pulse"}, cut=2.5, glow=True)
    jn += [
           box((6, 0, 6), (10, 4, 10), "dark", ("north", "south", "west", "east", "down")),
           box((6, 12, 6), (10, 16, 10), "dark", ("north", "south", "west", "east", "up")),
           box((6, 6, 0), (10, 10, 3), "dark", ("north", "west", "east", "up", "down")),
           box((6, 6, 13), (10, 10, 16), "dark", ("south", "west", "east", "up", "down")),
           box((0, 6, 6), (3, 10, 10), "dark", ("west", "north", "south", "up", "down")),
           box((13, 6, 6), (16, 10, 10), "dark", ("east", "north", "south", "up", "down"))]
    model("conduit_junction", t(), jn)

    # --- line valve (step 4): a conduit post, an octagonal wheel on its front, a lit hub that goes dark when shut ---
    for name, hub, lit in (("line_valve", "pulse", True), ("line_valve_off", "dark", False)):
        lv = [box((5, 0, 9), (11, 16, 15), "alloy"), box((4, 0, 8), (12, 2, 16), "dark"),
              box((6.5, 3, 8.5), (9.5, 14, 9), "glow" if lit else "dark", ("north",), glow=lit)]
        for (fx, fy, tx, ty) in ((3, 5, 13, 6), (3, 14, 13, 15), (3, 6, 4, 14), (12, 6, 13, 14),
                                 (4, 5.5, 5, 6.5), (11, 5.5, 12, 6.5), (4, 13.5, 5, 14.5), (11, 13.5, 12, 14.5)):
            lv.append(box((fx, fy, 4), (tx, ty, 5.5), "alloy"))
        lv += [box((7.5, 6, 4.5), (8.5, 14, 5), "dark"), box((4, 9.5, 4.5), (12, 10.5, 5), "dark"),
               box((7, 9, 3.5), (9, 11, 5.5), hub, glow=lit), box((7.5, 9.5, 5.5), (8.5, 10.5, 9), "dark")]
        model(name, t(), lv)

    # --- lens array: a rail, three rings stepping down in size along it, a beam through them ---
    la = t(glass="lab_glass")
    lens = [box((3, 0, 3), (13, 2, 13), "dark"), box((7, 2, 2), (9, 4, 14), "alloy")]
    for z, half in ((3, 6), (7.5, 4.5), (12, 3)):
        c = 10
        lens += [box((8 - half, c - half, z), (8 + half, c - half + 1, z + 1), "alloy"),
                 box((8 - half, c + half - 1, z), (8 + half, c + half, z + 1), "alloy"),
                 box((8 - half, c - half + 1, z), (8 - half + 1, c + half - 1, z + 1), "alloy"),
                 box((8 + half - 1, c - half + 1, z), (8 + half, c + half - 1, z + 1), "alloy"),
                 box((8 - half + 1, c - half + 1, z + 0.4), (8 + half - 1, c + half - 1, z + 0.6), "glass", ("north", "south")),
                 ] + ([box((7.5, 4, z + 0.2), (8.5, c - half, z + 0.8), "dark", ("north", "south", "west", "east"))] if c - half > 4 else [])
    lens += [box((7.5, 9.5, 1), (8.5, 10.5, 15), "glow", ("west", "east", "up", "down", "north"), glow=True)]
    model("lens_array", la, lens, render="translucent")

    # --- sample rack: a shelf frame against the back, jars and slates ---
    rk = t(j0="lab_jar_0", j1="lab_jar_1", j2="lab_jar_2", j3="lab_jar_3", slate="lab_slate")
    rack = [box((1, 0, 8), (2, 16, 16), "alloy"), box((14, 0, 8), (15, 16, 16), "alloy"), box((2, 0, 15), (14, 16, 16), "dark", ("north",))]
    for y in (0, 5, 10, 15):
        rack.append(box((2, y, 8), (14, y + 1, 15), "alloy"))
    r = random.Random(61)
    for y in (1, 6, 11):
        x = 2.5
        while x < 13:
            if r.random() < 0.3 and x < 11:
                rack.append(box((x, y, 13.5), (x + 3, y + 3.5, 14.5), "slate"))
                x += 3.5
            else:
                h = r.choice((2, 3, 3))
                rack.append(box((x, y, 10), (x + 2, y + h, 12), f"j{r.randrange(4)}"))
                rack.append(box((x + 0.25, y + h, 10.25), (x + 1.75, y + h + 0.5, 11.75), "dark"))
                x += 3
    model("sample_rack", rk, rack)

    # --- console: a base, a slanted desk of glyph keys, a screen standing at the back ---
    cs = t(keys="lab_keys", screen="lab_screen")
    con = [box((1, 0, 4), (15, 8, 16), "dark"), box((1, 8, 12), (15, 10, 16), "dark"),
           box((1, 7, 2), (15, 9, 13), {"up": "keys", "north": "alloy", "west": "alloy", "east": "alloy", "down": "dark", "south": "dark"},
               rot={"origin": [8, 8, 8], "axis": "x", "angle": 22.5}),
           box((2, 10, 13), (14, 16, 15), {"north": "dark", "south": "dark", "west": "alloy", "east": "alloy", "up": "alloy"}),
           box((2.5, 0.5, 3.5), (13.5, 1, 4), "glow", ("north",), glow=True)]
    con[4]["faces"]["north"]["uv"] = [0, 7, 16, 9]
    con.append(box((2.5, 10.5, 12.9), (13.5, 15.5, 12.95), "screen", ("north",), glow=True))
    model("lab_console", cs, con)

    # --- pressure tank: squat, riveted, two brass bands, a dome and valve, the gauge on its front ---
    pt = t(tank="lab_tank", brass="lab_brass", gauge="lab_gauge")
    tk = octo(2, 2, 14, 14, 0, 12, "tank", cut=3)
    tk += octo(1.5, 1.5, 14.5, 14.5, 3, 4, "brass", cut=3, faces=("north", "south", "west", "east"))
    tk += octo(1.5, 1.5, 14.5, 14.5, 8, 9, "brass", cut=3, faces=("north", "south", "west", "east"))
    tk += octo(4, 4, 12, 12, 12, 14, "tank", cut=2)
    tk += [box((7, 14, 7), (9, 15, 9), "dark"), box((5, 15, 7.5), (11, 16, 8.5), "brass"),
           box((5.5, 5, 1), (10.5, 10, 2), {"north": "gauge", "west": "brass", "east": "brass", "up": "brass", "down": "brass"})]
    tk[-1]["faces"]["north"]["uv"] = [0, 0, 16, 16]
    model("pressure_tank", pt, tk)
    # Stacked (Jams 2026-11-05: "the pressure tanks don't scale/stack nicely"): tanks one on another read as one tall
    # vessel, the body running through the joins, bands at the seams, the dome and valve only on the top one.
    body = lambda y0, y1: octo(2, 2, 14, 14, y0, y1, "tank", cut=3, faces=("north", "south", "west", "east"))
    band = lambda y0, y1: octo(1.5, 1.5, 14.5, 14.5, y0, y1, "brass", cut=3, faces=("north", "south", "west", "east"))
    gauge_box = box((5.5, 5, 1), (10.5, 10, 2), {"north": "gauge", "west": "brass", "east": "brass", "up": "brass", "down": "brass"})
    gauge_box["faces"]["north"]["uv"] = [0, 0, 16, 16]
    foot = [box((2.5, 0, 2.5), (13.5, 1, 13.5), "dark")]
    bottom = foot + octo(2, 2, 14, 14, 1, 16, "tank", cut=3, faces=("north", "south", "west", "east", "down")) + band(3, 4) + band(15, 16) + [gauge_box]
    model("pressure_tank_bottom", pt, bottom)
    middle = body(0, 16) + band(7.5, 8.5) + [box((13.5, 2, 7), (14.5, 14, 9), "brass")]
    model("pressure_tank_middle", pt, middle)
    top = body(0, 10) + band(0, 1) + octo(2, 2, 14, 14, 10, 11, "tank", cut=3, faces=("up",))
    top += octo(4, 4, 12, 12, 10, 13, "tank", cut=2)
    top += [box((7, 13, 7), (9, 14, 9), "dark"), box((5, 14, 7.5), (11, 15, 8.5), "brass")]
    model("pressure_tank_top", pt, top)

    # --- grinder: two housing walls, two toothed rollers, a red-hot gap under them, a feed lip ---
    gt = t(teeth="lab_teeth")
    gr = [box((0, 0, 1), (3, 12, 15), "alloy"), box((13, 0, 1), (16, 12, 15), "alloy"),
          box((3, 0, 2), (13, 2, 14), "dark"),
          box((3, 5, 3), (13, 9, 7), "teeth"), box((3, 5, 9), (13, 9, 13), "teeth"),
          box((5, 2, 7), (11, 3, 9), "amber", ("up",), glow=True),
          box((0, 12, 0), (16, 13, 2), "dark"), box((0, 12, 14), (16, 13, 16), "dark"),
          box((1, 9, 1.5), (2, 11, 2.5), "pulse", ("north",), glow=True), box((14, 9, 1.5), (15, 11, 2.5), "pulse", ("north",), glow=True)]
    model("grinder", gt, gr)

    # --- hopper chute: a ceiling plate, a stepped funnel, a lit mouth ---
    ch = [box((0, 14, 0), (16, 16, 16), "dark"),
          box((2, 10, 2), (14, 14, 14), "alloy"), box((4, 6, 4), (12, 10, 12), "alloy"), box((6, 2, 6), (10, 6, 10), "dark"),
          box((5.5, 2, 5.5), (10.5, 3, 10.5), {"north": "glow", "south": "glow", "west": "glow", "east": "glow", "down": "glow"}, glow=True),
          box((1.5, 12, 1.5), (14.5, 13, 14.5), {"north": "pulse", "south": "pulse", "west": "pulse", "east": "pulse"}, glow=True)]
    model("hopper_chute", t(), ch)

    # --- conveyor belt: side rails, the belt running north-south over rollers, legs ---
    bt = t(belt="lab_belt")
    bl = [box((0, 0, 0), (2, 7, 16), "alloy", ("west", "east", "up", "north", "south")), box((14, 0, 0), (16, 7, 16), "alloy", ("west", "east", "up", "north", "south")),
          box((2, 5, 0), (14, 6, 16), "belt", ("up", "north", "south")),
          box((2, 2, 1), (14, 5, 15), "dark", ("north", "south", "down")),
          box((0.5, 7, 3), (1.5, 7.01, 13), "pulse", ("up",), glow=True), box((14.5, 7, 3), (15.5, 7.01, 13), "pulse", ("up",), glow=True)]
    model("conveyor_belt", bt, bl)


# ---------------------------------------------------------------------------------------------- states, items, names

FACING_Y = {"north": 0, "east": 90, "south": 180, "west": 270}
NAMES = {
    "house_alloy": "House Alloy", "house_alloy_floor": "House Alloy Floor", "house_alloy_trim": "House Alloy Trim",
    "house_lamp": "House Lamp", "specimen_vat": "Specimen Vat", "rune_lathe": "Rune Lathe", "glyph_loom": "Glyph Loom",
    "assembly_cradle": "Assembly Cradle", "conduit_junction": "Conduit Junction", "lens_array": "Lens Array",
    "sample_rack": "Sample Rack", "lab_console": "Lab Console", "pressure_tank": "Pressure Tank", "grinder": "Grinder",
    "hopper_chute": "Hopper Chute", "conveyor_belt": "Conveyor Belt", "line_valve": "Line Valve",
    "main_valve": "Mains Valve",
}
FACED = ["rune_lathe", "glyph_loom", "assembly_cradle", "conduit_junction", "lens_array", "sample_rack", "lab_console",
         "grinder", "hopper_chute", "conveyor_belt"]


def states():
    for name in ("house_alloy", "house_alloy_floor", "house_alloy_trim", "house_lamp"):
        write(f"{ROOT}/blockstates/{name}.json", {"variants": {"": {"model": f"relicforge:block/{name}"}}})
        write(f"{ROOT}/models/item/{name}.json", {"parent": f"relicforge:block/{name}"})
    # The wall picks one of its four plate cuts at random, sometimes turned over, so no repeat builds up.
    write(f"{ROOT}/blockstates/house_alloy.json", {"variants": {"": [
        {"model": f"relicforge:block/house_alloy{s}", **({"x": 180} if flip else {})}
        for s in ("", "_1", "_2", "_3") for flip in (False, True)]}})
    for name in FACED:
        v = {}
        for f, y in FACING_Y.items():
            e = {"model": f"relicforge:block/{name}"}
            if y:
                e["y"] = y
            v[f"facing={f}"] = e
        write(f"{ROOT}/blockstates/{name}.json", {"variants": v})
        write(f"{ROOT}/models/item/{name}.json", {"parent": f"relicforge:block/{name}"})
    v = {}
    for f, y in FACING_Y.items():
        for half in ("lower", "upper"):
            e = {"model": f"relicforge:block/specimen_vat_{half}"}
            if y:
                e["y"] = y
            v[f"facing={f},half={half}"] = e
    write(f"{ROOT}/blockstates/specimen_vat.json", {"variants": v})
    # The pressure tank: its part of a stack (secret.lab.TankBlock works it out from the tanks above and below).
    v = {}
    for f, y in FACING_Y.items():
        for part in ("single", "bottom", "middle", "top"):
            e = {"model": "relicforge:block/pressure_tank" + ("" if part == "single" else "_" + part)}
            if y:
                e["y"] = y
            v[f"facing={f},part={part}"] = e
    write(f"{ROOT}/blockstates/pressure_tank.json", {"variants": v})
    write(f"{ROOT}/models/item/pressure_tank.json", {"parent": "relicforge:block/pressure_tank"})
    v = {}
    for f, y in FACING_Y.items():
        for lit in (True, False):
            e = {"model": "relicforge:block/line_valve" + ("" if lit else "_off")}
            if y:
                e["y"] = y
            v[f"facing={f},lit={'true' if lit else 'false'}"] = e
    write(f"{ROOT}/blockstates/line_valve.json", {"variants": v})
    write(f"{ROOT}/models/item/line_valve.json", {"parent": "relicforge:block/line_valve"})
    # A wing's mains valve (secret.FloorMains) turns the same wheel as a line's.
    write(f"{ROOT}/blockstates/main_valve.json", {"variants": v})
    write(f"{ROOT}/models/item/main_valve.json", {"parent": "relicforge:block/line_valve"})
    write(f"{ROOT}/models/item/specimen_vat.json", {"parent": "relicforge:block/specimen_vat_lower",
          "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, -2, 0], "scale": [0.55, 0.55, 0.55]}}})
    path = f"{ROOT}/lang/en_us.json"
    with open(path) as f:
        lang = json.load(f)
    for k, n in NAMES.items():
        lang[f"block.relicforge.{k}"] = n
    with open(path, "w") as f:
        json.dump(lang, f, indent=2, ensure_ascii=False)
        f.write("\n")


def preview_file():
    """The models as plain boxes for the offline Research Floor preview: one line an element,
    x0 y0 z0 x1 y1 z1 glow, then the texture on -x +x -y +y -z +z ('-' for none). Rotated parts are drawn unrotated."""
    order = ("west", "east", "down", "up", "north", "south")
    lines = []
    for name, (tex, els) in PREVIEW.items():
        lines.append(f"model {name}")
        for e in els:
            faces = []
            for f in order:
                spec = e["faces"].get(f)
                faces.append("-" if not spec else "m:" + tex[spec["texture"][1:]])
            lines.append(" ".join(f"{v:g}" for v in e["from"] + e["to"]) + f" {1 if e.get('shade') is False else 0} " + " ".join(faces))
    with open("tools/research_preview/lab_models.txt", "w") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    all_textures()
    models()
    states()
    preview_file()
    print("ok")
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
