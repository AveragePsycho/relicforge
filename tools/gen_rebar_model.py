#!/usr/bin/env python3
"""Terrain spikes as rebar (rf70): writes the relic_spike models and their textures. Run from the repo root:
python3 tools/gen_rebar_model.py   ->  models/block/relic_spike{,_base}.json, textures/block/relic_rebar{,_rubble}.png,
                                       tools/preview/rebar_spikes.png

A spike is a bundle of ribbed rods (tintindex 0: the element's colour) torn up through a chunk of rubble
(untinted). The base block holds the rubble and the rods' lower halves; the tip block carries the rods on,
each ending its own way: snapped short, bent over, hooked. Rods are 2x2 px; bends are separate elements
rotated about the joint, so a bend stays attached whichever way the game turns it.
"""
import json, os, random
from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = 'src/main/resources/assets/relicforge'
TEX = 'relicforge:block/relic_rebar'
RUBBLE = 'relicforge:block/relic_rebar_rubble'

def textures():
    rnd = random.Random(68)
    # Rebar: light grey (it is tinted) with the ribs rebar has (a darker band every third row, offset per
    # column pair so they read as diagonal on a 2 px rod), a bright edge and a little wear.
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16):
            v = 210 + rnd.randint(-6, 6)
            if (y + (x // 2)) % 3 == 0: v -= 70      # ribs
            if x % 2 == 0: v += 18                   # lit edge of each 2 px strip
            if rnd.random() < 0.05: v -= 40          # wear
            v = max(40, min(255, v)); im.putpixel((x, y), (v, v, v, 255))
    im.save(f'{ROOT}/textures/block/relic_rebar.png')
    # Rubble: broken concrete, grey with dark cracks and a few lighter stones.
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16):
            v = 112 + rnd.randint(-14, 14)
            if rnd.random() < 0.08: v += 40
            if (x * 5 + y * 11) % 17 == 0 or (x + 2 * y) % 13 == 0: v -= 45
            v = max(25, min(230, v)); im.putpixel((x, y), (v, v - 2, v - 6, 255))
    im.save(f'{ROOT}/textures/block/relic_rebar_rubble.png')

def box(frm, to, tex, tint=True, rot=None):
    faces = {}
    (x0, y0, z0), (x1, y1, z1) = frm, to
    spans = {'north': (x0, x1, y0, y1), 'south': (x0, x1, y0, y1), 'west': (z0, z1, y0, y1), 'east': (z0, z1, y0, y1),
             'up': (x0, x1, z0, z1), 'down': (x0, x1, z0, z1)}
    for f, (a0, a1, b0, b1) in spans.items():
        # UVs within 0..16: wrap long spans by taking the texture's own height.
        u0 = a0 % 16; u1 = min(16, u0 + (a1 - a0)); v1 = 16 - (b0 % 16); v0 = max(0, v1 - (b1 - b0))
        spec = {'uv': [u0, v0, u1, v1], 'texture': '#' + tex}
        if tint: spec['tintindex'] = 0
        faces[f] = spec
    el = {'from': list(frm), 'to': list(to), 'faces': faces}
    if rot: el['rotation'] = rot
    return el

def rod(x, z, y0, y1):
    return box((x, y0, z), (x + 2, y1, z + 2), 'rebar')

def bent(x, z, y, length, axis, angle):
    """A rod end from height y, turned about the joint: axis x leans toward ±z, axis z toward ±x."""
    return box((x, y, z), (x + 2, y + length, z + 2), 'rebar', rot={'origin': [x + 1, y, z + 1], 'axis': axis, 'angle': angle})

# Rods: (x, z) of the 2x2 rod, and how its top ends in the tip block.
RODS = [(5, 5), (9, 4), (7, 9), (11, 10), (4, 11)]

def base_model():
    els = [
        # Rubble: a broken slab the rods tore up, and two loose chunks (one knocked askew).
        box((3, 0, 3), (13, 3, 13), 'rubble', tint=False),
        box((9, 0, 10), (15, 2, 15), 'rubble', tint=False),
        box((1, 0, 5), (5, 4, 9), 'rubble', tint=False, rot={'origin': [3, 0, 7], 'axis': 'y', 'angle': 22.5}),
    ]
    els += [rod(x, z, 0, 16) for x, z in RODS]
    # Two short stubs splayed out of the slab, snapped off.
    els.append(bent(12, 5, 3, 8, 'z', -22.5))
    els.append(bent(3, 2, 3, 7, 'x', 22.5))
    return {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'ambientocclusion': False,
            'textures': {'particle': TEX, 'rebar': TEX, 'rubble': RUBBLE}, 'elements': els}

def tip_model():
    (ax, az), (bx, bz), (cx, cz), (dx, dz), (ex, ez) = RODS
    # Torn up and splayed: most rods bend outward low down, so the top reads as a burst, not a post.
    els = [
        rod(ax, az, 0, 3), bent(ax, az, 3, 12, 'z', 22.5),     # leaning out over the slab
        rod(bx, bz, 0, 15),                                    # straight up, snapped
        rod(cx, cz, 0, 2), bent(cx, cz, 2, 12, 'x', 22.5),     # leaning out the other way
        rod(dx, dz, 0, 7), bent(dx, dz, 7, 8, 'z', -22.5),     # bent over late
        rod(ex, ez, 0, 4), bent(ex, ez, 4, 6, 'x', -22.5),     # snapped short, askew
    ]
    return {'parent': 'minecraft:block/block', 'render_type': 'minecraft:cutout', 'ambientocclusion': False,
            'textures': {'particle': TEX, 'rebar': TEX, 'rubble': RUBBLE}, 'elements': els}

def write(name, model):
    with open(f'{ROOT}/models/block/{name}.json', 'w') as f:
        json.dump(tidy(model), f, indent=2)
        f.write('\n')

def preview():
    import sys
    sys.path.insert(0, 'tools')
    import preview_models as pm
    base = pm.resolve(pm.load('relicforge:block/relic_spike_base'))
    tip = pm.resolve(pm.load('relicforge:block/relic_spike'))
    both = {'textures': base['textures'], 'elements': base['elements'] + [
        dict(e, **{'from': [e['from'][0], e['from'][1] + 16, e['from'][2]], 'to': [e['to'][0], e['to'][1] + 16, e['to'][2]]},
             **({'rotation': dict(e['rotation'], origin=[e['rotation']['origin'][0], e['rotation']['origin'][1] + 16, e['rotation']['origin'][2]])}
                if 'rotation' in e else {})) for e in tip['elements']]}
    views = [('three quarter', {'rotation': [25, 225, 0], 'scale': [0.8, 0.8, 0.8]}),
             ('side', {'rotation': [10, 160, 0], 'scale': [0.8, 0.8, 0.8]})]
    tints = [('earth', (150, 110, 70)), ('ice', (150, 220, 255)), ('fire', (255, 120, 50))]
    fit, dy = pm.frame([both], [v for _, v in views])
    cells = []
    for tname, tint in tints:
        for vname, v in views:
            cells.append((f'{tname}, {vname}', pm.render(both, {0: tint}, v, 200, fit=fit, dy=dy)))
    os.makedirs('tools/preview', exist_ok=True)
    pm.sheet(cells, 6, 200, 'tools/preview/rebar_spikes.png', cell_bg=(40, 42, 48, 255), page_bg=(24, 25, 29, 255),
             text=(220, 222, 228, 255))

if __name__ == '__main__':
    textures()
    write('relic_spike_base', base_model())
    write('relic_spike', tip_model())
    preview()
    print('ok')
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
