"""Nether expansion step 1: the Plenum's Mains blocks (plenum/PlenumRegistry): mainsteel plate, brass band, heat seam,
the roof hatch and the side gauge (five needle positions), with blockstates, models, item models and loot tables.
Blocky and riveted: the Mains read as industrial pipe, dark steel with brass and a hot seam.

Run from the repo root: python3 tools/gen_plenum_blocks.py
"""
import json, math, os, random
from PIL import Image

ROOT = "src/main/resources/assets/relicforge"
DATA = "src/main/resources/data/relicforge"
TEX = f"{ROOT}/textures/block"
STEEL = (62, 60, 66)
BRASS = (158, 122, 62)


def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(v * k) for v in c)


def mix(a, b, t):
    return tuple(clamp(a[i] * (1 - t) + b[i] * t) for i in range(3))


def plate(seed=1, base=STEEL):
    """A riveted steel plate: brushed grain, a seam round the edge, a rivet in each corner, a little heat bloom low down."""
    r = random.Random(seed)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    grain = [1 + r.uniform(-0.05, 0.05) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            k = grain[y] * (1 + r.uniform(-0.035, 0.035))
            c = shade(base, k)
            if y >= 12:
                c = mix(c, (96, 52, 34), 0.12 * (y - 11) / 4)  # heat-tempered towards the lava
            px[x, y] = c
    for i in range(16):
        px[i, 0] = shade(base, 1.22)
        px[0, i] = shade(base, 1.15)
        px[i, 15] = shade(base, 0.6)
        px[15, i] = shade(base, 0.68)
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[x, y] = shade(base, 1.45)
        px[x + 1, y + 1] = shade(base, 0.55)
        px[x + 1, y] = shade(base, 1.1)
    return img


def band():
    """A brass band: a row of rivets along its middle, lit on top, dark at its lips."""
    r = random.Random(20)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        k = 1.25 - 0.5 * abs(y - 6.5) / 8
        for x in range(16):
            px[x, y] = shade(BRASS, k * (1 + r.uniform(-0.04, 0.04)))
    for x in range(16):
        px[x, 0] = shade(BRASS, 0.55)
        px[x, 15] = shade(BRASS, 0.45)
    for x in (1, 5, 9, 13):
        px[x, 7] = shade(BRASS, 1.6)
        px[x + 1, 8] = shade(BRASS, 0.6)
    for _ in range(5):
        x, y = r.randrange(16), r.randrange(1, 15)
        px[x, y] = mix(px[x, y], (70, 108, 84), 0.5)  # verdigris
    return img


def seam():
    """The heat seam: a grille over a white-hot channel."""
    r = random.Random(30)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) / 7.5
            hot = mix((255, 236, 170), (232, 96, 24), d ** 0.7)
            px[x, y] = shade(hot, 0.92 + 0.12 * r.random())
    for y in range(16):
        if y % 4 == 0:
            for x in range(16):
                px[x, y] = shade(STEEL, 0.8)
    for y in range(16):
        px[0, y] = px[15, y] = shade(STEEL, 0.9)
    return img


def hatch():
    """The hatch: a plate with a raised rim and a hand wheel."""
    img = plate(40)
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if 4.2 <= d <= 5.4:
                px[x, y] = shade(BRASS, 1.1 - 0.06 * (y - 7.5) / 5)
            elif d < 1.3:
                px[x, y] = shade(BRASS, 0.9)
            elif (abs(x - 7.5) < 0.6 or abs(y - 7.5) < 0.6) and d < 4.2:
                px[x, y] = shade(BRASS, 0.8)
    for i in range(1, 15):
        px[i, 1] = shade(STEEL, 1.35)
        px[1, i] = shade(STEEL, 1.3)
    return img


