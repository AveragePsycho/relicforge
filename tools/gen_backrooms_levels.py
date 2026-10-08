"""Generates the deeper Backrooms levels' textures, models and blockstates (rf146): the Parkade (bare concrete,
painted decks, pillars with hazard feet and bay signs, the ramp slabs, sodium lamps, parked cars, stairwell
doors), the Boiler Rooms (brick, stained floors, wall pipes, valve wheels, railings, catwalk grates, caged
lamps, boilers, steam vents, steel stairs, boiler-room doors) and the Pool Rooms (white, mosaic, pool-blue,
grimy and dark-stripe tile, tile stairs, ceiling lights, changing-room doors).
Pure Python, no PIL, deterministic; shares gen_backrooms.py's helpers: python3 tools/gen_backrooms_levels.py"""
import os, sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_backrooms import png, h, shade, mix, tex, model, state, el, TEX, MODELS, STATES  # noqa: E402

rf = "relicforge:block/"
TURN = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}
FACINGS = ("north", "east", "south", "west")


# ---- the Parkade -----------------------------------------------------------------------------------------

CONCRETE = (150, 148, 142)


def concrete(kind):
    """Board-formed concrete: faint horizontal form lines, pits. 1 water-stained (dark streaks down it), 2 cracked."""
    def fn(x, y):
        k = 0.9 + 0.08 * h(x, y, 200) + 0.04 * h(x // 3, y, 201)
        if y in (5, 11):
            k *= 0.93
        if h(x, y, 202) > 0.95:
            k *= 0.8
        c = shade(CONCRETE, k)
        if kind == 1:
            run = 6 + 10 * h(x // 2, 0, 203)
            if h(x // 2, 1, 204) > 0.45 and y < run:
                c = mix(c, (88, 86, 76), 0.45 * (1 - y / run) + 0.1)
        if kind == 2:
            cx = 4 + int(3 * h(y // 2, 0, 205)) + y // 2
            if x == cx or (x == cx + 1 and h(x, y, 206) > 0.6):
                c = shade(c, 0.55)
        return c
    return fn


def deck(mark):
    """A deck's top: smoother concrete, tyre-darkened. Marks: a painted line along x or z, oil, an arrow, a crack."""
    def fn(x, y):
        k = 0.88 + 0.06 * h(x, y, 210) + 0.03 * h(x // 4, y // 4, 211)
        c = shade((136, 134, 128), k)
        if mark == 1 and 7 <= y <= 8 or mark == 2 and 7 <= x <= 8:
            return shade((214, 196, 92), 0.92 + 0.08 * h(x, y, 212)) if h(x, y, 213) > 0.08 else c
        if mark == 3:
            d = ((x - 8) ** 2 + (y - 9) ** 2 * 1.4) ** 0.5 + 2.5 * h(x // 2, y // 2, 214)
            if d < 6.5:
                return mix(c, (38, 36, 40), 0.75 if d < 4.5 else 0.45)
        if 4 <= mark <= 7:
            # An arrow pointing north (up the texture), turned for east, south and west.
            u, v = x, y
            for _ in range(mark - 4):
                u, v = v, 15 - u
            shaft = 7 <= u <= 8 and 6 <= v <= 13
            head = 2 <= v <= 6 and abs(u - 7.5) <= (v - 1.5)
            if shaft or head:
                return shade((222, 220, 210), 0.9 + 0.08 * h(x, y, 215))
        if mark == 8:
            cx = 3 + int(2 * h(y // 3, 1, 216)) + (y * 2) // 3
            if x == cx:
                return shade(c, 0.5)
        return c
    return fn


FONT = {  # 3x5 letters for the bay signs
    "A": ["010", "101", "111", "101", "101"], "B": ["110", "101", "110", "101", "110"],
    "C": ["011", "100", "100", "100", "011"], "D": ["110", "101", "101", "101", "110"],
    "E": ["111", "100", "110", "100", "111"], "F": ["111", "100", "110", "100", "100"],
    "G": ["011", "100", "101", "101", "011"], "H": ["101", "101", "111", "101", "101"]}
SIGNS = [(196, 60, 52), (52, 110, 180), (60, 150, 80), (210, 160, 40), (130, 70, 160), (40, 140, 150), (200, 100, 40), (90, 90, 96)]


def pillar(kind):
    """A pillar's face: pale concrete; 1 its foot striped yellow and black; 2+ a painted bay letter on a coloured band."""
    def fn(x, y):
        c = shade((170, 168, 160), 0.92 + 0.06 * h(x, y, 220))
        if x in (0, 15):
            c = shade(c, 0.9)  # the arris
        if kind == 1:
            return shade((222, 186, 44) if ((x + y) // 3) % 2 == 0 else (34, 32, 30), 0.92 + 0.06 * h(x, y, 221))
        if kind >= 2:
            n = kind - 2
            if 3 <= y <= 12:
                c = shade(SIGNS[n], 0.92 + 0.06 * h(x, y, 222))
                g = FONT["ABCDEFGH"[n]]
                gx, gy = (x - 5) // 2, (y - 3) // 2
                if 5 <= x <= 10 and 3 <= y <= 12 and 0 <= gx < 3 and 0 <= gy < 5 and g[gy][gx] == "1":
                    return (238, 236, 228, 255)
        return c
    return fn


def sodium_lens(on):
    def fn(x, y):
        if x in (0, 15) or y in (0, 15):
            return shade((60, 58, 54), 0.9)
        if on:
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            return shade((255, 178, 74), 1.0 - 0.03 * d + 0.03 * h(x, y, 230))
        return shade((92, 80, 62), 0.9 + 0.08 * h(x, y, 231))
    return fn


PAINTS = [(120, 34, 30), (44, 70, 110), (168, 162, 146), (52, 74, 52)]


def paint(c):
    def fn(x, y):
        k = 0.82 + 0.06 * h(x, y, 240)  # dull, dusty
        if h(x // 2, y // 2, 241) > 0.9:
            k *= 1.08
        return mix(shade(c, k), (150, 146, 136), 0.18)
    return fn


def car_glass(x, y):
    c = (40, 46, 52)
    if 5 <= x + y // 2 <= 7:
        c = mix(c, (150, 156, 160), 0.35)
    return shade(mix(c, (130, 128, 120), 0.2 * h(x, y, 242)), 1.0)


def car_front(x, y):
    """The nose (u 0..16 across the car, v 0..16 down its height): headlights at each corner, a grille between."""
    base = (58, 58, 60)
    if 9 <= y <= 13 and (1 <= x <= 3 or 12 <= x <= 14):
        return (208, 206, 186, 255)
    if 9 <= y <= 13 and 5 <= x <= 10:
        return shade(base, 0.6 if y % 2 else 1.1)
    return shade(base, 0.95 + 0.05 * h(x, y, 243))


def car_rear(x, y):
    base = (58, 58, 60)
    if 7 <= y <= 11 and (1 <= x <= 3 or 12 <= x <= 14):
        return (120, 26, 22, 255)
    if 9 <= y <= 12 and 6 <= x <= 9:
        return (200, 196, 170, 255)  # the number plate
    return shade(base, 0.95 + 0.05 * h(x, y, 244))


def tyre(x, y):
    return shade((26, 26, 28), 0.9 + 0.15 * h(x, y, 245))


def under(x, y):
    return shade((34, 33, 32), 0.9 + 0.1 * h(x, y, 246))


STEEL = (112, 118, 120)


def steel_door(base, rust):
    def fn(x, y):
        k = 0.92 + 0.05 * h(x, y // 4, 250) + 0.03 * h(x, y, 251)
        c = shade(base, k)
        if rust and h(x // 2, y // 2, 252) > 0.8:
            c = mix(c, (128, 66, 34), 0.5 + 0.3 * h(x, y, 253))
        return c
    return fn


def car_models():
    """A car two blocks wide and four long, nose to the north: built in car space (x 0..32, z 0..64) and cut into
    one model per block (w x 16 to w x 16 + 16, l x 16 on), each face's texture mapped across the whole part so
    paint, glass and lights run on across the cut."""
    B = "body"
    parts = [
        ((2, 3, 2), (30, 10, 62), {"north": "front", "south": "rear", "east": B, "west": B, "up": B, "down": "under"}),
        ((4, 10, 18), (28, 18, 46), {"north": "glass", "south": "glass", "east": "glass", "west": "glass"}),
        ((4, 18, 18), (28, 19, 46), {"up": B, "north": B, "south": B, "east": B, "west": B}),
        ((1, 0, 9), (5, 6, 17), {"north": "tyre", "south": "tyre", "east": "tyre", "west": "tyre", "down": "tyre"}),
        ((27, 0, 9), (31, 6, 17), {"north": "tyre", "south": "tyre", "east": "tyre", "west": "tyre", "down": "tyre"}),
        ((1, 0, 47), (5, 6, 55), {"north": "tyre", "south": "tyre", "east": "tyre", "west": "tyre", "down": "tyre"}),
        ((27, 0, 47), (31, 6, 55), {"north": "tyre", "south": "tyre", "east": "tyre", "west": "tyre", "down": "tyre"}),
        ((2, 3, 1), (30, 5, 2), {"north": "under", "east": "under", "west": "under", "up": "under"}),
        ((2, 3, 62), (30, 5, 63), {"south": "under", "east": "under", "west": "under", "up": "under"}),
    ]

    def uv(face, a, b, ca, cb):
        """The face's uv: the piece (ca..cb, clipped) within the whole element (a..b), scaled onto 0..16."""
        def s(v, lo, hi):
            return round(16 * (v - lo) / (hi - lo), 3) if hi > lo else 0
        x0, y0, z0 = a
        x1, y1, z1 = b
        if face == "north":
            return [s(x1 - cb[0] + x0, x0, x1), s(y1 - cb[1] + y0, y0, y1), s(x1 - ca[0] + x0, x0, x1), s(y1 - ca[1] + y0, y0, y1)]
        if face == "south":
            return [s(ca[0], x0, x1), s(y1 - cb[1] + y0, y0, y1), s(cb[0], x0, x1), s(y1 - ca[1] + y0, y0, y1)]
        if face == "east":
            return [s(z1 - cb[2] + z0, z0, z1), s(y1 - cb[1] + y0, y0, y1), s(z1 - ca[2] + z0, z0, z1), s(y1 - ca[1] + y0, y0, y1)]
        if face == "west":
            return [s(ca[2], z0, z1), s(y1 - cb[1] + y0, y0, y1), s(cb[2], z0, z1), s(y1 - ca[1] + y0, y0, y1)]
        if face == "up":
            return [s(ca[0], x0, x1), s(ca[2], z0, z1), s(cb[0], x0, x1), s(cb[2], z0, z1)]
        return [s(ca[0], x0, x1), s(z1 - cb[2] + z0, z0, z1), s(cb[0], x0, x1), s(z1 - ca[2] + z0, z0, z1)]

    # Body panels look the same everywhere, so they keep the default (block-space) uv; the faces with pictures
    # on them (the nose, the tail) are mapped across the car.
    mapped = {"front", "rear"}
    for w in range(2):
        for l in range(4):
            ox, oz = 16 * w, 16 * l
            els = []
            for a, b, faces in parts:
                ca = (max(a[0], ox), a[1], max(a[2], oz))
                cb = (min(b[0], ox + 16), b[1], min(b[2], oz + 16))
                if ca[0] >= cb[0] or ca[2] >= cb[2]:
                    continue
                out = {}
                for face, key in faces.items():
                    # Faces cut through by the block boundary are inside the car: leave them out.
                    if face == "west" and ca[0] != a[0] or face == "east" and cb[0] != b[0]:
                        continue
                    if face == "north" and ca[2] != a[2] or face == "south" and cb[2] != b[2]:
                        continue
                    f = {"texture": "#" + key}
                    if key in mapped:
                        f["uv"] = uv(face, a, b, ca, cb)
                    out[face] = f
                if out:
                    els.append({"from": [ca[0] - ox, ca[1], ca[2] - oz], "to": [cb[0] - ox, cb[1], cb[2] - oz], "faces": out})
            part = w + 2 * l
            model("parked_car_p%d" % part, {"parent": "minecraft:block/block", "elements": els,
                                            "textures": {"front": rf + "parked_car_front", "rear": rf + "parked_car_rear",
                                                         "glass": rf + "parked_car_glass", "tyre": rf + "parked_car_tyre",
                                                         "under": rf + "parked_car_under"}})
            for c in range(4):
                model("parked_car_p%d_c%d" % (part, c), {"parent": rf + "parked_car_p%d" % part, "textures": {
                    "body": rf + "parked_car_paint_%d" % c, "particle": rf + "parked_car_paint_%d" % c}})
    variants = {}
    for f in FACINGS:
        for p in range(8):
            for c in range(4):
                variants["colour=%d,facing=%s,part=%d" % (c, f, p)] = dict({"model": rf + "parked_car_p%d_c%d" % (p, c)}, **TURN[f])
    state("parked_car", {"variants": variants})


# ---- the Boiler Rooms ------------------------------------------------------------------------------------

BRICK = (128, 62, 46)


def brick(kind):
    """Old industrial brick, running bond; 1 sooty (blackened from the top), 2 damp (dark, a white bloom of salts)."""
    def fn(x, y):
        row = y // 4
        off = 4 if row % 2 else 0
        mortar = y % 4 == 3 or (x + off) % 8 == 7
        if mortar:
            c = shade((92, 86, 80), 0.9 + 0.1 * h(x, y, 260))
        else:
            n = h((x + off) // 8, row, 261)
            c = shade(mix(BRICK, (150, 80, 56), n * 0.5), 0.88 + 0.1 * h(x, y, 262))
        if kind == 1:
            c = mix(c, (30, 26, 24), max(0.0, 0.7 - y * 0.04) * (0.7 + 0.3 * h(x, y // 2, 263)))
        if kind == 2:
            c = shade(c, 0.78)
            if h(x, y, 264) > 0.86 and y > 8:
                c = mix(c, (220, 218, 206), 0.5)
        return c
    return fn


def boiler_floor(kind):
    def fn(x, y):
        c = shade((96, 92, 86), 0.88 + 0.08 * h(x, y, 270) + 0.04 * h(x // 4, y // 4, 271))
        if kind == 1:
            d = ((x - 6) ** 2 + (y - 9) ** 2) ** 0.5 + 3 * h(x // 2, y // 2, 272)
            if d < 7:
                c = mix(c, (52, 44, 36), 0.5)
        if kind == 2 and 3 <= x <= 12 and 3 <= y <= 12:
            if x in (3, 12) or y in (3, 12):
                return shade((70, 72, 74), 1.0)
            return (24, 22, 20, 255) if x % 2 else shade((84, 86, 88), 0.95)
        return c
    return fn


def pipe_metal(x, y):
    c = shade((96, 104, 98), 0.9 + 0.08 * h(x, y, 280))
    if y in (0, 1):
        c = shade(c, 1.15)  # the highlight along the top
    if h(x // 3, y // 2, 281) > 0.85:
        c = mix(c, (126, 70, 38), 0.6)
    return c


def bracket(x, y):
    return shade((60, 60, 62), 0.9 + 0.1 * h(x, y, 282))


def valve_red(x, y):
    return shade((168, 40, 32), 0.85 + 0.12 * h(x, y, 283))


def railing_yellow(x, y):
    c = shade((214, 176, 40), 0.88 + 0.1 * h(x, y, 284))
    if h(x // 2, y // 2, 285) > 0.88:
        c = mix(c, (110, 80, 50), 0.5)
    return c


def grate(x, y):
    """A bar grating: bars along one way, thinner ties across, everything else see-through."""
    if x % 4 == 0 or y % 8 == 0:
        return shade((86, 90, 92), 0.9 + 0.1 * h(x, y, 286))
    return (0, 0, 0, 0)


def grate_edge(x, y):
    return shade((76, 80, 82), 0.9 + 0.1 * h(x, y, 287))


def bulb(on):
    def fn(x, y):
        if on:
            return shade((255, 214, 130), 1.0 - 0.02 * abs(x - 7.5))
        return shade((150, 142, 120), 0.9 + 0.05 * h(x, y, 288))
    return fn


def boiler_shell(band):
    """Black-green riveted iron; the band carries a row of rivets round it."""
    def fn(x, y):
        c = shade((52, 58, 54), 0.85 + 0.1 * h(x, y // 2, 290))
        if band and 6 <= y <= 9:
            c = shade((70, 74, 70), 1.0)
            if y in (7, 8) and x % 4 == 1:
                return shade((120, 122, 116), 1.1 if y == 7 else 0.8)
        if h(x // 3, y // 3, 291) > 0.88:
            c = mix(c, (110, 60, 32), 0.45)
        return c
    return fn


def firebox(x, y):
    """The firebox door: a frame, and behind its bars the fire."""
    if 2 <= x <= 13 and 4 <= y <= 13:
        if x in (2, 13) or y in (4, 13):
            return shade((40, 40, 40), 1.0)
        if x % 3 == 0:
            return shade((30, 28, 26), 1.0)
        glow = 1.0 - (13 - y) * 0.05 + 0.1 * h(x, y, 292)
        return shade((255, 136 + int(60 * h(x, y, 293)), 40), min(1.0, glow))
    return boiler_shell(False)(x, y)


def vent_top(x, y):
    if x in (0, 15) or y in (0, 15):
        return shade((96, 92, 86), 0.9)
    if x in (1, 14) or y in (1, 14):
        return shade((80, 82, 84), 1.0)
    return (20, 20, 20, 255) if y % 2 else shade((92, 94, 96), 0.95 + 0.05 * h(x, y, 295))


def diamond_plate(x, y):
    c = shade(STEEL, 0.86 + 0.05 * h(x, y, 296))
    if (x + 2 * (y // 4)) % 4 == 1 and y % 4 in (1, 2):
        return shade(c, 1.2)
    return c


def steel_side(x, y):
    return shade(STEEL, 0.8 + 0.06 * h(x, y, 297))


# ---- the Pool Rooms --------------------------------------------------------------------------------------

def pool_tile(kind):
    """Small square glazed tiles in pale grout. 0 white, 1 mosaic, 2 pool blue, 3 grimy, 4 the dark blue stripe."""
    def fn(x, y):
        size = 2 if kind == 1 else 4
        grout = x % size == 0 or y % size == 0
        if kind == 1:
            n = h(x // 2, y // 2, 300)
            base = (206, 232, 238) if n < 0.45 else (156, 210, 222) if n < 0.8 else (236, 240, 238)
        elif kind == 2:
            base = (110, 190, 214)
        elif kind == 4:
            base = (36, 62, 120)
        else:
            base = (232, 236, 234)
        if grout:
            g = (196, 200, 196) if kind != 3 else (120, 118, 100)
            return shade(g, 0.95 + 0.05 * h(x, y, 301))
        c = shade(base, 0.96 + 0.04 * h(x // size, y // size, 302))
        if (x % size, y % size) == (1, 1):
            c = shade(c, 1.04)  # the glaze catching the light
        if kind == 3 and h(x // 3, y // 3, 303) > 0.75:
            c = mix(c, (170, 160, 120), 0.35)
        return c
    return fn


def pool_lens(on):
    def fn(x, y):
        if x in (0, 15) or y in (0, 15):
            return pool_tile(0)(x, y)
        if x in (1, 14) or y in (1, 14):
            return shade((200, 204, 206), 1.0)
        if on:
            return shade((250, 252, 255), 1.0 - 0.01 * max(abs(x - 7.5), abs(y - 7.5)))
        return shade((150, 156, 160), 0.92 + 0.05 * h(x, y, 305))
    return fn


# ---- shared ----------------------------------------------------------------------------------------------

def variant_block(name, textures, model_for=None):
    """A {@code variant} block: one cube_all model per texture; variant numbers past the last use the first."""
    variants = {}
    for i in range(10):
        n = i if i < len(textures) else 0
        variants["variant=%d" % i] = {"model": rf + "%s_%d" % (name, n)}
    for i, t in enumerate(textures):
        tex("%s_%d" % (name, i), t)
        m = model_for(i) if model_for else {"parent": "minecraft:block/cube_all", "textures": {"all": rf + "%s_%d" % (name, i)}}
        model("%s_%d" % (name, i), m)
    state(name, {"variants": variants})


def stairs(name, tx):
    model(name, {"parent": "minecraft:block/stairs", "textures": tx})
    model(name + "_inner", {"parent": "minecraft:block/inner_stairs", "textures": tx})
    model(name + "_outer", {"parent": "minecraft:block/outer_stairs", "textures": tx})
    base_y = {"east": 0, "south": 90, "west": 180, "north": 270}
    variants = {}
    for facing, y in base_y.items():
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                m = name + ("" if shape == "straight" else "_inner" if shape.startswith("inner") else "_outer")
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
    state(name, {"variants": variants})


def door(name, leaf, casing, glass, metal, lower_wall, upper_wall):
    """A level's door: the office door's shape, its own paint, and its wall's material behind and round it."""
    variants = {}
    for half, wall in (("lower", lower_wall), ("upper", upper_wall)):
        model("%s_%s" % (name, half), {"parent": rf + "office_door_%s_0" % half, "textures": {
            "particle": leaf, "leaf": leaf, "casing": casing, "glass": glass, "metal": metal, "back": wall, "edge": upper_wall}})
        for f in FACINGS:
            variants["facing=%s,half=%s" % (f, half)] = dict({"model": rf + "%s_%s" % (name, half)}, **TURN[f])
    state(name, {"variants": variants})


def lamp(name, model_on, model_off, facing=False):
    variants = {}
    for lit, m in (("true", model_on), ("false", model_off)):
        if facing:
            for f in ("north", "east", "south", "west", "up", "down"):
                variants["facing=%s,lit=%s" % (f, lit)] = dict({"model": rf + m}, **TURN.get(f, {}))
        else:
            variants["lit=%s" % lit] = {"model": rf + m}
    state(name, {"variants": variants})


def facing_state(name, m):
    state(name, {"variants": {"facing=%s" % f: dict({"model": rf + m}, **TURN[f]) for f in FACINGS}})


def main():
    for d in (TEX, MODELS, STATES):
        os.makedirs(d, exist_ok=True)

    # ---- the Parkade ----
    variant_block("backrooms_concrete", [concrete(k) for k in range(3)])
    tex("parkade_deck_side", concrete(0))
    variant_block("parkade_floor", [deck(m) for m in range(9)], lambda i: {
        "parent": "minecraft:block/cube_bottom_top", "textures": {
            "top": rf + "parkade_floor_%d" % i, "side": rf + "backrooms_concrete_0", "bottom": rf + "backrooms_concrete_0"}})
    variant_block("parkade_pillar", [pillar(k) for k in range(10)], lambda i: {
        "parent": "minecraft:block/cube_column", "textures": {
            "side": rf + "parkade_pillar_%d" % i, "end": rf + "backrooms_concrete_0"}})
    c0 = rf + "backrooms_concrete_0"
    slab_tx = {"bottom": c0, "top": c0, "side": c0}
    model("backrooms_concrete_slab", {"parent": "minecraft:block/slab", "textures": slab_tx})
    model("backrooms_concrete_slab_top", {"parent": "minecraft:block/slab_top", "textures": slab_tx})
    state("backrooms_concrete_slab", {"variants": {
        "type=bottom": {"model": rf + "backrooms_concrete_slab"},
        "type=top": {"model": rf + "backrooms_concrete_slab_top"},
        "type=double": {"model": rf + "backrooms_concrete_0"}}})

    # Sodium lamps: a squat housing hung three pixels under the concrete, its lens glowing orange.
    tex("sodium_lens_on", sodium_lens(True))
    tex("sodium_lens_off", sodium_lens(False))
    tex("sodium_housing", lambda x, y: shade((70, 68, 64), 0.9 + 0.08 * h(x, y, 232)))
    for on in ("on", "off"):
        model("sodium_lamp_" + on, {"parent": "minecraft:block/block", "textures": {
            "particle": c0, "c": c0, "lens": rf + "sodium_lens_" + on, "housing": rf + "sodium_housing"},
            "elements": [
                el([0, 0, 0], [16, 16, 16], {d: ("c", None, 1) for d in ("north", "south", "east", "west", "up", "down")}),
                el([3, -3, 5], [13, 0, 11], {"down": "lens", "north": "housing", "south": "housing", "east": "housing", "west": "housing"})]})
    lamp("sodium_lamp", "sodium_lamp_on", "sodium_lamp_off")

    for i, c in enumerate(PAINTS):
        tex("parked_car_paint_%d" % i, paint(c))
    tex("parked_car_glass", car_glass)
    tex("parked_car_front", car_front)
    tex("parked_car_rear", car_rear)
    tex("parked_car_tyre", tyre)
    tex("parked_car_under", under)
    car_models()

    tex("stairwell_door_leaf", steel_door((96, 104, 110), False))
    tex("stairwell_door_casing", steel_door((70, 74, 78), False))
    door("stairwell_door", rf + "stairwell_door_leaf", rf + "stairwell_door_casing", rf + "office_door_glass",
         rf + "office_chrome", c0, c0)

    # ---- the Boiler Rooms ----
    variant_block("boiler_brick", [brick(k) for k in range(3)])
    variant_block("boiler_floor", [boiler_floor(k) for k in range(3)])

    tex("pipe_metal", pipe_metal)
    tex("pipe_bracket", bracket)
    # Pipes facing north (their wall to the south): a big main and a smaller return under it, clamped to the wall.
    model("wall_pipes", {"parent": "minecraft:block/block", "textures": {
        "particle": rf + "pipe_metal", "pipe": rf + "pipe_metal", "bracket": rf + "pipe_bracket"},
        "elements": [
            el([0, 10, 10], [16, 15, 15], {"north": "pipe", "up": "pipe", "down": "pipe", "east": ("pipe", None, 1), "west": ("pipe", None, 1)}),
            el([0, 6, 12], [16, 9, 15], {"north": "pipe", "up": "pipe", "down": "pipe", "east": ("pipe", None, 1), "west": ("pipe", None, 1)}),
            el([6, 5, 15], [10, 16, 16], {"north": "bracket", "up": "bracket", "down": "bracket", "east": "bracket", "west": "bracket"}),
            el([6, 9, 9.5], [10, 15.5, 10], {"north": "bracket", "up": "bracket", "east": "bracket", "west": "bracket"})]})
    facing_state("wall_pipes", "wall_pipes")

    tex("valve_red", valve_red)
    rim = "valve"
    model("valve_wheel", {"parent": "minecraft:block/block", "textures": {
        "particle": rf + "valve_red", "valve": rf + "valve_red", "pipe": rf + "pipe_metal"},
        "elements": [
            el([6, 6, 11], [10, 10, 16], {"north": "pipe", "up": "pipe", "down": "pipe", "east": "pipe", "west": "pipe"}),
            el([3, 3, 10], [13, 4.5, 11], {d: rim for d in ("north", "south", "up", "down", "east", "west")}),
            el([3, 11.5, 10], [13, 13, 11], {d: rim for d in ("north", "south", "up", "down", "east", "west")}),
            el([3, 4.5, 10], [4.5, 11.5, 11], {d: rim for d in ("north", "south", "east", "west")}),
            el([11.5, 4.5, 10], [13, 11.5, 11], {d: rim for d in ("north", "south", "east", "west")}),
            el([7.5, 4.5, 10.2], [8.5, 11.5, 10.8], {"north": rim, "south": rim, "east": rim, "west": rim}),
            el([4.5, 7.5, 10.2], [11.5, 8.5, 10.8], {"north": rim, "south": rim, "up": rim, "down": rim})]})
    facing_state("valve_wheel", "valve_wheel")

    tex("railing_yellow", railing_yellow)
    r = "rail"
    model("backrooms_railing", {"parent": "minecraft:block/block", "textures": {
        "particle": rf + "railing_yellow", "rail": rf + "railing_yellow"},
        "elements": [
            el([7, 0, 0.5], [9, 23, 2], {d: r for d in ("north", "south", "east", "west", "up")}),
            el([0, 21, 0.5], [16, 23, 2], {"north": r, "south": r, "up": r, "down": r, "east": (r, None, 1), "west": (r, None, 1)}),
            el([0, 11, 0.75], [16, 12.5, 1.75], {"north": r, "south": r, "up": r, "down": r, "east": (r, None, 1), "west": (r, None, 1)}),
            el([0, 0, 0.5], [16, 1, 2], {"north": r, "south": r, "up": r, "east": (r, None, 1), "west": (r, None, 1)})]})
    facing_state("backrooms_railing", "backrooms_railing")

    tex("catwalk_grate", grate)
    tex("catwalk_grate_edge", grate_edge)
    model("catwalk_grate", {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": {
        "particle": rf + "catwalk_grate_edge", "grate": rf + "catwalk_grate", "edge": rf + "catwalk_grate_edge"},
        "elements": [el([0, 13, 0], [16, 16, 16], {
            "up": ("grate", None, 1), "down": "grate", "north": ("edge", [0, 0, 16, 3], 1), "south": ("edge", [0, 0, 16, 3], 1),
            "east": ("edge", [0, 0, 16, 3], 1), "west": ("edge", [0, 0, 16, 3], 1)})]})
    state("catwalk_grate", {"variants": {"": {"model": rf + "catwalk_grate"}}})

    tex("caged_bulb_on", bulb(True))
    tex("caged_bulb_off", bulb(False))
    for on in ("on", "off"):
        cage = [el([4.5, 3.5, 9], [5, 12.5, 15], {"north": "cage", "east": "cage", "west": "cage"}),
                el([11, 3.5, 9], [11.5, 12.5, 15], {"north": "cage", "east": "cage", "west": "cage"}),
                el([5, 3.5, 9], [11, 4, 15], {"north": "cage", "up": "cage", "down": "cage"}),
                el([5, 12, 9], [11, 12.5, 15], {"north": "cage", "up": "cage", "down": "cage"}),
                el([7.75, 4, 9], [8.25, 12, 9.5], {"north": "cage", "east": "cage", "west": "cage"})]
        model("caged_lamp_" + on, {"parent": "minecraft:block/block", "textures": {
            "particle": rf + "pipe_bracket", "base": rf + "pipe_bracket", "cage": rf + "pipe_bracket", "bulb": rf + "caged_bulb_" + on},
            "elements": [el([4, 3, 15], [12, 13, 16], {"north": "base", "up": "base", "down": "base", "east": "base", "west": "base"}),
                         el([6, 5.5, 10.5], [10, 10.5, 15], {"north": "bulb", "up": "bulb", "down": "bulb", "east": "bulb", "west": "bulb"})] + cage})
    lamp("caged_lamp", "caged_lamp_on", "caged_lamp_off", facing=True)

    tex("boiler_shell", boiler_shell(False))
    tex("boiler_band", boiler_shell(True))
    tex("boiler_firebox", firebox)
    model("boiler_shell", {"parent": "minecraft:block/cube_all", "textures": {"all": rf + "boiler_shell"}})
    model("boiler_band", {"parent": "minecraft:block/cube_all", "textures": {"all": rf + "boiler_band"}})
    model("boiler_firebox", {"parent": "minecraft:block/cube", "textures": {
        "particle": rf + "boiler_shell", "north": rf + "boiler_firebox", "south": rf + "boiler_shell", "east": rf + "boiler_shell",
        "west": rf + "boiler_shell", "up": rf + "boiler_shell", "down": rf + "boiler_shell"}})
    model("boiler_flue", {"parent": "minecraft:block/block", "textures": {"particle": rf + "pipe_metal", "p": rf + "boiler_shell"},
                          "elements": [el([3, 0, 3], [13, 16, 13], {"north": "p", "south": "p", "east": "p", "west": "p",
                                                                     "up": ("p", None, 1), "down": ("p", None, 1)})]})
    variants = {}
    for p, m in enumerate(("boiler_shell", "boiler_band", "boiler_firebox", "boiler_flue")):
        for f in FACINGS:
            variants["facing=%s,part=%d" % (f, p)] = dict({"model": rf + m}, **TURN[f])
    state("boiler", {"variants": variants})

    tex("steam_vent_top", vent_top)
    model("steam_vent", {"parent": "minecraft:block/cube_bottom_top", "textures": {
        "top": rf + "steam_vent_top", "side": rf + "boiler_floor_0", "bottom": rf + "boiler_floor_0"}})
    state("steam_vent", {"variants": {"": {"model": rf + "steam_vent"}}})

    tex("steel_plate", diamond_plate)
    tex("steel_side", steel_side)
    stairs("steel_stairs", {"bottom": rf + "steel_side", "top": rf + "steel_plate", "side": rf + "steel_side"})

    tex("boiler_door_leaf", steel_door((92, 70, 52), True))
    tex("boiler_door_casing", steel_door((60, 56, 52), True))
    door("boiler_door", rf + "boiler_door_leaf", rf + "boiler_door_casing", rf + "office_door_glass",
         rf + "pipe_bracket", rf + "boiler_brick_0", rf + "boiler_brick_0")

    # ---- the Pool Rooms ----
    variant_block("pool_tile", [pool_tile(k) for k in range(5)])
    t0 = rf + "pool_tile_0"
    stairs("pool_tile_stairs", {"bottom": t0, "top": t0, "side": t0})
    tex("pool_lens_on", pool_lens(True))
    tex("pool_lens_off", pool_lens(False))
    for on in ("on", "off"):
        model("pool_light_" + on, {"parent": "minecraft:block/cube_bottom_top", "textures": {
            "top": t0, "side": t0, "bottom": rf + "pool_lens_" + on}})
    lamp("pool_light", "pool_light_on", "pool_light_off")
    tex("pool_door_leaf", steel_door((226, 228, 222), False))
    tex("pool_door_casing", steel_door((186, 196, 200), False))
    door("pool_door", rf + "pool_door_leaf", rf + "pool_door_casing", rf + "office_door_glass",
         rf + "office_chrome", rf + "pool_tile_4", t0)


if __name__ == "__main__":
    main()
