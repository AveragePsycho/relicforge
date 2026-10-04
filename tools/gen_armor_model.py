#!/usr/bin/env python3
"""The worn artifact armour as a real 3D model. Run from anywhere: python3 tools/gen_armor_model.py

One data description (SLOTS below: cuboids per slot, as children of the vanilla armour parts)
generates all of:
- src/main/java/com/jams/relicforge/client/armor/ArtifactArmorMesh.java, the LayerDefinition per
  slot: vanilla's HumanoidArmorModel shell (1.0 outer deformation, 0.5 for the legs slot) plus the
  extra plates, which follow the pose and the part visibility Forge copies from the original model;
- textures/models/armor/artifact_<slot>.png, 64x64 greyscale bases (the game multiplies them by the
  material colour, the dyeable-leather path), vanilla UVs in the top half, the extras' UVs packed
  into the free space;
- textures/models/armor/artifact_<slot>_overlay_<rarity>.png, the rank trim, pre-coloured with the
  rank colour (RelicItem.color(rarity)), richer for higher ranks;
- tools/preview/armor_worn.png, an offline render of the set worn (z-buffered orthographic).

The item icons (tools/gen_artifact_models.py) are the design reference: a great helm with a crest,
brow, eye slits and cheek guards; a cuirass with a keeled breastplate, sternum gem, belt and layered
pauldrons; cuisses with tassets and knee cops; sabatons with toe caps and cuffs.

Checks (asserted): every extra's UV footprint (2*(d+w) x (d+h) at texOffs) lies inside the texture,
clear of all vanilla armour UVs and of every other extra in its slot; every extra overlaps its
parent's shell or a sibling (nothing floats) and stays within ~2.5 px of the shell; no extra face is
coplanar and overlapping with any other face of the worn set (no z-fighting). Deterministic.
"""
import math, os, random, re
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
MOD = os.path.dirname(HERE)
ARMOR = f'{MOD}/src/main/resources/assets/relicforge/textures/models/armor'
JAVA = f'{MOD}/src/main/java/com/jams/relicforge/client/armor/ArtifactArmorMesh.java'
PREVIEW = f'{HERE}/preview/armor_worn.png'
TEX_W = TEX_H = 64
RARITIES = ['common', 'uncommon', 'rare', 'fabled', 'mythic']

# --- vanilla armour shell (HumanoidArmorModel.createBodyLayer) ----------------------------------

PIVOT = {'head': (0, 0, 0), 'hat': (0, 0, 0), 'body': (0, 0, 0), 'right_arm': (-5, 2, 0),
         'left_arm': (5, 2, 0), 'right_leg': (-1.9, 12, 0), 'left_leg': (1.9, 12, 0)}
# part: (texOffs, from, size, extra deformation, mirror)
VANILLA = {
    'head': ((0, 0), (-4, -8, -4), (8, 8, 8), 0.0, False),
    'hat': ((32, 0), (-4, -8, -4), (8, 8, 8), 0.5, False),
    'body': ((16, 16), (-4, 0, -2), (8, 12, 4), 0.0, False),
    'right_arm': ((40, 16), (-3, -2, -2), (4, 12, 4), 0.0, False),
    'left_arm': ((40, 16), (-1, -2, -2), (4, 12, 4), 0.0, True),
    'right_leg': ((0, 16), (-2, 0, -2), (4, 12, 4), -0.1, False),
    'left_leg': ((0, 16), (-2, 0, -2), (4, 12, 4), -0.1, True),
}
DEFORM = {'head': 1.0, 'chest': 1.0, 'legs': 0.5, 'feet': 1.0}
VISIBLE = {'head': ['head', 'hat'], 'chest': ['body', 'right_arm', 'left_arm'],
           'legs': ['body', 'right_leg', 'left_leg'], 'feet': ['right_leg', 'left_leg']}
JVAR = {'head': 'head', 'body': 'body', 'right_arm': 'rightArm', 'left_arm': 'leftArm',
        'right_leg': 'rightLeg', 'left_leg': 'leftLeg'}

# --- the extras ----------------------------------------------------------------------------------

class Cube:
    def __init__(self, name, parent, frm, size, grow=(0, 0, 0), pose=(0, 0, 0, 0, 0, 0),
                 mirror=False, note='', twin=None):
        self.name, self.parent, self.frm, self.size = name, parent, frm, size
        self.grow, self.pose, self.mirror, self.note, self.twin = grow, pose, mirror, note, twin
        self.tex = None

    def bounds(self):
        return [(self.frm[i] - self.grow[i], self.frm[i] + self.size[i] + self.grow[i]) for i in range(3)]

def sym(name, parent, frm, size, grow=(0, 0, 0), pose=(0, 0, 0, 0, 0, 0), note=''):
    """A right-side cube and its mirrored left twin (same texOffs, mirror()): part space reflected in x."""
    r = Cube('right_' + name, parent, frm, size, grow, pose, False, note)
    lp = parent.replace('right_', 'left_') if parent.startswith('right_') else parent
    l = Cube('left_' + name, lp, (-(frm[0] + size[0]), frm[1], frm[2]), size, grow,
             (-pose[0], pose[1], pose[2], pose[3], -pose[4], -pose[5]), True, note, twin=r)
    return [r, l]

