"""Generates the 3D models for conjured forms. Run from the repo root: python tools/gen_conjured_models.py

Every form is built from cuboids, like a block model, and textured from a small set of material
textures (wood, leather, iron, gold, stone, and the conjured "glow" material). Glow parts use
tintindex 1, so they take the relic's own colour (see client.RelicItemColors), and are full-bright
(forge_data light 15) so the conjured part of a weapon glows in the dark.

Long weapons are modelled upright and laid on the diagonal by their display transforms (the same
pose as vanilla's handheld swords), so they sit in the hand exactly like a sword; the bow is laid
the way vanilla's bow sprite points. Devices and structures are little block-like objects shown
with the block display transforms.
"""
import json, math, os, random
from PIL import Image
import sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
TEX = f'{ROOT}/textures/item/conjured'
MOD = f'{ROOT}/models/item'
os.makedirs(TEX, exist_ok=True); os.makedirs(MOD, exist_ok=True)

# --- material textures ------------------------------------------------------------------------

rng = random.Random(7)

def clamp(v): return max(0, min(255, int(v)))

def tex(name, fn):
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            r, g, b = fn(x, y)
            im.putpixel((x, y), (clamp(r), clamp(g), clamp(b), 255))
    path = f'{TEX}/{name}.png'
    # Only rewrite a texture whose pixels changed, so a rerun doesn't churn every PNG's encoding.
    if os.path.exists(path) and Image.open(path).convert('RGBA').tobytes() == im.tobytes(): return
    im.save(path)

def noise(a): return rng.uniform(-a, a)

def wood(x, y):
    grain = 10 * math.sin(x * 1.7 + math.sin(y * 0.4) * 1.5) + noise(6)
    ring = -14 if (x + (y // 5)) % 5 == 0 else 0
    return 112 + grain + ring, 78 + grain * 0.8 + ring, 52 + grain * 0.5 + ring

def leather(x, y):
    band = -18 if (x + y) % 4 == 0 else (10 if (x + y) % 4 == 2 else 0)
    n = noise(5)
    return 84 + band + n, 52 + band * 0.7 + n, 44 + band * 0.6 + n

def iron(x, y):
    edge = 18 if y in (0, 15) or x in (0, 15) else 0
    scratch = 10 if (x * 3 + y * 7) % 11 == 0 else 0
    n = noise(6)
    v = 128 + edge + scratch + n
    return v, v, v + 10

def gold(x, y):
    hi = 30 if (x + y) % 7 == 0 else 0
    n = noise(8)
    return 214 + hi + n, 168 + hi + n, 62 + n

def stone(x, y):
    mortar = -26 if y % 8 == 7 or (x + (8 if (y // 8) % 2 else 0)) % 16 == 15 else 0
    n = noise(12)
    return 112 + mortar + n, 106 + mortar + n, 98 + mortar + n

def glow(x, y):
    # Bright, softly mottled greyscale: the tint gives it the relic's colour. Kept near white because
    # glow faces take the face shading, which already darkens their sides.
    swirl = 16 * math.sin((x + y * 0.6) * 0.9) * math.cos((y - x * 0.3) * 0.7)
    v = 230 + swirl + noise(8)
    return v, v, v

def core(x, y):
    v = 245 + noise(8)
    return v, v, v

def string(x, y):
    v = 225 + noise(10)
    return v, v, v

def dark(x, y):
    n = noise(5)
    return 46 + n, 42 + n, 52 + n

for name, fn in [('wood', wood), ('leather', leather), ('iron', iron), ('gold', gold), ('stone', stone),
                 ('glow', glow), ('core', core), ('string', string), ('dark', dark)]:
    tex(name, fn)

# Floor materials (Backrooms floor relics): the plain stuff the levels are made of.
def paint(x, y):            # safety yellow (wheel clamps)
    n = noise(8); chip = -60 if (x * 5 + y * 3) % 23 == 0 else 0
    return 232 + n + chip, 186 + n + chip, 34 + n * 0.5

def red(x, y):              # life ring red, room-key fob red
    n = noise(8)
    return 188 + n, 38 + n * 0.5, 34 + n * 0.5

def white(x, y):            # tile and enamel white
    grout = -30 if x % 8 == 7 or y % 8 == 7 else 0
    n = noise(5)
    return 228 + n + grout, 230 + n + grout, 226 + n + grout

def skin(x, y):             # mannequin fibreglass
    n = noise(5); sheen = 10 if (x + y) % 9 == 0 else 0
    return 214 + n + sheen, 196 + n + sheen, 178 + n + sheen

def cloth(x, y):            # book cloth, bottle green
    weave = 8 if (x + y) % 2 == 0 else -8
    n = noise(5)
    return 46 + weave + n, 88 + weave + n, 62 + weave + n

def marble(x, y):
    vein = -46 if abs(math.sin(x * 0.6 + y * 0.35) * 6 - (y % 6)) < 0.7 else 0
    n = noise(6)
    return 222 + vein + n, 218 + vein + n, 210 + vein + n

def paper(x, y):            # page edges
    line = -24 if y % 2 == 0 else 0
    n = noise(4)
    return 236 + line + n, 226 + line + n, 196 + line + n

def fibre(x, y):            # Nether/End step 7: strand fibre, grey with a twist running through it
    twist = -18 if (x + y) % 4 == 0 else 0
    n = noise(6)
    return 168 + twist + n, 172 + twist + n, 182 + twist + n

for name, fn in [('paint', paint), ('red', red), ('white', white), ('skin', skin), ('cloth', cloth),
                 ('marble', marble), ('paper', paper), ('fibre', fibre)]:
    tex(name, fn)

GLOWING = {'glow', 'core'}

# --- model building ---------------------------------------------------------------------------

class Model:
    def __init__(self):
        self.elements = []
        self.used = set()

    def box(self, frm, to, mat, rot=None, faces=None):
        """A cuboid from frm to to (model units, 16 = one block). rot = (axis, angle, origin)."""
        frm = [round(v, 3) for v in frm]; to = [round(v, 3) for v in to]
        dx, dy, dz = (to[i] - frm[i] for i in range(3))
        self.used.add(mat)
        el = {'from': frm, 'to': to, 'faces': {}}
        if rot:
            axis, angle, origin = rot
            el['rotation'] = {'angle': angle, 'axis': axis, 'origin': [round(v, 3) for v in origin]}
        # Faces sample a patch of the material the size of the face (wrapping within 16x16).
        sizes = {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy), 'west': (dz, dy), 'up': (dx, dz), 'down': (dx, dz)}
        for face, (w, h) in sizes.items():
            if faces and face not in faces: continue
            w, h = max(0.5, min(16, w)), max(0.5, min(16, h))
            u0 = (frm[0] * 3 + frm[2] * 5) % max(0.01, 16 - w)
            v0 = (frm[1] * 7) % max(0.01, 16 - h)
            f = {'uv': [round(u0, 2), round(v0, 2), round(u0 + w, 2), round(v0 + h, 2)], 'texture': '#' + mat}
            if mat in GLOWING: f['tintindex'] = 1
            el['faces'][face] = f
        if mat in GLOWING:
            el['shade'] = False
            el['forge_data'] = {'block_light': 15, 'sky_light': 15}
        self.elements.append(el)
        return self

    def json(self, display):
        return {
            'credit': 'Relic Forge, generated by tools/gen_conjured_models.py',
            'textures': {m: f'relicforge:item/conjured/{m}' for m in sorted(self.used)} | {'particle': 'relicforge:item/conjured/glow'},
            'elements': self.elements,
            'display': display,
        }

def cube(m, cx, cy, cz, sx, sy, sz, mat, rot=None):
    m.box([cx - sx / 2, cy - sy / 2, cz - sz / 2], [cx + sx / 2, cy + sy / 2, cz + sz / 2], mat, rot)

# --- display transforms -----------------------------------------------------------------------

def with_z(d, dz):
    out = {}
    for k, v in d.items():
        v = json.loads(json.dumps(v))
        # Minecraft negates a left-hand transform's y and z turns, so the left hand turns the other way.
        r = v.setdefault('rotation', [0, 0, 0]); r[2] += -dz if k.endswith('lefthand') else dz
        out[k] = v
    return out

# Vanilla handheld (swords, axes) and generated item transforms, extended with gui/ground/fixed.
HANDHELD = {
    'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
}

def weapon_display(gui_scale=0.72, gui_tilt=(15, 30), gui_shift=(0, 0)):
    """Upright weapon laid on the sword diagonal. The GUI view turns it a little so its depth shows."""
    d = with_z(HANDHELD, -45)
    d['gui'] = {'rotation': [gui_tilt[0], gui_tilt[1], -45], 'translation': [gui_shift[0], gui_shift[1], 0], 'scale': [gui_scale] * 3}
    return d

BOW = {
    'thirdperson_righthand': {'rotation': [-80, 260, -40], 'translation': [-1, -2, 2.5], 'scale': [0.9, 0.9, 0.9]},
    'thirdperson_lefthand': {'rotation': [-80, -280, 40], 'translation': [-1, -2, 2.5], 'scale': [0.9, 0.9, 0.9]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
}

def bow_display():
    # Modelled with the arrow pointing +x. Vanilla's bow poses (and its draw animation) are built for
    # a sprite whose arrow points up and to the LEFT, so the model is turned 135 degrees to match:
    # drawn, the arrow then runs straight down the extended arm. In third person it's shifted forward
    # and in toward the body so the grip sits in the hand.
    d = with_z(BOW, 135)
    for k in ('thirdperson_righthand', 'thirdperson_lefthand'):
        d[k]['translation'] = [-0.5, -2.5, 0]   # grip (the model's pivot) in the fist: in a little, forward, level with the hand
    d['gui'] = {'rotation': [15, -30, 45], 'translation': [1, 1, 0], 'scale': [0.8, 0.8, 0.8]}
    return d

def bow_idle_display():
    """At rest in first person the bow stands upright with its arrow line pointing ahead (slightly
    in toward the crosshair). While drawing, the pulling models keep vanilla's poses, which the
    draw animation is built around."""
    d = bow_display()
    d['firstperson_righthand'] = {'rotation': [0, 100, 0], 'translation': [0, 2, 0], 'scale': [0.68, 0.68, 0.68]}
    d['firstperson_lefthand'] = {'rotation': [0, -100, 0], 'translation': [0, 2, 0], 'scale': [0.68, 0.68, 0.68]}
    return d

BLOCKISH = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.625, 0.625, 0.625]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.25, 0.25, 0.25]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.6, 0.6, 0.6]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
    'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
    'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
}

def device_display(scale=1.0):
    d = json.loads(json.dumps(BLOCKISH))
    if scale != 1.0:
        for k in d: d[k]['scale'] = [round(s * scale, 3) for s in d[k]['scale']]
    return d

# A worn-in-hand object (gauntlet, shield) held upright in front, bigger than a block.
HELD = {
    'gui': {'rotation': [20, 200, 0], 'translation': [0, 0, 0], 'scale': [0.7, 0.7, 0.7]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.35, 0.35, 0.35]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.7, 0.7, 0.7]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [0, 90, 0], 'translation': [0, 1, 1], 'scale': [0.6, 0.6, 0.6]},
    'thirdperson_lefthand': {'rotation': [0, 90, 0], 'translation': [0, 1, 1], 'scale': [0.6, 0.6, 0.6]},
    'firstperson_righthand': {'rotation': [0, 180, 5], 'translation': [-1, 1, 0], 'scale': [0.55, 0.55, 0.55]},
    'firstperson_lefthand': {'rotation': [0, 180, -5], 'translation': [-1, 1, 0], 'scale': [0.55, 0.55, 0.55]},
}

# --- wielded ----------------------------------------------------------------------------------
# Upright weapons: x = 8, z = 8 is the axis; y runs pommel (low) to tip (high). Grip near y 0..4.

def haft(m, bottom, top, mat='wood', w=1.5):
    m.box([8 - w / 2, bottom, 8 - w / 2], [8 + w / 2, top, 8 + w / 2], mat)

def grip(m, bottom, top, w=2.0):
    m.box([8 - w / 2, bottom, 8 - w / 2], [8 + w / 2, top, 8 + w / 2], 'leather')

def bevel_blade(m, x0, x1, y0, y1, z0, z1, edge=0.6):
    """A flat blade: full thickness in the middle, its outer {edge} on each side thinned to half,
    so the shading picks out a ground edge along both sides."""
    t = (z1 - z0) / 4
    m.box([x0 + edge, y0, z0], [x1 - edge, y1, z1], 'glow')
    m.box([x0, y0, z0 + t], [x0 + edge, y1, z1 - t], 'glow')
    m.box([x1 - edge, y0, z0 + t], [x1, y1, z1 - t], 'glow')

