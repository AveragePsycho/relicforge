#!/usr/bin/env python3
"""Offline contact sheets for the models written by tools/gen_item_models.py. Run from the repo root:
python3 tools/preview_models.py   ->  tools/preview/items_3d.png, tools/preview/workshop_blocks.png

Orthographic, painter's algorithm; the display transform is applied like ItemTransform (translate,
rotate XYZ, scale) and faces are tinted per tintindex. Glowing (shade false) faces are unshaded.
"""
import json, math, os, sys
from PIL import Image, ImageDraw

ROOT = 'src/main/resources/assets/relicforge'
OUT = 'tools/preview'

def rx(a):
    c, s = math.cos(a), math.sin(a); return [[1, 0, 0], [0, c, -s], [0, s, c]]
def ry(a):
    c, s = math.cos(a), math.sin(a); return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
def rz(a):
    c, s = math.cos(a), math.sin(a); return [[c, -s, 0], [s, c, 0], [0, 0, 1]]
def mm(a, b): return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
def mv(a, v): return [sum(a[i][k] * v[k] for k in range(3)) for i in range(3)]

_tex = {}
def texture(ref):
    ns, path = ref.split(':')
    p = f'{ROOT}/textures/{path}.png'
    if p not in _tex: _tex[p] = Image.open(p).convert('RGBA')
    return _tex[p]

FACES = {
    'north': ([[1, 1, 0], [0, 1, 0], [0, 0, 0], [1, 0, 0]], [0, 0, -1]),
    'south': ([[0, 1, 1], [1, 1, 1], [1, 0, 1], [0, 0, 1]], [0, 0, 1]),
    'west': ([[0, 1, 0], [0, 1, 1], [0, 0, 1], [0, 0, 0]], [-1, 0, 0]),
    'east': ([[1, 1, 1], [1, 1, 0], [1, 0, 0], [1, 0, 1]], [1, 0, 0]),
    'up': ([[0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1]], [0, 1, 0]),
    'down': ([[0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0]], [0, -1, 0]),
}

def load(ref):
    ns, path = ref.split(':')
    return json.load(open(f'{ROOT}/models/{path}.json'))

def resolve(model):
    """Merge a model with its relicforge parents (display, textures, elements)."""
    chain = [model]
    while 'parent' in chain[-1] and chain[-1]['parent'].startswith('relicforge:'):
        chain.append(load(chain[-1]['parent']))
    out = {'display': {}, 'textures': {}}
    for m in reversed(chain):
        out['display'].update(m.get('display', {}))
        out['textures'].update(m.get('textures', {}))
        if 'elements' in m: out['elements'] = m['elements']
    return out

