"""rf333/rf334: the dome wall's block textures, one per part of its face (dome/WallFace), plus the open doorway,
with blockstates and models. Concrete has weighted variants so the wall doesn't tile.

Prints each part's average colour: WallFace.Part's colours (which the sky paints from) should match them.
Run from the repo root: python3 tools/gen_premises_wall.py
"""
import json, os, random
from PIL import Image

ROOT = "src/main/resources/assets/relicforge"
TEX = f"{ROOT}/textures/block"
CONCRETE = (76, 80, 88)


def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(v * k) for v in c)


def mix(a, b, t):
    return tuple(clamp(a[i] * (1 - t) + b[i] * t) for i in range(3))


def noise(r, cells=4):
    """Smooth value noise over a 16px tile that wraps."""
    g = [[r.random() for _ in range(cells)] for _ in range(cells)]
    out = [[0.0] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            fx, fy = x / 16 * cells, y / 16 * cells
            ix, iy = int(fx), int(fy)
            tx, ty = fx - ix, fy - iy
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a, b = g[iy % cells][ix % cells], g[iy % cells][(ix + 1) % cells]
            c, d = g[(iy + 1) % cells][ix % cells], g[(iy + 1) % cells][(ix + 1) % cells]
            out[y][x] = (a + (b - a) * tx) * (1 - ty) + (c + (d - c) * tx) * ty
    return out


def concrete(seed, base=CONCRETE, mottle=0.08, speck=0.05):
    r = random.Random(seed)
    n = noise(r, 4)
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            k = 1 + mottle * (n[y][x] - 0.5) * 2 + r.uniform(-speck, speck)
            if r.random() < 0.035:
                k -= 0.14  # pores
            img.putpixel((x, y), shade(base, k))
    return img, r


def concrete_variant(v):
    img, r = concrete(100 + v)
    px = img.load()
    if v == 0:
        for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):  # form-tie holes
            px[x, y] = shade(CONCRETE, 0.62)
            px[x + 1, y] = shade(CONCRETE, 0.8)
    elif v == 1:
        x = 5 + r.randrange(6)  # a rain streak down from the joint above
        for y in range(16):
            k = 0.86 + 0.1 * y / 16
            px[x, y] = shade(px[x, y], k)
            if y < 9:
                px[x + 1, y] = shade(px[x + 1, y], k + 0.06)
    else:
        for y in range(16):  # a patched repair, slightly lighter, with a hairline crack beside it
            for x in range(9, 15):
                if 4 <= y <= 11:
                    px[x, y] = shade(px[x, y], 1.07)
        cx = 4
        for y in range(2, 14):
            cx += r.choice((-1, 0, 0, 1))
            cx = max(1, min(7, cx))
            px[cx, y] = shade(px[cx, y], 0.72)
    return img


def band():
    img, r = concrete(200, shade(CONCRETE, 0.8))
    px = img.load()
    for x in range(16):
        px[x, 0] = shade(CONCRETE, 1.18)
        px[x, 1] = shade(CONCRETE, 1.05)
        px[x, 13] = shade(CONCRETE, 0.6)
        px[x, 14] = shade(CONCRETE, 0.5)
        px[x, 15] = shade(CONCRETE, 0.55)
    for y in range(2, 13):
        px[0, y] = shade(px[0, y], 0.8)  # the course's joints
    return img


def pilaster():
    img, r = concrete(300, shade(CONCRETE, 0.9))
    px = img.load()
    for y in range(16):
        for x in range(16):
            f = x % 4
            k = (1.12, 1.0, 0.86, 0.94)[f]  # fluting, lit from the left
            px[x, y] = shade(px[x, y], k)
        px[0, y] = shade(px[0, y], 0.7)
        px[15, y] = shade(px[15, y], 0.75)
    return img


def window(lit):
    img, r = concrete(400 + lit, shade(CONCRETE, 0.95))
    px = img.load()
    for y in range(2, 14):
        for x in range(2, 14):
            if lit:
                warm = mix((255, 222, 168), (226, 160, 92), (y - 2) / 12)
                k = 1.0
                if y < 6 and y % 2 == 0:
                    warm = shade(warm, 0.78)  # a blind part way down
                px[x, y] = shade(warm, k)
            else:
                g = mix((34, 40, 50), (20, 23, 29), (y - 2) / 12)
                if 0 <= (x - y) - 2 <= 1 or (x - y) == 6:
                    g = shade(g, 1.55)  # a glint of the sky
                px[x, y] = g
    for i in range(2, 14):
        px[i, 2] = shade(CONCRETE, 0.45)   # reveal shadow under the head
        px[2, i] = shade(CONCRETE, 0.55)   # and beside the jamb
        px[i, 13] = shade(CONCRETE, 1.15)  # the sill catches light
    for i in range(3, 13):
        px[8, i] = shade(px[8, i], 0.55)   # mullion
    return img


