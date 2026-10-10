#!/usr/bin/env python3
"""rf205: offline pictures of the Blight's block set v3, from the real models and textures (scene.py).

  python3 tools/blight_works_preview/works_render.py <out dir>
    -> blocks.png  every new block alone, and in the arrangements it is meant for
    -> work.png    a small Work built from them (a stand-in until the Hive plan places real ones, build step 2)
"""
import math
import os
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import scene as S  # noqa: E402

A = {"aspect": 0}
BG = (22, 20, 30)


def ground(sc, x0, x1, z0, z1, y=-1, block="minecraft:grass_block"):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            sc[(x, y, z)] = (block, {"snowy": "false"})


def pipe_at(sc, pos, links):
    sc[pos] = ("blight_pipe", {d: ("true" if d in links else "false") for d in ("north", "south", "east", "west", "up", "down")})


def pane(sc, pos, links):
    sc[pos] = ("blight_membrane", {d: ("true" if d in links else "false") for d in ("north", "south", "east", "west")})


def tile(sc, scale=56, label=""):
    return S.render(sc, None, S.Camera(yaw=225, scale=scale), bg=BG, margin=10), label


def singles():
    out = []
    for name, props in (("blight_plating", A), ("blight_chitin", {}), ("blight_glyph", A), ("blight_pillar", {"axis": "y"}),
                        ("blight_truss", A), ("blight_grille", A), ("blight_lens", A), ("blight_rotor", {"axis": "y", "_spin": 25}),
                        ("blight_comb", A), ("blight_strut", {"axis": "y"}), ("blight_gantry", {"half": "bottom"}),
                        ("blight_chitin_stairs", {"facing": "west", "half": "bottom", "shape": "straight"}),
                        ("blight_chitin_slab", {"type": "bottom"}),
                        ("blight_chitin_wall", {"up": "true", "north": "low", "south": "low", "east": "none", "west": "none"})):
        out.append(tile({(0, 0, 0): (name, props)}, 80, name[7:].replace("_", " ")))
    sc = {}
    pipe_at(sc, (0, 0, 0), {"east", "up", "south"})
    pipe_at(sc, (1, 0, 0), {"west"})
    pipe_at(sc, (0, 1, 0), {"down"})
    pipe_at(sc, (0, 0, 1), {"north"})
    out.append(tile(sc, 56, "pipe"))
    sc = {}
    for x in range(3):
        pane(sc, (x, 0, 0), {d for d, ok in (("west", x > 0), ("east", x < 2)) if ok})
        pane(sc, (x, 1, 0), {d for d, ok in (("west", x > 0), ("east", x < 2)) if ok})
    out.append(tile(sc, 48, "membrane"))
    return out


def arrangements():
    out = []
    sc = {}
    for x in range(4):
        for y in range(4):
            sc[(0, y, x)] = ("blight_plating", A)
    out.append(tile(sc, 44, "plating: connected panels, up to 3x3"))
    sc = {}
    for x in range(6):
        for y in range(3):
            sc[(0, y, x)] = ("blight_glyph", A)
    out.append(tile(sc, 40, "glyph wall (writing)"))
    sc = {}
    for x in range(4):
        for y in range(4):
            sc[(0, y, x)] = ("blight_chitin", {})
    out.append(tile(sc, 44, "chitin v3, quiet"))
    sc = {}
    # A frame: pillars, a truss beam, a gantry on struts.
    for y in range(4):
        sc[(0, y, 0)] = ("blight_pillar", {"axis": "y"})
        sc[(0, y, 3)] = ("blight_pillar", {"axis": "y"})
    for z in range(1, 3):
        sc[(0, 3, z)] = ("blight_truss", A)
        sc[(1, 1, z)] = ("blight_gantry", {"half": "top"})
        sc[(2, 0, z)] = ("blight_strut", {"axis": "y"}) if z == 1 else ("blight_strut", {"axis": "y"})
        sc[(1, 1, z + 0)] = ("blight_gantry", {"half": "top"})
    sc[(0, 4, 0)] = ("blight_lens", A)
    sc[(0, 4, 3)] = ("blight_lens", A)
    out.append(tile(sc, 44, "frame: pillar, truss, gantry"))
    return out


