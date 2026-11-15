#!/usr/bin/env python3
"""The upgraded tiers of the forge workshop and alchemy lab stations. Run by tools/gen_item_models.py
after it writes the base (crude) station models; it can also be run on its own from the repo root:
python3 tools/gen_station_tiers.py

For each station <name> it reads models/block/<name>.json and writes models/block/<name>_tempered.json
and <name>_resonant.json. The look follows the armour's rank pass (rf160): the tier shows in the metal,
in small accents and in more equipment, not in solid neon.
  - Metal: the bulky metal (anvil, plates) is polished steel (Tempered) or blackened netherite
    (Resonant); the thin metal (bands, straps, rings, caps) is bright riveted steel (Tempered) or
    gilded straps (Resonant). Nothing metal glows.
  - Accents: a low plinth with an inlaid ring on top in the muted tier colour; the tier's emblem
    engraved on a plaque; a few small full-bright chips (cut diamond / amethyst). Resonant adds
    amethyst crystals growing at the corners: the glow grows with the tier, as the armour's does.
  - Equipment: each tier adds kit to the station (tongs, buckets, books, candles, flasks, racks);
    Resonant keeps everything Tempered added and brings more.
The Hearth and the Resonance Altar show their tier through the model alone (no floating item since rf470).
It owns textures/block/workshop/{trim,anvil,anvil_face,strap,inlay,plaque,chip}_<tier>.png and the
prop materials {pages,book_red,book_blue,book_green,sack,candle,flame,cork}.png.
Deterministic: rerunning rewrites the same files.
"""
import json, math, os, random
from PIL import Image
import sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
BTEX = f'{ROOT}/textures/block/workshop'
BMOD = f'{ROOT}/models/block'
# rf767: the Casting Forge (relic_forge) is written by gen_station_parts.py now.
STATIONS = ('bellows_furnace', 'forge_anvil', 'resonance_altar', 'quench_trough',
            'athanor', 'mortar', 'crucible', 'alembic', 'sealing_bench')
METAL = ('trim', 'anvil', 'anvil_face')
FULL_BRIGHT = {'block_light': 15, 'sky_light': 15}
RETIRED = ('neon', 'band', 'emblem')                                    # pre-rf187 textures, removed

# Tier looks: the bulk metal's ramp (shadow, mid, highlight), the strap metal's ramp, the muted inlay
# colour, and the chip's (edge, core).
TIERS = {
    'tempered': {'metal': ((62, 80, 94), (150, 170, 184), (196, 212, 222)),
                 'strap': ((40, 70, 82), (96, 146, 158), (176, 214, 220)),     # blued steel
                 'inlay': ((38, 104, 116), (78, 160, 170)),
                 'chip': ((40, 150, 180), (190, 250, 255))},
    'resonant': {'metal': ((26, 20, 28), (78, 68, 80), (138, 124, 142)),
                 'strap': ((96, 62, 22), (184, 134, 52), (240, 202, 110)),
                 'inlay': ((84, 52, 120), (138, 96, 186)),
                 'chip': ((110, 50, 190), (236, 200, 255))},
}

# --- textures -----------------------------------------------------------------------------------

def clamp(v): return max(0, min(255, int(round(v))))
def mix(a, b, t): return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))
def ramp(r, t):
    lo, mid, hi = r
    t = max(0.0, min(1.0, t))
    return mix(lo, mid, t / 0.5) if t < 0.5 else mix(mid, hi, (t - 0.5) / 0.5)

def paint(name, fn):
    rng = random.Random(name)
    n = lambda a: rng.uniform(-a, a)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            c = fn(x, y, n)
            if c is None: im.putpixel((x, y), (0, 0, 0, 0)); continue
            im.putpixel((x, y), tuple(clamp(v) for v in c[:3]) + (255,))
    im.save(f'{BTEX}/{name}.png')

def metal_fn(tier, kind):
    def fn(x, y, n):
        # Brushed body, a lit top-left bevel, a shadowed bottom-right edge and a soft inner shadow.
        t = 0.5 + 0.08 * math.sin(y * 2.1 + x * 0.3) + n(0.04)
        if kind == 'anvil_face': t = 0.72 - 0.02 * abs(y - 7.5) + n(0.02)
        if kind == 'anvil' and (x * 5 + y * 3) % 9 == 0: t -= 0.12
        if x == 0 or y == 0: t = 0.8
        elif x == 15 or y == 15: t = 0.06
        elif x == 14 or y == 14: t -= 0.16
        return ramp(TIERS[tier]['metal'], t)
    return fn

