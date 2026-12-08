#!/usr/bin/env python3
"""The Blight's block set v3 (part 4, the Works, build step 1): textures, models and blockstates for plating, ribbed
pillars, chitin stairs/slabs/walls, truss, struts, gantries, pipes, membranes, glyph plates, grilles, lenses and
rotors, and the large quiet chitin.

Same rules as tools/gen_blight_blocks.py (whose palette and helpers this uses): chitin from the one ramp, every lit
part greyscale on an overlay the Hive's colour tints (tint index 0). New here is nacre, a pale bone-gold drawn
straight into the base for the Hive's arcane inlay (glyphs, rivets, inscriptions), never tinted, so energy and writing
read apart. Plating, chitin and glyph plates are drawn larger than a block (32 or 64 px) and a baked-model wrapper
(client/blight/TiledModel) picks each face's quarter or glyph from its position. Project file
blight/blight-works-design.md, section 5. Run from the repository root after gen_blight_blocks.py:
python3 tools/gen_blight_works_blocks.py
"""
import json
import math
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_blight_blocks import (CLEAR, ITEMS, MODELS, STATES, TEX, cells, hex_dist, lit, overlay_cube, save,  # noqa: E402
                               save_animated, swell, tone)

NACRE = (214, 204, 178, 255)
NACRE_M = (176, 166, 140, 255)
NACRE_D = (118, 110, 92, 255)
SIDES = ("down", "up", "north", "south", "west", "east")


def canvas(w=16, h=16):
    return Image.new("RGBA", (w, h), CLEAR)


def jit(seed, w=16, h=16):
    rng = random.Random(seed)
    return [[rng.uniform(-1, 1) for _ in range(w)] for _ in range(h)]


def plate(im, x0, y0, x1, y1, face, n=None, chamfer=1, hi=2.6, lo=-2.2, recess=False):
    """A bevelled plate: its top and left rims catch the light, its bottom and right fall into shadow, corners cut by
    chamfer. recess flips the light (a panel sunk into the surface)."""
    if recess:
        hi, lo = lo * 0.8, hi * 0.6
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            cx, cy = min(x - x0, x1 - x), min(y - y0, y1 - y)
            if cx + cy < chamfer:
                continue
            top, left = (y - y0) <= (y1 - y), (x - x0) <= (x1 - x)
            if chamfer and cx + cy == chamfer:
                t = face + (hi if top and left else lo if not top and not left else 0.4)
            elif cy == 0:
                t = face + (hi if top else lo)
            elif cx == 0:
                t = face + (hi * 0.75 if left else lo * 0.9)
            else:
                t = face
            if n is not None:
                t += 0.22 * n[y % len(n)][x % len(n[0])]
            im.putpixel((x, y), tone(t))


def rivet(im, x, y):
    im.putpixel((x, y), NACRE_M)
    if x + 1 < im.width and y + 1 < im.height:
        im.putpixel((x + 1, y + 1), tone(0.6))


# --- chitin v3 and plating (large, 32 px: one panel spans 2x2 blocks) --------------------------------------------------

