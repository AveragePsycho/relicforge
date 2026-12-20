#!/usr/bin/env python3
"""The Bloom's growth blocks (outbreak thread G, approved by Jams 2026-12-15): models, textures, blockstates, item
models and the "simple" resource pack.

Shapes follow the approved mockups (zombie-outbreak/dressing/ in the project files), authored on a 2 px grid and merged
into boxes. Detail lives in the texture, not the geometry: every model is at most MAX_BOXES boxes (performance plan),
checked here and by BloomModelsTest. Every box face maps into one shared 32x32 material texture (4x4 cells of 8 px):
bloom/growth.png for overgrown cities, bloom/growth_ashen.png for ashen ones, so a block's two looks are the same model
with a texture swap. The film is a flat multiface block like glow lichen, one quad per face.

Writes:
  assets/relicforge/textures/block/bloom/{growth,growth_ashen,film_1..3,film_ashen_1..3}.png
  assets/relicforge/models/block/bloom/*.json, models/item/bloom_*.json, blockstates/bloom_*.json
  resourcepacks/bloom_simple/  (pack.mcmeta + models/block/bloom/*.json with 2..6 boxes each)

Run from the repo root: python3 tools/gen_bloom_blocks.py. Deterministic.
"""
import json, math, os, random, sys
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402

ROOT = 'src/main/resources'
A = f'{ROOT}/assets/relicforge'
SIMPLE = f'{ROOT}/resourcepacks/bloom_simple'
MAX_BOXES = 24
MAX_SIMPLE = 6
G = 8  # grid cells per block (2 px each)

# ---- materials: one 8x8 cell each in a 32x32 texture ------------------------------------------------------------
MATS = ['m1', 'm2', 'm3', 'spot', 'cap', 'cap2', 'gill', 'fibre', 'fibre2', 'strand', 'sac', 'sac2', 'vein', 'puff', 'glow', 'bed']
PAL = {
    'overgrown': dict(m1=0x66733F, m2=0x4E5E30, m3=0x8E9566, spot=0xE4DDB8, cap=0xA8492F, cap2=0xC98A43, gill=0xE6D8B0,
                      fibre=0xD8CFB0, fibre2=0xB8925A, strand=0x4F7A34, sac=0xCFC98E, sac2=0xB7B477, vein=0x6F8A3A,
                      puff=0xC8D49A, glow=0xA7B97A, bed=0x7A6448),
    # Ashen (Jams 2026-12-20: the pale mould read as pigeon droppings): soot and charcoal, ash grey highlights, ember specks.
    'ashen': dict(m1=0x3B3734, m2=0x2B2826, m3=0x67615B, spot=0xF2A050, cap=0x433D3B, cap2=0x5E5650, gill=0xE0783A,
                  fibre=0x58524D, fibre2=0x3F3A37, strand=0x6A625C, sac=0xC49A86, sac2=0xA27464, vein=0xE0783A,
                  puff=0x5C5650, glow=0xC8743E, bed=0x5A524C),
}


def rgb(h):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255)


def shade(c, f):
    return tuple(max(0, min(255, int(round(v * f)))) for v in c)


