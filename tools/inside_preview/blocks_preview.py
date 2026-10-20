#!/usr/bin/env python3
"""A sheet of the Archivist's inside blocks (tools/gen_inside_blocks.py): every texture scaled up and named, an iris
door seen face on (shut and open), and isometric pieces of district 1 as ring one's plan lays them (a door in its
bulkhead, a battery, a spawner, a Font well, a great eye's socket, a wall lamp, a put-back pad, a rift and its light
bridge), blighted and won back, each block drawn with the texture InsideChunkGenerator.state gives its fill.

Run from the repo root: python3 tools/inside_preview/blocks_preview.py <out.png> [ring3]
(ring3: only ring three's sheet, the Scriptorium's blocks)
(compiles tools/inside_preview/BlockDump.java with the plan to read the layout)
"""
import json
import math
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, '..', '..')
sys.path.insert(0, os.path.join(REPO, 'tools'))
import gen_inside_blocks as G  # noqa: E402

BLOCK_TEX = os.path.join(REPO, 'src', 'main', 'resources', 'assets', 'relicforge', 'textures', 'block')
BG = (20, 18, 16)
INK = (235, 225, 205)


def font(size):
    for p in ('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', '/usr/share/fonts/dejavu/DejaVuSans.ttf'):
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


F12, F16 = font(12), font(16)

# --- textures as shown: base with its glow over it at the beat's swell ----------------------------------------------

TEX = G.textures()
SHOWN = {}