def strap_fn(tier):
    def fn(x, y, n):
        # Riveted strap metal: brushed along its length, a rivet every eight texels, a dark seam.
        t = 0.55 + 0.1 * math.sin(x * 0.7 + y * 1.9) + n(0.04)
        if y % 8 == 0: t += 0.18
        if y % 8 == 7: t -= 0.22
        if x % 8 == 3 and y % 8 in (3, 4): t = 0.98 if y % 8 == 3 else 0.2
        return ramp(TIERS[tier]['strap'], t)
    return fn

def inlay_fn(tier):
    dark, light = TIERS[tier]['inlay']
    def fn(x, y, n):
        # The plinth's top: tier metal with an inlaid ring two texels in and a lozenge at each corner.
        ring = (x in (2, 13) and 2 <= y <= 13) or (y in (2, 13) and 2 <= x <= 13)
        lozenge = any(abs(x - cx) + abs(y - cy) == 1 for cx, cy in ((2, 2), (13, 2), (2, 13), (13, 13)))
        if ring or lozenge:
            return mix(dark, light, 0.5 + 0.3 * math.sin((x + y) * 0.8))
        if (x in (1, 14) and 1 <= y <= 14) or (y in (1, 14) and 1 <= x <= 14):
            return ramp(TIERS[tier]['metal'], 0.2)                       # the groove's shadow
        return metal_fn(tier, 'trim')(x, y, n)
    return fn

def emblem_at(tier, x, y):
    """The tier's mark: a cut diamond (Tempered) or a netherite ingot (Resonant), as an outline."""
    if tier == 'tempered':
        d = abs(x - 7.5) + abs(y - 7.5) * 1.15
        return 5.2 <= d <= 7.0
    if y < 4 or y > 12: return False
    half = 4.5 + (y - 4) * 0.4                                         # wider at the bottom
    inside = abs(x - 7.5) <= half
    edge = inside and (y in (4, 5, 11, 12) or abs(x - 7.5) > half - 1.6)
    return edge or (y == 8 and abs(x - 7.5) < half - 2)

def plaque_fn(tier):
    dark, light = TIERS[tier]['inlay']
    def fn(x, y, n):
        # The emblem engraved into a metal plaque and filled with the muted tier colour (not lit).
        if emblem_at(tier, x, y) or emblem_at(tier, x + 1, y): return mix(dark, light, 0.35 + 0.4 * (1 - y / 15))
        if emblem_at(tier, x - 1, y - 1): return ramp(TIERS[tier]['metal'], 0.85)   # lit lower lip
        if x == 0 or y == 0: return ramp(TIERS[tier]['metal'], 0.8)
        if x == 15 or y == 15: return ramp(TIERS[tier]['metal'], 0.15)
        return ramp(TIERS[tier]['metal'], 0.55 + n(0.02))                        # a smooth, polished face
    return fn

def chip_fn(tier):
    edge, core = TIERS[tier]['chip']
    def fn(x, y, n):
        # A cut stone: facets meeting in the middle, a dark girdle, one glint.
        dx, dy = x - 7.5, y - 7.5
        facet = 0.25 if (dx > 0) == (dy > 0) else 0
        t = 1 - max(abs(dx), abs(dy)) / 8 + facet
        if (x, y) in ((4, 4), (5, 4), (4, 5)): return (255, 255, 255)
        if x in (0, 15) or y in (0, 15): t *= 0.4
        return mix(edge, core, max(0, min(1, t)))
    return fn

# Prop materials (no tier).
def pages(x, y, n):
    # Book block / paper edge: cream with fine page lines.
    v = -14 if y % 2 else 0
    return 226 + v + n(4), 214 + v + n(4), 178 + v + n(4)

def tex_book(c):
    def fn(x, y, n):
        # Cloth-bound cover: a darker border, a gilt band across the spine.
        edge = 0.7 if x in (0, 15) or y in (0, 15) else 1.0
        if y in (3, 12): return 200 + n(6), 160 + n(6), 70 + n(4)
        return tuple(c[i] * edge + n(6) for i in range(3))
    return fn

