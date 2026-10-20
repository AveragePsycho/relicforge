#!/usr/bin/env python3
"""The Archivist's inside as the game draws it after the blocks redo (Region 6): boxes of the real plan (InsidePlan and
its rings' plans, through BlocksV2Dump, which mirrors InsideChunkGenerator.state) drawn with the real blockstates,
models and textures in src/main/resources by blocks_v2_render's z-buffered renderer. Random variants are picked by a
hash of the position, as the game seeds them by position.

    python3 tools/inside_preview/blocks_v2_ingame.py <out dir>     -> <out dir>/ingame-*.png
"""
import hashlib
import json
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import blocks_v2_render as R  # noqa: E402
import blocks_v2_sheets as S  # noqa: E402

REPO = R.REPO
STATES = os.path.join(R.SRC_ASSETS, 'relicforge', 'blockstates')
FLOOR = 64


def compile_dump(out):
    core = os.path.join(REPO, 'src/main/java/com/jams/relicforge/core/archivist/inside')
    srcs = [os.path.join(core, f) for f in os.listdir(core) if f.endswith('.java')]
    srcs += [os.path.join(core, 'layout', f) for f in os.listdir(os.path.join(core, 'layout')) if f.endswith('.java')]
    srcs.append(os.path.join(HERE, 'BlocksV2Dump.java'))
    subprocess.run(['javac', '--release', '17', '-nowarn', '-proc:none', '-d', out] + srcs, check=True,
                   stderr=subprocess.DEVNULL)


def dump(cls, view, x0, x1, z0, z1, y0, y1):
    fd, path = tempfile.mkstemp(suffix='.txt')
    os.close(fd)
    subprocess.run(['java', '-cp', cls, 'BlocksV2Dump', view, str(x0), str(x1), str(z0), str(z1), str(y0), str(y1), path],
                   check=True, stderr=subprocess.DEVNULL)
    out = []
    with open(path) as f:
        for ln in f:
            x, y, z, block, props, light = ln.split()
            out.append((int(x), int(y), int(z), block, {} if props == '-' else dict(p.split('=') for p in props.split(',')),
                        int(light)))
    os.remove(path)
    return out


_states = {}


def blockstate(block):
    if block not in _states:
        with open(os.path.join(STATES, block + '.json')) as f:
            _states[block] = json.load(f)
    return _states[block]


def matches(key, props):
    if key == '':
        return True
    for kv in key.split(','):
        k, v = kv.split('=')
        if props.get(k, v) != v:
            return False
    return True


def when_ok(when, props):
    if 'OR' in when:
        return any(when_ok(w, props) for w in when['OR'])
    return all(props.get(k) in str(v).split('|') for k, v in when.items())


def pick(variants, pos):
    if isinstance(variants, dict):
        return variants
    total = sum(v.get('weight', 1) for v in variants)
    r = int(hashlib.md5(repr(pos).encode()).hexdigest()[:8], 16) / 0xFFFFFFFF * total
    for v in variants:
        r -= v.get('weight', 1)
        if r < 0:
            return v
    return variants[-1]


def blocks_for(block, props, light, pos):
    st = blockstate(block)
    out = []
    if 'variants' in st:
        for key, v in st['variants'].items():
            if matches(key, props):
                a = pick(v, pos)
                out.append(R.Block(a['model'], rx=a.get('x', 0), ry=a.get('y', 0), light=light))
                break
    else:
        for part in st['multipart']:
            if 'when' not in part or when_ok(part['when'], props):
                a = pick(part['apply'], pos)
                out.append(R.Block(a['model'], rx=a.get('x', 0), ry=a.get('y', 0), light=light))
    if not out:
        raise SystemExit('no model for %s %s' % (block, props))
    return out


