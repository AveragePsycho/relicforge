#!/usr/bin/env python3
"""A small z-buffered renderer for Minecraft block models, for the Archivist's blocks v2 previews
(tools/inside_preview/blocks_v2_sheets.py).

blocks_preview.py's iso painter draws axis-aligned boxes in painter's order; the v2 models have elements turned at
22.5/45 degrees (the battery's crystal, the quills, the leaf ramp), so this one rasterises every face of every element
with a depth buffer instead. It keeps blocks_preview's view (looking toward -x, -y... from (-x, +y, +z): the up, west and
south faces show), its shown() rule for a texture (base with its glow over it at the beat's swell, the Blight's
greyscale overlays tinted by the Hive's blue) and Minecraft's own conventions: element rotation with origin and rescale,
blockstate x/y turns, face uv and cullface, per-face directional shade, full-bright glow layers (shade false), cutout
and translucent passes, and a block-light flood from lit blocks so a won-back district visibly brightens.
"""
import json
import math
import os
import sys
from collections import deque

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, '..', '..'))
sys.path.insert(0, os.path.join(REPO, 'tools'))
import zfight  # noqa: E402

SRC_ASSETS = os.path.join(REPO, 'src', 'main', 'resources', 'assets')
ANNEX = (0x2E, 0x9B, 0xFF)
BG = (20, 18, 16)


