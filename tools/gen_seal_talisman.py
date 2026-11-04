#!/usr/bin/env python3
"""The Seals cornerstone's item art: the Seal Talisman, a long paper slip with a red seal and inked strokes. Run from
the repo root: python3 tools/gen_seal_talisman.py

It owns textures/item/seal_talisman.png; models/item/seal_talisman.json comes from tools/gen_rune_items.py. Deterministic.
"""
import json, os
from PIL import Image

ROOT = 'src/main/resources/assets/relicforge'
os.makedirs(f'{ROOT}/textures/item', exist_ok=True)
os.makedirs(f'{ROOT}/models/item', exist_ok=True)

PAPER = (232, 218, 176)
PAPER_LIT = (248, 240, 210)
PAPER_DIM = (196, 178, 132)
EDGE = (130, 108, 70)
INK = (40, 32, 36)
SEAL = (186, 40, 40)
SEAL_LIT = (230, 84, 70)

im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
px = im.load()
# The slip: tall and narrow, leaning a little, its edges darker.
for y in range(1, 15):
    shift = 1 if y < 5 else 0 if y < 10 else -1
    for x in range(5 + shift, 11 + shift):
        edge = x == 5 + shift or x == 10 + shift or y in (1, 14)
        c = EDGE if edge else PAPER_LIT if x == 6 + shift else PAPER_DIM if x == 9 + shift else PAPER
        px[x, y] = c + (255,)
# Inked strokes down the middle.
for x, y in [(7, 2), (8, 2), (8, 3), (7, 4), (7, 6), (8, 6), (7, 7), (8, 10), (7, 11), (8, 11), (7, 12)]:
    px[x + (1 if y < 5 else 0 if y < 10 else -1), y] = INK + (255,)
# The red seal, a round stamp low on the slip.
for x, y in [(6, 8), (7, 8), (8, 8), (6, 9), (8, 9), (7, 9)]:
    px[x, y] = SEAL + (255,)
px[6, 8] = SEAL_LIT + (255,)
im.save(f'{ROOT}/textures/item/seal_talisman.png')

# The item is a 3D model (polish audit P14b); the sprite above is its particle texture.
import sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_rune_items
gen_rune_items.write('seal_talisman')
