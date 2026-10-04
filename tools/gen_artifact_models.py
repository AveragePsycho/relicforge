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

for name, fn in [('metal', metal), ('dark', dark), ('trim', trim), ('gem', gem), ('wood', wood),
                 ('leather', leather), ('string', string), ('fletch', fletch)]:
    tex(name, fn)

TINT = {'metal': 0, 'dark': 0, 'trim': 1, 'gem': 1}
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
    'pickaxe': pickaxe, 'shovel': shovel, 'hatchet': hatchet, 'hoe': hoe,
    'ring': ring, 'amulet': amulet, 'charm': charm,
}

def write(name, model):
    resolve(model.get('elements', []))
    with open(f'{MOD}/{name}.json', 'w') as f:
        f.write(json.dumps(model, indent=1) + '\n')

if __name__ == '__main__':
    for kind, fn in MODELS.items():
        write(f'artifact_{kind}', fn())
    bow = bow_model(0)
    bow['overrides'] = [
        {'predicate': {'pulling': 1}, 'model': 'relicforge:item/artifact_bow_pulling_0'},
        {'predicate': {'pulling': 1, 'pull': 0.65}, 'model': 'relicforge:item/artifact_bow_pulling_1'},
        {'predicate': {'pulling': 1, 'pull': 0.9}, 'model': 'relicforge:item/artifact_bow_pulling_2'}]
    write('artifact_bow', bow)
    for i in range(3):
        write(f'artifact_bow_pulling_{i}', bow_model(i + 1))
    print('ok')
