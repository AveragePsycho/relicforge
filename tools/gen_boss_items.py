#!/usr/bin/env python3
"""Item textures and models for the Nether/End step 8 boss materials: the Dragon's Knot Scale and the Wither's
Incinerator Ash.

Run from the repo root: python3 tools/gen_boss_items.py
Deterministic: rerunning it leaves every file byte-identical.

Look (blocky, stylized):
- Knot Scale: a flat, stepped dragon scale, near-black with a purple sheen along its ridges, a band of grey strand
  fibre knotted across it.
- Incinerator Ash: a heap of soot-grey ash, darker where it's packed, a few ember specks still alive in it.
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'relicforge')
ITEM_TEX = os.path.join(ROOT, 'textures', 'item')
ITEM_MODELS = os.path.join(ROOT, 'models', 'item')


def shade(c, k):
    return tuple(max(0, min(255, int(round(v * k)))) for v in c)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def knot_scale():
    img = Image.new('RGBA', (16, 16))
    body, sheen = (34, 26, 44), (176, 96, 214)
    for y in range(1, 15):
        # A stepped shield shape, widest a third of the way down, coming to a blunt point.
        half = 6 if y < 6 else 6 - (y - 5) * 0.75
        for x in range(16):
            cx = x - 7.5
            if abs(cx) > half:
                continue
            ridge = abs(cx) < 0.6 or (y + int(abs(cx))) % 4 == 0
            k = 1.0 + 0.25 * (1 - y / 15)
            c = mix(shade(body, k), sheen, 0.45 if ridge else 0.08)
            if abs(cx) > half - 1:
                c = shade(c, 0.6)
            img.putpixel((x, y), c + (255,))
    fibre = (150, 146, 136)
    for x in range(2, 14):  # the band of fibre across it
        if img.getpixel((x, 7))[3]:
            for y in (7, 8):
                img.putpixel((x, y), shade(fibre, 0.85 if (x + y) % 3 else 1.1) + (255,))
    for (x, y) in ((7, 6), (8, 6), (7, 9), (8, 9), (6, 7), (9, 8)):  # the knot
        img.putpixel((x, y), shade(fibre, 1.15) + (255,))
    return img


def incinerator_ash():
    img = Image.new('RGBA', (16, 16))
    rng = random.Random(4819)
    soot = (92, 88, 86)
    for y in range(16):
        for x in range(16):
            cx, cy = x - 7.5, y - 11
            # A low heap: wider than tall.
            if cy > 3 or (cx / 7.2) ** 2 + (cy / 6.5) ** 2 > 1 or cy < -6:
                continue
            k = 0.7 + 0.5 * (1 - (y - 5) / 11) + rng.uniform(-0.12, 0.12)
            c = shade(soot, k)
            if rng.random() < 0.05:
                c = (232, 96, 38) if rng.random() < 0.6 else (255, 180, 70)
            img.putpixel((x, y), c + (255,))
    return img


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def main():
    for name, img in (('knot_scale', knot_scale()), ('incinerator_ash', incinerator_ash())):
        os.makedirs(ITEM_TEX, exist_ok=True)
        img.save(os.path.join(ITEM_TEX, name + '.png'))
        write(os.path.join(ITEM_MODELS, name + '.json'), {'parent': 'minecraft:item/generated',
                                                          'textures': {'layer0': 'relicforge:item/' + name}})


if __name__ == '__main__':
    main()
