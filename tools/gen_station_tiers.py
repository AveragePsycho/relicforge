#!/usr/bin/env python3
"""The upgraded tiers of the six forge workshop stations. Run by tools/gen_item_models.py after it
writes the base (crude) station models; it can also be run on its own from the repo root:
python3 tools/gen_station_tiers.py

For each station <name> it reads models/block/<name>.json and writes models/block/<name>_tempered.json
and <name>_resonant.json:
  - the bulky metal (anvil, plates) swaps its flat tier tint for a real metal texture with a bevel and
    edge shadows: polished steel for Tempered, dark netherite for Resonant; the thin metal (bands,
    straps, rings, caps) turns to full-bright neon in the tier colour;
  - a low metal plinth under the station, ringed by a neon band;
  - the Bellows Furnace, Forge Anvil, Inscription Table and Quench Trough wear the tier's emblem, a neon
    diamond or ingot on a metal plaque (the Hearth and the Resonance Altar instead get a floating
    diamond or netherite ingot, drawn by client/workshop/StationGemRenderer).
It owns textures/block/workshop/{trim,anvil,anvil_face,neon,emblem,band}_<tier>.png.
Deterministic: rerunning rewrites the same files.
"""
import json, math, os, random
from PIL import Image
import sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
BTEX = f'{ROOT}/textures/block/workshop'
BMOD = f'{ROOT}/models/block'
STATIONS = ('relic_forge', 'bellows_furnace', 'forge_anvil', 'resonance_altar', 'inscription_table', 'quench_trough',
            'athanor', 'mortar', 'crucible', 'alembic', 'sealing_bench')
METAL = ('trim', 'anvil', 'anvil_face')
FULL_BRIGHT = {'block_light': 15, 'sky_light': 15}

# Tier looks: the metal's base colour ramp (shadow, mid, highlight) and the glow colour (edge, core).
TIERS = {
    'tempered': {'metal': ((62, 80, 94), (150, 170, 184), (196, 212, 222)),
                 'glow': ((0, 190, 230), (80, 240, 255)), 'gem': 'diamond'},
    'resonant': {'metal': ((26, 20, 28), (78, 68, 80), (138, 124, 142)),
                 'glow': ((130, 50, 255), (196, 120, 255)), 'gem': 'netherite'},
}

# --- textures -----------------------------------------------------------------------------------

def clamp(v): return max(0, min(255, int(round(v))))
def mix(a, b, t): return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))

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
    lo, mid, hi = TIERS[tier]['metal']
    def fn(x, y, n):
        # Brushed body, a lit top-left bevel, a shadowed bottom-right edge and a soft inner shadow.
        t = 0.5 + 0.08 * math.sin(y * 2.1 + x * 0.3) + n(0.04)
        if kind == 'anvil_face': t = 0.72 - 0.02 * abs(y - 7.5) + n(0.02)
        if kind == 'anvil' and (x * 5 + y * 3) % 9 == 0: t -= 0.12
        if x == 0 or y == 0: t = 0.8
        elif x == 15 or y == 15: t = 0.06
        elif x == 14 or y == 14: t -= 0.16
        c = mix(lo, mid, t / 0.5) if t < 0.5 else mix(mid, hi, (t - 0.5) / 0.5)
        return c
    return fn

def neon_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        # Flat neon in the tier colour, a touch brighter down the middle: no specks.
        return mix(edge, core, 0.45 + 0.3 * math.cos((y - 7.5) * 0.4))
    return fn

def emblem_at(tier, x, y):
    """The tier's mark, a neon outline: a cut diamond (Tempered) or a netherite ingot (Resonant)."""
    if tier == 'tempered':
        d = abs(x - 7.5) + abs(y - 7.5) * 1.15
        return 5.2 <= d <= 7.0 or (abs(x - 7.5) < 1 and abs(y - 7.5) < 1)
    # An ingot seen side on: a trapezoid outline with a line through it.
    if y < 4 or y > 12: return False
    half = 4.5 + (y - 4) * 0.4                                         # wider at the bottom
    inside = abs(x - 7.5) <= half
    edge = inside and (y in (4, 5, 11, 12) or abs(x - 7.5) > half - 1.6)
    return edge or (y == 8 and abs(x - 7.5) < half - 2)

def emblem_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        return mix(edge, core, 0.6) if emblem_at(tier, x, y) else None
    return fn

def band_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        # A bright strip of light, hottest along its middle.
        return mix(edge, core, max(0, 1 - abs(y - 7.5) / 8))
    return fn

def write_textures():
    for tier in TIERS:
        for kind in METAL: paint(f'{kind}_{tier}', metal_fn(tier, kind))
        paint(f'neon_{tier}', neon_fn(tier))
        paint(f'emblem_{tier}', emblem_fn(tier))
        paint(f'band_{tier}', band_fn(tier))

# --- models -------------------------------------------------------------------------------------

def face_materials(el):
    return {f['texture'][1:] for f in el['faces'].values()}