def tex_sack(x, y, n):
    weave = 10 if (x + y) % 2 else -6
    return 168 + weave + n(6), 142 + weave + n(6), 98 + weave * 0.7 + n(5)

def tex_candle(x, y, n):
    v = 10 * math.sin(y * 0.6) + n(4)
    if y < 2: v += 14                                                   # the melted top
    return 238 + v, 226 + v, 196 + v * 0.8

def flame(x, y, n):
    t = min(1, math.hypot(x - 7.5, (y - 9) * 0.7) / 8)
    return mix((255, 250, 210), (255, 150, 40), t)

def cork(x, y, n):
    v = n(10) + (-16 if (x * 3 + y * 5) % 7 == 0 else 0)
    return 176 + v, 132 + v, 88 + v

def write_textures():
    """The tier metals and prop materials are painted by tools/kiln_textures.py since plan 09; this writes this
    script's names through it and removes the retired ones."""
    import kiln_textures
    names = {f'{k}_{t}' for t in TIERS for k in METAL + ('strap', 'inlay', 'plaque', 'chip')}
    names |= {'pages', 'book_red', 'book_blue', 'book_green', 'sack', 'candle', 'flame', 'cork'}
    kiln_textures.write_workshop(names)
    for tier in TIERS:
        for old in RETIRED:
            p = f'{BTEX}/{old}_{tier}.png'
            if os.path.exists(p): os.remove(p)

# --- model pieces -------------------------------------------------------------------------------

GLOW = {'flame', 'amethyst', 'chip_tempered', 'chip_resonant', 'brew', 'embers', 'fire'}

def face_materials(el):
    return {f['texture'][1:] for f in el['faces'].values()}

def box(frm, to, tex, rot=None, faces=None, bright=None, full_uv=False):
    el = {'from': [round(v, 3) for v in frm], 'to': [round(v, 3) for v in to], 'faces': {}}
    d = [el['to'][i] - el['from'][i] for i in range(3)]
    assert all(v > 0 for v in d), (frm, to)
    sizes = {'north': (d[0], d[1]), 'south': (d[0], d[1]), 'east': (d[2], d[1]), 'west': (d[2], d[1]),
             'up': (d[0], d[2]), 'down': (d[0], d[2])}
    full_uv = full_uv or tex == 'glass'                                 # glass is a frame: show all of it
    for face, (w, h) in sizes.items():
        if faces and face not in faces: continue
        if full_uv: uv = [0, 0, 16, 16]
        else:
            w, h = max(0.5, min(16, w)), max(0.5, min(16, h))
            u0 = (el['from'][0] * 3 + el['from'][2] * 5) % max(0.01, 16 - w) if w < 16 else 0
            v0 = (el['from'][1] * 7) % max(0.01, 16 - h) if h < 16 else 0
            uv = [round(u0, 2), round(v0, 2), round(u0 + w, 2), round(v0 + h, 2)]
        el['faces'][face] = {'uv': uv, 'texture': '#' + tex}
    if rot:
        axis, angle, origin = rot
        assert angle in (-45, -22.5, 22.5, 45), angle
        el['rotation'] = {'angle': angle, 'axis': axis, 'origin': [round(v, 3) for v in origin]}
    if bright if bright is not None else tex in GLOW:
        el['shade'] = False
        el['forge_data'] = dict(FULL_BRIGHT)
    return el

def chip(x, y, z, tier, s=0.8):
    """A small cut stone set at (x, y, z) (its base centre), turned 45 degrees: the tier's glint."""
    h = s / 2
    return [box([x - h, y, z - h], [x + h, y + s, z + h], f'chip_{tier}', ('y', 45, [x, y, z]), full_uv=True)]

def crystals(x, y, z, s=1.0, lean=1):
    """A little cluster of glowing amethyst: a tall point and two shorter ones leaning out."""
    w = 1.1 * s
    return [box([x - w / 2, y, z - w / 2], [x + w / 2, y + 3.2 * s, z + w / 2], 'amethyst', ('y', 45, [x, y, z])),
            box([x + 0.3 * s, y, z - 0.4 * s], [x + 1.1 * s, y + 2.0 * s, z + 0.4 * s], 'amethyst',
                ('z', -22.5 * lean, [x + 0.7 * s, y, z])),
            box([x - 0.4 * s, y, z + 0.2 * s], [x + 0.4 * s, y + 1.6 * s, z + 1.0 * s], 'amethyst',
                ('x', 22.5, [x, y, z + 0.6 * s]))]

