#!/usr/bin/env python3
"""rf297: the Ledger Warden villager's profession overlay (was drawn flat in gen_ledger_board.py, rf228). A dark violet
tabard over the villager with an amber hex, now with a woven texture, a belt, a hem that shows, a cap and leather boots
(Jams: "it doesn't wear shoes"). Vanilla 64x64 villager layout; drawn over every biome type. Run from the repo root."""
import os
import random
from PIL import Image

OUT = "src/main/resources/assets/relicforge/textures/entity/villager/profession/ledger_warden.png"
rng = random.Random(297)

CLOTH = (46, 34, 66)
SHADE = (38, 28, 56)
EDGE = (90, 74, 122)
AMBER = (232, 154, 60)
AMBER_DARK = (176, 104, 36)
TEAL = (70, 255, 200)
LEATHER = (66, 46, 34)
LEATHER_LIGHT = (92, 66, 46)
SOLE = (36, 26, 20)

im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))


def put(x, y, c):
    im.putpixel((x, y), c + (255,) if len(c) == 3 else c)


def cloth(x0, y0, w, h):
    """Woven violet: a faint vertical weave and a little noise, darker towards the bottom."""
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            c = SHADE if (x + (y // 2)) % 3 == 0 else CLOTH
            k = rng.randint(-3, 3) - (y - y0) * 6 // max(1, h)
            put(x, y, tuple(max(0, min(255, v + k)) for v in c))


def rect(x0, y0, w, h, c):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            put(x, y, c)


# Body (uv 16,20; 8x12x6): front, back and sides; a belt across the waist.
for x0, w in ((22, 8), (36, 8), (16, 6), (30, 6)):
    cloth(x0, 26, w, 12)
    rect(x0, 35, w, 1, LEATHER)
for y in range(26, 35):
    put(22, y, EDGE)
    put(29, y, EDGE)

# The robe (uv 0,38; 8x18x6 seen: front 6,44, sides 0,44 and 14,44, back 20,44, bottom 14,38): the tabard's skirts.
for x0, w in ((6, 8), (0, 6), (14, 6), (20, 8)):
    cloth(x0, 44, w, 18)
    rect(x0, 53, w, 1, LEATHER)          # the belt, where the waist sits on the robe
    rect(x0, 61, w, 1, EDGE)             # the hem (row 61 is the robe's last: rf228 drew it on 63, out of sight)
cloth(14, 38, 8, 6)                      # the robe's underside
# A parted front: edging down both sides of the opening below the belt.
for y in range(54, 61):
    put(9, y, EDGE)
    put(10, y, SHADE)
# Belt buckle on the front.
put(9, 53, AMBER)
put(10, 53, AMBER_DARK)

# The hex badge on the chest, a teal stone in it.
for dx, dy in [(3, 2), (4, 2), (2, 3), (5, 3), (2, 4), (5, 4), (3, 5), (4, 5)]:
    put(22 + dx, 26 + dy, AMBER)
put(25, 29, TEAL)
put(26, 30, TEAL)

# Boots (legs, uv 0,22; 4x12x4: sides 0..15 from row 26, top 4,22, bottom 8,22): the lower five rows of every side.
for x in range(0, 16):
    put(x, 33, LEATHER_LIGHT)            # the turned-down cuff
    for y in range(34, 38):
        put(x, y, LEATHER if (x + y) % 5 else LEATHER_LIGHT)
rect(8, 22, 4, 4, SOLE)                  # soles
put(5, 35, AMBER)                        # a buckle on the front of each boot (both legs share the uv)
put(6, 35, AMBER_DARK)

# A cap (the hat layer, uv 32,0; 8x10x8: top 40,0, front 40,8, sides 32,8 and 48,8, back 56,8): crown and a band.
cloth(40, 0, 8, 8)
for x0 in (32, 40, 48, 56):
    cloth(x0, 8, 8, 2)
    rect(x0, 10, 8, 1, EDGE)
put(43, 9, AMBER)                        # a small hex pin on the front
put(44, 9, AMBER)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
im.save(OUT)
print("wrote", OUT)