def blade():
    m = Model()
    m.box([7, -2.5, 7], [9, -0.5, 9], 'gold')              # pommel
    m.box([7.5, -3, 7.5], [8.5, -2.5, 8.5], 'gold')
    grip(m, -0.5, 4, 1.6)
    m.box([4.5, 4, 7], [11.5, 5.25, 9], 'gold')            # crossguard
    m.box([4, 4.25, 7.25], [4.5, 5, 8.75], 'gold'); m.box([11.5, 4.25, 7.25], [12, 5, 8.75], 'gold')
    bevel_blade(m, 6.6, 9.4, 5.25, 17.5, 7.5, 8.5)          # blade
    m.box([7.5, 5.25, 7.25], [8.5, 17, 8.75], 'core')       # raised fuller
    m.box([7.25, 17.5, 7.6], [8.75, 19, 8.4], 'glow')       # tip
    m.box([7.65, 19, 7.75], [8.35, 20, 8.25], 'glow')
    return m.json(weapon_display())

def greataxe():
    m = Model()
    m.box([7, -4, 7], [9, -2.5, 9], 'iron')
    haft(m, -2.5, 19.5)
    grip(m, -1, 4)
    m.box([6.5, 13, 6.6], [9.5, 17.5, 9.4], 'iron')        # socket
    # Bearded double-bit head: the cutting bit sweeps out to the left, a spike to the right.
    # The bit fans out from the socket to a tall curved edge.
    m.box([5, 13, 7.35], [6.5, 17, 8.65], 'glow')
    m.box([3.5, 12, 7.4], [5, 18, 8.6], 'glow')
    m.box([2, 10.5, 7.45], [3.5, 19.5, 8.55], 'glow')
    m.box([0.5, 9, 7.55], [2, 21, 8.45], 'glow')
    m.box([-0.5, 9.5, 7.7], [0.5, 20.5, 8.3], 'core')      # honed edge
    m.box([0.25, 8, 7.65], [1.5, 9, 8.35], 'core'); m.box([0.25, 21, 7.65], [1.5, 22, 8.35], 'core')  # horns
    m.box([9.5, 14, 7.5], [12, 16.5, 8.5], 'glow')         # back spike
    m.box([12, 14.6, 7.7], [13.5, 15.9, 8.3], 'core')
    m.box([7.5, 19.5, 7.5], [8.5, 21.5, 8.5], 'iron')      # top spike
    return m.json(weapon_display())

def hammer():
    m = Model()
    m.box([6.75, -4, 6.75], [9.25, -2.5, 9.25], 'iron')
    haft(m, -2.5, 15, w=1.75)
    grip(m, -1, 4, 2.2)
    m.box([7, 13, 7], [9, 14, 9], 'iron')
    m.box([3, 14, 5.5], [13, 20, 10.5], 'iron')             # head
    m.box([2, 13.5, 5], [3, 20.5, 11], 'glow')              # striking faces
    m.box([13, 13.5, 5], [14, 20.5, 11], 'glow')
    m.box([1.5, 15, 6.5], [2, 19, 9.5], 'core'); m.box([14, 15, 6.5], [14.5, 19, 9.5], 'core')
    m.box([6.5, 13.75, 5.25], [9.5, 20.25, 10.75], 'glow')  # rune band
    m.box([7.5, 20, 7.5], [8.5, 21, 8.5], 'iron')
    return m.json(weapon_display(0.7))

def spear():
    """A long war spear: well over twice a sword's reach in hand, as its +1.5 reach suggests."""
    m = Model()
    m.box([7.25, -8, 7.25], [8.75, -6.75, 8.75], 'iron')    # butt spike
    m.box([7.6, -9, 7.6], [8.4, -8, 8.4], 'iron')
    haft(m, -6.75, 24.5, w=1.2)
    grip(m, -1, 3.5, 1.7)
    grip(m, 9, 11, 1.6)                                     # second grip for the off hand
    m.box([7, 24, 7], [9, 25.25, 9], 'gold')                # collar
    m.box([7.2, 25.25, 7.2], [8.8, 25.75, 8.8], 'iron')
    m.box([6.5, 25.75, 7.5], [9.5, 28.25, 8.5], 'glow')     # leaf head
    m.box([7, 28.25, 7.5], [9, 30.25, 8.5], 'glow')
    m.box([7.5, 30.25, 7.6], [8.5, 31.75, 8.4], 'glow')
    m.box([7.6, 25.75, 7.25], [8.4, 30.75, 8.75], 'core')   # ridge
    m.box([5.75, 25.75, 7.7], [6.5, 26.75, 8.3], 'glow'); m.box([9.5, 25.75, 7.7], [10.25, 26.75, 8.3], 'glow')
    m.box([6.6, 22.5, 7.8], [9.4, 23.25, 8.2], 'leather')   # pennant tie
    return m.json(weapon_display(0.5))

def javelin():
    """A light throwing spear: a long narrow bodkin head, fletched fins at the butt."""
    m = Model()
    m.box([6.75, -2.5, 7.75], [9.25, 0.5, 8.25], 'glow')    # fins
    m.box([7.75, -2.5, 6.75], [8.25, 0.5, 9.25], 'glow')
    m.box([7.3, -3, 7.3], [8.7, -2.5, 8.7], 'iron')
    haft(m, -2.5, 15, w=1.1)
    grip(m, 5, 8, 1.5)
    m.box([7.25, 14.5, 7.25], [8.75, 16, 8.75], 'iron')     # socket
    m.box([7.05, 15, 7.05], [8.95, 15.5, 8.95], 'gold')
    tiers = [(16, 17.5, 1.5), (17.5, 20, 1.2), (20, 22, 0.85), (22, 23.5, 0.5), (23.5, 24.5, 0.25)]
    for (y0, y1, hw) in tiers:
        m.box([8 - hw, y0, 8 - min(hw, 0.6)], [8 + hw, y1, 8 + min(hw, 0.6)], 'glow')
    m.box([7.7, 16, 7.25], [8.3, 22.5, 8.75], 'core')       # ridge
    return m.json(weapon_display(0.66))

def harpoon():
    """A whaler's harpoon: a broad barbed head with two swept-back flukes, a line ring at the butt
    with a few turns of rope."""
    m = Model()
    m.box([7.4, -3.5, 7.4], [8.6, -2.5, 8.6], 'iron')        # butt cap
    haft(m, -2.5, 15, w=1.2)
    grip(m, 1, 4, 1.6)
    for y in (6.5, 7.25, 8):                                 # line wound on the shaft
        m.box([7.2, y, 7.2], [8.8, y + 0.5, 8.8], 'string')
    m.box([8.6, 7.5, 7.6], [10.6, 8.25, 8.4], 'iron')        # line ring
    m.box([10.6, 6.25, 7.6], [11.35, 9.5, 8.4], 'iron')
    m.box([8.6, 9, 7.6], [10.6, 9.75, 8.4], 'iron')
    m.box([7.25, 14.5, 7.25], [8.75, 16.5, 8.75], 'iron')   # socket
    m.box([7.5, 16.5, 7.5], [8.5, 17.5, 8.5], 'iron')        # neck
    tiers = [(17.5, 19, 1.8), (19, 20.5, 1.4), (20.5, 22, 0.9), (22, 23.25, 0.45)]
    for (y0, y1, hw) in tiers:
        m.box([8 - hw, y0, 7.6], [8 + hw, y1, 8.4], 'glow')
    m.box([7.75, 17.5, 7.4], [8.25, 22, 8.6], 'core')
    m.box([5.6, 17, 7.65], [10.4, 17.75, 8.35], 'glow')      # the flukes' crossbar under the head
    # Flukes: barbs hanging back from the head's shoulders, tipped out.
    for sx in (-1, 1):
        x = 8 + sx * 1.4
        m.box([min(x, x + sx * 1.0), 15, 7.65], [max(x, x + sx * 1.0), 17, 8.35], 'glow')
        m.box([min(x + sx * 0.8, x + sx * 1.5), 13.75, 7.7], [max(x + sx * 0.8, x + sx * 1.5), 15.5, 8.3], 'core')
    return m.json(weapon_display(0.66))

def bow_model(pull):
    """Arrow points +x. Grip at x 9; limbs sweep back to tips at x ~4 (further when drawn)."""
    m = Model()
    flex = [0, 0.4, 0.9, 1.4][pull]                        # how far drawn limbs bend back
    m.box([8.5, 6.25, 7.25], [10.5, 9.75, 8.75], 'leather')  # grip
    segs = [(8.25, 9.75, 9.75, 12), (7.25, 11.75, 8.75, 13.75), (5.75, 13.5, 7.5, 15), (4.25 - flex, 14.75, 6, 16.25)]
    for i, (x0, y0, x1, y1) in enumerate(segs):
        s = flex * (i / 3)
        mat = 'glow' if i < 3 else 'core'
        # Segments overlap generously so the limb reads as one curve at any draw.
        m.box([x0 - s - 0.4, y0 - 0.3, 7.4], [x1 - s + 0.3, y1 + 0.3, 8.6], mat)
        m.box([x0 - s - 0.4, 16 - y1 - 0.3, 7.4], [x1 - s + 0.3, 16 - y0 + 0.3, 8.6], mat)
    tip = 4.75 - flex
    if pull == 0:
        m.box([tip - 0.15, 0.25, 7.9], [tip + 0.15, 15.75, 8.1], 'string')
    else:
        nock = [None, 3.0, 1.75, 0.75][pull]
        # Each half of the string runs from a tip to the nock; drawn with stepped segments.
        steps = 6
        for half in (1, -1):
            for k in range(steps):
                t0, t1 = k / steps, (k + 1) / steps
                x = tip + (nock - tip) * (t0 + t1) / 2
                ya = 8 + half * (7.75 * (1 - t0)); yb = 8 + half * (7.75 * (1 - t1))
                m.box([x - 0.2, min(ya, yb), 7.9], [x + 0.2, max(ya, yb), 8.1], 'string')
        # The conjured bolt, nocked.
        m.box([nock, 7.7, 7.7], [nock + 10.5, 8.3, 8.3], 'glow')
        m.box([nock + 10.5, 7.4, 7.6], [nock + 12, 8.6, 8.4], 'core')
        m.box([nock, 7.25, 7.9], [nock + 2, 8.75, 8.1], 'glow')
    # Centre the grip on the model's pivot, so the hand closes on the grip in every pose.
    for el in m.elements:
        el['from'][0] = round(el['from'][0] - 1.5, 3); el['to'][0] = round(el['to'][0] - 1.5, 3)
    return m.json(bow_display() if pull else bow_idle_display())

def chakram():
    m = Model()
    c = 8
    # Two square rings, one turned 45 degrees: an eight-pointed bladed wheel.
    for rot in (None, ('z', 45, [8, 8, 8])):
        m.box([2.5, 12, 7.25], [13.5, 13.5, 8.75], 'glow', rot)
        m.box([2.5, 2.5, 7.25], [13.5, 4, 8.75], 'glow', rot)
        m.box([2.5, 4, 7.25], [4, 12, 8.75], 'glow', rot)
        m.box([12, 4, 7.25], [13.5, 12, 8.75], 'glow', rot)
    m.box([4, 7.25, 7.4], [12, 8.75, 8.6], 'leather')       # grip bar across the middle
    m.box([6.75, 6.75, 7], [9.25, 9.25, 9], 'gold')         # hub
    m.box([7.25, 7.25, 6.75], [8.75, 8.75, 9.25], 'core')
    d = json.loads(json.dumps(HANDHELD))
    d['gui'] = {'rotation': [25, -25, 0], 'translation': [0, 0, 0], 'scale': [0.9, 0.9, 0.9]}
    return m.json(d)

