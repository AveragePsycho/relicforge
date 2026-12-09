#!/usr/bin/env python3
"""The Blight's blocks (step 4): textures, models and blockstates for the Heart, chitin, comb, veins and cocoons.

Every lit part is drawn in greyscale on its own overlay layer (tint index 0), so the block colour handler paints it in
the Hive's colour. The look follows project files blight/blight-visual-identity.md: black chitin, hex comb, threads,
glowing cores, no flesh. Run from the repository root: python3 tools/gen_blight_blocks.py
"""
import json
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_backrooms import fit_uvs  # noqa: E402  (keeps uvs on their texture)

from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "relicforge")
TEX = os.path.join(ROOT, "textures", "block")
MODELS = os.path.join(ROOT, "models", "block")
ITEMS = os.path.join(ROOT, "models", "item")
STATES = os.path.join(ROOT, "blockstates")

# --- palette -------------------------------------------------------------------------------------------------------
# Chitin is a dark blue-violet-grey, never flat black: a ramp from the deepest groove to a lit edge. Every base texture
# picks its values from this ramp (by index), so the blocks share one material and read cleanly at 16 px.
RAMP = [(5, 5, 10), (10, 10, 18), (15, 15, 26), (21, 21, 35), (28, 28, 45), (36, 36, 56), (46, 46, 70), (58, 59, 86),
        (74, 76, 106), (96, 100, 134), (128, 134, 168)]
CHITIN = RAMP[3]
CHITIN_HI = RAMP[7]
CHITIN_LO = RAMP[1]
CLEAR = (0, 0, 0, 0)


def img():
    return Image.new("RGBA", (16, 16), CLEAR)


def tone(i):
    """A ramp value by (clamped, rounded) index, opaque."""
    return RAMP[max(0, min(len(RAMP) - 1, int(round(i))))] + (255,)


def lit(v):
    """A glow pixel: greyscale luminance the Hive colour multiplies; 0 leaves the base showing."""
    v = int(max(0, min(255, v)))
    return (v, v, v, 255) if v > 0 else CLEAR


def noise(seed):
    """Fixed per-pixel jitter in [-1, 1], so every block varies a little but always the same way."""
    rng = random.Random(seed)
    return [[rng.uniform(-1, 1) for _ in range(16)] for _ in range(16)]


def cells(points, x, y, period=16):
    """Toroidal Voronoi at a pixel centre: (cell index, offset from its site, distance to the nearest cell border).
    Lattices of sites give hexagons; it wraps at the block edge, so whatever is drawn with it tiles."""
    px, py = x + 0.5, y + 0.5
    cand = []
    for i, (sx, sy) in enumerate(points):
        for ox in (-period, 0, period):
            for oy in (-period, 0, period):
                cx, cy = sx + ox, sy + oy
                cand.append(((px - cx) ** 2 + (py - cy) ** 2, i, cx, cy))
    cand.sort()
    _, i, ax, ay = cand[0]
    edge = 99.0
    for _, _, bx, by in cand[1:12]:
        nx, ny = bx - ax, by - ay
        ln = math.hypot(nx, ny)
        if ln < 1e-6:
            continue
        mx, my = (ax + bx) / 2, (ay + by) / 2
        edge = min(edge, -((px - mx) * nx + (py - my) * ny) / ln)
    return i, px - ax, py - ay, edge


# Pointy-top hexes whose sides are vertical and 2:1 diagonals (the cleanest hex a 16 px grid can draw); 4 per block.
HEX4 = [(0.5, 0.5), (8.5, 0.5), (4.5, 8.5), (12.5, 8.5)]


def hex_dist(x, y, cx, cy):
    """Hexagonal distance (pointy top), 1 at the cell's edge for a cell of radius 1."""
    dx, dy = abs(x - cx), abs(y - cy)
    return max(dx * 2 / math.sqrt(3), dx / math.sqrt(3) + dy)


