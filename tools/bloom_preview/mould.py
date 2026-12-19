#!/usr/bin/env python3
"""R6 mockup: the Bloomed mould pass (prototype of core/infected/BloomMould, not built yet).

A seeded 3D field in body space, read per 4 px cell on every open skin/cloth face, quantised to the six block-film
levels (FilmPattern), greedy-merged into rects (4 px steps, <= 16 px a side so a rect's UVs stay inside one 16 px
tile), capped at 100 rects a body. Each rect is one quad lifted 0.15 px off its face, textured from a 16 px mould tile
(6 levels x 2 biomes, cut from the block film field). Thick cells on top/back faces raise a few 1-2 px tufts.
"""
import math

import numpy as np
from PIL import Image

FILM = 'src/main/resources/assets/relicforge/textures/block/bloom/film_field/%s_%d.png'
CELL = 4
MAX_SIDE = 16
MAX_RECTS = 100
MAX_TUFTS = 8
LIFT = 0.15
STAGE_BASE = {1: -0.06, 2: 0.10, 3: 0.27}
CUT = 0.50
STEP = 0.05
FLESH = ('bone', 'teeth', 'gum', 'muscle', 'pustule', 'membrane', 'dark', 'inf_eye_cloud', 'inf_metal', 'inf_white')


def fungal(mat):
    return mat.endswith(('_overgrown', '_ashen'))


def h32(*v):
    x = 0x9E3779B9
    for a in v:
        x = (x ^ (int(a) & 0xFFFFFFFF)) * 0x85EBCA6B & 0xFFFFFFFF
        x ^= x >> 13
        x = x * 0xC2B2AE35 & 0xFFFFFFFF
        x ^= x >> 16
    return x


def hf(*v):
    return h32(*v) / 4294967296.0


def noise3(p, seed):
    """value noise, 0..1, smooth"""
    i = np.floor(p).astype(int)
    f = p - i
    f = f * f * (3 - 2 * f)
    acc = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[0] if dx else 1 - f[0]) * (f[1] if dy else 1 - f[1]) * (f[2] if dz else 1 - f[2])
                acc += w * hf(i[0] + dx, i[1] + dy, i[2] + dz, seed)
    return acc


_TILES = {}


def tile(biome, level):
    """16 px mould tile for (biome, level): the 16x16 crop of the block film whose coverage is closest to the level's."""
    key = (biome, level)
    if key not in _TILES:
        a = np.array(Image.open(FILM % (biome, level)).convert('RGBA'))
        want = (a[..., 3] > 128).mean()
        best, bd = None, 9
        for y in range(0, 240, 16):
            for x in range(0, 240, 16):
                c = a[y:y + 16, x:x + 16]
                d = abs((c[..., 3] > 128).mean() - want)
                if d < bd:
                    best, bd = c, d
        _TILES[key] = best
    return _TILES[key]


def cube_inv(bone, c):
    m = np.array(bone['m']).reshape(4, 4) @ np.diag([1, bone['stretch'], 1, 1])
    return np.linalg.inv(m)


def inside_any(p, solids, skip):
    for k, (inv, lo, hi) in enumerate(solids):
        if k == skip:
            continue
        q = (inv @ np.array([*p, 1.0]))[:3]
        if np.all(q > lo - 1e-3) and np.all(q < hi + 1e-3):
            return True
    return False


FACES = {
    # face: (normal axis, sign, u axis, v axis)
    'north': (2, -1, 0, 1), 'south': (2, 1, 0, 1), 'west': (0, -1, 2, 1), 'east': (0, 1, 2, 1),
    'up': (1, 1, 0, 2), 'down': (1, -1, 0, 2),
}


