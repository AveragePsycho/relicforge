#!/usr/bin/env python3
"""rf767 (smeltery pass, Jams 2026-11-07: "a modeling quality pass on ... molds and matrixes"): a mold shows the piece it
casts and a matrix its delivery's channel. Each is a clay slab with the outline cut into its top, from the same widths the
pour and the anvil use (Mold.profile, Matrix.profile), so the cut in your hand is the shape that fills on the table.

The widths come from tools/cast_profiles.json, dumped from the Java by tools/DumpProfiles.java (run it again if a profile
changes). Writes models/item/mold.json (overrides by relicforge:cast, the kind's ordinal + 1; a blank mold keeps the
plain cut) and mold_<kind>.json, and the same for matrix (by lean, in Matrix.LEANS order, then blank, then sundry).
Run from the repo root: python3 tools/gen_cast_molds.py. Deterministic.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402

A = 'src/main/resources/assets/relicforge/models/item'
FACES = ('north', 'south', 'east', 'west', 'up', 'down')
DISPLAY = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 3, 0], 'scale': [0.8, 0.8, 0.8]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.5, 0.5, 0.5]},
    'fixed': {'rotation': [90, 0, 0], 'translation': [0, 0, -2], 'scale': [0.8, 0.8, 0.8]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.4, 0.4, 0.4]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 4, 0], 'scale': [0.4, 0.4, 0.4]},
}
# tools/cast_profiles.json lists kinds in ArtifactKind order (the property is the ordinal + 1) and leans in Matrix.LEANS
# order, then blank and sundry, as DumpProfiles walks them.


def box(frm, to, tex, faces=FACES):
    return {'from': list(frm), 'to': list(to), 'faces': {f: {'texture': '#' + tex} for f in faces}}


def slab(widths, gate):
    """The clay slab with {@code widths} cut into its top along z (column 0 at the gate end, z=2), half-widths to 5 px."""
    els = [box((1, 0, 1), (15, 2, 15), 'clay')]
    step = 12 / len(widths)
    runs = []
    for i, w in enumerate(widths):
        hw = max(0.5, round(w * 5))
        if runs and runs[-1][1] == hw:
            runs[-1][2] = i + 1
        else:
            runs.append([i, hw, i + 1])
    for a, hw, b in runs:
        z0, z1 = 2 + a * step, 2 + b * step
        els.append(box((1, 2, z0), (8 - hw, 3, z1), 'clay'))
        els.append(box((8 + hw, 2, z0), (15, 3, z1), 'clay'))
        els.append(box((8 - hw, 2.25, z0), (8 + hw, 2.35, z1), 'groove', faces=('up',)))
    # The ends: solid at the crown, a gate cut where the pour comes in.
    els.append(box((1, 2, 14), (15, 3, 15), 'clay'))
    if gate:
        els += [box((1, 2, 1), (7, 3, 2), 'clay'), box((9, 2, 1), (15, 3, 2), 'clay'),
                box((7, 2.25, 1), (9, 2.35, 2), 'groove', faces=('up',))]
    else:
        els.append(box((1, 2, 1), (15, 3, 2), 'clay'))
    # The pour lip: a raised edge along the two long sides.
    els += [box((1, 3, 1), (2, 3.5, 15), 'clay'), box((14, 3, 1), (15, 3.5, 15), 'clay')]
    return els


def model(textures, elements, overrides=None):
    m = {'parent': 'block/block', 'textures': dict(textures, particle=textures['clay']), 'display': DISPLAY,
         'elements': elements}
    if overrides:
        m['overrides'] = overrides
    return zfight.tidy(m)


def write(path, obj):
    with open(path, 'w') as f:
        json.dump(obj, f, indent=1)
        f.write('\n')


def main():
    prof = json.load(open('tools/cast_profiles.json'))
    mold_tex = {'clay': 'minecraft:block/terracotta', 'groove': 'minecraft:block/brown_terracotta'}
    matrix_tex = {'clay': 'minecraft:block/light_gray_terracotta', 'groove': 'minecraft:block/amethyst_block'}
    KINDS, LEANS = list(prof['mold']), list(prof['matrix'])
    over = []
    for i, k in enumerate(KINDS):
        write(f'{A}/mold_{k}.json', model(mold_tex, slab(prof['mold'][k], False)))
        over.append({'predicate': {'relicforge:cast': i + 1}, 'model': f'relicforge:item/mold_{k}'})
    plain = [0.12] * 4 + [0.3] * 16 + [0.12] * 4
    write(f'{A}/mold.json', model(mold_tex, slab(plain, False), over))
    over = []
    for i, l in enumerate(LEANS):
        write(f'{A}/matrix_{l}.json', model(matrix_tex, slab(prof['matrix'][l], True)))
        over.append({'predicate': {'relicforge:cast': i + 1}, 'model': f'relicforge:item/matrix_{l}'})
    write(f'{A}/matrix.json', model(matrix_tex, slab(prof['matrix']['blank'], True), over))


if __name__ == '__main__':
    main()
