#!/usr/bin/env python3
"""The Archivist's inside blocks, redone (blight/archivist-inside-design.md Region 6, B2-B7, every A answer as Jams
approved them on the blocks v2 sheets): the half of tools/gen_inside_blocks.py that draws the shaped blocks. It runs at
the end of gen_inside_blocks.main() and writes into src/main/resources (textures, models, blockstates), over the v1
blockstates of the blocks it dresses; on its own:

    python3 tools/gen_inside_blocks_v2.py

Ported from the preview tools/inside_preview/blocks_v2.py (the sheets' "after" drawings), with the changes the build
asked for: the spiral steps face the way you climb (vanilla stair FACING, the tall half toward the next step up), the
plate warmed toward brass, every shaped piece on each side a block can show (lamps, tendons, iris blades and rims are
seen from either way), and the features dressed per ring on the footprints the plans already draw.

What's in it, by question:
  B2  armour panels (a 3x3 panel cut into 9 textures; the generator picks PANEL 0..8 from the world position), the rib
      as a plain fluted column or a pilaster 4 px proud with its capital and plinth, the tendon band, a deck plate
  B3  six weighted tissue variants turned at random (blockstate weights); floor veins as raised tubes joined to their
      neighbours (multipart node + arms) in three stages (raised blue, sinking, flush gold); the crust its own block
      (chitin plates with lit cracks) and its creeping edge; the crust's scar once won back
  B4  the battery's crystal as faceted shards with a stepped tip (rings one and two), ring three's black-glass inkwell
      with its brass collar; the marrow spawner as a bone lattice cage round a lit core (ring one), a copying desk's
      walnut body (ring two), a quill rack's walnut base over its lit trough (ring three); iris blades with thickness and
      a raised rim of lit studs; the Font well's bone-stone rim; ring two's index stone as a carved lectern; ring three's
      wax seal as a pressed disc over its 3x3 with the mark raised in its middle
  B5  walnut spiral step, brass rolling ladder, vellum leaf ramp, quill-shaft page chain
  B6  quiet ruling: vellum and page floors with faint rules, margin glyphs and inkblots as rare variants, a faded margin
      rule in place of the heavy ink dash, a stitched gutter
  B7  the photophore lamp: a lens recessed in a bezelled housing, dimming with the beat
  and ring one's cysts as option A of the cyst sheet (stepped blisters): stepped domes with a lit yolk eye pulsing on
      the beat, low dark blisters at a patch's edge, the burst husk a dark hollow ringed by torn membrane shards

Every model goes through zfight, its uvs pinned inside 0..16, its rotations kept to -45..45 in 22.5 steps (check()).
"""
import json
import math
import os
import random
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen_inside_blocks as G  # noqa: E402
import zfight  # noqa: E402
from gen_inside_blocks import mix, shade, px, img, noise, smooth, empty_mask, ANNEX, WARM  # noqa: E402

P = 'archivist_'
FACES = G.FACES

# --- v2 palette ---------------------------------------------------------------------------------------------------
ARMOUR = (0x9E, 0x7C, 0x36)       # the plate: brass, darker and more metal than the tissue (value ~125 against ~200)
ARMOUR_HI = (0xF6, 0xDE, 0x96)
ARMOUR_LO = (0x44, 0x32, 0x12)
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



def crystal_c(charge, side):
    """The battery's crystal at a charge 0..3: tall facets (dark lines every 8 px), a fracture across them; smoky when
    spent, its charge glowing up through it in amber as it fills (a glow mask from charge 1)."""
    im = img()
    mask = empty_mask()
    n = noise(311 + side)
    base = mix(CRYSTAL_DARK, CRYSTAL_LIT, [0.0, 0.45, 0.75, 1.0][charge])
    strength = [0.0, 0.35, 0.6, 1.0][charge]
    for y in range(16):
        for x in range(16):
            f = x % 8
            k = [0.7, 1.25, 1.12, 1.02, 0.95, 0.9, 0.86, 0.8][f] + 0.04 * n[y][x]
            c = shade(base, k)
            if (x + 2 * y + side * 5) % 19 == 0:
                c = shade(base, 1.45)
            if charge == 0 and f in (1, 2):
                c = mix(c, (0x8A, 0x92, 0xB8), 0.55 if f == 1 else 0.3)
            if charge:
                mask[y][x] = strength * (0.55 + 0.4 * (f in (1, 2)) - 0.1 * y / 15)
            im.putpixel((x, y), px(c))
    return im, mask if charge else None


def plate_top():
    """Plate laid as a deck (a gallery's floor, a canopy's roof): the armour's brushed metal, a seam on two edges so a
    floor of it reads as laid plates, a rivet at a corner."""
    im = img()
    n = noise(503)
    rng = random.Random(504)
    grain = [rng.uniform(-1, 1) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.04 * grain[y] + 0.02 * n[y][x] + 0.08 * math.cos((x + y - 14) / 9.0)
            if x == 0 or y == 0:
                k = 0.55
            elif x == 1 or y == 1:
                k = 1.3
            elif x == 15 or y == 15:
                k = 0.78
            im.putpixel((x, y), px(shade(ARMOUR, k)))
    for (rx, ry) in ((3, 3), (12, 12)):
        im.putpixel((rx, ry), px(ARMOUR_HI))
        im.putpixel((rx + 1, ry + 1), px(ARMOUR_LO))
    return im


def gutter_top():
    """A gutter's bed seen from above: the page's two halves meeting in a shadowed groove down the middle (along v),
    cross-stitches of red thread over it every 4 px."""
    im = paper(PAGE2, 487, 8)
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5)
            if d < 1.5:
                im.putpixel((x, y), px(shade(mix(PAGE2, (0x8A, 0x7C, 0x66), 0.7), 0.8)))
            elif d < 2.5:
                im.putpixel((x, y), px(shade(PAGE2, 0.86)))
    for y0 in (1, 5, 9, 13):
        for i in range(4):
            im.putpixel((6 + i, y0 + (i if i < 2 else 3 - i)), px(shade(THREAD, 1.1 if i % 2 else 0.9)))
    return im


def textures():
    t = {}

    def add(name, im, mask=None, colour=None, animated=False):
        t[P + name] = (im, mask, colour, animated)

    cv = panel_canvas(501)
    for j in range(3):
        for i in range(3):
            add('panel_%d' % (j * 3 + i), cv.crop((i * 16, j * 16, i * 16 + 16, j * 16 + 16)))
    add('plate_top', plate_top())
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
    for c in range(4):
        for side in (0, 1):
            b, m = crystal_c(c, side)
            add('crystal_%d_%d' % (c, side), b, m, WARM if c else None, False)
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
    add('photophore_lens', b, [[v * 0.6 for v in r] for r in m], WARM, True)    # dimming with the beat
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
    # ring three
    for v in range(3):
        add('page_%d' % v, paper(PAGE2, 481 + v, 8))
    add('page_blot', paper(PAGE2, 484, 8, blot=True))
    add('page_glyph', paper(PAGE2, 485, 8, glyph=True))
    add('page_margin', paper(PAGE2, 486, 8, margin=True))
    add('gutter', gutter_top())
    add('thread', thread())
    for c in range(4):
        b, m = glass(c >= 2)
        if m is not None and c == 2:
            m = [[v * 0.6 for v in r] for r in m]
        add('glass_%d' % c, b, m, WARM if c >= 2 else None)
    add('wax_top', wax2(0, 1)[0])
    add('wax_side', wax2(0, 0)[0])
    for lit in (0, 1):
        b, m = mark(lit)
        add('mark_%d' % lit, b, m, G.MARK if lit else None)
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


# --- turning elements: a part modelled on the south (+z) side copied round to the other three ------------------------

TURN = {'south': 'west', 'west': 'north', 'north': 'east', 'east': 'south', 'up': 'up', 'down': 'down'}


def turn(e, quarter):
    """An element turned a quarter turn clockwise seen from above (as a blockstate y = 90 turns it), quarter times.
    Only for unrotated elements."""
    for _ in range(quarter % 4):
        f, t = e['from'], e['to']
        e = dict(e, **{'from': [16 - t[2], f[1], f[0]], 'to': [16 - f[2], t[1], t[0]],
                       'faces': {TURN[k]: v for k, v in e['faces'].items()}})
        for k, v in e['faces'].items():
            if 'cullface' in v:
                v['cullface'] = TURN[v['cullface']]
    return e


def round4(els, glow=None):
    """A set of elements on the south side copied to all four sides; glow {index: {face: key}} follows them round."""
    out, g = [], {}
    for q in range(4):
        for i, e in enumerate(els):
            if glow and i in glow:
                gi = glow[i]
                faces = gi if isinstance(gi, dict) else {f: gi for f in e['faces']}
                tf = dict(faces)
                for _ in range(q):
                    tf = {TURN[k]: v for k, v in tf.items()}
                g[len(out)] = tf
            out.append(turn(json.loads(json.dumps(e)), q))
    return out, g


