#!/usr/bin/env python3
"""A wing's rooms as textured cut-aways (create-tier plan 03), drawn with tools/workshop_preview.py's model renderer:
real block models and textures, the two walls nearest the camera and the ceiling taken off, every socket shown open
(the Stacks open or wall them up as the wing grows). Anything hung under the ceiling is left out of the view from above;
`--up` adds a second view of each room from below with its floor taken off, for the ceilings. Run from the repo root:

    VANILLA=<folder holding assets/minecraft> python3 tools/wing_preview/textured.py <suite> <out.png>
        [--rooms a,b,c] [--px N] [--cols N] [--up]

(unzip assets/minecraft from /mnt/project-files/build-jars/client-extra.jar into the VANILLA folder first.)
"""
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..'))
import workshop_preview as wp  # noqa: E402
import gen_fly_loft_rooms as kit  # noqa: E402
import gen_wing_rooms as wings  # noqa: E402
import gen_wing_rooms2 as more  # noqa: E402

AIR = ('minecraft:air', ())
YAW = 225


def rooms(suite):
    out = []
    if suite == 'rigging':
        out += [make() for make in kit.ROOMS]
    for w, rs in wings.all_rooms() + more.all_rooms():
        if w.suite == suite:
            out += rs
    return out


def scene(r, up):
    Rv = wp.rot_mat('x', -30 if up else 30) @ wp.rot_mat('y', YAW)
    cam = Rv.T[:, 2]
    cutx = r.sx - 1 if cam[0] > 0 else 0
    cutz = r.sz - 1 if cam[2] > 0 else 0
    cells = dict(r.cells)
    for (x, y, z), (f, tag) in r.sockets.items():
        if f in ('up', 'down'):
            continue
        ax, az = (1, 0) if f in ('north', 'south') else (0, 1)
        for a in (-1, 0, 1):
            for h in range(3):
                cells[x + ax * a, y + h, z + az * a] = AIR
    sc = wp.Scene()
    for (x, y, z), s in sorted(cells.items()):
        if s[0] == 'minecraft:air' or x == cutx or z == cutz:
            continue
        if up and y == 0:
            continue
        if not up and y >= r.sy - 2 and 0 < x < r.sx - 1 and 0 < z < r.sz - 1 or not up and y == r.sy - 1:
            continue
        nb = [(x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)]
        if all(cells.get(p, AIR)[0] != 'minecraft:air' for p in nb) and 0 < x < r.sx - 1 and 0 < z < r.sz - 1 and 0 < y < r.sy - 2:
            continue   # buried
        try:
            sc.put((x, y, z), s[0], **dict(s[1]))
        except (FileNotFoundError, KeyError):
            pass       # a block with no model on disk draws nothing
    return sc


def picture(r, px, up):
    a = scene(r, False).render(None, px=px, yaw=YAW, label='%s  %dx%dx%d' % (r.name, r.sx, r.sy, r.sz))
    if not up:
        return a
    b = scene(r, True).render(None, px=px, yaw=YAW, pitch=-30, label='its ceiling, from below')
    im = Image.new('RGB', (a.width + b.width, max(a.height, b.height)), (28, 28, 33))
    im.paste(a, (0, 0))
    im.paste(b, (a.width, 0))
    return im


def main(suite, out, names=None, px=16, cols=4, up=False):
    rs = rooms(suite)
    if names:
        rs = [r for n in names for r in rs if r.name == n]
    pics = [picture(r, px, up) for r in rs]
    cw = max(p.width for p in pics)
    rows = (len(pics) + cols - 1) // cols
    rh = [max(p.height for p in pics[i * cols:(i + 1) * cols]) for i in range(rows)]
    sheet = Image.new('RGB', (cw * cols, sum(rh) + 28), (28, 28, 33))
    ImageDraw.Draw(sheet).text((8, 8), suite, fill=(235, 235, 240))
    y = 28
    for i in range(rows):
        for c in range(cols):
            k = i * cols + c
            if k < len(pics):
                sheet.paste(pics[k], (c * cw, y))
        y += rh[i]
    sheet.save(out)


if __name__ == '__main__':
    args = sys.argv[1:]
    opt = {}
    for k in ('--rooms', '--px', '--cols'):
        if k in args:
            i = args.index(k)
            opt[k] = args[i + 1]
            del args[i:i + 2]
    up = '--up' in args
    if up:
        args.remove('--up')
    main(args[0], args[1], opt['--rooms'].split(',') if '--rooms' in opt else None, int(opt.get('--px', 16)),
         int(opt.get('--cols', 4)), up)
