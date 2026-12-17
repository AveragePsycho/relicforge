#!/usr/bin/env python3
"""Horde rework W7: z-buffered, textured renders of BoneParity's vertex streams (old per-cube pass vs baked + culled),
and their difference. A row per body: old | new | diff (any pixel that differs, in magenta).
  parity.py parity.json out.png"""
import json
import sys

import numpy as np
from PIL import Image, ImageDraw

ATLAS = np.asarray(Image.open('src/main/resources/assets/relicforge/textures/entity/facsimile.png').convert('RGBA')).astype(np.float32)
W, H = 240, 300
FOCAL = 1.6
L = np.array([0.35, 0.8, 0.45])
L = L / np.linalg.norm(L)


def render(v):
    v = np.asarray(v, dtype=np.float32).reshape(-1, 12)
    img = np.zeros((H, W, 3), np.float32) + 40
    zb = np.full((H, W), np.inf, np.float32)
    quads = v.reshape(-1, 4, 12)
    for q in quads:
        z = -q[:, 2]
        if np.any(z <= 0.01):
            continue
        sx = W / 2 + q[:, 0] / z * FOCAL * H / 2
        sy = H / 2 - q[:, 1] / z * FOCAL * H / 2
        n = q[0, 9:12]
        lam = 0.55 + 0.45 * max(0.0, float(np.dot(n / (np.linalg.norm(n) + 1e-9), L)))
        if q[0, 8] > 0:
            lam = 1.0
        for tri in ((0, 1, 2), (0, 2, 3)):
            x0, y0 = sx[list(tri)], sy[list(tri)]
            minx, maxx = int(max(0, np.floor(x0.min()))), int(min(W - 1, np.ceil(x0.max())))
            miny, maxy = int(max(0, np.floor(y0.min()))), int(min(H - 1, np.ceil(y0.max())))
            if minx > maxx or miny > maxy:
                continue
            (ax, bx, cx), (ay, by, cy) = x0, y0
            den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
            if abs(den) < 1e-9:
                continue
            xs, ys = np.meshgrid(np.arange(minx, maxx + 1) + 0.5, np.arange(miny, maxy + 1) + 0.5)
            w0 = ((by - cy) * (xs - cx) + (cx - bx) * (ys - cy)) / den
            w1 = ((cy - ay) * (xs - cx) + (ax - cx) * (ys - cy)) / den
            w2 = 1 - w0 - w1
            inside = (w0 >= -1e-6) & (w1 >= -1e-6) & (w2 >= -1e-6)
            if not inside.any():
                continue
            iz = 1 / z[list(tri)]
            izp = w0 * iz[0] + w1 * iz[1] + w2 * iz[2]
            depth = 1 / izp
            uv = [q[k, 6:8] for k in tri]
            u = (w0 * uv[0][0] * iz[0] + w1 * uv[1][0] * iz[1] + w2 * uv[2][0] * iz[2]) / izp
            vv = (w0 * uv[0][1] * iz[0] + w1 * uv[1][1] * iz[1] + w2 * uv[2][1] * iz[2]) / izp
            ys_i, xs_i = (ys - 0.5).astype(int), (xs - 0.5).astype(int)
            sub = zb[miny:maxy + 1, minx:maxx + 1]
            win = inside & (depth < sub - 1e-5)
            if not win.any():
                continue
            tu = np.clip((u * 512).astype(int), 0, 511)
            tv = np.clip((vv * 512).astype(int), 0, 511)
            tex = ATLAS[tv, tu]
            win &= tex[..., 3] > 25
            col = tex[..., :3] * q[0, 3:6] * lam
            sub[win] = depth[win]
            img[miny:maxy + 1, minx:maxx + 1][win] = col[win]
    return img


def main():
    bodies = json.load(open(sys.argv[1]))
    rows = []
    report = []
    for b in bodies:
        o, n = render(b['old']), render(b['new'])
        d = np.abs(o - n).max(axis=2) > 6
        diff = (o * 0.35).copy()
        diff[d] = [255, 0, 255]
        row = np.concatenate([o, n, diff], axis=1)
        im = Image.fromarray(np.clip(row, 0, 255).astype(np.uint8))
        dr = ImageDraw.Draw(im)
        dr.text((4, 4), b['name'], fill=(255, 255, 255))
        dr.text((W + 4, 4), 'baked + culled', fill=(255, 255, 255))
        dr.text((2 * W + 4, 4), '%d px differ' % int(d.sum()), fill=(255, 255, 255))
        rows.append(np.asarray(im))
        report.append('%-22s %5d px differ (of %d drawn)' % (b['name'], int(d.sum()), int((np.abs(o - 40).max(axis=2) > 0).sum())))
    half = (len(rows) + 1) // 2
    blank = np.zeros_like(rows[0])
    left = np.concatenate(rows[:half], axis=0)
    right = np.concatenate(rows[half:] + [blank] * (half - len(rows[half:])), axis=0)
    Image.fromarray(np.concatenate([left, right], axis=1)).save(sys.argv[2])
    print('\n'.join(report))


main()