def sided(tex_faces):
    """{face: key} from a short spec: 'up' / 'side' / 'down' keys allowed."""
    out = {}
    for f in FACES:
        if f in tex_faces:
            out[f] = tex_faces[f]
        elif f in ('north', 'south', 'west', 'east') and 'side' in tex_faces:
            out[f] = tex_faces['side']
        elif 'all' in tex_faces:
            out[f] = tex_faces['all']
    return out


STEP_Y = {'south': 0, 'west': 90, 'north': 180, 'east': 270}       # a model facing south (+z) turned to face d
EAST_Y = {'east': 0, 'south': 90, 'west': 180, 'north': 270}       # a model facing east (+x) turned to face d
ARM_Y = {'north': 0, 'east': 90, 'south': 180, 'west': 270}        # a north-pointing part turned toward d


def build_models():
    # ---- B2: the armour panels: one model per place in the 3x3 panel; the faces whose u runs against +x / +z
    # (north, east) take the mirrored column so every face reads its panel the right way round ----------------------
    for p in range(9):
        j, i = divmod(p, 3)
        fc = {'south': 'a', 'west': 'a', 'north': 'm', 'east': 'm', 'up': 't', 'down': 't'}
        model('plate_panel_%d' % p, [box((0, 0, 0), (16, 16, 16), fc)],
              {'a': 'panel_%d' % (j * 3 + i), 'm': 'panel_%d' % (j * 3 + 2 - i), 't': 'plate_top'}, render='solid')
    # the rib: a plain fluted column, or a pilaster standing 4 px proud toward the room (south as modelled)
    model('rib_plain', [box((0, 0, 0), (16, 16, 16), sided({'side': 'face', 'up': 'side', 'down': 'side'}))],
          {'face': 'pilaster', 'side': 'pilaster_side'}, render='solid')
    model('pilaster', [box((0, 0, 0), (16, 16, 16), 'back'),
                       box((3, 0, 16), (13, 16, 20), {'south': 'face', 'west': 'side', 'east': 'side', 'up': 'side',
                                                      'down': 'side'}, cull=False)],
          {'back': 'bronze_plain', 'face': 'pilaster', 'side': 'pilaster_side'}, render='solid')
    model('pilaster_cap', [box((0, 0, 0), (16, 16, 16), 'back'),
                           box((3, 0, 16), (13, 8, 20), {'south': 'face', 'west': 'side', 'east': 'side', 'down': 'side'}, cull=False),
                           box((1, 8, 16), (15, 11, 22), 'cap', cull=False), box((0, 11, 16), (16, 16, 23), 'cap', cull=False)],
          {'back': 'bronze_plain', 'face': 'pilaster', 'side': 'pilaster_side', 'cap': 'bronze'}, render='solid')
    model('pilaster_base', [box((0, 0, 0), (16, 16, 16), 'back'),
                            box((0, 0, 16), (16, 5, 23), 'cap', cull=False), box((1, 5, 16), (15, 8, 22), 'cap', cull=False),
                            box((3, 8, 16), (13, 16, 20), {'south': 'face', 'west': 'side', 'east': 'side', 'up': 'side'}, cull=False)],
          {'back': 'bronze_plain', 'face': 'pilaster', 'side': 'pilaster_side', 'cap': 'bronze'}, render='solid')
    # the tendon band: a braided cord standing 2.5 px proud of a bronze bed, on the sides that face the room (the plan
    # says which: Looks.bandSides), so it turns corners cleanly: at an outside corner (two neighbouring sides open) a
    # corner piece fills the notch between the two cords, mitring them; at an inside corner the two runs meet in front
    # of the corner block, the east/west cords a hair lower than the north/south ones so where they cross they don't
    # share a plane. A clamp every third block of a straight run (never on a corner), inside its block's edges.
    # Multipart (tendon_states): the bed, a side per open side, a clamp per open side, a corner per open pair.
    model('tendon_bed', [box((0, 0, 0), (16, 16, 16), 'back')], {'back': 'bronze'})
    for st, g in (('', 'tendon'), ('_won', 'tendon_won')):
        tex = {'cord': g, 'g': g + '_glow'}
        for name, y0, y1 in (('tendon_side', 4, 12), ('tendon_side_x', 4.03, 11.97)):
            model(name + st, [box((0, y0, 16), (16, y1, 18.5), {'south': 'cord', 'up': 'cord', 'down': 'cord'}, cull=False)],
                  tex, {0: {'south': 'g', 'up': 'g'}})
        # the corner piece (modelled at the south-west corner: south and west open), its glow a step proud of the
        # sides' glow where the two meet
        els = [box((-2.5, 4, 16), (0, 12, 18.5), {'south': 'cord', 'west': 'cord', 'up': 'cord', 'down': 'cord'}, cull=False)]
        over = {'from': [-2.55, 3.98, 15.95], 'to': [0.05, 12.05, 18.55], 'shade': False,
                'forge_data': {'block_light': 15, 'sky_light': 15},
                'faces': {f: {'texture': '#g'} for f in ('south', 'west', 'up')}}
        model('tendon_corner' + st, els + [over], tex)
    model('tendon_clamp', [box((0, 2.5, 16.5), (4, 13.5, 19.5), {'south': 'clamp', 'up': 'clamp', 'down': 'clamp', 'west': 'clamp', 'east': 'clamp'}, cull=False),
                           box((0.5, 6.5, 19.5), (3.5, 9.5, 20.5), 'stud', cull=False)],
          {'clamp': 'bronze', 'stud': 'pilaster_side'})
    # ---- B7: the photophore: a lens recessed in a bezelled housing, on every side (lamps stand in walls, ribs, shelves
    # and decks) -----------------------------------------------------------------------------------------------------
    side = [box((1, 1, 16), (15, 3, 19), 'bez', cull=False), box((1, 13, 16), (15, 15, 19), 'bez', cull=False),
            box((1, 3, 16), (3, 13, 19), 'bez', cull=False), box((13, 3, 16), (15, 13, 19), 'bez', cull=False),
            box((3.5, 3.5, 16), (12.5, 12.5, 17), {'south': 'lens'}, cull=False),
            box((0, 0, 16), (2, 2, 19.5), 'clamp', cull=False), box((14, 0, 16), (16, 2, 19.5), 'clamp', cull=False),
            box((0, 14, 16), (2, 16, 19.5), 'clamp', cull=False), box((14, 14, 16), (16, 16, 19.5), 'clamp', cull=False)]
    els, glow = round4(side, {4: {'south': 'g'}})
    model('photophore', [box((0, 0, 0), (16, 16, 16), sided({'side': 'back', 'up': 'lens', 'down': 'back'}))] + els,
          {'back': 'bronze', 'bez': 'bronze', 'lens': 'photophore_lens', 'clamp': 'pilaster_side', 'g': 'photophore_lens_glow'},
          {0: {'up': 'g'}, **{i + 1: v for i, v in glow.items()}})
    # ---- B3: tissue, veins, crust -------------------------------------------------------------------------------------
    for v in range(6):
        cube('tissue_%d' % v, 'tissue_%d' % v)
    H = (4, 2, 0.6)
    for s in range(3):
        h = H[s]
        w = 2 if s < 2 else 1          # arm half-width
        nw = 3 if s < 2 else 1.5       # node half-width
        tex = {'skin': 'tube_skin_%d' % s, 'top': 'tube_top_%d' % s, 'g': 'tube_top_%d_glow' % s, 'floor': 'tissue_0'}
        tf = {'up': 'top', 'north': 'skin', 'south': 'skin', 'west': 'skin', 'east': 'skin'}
        model('vein_node_%d' % s, [box((0, 0, 0), (16, 16, 16), 'floor'),
                                   box((8 - nw, 16, 8 - nw), (8 + nw, 16 + h + (0.5 if s < 2 else 0.2), 8 + nw), tf)],
              tex, {1: {'up': 'g'}})
        # an arm toward north (-z); the others are this turned by the blockstate (multipart)
        model('vein_arm_%d' % s, [box((8 - w, 16, 0), (8 + w, 16 + h, 8 - nw), {'up': 'top', 'west': 'skin', 'east': 'skin', 'north': 'skin'})],
              tex, {0: {'up': 'g'}})
        # where the floor steps, as redstone dust goes up blocks (Looks.veinLinks): the vein north of this one lies a
        # block or more higher, and the tube climbs that block's face from its arm to the top edge, pressed against the
        # face in the air over this block (its top a hair under 32 so the glow overlay stays in bounds)...
        model('vein_climb_%d' % s, [box((8 - w, 16 + h, 0), (8 + w, 31.96, h), {'south': 'top', 'west': 'skin', 'east': 'skin', 'up': 'top'}, cull=False)],
              tex, {0: {'south': 'g', 'up': 'g'}})
        # ...and the vein north of this one lies lower: this one's arm runs on over its edge onto that climb's top
        model('vein_lip_%d' % s, [box((8 - w, 16, -h), (8 + w, 16 + h, 8 - nw), {'up': 'top', 'west': 'skin', 'east': 'skin', 'north': 'skin'}, cull=False)],
              tex, {0: {'up': 'g'}})
        # a step two or more high: the climb goes on up its face in the air cells over the lower vein (archivist_vein_wall),
        # one piece per face it lies on, modelled on the north face
        model('vein_wall_%d' % s, [box((8 - w, 0, 0), (8 + w, 16, h), {'south': 'top', 'west': 'skin', 'east': 'skin'}, cull=False)],
              dict(tex, particle=T('tube_top_%d' % s)), {0: {'south': 'g'}})
    for s in range(2):
        tex = {'f': 'crust_side', 'p': 'crust_%d' % s, 'g': 'crust_%d_glow' % s, 's': 'crust_side'}
        pt = {'up': 'p', 'north': 's', 'south': 's', 'west': 's', 'east': 's'}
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
    # ---- B4: the battery's crystal (rings one and two): each block of its shell a shard, two prisms crossed at 22.5
    # degrees, a smaller one leaning out; its top layer stepping to a point. Its core stays the lit column inside ------
    for c in range(4):
        tx = {'a': 'crystal_%d_0' % c, 'b': 'crystal_%d_1' % c}
        if c:
            tx.update({'ga': 'crystal_%d_0_glow' % c, 'gb': 'crystal_%d_1_glow' % c})
        cf = {'north': 'a', 'south': 'b', 'west': 'b', 'east': 'a', 'up': 'a', 'down': 'a'}
        gf = {'north': 'ga', 'south': 'gb', 'west': 'gb', 'east': 'ga', 'up': 'ga'}

        def shaft(y0, y1, w, cx=8, cz=8):
            return [box((cx - w, y0, cz - w), (cx + w, y1, cz + w), cf, rot=('y', 22.5, (cx, 8, cz))),
                    box((cx - w + 0.5, y0, cz - w + 0.5), (cx + w - 0.5, y1, cz + w - 0.5), cf, rot=('y', -22.5, (cx, 8, cz)))]

        def m(name, els):
            model(name, els, tx, {i: gf for i in range(len(els))} if c else {})

        m('crystal_shard_%d' % c, shaft(0, 16, 6) + [box((5, 3, 0), (10, 11, 3), cf, rot=('x', -22.5, (7.5, 3, 2)))])
        m('crystal_tip_%d' % c, shaft(0, 4, 6) + shaft(4, 8, 4.5) + shaft(8, 12, 3) + shaft(12, 15, 1.5))
    # ring three's inkwell: black glass, the Font glowing in it as it's charged; its top layer under a brass collar
    for c in range(4):
        # the Font shows from charge 2: below that the glass is dark, with no glow texture to name
        it = {'g': 'glass_%d' % c, **({'gg': 'glass_%d_glow' % c} if c >= 2 else {}), 'b': 'brass'}
        glow = {0: {f: 'gg' for f in ('north', 'south', 'west', 'east', 'up')}} if c >= 2 else {}
        model('inkwell_glass_%d' % c, [box((0, 0, 0), (16, 16, 16), 'g')], it, glow)
        band = [box((0, 10, 16), (16, 12.5, 16.6), {'south': 'b', 'up': 'b', 'down': 'b'}, cull=False)]
        bels, _ = round4(band)
        model('inkwell_collar_%d' % c, [box((0, 0, 0), (16, 16, 16), 'g')] + bels, it, glow)
    # ---- B4: the marrow spawner (ring one): a bone lattice cage round a lit core, each block of its mound a cage ------
    for c in (0, 1):
        tx = {'b': 'bone_blight' if c == 0 else 'bone', 'k': 'core_%d' % c, 'g': 'core_%d_glow' % c}
        frame = [box((x, 0, z), (x + 2.5, 16, z + 2.5), 'b') for x in (0, 13.5) for z in (0, 13.5)]
        frame += [box((2.5, y, 0), (13.5, y + 2.5, 2.5), 'b') for y in (0, 13.5)]
        frame += [box((2.5, y, 13.5), (13.5, y + 2.5, 16), 'b') for y in (0, 13.5)]
        frame += [box((0, y, 2.5), (2.5, y + 2.5, 13.5), 'b') for y in (0, 13.5)]
        frame += [box((13.5, y, 2.5), (16, y + 2.5, 13.5), 'b') for y in (0, 13.5)]
        # braces 20.4 long (photo booth 2026-12-07: at 22 their tips poked out past the frame's corners)
        braces = [box((-2.2, 7, 0.5), (18.2, 9, 2), 'b', rot=('z', 45, (8, 8, 1.25))),
                  box((-2.2, 7, 14), (18.2, 9, 15.5), 'b', rot=('z', -45, (8, 8, 14.75))),
                  box((0.5, 7, -2.2), (2, 9, 18.2), 'b', rot=('x', 45, (1.25, 8, 8))),
                  box((14, 7, -2.2), (15.5, 9, 18.2), 'b', rot=('x', -45, (14.75, 8, 8)))]
        els = frame + braces + [box((4, 4, 4), (12, 12, 12), 'k')]
        model('cage_%d' % c, els, tx, {len(els) - 1: 'g'})
        els = [box((x, 0, z), (x + 2.5, 16, z + 2.5), 'b') for x in (0, 13.5) for z in (0, 13.5)]
        els += [box((3, 0, 3), (13, 16, 13), 'k')]
        model('cage_core_%d' % c, els, tx, {len(els) - 1: 'g'})
    # ring two's spawner is a copying desk: its body walnut legs and rails under the desk's top
    wt = {'w': 'walnut', 'x': 'walnut_across', 'b': 'brass', 't': 'walnut_tread'}
    legs = [box((x, 0, z), (x + 2.5, 16, z + 2.5), 'x') for x in (0.5, 13) for z in (0.5, 13)]
    legs += [box((3, 12.5, 1), (13, 15.5, 2.5), 'w'), box((3, 12.5, 13.5), (13, 15.5, 15), 'w'),
             box((1, 12.5, 3), (2.5, 15.5, 13), 'w'), box((13.5, 12.5, 3), (15, 15.5, 13), 'w'),
             box((3, 3, 7), (13, 4.5, 9), 'x')]
    model('desk_body', legs, wt)
    # ring three's spawner is a quill rack: a walnut base, its lit trough in the top (the quills stand on it)
    for c in (0, 1):
        qt = {'w': 'walnut', 'x': 'walnut_across', 'k': 'core_%d' % c, 'g': 'core_%d_glow' % c, 'b': 'brass'}
        model('rack_base_%d' % c, [box((0, 0, 0), (16, 13, 16), sided({'side': 'x', 'up': 'w', 'down': 'w'})),
                                   box((0, 13, 0), (16, 16, 2.5), 'w'), box((0, 13, 13.5), (16, 16, 16), 'w'),
                                   box((0, 13, 2.5), (2.5, 16, 13.5), 'w'), box((13.5, 13, 2.5), (16, 16, 13.5), 'w'),
                                   box((2.5, 13, 2.5), (13.5, 14.5, 13.5), {'up': 'k'}),
                                   box((0, 15.5, 6), (16, 16.5, 7.5), 'b', cull=False)],
              qt, {5: {'up': 'g'}})
    # ---- B4: the Font well's rim (pale bone-stone, a gold inlay on its top) and the iris door ----------------------------
    model('well_rim_stone', [box((0, 0, 0), (16, 16, 16), sided({'side': 's', 'up': 't', 'down': 's'}))],
          {'s': 'rim_side', 't': 'rim_top'}, render='solid')
    # the iris's blades (a door's face looks along x): a flush leaf, and the alternate leaf standing 3 px proud of both
    # faces so the blades read as overlapping leaves with thickness
    model('blade_flush', [box((0, 0, 0), (16, 16, 16), sided({'west': 't', 'east': 't', 'all': 'e'}))],
          {'t': 'blade', 'e': 'blade_edge'}, render='solid')
    pf = {'north': 'e', 'south': 'e', 'up': 'e', 'down': 'e'}
    model('blade_proud', [box((0, 0, 0), (16, 16, 16), sided({'west': 't', 'east': 't', 'all': 'e'})),
                          box((-3, 0, 0), (0, 16, 16), dict(pf, west='t'), cull=False),
                          box((16, 0, 0), (19, 16, 16), dict(pf, east='t'), cull=False)],
          {'t': 'blade_d', 'e': 'blade_edge'}, render='solid')
    for c in (0, 1):
        rf = {'north': 's', 'south': 's', 'up': 's', 'down': 's'}
        model('iris_ring_%d' % c, [box((0, 0, 0), (16, 16, 16), 'b'),
                                   box((-3, 0, 0), (0, 16, 16), dict(rf, west='r'), cull=False),
                                   box((16, 0, 0), (19, 16, 16), dict(rf, east='r'), cull=False)],
              {'b': 'bronze_plain', 's': 'bronze', 'r': 'iris_ring_%d' % c, 'g': 'iris_ring_%d_glow' % c},
              {1: {'west': 'g'}, 2: {'east': 'g'}})
    # ---- B6: quiet ruling: vellum and page floors, the margin rules, the gutter's seam -------------------------------
    for n in ('vellum_0', 'vellum_1', 'vellum_2', 'vellum_glyph', 'vellum_blot', 'vellum_margin',
              'page_0', 'page_1', 'page_2', 'page_blot', 'page_glyph', 'page_margin'):
        cube(n, n)
    model('gutter', [box((0, 0, 0), (16, 16, 16), sided({'up': 'g', 'all': 'p'}))], {'g': 'gutter', 'p': 'page_0'},
          render='solid')
    # ---- B5: ring two's ways up --------------------------------------------------------------------------------------
    # a walnut step climbing toward south (+z) as modelled (vanilla stairs facing south: the tall half to the south)
    model('stair_step', [box((0, 0, 0), (16, 7, 16), 'x'), box((0, 7, 8), (16, 14.5, 16), 'x'),
                         box((0, 7, 0), (16, 8.5, 8), {f: 't' if f == 'up' else 'w' for f in FACES}),
                         box((0, 14.5, 8), (16, 16, 16), {f: 't' if f == 'up' else 'w' for f in FACES}),
                         box((0, 7.5, -0.4), (16, 8.7, 0.8), 'b', cull=False), box((0, 15, 7.2), (16, 16.2, 8.4), 'b', cull=False)],
          wt, render='solid')
    # the brass ladder against the face to its north (z 0..3), walnut rungs (vanilla ladders facing south)
    rungs = [box((3, y, 1.5), (13, y + 1.5, 2.5), 'w') for y in (2, 6, 10, 14)]
    model('ladder', [box((1, 0, 0.5), (3, 16, 3), 'b'), box((13, 0, 0.5), (15, 16, 3), 'b')] + rungs, wt)
    # the index stone as a carved lectern: its pedestal and its head, the glyph on the slanted face
    st = {'s': 'stone', 'p': 'stone_plain', 'gl': V1('index'), 'gll': V1('index_lit'), 'gg': V1('index_lit_glow')}
    model('lectern_base', [box((0, 0, 0), (16, 3, 16), 'p'), box((1, 3, 1), (15, 5, 15), 's'),
                           box((3, 5, 3), (13, 14, 13), 's'), box((2, 14, 2), (14, 16, 14), 'p')], st, render='solid')
    for lit in (0, 1):
        model('lectern_head_%d' % lit, [
            box((2, 0, 2), (14, 4, 14), 'p'),
            box((0.5, 4, 1), (15.5, 7, 15), 'p', rot=('x', 22.5, (8, 4, 8))),
            box((1.5, 7, 2), (14.5, 7.6, 14), {'up': 'gll' if lit else 'gl', 'north': 'p', 'south': 'p', 'west': 'p', 'east': 'p'},
                rot=('x', 22.5, (8, 4, 8)), uv={'up': [0, 0, 16, 16]}),
            box((0.5, 7, 13.5), (15.5, 9, 15.5), 'p', rot=('x', 22.5, (8, 4, 8)))],
            st, {2: {'up': 'gg'}} if lit else {}, render='solid')
    # ---- ring three --------------------------------------------------------------------------------------------------
    # a seal: a pressed disc of wax over a 3x3 of blocks round its middle, its mark raised there (lit once poured).
    # Pieces: the middle; an edge (its outer side north as modelled); a corner (outer north and west)
    for lit in (0, 1):
        wt2 = {'t': 'wax_top', 's': 'wax_side', 'm': 'mark_%d' % lit, 'mg': 'mark_1_glow'}
        tf = {f: 't' if f == 'up' else 's' for f in FACES}
        g = {}
        els = [box((0, 0, 0), (16, 13, 16), tf), box((2, 13, 2), (14, 14.5, 14), tf),
               box((7, 14.5, 2.5), (9, 16, 13.5), 'm'), box((2.5, 14.5, 7), (7, 16, 9), 'm'), box((9, 14.5, 7), (13.5, 16, 9), 'm')]
        if lit:
            g = {2: 'mg', 3: 'mg', 4: 'mg'}
        model('seal_middle_%d' % lit, els, wt2, g, render='solid')
        model('seal_edge_%d' % lit, [box((0, 0, 0), (16, 3, 16), tf), box((0, 3, 2), (16, 9, 16), tf),
                                     box((0, 9, 4), (16, 12, 16), tf), box((0, 12, 9), (16, 13, 16), tf),
                                     box((0, 13, 13), (16, 14.5, 16), tf)], wt2, render='solid')
        model('seal_corner_%d' % lit, [box((0, 0, 0), (16, 3, 16), tf), box((7, 3, 3), (16, 9, 16), tf),
                                       box((3, 3, 7), (7, 9, 16), tf), box((9, 9, 7), (16, 12, 16), tf),
                                       box((7, 9, 9), (9, 12, 16), tf), box((12, 12, 12), (16, 13, 16), tf)], wt2, render='solid')
    # the leaf ramp (climbing toward +x like a stair facing east): a page laid at 45 degrees over stepped fill, its
    # south edge folded up
    lt = {'p': 'page_1', 'f': 'page_2'}
    model('leaf_ramp', [box((0, 0, 0), (16, 2, 16), 'f'), box((4, 2, 0), (8, 2.5, 16), 'f'), box((8, 2, 0), (12, 6.5, 16), 'f'),
                        box((12, 2, 0), (16, 10.5, 16), 'f'),
                        box((-3.31, 7.25, 0.1), (19.31, 8.75, 15.9), {f: 'p' for f in FACES}, rot=('z', 45, (8, 8, 8))),  # inside the rail
                        box((-3.31, 8.75, 14), (19.31, 11.25, 16), 'f', rot=('z', 45, (8, 8, 8)))], lt, render='solid')
    # the page chain: a quill shaft between brass ferrules, a thread loop turned 45 degrees
    model('page_chain', [box((7, 1.5, 7), (9, 14.5, 9), 'q'), box((6.5, 0, 6.5), (9.5, 1.5, 9.5), 'b'),
                         box((6.5, 14.5, 6.5), (9.5, 16, 9.5), 'b'),
                         box((5.5, 6, 7.5), (10.5, 10, 8.5), 't', rot=('y', 45, (8, 8, 8)))],
          {'q': V1('quill'), 'b': 'brass', 't': 'thread'})
    return MODELS


