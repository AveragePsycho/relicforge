#!/usr/bin/env python3
"""Every workshop and kiln block texture (textures/block/workshop/*, textures/block/kiln/*).

Plan 09, revision 2 (2026-11-15): vanilla is the benchmark. The textures that already sat in vanilla's manner at
0d333cc are painted here by their 0d333cc painter functions, copied unchanged (from this file, gen_item_models.py,
gen_station_tiers.py, gen_station_floors.py and gen_station_parts.py), so a rerun gives the same bytes. Only the ones
that were truly weak (flat fill with faint noise and almost no tonal range: blackened iron and its tier tints, the
anvil's steel, ink) are repainted, softly, beside their vanilla reference (SOFT below).

This file is the one owner of these textures. gen_kiln_look.py calls write_all(); gen_item_models.py,
gen_station_tiers.py, gen_station_floors.py and gen_station_parts.py call write_workshop() for the names they used to
paint themselves. Run alone to write them all and a swatch: python3 tools/kiln_textures.py [swatch.png]
"""
import json, math, os, random, sys
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

OUT = 'src/main/resources/assets/relicforge/textures/block/kiln'
SHOP = 'src/main/resources/assets/relicforge/textures/block/workshop'


# ==== kept from 0d333cc: the kiln look pass (old tools/kiln_textures.py) ===========================
def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(x * k) for x in c[:3])


def add(c, d):
    return tuple(clamp(x + d) for x in c[:3])


def img(w=16, h=16):
    return Image.new('RGBA', (w, h), (0, 0, 0, 0))


# ---- the palette -------------------------------------------------------------------------------------------------
BRICK = (98, 84, 76)       # seared brick face
MORTAR = (46, 39, 36)
IRON = (66, 66, 74)        # blackened iron
IRON_HI = (104, 104, 114)
IRON_LO = (38, 38, 44)
BRASS = (196, 150, 64)
BRASS_HI = (240, 204, 112)
BRASS_LO = (128, 88, 36)


def brick(seed=1, rows=4, top=False):
    """Seared bricks: courses of 3 px brick over 1 px mortar, 8 px long, offset half a brick each course. Each brick has
    its own tone, a lit top edge and a shaded underside; a few chips. top=True: square 8x8 tiles (the top of a block)."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    h = 16 // rows
    for y in range(16):
        for x in range(16):
            px[x, y] = MORTAR + (255,)
    if top:
        cells = [(x0, y0, 8, 8) for y0 in (0, 8) for x0 in (0, 8)]
    else:
        cells = []
        for r in range(rows):
            off = 4 if r % 2 else 0
            for b in range(-1, 3):
                cells.append((b * 8 + off, r * h, 8, h))
    for (x0, y0, w, hh) in cells:
        tone = rnd.uniform(-9, 9)
        warm = rnd.uniform(-4, 4)
        for y in range(y0, y0 + hh - 1):
            for x in range(x0, x0 + w - 1):
                if not (0 <= x < 16 and 0 <= y < 16):
                    continue
                c = add(BRICK, tone)
                c = (clamp(c[0] + warm), c[1], clamp(c[2] - warm))
                if y == y0:
                    c = add(c, 14)          # the lit top edge
                elif y == y0 + hh - 2:
                    c = add(c, -12)         # the underside
                if x == x0:
                    c = add(c, 6)
                elif x == x0 + w - 2:
                    c = add(c, -7)
                n = rnd.random()
                if n < 0.08:
                    c = add(c, -10)
                elif n < 0.12:
                    c = add(c, 8)
                px[x % 16, y] = c + (255,)
    return im


def iron(seed=2, base=IRON, rivets=False, rim=False):
    """Blackened iron plate: a soft mottle, hammer marks; rim=True bevels its edges (a plate, not a band)."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = add(base, rnd.uniform(-5, 5))
            if rnd.random() < 0.06:
                c = add(c, 9)
            px[x, y] = c + (255,)
    if rim:
        for i in range(16):
            px[i, 0] = add(base, 30) + (255,)
            px[0, i] = add(base, 22) + (255,)
            px[i, 15] = add(base, -22) + (255,)
            px[15, i] = add(base, -18) + (255,)
    if rivets:
        for (x, y) in ((2, 2), (12, 2), (2, 12), (12, 12)):
            rivet(px, x, y, base)
    return im


def rivet(px, x, y, base=IRON):
    px[x, y] = add(base, 50) + (255,)
    px[x + 1, y] = add(base, 28) + (255,)
    px[x, y + 1] = add(base, 22) + (255,)
    px[x + 1, y + 1] = add(base, -18) + (255,)


