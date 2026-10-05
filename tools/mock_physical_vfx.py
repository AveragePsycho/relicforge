#!/usr/bin/env python3
"""Mockups for the physical relic VFX study (rf73 feasibility). Run from the repo root:
python3 tools/mock_physical_vfx.py [earth|ice|water|force|all] [out_dir]

A tiny software rasteriser (numpy): perspective camera, z-buffer, flat per-face shading. Blocks use
Minecraft's face shading, meshes use its two-light entity lighting (what a lit mesh gets in game), so
these show what a mesh-based effect can look like there: no cast shadows (Minecraft has none), contact
blobs instead. Writes one GIF per scene via ffmpeg.
"""
import math, os, subprocess, sys, shutil, tempfile
import numpy as np
from PIL import Image

W, H, SS = 480, 300, 2
RW, RH = W * SS, H * SS
rng = np.random.default_rng(7)

# --- textures ---------------------------------------------------------------------------------

def _noise(seed, base, var, size=16):
    r = np.random.default_rng(seed)
    t = np.array(base, float)[None, None, :] * (1 + var * (r.random((size, size, 1)) - 0.5) * 2)
    return np.clip(t, 0, 1)

def make_textures():
    T = {}
    T['grass_top'] = _noise(1, (0.36, 0.58, 0.22), 0.18)
    dirt = _noise(2, (0.47, 0.33, 0.22), 0.2)
    T['dirt'] = dirt
    side = dirt.copy()
    r = np.random.default_rng(3)
    for x in range(16):
        d = 3 + r.integers(0, 3)
        side[:d, x] = T['grass_top'][:d, x]
    T['grass_side'] = side
    st = _noise(4, (0.5, 0.5, 0.52), 0.14)
    for _ in range(9):
        x, y = r.integers(0, 15, 2)
        st[y:y + 2, x:x + 2] *= 0.8
    T['stone'] = st
    br = _noise(5, (0.55, 0.54, 0.55), 0.08)
    for y in (0, 8):
        br[y, :] *= 0.62
    for y0, x in ((0, 0), (0, 8), (8, 4), (8, 12)):
        br[y0:y0 + 8, x] *= 0.62
    T['bricks'] = br
    pl = _noise(6, (0.66, 0.52, 0.32), 0.1)
    for y in (0, 4, 8, 12):
        pl[y, :] *= 0.68
    T['planks'] = pl
    lg = _noise(8, (0.42, 0.33, 0.2), 0.1)
    for x in range(0, 16, 3):
        lg[:, x] *= 0.75
    T['log'] = lg
    cs = _noise(9, (0.45, 0.45, 0.46), 0.25)
    T['cobble'] = cs
    # soft puff (alpha in channel 3)
    yy, xx = np.mgrid[0:32, 0:32]
    d = np.hypot(xx - 15.5, yy - 15.5) / 15.5
    a = np.clip(1 - d, 0, 1) ** 1.6
    puff = np.ones((32, 32, 4)); puff[..., 3] = a * (0.75 + 0.25 * np.random.default_rng(10).random((32, 32)))
    T['puff'] = puff
    # crack decal
    cr = np.zeros((32, 32, 4)); cr[..., :3] = 0.12
    r = np.random.default_rng(11)
    for k in range(7):
        ang = k / 7 * math.tau + r.random() * 0.5
        x, y = 15.5, 15.5
        for s in range(18):
            ang += (r.random() - 0.5) * 0.7
            x += math.cos(ang); y += math.sin(ang)
            if 0 <= x < 32 and 0 <= y < 32:
                cr[int(y), int(x), 3] = 0.9
                if s < 10 and int(x) + 1 < 32: cr[int(y), int(x) + 1, 3] = 0.9
                if s < 5 and int(y) + 1 < 32: cr[int(y) + 1, int(x), 3] = 0.9
    dd = np.hypot(*(np.mgrid[0:32, 0:32] - 15.5)) / 15.5
    cr[..., 3] = np.maximum(cr[..., 3], np.clip(0.55 - dd, 0, 1) * 0.9)
    T['crack'] = cr
    return T

TEX = make_textures()

# --- lighting ---------------------------------------------------------------------------------

def norm(v):
    v = np.asarray(v, float); n = np.linalg.norm(v)
    return v / n if n > 1e-9 else v

L0, L1 = norm((0.2, 1, -0.7)), norm((-0.2, 1, 0.7))
KEY = norm((0.5, 0.9, -0.6))

def block_shade(n):
    a = np.argmax(np.abs(n))
    if a == 1: return 1.0 if n[1] > 0 else 0.5
    return 0.8 if a == 2 else 0.6