def mould(body):
    """-> dict(rects=[(bone, cube, face, u0, v0, u1, v1, level)], tufts=[(bone, fr, to, rgb)], verts)"""
    seed = body['seed'] & 0xFFFFFFFFFFFF
    s32 = seed & 0xFFFFFFFF
    stage = body['stage']
    bones = body['bones']
    solids, owners = [], []
    roots = []
    for bi, bone in enumerate(bones):
        m = np.array(bone['m']).reshape(4, 4) @ np.diag([1, bone['stretch'], 1, 1])
        if growth(bone):
            pts = [(m @ np.array([*((np.array(c['from']) + np.array(c['to'])) / 2), 1.0]))[:3] for c in bone['cubes']
                   if fungal(c['mat'])]
            if pts:
                # the growth's root: its cube nearest the parent bone's surface ~ the lowest/innermost one
                roots.append(min(pts, key=lambda p: np.linalg.norm(p - m[:3, 3])))
        inv = np.linalg.inv(m)
        for ci, c in enumerate(bone['cubes']):
            solids.append((inv, np.array(c['from']), np.array(c['to'])))
            owners.append((bi, ci))
    cells = []  # per face: grid of levels
    for k, (bi, ci) in enumerate(owners):
        bone = bones[bi]
        c = bone['cubes'][ci]
        m = np.array(bone['m']).reshape(4, 4) @ np.diag([1, bone['stretch'], 1, 1])
        lo, hi = np.array(c['from']), np.array(c['to'])
        for face, (ax, sg, ua, va) in FACES.items():
            mat = c.get('faces', {}).get(face, c['mat'])
            if fungal(mat) or mat in FLESH:
                continue
            w, h = hi[ua] - lo[ua], hi[va] - lo[va]
            if w < 2 or h < 2:
                continue
            nl = np.zeros(3)
            nl[ax] = sg
            n = m[:3, :3] @ nl
            n = n / np.linalg.norm(n)
            cols, rows = math.ceil(w / CELL - 1e-6), math.ceil(h / CELL - 1e-6)
            grid = np.full((rows, cols), -1, int)
            for j in range(rows):
                for i in range(cols):
                    a0, a1 = lo[ua] + i * CELL, min(hi[ua], lo[ua] + (i + 1) * CELL)
                    b0, b1 = lo[va] + j * CELL, min(hi[va], lo[va] + (j + 1) * CELL)
                    if a1 - a0 < 2 or b1 - b0 < 2:
                        continue
                    q = np.zeros(3)
                    q[ax] = hi[ax] if sg > 0 else lo[ax]
                    q[ua], q[va] = (a0 + a1) / 2, (b0 + b1) / 2
                    p = (m @ np.array([*q, 1.0]))[:3]
                    if inside_any(p + n * 0.3, solids, k):
                        continue
                    v = noise3(p / 5.0 + (s32 % 97), s32) * 0.55 + hf(bi, ci, i, j, face.__hash__() & 0xFF, s32) * 0.15
                    v += STAGE_BASE[stage]
                    v += region(bone, n, p)
                    if roots:
                        d = min(np.linalg.norm(p - r) for r in roots)
                        v += 0.4 * max(0.0, 1 - d / 8.0)
                    if v >= CUT:
                        grid[j, i] = min(5, int((v - CUT) / STEP))
            cells.append((bi, ci, face, lo, hi, ua, va, grid))
    rects = []
    for bi, ci, face, lo, hi, ua, va, grid in cells:
        rows, cols = grid.shape
        used = np.zeros_like(grid, bool)
        for j in range(rows):
            for i in range(cols):
                if grid[j, i] < 0 or used[j, i]:
                    continue
                L = grid[j, i]
                w = 1
                while i + w < cols and w * CELL < MAX_SIDE and grid[j, i + w] == L and not used[j, i + w]:
                    w += 1
                hgt = 1
                while j + hgt < rows and hgt * CELL < MAX_SIDE and all(grid[j + hgt, i + x] == L and not used[j + hgt, i + x] for x in range(w)):
                    hgt += 1
                used[j:j + hgt, i:i + w] = True
                u0, v0 = lo[ua] + i * CELL, lo[va] + j * CELL
                u1, v1 = min(hi[ua], u0 + w * CELL), min(hi[va], v0 + hgt * CELL)
                rects.append((bi, ci, face, u0, v0, u1, v1, int(L)))
    if len(rects) > MAX_RECTS:
        rects.sort(key=lambda r: (r[7], (r[5] - r[3]) * (r[6] - r[4])), reverse=True)
        rects = rects[:MAX_RECTS]
    tufts = []
    for r in sorted(rects, key=lambda r: -r[7]):
        if len(tufts) >= MAX_TUFTS:
            break
        bi, ci, face, u0, v0, u1, v1, L = r
        if L < 3 or face in ('down', 'north'):
            continue
        hv = h32(bi, ci, int(u0), int(v0), s32)
        tufts.append((bi, ci, face, u0 + 1 + hv % max(1, int(u1 - u0) - 2), v0 + 1 + (hv >> 8) % max(1, int(v1 - v0) - 2),
                      1 + (hv >> 16) % 2, L))
    return dict(rects=rects, tufts=tufts, verts=len(rects) * 4 + len(tufts) * 20)