def chitin():
    """Chitin: overlapping plates in staggered rows, each an elongated hex (pointed top and bottom, 2:1 edges), so the
    seams make a lattice that tiles. Each plate is ribbed down its length with a brighter spine, sits in the shadow of
    the plate above at its top and ends in a lit lip where it overlaps the plate below."""
    im = img()
    n = noise(7)

    def top(j, x):
        return 8 * j + abs(((x + 4 * j) % 8) - 4) / 2

    for y in range(16):
        for x in range(16):
            j = -1
            while top(j + 1, x) <= y:
                j += 1
            cx = (x + 4 * j) % 8          # across the plate: 0 is the seam between plates, 4 the spine
            dy = y - top(j, x)            # down from the plate's top edge
            span = top(j + 1, x) - top(j, x)
            if cx == 0:
                t = 0.8                   # the seam between plates in a row
            elif dy < 1:
                t = 1.3                   # in the shadow of the plate above
            elif span - dy <= 1:
                t = 9.0 if cx < 4 else 7.6  # the lip, catching the light
            else:
                g = dy / span             # brighter toward the lip
                t = 3.0 + 2.6 * g
                if cx == 4:
                    t += 1.6              # the spine
                elif cx % 2 == 0:
                    t += 0.7              # ribs
                elif cx == 1:
                    t += 0.9              # the left edge faces the light
                elif cx == 7:
                    t -= 0.9
                t += (0.0, 0.6, -0.5, 0.3)[(j % 2) * 2 + ((x + 4 * j) // 8) % 2]  # each plate its own shade
            im.putpixel((x, y), tone(t + 0.3 * n[y][x]))
    return im


def comb():
    """Comb (v3 since rf205): deep hex cells, one in four full of light and one sealed with nacre wax. The walls are chitin with a lit seam down the crest of each; inside, the cell steps down
    (one ribbed terrace) into the dark, its lower-right inner wall catching the light. The overlay is the seam lattice,
    hottest at the nodes where three cells meet, with a small lit bead deep in one cell."""
    base, glow = img(), img()
    n = noise(11)
    hubs = [(cx + ox, cy + oy) for cx, cy in ((4.5, 3.17), (0.5, 5.83), (8.5, 5.83), (12.5, 3.17))
            for ox in (-16, 0, 16) for oy in (-16, 0, 16)]
    for y in range(16):
        for x in range(16):
            i, dx, dy, e = cells(HEX4, x, y)
            if e < 0.5:
                base.putpixel((x, y), tone(6))
                hub = min(math.hypot(x + 0.5 - hx, y + 0.5 - hy) for hx, hy in hubs)
                glow.putpixel((x, y), lit(255 if hub < 1.2 else 170 + 25 * n[y][x]))
            elif e < 1.5:
                facing = (-dx - dy) / (abs(dx) + abs(dy) + 1e-6)
                base.putpixel((x, y), tone(7.2 + 1.8 * facing))
            else:
                depth = min(1.0, (e - 1.5) / 2.2)
                facing = (dx + dy) / (abs(dx) + abs(dy) + 1e-6)
                t = 4.4 - 3.8 * depth + 1.8 * facing * (1 - depth * 0.6) + 0.25 * n[y][x]
                if 2.4 <= e < 3.0:
                    t -= 1.0  # the terrace's groove
                base.putpixel((x, y), tone(t))
                if i == 2:
                    # A full cell (comb v3): light pooled in its depth.
                    glow.putpixel((x, y), lit(90 + 150 * depth))
                elif i == 1 and e >= 1.9:
                    # A sealed cell: a cap of nacre wax, dimpled in the middle, its rim in shadow.
                    r = math.hypot(dx, dy)
                    v = 0.55 + 0.45 * min(1.0, r / 2.2) if r > 0.8 else 0.35
                    v += 0.12 * (-dx - dy) / (abs(dx) + abs(dy) + 1e-6)
                    base.putpixel((x, y), tuple(int(c * max(0.3, min(1.0, v))) for c in (214, 204, 178)) + (255,))
    return base, glow


def heart():
    """The Heart: a radial spiral core. Six chitin blades wind in (logarithmic spirals) toward a lit core; each blade is
    bright on its leading edge and falls to shadow on its trailing one, so the whole thing reads as turning. The
    overlay is the core and a one-pixel filament of light down each seam between blades, fading as it winds out,
    with lit points at the cradle's corners."""
    base, glow = img(), img()
    k = 0.9  # spiral pitch
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            if r < 2.0:
                base.putpixel((x, y), tone(8))
                glow.putpixel((x, y), lit(255 if r < 1.2 else 205))
                continue
            s = ((a - k * math.log(r)) * 6 / (2 * math.pi)) % 1.0  # position across a blade, 0..1
            d_seam = min(s, 1 - s) * (2 * math.pi / 6) * r / math.sqrt(1 + k * k)
            if r > 7.3:
                # the cradle: corner plates, bevelled, with a lit node in each corner
                cx, cy = (0 if dx < 0 else 15), (0 if dy < 0 else 15)
                c = max(abs(x - cx), abs(y - cy))
                t = 3.4 + (1.4 if dx + dy < 0 else -0.8)
                if r < 8.1:
                    t = 7.6 if dx + dy < 0 else 4.6   # the cradle's rim
                elif c == 0:
                    t = 1
                base.putpixel((x, y), tone(t))
                if c == 1 and abs(x - cx) == 1 and abs(y - cy) == 1:
                    glow.putpixel((x, y), lit(210))
                continue
            if d_seam < 0.42:
                base.putpixel((x, y), tone(0))
                glow.putpixel((x, y), lit(250 - 125 * (r - 1.9) / 5.4))
                continue
            t = 7.6 - 5.4 * s - 0.2 * (r - 1.9)
            if r < 2.8:
                t += 1.5  # the collar round the core
            base.putpixel((x, y), tone(t))
    return base, glow


# --- veins (rf194): slime-mould strands that link block to block, like redstone, on any face -----------------------
# Drawn in parts the vein model (client/blight/VeinModel) lays out per face: a lumpy node in the middle, and an arm
# from the middle out to each edge where a neighbouring vein joins it (beside it, round an inner corner, or over an
# outer edge). Every arm leaves its edge on pixels 7 and 8, so the arm of the next block meets it whichever way that
# block's face is turned. The glow is animated on the Heart's beat (40 ticks: 20 frames of 2 ticks, the client's Blight
# clock, the same swell as its creatures, core.blight.Rot.beat): a pulse crawls out from each node.
VEIN_FRAMES = 20
FRAMETIME = 2


def swell(f, frames):
    """The Heart's beat at frame f of a beat: a quick swell then a long fall (core.blight.Rot.beat), 0 to 1."""
    phase = (f + 0.5) / frames
    s = phase / 0.18 if phase < 0.18 else 1 - (phase - 0.18) / 0.82
    return s * s


def _vein_arm_shape(x, y):
    """How far pixel (x, y) is inside the arm (> 0 inside): from the top edge (y = 0) to the middle (y = 8)."""
    t = min(1.0, (y + 0.5) / 8.0)
    cx = 8.0 + 0.85 * math.sin(math.pi * t) * math.sin(math.pi * t * 1.5)
    w = 1.0 + 0.7 * t + 0.75 * math.exp(-((t - 0.45) / 0.13) ** 2)  # a lump partway along, as slime mould beads
    return w - abs(x + 0.5 - cx), cx


def _vein_node_shape(x, y):
    """How far pixel (x, y) is inside the node (> 0 inside): a lumpy blob with three short pseudopods."""
    dx, dy = x + 0.5 - 8.0, y + 0.5 - 8.0
    r = math.hypot(dx, dy)
    a = math.atan2(dy, dx)
    edge = 3.3 + 0.45 * math.sin(3 * a + 0.7) + 0.3 * math.sin(5 * a + 2.1)
    for pa, ln in ((0.80, 4.6), (2.45, 4.0), (-2.30, 4.3)):  # pseudopods on the diagonals, clear of the arms
        da = math.atan2(math.sin(a - pa), math.cos(a - pa))
        if abs(da) < 0.32:
            edge = max(edge, ln * (1 - abs(da) / 0.32) + 1.2 * (abs(da) / 0.32))
    return edge - r


def vein_arm():
    base = img()
    glow = Image.new("RGBA", (16, 16 * VEIN_FRAMES), CLEAR)
    for y in range(9):
        for x in range(16):
            inside, cx = _vein_arm_shape(x, y)
            if inside <= 0:
                continue
            side = (x + 0.5) - cx  # light from the left: the left flank is lit, the right falls into shadow
            base.putpixel((x, y), tone(2.0 + 3.5 * max(0, -side) if inside > 0.55 else 1.5 + 2.5 * max(0, -side)))
            core = inside > 0.7
            for f in range(VEIN_FRAMES):
                pulse = 8.0 - (f + 0.5) * 9.0 / VEIN_FRAMES  # crawling out from the node toward the edge
                bump = math.exp(-((y + 0.5 - pulse) / 1.3) ** 2) * (0.4 + 0.6 * swell(f, VEIN_FRAMES))
                v = (120 + 120 * bump) if core else (40 + 90 * bump if inside > 0.35 else 0)
                if v > 0:
                    glow.putpixel((x, y + 16 * f), lit(v))
    return base, glow


def vein_node():
    base = img()
    glow = Image.new("RGBA", (16, 16 * VEIN_FRAMES), CLEAR)
    for y in range(16):
        for x in range(16):
            inside = _vein_node_shape(x, y)
            if inside <= 0:
                continue
            dx, dy = x + 0.5 - 8.0, y + 0.5 - 8.0
            light = -(dx + dy) / 4.0  # top-left lit
            base.putpixel((x, y), tone(2.5 + 2.5 * max(-0.4, light) + (1.5 if inside > 1.2 else 0)))
            r = math.hypot(dx, dy)
            for f in range(VEIN_FRAMES):
                beat = swell(f, VEIN_FRAMES)
                if r < 1.3:
                    v = 200 + 55 * beat
                elif inside > 0.6:
                    v = 70 + 70 * beat * max(0, 1 - r / 4)
                else:
                    v = 0
                if v > 0:
                    glow.putpixel((x, y + 16 * f), lit(v))
    return base, glow


def vein_whole(arm, node):
    """The node with all four arms: the particle texture and the fallback model's."""
    out = img()
    for turn in range(4):
        out.alpha_composite(arm.rotate(90 * turn))
    out.alpha_composite(node)
    return out


def save_animated(im, path):
    im.save(path)
    with open(path + ".mcmeta", "w") as f:
        json.dump({"animation": {"frametime": FRAMETIME}}, f)
        f.write("\n")


def cocoon():
    """A cocoon: a cage of single chitin strands wound round a pod in two crossing helices (a 45 degree diamond
    lattice), lit along their length (brightest down the middle, as on a round body) with a raised knot where they
    cross. The pod inside is smooth and dark. The overlay is the pod's own light: a lit seam down its middle, seen
    through the gaps, and the light it throws on the underside of the strands nearest it."""
    base, glow = img(), img()
    for y in range(16):
        for x in range(16):
            u, v = (x + y) % 5, (x - y) % 5
            roundness = math.cos((x - 7.5) / 5.5)
            if u == 0 and v == 0:
                base.putpixel((x, y), tone(7.0 + 3.0 * roundness))
            elif u == 0 or v == 0:
                base.putpixel((x, y), tone(4.4 + 3.2 * roundness))
            else:
                under = (u == 1 and v == 1)  # just below a knot
                base.putpixel((x, y), tone(0.6 + 1.6 * roundness - (0.8 if under else 0)))
                if x in (7, 8) and not under:
                    glow.putpixel((x, y), lit(200 if y % 5 in (1, 3) else 150))
                elif (u == 1 or v == 4) and abs(x - 7.5) < 3 and not under:
                    glow.putpixel((x, y), lit(110))
    return base, glow


def knot():
    """A Knot: a crystalline spiral node, like a cut gem seen end on. An outer hexagon, a table hexagon inside it turned
    30 degrees and a lit hex core turned back again; the crown facets between them are shaded by the way they face
    (light from the top left), so the stone looks cut. The ridges run core corner to table corner to girdle corner,
    and because each hexagon is turned against the last they bend as they go out: a pinwheel spiral. The overlay
    lights the core and runs a fading filament up every ridge."""
    base, glow = img(), img()
    light = math.radians(225)
    C = 7.5

    def hexv(R, rot):
        return [(C + R * math.cos(rot + i * math.pi / 3), C + R * math.sin(rot + i * math.pi / 3)) for i in range(6)]

    outer, table, core = hexv(7.6, math.pi / 6), hexv(4.3, 0), hexv(2.0, math.pi / 6)

    def inside(poly, px, py):
        sgn = None
        for i in range(len(poly)):
            (ax, ay), (bx, by) = poly[i], poly[(i + 1) % len(poly)]
            c = (bx - ax) * (py - ay) - (by - ay) * (px - ax)
            if sgn is None:
                sgn = c > 0
            elif (c > 0) != sgn:
                return False
        return True

    def seg(px, py, a, b):
        (ax, ay), (bx, by) = a, b
        ux, uy = bx - ax, by - ay
        t = max(0.0, min(1.0, ((px - ax) * ux + (py - ay) * uy) / (ux * ux + uy * uy)))
        return math.hypot(px - ax - ux * t, py - ay - uy * t), t

    ridges = []
    for i in range(6):
        ridges.append((core[i], table[i], 0))
        ridges.append((table[i], outer[i], 1))
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5, y + 0.5
            a = math.atan2(py - C, px - C)
            if not inside(outer, px, py):
                cx, cy = (0 if px < C else 15), (0 if py < C else 15)
                t = 3.0 + (1.2 if px + py < 16 else -0.6) - (1.4 if abs(x - cx) + abs(y - cy) <= 1 else 0)
                base.putpixel((x, y), tone(t + (0.6 if (x + y) % 2 else 0)))
                continue
            if inside(core, px, py):
                base.putpixel((x, y), tone(9))
                glow.putpixel((x, y), lit(255))
                continue
            in_table = inside(table, px, py)
            # the facet's facing: crown facets slope outward, table facets slope in toward the core
            sec = round((a - (0 if in_table else math.pi / 6)) / (math.pi / 3))
            normal = sec * math.pi / 3 + (0 if in_table else math.pi / 6) + (math.pi if in_table else 0)
            face = math.cos(normal - light)
            t = (3.6 if in_table else 4.6) + 3.4 * face
            best = min((seg(px, py, a0, b0) + (k,) for a0, b0, k in ridges), key=lambda r: r[0])
            rim = min(seg(px, py, table[i], table[(i + 1) % 6])[0] for i in range(6))
            if rim < 0.42:
                base.putpixel((x, y), tone(2))
                glow.putpixel((x, y), lit(215))
                continue
            if best[0] < 0.45:
                if best[2] == 1:
                    base.putpixel((x, y), tone(2))
                    glow.putpixel((x, y), lit(200 - 90 * best[1]))
                else:
                    base.putpixel((x, y), tone(8.5))  # inner ridges: lit chitin crests, no glow
                continue
            base.putpixel((x, y), tone(t))
    return base, glow


def resin():
    """Burning resin: black glass with an amber depth, cracked in a hex crackle that burns through the seams. Cells sit
    on a jittered hex lattice (it wraps, so the floor tiles); each is glassy, red-black at its rim deepening toward its
    middle, a few with a slow amber ember deep inside, and a gloss fleck at the upper left. The cracks are one pixel of
    orange fire, white-gold where three meet, with a dull ember halo."""
    im = img()
    rng = random.Random(41)
    pts = [((sx + rng.uniform(-1.2, 1.2)) % 16, (sy + rng.uniform(-1.0, 1.0)) % 16) for sx, sy in HEX4]
    pts += [((sx + rng.uniform(-1.0, 1.0)) % 16, (sy + rng.uniform(-1.0, 1.0)) % 16) for sx, sy in ((4.5, 4.0), (12.5, 12.0))]
    embers = {1, 4}
    n = noise(43)
    for y in range(16):
        for x in range(16):
            i, dx, dy, e = cells(pts, x, y)
            k = n[y][x]
            d = math.hypot(dx, dy)
            if e < 0.42:
                c = (255, 140 + int(30 * k), 34)
            elif e < 1.0:
                c = (86 + int(10 * k), 26, 12)
            else:
                g = min(1.0, (e - 1.0) / 2.0)
                c = (int(58 - 36 * g + 4 * k), int(22 - 13 * g + 2 * k), int(16 - 6 * g))
                if i in embers and d < 1.6:
                    c = (120, 46, 10) if d < 0.9 else (78, 28, 10)
                elif -2.8 < dx + dy < -1.8 and abs(dx - dy) < 0.9 and e > 1.4:
                    c = (132, 84, 60)  # gloss on the glass
            im.putpixel((x, y), tuple(max(0, min(255, v)) for v in c) + (255,))
    for y in range(16):
        for x in range(16):
            if im.getpixel((x, y))[1] >= 130:
                around = sum(1 for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1))
                             if im.getpixel(((x + ox) % 16, (y + oy) % 16))[1] >= 130)
                if around >= 3:
                    im.putpixel((x, y), (255, 228, 140, 255))
    return im