def entity_light(n):
    return min(1.0, 0.4 + 0.6 * (max(0, n @ L0) + max(0, n @ L1)))

# --- renderer ---------------------------------------------------------------------------------

class R:
    def __init__(self, eye, target, fov=55):
        self.eye = np.array(eye, float)
        f = norm(np.array(target, float) - self.eye)
        r = norm(np.cross((0, 1, 0), f))
        u = np.cross(f, r)
        self.f, self.r, self.u = f, r, u
        self.F = (RH / 2) / math.tan(math.radians(fov) / 2)
        yy = np.linspace(0, 1, RH)[:, None, None]
        top, bot = np.array((0.47, 0.65, 0.95)), np.array((0.75, 0.85, 0.98))
        self.col = (top * (1 - yy) + bot * yy) * np.ones((RH, RW, 3))
        self.z = np.full((RH, RW), np.inf)
        self.trans = []
        py, px = np.mgrid[0:RH, 0:RW]
        self.px, self.py = px + 0.5, py + 0.5

    def view(self, p):
        d = p - self.eye
        return np.stack([d @ self.r, d @ self.u, d @ self.f], -1)

    def tri(self, P, color, tex=None, uv=None, alpha=1.0, mode='opaque'):
        P = np.asarray(P, float)
        if mode != 'opaque':
            self.trans.append((float(np.mean(self.view(P)[:, 2])), P, color, tex, uv, alpha, mode))
            return
        self._raster(P, color, tex, uv, alpha, mode)

    def _raster(self, P, color, tex, uv, alpha, mode):
        V = self.view(P)
        if np.any(V[:, 2] < 0.1): return
        sx = RW / 2 + V[:, 0] / V[:, 2] * self.F
        sy = RH / 2 - V[:, 1] / V[:, 2] * self.F
        x0, x1 = max(0, int(sx.min())), min(RW - 1, int(sx.max()) + 1)
        y0, y1 = max(0, int(sy.min())), min(RH - 1, int(sy.max()) + 1)
        if x0 > x1 or y0 > y1: return
        area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0])
        if abs(area) < 1e-9: return
        X = self.px[y0:y1 + 1, x0:x1 + 1]; Y = self.py[y0:y1 + 1, x0:x1 + 1]
        w0 = ((sx[1] - X) * (sy[2] - Y) - (sx[2] - X) * (sy[1] - Y)) / area
        w1 = ((sx[2] - X) * (sy[0] - Y) - (sx[0] - X) * (sy[2] - Y)) / area
        w2 = 1 - w0 - w1
        m = (w0 >= -1e-6) & (w1 >= -1e-6) & (w2 >= -1e-6)
        if not m.any(): return
        iz = w0 / V[0, 2] + w1 / V[1, 2] + w2 / V[2, 2]
        z = 1 / np.where(iz > 0, iz, 1e-9)
        zb = self.z[y0:y1 + 1, x0:x1 + 1]
        m &= z < zb - (0 if mode == 'opaque' else 1e-4)
        if not m.any(): return
        c = np.broadcast_to(np.asarray(color, float), m.shape + (3,)).copy()
        a = np.full(m.shape, float(alpha))
        if tex is not None:
            t = TEX[tex] if isinstance(tex, str) else tex
            uvw = np.asarray(uv, float)
            u = (w0 * uvw[0, 0] / V[0, 2] + w1 * uvw[1, 0] / V[1, 2] + w2 * uvw[2, 0] / V[2, 2]) * z
            v = (w0 * uvw[0, 1] / V[0, 2] + w1 * uvw[1, 1] / V[1, 2] + w2 * uvw[2, 1] / V[2, 2]) * z
            th, tw = t.shape[:2]
            ti = np.clip((v * th).astype(int), 0, th - 1); tj = np.clip((u * tw).astype(int), 0, tw - 1)
            s = t[ti, tj]
            c = c * s[..., :3]
            if s.shape[-1] == 4:
                a = a * s[..., 3]
                m &= a > 0.02
        cb = self.col[y0:y1 + 1, x0:x1 + 1]
        if mode == 'opaque':
            cb[m] = c[m]; zb[m] = z[m]
        elif mode == 'add':
            cb[m] = np.minimum(1, cb[m] + c[m] * a[m, None])
        else:
            cb[m] = cb[m] * (1 - a[m, None]) + c[m] * a[m, None]

    def flush(self):
        for item in sorted(self.trans, key=lambda t: -t[0]):
            _, P, color, tex, uv, alpha, mode = item
            self._raster(P, color, tex, uv, alpha, mode)
        self.trans = []

    def quad(self, A, B, C, D, color, tex=None, alpha=1.0, mode='opaque', uv=((0, 0), (1, 0), (1, 1), (0, 1))):
        uv = np.asarray(uv, float)
        self.tri((A, B, C), color, tex, uv[[0, 1, 2]] if tex is not None else None, alpha, mode)
        self.tri((A, C, D), color, tex, uv[[0, 2, 3]] if tex is not None else None, alpha, mode)

    def billboard(self, c, size, color, tex='puff', alpha=1.0, mode='alpha', spin=0.0):
        cs, sn = math.cos(spin), math.sin(spin)
        rr = (self.r * cs + self.u * sn) * size; uu = (-self.r * sn + self.u * cs) * size
        c = np.asarray(c, float)
        self.quad(c - rr + uu, c + rr + uu, c + rr - uu, c - rr - uu, color, tex, alpha, mode)

    def image(self):
        img = Image.fromarray((np.clip(self.col, 0, 1) * 255).astype(np.uint8))
        return img.resize((W, H), Image.LANCZOS)