def box(frm, to, tex, rot=None, faces=None, bright=False, full_uv=False):
    el = {'from': [round(v, 3) for v in frm], 'to': [round(v, 3) for v in to], 'faces': {}}
    d = [el['to'][i] - el['from'][i] for i in range(3)]
    sizes = {'north': (d[0], d[1]), 'south': (d[0], d[1]), 'east': (d[2], d[1]), 'west': (d[2], d[1]),
             'up': (d[0], d[2]), 'down': (d[0], d[2])}
    for face, (w, h) in sizes.items():
        if faces and face not in faces: continue
        uv = [0, 0, 16, 16] if full_uv else [0, 0, round(min(16, w), 2), round(min(16, h), 2)]
        el['faces'][face] = {'uv': uv, 'texture': '#' + tex}
    if rot:
        axis, angle, origin = rot
        el['rotation'] = {'angle': angle, 'axis': axis, 'origin': [round(v, 3) for v in origin]}
    if bright:
        el['shade'] = False
        el['forge_data'] = dict(FULL_BRIGHT)
    return el

PLINTH = ([0.25, 0, 0.25], [15.75, 1.25, 15.75])

def plinth(tier):
    """A low metal plinth under the whole station, ringed by a glowing band in the tier colour."""
    (x0, y0, z0), (x1, y1, z1) = PLINTH
    els = [box([x0, y0, z0], [x1, y1, z1], f'trim_{tier}')]
    o, b0, b1 = 0.1, 0.4, 0.85                                          # band: just proud of the sides
    for frm, to in (([x0 - o, b0, z0 - o], [x1 + o, b1, z0]), ([x0 - o, b0, z1], [x1 + o, b1, z1 + o]),
                    ([x0 - o, b0, z0], [x0, b1, z1]), ([x1, b0, z0], [x1 + o, b1, z1])):
        els.append(box(frm, to, f'band_{tier}', bright=True, full_uv=True))
    return els

# The Hearth and the Altar get a floating diamond / netherite ingot (client/workshop/StationGemRenderer,
# not a model); the others wear the tier's emblem on a metal plaque: (x0, y0, x1, y1, z) of the plaque's
# front, block facing north.
EMBLEMS = {
    'bellows_furnace': (4.5, 10.75, 8.5, 14.25, 5.1),     # on the chimney
    'forge_anvil': (6, 1.5, 10, 5.5, 2.6),                # on the stump
    'inscription_table': (6, 5, 10, 9, 1.6),              # hung under the desk's apron
    'quench_trough': (6, 3.25, 10, 7.75, 2.35),           # on the front wall, over the bands
    'athanor': (6.5, 6.9, 9.5, 8.9, 1.6),                 # over the fire mouth
    'mortar': (6, 1, 10, 5, 2.6),                         # on the stump
    'sealing_bench': (6, 5, 10, 9, 1.6),                  # hung under the apron
}

def emblem(spot, tier):
    x0, y0, x1, y1, z = spot
    return [box([x0 - 0.25, y0 - 0.25, z], [x1 + 0.25, y1 + 0.25, z + 0.4], f'trim_{tier}'),
            box([x0, y0, z - 0.1], [x1, y1, z], f'emblem_{tier}', faces=('north',), bright=True, full_uv=True)]

def tier_model(name, base, tier):
    m = json.loads(json.dumps(base))
    m['credit'] = 'Relic Forge, generated by tools/gen_station_tiers.py'
    els = plinth(tier)
    if name in EMBLEMS: els += emblem(EMBLEMS[name], tier)
    for el in base['elements']:
        mats = face_materials(el)
        el = json.loads(json.dumps(el))
        if mats & set(METAL):
            # Thin metal (bands, straps, rings, caps) turns to neon; the bulk stays tier metal.
            thin = min(el['to'][i] - el['from'][i] for i in range(3)) <= 1.3
            for f in el['faces'].values():
                if f['texture'][1:] in METAL:
                    f['texture'] = f"#neon_{tier}" if thin else f"#{f['texture'][1:]}_{tier}"
                    f.pop('tintindex', None)
            if thin:
                el['shade'] = False
                el['forge_data'] = dict(FULL_BRIGHT)
            els.append(el)
        else:
            els.append(el)
    m['elements'] = els
    tex = dict(base['textures'])
    used = {f['texture'][1:] for el in els for f in el['faces'].values()}
    for t in sorted(used):
        tex.setdefault(t, f'relicforge:block/workshop/{t}')
    m['textures'] = {k: v for k, v in tex.items() if k in used or k == 'particle'}
    m['render_type'] = 'minecraft:cutout'
    return m

def main():
    write_textures()
    for name in STATIONS:
        base = json.load(open(f'{BMOD}/{name}.json'))
        for tier in TIERS:
            model = tier_model(name, base, tier)
            resolve(model['elements'])
            with open(f'{BMOD}/{name}_{tier}.json', 'w') as f:
                f.write(json.dumps(model, indent=1) + '\n')

if __name__ == '__main__':
    main()
    print('ok')
