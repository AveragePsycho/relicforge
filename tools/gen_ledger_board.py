#!/usr/bin/env python3
"""rf228: the Ledger board's textures (wood, a cork face with pinned contracts, plank back) and the Warden villager's
profession overlay; polish package 17: its item model, the two-tall board itself at half size (was a flat sprite).
Run from the repo root."""
import json
import os
import random
from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = "src/main/resources/assets/relicforge/textures"
rng = random.Random(228)


def wood(seed, base=(92, 64, 40)):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            g = ((x * 3 + (y // 4) * 5) % 7 == 0) * -14 + r.randint(-6, 6)
            row = -8 if y % 4 == 3 else 0
            im.putpixel((x, y), tuple(max(0, min(255, c + g + row)) for c in base) + (255,))
    return im


def front():
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            v = rng.randint(-10, 10)
            im.putpixel((x, y), (122 + v, 86 + v, 52 + v, 255))
    # Frame.
    for i in range(16):
        for p in [(i, 0), (i, 15), (0, i), (15, i)]:
            im.putpixel(p, (70, 48, 30, 255))
    def note(x0, y0, w, h, paper, lines, seal=None):
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                im.putpixel((x, y), paper)
        for k, ly in enumerate(range(y0 + 2, y0 + h - 1, 2)):
            if k >= lines:
                break
            for x in range(x0 + 1, x0 + w - 1 - (k % 2)):
                im.putpixel((x, ly), (96, 84, 76, 255))
        im.putpixel((x0 + w // 2, y0), (200, 60, 50, 255))  # the pin
        if seal:
            sx, sy = seal
            for dx, dy in [(0, 0), (1, 0), (0, 1), (1, 1)]:
                im.putpixel((sx + dx, sy + dy), (232, 154, 60, 255))
    note(2, 2, 6, 7, (226, 216, 196, 255), 3, seal=(5, 6))
    note(9, 3, 5, 5, (210, 200, 178, 255), 2)
    note(8, 9, 6, 5, (230, 222, 204, 255), 2, seal=(11, 11))
    note(2, 10, 5, 4, (200, 192, 170, 255), 1)
    # The Blight's hive light on the newest notice.
    im.putpixel((4, 4), (70, 255, 200, 255))
    return im


def warden():
    """A tabard over the villager: dark violet, amber hex on the chest and robe (vanilla 64x64 villager layout)."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    cloth, edge, amber = (46, 34, 66, 255), (90, 74, 122, 255), (232, 154, 60, 255)
    def rect(x0, y0, w, h, c):
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                im.putpixel((x, y), c)
    # Body (uv 16,20; 8x12x6): front, back and sides.
    rect(22, 26, 8, 12, cloth)
    rect(36, 26, 8, 12, cloth)
    rect(16, 26, 6, 12, cloth)
    rect(30, 26, 6, 12, cloth)
    # Robe (uv 0,38; 8x20x6): the lower half, front and sides.
    rect(6, 44, 8, 20, cloth)
    rect(20, 44, 8, 20, cloth)
    rect(0, 44, 6, 20, cloth)
    rect(14, 44, 6, 20, cloth)
    for x in range(6, 14):
        im.putpixel((x, 63), edge)
    for y in range(26, 38):
        im.putpixel((22, y), edge)
        im.putpixel((29, y), edge)
    # The hex badge on the chest.
    for dx, dy in [(3, 2), (4, 2), (2, 3), (5, 3), (2, 4), (5, 4), (3, 5), (4, 5)]:
        im.putpixel((22 + dx, 26 + dy), amber)
    im.putpixel((25, 29), (70, 255, 200, 255))
    im.putpixel((26, 30), (70, 255, 200, 255))
    return im


def front_tall():
    """rf229: the board is two blocks tall; its cork face spans both (rows 2-25 of a 16x32 sheet, cut in two)."""
    im = Image.new("RGBA", (16, 32), (0, 0, 0, 0))
    for y in range(2, 26):
        for x in range(2, 14):
            v = rng.randint(-10, 10)
            im.putpixel((x, y), (122 + v, 86 + v, 52 + v, 255))
    def note(x0, y0, w, h, paper, lines, seal=None, hive=False):
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                im.putpixel((x, y), paper)
        for k, ly in enumerate(range(y0 + 2, y0 + h - 1, 2)):
            if k >= lines:
                break
            for x in range(x0 + 1, x0 + w - 1 - (k % 2)):
                im.putpixel((x, ly), (96, 84, 76, 255))
        im.putpixel((x0 + w // 2, y0), (200, 60, 50, 255))
        if seal:
            sx, sy = seal
            for dx, dy in [(0, 0), (1, 0), (0, 1), (1, 1)]:
                im.putpixel((sx + dx, sy + dy), (232, 154, 60, 255))
        if hive:
            im.putpixel((x0 + 1, y0 + 1), (70, 255, 200, 255))
    note(3, 3, 6, 8, (226, 216, 196, 255), 3, seal=(6, 8), hive=True)
    note(10, 4, 3, 5, (210, 200, 178, 255), 2)
    note(3, 13, 4, 5, (200, 192, 170, 255), 2)
    note(8, 12, 5, 7, (230, 222, 204, 255), 3, seal=(10, 16))
    note(4, 20, 6, 4, (218, 208, 188, 255), 1)
    return im


def item_model():
    """The board as an item: the block's two halves, the upper stacked on the lower, at half size (a model's elements
    must stay within -16..32), keeping their uvs."""
    models = os.path.join(os.path.dirname(ROOT), "models")
    lower = json.load(open(os.path.join(models, "block", "ledger_board_lower.json")))
    upper = json.load(open(os.path.join(models, "block", "ledger_board_upper.json")))
    k = 0.5
    elements = []
    for part, dy in ((lower, 0), (upper, 16)):
        for e in part["elements"]:
            e = json.loads(json.dumps(e))
            e["from"] = [round(8 + (e["from"][0] - 8) * k, 3), round((e["from"][1] + dy) * k, 3), round(8 + (e["from"][2] - 8) * k, 3)]
            e["to"] = [round(8 + (e["to"][0] - 8) * k, 3), round((e["to"][1] + dy) * k, 3), round(8 + (e["to"][2] - 8) * k, 3)]
            for f in e["faces"].values():
                f.pop("cullface", None)
            elements.append(e)
    textures = dict(lower["textures"])
    textures["front_upper"] = upper["textures"]["front"]
    for e in elements[len(lower["elements"]):]:
        for f in e["faces"].values():
            if f["texture"] == "#front":
                f["texture"] = "#front_upper"
    display = {
        "gui": {"rotation": [20, 200, 0], "translation": [0, -0.5, 0], "scale": [0.95, 0.95, 0.95]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
        "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
        "thirdperson_righthand": {"rotation": [75, 225, 0], "translation": [0, 2.5, 0], "scale": [0.6, 0.6, 0.6]},
        "thirdperson_lefthand": {"rotation": [75, 225, 0], "translation": [0, 2.5, 0], "scale": [0.6, 0.6, 0.6]},
        "firstperson_righthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
        "firstperson_lefthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    }
    m = {"credit": "Relic Forge, generated by tools/gen_ledger_board.py (polish package 17)", "textures": textures,
         "display": display, "elements": elements}
    with open(os.path.join(models, "item", "ledger_board.json"), "w", newline="\n") as f:
        json.dump(tidy(m), f, indent=1)
        f.write("\n")


os.makedirs(os.path.join(ROOT, "entity", "villager", "profession"), exist_ok=True)
wood(1).save(os.path.join(ROOT, "block", "ledger_board_wood.png"))
wood(2, (104, 74, 46)).save(os.path.join(ROOT, "block", "ledger_board_back.png"))
tall = front_tall()
tall.crop((0, 0, 16, 16)).save(os.path.join(ROOT, "block", "ledger_board_front_upper.png"))
tall.crop((0, 16, 16, 32)).save(os.path.join(ROOT, "block", "ledger_board_front_lower.png"))
# rf321: the Warden's overlay is tools/gen_ledger_warden.py now (warden() above is the old flat one, kept for reference).
item_model()
print("ok")
