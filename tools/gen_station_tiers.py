#!/usr/bin/env python3
"""The upgraded tiers of the six forge workshop stations. Run by tools/gen_item_models.py after it
writes the base (crude) station models; it can also be run on its own from the repo root:
python3 tools/gen_station_tiers.py

For each station <name> it reads models/block/<name>.json and writes models/block/<name>_tempered.json
and <name>_resonant.json:
  - the metal (trim, anvil, anvil_face) swaps its flat tier tint for a real metal texture with a
    bevel and edge shadows: polished steel for Tempered, dark netherite for Resonant;
  - every metal and stone part gets a thin full-bright shell (cutout, mostly clear) carrying a
    lattice of inlay lines (metal) or cracks (stone) that glow in the tier's colour;
  - a low metal plinth under the station, ringed by a band glowing in the tier colour;
  - three gems hover over the station: diamonds for Tempered, netherite ingots for Resonant. They live
    in models/block/workshop_gem_<tier>.json and are drawn bobbing and turning by
    client/workshop/StationGemRenderer at the spots in client/workshop/StationGemSpots.java (also
    written here); the block model carries the dithered shadow under each.
It owns textures/block/workshop/{trim,anvil,anvil_face,inlay,veins,halo,band}_<tier>.png,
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
STONE = ('stone', 'stone_dark')
FULL_BRIGHT = {'block_light': 15, 'sky_light': 15}

# Tier looks: the metal's base colour ramp (shadow, mid, highlight) and the glow colour (edge, core).
TIERS = {
    'tempered': {'metal': ((70, 92, 108), (176, 200, 214), (236, 250, 255)),
                 'glow': ((60, 210, 230), (200, 255, 255)), 'gem': 'diamond'},
    'resonant': {'metal': ((26, 20, 28), (78, 68, 80), (138, 124, 142)),
                 'glow': ((150, 80, 255), (236, 196, 255)), 'gem': 'netherite'},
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

def inlay_at(x, y):
    """The inlay: diagonal lines every 8 texels, so even a one-texel strip of it shows a dot."""
    return (x + y) % 8 == 3

def metal_fn(tier, kind):
    lo, mid, hi = TIERS[tier]['metal']
    def fn(x, y, n):
        # Brushed body, a lit top-left bevel, a shadowed bottom-right edge and a soft inner shadow.
        t = 0.5 + 0.08 * math.sin(y * 2.1 + x * 0.3) + n(0.04)
        if kind == 'anvil_face': t = 0.72 - 0.02 * abs(y - 7.5) + n(0.02)
        if kind == 'anvil' and (x * 5 + y * 3) % 9 == 0: t -= 0.12
        if x == 0 or y == 0: t = 0.92
        elif x == 15 or y == 15: t = 0.06
        elif x == 14 or y == 14: t -= 0.16
        if kind == 'trim' and x % 8 == 3 and y % 8 == 3: t = 1.0               # rivet head
        if kind == 'trim' and x % 8 == 4 and y % 8 == 4: t = 0.1               # its shadow
        if kind != 'anvil_face' and inlay_at(x, y) and 0 < x < 15 and 0 < y < 15: t = 0.02   # inlay groove
        c = mix(lo, mid, t / 0.5) if t < 0.5 else mix(mid, hi, (t - 0.5) / 0.5)
        return c
    return fn

def inlay_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        if not (inlay_at(x, y) and 0 < x < 15 and 0 < y < 15): return None
        return mix(edge, core, 0.35 + 0.35 * math.sin(x * 0.9 + y * 0.7) + n(0.1))
    return fn

def crack_set(seed):
    """A few short random-walk cracks across a 16x16 tile."""
    rng = random.Random(seed)
    pts = set()
    for _ in range(2):
        x, y = rng.randrange(16), rng.randrange(16)
        for _ in range(rng.randint(4, 6)):
            pts.add((x % 16, y % 16))
            x += rng.choice((-1, 0, 1)); y += rng.choice((1, 1, 0))
    return pts

def veins_fn(tier):
    edge, core = TIERS[tier]['glow']
    pts = crack_set('veins_' + tier)
    def fn(x, y, n):
        if (x, y) not in pts: return None
        return mix(edge, core, 0.2 + n(0.15) + 0.2)
    return fn

def diamond(x, y, n):
    # Cut diamond: a white table, cyan facets, a dark teal girdle line.
    dx, dy = x - 7.5, y - 7.5
    if max(abs(dx), abs(dy)) < 2.5: return 236, 255, 255
    if abs(abs(dx) - abs(dy)) < 0.8: return 40, 150, 160
    facet = {(True, True): 1.0, (False, False): 0.75, (True, False): 0.55, (False, True): 0.35}[(dx > 0, dy > 0)]
    return mix((50, 190, 205), (170, 250, 255), facet + n(0.05))

def netherite(x, y, n):
    # Netherite: near-black brown-violet metal, a bright top edge, glowing violet seams.
    if y == 8 and 2 < x < 13: return 190, 130, 255
    if y == 0 or x == 0: return 120, 104, 122
    if y == 15 or x == 15: return 14, 10, 16
    v = n(6)
    return 66 + 8 * math.sin(x * 1.3) + v, 54 + v, 62 + v

def halo_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        # A dithered ring of light: denser near the middle, a few sparks at the edge.
        d = math.hypot(x - 7.5, y - 7.5)
        if d > 7.5 or d < 3: return None
        keep = (x + y) % 2 == 0 if d < 5.5 else (x * 3 + y * 5) % 7 == 0
        return mix(core, edge, (d - 3) / 4.5) if keep else None
    return fn

def band_fn(tier):
    edge, core = TIERS[tier]['glow']
    def fn(x, y, n):
        # A bright strip of light, hottest along its middle.
        return mix(edge, core, max(0, 1 - abs(y - 7.5) / 8) + n(0.08))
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
        paint(f'inlay_{tier}', inlay_fn(tier))
        paint(f'veins_{tier}', veins_fn(tier))
        paint(f'halo_{tier}', halo_fn(tier))
        paint(f'band_{tier}', band_fn(tier))
    paint('gem_diamond', diamond)
    paint('gem_netherite', netherite)
    paint('shadow', shadow)

# --- models -------------------------------------------------------------------------------------

def face_materials(el):
    return {f['texture'][1:] for f in el['faces'].values()}

def shell(el, tex, pad=0.02):
    """A full-bright copy of an element a hair larger, every face showing tex at the same UVs."""
    s = json.loads(json.dumps(el))
    s['from'] = [round(max(-16, v - pad), 3) for v in el['from']]
    s['to'] = [round(min(32, v + pad), 3) for v in el['to']]
    for f in s['faces'].values():
        f['texture'] = '#' + tex
        f.pop('tintindex', None)
    s['shade'] = False
    s['forge_data'] = dict(FULL_BRIGHT)
    return s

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

def halo(cx, cy, cz, r, tier):
    """Two crossed upright planes of glow behind a gem, so it reads lit from any side."""
    out = []
    for ang in (45, -45):
        out.append(box([cx - r, cy - r, cz], [cx + r, cy + r, cz], f'halo_{tier}', ('y', ang, [cx, cy, cz]),
                       faces=('north', 'south'), bright=True, full_uv=True))
    return out

# Where the three gems hover: angle round the block's centre (degrees, 0 = east), radius, extra lift.
ORBIT = ((-60, 4.5, 0.0), (60, 5.0, 1.0), (180, 4.0, 0.5))
PLINTH = ([0.25, 0, 0.25], [15.75, 1.25, 15.75])

def plinth(tier):
    """A low metal plinth under the whole station, ringed by a glowing band in the tier colour."""
    (x0, y0, z0), (x1, y1, z1) = PLINTH
    slab = box([x0, y0, z0], [x1, y1, z1], f'trim_{tier}')
    els = [slab, shell(slab, f'inlay_{tier}')]
    o, b0, b1 = 0.1, 0.4, 0.85                                          # band: just proud of the sides
    for frm, to in (([x0 - o, b0, z0 - o], [x1 + o, b1, z0]), ([x0 - o, b0, z1], [x1 + o, b1, z1 + o]),
                    ([x0 - o, b0, z0], [x0, b1, z1]), ([x1, b0, z0], [x1 + o, b1, z1])):
        els.append(box(frm, to, f'band_{tier}', bright=True, full_uv=True))
    return els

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
    """One hovering gem centred on (8, 8, 8) with its halo. The stations' block entity renderer
    (client/workshop/StationGemRenderer) draws it at each spot, bobbing and turning."""
    els = gem_diamond(8, 8, 8, 1.5) if TIERS[tier]['gem'] == 'diamond' else gem_netherite(8, 8, 8, 1.35, 22.5)
    els += halo(8, 8, 8, 2.1, tier)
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

def tier_model(base, tier):
    m = json.loads(json.dumps(base))
    m['credit'] = 'Relic Forge, generated by tools/gen_station_tiers.py'
    els = plinth(tier)
    for el in base['elements']:
        mats = face_materials(el)
        el = json.loads(json.dumps(el))
        if mats & set(METAL):
            for f in el['faces'].values():
                if f['texture'][1:] in METAL:
                    f['texture'] = f"#{f['texture'][1:]}_{tier}"
                    f.pop('tintindex', None)
            els.append(el)
            els.append(shell(el, f'inlay_{tier}'))
        elif mats & set(STONE):
            els.append(el)
            els.append(shell(el, f'veins_{tier}'))
        else:
            els.append(el)
    # The gems themselves are drawn by the renderer; their shadows are part of the block.
    for x, _, z, top in gem_spots(base):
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
        spots[name] = gem_spots(base)
        for tier in TIERS:
            model = tier_model(base, tier)
            resolve(model['elements'])
            with open(f'{BMOD}/{name}_{tier}.json', 'w') as f:
                f.write(json.dumps(model, indent=1) + '\n')
    write_java(spots)

if __name__ == '__main__':
    main()
    print('ok')
