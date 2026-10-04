#!/usr/bin/env python3
"""Stops z-fighting in cuboid models: where two elements have faces in the same plane, facing the
same way and overlapping, the renderer can't tell which is in front and the textures flicker
through each other (the trough's water under its bands, decals flush with the body they sit on).

resolve(elements) nudges the smaller of each such pair of faces out by EPS (a tenth of a model
pixel) so it reliably wins; the bigger face is usually the body, the smaller the detail on it.
Only elements with the same rotation are compared (their coordinates share a frame).

Every generator that writes models calls resolve() on the way out. Run on its own it fixes the
models already on disk: python3 tools/zfight.py [files...] (default: every relicforge model).
"""
import glob, json, sys

EPS = 0.1
AXES = {'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1)}


def _rot_key(e):
    r = e.get('rotation')
    if not r or not r.get('angle'): return None
    return (r['axis'], r['angle'], tuple(r['origin']))


def _faces(i, e):
    f, t = e['from'], e['to']
    for name, (ax, side) in AXES.items():
        if name not in e.get('faces', {}): continue
        others = [a for a in range(3) if a != ax]
        yield i, name, ax, side, (t[ax] if side else f[ax]), [(f[a], t[a]) for a in others]


def _overlap(r1, r2):
    area = 1.0
    for (a0, a1), (b0, b1) in zip(r1, r2):
        d = min(a1, b1) - max(a0, b0)
        if d <= 1e-6: return 0.0
        area *= d
    return area


def _area(r):
    return (r[0][1] - r[0][0]) * (r[1][1] - r[1][0])


def fights(elements):
    """Pairs of faces that fight: [(i, j, face, plane)]."""
    out = []
    faces = [list(_faces(i, e)) for i, e in enumerate(elements)]
    keys = [_rot_key(e) for e in elements]
    for i in range(len(elements)):
        for j in range(i + 1, len(elements)):
            if keys[i] != keys[j]: continue
            for a in faces[i]:
                for b in faces[j]:
                    if a[1] == b[1] and abs(a[4] - b[4]) < 1e-6 and _overlap(a[5], b[5]) > 0:
                        out.append((a, b))
    return out


def resolve(elements, eps=EPS):
    """Nudges faces apart until nothing fights (in place); returns how many faces moved."""
    moved = 0
    for _ in range(8):
        pairs = fights(elements)
        if not pairs: break
        done = set()
        for a, b in pairs:
            small = a if (_area(a[5]), -a[0]) < (_area(b[5]), -b[0]) else b
            i, name, ax, side = small[0], small[1], small[2], small[3]
            if (i, name) in done: continue
            done.add((i, name))
            e = elements[i]
            if side: e['to'][ax] = round(min(32, e['to'][ax] + eps), 3)
            else: e['from'][ax] = round(max(-16, e['from'][ax] - eps), 3)
            moved += 1
    return moved


def fix_file(path):
    with open(path) as f: text = f.read()
    model = json.loads(text)
    els = model.get('elements')
    if not els: return 0
    n = resolve(els)
    if n:
        indent = 2 if text.startswith('{\n  "') else 1
        with open(path, 'w') as f: f.write(json.dumps(model, indent=indent) + '\n')
    return n


if __name__ == '__main__':
    paths = sys.argv[1:] or sorted(glob.glob('src/main/resources/assets/relicforge/models/**/*.json', recursive=True))
    total = 0
    for p in paths:
        n = fix_file(p)
        if n:
            total += n
            print(f'{p}: {n} faces nudged')
    print(f'{total} faces nudged')
