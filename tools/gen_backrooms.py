"""Generates the Backrooms blocks' textures, models and blockstates (Level 0: carpet, damp and soaked;
ceiling tiles, stained, missing and vents; three wallpapers with baseboard and crown trims and their wear
(outlets, vents, water streaks, peeling); the ledge, fluorescent panels, office doors, stairs; and the
cubicle farm: partitions, desks, chairs, monitors).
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


# ---- wear (rf136) -----------------------------------------------------------------------------------

def carpet_damp(level):
    """Carpet a leak has soaked. Damp (1): darkened in blotches over about two thirds of the block, so a
    patch's edge breaks up instead of running along the block grid. Soaked (2): dark all over, a little green."""
    def fn(x, y):
        c = carpet(x, y)
        blot = 0.6 * h(x // 2, y // 2, 30) + 0.4 * h(x, y, 31)
        if level == 1:
            if blot < 0.36:
                return c
            k = 0.86 if blot < 0.5 else 0.74
            return (int(c[0] * k * 0.96), int(c[1] * k), int(c[2] * k * 1.02), 255)
        k = 0.56 + 0.08 * blot
        return (int(c[0] * k * 0.9), int(c[1] * k * 0.98), int(c[2] * k * 0.95), 255)
    return fn


STAIN = (150, 112, 56)


def mix(a, b, t):
    return tuple(int(round(a[i] * (1 - t) + b[i] * t)) for i in range(3)) + (255,)


def ceiling_stained(x, y):
    """A tile a leak has come through: a brown tide-mark ring round a paler wet centre."""
    c = ceiling(x, y)
    if x == 0 or y == 0:
        return c
    d = ((x - 8.5) ** 2 + (y - 7.5) ** 2) ** 0.5 + 1.6 * (h(x, y, 33) - 0.5)
    if 4.6 < d < 6.0:
        return mix(c, STAIN, 0.62)
    if d <= 4.6:
        return mix(c, STAIN, 0.22 + 0.08 * h(x, y, 34))
    if d < 6.8:
        return mix(c, STAIN, 0.12)
    return c


def ceiling_vent(x, y):
    """A return-air grille in the tile grid: a metal frame round rows of slots."""
    if x == 0 or y == 0:
        return shade(TILE, 0.72)
    if x in (1, 15) or y in (1, 15):
        return (168, 168, 160, 255)
    if x in (2, 14) or y in (2, 14):
        return (138, 138, 132, 255)
    return (52, 52, 50, 255) if y % 2 == 1 else (150, 150, 144, 255)


def ceiling_gap(x, y):
    """Where a tile has fallen out: the dark plenum, a duct and a pipe running through it."""
    if 5 <= y <= 10:
        k = 0.55 + 0.1 * (y == 5) - 0.12 * (y == 10)
        return shade((110, 110, 104), k * (0.95 + 0.05 * h(x, y, 35)))
    if x == 12 or x == 13:
        return shade((96, 70, 52), 0.6 if x == 13 else 0.75)
    return shade((26, 24, 22), 0.9 + 0.2 * h(x, y, 36))


def ceiling_gap_side(x, y):
    return shade((40, 37, 34), 0.9 + 0.15 * h(x, y, 37))


OUTLET = (232, 228, 212)


def decor_outlet(base):
    """A duplex outlet just above the baseboard."""
    def fn(x, y):
        if 6 <= x <= 9 and 3 <= y <= 10:
            if x in (6, 9) or y in (3, 10):
                return shade(OUTLET, 0.82)
            if x in (7, 8) and y in (5, 8):
                return (40, 38, 34, 255)
            return shade(OUTLET, 1.0)
        if 5 <= x <= 10 and 2 <= y <= 11 and (x in (5, 10) or y in (2, 11)):
            return shade(base(x, y), 0.86)  # its shadow on the paper
        return base(x, y)
    return fn


def decor_vent(base):
    """A wall vent under the ceiling: a louvred metal grille."""
    def fn(x, y):
        if 2 <= x <= 13 and 1 <= y <= 7:
            if x in (2, 13) or y in (1, 7):
                return (176, 174, 166, 255)
            return (58, 56, 52, 255) if y % 2 == 0 else (160, 158, 150, 255)
        if 1 <= x <= 14 and y == 8:
            return shade(base(x, y), 0.85)
        return base(x, y)
    return fn


def streak_amount(x, y, end):
    """How stained (0 to 1) a pixel of a water streak is. Drips run down from the ceiling at uneven lengths
    across two blocks (the end block carries on the longest), darkest at the top, fading as they run."""
    if h(x, 0, 38) < 0.4 and h(x - 1, 0, 38) < 0.55:
        return 0.0
    length = 10 + 20 * h(x, 1, 39) ** 1.5
    yy = y + (16 if end else 0)
    if yy >= length:
        return 0.0
    edge = 0.75 if h(x, 0, 38) < 0.4 else 1.0  # the thin side of a drip
    return edge * (0.62 * (1 - yy / length) + 0.12) * (0.85 + 0.15 * h(x, y, 41))


def decor_streak(base, end):
    def fn(x, y):
        a = streak_amount(x, y, end)
        c = base(x, y)
        return mix(c, (122, 96, 52), a) if a > 0 else c
    return fn


PLASTER = (206, 198, 172)


def decor_peel(base):
    """Paper coming away in a torn strip or two: bare plaster where it's gone, a pale curled lip along
    the tear's top edge, the paper's shadow under it."""
    def gone(x, y):
        # A tear running down from a ragged top edge, narrower further down.
        for strip, x0, w, top, length in ((0, 3, 4, 2, 9), (1, 10, 3, 6, 6)):
            if h(strip, 0, 42) < 0.35:
                continue
            ragged = int(2 * h(x, strip, 43))
            depth = y - (top + ragged)
            if 0 <= depth < length and x0 <= x < x0 + w - (depth * w) // (2 * length):
                return True
        return False
    def fn(x, y):
        if gone(x, y):
            return shade(PLASTER, 0.92 + 0.08 * h(x, y, 44))
        if gone(x, y + 1):
            return shade(mix(base(x, y), (240, 232, 200), 0.4), 1.05)  # the curled lip, catching the light
        if gone(x - 1, y) or gone(x + 1, y) or gone(x, y - 1):
            return shade(base(x, y), 0.84)
        return base(x, y)
    return fn


# ---- the cubicle farm (rf136) ---------------------------------------------------------------------

FABRIC = (138, 150, 172)
ALU = (184, 186, 188)
LAMINATE = (196, 184, 160)
PLASTIC = (206, 200, 182)
BLACK = (44, 44, 46)


def partition_side(x, y):
    """Cubicle fabric, a woven grey-blue. The upper texture's bottom half (rows 8 on) tops it with an aluminium rail."""
    k = 0.92 + 0.08 * h(x, y, 50)
    if (x + y) % 2 == 0:
        k *= 0.96
    return shade(FABRIC, k)


def partition_upper(x, y):
    if y in (8, 9):
        return shade(ALU, 1.08 if y == 8 else 0.9)
    return partition_side(x, y)


def partition_top(x, y):
    return shade(ALU, 0.95 + 0.08 * h(x, y, 51))


def laminate(x, y):
    return shade(LAMINATE, 0.94 + 0.06 * h(x, y, 52) + (0.03 if (y // 2) % 3 == 0 else 0))


def laminate_side(x, y):
    return shade(LAMINATE, 0.8 + 0.05 * h(x, y, 53))


def chair_fabric(x, y):
    return shade(BLACK, 0.95 + 0.25 * h(x, y, 54))


def chrome(x, y):
    return shade((150, 152, 156), 0.9 + 0.2 * h(x, y, 55))


def monitor_side(x, y):
    return shade(PLASTIC, 0.86 + 0.06 * h(x, y, 56) - (0.1 if y >= 14 else 0))


def monitor_front(on):
    """A CRT's face: beige bezel, rounded dark glass; on, a dim green glow with scanlines."""
    def fn(x, y):
        bezel = x <= 1 or x >= 14 or y <= 1 or y >= 11
        if y >= 12:
            if x in (11, 12) and y == 13:
                return (90, 200, 90, 255) if on else (70, 72, 68, 255)
            return shade(PLASTIC, 0.9)
        if bezel:
            return shade(PLASTIC, 1.0 if y > 0 else 1.06)
        corner = (x in (2, 13)) and (y in (2, 10))
        if corner:
            return shade(PLASTIC, 0.8)
        if on:
            k = 0.85 if y % 2 == 0 else 1.0
            g = 0.75 + 0.25 * h(x, y, 57)
            return (int(46 * k), int(120 * k * g), int(70 * k), 255)
        return shade((44, 50, 48), 0.9 + 0.15 * h(x, y, 58) + (0.25 if (x, y) in ((4, 3), (5, 3), (4, 4)) else 0))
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

    # ---- wear (rf136) ----
    tex("backrooms_carpet_damp", carpet_damp(1))
    tex("backrooms_carpet_soaked", carpet_damp(2))
    variants = {}
    for d, name in ((0, "backrooms_carpet"), (1, "backrooms_carpet_damp"), (2, "backrooms_carpet_soaked")):
        if d:
            model(name, {"parent": "minecraft:block/cube_all", "textures": {"all": rf + name}})
        variants["damp=%d" % d] = [{"model": rf + name, "y": r} for r in (0, 90, 180, 270)]
    state("backrooms_carpet", {"variants": variants})

    tex("backrooms_ceiling_stained", ceiling_stained)
    tex("backrooms_ceiling_vent", ceiling_vent)
    tex("backrooms_ceiling_gap", ceiling_gap)
    tex("backrooms_ceiling_gap_side", ceiling_gap_side)
    for name in ("backrooms_ceiling_stained", "backrooms_ceiling_vent"):
        model(name, {"parent": "minecraft:block/cube_bottom_top", "textures": {
            "top": rf + "backrooms_ceiling", "side": rf + "backrooms_ceiling", "bottom": rf + name}})
    # A tile gone: the block's underside steps up five pixels into a dark recess, a thin lip of tile round it.
    t = {"particle": rf + "backrooms_ceiling", "tile": rf + "backrooms_ceiling", "gap": rf + "backrooms_ceiling_gap",
         "inner": rf + "backrooms_ceiling_gap_side"}
    els = [{"from": [0, 5, 0], "to": [16, 16, 16], "faces": {
        "down": {"texture": "#gap"}, "up": {"texture": "#tile", "cullface": "up"},
        "north": {"texture": "#tile", "cullface": "north", "uv": [0, 0, 16, 11]},
        "south": {"texture": "#tile", "cullface": "south", "uv": [0, 0, 16, 11]},
        "east": {"texture": "#tile", "cullface": "east", "uv": [0, 0, 16, 11]},
        "west": {"texture": "#tile", "cullface": "west", "uv": [0, 0, 16, 11]}}}]
    lips = {"north": ([0, 0, 0], [16, 5, 1], "south"), "south": ([0, 0, 15], [16, 5, 16], "north"),
            "west": ([0, 0, 1], [1, 5, 15], "east"), "east": ([15, 0, 1], [16, 5, 15], "west")}
    for side, (a, b, inner) in lips.items():
        faces = {side: {"texture": "#tile", "cullface": side, "uv": [0, 11, 16, 16]},
                 inner: {"texture": "#inner", "uv": [0, 0, 16, 5]}, "down": {"texture": "#tile"}}
        els.append({"from": a, "to": b, "faces": faces})
    model("backrooms_ceiling_missing", {"parent": "minecraft:block/block", "textures": t, "elements": els})
    state("backrooms_ceiling", {"variants": {
        "tile=plain": {"model": rf + "backrooms_ceiling"},
        "tile=stained": [{"model": rf + "backrooms_ceiling_stained", "y": r} for r in (0, 90, 180, 270)],
        "tile=missing": {"model": rf + "backrooms_ceiling_missing"},
        "tile=vent": {"model": rf + "backrooms_ceiling_vent"}}})

    # Wallpaper wear, baked per pattern and trim; the decor on the model's north and south faces, turned for axis z.
    decor_fns = {"outlet": decor_outlet, "vent": decor_vent, "streak": lambda b: decor_streak(b, False),
                 "streak_end": lambda b: decor_streak(b, True), "peel": decor_peel}
    variants = {}
    for p in range(3):
        for trim, suffix in (("none", ""), ("base", "_base"), ("crown", "_crown")):
            plain = "backrooms_wallpaper_%d%s" % (p, suffix)
            base_fn = paper(p) if trim == "none" else trimmed(paper(p), trim == "base")
            for decor in ("none",) + tuple(decor_fns):
                if decor == "none":
                    m = plain
                else:
                    m = "%s_%s" % (plain, decor)
                    tex(m, decor_fns[decor](base_fn))
                    model(m, cube({"particle": rf + plain, "decor": rf + m, "side": rf + plain, "end": rf + "backrooms_wallpaper_%d" % p},
                                  {"north": "decor", "south": "decor", "east": "side", "west": "side", "up": "end", "down": "end"}))
                for axis in ("x", "z"):
                    v = {"model": rf + m}
                    if axis == "z" and decor != "none":
                        v["y"] = 90
                    variants["axis=%s,decor=%s,pattern=%d,trim=%s" % (axis, decor, p, trim)] = v
    state("backrooms_wallpaper", {"variants": variants})

    # ---- the cubicle farm (rf136) ----
    tex("cubicle_partition", partition_side)
    tex("cubicle_partition_top", partition_top)
    tex("cubicle_partition_upper", partition_upper)
    tex("office_desk_top", laminate)
    tex("office_desk_side", laminate_side)
    tex("office_chair", chair_fabric)
    tex("office_chrome", chrome)
    tex("office_monitor_side", monitor_side)
    tex("office_monitor_front", monitor_front(False))
    tex("office_monitor_front_on", monitor_front(True))

    pt = {"particle": rf + "cubicle_partition", "side": rf + "cubicle_partition", "top": rf + "cubicle_partition_top",
          "upper": rf + "cubicle_partition_upper"}
    def box(a, b, faces, tex_map):
        return {"from": a, "to": b, "faces": {d: dict({"texture": "#" + tex_map[d]}, **({"cullface": d} if c else {}))
                                               for d, c in faces.items()}}
    all6 = {"north": "side", "south": "side", "east": "side", "west": "side", "up": "top", "down": "top"}
    # A block and a half high: fabric to 16, then the upper texture's lower half (fabric under the rail) to 24.
    def partition(a, b, open_faces):
        lower = box([a[0], 0, a[2]], [b[0], 16, b[2]], dict(open_faces, down=True), all6)
        upper_faces = {d: {"texture": "#upper", "uv": [0, 8, 16, 16]} for d in open_faces if d != "up"}
        if "up" in open_faces:
            upper_faces["up"] = {"texture": "#top"}
        upper = {"from": [a[0], 16, a[2]], "to": [b[0], 24, b[2]], "faces": upper_faces}
        return [lower, upper]
    model("cubicle_partition_post", {"parent": "minecraft:block/block", "textures": pt,
                                     "elements": partition([6, 0, 6], [10, 0, 10], {"north": False, "south": False, "east": False, "west": False, "up": False})})
    model("cubicle_partition_side", {"parent": "minecraft:block/block", "textures": pt,
                                     "elements": partition([6, 0, 0], [10, 0, 6], {"north": True, "east": False, "west": False, "up": False})})
    state("cubicle_partition", {"multipart": [
        {"apply": {"model": rf + "cubicle_partition_post"}},
        {"when": {"north": "true"}, "apply": {"model": rf + "cubicle_partition_side"}},
        {"when": {"east": "true"}, "apply": {"model": rf + "cubicle_partition_side", "y": 90}},
        {"when": {"south": "true"}, "apply": {"model": rf + "cubicle_partition_side", "y": 180}},
        {"when": {"west": "true"}, "apply": {"model": rf + "cubicle_partition_side", "y": 270}}]})

    # Furniture models face north (their front: where you sit at the desk, the seat's front, the screen).
    facing_y = {"north": 0, "east": 90, "south": 180, "west": 270}
    dt = {"particle": rf + "office_desk_top", "top": rf + "office_desk_top", "side": rf + "office_desk_side"}
    dside = {"north": "side", "south": "side", "east": "side", "west": "side", "up": "top", "down": "side"}
    every = {"north": False, "south": False, "east": False, "west": False, "up": False, "down": False}
    model("office_desk", {"parent": "minecraft:block/block", "textures": dt, "elements": [
        box([0, 13, 0], [16, 15, 16], every, dside),
        box([0, 0, 1], [1.5, 13, 15], every, dside),
        box([14.5, 0, 1], [16, 13, 15], every, dside),
        box([1.5, 4, 13.5], [14.5, 13, 15], every, dside)]})
    ct = {"particle": rf + "office_chair", "seat": rf + "office_chair", "metal": rf + "office_chrome"}
    seat = {d: "seat" for d in every}
    metal = {d: "metal" for d in every}
    model("office_chair", {"parent": "minecraft:block/block", "textures": ct, "elements": [
        box([2, 0, 7], [14, 1, 9], every, metal),
        box([7, 0, 2], [9, 1, 14], every, metal),
        box([7, 1, 7], [9, 6, 9], every, metal),
        box([3, 6, 3], [13, 8.5, 13], every, seat),
        box([7, 8.5, 12], [9, 10, 13], every, metal),
        box([3, 10, 12], [13, 17, 14], every, seat)]})
    for lit in ("false", "true"):
        front = rf + ("office_monitor_front_on" if lit == "true" else "office_monitor_front")
        mt = {"particle": rf + "office_monitor_side", "front": front, "side": rf + "office_monitor_side"}
        mfaces = {"north": "front", "south": "side", "east": "side", "west": "side", "up": "side", "down": "side"}
        name = "office_monitor" + ("_on" if lit == "true" else "")
        model(name, {"parent": "minecraft:block/block", "textures": mt, "elements": [
            box([3, 0, 4], [13, 9, 12], every, mfaces),
            box([4.5, 1, 12], [11.5, 8, 15], every, {d: "side" for d in every}),
            box([5, 0, 6], [11, 0.5, 11], every, {d: "side" for d in every})]})
    for block, models in (("office_desk", {"false": "office_desk", "true": "office_desk"}),
                          ("office_chair", {"false": "office_chair", "true": "office_chair"}),
                          ("office_monitor", {"false": "office_monitor", "true": "office_monitor_on"})):
        variants = {}
        for facing, y in facing_y.items():
            for lit, m in models.items():
                v = {"model": rf + m}
                if y:
                    v["y"] = y
                variants["facing=%s,lit=%s" % (facing, lit)] = v
        state(block, {"variants": variants})


if __name__ == "__main__":
    main()
