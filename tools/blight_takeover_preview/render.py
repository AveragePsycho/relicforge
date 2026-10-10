#!/usr/bin/env python3
"""rf221: a plains house and its road taken over (core Takeover + blight/Takeovers' rules, ported): as built,
transmuted (same shapes in the Works' blocks), reorganised (a Foundry bay, the road a conduit). Real block models via
tools/blight_works_preview/scene.py. Run from the repository root: python3 tools/blight_takeover_preview/render.py <out dir>"""
import sys
sys.path.insert(0, "tools/blight_works_preview")
import scene as S  # noqa: E402
from PIL import Image  # noqa: E402

out = sys.argv[1]
A = {"aspect": "0"}
SKY = ((34, 38, 56), (16, 14, 22))
X0, Z0, X1, Z1, FLOOR, TOP = 0, 0, 6, 4, 1, 3  # walls x0..x1, z0..z1, floor y1, top y3


def stairs(name, facing):
    return (name, {"facing": facing, "half": "bottom", "shape": "straight", "waterlogged": "false"})


def built():
    sc = {}
    for x in range(-3, 10):
        for z in range(-6, 8):
            sc[(x, 0, z)] = ("minecraft:grass_block", {"snowy": "false"})
    for x in range(-3, 10):
        for z in (-3, -2, -4):
            sc[(x, 0, z)] = ("minecraft:dirt_path", {})
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            sc[(x, 0, z)] = ("minecraft:cobblestone", {})
            edge_x, edge_z = x in (X0, X1), z in (Z0, Z1)
            for y in range(FLOOR, TOP + 1):
                if edge_x and edge_z:
                    sc[(x, y, z)] = ("minecraft:oak_log", {"axis": "y"})
                elif edge_x or edge_z:
                    window = y == 2 and ((edge_z and x in (2, 4)) or (edge_x and z == 2))
                    door = z == Z0 and x == 3 and y <= 2
                    if door:
                        continue
                    sc[(x, y, z)] = ("minecraft:glass", {}) if window else ("minecraft:oak_planks", {})
    # A gable roof of stairs, running along x, overhanging by one.
    for x in range(X0 - 1, X1 + 2):
        for i, z in enumerate(range(Z0 - 1, 2)):
            sc[(x, TOP + 1 + i, z)] = stairs("minecraft:oak_stairs", "south")
        for i, z in enumerate(range(Z1 + 1, 2, -1)):
            sc[(x, TOP + 1 + i, z)] = stairs("minecraft:oak_stairs", "north")
        sc[(x, TOP + 4, 2)] = ("minecraft:oak_slab", {"type": "bottom", "waterlogged": "false"})
    for z in range(Z0 + 1, Z1):
        for y in range(TOP + 1, TOP + 1 + (2 - abs(z - 2)) + 1):
            if (X0, y, z) not in sc:
                sc[(X0, y, z)] = ("minecraft:oak_planks", {})
                sc[(X1, y, z)] = ("minecraft:oak_planks", {})
    sc[(3, 1, 2)] = ("minecraft:white_bed", {"facing": "north", "part": "head", "occupied": "false"})
    sc[(3, 1, 3)] = ("minecraft:white_bed", {"facing": "north", "part": "foot", "occupied": "false"})
    sc[(5, 1, 3)] = ("minecraft:composter", {"level": "0"})
    sc[(1, 1, 1)] = ("minecraft:torch", {})
    return sc


TRANSMUTE = {"minecraft:oak_planks": ("blight_plating", A), "minecraft:cobblestone": ("blight_chitin", {}),
             "minecraft:glass": ("blight_membrane", A), "minecraft:composter": ("blight_comb", A),
             "minecraft:torch": ("blight_lens", dict(A, hanging="false"))}


def transmute(sc):
    t = {}
    for p, (name, props) in sc.items():
        if name in TRANSMUTE:
            t[p] = TRANSMUTE[name]
        elif name == "minecraft:oak_log":
            t[p] = ("blight_pillar", {"axis": props["axis"]})
        elif name == "minecraft:oak_stairs":
            t[p] = ("blight_chitin_stairs", props)
        elif name == "minecraft:oak_slab":
            t[p] = ("blight_chitin_slab", props)
        elif name == "minecraft:white_bed":
            continue
        else:
            t[p] = (name, props)
    return t