def chitin_large():
    """Chitin v3: big quiet plates, two to a block row (so a wall of it is calm next to the detailed blocks), each an
    elongated hex with 2:1 edges, a soft spine, wide flat flanks and a lit lip where it overlaps the plate below."""
    W = 32
    im = canvas(W, W)
    n = jit(41, W, W)

    def top(j, x):
        return 16 * j + abs(((x + 8 * j) % 16) - 8) / 2

    for y in range(W):
        for x in range(W):
            j = -2
            while top(j + 1, x) <= y:
                j += 1
            cx = (x + 8 * j) % 16
            dy = y - top(j, x)
            span = top(j + 1, x) - top(j, x)
            if cx == 0:
                t = 0.8
            elif dy < 1:
                t = 1.2
            elif span - dy <= 1:
                t = 8.2 if cx < 8 else 6.8
            elif span - dy <= 2:
                t = 5.6
            else:
                g = dy / span
                t = 2.8 + 2.2 * g
                if cx in (7, 8):
                    t += 1.0           # the spine, soft
                elif cx == 1:
                    t += 1.1           # left flank faces the light
                elif cx == 15:
                    t -= 0.9
                t += (0.0, 0.5, -0.4, 0.25)[(j % 2) * 2 + ((x + 8 * j) // 16) % 2]
            im.putpixel((x, y), tone(t + 0.2 * n[y][x]))
    return im


def _plating_cell(h, v):
    """One 16 px cell of the connected plating sheet. h is the block's place across its panel (0 alone, 1 its first,
    2 its middle, 3 its last), v the same down it (0 alone, 1 top, 2 middle, 3 bottom). Panels are up to 3x3 blocks:
    a bevelled frame round the whole panel, a groove inside it, a recessed field with faint machining, a lit hex boss
    on the middle block with lit seams out from it to the frame (a cross on a 3x3), a lit node where four blocks meet
    on a 2x2, nacre rivets in the field's corners and nacre ticks on the frame's midlines."""
    base, glow = canvas(), canvas()
    n = jit(43 + h * 4 + v)
    left, right, top, bottom = h in (0, 1), h in (0, 3), v in (0, 1), v in (0, 3)
    for y in range(16):
        for x in range(16):
            t = 3.0 + (0.6 if (x + y) % 8 == 0 else 0.0)
            # The frame and groove, side by side; the nearer edge wins.
            for d, edge, lit_side in ((x, left, True), (15 - x, right, False), (y, top, True), (15 - y, bottom, False)):
                if not edge or d > 4:
                    continue
                f = ((7.4, 4.8, 4.2, 1.4, 2.0) if lit_side else (1.0, 3.2, 4.0, 1.4, 3.8))[d]
                t = f if d < 4 or t == 3.0 or t == 3.6 else t
                if d < 3:
                    break
            # Outer corners cut on the diagonal.
            for cx, cy, ex, ey in ((0, 0, left, top), (15, 0, right, top), (0, 15, left, bottom), (15, 15, right, bottom)):
                if ex and ey:
                    k = abs(x - cx) + abs(y - cy)
                    if k < 2:
                        t = 1.0
                    elif k == 2:
                        t = 7.0 if (cx, cy) == (0, 0) else 1.2 if (cx, cy) == (15, 15) else 4.6
            base.putpixel((x, y), tone(t + 0.18 * n[y][x]))
    inner = lambda x, y: (not left or x > 4) and (not right or x < 11) and (not top or y > 4) and (not bottom or y < 11)
    if h in (0, 2) and v in (0, 2):
        r = 4.4 if (h, v) == (0, 0) else 5.6
        for y in range(16):
            for x in range(16):
                d = hex_dist(x + 0.5, y + 0.5, 8, 8) / r
                if d > 1:
                    continue
                ang = math.atan2(y + 0.5 - 8, x + 0.5 - 8)
                if d > 0.78:
                    t = 5.0 + 2.6 * -math.sin(ang + math.pi / 4)
                elif d > 0.42:
                    t = 4.6 + 0.8 * (1 - d)
                else:
                    t = 0.8
                    glow.putpixel((x, y), lit(255 if d < 0.28 else 140))
                base.putpixel((x, y), tone(t + 0.12 * n[y][x]))
    # Seams from the boss's block out to the frame: across a middle row, down a middle column.
    if h in (1, 3) and v in (0, 2):
        for x in range(16):
            if inner(x, 8) and not (h == 1 and x < 4) and not (h == 3 and x > 11):
                base.putpixel((x, 7), tone(0.5))
                base.putpixel((x, 8), tone(0.5))
                base.putpixel((x, 9), tone(4.8))
                glow.putpixel((x, 7), lit(70))
                glow.putpixel((x, 8), lit(130))
    if v in (1, 3) and h in (0, 2):
        for y in range(16):
            if inner(8, y) and not (v == 1 and y < 4) and not (v == 3 and y > 11):
                base.putpixel((7, y), tone(0.5))
                base.putpixel((8, y), tone(0.5))
                base.putpixel((9, y), tone(4.8))
                glow.putpixel((7, y), lit(70))
                glow.putpixel((8, y), lit(130))
    # Where four blocks meet inside a 2x2 (or at the 3x3's inner corners): a lit node.
    if h in (1, 3) and v in (1, 3):
        cx, cy = (15 if h == 1 else 0), (15 if v == 1 else 0)
        for dx in (0, 1):
            for dy in (0, 1):
                x, y = abs(cx - dx), abs(cy - dy)
                if dx == 0 and dy == 0:
                    base.putpixel((x, y), tone(0.6))
                    glow.putpixel((x, y), lit(230))
                else:
                    base.putpixel((x, y), tone(6.0))
    for (x, y, ok) in ((5, 5, left and top), (10, 5, right and top), (5, 10, left and bottom), (10, 10, right and bottom)):
        if ok:
            rivet(base, x, y)
    for (pts, ok) in ((((7, 1), (8, 1)), top and h in (0, 2)), (((7, 14), (8, 14)), bottom and h in (0, 2)),
                      (((1, 7), (1, 8)), left and v in (0, 2)), (((14, 7), (14, 8)), right and v in (0, 2))):
        if ok:
            for p in pts:
                base.putpixel(p, NACRE_D)
    return base, glow


def plating():
    """Connected plating: a 64x64 sheet of 16 cells (column: across the panel, row: down it); TiledModel picks each
    face's cell from which neighbours on that face are plating too, in panels of up to 3x3."""
    base, glow = canvas(64, 64), canvas(64, 64)
    for v in range(4):
        for h in range(4):
            b, g = _plating_cell(h, v)
            base.paste(b, (h * 16, v * 16))
            glow.paste(g, (h * 16, v * 16))
    return base, glow


# --- pillars, struts, truss, gantry -----------------------------------------------------------------------------------

def pillar_side():
    """Ribbed pillar: flutes in threes (lit edge, face, groove), banded collars at each end with nacre studs, and the
    Hive's light running up the middle groove, brighter in beads."""
    base, glow = canvas(), canvas()
    n = jit(47)
    for y in range(16):
        for x in range(16):
            t = (7.0, 5.0, 3.8, 1.4)[x % 4] + 0.2 * n[y][x]
            if y in (0, 15):
                t = 1.0
            elif y == 1:
                t = 8.4
            elif y == 2:
                t = 5.2
            elif y == 3:
                t = 2.0
            elif y == 12:
                t = 7.2
            elif y == 13:
                t = 4.6
            elif y == 14:
                t = 2.2
            base.putpixel((x, y), tone(t))
            if x == 7 and 4 <= y <= 11:
                base.putpixel((x, y), tone(0.5))
                glow.putpixel((x, y), lit(250 if y in (5, 9) else 180))
    for x in (1, 5, 9, 13):
        base.putpixel((x, 13), NACRE_M)
    return base, glow


def pillar_top():
    """A pillar's end: hexagonal rings stepping in to a lit core."""
    base, glow = canvas(), canvas()
    for y in range(16):
        for x in range(16):
            d = hex_dist(x + 0.5, y + 0.5, 8, 8)
            edge = min(x, y, 15 - x, 15 - y)
            if edge == 0:
                t = 7.4 if x == 0 or y == 0 else 1.4
            elif d < 1.6:
                t = 0.6
                glow.putpixel((x, y), lit(240))
            elif d < 2.6:
                t = 8.0 if (x + y) < 16 else 4.0
            else:
                t = (4.8, 3.4, 2.4)[int(d) % 3]
            base.putpixel((x, y), tone(t))
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        base.putpixel((x, y), NACRE_D)
    return base, glow


def strut():
    """A strut (a thin post, 6 px across): one texture whose middle six columns are the post's flank (ribs falling from
    lit to dark) and whose middle 6x6 is its end; collars at both ends and the middle."""
    im = canvas()
    for y in range(16):
        for x in range(16):
            c = x - 5
            t = (7.2, 5.6, 4.6, 4.0, 3.0, 1.8)[max(0, min(5, c))]
            if y in (0, 15):
                t -= 1.5
            elif y in (1, 7, 8):
                t += 1.6
            elif y in (2, 9):
                t -= 0.6
            im.putpixel((x, y), tone(t))
    for y in range(5, 11):
        for x in range(5, 11):
            d = max(abs(x - 7.5), abs(y - 7.5))
            im.putpixel((x, y), tone(7.0 if d > 2.4 and (x == 5 or y == 5) else 1.6 if d > 2.4 else 4.4 if d > 1 else 1.0))
    im.putpixel((5, 7), NACRE_M)
    im.putpixel((10, 8), NACRE_D)
    return im


def truss():
    """Truss: an open X-braced frame of chitin you can see through, a lit node where the braces cross and nacre rivets
    in the corners. A run of them reads as one girder."""
    base, glow = canvas(), canvas()
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5, y + 0.5
            edge = min(x, y, 15 - x, 15 - y)
            d1 = abs(px - py) / math.sqrt(2)
            d2 = abs(px + py - 16) / math.sqrt(2)
            node = hex_dist(px, py, 8, 8)
            if node < 2.4:
                base.putpixel((x, y), tone(0.8 if node < 1.3 else 7.6 if py < 8 else 4.0))
                if node < 1.3:
                    glow.putpixel((x, y), lit(230))
            elif edge < 2:
                if edge == 0:
                    t = 7.6 if (x == 0 or y == 0) and not (x == 15 or y == 15) else 1.6
                else:
                    t = 4.6 if (x == 1 or y == 1) else 3.0
                base.putpixel((x, y), tone(t))
            elif d1 < 1.0 or d2 < 1.0:
                lead = (d1 < 1.0 and px < py) or (d2 < 1.0 and px + py < 16)
                base.putpixel((x, y), tone(5.6 if lead else 3.2))
    for (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
        base.putpixel((x, y), NACRE_M)
    return base, glow


def gantry():
    """A gantry's grate (top and underside): a bevelled rim round a plate punched through with a hex lattice of holes,
    so you see down through a walkway. And its 3 px edge strip, riveted in nacre."""
    top = canvas()
    for y in range(16):
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            if edge == 0:
                top.putpixel((x, y), tone(7.4 if x == 0 or y == 0 else 1.4))
                continue
            # A perforation: 2x2 holes on a 4 px pitch, alternate rows offset, each hole's lower-right lip lit.
            row = (y - 1) // 4
            hx = (x - 1 - (2 if row % 2 else 0)) % 4
            hy = (y - 1) % 4
            if hx in (1, 2) and hy in (1, 2) and 2 <= x <= 13 and 2 <= y <= 13:
                continue                               # a hole
            if hx == 3 and hy in (1, 2) or hy == 3 and hx in (1, 2):
                t = 6.2                                # the lip below and right of a hole catches the light
            elif hx == 0 and hy in (1, 2) or hy == 0 and hx in (1, 2):
                t = 2.4
            else:
                t = 4.4
            top.putpixel((x, y), tone(t))
    side = canvas()
    for y in range(16):
        for x in range(16):
            r = y % 16
            t = 7.6 if r == 0 else 1.6 if r == 2 else 4.4
            side.putpixel((x, y), tone(t))
    for x in (2, 8, 13):
        side.putpixel((x, 1), NACRE_M)
    return top, side


# --- pipes, membranes, glyph plates, grilles, lenses, rotors ---------------------------------------------------------

PIPE_FRAMES = 20  # one beat of the Heart (40 ticks at 2 a frame), as every Blight glow


def pipe():
    """A conduit pipe's flank (its length along u, across rows 5 to 10): banded collars, and slots down its middle
    with pulses of the Hive's light travelling along it (animated, one shared clock, so a Work's pipes pulse as one).
    And its joint: a bevelled 7x7 box with a lit node."""
    base = canvas()
    glow = Image.new("RGBA", (16, 16 * PIPE_FRAMES), CLEAR)
    rows = {4: 1.0, 5: 7.6, 6: 5.6, 7: 4.4, 8: 3.6, 9: 2.6, 10: 1.6, 11: 0.8}
    for y in range(16):
        for x in range(16):
            t = rows.get(y, 2.0)
            if x % 8 in (0, 1) and 5 <= y <= 10:
                t += 1.6 if y < 8 else 0.6                  # collars
            elif 7 <= y <= 8 and x % 8 in (3, 4, 5, 6):
                t = 0.4                                     # the slot
                for f in range(PIPE_FRAMES):
                    # One pulse runs the pipe each beat, brightest on the swell.
                    head = (f * 16 / PIPE_FRAMES)
                    dist = (x - head) % 16
                    v = 90 + 165 * math.exp(-(min(dist, 16 - dist) / 1.8) ** 2) * (0.35 + 0.65 * swell(f, PIPE_FRAMES))
                    glow.putpixel((x, y + 16 * f), lit(v))
            base.putpixel((x, y), tone(t))
    joint, joint_g = canvas(), canvas()
    for y in range(16):
        for x in range(16):
            joint.putpixel((x, y), tone(3.0))
    plate(joint, 4, 4, 11, 11, 4.4, chamfer=1)
    for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        joint.putpixel((x, y), tone(0.6))
        joint_g.putpixel((x, y), lit(240))
    for (x, y) in ((5, 5), (10, 10)):
        joint.putpixel((x, y), NACRE_M)
    return base, glow, joint, joint_g


def membrane():
    """A membrane pane: hex cells of translucent light in chitin leading, the whole face tinted the Hive's colour
    (greyscale here). And its edge, plain chitin."""
    pane = canvas()
    for y in range(16):
        for x in range(16):
            _, dx, dy, e = cells([(0.5, 0.5), (8.5, 0.5), (4.5, 8.5), (12.5, 8.5)], x, y)
            if e < 0.9:
                pane.putpixel((x, y), (52, 52, 60, 255))
            else:
                r = math.hypot(dx, dy) / 4.5
                v = int(150 + 80 * max(0, 1 - r))
                pane.putpixel((x, y), (v, v, v, 110 + int(40 * max(0, 1 - r))))
    edge = canvas()
    for y in range(16):
        for x in range(16):
            edge.putpixel((x, y), tone(6.4 if x in (6, 7) else 3.0 if x in (8, 9) else 4.4))
    return pane, edge


def _glyph_strokes(k):
    """Glyph k of the alphabet: a set of (x, y) cells on a 4-wide half grid (mirrored about the middle into 8 columns,
    x 4 to 11) by 10 rows (y 3 to 12). Each is built from a frame (a spine, two posts, a ring, a chevron or a fork),
    then bars, a diagonal and a mark, all mirrored, because the Hive's writing has its symmetry."""
    rng = random.Random(1000 + k * 7919)
    c = set()
    frame = rng.choice(("spine", "posts", "ring", "chevron", "fork", "spine", "posts"))
    if frame == "spine":
        for y in range(rng.randint(0, 2), 10 - rng.randint(0, 2)):
            c.add((0, y))
    elif frame == "posts":
        px = rng.randint(1, 3)
        for y in range(rng.randint(0, 2), 10 - rng.randint(0, 2)):
            c.add((px, y))
    elif frame == "ring":
        y0, y1 = rng.choice(((1, 6), (3, 8), (2, 7)))
        for y in range(y0, y1 + 1):
            c.add((3, y))
        for x in range(4):
            c.add((x, y0))
            c.add((x, y1))
    elif frame == "chevron":
        y0 = rng.randint(0, 4)
        up = rng.random() < 0.5
        for i in range(4):
            c.add((i, y0 + (i if up else 3 - i)))
            c.add((i, y0 + 1 + (i if up else 3 - i)))
    else:  # a fork: a stem below, two arms out and up
        for y in range(5, 10):
            c.add((0, y))
        for i in range(1, 4):
            c.add((i, 5 - i))
        c.add((3, 1))
    for _ in range(rng.randint(1, 3)):    # bars
        y = rng.choice((0, 2, 4, 5, 7, 9))
        for x in range(rng.randint(0, 1), rng.randint(2, 4)):
            c.add((x, y))
    if rng.random() < 0.45:               # a diagonal tail
        y0 = rng.randint(5, 7)
        for i in range(min(3, 10 - y0)):
            c.add((1 + i, y0 + i))
    if rng.random() < 0.7:                # a mark: a dot apart from the strokes
        for _ in range(8):
            m = (rng.randint(1, 3), rng.randint(0, 9))
            if not any((m[0] + dx, m[1] + dy) in c for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                c.add(m)
                break
    return {(x, y) for x, y in c if 0 <= x <= 3 and 0 <= y <= 9}


def glyphs():
    """Glyph plates: a 64x64 sheet of 16 glyphs (4x4), each a bevelled plate with a recessed field and a glyph inlaid
    in nacre. TiledModel shows one per block, picked from its position, so a wall of them reads as writing. The glow is
    a faint lit line round each field."""
    W = 64
    base, glow = canvas(W, W), canvas(W, W)
    n = jit(53, W, W)
    for k in range(16):
        ox, oy = (k % 4) * 16, (k // 4) * 16
        sub = canvas()
        plate(sub, 0, 0, 15, 15, 4.4, n, chamfer=0)  # square outer corners: a cut corner showed through the block
        plate(sub, 2, 2, 13, 13, 1.8, n, chamfer=1, recess=True)
        for (x, y) in _glyph_strokes(k):
            for xx in (7 - x, 8 + x):
                yy = 3 + y
                sub.putpixel((xx, yy), NACRE if (xx + yy) % 5 else NACRE_M)
                if yy + 1 <= 12 and sub.getpixel((xx, yy + 1))[:3] != NACRE[:3]:
                    sub.putpixel((xx, yy + 1), tone(0.5))     # the inlay's shadow
        # Re-stamp the strokes over their shadows.
        for (x, y) in _glyph_strokes(k):
            for xx in (7 - x, 8 + x):
                sub.putpixel((xx, 3 + y), NACRE if (xx + 3 + y) % 5 else NACRE_M)
        base.paste(sub, (ox, oy))
        for i in range(2, 14):
            for (x, y) in ((i, 2), (i, 13), (2, i), (13, i)):
                glow.putpixel((ox + x, oy + y), lit(70))
    return base, glow


GRILLE_FRAMES = 20


def grille():
    """A grille (a vent): louvres between two bevelled stiles, the Hive's light breathing in the gaps (animated on the
    shared clock: in, held, out)."""
    base = canvas()
    glow = Image.new("RGBA", (16, 16 * GRILLE_FRAMES), CLEAR)
    for y in range(16):
        for x in range(16):
            if x < 2 or x > 13:
                t = (7.6, 4.8)[x] if x < 2 else (3.0, 1.2)[x - 14]
            else:
                r = y % 4
                t = (7.4, 4.8, 3.2, 0.4)[r]
                if r == 3:
                    for f in range(GRILLE_FRAMES):
                        breath = swell(f, GRILLE_FRAMES)
                        mid = 1 - abs(x - 7.5) / 7
                        glow.putpixel((x, y + 16 * f), lit(50 + 200 * breath * (0.6 + 0.4 * mid)))
            base.putpixel((x, y), tone(t))
    for y in (1, 14):
        base.putpixel((0, y), NACRE_M)
        base.putpixel((15, y), NACRE_D)
    return base, glow


def lens():
    """A lens: a faceted crystal, all of it tinted the Hive's colour (greyscale facets here), and the chitin cradle it
    sits in."""
    crystal = canvas()
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5, y + 0.5
            facet = (int(px / 4) + int(py / 5)) % 3
            v = (255, 205, 160)[facet]
            if abs(px - py) < 0.8 or abs(px + py - 16) < 0.8:
                v = 255
            if x in (0, 15) or y in (0, 15):
                v = 140
            crystal.putpixel((x, y), (v, v, v, 255))
    cradle = canvas()
    n = jit(59)
    plate(cradle, 0, 0, 15, 15, 4.2, n, chamfer=2)
    plate(cradle, 4, 4, 11, 11, 2.0, n, chamfer=1, recess=True)
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        rivet(cradle, x, y)
    return crystal, cradle


def rotor():
    """A rotor's ring band (its rim, an inscription in nacre round the face, a lit line in the middle) and the axle."""
    band, band_g = canvas(), canvas()
    for y in range(16):
        for x in range(16):
            t = {0: 1.0, 1: 7.8, 2: 5.2, 3: 4.2, 12: 4.0, 13: 2.6, 14: 1.6, 15: 0.8}.get(y, 3.4)
            band.putpixel((x, y), tone(t))
            if y in (7, 8):
                band.putpixel((x, y), tone(0.6))
                band_g.putpixel((x, y), lit(220 if x % 4 else 255))
            elif y in (4, 5, 10, 11) and (x * 3 + y) % 5 < 2:
                band.putpixel((x, y), NACRE if y in (4, 10) else NACRE_M)
    axle = canvas()
    for y in range(16):
        for x in range(16):
            axle.putpixel((x, y), tone((6.8, 5.0, 3.6, 1.6)[x % 4] if y % 8 not in (0, 7) else 7.6 if y % 8 == 0 else 1.2))
    return band, band_g, axle


# --- models ----------------------------------------------------------------------------------------------------------

def tex(name):
    return "relicforge:block/" + name


def faces_all(t, tint=False, uv=None, cull=False):
    out = {}
    for f in SIDES:
        d = {"texture": t}
        if uv:
            d["uv"] = uv
        if tint:
            d["tintindex"] = 0
        if cull:
            d["cullface"] = f
        out[f] = d
    return out


def tiled_cube(base, glow, cells_per_side):
    """A full cube showing the top-left cell of a sheet cells_per_side across; TiledModel moves each face's UVs to
    the cell its position picks."""
    s = 16 / cells_per_side
    uv = [0, 0, s, s]
    elems = [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces_all("#base", uv=uv, cull=True)}]
    textures = {"particle": base, "base": base}
    if glow:
        textures["glow"] = glow
        elems.append({"from": [-0.01, -0.01, -0.01], "to": [16.01, 16.01, 16.01], "shade": False,
                      "faces": faces_all("#glow", tint=True, uv=uv, cull=True)})
    return {"parent": "block/block", "render_type": "minecraft:cutout", "textures": textures, "elements": elems}


def truss_model():
    """The truss: an overlay cube, plus each side again just inside facing in, so through the open frame you see the
    far side's braces (a cube's own back faces are never drawn)."""
    m = overlay_cube(tex("blight_truss"), tex("blight_truss_glow"))
    inward = {"north": ("south", [0, 0, 0.02], [16, 16, 0.02]), "south": ("north", [0, 0, 15.98], [16, 16, 15.98]),
              "west": ("east", [0.02, 0, 0], [0.02, 16, 16]), "east": ("west", [15.98, 0, 0], [15.98, 16, 16]),
              "down": ("up", [0, 0.02, 0], [16, 0.02, 16]), "up": ("down", [0, 15.98, 0], [16, 15.98, 16])}
    for side, (face, lo, hi) in inward.items():
        m["elements"].append({"from": lo, "to": hi, "faces": {face: {"texture": "#base", "uv": [0, 0, 16, 16]}}})
        g = [c + (0.01 if c < 8 else -0.01) if lo[i] == hi[i] else c for i, c in enumerate(lo)]
        g2 = [c + (0.01 if c < 8 else -0.01) if lo[i] == hi[i] else c for i, c in enumerate(hi)]
        m["elements"].append({"from": g, "to": g2, "shade": False,
                              "faces": {face: {"texture": "#glow", "uv": [0, 0, 16, 16], "tintindex": 0}}})
    return m


def pillar_model():
    side = lambda t, tint: {f: dict({"texture": t}, **({"tintindex": 0} if tint else {}), cullface=f)
                            for f in ("north", "south", "east", "west")}
    ends = lambda t, tint: {f: dict({"texture": t}, **({"tintindex": 0} if tint else {}), cullface=f) for f in ("up", "down")}
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_pillar"), "side": tex("blight_pillar"), "side_glow": tex("blight_pillar_glow"),
                         "end": tex("blight_pillar_top"), "end_glow": tex("blight_pillar_top_glow")},
            "elements": [
                {"from": [0, 0, 0], "to": [16, 16, 16], "faces": dict(side("#side", False), **ends("#end", False))},
                {"from": [-0.01, -0.01, -0.01], "to": [16.01, 16.01, 16.01], "shade": False,
                 "faces": dict(side("#side_glow", True), **ends("#end_glow", True))}]}


def strut_models():
    """A strut (rf212) joins up: one shaft along its axis, and at each end (lo, hi) nothing where the next strut carries
    on, a collar where it ends in the air, or a collar and a flange plate where it meets a block (a gantry, a lens, a
    wall). Every part has all its faces, so nothing shows through. Along y; the blockstate turns them."""
    flank = {"uv": [5, 0, 11, 16], "texture": "#t"}
    end = {"uv": [5, 5, 11, 11], "texture": "#t"}
    tx = {"particle": tex("blight_strut"), "t": tex("blight_strut")}

    def box(lo, hi):
        faces = {}
        for f in SIDES:
            if f in ("up", "down"):
                faces[f] = {"uv": [lo[0], lo[2], hi[0], hi[2]], "texture": "#t"}
            else:
                faces[f] = {"uv": [lo[0] if f in ("north", "south") else lo[2], 16 - hi[1],
                                   hi[0] if f in ("north", "south") else hi[2], 16 - lo[1]], "texture": "#t"}
            if (f == "down" and lo[1] == 0) or (f == "up" and hi[1] == 16):
                faces[f]["cullface"] = f
        return {"from": lo, "to": hi, "faces": faces}

    def m(elements):
        return {"parent": "block/block", "textures": tx, "elements": elements}

    def ends(lo):
        y0, y1 = (0, 1.5) if lo else (14.5, 16)
        f0, f1 = (0, 1) if lo else (15, 16)
        return {"cap": m([box([4.5, y0, 4.5], [11.5, y1, 11.5])]),
                "foot": m([box([4.5, 1 if lo else 13.5, 4.5], [11.5, 2.5 if lo else 15, 11.5]),
                           box([3, f0, 3], [13, f1, 13])])}
    out = {"shaft": m([{"from": [5, 0, 5], "to": [11, 16, 11], "faces": {
        "north": flank, "south": flank, "east": flank, "west": flank}}])}
    for lo in (True, False):
        for k, v in ends(lo).items():
            out[k + ("_lo" if lo else "_hi")] = v
    return out


def strut_state():
    parts = []
    for a, r in AXES.items():
        parts.append({"when": {"axis": a}, "apply": dict({"model": tex("blight_strut_shaft")}, **r)})
        for end in ("lo", "hi"):
            for kind in ("cap", "foot"):
                parts.append({"when": {"axis": a, end: kind}, "apply": dict({"model": tex("blight_strut_" + kind + "_" + end)}, **r)})
    return {"multipart": parts}


def gantry_model(top_half):
    y0, y1 = (13, 16) if top_half else (0, 3)
    edge = {"uv": [0, 0, 16, 3], "texture": "#side"}
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_gantry"), "top": tex("blight_gantry"), "side": tex("blight_gantry_side")},
            "elements": [{"from": [0, y0, 0], "to": [16, y1, 16], "faces": {
                "up": dict({"texture": "#top"}, **({"cullface": "up"} if top_half else {})),
                "down": dict({"texture": "#top"}, **({} if top_half else {"cullface": "down"})),
                "north": dict(edge, cullface="north"), "south": dict(edge, cullface="south"),
                "east": dict(edge, cullface="east"), "west": dict(edge, cullface="west")}}]}


def pipe_core_model():
    lo, hi = 4.5, 11.5
    face = lambda t, tint: dict({"texture": t, "uv": [lo, lo, hi, hi]}, **({"tintindex": 0} if tint else {}))
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_pipe_joint"), "j": tex("blight_pipe_joint"), "jg": tex("blight_pipe_joint_glow")},
            "elements": [
                {"from": [lo, lo, lo], "to": [hi, hi, hi], "faces": {f: face("#j", False) for f in SIDES}},
                {"from": [lo - 0.01, lo - 0.01, lo - 0.01], "to": [hi + 0.01, hi + 0.01, hi + 0.01], "shade": False,
                 "faces": {f: face("#jg", True) for f in SIDES}}]}


