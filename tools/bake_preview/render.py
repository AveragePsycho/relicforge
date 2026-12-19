#!/usr/bin/env python3
"""Horde rework W1: draws BakeDump's bodies on a sheet: today's bodies (bones and cubes, as tools/sea_preview draws
them) and baked ones (posed quads, texels sampled from the atlas at their UVs and multiplied by the baked colour).
  render.py bodies.json out.png [cols] [yaw] [pitch]"""
import json
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(__file__)
sys.path.insert(0, os.path.join(HERE, '..'))
sys.path.insert(0, os.path.join(HERE, '..', 'sea_preview'))
import preview_shapes as P  # noqa: E402
import render as sea  # noqa: E402


def baked(body):
    def b(sc):
        for q in body['quads']:
            pts = np.array(q['p']).reshape(4, 3)   # top-left, bottom-left, bottom-right, top-right
            u0, v0, u1, v1 = q['uv']
            col = ((q['rgb'] >> 16) & 255, (q['rgb'] >> 8) & 255, q['rgb'] & 255)
            n = np.array(q['n'])
            nu = max(1, int(round(abs(u1 - u0) * 512)))
            nv = max(1, int(round(abs(v1 - v0) * 512)))
            if u0 == u1 and v0 == v1:
                nu = nv = 1
            for j in range(nv):
                for i in range(nu):
                    s0, s1, t0, t1 = i / nu, (i + 1) / nu, j / nv, (j + 1) / nv

                    def at(s, t):
                        top = pts[0] + (pts[3] - pts[0]) * s
                        bot = pts[1] + (pts[2] - pts[1]) * s
                        return top + (bot - top) * t
                    su, tv = (s0 + s1) / 2, (t0 + t1) / 2
                    uu, vv = u0 + (u1 - u0) * su, v0 + (v1 - v0) * tv
                    px = P.ATLAS.getpixel((min(511, int(uu * 512)), min(511, int(vv * 512))))
                    if len(px) > 3 and px[3] < 128 and not (u0 == u1 and v0 == v1):
                        continue   # a clear texel (the mould tiles' gaps): cut out in game
                    sc.add_quad([at(s0, t0), at(s1, t0), at(s1, t1), at(s0, t1)], P.mul_rgb(px, col), n)
    return b


def panel(body, yaw, pitch, size=(280, 320)):
    if 'quads' in body:
        sea.build = lambda bd: baked(bd)
    else:
        sea.build = ORIGINAL
    return sea.panel(body, yaw, pitch, size=size)


ORIGINAL = sea.build


def main():
    bodies = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    cols = int(sys.argv[3]) if len(sys.argv) > 3 else 4
    yaw = float(sys.argv[4]) if len(sys.argv) > 4 else -35
    pitch = float(sys.argv[5]) if len(sys.argv) > 5 else 12
    panels = [panel(b, yaw, pitch) for b in bodies]
    rows = (len(panels) + cols - 1) // cols
    w, h = panels[0].size
    sheet = Image.new('RGBA', (w * cols, h * rows), (0, 0, 0, 255))
    for i, p in enumerate(panels):
        sheet.paste(p, ((i % cols) * w, (i // cols) * h))
    sheet.convert('RGB').save(out)
    print(out)


if __name__ == '__main__':
    main()
