#!/usr/bin/env python3
"""The Archivist's own blocks for ring one inside it (blight/archivist-inside-design.md): textures, models and
blockstates for the body as the sky paints it (client/archivist/WitnessMesh.java): pale tissue and its deep layer,
veins (the Blight's lit blue, gold once cleansed), gold plate with its ribs and dark caps, wall lamps, the iris doors
(lid blades, the seam between them, the rim), the great eyes' sockets and the eye under an open one, the batteries'
crystal, the spawners' marrow comb, the Font wells and the put-back pads. Ring two's (the Stacks, StacksPlan) after
them: ruled vellum and its ink, walnut shelves, books, specimen jars, gallery rails (a balustrade model), the index
stone and the copying desk, in the look tools/inside_preview/StacksView.java drew for them. Ring three's (the
Scriptorium, ScriptoriumPlan) last: quill shafts, steel nibs and sealing wax, plain and poured.

Every lit part is its own overlay layer drawn full-bright (forge_data), in colour. The Blight's blue glows pulse on its
beat (20 frames of 2 ticks = 40 ticks, as the dark between's threads do); gold glows are steady.

Run from the repo root: python3 tools/gen_inside_blocks.py
"""
import json
import math
import os
import random

from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'relicforge')
TEX = os.path.join(ROOT, 'textures', 'block')
MODELS = os.path.join(ROOT, 'models', 'block')
STATES = os.path.join(ROOT, 'blockstates')
FRAMES = 20

# --- palette: WitnessMesh's body colours ---------------------------------------------------------------------------
TISSUE = (0xD8, 0xC3, 0xA2)
TISSUE_DEEP = (0xA8, 0x8B, 0x6A)
PLATE = (0xC9, 0xAE, 0x74)
GOLD = (0xE6, 0xCF, 0x96)
GOLD_DEEP = (0xA6, 0x86, 0x4C)
LID = (0xD9, 0xBD, 0x8C)
SCLERA = (0xFF, 0xF2, 0xD6)
IRIS_IN = (0xFF, 0xE5, 0x8A)
IRIS_OUT = (0xE0, 0x7A, 0x1C)
LIMBUS = (0x5A, 0x2A, 0x08)
PUPIL = (0x0C, 0x07, 0x05)
CHITIN = (0x0D, 0x0E, 0x12)
CHITIN_EDGE = (0x22, 0x25, 0x2E)
DARK_PLATE = (0x3B, 0x31, 0x22)   # the plate gone dark: caps, plinths, pads
ANNEX = (0x2E, 0x9B, 0xFF)       # the Blight's lit lattice
WARM = (0xFF, 0xD9, 0x8A)        # the body's own light, once cleansed
CLEAR = (0, 0, 0, 0)


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def shade(c, k):
    return tuple(max(0, min(255, int(round(v * k)))) for v in c)


def px(c, a=255):
    return tuple(c[:3]) + (a,)


def img(h=16):
    return Image.new('RGBA', (16, h), CLEAR)


def noise(seed):
    rng = random.Random(seed)
    return [[rng.uniform(-1, 1) for _ in range(16)] for _ in range(16)]