SLOTS = {
    # Great helm. Shell: x, z in [-5, 5], y in [-9, 1]. The hat layer is left unpainted.
    'head': [
        Cube('crest', 'head', (-1, -11.2, -5.5), (2, 3, 11), note='crest ridge, front to back'),
        Cube('crest_comb', 'head', (-0.5, -11.7, -3.5), (1, 1, 7), note='raised comb along the crest'),
        Cube('brow', 'head', (-5, -8, -6), (10, 1, 2), (0.25, 0, 0), note='visor brow'),
        Cube('visor', 'head', (-4, -6, -5.6), (8, 6, 1), note='face plate; the gap above it is the eye slit'),
        Cube('nasal', 'head', (-0.5, -6.5, -6.1), (1, 6, 1), note='centre ridge dividing the eye slits'),
        *sym('cheek', 'head', (-5.6, -5.5, -5.25), (1, 7, 6), note='cheek guard'),
        Cube('neck_guard', 'head', (-4.5, -2.5, 4.6), (9, 4, 1), note='neck guard at the back'),
    ],
    # Cuirass. Body shell x [-5, 5], y [-1, 13], z [-3, 3]; arm shells x [-4, 2] (right), y [-3, 11].
    'chest': [
        Cube('breastplate', 'body', (-4, -0.5, -3.75), (8, 7, 1), note='breastplate'),
        Cube('keel', 'body', (-0.5, 0.5, -4.25), (1, 5, 1), note='keel down the breastplate'),
        Cube('plackart', 'body', (-3, 6, -3.6), (6, 3, 1), (-0.25, 0, 0), note='lower plate under the breastplate'),
        Cube('belt', 'body', (-5, 11.25, -3.5), (10, 2, 7), (0.4, 0, 0), note='belt round the waist'),
        *sym('pauldron', 'right_arm', (-4.75, -4, -3.5), (4, 3, 7), note='pauldron cap over the shoulder'),
        *sym('pauldron_lame', 'right_arm', (-5.5, -1.5, -3), (2, 3, 6), (0, 0, 0.25), note='second, flared pauldron plate'),
        *sym('bracer', 'right_arm', (-4, 5, -3), (6, 4, 6), (0.4, 0, 0.4), note='bracer on the forearm'),
    ],
    # Cuisses. Body shell (0.5) x [-4.5, 4.5], z [-2.5, 2.5]; leg shell (0.4) x, z [-2.4, 2.4].
    'legs': [
        *sym('tasset', 'body', (-4.25, 11.2, -3.3), (4, 5, 1), note='tasset hanging from the waist'),
        Cube('culet', 'body', (-4, 11.2, 2.3), (8, 4, 1), note='culet over the seat'),
        *sym('knee', 'right_leg', (-1.5, 4.25, -3.2), (3, 3, 1), note='knee cop'),
        *sym('knee_wing', 'right_leg', (-3, 4.75, -2.5), (1, 2, 3), note='knee cop wing on the outside'),
    ],
    # Sabatons. Leg shell (0.9) x, z [-2.9, 2.9], y [-0.9, 12.9]; boot painted from y ~7.5 down.
    'feet': [
        *sym('toe', 'right_leg', (-1.5, 9.8, -4.5), (3, 3, 2), (0.25, 0, 0), note='armoured toe cap'),
        *sym('instep', 'right_leg', (-1.25, 8.5, -3.6), (2, 2, 1), (0.25, 0, 0), note='instep plate'),
        *sym('cuff', 'right_leg', (-3.15, 7.5, -3), (5, 2, 6), (0, -0.25, 0.25), note='cuff ring at the top of the boot'),
    ],
}

# --- UV layout -----------------------------------------------------------------------------------

def footprint(tex, size):
    w, h, d = size
    return (tex[0], tex[1], 2 * (d + w), d + h)

RESERVED = [footprint(t, s) for t, _, s, _, _ in VANILLA.values()]
FREE = [(0, 32, 64, 32), (56, 16, 8, 16)]           # the bottom half, and the strip right of the arms

def overlaps(a, b):
    return a[0] < b[0] + b[2] and b[0] < a[0] + a[2] and a[1] < b[1] + b[3] and b[1] < a[1] + a[3]

def pack(cubes):
    """Shelf-pack the extras' UV boxes into the free areas (mirrored twins share their twin's box)."""
    own = [c for c in cubes if c.twin is None]
    placed = []
    for c in sorted(own, key=lambda c: (-(c.size[2] + c.size[1]), -2 * (c.size[0] + c.size[2]))):
        fw, fh = 2 * (c.size[0] + c.size[2]), c.size[2] + c.size[1]
        done = False
        for (ax, ay, aw, ah) in FREE:
            for y in range(ay, ay + ah - fh + 1):
                for x in range(ax, ax + aw - fw + 1):
                    r = (x, y, fw, fh)
                    if not any(overlaps(r, p) for p in placed) and not any(overlaps(r, q) for q in RESERVED):
                        c.tex = (x, y); placed.append(r); done = True; break
                if done: break
            if done: break
        assert done, f'no UV room for {c.name}'
    for c in cubes:
        if c.twin is not None: c.tex = c.twin.tex

