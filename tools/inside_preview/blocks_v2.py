#!/usr/bin/env python3
"""EXPERIMENTAL, preview only: the Archivist's inside blocks as Region 6 of blight/archivist-inside-design.md proposes
them (every "A (rec)" answer of B2-B7), written to a scratch asset root, never into src/main/resources.

Built on tools/gen_inside_blocks.py's palette and helpers (and its v1 textures where a block keeps them). Every model
goes through zfight.tidy, gets its uvs pinned inside 0..16, and keeps element rotations to -45..45 in 22.5 steps;
check() asserts all three. Blocky on purpose: 16x16 textures, box elements, no curves.

    python3 tools/inside_preview/blocks_v2.py <out root>     -> <out root>/relicforge/{textures,models}/block/archivist2_*

What's in it, by question:
  B2  armour panels (a 3x3 panel cut into 9 textures, picked by world position), a rib pilaster standing 4 px proud
      with its capital and plinth, a tendon band (a braided cord on clamps) between panel courses, a dark plinth course
  B3  six weighted tissue variants (plain x3, pores, folds, wet sheen); veins as raised tubes (4 px, a connecting
      multipart: node + arms) in three stages (raised blue, sinking, flush gold inlay); the crust as its own block
      (chitin plates with lit cracks standing on the floor) and its creeping edge, in the same three stages
  B4  battery: a faceted crystal (45-degree prism, stepped tip, 22.5-degree shards) on a clawed plate socket, its
      charge glowing up through it; marrow spawner: a bone lattice cage round a lit core; Font well: a stepped bevelled
      rim with an inner lip; iris door: blades with thickness (alternate blades stand 3 px proud, grain per sector) and a
      raised rim; ring two: a carved index-stone lectern, a copying desk on legs; ring three: a stepped inkwell with a
      neck and a quill in it, a slanted quill rack over its lit trough, wax seals as pressed discs with a raised mark
  B5  walnut spiral-stair step and newel, brass rolling ladder (and its hook over the gallery rail), vellum leaf ramp
      with a folded edge, quill-shaft page chain
  B6  quiet ruling: vellum and page floors with faint rules, margin glyphs and inkblots as rare variants, a margin rule
      in place of the heavy ink dash, a stitched gutter seam
  B7  photophore lamp: a lens recessed in a bezelled plate housing, dimming on the beat
"""
import json
import math
import os
import random
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..'))
import gen_inside_blocks as G  # noqa: E402
import zfight  # noqa: E402
from gen_inside_blocks import mix, shade, px, img, noise, smooth, empty_mask, ANNEX, WARM  # noqa: E402

P = 'archivist2_'
FACES = G.FACES

# --- v2 palette ---------------------------------------------------------------------------------------------------
ARMOUR = (0x8C, 0x6A, 0x36)       # the plate, darker and more metal than the tissue (value ~110 against ~200)
ARMOUR_HI = (0xF0, 0xD8, 0x9A)
ARMOUR_LO = (0x3E, 0x2C, 0x16)
SEAM = (0x1E, 0x16, 0x0E)
BRONZE = (0x4A, 0x3A, 0x24)       # plinths, sockets, housings
SINEW = (0xC2, 0x8E, 0x74)        # tendon
CHITIN = (0x16, 0x18, 0x20)
CHITIN_HI = (0x3A, 0x40, 0x52)
BONE = (0xE4, 0xD8, 0xBC)
BONE_LO = (0x9C, 0x8C, 0x70)
STONE = (0xBC, 0xB6, 0xAA)
CRYSTAL_DARK = (0x3A, 0x38, 0x4C)
CRYSTAL_LIT = (0xF2, 0xB8, 0x52)
VELLUM2 = (0xE4, 0xD6, 0xB2)
PAGE2 = (0xEE, 0xE6, 0xCE)
RULE = (0xA8, 0xA4, 0x98)         # faint grey-blue rule
MARGIN = (0xB8, 0x7A, 0x66)       # faded red margin rule
INK = (0x24, 0x1E, 0x1C)
WALNUT = (0x5A, 0x38, 0x20)
WALNUT_HI = (0x7E, 0x52, 0x30)
BRASS = (0xC8, 0xA0, 0x58)
THREAD = (0x8A, 0x2E, 0x22)
GLASS = (0x14, 0x14, 0x1A)
WAX = (0x92, 0x18, 0x1C)


def T(name):
    return 'relicforge:block/' + P + name


def V1(name):
    return 'relicforge:block/archivist_' + name


# =================================================================================================================
# textures: name -> (base, mask or None, glow colour, animated)
# =================================================================================================================

def fill(c, seed, amp=0.03, cell=4):
    im = img()
    n = noise(seed)
    s = smooth(seed + 1, cell)
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), px(shade(c, 1 + amp * s[y][x] + amp * 0.6 * n[y][x])))
    return im


def panel_canvas(seed):
    """One 48x48 armour panel (cut into 3x3 block faces): a 1 px seam round it, a 2 px bevel (lit top-left, shadowed
    bottom-right), an engraved border 6 px in, rivets at its corners and mid-edges, an overlap seam with its own rivets
    two thirds down, brushed grain and a broad diagonal sheen so no block of it repeats."""
    W = 48
    im = Image.new('RGBA', (W, W))
    rng = random.Random(seed)
    grain = [rng.uniform(-1, 1) for _ in range(W)]
    nn = [[rng.uniform(-1, 1) for _ in range(W)] for _ in range(W)]
    rivets = [(5, 5), (42, 5), (5, 42), (42, 42), (23, 5), (5, 23), (42, 23), (23, 42)]
    lap = 31
    rivets += [(x, lap + 3) for x in (11, 17, 29, 35)]
    for y in range(W):
        for x in range(W):
            sheen = 0.16 * math.cos((x + y - 30) / 22.0)
            k = 1.0 + sheen + 0.035 * grain[y] + 0.02 * nn[y][x]
            c = ARMOUR
            e = min(x, y, W - 1 - x, W - 1 - y)
            if e == 0:
                c, k = SEAM, 1.0
            elif x in (1, 2) and y < W - 2 or y in (1, 2) and x < W - 2:
                k = 1.55 if (x == 1 or y == 1) else 1.3
            elif x in (W - 2, W - 3) or y in (W - 2, W - 3):
                k = 0.52 if (x == W - 2 or y == W - 2) else 0.68
            elif e == 7 and 7 <= x <= W - 8 and 7 <= y <= W - 8:
                k = 0.62                                              # engraved border
            elif e == 8 and 8 <= x <= W - 9 and 8 <= y <= W - 9 and (x == W - 9 or y == W - 9):
                k = 1.25                                              # its lit lower lip
            elif y == lap and 3 <= x <= W - 4:
                k = 0.5                                               # the overlap seam
            elif y == lap - 1 and 3 <= x <= W - 4:
                k = 1.32
            im.putpixel((x, y), px(shade(c, k)))
    for (rx, ry) in rivets:
        im.putpixel((rx, ry), px(shade(ARMOUR_HI, 1.0)))
        im.putpixel((rx + 1, ry), px(shade(ARMOUR, 1.25)))
        im.putpixel((rx, ry + 1), px(shade(ARMOUR, 1.15)))
        im.putpixel((rx + 1, ry + 1), px(shade(ARMOUR, 0.95)))
        im.putpixel((rx + 2, ry + 1), px(shade(ARMOUR_LO, 1.0)))
        im.putpixel((rx + 1, ry + 2), px(shade(ARMOUR_LO, 1.0)))
        im.putpixel((rx + 2, ry + 2), px(shade(ARMOUR_LO, 0.8)))
    return im


