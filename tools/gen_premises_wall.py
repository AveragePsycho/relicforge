"""rf333: the dome wall's block textures, one per part of its face (dome/WallFace), with blockstate and models.

Colours match WallFace.Part, which the sky also paints from, so the built wall and its painted twin agree.
Run from the repo root: python3 tools/gen_premises_wall.py
"""
import json, os, random
from PIL import Image

ROOT = "src/main/resources/assets/relicforge"
TEX = f"{ROOT}/textures/block"
PARTS = {
    "concrete": 0x4A4E55, "band": 0x34373C, "pilaster": 0x3C3F45, "window": 0x1A1C20, "lit_window": 0x2A2620,
    "door": 0x23262A, "sign": 0x163A22, "lamp": 0x2A2A28, "ledge": 0x202226,
}


def rgb(c):
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def concrete(seed, base, speck=0.06):
    r = random.Random(seed)
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            k = 1 + r.uniform(-speck, speck)
            if r.random() < 0.04:
                k -= 0.12
            img.putpixel((x, y), shade(base, k))
    return img


def make(part):
    base = rgb(PARTS[part])
    img = concrete(sum(map(ord, part)), base)
    px = img.load()
    if part == "concrete":
        # form-tie holes from the shuttering
        for x, y in ((3, 4), (12, 4), (3, 12), (12, 12)):
            px[x, y] = shade(base, 0.7)
    elif part == "band":
        for x in range(16):
            px[x, 0] = shade(base, 1.25)
            px[x, 15] = shade(base, 0.75)
    elif part == "pilaster":
        for y in range(16):
            px[0, y] = shade(base, 1.2)
            px[15, y] = shade(base, 0.8)
    elif part in ("window", "lit_window"):
        lit = part == "lit_window"
        glass = (255, 217, 160) if lit else (26, 30, 36)
        for y in range(2, 14):
            for x in range(2, 14):
                k = 1.0 - 0.15 * (y / 16) if lit else 1.0 + (0.4 if x - y == 3 else 0)
                px[x, y] = shade(glass, k)
        for i in range(2, 14):
            px[8, i] = shade(base, 0.9)  # mullion
            px[i, 8] = shade(base, 0.9)
    elif part == "door":
        for y in range(16):
            for x in range(16):
                if x in (0, 15):
                    px[x, y] = shade(base, 1.3)
                elif y % 4 == 0:
                    px[x, y] = shade(base, 0.75)  # roller shutter slats
    elif part == "sign":
        g = (76, 255, 136)
        for y in range(4, 12):
            for x in range(1, 15):
                px[x, y] = shade(g, 0.55)
        for x in range(3, 13):  # a white running figure's worth of bar
            px[x, 7] = (230, 255, 236)
            px[x, 8] = (200, 245, 214)
    elif part == "lamp":
        for y in range(5, 11):
            for x in range(1, 15):
                px[x, y] = (255, 236, 200) if 6 <= y <= 9 else (255, 214, 160)
    elif part == "ledge":
        for x in range(16):
            px[x, 15] = shade(base, 0.6)
    return img


def main():
    os.makedirs(TEX, exist_ok=True)
    variants = {}
    for part in PARTS:
        make(part).save(f"{TEX}/premises_wall_{part}.png")
        with open(f"{ROOT}/models/block/premises_wall_{part}.json", "w") as f:
            json.dump({"parent": "minecraft:block/cube_all", "textures": {"all": f"relicforge:block/premises_wall_{part}"}}, f, indent=2)
            f.write("\n")
        variants[f"part={part}"] = {"model": f"relicforge:block/premises_wall_{part}"}
    with open(f"{ROOT}/blockstates/premises_wall.json", "w") as f:
        json.dump({"variants": variants}, f, indent=2)
        f.write("\n")
    print("wrote", len(PARTS), "parts")


if __name__ == "__main__":
    random.seed(333)
    main()