# --- geometry helpers ------------------------------------------------------------------------

CUBE_FACES = [  # (normal, corners in unit cube 0..1, ccw from outside, v up)
    ((0, 1, 0), [(0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)]),
    ((0, -1, 0), [(0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0)]),
    ((0, 0, -1), [(0, 1, 0), (1, 1, 0), (1, 0, 0), (0, 0, 0)]),
    ((0, 0, 1), [(1, 1, 1), (0, 1, 1), (0, 0, 1), (1, 0, 1)]),
    ((-1, 0, 0), [(0, 1, 1), (0, 1, 0), (0, 0, 0), (0, 0, 1)]),
    ((1, 0, 0), [(1, 1, 0), (1, 1, 1), (1, 0, 1), (1, 0, 0)]),
]

def block(r, pos, tex_top, tex_side, tex_bot=None, light=1.0, skip_bottom=True):
    p = np.asarray(pos, float)
    for n, cs in CUBE_FACES:
        if skip_bottom and n[1] < 0: continue
        tex = tex_top if n[1] > 0 else (tex_bot or tex_side) if n[1] < 0 else tex_side
        q = [p + np.array(c) for c in cs]
        r.quad(*q, np.full(3, block_shade(np.array(n)) * light), tex)

def rot(axis, ang):
    a = norm(axis); x, y, z = a; c, s = math.cos(ang), math.sin(ang); C = 1 - c
    return np.array([[c + x * x * C, x * y * C - z * s, x * z * C + y * s],
                     [y * x * C + z * s, c + y * y * C, y * z * C - x * s],
                     [z * x * C - y * s, z * y * C + x * s, c + z * z * C]])

def cube_mesh(r, center, size, M, tex, tint=(1, 1, 1), light=1.0):
    """A lit, rotated textured cube (a mesh drawn with entity lighting)."""
    c = np.asarray(center, float)
    for n, cs in CUBE_FACES:
        nn = M @ np.array(n, float)
        q = [c + M @ ((np.array(k, float) - 0.5) * size) for k in cs]
        r.quad(*q, np.asarray(tint) * entity_light(nn) * light, tex)

def block_mesh(r, center, M, tex_top, tex_side, light=1.0):
    """A whole block as a rotated mesh, block-shaded by its rotated normals (a heaved or thrown block)."""
    c = np.asarray(center, float)
    for n, cs in CUBE_FACES:
        if n[1] < 0: continue
        nn = M @ np.array(n, float)
        q = [c + M @ (np.array(k, float) - 0.5) for k in cs]
        r.quad(*q, np.full(3, (0.5 + 0.5 * max(0, nn[1]) + 0.3 * abs(nn[2])) * light).clip(0, 1),
               tex_top if n[1] > 0 else tex_side)

def disc(r, c, radius, color, alpha, y=0.012, seg=14, mode='alpha', wobble=None):
    c = np.asarray(c, float)
    pts = []
    for i in range(seg):
        a = i / seg * math.tau
        rr = radius * (1 + (wobble(a) if wobble else 0))
        pts.append(c + (rr * math.cos(a), y, rr * math.sin(a)))
    cc = c + (0, y, 0)
    for i in range(seg):
        r.tri((cc, pts[i], pts[(i + 1) % seg]), color, alpha=alpha, mode=mode)

def ground_decal(r, c, half, tex, color, alpha, y=0.015):
    c = np.asarray(c, float)
    r.quad(c + (-half, y, -half), c + (half, y, -half), c + (half, y, half), c + (-half, y, half),
           color, tex, alpha, 'alpha')

