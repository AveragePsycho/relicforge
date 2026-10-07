#!/usr/bin/env python3
"""3D models for artifacts (depth pass, step 5). Run from the repo root, after gen_artifacts.py:
python3 tools/gen_artifact_models.py

Every artifact kind is built from cuboids, like the conjured forms (tools/gen_conjured_models.py),
and textured from a small set of greyscale material textures in textures/item/artifact/model/:
- "metal" and "dark" use tintindex 0, so they take the piece's material colour
  (artifact.ArtifactColors: an elemental material takes its element's);
- "trim" and "gem" use tintindex 1, the rank's colour; gems are full-bright, so a piece's rank
  glints in the dark;
- "wood", "leather", "string" and "fletch" are untinted.

Long weapons and tools are modelled upright on the x = 8, z = 8 axis and laid on the sword diagonal
by their display transforms, the bow points its arrow +x (both as the conjured ones do). Armour and
trinkets are little objects shown three-quarter on. Deterministic: rerunning it rewrites the same
files. gen_artifacts.py still draws the flat sprites (kept for particles and as a fallback) but no
longer writes the artifact_<kind> models; these replace them.
"""
import json, math, os, random
from PIL import Image
import sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
TEX = f'{ROOT}/textures/item/artifact/model'
MOD = f'{ROOT}/models/item'
os.makedirs(TEX, exist_ok=True); os.makedirs(MOD, exist_ok=True)

# --- material textures ------------------------------------------------------------------------

rng = random.Random(35)

def clamp(v): return max(0, min(255, int(v)))

def noise(a): return rng.uniform(-a, a)

def tex(name, fn):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            r, g, b = fn(x, y)
            im.putpixel((x, y), (clamp(r), clamp(g), clamp(b), 255))
    im.save(f'{TEX}/{name}.png')

def metal(x, y):
    # Brushed plate: faint horizontal streaks, a bright bevel along the top and left.
    streak = 9 * math.sin(y * 2.3 + math.sin(x * 0.7)) + noise(5)
    bevel = 26 if x == 0 or y == 0 else (-20 if x == 15 or y == 15 else 0)
    v = 196 + streak + bevel
    return v, v, v

def dark(x, y):
    hammered = -14 if (x * 5 + y * 3) % 7 == 0 else 0
    v = 128 + hammered + noise(7)
    return v, v, v

def trim(x, y):
    # Engraved band: a bright lip with a groove through the middle.
    groove = -40 if y in (7, 8) else 0
    lip = 18 if y in (0, 15) else 0
    v = 222 + groove + lip + noise(6)
    return v, v, v

def gem(x, y):
    # Facets: four bright triangles meeting in the middle, darker toward the rim.
    dx, dy = x - 7.5, y - 7.5
    facet = 22 if (dx > 0) == (dy > 0) else -6
    rim = -0.9 * max(abs(dx), abs(dy)) ** 1.5
    v = 236 + facet + rim + noise(4)
    return v, v, v

