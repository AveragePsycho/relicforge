#!/usr/bin/env python3
"""The Exosuit's items as 3D cuboid models: the nine forged modules and the Exo Schematic.

Writes:
  textures/item/exo/{frame,dark,blueprint,line,brass}.png and textures/item/exo/<module>{,_glow}.png
  models/item/exo_module_<module>.json   one model per module, each on a little steel mount
  models/item/exo_module.json            the blank mount, picking its module by relicforge:module ((ordinal + 1) / 16,
                                         client/exo/ExoClientSetup)
  models/item/exo_schematic.json         a rolled blueprint held by a brass clip

Colours match ExoModule's (the suit draws the same colours on the player). Lit parts are unshaded and full-bright.
Deterministic: rerunning leaves every file byte-identical. Run from the repo root:  python3 tools/gen_exo_items.py
"""
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_item_models import Model, object_display, write, IMOD, ROOT  # noqa: E402

TEX = f'{ROOT}/textures/item/exo'
os.makedirs(TEX, exist_ok=True)
NS = 'item/exo'

# ExoModule order and colours.
MODULES = [('plating', 0x9AA3AE), ('servos', 0x6FC3D8), ('shield', 0x7FA8FF), ('heat_sink', 0x5ED6B4),
           ('blade', 0xE0E4EA), ('drone', 0x8CE07A), ('thrusters', 0xFF9A3C), ('beam', 0xFF5A6E),
           ('launcher', 0xFFD24A)]


def rgb(c): return (c >> 16) & 255, (c >> 8) & 255, c & 255
def clamp(v): return max(0, min(255, int(round(v))))


def paint(name, fn):
    rng = random.Random(name)
    n = lambda a: rng.uniform(-a, a)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), tuple(clamp(v) for v in fn(x, y, n)) + (255,))
    im.save(f'{TEX}/{name}.png')


def frame(x, y, n):
    rivet = 26 if (x % 5 == 2 and y % 5 == 2) else 0
    edge = 14 if x in (0, 15) or y in (0, 15) else 0
    v = 62 + rivet + edge + n(4)
    return v, v + 2, v + 8

def dark(x, y, n):
    v = 28 + (8 if (x + y) % 4 == 0 else 0) + n(3)
    return v, v, v + 4

def blueprint(x, y, n):
    grid = 22 if x % 4 == 0 or y % 4 == 0 else 0
    return 34 + grid + n(3), 72 + grid + n(4), 150 + grid + n(5)

def line(x, y, n):
    v = 228 + n(6)
    return v, v, 246

def brass(x, y, n):
    hi = 30 if (x + y) % 6 == 0 else 0
    edge = -30 if x in (0, 15) or y in (0, 15) else 0
    v = n(8)
    return 222 + hi + edge + v, 178 + hi + edge + v, 74 + edge + v

def paint_of(col):
    r, g, b = rgb(col)
    def fn(x, y, n):
        # Enamelled plate: lighter at the top, a dark seam every few pixels and a bright bevel.
        lit = 1.08 - y / 40
        seam = 0.72 if y in (5, 11) or x in (0, 15) else 1
        bevel = 1.18 if y == 0 else 1
        k = lit * seam * bevel
        v = n(5)
        return r * k + v, g * k + v, b * k + v
    return fn

def glow_of(col):
    r, g, b = rgb(col)
    def fn(x, y, n):
        core = 1 - min(1, ((x - 7.5) ** 2 + (y - 7.5) ** 2) / 90)
        return r + (255 - r) * core * 0.8 + n(4), g + (255 - g) * core * 0.8 + n(4), b + (255 - b) * core * 0.8 + n(4)
    return fn


for name, fn in (('frame', frame), ('dark', dark), ('blueprint', blueprint), ('line', line), ('brass', brass)):
    paint(name, fn)
for mid, col in MODULES:
    paint(mid, paint_of(col))
    paint(mid + '_glow', glow_of(col))


def model(mid=None):
    glow = {mid + '_glow'} if mid else set()
    return Model(NS, glow=glow)


def mount(m):
    """The steel mount every module sits on: a plate with two clamp lugs and a socket light."""
    m.box([3, 0, 3], [13, 1.5, 13], 'frame')
    m.box([2, 0.5, 6], [3, 2.5, 10], 'dark')
    m.box([13, 0.5, 6], [14, 2.5, 10], 'dark')
    m.box([4, 1.5, 4], [12, 2, 12], 'dark')


def plating(m, p, g):
    m.box([4, 2, 4.5], [12, 4, 11.5], p)
    m.box([4.5, 4, 5], [11.5, 5.5, 11], p)
    m.box([5.5, 5.5, 5.5], [10.5, 6.5, 10.5], p)
    for x in (4.6, 10.6):
        m.box([x, 4, 11.5], [x + 0.8, 4.8, 11.9], 'frame')
    m.box([7, 6.5, 7.5], [9, 7, 8.5], g)

def servos(m, p, g):
    for x in (4, 9):
        m.box([x, 2, 5], [x + 3, 9, 8], 'dark')
        m.box([x - 0.4, 2, 4.6], [x + 3.4, 4, 8.4], p)
        m.box([x - 0.4, 7, 4.6], [x + 3.4, 9, 8.4], p)
        m.box([x + 0.8, 4, 8], [x + 2.2, 7, 8.6], g)
    m.box([4, 9, 4.5], [12, 10, 8.5], 'frame')

def shield(m, p, g):
    m.box([3.5, 2, 6], [12.5, 11, 7.5], p)
    m.box([4.5, 11, 6], [11.5, 12, 7.5], p)
    m.box([5.5, 1.5, 5.5], [10.5, 2.5, 8], 'dark')
    m.box([6.5, 4, 7.5], [9.5, 9, 8.2], g)
    m.box([3, 3, 7.5], [3.8, 10, 8], 'frame')
    m.box([12.2, 3, 7.5], [13, 10, 8], 'frame')

