#!/usr/bin/env python3
"""Every workshop and kiln block texture (textures/block/workshop/*, textures/block/kiln/*), painted to plan 09's
benchmark (2026-11-15) with tools/pixel_kit.py and the shared ramps in tools/palette.py.

Rules each texture keeps: indexed (12 colours at most, a strip 12 a frame), hue-shifted ramps, clumps not noise, no
gradients (shine is a hard band), light from the top left, one chosen detail on a non-tiling face, quiet tiling faces.
File names, sizes and layouts (a plaque's emblem, the forge door's window, a book's gilt bands) are the ones the models
rely on. Deterministic: every texture has its own seed.

This file is the one owner of these textures. gen_kiln_look.py calls write_all(); gen_item_models.py,
gen_station_tiers.py, gen_station_floors.py and gen_station_parts.py call write_workshop() for the names they used to
paint themselves. Run alone to write them all and a swatch: python3 tools/kiln_textures.py [swatch.png]
"""
import json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image
from pixel_kit import Tex, strip, N, CLEAR
import palette as P

OUT = 'src/main/resources/assets/relicforge/textures/block/kiln'
SHOP = 'src/main/resources/assets/relicforge/textures/block/workshop'

# The old palette names, kept for scripts that import them (gen_kiln_look.py and previews); new code uses palette.py.
BRICK = P.SEARED[3]
MORTAR = P.MORTAR[1]
IRON, IRON_HI, IRON_LO = P.IRON[2], P.IRON[4], P.IRON[0]
BRASS, BRASS_HI, BRASS_LO = P.BRASS[2], P.BRASS[4], P.BRASS[0]
TEMPERED = P.IRON_TEMPERED[2]
RESONANT = P.IRON_RESONANT[2]


# ==== metal ==========================================================================================================

def plate_field(t, quiet=False):
    """Blackened metal's field (ramp step 2): broad soft patches one step up, a few one step down, brushed streaks."""
    t.clumps(5 if quiet else 6, 3, (5, 10), only=2)
    t.clumps(3, 1, (3, 6), only=2)
    t.streaks(2 if quiet else 3, 3, (3, 6), only=2)


def rolled_edge(t, hi=4, lo=0, inner_lo=1):
    """A plate's rolled edge lit from the top left: top and left `hi`, bottom and right `lo`, an inner shadow line."""
    t.bevel(0, 0, 15, 15, hi, lo, corner=hi + 1)
    for i in range(1, 15):
        t.set(i, 14, inner_lo); t.set(14, i, inner_lo)


def iron(seed=21, R=P.IRON):
    """Blackened iron sheet that tiles (a wall, a body): quiet patches and one or two brushed streaks, no feature."""
    t = Tex(seed, fill=2)
    plate_field(t, quiet=True)
    return t.image(R)


def iron_plate(seed=22, R=P.IRON):
    """A riveted plate: rolled edge, four 2 x 2 rivets, one fine scratch catching the light."""
    t = Tex(seed, fill=2)
    plate_field(t)
    rolled_edge(t)
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        t.rivet(x, y, 5, 3, 2, 1)
    t.line(6, 9, 9, 7, 4)
    t.set(10, 7, 3)
    return t.image(R)


def band(seed=23, R=P.IRON):
    """Iron straps seen side on, four to a block: a lit upper edge, a dark lower one, a rivet every 5 px."""
    t = Tex(seed, fill=2)
    t.streaks(5, 3, (3, 7), only=2)
    for y0 in range(0, 16, 4):
        t.hline(0, 15, y0, 4)
        t.hline(0, 15, y0 + 3, 0)
        for x in range(2, 16, 5):
            t.set(x, y0 + 1, 5); t.set(x + 1, y0 + 1, 3); t.set(x, y0 + 2, 3); t.set(x + 1, y0 + 2, 1)
    return t.image(R)


def door(seed=41, R=P.IRON):
    """A two-leaf iron door: the leaves' seam at u 7/8, each leaf lit on its left, hinge rivets, a scuff by the latch."""
    t = Tex(seed, fill=2)
    plate_field(t)
    for y in range(16):
        t.set(7, y, 0); t.set(8, y, 4)
        t.set(0, y, 3); t.set(15, y, 1)
    for y in (2, 13):
        t.rivet(1, y, 5, 3, 2, 1)
        t.rivet(12, y, 5, 3, 2, 1)
    t.clumps(1, 3, (3, 4), region=(9, 6, 11, 9))               # the scuff where a hand pushes
    t.set(9, 7, 4)
    return t.image(R)


def forge_door(R=P.IRON, trim=P.IRON, seed=9):
    """The Casting Forge's door face, drawn 1:1 on the block's front (u 2-14, v 2-14): two leaves of upright planks
    with a seam between, bevelled edges, a rivet row low down, and a peep window (u 5-10, v 6-9, see-through: the glow
    is drawn behind it) in a lit frame of the tier's trim metal. Ramp 0 the door, ramp 1 the frame."""
    t = Tex(seed, fill=CLEAR)
    t.rect(2, 2, 13, 14, 2, 0)
    t.clumps(4, 3, (4, 8), region=(2, 2, 13, 14), only=2)
    t.clumps(2, 1, (3, 5), region=(2, 2, 13, 14), only=2)
    for v in range(2, 15):
        for u in (4, 11):
            t.set(u, v, 1)                                         # plank joints
        t.set(7, v, 0); t.set(8, v, 4)                             # the leaves' seam
        t.set(2, v, 4); t.set(9, v, 4)                             # leaves lit on the left
        t.set(13, v, 0)
    t.hline(2, 13, 2, 4); t.hline(2, 13, 14, 0)
    t.set(2, 2, 5); t.set(9, 2, 5)
    for u in (3, 10):
        t.rivet(u, 11, 5, 3, 2, 1)
        t.set(u + 2, 12, 2)                                        # the shadow falls below, not into the leaf's edge
    t.hline(4, 11, 5, 4, 1); t.hline(4, 11, 10, 1, 1)             # the window frame, lit top left
    t.vline(4, 5, 10, 4, 1); t.vline(11, 5, 10, 1, 1)
    t.set(4, 5, 5, 1); t.set(11, 5, 3, 1); t.set(4, 10, 3, 1)
    t.rect(5, 6, 10, 9, CLEAR)
    return t.image(R, trim)


