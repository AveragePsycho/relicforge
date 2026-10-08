"""The machinery behind tools/gen_armor_model.py: the vanilla armour shell, cuboids and their UV packing,
the geometry checks, a material painter, the Java writer and an offline renderer for previews.
The designs themselves (one style per armour class) live in gen_armor_model.py.
"""
import math, os, random, re
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
MOD = os.path.dirname(HERE)
ARMOR = f'{MOD}/src/main/resources/assets/relicforge/textures/models/armor'
JAVA = f'{MOD}/src/main/java/com/jams/relicforge/client/armor/ArtifactArmorMesh.java'
RARITIES = ['common', 'uncommon', 'rare', 'fabled', 'mythic']
SLOTS = ['head', 'chest', 'legs', 'feet']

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
SHELL_PART = {'head': 'head', 'body': 'body', 'arm': 'right_arm', 'leg': 'right_leg'}

# --- the extras ----------------------------------------------------------------------------------

class Cube:
    def __init__(self, name, parent, frm, size, grow=(0, 0, 0), mat='plate', note='', mirror=False, twin=None):
        assert all(float(s).is_integer() and s > 0 for s in size), f'{name}: cube sizes must be whole pixels'
        self.name, self.parent, self.frm, self.size = name, parent, frm, tuple(int(s) for s in size)
        self.grow, self.mat, self.note, self.mirror, self.twin = grow, mat, note, mirror, twin
        self.pose = (0, 0, 0, 0, 0, 0)
        self.tex = None

    def bounds(self):
        return [(self.frm[i] - self.grow[i], self.frm[i] + self.size[i] + self.grow[i]) for i in range(3)]

def sym(name, parent, frm, size, grow=(0, 0, 0), mat='plate', note=''):
    """A right-side cube and its mirrored left twin (same texOffs, mirror()): part space reflected in x."""
    r = Cube('right_' + name, parent, frm, size, grow, mat, note)
    lp = parent.replace('right_', 'left_') if parent.startswith('right_') else parent
    l = Cube('left_' + name, lp, (-(frm[0] + size[0]), frm[1], frm[2]), size, grow, mat, note, True, twin=r)
    return [r, l]

# --- UV layout -----------------------------------------------------------------------------------

def footprint(tex, size):
    w, h, d = size
    return (tex[0], tex[1], 2 * (d + w), d + h)

RESERVED = [footprint(t, s) for t, _, s, _, _ in VANILLA.values()]

def overlaps(a, b):
    return a[0] < b[0] + b[2] and b[0] < a[0] + a[2] and a[1] < b[1] + b[3] and b[1] < a[1] + a[3]

def pack(cubes, tw, th):
    """Shelf-pack the extras' UV boxes round the vanilla ones (mirrored twins share their twin's box)."""
    own = [c for c in cubes if c.twin is None]
    placed = list(RESERVED)
    for c in sorted(own, key=lambda c: (-(c.size[2] + c.size[1]), -2 * (c.size[0] + c.size[2]))):
        fw, fh = 2 * (c.size[0] + c.size[2]), c.size[2] + c.size[1]
        spot = next(((x, y) for y in range(th - fh + 1) for x in range(tw - fw + 1)
                     if not any(overlaps((x, y, fw, fh), p) for p in placed)), None)
        assert spot, f'no UV room for {c.name}'
        c.tex = spot; placed.append((*spot, fw, fh))
    for c in cubes:
        if c.twin is not None: c.tex = c.twin.tex

def check_uv(label, cubes, tw, th):
    boxes = [(c.name, footprint(c.tex, c.size)) for c in cubes if c.twin is None]
    for n, b in boxes:
        assert b[0] >= 0 and b[1] >= 0 and b[0] + b[2] <= tw and b[1] + b[3] <= th, f'{label}/{n} off texture'
        for q in RESERVED: assert not overlaps(b, q), f'{label}/{n} overlaps a vanilla UV box {q}'
    for i in range(len(boxes)):
        for j in range(i + 1, len(boxes)):
            assert not overlaps(boxes[i][1], boxes[j][1]), f'{label}: {boxes[i][0]} overlaps {boxes[j][0]}'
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

def world_faces(cube_bounds, tex, size, mirror, parent):
    piv = np.array(PIVOT[parent], float)
    return [(n, np.array(o, float) + piv, np.array(a, float), np.array(b, float), np.array(m, float))
            for n, o, a, b, m, r in faces_of(cube_bounds, tex, size, mirror)]