def pipe_arm_model():
    """The arm toward north (z 0 to 4.5), turned by the blockstate for the other five. Its flanks show the pipe texture
    with the length along u (rotated on the faces whose u runs across it), and a flange where it meets the block."""
    def flank(t, tint, rot):
        d = {"texture": t, "uv": [0, 5, 4.5, 11]}
        if rot:
            d["rotation"] = 90
        if tint:
            d["tintindex"] = 0
        return d

    arm = {"from": [5, 5, 0.5], "to": [11, 11, 4.5], "faces": {
        "east": flank("#p", False, False), "west": flank("#p", False, False),
        "up": flank("#p", False, True), "down": flank("#p", False, True)}}
    arm_g = {"from": [4.99, 4.99, 0.5], "to": [11.01, 11.01, 4.5], "shade": False, "faces": {
        "east": flank("#pg", True, False), "west": flank("#pg", True, False),
        "up": flank("#pg", True, True), "down": flank("#pg", True, True)}}
    flange = {"from": [4, 4, 0], "to": [12, 12, 0.5], "faces": dict(
        {f: {"texture": "#j", "uv": [4, 4, 12, 4.5]} for f in ("east", "west", "up", "down")},
        north={"texture": "#j", "uv": [4, 4, 12, 12], "cullface": "north"},
        south={"texture": "#j", "uv": [4, 4, 12, 12]})}
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_pipe"), "p": tex("blight_pipe"), "pg": tex("blight_pipe_glow"),
                         "j": tex("blight_pipe_joint")},
            "elements": [arm, arm_g, flange]}


