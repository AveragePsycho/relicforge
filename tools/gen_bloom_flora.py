#!/usr/bin/env python3
"""The Bloom's v3 growth (thread G, Jams V2/V3 A 2026-12-15): hall pieces (towering cap, stipe pillar, cap stand,
lantern caps, hanging veil, mould mound) and traps (tripstrand, spore mine, snare mat, crier cap). Shapes are the ones
on the approved model sheet (zombie-outbreak/dressing/v3), on the same 2 px grid and growth.png materials as
tools/gen_bloom_blocks.py. Pieces longer than a block are cut into ROOT / MID / TIP block models; a towering cap's top
overhangs its block by up to 12 px a side (inside the -16..32 a model may use). Every model stays within MAX_BOXES.

Writes models/block/bloom/<piece>[_<part>][_ashen].json, the simple pack's twins, blockstates/bloom_<id>.json and
models/item/bloom_<id>.json. Run from the repo root after gen_bloom_blocks.py: python3 tools/gen_bloom_flora.py.
"""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
from gen_bloom_blocks import A, SIMPLE, MAX_BOXES, FACING_Y, merge, model, simple_boxes, write, ashen_child  # noqa: E402

G = 8


def octagon(out, cx, y, cz, r, mat, chamfer=None):
    """A stepped octagon layer (merges to 3 boxes): cx, cz centre in cells (may be .5), r half-width in cells."""
    c = chamfer if chamfer is not None else max(1, round(r * 0.35))
    lo, hi = int(round(cx - r)), int(round(cx + r))
    zl, zh = int(round(cz - r)), int(round(cz + r))
    for x in range(lo, hi):
        for z in range(zl, zh):
            inner_x = lo + c <= x < hi - c
            inner_z = zl + c <= z < zh - c
            if inner_x or inner_z:
                out[(x, y, z)] = mat


def column(out, x0, z0, w, y0, y1, mat):
    for x in range(x0, x0 + w):
        for z in range(z0, z0 + w):
            for y in range(y0, y1):
                out[(x, y, z)] = mat


def towering_cap():
    o = {}
    # root flare and stem (4 px thick, 2.5 blocks)
    octagon(o, 4, 0, 4, 3, 'fibre2', 1)
    column(o, 3, 3, 2, 1, 19, 'fibre')
    # skirt ring hanging off the stem a block up
    for y in (11, 12):
        octagon(o, 4, y, 4, 2, 'gill', 1)
    # cap: gills under, three stepped layers, a few spots
    octagon(o, 4, 19, 4, 9, 'gill', 3)
    octagon(o, 4, 20, 4, 10, 'cap', 3)
    octagon(o, 4, 21, 4, 8, 'cap', 3)
    octagon(o, 4, 22, 4, 5, 'cap', 2)
    for x, z in ((-2, 2), (6, -3), (9, 6), (1, 9)):
        o[(x, 21 if abs(x - 4) + abs(z - 4) > 8 else 22, z)] = 'spot'
    for x, z in ((3, 3),):
        o[(x, 23, z)] = 'spot'
    return o


def cap_stand():
    o = {}
    for cx, cz, h, r in ((2, 2, 11, 4), (6, 5, 7, 3), (1.5, 6.5, 4, 2)):
        x0, z0 = int(cx), int(cz)
        column(o, x0, z0, 1, 0, h, 'fibre')
        octagon(o, x0 + .5, h, z0 + .5, r, 'gill', 1)
        octagon(o, x0 + .5, h + 1, z0 + .5, r - 0.5 if r > 2 else r, 'cap', 1)
    o[(2, 13, 2)] = 'spot'
    return o