def shield(blocking=False):
    """A heater shield facing south (+z), its strap behind."""
    m = Model()
    m.box([2, 5, 8], [14, 16, 9.5], 'glow')                 # face
    m.box([3, 2.5, 8], [13, 5, 9.5], 'glow')
    m.box([5, 0.5, 8], [11, 2.5, 9.5], 'glow')
    m.box([1.25, 15.5, 7.75], [14.75, 16.75, 9.75], 'iron')  # rim
    m.box([1.25, 5, 7.75], [2.25, 15.5, 9.75], 'iron'); m.box([13.75, 5, 7.75], [14.75, 15.5, 9.75], 'iron')
    m.box([2.25, 2.25, 7.75], [3.25, 5, 9.75], 'iron'); m.box([12.75, 2.25, 7.75], [13.75, 5, 9.75], 'iron')
    m.box([4.25, 0.25, 7.75], [5.25, 2.5, 9.75], 'iron'); m.box([10.75, 0.25, 7.75], [11.75, 2.5, 9.75], 'iron')
    m.box([5.25, -0.25, 7.75], [10.75, 0.75, 9.75], 'iron')
    m.box([7.25, 1, 9.4], [8.75, 15.5, 9.9], 'iron')        # cross
    m.box([2.5, 10, 9.4], [13.5, 11.5, 9.9], 'iron')
    m.box([6.5, 9, 9.6], [9.5, 12.5, 10.75], 'gold')        # boss
    m.box([7.25, 9.75, 10.75], [8.75, 11.75, 11.25], 'core')
    m.box([6, 7, 6.5], [10, 8.25, 8], 'leather')            # strap
    m.box([6, 12, 6.5], [10, 13.25, 8], 'leather')
    m.box([7.25, 8.25, 6.5], [8.75, 12, 7.25], 'wood')       # handle
    d = json.loads(json.dumps(HELD))
    d['gui'] = {'rotation': [15, -25, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]}
    # In hand: held at the side, face outward; raised and turned to the front while blocking.
    # Hand space: +z points the way the player faces, so a sword's flat (and this shield's face) turned
    # by -90 on y faces outward from the right hand.
    # In third person the item's frame is the forearm's: +y points ahead of the fist, +z back up
    # the arm, +x away from the body. Strapped on the forearm: face out, top toward the shoulder.
    d['thirdperson_righthand'] = {'rotation': [0, 90, 90], 'translation': [2, -2, 0], 'scale': [0.7, 0.7, 0.7]}
    d['thirdperson_lefthand'] = {'rotation': [0, -90, -90], 'translation': [2, -2, 0], 'scale': [0.7, 0.7, 0.7]}
    d['firstperson_righthand'] = {'rotation': [0, 160, 5], 'translation': [0, 0, -3], 'scale': [0.7, 0.7, 0.7]}
    d['firstperson_lefthand'] = {'rotation': [0, 200, -5], 'translation': [0, 0, -3], 'scale': [0.7, 0.7, 0.7]}
    if blocking:
        # The blocking arm pose already swings the forearm up and across; the shield rides along.
        # Blocking raises the forearm about 54 degrees. In the forearm's frame the world's forward is
        # then 0.59 * (+y) + 0.81 * (-z) and up is 0.81 * (+y) + 0.59 * (+z): turning the shield half a
        # turn and tipping it 36 degrees stands it upright with its face to the front, held a few
        # pixels out ahead of the fist.
        # The blocking pose also turns the arm in toward the body, so the shield is swung 15 degrees
        # back out about that up axis, toward +x (away from the body), to square it to the front:
        # R_up(-15) * Rx(36) * Ry(180), written back as XYZ angles. Its face then points
        # (0.26, 0.57, -0.78) in the forearm's frame. It stays in the fist rather than out ahead of it.
        # The left hand entry is the mirror (y and z negated), as vanilla's are.
        d['thirdperson_righthand'] = {'rotation': [-144, 15, -180], 'translation': [0, 0, 0], 'scale': [0.75, 0.75, 0.75]}
        d['thirdperson_lefthand'] = {'rotation': [-144, -15, 180], 'translation': [0, 0, 0], 'scale': [0.75, 0.75, 0.75]}
        d['firstperson_righthand'] = {'rotation': [0, 180, 5], 'translation': [-6, 3, -6], 'scale': [0.85, 0.85, 0.85]}
        d['firstperson_lefthand'] = {'rotation': [0, 180, -5], 'translation': [6, 3, -6], 'scale': [0.85, 0.85, 0.85]}
    return m.json(d)

def gauntlet():
    """A clenched armoured fist, knuckles forward (south), cuff at the bottom."""
    m = Model()
    m.box([4.5, 0, 4], [11.5, 4.5, 12], 'iron')             # cuff
    m.box([4, 3.75, 3.75], [12, 4.75, 12.25], 'gold')
    m.box([4.5, 4.75, 4.5], [11.5, 12.5, 10.25], 'glow')    # back of the hand
    m.box([4.4, 7.5, 10], [11.6, 12.4, 12.2], 'dark')        # shadow between the fingers
    for i in range(4):                                       # curled fingers, each with a knuckle plate
        x = 4.4 + i * 1.8
        m.box([x, 7.75, 10], [x + 1.6, 12.5, 12.5], 'glow')
        m.box([x - 0.05, 12, 10.25], [x + 1.65, 13.25, 12.75], 'iron')
        m.box([x + 0.35, 8, 12.5], [x + 1.25, 9.25, 12.75], 'core')
    m.box([6, 6.25, 11.75], [11.75, 7.75, 13.25], 'glow')   # thumb folded across
    m.box([11.25, 6, 11.5], [12.5, 8, 13.5], 'iron')
    m.box([5.5, 6, 4.25], [10.5, 10.5, 4.5], 'iron')         # back plate
    m.box([6.5, 7, 4], [9.5, 9.5, 4.25], 'core')
    d = json.loads(json.dumps(HELD))
    d['gui'] = {'rotation': [20, -30, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]}
    # Worn rather than held: knuckles forward in third person, the back of the fist toward you in first.
    # Third person, in the forearm's frame (+y ahead of the fist, +z up the arm, +x away from the
    # body): the cuff runs up the forearm, the fingers close over the hand, the palm faces in.
    d['thirdperson_righthand'] = {'rotation': [0, -90, 90], 'translation': [-1, -2, 0], 'scale': [0.6, 0.6, 0.6]}
    d['thirdperson_lefthand'] = {'rotation': [0, 90, -90], 'translation': [-1, -2, 0], 'scale': [0.6, 0.6, 0.6]}
    return m.json(d)

# --- rf84 wielded forms ------------------------------------------------------------------------

def dagger():
    """A short, narrow stabbing blade: a sword's hilt with half its length."""
    m = Model()
    m.box([7.1, -2, 7.1], [8.9, -0.5, 8.9], 'iron')         # pommel
    grip(m, -0.5, 3, 1.5)
    m.box([5.5, 3, 7.25], [10.5, 4, 8.75], 'iron')          # short quillons
    bevel_blade(m, 6.9, 9.1, 4, 10, 7.6, 8.4, 0.5)          # blade
    m.box([7.65, 4, 7.45], [8.35, 9.5, 8.55], 'core')       # ridge
    m.box([7.4, 10, 7.7], [8.6, 11.5, 8.3], 'glow')         # point
    m.box([7.8, 11.5, 7.8], [8.2, 12.25, 8.2], 'glow')
    return m.json(weapon_display(0.8))

def greatsword():
    """A two-handed blade a head taller than its wielder's sword, broad, with a long grip and wide guard."""
    m = Model()
    m.box([6.75, -7, 6.75], [9.25, -5, 9.25], 'gold')        # pommel
    grip(m, -5, 3, 1.8)
    m.box([7, -1.25, 6.9], [9, -0.75, 9.1], 'gold')         # grip ring between the hands
    m.box([2.5, 3, 7], [13.5, 4.5, 9], 'gold')              # wide crossguard
    m.box([2, 3.25, 7.25], [2.5, 5.5, 8.75], 'gold'); m.box([13.5, 3.25, 7.25], [14, 5.5, 8.75], 'gold')
    m.box([6.75, 4.5, 7.25], [9.25, 6, 8.75], 'iron')       # ricasso
    bevel_blade(m, 6, 10, 6, 25, 7.4, 8.6, 0.75)            # broad blade
    m.box([7.5, 6, 7.2], [8.5, 24, 8.8], 'core')            # fuller
    m.box([6.6, 25, 7.5], [9.4, 27, 8.5], 'glow')           # tapering point
    m.box([7.3, 27, 7.6], [8.7, 28.5, 8.4], 'glow')
    return m.json(weapon_display(0.52))

def katana():
    """A long, gently curved single edge: round guard, wrapped grip, the blade bowing back as it rises."""
    m = Model()
    m.box([7.2, -5, 7.2], [8.8, -4, 8.8], 'gold')            # kashira
    grip(m, -4, 3, 1.6)
    for y in (-3, -1, 1):                                     # the wrap's diamonds
        m.box([7.1, y, 7.1], [8.9, y + 0.6, 8.9], 'dark')
    m.box([5.75, 3, 5.75], [10.25, 3.75, 10.25], 'gold')     # tsuba
    m.box([7.2, 3.75, 7.2], [8.8, 4.75, 8.8], 'gold')        # habaki
    # The blade in short straight runs, each shifted back a little more: a curve without rotations.
    runs = [(4.75, 9, 0), (9, 13, 0.25), (13, 17, 0.6), (17, 20.5, 1.05), (20.5, 23.5, 1.6)]
    for (y0, y1, dx) in runs:
        m.box([7.1 + dx, y0, 7.55], [8.9 + dx, y1, 8.45], 'glow')   # edge side
        m.box([8.6 + dx, y0, 7.45], [9.2 + dx, y1, 8.55], 'iron')   # spine
    m.box([7.6 + 2.2, 23.5, 7.6], [8.9 + 2.2, 25, 8.4], 'glow')     # kissaki
    m.box([8.0 + 2.2, 25, 7.7], [8.7 + 2.2, 25.75, 8.3], 'core')
    return m.json(weapon_display(0.56))

def rapier():
    """A long needle of a blade behind a swept hilt: knuckle bow, side rings, long quillons."""
    m = Model()
    m.box([7.1, -3, 7.1], [8.9, -1.5, 8.9], 'gold')          # pommel
    grip(m, -1.5, 3, 1.4)
    m.box([4, 3, 7.4], [12, 3.75, 8.6], 'gold')             # quillons
    m.box([11.25, -1.5, 7.5], [12, 3, 8.5], 'gold')          # knuckle bow, down to the pommel
    m.box([8.9, -1.75, 7.5], [11.25, -1, 8.5], 'gold')
    m.box([6, 3.75, 6.25], [10, 4.25, 6.75], 'gold')         # side ring
    m.box([6, 3.75, 9.25], [10, 4.25, 9.75], 'gold')
    m.box([7.5, 3.75, 7.5], [8.5, 23, 8.5], 'glow')          # needle blade
    m.box([7.75, 3.75, 7.35], [8.25, 22, 8.65], 'core')
    m.box([7.75, 23, 7.75], [8.25, 25, 8.25], 'glow')
    return m.json(weapon_display(0.56))

def scythe():
    """A long snath with a crescent blade sweeping out from the top to one side and curving down: an
    iron back along the top, the glowing blade widest at the heel and narrowing to its point."""
    m = Model()
    haft(m, -8, 24, w=1.4)
    grip(m, -6, -3, 1.8)
    grip(m, 9, 11, 1.8)                                       # the nib, the second hand
    m.box([7.5, 11, 8.5], [8.5, 12, 11], 'wood')
    m.box([6.5, 22, 7], [9.5, 25, 9], 'iron')               # tang collar
    # The blade: segments stepping out to the left and down, (left x, bottom y, top y), deep at the heel.
    segs = [(5.5, 21.25, 25.5), (3, 20.75, 25.25), (0.5, 19.75, 24.5), (-2, 18.25, 23.25), (-4, 16.5, 21.5), (-5.5, 14.5, 19.5)]
    prev = 6.5
    for (x0, y0, y1) in segs:
        m.box([x0, y0, 7.5], [prev, y1 - 0.75, 8.5], 'glow')
        m.box([x0, y1 - 0.75, 7.4], [prev, y1, 8.6], 'iron')     # the back
        m.box([x0, y0 - 0.6, 7.7], [prev, y0, 8.3], 'core')      # honed inner edge
        prev = x0
    m.box([-6.25, 13, 7.7], [-5.5, 15, 8.3], 'glow')         # tip
    m.box([-6.5, 12, 7.8], [-5.9, 13, 8.2], 'core')
    return m.json(weapon_display(0.44, gui_shift=(0, -1.5)))

def mace():
    """A flanged mace: iron haft, a heavy head of flanges round a glowing core, each flange stepping out
    to its widest at the middle; iron collars above and below, a spike on top."""
    m = Model()
    m.box([7, -3.5, 7], [9, -2, 9], 'iron')
    haft(m, -2, 12, mat='iron', w=1.5)
    grip(m, -1, 4, 2.0)
    m.box([6.75, 11, 6.75], [9.25, 12.5, 9.25], 'iron')      # lower collar
    m.box([6.5, 12.5, 6.5], [9.5, 19, 9.5], 'core')          # core
    # Each flange: (bottom, top, reach out from the core).
    profile = [(12.5, 13.5, 1.5), (13.5, 15, 2.6), (15, 16.75, 3.1), (16.75, 18, 2.4), (18, 19, 1.3)]
    for (y0, y1, r) in profile:
        m.box([6.5 - r, y0, 7.45], [6.5, y1, 8.55], 'glow'); m.box([9.5, y0, 7.45], [9.5 + r, y1, 8.55], 'glow')
        m.box([7.45, y0, 6.5 - r], [8.55, y1, 6.5], 'glow'); m.box([7.45, y0, 9.5], [8.55, y1, 9.5 + r], 'glow')
    for (cx, cz) in [(6.0, 6.0), (10.0, 6.0), (6.0, 10.0), (10.0, 10.0)]:  # diagonal ribs
        m.box([cx - 0.5, 13.5, cz - 0.5], [cx + 0.5, 18, cz + 0.5], 'glow')
    m.box([6.75, 19, 6.75], [9.25, 20, 9.25], 'iron')        # upper collar
    m.box([7.4, 20, 7.4], [8.6, 21.5, 8.6], 'glow')          # top spike
    m.box([7.75, 21.5, 7.75], [8.25, 22.5, 8.25], 'core')
    return m.json(weapon_display(0.66))