def shadow(r, c, size, height):
    a = 0.45 * max(0.0, 1 - height / 3.0)
    if a > 0.02: disc(r, (c[0], 0, c[2]), size * (0.7 + 0.15 * height), (0, 0, 0), a, y=0.01, seg=10)

def icosphere(sub):
    t = (1 + 5 ** 0.5) / 2
    v = [norm(p) for p in [(-1, t, 0), (1, t, 0), (-1, -t, 0), (1, -t, 0), (0, -1, t), (0, 1, t), (0, -1, -t), (0, 1, -t),
                           (t, 0, -1), (t, 0, 1), (-t, 0, -1), (-t, 0, 1)]]
    f = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4), (11, 10, 2), (10, 7, 6), (7, 1, 8),
         (3, 9, 4), (3, 4, 2), (3, 2, 6), (3, 6, 8), (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10), (8, 6, 7), (9, 8, 1)]
    for _ in range(sub):
        cache = {}; nf = []
        def mid(a, b):
            k = (min(a, b), max(a, b))
            if k not in cache:
                v.append(norm((v[a] + v[b]) / 2)); cache[k] = len(v) - 1
            return cache[k]
        for a, b, c in f:
            ab, bc, ca = mid(a, b), mid(b, c), mid(c, a)
            nf += [(a, ab, ca), (b, bc, ab), (c, ca, bc), (ab, bc, ca)]
        f = nf
    return np.array(v), f

ICO2 = icosphere(2)
ICO1 = icosphere(1)

def shiny(r, P, base, alpha, emissive=0.0, spec_pow=28, fres=0.6):
    """Flat-shaded glossy face: entity light, a specular glint from the key light, a fresnel rim."""
    P = np.asarray(P, float)
    n = norm(np.cross(P[1] - P[0], P[2] - P[0]))
    c = P.mean(0)
    v = norm(r.eye - c)
    if n @ v < 0: n = -n
    hv = norm(KEY + v)
    spec = max(0.0, n @ hv) ** spec_pow
    fr = (1 - abs(n @ v)) ** 3 * fres
    col = np.asarray(base) * (entity_light(n) * (1 - emissive) + emissive) + spec * 0.9 + fr
    r.tri(P, np.clip(col, 0, 1), alpha=min(1.0, alpha + spec * 0.4 + fr * 0.5), mode='alpha' if alpha < 1 else 'opaque')

# --- shared stage ------------------------------------------------------------------------------

def stage(r, heave=None, skip=(), tilt_of=None):
    """Grass ground, x -10..10, z -6..8, with a back wall of mixed blocks. heave(i,k) -> lift in blocks."""
    for i in range(-10, 10):
        for k in range(-6, 9):
            if (i, k) in skip: continue
            h = heave(i, k) if heave else 0.0
            if h > 0.03:
                r.quad((i, -1 + 0.002, k), (i + 1, -1 + 0.002, k), (i + 1, -1 + 0.002, k + 1), (i, -1 + 0.002, k + 1),
                       np.full(3, 0.22), 'dirt')
                tilt = tilt_of(i, k) if tilt_of else np.eye(3)
                block_mesh(r, (i + 0.5, -0.5 + h, k + 0.5), tilt, 'grass_top', 'grass_side')
            else:
                r.quad((i, 0, k), (i + 1, 0, k), (i + 1, 0, k + 1), (i, 0, k + 1), np.ones(3), 'grass_top')
    wall = {(-9, 1): 'bricks', (-8, 1): 'bricks', (-8, 2): 'bricks', (-4, 1): 'log', (-4, 2): 'log', (-4, 3): 'log',
            (-1, 1): 'cobble', (0, 1): 'cobble', (1, 1): 'cobble', (0, 2): 'cobble', (4, 1): 'planks', (5, 1): 'planks',
            (5, 2): 'planks', (8, 1): 'stone', (8, 2): 'stone', (9, 1): 'stone'}
    for (x, y), t in wall.items():
        top = 'grass_top' if False else t
        block(r, (x, y - 1, 7), top, t)

def save_gif(frames, path, fps=20):
    tmp = tempfile.mkdtemp()
    for i, im in enumerate(frames):
        im.save(f'{tmp}/f{i:03d}.png')
    pal = f'{tmp}/pal.png'
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-framerate', str(fps), '-i', f'{tmp}/f%03d.png',
                    '-vf', 'palettegen=stats_mode=full', pal], check=True)
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-framerate', str(fps), '-i', f'{tmp}/f%03d.png', '-i', pal,
                    '-lavfi', 'paletteuse=dither=sierra2_4a', '-loop', '0', path], check=True)
    shutil.rmtree(tmp)

CAM = ((0.3, 3.3, -5.6), (0.3, 0.55, 1.8))

