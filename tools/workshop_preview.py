#!/usr/bin/env python3
"""Offline scene renders of block models (workshop look pass, 2026-11-07): place blocks by id and blockstate, get an
orthographic picture with a depth buffer, cutout textures, element and blockstate rotations, variants and multipart.

Faces are parallelograms on screen in an orthographic view, so each face is drawn in one go: every pixel in its box maps
back to (s, t) on the face by an affine inverse (numpy). Vanilla models and textures come from VANILLA (a folder holding
assets/minecraft, unzipped from /mnt/project-files/build-jars/client-extra.jar).

  from workshop_preview import Scene
  sc = Scene(); sc.put((0, 0, 0), 'relicforge:kiln_tank', facing='north', fill='3', lava='true'); sc.render('out.png')

Run alone for the kiln family sheet: python3 tools/workshop_preview.py out.png
"""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw

ROOT = 'src/main/resources/assets'
VANILLA = os.environ.get('VANILLA', '/tmp/claude-0/van')

_models, _tex, _states = {}, {}, {}


def _path(ref, kind, ext):
    ns, p = ref.split(':') if ':' in ref else ('minecraft', ref)
    base = f'{VANILLA}/assets' if ns == 'minecraft' else ROOT
    return f'{base}/{ns}/{kind}/{p}.{ext}'


def load_model(ref):
    if ':' not in ref:
        ref = 'minecraft:' + ref
    if ref in _models:
        return _models[ref]
    p = _path(ref, 'models', 'json')
    m = json.load(open(p)) if os.path.exists(p) else {}
    out = {'textures': {}, 'elements': None}
    if 'parent' in m:
        par = load_model(m['parent'])
        out['textures'].update(par['textures'])
        out['elements'] = par['elements']
    out['textures'].update(m.get('textures', {}))
    if 'elements' in m:
        out['elements'] = m['elements']
    _models[ref] = out
    return out


# Overworld sites (2026-11-15): biome tints for tinted faces (grass and leaves in a temperate forest), by texture.
TINT = {'minecraft:block/grass_block_top': (0.57, 0.74, 0.35), 'minecraft:block/grass_block_side_overlay': (0.57, 0.74, 0.35),
        'minecraft:block/grass': (0.57, 0.74, 0.35), 'minecraft:block/oak_leaves': (0.47, 0.67, 0.19),
        'minecraft:block/spruce_leaves': (0.38, 0.6, 0.38), 'minecraft:block/vine': (0.47, 0.67, 0.19)}


def texture(ref):
    if ref in _tex:
        return _tex[ref]
    p = _path(ref, 'textures', 'png')
    if os.path.exists(p):
        im = Image.open(p).convert('RGBA')
        w = im.width
        im = im.crop((0, 0, w, w))  # first frame of an animation
    else:
        im = Image.new('RGBA', (16, 16), (255, 0, 255, 255))
    a = np.asarray(im).astype(np.float32)
    _tex[ref] = a
    return a


def resolve_tex(textures, key):
    seen = 0
    while key.startswith('#') and seen < 10:
        key = textures.get(key[1:], '#missing')
        seen += 1
    return key


def rot_mat(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    if axis == 'x':
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if axis == 'y':
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


FACE_CORNERS = {  # corners (as from/to selectors) in uv order: top-left, top-right, bottom-left
    'north': ((1, 1, 0), (0, 1, 0), (1, 0, 0)), 'south': ((0, 1, 1), (1, 1, 1), (0, 0, 1)),
    'west': ((0, 1, 0), (0, 1, 1), (0, 0, 0)), 'east': ((1, 1, 1), (1, 1, 0), (1, 0, 1)),
    'up': ((0, 1, 0), (1, 1, 0), (0, 1, 1)), 'down': ((0, 0, 1), (1, 0, 1), (0, 0, 0)),
}
NORMALS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
SHADE = {'up': 1.0, 'down': 0.5, 'north': 0.8, 'south': 0.8, 'east': 0.6, 'west': 0.6}


def default_uv(face, f, t):
    return {'north': [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]], 'south': [f[0], 16 - t[1], t[0], 16 - f[1]],
            'west': [f[2], 16 - t[1], t[2], 16 - f[1]], 'east': [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]],
            'up': [f[0], f[2], t[0], t[2]], 'down': [f[0], 16 - t[2], t[0], 16 - f[2]]}[face]