def sheet(tiles, cols, path, cell=None):
    cw = cell or max(t.width for t, _ in tiles)
    ch = max(t.height for t, _ in tiles)
    rows = (len(tiles) + cols - 1) // cols
    im = Image.new("RGB", (cw * cols, (ch + 22) * rows), BG)
    d = ImageDraw.Draw(im)
    for i, (t, label) in enumerate(tiles):
        x, y = (i % cols) * cw, (i // cols) * (ch + 22)
        t = t.copy()
        if t.width > cw:
            t = t.resize((cw, int(t.height * cw / t.width)), Image.LANCZOS)
        im.paste(t, (x + (cw - t.width) // 2, y + 18 + (ch - t.height) // 2))
        d.text((x + 8, y + 4), label, fill=(220, 220, 225))
    im.save(path)


# --- a small Work ------------------------------------------------------------------------------------------------------

def work():
    """A stand-in Work in the new blocks, square symmetry (order 4), stepping up in tiers: a plated terrace with chitin
    steps and conduits for spokes; a hall of framed plating between ribbed pillars, grilles low, a glyph band; a
    setback of membrane windows; a truss crown with a rotor and a lens spire; a gantry ring on struts; and four masts
    at the corners, grilles up their sides and lenses on top, fed by pipes from the hall."""
    sc = {}
    R = 14
    ground(sc, -R - 2, R + 2, -R - 2, R + 2)
    for x in range(-R - 2, R + 3):
        for z in range(-R - 2, R + 3):
            sc[(x, -2, z)] = ("minecraft:dirt", {})

    def cham(x, z, r, c):
        return max(abs(x), abs(z)) <= r and abs(x) + abs(z) <= 2 * r - c

    def ring(x, z, r, c):
        return cham(x, z, r, c) and not cham(x, z, r - 1, c)

    def put(x, y, z, name, props=None):
        sc[(x, y, z)] = (name, props if props is not None else A)

    # The terrace (y 0): plating, chitin under it, stairs stepping down all round.
    for x in range(-R, R + 1):
        for z in range(-R, R + 1):
            if cham(x, z, 11, 5):
                put(x, 0, z, "blight_plating")
                put(x, -1, z, "blight_chitin", {})
            elif cham(x, z, 12, 5):
                ax, az = abs(x), abs(z)
                facing = ("east" if x < 0 else "west") if ax > az else ("south" if z < 0 else "north")
                if ax == az or ax + az == 2 * 12 - 5:
                    put(x, 0, z, "blight_chitin_slab", {"type": "bottom"})
                else:
                    put(x, 0, z, "blight_chitin_stairs", {"facing": facing, "half": "bottom", "shape": "straight"})
                put(x, -1, z, "blight_chitin", {})
    for s_ in range(7, 12):
        for (x, z) in ((s_, 0), (-s_, 0), (0, s_), (0, -s_)):
            put(x, 0, z, "blight_conduit", {"lit": "true"})
    for (x, z) in ((8, 2), (8, -2), (-8, 2), (-8, -2), (2, 8), (-2, 8), (2, -8), (-2, -8), (9, 3), (-9, -3), (3, -9), (-3, 9)):
        put(x, 0, z, "blight_comb")
    # The hall (y 1 to 5), 11 across, chamfered.
    for y in range(1, 6):
        for x in range(-5, 6):
            for z in range(-5, 6):
                if not ring(x, z, 5, 3):
                    continue
                ax, az = abs(x), abs(z)
                corner = ax + az >= 7 and min(ax, az) >= 2
                face_mid = min(ax, az) == 0
                if corner and (ax + az == 7):
                    put(x, y, z, "blight_pillar", {"axis": "y"})
                elif y == 5:
                    put(x, y, z, "blight_glyph")
                elif face_mid and y <= 2:
                    put(x, y, z, "blight_grille")
                else:
                    put(x, y, z, "blight_plating")
    for x in range(-4, 5):
        for z in range(-4, 5):
            if cham(x, z, 5, 3):
                put(x, 6, z, "blight_plating")
    # The setback (y 7 to 10): 7 across, membrane windows three wide on each face between pillars.
    for y in range(7, 11):
        for x in range(-3, 4):
            for z in range(-3, 4):
                if not ring(x, z, 3, 1):
                    continue
                ax, az = abs(x), abs(z)
                if ax + az >= 5:
                    put(x, y, z, "blight_pillar", {"axis": "y"})
                elif y in (8, 9) and min(ax, az) <= 1:
                    pane(sc, (x, y, z), {"north", "south"} if ax == 3 else {"east", "west"})
                else:
                    put(x, y, z, "blight_plating")
    for x in range(-3, 4):
        for z in range(-3, 4):
            if cham(x, z, 3, 1):
                put(x, 11, z, "blight_plating")
    # The crown: a truss ring, a rotor at the middle, a pillar spire with a lens.
    for x in range(-2, 3):
        for z in range(-2, 3):
            if ring(x, z, 2, 1):
                put(x, 12, z, "blight_truss")
    put(0, 12, 0, "blight_rotor", {"axis": "y", "_spin": 22})
    for y in range(13, 16):
        put(0, y, 0, "blight_pillar", {"axis": "y"})
    put(0, 16, 0, "blight_lens")
    # The gantry ring at y 3 round the hall, on struts.
    for x in range(-8, 9):
        for z in range(-8, 9):
            if cham(x, z, 7, 5) and not cham(x, z, 5, 3):
                put(x, 3, z, "blight_gantry", {"half": "top"})
    for (x, z) in ((7, 2), (7, -2), (-7, 2), (-7, -2), (2, 7), (-2, 7), (2, -7), (-2, -7)):
        for y in range(1, 3):
            put(x, y, z, "blight_strut", {"axis": "y"})
            put(x, 3, z, "blight_strut", {"axis": "y"})
    # The masts on the diagonals, and pipes to them from the hall's corner pillars.
    for sx in (-1, 1):
        for sz in (-1, 1):
            px, pz = 7 * sx, 7 * sz
            for y in range(1, 13):
                put(px, y, pz, "blight_grille" if y % 4 == 2 else "blight_pillar", None if y % 4 == 2 else {"axis": "y"})
            put(px, 13, pz, "blight_lens")
            for y in (6, 10):
                put(px - sx, y, pz, "blight_strut", {"axis": "x"})
                put(px, y, pz - sz, "blight_strut", {"axis": "z"})
            path = [(5 * sx, 1, 4 * sz), (6 * sx, 1, 4 * sz), (6 * sx, 1, 5 * sz), (6 * sx, 1, 6 * sz), (6 * sx, 2, 6 * sz)]
            for p in path:
                sc[p] = ("blight_pipe", {})
    for p, (n, _) in list(sc.items()):
        if n != "blight_pipe":
            continue
        links = set()
        for d, (dx, dy, dz) in S.DIRS.items():
            q = sc.get((p[0] + dx, p[1] + dy, p[2] + dz))
            if q and (q[0] in ("blight_pipe", "blight_conduit") or (q[0].startswith("blight_") and q[0] in S.OPAQUE)):
                links.add(d)
        pipe_at(sc, p, links)
    return sc


def main(out_dir):
    os.makedirs(out_dir, exist_ok=True)
    sheet(singles(), 4, os.path.join(out_dir, "blocks.png"), cell=230)
    sheet(arrangements(), 4, os.path.join(out_dir, "blocks_in_use.png"), cell=300)
    S.render(work(), os.path.join(out_dir, "work.png"), S.Camera(yaw=225, pitch=30, scale=30), sky=((34, 38, 56), (16, 14, 22)))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "build/blight_works_preview")
