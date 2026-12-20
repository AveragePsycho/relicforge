#!/usr/bin/env python3
"""Round 7 B1 preview: AnimDump "pile" frames (every body's posed quads in world pixels) drawn in one scene with the
wall and the ground, quads in the mean colour of their texels (fast enough for 40 bodies a frame).
  pile.py frames.json out.gif [yaw] [pitch] [title] [ms] [scale]"""
import json
import os
import sys
from multiprocessing import Pool

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(__file__)
sys.path.insert(0, os.path.join(HERE, '..'))
import preview_shapes as P  # noqa: E402

W, H = 760, 460
ATLAS = np.array(P.ATLAS.convert('RGBA'))
_cache = {}


def mean_colour(uv, rgb):
    key = (uv, rgb)
    if key in _cache:
        return _cache[key]
    u0, v0, u1, v1 = uv
    x0, x1 = sorted((int(u0 * 512), int(u1 * 512)))
    y0, y1 = sorted((int(v0 * 512), int(v1 * 512)))
    reg = ATLAS[y0:max(y0 + 1, y1), x0:max(x0 + 1, x1)].reshape(-1, 4)
    reg = reg[reg[:, 3] >= 128] if (reg[:, 3] >= 128).any() else reg
    c = reg[:, :3].mean(axis=0)
    t = ((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255)
    out = tuple(int(c[k] * t[k] / 255) for k in range(3))
    _cache[key] = out
    return out


def box(sc, x0, y0, z0, x1, y1, z1, col, top=None):
    v = lambda a, b, c: np.array([a, b, c], float)
    faces = [
        ([v(x0, y1, z0), v(x1, y1, z0), v(x1, y1, z1), v(x0, y1, z1)], (0, 1, 0), top or col),
        ([v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1)], (0, 0, 1), col),
        ([v(x0, y0, z0), v(x0, y1, z0), v(x1, y1, z0), v(x1, y0, z0)], (0, 0, -1), col),
        ([v(x0, y0, z0), v(x0, y0, z1), v(x0, y1, z1), v(x0, y1, z0)], (-1, 0, 0), col),
        ([v(x1, y0, z0), v(x1, y1, z0), v(x1, y1, z1), v(x1, y0, z1)], (1, 0, 0), col),
    ]
    for pts, n, c in faces:
        sc.add_quad(pts, c, np.array(n, float))


BODIES = []


def init(bodies):
    BODIES[:] = bodies


def frame(args):
    fr, yaw, pitch, scale, cx, cy = args
    sc = P.Scene()
    # Ground: 1-block tiles.
    for i in range(-8, 14):
        for j in range(-4, 4):
            col = (52, 60, 58) if (i + j) % 2 == 0 else (42, 49, 48)
            z0, x0 = i * 16, j * 16
            sc.add_quad([np.array(p, float) for p in [(x0, 0, z0), (x0 + 16, 0, z0), (x0 + 16, 0, z0 + 16), (x0, 0, z0 + 16)]],
                        col, np.array([0, 1.0, 0]))
    # The wall: 3 high, 1 thick, its face at z = 0, blocks drawn as courses.
    for k in range(3):
        for j in range(-4, 4):
            c = (112, 104, 96) if (j + k) % 2 == 0 else (98, 92, 86)
            box(sc, j * 16, k * 16, -16, j * 16 + 16, k * 16 + 16, 0, c, (124, 116, 108))
    for entry in fr:
        i, mats = entry[0], np.array(entry[1:]).reshape(-1, 3, 4)
        for q in BODIES[i]:
            m = mats[q[0]]
            pts = np.array(q[1:13]).reshape(4, 3)
            wp = pts @ m[:, :3].T + m[:, 3]
            n = m[:, :3] @ np.array(q[18:21])
            sc.add_quad(list(wp), mean_colour(tuple(q[13:17]), int(q[17])), n)
    view = P.view_matrix(yaw, pitch) @ P.TO_MODEL
    img = P.render(sc, (W, H), view, scale, (W / 2 + cx, H * 0.72 + cy), ss=1)
    out = Image.new('RGBA', (W, H), (14, 34, 40, 255))
    out.alpha_composite(img)
    return out


def main():
    data = json.load(open(sys.argv[1]))
    frs = data['frames']
    out = sys.argv[2]
    yaw = float(sys.argv[3]) if len(sys.argv) > 3 else -60
    pitch = float(sys.argv[4]) if len(sys.argv) > 4 else 14
    title = sys.argv[5] if len(sys.argv) > 5 else ''
    ms = int(sys.argv[6]) if len(sys.argv) > 6 else 50
    scale = float(sys.argv[7]) if len(sys.argv) > 7 else 2.6
    cx = float(sys.argv[8]) if len(sys.argv) > 8 else 0
    cy = float(sys.argv[9]) if len(sys.argv) > 9 else 0
    with Pool(4, initializer=init, initargs=(data['bodies'],)) as pool:
        imgs = pool.map(frame, [(f, yaw, pitch, scale, cx, cy) for f in frs])
    sheets = []
    for im in imgs:
        if title:
            d = ImageDraw.Draw(im)
            try:
                font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 18)
            except OSError:
                font = ImageFont.load_default()
            d.text((10, 8), title, fill=(240, 220, 160, 255), font=font)
        sheets.append(im.convert('RGB'))
    sheets[0].save(out, save_all=True, append_images=sheets[1:], duration=ms, loop=0, optimize=True)
    print(out)


if __name__ == '__main__':
    main()