def paint_materials(biome):
    p = PAL[biome]
    img = Image.new('RGBA', (32, 32))
    px = img.load()
    rng = random.Random(7 if biome == 'overgrown' else 8)
    for i, m in enumerate(MATS):
        ox, oy = (i % 4) * 8, (i // 4) * 8
        base = rgb(p[m])
        for x in range(8):
            for y in range(8):
                f = 1 + rng.uniform(-0.06, 0.06)
                if m in ('gill', 'glow'):
                    f *= 0.86 if x % 2 else 1.06           # lamellae
                elif m in ('fibre', 'fibre2', 'strand'):
                    f *= 0.92 if (x + (y // 3)) % 3 == 0 else 1.03  # streaks
                elif m in ('cap', 'cap2') and rng.random() < 0.08:
                    f *= 1.35                              # flecks
                elif m in ('sac', 'sac2') and (x + y) % 5 == 0 and rng.random() < 0.5:
                    px[ox + x, oy + y] = rgb(p['vein']) + (255,)
                    continue
                elif m in ('m1', 'm2', 'm3') and rng.random() < 0.12:
                    f *= rng.choice([0.8, 1.2])
                px[ox + x, oy + y] = shade(base, f) + (255,)
    return img


def paint_film(biome, tier):
    """Alpha mould patches; denser with the stage."""
    p = PAL[biome]
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = img.load()
    rng = random.Random(30 + tier + (0 if biome == 'overgrown' else 9))
    dens = {1: 0.34, 2: 0.58, 3: 0.86}[tier]

    def n(x, y, s):
        return (math.sin(x * 1.7 + s) + math.sin(y * 1.3 + s * 2) + math.sin((x + y) * 0.9 + s * 3)) / 6 + 0.5
    for x in range(16):
        for y in range(16):
            v = 0.65 * n(x, y, 1.1) + 0.35 * rng.random()
            if v < dens:
                r = rng.random()
                c = p['spot'] if r < 0.04 else p['m3'] if r < 0.2 else p['m2'] if r < 0.55 else p['m1']
                px[x, y] = shade(rgb(c), rng.uniform(0.94, 1.06)) + (255,)
    return img


# ---- shapes on the 2 px grid: {(x, y, z): material}, wall growth hangs on the north face (z = 0) ------------------

def disc(out, cx, y, cz, r, d, top, under, rows=None):
    for x in range(G):
        for z in range(G):
            if ((x - cx) / (r + .5)) ** 2 + ((z - cz) / (d + .5)) ** 2 <= 1:
                out[(x, y, z)] = under
                if top and ((x - cx) / (r - .3 if r > 1 else r)) ** 2 + ((z - cz) / (d - .3 if d > 1 else d)) ** 2 <= 1:
                    out[(x, y + 1, z)] = top


def bracket(tier):
    out = {}
    specs = [(3.5, 1, 3, 2), (3, 4, 3, 3), (4, 6, 2, 2)][:tier]
    for cx, y, r, d in specs:
        for x in range(G):
            for z in range(0, d + 1):
                if ((x - cx) / (r + .5)) ** 2 + (z / (d + .5)) ** 2 <= 1:
                    out[(x, y, z)] = 'gill'
                    out[(x, y + 1, z)] = 'cap' if z < d else 'cap2'
    top = max(s[1] for s in specs) + 1
    for y in range(0, top + 1):
        for x in (3, 4):
            out.setdefault((x, y, 0), 'm2')
    return out


def caps(tier):
    out = {}
    spots = [(2, 2, 2, 1), (5, 5, 3, 1), (2, 6, 2, 1), (5, 1, 4, 2)][:tier + 1]
    if tier == 3:
        spots[3] = (5, 2, 4, 2)
    for cx, cz, h, r in spots:
        for y in range(h):
            out[(cx, y, cz)] = 'fibre'
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                if 0 <= x < G and 0 <= z < G and (x - cx) ** 2 + (z - cz) ** 2 <= r * r + 0.5 and (x, h, z) not in out:
                    out[(x, h, z)] = 'cap'
    return out


def curtain(tier):
    out = {}
    for x in range(G):
        out[(x, 7, 3)] = 'm2'
        out[(x, 7, 4)] = 'm2'
    rng = random.Random(4 + tier)
    cols = [0, 1, 2, 3, 4, 5, 6, 7] if tier >= 3 else [0, 2, 3, 5, 7]
    for x in cols:
        z = rng.choice([3, 4])
        L = rng.randint(3, 7)
        for y in range(7 - L, 7):
            out[(x, y, z)] = 'fibre2' if y == 7 - L else 'strand'
    return out


def ellipsoid(out, cx, cy, cz, rx, ry, rz, mat, alt=None):
    for x in range(G):
        for y in range(G):
            for z in range(G):
                if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 + ((z - cz) / rz) ** 2 <= 1:
                    out[(x, y, z)] = mat


def sac(hanging):
    out = {}
    if hanging:
        for y in (6, 7):
            out[(3, y, 3)] = out[(4, y, 3)] = out[(3, y, 4)] = out[(4, y, 4)] = 'fibre2'
        ellipsoid(out, 3.5, 3.2, 3.5, 3.1, 3.0, 3.1, 'sac')
    else:
        ellipsoid(out, 3.5, 2.6, 3.5, 3.0, 2.8, 3.0, 'sac')
        for x in range(1, 7):
            for z in range(1, 7):
                if (x, 0, z) not in out:
                    out[(x, 0, z)] = 'm2'
    return out


def puffball():
    out = {}
    ellipsoid(out, 3.5, 0.6, 3.5, 2.8, 2.6, 2.8, 'puff')
    ellipsoid(out, 6.5, 0.2, 6.5, 1.2, 1.3, 1.2, 'puff')
    for x in range(G):
        for z in range(G):
            if (x, 0, z) not in out and 2 < x + z < 11 and abs(x - z) < 5:
                out[(x, 0, z)] = 'm2'
    return out


def stalk():
    """16 cells tall (two blocks): lower 0..7, upper 8..15."""
    out = {}
    for y in range(16):
        w0, w1 = (2, 6) if y < 9 else (3, 5)
        for x in range(w0, w1):
            for z in range(w0, w1):
                out[(x, y, z)] = 'fibre2' if (y // 2) % 2 else 'fibre'
        if y in (4, 10):
            for x in range(w0 - 1, w1 + 1):
                for z in range(w0 - 1, w1 + 1):
                    out.setdefault((x, y, z), 'gill')
    for x in range(1, 7):
        for z in range(1, 7):
            out[(x, 15, z)] = 'cap2' if 2 <= x <= 5 and 2 <= z <= 5 else 'gill'
    return out


def gills():
    out = {}
    for cx, y, r, d in [(3.5, 0, 3, 3), (3, 3, 3, 2), (4.5, 5, 3, 3)]:
        for x in range(G):
            for z in range(d + 1):
                if ((x - cx) / (r + .5)) ** 2 + (z / (d + .5)) ** 2 <= 1:
                    out[(x, y, z)] = 'glow'
                    out[(x, y + 1, z)] = 'cap'
    for y in range(G):
        for x in (3, 4):
            out.setdefault((x, y, 0), 'm2')
    return out


def nest(tier):
    """8 wide by 16 long (two blocks along z): a matted rim, a hollow down the middle."""
    out = {}
    for x in range(G):
        for z in range(16):
            rim = x in (0, 7) or z in (0, 15)
            inner = 2 <= x <= 5 and 2 <= z <= 13
            if rim:
                out[(x, 0, z)] = 'fibre2'
                if 1 <= z <= 14 or 1 <= x <= 6:
                    out[(x, 1, z)] = 'm2'
            elif inner:
                out[(x, 0, z)] = 'bed' if tier == 1 and (z // 4) % 2 == 0 else 'fibre'
            else:
                out[(x, 0, z)] = 'm1'
                out[(x, 1, z)] = 'm1'
    if tier >= 2:
        for x, z in ((0, 3), (7, 9), (0, 12)):
            out[(x, 2, z)] = 'fibre2'
    if tier >= 3:
        for x, z in ((1, 1), (6, 14), (6, 1)):
            out[(x, 2, z)] = 'fibre'
            out[(x, 3, z)] = 'cap'
    return out


# ---- boxes -------------------------------------------------------------------------------------------------------

def merge(cells, by_material=True):
    """Greedy box merge over cells: [(x0, y0, z0, x1, y1, z1, mat)] in grid units, exclusive upper bounds."""
    left = dict(cells)
    boxes = []
    for p in sorted(cells, key=lambda q: (q[1], q[2], q[0])):
        if p not in left:
            continue
        m = left[p]
        same = (lambda q: q in left and (left[q] == m or not by_material))
        x, y, z = p
        x1 = x + 1
        while same((x1, y, z)):
            x1 += 1
        z1 = z + 1
        while all(same((xx, y, z1)) for xx in range(x, x1)):
            z1 += 1
        y1 = y + 1
        while all(same((xx, y1, zz)) for xx in range(x, x1) for zz in range(z, z1)):
            y1 += 1
        for xx in range(x, x1):
            for yy in range(y, y1):
                for zz in range(z, z1):
                    left.pop((xx, yy, zz), None)
        boxes.append((x, y, z, x1, y1, z1, m))
    return boxes


def element(box, scale=2.0):
    x0, y0, z0, x1, y1, z1, m = box
    i = MATS.index(m)
    u0, v0 = (i % 4) * 4, (i // 4) * 4
    fr = [x0 * scale, y0 * scale, z0 * scale]
    to = [x1 * scale, y1 * scale, z1 * scale]
    size = {'north': (to[0] - fr[0], to[1] - fr[1]), 'south': (to[0] - fr[0], to[1] - fr[1]),
            'east': (to[2] - fr[2], to[1] - fr[1]), 'west': (to[2] - fr[2], to[1] - fr[1]),
            'up': (to[0] - fr[0], to[2] - fr[2]), 'down': (to[0] - fr[0], to[2] - fr[2])}
    faces = {}
    for f, (w, h) in size.items():
        uw, vh = min(w, 8) / 2, min(h, 8) / 2
        faces[f] = {'texture': '#mat', 'uv': [u0, v0, u0 + uw, v0 + vh]}
    return {'from': fr, 'to': to, 'faces': faces}


def model(boxes, scale=2.0, y_off=0):
    els = []
    for b in boxes:
        e = element(b, scale)
        e['from'][1] -= y_off
        e['to'][1] -= y_off
        els.append(e)
    return zfight.tidy({'parent': 'minecraft:block/block', 'ambientocclusion': False, 'render_type': 'minecraft:cutout',
                        'textures': {'mat': 'relicforge:block/bloom/growth', 'particle': 'relicforge:block/bloom/growth'},
                        'elements': els})


def simple_boxes(cells):
    """The simple detail set: the shape at 4 px, material ignored, at most MAX_SIMPLE of the biggest boxes."""
    coarse = {}
    counts = {}
    for (x, y, z), m in cells.items():
        k = (x // 2, y // 2, z // 2)
        counts.setdefault(k, {}).setdefault(m, 0)
        counts[k][m] += 1
    for k, ms in counts.items():
        if sum(ms.values()) >= 3:
            coarse[k] = max(ms, key=ms.get)
    boxes = merge(coarse, by_material=False)
    boxes.sort(key=lambda b: -(b[3] - b[0]) * (b[4] - b[1]) * (b[5] - b[2]))
    out = []
    for b in boxes[:MAX_SIMPLE]:
        sub = [coarse[(x, y, z)] for x in range(b[0], b[3]) for y in range(b[1], b[4]) for z in range(b[2], b[5])]
        out.append(b[:6] + (max(sorted(set(sub)), key=sub.count),))   # sorted: ties never follow the hash seed
    return out


def split_y(cells, lo, hi):
    return {(x, y - lo, z): m for (x, y, z), m in cells.items() if lo <= y < hi}


def split_z(cells, lo, hi):
    return {(x, y, z - lo): m for (x, y, z), m in cells.items() if lo <= z < hi}


# ---- the blocks --------------------------------------------------------------------------------------------------

def shapes():
    """model name -> cells (each fits one block, 8 cells a side)."""
    s = {}
    for t in (1, 2, 3):
        s[f'bracket_{t}'] = bracket(t)
        s[f'caps_{t}'] = caps(t)
        s[f'curtain_{t}'] = curtain(t)
        n = nest(t)
        s[f'nest_{t}_foot'] = split_z(n, 0, 8)
        s[f'nest_{t}_head'] = split_z(n, 8, 16)
    s['sac_hanging'] = sac(True)
    s['sac_floor'] = sac(False)
    s['puffball'] = puffball()
    st = stalk()
    s['stalk_lower'] = split_y(st, 0, 8)
    s['stalk_upper'] = split_y(st, 8, 16)
    s['gills'] = gills()
    return s


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(data, f, indent=2)
        f.write('\n')


def ashen_child(name):
    return {'parent': f'relicforge:block/bloom/{name}',
            'textures': {'mat': 'relicforge:block/bloom/growth_ashen', 'particle': 'relicforge:block/bloom/growth_ashen'}}


FACING_Y = {'north': 0, 'east': 90, 'south': 180, 'west': 270}


def variants_for(block):
    """blockstate variants: key -> model (and rotation)."""
    v = {}
    for ash in ('false', 'true'):
        sfx = '_ashen' if ash == 'true' else ''
        if block in ('bracket', 'caps', 'curtain'):
            for t in (1, 2, 3):
                if block == 'bracket':
                    for f, y in FACING_Y.items():
                        v[f'ashen={ash},facing={f},tier={t}'] = {'model': f'relicforge:block/bloom/bracket_{t}{sfx}', 'y': y}
                else:
                    v[f'ashen={ash},tier={t}'] = {'model': f'relicforge:block/bloom/{block}_{t}{sfx}'}
        elif block == 'gills':
            for f, y in FACING_Y.items():
                v[f'ashen={ash},facing={f}'] = {'model': f'relicforge:block/bloom/gills{sfx}', 'y': y}
        elif block == 'sac':
            for h in ('false', 'true'):
                v[f'ashen={ash},hanging={h}'] = {'model': f'relicforge:block/bloom/sac_{"hanging" if h == "true" else "floor"}{sfx}'}
        elif block == 'puffball':
            v[f'ashen={ash}'] = {'model': f'relicforge:block/bloom/puffball{sfx}'}
        elif block == 'stalk':
            for h in ('lower', 'upper'):
                v[f'ashen={ash},half={h}'] = {'model': f'relicforge:block/bloom/stalk_{h}{sfx}'}
        elif block == 'nest':
            for t in (1, 2, 3):
                # foot at the block's own spot, head one block on along +z (axis z) or +x (axis x)
                for axis, yrot in (('z', 0), ('x', 270)):
                    for part in ('foot', 'head'):
                        v[f'ashen={ash},axis={axis},part={part},tier={t}'] = {'model': f'relicforge:block/bloom/nest_{t}_{part}{sfx}', 'y': yrot}
    return v


def film_state():
    parts = []
    rots = {'north': {}, 'south': {'y': 180}, 'east': {'y': 90}, 'west': {'y': 270}, 'up': {'x': 270}, 'down': {'x': 90}}
    for ash in ('false', 'true'):
        for t in (0, 1, 2, 3):   # tier 0 = a patch's loose fringe (drawn by client/bloom/FilmModel; fallback film_1)
            for face, rot in rots.items():
                apply = {'model': f'relicforge:block/bloom/film_{max(1, t)}{"_ashen" if ash == "true" else ""}', 'uvlock': True}
                apply.update(rot)
                parts.append({'when': {face: 'true', 'ashen': ash, 'tier': str(t)}, 'apply': apply})
    return {'multipart': parts}


def film_model(t, ashen):
    tex = f'relicforge:block/bloom/film_{"ashen_" if ashen else ""}{t}'
    return {'ambientocclusion': False, 'render_type': 'minecraft:cutout',
            'textures': {'particle': tex, 'film': tex},
            'elements': [{'from': [0, 0, 0.1], 'to': [16, 16, 0.1], 'shade': True,
                          'faces': {'north': {'texture': '#film', 'uv': [0, 0, 16, 16]},
                                    'south': {'texture': '#film', 'uv': [0, 0, 16, 16]}}}]}


BLOCKS = ['film', 'bracket', 'caps', 'curtain', 'sac', 'puffball', 'stalk', 'gills', 'nest']
ITEM_MODEL = {'film': None, 'bracket': 'bracket_3', 'caps': 'caps_3', 'curtain': 'curtain_3', 'sac': 'sac_floor',
              'puffball': 'puffball', 'stalk': 'stalk_lower', 'gills': 'gills', 'nest': 'nest_2_foot'}


def main():
    tex = f'{A}/textures/block/bloom'
    os.makedirs(tex, exist_ok=True)
    paint_materials('overgrown').save(f'{tex}/growth.png')
    paint_materials('ashen').save(f'{tex}/growth_ashen.png')
    # film textures (the particulate field and the 16 px fallbacks): tools/gen_bloom_film.py
    counts = {}
    for name, cells in shapes().items():
        assert all(0 <= x < G and 0 <= y < G and 0 <= z < G for x, y, z in cells), name
        boxes = merge(cells)
        counts[name] = len(boxes)
        assert len(boxes) <= MAX_BOXES, f'{name}: {len(boxes)} boxes > {MAX_BOXES}'
        write(f'{A}/models/block/bloom/{name}.json', model(boxes))
        write(f'{A}/models/block/bloom/{name}_ashen.json', ashen_child(name))
        simple = simple_boxes(cells)
        write(f'{SIMPLE}/assets/relicforge/models/block/bloom/{name}.json', model(simple, scale=4.0))
    for t in (1, 2, 3):
        write(f'{A}/models/block/bloom/film_{t}.json', film_model(t, False))
        write(f'{A}/models/block/bloom/film_{t}_ashen.json', film_model(t, True))
    for b in BLOCKS:
        write(f'{A}/blockstates/bloom_{b}.json', film_state() if b == 'film' else {'variants': variants_for(b)})
        if ITEM_MODEL[b]:
            write(f'{A}/models/item/bloom_{b}.json', {'parent': f'relicforge:block/bloom/{ITEM_MODEL[b]}'})
        else:
            # a mat of film one pixel thick (no flat sprites: core.NoFlatItemTest)
            tex = 'relicforge:block/bloom/film_3'
            faces = {f: {'texture': '#film', 'uv': [0, 0, 16, 16] if f in ('up', 'down') else [0, 0, 16, 1]} for f in ('north', 'south', 'east', 'west')}
            faces.update({f: {'texture': '#film', 'uv': [0, 0, 16, 16]} for f in ('up', 'down')})
            write(f'{A}/models/item/bloom_film.json', {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout',
                                                      'textures': {'particle': tex, 'film': tex},
                                                      'elements': [{'from': [0, 0, 0], 'to': [16, 1, 16], 'faces': faces}]})
    write(f'{SIMPLE}/pack.mcmeta', {'pack': {'pack_format': 15, 'description': 'Bloom growth: simple shapes'}})
    print('boxes per model:', ', '.join(f'{k} {v}' for k, v in counts.items()))


if __name__ == '__main__':
    main()