# =================================================================================================================
# blockstates
# =================================================================================================================

def ref(name):
    return 'relicforge:block/' + P + name


def turns(name, weights=None, ys=(0, 90, 180, 270)):
    """Random variants of a model turned each way (a floor that shouldn't tile)."""
    return [dict({'model': ref(name)}, **({'y': y} if y else {})) for y in ys]


def weighted(pairs, ys=(0, 90, 180, 270)):
    out = []
    for name, w in pairs:
        for y in ys:
            v = {'model': ref(name), 'weight': w}
            if y:
                v['y'] = y
            out.append(v)
    return out


def b(v):
    return 'true' if v else 'false'


def tendon_states():
    """The wall band (archivist_vein): its bed, then per open side its cord and (clamped) its clamp, per open pair of
    neighbouring sides a corner piece."""
    parts = [{'apply': {'model': ref('tendon_bed')}}]
    for c in (0, 1):
        st = '_won' if c else ''
        for d, y in STEP_Y.items():
            name = 'tendon_side_x' if d in ('east', 'west') else 'tendon_side'
            a = {'model': ref(name + st)}
            if y:
                a['y'] = y
            parts.append({'when': {'cleansed': b(c), d: 'true'}, 'apply': a})
        # the corner modelled for south + west; a quarter turn takes it to west + north, and so on
        for (d1, d2), y in ((('south', 'west'), 0), (('west', 'north'), 90), (('north', 'east'), 180), (('east', 'south'), 270)):
            a = {'model': ref('tendon_corner' + st)}
            if y:
                a['y'] = y
            parts.append({'when': {'cleansed': b(c), d1: 'true', d2: 'true'}, 'apply': a})
    for d, y in STEP_Y.items():
        a = {'model': ref('tendon_clamp')}
        if y:
            a['y'] = y
        parts.append({'when': {'clamp': 'true', d: 'true'}, 'apply': a})
    return {'multipart': parts}


