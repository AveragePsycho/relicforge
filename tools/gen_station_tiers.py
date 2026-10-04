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
  - the Hearth and the Resonance Altar get three hovering gems: diamonds for Tempered, netherite ingots
    for Resonant. They live in models/block/workshop_gem_<tier>.json and are drawn bobbing and turning
    by client/workshop/StationGemRenderer at the spots in client/workshop/StationGemSpots.java (also
    written here); the block model carries the dithered shadow under each;
  - the other stations wear the tier's emblem instead, a neon diamond or ingot on a metal plaque.
It owns textures/block/workshop/{trim,anvil,anvil_face,neon,emblem,band}_<tier>.png,
gem_{diamond,netherite}.png and shadow.png.
Deterministic: rerunning rewrites the same files.
"""
import json, math, os, random
from PIL import Image
import sys; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from zfight import resolve

ROOT = 'src/main/resources/assets/relicforge'
BTEX = f'{ROOT}/textures/block/workshop'
BMOD = f'{ROOT}/models/block'
STATIONS = ('relic_forge', 'bellows_furnace', 'forge_anvil', 'resonance_altar', 'inscription_table', 'quench_trough')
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

def diamond(x, y, n):
    # Cut diamond: a bright cyan table, cyan facets, a dark teal girdle line.
    dx, dy = x - 7.5, y - 7.5
    if max(abs(dx), abs(dy)) < 2.5: return 120, 240, 255
    if abs(abs(dx) - abs(dy)) < 0.8: return 40, 150, 160
    facet = {(True, True): 1.0, (False, False): 0.75, (True, False): 0.55, (False, True): 0.35}[(dx > 0, dy > 0)]
    return mix((30, 170, 200), (100, 230, 250), facet)

def netherite(x, y, n):
    # Netherite: near-black brown-violet metal, a bright top edge, glowing violet seams.
    if y == 8 and 2 < x < 13: return 190, 130, 255
    if y == 0 or x == 0: return 96, 84, 100
    if y == 15 or x == 15: return 14, 10, 16
    v = n(6)
    return 66 + 8 * math.sin(x * 1.3) + v, 54 + v, 62 + v

def band_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        # A bright strip of light, hottest along its middle.
        return mix(edge, core, max(0, 1 - abs(y - 7.5) / 8))
    return fn

def shadow(x, y, n):
    # A soft dithered blot: solid in the middle, thinning to a checker, then clear.
    d = math.hypot(x - 7.5, y - 7.5)
    if d < 4.5: return 12, 10, 14
    if d < 7.5 and (x + y) % 2 == 0: return 12, 10, 14
    return None

def write_textures():
    for tier in TIERS:
        for kind in METAL: paint(f'{kind}_{tier}', metal_fn(tier, kind))
        paint(f'neon_{tier}', neon_fn(tier))
        paint(f'emblem_{tier}', emblem_fn(tier))
        paint(f'band_{tier}', band_fn(tier))
    paint('gem_diamond', diamond)
    paint('gem_netherite', netherite)
    paint('shadow', shadow)

# --- models -------------------------------------------------------------------------------------

def face_materials(el):
    return {f['texture'][1:] for f in el['faces'].values()}

def top_at(elements, x, z):
    """The height of the highest unrotated part over (x, z), or 0."""
    h = 0
    for el in elements:
        if 'rotation' in el and el['rotation']['angle'] != 0: continue
        f, t = el['from'], el['to']
        if f[0] <= x <= t[0] and f[2] <= z <= t[2]: h = max(h, t[1])
    return h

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

def gem_diamond(cx, cy, cz, s):
    """A cut diamond: a squat square body turned 45 degrees with a taller point through it."""
    r = ('y', 45, [cx, cy, cz])
    return [box([cx - s, cy - s * 0.55, cz - s], [cx + s, cy + s * 0.55, cz + s], 'gem_diamond', r, bright=True, full_uv=True),
            box([cx - s * 0.55, cy - s * 1.35, cz - s * 0.55], [cx + s * 0.55, cy + s * 0.9, cz + s * 0.55],
                'gem_diamond', r, bright=True, full_uv=True)]

def gem_netherite(cx, cy, cz, s, turn):
    """A netherite ingot: a long block with a narrower top, turned on its own axis."""
    r = ('y', turn, [cx, cy, cz])
    return [box([cx - s * 1.5, cy - s * 0.4, cz - s * 0.8], [cx + s * 1.5, cy + s * 0.25, cz + s * 0.8], 'gem_netherite', r, bright=True, full_uv=True),
            box([cx - s * 1.15, cy + s * 0.25, cz - s * 0.5], [cx + s * 1.15, cy + s * 0.6, cz + s * 0.5], 'gem_netherite', r, bright=True, full_uv=True)]

# Where the three gems hover: angle round the block's centre (degrees, 0 = east), radius, extra lift.
ORBIT = ((-60, 4.5, 0.0), (60, 5.0, 1.0), (180, 4.0, 0.5))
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

# Gems hover only where they suit the station (the Hearth's fire, the Altar's crystal); the others wear
# the tier's emblem on a metal plaque instead: (x0, y0, x1, y1, z) of the plaque's front, block facing north.
GEM_STATIONS = ('relic_forge', 'resonance_altar')
EMBLEMS = {
    'bellows_furnace': (4.5, 10.75, 8.5, 14.25, 5.1),     # on the chimney
    'forge_anvil': (6, 1.5, 10, 5.5, 2.6),                # on the stump
    'inscription_table': (6, 5, 10, 9, 1.6),              # hung under the desk's apron
    'quench_trough': (6, 3.25, 10, 7.75, 2.35),           # on the front wall, over the bands
}

def emblem(spot, tier):
    x0, y0, x1, y1, z = spot
    return [box([x0 - 0.25, y0 - 0.25, z], [x1 + 0.25, y1 + 0.25, z + 0.4], f'trim_{tier}'),
            box([x0, y0, z - 0.1], [x1, y1, z], f'emblem_{tier}', faces=('north',), bright=True, full_uv=True)]

def gem_spots(base):
    """(x, y, z, surface) for each hovering gem: its centre in pixels (block facing north) and the
    height of what lies under it, where its shadow falls."""
    peak = max(e['to'][1] for e in base['elements'])
    floor = base['elements'] + [{'from': PLINTH[0], 'to': PLINTH[1]}]
    out = []
    for ang, rad, lift in ORBIT:
        x = 8 + rad * math.cos(math.radians(ang)); z = 8 + rad * math.sin(math.radians(ang))
        out.append((round(x, 3), round(min(22, peak + 3 + lift), 3), round(z, 3), top_at(floor, x, z)))
    return out

def gem_model(tier):
    """One hovering gem centred on (8, 8, 8). The stations' block entity renderer
    (client/workshop/StationGemRenderer) draws it at each spot, bobbing and turning."""
    els = gem_diamond(8, 8, 8, 1.5) if TIERS[tier]['gem'] == 'diamond' else gem_netherite(8, 8, 8, 1.35, 22.5)
    used = sorted({f['texture'][1:] for el in els for f in el['faces'].values()})
    tex = {t: f'relicforge:block/workshop/{t}' for t in used}
    tex['particle'] = tex[used[0]]
    return {'credit': 'Relic Forge, generated by tools/gen_station_tiers.py', 'parent': 'minecraft:block/block',
            'render_type': 'minecraft:cutout', 'ambientocclusion': False, 'textures': tex, 'elements': els}

def gem_elements(base, tier):
    """The gems as they'd sit at rest, for offline previews (in game the renderer draws them)."""
    out = []
    for x, y, z, _ in gem_spots(base):
        for el in gem_model(tier)['elements']:
            el = json.loads(json.dumps(el))
            d = (x - 8, y - 8, z - 8)
            el['from'] = [round(el['from'][i] + d[i], 3) for i in range(3)]
            el['to'] = [round(el['to'][i] + d[i], 3) for i in range(3)]
            if 'rotation' in el: el['rotation']['origin'] = [round(el['rotation']['origin'][i] + d[i], 3) for i in range(3)]
            out.append(el)
    return out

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
    # The gems themselves are drawn by the renderer; their shadows are part of the block.
    for x, _, z, top in (gem_spots(base) if name in GEM_STATIONS else ()):
        els.append(box([x - 1.6, top + 0.01, z - 1.6], [x + 1.6, top + 0.06, z + 1.6], 'shadow',
                       faces=('up',), full_uv=True))
    m['elements'] = els
    tex = dict(base['textures'])
    used = {f['texture'][1:] for el in els for f in el['faces'].values()}
    for t in sorted(used):
        tex.setdefault(t, f'relicforge:block/workshop/{t}')
    m['textures'] = {k: v for k, v in tex.items() if k in used or k == 'particle'}
    m['render_type'] = 'minecraft:cutout'
    return m