def wood(x, y):
    grain = 10 * math.sin(x * 1.7 + math.sin(y * 0.4) * 1.5) + noise(6)
    ring = -14 if (x + (y // 5)) % 5 == 0 else 0
    return 104 + grain + ring, 72 + grain * 0.8 + ring, 48 + grain * 0.5 + ring

def leather(x, y):
    band = -18 if (x + y) % 4 == 0 else (10 if (x + y) % 4 == 2 else 0)
    n = noise(5)
    return 92 + band + n, 58 + band * 0.7 + n, 42 + band * 0.6 + n

def string(x, y):
    v = 222 + noise(10)
    return v, v - 6, v - 16

def fletch(x, y):
    barb = -20 if (x + y * 2) % 3 == 0 else 0
    v = 232 + barb + noise(6)
    return v, v, v

# The armour classes' own stuff, greyscale and tinted by the material like metal (drawn after the
# others so their noise doesn't reshuffle the older textures).
def cloth(x, y):
    # Plain weave: alternate threads over and under, with a faint slub.
    over = 14 if (x + y) % 2 == 0 else -10
    v = 190 + over + (8 if x % 5 == 0 else 0) + noise(4)
    return v, v, v

def hide(x, y):
    # Grain and creases.
    crease = -26 if (x * 3 + y * 7) % 11 == 0 else 0
    v = 176 + crease + 10 * math.sin(x * 0.9 + y * 0.4) + noise(7)
    return v, v, v

def mail(x, y):
    # Interlocked rings: each ring a bright arc over a dark hole, rows offset by half a ring.
    rx = (x + (2 if (y // 2) % 2 else 0)) % 4
    ry = y % 2
    v = 132 if (rx in (1, 2) and ry == 1) else (226 if ry == 0 and rx in (1, 2) else 184)
    return v + noise(5), v + noise(5), v + noise(5)

for name, fn in [('metal', metal), ('dark', dark), ('trim', trim), ('gem', gem), ('wood', wood),
                 ('leather', leather), ('string', string), ('fletch', fletch), ('cloth', cloth), ('hide', hide), ('mail', mail)]:
    tex(name, fn)

TINT = {'metal': 0, 'dark': 0, 'trim': 1, 'gem': 1, 'cloth': 0, 'hide': 0, 'mail': 0}
GLOWING = {'gem'}

# --- model building ---------------------------------------------------------------------------

class Model:
    def __init__(self):
        self.elements = []
        self.used = set()

    def box(self, frm, to, mat, rot=None):
        """A cuboid from frm to to (model units, 16 = one block). rot = (axis, angle, origin);
        Minecraft only allows angles of -45, -22.5, 0, 22.5 and 45."""
        frm = [round(v, 3) for v in frm]; to = [round(v, 3) for v in to]
        dx, dy, dz = (to[i] - frm[i] for i in range(3))
        assert dx > 0 and dy > 0 and dz > 0, (frm, to)
        self.used.add(mat)
        el = {'from': frm, 'to': to, 'faces': {}}
        if rot:
            axis, angle, origin = rot
            assert angle in (-45, -22.5, 0, 22.5, 45), angle
            el['rotation'] = {'angle': angle, 'axis': axis, 'origin': [round(v, 3) for v in origin]}
        sizes = {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy), 'west': (dz, dy), 'up': (dx, dz), 'down': (dx, dz)}
        for face, (w, h) in sizes.items():
            w, h = max(0.5, min(16, w)), max(0.5, min(16, h))
            u0 = (frm[0] * 3 + frm[2] * 5) % max(0.01, 16 - w)
            v0 = (frm[1] * 7) % max(0.01, 16 - h)
            f = {'uv': [round(u0, 2), round(v0, 2), round(u0 + w, 2), round(v0 + h, 2)], 'texture': '#' + mat}
            if mat in TINT: f['tintindex'] = TINT[mat]
            el['faces'][face] = f
        if mat in GLOWING:
            el['shade'] = False
            el['forge_data'] = {'block_light': 15, 'sky_light': 15}
        self.elements.append(el)
        return self

    def cube(self, c, s, mat, rot=None):
        self.box([c[i] - s[i] / 2 for i in range(3)], [c[i] + s[i] / 2 for i in range(3)], mat, rot)

    def json(self, display):
        return {
            'credit': 'Relic Forge, generated by tools/gen_artifact_models.py',
            'textures': {m: f'relicforge:item/artifact/model/{m}' for m in sorted(self.used)}
                        | {'particle': 'relicforge:item/artifact/model/metal'},
            'elements': self.elements,
            'display': display,
        }

# --- display transforms (as the conjured forms') ------------------------------------------------

def copy(d): return json.loads(json.dumps(d))

def with_z(d, dz):
    out = {}
    for k, v in d.items():
        v = copy(v)
        r = v.setdefault('rotation', [0, 0, 0]); r[2] += dz
        out[k] = v
    return out

HANDHELD = {
    'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
}

def weapon_display(gui_scale=0.72, gui_tilt=(15, 30)):
    d = with_z(HANDHELD, -45)
    d['gui'] = {'rotation': [gui_tilt[0], gui_tilt[1], -45], 'translation': [0, 0, 0], 'scale': [gui_scale] * 3}
    return d

BOW = {
    'thirdperson_righthand': {'rotation': [-80, 260, -40], 'translation': [-0.5, -2.5, 0], 'scale': [0.9, 0.9, 0.9]},
    'thirdperson_lefthand': {'rotation': [-80, -280, 40], 'translation': [-0.5, -2.5, 0], 'scale': [0.9, 0.9, 0.9]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
}

def bow_display(drawn):
    # Turned 135 degrees to match vanilla's bow poses (see gen_conjured_models.bow_display).
    d = with_z(BOW, 135)
    d['thirdperson_righthand']['translation'] = [-0.5, -2.5, 0]
    d['thirdperson_lefthand']['translation'] = [-0.5, -2.5, 0]
    d['gui'] = {'rotation': [15, -30, 45], 'translation': [1, 1, 0], 'scale': [0.8, 0.8, 0.8]}
    if not drawn:
        d['firstperson_righthand'] = {'rotation': [0, 100, 0], 'translation': [0, 2, 0], 'scale': [0.68, 0.68, 0.68]}
        d['firstperson_lefthand'] = {'rotation': [0, -100, 0], 'translation': [0, 2, 0], 'scale': [0.68, 0.68, 0.68]}
    return d

# A small worn object (armour piece, trinket) seen three-quarter on, its front (south, +z) toward you.
OBJECT = {
    'gui': {'rotation': [20, -30, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.35, 0.35, 0.35]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.75, 0.75, 0.75]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [75, 225, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'thirdperson_lefthand': {'rotation': [75, 225, 0], 'translation': [0, 2.5, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_righthand': {'rotation': [0, 225, 0], 'translation': [0, 1, 0], 'scale': [0.45, 0.45, 0.45]},
    'firstperson_lefthand': {'rotation': [0, 45, 0], 'translation': [0, 1, 0], 'scale': [0.45, 0.45, 0.45]},
}

def object_display(gui=0.8, hand=1.0):
    d = copy(OBJECT)
    d['gui']['scale'] = [gui] * 3
    if hand != 1.0:
        for k in d:
            if 'person' in k or k == 'ground': d[k]['scale'] = [round(s * hand, 3) for s in d[k]['scale']]
    return d

# --- weapons and tools: upright, grip near y 0..4 ----------------------------------------------

def haft(m, bottom, top, w=1.4, mat='wood'):
    m.box([8 - w / 2, bottom, 8 - w / 2], [8 + w / 2, top, 8 + w / 2], mat)

def wrap(m, bottom, top, w=1.9):
    m.box([8 - w / 2, bottom, 8 - w / 2], [8 + w / 2, top, 8 + w / 2], 'leather')
    for y in (bottom + 0.25, (bottom + top) / 2, top - 0.75):  # leather bands
        m.box([8 - w / 2 - 0.1, y, 8 - w / 2 - 0.1], [8 + w / 2 + 0.1, y + 0.5, 8 + w / 2 + 0.1], 'leather')

def ferrule(m, y, w=2.0, h=1.0, mat='trim'):
    m.box([8 - w / 2, y, 8 - w / 2], [8 + w / 2, y + h, 8 + w / 2], mat)

def blade():
    """A longsword: gem pommel, wrapped grip, swept crossguard, fullered blade."""
    m = Model()
    m.box([7.1, -3.2, 7.1], [8.9, -1.4, 8.9], 'dark')            # pommel
    m.box([7.5, -3.6, 7.5], [8.5, -1.0, 8.5], 'gem')
    wrap(m, -1.4, 3.8, 1.6)
    m.box([7, 3.8, 7], [9, 4.6, 9], 'trim')                      # collar
    m.box([4.5, 4.6, 7.2], [11.5, 5.6, 8.8], 'dark')             # crossguard
    m.box([3.5, 5.0, 7.4], [4.5, 6.2, 8.6], 'dark'); m.box([11.5, 5.0, 7.4], [12.5, 6.2, 8.6], 'dark')  # swept tips
    m.box([7.4, 4.5, 6.9], [8.6, 5.7, 9.1], 'gem')               # guard gem
    m.box([6.6, 5.6, 7.55], [9.4, 18, 8.45], 'metal')            # blade
    m.box([7.7, 6.2, 7.4], [8.3, 16.5, 8.6], 'dark')             # fuller
    m.box([6.95, 18, 7.6], [9.05, 19.4, 8.4], 'metal')           # taper
    m.box([7.4, 19.4, 7.7], [8.6, 20.6, 8.3], 'metal')
    m.box([7.75, 20.6, 7.8], [8.25, 21.3, 8.2], 'metal')
    return m.json(weapon_display())

def battleaxe():
    """A war axe: a broad crescent bit on one side, a hooked beard and a back spike."""
    m = Model()
    ferrule(m, -3.4, 1.8, 1.0, 'dark')
    haft(m, -2.4, 18.5)
    wrap(m, -1.2, 3.6, 1.8)
    ferrule(m, 9.5, 1.7, 0.7)
    m.box([6.8, 13.2, 6.8], [9.2, 17.8, 9.2], 'dark')            # socket
    # The bit fans out from the socket in steps to a tall curved edge.
    m.box([4.8, 13.6, 7.4], [6.8, 17.4, 8.6], 'metal')
    m.box([3.0, 12.4, 7.45], [4.8, 18.4, 8.55], 'metal')
    m.box([1.4, 11.2, 7.5], [3.0, 19.4, 8.5], 'metal')
    m.box([0.2, 10.4, 7.6], [1.4, 20.0, 8.4], 'metal')
    m.box([-0.5, 10.8, 7.7], [0.2, 19.6, 8.3], 'trim')            # honed edge, in the rank's colour
    m.box([0.6, 9.6, 7.65], [2.2, 10.4, 8.35], 'metal')           # beard hook
    m.box([5.4, 15.0, 7.3], [6.4, 16.0, 8.7], 'gem')             # inlay
    m.box([9.2, 14.4, 7.5], [11.4, 16.4, 8.5], 'dark')           # back spike
    m.box([11.4, 14.9, 7.7], [12.8, 15.9, 8.3], 'dark')
    m.box([7.4, 17.8, 7.4], [8.6, 19.6, 8.6], 'dark')            # top spike
    return m.json(weapon_display())

def hammer():
    """A warhammer: a squared head with a striking face, a rank band and a back fluke."""
    m = Model()
    ferrule(m, -3.6, 2.0, 1.2, 'dark')
    haft(m, -2.4, 14.5, 1.6)
    wrap(m, -1.2, 3.8, 2.0)
    m.box([7, 12.6, 7], [9, 13.6, 9], 'trim')
    m.box([3.6, 13.6, 5.6], [12.4, 19.6, 10.4], 'metal')          # head
    m.box([2.6, 14.0, 5.9], [3.6, 19.2, 10.1], 'dark')            # striking face
    m.box([2.2, 14.6, 6.4], [2.6, 18.6, 9.6], 'dark')
    m.box([12.4, 15.2, 7.0], [14.4, 18.0, 9.0], 'dark')           # back fluke
    m.box([14.4, 15.8, 7.4], [15.6, 17.4, 8.6], 'dark')
    m.box([6.9, 13.4, 5.4], [9.1, 19.8, 10.6], 'trim')            # band
    m.box([7.4, 15.6, 10.6], [8.6, 17.6, 10.9], 'gem'); m.box([7.4, 15.6, 5.1], [8.6, 17.6, 5.4], 'gem')
    m.box([7.5, 19.6, 7.5], [8.5, 20.8, 8.5], 'dark')
    return m.json(weapon_display(0.7))

def spear():
    """A long spear: winged head, rank collar, butt spike; its reach shows in the hand."""
    m = Model()
    m.box([7.3, -8.2, 7.3], [8.7, -6.8, 8.7], 'dark')
    m.box([7.65, -9.2, 7.65], [8.35, -8.2, 8.35], 'dark')
    haft(m, -6.8, 24.4, 1.2)
    wrap(m, -1.0, 3.4, 1.6)
    wrap(m, 8.8, 11.2, 1.5)
    ferrule(m, 23.8, 1.9, 1.2)
    m.box([7.5, 24.6, 6.9], [8.5, 25.4, 9.1], 'gem')
    m.box([6.4, 25.0, 7.55], [9.6, 28.4, 8.45], 'metal')          # leaf head
    m.box([6.9, 28.4, 7.6], [9.1, 30.4, 8.4], 'metal')
    m.box([7.45, 30.4, 7.7], [8.55, 32.0, 8.3], 'metal')
    m.box([7.65, 25.2, 7.35], [8.35, 30.6, 8.65], 'dark')         # ridge
    m.box([4.8, 24.6, 7.7], [6.4, 25.4, 8.3], 'dark'); m.box([9.6, 24.6, 7.7], [11.2, 25.4, 8.3], 'dark')  # wings
    return m.json(weapon_display(0.5))

def hatchet():
    """The tool axe: a short haft and a compact bearded head, like vanilla's axe in 3D."""
    m = Model()
    haft(m, -2.6, 14.6)
    wrap(m, -1.4, 2.6, 1.8)
    m.box([6.9, 10.6, 6.9], [9.1, 14.6, 9.1], 'dark')            # socket
    m.box([4.6, 10.8, 7.45], [6.9, 14.4, 8.55], 'metal')
    m.box([3.0, 9.8, 7.5], [4.6, 15.0, 8.5], 'metal')
    m.box([2.0, 9.4, 7.6], [3.0, 15.4, 8.4], 'trim')              # edge
    m.box([9.1, 11.6, 7.5], [10.6, 13.6, 8.5], 'dark')            # poll
    m.box([7.4, 14.6, 7.4], [8.6, 15.2, 8.6], 'gem')
    return m.json(weapon_display(0.8))

def pickaxe():
    """A pick: the head arcs down to two points, bound to the haft with a rank band."""
    m = Model()
    haft(m, -2.6, 14.2)
    wrap(m, -1.4, 2.6, 1.8)
    m.box([6.8, 12.0, 6.8], [9.2, 15.0, 9.2], 'trim')             # binding
    m.box([7.4, 12.8, 6.6], [8.6, 14.2, 9.4], 'gem')
    # The head: a centre block and stepped arms curving down on both sides.
    m.box([5.2, 13.0, 7.3], [10.8, 15.2, 8.7], 'metal')
    for side in (-1, 1):
        steps = [(2.6, 12.4, 1.9), (2.2, 11.4, 1.6), (1.8, 10.2, 1.3), (1.4, 8.8, 1.0)]
        x = 5.2 if side < 0 else 10.8
        for w, y, h in steps:
            x0, x1 = (x - w, x) if side < 0 else (x, x + w)
            m.box([x0, y, 8 - h / 2 - 0.15], [x1, y + h + 0.6, 8 + h / 2 + 0.15], 'metal')
            x = x0 if side < 0 else x1
        tip = x
        m.box([tip - 0.5, 8.0, 7.75] if side < 0 else [tip, 8.0, 7.75], [tip, 9.4, 8.25] if side < 0 else [tip + 0.5, 9.4, 8.25], 'dark')
    return m.json(weapon_display(0.8))

def shovel():
    """A spade: a broad dished blade with a rank-coloured step, on a D-grip haft."""
    m = Model()
    m.box([6.2, -3.4, 7.4], [9.8, -2.6, 8.6], 'dark')            # D-grip
    m.box([6.2, -2.6, 7.4], [7.0, 0.0, 8.6], 'dark'); m.box([9.0, -2.6, 7.4], [9.8, 0.0, 8.6], 'dark')
    m.box([7.0, -2.4, 7.6], [9.0, -1.6, 8.4], 'leather')
    haft(m, 0.0, 12.6)
    wrap(m, 3.0, 5.6, 1.7)
    m.box([7.1, 11.6, 7.1], [8.9, 13.2, 8.9], 'dark')            # socket
    m.box([5.2, 13.2, 7.3], [10.8, 14.0, 8.7], 'trim')            # step
    m.box([5.0, 14.0, 7.5], [11.0, 19.2, 8.5], 'metal')           # blade
    m.box([5.6, 19.2, 7.55], [10.4, 20.2, 8.45], 'metal')
    m.box([6.6, 20.2, 7.6], [9.4, 20.9, 8.4], 'metal')
    m.box([7.6, 14.4, 7.3], [8.4, 18.6, 8.7], 'dark')             # spine
    m.box([7.5, 12.0, 6.8], [8.5, 12.8, 7.1], 'gem')
    return m.json(weapon_display(0.8))

def hoe():
    """A hoe: a long haft and a flat blade turned down at the end."""
    m = Model()
    haft(m, -2.6, 15.6)
    wrap(m, -1.4, 2.6, 1.8)
    m.box([6.9, 13.2, 6.9], [9.1, 15.6, 9.1], 'dark')            # socket
    m.box([9.1, 13.8, 7.4], [12.4, 15.2, 8.6], 'metal')           # neck
    m.box([3.4, 13.8, 7.5], [6.9, 15.0, 8.5], 'trim')             # counterweight
    m.box([12.4, 10.4, 7.0], [13.8, 15.4, 9.0], 'metal')          # blade, turned down
    m.box([12.6, 9.6, 7.2], [13.6, 10.4, 8.8], 'dark')
    m.box([7.4, 15.6, 7.4], [8.6, 16.4, 8.6], 'gem')
    return m.json(weapon_display(0.8))

def awl():
    """A rune awl (rf90): a pear-shaped grip that fills the palm, a rank-banded ferrule, and a long
    square-section spike tapering to a fine point, its last stretch dark from cutting stone."""
    m = Model()
    m.box([7.3, -2.2, 7.3], [8.7, -1.4, 8.7], 'gem')               # pommel stone
    m.box([6.4, -1.4, 6.4], [9.6, 0.4, 9.6], 'wood')              # the bulb of the grip
    m.box([6.0, 0.4, 6.0], [10.0, 3.0, 10.0], 'wood')
    m.box([6.3, 3.0, 6.3], [9.7, 4.6, 9.7], 'wood')
    m.box([6.7, 4.6, 6.7], [9.3, 5.8, 9.3], 'wood')
    for y in (0.9, 2.2):                                          # grip grooves
        m.box([5.9, y, 5.9], [10.1, y + 0.35, 10.1], 'leather')
    m.box([6.9, 5.8, 6.9], [9.1, 7.0, 9.1], 'trim')               # ferrule, rank-banded
    m.box([7.2, 7.0, 7.2], [8.8, 7.8, 8.8], 'metal')
    # The spike: square, stepping thinner toward the point.
    steps = [(7.8, 11.4, 1.2), (11.4, 14.6, 0.9), (14.6, 17.2, 0.65)]
    for y0, y1, w in steps:
        m.box([8 - w / 2, y0, 8 - w / 2], [8 + w / 2, y1, 8 + w / 2], 'metal')
    m.box([7.8, 17.2, 7.8], [8.2, 18.8, 8.2], 'dark')             # the cutting tip
    return m.json(weapon_display(0.85))

def bow_model(pull):
    """A recurve of plated limbs. Arrow points +x; grip at the pivot. pull 0 = at rest, 1..3 drawn."""
    m = Model()
    flex = [0, 0.4, 0.9, 1.4][pull]
    m.box([8.5, 6.2, 7.3], [10.5, 9.8, 8.7], 'leather')            # grip
    m.box([8.3, 7.6, 7.1], [10.7, 8.4, 8.9], 'gem')                # arrow rest
    segs = [(8.25, 9.75, 9.75, 12), (7.25, 11.75, 8.75, 13.75), (5.75, 13.5, 7.5, 15), (4.25 - flex, 14.75, 6, 16.25)]
    for i, (x0, y0, x1, y1) in enumerate(segs):
        s = flex * (i / 3)
        mat = 'metal' if i < 3 else 'trim'                          # recurved tips in the rank's colour
        m.box([x0 - s - 0.4, y0 - 0.3, 7.4], [x1 - s + 0.3, y1 + 0.3, 8.6], mat)
        m.box([x0 - s - 0.4, 16 - y1 - 0.3, 7.4], [x1 - s + 0.3, 16 - y0 + 0.3, 8.6], mat)
        if i == 1:                                                  # a darker spine on the limb's back
            m.box([x0 - s - 0.6, y0, 7.6], [x0 - s - 0.4 + 0.01 + 0.2, y1, 8.4], 'dark')
            m.box([x0 - s - 0.6, 16 - y1, 7.6], [x0 - s - 0.4 + 0.01 + 0.2, 16 - y0, 8.4], 'dark')
    tip = 4.75 - flex
    if pull == 0:
        m.box([tip - 0.15, 0.25, 7.9], [tip + 0.15, 15.75, 8.1], 'string')
    else:
        nock = [None, 3.0, 1.75, 0.75][pull]
        steps = 6
        for half in (1, -1):
            for k in range(steps):
                t0, t1 = k / steps, (k + 1) / steps
                x = tip + (nock - tip) * (t0 + t1) / 2
                ya = 8 + half * (7.75 * (1 - t0)); yb = 8 + half * (7.75 * (1 - t1))
                m.box([x - 0.2, min(ya, yb), 7.9], [x + 0.2, max(ya, yb), 8.1], 'string')
        # A plain arrow, nocked: shaft, steel head, fletching.
        m.box([nock, 7.75, 7.75], [nock + 10.5, 8.25, 8.25], 'wood')
        m.box([nock + 10.5, 7.45, 7.7], [nock + 12, 8.55, 8.3], 'dark')
        m.box([nock + 12, 7.75, 7.8], [nock + 12.6, 8.25, 8.2], 'dark')
        m.box([nock + 0.2, 7.2, 7.95], [nock + 2.2, 8.8, 8.05], 'fletch')
    for el in m.elements:                                            # grip on the pivot
        el['from'][0] = round(el['from'][0] - 1.5, 3); el['to'][0] = round(el['to'][0] - 1.5, 3)
    return m.json(bow_display(pull > 0))

# --- the Better Combat archetypes ----------------------------------------------------------------

def dagger():
    """A dirk: a ring pommel, a short wrapped grip, a small guard and a short double-edged blade."""
    m = Model()
    m.box([7.2, -1.6, 7.2], [8.8, 0.0, 8.8], 'dark')             # pommel
    m.box([7.55, -2.0, 7.55], [8.45, -1.2, 8.45], 'gem')
    wrap(m, 0.0, 3.4, 1.5)
    m.box([5.6, 3.4, 7.3], [10.4, 4.2, 8.7], 'dark')             # guard
    m.box([5.0, 3.6, 7.5], [5.6, 4.6, 8.5], 'trim'); m.box([10.4, 3.6, 7.5], [11.0, 4.6, 8.5], 'trim')
    m.box([6.9, 4.2, 7.6], [9.1, 10.4, 8.4], 'metal')            # blade
    m.box([7.75, 4.6, 7.45], [8.25, 9.8, 8.55], 'dark')          # ridge
    m.box([7.25, 10.4, 7.7], [8.75, 11.8, 8.3], 'metal')
    m.box([7.65, 11.8, 7.8], [8.35, 12.8, 8.2], 'metal')
    return m.json(weapon_display(0.8))

def greatsword():
    """A claymore: a long two-hand grip, a wide guard with drooping quillons, a broad long blade."""
    m = Model()
    m.box([6.9, -6.8, 6.9], [9.1, -4.8, 9.1], 'dark')            # pommel
    m.box([7.4, -7.2, 7.4], [8.6, -4.4, 8.6], 'gem')
    wrap(m, -4.8, 3.6, 1.7)
    m.box([6.8, 3.6, 6.8], [9.2, 4.6, 9.2], 'trim')              # collar
    m.box([2.6, 4.6, 7.2], [13.4, 5.8, 8.8], 'dark')             # guard
    m.box([1.6, 3.2, 7.4], [2.6, 5.4, 8.6], 'dark'); m.box([13.4, 3.2, 7.4], [14.4, 5.4, 8.6], 'dark')  # quillons
    m.box([1.4, 2.4, 7.5], [2.4, 3.2, 8.5], 'trim'); m.box([13.6, 2.4, 7.5], [14.6, 3.2, 8.5], 'trim')
    m.box([7.3, 4.4, 6.9], [8.7, 6.0, 9.1], 'gem')               # guard gem
    m.box([6.2, 5.8, 7.5], [9.8, 8.2, 8.5], 'metal')             # ricasso
    m.box([6.0, 8.2, 7.55], [10.0, 26.0, 8.45], 'metal')         # blade
    m.box([7.6, 8.8, 7.4], [8.4, 24.6, 8.6], 'dark')             # fuller
    m.box([6.4, 26.0, 7.6], [9.6, 27.6, 8.4], 'metal')
    m.box([7.0, 27.6, 7.65], [9.0, 28.8, 8.35], 'metal')
    m.box([7.6, 28.8, 7.75], [8.4, 29.6, 8.25], 'metal')
    return m.json(weapon_display(0.42))

def katana():
    """A katana: a cord-wrapped grip, a round tsuba, and a single-edged blade curving back to its point."""
    m = Model()
    m.box([7.3, -3.0, 7.3], [8.7, -2.2, 8.7], 'trim')            # kashira
    m.box([7.35, -2.2, 7.35], [8.65, 3.6, 8.65], 'dark')         # tsuka
    for y in (-1.6, -0.2, 1.2, 2.6):                             # the cord wrap's diamonds
        m.box([7.2, y, 7.2], [8.8, y + 0.6, 8.8], 'leather')
    m.box([5.6, 3.6, 6.4], [10.4, 4.2, 9.6], 'trim')             # tsuba, a squat disc
    m.box([6.2, 3.55, 5.8], [9.8, 4.25, 10.2], 'trim')
    m.box([7.2, 4.2, 7.2], [8.8, 5.0, 8.8], 'dark')              # habaki
    x = 7.05                                                     # the blade, stepping back as it rises
    for i in range(9):
        y0 = 5.0 + i * 2.1
        w = 1.9 - 0.04 * i
        m.box([x, y0, 7.65], [x + w, y0 + 2.1, 8.35], 'metal')
        m.box([x + w - 0.35, y0, 7.6], [x + w, y0 + 2.1, 8.4], 'dark')  # the thick back
        x += 0.18 + 0.03 * i
    m.box([x + 0.3, 23.9, 7.7], [x + 1.4, 25.2, 8.3], 'metal')   # kissaki
    return m.json(weapon_display(0.58))

def rapier():
    """A rapier: a swept hilt (a cup and a knuckle bow), a long grip, and a long thin blade."""
    m = Model()
    m.box([7.2, -3.0, 7.2], [8.8, -1.6, 8.8], 'dark')            # pommel
    m.box([7.55, -3.4, 7.55], [8.45, -2.6, 8.45], 'gem')
    m.box([7.35, -1.6, 7.35], [8.65, 3.4, 8.65], 'string')       # wire grip
    m.box([5.0, 3.4, 6.4], [11.0, 4.4, 9.6], 'metal')            # cup
    m.box([5.6, 4.4, 7.0], [10.4, 4.9, 9.0], 'trim')
    m.box([10.2, -1.4, 7.6], [10.9, 3.4, 8.4], 'dark')           # knuckle bow, down to the pommel
    m.box([8.8, -2.0, 7.6], [10.9, -1.4, 8.4], 'dark')
    m.box([3.0, 3.6, 7.6], [5.0, 4.2, 8.4], 'dark'); m.box([2.6, 3.0, 7.65], [3.2, 4.2, 8.35], 'dark')  # quillon
    m.box([7.5, 4.9, 7.6], [8.5, 22.0, 8.4], 'metal')            # blade
    m.box([7.65, 22.0, 7.7], [8.35, 25.0, 8.3], 'metal')
    m.box([7.8, 25.0, 7.8], [8.2, 26.2, 8.2], 'metal')
    return m.json(weapon_display(0.55))

def scythe():
    """A war scythe: a long snath with a side grip, the blade sweeping out and down from the top."""
    m = Model()
    ferrule(m, -6.4, 1.6, 1.0, 'dark')
    haft(m, -5.4, 22.6, 1.3)
    wrap(m, -3.6, 0.4, 1.7)
    m.box([8.6, 7.6, 7.5], [11.4, 8.6, 8.5], 'wood')             # the snath's side grip
    m.box([11.0, 7.0, 7.4], [12.0, 9.4, 8.6], 'leather')
    m.box([6.9, 20.4, 6.9], [9.1, 23.2, 9.1], 'dark')            # tang socket
    m.box([7.2, 23.2, 7.2], [8.8, 23.8, 8.8], 'gem')
    # The blade: out to -x in steps, curving down to its point.
    for (x0, x1, y0, y1) in [(5.0, 6.9, 20.6, 23.0), (2.4, 5.0, 20.0, 22.8), (-0.2, 2.4, 19.0, 22.2),
                             (-2.6, -0.2, 17.6, 21.2), (-4.4, -2.6, 15.8, 19.6), (-5.6, -4.4, 14.0, 17.4)]:
        m.box([x0, y0, 7.6], [x1, y1, 8.4], 'metal')
        m.box([x0, y0 - 0.5, 7.7], [x1, y0, 8.3], 'trim')        # honed edge underneath
    m.box([-6.2, 12.6, 7.7], [-5.6, 14.6, 8.3], 'metal')
    return m.json(weapon_display(0.44))

def mace():
    """A flanged mace: a short iron-shod haft and a head of six flanges round a spiked crown."""
    m = Model()
    m.box([7.1, -3.2, 7.1], [8.9, -2.0, 8.9], 'dark')
    haft(m, -2.0, 11.0, 1.4, 'dark')
    wrap(m, -1.6, 3.4, 1.9)
    m.box([6.9, 9.6, 6.9], [9.1, 10.6, 9.1], 'trim')
    m.box([6.6, 10.6, 6.6], [9.4, 16.6, 9.4], 'metal')           # core
    for (x0, z0, x1, z1) in [(4.2, 7.5, 6.6, 8.5), (9.4, 7.5, 11.8, 8.5), (7.5, 4.2, 8.5, 6.6), (7.5, 9.4, 8.5, 11.8)]:
        m.box([x0, 11.2, z0], [x1, 16.0, z1], 'metal')           # flanges
        m.box([x0 + (0.6 if x0 < 7 else 0), 12.2, z0 + (0.6 if z0 < 7 else 0)],
              [x1 - (0.6 if x1 > 9 else 0), 15.0, z1 - (0.6 if z1 > 9 else 0)], 'dark')
    m.box([7.3, 16.6, 7.3], [8.7, 17.8, 8.7], 'trim')            # crown
    m.box([7.65, 17.8, 7.65], [8.35, 19.2, 8.35], 'metal')       # spike
    m.box([7.4, 13.0, 9.35], [8.6, 14.2, 9.6], 'gem')
    return m.json(weapon_display(0.72))

def polearm():
    """A halberd: a long haft, a broad axe blade, a back hook and a spike on top."""
    m = Model()
    m.box([7.35, -9.0, 7.35], [8.65, -7.8, 8.65], 'dark')
    haft(m, -7.8, 24.0, 1.3)
    wrap(m, -2.0, 2.0, 1.7)
    wrap(m, 8.4, 10.8, 1.6)
    m.box([6.9, 18.0, 6.9], [9.1, 24.0, 9.1], 'dark')            # langets and socket
    m.box([7.0, 17.4, 7.0], [9.0, 18.0, 9.0], 'trim')
    # Axe blade on -x, a crescent.
    m.box([5.2, 18.6, 7.5], [6.9, 23.0, 8.5], 'metal')
    m.box([3.2, 17.6, 7.55], [5.2, 23.8, 8.45], 'metal')
    m.box([2.2, 17.0, 7.6], [3.2, 24.4, 8.4], 'metal')
    m.box([1.6, 17.4, 7.7], [2.2, 24.0, 8.3], 'trim')            # edge
    # Back hook on +x.
    m.box([9.1, 20.0, 7.6], [11.0, 21.4, 8.4], 'dark')
    m.box([11.0, 19.0, 7.7], [12.0, 20.8, 8.3], 'dark')
    # Top spike.
    m.box([7.3, 24.0, 7.5], [8.7, 27.4, 8.5], 'metal')
    m.box([7.6, 27.4, 7.65], [8.4, 29.0, 8.35], 'metal')
    m.box([7.4, 21.0, 6.7], [8.6, 22.2, 6.9], 'gem')
    return m.json(weapon_display(0.48))

def staff():
    """A battlestaff: a long shaft shod at both ends, rank bands at the hands, a stone set at the head."""
    m = Model()
    m.box([7.2, -10.0, 7.2], [8.8, -8.2, 8.8], 'metal')          # foot
    haft(m, -8.2, 22.0, 1.4)
    wrap(m, -2.2, 1.8, 1.8)
    ferrule(m, -2.8, 2.0, 0.6); ferrule(m, 1.8, 2.0, 0.6)
    wrap(m, 9.2, 12.0, 1.7)
    m.box([7.0, 20.8, 7.0], [9.0, 22.4, 9.0], 'trim')            # head cap
    for dx, dz in ((-1, 0), (1, 0), (0, -1), (0, 1)):            # prongs holding the stone
        m.box([7.6 + dx * 1.0, 22.4, 7.6 + dz * 1.0], [8.4 + dx * 1.0, 25.0, 8.4 + dz * 1.0], 'metal')
    m.box([7.1, 22.8, 7.1], [8.9, 24.6, 8.9], 'gem')
    return m.json(weapon_display(0.48))

def claws():
    """Katars: an H-frame grip with side bars along the forearm and a broad blade punching forward."""
    m = Model()
    for x0 in (5.6, 9.4):                                        # side bars
        m.box([x0, -2.6, 7.4], [x0 + 1.0, 4.4, 8.6], 'metal')
        m.box([x0, -3.2, 7.5], [x0 + 1.0, -2.6, 8.5], 'trim')
    m.box([6.6, 0.0, 7.5], [9.4, 0.8, 8.5], 'leather')           # cross grips
    m.box([6.6, 1.8, 7.5], [9.4, 2.6, 8.5], 'leather')
    m.box([5.4, 4.4, 7.3], [11.6, 5.4, 8.7], 'dark')             # the blade's base
    m.box([7.4, 4.5, 7.1], [8.6, 5.3, 8.9], 'gem')
    m.box([5.8, 5.4, 7.55], [10.2, 8.4, 8.45], 'metal')          # blade, tapering
    m.box([6.5, 8.4, 7.6], [9.5, 11.0, 8.4], 'metal')
    m.box([7.2, 11.0, 7.65], [8.8, 13.0, 8.35], 'metal')
    m.box([7.7, 13.0, 7.75], [8.3, 14.0, 8.25], 'metal')
    m.box([7.75, 5.8, 7.4], [8.25, 12.0, 8.6], 'dark')           # ridge
    return m.json(weapon_display(0.75))

# --- armour: small objects, front facing south (+z) ----------------------------------------------

def helmet():
    """A great helm: a rounded dome, a visor with eye slits, cheek guards and a rank crest."""
    m = Model()
    m.box([3.2, 3.0, 3.2], [12.8, 11.0, 12.8], 'metal')            # shell
    m.box([4.0, 11.0, 4.0], [12.0, 12.4, 12.0], 'metal')            # dome
    m.box([5.2, 12.4, 5.2], [10.8, 13.2, 10.8], 'metal')
    m.box([7.4, 3.0, 2.8], [8.6, 13.6, 13.2], 'trim')               # crest ridge
    m.box([7.6, 13.2, 4.6], [8.4, 14.2, 11.4], 'trim')
    m.box([2.9, 6.8, 12.8], [13.1, 8.2, 13.3], 'dark')              # visor brow
    m.box([4.2, 5.8, 12.85], [7.0, 6.6, 13.1], 'dark'); m.box([9.0, 5.8, 12.85], [11.8, 6.6, 13.1], 'dark')  # eye slits
    m.box([3.6, 2.2, 12.6], [12.4, 3.4, 13.2], 'dark')              # rim
    m.box([2.8, 2.2, 3.6], [3.2, 9.0, 12.6], 'dark'); m.box([12.8, 2.2, 3.6], [13.2, 9.0, 12.6], 'dark')  # cheeks
    m.box([7.3, 8.6, 13.0], [8.7, 10.0, 13.4], 'gem')               # brow gem
    for x in (5.0, 11.0):                                           # breaths
        m.box([x - 0.3, 3.8, 12.85], [x + 0.3, 5.0, 13.1], 'dark')
    return m.json(object_display(0.95))

def chestplate():
    """A cuirass with pauldrons, a rank-trimmed collar and a gem at the sternum."""
    m = Model()
    m.box([3.4, 1.4, 5.0], [12.6, 12.2, 11.0], 'metal')            # torso
    m.box([4.0, 2.4, 11.0], [12.0, 11.0, 11.8], 'metal')            # chest plate, swelling forward
    m.box([7.5, 2.6, 11.7], [8.5, 10.8, 12.1], 'dark')              # keel
    m.box([3.0, 0.4, 4.8], [13.0, 1.6, 11.2], 'dark')               # fauld
    m.box([5.0, 12.2, 5.6], [11.0, 13.2, 10.4], 'trim')             # collar
    m.box([6.0, 12.2, 10.0], [10.0, 12.8, 11.2], 'trim')
    for side in (-1, 1):                                            # pauldrons, layered lames
        x0, x1 = (0.6, 3.4) if side < 0 else (12.6, 15.4)
        m.box([x0, 9.2, 5.2], [x1, 12.4, 10.8], 'metal')
        m.box([x0 - 0.3 * (side < 0), 8.0, 5.6], [x1 + 0.3 * (side > 0), 9.2, 10.4], 'dark')
        m.box([x0, 7.0, 6.0], [x1, 8.0, 10.0], 'metal')
        m.box([x0 + 0.6, 12.4, 6.6], [x1 - 0.6, 12.9, 9.4], 'trim')
    m.box([7.1, 7.6, 11.8], [8.9, 9.4, 12.3], 'gem')
    return m.json(object_display(0.9))

def leggings():
    """Cuisses and greaves: a rank-buckled belt over two plated legs with knee cops."""
    m = Model()
    m.box([3.4, 11.2, 5.4], [12.6, 13.4, 10.6], 'dark')            # belt
    m.box([7.0, 11.4, 10.6], [9.0, 13.2, 11.0], 'trim')             # buckle
    m.box([7.5, 11.9, 11.0], [8.5, 12.7, 11.2], 'gem')
    m.box([3.8, 9.0, 5.6], [12.2, 11.2, 10.4], 'metal')             # hips
    for x0 in (3.8, 8.4):
        m.box([x0, 1.0, 6.0], [x0 + 3.8, 9.0, 10.0], 'metal')       # leg
        m.box([x0 - 0.2, 4.4, 9.6], [x0 + 4.0, 6.0, 10.6], 'trim')  # knee cop
        m.box([x0 + 1.2, 4.8, 10.6], [x0 + 2.6, 5.6, 10.9], 'dark')
        m.box([x0 - 0.2, 0.4, 5.8], [x0 + 4.0, 1.2, 10.2], 'dark')  # hem
    return m.json(object_display(0.95))

def boots():
    """A pair of sabatons: shafts, plated toes and rank-coloured cuffs."""
    m = Model()
    for x0 in (2.4, 9.0):
        m.box([x0, 1.4, 4.4], [x0 + 4.6, 8.6, 9.4], 'metal')        # shaft
        m.box([x0 - 0.2, 0.0, 4.0], [x0 + 4.8, 1.4, 12.6], 'dark')  # sole
        m.box([x0 + 0.2, 1.4, 9.4], [x0 + 4.4, 4.0, 12.2], 'metal') # foot
        m.box([x0 + 0.8, 1.4, 12.2], [x0 + 3.8, 3.2, 12.8], 'dark') # toe cap
        m.box([x0 - 0.3, 7.6, 4.1], [x0 + 4.9, 9.2, 9.7], 'trim')   # cuff
        m.box([x0 + 1.7, 5.0, 9.4], [x0 + 2.9, 6.2, 9.8], 'gem')    # buckle stud
    return m.json(object_display(0.95))

# --- armour by class (ArmorClass): icons picked by the "relicforge:armor_class" item property ---------
# Scale and plate keep the pieces above; cloth, leather, mail and heavy plate have their own.

def hood():
    """A cloth hood: a soft cowl round an open face, its point falling down the back, a rank hem."""
    m = Model()
    m.box([3.6, 3.0, 4.0], [12.4, 11.6, 12.0], 'cloth')           # cowl
    m.box([4.4, 11.6, 4.6], [11.6, 12.6, 11.4], 'cloth')
    m.box([4.6, 4.0, 11.8], [11.4, 10.2, 12.3], 'dark')           # the shadowed face
    m.box([3.4, 3.0, 11.8], [4.8, 11.2, 12.6], 'cloth'); m.box([11.2, 3.0, 11.8], [12.6, 11.2, 12.6], 'cloth')  # side folds
    m.box([4.6, 10.2, 11.9], [11.4, 11.4, 12.6], 'cloth')         # brow fold
    m.box([3.2, 1.6, 3.6], [12.8, 3.0, 12.6], 'cloth')            # mantle on the shoulders
    m.box([3.0, 1.2, 12.4], [13.0, 1.8, 12.8], 'trim')            # hem
    m.box([6.6, 9.6, 2.6], [9.4, 11.8, 4.0], 'cloth')             # the point, down the back
    m.box([7.0, 6.0, 1.8], [9.0, 9.6, 3.0], 'cloth')
    m.box([7.3, 4.2, 1.4], [8.7, 6.0, 2.2], 'trim')
    return m.json(object_display(0.87))

def robe():
    """A robe: a fitted bodice over a long skirt that flares to the hem, wide sleeves and a sash."""
    m = Model()
    m.box([4.6, 8.0, 5.4], [11.4, 14.0, 10.6], 'cloth')           # bodice
    m.box([4.0, 4.0, 5.0], [12.0, 8.0, 11.0], 'cloth')            # skirt, flaring
    m.box([3.4, 0.6, 4.4], [12.6, 4.0, 11.6], 'cloth')
    m.box([3.2, 0.0, 4.2], [12.8, 0.6, 11.8], 'trim')             # hem
    m.box([4.4, 7.4, 5.2], [11.6, 8.4, 10.8], 'trim')             # sash
    m.box([7.2, 3.6, 10.8], [8.8, 7.6, 11.4], 'trim')             # its tails
    m.box([6.0, 13.4, 9.8], [10.0, 14.4, 10.9], 'trim')           # collar
    m.box([7.4, 9.0, 10.6], [8.6, 13.4, 10.9], 'dark')            # front opening
    m.box([7.5, 11.0, 10.9], [8.5, 12.0, 11.2], 'gem')            # clasp
    for x0, x1 in ((1.6, 4.6), (11.4, 14.4)):                     # sleeves, wide at the wrist
        m.box([x0 + (0.8 if x0 < 4 else 0), 9.4, 6.0], [x1 - (0.8 if x1 > 12 else 0), 13.6, 10.0], 'cloth')
        m.box([x0, 6.4, 5.6], [x1, 9.4, 10.4], 'cloth')
        m.box([x0 - 0.1, 6.0, 5.5], [x1 + 0.1, 6.6, 10.5], 'trim')
    return m.json(object_display(0.82))

def trousers():
    """Cloth trousers: a wrapped sash at the waist, loose legs gathered at the ankle."""
    m = Model()
    m.box([3.8, 11.0, 5.6], [12.2, 13.2, 10.4], 'trim')           # sash
    m.box([9.0, 8.4, 10.3], [10.4, 11.2, 10.8], 'trim')           # knot tails
    m.box([4.0, 8.4, 5.8], [12.0, 11.0, 10.2], 'cloth')           # seat
    for x0 in (4.0, 8.4):
        m.box([x0 - 0.2, 3.0, 5.8], [x0 + 3.8, 8.4, 10.2], 'cloth')  # loose legs
        m.box([x0 + 0.2, 1.2, 6.2], [x0 + 3.4, 3.0, 9.8], 'cloth')
        m.box([x0 + 0.1, 0.6, 6.1], [x0 + 3.5, 1.2, 9.9], 'dark')    # gathered ankle
    return m.json(object_display(0.87))

def slippers():
    """Soft slippers with turned-up toes and a rank stitch round the opening."""
    m = Model()
    for x0 in (2.6, 9.2):
        m.box([x0, 0.0, 4.4], [x0 + 4.2, 2.8, 11.0], 'cloth')     # foot
        m.box([x0 + 0.2, 2.8, 4.4], [x0 + 4.0, 5.0, 8.4], 'cloth')  # heel and ankle
        m.box([x0 + 0.8, 1.0, 11.0], [x0 + 3.4, 2.6, 12.4], 'cloth')  # toe
        m.box([x0 + 1.3, 2.2, 12.0], [x0 + 2.9, 3.6, 13.0], 'cloth')  # turned up
        m.box([x0 - 0.1, 4.6, 4.3], [x0 + 4.3, 5.2, 8.5], 'trim')
        m.box([x0 - 0.1, 0.0, 4.3], [x0 + 4.3, 0.4, 11.1], 'dark')  # sole
    return m.json(object_display(0.87))

def cap():
    """A leather skullcap: a domed crown of panels, a stitched band and a brow flap."""
    m = Model()
    m.box([3.6, 4.0, 3.6], [12.4, 9.4, 12.4], 'hide')             # crown
    m.box([4.4, 9.4, 4.4], [11.6, 10.8, 11.6], 'hide')
    m.box([5.8, 10.8, 5.8], [10.2, 11.4, 10.2], 'hide')
    m.box([7.6, 4.0, 3.3], [8.4, 11.6, 12.7], 'string')           # seam over the top
    m.box([3.3, 4.0, 3.3], [12.7, 5.2, 12.7], 'leather')          # band
    for x in (5.0, 7.0, 9.0, 11.0):
        m.box([x - 0.25, 4.4, 12.65], [x + 0.25, 4.8, 12.9], 'string')  # stitches
    m.box([4.8, 3.4, 12.6], [11.2, 4.0, 13.2], 'trim')            # brow
    m.box([7.4, 7.0, 12.4], [8.6, 8.2, 12.8], 'gem')               # rivet
    return m.json(object_display(0.92))

def jerkin():
    """A leather jerkin: laced up the front, shoulder caps, a belt with a rank buckle."""
    m = Model()
    m.box([3.6, 1.4, 5.2], [12.4, 12.4, 10.8], 'hide')            # body
    m.box([4.2, 0.4, 5.6], [11.8, 1.4, 10.4], 'hide')             # skirt
    m.box([7.2, 2.6, 10.8], [8.8, 11.6, 11.0], 'dark')            # front opening
    for y in (3.4, 5.4, 7.4, 9.4):                                # laces
        m.box([6.6, y, 10.9], [9.4, y + 0.5, 11.2], 'string')
    m.box([3.4, 3.6, 5.0], [12.6, 5.0, 11.0], 'leather')          # belt
    m.box([7.0, 3.4, 11.0], [9.0, 5.2, 11.4], 'trim')             # buckle
    m.box([5.4, 12.4, 6.0], [10.6, 13.2, 10.0], 'leather')        # collar
    for x0, x1 in ((1.2, 3.6), (12.4, 14.8)):                     # shoulder caps
        m.box([x0, 9.4, 5.6], [x1, 12.6, 10.4], 'hide')
        m.box([x0 - 0.1, 9.0, 5.5], [x1 + 0.1, 9.6, 10.5], 'string')
    return m.json(object_display(0.82))

def breeches():
    """Leather breeches: a belt, fitted legs, stitched knee patches, rank-laced at the shin."""
    m = Model()
    m.box([3.4, 11.2, 5.4], [12.6, 13.0, 10.6], 'leather')        # belt
    m.box([7.0, 11.0, 10.6], [9.0, 13.2, 11.0], 'trim')           # buckle
    m.box([3.8, 9.0, 5.6], [12.2, 11.2, 10.4], 'hide')            # seat
    for x0 in (3.8, 8.4):
        m.box([x0, 0.6, 6.0], [x0 + 3.8, 9.0, 10.0], 'hide')       # leg
        m.box([x0 + 0.4, 4.2, 9.8], [x0 + 3.4, 6.4, 10.4], 'leather')  # knee patch
        m.box([x0 + 0.6, 4.4, 10.3], [x0 + 3.2, 4.7, 10.5], 'string')
        m.box([x0 + 1.5, 1.2, 9.9], [x0 + 2.3, 3.6, 10.2], 'trim')  # shin lacing
    return m.json(object_display(0.87))

def treads():
    """Soft leather boots: laced fronts, fold-down cuffs, thin soles."""
    m = Model()
    for x0 in (2.4, 9.0):
        m.box([x0, 0.8, 4.4], [x0 + 4.6, 7.6, 9.4], 'hide')        # shaft
        m.box([x0 + 0.2, 0.8, 9.4], [x0 + 4.4, 3.4, 12.2], 'hide')  # foot
        m.box([x0 - 0.2, 0.0, 4.2], [x0 + 4.8, 0.8, 12.4], 'leather')  # sole
        m.box([x0 - 0.3, 6.6, 4.1], [x0 + 4.9, 8.8, 9.7], 'leather')  # cuff
        for y in (2.4, 3.8, 5.2):                                   # laces
            m.box([x0 + 1.2, y, 9.35], [x0 + 3.4, y + 0.4, 9.7], 'string')
        m.box([x0 + 1.8, 7.0, 9.6], [x0 + 2.8, 8.0, 9.9], 'trim')
    return m.json(object_display(0.87))

def coif():
    """A mail coif: rings over the head and down on to the shoulders, open at the face."""
    m = Model()
    m.box([3.6, 4.0, 3.6], [12.4, 11.4, 12.4], 'mail')            # hood of rings
    m.box([4.6, 11.4, 4.6], [11.4, 12.4, 11.4], 'mail')
    m.box([4.6, 5.0, 12.2], [11.4, 10.2, 12.6], 'dark')           # face opening
    m.box([3.4, 4.4, 12.2], [4.8, 11.0, 12.8], 'mail'); m.box([11.2, 4.4, 12.2], [12.6, 11.0, 12.8], 'mail')
    m.box([4.6, 10.2, 12.2], [11.4, 11.2, 12.8], 'leather')       # brow strap
    m.box([7.4, 10.4, 12.8], [8.6, 11.0, 13.0], 'trim')
    m.box([2.6, 1.6, 3.0], [13.4, 4.0, 13.0], 'mail')             # the drape over the shoulders
    m.box([2.4, 1.0, 2.8], [13.6, 1.6, 13.2], 'trim')             # rank-ringed edge
    return m.json(object_display(0.87))

def mail_shirt():
    """A mail shirt: rings from collar to thigh, short sleeves, a leather belt."""
    m = Model()
    m.box([3.6, 0.6, 5.2], [12.4, 12.4, 10.8], 'mail')            # body
    m.box([3.2, 0.0, 4.8], [12.8, 0.6, 11.2], 'trim')             # hem
    m.box([3.4, 4.0, 5.0], [12.6, 5.2, 11.0], 'leather')          # belt
    m.box([7.2, 3.8, 11.0], [8.8, 5.4, 11.3], 'dark')             # buckle
    m.box([5.0, 12.4, 6.0], [11.0, 13.4, 10.0], 'mail')           # collar
    m.box([5.0, 13.4, 5.8], [11.0, 13.8, 10.2], 'trim')
    for x0, x1 in ((1.0, 3.6), (12.4, 15.0)):                     # sleeves
        m.box([x0, 7.4, 5.8], [x1, 12.0, 10.2], 'mail')
        m.box([x0 - 0.1, 7.0, 5.7], [x1 + 0.1, 7.6, 10.3], 'trim')
    m.box([7.4, 9.6, 10.8], [8.6, 10.8, 11.1], 'gem')
    return m.json(object_display(0.82))

def mail_leggings():
    """Mail leggings: chausses of rings tied to a belt, padded at the knee."""
    m = Model()
    m.box([3.4, 11.2, 5.4], [12.6, 13.0, 10.6], 'leather')        # belt
    m.box([7.2, 11.2, 10.6], [8.8, 13.0, 10.9], 'trim')
    m.box([3.8, 9.0, 5.6], [12.2, 11.2, 10.4], 'mail')
    for x0 in (3.8, 8.4):
        m.box([x0, 0.6, 6.0], [x0 + 3.8, 9.0, 10.0], 'mail')
        m.box([x0 + 0.4, 4.4, 9.8], [x0 + 3.4, 6.2, 10.5], 'hide')  # padded knee
        m.box([x0 - 0.1, 0.2, 5.9], [x0 + 3.9, 0.8, 10.1], 'trim')
    return m.json(object_display(0.87))

def mail_boots():
    """Mail boots: ringed shafts over leather soles and toes."""
    m = Model()
    for x0 in (2.4, 9.0):
        m.box([x0, 1.4, 4.4], [x0 + 4.6, 8.0, 9.4], 'mail')        # shaft
        m.box([x0 + 0.2, 1.4, 9.4], [x0 + 4.4, 3.8, 12.0], 'mail')  # foot
        m.box([x0 - 0.2, 0.0, 4.0], [x0 + 4.8, 1.4, 12.6], 'leather')  # sole
        m.box([x0 + 0.6, 1.4, 12.0], [x0 + 4.0, 3.0, 12.8], 'hide')  # toe
        m.box([x0 - 0.2, 7.6, 4.2], [x0 + 4.8, 8.6, 9.6], 'trim')  # top ring
        m.box([x0 - 0.2, 4.4, 4.2], [x0 + 4.8, 5.2, 9.6], 'leather')  # strap
    return m.json(object_display(0.87))

def greathelm():
    """A heavy greathelm: a flat-topped barrel, a cross of breaths, a rank crown ring and a crest fin."""
    m = Model()
    m.box([3.2, 1.6, 3.2], [12.8, 12.4, 12.8], 'metal')           # barrel
    m.box([3.6, 12.4, 3.6], [12.4, 13.2, 12.4], 'dark')           # flat top
    m.box([3.0, 11.6, 3.0], [13.0, 12.6, 13.0], 'trim')           # crown ring
    m.box([2.9, 1.2, 2.9], [13.1, 2.2, 13.1], 'dark')             # rim
    m.box([7.3, 1.6, 12.8], [8.7, 12.0, 13.4], 'dark')            # vertical ridge
    m.box([3.6, 7.2, 12.8], [12.4, 8.2, 13.2], 'dark')            # eye slit band
    m.box([4.2, 7.4, 13.15], [7.0, 8.0, 13.3], 'dark'); m.box([9.0, 7.4, 13.15], [11.8, 8.0, 13.3], 'dark')
    for y in (3.0, 4.4):                                          # breaths
        for x in (5.0, 10.0):
            m.box([x, y, 12.8], [x + 1.0, y + 0.6, 13.2], 'dark')
    m.box([7.5, 13.2, 4.0], [8.5, 15.2, 12.0], 'trim')            # crest fin
    m.box([7.6, 15.2, 5.6], [8.4, 15.8, 10.4], 'trim')
    m.box([7.4, 9.0, 13.2], [8.6, 10.2, 13.6], 'gem')
    return m.json(object_display(0.82))

def warplate():
    """Heavy warplate: a deep cuirass, a gorget, three-tier pauldrons and tiered faulds."""
    m = Model()
    m.box([3.2, 2.0, 4.6], [12.8, 12.0, 11.4], 'metal')           # body
    m.box([3.8, 3.0, 11.4], [12.2, 11.0, 12.4], 'metal')          # breastplate
    m.box([7.4, 3.2, 12.3], [8.6, 10.8, 12.8], 'dark')            # keel
    m.box([4.6, 12.0, 5.4], [11.4, 13.6, 10.6], 'dark')           # gorget
    m.box([5.0, 13.6, 5.8], [11.0, 14.2, 10.2], 'trim')
    for i, (y0, y1, g) in enumerate([(1.2, 2.0, 0.2), (0.4, 1.2, 0.4), (-0.4, 0.4, 0.6)]):  # faulds
        m.box([3.0 - g, y0, 4.4 - g * 0.5], [13.0 + g, y1, 11.6 + g * 0.5], 'dark' if i % 2 == 0 else 'metal')
    for side in (-1, 1):                                          # three-tier pauldrons
        for k, (y0, y1, out) in enumerate([(10.0, 13.4, 3.0), (8.4, 10.0, 3.4), (6.8, 8.4, 3.6)]):
            x0, x1 = (3.2 - out, 3.2) if side < 0 else (12.8, 12.8 + out)
            m.box([x0, y0, 4.8 - 0.2 * k], [x1, y1, 11.2 + 0.2 * k], 'metal' if k != 1 else 'dark')
        xr0, xr1 = (0.6, 3.0) if side < 0 else (13.0, 15.4)
        m.box([xr0, 13.4, 6.4], [xr1, 14.0, 9.6], 'trim')
    m.box([7.1, 6.8, 12.6], [8.9, 8.6, 13.0], 'gem')
    return m.json(object_display(0.77))

def cuisses():
    """Heavy cuisses: layered tassets, plated legs, big winged knee cops and shin plates."""
    m = Model()
    m.box([3.2, 11.0, 5.2], [12.8, 13.4, 10.8], 'dark')           # waist
    m.box([7.0, 11.2, 10.8], [9.0, 13.2, 11.2], 'trim')
    for x0, x1 in ((3.2, 7.8), (8.2, 12.8)):                      # tassets, two lames
        m.box([x0, 9.6, 10.6], [x1, 11.2, 11.2], 'metal')
        m.box([x0 + 0.2, 8.2, 10.8], [x1 - 0.2, 9.6, 11.3], 'metal')
    for x0 in (3.6, 8.4):
        m.box([x0, 0.6, 5.8], [x0 + 4.0, 9.6, 10.2], 'metal')      # leg
        m.box([x0 - 0.3, 4.2, 9.8], [x0 + 4.3, 6.4, 11.0], 'trim')  # knee cop
        m.box([x0 + 1.4, 4.6, 11.0], [x0 + 2.6, 6.0, 11.3], 'gem')
        m.box([(x0 - 1.0) if x0 < 6 else (x0 + 4.0), 4.4, 7.4], [x0 if x0 < 6 else (x0 + 5.0), 6.2, 10.0], 'metal')  # wing
        m.box([x0 + 0.4, 0.8, 10.0], [x0 + 3.6, 4.0, 10.6], 'dark')  # shin plate
    return m.json(object_display(0.87))

def solerets():
    """Heavy solerets: armoured shafts, segmented pointed toes, rank cuffs and spurs."""
    m = Model()
    for x0 in (2.2, 9.0):
        m.box([x0, 1.6, 4.2], [x0 + 4.8, 9.0, 9.6], 'metal')       # shaft
        m.box([x0 - 0.3, 8.4, 3.9], [x0 + 5.1, 9.6, 9.9], 'trim')  # cuff
        m.box([x0 - 0.2, 0.0, 3.8], [x0 + 5.0, 1.6, 11.6], 'dark')  # sole
        for k in range(3):                                          # segmented toe lames
            z0 = 9.6 + k * 1.2
            m.box([x0 + 0.3 + k * 0.4, 1.6, z0], [x0 + 4.5 - k * 0.4, 4.2 - k * 0.7, z0 + 1.2], 'metal' if k % 2 == 0 else 'dark')
        m.box([x0 + 1.8, 1.6, 13.2], [x0 + 3.0, 2.4, 14.2], 'metal')  # point
        m.box([x0 + 1.9, 2.6, 2.8], [x0 + 2.9, 3.4, 4.2], 'dark')  # spur
        m.box([x0 + 2.0, 2.2, 2.0], [x0 + 2.8, 3.8, 2.8], 'trim')
        m.box([x0 + 1.8, 5.6, 9.6], [x0 + 3.0, 6.8, 9.9], 'gem')
    return m.json(object_display(0.82))

# Slot -> class -> model. Scale and plate keep the slot's own model ("plate" is a copy of it, for the
# override list: the last override whose threshold the property reaches wins, so every class is named).
CLASSES = ['cloth', 'leather', 'chain', 'scale', 'plate', 'heavy']   # ArmorClass order; property = index + 1
CLASS_MODELS = {
    'helmet': {'cloth': hood, 'leather': cap, 'chain': coif, 'heavy': greathelm},
    'chestplate': {'cloth': robe, 'leather': jerkin, 'chain': mail_shirt, 'heavy': warplate},
    'leggings': {'cloth': trousers, 'leather': breeches, 'chain': mail_leggings, 'heavy': cuisses},
    'boots': {'cloth': slippers, 'leather': treads, 'chain': mail_boots, 'heavy': solerets},
}

def class_overrides(slot):
    out = []
    for i, c in enumerate(CLASSES):
        target = c if c in CLASS_MODELS[slot] else 'plate'
        out.append({'predicate': {'relicforge:armor_class': i + 1}, 'model': f'relicforge:item/artifact_{slot}_{target}'})
    return out

# --- trinkets ----------------------------------------------------------------------------------

def ring():
    """A signet band standing upright, a set stone on top in the rank's colour."""
    m = Model()
    r_out, r_in, depth = 5.0, 3.6, 2.6
    c = (8, 6.5)
    # A band of segments around a circle, alternately square and turned 45 degrees.
    n = 12
    for i in range(n):
        a = 2 * math.pi * i / n
        x = c[0] + math.cos(a) * (r_out + r_in) / 2
        y = c[1] + math.sin(a) * (r_out + r_in) / 2
        seg = 2 * math.pi * (r_out + r_in) / 2 / n + 0.35
        rot = ('z', 45, [x, y, 8]) if i % 3 == 1 else (('z', -45, [x, y, 8]) if i % 3 == 2 else None)
        m.cube([x, y, 8], [seg, r_out - r_in, depth], 'metal', rot)
    m.box([5.6, 10.6, 6.4], [10.4, 12.0, 9.6], 'trim')               # bezel
    m.box([6.4, 12.0, 7.0], [9.6, 13.8, 9.0], 'gem')                 # stone
    m.box([7.0, 13.8, 7.4], [9.0, 14.4, 8.6], 'gem')
    d = object_display(1.0)
    d['gui'] = {'rotation': [20, -25, 0], 'translation': [0, 1, 0], 'scale': [1.0, 1.0, 1.0]}
    return m.json(d)

def amulet():
    """A pendant on a short chain: a trimmed medallion framing a large stone."""
    m = Model()
    for i in range(7):                                               # chain, a V of links
        t = i / 6
        for side in (-1, 1):
            x = 8 + side * (5.5 - 4.6 * t)
            y = 15.0 - 5.6 * t
            rot = ('z', 45, [x, y, 8])
            m.cube([x, y, 8], [0.9, 0.9, 0.9], 'dark', rot)
    m.box([7.2, 8.6, 7.6], [8.8, 10.2, 8.4], 'dark')                 # bail
    m.box([4.0, 1.6, 7.3], [12.0, 8.6, 8.7], 'metal')                # medallion
    m.box([4.8, 0.8, 7.3], [11.2, 9.4, 8.7], 'metal')
    m.box([3.6, 3.0, 7.5], [12.4, 7.2, 8.5], 'trim')                 # frame
    m.box([5.6, 2.8, 8.7], [10.4, 7.4, 9.4], 'gem')                  # stone
    m.box([6.4, 2.2, 8.9], [9.6, 8.0, 9.6], 'gem')
    m.box([5.6, 2.8, 6.6], [10.4, 7.4, 7.3], 'dark')                 # backplate
    d = object_display(1.0)
    d['gui'] = {'rotation': [15, -20, 0], 'translation': [0, 0, 0], 'scale': [1.0, 1.0, 1.0]}
    return m.json(d)

def charm():
    """A talisman: a rune tablet turned to a diamond, framed in the rank's colour, a stone at its
    heart, hung from a cord with a tassel below."""
    m = Model()
    m.box([7.6, 13.4, 7.7], [8.4, 15.6, 8.3], 'string')              # cord
    m.box([6.4, 15.2, 7.7], [9.6, 15.9, 8.3], 'string')
    m.box([7.1, 12.4, 7.4], [8.9, 13.6, 8.6], 'trim')                # cap
    piv = [8, 7.6, 8]
    m.box([4.4, 4.0, 7.3], [11.6, 11.2, 8.7], 'trim', ('z', 45, piv))   # frame
    m.box([4.9, 4.5, 8.7], [11.1, 10.7, 9.0], 'metal', ('z', 45, piv))  # face
    m.box([4.9, 4.5, 7.0], [11.1, 10.7, 7.3], 'dark', ('z', 45, piv))   # back
    for (x0, y0, x1, y1) in [(5.6, 5.2, 10.4, 5.8), (5.6, 9.4, 10.4, 10.0), (5.6, 5.8, 6.2, 9.4), (9.8, 5.8, 10.4, 9.4)]:
        m.box([x0, y0, 9.0], [x1, y1, 9.2], 'dark', ('z', 45, piv))     # rune ring
    m.box([6.9, 6.5, 9.0], [9.1, 8.7, 9.7], 'gem', ('z', 45, piv))      # stone
    m.box([7.3, 1.6, 7.6], [8.7, 2.8, 8.4], 'trim')                  # tassel knot
    for dx in (-0.6, 0.0, 0.6):
        m.box([7.75 + dx, -0.6, 7.75], [8.25 + dx, 1.6, 8.25], 'string')
    d = object_display(1.0)
    d['gui'] = {'rotation': [15, -20, 0], 'translation': [0, 0, 0], 'scale': [1.0, 1.0, 1.0]}
    return m.json(d)

# --- write ------------------------------------------------------------------------------------

MODELS = {
    'helmet': helmet, 'chestplate': chestplate, 'leggings': leggings, 'boots': boots,
    'blade': blade, 'battleaxe': battleaxe, 'hammer': hammer, 'spear': spear,
    'dagger': dagger, 'greatsword': greatsword, 'katana': katana, 'rapier': rapier, 'scythe': scythe,
    'mace': mace, 'polearm': polearm, 'staff': staff, 'claws': claws,
    'pickaxe': pickaxe, 'shovel': shovel, 'hatchet': hatchet, 'hoe': hoe, 'awl': awl,
    'ring': ring, 'amulet': amulet, 'charm': charm,
}

def write(name, model):
    resolve(model.get('elements', []))
    with open(f'{MOD}/{name}.json', 'w') as f:
        f.write(json.dumps(model, indent=1) + '\n')

if __name__ == '__main__':
    for kind, fn in MODELS.items():
        model = fn()
        if kind in CLASS_MODELS:
            write(f'artifact_{kind}_plate', model)
            for c, cfn in CLASS_MODELS[kind].items(): write(f'artifact_{kind}_{c}', cfn())
            model = dict(model, overrides=class_overrides(kind))
        write(f'artifact_{kind}', model)
    bow = bow_model(0)
    bow['overrides'] = [
        {'predicate': {'pulling': 1}, 'model': 'relicforge:item/artifact_bow_pulling_0'},
        {'predicate': {'pulling': 1, 'pull': 0.65}, 'model': 'relicforge:item/artifact_bow_pulling_1'},
        {'predicate': {'pulling': 1, 'pull': 0.9}, 'model': 'relicforge:item/artifact_bow_pulling_2'}]
    write('artifact_bow', bow)
    for i in range(3):
        write(f'artifact_bow_pulling_{i}', bow_model(i + 1))
    print('ok')
