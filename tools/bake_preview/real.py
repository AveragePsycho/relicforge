#!/usr/bin/env python3
"""Horde rework R3: full / mid / far side by side, and at the size each is drawn on a 1080p screen (70 degree FOV):
full at 12 blocks, mid at 24, far at 64. Input: BakeDump's 'grid' JSON (three bodies a row: full, mid, far).
  real.py grid.json out.png"""
import importlib.util
import json
import os
import sys

from PIL import Image, ImageDraw

# tools/bake_preview/render.py imports tools/sea_preview/render.py as "render": load ours under another name.
_spec = importlib.util.spec_from_file_location('bake_render', os.path.join(os.path.dirname(__file__), 'render.py'))
R = importlib.util.module_from_spec(_spec)
sys.path.remove(os.path.dirname(os.path.abspath(__file__))) if os.path.dirname(os.path.abspath(__file__)) in sys.path else None
_spec.loader.exec_module(R)

BG = (14, 34, 40)
SKY = (120, 150, 175)
DIST = {0: 12, 1: 24, 2: 64}
PX_PER_BLOCK_AT_1 = 1080 / (2 * 0.7002)   # 1080 / (2 tan 35deg): pixels per block at one block away


def shrink(panel, h_blocks, dist):
    """The figure cropped out of its panel and scaled to its on-screen height (box filter, like coverage)."""
    im = panel.convert('RGB')
    w, h = im.size
    px = im.load()
    xs, ys = [], []
    for y in range(22, h):
        for x in range(w):
            if px[x, y] != BG:
                xs.append(x)
                ys.append(y)
    crop = im.crop((min(xs), min(ys), max(xs) + 1, max(ys) + 1))
    # Keep the background out of the mix: paste on the sky colour first.
    mask = Image.new('L', crop.size, 0)
    cp, mp = crop.load(), mask.load()
    for y in range(crop.size[1]):
        for x in range(crop.size[0]):
            if cp[x, y] != BG:
                mp[x, y] = 255
    sky = Image.new('RGB', crop.size, SKY)
    sky.paste(crop, (0, 0), mask)
    target = max(2, round(h_blocks * PX_PER_BLOCK_AT_1 / dist))
    s = target / crop.size[1]
    return sky.resize((max(1, round(crop.size[0] * s)), target), Image.BOX)


def main():
    bodies = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    pw, ph = 230, 270
    rows = []
    for i in range(0, len(bodies), 3):
        trio = bodies[i:i + 3]
        panels = [R.panel(b, -35, 10, size=(pw, ph)) for b in trio]
        smalls = [shrink(R.panel(b, -35, 10, size=(400, 470)), b['h'], DIST[j]) for j, b in enumerate(trio)]
        # Strip: 1:1 sizes on the sky, then the mid and far blown up 4x (nearest) to see their pixels.
        strip = Image.new('RGB', (pw * 2, ph), SKY)
        d = ImageDraw.Draw(strip)
        x = 8
        for j, sm in enumerate(smalls):
            strip.paste(sm, (x, ph - 24 - sm.size[1]))
            d.text((x, ph - 20), '%d b' % DIST[j], fill=(0, 0, 0))
            x += sm.size[0] + 10
        x += 10
        for j in (1, 2):
            big = smalls[j].resize((smalls[j].size[0] * 4, smalls[j].size[1] * 4), Image.NEAREST)
            if big.size[1] > ph - 30:
                big = smalls[j].resize((smalls[j].size[0] * 2, smalls[j].size[1] * 2), Image.NEAREST)
            strip.paste(big, (x, ph - 24 - big.size[1]))
            d.text((x, ph - 20), '%d b x%d' % (DIST[j], big.size[1] // smalls[j].size[1]), fill=(0, 0, 0))
            x += big.size[0] + 10
        d.text((6, 4), 'on screen at 1080p (full 12 b, mid 24 b, far 64 b)', fill=(0, 0, 0))
        row = Image.new('RGB', (pw * 5, ph), BG)
        for j, p in enumerate(panels):
            row.paste(p.convert('RGB'), (j * pw, 0))
        row.paste(strip, (pw * 3, 0))
        rows.append(row)
    sheet = Image.new('RGB', (pw * 5, ph * len(rows)), BG)
    for i, r in enumerate(rows):
        sheet.paste(r, (0, i * ph))
    sheet.save(out)
    print(out)


if __name__ == '__main__':
    main()
