#!/usr/bin/env python3
"""Animation thread A2: AnimDump frames to a looping GIF, bodies side by side at one fixed scale, on a ground of
1-block tiles that scrolls as the clip's planted foot sweeps it (so a foot that slides shows against the tiles).
  anim.py frames.json out.gif [yaw] [pitch] [title] [ms_per_frame] [repeat]"""
import json
import os
import sys
from multiprocessing import Pool

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(__file__)
sys.path.insert(0, os.path.join(HERE, '..'))
sys.path.insert(0, os.path.join(HERE, '..', 'sea_preview'))
import preview_shapes as P  # noqa: E402
import importlib.util  # noqa: E402
import render as sea  # noqa: E402,F401  (sea_preview's, which bake_preview's render imports)
_spec = importlib.util.spec_from_file_location('bake_render', os.path.join(HERE, '..', 'bake_preview', 'render.py'))
bake = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(bake)

W, H, SCALE = 300, 360, 8.0
YAW, PITCH = -62.0, 10.0


def ground(sc, shift):
    # Tiles 16 px, from z -40 to +40, x -20..20, two tones; y = 0 is the body's footing.
    for i in range(-4, 5):
        for j in range(-2, 2):
            z0 = i * 16 + (shift % 32) - 0.0
            x0 = j * 16
            col = (52, 60, 58) if (i + j) % 2 == 0 else (40, 47, 46)
            z0 = i * 16 + (shift % 32)
            pts = [(x0, 0, z0), (x0 + 16, 0, z0), (x0 + 16, 0, z0 + 16), (x0, 0, z0 + 16)]
            sc.add_quad([np.array(p, float) for p in pts], col, np.array([0, 1.0, 0]))


def centre(frs, yaw, pitch):
    view = P.view_matrix(yaw, pitch) @ P.TO_MODEL
    xs = []
    for fr in frs:
        for q in fr['b']['quads']:
            for k in range(4):
                p = q['p'][k * 3:k * 3 + 3]
                xs.append((view @ np.array([*p, 1.0]))[0])
    return (min(xs) + max(xs)) / 2


def frame(args):
    fr, yaw, pitch, cx = args
    sc = P.Scene()
    bake.baked(fr['b'])(sc)
    body = list(sc.quads)
    sc.quads = []
    ground(sc, fr['shift'])
    for q in body:
        sc.quads.append(q)
    view = P.view_matrix(yaw, pitch) @ P.TO_MODEL
    img = P.render(sc, (W, H), view, SCALE, (W / 2 - cx * SCALE, H * 0.80))
    out = Image.new('RGBA', (W, H), (14, 34, 40, 255))
    out.alpha_composite(img)
    P.label(out, fr['b']['title'])
    return out


def main():
    frs = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    yaw = float(sys.argv[3]) if len(sys.argv) > 3 else YAW
    pitch = float(sys.argv[4]) if len(sys.argv) > 4 else PITCH
    title = sys.argv[5] if len(sys.argv) > 5 else ''
    ms = int(sys.argv[6]) if len(sys.argv) > 6 else 60
    bodies = sorted({f['body'] for f in frs})
    n = max(f['frame'] for f in frs) + 1
    cxs = {b: centre([f for f in frs if f['body'] == b], yaw, pitch) for b in bodies}
    with Pool(4) as pool:
        imgs = pool.map(frame, [(f, yaw, pitch, cxs[f['body']]) for f in frs])
    by = {(f['body'], f['frame']): im for f, im in zip(frs, imgs)}
    top = 34 if title else 0
    sheets = []
    for k in range(n):
        s = Image.new('RGBA', (W * len(bodies), H + top), (8, 20, 24, 255))
        for c, b in enumerate(bodies):
            s.paste(by[(b, k)], (c * W, top))
        if title:
            d = ImageDraw.Draw(s)
            try:
                font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 20)
            except OSError:
                font = ImageFont.load_default()
            d.text((10, 6), title, fill=(240, 220, 160, 255), font=font)
        sheets.append(s.convert('RGB'))
    repeat = int(sys.argv[7]) if len(sys.argv) > 7 else 1
    seq = sheets * repeat
    seq[0].save(out, save_all=True, append_images=seq[1:], duration=ms, loop=0, optimize=True)
    print(out)


if __name__ == '__main__':
    main()