def tongs(x, y, z, length=6.0, axis='x'):
    """Smith's tongs lying flat from (x, y, z): two handles meeting at a rivet, short jaws beyond."""
    def b(a0, a1, c0, c1, y0, y1, mat='iron'):
        return box([a0, y0, c0], [a1, y1, c1], mat) if axis == 'x' else box([c0, y0, a0], [c1, y1, a1], mat)
    j = length * 0.7
    return [b(x if axis == 'x' else z, (x if axis == 'x' else z) + j, (z if axis == 'x' else x),
              (z if axis == 'x' else x) + 0.45, y, y + 0.4),
            b(x if axis == 'x' else z, (x if axis == 'x' else z) + j, (z if axis == 'x' else x) + 0.85,
              (z if axis == 'x' else x) + 1.3, y, y + 0.4),
            b((x if axis == 'x' else z) + j - 0.3, (x if axis == 'x' else z) + j + 0.5, (z if axis == 'x' else x),
              (z if axis == 'x' else x) + 1.3, y, y + 0.55),                                    # rivet block
            b((x if axis == 'x' else z) + j + 0.5, (x if axis == 'x' else z) + length, (z if axis == 'x' else x) + 0.2,
              (z if axis == 'x' else x) + 0.55, y, y + 0.4),
            b((x if axis == 'x' else z) + j + 0.5, (x if axis == 'x' else z) + length, (z if axis == 'x' else x) + 0.75,
              (z if axis == 'x' else x) + 1.1, y, y + 0.4)]

def hammer(x, y, z, length=5.0):
    """A hammer lying flat along x from (x, y, z): an ash handle and an iron head at the far end."""
    return [box([x, y, z + 0.6], [x + length, y + 0.6, z + 1.2], 'planks'),
            box([x + length - 0.4, y, z], [x + length + 1.2, y + 1.5, z + 1.8], 'iron')]

def bucket(x0, z0, w, h, y0, fill='coal', wall='planks', band='iron'):
    """A square bucket / scuttle: four walls, a metal band, and its contents near the brim."""
    t = 0.5
    els = [box([x0, y0, z0], [x0 + w, y0 + h, z0 + t], wall), box([x0, y0, z0 + w - t], [x0 + w, y0 + h, z0 + w], wall),
           box([x0, y0, z0 + t], [x0 + t, y0 + h, z0 + w - t], wall),
           box([x0 + w - t, y0, z0 + t], [x0 + w, y0 + h, z0 + w - t], wall),
           box([x0 + t, y0 + h - 0.8, z0 + t], [x0 + w - t, y0 + h - 0.5, z0 + w - t], fill, faces=('up',))]
    for yb in (y0 + 0.5, y0 + h - 1.1):
        els += [box([x0 - 0.1, yb, z0 - 0.1], [x0 + w + 0.1, yb + 0.5, z0 + w + 0.1], band,
                    faces=('north', 'south', 'east', 'west'))]
    if fill == 'coal':
        els.append(box([x0 + 0.8, y0 + h - 0.6, z0 + 0.9], [x0 + 1.9, y0 + h + 0.3, z0 + 2.0], 'coal'))
    return els

def candle(x, y, z, h=2.0):
    """A candle on a brass dish with a small full-bright flame."""
    return [box([x - 0.9, y, z - 0.9], [x + 0.9, y + 0.3, z + 0.9], 'brass'),
            box([x - 0.45, y + 0.3, z - 0.45], [x + 0.45, y + 0.3 + h, z + 0.45], 'candle'),
            box([x - 0.25, y + 0.3 + h, z - 0.25], [x + 0.25, y + 0.95 + h, z + 0.25], 'flame', full_uv=True)]

def book(x, y, z, w, d, h, cover):
    """A closed book lying flat: boards top and bottom, the spine on the west, pages inset."""
    c = 0.2
    return [box([x, y, z], [x + w, y + c, z + d], cover), box([x, y + h - c, z], [x + w, y + h, z + d], cover),
            box([x, y + c, z], [x + c * 1.5, y + h - c, z + d], cover),
            box([x + c * 1.5, y + c, z + c], [x + w - c, y + h - c, z + d - c], 'pages')]