def grate(R=P.IRON):
    """Bars across an opening (cutout): four upright bars and one cross bar, each lit on its left, shaded on its right."""
    t = Tex(0, fill=CLEAR)
    for x0 in (1, 5, 9, 13):
        t.vline(x0, 0, 15, 4); t.vline(x0 + 1, 0, 15, 1)
    t.hline(0, 15, 7, 4); t.hline(0, 15, 8, 1)
    for x0 in (1, 5, 9, 13):
        t.set(x0, 7, 5); t.set(x0 + 1, 8, 0)                       # where bars cross: a lit joint and its shadow
    return t.image(R)


def brass(seed=31):
    """Brass plate: a warm field, one hard stepped specular band with a brighter core, a dimmer echo band, a dent."""
    t = Tex(seed, fill=2)
    t.clumps(4, 3, (4, 8)); t.clumps(3, 1, (3, 5))
    for y in range(N):
        for x in range(N):
            d = x + y
            if d in (10, 11):
                t.set(x, y, 4)
            if d == 10 and x % 6 not in (0, 5):
                t.set(x, y, 5)
            if d in (19, 20) and (x + 2 * y) % 5:
                t.set(x, y, 3)
    rolled_edge(t)
    t.set(15, 0, 2); t.set(0, 15, 2)
    t.dent(4, 11, 1, 3)
    return t.image(P.BRASS)


def brass_classic(seed=31):
    """Brass as it was before plan 09 (Jams, 2026-11-15: the old brass reads closer to vanilla than the benchmark's):
    a soft diagonal sheen across warm metal, a lit top edge, a dark bottom and right edge. Kept as painted then, so it
    sits on the texture allow-list until the plan settles how brass should look."""
    import random
    rnd = random.Random(seed)
    base, hi, lo = (196, 150, 64), (240, 204, 112), (128, 88, 36)
    im = Image.new('RGBA', (N, N))
    cl = lambda v: max(0, min(255, int(round(v))))
    for y in range(N):
        for x in range(N):
            k = ((x + y) % 16) / 15.0
            c = tuple(base[i] + (hi[i] - base[i]) * max(0, 1 - abs(k - 0.35) * 4) for i in range(3))
            d = rnd.uniform(-6, 6)
            im.putpixel((x, y), tuple(cl(v + d) for v in c) + (255,))
    for i in range(N):
        im.putpixel((i, 15), lo + (255,)); im.putpixel((15, i), lo + (255,)); im.putpixel((i, 0), hi + (255,))
    return im


def steel(seed=17, R=P.STEEL):
    """Forged steel for anvil bodies: a few broad hammered patches one step apart, hammer dimples (dark with a lit lip)."""
    t = Tex(seed, fill=2)
    t.clumps(4, 3, (4, 7), only=2); t.clumps(3, 1, (3, 5), only=2)
    for _ in range(3):
        x, y = t.rng.randrange(1, 14), t.rng.randrange(1, 14)
        t.dent(x, y, 1, 3)
    return t.image(R)


def steel_face(seed=18, R=P.STEEL_BRIGHT):
    """An anvil's polished working face: a hard sheen band across it (not a gradient), a darker echo, two fine scratches."""
    t = Tex(seed, fill=2)
    t.clumps(3, 1, (4, 8), only=2)
    t.hline(0, 15, 4, 4); t.hline(0, 15, 5, 4); t.hline(0, 15, 6, 3)
    for x in range(2, 14, 3):
        t.set(x, 5, 5)
    t.hline(0, 15, 11, 3)
    t.line(3, 9, 7, 8, 4); t.line(10, 13, 13, 12, 1)
    return t.image(R)


def planish(seed=786):
    """Hammered steel deck: a field of overlapping hammer dimples, each dark above with a lit lower-right lip."""
    t = Tex(seed, fill=2)
    t.clumps(3, 3, (4, 7), only=2)
    spots = [(1, 2), (6, 1), (11, 3), (3, 7), (9, 8), (14, 9), (1, 12), (6, 13), (12, 14)]
    for x, y in spots:
        x += t.rng.randint(-1, 1); y += t.rng.randint(-1, 1)
        t.set(x, y, 1); t.set(x + 1, y, 1); t.set(x, y + 1, 1)
        t.set(x + 2, y + 1, 3); t.set(x + 1, y + 2, 3)
    return t.image(P.STEEL_BRIGHT)