def door():
    img = Image.new("RGB", (16, 16))
    px = img.load()
    steel = (58, 62, 70)
    for y in range(16):
        for x in range(16):
            k = 1.08 if y % 3 == 0 else (0.82 if y % 3 == 2 else 0.96)
            px[x, y] = shade(steel, k)
        px[0, y] = shade(steel, 0.6)
        px[15, y] = shade(steel, 0.6)
    for x in range(16):
        for y in (14, 15):
            px[x, y] = (214, 172, 40) if ((x + y) // 2) % 2 == 0 else (30, 30, 30)  # hazard edge
    r = random.Random(7)
    for _ in range(10):
        x, y = r.randrange(1, 15), r.randrange(0, 13)
        px[x, y] = shade((120, 74, 44), 0.9)  # rust
    return img


def sign():
    img = Image.new("RGB", (16, 16), (22, 26, 30))
    px = img.load()
    green = (40, 170, 90)
    for y in range(3, 13):
        for x in range(1, 15):
            px[x, y] = green
    figure = ["..X.....",
              ".XXX..X.",
              "X.X..XXX",
              "..XX..X.",
              ".X..X...",
              "X....X.."]
    for j, row in enumerate(figure):
        for i, c in enumerate(row):
            if c == "X":
                px[3 + i, 5 + j] = (236, 255, 240)
    for x in range(1, 15):
        px[x, 3] = (90, 214, 140)
        px[x, 12] = (24, 110, 60)
    return img


def lamp():
    img, r = concrete(500, shade(CONCRETE, 0.7))
    px = img.load()
    for y in range(4, 12):
        for x in range(2, 14):
            dx, dy = (x - 7.5) / 6, (y - 7.5) / 4
            if dx * dx + dy * dy <= 1:
                px[x, y] = mix((255, 248, 228), (255, 206, 140), dx * dx + dy * dy)
    for x in (5, 8, 11):
        for y in range(4, 12):
            if px[x, y][0] > 200:
                px[x, y] = (70, 64, 56)  # the cage
    for x in range(2, 14):
        px[x, 7] = (90, 82, 70) if px[x, 7][0] > 200 else px[x, 7]
    return img


def ledge():
    img, r = concrete(600, (34, 36, 40), mottle=0.05)
    px = img.load()
    for y in range(16):
        for x in range(16):
            if y % 4 == 3:
                px[x, y] = (22, 23, 26)  # grating
            if x in (2, 13) and y in (1, 9):
                px[x, y] = (70, 72, 78)  # rivets
    return img


def passage():
    r = random.Random(800)
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            v = 4 + max(0, 3 - e) * 3 + r.randrange(3)
            img.putpixel((x, y), (v, v, v + 2))
    return img


def avg(img):
    px = list(img.getdata())
    return "0x%02X%02X%02X" % tuple(sum(p[i] for p in px) // len(px) for i in range(3))


def model(name):
    with open(f"{ROOT}/models/block/{name}.json", "w") as f:
        json.dump({"parent": "minecraft:block/cube_all", "textures": {"all": f"relicforge:block/{name}"}}, f, indent=2)
        f.write("\n")


def main():
    os.makedirs(TEX, exist_ok=True)
    parts = {"band": band(), "pilaster": pilaster(), "window": window(0), "lit_window": window(1), "door": door(),
             "sign": sign(), "lamp": lamp(), "ledge": ledge()}
    variants = {}
    concretes = []
    for v in range(3):
        name = "premises_wall_concrete" + ("" if v == 0 else f"_{v}")
        img = concrete_variant(v)
        img.save(f"{TEX}/{name}.png")
        model(name)
        concretes.append({"model": f"relicforge:block/{name}", "weight": (6, 2, 1)[v]})
    variants["part=concrete"] = concretes
    print("concrete", avg(concrete_variant(0)))
    for part, img in parts.items():
        name = f"premises_wall_{part}"
        img.save(f"{TEX}/{name}.png")
        model(name)
        variants[f"part={part}"] = {"model": f"relicforge:block/{name}"}
        print(part, avg(img))
    with open(f"{ROOT}/blockstates/premises_wall.json", "w") as f:
        json.dump({"variants": variants}, f, indent=2)
        f.write("\n")
    passage().save(f"{TEX}/premises_passage.png")
    model("premises_passage")
    with open(f"{ROOT}/blockstates/premises_passage.json", "w") as f:
        json.dump({"variants": {"": {"model": "relicforge:block/premises_passage"}}}, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
