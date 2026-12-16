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
                slot = DYE_SLOTS.get(c['mat'][8:]) if dyes and c['mat'].startswith('inf_dye_') else None
                if slot is not None:
                    # a Bloomed's dyed cloth (core.infected.BloomDress): drawn as its own material tinted by the slot
                    d = dyes[slot]
                    P.draw_cube(sc, m, dict(c, mat='skin', faces={}), 1.0, c['mat'], ((d >> 16) & 255, (d >> 8) & 255, d & 255), i * 977 + k * 131)
                    continue
                P.draw_cube(sc, m, c, 1.0, body['skin'], tint, i * 977 + k * 131)
    return b


def panel(body, yaw, pitch, size=(320, 340), bg=(14, 34, 40)):
    sc = P.Scene()
    build(body)(sc)
    pts = np.array([p for q in sc.quads for p in q[0]])
    view = P.view_matrix(yaw, pitch)
    vp = np.array([(view @ P.TO_MODEL @ np.array([*p, 1.0]))[:2] for p in pts])
    lo, hi = vp.min(0), vp.max(0)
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
