"""Nether/End expansion step 5: the Splicers' own Facsimile parts (design 4.6), gated to the Interstice by the
"level:interstice" tag so they never roll on an ordinary body. The glue's keepers: a lamp or a bundle gauge for a face,
a hook and an awl for hands, long climbing legs with crampons, a harness and a fibre spool on the back, grout-grey
skin. Blocky, in end stone, purpur and grey strand fibre; the motion comes from the rig. Upright and two-legged, so
they never read as the dark between's spider thread-tenders. interstice.Splicers dresses a body in them.

Run from the repo root: python3 tools/gen_interstice_staff.py
"""
import json, os, random
from PIL import Image

OUT = "src/main/resources/data/relicforge/relicforge/facsimile"
TEX = "src/main/resources/assets/relicforge/textures/block/interstice"
BRICK = "relicforge:block/interstice/splicer_shell"
PURPUR = "relicforge:block/interstice/splicer_plate"
FIBRE = "relicforge:block/interstice/strand_parkade_0"
FIBRE_END = "relicforge:block/interstice/strand_parkade_end"
BIND = "relicforge:block/interstice/binding_parkade"
ROD = "relicforge:block/interstice/splicer_rod"
LAMP = "relicforge:block/caged_bulb_on"
TAG = "level:interstice"


def cube(lo, hi, mat="dark", tex=None, **kw):
    c = {"from": list(lo), "to": list(hi), "mat": mat}
    if tex:
        c["tex"] = tex
    c.update(kw)
    return c


def gated(provides, affinity, bones, **extra):
    d = {"weight": 1, "provides": [TAG] + provides, "requires_any": [TAG], "excludes": ["sea"], "affinity": affinity, "bones": bones}
    d.update(extra)
    return d


def neck(h=3):
    return {"name": "neck", "pivot": [0, 0, 0], "stretch": [1.0, 1.3], "role": "neck", "cubes": [cube((-1, 0, -1), (1, h, 1), "skin")]}


def head(h, cubes):
    return {"name": "head", "parent": "neck", "pivot": [0, h, 0], "role": "head", "cubes": cubes}


CROWN = lambda y: {"crown": {"bone": "head", "pos": [0, y, 0], "rot": [0, 0, 0]}}

