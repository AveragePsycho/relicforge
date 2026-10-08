"""Generates the deeper Backrooms levels' textures, models and blockstates (rf150): the Parkade (bare concrete,
painted decks, pillars with hazard feet and bay signs, the ramp slabs, sodium lamps, parked cars, stairwell
doors), the Boiler Rooms (brick, stained floors, wall pipes, valve wheels, railings, catwalk grates, caged
lamps, boilers, steam vents, steel stairs, boiler-room doors) and the Pool Rooms (white, mosaic, pool-blue,
grimy and dark-stripe tile, tile stairs, ceiling lights, changing-room doors).
rf156 adds the Mall, the Hotel, the School and the Library (only those: python3 tools/gen_backrooms_levels.py rf156).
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
        c = shade((78, 84, 78), 0.85 + 0.1 * h(x, y // 2, 290))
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
            g = (214, 218, 214) if kind != 3 else (150, 146, 124)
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


# ---- rf156: the Mall ----------------------------------------------------------------------------------------

def mall_tile(kind):
    """Big polished floor tiles (8 px) in thin grout. 0 cream, 1 charcoal (the checker), 2 grimy, 3 cracked,
    4 a shop's blue carpet, 5 a shop's wood strip floor."""
    def fn(x, y):
        if kind == 4:
            return shade((58, 74, 112), 0.86 + 0.14 * h(x, y, 400))
        if kind == 5:
            plank = y // 4
            c = shade((150, 108, 66), 0.86 + 0.1 * h((x + plank * 5) // 6, plank, 401) + 0.04 * h(x, y, 402))
            return shade(c, 0.8) if y % 4 == 3 or (x + plank * 5) % 12 == 0 else c
        base = (64, 62, 64) if kind == 1 else (226, 216, 196)
        if x % 8 == 0 or y % 8 == 0:
            return shade((170, 162, 146) if kind != 1 else (90, 88, 88), 0.95 + 0.05 * h(x, y, 403))
        c = shade(base, 0.95 + 0.04 * h(x // 8, y // 8, 404) + 0.02 * h(x, y, 405))
        if (x % 8 + y % 8) in (3, 4) and x % 8 < 4:
            c = shade(c, 1.06)  # the polish catching the skylight
        if kind == 2 and h(x // 2, y // 2, 406) > 0.6:
            c = mix(c, (120, 108, 86), 0.35)
        if kind == 3:
            cx = 2 + int(2 * h(y // 3, 2, 407)) + (y * 3) // 4
            if x == cx:
                c = shade(c, 0.55)
        return c
    return fn


SIGN_COLOURS = [(170, 46, 52), (40, 86, 160), (46, 130, 80), (200, 140, 30)]


def mall_wall(kind):
    """Painted plaster. 0 cream, 1 water-stained, 3 a grey mullion between shop windows; 4-7 a dead shop sign,
    a coloured fascia with pale block letters gone dark."""
    def fn(x, y):
        c = shade((222, 212, 188), 0.93 + 0.05 * h(x, y, 410) + 0.02 * h(x // 4, y // 4, 411))
        if kind == 1:
            run = 5 + 9 * h(x // 3, 0, 412)
            if h(x // 3, 1, 413) > 0.4 and y < run:
                c = mix(c, (150, 130, 90), 0.4 * (1 - y / run) + 0.12)
        if kind == 3:
            c = shade((120, 124, 128), 0.9 + 0.08 * h(x, y, 414))
            if x in (0, 15):
                c = shade(c, 0.8)
            if x in (7, 8):
                c = shade(c, 1.1)
        if kind >= 4:
            col = SIGN_COLOURS[kind - 4]
            if y in (0, 15):
                return shade((90, 92, 96), 0.95)
            c = shade(col, 0.82 + 0.1 * h(x, y, 415))
            if 5 <= y <= 10 and x % 4 != 3 and h(x // 4, kind, 416) > 0.25:
                c = shade((236, 230, 214), 0.75 + 0.15 * h(x, y, 417))  # unlit letters
        return c
    return fn


def storefront(poster):
    """A dark shop window in an aluminium frame, a streak of reflection across it; 1 a sun-faded poster behind."""
    def fn(x, y):
        if y in (0, 15) or x in (0, 15):
            return shade((150, 154, 158), 0.9 + 0.08 * h(x, y, 420))
        c = shade((28, 34, 40), 0.9 + 0.1 * h(x // 2, y // 2, 421))
        if poster and 4 <= x <= 11 and 3 <= y <= 12:
            p = (196, 160, 150) if y < 8 else (150, 170, 190)
            if 6 <= x <= 9 and 5 <= y <= 7:
                p = (220, 210, 180)
            c = mix(c, p, 0.5)
        if 10 <= x + y <= 12 or x + y == 20:
            c = mix(c, (190, 200, 210), 0.3)
        return c
    return fn


def shutter(x, y):
    """A roll-down grille: horizontal links with gaps you can see through."""
    if y % 4 == 3:
        return (0, 0, 0, 0)
    if y % 4 == 1 and x % 4 == 2:
        return (0, 0, 0, 0)
    c = shade((150, 154, 156), 0.85 + 0.1 * h(x, y, 425))
    return shade(c, 1.12) if y % 4 == 0 else c


def mall_lens(on):
    def fn(x, y):
        if x in (0, 15) or y in (0, 15):
            return mall_wall(0)(x, y)
        if x in (1, 14) or y in (1, 14):
            return shade((200, 200, 196), 1.0)
        if on:
            return shade((248, 250, 244), 0.97 + 0.03 * ((x // 2 + y // 2) % 2))
        return shade((150, 150, 146), 0.9 + 0.06 * h(x, y, 426))
    return fn


def soil(x, y):
    c = shade((112, 86, 60), 0.75 + 0.2 * h(x, y, 430))
    if h(x, y, 431) > 0.92:
        c = shade((150, 140, 120), 0.9)  # a dry crumb, a cigarette end
    return c


def planter_side(x, y):
    if y < 2:
        return shade((196, 190, 178), 0.95 + 0.05 * h(x, y, 432))
    c = shade((168, 104, 72), 0.88 + 0.08 * h(x, y // 2, 433))
    return shade(c, 0.85) if (y - 2) % 5 == 4 or x % 8 == 0 else c


def glass_pane(x, y):
    if x in (0, 15):
        return (200, 220, 222, 150)
    return (186, 214, 220, 70 if (x + y) % 9 else 120)


def chrome2(x, y):
    return shade((196, 200, 204), 0.85 + 0.15 * h(x, y, 434))


# ---- rf156: the Hotel ---------------------------------------------------------------------------------------

def hotel_carpet(kind):
    """Patterned hotel carpet: a deep red field, a gold diamond lattice with a medallion in each diamond.
    1 worn to the backing down the middle, 2 stained, 3 the ballroom's gold with red figures."""
    def fn(x, y):
        field, figure = ((176, 132, 54), (120, 30, 34)) if kind == 3 else ((126, 28, 34), (190, 150, 66))
        u, v = (x + y) % 16, (x - y) % 16
        c = shade(field, 0.86 + 0.12 * h(x, y, 440))
        if u in (0, 1) or v in (0, 1):
            c = shade(figure, 0.86 + 0.12 * h(x, y, 441))
        elif abs(x - 8) + abs(y - 8) <= 2 or abs(x) + abs(y) <= 2 or abs(x - 16) + abs(y) <= 2:
            c = shade(figure, 0.9)
        if kind == 1 and 4 <= x <= 11:
            c = mix(c, (170, 150, 120), 0.35 + 0.25 * h(x, y, 442) * (1 - abs(x - 7.5) / 4))
        if kind == 2:
            d = ((x - 9) ** 2 + (y - 6) ** 2) ** 0.5 + 2 * h(x // 2, y // 2, 443)
            if d < 6:
                c = shade(c, 0.6)
        return c
    return fn


def hotel_wall(kind):
    """0 damask: burgundy paper with a darker repeating flourish; 1 the dark wood wainscot (a raised panel and a
    rail); 2 damask water-stained; 3 the crown: cream plaster, the moulding stepping out along the top."""
    def fn(x, y):
        if kind == 1:
            c = shade((86, 52, 32), 0.86 + 0.1 * h(x, y // 4, 450))
            if y < 2:
                return shade(c, 1.2)  # the dado rail
            if x in (2, 13) and 4 <= y <= 13 or y in (4, 13) and 2 <= x <= 13:
                return shade(c, 0.7 if x == 13 or y == 13 else 1.15)
            return c
        if kind == 3:
            c = shade((226, 214, 186), 0.94 + 0.04 * h(x, y, 451))
            if y < 6:
                return shade(c, (0.8, 1.05, 0.9, 1.05, 0.85, 0.75)[y])
            return c if y < 15 else shade(c, 0.85)
        # A lozenge in each 8 x 16 repeat, the next row's half a repeat over, a gold bud at its heart.
        c = shade((150, 44, 52), 0.9 + 0.06 * h(x, y, 452))
        for ox, oy in ((3.5, 7.5), (-0.5, -0.5), (7.5, -0.5), (-0.5, 15.5), (7.5, 15.5)):
            d = abs((x % 8) - ox) / 3.6 + abs(y - oy) / 7.2
            if 0.72 <= d <= 1.0:
                c = shade((118, 32, 42), 0.95)
            elif d < 0.18:
                c = shade((180, 142, 80), 0.85)
        if kind == 2:
            run = 4 + 10 * h(x // 3, 0, 453)
            if h(x // 3, 1, 454) > 0.4 and y < run:
                c = mix(c, (70, 52, 40), 0.45 * (1 - y / run) + 0.15)
        return c
    return fn


def hotel_ceiling(rose):
    def fn(x, y):
        c = shade((232, 224, 204), 0.94 + 0.04 * h(x, y, 456))
        if rose:
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if abs(d - 6) < 0.8 or abs(d - 3.5) < 0.6:
                c = shade(c, 0.82)
            elif d < 1.5:
                c = shade(c, 0.9)
        return c
    return fn


def brass(x, y):
    c = shade((182, 144, 64), 0.8 + 0.18 * h(x, y, 460))
    return shade(c, 1.15) if y % 5 == 0 else c


def shade_cloth(on):
    def fn(x, y):
        return shade((250, 226, 170), 0.95 + 0.05 * h(x, y, 461)) if on else shade((196, 182, 150), 0.85 + 0.08 * h(x, y, 461))
    return fn


def crystal(on):
    def fn(x, y):
        if on:
            return (255, 250, 232, 255) if (x + y) % 3 else (230, 236, 255, 255)
        return shade((170, 176, 186), 0.85 + 0.15 * h(x, y, 462))
    return fn


def wood_leaf(base, panels=True, plate=False):
    def fn(x, y):
        c = shade(base, 0.86 + 0.08 * h(x, y // 5, 463) + 0.04 * h(x, y, 464))
        if panels and (x in (3, 12) and 2 <= y <= 13 or y in (2, 13) and 3 <= x <= 12):
            c = shade(c, 0.75 if x == 12 or y == 13 else 1.12)
        if plate and 6 <= x <= 9 and 4 <= y <= 5:
            return brass(x, y)
        return c
    return fn


def lift_leaf(x, y):
    c = shade((176, 150, 96), 0.86 + 0.1 * h(x, y // 6, 466))
    if x in (7, 8):
        return shade((40, 34, 26), 1.0) if x == 8 else shade(c, 0.7)  # the seam
    return c


# ---- rf156: the School --------------------------------------------------------------------------------------

def linoleum(kind):
    """Vinyl tiles: 0 cream with grey fleck, 1 green fleck, 2 scuffed with black heel marks, 3 the dark border."""
    def fn(x, y):
        base = {0: (214, 206, 182), 1: (150, 176, 140), 2: (206, 198, 174), 3: (92, 96, 88)}[kind]
        c = shade(base, 0.95 + 0.04 * h(x // 8, y // 8, 470))
        if h(x, y, 471) > 0.88:
            c = shade(c, 0.78)
        if x % 8 == 0 or y % 8 == 0:
            c = shade(c, 0.9)
        if kind == 2 and abs((x * 2 + y) % 13 - 6) < 1 and h(x // 3, y // 3, 472) > 0.5:
            c = shade((40, 40, 40), 1.0)
        return c
    return fn


def school_wall(kind):
    """Painted concrete block (8 x 4 with stack-free running bond); 1 the green dado, 2 stained cream."""
    def fn(x, y):
        row = y // 4
        joint = y % 4 == 3 or (x + (4 if row % 2 else 0)) % 8 == 7
        base = (110, 146, 112) if kind == 1 else (226, 220, 196)
        c = shade(base, 0.93 + 0.04 * h(x, y, 475))
        if joint:
            c = shade(c, 0.88)
        if kind == 2 and h(x // 4, y // 4, 476) > 0.55:
            c = mix(c, (176, 160, 116), 0.35)
        return c
    return fn


LOCKER_COLOURS = [(60, 90, 150), (156, 50, 46), (64, 120, 80), (128, 132, 136)]


def locker_front(col):
    def fn(x, y):
        c = shade(col, 0.88 + 0.08 * h(x, y // 3, 480))
        if x in (0, 15) or y in (0, 15):
            return shade(c, 0.7)
        if 3 <= x <= 12 and y in (2, 4, 6):
            return shade((20, 20, 24), 1.0)  # vents
        if x in (11, 12) and 8 <= y <= 11:
            return shade((180, 184, 188), 1.0)  # the latch
        if h(x // 2, y // 2, 481) > 0.92:
            c = shade(c, 0.8)  # a dent
        return c
    return fn


def locker_side(col):
    def fn(x, y):
        return shade(col, 0.8 + 0.06 * h(x, y // 4, 482))
    return fn


def chalkboard(written):
    def fn(x, y):
        if x in (0, 15):
            return shade((150, 112, 70), 0.9 + 0.08 * h(x, y, 485))
        c = shade((44, 70, 56), 0.9 + 0.08 * h(x, y, 486))
        if written and 2 <= x <= 13 and y % 4 == 1 and h(x // 2 + y, y, 487) > 0.35:
            c = mix(c, (220, 226, 220), 0.6)
        if h(x, y, 488) > 0.9:
            c = mix(c, (150, 160, 150), 0.2)  # old dust
        return c
    return fn


def gym_floor(line):
    def fn(x, y):
        strip = x // 2
        c = shade((206, 162, 104), 0.88 + 0.08 * h(strip, (y + strip * 5) // 8, 490) + 0.04 * h(x, y, 491))
        if x % 2 == 1 and h(strip, y, 492) > 0.8:
            c = shade(c, 0.9)
        if line and 7 <= y <= 8:
            c = shade((176, 46, 40), 0.95)
        return c
    return fn


def lino_tread(x, y):
    if y < 2:
        return shade((120, 124, 126), 1.0 if y == 0 else 0.85)  # the metal nosing
    return linoleum(0)(x, y)


# ---- rf156: the Library -------------------------------------------------------------------------------------

BOOKS = [(120, 36, 32), (40, 62, 96), (52, 84, 52), (130, 98, 46), (80, 40, 70), (150, 130, 96), (40, 40, 40), (96, 52, 32)]


def bookshelf(kind):
    """Two shelves of spines between oak boards. 0 full, 1 gaps, 2 dusty and cobwebbed, 3 empty."""
    def fn(x, y):
        if y in (0, 7, 8, 15) or x in (0, 15):
            return shade((112, 78, 44), 0.86 + 0.1 * h(x, y, 495))
        shelf = 0 if y < 8 else 1
        if kind == 3:
            return shade((44, 30, 20), 0.9 + 0.1 * h(x, y, 496))
        book = (x + shelf * 3) // 2
        gap = kind == 1 and h(book, shelf, 497) > 0.6
        if gap:
            return shade((40, 28, 18), 0.95)
        top = (1 if shelf == 0 else 9) + int(2 * h(book, shelf, 498))
        if y < top:
            return shade((40, 28, 18), 0.95)
        c = shade(BOOKS[int(8 * h(book, shelf, 499)) % 8], 0.85 + 0.1 * h(x, y, 500))
        if (x + shelf * 3) % 2 == 1:
            c = shade(c, 0.85)
        if y == top + 1 and h(book, shelf, 501) > 0.5:
            c = shade((200, 170, 90), 0.9)  # gilt lettering
        if kind == 2:
            c = mix(c, (170, 166, 156), 0.35 + 0.2 * h(x, y, 502))
            if (x + y) % 7 == 0 and h(x, y, 503) > 0.6:
                c = (214, 214, 210, 255)  # cobweb
        return c
    return fn


def oak_end(x, y):
    return shade((128, 90, 52), 0.86 + 0.08 * h(x, y // 4, 504))


def parquet(kind):
    """0 herringbone oak, 1 worn grey down the middle, 2 a red rug with a gold border."""
    def fn(x, y):
        if kind == 2:
            c = shade((128, 34, 36), 0.86 + 0.1 * h(x, y, 505))
            if (x + y) % 8 == 0 or (x - y) % 8 == 0:
                c = shade((150, 110, 60), 0.9)
            return c
        block = ((x // 4) + (y // 4)) % 2
        along = x % 4 if block else y % 4
        c = shade((150, 104, 60), 0.84 + 0.1 * h(x // 4, y // 4, 506) + 0.04 * h(x, y, 507))
        if along == 0:
            c = shade(c, 0.8)
        if kind == 1:
            c = mix(c, (150, 140, 124), 0.35 * h(x // 2, y // 2, 508) + 0.15)
        return c
    return fn


def panelling(dark, coffer=False):
    def fn(x, y):
        base = (78, 50, 30) if dark or coffer else (132, 92, 54)
        c = shade(base, 0.86 + 0.08 * h(x, y // 4, 510) + 0.03 * h(x, y, 511))
        if coffer:
            if x < 2 or y < 2 or x > 13 or y > 13:
                return shade(c, 1.2 if x < 2 or y < 2 else 0.95)
            return shade(c, 0.7 if x < 4 or y < 4 else 0.82)
        if x in (1, 14) and 1 <= y <= 14 or y in (1, 14) and 1 <= x <= 14:
            return shade(c, 0.72 if x == 14 or y == 14 else 1.15)
        return c
    return fn


def green_glass(on):
    def fn(x, y):
        if on:
            return shade((70, 160, 96), 1.0 + 0.1 * (y < 4))
        return shade((40, 92, 56), 0.9 + 0.08 * h(x, y, 515))
    return fn


def warm_bulb(on):
    def fn(x, y):
        return shade((255, 220, 150), 1.0) if on else shade((140, 130, 110), 0.9 + 0.05 * h(x, y, 516))
    return fn


def rf156_assets():
    cut = {"render_type": "minecraft:cutout"}

    # ---- the Mall ----
    variant_block("mall_tile", [mall_tile(k) for k in range(6)])
    variant_block("mall_wall", [mall_wall(k) for k in (0, 1, 0, 3, 4, 5, 6, 7)])
    variant_block("storefront", [storefront(p) for p in (False, True)])
    tex("shop_shutter", shutter)
    model("shop_shutter", dict({"parent": "minecraft:block/cube_all", "textures": {"all": rf + "shop_shutter"}}, **cut))
    state("shop_shutter", {"variants": {"": {"model": rf + "shop_shutter"}}})
    m0 = rf + "mall_wall_0"
    for on in ("on", "off"):
        tex("mall_lens_" + on, mall_lens(on == "on"))
        model("mall_light_" + on, {"parent": "minecraft:block/cube_bottom_top", "textures": {
            "top": m0, "side": m0, "bottom": rf + "mall_lens_" + on}})
    lamp("mall_light", "mall_light_on", "mall_light_off")
    tex("mall_soil", soil)
    tex("mall_planter_side", planter_side)
    model("mall_planter", {"parent": "minecraft:block/cube_bottom_top", "textures": {
        "top": rf + "mall_soil", "side": rf + "mall_planter_side", "bottom": rf + "mall_tile_0"}})
    state("mall_planter", {"variants": {"": {"model": rf + "mall_planter"}}})
    tex("glass_pane", glass_pane)
    tex("mall_chrome", chrome2)
    g, c = "glass", "chrome"
    model("glass_railing", {"parent": "minecraft:block/block", "render_type": "minecraft:translucent", "textures": {
        "particle": rf + "mall_chrome", g: rf + "glass_pane", c: rf + "mall_chrome"},
        "elements": [
            el([0, 1, 0.75], [16, 15, 1.25], {"north": g, "south": g, "east": (g, [0, 0, 1, 14]), "west": (g, [0, 0, 1, 14])}),
            el([0, 15, 0.25], [16, 16.5, 1.75], {"north": c, "south": c, "up": c, "down": c, "east": (c, None, 1), "west": (c, None, 1)}),
            el([0, 0, 0.25], [16, 1, 1.75], {"north": c, "south": c, "up": c, "east": (c, None, 1), "west": (c, None, 1)})]})
    facing_state("glass_railing", "glass_railing")

    # ---- the Hotel ----
    variant_block("hotel_carpet", [hotel_carpet(k) for k in range(4)])
    variant_block("hotel_wall", [hotel_wall(k) for k in range(4)])
    variant_block("hotel_ceiling", [hotel_ceiling(r) for r in (False, True)])
    tex("hotel_brass", brass)
    for on in ("on", "off"):
        tex("hotel_shade_" + on, shade_cloth(on == "on"))
        tex("hotel_crystal_" + on, crystal(on == "on"))
        b, sh = "brass", "shade"
        # A sconce facing north (its wall to the south): a backplate, an arm, a little pleated shade.
        model("hotel_sconce_" + on, {"parent": "minecraft:block/block", "textures": {
            "particle": rf + "hotel_brass", b: rf + "hotel_brass", sh: rf + "hotel_shade_" + on},
            "elements": [
                el([6, 4, 15], [10, 10, 16], {"north": b, "up": b, "down": b, "east": b, "west": b}),
                el([7.5, 6, 11], [8.5, 7, 15], {"north": b, "up": b, "down": b, "east": b, "west": b}),
                el([7, 7, 11], [9, 9, 13], {"north": b, "up": b, "east": b, "west": b}),
                el([5.5, 9, 9.5], [10.5, 13, 14.5], {"north": sh, "south": sh, "east": sh, "west": sh, "down": sh, "up": sh})]})
        cr = "crystal"
        hang = [el([7.5, -5, 7.5], [8.5, 0, 8.5], {"north": b, "south": b, "east": b, "west": b}),
                el([3, -9, 3], [13, -8, 13], {"north": b, "south": b, "east": b, "west": b, "up": b, "down": b}),
                el([6, -11, 6], [10, -5, 10], {"north": cr, "south": cr, "east": cr, "west": cr, "down": cr})]
        for dx, dz in ((3, 3), (12, 3), (3, 12), (12, 12), (7.5, 2.5), (7.5, 12.5), (2.5, 7.5), (12.5, 7.5)):
            hang.append(el([dx, -8, dz], [dx + 1, -6.5, dz + 1], {"north": sh, "south": sh, "east": sh, "west": sh, "up": sh}))
            hang.append(el([dx, -12, dz], [dx + 1, -9, dz + 1], {"north": cr, "south": cr, "east": cr, "west": cr, "down": cr}))
        hc = rf + "hotel_ceiling_1"
        model("chandelier_" + on, {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": {
            "particle": hc, "c": hc, b: rf + "hotel_brass", sh: rf + "hotel_shade_" + on, cr: rf + "hotel_crystal_" + on},
            "elements": [el([0, 0, 0], [16, 16, 16], {d: ("c", None, 1) for d in ("north", "south", "east", "west", "up", "down")})] + hang})
    lamp("hotel_sconce", "hotel_sconce_on", "hotel_sconce_off", facing=True)
    lamp("chandelier", "chandelier_on", "chandelier_off")
    stairs("hotel_stairs", {"bottom": rf + "hotel_wall_1", "top": rf + "hotel_carpet_0", "side": rf + "hotel_wall_1"})
    tex("hotel_door_leaf", wood_leaf((96, 58, 34), plate=True))
    tex("hotel_door_casing", wood_leaf((70, 42, 26), panels=False))
    door("hotel_door", rf + "hotel_door_leaf", rf + "hotel_door_casing", rf + "hotel_door_leaf",
         rf + "hotel_brass", rf + "hotel_wall_1", rf + "hotel_wall_0")
    tex("elevator_door_leaf", lift_leaf)
    door("elevator_door", rf + "elevator_door_leaf", rf + "hotel_brass", rf + "elevator_door_leaf",
         rf + "hotel_brass", rf + "hotel_wall_1", rf + "hotel_wall_0")

    # ---- the School ----
    variant_block("linoleum", [linoleum(k) for k in range(4)])
    variant_block("school_wall", [school_wall(k) for k in range(3)])
    variants = {}
    for i, col in enumerate(LOCKER_COLOURS):
        tex("locker_front_%d" % i, locker_front(col))
        tex("locker_side_%d" % i, locker_side(col))
        sd = rf + "locker_side_%d" % i
        model("locker_%d" % i, {"parent": "minecraft:block/cube", "textures": {
            "particle": sd, "north": rf + "locker_front_%d" % i, "south": sd, "east": sd, "west": sd, "up": sd, "down": sd}})
    for f in FACINGS:
        for v in range(10):
            variants["facing=%s,variant=%d" % (f, v)] = dict({"model": rf + "locker_%d" % (v % 4)}, **TURN[f])
    state("locker", {"variants": variants})
    variants = {}
    w0 = rf + "school_wall_0"
    for i in range(2):
        tex("chalkboard_%d" % i, chalkboard(i == 1))
        model("chalkboard_%d" % i, {"parent": "minecraft:block/cube", "textures": {
            "particle": w0, "north": rf + "chalkboard_%d" % i, "south": w0, "east": w0, "west": w0, "up": w0, "down": w0}})
    for f in FACINGS:
        for v in range(10):
            variants["facing=%s,variant=%d" % (f, v)] = dict({"model": rf + "chalkboard_%d" % (v % 2)}, **TURN[f])
    state("chalkboard", {"variants": variants})
    variant_block("gym_floor", [gym_floor(l) for l in (False, True)])
    tex("school_stair_tread", lino_tread)
    stairs("school_stairs", {"bottom": rf + "linoleum_3", "top": rf + "school_stair_tread", "side": rf + "linoleum_3"})
    tex("school_door_leaf", wood_leaf((176, 132, 80), panels=False))
    tex("school_door_casing", lambda x, y: shade((84, 110, 90), 0.88 + 0.08 * h(x, y, 520)))
    door("school_door", rf + "school_door_leaf", rf + "school_door_casing", rf + "office_door_glass",
         rf + "office_chrome", w0, w0)

    # ---- the Library ----
    tex("library_oak_end", oak_end)
    variant_block("library_bookshelf", [bookshelf(k) for k in range(4)], lambda i: {
        "parent": "minecraft:block/cube_column", "textures": {"side": rf + "library_bookshelf_%d" % i, "end": rf + "library_oak_end"}})
    variant_block("library_floor", [parquet(k) for k in range(3)])
    variant_block("library_wall", [panelling(False), panelling(True), panelling(True, True)])
    for on in ("on", "off"):
        tex("reading_glass_" + on, green_glass(on == "on"))
        tex("pendant_bulb_" + on, warm_bulb(on == "on"))
        b, gl, bu = "brass", "glass", "bulb"
        model("reading_lamp_" + on, {"parent": "minecraft:block/block", "textures": {
            "particle": rf + "hotel_brass", b: rf + "hotel_brass", gl: rf + "reading_glass_" + on, bu: rf + "pendant_bulb_" + on},
            "elements": [
                el([5, 0, 6], [11, 1, 10], {"north": b, "south": b, "east": b, "west": b, "up": b, "down": b}),
                el([7.5, 1, 7.5], [8.5, 6, 8.5], {"north": b, "south": b, "east": b, "west": b}),
                el([4, 6, 6.5], [12, 9, 9.5], {"north": gl, "south": gl, "east": gl, "west": gl, "up": gl}),
                el([4.5, 5.9, 7], [11.5, 6, 9], {"down": bu})]})
        lc = rf + "library_wall_2"
        model("pendant_lamp_" + on, {"parent": "minecraft:block/block", "textures": {
            "particle": lc, "c": lc, b: rf + "hotel_brass", bu: rf + "pendant_bulb_" + on},
            "elements": [
                el([0, 0, 0], [16, 16, 16], {d: ("c", None, 1) for d in ("north", "south", "east", "west", "up", "down")}),
                el([7.5, -7, 7.5], [8.5, 0, 8.5], {"north": b, "south": b, "east": b, "west": b}),
                el([5, -10, 5], [11, -7, 11], {"north": b, "south": b, "east": b, "west": b, "up": b}),
                el([6, -10.5, 6], [10, -10, 10], {"down": bu, "north": bu, "south": bu, "east": bu, "west": bu})]})
    lamp("reading_lamp", "reading_lamp_on", "reading_lamp_off")
    lamp("pendant_lamp", "pendant_lamp_on", "pendant_lamp_off")
    o = "oak"
    rail = [el([0, 14, 0.5], [16, 16, 2.5], {"north": o, "south": o, "up": o, "down": o, "east": (o, None, 1), "west": (o, None, 1)}),
            el([0, 0, 0.5], [16, 1.5, 2.5], {"north": o, "south": o, "up": o, "east": (o, None, 1), "west": (o, None, 1)})]
    for bx in (1.5, 5.5, 9.5, 13.5):
        rail.append(el([bx, 1.5, 1], [bx + 1.5, 14, 2], {"north": o, "south": o, "east": o, "west": o}))
    model("wood_railing", {"parent": "minecraft:block/block", "textures": {"particle": rf + "library_oak_end", o: rf + "library_oak_end"},
                           "elements": rail})
    facing_state("wood_railing", "wood_railing")
    stairs("library_stairs", {"bottom": rf + "library_wall_0", "top": rf + "library_floor_0", "side": rf + "library_wall_0"})
    tex("library_door_leaf", wood_leaf((110, 72, 40)))
    tex("library_door_casing", wood_leaf((80, 52, 30), panels=False))
    door("library_door", rf + "library_door_leaf", rf + "library_door_casing", rf + "office_door_glass",
         rf + "hotel_brass", rf + "library_wall_0", rf + "library_wall_0")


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
    if sys.argv[1:] == ["rf156"]:
        rf156_assets()
    else:
        main()
        rf156_assets()