def halberd():
    """A polearm: axe blade to one side, a hook behind, a spear point on top."""
    m = Model()
    m.box([7.3, -9, 7.3], [8.7, -7.5, 8.7], 'iron')
    haft(m, -7.5, 25, w=1.3)
    grip(m, -5, -2, 1.7)
    grip(m, 8, 10, 1.7)
    m.box([7, 18, 7], [9, 25, 9], 'iron')                    # langets
    m.box([2.5, 19, 7.45], [7, 24.5, 8.55], 'glow')          # axe blade
    m.box([1, 18, 7.55], [2.5, 25.5, 8.45], 'glow')
    m.box([0.25, 18.5, 7.65], [1, 25, 8.35], 'core')         # edge
    m.box([9, 21, 7.6], [11, 22.5, 8.4], 'glow')            # back hook
    m.box([11, 19.75, 7.65], [12, 22, 8.35], 'glow')
    m.box([7.25, 25, 7.5], [8.75, 29, 8.5], 'glow')          # spear point
    m.box([7.6, 29, 7.6], [8.4, 31, 8.4], 'glow')
    m.box([7.7, 25, 7.35], [8.3, 28.5, 8.65], 'core')
    return m.json(weapon_display(0.44, gui_shift=(-0.75, -1.5)))

def staff():
    """A walking staff, four prongs curling up round a glowing focus crystal, set point-up and turned
    on its corner so it reads as a gem from every side."""
    m = Model()
    m.box([7.3, -10, 7.3], [8.7, -9, 8.7], 'iron')           # ferrule
    haft(m, -9, 19.5, w=1.6)
    grip(m, 2, 6, 2.0)
    m.box([6.75, 18.5, 6.75], [9.25, 20, 9.25], 'gold')      # collar
    m.box([7.1, 17.5, 7.1], [8.9, 18.5, 8.9], 'gold')
    # Prongs on the diagonals, where the turned crystal shows a face rather than a corner, rising beside
    # it with gold tips bent in over its shoulders.
    for (dx, dz) in [(-1, -1), (1, -1), (-1, 1), (1, 1)]:
        x, z = 8 + dx * 1.85, 8 + dz * 1.85
        m.box([8 + dx * 0.9 - 0.4, 19.5, 8 + dz * 0.9 - 0.4], [8 + dx * 0.9 + 0.4, 20.25, 8 + dz * 0.9 + 0.4], 'wood')
        m.box([x - 0.4, 20.25, z - 0.4], [x + 0.4, 24.5, z + 0.4], 'wood')
        x2, z2 = 8 + dx * 1.4, 8 + dz * 1.4
        m.box([x2 - 0.35, 24.5, z2 - 0.35], [x2 + 0.35, 25.75, z2 + 0.35], 'gold')
    turn = ('y', 45, [8, 8, 8])
    m.box([6, 22, 6], [10, 25.5, 10], 'glow', turn)          # the crystal
    m.box([6.75, 20.5, 6.75], [9.25, 22, 9.25], 'glow', turn)
    m.box([6.6, 25.5, 6.6], [9.4, 27, 9.4], 'glow', turn)
    m.box([7.35, 27, 7.35], [8.65, 28.5, 8.65], 'glow', turn)
    m.box([7.1, 22.5, 7.1], [8.9, 26.25, 8.9], 'core')      # heart showing through its facets
    return m.json(weapon_display(0.46, gui_shift=(-0.5, -1)))

def claws():
    """Katars worn on the fist: a slim bracer and knuckle bar with three long blades curving out past
    the knuckles."""
    m = Model()
    m.box([5.25, 0, 5], [10.75, 5.5, 11], 'leather')         # bracer
    for y in (1, 3.75):
        m.box([5, y, 4.75], [11, y + 0.75, 11.25], 'iron')
    m.box([5.5, 5.5, 5.5], [10.5, 9.5, 10.25], 'dark')       # the fist inside
    m.box([4.75, 5.5, 10], [5.5, 10.5, 11], 'iron'); m.box([10.5, 5.5, 10], [11.25, 10.5, 11], 'iron')   # side straps
    m.box([4.5, 9.5, 9.75], [11.5, 11, 11.75], 'iron')       # knuckle bar
    m.box([7.5, 9.75, 11.75], [8.5, 10.75, 12], 'core')
    for i, x in enumerate((5.25, 7.4, 9.55)):                # three blades, each bending forward as it runs out
        long = 1.5 if i == 1 else 0
        runs = [(11, 15, 0), (15, 18.5 + long * 0.5, 0.5), (18.5 + long * 0.5, 21 + long, 1.2)]
        for (y0, y1, dz) in runs:
            m.box([x, y0, 10.4 + dz], [x + 1.2, y1, 11.4 + dz], 'glow')
            m.box([x + 0.4, y0, 10.25 + dz], [x + 0.8, y1 - 0.5, 11.55 + dz], 'core')
        m.box([x + 0.3, 21 + long, 11.85], [x + 0.9, 22.25 + long, 12.35], 'glow')   # point
    d = json.loads(json.dumps(HELD))
    d['gui'] = {'rotation': [20, -30, 0], 'translation': [0, -1, 0], 'scale': [0.62, 0.62, 0.62]}
    d['thirdperson_righthand'] = {'rotation': [0, -90, 90], 'translation': [-1, -2, 0], 'scale': [0.6, 0.6, 0.6]}
    d['thirdperson_lefthand'] = {'rotation': [0, 90, -90], 'translation': [-1, -2, 0], 'scale': [0.6, 0.6, 0.6]}
    return m.json(d)

# --- throwables (lobbed) -------------------------------------------------------------------

def round_body(m, cx, cy, cz, r, h, mat, y0):
    """A rounded bulb: a stack of crossing slabs, widest in the middle."""
    steps = [(0.0, 0.55), (0.12, 0.85), (0.3, 1.0), (0.7, 1.0), (0.88, 0.85), (1.0, 0.55)]
    for (a, wa), (b, wb) in zip(steps, steps[1:]):
        w = r * min(wa, wb) if b <= 0.3 or a >= 0.7 else r
        y_a, y_b = y0 + a * h, y0 + b * h
        if y_b - y_a < 0.01: continue
        m.box([cx - w, y_a, cz - w * 0.7], [cx + w, y_b, cz + w * 0.7], mat)
        m.box([cx - w * 0.7, y_a, cz - w], [cx + w * 0.7, y_b, cz + w], mat)

def flask():
    m = Model()
    round_body(m, 8, 0, 8, 4.5, 8, 'glow', 0.5)              # bulb of liquid
    m.box([4.5, 6, 4.5], [11.5, 7, 11.5], 'core')            # surface shimmer ring
    m.box([6.5, 8.5, 6.5], [9.5, 12, 9.5], 'string')         # glass neck
    m.box([6.25, 11.25, 6.25], [9.75, 12, 9.75], 'string')
    m.box([6.75, 12, 6.75], [9.25, 14.5, 9.25], 'wood')      # cork
    m.box([7.25, 14.5, 7.25], [8.75, 15, 8.75], 'wood')
    m.box([9.25, 12.5, 7.5], [10.5, 13, 8.5], 'leather')     # tie
    return m.json(device_display(1.15))

def grenade():
    m = Model()
    round_body(m, 8, 0, 8, 4.5, 9, 'iron', 0.5)              # casing
    m.box([3.4, 4.5, 5], [12.6, 5.5, 11], 'glow')            # glowing seams
    m.box([5, 4.5, 3.4], [11, 5.5, 12.6], 'glow')
    m.box([7.5, 1.4, 3.4], [8.5, 8.6, 12.6], 'glow')
    m.box([6.5, 9.5, 6.5], [9.5, 11, 9.5], 'iron')           # cap
    m.box([5.5, 10, 7.6], [6.5, 11.5, 8.4], 'iron')          # pin ring
    m.box([7.5, 11, 7.5], [8.5, 13, 8.5], 'wood')            # fuse
    m.box([7, 13, 7], [9, 15, 9], 'core')                    # spark
    return m.json(device_display(1.15))

# --- traps ------------------------------------------------------------------------------------

def glyph():
    m = Model()
    m.box([1.5, 0, 1.5], [14.5, 1, 14.5], 'stone')           # slab
    for (x0, z0, x1, z1) in [(3, 3, 13, 4), (3, 12, 13, 13), (3, 4, 4, 12), (12, 4, 13, 12)]:
        m.box([x0, 1, z0], [x1, 1.5, z1], 'glow')            # rune ring
    m.box([7.5, 1, 4], [8.5, 1.5, 12], 'glow'); m.box([4, 1, 7.5], [12, 1.5, 8.5], 'glow')
    for (x, z) in [(2, 2), (13, 2), (2, 13), (13, 13)]:
        m.box([x, 1, z], [x + 1, 2, z + 1], 'core')
    # A crystal hovering over the centre, turned to a diamond.
    m.box([6.5, 4, 6.5], [9.5, 8, 9.5], 'glow', ('y', 45, [8, 6, 8]))
    m.box([7.25, 3, 7.25], [8.75, 9, 8.75], 'core', ('y', 45, [8, 6, 8]))
    return m.json(device_display())

def mine():
    m = Model()
    m.box([2, 0, 2], [14, 3, 14], 'iron')
    m.box([3, 0, 1.5], [13, 2.5, 14.5], 'iron'); m.box([1.5, 0, 3], [14.5, 2.5, 13], 'iron')
    m.box([1.9, 1, 7], [14.1, 2, 9], 'glow'); m.box([7, 1, 1.9], [9, 2, 14.1], 'glow')
    m.box([4, 3, 4], [12, 4, 12], 'dark')
    m.box([5.5, 4, 5.5], [10.5, 5, 10.5], 'glow')
    m.box([6.5, 5, 6.5], [9.5, 5.75, 9.5], 'core')
    for (x, z) in [(4.25, 4.25), (10.75, 4.25), (4.25, 10.75), (10.75, 10.75)]:
        m.box([x - 0.5, 4, z - 0.5], [x + 0.5, 6, z + 0.5], 'iron')   # prongs
    return m.json(device_display(1.1))

def totem():
    m = Model()
    m.box([3, 0, 3], [13, 2, 13], 'stone')
    m.box([4.5, 2, 4.5], [11.5, 13, 11.5], 'stone')
    m.box([5.25, 8.5, 4.4], [7.25, 10.25, 11.6], 'glow'); m.box([8.75, 8.5, 4.4], [10.75, 10.25, 11.6], 'glow')  # eyes
    m.box([4.4, 8.5, 5.25], [11.6, 10.25, 7.25], 'glow'); m.box([4.4, 8.5, 8.75], [11.6, 10.25, 10.75], 'glow')
    m.box([6, 4.5, 4.4], [10, 6, 11.6], 'glow'); m.box([4.4, 4.5, 6], [11.6, 6, 10], 'glow')        # mouths
    m.box([2, 7.5, 7], [14, 9, 9], 'stone')                  # arms
    m.box([1.5, 6.5, 7.25], [2.5, 9.5, 8.75], 'glow'); m.box([13.5, 6.5, 7.25], [14.5, 9.5, 8.75], 'glow')
    m.box([4, 12.5, 4], [12, 13.5, 12], 'gold')
    m.box([6, 13.5, 6], [10, 17, 10], 'glow', ('y', 45, [8, 15, 8]))   # crowning crystal
    m.box([7, 13.5, 7], [9, 18, 9], 'core', ('y', 45, [8, 15, 8]))
    return m.json(device_display(0.9))

def snare():
    m = Model()
    m.box([3, 0, 3], [13, 1, 13], 'iron')                    # base plate
    m.box([6, 1, 6], [10, 1.5, 10], 'glow')                  # trigger plate
    m.box([7, 1.5, 7], [9, 1.75, 9], 'core')
    m.box([1.5, 0, 7.25], [14.5, 1.25, 8.75], 'dark')        # spring bar
    # Two jaws sprung open, tilted outward, lined with glowing teeth.
    for side, ang in ((0, 22.5), (1, -22.5)):
        x0 = 2 if side == 0 else 12.5
        origin = [3.5 if side == 0 else 12.5, 1, 8]
        rot = ('z', ang, origin)
        m.box([x0, 1, 3], [x0 + 1.5, 6, 13], 'iron', rot)
        for k in range(4):
            z = 3.5 + k * 2.4
            tx = x0 + (1.5 if side == 0 else -0.75)
            m.box([tx - (0 if side == 0 else 0), 4.5, z], [tx + 0.75, 6.5, z + 1], 'glow', rot)
    m.box([7.5, 0, 13], [8.5, 0.75, 16], 'dark')             # chain stake
    m.box([7, 0, 15.5], [9, 1.5, 16], 'iron')
    return m.json(device_display(1.1))

