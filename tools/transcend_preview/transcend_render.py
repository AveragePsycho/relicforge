#!/usr/bin/env python3
"""offline pictures of the Transcendent build, with the real block models and textures (scene.py).

  python3 tools/transcend_preview/transcend_render.py <out dir> [site dump]

  ladder_ruin.png     a Fallen Ladder ruin, as transcend/FallenLadderFeature lays it out
  witness_<house>.png an old Witness Spire with its house's mural, one per house; witnesses.png puts them side by side
  array.png           a whole Empyrean Array: the widest Apotheosis crucible, its Halo and a Ladder to the build limit
  array_base.png      the crucible's foot and Halo up close, with one live Witness Spire's column for scale
  site_map.png        a Fallen Ladder site from the top: where its four old Witnesses stand (from SiteDump)

The ruins mirror FallenLadderFeature's placement with Python's random, so heights differ from any one world's.
Run from the repository root (render.sh does).
"""
import math
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "blight_works_preview"))
import scene as S  # noqa: E402
from PIL import Image, ImageDraw, ImageFont  # noqa: E402

SKY = ((120, 160, 210), (200, 220, 236))
NIGHT = ((10, 12, 30), (40, 30, 70))
SOLID = ["polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "basalt", "blackstone", "calcite",
         "smooth_quartz", "stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks", "smooth_stone", "yellow_terracotta",
         "black_concrete", "white_concrete", "blue_concrete", "purple_terracotta", "crimson_hyphae", "red_concrete",
         "gold_block", "obsidian", "crying_obsidian", "purpur_block", "purpur_pillar", "end_stone_bricks", "grass_block"]
S.OPAQUE |= {"minecraft:" + n for n in SOLID}
PROPS = {"basalt": {"axis": "y"}, "crimson_hyphae": {"axis": "y"}, "purpur_pillar": {"axis": "y"}, "grass_block": {"snowy": "false"}}
MURALS = {  # core.rank.FallenLadders.mural
    "stacks": ["YYY", "YKY", "YKY"], "deep": ["TBT", "B.B", "TTT"], "hive": ["PCP", "CRC", "PCP"], "annex": ["G.G", "GGG", "KKK"]}
PAINT = {"Y": "yellow_terracotta", "K": "black_concrete", "T": "white_concrete", "B": "blue_concrete", "P": "purple_terracotta",
         "C": "crimson_hyphae", "R": "red_concrete", "G": "gold_block"}


class Scene(dict):
    def set(self, x, y, z, name):
        if name == "air":
            self.pop((x, y, z), None)
        else:
            self[(x, y, z)] = ("minecraft:" + name, PROPS.get(name, {}))

    def ground(self, r, y=-1):
        for x in range(-r, r + 1):
            for z in range(-r, r + 1):
                if (x, y, z) not in self:
                    self.set(x, y, z, "grass_block")


def worn(rng, a, b):
    return b if rng.random() < 0.35 else a


def ladder_ruin(rng):
    """FallenLadderFeature.ladder at (0, 0, 0)."""
    sc = Scene()
    wall, cracked = "polished_blackstone_bricks", "cracked_polished_blackstone_bricks"
    for dx in range(-6, 7):
        for dz in range(-6, 7):
            sc.set(dx, -1, dz, "basalt" if rng.random() < 0.6 else "blackstone")
            if max(abs(dx), abs(dz)) == 6:
                for y in range(rng.randrange(7)):
                    sc.set(dx, y, dz, worn(rng, wall, cracked))
    top = 18 + rng.randrange(14)
    for y in range(top):
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if max(abs(dx), abs(dz)) != 2 or (y > 3 and rng.random() < 0.15):
                    continue
                sc.set(dx, y, dz, worn(rng, wall, cracked))
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            sc.set(dx, top, dz, wall)
    for side in (-1, 1):
        sc.set(side * 2, top + 1, 0, "calcite")
        sc.set(side * 2, top + 2, 0, "calcite")
        sc.set(side * 2, top + 3, 0, "smooth_quartz")
        sc.set(side, top + 2, 0, "calcite")
    sc.set(0, top + 2, 0, "calcite")
    # The chest at (-5, 0, -5) has no block model (its renderer draws it in the game): a gold block marks its place.
    sc.set(-5, 0, -5, "gold_block")
    sc.ground(14)
    return sc, top