def band(seed=3, base=IRON):
    """An iron strap seen side on: a lit upper edge, a dark lower one, a rivet every 5 px down its middle."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = add(base, rnd.uniform(-4, 4))
            px[x, y] = c + (255,)
    for x in range(16):
        for y in range(0, 16, 4):
            px[x, y] = add(base, 24) + (255,)
            px[x, y + 3] = add(base, -20) + (255,)
    for y in range(0, 16, 4):
        for x in range(2, 16, 5):
            px[x, y + 1] = add(base, 52) + (255,)
            px[x, y + 2] = add(base, -10) + (255,)
    return im


def brass(seed=4):
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            # a diagonal sheen across the metal
            k = ((x + y) % 16) / 15.0
            c = tuple(BRASS[i] + (BRASS_HI[i] - BRASS[i]) * max(0, 1 - abs(k - 0.35) * 4) for i in range(3))
            c = add(c, rnd.uniform(-6, 6))
            px[x, y] = c + (255,)
    for i in range(16):
        px[i, 15] = BRASS_LO + (255,)
        px[15, i] = BRASS_LO + (255,)
        px[i, 0] = BRASS_HI + (255,)
    return im


def grate():
    """Bars across an opening (cutout): four upright bars and one cross bar, lit on their left edges."""
    im = img()
    px = im.load()
    for x0 in (1, 5, 9, 13):
        for y in range(16):
            px[x0, y] = IRON_HI + (255,)
            px[x0 + 1, y] = IRON_LO + (255,)
    for y0 in (7,):
        for x in range(16):
            px[x, y0] = IRON_HI + (255,)
            px[x, y0 + 1] = IRON_LO + (255,)
    return im


GLOW_RAMP = [(70, 16, 6), (140, 36, 8), (205, 72, 14), (240, 128, 28), (255, 186, 70), (255, 230, 150)]


def glow(frames=8, seed=5):
    """Embers behind a door or down a bore: hotter low down, a slow flicker (an animated strip, 16 x 16*frames)."""
    rnd = random.Random(seed)
    im = img(16, 16 * frames)
    px = im.load()
    base = [[rnd.random() for _ in range(16)] for _ in range(16)]
    for f in range(frames):
        ph = f / frames
        for y in range(16):
            for x in range(16):
                heat = (y / 15.0) * 0.75 + base[y][x] * 0.35
                heat += 0.12 * ((base[(y + f) % 16][x] - 0.5))
                heat = max(0.0, min(0.999, heat))
                c = GLOW_RAMP[int(heat * len(GLOW_RAMP))]
                px[x, f * 16 + y] = c + (255,)
    return im


def mouth():
    """A bore into the kiln: near-black in the middle, the brick's colour fading in at the rim, embers at the bottom."""
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)) / 8.0
            k = 0.12 + 0.5 * d ** 3
            c = shade(BRICK, k)
            if y >= 12 and 3 <= x <= 12:
                c = (clamp(c[0] + 60 * (y - 11) / 4), clamp(c[1] + 14 * (y - 11) / 4), c[2])
            px[x, y] = c + (255,)
    return im


def glass():
    """Clear glass (cutout): see-through but for a few lit streaks and a corner glint, like vanilla glass."""
    im = img()
    px = im.load()
    for (x, y) in ((2, 2), (3, 2), (2, 3), (13, 12), (12, 13)):
        px[x, y] = (226, 234, 238, 255)
    for i in (7, 8):
        px[i, 15 - i] = (200, 212, 218, 255)
    return im


def door(seed=6, base=IRON, trim=None):
    """The Casting Forge's door: two upright iron leaves with a seam, hinge straps across, a rivet line along each."""
    rnd = random.Random(seed)
    im = iron(seed, base)
    px = im.load()
    for y in range(16):
        px[7, y] = add(base, -22) + (255,)
        px[8, y] = add(base, 16) + (255,)
    for y0 in ():
        for x in range(16):
            px[x, y0] = add(trim or base, 26) + (255,)
            px[x, y0 + 1] = add(trim or base, 8) + (255,)
            px[x, y0 + 2] = add(trim or base, -20) + (255,)
        for x in (1, 4, 11, 14):
            px[x, y0 + 1] = add(trim or base, 58) + (255,)
    return im