# --- structures -------------------------------------------------------------------------------

def pillar():
    m = Model()
    m.box([3.5, 0, 3.5], [12.5, 2, 12.5], 'stone')
    m.box([4.5, 2, 4.5], [11.5, 3, 11.5], 'stone')
    m.box([5, 3, 5], [11, 13, 11], 'stone')
    m.box([7, 3.5, 4.9], [9, 12.5, 11.1], 'glow'); m.box([4.9, 3.5, 7], [11.1, 12.5, 9], 'glow')   # inlays
    m.box([4.5, 13, 4.5], [11.5, 14, 11.5], 'stone')
    m.box([3.5, 14, 3.5], [12.5, 16, 12.5], 'stone')
    m.box([6, 16, 6], [10, 17, 10], 'core')
    return m.json(device_display())

def barricade():
    m = Model()
    m.box([1, 0, 5.5], [15, 9, 10.5], 'stone')
    for x0 in (1, 6, 11):
        m.box([x0, 9, 5.5], [x0 + 4, 12.5, 10.5], 'stone')    # merlons
    m.box([0.9, 3, 5.4], [15.1, 3.75, 10.6], 'glow')         # glowing mortar courses
    m.box([0.9, 6.5, 5.4], [15.1, 7.25, 10.6], 'glow')
    for x in (3, 8, 13):                                     # stakes out front
        m.box([x - 0.5, 0, 10.5], [x + 0.5, 6, 11.5], 'wood', ('x', 22.5, [x, 0, 10.5]))
        m.box([x - 0.35, 6, 10.6], [x + 0.35, 7.5, 11.4], 'core', ('x', 22.5, [x, 0, 10.5]))
    return m.json(device_display())

def bridge():
    m = Model()
    for i in range(5):                                       # crystal planks
        z = 1 + i * 2.8
        m.box([0, 5, z], [16, 6.5, z + 2.4], 'glow')
    m.box([0, 4.25, 1], [16, 5, 2], 'iron'); m.box([0, 4.25, 13.5], [16, 5, 14.5], 'iron')       # stringers
    for x in (1, 7.5, 14):
        m.box([x, 6.5, 0.5], [x + 1, 11, 1.5], 'iron'); m.box([x, 6.5, 14], [x + 1, 11, 15], 'iron')  # posts
    m.box([0, 10.5, 0.6], [16, 11.25, 1.4], 'core'); m.box([0, 10.5, 14.1], [16, 11.25, 14.9], 'core')  # rails
    m.box([3, 0, 7], [4.5, 4.25, 9], 'stone'); m.box([11.5, 0, 7], [13, 4.25, 9], 'stone')          # piers
    return m.json(device_display())

def dome():
    m = Model()
    m.box([1, 0, 1], [15, 1.5, 15], 'stone')
    layers = [(2, 1.5, 4), (3, 4, 6.5), (4.25, 6.5, 8.5), (5.75, 8.5, 10), (7, 10, 10.75)]
    for inset, y0, y1 in layers:
        m.box([inset, y0, inset], [16 - inset, y1, 16 - inset], 'glow')
    m.box([7.5, 1.5, 1.9], [8.5, 9, 14.1], 'iron'); m.box([1.9, 1.5, 7.5], [14.1, 9, 8.5], 'iron')  # ribs
    m.box([6.5, 10.75, 6.5], [9.5, 11.5, 9.5], 'core')
    return m.json(device_display())

# --- rf252: the forms written as data (core.conjure.FormSpec), each drawn as itself ----------------
# Written to models/item/conjured_form/<id>.json, where client.form.FormModels finds them. Placed ones
# (caltrops, bear trap, minefield) are also drawn on the ground where they're set, at the model's own
# size (16 units a block), floor at y 0.

def nodachi():
    """A field sword far longer than a katana: a long two-hand grip, a square guard, a wide blade with a
    gentle curve and a long point."""
    m = Model()
    m.box([7.1, -11, 7.1], [8.9, -10, 8.9], 'gold')             # kashira
    grip(m, -10, 1, 1.7)
    for y in (-9, -7, -5, -3, -1):                             # the wrap's diamonds, the length of two hands
        m.box([7.05, y, 7.05], [8.95, y + 0.6, 8.95], 'dark')
    m.box([5.5, 1, 5.5], [10.5, 1.75, 10.5], 'iron')         # square tsuba
    m.box([5.25, 1.1, 7.6], [10.75, 1.65, 8.4], 'gold')
    m.box([7.1, 1.75, 7.1], [8.9, 3, 8.9], 'gold')           # habaki
    runs = [(3, 8, 0), (8, 13, 0.2), (13, 18, 0.5), (18, 22.5, 0.9), (22.5, 26.5, 1.4), (26.5, 29.5, 2.0)]
    for (y0, y1, dx) in runs:
        m.box([6.8 + dx, y0, 7.55], [8.9 + dx, y1, 8.45], 'glow')   # edge side, wider than a katana's
        m.box([8.7 + dx, y0, 7.4], [9.4 + dx, y1, 8.6], 'iron')     # spine
        m.box([7.6 + dx, y0, 7.45], [8.2 + dx, y1, 8.55], 'core')   # hamon line
    m.box([8.0 + 2.4, 29.5, 7.6], [9.3 + 2.4, 31, 8.4], 'glow')      # long kissaki
    m.box([8.4 + 2.6, 31, 7.7], [9.1 + 2.6, 32, 8.3], 'core')
    return m.json(weapon_display(0.42, gui_shift=(-0.5, -1.5)))

def war_fan():
    """A tessen opened: iron ribs fanning from a riveted pivot over the grip, a glowing leaf between them,
    its outer edge bound in iron; held like a dagger, the fan above the fist."""
    m = Model()
    m.box([7.2, -1.5, 7.2], [8.8, -0.5, 8.8], 'gold')        # end cap and tassel ring
    m.box([7.6, -2.75, 7.75], [8.4, -1.5, 8.25], 'leather')
    grip(m, -0.5, 4, 1.5)                                    # the closed guard sticks, wrapped
    m.box([7, 4, 7], [9, 5.5, 9], 'iron')                    # pivot
    m.box([7.5, 4.25, 6.75], [8.5, 5.25, 9.25], 'gold')      # rivet
    for ang in (-45, -22.5, 0, 22.5, 45):
        rot = ('z', ang, [8, 4.75, 8])
        m.box([7.65, 5.5, 7.6], [8.35, 15.5, 8.4], 'iron', rot)            # rib
        m.box([7.4, 15.5, 7.55], [8.6, 16.5, 8.45], 'iron', rot)           # bound edge
        if ang < 45: m.box([8.35, 6.5, 7.75], [11.25, 15.75, 8.25], 'glow', rot)   # the leaf, to the next rib
    m.box([7.75, 15.25, 7.45], [8.25, 16.75, 8.55], 'core', ('z', 0, [8, 4.75, 8]))
    return m.json(weapon_display(0.8))

def hatchet():
    """A throwing hatchet: a short haft and a small bearded head with a glowing bit, a spike behind."""
    m = Model()
    m.box([7.3, -2, 7.3], [8.7, -1, 8.7], 'iron')            # butt
    haft(m, -1, 13, w=1.3)
    grip(m, 0, 4, 1.7)
    m.box([7.75, 4, 6.9], [8.25, 4.75, 9.1], 'leather')      # thong
    m.box([6.75, 9.5, 6.9], [9.25, 13.5, 9.1], 'iron')       # eye
    m.box([4.5, 10, 7.35], [6.75, 13.25, 8.65], 'iron')      # cheek
    m.box([3, 8.5, 7.45], [4.5, 14, 8.55], 'glow')           # bit, bearded below
    m.box([1.75, 7.5, 7.55], [3, 14.5, 8.45], 'glow')
    m.box([1.25, 8, 7.7], [1.75, 14.25, 8.3], 'core')        # honed edge
    m.box([9.25, 11, 7.6], [11, 12.5, 8.4], 'iron')          # back spike
    m.box([11, 11.4, 7.75], [12, 12.1, 8.25], 'glow')
    return m.json(weapon_display(0.85))

def caltrop(m, cx, cz, turn):
    """One caltrop lying on the ground: four iron points, one always up, the tips aglow."""
    rot = ('y', turn, [cx, 1, cz])
    m.box([cx - 0.5, 0, cz - 0.5], [cx + 0.5, 1.5, cz + 0.5], 'iron', rot)                  # hub
    m.box([cx - 0.3, 1.5, cz - 0.3], [cx + 0.3, 3, cz + 0.3], 'iron', rot)                  # the point up
    m.box([cx - 0.2, 3, cz - 0.2], [cx + 0.2, 3.6, cz + 0.2], 'glow', rot)
    m.box([cx - 2.2, 0.1, cz - 0.3], [cx + 2.2, 0.7, cz + 0.3], 'iron', rot)                # two lying flat
    m.box([cx - 0.3, 0.1, cz - 2.2], [cx + 0.3, 0.7, cz], 'iron', rot)
    m.box([cx - 2.6, 0.1, cz - 0.2], [cx - 2.2, 0.6, cz + 0.2], 'glow', rot)
    m.box([cx + 2.2, 0.1, cz - 0.2], [cx + 2.6, 0.6, cz + 0.2], 'glow', rot)
    m.box([cx - 0.2, 0.1, cz - 2.6], [cx + 0.2, 0.6, cz - 2.2], 'glow', rot)

def caltrops():
    """A scatter of caltrops on the ground."""
    m = Model()
    for (cx, cz, turn) in [(4, 4.5, 0), (11.5, 3.5, 22.5), (8, 9, 45), (3.5, 12, -22.5), (12, 12.5, 0)]:
        caltrop(m, cx, cz, turn)
    return m.json(device_display(1.6))

def earthsplitter():
    """A splitting maul as long as a man: a heavy haft and a great stone wedge banded in iron, its splitting
    edge a seam of glow cracked through the rock, a flat striking face behind."""
    m = Model()
    m.box([6.6, -6, 6.6], [9.4, -4.5, 9.4], 'iron')           # pommel ring
    haft(m, -4.5, 20, w=2)
    grip(m, -3.5, 2, 2.4)
    grip(m, 8, 10, 2.3)
    m.box([6.75, 15.5, 6.75], [9.25, 17, 9.25], 'iron')       # collar
    m.box([4, 17, 5], [12.5, 24, 11], 'stone')                # the block of the head
    m.box([12.5, 17.5, 4.5], [14, 23.5, 11.5], 'iron')        # striking face
    m.box([1.5, 17.5, 5.75], [4, 23.5, 10.25], 'stone')       # tapering to the wedge
    m.box([-0.5, 18.25, 6.75], [1.5, 22.75, 9.25], 'glow')
    m.box([-1.5, 18.75, 7.5], [-0.5, 22.25, 8.5], 'core')     # the edge
    m.box([3.9, 18.5, 4.9], [12.6, 19.25, 11.1], 'iron')      # bands
    m.box([3.9, 21.75, 4.9], [12.6, 22.5, 11.1], 'iron')
    for (x, y) in [(5, 23.6), (7.5, 23.8), (10, 23.6)]:       # cracks of light running through the rock
        m.box([x, y, 4.9], [x + 0.6, y + 0.5, 11.1], 'glow')
    m.box([6, 19.25, 4.85], [6.6, 21.75, 11.15], 'glow')
    m.box([9.25, 19.25, 4.85], [9.85, 21.75, 11.15], 'glow')
    m.box([2.5, 19, 5.65], [3.1, 22, 10.35], 'glow')
    return m.json(weapon_display(0.5, gui_shift=(-0.5, -1.5)))

