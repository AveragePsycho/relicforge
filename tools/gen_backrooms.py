"""Generates the Backrooms blocks' textures, models and blockstates (Level 0: carpet, ceiling tiles,
three wallpapers with baseboard and crown trims, the ledge, fluorescent panels, office doors, stairs).
Pure Python, no PIL, deterministic: python3 tools/gen_backrooms.py"""
import json, os, struct, zlib

ROOT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge")
TEX = os.path.join(ROOT, "textures/block")
MODELS = os.path.join(ROOT, "models/block")
STATES = os.path.join(ROOT, "blockstates")


def png(path, px, w=16, h=16):
    raw = b"".join(b"\x00" + bytes(c for p in px[y * w:(y + 1) * w] for c in p) for y in range(h))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(data)


def h(x, y, s):
    n = (x * 374761393 + y * 668265263 + s * 2147483647) & 0xffffffff
    n = (n ^ (n >> 13)) * 1274126177 & 0xffffffff
    return (n ^ (n >> 16)) / 0xffffffff


def shade(c, k):
    return tuple(max(0, min(255, int(round(v * k)))) for v in c[:3]) + (255,)


def tex(name, fn):
    png(os.path.join(TEX, name + ".png"), [fn(x, y) for y in range(16) for x in range(16)])


CARPET = (152, 128, 74)
TILE = (214, 207, 184)
PAPERS = [(224, 203, 120), (216, 197, 124), (208, 190, 114)]
BOARD = (110, 90, 58)


