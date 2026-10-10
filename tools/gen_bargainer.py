#!/usr/bin/env python3
"""rf232: the Bargainer's coat and hood, drawn over the plain villager (vanilla 64x64 villager layout, like a profession
overlay). Run from the repo root."""
import random
from PIL import Image

rng = random.Random(232)
im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
COAT, DEEP, TRIM, CHARM, GLOW = (44, 38, 50), (30, 26, 36), (176, 122, 54), (70, 255, 200), (180, 255, 236)


def px(x, y, c):
    v = rng.randint(-4, 4)
    im.putpixel((x, y), tuple(max(0, min(255, k + v)) for k in c) + (255,))


def rect(x0, y0, w, h, c):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            px(x, y, c)


# The hood (the hat layer, uv 32,0; 8x10x8): closed round the back and sides, the face showing at the front.
rect(40, 0, 8, 8, DEEP)      # top
rect(32, 8, 8, 10, DEEP)     # right
rect(48, 8, 8, 10, DEEP)     # left
rect(56, 8, 8, 10, DEEP)     # back
rect(40, 8, 8, 3, DEEP)      # brow
for y in range(11, 18):
    px(40, y, DEEP)
    px(47, y, DEEP)
for x in range(40, 48):
    px(x, 8, TRIM)           # trim along the hood's edge
# Body (uv 16,20; 8x12x6) and the coat's skirt (uv 0,38; 8x20x6).
for x0, w in [(16, 6), (22, 8), (30, 6), (36, 8)]:
    rect(x0, 26, w, 12, COAT)
rect(22, 20, 8, 6, COAT)
for x0, w in [(0, 6), (6, 8), (14, 6), (20, 8)]:
    rect(x0, 44, w, 20, COAT)
rect(6, 38, 8, 6, COAT)
# Its front closes down the middle with a brass seam, and a hem of it at the bottom.
for y in range(26, 38):
    px(26, y, TRIM)
for y in range(44, 63):
    px(10, y, TRIM)
for x in range(0, 28):
    px(x, 63, TRIM)
# A strap across the chest, and the charm on it: hive-glass, lit.
for i in range(8):
    px(22 + i, 27 + i // 2 + (1 if i > 5 else 0), (82, 58, 36))
for dx, dy in [(1, 0), (2, 0), (0, 1), (3, 1), (0, 2), (3, 2), (1, 3), (2, 3)]:
    px(23 + dx, 29 + dy, TRIM)
for dx, dy in [(1, 1), (2, 1), (1, 2), (2, 2)]:
    px(23 + dx, 29 + dy, CHARM)
im.putpixel((24, 30), GLOW + (255,))
# Sleeves (the outer arm boxes, uv 44,22; 4x8x4); the forearms and hands stay bare.
for x0 in (44, 48, 52, 56):
    rect(x0, 26, 4, 8, COAT)
rect(48, 22, 4, 4, COAT)
for x in range(44, 60):
    px(x, 33, TRIM)
im.save("src/main/resources/assets/relicforge/textures/entity/bargainer.png")
print("wrote bargainer.png")