def witness_ruin(rng, house, quarter=0):
    """FallenLadderFeature.witness at (0, 0, 0)."""
    sc = Scene()
    h = 9 + rng.randrange(12)
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            sc.set(dx, -1, dz, "stone_bricks")
            for y in range(h - rng.randrange(4)):
                sc.set(dx, y, dz, "mossy_stone_bricks" if rng.random() < 0.2 else worn(rng, "stone_bricks", "cracked_stone_bricks"))
    ox, oz = [(0, 1), (-1, 0), (0, -1), (1, 0)][quarter]
    ax, az = (1 if oz else 0), (1 if ox else 0)
    pic = MURALS[house]
    for u in range(-2, 3):
        for v in range(-1, 4):
            x, y, z = ox * 4 + ax * u, v, oz * 4 + az * u
            if v in (-1, 3) or abs(u) == 2:
                sc.set(x, y, z, "smooth_stone")
            else:
                sc.set(x, y, z, PAINT.get(pic[2 - v][u + 1], "smooth_stone"))
    sc.ground(9, -2 if False else -1)
    return sc


def array(ground_y=64, build_top=319, halo_r=24):
    """A built Empyrean Array round (0, 0): the widest crucible (13 inside, 40 rows), a Ladder ring (half-width 6) from its
    mouth to within LADDER_SLACK of the build limit, eight Halo pylons."""
    sc = Scene()
    n, rows = 13, 40
    lo, hi = -(n // 2) - 1, n // 2 + 1
    rng = random.Random(7)
    for x in range(lo, hi + 1):
        for z in range(lo, hi + 1):
            sc.set(x, -1, z, "obsidian")
            if max(abs(x), abs(z)) == hi:
                for y in range(rows):
                    sc.set(x, y, z, "crying_obsidian" if rng.random() < 0.12 else "obsidian")
    top = build_top - 8 - ground_y  # Transcendences.ladderTop, relative to the ground
    for y in range(rows, top + 1):
        band = (y // 8) % 2
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                if max(abs(dx), abs(dz)) == 6:
                    sc.set(dx, y, dz, "purpur_pillar" if band == 0 or (abs(dx) == 6 and abs(dz) == 6) else "end_stone_bricks")
    for i in range(8):
        a = i * math.pi / 4 + math.pi / 8
        px, pz = round(math.cos(a) * halo_r), round(math.sin(a) * halo_r)
        for y in range(3):
            sc.set(px, y, pz, "purpur_pillar")
        sc.set(px, 3, pz, "crying_obsidian")
    sc.ground(halo_r + 6)
    return sc, top


def label(img, text, sub="", ink=(20, 20, 30)):
    d = ImageDraw.Draw(img)
    try:
        f = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 18)
        g = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 13)
    except OSError:
        f = g = ImageFont.load_default()
    d.text((12, 10), text, fill=ink, font=f)
    if sub:
        d.text((12, 34), sub, fill=ink, font=g)
    return img


