#!/usr/bin/env python3
"""Before/after sheets for Region 6 of blight/archivist-inside-design.md (the Archivist's blocks improved, B1-B8 all
A): the same small pieces built twice, once from today's blocks (tools/gen_inside_blocks.py's textures and models as
they are in src/main/resources, and the vanilla stand-ins) and once from tools/inside_preview/blocks_v2.py's proposed
ones, drawn by blocks_v2_render's z-buffered renderer.

    python3 tools/inside_preview/blocks_v2_sheets.py <out dir> [--vanilla <dir with assets/minecraft>]

writes ring1-blocks-before-after.png, ring2-blocks-before-after.png, ring3-blocks-before-after.png and
district-held-vs-won.png. The vanilla stand-ins (dark oak stairs, ladder, chain, smooth sandstone stairs) are drawn
from Minecraft's own models and textures, extracted from the client jar into --vanilla (assets/minecraft/...).

The plan's own layouts (InsidePlan, StacksPlan, ScriptoriumPlan) are seeded per district now, so these pieces are
hand-built to match the v1 sheets' vignettes rather than dumped from the plan; before and after are the same cells.
"""
import hashlib
import os
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import blocks_v2  # noqa: E402
import blocks_v2_render as R  # noqa: E402

B = R.Block
INK = (235, 225, 205)
DIM = (150, 140, 125)
BG = R.BG


def font(size, bold=False):
    for p in ('/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf' % ('-Bold' if bold else ''),
              '/usr/share/fonts/dejavu/DejaVuSans%s.ttf' % ('-Bold' if bold else '')):
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


F13, F15, F18, F24 = font(13), font(15), font(18, True), font(24, True)


def v1(n, **kw):
    return B('relicforge:block/archivist_' + n, **kw)


def v2(n, **kw):
    return B('relicforge:block/archivist2_' + n, **kw)


def mc(n, **kw):
    return B('minecraft:block/' + n, **kw)


def h(*a):
    """A stable hash of some ints, 0..1."""
    return int(hashlib.md5(repr(a).encode()).hexdigest()[:8], 16) / 0xFFFFFFFF


# --- floors -------------------------------------------------------------------------------------------------------

def tissue_v1(x, z):
    return v1('tissue_%d' % ((x * 7 + z * 3) % 3 if (x + z) % 4 else 0))


TISSUE_W = [(0, 30), (1, 22), (2, 18), (3, 12), (4, 12), (5, 6)]


def pick(weights, r):
    t = sum(w for _, w in weights)
    r *= t
    for v, w in weights:
        r -= w
        if r < 0:
            return v
    return weights[-1][0]


def tissue_v2(x, z):
    """A weighted random variant, turned at random (blockstate random variants)."""
    return v2('tissue_%d' % pick(TISSUE_W, h(x, z, 1)), ry=90 * int(h(x, z, 2) * 4))


def vellum_v1(x, z, ink=False):
    return v1('ink' if ink else 'vellum')


VELLUM_W = [('vellum_0', 40), ('vellum_1', 30), ('vellum_2', 24), ('vellum_glyph', 3), ('vellum_blot', 2)]
PAGE_W = [('page_0', 46), ('page_1', 46), ('page_glyph', 4), ('page_blot', 3)]


def vellum_v2(x, z, ink=False, page=False):
    if ink:
        return v2('vellum_margin')
    name = pick(PAGE_W if page else VELLUM_W, h(x, z, 3))
    flip = 180 * int(h(x, z, 4) * 2)          # 0/180 keeps the rules running along x
    return v2(name, ry=flip)


def floor(sc, x0, x1, z0, z1, fn, y=0):
    for x in range(x0, x1):
        for z in range(z0, z1):
            sc[(x, y, z)] = fn(x, z)


# rotations: models face +z (south) or climb toward -z (north); state y turns them clockwise seen from above
FACE_Y = {'south': 0, 'west': 90, 'north': 180, 'east': 270}      # where a +z-facing model ends up facing
ARM_Y = {(0, -1): 0, (1, 0): 90, (0, 1): 180, (-1, 0): 270}       # a north-pointing arm turned toward (dx, dz)


# --- ring one pieces ----------------------------------------------------------------------------------------------