def all_faces(slots):
    """Every face of a worn set at rest: (owner label, is_extra, face)."""
    F = []
    for slot, cubes in slots.items():
        for part in VISIBLE[slot]:
            if part == 'hat': continue                       # left unpainted, never seen
            t, _, s, _, mir = VANILLA[part]
            for f in world_faces(vanilla_bounds(part, DEFORM[slot]), t, s, mir, part):
                F.append((f'{slot}:{part}', False, f))
        for c in cubes:
            for f in world_faces(c.bounds(), c.tex, c.size, c.mirror, c.parent):
                F.append((f'{slot}:{c.name}', True, f))
    return F

def check_zfight(slots):
    """Extra faces coplanar with, and overlapping, any other face of the set (they would flicker)."""
    F = all_faces(slots); bad = []
    for i in range(len(F)):
        for j in range(i + 1, len(F)):
            la, ea, (na, oa, ua, va, ma) = F[i]; lb, eb, (nb, ob, ub, vb, mb) = F[j]
            if la == lb or not (ea or eb): continue
            if abs(abs(ma @ mb) - 1) > 1e-6 or abs(ma @ (ob - oa)) > 1e-4: continue
            ov = 1.0
            for k in [k for k in range(3) if abs(ma[k]) < 0.5]:
                a0, a1 = sorted((oa[k], oa[k] + ua[k] + va[k])); b0, b1 = sorted((ob[k], ob[k] + ub[k] + vb[k]))
                ov *= max(0.0, min(a1, b1) - max(a0, b0))
            if ov > 1e-6: bad.append(f'{la}.{na} ~ {lb}.{nb} ({ov:.2f} px²)')
    return bad

def check_attach(label, slot, cubes, reach=2.75):
    """Every extra overlaps its parent's shell or a sibling extra (nothing floats), and stays near the shell."""
    shell = {p: vanilla_bounds(p, DEFORM[slot]) for p in PIVOT if p != 'hat'}
    def inter(a, b): return all(min(a[k][1], b[k][1]) - max(a[k][0], b[k][0]) > 0.05 for k in range(3))
    for c in cubes:
        b = c.bounds()
        sib = [d.bounds() for d in cubes if d is not c and d.parent == c.parent]
        assert inter(b, shell[c.parent]) or any(inter(b, s) for s in sib), f'{label}/{c.name} floats'
        env = shell[c.parent]
        if c.parent == 'body':        # pieces hanging from the waist are measured against the legs too
            legs = [[(lo + PIVOT[p][k], hi + PIVOT[p][k]) for k, (lo, hi) in enumerate(shell[p])] for p in ('right_leg', 'left_leg')]
            env = [(min(env[k][0], *(l[k][0] for l in legs)), max(env[k][1], *(l[k][1] for l in legs))) for k in range(3)]
        out = max(max(env[k][0] - b[k][0], b[k][1] - env[k][1]) for k in range(3))
        assert out <= reach + 1e-9, f'{label}/{c.name} sticks out {out:.2f} px'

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

COLOURS = rank_colours()

def clamp(v): return max(0, min(255, int(round(v))))

# --- the rank glow ---------------------------------------------------------------------------------
# The rank trim is an inlay: a muted, darkened line of the rank's colour on the overlay, the same at
# every rank. What grows with the rank is its glow, a separate full-bright texture drawn additively over
# the worn armour (client.armor.ArtifactArmorGlowLayer) and baked into the item models' lit layer:
# Common none, then brighter each rank, Fabled and Mythic with a halo bleeding onto the plate round the
# trim (Mythic also breathes, in game). Gems and visor slits burn brighter than plain trim.
GLOW = [0.0, 0.2, 0.36, 0.56, 0.78]
HALO = [0.0, 0.0, 0.0, 0.12, 0.2]
GLOW_KIND = {'trim': 1.0, 'gem': 1.15, 'gem_hi': 1.3, 'gem_lo': 0.75, 'glow': 1.3, 'dim': 0.45}
INLAY_KIND = {'trim': 0.5, 'gem': 0.62, 'gem_hi': 0.74, 'gem_lo': 0.4, 'glow': 0.42, 'dim': 0.36}

def inlay(rgb, f):
    """The trim's own colour: the rank's colour darkened to f and a quarter of the way to grey."""
    c = shade(rgb, f); g = sum(c) / 3
    return tuple(clamp(v * 0.75 + g * 0.25) for v in c)

def glow_add(rgb, amount):
    """The rank's colour at a glow amount; past 0.9 the core runs hot, toward white."""
    hot = max(0.0, amount - 0.9) * 1.6
    return tuple(clamp(v * amount + (255 - v) * hot) for v in rgb)

def shade(rgb, f):
    """A colour darkened (f < 1) or lightened toward white (f > 1)."""
    return tuple(clamp(c * f + (255 - c) * max(0.0, f - 1) * 0.6) for c in rgb)