def pilaster_face():
    """The pilaster's proud face: bright fluted gold, three flutes, dark arrises at its edges, banded every 8 px."""
    im = img()
    n = noise(201)
    for y in range(16):
        for x in range(16):
            k = [0.55, 0.9, 1.3, 1.15, 0.78, 1.3, 1.15, 0.78, 1.3, 1.15, 0.78, 1.3, 1.15, 0.78, 1.0, 0.55][x]
            k += 0.02 * n[y][x]
            if y % 8 == 0:
                k *= 0.7
            elif y % 8 == 1:
                k *= 1.12
            im.putpixel((x, y), px(shade(G.GOLD, k * 0.95)))
    return im


def pilaster_side():
    im = img()
    n = noise(202)
    for y in range(16):
        for x in range(16):
            k = 0.85 + 0.02 * n[y][x] - 0.02 * x
            if y % 8 == 0:
                k *= 0.75
            im.putpixel((x, y), px(shade(G.GOLD_DEEP, k)))
    return im


def bronze(seed=211, bead=True):
    """Dark bronze (plinths, sockets, housings): a gold bead round its edge."""
    im = img()
    n = noise(seed)
    s = smooth(seed + 1, 8)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if bead and e == 0:
                c = shade(G.GOLD_DEEP, 1.15 if (x == 0 or y == 0) else 0.75)
            elif bead and e == 1:
                c = shade(BRONZE, 0.62)
            else:
                c = shade(BRONZE, 1.0 + 0.08 * s[y][x] + 0.05 * n[y][x])
            im.putpixel((x, y), px(c))
    return im


def tendon(lit_threads):
    """A tendon's braid running along u: diagonal strands, dark between them; the Blight's threads lit along it."""
    im = img()
    mask = empty_mask()
    n = noise(221)
    for y in range(16):
        for x in range(16):
            u = (x + (y if y < 8 else 15 - y)) % 8
            k = [0.6, 0.8, 0.95, 1.08, 1.18, 1.1, 0.98, 0.84][u] + 0.03 * n[y][x]
            c = shade(SINEW, k)
            if y in (0, 15):
                c = shade(SINEW, 0.55)
            im.putpixel((x, y), px(c))
            if lit_threads and y in (5, 10) and u in (3, 4):
                mask[y][x] = 0.9
            elif lit_threads and y in (5, 10):
                mask[y][x] = 0.35
    return im, mask


def tissue2(v):
    """Six tissue variants, all on the same soft mottling so they sit together: 0-2 plain (each its own fibre phase),
    3 pores, 4 folds, 5 wet sheen."""
    im = img()
    n = noise(231 + v)
    s = smooth(241 + v, 8)
    s2 = smooth(251 + v, 4)
    rng = random.Random(261 + v)
    pores = [(rng.randrange(1, 15), rng.randrange(1, 15)) for _ in range(7)] if v == 3 else []
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.04 * s[y][x] + 0.03 * s2[y][x] + 0.025 * n[y][x]
            fib = math.sin((y + 2.0 * math.sin((x + 3 * v) * math.pi / 8)) * math.pi / 4)
            k += 0.02 * fib
            c = shade(G.TISSUE, k)
            if v == 4:
                f = (x + 2 * y) % 11
                if f == 0:
                    c = shade(mix(G.TISSUE, G.TISSUE_DEEP, 0.7), 0.95)
                elif f == 1:
                    c = shade(G.TISSUE, k * 1.06)
            if v == 5 and 3 <= x + y - 8 <= 6 and 2 < x < 14:
                c = mix(c, (0xFF, 0xF4, 0xE4), 0.45 if (x + y) % 2 else 0.3)
            im.putpixel((x, y), px(c))
    for (pxx, pyy) in pores:
        im.putpixel((pxx, pyy), px(shade(G.TISSUE_DEEP, 0.7)))
        im.putpixel((pxx + 1, pyy), px(shade(G.TISSUE_DEEP, 0.95)))
        im.putpixel((pxx, pyy + 1), px(shade(G.TISSUE, 1.06)))
    return im


def tube_skin(stage):
    """A vein tube's skin (sides): dark chitin-blue banded every 4 px like cartilage rings; sinking (stage 1) it pales."""
    im = img()
    n = noise(271)
    base = CHITIN if stage == 0 else mix(CHITIN, G.TISSUE_DEEP, 0.55)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.1 * n[y][x]
            c = shade(base, k)
            if x % 4 == 0:
                c = shade(CHITIN_HI, 1.0 if stage == 0 else 1.6)
            if y == 0:
                c = shade(CHITIN_HI, 1.3)
            im.putpixel((x, y), px(c))
    return im


def tube_top(stage):
    """A vein tube's top: the lumen lit down its middle (pulsing blue, gold once flush)."""
    im = img()
    mask = empty_mask()
    n = noise(281)
    for y in range(16):
        for x in range(16):
            c = shade(CHITIN if stage < 2 else G.GOLD_DEEP, 1.0 + 0.12 * n[y][x])
            d = abs(x - 7.5)
            if d < 2:
                c = mix(c, ANNEX if stage < 2 else WARM, 0.5)
                mask[y][x] = 1.0 if d < 1 else 0.7
            elif d < 3 and stage < 2:
                c = shade(CHITIN_HI, 1.2)
                mask[y][x] = 0.2
            if y % 4 == 0 and stage < 2:
                mask[y][x] *= 0.6
            im.putpixel((x, y), px(c))
    return im, mask


def crust_plate(stage):
    """The crust's chitin plate from above: dark, a lighter bevel, cracks lit (blue, or gold as it breaks open)."""
    im = img()
    mask = empty_mask()
    n = noise(291)
    cracks = {(x, y) for x, y in
              [(3, 2), (4, 3), (4, 4), (5, 5), (6, 5), (7, 6), (8, 6), (9, 7), (10, 8), (10, 9), (11, 10), (12, 10),
               (13, 11), (7, 7), (7, 8), (6, 9), (6, 10), (5, 11), (5, 12), (4, 13), (11, 4), (11, 5), (10, 6)]}
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            c = shade(CHITIN, 1.0 + 0.25 * n[y][x])
            if e == 0:
                c = shade(CHITIN_HI, 1.2 if (x == 0 or y == 0) else 0.7)
            if (x, y) in cracks:
                c = mix(CHITIN, ANNEX if stage == 0 else WARM, 0.6)
                mask[y][x] = 1.0 if stage == 1 else 0.85
            im.putpixel((x, y), px(c))
    return im, mask


def crust_side():
    im = img()
    n = noise(301)
    for y in range(16):
        for x in range(16):
            c = shade(CHITIN, 1.0 + 0.2 * n[y][x])
            if y == 0:
                c = shade(CHITIN_HI, 1.3)
            im.putpixel((x, y), px(c))
    return im


def crystal(lit, side):
    """The battery's crystal: tall facets (dark lines every 4 px), a fracture running across them; lit, its charge
    glows through it (amber), dark it's smoky."""
    im = img()
    mask = empty_mask()
    n = noise(311 + side)
    base = CRYSTAL_LIT if lit else CRYSTAL_DARK
    for y in range(16):
        for x in range(16):
            f = x % 8
            k = [0.7, 1.25, 1.12, 1.02, 0.95, 0.9, 0.86, 0.8][f] + 0.04 * n[y][x]
            c = shade(base, k)
            if (x + 2 * y + side * 5) % 19 == 0:
                c = shade(base, 1.45)
            if lit:
                mask[y][x] = 0.55 + 0.4 * (f in (1, 2)) - 0.03 * y / 15
            elif f in (1, 2):
                c = mix(c, (0x8A, 0x92, 0xB8), 0.55 if f == 1 else 0.3)
            im.putpixel((x, y), px(c))
    return im, mask if lit else None


def bone(blight):
    """Bone (the marrow cage): ivory with darker growth lines; held by the Blight, ashen."""
    im = img()
    n = noise(321)
    base = mix(BONE, (0x8A, 0x90, 0x9C), 0.45) if blight else BONE
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.05 * n[y][x]
            if (y * 3 + x) % 7 == 0:
                k -= 0.12
            c = shade(base, k)
            im.putpixel((x, y), px(c))
    return im