def flask(x, y, z, s=2.2, fill='brew', stopper='cork'):
    """A squat glass flask with brew in it, a neck and a stopper."""
    return [box([x, y, z], [x + s, y + s, z + s], 'glass'),
            box([x + 0.3, y + 0.2, z + 0.3], [x + s - 0.3, y + s * 0.6, z + s - 0.3], fill),
            box([x + s / 2 - 0.45, y + s, z + s / 2 - 0.45], [x + s / 2 + 0.45, y + s + 0.9, z + s / 2 + 0.45], 'glass'),
            box([x + s / 2 - 0.55, y + s + 0.9, z + s / 2 - 0.55], [x + s / 2 + 0.55, y + s + 1.4, z + s / 2 + 0.55], stopper)]

def scroll(x, y, z, length=4.0):
    """A rolled scroll lying along x, tied with a red wax ribbon."""
    return [box([x, y, z], [x + length, y + 0.9, z + 0.9], 'pages'),
            box([x + length / 2 - 0.3, y - 0.05, z - 0.05], [x + length / 2 + 0.3, y + 0.95, z + 0.95], 'wax')]

def sack(x, y, z, w=3.0, h=3.5, top='powder'):
    """A tied sack of powder, its neck open."""
    return [box([x, y, z], [x + w, y + h, z + w], 'sack'),
            box([x + 0.4, y + h, z + 0.4], [x + w - 0.4, y + h + 0.6, z + w - 0.4], 'sack'),
            box([x + 0.7, y + h + 0.6, z + 0.7], [x + w - 0.7, y + h + 0.9, z + w - 0.7], 'sack'),
            box([x + 0.9, y + h + 0.75, z + 0.9], [x + w - 0.9, y + h + 0.95, z + w - 0.9], top, faces=('up',))]

def ladle(x, y, z, length=5.0):
    """A long-handled iron ladle lying along z from (x, y, z), its bowl at the near end."""
    return [box([x, y, z], [x + 1.8, y + 0.9, z + 1.8], 'iron'),
            box([x + 0.65, y + 0.5, z + 1.8], [x + 1.15, y + 0.9, z + 1.8 + length], 'iron')]

# --- per-station accents and equipment ---------------------------------------------------------
# Block faces north (-z); the plinth top is at y = PLINTH_Y. Each entry gives (tempered kit, resonant
# extras); the Resonant model carries both. Chips are tier-coloured, crystals are amethyst.

PLINTH = ([0.25, 0, 0.25], [15.75, 1.25, 15.75])
PLINTH_Y = 1.25

def kit_relic_forge(tier, more):
    els = tongs(9.5, 12.25, 3.4, 6.5) if not more else []
    if not more:
        els += [box([13.4, 0.5, 0.7], [14.0, 11, 1.3], 'iron', ('x', 22.5, [13.7, 0.5, 1.0]))]  # poker
        els += [box([12.9, 10.5, 0.2], [14.5, 11.2, 0.9], 'iron', ('x', 22.5, [13.7, 0.5, 1.0]))]
        for x, z in ((2, 2), (14, 2), (2, 14), (14, 14)): els += chip(x, 12.5, z, tier, 0.7)
    else:
        els += crystals(2.1, 12.5, 13.9, 1.0) + crystals(13.9, 12.5, 13.9, 0.85, -1)
    return els

def kit_bellows_furnace(tier, more):
    if not more:
        els = bucket(12.6, 0.5, 2.8, 3.0, PLINTH_Y, 'coal', 'iron', f'strap_{tier}')
        els += [box([2, 1.25, 0.5], [2.6, 10, 1.1], 'iron', ('x', 22.5, [2.3, 1.25, 0.8]))]  # poker
        els += chip(6.5, 15.5, 8, tier, 0.7)
        return els
    els = crystals(3.0, 11, 11.8, 0.9) + crystals(10.2, 11, 4.0, 0.7, -1)
    els += [box([0.2, 3, 5.5], [0.75, 8.5, 6.0], 'iron'), box([0.2, 3, 8.5], [0.75, 8.5, 9.0], 'iron'),
            box([0.2, 2.2, 5.3], [0.75, 3, 9.2], 'iron')]                 # tongs hung on the west wall
    return els

