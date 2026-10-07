#!/usr/bin/env python3
"""Mockups of the rf133 element marks: fire scorch and embers, lightning Lichtenberg burns, necrotic bone
spurs and ribcage, psychic rune tablets. The layouts come from the game's own core/visual classes
(ScorchShape, BoneShape, TabletShape) via tools/mock_marks/MarksDump.java, so the shapes are the real ones;
the rasteriser and the stage are tools/mock_physical_vfx.py's. Run tools/mock_element_marks.sh.

python3 tools/mock_element_marks.py marks.json [fire|lightning|necrotic|psychic|all] [out_dir]
"""
import json, math, os, sys
import numpy as np
from PIL import ImageDraw

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M
from mock_physical_vfx import R, stage, save_gif, norm, entity_light, rot, disc, cube_mesh

CAM = ((0.3, 2.9, -3.4), (0.3, 0.45, 1.8))

M.TEX = M.make_textures() if not hasattr(M, 'TEX') else M.TEX
C = np.array((0.3, 0.0, 1.8))
rng = np.random.default_rng(3)


def _tex(seed, base, var, size=16):
    r = np.random.default_rng(seed)
    t = np.array(base, float)[None, None, :] * (1 + var * (r.random((size, size, 1)) - 0.5) * 2)
    return np.clip(t, 0, 1)


bone = _tex(21, (0.9, 0.87, 0.77), 0.08)
for y in range(0, 16, 5):
    bone[y, :] *= 0.86
M.TEX['bone'] = bone
tiles = _tex(22, (0.3, 0.3, 0.33), 0.12)
for y in (0, 8):
    tiles[y, :] *= 0.55
for x in (0, 8):
    tiles[:, x] *= 0.55
M.TEX['deepslate_tiles'] = tiles


def label(img, text):
    d = ImageDraw.Draw(img)
    d.text((8, 6), text, fill=(255, 255, 255))
    return img


def flat_segment(r, a, b, width, color, alpha, mode, y):
    a = np.array((a[0], y, a[1])); b = np.array((b[0], y, b[1]))
    d = b - a
    n = np.linalg.norm(d)
    if n < 1e-6: return
    s = np.array((-d[2], 0, d[0])) / n * width / 2
    ext = d / n * width * 0.35
    r.quad(a - s - ext, b - s + ext, b + s + ext, a + s - ext, color, alpha=alpha, mode=mode)


def bolt(r, top, ground, seed, width, color, alpha):
    g = np.random.default_rng(seed)
    pts = [np.array(top, float)]
    for i in range(1, 12):
        t = i / 12
        p = np.array(top) * (1 - t) + np.array(ground) * t + np.array((g.normal() * 0.35, 0, g.normal() * 0.35)) * (1 - t)
        pts.append(p)
    pts.append(np.array(ground, float))
    for a, b in zip(pts, pts[1:]):
        d = b - a
        side = norm(np.cross(d, r.eye - (a + b) / 2)) * width
        r.quad(a - side, b - side, b + side, a + side, color, alpha=alpha, mode='add')


# --- fire ------------------------------------------------------------------------------------