def membrane_model():
    """A membrane (rf212): a whole block of translucent hex cells, glass-like, tinted the Hive's light. Faces between two
    membranes aren't drawn (BlightMembraneBlock), so a wall of them reads as one skin, round the Works' polygon corners
    too (as panes it broke apart on every diagonal)."""
    t = lambda f: {"texture": "#pane", "uv": [0, 0, 16, 16], "tintindex": 0, "cullface": f}
    return {"parent": "block/block", "ambientocclusion": False, "render_type": "minecraft:translucent",
            "textures": {"particle": tex("blight_membrane_edge"), "pane": tex("blight_membrane")},
            "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {f: t(f) for f in SIDES}}]}


def lens_model():
    def box(lo, hi, t, tint=False, shade=True, rot=None):
        d = {"from": lo, "to": hi, "faces": {f: dict({"texture": t}, **({"tintindex": 0} if tint else {})) for f in SIDES}}
        if not shade:
            d["shade"] = False
        if rot:
            d["rotation"] = rot
        return d
    r45 = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
    prongs = [box([x, 3, z], [x + 2, 10, z + 2], "#cradle") for x, z in ((2, 2), (12, 2), (2, 12), (12, 12))]
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_lens_cradle"), "cradle": tex("blight_lens_cradle"), "crystal": tex("blight_lens")},
            "elements": [box([2, 0, 2], [14, 3, 14], "#cradle")] + prongs + [
                box([5, 4, 5], [11, 14, 11], "#crystal", tint=True, shade=False, rot=r45),
                box([6.5, 2.5, 6.5], [9.5, 15.5, 9.5], "#crystal", tint=True, shade=False)]}