def check_uv(slot, cubes):
    boxes = [(c.name, footprint(c.tex, c.size)) for c in cubes if c.twin is None]
    for n, b in boxes:
        assert b[0] >= 0 and b[1] >= 0 and b[0] + b[2] <= TEX_W and b[1] + b[3] <= TEX_H, f'{slot}/{n} off texture'
        for q in RESERVED: assert not overlaps(b, q), f'{slot}/{n} overlaps a vanilla UV box {q}'
    for i in range(len(boxes)):
        for j in range(i + 1, len(boxes)):
            assert not overlaps(boxes[i][1], boxes[j][1]), f'{slot}: {boxes[i][0]} overlaps {boxes[j][0]}'
    return len(boxes)

# --- geometry ------------------------------------------------------------------------------------

def rot(rx, ry, rz):
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx                                  # Quaternionf.rotationZYX(z, y, x)

def faces_of(bounds, tex, size, mirror):
    """Vanilla ModelPart.Cube faces: (name, origin, u edge, v edge, outward normal, texel rect)."""
    (x0, x1), (y0, y1), (z0, z1) = bounds
    u, v = tex; w, h, d = size
    dx, dy, dz = x1 - x0, y1 - y0, z1 - z0
    F = [('top', (x0, y0, z1), (dx, 0, 0), (0, 0, -dz), (0, -1, 0), (u + d, v, w, d)),
         ('bottom', (x0, y1, z1), (dx, 0, 0), (0, 0, -dz), (0, 1, 0), (u + d + w, v, w, d)),
         ('west', (x0, y0, z1), (0, 0, -dz), (0, dy, 0), (-1, 0, 0), (u, v + d, d, h)),
         ('north', (x0, y0, z0), (dx, 0, 0), (0, dy, 0), (0, 0, -1), (u + d, v + d, w, h)),
         ('east', (x1, y0, z0), (0, 0, dz), (0, dy, 0), (1, 0, 0), (u + d + w, v + d, d, h)),
         ('south', (x1, y0, z1), (-dx, 0, 0), (0, dy, 0), (0, 0, 1), (u + 2 * d + w, v + d, w, h))]
    if mirror:  # the texture mapping reflected in x: x min and max swap
        F = [(n, (x0 + x1 - o[0], o[1], o[2]), (-a[0], a[1], a[2]), (-b[0], b[1], b[2]), (-m[0], m[1], m[2]), r)
             for n, o, a, b, m, r in F]
    return F

def face_rects(tex, size):
    return {n: r for n, _, _, _, _, r in faces_of(((0, 1), (0, 1), (0, 1)), tex, size, False)}

def vanilla_bounds(part, deform):
    _, frm, size, extra, _ = VANILLA[part]
    g = deform + extra
    return [(frm[i] - g, frm[i] + size[i] + g) for i in range(3)]

# --- rank colours ----------------------------------------------------------------------------------

FORMATTING = {'BLACK': 0x000000, 'DARK_BLUE': 0x0000AA, 'DARK_GREEN': 0x00AA00, 'DARK_AQUA': 0x00AAAA,
              'DARK_RED': 0xAA0000, 'DARK_PURPLE': 0xAA00AA, 'GOLD': 0xFFAA00, 'GRAY': 0xAAAAAA,
              'DARK_GRAY': 0x555555, 'BLUE': 0x5555FF, 'GREEN': 0x55FF55, 'AQUA': 0x55FFFF, 'RED': 0xFF5555,
              'LIGHT_PURPLE': 0xFF55FF, 'YELLOW': 0xFFFF55, 'WHITE': 0xFFFFFF}

def rank_colours():
    """RelicItem.color(rarity) maps each rank to a ChatFormatting; ArtifactColors.rarity uses its colour."""
    src = open(f'{MOD}/src/main/java/com/jams/relicforge/item/RelicItem.java').read()
    out = {}
    for r in RARITIES:
        m = re.search(r'case\s+%s\s*->\s*ChatFormatting\.(\w+)' % r.upper(), src)
        c = FORMATTING[m.group(1)]
        out[r] = ((c >> 16) & 255, (c >> 8) & 255, c & 255)
    return out

# --- painting --------------------------------------------------------------------------------------

def clamp(v): return max(0, min(255, int(round(v))))