def carpet(x, y):
    n = 0.86 + 0.18 * h(x, y, 1)
    # damp patches: darker blotches that tile cleanly
    d = h(x // 4, y // 4, 2)
    if d > 0.78:
        n *= 0.86
    return shade(CARPET, n)


def ceiling(x, y):
    if x == 0 or y == 0:
        return shade(TILE, 0.72)
    pit = h(x, y, 3) > 0.86
    return shade(TILE, (0.84 if pit else 1.0) * (0.97 + 0.04 * h(x, y, 4)))


def paper(p):
    base = PAPERS[p]
    def fn(x, y):
        if p == 0:  # stripes
            k = 1.0 if (x // 2) % 2 == 0 else 0.93
        elif p == 1:  # trellis
            a, b = (x + y) % 8, (x - y) % 8
            k = 0.88 if a == 0 or b == 0 else 1.0
            if (x % 8 == 4 and y % 8 == 4):
                k = 0.92
        else:  # stained
            k = 0.95 + 0.06 * h(x, y, 5)
            if h(x // 3, y // 5, 6) > 0.72:
                k *= 0.9
        return shade(base, k * (0.97 + 0.03 * h(x, y, 7 + p)))
    return fn


def trimmed(fn, bottom):
    def g(x, y):
        yy = 15 - y if bottom else y
        if yy <= 2:
            return shade(BOARD, 1.2 if yy == 2 else 0.95 + 0.05 * h(x, y, 8))
        return fn(x, y)
    return g


def ledge_side(x, y):
    if y <= 2:
        return carpet(x, y)
    return shade(TILE, 0.9 if y == 3 else 1.0)


def panel(on):
    def fn(x, y):
        if x == 0 or y == 0 or x == 15 or y == 15:
            return shade((178, 178, 170), 1.0)
        if x == 1 or y == 1 or x == 14 or y == 14:
            return shade((150, 150, 142), 1.0)
        prism = (x + y) % 3 == 0
        if on:
            return shade((252, 252, 242), 0.97 if prism else 1.0)
        return shade((122, 122, 116), 0.92 if prism else 1.0)
    return fn


DOOR = (176, 160, 128)
FRAME = (96, 84, 70)


def door(upper):
    def fn(x, y):
        if x <= 1 or x >= 14 or (upper and y <= 1):
            return shade(FRAME, 1.0 if x not in (1, 14) else 1.15)
        if upper and 4 <= y <= 9 and 5 <= x <= 10:
            return (58, 64, 70, 255) if (x + y) % 5 else (80, 88, 96, 255)
        if not upper and 2 <= y <= 3 and 10 <= x <= 12:
            return (60, 60, 58, 255)
        k = 0.96 + 0.04 * h(x, y, 9)
        if x in (2, 13):
            k *= 0.9
        return shade(DOOR, k)
    return fn


def model(name, data):
    with open(os.path.join(MODELS, name + ".json"), "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def state(name, data):
    with open(os.path.join(STATES, name + ".json"), "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def cube(textures, faces):
    """One full cube; faces maps direction -> texture key."""
    return {"parent": "minecraft:block/block", "textures": textures,
            "elements": [{"from": [0, 0, 0], "to": [16, 16, 16],
                          "faces": {d: {"texture": "#" + faces[d], "cullface": d} for d in faces}}]}


def main():
    for d in (TEX, MODELS, STATES):
        os.makedirs(d, exist_ok=True)
    tex("backrooms_carpet", carpet)
    tex("backrooms_ceiling", ceiling)
    tex("backrooms_ledge_side", ledge_side)
    tex("fluorescent_panel_on", panel(True))
    tex("fluorescent_panel_off", panel(False))
    tex("office_door_lower", door(False))
    tex("office_door_upper", door(True))
    for p in range(3):
        tex("backrooms_wallpaper_%d" % p, paper(p))
        tex("backrooms_wallpaper_%d_base" % p, trimmed(paper(p), True))
        tex("backrooms_wallpaper_%d_crown" % p, trimmed(paper(p), False))

    rf = "relicforge:block/"
    model("backrooms_carpet", {"parent": "minecraft:block/cube_all", "textures": {"all": rf + "backrooms_carpet"}})
    state("backrooms_carpet", {"variants": {"": [{"model": rf + "backrooms_carpet", "y": r} for r in (0, 90, 180, 270)]}})
    model("backrooms_ceiling", {"parent": "minecraft:block/cube_all", "textures": {"all": rf + "backrooms_ceiling"}})
    state("backrooms_ceiling", {"variants": {"": {"model": rf + "backrooms_ceiling"}}})
    model("backrooms_ledge", {"parent": "minecraft:block/cube_bottom_top", "textures": {
        "top": rf + "backrooms_carpet", "bottom": rf + "backrooms_ceiling", "side": rf + "backrooms_ledge_side"}})
    state("backrooms_ledge", {"variants": {"": {"model": rf + "backrooms_ledge"}}})

    variants = {}
    for p in range(3):
        for trim, suffix in (("none", ""), ("base", "_base"), ("crown", "_crown")):
            name = "backrooms_wallpaper_%d%s" % (p, suffix)
            model(name, {"parent": "minecraft:block/cube_column", "textures": {
                "side": rf + name, "end": rf + "backrooms_wallpaper_%d" % p}})
            variants["pattern=%d,trim=%s" % (p, trim)] = {"model": rf + name}
    state("backrooms_wallpaper", {"variants": variants})

    # Fluorescent panels: the panel on the model's north face, turned to the block's facing. A wall panel's
    # back shows through to the next room, so it wears that wall's wallpaper (pattern).
    turn = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    variants = {}
    for lit in ("true", "false"):
        on = "on" if lit == "true" else "off"
        face = rf + ("fluorescent_panel_on" if lit == "true" else "fluorescent_panel_off")
        mounts = {"ceiling": rf + "backrooms_ceiling"}
        for p in range(3):
            mounts["wall_%d" % p] = rf + "backrooms_wallpaper_%d" % p
        for mount, side in mounts.items():
            model("fluorescent_panel_%s_%s" % (on, mount), cube({"particle": side, "panel": face, "side": side},
                  {"north": "panel", "south": "side", "east": "side", "west": "side", "up": "side", "down": "side"}))
        for facing, rot in turn.items():
            for flick in ("true", "false"):
                for p in range(3):
                    mount = "ceiling" if facing in ("up", "down") else "wall_%d" % p
                    v = {"model": rf + "fluorescent_panel_%s_%s" % (on, mount)}
                    v.update(rot)
                    variants["facing=%s,flickers=%s,lit=%s,pattern=%d" % (facing, flick, lit, p)] = v
    state("fluorescent_panel", {"variants": variants})

    # Office doors: one-sided. The door on the model's north face; its back and edges are the wall's
    # wallpaper (the lower half's back has the baseboard). Flipped ones hang upside down (x 180, which
    # also turns the north face south, so they take the opposite facing's turn).
    opposite = {"north": "south", "east": "west", "south": "north", "west": "east"}
    variants = {}
    for half in ("lower", "upper"):
        door_tex = rf + "office_door_" + half
        for p in range(3):
            wall = rf + "backrooms_wallpaper_%d" % p
            back = wall + ("_base" if half == "lower" else "")
            name = "office_door_%s_%d" % (half, p)
            model(name, cube({"particle": door_tex, "door": door_tex, "back": back, "edge": wall},
                             {"north": "door", "south": "back", "east": "edge", "west": "edge", "up": "edge", "down": "edge"}))
            for facing in ("north", "east", "south", "west"):
                for exit_ in ("true", "false"):
                    for flipped in ("true", "false"):
                        v = {"model": rf + name}
                        rot = turn[opposite[facing]] if flipped == "true" else turn[facing]
                        if flipped == "true":
                            v["x"] = 180
                        v.update(rot)
                        variants["exit=%s,facing=%s,flipped=%s,half=%s,pattern=%d" % (exit_, facing, flipped, half, p)] = v
    state("office_door", {"variants": variants})

    # Stairs: carpet treads, ceiling-tile undersides, the vanilla layout of rotations.
    tx = {"bottom": rf + "backrooms_ceiling", "top": rf + "backrooms_carpet", "side": rf + "backrooms_ledge_side"}
    model("backrooms_stairs", {"parent": "minecraft:block/stairs", "textures": tx})
    model("backrooms_stairs_inner", {"parent": "minecraft:block/inner_stairs", "textures": tx})
    model("backrooms_stairs_outer", {"parent": "minecraft:block/outer_stairs", "textures": tx})
    base_y = {"east": 0, "south": 90, "west": 180, "north": 270}
    variants = {}
    for facing, y in base_y.items():
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                m = "backrooms_stairs" + ("" if shape == "straight" else "_inner" if shape.startswith("inner") else "_outer")
                r = y
                if half == "bottom" and shape.endswith("left"):
                    r -= 90
                if half == "top" and shape.endswith("right"):
                    r += 90
                v = {"model": rf + m}
                if half == "top":
                    v["x"] = 180
                if r % 360:
                    v["y"] = r % 360
                if half == "top" or r % 360:
                    v["uvlock"] = True
                variants["facing=%s,half=%s,shape=%s" % (facing, half, shape)] = v
    state("backrooms_stairs", {"variants": variants})


if __name__ == "__main__":
    main()