def blockstates():
    """block -> blockstate json, for every block the redo dresses."""
    S = {}
    S['archivist_tissue'] = {'variants': {
        'variant=0': weighted([('tissue_0', 30), ('tissue_1', 22), ('tissue_2', 18), ('tissue_3', 8), ('tissue_4', 6), ('tissue_5', 4)]),
        'variant=1': weighted([('tissue_4', 40), ('tissue_1', 20), ('tissue_0', 20), ('tissue_5', 10)]),
        'variant=2': weighted([('tissue_3', 40), ('tissue_2', 25), ('tissue_0', 20), ('tissue_5', 10)])}}
    S['archivist_crust'] = {'variants': {'stage=%d' % s: turns('crust_%d' % s) for s in range(3)}}
    S['archivist_crust_edge'] = {'variants': {'stage=0': turns('crust_edge_0'), 'stage=1': turns('crust_edge_1'),
                                              'stage=2': turns('tissue_0')}}
    S['archivist_vein'] = tendon_states()
    # the floor tube: its node, an arm toward each side it meets a vein on (InsideBlocks.VeinSide): flat or up a step, a
    # climb up the face where it meets a higher vein, the arm run on over the edge (a lip) where it meets a lower one
    parts = []
    walls = []
    for s in range(3):
        parts.append({'when': {'stage': str(s)}, 'apply': {'model': ref('vein_node_%d' % s)}})
        for d, y in ARM_Y.items():
            for piece, when in (('arm', 'side|up'), ('climb', 'up'), ('lip', 'down')):
                a = {'model': ref('vein_%s_%d' % (piece, s))}
                if y:
                    a['y'] = y
                parts.append({'when': {'stage': str(s), d: when}, 'apply': a})
            a = {'model': ref('vein_wall_%d' % s)}
            if y:
                a['y'] = y
            walls.append({'when': {'stage': str(s), d: 'true'}, 'apply': a})
    S['archivist_vein_tube'] = {'multipart': parts}
    S['archivist_vein_wall'] = {'multipart': walls}
    S['archivist_plate'] = {'variants': {'panel=%d' % p: {'model': ref('plate_panel_%d' % p)} for p in range(9)}}
    rib = {}
    for d, y in STEP_Y.items():
        rib['facing=%s,part=0' % d] = {'model': ref('rib_plain')}
        for part, name in ((1, 'pilaster'), (2, 'pilaster_cap'), (3, 'pilaster_base')):
            v = {'model': ref(name)}
            if y:
                v['y'] = y
            rib['facing=%s,part=%d' % (d, part)] = v
    S['archivist_plate_rib'] = {'variants': rib}
    S['archivist_lamp'] = {'variants': {'': {'model': ref('photophore')}}}
    S['archivist_iris_blade'] = {'variants': {'blade=0': {'model': ref('blade_flush')}, 'blade=1': {'model': ref('blade_proud')}}}
    S['archivist_iris_rim'] = {'variants': {'open=false': {'model': ref('iris_ring_0')}, 'open=true': {'model': ref('iris_ring_1')}}}
    shell = {}
    for c in range(4):
        for ring in (1, 2, 3):
            for tip in (0, 1):
                if ring == 3:
                    name = ('inkwell_collar_%d' if tip else 'inkwell_glass_%d') % c
                else:
                    name = ('crystal_tip_%d' if tip else 'crystal_shard_%d') % c
                shell['charge=%d,ring=%d,tip=%s' % (c, ring, b(tip))] = {'model': ref(name)}
    S['archivist_battery_shell'] = {'variants': shell}
    marrow, core_ = {}, {}
    for c in (0, 1):
        for ring in (1, 2, 3):
            marrow['cleansed=%s,ring=%d' % (b(c), ring)] = {'model': ref(['cage_%d' % c, 'desk_body', 'rack_base_%d' % c][ring - 1])}
            core_['cleansed=%s,ring=%d' % (b(c), ring)] = {'model': ref('cage_core_%d' % c)}
    S['archivist_marrow'] = {'variants': marrow}
    S['archivist_marrow_core'] = {'variants': core_}
    S['archivist_well_rim'] = {'variants': {'': {'model': ref('well_rim_stone')}}}
    S['archivist_vellum'] = {'variants': {
        'page=false': weighted([('vellum_0', 40), ('vellum_1', 30), ('vellum_2', 24), ('vellum_glyph', 3), ('vellum_blot', 2)], (0, 180)),
        'page=true': weighted([('page_0', 46), ('page_1', 46), ('page_glyph', 4), ('page_blot', 3)], (0, 180))}}
    S['archivist_ink'] = {'variants': {'look=0': {'model': V1('ink')}, 'look=1': turns('vellum_margin', ys=(0, 180)),
                                       'look=2': turns('page_margin', ys=(0, 180)), 'look=3': {'model': ref('gutter')}}}
    idx = {}
    for lit in (0, 1):
        idx['lit=%s,part=0' % b(lit)] = {'model': V1('index_lit' if lit else 'index')}
        idx['lit=%s,part=1' % b(lit)] = {'model': ref('lectern_base')}
        idx['lit=%s,part=2' % b(lit)] = {'model': ref('lectern_head_%d' % lit)}
        idx['lit=%s,part=3' % b(lit)] = {'model': V1('index_lit' if lit else 'index')}
    S['archivist_index'] = {'variants': idx}
    for lit, blk in ((0, 'archivist_wax'), (1, 'archivist_wax_lit')):
        v = {'piece=0': {'model': V1('wax_lit' if lit else 'wax')}}
        for p in range(9):
            dl, dz = p // 3 - 1, p % 3 - 1
            if dl == 0 and dz == 0:
                m = {'model': ref('seal_middle_%d' % lit)}
            elif dl == 0 or dz == 0:
                d = 'north' if dz < 0 else 'south' if dz > 0 else 'east' if dl > 0 else 'west'
                m = {'model': ref('seal_edge_%d' % lit)}
                if ARM_Y[d]:
                    m['y'] = ARM_Y[d]
            else:
                y = {(-1, -1): 0, (1, -1): 90, (1, 1): 180, (-1, 1): 270}[(dl, dz)]
                m = {'model': ref('seal_corner_%d' % lit)}
                if y:
                    m['y'] = y
            v['piece=%d' % (p + 1)] = m
        S[blk] = {'variants': v}
    S['archivist_page_chain'] = {'variants': {'': {'model': ref('page_chain')}}}

    def facing(name, ymap):
        out = {}
        for d, y in ymap.items():
            v = {'model': ref(name)}
            if y:
                v['y'] = y
            out['facing=%s' % d] = v
        return {'variants': out}

    S['archivist_leaf_ramp'] = facing('leaf_ramp', EAST_Y)
    S['archivist_spiral_step'] = facing('stair_step', STEP_Y)
    S['archivist_rolling_ladder'] = facing('ladder', STEP_Y)
    return S