def shown(name):
    if name in SHOWN:
        return SHOWN[name]
    if name in TEX:
        base, mask, colour, animated = TEX[name]
        im = base.copy()
        if mask is not None:
            glow = G.glow_from(mask, colour, animated)
            if animated:
                glow = glow.crop((0, 16 * 3, 16, 16 * 4))
            im = Image.alpha_composite(im, glow)
    else:
        im = Image.open(os.path.join(BLOCK_TEX, name + '.png')).convert('RGBA').crop((0, 0, 16, 16))
        if os.path.exists(os.path.join(BLOCK_TEX, name + '_glow.png')):
            g = Image.open(os.path.join(BLOCK_TEX, name + '_glow.png')).convert('RGBA').crop((0, 0, 16, 16))
            # the Blight's own overlays are greyscale, tinted by the Hive's colour (Annex)
            px = g.load()
            for y in range(16):
                for x in range(16):
                    r, gg, b, a = px[x, y]
                    px[x, y] = (r * G.ANNEX[0] // 255, gg * G.ANNEX[1] // 255, b * G.ANNEX[2] // 255, a)
            im = Image.alpha_composite(im, g)
    SHOWN[name] = im
    return im


# --- InsideChunkGenerator.state as textures (keep in step with it) -------------------------------------------------

def tex_for(fill, tag):
    """(end/top texture, side texture, axis, translucent) for a fill and tag; None for nothing drawn."""
    a = 'archivist_'
    one = {
        'TISSUE_DEEP': 'tissue_deep', 'PLATE': 'plate', 'PLATE_RIB': 'plate_rib', 'PLATE_DARK': 'plate_cap',
        'LAMP': 'lamp', 'SOCKET_RIM': 'socket_rim', 'SOCKET_LID': 'socket_lid', 'LENS': 'lens', 'LENS_RIM': 'lens_rim',
        'PUPIL': 'eye_pupil', 'WELL_RIM': 'well_rim', 'WELL_BED': 'well_bed', 'PAD': 'pad',
    }
    if fill in one:
        t = a + one[fill]
    elif fill == 'TISSUE':
        t = a + 'tissue_%d' % min(tag, 2)
    elif fill == 'CRUST':
        t = a + 'crust_edge' if tag == 1 else 'blight_chitin'
    elif fill in ('VEIN', 'MARROW', 'MARROW_CORE'):
        t = a + fill.lower() + ('_cleansed' if tag == 1 else '')
    elif fill == 'DOOR_LID':
        if tag == 2:
            return (a + 'iris_seam', a + 'iris_seam_side', 'x', False)
        t = a + 'iris_blade_%d' % tag
    elif fill == 'DOOR_RIM':
        t = a + 'iris_rim' + ('_open' if tag == 1 else '')
    elif fill == 'SOCKET_SEAM':
        return (a + 'iris_seam', a + 'iris_seam_side', 'y', False)
    elif fill == 'IRIS':
        t = a + 'eye_iris' + ('_glint' if tag == 1 else '')
    elif fill == 'BATTERY_SHELL':
        t = a + 'battery_shell_%d' % tag
    elif fill == 'BATTERY_CORE':
        t = a + 'battery_core_%d' % tag
    elif fill == 'FONT':
        t = 'font_light'
    elif fill in ('PAD_RING', 'PAD_CORE'):
        t = a + fill.lower() + ('_lit' if tag == 1 else '')
    elif fill == 'RIFT_LIP':
        t = a + ('rift_seam' if tag == 1 else 'rift_lip')
    elif fill == 'BRIDGE':
        t = a + ('light_bridge_rail' if tag == 1 else 'light_bridge')
    # ring two, the Stacks
    elif fill in ('VELLUM', 'INK'):
        t = a + fill.lower()
    elif fill == 'SHELF':
        return (a + 'shelf_top', a + 'shelf', 'y', False)
    elif fill in ('BOOKS', 'SPECIMEN'):
        return (a + 'shelf_top', a + '%s_%d' % (fill.lower(), tag & 3), 'y', False)
    elif fill == 'DESK':
        return (a + 'desk', a + 'desk_side', 'y', False)
    elif fill == 'INDEX':
        t = a + 'index' + ('_lit' if tag == 1 else '')
    elif fill == 'RAIL':
        # drawn from its model's boxes (it's a balustrade, not a cube); never hides what's beside it
        return (a + 'rail' + ('_cleansed' if tag == 1 else ''), None, 'model', True)
    # ring three, the Scriptorium (its chains are vanilla chain, not drawn here)
    elif fill == 'QUILL':
        if tag == 1:
            return (a + 'nib_top', a + 'nib', 'y', False)
        return (a + 'quill_end', a + 'quill', 'x' if tag == 2 else 'y', False)
    elif fill == 'WAX':
        t = a + 'wax' + ('_lit' if tag == 1 else '')
    else:
        return None  # BARRIER, HOLLOW
    trans = t in G.TRANSLUCENT or t == 'font_light'
    return (t, t, None, trans)


# --- the layout, from the plan --------------------------------------------------------------------------------------

_CLASSES = None


def dump(box, view):
    global _CLASSES
    if _CLASSES is None:
        _CLASSES = tempfile.mkdtemp()
        src = os.path.join(REPO, 'src', 'main', 'java', 'com', 'jams', 'relicforge', 'core', 'archivist', 'inside')
        subprocess.check_call(['javac', '--release', '17', '-nowarn', '-d', _CLASSES,
                               os.path.join(src, 'InsidePlan.java'), os.path.join(src, 'RingPlan.java'),
                               os.path.join(src, 'InsideRules.java'), os.path.join(src, 'Bands.java'),
                               os.path.join(src, 'StacksPlan.java'), os.path.join(HERE, 'BlockDump.java'),
                               os.path.join(src, 'ScriptoriumPlan.java'), os.path.join(HERE, 'StacksDump.java'),
                               os.path.join(HERE, 'ScriptoriumDump.java')],
                              stderr=subprocess.DEVNULL)
    out = os.path.join(_CLASSES, 'dump.txt')
    x0, x1, z0, z1, y0, y1 = box
    # ring two (z round Bands.TWO_Z) goes through StacksDump, ring three (round THREE_Z) ScriptoriumDump; both can show
    # their ring won back
    main_class = ('com.jams.relicforge.core.archivist.inside.ScriptoriumDump' if z0 > 1536 else
                  'com.jams.relicforge.core.archivist.inside.StacksDump' if z0 > 512 else 'BlockDump')
    subprocess.check_call(['java', '-cp', _CLASSES, main_class, str(x0), str(x1), str(z0), str(z1), str(y0), str(y1),
                           view, out], stderr=subprocess.DEVNULL)
    blocks = {}
    with open(out) as f:
        for line in f:
            x, y, z, fill, tag = line.split()
            t = tex_for(fill, int(tag))
            if t:
                blocks[(int(x), int(y), int(z))] = t
    return blocks


# --- isometric: viewer toward (-x, +y, +z); faces seen: west (-x), up, south (+z) ----------------------------------

S = 14.0
R = (1 / math.sqrt(2), 0, 1 / math.sqrt(2))
U = (1 / math.sqrt(6), 2 / math.sqrt(6), -1 / math.sqrt(6))


def proj(p):
    return (S * (p[0] * R[0] + p[2] * R[2]), -S * (p[0] * U[0] + p[1] * U[1] + p[2] * U[2]))


# face: (corner, u edge, v edge, shade, neighbour offset)
FACE = {
    'up': ((0, 1, 0), (1, 0, 0), (0, 0, 1), 1.0, (0, 1, 0)),
    'west': ((0, 1, 0), (0, 0, 1), (0, -1, 0), 0.78, (-1, 0, 0)),
    'south': ((0, 1, 1), (1, 0, 0), (0, -1, 0), 0.6, (0, 0, 1)),
}
_SPRITES = {}


def box_face(face, frm, to):
    """A model box's face as (corner, u edge, v edge, uv rect) in block units, the uv as Minecraft derives it."""
    (x0, y0, z0), (x1, y1, z1) = [c / 16 for c in frm], [c / 16 for c in to]
    if face == 'up':
        return (x0, y1, z0), (x1 - x0, 0, 0), (0, 0, z1 - z0), (x0, z0, x1, z1)
    if face == 'west':
        return (x0, y1, z0), (0, 0, z1 - z0), (0, y0 - y1, 0), (z0, 1 - y1, z1, 1 - y0)
    return (x0, y1, z1), (x1 - x0, 0, 0), (0, y0 - y1, 0), (x0, 1 - y1, x1, 1 - y0)


def sprite(texname, face, rot, box=None):
    key = (texname, face, rot, box)
    if key in _SPRITES:
        return _SPRITES[key]
    tex = shown(texname)
    if rot:
        tex = tex.transpose(Image.Transpose.ROTATE_90)
    tp = tex.load()
    o, eu, ev, k, _ = FACE[face]
    uv = (0, 0, 1, 1)
    if box is not None:
        o, eu, ev, uv = box_face(face, *box)
    p0 = proj(o)
    pu = proj((o[0] + eu[0], o[1] + eu[1], o[2] + eu[2]))
    pv = proj((o[0] + ev[0], o[1] + ev[1], o[2] + ev[2]))
    du = (pu[0] - p0[0], pu[1] - p0[1])
    dv = (pv[0] - p0[0], pv[1] - p0[1])
    xs = [p0[0], pu[0], pv[0], pu[0] + dv[0]]
    ys = [p0[1], pu[1], pv[1], pu[1] + dv[1]]
    bx, by = math.floor(min(xs)), math.floor(min(ys))
    w, h = math.ceil(max(xs)) - bx + 1, math.ceil(max(ys)) - by + 1
    det = du[0] * dv[1] - du[1] * dv[0]
    im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    ip = im.load()
    for j in range(h):
        for i in range(w):
            qx, qy = bx + i + 0.5 - p0[0], by + j + 0.5 - p0[1]
            u = (qx * dv[1] - qy * dv[0]) / det
            v = (du[0] * qy - du[1] * qx) / det
            if -0.02 <= u < 1.02 and -0.02 <= v < 1.02:
                tu, tv = uv[0] + (uv[2] - uv[0]) * u, uv[1] + (uv[3] - uv[1]) * v
                r, g, b, a = tp[min(15, max(0, int(tu * 16))), min(15, max(0, int(tv * 16)))]
                ip[i, j] = (int(r * k), int(g * k), int(b * k), a)
    _SPRITES[key] = (im, bx, by)
    return _SPRITES[key]


MODELS = os.path.join(REPO, 'src', 'main', 'resources', 'assets', 'relicforge', 'models', 'block')
_BOXES = {}


def model_boxes(name):
    """A model's boxes as (from, to, texture name), far ones first, its glow layers left out (shown() lays the glow
    over its base texture already)."""
    if name not in _BOXES:
        with open(os.path.join(MODELS, name + '.json')) as f:
            m = json.load(f)
        texs = {k: v.split('/')[-1] for k, v in m['textures'].items()}
        out = []
        for el in m['elements']:
            key = next(iter(el['faces'].values()))['texture'][1:]
            if key.endswith('_glow'):
                continue
            out.append((el['from'], el['to'], texs[key]))
        out.sort(key=lambda b: (-(b[0][0] + b[1][0]) + (b[0][1] + b[1][1]) + (b[0][2] + b[1][2])))
        _BOXES[name] = out
    return _BOXES[name]


def iso(blocks, title):
    if not blocks:
        return None
    pts = [proj(c) for c in blocks]
    minx = min(p[0] for p in pts) - S * 2
    maxx = max(p[0] for p in pts) + S * 2
    miny = min(p[1] for p in pts) - S * 2.5
    maxy = max(p[1] for p in pts) + S * 1.5
    W, H = int(maxx - minx), int(maxy - miny) + 22
    im = Image.new('RGBA', (W, H), BG + (255,))
    order = sorted(blocks, key=lambda c: (-c[0] + c[1] + c[2], c[1]))
    for c in order:
        end, side, axis, trans = blocks[c]
        base = proj(c)
        if axis == 'model':
            for (frm, to, t) in model_boxes(end):
                for face in FACE:
                    sp, bx, by = sprite(t, face, False, (tuple(frm), tuple(to)))
                    im.alpha_composite(sp, (int(round(base[0] + bx - minx)), int(round(base[1] + by - miny)) + 22))
            continue
        for face, (_, _, _, _, off) in FACE.items():
            nb = blocks.get((c[0] + off[0], c[1] + off[1], c[2] + off[2]))
            if nb is not None and (not nb[3] or nb[0] == end):
                continue
            if axis is None:
                t, rot = end, False
            elif axis == 'y':
                t, rot = (end, False) if face == 'up' else (side, False)
            else:  # axis x: the lit face looks west, the line runs along x on the others
                t, rot = (end, False) if face == 'west' else (side, True)
            sp, bx, by = sprite(t, face, rot)
            pos = (int(round(base[0] + bx - minx)), int(round(base[1] + by - miny)) + 22)
            im.alpha_composite(sp, pos)
    d = ImageDraw.Draw(im)
    d.text((6, 4), title, fill=INK, font=F12)
    return im


# --- an iris door face on: the first block met looking +x from the district's side ---------------------------------

def elevation(blocks, title, px=12):
    zs = sorted({c[2] for c in blocks})
    ys = sorted({c[1] for c in blocks})
    W, H = len(zs) * px, len(ys) * px + 22
    im = Image.new('RGBA', (W, H), BG + (255,))
    for c in sorted(blocks, key=lambda c: -c[0]):
        end, side, axis, trans = blocks[c]
        t = end
        tile = shown(t).resize((px, px), Image.NEAREST)
        x = (c[2] - zs[0]) * px
        y = (ys[-1] - c[1]) * px + 22
        im.alpha_composite(tile, (x, y))
    d = ImageDraw.Draw(im)
    d.text((6, 4), title, fill=INK, font=F12)
    return im


# --- the sheet ------------------------------------------------------------------------------------------------------

STACKS_TEX = ('vellum', 'ink', 'shelf', 'books', 'specimen', 'rail', 'index', 'desk')
SCRIPTORIUM_TEX = ('quill', 'nib', 'wax')


def stacks_tex(name):
    return name.replace('archivist_', '').split('_')[0] in STACKS_TEX


def scriptorium_tex(name):
    return name.replace('archivist_', '').split('_')[0] in SCRIPTORIUM_TEX


def texture_grid(width, names=None, title='textures (x4, glow at the beat\'s swell)'):
    names = names if names is not None else [n for n in TEX if not stacks_tex(n) and not scriptorium_tex(n)]
    cell_w, cell_h, sc = 116, 96, 4
    cols = max(1, width // cell_w)
    rows = (len(names) + cols - 1) // cols
    im = Image.new('RGBA', (width, rows * cell_h + 30), BG + (255,))
    d = ImageDraw.Draw(im)
    d.text((8, 6), title, fill=INK, font=F16)
    for i, n in enumerate(names):
        x, y = (i % cols) * cell_w + 26, (i // cols) * cell_h + 30
        # a checker under see-through ones
        for cy in range(8):
            for cx in range(8):
                d.rectangle([x + cx * 8, y + cy * 8, x + cx * 8 + 7, y + cy * 8 + 7],
                            fill=(60, 56, 52) if (cx + cy) % 2 else (36, 34, 32))
        im.alpha_composite(shown(n).resize((64, 64), Image.NEAREST), (x, y))
        label = n.replace('archivist_', '')
        tw = d.textlength(label, font=F12)
        d.text((x + 32 - tw / 2, y + 68), label, fill=INK, font=F12)
    return im


def rift_piece(won):
    """Not in the plan yet: a rift across the floor, its lips, and the bridge over it while a battery is lit."""
    b = {}
    for x in range(0, 12):
        for z in range(0, 10):
            if 4 <= x <= 7:
                if x in (4, 7):
                    for y in range(-4, 1):
                        b[(x, y, z)] = tex_for('RIFT_LIP', 1 if y == 0 else 0)
                continue
            b[(x, 0, z)] = tex_for('TISSUE', (x * 7 + z * 3) % 3 if (x + z) % 4 else 0)
            b[(x, -1, z)] = tex_for('TISSUE_DEEP', 0)
    if won:
        for x in range(4, 8):
            for z in range(3, 7):
                if 4 < x < 7:
                    b[(x, 0, z)] = tex_for('BRIDGE', 1 if z in (3, 6) else 0)
    return b


def compose(rows, gap=10):
    W = max(sum(i.width for i in r) + gap * (len(r) + 1) for r in rows)
    H = sum(max(i.height for i in r) + gap for r in rows) + gap
    out = Image.new('RGBA', (W, H), BG + (255,))
    y = gap
    for r in rows:
        x = gap
        for i in r:
            out.alpha_composite(i, (x, y))
            x += i.width + gap
        y += max(i.height for i in r) + gap
    return out


def zoomed(im, k, title):
    """An iso piece scaled up k times (texels stay square), its title written after."""
    im = im.resize((im.width * k, im.height * k), Image.NEAREST)
    ImageDraw.Draw(im).rectangle([0, 0, im.width, 22 * k], fill=BG + (255,))
    ImageDraw.Draw(im).text((6, 4), title, fill=INK, font=F12)
    return im


def stacks_section(width):
    """Ring two, the Stacks: its textures, and pieces of a hall as StacksPlan lays them (ring two's band is round z
    1024, Bands.TWO_Z; district 0 starts at x 60), held by the Blight and won back."""
    F, Z = 64, 1024
    hall = (242, 263, Z - 28, Z - 1, F - 1, F + 13)        # district 0, l 182-202: the index stone, a shelf row, a desk
    gallery = (80, 105, Z - 36, Z - 11, F - 1, F + 27)      # l 20-44: the stair up, the first gallery, its rail, upper rows
    wall = (66, 92, Z - 51, Z - 40, F - 1, F + 49)          # l 6-31: the shelving wall, a margin at each level
    close = [('gallery rail', (84, 93, Z - 21, Z - 15, F + 12, F + 15)),
             ('index stone', (243, 248, Z - 24, Z - 18, F, F + 3)),
             ('copying desk', (252, 261, Z - 15, Z - 5, F, F + 5)),
             ('a shelf row\'s end', (252, 254, Z - 27, Z - 15, F, F + 13))]
    rows = []
    for view, label in (('fresh', 'held by the Blight'), ('won', 'won back')):
        rows.append([iso(dump(hall, view), 'Stacks hall floor (index stone, shelf row, copying desk), ' + label),
                     iso(dump(gallery, view), 'first gallery and its rail, ' + label)])
        rows.append([zoomed(iso(dump(box, view), ''), 3 if name != 'a shelf row\'s end' else 2, '%s, %s' % (name, label))
                     for name, box in close])
    rows.append([iso(dump(wall, 'fresh'), 'shelving wall with its margins')])
    body = compose(rows)
    head = Image.new('RGBA', (max(width, body.width), 36), BG + (255,))
    ImageDraw.Draw(head).text((10, 8), 'Ring two, the Stacks: vellum and ink, walnut, books, specimens, gallery rails, '
                                       'the index stone, the copying desk', fill=INK, font=F16)
    grid = texture_grid(max(width, body.width), [n for n in TEX if stacks_tex(n)], 'Stacks textures (x4, glow shown)')
    return compose([[head], [grid], [body]], gap=0)


def scriptorium_section(width=0):
    """Ring three, the Scriptorium: its new blocks' textures, and pieces of district 0 as ScriptoriumPlan lays them
    (ring three's band is round z 2048, Bands.THREE_Z; district 0 starts at x 40), held by the Blight and won back."""
    F, Z, X = 64, 2048, 40
    seal = (X + 58, X + 67, Z - 20, Z - 11, F, F + 3)         # the district's seal, l 62 zl -16
    inkwell = (X + 24, X + 33, Z - 20, Z - 11, F, F + 7)      # an inkwell and its nib, l 28 zl -16
    rack = (X + 54, X + 63, Z + 12, Z + 21, F, F + 9)         # a quill rack, l 58 zl 16
    gap = (X + 34, X + 44, Z - 26, Z + 26, F, F + 1)          # the gap after the first page, its quill shafts
    rows = []
    for view, label in (('fresh', 'held by the Blight'), ('won', 'won back (sealed, charged, cleansed)')):
        rows.append([zoomed(iso(dump(box, view), ''), 3, '%s, %s' % (name, label))
                     for name, box in (('seal', seal), ('inkwell and nib', inkwell), ('quill rack', rack))])
    shafts = {c: t for c, t in dump(gap, 'fresh').items() if t[0] == 'archivist_quill_end'}
    laid = {c: ('archivist_quill_end', 'archivist_quill', 'x', False) for c in shafts}
    rows.append([zoomed(iso(shafts, ''), 2, 'gap bridge shafts as the plan tags them now (0: standing)'),
                 zoomed(iso(laid, ''), 2, 'the same laid along the walk (tag 2: axis x)')])
    rows.append([elevation(dump((X + 1, X + 3, Z - 12, Z + 12, F + 1, F + 22), 'fresh'),
                           'bulkhead folio door face on, its wax seal pressed', 16)])
    body = compose(rows)
    W = max(width, body.width)
    head = Image.new('RGBA', (W, 36), BG + (255,))
    ImageDraw.Draw(head).text((10, 8), 'Ring three, the Scriptorium: quill shafts, steel nibs, sealing wax (pressed, and '
                                       'poured with its mark lit); its chains stay vanilla', fill=INK, font=F16)
    grid = texture_grid(W, [n for n in TEX if scriptorium_tex(n)], 'Scriptorium textures (x4, glow shown)')
    return compose([[head], [grid], [body]], gap=0)


def main(out):
    if len(sys.argv) > 2 and sys.argv[2] == 'ring3':
        scriptorium_section().convert('RGB').save(out)
        print(out)
        return
    # district 0 starts at r 100 (RingPlan.start(0)); local {along, z} below
    door = (96, 107, -13, 14, 63, 106)
    vign = [
        ('door in its bulkhead', door),
        ('battery', (175, 186, -56, -44, 63, 74)),
        ('spawner', (214, 227, 42, 55, 63, 70)),
        ('Font well', (142, 155, 28, 41, 62, 67)),
        ('great eye socket', (256, 285, -14, 15, 54, 66)),
        ('wall and lamp', (136, 152, -102, -90, 63, 113)),
        ('put-back pad', (116, 129, 66, 79, 63, 66)),
    ]
    rows = []
    face = []
    for view, name in (('fresh', 'iris door face on, shut (the Blight\'s seam lit blue)'),
                       ('won', 'open (rim lit gold)')):
        blk = dump((97, 103, -10, 11, 63, 80), view)
        face.append(elevation(blk, name, 16))
    rows.append(face)
    for view, label in (('fresh', 'held by the Blight'), ('won', 'won back')):
        row = []
        for name, box in vign:
            if view == 'won' and name == 'door in its bulkhead':
                pass
            row.append(iso(dump(box, view), '%s, %s' % (name, label)))
        row.append(iso(rift_piece(view == 'won'), 'rift (not in the plan yet)' + (', bridged' if view == 'won' else '')))
        # two rows of iso pieces per view (they're wide)
        rows.append(row[:4])
        rows.append(row[4:])
    body = compose(rows)
    grid = texture_grid(body.width)
    stacks = stacks_section(body.width)
    sheet = compose([[grid], [body], [stacks]], gap=0)
    head = Image.new('RGBA', (sheet.width, 40), BG + (255,))
    ImageDraw.Draw(head).text((10, 10), 'Archivist inside blocks v2: ring one\'s body (tissue, gold plate, the Blight\'s blue, '
                                        'the body\'s gold) and ring two, the Stacks', fill=INK, font=F16)
    compose([[head], [sheet]], gap=0).convert('RGB').save(out)
    print(out)


if __name__ == '__main__':
    main(sys.argv[1])