def trim(seed=28, R=P.IRON, step=2):
    """Station trim: a plate with a rolled edge, rivets at the quarter points, a scratch. (Crude trim is tinted grey by
    the tier colour in game, so it is painted one step lighter than plain iron.)"""
    t = Tex(seed, fill=step)
    plate_field(t)
    rolled_edge(t)
    for x, y in ((2, 2), (12, 2), (2, 12), (12, 12)):
        t.rivet(x, y, 5, 3, 2, 1)
    t.line(9, 6, 11, 5, 4)
    return t.image(R)


# ---- the tiers (Tempered = polished blued steel, Resonant = blackened netherite with gilt straps) ----------------------
TIER = {
    'tempered': dict(metal=P.TEMPERED, strap=P.STRAP_TEMPERED, inlay=P.INLAY_TEMPERED, gem=P.TEMPERED_GEM,
                     iron=P.IRON_TEMPERED, frame=P.BRASS),
    'resonant': dict(metal=P.RESONANT, strap=P.BRASS, inlay=P.INLAY_RESONANT, gem=P.AMETHYST,
                     iron=P.IRON_RESONANT, frame=P.AMETHYST),
}


def tier_trim(tier, seed):
    return trim(seed, TIER[tier]['metal'])


def tier_anvil(tier, seed):
    return steel(seed, TIER[tier]['metal'])


def tier_anvil_face(tier, seed):
    t = Tex(seed, fill=3)
    t.clumps(3, 2, (4, 8), only=3)
    t.hline(0, 15, 4, 4); t.hline(0, 15, 5, 5); t.hline(0, 15, 6, 4)
    t.hline(0, 15, 11, 4)
    t.line(3, 9, 7, 8, 4); t.line(10, 13, 13, 12, 2)
    return t.image(TIER[tier]['metal'])


def strap(tier, seed):
    """Riveted strap metal: two straps to a block, brushed along their length, a lit top, a dark seam, rivets at x 3, 11."""
    t = Tex(seed, fill=2)
    t.streaks(6, 3, (3, 8), only=2)
    t.streaks(3, 1, (3, 6), only=2)
    for y0 in (0, 8):
        t.hline(0, 15, y0, 4); t.hline(0, 15, y0 + 7, 0)
        for x in (3, 11):
            t.set(x, y0 + 3, 5); t.set(x + 1, y0 + 3, 3); t.set(x, y0 + 4, 3); t.set(x + 1, y0 + 4, 1)
            t.set(x + 1, y0 + 5, 1)
    return t.image(TIER[tier]['strap'])


def inlay(tier, seed):
    """A plinth's top: tier metal with an inlaid ring two px in, a lozenge at each corner, a groove's shadow inside the
    rim. Ramp 0 the metal, ramp 1 the inlay."""
    t = Tex(seed, fill=2)
    t.clumps(4, 3, (4, 8), only=2)
    t.bevel(0, 0, 15, 15, 4, 0)
    t.bevel(1, 1, 14, 14, 1, 3)                                    # the groove: dark top left, lit bottom right
    for i in range(2, 14):
        for (x, y) in ((i, 2), (i, 13), (2, i), (13, i)):
            t.set(x, y, 2, 1)
    for i in range(2, 14):
        t.set(i, 2, 3, 1); t.set(2, i, 3, 1)                       # the ring's lit side
    for cx, cy in ((2, 2), (13, 2), (2, 13), (13, 13)):
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            t.set(cx + dx, cy + dy, 2 if dx + dy > 0 else 3, 1)
        t.set(cx, cy, 1, 1)
    return t.image(TIER[tier]['metal'], TIER[tier]['inlay'])


def _emblem(tier, x, y):
    """The tier's mark: a cut diamond (Tempered) or a netherite ingot (Resonant), as an outline."""
    if tier == 'tempered':
        d = abs(x - 7.5) + abs(y - 7.5) * 1.15
        return 5.2 <= d <= 7.0
    if y < 4 or y > 12:
        return False
    half = 4.5 + (y - 4) * 0.4
    inside = abs(x - 7.5) <= half
    edge = inside and (y in (4, 5, 11, 12) or abs(x - 7.5) > half - 1.6)
    return edge or (y == 8 and abs(x - 7.5) < half - 2)


def plaque(tier, seed):
    """The emblem engraved into a metal plaque and filled with the muted tier colour; the cut's lower-right lip lit."""
    t = Tex(seed, fill=3)
    t.clumps(3, 2, (4, 7), only=3)
    t.bevel(0, 0, 15, 15, 5, 0, corner=5)
    t.hline(1, 14, 14, 1); t.vline(14, 1, 14, 1)
    for y in range(16):
        for x in range(16):
            if _emblem(tier, x, y) or _emblem(tier, x + 1, y):
                t.set(x, y, 2 if y < 8 else 1, 1)
            elif _emblem(tier, x - 1, y - 1):
                t.set(x, y, 4)
    return t.image(TIER[tier]['metal'], TIER[tier]['inlay'])


def gem(R, seed=0):
    """A cut stone (chips, the amethyst crystals): facets meeting at a table, a dark girdle, one glint top left."""
    t = Tex(seed, fill=2)
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            ring = max(abs(dx), abs(dy))
            lit = (dx < 0) == (dy < 0)
            if ring > 6.5:
                s = 0
            elif ring > 4.5:
                s = 2 if lit else 1
            elif ring > 2.5:
                s = 3 if lit else 2
            else:
                s = 4
            if dx < 0 and dy < 0 and 2.5 < ring <= 4.5:
                s = 4                                             # the lit upper-left facet
            t.set(x, y, s)
    t.set(4, 4, 5); t.set(5, 4, 5); t.set(4, 5, 5); t.set(6, 4, 4)
    t.hline(1, 14, 1, 0); t.vline(1, 1, 14, 0)                   # the dark girdle
    return t.image(R)