def growth(bone):
    """a fungal growth bone (wear rides rooted bones too, and takes mould like cloth)"""
    return any(fungal(c['mat']) for c in bone['cubes'])


def region(bone, n, p):
    kind, role = bone['kind'], bone['role']
    up, back, front = n[1] > 0.6, n[2] > 0.5, n[2] < -0.5
    if kind == 'HEAD':
        return 0.18 if up else (-0.35 if front else 0.0)
    if kind == 'TORSO':
        return 0.15 * up + 0.12 * back - 0.05 * front
    if kind == 'ARM':
        return 0.05 if role == 'upper' else -0.15
    if kind == 'LEG':
        return -0.08 if role == 'upper' else -0.2
    return 0.0


def draw(sc, body, md):
    """adds the mould quads (texel by texel, from the tile) and tufts to a preview Scene"""
    bones = body['bones']
    biome = body['biome']
    s32 = body['seed'] & 0xFFFFFFFF
    for bi, ci, face, u0, v0, u1, v1, L in md['rects']:
        bone = bones[bi]
        c = bone['cubes'][ci]
        m = np.array(bone['m']).reshape(4, 4) @ np.diag([1, bone['stretch'], 1, 1])
        ax, sg, ua, va = FACES[face]
        lo, hi = np.array(c['from']), np.array(c['to'])
        t = tile(biome, L)
        w, h = int(round(u1 - u0)), int(round(v1 - v0))
        hv = h32(bi, ci, int(u0), int(v0), s32)
        ox, oy = hv % (17 - w), (hv >> 8) % (17 - h)
        nl = np.zeros(3)
        nl[ax] = sg
        n = m[:3, :3] @ nl
        for j in range(h):
            for i in range(w):
                px = t[oy + j, ox + i]
                if px[3] < 128:
                    continue
                q0 = np.zeros(3)
                q0[ax] = (hi[ax] + LIFT) if sg > 0 else (lo[ax] - LIFT)
                corners = []
                for du, dv in ((0, 0), (1, 0), (1, 1), (0, 1)):
                    q = q0.copy()
                    q[ua], q[va] = u0 + i + du, v0 + j + dv
                    corners.append((m @ np.array([*q, 1.0]))[:3])
                sc.add_quad(corners, tuple(int(x) for x in px[:3]), n)
    for bi, ci, face, u, v, size, L in md['tufts']:
        bone = bones[bi]
        c = bone['cubes'][ci]
        m = np.array(bone['m']).reshape(4, 4) @ np.diag([1, bone['stretch'], 1, 1])
        ax, sg, ua, va = FACES[face]
        lo, hi = np.array(c['from']), np.array(c['to'])
        fr, to = np.zeros(3), np.zeros(3)
        fr[ua], to[ua] = u, u + size
        fr[va], to[va] = v, v + size
        base = hi[ax] if sg > 0 else lo[ax]
        fr[ax], to[ax] = (base, base + size) if sg > 0 else (base - size, base)
        t = tile(biome, 5)
        a = t[t[..., 3] > 128][:, :3]
        rgb = tuple(int(x * 0.8) for x in a.mean(0))
        import preview_shapes as P
        P.flat_box(sc, m, fr, to, rgb)