def kusarigama():
    """A sickle on a wooden handle, its blade at right angles to it, and from the butt a chain running down
    to an iron weight."""
    m = Model()
    haft(m, -1, 11, w=1.4)
    grip(m, 1, 6, 1.8)
    m.box([7.1, 10, 7.1], [8.9, 12, 8.9], 'iron')            # collar
    m.box([7.4, -1.6, 7.4], [8.6, -1, 8.6], 'iron')          # the ring the chain hangs from
    # The blade: straight out to the left from the top, then hooking down at the tip.
    m.box([1.5, 10.75, 7.55], [7.1, 12, 8.45], 'glow')
    m.box([1.5, 12, 7.45], [7.1, 12.6, 8.55], 'iron')        # its back
    m.box([1.5, 10.2, 7.7], [7.1, 10.75, 8.3], 'core')       # its edge, underneath
    m.box([0, 9, 7.6], [1.5, 12.4, 8.4], 'glow')
    m.box([-0.5, 7.5, 7.7], [0.6, 9, 8.3], 'glow')
    m.box([-0.6, 6.5, 7.8], [0.1, 7.5, 8.2], 'core')
    # The chain: links turned alternately, dropping and swinging out a little.
    for i in range(6):
        y = -2.4 - i * 1.25
        x = 8 + i * 0.35
        if i % 2 == 0: m.box([x - 0.6, y - 0.7, 7.8], [x + 0.6, y + 0.7, 8.2], 'iron')
        else: m.box([x - 0.2, y - 0.7, 7.4], [x + 0.2, y + 0.7, 8.6], 'iron')
    m.box([8.6, -12.8, 7], [11, -10.4, 9], 'iron')           # the weight
    m.box([9.3, -12.1, 6.8], [10.3, -11.1, 9.2], 'glow')
    return m.json(weapon_display(0.62, gui_shift=(0, 1)))

def sai():
    """A sai: a long round prong over a wrapped grip, two side tines curving up from the guard."""
    m = Model()
    m.box([7.1, -2.5, 7.1], [8.9, -1.25, 8.9], 'iron')        # pommel knob
    grip(m, -1.25, 3.5, 1.5)
    for y in (-0.5, 1, 2.5):
        m.box([7.2, y, 7.2], [8.8, y + 0.5, 8.8], 'dark')
    m.box([6.5, 3.5, 7.3], [9.5, 4.5, 8.7], 'iron')           # guard
    for side in (-1, 1):                                      # yoku: out, then up
        x0 = 8 + side * 1.5
        m.box([min(x0, x0 + side * 2.5), 3.6, 7.55], [max(x0, x0 + side * 2.5), 4.4, 8.45], 'iron')
        xt = 8 + side * 3.6
        m.box([xt - 0.45, 4.4, 7.55], [xt + 0.45, 7.25, 8.45], 'glow')
        m.box([xt - 0.3, 7.25, 7.65], [xt + 0.3, 8, 8.35], 'core')
    m.box([7.45, 4.5, 7.45], [8.55, 16, 8.55], 'glow')        # monouchi
    m.box([7.3, 4.5, 7.8], [8.7, 15, 8.2], 'core')
    m.box([7.65, 16, 7.65], [8.35, 17.5, 8.35], 'glow')       # saki
    return m.json(weapon_display(0.8))

def cestus():
    """A boxer's cestus: a fist bound in leather straps, an iron plate across the knuckles set with glowing
    studs, the straps wound up the forearm."""
    m = Model()
    m.box([4.75, 0, 4.25], [11.25, 4.5, 11.75], 'leather')    # wrapped wrist
    for y in (0.75, 2.25, 3.75):
        m.box([4.5, y, 4], [11.5, y + 0.5, 12], 'dark')       # the turns of the strap
    m.box([4.5, 4.5, 4.5], [11.5, 12.5, 10.25], 'leather')    # back of the hand
    m.box([4.4, 7.5, 10], [11.6, 12.4, 12.2], 'dark')
    for i in range(4):                                        # curled fingers in leather
        x = 4.4 + i * 1.8
        m.box([x, 7.75, 10], [x + 1.6, 12.25, 12.5], 'leather')
    m.box([4.1, 11.75, 9.9], [11.9, 13.5, 12.9], 'iron')      # knuckle plate
    for i in range(4):
        x = 5.0 + i * 1.8
        m.box([x, 12.1, 12.9], [x + 0.8, 13.1, 13.9], 'glow')  # studs
        m.box([x + 0.2, 12.3, 13.9], [x + 0.6, 12.9, 14.3], 'core')
    m.box([6, 6.25, 11.75], [11.75, 7.75, 13.25], 'leather')  # thumb across
    m.box([4.4, 5.5, 4.25], [11.6, 6.25, 10.5], 'glow')       # a band of light round the hand
    d = json.loads(json.dumps(HELD))
    d['gui'] = {'rotation': [20, -30, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]}
    d['thirdperson_righthand'] = {'rotation': [0, -90, 90], 'translation': [-1, -2, 0], 'scale': [0.6, 0.6, 0.6]}
    d['thirdperson_lefthand'] = {'rotation': [0, 90, -90], 'translation': [-1, -2, 0], 'scale': [0.6, 0.6, 0.6]}
    return m.json(d)

def throwing_knives():
    """A kunai: a ring pommel, a wrapped grip and a leaf blade. Thrown, three fly at once."""
    m = Model()
    m.box([7, -3.5, 7.6], [9, -3, 8.4], 'iron')               # ring
    m.box([7, -1.5, 7.6], [9, -1, 8.4], 'iron')
    m.box([6.5, -3, 7.6], [7, -1.5, 8.4], 'iron'); m.box([9, -3, 7.6], [9.5, -1.5, 8.4], 'iron')
    m.box([7.75, -1, 7.75], [8.25, 0, 8.25], 'iron')
    grip(m, 0, 3.5, 1.2)
    for y in (0.5, 1.75, 3):
        m.box([7.3, y, 7.3], [8.7, y + 0.4, 8.7], 'dark')
    tiers = [(3.5, 4.5, 1.1), (4.5, 7, 1.5), (7, 9, 1.2), (9, 10.5, 0.8), (10.5, 11.5, 0.4)]
    for (y0, y1, hw) in tiers:
        m.box([8 - hw, y0, 7.65], [8 + hw, y1, 8.35], 'glow')
    m.box([7.7, 3.5, 7.5], [8.3, 10.5, 8.5], 'core')          # ridge
    return m.json(weapon_display(0.85))

def shuriken():
    """A four-pointed throwing star, flat in its own plane, an iron hub with a hole through it."""
    m = Model()
    m.box([6, 6, 7.6], [10, 10, 8.4], 'iron')                 # hub
    m.box([7.25, 7.25, 7.5], [8.75, 8.75, 8.5], 'dark')       # the hole
    # Each point: tapering steps out from the hub, glowing.
    for (a0, a1, hw) in [(2, 3.5, 1.6), (3.5, 5, 1.1), (5, 6.25, 0.6), (6.25, 7, 0.25)]:
        m.box([8 - hw, 8 + a0, 7.7], [8 + hw, 8 + a1, 8.3], 'glow')
        m.box([8 - hw, 8 - a1, 7.7], [8 + hw, 8 - a0, 8.3], 'glow')
        m.box([8 + a0, 8 - hw, 7.7], [8 + a1, 8 + hw, 8.3], 'glow')
        m.box([8 - a1, 8 - hw, 7.7], [8 - a0, 8 + hw, 8.3], 'glow')
    m.box([7.75, 3, 7.55], [8.25, 13, 8.45], 'core'); m.box([3, 7.75, 7.55], [13, 8.25, 8.45], 'core')
    d = json.loads(json.dumps(HANDHELD))
    d['gui'] = {'rotation': [25, -25, 0], 'translation': [0, 0, 0], 'scale': [0.9, 0.9, 0.9]}
    return m.json(d)

def bear_trap(sprung=False):
    """A bear trap: a round iron frame, two toothed jaws lying open on the ground round the pan (or, sprung,
    standing shut with their teeth locked), springs to each side and a chain to its stake."""
    m = Model()
    m.box([7, 0, 7], [9, 0.75, 9], 'iron')                     # the pan's post
    if not sprung:
        m.box([5.75, 0.75, 5.75], [10.25, 1.25, 10.25], 'glow') # the pan
        m.box([6.75, 1.25, 6.75], [9.25, 1.5, 9.25], 'core')
    for side in (-1, 1):
        if not sprung:
            # Jaw lying open: a three-sided frame flat on the ground, teeth up along its inner edge.
            xo = 8 + side * 6.5
            m.box([min(xo, xo - side * 1), 0, 2], [max(xo, xo - side * 1), 1, 14], 'iron')       # outer bar
            m.box([min(8 + side * 1, xo), 0, 2], [max(8 + side * 1, xo), 1, 3], 'iron')          # ends
            m.box([min(8 + side * 1, xo), 0, 13], [max(8 + side * 1, xo), 1, 14], 'iron')
            for k in range(5):
                z = 3.4 + k * 2
                tx = xo - side * 1.6
                m.box([tx - 0.35, 1, z], [tx + 0.35, 2.25, z + 0.9], 'glow')
        else:
            # Shut: each jaw stands up from the hinge to meet the other over the pan.
            xi = 8 + side * 0.6
            m.box([min(xi, xi + side * 1), 0, 2], [max(xi, xi + side * 1), 7, 3], 'iron')
            m.box([min(xi, xi + side * 1), 0, 13], [max(xi, xi + side * 1), 7, 14], 'iron')
            m.box([min(xi, xi + side * 1), 6, 2], [max(xi, xi + side * 1), 7, 14], 'iron')
            for k in range(5):
                z = 3.4 + k * 2 + (0.9 if side > 0 else 0)
                m.box([7.6, 3.5, z], [8.4, 6, z + 0.9], 'glow')
    m.box([1, 0, 7.25], [15, 0.8, 8.75], 'dark')               # the spring bar under it all
    m.box([0, 0, 6.75], [1.5, 1.5, 9.25], 'iron'); m.box([14.5, 0, 6.75], [16, 1.5, 9.25], 'iron')   # springs
    for i in range(3):                                         # chain to the stake
        z = 14.5 + i * 0.9
        if i % 2 == 0: m.box([7.5, 0, z], [8.5, 0.5, z + 0.9], 'iron')
        else: m.box([7.8, 0, z], [8.2, 0.9, z + 0.9], 'iron')
    m.box([7.25, 0, 16.4], [8.75, 2.5, 17.4], 'iron')
    return m.json(device_display(0.9))

def minefield():
    """One mine of a minefield: a small pressure plate disc, a glowing cross on its lid, three short prongs."""
    m = Model()
    m.box([4.5, 0, 4.5], [11.5, 1.75, 11.5], 'iron')
    m.box([5.25, 0, 4], [10.75, 1.5, 12], 'iron'); m.box([4, 0, 5.25], [12, 1.5, 10.75], 'iron')
    m.box([5.5, 1.75, 5.5], [10.5, 2.5, 10.5], 'dark')         # the plate
    m.box([7.5, 2.5, 6], [8.5, 2.75, 10], 'glow'); m.box([6, 2.5, 7.5], [10, 2.75, 8.5], 'glow')
    m.box([7.6, 2.5, 7.6], [8.4, 3, 8.4], 'core')
    for (x, z) in [(6.25, 6.25), (9.75, 6.25), (8, 10)]:
        m.box([x - 0.3, 2.5, z - 0.3], [x + 0.3, 4, z + 0.3], 'iron')
        m.box([x - 0.2, 4, z - 0.2], [x + 0.2, 4.4, z + 0.2], 'glow')
    return m.json(device_display(1.4))


# --- floor relics (Backrooms floor stock) ------------------------------------------------------
# Plain things from each Backrooms floor, with the conjured glow worked into them.

def light_tube():
    """Lobby: a fluorescent tube, its length the glow, iron caps and pins at both ends."""
    m = Model()
    m.box([7.25, -5, 7.25], [8.75, 21, 8.75], 'glow')
    m.box([7.6, -5, 7.6], [8.4, 21, 8.4], 'core')
    for (y0, y1, py0, py1) in [(-6.5, -5, -7.5, -6.5), (21, 22.5, 22.5, 23.5)]:
        m.box([7, y0, 7], [9, y1, 9], 'iron')
        m.box([7.3, py0, 7.85], [7.7, py1, 8.15], 'iron'); m.box([8.3, py0, 7.85], [8.7, py1, 8.15], 'iron')
    return m.json(weapon_display(0.6))

def wet_mop():
    """Lobby: a mop, a long wooden handle and a heavy sodden head of strands dripping glow."""
    m = Model()
    haft(m, -6, 17, w=1.4)
    grip(m, -5, -1, 1.8)
    m.box([6.8, 17, 6.8], [9.2, 19, 9.2], 'iron')             # the clamp
    for i in range(8):                                       # strands hanging round the head
        a = i * math.pi / 4
        x, z = 8 + math.cos(a) * 2.2, 8 + math.sin(a) * 2.2
        m.box([x - 0.6, 18.5, z - 0.6], [x + 0.6, 25 + (i % 3) * 0.6, z + 0.6], 'string')
    m.box([6.6, 18.5, 6.6], [9.4, 26, 9.4], 'string')
    for (x, z, y) in [(5.6, 8, 25.6), (10.3, 8.4, 26.2), (8, 5.7, 26.1), (8.3, 10.4, 25.5)]:
        m.box([x - 0.35, y, z - 0.35], [x + 0.35, y + 1.2, z + 0.35], 'glow')   # drips at the strand ends
    return m.json(weapon_display(0.55, gui_shift=(0, -1)))