# --- painting --------------------------------------------------------------------------------------
# Every material is a function (painter, i, j, w, h, face, opts) -> a grey (tinted by the armour's
# material in game), None (left transparent), or an (r, g, b) colour, which goes in every rank's
# overlay so it stays its own colour (leather straps, brass buckles, fur).

STRAP = (96, 62, 38)
BRASS = (214, 170, 74)
STEEL = (178, 182, 190)
FUR = (176, 160, 138)

def m_plate(P, i, j, w, h, f, o):
    base = o.get('base', 196)
    v = base + P.noise(4) + (12 - 24 * j / (h - 1) if h > 1 else 0)
    if o.get('bevel', True) and w > 1 and h > 1:
        if j == 0: v = base + 38
        elif j == h - 1: v = base - 44
        elif i == 0 or i == w - 1: v = base - 18
        elif j == 1: v = base + 20
    if f in ('top',): v = base + 26 + P.noise(3)
    if f in ('bottom',): v = base - 50
    return v

def m_scale(P, i, j, w, h, f, o):
    """Rows of overlapping scales, four pixels square, each row offset by half a scale: a rounded crown lit
    from the left, dark corners where the row behind shows, a shadowed lower rim."""
    if f in ('top', 'bottom'): return m_plate(P, i, j, w, h, f, o)
    base = o.get('base', 186)
    r = j // 4; c = (i + 2 * (r % 2)) % 4
    v = base + ((-40, 24, 30, -40), (8, 28, 20, -12), (0, 14, 6, -22), (-44, -26, -32, -54))[j % 4][c]
    return v + P.noise(2) + (8 - 16 * j / max(1, h - 1))

def m_mail(P, i, j, w, h, f, o):
    """Interlocked rings, four pixels apart and three rows tall, each row offset by half a ring: a lit
    diamond round a dark eye, dark links between; a soft shadow toward the hem."""
    base = o.get('base', 176)
    r = j // 3; c = (i + 2 * (r % 2)) % 4
    v = base + ((-10, 24, -10, -24), (24, -40, 24, -24), (-14, 10, -14, -34))[j % 3][c]
    return v + P.noise(2) + (6 - 12 * j / max(1, h - 1)) - (14 if j == h - 1 and h > 2 else 0)

def m_cloth(P, i, j, w, h, f, o):
    """Woven cloth: a faint diagonal twill, soft vertical folds and a darker hem."""
    base = o.get('base', 186)
    fold = (8, 12, 8, 0, -10, -6)[i % 6] if o.get('folds', True) and f not in ('top', 'bottom') else 0
    v = base + (-6 if (i + j) % 3 == 0 else 2) + fold + P.noise(2)
    if o.get('hem', True) and j == h - 1 and h > 2 and f not in ('top', 'bottom'): v -= 26
    if f == 'bottom': v -= 30
    return v