def rotor_model():
    """The rotor's fixed part: an axle through the block (along y; the blockstate turns it) and a collar plate at each
    end. The ring that turns is RotorRenderer's, from blight_rotor_ring."""
    ax = {"from": [6, 0, 6], "to": [10, 16, 10], "faces": {f: {"texture": "#axle", "uv": [4, 0, 8, 16]} for f in ("north", "south", "east", "west")}}
    ax["faces"]["up"] = {"texture": "#axle", "uv": [6, 6, 10, 10], "cullface": "up"}
    ax["faces"]["down"] = {"texture": "#axle", "uv": [6, 6, 10, 10], "cullface": "down"}
    collar = lambda y0, y1: {"from": [3, y0, 3], "to": [13, y1, 13], "faces": {
        f: dict({"texture": "#plate", "uv": [3, 3, 13, 13] if f in ("up", "down") else [3, 0, 13, y1 - y0]},
                **({"cullface": f} if (f == "down" and y0 == 0) or (f == "up" and y1 == 16) else {})) for f in SIDES}}
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_rotor_axle"), "axle": tex("blight_rotor_axle"), "plate": tex("blight_lens_cradle")},
            "elements": [ax, collar(0, 2), collar(14, 16)]}


def rotor_ring_model():
    """The turning ring: two square bands, one turned 45 degrees, so it reads as an eight-pointed toothed ring; its
    inner faces carry the lit line (tinted)."""
    def band(rot):
        els = []
        for lo, hi in (([1, 6, 1], [15, 10, 3]), ([1, 6, 13], [15, 10, 15]), ([1, 6, 3], [3, 10, 13]), ([13, 6, 3], [15, 10, 13])):
            e = {"from": lo, "to": hi, "faces": {f: {"texture": "#band", "uv": [0, 4, 16, 12]} for f in SIDES}}
            e["faces"]["up"]["uv"] = [0, 0, 16, 4]
            e["faces"]["down"]["uv"] = [0, 12, 16, 16]
            if rot:
                e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
            els.append(e)
            g = {"from": [lo[0] - 0.01, 7.4, lo[2] - 0.01], "to": [hi[0] + 0.01, 8.6, hi[2] + 0.01], "shade": False,
                 "faces": {f: {"texture": "#glow", "uv": [0, 7, 16, 9], "tintindex": 0} for f in ("north", "south", "east", "west")}}
            if rot:
                g["rotation"] = dict(e["rotation"])
            els.append(g)
        return els
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": tex("blight_rotor"), "band": tex("blight_rotor"), "glow": tex("blight_rotor_glow")},
            "elements": band(False) + band(True)}


