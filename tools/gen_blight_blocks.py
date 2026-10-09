#!/usr/bin/env python3
"""The Blight's blocks (step 4): textures, models and blockstates for the Heart, chitin, comb, veins and cocoons.

Every lit part is drawn in greyscale on its own overlay layer (tint index 0), so the block colour handler paints it in
the Hive's colour. The look follows project files blight/blight-visual-identity.md: black chitin, hex comb, threads,
glowing cores, no flesh. Run from the repository root: python3 tools/gen_blight_blocks.py
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "relicforge")
TEX = os.path.join(ROOT, "textures", "block")
MODELS = os.path.join(ROOT, "models", "block")
ITEMS = os.path.join(ROOT, "models", "item")
STATES = os.path.join(ROOT, "blockstates")

CHITIN = (22, 20, 26)
CHITIN_HI = (52, 48, 60)
CHITIN_LO = (10, 9, 12)


def img():
    return Image.new("RGBA", (16, 16), (0, 0, 0, 0))


def hex_centres(size=16, r=4.0):
    """Centres of a hex grid that tiles across a 16 px block (it repeats at the block edge)."""
    w = r * math.sqrt(3)
    out = []
    rows = int(size / (r * 1.5)) + 2
    for j in range(-1, rows):
        for i in range(-1, int(size / w) + 2):
            out.append((i * w + (w / 2 if j % 2 else 0), j * r * 1.5))
    return out


def hex_dist(x, y, cx, cy):
    """Hexagonal distance (pointy top), 1 at the cell's edge for a cell of radius 1."""
    dx, dy = abs(x - cx), abs(y - cy)
    return max(dx * 2 / math.sqrt(3), dx / math.sqrt(3) + dy)


def chitin():
    """Black chitin plates: hexagons with a lit rim and dark seams."""
    im = img()
    rng = random.Random(7)
    cells = hex_centres(r=4.6)
    for y in range(16):
        for x in range(16):
            best = min(cells, key=lambda c: hex_dist(x + 0.5, y + 0.5, *c))
            d = hex_dist(x + 0.5, y + 0.5, *best) / 4.6
            if d > 0.86:
                c = CHITIN_LO
            elif d > 0.7 and (x + 0.5) - best[0] + (y + 0.5) - best[1] < 0:
                c = CHITIN_HI
            else:
                k = rng.randint(-4, 4)
                c = tuple(max(0, v + k) for v in CHITIN)
            im.putpixel((x, y), c + (255,))
    return im


def comb():
    """Comb: deep hex cells in chitin walls. The overlay lights each cell's floor, brighter at its middle."""
    base, glow = img(), img()
    cells = hex_centres(r=3.6)
    rng = random.Random(11)
    lit = {i: rng.random() for i in range(len(cells))}
    for y in range(16):
        for x in range(16):
            i, best = min(enumerate(cells), key=lambda c: hex_dist(x + 0.5, y + 0.5, *c[1]))
            d = hex_dist(x + 0.5, y + 0.5, *best) / 3.6
            if d > 0.72:
                base.putpixel((x, y), (CHITIN_HI if d < 0.82 else CHITIN) + (255,))
            else:
                base.putpixel((x, y), (8, 7, 10, 255))
                v = int(255 * (0.35 + 0.65 * lit[i]) * (1 - d / 0.72) ** 0.6)
                glow.putpixel((x, y), (v, v, v, 255 if v > 30 else 0))
    return base, glow


def heart():
    """The Heart: chitin ribs meeting over a lit core; the overlay is the core and the seams between ribs."""
    base, glow = img(), img()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            rib = abs(math.sin(a * 3))  # six ribs
            if r < 3.2:
                base.putpixel((x, y), (30, 30, 34, 255))
                v = int(255 * (1 - r / 3.2 * 0.45))
                glow.putpixel((x, y), (v, v, v, 255))
            elif rib < 0.28:
                base.putpixel((x, y), (6, 6, 8, 255))
                v = int(230 * max(0.25, 1 - (r - 3.2) / 8))
                glow.putpixel((x, y), (v, v, v, 255))
            else:
                k = int(18 * (1 - rib))
                base.putpixel((x, y), tuple(min(255, c + k) for c in CHITIN) + (255,))
    # a rim at the block edge, so stacked faces read as one core in a cradle
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            base.putpixel((x, y), CHITIN_LO + (255,))
    return base, glow