class Assets:
    """Model and texture lookup over a list of asset roots (each holding <ns>/models, <ns>/textures), first wins."""

    def __init__(self, roots):
        self.roots = roots
        self._models, self._tex = {}, {}

    def _path(self, kind, ref, ext):
        ns, _, name = ref.partition(':') if ':' in ref else ('minecraft', '', ref)
        for r in self.roots:
            p = os.path.join(r, ns, kind, name + ext)
            if os.path.exists(p):
                return p
        raise FileNotFoundError('%s %s' % (kind, ref))

    def model(self, ref):
        """A model with its parents folded in: (elements, textures with every #ref resolved, flags)."""
        if ref in self._models:
            return self._models[ref]
        with open(self._path('models', ref, '.json')) as f:
            m = json.load(f)
        els, tex, flags = None, {}, {'render_type': m.get('render_type', '')}
        if 'parent' in m and not m['parent'].endswith('block/block') and m['parent'] != 'block/block':
            pe, pt, pf = self.model(m['parent'])
            els, tex = pe, dict(pt)
            flags.update({k: v for k, v in pf.items() if v})
            flags['render_type'] = m.get('render_type', pf.get('render_type', ''))
        tex.update(m.get('textures', {}))
        if 'elements' in m:
            els = m['elements']
        self._models[ref] = (els or [], tex, flags)
        return self._models[ref]

    def resolve(self, tex, key):
        seen = 0
        v = tex.get(key[1:] if key.startswith('#') else key, key)
        while v.startswith('#') and seen < 8:
            v = tex.get(v[1:], v)
            seen += 1
        return v

    def texture(self, ref):
        """A 16x16 texel array (H, W, 4) floats, as the preview shows it: the swell frame of an animated strip; a
        relicforge texture with a _glow layer beside it gets that layer laid over, the Blight's greyscale ones tinted."""
        if ref in self._tex:
            return self._tex[ref]
        if ':' not in ref:
            ref = 'minecraft:' + ref
        p = self._path('textures', ref, '.png')
        im = Image.open(p).convert('RGBA')
        w = im.width
        if im.height > w:
            fr = min(3, im.height // w - 1)
            im = im.crop((0, w * fr, w, w * (fr + 1)))
        a = np.asarray(im).astype(np.float32) / 255.0
        if ref.startswith('relicforge:block/blight_') and ref.endswith('_glow'):
            a = a.copy()
            a[..., :3] *= np.array(ANNEX, np.float32) / 255.0   # the Blight's overlays: greyscale, tinted by the Hive
        self._tex[ref] = a
        return a


# --- geometry -----------------------------------------------------------------------------------------------------

# face -> (fixed axis, at 'to'?, (s axis, s sign), (t axis, t sign)): Minecraft's uv directions per face
FACE_ST = {
    'up': (1, True, (0, 1), (2, 1)),
    'down': (1, False, (0, 1), (2, -1)),
    'north': (2, False, (0, -1), (1, -1)),
    'south': (2, True, (0, 1), (1, -1)),
    'west': (0, False, (2, 1), (1, -1)),
    'east': (0, True, (2, -1), (1, -1)),
}
NORMAL = {'up': (0, 1, 0), 'down': (0, -1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0),
          'east': (1, 0, 0)}


def face_frame(e, name):
    """(origin, s edge, t edge) of a face in element space, s/t running the way its texture's u/v run."""
    f, t = e['from'], e['to']
    ax, at_to, (sa, ss), (ta, ts) = FACE_ST[name]
    o = [0.0, 0.0, 0.0]
    o[ax] = t[ax] if at_to else f[ax]
    o[sa] = f[sa] if ss > 0 else t[sa]
    o[ta] = f[ta] if ts > 0 else t[ta]
    es = [0.0, 0.0, 0.0]
    es[sa] = (t[sa] - f[sa]) * ss
    et = [0.0, 0.0, 0.0]
    et[ta] = (t[ta] - f[ta]) * ts
    return o, es, et


def uv_of(e, name, d):
    if 'uv' in d:
        return d['uv']
    return zfight._default_uv(name, e['from'], e['to'])


def diffuse(n):
    """Forge's directional shade from a normal (up 1, down 0.5, north/south 0.8, east/west 0.6)."""
    x, y, z = n
    return min(1.0, x * x * 0.6 + y * y * ((3.0 + y) / 4.0) + z * z * 0.8)


ROT = {'x': 0, 'y': 1, 'z': 2}


def block_faces(assets, ref, rx=0, ry=0):
    """Every face of a model in block space (0..1), turned by its blockstate: list of dicts."""
    els, tex, flags = assets.model(ref)
    sx = zfight.state_rot(rx, ry)
    out = []
    render = flags.get('render_type', '')
    for e in els:
        exf = zfight._element_xf(e)
        r = e.get('rotation')
        em = zfight._rot(r['axis'], r['angle']) if r and r.get('angle') else zfight.IDENTITY
        bright = bool(e.get('forge_data')) or (e.get('shade') is False and 'glow' in json.dumps(e.get('faces', {})))
        for name, d in e.get('faces', {}).items():
            o, es, et = face_frame(e, name)
            pts = [o, [o[i] + es[i] for i in range(3)], [o[i] + et[i] for i in range(3)]]
            if exf:
                pts = [exf(p) for p in pts]
            n = zfight._mul(em, NORMAL[name])
            pts = [tuple(c + 8 for c in zfight._mul(sx, [p[0] - 8, p[1] - 8, p[2] - 8])) for p in pts]
            n = zfight._mul(sx, n)
            texref = assets.resolve(tex, d['texture'])
            cull = d.get('cullface')
            if cull:
                cn = zfight._mul(sx, NORMAL[cull])
                cull = tuple(int(round(c)) for c in cn)
            out.append({
                'p': [np.array(p, dtype=np.float64) / 16.0 for p in pts], 'n': np.array(n), 'uv': uv_of(e, name, d),
                'rot': d.get('rotation', 0), 'tex': texref, 'cull': cull,
                'shade': e.get('shade', True), 'bright': bright, 'glow': texref.endswith('_glow'),
                'render': render,
            })
    return out


def is_full(assets, ref):
    """Does the model fill its block with opaque faces (so it hides a neighbour's culled faces and stops light)?"""
    els, tex, flags = assets.model(ref)
    if flags.get('render_type', '').endswith('translucent'):
        return False
    for e in els:
        if e.get('rotation') and e['rotation'].get('angle'):
            continue
        if e['from'] == [0, 0, 0] and e['to'] == [16, 16, 16] and len(e.get('faces', {})) == 6:
            return True
    return False


# --- the scene ----------------------------------------------------------------------------------------------------

def blocks_at(v):
    return v if isinstance(v, (list, tuple)) else [v]


class Block:
    __slots__ = ('ref', 'rx', 'ry', 'light')

    def __init__(self, ref, rx=0, ry=0, light=0):
        self.ref, self.rx, self.ry, self.light = ref, rx, ry, light


def light_field(assets, scene, ambient):
    """Block light (0..15) in every cell round the scene, flooded out from lit blocks through the cells that aren't
    full blocks; at least the ambient level everywhere."""
    if not scene:
        return {}
    full = {c for c, bs in scene.items() if any(is_full(assets, b.ref) for b in blocks_at(bs))}
    lv = {}
    q = deque()
    for c, bs in scene.items():
        l = max(b.light for b in blocks_at(bs))
        if l > 0:
            lv[c] = l
            q.append(c)
    while q:
        c = q.popleft()
        l = lv[c] - 1
        if l <= 0:
            continue
        for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            nb = (c[0] + d[0], c[1] + d[1], c[2] + d[2])
            if nb in full:
                continue
            if lv.get(nb, 0) < l:
                lv[nb] = l
                q.append(nb)
    return lv


def lightmap(l, ambient):
    """Brightness and warmth of a face lit at block light l over an ambient floor (both 0..15)."""
    def curve(v):
        f = v / 15.0
        b = f / (4.0 - 3.0 * f)
        return 0.5 * b + 0.5 * (1 - (1 - b) ** 4)    # gamma half way, as a player's "brightness 50%"
    a = curve(ambient)
    bl = curve(l)
    k = max(a, bl)
    warm = max(0.0, bl - a)
    return k, warm


def view_basis(yaw=45.0, pitch=35.264):
    """Screen right, screen up and toward-the-camera unit vectors. yaw 45 / pitch 35.26 is blocks_preview's view:
    the camera off toward (-x, +y, +z)."""
    yw, pt = math.radians(yaw), math.radians(pitch)
    d = np.array([-math.sin(yw) * math.cos(pt), math.sin(pt), math.cos(yw) * math.cos(pt)])   # toward camera
    r = np.array([math.cos(yw), 0.0, math.sin(yw)])
    u = np.cross(d, r)
    u = -u if u[1] < 0 else u
    return r, u / np.linalg.norm(u), d


def render(assets, scene, scale=16, ss=2, ambient=9, yaw=45.0, pitch=35.264, margin=10, bg=BG, warm_tint=(1.0, 0.9, 0.72)):
    """scene: {(x, y, z): Block or [Block, ...]} (a multipart block is several). Returns an RGBA image cropped to what was drawn (plus margin)."""
    R, U, D = view_basis(yaw, pitch)
    S = scale * ss
    lv = light_field(assets, scene, ambient)
    full = {c: any(is_full(assets, b.ref) for b in blocks_at(bs)) for c, bs in scene.items()}
    faces = []
    for c, bs in scene.items():
        base = np.array(c, dtype=np.float64)
        for f in (f for b in blocks_at(bs) for f in block_faces(assets, b.ref, b.rx, b.ry)):
            if np.dot(f['n'], D) <= 1e-6:
                continue
            if f['cull'] is not None:
                nb = (c[0] + f['cull'][0], c[1] + f['cull'][1], c[2] + f['cull'][2])
                if full.get(nb) and not f['render'].endswith('translucent'):
                    continue
            p0, ps, pt = [base + p for p in f['p']]
            cen = p0 + (ps - p0) * 0.5 + (pt - p0) * 0.5
            cell = tuple(int(math.floor(v)) for v in cen + f['n'] * 0.02)
            f['l'] = 15 if f['bright'] else max(ambient, lv.get(cell, 0))
            f['P'] = (p0, ps, pt)
            faces.append(f)
    if not faces:
        return Image.new('RGBA', (1, 1), bg + (255,))
    allp = np.array([p for f in faces for p in (f['P'][0], f['P'][1], f['P'][2], f['P'][1] + f['P'][2] - f['P'][0])])
    sx = allp @ R * S
    sy = -(allp @ U) * S
    ox, oy = sx.min() - margin * ss, sy.min() - margin * ss
    W = int(math.ceil(sx.max() - ox + margin * ss))
    H = int(math.ceil(sy.max() - oy + margin * ss))
    col = np.zeros((H, W, 3), np.float32)
    col[:] = np.array(bg, np.float32) / 255.0
    zb = np.full((H, W), -1e9, np.float32)
    drawn = np.zeros((H, W), bool)

    def raster(f, blend):
        p0, ps, pt = f['P']
        q0 = np.array([p0 @ R * S - ox, -(p0 @ U) * S - oy])
        qs = np.array([ps @ R * S - ox, -(ps @ U) * S - oy]) - q0
        qt = np.array([pt @ R * S - ox, -(pt @ U) * S - oy]) - q0
        det = qs[0] * qt[1] - qs[1] * qt[0]
        if abs(det) < 1e-6:
            return
        corners = np.array([q0, q0 + qs, q0 + qt, q0 + qs + qt])
        x0, y0 = max(0, int(math.floor(corners[:, 0].min()))), max(0, int(math.floor(corners[:, 1].min())))
        x1, y1 = min(W, int(math.ceil(corners[:, 0].max())) + 1), min(H, int(math.ceil(corners[:, 1].max())) + 1)
        if x1 <= x0 or y1 <= y0:
            return
        gy, gx = np.mgrid[y0:y1, x0:x1].astype(np.float64)
        dx, dy = gx + 0.5 - q0[0], gy + 0.5 - q0[1]
        s = (dx * qt[1] - dy * qt[0]) / det
        t = (qs[0] * dy - qs[1] * dx) / det
        m = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
        if not m.any():
            return
        d0, dS, dT = p0 @ D, (ps - p0) @ D, (pt - p0) @ D
        depth = d0 + s * dS + t * dT
        tex = assets.texture(f['tex'])
        th, tw = tex.shape[0], tex.shape[1]
        uv = f['uv']
        rot = f['rot'] % 360
        ss_, tt_ = s, t
        if rot == 90:
            ss_, tt_ = t, 1 - s
        elif rot == 180:
            ss_, tt_ = 1 - s, 1 - t
        elif rot == 270:
            ss_, tt_ = 1 - t, s
        U_ = uv[0] + (uv[2] - uv[0]) * ss_
        V_ = uv[1] + (uv[3] - uv[1]) * tt_
        iu = np.clip(np.floor(U_ / 16.0 * tw).astype(int), 0, tw - 1)
        iv = np.clip(np.floor(V_ / 16.0 * th).astype(int), 0, th - 1)
        texel = tex[iv, iu]
        a = texel[..., 3]
        zs = zb[y0:y1, x0:x1]
        if f['glow'] or f['bright']:
            k = np.ones(3, np.float32)
        else:
            sh = diffuse(f['n']) if f['shade'] else 1.0
            br, warm = lightmap(f['l'], ambient)
            k = np.array([sh * br * (1 - warm + warm * w) for w in warm_tint], np.float32)
        rgb = texel[..., :3] * k
        if not blend:
            ok = m & (a >= 0.5) & (depth > zs)
            zs[ok] = depth[ok]
            col[y0:y1, x0:x1][ok] = rgb[ok]
            drawn[y0:y1, x0:x1] |= ok
        else:
            ok = m & (a > 0.01) & (depth >= zs - 0.004)
            if f['glow']:
                aa = np.clip(a, 0, 1)[..., None]
            else:
                aa = a[..., None]
            c = col[y0:y1, x0:x1]
            c[ok] = c[ok] * (1 - aa[ok]) + rgb[ok] * aa[ok]
            drawn[y0:y1, x0:x1] |= ok
            if not f['glow']:
                zs[ok & (a > 0.6)] = np.maximum(zs[ok & (a > 0.6)], depth[ok & (a > 0.6)])

    opaque = [f for f in faces if not (f['glow'] or f['render'].endswith('translucent'))]
    later = [f for f in faces if f['glow'] or f['render'].endswith('translucent')]
    for f in opaque:
        raster(f, False)
    later.sort(key=lambda f: (f['P'][0] + (f['P'][1] - f['P'][0]) * 0.5 + (f['P'][2] - f['P'][0]) * 0.5) @ D)
    for f in later:
        raster(f, True)
    out = (np.clip(col, 0, 1) * 255).astype(np.uint8)
    im = Image.fromarray(out, 'RGB').convert('RGBA')
    if ss > 1:
        im = im.resize((W // ss, H // ss), Image.BOX)
    return im