def m_hide(P, i, j, w, h, f, o):
    """Leather: broad grain and creases, darker worn edges, a stitched seam one pixel in."""
    base = o.get('base', 176)
    v = base + (10 if ((i // 2) + (j // 3)) % 3 == 0 else 0) - (20 if (i * 3 + j * 5) % 13 == 0 else 0) + P.noise(4)
    edge = w > 2 and h > 2 and (i in (0, w - 1) or j in (0, h - 1))
    if edge: v -= 26
    elif o.get('stitch') and w > 4 and h > 4 and (i in (1, w - 2) or j in (1, h - 2)) and (i + j) % 2 == 0: v += 30
    if f == 'bottom': v -= 26
    return v

def m_quilt(P, i, j, w, h, f, o):
    """Quilted padding: diamond stitching over a soft fill."""
    base = o.get('base', 186)
    return base - (22 if (i + j) % 4 == 0 or (i - j) % 4 == 0 else 0) + P.noise(3) - (20 if j == h - 1 and h > 2 else 0)

def m_fur(P, i, j, w, h, f, o):
    """Fur, its own colour: strands of light and shadow, a ragged lower edge."""
    if f not in ('top', 'bottom') and j == h - 1 and (i * 7) % 3 == 0: return None
    k = 0.82 + 0.18 * ((i * 5 + j * 3) % 4) / 3 + P.noise(4) / 100 - (0.15 if f == 'bottom' else 0)
    return shade(o.get('col', FUR), k)

def m_strap(P, i, j, w, h, f, o):
    """A leather strap or belt, its own brown: lit top edge, stitched along its length."""
    col = o.get('col', STRAP)
    k = 1.0 + (0.18 if j == 0 and h > 1 else 0) - (0.22 if j == h - 1 and h > 2 else 0) + P.noise(4) / 100
    if h >= 3 and 0 < j < h - 1 and (i % 2 == 0) and j == h // 2 and o.get('stitch', True): k += 0.35
    return shade(col, k)

def m_metal(P, i, j, w, h, f, o):
    """A fitting in its own colour (brass, steel): bright top, shadowed bottom."""
    col = o.get('col', BRASS)
    return shade(col, 1.12 if j == 0 else 0.72 if j == h - 1 and h > 1 else 0.95)

def m_dark(P, i, j, w, h, f, o):
    return o.get('base', 70) + P.noise(3)

def m_rank(P, i, j, w, h, f, o):
    """Painted with the rank's colour (every rank): a heraldic cloth, a plume. Grey in the base."""
    return 'rank'

MATS = {'plate': m_plate, 'scale': m_scale, 'mail': m_mail, 'cloth': m_cloth, 'hide': m_hide, 'quilt': m_quilt,
        'fur': m_fur, 'strap': m_strap, 'metal': m_metal, 'dark': m_dark, 'rank': m_rank}
FACES = ('top', 'bottom', 'west', 'north', 'east', 'south')
SIDES = ('west', 'north', 'east', 'south')

class Painter:
    def __init__(self, seed, tw, th):
        self.tw, self.th = tw, th
        self.base = Image.new('RGBA', (tw, th), (0, 0, 0, 0))
        self.over = {r: Image.new('RGBA', (tw, th), (0, 0, 0, 0)) for r in RARITIES}
        self.rnd = random.Random(seed)
        self.rank_cells = []
        self.glow = {r: {} for r in RARITIES}     # (x, y) -> (amount, face rect), per rank

    def noise(self, n): return self.rnd.randint(-n, n)

    def grey(self, x, y, v):
        v = clamp(v); self.base.putpixel((x, y), (v, v, v, 255))

    def colour(self, x, y, rgb, rank_from=0):
        """A pixel in its own colour on the overlays (every rank from rank_from); the base keeps a grey."""
        self.grey(x, y, sum(rgb) / 3)
        for k, r in enumerate(RARITIES):
            if k >= rank_from: self.over[r].putpixel((x, y), tuple(rgb) + (255,)); self.glow[r].pop((x, y), None)

    def clear(self, x, y):
        self.base.putpixel((x, y), (0, 0, 0, 0))
        for r in RARITIES: self.over[r].putpixel((x, y), (0, 0, 0, 0)); self.glow[r].pop((x, y), None)

    def fill(self, rect, mat, face='north', rows=None, skip=None, **o):
        x0, y0, w, h = rect
        for j in range(h):
            if rows and face in SIDES and not (rows[0] <= j < rows[1]): continue
            for i in range(w):
                if skip and skip(face, i, j): continue
                v = MATS[mat](self, i, j, w, h, face, o)
                if v is None: self.clear(x0 + i, y0 + j)
                elif v == 'rank':
                    self.grey(x0 + i, y0 + j, 200)
                    k = (0.92 + 0.12 * ((i + j) % 2 == 0) - (0.22 if j == h - 1 and h > 2 else 0)
                         + (0.1 if j == 0 and h > 2 else 0) + self.noise(3) / 100 + o.get('k', 0))
                    for r in RARITIES:   # dyed cloth: the rank's colour, deep and a little greyed, never lit
                        self.over[r].putpixel((x0 + i, y0 + j), inlay(COLOURS[r], 0.8 * k) + (255,))
                        self.glow[r].pop((x0 + i, y0 + j), None)
                elif isinstance(v, tuple): self.colour(x0 + i, y0 + j, v)
                else: self.grey(x0 + i, y0 + j, v)

    def cube(self, c, mat=None, faces=FACES, **o):
        R = face_rects(c.tex, c.size)
        for f in faces: self.fill(R[f], mat or c.mat, f, **o)

    def shell(self, part, mat, faces=FACES, rows=None, skip=None, **o):
        t, _, s, _, _ = VANILLA[SHELL_PART.get(part, part)]
        R = face_rects(t, s)
        for f in faces: self.fill(R[f], mat, f, rows=rows, skip=skip, **o)

    # face-local touches
    def shade(self, rect, i, j, dv):
        x, y = rect[0] + i, rect[1] + j
        if not (0 <= i < rect[2] and 0 <= j < rect[3]): return
        p = self.base.getpixel((x, y))
        if p[3]: self.grey(x, y, p[0] + dv)

    def paint(self, rect, i, j, rgb, rank_from=0):
        if 0 <= i < rect[2] and 0 <= j < rect[3]: self.colour(rect[0] + i, rect[1] + j, rgb, rank_from)

    def trim(self, rect, i, j, rank_from=0, kind='trim'):
        """Rank trim at face-local (i, j) for every rank at or above rank_from: an inlay on the overlay,
        lit by that rank's glow."""
        if not (0 <= i < rect[2] and 0 <= j < rect[3]): return
        x, y = rect[0] + i, rect[1] + j
        for k, r in enumerate(RARITIES):
            if k < rank_from: continue
            self.over[r].putpixel((x, y), inlay(COLOURS[r], INLAY_KIND[kind]) + (255,))
            if GLOW[k] > 0: self.glow[r][(x, y)] = (GLOW[k] * GLOW_KIND[kind], rect)
            else: self.glow[r].pop((x, y), None)

    def glow_images(self, r):
        """(glow, lit) for rank r. glow: the additive light (halo included) for the worn layer, black
        where unlit; lit: the trim with its glow baked in, opaque only on the trim, for item models."""
        k = RARITIES.index(r); col = COLOURS[r]
        glow = Image.new('RGBA', (self.tw, self.th), (0, 0, 0, 0)); lit = glow.copy()
        halo = {}
        if HALO[k] > 0:
            for (x, y), (a, rc) in self.glow[r].items():
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if (nx, ny) in self.glow[r] or not (rc[0] <= nx < rc[0] + rc[2] and rc[1] <= ny < rc[1] + rc[3]): continue
                    if self.base.getpixel((nx, ny))[3] == 0: continue
                    halo[(nx, ny)] = max(halo.get((nx, ny), 0), HALO[k] * min(1.0, a))
        for (x, y), h in halo.items(): glow.putpixel((x, y), glow_add(col, h) + (255,))
        for (x, y), (a, rc) in self.glow[r].items():
            glow.putpixel((x, y), glow_add(col, a) + (255,))
            o = self.over[r].getpixel((x, y))
            lit.putpixel((x, y), tuple(clamp(o[c] + col[c] * a) for c in range(3)) + (255,))
        return glow, lit

    def gem(self, rect, i, j, rank_from=0, big=False):
        self.trim(rect, i, j, rank_from, 'gem_hi')
        if big:
            self.trim(rect, i + 1, j, rank_from, 'gem'); self.trim(rect, i, j + 1, rank_from, 'gem')
            self.trim(rect, i + 1, j + 1, rank_from, 'gem_lo')

    def hline(self, rect, j, fn, every=1, start=0):
        for i in range(start, rect[2], every): fn(rect, i, j)

    def vline(self, rect, i, fn, every=1, start=0):
        for j in range(start, rect[3], every): fn(rect, i, j)

    def save(self, name):
        os.makedirs(ARMOR, exist_ok=True)
        self.base.save(f'{ARMOR}/artifact_{name}.png')
        for r in RARITIES: self.over[r].save(f'{ARMOR}/artifact_{name}_overlay_{r}.png')
        for r in RARITIES[1:]:
            g, l = self.glow_images(r)
            g.save(f'{ARMOR}/artifact_{name}_glow_{r}.png'); l.save(f'{ARMOR}/artifact_{name}_lit_{r}.png')

def rects(c): return face_rects(c.tex, c.size)

def shell_rects(part):
    t, _, s, _, _ = VANILLA[SHELL_PART.get(part, part)]
    return face_rects(t, s)

# --- Java ----------------------------------------------------------------------------------------

def jf(x):
    s = ('%.4f' % x).rstrip('0')
    if s.endswith('.'): s += '0'
    if s in ('-0.0',): s = '0.0'
    return s + 'F'

def java(styles, sizes):
    """styles: [(style id, {slot: (doc, cubes)})]; sizes: {(style, slot): texture size}."""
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
         'import java.util.List;', '',
         '/**',
         ' * The worn artifact armour, one style per armour class: vanilla\'s armour shell for each slot (the',
         ' * outer 1.0 deformation, 0.5 for the legs slot) plus the style\'s own pieces. The pieces are children',
         ' * of the vanilla parts, so they follow the pose and part visibility copied from the original armour',
         ' * model. Vanilla UVs stay where vanilla has them; the pieces use the free space.',
         ' * Textures: textures/models/armor/artifact_<slot>_<style>.png (greyscale, tinted by the material) and',
         ' * artifact_<slot>_<style>_overlay_<rarity>.png (the rank trim and the self-coloured details).',
         ' */',
         'public final class ArtifactArmorMesh {',
         '    /** The styles, named like the armour classes (core.artifact.ArmorClass ids). */',
         '    public static final List<String> STYLES = List.of(' + ', '.join(f'"{s}"' for s, *_ in styles) + ');', '',
         '    private ArtifactArmorMesh() {}', '',
         '    /** The layer for one slot (head, chest, legs or feet) of one style; an unknown style is plate. */',
         '    public static LayerDefinition create(EquipmentSlot slot, String style) {',
         '        return switch (style) {']
    def meth(style, slot): return style + slot.capitalize()
    for style, *_ in styles:
        if style == 'plate': continue
        L.append(f'            case "{style}" -> switch (slot) {{ case HEAD -> {meth(style, "head")}(); case LEGS -> {meth(style, "legs")}(); '
                 f'case FEET -> {meth(style, "feet")}(); default -> {meth(style, "chest")}(); }};')
    L.append('            default -> switch (slot) { case HEAD -> plateHead(); case LEGS -> plateLegs(); case FEET -> plateFeet(); default -> plateChest(); };')
    L += ['        };', '    }']
    for style, slots in styles:
        for slot, (doc, cubes) in slots.items():
            tw = th = sizes[(style, slot)]
            L += ['', f'    /** {doc} */', f'    private static LayerDefinition {meth(style, slot)}() {{',
                  f'        MeshDefinition mesh = HumanoidArmorModel.createBodyLayer(new CubeDeformation({jf(DEFORM[slot])}));',
                  '        PartDefinition root = mesh.getRoot();']
            for p in dict.fromkeys(c.parent for c in cubes):
                L.append(f'        PartDefinition {JVAR[p]} = root.getChild("{p}");')
            for c in cubes:
                g = c.grow
                dfm = f'new CubeDeformation({jf(g[0])}, {jf(g[1])}, {jf(g[2])})' if any(g) else 'CubeDeformation.NONE'
                box = ', '.join(jf(v) for v in (*c.frm, *c.size))
                L.append(f'        {JVAR[c.parent]}.addOrReplaceChild("{c.name}", CubeListBuilder.create().texOffs({c.tex[0]}, {c.tex[1]})'
                         f'{".mirror()" if c.mirror else ""}')
                L.append(f'                .addBox({box}, {dfm}), PartPose.ZERO);' + (f' // {c.note}' if c.note else ''))
            L += [f'        return LayerDefinition.create(mesh, {tw}, {th});', '    }']
    L += ['}', '']
    os.makedirs(os.path.dirname(JAVA), exist_ok=True)
    open(JAVA, 'w').write('\n'.join(L))

# --- preview -------------------------------------------------------------------------------------

SKIN = {'head': (198, 150, 110), 'body': (40, 150, 160), 'right_arm': (198, 150, 110), 'left_arm': (198, 150, 110),
        'right_leg': (60, 60, 150), 'left_leg': (60, 60, 150)}
PLAYER = {'head': ((-4, -8, -4), (8, 8, 8)), 'body': ((-4, 0, -2), (8, 12, 4)), 'right_arm': ((-3, -2, -2), (4, 12, 4)),
          'left_arm': ((-1, -2, -2), (4, 12, 4)), 'right_leg': ((-2, 0, -2), (4, 12, 4)), 'left_leg': ((-2, 0, -2), (4, 12, 4))}
IDLE = {'right_arm': (0, 0, 0.06), 'left_arm': (0, 0, -0.06)}   # the idle arm bob, a little apart
WALK = {'right_arm': (0.5, 0, 0.06), 'left_arm': (-0.5, 0, -0.06), 'right_leg': (-0.5, 0, 0), 'left_leg': (0.5, 0, 0)}

def posed(part, faces, pose):
    pr = pose.get(part, (0, 0, 0)); R = rot(*pr); piv = np.array(PIVOT[part], float)
    return [(n, R @ np.array(o, float) + piv, R @ np.array(a, float), R @ np.array(b, float), R @ np.array(m, float))
            for n, o, a, b, m, *_ in faces]

def render(slots, textures, tint, rank, yaw, pose=IDLE, S=7, W=200, H=300, bg=(34, 36, 44), dark=1.0, pulse=1.0):
    """An orthographic, z-buffered render of the set worn by a plain player model. dark scales the lit
    surfaces (night), leaving the rank glow, which is added full-bright (times pulse), as in game."""
    img = np.zeros((H, W, 3), float)
    for y in range(H): img[y] = np.array(bg) + y * 0.05
    zb = np.full((H, W), np.inf)
    Ry = rot(0, math.radians(yaw), 0)
    light = np.array([-0.45, -0.75, -0.5]); light /= np.linalg.norm(light)
    cx, cy = W / 2, 26 + 12 * S   # origin: the neck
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
            col, alpha, *g = sampler(n, s, t, rect_of(n))
            ok &= alpha
            facing = M[2] < 0
            sh = 0.55 + 0.45 * max(0.0, float(M @ light)) if facing else 0.45
            sl = (slice(ys0, ys1), slice(xs0, xs1))
            win = ok & (depth < zb[sl] - 1e-5)
            zb[sl] = np.where(win, depth, zb[sl])
            lit = col * sh * dark + (g[0] if g and g[0] is not None else 0)
            img[sl] = np.where(win[..., None], lit, img[sl])
    for part, (frm, size) in PLAYER.items():
        bnd = [(frm[i], frm[i] + size[i]) for i in range(3)]
        c = np.array(SKIN[part], float)
        draw(posed(part, faces_of(bnd, (0, 0), size, False), pose),
             lambda n, s, t, r, c=c: (np.broadcast_to(c, s.shape + (3,)), np.ones(s.shape, bool), None), lambda n: None)
    tintv = np.array([(tint >> 16) & 255, (tint >> 8) & 255, tint & 255], float) / 255
    for slot, cubes in slots.items():
        base, over = textures[slot][0], textures[slot][1][rank]
        glow = textures[slot][2].get(rank) if len(textures[slot]) > 2 else None
        bA = np.asarray(base, float); oA = np.asarray(over, float)
        gA = np.asarray(glow, float)[..., :3] * pulse if glow is not None else None
        th, tw = bA.shape[:2]
        def sampler(n, s, t, rect, bA=bA, oA=oA, gA=gA, tw=tw, th=th):
            u = np.clip((rect[0] + np.floor(s * rect[2])).astype(int), 0, tw - 1)
            v = np.clip((rect[1] + np.floor(t * rect[3])).astype(int), 0, th - 1)
            px = bA[v, u]; col = px[..., :3] * tintv; alpha = px[..., 3] >= 26
            op = oA[v, u]; m = op[..., 3] >= 26
            col = np.where(m[..., None], op[..., :3], col)
            return col, alpha | m, (gA[v, u] if gA is not None else None)
        for part in VISIBLE[slot]:
            if part == 'hat': continue
            t, _, s, _, mir = VANILLA[part]
            rr = {n: r for n, *_, r in faces_of(((0, 1),) * 3, t, s, mir)}
            draw(posed(part, faces_of(vanilla_bounds(part, DEFORM[slot]), t, s, mir), pose), sampler, rr.get)
        for c in cubes:
            rr = {n: r for n, *_, r in faces_of(((0, 1),) * 3, c.tex, c.size, c.mirror)}
            draw(posed(c.parent, faces_of(c.bounds(), c.tex, c.size, c.mirror), pose), sampler, rr.get)
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))