def scene(rows, origin, keep=None):
    ox, oy, oz = origin
    sc = {}
    for (x, y, z, block, props, light) in rows:
        if keep and not keep(x, y, z):
            continue
        bs = blocks_for(block, props, light, (x, y, z))
        sc[(x - ox, y - oy, z - oz)] = bs if len(bs) > 1 else bs[0]
    return sc


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    cls = tempfile.mkdtemp(prefix='blocks_v2_dump_')
    compile_dump(cls)
    A = R.Assets([R.SRC_ASSETS])

    def draw(view, box, title, keep=None, **kw):
        x0, x1, z0, z1, y0, y1 = box
        rows = dump(cls, view, x0, x1, z0, z1, y0, y1)
        im = R.render(A, scene(rows, (x0, FLOOR, z0), keep), **kw)
        return S.label(im, title)

    def pair(box, title, keep=None, **kw):
        return S.row([draw('held', box, title + ', held by the Blight', keep, **kw),
                      draw('won', box, title + ', won back', keep, **kw)], 30)

    def page(name, title, sub, rows):
        body = S.col(rows, 30)
        im = Image.new('RGBA', (body.width + 40, body.height + 90), S.BG + (255,))
        d = ImageDraw.Draw(im)
        d.text((20, 14), title, fill=S.INK, font=S.F24)
        d.text((20, 50), sub, fill=S.DIM, font=S.F13)
        im.alpha_composite(body, (20, 80))
        p = os.path.join(out, name)
        im.convert('RGB').save(p)
        print(p, im.size)

    kw = dict(scale=22, ambient=10, pitch=30.0, yaw=40.0)
    want = set(sys.argv[2:]) or {'rings', 'cysts'}
    # ---- ring one's cysts (option A, stepped blisters): district 3's 15th patch, whole and burst, cut away above ----
    if 'cysts' in want:
        cb = (1325, 1341, -11, 5, FLOOR, FLOOR + 4)
        ck = dict(scale=30, ambient=8, pitch=34.0, yaw=35.0)
        rows = [S.row([draw('held', cb, 'a patch whole: skin, stepped domes turned at random with a lit yolk eye, '
                                       'low dark blisters at its edge', **ck),
                       draw('burst', cb, 'burst: dark hollows ringed by torn membrane shards, a little yolk left', **ck)], 30)]
        cb2 = (1622, 1653, -52, -28, FLOOR, FLOOR + 4)
        rows.append(S.row([draw('held', cb2, 'a bigger field (district 4\'s 8th), whole', scale=16, ambient=8, pitch=34.0, yaw=35.0),
                           draw('burst', cb2, 'burst', scale=16, ambient=8, pitch=34.0, yaw=35.0)], 30))
        page('cysts-ingame.png', 'Ring one\'s cysts in game: option A, stepped blisters',
             'the real plan (InsidePlan / FleshPlan) drawn with the real blockstates, models and textures in '
             'src/main/resources; the yolk at the beat\'s swell', rows)
    if 'rings' not in want:
        return
    # ---- ring one: a district corner by its south wall (the wall at z -97 faces +z), district 0's third battery, the
    # well beside it and the veins and crust round them; cut away above 12 so the floor shows
    corner = (334, 360, -97, -56, FLOOR, FLOOR + 13)
    ring1 = [pair(corner, 'ring one, district 1 by its wall: battery, Font well, veins, crust', **kw),
             pair((180, 200, -44, -24, FLOOR, FLOOR + 10), 'ring one: district 1\'s first battery', **kw),
             pair((201, 220, -60, -40, FLOOR, FLOOR + 8), 'ring one: a marrow spawner', **kw)]
    # district 1's bulkhead at x 442: cut away east of the door plane so its iris blades and rim face the camera
    door = (432, 443, -16, 17, FLOOR, FLOOR + 30)
    ring1.append(pair(door, 'ring one: a bulkhead\'s iris door, blades and lit rim', scale=10, ambient=10, pitch=18.0, yaw=55.0))
    page('ingame-ring1.png', 'Ring one in game after the blocks redo',
         'the real plan (InsidePlan) drawn with the real blockstates, models and textures in src/main/resources; '
         'a dim ambient so the blocks\' own light shows', ring1)
    # ---- ring two: a spiral stair up to the first gallery, its rail; a battery, the index stone, a copying desk ----
    # district 0's stair at (122, 1001): the floor, the stair's 3x3 cell and the first gallery's deck and rail kept,
    # the shelves round the cell cut away
    st = (116, 129, 995, 1008, FLOOR, FLOOR + 16)
    deck = StacksLevel(1)
    st_keep = lambda x, y, z: y <= FLOOR or (121 <= x <= 123 and 1000 <= z <= 1002) or deck <= y <= deck + 1
    ring2 = [pair(st, 'ring two: a spiral stair to the first gallery and its rail', st_keep, scale=20, ambient=11, pitch=28.0, yaw=40.0),
             pair((86, 95, 981, 990, StacksLevel(1), StacksLevel(1) + 15), 'ring two: a rolling ladder, first to second gallery',
                  lambda x, y, z: y in (StacksLevel(1), StacksLevel(2)) or (89 <= x <= 91 and 984 <= z <= 986), scale=16, ambient=11, pitch=24.0, yaw=40.0)]
    ring2.append(pair((259, 270, 1002, 1013, FLOOR, FLOOR + 8), 'ring two: a battery in its room', **kw))
    ring2.append(S.row([pair((290, 299, 1034, 1043, FLOOR, FLOOR + 4), 'ring two: the index stone', lambda x, y, z: y <= FLOOR + 1 or (x, z) == (294, 1038), **kw),
                        pair((295, 306, 1051, 1062, FLOOR, FLOOR + 6), 'ring two: a copying desk', **kw)], 40))
    page('ingame-ring2.png', 'Ring two (the Stacks) in game after the blocks redo',
         'StacksPlan drawn with the real assets; shelves cut away above the features so they show', ring2)
    # ---- ring three: an inkwell, a quill rack, the seal, the page floor and its chains ----------------------------
    ring3 = [S.row([pair((70, 81, 2065, 2076, FLOOR, FLOOR + 7), 'ring three: an inkwell', **kw),
                    pair((113, 124, 2024, 2035, FLOOR, FLOOR + 8), 'ring three: a quill rack', **kw)], 40),
             S.row([pair((99, 108, 2049, 2058, FLOOR, FLOOR + 3), 'ring three: the district\'s seal', **kw)], 40),
             pair((60, 84, 2048 + 20, 2048 + 32, FLOOR - 1, FLOOR + 30), 'ring three: a page\'s edge, its chains up to the wall (the wall cut away)',
                  scale=12, ambient=10, pitch=26.0, yaw=40.0)]
    page('ingame-ring3.png', 'Ring three (the Scriptorium) in game after the blocks redo',
         'ScriptoriumPlan drawn with the real assets', ring3)


def StacksLevel(f):
    return FLOOR + [0, 13, 27, 40][f]


if __name__ == '__main__':
    main()