def wheel_clamp():
    """Parkade: a yellow wheel clamp, a round plate over the hub with arms reaching round the tyre and a lock."""
    m = Model()
    m.box([3, 0, 6], [13, 10, 8], 'paint')                   # the plate
    m.box([4, 10, 6], [12, 11.5, 8], 'paint'); m.box([4, -1.5, 6], [12, 0, 8], 'paint')
    m.box([6, 3, 5.5], [10, 7, 6], 'glow')                   # the hub boss
    m.box([7, 4, 5.25], [9, 6, 5.5], 'core')
    for x0 in (3, 11.5):                                     # arms round the tyre
        m.box([x0, 1, 8], [x0 + 1.5, 2.5, 14], 'paint')
        m.box([x0, 1, 12.5], [x0 + 1.5, 8, 14], 'paint')
        m.box([x0 + 0.2, 7.2, 12.3], [x0 + 1.3, 8.2, 12.5], 'glow')   # the jaws' teeth
    m.box([11, 10.5, 5], [14, 14, 8], 'iron')                # the lock
    m.box([12, 12, 4.75], [13, 13, 5], 'dark')
    return m.json(device_display(1.1))

def tyre_iron():
    """Parkade: a four-way wheel brace held by one arm, the cross at the top, sockets glowing."""
    m = Model()
    m.box([7.25, -4, 7.25], [8.75, 18, 8.75], 'iron')
    grip(m, -3, 3, 1.9)
    m.box([1, 13.25, 7.25], [15, 14.75, 8.75], 'iron')       # the crossbar
    for (x0, y0, x1, y1) in [(-0.5, 12.5, 1, 15.5), (15, 12.5, 16.5, 15.5)]:
        m.box([x0, y0, 7], [x1, y1, 9], 'iron')
        m.box([x0 - 0.2, y0 + 0.75, 7.5], [x1 + 0.2, y1 - 0.75, 8.5], 'glow')
    m.box([7, 18, 7], [9, 20, 9], 'iron')                     # top socket
    m.box([7.5, 18.4, 7.5], [8.5, 20.2, 8.5], 'glow')
    m.box([6.8, 12.8, 6.8], [9.2, 15.2, 9.2], 'dark')         # the weld
    return m.json(weapon_display(0.7))

def meat_hook():
    """Boiler Rooms: a butcher's S hook on a wooden T handle, a short chain dropping from it to a weight."""
    m = Model()
    m.box([4.5, -1, 7.3], [11.5, 0.5, 8.7], 'wood')          # T handle
    grip(m, 0.5, 4, 1.5)
    m.box([7.4, 4, 7.4], [8.6, 10, 8.6], 'iron')              # shank
    m.box([7.4, 10, 7.4], [11.5, 11.2, 8.6], 'iron')          # over the top
    m.box([10.4, 6.5, 7.45], [11.6, 10, 8.55], 'glow')        # down the far side
    m.box([8.6, 5.4, 7.5], [11.6, 6.5, 8.5], 'glow')          # curling in
    m.box([8.6, 6.5, 7.6], [9.6, 7.8, 8.4], 'core')           # the point, turned up
    for i in range(5):                                       # the chain
        y = -1.6 - i * 1.2
        if i % 2 == 0: m.box([7.4, y - 0.65, 7.8], [8.6, y + 0.65, 8.2], 'iron')
        else: m.box([7.8, y - 0.65, 7.4], [8.2, y + 0.65, 8.6], 'iron')
    m.box([7, -9.2, 7], [9, -7.4, 9], 'iron')
    m.box([7.5, -8.7, 6.8], [8.5, -7.9, 9.2], 'glow')
    return m.json(weapon_display(0.7, gui_shift=(0, 1)))

def saw_blade():
    """Boiler Rooms: a band-saw disc, teeth all round, a glowing arbor hole."""
    m = Model()
    # Minecraft only takes -45..45 in 22.5 steps, so the last spoke is the first turned upright and back 22.5
    for rot, upright in ((None, False), (('z', 22.5, [8, 8, 8]), False), (('z', 45, [8, 8, 8]), False),
                         (('z', -22.5, [8, 8, 8]), True)):
        if upright:
            m.box([5, 2.5, 7.5], [11, 13.5, 8.5], 'iron', rot)
            m.box([7.3, 1.5, 7.6], [8.7, 14.5, 8.4], 'glow', rot)
        else:
            m.box([2.5, 5, 7.5], [13.5, 11, 8.5], 'iron', rot)
            m.box([1.5, 7.3, 7.6], [14.5, 8.7, 8.4], 'glow', rot)  # the teeth, set round the rim
    m.box([5.5, 5.5, 7.4], [10.5, 10.5, 8.6], 'iron')
    m.box([6.75, 6.75, 7.2], [9.25, 9.25, 8.8], 'dark')
    m.box([7.25, 7.25, 7.0], [8.75, 8.75, 9.0], 'core')
    d = json.loads(json.dumps(HANDHELD))
    d['gui'] = {'rotation': [25, -25, 0], 'translation': [0, 0, 0], 'scale': [0.9, 0.9, 0.9]}
    return m.json(d)

def pool_skimmer():
    """Pool Rooms: a long aluminium pole and a square skimmer net, its frame lit."""
    m = Model()
    m.box([7.3, -8, 7.3], [8.7, 17, 8.7], 'white')
    grip(m, -7, -2, 1.8)
    m.box([7, 16, 7], [9, 18, 9], 'iron')                     # the clip
    m.box([2, 18, 7.5], [14, 19, 8.5], 'glow')                # the frame
    m.box([2, 27, 7.5], [14, 28, 8.5], 'glow')
    m.box([2, 19, 7.5], [3, 27, 8.5], 'glow'); m.box([13, 19, 7.5], [14, 27, 8.5], 'glow')
    m.box([3, 19, 7.85], [13, 27, 8.15], 'string')            # the net
    m.box([3, 19.5, 8.15], [13, 21, 9.6], 'string')           # sagging at the bottom
    return m.json(weapon_display(0.48, gui_shift=(0, -2)))

def life_ring():
    """Pool Rooms: a life ring in red and white quarters, a glowing band where they meet."""
    m = Model()
    segs = [(2, 5, 4, 11, 'red'), (12, 5, 14, 11, 'red'), (5, 2, 11, 4, 'white'), (5, 12, 11, 14, 'white'),
            (3, 3, 5, 5, 'white'), (11, 3, 13, 5, 'red'), (3, 11, 5, 13, 'red'), (11, 11, 13, 13, 'white')]
    for (x0, y0, x1, y1, mat) in segs:
        m.box([x0, y0, 6.5], [x1, y1, 9.5], mat)
    for (x0, y0, x1, y1) in [(1.9, 7.4, 4.1, 8.6), (11.9, 7.4, 14.1, 8.6), (7.4, 1.9, 8.6, 4.1), (7.4, 11.9, 8.6, 14.1)]:
        m.box([x0, y0, 6.4], [x1, y1, 9.6], 'glow')
    d = json.loads(json.dumps(HANDHELD))
    d['gui'] = {'rotation': [25, -25, 0], 'translation': [0, 0, 0], 'scale': [0.9, 0.9, 0.9]}
    return m.json(d)

def mannequin_arm():
    """Mall: a mannequin's arm held by the wrist plug: forearm, elbow ball, upper arm, a shoulder joint lit."""
    m = Model()
    m.box([7.2, -4, 7.2], [8.8, -2, 8.8], 'iron')             # the wrist plug
    grip(m, -2, 2, 1.8)
    m.box([6.6, 2, 6.6], [9.4, 10, 9.4], 'skin')              # forearm
    m.box([6.2, 10, 6.2], [9.8, 12.5, 9.8], 'glow')           # elbow ball
    m.box([6.8, 10.6, 6.0], [9.2, 11.9, 6.2], 'core')
    m.box([6, 12.5, 6], [10, 21, 10], 'skin')                 # upper arm
    m.box([5.5, 21, 5.5], [10.5, 24, 10.5], 'skin')           # shoulder cap
    m.box([6.5, 24, 6.5], [9.5, 25, 9.5], 'glow')             # its joint
    m.box([7.5, 2, 9.4], [8.5, 9, 9.55], 'dark')              # a seam
    return m.json(weapon_display(0.6))

def roller_shutter():
    """Mall: a shop's roller shutter on its box, slats down, a lit pull handle."""
    m = Model()
    m.box([0.5, 13, 5], [15.5, 16, 10], 'iron')               # the roller box
    for i in range(12):                                      # slats
        y = 1 + i
        m.box([1, y, 7], [15, y + 0.8, 8.5], 'iron')
        m.box([1, y + 0.8, 7.3], [15, y + 1, 8.2], 'dark')
    m.box([0, 0, 6], [1, 13, 9.5], 'iron'); m.box([15, 0, 6], [16, 13, 9.5], 'iron')   # rails
    m.box([1, 0, 6.8], [15, 1, 8.7], 'iron')                  # bottom bar
    m.box([6, 1.6, 8.5], [10, 2.4, 9.6], 'glow')              # handle
    m.box([6.5, 1.8, 9.6], [9.5, 2.2, 9.9], 'core')
    return m.json(device_display())

def room_key():
    """Hotel: a brass room key on a teardrop fob, its number lit."""
    m = Model()
    m.box([7.4, 3.5, 7.7], [8.6, 10, 8.3], 'gold')            # the shank
    m.box([8.6, 7.5, 7.75], [9.8, 8.4, 8.25], 'gold'); m.box([8.6, 9, 7.75], [9.4, 9.8, 8.25], 'gold')   # bit
    m.box([6.5, 1.5, 7.6], [9.5, 3.5, 8.4], 'gold')           # bow
    m.box([7.5, 0.8, 7.85], [8.5, 1.5, 8.15], 'gold')         # ring
    m.box([6.5, -6, 7.4], [9.5, 0.8, 8.6], 'red')             # the fob
    m.box([7, -7, 7.5], [9, -6, 8.5], 'red')
    m.box([7, -4.5, 7.3], [9, -1, 8.7], 'glow')               # its number
    m.box([7.5, -4, 7.2], [8.5, -1.5, 8.8], 'core')
    return m.json(weapon_display(0.85))

def service_bell():
    """Hotel: a reception desk bell, a dark base and a lit dome with its plunger."""
    m = Model()
    m.box([3, 0, 3], [13, 1.5, 13], 'wood')
    m.box([4, 1.5, 4], [12, 2.5, 12], 'gold')
    m.box([4.5, 2.5, 4.5], [11.5, 5, 11.5], 'glow')
    m.box([5.5, 5, 5.5], [10.5, 6.5, 10.5], 'glow')
    m.box([6.75, 6.5, 6.75], [9.25, 7.25, 9.25], 'gold')
    m.box([7.5, 7.25, 7.5], [8.5, 8.5, 8.5], 'gold')          # the plunger
    m.box([7.25, 8.5, 7.25], [8.75, 9, 8.75], 'core')
    return m.json(device_display(1.3))

def geometry_compass():
    """School: a pair of compasses held by the knob, legs open: a needle point and a pencil lead."""
    m = Model()
    m.box([7.4, -3, 7.4], [8.6, 0, 8.6], 'iron')              # knob
    grip(m, -2.5, -0.5, 1.4)
    m.box([6.6, 0, 7.4], [9.4, 2, 8.6], 'iron')               # the hinge
    for side, mat, tip in [(-1, 'iron', 'core'), (1, 'iron', 'glow')]:
        rot = ('z', side * 22.5, [8, 1, 8])
        m.box([8 + side * 0.8 - 0.5, 2, 7.5], [8 + side * 0.8 + 0.5, 15, 8.5], mat, rot)
        m.box([8 + side * 0.8 - 0.3, 15, 7.7], [8 + side * 0.8 + 0.3, 17.5, 8.3], tip, rot)
    m.box([8.6, 9, 7.45], [10.6, 11, 8.55], 'wood', ('z', 22.5, [8, 1, 8]))   # the pencil collar
    return m.json(weapon_display(0.8))

def metre_stick():
    """School: a wooden metre rule with a lit edge and its marks."""
    m = Model()
    m.box([6.8, -3, 7.6], [9.2, 23, 8.4], 'wood')
    m.box([9.2, -3, 7.7], [9.6, 23, 8.3], 'glow')
    grip(m, -2, 2, 2.6)
    for i in range(10):
        y = 3 + i * 2
        m.box([6.8, y, 8.4], [7.8 + (1 if i % 5 == 4 else 0), y + 0.3, 8.5], 'dark')
    m.box([6.6, 22.5, 7.5], [9.4, 23.3, 8.5], 'iron')         # the brass tip
    return m.json(weapon_display(0.6))

