#!/usr/bin/env python3
"""R6 mockup sheets: old vs new Bloomed bodies, the mould pass, and the mid/far look.

  r6_sheet.py strain OLD.json NEW.json OUT.png      one strain, 3 stages x (old | new+mould | new back | mid | far)
  r6_sheet.py density NEW.json OUT.png              mould density: rows stage x biome, 6 seeds a row

Mid/far are an emulation of R3's derivation (core/bake): the full body's texels (mould included) are averaged into
2 px (mid) or 4 px (far) cells per facing; quad counts are after merging equal-coloured neighbours in a plane.
"""
import json
import os
import sys
from collections import defaultdict

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..'))
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'sea_preview'))
sys.path.insert(0, os.path.dirname(__file__))
import preview_shapes as P  # noqa: E402
import render as R  # noqa: E402
import mould as M  # noqa: E402

BG = (14, 34, 40)


def scene(body, with_mould):
    sc = P.Scene()
    R.build(body)(sc)
    md = None
    if with_mould:
        md = M.mould(body)
        M.draw(sc, body, md)
    return sc, md


def local_parts(body, md):
    """per bone: (bone m, local texel quads, local occupancy cubes) with the bone's own frame as identity"""
    eye = np.eye(4).flatten().tolist()
    out = []
    for bi, bone in enumerate(body['bones']):
        if not bone['cubes']:
            continue
        b2 = dict(body, bones=[dict(bn, m=eye if k == bi else bn['m'], cubes=bn['cubes'] if k == bi else [], quads=[])
                               for k, bn in enumerate(body['bones'])])
        sc = P.Scene()
        R.build(b2)(sc)
        if md:
            M.draw(sc, b2, dict(rects=[r for r in md['rects'] if r[0] == bi], tufts=[t for t in md['tufts'] if t[0] == bi]))
        st = bone['stretch']
        boxes = [(np.array(c['from']) * [1, st, 1], np.array(c['to']) * [1, st, 1]) for c in bone['cubes']]
        out.append((np.array(bone['m']).reshape(4, 4), sc.quads, boxes, bone['role'] == 'rooted' or bone['kind'] == 'GROWTH'))
    return out


def texel_buckets(quads, size, origin):
    acc = defaultdict(lambda: [np.zeros(3), 0.0])
    for pts, rgb, n in quads:
        n = np.asarray(n, float)
        ln = np.linalg.norm(n)
        if ln < 1e-9:
            continue
        n = n / ln
        ax = int(np.argmax(np.abs(n)))
        sg = 1 if n[ax] > 0 else -1
        ctr = np.mean(pts, axis=0) - n * 0.3
        key = tuple(np.floor((ctr - origin) / size).astype(int)) + (ax, sg)
        area = np.linalg.norm(np.cross(np.asarray(pts[1]) - pts[0], np.asarray(pts[3]) - pts[0]))
        acc[key][0] += np.asarray(rgb, float) * area
        acc[key][1] += area
    return acc


