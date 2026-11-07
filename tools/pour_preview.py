#!/usr/bin/env python3
"""rf779: an offline GIF of a pour the way client.workshop.ClientCastFx draws it (the same numbers and timings, hand-set
for one small foundry): a faucet on a kiln drain pours into a channel run; one table fills through the channel's floor,
another a block lower off the run's open end; then both set. The block models are the repo's current ones.

VANILLA=<folder holding assets/minecraft/textures> python3 tools/pour_preview.py out.gif [r g b]
"""
import copy, json, math, os, sys
sys.path.insert(0, os.path.dirname(__file__))
import preview_models as pm
from PIL import Image

VANILLA = os.environ.get('VANILLA', '')
ROOT = pm.ROOT
_frames = {}


def texture(ref):
    ns, path = ref.split(':') if ':' in ref else ('minecraft', ref)
    if path.startswith('molten/'):
        name, k = path.split('/')[1].rsplit('_', 1)
        key = (name, int(k))
        if key not in _frames:
            strip = Image.open(f'{ROOT}/textures/block/{name}.png').convert('RGBA')
            n = strip.height // 16
            _frames[key] = strip.crop((0, 16 * (int(k) % n), 16, 16 * (int(k) % n) + 16))
        return _frames[key]
    if ns == 'minecraft':
        p = f'{VANILLA}/assets/minecraft/textures/{path}.png'
        if p not in pm._tex:
            pm._tex[p] = Image.open(p).convert('RGBA') if os.path.exists(p) else Image.new('RGBA', (16, 16), (200, 0, 200, 255))
        return pm._tex[p]
    p = f'{ROOT}/textures/{path}.png'
    if p not in pm._tex:
        im = Image.open(p).convert('RGBA')
        pm._tex[p] = im.crop((0, 0, 16, 16)) if im.height > 16 else im
    return pm._tex[p]


pm.texture = texture
AUTO = lambda x0, y0, z0, x1, y1, z1: {'down': [x0, 16 - z1, x1, 16 - z0], 'up': [x0, z0, x1, z1], 'north': [16 - x1, 16 - y1, 16 - x0, 16 - y0],
                                       'south': [x0, 16 - y1, x1, 16 - y0], 'west': [z0, 16 - y1, z1, 16 - y0], 'east': [16 - z1, 16 - y1, 16 - z0, 16 - y0]}