# =================================================================================================================
# ring two's falling stacks (Jams: "falling shelving juts out unnaturally"): a standing stack now sits flush in the
# shelf like any other; its tell only up close. Books working loose a pixel or two out of the row (archivist_books
# loose=true) and the board over them cracked and sagging (archivist_shelf loose=true), both turned toward the way by
# FACING. Self-contained: build() adds these textures, models and the two blocks' blockstates (over v1's).
# =================================================================================================================

def book_runs(variant):
    """The spines of G.books(variant) as (e0, e1, gap): the same draws from its rng, in the same order."""
    rng = random.Random(331 + variant * 17)
    edges, at = [], 0
    while at < 16:
        edges.append(at)
        at += 2 + rng.randrange(2)
    out, last = [], -1
    for q, e0 in enumerate(edges):
        e1 = edges[q + 1] if q + 1 < len(edges) else 16
        ci = rng.randrange(len(G.SPINES))
        if ci == last:
            ci = (ci + 1 + rng.randrange(len(G.SPINES) - 1)) % len(G.SPINES)
        last = ci
        gap = rng.choice([0, 1, 1, 2, 3])
        rng.randrange(2)
        out.append((e0, e1, gap))
        if e1 - e0 >= 3:
            rng.random()
    return out


SPLIT = (0x16, 0x0E, 0x08)        # the crack's dark
RAW = (0xA8, 0x74, 0x46)          # fresh-split wood along its lip


def shelf_cracked():
    """v1's walnut board face with a crack running across the upper board (a dark split, raw wood lit along its upper
    lip), a short split off it, and the joint between the boards bowed a pixel down through the middle: the sag."""
    im = G.walnut()
    hi = im.getpixel((8, 6))
    # the sag: the joint (row 7) dips to row 8 between x 4 and 11; the board's lit edge follows it down
    for x in range(4, 12):
        im.putpixel((x, 7), hi)
        im.putpixel((x, 8), px(shade(G.WALNUT, 0.62)))
        im.putpixel((x, 9), px(shade(G.WALNUT, 1.08)))
    # the crack: a stepped dark line across the upper board, raw wood above it
    path = [(1, 2), (2, 2), (3, 3), (4, 3), (5, 3), (6, 4), (7, 4), (8, 5), (9, 5), (10, 5), (11, 4), (12, 4), (13, 5)]
    for x, y in path:
        im.putpixel((x, y), px(SPLIT))
        im.putpixel((x, y - 1), px(shade(RAW, 0.92 + 0.05 * ((x * 7) % 3))))
    # a short split down off it toward the sag
    for x, y in ((8, 6), (9, 7)):
        im.putpixel((x, y), px(SPLIT))
    return im


