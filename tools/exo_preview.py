#!/usr/bin/env python3
"""Offline previews of the Exosuit worn on a player, from core.exo.ExoMesh's boxes. Run from the repo root:

  java -cp <test classes>:<jars> com.jams.relicforge.core.ExoPreviewDump > suits.json
  python3 tools/exo_preview.py suits.json OUT_DIR

Writes OUT_DIR/exo_suits.png (each suit front three-quarter and back three-quarter), OUT_DIR/exo_turn.gif (the full
rig turning, its drone bobbing) and OUT_DIR/exo_items.png (the module and schematic item models). Colours and face
shading follow client.exo.ExoDraw; the player is a plain Steve-coloured humanoid in the default pose, arms a touch out.
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

FRAME, DARK = 0x434A54, 0x16181C
PAINT = 0x5FC8FF  # a lightning relic's colour
# Humanoid parts: pivot (model pixels, y down) and the part's own box.
PARTS = {
    'HEAD': ((0, 0, 0), (-4, -8, -4, 4, 0, 4), (0xB4845E, 0x3B2A1E)),
    'BODY': ((0, 0, 0), (-4, 0, -2, 4, 12, 2), (0x2FA8B0, 0x2FA8B0)),
    'ARM_R': ((-5, 2, 0), (-3, -2, -2, 1, 10, 2), (0xB4845E, 0x3DBDC6)),
    'ARM_L': ((5, 2, 0), (-1, -2, -2, 3, 10, 2), (0xB4845E, 0x3DBDC6)),
    'LEG_R': ((-1.9, 12, 0), (-2, 0, -2, 2, 12, 2), (0x3A3A9E, 0x3A3A9E)),
    'LEG_L': ((1.9, 12, 0), (-2, 0, -2, 2, 12, 2), (0x3A3A9E, 0x3A3A9E)),
}
ARM_OUT = math.radians(6)


def rgb(c): return (c >> 16) & 255, (c >> 8) & 255, c & 255


def mix(a, b, t):
    a, b = rgb(a), rgb(b)
    return (int(a[0] + (b[0] - a[0]) * t) << 16) | (int(a[1] + (b[1] - a[1]) * t) << 8) | int(a[2] + (b[2] - a[2]) * t)


def colour(tone, module, modules):
    m = modules[module] if module >= 0 else PAINT
    return {'FRAME': FRAME, 'DARK': DARK, 'PAINT': PAINT, 'MODULE': mix(0x7C848F, m, 0.55), 'GLOW': m}[tone]


def roll(part):
    """The arms swing out a little (about z, at the shoulder) so the sides show."""
    return {'ARM_R': ARM_OUT, 'ARM_L': -ARM_OUT}.get(part, 0)


def world(part, p):
    (px, py, pz), _, _ = PARTS[part]
    a = roll(part)
    x, y, z = p
    x, y = x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)
    return x + px, y + py, z + pz


# Face shades as ExoDraw: top 1, bottom .55, front .85, back .7, sides .78. (normal in model space, y down)
FACES = [((0, -1, 0), 1.0), ((0, 1, 0), 0.55), ((0, 0, -1), 0.85), ((0, 0, 1), 0.7), ((-1, 0, 0), 0.78), ((1, 0, 0), 0.78)]


def face_quad(b, n):
    x0, y0, z0, x1, y1, z1 = b
    ax = [i for i in range(3) if n[i] != 0][0]
    lo, hi = (x0, y0, z0), (x1, y1, z1)
    fixed = hi[ax] if n[ax] > 0 else lo[ax]
    u, v = [i for i in range(3) if i != ax]
    pts = []
    for cu, cv in ((0, 0), (1, 0), (1, 1), (0, 1)):
        p = [0, 0, 0]
        p[ax] = fixed
        p[u] = lo[u] if cu == 0 else hi[u]
        p[v] = lo[v] if cv == 0 else hi[v]
        pts.append(tuple(p))
    return pts, u, v


def boxes_for(suit, modules, bob=0.0):
    out = []
    for part, (_, box, (top, rest)) in PARTS.items():
        out.append((part, box, None, rest, top))
    for part, x0, y0, z0, x1, y1, z1, tone, module in suit['boxes']:
        dy = bob if module == 5 else 0
        out.append((part, (x0, y0 + dy, z0, x1, y1 + dy, z1), tone, colour(tone, module, modules), None))
    return out


def faces(boxes, yaw, pitch):
    """Every visible face as (corners in view space, rgb), corners (x, y up, depth away from the viewer)."""
    cy, sy, cp, sp = math.cos(yaw), math.sin(yaw), math.cos(pitch), math.sin(pitch)

    def view(p):
        x, y, z = p
        y = -y  # y up
        x, z = x * cy - z * sy, x * sy + z * cy
        return x, y * cp + z * sp, z * cp - y * sp

    out = []
    for part, b, tone, col, top in boxes:
        a = roll(part)
        for n, shade in FACES:
            nx, ny = n[0] * math.cos(a) - n[1] * math.sin(a), n[0] * math.sin(a) + n[1] * math.cos(a)
            if view((nx, ny, n[2]))[2] >= -1e-6:
                continue
            pts, _, _ = face_quad(b, n)
            c = top if part == 'HEAD' and tone is None and n == (0, 0, -1) else col
            r, g, bl = rgb(c)
            k = 1 if tone == 'GLOW' else shade
            out.append(([view(world(part, p)) for p in pts], (int(r * k), int(g * k), int(bl * k))))
    return out


def render(boxes, yaw, pitch=math.radians(14), size=300, ss=3, bg=(30, 32, 38)):
    """A z-buffered render: each face rasterised with its plane's depth, nearest wins."""
    W = size * ss
    k = W / 40.0
    img = np.zeros((W, W, 3), np.uint8)
    img[:] = bg
    zbuf = np.full((W, W), np.inf)
    ys, xs = np.mgrid[0:W, 0:W]
    for q, col in faces(boxes, yaw, pitch):
        sx = [W / 2 + p[0] * k for p in q]
        sy = [W * 0.5 - (p[1] + 10) * k for p in q]
        x0, x1 = max(0, int(min(sx))), min(W, int(max(sx)) + 2)
        y0, y1 = max(0, int(min(sy))), min(W, int(max(sy)) + 2)
        if x1 <= x0 or y1 <= y0:
            continue
        mask = Image.new('L', (x1 - x0, y1 - y0), 0)
        ImageDraw.Draw(mask).polygon([(sx[i] - x0, sy[i] - y0) for i in range(4)], fill=255)
        m = np.asarray(mask) > 0
        # Depth from the plane through three corners: d = a*x + b*y + c (pick three corners that aren't in a line).
        A = np.array([[sx[i], sy[i], 1] for i in (0, 1, 2)])
        if abs(np.linalg.det(A)) < 1e-6:
            continue
        a, b, c = np.linalg.solve(A, [q[i][2] for i in (0, 1, 2)])
        d = a * xs[y0:y1, x0:x1] + b * ys[y0:y1, x0:x1] + c
        zb = zbuf[y0:y1, x0:x1]
        win = m & (d < zb - 1e-4)
        zb[win] = d[win]
        img[y0:y1, x0:x1][win] = col
    return Image.fromarray(img).convert('RGBA').resize((size, size), Image.LANCZOS)


