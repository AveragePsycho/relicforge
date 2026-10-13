#!/usr/bin/env python3
"""rf232: the Bargainer's coat and hood, drawn over the plain villager (vanilla 64x64 villager layout, like a profession
overlay). rf326: a woven coat that darkens towards a worn hem, a belt with a pouch, trousers and travel boots (Jams: "it's
as though he's not wearing shoes"; the plain villager's legs are bare skin), leather cuffs on the sleeves. Same approach
as gen_ledger_warden.py (rf321). Run from the repo root."""
import random
from PIL import Image

rng = random.Random(232)
im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
COAT, DEEP, TRIM, CHARM, GLOW = (44, 38, 50), (30, 26, 36), (176, 122, 54), (70, 255, 200), (180, 255, 236)
WEAVE = (37, 32, 43)
TRIM_DARK = (124, 84, 38)
STRAP = (82, 58, 36)
LEATHER, LEATHER_LIGHT, SOLE = (70, 48, 32), (98, 70, 46), (34, 25, 19)
TROUSER, TROUSER_DARK = (52, 50, 46), (40, 38, 35)


def px(x, y, c, noise=4):
    v = rng.randint(-noise, noise)
    im.putpixel((x, y), tuple(max(0, min(255, k + v)) for k in c) + (255,))


def rect(x0, y0, w, h, c, noise=4):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            px(x, y, c, noise)


def coat(x0, y0, w, h, fade=0):
    """Woven coat cloth: a faint diagonal twill, darker towards the bottom by up to `fade`."""
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            c = WEAVE if (x + y) % 4 == 0 else COAT
            k = fade * (y - y0) // max(1, h - 1)
            px(x, y, tuple(max(0, v - k) for v in c))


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
for x in range(56, 64):
    px(x, 17, COAT)          # the hood falls onto the shoulders at the back
# Body (uv 16,20; 8x12x6) and the coat's skirt (uv 0,38; 8x20x6, rows 44-63 on the sides).
for x0, w in [(16, 6), (22, 8), (30, 6), (36, 8)]:
    coat(x0, 26, w, 12)
rect(22, 20, 8, 6, COAT)
for x0, w in [(0, 6), (6, 8), (14, 6), (20, 8)]:
    coat(x0, 44, w, 20, fade=10)
    rect(x0, 53, w, 1, STRAP)            # the belt, where the waist sits on the skirt
    for x in range(x0, x0 + w):          # a worn hem: the brass trim with a frayed edge above it
        px(x, 63, TRIM if x % 3 else TRIM_DARK)
        if rng.random() < 0.35:
            px(x, 62, DEEP)
rect(6, 38, 8, 6, DEEP)                  # the skirt's underside
# Its front closes down the middle with a brass seam, buttons on the chest and a buckle on the belt.
for y in range(26, 38):
    px(26, y, TRIM)
for y in range(44, 63):
    if y != 53:
        px(10, y, TRIM)
for y in (27, 31, 35):
    px(27, y, TRIM_DARK)
px(9, 53, TRIM)
px(10, 53, TRIM)
px(11, 53, TRIM_DARK)
# A pouch on the belt at his right hip (front of the skirt, left side as you face him), and one at the back.
for x0, y0 in ((7, 54), (22, 54)):
    rect(x0, y0, 2, 3, STRAP)
    px(x0, y0, LEATHER_LIGHT)
    px(x0 + 1, y0, LEATHER_LIGHT)
    px(x0, y0 + 1, TRIM_DARK)
# A strap across the chest, and the charm on it: hive-glass, lit.
for i in range(8):
    px(22 + i, 27 + i // 2 + (1 if i > 5 else 0), STRAP)
for dx, dy in [(1, 0), (2, 0), (0, 1), (3, 1), (0, 2), (3, 2), (1, 3), (2, 3)]:
    px(23 + dx, 29 + dy, TRIM)
for dx, dy in [(1, 1), (2, 1), (1, 2), (2, 2)]:
    px(23 + dx, 29 + dy, CHARM)
im.putpixel((24, 30), GLOW + (255,))
# Sleeves (the outer arm boxes, uv 44,22; 4x8x4) with leather cuffs; the forearms and hands stay bare.
for x0 in (44, 48, 52, 56):
    coat(x0, 26, 4, 8)
rect(48, 22, 4, 4, COAT)
for x in range(44, 60):
    px(x, 32, LEATHER)
    px(x, 33, TRIM if x % 4 else TRIM_DARK)
# Legs (uv 0,22; 4x12x4: sides 0..15 from row 26, top 4,22, bottom 8,22): dark trousers, then boots with a turned cuff
# over the lower half, the part that shows under the coat.
for x in range(0, 16):
    for y in range(26, 31):
        px(x, y, TROUSER if x % 4 else TROUSER_DARK)
    px(x, 31, LEATHER_LIGHT)             # the boot's turned-down cuff
    px(x, 32, LEATHER)
    for y in range(33, 37):
        px(x, y, LEATHER, 6)
    px(x, 37, SOLE)                      # the sole's edge
for x in range(4, 8):                    # the front of each boot (both legs share the uv): laces up the shin, a toe cap
    px(x, 36, LEATHER_LIGHT)
px(5, 33, TRIM_DARK)
px(6, 34, TRIM_DARK)
px(5, 35, TRIM_DARK)
rect(4, 22, 4, 4, TROUSER_DARK)          # leg tops (hidden)
rect(8, 22, 4, 4, SOLE)                  # soles
im.save("src/main/resources/assets/relicforge/textures/entity/bargainer.png")
print("wrote bargainer.png")