def stipe_pillar(height=3):
    """Floor to ceiling: rooted foot, fibrous trunk with a bracket shelf each block, flared head into the ceiling."""
    o = {}
    top = height * G
    octagon(o, 4, 0, 4, 4, 'fibre2', 1)
    octagon(o, 4, 1, 4, 3, 'fibre2', 1)
    column(o, 2, 2, 4, 2, top - 2, 'fibre')
    for y in range(3, top - 3, 3):
        o[(2 + (y // 3) % 4, y, 1)] = 'vein'
    for k in range(1, height):
        y = k * G - 2
        for x in range(1, 7):
            o[(x, y, 6)] = 'cap'; o[(x, y - 1, 6)] = 'gill'
        o[(1, y, 7)] = 'cap'
    octagon(o, 4, top - 2, 4, 3, 'fibre2', 1)
    octagon(o, 4, top - 1, 4, 4, 'fibre2', 1)
    return o


def lanterns2():
    """Ceiling lanterns: threads of different lengths, each ending in a glowing bulb under a small cap (light 6)."""
    o = {}
    for x, z, drop in ((1, 1, 2), (5, 2, 3), (2, 5, 1)):
        top = G
        for y in range(top - drop, top):
            o[(x, y, z)] = 'strand'
        yc = top - drop - 1
        octagon(o, x + .5, yc, z + .5, 1.5, 'cap', 0)
        for y in (yc - 1, yc - 2, yc - 3):
            for dx in (0, 1):
                for dz in (0, 1):
                    if y == yc - 3 and (dx or dz):
                        continue
                    o[(x - 0 + dx - (1 if dx and x == 7 else 0), y, z + dz)] = 'glow'
    return o


def veil():
    """Ceiling veil: a lace of hanging threads with two cross ties, 2 blocks tall, against one side of the block."""
    o = {}
    z = 3
    lens = [14, 9, 15, 11, 7, 13, 10, 5]
    top = 2 * G
    for x in range(G):
        for y in range(top - lens[x], top):
            o[(x, y, z)] = 'fibre' if x % 2 else 'fibre2'
    for y in (top - 4,):
        for x in range(G):
            if (x, y, z) in o:
                o[(x, y, z + 1)] = 'strand'
    for x in range(1, G - 1):
        o[(x, top - 1, z - 1)] = 'm2'
    return o


def mound():
    o = {}
    octagon(o, 4, 0, 4, 4, 'm2', 1)
    octagon(o, 4, 1, 4, 3.5, 'm1', 1)
    octagon(o, 3.5, 2, 4, 2.5, 'm1', 1)
    octagon(o, 3, 3, 4, 1.5, 'm3', 0)
    for x, y, z in ((6, 2, 2), (5, 2, 6), (2, 3, 2), (3, 4, 4)):
        o[(x, y, z)] = 'spot'
    o[(6, 1, 6)] = 'puff'; o[(6, 2, 6)] = 'puff'
    return o


# ---- traps ----------------------------------------------------------------------------------------------------
def tripstrand():
    """A taut strand across a doorway at shin height, beaded with tiny sacs; anchored by a tuft each side."""
    o = {}
    for x in range(G):
        o[(x, 2, 4)] = 'strand'
    for x in (2, 5):
        o[(x, 1, 4)] = 'sac'; o[(x, 3, 4)] = 'sac'
    for x in (0, G - 1):
        for y in (0, 1, 3):
            o[(x, y, 4)] = 'vein'
    return o


def spore_mine():
    """A low bump you could take for a mould lump: a pale pore ring on top is the only tell."""
    o = {}
    octagon(o, 4, 0, 4, 3, 'm2', 1)
    octagon(o, 4, 1, 4, 2, 'm1', 1)
    for x, z in ((3, 3), (4, 4), (3, 4), (4, 3)):
        o[(x, 2, z)] = 'puff'
    o[(3, 2, 3)] = 'spot'
    return o


def snare_mat():
    """Tangled root loops over the floor with a few raised hooks: steps on it hold you briefly."""
    o = {}
    for x in range(G):
        o[(x, 0, 1 + (x * 3) % 6)] = 'strand'
    for z in range(G):
        o[((z * 5 + 2) % G, 0, z)] = 'vein'
    for x, z in ((1, 1), (6, 2), (3, 6), (5, 5)):
        o[(x, 1, z)] = 'strand'; o[(x, 2, z)] = 'vein'
        o[(x + 1 if x < 7 else x - 1, 2, z)] = 'vein'
    return o


def crier_cap(open_=False):
    """A pale fleshy trumpet with a dark throat; when someone walks near it swells and cries."""
    o = {}
    octagon(o, 4, 0, 4, 2, 'sac2', 1)
    column(o, 3, 3, 2, 1, 5 if not open_ else 6, 'sac')
    y = 5 if not open_ else 6
    r = 2.5 if not open_ else 3.5
    octagon(o, 4, y, 4, r, 'sac', 1)
    octagon(o, 4, y + 1, 4, r + .5, 'sac', 1)
    for x in (3, 4):
        for z in (3, 4):
            o[(x, y + 1, z)] = 'bed'
    o[(1 if open_ else 2, y, 4)] = 'vein'
    return o




# ---- pieces -----------------------------------------------------------------------------------------------------

def part(cells, k):
    """Cells of block k (0 = lowest) shifted into that block."""
    return {(x, y - k * G, z): m for (x, y, z), m in cells.items() if k * G <= y < (k + 1) * G}


STACKED = {
    # id: (cells, {part: block index})
    'towering_cap': (towering_cap(), {'root': 0, 'mid': 1, 'tip': 2}),
    'stipe_pillar': (stipe_pillar(3), {'root': 0, 'mid': 1, 'tip': 2}),
    'cap_stand': (cap_stand(), {'root': 0, 'mid': 0, 'tip': 1}),
    'veil': (veil(), {'root': 1, 'mid': 1, 'tip': 0}),   # hangs: the root is the upper block
}
SINGLE = {
    'lanterns': lanterns2(),
    'mound': mound(),
    'tripstrand': tripstrand(),
    'spore_mine': spore_mine(),
    'snare_mat': snare_mat(),
    'crier_cap': crier_cap(),
    'crier_cap_swell': crier_cap(True),
}
ITEM = {'towering_cap': 'towering_cap_tip', 'stipe_pillar': 'stipe_pillar_mid', 'cap_stand': 'cap_stand_tip',
        'veil': 'veil_root', 'lanterns': 'lanterns', 'mound': 'mound', 'tripstrand': 'tripstrand',
        'spore_mine': 'spore_mine', 'snare_mat': 'snare_mat', 'crier_cap': 'crier_cap'}


def emit(name, cells, counts):
    assert cells, name
    assert all(-8 <= x < 16 and 0 <= y < G and -8 <= z < 16 for x, y, z in cells), name
    boxes = merge(cells)
    assert len(boxes) <= MAX_BOXES, f'{name}: {len(boxes)} boxes > {MAX_BOXES}'
    counts[name] = len(boxes)
    write(f'{A}/models/block/bloom/{name}.json', model(boxes))
    write(f'{A}/models/block/bloom/{name}_ashen.json', ashen_child(name))
    write(f'{SIMPLE}/assets/relicforge/models/block/bloom/{name}.json', model(simple_boxes(cells), scale=4.0))


def m(name, ash, **rot):
    out = {'model': f'relicforge:block/bloom/{name}{"_ashen" if ash == "true" else ""}'}
    out.update({k: v for k, v in rot.items() if v})
    return out


def main():
    counts = {}
    for pid, (cells, parts) in STACKED.items():
        for p, k in parts.items():   # cap stands and veils are two blocks: their mid draws as the root
            emit(f'{pid}_{p}', part(cells, k), counts)
        v = {}
        for ash in ('false', 'true'):
            for f, y in FACING_Y.items():
                for p in parts:
                    v[f'ashen={ash},facing={f},part={p}'] = m(f'{pid}_{p}', ash, y=y)
        write(f'{A}/blockstates/bloom_{pid}.json', {'variants': v})
    for sid, cells in SINGLE.items():
        emit(sid, cells, counts)
    states = {
        'lanterns': lambda ash: {f'ashen={ash},facing={f}': m('lanterns', ash, y=y) for f, y in FACING_Y.items()},
        'mound': lambda ash: {f'ashen={ash},facing={f}': m('mound', ash, y=y) for f, y in FACING_Y.items()},
        'tripstrand': lambda ash: {f'ashen={ash},axis=x': m('tripstrand', ash), f'ashen={ash},axis=z': m('tripstrand', ash, y=90)},
        'spore_mine': lambda ash: {f'ashen={ash}': m('spore_mine', ash)},
        'snare_mat': lambda ash: {f'ashen={ash}': m('snare_mat', ash)},
        'crier_cap': lambda ash: {f'ashen={ash},swell=false': m('crier_cap', ash), f'ashen={ash},swell=true': m('crier_cap_swell', ash)},
    }
    for sid, fn in states.items():
        v = {}
        for ash in ('false', 'true'):
            v.update(fn(ash))
        write(f'{A}/blockstates/bloom_{sid}.json', {'variants': v})
    for bid, mdl in ITEM.items():
        write(f'{A}/models/item/bloom_{bid}.json', {'parent': f'relicforge:block/bloom/{mdl}'})
    print('boxes per model:', ', '.join(f'{k} {v}' for k, v in counts.items()))


if __name__ == '__main__':
    main()