# --- scene: earth ------------------------------------------------------------------------------

def scene_earth(out):
    """Earth impact: the turf heaves in a ring, real block chunks fly, tumble, bounce and settle,
    a crater of cracks stays. Chunks take the textures of the blocks that were hit."""
    c = np.array((0.5, 0, 1.0))
    n = 46
    chunks = []
    r0 = np.random.default_rng(21)
    for i in range(n):
        ang = r0.random() * math.tau; sp = 0.08 + r0.random() * 0.2
        size = 0.12 + r0.random() ** 2 * 0.32
        tex = ['dirt', 'stone', 'grass_side', 'dirt', 'cobble'][i % 5]
        chunks.append(dict(p=c + (math.cos(ang) * 0.4, 0.2, math.sin(ang) * 0.4),
                           v=np.array((math.cos(ang) * sp, 0.32 + r0.random() * 0.36, math.sin(ang) * sp)),
                           axis=norm(r0.normal(size=3)), w=0.25 + r0.random() * 0.4, M=rot(r0.normal(size=3), r0.random() * 6),
                           s=size, tex=tex, rest=False))
    puffs = [dict(p=c + (r0.normal() * 0.7, 0.2, r0.normal() * 0.7), v=np.array((r0.normal() * 0.05, 0.03 + r0.random() * 0.04, r0.normal() * 0.05)),
                  s=0.5 + r0.random() * 0.5, spin=r0.random() * 6) for _ in range(16)]
    frames = []
    for f in range(56):
        t = f - 3
        def wave(i, k):
            d = math.hypot(i + 0.5 - c[0], k + 0.5 - c[2])
            if t < 0 or d > 4.6 or d < 0.8: return 0, d
            ph = t - d * 1.4
            return (0 if not (0 < ph < 6) else (0.75 - d * 0.1) * math.sin(math.pi * ph / 6)), d
        def heave(i, k):
            return wave(i, k)[0]
        def tilt_of(i, k):
            h, d = wave(i, k)
            out = np.array((i + 0.5 - c[0], 0, k + 0.5 - c[2])) / max(d, 1e-3)
            axis = np.cross((0, 1, 0), out)
            jit = math.sin(i * 12.9898 + k * 78.233) * 0.5
            return rot(axis + (jit, 0, -jit), -h * (0.55 + 0.3 * jit))
        r = R(*CAM)
        stage(r, heave, tilt_of=tilt_of)
        if t >= 0:
            ground_decal(r, c, 1.6 + min(1, t / 4) * 0.4, 'crack', (1, 1, 1), min(1, t / 3) * 0.9)
            for ch in chunks:
                if not ch['rest']:
                    ch['v'][1] -= 0.06
                    ch['p'] = ch['p'] + ch['v']
                    ch['M'] = rot(ch['axis'], ch['w']) @ ch['M']
                    floor = ch['s'] * 0.4
                    if ch['p'][1] < floor:
                        ch['p'][1] = floor
                        if abs(ch['v'][1]) < 0.12:
                            ch['rest'] = True; ch['v'][:] = 0
                        else:
                            ch['v'][1] = -ch['v'][1] * 0.38; ch['v'][[0, 2]] *= 0.6; ch['w'] *= 0.55
                sink = max(0, f - 44) * 0.03
                pos = ch['p'] - (0, sink, 0)
                shadow(r, pos, ch['s'], pos[1])
                cube_mesh(r, pos, ch['s'], ch['M'], ch['tex'])
            for p in puffs:
                p['p'] = p['p'] + p['v']; p['v'] *= 0.93
                a = 0.55 * max(0, 1 - t / 40)
                r.billboard(p['p'], p['s'] * (1 + t / 25), np.array((0.62, 0.56, 0.48)) * 0.95, alpha=a, spin=p['spin'])
            if t < 3:
                r.billboard(c + (0, 0.5, 0), 1.6 - t * 0.4, (1.0, 0.85, 0.6), alpha=0.8, mode='add')
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/earth_rubble.gif')
    frames[9].save(f'{out}/earth_rubble_still.png')

# --- scene: ice --------------------------------------------------------------------------------

def prism(r, base, up, radius, height, color, alpha, emissive=0.15, sides=6, twist=0.0):
    up = norm(up)
    a = norm(np.cross(up, (0.3, 0.1, 1)))
    b = np.cross(up, a)
    ring0, ring1 = [], []
    for i in range(sides):
        q = i / sides * math.tau + twist
        o = (a * math.cos(q) + b * math.sin(q)) * radius
        ring0.append(base + o); ring1.append(base + o * 0.92 + up * height * 0.68)
    tip = base + up * height
    for i in range(sides):
        j = (i + 1) % sides
        shiny(r, (ring0[i], ring0[j], ring1[j]), color, alpha, emissive)
        shiny(r, (ring0[i], ring1[j], ring1[i]), color, alpha, emissive)
        shiny(r, (ring1[i], ring1[j], tip), np.minimum(1, np.asarray(color) * 1.1), alpha, emissive)

