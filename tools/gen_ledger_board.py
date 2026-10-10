#!/usr/bin/env python3
"""rf228: the Ledger board's textures (wood, a cork face with pinned contracts, plank back) and the Warden villager's
profession overlay. Run from the repo root."""
import os
import random
from PIL import Image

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


os.makedirs(os.path.join(ROOT, "entity", "villager", "profession"), exist_ok=True)
wood(1).save(os.path.join(ROOT, "block", "ledger_board_wood.png"))
wood(2, (104, 74, 46)).save(os.path.join(ROOT, "block", "ledger_board_back.png"))
front().save(os.path.join(ROOT, "block", "ledger_board_front.png"))
warden().save(os.path.join(ROOT, "entity", "villager", "profession", "ledger_warden.png"))
print("ok")
