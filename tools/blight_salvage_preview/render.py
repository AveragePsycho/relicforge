#!/usr/bin/env python3
"""rf217: the Salvaged skin stage on vanilla box models (cow, zombie), beside Hollowed, from SalvageDump's layers.
Uses the project's Blight mockup renderer (project files blight/blight_mock.py).
Usage: render.py <layers dir> <out.png> <mock dir>"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

src, out, mock = sys.argv[1], sys.argv[2], sys.argv[3]
sys.path.insert(0, mock)
import blight_mock as M  # noqa: E402

TEAL = np.array([70, 255, 200])
STAGES = [(4, 'Hollowed (a living creature)'), (5, 'Salvaged: moving part'), (6, 'Salvaged: structural'),
          (7, 'Salvaged: Index specimen')]


def layers(name, st):
    rot = np.array(Image.open(os.path.join(src, f'{name}_{st}_rot.png')).convert('RGBA'))
    seams = np.array(Image.open(os.path.join(src, f'{name}_{st}_seams.png')).convert('RGBA'))[:, :, 3] > 128
    t = rot.copy()
    t[seams, :3] = TEAL
    return t, seams


def main():
    cell = (380, 400)
    rows = [('cow', M.cow_parts, 12.0, (0, 12, 0)), ('zombie', M.zombie_parts, 9.5, (0, 9, 0))]
    sheet = Image.new('RGB', (cell[0] * len(STAGES), cell[1] * len(rows) + 50), (12, 11, 15))
    dr = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 17)
    except Exception:
        font = ImageFont.load_default()
    for i, (st, label) in enumerate(STAGES):
        dr.text((i * cell[0] + 14, 16), label, fill=(225, 220, 235), font=font)
        for r, (name, parts, scale, centre) in enumerate(rows):
            t, e = layers(name, st)
            sc = M.Scene()
            M.draw_parts(sc, parts(), t, e)
            im = M.render(sc, cell, scale=scale, center=centre, bg=M.background(cell, tuple(TEAL)))
            sheet.paste(im, (i * cell[0], 50 + r * cell[1]))
    sheet.save(out)
    print(out)


if __name__ == '__main__':
    main()