def vein():
    """Veins: branching chitin threads on nothing (transparent), with a lit seam down the thicker ones."""
    base, glow = img(), img()
    rng = random.Random(23)

    def branch(x, y, a, length, width, depth):
        for _ in range(int(length)):
            for wx in range(-int(width), int(width) + 1):
                px, py = int(x + wx * math.sin(a)) % 16, int(y - wx * math.cos(a)) % 16
                base.putpixel((px, py), (CHITIN_HI if wx == 0 else CHITIN) + (255,))
                if wx == 0 and width >= 1:
                    glow.putpixel((px, py), (220, 220, 220, 255))
            x += math.cos(a)
            y += math.sin(a)
            a += rng.uniform(-0.35, 0.35)
            if depth < 3 and rng.random() < 0.14:
                branch(x, y, a + rng.choice((-1, 1)) * rng.uniform(0.6, 1.1), length * 0.55, max(0, width - 1), depth + 1)

    for start in ((0, 8, 0.0), (8, 0, math.pi / 2), (3, 14, -0.9)):
        branch(start[0], start[1], start[2], 16, 1, 0)
    return base, glow


def cocoon():
    """A cocoon: pale threads wound round and round, a few of them lit."""
    base, glow = img(), img()
    rng = random.Random(31)
    for y in range(16):
        for x in range(16):
            band = math.sin((y + x * 0.35) * 1.7) * 0.5 + 0.5
            v = int(150 + 70 * band + rng.randint(-10, 10))
            base.putpixel((x, y), (v, v - 6, v - 14, 255))
            if band > 0.93 and rng.random() < 0.5:
                glow.putpixel((x, y), (255, 255, 255, 255))
    for _ in range(14):
        x, y = rng.randrange(16), rng.randrange(16)
        base.putpixel((x, y), (60, 56, 64, 255))
    return base, glow