# --- item models -----------------------------------------------------------------------------------
# The armour pieces in the inventory are the worn models themselves: the slot's shell parts and pieces
# at rest, as block-model elements on the same textures (the armour textures are stitched into the
# block atlas by assets/minecraft/atlases/blocks.json). Three layers per cube, each a hair larger than
# the last so they never fight: the greyscale base (tintindex 0, the material colour), the rank's
# overlay (untinted details and the trim inlay), and from Uncommon the lit trim, full-bright.
# Model space (y down, front -z) maps to item space (y up, front +z, facing south like the other armour
# objects); the set is scaled to fit and centred on the block.

ITEM_FACE = {(1, 0, 0): 'east', (-1, 0, 0): 'west', (0, 1, 0): 'up', (0, -1, 0): 'down', (0, 0, 1): 'south', (0, 0, -1): 'north'}
# Block-model UV axes per face: the item-space direction of +u and of +v.
ITEM_UV = {'south': ((1, 0, 0), (0, -1, 0)), 'north': ((-1, 0, 0), (0, -1, 0)), 'east': ((0, 0, -1), (0, -1, 0)),
           'west': ((0, 0, 1), (0, -1, 0)), 'up': ((1, 0, 0), (0, 0, 1)), 'down': ((1, 0, 0), (0, 0, -1))}