def core(clean):
    """The marrow core: a lit comb (blue pulsing, gold once cleansed)."""
    im = img()
    mask = empty_mask()
    col = WARM if clean else ANNEX
    for y in range(16):
        for x in range(16):
            q = (x + (y // 4 % 2) * 2) % 4
            edge = y % 4 == 0 or q == 0
            c = shade(G.DARK_PLATE if clean else CHITIN, 1.2) if edge else mix(col, (255, 255, 255), 0.15)
            mask[y][x] = 0.25 if edge else 0.95
            im.putpixel((x, y), px(c))
    return im, mask


def rim_stone(top):
    """The Font well's rim: pale bone-stone, a gold inlay line on its top."""
    im = img()
    n = noise(331 + top)
    s = smooth(333, 8)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.04 * s[y][x] + 0.03 * n[y][x]
            c = shade(STONE if not top else mix(STONE, G.SCLERA, 0.35), k)
            if not top and y % 8 == 7:
                c = shade(STONE, 0.78)
            im.putpixel((x, y), px(c))
    return im


def blade(diag):
    """An iris blade's face: gold leaf with its grain (straight or 45 degrees; the face's uv rotation turns it per
    sector)."""
    im = img()
    n = noise(341 + diag)
    for y in range(16):
        for x in range(16):
            u = ((x + y) if diag else y) % 6
            k = [0.82, 0.95, 1.05, 1.12, 1.05, 0.95][u] + 0.03 * n[y][x]
            if x == 0:
                k = 0.5           # the leading edge of the blade over it
            elif x == 1:
                k = 1.3
            im.putpixel((x, y), px(shade(G.LID, k * 0.92)))
    return im


def blade_edge():
    im = img()
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), px(shade(G.GOLD, 1.12 if y % 3 else 0.9)))
    return im


def rim_ring(lit_blue):
    """The iris rim's raised ring: dark bronze, a gold bevel, a lit stud in each block (the Blight's blue, or gold once
    open) so the ring reads as a ring of lights."""
    im = img()
    mask = empty_mask()
    n = noise(351)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            c = shade(BRONZE, 1.0 + 0.08 * n[y][x])
            if e == 0:
                c = shade(G.GOLD_DEEP, 1.15 if (x == 0 or y == 0) else 0.6)
            ds = max(abs(x - 7.5), abs(y - 7.5))
            if ds < 2.6:
                c = mix(BRONZE, ANNEX if lit_blue else WARM, 0.7)
                mask[y][x] = 1.0 if ds < 1.6 else 0.6
            elif ds < 3.6:
                c = shade(G.GOLD_DEEP, 0.9)
            im.putpixel((x, y), px(c))
    return im, mask


def lens2():
    """The photophore's lens: concentric squares, bright in the middle (no circles)."""
    im = img()
    mask = empty_mask()
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            c = [shade(G.GOLD_DEEP, 0.7), mix(G.GOLD, WARM, 0.4), mix(WARM, (255, 255, 255), 0.1),
                 shade(WARM, 0.92), mix(WARM, (255, 255, 255), 0.35), mix(WARM, (255, 255, 255), 0.6),
                 (255, 250, 236), (255, 255, 248)][min(e, 7)]
            im.putpixel((x, y), px(c))
            mask[y][x] = [0.2, 0.55, 0.75, 0.7, 0.85, 0.95, 1.0, 1.0][min(e, 7)]
    if True:
        im.putpixel((5, 5), px((255, 255, 255)))
        im.putpixel((6, 5), px((255, 255, 255)))
    return im, mask


# --- ring two -----------------------------------------------------------------------------------------------------

def paper(base, seed, rule_every, margin=False, glyph=False, blot=False, rule_axis=0):
    """Quiet ruling: parchment with fibres, faint thin rules (rule_every px), optionally a faded margin rule (double),
    faded margin glyphs or an inkblot."""
    im = img()
    n = noise(seed)
    s = smooth(seed + 1, 8)
    s2 = smooth(seed + 2, 4)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.022 * s[y][x] + 0.016 * s2[y][x] + 0.016 * n[y][x]
            c = shade(base, k)
            a = y if rule_axis == 0 else x
            if rule_every and a % rule_every == rule_every - 1:
                c = mix(c, RULE, 0.3)
            if margin and a in (10, 12):
                c = mix(c, MARGIN, 0.5)
            im.putpixel((x, y), px(c))
    if glyph:
        rng = random.Random(seed + 7)
        # three faded letters: little blocky strokes
        for gx in (2, 7, 11):
            gy = 4 + rng.randrange(3)
            for (dx, dy) in rng.sample([(0, 0), (1, 0), (2, 0), (0, 1), (0, 2), (1, 2), (2, 1), (2, 2), (1, 1), (0, 3)], 6):
                im.putpixel((gx + dx, gy + dy), px(mix(base, INK, 0.42)))
    if blot:
        pts = [(7, 7), (8, 7), (7, 8), (8, 8), (6, 8), (9, 7), (7, 6), (8, 9), (9, 9), (6, 7), (10, 8), (5, 9), (11, 6)]
        for (bx, by) in pts:
            im.putpixel((bx, by), px(shade(INK, 1.1)))
        for (bx, by) in [(6, 6), (9, 6), (10, 9), (5, 8), (8, 10), (12, 5), (4, 10)]:
            im.putpixel((bx, by), px(mix(base, INK, 0.35)))
    return im


def walnut2(seed, across=False, base=WALNUT):
    im = img()
    n = noise(seed)
    rng = random.Random(seed + 1)
    rows = [rng.uniform(-1, 1) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            r = x if across else y
            k = 1.0 + 0.07 * rows[r] + 0.05 * n[y][x] + 0.04 * math.sin(((y if across else x) + 3 * rows[r]) * 0.9)
            c = shade(base, k)
            if r % 8 == 7:
                c = shade(base, 0.6)
            im.putpixel((x, y), px(c))
    return im


def brass(seed=401):
    im = img()
    n = noise(seed)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.05 * n[y][x] + (0.25 if x % 4 == 1 else -0.08 if x % 4 == 3 else 0)
            im.putpixel((x, y), px(shade(BRASS, k)))
    return im


def stone_carved(seed):
    """Index stone, carved: pale stone, a sunk panel with a dark groove round it."""
    im = img()
    n = noise(seed)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            k = 1.0 + 0.05 * n[y][x]
            if e == 0:
                k = 0.82
            elif e == 3:
                k = 0.7 if (x == 3 or y == 3) else 1.1
            elif e > 3:
                k = 0.93 + 0.04 * n[y][x]
            im.putpixel((x, y), px(shade(STONE, k)))
    return im


def desk_sheet():
    im = paper(PAGE2, 411, 3)
    for x in range(3, 13):
        for y in (3, 6, 9, 12):
            if (x * 7 + y) % 5:
                im.putpixel((x, y), px(mix(PAGE2, INK, 0.5)))
    return im


# --- ring three ---------------------------------------------------------------------------------------------------

def seam_groove():
    """The gutter's groove floor: a shadowed crease."""
    im = img()
    n = noise(421)
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5)
            c = shade(mix(PAGE2, (0x8A, 0x7C, 0x66), 0.6 - d * 0.06), 0.8 + 0.04 * n[y][x])
            im.putpixel((x, y), px(c))
    return im


def thread():
    im = img()
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), px(shade(THREAD, 1.15 if (x + y) % 3 == 0 else 0.92)))
    return im


def glass(lit):
    """The inkwell's body: black glass, a sheen strip; charged, the Font ink in it glows through."""
    im = img()
    mask = empty_mask()
    n = noise(431)
    for y in range(16):
        for x in range(16):
            c = shade(GLASS, 1.0 + 0.15 * n[y][x])
            if lit and y > 3:
                c = mix(c, CRYSTAL_LIT, 0.55)
                mask[y][x] = 0.55 + 0.3 * (y > 9)
            if x in (2, 3) and 2 < y < 14:
                c = mix(c, (0xE8, 0xEC, 0xF4), 0.55 if x == 2 else 0.3)
                mask[y][x] = 0
            im.putpixel((x, y), px(c))
    return im, mask if lit else None


