#!/usr/bin/env python3
"""Contact sheet of block and item models as they look in the inventory (Nether/End model pass). Handles the vanilla
block parents the expansion used (cube_all, cube, cube_bottom_top, orientable, the trapdoor template) and flat
item/generated sprites, on top of tools/preview_models.py. Run from the repo root:
    python3 tools/expansion_preview.py OUT.png item_or_block_model ...   (item models by name, e.g. mainsteel_plate)
"""
import json, os, sys
sys.path.insert(0, os.path.dirname(__file__))
from PIL import Image
import preview_models as pm

GUI_BLOCK = {'rotation': [30, 225, 0], 'scale': [0.625, 0.625, 0.625]}

def cube(t):
    """Six faces from a texture map (down, up, north, south, west, east)."""
    return [{'from': [0, 0, 0], 'to': [16, 16, 16],
             'faces': {f: {'uv': [0, 0, 16, 16], 'texture': '#' + t[f]} for f in ('down', 'up', 'north', 'south', 'west', 'east')}}]

VANILLA = {
    'minecraft:block/cube_all': lambda: cube({f: 'all' for f in ('down', 'up', 'north', 'south', 'west', 'east')}),
    'minecraft:block/cube': lambda: cube({f: f for f in ('down', 'up', 'north', 'south', 'west', 'east')}),
    'minecraft:block/cube_column': lambda: cube({'down': 'end', 'up': 'end', 'north': 'side', 'south': 'side', 'west': 'side', 'east': 'side'}),
    'minecraft:block/cube_bottom_top': lambda: cube({'down': 'bottom', 'up': 'top', 'north': 'side', 'south': 'side', 'west': 'side', 'east': 'side'}),
    'minecraft:block/orientable': lambda: cube({'down': 'top', 'up': 'top', 'north': 'front', 'south': 'side', 'west': 'side', 'east': 'side'}),
    'minecraft:block/template_orientable_trapdoor_bottom': lambda: [{'from': [0, 0, 0], 'to': [16, 3, 16], 'faces': {
        'down': {'uv': [0, 0, 16, 16], 'texture': '#texture'}, 'up': {'uv': [0, 0, 16, 16], 'texture': '#texture'},
        **{f: {'uv': [0, 16, 16, 13], 'texture': '#texture'} for f in ('north', 'south', 'west', 'east')}}}],
}

def model(ref):
    """Resolved model (elements, textures, display) or ('sprite', image) for item/generated."""
    chain = [pm.load(ref)]
    while 'parent' in chain[-1] and chain[-1]['parent'].startswith('relicforge:'):
        chain.append(pm.load(chain[-1]['parent']))
    out = {'display': {}, 'textures': {}}
    root = chain[-1].get('parent', '')
    for m in reversed(chain):
        out['display'].update(m.get('display', {}))
        out['textures'].update(m.get('textures', {}))
        if 'elements' in m: out['elements'] = m['elements']
    if 'elements' not in out:
        if root in ('minecraft:item/generated', 'item/generated', 'minecraft:item/handheld'):
            return ('sprite', pm.texture(out['textures']['layer0']))
        if root not in VANILLA: raise SystemExit(f'{ref}: unknown parent {root}')
        out['elements'] = VANILLA[root]()
    for el in out['elements']:
        f, t = el['from'], el['to']
        for face, spec in el['faces'].items():
            if 'uv' in spec: continue
            spec['uv'] = {'north': [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]], 'south': [f[0], 16 - t[1], t[0], 16 - f[1]],
                          'west': [f[2], 16 - t[1], t[2], 16 - f[1]], 'east': [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]],
                          'up': [f[0], f[2], t[0], t[2]], 'down': [f[0], 16 - t[2], t[0], 16 - f[2]]}[face]
    # textures referring to other keys (#all -> ...)
    for k, v in list(out['textures'].items()):
        seen = 0
        while v.startswith('#') and seen < 8: v = out['textures'].get(v[1:], v); seen += 1
        out['textures'][k] = v if ':' in v else 'minecraft:' + v
    return out

def shot(ref, size=128):
    m = model(ref)
    if isinstance(m, tuple):
        im = m[1].resize((size * 3 // 4, size * 3 // 4), Image.NEAREST)
        cell = Image.new('RGBA', (size, size), (0, 0, 0, 0)); cell.alpha_composite(im, (size // 8, size // 8)); return cell
    disp = m['display'].get('gui', GUI_BLOCK)
    if os.environ.get('FRONT'):  # the block's front (north) face on, a little from above
        disp = {'rotation': [20, 160, 0], 'scale': [0.7, 0.7, 0.7]}
    return pm.render(m, {0: (200, 200, 200)}, disp, size)

if __name__ == '__main__':
    out, names = sys.argv[1], sys.argv[2:]
    cells = []
    for n in names:
        ref = n if ':' in n else f'relicforge:item/{n}'
        try: cells.append((n.split('/')[-1][:22], shot(ref)))
        except Exception as e: print('skip', n, e, file=sys.stderr)
    pm.sheet(cells, 6, 128, out)
    print(out)