def tetra(r, c, s, M, color, alpha):
    v = [c + M @ (np.array(p) * s) for p in ((1, 1, 1), (-1, -1, 1), (-1, 1, -1), (1, -1, -1))]
    for a, b, d in ((0, 1, 2), (0, 3, 1), (0, 2, 3), (1, 3, 2)):
        shiny(r, (v[a], v[b], v[d]), color, alpha, 0.15)

def scene_ice(out):
    """Ice line: faceted crystal clusters punch up in sequence along the cast, glinting, hold, then shatter
    into shards that bounce and melt; a frost patch stays on the grass."""
    ice = np.array((0.62, 0.86, 1.0))
    r0 = np.random.default_rng(5)
    clusters = []
    for i in range(10):
        x = -5.2 + i * 1.05
        base = np.array((x, 0, 1.0 + r0.normal() * 0.25))
        spikes = []
        for k in range(3 + r0.integers(0, 3)):
            tilt = norm((r0.normal() * 0.35, 1, r0.normal() * 0.45))
            spikes.append(dict(o=np.array((r0.normal() * 0.18, 0, r0.normal() * 0.18)), up=tilt,
                               rad=0.1 + r0.random() * 0.1 + (0.06 if k == 0 else 0),
                               h=(0.9 + r0.random() * 0.9) * (1.5 if k == 0 else 1) * (0.6 + i * 0.07), tw=r0.random()))
        clusters.append(dict(base=base, spikes=spikes, start=2 + i * 1.6, shards=None))
    frames = []
    for f in range(64):
        r = R(*CAM)
        stage(r)
        for cl in clusters:
            t = f - cl['start']
            if t < 0: continue
            fa = min(0.75, t / 6)
            ground_decal(r, cl['base'], 0.75, 'puff', (0.92, 0.97, 1.0), fa)
            shatter_at = 40 + (cl['base'][0] + 5.2) * 0.9
            if f < shatter_at:
                g = min(1.0, t / 4.0)
                g = 1 + 2.7 * (g - 1) ** 3 + 1.7 * (g - 1) ** 2  # ease out back
                for s in cl['spikes']:
                    prism(r, cl['base'] + s['o'] - s['up'] * 0.15, s['up'], s['rad'] * max(0.2, g), s['h'] * g, ice, 0.78, twist=s['tw'])
                if t < 3:
                    r.billboard(cl['base'] + (0, 0.6, 0), 0.9, (0.7, 0.9, 1.0), alpha=0.6 * (1 - t / 3), mode='add')
            else:
                if cl['shards'] is None:
                    cl['shards'] = []
                    for s in cl['spikes']:
                        for q in range(7):
                            p = cl['base'] + s['o'] + s['up'] * s['h'] * r0.random() * 0.9
                            cl['shards'].append(dict(p=p, v=np.array((r0.normal() * 0.07, 0.08 + r0.random() * 0.14, r0.normal() * 0.07)),
                                                     M=rot(r0.normal(size=3), r0.random() * 6), axis=norm(r0.normal(size=3)),
                                                     s=0.05 + r0.random() * 0.07, born=f))
                for sh in cl['shards']:
                    sh['v'][1] -= 0.045; sh['p'] = sh['p'] + sh['v']; sh['M'] = rot(sh['axis'], 0.5) @ sh['M']
                    if sh['p'][1] < sh['s'] * 0.6:
                        sh['p'][1] = sh['s'] * 0.6; sh['v'][1] *= -0.3; sh['v'][[0, 2]] *= 0.6
                    life = 1 - (f - sh['born']) / 22
                    if life > 0:
                        shadow(r, sh['p'], sh['s'] * 1.4, sh['p'][1])
                        tetra(r, sh['p'], sh['s'] * life ** 0.5, sh['M'], ice, 0.85)
                if f - shatter_at < 3:
                    r.billboard(cl['base'] + (0, 0.7, 0), 1.0, (0.8, 0.95, 1.0), alpha=0.5, mode='add')
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/ice_crystals.gif')
    frames[34].save(f'{out}/ice_crystals_still.png')

# --- scene: water ------------------------------------------------------------------------------