class Painter:
    def __init__(self, seed):
        self.base = Image.new('RGBA', (TEX_W, TEX_H), (0, 0, 0, 0))
        self.over = {r: Image.new('RGBA', (TEX_W, TEX_H), (0, 0, 0, 0)) for r in RARITIES}
        self.rnd = random.Random(seed)

    def grey(self, x, y, v):
        v = clamp(v); self.base.putpixel((x, y), (v, v, v, 255))

    def plate(self, rect, base=198, lines=(), rivets=False, rows=None, edge=True, ridge=None):
        """A plate: noisy fill lighter at the top, a bevel highlight on the top edge, a darker rim,
        dark gap lines (with a highlight under each), optional corner rivets and a ridge column."""
        x0, y0, w, h = rect
        for j in range(h):
            if rows and not (rows[0] <= j < rows[1]): continue
            for i in range(w):
                v = base + self.rnd.randint(-6, 6) + (14 - 28 * j / (h - 1) if h > 1 else 0)
                if edge and w > 1 and h > 1:
                    if j == 0 or (rows and j == rows[0]): v = 232
                    elif j == h - 1: v = 160
                    elif i == 0 or i == w - 1: v = 172
                if j in lines: v = 140
                elif j - 1 in lines and 0 < j < h - 1: v = 226
                if ridge is not None and i in ridge and not (j in lines): v = max(v, 228)
                self.grey(x0 + i, y0 + j, v)
        if rivets and w >= 5 and h >= 5:
            for (i, j) in ((1, 1), (w - 2, 1), (1, h - 2), (w - 2, h - 2)):
                if rows and not (rows[0] <= j < rows[1]): continue
                self.grey(x0 + i, y0 + j, 240)

    def cube(self, tex, size, faces=('top', 'bottom', 'west', 'north', 'east', 'south'), **kw):
        R = face_rects(tex, size)
        for f in faces: self.plate(R[f], **kw)

    def dark(self, rect, i, j, v=70):
        self.grey(rect[0] + i, rect[1] + j, v)

    def trim(self, rect, i, j, rank_from=0, kind='trim'):
        """Rank pixels at face-local (i, j) for every rank at or above rank_from. 'trim' is the rank
        colour shaded; 'gem' is brighter, with a highlight on Fabled and Mythic; 'glow' is the eye slit."""
        for k, r in enumerate(RARITIES):
            if k < rank_from: continue
            c = COLOURS[r]
            if kind == 'trim': f = 0.80 + 0.04 * k
            elif kind == 'gem': f = 1.0
            elif kind == 'gem_hi': f = 1.0 if k < 3 else 1.35
            elif kind == 'gem_lo': f = 0.62
            elif kind == 'glow': f = 0.55 + 0.12 * k
            else: f = 1.0
            col = tuple(clamp(c[n] * f + (255 - c[n]) * max(0, f - 1) * 0.6) for n in range(3))
            self.over[r].putpixel((rect[0] + i, rect[1] + j), col + (255,))

    def gem(self, rect, i, j, rank_from=0, big=False):
        """A stud or gem: one pixel, or 2x2 with a highlight and shadow (bigger stones from Fabled)."""
        self.trim(rect, i, j, rank_from, 'gem_hi')
        if big:
            self.trim(rect, i + 1, j, rank_from, 'gem'); self.trim(rect, i, j + 1, rank_from, 'gem')
            self.trim(rect, i + 1, j + 1, rank_from, 'gem_lo')

    def save(self, slot):
        os.makedirs(ARMOR, exist_ok=True)
        self.base.save(f'{ARMOR}/artifact_{slot}.png')
        for r in RARITIES: self.over[r].save(f'{ARMOR}/artifact_{slot}_overlay_{r}.png')

def by_name(cubes): return {c.name: c for c in cubes}

def paint_head(cubes):
    P = Painter(51); C = by_name(cubes)
    t, _, s, *_ = VANILLA['head']
    H = face_rects(t, s)
    for f in ('top', 'west', 'east', 'south'): P.plate(H[f], lines=(5,), rivets=True)
    P.plate(H['north'], base=190)
    for i in range(1, 7):                                  # the eye slit (seen between brow and visor)
        for j in (1, 2):
            P.dark(H['north'], i, j, 52 if j == 2 else 74)
            if i not in (3, 4): P.trim(H['north'], i, j, 2, 'glow')
    c = C['crest']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, faces=('west', 'east'), base=204)
    P.cube(c.tex, c.size, faces=('north', 'south'), base=200)
    P.plate(R['top'], base=226, edge=False)
    for j in range(R['top'][3]):                           # crest edging, both sides of the ridge
        P.trim(R['top'], 0, j, 0); P.trim(R['top'], 1, j, 1)
    for f in ('west', 'east'):
        for i in range(R[f][2]): P.trim(R[f], i, 0, 2)
    P.gem(R['north'], 0, 0, 3, big=True)                   # a stone on the crest's prow from Fabled
    c = C['crest_comb']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=214, edge=False)
    for j in range(R['top'][3]): P.trim(R['top'], 0, j, 0)
    for f in ('west', 'east'):
        for i in range(R[f][2]): P.trim(R[f], i, 0, 3)
    c = C['brow']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=180)
    for i in range(R['north'][2]): P.trim(R['north'], i, 0, 1)
    P.gem(R['north'], 4, 0, 0, big=False); P.gem(R['north'], 5, 0, 0)  # brow gem, as on the icon
    c = C['visor']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=196)
    for (i, j) in ((1, 4), (1, 5), (6, 4), (6, 5)):   # breaths: two grilles
        P.dark(R['north'], i, j, 104)
    for i in range(R['north'][2]): P.trim(R['north'], i, 5, 4)        # Mythic: a trimmed chin
    c = C['nasal']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=222, edge=False)
    P.trim(R['north'], 0, 5, 2)
    c = C['right_cheek']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=192, rivets=True, lines=(4,))
    for f in ('west', 'north'):
        for j in range(R[f][3]): P.trim(R[f], 0 if f == 'north' else R[f][2] - 1, j, 1)
    P.gem(R['west'], 2, 2, 3); P.gem(R['west'], 3, 5, 4)
    c = C['neck_guard']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=190, lines=(1,))
    for i in range(R['south'][2]): P.trim(R['south'], i, 3, 2)
    return P