def ichor():
    """Hive ichor (an item): a bead of black resin with a lit seam of hive light (Hollow's teal) through it."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            dx, dy = (x - 7.5) / 5.5, (y - 8.5) / 6.5
            top = (y - 2.5) / 6.0  # a drop: narrow at the top
            if dy < 0:
                dx /= max(0.15, 1 + dy * 0.9)
            r = dx * dx + dy * dy
            if r > 1 or top < 0:
                continue
            v = int(18 + 30 * (1 - r))
            c = (v, v + 4, v + 6, 255)
            if abs(dx * 0.8 - dy * 0.5 + 0.1) < 0.12 and r < 0.85:
                c = (70, 255, 200, 255)
            if (x - 5) ** 2 + (y - 8) ** 2 < 2:
                c = (150, 160, 170, 255)  # the gloss
            im.putpixel((x, y), c)
    return im


def resin():
    """Burning resin: amber, set in hex cells, brighter where it pools, a few dark flecks."""
    im = img()
    cells = hex_centres(r=4.0)
    rng = random.Random(41)
    for y in range(16):
        for x in range(16):
            best = min(cells, key=lambda c: hex_dist(x + 0.5, y + 0.5, *c))
            d = hex_dist(x + 0.5, y + 0.5, *best) / 4.0
            k = rng.randint(-8, 8)
            if d > 0.85:
                c = (120 + k, 52, 10)
            else:
                t = 1 - d
                c = (min(255, int(200 + 50 * t) + k), min(255, int(110 + 80 * t) + k), int(20 + 30 * t))
            im.putpixel((x, y), c + (255,))
    for _ in range(6):
        im.putpixel((rng.randrange(16), rng.randrange(16)), (40, 18, 6, 255))
    return im


def seal():
    """A resin seal: a chitin iris closed over the way through; the overlay lights its six seams and rim."""
    base, glow = img(), img()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            # six blades spiralling in
            blade = (a * 3 / math.pi + r * 0.18) % 1.0
            if r > 7.2:
                base.putpixel((x, y), CHITIN_LO + (255,))
                glow.putpixel((x, y), (200, 200, 200, 255))
            elif blade < 0.12:
                base.putpixel((x, y), (8, 8, 10, 255))
                v = int(230 * max(0.3, 1 - r / 8))
                glow.putpixel((x, y), (v, v, v, 255))
            else:
                k = int(20 * blade)
                base.putpixel((x, y), tuple(min(255, c + k) for c in CHITIN) + (255,))
    return base, glow


def pit():
    """An open seal: a dark pit, its rim and the light deep in it."""
    base, glow = img(), img()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if r > 6.8:
                base.putpixel((x, y), CHITIN + (255,))
                if r < 7.6:
                    glow.putpixel((x, y), (255, 255, 255, 255))
            else:
                v = int(4 + 10 * (r / 6.8))
                base.putpixel((x, y), (v, v, v + 2, 255))
                if r < 2.2:
                    g = int(160 * (1 - r / 2.2))
                    glow.putpixel((x, y), (g, g, g, 255 if g > 20 else 0))
    return base, glow


def knot():
    """A Knot: a lit core bound in crossing threads of chitin."""
    base, glow = img(), img()
    rng = random.Random(53)
    for y in range(16):
        for x in range(16):
            base.putpixel((x, y), (14, 13, 17, 255))
            r = math.hypot(x - 7.5, y - 7.5)
            if r < 3.5:
                v = int(255 * (1 - r / 3.5 * 0.5))
                glow.putpixel((x, y), (v, v, v, 255))
    for _ in range(7):
        a = rng.uniform(0, math.pi)
        off = rng.uniform(-5, 5)
        for t in range(-12, 13):
            px = int(7.5 + math.cos(a) * t - math.sin(a) * off)
            py = int(7.5 + math.sin(a) * t + math.cos(a) * off)
            if 0 <= px < 16 and 0 <= py < 16:
                base.putpixel((px, py), CHITIN_HI + (255,))
                if glow.getpixel((px, py))[3] and rng.random() < 0.7:
                    glow.putpixel((px, py), (0, 0, 0, 0))
    return base, glow


def overlay_cube(base, glow, particle=None):
    """A full cube with its base texture and a tinted overlay just outside it."""
    faces = lambda tex, tint: {f: dict({"texture": tex}, **({"tintindex": 0} if tint else {})) for f in ("down", "up", "north", "south", "west", "east")}
    return {
        "parent": "block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": particle or "#base", "base": base, "glow": glow},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 16, 16], "faces": {f: dict(v, cullface=f) for f, v in faces("#base", False).items()}},
            {"from": [-0.01, -0.01, -0.01], "to": [16.01, 16.01, 16.01], "shade": False,
             "faces": {f: dict(v, cullface=f) for f, v in faces("#glow", True).items()}},
        ],
    }


def vein_model():
    def plane(z, tex, tint):
        face = {"texture": tex, "uv": [0, 0, 16, 16]}
        if tint:
            face["tintindex"] = 0
        return {"from": [0, 0, z], "to": [16, 16, z], "shade": not tint, "faces": {"north": dict(face), "south": dict(face)}}

    return {
        "ambientocclusion": False,
        "render_type": "minecraft:cutout",
        "textures": {"particle": "relicforge:block/blight_vein", "base": "relicforge:block/blight_vein", "glow": "relicforge:block/blight_vein_glow"},
        "elements": [plane(0.1, "#base", False), plane(0.15, "#glow", True)],
    }


def cocoon_model():
    def box(lo, hi, tex, tint):
        face = {"texture": tex}
        if tint:
            face["tintindex"] = 0
        return {"from": lo, "to": hi, "shade": not tint, "faces": {f: dict(face) for f in ("down", "up", "north", "south", "west", "east")}}

    return {
        "parent": "block/block",
        "render_type": "minecraft:cutout",
        "textures": {"particle": "relicforge:block/blight_cocoon", "base": "relicforge:block/blight_cocoon", "glow": "relicforge:block/blight_cocoon_glow"},
        "elements": [
            box([3, 0, 3], [13, 13, 13], "#base", False),
            box([2.99, -0.01, 2.99], [13.01, 13.01, 13.01], "#glow", True),
            box([5, 13, 5], [11, 15, 11], "#base", False),
        ],
    }


def save(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main():
    os.makedirs(TEX, exist_ok=True)
    chitin().save(os.path.join(TEX, "blight_chitin.png"))
    for name, fn in (("blight_comb", comb), ("blight_heart", heart), ("blight_vein", vein), ("blight_cocoon", cocoon)):
        b, g = fn()
        b.save(os.path.join(TEX, name + ".png"))
        g.save(os.path.join(TEX, name + "_glow.png"))

    save(os.path.join(MODELS, "blight_chitin.json"), {"parent": "block/cube_all", "textures": {"all": "relicforge:block/blight_chitin"}})
    save(os.path.join(MODELS, "blight_comb.json"), overlay_cube("relicforge:block/blight_comb", "relicforge:block/blight_comb_glow"))
    save(os.path.join(MODELS, "blight_heart.json"), overlay_cube("relicforge:block/blight_heart", "relicforge:block/blight_heart_glow"))
    save(os.path.join(MODELS, "blight_vein.json"), vein_model())
    save(os.path.join(MODELS, "blight_cocoon.json"), cocoon_model())

    # Holds (part 2): resin, seals, Knots.
    resin().save(os.path.join(TEX, "blight_resin.png"))
    for name, fn in (("blight_seal", seal), ("blight_seal_open", pit), ("blight_knot", knot)):
        b, g = fn()
        b.save(os.path.join(TEX, name + ".png"))
        g.save(os.path.join(TEX, name + "_glow.png"))
    save(os.path.join(MODELS, "blight_resin.json"), {"parent": "block/cube_all", "textures": {"all": "relicforge:block/blight_resin"}})
    save(os.path.join(MODELS, "blight_seal.json"), overlay_cube("relicforge:block/blight_seal", "relicforge:block/blight_seal_glow"))
    save(os.path.join(MODELS, "blight_knot.json"), overlay_cube("relicforge:block/blight_knot", "relicforge:block/blight_knot_glow"))
    save(os.path.join(MODELS, "blight_seal_open.json"), {
        "parent": "block/block", "render_type": "minecraft:cutout",
        "textures": {"particle": "relicforge:block/blight_seal_open", "base": "relicforge:block/blight_seal_open",
                     "glow": "relicforge:block/blight_seal_open_glow"},
        "elements": [
            {"from": [0, 0, 0], "to": [16, 2, 16], "faces": {f: {"texture": "#base"} for f in ("down", "up", "north", "south", "west", "east")}},
            {"from": [0, 2.01, 0], "to": [16, 2.01, 16], "shade": False, "faces": {"up": {"texture": "#glow", "tintindex": 0}}},
        ]})
    save(os.path.join(STATES, "blight_resin.json"), {"variants": {"": {"model": "relicforge:block/blight_resin"}}})
    save(os.path.join(STATES, "blight_knot.json"), {"variants": {"": {"model": "relicforge:block/blight_knot"}}})
    save(os.path.join(STATES, "blight_seal.json"), {"variants": {"open=false": {"model": "relicforge:block/blight_seal"},
                                                               "open=true": {"model": "relicforge:block/blight_seal_open"}}})
    save(os.path.join(ITEMS, "blight_resin.json"), {"parent": "relicforge:block/blight_resin"})

    for name in ("blight_chitin", "blight_comb", "blight_heart", "blight_cocoon"):
        save(os.path.join(STATES, name + ".json"), {"variants": {"": {"model": "relicforge:block/" + name}}})
    # Veins: one plane per face that holds them (the glow lichen layout).
    turns = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    save(os.path.join(STATES, "blight_vein.json"), {"multipart": [
        {"when": {face: "true"}, "apply": dict({"model": "relicforge:block/blight_vein", "uvlock": True}, **turn)}
        for face, turn in turns.items()]})

    for name in ("blight_chitin", "blight_comb", "blight_heart"):
        save(os.path.join(ITEMS, name + ".json"), {"parent": "relicforge:block/" + name})

    item_tex = os.path.join(ROOT, "textures", "item")
    os.makedirs(item_tex, exist_ok=True)
    ichor().save(os.path.join(item_tex, "blight_ichor.png"))
    save(os.path.join(ITEMS, "blight_ichor.json"), {"parent": "item/generated", "textures": {"layer0": "relicforge:item/blight_ichor"}})


if __name__ == "__main__":
    main()