PARTS = {
    "head/lamp_face": gated(["lamp", "eyes"], ["beam", "mark", "element:light"], [
        neck(),
        head(3, [
            cube((-3.0, 0, -2.6), (3.0, 6.0, 2.8), tex=BRICK),
            # the face is one lamp in a cage, lit
            cube((-2.2, 1.0, -3.0), (2.2, 5.0, -2.6), tex=LAMP, glow=True),
            cube((-2.6, 0.6, -3.4), (-2.0, 5.4, -2.9), tex=BIND),
            cube((2.0, 0.6, -3.4), (2.6, 5.4, -2.9), tex=BIND),
            cube((-2.0, 4.9, -3.4), (2.0, 5.5, -2.9), tex=BIND),
            cube((-3.4, 5.6, -3.0), (3.4, 6.4, 3.2), tex=PURPUR),
        ]),
    ], sockets=CROWN(6.4)),
    "head/bundle_gauge": gated(["gauges", "bundle"], ["sentinel", "pull", "element:void"], [
        neck(2.5),
        head(2.5, [
            # a short length of Strand for a head, cut ends fore and aft, a gauge set in its face
            cube((-3.0, 0, -3.0), (3.0, 6.0, 3.0), tex=FIBRE),
            cube((-3.05, 0.3, -3.1), (3.05, 5.7, -3.0), tex=FIBRE_END, fit=["north"]),
            cube((-2.0, 1.2, -3.5), (2.0, 5.0, -3.05), tex="relicforge:block/main_gauge_2", fit=["north"]),
            cube((-3.4, 2.2, -3.4), (3.4, 3.4, 3.4), tex=BIND),
            cube((-0.5, 6.0, -0.5), (0.5, 8.4, 0.5), tex=ROD, glow=True),
        ]),
    ], sockets=CROWN(8.4)),
    "arm/hook_arm": gated(["hook"], ["grab", "pull", "element:void"], [
        {"name": "upper", "pivot": [0, 0, 0], "rot": [0, 0, -6], "stretch": [1.0, 1.25], "role": "upper",
         "cubes": [cube((-1.1, -11, -1.1), (1.1, 0, 1.1), "skin"), cube((-1.4, -2.2, -1.4), (1.4, -0.2, 1.4), tex=BIND)]},
        {"name": "lower", "parent": "upper", "pivot": [0, -11, 0], "rot": [14, 0, 0], "stretch": [1.0, 1.25], "role": "lower",
         "cubes": [cube((-1.3, -8, -1.3), (1.3, 0, 1.3), tex=PURPUR)]},
        {"name": "hook", "parent": "lower", "pivot": [0, -8, 0], "role": "end", "cubes": [
            cube((-0.5, -6, -0.5), (0.5, 0, 0.5), tex=ROD),
            # the hook's bill turned forward, and its point back up
            cube((-0.5, -7, -3.0), (0.5, -6, 0.5), tex=ROD),
            cube((-0.45, -6.9, -3.5), (0.45, -4.4, -2.5), tex=ROD),
        ]},
    ], stats={"attack": 1.5}),
    "arm/awl_arm": gated(["awl"], ["pierce", "dash_strike", "element:void"], [
        {"name": "upper", "pivot": [0, 0, 0], "rot": [0, 0, -4], "stretch": [1.0, 1.25], "role": "upper",
         "cubes": [cube((-1.1, -11, -1.1), (1.1, 0, 1.1), "skin")]},
        {"name": "lower", "parent": "upper", "pivot": [0, -11, 0], "rot": [8, 0, 0], "stretch": [1.0, 1.25], "role": "lower",
         "cubes": [cube((-1.3, -7, -1.3), (1.3, 0, 1.3), tex=PURPUR), cube((-1.5, -7.6, -1.5), (1.5, -6.6, 1.5), tex=BIND)]},
        {"name": "awl", "parent": "lower", "pivot": [0, -7.6, 0], "role": "end", "cubes": [
            cube((-1.0, -2.4, -1.0), (1.0, 0, 1.0), tex=BRICK),
            cube((-0.45, -12, -0.45), (0.45, -2.4, 0.45), tex=ROD, glow=True),
        ]},
    ], stats={"attack": 2.0}, attacks=["lunge"]),
    "leg/climbing_leg": gated(["crampons", "long_legs"], ["dash_strike", "element:void"], [
        {"name": "upper", "pivot": [0, 0, 0], "stretch": [1.0, 1.25], "role": "upper", "cubes": [
            cube((-1.2, -14, -1.2), (1.2, 0, 1.2), "skin"),
            cube((-1.5, -3.0, -1.5), (1.5, -1.6, 1.5), tex=BIND)]},
        {"name": "lower", "parent": "upper", "pivot": [0, -14, 0], "stretch": [1.0, 1.25], "role": "lower", "cubes": [
            cube((-1.1, -14, -1.1), (1.1, 0, 1.1), tex=PURPUR),
            cube((-1.4, -1.2, -1.4), (1.4, 0.4, 1.4), tex=BRICK)]},
        {"name": "foot", "parent": "lower", "pivot": [0, -14, 0], "role": "end", "cubes": [
            cube((-1.5, -1.5, -2.6), (1.5, 0, 1.4), tex=BRICK),
            # crampons: points under the toe and the heel, end rod white
            cube((-1.2, -2.3, -3.2), (-0.6, -1.5, -2.2), tex=ROD),
            cube((0.6, -2.3, -3.2), (1.2, -1.5, -2.2), tex=ROD),
            cube((-0.3, -2.3, 0.6), (0.3, -1.5, 1.6), tex=ROD)]},
    ], stats={"speed": 0.02, "health": 2}),
    "fixture/fibre_spool": {
        "weight": 10, "provides": [TAG, "spool"], "stats": {"health": 6},
        "affinity": ["pull", "grab", "element:void"], "attach": ["back"],
        "bones": [{"name": "spool", "pivot": [0, 0, 0], "role": "growth", "cubes": [
            # a drum of grey fibre between two flanges, its axle across the back
            cube((-3.6, 0.6, -2.6), (3.6, 6.6, 2.6), tex=FIBRE),
            cube((-4.2, 0, -3.2), (-3.6, 7.2, 3.2), tex=PURPUR),
            cube((3.6, 0, -3.2), (4.2, 7.2, 3.2), tex=PURPUR),
            cube((-5.0, 3.1, -0.5), (5.0, 4.1, 0.5), tex=ROD),
            cube((-3.5, 2.9, -2.9), (3.5, 4.3, 2.9), tex=BIND),
        ]}]},
    "fixture/splice_harness": {
        "weight": 10, "provides": [TAG, "harness"], "stats": {"armor": 2, "health": 4},
        "affinity": ["shield", "pull", "element:void"], "attach": ["chest", "back", "belly"],
        "bones": [{"name": "harness", "pivot": [0, 0, 0], "role": "growth", "cubes": [
            cube((-4.4, 0, -1.0), (4.4, 1.2, 1.0), tex=BIND),
            cube((-3.8, 1.2, -0.9), (-2.6, 6.0, 0.9), tex=BIND),
            cube((2.6, 1.2, -0.9), (3.8, 6.0, 0.9), tex=BIND),
            # a clip of spare bindings at its side
            cube((-1.6, -2.6, -1.4), (1.6, 0, 1.4), tex=BRICK),
            cube((-1.8, -1.8, -1.6), (1.8, -1.0, 1.6), tex=BIND),
        ]}]},
    "skin/grout": {
        "weight": 1, "provides": [TAG], "requires_any": [TAG], "excludes": ["sea"], "affinity": ["element:void"],
        "skin": {"material": "skin_ashen", "tints": ["#a8a29a", "#9a9488", "#b4ac9e"]}},
}