def book_edge():
    """A book's top seen where it's pulled out of the row: cream page edges in fine lines, the boards dark at either side."""
    im = img()
    n = noise(613)
    for y in range(16):
        for x in range(16):
            c = shade((0xDE, 0xD0, 0xA8), (0.86 if y % 2 else 1.0) + 0.04 * n[y][x])
            if x in (0, 15):
                c = shade(SPLIT, 2.2)
            im.putpixel((x, y), px(c))
    return im


def falling_textures():
    return {P + 'shelf_cracked': (shelf_cracked(), None, None, False), P + 'book_edge': (book_edge(), None, None, False)}


# books pulled out of each shuffle's row: (spine index, how far out in px)
LOOSE_BOOKS = {0: ((1, 3), (4, 1)), 1: ((0, 1), (3, 2), (5, 1)), 2: ((2, 2), (4, 1)), 3: ((1, 1), (3, 3))}


def falling_models():
    for v in range(4):
        runs = book_runs(v)
        els = [box((0, 0, 0), (16, 16, 16), sided({'up': 'e', 'down': 'e', 'side': 's'}))]
        for q, out in LOOSE_BOOKS[v]:
            e0, e1, gap = runs[min(q, len(runs) - 1)]
            top = 16 - gap
            w = min(out, e1 - e0)
            # its spine pulled out, its sides the spine's own colour, its top and foot the pages' cream edge
            els.append(box((e0, 0, 16), (e1, top, 16 + out),
                           {'south': 's', 'east': 's', 'west': 's', 'up': 'p', 'down': 'p'},
                           faces=('south', 'east', 'west', 'up', 'down'), cull=False,
                           uv={'south': [e0, gap, e1, 16], 'west': [e0 + 1, gap, e0 + 1 + w / 2, 16],
                               'east': [e1 - 1 - w / 2, gap, e1 - 1, 16],
                               'up': [0, 0, e1 - e0, w], 'down': [0, 0, e1 - e0, w]}))
        model('books_loose_%d' % v, els, {'s': V1('books_%d' % v), 'e': V1('shelf_top'), 'p': 'book_edge'}, render='solid')
    # the cracked board: its face toward the way cracked and sagging, a splinter standing a pixel proud of the crack
    model('shelf_cracked', [box((0, 0, 0), (16, 16, 16), sided({'up': 'e', 'down': 'e', 'side': 'w', 'south': 'c'})),
                            box((7, 11, 16), (9, 12, 17), 'c', faces=('south', 'east', 'west', 'up', 'down'), cull=False,
                                uv={'south': [7, 3, 9, 4], 'west': [7, 3, 8, 4], 'east': [8, 3, 9, 4],
                                    'up': [7, 3, 9, 4], 'down': [7, 4, 9, 5]})],
          {'w': V1('shelf'), 'e': V1('shelf_top'), 'c': 'shelf_cracked'}, render='solid')


def falling_states():
    """archivist_books (variant, loose, facing) and archivist_shelf (loose, facing): v1's models unless loose."""
    def turned(name, d):
        v = {'model': ref(name)}
        if STEP_Y[d]:
            v['y'] = STEP_Y[d]
        return v
    books, shelf = {}, {}
    for d in STEP_Y:
        for v in range(4):
            books['facing=%s,loose=false,variant=%d' % (d, v)] = {'model': V1('books_%d' % v)}
            books['facing=%s,loose=true,variant=%d' % (d, v)] = turned('books_loose_%d' % v, d)
        shelf['facing=%s,loose=false' % d] = {'model': V1('shelf')}
        shelf['facing=%s,loose=true' % d] = turned('shelf_cracked', d)
    return {'archivist_books': {'variants': books}, 'archivist_shelf': {'variants': shelf}}


# =================================================================================================================
# ring one's cysts: option A of the cyst redesign sheet (blocks-v2/cyst-options.png), "stepped blisters", as Jams
# picked it. A patch as FleshPlan lays it (two high in its middle, one at its edge) on the tissue floor: the blocks
# under a patch's top are plain skin (archivist_cyst blister=0); its top a stepped pixel dome in one of three shapes,
# turned at random, a lit yolk eye on each, the yolk pulsing on the beat (blister=1); at the patch's edge low dark
# blisters instead (blister=2, where the client lets a spore mote drift off now and then). Burst (open=true) the
# floor's block is a dark hollow ringed by torn membrane shards with a little yolk left in it. Self-contained, as the
# falling stacks: build() adds these textures, models and the block's blockstate (gen_flesh_blocks drew the old cube).
# =================================================================================================================

CYST_SKIN = (0xE2, 0xCC, 0x8C)
CYST_SKIN_B = (0xD6, 0xBE, 0x80)
CYST_VEIN = (0xC6, 0x8E, 0x70)    # the faint pink veins through the skin
CYST_RIM = (0x8E, 0x66, 0x44)     # the edge's dark blisters
YOLK = (0xFF, 0xC4, 0x34)
YOLK_DIM = (0xB8, 0x86, 0x34)
HOLLOW = (0x3A, 0x22, 0x1A)
SHARD = (0xE8, 0xD6, 0xA0)


def cyst_skin(base, seed):
    """Taut blister skin: soft mottling, a fine darker vein or two wandering over it, a few paler sheen pixels."""
    im = img()
    n = noise(seed)
    s = smooth(seed + 1, 4)
    rng = random.Random(seed + 2)
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), px(shade(base, 1 + 0.05 * s[y][x] + 0.03 * n[y][x])))
    for _ in range(2):
        x, y = rng.randrange(16), rng.randrange(16)
        for _ in range(9):
            im.putpixel((x % 16, y % 16), px(shade(mix(base, CYST_VEIN, 0.55), 0.97 + 0.05 * rng.random())))
            x += rng.choice((1, 1, 0))
            y += rng.choice((1, 0, -1))
    for _ in range(7):
        im.putpixel((rng.randrange(16), rng.randrange(16)), px(shade(mix(base, (0xFF, 0xF4, 0xD6), 0.5), 1.0)))
    return im


def cyst_rim():
    """The edge's low blisters: a darker, older skin, wrinkled."""
    im = img()
    n = noise(731)
    s = smooth(732, 4)
    for y in range(16):
        for x in range(16):
            k = 1 + 0.07 * s[y][x] + 0.05 * n[y][x] - (0.12 if (x + 2 * y) % 7 == 0 else 0)
            im.putpixel((x, y), px(shade(CYST_RIM, k)))
    return im


def cyst_yolk():
    """The yolk eye: deep gold, paler toward its middle; the mask says how strongly each pixel glows."""
    im, mask = img(), empty_mask()
    n = noise(741)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5) / 8.0
            im.putpixel((x, y), px(shade(mix(YOLK, (0xFF, 0xEE, 0x9A), max(0.0, 0.7 - d)), 1 + 0.05 * n[y][x])))
            mask[y][x] = max(0.55, min(1.0, 1.05 - 0.5 * d + 0.05 * n[y][x]))
    return im, mask


def yolk_glow(mask):
    """The yolk's full-bright layer, pulsing on the beat: a dim gold at rest, swelling bright, its middle whitening."""
    out = img(16 * G.FRAMES)
    for t in range(G.FRAMES):
        b = G.beat(t)
        for y in range(16):
            for x in range(16):
                m = mask[y][x]
                c = mix(shade(YOLK, 0.66 + 0.4 * b), (255, 255, 255), max(0.0, m - 0.75) * 1.8 * b)
                out.putpixel((x, y + 16 * t), px(c))
    return out


def cyst_dim(seed):
    """Yolk gone dull: the edge blisters' tops, and what's left in a burst husk."""
    im = img()
    n = noise(seed)
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), px(shade(YOLK_DIM, 1 + 0.08 * n[y][x])))
    return im


def cyst_hollow():
    """The burst husk's inside: dark and wet, a few glints and yolk specks."""
    im = img()
    n = noise(751)
    rng = random.Random(752)
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), px(shade(HOLLOW, 1 + 0.12 * n[y][x])))
    for _ in range(9):
        im.putpixel((rng.randrange(16), rng.randrange(16)), px(shade(mix(HOLLOW, (0x9A, 0x6A, 0x36), 0.6), 1.0)))
    for _ in range(3):
        im.putpixel((rng.randrange(16), rng.randrange(16)), px(YOLK_DIM))
    return im


def cyst_shard():
    """A shard of the torn membrane: pale and thin, veined, browning toward where it tore."""
    im = img()
    n = noise(761)
    for y in range(16):
        for x in range(16):
            c = shade(SHARD, 1 + 0.06 * n[y][x])
            if (x * 3 + y) % 9 == 0:
                c = mix(c, CYST_VEIN, 0.5)
            if y <= 1 or (y == 2 and x % 3 == 0):
                c = shade(mix(SHARD, CYST_RIM, 0.55), 0.95)        # the torn top edge
            im.putpixel((x, y), px(c))
    return im


