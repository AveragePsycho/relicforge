#!/usr/bin/env python3
"""Offline pictures of the Interstice's Strands and Seams (Nether/End expansion step 4), drawn with the real block
models and textures by tools/blight_works_preview/scene.py.

  python3 tools/interstice_preview/render.py <box.txt> <out.png> <room> [yaw] [pitch] [scale]

<box.txt> is IntersticeDump's box output. Stitches take their room's colours (fibre on the staples, glow in the slit).
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "blight_works_preview"))
sys.path.insert(0, os.path.join(HERE, ".."))
import scene as S  # noqa: E402
import gen_interstice_blocks as G  # noqa: E402

ROOMS = {r[0]: r for r in G.ROOMS}
SKY = ((14, 10, 26), (4, 3, 9))
S.OPAQUE |= {"strand_bundle", "strand_binding", "minecraft:end_stone", "minecraft:grass_block", "minecraft:dirt",
             "minecraft:blackstone", "minecraft:polished_blackstone", "minecraft:basalt", "minecraft:mud",
             "minecraft:moss_block", "minecraft:magma_block", "blight_plating", "backrooms_carpet", "parkade_floor",
             "boiler_floor", "pool_tile", "mall_tile", "hotel_carpet", "linoleum", "library_floor", "boiler_brick",
             "hotel_wall", "school_wall", "library_bookshelf", "backrooms_concrete", "parkade_pillar"}


def parse(state):
    name, props = state, {}
    if "[" in state:
        name, rest = state[:-1].split("[", 1)
        props = dict(kv.split("=") for kv in rest.split(","))
    if name.startswith("relicforge:"):
        name = name[len("relicforge:"):]
    return name, props


def load(path):
    sc = {}
    for line in open(path):
        parts = line.split()
        if len(parts) != 4:
            continue
        x, y, z, state = parts
        name, props = parse(state)
        if name in ("minecraft:light",):
            continue
        if name == "stitch":
            r = ROOMS[props.get("room", "lobby")]
            props["_tint0"] = G.rgb(r[3])
            props["_tint1"] = G.rgb(r[1])
            props.setdefault("open", "false")
            props.setdefault("picked", "0")
        sc[(int(x), int(y), int(z))] = (name, props)
    # Only what can be seen: drop end stone buried on every side.
    solid = {p for p, (n, _) in sc.items() if n in S.OPAQUE}
    for p in list(sc):
        if sc[p][0] == "minecraft:end_stone" and all((p[0] + d[0], p[1] + d[1], p[2] + d[2]) in solid for d in S.DIRS.values()):
            del sc[p]
    return sc


if __name__ == "__main__":
    src, out, room = sys.argv[1], sys.argv[2], sys.argv[3]
    yaw = float(sys.argv[4]) if len(sys.argv) > 4 else 225
    pitch = float(sys.argv[5]) if len(sys.argv) > 5 else 28
    scale = float(sys.argv[6]) if len(sys.argv) > 6 else 10
    glow = G.rgb(ROOMS[room][3])
    S.render(load(src), out, S.Camera(yaw=yaw, pitch=pitch, scale=scale), hive=glow, sky=SKY)