def coal(seed=7):
    """Coal heaped in a tank: dark lumps with grey glints."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            v = rnd.random()
            c = (28, 27, 30) if v < 0.6 else (44, 43, 48) if v < 0.9 else (92, 92, 100)
            px[x, y] = c + (255,)
    return im


def forge_door(base=(86, 84, 92), trim=None):
    """The Casting Forge's door face, drawn 1:1 on the block's front (uv u 2-14, v 2.5-14.5 as seen from the front):
    two leaves of upright planks with a seam between, bevelled edges, a rivet row low down, and a peep window
    (u 5-11, v 6-9, see-through: the glow is drawn behind it) in a bright iron frame."""
    im = img()
    px = im.load()
    rnd = random.Random(9)
    trim = trim or add(base, 34)
    for v in range(2, 15):
        for u in range(2, 14):
            c = add(base, rnd.uniform(-4, 4))
            if u in (4, 11):
                c = add(c, -10)                      # plank joints
            if u == 7:
                c = add(c, -30)                      # the leaves' seam
            elif u == 8:
                c = add(c, 14)
            if u in (2, 9):
                c = add(c, 14)                       # leaves lit on the left
            if u in (6, 13):
                c = add(c, -14)
            if v == 2:
                c = add(c, 18)
            if v == 14:
                c = add(c, -24)
            px[u, v] = c + (255,)
    for u in (3, 5, 10, 12):
        rivet(px, u, 12, base)
    for u in range(4, 12):                           # the window frame
        px[u, 5] = trim + (255,)
        px[u, 10] = add(trim, -30) + (255,)
    for v in range(5, 11):
        px[4, v] = trim + (255,)
        px[11, v] = add(trim, -30) + (255,)
    for v in range(6, 10):
        for u in range(5, 11):
            px[u, v] = (0, 0, 0, 0)
    return im


def seared_stone(seed=14, k=1.0):
    """Dressed seared stone for station bodies and bases: two courses of long blocks, the brick's clay and mortar."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    base = shade(BRICK, k * 1.04)
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(MORTAR, k) + (255,)
    for r in range(2):
        off = 8 if r else 0
        for b in range(-1, 2):
            tone = rnd.uniform(-7, 7)
            x0, y0 = b * 16 + off, r * 8
            for y in range(y0, y0 + 7):
                for x in range(x0, x0 + 15):
                    if not 0 <= x < 16:
                        continue
                    c = add(base, tone + rnd.uniform(-4, 4))
                    if y == y0:
                        c = add(c, 12)
                    elif y == y0 + 6:
                        c = add(c, -10)
                    if rnd.random() < 0.05:
                        c = add(c, -9)
                    px[x, y] = c + (255,)
    return im


def steel(seed=15, base=(92, 94, 104), face=False):
    """Forged steel for anvils: darker than polished, hammer marks; face=True the polished working face."""
    rnd = random.Random(seed)
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            c = add(base, rnd.uniform(-5, 5))
            if face:
                c = add(c, 14 * max(0.0, 1 - abs(y - 5) / 4.0))     # a sheen across the face
            elif rnd.random() < 0.07:
                c = add(c, 12)
            px[x, y] = c + (255,)
    return im


TEMPERED = (78, 92, 100)   # blued steel
RESONANT = (62, 52, 78)    # amethyst-dark iron

# ==== kept from 0d333cc: gen_item_models.py's workshop materials (coal renamed shop_coal) ==================
def grey(v): return (v, v, v)


def embers(x, y, n):
    t = 0.5 + 0.5 * math.sin(x * 1.3 + math.sin(y * 0.8) * 2) * math.cos(y * 1.1 - x * 0.4)
    if (x * 7 + y * 5) % 13 < 2: return 60 + n(8), 40, 34          # dark coal flecks
    return mix((210, 60, 18), (255, 220, 110), t)


def shop_coal(x, y, n):
    if (x * 3 + y * 7) % 11 == 0: return 240, 110, 40
    v = 36 + n(8)
    return v, v - 4, v - 6


def fire(x, y, n):
    t = y / 15
    flick = 0.15 * math.sin(x * 1.7 + y)
    return mix((255, 236, 150), (220, 70, 20), max(0, min(1, 1 - t + flick)))


def rune_plate(x, y, n):
    on = (x in (3, 12) and 2 <= y <= 13) or (y in (2, 13) and 3 <= x <= 12) or \
         (x == 7 and 4 <= y <= 11) or (y == 7 and 5 <= x <= 10) or (x + y == 14 and 5 <= x <= 9)
    if on: return 236, 196, 255
    return mix((92, 54, 140), (130, 80, 190), 0.5 + 0.4 * math.sin(x * 0.9 + y * 0.6) + n(0.1))


def planks(x, y, n):
    board = y // 4
    seam = y % 4 == 3
    grain = 9 * math.sin(x * 0.9 + board * 2.3) + n(6)
    v = (-30 if seam else 0) + (-14 if (x + board * 5) % 9 == 0 else 0)
    return 128 + grain + v, 90 + grain * 0.8 + v, 56 + grain * 0.5 + v