def cyst_textures(tex_dir):
    """Writes the cyst's textures (the yolk with its own pulsing glow layer); returns their names."""
    out = {'cyst_skin': cyst_skin(CYST_SKIN, 701), 'cyst_skin_b': cyst_skin(CYST_SKIN_B, 711), 'cyst_rim': cyst_rim(),
           'cyst_dim': cyst_dim(771), 'cyst_hollow': cyst_hollow(), 'cyst_shard': cyst_shard()}
    yolk, mask = cyst_yolk()
    out['cyst_yolk'] = yolk
    for name, im in out.items():
        im.save(os.path.join(tex_dir, P + name + '.png'))
    glow = os.path.join(tex_dir, P + 'cyst_yolk_glow.png')
    yolk_glow(mask).save(glow)
    with open(glow + '.mcmeta', 'w') as f:
        json.dump({'animation': {'frametime': 2, 'interpolate': True}}, f, indent=2)
        f.write('\n')
    return list(out) + ['cyst_yolk_glow']


CYST_TEX = {'skin': 'cyst_skin', 'skinb': 'cyst_skin_b', 'rim': 'cyst_rim', 'yolk': 'cyst_yolk', 'dim': 'cyst_dim',
            'in': 'cyst_hollow', 'shard': 'cyst_shard', 'g': 'cyst_yolk_glow'}


def ring_tex(top, side):
    return {'up': top, 'north': side, 'south': side, 'west': side, 'east': side}


def cyst_models():
    """The cyst's models (into MODELS): two skins of body, three domes, two edge blisters, the burst husk."""
    t = dict(CYST_TEX)
    model('cyst_body', [box((0, 0, 0), (16, 16, 16), 'skin')], dict(t, particle=CYST_TEX['skin']), render='solid')
    model('cyst_body_b', [box((0, 0, 0), (16, 16, 16), 'skinb')], dict(t, particle=CYST_TEX['skin']), render='solid')
    # the domes: stepped tiers of skin, the top tier ringing a lit yolk eye (glow on every face of the eye)
    model('cyst_dome_0', [box((1, 0, 1), (15, 5, 15), 'skin'), box((3, 5, 3), (13, 9, 13), 'skinb'),
                          box((5, 9, 5), (11, 12, 11), ring_tex('yolk', 'skin')),
                          box((6, 12, 6), (10, 13, 10), 'yolk')], t, {3: 'g'})
    model('cyst_dome_1', [box((0, 0, 2), (12, 4, 15), 'skinb'), box((2, 4, 4), (10, 8, 12), 'skin'),
                          box((4, 8, 6), (8, 10, 10), 'yolk'),
                          box((11, 0, 1), (16, 3, 7), 'skin'), box((12, 3, 2), (15, 5, 5), 'yolk')], t, {2: 'g', 4: 'g'})
    model('cyst_dome_2', [box((2, 0, 0), (16, 6, 13), 'skin'), box((4, 6, 2), (14, 11, 11), 'skinb'),
                          box((6, 11, 4), (12, 14, 9), ring_tex('yolk', 'skinb')),
                          box((7, 14, 5), (11, 15, 8), 'yolk'), box((0, 0, 12), (5, 3, 16), 'skinb')], t, {3: 'g'})
    # the edge: low dark blisters, their dull yolk showing at the top
    model('cyst_blister_0', [box((1, 0, 1), (8, 3, 8), 'rim'), box((2, 3, 2), (7, 4, 7), 'dim'),
                             box((9, 0, 7), (15, 4, 14), 'rim'), box((10, 4, 8), (14, 5, 13), 'dim'),
                             box((3, 0, 10), (7, 2, 14), 'rim')], t)
    model('cyst_blister_1', [box((2, 0, 2), (9, 4, 10), 'rim'), box((3, 4, 3), (8, 5, 9), 'dim'),
                             box((10, 0, 3), (14, 3, 8), 'rim'), box((9, 0, 11), (15, 2, 15), 'rim'),
                             box((11, 2, 12), (14, 3, 14), 'dim')], t)
    # burst: a dark hollow sunk 3 px into the block, a lip of skin round it, torn shards of membrane standing on the
    # lip (two peeled back), a little dull yolk left in the bottom
    side = {'north': 'skin', 'south': 'skin', 'west': 'skin', 'east': 'skin'}
    els = [box((0, 0, 0), (16, 13, 16), dict(side, up='in', down='skin')),
           box((0, 13, 0), (16, 16, 2), dict(side, up='rim', south='in')),
           box((0, 13, 14), (16, 16, 16), dict(side, up='rim', north='in')),
           box((0, 13, 2), (2, 16, 14), {'up': 'rim', 'west': 'skin', 'east': 'in'}),
           box((14, 13, 2), (16, 16, 14), {'up': 'rim', 'east': 'skin', 'west': 'in'}),
           box((6, 13, 7), (10, 13.5, 10), 'dim'), box((11, 13, 4), (12.5, 13.3, 5.5), 'dim')]
    shards = [((0, 16, 0), (3, 18, 1), None), ((3, 16, 0), (9, 21, 1), ('x', -22.5, (6, 16, 1))),
              ((9, 16, 0), (12, 17.5, 1), None),
              ((1, 16, 15), (6, 19, 16), None), ((6, 16, 15), (11, 21, 16), None),
              ((0, 16, 2), (1, 18, 9), None),
              ((15, 16, 4), (16, 20, 10), None), ((15, 16, 10), (16, 22, 15), ('z', -22.5, (15, 16, 12)))]
    for f, to, rot in shards:
        els.append(box(f, to, 'shard', rot=rot, cull=False))
    model('cyst_husk', els, dict(t, particle=CYST_TEX['in']), render='solid')


def cyst_states():
    """archivist_cyst (blister, open): skin under a patch's top, a dome on it, low blisters at its edge; burst, its husk."""
    v = {}
    for bl in range(3):
        v['blister=%d,open=true' % bl] = turns('cyst_husk')
    v['blister=0,open=false'] = weighted([('cyst_body', 3), ('cyst_body_b', 2)])
    v['blister=1,open=false'] = weighted([('cyst_dome_0', 3), ('cyst_dome_1', 2), ('cyst_dome_2', 3)])
    v['blister=2,open=false'] = weighted([('cyst_blister_0', 1), ('cyst_blister_1', 1)])
    return {'archivist_cyst': {'variants': v}}


# =================================================================================================================
# ring two's falling stacks, torn out (Jams: "they don't leave anything on the wall they fell from, making them feel
# cheap"): while a nave stack lies fallen the shelf it fell out of shows its bare walnut back panel, a dark hollow. Its
# boards are gone to a splintered lip along the back with a bent bracket (archivist_shelf torn=1), their broken ends
# sticking out of the shelf either side of the run (torn=2 on the model's left, 3 on its right); a few books are left
# leaning on a lip (archivist_books torn=1, variant 0 / 1), higher up the hollow is bare (variant 3) but now and then
# a hanging torn page (variant 2); a screen gap's lintel leaves a broken stub of its top board on each side (shelf torn=4). All
# modelled facing south (the way) and turned by FACING. The blocks hide nothing round them while torn (InsideBlocks.
# Shelved), so the hollow opens onto the shelf beside it. Self-contained, as the cysts: build() adds these textures,
# models and the two blocks' blockstates (over falling_states').
# =================================================================================================================

BACK_D = 5                         # the back panel's depth: the hollow is the 11 px in front of it


def shelf_back():
    """The bare back panel: dark walnut planks running up, their seams darker, nail heads, the wood a shade paler in a
    band along the top where the books never covered it."""
    im = img()
    n = noise(733)
    base = shade(WALNUT, 0.62)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.06 * n[y][x] + 0.04 * math.sin(y * 0.9 + x * 2.1)
            if x % 4 == 3:
                k = 0.62                      # the seam between planks
            if y <= 1:
                k *= 1.18                     # the strip the books never covered
            im.putpixel((x, y), px(shade(base, k)))
    for x, y in ((1, 3), (9, 3), (5, 12), (13, 12)):
        im.putpixel((x, y), px(shade(BRASS, 0.7)))
    return im


def splinter():
    """Raw split wood: pale fibres running along the grain, dark splits between them."""
    im = img()
    n = noise(741)
    rng = random.Random(742)
    splits = {rng.randrange(16) for _ in range(4)}
    for y in range(16):
        for x in range(16):
            k = 0.92 + 0.08 * n[y][x] + 0.06 * math.sin(x * 1.7)
            c = shade(RAW, k)
            if x in splits and (y + x) % 5 != 0:
                c = shade(SPLIT, 2.0)
            im.putpixel((x, y), px(c))
    return im


def torn_textures():
    return {P + 'shelf_back': (shelf_back(), None, None, False), P + 'splinter': (splinter(), None, None, False)}


def torn_back():
    return box((0, 0, 0), (16, 16, BACK_D), {'south': 'b', 'north': 'w', 'east': 'w', 'west': 'w', 'up': 'e', 'down': 'e'})


