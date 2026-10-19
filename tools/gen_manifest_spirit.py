#!/usr/bin/env python3
"""Writes the Manifest spirit's texture (textures/entity/manifest_spirit.png): a 64x64 player-model skin in greys.

The renderer multiplies it by the spirit's element colour and draws it full-bright and see-through, so white reads as
the element's colour, darker greys as its shadowed plates and seams, and the eye slits as the brightest points.
Deterministic: rerunning it writes the same file.  Usage: python3 tools/gen_manifest_spirit.py [repoRoot]
"""
import os
import sys

from PIL import Image

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "..")
OUT = os.path.join(ROOT, "src/main/resources/assets/relicforge/textures/entity/manifest_spirit.png")

BASE, PLATE, SEAM, DEEP, GLOW = 236, 178, 124, 64, 255

img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
px = img.load()


def put(x, y, v, a=255):
    if 0 <= x < 64 and 0 <= y < 64:
        px[x, y] = (v, v, v, a)


def rect(x0, y0, x1, y1, v, a=255):
    for y in range(y0, y1):
        for x in range(x0, x1):
            put(x, y, v, a)


def shade(x0, y0, x1, y1):
    """A face of a box: base with a soft darker rim, so the shape reads under one flat colour."""
    rect(x0, y0, x1, y1, BASE)
    for x in range(x0, x1):
        put(x, y1 - 1, PLATE)
    for y in range(y0, y1):
        put(x0, y, PLATE)
        put(x1 - 1, y, PLATE)


def box(u, v, w, h, d):
    """Every face of a model box whose texture starts at (u, v), w wide, h tall, d deep."""
    shade(u + d, v, u + d + w, v + d)               # top
    shade(u + d + w, v, u + d + 2 * w, v + d)       # bottom
    shade(u, v + d, u + d, v + d + h)               # right
    shade(u + d, v + d, u + d + w, v + d + h)       # front
    shade(u + d + w, v + d, u + 2 * d + w, v + d + h)  # left
    shade(u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h)  # back


# Head (8x8x8 at 0,0), body (8x12x4 at 16,16), arms (4x12x4), legs (4x12x4).
box(0, 0, 8, 8, 8)
box(16, 16, 8, 12, 4)
box(40, 16, 4, 12, 4)   # right arm
box(32, 48, 4, 12, 4)   # left arm
box(0, 16, 4, 12, 4)    # right leg
box(16, 48, 4, 12, 4)   # left leg

# Face (front of head at 8..16, 8..16): a dark mask, a visor band, two burning eye slits and a crest down the middle.
rect(8, 11, 16, 15, DEEP)
rect(9, 12, 12, 13, GLOW)
rect(12, 12, 15, 13, GLOW)
rect(11, 8, 13, 11, SEAM)
rect(10, 15, 14, 16, SEAM)
# The crest over the top and down the back of the head.
rect(11, 0, 13, 8, SEAM)
rect(27, 8, 29, 16, SEAM)
# Cheek plates on the sides.
rect(1, 11, 7, 15, PLATE)
rect(17, 11, 23, 15, PLATE)

# Chest (body front at 20..28, 20..32): a breastplate split down the middle, a diamond emblem, a belt.
rect(20, 20, 28, 25, PLATE)
for i in range(3):
    put(23 - i, 22 + i, GLOW)
    put(24 + i, 22 + i, GLOW)
    put(23 - i, 26 - i, GLOW)
    put(24 + i, 26 - i, GLOW)
rect(23, 21, 25, 22, GLOW)
rect(20, 29, 28, 30, DEEP)
rect(23, 29, 25, 30, GLOW)
# A seam down the back and a belt round it.
rect(35, 20, 37, 29, SEAM)
rect(32, 29, 40, 30, DEEP)
rect(16, 29, 20, 30, DEEP)
rect(28, 29, 32, 30, DEEP)

# Arms: shoulder pads on top, a gauntlet band and knuckles at the bottom.
for (u, v) in ((40, 16), (32, 48)):
    rect(u + 4, v, u + 8, v + 4, PLATE)          # top
    rect(u, v + 4, u + 16, v + 7, PLATE)         # pauldron band round the shoulder
    rect(u, v + 11, u + 16, v + 12, DEEP)        # gauntlet edge
    rect(u, v + 12, u + 16, v + 16, PLATE)       # gauntlet
    rect(u + 8, v, u + 12, v + 4, SEAM)          # fist (bottom face)
    put(u + 5, v + 14, GLOW)                     # a stud on the back of the hand
    put(u + 6, v + 14, GLOW)

# Legs: knee plates and dark greaves.
for (u, v) in ((0, 16), (16, 48)):
    rect(u, v + 8, u + 16, v + 10, PLATE)
    rect(u + 4, v + 8, u + 8, v + 10, GLOW)
    rect(u, v + 13, u + 16, v + 16, SEAM)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT, optimize=False)
print("wrote", OUT)
