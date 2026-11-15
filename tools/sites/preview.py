#!/usr/bin/env python3
"""Offline renders of the overworld sites' templates (create-tier plan 06): each variant from two sides on a patch of grass,
and the intact plan beside the ruin. Run from the repo root after tools/sites/run.sh:

  VANILLA=/path/with/assets/minecraft python3 tools/sites/preview.py OUT_DIR [intact.nbt ...]
"""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
from workshop_preview import Scene, read_nbt, sheet

SITES = 'src/main/resources/data/relicforge/structures/sites'


def scene(path, ground=3, below=None):
    nbt = read_nbt(path)
    sx, sy, sz = nbt['size']
    sc = Scene()
    taken = set()
    for b in nbt['blocks']:
        st = nbt['palette'][b['state']]
        p = tuple(b['pos'])
        if p[1] == 0:
            taken.add((p[0], p[2]))
        if st['Name'] == 'minecraft:air' or below is not None and p[1] >= below:
            continue
        sc.put(p, st['Name'], **st.get('Properties', {}))
    # The land round it: grass on the layer the jigsaw sinks into the ground, dirt under it.
    for x in range(-ground, sx + ground):
        for z in range(-ground, sz + ground):
            if (x, z) not in taken:
                sc.put((x, 0, z), 'minecraft:grass_block', snowy='false')
            sc.put((x, -1, z), 'minecraft:dirt')
    return sc


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    names = sorted(f[:-4] for f in os.listdir(SITES) if f.endswith('.nbt'))
    shots = []
    for n in names:
        sc = scene(f'{SITES}/{n}.nbt')
        a = sc.render(f'{out}/{n}_front.png', yaw=200, pitch=28, px=40, label=f'{n} (front)')
        b = sc.render(f'{out}/{n}_back.png', yaw=20, pitch=28, px=40, label=f'{n} (back)')
        # The layout: everything from the wall tops up taken off, seen from above.
        c = scene(f'{SITES}/{n}.nbt', below=4).render(f'{out}/{n}_plan.png', yaw=200, pitch=62, px=40, label=f'{n} (cut at the wall tops)')
        shots += [a, b, c]
    sheet(shots, 3, f'{out}/abandoned_smithy_sheet.png')
    extra = sys.argv[2:]
    if extra:
        pair = []
        for p in extra:
            pair.append(scene(p).render(None, yaw=200, pitch=28, px=40, label=os.path.basename(p)[:-4]))
        sheet(pair, len(pair), f'{out}/intact_vs_ruin.png')


if __name__ == '__main__':
    main()