def kit_forge_anvil(tier, more):
    if not more:
        els = hammer(0.6, PLINTH_Y, 13.4, 4.5)                             # sledge on the plinth, back-west
        els += tongs(13.6, PLINTH_Y, 3.5, 6.0, axis='z')                   # tongs along the east side
        els += bucket(0.6, 0.6, 2.6, 2.6, PLINTH_Y, 'water', 'planks', f'strap_{tier}')
        return els
    els = crystals(14.6, PLINTH_Y, 14.6, 0.8) + crystals(1.3, PLINTH_Y, 9.5, 0.7, -1)
    for i, x in enumerate((5.5, 7.5, 9.5)):                              # punches stood on the stump
        els.append(box([x, 6, 11.4], [x + 0.6, 7.6 + 0.4 * i, 12.0], 'iron'))
    return els

def kit_resonance_altar(tier, more):
    if not more:
        els = []
        for x, z in ((3, 3), (13, 3), (3, 13), (13, 13)): els += candle(x, 4.75, z, 1.6)
        return els
    els = []
    for x, z, l in ((1.0, 1.0, 1), (15.0, 1.0, -1), (1.0, 15.0, 1), (15.0, 15.0, -1)):
        els += crystals(x, PLINTH_Y, z, 0.75, l)
    for x, z in ((8, 2.0), (8, 14.0), (2.0, 8), (14.0, 8)): els += chip(x, 4.0, z, tier, 0.7)
    return els

def kit_quench_trough(tier, more):
    if not more:
        els = tongs(2.0, PLINTH_Y, 0.6, 6.5)                               # front, on the plinth
        els += bucket(11.2, 0.4, 2.6, 2.4, PLINTH_Y, 'water', 'iron', f'strap_{tier}')
        els += chip(8, 9.0, 3.6, tier, 0.6)
        return els
    # A drying rack at the back: two posts, a crossbar, and a pair of tongs hung from it.
    els = [box([0.75, PLINTH_Y, 13.6], [1.75, 13, 14.6], f'strap_{tier}'),
           box([14.25, PLINTH_Y, 13.6], [15.25, 13, 14.6], f'strap_{tier}'),
           box([0.5, 12.25, 13.4], [15.5, 13.25, 14.8], 'planks')]
    for x in (5.0, 10.0):
        els += [box([x, 7.5, 13.9], [x + 0.4, 12.25, 14.3], 'iron'), box([x + 0.9, 7.5, 13.9], [x + 1.3, 12.25, 14.3], 'iron'),
                box([x - 0.1, 9.8, 13.8], [x + 1.4, 10.4, 14.4], 'iron')]
    els += crystals(0.9, PLINTH_Y, 1.0, 0.65) + crystals(15.0, PLINTH_Y, 4.0, 0.6, -1)
    return els

def kit_athanor(tier, more):
    if not more:
        els = []
        for x, z in ((2.9, 2.9), (13.1, 2.9), (2.9, 13.1), (13.1, 13.1)): els += chip(x, 10, z, tier, 0.7)
        els += bucket(0.3, 0.3, 2.2, 2.2, PLINTH_Y, 'coal', 'iron', f'strap_{tier}')
        return els
    els = flask(11.6, 10, 2.4, 1.8) + crystals(3.0, 10, 12.6, 0.8)
    els += crystals(13.0, 10, 13.0, 0.7, -1)
    els += [box([4.25, 13.25, 4.25], [11.75, 13.75, 11.75], f'strap_{tier}')]   # a gilt girdle round the egg
    return els

def kit_mortar(tier, more):
    if not more:
        els = sack(0.6, PLINTH_Y, 12.0, 3.0, 3.2)
        els += [box([12.8, PLINTH_Y, 0.8], [13.4, PLINTH_Y + 0.3, 4.6], 'iron'),          # spatula
                box([12.5, PLINTH_Y, 4.6], [13.7, PLINTH_Y + 0.3, 6.0], 'iron')]
        els += chip(8, 7.0, 3.1, tier, 0.6)
        return els
    els = flask(0.6, PLINTH_Y, 0.6, 1.8) + flask(0.6, PLINTH_Y, 3.0, 1.6, 'powder') + flask(13.4, PLINTH_Y, 12.8, 1.8)
    els += crystals(14.8, PLINTH_Y, 1.2, 0.7, -1)
    return els