def matches(when, props):
    if 'OR' in when:
        return any(matches(w, props) for w in when['OR'])
    if 'AND' in when:
        return all(matches(w, props) for w in when['AND'])
    return all(str(props.get(k, '')) in str(v).split('|') for k, v in when.items())


def state_models(block, props, pos=None):
    """[(model ref, x, y, uvlock)] for a block id and its properties, from its blockstate file. A random-variant list
    picks one by weight from a hash of {pos} (stable per position, like the game; the first one without a pos)."""
    p = _path(block, 'blockstates', 'json')
    bs = json.load(open(p))
    props = dict({'wall': 'seared'}, **props)   # kiln drains and ducts: seared brick unless a wall stone is named
    out = []
    if 'variants' in bs:
        best = None
        for key, v in bs['variants'].items():
            want = dict(kv.split('=') for kv in key.split(',') if kv)
            if all(str(props.get(k)) == val for k, val in want.items()):
                best = v
                break
        if best is None:
            best = next(iter(bs['variants'].values()))
        if isinstance(best, list):
            best = pick(best, pos)
        out.append((best['model'], best.get('x', 0), best.get('y', 0)))
    else:
        for part in bs['multipart']:
            if 'when' not in part or matches(part['when'], props):
                a = part['apply']
                if isinstance(a, list):
                    a = a[0]
                out.append((a['model'], a.get('x', 0), a.get('y', 0)))
    return out


def pick(choices, pos):
    if pos is None:
        return choices[0]
    h = (int(pos[0]) * 73856093) ^ (int(pos[1]) * 19349663) ^ (int(pos[2]) * 83492791)
    h = (h * 2654435761) & 0xFFFFFFFF
    total = sum(c.get('weight', 1) for c in choices)
    r = h % total
    for c in choices:
        r -= c.get('weight', 1)
        if r < 0:
            return c
    return choices[-1]


def _whole(ref):
    """block/<x>__whole for a living block's model (plan 01), else the model itself."""
    ns, p = ref.split(':') if ':' in ref else ('minecraft', ref)
    return f'{ns}:{p}__whole' if ns == 'relicforge' and os.path.exists(_path(f'{ns}:{p}__whole', 'models', 'json')) else ref


def _moved(q, move):
    """A model point (pixels) moved as a living part: scaled and turned about its pivot, then offset."""
    axis, deg, pivot, offset, scale = (list(move) + [None] * 5)[:5]
    pv = np.array(pivot if pivot is not None else (8, 8, 8), float)
    q = q - pv
    if scale is not None:
        q = q * np.array(scale, float)
    if axis and deg:
        q = rot_mat(axis, deg) @ q
    q = q + pv
    if offset is not None:
        q = q + np.array(offset, float)
    return q


