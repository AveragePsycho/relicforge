#!/usr/bin/env python3
"""R6 plain-body mockups: per body front, back, and the full mesh at its on-screen size at 16, 32 and 48 blocks
(1080p, 70 degree FOV). Input: BakeDump 'list' JSON.  plain_sheet.py list.json out.png [cols] [title]"""
import importlib.util
import json
import os
import sys

from PIL import Image, ImageDraw

_spec = importlib.util.spec_from_file_location('bake_real', os.path.join(os.path.dirname(__file__), 'real.py'))
RL = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(RL)
R = RL.R

PW, PH = 230, 270


def tile(b):
    front = R.panel(b, -30, 8, size=(PW, PH)).convert('RGB')
    back = R.panel(dict(b, title='back'), 150, 12, size=(PW, PH)).convert('RGB')
    strip = Image.new('RGB', (PW, PH), RL.SKY)
    d = ImageDraw.Draw(strip)
    x = 6
    big = R.panel(b, -30, 8, size=(400, 470))
    for dist in (16, 32, 48):
        sm = RL.shrink(big, b['h'], dist)
        if sm.size[1] > PH - 30:
            s = (PH - 30) / sm.size[1]
            sm = sm.resize((max(1, int(sm.size[0] * s)), PH - 30), Image.BOX)
            d.text((x, 4), 'cut', fill=(0, 0, 0))
        strip.paste(sm, (x, PH - 22 - sm.size[1]))
        d.text((x, PH - 18), '%d b' % dist, fill=(0, 0, 0))
        x += sm.size[0] + 8
    t = Image.new('RGB', (PW * 3, PH))
    t.paste(front, (0, 0))
    t.paste(back, (PW, 0))
    t.paste(strip, (PW * 2, 0))
    return t


def main():
    bodies = json.load(open(sys.argv[1]))
    cols = int(sys.argv[3]) if len(sys.argv) > 3 else 2
    tiles = [tile(b) for b in bodies]
    w, h = tiles[0].size
    rows = (len(tiles) + cols - 1) // cols
    head = 30 if len(sys.argv) > 4 else 0
    sheet = Image.new('RGB', (w * cols, h * rows + head), RL.BG)
    if head:
        ImageDraw.Draw(sheet).text((10, 8), sys.argv[4], fill=(240, 230, 170))
    for i, t in enumerate(tiles):
        sheet.paste(t, ((i % cols) * w, head + (i // cols) * h))
    sheet.save(sys.argv[2])
    print(sys.argv[2])


if __name__ == '__main__':
    main()