def ink_surface(lit):
    im = img()
    mask = empty_mask()
    for y in range(16):
        for x in range(16):
            c = shade(INK, 1.0)
            if (x + y) % 9 == 0:
                c = mix(INK, (0x60, 0x70, 0x90), 0.6)
            if lit:
                c = mix(c, G.FONT_LIT, 0.35)
                mask[y][x] = 0.5
            im.putpixel((x, y), px(c))
    return im, mask if lit else None


def vane():
    """A quill's vane: white barbs angled along the rachis."""
    im = img()
    for y in range(16):
        for x in range(16):
            k = 1.0 if (x + y) % 3 else 0.84
            c = shade((0xF4, 0xEE, 0xE0), k)
            if x == 0:
                c = shade(G.QUILL_HORN, 1.0)
            im.putpixel((x, y), px(c))
    return im


def wax2(lit, top):
    im = img()
    mask = empty_mask()
    n = noise(441 + top)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.1 * n[y][x]
            c = shade(WAX, k)
            if not top and y == 0:
                c = shade(G.WAX_HI, 1.0)
            im.putpixel((x, y), px(c))
    if top:
        for (x, y) in [(3, 4), (8, 11), (12, 3)]:
            im.putpixel((x, y), px(G.WAX_HI))
    return im, None


def mark(lit):
    im = img()
    mask = empty_mask()
    for y in range(16):
        for x in range(16):
            c = shade(G.WAX_HI, 1.05 if (x + y) % 2 else 0.95)
            if lit:
                c = mix(c, G.MARK, 0.75)
                mask[y][x] = 0.9
            im.putpixel((x, y), px(c))
    return im, mask if lit else None


def textures():
    t = {}

    def add(name, im, mask=None, colour=None, animated=False):
        t[P + name] = (im, mask, colour, animated)

    for seed, tag in ((501, ''), (502, 'b')):
        cv = panel_canvas(seed)
        for j in range(3):
            for i in range(3):
                add('panel%s_%d' % (tag, j * 3 + i), cv.crop((i * 16, j * 16, i * 16 + 16, j * 16 + 16)))
    add('pilaster', pilaster_face())
    add('pilaster_side', pilaster_side())
    add('bronze', bronze())
    add('bronze_plain', bronze(213, bead=False))
    b, m = tendon(True)
    add('tendon', b, m, ANNEX, True)
    add('tendon_won', b, m, WARM, False)
    for v in range(6):
        add('tissue_%d' % v, tissue2(v))
    for s in range(3):
        add('tube_skin_%d' % s, tube_skin(min(s, 1)))
        b, m = tube_top(s)
        add('tube_top_%d' % s, b, m, ANNEX if s == 0 else WARM, s == 0)
    for s in range(2):
        b, m = crust_plate(s)
        add('crust_%d' % s, b, m, ANNEX if s == 0 else WARM, s == 0)
    add('crust_side', crust_side())
    for lit in (0, 1):
        for side in (0, 1):
            b, m = crystal(lit, side)
            add('crystal_%d_%d' % (lit, side), b, m, WARM if lit else None, False)
    add('bone', bone(False))
    add('bone_blight', bone(True))
    for c in (0, 1):
        b, m = core(c)
        add('core_%d' % c, b, m, WARM if c else ANNEX, not c)
    add('rim_top', rim_stone(1))
    add('rim_side', rim_stone(0))
    add('blade', blade(0))
    add('blade_d', blade(1))
    add('blade_edge', blade_edge())
    for c in (0, 1):
        b, m = rim_ring(not c)
        add('iris_ring_%d' % c, b, m, ANNEX if not c else WARM, not c)
    b, m = lens2()
    add('lens', b, [[v * 0.5 for v in r] for r in m], WARM, True)      # held: dim, dimming with the beat
    add('lens_won', b, m, WARM, False)
    # ring two
    for v in range(3):
        add('vellum_%d' % v, paper(VELLUM2, 451 + v, 8))
    add('vellum_glyph', paper(VELLUM2, 454, 8, glyph=True))
    add('vellum_blot', paper(VELLUM2, 455, 8, blot=True))
    add('vellum_margin', paper(VELLUM2, 456, 8, margin=True))
    add('walnut', walnut2(461))
    add('walnut_across', walnut2(462, True))
    add('walnut_tread', walnut2(463, base=WALNUT_HI))
    add('brass', brass())
    add('stone', stone_carved(471))
    add('stone_plain', fill(STONE, 472, 0.04))
    add('sheet', desk_sheet())
    # ring three
    for v in range(3):
        add('page_%d' % v, paper(PAGE2, 481 + v, 8))
    add('page_blot', paper(PAGE2, 484, 8, blot=True))
    add('page_glyph', paper(PAGE2, 485, 8, glyph=True))
    add('groove', seam_groove())
    add('thread', thread())
    for lit in (0, 1):
        b, m = glass(lit)
        add('glass_%d' % lit, b, m, WARM if lit else None)
        b, m = ink_surface(lit)
        add('ink_%d' % lit, b, m, G.FONT_LIT if lit else None)
        b, m = mark(lit)
        add('mark_%d' % lit, b, m, G.MARK if lit else None)
    add('vane', vane())
    add('wax_top', wax2(0, 1)[0])
    add('wax_side', wax2(0, 0)[0])
    return t


# =================================================================================================================
# models
# =================================================================================================================

def box(frm, to, tex, faces=None, rot=None, uv=None, uvrot=None, cull=True, shade=True):
    """One element. tex: a texture key, or {face: key}. rot: (axis, angle, origin[, rescale])."""
    faces = faces or FACES
    d = {}
    for f in faces:
        key = tex.get(f) if isinstance(tex, dict) else tex
        if key is None:
            continue
        face = {'texture': '#' + key}
        if uv and f in uv:
            face['uv'] = uv[f]
        if uvrot and f in uvrot:
            face['rotation'] = uvrot[f]
        ax, side = zfight.AXES[f]
        if cull and not rot and ((side and to[ax] == 16) or (not side and frm[ax] == 0)):
            face['cullface'] = f
        d[f] = face
    e = {'from': list(frm), 'to': list(to), 'faces': d}
    if not shade:
        e['shade'] = False
    if rot:
        r = {'axis': rot[0], 'angle': rot[1], 'origin': list(rot[2])}
        if len(rot) > 3 and rot[3]:
            r['rescale'] = True
        e['rotation'] = r
    return e


def fit_uvs(els):
    """Every face's uv written out and slid onto the texture (0..16), as gen_backrooms.fit_uvs does."""
    for e in els:
        for name, d in e['faces'].items():
            if 'uv' not in d:
                uv = zfight._default_uv(name, e['from'], e['to'])
            else:
                uv = d['uv']
            u0, u1 = zfight._fit(uv[0], uv[2])
            v0, v1 = zfight._fit(uv[1], uv[3])
            d['uv'] = [round(u0, 3), round(v0, 3), round(u1, 3), round(v1, 3)]


MODELS = {}


def model(name, els, textures, glow=(), render='cutout'):
    """A model: its elements tidied (zfight), uvs fitted, then a full-bright overlay grown 0.02 over each element
    named in glow ({element index: {face: glow texture key}} or {index: key})."""
    fit_uvs(els)
    zfight.resolve(els)
    fit_uvs(els)
    over = []
    for i, g in dict(glow).items():
        e = els[i]
        faces = {}
        for f, d in e['faces'].items():
            key = g.get(f) if isinstance(g, dict) else g
            if key is None:
                continue
            faces[f] = dict(d, texture='#' + key)
        if faces:
            over.append({'from': [round(c - 0.02, 3) for c in e['from']], 'to': [round(c + 0.02, 3) for c in e['to']],
                         'shade': False, 'forge_data': {'block_light': 15, 'sky_light': 15}, 'faces': faces,
                         **({'rotation': e['rotation']} if 'rotation' in e else {})})
    if over:
        zfight.resolve(els + over)      # overlays of touching elements meet in one plane: part them too
        fit_uvs(over)
        if render == 'solid':
            render = 'cutout'
    tex = {k: (v if ':' in v else T(v)) for k, v in textures.items()}
    tex.setdefault('particle', next(iter(tex.values())))
    MODELS[P + name] = {'parent': 'block/block', 'render_type': 'minecraft:' + render, 'textures': tex,
                        'elements': els + over}
    return 'relicforge:block/' + P + name