def scene_fire(d, out):
    f0 = d['fire']
    cells, embers, presence = f0['cells'], f0['embers'], f0['presence']
    frames = []
    wisps = []
    for f in range(72):
        tick = f if f < 30 else 30 + (f - 30) * 6
        r = R(*CAM)
        stage(r)
        if tick < 4:
            p = C + (0.0, 0.4 + (4 - tick) * 0.9, -1.0 + tick * 0.25)
            r.billboard(p, 0.45, (1.0, 0.6, 0.2), alpha=0.9, mode='add')
        pr = presence[min(tick, len(presence) - 1)] if tick >= 4 else 0
        if pr > 0:
            for x, z, a in cells:
                if a < 0.02: continue
                p = C + (x, 0.014, z)
                h = 0.05
                r.quad(p + (-h, 0, -h), p + (h, 0, -h), p + (h, 0, h), p + (-h, 0, h),
                       (0.06, 0.045, 0.035), alpha=0.9 * a * pr, mode='alpha')
            et = tick - 4
            for e in embers:
                g = e['glow'][et] if et < len(e['glow']) else 0
                if g <= 0.01: continue
                p = C + (e['x'], 0.02, e['z'])
                disc(r, p - (0, 0.02, 0), e['s'], (1.0 * g, 0.42 * g, 0.08 * g), 1.0, y=0.02, seg=6, mode='add')
                r.billboard(p + (0, 0.05, 0), e['s'] * 3.2, (1.0, 0.45, 0.1), alpha=0.35 * g, mode='add')
                if rng.random() < 0.05 * g:
                    wisps.append(dict(p=p.copy(), born=tick))
        if 4 <= tick < 18:
            k = (tick - 4) / 14
            r.billboard(C + (0, 0.5 + k * 0.6, 0), 1.3 * (1 - k * 0.5), (1.0, 0.5, 0.15), alpha=0.8 * (1 - k), mode='add')
            for i in range(6):
                a = i / 6 * math.tau + 0.4
                p = C + (math.cos(a) * 0.5 * k * 2, 0.3 + k * 1.2, math.sin(a) * 0.5 * k * 2)
                r.billboard(p, 0.35, (1.0, 0.55, 0.15), alpha=0.7 * (1 - k), mode='add')
        for w in wisps:
            age = tick - w['born']
            if 0 <= age < 40:
                p = w['p'] + (math.sin(age * 0.2) * 0.08, age * 0.035, 0)
                r.billboard(p, 0.12 + age * 0.006, (0.35, 0.33, 0.32), alpha=0.35 * (1 - age / 40), mode='alpha')
        r.flush()
        img = r.image()
        if f >= 30: label(img, 'time x6')
        frames.append(img)
    save_gif(frames, f'{out}/fire_scorch.gif')
    frames[36].save(f'{out}/fire_scorch_still.png')


# --- lightning -------------------------------------------------------------------------------