PART = {"PILLAR": ("blight_pillar", {"axis": "y"}), "PLATE": ("blight_plating", A), "GLYPH": ("blight_glyph", A),
        "ROTOR": ("blight_rotor", {"axis": "y", "_spin": 20}), "LENS": ("blight_lens", dict(A, hanging="false")),
        "LENS_DOWN": ("blight_lens", dict(A, hanging="true")), "COMB": ("blight_comb", A)}
WALLS = {"blight_plating", "blight_chitin", "blight_pillar", "blight_glyph"}


def house(x0, z0, x1, z1, floor, top, annex):
    """Takeover.house, ported."""
    cells = []
    cx, cz = (x0 + x1) // 2, (z0 + z1) // 2
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            ex, ez = x in (x0, x1), z in (z0, z1)
            if ex or ez:
                for y in range(floor, top + 1):
                    part = "PILLAR" if ex and ez else "GLYPH" if y == floor + 2 else "PLATE"
                    cells.append((x, y, z, part, "ANY" if ex and ez else "SOLID"))
            elif annex and (x in (x0 + 1, x1 - 1) or z in (z0 + 1, z1 - 1)):
                for y in range(floor + 1, min(top, floor + 2) + 1):
                    cells.append((x, y, z, "COMB", "EMPTY"))
            cells.append((x, top + 1, z, "ROTOR" if (x, z) == (cx, cz) else "PLATE", "ANY"))
    cells.append((cx, top + 2, cz, "LENS", "ANY"))
    if not annex:
        cells.append((cx, floor, cz, "GLYPH", "ANY"))
        if top - floor >= 3:
            cells.append((cx, top, cz, "LENS_DOWN", "EMPTY"))
    return cells


def reorganise(t):
    r = dict(t)
    for x, y, z, part, over in house(X0, Z0, X1, Z1, FLOOR, TOP, False):
        cur = r.get((x, y, z))
        if over == "SOLID" and (cur is None or cur[0] not in WALLS):
            continue
        if over == "EMPTY" and cur is not None:
            continue
        r[(x, y, z)] = PART[part]
    roof = TOP + 1
    for p in list(r):
        inside = X0 <= p[0] <= X1 and Z0 <= p[2] <= Z1
        if r[p][0] in ("blight_chitin_stairs", "blight_chitin_slab") and not (inside and p[1] <= roof):
            del r[p]
        elif not inside and p[1] > roof - 3 and r[p][0] in ("blight_plating", "blight_pillar") and p[1] > 0:
            del r[p]
        elif inside and p[1] > roof and r[p][0] in ("blight_plating", "blight_pillar"):
            del r[p]
    # The road's middle line, a conduit flush with it.
    for x in range(-3, 10):
        r[(x, 0, -3)] = ("blight_pipe", {})
    for x in range(-3, 10):
        links = {d: "false" for d in S.DIRS}
        if x > -3: links["west"] = "true"
        if x < 9: links["east"] = "true"
        r[(x, 0, -3)] = ("blight_pipe", links)
    return r


def main():
    stages = [built(), None, None]
    stages[1] = transmute(stages[0])
    stages[2] = reorganise(stages[1])
    ims = []
    for i, sc in enumerate(stages):
        p = f"{out}/takeover_{i}.png"
        S.render(sc, p, S.Camera(yaw=210, pitch=28, scale=22), sky=SKY)
        ims.append(Image.open(p))
    W = sum(im.width for im in ims)
    H = max(im.height for im in ims)
    sheet = Image.new("RGB", (W, H), (16, 14, 22))
    x = 0
    for im in ims:
        sheet.paste(im, (x, (H - im.height) // 2))
        x += im.width
    sheet.save(f"{out}/takeover.png")
    print(f"{out}/takeover.png")


if __name__ == "__main__":
    main()