AXES = {"y": {}, "x": {"x": 90, "y": 90}, "z": {"x": 90}}


def main():
    os.makedirs(TEX, exist_ok=True)
    out = lambda name: os.path.join(TEX, name + ".png")

    chitin_large().save(out("blight_chitin"))
    save(os.path.join(MODELS, "blight_chitin.json"), tiled_cube(tex("blight_chitin"), None, 2))

    b, g = plating()
    b.save(out("blight_plating"))
    g.save(out("blight_plating_glow"))
    save(os.path.join(MODELS, "blight_plating.json"), tiled_cube(tex("blight_plating"), tex("blight_plating_glow"), 4))

    b, g = glyphs()
    b.save(out("blight_glyph"))
    g.save(out("blight_glyph_glow"))
    save(os.path.join(MODELS, "blight_glyph.json"), tiled_cube(tex("blight_glyph"), tex("blight_glyph_glow"), 4))

    b, g = pillar_side()
    b.save(out("blight_pillar"))
    g.save(out("blight_pillar_glow"))
    b, g = pillar_top()
    b.save(out("blight_pillar_top"))
    g.save(out("blight_pillar_top_glow"))
    save(os.path.join(MODELS, "blight_pillar.json"), pillar_model())
    save(os.path.join(STATES, "blight_pillar.json"), {"variants": {
        "axis=" + a: dict({"model": tex("blight_pillar")}, **r) for a, r in AXES.items()}})

    strut().save(out("blight_strut"))
    sm = strut_models()
    for name, model in sm.items():
        save(os.path.join(MODELS, "blight_strut_" + name + ".json"), model)
    # The whole strut, capped at both ends (its item, and its particle model).
    save(os.path.join(MODELS, "blight_strut.json"), dict(sm["shaft"], elements=sm["shaft"]["elements"] + sm["cap_lo"]["elements"]
                                                        + sm["cap_hi"]["elements"]))
    save(os.path.join(STATES, "blight_strut.json"), strut_state())

    b, g = truss()
    b.save(out("blight_truss"))
    g.save(out("blight_truss_glow"))
    save(os.path.join(MODELS, "blight_truss.json"), truss_model())

    t, s = gantry()
    t.save(out("blight_gantry"))
    s.save(out("blight_gantry_side"))
    save(os.path.join(MODELS, "blight_gantry.json"), gantry_model(False))
    save(os.path.join(MODELS, "blight_gantry_top.json"), gantry_model(True))
    save(os.path.join(STATES, "blight_gantry.json"), {"variants": {
        "half=bottom": {"model": tex("blight_gantry")}, "half=top": {"model": tex("blight_gantry_top")}}})

    pb, pg, jb, jg = pipe()
    pb.save(out("blight_pipe"))
    save_animated(pg, out("blight_pipe_glow"))
    jb.save(out("blight_pipe_joint"))
    jg.save(out("blight_pipe_joint_glow"))
    save(os.path.join(MODELS, "blight_pipe_core.json"), pipe_core_model())
    save(os.path.join(MODELS, "blight_pipe_arm.json"), pipe_arm_model())
    turns = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    save(os.path.join(STATES, "blight_pipe.json"), {"multipart": [{"apply": {"model": tex("blight_pipe_core")}}] + [
        {"when": {d: "true"}, "apply": dict({"model": tex("blight_pipe_arm")}, **r)} for d, r in turns.items()]})

    pane, edge = membrane()
    pane.save(out("blight_membrane"))
    edge.save(out("blight_membrane_edge"))
    save(os.path.join(MODELS, "blight_membrane.json"), membrane_model())
    save(os.path.join(STATES, "blight_membrane.json"), {"variants": {"": {"model": tex("blight_membrane")}}})

    b, g = grille()
    b.save(out("blight_grille"))
    save_animated(g, out("blight_grille_glow"))
    save(os.path.join(MODELS, "blight_grille.json"), overlay_cube(tex("blight_grille"), tex("blight_grille_glow")))

    c, cr = lens()
    c.save(out("blight_lens"))
    cr.save(out("blight_lens_cradle"))
    save(os.path.join(MODELS, "blight_lens.json"), lens_model())
    # Hung under a beam (rf212): the same lens turned over, its cradle up against what holds it.
    save(os.path.join(STATES, "blight_lens.json"), {"variants": {"hanging=false": {"model": tex("blight_lens")},
                                                                 "hanging=true": {"model": tex("blight_lens"), "x": 180}}})

    rb, rg, ra = rotor()
    rb.save(out("blight_rotor"))
    rg.save(out("blight_rotor_glow"))
    ra.save(out("blight_rotor_axle"))
    save(os.path.join(MODELS, "blight_rotor.json"), rotor_model())
    save(os.path.join(MODELS, "blight_rotor_ring.json"), rotor_ring_model())
    save(os.path.join(STATES, "blight_rotor.json"), {"variants": {
        "axis=" + a: dict({"model": tex("blight_rotor")}, **r) for a, r in AXES.items()}})

    # Chitin stairs, slabs and walls: the small chitin (the old 16 px plates), vanilla shapes.
    small = tex("blight_chitin_small")
    for name, parent in (("blight_chitin_stairs", "stairs"), ("blight_chitin_stairs_inner", "inner_stairs"),
                         ("blight_chitin_stairs_outer", "outer_stairs")):
        save(os.path.join(MODELS, name + ".json"), {"parent": "minecraft:block/" + parent,
                                                     "textures": {"bottom": small, "top": small, "side": small}})
    save(os.path.join(MODELS, "blight_chitin_slab.json"), {"parent": "minecraft:block/slab", "textures": {"bottom": small, "top": small, "side": small}})
    save(os.path.join(MODELS, "blight_chitin_slab_top.json"), {"parent": "minecraft:block/slab_top", "textures": {"bottom": small, "top": small, "side": small}})
    save(os.path.join(MODELS, "blight_chitin_double_slab.json"), {"parent": "minecraft:block/cube_all", "textures": {"all": small}})
    for part in ("post", "side", "side_tall"):
        save(os.path.join(MODELS, "blight_chitin_wall_" + part + ".json"), {"parent": "minecraft:block/template_wall_" + part, "textures": {"wall": small}})
    save(os.path.join(MODELS, "blight_chitin_wall_inventory.json"), {"parent": "minecraft:block/wall_inventory", "textures": {"wall": small}})
    save(os.path.join(STATES, "blight_chitin_stairs.json"), stairs_state("relicforge:block/blight_chitin_stairs"))
    save(os.path.join(STATES, "blight_chitin_slab.json"), {"variants": {
        "type=bottom": {"model": tex("blight_chitin_slab")}, "type=top": {"model": tex("blight_chitin_slab_top")},
        "type=double": {"model": tex("blight_chitin_double_slab")}}})
    save(os.path.join(STATES, "blight_chitin_wall.json"), wall_state("relicforge:block/blight_chitin_wall"))

    for name in ("blight_plating", "blight_glyph", "blight_truss", "blight_grille"):
        save(os.path.join(STATES, name + ".json"), {"variants": {"": {"model": tex(name)}}})

    # Items.
    for name in ("blight_plating", "blight_glyph", "blight_pillar", "blight_truss", "blight_grille", "blight_lens",
                 "blight_strut", "blight_gantry", "blight_rotor", "blight_chitin_stairs", "blight_chitin_slab"):
        save(os.path.join(ITEMS, name + ".json"), {"parent": tex(name)})
    save(os.path.join(ITEMS, "blight_chitin_wall.json"), {"parent": tex("blight_chitin_wall_inventory")})
    salvaged().save(os.path.join(os.path.dirname(TEX), "item", "blight_salvaged.png"))
    save(os.path.join(ITEMS, "blight_pipe.json"), pipe_item_model())
    save(os.path.join(ITEMS, "blight_body.json"), body_item_model())
    save(os.path.join(ITEMS, "blight_specimen.json"), specimen_item_model())
    save(os.path.join(ITEMS, "blight_model.json"), model_item_model())
    save(os.path.join(ITEMS, "blight_membrane.json"), {"parent": tex("blight_membrane")})


