#!/usr/bin/env python3
"""Vault entrance rework previews (2026-12-10): the four open-land Vault entrances as master builds them, and the
proposed replacements, on the same ground. Run from the repo root:

    VANILLA=<folder holding assets/minecraft> python3 tools/vault_entrances/sheet.py OUT_DIR
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import vox  # noqa: E402
import current  # noqa: E402
import proposals as P  # noqa: E402
from workshop_preview import sheet  # noqa: E402


def player(w, p):
    """A player's height in red by the door, for scale."""
    x, y, z = p
    w.set((x, y, z), 'red_concrete')
    w.set((x, y + 1, z), 'red_concrete')


def overworld(build, label, out, mark=None, side=False):
    w = vox.World()
    vox.terrain(w, half=64, trees=70, amp=6)
    d = build(w)
    if mark and d:
        player(w, (d[0] + mark[0], w.top(d[0] + mark[0], d[2] + mark[1]), d[2] + mark[1]))
    shots = [w.render(None, yaw=210, pitch=24, px=5, label=label + ' (wide)')]
    shots.append(w.render(None, yaw=120 if side else 30, pitch=12, px=5, label=label + (' (side)' if side else ' (back)')))
    if d:
        cy = max(d[1], w.top(d[0], d[2]) - 1)
        shots.append(w.render(None, yaw=200, pitch=20, px=12, size=(640, 420), centre=(d[0] + .5, cy + 6, d[2] + .5),
                              label=label + ' (at the door; red = a player)'))
    return shots


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    rows = []
    only = os.environ.get('ONLY')
    rows.append(overworld(lambda w: (vox.clear_trees(w, -6, -5, 6, 24), current.dome_footing(w))[1], 'V1 now: fallen rib', out))
    rows.append(overworld(P.counterweight, 'V1 A: the Counterweight', out, mark=(2, -3), side=True))
    rows.append(overworld(P.batten, 'V1 B: the Lowered Batten', out, mark=(2, 2)))
    rows.append(overworld(P.footing, 'V1 C: the Footing', out, mark=(2, 3)))
    for i, r in enumerate(rows):
        for j, im in enumerate(r):
            im.save(f'{out}/v1_{i}_{j}.png')
    for i, r in enumerate(rows):
        sheet(r, len(r), f'{out}/v1_option_{i}.png')

    # V3: the Plenum
    shots = []
    for lab, fn in (('V3 now: Blind Main stub', lambda w: current.blind_main(w, gy=w.top(0, 0))),
                    ('V3 proposed: a Main-sized Blind Main', P.blind_main_full)):
        w = vox.World()
        P.nether_ground(w, half=64)
        d = fn(w)
        shots.append(w.render(None, yaw=210, pitch=24, px=5, bg=(52, 22, 20), label=lab))
        shots.append(w.render(None, yaw=170, pitch=6, px=7, bg=(52, 22, 20), label=lab + ' (low, side)'))
    sheet(shots, 2, f'{out}/v3_sheet.png')

    # V4: the Interstice
    shots = []
    w = vox.World()
    P.island(w, 0, 80, 0)
    from vox import World
    bottom = min(p[1] for p in w.b) - 1
    current.unwoven_knot(w, 0, 0, bottom + 1)
    shots.append(w.render(None, yaw=210, pitch=-12, px=6, bg=(16, 12, 26), label='V4 now: the Unwoven Knot'))
    w = vox.World()
    P.island(w, 0, 80, 0)
    P.knot(w, 0, min(p[1] for p in w.b) - 13, 0, size=24)
    shots.append(w.render(None, yaw=210, pitch=-12, px=6, bg=(16, 12, 26), label='V4 proposed: a knot tied in a real Strand'))
    sheet(shots, 2, f'{out}/v4_sheet.png')

    # V5: the Abyss, as built (water left out so it shows)
    w = vox.World()
    current.bathysphere(w, 0, 100, 0)
    sheet([w.render(None, yaw=210, pitch=16, px=7, bg=(14, 30, 44), label='V5 now: the Bathysphere (water hidden)')], 1,
          f'{out}/v5_now.png')


if __name__ == '__main__':
    main()
