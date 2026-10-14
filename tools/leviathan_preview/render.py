#!/usr/bin/env python3
"""Abyss step 5: draws the Leviathans tools/leviathan_preview/LeviathanDump.java dumped (its real body, laid along a
swum path as the game lays it), the building lodged in it in its block textures. Run by tools/leviathan_preview/render.sh."""
import io
import json
import os
import sys
import zipfile

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
import preview_shapes as P  # noqa: E402
from preview_shapes import S  # noqa: E402

JAR = os.environ.get('CLIENT_JAR', '/mnt/project-files/build-jars/client-extra.jar')
_tex = {}


def texture(name):
    """A block texture (relicforge's from the repo, vanilla's from the client jar), or None."""
    if name in _tex:
        return _tex[name]
    ns, path = name.split(':', 1) if ':' in name else ('minecraft', name)
    img = None
    rel = f'assets/{ns}/textures/{path}.png'
    if os.path.exists('src/main/resources/' + rel):
        img = Image.open('src/main/resources/' + rel).convert('RGBA')
    elif os.path.exists(JAR):
        try:
            with zipfile.ZipFile(JAR) as z:
                img = Image.open(io.BytesIO(z.read(rel))).convert('RGBA')
        except KeyError:
            img = None
    if img is not None:
        img = img.crop((0, 0, img.width, img.width))  # an animated strip's first frame
    _tex[name] = img
    return img


def draw_cube(scene, m, cube, skin, tint, salt, light):
    (x0, y0, z0), (x1, y1, z1) = cube['from'], cube['to']
    dims = {'north': (x1 - x0, y1 - y0), 'south': (x1 - x0, y1 - y0), 'west': (z1 - z0, y1 - y0), 'east': (z1 - z0, y1 - y0),
            'up': (x1 - x0, z1 - z0), 'down': (x1 - x0, z1 - z0)}
    for fi, (face, corners) in enumerate(P.FACE_CORNERS.items()):
        tl, tr, bl = [np.array(m @ np.array([*p, 1.0]))[:3] for p in corners(x0, y0, z0, x1, y1, z1)]
        w, h = dims[face]
        tex = cube.get('tex', {}).get(face)
        glow = False
        grid = None
        if tex:
            glow = tex.endswith('*')
            img = texture(tex.rstrip('*').replace('block/', 'block/', 1))
            if img is not None:
                n = 8
                grid = [[img.getpixel((int((i + 0.5) * img.width / n), int((j + 0.5) * img.height / n))) for i in range(n)] for j in range(n)]
        if grid is None:
            mat = cube.get('faces', {}).get(face, cube['mat'])
            is_skin = mat == 'skin' or mat not in P.G.REGIONS
            region = skin if is_skin else mat
            grid = P.texel_grid(region, max(1, w / 2), max(1, h / 2), salt * 7 + fi)
            glow = mat == 'glow'
        else:
            is_skin = False
        rows, cols = len(grid), len(grid[0])
        du, dv = (tr - tl) / cols, (bl - tl) / rows
        normal = np.cross(bl - tl, tr - tl)
        k = 1.0 if glow else light
        for j in range(rows):
            for i in range(cols):
                c = grid[j][i]
                if c[3] < 128:
                    continue
                rgb = P.mul_rgb(c, tint) if is_skin else c[:3]
                rgb = tuple(min(255, int(v * k)) for v in rgb)
                p = tl + du * i + dv * j
                scene.add_quad([p, p + du, p + du + dv, p + dv], rgb, normal)


def panel(body, yaw, pitch, size, bg=(10, 26, 32)):
    sc = P.Scene()
    t = body['tint']
    tint = ((t >> 16) & 255, (t >> 8) & 255, t & 255)
    for i, bone in enumerate(body['bones']):
        m = np.array(bone['m']).reshape(4, 4) @ S(1, bone['stretch'], 1)
        for kk, c in enumerate(bone['cubes']):
            draw_cube(sc, m, c, body['skin'], tint, i * 977 + kk * 131, 0.85)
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
    pitch = float(sys.argv[4]) if len(sys.argv) > 4 else 20
    w = int(os.environ.get('W', 900))
    h = int(os.environ.get('H', 520))
    panels = [panel(b, yaw, pitch, (w, h)) for b in bodies]
    cols = min(2, len(panels))
    rows = (len(panels) + cols - 1) // cols
    sheet = Image.new('RGBA', (w * cols, h * rows), (0, 0, 0, 255))
    for i, p in enumerate(panels):
        sheet.paste(p, ((i % cols) * w, (i // cols) * h))
    sheet.convert('RGB').save(out)
    print(out)


if __name__ == '__main__':
    main()
