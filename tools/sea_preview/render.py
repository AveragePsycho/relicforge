#!/usr/bin/env python3
"""Abyss step 3: draws the bodies tools/sea_preview/SeaDump.java dumped (real assembly, animation and kinematics) on a
sheet, each from the side and from below-ish. Run by tools/sea_preview/render.sh."""
import json
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
import preview_shapes as P  # noqa: E402
from preview_shapes import S  # noqa: E402


DYE_SLOTS = {k: i for i, k in enumerate(('top', 'top2', 'low', 'low2', 'shoe', 'hair', 'hat', 'acc'))}


def build(body):
    def b(sc):
        t = body['tint']
        tint = ((t >> 16) & 255, (t >> 8) & 255, t & 255)
        for i, bone in enumerate(body['bones']):
            m = np.array(bone['m']).reshape(4, 4) @ S(1, bone['stretch'], 1)
            for k, c in enumerate(bone['cubes']):
                dyes = body.get('dyes')
                slot = DYE_SLOTS.get(c['mat'][8:].split('_')[0]) if dyes and c['mat'].startswith('inf_dye_') else None
                if slot is not None:
                    # a Bloomed's dyed cloth (core.infected.BloomDress): drawn as its own material tinted by the slot
                    d = dyes[slot]
                    P.draw_cube(sc, m, dict(c, mat='skin', faces={}), 1.0, c['mat'], ((d >> 16) & 255, (d >> 8) & 255, d & 255), i * 977 + k * 131)
                    continue
                P.draw_cube(sc, m, c, 1.0, body['skin'], tint, i * 977 + k * 131)
            for q in bone.get('quads', []):
                carved_quad(sc, m, q, body, tint)
    return b


def carved_quad(sc, m, q, body, tint):
    """A carved wound quad (client.gore.FacsCarve): split into texels, each coloured from the atlas at its UV."""
    pos = np.array(q['pos']).reshape(4, 3)
    uv = np.array(q['uv']).reshape(4, 2)
    mat = q['mat']
    dyes = body.get('dyes')
    is_skin = mat == 'skin' or mat not in P.G.REGIONS
    col = tint if is_skin else None
    if not is_skin and dyes and mat.startswith('inf_dye_') and mat[8:].split('_')[0] in DYE_SLOTS:
        d = dyes[DYE_SLOTS[mat[8:].split('_')[0]]]
        col = ((d >> 16) & 255, (d >> 8) & 255, d & 255)
    p = [np.array(m @ np.array([*v, 1.0]))[:3] for v in pos]
    nu = max(1, int(round(np.linalg.norm(pos[1] - pos[0]))))
    nv = max(1, int(round(np.linalg.norm(pos[3] - pos[0]))))
    nl = np.zeros(3)
    nl[q['face'] // 2] = 1 if q['face'] % 2 else -1
    normal = np.array(m[:3, :3] @ nl)
    for j in range(nv):
        for i in range(nu):
            a0, a1, b0, b1 = i / nu, (i + 1) / nu, j / nv, (j + 1) / nv
            def at(s, t):
                return p[0] + (p[1] - p[0]) * s + (p[3] - p[0]) * t
            su, tv = (a0 + a1) / 2, (b0 + b1) / 2
            uu = uv[0] + (uv[1] - uv[0]) * su + (uv[3] - uv[0]) * tv
            px = P.ATLAS.getpixel((min(511, int(uu[0] * 512)), min(511, int(uu[1] * 512))))
            rgb = px[:3] if col is None else P.mul_rgb(px, col)
            rgb = tuple(int(c * q['shade']) for c in rgb)
            sc.add_quad([at(a0, b0), at(a1, b0), at(a1, b1), at(a0, b1)], rgb, normal)


def panel(body, yaw, pitch, size=(320, 340), bg=(14, 34, 40)):
    sc = P.Scene()
    build(body)(sc)
    pts = np.array([p for q in sc.quads for p in q[0]])
    view = P.view_matrix(yaw, pitch)
    vp = np.array([(view @ P.TO_MODEL @ np.array([*p, 1.0]))[:2] for p in pts])
    fit = vp
    close = float(os.environ.get("CLOSE", "0"))
    if close > 0:
        # close-up: framed on the top share of the figure (a head)
        ys = pts[:, 1]
        fit = vp[ys >= ys.min() + (1 - close) * (ys.max() - ys.min())]
    lo, hi = fit.min(0), fit.max(0)
    s = min((size[0] - 30) / max(1e-6, hi[0] - lo[0]), (size[1] - 60) / max(1e-6, hi[1] - lo[1]))
    mid = (lo + hi) / 2
    img = P.render(sc, size, view @ P.TO_MODEL, s, (size[0] / 2 - mid[0] * s, size[1] / 2 + 14 - mid[1] * s))
    out = Image.new('RGBA', size, bg + (255,))
    out.alpha_composite(img)
    P.label(out, body['title'])
    return out


def main():
    bodies = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    yaw = float(sys.argv[3]) if len(sys.argv) > 3 else -35
    pitch = float(sys.argv[4]) if len(sys.argv) > 4 else 12
    panels = [panel(b, yaw, pitch) for b in bodies]
    cols = min(4, len(panels))
    rows = (len(panels) + cols - 1) // cols
    w, h = panels[0].size
    sheet = Image.new('RGBA', (w * cols, h * rows), (0, 0, 0, 255))
    for i, p in enumerate(panels):
        sheet.paste(p, ((i % cols) * w, (i // cols) * h))
    sheet.convert('RGB').save(out)
    print(out)


if __name__ == '__main__':
    main()