def _frame(x, y):
    """The seal's square frame: a bevelled chitin rim round the iris (the same on every side, so seals tile)."""
    dx, dy = x - 7.5, y - 7.5
    edge = 7.5 - max(abs(dx), abs(dy))
    if edge < 1:
        return tone(2)
    t = 4 + (1.8 if dx + dy < 0 else -0.8)
    if edge < 2:
        t += 1.6 if (dy < -abs(dx) + 0.1 or dx < -abs(dy) + 0.1) else -1.4
    return tone(t)


def seal():
    """A resin seal: an iris of six chitin blades closed over the way through, in a hex opening in a square frame. The
    seams run straight out from the corners of a small hex hole at the middle (a camera iris); the blades alternate in
    shade, rise in a shallow funnel toward the rim and are bright along their leading seam. The overlay is a thin lit
    line down every seam, brightest at the hole, and a spark in the hole."""
    base, glow = img(), img()
    hole = 1.7
    R = 7.0
    verts = [(hole * math.cos(i * math.pi / 3 - math.pi / 2), hole * math.sin(i * math.pi / 3 - math.pi / 2)) for i in range(6)]
    seams = []
    for i in range(6):
        (ax, ay), (bx, by) = verts[i], verts[(i + 1) % 6]
        ln = math.hypot(bx - ax, by - ay)
        seams.append((ax, ay, (bx - ax) / ln, (by - ay) / ln))

    def seam_at(sm, px, py):
        """(distance to the seam ray, angle of the seam at this pixel's radius)."""
        ax, ay, ux, uy = sm
        t = max(0.0, (px - ax) * ux + (py - ay) * uy)
        d = math.hypot(px - ax - ux * t, py - ay - uy * t)
        r = math.hypot(px, py)
        b = ax * ux + ay * uy
        c = ax * ax + ay * ay - r * r
        tr = -b + math.sqrt(max(0.0, b * b - c))
        return d, math.atan2(ay + uy * tr, ax + ux * tr)

    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = math.hypot(dx, dy)
            h = hex_dist(dx, dy, 0, 0)
            if h > R:
                base.putpixel((x, y), _frame(x, y))
                continue
            if h > R - 1:
                base.putpixel((x, y), tone(8.4 if dx + dy < 0 else 4.4))
                continue
            if h < hole * 0.9:
                base.putpixel((x, y), tone(0))
                glow.putpixel((x, y), lit(255))
                continue
            a = math.atan2(dy, dx)
            info = [seam_at(sm, dx, dy) for sm in seams]
            if min(d for d, _ in info) < 0.5:
                base.putpixel((x, y), tone(0.6))
                glow.putpixel((x, y), lit(240 - 16 * r))
                continue
            blade = min(range(6), key=lambda k: (a - info[k][1]) % (2 * math.pi))
            behind = (a - info[blade][1]) % (2 * math.pi)
            t = 3.0 + 0.32 * r + (1.0 if blade % 2 else 0)  # a shallow funnel, blades alternating
            if behind * r < 1.3:
                t += 1.8  # the leading edge of the blade, lifted over its neighbour
            base.putpixel((x, y), tone(t))
    return base, glow