def heat_sink(m, p, g):
    m.box([4.5, 2, 5], [11.5, 3.5, 11], 'dark')
    for i in range(6):
        x = 4.6 + i * 1.2
        m.box([x, 3.5, 5.5], [x + 0.6, 9, 10.5], p)
    m.box([4.5, 4, 7.5], [11.5, 5, 8.5], g)

def blade(m, p, g):
    m.box([5, 2, 6], [11, 4, 10], 'dark')
    m.box([7, 4, 7.25], [9, 13.5, 8.75], p)
    m.box([7.4, 13.5, 7.5], [8.6, 15, 8.5], p)
    m.box([7.75, 15, 7.75], [8.25, 15.6, 8.25], p)
    m.box([6.6, 4, 7.6], [7, 12, 8.4], g)
    m.box([9, 4, 7.6], [9.4, 12, 8.4], g)

def drone(m, p, g):
    m.box([6, 2, 7], [10, 6, 9], 'dark')
    m.box([5, 6, 5], [11, 9, 11], p)
    m.box([6.5, 6.5, 11], [9.5, 8.5, 11.5], g)
    for x, z in ((2, 2), (11, 2), (2, 11), (11, 11)):
        m.box([x, 7.5, z], [x + 3, 8, z + 3], 'frame')
    m.box([4.5, 7, 4.5], [11.5, 7.5, 11.5], 'dark')

def thrusters(m, p, g):
    for x in (3.5, 9):
        m.box([x, 2, 5], [x + 3.5, 10, 8.5], p)
        m.box([x + 0.3, 10, 5.3], [x + 3.2, 11, 8.2], 'frame')
        m.box([x + 0.5, 11, 5.5], [x + 3, 13, 8], 'dark')
        m.box([x + 1, 11.5, 6], [x + 2.5, 13.2, 7.5], g)
    m.box([6.5, 5, 6], [9.5, 8, 7.5], 'frame')

def beam(m, p, g):
    m.box([5, 2, 5], [11, 6, 11], p)
    m.box([6.5, 6, 6.5], [9.5, 8, 9.5], 'frame')
    m.box([7, 8, 7], [9, 14, 9], 'dark')
    for y in (9, 11, 13):
        m.box([6.6, y, 6.6], [9.4, y + 0.6, 9.4], 'frame')
    m.box([7.3, 14, 7.3], [8.7, 15, 8.7], g)
    m.box([5.4, 3, 11], [10.6, 5, 11.4], g)

def launcher(m, p, g):
    m.box([3.5, 2, 4], [12.5, 9, 12], p)
    m.box([3.5, 9, 4], [12.5, 9.5, 12], 'frame')
    for x in (4.5, 7, 9.5):
        for y in (3, 5.7):
            m.box([x, y, 12], [x + 2, y + 2, 12.4], 'dark')
            m.box([x + 0.6, y + 0.6, 12.4], [x + 1.4, y + 1.4, 12.6], g)
    m.box([12.5, 4, 6], [13.5, 7, 10], 'frame')

SHAPES = {'plating': plating, 'servos': servos, 'shield': shield, 'heat_sink': heat_sink, 'blade': blade,
          'drone': drone, 'thrusters': thrusters, 'beam': beam, 'launcher': launcher}


def module_model(mid):
    m = model(mid)
    mount(m)
    SHAPES[mid](m, mid, mid + '_glow')
    return {'credit': 'Relic Forge, generated by tools/gen_exo_items.py', 'textures': m.textures(mid),
            'elements': m.elements, 'display': object_display(gui=0.95, ty=1.5)}


def blank_model():
    m = model()
    mount(m)
    return {'credit': 'Relic Forge, generated by tools/gen_exo_items.py', 'textures': m.textures('frame'),
            'elements': m.elements, 'display': object_display(gui=0.95, ty=1.5),
            'overrides': [{'predicate': {'relicforge:module': round((i + 1) / 16, 4)},
                           'model': f'relicforge:item/exo_module_{mid}'} for i, (mid, _) in enumerate(MODULES)]}


def schematic_model():
    m = Model(NS)
    # A rolled sheet lying across, the loose end unrolled flat in front with its drawing showing.
    m.box([2, 0, 3], [14, 3, 6], 'blueprint')
    m.box([2.5, 3, 3.5], [13.5, 3.5, 5.5], 'blueprint')
    m.box([2.5, 0, 6], [13.5, 0.5, 13], 'blueprint', face_mat={'up': 'blueprint'})
    for z in (7, 9, 11):
        m.box([3.5, 0.5, z], [10 if z != 9 else 12, 0.6, z + 0.4], 'line')
    m.box([8, 0.5, 7.5], [8.4, 0.6, 12], 'line')
    m.box([7, -0.2, 2.6], [9, 3.9, 6.4], 'brass')
    m.box([1.5, 0.5, 3.5], [2, 2.5, 5.5], 'dark')
    m.box([14, 0.5, 3.5], [14.5, 2.5, 5.5], 'dark')
    return {'credit': 'Relic Forge, generated by tools/gen_exo_items.py', 'textures': m.textures('blueprint'),
            'elements': m.elements, 'display': object_display(gui=1.0, rot=(30, -30, 0), ty=2)}


if __name__ == '__main__':
    for mid, _ in MODULES:
        write(f'{IMOD}/exo_module_{mid}.json', module_model(mid))
    write(f'{IMOD}/exo_module.json', blank_model())
    write(f'{IMOD}/exo_schematic.json', schematic_model())