def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(v * k) for v in c)


def shell():
    """End-stone grout: pale yellow-grey, laid in small blocks with dark joints."""
    r = random.Random(51)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    base = (214, 208, 160)
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(base, 1 + r.uniform(-0.06, 0.06))
    for y in (0, 5, 10, 15):
        for x in range(16):
            px[x, y] = shade(base, 0.66)
    for row, y0 in enumerate((0, 5, 10)):
        for x in ((3, 11) if row % 2 == 0 else (7, 15)):
            for y in range(y0, min(16, y0 + 6)):
                px[x, y] = shade(base, 0.7)
    return img


def plate():
    """A purple plate: the colour of the cities the glue's keepers came from, a bevel and two rivets."""
    r = random.Random(52)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    base = (150, 108, 150)
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(base, 1 + r.uniform(-0.05, 0.05))
    for i in range(16):
        px[i, 0] = px[0, i] = shade(base, 1.2)
        px[i, 15] = px[15, i] = shade(base, 0.62)
    for x, y in ((3, 3), (12, 12)):
        px[x, y] = shade(base, 1.45)
        px[x + 1, y + 1] = shade(base, 0.55)
    return img


def rod():
    """A white rod, lit along one edge."""
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            k = 1.0 if 5 <= x <= 10 else 0.86
            px[x, y] = shade((236, 230, 222), k if x != 6 else 1.06)
    return img


def locker_front():
    """The Splice Locker's door: a purple plate, a strap of grey fibre across it, an end-rod handle and a vent."""
    img = plate()
    px = img.load()
    base = (150, 108, 150)
    for i in range(1, 15):
        px[i, 1] = px[1, i] = shade(base, 0.6)
        px[i, 14] = px[14, i] = shade(base, 0.6)
    for x in range(2, 14):
        for y in (3, 4):
            px[x, y] = shade((168, 162, 150), 1.0 if y == 3 else 0.8)
    for y in range(7, 11):
        px[11, y] = (236, 230, 222)
        px[12, y] = (196, 190, 182)
    for y in (8, 10, 12):
        for x in range(3, 8):
            px[x, y] = shade(base, 0.45)
    return img


def locker_assets():
    """Model, blockstate and item model for the Splice Locker: a tall cabinet a little narrower than a block."""
    root = "src/main/resources/assets/relicforge"
    faces = {"north": {"texture": "#front"}, "south": {"texture": "#side"}, "east": {"texture": "#side"},
             "west": {"texture": "#side"}, "up": {"texture": "#top"}, "down": {"texture": "#top", "cullface": "down"}}
    model = {"parent": "minecraft:block/block",
             "textures": {"front": "relicforge:block/interstice/splice_locker", "top": BRICK, "side": PURPUR, "particle": PURPUR},
             "elements": [
                 {"from": [2, 0, 2], "to": [14, 16, 14], "faces": faces},
                 # a bundle of fibre coiled on its top
                 {"from": [4, 16, 5], "to": [12, 17.5, 11], "faces": {k: {"texture": "#fibre"} for k in ("north", "south", "east", "west", "up")}},
                 # its handle, an end rod's white
                 {"from": [10, 6, 1.5], "to": [11, 10, 2], "faces": {k: {"texture": "#rod"} for k in ("north", "east", "west", "up", "down")}},
             ]}
    model["textures"]["fibre"] = FIBRE
    model["textures"]["rod"] = ROD
    with open(f"{root}/models/block/splice_locker.json", "w") as f:
        json.dump(model, f, indent=2)
        f.write("\n")
    variants = {f"facing={k}": ({"model": "relicforge:block/splice_locker", "y": y} if y else {"model": "relicforge:block/splice_locker"})
                for k, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}
    with open(f"{root}/blockstates/splice_locker.json", "w") as f:
        json.dump({"variants": variants}, f, indent=2)
        f.write("\n")
    with open(f"{root}/models/item/splice_locker.json", "w") as f:
        json.dump({"parent": "relicforge:block/splice_locker"}, f, indent=2)
        f.write("\n")


def main():
    os.makedirs(TEX, exist_ok=True)
    locker_front().save(f"{TEX}/splice_locker.png")
    locker_assets()
    shell().save(f"{TEX}/splicer_shell.png")
    plate().save(f"{TEX}/splicer_plate.png")
    rod().save(f"{TEX}/splicer_rod.png")
    for path, part in PARTS.items():
        with open(f"{OUT}/{path}.json", "w") as f:
            json.dump(part, f, indent=1)
            f.write("\n")
    print(f"{len(PARTS)} Splicer parts written")
    # The Splice Locker's detailed model (2026-10-27 model pass) over the one locker_assets() wrote.
    import gen_nether_end_models
    gen_nether_end_models.main()


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