def log_side(x, y, n):
    furrow = -28 if (x * 2 + (y // 3)) % 5 == 0 else 0
    v = n(8)
    return 92 + furrow + v, 66 + furrow + v, 42 + furrow * 0.6 + v


def log_top(x, y, n):
    d = math.hypot(x - 7.5, y - 7.5)
    if d > 7: return log_side(x, y, n)
    ring = -18 if int(d * 1.2) % 2 else 0
    return 176 + ring + n(5), 136 + ring + n(5), 84 + ring + n(4)


def leather(x, y, n):
    fold = -34 if x % 3 == 0 else (14 if x % 3 == 1 else 0)
    v = n(5)
    return 120 + fold + v, 52 + fold * 0.6 + v, 38 + fold * 0.5 + v


def water(x, y, n):
    rip = 0.5 + 0.5 * math.sin(x * 0.8 + y * 0.35) * math.sin(y * 0.9 - x * 0.2)
    return mix((30, 70, 150), (70, 130, 205), rip)


def paper(x, y, n):
    glyph = (y % 4 == 1 and 2 <= x <= 13 and (x * 7 + y) % 5 != 0) or \
            (y % 4 == 2 and (x * 3 + y) % 4 == 0 and 2 <= x <= 13)
    if glyph: return 255, 176, 60
    edge = -24 if x in (0, 15) or y in (0, 15) else 0
    return 236 + edge + n(4), 222 + edge + n(4), 182 + edge + n(4)


def amethyst(x, y, n):
    dx, dy = x - 7.5, y - 7.5
    facet = 30 if (dx > 0) == (dy > 0) else 0
    return mix((150, 90, 220), (240, 210, 255), min(1, (facet + 140 - 4 * max(abs(dx), abs(dy))) / 170))


def ink(x, y, n):
    hi = 50 if (x, y) in ((4, 4), (5, 4), (4, 5)) else 0
    return 24 + hi + n(4), 26 + hi + n(4), 44 + hi + n(4)


def copper(x, y, n):
    # Hammered copper: warm orange-brown, dimpled, a lit top edge and a verdigris fleck or two.
    dimple = 14 * math.sin(x * 1.7 + y * 0.6) * math.cos(y * 1.3 - x * 0.4)
    bevel = 26 if y == 0 or x == 0 else (-30 if y == 15 or x == 15 else 0)
    if (x * 7 + y * 11) % 37 == 0: return 92 + n(6), 160 + n(6), 132 + n(6)
    return 184 + dimple + bevel + n(5), 104 + dimple * 0.6 + bevel * 0.7 + n(4), 62 + dimple * 0.4 + bevel * 0.4 + n(4)


def wax(x, y, n):
    t = 0.5 + 0.5 * math.sin(x * 0.7 + y * 0.5)
    return tuple(c + n(4) for c in mix((150, 24, 34), (196, 46, 56), t))


def brew(x, y, n):
    # A bright alchemical liquid: violet swirling into teal.
    t = 0.5 + 0.5 * math.sin(x * 0.6 + math.sin(y * 0.5) * 2.2)
    return mix((120, 70, 220), (60, 220, 200), t)


def marble(x, y, n):
    vein = 26 * max(0, 1 - abs(math.sin(x * 0.5 + y * 0.9) * 3))
    v = 206 - vein + n(5)
    return v, v - 2, v - 6


def powder(x, y, n):
    v = 224 + n(14)
    return v, v - 8, v - 26


def glass_alpha(x, y):
    """Clear glass: an opaque frame and a couple of streaks of light; the rest see-through."""
    if x in (0, 15) or y in (0, 15): return (196, 222, 232, 255)
    if (x + y) in (5, 6) and 2 <= x <= 6: return (240, 250, 255, 255)
    if (x + y) == 9 and 3 <= x <= 5: return (230, 244, 250, 255)
    return (0, 0, 0, 0)

# ==== kept from 0d333cc: gen_station_tiers.py's tier metals and props =================================
TIERS = {
    'tempered': {'metal': ((62, 80, 94), (150, 170, 184), (196, 212, 222)),
                 'strap': ((40, 70, 82), (96, 146, 158), (176, 214, 220)),     # blued steel
                 'inlay': ((38, 104, 116), (78, 160, 170)),
                 'chip': ((40, 150, 180), (190, 250, 255))},
    'resonant': {'metal': ((26, 20, 28), (78, 68, 80), (138, 124, 142)),
                 'strap': ((96, 62, 22), (184, 134, 52), (240, 202, 110)),
                 'inlay': ((84, 52, 120), (138, 96, 186)),
                 'chip': ((110, 50, 190), (236, 200, 255))},
}


def ramp(r, t):
    lo, mid, hi = r
    t = max(0.0, min(1.0, t))
    return mix(lo, mid, t / 0.5) if t < 0.5 else mix(mid, hi, (t - 0.5) / 0.5)


def metal_fn(tier, kind):
    def fn(x, y, n):
        # Brushed body, a lit top-left bevel, a shadowed bottom-right edge and a soft inner shadow.
        t = 0.5 + 0.08 * math.sin(y * 2.1 + x * 0.3) + n(0.04)
        if kind == 'anvil_face': t = 0.72 - 0.02 * abs(y - 7.5) + n(0.02)
        if kind == 'anvil' and (x * 5 + y * 3) % 9 == 0: t -= 0.12
        if x == 0 or y == 0: t = 0.8
        elif x == 15 or y == 15: t = 0.06
        elif x == 14 or y == 14: t -= 0.16
        return ramp(TIERS[tier]['metal'], t)
    return fn


def strap_fn(tier):
    def fn(x, y, n):
        # Riveted strap metal: brushed along its length, a rivet every eight texels, a dark seam.
        t = 0.55 + 0.1 * math.sin(x * 0.7 + y * 1.9) + n(0.04)
        if y % 8 == 0: t += 0.18
        if y % 8 == 7: t -= 0.22
        if x % 8 == 3 and y % 8 in (3, 4): t = 0.98 if y % 8 == 3 else 0.2
        return ramp(TIERS[tier]['strap'], t)
    return fn


def inlay_fn(tier):
    dark, light = TIERS[tier]['inlay']
    def fn(x, y, n):
        # The plinth's top: tier metal with an inlaid ring two texels in and a lozenge at each corner.
        ring = (x in (2, 13) and 2 <= y <= 13) or (y in (2, 13) and 2 <= x <= 13)
        lozenge = any(abs(x - cx) + abs(y - cy) == 1 for cx, cy in ((2, 2), (13, 2), (2, 13), (13, 13)))
        if ring or lozenge:
            return mix(dark, light, 0.5 + 0.3 * math.sin((x + y) * 0.8))
        if (x in (1, 14) and 1 <= y <= 14) or (y in (1, 14) and 1 <= x <= 14):
            return ramp(TIERS[tier]['metal'], 0.2)                       # the groove's shadow
        return metal_fn(tier, 'trim')(x, y, n)
    return fn


def emblem_at(tier, x, y):
    """The tier's mark: a cut diamond (Tempered) or a netherite ingot (Resonant), as an outline."""
    if tier == 'tempered':
        d = abs(x - 7.5) + abs(y - 7.5) * 1.15
        return 5.2 <= d <= 7.0
    if y < 4 or y > 12: return False
    half = 4.5 + (y - 4) * 0.4                                         # wider at the bottom
    inside = abs(x - 7.5) <= half
    edge = inside and (y in (4, 5, 11, 12) or abs(x - 7.5) > half - 1.6)
    return edge or (y == 8 and abs(x - 7.5) < half - 2)


def plaque_fn(tier):
    dark, light = TIERS[tier]['inlay']
    def fn(x, y, n):
        # The emblem engraved into a metal plaque and filled with the muted tier colour (not lit).
        if emblem_at(tier, x, y) or emblem_at(tier, x + 1, y): return mix(dark, light, 0.35 + 0.4 * (1 - y / 15))
        if emblem_at(tier, x - 1, y - 1): return ramp(TIERS[tier]['metal'], 0.85)   # lit lower lip
        if x == 0 or y == 0: return ramp(TIERS[tier]['metal'], 0.8)
        if x == 15 or y == 15: return ramp(TIERS[tier]['metal'], 0.15)
        return ramp(TIERS[tier]['metal'], 0.55 + n(0.02))                        # a smooth, polished face
    return fn


def chip_fn(tier):
    edge, core = TIERS[tier]['chip']
    def fn(x, y, n):
        # A cut stone: facets meeting in the middle, a dark girdle, one glint.
        dx, dy = x - 7.5, y - 7.5
        facet = 0.25 if (dx > 0) == (dy > 0) else 0
        t = 1 - max(abs(dx), abs(dy)) / 8 + facet
        if (x, y) in ((4, 4), (5, 4), (4, 5)): return (255, 255, 255)
        if x in (0, 15) or y in (0, 15): t *= 0.4
        return mix(edge, core, max(0, min(1, t)))
    return fn


def pages(x, y, n):
    # Book block / paper edge: cream with fine page lines.
    v = -14 if y % 2 else 0
    return 226 + v + n(4), 214 + v + n(4), 178 + v + n(4)


def tex_book(c):
    def fn(x, y, n):
        # Cloth-bound cover: a darker border, a gilt band across the spine.
        edge = 0.7 if x in (0, 15) or y in (0, 15) else 1.0
        if y in (3, 12): return 200 + n(6), 160 + n(6), 70 + n(4)
        return tuple(c[i] * edge + n(6) for i in range(3))
    return fn


def tex_sack(x, y, n):
    weave = 10 if (x + y) % 2 else -6
    return 168 + weave + n(6), 142 + weave + n(6), 98 + weave * 0.7 + n(5)


def tex_candle(x, y, n):
    v = 10 * math.sin(y * 0.6) + n(4)
    if y < 2: v += 14                                                   # the melted top
    return 238 + v, 226 + v, 196 + v * 0.8


def flame(x, y, n):
    t = min(1, math.hypot(x - 7.5, (y - 9) * 0.7) / 8)
    return mix((255, 250, 210), (255, 150, 40), t)


def cork(x, y, n):
    v = n(10) + (-16 if (x * 3 + y * 5) % 7 == 0 else 0)
    return 176 + v, 132 + v, 88 + v

# ==== kept from 0d333cc: gen_station_floors.py ======================================================
def planish_and_soul_band():
    """Hammered steel for the planishing deck; a soul-fire band (animated) for the dais (one random stream, so together)."""
    rnd = random.Random(786)
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16):
            v = 104 + rnd.randint(-5, 5)
            im.putpixel((x, y), (v - 6, v - 2, v + 6, 255))
    for _ in range(9):  # hammer dimples: a lit rim up-left, a shadow down-right
        cx, cy = rnd.randrange(16), rnd.randrange(16)
        for dx, dy, d in ((-1, -1, 22), (0, -1, 16), (-1, 0, 16), (1, 1, -20), (0, 1, -12), (1, 0, -12), (0, 0, -6)):
            x, y = (cx + dx) % 16, (cy + dy) % 16
            r, g, b, a = im.getpixel((x, y))
            im.putpixel((x, y), (max(0, min(255, r + d)), max(0, min(255, g + d)), max(0, min(255, b + d)), a))

    frames = 4
    band = Image.new('RGBA', (16, 16 * frames))
    for f in range(frames):
        for x in range(16):
            flick = rnd.randint(-18, 18)
            for y in range(16):
                t = abs(y - 7.5) / 8  # bright at the middle line
                base = 1 - t
                r = int(40 + 50 * base + flick * 0.3)
                g = int(150 + 90 * base + flick)
                b = int(170 + 80 * base + flick)
                band.putpixel((x, f * 16 + y), (max(0, min(255, r)), max(0, min(255, g)), max(0, min(255, b)), 255))
    return im, band

# ==== kept from 0d333cc: gen_station_parts.py =======================================================
def candle_top():
    """workshop/candle_top.png: a candle's pooled top, cream round a glossier melted pool and the wick's dark spot."""
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            n = ((x * 7 + y * 13) % 5) - 2
            c = (236, 224, 196) if d > 5 else (214, 198, 160) if d > 1.5 else (90, 70, 50)
            if 1.5 < d <= 5 and (x + y) % 6 == 0:
                c = (246, 238, 214)  # a glint on the pool
            im.putpixel((x, y), (c[0] + n, c[1] + n, c[2] + n, 255))
    return im


def mix(a, b, t): return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def paint(name, fn):
    """The 0d333cc per-pixel painter (gen_item_models / gen_station_tiers): a random stream seeded by the name."""
    rng = random.Random(name)
    n = lambda a: rng.uniform(-a, a)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            c = fn(x, y, n)
            if c is None: im.putpixel((x, y), (0, 0, 0, 0)); continue
            im.putpixel((x, y), tuple(clamp(v) for v in c[:3]) + (255,))
    return im


def paint_rgba(fn):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16): im.putpixel((x, y), fn(x, y))
    return im