JAVA = 'src/main/java/com/jams/relicforge/client/workshop/StationGemSpots.java'

def write_java(spots):
    rows = []
    for name, ss in spots.items():
        pts = ', '.join('{%sf, %sf, %sf}' % (x, y, z) for x, y, z, _ in ss)
        rows.append(f'            case "{name}" -> new float[][]{{{pts}}};')
    src = f"""package com.jams.relicforge.client.workshop;

/**
 * Where the hovering gems of an upgraded workshop station sit: their centres in model pixels, for the
 * block facing north. Generated by tools/gen_station_tiers.py from the station models; don't edit.
 */
public final class StationGemSpots {{
    private StationGemSpots() {{}}

    /** The spots for a station by its block id path, or none. */
    public static float[][] of(String station) {{
        return switch (station) {{
{chr(10).join(rows)}
            default -> new float[0][];
        }};
    }}
}}
"""
    with open(JAVA, 'w') as f: f.write(src)

def main():
    write_textures()
    spots = {}
    for tier in TIERS:
        with open(f'{BMOD}/workshop_gem_{tier}.json', 'w') as f:
            f.write(json.dumps(gem_model(tier), indent=1) + '\n')
    for name in STATIONS:
        base = json.load(open(f'{BMOD}/{name}.json'))
        if name in GEM_STATIONS: spots[name] = gem_spots(base)
        for tier in TIERS:
            model = tier_model(name, base, tier)
            resolve(model['elements'])
            with open(f'{BMOD}/{name}_{tier}.json', 'w') as f:
                f.write(json.dumps(model, indent=1) + '\n')
    write_java(spots)

if __name__ == '__main__':
    main()
    print('ok')
