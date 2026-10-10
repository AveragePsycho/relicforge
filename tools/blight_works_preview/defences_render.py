#!/usr/bin/env python3
"""rf214: offline pictures of the Blight's defences, from the real models and textures (scene.py).

  python3 tools/blight_works_preview/defences_render.py <out dir>
    -> defences.png  each defence block alone (thorn cells in their four phases, the tether still and spinning)
    -> ward.png      a stretch of the Ward: two pylons, the shield between, the thorn field in front, a tether post
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import scene as S  # noqa: E402
import works_render as W  # noqa: E402
import hive_render as H  # noqa: E402

A = {"aspect": 0}


def blocks():
    out = []
    for name, props, label in (("blight_ward", A, "ward core"),
                               ("blight_turret", dict(A, _model="relicforge:block/blight_turret_item"), "lens turret"),
                               ("blight_mortar", A, "mortar"), ("blight_port", A, "sentry port"),
                               ("blight_thorn", dict(A, phase=0), "thorn: quiet"), ("blight_thorn", dict(A, phase=1), "thorn: flaring"),
                               ("blight_thorn", dict(A, phase=2), "thorn: spiked"), ("blight_thorn", dict(A, phase=3), "thorn: resting"),
                               ("blight_tether", dict(A, spin="false"), "tether post"), ("blight_tether", dict(A, spin="true"), "tether: spinning")):
        out.append(W.tile({(0, 0, 0): (name, props)}, 80, label))
    sc = {}
    for x in range(3):
        for y in range(2):
            sc[(x, y, 0)] = ("blight_shield", A)
    out.append(W.tile(sc, 48, "shield membrane"))
    return out


def ward():
    sc = {}
    for x in range(-3, 12):
        for z in range(-2, 8):
            sc[(x, -1, z)] = ("blight_thorn", dict(A, phase=0)) if z > 2 and (x + z) % 2 == 0 else ("blight_plating", A)
    sc[(4, -1, 4)] = ("blight_thorn", dict(A, phase=1))
    sc[(6, -1, 4)] = ("blight_thorn", dict(A, phase=2))
    for px in (0, 8):
        for y in range(0, 6):
            sc[(px, y, 1)] = ("blight_ward", A) if y == 3 else ("blight_turret", dict(A, _model="relicforge:block/blight_turret_item")) \
                if y == 5 else ("blight_pillar", {"axis": "y"})
    for x in range(1, 8):
        for y in range(0, 5):
            sc[(x, y, 1)] = ("blight_shield", A)
    # The plinth behind.
    for x in range(-3, 12):
        for y in range(0, 7):
            sc[(x, y, -1)] = ("blight_glyph", A) if y in (2, 3) else ("blight_plating", A)
    sc[(10, 0, 6)] = ("blight_pipe", {d: ("true" if d in ("east", "west") else "false") for d in ("north", "south", "east", "west", "up", "down")})
    sc[(11, 0, 6)] = ("blight_pipe", {d: ("true" if d in ("west",) else "false") for d in ("north", "south", "east", "west", "up", "down")})
    sc[(10, 1, 6)] = ("blight_tether", dict(A, spin="true"))
    return sc


def main(dst):
    os.makedirs(dst, exist_ok=True)
    W.sheet(blocks(), 4, os.path.join(dst, "defences.png"))
    S.render(ward(), os.path.join(dst, "ward.png"), S.Camera(yaw=205, pitch=24, scale=30), sky=H.SKY)


if __name__ == "__main__":
    main(sys.argv[1])