# ---- block items (polish package 17) -----------------------------------------------------------------------------
# A block item's model shows the block, not a flat face or another block. Their lit parts keep tint index 0: the item
# colour handler (RelicItemColors) paints them in the default Hive colour.

ITEM_BLOCK_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
}


def salvaged():
    """What the Hive keeps of a creature (polish package 17, for the body and specimen items): a pale husk, grey-white
    and faintly violet, cracked into the comb's cells."""
    im = canvas()
    rng = random.Random(1717)
    for y in range(16):
        for x in range(16):
            edge = cells([(2, 2), (10, 2), (6, 10), (14, 10)], x, y)[2]
            v = 182 + rng.randint(-8, 8) - (50 if edge < 0.6 else 18 if edge < 1.2 else 0)
            im.putpixel((x, y), (v, v - 4, v + 8, 255))
    return im


def pipe_item_model():
    """A length of pipe as the item: the joint with an arm out each way (north and south) and their flanges, the
    block's own parts, laid across the slot."""
    core = pipe_core_model()
    arm = pipe_arm_model()
    elements = [json.loads(json.dumps(e)) for e in core["elements"]]
    for flip in (False, True):
        for e in arm["elements"]:
            e = json.loads(json.dumps(e))
            if flip:
                e["from"][2], e["to"][2] = 16 - e["to"][2], 16 - e["from"][2]
                e["faces"]["north"], e["faces"]["south"] = e["faces"].get("south"), e["faces"].get("north")
                e["faces"] = {k: v for k, v in e["faces"].items() if v is not None}
            for f in e["faces"].values():
                f.pop("cullface", None)
            elements.append(e)
    textures = dict(core["textures"])
    textures.update(arm["textures"])
    textures["particle"] = tex("blight_pipe")
    display = json.loads(json.dumps(ITEM_BLOCK_DISPLAY))
    display["gui"]["scale"] = [0.8, 0.8, 0.8]
    return {"credit": "Relic Forge, generated by tools/gen_blight_works_blocks.py (polish package 17)",
            "render_type": "minecraft:cutout", "textures": textures, "display": display, "elements": elements}