def gauge(level):
    """A gauge face set in the plate: cream dial, red last fifth, the needle at one of five steps."""
    img = plate(50 + level)
    px = img.load()
    cx, cy = 7.5, 8.5
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - cx, y - cy)
            if d <= 6.4:
                px[x, y] = shade(BRASS, 0.95 if y < cy else 0.75)
            if d <= 5.4:
                a = math.degrees(math.atan2(cy - y, x - cx))
                c = (226, 214, 184)
                if 3.6 < d and 0 <= a <= 36 and y <= cy:
                    c = (186, 44, 32)  # the red: near bursting
                px[x, y] = c
    # ticks on the dial's top half
    for i in range(5):
        a = math.radians(180 - i * 45)
        x, y = round(cx + 4.4 * math.cos(a)), round(cy - 4.4 * math.sin(a))
        px[x, y] = (40, 34, 30)
    # the needle
    a = math.radians(180 - level * 45)
    for t in range(0, 9):
        f = t / 2
        x, y = round(cx + f * math.cos(a)), round(cy - f * math.sin(a))
        if 0 <= x < 16 and 0 <= y < 16:
            px[x, y] = (30, 26, 24) if t < 7 else (160, 30, 24)
    px[7, 8] = px[8, 8] = (40, 34, 30)
    return img


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def cube(name, tex=None):
    write(f"{ROOT}/models/block/{name}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"relicforge:block/{tex or name}"}})


def item(name, model=None):
    write(f"{ROOT}/models/item/{name}.json", {"parent": f"relicforge:block/{model or name}"})


def loot(name):
    write(f"{DATA}/loot_tables/blocks/{name}.json", {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"relicforge:{name}"}]}]})


def main():
    os.makedirs(TEX, exist_ok=True)
    for name, img in (("mainsteel_plate", plate()), ("mainsteel_band", band()), ("heat_seam", seam())):
        img.save(f"{TEX}/{name}.png")
        cube(name)
        write(f"{ROOT}/blockstates/{name}.json", {"variants": {"": {"model": f"relicforge:block/{name}"}}})
        item(name)
        loot(name)

    hatch().save(f"{TEX}/main_hatch.png")
    for part in ("bottom", "top", "open"):
        write(f"{ROOT}/models/block/main_hatch_{part}.json",
              {"parent": f"minecraft:block/template_orientable_trapdoor_{part}", "textures": {"texture": "relicforge:block/main_hatch"}})
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    top_open = {"north": 180, "east": 270, "south": 0, "west": 90}
    variants = {}
    for facing, y in rot.items():
        for half in ("bottom", "top"):
            for opened in ("false", "true"):
                key = f"facing={facing},half={half},open={opened}"
                if opened == "false":
                    v = {"model": f"relicforge:block/main_hatch_{half}"}
                    if y:
                        v["y"] = y
                elif half == "bottom":
                    v = {"model": "relicforge:block/main_hatch_open"}
                    if y:
                        v["y"] = y
                else:
                    v = {"model": "relicforge:block/main_hatch_open", "x": 180}
                    if top_open[facing]:
                        v["y"] = top_open[facing]
                variants[key] = v
    write(f"{ROOT}/blockstates/main_hatch.json", {"variants": variants})
    item("main_hatch", "main_hatch_bottom")
    loot("main_hatch")

    variants = {}
    for level in range(5):
        name = f"main_gauge_{level}"
        gauge(level).save(f"{TEX}/{name}.png")
        write(f"{ROOT}/models/block/{name}.json", {"parent": "minecraft:block/orientable", "textures": {
            "front": f"relicforge:block/{name}", "side": "relicforge:block/mainsteel_plate", "top": "relicforge:block/mainsteel_plate"}})
        for facing, y in rot.items():
            v = {"model": f"relicforge:block/{name}"}
            if y:
                v["y"] = y
            variants[f"facing={facing},level={level}"] = v
    write(f"{ROOT}/blockstates/main_gauge.json", {"variants": variants})
    item("main_gauge", "main_gauge_2")
    loot("main_gauge")


if __name__ == "__main__":
    main()
