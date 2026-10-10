#!/usr/bin/env python3
"""rf219: bodies in the machinery, a mock close-up: Salvaged structural creatures (stage 6) sunk half into a plated
wall (the Foundry frame's lower course), on the beat at rest and swollen. Usage: bodies.py <layers dir> <out.png> <mock dir>"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

src, out, mock = sys.argv[1], sys.argv[2], sys.argv[3]
sys.path.insert(0, mock)
import blight_mock as M  # noqa: E402

TEAL = np.array([70, 255, 200])
TONES = [(0x1E, 0x18, 0x26), (0x36, 0x2C, 0x44), (0x58, 0x4C, 0x66)]


def layers(name, st=6):
    rot = np.array(Image.open(os.path.join(src, f'{name}_{st}_rot.png')).convert('RGBA'))
    seams = np.array(Image.open(os.path.join(src, f'{name}_{st}_seams.png')).convert('RGBA'))[:, :, 3] > 128
    t = rot.copy(); t[seams, :3] = TEAL
    return t, seams


def wall(sc):
    # Five blocks wide, three high, the face at z=0 (model pixels, y down from y=24 at the floor).
    for bx in range(-2, 3):
        for by in range(3):
            tone = TONES[(bx + by) % 2 + (1 if by == 2 else 0)]
            sc.box(np.eye(4), bx * 16 - 8, 24 - (by + 1) * 16, 0, 16, 16, 16, color=tone)
            sc.box(np.eye(4), bx * 16 - 8, 24 - (by + 1) * 16 + 7.5, -0.05, 16, 1, 0.1, color=tuple(TEAL), emissive=True)


def scene(breath):
    sc = M.Scene()
    wall(sc)
    z_tex, z_em = layers('zombie')
    for i, x in enumerate((-24, 0, 24)):
        # Standing in the wall's face, back half sunk in, facing out (-z), swelling out on the beat.
        base = M.T(x, 0, 0) @ np.diag([1, 1 + breath * 0.25, 1 + breath, 1.0])
        M.draw_parts(sc, M.zombie_parts(base), z_tex, z_em)
    return sc


def main():
    cell = (640, 520)
    sheet = Image.new('RGB', (cell[0] * 2, cell[1] + 50), (12, 11, 15))
    dr = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 17)
    except Exception:
        font = ImageFont.load_default()
    for i, (b, label) in enumerate([(0.0, 'Bodies in the wall, between beats'), (0.06, 'On the beat: they breathe out')]):
        dr.text((i * cell[0] + 14, 16), label, fill=(225, 220, 235), font=font)
        im = M.render(scene(b), cell, scale=6.0, yaw=-30, pitch=10, center=(0, 2, 0), bg=M.background(cell, tuple(TEAL)))
        sheet.paste(im, (i * cell[0], 50))
    sheet.save(out)
    print(out)


if __name__ == '__main__':
    main()
