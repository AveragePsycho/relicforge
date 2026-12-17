"""Dweller head redesign options (Jams 2026-12-17: more visceral, body horror). Mockup only until one is picked.
Each option: head(st, rng) -> (repaint(hv) -> hv, [(G, pts, role)] head growths in the mockup head frame).
Head frame: x 0..7, y 0..7 (up), z 0..7 (front z = 7); eyes y 4, mouth y 1."""
import math
import numpy as np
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