def pit():
    """An open seal: the iris drawn back into its rim, a hex shaft stepping down into the dark, and the light deep in
    it. Each terrace is darker than the one above, its far wall catching a little light; the overlay traces the rim's
    corners, the faint edge of each step and the core at the bottom."""
    base, glow = img(), img()
    step = [[0] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            step[y][x] = int(hex_dist(x - 7.5, y - 7.5, 0, 0) / 1.6)
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            h = hex_dist(dx, dy, 0, 0)
            if h > 7.4:
                base.putpixel((x, y), _frame(x, y))
                continue
            if h > 6.4:
                base.putpixel((x, y), tone(8.4 if dx + dy < 0 else 4.6))
                continue
            s = step[y][x]
            t = 0.4 + s * 0.8 + (1.0 if dx + dy > 0 else 0)
            inner = any(step[y + oy][x + ox] < s for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1)) if 0 <= x + ox < 16 and 0 <= y + oy < 16)
            if inner and s >= 1:
                t += 1.4
                if 1 <= s <= 3:
                    glow.putpixel((x, y), lit(150 - 30 * (s - 1)))
            base.putpixel((x, y), tone(t))
            if h < 1.0:
                glow.putpixel((x, y), lit(255))
    return base, glow


def ichor():
    """Hive ichor (an item): a bead of black resin with a lit seam of hive light (Hollow's teal) through it. Polish
    package 17: a 3D drop (ichor_model) over two textures, the resin's dark gloss and the seam's light."""
    resin, seam = img(), img()
    n = noise(538)
    for y in range(16):
        for x in range(16):
            v = 2.6 + n[y][x] * 0.7 + (1.2 if (x + 2 * y) % 9 == 0 else 0)
            resin.putpixel((x, y), tone(v))
            k = (x * 7 + y * 3) % 5
            seam.putpixel((x, y), (150, 255, 225, 255) if k == 0 else (70, 255, 200, 255) if k < 3 else (46, 214, 168, 255))
    return resin, seam


def ichor_model():
    """The drop: stacked slabs, widest a third of the way up, drawn to a point; a lit seam slanting round its belly
    and a fleck of gloss up one side. Lit parts unshaded and full-bright."""
    def box(f, t, tex, lit=False, rot=None):
        s = [t[i] - f[i] for i in range(3)]
        def uv(k):
            w, h = {"north": (s[0], s[1]), "south": (s[0], s[1]), "east": (s[2], s[1]), "west": (s[2], s[1]),
                    "up": (s[0], s[2]), "down": (s[0], s[2])}[k]
            u0 = (f[0] if k in ("north", "south", "up", "down") else f[2]) % 16
            v0 = ((16 - t[1]) if k not in ("up", "down") else f[2]) % 16
            u0, v0 = min(u0, 16 - w), min(v0, 16 - h)
            return [round(u0, 3), round(v0, 3), round(u0 + w, 3), round(v0 + h, 3)]
        e = {"from": f, "to": t, "faces": {k: {"uv": uv(k), "texture": "#" + tex} for k in ("north", "south", "east", "west", "up", "down")}}
        if lit:
            e["shade"] = False
            e["forge_data"] = {"block_light": 15, "sky_light": 15}
        if rot:
            e["rotation"] = rot
        return e
    layers = [(0.5, 1.5, 2.2), (1.5, 3.0, 3.2), (3.0, 6.0, 3.6), (6.0, 8.0, 3.1), (8.0, 10.0, 2.3), (10.0, 11.8, 1.5),
              (11.8, 13.4, 0.8)]
    e = [box([8 - r, y0, 8 - r], [8 + r, y1, 8 + r], "resin") for y0, y1, r in layers]
    turn = {"angle": 22.5, "axis": "z", "origin": [8, 5, 8]}
    e.append(box([4.2, 4.6, 4.2], [11.8, 5.4, 4.4], "seam", True, turn))
    e.append(box([4.2, 4.6, 11.6], [11.8, 5.4, 11.8], "seam", True, turn))
    e.append(box([4.2, 4.6, 4.4], [4.4, 5.4, 11.6], "seam", True, turn))
    e.append(box([11.6, 4.6, 4.4], [11.8, 5.4, 11.6], "seam", True, turn))
    e.append(box([5.4, 7.0, 10.9], [6.4, 9.0, 11.2], "gloss"))
    e.append(box([5.0, 4.0, 11.5], [6.0, 5.2, 11.7], "gloss"))
    return {"credit": "Relic Forge, generated by tools/gen_blight_blocks.py (polish package 17)",
            "textures": {"particle": "relicforge:item/blight_ichor", "resin": "relicforge:item/blight_ichor",
                         "seam": "relicforge:item/blight_ichor_glow", "gloss": "relicforge:block/blight_chitin"},
            "display": {
                "gui": {"rotation": [20, 225, 0], "translation": [0, 0.5, 0], "scale": [0.8, 0.8, 0.8]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.4, 0.4, 0.4]},
                "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
                "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
                "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.45, 0.45, 0.45]},
                "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.45, 0.45, 0.45]}},
            "elements": e}