def blob(r, c, radius, vel, t, color, alpha, sub=ICO2, seed=0):
    V, F = sub
    sp = np.linalg.norm(vel)
    d = norm(vel) if sp > 1e-6 else np.array((0, 1, 0))
    stretch = 1 + min(1.2, sp * 2.2)
    rs = np.random.default_rng(seed)
    k1, k2 = norm(rs.normal(size=3)), norm(rs.normal(size=3))
    P = []
    for v in V:
        w = 1 + 0.07 * math.sin(4 * (v @ k1) + t * 0.9) + 0.05 * math.sin(5 * (v @ k2) - t * 1.3)
        p = v * radius * w
        along = p @ d
        p = p + d * along * (stretch - 1) * (1 if along < 0 else 0.35)  # a tail behind, round at the front
        P.append(c + p)
    for a, b, e in F:
        shiny(r, (P[a], P[b], P[e]), color, alpha, 0.1, spec_pow=40, fres=0.7)

def scene_water(out):
    """Water bolt: a wobbling, stretching body of water with a dripping wake; it bursts into a crown of
    drops, spreads into a puddle on the grass and leaves the ground wet; drops land with ripples."""
    water = np.array((0.24, 0.5, 0.88))
    start, hit = np.array((-5.5, 2.4, 0.6)), np.array((1.5, 0.35, 1.2))
    T = 15
    drops, ripples = [], []
    r0 = np.random.default_rng(9)
    frames = []
    for f in range(60):
        r = R(*CAM)
        stage(r)
        if f >= T:
            tt = f - T
            wet = min(1, tt / 5) * 0.4 * (1 - max(0, tt - 35) / 30)
            disc(r, hit * (1, 0, 1), 1.9, (0.12, 0.2, 0.12), wet, y=0.008, seg=18, wobble=lambda a: 0.12 * math.sin(5 * a + 1))
            pr = 1.5 * (1 - math.exp(-tt / 4)) * max(0, 1 - max(0, tt - 18) / 26)
            if pr > 0.05:
                disc(r, hit * (1, 0, 1), pr, water * 1.1, 0.62, y=0.02, seg=20, wobble=lambda a: 0.1 * math.sin(6 * a + tt * 0.5))
        if f < T:
            s = f / T
            pos = start + (hit - start) * s + (0, 1.6 * 4 * s * (1 - s), 0)
            vel = (hit - start) / T + (0, 1.6 * 4 * (1 - 2 * s) / T, 0)
            shadow(r, pos, 0.55, pos[1])
            blob(r, pos, 0.42, vel, f, water, 0.78)
            if f % 2 == 0:
                drops.append(dict(p=pos - norm(vel) * 0.4 + r0.normal(size=3) * 0.08, v=vel * 0.25 + (0, -0.02, 0),
                                  s=0.05 + r0.random() * 0.05))
        elif f == T:
            for i in range(26):
                ang = i / 26 * math.tau + r0.random() * 0.2
                sp = 0.07 + r0.random() * 0.06
                drops.append(dict(p=hit + (math.cos(ang) * 0.3, 0.1, math.sin(ang) * 0.3),
                                  v=np.array((math.cos(ang) * sp, 0.18 + r0.random() * 0.16, math.sin(ang) * sp)),
                                  s=0.06 + r0.random() * 0.07))
        if T <= f < T + 4:
            g = (f - T) / 4
            # the crown: a ring of water rising and thinning at the rim
            seg = 18
            for i in range(seg):
                a0, a1 = i / seg * math.tau, (i + 1) / seg * math.tau
                rr0, rr1 = 0.45 + g * 0.7, 0.5 + g * 0.95
                hgt = 0.7 * math.sin(math.pi * g) + 0.1
                pts = [hit * (1, 0, 1) + (math.cos(a) * rr, y, math.sin(a) * rr)
                       for a, rr, y in ((a0, rr0, 0.03), (a1, rr0, 0.03), (a1, rr1, hgt), (a0, rr1, hgt))]
                shiny(r, (pts[0], pts[1], pts[2]), water, 0.6, 0.1, fres=0.8)
                shiny(r, (pts[0], pts[2], pts[3]), water, 0.6, 0.1, fres=0.8)
        alive = []
        for d in drops:
            d['v'][1] -= 0.04; d['p'] = d['p'] + d['v']
            if d['p'][1] < 0.03:
                ripples.append(dict(p=d['p'] * (1, 0, 1), born=f, s=d['s']))
                continue
            alive.append(d)
            vel = d['v']
            blob(r, d['p'], d['s'], vel, f, water, 0.85, ICO1, seed=1)
        drops = alive
        for rp in ripples:
            a = f - rp['born']
            if a < 10:
                rad = rp['s'] * 2 + a * 0.06
                seg = 12
                for i in range(seg):
                    a0, a1 = i / seg * math.tau, (i + 1) / seg * math.tau
                    pts = [rp['p'] + (math.cos(q) * rr, 0.03, math.sin(q) * rr) for q, rr in ((a0, rad), (a1, rad), (a1, rad + 0.05), (a0, rad + 0.05))]
                    r.quad(*pts, (0.85, 0.93, 1.0), alpha=0.3 * (1 - a / 10), mode='alpha')
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/water_bolt.gif')
    frames[17].save(f'{out}/water_bolt_still.png')

