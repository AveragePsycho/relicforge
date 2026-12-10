"""A small voxel world for the Vault entrance previews (2026-12-10): blocks by position, a rolling terrain patch to
stand things in, and a culled textured render through tools/workshop_preview.py (faces against a full neighbour are
dropped, and each model's faces are worked out once and moved into place, so a few hundred thousand blocks draw in
reasonable time)."""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
import workshop_preview as wp  # noqa: E402

THIN = ('chain', 'ladder', 'lantern', 'vault_door', 'end_rod', 'iron_bars', 'short_grass', 'grass', 'fern', 'rail',
        'torch', 'lever', 'cobweb', 'vine', 'slab', 'stairs', 'leaves', 'glass_pane', 'gauge', 'strand', 'binding',
        'trapdoor', 'water', 'button', 'carpet', 'sign', 'fence', 'wall', 'anvil', 'cabinet')


class World:
    def __init__(self):
        self.b = {}

    def set(self, p, block, **props):
        p = (int(p[0]), int(p[1]), int(p[2]))
        if block in (None, 'air', 'minecraft:air'):
            self.b.pop(p, None)
        else:
            self.b[p] = (block, props)

    def get(self, p):
        return self.b.get((int(p[0]), int(p[1]), int(p[2])))

    def air(self, p):
        return self.get(p) is None

    def top(self, x, z, lo=-64, hi=400):
        """The first air over the highest solid block at x, z (like MOTION_BLOCKING_NO_LEAVES)."""
        for y in range(hi, lo, -1):
            s = self.get((x, y - 1, z))
            if s is not None and 'leaves' not in s[0] and 'short_grass' not in s[0]:
                return y
        return lo

    def full(self, p):
        s = self.get(p)
        return s is not None and not any(t in s[0] for t in THIN)

    # --- rendering ---------------------------------------------------------------------------------------

    def render(self, path=None, yaw=225, pitch=30, px=8, bg=(150, 178, 205), label=None, clip=None, cut=None, size=None,
               centre=None):
        """clip(p) -> False drops a block from the picture (a cut-away)."""
        sc = Culled(self, clip)
        return sc.render(path, yaw=yaw, pitch=pitch, px=px, bg=bg, label=label, size=size, centre=centre)


_cache = {}


class Culled(wp.Scene):
    def __init__(self, world, clip=None):
        super().__init__()
        self.w = world
        self.clip = clip

    def faces(self):
        out = []
        W = self.w
        keep = (lambda p: True) if self.clip is None else self.clip
        for p, (block, props) in W.b.items():
            if not keep(p):
                continue
            # a block wholly shut in by full blocks shows nothing
            nb = [(p[0] + 1, p[1], p[2]), (p[0] - 1, p[1], p[2]), (p[0], p[1] + 1, p[2]), (p[0], p[1] - 1, p[2]),
                  (p[0], p[1], p[2] + 1), (p[0], p[1], p[2] - 1)]
            open_ = [not (W.full(q) and keep(q)) for q in nb]
            if not any(open_):
                continue
            name = block if ':' in block else 'minecraft:' + block
            models = tuple(wp.state_models(name, props, p))
            fl = _cache.get(models)
            if fl is None:
                tmp = wp.Scene()
                tmp.blocks.append(((0, 0, 0), list(models)))
                fl = tmp.faces()
                _cache[models] = fl
            off = np.array(p, float)
            for pts, n, img, uv, rot, sh, lit in fl:
                c = (pts[1] + pts[2]) / 2  # the face's middle
                ax = int(np.argmax(np.abs(n)))
                if abs(n[ax]) > 0.99:
                    s = 1 if n[ax] > 0 else -1
                    edge = c[ax] - (1.0 if s > 0 else 0.0)
                    if abs(edge) < 1e-4:
                        q = list(p)
                        q[ax] += s
                        if not open_[nb.index(tuple(q))]:
                            continue
                out.append(([pt + off for pt in pts], n, img, uv, rot, sh, lit))
        return out


# --- terrain ---------------------------------------------------------------------------------------------

def heights(n, seed=3, base=66, amp=7.0):
    rng = np.random.default_rng(seed)
    xs = np.arange(n)
    X, Z = np.meshgrid(xs, xs, indexing='ij')
    h = np.zeros((n, n))
    for k, (f, a) in enumerate([(0.018, 1.0), (0.041, 0.55), (0.09, 0.22), (0.19, 0.0)]):
        th = rng.uniform(0, math.tau)
        ph = rng.uniform(0, math.tau, 2)
        u = X * math.cos(th) + Z * math.sin(th)
        v = -X * math.sin(th) + Z * math.cos(th)
        h += a * (np.sin(u * f * math.tau + ph[0]) + np.sin(v * f * math.tau * 0.8 + ph[1]))
    return base + amp * h / 2


def terrain(w, half=56, seed=3, base=66, amp=7.0, trees=40, depth=6, sea=None):
    n = 2 * half + 1
    H = heights(n, seed, base, amp)
    rng = np.random.default_rng(seed + 1)
    for i in range(n):
        for k in range(n):
            x, z = i - half, k - half
            top = int(round(H[i, k]))
            for y in range(top - depth, top):
                b = 'grass_block' if y == top - 1 else 'dirt' if y >= top - 4 else 'stone'
                w.set((x, y, z), b, snowy='false') if b == 'grass_block' else w.set((x, y, z), b)
            if sea is not None and top < sea:
                w.set((x, top - 1, z), 'sand')
                for y in range(top, sea):
                    w.set((x, y, z), 'water', level='0')
    for _ in range(trees):
        x, z = rng.integers(-half + 3, half - 3, 2)
        tree(w, int(x), int(z), rng)
    return H


def tree(w, x, z, rng):
    y = w.top(x, z)
    if not w.get((x, y - 1, z)) or w.get((x, y - 1, z))[0] != 'grass_block':
        return
    h = int(rng.integers(4, 7))
    for dy in range(h):
        w.set((x, y + dy, z), 'oak_log', axis='y')
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in range(h - 2, h + 2):
                r = 2 if dy < h else 1
                if abs(dx) <= r and abs(dz) <= r and not (abs(dx) == 2 and abs(dz) == 2) and w.air((x + dx, y + dy, z + dz)):
                    w.set((x + dx, y + dy, z + dz), 'oak_leaves', distance='1', persistent='true', waterlogged='false')


def clear_trees(w, x0, z0, x1, z1):
    for p in [p for p, s in w.b.items() if x0 <= p[0] <= x1 and z0 <= p[2] <= z1 and s[0] in ('oak_log', 'oak_leaves')]:
        w.set(p, None)
