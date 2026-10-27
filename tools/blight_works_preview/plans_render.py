#!/usr/bin/env python3
"""rf205: draws PlanDump's Throne, Crucible and Spire with the real textures (plans.sh runs it).

  throne.png / crucible.png: the hall from above, cut away at head height so you see its floor, pillars and walls;
  throne_wall.png: a stretch of the Throne's far wall up close; spire.png: the Spire on open ground.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import scene as S  # noqa: E402

A = {"aspect": 0}
PROPS = {"blight_pillar": {"axis": "y", "aspect": 0}, "blight_lattice": {"half": "false", "aspect": 0},
         "blight_conduit": {"lit": "true", "aspect": 0}}
SKY = ((34, 38, 56), (16, 14, 22))


def load(path):
    sc = {}
    for line in open(path):
        x, y, z, name = line.split()
        sc[(int(x), int(y), int(z))] = (name, PROPS.get(name, A))
    return sc


def hall(src, out, cut=9, scale=7):
    sc = {p: b for p, b in load(src).items() if p[1] <= cut}
    S.render(sc, out, S.Camera(yaw=225, pitch=42, scale=scale), sky=SKY)
    return sc


def wall(sc, out, scale=26):
    xs = [p[0] for p in sc]
    zs = [p[2] for p in sc]
    x0 = min(xs)
    zc = (min(zs) + max(zs)) // 2
    part = {p: b for p, b in sc.items() if p[0] <= x0 + 9 and abs(p[2] - zc) <= 9 and p[1] <= 12}
    S.render(part, out, S.Camera(yaw=235, pitch=24, scale=scale), sky=SKY)


def join_pipes(sc):
    """rf590: each pipe joined to its neighbours as BlightPipeBlock.joins does (pipes, conduits, the Blight's solid
    blocks and its lattice)."""
    steps = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
    for p, (name, _) in list(sc.items()):
        if name != "blight_pipe":
            continue
        props = {"aspect": 0, "dark": "false"}
        for d, (dx, dy, dz) in steps.items():
            q = sc.get((p[0] + dx, p[1] + dy, p[2] + dz))
            props[d] = "true" if q and (q[0] in ("blight_pipe", "blight_conduit", "blight_lattice") or q[0] in S.OPAQUE and q[0].startswith("blight_")) else "false"
        sc[p] = (name, props)


def spire(src, out, scale=14):
    sc = load(src)
    sc = {p: b for p, b in sc.items() if p[1] >= -1}
    join_pipes(sc)
    r = max(max(abs(p[0]), abs(p[2])) for p in sc) + 4
    for x in range(-r, r + 1):
        for z in range(-r, r + 1):
            if (x, -1, z) not in sc:
                sc[(x, -1, z)] = ("minecraft:grass_block", {"snowy": "false"})
            sc[(x, -2, z)] = ("minecraft:dirt", {})
    S.render(sc, out, S.Camera(yaw=225, pitch=20, scale=scale), sky=SKY)


def main(src, dst):
    sc = hall(os.path.join(src, "throne.txt"), os.path.join(dst, "throne.png"))
    wall(sc, os.path.join(dst, "throne_wall.png"))
    hall(os.path.join(src, "crucible.txt"), os.path.join(dst, "crucible.png"))
    spire(os.path.join(src, "spire.txt"), os.path.join(dst, "spire.png"))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