def scene_lightning(d, out):
    L = d['lightning']
    burns, heat = L['burns'], L['heat']
    hi = np.array((0.6, 0.78, 1.0))
    frames = []
    for f in range(60):
        tick = f - 3
        r = R(*CAM)
        stage(r)
        if 0 <= tick < 5:
            bolt(r, C + (0.4, 9, 0.6), C + (0, 0.02, 0), 40 + tick // 2, 0.07, np.minimum(1, hi + 0.3), 1.0)
            bolt(r, C + (0.4, 9, 0.6), C + (0, 0.02, 0), 40 + tick // 2, 0.25, hi, 0.35)
            r.billboard(C + (0, 0.4, 0), 1.6, hi, alpha=0.8 * (1 - tick / 5), mode='add')
        if tick >= 0:
            h = heat[tick] if tick < len(heat) else 0
            for x0, z0, x1, z1, w, depth in burns:
                flat_segment(r, (C[0] + x0, C[2] + z0), (C[0] + x1, C[2] + z1), w * 1.2, (0.1, 0.07, 0.06), 0.7, 'alpha', 0.014)
                if h > 0.01:
                    hot = np.minimum(1, hi * (0.6 + 0.4 * h) + 0.6 * h * h)
                    flat_segment(r, (C[0] + x0, C[2] + z0), (C[0] + x1, C[2] + z1), w * 2.6, hot, 0.9 * h, 'add', 0.017)
            if tick < 20:
                disc(r, C, 0.45, (0.05, 0.04, 0.04), 0.7, y=0.013, seg=12)
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/lightning_burn.gif')
    frames[9].save(f'{out}/lightning_burn_still.png')


# --- necrotic --------------------------------------------------------------------------------

def spur_mesh(r, base, spur, risen):
    spine = [np.array(p[:3]) for p in spur['spine']]
    thick = [p[3] for p in spur['spine']]
    height = spine[-1][1]
    sunk = np.array((0, -(1 - risen) * (height + 0.15) - 0.08, 0))
    foot = base + (spur['o'][0], 0, spur['o'][1]) + sunk
    rings = []
    for k, p in enumerate(spine):
        t = spine[min(k + 1, len(spine) - 1)] - spine[max(k - 1, 0)]
        t = norm(t)
        a = norm(np.cross(t, (0.3, 0.1, 1))); b = np.cross(t, a)
        ring = []
        for i in range(6):
            q = i / 6 * math.tau + spur['tw']
            ring.append(foot + p + (a * math.cos(q) + b * math.sin(q)) * thick[k])
        rings.append(ring)
    n = len(rings)
    for k in range(n - 1):
        tint = np.array((0.55, 0.6, 0.45)) * (1 - k / (n - 1)) + np.array((1, 1, 0.97)) * (k / (n - 1))
        tint2 = np.array((0.55, 0.6, 0.45)) * (1 - (k + 1) / (n - 1)) + np.array((1, 1, 0.97)) * ((k + 1) / (n - 1))
        for i in range(6):
            j = (i + 1) % 6
            P = (rings[k][i], rings[k][j], rings[k + 1][j], rings[k + 1][i])
            nn = norm(np.cross(P[1] - P[0], P[3] - P[0]))
            c = (tint + tint2) / 2 * entity_light(nn if nn @ (r.eye - P[0]) > 0 else -nn)
            r.quad(*P, c, 'bone', uv=((0, k / n), (1, k / n), (1, (k + 1) / n), (0, (k + 1) / n)))


def scene_necrotic(d, out):
    N = d['necrotic']
    risen = N['risen']
    frames = []
    chunks = []
    groups = [(N['cluster'], 2), (N['ribs'], 9)]
    for f in range(76):
        r = R(*CAM)
        stage(r)
        for spurs, start in groups:
            t = f - start
            if t < 0: continue
            rv = risen[t] if t < len(risen) else 0
            for s in spurs:
                p = C + (s['o'][0], 0, s['o'][1])
                stain = min(1, t / 4) * (1 if t < len(risen) else max(0, 1 - (t - len(risen)) / 20))
                if stain > 0: disc(r, p, 0.32, (0.13, 0.15, 0.08), 0.5 * stain, y=0.012, seg=9)
                if rv > 0.01: spur_mesh(r, C, s, rv)
                if 0 < t < len(risen) and rv < 0.97 and t > 10 and rng.random() < 0.5:
                    h = s['spine'][-1][1] * rv
                    chunks.append(dict(p=p + (rng.normal() * 0.1, rng.random() * h, rng.normal() * 0.1),
                                       v=np.array((rng.normal() * 0.05, 0.08 + rng.random() * 0.06, rng.normal() * 0.05)),
                                       M=rot(rng.normal(size=3), rng.random() * 6), s=0.08 + rng.random() * 0.1, born=f))
            if t == 0:
                for i in range(8):
                    a = i / 8 * math.tau
                    chunks.append(dict(p=C + (math.cos(a) * 0.4, 0.1, math.sin(a) * 0.4),
                                       v=np.array((math.cos(a) * 0.08, 0.2 + rng.random() * 0.1, math.sin(a) * 0.08)),
                                       M=rot(rng.normal(size=3), rng.random() * 6), s=0.1 + rng.random() * 0.08, born=f, dirt=True))
            if t < 10 and spurs is N['cluster']:
                r.billboard(C + (0, 0.5 + t * 0.08, 0), 1.2, (0.35, 0.5, 0.25), alpha=0.5 * (1 - t / 10), mode='alpha')
        for c in chunks:
            age = f - c['born']
            if age < 0 or age > 40: continue
            c['v'][1] -= 0.04; c['p'] = c['p'] + c['v']
            if c['p'][1] < c['s'] / 2:
                c['p'][1] = c['s'] / 2; c['v'] *= np.array((0.5, -0.3, 0.5))
            cube_mesh(r, c['p'], c['s'], c['M'], 'dirt' if c.get('dirt') else 'bone')
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/necrotic_spurs.gif')
    frames[30].save(f'{out}/necrotic_spurs_still.png')


# --- psychic ---------------------------------------------------------------------------------

def tablet_mesh(r, centre, tab, ang, glow, purple):
    toward = norm(-np.array((math.cos(ang), 0, math.sin(ang))))
    fwd = rot((0, 1, 0), -tab['yaw']) @ toward
    side = norm(np.cross((0, 1, 0), fwd))
    up = rot(side, tab['tilt']) @ np.array((0, 1, 0.0))
    fwd = norm(np.cross(side, up))
    w, h, dd = tab['w'] / 2, tab['h'] / 2, tab['d'] / 2
    corners = {}
    for sx in (-1, 1):
        for sy in (-1, 1):
            for sz in (-1, 1):
                corners[(sx, sy, sz)] = centre + side * w * sx + up * h * sy + fwd * dd * sz
    faces = [((0, 0, 1), [(-1, -1, 1), (1, -1, 1), (1, 1, 1), (-1, 1, 1)]),
             ((0, 0, -1), [(1, -1, -1), (-1, -1, -1), (-1, 1, -1), (1, 1, -1)]),
             ((1, 0, 0), [(1, -1, 1), (1, -1, -1), (1, 1, -1), (1, 1, 1)]),
             ((-1, 0, 0), [(-1, -1, -1), (-1, -1, 1), (-1, 1, 1), (-1, 1, -1)]),
             ((0, 1, 0), [(-1, 1, 1), (1, 1, 1), (1, 1, -1), (-1, 1, -1)]),
             ((0, -1, 0), [(-1, -1, -1), (1, -1, -1), (1, -1, 1), (-1, -1, 1)])]
    for n, cs in faces:
        nn = side * n[0] + up * n[1] + fwd * n[2]
        r.quad(*[corners[c] for c in cs], np.full(3, entity_light(nn)), 'deepslate_tiles')
    # glyph on both faces
    for face in (1, -1):
        off = fwd * (dd + 0.006) * face
        pts = tab['glyph']
        for a, b in zip(pts, pts[1:]):
            if a is None or b is None: continue
            A = centre + off + side * a[0] * w * 0.75 * face + up * a[1] * h * 0.75
            B = centre + off + side * b[0] * w * 0.75 * face + up * b[1] * h * 0.75
            dvec = B - A
            s = norm(np.cross(dvec, fwd)) * 0.035
            r.quad(A - s, B - s, B + s, A + s, np.minimum(1, purple * glow + 0.15 * glow), alpha=1.0, mode='add')
            r.quad(A - s * 3, B - s * 3, B + s * 3, A + s * 3, purple, alpha=0.25 * glow, mode='add')


def scene_psychic(d, out):
    P = d['psychic']
    life = P['life']
    purple = np.array((0.78, 0.45, 1.0))
    frames = []
    chunks = []
    for f in range(74):
        t = f - 2
        r = R(*CAM)
        stage(r)
        for tab in P['tablets']:
            if t < 0: continue
            if t >= life:
                continue
            x, y, z, ang, glow = tab['pose'][t]
            centre = C + (x, y + 0.0, z)
            if y + tab['h'] / 2 > -0.05:
                tablet_mesh(r, centre, tab, ang, glow, purple)
            if t == life - 1:
                for i in range(7):
                    chunks.append(dict(p=centre + (rng.normal() * tab['w'] / 3, rng.normal() * tab['h'] / 3, 0),
                                       v=np.array((rng.normal() * 0.06, 0.06 + rng.random() * 0.08, rng.normal() * 0.06)),
                                       M=rot(rng.normal(size=3), rng.random() * 6), s=0.08 + rng.random() * 0.1, born=f))
                r.billboard(centre, 0.8, purple, alpha=0.7, mode='add')
            if t < 9 and not tab['ring']:
                r.billboard(C + (0, 0.5, 0), 1.0 + t * 0.15, purple, alpha=0.4 * (1 - t / 9), mode='add')
        for c in chunks:
            age = f - c['born']
            if age < 0 or age > 30: continue
            c['v'][1] -= 0.04; c['p'] = c['p'] + c['v']
            if c['p'][1] < c['s'] / 2:
                c['p'][1] = c['s'] / 2; c['v'] *= np.array((0.5, -0.3, 0.5))
            cube_mesh(r, c['p'], c['s'], c['M'], 'deepslate_tiles')
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/psychic_tablets.gif')
    frames[34].save(f'{out}/psychic_tablets_still.png')


if __name__ == '__main__':
    data = json.load(open(sys.argv[1]))
    which = sys.argv[2] if len(sys.argv) > 2 else 'all'
    out = sys.argv[3] if len(sys.argv) > 3 else 'tools/preview/element_marks'
    os.makedirs(out, exist_ok=True)
    for k, fn in dict(fire=scene_fire, lightning=scene_lightning, necrotic=scene_necrotic, psychic=scene_psychic).items():
        if which in (k, 'all'):
            fn(data, out); print('wrote', k)
