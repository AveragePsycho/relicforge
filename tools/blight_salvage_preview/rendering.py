#!/usr/bin/env python3
"""rf219: a creature taken apart over a Siphon (core Rendering + client RenderingRenderer's maths), in four moments:
lifted, opening, open, filing away. Salvaged skins from SalvageDump's layers; the project's Blight mock renderer.
Usage: rendering.py <layers dir> <out.png> <mock dir>"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

src, out, mock = sys.argv[1], sys.argv[2], sys.argv[3]
sys.path.insert(0, mock)
import blight_mock as M  # noqa: E402

TEAL = np.array([70, 255, 200])
# Rendering's numbers.
LIFTED, OPEN, FILE_FROM, FILE_TO, LEAVE = 40, 100, 110, 215, 14
SPREAD, SHARE = 7, 0.9


def smooth(x):
    x = max(0.0, min(1.0, x)); return x * x * (3 - 2 * x)


def leaves(k, n):
    span = FILE_TO - FILE_FROM - LEAVE
    return FILE_FROM + (span if n <= 1 else span * k / (n - 1))


def layers(name, st=5):
    rot = np.array(Image.open(os.path.join(src, f'{name}_{st}_rot.png')).convert('RGBA'))
    seams = np.array(Image.open(os.path.join(src, f'{name}_{st}_seams.png')).convert('RGBA'))[:, :, 3] > 128
    t = rot.copy(); t[seams, :3] = TEAL
    return t, seams


def centre(Mx, boxes):
    pts = []
    for b in boxes:
        x0, y0, z0, w, h, d = b[:6]
        for x in (x0, x0 + w):
            for y in (y0, y0 + h):
                for z in (z0, z0 + d):
                    pts.append((Mx @ np.array([x, y, z, 1.0]))[:3])
    pts = np.array(pts)
    return pts.min(0), pts.max(0)


def scene(parts, t, tex, emask, head='head', body='body'):
    bounds = {n: centre(Mx, bx) for n, (Mx, bx) in parts.items()}
    lo = np.min([b[0] for b in bounds.values()], 0); hi = np.max([b[1] for b in bounds.values()], 0)
    mid = (lo + hi) / 2
    info = {}
    for n, (lo_, hi_) in bounds.items():
        v = (lo_ + hi_) / 2 - mid
        dist = np.linalg.norm(v)
        d = v / dist if dist > 0.5 else (np.array([0, -1.0, 0]) if n == head else np.zeros(3))
        info[n] = (d, dist, (lo_ + hi_) / 2)
    order = sorted(parts, key=lambda n: (2 if n == body else 1 if n == head else 0, -info[n][1]))
    sc = M.Scene()
    lift = smooth(t / LIFTED) * 1.5 * 16
    op = smooth((t - LIFTED) / (OPEN - LIFTED))
    for k, n in enumerate(order):
        gone = smooth((t - leaves(k, len(order))) / LEAVE)
        if gone >= 1: continue
        d, dist, c = info[n]
        o = d * (SPREAD + SHARE * dist) * op + np.array([0, gone * 20 - lift, 0])
        s = 1 - gone
        Mx = M.T(*(o + c)) @ M.Sc(s) @ M.T(*(-c)) @ parts[n][0]
        for b in parts[n][1]:
            mirror = len(b) > 7 and b[7]
            sc.box(Mx, *b[:6], texture=tex, uv=b[6], emis_mask=emask, mirror=mirror)
        if op > 0.05:
            to = c + o
            sc.filament((to[0] * 0.3, lo[1] - 40 - lift, to[2] * 0.3), to, tuple(TEAL), width=0.3)
    return sc


def main():
    moments = [(30, 'Lifted on threads'), (70, 'Opening along its seams'), (105, 'An exploded diagram'),
               (165, 'Filed away: limbs, head, core')]
    cell = (400, 440)
    rows = [('cow', M.cow_parts, 6.5, (0, -6, 0)), ('zombie', M.zombie_parts, 6.0, (0, -8, 0))]
    sheet = Image.new('RGB', (cell[0] * len(moments), cell[1] * len(rows) + 50), (12, 11, 15))
    dr = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 17)
    except Exception:
        font = ImageFont.load_default()
    for i, (t, label) in enumerate(moments):
        dr.text((i * cell[0] + 14, 16), label, fill=(225, 220, 235), font=font)
        for r, (name, parts, scale, ctr) in enumerate(rows):
            tex, em = layers(name)
            sc = scene(parts(), t, tex, em)
            im = M.render(sc, cell, scale=scale, center=ctr, bg=M.background(cell, tuple(TEAL)))
            sheet.paste(im, (i * cell[0], 50 + r * cell[1]))
    sheet.save(out)
    print(out)


if __name__ == '__main__':
    main()