TURN = {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north', 'up': 'up', 'down': 'down'}


class Same(dict):
    def __missing__(self, k):
        return k


def block(model, at, turns=0):
    """A block model's elements placed at block {at}, turned {turns} quarter turns (blockstate y=90 each)."""
    mo = pm.resolve(pm.load(f'relicforge:block/{model}') if ':' not in model else json.load(open(model)))
    out, texs = [], mo['textures']
    for el in mo.get('elements', []):
        el = copy.deepcopy(el)
        (x0, y0, z0), (x1, y1, z1) = el['from'], el['to']
        auto = AUTO(x0, y0, z0, x1, y1, z1)
        for d, f in el['faces'].items():
            f.setdefault('uv', auto[d])
            f['texture'] = '#' + resolve_tex(texs, f['texture'])
        for _ in range(turns % 4):
            (x0, y0, z0), (x1, y1, z1) = el['from'], el['to']
            el['from'], el['to'] = [16 - z1, y0, x0], [16 - z0, y1, x1]
            el['faces'] = {TURN[d]: f for d, f in el['faces'].items()}
            el.pop('rotation', None)
        el['from'] = [el['from'][i] + at[i] * 16 for i in range(3)]
        el['to'] = [el['to'][i] + at[i] * 16 for i in range(3)]
        out.append(el)
    return out


def resolve_tex(texs, ref):
    while ref.startswith('#'):
        ref = texs[ref[1:]]
    return ref


def cube(tex, at):
    x, y, z = (c * 16 for c in at)
    faces = {d: {'texture': '#' + tex, 'uv': [0, 0, 16, 16]} for d in ('north', 'south', 'east', 'west', 'up', 'down')}
    return [{'from': [x, y, z], 'to': [x + 16, y + 16, z + 16], 'faces': faces}]


def liquid(lo, hi, tex, tint, faces=('up', 'north', 'south', 'east', 'west')):
    """A molten box in block units, glowing (no shading)."""
    f = {d: {'texture': '#' + tex, 'tintindex': tint} for d in faces}
    x0, y0, z0 = (c * 16 for c in lo)
    x1, y1, z1 = (c * 16 for c in hi)
    auto = AUTO(*(v % 16 if v % 16 or v == 0 else 16 for v in (x0, y0, z0)), *(v - 16 * math.floor((a - 1e-6) / 16) for v, a in zip((x1, y1, z1), (x0, y0, z0))))
    for d in f:
        u = auto[d]
        f[d]['uv'] = [max(0, min(16, c)) for c in u]
    return {'from': [x0, y0, z0], 'to': [x1, y1, z1], 'faces': f, 'shade': False}


def hot(rgb):
    r, g, b = rgb
    mx, mn = max(rgb), min(rgb)
    sat = 0 if mx == 0 else (mx - mn) / mx
    k = 255 / mx if mx else 1
    metal = tuple(min(255, int(c * k)) for c in rgb)
    metal = mix((255, 255, 255), metal, min(1, 0.4 + sat * 1.2))
    return mix((0xFF, 0x8A, 0x2C), metal, max(0.12, min(0.8, sat * 1.5)))


def mix(a, b, k):
    return tuple(int(a[i] * (1 - k) + b[i] * k) for i in range(3))


FALL, STEP, TICKS, COOL = 4, 2, 50, 60


def scene():
    els = []
    for x in range(-1, 2):
        for z in range(0, 6):
            els += cube('minecraft:block/smooth_stone', (x, 0, z))
    for x in range(-1, 2):
        for y in range(1, 5):
            if (x, y) != (0, 3):
                els += cube('minecraft:block/deepslate_bricks', (x, y, -1 if False else 0))
    els += block('kiln_drain', (0, 3, 0), 2)
    els += block('faucet', (0, 3, 1), 2)
    for z in (1, 2, 3):
        els += block('pour_channel', (0, 2, z), 1)
    els += cube('minecraft:block/deepslate_bricks', (0, 1, 1))
    els += cube('minecraft:block/deepslate_bricks', (0, 1, 3))
    els += block('casting_table', (0, 1, 2))
    els += block('casting_table', (0, 1, 4))
    return {'textures': Same(), 'elements': els}


def wet(at, t):
    if t < at:
        return 0
    return max(0, min(1, (t - at) / 3) - min(1, max(0, (t - TICKS - at) / 4)))


def stream_span(top, bottom, t, at):
    head = min(1, max(0, (t - at) / FALL)); tail = min(1, max(0, (t - TICKS - at) / FALL))
    if head <= 0 or tail >= 1:
        return None
    ln = top - bottom
    return top - ln * head * head, top - ln * tail * tail


def pour(t, rgb, k):
    """The liquid elements at pour time t; texture frame k."""
    H = hot(rgb)
    cold = mix(rgb, (0x2A, 0x26, 0x26), 0.45)
    still, flow = f'minecraft:molten/molten_still_{k // 2}', f'minecraft:molten/molten_flow_{k}'
    els, tints = [], {0: H}
    # Faucet stream onto channel A (0,2,1): mouth y 3+4/16, lands on the metal.
    s = stream_span(3 + 4 / 16, 2 + 2 / 16 + 1.3 / 16, t, 0)
    w = 1.6 / 16
    if s:
        els.append(liquid((0.5 - w, s[0], 1.5 - w), (0.5 + w, s[1], 1.5 + w), flow, 0, ('north', 'south', 'east', 'west')))
    # Channels A, B, D running south: middle square + arms.
    arms = {1: ('s',), 2: ('n', 's'), 3: ('n', 's')}
    ats = {1: 4, 2: 6, 3: 8}
    for z, a in arms.items():
        wv = wet(ats[z], t)
        if wv <= 0:
            continue
        y0, y1 = 2 + 2 / 16, 2 + 2 / 16 + 0.2 / 16 + 1.6 / 16 * wv
        z0, z1 = z + 5 / 16, z + 11 / 16
        if 'n' in a: z0 = z
        if 's' in a: z1 = z + 1
        if z == 3: z1 = z + 1
        els.append(liquid((5 / 16, y0, z0), (11 / 16, y1, z1), flow, 0, ('up',)))
    # Through B's floor into T1 (0,1,2); off D's south end into T2 (0,1,4).
    for tz, src_at, kind in ((2, 6, 'drop'), (4, 8, 'spill')):
        at = src_at + FALL
        fill = max(0, min(1, (t - at) / TICKS))
        surface = 1 + 13 / 16 + (0.3 + 1.4 * fill) / 16
        if kind == 'drop':
            s = stream_span(2 + 2 / 16, surface, t, src_at)
            if s:
                els.append(liquid((0.5 - w, s[0], tz + 0.5 - w), (0.5 + w, s[1], tz + 0.5 + w), flow, 0, ('north', 'south', 'east', 'west')))
        else:
            head = min(1, max(0, (t - src_at) / FALL)); tail = min(1, max(0, (t - TICKS - src_at) / FALL))
            if head > 0 and tail < 1:
                ax, ay, az = 0.5, 2 + 2 / 16 + 1.0 / 16, 4.0
                bx, by, bz = 0.5, surface, 4 + 0.28
                n = 8
                prev = None
                for i in range(n + 1):
                    f = i / n
                    if f < tail or f > head:
                        prev = None
                        continue
                    p = (ax, ay + (by - ay) * f * f, az + (bz - az) * math.sqrt(f))
                    if prev:
                        ww = 3 / 16 * (1 - 0.45 * f)
                        els.append(liquid((0.5 - ww, min(prev[1], p[1]) - 0.4 / 16, min(prev[2], p[2])),
                                          (0.5 + ww, max(prev[1], p[1]) + 0.4 / 16, max(prev[2], p[2]) + 0.01), flow, 0, ('up', 'east', 'west', 'south')))
                    prev = p
        if fill > 0:
            cool = max(0, min(1, (t - at - TICKS) / COOL))
            idx = len(tints)
            col = mix(H, cold, cool)
            bright = (255 - 95 * cool) / 255
            tints[idx] = tuple(int(c * bright) for c in col)
            els.append(liquid((0.3, 1 + 13 / 16, tz + 0.3), (0.7, surface, tz + 0.7), still if cool > 0 else flow, idx, ('up', 'north', 'south', 'east', 'west')))
    return els, tints


def main(out, rgb):
    view = {'rotation': [28, float(os.environ.get('YAW', 35)), 0], 'scale': [1, 1, 1]}
    base = scene()
    static = pm.project(base, {}, view)
    xs = [q[0] for _, quad, _ in static for q in quad]
    ys = [q[1] for _, quad, _ in static for q in quad]
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    span = max(max(xs) - min(xs), max(ys) - min(ys)) * 1.08
    frames = []
    for i, t in enumerate(list(range(0, 66, 2)) + list(range(66, 130, 6))):
        els, tints = pour(t, rgb, i)
        dyn = pm.project({'textures': Same(), 'elements': els}, tints, view) if els else []
        polys = sorted(static + dyn, key=lambda p: p[0])
        W = 1024
        im = Image.new('RGBA', (W, W), (24, 24, 30, 255))
        from PIL import ImageDraw
        d = ImageDraw.Draw(im)
        k = W / span
        for _, quad, col in polys:
            d.polygon([(W / 2 + (q[0] - cx) * k, W / 2 - (q[1] - cy) * k) for q in quad], fill=col)
        frames.append(im.resize((560, 560), Image.LANCZOS).convert('RGB'))
        print('frame', t, file=sys.stderr)
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=100, loop=0)
    [frames[i].save(out.replace('.gif', f'_{i}.png')) for i in (3, 8, 20, 36)]
    print(out)


if __name__ == '__main__':
    rgb = tuple(int(v) for v in sys.argv[2:5]) if len(sys.argv) > 4 else (200, 200, 208)
    main(sys.argv[1] if len(sys.argv) > 1 else 'tools/preview/pour.gif', rgb)