# ==== SOFT: the repaints (plan 09 rev 2) =============================================================================
# Many close hue-shifted tones (pixel_kit.ramp, 10 steps, low contrast), variation in small clumps with single pixels of
# the tones either side, no flat areas, no hard bands, light from the top left.

def _soft_field(t, mid, rng_clumps=(10, 8), streaks=0):
    """A soft metal field round step `mid`, the way vanilla's anvil and iron block are: broad patches a step up and
    down, smaller ones two steps inside them, a few single pixels of the tones either side at their edges."""
    up, down = rng_clumps
    t.clumps(up, 1, (8, 18), rel=True)
    t.clumps(down, -1, (8, 18), rel=True)
    t.clumps(up // 3, 1, (3, 6), rel=True)
    t.clumps(down // 3, -1, (3, 6), rel=True)
    t.scatter(6, mid + 1); t.scatter(6, mid - 1)
    if streaks:
        t.streaks(streaks, 1, (3, 6), rel=True)


def iron_soft(seed, base):
    """Blackened iron sheet that tiles (reference: vanilla iron_block, anvil): broad soft patches, a few brushed
    streaks, no feature. Same base colour as before, given the tonal range the old one lacked."""
    from pixel_kit import Tex, ramp
    R = ramp(base, 10, shadow_hue=-0.05, light_hue=0.03, contrast=1.0, sat_shift=0.15)
    t = Tex(seed, fill=5)
    _soft_field(t, 5, (9, 9), streaks=3)
    return t.image(R)


def steel_soft(seed=17, base=(92, 94, 104)):
    """Forged steel for anvil bodies (reference: vanilla anvil): soft hammered patches and a few dimples, each a dark
    pixel pair with a lit lip below right."""
    from pixel_kit import Tex, ramp
    R = ramp(base, 10, shadow_hue=-0.05, light_hue=0.03, contrast=0.65, sat_shift=0.15)
    t = Tex(seed, fill=5)
    _soft_field(t, 5, (9, 9))
    for _ in range(4):
        x, y = t.rng.randrange(16), t.rng.randrange(16)
        t.nudge(x, y, -2); t.nudge(x + 1, y, -1); t.nudge(x + 1, y + 1, 1); t.nudge(x + 2, y + 1, 1)
    return t.image(R)


def steel_face_soft(seed=18, base=(124, 128, 138)):
    """An anvil's polished working face (reference: vanilla anvil_top, iron_block): a gentle diagonal sheen two or three
    tones deep across soft patches, two fine scratches."""
    from pixel_kit import Tex, ramp
    R = ramp(base, 10, shadow_hue=-0.05, light_hue=0.03, contrast=0.36, sat_shift=0.15)
    t = Tex(seed, fill=4)
    _soft_field(t, 4, (7, 7))
    for y in range(16):
        for x in range(16):
            d = (x + y) % 16
            if d in (5, 6, 7, 8):
                t.nudge(x, y, 2 if d in (6, 7) else 1)
    t.line(3, 11, 6, 10, 6); t.line(10, 4, 12, 3, 2)
    return t.image(R)


def ink_soft(seed=96):
    """Ink in a well (reference: vanilla black_concrete_powder, the water's still face): near-black blue in soft
    swirls, a curved glint top left, a faint lower reflection."""
    from pixel_kit import Tex, ramp
    R = ramp((30, 32, 52), 9, shadow_hue=0.02, light_hue=-0.02, contrast=1.3, sat_shift=0.1)
    t = Tex(seed, fill=3)
    t.clumps(8, 1, (8, 16), rel=True); t.clumps(8, -1, (8, 16), rel=True); t.clumps(3, 1, (3, 6), rel=True)
    t.scatter(14, 4); t.scatter(14, 2)
    for x, y, s in ((4, 3, 7), (5, 3, 8), (6, 3, 7), (3, 4, 7), (4, 4, 6), (3, 5, 6)):
        t.set(x, y, s)
    for x in range(9, 13):
        t.set(x, 12, 5)
    return t.image(R)


SOFT = {
    'kiln/iron': lambda: iron_soft(21, IRON), 'workshop/iron': lambda: iron_soft(21, IRON),
    'kiln/iron_tempered': lambda: iron_soft(24, TEMPERED), 'kiln/iron_resonant': lambda: iron_soft(26, RESONANT),
    'workshop/anvil': lambda: steel_soft(17), 'workshop/anvil_face': lambda: steel_face_soft(18),
    'workshop/ink': lambda: ink_soft(),
}


# ==== the 0d333cc set ================================================================================================

def kiln_kept():
    return {
        'brick': brick(11), 'brick_alt': brick(12), 'brick_top': brick(13, top=True),
        'iron': iron(21), 'iron_plate': iron(22, rim=True, rivets=True), 'band': band(23),
        'iron_tempered': iron(24, TEMPERED), 'band_tempered': band(25, TEMPERED),
        'iron_resonant': iron(26, RESONANT), 'band_resonant': band(27, RESONANT),
        'brass': brass(31), 'grate': grate(), 'mouth': mouth(), 'glass': glass(), 'coal': coal(),
        'door': door(41), 'door_tempered': door(42, TEMPERED, BRASS), 'door_resonant': door(43, RESONANT, (150, 110, 200)),
        'glow': glow(), 'forge_door': forge_door(), 'forge_door_tempered': forge_door((84, 100, 110), (226, 180, 86)),
        'forge_door_resonant': forge_door((70, 60, 88), (176, 136, 226)),
    }


def workshop_kept():
    tex = {k: paint(k, fn) for k, fn in dict(
        embers=embers, coal=shop_coal, fire=fire, rune_plate=rune_plate, planks=planks, log_side=log_side,
        log_top=log_top, leather=leather, water=water, paper=paper, amethyst=amethyst, ink=ink, copper=copper, wax=wax,
        brew=brew, marble=marble, powder=powder).items()}
    tex['glass'] = paint_rgba(glass_alpha)
    for tier in TIERS:                                              # gen_station_tiers' order
        for kind in ('trim', 'anvil', 'anvil_face'):
            tex[f'{kind}_{tier}'] = paint(f'{kind}_{tier}', metal_fn(tier, kind))
        tex[f'strap_{tier}'] = paint(f'strap_{tier}', strap_fn(tier))
        tex[f'inlay_{tier}'] = paint(f'inlay_{tier}', inlay_fn(tier))
        tex[f'plaque_{tier}'] = paint(f'plaque_{tier}', plaque_fn(tier))
        tex[f'chip_{tier}'] = paint(f'chip_{tier}', chip_fn(tier))
    tex.update(pages=paint('pages', pages), book_red=paint('book_red', tex_book((128, 36, 32))),
               book_blue=paint('book_blue', tex_book((40, 58, 112))), book_green=paint('book_green', tex_book((38, 92, 58))),
               sack=paint('sack', tex_sack), candle=paint('candle', tex_candle), flame=paint('flame', flame),
               cork=paint('cork', cork))
    tex['planish'], tex['soul_band'] = planish_and_soul_band()
    tex['candle_top'] = candle_top()
    # the kiln look pass's shared station materials (written last at 0d333cc, over gen_item_models' versions)
    tex.update({'iron': iron(21), 'brass': brass(31), 'stone': seared_stone(14), 'stone_dark': seared_stone(16, 0.72),
                'trim': iron(28, (80, 80, 88), rim=True, rivets=True), 'anvil': steel(17),
                'anvil_face': steel(18, (124, 128, 138), face=True)})
    return tex


def kiln_textures():
    tex = kiln_kept()
    tex.update({k[5:]: f() for k, f in SOFT.items() if k.startswith('kiln/')})
    return tex


def workshop_textures():
    tex = workshop_kept()
    tex.update({k[9:]: f() for k, f in SOFT.items() if k.startswith('workshop/')})
    return tex


MCMETA = {'kiln/glow': {'animation': {'frametime': 4, 'interpolate': True}},
          'workshop/soul_band': {'animation': {'frametime': 4, 'interpolate': True}}}


def _save(path, im, key):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path)
    if key in MCMETA:
        with open(path + '.mcmeta', 'w') as f:
            json.dump(MCMETA[key], f, indent=1)
            f.write('\n')


def write_workshop(names=None, root='.'):
    """Write the workshop textures named (all of them when None). Other generators call this for the names they own."""
    tex = workshop_textures()
    for k, im in tex.items():
        if names is None or k in names:
            _save(os.path.join(root, SHOP, k + '.png'), im, 'workshop/' + k)
    return tex


def write_all(root='.'):
    tex = kiln_textures()
    for k, im in tex.items():
        _save(os.path.join(root, OUT, k + '.png'), im, 'kiln/' + k)
    shop = write_workshop(None, root)
    tex.update({'workshop/' + k: v for k, v in shop.items()})
    return tex


def swatch(tex, path):
    from PIL import ImageDraw
    names = list(tex)
    cols = 8
    rows = (len(names) + cols - 1) // cols
    im = Image.new('RGB', (cols * 110, rows * 120), (30, 30, 34))
    d = ImageDraw.Draw(im)
    for i, n in enumerate(names):
        t = tex[n].crop((0, 0, 16, 16)).resize((96, 96), Image.NEAREST)
        x, y = (i % cols) * 110 + 7, (i // cols) * 120 + 4
        im.paste((90, 90, 96), (x, y, x + 96, y + 96))
        im.paste(t, (x, y), t)
        d.text((x, y + 100), n[:16], fill=(220, 220, 220))
    im.save(path)


if __name__ == '__main__':
    t = write_all()
    if len(sys.argv) > 1:
        swatch(t, sys.argv[1])