def sheet(cells, cols, size, path):
    pad, lab = 6, 16
    rows = (len(cells) + cols - 1) // cols
    im = Image.new('RGBA', (cols * (size + pad) + pad, rows * (size + pad + lab) + pad), (20, 21, 25, 255))
    d = ImageDraw.Draw(im)
    for i, (label, img) in enumerate(cells):
        x, y = pad + (i % cols) * (size + pad), pad + (i // cols) * (size + pad + lab)
        im.alpha_composite(img, (x, y))
        d.text((x + 3, y + size + 2), label, fill=(220, 222, 228, 255))
    im.save(path)


def items(out):
    import preview_models as pm
    names = ['exo_module_' + m for m in ('plating', 'servos', 'shield', 'heat_sink', 'blade', 'drone', 'thrusters', 'beam', 'launcher')]
    names += ['exo_module', 'exo_schematic']
    cells = []
    for n in names:
        m = pm.resolve(pm.load(f'relicforge:item/{n}'))
        cells.append((n.replace('exo_module_', ''), pm.render(m, {}, m['display']['gui'], 160)))
    pm.sheet(cells, 4, 160, f'{out}/exo_items.png', cell_bg=(40, 42, 48, 255), page_bg=(24, 25, 29, 255), text=(220, 222, 228, 255))


if __name__ == '__main__':
    data = json.load(open(sys.argv[1]))
    out = sys.argv[2]
    os.makedirs(out, exist_ok=True)
    mods = data['modules']
    cells = []
    for s in data['suits']:
        b = boxes_for(s, mods)
        cells.append((s['name'], render(b, math.radians(-35))))
        cells.append(('  back', render(b, math.radians(145))))
    sheet(cells, 4, 300, f'{out}/exo_suits.png')
    rig = data['suits'][3]
    frames = []
    for i in range(36):
        t = i * 4
        bob = math.sin(t * 0.12) * 0.8
        frames.append(render(boxes_for(rig, mods, bob), math.radians(i * 10), size=320).convert('P', palette=Image.ADAPTIVE))
    frames[0].save(f'{out}/exo_turn.gif', save_all=True, append_images=frames[1:], duration=80, loop=0)
    items(out)
    print('ok')
