"""Dweller head redesign options (Jams 2026-12-17: more visceral, body horror). Mockup only until one is picked.
Each option: head(st, rng) -> (repaint(hv) -> hv, [(G, pts, role)] head growths in the mockup head frame).
Head frame: x 0..7, y 0..7 (up), z 0..7 (front z = 7); eyes y 4, mouth y 1."""
import math
import os
import numpy as np
R6 = os.environ.get("R6", "0") == "1"
from gen_infected import Grow, shelf_pts, cap_pts, stalk_pts, strand_pts, blob_pts, T, Rx, Ry, Rz


def _set(hv, pts):
    for p, m in pts.items():
        if p in hv:
            hv[p] = m
    return hv


def split_crown(st, rng):
    g = Grow()
    if st == 1:
        def rp(hv):
            for x in (3, 4):
                for z in range(1, 6):
                    hv[(x, 7, z)] = "dark" if 2 <= z <= 4 else "muscle"
                    hv[(x, 6, z)] = "muscle"
            for z in range(1, 6):
                hv[(2, 7, z)] = hv[(5, 7, z)] = "muscle"
            return hv
        g.add("head", {(x, 0, z): "skin" for x in (0, 3) for z in range(1, 6)}, (2, 8, 0))
        g.add("head", shelf_pts(3, 2, 2, "cap2", "gill"), (2.5, 9, 2))
        g.add("head", {(0, 0, 0): "fibre", (0, 1, 0): "fibre"}, (3.5, 8, 3))
    elif st == 2:
        def rp(hv):
            for x in range(2, 6):
                for y in range(5, 8):
                    for z in range(0, 7):
                        hv[(x, y, z)] = "muscle" if x in (2, 5) or y == 5 else "dark"
            for x in (5, 6):
                hv[(x, 4, 7)] = "dark"
            for x in range(2, 6):
                hv[(x, 1, 7)] = "dark"
                hv[(x, 2, 7)] = "teeth" if x in (2, 3, 4, 5) else hv[(x, 2, 7)]
            hv[(3, 0, 7)] = hv[(4, 0, 7)] = "dark"
            hv[(1, 2, 7)] = hv[(1, 3, 7)] = "muscle"
            return hv
        # scalp peeled back over the sides: skin on top, raw below
        for side, x0 in ((-1, -1), (1, 8)):
            flap = {}
            for z in range(0, 7):
                flap[(x0 - side * 1, 8, z)] = "skin"
                flap[(x0 - side * 2, 8, z)] = "skin" if z % 3 else "muscle"
                for y in range(5 + (z % 2), 8):
                    flap[(x0, y, z)] = "skin"
                flap[(x0, 4 + (z % 2), z)] = "muscle"
            g.add("head", flap)
        g.add("head", shelf_pts(4, 5, 2, "cap", "gill"), (2, 9, 1))
        g.add("head", shelf_pts(3, 3, 2, "cap2", "gill"), (2.5, 11, 2))
        g.add("head", {(0, 0, 0): "muscle", (0, 1, 0): "fibre", (1, 0, 0): "fibre", (1, 1, 0): "muscle"}, (3, 8, 2.5))
        g.add("head", {(x, -y, 0): "fibre" for x in (0, 1) for y in range(0, 2 + x)}, (5, 3, 8))
        g.add("head", {(x, -y, 0): ("fibre" if y else "gum") for x in (0, 2) for y in range(0, 2 + x // 2)}, (2.5, 0, 8))
    else:
        def rp(hv):
            for p in list(hv):
                x, y, z = p
                if y >= 4 and (z <= 6 or y >= 6):
                    hv[p] = "dark" if (1 <= x <= 6 and y == 7 and 1 <= z <= 6) else ("muscle" if (x + y + z) % 5 else "gum")
            for x in range(8):
                hv[(x, 5, 7)] = hv[(x, 6, 7)] = "muscle"
                hv[(x, 4, 7)] = "dark" if x in (1, 2, 5, 6) else "muscle"
            for x in range(1, 7):
                for y in (0, 1, 2):
                    hv[(x, y, 7)] = "teeth" if (y == 2 and x in (2, 3, 4, 5)) or (y == 0 and x in (2, 5)) else ("gum" if x in (1, 6) else "dark")
            return hv
        # skin peeled down, hanging over the sides and back from the open skull
        for side, x0 in ((-1, -1), (1, 8)):
            flap = {}
            for z in range(0, 8):
                lo = 1 + (z * 3 + (0 if side < 0 else 1)) % 3
                for y in range(lo, 7):
                    flap[(x0, y, z)] = "skin" if y < 6 else "muscle"
            g.add("head", flap)
        back = {}
        for x in range(0, 8):
            lo = 1 + (x * 5) % 3
            for y in range(lo, 7):
                back[(x, y, -1)] = "skin" if y < 6 else "muscle"
        g.add("head", back)
        g.add("head", stalk_pts(3, 4, "muscle", "fibre"), (2, 8, 2))
        g.add("head", cap_pts(7, "cap", "gill", "spot", rng, 3), (4, 11, 4))
        g.add("head", strand_pts(9, "strand", rng, 6, 13), (-2.5, 10, -2))
        g.add("head", strand_pts(7, "fibre", rng, 5, 13), (-2.5, 10, 10))
        g.add("head", {(x, -y, 0): ("fibre" if y else "gum") for x in (0, 2, 4) for y in range(0, 2 + x // 2)}, (1.5, 0, 8))
    return rp, g


def mouthful(st, rng):
    g = Grow()
    if st == 1:
        def rp(hv):
            for x in range(2, 6):
                hv[(x, 1, 7)] = "gill"
            for x in (1, 6):
                hv[(x, 3, 7)] = "mould"; hv[(x, 2, 7)] = "mould2"
            return hv
        g.add("head", {(x, 0, 0): "gill" for x in range(2, 6)}, (0, 1, 8))
        g.add("head", {(0, -y, 0): "fibre" for y in range(2)} | {(1, -y, 0): "fibre" for y in range(3)}, (3, 0, 8))
    elif st == 2:
        def rp(hv):
            for x in range(1, 7):
                for y in range(0, 3):
                    hv[(x, y, 7)] = "gum" if x in (1, 6) else "dark"
            for x in (5, 6):
                hv[(x, 4, 7)] = "dark"
            hv[(1, 3, 7)] = hv[(2, 3, 7)] = "muscle"; hv[(1, 4, 7)] = "muscle"
            return hv
        plug = {}
        for x in range(2, 6):
            for y in range(0, 3):
                plug[(x, y, 0)] = "gill" if x % 2 else "fibre2"
                if 0 < y < 2 or x in (3, 4):
                    plug[(x, y, 1)] = "gill"
            plug[(x, -1, 0)] = "teeth" if x in (2, 5) else "gum"
        g.add("head", plug, (0, 0, 8))
        g.add("head", shelf_pts(3, 2, 2, "cap", "gill"), (4.5, 5.5, 8))
        g.add("head", strand_pts(4, "fibre", rng, 4, 4), (2, -1, 8))
    else:
        def rp(hv):
            for x in range(8):
                for y in range(0, 7):
                    hv[(x, y, 7)] = "muscle" if (x in (0, 7) or y == 6) else "dark"
            return hv
        fan = {}
        for x in range(-4, 5):
            for y in range(-4, 5):
                d = x * x + y * y
                if d <= 4.6 ** 2:
                    fan[(x, y, 0)] = "gill" if d < 3.6 ** 2 else "cap2"
                    if d <= 3.2 ** 2:
                        fan[(x, y, 1)] = "gill" if (x % 2) else "fibre2"
                    if d <= 1.5 ** 2:
                        fan[(x, y, 2)] = "dark"
        g.add("head", fan, (3.5, 3, 8))
        g.add("head", shelf_pts(10, 4, 2, "cap", "gill"), (-1, 8, 5))
        jaw = {(x, -y, z): ("teeth" if (y == 0 and z == 3 and x % 2) else ("gum" if y == 0 else "skin"))
               for x in range(1, 7) for y in range(0, 2) for z in range(0, 4)}
        g.add("head", jaw, (0, -1, 4), Rx(-20))
        g.add("head", strand_pts(8, "fibre", rng, 6, 8), (0, -1.5, 9))
    return rp, g


def flesh_cap(st, rng):
    g = Grow()
    if st == 1:
        def rp(hv):
            for x in range(2, 6):
                for z in range(2, 6):
                    hv[(x, 7, z)] = "pustule"
            return hv
        bulge = {(x, 0, z): ("membrane" if (x + z) % 3 else "pustule") for x in range(0, 4) for z in range(0, 4)}
        bulge |= {(x, 1, z): "pustule" for x in (1, 2) for z in (1, 2)}
        g.add("head", bulge, (2, 8, 2))
        g.add("head", shelf_pts(3, 2, 2, "cap2", "gill"), (4, 6, 8))
    elif st == 2:
        def rp(hv):
            for p in hv:
                x, y, z = p
                if y >= 6:
                    hv[p] = "muscle" if x % 3 == 0 else ("membrane" if (x + z) % 2 else "pustule")
            for x in range(8):
                hv[(x, 5, 7)] = "muscle"
            for x in range(2, 6):
                hv[(x, 1, 7)] = "dark"
            hv[(2, 2, 7)] = hv[(5, 2, 7)] = "teeth"
            return hv
        cap = cap_pts(5, "membrane", "gill", "pustule", rng, 3)
        cap = {p: ("muscle" if (m == "membrane" and (p[0] - p[2]) % 4 == 0) else m) for p, m in cap.items()}
        g.add("head", cap, (4, 9, 4))
        g.add("head", {(0, y, 0): "muscle" for y in range(0, 2)} | {(1, y, 1): "muscle" for y in range(0, 2)}, (3, 8, 3))
        g.add("head", blob_pts(1, 1, 1, "pustule", "muscle", rng), (9, 2.5, 5))
        g.add("head", blob_pts(1, 1, 1, "pustule", "muscle", rng), (-1.5, 5, 3))
    else:
        def rp(hv):
            for p in hv:
                x, y, z = p
                if y >= 4:
                    hv[p] = "muscle" if (x + z) % 3 == 0 else "membrane"
            for x in range(8):
                hv[(x, 4, 7)] = "muscle"
                hv[(x, 3, 7)] = "dark" if x in (1, 2, 5, 6) else hv[(x, 3, 7)]
            for x in range(1, 7):
                for y in (0, 1, 2):
                    hv[(x, y, 7)] = "teeth" if (y == 2 and 2 <= x <= 5) else ("gum" if x in (1, 6) else "dark")
            return hv
        cap = cap_pts(8, "membrane", "gill", "pustule", rng, 3)
        cap = {p: ("muscle" if (m == "membrane" and (abs(p[0]) == abs(p[2]) or p[0] == 0 or p[2] == 0)) else m) for p, m in cap.items()}
        g.add("head", cap, (4, 9, 4))
        g.add("head", stalk_pts(1, 6, "muscle", "membrane"), (1, 8, 1))
        rim = {}
        for k in range(16):
            a = k * math.tau / 16 + rng.uniform(-0.1, 0.1)
            px, pz = round(math.cos(a) * 7), round(math.sin(a) * 7)
            for y in range(rng.randint(2, 6)):
                rim[(px, -y, pz)] = "muscle" if y % 3 else "gum"
        g.add("head", rim, (4, 8, 4))
        jaw = {(x, -y, z): ("teeth" if (y == 0 and z == 3 and x % 2) else ("gum" if y == 0 else "skin"))
               for x in range(1, 7) for y in range(0, 2) for z in range(0, 4)}
        g.add("head", jaw, (0, -1, 4), Rx(-25))
    return rp, g


OPTIONS = {"A": split_crown, "B": mouthful, "C": flesh_cap}


# ---------------------------------------------------------------------------------------------------------------------
# Round 2 (Jams 2026-12-17): the fungus forces the jaw open and sends feelers out of the mouth.

def _bez(p0, p1, p2, p3, n):
    out = []
    for i in range(n + 1):
        t = i / n
        a = (1 - t) ** 3; b = 3 * (1 - t) ** 2 * t; c = 3 * (1 - t) * t * t; d = t ** 3
        out.append(tuple(a * p0[k] + b * p1[k] + c * p2[k] + d * p3[k] for k in range(3)))
    return out


def feeler(pts, ctrl, thick=1, root="gum", body=("fibre", "strand"), tip="cap2", seg=2):
    """Voxels along a bezier (head frame), a root of gum, banded body, a bulbed tip."""
    path = _bez(*ctrl, n=int(max(abs(ctrl[3][k] - ctrl[0][k]) for k in range(3)) * 2.2) + 4)
    cells = []
    for q in path:
        c = tuple(int(math.floor(v)) for v in q)
        if not cells or cells[-1] != c:
            cells.append(c)
    n = len(cells)
    for i, c in enumerate(cells):
        m = root if i < 1 else (tip if i >= n - 1 else body[(i // seg) % 2])
        w = thick if i < n * 0.4 else 1
        for dx in range(w):
            for dy in range(w):
                pts.setdefault((c[0] + dx, c[1] + dy, c[2]), m)
    end = cells[-1]
    for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0)):
        pts.setdefault((end[0] + d[0], end[1] + d[1], end[2] + d[2]), tip if tip != "cap2" else "spot")
    return pts


def _open_jaw(hv, st):
    """The mouth forced open: a dark gape ringed with gum, teeth top and bottom."""
    w0, w1 = (2, 5) if st == 1 else (1, 6)
    top = 2 if st == 1 else 3
    for x in range(w0, w1 + 1):
        for y in range(0, top + 1):
            edge = x in (w0, w1) or y == top
            hv[(x, y, 7)] = "gum" if edge else "dark"
            hv[(x, y, 6)] = "dark"
        if st > 1:
            hv[(x, top, 7)] = "teeth" if x % 2 else "gum"
    if st == 3:
        for x in (1, 2, 5, 6):
            hv[(x, 4, 7)] = "dark"
    return hv


def _jaw(g, st):
    """The lower jaw, unhinged and hanging (Rooted on): skin outside, gum and teeth along its top."""
    if st == 1:
        return
    drop = {2: -25, 3: -55}[st]
    jaw = {}
    for x in range(1, 7):
        for z in range(0, 5):
            jaw[(x, 0, z)] = "teeth" if (z == 4 and x % 2 == 0) else "gum"
            jaw[(x, -1, z)] = "skin"
    g.add("head", jaw, (0, -0.2, 3), Rx(drop))


def writhing(st, rng):
    """D: feelers curl out and forward, hooked like probing fingers, reaching for you."""
    g = Grow()
    rp = lambda hv: _open_jaw(hv, st)
    _jaw(g, st)
    f = {}
    m = (3.5, 1.5, 8)
    n, L = {1: (2, 3), 2: (5, 6), 3: (8, 10)}[st]
    for k in range(n):
        a = (k / max(1, n - 1) - 0.5) * (2.4 if st > 1 else 1.2)
        sx, sy = math.sin(a), 0.6 * math.cos(k * 1.7)
        p0 = (m[0] + sx * 1.2, m[1] + sy * 0.8, m[2])
        p1 = (p0[0] + sx * L * 0.3, p0[1] + L * 0.25, p0[2] + L * 0.45)
        p2 = (p0[0] + sx * L * 0.6, p0[1] + L * 0.35, p0[2] + L * 0.9)
        p3 = (p0[0] + sx * L * 0.75, p0[1] - L * 0.05 + rng.uniform(-1, 1), p0[2] + L * 0.95)
        feeler(f, (p0, p1, p2, p3), thick=2 if (st == 3 and k % 3 == 0) else 1)
    g.add("head", f)
    if st == 3:
        e = {}
        for ex in (1.5, 5.5):
            feeler(e, ((ex, 4.5, 8), (ex + (ex - 3.5) * 0.4, 6, 9.5), (ex + (ex - 3.5) * 0.9, 7, 11), (ex + (ex - 3.5) * 1.3, 6, 12)))
        g.add("head", e)
        g.add("head", shelf_pts(4, 3, 2, "cap", "gill"), (5, 6, 2))
        g.add("head", shelf_pts(3, 3, 2, "cap2", "gill"), (-1, 4, 3))
    elif st == 2:
        g.add("head", shelf_pts(3, 3, 2, "cap", "gill"), (6, 5, 2))
    return rp, g


def spill(st, rng):
    """E: a mass of feelers pours out and hangs over the chin onto the chest, a few lifting to taste the air."""
    g = Grow()
    rp = lambda hv: _open_jaw(hv, st)
    _jaw(g, st)
    f = {}
    n, L = {1: (3, 3), 2: (7, 6), 3: (12, 10)}[st]
    for k in range(n):
        x = 1.5 + (k * 4.0 / max(1, n - 1)) + rng.uniform(-0.4, 0.4)
        lift = k % 4 == 1 and st > 1
        p0 = (x, 1.5 + rng.uniform(-0.5, 0.5), 8)
        if lift:
            p3 = (x + rng.uniform(-3, 3), 3 + L * 0.4, 8 + L * 0.7)
            ctrl = (p0, (x, 2, 10), (x, 4, 11), p3)
        else:
            p3 = (x + rng.uniform(-1.5, 1.5), 1 - L, 8 + rng.uniform(0, 2.5))
            ctrl = (p0, (x, 1, 9 + L * 0.25), (x, -L * 0.4, 9 + L * 0.2), p3)
        feeler(f, ctrl, thick=2 if (st == 3 and k % 4 == 0) else 1, tip="gill" if not lift else "cap2")
    g.add("head", f)
    if st >= 2:
        g.add("head", shelf_pts(4, 3, 2, "cap", "gill"), (5.5, 7, 1))
    if st == 3:
        g.add("head", shelf_pts(5, 4, 2, "cap2", "gill"), (-2, 8, 2))
        g.add("head", shelf_pts(3, 3, 2, "cap", "gill"), (6, 5, 4))
    return rp, g


def grasp(st, rng):
    """F: the feelers spread wide out of the mouth and curl back over the face and head, gripping it like a hand."""
    g = Grow()
    rp = lambda hv: _open_jaw(hv, st)
    _jaw(g, st)
    f = {}
    n = {1: 2, 2: 6, 3: 10}[st]
    for k in range(n):
        a = math.tau * (k + 0.5) / n + (0.4 if st == 1 else 0)
        dx, dy = math.cos(a), math.sin(a)
        p0 = (3.5 + dx * 1.2, 1.5 + dy * 0.8, 8)
        if st == 1:
            ctrl = (p0, (p0[0] + dx * 1.5, p0[1] + dy, 9), (p0[0] + dx * 2.5, p0[1] + dy * 1.5, 9), (p0[0] + dx * 3, p0[1] + dy * 2, 8.5))
        else:
            r = 4.5 + (1.5 if st == 3 else 0)
            p1 = (3.5 + dx * r * 0.6, 1.5 + dy * r * 0.6, 10)
            p2 = (3.5 + dx * r, 3 + dy * r, 9.5)
            # curling back onto the head: round its sides, over its brow
            p3 = (min(9, max(-2, 3.5 + dx * (r + 1))), min(10, 4 + dy * r + 2), 6.5 if st == 2 else 4)
            ctrl = (p0, p1, p2, p3)
        feeler(f, ctrl, thick=2 if (st == 3 and k % 3 == 0) else 1, tip="fibre2", body=("fibre", "fibre2" if st < 3 else "strand"))
    g.add("head", f)
    if st == 3:
        g.add("head", cap_pts(4, "cap", "gill", "spot", rng, 2), (4, 9, 3))
    return rp, g


OPTIONS.update({"D": writhing, "E": spill, "F": grasp})


# ---------------------------------------------------------------------------------------------------------------------
# Round 3 (Jams 2026-12-17): a jaw that really is forced open, feelers out of the throat, and the city's particulate
# mould (the bloom film: blotches that thin out into specks) growing over the skin instead of rings.

def _hash(*v):
    h = 2166136261
    for x in v:
        h = ((h ^ (int(x) & 0xFFFFFFFF)) * 16777619) & 0xFFFFFFFF
    return h / 0xFFFFFFFF


def _vnoise(p, s, seed):
    f = [c / s for c in p]
    i = [math.floor(c) for c in f]
    t = [c - k for c, k in zip(f, i)]
    t = [u * u * (3 - 2 * u) for u in t]
    acc = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (t[0] if dx else 1 - t[0]) * (t[1] if dy else 1 - t[1]) * (t[2] if dz else 1 - t[2])
                acc += w * _hash(i[0] + dx, i[1] + dy, i[2] + dz, seed)
    return acc


def surface(vox):
    """Voxels with an open face, and that face's outward normals."""
    out = {}
    for p in vox:
        ns = [d for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))
              if (p[0] + d[0], p[1] + d[1], p[2] + d[2]) not in vox]
        if ns:
            out[p] = ns
    return out


def particulate(vox, sources, reach, seed, keep=("dark", "gum", "teeth", "muscle", "eye_cloud")):
    if R6:
        return vox, []   # (R6: the mould pass paints it at bake time)
    """Repaints surface voxels with film-like mould: solid blotches near the sources (mould2 core, mould rim) breaking up
    into lone specks (spot) further out. Returns (vox, tufts): tufts = surface spots dense enough to raise a 1 px tuft."""
    tufts = []
    for p, ns in surface(vox).items():
        if vox[p] in keep:
            continue
        d = min(math.dist(p, s) for s in sources)
        v = _vnoise(p, 2.6, seed) * 0.65 + _hash(*p, seed + 7) * 0.35 + (1 - d / reach) * 0.9 - 0.55
        if v > 0.62:
            vox[p] = "mould2"
            if v > 0.78 and _hash(*p, seed + 11) < 0.22:
                tufts.append((p, ns[0]))
        elif v > 0.48:
            vox[p] = "mould"
        elif v > 0.36 and _hash(*p, seed + 3) < 0.45:
            vox[p] = "spot" if _hash(*p, seed + 5) < 0.4 else "mould"
    return vox, tufts


def tuft_pts(tufts, seed):
    pts = {}
    for p, n in tufts:
        q = (p[0] + n[0], p[1] + n[1], p[2] + n[2])
        pts[q] = "spot" if _hash(*q, seed) < 0.5 else "mould"
    return pts


def thread(pts, ctrl, mats=("fibre", "fibre", "mould"), tip="spot", root_w=1):
    """A thin feeler: one voxel wide (root_w at the root), banded pale, a pale speck tip."""
    path = _bez(*ctrl, n=int(sum(abs(ctrl[3][k] - ctrl[0][k]) for k in range(3)) * 2) + 6)
    cells = []
    for q in path:
        c = tuple(int(math.floor(v)) for v in q)
        if not cells or cells[-1] != c:
            cells.append(c)
    n = len(cells)
    for i, c in enumerate(cells):
        m = tip if i == n - 1 else mats[(i // 2) % len(mats)]
        w = root_w if i < n * 0.3 else 1
        for dx in range(w):
            for dy in range(w):
                pts.setdefault((c[0] + dx, c[1] - dy, c[2]), m)
    return pts


# the lower jaw in the head frame: rows 0..2, x 1..6, z 2..7 (taken out of the skull and hung from its hinge)
JAW = lambda p: p[1] <= 2 and 1 <= p[0] <= 6 and p[2] >= 2


def gape(st, rng):
    g = Grow()
    seed = 31 + st
    drop = {1: 18, 2: 42, 3: 68}[st]
    skew = {1: 0, 2: 4, 3: 12}[st]

    def rp(hv):
        if st < 3:
            return pixel_gape(hv, st, seed, rp)
        jaw = {}
        for p in list(hv):
            if JAW(p):
                jaw[p] = hv.pop(p)
        # the mouth cavity left behind: gum at the lips, throat dark further in; upper teeth along the front
        for p in list(hv):
            x, y, z = p
            if y == 3 and 1 <= x <= 6 and z >= 2:
                hv[p] = "teeth" if (z == 7 and x % 2 == 0) else ("gum" if z >= 5 else "dark")
            if y <= 2 and z == 1 and 1 <= x <= 6:
                hv[p] = "dark"
            if y <= 2 and x in (0, 7) and z == 7:
                hv[p] = "gum"
        # the cheeks torn back from the corners of the mouth as it was forced wide
        tear = {1: 0, 2: 2, 3: 4}[st]
        for k in range(tear):
            for x in (0, 7):
                hv[(x, 2 + (k + 1) // 2, 6 - k)] = "gum" if k % 2 == 0 else "muscle"
        # the jaw itself: skin under, gum and teeth on top, the tongue gone to fungus
        for p in jaw:
            x, y, z = p
            if y == 2:
                jaw[p] = "teeth" if (z == 7 and x % 2 == 1) else ("gum" if x in (1, 6) or z == 7 else "dark")
        hv, tufts = particulate(hv, [(3.5, 2.5, 7.5), (0, 3, 6), (7, 3, 6)], {1: 4, 2: 6, 3: 8.5}[st], seed)
        jaw, jt = particulate(jaw, [(3.5, 2.5, 7.5)], {1: 3, 2: 5, 3: 8}[st], seed + 1, keep=("dark", "gum", "teeth"))
        rp.jaw = jaw
        rp.tufts = tufts + jt
        return hv

    rp.jaw = None
    rp.tufts = []
    feel = {}
    throat = {1: (3.5, 1.5, 6.5), 2: (3.5, 2.0, 5.5), 3: (3.5, 2.6, 4.5)}[st]
    n = {1: 2, 2: 4, 3: 7}[st] if not R6 else {1: 1, 2: 3, 3: 5}[st]
    L = {1: 3.5, 2: 7, 3: 11}[st]
    for k in range(n):
        side = (k / max(1, n - 1) - 0.5) * 2
        p0 = (throat[0] + side * 1.5, throat[1], throat[2])
        if k % 3 == 2 and st == 3 and False:
            # one slung back over a cheek, gripping the face
            sx = 1 if side >= 0 else -1
            ctrl = (p0, (p0[0] + sx * 2, 3, 9), (3.5 + sx * 5, 5.5, 8.5), (3.5 + sx * 5, 6.5, 4))
        elif k % 2 == 0:
            # reaching out and up, probing
            ctrl = (p0, (p0[0] + side * 1.5, 2.5, 8.5), (p0[0] + side * L * 0.45, 2 + L * 0.1, 8 + L * 0.55),
                    (p0[0] + side * L * 0.7 + rng.uniform(-1, 1), 1.5 + L * 0.15 * (1 if k % 4 == 0 else -1), 8 + L * 0.85))
        else:
            # over the lower lip and down
            ctrl = (p0, (p0[0] + side, 3, 9), (p0[0] + side * 2, 1 - L * 0.2, 9.5 + L * 0.15),
                    (p0[0] + side * 2.5 + rng.uniform(-1, 1), 1 - L * 0.55, 9 + L * 0.2))
        thread(feel, ctrl, mats=("strand", "fibre2", "strand"), tip="fibre", root_w=2 if (st == 3 and k % 3 == 0) else 1)
    rp.feel = feel
    rp.drop, rp.skew = drop, skew
    return rp, g


def pixel_gape(hv, st, seed, rp):
    """Turned and Rooted, kept on the pixel grid (Jams 2026-12-17: the hinged jaw poked out too much there): the mouth cut
    deeper into the head, and at Rooted the chin row pushed one pixel forward, an underbite, no turn."""
    x0, x1, y1, z0 = (2, 5, 2, 6) if st == 1 else (1, 6, 3, 5)
    for x in range(x0, x1 + 1):
        for y in range(1, y1 + 1):
            for z in range(z0, 8):
                hv.pop((x, y, z), None)
        for y in range(1, y1 + 1):
            hv[(x, y, z0 - 1)] = "dark"
        hv[(x, y1 + 1, 7)] = "teeth" if (x % 2 == 0 or R6) else "gum"
        hv[(x, y1 + 1, 6)] = "gum"
    for y in range(1, y1 + 1):
        for z in range(z0, 8):
            # (the head's outer sides stay skin but for the lip corner)
            for xs in (x0 - 1, x1 + 1):
                if xs not in (0, 7) or z == 7:
                    hv[(xs, y, z)] = "gum"
    jaw = {}
    if st == 2:
        for x in range(x0, x1 + 1):
            for z in range(2, 8):
                jaw[(x, 0, z)] = hv.pop((x, 0, z))
            jaw[(x, 0, 7)] = "teeth" if (x % 2 or R6) else "gum"
            jaw[(x, 0, 6)] = "gum"
        # one pixel of tear back from each corner
        hv[(0, y1, 7)] = hv[(7, y1, 7)] = "gum"
    else:
        for x in range(x0, x1 + 1):
            hv[(x, 0, 7)] = "teeth" if (x % 2 or R6) else "gum"
    hv, tufts = particulate(hv, [(3.5, 1.5, 7.5), (0, 3, 6), (7, 3, 6)], {1: 4, 2: 6}[st], seed)
    if jaw:
        jaw, jt = particulate(jaw, [(3.5, 0.5, 7.5)], 4, seed + 1, keep=("dark", "gum", "teeth"))
        tufts += [((p[0], p[1], p[2] + 1), n) for p, n in jt]
    rp.jaw = jaw
    rp.tufts = tufts
    rp.pixel = True
    return hv


def gape_items(st, rp):
    """The head growths of option G once the head's been repainted: the hung jaw, feelers, tufts."""
    items = []
    if rp.jaw:
        # hinged at the back of the jaw (z 2, y 3): moved so the hinge is the origin, turned down, moved back
        H = T(0, 0, 1) if getattr(rp, "pixel", False) else T(0, -0.5, 2.0 + rp.drop / 40) @ T(0, 3, 2) @ Rz(rp.skew) @ Rx(rp.drop) @ T(0, -3, -2)   # slid forward off its hinge, hanging out of the face
        items.append((H, rp.jaw, "rooted"))
    items.append((np.eye(4), rp.feel, "rooted"))
    if rp.tufts:
        items.append((np.eye(4), tuft_pts(rp.tufts, 5), "rooted"))
    return items


def mould_arm(vox, st, side):
    """A Dweller's arm with the film mould climbing it from the hand (no rings)."""
    reach = {1: 3, 2: 6, 3: 10}[st]
    v, tufts = particulate(dict(vox), [(1.5, 0, 1.5), (1.5, 4, 0 if side == "l" else 3)], reach, 50 + st * 3 + (side == "r"))
    return v, tufts


OPTIONS.update({"G": gape})
