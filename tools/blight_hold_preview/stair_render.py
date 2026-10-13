#!/usr/bin/env python3
"""rf330: pictures of a Hold's way in (StairDump's output), with the real textures.

  tools/blight_hold_preview/stair.sh <out dir>
    -> <prefix>mouth.png   the Heart's room with its roof and near walls off: the shaft's mouth in its floor
    -> <prefix>shaft_a/b.png   the shaft cut open down its middle (each half): the stair round its pillar
    -> <prefix>turn.png    one turn of the stair alone, from above
"""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "blight_works_preview"))
import hive_render as H  # noqa: E402
import scene as S  # noqa: E402


def load(path):
    sc = {}
    for line in open(path):
        v = line.split()
        p = (int(v[0]), int(v[1]), int(v[2]))
        if v[3] == "STAIR":
            sc[p] = ("blight_chitin_stairs", {"facing": v[4], "half": "bottom", "shape": "straight", "waterlogged": "false"})
        elif v[3] == "SLAB":
            sc[p] = ("blight_chitin_slab", {"type": "bottom", "waterlogged": "false"})
        else:
            sc[p] = H.PARTS.get(v[3], (v[3], {}))
    return sc


def main(src, dst, prefix=""):
    os.makedirs(dst, exist_ok=True)
    sc = load(src)
    # The room round the Heart with everything over its floor gone but the Heart: the shaft's mouth in the floor.
    mouth = {p: b for p, b in sc.items() if -3 <= p[0] <= 9 and -5 <= p[2] <= 5 and -5 <= p[1] <= 0
             and (p[1] < 0 or b[0] == "blight_heart")}
    S.render(mouth, os.path.join(dst, prefix + "mouth.png"), S.Camera(yaw=200, pitch=55, scale=32), sky=H.SKY)
    # The shaft cut open down its middle, twice (the far half from each side), the room's floor on top.
    for name, keep, yaw in (("shaft_a.png", lambda p: p[2] <= 0, 180), ("shaft_b.png", lambda p: p[2] >= 0, 0)):
        part = {p: b for p, b in sc.items() if -1 <= p[0] <= 7 and -4 <= p[2] <= 4 and -12 <= p[1] <= -1 and keep(p)}
        S.render(part, os.path.join(dst, prefix + name), S.Camera(yaw=yaw, pitch=28, scale=30), sky=H.SKY)
    # One turn of the stair alone (no shaft walls), from above: which way each step rises.
    turn = {p: b for p, b in sc.items() if -9 <= p[1] <= -1 and abs(p[0] - 3) <= 2 and abs(p[2]) <= 2
            and b[0] in ("blight_chitin_stairs", "blight_chitin_slab", "blight_pillar", "blight_glyph")}
    S.render(turn, os.path.join(dst, prefix + "turn.png"), S.Camera(yaw=200, pitch=40, scale=44), sky=H.SKY)

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else "")