def amethyst(seed=0):
    """Amethyst crystal faces: four facets (two lit, two shaded) split on the diagonals, a bright ridge, a glint."""
    t = Tex(seed, fill=2)
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            if abs(dx) > abs(dy):
                s = 3 if dx < 0 else 1
            else:
                s = 4 if dy < 0 else 2
            t.set(x, y, s)
    for i in range(16):
        t.set(i, i, 5 if i < 8 else 3)
    t.clumps(2, 2, (3, 5), only=3); t.clumps(2, 3, (3, 5), only=2)
    t.set(5, 3, 5); t.set(6, 3, 5)
    return t.image(P.AMETHYST)


# ==== seared clay and stone ===========================================================================================

def brick(seed=11, soot=0.3, top=False):
    """Seared bricks: courses of 3 px brick over 1 px mortar, 8 px long (7 + a mortar joint), offset half a brick each
    course. Each brick its own tone, a lit top row, a shaded end, soot on some, a chipped corner on a few.
    top=True: square 8 x 8 tiles (the top of a block). Ramp 0 the brick, ramp 1 the mortar."""
    t = Tex(seed, fill=1, r=1)
    if top:
        cells = [(x0, y0, 7, 7) for y0 in (0, 8) for x0 in (0, 8)]
    else:
        cells = [((b * 8 + (4 if row % 2 else 0)), row * 4, 7, 3) for row in range(4) for b in range(2)]
    for (x0, y0, w, h) in cells:
        tone = t.rng.choice([2, 2, 2, 3, 1])
        for j in range(h):
            for i in range(w):
                s = tone + 1 if j == 0 else tone - 1 if j == h - 1 else tone
                t.set(x0 + i, y0 + j, s, 0)
        if h > 3:
            t.clumps(2, tone + 1, (3, 6), region=(x0 + 1, y0 + 1, x0 + w - 2, y0 + h - 2), only=tone, r=0)
            t.clumps(1, tone - 1, (3, 5), region=(x0 + 1, y0 + 1, x0 + w - 2, y0 + h - 2), only=tone, r=0)
            for j in range(h):
                t.set(x0 + w - 1, y0 + j, max(0, tone - 1), 0)
        t.set(x0, y0, tone + 2, 0)                                  # the lit corner
        t.set(x0 + w - 1, y0 + min(1, h - 1), tone - 1, 0)         # the shaded end
        if t.rng.random() < soot:
            for i in t.rng.sample(range(1, w - 1), 3):
                t.set(x0 + i, y0 + h // 2, tone - 1, 0)
        if t.rng.random() < 0.3:
            t.set(x0 + w - 1, y0, 2, 1)                            # a chipped corner shows mortar
    return t.image(P.SEARED, P.MORTAR)


def dressed_stone(seed=14, R=P.STONE):
    """Dressed seared stone for station bodies: two courses of long blocks (15 x 7, joints staggered by 8) with a
    chiselled lit top edge and shaded foot, tool marks as short parallel streaks. Ramp 0 the stone, ramp 1 the joint."""
    t = Tex(seed, fill=1, r=1)
    for row in range(2):
        y0 = row * 8
        off = 8 if row else 0
        for x0 in (off,):                                           # one long block a course; the joint wraps
            tone = t.rng.choice([2, 2, 3])
            for j in range(7):
                for i in range(15):
                    s = tone + 1 if j == 0 else tone - 1 if j == 6 else tone
                    t.set(x0 + i, y0 + j, s, 0)
            t.set(x0, y0, tone + 2, 0)
            for j in range(1, 6):
                t.set(x0, y0 + j, tone + 1, 0)                     # the chiselled lit left edge
                t.set(x0 + 14, y0 + j, tone - 1, 0)
            for k in range(3):                                      # tool marks: short parallel diagonal streaks
                sx = x0 + 2 + t.rng.randrange(10)
                sy = y0 + 2 + t.rng.randrange(2)
                for d in range(3):
                    t.set(sx + d, sy + d, tone - 1, 0)
    t.clumps(3, 1, (4, 7), only=2)                                  # a few broad darker patches in the stone
    return t.image(R, P.MORTAR)


def mouth(seed=0):
    """A bore into the kiln: clay rim stepping down in hard 2 px rings to a dark throat, embers glowing at the bottom.
    Ramp 0 seared clay, ramp 1 coal, ramp 2 embers."""
    t = Tex(seed, fill=0, r=1)
    for y in range(16):
        for x in range(16):
            ring = int(max(abs(x - 7.5), abs(y - 7.5)))           # 0 .. 7
            if ring >= 7:
                t.set(x, y, 2, 0)
            elif ring >= 6:
                t.set(x, y, 1 if (x < 8 or y < 8) and y < 15 - x + 0 else 1, 0)
            elif ring >= 5:
                t.set(x, y, 0, 0)
            elif ring >= 3:
                t.set(x, y, 1, 1)
            else:
                t.set(x, y, 0, 1)
    for y in range(16):
        t.set(0, y, 3, 0); t.set(15, y, 1, 0)
    for x in range(16):
        t.set(x, 0, 3, 0); t.set(x, 15, 1, 0)
    for x in range(4, 12):                                          # the lit lower lip of the bore (light top left)
        t.set(x, 13, 2, 0)
    for x, y, s in ((5, 11, 1), (6, 11, 2), (7, 11, 3), (8, 11, 2), (9, 11, 1), (6, 10, 1), (7, 10, 2), (8, 12, 1),
                    (7, 12, 2), (6, 12, 1), (10, 11, 1), (5, 12, 1), (9, 12, 1)):
        t.set(x, y, s, 2)
    return t.image(P.SEARED, P.COAL, P.EMBER)


# ==== fire ===========================================================================================================

def _coal_bed(seed, frames, cool=0.0, gap=0):
    """Coals as clumps; each clump's hottest pixels in its middle, never at its edge. Frames flicker a clump's heat."""
    import random
    rng = random.Random(seed)
    lumps = []
    for _ in range(18):
        cx, cy = rng.randrange(16), rng.randrange(16)
        cells = {(cx, cy)}
        x, y = cx, cy
        for _ in range(rng.randint(5, 9)):
            k = rng.randrange(4)
            x, y = (x + (1, 0, -1, 0)[k]) % 16, (y + (0, 1, 0, -1)[k]) % 16
            cells.add((x, y))
        lumps.append((cells, rng.random(), rng.random()))
    out = []
    for f in range(frames):
        t = Tex(seed, fill=gap)
        for cells, heat, ph in lumps:
            flick = 1 if (f + int(ph * frames)) % frames < frames // 2 else 0
            for (x, y) in cells:
                inner = all(((x + dx) % 16, (y + dy) % 16) in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                low = (y + 2) / 16                                 # hotter low down
                s = 2 + int(heat * 2 + low * 1.6 - cool) + (2 if inner else 0) + (flick if inner else 0)
                t.set(x, y, max(1, min(6, s)))
        for y in range(12, 16):                                    # the bed glows hottest at the bottom
            for x in range(16):
                t.nudge(x, y, 1, hi=6)
        out.append(t)
    return out


def glow(frames=8, seed=5):
    """Embers behind a door or down a bore (an animated strip, 16 x 16*frames): coal lumps glowing from their middles,
    hotter low down, a slow flicker lump by lump."""
    return strip([t.image(P.EMBER) for t in _coal_bed(seed, frames, gap=2)])


def embers(seed=51):
    """A forge's bed of coals (the brazier, the bellows hearth): glowing lumps with dark gaps between them."""
    return _coal_bed(seed, 1)[0].image(P.EMBER)


def coal(seed=7, R=P.COAL, sparks=False):
    """Coal heaped in a tank or bucket: lumps with a lit top-left face and a shadowed underside; sparks=True adds a few
    glowing chips (the workshop's coal, ramp 1 embers)."""
    t = Tex(seed, fill=0)
    for (x0, y0) in ((0, 0), (5, 1), (10, 0), (2, 5), (8, 6), (13, 5), (0, 10), (5, 11), (11, 11)):
        w, h = t.rng.randint(3, 4), t.rng.randint(3, 4)
        x0 += t.rng.randint(0, 1); y0 += t.rng.randint(0, 1)
        t.rect(x0, y0, x0 + w - 1, y0 + h - 1, 2)
        t.hline(x0, x0 + w - 2, y0, 3); t.vline(x0, y0, y0 + h - 2, 3)
        t.set(x0, y0, 4)
        t.hline(x0 + 1, x0 + w - 1, y0 + h - 1, 1)
    if sparks:
        for x, y in ((3, 3), (12, 8), (7, 13), (14, 1)):
            t.set(x, y, 4, 1); t.set(x + 1, y, 3, 1)
    return t.image(R, P.EMBER)


def fire(seed=61):
    """A sheet of flame: tongues rising in hard colour bands, paler and narrower toward the root (the bottom)."""
    t = Tex(seed, fill=0)
    import random
    rng = random.Random(seed)
    tops = [rng.randint(0, 6) for _ in range(16)]
    for x in range(16):
        tops[x] = min(tops[x], (tops[x - 1] + tops[(x + 1) % 16]) // 2 + 2)
    for x in range(16):
        top = tops[x]
        for y in range(16):
            depth = y - top
            if depth < 0:
                s = 0
            elif depth < 3:
                s = 1
            elif depth < 6:
                s = 2
            elif depth < 10:
                s = 3
            else:
                s = 4
            t.set(x, y, s)
    for x in range(16):
        if tops[x] <= 1:
            t.set(x, 0, 1)
    return t.image(P.FLAME)


def flame(seed=0):
    """A candle or font flame: a tongue, wide at the root and narrowing up, its pale core low in the middle, hard bands
    out to orange at the edge."""
    t = Tex(seed, fill=0)
    for y in range(16):
        half = 2.5 + 5.5 * (y / 15) ** 0.6                         # the tongue's half width at this row
        for x in range(16):
            u = abs(x - 7.5) / half
            v = abs(y - 10.5) / 6.5
            d = max(u, v * 0.9)
            s = 4 if d < 0.35 else 3 if d < 0.6 else 2 if d < 0.85 else 1 if u < 1.15 else 0
            t.set(x, y, s)
    return t.image(P.FLAME)


def soul_band(frames=4, seed=786):
    """The Font Dais's soul-fire band (16 x 64, four frames): a bright middle line, hard bands out to dark, tongues
    that lick up and down column by column and change each frame."""
    import random
    rng = random.Random(seed)
    out = []
    for f in range(frames):
        t = Tex(seed + f, fill=0)
        for x in range(16):
            lick = rng.choice((0, 0, 1, 1, 2))
            for y in range(16):
                d = abs(y - 7.5)
                s = 4 if d < 1 else 3 if d < 2.5 + lick * 0.5 else 2 if d < 4.5 + lick else 1 if d < 6.5 + lick * 0.5 else 0
                t.set(x, y, s)
        out.append(t.image(P.SOUL))
    return strip(out)


# ==== timber, hide, cloth, paper, props ===============================================================================

def planks(seed=71):
    """Oak planks: four boards 4 px tall (the dark gap on the fourth row), a lit top arris, long grain lines along each
    board, butt joints staggered, one knot."""
    t = Tex(seed, fill=2)
    joints = [3, 11, 6, 14]
    for b in range(4):
        y0 = b * 4
        t.streaks(2, 3, (5, 10), region=(0, y0 + 1, 15, y0 + 2))
        t.streaks(2, 1, (4, 9), region=(0, y0 + 1, 15, y0 + 2))
        t.hline(0, 15, y0, 3)
        t.hline(0, 15, y0 + 3, 0)
        j = joints[b]
        t.vline(j, y0, y0 + 2, 0)
        t.set(j + 1, y0, 4)
    t.set(9, 6, 0); t.set(8, 6, 1); t.set(10, 6, 1); t.set(9, 5, 1)    # a knot
    return t.image(P.OAK)


def log_side(seed=72):
    """Bark: vertical furrows (dark), ridges lit on their left, ridges breaking every few pixels."""
    t = Tex(seed, fill=2)
    for x in range(0, 16, 4):
        off = t.rng.randrange(4)
        for y in range(16):
            t.set(x, y, 0 if (y + off) % 7 else 1)
            t.set(x + 1, y, 3)
    t.streaks(4, 1, (2, 4), vertical=True, only=2)
    t.clumps(3, 3, (2, 4), only=2)
    return t.image(P.BARK)


def log_top(seed=73):
    """A sawn log end: heartwood rings in hard steps, a bark rim, one check crack from the centre. Ramp 0 heartwood,
    ramp 1 bark."""
    t = Tex(seed, fill=2)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            if d > 6.5:
                t.set(x, y, 1 if x > 7 and y > 7 else 2, 1)
            else:
                t.set(x, y, 2 if int(d) % 2 else 3)
    t.set(7, 7, 1); t.set(8, 8, 1)
    t.line(8, 8, 12, 4, 1)
    t.hline(1, 14, 1, 3, 1); t.vline(1, 1, 14, 3, 1)
    return t.image(P.HEARTWOOD, P.BARK)


def leather(seed=81):
    """Bellows leather: upright folds every 3 px (a dark crease with a lit ridge beside it), stitching along the top."""
    t = Tex(seed, fill=2)
    for x in range(16):
        k = x % 3
        if k == 0:
            t.vline(x, 0, 15, 0)
        elif k == 1:
            t.vline(x, 0, 15, 4)
    t.clumps(4, 3, (2, 4), only=2); t.clumps(3, 1, (2, 4), only=2)
    for x in range(1, 16, 3):
        t.set(x, 1, 5)
    t.clumps(1, 1, (3, 5), region=(9, 9, 13, 13), rel=True)        # one worn patch where it bends most
    return t.image(P.LEATHER)


def water(seed=82):
    """Still water: broad patches a step apart, short wavelets as hard light streaks, a darker band across."""
    t = Tex(seed, fill=2)
    t.clumps(5, 1, (6, 12), only=2); t.clumps(3, 3, (4, 8), only=2)
    t.streaks(5, 4, (2, 4), only=(2, 3))
    t.streaks(3, 3, (3, 5))
    return t.image(P.WATER)


def paper(seed=83):
    """A rune sheet: parchment with rows of amber glyphs (rows 1 and 2 of every 4), a deckled, darker edge.
    Ramp 0 parchment, ramp 1 the ink."""
    t = Tex(seed, fill=2)
    t.clumps(4, 3, (4, 8), only=2); t.clumps(2, 1, (3, 5), only=2)
    for y in range(16):
        for x in range(2, 14):
            if y % 4 == 1 and (x * 7 + y) % 5 != 0:
                t.set(x, y, 1, 1)
            elif y % 4 == 2 and (x * 3 + y) % 4 == 0:
                t.set(x, y, 0, 1)
    for i in range(16):
        t.set(i, 0, 3); t.set(0, i, 3); t.set(i, 15, 0); t.set(15, i, 1)
    for x in (4, 11):
        t.set(x, 15, 1)
    t.set(5, 6, 2, 1); t.set(5, 7, 0)                              # a blot that ran
    return t.image(P.PARCHMENT, P.RUNE_AMBER)


def pages(seed=84):
    """A book block's page edges: fine alternating lines, a few gathered darker, one ribbon tab."""
    t = Tex(seed, fill=3)
    for y in range(1, 16, 2):
        t.hline(0, 15, y, 2)
    t.hline(0, 15, 7, 1)
    t.streaks(3, 4, (3, 6), only=3)
    t.vline(11, 0, 2, 0, 1); t.vline(12, 0, 2, 1, 1)                # a red ribbon marker
    return t.image(P.PARCHMENT, P.CLOTH_RED)


def book(R, seed):
    """A cloth-bound cover: a darker rubbed border, gilt bands across the spine at rows 3 and 12, a worn corner.
    Ramp 0 cloth, ramp 1 gilt."""
    t = Tex(seed, fill=2)
    t.clumps(4, 3, (3, 6), only=2); t.clumps(3, 1, (3, 5), only=2)
    t.bevel(0, 0, 15, 15, 1, 0)
    for y in (3, 12):
        t.hline(0, 15, y, 3, 1)
        for x in range(0, 16, 3):
            t.set(x, y, 4, 1)
        t.hline(0, 15, y + 1, 0)
    t.clumps(1, 3, (3, 4), region=(12, 13, 15, 15), rel=True)
    return t.image(R, P.BRASS)


def sack(seed=85):
    """Burlap: a loose basket weave (2 x 2 over-under), a couple of slubs, one darker stain low down."""
    t = Tex(seed, fill=2)
    for y in range(16):
        for x in range(16):
            if (x // 2 + y // 2) % 2 == 0:
                t.set(x, y, 3 if (x + y) % 2 == 0 else 2)
            else:
                t.set(x, y, 1 if (x + y) % 2 == 0 else 2)
    t.streaks(2, 4, (3, 5))
    t.clumps(1, 1, (5, 8), region=(3, 10, 9, 14))
    return t.image(P.BURLAP)


def cork(seed=86):
    """Cork: granules as small clumps two tones apart, a few dark pores."""
    t = Tex(seed, fill=2)
    t.clumps(10, 3, (2, 4)); t.clumps(8, 1, (2, 3))
    t.scatter(6, 0)
    t.bevel(0, 0, 15, 15, 3, 1)
    return t.image(P.CORK)


def candle(seed=87):
    """A candle's side: cream wax, drips running down from a melted top lip, the light side on the left."""
    t = Tex(seed, fill=2)
    t.hline(0, 15, 0, 4); t.hline(0, 15, 1, 3)
    for x in (2, 6, 11, 13):
        n = t.rng.randint(3, 8)
        t.vline(x, 1, n, 3); t.set(x, n + 1, 1)
    t.vline(0, 2, 15, 3); t.vline(15, 2, 15, 1)
    t.clumps(2, 1, (3, 6), only=2)
    return t.image(P.WAX_CREAM)


def candle_top(seed=88):
    """A candle's pooled top: cream rim, a glossier melted pool a step darker, the wick's dark spot, one glint."""
    t = Tex(seed, fill=3)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            if d <= 5:
                t.set(x, y, 2)
            if d <= 1.5:
                t.set(x, y, 0)
    for i in range(3, 13):
        t.set(i, 3, 1); t.set(3, i, 1)                             # the pool's shaded far lip
        t.set(i, 12, 4); t.set(12, i, 4)                           # the lit near lip
    t.set(5, 5, 4); t.set(6, 5, 4)
    return t.image(P.WAX_CREAM)


def copper(seed=91):
    """Hammered copper: dimples (dark above, lit lip below right), a rolled edge, verdigris creeping in one corner.
    Ramp 0 copper, ramp 1 verdigris."""
    t = Tex(seed, fill=2)
    t.clumps(4, 3, (5, 9), only=2); t.clumps(3, 1, (3, 6), only=2)
    for x, y in ((3, 4), (9, 3), (6, 9), (11, 10), (3, 12)):
        t.set(x, y, 1); t.set(x + 1, y + 1, 4)
    rolled_edge(t)
    t.clumps(2, 1, (3, 6), region=(11, 11, 14, 14), r=1)
    t.set(13, 13, 2, 1)
    return t.image(P.COPPER, P.VERDIGRIS)


def wax(seed=92):
    """Sealing wax: a smooth red cake, one hard highlight band, a drip run off the lower edge."""
    t = Tex(seed, fill=2)
    t.clumps(3, 1, (5, 9), only=2)
    for x in range(16):
        y = 4 - x // 4
        t.set(x, y, 3); t.set(x, y + 1, 3)
        if 3 < x < 10:
            t.set(x, y, 4)
    t.vline(10, 12, 15, 1); t.set(9, 12, 3)
    return t.image(P.SEALING_WAX)


def brew(seed=93):
    """A bright alchemical liquid: violet and teal in hard-edged swirls, a few bubbles with a lit rim. Ramp 0 violet,
    ramp 1 teal."""
    t = Tex(seed, fill=1)
    for y in range(16):
        for x in range(16):
            k = (x + (y // 3) * 3 + (2 if y % 6 < 3 else 0)) % 10
            if k < 4:
                t.set(x, y, 1 if k in (0, 3) else 2, 1)
    t.clumps(3, 2, (3, 6), only=1)
    for x, y in ((4, 3), (11, 9), (7, 13)):
        t.set(x, y, 3, 1); t.set(x + 1, y + 1, 0, 0)
    return t.image(P.BREW_VIOLET, P.BREW_TEAL)


def marble(seed=94):
    """Marble: a quiet pale field in broad patches, one thin vein wandering across it, crossing the tile's edges."""
    t = Tex(seed, fill=2)
    t.clumps(5, 3, (6, 12)); t.clumps(3, 1, (4, 8))
    x = 0
    y = 5
    for x in range(16):
        t.set(x, y, 0)
        if x % 3 == 2:
            y += 1 if x < 8 else -1
            t.set(x, y, 1)
    t.line(9, 6, 13, 12, 1)
    return t.image(P.MARBLE)


def powder(seed=95):
    """A heap of pale powder: soft mounds as clumps a step apart, a few darker grains."""
    t = Tex(seed, fill=2)
    t.clumps(6, 3, (4, 9)); t.clumps(4, 1, (3, 6))
    t.scatter(5, 0)
    return t.image(P.POWDER)


def ink(seed=96):
    """Ink in a well: near-black blue, one curved glint top left, a faint lower reflection."""
    t = Tex(seed, fill=1)
    t.clumps(3, 0, (5, 9)); t.clumps(2, 2, (3, 5))
    t.set(4, 4, 3); t.set(5, 4, 3); t.set(4, 5, 3); t.set(6, 4, 2)
    t.hline(9, 12, 12, 2)
    return t.image(P.INK)


def rune_plate(seed=97):
    """A rune plate: a violet stone face with a cut frame and cross rune glowing in it, the cut's lit lower lip."""
    t = Tex(seed, fill=1)
    t.clumps(4, 2, (4, 8), only=1); t.clumps(2, 0, (3, 6), only=1)
    t.bevel(0, 0, 15, 15, 3, 0)
    on = set()
    for y in range(16):
        for x in range(16):
            if (x in (3, 12) and 2 <= y <= 13) or (y in (2, 13) and 3 <= x <= 12) or \
               (x == 7 and 4 <= y <= 11) or (y == 7 and 5 <= x <= 10) or (x + y == 14 and 5 <= x <= 9):
                on.add((x, y))
    for (x, y) in on:
        t.set(x, y, 4)
    for (x, y) in on:
        if (x + 1, y + 1) not in on and 0 < x + 1 < 15 and 0 < y + 1 < 15:
            t.set(x + 1, y + 1, 3)
    return t.image(P.RUNE_VIOLET)


def glass(rim=True):
    """Clear glass (cutout): a two-pixel glint top left, a faint lower-right reflection; rim=True a one-pixel pale
    frame (the workshop's jars and cases). The kiln's window glass has no rim (its frame is the model's)."""
    t = Tex(0, fill=CLEAR)
    if rim:
        t.bevel(0, 0, 15, 15, 1, 0)
    for x, y in ((2, 2), (3, 2), (2, 3), (4, 3), (3, 4)):
        t.set(x, y, 2 if (x, y) == (2, 2) else 1)
    t.set(12, 13, 0); t.set(13, 12, 0)
    return t.image(P.GLASS)


# ==== writing ========================================================================================================

def kiln_textures():
    return {
        'brick': brick(11, 0.3), 'brick_alt': brick(12, 0.55), 'brick_top': brick(13, top=True),
        'iron': iron(21), 'iron_plate': iron_plate(22), 'band': band(23),
        'iron_tempered': iron(24, P.IRON_TEMPERED), 'band_tempered': band(25, P.IRON_TEMPERED),
        'iron_resonant': iron(26, P.IRON_RESONANT), 'band_resonant': band(27, P.IRON_RESONANT),
        'brass': brass_classic(31), 'grate': grate(), 'mouth': mouth(), 'glass': glass(rim=False), 'coal': coal(),
        'door': door(41), 'door_tempered': door(42, P.IRON_TEMPERED), 'door_resonant': door(43, P.IRON_RESONANT),
        'glow': glow(), 'forge_door': forge_door(),
        'forge_door_tempered': forge_door(P.IRON_TEMPERED, P.BRASS, 10),
        'forge_door_resonant': forge_door(P.IRON_RESONANT, P.AMETHYST, 11),
    }


def workshop_textures():
    tex = {
        'iron': iron(21), 'brass': brass_classic(31), 'stone': dressed_stone(14), 'stone_dark': dressed_stone(16, P.STONE_DARK),
        'trim': trim(28), 'anvil': steel(17), 'anvil_face': steel_face(18),
        'planish': planish(), 'soul_band': soul_band(),
        'embers': embers(), 'coal': coal(52, sparks=True), 'fire': fire(), 'flame': flame(),
        'rune_plate': rune_plate(), 'planks': planks(), 'log_side': log_side(), 'log_top': log_top(),
        'leather': leather(), 'water': water(), 'paper': paper(), 'pages': pages(), 'amethyst': amethyst(),
        'ink': ink(), 'copper': copper(), 'wax': wax(), 'brew': brew(), 'marble': marble(), 'powder': powder(),
        'glass': glass(rim=True), 'sack': sack(), 'candle': candle(), 'candle_top': candle_top(), 'cork': cork(),
        'book_red': book(P.CLOTH_RED, 101), 'book_blue': book(P.CLOTH_BLUE, 102), 'book_green': book(P.CLOTH_GREEN, 103),
    }
    for i, tier in enumerate(('tempered', 'resonant')):
        s = 200 + i * 10
        tex.update({
            f'trim_{tier}': tier_trim(tier, s), f'anvil_{tier}': tier_anvil(tier, s + 1),
            f'anvil_face_{tier}': tier_anvil_face(tier, s + 2), f'strap_{tier}': strap(tier, s + 3),
            f'inlay_{tier}': inlay(tier, s + 4), f'plaque_{tier}': plaque(tier, s + 5),
            f'chip_{tier}': gem(TIER[tier]['gem'], s + 6),
        })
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
        c = len({tex[n].getpixel((x, y)) for x in range(16) for y in range(tex[n].height) if tex[n].getpixel((x, y))[3] > 0})
        d.text((x, y + 100), f'{n[:14]} {c}', fill=(220, 220, 220))
    im.save(path)


if __name__ == '__main__':
    t = write_all()
    if len(sys.argv) > 1:
        swatch(t, sys.argv[1])
