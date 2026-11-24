"""rf333/rf334/rf335 (brutalist), rf348 (weathering: damp, wet, rust, spall): the dome wall's block textures, one per part of its face (dome/WallFace), plus the open doorway,
with blockstates and models. Concrete has weighted variants so the wall doesn't tile.

Prints each part's average colour: WallFace.Part's colours (which the sky paints from) should match them.
Run from the repo root: python3 tools/gen_premises_wall.py
"""
import json, os, random
from PIL import Image

ROOT = "src/main/resources/assets/relicforge"
TEX = f"{ROOT}/textures/block"
CONCRETE = (106, 108, 104)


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


def concrete(seed, base=CONCRETE, mottle=0.07, speck=0.045, boards=True):
    """Board-formed concrete: four boards to a block, each a touch different, with the grain pressed in."""
    r = random.Random(seed)
    n = noise(r, 4)
    shades = [1 + r.uniform(-0.04, 0.04) for _ in range(4)]
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            k = 1 + mottle * (n[y][x] - 0.5) * 2 + r.uniform(-speck, speck)
            if boards:
                k *= shades[y // 4]
                if y % 4 == 3:
                    k *= 0.9   # the joint between boards
                if (x * 7 + y * 3 + seed) % 11 == 0:
                    k *= 0.95  # grain
            if r.random() < 0.03:
                k -= 0.12  # pores
            img.putpixel((x, y), shade(base, k))
    return img, r


def concrete_variant(v):
    img, r = concrete(100 + v)
    px = img.load()
    if v == 0:
        for x, y in ((4, 5), (11, 5), (4, 13), (11, 13)):  # form-tie holes
            px[x, y] = shade(CONCRETE, 0.55)
            px[x, y - 1] = shade(CONCRETE, 0.8)
    elif v == 1:
        for x in (r.randrange(2, 7), r.randrange(9, 14)):  # rain runs down from the lift above
            for y in range(16):
                k = 0.8 + 0.15 * y / 16
                px[x, y] = shade(px[x, y], k)
                if y < 10:
                    px[x + 1, y] = shade(px[x + 1, y], k + 0.08)
    else:
        for y in range(16):  # spalled: a patch of the face gone, aggregate showing, a rust spot where the rebar is
            for x in range(16):
                dx, dy = (x - 9.5) / 5, (y - 7.5) / 4
                if dx * dx + dy * dy < 1 + 0.3 * r.random():
                    px[x, y] = shade((92, 92, 88), 0.85 + 0.3 * r.random())
        px[9, 8] = (110, 70, 44)
        px[10, 8] = (96, 62, 40)
        px[9, 9] = (88, 64, 48)
    return img


def band():
    """A recessed lift joint: the lip above catches the light, the groove under it is in shadow."""
    img, r = concrete(200, shade(CONCRETE, 0.95))
    px = img.load()
    for x in range(16):
        px[x, 4] = shade(CONCRETE, 1.15)
        for y in range(5, 11):
            px[x, y] = shade(CONCRETE, 0.42 + 0.03 * (y - 5) + r.uniform(-0.02, 0.02))
        px[x, 11] = shade(CONCRETE, 0.75)
    return img


def pilaster():
    """A fin's face: smooth-cast, its arris chamfered, the left cheek lit and the right in shadow."""
    img, r = concrete(300, shade(CONCRETE, 1.07), mottle=0.05, boards=False)
    px = img.load()
    for y in range(16):
        px[0, y] = shade(CONCRETE, 1.25)
        px[1, y] = shade(CONCRETE, 1.15)
        px[14, y] = shade(CONCRETE, 0.78)
        px[15, y] = shade(CONCRETE, 0.62)
        if y % 8 == 7:
            for x in range(2, 14):
                px[x, y] = shade(px[x, y], 0.88)  # the pour's line
    return img


def louvre():
    """A vent bank: steel louvres in a heavy frame, the dark behind them."""
    img = Image.new("RGB", (16, 16))
    px = img.load()
    steel = (60, 63, 66)
    for y in range(16):
        for x in range(16):
            if y % 3 == 0:
                c = shade(steel, 1.2)
            elif y % 3 == 1:
                c = shade(steel, 0.85)
            else:
                c = (16, 17, 18)
            px[x, y] = c
    r = random.Random(410)
    for _ in range(9):
        x, y = r.randrange(16), r.randrange(16)
        if y % 3 != 2:
            px[x, y] = (104, 68, 44)  # rust on the blades
    for i in range(16):
        px[0, i] = px[15, i] = shade(steel, 0.7)
    return img


def pipe():
    """A service pipe along the wall: concrete behind, the pipe's round body lit from above, a bracket."""
    img, r = concrete(420)
    px = img.load()
    body = (92, 84, 74)
    for y in range(3, 13):
        k = (1.35, 1.25, 1.12, 1.0, 0.92, 0.85, 0.78, 0.7, 0.62, 0.55)[y - 3]
        for x in range(16):
            px[x, y] = shade(body, k * (0.96 + 0.08 * r.random()))
    for _ in range(6):
        x, y = r.randrange(16), r.randrange(5, 12)
        px[x, y] = (122, 76, 46)  # rust
    for y in range(2, 14):
        px[7, y] = (40, 40, 42)
        px[8, y] = (52, 52, 54)  # the bracket
    for x in range(16):
        px[x, 13] = shade(px[x, 13], 0.6)  # its shadow on the wall
    return img


def stain():
    """Concrete with rust bled down it from the vents."""
    img, r = concrete(430)
    px = img.load()
    for x in range(16):
        if r.random() < 0.55:
            length = r.randrange(6, 17)
            for y in range(length):
                t = 0.55 * (1 - y / length)
                px[x, y] = mix(px[x, y], (120, 72, 40), t)
    return img


def damp(seed=440, k=0.74):
    """rf348 weathering: concrete darkened by rain run off the lamp band, in vertical runs."""
    img, r = concrete(seed)
    px = img.load()
    runs = [0.94 + 0.12 * r.random() for _ in range(16)]
    for y in range(16):
        for x in range(16):
            c = shade(px[x, y], k * runs[x] + r.uniform(-0.03, 0.03))
            px[x, y] = (c[0], c[1], clamp(c[2] * 1.02))
    return img


def wet():
    """The heart of a rain run: darker still."""
    return damp(450, 0.6)


def rust():
    """Rust washed down from the pipe brackets and the lamp band's fixings."""
    img, r = concrete(460)
    px = img.load()
    for x in range(16):
        t0 = 0.45 + 0.25 * r.random()
        for y in range(16):
            t = max(0.0, min(1.0, t0 + r.uniform(-0.12, 0.12)))
            px[x, y] = mix(px[x, y], (118, 70, 40), t)
    return img


def spall():
    """Spalled concrete: the face gone, aggregate and pits showing, a rusted bar across."""
    r = random.Random(470)
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            c = shade((92, 92, 88), 0.75 + 0.35 * r.random())
            if r.random() < 0.18:
                c = (60, 58, 54)
            if y in (6, 7) and r.random() < 0.8:
                c = shade((104, 58, 34), 0.8 + 0.4 * r.random())
            img.putpixel((x, y), c)
    return img


def plinth():
    """The heavy course at the foot: bush-hammered, darker, its top edge chamfered."""
    r = random.Random(440)
    img = Image.new("RGB", (16, 16))
    base = shade(CONCRETE, 0.84)
    for y in range(16):
        for x in range(16):
            k = 0.88 + 0.24 * r.random()
            img.putpixel((x, y), shade(base, k))
    px = img.load()
    for x in range(16):
        px[x, 0] = shade(CONCRETE, 1.1)
        px[x, 1] = shade(CONCRETE, 0.95)
    return img


def slit():
    """A stair pillar's slit window: a deep narrow slot, a little warm light inside."""
    img, r = concrete(450)
    px = img.load()
    for y in range(1, 15):
        for x in range(6, 10):
            px[x, y] = mix((200, 150, 92), (70, 50, 32), abs(x - 7.5) / 2.5)
        px[5, y] = shade(CONCRETE, 0.5)
        px[10, y] = shade(CONCRETE, 1.15)
    return img


def lamp():
    img, r = concrete(500, shade(CONCRETE, 0.6), boards=False)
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
    img, r = concrete(600, (34, 36, 40), mottle=0.05, boards=False)
    px = img.load()
    for y in range(16):
        for x in range(16):
            if y % 4 == 3:
                px[x, y] = (22, 23, 26)  # grating
            if x in (2, 13) and y in (1, 9):
                px[x, y] = (70, 72, 78)  # rivets
    return img


# rf335: where an open doorway leads, and the faint light that comes through it from there
LEADS = {"lobby": (60, 54, 20), "parkade": (40, 34, 14), "boiler_rooms": (90, 34, 8), "pool_rooms": (24, 52, 60),
         "mall": (54, 50, 40), "hotel": (60, 20, 16), "school": (40, 50, 34), "library": (44, 32, 18)}


def passage(tint=(0, 0, 0), seed=800):
    r = random.Random(seed)
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            v = 4 + max(0, 3 - e) * 3 + r.randrange(3)
            glow = (y / 15) ** 2 * (0.6 + 0.4 * r.random())  # it comes up from the floor in there
            img.putpixel((x, y), tuple(clamp(v + tint[i] * glow) for i in range(3)))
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
    parts = {"band": band(), "pilaster": pilaster(), "louvre": louvre(), "pipe": pipe(), "stain": stain(),
             "plinth": plinth(), "slit": slit(), "lamp": lamp(), "ledge": ledge(),
             "damp": damp(), "wet": wet(), "rust": rust(), "spall": spall()}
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
    pv = {}
    for i, (lead, tint) in enumerate(LEADS.items()):
        name = "premises_passage" if lead == "lobby" else f"premises_passage_{lead}"
        passage(tint, 800 + i).save(f"{TEX}/{name}.png")
        model(name)
        pv[f"leads={lead}"] = {"model": f"relicforge:block/{name}"}
    with open(f"{ROOT}/blockstates/premises_passage.json", "w") as f:
        json.dump({"variants": pv}, f, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
