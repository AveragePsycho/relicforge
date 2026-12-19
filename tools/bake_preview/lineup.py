#!/usr/bin/env python3
"""Horde rework R3: a strain's line-up of postures, front / side / three-quarter, full mesh and mid mesh, and the mid
mesh at its on-screen size at 24 blocks (1080p, 70 degree FOV) blown up 2x. Input: BakeDump 'lineup' JSON, full and mid.
  lineup.py full.json mid.json out.png"""
import importlib.util
import json
import os
import sys

from PIL import Image, ImageDraw

_here = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location('bake_real', os.path.join(_here, 'real.py'))
REAL = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(REAL)
R = REAL.R

VIEWS = (('front', -25), ('side', -90), ('three-quarter', -55))
PW, PH = 190, 210
LABEL = 22


def main():
    full = json.load(open(sys.argv[1]))
    mid = json.load(open(sys.argv[2]))
    out = sys.argv[3]
    n = len(full)
    blocks = []
    for name, bodies in (('full mesh', full), ('mid mesh', mid)):
        for view, yaw in VIEWS:
            row = Image.new('RGB', (PW * n, PH + LABEL), REAL.BG)
            ImageDraw.Draw(row).text((6, 4), '%s, %s' % (name, view), fill=(230, 230, 230))
            for i, b in enumerate(bodies):
                row.paste(R.panel(b, yaw, 6, size=(PW, PH)).convert('RGB'), (i * PW, LABEL))
            blocks.append(row)
    # The mid mesh as drawn at 24 blocks, then 2x nearest so the pixels show.
    for view, yaw in VIEWS:
        smalls = [REAL.shrink(R.panel(dict(b, title=''), yaw, 6, size=(400, 470)), b['h'], 24) for b in mid]
        big = [s.resize((s.size[0] * 2, s.size[1] * 2), Image.NEAREST) for s in smalls]
        hh = max(b.size[1] for b in big) + 16
        row = Image.new('RGB', (PW * n, hh + LABEL), REAL.SKY)
        d = ImageDraw.Draw(row)
        d.text((6, 4), 'mid mesh on screen at 24 blocks (1080p), %s, shown 2x' % view, fill=(0, 0, 0))
        for i, b in enumerate(big):
            row.paste(b, (i * PW + (PW - b.size[0]) // 2, LABEL + hh - 8 - b.size[1]))
        blocks.append(row)
    sheet = Image.new('RGB', (PW * n, sum(b.size[1] for b in blocks)), REAL.BG)
    y = 0
    for b in blocks:
        sheet.paste(b, (0, y))
        y += b.size[1]
    sheet.save(out)
    print(out)


if __name__ == '__main__':
    main()