def kit_crucible(tier, more):
    if not more:
        els = ladle(13.6, 1.5, 4.0, 5.0)
        els += tongs(1.6, 1.5, 13.2, 5.5)
        for x, z in ((2.75, 2.75), (13.25, 2.75), (8.0, 13.25)): els += chip(x, 4.0, z, tier, 0.6)
        return els
    return crystals(1.6, 1.5, 1.6, 0.75) + crystals(14.3, 1.5, 14.0, 0.75, -1) + bucket(11.4, 11.4, 3.2, 2.6, 1.5, 'coal', 'iron', f'strap_{tier}')

def kit_alembic(tier, more):
    if not more:
        els = flask(10.8, PLINTH_Y, 1.0, 2.4)                              # a second receiver, waiting
        els += chip(5, 8.5, 3.6, tier, 0.6)
        els += candle(1.6, PLINTH_Y, 1.6, 1.6)
        return els
    # A condenser coil at the back and a rack of three phials.
    els = []
    for i in range(4):
        y = PLINTH_Y + 0.4 + i * 1.6
        els += [box([10.5, y, 11.0], [14.5, y + 0.7, 11.7], 'copper'), box([10.5, y, 14.0], [14.5, y + 0.7, 14.7], 'copper'),
                box([10.5, y, 11.7], [11.2, y + 0.7, 14.0], 'copper'), box([13.8, y, 11.7], [14.5, y + 0.7, 14.0], 'copper')]
    els += [box([10.4, PLINTH_Y, 10.9], [11.1, 8.0, 11.6], f'strap_{tier}'), box([13.9, PLINTH_Y, 14.1], [14.6, 8.0, 14.8], f'strap_{tier}')]
    els += [box([1.0, PLINTH_Y, 12.0], [8.0, PLINTH_Y + 0.6, 14.5], 'planks')]
    for x in (1.6, 3.9, 6.2):
        els += [box([x, PLINTH_Y + 0.6, 12.6], [x + 1.2, PLINTH_Y + 3.6, 13.8], 'glass'),
                box([x + 0.2, PLINTH_Y + 0.7, 12.8], [x + 1.0, PLINTH_Y + 2.2, 13.6], 'brew')]
    els += crystals(14.8, PLINTH_Y, 3.6, 0.65, -1)
    return els

def kit_sealing_bench(tier, more):
    if not more:
        els = candle(2.8, 10, 11.6, 2.0)
        els += book(3.5, 3, 5, 3.5, 4.5, 1.2, 'book_green') + scroll(8.6, 3, 6.0, 4.0)
        els += chip(7.5, 9.0, 1.5, tier, 0.6)
        return els
    els = flask(12.4, 10, 10.0, 2.0) + crystals(13.6, 10, 7.6, 0.6)
    els += [box([1.2, 10, 8.4], [4.0, 10.6, 9.6], 'wax'), box([1.4, 10.6, 8.6], [3.8, 10.9, 9.4], 'wax')]  # a seal block
    els += book(9.5, 3, 9.5, 3.0, 2.5, 1.0, 'book_red')
    return els

KITS = {name: globals()[f'kit_{name}'] for name in STATIONS}

# The Hearth and the Altar show the tier through their kit alone; the others
# wear the tier's emblem, engraved on a metal plaque: (x0, y0, x1, y1, z) of the plaque's front.
EMBLEMS = {
    'bellows_furnace': (4.5, 10.75, 8.5, 14.25, 5.1),     # on the chimney
    'forge_anvil': (6, 1.5, 10, 5.5, 2.6),                # on the stump
    'quench_trough': (6, 3.25, 10, 7.75, 2.35),           # on the front wall, over the bands
    'athanor': (6.5, 6.9, 9.5, 8.9, 1.6),                 # over the fire mouth
    'mortar': (6, 1, 10, 5, 2.6),                         # on the stump
    'sealing_bench': (6, 4.5, 9, 7.5, 1.6),               # hung under the apron
}