def paint_chest(cubes):
    P = Painter(52); C = by_name(cubes)
    t, _, s, *_ = VANILLA['body']; B = face_rects(t, s)
    P.plate(B['north'], lines=(5, 9))
    P.plate(B['south'], lines=(4, 8), ridge=(3, 4), rivets=True)
    for f in ('west', 'east', 'top', 'bottom'): P.plate(B[f], lines=(5, 9) if f in ('west', 'east') else ())
    t, _, s, *_ = VANILLA['right_arm']; A = face_rects(t, s)
    for f in ('west', 'north', 'east', 'south'): P.plate(A[f], lines=(4, 8))
    P.plate(A['top'], base=210); P.plate(A['bottom'], base=170, edge=False)
    c = C['breastplate']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=202, ridge=(3, 4))
    N = R['north']
    for i in range(N[2]): P.trim(N, i, 0, 1)                           # collar trim
    for j in range(1, N[3]): P.trim(N, 0, j, 2); P.trim(N, N[2] - 1, j, 2)
    P.gem(N, 1, 1, 3); P.gem(N, 6, 1, 3)                              # Fabled studs at the shoulders
    P.gem(N, 1, 5, 4); P.gem(N, 6, 5, 4)
    c = C['keel']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=228, edge=False)
    P.gem(R['north'], 0, 2, 0); P.trim(R['north'], 0, 1, 1, 'gem_lo'); P.trim(R['north'], 0, 3, 1, 'gem_lo')
    c = C['plackart']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=192, lines=())
    for i in range(R['north'][2]): P.trim(R['north'], i, 2, 2)
    c = C['belt']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=166, edge=False)
    for f in ('north', 'south', 'west', 'east'):
        r = R[f]
        for i in range(r[2]): P.grey(r[0] + i, r[1], 190); P.grey(r[0] + i, r[1] + 1, 150)
    N = R['north']
    for (i, j) in ((4, 0), (5, 0), (4, 1), (5, 1)): P.grey(N[0] + i, N[1] + j, 232)   # buckle
    P.trim(N, 4, 0, 0, 'gem'); P.trim(N, 5, 0, 0, 'gem'); P.trim(N, 4, 1, 0); P.trim(N, 5, 1, 0, 'gem_lo')
    for i in (1, 8): P.gem(N, i, 0, 3)
    for i in (1, 3, 6, 8): P.gem(R['south'], i, 0, 4)
    c = C['right_pauldron']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=206, lines=())
    P.plate(R['top'], base=214, ridge=(1,))
    W = R['west']
    for i in range(W[2]): P.trim(W, i, W[3] - 1, 0)                   # rim of the cap
    P.gem(W, 3, 1, 1)                                                 # the stud, from Uncommon
    P.gem(W, 1, 1, 3); P.gem(W, 5, 1, 3)
    P.gem(R['top'], 1, 3, 4, big=True)                                # Mythic: a stone on top
    for i in range(R['north'][2]): P.trim(R['north'], i, R['north'][3] - 1, 2)
    for i in range(R['south'][2]): P.trim(R['south'], i, R['south'][3] - 1, 2)
    c = C['right_pauldron_lame']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=196)
    W = R['west']
    for i in range(W[2]): P.trim(W, i, W[3] - 1, 2)
    P.gem(W, 2, 1, 4); P.gem(W, 3, 1, 4)
    c = C['right_bracer']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=194, lines=(1,))
    for f in ('west', 'north', 'east', 'south'):
        r = R[f]
        for i in range(r[2]): P.trim(r, i, r[3] - 1, 1)
    P.gem(R['west'], 2, 2, 3); P.gem(R['west'], 3, 2, 3)
    return P

def paint_legs(cubes):
    P = Painter(53); C = by_name(cubes)
    t, _, s, *_ = VANILLA['body']; B = face_rects(t, s)
    for f in ('west', 'north', 'east', 'south'): P.plate(B[f], rows=(8, 12), base=176)
    P.plate(B['bottom'], base=170, edge=False)
    t, _, s, *_ = VANILLA['right_leg']; L = face_rects(t, s)
    for f in ('west', 'north', 'east', 'south'): P.plate(L[f], lines=(3, 8))
    P.plate(L['top'], base=176, edge=False)
    c = C['right_tasset']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=200, lines=(1, 3))
    N = R['north']
    for i in range(N[2]): P.trim(N, i, N[3] - 1, 1)
    P.gem(N, 1, 0, 3); P.gem(N, 2, 0, 4)
    c = C['culet']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=194, lines=(1,))
    S = R['south']
    for i in range(S[2]): P.trim(S, i, S[3] - 1, 2)
    c = C['right_knee']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=206)
    N = R['north']
    P.grey(N[0] + 1, N[1] + 1, 236)
    P.gem(N, 1, 1, 0)                                                  # the stud, every rank
    for (i, j) in ((0, 0), (2, 0), (0, 2), (2, 2)): P.trim(N, i, j, 4)  # Mythic: a ring of trim
    for (i, j) in ((1, 0), (1, 2)): P.trim(N, i, j, 3)
    c = C['right_knee_wing']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=190)
    for i in range(R['west'][2]): P.trim(R['west'], i, 1, 2)
    return P