FLIP = np.array([1, -1, -1], float)
ITEM_LAYER_GROW = 0.012   # model px between layers
ITEM_LIGHT = [0, 7, 10, 13, 15]   # the lit trim's own light level per rank (Forge element light)

def opaque(img, r):
    if r[2] <= 0 or r[3] <= 0: return False
    return img.crop((r[0], r[1], r[0] + r[2], r[1] + r[3])).getextrema()[3][1] > 0

def painted_rows(img, part):
    """The y range (part space) of a shell part's painted side faces, or None."""
    t, frm, s, _, _ = VANILLA[part]
    R = face_rects(t, s); rows = [j for j in range(s[1]) for f in SIDES if opaque(img, (R[f][0], R[f][1] + j, R[f][2], 1))]
    return (frm[1] + min(rows), frm[1] + max(rows) + 1) if rows else None

def item_boxes(slot, cubes, deform):
    """(bounds in model space at rest, tex, size, mirror, part) for the slot's shell parts and pieces."""
    out = []
    for part in VISIBLE[slot]:
        if part == 'hat': continue
        t, _, s, _, mir = VANILLA[part]
        out.append((vanilla_bounds(part, deform), t, s, mir, part))
    for c in cubes: out.append((c.bounds(), c.tex, c.size, c.mirror, c.parent))
    return out