def plinth(tier):
    """A low plinth under the station: tier metal, an inlaid ring on top, strap-metal corner brackets."""
    (x0, y0, z0), (x1, y1, z1) = PLINTH
    els = [box([x0, y0, z0], [x1, y1, z1], f'trim_{tier}', faces=('north', 'south', 'east', 'west', 'down')),
           box([x0, y1 - 0.01, z0], [x1, y1, z1], f'inlay_{tier}', faces=('up',), full_uv=True)]
    o, w = 0.1, 2.2
    for cx, sx in ((x0, 1), (x1, -1)):
        for cz, sz in ((z0, 1), (z1, -1)):
            xa, xb = sorted((cx - sx * o, cx + sx * w)); za, zb = sorted((cz - sz * o, cz + sz * 0.5))
            els.append(box([xa, y0, za], [xb, y1 + 0.15, zb], f'strap_{tier}'))
            xa, xb = sorted((cx - sx * o, cx + sx * 0.5)); za, zb = sorted((cz - sz * o, cz + sz * w))
            els.append(box([xa, y0, za], [xb, y1 + 0.15, zb], f'strap_{tier}'))
    return els

def emblem(spot, tier):
    x0, y0, x1, y1, z = spot
    return [box([x0 - 0.25, y0 - 0.25, z], [x1 + 0.25, y1 + 0.25, z + 0.4], f'strap_{tier}'),
            box([x0, y0, z - 0.1], [x1, y1, z], f'plaque_{tier}', faces=('north',), full_uv=True)]

def tier_model(name, base, tier):
    m = json.loads(json.dumps(base))
    m['credit'] = 'Relic Forge, generated by tools/gen_station_tiers.py'
    els = plinth(tier)
    if name in EMBLEMS: els += emblem(EMBLEMS[name], tier)
    els += [recolour(el, tier) for el in base['elements']]
    els += KITS[name](tier, False)
    if tier == 'resonant': els += KITS[name](tier, True)
    return finish(m, base, els)

def recolour(el, tier):
    """An element in the tier's metal: thin metal (bands, straps, rings, caps) turns to strap metal, the bulk to tier metal."""
    mats = face_materials(el)
    el = json.loads(json.dumps(el))
    if mats & set(METAL):
        thin = min(el['to'][i] - el['from'][i] for i in range(3)) <= 1.3
        for f in el['faces'].values():
            if f['texture'][1:] in METAL:
                f['texture'] = f"#strap_{tier}" if thin else f"#{f['texture'][1:]}_{tier}"
                f.pop('tintindex', None)
    return el

def finish(m, base, els):
    m['elements'] = els
    tex = dict(base['textures'])
    used = {f['texture'][1:] for el in els for f in el['faces'].values()}
    for t in sorted(used):
        tex.setdefault(t, f'relicforge:block/workshop/{t}')
    m['textures'] = {k: v for k, v in tex.items() if k in used or k == 'particle'}
    m['render_type'] = 'minecraft:cutout'
    return m

def part_models(name):
    """Plan 01 (living blocks): the station's moving parts written by tools/gen_item_models.py, {part: model}."""
    out = {}
    for fn in sorted(os.listdir(BMOD)):
        if fn.startswith(f'{name}__') and fn.endswith('.json') and fn != f'{name}__whole.json':
            out[fn[len(name) + 2:-5]] = json.load(open(f'{BMOD}/{fn}'))
    return out

def main():
    write_textures()
    for name in STATIONS:
        base = json.load(open(f'{BMOD}/{name}.json'))
        parts = part_models(name)
        for tier in TIERS:
            model = tier_model(name, base, tier)
            resolve(model['elements'])
            out = {f'{name}_{tier}': model}
            if parts:
                # Plan 01: each moving part in the tier's metal, and the whole (static and parts) for items and the guide.
                whole = json.loads(json.dumps(model))
                for pn, pm in parts.items():
                    pt = finish({'credit': model['credit'], 'parent': pm.get('parent', 'minecraft:block/block')}, pm,
                                [recolour(el, tier) for el in pm['elements']])
                    if 'ambientocclusion' in pm: pt['ambientocclusion'] = pm['ambientocclusion']
                    out[f'{name}_{tier}__{pn}'] = pt
                    whole['elements'] += json.loads(json.dumps(pt['elements']))
                    whole['textures'].update(pt['textures'])
                resolve(whole['elements'])
                out[f'{name}_{tier}__whole'] = whole
            for fname, mm in out.items():
                with open(f'{BMOD}/{fname}.json', 'w') as f:
                    f.write(json.dumps(mm, indent=1) + '\n')

if __name__ == '__main__':
    main()
    print('ok')