def paint_feet(cubes):
    P = Painter(54); C = by_name(cubes)
    t, _, s, *_ = VANILLA['right_leg']; L = face_rects(t, s)
    for f in ('west', 'north', 'east', 'south'): P.plate(L[f], rows=(7, 12), lines=(10,))
    P.plate(L['bottom'], base=162, edge=False)
    c = C['right_toe']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=204, lines=(1,))
    P.plate(R['bottom'], base=160, edge=False)
    for f in ('north', 'west', 'east'):
        r = R[f]
        for i in range(r[2]): P.trim(r, i, r[3] - 1, 0)                # toe cap rim
    P.gem(R['north'], 1, 0, 3)
    P.trim(R['top'], 1, R['top'][3] - 1, 4, 'gem')
    c = C['right_instep']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=196)
    c = C['right_cuff']; R = face_rects(c.tex, c.size)
    P.cube(c.tex, c.size, base=200, edge=False)
    for f in ('west', 'north', 'east', 'south'):
        r = R[f]
        for i in range(r[2]):
            P.grey(r[0] + i, r[1], 232); P.grey(r[0] + i, r[1] + 1, 176)
            P.trim(r, i, 0, 1)
    P.gem(R['north'], 2, 1, 0)                                         # the cuff stud, every rank
    P.gem(R['west'], 1, 1, 3); P.gem(R['west'], 4, 1, 3)
    P.gem(R['north'], 0, 1, 4); P.gem(R['north'], 4, 1, 4)
    return P

PAINT = {'head': paint_head, 'chest': paint_chest, 'legs': paint_legs, 'feet': paint_feet}

# --- checks ---------------------------------------------------------------------------------------

def world_faces(slot, cube_bounds, tex, size, mirror, parent, pose=(0, 0, 0, 0, 0, 0)):
    out = []
    piv = np.array(PIVOT[parent], float)
    R = rot(*pose[3:]); off = np.array(pose[:3], float)
    for n, o, a, b, m, r in faces_of(cube_bounds, tex, size, mirror):
        O = R @ np.array(o, float) + off + piv
        out.append((n, O, R @ np.array(a, float), R @ np.array(b, float), R @ np.array(m, float)))
    return out

def all_faces():
    """Every face of the worn set at rest: (owner label, is_extra, face)."""
    F = []
    for slot, cubes in SLOTS.items():
        for part in VISIBLE[slot]:
            if part == 'hat': continue                       # left unpainted, never seen
            t, _, s, _, mir = VANILLA[part]
            for f in world_faces(slot, vanilla_bounds(part, DEFORM[slot]), t, s, mir, part):
                F.append((f'{slot}:{part}', False, f))
        for c in cubes:
            for f in world_faces(slot, c.bounds(), c.tex, c.size, c.mirror, c.parent, c.pose):
                F.append((f'{slot}:{c.name}', True, f))
    return F

def check_zfight():
    F = all_faces(); bad = []
    for i in range(len(F)):
        for j in range(i + 1, len(F)):
            la, ea, (na, oa, ua, va, ma) = F[i]; lb, eb, (nb, ob, ub, vb, mb) = F[j]
            if la == lb or not (ea or eb): continue
            if abs(abs(ma @ mb) - 1) > 1e-6 or abs(ma @ (ob - oa)) > 1e-4: continue
            ax = [k for k in range(3) if abs(ma[k]) < 0.5]
            def span(o, u, v, k): return sorted((o[k], o[k] + u[k] + v[k]))
            ov = 1.0
            for k in ax:
                a0, a1 = span(oa, ua, va, k); b0, b1 = span(ob, ub, vb, k)
                ov *= max(0.0, min(a1, b1) - max(a0, b0))
            if ov > 1e-6: bad.append(f'{la}.{na} ~ {lb}.{nb} ({ov:.2f} px²)')
    return bad

def check_attach(slot, cubes):
    """Every extra overlaps its parent's shell or a sibling extra, and stays near the shell."""
    shell = {p: vanilla_bounds(p, DEFORM[slot]) for p in PIVOT if p != 'hat'}
    def inter(a, b): return all(min(a[k][1], b[k][1]) - max(a[k][0], b[k][0]) > 0.05 for k in range(3))
    for c in cubes:
        b = c.bounds()
        sib = [d.bounds() for d in cubes if d is not c and d.parent == c.parent]
        assert inter(b, shell[c.parent]) or any(inter(b, s) for s in sib), f'{slot}/{c.name} floats'
        env = shell[c.parent]
        if c.parent == 'body':        # pieces hanging from the waist are measured against the legs too
            legs = [[(lo + PIVOT[p][k], hi + PIVOT[p][k]) for k, (lo, hi) in enumerate(shell[p])] for p in ('right_leg', 'left_leg')]
            env = [(min(env[k][0], *(l[k][0] for l in legs)), max(env[k][1], *(l[k][1] for l in legs))) for k in range(3)]
        out = max(max(env[k][0] - b[k][0], b[k][1] - env[k][1]) for k in range(3))
        assert out <= 2.75, f'{slot}/{c.name} sticks out {out} px'

# --- Java ----------------------------------------------------------------------------------------

def jf(x):
    s = ('%.4f' % x).rstrip('0')
    if s.endswith('.'): s += '0'
    if s in ('-0.0',): s = '0.0'
    return s + 'F'