def _part(lo, hi, t, tint=False, shade=True, only=None):
    d = {"from": lo, "to": hi, "faces": {}}
    for f in (only or SIDES):
        face = {"texture": t}
        if tint:
            face["tintindex"] = 0
        d["faces"][f] = face
    if not shade:
        d["shade"] = False
        d["forge_data"] = {"block_light": 15, "sky_light": 15}
    return d


def body_item_model():
    """Plating with a body in it: the plating cube, and on its face the curled shape of what the Hive ate pressed out
    through the plates (a back, a haunch, a head tucked down), a thread of the Hive's light round its outline."""
    m = json.loads(json.dumps(tiled_cube(tex("blight_plating"), tex("blight_plating_glow"), 4)))
    for e in m["elements"]:
        for f in e["faces"].values():
            f.pop("cullface", None)
    m["textures"]["shape"] = "relicforge:item/blight_salvaged"
    # Side on, pressed out through the plates: a back, a head tucked down, two legs folded, plated over and cracked
    # along the comb's seams, the Hive's light in the cracks.
    relief = [([3.5, 6, -1.2], [11, 10.5, 0.4]), ([10.5, 7.5, -0.9], [13.5, 11.5, 0.4]), ([4, 3, -0.6], [5.5, 6, 0.4]),
              ([9, 3, -0.6], [10.5, 6, 0.4]), ([2, 8.5, -0.5], [3.5, 9.5, 0.4]), ([12.5, 10.5, -0.6], [13.3, 12.5, 0.4])]
    for lo, hi in relief:
        m["elements"].append(_part(lo, hi, "#shape"))
    for lo, hi in (([6.2, 6.2, -1.3], [6.4, 10.3, -1.2]), ([8.8, 6.2, -1.3], [9.0, 10.3, -1.2]),
                   ([3.7, 8.1, -1.3], [10.8, 8.3, -1.2]), ([10.7, 9.4, -1.0], [13.3, 9.6, -0.9])):
        m["elements"].append(_part(lo, hi, "#glow", tint=True, shade=False, only=("north",)))
    m["parent"] = None
    del m["parent"]
    return dict({"credit": "Relic Forge, generated by tools/gen_blight_works_blocks.py (polish package 17)",
                 "display": ITEM_BLOCK_DISPLAY}, **m)


def specimen_item_model():
    """A specimen case as the item: the membrane case on a plinth, and inside it, hanging off the floor, the pale husk
    of what it holds (a small four-legged thing, Salvaged), so it reads as a case with something in it."""
    m = json.loads(json.dumps(membrane_model()))
    for e in m["elements"]:
        for f in e["faces"].values():
            f.pop("cullface", None)
    m["textures"]["shape"] = "relicforge:item/blight_salvaged"
    m["textures"]["base"] = tex("blight_lens_cradle")
    shape = [([4.5, 5, 6], [11.5, 9, 10]), ([10.5, 6.5, 6.5], [13.5, 10, 9.5]), ([5, 2.5, 6.5], [6.5, 5, 7.5]),
             ([5, 2.5, 8.5], [6.5, 5, 9.5]), ([9.5, 2.5, 6.5], [11, 5, 7.5]), ([9.5, 2.5, 8.5], [11, 5, 9.5]),
             ([3.5, 7.5, 7.5], [4.5, 8.5, 8.5])]
    inner = [_part(lo, hi, "#shape") for lo, hi in shape]
    # Each side again just inside, facing in, so through the near membranes you see the far ones and the case reads
    # as a volume (a cube's own back faces are never drawn); a cradle frame round its rim.
    inward = {"north": ("south", [0, 0, 0.02], [16, 16, 0.02]), "south": ("north", [0, 0, 15.98], [16, 16, 15.98]),
              "west": ("east", [0.02, 0, 0], [0.02, 16, 16]), "east": ("west", [15.98, 0, 0], [15.98, 16, 16]),
              "up": ("down", [0, 15.98, 0], [16, 15.98, 16])}
    walls = [{"from": lo, "to": hi, "faces": {face: {"texture": "#pane", "uv": [0, 0, 16, 16], "tintindex": 0}}}
             for face, lo, hi in inward.values()]
    rim = [_part([0, 15, 0], [16, 16, 1], "#base"), _part([0, 15, 15], [16, 16, 16], "#base"),
           _part([0, 15, 1], [1, 16, 15], "#base"), _part([15, 15, 1], [16, 16, 15], "#base")]
    # A plinth under the case, and the case's membrane drawn after what is in it.
    plinth = _part([0.5, 0, 0.5], [15.5, 1.5, 15.5], "#base")
    m["elements"] = [plinth] + inner + rim + walls + m["elements"]
    del m["parent"]
    return dict({"credit": "Relic Forge, generated by tools/gen_blight_works_blocks.py (polish package 17)",
                 "display": ITEM_BLOCK_DISPLAY}, **m)


def model_item_model():
    """The Model trophy as an item: drawn by client/BlightModelItemRenderer (its plinth and the Hegemon it holds), so
    the model itself is builtin/entity with a block's transforms, a little smaller to fit the figure over the plinth."""
    display = json.loads(json.dumps(ITEM_BLOCK_DISPLAY))
    display["gui"] = {"rotation": [30, 225, 0], "translation": [0, -1, 0], "scale": [0.55, 0.55, 0.55]}
    display["fixed"] = {"rotation": [0, 0, 0], "translation": [0, -1, 0], "scale": [0.5, 0.5, 0.5]}
    return {"credit": "Relic Forge, generated by tools/gen_blight_works_blocks.py (polish package 17)",
            "parent": "minecraft:builtin/entity", "gui_light": "side",
            "textures": {"particle": tex("blight_plating")}, "display": display}


def stairs_state(base):
    """Vanilla's stairs blockstate, for a model trio named base, base_inner, base_outer."""
    s, i, o = base, base + "_inner", base + "_outer"
    rot = {"east": 0, "south": 90, "west": 180, "north": 270}
    v = {}
    for facing, y0 in rot.items():
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                model = s if shape == "straight" else i if shape.startswith("inner") else o
                y = y0
                if shape.endswith("left"):
                    y -= 90
                x = 0
                if half == "top":
                    x = 180
                    if shape != "straight":
                        y += 90
                d = {"model": model}
                if x:
                    d["x"] = x
                if y % 360:
                    d["y"] = y % 360
                if x or y % 360:
                    d["uvlock"] = True
                v["facing=%s,half=%s,shape=%s" % (facing, half, shape)] = d
    return {"variants": v}


def wall_state(base):
    parts = [{"when": {"up": "true"}, "apply": {"model": base + "_post"}}]
    for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for h, m in (("low", "_side"), ("tall", "_side_tall")):
            a = {"model": base + m, "uvlock": True}
            if y:
                a["y"] = y
            parts.append({"when": {d: h}, "apply": a})
    return {"multipart": parts}


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
    import fix_blight_studs  # photo booth grades 2026-12-07: dim studs, fill see-through plate corners
    fix_blight_studs.apply_all()