def cube(name, tex_all, glow=None):
    t = {'a': tex_all}
    g = {}
    if glow:
        t['g'] = glow
        g = {0: 'g'}
    return model(name, [box((0, 0, 0), (16, 16, 16), 'a')], t, g, 'cutout' if glow else 'solid')


def cube_faces(name, faces, textures, glow=None):
    return model(name, [box((0, 0, 0), (16, 16, 16), faces)], textures, glow or {}, 'cutout' if glow else 'solid')


def build_models():
    # ---- B2: armour panels, pilaster, tendon band, plinth course --------------------------------------------------
    for tag in ('', 'b'):
        for i in range(9):
            n = 'panel%s_%d' % (tag, i)
            cube(n, n)
    cube_faces('plinth', {'up': 'b', 'down': 'b', 'north': 's', 'south': 's', 'west': 's', 'east': 's'},
               {'b': 'bronze_plain', 's': 'bronze'})
    # the pilaster: its own core (dark) and a fluted shaft standing 4 px proud on the room side (+z)
    model('pilaster', [box((0, 0, 0), (16, 16, 16), 'back'),
                       box((3, 0, 16), (13, 16, 20), {'south': 'face', 'west': 'side', 'east': 'side', 'up': 'side',
                                                      'down': 'side', 'north': None})],
          {'back': 'bronze_plain', 'face': 'pilaster', 'side': 'pilaster_side'}, render='solid')
    model('pilaster_cap', [box((0, 0, 0), (16, 16, 16), 'back'),
                           box((3, 0, 16), (13, 8, 20), {'south': 'face', 'west': 'side', 'east': 'side', 'north': None}),
                           box((1, 8, 16), (15, 11, 22), 'cap'), box((0, 11, 16), (16, 16, 23), 'cap')],
          {'back': 'bronze_plain', 'face': 'pilaster', 'side': 'pilaster_side', 'cap': 'bronze'}, render='solid')
    model('pilaster_base', [box((0, 0, 0), (16, 16, 16), 'back'),
                            box((0, 0, 16), (16, 5, 23), 'cap'), box((1, 5, 16), (15, 8, 22), 'cap'),
                            box((3, 8, 16), (13, 16, 20), {'south': 'face', 'west': 'side', 'east': 'side',
                                                           'up': 'side', 'north': None})],
          {'back': 'bronze_plain', 'face': 'pilaster', 'side': 'pilaster_side', 'cap': 'bronze'}, render='solid')
    # the tendon band: a braided cord running along the course, a clamp holding it at every panel seam
    for st, g in (('', 'tendon'), ('_won', 'tendon_won')):
        for clamp in (0, 1):
            els = [box((0, 0, 0), (16, 16, 16), 'back'),
                   box((0, 4, 16), (16, 12, 18.5), {'south': 'cord', 'up': 'cord', 'down': 'cord'})]
            if clamp:
                els += [box((-1, 2.5, 16), (3, 13.5, 19.5), 'clamp'), box((-0.5, 6.5, 19.5), (2.5, 9.5, 20.5), 'stud')]
            model('tendon' + ('_clamp' if clamp else '') + st, els,
                  {'back': 'bronze', 'cord': g, 'clamp': 'bronze', 'stud': 'pilaster_side', 'g': g + '_glow'},
                  {1: {'south': 'g', 'up': 'g'}})
    # ---- B7: photophore lamp ----------------------------------------------------------------------------------------
    for st, lens in (('', 'lens'), ('_won', 'lens_won')):
        model('photophore' + st, [
            box((0, 0, 0), (16, 16, 16), 'back'),
            box((1, 1, 16), (15, 3, 19), 'bez'), box((1, 13, 16), (15, 15, 19), 'bez'),
            box((1, 3, 16), (3, 13, 19), 'bez'), box((13, 3, 16), (15, 13, 19), 'bez'),
            box((3.5, 3.5, 16), (12.5, 12.5, 17), {'south': 'lens'}),
            box((0, 0, 16), (3, 3, 20), 'clamp'), box((13, 0, 16), (16, 3, 20), 'clamp'),
            box((0, 13, 16), (3, 16, 20), 'clamp'), box((13, 13, 16), (16, 16, 20), 'clamp')],
            {'back': 'panel_4', 'bez': 'bronze', 'lens': lens, 'clamp': 'pilaster_side', 'g': lens + '_glow'},
            {5: {'south': 'g'}})
    # ---- B3: tissue, veins, crust ------------------------------------------------------------------------------------
    for v in range(6):
        cube('tissue_%d' % v, 'tissue_%d' % v)
    H = (4, 2, 0.6)
    for s in range(3):
        h = H[s]
        w = 2 if s < 2 else 1          # arm half-width
        nw = 3 if s < 2 else 1.5       # node half-width
        tex = {'skin': 'tube_skin_%d' % s, 'top': 'tube_top_%d' % s, 'g': 'tube_top_%d_glow' % s, 'floor': 'tissue_0'}
        tf = {'up': 'top', 'north': 'skin', 'south': 'skin', 'west': 'skin', 'east': 'skin', 'down': None}
        model('vein_node_%d' % s, [box((0, 0, 0), (16, 16, 16), 'floor'),
                                   box((8 - nw, 16, 8 - nw), (8 + nw, 16 + h + (0.5 if s < 2 else 0.2), 8 + nw), tf)],
              tex, {1: {'up': 'g'}})
        # an arm toward north (-z); the others are this turned by the blockstate (multipart)
        model('vein_arm_%d' % s, [box((8 - w, 16, 0), (8 + w, 16 + h, 8 - nw), tf, uvrot={'up': 0})],
              tex, {0: {'up': 'g'}})
    for s in range(2):
        tex = {'f': 'crust_side', 'p': 'crust_%d' % s, 'g': 'crust_%d_glow' % s, 's': 'crust_side'}
        pt = {'up': 'p', 'north': 's', 'south': 's', 'west': 's', 'east': 's', 'down': None}
        off = 0 if s == 0 else 0.6     # cracking, the plates part
        model('crust_%d' % s, [box((0, 0, 0), (16, 16, 16), {'up': 'p', 'down': 'f', 'north': 'f', 'south': 'f',
                                                              'west': 'f', 'east': 'f'}),
                               box((1 - off, 16, 1 - off), (7 - off, 18.5, 8 - off), pt),
                               box((8 + off, 16, 2 - off), (15 + off, 19, 9 - off), pt),
                               box((2 - off, 16, 9 + off), (9 - off, 17.5, 15 + off), pt),
                               box((10 + off, 16, 10 + off), (15 + off, 18, 15 + off), pt)],
              tex, {0: {'up': 'g'}, 1: {'up': 'g'}, 2: {'up': 'g'}, 3: {'up': 'g'}, 4: {'up': 'g'}})
        # the creeping edge: tissue, the crust's plates coming in over it from the north
        model('crust_edge_%d' % s, [box((0, 0, 0), (16, 16, 16), 'floor'),
                                    box((0, 16, 0), (16, 17.5, 5), pt), box((2, 16, 5), (9, 17, 9), pt),
                                    box((11, 16, 5), (14, 16.8, 8), pt), box((5, 16, 9), (7, 16.5, 11), pt)],
              dict(tex, floor='tissue_3'), {1: {'up': 'g'}, 2: {'up': 'g'}})
    # won back: tissue, a few chitin flakes left on it
    model('crust_2', [box((0, 0, 0), (16, 16, 16), 'floor'), box((3, 16, 4), (6, 16.6, 6), 'f'),
                      box((10, 16, 9), (12, 16.5, 12), 'f'), box((7, 16, 12), (8, 16.4, 13), 'f')],
          {'floor': 'tissue_4', 'f': 'crust_side'})
    # ---- B4: battery crystal on a 3x3 clawed socket ---------------------------------------------------------------
    # centre: the socket plate and collar the crystal stands in
    model('battery_socket', [box((0, 0, 0), (16, 8, 16), 'b'), box((1, 8, 1), (15, 10, 15), 'p'),
                             box((3, 10, 3), (13, 12, 13), 'b')],
          {'b': 'bronze', 'p': 'bronze_plain'}, render='solid')
    for lit in (0, 1):
        tx = {'a': 'crystal_%d_0' % lit, 'b': 'crystal_%d_1' % lit}
        if lit:
            tx.update({'ga': 'crystal_1_0_glow', 'gb': 'crystal_1_1_glow'})
        cf = {'north': 'a', 'south': 'b', 'west': 'b', 'east': 'a', 'up': 'a', 'down': 'a'}
        gf = {'north': 'ga', 'south': 'gb', 'west': 'gb', 'east': 'ga', 'up': 'ga', 'down': None}

        def shaft(y0, y1, w, cx=8, cz=8):
            """two prisms crossed at +-22.5 degrees: an eight-faceted shaft"""
            return [box((cx - w, y0, cz - w), (cx + w, y1, cz + w), cf, rot=('y', 22.5, (cx, 8, cz))),
                    box((cx - w + 0.5, y0, cz - w + 0.5), (cx + w - 0.5, y1, cz + w - 0.5), cf,
                        rot=('y', -22.5, (cx, 8, cz)))]

        def m(name, els):
            model(name, els, tx, {i: gf for i in range(len(els))} if lit else {})

        m('crystal_low_%d' % lit, shaft(0, 16, 6))
        m('crystal_mid_%d' % lit, shaft(0, 16, 6) + [box((5, 3, 0), (10, 11, 3), cf, rot=('x', -22.5, (7.5, 3, 2)))])
        m('crystal_tip_%d' % lit, shaft(0, 4, 6) + shaft(4, 8, 4.5) + shaft(8, 12, 3) + shaft(12, 15, 1.5))
        # the socket's side block (north of the centre): a stepped plate, a claw leaning in to grip the crystal
        model('socket_side_%d' % lit, [
            box((0, 0, 0), (16, 3, 16), 'k'), box((0, 3, 5), (16, 6, 16), 'p'), box((0, 6, 11), (16, 8, 16), 'k'),
            box((6, 8, 12), (10, 18, 14.5), 'c', rot=('x', 22.5, (8, 8, 13))),
            box((6.5, 18, 13), (9.5, 22, 15), 'c', rot=('x', 45, (8, 18, 14)))],
            dict(tx, k='bronze', p='bronze_plain', c='pilaster_side'), render='solid')
        # its corner block (north-west of the centre): a lower step, a crystal shard leaning out
        model('socket_corner_%d' % lit, [box((0, 0, 0), (16, 3, 16), 'k'), box((5, 3, 5), (16, 6, 16), 'p')] +
              [box((7, 6, 7), (12, 17, 12), cf, rot=('z', 22.5, (9.5, 6, 9.5))),
               box((3, 6, 10), (6, 12, 13), cf, rot=('x', -22.5, (4.5, 6, 11.5)))],
              dict(tx, k='bronze', p='bronze_plain'), {2: gf, 3: gf} if lit else {})
    # ---- B4: marrow spawner, a 3x3x3 bone lattice cage round a lit core -------------------------------------------
    for c in (0, 1):
        tx = {'b': 'bone_blight' if c == 0 else 'bone', 'k': 'core_%d' % c, 'g': 'core_%d_glow' % c, 'p': 'bronze'}
        post = box((5, 0, 5), (10, 16, 10), 'b')
        xbrace = [box((-3, 7, 6.5), (19, 9, 8.5), 'b', rot=('z', 45, (8, 8, 7.5))),
                  box((-3, 7, 6.6), (19, 9, 8.4), 'b', rot=('z', -45, (8, 8, 7.5)))]
        # bottom layer: corner posts on footings with rails, lattice sides, the core on its socket
        model('cage_corner_low_%d' % c, [box((3, 0, 3), (12, 3, 12), 'p'), box((5, 3, 5), (10, 16, 10), 'b'),
                                         box((10, 3, 6), (16, 6, 9), 'b'), box((6, 3, 10), (9, 6, 16), 'b')], tx)
        model('cage_side_low_%d' % c, [box((0, 3, 6), (16, 6, 9), 'b'), box((0, 13, 6), (16, 16, 9), 'b')] + xbrace, tx)
        model('cage_core_low_%d' % c, [box((1, 0, 1), (15, 4, 15), 'p'), box((3, 4, 3), (13, 16, 13), 'k')], tx, {1: 'g'})
        # middle: posts, lattice, core
        model('cage_corner_mid_%d' % c, [post], tx)
        model('cage_side_mid_%d' % c, [box((0, 13, 6), (16, 16, 9), 'b')] + xbrace, tx)
        model('cage_core_mid_%d' % c, [box((3, 0, 3), (13, 16, 13), 'k')], tx, {0: 'g'})
        # top: ribs stepping in over the core, a bone cap
        model('cage_corner_top_%d' % c, [box((5, 0, 5), (10, 6, 10), 'b'), box((7, 6, 7), (12, 10, 12), 'b'),
                                         box((10, 10, 10), (16, 13, 16), 'b')], tx)
        model('cage_side_top_%d' % c, [box((0, 0, 6), (16, 3, 9), 'b'), box((3, 3, 8), (13, 7, 11), 'b'),
                                       box((5, 7, 11), (11, 10, 16), 'b')], tx)
        model('cage_core_top_%d' % c, [box((3, 0, 3), (13, 8, 13), 'k'), box((0, 10, 0), (16, 13, 16), 'b'),
                                       box((4, 13, 4), (12, 16, 12), 'b')], tx, {0: 'g'})
    # ---- B4: Font well rim (inside toward +z); corner (inside toward +x and +z) --------------------------------------
    rt = {'t': 'rim_top', 's': 'rim_side', 'g': 'pilaster_side'}
    model('well_rim', [box((0, 0, 0), (16, 8, 16), 's'), box((0, 8, 3), (16, 11, 16), {f: 't' if f == 'up' else 's' for f in FACES}),
                       box((0, 11, 7), (16, 13, 16), {f: 't' if f == 'up' else 's' for f in FACES}),
                       box((0, 10, 16), (16, 13, 18), {f: 't' if f == 'up' else 's' for f in FACES}),
                       box((0, 13, 9), (16, 13.5, 11), 'g')], rt, render='solid')
    model('well_corner', [box((0, 0, 0), (16, 8, 16), 's'),
                          box((3, 8, 3), (16, 11, 16), {f: 't' if f == 'up' else 's' for f in FACES}),
                          box((7, 11, 7), (16, 13, 16), {f: 't' if f == 'up' else 's' for f in FACES}),
                          box((7, 10, 16), (18, 13, 18), {f: 't' if f == 'up' else 's' for f in FACES}),
                          box((16, 10, 7), (18, 13, 16), {f: 't' if f == 'up' else 's' for f in FACES}),
                          box((9, 13, 9), (16, 13.5, 11), 'g'), box((9, 13, 11), (11, 13.5, 16), 'g')], rt,
          render='solid')
    # ---- B4: iris door blades (door faces +z): stepped in toward the centre (band 0 outer .. 2 inner), the grain
    # and leading edge of each turned with its sector, the raised rim with its lit studs
    for diag in (0, 1):
        for rot in (0, 90):
            for band in range(3):
                f = {'south': 't', 'west': 'e', 'east': 'e', 'up': 'e', 'down': 'e', 'north': 'e'}
                model('blade_%d_%d_%d' % (diag, rot, band), [box((0, 0, 2), (16, 16, 12 + 2.5 * band), f,
                                                                  uvrot={'south': rot})],
                      {'t': 'blade_d' if diag else 'blade', 'e': 'blade_edge'}, render='solid')
    for c in (0, 1):
        model('iris_ring_%d' % c, [box((0, 0, 0), (16, 16, 16), 'b'),
                                   box((0, 0, 16), (16, 16, 19), {'south': 'r', 'up': 'r', 'down': 'r', 'west': 'r',
                                                                  'east': 'r', 'north': None})],
              {'b': 'bronze_plain', 'r': 'iris_ring_%d' % c, 'g': 'iris_ring_%d_glow' % c}, {1: {'south': 'g'}})
    # ---- ring two: quiet vellum, spiral stair, newel, ladder, lectern, desk -----------------------------------------
    for n in ('vellum_0', 'vellum_1', 'vellum_2', 'vellum_glyph', 'vellum_blot', 'vellum_margin',
              'page_0', 'page_1', 'page_2', 'page_blot', 'page_glyph'):
        cube(n, n)
    wt = {'w': 'walnut', 'x': 'walnut_across', 'b': 'brass', 't': 'walnut_tread'}
    # a step climbing toward south (+z) as modelled: low tread at the north, high tread at the south (vanilla stairs facing south)
    model('stair_step', [box((0, 0, 0), (16, 7, 16), 'x'), box((0, 7, 8), (16, 14.5, 16), 'x'),
                         box((0, 7, 0), (16, 8.5, 8), {f: 't' if f == 'up' else 'w' for f in FACES}),
                         box((0, 14.5, 8), (16, 16, 16), {f: 't' if f == 'up' else 'w' for f in FACES}),
                         box((0, 7.5, 15.2), (16, 8.7, 16.4), 'b'), box((0, 15, 7.2), (16, 16.2, 8.4), 'b')],
          wt, render='solid')
    model('newel', [box((4, 0, 4), (12, 16, 12), 'x'), box((3.5, 0, 3.5), (12.5, 2, 12.5), 'b'),
                    box((3.5, 13, 3.5), (12.5, 15, 12.5), 'b')], wt)
    # the brass ladder against the face to its north (z 0..3), wheels at the foot
    rungs = [box((3, y, 1.5), (13, y + 1.5, 2.5), 'w') for y in (2, 6, 10, 14)]
    model('ladder', [box((1, 0, 0.5), (3, 16, 3), 'b'), box((13, 0, 0.5), (15, 16, 3), 'b')] + rungs, wt)
    model('ladder_foot', [box((1, 2, 0.5), (3, 16, 3), 'b'), box((13, 2, 0.5), (15, 16, 3), 'b'),
                          box((0.5, 0, 1), (3.5, 2.5, 4), 'k'), box((12.5, 0, 1), (15.5, 2.5, 4), 'k')] + rungs[1:],
          dict(wt, k='bronze_plain'))
    # its top: the stiles run up and hook back over the gallery rail's handrail (the rail is north, z < 0)
    model('ladder_hook', [box((1, 0, 0.5), (3, 10, 3), 'b'), box((13, 0, 0.5), (15, 10, 3), 'b'),
                          box((3, 2, 1.5), (13, 3.5, 2.5), 'w'),
                          box((1, 10, -7), (3, 12, 3), 'b'), box((13, 10, -7), (15, 12, 3), 'b'),
                          box((1, 7, -8), (3, 12, -6.5), 'b'), box((13, 7, -8), (15, 12, -6.5), 'b'),
                          box((3, 10.5, -1), (13, 11.5, 0), 'b')], wt)
    # the index-stone lectern, 2x2 and two high as the stone it replaces: a carved pedestal (four turned corner
    # blocks, inner corner at +x +z) and its head, the glyph face sloping down to the south (one model per quarter;
    # the glyph spans all four, a quarter of its texture each)
    st = {'s': 'stone', 'p': 'stone_plain', 'gl': 'relicforge:block/archivist_index',
          'gll': 'relicforge:block/archivist_index_lit', 'gg': 'relicforge:block/archivist_index_lit_glow'}
    model('lectern_base', [box((1, 0, 1), (16, 4, 16), 'p'), box((3, 4, 3), (16, 7, 16), 's'),
                           box((7, 7, 7), (16, 16, 16), 's')], st, render='solid')
    for lit in (0, 1):
        for qx in (0, 1):
            for qz in (0, 1):
                xr = (5, 16) if qx == 0 else (0, 11)
                zr = (5, 16) if qz == 0 else (0, 11)
                xs = (1, 16) if qx == 0 else (0, 15)
                zs = (1, 16) if qz == 0 else (0, 15)
                xg = (3, 16) if qx == 0 else (0, 13)
                zg = (3, 16) if qz == 0 else (0, 13)
                o = (8, 3, 16 if qz == 0 else 0)
                uv = [8 * qx, 8 * qz, 8 * qx + 8, 8 * qz + 8]
                model('lectern_head_%d%d_%d' % (qx, qz, lit), [
                    box((xr[0], 0, zr[0]), (xr[1], 3, zr[1]), 's'),
                    box((xs[0], 3, zs[0]), (xs[1], 6, zs[1]), 'p', rot=('x', 22.5, o)),
                    box((xg[0], 6, zg[0]), (xg[1], 6.6, zg[1]), {'up': 'gll' if lit else 'gl', 'north': 'p',
                                                                 'south': 'p', 'west': 'p', 'east': 'p'},
                        rot=('x', 22.5, o), uv={'up': uv})],
                    st, {2: {'up': 'gg'}} if lit else {}, render='solid')
    # the copying desk, two blocks along x (west half, east half); the writer sits to the south (+z)
    dt = {'w': 'walnut', 'x': 'walnut_across', 'sh': 'sheet', 'b': 'brass', 'gl': 'glass_0', 'i': 'ink_0',
          'v': 'vane', 'q': 'relicforge:block/archivist_quill'}
    legs = lambda x0: [box((x0, 0, 2), (x0 + 2, 11, 4), 'x'), box((x0, 0, 12), (x0 + 2, 11, 14), 'x'),
                       box((x0, 3, 4), (x0 + 2, 4.5, 12), 'x')]
    top = [box((0, 9, 3), (16, 11, 13), 'x'),
           box((0, 11, 1), (16, 13, 14), {'up': 'w', 'north': 'x', 'south': 'x', 'west': 'x', 'east': 'x',
                                          'down': 'x'}, rot=('x', 22.5, (8, 11, 8))),
           box((0, 13, 13), (16, 16, 16), 'x')]
    model('desk_w', legs(1) + top + [box((3, 13, 3), (15, 13.5, 11), {'up': 'sh', 'north': 'w', 'south': 'w',
                                                                       'west': 'w', 'east': 'w'},
                                         rot=('x', 22.5, (8, 11, 8)))], dt)
    model('desk_e', legs(13) + top + [box((1, 13, 3), (9, 13.5, 11), {'up': 'sh', 'north': 'w', 'south': 'w',
                                                                       'west': 'w', 'east': 'w'},
                                         rot=('x', 22.5, (8, 11, 8))),
                                      box((10, 16, 13.5), (13, 18.5, 15.5), 'gl'), box((10.5, 18.5, 14), (12.5, 19, 15), 'b'),
                                      box((11, 18, 14.2), (12, 29, 15), 'q', rot=('z', -22.5, (11.5, 18, 14.5))),
                                      box((11.5, 22, 14.2), (14.5, 29, 15), 'v', rot=('z', -22.5, (11.5, 18, 14.5)))],
          dt)
    # ---- ring three --------------------------------------------------------------------------------------------------
    # the gutter seam runs along z: two page halves, a 2 px groove, cross-stitches over it every 4 px
    pt = {'p': 'page_0', 'g': 'groove', 't': 'thread'}
    model('gutter', [box((0, 0, 0), (16, 14, 16), {f: 'g' if f == 'up' else 'p' for f in FACES}),
                     box((0, 14, 0), (7, 16, 16), 'p'), box((9, 14, 0), (16, 16, 16), 'p')] +
          [box((6, 14.5, z), (10, 15.2, z + 1), 't') for z in (1.5, 5.5, 9.5, 13.5)], pt, render='solid')
    # the stepped inkwell, 2x2 and three high: four turned corner blocks a layer (inner corner at +x +z): a bronze
    # foot under black glass, a brass band and stepped shoulders, the neck with its collar; a quill stood in it
    for lit in (0, 1):
        it = {'b': 'brass', 'g': 'glass_%d' % lit, 'gg': 'glass_1_glow', 'i': 'ink_%d' % lit, 'ig': 'ink_1_glow',
              'k': 'bronze', 'q': 'relicforge:block/archivist_quill', 'v': 'vane'}
        out = {'north': 'gg', 'west': 'gg', 'up': 'gg'}
        model('inkwell_foot_%d' % lit, [box((0, 0, 0), (16, 3, 16), 'k'), box((2, 3, 2), (16, 16, 16), 'g')],
              it, {1: out} if lit else {})
        model('inkwell_body_%d' % lit, [box((2, 0, 2), (16, 7, 16), 'g'), box((1.5, 7, 1.5), (16, 9, 16), 'b'),
                                        box((4, 9, 4), (16, 13, 16), 'g'), box((7, 13, 7), (16, 16, 16), 'g')],
              it, {0: out, 2: out, 3: out} if lit else {})
        model('inkwell_neck_%d' % lit, [box((9, 0, 9), (16, 6, 16), {f: 'i' if f == 'up' else 'g' for f in FACES}),
                                        box((8, 4, 8), (16, 7, 9.5), 'b'), box((8, 4, 9.5), (9.5, 7, 16), 'b')],
              it, {0: {'up': 'ig', 'north': 'gg', 'west': 'gg'}} if lit else {})
    model('inkwell_quill', [box((15, 2, 15), (17, 31, 17), 'q', rot=('z', 22.5, (16, 2, 16))),
                            box((17, 14, 15.5), (22, 31, 16.5), 'v', rot=('z', 22.5, (16, 2, 16)))],
          {'q': 'relicforge:block/archivist_quill', 'v': 'vane'})
    # the quill rack, a block of a row (rows of three, back to back): a walnut base over its lit trough, a back rail,
    # three quills slanted back 22.5 degrees, standing two blocks
    for c in (0, 1):
        qt = {'w': 'walnut', 'x': 'walnut_across', 'q': 'relicforge:block/archivist_quill', 'v': 'vane',
              'k': 'core_%d' % c, 'g': 'core_%d_glow' % c, 'b': 'brass'}
        els = [box((0, 0, 1), (16, 4, 15), 'x'), box((1, 4, 2), (15, 6.5, 7), 'k'),
               box((0, 4, 11), (16, 15, 13.5), 'x'), box((0, 15, 10.5), (16, 16.5, 14), 'b')]
        for i, x in enumerate((2.5, 8, 13.5)):
            o = (x, 4, 8)
            els.append(box((x - 1, 4, 7), (x + 1, 31, 9), 'q', rot=('x', -22.5, o)))
            els.append(box((x - 0.5, 17 + 2 * (i % 2), 9), (x + 0.5, 31, 14), 'v', rot=('x', -22.5, o)))
        model('rack_%d' % c, els, qt, {1: 'g'})
    # the wax seal: a pressed disc over four blocks (this corner's centre at +x +z), its raised mark
    for lit in (0, 1):
        wt2 = {'t': 'wax_top', 's': 'wax_side', 'm': 'mark_%d' % lit, 'mg': 'mark_1_glow'}
        tf = {f: 't' if f == 'up' else 's' for f in FACES}
        outer = [box((1, 0, 10), (3, 6, 16), tf), box((3, 0, 6), (6, 6, 16), tf), box((6, 0, 3), (10, 6, 16), tf),
                 box((10, 0, 1), (16, 6, 16), tf)]
        inner = [box((4, 6, 11), (6, 9, 16), tf), box((6, 6, 8), (11, 9, 16), tf), box((11, 6, 4), (16, 9, 16), tf)]
        mk = [box((13, 9, 8), (16, 11, 16), 'm'), box((8, 9, 13), (13, 11, 16), 'm'),
              box((9.5, 9, 9.5), (11.5, 11, 11.5), 'm')]
        model('seal_%d' % lit, outer + inner + mk, wt2, {7: 'mg', 8: 'mg', 9: 'mg'} if lit else {}, render='solid')
    # the leaf ramp (climbing toward +x like a stair facing east): a page laid at 45 degrees over stepped fill, its
    # south edge folded up
    lt = {'p': 'page_1', 'f': 'page_2'}
    model('leaf_ramp', [box((4, 0, 0), (8, 2.5, 16), 'f'), box((8, 0, 0), (12, 6.5, 16), 'f'),
                        box((12, 0, 0), (16, 10.5, 16), 'f'),
                        box((-3.31, 7.25, 0), (19.31, 8.75, 16), {f: 'p' for f in FACES}, rot=('z', 45, (8, 8, 8))),
                        box((-3.31, 8.75, 14), (19.31, 11.25, 16), 'f', rot=('z', 45, (8, 8, 8)))], lt, render='solid')
    # the page chain: a quill shaft between brass ferrules, thread loops turned 45 degrees
    model('page_chain', [box((7, 1.5, 7), (9, 14.5, 9), 'q'), box((6.5, 0, 6.5), (9.5, 1.5, 9.5), 'b'),
                         box((6.5, 14.5, 6.5), (9.5, 16, 9.5), 'b'),
                         box((5.5, 6, 7.5), (10.5, 10, 8.5), 't', rot=('y', 45, (8, 8, 8)))],
          {'q': 'relicforge:block/archivist_quill', 'b': 'brass', 't': 'thread'})
    return MODELS