def site_map(dump, out):
    rows = [ln.split() for ln in open(dump) if ln[:1] in "LW"]
    ladders = [(int(r[1]), int(r[2])) for r in rows if r[0] == "LADDER"]
    # The site nearest spawn.
    lx, lz = min(ladders, key=lambda p: math.hypot(*p))
    ws = [(int(r[1]), int(r[2]), r[3].lower()) for r in rows if r[0] == "WITNESS" and math.hypot(int(r[1]) - lx, int(r[2]) - lz) < 1300]
    W = 720
    img = Image.new("RGB", (W, W), (86, 128, 70))
    d = ImageDraw.Draw(img)
    k = W / 2600.0
    to = lambda x, z: (W / 2 + (x - lx) * k, W / 2 + (z - lz) * k)  # noqa: E731
    for r, c in ((768, (230, 230, 200)), (1024, (180, 200, 160))):
        d.ellipse([W / 2 - r * k, W / 2 - r * k, W / 2 + r * k, W / 2 + r * k], outline=c, width=2)
    colours = {"stacks": (230, 200, 60), "deep": (60, 110, 230), "hive": (200, 60, 90), "annex": (240, 200, 40)}
    try:
        f = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 14)
    except OSError:
        f = ImageFont.load_default()
    cx, cy = to(lx, lz)
    for x, z, h in ws:
        px, py = to(x, z)
        d.line([cx, cy, px, py], fill=(60, 80, 50), width=1)
        d.rectangle([px - 6, py - 6, px + 6, py + 6], fill=colours[h], outline=(20, 20, 20))
        t = "%s  %d blocks" % (h.capitalize(), round(math.hypot(x - lx, z - lz)))
        tx = px + 10 if px + 10 + d.textlength(t, font=f) < W - 8 else px - 10 - d.textlength(t, font=f)
        d.text((tx, py - 8), t, fill=(250, 250, 250), font=f)
    d.rectangle([cx - 8, cy - 8, cx + 8, cy + 8], fill=(30, 30, 30), outline=(250, 250, 250))
    d.text((cx + 12, cy - 8), "Fallen Ladder (%d, %d)" % (lx, lz), fill=(250, 250, 250), font=f)
    d.text((12, 10), "One Fallen Ladder site: rings at 768 (the Spires' minimum) and 1024 blocks", fill=(250, 250, 250), font=f)
    img.save(out)


def sheet(paths, out, cols):
    ims = [Image.open(p) for p in paths]
    w, h = max(i.width for i in ims), max(i.height for i in ims)
    rows = (len(ims) + cols - 1) // cols
    s = Image.new("RGB", (w * cols, h * rows), SKY[1])
    for i, im in enumerate(ims):
        s.paste(im, ((i % cols) * w + (w - im.width) // 2, (i // cols) * h + (h - im.height) // 2))
    s.save(out)


def main(dst, dump=None):
    os.makedirs(dst, exist_ok=True)
    p = lambda n: os.path.join(dst, n)  # noqa: E731
    sc, top = ladder_ruin(random.Random(4))
    label(S.render(sc, None, S.Camera(yaw=215, pitch=28, scale=14), sky=SKY),
          "Fallen Ladder", "burnt-out crucible, the Ladder's stump (%d tall), two figures locked at the top; gold = chest" % top).save(p("ladder_ruin.png"))
    top_view = {q: b for q, b in sc.items() if q[1] >= top - 1}
    label(S.render(top_view, None, S.Camera(yaw=200, pitch=20, scale=40), sky=SKY), "The figures at the top").save(p("ladder_figures.png"))
    names = []
    for i, house in enumerate(("stacks", "deep", "hive", "annex")):
        img = S.render(witness_ruin(random.Random(10 + i), house), None, S.Camera(yaw=200, pitch=24, scale=16), sky=SKY)
        label(img, "Old Witness: " + house.capitalize()).save(p("witness_%s.png" % house))
        names.append(p("witness_%s.png" % house))
    sheet(names, p("witnesses.png"), 2)
    sc, top = array()
    label(S.render(sc, None, S.Camera(yaw=215, pitch=18, scale=3.2), sky=NIGHT, ss=2),
          "Empyrean Array", "crucible 15 x 40, Ladder to y %d, Halo r 24" % (top + 64), (235, 230, 250)).save(p("array.png"))
    base = {q: b for q, b in sc.items() if q[1] <= 52}
    # One live Witness Spire's column (3 by 3 Resonant, 40 to 128 rows) for scale, set beside the Halo.
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            for y in range(48):
                base[(dx + 34, y, dz)] = ("minecraft:obsidian", {})
    label(S.render(base, None, S.Camera(yaw=215, pitch=30, scale=7), sky=NIGHT),
          "Array foot", "Engine crucible, Ladder starting at its mouth, 8 Halo pylons; left: a Witness Spire's 48-row column", (235, 230, 250)).save(p("array_base.png"))
    if dump:
        site_map(dump, p("site_map.png"))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
