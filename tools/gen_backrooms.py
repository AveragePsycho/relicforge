"""Generates the Backrooms blocks' textures, models and blockstates (Level 0: carpet, damp and soaked;
ceiling tiles, stained, missing and vents; three wallpapers with baseboard and crown trims and their wear
(outlets, vents, water streaks, tears); the ledge, fluorescent panels, office doors, stairs; and the
cubicle farm: partitions, desks, chairs, monitors).
Pure Python, no PIL, deterministic: python3 tools/gen_backrooms.py"""
import json, os, struct, zlib
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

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
        else:  # plain: a faint fleck, no pattern
            k = 0.97 + 0.03 * h(x, y, 5)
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


DOOR = (176, 160, 128)
FRAME = (96, 84, 70)


def door_leaf(x, y):
    """The door itself: a dark-stained veneer, the grain running up it."""
    k = 0.92 + 0.05 * h(x, 0, 60) + 0.04 * h(x, y // 3, 61)
    if h(x, y // 5, 62) > 0.93:
        k *= 0.9
    return shade(DOOR, k)


def door_casing(x, y):
    """The hollow metal frame round it, painted brown, a little scuffed."""
    k = 0.96 + 0.06 * h(x, y, 63)
    if h(x // 2, y // 3, 64) > 0.9:
        k *= 1.1
    return shade(FRAME, k)


def door_glass(x, y):
    """Wired glass in the vision panel: dark, a diamond wire mesh, a pale sheen across one corner."""
    c = (60, 68, 74)
    if (x + y) % 4 == 0 or (x - y) % 4 == 0:
        c = (86, 92, 96)
    if 7 <= x + y <= 9:
        c = mix(c, (170, 180, 186), 0.35)
    return c[:3] + (255,)


def troffer_lens(on):
    """The prismatic lens of a fluorescent troffer; on, two tubes glow brighter through it."""
    def fn(x, y):
        prism = (x + y) % 3 == 0
        if on:
            tube = 0.0 if x in (4, 5, 10, 11) else 0.05 if x in (3, 6, 9, 12) else 0.09
            return shade((252, 252, 242), (0.97 if prism else 1.0) - tube)
        return shade((122, 122, 116), (0.92 if prism else 1.0) * (0.95 + 0.05 * h(x, y, 65)))
    return fn


def troffer_frame(x, y):
    return shade((206, 206, 198), 0.94 + 0.06 * h(x, y, 66))


def vent_louvre(x, y):
    return shade((150, 150, 144), 0.85 + 0.2 * (y % 4 == 0) + 0.04 * h(x, y, 67))


def vent_dark(x, y):
    return shade((34, 33, 31), 0.85 + 0.25 * h(x, y, 68))


def desk_drawers(x, y):
    """The pedestal's drawer fronts (u 0..6 of the model's north face, v 3..16): a pencil drawer, a box drawer
    and a deep file drawer, each with a shadow line under it."""
    if x >= 6 or y < 3:
        return laminate_side(x, y)
    if y in (6, 10) or x in (0, 5):
        return shade(LAMINATE, 0.62)
    return shade(LAMINATE, 0.9 + 0.05 * h(x, y, 69))


def keyboard(x, y):
    """A beige keyboard seen from above: rows of keys, a darker gap between them."""
    if y in (0, 15) or x in (0, 15):
        return shade(PLASTIC, 0.85)
    if y % 3 == 0 or x % 2 == 0 and y < 12:
        return shade(PLASTIC, 0.72)
    return shade(PLASTIC, 1.0 + 0.04 * h(x, y, 70))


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


TORN_EDGE = (244, 238, 220)
GLUE = (196, 164, 108)
DRYWALL = (200, 192, 170)


def tear_span(piece, mirror, y):
    """Where one tear crosses texture row y of a piece: (left, right) in pixels, or None. A tear runs down a wall
    two or three blocks long: "top" starts it in a ragged point and widens it, "mid" carries it on, "end" stops it
    at a ragged bottom edge where the torn strip still hangs on (the flap in the end model). The span meets
    itself at every block edge (centre 7.5, half width 3.4), so the pieces join into one tear at any length.
    mirror flips the tear's lean, so neighbouring tears don't repeat."""
    yc = y + 0.5
    if piece == "top":
        if yc < 2.5:
            return None
        t = (yc - 2.5) / 13.5
        c, w = 5.6 + 1.9 * t, 0.8 + 2.6 * t ** 0.6
    elif piece == "mid":
        import math
        s = math.sin(math.pi * yc / 16)
        c, w = 7.5 + 1.3 * s, 3.4 + 0.8 * s
    else:
        if yc > 11.5:
            return None
        t = yc / 10
        c, w = 7.5 + 0.9 * t, 3.4 + 0.4 * t
    salt = {"top": 0, "mid": 1, "end": 2}[piece]
    left = c - w + 0.9 * (h(y, salt, 46) - 0.5)
    right = c + w + 0.9 * (h(y, salt, 47) - 0.5)
    if mirror:
        left, right = 16 - right, 16 - left
    return left, right


def tear_bottom(piece, mirror, x):
    """The ragged edge a tear's end stops at, per column (the flap hangs from it)."""
    u = 15 - x if mirror else x
    return 9.0 + 1.6 * h(u, 3, 48)


def decor_tear(base, piece, mirror, trim):
    """Paper torn away in one long strip: bare plaster (with dried paste and scraps of paper backing still on it)
    where it's gone, the shadow of the paper's edge across the top of the gap, and the torn edge showing the
    paper's pale core all round. Rows of a baseboard or crown trim stay whole."""
    kept = range(13, 16) if trim == "base" else range(0, 3) if trim == "crown" else ()
    def gone(x, y):
        if x < 0 or x > 15 or y in kept:
            return False
        if y < 0 or y > 15:  # off the block: carries on into the next piece, about where it left this one
            if y < 0 and piece == "top" or y > 15 and piece == "end":
                return False
            y = min(15, max(0, y))
            span = tear_span(piece, mirror, y)
            return span is not None and span[0] <= x + 0.5 < span[1]
        span = tear_span(piece, mirror, y)
        if span is None or not span[0] <= x + 0.5 < span[1]:
            return False
        if piece == "top":
            u = 15 - x if mirror else x
            if y + 0.5 < 2.5 + 2.2 * h(u, 4, 49):
                return False
        if piece == "end" and y + 0.5 > tear_bottom(piece, mirror, x):
            return False
        return True
    def near(x, y, r):
        return any(gone(x + dx, y + dy) for dx in range(-r, r + 1) for dy in range(-r, r + 1) if abs(dx) + abs(dy) <= r)
    def fn(x, y):
        c = base(x, y)
        u = 15 - x if mirror else x
        yy = y + 16 * {"top": 0, "mid": 1, "end": 2}[piece]  # down the whole tear, so its marks run on across blocks
        if gone(x, y):
            p = shade(DRYWALL, 0.9 + 0.08 * h(x, y, 44))
            if h(u // 2, yy // 3, 50) > 0.6:
                p = mix(p, GLUE, 0.35 + 0.2 * h(x, y, 57))  # dried paste, browned
            elif h(u, yy // 3, 51) > 0.82:
                p = shade(p, 0.9)  # a scrape running down
            if not gone(x, y - 1):
                return shade(p, 0.66)  # the paper's edge throws a shadow across the top
            if not gone(x - 1 if not mirror else x + 1, y):
                return shade(p, 0.84)
            return p
        if near(x, y, 1):
            return mix(c, TORN_EDGE, 0.45 + 0.3 * h(x, y, 52))  # the torn edge, the paper's pale core
        if near(x, y, 2) and h(x, y, 58) > 0.35:
            return shade(c, 0.9)  # the paper lifting and browning round the tear
        if gone(x, y + 3) and h(x, y, 59) > 0.5:
            return shade(c, 1.04)
        return c
    return fn


def tear_flap(x, y):
    """The back of the torn strip, hanging off the bottom of the tear: off-white paper, browned with old paste,
    darker where it folds over at the top, its torn end ragged (cut out) and its edge showing the paper's pattern side.
    Rows 2-7 are the strip's face, row 0-1 its fold; the flap model uses columns 0-7."""
    if y >= 6 + int(2.2 * h(x, 0, 60)):
        return (0, 0, 0, 0)
    c = shade((228, 218, 188), 0.94 + 0.06 * h(x, y, 53))
    if h(x // 2, y // 2, 54) > 0.55:
        c = mix(c, GLUE, 0.4)
    if y <= 2:
        c = shade(c, 0.78 + 0.07 * y)
    if x == 0 or x == 7:
        c = shade(c, 0.85)
    return c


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


def default_uv(face, f, t):
    """Minecraft's own uv for a face of an element with none given (pixels)."""
    return {"north": [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]], "south": [f[0], 16 - t[1], t[0], 16 - f[1]],
            "west": [f[2], 16 - t[1], t[2], 16 - f[1]], "east": [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]],
            "up": [f[0], f[2], t[0], t[2]], "down": [f[0], 16 - t[2], t[0], 16 - f[2]]}[face]


def fit(a, b):
    """One axis of a uv pulled back onto the texture: an element poking out of its block (a rail post 23 px tall, a
    lamp hung below its block) otherwise gets a uv off the texture's edge and draws a neighbour's pixels."""
    lo, hi = min(a, b), max(a, b)
    if lo >= 0 and hi <= 16:
        return a, b
    if hi - lo > 16:
        return (0, 16) if a <= b else (16, 0)
    shift = -16 * (lo // 16)
    if hi + shift > 16:
        shift = 16 - hi
    return a + shift, b + shift


def fit_uvs(data):
    """Gives every face of a model that would fall off its texture a uv that stays on it (rf161; shared since rf464,
    when troffer frames and door casings standing proud of the wall drew a neighbour's green and red)."""
    for e in data.get("elements", []):
        for face, d in e["faces"].items():
            if "uv" in d:
                continue
            uv = default_uv(face, e["from"], e["to"])
            u0, u1 = fit(uv[0], uv[2])
            v0, v1 = fit(uv[1], uv[3])
            if [u0, v0, u1, v1] != uv:
                d["uv"] = [round(u0, 3), round(v0, 3), round(u1, 3), round(v1, 3)]
    return data


def model(name, data):
    fit_uvs(data)
    tidy(data)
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


def el(a, b, faces):
    """One element; faces maps direction -> texture key, or (key, uv), or (key, uv, cullface)."""
    out = {}
    for d, f in faces.items():
        f = (f,) if isinstance(f, str) else f
        face = {"texture": "#" + f[0]}
        if len(f) > 1 and f[1]:
            face["uv"] = f[1]
        if len(f) > 2 and f[2]:
            face["cullface"] = d
        out[d] = face
    return {"from": a, "to": b, "faces": out}


def ring(z0, z1, inner, outer, faces_out, key):
    """Four strips framing the square inner..16-inner out to outer..16-outer, from z0 to z1 (north faces out)."""
    lo, hi, a, b = outer, 16 - outer, inner, 16 - inner
    f = lambda extra: dict({"north": key, "south": key}, **extra) if faces_out else dict({"north": key}, **extra)
    return [el([lo, lo, z0], [hi, a, z1], f({"up": key, "east": key, "west": key, "down": key})),
            el([lo, b, z0], [hi, hi, z1], f({"down": key, "east": key, "west": key, "up": key})),
            el([lo, a, z0], [a, b, z1], f({"east": key, "west": key})),
            el([b, a, z0], [hi, b, z1], f({"west": key, "east": key}))]


def main():
    for d in (TEX, MODELS, STATES):
        os.makedirs(d, exist_ok=True)
    tex("backrooms_carpet", carpet)
    tex("backrooms_ceiling", ceiling)
    tex("backrooms_ledge_side", ledge_side)
    tex("office_door_leaf", door_leaf)
    tex("office_door_casing", door_casing)
    tex("office_door_glass", door_glass)
    tex("fluorescent_lens_on", troffer_lens(True))
    tex("fluorescent_lens_off", troffer_lens(False))
    tex("fluorescent_frame", troffer_frame)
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
        lens = rf + ("fluorescent_lens_on" if lit == "true" else "fluorescent_lens_off")
        for mount, side in mounts.items():
            # A troffer: the lens a pixel up inside a painted metal frame that stands half a pixel proud.
            els = [el([0, 0, 1], [16, 16, 16], {"north": "lens", "south": ("side", None, 1), "east": ("side", None, 1),
                                                "west": ("side", None, 1), "up": ("side", None, 1), "down": ("side", None, 1)}),
                   el([0, 0, 0], [16, 1, 1], {"north": ("side", None, 1), "east": ("side", None, 1), "west": ("side", None, 1), "down": ("side", None, 1)}),
                   el([0, 15, 0], [16, 16, 1], {"north": ("side", None, 1), "east": ("side", None, 1), "west": ("side", None, 1), "up": ("side", None, 1)}),
                   el([0, 1, 0], [1, 15, 1], {"north": ("side", None, 1), "west": ("side", None, 1)}),
                   el([15, 1, 0], [16, 15, 1], {"north": ("side", None, 1), "east": ("side", None, 1)})]
            els += ring(-0.5, 1, 2, 1, False, "frame")
            model("fluorescent_panel_%s_%s" % (on, mount), {"parent": "minecraft:block/block", "textures": {
                "particle": side, "lens": lens, "frame": rf + "fluorescent_frame", "side": side}, "elements": els})
        for facing, rot in turn.items():
            for flick in ("true", "false"):
                for p in range(3):
                    mount = "ceiling" if facing in ("up", "down") else "wall_%d" % p
                    v = {"model": rf + "fluorescent_panel_%s_%s" % (on, mount)}
                    v.update(rot)
                    variants["facing=%s,flickers=%s,lit=%s,pattern=%d" % (facing, flick, lit, p)] = v
    state("fluorescent_panel", {"variants": variants})

    # Office doors: one-sided, the door on the model's north side, its back and edges the wall's wallpaper
    # (the lower half's back has the baseboard). A metal casing stands half a pixel proud of the wall; the leaf
    # sits a pixel back in it, a wired-glass vision panel set another pixel deeper, a lever handle, a kick plate
    # and a threshold. Flipped ones hang upside down (x 180, which also turns the north side south, so they take
    # the opposite facing's turn).
    opposite = {"north": "south", "east": "west", "south": "north", "west": "east"}
    variants = {}
    for half in ("lower", "upper"):
        for p in range(3):
            wall = rf + "backrooms_wallpaper_%d" % p
            back = wall + ("_base" if half == "lower" else "")
            name = "office_door_%s_%d" % (half, p)
            t = {"particle": rf + "office_door_leaf", "leaf": rf + "office_door_leaf", "casing": rf + "office_door_casing",
                 "glass": rf + "office_door_glass", "metal": rf + "office_chrome", "back": back, "edge": wall}
            edges = {"south": ("back", None, 1), "east": ("edge", None, 1), "west": ("edge", None, 1),
                     "up": ("edge", None, 1), "down": ("edge", None, 1)}
            cas = {"north": "casing", "east": "casing", "west": "casing"}
            if half == "lower":
                els = [el([0, 0, 1], [16, 16, 16], dict(edges, north="leaf")),
                       el([0, 0, -0.5], [2, 16, 1], dict(cas, down=("casing", None, 1))),
                       el([14, 0, -0.5], [16, 16, 1], dict(cas, down=("casing", None, 1))),
                       el([2, 0, -0.5], [14, 0.5, 1], {"north": "metal", "up": "metal"}),            # threshold
                       el([2.5, 0.5, 0.5], [13.5, 3.5, 1], {"north": "metal", "up": "metal", "east": "metal", "west": "metal"}),  # kick plate
                       el([11, 11.5, 0], [13, 15, 1], {"north": "metal", "up": "metal", "down": "metal", "east": "metal", "west": "metal"}),  # rose
                       el([8, 13, -1.25], [12.5, 14, 0], {"north": "metal", "up": "metal", "down": "metal", "east": "metal", "west": "metal"}),  # lever
                       el([11.5, 10, 0.25], [12.5, 11, 1], {"north": "casing", "up": "metal", "down": "metal", "east": "metal", "west": "metal"})]  # lock
            else:
                lf = {"north": "leaf"}
                els = [el([0, 0, 2], [16, 16, 16], dict(edges, north="glass")),
                       el([2, 0, 1], [5, 14, 2], dict(lf, east="leaf")),
                       el([11, 0, 1], [14, 14, 2], dict(lf, west="leaf")),
                       el([5, 0, 1], [11, 3, 2], dict(lf, up="leaf")),
                       el([5, 10, 1], [11, 14, 2], dict(lf, down="leaf")),
                       el([0, 0, -0.5], [2, 14, 1], cas),
                       el([14, 0, -0.5], [16, 14, 1], cas),
                       el([0, 14, -0.5], [16, 16, 1], dict(cas, up=("casing", None, 1), down="casing")),
                       # The wall behind the casing, out to the leaf's plane (z 1, like the lower half): without it
                       # the glass's extra pixel of depth left a see-through slot down both sides and across the
                       # top, the wallpaper looking set back from the casing (Jams 2026-10-31).
                       el([0, 0, 1], [2, 16, 2], {"west": ("edge", None, 1), "up": ("edge", None, 1)}),
                       el([14, 0, 1], [16, 16, 2], {"east": ("edge", None, 1), "up": ("edge", None, 1)}),
                       el([2, 14, 1], [14, 16, 2], {"up": ("edge", None, 1)})]
            model(name, {"parent": "minecraft:block/block", "textures": t, "elements": els})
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
    for name in ("backrooms_ceiling_stained",):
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
    # A return-air vent: a metal flange half a pixel proud of the tiles, slanted louvres set into a dark
    # throat two pixels deep.
    tex("backrooms_vent_louvre", vent_louvre)
    tex("backrooms_vent_dark", vent_dark)
    vt = {"particle": rf + "backrooms_ceiling_vent", "tile": rf + "backrooms_ceiling", "metal": rf + "backrooms_vent_louvre",
          "dark": rf + "backrooms_vent_dark"}
    cull = lambda k: (k, None, 1)
    vels = [el([0, 3, 0], [16, 16, 16], {"down": "dark", "up": cull("tile"), "north": cull("tile"), "south": cull("tile"),
                                         "east": cull("tile"), "west": cull("tile")})]
    for a, b in (([0, 0, 0], [16, 3, 2]), ([0, 0, 14], [16, 3, 16]), ([0, 0, 2], [2, 3, 14]), ([14, 0, 2], [16, 3, 14])):
        f = {"down": cull("tile"), "north": "metal", "south": "metal", "east": "metal", "west": "metal"}
        for d, axis, edge in (("north", 2, 0), ("south", 2, 16), ("west", 0, 0), ("east", 0, 16)):
            if (a if edge == 0 else b)[axis] == edge:
                f[d] = ("tile", [0, 13, 16, 16], 1)
        vels.append(el(a, b, f))
    for a, b in (([1, -0.5, 1], [15, 0, 2]), ([1, -0.5, 14], [15, 0, 15]), ([1, -0.5, 2], [2, 0, 14]), ([14, -0.5, 2], [15, 0, 14])):
        vels.append(el(a, b, {d: "metal" for d in ("down", "north", "south", "east", "west")}))
    for z in range(3, 14, 2):
        vels.append({"from": [2, 0.5, z], "to": [14, 2.75, z + 0.4], "rotation": {"origin": [8, 1.6, z + 0.2], "axis": "x", "angle": 45},
                     "faces": {"north": {"texture": "#metal"}, "south": {"texture": "#metal"}, "down": {"texture": "#metal"}}})
    model("backrooms_ceiling_vent", {"parent": "minecraft:block/block", "textures": vt, "elements": vels})
    model("backrooms_ceiling_missing", {"parent": "minecraft:block/block", "textures": t, "elements": els})
    state("backrooms_ceiling", {"variants": {
        "tile=plain": {"model": rf + "backrooms_ceiling"},
        "tile=stained": [{"model": rf + "backrooms_ceiling_stained", "y": r} for r in (0, 90, 180, 270)],
        "tile=missing": {"model": rf + "backrooms_ceiling_missing"},
        "tile=vent": {"model": rf + "backrooms_ceiling_vent"}}})

    # Wallpaper wear, baked per pattern and trim; the decor on the model's north and south faces, turned for axis z.
    # rf371: a tear is one strip down two or three blocks (peel starts it, peel_mid carries it on, peel_end stops it
    # with the torn strip hanging off), on one face only: tear bit 0 turns it to the south face (east for axis z),
    # bit 1 leans it the other way.
    decor_fns = {"outlet": decor_outlet, "vent": decor_vent, "streak": lambda b: decor_streak(b, False),
                 "streak_end": lambda b: decor_streak(b, True)}
    tears = {"peel": "top", "peel_mid": "mid", "peel_end": "end"}
    tex("backrooms_wallpaper_flap", tear_flap)
    variants = {}
    for p in range(3):
        for trim, suffix in (("none", ""), ("base", "_base"), ("crown", "_crown")):
            plain = "backrooms_wallpaper_%d%s" % (p, suffix)
            base_fn = paper(p) if trim == "none" else trimmed(paper(p), trim == "base")
            for decor in ("none",) + tuple(decor_fns) + tuple(tears):
                for tear in range(4):
                    mirror = tear >> 1
                    if decor == "none":
                        m = plain
                    elif decor in tears:
                        m = "%s_%s%s" % (plain, decor, "_m" if mirror else "")
                        if tear & 1 == 0:
                            piece = tears[decor]
                            tex(m, decor_tear(base_fn, piece, mirror, trim))
                            mt = {"particle": rf + plain, "decor": rf + m, "side": rf + plain,
                                  "end": rf + "backrooms_wallpaper_%d" % p, "flap": rf + "backrooms_wallpaper_flap"}
                            mod = cube(mt, {"north": "decor", "south": "side", "east": "side", "west": "side", "up": "end", "down": "end"})
                            if piece == "end":
                                # The torn strip, still stuck on at the bottom of the tear, folded down and out
                                # off the wall with its pale back to the room. Texture x runs east to west on a north face.
                                span = tear_span("end", mirror, 9)
                                x0, x1 = 16 - span[1] + 0.3, 16 - span[0] - 0.3
                                hinge = 16 - 9.6
                                flap = el([x0, hinge - 5.5, -0.35], [x1, hinge, -0.1], {
                                    "north": ("flap", [0, 0, 8, 8]), "south": ("side", [16 - x1, 16 - hinge, 16 - x0, 21.5 - hinge]),
                                    "east": ("flap", [0, 0, 1, 5.5]), "west": ("flap", [7, 0, 8, 5.5]), "down": ("flap", [0, 5, 8, 5.5]),
                                    "up": ("flap", [0, 0, 8, 0.5])})
                                flap["rotation"] = {"origin": [(x0 + x1) / 2, hinge, 0], "axis": "x", "angle": 22.5}
                                mod["elements"].append(flap)
                                mod["render_type"] = "minecraft:cutout"  # the flap's torn end
                            model(m, mod)
                    else:
                        m = "%s_%s" % (plain, decor)
                        if tear == 0:
                            tex(m, decor_fns[decor](base_fn))
                            mt = {"particle": rf + plain, "decor": rf + m, "side": rf + plain, "end": rf + "backrooms_wallpaper_%d" % p}
                            mod = cube(mt, {"north": "decor", "south": "decor", "east": "side", "west": "side", "up": "end", "down": "end"})
                            # Outlets and vents stand off the paper on both faces: a cover plate, a grille.
                            plate = {"outlet": ([6, 5], [10, 13], [7, 4, 8, 5]), "vent": ([2, 8], [14, 15], [3, 1, 4, 2])}.get(decor)
                            if plate:
                                (x0, y0), (x1, y1), rim = plate
                                sides = {d: ("decor", rim) for d in ("up", "down", "east", "west")}
                                mod["elements"] += [el([x0, y0, -0.4], [x1, y1, 0], dict(sides, north="decor")),
                                                    el([x0, y0, 16], [x1, y1, 16.4], dict(sides, south="decor"))]
                            model(m, mod)
                    for axis in ("x", "z"):
                        v = {"model": rf + m}
                        turn = (90 if axis == "z" and decor != "none" else 0) + (180 if decor in tears and tear & 1 else 0)
                        if turn:
                            v["y"] = turn
                        variants["axis=%s,decor=%s,pattern=%d,tear=%d,trim=%s" % (axis, decor, p, tear, trim)] = v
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
    tex("office_desk_drawers", desk_drawers)
    tex("office_keyboard", keyboard)
    dt = {"particle": rf + "office_desk_top", "top": rf + "office_desk_top", "side": rf + "office_desk_side",
          "drawers": rf + "office_desk_drawers", "metal": rf + "office_chrome"}
    dside = {"north": "side", "south": "side", "east": "side", "west": "side", "up": "top", "down": "side"}
    every = {"north": False, "south": False, "east": False, "west": False, "up": False, "down": False}
    pull = {d: "metal" for d in ("north", "up", "down", "east", "west")}
    # Desks: pushed end to end into one long desk (section), a panel leg at the low-x end, a drawer pedestal at
    # the high-x end, the top and a modesty panel running between; a desk on its own has both.
    leg = box([0.5, 0, 1], [2, 13, 15], every, dside)
    pedestal = [el([10, 0, 1], [15.5, 13, 15], {"north": "drawers", "south": "side", "east": "side", "west": "side", "down": "side"}),
                el([11.5, 11.25, 0.4], [14, 11.75, 1], pull),
                el([11.5, 7.5, 0.4], [14, 8, 1], pull),
                el([11.5, 3, 0.4], [14, 3.5, 1], pull)]
    top = box([0, 13, 0], [16, 15, 16], every, dside)
    modesty = lambda x0, x1: box([x0, 4, 13.5], [x1, 13, 15], every, dside)
    desks = {"single": [top, leg, modesty(2, 10)] + pedestal,
             "leg": [top, leg, modesty(2, 16)],
             "middle": [top, modesty(0, 16)],
             "pedestal": [top, modesty(0, 10)] + pedestal}
    for section, els in desks.items():
        model("office_desk" + ("" if section == "single" else "_" + section),
              {"parent": "minecraft:block/block", "textures": dt, "elements": els})
    ct = {"particle": rf + "office_chair", "seat": rf + "office_chair", "metal": rf + "office_chrome"}
    seat = {d: "seat" for d in every}
    metal = {d: "metal" for d in every}
    # A swivel chair: five-star base on casters, gas lift, padded seat and back, armrests.
    chair = [box([2, 1, 7], [14, 2, 9], every, metal),
             box([7, 1, 2], [9, 2, 14], every, metal),
             box([7, 2, 7], [9, 6, 9], every, metal),
             box([3, 6, 3], [13, 8.5, 13], every, seat),
             box([7, 8.5, 12.5], [9, 10, 13.5], every, metal),
             box([3, 10, 12], [13, 17, 14], every, seat),
             box([3.5, 9.5, 11.5], [12.5, 15.5, 12], every, seat)]
    for a, b in (([1.5, 0, 7.25], [2.5, 1, 8.75]), ([13.5, 0, 7.25], [14.5, 1, 8.75]),
                 ([7.25, 0, 1.5], [8.75, 1, 2.5]), ([7.25, 0, 13.5], [8.75, 1, 14.5])):
        chair.append(box(a, b, every, metal))
    for x0 in (2, 12.5):
        chair.append(box([x0 + 0.25, 8.5, 9], [x0 + 1.25, 11.5, 10], every, metal))
        chair.append(box([x0, 11.5, 5], [x0 + 1.5, 12.5, 11], every, seat))
    model("office_chair", {"parent": "minecraft:block/block", "textures": ct, "elements": chair})
    for lit in ("false", "true"):
        front = rf + ("office_monitor_front_on" if lit == "true" else "office_monitor_front")
        mt = {"particle": rf + "office_monitor_side", "front": front, "side": rf + "office_monitor_side",
              "keys": rf + "office_keyboard"}
        mfaces = {"north": "front", "south": "side", "east": "side", "west": "side", "up": "side", "down": "side"}
        name = "office_monitor" + ("_on" if lit == "true" else "")
        # A CRT on its swivel foot, its tube tapering back, and the keyboard in front of it.
        model(name, {"parent": "minecraft:block/block", "textures": mt, "elements": [
            box([3, 1, 5], [13, 10, 11], every, mfaces),
            box([4, 1.5, 11], [12, 9, 13], every, {d: "side" for d in every}),
            box([5.5, 3, 13], [10.5, 7.5, 15], every, {d: "side" for d in every}),
            box([5, 0, 6], [11, 1, 11], every, {d: "side" for d in every}),
            el([3.5, 0, 0.5], [12.5, 0.75, 4], {"up": "keys", "north": "side", "east": "side", "west": "side", "south": "side"})]})
    for block, models in (("office_chair", {"false": "office_chair", "true": "office_chair"}),
                          ("office_monitor", {"false": "office_monitor", "true": "office_monitor_on"})):
        variants = {}
        for facing, y in facing_y.items():
            for lit, m in models.items():
                v = {"model": rf + m}
                if y:
                    v["y"] = y
                for wet in ("false", "true"):
                    variants["facing=%s,lit=%s,waterlogged=%s" % (facing, lit, wet)] = v
        state(block, {"variants": variants})
    variants = {}
    for facing, y in facing_y.items():
        for section in desks:
            v = {"model": rf + "office_desk" + ("" if section == "single" else "_" + section)}
            if y:
                v["y"] = y
            for lit in ("false", "true"):
                for wet in ("false", "true"):
                    variants["facing=%s,lit=%s,section=%s,waterlogged=%s" % (facing, lit, section, wet)] = v
    state("office_desk", {"variants": variants})


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