def java():
    L = ['// Generated by tools/gen_armor_model.py - do not edit; change the generator and re-run it.',
         'package com.jams.relicforge.client.armor;', '',
         'import net.minecraft.client.model.HumanoidArmorModel;',
         'import net.minecraft.client.model.geom.PartPose;',
         'import net.minecraft.client.model.geom.builders.CubeDeformation;',
         'import net.minecraft.client.model.geom.builders.CubeListBuilder;',
         'import net.minecraft.client.model.geom.builders.LayerDefinition;',
         'import net.minecraft.client.model.geom.builders.MeshDefinition;',
         'import net.minecraft.client.model.geom.builders.PartDefinition;',
         'import net.minecraft.world.entity.EquipmentSlot;', '',
         '/**',
         ' * The worn artifact armour: vanilla\'s armour shell for each slot (the outer 1.0 deformation, 0.5',
         ' * for the legs slot) plus plates shaped like the item icons. The plates are children of the',
         ' * vanilla parts, so they follow the pose and part visibility copied from the original armour',
         ' * model. Vanilla UVs stay in the top half of the 64x64 texture; the plates use the free space.',
         ' * Textures: textures/models/armor/artifact_<slot>.png (greyscale, tinted by the material) and',
         ' * artifact_<slot>_overlay_<rarity>.png (the rank trim, pre-coloured).',
         ' */',
         'public final class ArtifactArmorMesh {',
         '    public static final int TEX_W = 64, TEX_H = 64;', '',
         '    private ArtifactArmorMesh() {}', '',
         '    /** The layer for one slot: head, chest, legs or feet. */',
         '    public static LayerDefinition create(EquipmentSlot slot) {',
         '        return switch (slot) {',
         '            case HEAD -> head();', '            case LEGS -> legs();', '            case FEET -> feet();',
         '            default -> chest();', '        };', '    }']
    docs = {'head': 'Great helm: crest and comb, visor brow over an eye slit, face plate with a nasal, cheek guards, neck guard.',
            'chest': 'Cuirass: keeled breastplate and lower plate, belt, two-step pauldrons and bracers.',
            'legs': 'Cuisses: tassets and a culet hanging from the waist, knee cops with wings.',
            'feet': 'Sabatons: toe caps with insteps, and a cuff ring at the top of each boot.'}
    for slot, cubes in SLOTS.items():
        L += ['', f'    /** {docs[slot]} */', f'    private static LayerDefinition {slot}() {{',
              f'        MeshDefinition mesh = HumanoidArmorModel.createBodyLayer(new CubeDeformation({jf(DEFORM[slot])}));',
              '        PartDefinition root = mesh.getRoot();']
        for p in dict.fromkeys(c.parent for c in cubes):
            L.append(f'        PartDefinition {JVAR[p]} = root.getChild("{p}");')
        for c in cubes:
            g = c.grow
            dfm = f'new CubeDeformation({jf(g[0])}, {jf(g[1])}, {jf(g[2])})' if any(g) else 'CubeDeformation.NONE'
            pose = 'PartPose.ZERO' if not any(c.pose) else 'PartPose.offsetAndRotation(' + ', '.join(jf(v) for v in c.pose) + ')'
            box = ', '.join(jf(v) for v in (*c.frm, *c.size))
            L.append(f'        {JVAR[c.parent]}.addOrReplaceChild("{c.name}", CubeListBuilder.create().texOffs({c.tex[0]}, {c.tex[1]})'
                     f'{".mirror()" if c.mirror else ""}')
            L.append(f'                .addBox({box}, {dfm}), {pose}); // {c.note}')
        L += ['        return LayerDefinition.create(mesh, TEX_W, TEX_H);', '    }']
    L += ['}', '']
    os.makedirs(os.path.dirname(JAVA), exist_ok=True)
    open(JAVA, 'w').write('\n'.join(L))

# --- preview -------------------------------------------------------------------------------------

SKIN = {'head': (198, 150, 110), 'body': (40, 150, 160), 'right_arm': (198, 150, 110), 'left_arm': (198, 150, 110),
        'right_leg': (60, 60, 150), 'left_leg': (60, 60, 150)}
PLAYER = {'head': ((-4, -8, -4), (8, 8, 8)), 'body': ((-4, 0, -2), (8, 12, 4)), 'right_arm': ((-3, -2, -2), (4, 12, 4)),
          'left_arm': ((-1, -2, -2), (4, 12, 4)), 'right_leg': ((-2, 0, -2), (4, 12, 4)), 'left_leg': ((-2, 0, -2), (4, 12, 4))}
POSE = {'right_arm': (0, 0, 0.06), 'left_arm': (0, 0, -0.06)}   # the idle arm bob, a little apart