def smooth(seed, cell=4):
    """Value noise that wraps at the block edge, -1..1."""
    rng = random.Random(seed)
    n = 16 // cell
    g = [[rng.uniform(-1, 1) for _ in range(n)] for _ in range(n)]
    out = [[0.0] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            fx, fy = x / cell, y / cell
            x0, y0 = int(fx) % n, int(fy) % n
            x1, y1 = (x0 + 1) % n, (y0 + 1) % n
            tx, ty = fx - int(fx), fy - int(fy)
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a = g[y0][x0] + (g[y0][x1] - g[y0][x0]) * tx
            b = g[y1][x0] + (g[y1][x1] - g[y1][x0]) * tx
            out[y][x] = a + (b - a) * ty
    return out


def beat(t):
    """The Blight's swell over a frame index, 0..1: quick rise, slow fall (the dark between's threads)."""
    p = t / FRAMES
    return math.exp(-((p - 0.18) % 1.0) * 5.0)


def wrapd(a, b):
    d = abs(a - b) % 16
    return min(d, 16 - d)


# --- glow layers ---------------------------------------------------------------------------------------------------

def glow_from(mask, colour, animated):
    """A glow layer from a 16x16 strength mask (0..1). Blue pulses on the beat; the core of a strong pixel whitens."""
    frames = FRAMES if animated else 1
    out = img(16 * frames)
    for t in range(frames):
        b = (0.55 + 0.45 * beat(t)) if animated else 1.0
        for y in range(16):
            for x in range(16):
                m = mask[y][x]
                if m <= 0.02:
                    continue
                a = min(1.0, m * b)
                c = mix(colour, (255, 255, 255), max(0.0, m - 0.8) * 1.6 * b)
                out.putpixel((x, y + 16 * t), px(c, int(255 * min(1.0, 0.25 + a * 0.85))))
    return out


def empty_mask():
    return [[0.0] * 16 for _ in range(16)]


# --- tissue --------------------------------------------------------------------------------------------------------

def tissue(variant):
    """The body's pale tissue: soft mottling, sinuous fibres, a few dark pores. Variants: plain, fibrous (warmer, the
    folds), pored (paler, a fine lattice of pits)."""
    im = img()
    n = noise(31 + variant)
    s = smooth(41 + variant, 8)
    s2 = smooth(51 + variant, 4)
    base = [TISSUE, mix(TISSUE, (0xD6, 0xB0, 0x92), 0.55), mix(TISSUE, SCLERA, 0.25)][variant]
    rng = random.Random(61 + variant)
    pores = [(rng.randrange(16), rng.randrange(16)) for _ in range([3, 2, 7][variant])]
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.045 * s[y][x] + 0.03 * s2[y][x] + 0.022 * n[y][x]
            fib = math.sin((y + 2.2 * math.sin(x * math.pi / 8 + variant)) * math.pi / (2 if variant == 1 else 4))
            if variant == 1:
                k += 0.05 * fib
            else:
                k += 0.018 * fib
            c = shade(base, k)
            for (pxx, pyy) in pores:
                d = math.hypot(wrapd(x, pxx), wrapd(y, pyy))
                if d < 0.6:
                    c = shade(mix(base, TISSUE_DEEP, 0.8), 0.86)
                elif d < 1.3 and (x - pxx) % 16 in (0, 1) and (y - pyy) % 16 in (0, 1):
                    c = shade(c, 1.05)
            im.putpixel((x, y), px(c))
    return im


def tissue_deep():
    im = img()
    n = noise(71)
    s = smooth(72, 4)
    for y in range(16):
        for x in range(16):
            fib = math.sin((x * 0.9 + 3 * math.sin(y * math.pi / 8)) * math.pi / 3)
            k = 1.0 + 0.06 * s[y][x] + 0.06 * fib + 0.03 * n[y][x]
            c = shade(TISSUE_DEEP, k)
            if fib > 0.86:
                c = shade(mix(TISSUE_DEEP, (0x7A, 0x5C, 0x44), 0.6), 1.0)
            im.putpixel((x, y), px(c))
    return im


def crust_edge():
    """Tissue the Blight's crust is creeping over: dark comb islands with their lit cores, pale tissue between."""
    base = tissue(0)
    mask = empty_mask()
    s = smooth(81, 8)
    s2 = smooth(82, 4)
    n = noise(83)
    for y in range(16):
        for x in range(16):
            v = s[y][x] * 0.7 + s2[y][x] * 0.45
            if v > 0.05:
                hexy = (abs(((x + (y // 4) * 2) % 4) - 2) + (y % 4 == 0) * 2) < 1
                c = mix(CHITIN, CHITIN_EDGE, 0.5 + 0.4 * n[y][x])
                if hexy:
                    c = shade(CHITIN_EDGE, 1.5)
                if v < 0.15:
                    c = mix(c, TISSUE_DEEP, 0.4)
                base.putpixel((x, y), px(c))
                if v > 0.45 and (x * 7 + y * 3) % 11 == 0:
                    mask[y][x] = 0.9
            elif v > -0.05:
                base.putpixel((x, y), px(shade(mix(TISSUE, TISSUE_DEEP, 0.7), 0.9)))
    return base, mask


# --- veins ---------------------------------------------------------------------------------------------------------

def vein():
    """A vein in the floor or a wall's band: deep tissue cut by a branching vessel that runs on into the next block
    (both axes), its lumen lit (the Blight's blue, gold once cleansed)."""
    base = img()
    mask = empty_mask()
    n = noise(91)
    s = smooth(92, 4)
    for y in range(16):
        for x in range(16):
            # a main vessel weaving along x through the middle, a branch crossing along y; they tile
            cy = 7.5 + 2.0 * math.sin(x * math.pi / 8)
            cx = 7.5 + 2.0 * math.sin(y * math.pi / 8 + 1.3)
            d1 = abs(y - cy)
            d2 = abs(x - cx)
            d = min(d1, d2 * 1.25)
            k = 1 + 0.05 * s[y][x] + 0.03 * n[y][x]
            if d < 1.1:
                c = shade(mix(CHITIN_EDGE, TISSUE_DEEP, 0.15), 1.0)
                mask[y][x] = 1.0 if d < 0.6 else 0.75
            elif d < 2.3:
                c = shade(mix(TISSUE_DEEP, (0x7A, 0x5C, 0x44), 0.6), k * (0.85 + 0.1 * (d - 1.1)))
                mask[y][x] = 0.18
            else:
                c = shade(mix(TISSUE, TISSUE_DEEP, 0.55), k)
            base.putpixel((x, y), px(c))
    return base, mask


# --- plate ---------------------------------------------------------------------------------------------------------

def plate():
    """Gold plate: one bevelled panel, brushed grain across it, an engraved line a third down."""
    im = img()
    n = noise(101)
    grain = [random.Random(102 + y).uniform(-1, 1) for y in range(16)]
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.035 * grain[y] + 0.02 * n[y][x]
            if x == 0 or y == 0:
                k = 1.18
            elif x == 15 or y == 15:
                k = 0.68
            elif x == 1 or y == 1:
                k += 0.06
            elif x == 14 or y == 14:
                k -= 0.1
            elif y == 5:
                k = 0.8
            elif y == 6:
                k = 1.1
            im.putpixel((x, y), px(shade(PLATE, k)))
    return im


def plate_rib():
    """A rib: a raised round column down the middle, grooves either side."""
    im = img()
    n = noise(111)
    for y in range(16):
        for x in range(16):
            if x in (2, 13):
                k = 0.55
            elif x in (1, 14):
                k = 0.82
            elif x in (0, 15):
                k = 0.95
            else:
                t = (x - 7.5) / 5.5
                k = 1.22 - 0.42 * t - 0.25 * t * t
            k += 0.02 * n[y][x]
            if y % 8 == 0 and 3 <= x <= 12:
                k *= 0.82     # banding round the rib
            elif y % 8 == 1 and 3 <= x <= 12:
                k *= 1.06
            im.putpixel((x, y), px(shade(GOLD if 3 <= x <= 12 else PLATE, k)))
    return im


def plate_cap():
    """The plate gone dark (caps, plinths): dark bronze, a gold bead edging it."""
    im = img()
    n = noise(121)
    s = smooth(122, 8)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if e == 0:
                c = shade(GOLD_DEEP, 1.0 if (x + y) % 2 == 0 else 0.8)
            elif e == 1:
                c = shade(DARK_PLATE, 0.6)
            else:
                c = shade(DARK_PLATE, 1.0 + 0.07 * s[y][x] + 0.04 * n[y][x])
            im.putpixel((x, y), px(c))
    return im


def lamp():
    """A lamp set in the wall: a plate frame round a warm lens."""
    base = plate()
    mask = empty_mask()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = math.hypot(dx, dy * 1.1)
            if r < 6.4:
                base.putpixel((x, y), px(shade(mix(GOLD, WARM, 0.6), 1.0 - 0.02 * r)))
                mask[y][x] = 1.0 - 0.35 * (r / 6.4) ** 2
            elif r < 7.3:
                base.putpixel((x, y), px(shade(GOLD_DEEP, 0.75)))
    return base, mask


# --- iris door -----------------------------------------------------------------------------------------------------

def iris_blade(which):
    """An iris lid blade: overlapping gold leaves, a diagonal grain and lip; the two blades are two golds so the iris
    reads as leaves winding in."""
    im = img()
    n = noise(131 + which)
    col = LID if which else PLATE
    for y in range(16):
        for x in range(16):
            u = (x + y) % 8          # across the leaves (diagonal)
            k = 0.92 + 0.03 * u + 0.025 * n[y][x]
            if u == 0:
                k = 0.66             # the shadow under the leaf above
            elif u == 7:
                k = 1.16             # the leaf's lit lip
            if (x - y) % 16 == 0 and u not in (0, 7):
                k *= 1.04
            im.putpixel((x, y), px(shade(col, k * (0.94 if which == 0 else 1.0))))
    return im


def seam_end():
    """The iris seam seen face on (the face the door shows, or a socket's from above): chitin with the Blight's
    lattice lit in it, a bright slit through the middle that meets the next block's whichever way it turns."""
    base = img()
    mask = empty_mask()
    n = noise(141)
    for y in range(16):
        for x in range(16):
            # hex lattice
            q = (x + (y // 4 % 2) * 2) % 4
            edge = (y % 4 == 0) or q == 0
            dc = math.hypot(x - 7.5, y - 7.5)
            c = mix(CHITIN, CHITIN_EDGE, 0.45 + 0.35 * n[y][x])
            m = 0.0
            if edge:
                c = shade(CHITIN_EDGE, 1.35)
                m = 0.55
            if dc < 3.2:
                m = max(m, 1.0 - dc / 3.2 * 0.4)
                c = mix(CHITIN_EDGE, ANNEX, 0.3)
            elif min(x, y, 15 - x, 15 - y) == 0:
                c = shade(CHITIN, 1.2)
            base.putpixel((x, y), px(c))
            mask[y][x] = m
    return base, mask


def seam_side():
    """The iris seam seen edge on: chitin with one lit line down it (along the seam's axis)."""
    base = img()
    mask = empty_mask()
    n = noise(151)
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5)
            c = mix(CHITIN, CHITIN_EDGE, 0.4 + 0.3 * n[y][x])
            if d < 1:
                mask[y][x] = 1.0
                c = mix(CHITIN_EDGE, ANNEX, 0.3)
            elif d < 2:
                mask[y][x] = 0.45
            elif y % 4 == 0:
                c = shade(CHITIN_EDGE, 1.3)
            base.putpixel((x, y), px(c))
    return base, mask


def iris_rim():
    """The door's rim: heavy gold plate laid in small scales, the channels between them lit (the Blight's blue while
    shut, gold once open). It tiles every way, so the ring of rim blocks reads as one lit band round the door, on its
    face and down its throat alike."""
    base = img()
    mask = empty_mask()
    n = noise(161)
    for y in range(16):
        for x in range(16):
            row = y // 4
            q = (x + (row % 2) * 4) % 8
            dy = y % 4
            if dy == 0 or q == 0:
                c = shade(DARK_PLATE, 0.7)
                mask[y][x] = 0.95 if (dy == 0 and q == 0) else 0.75
            else:
                k = 1.14 - 0.08 * dy - (0.1 if q == 7 else 0) + (0.06 if q == 1 else 0) + 0.025 * n[y][x]
                c = shade(GOLD if dy == 1 else PLATE, k)
            base.putpixel((x, y), px(c))
    return base, mask


# --- sockets and the great eye -------------------------------------------------------------------------------------

def socket_rim():
    """A great eye's raised rim: plate ridged in courses with a bead of gold down each ridge."""
    im = img()
    n = noise(171)
    for y in range(16):
        for x in range(16):
            r = y % 8
            k = [1.2, 1.08, 0.98, 0.92, 0.88, 0.84, 0.78, 0.6][r] + 0.025 * n[y][x]
            c = shade(PLATE, k)
            if r == 1 and x % 4 == 1:
                c = shade(GOLD, 1.15)
            if x % 16 == 0 and r > 1:
                c = shade(c, 0.85)
            im.putpixel((x, y), px(c))
    return im


def socket_lid():
    """The chitin the Blight has sealed over a great eye: dark comb, each cell's floor deep, its walls catching a
    little gold from the body round it."""
    im = img()
    n = noise(181)
    for y in range(16):
        for x in range(16):
            row = y // 4
            q = (x + (row % 2) * 4) % 8
            dy = y % 4
            if dy == 0 or q == 0:
                c = shade(CHITIN_EDGE, 1.6)
                if dy == 0 and q in (3, 4):
                    c = mix(c, GOLD_DEEP, 0.35)
            else:
                k = 0.8 + 0.18 * (dy / 3) + 0.1 * n[y][x]
                c = shade(mix(CHITIN, CHITIN_EDGE, 0.4), k)
            im.putpixel((x, y), px(c))
    return im


def lens():
    """The open eye's window: clear with a warm tint, a highlight streak and a thin gold frame line."""
    im = img()
    for y in range(16):
        for x in range(16):
            a = 70
            c = mix(SCLERA, IRIS_IN, 0.35)
            if 2 <= (x + y) <= 4 or (x + y) == 7:
                c, a = SCLERA, 150
            if min(x, y, 15 - x, 15 - y) == 0:
                c, a = GOLD_DEEP, 120
            im.putpixel((x, y), px(c, a))
    return im


def lens_rim():
    base = img()
    mask = empty_mask()
    n = noise(191)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if e in (0, 15):
                c = shade(GOLD_DEEP, 0.9)
            elif e <= 1:
                c = shade(GOLD, 1.1)
            else:
                c = shade(mix(GOLD, WARM, 0.5), 1.0 + 0.03 * n[y][x])
                mask[y][x] = 0.75 + 0.25 * min(1, (e - 2) / 4)
            base.putpixel((x, y), px(c))
    return base, mask


def eye_iris(glint):
    """The eye's iris under an open window: fibres running across it from the inner gold to the outer orange, dark
    crypts between. A glinting block catches the light (lit)."""
    base = img()
    mask = empty_mask()
    n = noise(201 + glint)
    s = smooth(203, 4)
    for y in range(16):
        for x in range(16):
            f = math.sin((x * 1.7 + 2.0 * math.sin(y * math.pi / 8)) * math.pi / 4)
            t = 0.5 + 0.35 * s[y][x] + 0.15 * f
            c = mix(IRIS_IN, IRIS_OUT, t)
            if f < -0.85:
                c = mix(c, LIMBUS, 0.55)
            c = shade(c, 1 + 0.04 * n[y][x])
            base.putpixel((x, y), px(c))
            if glint and f > 0.6 and s[y][x] < 0.2:
                mask[y][x] = 0.7 + 0.3 * f
    return base, mask


def eye_pupil():
    im = img()
    n = noise(211)
    s = smooth(212, 8)
    for y in range(16):
        for x in range(16):
            c = shade(PUPIL, 1.0 + 0.5 * s[y][x] + 0.2 * n[y][x])
            if (x * 5 + y * 3) % 23 == 0:
                c = mix(c, (0x3A, 0x18, 0x08), 0.6)
            im.putpixel((x, y), px(c))
    return im


# --- batteries -----------------------------------------------------------------------------------------------------

CHARGE_TINT = [(0x2A, 0x26, 0x22), (0x8A, 0x64, 0x2E), (0xD8, 0xA2, 0x48), (0xFF, 0xEC, 0xB8)]


def battery_shell(charge):
    """The battery's crystal: long facets running up it, smoky when spent, filling amber to gold-white as it charges
    (charge 3 lit)."""
    base = img()
    mask = empty_mask()
    tint = CHARGE_TINT[charge]
    for y in range(16):
        for x in range(16):
            f = x % 5
            k = [1.25, 1.05, 0.95, 0.85, 0.7][f]
            a = [215, 170, 150, 140, 190][f]
            if y in (0, 15):
                k, a = 0.6, 235
            c = shade(tint, k)
            if f == 0 and charge > 0:
                c = mix(c, SCLERA, 0.4)
            if charge == 0:
                a = min(255, a + 25)
            base.putpixel((x, y), px(c, a))
            if charge >= 2:
                mask[y][x] = (0.35 if charge == 2 else 0.6) * (1.0 if f in (0, 1) else 0.55)
    return base, mask


def battery_core(charge):
    """The core inside the crystal: a dark coil when spent, a column of light when charged."""
    base = img()
    mask = empty_mask()
    n = noise(221)
    tint = CHARGE_TINT[charge]
    for y in range(16):
        for x in range(16):
            coil = abs(((x + y * 0.5) % 6) - 3) < 0.9
            d = abs(x - 7.5) / 7.5
            if charge == 0:
                c = shade(DARK_PLATE, 0.7 + (0.4 if coil else 0) + 0.05 * n[y][x])
                if coil:
                    c = mix(c, GOLD_DEEP, 0.35)
            else:
                c = shade(mix(tint, SCLERA, 0.3 * (1 - d)), 1.0 - 0.25 * d)
                mask[y][x] = [0, 0.4, 0.7, 1.0][charge] * (1.0 - 0.45 * d) * (1.0 if coil else 0.8)
            base.putpixel((x, y), px(c))
    return base, mask


# --- marrow (spawners) ---------------------------------------------------------------------------------------------

def marrow(clean):
    """A spawner's marrow comb: deep cells; the Blight's are chitin with blue light pooled in them, a cleansed one
    honey-gold with the body's light warm in them."""
    base = img()
    mask = empty_mask()
    n = noise(231)
    wall = shade(GOLD, 1.05) if clean else CHITIN_EDGE
    deep = (0x7A, 0x52, 0x1E) if clean else CHITIN
    for y in range(16):
        for x in range(16):
            row = y // 5 if y < 15 else 2
            cyc = (y % 5)
            q = (x + (row % 2) * 3) % 6
            if cyc == 0 or q == 0 or y == 15:
                c = shade(wall, 1.15 if clean else 1.6)
            else:
                depth = min(cyc, 4 - cyc + 1, q, 6 - q) / 2.5
                c = shade(mix(wall, deep, min(1, depth + 0.2)), 1 + 0.06 * n[y][x])
                mask[y][x] = 0.25 + 0.6 * min(1, depth) if (row + (x + (row % 2) * 3) // 6) % 2 == 0 else 0.15 * depth
            base.putpixel((x, y), px(c))
    return base, mask


def marrow_core(clean):
    """The spawner's core: a knot of the body's (or the Blight's) light bound in rings of plate."""
    base = img()
    mask = empty_mask()
    n = noise(241)
    for y in range(16):
        for x in range(16):
            if y % 8 in (0, 7):
                c = shade(GOLD_DEEP if clean else CHITIN_EDGE, 1.3 if y % 8 == 0 else 0.8)
            else:
                d = abs(x - 7.5)
                tw = abs(((x + y) % 8) - 4) < 1.2
                c = shade(mix(SCLERA if clean else (0x9C, 0xD4, 0xFF), CHITIN if not clean else GOLD_DEEP, d / 9), 1 + 0.04 * n[y][x])
                mask[y][x] = max(0.0, 1.0 - d / 8.5) * (1.0 if tw else 0.75)
            base.putpixel((x, y), px(c))
    return base, mask


# --- Font wells ----------------------------------------------------------------------------------------------------

def well_rim():
    """A Font well's rim: polished ivory bone in courses, a gold inlay line round it."""
    im = img()
    n = noise(251)
    for y in range(16):
        for x in range(16):
            off = 0 if (y // 8) % 2 == 0 else 8
            if y % 8 == 7 or (x + off) % 16 == 0:
                c = shade(mix(SCLERA, TISSUE_DEEP, 0.5), 0.9)
            else:
                k = 1.0 - 0.015 * (y % 8) + 0.02 * n[y][x]
                c = shade(mix(SCLERA, TISSUE, 0.35), k)
            if y == 3:
                c = shade(GOLD, 1.05)
            im.putpixel((x, y), px(c))
    return im


def well_bed():
    """The well's bed: nacre, pale with a soft sheen swirling through it."""
    im = img()
    s = smooth(261, 8)
    s2 = smooth(262, 4)
    for y in range(16):
        for x in range(16):
            v = s[y][x] * 0.6 + s2[y][x] * 0.4
            c = mix(SCLERA, (0xE8, 0xE4, 0xF0), 0.5 + 0.5 * v)
            c = mix(c, (0xF6, 0xE0, 0xC4), max(0.0, -v))
            im.putpixel((x, y), px(shade(c, 0.96 + 0.05 * v)))
    return im


# --- put-back pads -------------------------------------------------------------------------------------------------

def pad():
    """A put-back pad's floor: dark plate engraved with a fine gold grid."""
    im = img()
    n = noise(271)
    for y in range(16):
        for x in range(16):
            c = shade(DARK_PLATE, 0.95 + 0.06 * n[y][x])
            if x % 8 == 3 or y % 8 == 3:
                c = mix(c, GOLD_DEEP, 0.55)
            im.putpixel((x, y), px(c))
    return im


def pad_ring(lit):
    base = img()
    mask = empty_mask()
    n = noise(281)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if e <= 1:
                c = shade(DARK_PLATE, 1.1 - 0.2 * e)
            elif e <= 3:
                c = shade(PLATE, 1.05 - 0.08 * (e - 2))
            else:
                c = shade(mix(GOLD_DEEP, DARK_PLATE, 0.5), 0.9 + 0.05 * n[y][x]) if not lit else shade(mix(WARM, SCLERA, 0.4), 1.0)
                if lit:
                    mask[y][x] = 0.85
            base.putpixel((x, y), px(c))
    return base, mask


def pad_core(lit):
    base = img()
    mask = empty_mask()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if r < 5.5:
                c = shade(mix(SCLERA, WARM, r / 6), 1.0) if lit else shade(mix(GOLD_DEEP, DARK_PLATE, r / 6), 0.9)
                if lit:
                    mask[y][x] = 1.0 - 0.3 * r / 5.5
            elif r < 6.6:
                c = shade(GOLD, 1.1)
            else:
                c = shade(DARK_PLATE, 1.0)
            base.putpixel((x, y), px(c))
    return base, mask


# --- rifts and light bridges ---------------------------------------------------------------------------------------

def rift_lip():
    """The plate lip along a rift's edge: a heavy rolled bead of gold over darkened plate."""
    im = img()
    n = noise(291)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if e == 0:
                k, c = 0.62, GOLD_DEEP
            elif e <= 2:
                k, c = [0, 1.22, 1.06][e], GOLD
            else:
                k, c = 0.86 + 0.03 * n[y][x] + (0.06 if (x + y) % 6 == 0 else 0), PLATE
            im.putpixel((x, y), px(shade(c, k)))
    return im


def rift_seam():
    """The Blight's lit seam along a rift's lip: the lip's gold frame round chitin lit by its lattice."""
    base, mask = seam_end()
    frame = rift_lip()
    for y in range(16):
        for x in range(16):
            if min(x, y, 15 - x, 15 - y) <= 2:
                base.putpixel((x, y), frame.getpixel((x, y)))
                mask[y][x] = 0.0
    return base, mask


def bridge(rail):
    """A light bridge: hard light, pale gold and see-through, a fine hex weave in it; its rails denser and brighter."""
    base = img()
    mask = empty_mask()
    for y in range(16):
        for x in range(16):
            q = (x + (y // 4 % 2) * 2) % 4
            weave = (y % 4 == 0) or q == 0
            e = min(x, y, 15 - x, 15 - y)
            if rail:
                c, a, m = mix(WARM, SCLERA, 0.5 if weave else 0.2), 230 if weave or e == 0 else 190, 1.0 if weave else 0.8
            else:
                c, a, m = (mix(WARM, SCLERA, 0.6), 200, 0.9) if weave or e == 0 else (mix(WARM, GOLD, 0.4), 105, 0.0)
            base.putpixel((x, y), px(c, a))
            mask[y][x] = m * 0.6
    return base, mask


# --- ring two: the Stacks ------------------------------------------------------------------------------------------
# The look tools/inside_preview/StacksView.java drew for the approved previews: ruled vellum and its ink, dark walnut,
# book spines, specimens in brass-framed jars, gilt-capped gallery rails, the index stone's magenta glyph, the desk.

VELLUM = (0xE2, 0xD3, 0xAE)
INK = (0x2A, 0x24, 0x20)
WALNUT = (0x52, 0x34, 0x1E)
GILT = (0xC4, 0x9E, 0x5C)          # the rails' gilt, dulled while the Blight holds the hall
GILT_CLEAN = (0xF2, 0xD4, 0x8E)    # and once cleansed
BRASS = (0xC8, 0xA4, 0x62)
FLUID = (0x86, 0xAE, 0xA4)
FLUID_GLOW = (0xC6, 0xF4, 0xE2)
SPECIMEN_DARK = (0x46, 0x3A, 0x34)
STONE = (0xBA, 0xB4, 0xAC)
MAGENTA = (0xFF, 0x78, 0xE6)       # the index stone's glyph, lit
SPINES = [(0x78, 0x22, 0x1E), (0x26, 0x42, 0x30), (0x22, 0x2C, 0x52), (0x96, 0x6E, 0x34), (0x28, 0x20, 0x1E),
          (0x62, 0x46, 0x6C), (0xB0, 0xA0, 0x80)]


def vellum():
    """The floor's ruled vellum: cream parchment, faint fibres and flecks, a ruled line along one edge (the lines run
    along the hall)."""
    im = img()
    n = noise(301)
    s = smooth(302, 8)
    s2 = smooth(303, 4)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.022 * s[y][x] + 0.014 * s2[y][x] + 0.016 * n[y][x]
            c = shade(VELLUM, k)
            if (x * 5 + y * 11) % 37 == 0:
                c = shade(c, 0.95)        # a fleck in the skin
            if y == 15:
                c = mix(c, (0x8A, 0x70, 0x58), 0.42)   # the ruled line
            im.putpixel((x, y), px(c))
    return im


def ink():
    """The vellum's writing: a stroke of dark ink along the block between the vellum's margins, ragged at its edges so
    a row of them reads as a written line."""
    im = vellum()
    n = noise(311)
    rng = random.Random(312)
    top = [3 + (rng.random() < 0.3) for _ in range(16)]
    bot = [12 - (rng.random() < 0.3) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            if top[x] <= y <= bot[x]:
                c = shade(INK, 1.0 + 0.1 * n[y][x])
                if y in (top[x], bot[x]):
                    c = mix(c, VELLUM, 0.18)
                im.putpixel((x, y), px(c))
    return im


def walnut(seed=321, top=False):
    """Dark walnut boards: grain streaking along the board, a dark joint between boards (two across a side face, four
    narrower ones on a top)."""
    im = img()
    n = noise(seed)
    rng = random.Random(seed + 1)
    rows = [rng.uniform(-1, 1) for _ in range(16)]
    phase = [rng.uniform(0, 6.3) for _ in range(16)]
    step = 4 if top else 8
    for y in range(16):
        for x in range(16):
            streak = math.sin(x * 0.55 + phase[y]) * 0.5 + rows[y]
            k = 1.0 + 0.065 * streak + 0.025 * n[y][x]
            if y % step == step - 1:
                k = 0.7                       # the joint
            elif y % step == 0:
                k += 0.06                     # the board's lit edge
            im.putpixel((x, y), px(shade(WALNUT, k)))
    return im


def books(variant):
    """A row of book spines two or three pixels wide (oxblood, green, navy, ochre, black, violet, cream), heights uneven
    under the board above, a gilt band near each one's head and one near its foot. Variants shuffle the row."""
    im = img()
    rng = random.Random(331 + variant * 17)
    edges, at = [], 0
    while at < 16:
        edges.append(at)
        at += 2 + rng.randrange(2)
    last = -1
    for q, e0 in enumerate(edges):
        e1 = edges[q + 1] if q + 1 < len(edges) else 16
        ci = rng.randrange(len(SPINES))
        if ci == last:
            ci = (ci + 1 + rng.randrange(len(SPINES) - 1)) % len(SPINES)
        last = ci
        col = SPINES[ci]
        gap = rng.choice([0, 1, 1, 2, 3])
        n = noise(341 + variant * 7 + q)
        foot = 12 + rng.randrange(2)
        label = e1 - e0 >= 3 and rng.random() < 0.5
        for y in range(16):
            for x in range(e0, e1):
                if y < gap:
                    c = (0x1A, 0x12, 0x0E)            # the shadow over a short book
                elif y == gap + 2 or y == foot:
                    c = shade(GILT, 1.05 if x == e0 + 1 else 0.92)
                elif label and 6 <= y <= 8 and e0 < x < e1 - 1:
                    c = shade((0xD8, 0xC8, 0x9C), 0.95 + 0.04 * n[y][x])
                else:
                    k = 1.0 + 0.07 * n[y][x]
                    if x == e0:
                        k *= 0.72                     # the gap between spines
                    elif x == e0 + 1:
                        k *= 1.12                     # the spine's round catching light
                    if y == gap:
                        k *= 1.15
                    c = shade(col, k)
                if y == 15:
                    c = shade(c, 0.7)
                im.putpixel((x, y), px(c))
    return im


def specimen_thing(variant, x, y):
    return {
        0: 5 <= x <= 10 and 6 <= y <= 12,
        1: (4 <= x <= 11 and 9 <= y <= 12) or (6 <= x <= 9 and 5 <= y <= 9),
        2: (3 <= x <= 12 and 10 <= y <= 12) or (x in (4, 5, 10, 11) and 5 <= y < 10),
        3: 6 <= x <= 9 and 4 <= y <= 13,
    }[variant]


def specimen(variant):
    """A jar in its brass frame: pale fluid with a meniscus near the top, a shine down one side, and something blocky
    and dark of what it took suspended in it (four kinds). The fluid glows faintly."""
    base = img()
    mask = empty_mask()
    n = noise(351 + variant)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if e == 0:
                c = shade(BRASS, 1.12 if (x == 0 or y == 0) else 0.7)
            elif e == 1:
                c = shade(BRASS, 0.55)
            elif y == 2:
                c = mix(FLUID, (0x40, 0x46, 0x44), 0.5)              # air under the lid
            elif y == 3:
                c = mix(FLUID, (0xFF, 0xFF, 0xF0), 0.45)             # the meniscus
                mask[y][x] = 0.32
            elif specimen_thing(variant, x, y):
                k = 1.0 + 0.1 * n[y][x]
                if not specimen_thing(variant, x, y - 1) or not specimen_thing(variant, x - 1, y):
                    k *= 1.35                                        # lit through the fluid along its top and left
                elif not specimen_thing(variant, x, y + 1):
                    k *= 0.75
                c = shade(SPECIMEN_DARK, k)
            else:
                c = shade(FLUID, 1.06 - 0.012 * y + 0.03 * n[y][x])
                mask[y][x] = 0.16 + 0.01 * (13 - y)
                if x == 3 and 4 < y < 13:
                    c = mix(c, (0xEE, 0xFA, 0xF4), 0.7)               # the glass's shine
                    mask[y][x] = 0.3
            base.putpixel((x, y), px(c))
    return base, mask


def index_glyph(x, y):
    return ((x in (4, 11) and 3 < y < 12) or (y in (4, 11) and 3 < x < 12) or (x == y and 5 < x < 10)
            or (x + y == 15 and 6 < x < 9))


def index_stone(lit):
    """The index stone: pale chiselled stone, bevelled, a glyph cut in its face (a square, crossed); the glyph lit
    magenta once found (lit), dark when not."""
    base = img()
    mask = empty_mask()
    n = noise(361)
    s = smooth(362, 8)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            k = 1.0 + 0.04 * s[y][x] + 0.035 * n[y][x]
            if e == 0:
                k = 0.74 if (x == 15 or y == 15) else 0.86
            elif e == 1:
                k = 1.1 if (x == 1 or y == 1) else 0.92
            c = shade(STONE, k)
            if index_glyph(x, y):
                if lit:
                    c = MAGENTA
                    mask[y][x] = 0.8
                else:
                    c = (0x3C, 0x36, 0x3A)
            elif index_glyph(x - 1, y - 1) and not lit:
                c = shade(STONE, 1.16)            # the cut's lit lower edge
            elif lit and any(index_glyph(x + dx, y + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                c = mix(c, MAGENTA, 0.12)        # the glyph's light on the stone round it
            base.putpixel((x, y), px(c))
    return base, mask


def desk_top():
    """A copying desk's top: walnut with a sheet of vellum on it, lines of ink written across it, an ink well."""
    im = walnut(371, top=True)
    rng = random.Random(372)
    for y in range(16):
        for x in range(16):
            if 2 < x < 14 and 2 < y < 13:
                c = shade(VELLUM, 1.0 + 0.02 * ((x * 7 + y * 3) % 5 - 2))
                if x == 13 or y == 12:
                    c = shade(VELLUM, 0.82)       # the sheet's shadowed edge
                im.putpixel((x, y), px(c))
    for y in range(4, 12, 2):
        end = 12 - rng.randrange(4)
        for x in range(4, end):
            if rng.random() < 0.85:
                im.putpixel((x, y), px(shade(INK, 1.0 + 0.2 * rng.random())))
    for (x, y) in ((1, 1), (2, 1), (1, 2), (2, 2)):
        im.putpixel((x, y), px((0x14, 0x10, 0x0E) if (x, y) != (1, 1) else (0x5A, 0x50, 0x4A)))
    return im


def desk_side():
    """The desk's sides: a walnut panel in a frame, the vellum's edge just showing under the lip."""
    im = walnut(381)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            c = im.getpixel((x, y))[:3]
            if y == 0:
                c = shade(VELLUM, 0.9)
            elif y == 1:
                c = shade(WALNUT, 0.6)
            elif e == 0 or e == 2:
                c = shade(WALNUT, 0.72 if e == 2 else 0.9)
            elif e == 1:
                c = shade(WALNUT, 1.18)
            im.putpixel((x, y), px(c))
    return im


def rail_wood():
    """The rail's walnut: grain running up the balusters and along the handrail."""
    im = img()
    n = noise(391)
    rng = random.Random(392)
    cols = [rng.uniform(-1, 1) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.07 * cols[x] + 0.03 * n[y][x] + 0.03 * math.sin(y * 0.7 + x)
            im.putpixel((x, y), px(shade(WALNUT, k)))
    return im


def rail_gilt(clean):
    """Gilt for the rail's cap and collars: banded so it reads as metal, dull under the Blight, bright once cleansed
    (when it catches a little light of its own)."""
    base = img()
    mask = empty_mask()
    n = noise(401)
    col = GILT_CLEAN if clean else GILT
    for y in range(16):
        for x in range(16):
            k = [1.18, 1.05, 0.95, 0.85][y % 4] + 0.03 * n[y][x]
            if (x + y) % 7 == 0:
                k += 0.08
            base.putpixel((x, y), px(shade(col, k if clean else k * 0.9)))
            if clean:
                mask[y][x] = 0.35 if y % 4 == 0 else 0.18
    return base, mask


# --- ring three: the Scriptorium -------------------------------------------------------------------------------------
# The writing hand's own: quill shafts (a hollow calamus, the gaps' bridges and the racks' quills), the steel nibs on the
# inkwells (a lit slit of the Font they write with), and the seals' red wax (pressed with the Archivist's mark, which
# lights gold once the seal is poured).

QUILL = (0xE6, 0xD8, 0xB6)         # the shaft: vellum-cream, a touch warmer
QUILL_HORN = (0xC8, 0xA6, 0x6C)    # the calamus wall's horn, round the hollow
QUILL_HOLLOW = (0x4C, 0x3C, 0x2C)
STEEL = (0x3A, 0x3E, 0x46)
STEEL_HI = (0x74, 0x7A, 0x86)
FONT_LIT = (0xFA, 0xF2, 0xDA)      # the Font a nib writes with, lit in its slit
WAX = (0x8C, 0x16, 0x1A)
WAX_DEEP = (0x52, 0x0A, 0x0E)
WAX_HI = (0xC8, 0x40, 0x38)
MARK = (0xFF, 0xD0, 0x6A)          # the seal's mark, lit once poured


def quill_end():
    """A quill shaft's end, cut square: a thick cream wall round the hollow calamus, a band of horn at its inner edge."""
    im = img()
    n = noise(411)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            if e == 0:
                c = shade(QUILL, 0.78)
            elif e == 1:
                c = shade(QUILL, 1.07 if (x == 1 or y == 1) else 0.9)
            elif e <= 4:
                c = shade(QUILL, 1.0 + (0.035 if e % 2 else -0.02) + 0.02 * n[y][x])
            elif e == 5:
                c = shade(QUILL_HORN, 0.86 if (x == 5 or y == 5) else 1.06)
            else:
                # the hollow: shadowed under its upper and left walls
                c = shade(QUILL_HOLLOW, 0.75 if (x == 6 or y == 6) else 1.0 + 0.08 * n[y][x])
            im.putpixel((x, y), px(c))
    return im


def quill_side():
    """A quill shaft along its length: cream with fine fibres running with it, the groove down its middle, a horn sheen
    down one side (texture y runs along the shaft's axis)."""
    im = img()
    n = noise(421)
    rng = random.Random(422)
    cols = [rng.uniform(-1, 1) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.03 * cols[x] + 0.018 * n[y][x]
            c = shade(QUILL, k)
            if x == 0 or x == 15:
                c = shade(QUILL, 0.8)
            elif x in (7, 8):
                c = shade(QUILL, 0.86 if x == 7 else 0.93)       # the groove
            elif x in (3, 4):
                c = mix(c, (0xFF, 0xF8, 0xE6), 0.35 if x == 3 else 0.18)   # the sheen
            elif x == 13:
                c = mix(shade(QUILL, 0.92), QUILL_HORN, 0.25)
            im.putpixel((x, y), px(c))
    return im


def nib_top():
    """A steel nib from above: dark steel bevelled, its slit down the middle lit with the Font, the breather hole in it."""
    base = img()
    mask = empty_mask()
    n = noise(431)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            k = 1.0 + 0.05 * n[y][x]
            if e == 0:
                k = 0.7 if (x == 15 or y == 15) else 1.6
            elif e == 1:
                k = 1.25 if (x == 1 or y == 1) else 0.8
            c = shade(STEEL, k)
            hole = 6 <= x <= 9 and 6 <= y <= 9 and not (x in (6, 9) and y in (6, 9))
            slit = x in (7, 8) and 1 <= y <= 14
            if hole or slit:
                c = mix(STEEL, FONT_LIT, 0.55)
                mask[y][x] = 1.0 if hole and 7 <= x <= 8 and 7 <= y <= 8 else 0.85
            elif x in (6, 9) and 1 <= y <= 14:
                c = shade(STEEL, 0.6)                               # the slit's cut edge
                mask[y][x] = 0.18
            base.putpixel((x, y), px(c))
    return base, mask


def nib_side():
    """A steel nib's side: steel plates stepping down to the shoulder, the slit lit down the middle to its tip."""
    base = img()
    mask = empty_mask()
    n = noise(441)
    for y in range(16):
        for x in range(16):
            k = [1.25, 1.05, 0.95, 0.88][y % 4 if y < 8 else 3] + 0.05 * n[y][x]
            if x == 0 or x == 15:
                k *= 0.72
            elif x == 1:
                k *= 1.15
            if y == 8:
                k = 1.5                                             # the shoulder's bright edge
            elif y == 15:
                k = 0.6
            c = shade(STEEL, k) if y != 8 else mix(STEEL, STEEL_HI, 0.8)
            if x in (7, 8) and y < 12:
                c = mix(STEEL, FONT_LIT, 0.55)
                mask[y][x] = 0.9
            elif x in (6, 9) and y < 12:
                mask[y][x] = 0.2
            base.putpixel((x, y), px(c))
    return base, mask


def wax_mark(x, y):
    """The Archivist's mark pressed in a seal: an eye with a quill's stroke through it."""
    return ((y in (6, 9) and 6 <= x <= 9) or (y in (7, 8) and x in (4, 5, 10, 11)) or (y in (7, 8) and x in (7, 8))
            or (x in (7, 8) and (3 <= y <= 4 or 11 <= y <= 12)))


def wax(lit):
    """Deep red sealing wax, glossy where it pooled, a raised lip round a pressed channel at the block's edge and the
    mark pressed in its face; poured (lit), it stands raised and the mark glows gold."""
    base = img()
    mask = empty_mask()
    n = noise(451)
    s = smooth(452, 8)
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            k = (1.06 if lit else 1.0) + 0.07 * s[y][x] + 0.03 * n[y][x]
            c = shade(WAX, k)
            if s[y][x] > 0.45 and (x + y) % 3 == 0:
                c = mix(c, WAX_HI, 0.45)                             # the gloss where it pooled
            if e == 0:
                c = shade(WAX, 1.18 if (x == 0 or y == 0) else 0.82)  # the lip
            elif e == 1:
                c = shade(WAX_DEEP, 0.95)                             # the pressed channel
            elif e == 2 and (x == 2 or y == 2):
                c = shade(WAX_DEEP, 1.25)
            if wax_mark(x, y):
                if lit:
                    c = MARK
                    mask[y][x] = 0.9
                else:
                    c = shade(WAX_DEEP, 0.8)
            elif wax_mark(x - 1, y - 1) and not lit:
                c = mix(WAX, WAX_HI, 0.5)                             # the impression's lit lower edge
            elif lit and any(wax_mark(x + dx, y + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                c = mix(c, MARK, 0.22)
                mask[y][x] = 0.2
            base.putpixel((x, y), px(c))
    return base, mask


def ink_flood():
    """Ink risen deep in a gutter (ring three's seeded ground): glossy violet-black, a little see-through, slow swirls
    of the Blight's violet in it and a sheen of the page's light along its top."""
    im = img()
    s = smooth(461, 6)
    n = noise(462)
    for y in range(16):
        for x in range(16):
            k = 1.0 + 0.25 * s[y][x] + 0.05 * n[y][x]
            c = shade(INK, k)
            if s[y][x] > 0.4:
                c = mix(c, (0x3A, 0x22, 0x5E), 0.35)          # a swirl of violet
            if (x + 2 * y) % 11 == 0 and s[y][x] < -0.2:
                c = mix(c, (0x9A, 0x8C, 0xB8), 0.3)           # the sheen
            im.putpixel((x, y), px(c, 228))
    return im


# --- the set -------------------------------------------------------------------------------------------------------

def textures():
    """name -> (base image, glow mask or None, glow colour, animated). Shared by the preview."""
    t = {}
    for v in range(3):
        t['archivist_tissue_%d' % v] = (tissue(v), None, None, False)
    t['archivist_tissue_deep'] = (tissue_deep(), None, None, False)
    b, m = crust_edge()
    t['archivist_crust_edge'] = (b, m, ANNEX, True)
    b, m = vein()
    t['archivist_vein'] = (b, m, ANNEX, True)
    t['archivist_vein_cleansed'] = (b, m, WARM, False)
    t['archivist_plate'] = (plate(), None, None, False)
    t['archivist_plate_rib'] = (plate_rib(), None, None, False)
    t['archivist_plate_cap'] = (plate_cap(), None, None, False)
    b, m = lamp()
    t['archivist_lamp'] = (b, m, WARM, False)
    t['archivist_iris_blade_0'] = (iris_blade(0), None, None, False)
    t['archivist_iris_blade_1'] = (iris_blade(1), None, None, False)
    b, m = seam_end()
    t['archivist_iris_seam'] = (b, m, ANNEX, True)
    t['archivist_iris_seam_cleansed'] = (b, m, WARM, False)
    b, m = seam_side()
    t['archivist_iris_seam_side'] = (b, m, ANNEX, True)
    t['archivist_iris_seam_side_cleansed'] = (b, m, WARM, False)
    b, m = iris_rim()
    t['archivist_iris_rim'] = (b, m, ANNEX, True)
    t['archivist_iris_rim_open'] = (b, m, WARM, False)
    t['archivist_socket_rim'] = (socket_rim(), None, None, False)
    t['archivist_socket_lid'] = (socket_lid(), None, None, False)
    t['archivist_lens'] = (lens(), None, None, False)
    b, m = lens_rim()
    t['archivist_lens_rim'] = (b, m, WARM, False)
    b, m = eye_iris(0)
    t['archivist_eye_iris'] = (b, None, None, False)
    b, m = eye_iris(1)
    t['archivist_eye_iris_glint'] = (b, m, IRIS_IN, False)
    t['archivist_eye_pupil'] = (eye_pupil(), None, None, False)
    for c in range(4):
        b, m = battery_shell(c)
        t['archivist_battery_shell_%d' % c] = (b, m if c >= 2 else None, WARM, False)
        b, m = battery_core(c)
        t['archivist_battery_core_%d' % c] = (b, m if c >= 1 else None, WARM, False)
    b, m = marrow(False)
    t['archivist_marrow'] = (b, m, ANNEX, True)
    b, m = marrow(True)
    t['archivist_marrow_cleansed'] = (b, m, WARM, False)
    b, m = marrow_core(False)
    t['archivist_marrow_core'] = (b, m, ANNEX, True)
    b, m = marrow_core(True)
    t['archivist_marrow_core_cleansed'] = (b, m, WARM, False)
    t['archivist_well_rim'] = (well_rim(), None, None, False)
    t['archivist_well_bed'] = (well_bed(), None, None, False)
    t['archivist_pad'] = (pad(), None, None, False)
    for lit in (0, 1):
        b, m = pad_ring(lit)
        t['archivist_pad_ring' + ('_lit' if lit else '')] = (b, m if lit else None, WARM, False)
        b, m = pad_core(lit)
        t['archivist_pad_core' + ('_lit' if lit else '')] = (b, m if lit else None, WARM, False)
    t['archivist_rift_lip'] = (rift_lip(), None, None, False)
    b, m = rift_seam()
    t['archivist_rift_seam'] = (b, m, ANNEX, True)
    t['archivist_rift_seam_cleansed'] = (b, m, WARM, False)
    # hard light: drawn full-bright itself (no separate glow layer)
    t['archivist_light_bridge'] = (bridge(False)[0], None, None, False)
    t['archivist_light_bridge_rail'] = (bridge(True)[0], None, None, False)
    # ring two, the Stacks
    t['archivist_vellum'] = (vellum(), None, None, False)
    t['archivist_ink'] = (ink(), None, None, False)
    t['archivist_shelf'] = (walnut(), None, None, False)
    t['archivist_shelf_top'] = (walnut(323, top=True), None, None, False)
    for v in range(4):
        t['archivist_books_%d' % v] = (books(v), None, None, False)
    for v in range(4):
        b, m = specimen(v)
        t['archivist_specimen_%d' % v] = (b, m, FLUID_GLOW, False)
    t['archivist_rail_wood'] = (rail_wood(), None, None, False)
    t['archivist_rail_gilt'] = (rail_gilt(False)[0], None, None, False)
    b, m = rail_gilt(True)
    t['archivist_rail_gilt_cleansed'] = (b, m, WARM, False)
    t['archivist_index'] = (index_stone(False)[0], None, None, False)
    b, m = index_stone(True)
    t['archivist_index_lit'] = (b, m, MAGENTA, False)
    t['archivist_desk'] = (desk_top(), None, None, False)
    t['archivist_desk_side'] = (desk_side(), None, None, False)
    # ring three, the Scriptorium
    t['archivist_quill_end'] = (quill_end(), None, None, False)
    t['archivist_quill'] = (quill_side(), None, None, False)
    b, m = nib_top()
    t['archivist_nib_top'] = (b, m, FONT_LIT, False)
    b, m = nib_side()
    t['archivist_nib'] = (b, m, FONT_LIT, False)
    t['archivist_wax'] = (wax(False)[0], None, None, False)
    b, m = wax(True)
    t['archivist_wax_lit'] = (b, m, MARK, False)
    # ring three's seeded ground: deep ink on its tide
    t['archivist_ink_flood'] = (ink_flood(), None, None, False)
    return t


TRANSLUCENT = {'archivist_lens', 'archivist_ink_flood', 'archivist_light_bridge', 'archivist_light_bridge_rail'} | {'archivist_battery_shell_%d' % c for c in range(4)}
# textures whose glow layer is shared with another (same mask, same colour): name -> the glow texture's name
FACES = ['down', 'up', 'north', 'south', 'west', 'east']


def save_png(im, name, animated):
    im.save(os.path.join(TEX, name + '.png'))
    meta = os.path.join(TEX, name + '.png.mcmeta')
    if animated:
        with open(meta, 'w') as f:
            json.dump({'animation': {'frametime': 2, 'interpolate': True}}, f, indent=2)
            f.write('\n')
    elif os.path.exists(meta):
        os.remove(meta)


def write(path, obj):
    with open(path, 'w') as f:
        json.dump(tidy(obj), f, indent=2)
        f.write('\n')


def model(faces, glows=None, render='solid', full_bright=False):
    """A cube: faces = {face: texture key}, textures given separately; glows the same for the full-bright layer."""
    els = [{'from': [0, 0, 0], 'to': [16, 16, 16],
            'faces': {f: {'texture': '#' + faces[f], 'cullface': f} for f in FACES}}]
    if full_bright:
        els[0]['shade'] = False
        els[0]['forge_data'] = {'block_light': 15, 'sky_light': 15}
    if glows:
        els.append({'from': [-0.01, -0.01, -0.01], 'to': [16.01, 16.01, 16.01], 'shade': False,
                    'forge_data': {'block_light': 15, 'sky_light': 15},
                    'faces': {f: {'texture': '#' + glows[f], 'cullface': f} for f in FACES}})
    if glows and render == 'solid':
        render = 'cutout'
    return {'parent': 'block/block', 'render_type': 'minecraft:' + render, 'elements': els}


FULL_BRIGHT = {'archivist_light_bridge', 'archivist_light_bridge_rail'}


def simple_model(tex, glow=False, render=None):
    t = 'relicforge:block/' + tex
    m = model({f: 'all' for f in FACES}, {f: 'glow' for f in FACES} if glow else None,
              render or ('translucent' if tex in TRANSLUCENT else 'solid'), full_bright=tex in FULL_BRIGHT)
    m['textures'] = {'particle': t, 'all': t}
    if glow:
        m['textures']['glow'] = t + '_glow'
    return m


def main():
    tex = textures()
    for name, (base, mask, colour, animated) in tex.items():
        save_png(base, name, False)
        if mask is not None:
            save_png(glow_from(mask, colour, animated), name + '_glow', animated)

    def mdl(name, texname=None, **kw):
        texname = texname or name
        write(os.path.join(MODELS, name + '.json'), simple_model(texname, tex[texname][1] is not None, **kw))
        return 'relicforge:block/' + name

    def states(block, variants):
        write(os.path.join(STATES, block + '.json'), {'variants': variants})

    # plain blocks
    for b in ['archivist_tissue_deep', 'archivist_crust_edge', 'archivist_plate', 'archivist_plate_rib',
              'archivist_plate_cap', 'archivist_lamp', 'archivist_socket_rim', 'archivist_socket_lid', 'archivist_lens',
              'archivist_lens_rim', 'archivist_eye_pupil', 'archivist_well_rim', 'archivist_well_bed', 'archivist_pad']:
        states(b, {'': {'model': mdl(b)}})
    # the lens's rim and the lamp are light themselves; the rest take the world's light
    states('archivist_tissue', {'variant=%d' % v: {'model': mdl('archivist_tissue_%d' % v)} for v in range(3)})
    for b in ['archivist_vein', 'archivist_marrow', 'archivist_marrow_core']:
        states(b, {'cleansed=false': {'model': mdl(b)}, 'cleansed=true': {'model': mdl(b + '_cleansed')}})
    states('archivist_iris_blade', {'blade=%d' % v: {'model': mdl('archivist_iris_blade_%d' % v)} for v in range(2)})
    states('archivist_iris_rim', {'open=false': {'model': mdl('archivist_iris_rim')},
                                  'open=true': {'model': mdl('archivist_iris_rim_open')}})
    states('archivist_eye_iris', {'glint=false': {'model': mdl('archivist_eye_iris')},
                                  'glint=true': {'model': mdl('archivist_eye_iris_glint')}})
    for part in ('shell', 'core'):
        b = 'archivist_battery_' + part
        states(b, {'charge=%d' % c: {'model': mdl('%s_%d' % (b, c))} for c in range(4)})
    for part in ('ring', 'core'):
        b = 'archivist_pad_' + part
        states(b, {'lit=false': {'model': mdl(b)}, 'lit=true': {'model': mdl(b + '_lit')}})

    rift = {}
    for seam in (False, True):
        for clean in (False, True):
            name = 'archivist_rift_seam' + ('_cleansed' if clean else '') if seam else 'archivist_rift_lip'
            rift['cleansed=%s,seam=%s' % (str(clean).lower(), str(seam).lower())] = {'model': mdl(name)}
    states('archivist_rift_lip', rift)
    states('archivist_light_bridge', {'rail=false': {'model': mdl('archivist_light_bridge')},
                                      'rail=true': {'model': mdl('archivist_light_bridge_rail')}})

    # the iris seam: a column, its lit face at the ends of its axis (a door's face on x, a socket's on y), the lit line
    # down its sides running along the axis
    seam_variants = {}
    for clean in (False, True):
        sfx = '_cleansed' if clean else ''
        e, s = 'relicforge:block/archivist_iris_seam' + sfx, 'relicforge:block/archivist_iris_seam_side' + sfx
        faces = {'down': 'end', 'up': 'end', 'north': 'side', 'south': 'side', 'west': 'side', 'east': 'side'}
        m = model(faces, {f: faces[f] + '_glow' for f in FACES}, 'cutout')
        m['textures'] = {'particle': e, 'end': e, 'side': s, 'end_glow': e + '_glow', 'side_glow': s + '_glow'}
        name = 'archivist_iris_seam' + sfx
        write(os.path.join(MODELS, name + '.json'), m)
        ref = 'relicforge:block/' + name
        c = 'true' if clean else 'false'
        seam_variants['axis=y,cleansed=' + c] = {'model': ref}
        seam_variants['axis=z,cleansed=' + c] = {'model': ref, 'x': 90}
        seam_variants['axis=x,cleansed=' + c] = {'model': ref, 'x': 90, 'y': 90}
    states('archivist_iris_seam', seam_variants)

    # ring two, the Stacks
    for b in ['archivist_vellum', 'archivist_ink']:
        states(b, {'': {'model': mdl(b)}})
    states('archivist_shelf', {'': {'model': column_model('archivist_shelf', 'archivist_shelf_top', 'archivist_shelf', tex)}})
    states('archivist_books', {'variant=%d' % v: {'model': column_model(
        'archivist_books_%d' % v, 'archivist_shelf_top', 'archivist_books_%d' % v, tex)} for v in range(4)})
    states('archivist_specimen', {'variant=%d' % v: {'model': column_model(
        'archivist_specimen_%d' % v, 'archivist_shelf_top', 'archivist_specimen_%d' % v, tex)} for v in range(4)})
    states('archivist_desk', {'': {'model': column_model('archivist_desk', 'archivist_desk', 'archivist_desk_side', tex)}})
    states('archivist_index', {'lit=false': {'model': mdl('archivist_index')},
                               'lit=true': {'model': mdl('archivist_index_lit')}})
    for clean in (False, True):
        name = 'archivist_rail' + ('_cleansed' if clean else '')
        write(os.path.join(MODELS, name + '.json'), rail_model(clean))
    states('archivist_rail', {'cleansed=false': {'model': 'relicforge:block/archivist_rail'},
                              'cleansed=true': {'model': 'relicforge:block/archivist_rail_cleansed'}})

    # ring three, the Scriptorium: the quill shaft a column (its hollow end at the ends of its axis), the nib its own top
    # over lit sides, the wax plain cubes (the poured one with its lit mark)
    column_model('archivist_quill', 'archivist_quill_end', 'archivist_quill', tex)
    states('archivist_quill', {'axis=y': {'model': 'relicforge:block/archivist_quill'},
                               'axis=z': {'model': 'relicforge:block/archivist_quill', 'x': 90},
                               'axis=x': {'model': 'relicforge:block/archivist_quill', 'x': 90, 'y': 90}})
    e, s = 'relicforge:block/archivist_nib_top', 'relicforge:block/archivist_nib'
    faces = {'down': 'end', 'up': 'end', 'north': 'side', 'south': 'side', 'west': 'side', 'east': 'side'}
    m = model(faces, {f: faces[f] + '_glow' for f in FACES}, 'cutout')
    m['textures'] = {'particle': s, 'end': e, 'side': s, 'end_glow': e + '_glow', 'side_glow': s + '_glow'}
    import qa_booth_fixes   # photo booth 2026-12-07: the nib takes a nib's shape (qa_booth_fixes.nib)
    qa_booth_fixes.nib()
    states('archivist_nib', {'': {'model': 'relicforge:block/archivist_nib'}})
    states('archivist_wax', {'': {'model': mdl('archivist_wax')}})
    states('archivist_wax_lit', {'': {'model': mdl('archivist_wax_lit')}})
    states('archivist_ink_flood', {'': {'model': mdl('archivist_ink_flood')}})

    # the blocks redo (Region 6): the shaped blocks, over the v1 blockstates of the blocks they dress
    import gen_inside_blocks_v2
    gen_inside_blocks_v2.build()


def column_model(name, end, side, tex):
    """A cube with its own top and bottom (end) and sides; the sides' glow layer, if they have one, over them."""
    e, s = 'relicforge:block/' + end, 'relicforge:block/' + side
    faces = {'down': 'end', 'up': 'end', 'north': 'side', 'south': 'side', 'west': 'side', 'east': 'side'}
    m = model(faces)
    m['textures'] = {'particle': s, 'end': e, 'side': s}
    if tex[side][1] is not None:
        m['elements'].append({'from': [-0.01, -0.01, -0.01], 'to': [16.01, 16.01, 16.01], 'shade': False,
                              'forge_data': {'block_light': 15, 'sky_light': 15},
                              'faces': {f: {'texture': '#side_glow', 'cullface': f} for f in ('north', 'south', 'west', 'east')}})
        m['textures']['side_glow'] = s + '_glow'
        m['render_type'] = 'minecraft:cutout'
    write(os.path.join(MODELS, name + '.json'), m)
    return 'relicforge:block/' + name


# A gallery rail runs along the hall (x): a walnut plinth, square balusters with gilt collars, a walnut handrail under a
# gilt cap. Boxes [from, to, texture]; the balusters stand every four so the run tiles block to block.
RAIL_BOXES = [([0, 0, 5], [16, 2, 11], 'wood')] + \
             [([x, 2, 7], [x + 2, 11, 9], 'wood') for x in (1, 5, 9, 13)] + \
             [([x - 0.5, 11, 6.5], [x + 2.5, 12.5, 9.5], 'gilt') for x in (1, 5, 9, 13)] + \
             [([0, 12.5, 5.5], [16, 15, 10.5], 'wood'), ([0, 15, 6], [16, 16, 10], 'gilt')]


def rail_model(clean):
    els = []
    for frm, to, t in RAIL_BOXES:
        faces = {}
        for f in FACES:
            face = {'texture': '#' + t}
            if (f == 'west' and frm[0] == 0) or (f == 'east' and to[0] == 16) or (f == 'down' and frm[1] == 0):
                face['cullface'] = f
            faces[f] = face
        els.append({'from': frm, 'to': to, 'faces': faces})
        if clean and t == 'gilt':
            glow = {f: dict(v, texture='#gilt_glow') for f, v in faces.items()}
            els.append({'from': [c - 0.01 for c in frm], 'to': [c + 0.01 for c in to], 'shade': False,
                        'forge_data': {'block_light': 15, 'sky_light': 15}, 'faces': glow})
    g = 'relicforge:block/archivist_rail_gilt' + ('_cleansed' if clean else '')
    w = 'relicforge:block/archivist_rail_wood'
    m = {'parent': 'block/block', 'render_type': 'minecraft:' + ('cutout' if clean else 'solid'),
         'ambientocclusion': False, 'textures': {'particle': w, 'wood': w, 'gilt': g}, 'elements': els}
    if clean:
        m['textures']['gilt_glow'] = g + '_glow'
    return m


if __name__ == '__main__':
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
