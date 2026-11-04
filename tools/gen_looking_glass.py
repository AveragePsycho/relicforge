#!/usr/bin/env python3
"""The Looking-Glass cornerstone's item art: the Trapped Reflection, a hand mirror with a dark shape moving in its
glass. Run from the repo root: python3 tools/gen_looking_glass.py

It owns textures/item/trapped_reflection.png; models/item/trapped_reflection.json comes from tools/gen_rune_items.py. Deterministic.
"""
import json, os
from PIL import Image

ROOT = 'src/main/resources/assets/relicforge'
os.makedirs(f'{ROOT}/textures/item', exist_ok=True)
os.makedirs(f'{ROOT}/models/item', exist_ok=True)

FRAME_DARK = (88, 70, 48)
FRAME = (176, 140, 74)
FRAME_LIT = (232, 200, 120)
GLASS = (196, 210, 224)
GLASS_LIT = (238, 244, 250)
GLASS_DIM = (150, 166, 184)
SHADE = (44, 38, 60)
EYE = (250, 236, 170)

im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
px = im.load()
cx, cy, rx, ry = 8.5, 6.0, 4.6, 5.2
for y in range(16):
    for x in range(16):
        dx, dy = (x + 0.5 - cx) / rx, (y + 0.5 - cy) / ry
        d = dx * dx + dy * dy
        if d <= 0.62:
            # The glass: lit top left, dimmer bottom right, a diagonal sheen.
            t = (dx + dy) * 0.5
            c = GLASS_LIT if t < -0.35 else GLASS if t < 0.25 else GLASS_DIM
            if abs((x - y) - 2) <= 0 and t < 0:
                c = GLASS_LIT
            px[x, y] = c + (255,)
        elif d <= 1.0:
            px[x, y] = (FRAME_LIT if dx + dy < -0.3 else FRAME if dx + dy < 0.5 else FRAME_DARK) + (255,)
# The handle, down and to the left.
for i, (x, y) in enumerate([(7, 11), (6, 12), (5, 12), (5, 13), (4, 13), (4, 14), (3, 14), (3, 15)]):
    px[x, y] = (FRAME_LIT if i % 3 == 0 else FRAME) + (255,)
for x, y in [(6, 11), (4, 12), (3, 13), (2, 14)]:
    px[x, y] = FRAME_DARK + (255,)
# The shape caught in it: a hunched silhouette with two pale eyes.
for x, y in [(8, 4), (9, 4), (7, 5), (8, 5), (9, 5), (10, 5), (7, 6), (8, 6), (9, 6), (10, 6), (6, 7), (7, 7), (8, 7), (9, 7),
             (10, 7), (11, 7), (6, 8), (7, 8), (8, 8), (9, 8), (10, 8), (11, 8)]:
    px[x, y] = SHADE + (255,)
px[8, 5] = EYE + (255,)
px[10, 5] = EYE + (255,)
im.save(f'{ROOT}/textures/item/trapped_reflection.png')

# The item is a 3D model (polish audit P14b); the sprite above is its particle texture.
import sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_rune_items
gen_rune_items.write('trapped_reflection')