def lattice():
    """Lattice (part 3): what a Hegemon extrudes in its Crucible. An open truss of chitin struts: a frame round the
    edge (so blocks side by side read as one grid), crossed by diagonals that meet in a small hex node; the triangles
    between are open. The overlay is faint light in the nodes (the corners and the middle), where it was spun from."""
    base, glow = img(), img()
    for y in range(16):
        for x in range(16):
            px, py = x + 0.5, y + 0.5
            edge = min(px, py, 16 - px, 16 - py)
            d1 = abs(px - py) / math.sqrt(2)
            d2 = abs(px + py - 16) / math.sqrt(2)
            node = hex_dist(px, py, 8, 8)
            corner = min(math.hypot(px - cx, py - cy) for cx in (0, 16) for cy in (0, 16))
            if node < 2.2:
                base.putpixel((x, y), tone(8 if node > 1.4 else 2))
                if node <= 1.4:
                    glow.putpixel((x, y), lit(170))
            elif edge < 1.6:
                t = 6.2 if edge >= 0.6 else 3.2
                t += 1.2 if (py < 8 and edge == py) or (px < 8 and edge == px) else -0.6
                base.putpixel((x, y), tone(t))
                if corner < 1.6:
                    glow.putpixel((x, y), lit(110))
            elif d1 < 0.9 or d2 < 0.9:
                base.putpixel((x, y), tone(5.4 + (1.2 if (d1 < 0.9 and px < py) or (d2 < 0.9 and px + py < 16) else 0)))
    return base, glow


def conduit():
    """A conduit (part 3): a low chitin channel run across the Crucible's floor, a vein of light down its middle both
    ways (so a line of them reads as one, whichever way it runs) and a lit band round its sides. Unlit once cut."""
    top_b, top_g, side_b, side_g = img(), img(), img(), img()
    n = noise(23)
    for y in range(16):
        for x in range(16):
            dx, dy = abs(x - 7.5), abs(y - 7.5)
            vein = min(dx, dy)
            if vein < 1.0:
                top_b.putpixel((x, y), tone(1))
                top_g.putpixel((x, y), lit(255 if max(dx, dy) < 2 else 205 + 20 * n[y][x]))
            elif vein < 2.0:
                top_b.putpixel((x, y), tone(7.5 if (x < 7.5) == (y < 7.5) else 4.0))
            else:
                t = 3.4 + 0.8 * n[y][x] + (0.8 if (x + y) % 5 == 0 else 0)
                top_b.putpixel((x, y), tone(t))
            # sides: 6 px tall (rows 10 to 15 of the face), a lit band through them
            if y >= 10:
                if y == 12 or y == 13:
                    side_b.putpixel((x, y), tone(1))
                    side_g.putpixel((x, y), lit(200 if x % 4 else 255))
                else:
                    side_b.putpixel((x, y), tone(6.5 if y == 10 else 3.0 + 0.5 * n[y][x]))
    return top_b, top_g, side_b, side_g


def conduit_rise():
    """A conduit's riser (rf590): the face of the fold a conduit makes where its run steps up a block, its vein running
    straight up (no cross), so a run over uneven ground reads as one channel bent over each step."""
    base, glow = img(), img()
    n = noise(29)
    for y in range(16):
        for x in range(16):
            dx = abs(x - 7.5)
            if dx < 1.0:
                base.putpixel((x, y), tone(1))
                glow.putpixel((x, y), lit(215 + 20 * n[y][x]))
            elif dx < 2.0:
                base.putpixel((x, y), tone(7.5 if x < 7.5 else 4.0))
            else:
                base.putpixel((x, y), tone(3.4 + 0.8 * n[y][x] + (0.8 if (x + y) % 5 == 0 else 0)))
    return base, glow


def conduit_rise_model(side, lit_up, trim_n=False, trim_s=False):
    """A conduit's riser on its {@code side} (rf590): a plate 6 px thick up that side from the slab's top to 6 px over
    the block (flush with the top of the next conduit, a block up beyond it). North and south risers run the full
    width; east and west ones stop short of a north or south riser that's there too, so no two share a face."""
    z0, z1 = (6 if trim_n else 0), (10 if trim_s else 16)
    box = {"north": ([0, 6, 0], [16, 22, 6]), "south": ([0, 6, 10], [16, 22, 16]),
           "east": ([10, 6, z0], [16, 22, z1]), "west": ([0, 6, z0], [6, 22, z1])}[side]
    front = {"north": "south", "south": "north", "east": "west", "west": "east"}[side]
    flanks = [f for f in ("north", "south", "east", "west") if f not in (side, front)]

    def faces(top, face_tex, flank_tex, tint):
        g = {"tintindex": 0} if tint else {}
        out = {"up": dict({"texture": top}, **g), front: dict({"texture": face_tex}, **g)}
        for f in flanks:
            # The side's lit band turned upright.
            out[f] = dict({"texture": flank_tex, "uv": [0, 10, 16, 16], "rotation": 90}, **g)
        return out

    lo, hi = box
    elems = [{"from": lo, "to": hi, "faces": faces("#rise", "#rise", "#side", False)}]
    tex = {"particle": "relicforge:block/blight_conduit_side", "rise": "relicforge:block/blight_conduit_rise",
           "side": "relicforge:block/blight_conduit_side"}
    if lit_up:
        tex["rise_glow"] = "relicforge:block/blight_conduit_rise_glow"
        tex["side_glow"] = "relicforge:block/blight_conduit_side_glow"
        glo = [lo[i] - 0.01 for i in range(3)]
        ghi = [hi[i] + 0.01 for i in range(3)]
        glo[1], ghi[1] = 6.01, 22.01
        # Trimmed ends meet another riser's glow: keep to the same plane as it, never past it.
        if trim_n:
            glo[2] = 6.01
        if trim_s:
            ghi[2] = 9.99
        elems.append({"from": glo, "to": ghi, "shade": False,
                      "faces": faces("#rise_glow", "#rise_glow", "#side_glow", True)})
    return {"parent": "block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": elems}