# =================================================================================================================

ANGLES = {-45, -22.5, 0, 22.5, 45}


def check(models):
    """Every model: no fighting faces, every uv inside 0..16, rotations only -45..45 in 22.5 steps."""
    bad = []
    for name, m in models.items():
        els = m['elements']
        if zfight.fights(els):
            bad.append('%s: %d fighting face pairs' % (name, len(zfight.fights(els))))
        for e in els:
            r = e.get('rotation')
            if r and r['angle'] not in ANGLES:
                bad.append('%s: rotation %s' % (name, r['angle']))
            for c in e['from'] + e['to']:
                if not -16 <= c <= 32:
                    bad.append('%s: coordinate %s' % (name, c))
            for f, d in e['faces'].items():
                if not all(0 <= v <= 16 for v in d['uv']):
                    bad.append('%s: uv %s' % (name, d['uv']))
    return bad


def build(out_root):
    tdir = os.path.join(out_root, 'relicforge', 'textures', 'block')
    mdir = os.path.join(out_root, 'relicforge', 'models', 'block')
    os.makedirs(tdir, exist_ok=True)
    os.makedirs(mdir, exist_ok=True)
    tex = textures()
    for name, (base, mask, colour, animated) in tex.items():
        base.save(os.path.join(tdir, name + '.png'))
        if mask is not None:
            G.glow_from(mask, colour, animated).save(os.path.join(tdir, name + '_glow.png'))
    models = build_models()
    bad = check(models)
    if bad:
        raise SystemExit('\n'.join(bad))
    for name, m in models.items():
        with open(os.path.join(mdir, name + '.json'), 'w') as f:
            json.dump(zfight.tidy(m), f, indent=1)
    return tex, models


if __name__ == '__main__':
    t, m = build(sys.argv[1])
    print('%d textures, %d models -> %s' % (len(t), len(m), sys.argv[1]))