def hardback(blocking=False):
    """Library: a thick clothbound book held as a shield (its cover faces out, +z, as the shield's face does),
    page edges showing, its title lit, a strap behind."""
    m = Model()
    m.box([2, 1, 12.5], [14, 16, 13.5], 'cloth')              # front cover
    m.box([2, 1, 8], [14, 16, 9], 'cloth')                    # back cover
    m.box([1, 1, 8], [2, 16, 13.5], 'cloth')                  # spine
    m.box([2, 1.5, 9], [13.5, 15.5, 12.5], 'paper')           # the pages
    m.box([4, 11, 13.5], [12, 13, 13.9], 'glow')              # title
    m.box([5, 11.5, 13.9], [11, 12.5, 14.1], 'core')
    m.box([5, 4, 13.5], [11, 5, 13.9], 'gold')                # a rule
    m.box([0.8, 3, 7.8], [2.2, 4, 13.7], 'gold'); m.box([0.8, 13, 7.8], [2.2, 14, 13.7], 'gold')   # spine bands
    m.box([6, 6.5, 6.5], [10, 7.75, 8], 'leather')            # strap
    m.box([6, 10, 6.5], [10, 11.25, 8], 'leather')
    m.box([7.25, 7.75, 6.5], [8.75, 10, 7.25], 'wood')        # handle
    out = m.json(shield(blocking)['display'])   # held exactly as the shield it's made like
    if not blocking:
        out['overrides'] = [{'predicate': {'blocking': 1}, 'model': 'relicforge:item/conjured_form/hardback_blocking'}]
    return out

def bookend():
    """Library: a marble bookend on a short handle, its L of stone faced with a lit plaque."""
    m = Model()
    haft(m, -5, 12, w=1.6)
    grip(m, -4, 2, 2.1)
    m.box([6.8, 12, 6.8], [9.2, 13.5, 9.2], 'gold')           # collar
    m.box([3, 13.5, 4.5], [13, 16.5, 11.5], 'marble')         # the base of the L
    m.box([3, 16.5, 4.5], [6.5, 24, 11.5], 'marble')          # its upright
    m.box([6.5, 16.5, 5.5], [7.5, 18, 10.5], 'marble')
    m.box([2.6, 18.5, 6], [3, 22.5, 10], 'glow')              # the plaque
    m.box([2.4, 19.5, 7], [2.6, 21.5, 9], 'core')
    m.box([12.5, 13.5, 4.4], [13.2, 16.5, 11.6], 'glow')      # the striking edge
    return m.json(weapon_display(0.6, gui_shift=(0, -1)))

# --- Nether/End step 7: the plant's and the Interstice's forms ---------------------------------

def vent():
    """Plenum: a floor grate on a flange, steam-glow under its slats, a stub of pipe out of one side."""
    m = Model()
    m.box([3.5, 0, 3.5], [12.5, 1.5, 12.5], 'iron')                 # the flange
    m.box([4.5, 1.5, 4.5], [11.5, 2.0, 11.5], 'glow')               # the steam under the grate
    for i in range(4):                                             # slats, over the glow
        x = 4.75 + i * 1.75
        m.box([x, 2.0, 4.25], [x + 1.0, 3.0, 11.75], 'dark')
    m.box([3.25, 1.5, 3.25], [4.25, 3.25, 12.75], 'iron'); m.box([11.75, 1.5, 3.25], [12.75, 3.25, 12.75], 'iron')
    m.box([12.5, 0.4, 6.6], [15.5, 2.6, 9.4], 'iron')               # the stub
    m.box([14.5, 0.1, 6.3], [15.2, 2.9, 9.7], 'dark')               # its collar
    return m.json(device_display(1.3))

def valve():
    """Plenum: a stub of riser with a red handwheel on top, its hub lit."""
    m = Model()
    m.box([5.5, 0, 5.5], [10.5, 1.5, 10.5], 'iron')                 # foot flange
    m.box([6.5, 1.5, 6.5], [9.5, 9, 9.5], 'iron')                   # the riser
    m.box([6.2, 6.2, 6.2], [9.8, 7.0, 9.8], 'dark')                 # a band round it
    m.box([7.4, 9, 7.4], [8.6, 11, 8.6], 'iron')                    # stem
    m.box([2.5, 11, 2.5], [13.5, 12, 4.0], 'red'); m.box([2.5, 11, 12.0], [13.5, 12, 13.5], 'red')   # the wheel's rim
    m.box([2.5, 11, 4.0], [4.0, 12, 12.0], 'red'); m.box([12.0, 11, 4.0], [13.5, 12, 12.0], 'red')
    m.box([4.0, 11.2, 7.5], [12.0, 11.8, 8.5], 'red'); m.box([7.5, 11.2, 4.0], [8.5, 11.8, 7.0], 'red')   # spokes
    m.box([7.5, 11.2, 9.0], [8.5, 11.8, 12.0], 'red')
    m.box([7.0, 12, 7.0], [9.0, 13, 9.0], 'glow')                   # the hub
    m.box([7.5, 13, 7.5], [8.5, 13.4, 8.5], 'core')
    return m.json(device_display(1.1))

def pipe_run():
    """Plenum: a length of Mainsteel pipe on two saddles, flanged at both ends, a lit gauge on its back."""
    m = Model()
    m.box([1, 5, 5], [15, 11, 11], 'iron')                          # the pipe
    for x in (0, 13.5):                                             # flanges
        m.box([x, 4, 4], [x + 2.5, 12, 12], 'dark')
    for x in (3.5, 10.5):                                           # saddles
        m.box([x, 0, 4.5], [x + 2, 5, 11.5], 'iron')
    m.box([6.5, 11, 6.5], [9.5, 11.5, 9.5], 'dark')                 # the gauge's boss
    m.box([6.75, 11.5, 6.75], [9.25, 14, 9.25], 'iron')
    m.box([7.0, 12, 9.25], [9.0, 13.75, 9.6], 'glow')               # its face
    m.box([7.8, 12.4, 9.6], [8.2, 13.4, 9.8], 'core')
    return m.json(device_display())

def strand():
    """Interstice: a spool of grey strand fibre between two dark cheeks, the free end lit where it pays out."""
    m = Model()
    m.box([2, 1, 1], [14, 15, 2.5], 'dark'); m.box([2, 1, 13.5], [14, 15, 15], 'dark')   # cheeks
    m.box([3, 2, 2.5], [13, 14, 13.5], 'fibre')                     # the wound fibre
    m.box([6.5, 5.5, 0.5], [9.5, 10.5, 1.0], 'iron'); m.box([6.5, 5.5, 15.0], [9.5, 10.5, 15.5], 'iron')   # axle caps
    m.box([12.0, 0, 7.0], [16, 1.5, 9.0], 'fibre')                  # the end paid out
    m.box([15.0, 0.2, 7.3], [16.5, 1.3, 8.7], 'glow')
    return m.json(device_display())

def strand_knot():
    """Interstice: a fist of fibre tied in a knot, three loops crossing, its heart lit."""
    m = Model()
    m.box([5.5, 5.5, 5.5], [10.5, 10.5, 10.5], 'glow')              # the heart
    m.box([6.5, 6.5, 6.5], [9.5, 9.5, 9.5], 'core')
    m.box([3, 6, 4.5], [13, 10, 6], 'fibre'); m.box([3, 6, 10], [13, 10, 11.5], 'fibre')   # loop round y
    m.box([3, 6, 6], [4.5, 10, 10], 'fibre'); m.box([11.5, 6, 6], [13, 10, 10], 'fibre')
    m.box([6, 3, 3.5], [10, 4.5, 12.5], 'fibre'); m.box([6, 11.5, 3.5], [10, 13, 12.5], 'fibre')   # loop round x
    m.box([6.3, 4.5, 3.5], [9.7, 11.5, 4.5], 'fibre'); m.box([6.3, 4.5, 11.5], [9.7, 11.5, 12.5], 'fibre')
    m.box([10.5, 12.0, 7.4], [14.5, 12.8, 8.6], 'fibre')            # a loose end
    return m.json(device_display(1.2))

NETHER_END_MODELS = {'vent': vent, 'valve': valve, 'pipe_run': pipe_run, 'strand': strand, 'strand_knot': strand_knot}

FLOOR_MODELS = {
    'light_tube': light_tube, 'wet_mop': wet_mop, 'wheel_clamp': wheel_clamp, 'tyre_iron': tyre_iron,
    'meat_hook': meat_hook, 'saw_blade': saw_blade, 'pool_skimmer': pool_skimmer, 'life_ring': life_ring,
    'mannequin_arm': mannequin_arm, 'roller_shutter': roller_shutter, 'room_key': room_key, 'service_bell': service_bell,
    'geometry_compass': geometry_compass, 'metre_stick': metre_stick, 'hardback': lambda: hardback(False),
    'hardback_blocking': lambda: hardback(True), 'bookend': bookend,
}
FLOOR_SHADED = {'light_tube', 'wet_mop', 'tyre_iron', 'meat_hook', 'pool_skimmer', 'mannequin_arm', 'room_key',
                'geometry_compass', 'metre_stick', 'bookend'}

FORM_MODELS = {
    'nodachi': nodachi, 'war_fan': war_fan, 'hatchet': hatchet, 'caltrops': caltrops,
    'earthsplitter': earthsplitter, 'kusarigama': kusarigama, 'sai': sai, 'cestus': cestus,
    'throwing_knives': throwing_knives, 'shuriken': shuriken, 'bear_trap': lambda: bear_trap(False),
    'bear_trap_sprung': lambda: bear_trap(True), 'minefield': minefield,
} | FLOOR_MODELS | NETHER_END_MODELS
FORM_SHADED = {'nodachi', 'war_fan', 'hatchet', 'earthsplitter', 'kusarigama', 'sai', 'throwing_knives'} | FLOOR_SHADED

# --- write ------------------------------------------------------------------------------------

MODELS = {
    'blade': blade, 'greataxe': greataxe, 'hammer': hammer, 'spear': spear, 'chakram': chakram,
    'shield': lambda: shield(False), 'gauntlet': gauntlet,
    'dagger': dagger, 'greatsword': greatsword, 'katana': katana, 'rapier': rapier, 'scythe': scythe,
    'mace': mace, 'halberd': halberd, 'staff': staff, 'claws': claws,
    'javelin': javelin, 'harpoon': harpoon, 'flask': flask, 'grenade': grenade,
    'glyph': glyph, 'mine': mine, 'totem': totem, 'snare': snare,
    'pillar': pillar, 'barricade': barricade, 'bridge': bridge, 'dome': dome,
}

# On wielded weapons the glow material takes the face shading (still full-bright) so blades and heads
# show their bevels and form in the hand; only the bright core stays unshaded, reading as the light
# source. Broad glowing surfaces (shield face, bow limbs, flask, devices) stay evenly lit.
SHADED = {'blade', 'greataxe', 'hammer', 'spear', 'dagger', 'greatsword', 'katana', 'rapier', 'scythe',
          'mace', 'halberd', 'staff', 'claws', 'javelin', 'harpoon'}

def write(name, model):
    if name[len('conjured_'):] in SHADED:
        for el in model.get('elements', []):
            if any(f['texture'] == '#glow' for f in el['faces'].values()): el.pop('shade', None)
    resolve(model.get('elements', []))
    with open(f'{MOD}/{name}.json', 'w') as f:
        json.dump(model, f, indent=1)
        f.write('\n')

for form, fn in MODELS.items():
    model = fn()
    if form == 'shield':
        model['overrides'] = [{'predicate': {'blocking': 1}, 'model': 'relicforge:item/conjured_shield_blocking'}]
    write(f'conjured_{form}', model)
write('conjured_shield_blocking', shield(True))

bow = bow_model(0)
bow['overrides'] = [
    {'predicate': {'pulling': 1}, 'model': 'relicforge:item/conjured_bow_pulling_0'},
    {'predicate': {'pulling': 1, 'pull': 0.65}, 'model': 'relicforge:item/conjured_bow_pulling_1'},
    {'predicate': {'pulling': 1, 'pull': 0.9}, 'model': 'relicforge:item/conjured_bow_pulling_2'}]
write('conjured_bow', bow)
for i in range(3):
    write(f'conjured_bow_pulling_{i}', bow_model(i + 1))

os.makedirs(f'{MOD}/conjured_form', exist_ok=True)
for form, fn in FORM_MODELS.items():
    model = fn()
    if form in FORM_SHADED:
        for el in model['elements']:
            if any(f['texture'] == '#glow' for f in el['faces'].values()): el.pop('shade', None)
    resolve(model['elements'])
    with open(f'{MOD}/conjured_form/{form}.json', 'w') as f:
        json.dump(model, f, indent=1)
        f.write('\n')
print('ok')