SIDES = ("north", "east", "south", "west")
# The four turns of a run (rf590): the corner a bend cuts across, as the blockstate y turn of the north-east one.
BENDS = {("north", "east"): 0, ("east", "south"): 90, ("south", "west"): 180, ("west", "north"): 270}
TURNS = {"north": 0, "east": 90, "south": 180, "west": 270}


def conduit_plate():
    """A worked-out conduit's top (rf590): the channel's chitin without its light, which the run draws on over it."""
    base = img()
    n = noise(23)
    for y in range(16):
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            base.putpixel((x, y), tone(3.4 + 0.8 * n[y][x] + (0.8 if (x + y) % 5 == 0 else 0) + (1.4 if edge == 0 else 0)))
    return base


def conduit_node():
    """Where a run's light pools (rf590): a round node in the middle, for a run's end, a straight or a junction."""
    base, glow = img(), img()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 2.3:
                base.putpixel((x, y), tone(1))
                glow.putpixel((x, y), lit(255 if d < 1.3 else 225))
            elif d < 3.4:
                # A dim halo, so a run's light runs on through its node unbroken.
                base.putpixel((x, y), tone(7.5 if x + y < 15 else 4.0))
                glow.putpixel((x, y), lit(150))
    return base, glow


def conduit_slab_model(lit_up):
    """A worked-out conduit's slab (rf590): plain on top, its run's light drawn over it by the decals."""
    elems = [{"from": [0, 0, 0], "to": [16, 6, 16], "faces": dict(
        {"up": {"texture": "#plate"}, "down": {"texture": "#side", "uv": [0, 10, 16, 16]}},
        **{f: {"texture": "#side", "uv": [0, 10, 16, 16]} for f in SIDES})}]
    tex = {"particle": "relicforge:block/blight_conduit_side", "plate": "relicforge:block/blight_conduit_plate",
           "side": "relicforge:block/blight_conduit_side"}
    if lit_up:
        tex["side_glow"] = "relicforge:block/blight_conduit_side_glow"
        elems.append({"from": [-0.01, 0, -0.01], "to": [16.01, 6.01, 16.01], "shade": False, "faces": {
            f: {"texture": "#side_glow", "uv": [0, 10, 16, 16], "tintindex": 0} for f in SIDES}})
    return {"parent": "block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": elems}


def decal(lo, hi, tex, glow, uv, rotation=0, turn=None, lit_up=True, y=6.01):
    """A flat strip of a run's light on a conduit's top: its channel, and (lit) its glow just over it."""
    def one(yy, t, tint):
        face = {"texture": t, "uv": uv}
        if rotation:
            face["rotation"] = rotation
        if tint:
            face["tintindex"] = 0
        e = {"from": [lo[0], yy, lo[1]], "to": [hi[0], yy, hi[1]], "shade": not tint, "faces": {"up": face}}
        if turn is not None:
            e["rotation"] = {"angle": turn, "axis": "y", "origin": [(lo[0] + hi[0]) / 2, yy, (lo[1] + hi[1]) / 2]}
        return e
    out = [one(y, tex, False)]
    if lit_up:
        out.append(one(y + 0.01, glow, True))
    return out


def conduit_decal_model(elems, lit_up):
    tex = {"particle": "relicforge:block/blight_conduit_side", "rise": "relicforge:block/blight_conduit_rise",
           "node": "relicforge:block/blight_conduit_node"}
    if lit_up:
        tex["rise_glow"] = "relicforge:block/blight_conduit_rise_glow"
        tex["node_glow"] = "relicforge:block/blight_conduit_node_glow"
    return {"render_type": "minecraft:cutout", "ambientocclusion": False, "textures": tex, "elements": elems}


def conduit_run_models():
    """The run's light (rf590): a node, an arm from it to the north edge, and a bend from the north edge's middle
    straight across the corner to the east's (the others are these turned)."""
    out = {}
    h = 8 / math.sqrt(2) * 2  # a bend's length: edge middle to edge middle across the corner
    for lit_up in (True, False):
        sfx = "" if lit_up else "_dark"
        out["blight_conduit_node" + sfx] = conduit_decal_model(
            decal([5, 5], [11, 11], "#node", "#node_glow", [5, 5, 11, 11], lit_up=lit_up), lit_up)
        out["blight_conduit_arm" + sfx] = conduit_decal_model(
            decal([6, 0], [10, 5], "#rise", "#rise_glow", [6, 0, 10, 5], lit_up=lit_up), lit_up)
        out["blight_conduit_bend" + sfx] = conduit_decal_model(
            decal([10, 4 - h / 2], [14, 4 + h / 2], "#rise", "#rise_glow", [6, 0, 10, 11.3], turn=45,
                  lit_up=lit_up, y=6.015), lit_up)
    return out


def conduit_socket_model(lit_up):
    """A conduit's socket (rf590b) on its north side, where a pipe comes in: a collar on the slab as tall as the pipe,
    so the pipe's end is sunk in it and its light runs up the collar's face into the pipe."""
    elems = [{"from": [3.5, 6, 0], "to": [12.5, 12.5, 4], "faces": {
        "up": {"texture": "#side", "uv": [3.5, 0, 12.5, 4]},
        "south": {"texture": "#rise", "uv": [3.5, 3.5, 12.5, 10]},
        "east": {"texture": "#side", "uv": [0, 9.5, 4, 16]},
        "west": {"texture": "#side", "uv": [0, 9.5, 4, 16]}}}]
    tex = {"particle": "relicforge:block/blight_conduit_side", "rise": "relicforge:block/blight_conduit_rise",
           "side": "relicforge:block/blight_conduit_side"}
    if lit_up:
        tex["rise_glow"] = "relicforge:block/blight_conduit_rise_glow"
        elems.append({"from": [3.5, 6, 4.01], "to": [12.5, 12.5, 4.01], "shade": False, "faces": {
            "south": {"texture": "#rise_glow", "uv": [3.5, 3.5, 12.5, 10], "tintindex": 0}}})
    return {"parent": "block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": elems}


