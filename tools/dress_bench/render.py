#!/usr/bin/env python3
"""Renders a DressDump room (tools/dress_bench/dump.sh) with the real Bloom block models and blockstates: a cutaway
(front wall and roof left out), orthographic, painter's algorithm. Usage:
python3 tools/dress_bench/render.py room.json out.png [ashen] [--tex DIR]   (DIR = vanilla block textures, for the walls)"""
import json, math, os, sys
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
import preview_models as pm

TEX = '/home/user/gore_mock/tex'
FACE_ORDER = ['north', 'south', 'west', 'east', 'up', 'down']


def rot_point_y(p, deg):
    x, y, z = p
    for _ in range((deg // 90) % 4):       # MC y rotation: clockwise seen from above, north -> east
        x, z = 16 - z, x
    return [x, y, z]


def rot_point_x(p, deg):
    x, y, z = p
    for _ in range((deg // 90) % 4):       # MC x rotation: north face -> up for 270? follow vanilla: (y,z) -> (16-z, y)
        y, z = z, 16 - y
    return [x, y, z]


FACE_Y = {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north', 'up': 'up', 'down': 'down'}
FACE_X = {'north': 'down', 'down': 'south', 'south': 'up', 'up': 'north', 'east': 'east', 'west': 'west'}


def rotate(model, xr=0, yr=0):
    els = []
    for el in model['elements']:
        a, b = el['from'], el['to']
        corners = [[a[0], a[1], a[2]], [b[0], b[1], b[2]]]
        faces = dict(el['faces'])
        for _ in range((xr // 90) % 4):
            corners = [rot_point_x(c, 90) for c in corners]
            faces = {FACE_X[k]: v for k, v in faces.items()}
        for _ in range((yr // 90) % 4):
            corners = [rot_point_y(c, 90) for c in corners]
            faces = {FACE_Y[k]: v for k, v in faces.items()}
        lo = [min(corners[0][i], corners[1][i]) for i in range(3)]
        hi = [max(corners[0][i], corners[1][i]) for i in range(3)]
        e = dict(el); e['from'], e['to'], e['faces'] = lo, hi, faces
        e.pop('rotation', None)
        els.append(e)
    m = dict(model); m['elements'] = els
    return m


_tex = {}


def texture(ref):
    if ref not in _tex:
        ns, path = ref.split(':')
        if ns == 'minecraft':
            im = Image.open(os.path.join(TEX, path.split('/')[-1] + '.png')).convert('RGBA').crop((0, 0, 16, 16))
        else:
            im = Image.open(f'{pm.ROOT}/textures/{path}.png').convert('RGBA')
        if im.size != (16, 16):
            im = im.resize((16, 16), Image.NEAREST)
        _tex[ref] = im
    return _tex[ref]


pm.texture = texture


def wall_model(tex):
    return {'textures': {'all': tex}, 'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16],
            'faces': {f: {'texture': '#all', 'uv': [0, 0, 16, 16]} for f in FACE_ORDER}}]}


def growth_models(g, data, tier, ashen):
    """[(model, xrot, yrot, dy)] for one placement: the variants its blockstate picks."""
    sfx = '_ashen' if ashen else ''
    L = lambda n: pm.resolve(pm.load(f'relicforge:block/bloom/{n}{sfx}'))
    facing_y = {2: 0, 5: 90, 3: 180, 4: 270}   # data = wall dir (3D data value) -> blockstate y
    if g == 'FILM':
        out = []
        rots = {2: (0, 0), 3: (0, 180), 5: (0, 90), 4: (0, 270), 1: (270, 0), 0: (90, 0)}
        for f in range(6):
            if data & (1 << f):
                xr, yr = rots[f]
                out.append((L(f'film_{tier}'), xr, yr, 0))
        return out
    if g == 'BRACKET': return [(L(f'bracket_{tier}'), 0, facing_y[data], 0)]
    if g == 'GILLS': return [(L('gills'), 0, facing_y[data], 0)]
    if g == 'CAPS': return [(L(f'caps_{tier}'), 0, 0, 0)]
    if g == 'CURTAIN': return [(L(f'curtain_{tier}'), 0, 0, 0)]
    if g == 'SAC': return [(L('sac_hanging' if data == 1 else 'sac_floor'), 0, 0, 0)]
    if g == 'PUFFBALL': return [(L('puffball'), 0, 0, 0)]
    if g == 'STALK': return [(L('stalk_lower'), 0, 0, 0), (L('stalk_upper'), 0, 0, 1)]
    if g == 'NEST':
        yr = 270 if data == 0 else 0
        return [(L(f'nest_{tier}_foot'), 0, yr, 0), ('head', yr, data)]
    return []


def main():
    room = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    ashen = 'ashen' in sys.argv[3:]
    solid = {tuple(c) for c in room['solid']}
    xs = [c[0] for c in solid]; ys = [c[1] for c in solid]; zs = [c[2] for c in solid]
    x0, x1, y0, y1, z0, z1 = min(xs), max(xs), min(ys), max(ys), min(zs), max(zs)
    cx, cy, cz = (x0 + x1 + 1) / 2, (y0 + y1 + 1) / 2, (z0 + z1 + 1) / 2
    yaw, pitch = math.radians(float(os.environ.get("YAW", 155))), math.radians(float(os.environ.get("PITCH", 30)))
    R = pm.mm(pm.rx(pitch), pm.ry(yaw))
    items = []   # (model, xr, yr, block pos)
    floor = wall_model('minecraft:block/smooth_stone')
    wall = wall_model('minecraft:block/polished_andesite')
    for (x, y, z) in solid:
        if z == z0 or y == y1:       # cutaway: no front wall, no roof
            continue
        items.append((floor if y == y0 else wall, 0, 0, (x, y, z)))
    DIRS = [(0, -1, 0), (0, 1, 0), (0, 0, -1), (0, 0, 1), (-1, 0, 0), (1, 0, 0)]
    for x, y, z, g, data, tier in room['growth']:
        if g == 'FILM':   # film on the cut-away wall or roof goes with it
            for f, d in enumerate(DIRS):
                n = (x + d[0], y + d[1], z + d[2])
                if data & (1 << f) and (n[2] == z0 or n[1] == y1):
                    data &= ~(1 << f)
            if not data:
                continue
        for m in growth_models(g, data, tier, ashen):
            if m[0] == 'head':
                foot = growth_models(g, data, tier, ashen)[0]
                name = 'nest_%d_head%s' % (tier, '_ashen' if ashen else '')
                hm = pm.resolve(pm.load(f'relicforge:block/bloom/{name}'))
                items.append((hm, 0, m[1], (x + (1 if data == 0 else 0), y, z + (1 if data == 1 else 0))))
            else:
                items.append((m[0], m[1], m[2], (x, y + m[3], z)))
    polys = []
    for model, xr, yr, (bx, by, bz) in items:
        mdl = rotate(model, xr, yr) if (xr or yr) else model
        off = [(bx - cx) * 16, (by - cy) * 16, (bz - cz) * 16]
        T = pm.mv(R, off)
        for d, quad, col in pm.project(mdl, {}, {'rotation': [math.degrees(pitch), math.degrees(yaw), 0], 'translation': T, 'scale': [1, 1, 1]}):
            polys.append((d, quad, col))
    polys.sort(key=lambda p: p[0])
    span = max(x1 - x0, z1 - z0, y1 - y0) * 16 * 0.62
    W = 1600
    im = Image.new('RGBA', (W, int(W * 0.75)), (28, 26, 24, 255))
    dr = ImageDraw.Draw(im)
    k = W / (2 * span)
    for _, quad, col in polys:
        dr.polygon([(W / 2 + q[0] * k, im.height / 2 - q[1] * k) for q in quad], fill=col)
    im.convert('RGB').save(out)
    print(out, len(items), 'blocks', len(polys), 'polys')


if __name__ == '__main__':
    main()