def project(model, tints, disp):
    """Visible texel quads after the display transform, back to front: [(depth, quad, rgba)]."""
    r = [math.radians(a) for a in disp.get('rotation', [0, 0, 0])]
    R = mm(mm(rx(r[0]), ry(r[1])), rz(r[2]))
    T = disp.get('translation', [0, 0, 0]); S = disp.get('scale', [1, 1, 1])
    texs = model['textures']
    light = [-0.25, 0.85, 0.6]; ln = math.sqrt(sum(c * c for c in light)); light = [c / ln for c in light]
    polys = []
    for el in model['elements']:
        f, t = el['from'], el['to']
        rot = el.get('rotation')
        if rot:
            a = math.radians(rot['angle']); o = rot['origin']
            ER = {'x': rx(a), 'y': ry(a), 'z': rz(a)}[rot['axis']]
        for face, spec in el['faces'].items():
            corners, normal = FACES[face]
            pts = []
            for c in corners:
                p = [f[i] + (t[i] - f[i]) * c[i] for i in range(3)]
                if rot:
                    p = [p[i] - o[i] for i in range(3)]; p = mv(ER, p); p = [p[i] + o[i] for i in range(3)]
                p = [(p[i] - 8) * S[i] for i in range(3)]
                p = mv(R, p)
                p = [p[i] + T[i] for i in range(3)]
                pts.append(p)
            n = normal
            if rot: n = mv(ER, n)
            n = mv(R, n)
            if n[2] <= 1e-6: continue
            shade = 1.0 if el.get('shade') is False else 0.45 + 0.55 * max(0.0, sum(n[i] * light[i] for i in range(3)))
            img = texture(texs[spec['texture'][1:]])
            u0, v0, u1, v1 = spec['uv']
            tint = tints.get(spec.get('tintindex', -1), (255, 255, 255))
            nu, nv = max(1, round(abs(u1 - u0))), max(1, round(abs(v1 - v0)))
            for i in range(nu):
                for j in range(nv):
                    a, b = i / nu, j / nv; a2, b2 = (i + 1) / nu, (j + 1) / nv
                    def lerp(s, q):
                        top = [pts[0][k] + (pts[1][k] - pts[0][k]) * s for k in range(3)]
                        bot = [pts[3][k] + (pts[2][k] - pts[3][k]) * s for k in range(3)]
                        return [top[k] + (bot[k] - top[k]) * q for k in range(3)]
                    quad = [lerp(a, b), lerp(a2, b), lerp(a2, b2), lerp(a, b2)]
                    tu = int(min(15, max(0, u0 + (u1 - u0) * (i + 0.5) / nu)))
                    tv = int(min(15, max(0, v0 + (v1 - v0) * (j + 0.5) / nv)))
                    c = img.getpixel((tu, tv))
                    if len(c) > 3 and c[3] < 128: continue  # cutout
                    col = tuple(int(c[k] * tint[k] / 255 * shade) for k in range(3)) + (255,)
                    depth = sum(q[2] for q in quad) / 4
                    polys.append((depth, quad, col))
    polys.sort(key=lambda p: p[0])
    return polys

def extent(model, disp):
    """(max |x|, min y, max y) of the projected model, in model units about the frame centre."""
    pts = [q for _, quad, _ in project(model, {}, disp) for q in quad] or [[0, 0, 0]]
    return max(abs(q[0]) for q in pts), min(q[1] for q in pts), max(q[1] for q in pts)

def frame(models, disps, margin=0.5):
    """fit and dy that frame every model in every view, for models taller than a block (gems up to y=24)."""
    ex = [extent(m, d) for m in models for d in disps]
    xm, y0, y1 = max(e[0] for e in ex), min(e[1] for e in ex), max(e[2] for e in ex)
    half = max(xm, (y1 - y0) / 2) + margin
    return min(1.0, 8 / half), -(y0 + y1) / 2

def render(model, tints, disp, size=128, ss=4, bg=(0, 0, 0, 0), fit=1.0, dy=0.0, warn_clip=False):
    """fit scales the 16-unit frame (e.g. 0.7 for models taller than a block); dy shifts the view up/down in
    model units (negative moves the model down)."""
    polys = project(model, tints, disp)
    if warn_clip:
        lim = 8 / fit
        over = max([max(abs(q[0]), abs(q[1] + dy)) for _, quad, _ in polys for q in quad] or [0])
        if over > lim + 1e-6: print(f'warning: render clipped ({over:.1f} > {lim:.1f} model units)', file=sys.stderr)
    W = size * ss
    im = Image.new('RGBA', (W, W), bg)
    d = ImageDraw.Draw(im)
    k = W / 16.0 * fit
    for _, quad, col in polys:
        d.polygon([(W / 2 + q[0] * k, W / 2 - (q[1] + dy) * k) for q in quad], fill=col)
    return im.resize((size, size), Image.LANCZOS)