class Scene:
    def __init__(self):
        self.blocks = []  # (pos, [(model, x, y)])
        self.extra = []

    def put(self, pos, block, whole=True, **props):
        """A block by id and properties. A living block (plan 01) draws as block/<model>__whole, its moving parts at rest,
        as items and the guide show it; whole=False draws only the static model (put_model adds the moving parts)."""
        if ':' not in block:
            block = 'minecraft:' + block
        models = state_models(block, props, pos)
        if whole:
            models = [(_whole(m), x, y) for m, x, y in models]
        self.blocks.append((pos, models))
        return self

    def put_model(self, pos, model, x=0, y=0, move=None):
        """A model at a block position, turned by blockstate x/y. move = (axis, degrees, pivot, offset, scale): the moving
        part's pose in model pixels before the blockstate turn (core.living rules), as client.living.LivingRenderer does it."""
        self.blocks.append((pos, [(model, x, y, move)]))
        return self

    def point(self, at, rgb, r=1.5):
        """A dot in world space (a spark, a drop), r in screen pixels, drawn after the blocks against the depth buffer."""
        self.extra.append((np.array(at, float), rgb, r))
        return self

    def faces(self):
        """World-space faces: (p0 top-left, p1 top-right, p2 bottom-left, normal, texture array, uv, shade, lit)."""
        out = []
        for pos, models in self.blocks:
            for spec in models:
                ref, bx, by = spec[:3]
                move = spec[3] if len(spec) > 3 else None
                m = load_model(ref)
                if not m['elements']:
                    continue
                R = rot_mat('y', -by) @ rot_mat('x', -bx)
                for el in m['elements']:
                    f, t = np.array(el['from'], float), np.array(el['to'], float)
                    er = el.get('rotation')
                    ER, eo = None, None
                    if er:
                        ER = rot_mat(er['axis'], er['angle'])
                        eo = np.array(er['origin'], float)
                    for face, spec in el['faces'].items():
                        tex = resolve_tex(m['textures'], spec['texture'])
                        if tex.startswith('#'):
                            continue
                        tint = TINT.get(tex if ':' in tex else 'minecraft:' + tex) if 'tintindex' in spec else None
                        sel = FACE_CORNERS[face]
                        pts = []
                        for s in sel:
                            q = np.array([t[i] if s[i] else f[i] for i in range(3)])
                            if ER is not None:
                                q = ER @ (q - eo) + eo
                            if move is not None:
                                q = _moved(q, move)
                            q = R @ (q - 8) + 8
                            pts.append(q / 16.0 + np.array(pos, float))
                        n = np.array(NORMALS[face], float)
                        if ER is not None:
                            n = ER @ n
                        if move is not None and move[0] and move[1]:
                            n = rot_mat(move[0], move[1]) @ n
                        n = R @ n
                        uv = spec.get('uv') or default_uv(face, f, t)
                        rot = spec.get('rotation', 0)
                        # world shade by the turned normal
                        sh = 0.5 * max(0, -n[1]) + 1.0 * max(0, n[1]) + 0.8 * abs(n[2]) + 0.6 * abs(n[0])
                        sh = sh / max(1e-6, abs(n[0]) + abs(n[1]) + abs(n[2]))
                        lit = el.get('shade', True) is False
                        img = texture(tex)
                        if tint is not None:
                            img = img * np.array([tint[0], tint[1], tint[2], 1.0], np.float32)
                        out.append((pts, n, img, uv, rot, 1.0 if lit else sh, lit))
        return out

    def render(self, path=None, yaw=225, pitch=30, px=96, size=None, bg=(28, 28, 33), ss=2, label=None, centre=None):
        """centre: the world point at the middle of the picture (fixed, for animation frames); else the scene's middle."""
        Rv = rot_mat('x', pitch) @ rot_mat('y', yaw)
        view = Rv.T[:, 2] * -1  # direction the camera looks
        faces = self.faces()
        # bounds
        allp = np.array([p for fc in faces for p in fc[0]]) if faces else np.zeros((1, 3))
        cen = np.array(centre, float) if centre is not None else (allp.min(0) + allp.max(0)) / 2
        sp = (Rv @ (allp - cen).T).T
        k = px * ss
        if size is None:
            w = int((sp[:, 0].max() - sp[:, 0].min()) * k + 40 * ss)
            h = int((sp[:, 1].max() - sp[:, 1].min()) * k + 40 * ss)
        else:
            w, h = size[0] * ss, size[1] * ss
        img = np.zeros((h, w, 3), np.float32)
        img[:] = bg
        zb = np.full((h, w), -1e9, np.float32)
        light = np.array([0.35, 0.85, 0.4])
        for pts, n, tex, uv, rot, sh, lit in faces:
            P = [(Rv @ (p - cen)) for p in pts]
            nv = Rv @ n
            if nv[2] <= 1e-6:
                continue  # facing away (camera looks down -z in view space)
            o = np.array([P[0][0] * k + w / 2, -P[0][1] * k + h / 2])
            ex = np.array([P[1][0] - P[0][0], -(P[1][1] - P[0][1])]) * k
            ey = np.array([P[2][0] - P[0][0], -(P[2][1] - P[0][1])]) * k
            corners = np.array([o, o + ex, o + ey, o + ex + ey])
            x0, y0 = np.floor(corners.min(0)).astype(int)
            x1, y1 = np.ceil(corners.max(0)).astype(int)
            x0, y0, x1, y1 = max(x0, 0), max(y0, 0), min(x1, w), min(y1, h)
            if x1 <= x0 or y1 <= y0:
                continue
            M = np.array([[ex[0], ey[0]], [ex[1], ey[1]]])
            if abs(np.linalg.det(M)) < 1e-9:
                continue
            Mi = np.linalg.inv(M)
            ys, xs = np.mgrid[y0:y1, x0:x1]
            dx, dy = xs + 0.5 - o[0], ys + 0.5 - o[1]
            s = Mi[0, 0] * dx + Mi[0, 1] * dy
            t = Mi[1, 0] * dx + Mi[1, 1] * dy
            inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
            if not inside.any():
                continue
            z = P[0][2] + s * (P[1][2] - P[0][2]) + t * (P[2][2] - P[0][2])
            th, tw = tex.shape[:2]
            u0, v0, u1, v1 = uv
            if rot:
                # rotate (s, t) within the face for uv rotation
                for _ in range(rot // 90):
                    s, t = t, 1 - s
            u = (u0 + (u1 - u0) * s) / 16 * tw
            v = (v0 + (v1 - v0) * t) / 16 * th
            ui = np.clip(np.floor(np.minimum(u, np.nextafter(max(u0, u1) / 16 * tw, 0))).astype(int), 0, tw - 1)
            vi = np.clip(np.floor(np.minimum(v, np.nextafter(max(v0, v1) / 16 * th, 0))).astype(int), 0, th - 1)
            c = tex[vi, ui]
            ok = inside & (c[..., 3] >= 128) & (z > zb[y0:y1, x0:x1] + 1e-5)
            if not ok.any():
                continue
            if lit:
                col = c[..., :3]
            else:
                d = max(0.0, float(n @ light) / np.linalg.norm(light))
                col = c[..., :3] * (0.55 * sh + 0.45 * (0.45 + 0.55 * d))
            reg = img[y0:y1, x0:x1]
            reg[ok] = col[ok]
            zb[y0:y1, x0:x1][ok] = z[ok]
        for at, rgb, r in self.extra:
            P = Rv @ (at - cen)
            cx, cy = P[0] * k + w / 2, -P[1] * k + h / 2
            rr = r * ss
            x0, x1 = int(max(0, cx - rr)), int(min(w, cx + rr + 1))
            y0, y1 = int(max(0, cy - rr)), int(min(h, cy + rr + 1))
            for yy in range(y0, y1):
                for xx in range(x0, x1):
                    if (xx + 0.5 - cx) ** 2 + (yy + 0.5 - cy) ** 2 <= rr * rr and P[2] > zb[yy, xx] - 1e-5:
                        img[yy, xx] = rgb
        im = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
        if ss > 1:
            im = im.resize((w // ss, h // ss), Image.LANCZOS)
        if label:
            ImageDraw.Draw(im).text((6, 4), label, fill=(225, 225, 230))
        if path:
            im.save(path)
        return im


def sheet(images, cols, path, bg=(18, 18, 22), pad=6):
    w = max(i.width for i in images)
    h = max(i.height for i in images)
    rows = (len(images) + cols - 1) // cols
    out = Image.new('RGB', (cols * (w + pad) + pad, rows * (h + pad) + pad), bg)
    for i, im in enumerate(images):
        out.paste(im, (pad + (i % cols) * (w + pad), pad + (i // cols) * (h + pad)))
    out.save(path)
    return out


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'build/kiln_family.png'
    cells = []
    single = [('relic_forge', dict(facing='north', tier='crude')), ('relic_forge', dict(facing='north', tier='tempered')),
              ('relic_forge', dict(facing='north', tier='resonant')), ('kiln_drain', dict(facing='north')),
              ('kiln_tank', dict(facing='north', fill='0', lava='false')), ('kiln_tank', dict(facing='north', fill='2', lava='false')),
              ('kiln_tank', dict(facing='north', fill='3', lava='true')),
              ('kiln_duct', dict(north='true', south='true', east='false', west='false', up='false', down='false')),
              ('kiln_duct', dict(north='true', east='true', south='false', west='false', up='false', down='false')),
              ('faucet', dict(facing='north')), ('output_spout', dict(facing='north')), ('casting_basin', dict(facing='north')),
              ('casting_table', dict(facing='north')), ('forge_chimney', dict(facing='north')),
              ('pour_channel', dict(north='true', south='true', east='false', west='false', down='false', facing='north')),
              ('pour_channel', dict(north='true', east='true', south='false', west='false', down='true', facing='north'))]
    for name, props in single:
        for yaw in (200, 135):
            sc = Scene().put((0, 0, 0), 'relicforge:' + name, **props)
            cells.append(sc.render(size=(200, 200), px=110, yaw=yaw, label=name if yaw == 200 else ''))
    sheet(cells, 6, out)
    print(out)


# ---- scenes with joined blocks (mirrors block.forge.PourChannelBlock / KilnDuctBlock) ------------------------------
DIRS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
H = ('north', 'east', 'south', 'west')


class World:
    """Blocks by position (id, props); join() sets channel and duct connections as the game would; scene() draws."""
    def __init__(self):
        self.at = {}

    def set(self, pos, block, **props):
        if ':' not in block:
            block = 'minecraft:' + block
        self.at[tuple(pos)] = (block, props)

    def fill(self, a, b, block, **props):
        for x in range(a[0], b[0] + 1):
            for y in range(a[1], b[1] + 1):
                for z in range(a[2], b[2] + 1):
                    self.set((x, y, z), block, **props)

    def id(self, p):
        return self.at.get(tuple(p), ('minecraft:air', {}))[0]

    def join(self):
        for p, (b, props) in list(self.at.items()):
            if b == 'relicforge:pour_channel':
                anyj = False
                for d in H:
                    n = tuple(p[i] + DIRS[d][i] for i in range(3))
                    nb, na = (n[0], n[1] - 1, n[2]), (n[0], n[1] + 1, n[2])
                    j = self.id(n) == b or self.id(nb) == b or self.id(na) == b or \
                        (self.id(n) == 'minecraft:air' and self.id(nb) in ('relicforge:casting_table', 'relicforge:casting_basin'))
                    props[d] = 'true' if j else 'false'
                    anyj |= j
                if not anyj:
                    f = props.get('facing', 'north')
                    props[f] = 'true'
                    props[{'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}[f]] = 'true'
                props['down'] = 'true' if self.id((p[0], p[1] - 1, p[2])) in (
                    'relicforge:casting_table', 'relicforge:casting_basin', 'relicforge:output_spout') else 'false'
            if b in ('relicforge:font_rim', 'relicforge:planishing_floor', 'relicforge:circle_floor'):
                for d in H:
                    props[d] = 'true' if self.id(tuple(p[i] + DIRS[d][i] for i in range(3))) == b else 'false'
            if b == 'relicforge:kiln_tank':
                for d in DIRS:
                    props[d] = 'true' if self.id(tuple(p[i] + DIRS[d][i] for i in range(3))) == b else 'false'
            if b == 'relicforge:kiln_duct':
                ducts = [d for d in DIRS if self.id(tuple(p[i] + DIRS[d][i] for i in range(3))) == b]
                op = {d: False for d in DIRS}
                for d in ducts:
                    op[d] = True
                opp = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'down', 'down': 'up'}
                if not ducts:
                    f = props.get('facing', 'north')
                    op[f] = op[opp[f]] = True
                elif len(ducts) == 1:
                    o = opp[ducts[0]]
                    air = lambda d: self.id(tuple(p[i] + DIRS[d][i] for i in range(3))) == 'minecraft:air'
                    end = o if air(o) else next((d for d in DIRS if d != ducts[0] and air(d)), None)
                    if end:
                        op[end] = True
                for d in DIRS:
                    props[d] = 'true' if op[d] else 'false'
        return self

    def scene(self):
        sc = Scene()
        for p, (b, props) in sorted(self.at.items()):
            if b != 'minecraft:air':
                sc.put(p, b, **props)
        return sc


def kiln_room():
    """A small working kiln, as a player might build it: the shots in the look pass's before/after."""
    w = World()
    w.fill((-2, -1, -2), (7, -1, 5), 'polished_andesite')
    w.fill((0, 0, 0), (2, 2, 2), 'nether_bricks')
    w.set((1, 1, 1), 'air'); w.set((1, 2, 1), 'air')
    w.set((1, 3, 1), 'relicforge:forge_chimney', facing='north')
    w.set((1, 1, 0), 'relicforge:relic_forge', facing='north', tier='crude')
    w.set((0, 1, 1), 'relicforge:kiln_tank', facing='west', fill='3', lava='true')
    w.set((0, 2, 1), 'relicforge:kiln_tank', facing='west', fill='1', lava='true')
    w.set((2, 2, 1), 'relicforge:kiln_drain', facing='east')
    w.set((3, 2, 1), 'relicforge:faucet', facing='east')
    w.set((3, 1, 1), 'relicforge:pour_channel', facing='east')
    w.set((4, 1, 1), 'relicforge:pour_channel', facing='east')
    w.set((4, 1, 0), 'relicforge:pour_channel', facing='north')
    w.set((3, 0, 1), 'stone_bricks'); w.set((4, 0, 1), 'stone_bricks'); w.set((4, 0, 0), 'stone_bricks')
    w.set((4, 0, -1), 'relicforge:casting_table', facing='north')
    w.set((5, 0, 1), 'relicforge:casting_table', facing='west')
    w.set((5, 1, 1), 'relicforge:pour_channel', facing='east')
    w.set((5, 0, 1), 'relicforge:output_spout', facing='north')
    w.set((5, -1, 1), 'relicforge:casting_basin', facing='north')
    return w.join()


def read_nbt(path):
    """A gzipped structure file as a dict (enough of NBT for Ponder's schematics)."""
    import gzip, struct
    data = gzip.open(path).read()
    pos = [0]

    def take(n):
        b = data[pos[0]:pos[0] + n]
        pos[0] += n
        return b

    def string():
        n = struct.unpack('>H', take(2))[0]
        return take(n).decode('utf-8')

    def payload(t):
        if t == 1: return struct.unpack('>b', take(1))[0]
        if t == 2: return struct.unpack('>h', take(2))[0]
        if t == 3: return struct.unpack('>i', take(4))[0]
        if t == 4: return struct.unpack('>q', take(8))[0]
        if t == 5: return struct.unpack('>f', take(4))[0]
        if t == 6: return struct.unpack('>d', take(8))[0]
        if t == 8: return string()
        if t == 9:
            et, n = struct.unpack('>b', take(1))[0], struct.unpack('>i', take(4))[0]
            return [payload(et) for _ in range(n)]
        if t == 10:
            out = {}
            while True:
                ct = struct.unpack('>b', take(1))[0]
                if ct == 0:
                    return out
                k = string()
                out[k] = payload(ct)
        if t == 11:
            n = struct.unpack('>i', take(4))[0]
            return list(struct.unpack('>%di' % n, take(4 * n)))
        if t == 7:
            n = struct.unpack('>i', take(4))[0]
            return take(n)
        raise ValueError(t)
    take(1)
    string()
    return payload(10)


def ponder_scene(path):
    """A Ponder schematic as a Scene."""
    nbt = read_nbt(path)
    sc = Scene()
    for b in nbt['blocks']:
        st = nbt['palette'][b['state']]
        if st['Name'] == 'minecraft:air':
            continue
        sc.put(tuple(b['pos']), st['Name'], **st.get('Properties', {}))
    return sc
