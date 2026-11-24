"""Generates the deeper Backrooms levels' textures, models and blockstates (rf150): the Parkade (bare concrete,
painted decks, pillars with hazard feet and bay signs, the ramp slabs, sodium lamps, parked cars, stairwell
doors), the Boiler Rooms (brick, stained floors, wall pipes, valve wheels, railings, catwalk grates, caged
lamps, boilers, steam vents, steel stairs, boiler-room doors) and the Pool Rooms (white, mosaic, pool-blue,
grimy and dark-stripe tile, tile stairs, ceiling lights, changing-room doors).
rf156 adds the Mall, the Hotel, the School and the Library (only those: python3 tools/gen_backrooms_levels.py rf156);
rf161 their furnishings: hotel room furniture and paintings, machine-shop machines, the Mall's fittings (rf161);
rf164 the Boiler Rooms' processing plants: belts, the hatch, rails, wrapped forms, curtains, vats, chutes, goods (rf164).
rf165 hotel guest room doors, the nightstand and its lamp reworked (rf165);
rf172 the Hotel's lobby, lounges, atrium laylight, dumbwaiters and worn carpet (rf172);
rf176 the Pool Rooms' halls: diving boards, lifeguard chairs, loungers, lane ropes, portholes, tank lamps, pendants (rf176).
The Mall's polish pass: terrazzo, see-through shop windows, signs, benches, bins, directories, palms, skylights, banners,
wet-floor signs, escalators (mall: the Mall's whole set).
The polish pass: the School's, the Library's and the Parkade's own furniture, the canteen's check lino and the classroom
board's writing (polish16).
Generation steps 1 and 2 (2026-10-25): what hangs on the Lobby's walls and stands in its rooms (lobby).
Pure Python, no PIL, deterministic; shares gen_backrooms.py's helpers: python3 tools/gen_backrooms_levels.py"""
import os, sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_backrooms import png, h, shade, mix, tex, state, el, TEX, MODELS, STATES  # noqa: E402
from gen_backrooms import model  # noqa: E402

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
    """A car three blocks wide, five long and two high, nose to the north (rf161: life size; it was two by four and
    knee high): built in car space (x 0..48, y 0..32, z 0..80) and cut into one model per block (w x 16, layer x 16,
    l x 16 on), the nose and tail textures mapped across the whole part so the lights run on across the cut."""
    B = "body"
    T = {"north": "tyre", "south": "tyre", "east": "tyre", "west": "tyre", "down": "tyre"}
    parts = [
        ((3, 4, 2), (45, 16, 78), {"north": "front", "south": "rear", "east": B, "west": B, "up": B, "down": "under"}),
        ((6, 16, 25), (42, 25, 61), {"north": "glass", "south": "glass", "east": "glass", "west": "glass"}),
        ((6, 25, 24), (42, 27, 62), {"up": B, "north": B, "south": B, "east": B, "west": B, "down": B}),
        ((1, 0, 10), (7, 10, 22), T), ((41, 0, 10), (47, 10, 22), T),
        ((1, 0, 58), (7, 10, 70), T), ((41, 0, 58), (47, 10, 70), T),
        ((3, 4, 0), (45, 7, 2), {"north": "under", "east": "under", "west": "under", "up": "under", "down": "under"}),
        ((3, 4, 78), (45, 7, 80), {"south": "under", "east": "under", "west": "under", "up": "under", "down": "under"}),
        # wing mirrors
        ((0, 15, 24), (3, 17, 27), {"north": B, "south": B, "east": B, "west": "glass", "up": B, "down": B}),
        ((45, 15, 24), (48, 17, 27), {"north": B, "south": B, "west": B, "east": "glass", "up": B, "down": B}),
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
    for layer in range(2):
        for l in range(5):
            for w in range(3):
                ox, oy, oz = 16 * w, 16 * layer, 16 * l
                els = []
                for a, b, faces in parts:
                    ca = (max(a[0], ox), max(a[1], oy), max(a[2], oz))
                    cb = (min(b[0], ox + 16), min(b[1], oy + 16), min(b[2], oz + 16))
                    if ca[0] >= cb[0] or ca[1] >= cb[1] or ca[2] >= cb[2]:
                        continue
                    out = {}
                    for face, key in faces.items():
                        # Faces cut through by the block boundary are inside the car: leave them out.
                        if face == "west" and ca[0] != a[0] or face == "east" and cb[0] != b[0]:
                            continue
                        if face == "north" and ca[2] != a[2] or face == "south" and cb[2] != b[2]:
                            continue
                        if face == "down" and ca[1] != a[1] or face == "up" and cb[1] != b[1]:
                            continue
                        f = {"texture": "#" + key}
                        if key in mapped:
                            f["uv"] = uv(face, a, b, ca, cb)
                        out[face] = f
                    if out:
                        els.append({"from": [ca[0] - ox, ca[1] - oy, ca[2] - oz], "to": [cb[0] - ox, cb[1] - oy, cb[2] - oz], "faces": out})
                part = w + 3 * l + 15 * layer
                model("parked_car_p%d" % part, {"parent": "minecraft:block/block", "elements": els,
                                                "textures": {"front": rf + "parked_car_front", "rear": rf + "parked_car_rear",
                                                             "glass": rf + "parked_car_glass", "tyre": rf + "parked_car_tyre",
                                                             "under": rf + "parked_car_under"}})
                for c in range(4):
                    model("parked_car_p%d_c%d" % (part, c), {"parent": rf + "parked_car_p%d" % part, "textures": {
                        "body": rf + "parked_car_paint_%d" % c, "particle": rf + "parked_car_paint_%d" % c}})
    variants = {}
    for f in FACINGS:
        for p in range(30):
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

def terrazzo(x, y, base, chips, salt):
    """Poured terrazzo: a smooth ground with marble chips scattered through it, polished (a soft sheen across)."""
    c = shade(base, 0.96 + 0.03 * h(x // 3, y // 3, salt) + 0.02 * h(x, y, salt + 1))
    r = h(x, y, salt + 2)
    if r > 0.9:
        c = mix(c, chips[int(h(x, y, salt + 3) * len(chips)) % len(chips)], 0.7)
    elif r > 0.8:
        c = mix(c, chips[int(h(y, x, salt + 5) * len(chips)) % len(chips)], 0.35)
    if 9 <= (x + y) % 23 <= 11:
        c = shade(c, 1.04)  # the polish catching the light
    return c


CREAM_CHIPS = [(246, 242, 232), (168, 156, 136), (112, 106, 100), (196, 150, 118), (226, 206, 160)]
SLATE_CHIPS = [(214, 210, 200), (146, 156, 160), (36, 42, 46), (178, 150, 120)]


def mall_tile(kind):
    """The Mall's floors (the polish pass). 0 cream terrazzo with a brass divider strip along two edges (so the strips
    run as a grid), 1 slate terrazzo (the bands and the checker), 2 cream scuffed and grimy, 3 cream cracked, 4 a shop's
    carpet (navy with a confetti of squiggles), 5 a shop's wood strip floor."""
    def fn(x, y):
        if kind == 4:
            c = shade((40, 48, 82), 0.86 + 0.12 * h(x, y, 400))
            # Confetti: short squiggles in teal, magenta and mustard, a few per block.
            for n, col in enumerate(((52, 170, 160), (200, 70, 150), (214, 170, 60))):
                ox, oy = int(h(n, 1, 470) * 16), int(h(n, 2, 471) * 16)
                u, v = (x - ox) % 16, (y - oy) % 16
                if v == 0 and u < 4 or v == 1 and 3 <= u < 6 or u == 0 and 9 <= v < 12 or u == 1 and 11 <= v < 13:
                    c = shade(col, 0.9 + 0.08 * h(x, y, 472))
            return c
        if kind == 5:
            # Narrow oak strips, long boards with their joints staggered.
            strip = y // 3
            joint = int(h(strip, 0, 401) * 16)
            board = (x - joint) % 16 < 9
            c = shade((156, 110, 66), 0.84 + 0.1 * h(strip, board, 402) + 0.04 * h(x, y, 403))
            if h(x // 4, y, 473) > 0.78:
                c = shade(c, 0.92)  # the grain
            return shade(c, 0.76) if y % 3 == 2 or (x - joint) % 16 in (0, 9) else c
        if kind == 1:
            c = terrazzo(x, y, (62, 72, 78), SLATE_CHIPS, 474)
        else:
            c = terrazzo(x, y, (224, 214, 194), CREAM_CHIPS, 480)
        if x == 0 or y == 0:
            c = mix(c, (190, 156, 92), 0.7)  # the brass strip
        if kind == 2:
            d = h(x // 3, y // 3, 406) + 0.3 * h(x, y, 407)
            if d > 0.75:
                c = mix(c, (120, 104, 80), 0.3 + 0.2 * (d - 0.75) * 4)
            if (x * 3 + y * 7) % 19 == 0 and h(x, y, 408) > 0.4:
                c = shade(c, 0.78)  # a black heel scuff
        if kind == 3:
            cx = 2 + int(2 * h(y // 3, 2, 407)) + (y * 3) // 4
            if x == cx or x == cx + 1 and h(x, y, 409) > 0.7:
                c = shade(c, 0.55)
        return c
    return fn


SIGN_COLOURS = [(150, 36, 52), (34, 62, 120), (30, 104, 92), (186, 128, 34)]


def fascia(col, x, y):
    """A shop's fascia: a satin-painted band, chrome trim along its top and bottom."""
    if y in (0, 15):
        return shade((200, 204, 208), 0.92 + 0.06 * h(x, y, 418))
    if y in (1, 14):
        return shade((96, 98, 104), 0.95)
    c = shade(col, 0.86 + 0.06 * h(x // 2, y, 415) + 0.03 * h(x, y, 416))
    return shade(c, 1.08) if y == 2 else c


def plaster(x, y):
    return shade((222, 212, 188), 0.94 + 0.04 * h(x, y, 410) + 0.02 * h(x // 4, y // 4, 411))


def mall_wall(kind):
    """0 painted plaster, 1 water-stained, 2 an escalator's brushed steel cladding (a panel joint, rivets), 3 an anodised
    bronze mullion between shop windows, 4-7 a shop's fascia in its colour, 8 plaster over a polished granite skirting,
    9 the ceiling (fine-stippled gypsum, a faint board joint)."""
    def fn(x, y):
        c = plaster(x, y)
        if kind == 1:
            run = 5 + 9 * h(x // 3, 0, 412)
            if h(x // 3, 1, 413) > 0.4 and y < run:
                c = mix(c, (150, 130, 90), 0.4 * (1 - y / run) + 0.12)
        if kind == 2:
            c = shade((176, 180, 184), 0.86 + 0.08 * h(x, y // 6, 419) + 0.04 * h(x, y, 420))
            if y == 15 or x == 15:
                c = shade(c, 0.7)
            if y == 0 or x == 0:
                c = shade(c, 1.1)
            if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
                c = shade(c, 0.62)
        if kind == 3:
            c = shade((92, 80, 64), 0.9 + 0.06 * h(x, y, 414))
            if x in (0, 15):
                c = shade(c, 0.75)
            if x in (6, 7):
                c = shade(c, 1.15)
        if kind >= 4 and kind <= 7:
            return fascia(SIGN_COLOURS[kind - 4], x, y)
        if kind == 8:
            if y == 11:
                return shade((120, 112, 98), 0.95)  # the shadow gap
            if y >= 12:
                g = terrazzo(x, y, (54, 52, 54), [(150, 146, 140), (24, 22, 24), (110, 92, 84)], 488)
                return shade(g, 1.15) if y == 12 else g
        if kind == 9:
            c = shade((232, 228, 216), 0.95 + 0.03 * h(x, y, 421) + 0.02 * h(x // 2, y // 2, 422))
            if x == 0 or y == 0:
                c = shade(c, 0.93)
        return c
    return fn


def storefront(kind):
    """A shop window, see-through (the polish pass): faintly grey-green glass with dust settled toward the bottom, a
    streak of reflection, a bronze frame along its top and one side. 1 a sun-faded poster stuck behind it, 2 whitewashed
    from inside (soap swirls you can't see through), 3 cracked from a corner."""
    def fn(x, y):
        if y == 0 or x == 0:
            return shade((92, 80, 64), 0.9 + 0.08 * h(x, y, 420))
        a = 64 + int(40 * (y / 15) ** 2) + int(14 * h(x // 2, y // 2, 421))
        c = (170, 186, 184)
        if x + y == 11 or x + y == 13 and 4 < x < 11:
            c, a = (236, 244, 246), a + 34
        if kind == 1 and 3 <= x <= 12 and 2 <= y <= 13:
            p = (210, 176, 160) if y < 7 else (156, 178, 196)
            if 5 <= x <= 10 and 4 <= y <= 6:
                p = (232, 222, 196)
            if 9 <= y <= 11 and 4 <= x <= 11 and (x + y) % 3 != 0:
                p = (176, 60, 70)  # a faded red price
            return shade(p, 0.88 + 0.08 * h(x, y, 422))
        if kind == 2:
            swirl = 0.5 + 0.5 * __import__("math").sin((x * 0.9 + 3 * __import__("math").sin(y * 0.7)) * 1.3)
            return shade((228, 226, 216), 0.86 + 0.12 * swirl)[:3] + (226 + int(20 * swirl),)
        if kind == 3:
            import math
            r = math.hypot(x - 12, y - 3)
            ang = math.atan2(y - 3, x - 12)
            ray = any(abs(r * math.sin(ang - (k * 0.9 + 0.4))) < 0.55 and math.cos(ang - (k * 0.9 + 0.4)) > 0 for k in range(7))
            if r < 12 and ray or 3.4 < r < 4.3 and h(x, y, 423) > 0.3 or 7.2 < r < 7.9 and h(x, y, 424) > 0.5:
                c, a = (232, 240, 240), 210
        return c + (min(a, 255),)
    return fn


def shutter(kind):
    """A roll-down grille: horizontal links with gaps you can see through. 1 its bottom rail (a steel bar with a lock
    and handle), 2 its housing, the box it rolls up into."""
    def fn(x, y):
        if kind == 1 and y >= 12:
            c = shade((128, 132, 136), 0.9 + 0.06 * h(x, y, 426))
            if y == 12:
                c = shade(c, 1.15)
            if 6 <= x <= 9 and 13 <= y <= 14:
                return shade((60, 58, 56), 1.0) if x in (7, 8) and y == 13 else shade((176, 150, 80), 0.9)  # the lock
            return c
        if kind == 2 and y < 9:
            c = shade((140, 144, 148), 0.88 + 0.06 * h(x, y, 427))
            if y in (2, 5):
                c = shade(c, 0.8)
            if y == 8:
                c = shade(c, 0.6)
            return c
        if y % 4 == 3:
            return (0, 0, 0, 0)
        if y % 4 == 1 and x % 4 == 2:
            return (0, 0, 0, 0)
        c = shade((150, 154, 156), 0.85 + 0.1 * h(x, y, 425))
        return shade(c, 1.12) if y % 4 == 0 else c
    return fn


def mall_lens(on):
    """A recessed square troffer: the ceiling round it, a dark reveal, a prismatic lens (a fine diamond grid)."""
    def fn(x, y):
        if x in (0, 15) or y in (0, 15):
            return mall_wall(9)(x, y)
        if x in (1, 14) or y in (1, 14):
            return shade((120, 120, 118), 1.0)
        if x in (2, 13) or y in (2, 13):
            return shade((214, 214, 210), 1.0)
        prism = (x + y) % 3 == 0 or (x - y) % 3 == 0
        if on:
            return shade((252, 252, 244), 0.97 if prism else 1.0)
        return shade((150, 150, 146), (0.86 if prism else 0.92) + 0.05 * h(x, y, 426))
    return fn


def soil(x, y):
    c = shade((112, 86, 60), 0.75 + 0.2 * h(x, y, 430))
    if h(x, y, 431) > 0.92:
        c = shade((150, 140, 120), 0.9)  # a dry crumb, a cigarette end
    return c


def planter_side(x, y):
    """A planter (the polish pass): clad in cream terrazzo like the floor, a polished slate cap, a dark kick at the foot."""
    if y < 2:
        return shade(terrazzo(x, y, (62, 72, 78), SLATE_CHIPS, 474), 1.12 if y == 0 else 1.0)
    if y >= 14:
        return terrazzo(x, y, (54, 52, 54), [(150, 146, 140), (24, 22, 24)], 488)
    c = terrazzo(x, y, (224, 214, 194), CREAM_CHIPS, 480)
    return shade(c, 0.9) if y == 2 else c


def glass_pane(x, y):
    if x in (0, 15):
        return (200, 220, 222, 150)
    return (186, 214, 220, 70 if (x + y) % 9 else 120)


def chrome2(x, y):
    return shade((196, 200, 204), 0.85 + 0.15 * h(x, y, 434))


# ---- rf156: the Hotel ---------------------------------------------------------------------------------------

def worn(c, x, y, kind):
    """rf172: where the carpet is worn. Not a pale square: an uneven patch, gone at the block's edge so it blends into
    the carpet round it, where the pile is crushed flat and dull (the pattern still there, greyed) and, at its heart,
    worn through to the jute backing in a few frayed threads."""
    import math
    cx, cy, r = (7.5, 8.0, 7.5) if kind == 1 else (8.0, 7.5, 6.8)
    d = math.hypot((x - cx) * (1.0 if kind == 1 else 0.75), (y - cy) * (0.7 if kind == 1 else 1.0))
    wear = 1 - d / r + 0.45 * (h(x // 2, y // 2, 445 + kind) - 0.5) + 0.25 * (h(x, y, 446 + kind) - 0.5)
    wear *= min(1.0, min(x + 0.5, 15.5 - x, y + 0.5, 15.5 - y) / 3.5)  # nothing at the edges
    if wear <= 0:
        return c
    grey = (sum(c[:3]) // 3,) * 3
    dull = mix(mix(c, grey, 0.55), (150, 116, 98), 0.35)  # crushed pile: matte, paler, the colour trodden out of it
    flat = mix(c, dull, min(0.8, wear * 1.25))
    if wear > 0.72 and (y % 2 == 0 or h(x, y, 447 + kind) > 0.75) and h(x, y // 2, 448 + kind) > 0.3:
        return shade((150, 124, 90), 0.8 + 0.2 * h(x, y, 449))  # worn through to the backing
    if wear > 0.35 and h(x, y, 450 + kind) > 0.92:
        return shade((190, 150, 66), 0.7)  # a loose gold thread
    return flat


def lobby_marble(x, y):
    """rf172: the lobby floor, cream and verde marble in a checker, a thin brass line between."""
    if x % 8 == 0 or y % 8 == 0:
        return shade((176, 140, 62), 0.85 + 0.1 * h(x, y, 760))
    dark = (x // 8 + y // 8) % 2 == 1
    if dark:
        c = shade((36, 64, 52), 0.85 + 0.12 * h(x, y, 761))
        vein = abs(((x * 0.9 - y + 4 * h(x // 3, y // 3, 762)) % 9) - 4.5)
        return mix(c, (150, 170, 156), 0.45) if vein < 0.5 else c
    return marble(x, y)


def laylight(x, y):
    """rf172: the atrium's laylight: leaded glass, four pale amber panes a block, lit from above by nothing in particular."""
    if x in (0, 8) or y in (0, 8):
        return (64, 54, 40, 255)
    u, v = x % 8, y % 8
    if (u, v) in ((4, 4),) or abs(u - 4) + abs(v - 4) == 3 and (u == 4 or v == 4):
        return shade((236, 196, 120), 1.0)  # a small amber flower in each pane
    return shade((255, 246, 222), 0.96 + 0.04 * h(x, y, 763) - 0.015 * (abs(u - 4) + abs(v - 4)))


def hotel_carpet(kind):
    """Patterned hotel carpet: a deep red field, a gold diamond lattice with a medallion in each diamond.
    1 and 7 worn patches (rf172), 2 stained, 3 the ballroom's gold with red figures."""
    def fn(x, y):
        field, figure = ((176, 132, 54), (120, 30, 34)) if kind == 3 else ((126, 28, 34), (190, 150, 66))
        u, v = (x + y) % 16, (x - y) % 16
        c = shade(field, 0.86 + 0.12 * h(x, y, 440))
        if u in (0, 1) or v in (0, 1):
            c = shade(figure, 0.86 + 0.12 * h(x, y, 441))
        elif abs(x - 8) + abs(y - 8) <= 2 or abs(x) + abs(y) <= 2 or abs(x - 16) + abs(y) <= 2:
            c = shade(figure, 0.9)
        if kind in (1, 7):
            c = worn(c, x, y, kind)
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
    variant_block("mall_wall", [mall_wall(k) for k in range(10)])
    variant_block("storefront", [storefront(k) for k in range(4)], lambda i: {
        "parent": "minecraft:block/cube_all", "render_type": "minecraft:translucent", "textures": {"all": rf + "storefront_%d" % i}})
    variant_block("shop_shutter", [shutter(k) for k in range(3)], lambda i: dict({
        "parent": "minecraft:block/cube_all", "textures": {"all": rf + "shop_shutter_%d" % i}}, **cut))
    m0 = rf + "mall_wall_9"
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
    variant_block("hotel_carpet", [hotel_carpet(k) for k in range(4)] + [hotel_rug(k) for k in (4, 5, 6)]  # rugs: rf161
                  + [hotel_carpet(7), lobby_marble])  # rf172
    variant_block("hotel_wall", [hotel_wall(k) for k in range(4)])
    variant_block("hotel_ceiling", [hotel_ceiling(False), hotel_ceiling(True), coffer, laylight])  # coffer: rf161; laylight: rf172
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
        # rf172: the same chandelier hung on its chain in mid-air (an atrium's): no ceiling, all within its own block.
        def big(e, k=1.45, dy=12):
            """Spread wider for the void it hangs in (and up: it fills its block)."""
            f, t = e["from"], e["to"]
            sx = lambda v: max(0.0, min(16.0, round(8 + (v - 8) * k, 2)))
            return dict(e, **{"from": [sx(f[0]), f[1] + dy, sx(f[2])], "to": [sx(t[0]), t[1] + dy, sx(t[2])]})
        hung = [big(e) for e in hang[1:]]
        hung = [el([7.5, 3, 7.5], [8.5, 16, 8.5], {"north": b, "south": b, "east": b, "west": b})] + hung
        # A second, smaller ring of crystals under the first.
        hung += [big(e, 0.8, 8) for e in hang[1:]]
        model("hung_chandelier_" + on, {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": {
            "particle": rf + "hotel_brass", b: rf + "hotel_brass", sh: rf + "hotel_shade_" + on, cr: rf + "hotel_crystal_" + on},
            "elements": hung})
    lamp("hotel_sconce", "hotel_sconce_on", "hotel_sconce_off", facing=True)
    lamp("chandelier", "chandelier_on", "chandelier_off")
    lamp("hung_chandelier", "hung_chandelier_on", "hung_chandelier_off")
    stairs("hotel_stairs", {"bottom": rf + "hotel_wall_1", "top": rf + "hotel_carpet_0", "side": rf + "hotel_wall_1"})
    tex("hotel_door_leaf", wood_leaf((96, 58, 34), plate=True))
    tex("hotel_door_casing", wood_leaf((70, 42, 26), panels=False))
    door("hotel_door", rf + "hotel_door_leaf", rf + "hotel_door_casing", rf + "hotel_door_leaf",
         rf + "hotel_brass", rf + "hotel_wall_1", rf + "hotel_wall_0")
    tex("elevator_door_leaf", lift_leaf)
    door("elevator_door", rf + "elevator_door_leaf", rf + "hotel_brass", rf + "elevator_door_leaf",
         rf + "hotel_brass", rf + "hotel_wall_1", rf + "hotel_wall_0")

    # ---- the School ----
    variant_block("linoleum", [linoleum(k) for k in range(4)] + [canteen_check])  # the canteen's check: the polish pass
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
    # The chalkboards (the polish pass): blank, written, and the six sections of the classroom board. A board's lower
    # row sits in the wall's green dado band, so its back (seen from the corridor behind) is dado too: the lower
    # sections 2-4, and variant 8, a blank board's lower block (the decor audit).
    variants = {}
    w0 = rf + "school_wall_0"
    w1 = rf + "school_wall_1"
    for i in range(9):
        face = min(i, 7) if i < 8 else 0
        if i < 8:
            tex("chalkboard_%d" % i, chalkboard_v2(i))
        back = w1 if i in (2, 3, 4, 8) else w0
        model("chalkboard_%d" % i, {"parent": "minecraft:block/cube", "textures": {
            "particle": back, "north": rf + "chalkboard_%d" % face, "south": back, "east": back, "west": back, "up": back, "down": back}})
    for f in FACINGS:
        for v in range(10):
            variants["facing=%s,variant=%d" % (f, v)] = dict({"model": rf + "chalkboard_%d" % min(v, 8)}, **TURN[f])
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
    variant_block("boiler_floor", [boiler_floor(k) for k in range(3)] + [diamond_plate, hazard_floor, quarry_tile, drip_gutter])  # plate, hazard: rf161; quarry, gutter: rf164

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
    state("catwalk_grate", {"variants": {f"waterlogged={w}": {"model": rf + "catwalk_grate"} for w in ("false", "true")}})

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


# ---- rf161: furnished hotel rooms, machine shops, the Mall's odd corners ------------------------------------

def walnut(x, y):
    """Dark polished walnut: a long grain, a sheen every so often."""
    c = shade((92, 56, 34), 0.82 + 0.1 * h(x, y // 5, 600) + 0.06 * h(x, y, 601))
    return shade(c, 1.12) if (x + 3 * (y // 6)) % 9 == 0 else c


def walnut_drawers(x, y):
    """Two drawer fronts in a walnut carcase, a brass pull on each."""
    c = walnut(x, y)
    if y in (0, 15) or x in (0, 15) or y in (7, 8):
        return shade(c, 0.7)
    if x in (7, 8) and y in (3, 4, 11, 12):
        return brass(x, y)
    return c


def wardrobe_front(top):
    def fn(x, y):
        c = walnut(x, y)
        if x in (0, 15) or (top and y == 0) or (not top and y == 15) or x in (7, 8):
            return shade(c, 0.7)
        # A raised, moulded panel in each door.
        lo, hi = (3, 15) if top else (1, 12)
        if (x in (2, 5) or x in (10, 13)) and lo <= y <= hi or y in (lo, hi) and (2 <= x <= 5 or 10 <= x <= 13):
            return shade(c, 1.15 if y == lo or x in (2, 10) else 0.75)
        if not top and x in (6, 9) and 2 <= y <= 5:
            return brass(x, y)
        return c
    return fn


def duvet(x, y):
    c = shade((232, 222, 196), 0.94 + 0.05 * h(x, y, 602))
    if y in (2, 3):
        return shade((176, 140, 70), 0.95)  # the gold piping along the turn-down
    if h(x // 3, y // 2, 603) > 0.82:
        c = shade(c, 0.92)  # creases
    return c


def pillow(x, y):
    c = shade((244, 238, 224), 0.95 + 0.04 * h(x, y, 604))
    return shade(c, 0.88) if x in (0, 15) or y in (0, 15) else c


def tufted(x, y):
    """A buttoned burgundy velvet headboard."""
    c = shade((112, 26, 38), 0.86 + 0.1 * h(x, y, 605))
    u, v = x % 8, (y + 4 * ((x // 8) % 2)) % 8
    if (u, v) in ((4, 4),):
        return shade((182, 144, 64), 0.9)
    d = abs(u - 4) + abs(v - 4)
    if d == 4:
        return shade(c, 0.78)
    return c


def velvet(x, y):
    c = shade((40, 86, 66), 0.84 + 0.12 * h(x, y, 606))
    return shade(c, 1.1) if (x + y) % 7 == 0 else c


def marble(x, y):
    c = shade((228, 224, 216), 0.95 + 0.04 * h(x, y, 607))
    vein = abs(((x * 0.7 + y + 5 * h(x // 4, y // 4, 608)) % 11) - 5.5)
    if vein < 0.6:
        c = mix(c, (120, 116, 112), 0.5)
    return c


def soot(x, y):
    return shade((30, 26, 24), 0.8 + 0.3 * h(x, y, 609))


def fire(x, y):
    """Flames, cut out: brightest low down, licking up and thinning."""
    top = 4 + 9 * h(x // 2, 0, 610)
    if y < 16 - top - 2:
        return (0, 0, 0, 0)
    t = (y - (16 - top - 2)) / (top + 2)
    if h(x, y, 611) > 0.75 and t < 0.4:
        return (0, 0, 0, 0)
    return mix((255, 220, 120), (230, 80, 20), 1 - t)[:3] + (255,)


def logs(x, y):
    if y < 3 or h(x, y // 3, 612) > 0.85:
        return (255, 120, 40, 255)  # embers
    return shade((70, 44, 26), 0.8 + 0.2 * h(x, y, 613))


def gilt(x, y):
    c = shade((190, 150, 70), 0.8 + 0.2 * h(x, y, 614))
    return shade(c, 1.2) if (x + y) % 4 == 0 else c


ARTS = 4


def art(n, half):
    """Half of a painting 32 x 16 px (half 1 its left half as you face it, half 0 its right): 0 a pastoral
    landscape, 1 a portrait whose face was never painted, 2 this hotel's own corridor, 3 a ship in a storm."""
    def fn(x, y):
        X = x + (16 if half == 0 else 0)
        if n == 0:
            hill = 9 + 2.5 * __import__("math").sin(X / 5.0) + (X / 16.0)
            if y > hill:
                return shade((74, 96, 52), 0.8 + 0.2 * h(X, y, 620))
            if 21 <= X <= 23 and 5 <= y <= hill:
                return shade((60, 44, 30), 0.9)
            if (X - 22) ** 2 / 9 + (y - 5) ** 2 / 4 <= 1:
                return shade((52, 80, 44), 0.8 + 0.2 * h(X, y, 621))
            return mix((150, 176, 196), (232, 210, 160), y / 10.0)
        if n == 1:
            bg = shade((34, 30, 28), 0.9 + 0.1 * h(X, y, 622))
            if (X - 16) ** 2 / 20 + (y - 6) ** 2 / 14 <= 1:
                return shade((214, 196, 172), 0.97)  # the face: smooth, nothing on it
            if y >= 11 and abs(X - 16) <= 4 + (y - 11) * 1.5:
                return shade((30, 40, 70), 0.9)
            if (X - 16) ** 2 / 34 + (y - 4) ** 2 / 22 <= 1:
                return shade((58, 36, 22), 0.9)
            return bg
        if n == 2:
            # One-point perspective down a red corridor, a door each side, the far end dark.
            dx, dy = abs(X - 15.5), abs(y - 7.5)
            if dx < 2.5 and dy < 2:
                return (12, 10, 10, 255)
            if dy >= dx * 0.55:
                return shade((126, 28, 34), 0.6 + 0.04 * dy) if y > 7.5 else shade((226, 214, 186), 0.7 + 0.03 * dy)
            if 6 < dx < 10 and y > 4 and y < 12 and dy < dx * 0.55 - 0.5:
                return shade((96, 58, 34), 0.8)
            return shade((150, 44, 52), 0.55 + 0.04 * dx)
        # A ship heeled over in a green sea under a black sky.
        wave = 10 + 1.5 * __import__("math").sin(X / 3.0 + y)
        if y > wave:
            return shade((40, 74, 70), 0.7 + 0.3 * h(X, y, 623))
        if 13 <= X <= 19 and 7 <= y <= 9 + (X - 13) // 3:
            return shade((70, 46, 30), 0.85)
        if X == 16 and 1 <= y <= 7 or 14 <= X <= 18 and 2 <= y <= 5 and X - 14 >= (5 - y):
            return shade((214, 206, 186), 0.9) if X != 16 else shade((50, 36, 26), 1.0)
        return shade((30, 32, 40), 0.7 + 0.3 * h(X // 2, y // 2, 624))
    return fn


def mirror(x, y):
    return mix((200, 210, 214), (130, 144, 150), (x + y) / 30.0 + 0.1 * h(x, y, 625))


def hotel_rug(kind):
    """4 a rug's middle (a medallion on navy, gold and red figures); 5 its border; 6 a room's fitted green carpet."""
    def fn(x, y):
        if kind == 6:
            c = shade((44, 74, 58), 0.88 + 0.1 * h(x, y, 630))
            if (x % 8 == 4 and y % 8 == 4):
                return shade((176, 140, 70), 0.85)
            return c
        if kind == 5:
            if y in (0, 1, 14, 15) or x in (0, 1, 14, 15):
                return shade((176, 140, 70), 0.9)
            return shade((128, 30, 36), 0.9 + 0.08 * h(x, y, 631)) if (x + y) % 4 else shade((176, 140, 70), 0.8)
        d = abs(x - 7.5) + abs(y - 7.5)
        if d < 3:
            return shade((176, 140, 70), 0.9)
        if 5 < d < 6.5:
            return shade((128, 30, 36), 0.9)
        return shade((34, 42, 82), 0.88 + 0.1 * h(x, y, 632))
    return fn


def coffer(x, y):
    """A coffered plaster ceiling: a sunk square in each block, a gilt bead round it."""
    c = shade((232, 224, 204), 0.94 + 0.04 * h(x, y, 633))
    if x in (2, 13) and 2 <= y <= 13 or y in (2, 13) and 2 <= x <= 13:
        return shade((196, 160, 82), 0.9)
    if 3 <= x <= 12 and 3 <= y <= 12:
        return shade(c, 0.86)
    return c


# -- machine shop --

MACHINE_GREEN = (104, 138, 116)


def machine_paint(x, y):
    c = shade(MACHINE_GREEN, 0.86 + 0.08 * h(x, y, 640))
    if h(x // 2, y // 2, 641) > 0.9:
        c = mix(c, (130, 128, 120), 0.5)  # chipped to the metal
    return c


def machine_steel(x, y):
    return shade((168, 172, 174), 0.82 + 0.12 * h(x, y // 4, 642) + 0.06 * (x % 3 == 0))


def machine_dark(x, y):
    return shade((52, 54, 56), 0.85 + 0.15 * h(x, y, 643))


def hazard(x, y):
    return (230, 186, 30, 255) if ((x + y) // 4) % 2 == 0 else (28, 26, 24, 255)


def hazard_floor(x, y):
    """A steel floor plate painted with a hazard border: keep clear."""
    if x < 3 or x > 12 or y < 3 or y > 12:
        return shade(hazard(x, y), 0.9 + 0.08 * h(x, y, 644))
    return diamond_plate(x, y)


def saw_blade(x, y):
    d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
    if d > 7.6 or d > 6.8 and (int(__import__("math").atan2(y - 7.5, x - 7.5) * 6) % 2):
        return (0, 0, 0, 0)
    if d < 1.2:
        return (60, 60, 64, 255)
    return shade((196, 200, 204), 0.8 + 0.2 * h(x, y, 645))


def grinder_wheel(x, y):
    d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
    if d > 7.8:
        return (0, 0, 0, 0)
    if d < 1.5:
        return (80, 80, 84, 255)
    return shade((150, 140, 128), 0.75 + 0.3 * h(x, y, 646))


def flywheel(x, y):
    """A cast-iron flywheel: a heavy rim, six spokes, the hub; daylight between."""
    import math
    d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
    if d > 7.9:
        return (0, 0, 0, 0)
    if d > 5.8 or d < 2:
        return shade((44, 46, 48), 0.85 + 0.2 * h(x, y, 647))
    a = math.atan2(y - 7.5, x - 7.5) % (math.pi / 3)
    if min(a, math.pi / 3 - a) * d < 0.8:
        return shade((44, 46, 48), 0.9)
    return (0, 0, 0, 0)


def tool_cabinet(x, y):
    """A red roller cabinet: five drawers, a steel pull on each."""
    c = shade((168, 40, 34), 0.86 + 0.08 * h(x, y, 648))
    if x in (0, 15) or y % 3 == 0:
        return shade(c, 0.65)
    if y % 3 == 1 and 4 <= x <= 11:
        return machine_steel(x, y)
    return c


def press_head(x, y):
    c = machine_paint(x, y)
    if 11 <= y <= 13:
        return hazard(x, y)
    if 3 <= x <= 12 and 3 <= y <= 8 and (x in (3, 12) or y in (3, 8)):
        return shade(c, 0.7)
    return c


# -- the Mall --

def mannequin(x, y):
    return shade((226, 216, 200), 0.94 + 0.05 * h(x, y, 650))


def arcade_side(x, y):
    """Cabinet side art: a black side with a magenta and a cyan stripe sweeping across."""
    s = (x + y) % 16
    if s in (4, 5):
        return (220, 50, 160, 255)
    if s in (8, 9):
        return (50, 200, 220, 255)
    return shade((24, 22, 30), 0.9 + 0.1 * h(x, y, 651))


def arcade_front(x, y):
    c = shade((24, 22, 30), 0.9 + 0.1 * h(x, y, 652))
    if 6 <= x <= 9 and 3 <= y <= 6:
        return (200, 40, 40, 255) if x in (7, 8) and y in (4, 5) else shade((120, 120, 128), 0.9)  # coin door
    return c


def arcade_panel(x, y):
    c = shade((40, 38, 50), 0.95)
    if (x - 4) ** 2 + (y - 8) ** 2 <= 2:
        return (200, 30, 30, 255)  # the stick's ball
    for bx, col in ((9, (240, 200, 40)), (12, (40, 160, 230))):
        if (x - bx) ** 2 + (y - 7) ** 2 <= 1.2:
            return col + (255,)
    return c


def arcade_screen(on):
    def fn(x, y):
        if x in (0, 15) or y in (0, 15):
            return (20, 20, 24, 255)
        if not on:
            return shade((22, 30, 30), 0.9 + 0.2 * h(x, y, 653))
        if y % 2 == 0:
            base = (10, 14, 30)
        else:
            base = (16, 22, 44)
        if 5 <= x <= 7 and 9 <= y <= 11 or 10 <= x <= 11 and 4 <= y <= 5 or y == 13 and 2 <= x <= 13:
            return (120, 255, 140, 255)
        if h(x, y, 654) > 0.93:
            return (255, 240, 120, 255)
        return base + (255,)
    return fn


def arcade_marquee(x, y):
    c = (250, 190, 40) if 4 <= y <= 11 else (200, 40, 120)
    if 4 <= y <= 11 and (x + y) % 5 == 0:
        c = (255, 240, 200)
    return c + (255,)


def fc_table(x, y):
    return shade((236, 232, 222), 0.94 + 0.05 * h(x, y, 655))


def fc_chair(x, y):
    return shade((222, 110, 38), 0.88 + 0.08 * h(x, y, 656))


CLOTHES = [(170, 46, 52), (40, 86, 160), (230, 226, 214), (46, 130, 80), (30, 30, 34), (200, 160, 60)]


def garment(n):
    """A shirt or a dress on a hanger: one colour, soft vertical folds."""
    def fn(x, y):
        c = CLOTHES[n % len(CLOTHES)]
        return shade(c, 0.86 + 0.08 * h(x, y, 657 + n) - (0.12 if x % 4 == 3 else 0))
    return fn


def counter_glass(x, y):
    if x in (0, 15) or y in (0, 15):
        return (200, 210, 214, 255)
    return (190, 214, 220, 70)


def jewel(x, y):
    return shade((214, 178, 80), 0.85 + 0.25 * h(x, y, 658)) if (x + y) % 3 else (200, 220, 255, 255)


def carousel_horse(x, y):
    c = shade((238, 232, 220), 0.94 + 0.04 * h(x, y, 659))
    if y % 6 == 0:
        return shade((196, 160, 82), 0.95)  # gilt trim
    return c


def carousel_saddle(x, y):
    return shade((170, 34, 40), 0.85 + 0.1 * h(x, y, 660)) if y % 5 else shade((196, 160, 82), 0.95)


def payphone(x, y):
    c = shade((176, 180, 184), 0.85 + 0.08 * h(x, y, 661))
    if 5 <= x <= 10 and 7 <= y <= 12:
        return (40, 40, 44, 255) if (x - 5) % 2 == 0 and (y - 7) % 2 == 0 else shade(c, 0.8)  # the keypad
    if 4 <= x <= 11 and 2 <= y <= 4:
        return (60, 90, 70, 255)  # the dead display
    return c


def handset(x, y):
    return shade((26, 26, 28), 0.9 + 0.2 * h(x, y, 662))


def cut_models(prefix, parts, nx, nz, textures, extra=None):
    """A piece built in its own space (nx by nz blocks, facing north) and cut into one model per block, prefix_ix_iz;
    faces the cut runs through are left out."""
    for ix in range(nx):
        for iz in range(nz):
            ox, oz = 16 * ix, 16 * iz
            els = []
            for a, b, faces in parts:
                ca = (max(a[0], ox), a[1], max(a[2], oz))
                cb = (min(b[0], ox + 16), b[1], min(b[2], oz + 16))
                if ca[0] >= cb[0] or ca[2] >= cb[2]:
                    continue
                out = {}
                for face, key in faces.items():
                    if face == "west" and ca[0] != a[0] or face == "east" and cb[0] != b[0]:
                        continue
                    if face == "north" and ca[2] != a[2] or face == "south" and cb[2] != b[2]:
                        continue
                    out[face] = {"texture": "#" + key}
                if out:
                    els.append({"from": [ca[0] - ox, ca[1], ca[2] - oz], "to": [cb[0] - ox, cb[1], cb[2] - oz], "faces": out})
            data = {"parent": "minecraft:block/block", "textures": textures, "elements": els}
            if extra:
                data.update(extra)
            model("%s_%d_%d" % (prefix, ix, iz), data)


def box(a, b, key, skip=(), **over):
    """An element with every face (bar those in skip) in one texture, some faces overridden."""
    faces = {d: key for d in ("north", "south", "east", "west", "up", "down") if d not in skip}
    faces.update(over)
    return (a, b, faces)


def disc(cx, cy, r, z0, z1, key, north=None, skip=("south",)):
    """A round plate built from 1 px rows (stepped, blocky), facing north: rows of equal width share one box."""
    import math
    rows = []
    for i in range(int(2 * r)):
        dy = i + 0.5 - r
        hw = round(math.sqrt(max(r * r - dy * dy, 0)) * 2) / 2
        if rows and rows[-1][2] == hw:
            rows[-1][1] = cy - r + i + 1
        else:
            rows.append([cy - r + i, cy - r + i + 1, hw])
    # The north face takes its own patch of the texture (block-space uvs), so a dial runs on unbroken across the rows.
    return [box((cx - hw, y0, z0), (cx + hw, y1, z1), key, skip=skip,
                **({"north": (north, [16 - cx - hw, 16 - y1, 16 - cx + hw, 16 - y0])} if north else {})) for y0, y1, hw in rows]


def hand(cx, cy, at, length, width, z0, z1, key, tail=1.0):
    """A clock hand from the centre toward `at` degrees (clockwise from twelve, as seen from the north), as a box laid
    along the nearest quarter and turned the rest of the way (Minecraft turns elements by 22.5 degree steps only)."""
    import math
    at = round(at / 22.5) * 22.5 % 360
    base = round(at / 90) * 90 % 360
    turn = (at - base + 180) % 360 - 180
    w = width / 2
    # Seen from the north, the clock's right is -x.
    if base == 0:
        a, b = (cx - w, cy - tail, z0), (cx + w, cy + length, z1)
    elif base == 180:
        a, b = (cx - w, cy - length, z0), (cx + w, cy + tail, z1)
    elif base == 90:
        a, b = (cx - length, cy - w, z0), (cx + tail, cy + w, z1)
    else:
        a, b = (cx - tail, cy - w, z0), (cx + length, cy + w, z1)
    e = box(a, b, key)
    return e if turn == 0 else (a, b, e[2], {"origin": [cx, cy, (z0 + z1) / 2], "axis": "z", "angle": turn})


def wall_clock(r, rim, face, dark, hour, minute, second=None, red="red", cx=8, cy=8, hours=True):
    """A round wall clock hung on the block's south side, its face north: a stepped case, a dial set a little proud of
    it, slim raised marks at the quarters (and dots at the other hours), raised hands and a centre cap (Jams 2026-10-26:
    the flat painted clocks looked rough). Marks and hands are thinner than a pixel, so they sit true round the dial."""
    import math
    out = disc(cx, cy, r, 14.5, 16, rim)
    out += disc(cx, cy, r - 1, 14.0, 14.5, rim, north=face)
    rr = r - 1.6
    for k in range(12):
        a = math.radians(k * 30)
        x, y = cx - rr * math.sin(a), cy + rr * math.cos(a)
        if k % 3 == 0:
            hx, hy = (0.3, 0.6) if k % 6 == 0 else (0.6, 0.3)
        elif hours:
            hx = hy = 0.3
        else:
            continue
        out.append(box((x - hx, y - hy, 13.85), (x + hx, y + hy, 14.0), dark))
    out.append(hand(cx, cy, hour, r - 3, 0.75, 13.6, 13.85, dark, tail=0.5))
    out.append(hand(cx, cy, minute, r - 1.9, 0.5, 13.35, 13.6, dark, tail=0.5))
    if second is not None:
        out.append(hand(cx, cy, second, r - 1.7, 0.25, 13.2, 13.35, red, tail=1.25))
    out.append(box((cx - 0.5, cy - 0.5, 13.05), (cx + 0.5, cy + 0.5, 14.0), red if second is not None else dark))
    return out

def els(*boxes):
    out = []
    for bx in boxes:
        e = el(list(bx[0]), list(bx[1]), bx[2])
        if len(bx) > 3:
            e["rotation"] = bx[3]
        out.append(e)
    return out


def piece_state(name, models, extra=None):
    """A furnishing's blockstate: facing x variant (variant n uses models[n], or the last), extra a property name
    with a function (value, variant) -> model override."""
    variants = {}
    for f in FACINGS:
        for v in range(10):
            m = models[min(v, len(models) - 1)]
            if extra:
                prop, vals, fn = extra
                for val in vals:
                    variants["%s=%s,facing=%s,variant=%d" % (prop, val, f, v)] = dict({"model": rf + fn(val, v, m)}, **TURN[f])
            else:
                variants["facing=%s,variant=%d" % (f, v)] = dict({"model": rf + m}, **TURN[f])
    state(name, {"variants": variants})


def rf161_assets():
    cut = {"render_type": "minecraft:cutout"}
    # ---- the Hotel's rooms ----
    for name, fn in (("hotel_walnut", walnut), ("hotel_drawers", walnut_drawers), ("hotel_wardrobe", wardrobe_front(False)),
                     ("hotel_wardrobe_top", wardrobe_front(True)), ("hotel_duvet", duvet), ("hotel_pillow", pillow),
                     ("hotel_tufted", tufted), ("hotel_velvet", velvet), ("hotel_marble", marble), ("hotel_soot", soot),
                     ("hotel_fire", fire), ("hotel_logs", logs), ("hotel_gilt", gilt), ("hotel_mirror", mirror)):
        tex(name, fn)
    T = {"particle": rf + "hotel_walnut", "wood": rf + "hotel_walnut", "drawers": rf + "hotel_drawers", "duvet": rf + "hotel_duvet",
         "pillow": rf + "hotel_pillow", "tufted": rf + "hotel_tufted", "velvet": rf + "hotel_velvet", "marble": rf + "hotel_marble",
         "soot": rf + "hotel_soot", "fire": rf + "hotel_fire", "logs": rf + "hotel_logs", "brass": rf + "hotel_brass",
         "wardrobe": rf + "hotel_wardrobe", "wardrobe_top": rf + "hotel_wardrobe_top"}
    W = "wood"
    # The bed: two wide, two long, foot to the north; turned-down duvet, two pillows, a tall buttoned headboard.
    bed = [box((1, 0, 1), (3, 3, 3), W), box((29, 0, 1), (31, 3, 3), W), box((1, 0, 29), (3, 3, 31), W), box((29, 0, 29), (31, 3, 31), W),
           box((1, 3, 1), (31, 6, 31), W),
           box((1, 6, 1), (31, 9, 30), "duvet"),
           box((3, 9, 23), (15, 11.5, 29.5), "pillow"), box((17, 9, 23), (29, 11.5, 29.5), "pillow"),
           box((0, 0, 30), (32, 22, 32), W, north="tufted"),
           box((-0.5, 22, 29.5), (32.5, 24, 32), W),
           box((0, 0, 0), (32, 11, 1.5), W)]
    cut_models("hotel_bed", bed, 2, 2, T)
    # rf165: turned feet, a carcase with two drawers and brass knobs, a moulded top that the lamp stands on (at 12).
    nightstand = els(box((1.5, 0, 1.5), (3.5, 2.5, 3.5), W), box((12.5, 0, 1.5), (14.5, 2.5, 3.5), W),
                     box((1.5, 0, 12.5), (3.5, 2.5, 14.5), W), box((12.5, 0, 12.5), (14.5, 2.5, 14.5), W),
                     box((1, 2.5, 1), (15, 3.5, 15), W),
                     box((1.5, 3.5, 1.5), (14.5, 10.5, 14.5), W, north="drawers"),
                     box((0.5, 10.5, 0.5), (15.5, 11.25, 15.5), W), box((0, 11.25, 0), (16, 12, 16), W),
                     box((7, 4.75, 0.5), (9, 6.25, 1.5), "brass"), box((7, 8, 0.5), (9, 9.5, 1.5), "brass"))
    model("hotel_nightstand", {"parent": "minecraft:block/block", "textures": T, "elements": nightstand})
    V = "velvet"
    model("hotel_armchair", {"parent": "minecraft:block/block", "textures": T, "elements": els(
        box((2, 0, 2), (3.5, 3, 3.5), W), box((12.5, 0, 2), (14, 3, 3.5), W), box((2, 0, 12.5), (3.5, 3, 14), W), box((12.5, 0, 12.5), (14, 3, 14), W),
        box((1, 3, 1), (15, 8, 15), V), box((1, 8, 12), (15, 21, 15.5), V),
        box((0, 6, 1.5), (3, 12, 15), V), box((13, 6, 1.5), (16, 12, 15), V),
        box((0, 12, 10), (3, 20, 15), V), box((13, 12, 10), (16, 20, 15), V))})
    model("hotel_wardrobe", {"parent": "minecraft:block/block", "textures": T, "elements": els(
        box((0, 0, 2), (16, 16, 16), W, north="wardrobe"))})
    model("hotel_wardrobe_top", {"parent": "minecraft:block/block", "textures": T, "elements": els(
        box((0, 0, 2), (16, 12, 16), W, north="wardrobe_top"), box((-0.5, 12, 1), (16.5, 14, 16), W))})
    model("hotel_desk", {"parent": "minecraft:block/block", "textures": T, "elements": els(
        box((0, 12, 4), (16, 13, 16), W), box((1, 0, 5), (6, 12, 15), W, north="drawers"),
        box((14, 0, 5), (15, 12, 6), W), box((14, 0, 14), (15, 12, 15), W),
        box((9, 13, 11), (12, 15, 13), "brass"))})
    model("hotel_fireplace", dict({"parent": "minecraft:block/block", "textures": T, "elements": els(
        box((0, 0, 4), (16, 1, 16), "marble"),
        box((0, 1, 6), (3, 12, 16), "marble"), box((13, 1, 6), (16, 12, 16), "marble"),
        box((-1, 12, 5), (17, 15, 16), "marble"), box((3, 1, 14), (13, 12, 16), "soot"),
        box((4, 1, 9), (12, 3, 12), "logs"),
        ((4, 2, 10.5), (12, 11, 10.5), {"north": "fire", "south": "fire"}),
        ((8, 2, 7), (8, 11, 14), {"east": "fire", "west": "fire"}))}, **cut))
    piece_state("hotel_furniture", ["hotel_bed_0_1", "hotel_bed_1_1", "hotel_bed_0_0", "hotel_bed_1_0", "hotel_nightstand",
                                    "hotel_armchair", "hotel_wardrobe", "hotel_wardrobe_top", "hotel_desk", "hotel_fireplace"])
    # Paintings (and a mirror) in gilt frames, two blocks wide: half 0 the frame's right side as you face it.
    pmodels = []
    for n in range(ARTS + 1):
        for half in range(2):
            name = "hotel_painting_%d_%d" % (n, half)
            canvas = rf + ("hotel_mirror" if n == ARTS else "hotel_art_%d_%d" % (n, half))
            if n < ARTS:
                tex("hotel_art_%d_%d" % (n, half), art(n, half))
            g = "gilt"
            outer = box((0, 0.5, 14.5), (1.5, 15.5, 16), g) if half == 0 else box((14.5, 0.5, 14.5), (16, 15.5, 16), g)
            model(name, {"parent": "minecraft:block/block", "textures": {"particle": rf + "hotel_gilt", g: rf + "hotel_gilt", "canvas": canvas},
                         "elements": els(((0, 2, 15.5), (16, 14, 16), {"north": "canvas"}),
                                         box((0, 0.5, 14.5), (16, 2, 16), g), box((0, 14, 14.5), (16, 15.5, 16), g),
                                         outer)})
            pmodels.append(name)
    piece_state("hotel_painting", pmodels)
    # The fringed lamp on the nightstand.
    for on in ("on", "off"):
        b, sh = "brass", "shade"
        model("hotel_lamp_" + on, {"parent": "minecraft:block/block", "textures": {
            "particle": rf + "hotel_brass", b: rf + "hotel_brass", sh: rf + "hotel_shade_" + on, "bulb": rf + "pendant_bulb_" + on},
            # rf165: stood 4 px down into its block so it sits on the nightstand's top (12 px high).
            "elements": els(box((5.5, -4, 5.5), (10.5, -3, 10.5), b), box((6.5, -3, 6.5), (9.5, -1.5, 9.5), b),
                            box((7.5, -1.5, 7.5), (8.5, 3, 8.5), b, skip=("up", "down")),
                            box((4, 3, 4), (12, 8, 12), sh, skip=("down",)),
                            ((4.5, 3.01, 4.5), (11.5, 3.01, 11.5), {"down": "bulb"}),
                            box((3.5, 2, 3.5), (12.5, 3, 12.5), sh, skip=("up",)))})
    lamp("hotel_lamp", "hotel_lamp_on", "hotel_lamp_off")

    # ---- the Boiler Rooms' machine shops ----
    for name, fn in (("machine_paint", machine_paint), ("machine_steel", machine_steel), ("machine_dark", machine_dark),
                     ("machine_hazard", hazard), ("machine_saw_blade", saw_blade), ("machine_grinder_wheel", grinder_wheel),
                     ("machine_flywheel", flywheel), ("machine_tool_cabinet", tool_cabinet), ("machine_press_head", press_head)):
        tex(name, fn)
    M = {"particle": rf + "machine_paint", "paint": rf + "machine_paint", "steel": rf + "machine_steel", "dark": rf + "machine_dark",
         "hazard": rf + "machine_hazard", "blade": rf + "machine_saw_blade", "wheel": rf + "machine_grinder_wheel",
         "fly": rf + "machine_flywheel", "cabinet": rf + "machine_tool_cabinet", "head": rf + "machine_press_head",
         "plate": rf + "boiler_floor_4"}
    P, S, D = "paint", "steel", "dark"

    def mm(name, boxes, cutout=False):
        data = {"parent": "minecraft:block/block", "textures": M, "elements": els(*boxes)}
        if cutout:
            data.update(cut)
        model(name, data)
    mm("machine_lathe", [box((2, 0, 5), (4, 6, 11), P), box((12, 0, 5), (14, 6, 11), P), box((1, 6, 5), (15, 9, 11), S),
                         box((1, 9, 4), (6, 15, 12), P), box((6, 10, 6.5), (8, 14, 9.5), S), box((8, 11.5, 7.5), (13, 12.5, 8.5), S),
                         box((13, 9, 6), (15, 13, 10), P), box((3, 15, 6), (5, 16, 10), D)])
    mm("machine_drill", [box((2, 0, 2), (14, 2, 14), P), box((6.5, 2, 10), (9.5, 16, 13), S), box((4, 8, 2), (12, 9, 10), P),
                         box((7, 2, 10.5), (9, 8, 12.5), D)])
    mm("machine_drill_head", [box((6.5, 0, 10), (9.5, 4, 13), S), box((4, 4, 4), (12, 12, 14), P), box((5, 8, 13), (11, 14, 16), D),
                              box((7.5, 0, 7.5), (8.5, 4, 8.5), S, skip=("up",)), box((12, 7, 7.5), (16, 7.5, 8), S),
                              box((15, 6, 7), (16, 8.5, 8.5), D)])
    mm("machine_saw", [box((2, 0, 2), (14, 10, 14), P), box((1, 10, 1), (15, 12, 15), S),
                       ((7.75, 8, 3), (8.25, 16, 13), {"east": "blade", "west": "blade"}), box((1, 12, 1), (2.5, 14, 15), S)], True)
    mm("machine_press_die", [box((0, 0, 0), (16, 3, 16), D, up="plate"), box((3, 3, 3), (13, 4, 13), S),
                             box((0, 3, 6), (2, 32, 10), P), box((14, 3, 6), (16, 32, 10), P)])
    for active in (False, True):
        lo = -14 if active else 8
        mm("machine_press_ram_%s" % ("down" if active else "up"),
           [box((3, lo, 3), (13, 16, 13), S, down="dark"), box((2, lo, 2), (14, lo + 2, 14), D),
            box((0, -16, 6), (2, 16, 10), P), box((14, -16, 6), (16, 16, 10), P)])  # the posts reach down to a die or a belt (rf164)
    mm("machine_press_head", [box((0, 0, 0), (16, 16, 16), P, north="head", south="head", east="head", west="head")])
    mm("machine_grinder", [box((4, 0, 4), (12, 1, 12), P), box((6.5, 1, 6.5), (9.5, 9, 9.5), P), box((5, 9, 6), (11, 13, 10), P),
                           ((3, 8, 6), (5, 14, 10), {"east": "wheel", "west": "wheel", "up": "dark", "down": "dark", "north": "dark", "south": "dark"}),
                           ((11, 8, 6), (13, 14, 10), {"east": "wheel", "west": "wheel", "up": "dark", "down": "dark", "north": "dark", "south": "dark"}),
                           box((2.5, 11, 5.5), (5.5, 14.5, 10.5), D, skip=("down", "east", "west", "north")),
                           box((10.5, 11, 5.5), (13.5, 14.5, 10.5), D, skip=("down", "east", "west", "north"))], True)
    mm("machine_flywheel", [box((5, 0, 9), (11, 5, 14), P), box((6, 5, 9), (10, 9, 14), D),
                            ((0.5, 0, 7.5), (15.5, 15, 8.5), {"north": "fly", "south": "fly"}),
                            box((7, 6, 7), (9, 8, 9), S)], True)
    mm("machine_cabinet", [box((0, 0, 3), (16, 16, 16), "cabinet", up=P, down=P, east=P, west=P, south=P)])
    models = ["machine_lathe", "machine_drill", "machine_drill_head", "machine_saw", "machine_press_die", "machine_press_ram_up",
              "machine_press_head", "machine_grinder", "machine_flywheel", "machine_cabinet"]
    piece_state("machine", models, ("active", ("false", "true"),
                                    lambda val, v, m: "machine_press_ram_down" if v == 5 and val == "true" else m))

    # ---- the Mall's fittings ----
    for name, fn in (("mall_mannequin", mannequin), ("mall_arcade_side", arcade_side), ("mall_arcade_front", arcade_front),
                     ("mall_arcade_panel", arcade_panel), ("mall_arcade_screen_on", arcade_screen(True)),
                     ("mall_arcade_marquee", arcade_marquee),
                     ("mall_table", fc_table), ("mall_chair", fc_chair), ("mall_counter_glass", counter_glass),
                     ("mall_jewel", jewel), ("mall_horse", carousel_horse), ("mall_saddle", carousel_saddle), ("mall_payphone", payphone),
                     ("mall_handset", handset)):
        tex(name, fn)
    X = {"particle": rf + "mall_chrome", "chrome": rf + "mall_chrome", "plastic": rf + "mall_mannequin", "side": rf + "mall_arcade_side",
         "front": rf + "mall_arcade_front", "panel": rf + "mall_arcade_panel", "screen": rf + "mall_arcade_screen_on",
         "marquee": rf + "mall_arcade_marquee", "table": rf + "mall_table", "chair": rf + "mall_chair",
         "glass": rf + "mall_counter_glass", "jewel": rf + "mall_jewel", "horse": rf + "mall_horse", "saddle": rf + "mall_saddle",
         "brass": rf + "hotel_brass", "phone": rf + "mall_payphone", "handset": rf + "mall_handset", "wood": rf + "mall_tile_5"}
    C, PL = "chrome", "plastic"
    for n in range(4):
        tex("mall_garment_%d" % n, garment(n))
        X["garment%d" % n] = rf + "mall_garment_%d" % n

    def fx(name, boxes, rtype=None):
        data = {"parent": "minecraft:block/block", "textures": X, "elements": els(*boxes)}
        if rtype:
            data["render_type"] = rtype
        model(name, data)
    fx("mall_mannequin", [box((4, 0, 4), (12, 1, 12), C), box((7.5, 1, 7.5), (8.5, 3, 8.5), C, skip=("up", "down")),
                          box((5, 3, 6.5), (7.5, 14, 9.5), PL), box((8.5, 3, 6.5), (11, 14, 9.5), PL), box((4.5, 13, 6), (11.5, 16, 10), PL)])
    fx("mall_mannequin_top", [box((4.5, 0, 6), (11.5, 9, 10), PL), box((3, 0, 6.5), (4.5, 9, 9.5), PL), box((11.5, 0, 6.5), (13, 9, 9.5), PL),
                              box((7, 9, 7), (9, 10, 9), PL), box((5.5, 10, 5.5), (10.5, 15, 10.5), PL)])
    fx("mall_arcade", [box((1, 0, 2), (15, 16, 15), "side", north="front", up="side"),
                       box((1, 12, 0), (15, 14, 4), "side", up="panel", north="front")])
    for on in ("on",):          # the arcade's screen is always lit (its dark variant went unused, P14a)
        X["screen"] = rf + "mall_arcade_screen_" + on
        fx("mall_arcade_top_" + on, [box((1, 0, 4), (15, 10, 15), "side", north="screen"), box((1, 10, 2), (15, 14, 15), "side", north="marquee"),
                                     box((1, 0, 2), (2, 10, 4), "side"), box((14, 0, 2), (15, 10, 4), "side")])
    X["screen"] = rf + "mall_arcade_screen_on"
    fx("mall_table", [box((4, 0, 4), (12, 1, 12), C), box((7, 1, 7), (9, 11, 9), C, skip=("up", "down")), box((1, 11, 1), (15, 12, 15), "table")])
    fx("mall_chair", [box((3, 0, 3), (4, 7, 4), C), box((12, 0, 3), (13, 7, 4), C), box((3, 0, 12), (4, 7, 13), C), box((12, 0, 12), (13, 7, 13), C),
                      box((3, 7, 3), (13, 8, 13), "chair"), box((3, 8, 12), (13, 16, 13), "chair")])
    fx("mall_rack", [box((0.5, 0, 6), (1.5, 15, 10), C), box((14.5, 0, 6), (15.5, 15, 10), C), box((0, 14, 7.5), (16, 15, 8.5), C),
                     box((0, 0, 5), (2, 1, 11), C), box((14, 0, 5), (16, 1, 11), C)]
       + [b for i, bx in enumerate((2, 5, 8, 11)) for b in (
           box((bx + 1, 13.5, 7.75), (bx + 1.5, 14, 8.25), C),  # the hanger's hook
           box((bx, 10.5, 6.5), (bx + 2.5, 13.5, 9.5), "garment%d" % i),  # shoulders
           box((bx, 3.5, 5.5), (bx + 2.5, 10.5, 10.5), "garment%d" % i))])  # the body, wider
    fx("mall_counter", [box((0, 0, 2), (16, 4, 14), "wood"), ((0, 4, 2), (16, 14, 14), {d: "glass" for d in ("north", "south", "east", "west")}),
                        box((0, 14, 2), (16, 15, 14), C), box((3, 4, 5), (6, 5.5, 8), "jewel"), box((9, 4, 7), (13, 5, 10), "jewel")],
       "minecraft:translucent")
    fx("mall_horse", [box((7.5, 0, 7.5), (8.5, 32, 8.5), "brass", skip=("down",)),
                      box((5, 7, 2), (11, 13, 14), "horse"),  # the barrel
                      box((5.5, 11, -1), (10.5, 19, 4), "horse"),  # the neck, rearing
                      box((6, 16, -5), (10, 20, -1), "horse"),  # the head
                      box((7, 18, 2), (9, 20, 4), "saddle"),  # the mane's crest
                      box((5, 1, 1), (7, 7, 3.5), "horse"), box((9, 3, 0), (11, 9, 2.5), "horse"),  # forelegs, one raised
                      box((5, 0, 11.5), (7, 7, 14), "horse"), box((9, 0, 11.5), (11, 7, 14), "horse"),
                      box((7, 8, 14), (9, 12, 17), "saddle"),  # the tail
                      box((4.5, 12.5, 5), (11.5, 14, 11), "saddle")])
    fx("mall_payphone", [box((4, 2, 12), (12, 15, 16), "phone", up="phone"), box((3, 7, 11), (4.5, 13, 13), "handset"),
                         box((4, 15, 11), (12, 16, 16), C)])
    piece_state("mall_fixture", ["mall_mannequin", "mall_mannequin_top", "mall_arcade", "mall_arcade_top_on", "mall_table", "mall_chair",
                                 "mall_rack", "mall_counter", "mall_horse", "mall_payphone"])



# ---- rf164: the Boiler Rooms' processing plants ------------------------------------------------------------

def quarry_tile(x, y):
    """Red quarry tile, wet, in dark grout; the stains never quite come out."""
    if x % 8 == 0 or y % 8 == 0:
        return shade((44, 30, 26), 0.9 + 0.1 * h(x, y, 700))
    c = shade((128, 54, 40), 0.82 + 0.1 * h(x // 8, y // 8, 701) + 0.06 * h(x, y, 702))
    if h(x // 3 + 5, y // 3, 703) > 0.8:
        c = mix(c, (62, 18, 16), 0.45)  # old stain
    if (x + y) % 8 == 3 and x % 8 in (2, 3):
        c = shade(c, 1.25)  # the wet catching the light
    return c


def drip_gutter(x, y):
    """A steel drain channel down the middle of the tiles, under the rail: slotted, dark with what drains into it."""
    if 3 <= x <= 12:
        if x in (3, 12):
            return shade((90, 94, 96), 0.95)
        if y % 3 == 0:
            return shade((120, 124, 126), 0.9 + 0.1 * h(x, y, 704))
        return shade((40, 10, 10), 0.8 + 0.3 * h(x, y, 705))
    return quarry_tile(x, y)


def belt_frame(frame):
    """Black rubber belt, a cleat every four rows; frame k is moved k rows on, so the cleats run toward the top."""
    def fn(x, y):
        c = shade((34, 32, 32), 0.85 + 0.15 * h(x, y, 706))
        if (y + frame) % 4 == 0:
            c = shade((58, 56, 54), 1.0)
        if x in (0, 15):
            c = shade((22, 22, 22), 1.0)
        if h(x, (y + frame) % 16, 707) > 0.94:
            c = mix(c, (88, 26, 22), 0.6)  # it gets on the belt
        return c
    return fn


def line_frame(x, y):
    """Galvanised steel side rails, bolted; rollers showing under them."""
    c = shade((150, 156, 158), 0.84 + 0.1 * h(x, y // 3, 708))
    if y in (0, 15):
        return shade(c, 0.75)
    if x % 8 == 4 and y in (3, 12):
        return shade((80, 84, 86), 1.0)
    return c


def hatch_steel(x, y):
    c = shade((70, 74, 76), 0.85 + 0.1 * h(x, y, 709))
    if x in (0, 15) or y in (0, 15):
        return shade(c, 0.75)
    if (x in (2, 13)) and y % 4 == 2:
        return shade((92, 96, 98), 1.0)
    return c


def hatch_mouth(x, y):
    """The hatch the line ends in: a black square hole hung with heavy rubber flaps."""
    if x < 2 or x > 13 or y < 2 or y > 13:
        return hazard(x, y) if y < 2 else hatch_steel(x, y)
    if x % 3 == 2:
        return (6, 6, 6, 255)
    return shade((26, 26, 28), 0.8 + 0.25 * h(x // 3, y, 710))


def i_beam(x, y):
    return shade((120, 126, 128), 0.8 + 0.12 * h(x, y // 4, 711) + (0.08 if y % 8 == 0 else 0))


def wrap(x, y):
    """Clouded plastic drawn tight over something pale; twine bands; it has been here a while."""
    base = shade((214, 196, 190), 0.85 + 0.1 * h(x // 2, y, 712))
    under = h(x // 3, y // 4, 713)
    if under > 0.6:
        base = mix(base, (176, 120, 116), 0.35)  # what shows through
    if (x + 2 * y) % 11 == 0:
        base = shade(base, 1.12)  # a crease catching the light
    if y in (4, 11):
        base = shade((150, 126, 88), 0.9 + 0.1 * h(x, y, 714))  # twine
    return base


def form_stain(x, y):
    c = wrap(x, y)
    if y > 9 and h(x, y // 2, 715) > 0.45:
        c = mix(c, (92, 24, 22), 0.55 + 0.1 * (y - 10) / 6)
    return c


def curtain(x, y):
    """Strip curtain: overlapping clear PVC strips, fogged and grimed at the bottom."""
    if x % 4 == 3:
        return (60, 66, 64, 170)
    a = 92 + (40 if y > 12 else 0) + int(20 * h(x, y, 716))
    tint = (186, 206, 200) if y < 13 else (130, 120, 104)
    return tint + (a,)


def vat_side(x, y):
    c = shade((156, 160, 160), 0.84 + 0.1 * h(x, y // 5, 717))
    if y in (0, 1, 14, 15):
        return shade(c, 0.8)
    if y > 9 and h(x, y, 718) > 0.8:
        return mix(c, (110, 60, 50), 0.5)  # boiled over
    return c


def vat_top(x, y):
    """The vat's rim round a broth that should not be that colour; fat on it, a bubble."""
    if x < 1 or x > 14 or y < 1 or y > 14:
        return vat_side(x, 8)
    c = shade((176, 128, 118), 0.85 + 0.12 * h(x // 2, y // 2, 719))
    if h(x, y, 720) > 0.88:
        c = shade((232, 216, 180), 1.0)
    if (x - 6) ** 2 + (y - 9) ** 2 < 3:
        c = shade(c, 1.2)
    return c


def chute(x, y):
    c = hatch_steel(x, y)
    if y < 3:
        return hazard(x, y)
    if x in (3, 12) and y % 4 == 1:
        return shade((128, 130, 130), 1.0)
    return c


def chute_mouth(x, y):
    if 2 <= x <= 13 and 2 <= y <= 13:
        return (8, 6, 6, 255) if (x + y) % 5 else (34, 12, 12, 255)
    return hatch_steel(x, y)


def flesh(x, y):
    """The lump's skin: pale grey-pink, too smooth, faintly veined."""
    c = shade((198, 168, 164), 0.88 + 0.08 * h(x // 2, y // 2, 721))
    if (x * 3 + y * 5 + int(4 * h(x // 4, y // 4, 722))) % 13 == 0:
        c = mix(c, (128, 92, 140), 0.5)  # a vein
    return c


def cut_face(x, y):
    """Where the saw went through: marbled, red and white, and something in the middle that looks back."""
    if (x - 7.5) ** 2 + (y - 7.5) ** 2 < 4:
        return (20, 14, 16, 255)
    c = (168, 40, 44)
    if h(x // 2 + y // 3, y, 723) > 0.6:
        c = (236, 222, 214)
    return shade(c, 0.88 + 0.1 * h(x, y, 724))


def brick_goods(x, y):
    c = shade((182, 130, 126), 0.86 + 0.08 * h(x, y, 725))
    if y % 5 == 0:
        return shade(c, 0.82)  # the press's ribs
    return c


def brick_top(x, y):
    """The press stamps every brick with the same mark: a circle with a line through it."""
    c = brick_goods(x, y + 1)
    d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
    if 3.5 < d < 4.7 or abs(x - y) < 1 and d < 4.7:
        return shade(c, 0.7)
    return c


def paper(x, y):
    """Butcher paper, folded and taped, tied with twine both ways."""
    c = shade((228, 220, 204), 0.88 + 0.08 * h(x, y // 2, 726))
    if x in (7, 8) or y in (7, 8):
        return shade((150, 126, 88), 0.9 + 0.1 * h(x, y, 727))
    if (x + y) % 9 == 0:
        return shade(c, 0.92)
    if h(x // 2, y // 2, 728) > 0.93:
        return mix(c, (140, 60, 50), 0.4)  # seeping through
    return c


def orb(x, y):
    """Milky, faintly opalescent, with a dark smudge on one side that is always facing you."""
    c = shade((226, 228, 222), 0.86 + 0.1 * h(x, y, 729))
    if (x + y) % 6 == 0:
        c = mix(c, (190, 210, 230), 0.4)
    if (x - 9) ** 2 + (y - 7) ** 2 < 4:
        c = mix(c, (60, 70, 66), 0.7)
    return c


def tin(x, y):
    c = shade((176, 180, 182), 0.82 + 0.1 * h(x, y // 6, 730))
    if y in (0, 1, 14, 15):
        return shade(c, 0.75)  # the rolled rims
    return c


def tin_top(x, y):
    d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
    c = tin(x, 7)
    if 5.5 < d < 6.5 or 2.5 < d < 3.2:
        return shade(c, 0.78)
    return c


def label(x, y):
    """The label: cream paper, a single drawn eye, no words at all."""
    if y < 3 or y > 12:
        return tin(x, y)
    c = shade((222, 208, 170), 0.92 + 0.06 * h(x, y, 731))
    ex = (x - 7.5) / 4.5
    ey = (y - 7.5) / 2.5
    if abs(ex * ex + ey * ey - 1) < 0.35:
        return (60, 40, 34, 255)
    if (x - 7.5) ** 2 + (y - 7.5) ** 2 < 2.5:
        return (120, 20, 24, 255)
    return c


def rf164_assets():
    cut = {"render_type": "minecraft:cutout"}
    for name, fn in (("line_frame", line_frame), ("line_hatch", hatch_steel), ("line_hatch_mouth", hatch_mouth),
                     ("line_beam", i_beam), ("line_wrap", wrap), ("line_wrap_stained", form_stain), ("line_curtain", curtain),
                     ("line_vat", vat_side), ("line_vat_top", vat_top), ("line_chute", chute), ("line_chute_mouth", chute_mouth),
                     ("goods_flesh", flesh), ("goods_cut", cut_face), ("goods_brick", brick_goods), ("goods_brick_top", brick_top),
                     ("goods_paper", paper), ("goods_orb", orb), ("goods_tin", tin), ("goods_tin_top", tin_top), ("goods_label", label)):
        tex(name, fn)
    # The belt runs: four frames, each a row on from the last (north is the texture's top, the way a belt facing north runs).
    frames = [belt_frame(k) for k in range(4)]
    png(os.path.join(TEX, "line_belt.png"), [frames[y // 16](x, y % 16) for y in range(64) for x in range(16)], 16, 64)
    with open(os.path.join(TEX, "line_belt.png.mcmeta"), "w") as f:
        f.write('{\n  "animation": {\n    "frametime": 1\n  }\n}\n')
    L = {"particle": rf + "line_frame", "frame": rf + "line_frame", "belt": rf + "line_belt", "dark": rf + "machine_dark",
         "steel": rf + "machine_steel", "blade": rf + "machine_saw_blade", "paint": rf + "machine_paint", "hatch": rf + "line_hatch",
         "mouth": rf + "line_hatch_mouth", "hazard": rf + "machine_hazard", "beam": rf + "line_beam", "wrap": rf + "line_wrap",
         "stained": rf + "line_wrap_stained", "curtain": rf + "line_curtain", "vat": rf + "line_vat", "vat_top": rf + "line_vat_top",
         "chute": rf + "line_chute", "chute_mouth": rf + "line_chute_mouth"}
    F, D, S = "frame", "dark", "steel"

    def lm(name, boxes, rtype=None):
        data = {"parent": "minecraft:block/block", "textures": L, "elements": els(*boxes)}
        if rtype:
            data["render_type"] = rtype
        model(name, data)
    belt = [box((0, 0, 1), (2, 13, 3), D), box((14, 0, 1), (16, 13, 3), D), box((0, 0, 13), (2, 13, 15), D), box((14, 0, 13), (16, 13, 15), D),
            box((0, 11, 0), (2, 16, 16), F), box((14, 11, 0), (16, 16, 16), F),
            box((2, 11, 0), (14, 15, 16), D, up="belt")]
    lm("line_belt", belt)
    # The band saw: its blade comes down through the line, a hood over it, a column up the side to the wheel housing.
    lm("line_blade", belt + [((7.9, 15, 3), (8.1, 30, 13), {"east": "blade", "west": "blade"}),
                             box((5, 28, 2), (11, 32, 14), "paint"), box((13, 15, 5), (16, 32, 11), "paint"),
                             box((11, 29, 6), (13, 31, 10), S)], "minecraft:cutout")
    # The hatch: a steel housing two high with the line running into its mouth (on the side the goods come from).
    lm("line_end", [box((0, 0, 0), (16, 16, 16), "hatch", south="hatch")])
    lm("line_end_top", [box((0, 0, 0), (16, 16, 16), "hatch", south="mouth")])
    lm("line_rail", [box((5, 15, 0), (11, 16, 16), "beam"), box((7.5, 12, 0), (8.5, 15, 16), "beam"), box((5.5, 11, 0), (10.5, 12, 16), "beam"),
                     box((6.5, 16, 7), (9.5, 32, 9), D)])
    # A wrapped form on its hook: trolley wheels on the rail's flange, the hook, shoulders; the lower half drips.
    lm("line_form", [box((6.5, 27, 6.5), (9.5, 29, 9.5), S), box((7.5, 10, 7.5), (8.5, 27, 8.5), S),
                     box((6, 8, 6), (10, 11, 10), "wrap"), box((4, 0, 5), (12, 8, 11), "wrap"), box((3.5, 2, 5.5), (4, 7, 10.5), "wrap")])
    lm("line_form_low", [box((4, 6, 5), (12, 16, 11), "wrap"), box((4.5, 0, 5.5), (11.5, 6, 10.5), "stained"),
                         box((5.5, -5, 6.5), (10.5, 0, 9.5), "stained")])
    lm("line_curtain", [((0, 0, 7.5), (16, 16, 8.5), {"north": "curtain", "south": "curtain"}),
                        box((0, 15, 7), (16, 16, 9), S)], "minecraft:translucent")
    lm("line_vat", [box((1, 0, 1), (15, 14, 15), "vat", up="vat_top"), box((0, 12, 0), (16, 14, 16), "vat", up="vat_top", skip=("down",)),
                    box((-1, 6, 7), (1, 8, 9), S)])
    lm("line_chute", [box((3, -2, 3), (13, 16, 13), "chute", down="chute_mouth"), box((2, -2, 2), (14, 0, 14), "hazard", down="chute_mouth")])
    piece_state("process_line", ["line_belt", "line_blade", "line_end", "line_end_top", "line_rail", "line_form", "line_form_low",
                                 "line_curtain", "line_vat", "line_chute"])

    G = {"particle": rf + "goods_flesh", "flesh": rf + "goods_flesh", "cut": rf + "goods_cut", "brick": rf + "goods_brick",
         "brick_top": rf + "goods_brick_top", "paper": rf + "goods_paper", "orb": rf + "goods_orb", "tin": rf + "goods_tin",
         "tin_top": rf + "goods_tin_top", "label": rf + "goods_label", "dark": rf + "machine_dark"}

    def gm(name, boxes):
        model(name, {"parent": "minecraft:block/block", "textures": G, "elements": els(*boxes)})
    gm("goods_lump", [box((3, -1, 3), (13, 6, 13), "flesh"), box((4.5, 6, 4), (11, 8.5, 11), "flesh"), box((10, -1, 9), (14, 3, 13), "flesh")])
    gm("goods_halved", [box((2, -1, 4), (7.5, 4, 12), "flesh", east="cut"), box((8.5, -1, 4), (14, 4, 12), "flesh", west="cut")])
    gm("goods_brick", [box((3, -1, 4), (13, 4, 12), "brick", up="brick_top")])
    parcels = []
    for i, (x0, z0) in enumerate(((1, 1), (8.5, 1.5), (1.5, 8.5), (8.5, 8.5))):
        parcels.append(box((x0, 0, z0), (x0 + 6.5, 6.5, z0 + 6.5), "paper"))
    parcels += [box((2, 6.5, 2), (8.5, 13, 8.5), "paper"), box((8, 6.5, 7.5), (14.5, 13, 14), "paper")]
    gm("goods_parcels", parcels)
    gm("goods_orb", [box((4, -1, 4), (12, 7, 12), "orb"), box((5, 7, 5), (11, 8, 11), "orb"), box((3, 0, 5), (4, 6, 11), "orb"),
                     box((12, 0, 5), (13, 6, 11), "orb")])
    gm("goods_tin", [box((5, -1, 5), (11, 6, 11), "tin", up="tin_top", down="tin_top")])
    tins = [box((1, 0, 1), (15, 1, 15), "dark")]
    for x0 in (1.5, 8.5):
        for z0 in (1.5, 8.5):
            tins.append(box((x0, 1, z0), (x0 + 6, 7.5, z0 + 6), "label", up="tin_top", down="tin_top"))
            tins.append(box((x0, 7.5, z0), (x0 + 6, 14, z0 + 6), "label", up="tin_top", down="tin_top"))
    gm("goods_labelled", tins)
    names = ["goods_lump", "goods_halved", "goods_brick", "goods_parcels", "goods_orb", "goods_tin", "goods_labelled"]
    state("line_goods", {"variants": {"variant=%d" % v: {"model": rf + names[min(v, len(names) - 1)]} for v in range(10)}})



# ---- rf165: hotel guest room doors ----------------------------------------------------------------------

DIGITS = {"0": ["111", "101", "101", "101", "111"], "1": ["010", "110", "010", "010", "111"],
          "2": ["111", "001", "111", "100", "111"], "3": ["111", "001", "011", "001", "111"],
          "4": ["101", "101", "111", "001", "001"], "6": ["111", "100", "111", "101", "111"],
          "7": ["111", "001", "010", "010", "010"], "8": ["111", "101", "111", "101", "111"]}
ROOM_NUMBERS = ("217", "408", "113", "000")
DOOR_WALNUT = (88, 52, 30)


def room_door(upper, number=None):
    """A guest room door half: walnut, a raised and fielded panel; the upper half a brass plate with the room's
    number over a spyhole."""
    def fn(x, y):
        c = shade(DOOR_WALNUT, 0.84 + 0.08 * h(x, y // 6, 740) + 0.05 * h(x, y, 741))
        inner = 3 <= x <= 12 and (4 <= y <= 15 if upper else 0 <= y <= 12)
        edge = (x in (3, 12) and (4 <= y <= 15 if upper else 0 <= y <= 12)) or (y == (4 if upper else 12) and 3 <= x <= 12)
        if edge:
            c = shade(c, 1.15 if x == 3 or y == 4 else 0.7)
        elif inner and (x in (4, 11) or y in ((5,) if upper else (11,))):
            c = shade(c, 0.88)  # the panel's bevel
        if upper and number is not None:
            if 2 <= x <= 13 and 7 <= y <= 13:
                if x in (2, 13) or y in (7, 13):
                    return shade(brass(x, y), 0.85)
                txt = ROOM_NUMBERS[number]
                for i, ch in enumerate(txt):
                    gx, gy = x - (3 + 4 * i), y - 8
                    if 0 <= gx < 3 and 0 <= gy < 5 and DIGITS[ch][gy][gx] == "1":
                        return (34, 24, 14, 255)
                return brass(x, y)
            if 7 <= x <= 8 and 3 <= y <= 4:
                return (14, 12, 10, 255) if (x, y) == (7, 4) else shade(brass(x, y), 0.9)  # the spyhole
        return c
    return fn


def dnd_card(x, y):
    """A do-not-disturb card: cream, a red band, a hole for the handle; the words worn off."""
    if (x - 7.5) ** 2 + (y - 2.5) ** 2 < 2.5:
        return (0, 0, 0, 0)
    if 6 <= y <= 8:
        return shade((150, 30, 34), 0.95 + 0.05 * h(x, y, 742))
    c = shade((226, 214, 186), 0.92 + 0.06 * h(x, y, 743))
    if y in (10, 12) and 3 <= x <= 12 and h(x, y, 744) > 0.3:
        return shade(c, 0.75)
    return c


def rf165_assets():
    tex("hotel_room_door_lower", room_door(False))
    tex("hotel_room_door_edge", lambda x, y: shade(DOOR_WALNUT, 0.78 + 0.08 * h(x, y // 4, 745)))
    tex("hotel_dnd_card", dnd_card)
    for n in range(4):
        tex("hotel_room_door_upper_%d" % n, room_door(True, n))
    T = {"particle": rf + "hotel_room_door_lower", "lower": rf + "hotel_room_door_lower", "edge": rf + "hotel_room_door_edge",
         "brass": rf + "hotel_brass", "card": rf + "hotel_dnd_card"}
    E, B = "edge", "brass"
    # Built hinged at z 0 (model a) or z 16 (model b), the leaf against x 0..3 as a door facing east shuts.
    for ab in ("a", "b"):
        def z(a0, a1):
            return (a0, a1) if ab == "a" else (16 - a1, 16 - a0)
        hz0, hz1 = z(11.5, 14.5)
        lever0, lever1 = z(9.5, 14)
        for tag in (False, True):
            parts = [box((0, 0, 0), (3, 16, 16), E, west="lower", east="lower"),
                     box((-0.5, 12, hz0), (0, 15, hz1), B), box((3, 12, hz0), (3.5, 15, hz1), B),
                     box((-1.5, 13, lever0), (-0.5, 14, lever1), B), box((3.5, 13, lever0), (4.5, 14, lever1), B)]
            hinge = 0.5 if ab == "a" else 15
            parts += [box((0.5, 2, hinge - 0.5), (2.5, 5, hinge + 0.5), B), box((0.5, 11, hinge - 0.5), (2.5, 14, hinge + 0.5), B)]
            if tag:
                c0, c1 = z(10, 14)
                parts.append(((-1.75, 6, c0), (-1.5, 13.5, c1), {"west": "card", "east": "card"}))
            data = {"parent": "minecraft:block/block", "textures": T, "elements": els(*parts), "render_type": "minecraft:cutout"}
            model("hotel_room_door_lower_%s%s" % (ab, "_tag" if tag else ""), data)
        for n in range(4):
            Tn = dict(T, upper=rf + "hotel_room_door_upper_%d" % n)
            hinge = 0.5 if ab == "a" else 15
            parts = [box((0, 0, 0), (3, 16, 16), E, west="upper", east="upper"),
                     box((0.5, 8, hinge - 0.5), (2.5, 11, hinge + 0.5), B)]
            model("hotel_room_door_upper_%s_%d" % (ab, n), {"parent": "minecraft:block/block", "textures": Tn, "elements": els(*parts)})
    # The blockstate, worked out the way DoorBlock shapes itself: open, the leaf turns about its hinge.
    cw = {"north": "east", "east": "south", "south": "west", "west": "north"}
    ccw = {v: k for k, v in cw.items()}
    opp = {"north": "south", "south": "north", "east": "west", "west": "east"}
    rot = {"east": 0, "south": 90, "west": 180, "north": 270}
    variants = {}
    for f in FACINGS:
        for hinge in ("left", "right"):
            for open_ in (False, True):
                d = f if not open_ else (ccw[f] if hinge == "right" else cw[f])
                corner = {opp[f], ccw[f] if hinge == "left" else cw[f]}
                a_corner = {"west", "north"}
                for _ in range(rot[d] // 90):
                    a_corner = {cw[s] for s in a_corner}
                ab = "a" if a_corner == corner else "b"
                for n in range(4):
                    for tag in (False, True):
                        for half in ("lower", "upper"):
                            m = "hotel_room_door_lower_%s%s" % (ab, "_tag" if tag else "") if half == "lower" else "hotel_room_door_upper_%s_%d" % (ab, n)
                            v = {"model": rf + m}
                            if rot[d]:
                                v["y"] = rot[d]
                            key = "facing=%s,half=%s,hinge=%s,number=%d,open=%s,tag=%s" % (f, half, hinge, n, str(open_).lower(), str(tag).lower())
                            variants[key] = v
    state("hotel_room_door", {"variants": variants})


# ---- rf172: the Hotel's lobbies, lounges, atriums and dumbwaiters ---------------------------------------

def dumbwaiter_front(x, y):
    """A dumbwaiter's hatch: a brass frame, a walnut sliding panel with a pull, a call button and a little card."""
    if x in (1, 14) or y in (2, 13):
        return shade(brass(x, y), 0.95)
    if 2 <= x <= 13 and 3 <= y <= 12:
        c = shade(DOOR_WALNUT, 0.84 + 0.08 * h(x, y // 3, 770))
        if y % 3 == 0:
            c = shade(c, 0.8)  # the slats of the roll-up panel
        if 6 <= x <= 9 and y == 11:
            return brass(x, y)
        return c
    if y == 0 or y == 15 or x == 0 or x == 15:
        return hotel_wall(0)(x, y)
    if 13 < y and 6 <= x <= 9:
        return brass(x, y)
    return hotel_wall(0)(x, y)


def dumbwaiter_shaft(x, y):
    """rf661: inside the dumbwaiter's shaft, unpainted boards gone dark with kitchen soot, two steel guide rails up them."""
    c = shade((70, 48, 32), 0.7 + 0.12 * h(x // 4, y // 5, 790) + 0.05 * h(x, y, 791))
    if x % 4 == 3:
        c = shade(c, 0.7)  # the gaps between the boards
    if x in (2, 13):
        return shade((128, 130, 132), 0.8 + 0.12 * h(x, y, 792))
    if x in (1, 3, 12, 14):
        return shade((60, 62, 66), 0.9)
    return c


def dumbwaiter_rope(x, y):
    """Hemp rope, twisted: diagonal strands."""
    return shade((168, 138, 92), 0.8 + 0.18 * ((x + y) % 4 == 0) + 0.06 * h(x, y, 793))


def frond(x, y):
    """A palm frond seen flat: a midrib up the middle, leaflets either side, browning at the tips."""
    import math
    mid = 7.5 + 1.5 * math.sin(y / 5)
    if abs(x - mid) < 0.8:
        return shade((96, 110, 54), 0.9)
    if (int(abs(x - mid)) + y) % 3 == 0 and abs(x - mid) < 7 - 0.25 * max(0, 8 - y):
        green = (62, 104, 46) if h(x, y, 771) > 0.3 else (130, 112, 60)
        return shade(green, 0.8 + 0.2 * h(x, y, 772))
    return (0, 0, 0, 0)


def leather(x, y):
    c = shade((106, 64, 36), 0.84 + 0.1 * h(x, y, 773))
    if y in (0, 15) or x in (0, 15):
        return shade(c, 0.7)
    if y in (5, 10):
        return shade((60, 40, 26), 0.9)  # straps
    return c


def pigeonholes(x, y):
    """Walnut pigeonholes, a brass key on a fob hanging in most of them."""
    if x % 4 == 0 or y % 4 == 0:
        return shade(DOOR_WALNUT, 0.95 + 0.05 * h(x, y, 774))
    if h(x // 4, y // 4, 775) > 0.25 and x % 4 == 2:
        if y % 4 == 1:
            return brass(x, y)
        return shade((150, 30, 34), 0.9)  # the fob
    return (22, 16, 12, 255)


def ledger(x, y):
    if x in (7, 8):
        return (90, 70, 50, 255)
    if y % 3 == 1 and 2 <= (x % 8) <= 6:
        return (90, 84, 76, 255)
    return shade((226, 216, 190), 0.94 + 0.05 * h(x, y, 776))


def desk_front(x, y):
    """The reception desk's front: walnut, two fielded panels, a brass kick plate."""
    c = shade(DOOR_WALNUT, 0.84 + 0.08 * h(x, y // 5, 777))
    if y >= 13:
        return brass(x, y)
    if y in (1, 11) and 1 <= x <= 14 or x in (1, 14) and 1 <= y <= 11:
        return shade(c, 0.72 if y == 11 or x == 14 else 1.15)
    return c


def rf172_assets():
    for name, fn in (("hotel_dumbwaiter", dumbwaiter_front), ("hotel_dumbwaiter_shaft", dumbwaiter_shaft),
                     ("hotel_dumbwaiter_rope", dumbwaiter_rope), ("hotel_frond", frond), ("hotel_leather", leather),
                     ("hotel_pigeonholes", pigeonholes), ("hotel_ledger", ledger), ("hotel_desk_front", desk_front)):
        tex(name, fn)
    T = {"particle": rf + "hotel_walnut", "wood": rf + "hotel_walnut", "paper": rf + "hotel_wall_0", "front": rf + "hotel_dumbwaiter",
         "brass": rf + "hotel_brass", "dark": rf + "machine_dark", "silver": rf + "machine_steel", "marble": rf + "hotel_marble",
         "desk": rf + "hotel_desk_front", "keys": rf + "hotel_pigeonholes", "ledger": rf + "hotel_ledger", "velvet": rf + "hotel_tufted",
         "seat": rf + "hotel_velvet", "frond": rf + "hotel_frond", "leather": rf + "hotel_leather", "pot": rf + "hotel_marble",
         "rope": rf + "hotel_tufted", "carpet": rf + "hotel_carpet_0", "shaft": rf + "hotel_dumbwaiter_shaft",
         "hemp": rf + "hotel_dumbwaiter_rope"}
    B, W = "brass", "wood"

    def hm(name, boxes, cutout=False):
        data = {"parent": "minecraft:block/block", "textures": T, "elements": els(*boxes)}
        if cutout:
            data["render_type"] = "minecraft:cutout"
        model(name, data)
    # The dumbwaiter: the wall block itself, its hatch on the north face; open, the shaft behind with the car in it.
    def dumbwaiter_inside():
        """rf661 (Jams: the open hatch showed bare wallpaper; the old shaft box had only outward faces, so from the
        hatch you looked straight through it). The hole is x 2-14, y 3-13, the shaft runs back to z 15. Its walls are
        thin panels showing only their inner face: sooty boards and guide rails at the back, dark sides and top. In it
        the car: a board floor, a shelf across the middle, corner posts and a crossbar; under the shelf the covered
        tray, on it a stack of plates and a teapot; the hemp rope runs up from the crossbar to a pulley in the top
        of the shaft, the counterweight's rope down the back."""
        D, S = "dark", "silver"
        # rf673 (Jams: the back could be seen through): the shaft is closed on all six sides, the floor too (looking
        # down past the car you saw out through the empty floor), and each wall is a whole slab, faces both ways.
        return [box((2, 3, 14.5), (14, 13, 15.5), "shaft"),
                box((1.5, 3, 1), (2.5, 13, 15.5), D), box((13.5, 3, 1), (14.5, 13, 15.5), D),
                box((1.5, 12.5, 1), (14.5, 13.5, 15.5), D), box((1.5, 2.5, 1), (14.5, 3, 15.5), D),
                # The car: floor, posts at its four corners, the shelf, the crossbar its rope hangs from.
                box((2.5, 3, 1.5), (13.5, 4, 14.5), W, skip=("down",)),
                box((2.5, 4, 1.5), (3.5, 10, 2.5), W), box((12.5, 4, 1.5), (13.5, 10, 2.5), W),
                box((2.5, 4, 13.5), (3.5, 10, 14.5), W), box((12.5, 4, 13.5), (13.5, 10, 14.5), W),
                box((3.5, 7, 2), (12.5, 7.75, 14), W),
                box((2.5, 10, 1.5), (13.5, 10.75, 2.5), W), box((2.5, 10, 13.5), (13.5, 10.75, 14.5), W),
                box((7.25, 10, 2.5), (8.75, 10.75, 13.5), W),
                # Under the shelf, the covered tray.
                box((4, 4, 4), (12, 4.5, 11), S), box((5.5, 4.5, 5), (10.5, 6, 10), S), box((7.5, 6, 7), (8.5, 6.5, 8), S),
                # On the shelf, plates and a teapot.
                box((4.5, 7.75, 5), (8, 8.75, 9), "marble"),
                box((9, 7.75, 6), (11.5, 9.5, 9), B), box((11.5, 8.5, 7), (12.25, 9, 7.75), B), box((9.75, 9.5, 7), (10.75, 10, 8), B),
                # The rope up to the pulley, the pulley on its axle, the counterweight's rope down the back.
                box((7.5, 10.75, 7.5), (8.5, 11.5, 8.5), "hemp"), box((7.75, 11.5, 7.75), (8.25, 12.5, 8.25), "hemp"),
                box((6.5, 11.5, 7), (9.5, 12.5, 9), D), box((7.75, 11.75, 6.5), (8.25, 12.25, 9.5), S),
                box((10.5, 3, 13.75), (11, 12.5, 14.25), "hemp")]

    hm("hotel_dumbwaiter", [box((0, 0, 0), (16, 16, 16), "paper", north="front")])
    hm("hotel_dumbwaiter_open", [box((0, 0, 0), (16, 16, 16), "paper", skip=("north",)),
                                box((0, 0, 0), (16, 3, 1), "paper"), box((0, 13, 0), (16, 16, 1), "paper"),
                                box((0, 3, 0), (2, 13, 1), "paper"), box((14, 3, 0), (16, 13, 1), "paper"),
                                box((1, 2, -0.5), (15, 3, 0.5), B), box((1, 13, -0.5), (15, 14, 0.5), B),
                                box((1, 3, -0.5), (2, 13, 0.5), B), box((14, 3, -0.5), (15, 13, 0.5), B),
                                *dumbwaiter_inside()])
    # The reception desk: walnut front (the north face), a marble top proud of it; with the bell and the register.
    desk = [box((0, 0, 1.5), (16, 14, 16), W, north="desk"), box((0, 14, 0), (16, 16, 16), "marble")]
    hm("hotel_reception", desk)
    hm("hotel_reception_bell", desk + [box((5, 16, 6), (8, 16.5, 9), B), box((5.5, 16.5, 6.5), (7.5, 18, 8.5), B),
                                  box((6.25, 18, 7.25), (6.75, 18.75, 7.75), B),
                                  box((9, 16, 4), (15, 16.75, 12), "ledger", north=W, south=W, east=W, west=W)])
    hm("hotel_keys", [box((0, 0, 13), (16, 16, 16), W, north="keys")])
    # A settee section: velvet seat and back, walnut rail and feet (rows of them make a sofa).
    hm("hotel_settee", [box((1, 0, 3), (2.5, 3, 4.5), W), box((13.5, 0, 3), (15, 3, 4.5), W), box((1, 0, 13), (2.5, 3, 14.5), W),
                        box((13.5, 0, 13), (15, 3, 14.5), W), box((0, 3, 2), (16, 8, 15), "seat"),
                        box((0, 8, 12.5), (16, 17, 15), "velvet", north="velvet"), box((0, 17, 12), (16, 18, 15.5), W)])
    # The palm: a marble urn with a brass band, the trunk; its fronds arch out above in four crossed planes.
    hm("hotel_palm", [box((4, 0, 4), (12, 2, 12), "pot"), box((3, 2, 3), (13, 10, 13), "pot"), box((2.5, 8, 2.5), (13.5, 9, 13.5), B),
                      box((4, 10, 4), (12, 10.5, 12), "dark"), box((7, 10.5, 7), (9, 16, 9), W)])
    fr = {"north": "frond", "south": "frond"}
    fe = {"east": "frond", "west": "frond"}
    hm("hotel_palm_top", [box((7, 0, 7), (9, 6, 9), W),
                          ((-4, 2, 7.99), (20, 14, 8.01), fr), ((7.99, 2, -4), (8.01, 14, 20), fe),
                          ((-2, 6, 2), (18, 10, 2.01), fr), ((-2, 6, 14), (18, 10, 14.01), fr)], True)
    # The luggage cart: a carpeted platform on four casters, brass uprights and arch, two suitcases and a hatbox.
    hm("hotel_luggage", [box((1, 0.5, 3), (15, 2, 13), B, up="carpet"),
                         box((1.5, 0, 3.5), (3, 1.5, 5), "dark"), box((13, 0, 3.5), (14.5, 1.5, 5), "dark"),
                         box((1.5, 0, 11), (3, 1.5, 12.5), "dark"), box((13, 0, 11), (14.5, 1.5, 12.5), "dark"),
                         box((1, 2, 7.5), (2, 22, 8.5), B), box((14, 2, 7.5), (15, 22, 8.5), B), box((1, 22, 7.5), (15, 23, 8.5), B),
                         box((2.5, 2, 4), (13.5, 7, 12), "leather"), box((3.5, 7, 4.5), (12, 11, 11), "leather"),
                         box((6, 11, 6), (10, 14, 10), "velvet")])
    # A brass stanchion, the velvet rope sagging to its neighbours either side.
    hm("hotel_stanchion", [box((5, 0, 5), (11, 1, 11), B), box((7.25, 1, 7.25), (8.75, 13, 8.75), B), box((6.5, 13, 6.5), (9.5, 15, 9.5), B),
                           box((0, 11, 7.5), (16, 12, 8.5), "rope"), box((3, 10.5, 7.5), (13, 11, 8.5), "rope")])
    piece_state("hotel_fixture", ["hotel_dumbwaiter", "hotel_dumbwaiter_open", "hotel_reception", "hotel_reception_bell", "hotel_keys",
                                  "hotel_settee", "hotel_palm", "hotel_palm_top", "hotel_luggage", "hotel_stanchion"])


# ---- rf176: the Pool Rooms' halls ------------------------------------------------------------------------

def board_top(x, y):
    """A diving board's top: pale blue fibreglass under a sandy non-slip coat, a white edge."""
    if x in (0, 15):
        return shade((236, 240, 240), 0.95 + 0.05 * h(x, y, 900))
    c = (204, 226, 234) if h(x, y, 901) > 0.25 else (176, 206, 220)
    return shade(c, 0.94 + 0.06 * h(x, y, 902))


def board_side(x, y):
    if 6 <= y <= 9:
        return shade((44, 92, 160), 0.95 + 0.05 * h(x, y, 903))  # the blue band down its edge
    return shade((236, 240, 240), 0.94 + 0.05 * h(x, y, 904))


def spring_steel(x, y):
    c = shade((70, 76, 82), 0.85 + 0.15 * h(x, y, 905))
    if y % 4 == 1:
        return shade(c, 1.25)  # coils
    return c


def lifeguard_white(x, y):
    """Painted timber, white over grain that shows through, the paint flaking now and then."""
    c = shade((232, 230, 222), 0.9 + 0.06 * h(x, y // 4, 906))
    if h(x, y, 907) > 0.93:
        return shade((150, 120, 84), 0.9)
    return c


def lifeguard_red(x, y):
    c = shade((188, 34, 32), 0.85 + 0.1 * h(x, y, 908))
    if 6 <= x <= 9 and 3 <= y <= 12 or 6 <= y <= 9 and 3 <= x <= 12:
        return shade((236, 232, 226), 0.95)  # the white cross
    return c


def lounger_strap(x, y):
    if y % 3 == 0:
        return shade((150, 156, 160), 0.8)  # the gaps between the straps
    return shade((236, 238, 232) if x % 8 < 4 else (82, 150, 196), 0.9 + 0.08 * h(x, y, 909))


def float_colour(c):
    def fn(x, y):
        k = shade(c, 0.86 + 0.1 * h(x, y, 910))
        if y in (0, 15):
            return shade(k, 0.75)
        return shade(k, 1.08) if x in (5, 6) else k
    return fn


def porthole(x, y):
    """A porthole through the tank wall: white tile round a chrome ring, thick green-blue glass in it."""
    import math
    r = math.hypot(x - 7.5, y - 7.5)
    if r < 4.6:
        return (120, 190, 200, 70 if (x + y) % 7 else 110)
    if r < 6.2:
        return shade((206, 212, 216), 0.78 + 0.22 * h(x, y, 911) if r > 5.6 else 1.05)
    return pool_tile(0)(x, y)


def tank_lamp(x, y):
    """A lamp set in the tank wall under the water: a round lens in a chrome ring."""
    import math
    r = math.hypot(x - 7.5, y - 7.5)
    if r < 4.2:
        return shade((236, 252, 255), 1.0 - 0.02 * r)
    if r < 5.4:
        return shade((206, 212, 216), 0.9 + 0.1 * h(x, y, 912))
    return pool_tile(0)(x, y)


def enamel(x, y):
    return shade((228, 232, 226), 0.88 + 0.08 * h(x, y, 913))


def pendant_lens(x, y):
    import math
    r = math.hypot(x - 7.5, y - 7.5)
    return shade((255, 250, 232), 1.0 - 0.015 * r)


def rf176_assets():
    for name, fn in (("pool_board_top", board_top), ("pool_board_side", board_side), ("pool_spring", spring_steel),
                     ("pool_lifeguard", lifeguard_white), ("pool_lifeguard_red", lifeguard_red), ("pool_strap", lounger_strap),
                     ("pool_float_red", float_colour((200, 40, 36))), ("pool_float_white", float_colour((236, 236, 230))),
                     ("pool_float_blue", float_colour((40, 80, 170))), ("pool_porthole", porthole), ("pool_tank_lamp", tank_lamp),
                     ("pool_enamel", enamel), ("pool_pendant_lens", pendant_lens)):
        tex(name, fn)
    T = {"particle": rf + "pool_tile_0", "tile": rf + "pool_tile_0", "top": rf + "pool_board_top", "side": rf + "pool_board_side",
         "spring": rf + "pool_spring", "chrome": rf + "mall_chrome", "white": rf + "pool_lifeguard", "red": rf + "pool_lifeguard_red",
         "strap": rf + "pool_strap", "fr": rf + "pool_float_red", "fw": rf + "pool_float_white", "fb": rf + "pool_float_blue",
         "port": rf + "pool_porthole", "lamp": rf + "pool_tank_lamp", "enamel": rf + "pool_enamel", "lens": rf + "pool_pendant_lens"}

    def pm(name, boxes, render=None, extra=()):
        data = {"parent": "minecraft:block/block", "textures": T, "elements": els(*boxes) + list(extra)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)
    # The board (built facing north: its tip toward the north, its root toward the south).
    board = [box((3, 12, 0), (13, 15, 16), "side", up="top", down="side")]
    # The stand: a steel fulcrum frame, its roller under the board's root.
    pm("pool_stand", board + [box((3, 0, 4), (4, 12, 12), "spring"), box((12, 0, 4), (13, 12, 12), "spring"),
                              box((3, 0, 3), (13, 1, 13), "spring"), box((4, 10, 6), (12, 12, 10), "spring"),
                              box((2, 11, 7), (14, 12, 9), "chrome")])
    pm("pool_board", board)
    pm("pool_board_tip", [box((3, 12, 2), (13, 15, 16), "side", up="top", down="side"), box((4, 12, 0.5), (12, 15, 2), "side", up="top"),
                          box((5.5, 12, 0), (10.5, 15, 0.5), "side", up="top")])
    # The lifeguard's chair: tall white legs, rungs up the back, the seat with a red back over them.
    legs = [box((1, 0, 1), (3, 16, 3), "white"), box((13, 0, 1), (15, 16, 3), "white"),
            box((1, 0, 13), (3, 16, 15), "white"), box((13, 0, 13), (15, 16, 15), "white")]
    pm("pool_chair", legs + [box((3, 5, 1.5), (13, 6.5, 2.5), "white"), box((3, 5, 13.5), (13, 6.5, 14.5), "white")]
       + [box((3, y, 13.5), (13, y + 1, 14.5), "white") for y in (2, 9, 12)]
       + [box((1.5, 5, 3), (2.5, 6.5, 13), "white"), box((13.5, 5, 3), (14.5, 6.5, 13), "white")])
    pm("pool_chair_top", [box((1, 0, 1), (15, 2, 15), "white"), box((1, 2, 13), (15, 14, 15), "red", north="red", south="white"),
                          box((1, 2, 1), (2, 9, 2), "chrome"), box((14, 2, 1), (15, 9, 2), "chrome"),
                          box((1, 8, 2), (2, 9, 13), "chrome"), box((14, 8, 2), (15, 9, 13), "chrome")])
    # A lounger: a chrome frame, the strapped bed, its back propped up at the south end.
    # A lane rope: floats on a cord, half under the water.
    fl = []
    for i, z in enumerate((0, 4, 8, 12)):
        key = ("fr", "fw", "fb", "fw")[i]
        fl.append(box((6, -2.5, z + 0.5), (10, 1.5, z + 3.5), key))
    pm("pool_rope", fl + [box((7.75, -0.75, 0), (8.25, -0.25, 16), "chrome")])
    pm("pool_porthole", [box((0, 0, 0), (16, 16, 16), "tile", north="port", south="port")], render="translucent")
    pm("pool_lamp", [box((0, 0, 0), (16, 16, 16), "tile", north="lamp")])
    # An enamel dome lamp on a short stem (its chain runs up from it), lit underneath.
    pm("pool_pendant", [box((7.5, 12, 7.5), (8.5, 16, 8.5), "chrome"), box((6, 11, 6), (10, 12, 10), "enamel"),
                        box((4, 9, 4), (12, 11, 12), "enamel"), box((2, 6, 2), (14, 9, 14), "enamel", down="lens")])
    piece_state("pool_fixture", ["pool_stand", "pool_board", "pool_board_tip", "pool_chair", "pool_chair_top", "lounger_foot",
                                 "pool_rope", "pool_porthole", "pool_lamp", "pool_pendant"])
    rf180_assets()


def frame_white(x, y):
    """A lounger's tubular frame: white enamel, a soft highlight down the tube."""
    return shade((236, 238, 236), 1.06 if y in (6, 7) else 0.9 + 0.04 * h(x, y, 920))


def strap(c):
    def fn(x, y):
        k = shade(c, 0.9 + 0.06 * h(x, y, 921))
        return shade(k, 1.08) if y in (5, 6, 7) else shade(k, 0.86) if y in (0, 15) else k
    return fn


def rf180_assets():
    """rf180: the pool lounger, two blocks long like a real one: a white tubular frame, vinyl straps (a few blue), arms,
    its back reclined. Built facing north: the foot block, then the head block south of it."""
    tex("pool_frame", frame_white)
    tex("pool_strap_white", strap((232, 234, 228)))
    tex("pool_strap_blue", strap((40, 86, 190)))
    T = {"particle": rf + "pool_frame", "frame": rf + "pool_frame", "white": rf + "pool_strap_white", "blue": rf + "pool_strap_blue"}

    def lm(name, boxes):
        model(name, {"parent": "minecraft:block/block", "textures": T, "elements": els(*boxes)})
    F = "frame"
    seat = 6  # the seat's height
    # The foot: front legs, the side tubes, straps across (one blue near the end, as in the photo).
    foot = [box((1.5, 0, 1), (2.5, seat, 2), F), box((13.5, 0, 1), (14.5, seat, 2), F),
            box((1, seat, 0.5), (2, seat + 1, 16), F), box((14, seat, 0.5), (15, seat + 1, 16), F),
            box((1, seat, 0), (15, seat + 1, 1), F), box((1.5, 1.5, 1.25), (14.5, 2.25, 1.75), F)]
    for i, z in enumerate(range(2, 16, 2)):
        foot.append(box((2, seat + 0.2, z), (14, seat + 0.8, z + 1.4), "blue" if i == 1 else "white"))
    lm("lounger_foot", foot)
    # The head: the seat runs on under the arms, then the back rises in steps of strap, the frame tubes alongside.
    head = [box((1, seat, 0), (2, seat + 1, 7), F), box((14, seat, 0), (15, seat + 1, 7), F),
            box((1.5, 0, 5), (2.5, seat, 6), F), box((13.5, 0, 5), (14.5, seat, 6), F),
            box((1.5, 1.5, 5.25), (14.5, 2.25, 5.75), F)]
    for z in (0, 2, 4):
        head.append(box((2, seat + 0.2, z), (14, seat + 0.8, z + 1.4), "white"))
    # Arms: a post at either end, a rail along the top.
    for x0 in (0.5, 14.5):
        head += [box((x0, seat + 1, 0), (x0 + 1, 11, 1), F), box((x0, seat + 1, 7), (x0 + 1, 11, 8), F),
                 box((x0, 11, -1), (x0 + 1, 12, 8.5), F)]
    # The back: eight straps climbing from the seat's end to above the block, the side tubes stepping with them.
    for i in range(8):
        z, y = 7 + i * 1.05, seat + 0.4 + i * 1.45
        head.append(box((2, y, z), (14, y + 1.1, z + 1.2), "blue" if i in (5, 6) else "white"))
        head += [box((1, y - 0.3, z), (2, y + 1.4, z + 1.25), F), box((14, y - 0.3, z), (15, y + 1.4, z + 1.25), F)]
    head.append(box((1, seat + 0.4 + 8 * 1.45, 15.4), (15, seat + 1.4 + 8 * 1.45, 16.4), F))
    # The back's prop down to the ground behind, up into the top strap's side tubes so it holds the back.
    zt, yt = 7 + 7 * 1.05, seat + 0.4 + 7 * 1.45 - 0.3
    head += [box((1.5, 0, zt), (2.5, yt + 0.5, zt + 1), F), box((13.5, 0, zt), (14.5, yt + 0.5, zt + 1), F),
             box((1.5, 1.5, zt + 0.25), (14.5, 2.25, zt + 0.75), F)]
    lm("lounger_head", head)
    piece_state("pool_lounger", ["lounger_foot", "lounger_head"])

# ---- The Mall's polish: shop signs, concourse furniture, skylights, banners, escalators ---------------------------

GLYPHS = {
    "A": [".##.", "#..#", "#..#", "####", "#..#", "#..#", "#..#"],
    "C": [".###", "#...", "#...", "#...", "#...", "#...", ".###"],
    "D": ["###.", "#..#", "#..#", "#..#", "#..#", "#..#", "###."],
    "E": ["####", "#...", "#...", "###.", "#...", "#...", "####"],
    "G": [".###", "#...", "#...", "#.##", "#..#", "#..#", ".###"],
    "I": ["###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"],
    "L": ["#...", "#...", "#...", "#...", "#...", "#...", "####"],
    "M": ["#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"],
    "N": ["#..#", "##.#", "##.#", "#.##", "#.##", "#..#", "#..#"],
    "O": [".##.", "#..#", "#..#", "#..#", "#..#", "#..#", ".##."],
    "P": ["###.", "#..#", "#..#", "###.", "#...", "#...", "#..."],
    "R": ["###.", "#..#", "#..#", "###.", "#.#.", "#..#", "#..#"],
    "S": [".###", "#...", "#...", ".##.", "...#", "...#", "###."],
    "T": ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."],
    "Y": ["#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."],
}
# The words (Tile.SIGN_*), each with its fascia colour (SIGN_COLOURS) and its neon.
WORDS = [("STYLE", 0, (255, 96, 156)), ("GAMES", 1, (84, 220, 255)), ("DINER", 2, (255, 214, 120)),
         ("COPIES", 3, (236, 240, 255)), ("CLOSED", 1, (255, 70, 56))]


def word_mask(word):
    """The word in neon letters across 32 x 16 pixels: a set of (x, y) lit by its tubes."""
    widths = [len(GLYPHS[ch][0]) for ch in word]
    total = sum(widths) + len(word) - 1
    x0, y0, out = (32 - total) // 2, 5, set()
    for ch, w in zip(word, widths):
        for gy, row in enumerate(GLYPHS[ch]):
            for gx, bit in enumerate(row):
                if bit == "#":
                    out.add((x0 + gx, y0 + gy))
        x0 += w + 1
    return out


def sign_face(n, half, lit):
    """Half of a shop sign (half 0 the left, 1 the right): the fascia, the word's neon tubes on standoffs. Lit: white-hot
    cores in the colour, a glow round them; dead: grey glass tubes, the colour only a tint, dust on top."""
    word, colour, neon = WORDS[n]
    mask = word_mask(word)

    def fn(x, y):
        X = x + 16 * half
        c = fascia(SIGN_COLOURS[colour], x, y)
        if (X, y) in mask:
            if lit:
                return mix(neon, (255, 255, 255), 0.45 if (X, y - 1) in mask and (X, y + 1) in mask or (X - 1, y) in mask and (X + 1, y) in mask else 0.15)
            t = mix(neon, (150, 150, 146), 0.68)
            return shade(t, 1.08) if (X, y - 1) not in mask else shade(t, 0.9 + 0.06 * h(X, y, 490))
        if lit and 2 <= y <= 13:
            near = sum((X + dx, y + dy) in mask for dx in (-1, 0, 1) for dy in (-1, 0, 1))
            if near:
                return mix(c, neon, min(0.55, 0.16 * near))
        if (X - 1, y - 1) in mask and 2 <= y <= 13:
            return shade(c, 0.78)  # the tube's shadow on the fascia
        return c
    return fn


def slats(x, y):
    """A bench's teak slats, oiled once, long ago."""
    c = shade((150, 100, 62), 0.84 + 0.1 * h(x // 5, y, 491) + 0.05 * h(x, y, 492))
    return shade(c, 0.9) if h(x // 3, y, 493) > 0.85 else c


def bin_steel(x, y):
    """A litter bin: dark bronze steel, a band round it, its slot."""
    c = shade((84, 74, 62), 0.86 + 0.08 * h(x, y // 5, 494) + 0.03 * h(x, y, 495))
    if y in (3, 4):
        c = shade((176, 158, 112), 0.9)
    if 5 <= x <= 10 and 6 <= y <= 7:
        c = (26, 24, 22, 255)
    return c


def kiosk(x, y):
    return shade((52, 54, 58), 0.88 + 0.06 * h(x, y, 496) + 0.03 * h(x // 4, y, 497))


def mall_map(x, y):
    """A directory's backlit map: pastel shops round white concourses, a legend down one side, and the red dot that
    says you are here. There are three of them."""
    if x in (0, 15) or y in (0, 15):
        return shade((40, 40, 44), 1.0)
    if y in (1, 2):
        return shade((236, 230, 214), 1.0) if 3 <= x <= 12 and (x % 3 != 2) and y == 2 else shade((70, 82, 104), 1.0)
    if x >= 12:
        return shade((236, 232, 222), 1.0) if (y % 3) else shade(((200, 120, 140), (120, 160, 200), (140, 196, 150), (232, 200, 120))[(y // 3) % 4], 1.0)
    if (x, y) in ((4, 7), (9, 11), (6, 13)):
        return (220, 30, 36, 255)
    if y in (6, 10) or x in (5, 9):
        return shade((246, 244, 236), 1.0)  # concourses
    pal = [(232, 176, 176), (176, 206, 232), (190, 226, 186), (240, 220, 156), (214, 190, 230)]
    return shade(pal[(x // 4 * 3 + y // 4) % len(pal)], 0.95 + 0.04 * h(x // 4, y // 4, 498))


def pot(x, y):
    c = shade((226, 222, 212), 0.9 + 0.06 * h(x, y, 499))
    if y <= 1:
        c = shade(c, 1.06)
    if y >= 12 and h(x, y, 500) > 0.5:
        c = mix(c, (170, 156, 130), 0.3)  # mop marks
    return c


def trunk(x, y):
    """A plastic palm's trunk: overlapping brown husk scales."""
    c = shade((112, 82, 52), 0.82 + 0.14 * h(x, y, 501))
    if (x + y) % 4 == 0 or (x - y) % 4 == 0:
        c = shade(c, 0.7)  # the husks' criss-cross
    elif (x + y) % 4 == 2 and (x - y) % 4 == 2:
        c = shade(c, 1.15)
    return c


def mall_frond(along_y):
    """A palm frond seen from above: a pale rib down its length, leaflets off it, too green, dusty at the tips."""
    def fn(x, y):
        u, v = (x, y) if along_y else (y, x)
        d = abs(u - 7.5)
        if d < 1:
            return shade((150, 170, 96), 0.95)
        reach = 7.5 - 2.5 * abs(v - 8) / 8
        if d < reach and (v + int(d)) % 3 != 0:
            g = shade((52, 128, 56), 0.84 + 0.14 * h(x, y, 502))
            return mix(g, (150, 150, 130), 0.35) if d > reach - 1.5 else g
        return (0, 0, 0, 0)
    return fn


def skylight(x, y):
    """A skylight from below: four panes a block in white glazing bars, a pale daylight through them that comes from
    nowhere, a little grime gathered in their corners."""
    if x in (0, 15) or y in (0, 15):
        return shade((214, 216, 214), 1.0)
    if x in (7, 8) or y in (7, 8):
        return shade((196, 200, 200), 1.0)
    c = shade((236, 244, 250), 0.99 - 0.006 * (abs(x - 7.5) + abs(y - 7.5)))
    u, v = x % 8, y % 8
    if (u in (1, 6) and v in (1, 6)) and h(x, y, 503) > 0.4:
        c = mix(c, (170, 170, 150), 0.25)
    return c


def banner(top):
    """Half a hung banner: faded teal cloth with a peach sunrise (its arc on the top half, its rays below), the tail cut
    in a swallowtail."""
    import math

    def fn(x, y):
        Y = y if top else y + 16
        if not top and y >= 11 and abs(x - 7.5) < (y - 10) * 1.3:
            return (0, 0, 0, 0)
        c = shade((72, 138, 140), 0.86 + 0.06 * h(x, Y // 2, 504))
        r = math.hypot(x - 7.5, Y - 14)
        if Y <= 14 and 4.2 < r < 6.4:
            c = shade((236, 168, 128), 0.92)
        if Y > 15 and Y < 24 and abs((math.atan2(Y - 14, x - 7.5) * 6 / math.pi) % 1 - 0.5) > 0.36:
            c = shade((236, 168, 128), 0.88)
        if x in (0, 15):
            c = shade(c, 0.85)
        if h(x, Y, 505) > 0.9:
            c = shade(c, 1.1)  # sun-faded threads
        return c
    return fn


def wet_floor(x, y):
    """A yellow wet-floor sign: a black-edged warning triangle, a figure slipping in it."""
    c = shade((236, 196, 40), 0.9 + 0.06 * h(x, y, 506))
    tri = y >= 2 and y <= 10 and abs(x - 7.5) <= (y - 2) * 0.75 + 0.5
    if tri:
        edge = y == 10 or abs(x - 7.5) > (y - 2) * 0.75 - 0.6
        c = (24, 22, 20, 255) if edge else c
        if (x, y) in ((8, 4), (8, 5), (7, 6), (9, 6), (6, 7), (8, 7), (9, 8), (6, 8)):
            c = (24, 22, 20, 255)
    if y >= 12 and (x % 4 == 1) and h(x, y, 507) > 0.3:
        c = shade(c, 0.8)  # scuffs
    return c


def escalator_tread(x, y):
    """An escalator step's tread: grooved aluminium cleats, yellow demarcation along its edges."""
    if y in (0, 1) or x in (0, 15):
        return shade((228, 186, 40), 0.9 + 0.06 * h(x, y, 508))
    return shade((176, 178, 178) if x % 2 else (96, 98, 100), 0.9 + 0.08 * h(x, y // 4, 509))


def escalator_riser(x, y):
    """A step's riser: fine vertical cleats, the comb's teeth."""
    return shade((150, 152, 154) if x % 2 else (84, 86, 88), 0.88 + 0.08 * h(x // 2, y, 510))


def mall_polish_assets():
    cut = {"render_type": "minecraft:cutout"}
    # The signs: each word's two halves, dead and lit; a cube, the word both ways, the fascia's colour round it.
    for n in range(len(WORDS)):
        for half in (0, 1):
            for lit in (False, True):
                tex("mall_sign_%d_%d%s" % (n, half, "_lit" if lit else ""), sign_face(n, half, lit))
    for lit in ("", "_lit"):
        variants = {}
        for n in range(len(WORDS)):
            for end in (0, 1):
                # The end at the wall's low x (or z) shows the right half to the north (or east), the left to the south.
                north, south = (1, 0) if end == 0 else (0, 1)
                m = "mall_sign_%d_e%d%s" % (n, end, lit)
                band = rf + "mall_wall_%d" % (4 + WORDS[n][1])
                model(m, {"parent": "minecraft:block/cube", "textures": {
                    "particle": band, "north": rf + "mall_sign_%d_%d%s" % (n, north, lit), "south": rf + "mall_sign_%d_%d%s" % (n, south, lit),
                    "east": band, "west": band, "up": rf + "mall_wall_0", "down": rf + "mall_wall_9"}})
                for f in FACINGS:
                    variants["facing=%s,variant=%d" % (f, n * 2 + end)] = dict({"model": rf + m}, **TURN[f])
        state("mall_sign" + lit, {"variants": variants})

    # The escalators: stairs of grooved steps on a steel truss.
    tex("mall_escalator_tread", escalator_tread)
    tex("mall_escalator_riser", escalator_riser)
    # Built facing east (as vanilla's stairs): the low step to the west, the balustrade along the north side (far: south).
    E = {"particle": rf + "mall_escalator_tread", "tread": rf + "mall_escalator_tread", "riser": rf + "mall_escalator_riser",
         "clad": rf + "mall_wall_2", "glass": rf + "glass_pane", "rubber": rf + "mall_handrail"}
    tex("mall_handrail", lambda x, y: shade((30, 30, 32), 0.9 + 0.12 * h(x, y // 4, 511)))
    steps = [box((0, 0, 0), (16, 8, 16), "clad", up="tread", west="riser"),
             box((8, 8, 0), (16, 16, 16), "clad", up="tread", west="riser")]
    for far in (False, True):
        z0 = 14.5 if far else 0
        rail = [box((0, 0, z0), (16, 10, z0 + 1.5), "clad"),
                ((0, 10, z0 + 0.5), (16, 26, z0 + 1), {d: "glass" for d in ("north", "south", "east", "west")}),
                box((0, 26, z0 + 0.25), (16, 27.5, z0 + 1.25), "rubber")]
        model("mall_escalator" + ("_far" if far else ""), {"parent": "minecraft:block/block", "render_type": "minecraft:translucent",
                                                          "textures": E, "elements": els(*(steps + rail))})
    variants = {}
    for facing, y in (("east", 0), ("south", 90), ("west", 180), ("north", 270)):
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                for far in ("false", "true"):
                    v = {"model": rf + "mall_escalator" + ("_far" if far == "true" else "")}
                    if y:
                        v["y"] = y
                    if half == "top":
                        v["x"] = 180
                    variants["facing=%s,far=%s,half=%s,shape=%s" % (facing, far, half, shape)] = v
    state("mall_escalator", {"variants": variants})

    # The furniture.
    for name, fn in (("mall_slats", slats), ("mall_bin", bin_steel), ("mall_kiosk", kiosk), ("mall_map", mall_map), ("mall_pot", pot),
                     ("mall_trunk", trunk), ("mall_frond_ns", mall_frond(True)), ("mall_frond_ew", mall_frond(False)), ("mall_skylight", skylight),
                     ("mall_banner_top", banner(True)), ("mall_banner", banner(False)), ("mall_wet_floor", wet_floor)):
        tex(name, fn)
    D = {"particle": rf + "mall_chrome", "chrome": rf + "mall_chrome", "slats": rf + "mall_slats", "bin": rf + "mall_bin",
         "kiosk": rf + "mall_kiosk", "map": rf + "mall_map", "pot": rf + "mall_pot", "soil": rf + "mall_soil", "trunk": rf + "mall_trunk",
         "fns": rf + "mall_frond_ns", "few": rf + "mall_frond_ew", "sky": rf + "mall_skylight", "ceiling": rf + "mall_wall_9",
         "btop": rf + "mall_banner_top", "banner": rf + "mall_banner", "wet": rf + "mall_wet_floor"}
    C = "chrome"

    def dm(name, boxes, render=None, extra=()):
        data = {"parent": "minecraft:block/block", "textures": D, "elements": els(*boxes) + list(extra)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)

    # A bench facing north: steel end frames, three slats to sit on, two to lean on.
    dm("mall_bench", [box((1, 0, 4), (2, 6, 12), C), box((14, 0, 4), (15, 6, 12), C),
                      box((1, 6, 12), (2, 15, 13), C), box((14, 6, 12), (15, 15, 13), C)]
       + [box((0, 6, z), (16, 7.5, z + 2.5), "slats") for z in (4, 7, 10)]
       + [box((0, y, 12.5), (16, y + 2.5, 13.5), "slats") for y in (9, 12)])
    # A litter bin: a bronze drum, a chrome rim and domed lid.
    dm("mall_bin", [box((4, 0, 4), (12, 12, 12), "bin", up="bin"), box((3.5, 12, 3.5), (12.5, 13, 12.5), C),
                    box((5, 13, 5), (11, 14.5, 11), C)])
    # A directory: a plinth, the map on both faces above it, a cap.
    full = {"uv": [0, 0, 16, 16]}
    dm("mall_directory", [box((3, 0, 6), (13, 16, 10), "kiosk"), box((2.5, 0, 5.5), (13.5, 1, 10.5), "kiosk")])
    dm("mall_directory_top", [box((3, 0, 6), (13, 13, 10), "kiosk", north=("map", [0, 0, 16, 16]), south=("map", [0, 0, 16, 16])),
                              box((2.5, 13, 5.5), (13.5, 14, 10.5), "kiosk")])
    # A plastic palm: its pot and the trunk going up out of it; then the rest of the trunk and its crown of fronds,
    # drooping in steps to the four sides, a tuft standing up in the middle.
    dm("mall_palm", [box((4, 0, 4), (12, 7, 12), "pot", up="soil"), box((3.5, 6, 3.5), (12.5, 7, 12.5), "pot", up="soil", down="pot"),
                     box((7, 7, 7), (9, 16, 9), "trunk", skip=("up",))])
    fr = [box((7, 0, 7), (9, 7, 9), "trunk")]
    for (a, b, key) in (((4, 7, -2), (12, 7, 8), "fns"), ((4, 7, 8), (12, 7, 18), "fns"),
                        ((-2, 6.99, 4), (8, 6.99, 12), "few"), ((8, 6.99, 4), (18, 6.99, 12), "few"),
                        ((5, 5, -7), (11, 5, -2), "fns"), ((5, 5, 18), (11, 5, 23), "fns"),
                        ((-7, 4.99, 5), (-2, 4.99, 11), "few"), ((18, 4.99, 5), (23, 4.99, 11), "few")):
        fr.append((a, b, {"up": key, "down": key}))
    fr += [((8, 7, 3), (8, 12, 13), {"east": "fns", "west": "fns"}), ((3, 7, 8), (13, 12, 8), {"north": "few", "south": "few"})]
    dm("mall_palm_top", fr, render="cutout")
    # A skylight: glazing underneath, the ceiling round it.
    dm("mall_skylight", [box((0, 0, 0), (16, 16, 16), "ceiling", down="sky")])
    # A banner hung from a rod (built facing north: its faces to the north and south).
    cloth = lambda y0, y1, key: ((2, y0, 7.75), (14, y1, 8.25), {"north": key, "south": key, "east": "banner", "west": "banner"})
    dm("mall_banner_top", [box((1, 14.5, 7.5), (15, 15.5, 8.5), C), box((7.75, 15.5, 7.75), (8.25, 16, 8.25), C),
                           cloth(0, 14.5, "btop")], render="cutout")
    dm("mall_banner", [cloth(0, 16, "banner")], render="cutout")
    # A wet-floor sign: an A-frame in yellow, the warning on both faces.
    wet = []
    for (y0, y1, z0, z1) in ((0, 4, 6, 10), (4, 8, 6.5, 9.5), (8, 11, 7, 9)):
        uv = [0, (12 - y1) / 12 * 16, 16, (12 - y0) / 12 * 16]
        wet.append(((5, y0, z0), (11, y1, z1), {"north": ("wet", uv), "south": ("wet", uv), "east": "wet", "west": "wet", "up": "wet"}))
    wet.append(box((5.5, 11, 7.5), (10.5, 12, 8.5), "wet"))
    dm("mall_wet_floor", wet)
    piece_state("mall_decor", ["mall_bench", "mall_bin", "mall_directory", "mall_directory_top", "mall_palm", "mall_palm_top",
                               "mall_skylight", "mall_banner_top", "mall_banner", "mall_wet_floor"])


# ---- the polish pass: the School's, the Library's and the Parkade's own furniture ------------------------------

TINY = {  # 3x5 chalk letters for the classroom boards
    "A": ["010", "101", "111", "101", "101"], "D": ["110", "101", "101", "101", "110"], "E": ["111", "100", "110", "100", "111"],
    "I": ["111", "010", "010", "010", "111"], "N": ["101", "111", "111", "111", "101"], "O": ["010", "101", "101", "101", "010"],
    "R": ["110", "101", "110", "101", "101"], "S": ["011", "100", "010", "001", "110"], "T": ["111", "010", "010", "010", "010"],
    "U": ["101", "101", "101", "101", "111"], "Y": ["101", "101", "010", "010", "010"], "W": ["101", "101", "111", "111", "101"],
    "H": ["101", "101", "111", "101", "101"], "L": ["100", "100", "100", "100", "111"],
    "2": ["110", "001", "010", "100", "111"], "5": ["111", "100", "110", "001", "110"], "+": ["000", "010", "111", "010", "000"],
    "=": ["000", "111", "000", "111", "000"], " ": ["000", "000", "000", "000", "000"]}
BOARD_LINES = [(3, 3, "STAY IN"), (3, 10, "YOUR SEATS"), (5, 19, "2+2=5"), (24, 26, "")]


def slate(x, y):
    """A chalkboard's slate with the dust of old lessons wiped into it (no frame: the board runs on across blocks)."""
    c = shade((44, 70, 56), 0.9 + 0.08 * h(x, y, 486))
    if h(x // 3, y // 2, 488) > 0.82:
        c = mix(c, (150, 160, 150), 0.12 + 0.08 * h(x, y, 489))  # a wiped smear
    return c


def board_writing():
    """The classroom board's writing across 48 x 32 pixels (three blocks wide, two high), in chalk that skips."""
    lit = set()
    for x0, y0, text in BOARD_LINES:
        for i, ch in enumerate(text):
            for gy, row in enumerate(TINY[ch]):
                for gx, bit in enumerate(row):
                    if bit == "1":
                        lit.add((x0 + 4 * i + gx, y0 + gy))
    for x in range(5, 25):  # the second line underlined
        lit.add((x, 16))
    for x in range(30, 44):  # a sum rubbed out
        if h(x, 0, 493) > 0.4:
            lit.add((x, 22 + (x % 3 == 0)))
    return lit


def board_section(col, row):
    lit = board_writing()

    def fn(x, y):
        X, Y = x + 16 * col, y + (0 if row == 1 else 16)
        c = slate(x + 16 * col, Y)
        if (X, Y) in lit and h(X, Y, 494) > 0.12:
            return mix(c, (226, 230, 222), 0.65 + 0.2 * h(X, Y, 495))
        return c
    return fn


def chalkboard_v2(kind):
    """0 blank slate; 1 written all over (the scoreboard's tally); 2-7 the classroom board's six sections (polish pass)."""
    if kind >= 2:
        return board_section((kind - 2) % 3, (kind - 2) // 3)

    def fn(x, y):
        c = slate(x, y)
        if kind == 1 and 2 <= x <= 13 and y % 4 == 1 and h(x // 2 + y, y, 487) > 0.35:
            c = mix(c, (220, 226, 220), 0.6)
        return c
    return fn


def canteen_check(x, y):
    """The canteen's lino: red and cream squares, scuffed."""
    red = ((x // 8) + (y // 8)) % 2 == 0
    c = shade((168, 52, 44) if red else (222, 212, 186), 0.93 + 0.05 * h(x // 8, y // 8, 1601) + 0.03 * h(x, y, 1602))
    if h(x, y, 1603) > 0.93:
        c = shade(c, 0.8)
    if x % 8 == 0 or y % 8 == 0:
        c = shade(c, 0.9)
    return c


def laminate(base, salt):
    def fn(x, y):
        c = shade(base, 0.92 + 0.05 * h(x, y // 4, salt) + 0.03 * h(x, y, salt + 1))
        if x in (0, 15) or y in (0, 15):
            c = shade(c, 0.85)
        return c
    return fn


def plastic(base, salt):
    def fn(x, y):
        return shade(base, 0.9 + 0.06 * h(x // 2, y // 2, salt) + 0.03 * h(x, y, salt + 1))
    return fn


def flat(base, salt, k=0.06):
    def fn(x, y):
        return shade(base, 1 - k + k * h(x, y, salt))
    return fn


def teacher_front(x, y):
    """The teacher's desk: varnished oak, a modesty panel, a column of three drawers with chrome pulls on the right."""
    c = shade((176, 132, 80), 0.86 + 0.08 * h(x, y // 4, 1610))
    if y == 0:
        return shade(c, 1.15)
    if x >= 10:
        if y in (5, 10) or x == 10:
            return shade(c, 0.7)
        if x in (12, 13) and y in (3, 8, 13):
            return shade((200, 204, 208), 1.0)
    elif 1 <= x <= 8 and 2 <= y <= 13 and (x in (1, 8) or y in (2, 13)):
        return shade(c, 0.8)
    return c


def dial(base, salt):
    """A clock's dial: plain pale enamel with a faint grain (its marks and hands are boxes of their own)."""
    return flat(base, salt, 0.03)

clock_face = dial((238, 236, 226), 1611)

def cork(x, y):
    """A noticeboard: cork in a pine frame, notices pinned up, one fallen crooked."""
    if x in (0, 15) or y in (0, 15):
        return shade((178, 140, 92), 0.9 + 0.08 * h(x, y, 1613))
    c = shade((176, 128, 80), 0.82 + 0.16 * h(x, y, 1614))
    for (x0, y0, x1, y1, col) in ((2, 2, 6, 7, (236, 232, 220)), (8, 2, 13, 6, (232, 220, 120)), (3, 9, 8, 13, (226, 160, 160)),
                                  (10, 8, 13, 13, (236, 232, 220))):
        if x0 <= x <= x1 and y0 <= y <= y1:
            if y == y0 and x == (x0 + x1) // 2:
                return (190, 40, 40, 255)  # the pin
            if (y - y0) % 2 == 1 and x0 < x < x1 and h(x, y, 1615) > 0.3:
                return shade(col, 0.6)  # writing
            return shade(col, 0.95 + 0.05 * h(x, y, 1616))
    return c


def backboard(x, y):
    """A backboard: white, an orange-red box over the rim, a black edge."""
    if x in (0, 15) or y in (0, 15):
        return (40, 40, 42, 255)
    if 4 <= x <= 11 and 6 <= y <= 13 and (x in (4, 11) or y in (6, 13)):
        return (210, 70, 40, 255)
    return shade((240, 240, 236), 0.95 + 0.05 * h(x, y, 1617))


def net(x, y):
    if (x + y) % 4 == 0 or (x - y) % 4 == 0:
        return shade((236, 236, 232), 0.9 + 0.1 * h(x, y, 1618))
    return (0, 0, 0, 0)


def trophy_glass(x, y):
    """The trophy case's glass: nearly clear, a streak of reflection, dust at the bottom."""
    if (x + 15 - y) % 16 in (3, 4):
        return (255, 255, 255, 70)
    if y >= 14:
        return (200, 196, 180, 80)
    return (210, 230, 236, 40)


def school_bell(x, y):
    c = shade((176, 34, 30), 0.8 + 0.25 * (1 - abs(x - 7.5) / 8) + 0.04 * h(x, y, 1619))
    return c


# -- the Library --

def baize(x, y):
    """Green leather let into a reading table's top, tooled gilt at the edge."""
    if x in (1, 14) and 1 <= y <= 14 or y in (1, 14) and 1 <= x <= 14:
        return shade((170, 130, 60), 0.9)
    return shade((52, 86, 58), 0.86 + 0.1 * h(x, y, 1620))


def catalogue_front(x, y):
    """A card catalogue's face: four by four little oak drawers, each a brass pull under a label slot."""
    cx, cy = x % 4, y % 4
    c = shade((132, 92, 54), 0.84 + 0.1 * h(x // 4, y // 4, 1621))
    if cx == 0 or cy == 0:
        return shade(c, 0.7)
    if cy == 1 and cx in (1, 2, 3) and x % 4 != 0:
        return (230, 224, 204, 255) if cx != 3 else shade((176, 138, 64), 1.0)  # label in its brass frame
    if cy == 3 and cx == 2:
        return shade((196, 156, 70), 1.0)  # the pull
    return c


def globe(x, y):
    """A globe's map, seas the blue of an old atlas, lands the colour of parchment, in shapes no one surveyed."""
    import math
    land = math.sin(x * 0.9 + 1.3 * math.sin(y * 0.6)) + math.cos(y * 0.8 + 0.7 * math.sin(x * 0.5)) > 0.6
    if land:
        return shade((206, 184, 132), 0.86 + 0.12 * h(x, y, 1622))
    c = shade((70, 100, 120), 0.86 + 0.1 * h(x, y, 1623))
    if y in (4, 11):
        return shade(c, 1.15)  # the tropics
    return c


def circ_front(x, y):
    """The circulation desk's front: dark oak panels, a brass returns slot."""
    c = shade((96, 62, 36), 0.84 + 0.08 * h(x, y // 5, 1624))
    if 4 <= x <= 11 and 4 <= y <= 5:
        return (24, 18, 12, 255) if y == 5 else shade((196, 156, 70), 1.0)
    if y in (1, 14) and 1 <= x <= 14 or x in (1, 14) and 1 <= y <= 14:
        return shade(c, 0.72 if y == 14 or x == 14 else 1.2)
    return c


def pages(x, y):
    return shade((230, 220, 196), 0.92 + 0.04 * h(x, y, 1625)) if y % 2 == 0 else shade((206, 196, 172), 1.0)


def open_book(x, y):
    """A dictionary lying open: two pages of close small print, the gutter down the middle."""
    if x in (7, 8):
        return (150, 140, 120, 255)
    if y in (0, 15) or x in (0, 15):
        return (110, 40, 32, 255)
    c = shade((232, 224, 200), 0.95 + 0.04 * h(x, y, 1626))
    if y % 2 == 1 and 2 <= (x % 8) <= 6 and h(x, y, 1627) > 0.2:
        c = (110, 104, 96, 255)
    return c


# -- the Parkade --

def wheelstop(x, y):
    c = shade((178, 174, 164), 0.88 + 0.08 * h(x, y, 1630))
    if ((x // 4) % 2 == 0) and 3 <= y <= 12:
        c = mix(c, (222, 186, 44), 0.85)
    return c


def cone(x, y):
    if 4 <= y <= 6 or 9 <= y <= 10:
        return shade((236, 236, 230), 0.95 + 0.05 * h(x, y, 1631))
    return shade((236, 104, 36), 0.88 + 0.08 * h(x, y, 1632))


def pay_front(x, y):
    """A pay station's face: PAY HERE across the top in yellow, a dead screen, the ticket slot, coin slot, keypad."""
    c = shade((84, 92, 100), 0.9 + 0.06 * h(x, y, 1633))
    if y <= 2:
        c = (222, 186, 44, 255)
        if y == 1 and x % 3 != 0 and 2 <= x <= 13:
            c = (40, 40, 40, 255)
        return c
    if 3 <= x <= 12 and 4 <= y <= 7:
        return shade((30, 46, 40), 0.9 + 0.2 * (y == 4))
    if 3 <= x <= 7 and y == 9:
        return (10, 10, 10, 255)  # ticket slot
    if x == 11 and 9 <= y <= 10:
        return (10, 10, 10, 255)  # coins
    if 4 <= x <= 9 and 11 <= y <= 14 and (x + y) % 2 == 0:
        return (200, 200, 196, 255)  # keys
    return c


def steel_grey(x, y):
    return shade((120, 126, 130), 0.88 + 0.08 * h(x, y // 3, 1634))


def extinguisher(x, y):
    """A red cabinet, its window onto the extinguisher (red, a black hose), FIRE in white over it."""
    c = shade((180, 34, 30), 0.88 + 0.08 * h(x, y, 1635))
    if x in (0, 15) or y in (0, 15):
        return shade(c, 0.75)
    if y in (2, 3) and 3 <= x <= 12 and (x - 3) % 3 != 2:
        return (236, 236, 230, 255)
    if 3 <= x <= 12 and 5 <= y <= 13:
        if 6 <= x <= 9 and 6 <= y <= 13:
            return shade((200, 30, 26), 1.1 if x == 7 else 0.95)
        if x == 10 and 7 <= y <= 12:
            return (24, 24, 24, 255)
        return (150, 170, 176, 255)
    return c


def exit_sign(x, y):
    """EXIT, white on green, lit from inside: a 16 x 9 panel on rows 3..11 (the sign's faces), a pale rim top and
    bottom. The I is one stroke so all four letters fit with a pixel of green each side (rf464: the T used to run
    into the rim and the face's crop cut its right arm off)."""
    letters = {"E": ["111", "100", "110", "100", "111"], "X": ["101", "101", "010", "101", "101"],
               "I": ["1", "1", "1", "1", "1"], "T": ["111", "010", "010", "010", "010"]}
    if 5 <= y <= 9:
        gx = x - 1
        for ch in "EXIT":
            if 0 <= gx < len(letters[ch][0]):
                if letters[ch][y - 5][gx] == "1":
                    return (240, 255, 244, 255)
                break
            gx -= len(letters[ch][0]) + 1
    if y in (3, 11):
        return (180, 190, 186, 255)
    return shade((40, 170, 90), 0.95 + 0.05 * h(x, y, 1636))


def mesh(x, y):
    if x % 3 == 0 or y % 3 == 0:
        return shade((188, 192, 196), 0.9 + 0.1 * h(x, y, 1637))
    return (0, 0, 0, 0)


def convex_mirror(x, y):
    import math
    d = math.hypot(x - 7.5, y - 7.5)
    if d > 7.6:
        return (0, 0, 0, 0)
    if d > 6.4:
        return (232, 120, 30, 255)
    return shade((176, 186, 194), 0.75 + 0.35 * (1 - d / 7) + 0.05 * h(x, y, 1638))


def bollard(x, y):
    if 9 <= y <= 11:
        return (30, 30, 30, 255)
    return shade((222, 186, 44), 0.86 + 0.1 * h(x, y, 1639))


def sprinkler(x, y):
    c = shade((176, 40, 34), 0.88 + 0.08 * h(x, y // 4, 1640))
    if y in (0, 15):
        c = shade(c, 0.8)
    return c


def fan_side(x, y):
    c = shade((170, 174, 176), 0.86 + 0.08 * h(x, y, 1641))
    if x % 5 == 0:
        c = shade(c, 0.78)
    return c


def fan_grille(x, y):
    import math
    d = math.hypot(x - 7.5, y - 7.5)
    if d > 7.4:
        return shade((150, 154, 156), 0.9)
    if d < 2.2:
        return (60, 60, 62, 255)
    if int(d) % 2 == 0 or (x + y) % 5 == 0:
        return (90, 94, 96, 255)
    return (18, 18, 20, 255)


def polish16_assets():
    for name, fn in (("school_desk_top", laminate((214, 186, 140), 1650)), ("school_plastic", plastic((206, 104, 52), 1652)),
                     ("school_teacher_front", teacher_front), ("school_clock", clock_face), ("school_notices", cork),
                     ("school_backboard", backboard), ("school_net", net), ("school_trophy_glass", trophy_glass),
                     ("school_bell", school_bell), ("school_lunch_top", laminate((150, 174, 192), 1654)),
                     ("school_apple", flat((190, 36, 36), 1656, 0.15)), ("school_rim", flat((222, 96, 36), 1657))):
        tex(name, fn)
    T = {"particle": rf + "school_desk_top", "top": rf + "school_desk_top", "steel": rf + "office_chrome", "dark": rf + "machine_dark",
         "seat": rf + "school_plastic", "front": rf + "school_teacher_front", "oak": rf + "school_teacher_front", "paper": rf + "hotel_ledger",
         "apple": rf + "school_apple", "clock": rf + "school_clock", "notices": rf + "school_notices", "chrome": rf + "mall_chrome",
         "walnut": rf + "hotel_walnut", "glass": rf + "school_trophy_glass", "gold": rf + "hotel_brass", "lunch": rf + "school_lunch_top",
         "board": rf + "school_backboard", "rim": rf + "school_rim", "net": rf + "school_net", "bell": rf + "school_bell"}
    S, D = "steel", "dark"

    def sm(name, boxes, render=None):
        data = {"parent": "minecraft:block/block", "textures": T, "elements": els(*boxes)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)
    # A pupil's desk facing north (the pupil looks north): a tubular frame, the seat at the back, the top over the knees in
    # front, a wire book basket under the seat, the seat back behind.
    sm("school_desk", [box((2, 0, 2), (3, 11, 3), S), box((13, 0, 2), (14, 11, 3), S), box((2, 0, 13), (3, 7, 14), S), box((13, 0, 13), (14, 7, 14), S),
                       box((2, 0, 2), (3, 1, 14), S), box((13, 0, 2), (14, 1, 14), S),
                       box((1, 11, 1), (15, 12.5, 9), "top"), box((3, 7, 8), (13, 8, 14), "seat"), box((3, 8, 14), (13, 14, 15), "seat"),
                       box((13, 7, 14), (14, 13, 15), S), box((2, 7, 14), (3, 13, 15), S),
                       box((3, 4, 9), (13, 4.5, 13), S), box((3, 4.5, 12.5), (13, 6.5, 13), S)])
    # The teacher's desk: a solid oak pedestal desk facing south (its drawers to the class's left), papers and an apple on it.
    sm("school_teacher", [box((0, 0, 1), (16, 12, 15), "oak", up="top", down="oak"), box((0, 12, 0), (16, 13, 16), "top"),
                          box((2, 13, 3), (7, 13.75, 9), "paper"), box((2.5, 13.75, 3.5), (6.5, 14.25, 8), "paper"),
                          box((11, 13, 9), (13, 15, 11), "apple"), box((11.75, 15, 9.75), (12.25, 16, 10.25), "walnut")])
    # A black-cased school clock at ten past ten, its red second hand stuck between ticks.
    sm("school_clock", wall_clock(6, D, "clock", D, 292.5, 67.5, second=202.5, red="apple"))
    sm("school_notices", [box((1, 2, 15.25), (15, 14, 16), "notices", skip=("south",))])
    # A drinking fountain: a steel basin on a bracket, its spout, the push button on the front.
    sm("school_fountain", [box((3, 9, 7), (13, 12, 16), "chrome", up="chrome"), box((4, 11.5, 8), (12, 12.01, 15), D),
                           box((7, 12, 13), (9, 14, 14), "chrome"), box((6, 4, 13), (10, 9, 16), "chrome"),
                           box((6.5, 10, 6.5), (9.5, 11.5, 7), "dark")])
    # A trophy case: a walnut cabinet, glass above it with gold cups on two shelves.
    sm("school_case", [box((0, 0, 4), (16, 15, 16), "walnut"), box((0, 15, 4), (16, 16, 16), "walnut"),
                       box((1, 1, 3.5), (7.5, 14, 4), "walnut"), box((8.5, 1, 3.5), (15, 14, 4), "walnut")])
    cups = []
    for cx in (3, 8, 12):
        cups += [box((cx - 1, 0, 8), (cx + 1, 1, 10), "gold"), box((cx - 0.5, 1, 8.5), (cx + 0.5, 3, 9.5), "gold"),
                 box((cx - 1.5, 3, 7.5), (cx + 1.5, 6, 10.5), "gold")]
    sm("school_case_top", cups + [box((1, 8, 5), (15, 8.5, 15), "walnut"), box((2, 8.5, 9), (5, 12, 10), "gold"),
                                  box((9, 8.5, 8), (13, 9, 11), "gold"), box((10, 9, 9), (12, 13, 10), "gold"),
                                  box((0, 15, 4), (16, 16, 16), "walnut"), box((0, 0, 15), (16, 15, 16), "walnut"),
                                  box((0, 0, 4), (0.5, 15, 16), "walnut"), box((15.5, 0, 4), (16, 15, 16), "walnut"),
                                  ((0.5, 0, 4), (15.5, 15, 4.5), {"north": "glass", "south": "glass"})], render="translucent")
    # A canteen table and its benches (built facing north: the table runs along x, benches either side).
    sm("school_lunch", [box((0, 11, 3.5), (16, 12, 12.5), "lunch"), box((0, 6, 0), (16, 7, 3), "lunch"), box((0, 6, 13), (16, 7, 16), "lunch"),
                        box((7, 0, 7), (9, 11, 9), S), box((7, 1, 1), (9, 2, 15), S), box((7.25, 2, 1.25), (8.75, 6, 2.75), S),
                        box((7.25, 2, 13.25), (8.75, 6, 14.75), S)])
    # A hoop: the backboard flat to the wall's face out of the block's back, the rim and net out in front of it.
    sm("school_hoop", [box((7, 6, 13), (9, 8, 16), S), box((1, 5, 12), (15, 16, 13), "board"),
                       box((4, 6, 5), (12, 6.5, 6), "rim"), box((4, 6, 10), (12, 6.5, 11), "rim"),
                       box((4, 6, 6), (5, 6.5, 10), "rim"), box((11, 6, 6), (12, 6.5, 10), "rim"), box((7.5, 6, 11), (8.5, 6.5, 12), "rim"),
                       ((4.5, 0, 5.5), (11.5, 6, 5.5), {"north": "net", "south": "net"}), ((4.5, 0, 10.5), (11.5, 6, 10.5), {"north": "net", "south": "net"}),
                       ((4.5, 0, 5.5), (4.5, 6, 10.5), {"east": "net", "west": "net"}), ((11.5, 0, 5.5), (11.5, 6, 10.5), {"east": "net", "west": "net"})],
       render="cutout")
    # The lesson bell: a red dome on the wall, its striker under it.
    sm("school_bell", [box((5, 4, 15), (11, 12, 16), D), box((5, 5, 12), (11, 11, 15), "bell"), box((6, 6, 11), (10, 10, 12), "bell"),
                       box((7.5, 3, 12.5), (8.5, 5, 13.5), D)])
    piece_state("school_fixture", ["school_desk", "school_teacher", "school_clock", "school_notices", "school_fountain", "school_case",
                                   "school_case_top", "school_lunch", "school_hoop", "school_bell"])

    # ---- the Library ----
    for name, fn in (("library_baize", baize), ("library_catalogue", catalogue_front), ("library_globe", globe),
                     ("library_desk_front", circ_front), ("library_pages", pages), ("library_open_book", open_book),
                     ("library_cover_0", flat((120, 36, 32), 1660)), ("library_cover_1", flat((40, 62, 96), 1661)),
                     ("library_cover_2", flat((52, 84, 52), 1662))):
        tex(name, fn)
    L = {"particle": rf + "library_oak_end", "oak": rf + "library_oak_end", "dark": rf + "library_wall_1", "baize": rf + "library_baize",
         "leather": rf + "hotel_leather", "drawers": rf + "library_catalogue", "globe": rf + "library_globe", "brass": rf + "hotel_brass",
         "books": rf + "library_bookshelf_0", "front": rf + "library_desk_front", "pages": rf + "library_pages",
         "open": rf + "library_open_book", "c0": rf + "library_cover_0", "c1": rf + "library_cover_1", "c2": rf + "library_cover_2",
         "ink": rf + "machine_dark"}
    O, B = "oak", "brass"

    def lm(name, boxes, render=None):
        data = {"parent": "minecraft:block/block", "textures": L, "elements": els(*boxes)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)
    # A reading table's section: an oak top with leather let into it (a lamp stands on it), turned legs at its corners.
    lm("library_table", [box((0, 14, 0), (16, 16, 16), O, up="baize"), box((0, 12, 1), (16, 14, 2), O), box((0, 12, 14), (16, 14, 15), O),
                         box((1, 0, 1), (3, 12, 3), O), box((13, 0, 1), (15, 12, 3), O), box((1, 0, 13), (3, 12, 15), O),
                         box((13, 0, 13), (15, 12, 15), O)])
    # A reading chair facing north: oak, a leather seat, a slatted back behind.
    lm("library_chair", [box((3, 0, 3), (4.5, 8, 4.5), O), box((11.5, 0, 3), (13, 8, 4.5), O), box((3, 0, 11.5), (4.5, 19, 13), O),
                         box((11.5, 0, 11.5), (13, 19, 13), O), box((3, 8, 3), (13, 9.5, 13), "leather"),
                         box((4.5, 12, 11.75), (11.5, 13, 12.75), O), box((4.5, 16, 11.75), (11.5, 18, 12.75), O),
                         box((7.25, 9.5, 11.75), (8.75, 16, 12.75), O)])
    # A card catalogue: a block of little drawers on a plinth, one drawer pulled out.
    lm("library_catalogue", [box((0, 0, 1), (16, 2, 16), "dark"), box((0, 2, 1), (16, 15, 16), O, north="drawers"),
                             box((-0.5, 15, 0.5), (16.5, 16, 16.5), "dark"), box((8.5, 6.5, -3), (11.5, 9, 1), O, north="drawers"),
                             box((8.75, 8.5, -2.75), (11.25, 9.25, 0.5), "pages")])
    # A globe on a tripod stand, its brass meridian round it.
    lm("library_globe", [box((4, 0, 7), (12, 1, 9), O), box((7, 0, 4), (9, 1, 12), O), box((7, 1, 7), (9, 6, 9), O),
                         box((5, 6, 5), (11, 7, 11), O), box((4.5, 7.5, 4.5), (11.5, 14.5, 11.5), "globe"),
                         box((7.5, 6.5, 3.75), (8.5, 15.5, 4.25), B), box((7.5, 6.5, 11.75), (8.5, 15.5, 12.25), B),
                         box((7.5, 15, 4.25), (8.5, 15.5, 11.75), B)])
    # A book trolley: two shelves of books between oak ends, on castors.
    bk = lambda y0, y1: box((2, y0, 4), (14, y1, 12), "books", north=("books", [1, 1, 15, 7]), south=("books", [1, 9, 15, 15]),
                            up="pages", east="c0", west="c1")
    lm("library_cart", [box((1, 1, 3), (2, 14, 13), O), box((14, 1, 3), (15, 14, 13), O), box((2, 2, 3.5), (14, 3, 12.5), O),
                        box((2, 8, 3.5), (14, 9, 12.5), O), bk(3, 8), bk(9, 13.5), box((1.5, 14, 7.5), (14.5, 15, 8.5), O),
                        box((1, 0, 3.5), (2, 1, 4.5), "ink"), box((14, 0, 3.5), (15, 1, 4.5), "ink"),
                        box((1, 0, 11.5), (2, 1, 12.5), "ink"), box((14, 0, 11.5), (15, 1, 12.5), "ink")])
    # The circulation desk (its public side north): panelled dark oak with the returns slot, an oak top, a leather blotter.
    lm("library_desk", [box((0, 0, 1), (16, 14, 16), "dark", north="front"), box((0, 14, 0), (16, 16, 16), O),
                        box((2, 16, 6), (14, 16.25, 14), "leather")])
    # Books left in a pile on the floor.
    pile = []
    for i, (x0, z0, ww, dd, cov) in enumerate(((3, 4, 9, 7, "c0"), (4, 3.5, 8, 8, "c1"), (3.5, 5, 9, 6, "c2"), (5, 4.5, 7, 6, "c0"),
                                                (4.5, 4, 8, 7, "c2"))):
        y0 = i * 1.4
        pile.append(box((x0, y0, z0), (x0 + ww, y0 + 1.4, z0 + dd), "pages", up=cov, down=cov, west=cov))
    lm("library_pile", pile)
    # A wing chair facing north: leather, the wings either side of the back, walnut feet.
    lm("library_armchair", [box((2, 0, 2), (3.5, 2, 3.5), "dark"), box((12.5, 0, 2), (14, 2, 3.5), "dark"),
                            box((2, 0, 12.5), (3.5, 2, 14), "dark"), box((12.5, 0, 12.5), (14, 2, 14), "dark"),
                            box((1, 2, 1), (15, 8, 15), "leather"), box((1, 8, 12), (15, 20, 15), "leather"),
                            box((1, 8, 3), (3, 13, 12), "leather"), box((13, 8, 3), (15, 13, 12), "leather"),
                            box((1, 13, 8), (3, 19, 12), "leather"), box((13, 13, 8), (15, 19, 12), "leather")])
    # A lectern: an oak column and slope, the dictionary open on it.
    lm("library_lectern", [box((3, 0, 3), (13, 2, 13), O), box((6, 2, 6), (10, 13, 10), O), box((2, 13, 3), (14, 15, 13), O),
                           box((2.5, 15, 3.5), (13.5, 16, 12.5), "pages", up="open"), box((2, 13, 2), (14, 14, 3), O)])
    # A library ladder leaning on the shelves (its back to the south): two rails, rungs, brass hooks at the top.
    lad = [box((2, 0, 9), (3.5, 16, 10.5), O), box((12.5, 0, 9), (14, 16, 10.5), O)]
    for y in range(2, 16, 4):
        lad.append(box((3.5, y, 9.25), (12.5, y + 1, 10.25), O))
    lad += [box((2, 15, 10.5), (3.5, 16, 15.5), B), box((12.5, 15, 10.5), (14, 16, 15.5), B)]
    lm("library_ladder", lad)
    piece_state("library_fixture", ["library_table", "library_chair", "library_catalogue", "library_globe", "library_cart", "library_desk",
                                    "library_pile", "library_armchair", "library_lectern", "library_ladder"])

    # ---- the Parkade ----
    for name, fn in (("parkade_wheelstop", wheelstop), ("parkade_cone", cone), ("parkade_pay_front", pay_front),
                     ("parkade_steel", steel_grey), ("parkade_extinguisher", extinguisher), ("parkade_exit", exit_sign),
                     ("parkade_mesh", mesh), ("parkade_mirror", convex_mirror), ("parkade_bollard", bollard),
                     ("parkade_sprinkler", sprinkler), ("parkade_fan_side", fan_side), ("parkade_fan_grille", fan_grille),
                     ("parkade_red", flat((180, 34, 30), 1645))):
        tex(name, fn)
    K = {"particle": rf + "parkade_steel", "steel": rf + "parkade_steel", "dark": rf + "machine_dark", "stop": rf + "parkade_wheelstop",
         "concrete": rf + "backrooms_concrete_0", "cone": rf + "parkade_cone", "pay": rf + "parkade_pay_front", "ext": rf + "parkade_extinguisher",
         "exit": rf + "parkade_exit", "mesh": rf + "parkade_mesh", "mirror": rf + "parkade_mirror", "bollard": rf + "parkade_bollard",
         "pipe": rf + "parkade_sprinkler", "brass": rf + "hotel_brass", "fan": rf + "parkade_fan_side", "grille": rf + "parkade_fan_grille",
         "red": rf + "parkade_red", "chrome": rf + "mall_chrome"}
    G = "steel"

    def km(name, boxes, render=None):
        data = {"parent": "minecraft:block/block", "textures": K, "elements": els(*boxes)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)
    km("parkade_wheelstop", [box((1, 0, 6), (15, 2.5, 10), "concrete", up="stop", north="stop", south="stop"),
                             box((3, 2.5, 7.5), (4, 2.75, 8.5), "dark"), box((12, 2.5, 7.5), (13, 2.75, 8.5), "dark")])
    km("parkade_cone", [box((3, 0, 3), (13, 1, 13), "dark"), box((5, 1, 5), (11, 5, 11), "cone"), box((6, 5, 6), (10, 9, 10), "cone"),
                        box((7, 9, 7), (9, 12, 9), "cone")])
    km("parkade_pay", [box((2, 0, 5), (14, 16, 16), G, north="pay"), box((1.5, 15, 4.5), (14.5, 16, 16), "dark"),
                       box((3, 0, 4.5), (13, 1, 5), "dark")])
    km("parkade_extinguisher", [box((4, 2, 12.5), (12, 14, 16), "red", north="ext", skip=("south",))])
    km("parkade_exit", [box((7.5, 13, 7.5), (8.5, 16, 8.5), "dark"), box((0, 4, 7), (16, 13, 9), G, north="exit", south="exit")])
    # A wire basket open at the top (Jams 2026-10-26: it had a solid lid, and its sides vanished seen from inside): four
    # thin mesh walls each with a face out and a face in, a mesh floor, a chrome rim round the top.
    km("parkade_trolley", [((2, 4, 1), (14, 13, 1.5), {"north": "mesh", "south": "mesh"}),
                           ((2, 4, 14.5), (14, 13, 15), {"north": "mesh", "south": "mesh"}),
                           ((2, 4, 1.5), (2.5, 13, 14.5), {"east": "mesh", "west": "mesh"}),
                           ((13.5, 4, 1.5), (14, 13, 14.5), {"east": "mesh", "west": "mesh"}),
                           ((2.5, 4, 1.5), (13.5, 4.5, 14.5), {"up": "mesh", "down": "mesh"}),
                           box((1.75, 12.5, 0.75), (14.25, 13, 1.5), "chrome"), box((1.75, 12.5, 14.5), (14.25, 13, 15.25), "chrome"),
                           box((1.75, 12.5, 1.5), (2.5, 13, 14.5), "chrome"), box((13.5, 12.5, 1.5), (14.25, 13, 14.5), "chrome"),
                           box((1.5, 13, 14.5), (14.5, 14, 15.5), "red"),
                           box((2, 2, 2), (14, 3, 14), "chrome"), box((2.5, 0, 2), (3.5, 2, 3), "dark"), box((12.5, 0, 2), (13.5, 2, 3), "dark"),
                           box((2.5, 0, 13), (3.5, 2, 14), "dark"), box((12.5, 0, 13), (13.5, 2, 14), "dark")], render="cutout")
    km("parkade_mirror", [box((7, 6, 14), (9, 8, 16), G), box((7.25, 6.5, 12), (8.75, 7.5, 14), G),
                          box((3, 2, 11), (13, 12, 12), "mirror", north="mirror", south="dark", skip=("up", "down", "east", "west")),
                          box((3.5, 2.5, 10.5), (12.5, 11.5, 11), "mirror", north="mirror", skip=("up", "down", "east", "west", "south"))],
       render="cutout")
    km("parkade_bollard", [box((6, 0, 6), (10, 15, 10), "bollard", up="dark"), box((6.5, 15, 6.5), (9.5, 16, 9.5), "dark")])
    # The main runs north-south in the model: the deck lays it with facing east (turned a quarter), so it runs along x
    # with the bay's row and joins its neighbours (Jams 2026-10-26: it was drawn across the run, in loose stubs).
    km("parkade_pipe", [box((6.5, 11, 0), (9.5, 14, 16), "pipe", north="pipe", south="pipe"), box((7.5, 14, 7.5), (8.5, 16, 8.5), "dark"),
                        box((7.5, 9.5, 7.5), (8.5, 11, 8.5), "brass"), box((6.5, 9, 6.5), (9.5, 9.5, 9.5), "brass")])
    km("parkade_fan", [box((3, 14, 6), (4, 16, 10), "dark"), box((12, 14, 6), (13, 16, 10), "dark"),
                       box((1, 7, 3), (15, 14, 13), "fan", north="grille", south="grille"),
                       box((2, 6, 4), (14, 7, 12), "fan"), box((2, 14, 4), (14, 14.01, 12), "fan")])
    piece_state("parkade_fixture", ["parkade_wheelstop", "parkade_cone", "parkade_pay", "parkade_extinguisher", "parkade_exit",
                                    "parkade_trolley", "parkade_mirror", "parkade_bollard", "parkade_pipe", "parkade_fan"])


# ---- the Lobby's walls (generation step 1, 2026-10-25) -----------------------------------------------------------

FULL = [0, 0, 16, 16]


office_clock = dial((236, 232, 218), 1700)

def office_poster(x, y):
    """A framed poster: a mountain at dusk over a blank caption band, in a thin black frame."""
    if x in (0, 15) or y in (0, 15):
        return (28, 28, 30, 255)
    if y >= 12:
        return shade((24, 24, 28), 0.95) if y != 12 else (60, 60, 64, 255)
    ridge = 7 + abs(x - 7) * 0.7 - 2.5 * h(x // 2, 0, 1702)
    if y > ridge:
        return shade((38, 40, 62), 0.9 + 0.1 * h(x, y, 1703))
    sky = [(232, 150, 92), (214, 120, 98), (160, 96, 120), (98, 80, 130)]
    return shade(sky[min(3, (11 - y) // 3)], 0.96 + 0.04 * h(x, y, 1704))


def office_print(x, y):
    """A framed print: pale faded bands of colour under glass, a beech frame and a white mount."""
    if x in (0, 15) or y in (0, 15):
        return shade((196, 160, 112), 0.88 + 0.1 * h(x, y, 1705))
    if x in (1, 14) or y in (1, 14):
        return (234, 230, 220, 255)
    bands = [(200, 170, 150), (170, 186, 180), (214, 200, 160), (160, 170, 196)]
    c = bands[((x + y // 2) // 3) % 4]
    return mix(c, (226, 222, 210), 0.35 + 0.1 * h(x, y, 1706))


def office_cork(x, y):
    """A corkboard: memos pinned up, one curled, a calendar page with its days crossed off, an aluminium frame."""
    if x in (0, 15) or y in (0, 15):
        return shade((168, 170, 172), 0.9 + 0.08 * h(x, y, 1707))
    c = shade((182, 136, 86), 0.8 + 0.18 * h(x, y, 1708))
    for (x0, y0, x1, y1, col) in ((2, 2, 7, 8, (238, 236, 226)), (9, 2, 13, 5, (240, 226, 120)), (9, 7, 13, 13, (238, 236, 226)),
                                  (2, 10, 6, 13, (176, 210, 228))):
        if x0 <= x <= x1 and y0 <= y <= y1:
            if y == y0 and x == (x0 + x1) // 2:
                return (40, 90, 170, 255)
            if x0 == 9 and y0 == 7 and (x + y) % 2 == 0 and y > 7 and h(x, y, 1709) > 0.4:
                return (190, 40, 40, 255)  # the days crossed off
            if (y - y0) % 2 == 1 and x0 < x < x1 and h(x, y, 1710) > 0.35:
                return shade(col, 0.55)
            return shade(col, 0.95 + 0.05 * h(x, y, 1711))
    return c


def office_whiteboard(x, y):
    """A whiteboard: grey ghosts of old diagrams wiped off, one box and an arrow still in blue, an aluminium frame."""
    if x in (0, 15) or y in (0, 15):
        return shade((178, 180, 184), 0.9 + 0.08 * h(x, y, 1712))
    c = shade((244, 244, 240), 0.97 + 0.03 * h(x, y, 1713))
    if h(x // 2, y // 2, 1714) > 0.82:
        c = mix(c, (190, 192, 196), 0.4)  # wiped, not clean
    if (3 <= x <= 7 and y in (3, 7)) or (x in (3, 7) and 3 <= y <= 7):
        return (50, 80, 160, 255)
    if y == 5 and 8 <= x <= 12 or (x == 12 and 5 <= y <= 11) or (y == 11 and 9 <= x <= 12):
        return (50, 80, 160, 255) if h(x, y, 1715) > 0.15 else c
    return c


def office_plan(x, y):
    """An evacuation plan: corridors in green on white, a red dot where you are, in a clip frame. It isn't this floor."""
    if x in (0, 15) or y in (0, 15):
        return (200, 200, 196, 255)
    c = (240, 240, 234, 255)
    if y in (1, 2):
        return (60, 150, 80, 255) if 2 <= x <= 13 else c
    grid = (x in (3, 8, 12) and 4 <= y <= 13) or (y in (5, 9, 13) and 3 <= x <= 12)
    if grid:
        return (90, 160, 100, 255) if h(x, y, 1716) > 0.12 else c
    if (x, y) in ((9, 10), (10, 10), (9, 11), (10, 11)):
        return (210, 40, 40, 255)
    return shade(c, 0.97 + 0.03 * h(x, y, 1717))


def office_alarm_face(x, y):
    """A fire alarm's pull station: red, a white handle bar, PULL as a row of white marks."""
    c = shade((196, 34, 30), 0.9 + 0.08 * h(x, y, 1718))
    if x in (0, 15) or y in (0, 15):
        return shade(c, 0.8)
    if 4 <= x <= 11 and 6 <= y <= 8:
        return (238, 236, 230, 255)
    if y == 11 and 4 <= x <= 11 and x % 2 == 0:
        return (238, 236, 230, 255)
    return c


def office_thermostat(x, y):
    """A thermostat: beige plastic, a small grey dial window, vents along the bottom."""
    c = shade((220, 212, 190), 0.94 + 0.05 * h(x, y, 1719))
    if x in (0, 15) or y in (0, 15):
        return shade(c, 0.86)
    if 4 <= x <= 11 and 3 <= y <= 8:
        return (120, 128, 120, 255) if not (x == 8 and y <= 6) else (200, 60, 40, 255)
    if y in (11, 13) and 3 <= x <= 12:
        return shade(c, 0.78)
    return c


def office_switch(x, y):
    """A light switch: an off-white plate, the rocker in the middle, a screw above and below it."""
    c = shade((232, 226, 210), 0.95 + 0.04 * h(x, y, 1720))
    if x in (0, 15) or y in (0, 15):
        return shade(c, 0.88)
    if 6 <= x <= 9 and 5 <= y <= 10:
        return shade(c, 1.04 if y < 8 else 0.86)
    if x in (7, 8) and y in (2, 13):
        return (150, 150, 146, 255)
    return c


def lobby_assets():
    for name, fn in (("office_clock", office_clock), ("office_poster", office_poster), ("office_print", office_print),
                     ("office_cork", office_cork), ("office_whiteboard", office_whiteboard), ("office_plan", office_plan),
                     ("office_alarm", office_alarm_face), ("office_thermostat", office_thermostat), ("office_switch", office_switch),
                     ("office_red", flat((186, 32, 28), 1721)), ("office_grey", flat((150, 152, 150), 1722))):
        tex(name, fn)
    O = {"particle": rf + "office_grey", "grey": rf + "office_grey", "dark": rf + "machine_dark", "red": rf + "office_red",
         "clock": rf + "office_clock", "poster": rf + "office_poster", "print": rf + "office_print", "cork": rf + "office_cork",
         "white": rf + "office_whiteboard", "plan": rf + "office_plan", "alarm": rf + "office_alarm", "therm": rf + "office_thermostat",
         "switch": rf + "office_switch", "chrome": rf + "mall_chrome"}
    G, D = "grey", "dark"

    def om(name, boxes, render=None):
        data = {"parent": "minecraft:block/block", "textures": O, "elements": els(*boxes)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)
    # Each hangs on the wall behind it (the block's south face, out of the block's back), its face to the north.
    # A grey plastic wall clock, stopped at twenty past eight.
    om("office_clock", wall_clock(5, G, "clock", D, 247.5, 112.5, hours=False))
    om("office_poster", [box((2, 0, 15.5), (14, 16, 16), D, north=("poster", FULL), skip=("south",))])
    om("office_print", [box((3, 2, 15.25), (13, 14, 16), D, north=("print", FULL), skip=("south",))])
    om("office_cork", [box((1, 1, 15.25), (15, 13, 16), G, north=("cork", FULL), skip=("south",))])
    om("office_whiteboard", [box((0, 2, 15.25), (16, 14, 16), G, north=("white", FULL), skip=("south",)),
                             box((1, 1.5, 13.5), (15, 2, 15.25), G), box((1, 2, 13.5), (15, 2.75, 14), G),
                             box((4, 2, 14), (6, 2.75, 15), "red"), box((7, 2, 14), (9, 2.75, 15), D)])
    om("office_plan", [box((3, 2, 15.5), (13, 14, 16), G, north=("plan", FULL), skip=("south",))])
    om("office_alarm", [box((5, 3, 14), (11, 11, 16), "red", north=("alarm", FULL), skip=("south",)),
                        box((6, 6, 13), (10, 7, 14), "chrome")])
    om("office_extinguisher", [box((6, 12, 14), (10, 13, 16), D), box((5.5, 0, 11), (10.5, 11, 16), "red", skip=("south",)),
                               box((6.5, 11, 12), (9.5, 12, 15), "red"), box((7, 12, 12.5), (9, 14, 14.5), D),
                               box((9, 13, 13), (12, 14, 14), D), box((11, 5, 12.5), (12, 13, 13.5), D),
                               box((5, 4, 10.75), (11, 5, 16), "chrome")])
    om("office_thermostat", [box((5, 7, 15), (11, 12, 16), G, north=("therm", FULL), skip=("south",))])
    om("office_switch", [box((6, 3, 15.25), (10, 8, 16), G, north=("switch", FULL), skip=("south",)),
                         box((7.25, 4.5, 14.75), (8.75, 6.5, 15.25), G)])
    piece_state("office_fixture", ["office_clock", "office_poster", "office_print", "office_cork", "office_whiteboard", "office_plan",
                                   "office_alarm", "office_extinguisher", "office_thermostat", "office_switch"])


# ---- the Lobby's rooms (generation step 2, 2026-10-25) ------------------------------------------------------------

def office_filing(x, y):
    """A filing cabinet's front: putty-grey steel, four drawers, a pull and a label slot on each."""
    c = shade((176, 174, 164), 0.92 + 0.06 * h(x, y, 1730))
    if x in (0, 15):
        return shade(c, 0.8)
    if y % 4 == 0:
        return shade(c, 0.7)
    if y % 4 == 2 and 6 <= x <= 9:
        return (90, 90, 88, 255)
    if y % 4 == 1 and 10 <= x <= 12:
        return (232, 228, 214, 255)
    return c


def office_vending(top):
    """A vending machine: below, the pick-up flap and coin slot in red; above, rows of snacks behind lit glass."""
    def fn(x, y):
        if not top:
            c = shade((168, 32, 30), 0.9 + 0.06 * h(x, y, 1731))
            if 2 <= x <= 11 and 9 <= y <= 13:
                return (24, 24, 26, 255) if y > 9 else (60, 60, 64, 255)
            if 12 <= x <= 14 and 2 <= y <= 13:
                return (40, 40, 44, 255) if y not in (4, 5) or x != 13 else (200, 196, 120, 255)
            if 2 <= x <= 11 and y <= 7:
                return wares(x, y + 16)
            return c
        if x in (0, 15) or y in (0, 1):
            return shade((168, 32, 30), 0.9)
        if 12 <= x <= 14:
            return (36, 36, 40, 255) if y % 3 else (90, 200, 120, 255)
        if x >= 12:
            return shade((168, 32, 30), 0.9)
        return wares(x, y)
    return fn


def wares(x, y):
    """Snacks in their coils behind the glass, a shelf every four rows, the packet colours lit from inside."""
    if y % 4 == 3:
        return (130, 132, 136, 255)
    cols = [(220, 170, 40), (60, 120, 200), (200, 60, 60), (90, 170, 80), (230, 220, 200)]
    c = cols[((x - 1) // 2 + y // 4) % 5]
    if x % 2 == 1:
        return shade(c, 0.75)
    return shade(c, 1.0 + 0.05 * h(x, y, 1732))


def office_copier(x, y):
    """A photocopier's front: two paper trays, an output tray, the brand stripe."""
    c = shade((214, 212, 204), 0.94 + 0.04 * h(x, y, 1733))
    if y in (5, 10):
        return shade(c, 0.72)
    if y in (7, 12) and 5 <= x <= 10:
        return (110, 112, 116, 255)
    if y == 2 and 2 <= x <= 6:
        return (70, 110, 170, 255)
    return c


def office_box(x, y):
    """An archive box: brown card, a hand hole, a label with a scrawl on it."""
    c = shade((176, 140, 92), 0.88 + 0.08 * h(x, y // 2, 1734))
    if x in (0, 15) or y in (0, 15):
        return shade(c, 0.8)
    if 6 <= x <= 9 and 3 <= y <= 4:
        return (60, 44, 30, 255)
    if 4 <= x <= 11 and 8 <= y <= 12:
        if y in (9, 11) and 5 <= x <= 10 and h(x, y, 1735) > 0.3:
            return (60, 60, 70, 255)
        return (236, 232, 218, 255)
    return c


def office_seat(x, y):
    return shade((60, 76, 120), 0.86 + 0.12 * h(x, y, 1736))


def office_mesh(x, y):
    """A wire waste bin's side: grey mesh, see-through."""
    if x % 3 == 0 or y % 3 == 0 or y == 15:
        return shade((120, 122, 124), 0.9 + 0.08 * h(x, y, 1737))
    return (0, 0, 0, 0)


def office_water(x, y):
    """A cooler's bottle: pale blue water, a lighter rib round it, mostly see-through."""
    c = (150, 196, 230, 150)
    if y in (4, 11):
        c = (190, 220, 240, 170)
    return c


def lobby_room_assets():
    for name, fn in (("office_filing", office_filing), ("office_vending", office_vending(False)), ("office_vending_top", office_vending(True)),
                     ("office_copier", office_copier), ("office_box", office_box), ("office_seat", office_seat), ("office_mesh", office_mesh),
                     ("office_water", office_water), ("office_white", flat((226, 224, 216), 1738)), ("office_putty", flat((176, 174, 164), 1739)),
                     ("office_coat", flat((52, 50, 58), 1740, 0.12)), ("office_pot", flat((150, 82, 52), 1741, 0.1)),
                     ("office_dead", flat((112, 92, 50), 1742, 0.2)), ("office_card", flat((176, 140, 92), 1743))):
        tex(name, fn)
    F = {"particle": rf + "office_putty", "putty": rf + "office_putty", "filing": rf + "office_filing", "dark": rf + "machine_dark",
         "chrome": rf + "mall_chrome", "red": rf + "office_red", "vend": rf + "office_vending", "vend_top": rf + "office_vending_top",
         "copier": rf + "office_copier", "white": rf + "office_white", "box": rf + "office_box", "card": rf + "office_card",
         "seat": rf + "office_seat", "mesh": rf + "office_mesh", "water": rf + "office_water", "coat": rf + "office_coat",
         "pot": rf + "office_pot", "dead": rf + "office_dead"}
    P, D, C = "putty", "dark", "chrome"

    def fm(name, boxes, render=None):
        data = {"parent": "minecraft:block/block", "textures": F, "elements": els(*boxes)}
        if render:
            data["render_type"] = "minecraft:" + render
        model(name, data)
    # Each stands with its back to the wall behind it (the block's south side), its front to the north.
    fm("office_filing", [box((2, 0, 4), (14, 16, 16), P, north=("filing", FULL))])
    # Two blocks tall (Jams 2026-10-26): the cabinet to about chest height, the bottle upside down on it, reaching past
    # the block's top (the block over it is always left clear).
    fm("office_cooler", [box((3.5, 0, 4.5), (12.5, 18, 13.5), "white"), box((3, 18, 4), (13, 19, 14), D),
                         box((5, 12, 3.5), (6.5, 13.5, 4.5), "chrome"), box((9.5, 12, 3.5), (11, 13.5, 4.5), "red"),
                         box((4.5, 8, 3.25), (11.5, 9, 4.5), D), box((4, 0, 4), (12, 1, 4.5), D),
                         box((7, 19, 8), (9, 20, 10), "water"), box((4.5, 20, 5.5), (11.5, 30, 12.5), "water")], render="translucent")
    fm("office_vending", [box((1, 0, 3), (15, 16, 16), "red", north=("vend", FULL))])
    fm("office_vending_top", [box((1, 0, 3), (15, 16, 16), "red", north=("vend_top", FULL))])
    fm("office_copier", [box((1, 0, 3), (15, 10, 15), "white", north=("copier", FULL)), box((1, 10, 3), (15, 11, 15), D),
                         box((2, 11, 4), (14, 11.5, 14), "white"), box((9, 11, 3), (14, 12.5, 6), D),
                         box((15, 6, 5), (16, 7, 13), "white")])
    # Two archive boxes, one on the other, filling the block's height, back to the wall like the filing cabinet under
    # them, so the next block's boxes sit right on these (Jams 2026-10-26: they floated and stood offset).
    fm("office_boxes", [box((2, 0, 3.5), (14, 8, 15.5), "card", north=("box", FULL), south=("box", FULL)),
                        box((2.25, 8, 3.75), (13.75, 16, 15.25), "card", north=("box", FULL), south=("box", FULL))])
    fm("office_coat", [box((5, 0, 5), (11, 1, 11), D), box((7.5, 1, 7.5), (8.5, 16, 8.5), D),
                       box((5, 14, 7.5), (11, 15, 8.5), D), box((7.5, 14, 5), (8.5, 15, 11), D),
                       # A coat hung on it: shoulders on the hook, the body falling from them, a sleeve each side.
                       box((5, 12.5, 6), (11, 13.75, 7.5), "coat"), box((5.5, 5, 6.25), (10.5, 12.5, 7.5), "coat"),
                       box((4.5, 6.5, 6.5), (5.5, 12.75, 7.5), "coat"), box((10.5, 6.5, 6.5), (11.5, 12.75, 7.5), "coat"),
                       box((7, 12.5, 5.75), (9, 14, 6), "coat")])
    # A wire bin: four thin mesh walls, each with a face out and a face in, so looking into it shows its far sides
    # (Jams 2026-10-26: they were missing), a rim and a solid floor.
    fm("office_bin", [((5, 0, 5), (11, 8, 5.5), {"north": "mesh", "south": "mesh"}),
                      ((5, 0, 10.5), (11, 8, 11), {"north": "mesh", "south": "mesh"}),
                      ((5, 0, 5.5), (5.5, 8, 10.5), {"east": "mesh", "west": "mesh"}),
                      ((10.5, 0, 5.5), (11, 8, 10.5), {"east": "mesh", "west": "mesh"}),
                      box((5.5, 0, 5.5), (10.5, 0.5, 10.5), D),
                      box((4.75, 7.5, 4.75), (11.25, 8, 5.5), D), box((4.75, 7.5, 10.5), (11.25, 8, 11.25), D),
                      box((4.75, 7.5, 5.5), (5.5, 8, 10.5), D), box((10.5, 7.5, 5.5), (11.25, 8, 10.5), D)], render="cutout")
    fern = [box((5, 0, 5), (11, 5, 11), "pot"), box((5.5, 4.5, 5.5), (10.5, 5, 10.5), D),
            box((7.5, 5, 7.5), (8.5, 10, 8.5), "dead"), box((4, 8, 7.5), (8, 9, 8.5), "dead"), box((8, 10, 7.5), (12, 11, 8.5), "dead"),
            box((7.5, 9, 4), (8.5, 10, 8), "dead"), box((7.5, 11, 8), (8.5, 12, 12), "dead"), box((3, 7, 7.5), (4, 8, 8.5), "dead"),
            box((7.5, 12, 11.5), (8.5, 13, 12.5), "dead")]
    fm("office_fern", fern)
    # Part 6 was a stack of chairs, scrapped (Jams 2026-10-26); any already placed show as archive boxes.
    piece_state("lobby_furniture", ["office_filing", "office_cooler", "office_vending", "office_vending_top", "office_copier",
                                     "office_boxes", "office_boxes", "office_coat", "office_bin", "office_fern"])


if __name__ == "__main__":
    if sys.argv[1:] == ["rf156"]:
        rf156_assets()
        rf161_assets()
        rf164_assets()
        rf165_assets()
        rf172_assets()
        rf176_assets()
        mall_polish_assets()
        polish16_assets()
    elif sys.argv[1:] == ["rf161"]:
        rf161_assets()
        rf164_assets()
        rf165_assets()
        rf172_assets()
        rf176_assets()
    elif sys.argv[1:] == ["rf164"]:
        rf164_assets()
    elif sys.argv[1:] == ["rf165"]:
        rf165_assets()
    elif sys.argv[1:] == ["rf172"]:
        rf172_assets()
    elif sys.argv[1:] == ["rf176"]:
        rf176_assets()
    elif sys.argv[1:] == ["mall"]:
        rf156_assets()
        mall_polish_assets()
    elif sys.argv[1:] == ["lobby"]:
        lobby_assets()
        lobby_room_assets()
    elif sys.argv[1:] == ["polish16"]:
        rf156_assets()
        polish16_assets()
    else:
        main()
        rf156_assets()
        rf161_assets()
        rf164_assets()
        rf165_assets()
        rf172_assets()
        rf176_assets()
        mall_polish_assets()
        polish16_assets()
        lobby_assets()
        lobby_room_assets()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
