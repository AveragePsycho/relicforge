#!/usr/bin/env python3
"""A baked body seen up close in perspective, as a player sees it at about a block (R6 mould check: no gaps, no shell).
Z-buffered, one texel per sub-quad (texels from the atlas at the quad's UVs, times its baked colour; clear texels cut).
  close.py bodies.json out.png [dist_blocks] [yaw_deg] [pitch_deg] [index]
Camera: dist blocks from the head's centre, yaw 0 = straight at the face (front is -Z), pitch > 0 = looking down."""
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(__file__)
sys.path.insert(0, os.path.join(HERE, '..'))
import preview_shapes as P  # noqa: E402

W, H = 640, 480
FOV = 70.0


def texel_quads(body):
    """(4 corners px, rgb, normal) per texel of every quad."""
    out = []
    for q in body['quads']:
        pts = np.array(q['p'], dtype=float).reshape(4, 3)
        u0, v0, u1, v1 = q['uv']
        col = ((q['rgb'] >> 16) & 255, (q['rgb'] >> 8) & 255, q['rgb'] & 255)
        n = np.array(q['n'], dtype=float)
        nu = max(1, int(round(abs(u1 - u0) * 512)))
        nv = max(1, int(round(abs(v1 - v0) * 512)))
        flat = u0 == u1 and v0 == v1
        if flat:
            nu = nv = 1
        for j in range(nv):
            for i in range(nu):
                s0, s1, t0, t1 = i / nu, (i + 1) / nu, j / nv, (j + 1) / nv

                def at(s, t):
                    top = pts[0] + (pts[3] - pts[0]) * s
                    bot = pts[1] + (pts[2] - pts[1]) * s
                    return top + (bot - top) * t
                uu, vv = u0 + (u1 - u0) * (s0 + s1) / 2, v0 + (v1 - v0) * (t0 + t1) / 2
                px = P.ATLAS.getpixel((min(511, int(uu * 512)), min(511, int(vv * 512))))
                if len(px) > 3 and px[3] < 128 and not flat:
                    continue
                out.append(([at(s0, t0), at(s1, t0), at(s1, t1), at(s0, t1)], P.mul_rgb(px, col), n))
    return out


def render(body, dist, yaw, pitch):
    tq = texel_quads(body)
    allp = np.array([c for q in body['quads'] for c in np.array(q['p']).reshape(4, 3)])
    top = allp[:, 1].max()
    target = np.array([allp[:, 0].mean(), top - 4.0, allp[:, 2].mean()])   # the head's middle (px)
    d = dist * 16
    yr, pr = math.radians(yaw), math.radians(pitch)
    eye = target + d * np.array([math.sin(yr) * math.cos(pr), math.sin(pr), -math.cos(yr) * math.cos(pr)])
    fwd = target - eye
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0])
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    f = (H / 2) / math.tan(math.radians(FOV / 2))
    light = np.array([0.3, 0.9, -0.4])
    light /= np.linalg.norm(light)
    img = np.zeros((H, W, 3), dtype=np.float32)
    img[:] = (150, 178, 210)
    zb = np.full((H, W), np.inf, dtype=np.float32)
    ys, xs = np.mgrid[0:H, 0:W]
    for pts, rgb, n in tq:
        rel = np.array(pts) - eye
        if np.dot(n, rel[0]) >= 0:
            continue   # facing away
        cz = rel @ fwd
        if (cz <= 0.5).any():
            continue
        sx = W / 2 + f * (rel @ right) / cz
        sy = H / 2 - f * (rel @ up) / cz
        shade = 0.55 + 0.45 * max(0.0, float(np.dot(n, light)))
        col = np.array(rgb[:3], dtype=np.float32) * shade
        for a, b, c in ((0, 1, 2), (0, 2, 3)):
            x0, x1 = int(max(0, math.floor(min(sx[a], sx[b], sx[c])))), int(min(W - 1, math.ceil(max(sx[a], sx[b], sx[c]))))
            y0, y1 = int(max(0, math.floor(min(sy[a], sy[b], sy[c])))), int(min(H - 1, math.ceil(max(sy[a], sy[b], sy[c]))))
            if x1 < x0 or y1 < y0:
                continue
            px, py = xs[y0:y1 + 1, x0:x1 + 1] + 0.5, ys[y0:y1 + 1, x0:x1 + 1] + 0.5
            den = (sy[b] - sy[c]) * (sx[a] - sx[c]) + (sx[c] - sx[b]) * (sy[a] - sy[c])
            if abs(den) < 1e-9:
                continue
            l1 = ((sy[b] - sy[c]) * (px - sx[c]) + (sx[c] - sx[b]) * (py - sy[c])) / den
            l2 = ((sy[c] - sy[a]) * (px - sx[c]) + (sx[a] - sx[c]) * (py - sy[c])) / den
            l3 = 1 - l1 - l2
            inside = (l1 >= -1e-6) & (l2 >= -1e-6) & (l3 >= -1e-6)
            # perspective-correct depth: 1/z interpolates linearly
            iz = l1 / cz[a] + l2 / cz[b] + l3 / cz[c]
            z = 1 / np.maximum(iz, 1e-9)
            sub = zb[y0:y1 + 1, x0:x1 + 1]
            win = inside & (z < sub)
            sub[win] = z[win]
            img[y0:y1 + 1, x0:x1 + 1][win] = col
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))


def main():
    bodies = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    dist = float(sys.argv[3]) if len(sys.argv) > 3 else 1.0
    yaw = float(sys.argv[4]) if len(sys.argv) > 4 else 20
    pitch = float(sys.argv[5]) if len(sys.argv) > 5 else 25
    idx = int(sys.argv[6]) if len(sys.argv) > 6 else 0
    im = render(bodies[idx], dist, yaw, pitch)
    ImageDraw.Draw(im).text((8, 6), bodies[idx]['title'] + f"  at {dist:g} b", fill=(20, 20, 20))
    im.save(out)
    print(out)


if __name__ == '__main__':
    main()