def conduit_states():
    """The conduit's blockstate (rf590): never worked out, the old slab with its cross of light; worked out, a plain
    slab with its run's light drawn where the run goes (a node and arms, or a bend across a corner), and a riser up
    each side where it steps up a block."""
    parts = [{"when": {"shaped": "false", "lit": "true"}, "apply": {"model": "relicforge:block/blight_conduit"}},
             {"when": {"shaped": "false", "lit": "false"}, "apply": {"model": "relicforge:block/blight_conduit_dark"}}]
    on, off = "flat|rise|pipe", "none"
    for lit_up in (True, False):
        sfx = "" if lit_up else "_dark"
        lv = "true" if lit_up else "false"
        parts.append({"when": {"shaped": "true", "lit": lv}, "apply": {"model": "relicforge:block/blight_conduit_slab" + sfx}})
        node, arms, bends = [], {d: [] for d in SIDES}, {k: [] for k in BENDS}
        for m in range(16):
            linked = {d for i, d in enumerate(SIDES) if m & (1 << i)}
            clause = dict({"shaped": "true", "lit": lv}, **{d: (on if d in linked else off) for d in SIDES})
            bend = next((k for k in BENDS if set(k) == linked), None)
            if bend:
                bends[bend].append(clause)
                continue
            node.append(clause)
            for d in linked:
                arms[d].append(clause)
        parts.append({"when": {"OR": node}, "apply": {"model": "relicforge:block/blight_conduit_node" + sfx}})
        for d in SIDES:
            parts.append({"when": {"OR": arms[d]}, "apply": dict({"model": "relicforge:block/blight_conduit_arm" + sfx},
                                                                  **({"y": TURNS[d]} if TURNS[d] else {}))})
        for k, turn in BENDS.items():
            parts.append({"when": {"OR": bends[k]}, "apply": dict({"model": "relicforge:block/blight_conduit_bend" + sfx},
                                                                   **({"y": turn} if turn else {}))})
        for d in SIDES:
            parts.append({"when": {"shaped": "true", "lit": lv, d: "pipe"},
                          "apply": dict({"model": "relicforge:block/blight_conduit_socket" + sfx}, **({"y": TURNS[d]} if TURNS[d] else {}))})
        for side in ("north", "south"):
            parts.append({"when": {"shaped": "true", "lit": lv, side: "rise"},
                          "apply": {"model": f"relicforge:block/blight_conduit_rise_{side}{sfx}"}})
        for side in ("east", "west"):
            for tn in (False, True):
                for ts in (False, True):
                    name = f"blight_conduit_rise_{side}" + ("_n" if tn else "") + ("_s" if ts else "") + sfx
                    parts.append({"when": {"shaped": "true", "lit": lv, side: "rise", "north": "rise" if tn else "none|flat|pipe",
                                           "south": "rise" if ts else "none|flat|pipe"},
                                  "apply": {"model": "relicforge:block/" + name}})
    return {"multipart": parts}


def conduit_rise_models():
    out = {}
    for lit_up in (True, False):
        sfx = "" if lit_up else "_dark"
        for side in ("north", "south"):
            out[f"blight_conduit_rise_{side}{sfx}"] = conduit_rise_model(side, lit_up)
        for side in ("east", "west"):
            for tn in (False, True):
                for ts in (False, True):
                    name = f"blight_conduit_rise_{side}" + ("_n" if tn else "") + ("_s" if ts else "") + sfx
                    out[name] = conduit_rise_model(side, lit_up, tn, ts)
    return out


def lattice_model(half):
    h = 8 if half else 16
    faces = lambda tex, tint: {f: dict({"texture": tex}, **({"tintindex": 0} if tint else {})) for f in ("down", "up", "north", "south", "west", "east")}
    elems = [{"from": [0, 0, 0], "to": [16, h, 16], "faces": faces("#base", False)},
             {"from": [-0.01, -0.01, -0.01], "to": [16.01, h + 0.01, 16.01], "shade": False, "faces": faces("#glow", True)}]
    # rf205: each side again just inside, facing in, so the far braces show through the open truss.
    top = h - 0.02
    inward = [("south", [0, 0, 0.02], [16, h, 0.02]), ("north", [0, 0, 15.98], [16, h, 15.98]),
              ("east", [0.02, 0, 0], [0.02, h, 16]), ("west", [15.98, 0, 0], [15.98, h, 16]),
              ("up", [0, 0.02, 0], [16, 0.02, 16]), ("down", [0, top, 0], [16, top, 16])]
    for face, lo, hi in inward:
        uv = [0, 16 - h, 16, 16] if face not in ("up", "down") else [0, 0, 16, 16]
        elems.append({"from": lo, "to": hi, "faces": {face: {"texture": "#base", "uv": uv}}})
    return {"parent": "block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "relicforge:block/blight_lattice", "base": "relicforge:block/blight_lattice",
                         "glow": "relicforge:block/blight_lattice_glow"},
            "elements": elems}


def conduit_model(lit_up):
    sides = ("north", "south", "west", "east")
    elems = [{"from": [0, 0, 0], "to": [16, 6, 16], "faces": dict(
        {"up": {"texture": "#top"}, "down": {"texture": "#side", "uv": [0, 10, 16, 16]}},
        **{f: {"texture": "#side", "uv": [0, 10, 16, 16]} for f in sides})}]
    tex = {"particle": "relicforge:block/blight_conduit_side", "top": "relicforge:block/blight_conduit",
           "side": "relicforge:block/blight_conduit_side"}
    if lit_up:
        tex["top_glow"] = "relicforge:block/blight_conduit_glow"
        tex["side_glow"] = "relicforge:block/blight_conduit_side_glow"
        elems.append({"from": [-0.01, 0, -0.01], "to": [16.01, 6.01, 16.01], "shade": False, "faces": dict(
            {"up": {"texture": "#top_glow", "tintindex": 0}},
            **{f: {"texture": "#side_glow", "uv": [0, 10, 16, 16], "tintindex": 0} for f in sides})})
    return {"parent": "block/block", "render_type": "minecraft:cutout", "textures": tex, "elements": elems}


def overlay_cube(base, glow, particle=None):
    """A full cube with its base texture and a tinted overlay just outside it."""
    faces = lambda tex, tint: {f: dict({"texture": tex}, **({"tintindex": 0} if tint else {})) for f in ("down", "up", "north", "south", "west", "east")}
    return {
        "parent": "block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": particle or "#base", "base": base, "glow": glow},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {f: dict(v, cullface=f) for f, v in faces("#base", False).items()}},
            {"from": [-0.01, -0.01, -0.01], "to": [16.01, 16.01, 16.01], "shade": False,
             "faces": {f: dict(v, cullface=f) for f, v in faces("#glow", True).items()}},
        ],
    }


def vein_model():
    def plane(z, tex, tint):
        face = {"texture": tex, "uv": [0, 0, 16, 16]}
        if tint:
            face["tintindex"] = 0
        return {"from": [0, 0, z], "to": [16, 16, z], "shade": not tint, "faces": {"north": dict(face), "south": dict(face)}}

    return {
        "ambientocclusion": False,
        "render_type": "minecraft:cutout",
        "textures": {"particle": "relicforge:block/blight_vein", "base": "relicforge:block/blight_vein", "glow": "relicforge:block/blight_vein_glow"},
        "elements": [plane(0.1, "#base", False), plane(0.15, "#glow", True)],
    }


def cocoon_model():
    def box(lo, hi, tex, tint):
        face = {"texture": tex}
        if tint:
            face["tintindex"] = 0
        return {"from": lo, "to": hi, "shade": not tint, "faces": {f: dict(face) for f in ("down", "up", "north", "south", "west", "east")}}

    return {
        "parent": "block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": "relicforge:block/blight_cocoon", "base": "relicforge:block/blight_cocoon", "glow": "relicforge:block/blight_cocoon_glow"},
        "elements": [
            box([3, 0, 3], [13, 13, 13], "#base", False),
            box([2.99, -0.01, 2.99], [13.01, 13.01, 13.01], "#glow", True),
            box([5, 13, 5], [11, 15, 11], "#base", False),
        ],
    }