def panel_v2(u, y, u0=0, y0=0, wall=0):
    i = (u - u0) % 3
    j = 2 - (y - y0) % 3
    tag = 'b' if h((u - u0) // 3, (y - y0) // 3, wall, 5) > 0.5 else ''
    return v2('panel%s_%d' % (tag, j * 3 + i))


def wall_run(new, length=11, height=9, tendon_won=False, lamp_at=None, depth=3):
    """A wall along x (z = 0) facing +z: plinth course, two courses of 3x3 armour panels split by a tendon band, a cap
    course; rib pilasters every ten. Floor in front."""
    sc = {}
    floor(sc, 0, length, 1, 1 + depth, tissue_v2 if new else tissue_v1)
    floor(sc, 0, length, 0, 1, tissue_v2 if new else tissue_v1)
    for x in range(length):
        rib = x % 10 == 0
        for y in range(1, height + 1):
            c = (x, y, 0)
            if not new:
                if rib:
                    sc[c] = v1('plate_rib')
                elif y == height:
                    sc[c] = v1('plate_cap')
                elif y == 5:
                    sc[c] = v1('vein_cleansed' if tendon_won else 'vein')
                else:
                    sc[c] = v1('plate')
                continue
            if rib:
                sc[c] = v2('pilaster_base' if y == 1 else 'pilaster_cap' if y == height else 'pilaster')
            elif y == 1 or y == height:
                sc[c] = v2('plinth')
            elif y == 5:
                clamp = x % 10 in (4, 7)
                sc[c] = v2('tendon' + ('_clamp' if clamp else '') + ('_won' if tendon_won else ''))
            else:
                sc[c] = panel_v2(x, y, 1, 2 if y < 5 else 6)
    if lamp_at:
        for (x, y) in lamp_at:
            sc[(x, y, 0)] = v2('photophore' + ('_won' if tendon_won else ''), light=14 if tendon_won else 7) if new \
                else v1('lamp', light=14)
    return sc


VEIN_PATH = [(0, 2), (1, 2), (2, 2), (2, 3), (3, 3), (4, 3), (5, 3), (5, 2), (6, 2), (7, 2), (7, 1), (7, 0), (5, 4),
             (5, 5), (5, 6), (5, 7), (8, 2), (9, 2), (1, 3), (1, 4), (1, 5), (2, 5)]
CRUST_CORE = [(7, 5), (8, 5), (8, 6), (7, 6), (9, 6), (8, 7)]


def floor_patch(new, stage, w=10, d=8):
    """Tissue with a vein network and a crust patch: stage 0 held by the Blight, 1 being won back (v2 only), 2 won."""
    sc = {}
    floor(sc, 0, w, 0, d, tissue_v2 if new else tissue_v1)
    veins = set(VEIN_PATH)
    core = set(CRUST_CORE)
    edge = set()
    for (x, z) in core:
        for dx, dz in ARM_Y:
            n = (x + dx, z + dz)
            if n not in core and 0 <= n[0] < w and 0 <= n[1] < d and n not in veins:
                edge.add(n)
    for (x, z) in veins:
        c = (x, 0, z)
        if not new:
            sc[c] = v1('vein_cleansed' if stage == 2 else 'vein')
            continue
        parts = [v2('vein_node_%d' % stage, light=5 if stage == 2 else 0)]
        for (dx, dz), ry in ARM_Y.items():
            n = (x + dx, z + dz)
            if n in veins or not (0 <= n[0] < w and 0 <= n[1] < d):
                parts.append(v2('vein_arm_%d' % stage, ry=ry))
        sc[c] = parts
    for (x, z) in core:
        c = (x, 0, z)
        if not new:
            sc[c] = B('relicforge:block/blight_chitin') if stage == 0 else tissue_v1(x, z)
        else:
            sc[c] = v2('crust_%d' % stage, ry=90 * int(h(x, z, 6) * 4))
    for (x, z) in edge:
        c = (x, 0, z)
        if not new:
            sc[c] = v1('crust_edge') if stage == 0 else tissue_v1(x, z)
            continue
        if stage == 2:
            sc[c] = tissue_v2(x, z)
            continue
        for (dx, dz), ry in ARM_Y.items():
            if (x + dx, z + dz) in core:
                sc[c] = v2('crust_edge_%d' % stage, ry=ry)
                break
    return sc


RING8 = {(0, -1): ('side', 0), (1, 0): ('side', 90), (0, 1): ('side', 180), (-1, 0): ('side', 270),
         (-1, -1): ('corner', 0), (1, -1): ('corner', 90), (1, 1): ('corner', 180), (-1, 1): ('corner', 270)}


def battery(new, charged, w=5):
    sc = {}
    floor(sc, 0, w, 0, w, tissue_v2 if new else tissue_v1)
    m = w // 2
    if not new:
        for (dx, dz) in RING8:
            sc[(m + dx, 1, m + dz)] = v1('plate_cap')
        for y in range(1, 6):
            sc[(m, y, m)] = v1('battery_shell_%d' % (3 if charged else 0), light=12 if charged else 0)
        return sc
    lit = 1 if charged else 0
    for (dx, dz), (kind, ry) in RING8.items():
        sc[(m + dx, 1, m + dz)] = v2('socket_%s_%d' % (kind, lit), ry=ry)
    sc[(m, 1, m)] = v2('battery_socket')
    for y, part in ((2, 'low'), (3, 'mid'), (4, 'low'), (5, 'tip')):
        sc[(m, y, m)] = v2('crystal_%s_%d' % (part, lit), light=12 if charged else 0)
    return sc


def spawner(new, clean, w=5):
    sc = {}
    floor(sc, 0, w, 0, w, tissue_v2 if new else tissue_v1)
    m = w // 2
    if not new:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                sc[(m + dx, 1, m + dz)] = v1('marrow' + ('_cleansed' if clean else ''))
        for y in (2, 3, 4):
            sc[(m, y, m)] = v1('marrow_core' + ('_cleansed' if clean else ''))
        return sc
    for y, layer in ((1, 'low'), (2, 'mid'), (3, 'top')):
        for (dx, dz), (kind, ry) in RING8.items():
            sc[(m + dx, y, m + dz)] = v2('cage_%s_%s_%d' % (kind, layer, clean), ry=ry)
        sc[(m, y, m)] = v2('cage_core_%s_%d' % (layer, clean), light=6 if clean else 0)
    return sc


def font_well(new, w=7):
    sc = {}
    floor(sc, 0, w, 0, w, tissue_v2 if new else tissue_v1)
    for x in range(2, 5):
        for z in range(2, 5):
            sc[(x, 0, z)] = B('relicforge:block/font_light', light=10)
    for x in range(1, 6):
        for z in range(1, 6):
            if 2 <= x <= 4 and 2 <= z <= 4:
                continue
            c = (x, 1, z)
            if not new:
                sc[c] = v1('well_rim')
                continue
            corner = x in (1, 5) and z in (1, 5)
            if corner:
                ry = {(1, 1): 0, (5, 1): 90, (5, 5): 180, (1, 5): 270}[(x, z)]
                sc[c] = v2('well_corner', ry=ry)
            else:
                ry = 0 if z == 1 else 180 if z == 5 else 90 if x == 5 else 270
                sc[c] = v2('well_rim', ry=ry)
    return sc


def iris_door(new, opened, w=11, ht=10):
    """A bulkhead wall (z = 0, facing +z) with an iris door in it: lid blades inside r 3, the rim ring to r 4.2."""
    sc = {}
    floor(sc, 0, w, 0, 3, tissue_v2 if new else tissue_v1)
    cx, cy = (w - 1) / 2, 5.0
    import math
    for x in range(w):
        for y in range(1, ht + 1):
            d = math.hypot(x - cx, y - cy)
            c = (x, y, 0)
            if d < 3.05:
                if opened:
                    continue
                if d < 0.5:
                    sc[c] = v1('iris_seam_cleansed' if False else 'iris_seam', rx=90)
                    continue
                s = int(((math.atan2(y - cy, x - cx) + math.pi) / (2 * math.pi)) * 8 + 0.5) % 8
                band = 0 if d > 2.2 else 1 if d > 1.2 else 2
                sc[c] = v2('blade_%d_%d_%d' % (s % 2, 90 * ((s // 2) % 2), band)) if new \
                    else v1('iris_blade_%d' % (s % 2))
            elif d < 4.3:
                sc[c] = v2('iris_ring_%d' % (1 if opened else 0)) if new else v1('iris_rim' + ('_open' if opened else ''))
            else:
                sc[c] = panel_v2(x, y, 1, 0) if new else v1('plate')
    return sc


def lamp_piece(new, won):
    return wall_run(new, length=5, height=6, tendon_won=won, lamp_at=[(2, 3)], depth=2)


# --- ring two pieces ----------------------------------------------------------------------------------------------

INK_ROWS = {2: (0, 1, 2, 4, 5, 6, 7), 6: (1, 2, 3, 5, 6, 8, 9)}


def vellum_patch(new, w=10, d=8):
    sc = {}
    for x in range(w):
        for z in range(d):
            ink = z in INK_ROWS and x in INK_ROWS[z]
            sc[(x, 0, z)] = vellum_v2(x, z, ink) if new else vellum_v1(x, z, ink)
    return sc


def stair_gallery(new, w=10, d=8, G=5):
    """A hall floor; a gallery at height G over the back three rows (shelves under it, books behind), its rail on
    the front edge; a spiral stair round a newel up to it at the left; a rolling ladder from the rail at the right."""
    sc = {}
    for x in range(w):
        for z in range(d):
            sc[(x, 0, z)] = vellum_v2(x, z) if new else vellum_v1(x, z)
    for x in range(w):
        for z in range(0, 3):
            for y in range(1, G):
                sc[(x, y, z)] = v1('books_%d' % int(h(x, y, z) * 4)) if z == 2 else v1('shelf')
            sc[(x, G, z)] = v1('shelf')
        if x > 1:  # the rail opens where the stair comes up onto the gallery
            sc[(x, G + 1, 2)] = v1('rail')
        for y in range(G + 1, G + 5):
            sc[(x, y, 0)] = v1('books_%d' % int(h(x, y, 9) * 4))
    # spiral round (1, 4): eight cells, rising one a step
    ring = [(2, 5), (1, 5), (0, 5), (0, 4), (0, 3)]
    for k, (x, z) in enumerate(ring):
        y = k + 1
        nx, nz = ring[k + 1] if k + 1 < len(ring) else (x, z - 1)
        dx, dz = nx - x, nz - z
        if new:
            ry = {(0, -1): 180, (1, 0): 270, (0, 1): 0, (-1, 0): 90}[(dx, dz)]  # the tall half toward the next step
            sc[(x, y, z)] = v2('stair_step', ry=ry)
        else:
            ry = {(1, 0): 0, (0, 1): 90, (-1, 0): 180, (0, -1): 270}[(dx, dz)]
            sc[(x, y, z)] = mc('dark_oak_stairs', ry=ry)
    for y in range(1, G + 2):
        sc[(1, y, 4)] = v2('newel') if new else v1('shelf')
    # the ladder at x 7, against the shelves' face (north), from the floor to the rail
    lx = 7
    for y in range(1, G + 1):
        if new:
            sc[(lx, y, 3)] = v2('ladder_foot' if y == 1 else 'ladder')
        else:
            sc[(lx, y, 3)] = mc('ladder', ry=180)
    if new:
        sc[(lx, G + 1, 3)] = v2('ladder_hook')
    return sc


def lectern_desk(new, won, w=8, d=6):
    sc = {}
    for x in range(w):
        for z in range(d):
            ink = z == 4 and x in (0, 1, 2, 5, 6)
            sc[(x, 0, z)] = vellum_v2(x, z, ink) if new else vellum_v1(x, z, ink)
    if not new:
        for x in (1, 2):
            for z in (1, 2):
                for y in (1, 2):
                    sc[(x, y, z)] = v1('index_lit' if won else 'index', light=8 if won else 0)
        for x in (4, 5, 6):
            for z in (1, 2):
                sc[(x, 1, z)] = v1('desk')
        for x in (4, 5, 6):
            sc[(x, 2, 2)] = v1('desk')
        return sc
    for (x, z), ry in (((1, 1), 0), ((2, 1), 90), ((2, 2), 180), ((1, 2), 270)):
        sc[(x, 1, z)] = v2('lectern_base', ry=ry)
        sc[(x, 2, z)] = v2('lectern_head_%d%d_%d' % (x - 1, z - 1, won), light=8 if won else 0)
    sc[(5, 1, 2)] = v2('desk_w')
    sc[(6, 1, 2)] = v2('desk_e')
    return sc


# --- ring three pieces --------------------------------------------------------------------------------------------

def page_floor(new, w=10, d=8):
    sc = {}
    for x in range(w):
        for z in range(d):
            if new:
                sc[(x, 0, z)] = v2('gutter') if x == 5 else vellum_v2(x, z, page=True)
            else:
                ink = (z % 4 == 1) and (x + z) % 5 not in (0,)
                sc[(x, 0, z)] = v1('ink' if ink and x != 5 else 'vellum')
    return sc


def inkwell(new, won, w=6):
    sc = {}
    floor(sc, 0, w, 0, w, (lambda x, z: vellum_v2(x, z, page=True)) if new else (lambda x, z: v1('vellum')))
    if not new:
        for x in (1, 2, 3):
            for z in (1, 2, 3):
                sc[(x, 1, z)] = v1('plate_cap')
        for x in (1, 2):
            for z in (1, 2):
                for y in (2, 3):
                    sc[(x, y, z)] = v1('battery_shell_%d' % (3 if won else 0), light=12 if won else 0)
        sc[(1, 4, 1)] = v1('nib')
        sc[(2, 4, 1)] = v1('nib')
        return sc
    for (x, z), ry in (((1, 1), 0), ((2, 1), 90), ((2, 2), 180), ((1, 2), 270)):
        sc[(x, 1, z)] = v2('inkwell_foot_%d' % won, ry=ry, light=12 if won else 0)
        sc[(x, 2, z)] = v2('inkwell_body_%d' % won, ry=ry)
        sc[(x, 3, z)] = v2('inkwell_neck_%d' % won, ry=ry)
    sc[(1, 3, 1)] = [sc[(1, 3, 1)], v2('inkwell_quill')]
    return sc


def quill_rack(new, won, w=6):
    sc = {}
    floor(sc, 0, w, 0, w, (lambda x, z: vellum_v2(x, z, page=True)) if new else (lambda x, z: v1('vellum')))
    if not new:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                sc[(2 + dx, 1, 2 + dz)] = v1('marrow' + ('_cleansed' if won else ''))
        for y in range(2, 6):
            sc[(2, y, 2)] = v1('marrow_core' + ('_cleansed' if won else ''))
        for (x, z) in ((1, 1), (3, 1), (1, 3), (3, 3)):
            for y in (2, 3):
                sc[(x, y, z)] = v1('quill')
        return sc
    for x in (1, 2, 3):
        sc[(x, 1, 3)] = v2('rack_%d' % won, light=6 if won else 0)
        sc[(x, 1, 2)] = v2('rack_%d' % won, ry=180)
    return sc


def seal(new, won, w=6):
    sc = {}
    floor(sc, 0, w, 0, w, (lambda x, z: vellum_v2(x, z, page=True)) if new else (lambda x, z: v1('vellum')))
    for (x, z), ry in (((2, 2), 0), ((3, 2), 90), ((3, 3), 180), ((2, 3), 270)):
        if new:
            sc[(x, 1, z)] = v2('seal_%d' % won, ry=ry, light=6 if won else 0)
        else:
            sc[(x, 1, z)] = v1('wax_lit' if won else 'wax')
    return sc


def leaf_ramp(new, d=3):
    sc = {}
    for x in range(8):
        for z in range(d):
            sc[(x, 0, z)] = vellum_v2(x, z, page=True) if new else v1('vellum')
    for k in (1, 2, 3):
        for z in range(d):
            sc[(k, k, z)] = v2('leaf_ramp') if new else mc('smooth_sandstone_stairs')
            for y in range(1, k):
                sc[(k, y, z)] = vellum_v2(k, z + 10 * y, page=True) if new else v1('vellum')
    for x in (4, 5, 6, 7):
        for z in range(d):
            for y in range(1, 4):
                sc[(x, y, z)] = vellum_v2(x, z + 10 * y, page=True) if new else v1('vellum')
    return sc


def page_chain(new):
    sc = {}
    for x in range(4):
        for z in range(3):
            sc[(x, 0, z)] = vellum_v2(x, z, page=True) if new else v1('vellum')
    for x in range(4):
        sc[(x, 8, 1)] = v1('shelf')
    for x in (1, 2):
        for y in range(4, 8):
            sc[(x, y, 1)] = v2('page_chain') if new else mc('chain')
        for y in (2, 3):
            sc[(x, y, 1)] = vellum_v2(x, y, page=True) if new else v1('vellum')
    return sc


# --- the district -------------------------------------------------------------------------------------------------

def district(new, won):
    """A corner of a ring one district: a back wall (z 0, facing +z) and a side wall (x 13, facing -x), the floor with
    a vein run and a crust patch, a battery, a marrow spawner, lamps on both walls."""
    sc = {}
    W, D, H = 14, 11, 9
    stage = 2 if won else 0
    patch = floor_patch(new, stage, W - 1, D)
    for (x, y, z), b in patch.items():
        sc[(x, y, z + 1)] = b
    floor(sc, 0, W, 0, 1, tissue_v2 if new else tissue_v1)
    floor(sc, W - 1, W, 0, D + 1, tissue_v2 if new else tissue_v1)
    back = wall_run(new, length=W - 1, height=H, tendon_won=won, lamp_at=[(5, 3), (8, 7)], depth=0)
    for (x, y, z), b in back.items():
        if y > 0:
            sc[(x, y, z)] = b
    side = wall_run(new, length=D + 1, height=H, tendon_won=won, lamp_at=[(6, 3)], depth=0)
    for (u, y, z), b in side.items():
        if y <= 0:
            continue
        for bb in R.blocks_at(b):
            bb.ry = (bb.ry + 90) % 360
        sc[(W - 1, y, u)] = b
    for (x, y, z), b in battery(new, won).items():
        if y > 0:
            sc[(x + 1, y, z + 6)] = b
    for (x, y, z), b in spawner(new, won).items():
        if y > 0:
            sc[(x + 9, y, z + 1)] = b
    return sc


# --- composing ----------------------------------------------------------------------------------------------------

def wrap(text, fnt, width):
    lines, cur = [], ''
    d = ImageDraw.Draw(Image.new('RGB', (1, 1)))
    for w in text.split():
        t = (cur + ' ' + w).strip()
        if d.textlength(t, font=fnt) > width and cur:
            lines.append(cur)
            cur = w
        else:
            cur = t
    if cur:
        lines.append(cur)
    return lines


def label(im, text, minw=300):
    W = max(im.width, minw)
    lines = wrap(text, F15, W - 12)
    pad = 10 + 20 * len(lines)
    out = Image.new('RGBA', (W, im.height + pad), BG + (255,))
    d = ImageDraw.Draw(out)
    for i, ln in enumerate(lines):
        d.text((6, 6 + 20 * i), ln, fill=INK, font=F15)
    out.alpha_composite(im, ((W - im.width) // 2, pad))
    return out


def row(ims, gap=16):
    W = sum(i.width for i in ims) + gap * (len(ims) - 1)
    H = max(i.height for i in ims)
    out = Image.new('RGBA', (W, H), BG + (255,))
    x = 0
    for i in ims:
        out.alpha_composite(i, (x, H - i.height))
        x += i.width + gap
    return out


def col(ims, gap=16):
    W = max(i.width for i in ims)
    H = sum(i.height for i in ims) + gap * (len(ims) - 1)
    out = Image.new('RGBA', (W, H), BG + (255,))
    y = 0
    for i in ims:
        out.alpha_composite(i, (0, y))
        y += i.height + gap
    return out


def section(title, before, after, note=None):
    """A titled row: today's on the left, the proposal on the right, a rule between."""
    left = col(before, 12)
    right = col(after, 12)
    H = max(left.height, right.height)
    W = left.width + right.width + 60
    notes = wrap(note, F13, W - 20) if note else []
    top = 36 + 18 * len(notes) + 22
    out = Image.new('RGBA', (W, H + top), BG + (255,))
    d = ImageDraw.Draw(out)
    d.text((10, 8), title, fill=INK, font=F18)
    for i, ln in enumerate(notes):
        d.text((10, 34 + 18 * i), ln, fill=DIM, font=F13)
    d.text((10, top - 18), 'BEFORE (today)', fill=(220, 130, 110), font=F15)
    d.text((left.width + 50, top - 18), 'AFTER (proposed, A)', fill=(140, 210, 130), font=F15)
    out.alpha_composite(left, (10, top + 4))
    d.line([(left.width + 30, top), (left.width + 30, top + H)], fill=(70, 64, 56), width=2)
    out.alpha_composite(right, (left.width + 50, top + 4))
    return out


def sheet(title, sub, sections, path):
    body = col(sections, 26)
    out = Image.new('RGBA', (body.width + 40, body.height + 110), BG + (255,))
    d = ImageDraw.Draw(out)
    d.text((20, 14), title, fill=INK, font=F24)
    for i, ln in enumerate(wrap(sub, F13, body.width - 20)):
        d.text((20, 50 + 18 * i), ln, fill=DIM, font=F13)
    out.alpha_composite(body, (20, 90))
    out.convert('RGB').save(path)
    print(path, out.size)


def main():
    out = sys.argv[1]
    vanilla = None
    if '--vanilla' in sys.argv:
        vanilla = sys.argv[sys.argv.index('--vanilla') + 1]
    os.makedirs(out, exist_ok=True)
    scratch = tempfile.mkdtemp(prefix='blocks_v2_')
    blocks_v2.build(scratch)
    roots = [scratch, R.SRC_ASSETS] + ([os.path.join(vanilla, 'assets')] if vanilla else [])
    A = R.Assets(roots)

    def draw(sc, scale=22, ambient=14, **kw):
        return R.render(A, sc, scale=scale, ambient=ambient, **kw)

    def pair(fn, labels, scale=22, **kw):
        """before column, after column for fn(new, *args) over labels [(text, args)]."""
        b = [label(draw(fn(False, *a), scale, **kw), t) for t, a in labels]
        n = [label(draw(fn(True, *a), scale, **kw), t) for t, a in labels]
        return b, n

    # ---- ring one -------------------------------------------------------------------------------------------------
    secs = []
    b = [label(draw(wall_run(False), 30), 'gold plate wall, rib, vein band (held)')]
    n = [row([label(draw(wall_run(True), 30), '3x3 armour panels, rib pilasters, tendon band (held)'),
              label(draw(wall_run(True, tendon_won=True), 30), 'the same won back: the tendon\'s threads gold')])]
    secs.append(section('B2  Ring one\'s walls', b, n,
                        'panels picked by world position (PANEL 0..8); darker metal than the floor; ribs stand 4 px '
                        'proud with capital and plinth'))
    b = [label(draw(floor_patch(False, 0), 28), 'held: flat blue veins, borrowed chitin'),
         label(draw(floor_patch(False, 2), 28), 'won back: a palette swap')]
    n = [row([label(draw(floor_patch(True, 0), 28), 'stage 0 held: raised tubes pulsing, crust plates with lit cracks'),
              label(draw(floor_patch(True, 1), 28), 'stage 1: tubes sinking, crust cracking open (gold)')]),
         label(draw(floor_patch(True, 2), 28), 'stage 2 won: flush gold inlay (light 5), crust gone to tissue')]
    secs.append(section('B3  The floor and the Blight on it', b, n,
                        'six weighted tissue variants, randomly turned; veins a 4 px multipart tube on the floor block; '
                        'the crust its own block with a creeping edge'))
    feats_b, feats_n = [], []
    for fn, nm, args in ((battery, 'battery', [('held (charge 0)', (False,)), ('won (charged)', (True,))]),
                         (spawner, 'marrow spawner', [('held', (0,)), ('won (cleansed)', (1,))])):
        bb, nn = pair(fn, args, 32)
        feats_b.append(row(bb))
        feats_n.append(row(nn))
    bb, nn = pair(font_well, [('Font well', ())], 32)
    feats_b.append(row(bb))
    feats_n.append(row(nn))
    bb, nn = pair(iris_door, [('iris door, shut (held)', (False,)), ('open (won)', (True,))], 26)
    feats_b.append(row(bb))
    feats_n.append(row(nn))
    secs.append(section('B4  The features get shapes', feats_b, feats_n,
                        'battery: faceted crystal on a clawed socket, charge glowing up through it; spawner: bone lattice '
                        'round a lit core; well: stepped rim with a lip; door: blades with thickness, raised rim'))
    bb, nn = pair(lamp_piece, [('held', (False,)), ('won', (True,))], 40, ambient=8)
    secs.append(section('B7  Light: the photophore lamp', [row(bb)], [row(nn)],
                        'a lens recessed in a bezelled housing, dimming with the beat while held; won-back gold gives '
                        'light 4-6'))
    sheet('Ring one: the body, before and after', 'Region 6 of archivist-inside-design.md, every A option; drawn '
          'from tools/gen_inside_blocks.py (today) and tools/inside_preview/blocks_v2.py (proposed) with real '
          'textures and models', secs, os.path.join(out, 'ring1-blocks-before-after.png'))

    # ---- ring two -------------------------------------------------------------------------------------------------
    secs = []
    bb, nn = pair(vellum_patch, [('hall floor', ())], 30)
    secs.append(section('B6  Quiet ruling', bb, nn,
                        'faint rules every 8 px, margin glyphs and inkblots as rare variants; the heavy ink dash becomes '
                        'a faded double margin rule'))
    bb, nn = pair(stair_gallery, [('spiral stair, gallery rail, rolling ladder', ())], 30)
    secs.append(section('B5  The stair and the ladder', bb, nn,
                        'walnut open-riser steps with brass nosings round a newel; a brass rolling ladder with walnut '
                        'rungs, wheels, hooked over the gallery rail (both climbable as before)'))
    bb, nn = pair(lectern_desk, [('held', (0,)), ('won (index lit)', (1,))], 32)
    secs.append(section('B4  The index stone and the copying desk', [row(bb)], [row(nn)],
                        'a carved lectern with the glyph on its slanted face; a two-block desk on legs, sloped top, '
                        'sheet, inkpot and quill'))
    sheet('Ring two: the Stacks, before and after', 'Region 6 of archivist-inside-design.md (B4, B5, B6)', secs,
          os.path.join(out, 'ring2-blocks-before-after.png'))

    # ---- ring three -----------------------------------------------------------------------------------------------
    secs = []
    bb, nn = pair(page_floor, [('page floor', ())], 30)
    secs.append(section('B6  Page floor and its gutter', bb, nn,
                        'quiet rules; the gutter a stitched seam block (two page halves, a groove, cross-stitches)'))
    feats_b, feats_n = [], []
    for fn, args in ((inkwell, [('inkwell, held', (0,)), ('charged', (1,))]),
                     (quill_rack, [('quill rack, held', (0,)), ('cleansed', (1,))]),
                     (seal, [('wax seal', (0,)), ('poured (mark lit)', (1,))])):
        bb, nn = pair(fn, args, 30)
        feats_b.append(row(bb))
        feats_n.append(row(nn))
    secs.append(section('B4  Inkwell, quill rack, wax seals', feats_b, feats_n,
                        'a stepped black-glass inkwell with a neck, brass collar and a quill in it; a rack of quills '
                        'slanted 22.5 over its lit trough; seals as pressed discs with a raised mark'))
    bb, nn = pair(leaf_ramp, [('folding leaf ramp', ())], 32)
    b2, n2 = pair(page_chain, [('hanging page chain', ())], 32)
    secs.append(section('B5  The leaf ramp and the page chain', [row(bb + b2)], [row(nn + n2)],
                        'smooth sandstone stairs become a page laid at 45 degrees with a folded edge; vanilla chain '
                        'becomes quill shafts in brass ferrules, thread loops'))
    sheet('Ring three: the Scriptorium, before and after', 'Region 6 of archivist-inside-design.md (B4, B5, B6)', secs,
          os.path.join(out, 'ring3-blocks-before-after.png'))

    # ---- the district ---------------------------------------------------------------------------------------------
    kw = dict(scale=30, ambient=10, pitch=30.0, yaw=40.0)
    tl = label(draw(district(False, False), **kw), 'today, held by the Blight')
    tr = label(draw(district(False, True), **kw), 'today, won back')
    bl = label(draw(district(True, False), **kw), 'proposed, held by the Blight')
    br = label(draw(district(True, True), **kw), 'proposed, won back (gold inlays light 5, lamps 14, battery 12)')
    body = col([row([tl, tr], 30), row([bl, br], 30)], 30)
    out_im = Image.new('RGBA', (body.width + 40, body.height + 90), BG + (255,))
    d = ImageDraw.Draw(out_im)
    d.text((20, 14), 'A ring one district corner, held vs won back', fill=INK, font=F24)
    d.text((20, 50), 'the same cells drawn with today\'s blocks (top) and the proposed ones (bottom); a dim ambient so '
                     'the blocks\' own light shows', fill=DIM, font=F13)
    out_im.alpha_composite(body, (20, 80))
    p = os.path.join(out, 'district-held-vs-won.png')
    out_im.convert('RGB').save(p)
    print(p, out_im.size)


if __name__ == '__main__':
    main()