def book(frm, to, run, rot=None):
    """A book left behind: its spine (a slice of the shelf's books texture) toward the way and on its sides, its top and
    foot the pages' cream edge."""
    e0, e1, gap = run
    return box(frm, to, {'south': 's', 'north': 's', 'east': 's', 'west': 's', 'up': 'p', 'down': 'p'}, rot=rot, cull=False,
               uv={'south': [e0, gap, e1, 16], 'north': [e0, gap, e1, 16], 'east': [e0, gap, e0 + 1, 16],
                   'west': [e1 - 1, gap, e1, 16], 'up': [0, 0, 2, 4], 'down': [0, 0, 2, 4]})


def lip(x0, x1):
    """A board's splintered lip along the back panel, from x0 to x1, its front edge raw and toothed."""
    els = [box((x0, 12, BACK_D), (x1, 16, BACK_D + 3), {'south': 'r', 'up': 'e', 'down': 'w', 'east': 'r', 'west': 'r'}, cull=False)]
    for a, b, lo, d in ((2, 4, 13, 1), (7, 8, 14, 2), (11, 14, 12, 1)):
        if a >= x0 and b <= x1:
            els.append(box((a, lo, BACK_D + 3), (b, 16, BACK_D + 3 + d), 'r', cull=False))
    return els


def board_end(left):
    """A board's broken end sticking out of the shelf beside the run: the board's own face to the block's edge, then
    split and toothed raw wood; the rest of the board gone to its lip."""
    def mx(a, b):
        return (a, b) if left else (16 - b, 16 - a)
    els = []
    a, b = mx(0, 4)
    side = {'south': 'w', 'up': 'e', 'down': 'e', 'east': 'r' if left else 'w', 'west': 'w' if left else 'r'}
    els.append(box((a, 0, BACK_D), (b, 16, 16), side))
    for (p, q), y0, y1, z1 in ((mx(4, 6), 9, 16, 16), (mx(6, 7), 12, 16, 15), (mx(4, 5), 0, 5, 14), (mx(6, 8), 2, 4, 12)):
        els.append(box((p, y0, BACK_D), (q, y1, z1), 'r', cull=False))
    a, b = mx(8, 16)
    els += lip(a, b)
    return els


def bracket():
    """A bent brass bracket: its strap on the panel, its arm wrenched down."""
    return [box((12, 6, BACK_D), (13, 12, BACK_D + 1), 'br', cull=False),
            box((12, 6, BACK_D), (13, 7, BACK_D + 5), 'br', rot=('x', 22.5, (12.5, 7, BACK_D)), cull=False)]


def torn_models():
    tex = {'b': 'shelf_back', 'r': 'splinter', 'w': V1('shelf'), 'e': V1('shelf_top'), 'br': V1('brass'), 'p': 'book_edge'}
    # the books' hollow: books left leaning on a lip (0, 1), a hanging torn page (2), bare (3)
    runs = book_runs(0)
    r = lambda q: runs[q % len(runs)]
    z0, z1 = BACK_D + 1, BACK_D + 5
    variants = {
        0: [book((1, 0, z0), (3, 10, z1), r(1)), book((3, 0, z0), (5, 9, z1), r(2)),
            book((7, 0, z0), (9, 12, z1), r(4), rot=('z', 22.5, (9, 0, z0 + 2))),
            book((10, 0, z0), (15, 2, z0 + 6), r(5))],
        1: [book((1, 0, z0), (8, 2, z0 + 6), r(3)), book((2, 2, z0 + 1), (7, 3, z0 + 5), r(6)),
            book((11, 0, BACK_D + 4), (14, 12, BACK_D + 7), r(0), rot=('x', -22.5, (12.5, 0, BACK_D + 4)))],
        2: [box((5, 3, BACK_D), (10, 13, BACK_D + 0.5), 'p', rot=('x', -22.5, (7.5, 13, BACK_D)), cull=False)],
        3: [],
    }
    for v, els in variants.items():
        model('books_torn_%d' % v, [torn_back()] + els, dict(tex, s=V1('books_0'), particle=T('shelf_back')), render='solid')
    # a board: gone to its lip with a bent bracket; its broken end on the left or right
    model('shelf_torn_gone', [torn_back()] + lip(0, 16) + bracket(), dict(tex, particle=T('shelf_back')), render='solid')
    model('shelf_torn_left', [torn_back()] + board_end(True), dict(tex, particle=T('splinter')), render='solid')
    model('shelf_torn_right', [torn_back()] + board_end(False), dict(tex, particle=T('splinter')), render='solid')
    # a gap's lintel stub: its top board broken off a few px from the shelf it hung from (behind, z 0), a splintered
    # plank still hanging off it
    stub = [box((0, 4, 0), (16, 16, 6), {'south': 'r', 'north': 'w', 'east': 'w', 'west': 'w', 'up': 'e', 'down': 'e'}),
            box((1, 8, 6), (4, 16, 10), 'r', cull=False), box((6, 11, 6), (8, 16, 12), 'r', cull=False),
            box((11, 6, 6), (15, 16, 8), 'r', cull=False), box((4, 13, 6), (6, 16, 8), 'r', cull=False),
            box((6, -5, 2), (10, 4, 4), {'south': 'w', 'north': 'w', 'east': 'r', 'west': 'r', 'down': 'r', 'up': 'r'},
                rot=('x', -22.5, (8, 4, 3)), cull=False)]
    model('shelf_torn_stub', stub, dict(tex, particle=T('splinter')), render='solid')


def torn_states():
    """archivist_books (variant, loose, torn, facing) and archivist_shelf (loose, torn, facing): falling_states' looks
    while not torn, the torn models turned toward the way while torn."""
    def turned(name, d):
        v = {'model': ref(name)}
        if STEP_Y[d]:
            v['y'] = STEP_Y[d]
        return v
    old = falling_states()
    books, shelf = {}, {}
    for key, v in old['archivist_books']['variants'].items():
        p = dict(kv.split('=') for kv in key.split(','))
        books['facing=%s,loose=%s,torn=0,variant=%s' % (p['facing'], p['loose'], p['variant'])] = v
        for t in range(1, 5):
            books['facing=%s,loose=%s,torn=%d,variant=%s' % (p['facing'], p['loose'], t, p['variant'])] = \
                turned('books_torn_%s' % p['variant'], p['facing'])
    for key, v in old['archivist_shelf']['variants'].items():
        p = dict(kv.split('=') for kv in key.split(','))
        shelf['facing=%s,loose=%s,torn=0' % (p['facing'], p['loose'])] = v
        for t, name in enumerate(('gone', 'left', 'right', 'stub'), 1):
            shelf['facing=%s,loose=%s,torn=%d' % (p['facing'], p['loose'], t)] = turned('shelf_torn_' + name, p['facing'])
    return {'archivist_books': {'variants': books}, 'archivist_shelf': {'variants': shelf}}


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


def build(tex_dir=None, model_dir=None, state_dir=None):
    """Writes the redo's textures, models and blockstates (into src/main/resources unless told otherwise)."""
    tex_dir, model_dir, state_dir = tex_dir or G.TEX, model_dir or G.MODELS, state_dir or G.STATES
    tex = textures()
    tex.update(falling_textures())      # ring two's falling stacks
    tex.update(torn_textures())         # ... torn out once fallen
    cyst_textures(tex_dir)              # ring one's cysts (their own pulsing yolk glow)
    for name, (base, mask, colour, animated) in tex.items():
        base.save(os.path.join(tex_dir, name + '.png'))
        meta = os.path.join(tex_dir, name + '.png.mcmeta')
        if os.path.exists(meta):
            os.remove(meta)
        if mask is not None:
            gname = os.path.join(tex_dir, name + '_glow.png')
            G.glow_from(mask, colour, animated).save(gname)
            gmeta = gname + '.mcmeta'
            if animated:
                with open(gmeta, 'w') as f:
                    json.dump({'animation': {'frametime': 2, 'interpolate': True}}, f, indent=2)
                    f.write('\n')
            elif os.path.exists(gmeta):
                os.remove(gmeta)
    models = build_models()
    falling_models()                    # ring two's falling stacks (into MODELS)
    torn_models()                       # ... torn out once fallen (into MODELS)
    cyst_models()                       # ring one's cysts (into MODELS)
    bad = check(models)
    if bad:
        raise SystemExit('\n'.join(bad))
    for name, m in models.items():
        with open(os.path.join(model_dir, name + '.json'), 'w') as f:
            json.dump(zfight.tidy(m), f, indent=2)
            f.write('\n')
    states = blockstates()
    states.update(falling_states())     # ring two's falling stacks
    states.update(torn_states())        # ... torn out once fallen (over falling_states')
    states.update(cyst_states())        # ring one's cysts
    for block, st in states.items():
        with open(os.path.join(state_dir, block + '.json'), 'w') as f:
            json.dump(st, f, indent=2)
            f.write('\n')
    return tex, models, states


if __name__ == '__main__':
    t, m, s = build()
    print('%d textures, %d models, %d blockstates' % (len(t), len(m), len(s)))
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