def item_model(slot, cubes, tw, th, base, over, lit, tex_names, display, rank_index):
    """One block model (dict) of a worn slot for one rank. tex_names: {'base', 'overlay', 'lit'(or None)}."""
    boxes = item_boxes(slot, cubes, DEFORM[slot])
    pts = []   # the frame: what is painted (a boot's shell is the whole leg, painted below the shin)
    for i, (b, tex, size, mirror, part) in enumerate(boxes):
        b = [list(r) for r in b]
        if i < len(boxes) - len(cubes):
            rows = painted_rows(base, part) or painted_rows(over, part)
            if not rows: continue
            g = DEFORM[slot] + VANILLA[part][3]
            b[1] = [max(b[1][0], rows[0] - g), min(b[1][1], rows[1] + g)]
        piv = np.array(PIVOT[part], float)
        for corner in ((b[0][0], b[1][0], b[2][0]), (b[0][1], b[1][1], b[2][1])):
            pts.append((np.array(corner) + piv) * FLIP)
    lo, hi = np.min(pts, 0), np.max(pts, 0)
    k = min(1.0, 15.0 / float(max(hi - lo)))
    centre = (lo + hi) / 2
    def place(p): return (np.asarray(p, float) * FLIP - centre) * k + 8

    elements = []
    layers = [('base', base, 0), ('overlay', over, None)] + ([('lit', lit, None)] if lit is not None else [])
    # The inside, dark: seen through the hood's face and past cut-off sleeves.
    for part in VISIBLE[slot]:
        if part == 'hat': continue
        rows = painted_rows(base, part) if part != 'head' else (-8, 0)
        if not rows: continue
        _, frm, s, _, _ = VANILLA[part]; piv = np.array(PIVOT[part], float)
        a = place(np.array([frm[0], rows[0], frm[2]]) + piv); b = place(np.array([frm[0] + s[0], rows[1], frm[2] + s[2]]) + piv)
        f, t = np.minimum(a, b), np.maximum(a, b)
        el = {'from': [round(v, 4) for v in f], 'to': [round(v, 4) for v in t], 'faces': {}}
        for name in ITEM_UV: el['faces'][name] = {'uv': [0, 0, 4, 4], 'texture': '#inside', 'tintindex': 0}
        elements.append(el)
    for L, (key, img, tint) in enumerate(layers):
        g = ITEM_LAYER_GROW * L
        for bounds, tex, size, mirror, part in boxes:
            piv = np.array(PIVOT[part], float)
            gb = [(lo_ - g, hi_ + g) for lo_, hi_ in bounds]
            a = place(np.array([gb[0][0], gb[1][0], gb[2][0]]) + piv); b = place(np.array([gb[0][1], gb[1][1], gb[2][1]]) + piv)
            f, t = np.minimum(a, b), np.maximum(a, b)
            faces = {}
            for n, o, ua, va, m, r in faces_of(bounds, tex, size, mirror):
                if not opaque(img, r): continue
                name = ITEM_FACE[tuple(int(round(v)) for v in np.array(m) * FLIP)]
                U, V = (np.array(d, float) for d in ITEM_UV[name])
                au, av = np.array(ua, float) * FLIP, np.array(va, float) * FLIP
                assert abs(au @ U) > 1e-6 and abs(av @ V) > 1e-6, (n, name)   # no quarter turns
                u0, u1 = (r[0], r[0] + r[2]) if au @ U > 0 else (r[0] + r[2], r[0])
                v0, v1 = (r[1], r[1] + r[3]) if av @ V > 0 else (r[1] + r[3], r[1])
                spec = {'uv': [round(u0 * 16 / tw, 4), round(v0 * 16 / th, 4), round(u1 * 16 / tw, 4), round(v1 * 16 / th, 4)],
                        'texture': '#' + key}
                if tint is not None: spec['tintindex'] = tint
                faces[name] = spec
            if not faces: continue
            el = {'from': [round(v, 4) for v in f], 'to': [round(v, 4) for v in t], 'faces': faces}
            if key == 'lit':   # lit by its own glow: dim at Uncommon, full-bright and unshaded from Fabled
                light = ITEM_LIGHT[rank_index]
                if light >= 13: el['shade'] = False
                el['forge_data'] = {'block_light': light, 'sky_light': light}
            elements.append(el)
    textures = {'inside': 'relicforge:item/artifact/model/dark', 'base': tex_names['base'], 'overlay': tex_names['overlay'],
                'particle': tex_names['base']}
    if lit is not None: textures['lit'] = tex_names['lit']
    return {'credit': 'Relic Forge, generated by tools/gen_armor_model.py', 'textures': textures,
            'elements': elements, 'display': display}
