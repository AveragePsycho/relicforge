#!/usr/bin/env python3
"""Part 5, step 1: offline pictures of an Annex region (the Foundry Yards) with the real block models and textures.

  python3 tools/annex_preview/annex_render.py <box.txt> <out.png> [yaw] [pitch] [scale]
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "blight_works_preview"))
import scene as S  # noqa: E402
import hive_render as H  # noqa: E402

ANNEX = (46, 155, 255)
SKY = ((10, 16, 34), (3, 4, 9))


def load(path):
    rows = []
    for line in open(path):
        x, y, z, name = line.split()
        rows.append(((int(x), int(y), int(z)), name))
    tmp = path + ".h"
    with open(tmp, "w") as f:
        for p, name in rows:
            if name in ("AIR", "EXIT", "ICHOR", "LATTICE", "VEIN", "KNOT", "DOWN"):
                continue
            f.write("%d %d %d %s\n" % (p[0], p[1], p[2], name))
    sc = H.load(tmp)
    for p, name in rows:
        if name == "AIR":
            sc.pop(p, None)
        elif name == "EXIT":
            sc[p] = ("blight_seal", {"aspect": 0, "kind": "exit", "open": "true"})
        elif name == "ICHOR":
            sc[p] = ("blight_resin", {})
        elif name == "LATTICE":
            sc[p] = ("blight_lattice", {"half": "false"})
        elif name == "VEIN":
            sc[p] = ("blight_conduit", {"lit": "true"})
        elif name == "KNOT":
            sc[p] = ("blight_knot", {"aspect": 0})
        elif name == "DOWN":
            sc[p] = ("blight_seal", {"aspect": 0, "kind": "down", "open": "true"})
    # The ground's top layer only: drop what can't be seen from above.
    return sc


if __name__ == "__main__":
    src, out = sys.argv[1], sys.argv[2]
    yaw = float(sys.argv[3]) if len(sys.argv) > 3 else 225
    pitch = float(sys.argv[4]) if len(sys.argv) > 4 else 32
    scale = float(sys.argv[5]) if len(sys.argv) > 5 else 8
    S.render(load(src), out, S.Camera(yaw=yaw, pitch=pitch, scale=scale), hive=ANNEX, sky=SKY)