def save(path, data):
    if isinstance(data, dict):
        fit_uvs(data)
        tidy(data)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main():
    os.makedirs(TEX, exist_ok=True)
    # The 16 px plates are the small chitin now (stairs, slabs, walls); gen_blight_works_blocks.py draws blight_chitin.
    chitin().save(os.path.join(TEX, "blight_chitin_small.png"))
    arm_b, arm_g = vein_arm()
    node_b, node_g = vein_node()
    arm_b.save(os.path.join(TEX, "blight_vein_arm.png"))
    save_animated(arm_g, os.path.join(TEX, "blight_vein_arm_glow.png"))
    node_b.save(os.path.join(TEX, "blight_vein_node.png"))
    save_animated(node_g, os.path.join(TEX, "blight_vein_node_glow.png"))
    vein_whole(arm_b, node_b).save(os.path.join(TEX, "blight_vein.png"))
    vein_whole(arm_g.crop((0, 0, 16, 16)), node_g.crop((0, 0, 16, 16))).save(os.path.join(TEX, "blight_vein_glow.png"))
    for name, fn in (("blight_comb", comb), ("blight_heart", heart), ("blight_cocoon", cocoon)):
        b, g = fn()
        b.save(os.path.join(TEX, name + ".png"))
        g.save(os.path.join(TEX, name + "_glow.png"))

    save(os.path.join(MODELS, "blight_comb.json"), overlay_cube("relicforge:block/blight_comb", "relicforge:block/blight_comb_glow"))
    save(os.path.join(MODELS, "blight_heart.json"), overlay_cube("relicforge:block/blight_heart", "relicforge:block/blight_heart_glow"))
    save(os.path.join(MODELS, "blight_vein.json"), vein_model())
    save(os.path.join(MODELS, "blight_cocoon.json"), cocoon_model())

    # Holds (part 2): resin, seals, Knots.
    resin().save(os.path.join(TEX, "blight_resin.png"))
    for name, fn in (("blight_seal", seal), ("blight_seal_open", pit), ("blight_knot", knot)):
        b, g = fn()
        b.save(os.path.join(TEX, name + ".png"))
        g.save(os.path.join(TEX, name + "_glow.png"))
    save(os.path.join(MODELS, "blight_resin.json"), {"parent": "block/cube_all", "textures": {"all": "relicforge:block/blight_resin"}})
    import qa_booth_fixes   # photo booth 2026-12-07: rim, ribs and sunk iris (and the Breach Gate's own look)
    qa_booth_fixes.seals()
    save(os.path.join(MODELS, "blight_knot.json"), overlay_cube("relicforge:block/blight_knot", "relicforge:block/blight_knot_glow"))
    save(os.path.join(MODELS, "blight_seal_open.json"), {
        "parent": "block/block", "render_type": "minecraft:cutout",
        "textures": {"particle": "relicforge:block/blight_seal_open", "base": "relicforge:block/blight_seal_open",
                     "glow": "relicforge:block/blight_seal_open_glow"},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 2, 16], "faces": {f: {"texture": "#base"} for f in ("down", "up", "north", "south", "west", "east")}},
            {"from": [0, 2.01, 0], "to": [16, 2.01, 16], "shade": False, "faces": {"up": {"texture": "#glow", "tintindex": 0}}},
        ]})
    save(os.path.join(STATES, "blight_resin.json"), {"variants": {"": {"model": "relicforge:block/blight_resin"}}})
    save(os.path.join(STATES, "blight_knot.json"), {"variants": {"": {"model": "relicforge:block/blight_knot"}}})
    save(os.path.join(STATES, "blight_seal.json"), {"variants": {"open=false": {"model": "relicforge:block/blight_seal"},
                                                               "open=true": {"model": "relicforge:block/blight_seal_open"}}})
    save(os.path.join(ITEMS, "blight_resin.json"), {"parent": "relicforge:block/blight_resin"})

    # Hegemons (part 3): the Crucible's lattice and conduits.
    b, g = lattice()
    b.save(os.path.join(TEX, "blight_lattice.png"))
    g.save(os.path.join(TEX, "blight_lattice_glow.png"))
    tb, tg, sb, sg = conduit()
    tb.save(os.path.join(TEX, "blight_conduit.png"))
    tg.save(os.path.join(TEX, "blight_conduit_glow.png"))
    sb.save(os.path.join(TEX, "blight_conduit_side.png"))
    sg.save(os.path.join(TEX, "blight_conduit_side_glow.png"))
    save(os.path.join(MODELS, "blight_lattice.json"), lattice_model(False))
    save(os.path.join(MODELS, "blight_lattice_half.json"), lattice_model(True))
    save(os.path.join(MODELS, "blight_conduit.json"), conduit_model(True))
    save(os.path.join(MODELS, "blight_conduit_dark.json"), conduit_model(False))
    save(os.path.join(STATES, "blight_lattice.json"), {"variants": {"half=false": {"model": "relicforge:block/blight_lattice"},
                                                                  "half=true": {"model": "relicforge:block/blight_lattice_half"}}})
    rb, rg = conduit_rise()
    rb.save(os.path.join(TEX, "blight_conduit_rise.png"))
    rg.save(os.path.join(TEX, "blight_conduit_rise_glow.png"))
    for name, m in conduit_rise_models().items():
        save(os.path.join(MODELS, name + ".json"), m)
    conduit_plate().save(os.path.join(TEX, "blight_conduit_plate.png"))
    nb, ng = conduit_node()
    nb.save(os.path.join(TEX, "blight_conduit_node.png"))
    ng.save(os.path.join(TEX, "blight_conduit_node_glow.png"))
    save(os.path.join(MODELS, "blight_conduit_slab.json"), conduit_slab_model(True))
    save(os.path.join(MODELS, "blight_conduit_slab_dark.json"), conduit_slab_model(False))
    for name, m in conduit_run_models().items():
        save(os.path.join(MODELS, name + ".json"), m)
    save(os.path.join(MODELS, "blight_conduit_socket.json"), conduit_socket_model(True))
    save(os.path.join(MODELS, "blight_conduit_socket_dark.json"), conduit_socket_model(False))
    save(os.path.join(STATES, "blight_conduit.json"), conduit_states())

    for name in ("blight_chitin", "blight_comb", "blight_heart", "blight_cocoon"):
        save(os.path.join(STATES, name + ".json"), {"variants": {"": {"model": "relicforge:block/" + name}}})
    # Veins: one plane per face that holds them (the glow lichen layout).
    turns = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    save(os.path.join(STATES, "blight_vein.json"), {"multipart": [
        {"when": {face: "true"}, "apply": dict({"model": "relicforge:block/blight_vein", "uvlock": True}, **turn)}
        for face, turn in turns.items()]})

    for name in ("blight_chitin", "blight_comb", "blight_heart"):
        save(os.path.join(ITEMS, name + ".json"), {"parent": "relicforge:block/" + name})

    item_tex = os.path.join(ROOT, "textures", "item")
    os.makedirs(item_tex, exist_ok=True)
    bead, seam = ichor()
    bead.save(os.path.join(item_tex, "blight_ichor.png"))
    seam.save(os.path.join(item_tex, "blight_ichor_glow.png"))
    save(os.path.join(ITEMS, "blight_ichor.json"), ichor_model())


if __name__ == "__main__":
    main()