# --- scene: force (screen-space distortion) ----------------------------------------------------

def scene_force(out):
    """Force shockwave: a bubble of bent air expands from the impact (a post-process distortion that
    refracts what's behind it, Lodestone's PostProcessor), kicking a ring of dust and loose chunks."""
    c = np.array((0.5, 0.0, 1.5))
    r0 = np.random.default_rng(13)
    # the static scene is the same every frame; render once
    base = R(*CAM)
    stage(base)
    # a few props to show the bend against
    block(base, (-2, 0, 3), 'planks', 'planks'); block(base, (-2, 1, 3), 'planks', 'planks')
    block(base, (3, 0, 3.5), 'log', 'log'); block(base, (3, 1, 3.5), 'log', 'log'); block(base, (3, 2, 3.5), 'log', 'log')
    block(base, (-4, 0, 0), 'cobble', 'cobble')
    base.flush()
    scene = base.col.copy(); depth = base.z.copy()
    eye, F = base.eye, base.F
    px, py = base.px, base.py
    dirs = (base.f[None, None, :] + base.r[None, None, :] * ((px - RW / 2) / F)[..., None]
            + base.u[None, None, :] * (-(py - RH / 2) / F)[..., None])
    dirs /= np.linalg.norm(dirs, axis=-1, keepdims=True)
    # the projected centre, for the push direction
    vc = base.view(c + (0, 0.6, 0))
    cx, cy = RW / 2 + vc[0] / vc[2] * F, RH / 2 - vc[1] / vc[2] * F
    oc = eye - c
    bproj = dirs @ oc
    dmin = np.sqrt(np.maximum(0, (oc @ oc) - bproj ** 2))  # each ray's closest approach to the centre
    tclose = -bproj
    ddx, ddy = px - cx, py - cy
    dl = np.hypot(ddx, ddy) + 1e-6
    yy, xx = np.mgrid[0:RH, 0:RW]
    dust = [dict(a=r0.random() * math.tau, s=0.4 + r0.random() * 0.4, spin=r0.random() * 6) for _ in range(28)]
    frames = []
    for f in range(44):
        t = f - 4
        if t < 0:
            img = scene.copy()
        else:
            R_ = 0.4 + t * 0.32
            fade = max(0, 1 - t / 22)
            band = np.exp(-((dmin - R_) / 0.35) ** 2) * fade
            band *= (tclose < depth + R_)  # only where the bubble is in front of the surface
            push = band * 14 * SS
            sx = np.clip(xx - ddx / dl * push, 0, RW - 1).astype(int)
            sy = np.clip(yy - ddy / dl * push, 0, RH - 1).astype(int)
            img = scene[sy, sx].copy()
            img = np.minimum(1, img + band[..., None] * np.array((0.25, 0.28, 0.35)) * 0.6)
        r = R(*CAM)
        r.col = img; r.z = depth.copy()
        if t >= 0:
            Rg = 0.4 + t * 0.32
            for d in dust:
                p = c + (math.cos(d['a']) * Rg, 0.25 + 0.15 * math.sin(d['a'] * 3), math.sin(d['a']) * Rg)
                r.billboard(p, d['s'] * (1 + t / 20), (0.72, 0.68, 0.6), alpha=0.5 * max(0, 1 - t / 20), spin=d['spin'])
            if t < 3:
                r.billboard(c + (0, 0.6, 0), 1.2 + t * 0.6, (0.85, 0.9, 1.0), alpha=0.7 * (1 - t / 3), mode='add')
        r.flush()
        frames.append(r.image())
    save_gif(frames, f'{out}/force_shockwave.gif')
    frames[12].save(f'{out}/force_shockwave_still.png')

if __name__ == '__main__':
    which = sys.argv[1] if len(sys.argv) > 1 else 'all'
    out = sys.argv[2] if len(sys.argv) > 2 else 'tools/preview/physical_vfx'
    os.makedirs(out, exist_ok=True)
    scenes = dict(earth=scene_earth, ice=scene_ice, water=scene_water, force=scene_force)
    for k, fn in scenes.items():
        if which in (k, 'all'):
            fn(out); print('wrote', k)