def render(textures, tint, overlay_rank, yaw, S=7, W=200, H=290):
    img = np.zeros((H, W, 3), float); img[:] = (34, 36, 44)
    for y in range(H): img[y] = np.array((34, 36, 44)) + y * 0.05
    zb = np.full((H, W), np.inf)
    Ry = rot(0, math.radians(yaw), 0)
    light = np.array([-0.45, -0.75, -0.5]); light /= np.linalg.norm(light)
    cx, cy = W / 2, 16 + 12 * S   # origin: the neck
    def draw(faces, sampler, rect_of):
        for (n, O, U, V, M) in faces:
            O, U, V, M = Ry @ O, Ry @ U, Ry @ V, Ry @ M
            P0 = np.array([cx + O[0] * S, cy + O[1] * S]); a = U[:2] * S; b = V[:2] * S
            det = a[0] * b[1] - a[1] * b[0]
            if abs(det) < 1e-6: continue
            pts = [P0, P0 + a, P0 + b, P0 + a + b]
            xs0 = max(0, int(math.floor(min(p[0] for p in pts)))); xs1 = min(W, int(math.ceil(max(p[0] for p in pts))))
            ys0 = max(0, int(math.floor(min(p[1] for p in pts)))); ys1 = min(H, int(math.ceil(max(p[1] for p in pts))))
            if xs0 >= xs1 or ys0 >= ys1: continue
            X, Y = np.meshgrid(np.arange(xs0, xs1) + 0.5, np.arange(ys0, ys1) + 0.5)
            dx, dy = X - P0[0], Y - P0[1]
            s = (dx * b[1] - dy * b[0]) / det; t = (a[0] * dy - a[1] * dx) / det
            ok = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
            if not ok.any(): continue
            depth = O[2] + s * U[2] + t * V[2]
            col, alpha = sampler(n, s, t, rect_of(n))
            ok &= alpha
            facing = M[2] < 0
            sh = 0.55 + 0.45 * max(0.0, float(M @ light)) if facing else 0.45
            sl = (slice(ys0, ys1), slice(xs0, xs1))
            win = ok & (depth < zb[sl] - 1e-5)
            zb[sl] = np.where(win, depth, zb[sl])
            img[sl] = np.where(win[..., None], col * sh, img[sl])
    # the player
    for part, (frm, size) in PLAYER.items():
        bnd = [(frm[i], frm[i] + size[i]) for i in range(3)]
        faces = posed(part, faces_of(bnd, (0, 0), size, False))
        c = np.array(SKIN[part], float)
        draw(faces, lambda n, s, t, r, c=c: (np.broadcast_to(c, s.shape + (3,)), np.ones(s.shape, bool)), lambda n: None)
    tintv = np.array([(tint >> 16) & 255, (tint >> 8) & 255, tint & 255], float) / 255
    for slot, cubes in SLOTS.items():
        base, over = textures[slot][0], textures[slot][1][overlay_rank] if overlay_rank else None
        bA = np.asarray(base, float); oA = np.asarray(over, float) if over else None
        def sampler(n, s, t, rect, bA=bA, oA=oA):
            u = np.clip((rect[0] + np.floor(s * rect[2])).astype(int), 0, TEX_W - 1)
            v = np.clip((rect[1] + np.floor(t * rect[3])).astype(int), 0, TEX_H - 1)
            px = bA[v, u]; col = px[..., :3] * tintv; alpha = px[..., 3] >= 26
            if oA is not None:
                op = oA[v, u]; m = op[..., 3] >= 26
                col = np.where(m[..., None], op[..., :3], col); alpha = alpha | m
            return col, alpha
        for part in VISIBLE[slot]:
            if part == 'hat': continue
            t, _, s, _, mir = VANILLA[part]
            rects = {n: r for n, *_, r in faces_of(((0, 1),) * 3, t, s, mir)}
            faces = posed(part, faces_of(vanilla_bounds(part, DEFORM[slot]), t, s, mir))
            draw(faces, sampler, rects.get)
        for c in cubes:
            rects = {n: r for n, *_, r in faces_of(((0, 1),) * 3, c.tex, c.size, c.mirror)}
            fs = faces_of(c.bounds(), c.tex, c.size, c.mirror)
            R = rot(*c.pose[3:]); off = np.array(c.pose[:3], float)
            fs = [(n, R @ np.array(o, float) + off, R @ np.array(a, float), R @ np.array(b, float), R @ np.array(m, float), r)
                  for n, o, a, b, m, r in fs]
            draw(posed(c.parent, fs), sampler, rects.get)
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))

def posed(part, faces):
    pr = POSE.get(part, (0, 0, 0)); R = rot(*pr); piv = np.array(PIVOT[part], float)
    return [(n, R @ np.array(o, float) + piv, R @ np.array(a, float), R @ np.array(b, float), R @ np.array(m, float))
            for n, o, a, b, m, *_ in faces]

def preview(textures):
    views = [0, -35, 180]
    rows = [(0xD8D8D8, None), (0x6FE3E0, 'fabled')]
    tiles = [[render(textures, t, r, y) for y in views] for t, r in rows]
    w, h = tiles[0][0].size
    out = Image.new('RGB', (w * 3, h * 2))
    for j, row in enumerate(tiles):
        for i, im in enumerate(row): out.paste(im, (i * w, j * h))
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    out.save(PREVIEW)

# --- main ----------------------------------------------------------------------------------------

COLOURS = rank_colours()

def main():
    report = []
    for slot, cubes in SLOTS.items():
        pack(cubes)
        n = check_uv(slot, cubes)
        check_attach(slot, cubes)
        report.append(f'{slot}: {len(cubes)} extra cuboids, {n} UV boxes, no UV overlaps')
    bad = check_zfight()
    assert not bad, 'coplanar overlapping faces:\n  ' + '\n  '.join(bad)
    textures = {}
    for slot, cubes in SLOTS.items():
        P = PAINT[slot](cubes); P.save(slot); textures[slot] = (P.base, P.over)
    java()
    preview(textures)
    print('\n'.join(report)); print('z-fight check: no coplanar overlapping faces')

if __name__ == '__main__':
    main()