def occupancy(boxes, size):
    lo = np.floor(np.min([b[0] for b in boxes], 0) / size) * size
    hi = np.ceil(np.max([b[1] for b in boxes], 0) / size) * size
    dims = np.maximum(1, np.round((hi - lo)).astype(int))
    vox = np.zeros(dims, bool)
    for a, b in boxes:
        i0 = np.clip(np.round(a - lo).astype(int), 0, dims)
        i1 = np.clip(np.round(b - lo).astype(int), 0, dims)
        vox[i0[0]:i1[0], i0[1]:i1[1], i0[2]:i1[2]] = True
    n = (dims // size).astype(int)
    n = np.maximum(n, 1)
    occ = np.zeros(n, bool)
    for i in range(n[0]):
        for j in range(n[1]):
            for k in range(n[2]):
                c = vox[i * size:(i + 1) * size, j * size:(j + 1) * size, k * size:(k + 1) * size]
                occ[i, j, k] = c.size > 0 and c.mean() >= 0.5
    if not occ.any():  # thin pieces still keep one cell where they are thickest
        cnt = np.zeros(n)
        for i in range(n[0]):
            for j in range(n[1]):
                for k in range(n[2]):
                    cnt[i, j, k] = vox[i * size:(i + 1) * size, j * size:(j + 1) * size, k * size:(k + 1) * size].sum()
        occ[np.unravel_index(np.argmax(cnt), n)] = True
    return lo, occ


def face_quad(m, lo, hi, ax, sg):
    u, v = [i for i in range(3) if i != ax]
    q = []
    for du, dv in ((0, 0), (1, 0), (1, 1), (0, 1)):
        p = np.zeros(3)
        p[ax] = hi[ax] if sg > 0 else lo[ax]
        p[u] = hi[u] if du else lo[u]
        p[v] = hi[v] if dv else lo[v]
        q.append((m @ np.array([*p, 1.0]))[:3])
    nrm = np.zeros(3)
    nrm[ax] = sg
    return q, m[:3, :3] @ nrm


def colour(acc, keys, fallback):
    s, a = np.zeros(3), 0.0
    for k in keys:
        if k in acc:
            s += acc[k][0]
            a += acc[k][1]
    return tuple(int(x) for x in s / a) if a > 0 else fallback


def mid_far(body, md):
    """R3 emulation: per part 2 px cells (mid, merged by colour) and <=3 boxes of 4 px cells (far)"""
    mid, far = P.Scene(), P.Scene()
    mid_q, far_boxes = 0, 0
    for m, quads, boxes, growth in local_parts(body, md):
        allc = np.zeros(3)
        alla = 0.0
        for pts, rgb, n in quads:
            allc += np.asarray(rgb, float)
            alla += 1
        fb = tuple(int(x) for x in allc / max(1, alla))
        # mid
        lo, occ = occupancy(boxes, 2)
        acc = texel_buckets(quads, 2, lo)
        planes = defaultdict(dict)
        for (i, j, k) in zip(*np.nonzero(occ)):
            for ax in range(3):
                for sg in (-1, 1):
                    nb = [i, j, k]
                    nb[ax] += sg
                    if 0 <= nb[ax] < occ.shape[ax] and occ[tuple(nb)]:
                        continue
                    rgb = colour(acc, [(i, j, k, ax, sg)], None)
                    if rgb is None:  # surface texels may sit in the next cell in
                        rgb = colour(acc, [tuple(np.array([i, j, k]) + d) + (ax, sg) for d in np.eye(3, dtype=int)] +
                                     [tuple(np.array([i, j, k]) - d) + (ax, sg) for d in np.eye(3, dtype=int)], fb)
                    c0 = lo + np.array([i, j, k]) * 2
                    q, nrm = face_quad(m, c0, c0 + 2, ax, sg)
                    mid.add_quad(q, rgb, nrm)
                    u, v = [x for x in range(3) if x != ax]
                    c = (i, j, k)
                    planes[(ax, sg, c[ax])][(c[u], c[v])] = (rgb, len(mid.quads) - 1)
        mid_q += merged_count(planes, mid)
        # far
        lo, occ = occupancy(boxes, 4)
        acc = texel_buckets(quads, 4, lo)
        bx = greedy_boxes(occ)
        bx.sort(key=lambda b: -np.prod(np.array(b[1]) - b[0]))
        for a, b in bx[:1 if growth else 3]:
            far_boxes += 1
            for ax in range(3):
                for sg in (-1, 1):
                    keys = []
                    rng = [range(a[x], b[x]) for x in range(3)]
                    layer = (b[ax] - 1) if sg > 0 else a[ax]
                    rng[ax] = [layer]
                    for i in rng[0]:
                        for j in rng[1]:
                            for k in rng[2]:
                                keys += [(i, j, k, ax, sg)]
                                nb = [i, j, k]
                                nb[ax] -= sg
                                keys += [tuple(nb) + (ax, sg)]
                    q, nrm = face_quad(m, lo + np.array(a) * 4, lo + np.array(b) * 4, ax, sg)
                    far.add_quad(q, colour(acc, keys, fb), nrm)
    return mid, mid_q, far, far_boxes


def greedy_boxes(occ):
    occ = occ.copy()
    out = []
    while occ.any():
        i, j, k = [int(x) for x in np.argwhere(occ)[0]]
        b = [i + 1, j + 1, k + 1]
        for ax in range(3):
            while b[ax] < occ.shape[ax]:
                sl = [slice(i, b[0]), slice(j, b[1]), slice(k, b[2])]
                sl[ax] = slice(b[ax], b[ax] + 1)
                if occ[tuple(sl)].all():
                    b[ax] += 1
                else:
                    break
        occ[i:b[0], j:b[1], k:b[2]] = False
        out.append(((i, j, k), tuple(b)))
    return out


TOL = 34


def merged_count(planes, sc):
    """greedy merge of a plane's cells whose colours sit within TOL of the run's first; merged cells take the run's
    mean colour (as one baked face would)"""
    merged = 0
    for cellmap in planes.values():
        used = set()
        for (i, j) in sorted(cellmap):
            if (i, j) in used:
                continue
            col = np.array(cellmap[(i, j)][0], float)

            def ok(key):
                return key in cellmap and key not in used and np.abs(np.array(cellmap[key][0]) - col).max() <= TOL
            w = 1
            while ok((i + w, j)):
                w += 1
            h = 1
            while all(ok((i + x, j + h)) for x in range(w)):
                h += 1
            cells = [(i + x, j + y) for x in range(w) for y in range(h)]
            mean = tuple(int(c) for c in np.mean([cellmap[c][0] for c in cells], 0))
            for c in cells:
                used.add(c)
                qi = cellmap[c][1]
                pts, _, n = sc.quads[qi]
                sc.quads[qi] = (pts, mean, n)
            merged += 1
    return merged


def shot(sc, yaw, pitch, size, title, lines, fit_pts=None):
    pts = fit_pts if fit_pts is not None else np.array([p for q in sc.quads for p in q[0]])
    view = P.view_matrix(yaw, pitch)
    vp = np.array([(view @ P.TO_MODEL @ np.array([*p, 1.0]))[:2] for p in pts])
    lo, hi = vp.min(0), vp.max(0)
    s = min((size[0] - 30) / max(1e-6, hi[0] - lo[0]), (size[1] - 80) / max(1e-6, hi[1] - lo[1]))
    mid = (lo + hi) / 2
    img = P.render(sc, size, view @ P.TO_MODEL, s, (size[0] / 2 - mid[0] * s, size[1] / 2 + 4 - mid[1] * s))
    out = Image.new('RGBA', size, BG + (255,))
    out.alpha_composite(img)
    P.label(out, title)
    d = ImageDraw.Draw(out)
    for k, ln in enumerate(lines):
        d.text((8, size[1] - 16 * (len(lines) - k) - 4), ln, fill=(230, 220, 160))
    return out, pts


def strain_sheet(strain, old, new, out):
    size = (300, 380)
    rows = []
    for st in (1, 2, 3):
        o = [b for b in old if b['strain'] == strain and b['stage'] == st][0]
        n = [b for b in new if b['strain'] == strain and b['stage'] == st][0]
        so, _ = scene(o, False)
        sn, md = scene(n, True)
        full_v = n['vfull'] + md['verts']
        mid_sc, mid_q, far_sc, far_b = mid_far(n, md)
        name = '%s %s' % (('Turned', 'Rooted', 'Fruiting')[st - 1], strain.capitalize())
        p1, _ = shot(so, -35, 12, size, 'OLD ' + name, ['%d boxes  %d verts' % (o['boxes'], o['vfull'])])
        p2, pts = shot(sn, -35, 12, size, 'NEW ' + name + ' + mould',
                       ['%d boxes  %d verts' % (n['boxes'], n['vfull']),
                        'mould %d rects %d tufts +%d verts' % (len(md['rects']), len(md['tufts']), md['verts']),
                        'full total %d verts' % full_v])
        p3, _ = shot(sn, 150, 18, size, 'NEW, back', ['mould is heaviest on back,', 'shoulders, scalp, growth roots'])
        p4, _ = shot(mid_sc, -35, 12, size, 'NEW mid (2 px, emulated)', ['~%d quads = %d verts' % (mid_q, mid_q * 4), 'R3 budget 600'], pts)
        p5, _ = shot(far_sc, -35, 12, size, 'NEW far (4 px, emulated)', ['%d boxes (<=3 a part)' % far_b, 'R3 budget 160 verts'], pts)
        rows.append([p1, p2, p3, p4, p5])
    sheet = Image.new('RGBA', (size[0] * 5, size[1] * 3), (0, 0, 0, 255))
    for r, row in enumerate(rows):
        for c, p in enumerate(row):
            sheet.paste(p, (c * size[0], r * size[1]))
    sheet.convert('RGB').save(out)
    print(out)


def density_sheet(new, out):
    size = (220, 300)
    bodies = new  # in order: rows of 6
    cols = 6
    rows = (len(bodies) + cols - 1) // cols
    sheet = Image.new('RGBA', (size[0] * cols, size[1] * rows), (0, 0, 0, 255))
    for k, b in enumerate(bodies):
        sc, md = scene(b, True)
        yaw = 150 if (k % 2) else -35
        name = '%s %s %s' % (('Turned', 'Rooted', 'Fruiting')[b['stage'] - 1], b['strain'][:5], b['biome'][:4])
        p, _ = shot(sc, yaw, 15, size, name, ['%d rects %d tufts' % (len(md['rects']), len(md['tufts'])),
                                              '+%d verts' % md['verts']])
        sheet.paste(p, ((k % cols) * size[0], (k // cols) * size[1]))
    sheet.convert('RGB').save(out)
    print(out)


if __name__ == '__main__':
    if sys.argv[1] == 'density':
        density_sheet(json.load(open(sys.argv[2])), sys.argv[3])
    else:
        strain_sheet(sys.argv[1], json.load(open(sys.argv[2])), json.load(open(sys.argv[3])), sys.argv[4])