def sheet(cells, cols, size, path, cell_bg=(198, 198, 198, 255), page_bg=(139, 139, 139, 255), text=(20, 20, 20, 255)):
    rows = (len(cells) + cols - 1) // cols
    pad, lab = 6, 14
    im = Image.new('RGBA', (cols * (size + pad) + pad, rows * (size + pad + lab) + pad), page_bg)
    d = ImageDraw.Draw(im)
    for i, (label, img) in enumerate(cells):
        x = pad + (i % cols) * (size + pad); y = pad + (i // cols) * (size + pad + lab)
        d.rectangle([x, y, x + size - 1, y + size - 1], fill=cell_bg)
        im.alpha_composite(img, (x, y))
        d.text((x + 2, y + size + 1), label, fill=text)
    im.save(path)

ITEMS = ['relic', 'relic_shard', 'facsimile_plate', 'facsimile_sinew', 'facsimile_tooth', 'facsimile_eye',
         'facsimile_membrane', 'facsimile_gill', 'facsimile_fin', 'facsimile_rib', 'facsimile_bile', 'facsimile_cord',
         'facsimile_fang', 'facsimile_scale', 'facsimile_fluke', 'facsimile_lure', 'facsimile_barbel', 'megalodon_jaw',
         'mutant_carapace', 'mutant_heart', 'workpiece', 'forge_tongs']
ITEM_TINTS = {
    'relic': {0: (90, 200, 255)}, 'relic_shard': {0: (255, 170, 60)},
    'workpiece': {0: (255, 190, 90), 1: (120, 220, 255)},
}
BLOCKS = ['relic_forge', 'bellows_furnace', 'forge_anvil', 'resonance_altar', 'quench_trough']
CRUDE, TEMPERED, RESONANT = (140, 140, 140), (95, 220, 210), (110, 90, 125)

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    size = 160
    cells = []
    for name in ITEMS:
        m = resolve(load(f'relicforge:item/{name}'))
        cells.append((name, render(m, ITEM_TINTS.get(name, {}), m['display']['gui'], size)))
    # Workpiece cooling to dull red, as a second copy.
    m = resolve(load('relicforge:item/workpiece'))
    cells.append(('workpiece (cool)', render(m, {0: (170, 40, 20), 1: (200, 120, 255)}, m['display']['gui'], size)))
    sheet(cells, 4, size, f'{OUT}/items_3d.png')

    three_q = {'rotation': [30, 225, 0], 'scale': [0.8, 0.8, 0.8]}
    front = {'rotation': [20, 160, 0], 'scale': [0.8, 0.8, 0.8]}

    def block_model(name, tier=None):
        # Plan 01 (living blocks): a moving block's whole model (its parts at rest) where there is one.
        def best(n):
            return f'relicforge:block/{n}__whole' if os.path.exists(f'{ROOT}/models/block/{n}__whole.json') else f'relicforge:block/{n}'
        if tier and os.path.exists(f'{ROOT}/models/block/{name}_{tier}.json'):
            return resolve(load(best(f'{name}_{tier}')))
        if tier: print(f'missing block/{name}_{tier}.json, using base model', file=sys.stderr)
        return resolve(load(best(name)))

    rows = [(name, block_model(name), block_model(name, 'tempered'), block_model(name, 'resonant')) for name in BLOCKS]
    # One frame for the whole sheet so sizes compare across stations; ends up around fit 0.7 for y=24 gems.
    FIT, DY = frame([m for row in rows for m in row[1:]], [three_q, front])
    print(f'workshop frame: fit {FIT:.2f}, dy {DY:.2f}')
    kw = dict(fit=FIT, dy=DY, warn_clip=True)
    cells = []
    for name, crude, tempered, resonant in rows:
        cells.append((f'{name} crude', render(crude, {0: CRUDE}, three_q, size, **kw)))
        cells.append(('tempered', render(tempered, {0: TEMPERED}, three_q, size, **kw)))
        cells.append(('resonant', render(resonant, {0: RESONANT}, three_q, size, **kw)))
        cells.append(('resonant, front', render(resonant, {0: RESONANT}, front, size, **kw)))
    sheet(cells, 4, size, f'{OUT}/workshop_blocks.png', cell_bg=(40, 42, 48, 255), page_bg=(24, 25, 29, 255),
          text=(220, 222, 228, 255))
    print('ok')
