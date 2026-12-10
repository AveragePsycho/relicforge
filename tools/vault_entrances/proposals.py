"""Proposed Vault entrances (2026-12-10 rework), for previews before anything is built. Each takes a World with ground
already in it and builds into it round (x, z), shaping the ground it stands in rather than flattening a pad."""
import math
import random

import numpy as np

PW = 'relicforge:premises_wall'
PLATE, BAND = 'relicforge:mainsteel_plate', 'relicforge:mainsteel_band'
SKY = 230   # how high the preview draws lines into the sky (in game they run on to the build limit)


def door(w, p, facing):
    w.set(p, 'relicforge:vault_door', facing=facing, half='lower', open='false')
    w.set((p[0], p[1] + 1, p[2]), 'relicforge:vault_door', facing=facing, half='upper', open='false')


def concrete(w, p, r, part='concrete'):
    w.set(p, PW, part=part)


def reshape(w, x0, z0, rad, dh, surface=None):
    """Ground over the patch moved by dh(dx, dz) (blocks, + up), as ground: grass on top, dirt under, stone deep."""
    for dx in range(-rad, rad + 1):
        for dz in range(-rad, rad + 1):
            d = dh(dx, dz)
            if d is None:
                continue
            x, z = x0 + dx, z0 + dz
            top = w.top(x, z, hi=200)
            new = int(round(top + d))
            if new == top and surface is None:
                continue
            # take the column's top down to the deeper of the two, then fill back up to the new top
            lo = min(top, new) - 5
            for y in range(lo, max(top, new) + 12):
                s = w.get((x, y, z))
                if s and s[0] in ('oak_log', 'oak_leaves') and y >= top:
                    continue
                if y >= new:
                    if s and s[0] not in ('oak_log', 'oak_leaves'):
                        w.set((x, y, z), None)
                    continue
                if surface is not None:
                    b = surface(dx, dz, new - 1 - y)
                else:
                    b = 'grass_block' if y == new - 1 else 'dirt' if y >= new - 4 else 'stone'
                if b == 'grass_block':
                    w.set((x, y, z), b, snowy='false')
                else:
                    w.set((x, y, z), b)


# --- V1 option A: the Counterweight ---------------------------------------------------------------------------

def counterweight(w, x=0, z=0, lean=13, sunk=13):
    """A fly-system counterweight arbor the size of a block of flats, let down out of the sky on its lines and run
    into the ground at a lean. The ground heaved up round it in a rim; its lines still go up out of sight, one
    snapped and lying across the land. The service hatch at its foot, in the pit on its high side, is the door."""
    r = random.Random(11)
    U, V, Hh = 11, 6, 50          # half-width, half-depth, height of the frame
    gy = int(np.median([w.top(x + a, z + b) for a in (-8, 0, 8) for b in (-8, 0, 8)]))
    base = np.array([x, gy - sunk, z], float)
    th = math.radians(lean)
    R = np.array([[1, 0, 0], [0, math.cos(th), -math.sin(th)], [0, math.sin(th), math.cos(th)]])  # tips the top toward +z
    Ri = R.T

    # The ground: a heaved rim round the foot, a shallow pit in it, the pit cut deeper on the -z side for the hatch.
    def rim(dx, dz):
        rr = math.hypot(dx / 1.0, (dz - 3) / 1.25)
        if rr > 34:
            return None
        h = 7.0 * math.exp(-((rr - 17) / 6.0) ** 2)
        if rr < 14:
            h -= 2.5 * (1 - rr / 14)
        h += 0.8 * math.sin(math.atan2(dz, dx) * 7)  * math.exp(-((rr - 17) / 6.0) ** 2)
        return h

    def churned(dx, dz, depth):
        rr = math.hypot(dx, (dz - 3) / 1.25)
        ang = math.atan2(dz, dx)
        crack = rr < 26 and abs(((ang * 6 / math.pi) % 2) - 1) < 0.07 + 0.6 / max(rr, 1)
        if crack and depth < 3:
            return 'stone' if depth == 0 else 'cobblestone'
        if depth == 0:
            k = (dx * 31 + dz * 17) % 7
            if rr < 13:
                return 'coarse_dirt' if k < 3 else 'gravel' if k < 5 else 'rooted_dirt'
            if rr < 22:
                return 'coarse_dirt' if k == 0 else 'rooted_dirt' if k == 1 else 'grass_block'
            return 'grass_block'
        return 'dirt' if depth < 4 else 'stone'
    for p in [p for p, s in w.b.items() if abs(p[0] - x) < 30 and abs(p[2] - z - 3) < 36 and s[0] in ('oak_log', 'oak_leaves')
              and math.hypot(p[0] - x, (p[2] - z - 3) / 1.25) < 24]:
        w.set(p, None)
    reshape(w, x, z, 34, rim, churned)

    # The frame, weights and yoke, in its own frame of reference (u across, v front to back, h up from its foot).
    def part(u, v, h):
        au, av = abs(u), abs(v)
        if h < 0 or h > Hh + 9:
            return None
        if h <= Hh:
            if au > U or av > V:
                return None
            stile = au >= U - 2
            if stile:
                if av >= V - 1 and au == U - 2:
                    return None                     # the stile's channel
                return BAND if int(h) % 10 in (0, 1) else PLATE
            if h < 3 or h > Hh - 3:
                return BAND                         # bottom and top plates
            if av > V - 1:
                return None                         # weights set in, the frame proud
            # the weights: slabs three high, each a spreader plate's thickness apart
            k = int(h - 3) % 7
            if k == 6:
                return PLATE
            if int(h) > Hh - 13 and u > 1 and (int(h - 3) // 7) % 2 == 1:
                return None                         # a few gone out of the top: they lie on the ground
            return PW if k < 5 else 'relicforge:premises_wall#ledge'
        # the yoke: a trapezoid narrowing up, then the shackle's eye
        hh = h - Hh
        if hh < 5:
            if au <= U - hh * 1.6 and av <= 3:
                return BAND
            return None
        ring = math.hypot(u, hh - 6.5)
        if av <= 1 and 1.6 <= ring <= 3.4:
            return 'iron_block'
        return None

    lo = base + np.array([-U - 2, -2, -V - 14])
    hi = base + np.array([U + 2, Hh + 12, V + 16])
    for X in range(int(lo[0]), int(hi[0]) + 1):
        for Y in range(int(lo[1]), int(hi[1]) + 1):
            for Z in range(int(lo[2]), int(hi[2]) + 1):
                q = Ri @ (np.array([X + 0.5, Y + 0.5, Z + 0.5]) - base - np.array([0.5, 0, 0.5]))
                b = part(q[0], q[2], q[1])
                if b:
                    if b.startswith(PW):
                        w.set((X, Y, Z), PW, part=b.split('#')[1] if '#' in b else 'concrete')
                    else:
                        w.set((X, Y, Z), b)
    # The lines: two wire ropes up from the eye out of sight; a third snapped and lying out across the land.
    eye = base + R @ np.array([0.5, Hh + 10, 0])
    for side in (-1, 1):
        for y in range(int(eye[1]), SKY):
            for a in (0, 1):
                w.set((int(eye[0]) + side * 2 + a - (1 if side < 0 else 0), y, int(eye[2])), 'polished_basalt', axis='y')
    sx, sz = int(eye[0]), int(eye[2])
    path = []
    for i in range(400):
        t = i / 399
        px = sx + int(round(60 * t + 6 * math.sin(t * 7)))
        pz = sz - int(round(10 + 55 * t))
        path.append((t, px, pz, w.top(px, pz)))   # the ground, read before any rope lies on it
    prev = None
    for t, px, pz, g in path:
        py = g if t > 0.3 else int(round(eye[1] - (eye[1] - g) * (t / 0.3) ** 1.6))
        if prev is not None and t <= 0.3 and abs(py - prev) > 1:   # the falling stretch, unbroken
            for yy in range(min(py, prev), max(py, prev)):
                w.set((px, yy, pz), 'polished_basalt', axis='y')
        prev = py
        for a in (0, 1):
            w.set((px + a, py, pz), 'polished_basalt', axis='z')
    # The weights that fell out, lying where they landed on the rim.
    for (dx, dz, ax) in ((14, -9, 'x'), (17, -4, 'z'), (-15, 12, 'x')):
        gy2 = w.top(x + dx, z + dz)
        for a in range(-2, 3):
            for b in (0, 1):
                p = (x + dx + (a if ax == 'x' else b), gy2 + (1 if b and False else 0), z + dz + (b if ax == 'x' else a))
                w.set(p, PW, part='concrete')
                w.set((p[0], p[1] + 1, p[2]), PW, part='ledge')
    # The service hatch: a plate box out of its foot on the -z side, in the pit, the door in it.
    hz = int(round(base[2] - V - 1 - sunk * math.tan(th) * 0.0))
    fy = w.top(x, hz - 4)
    for dx in range(-3, 4):
        for dy in range(-1, 5):
            for dz in range(-2, 1):
                w.set((x + dx, fy + dy, hz + dz), BAND if abs(dx) == 3 or dy in (-1, 4) else PLATE)
    for dz in range(-10, -2):
        for dx in range(-2, 3):
            for dy in range(0, 4):
                w.set((x + dx, fy + dy, hz + dz), None)
            w.set((x + dx, fy - 1, hz + dz), 'gravel' if (dx + dz) % 3 else 'coarse_dirt')
    door(w, (x, fy, hz - 2), 'north')
    return (x, fy, hz - 2)


# --- V1 option B: the Lowered Batten ------------------------------------------------------------------------------

def batten(w, x=0, z=0, length=120):
    """A flown batten (the pipe a fly system hangs scenery from) let all the way down: a colossal steel pipe laid
    across the land, bedded into whatever it came down on, its pick-up lines going up into the sky at every clamp. In
    its middle, the trim clamp, a housing the size of a house, holds the door."""
    rad = 3.2
    half = length // 2
    xs = list(range(x - half, x + half + 1))
    tops = [w.top(a, z) for a in xs]
    # The pipe bends to the land, smoothed: it came down on it and settled.
    sm = np.convolve(np.pad(tops, 12, mode='edge'), np.ones(25) / 25, mode='valid')
    for a, c in zip(xs, sm):
        cy = c + 1.2
        for dy in range(-5, 6):
            for dz in range(-5, 6):
                d = math.hypot(dy, dz)
                p = (a, int(round(cy)) + dy, z + dz)
                if d <= rad:
                    w.set(p, BAND if (a - x) % 8 == 0 else PLATE)
                elif d <= rad + 2.2 and dy <= -1:
                    pass
        # a furrow of churned earth heaped either side where it lies
        for s in (-1, 1):
            for k, hgt in ((5, 1), (6, 1), (7, 0)):
                zz = z + s * k
                t = w.top(a, zz)
                if t <= cy + 1:
                    for y in range(t, t + hgt):
                        w.set((a, y, zz), 'coarse_dirt')
    # Clamps every 24 with their lines up out of sight.
    for a, c in zip(xs, sm):
        if (a - x) % 24 != 12 and (a - x) % 24 != -12:
            continue
        cy = int(round(c + 1.2))
        for dy in range(-5, 6):
            for dz in range(-5, 6):
                if 3.2 < math.hypot(dy, dz) <= 4.6:
                    for da in (-1, 0, 1):
                        w.set((a + da, cy + dy, z + dz), BAND)
        for y in range(cy + 5, SKY):
            w.set((a, y, z), 'polished_basalt', axis='y')
            w.set((a + 1, y, z), 'polished_basalt', axis='y')
    # The trim clamp: a house-sized housing round the middle, concrete and bands, the door in its south face.
    c = int(round(sm[half] + 1.2))
    for dx in range(-7, 8):
        for dz in range(-7, 8):
            for dy in range(-6, 9):
                edge = abs(dx) == 7 or abs(dz) == 7 or dy in (-6, 8)
                if not edge:
                    continue
                band = dy in (-6, 8) or abs(dx) == 7 and abs(dz) == 7
                w.set((x + dx, c + dy, z + dz), BAND if band else PW, **({} if band else {'part': 'concrete'}))
    gy = w.top(x, z + 10)
    for dy in range(-1, 4):
        for dx in (-1, 0, 1):
            w.set((x + dx, gy + dy, z + 7), BAND)
    door(w, (x, gy, z + 7), 'south')
    for y in range(c + 9, SKY):
        for a in (-1, 1):
            w.set((x + a * 4, y, z), 'polished_basalt', axis='y')
    return (x, gy, z + 7)


# --- V1 option C: the Footing ---------------------------------------------------------------------------------

def footing(w, x=0, z=0):
    """A foundation for one of the dome's columns, dug and never built on: a stepped pit as wide as a field, at its
    bottom a concrete pad with four anchor bolts as thick as trees and a base plate waiting. Its lines come down out of
    the sky and stop a man's height over the plate. The door is in the pad's side, at the foot of the ramp."""
    gy = int(np.median([w.top(x + a, z + b) for a in (-16, 0, 16) for b in (-16, 0, 16)]))
    floor = gy - 14
    def dig(dx, dz):
        m = max(abs(dx), abs(dz))
        if m > 34:
            return None
        top = w.top(x + dx, z + dz)
        steps = [(18, floor), (23, floor + 5), (28, floor + 10)]
        for lim, fy in steps:
            if m <= lim:
                return fy - top
        if m <= 34:
            return (gy + 1.5 * math.exp(-((m - 31) / 2) ** 2)) - top
    for p in [p for p, s in w.b.items() if abs(p[0] - x) <= 34 and abs(p[2] - z) <= 34 and s[0] in ('oak_log', 'oak_leaves')]:
        w.set(p, None)
    def bench(dx, dz, depth):
        m = max(abs(dx), abs(dz))
        if m > 29:
            return 'grass_block' if depth == 0 else 'dirt' if depth < 4 else 'stone'
        return 'gravel' if depth == 0 and (dx * 7 + dz * 3) % 5 == 0 else 'stone' if depth == 0 else 'stone'
    reshape(w, x, z, 34, dig, bench)
    # the ramp down the south side
    for k in range(0, 20):
        zz = z + 19 + k
        yy = floor + k * 10 // 19
        for dx in range(-2, 3):
            for y in range(yy, yy + 6):
                w.set((x + dx, y, zz), None)
            w.set((x + dx, yy - 1, zz), 'stone_bricks' if dx in (-2, 2) else 'gravel')
    # the pad
    for dx in range(-14, 15):
        for dz in range(-14, 15):
            for dy in range(0, 5):
                inset = 0 if dy < 3 else 2
                if max(abs(dx), abs(dz)) <= 14 - inset:
                    part = 'plinth' if dy == 0 else 'band' if dy == 2 and max(abs(dx), abs(dz)) == 14 else 'concrete'
                    w.set((x + dx, floor + dy, z + dz), PW, part=part)
    top = floor + 5
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            w.set((x + dx, top, z + dz), PLATE)
    for sx in (-7, 7):
        for sz in (-7, 7):
            for dy in range(1, 19):
                for a in (-1, 0, 1):
                    for b in (-1, 0, 1):
                        w.set((x + sx + a, top + dy, z + sz + b), 'iron_block' if dy < 16 else 'chain' if False else 'iron_block')
            for dy in (3, 4):
                for a in range(-2, 3):
                    for b in range(-2, 3):
                        w.set((x + sx + a, top + dy, z + sz + b), BAND)
            # the lines that come down to it and stop short
            for y in range(top + 26, SKY):
                w.set((x + sx, y, z + sz), 'polished_basalt', axis='y')
    door(w, (x, floor + 1, z + 14), 'south')
    w.set((x, floor + 1, z + 15), None)
    return (x, floor + 1, z + 14)


# --- V3: a Blind Main the size of a Main ----------------------------------------------------------------------

def octagon(u, v, half, ch):
    return abs(u) <= half and abs(v) <= half and abs(u) + abs(v) <= 2 * half - ch


def blind_main_full(w, x=0, z=0, cy=None, half=5, length=64):
    """A stretch of real Main (the Mains' own section, 11 across) up on its pylons like any other, capped blind at
    both ends with bolted flanges, going from nowhere to nowhere. Its gauge in the red. The east cap's manway is the
    door, a stair of plate up the last pylon to it. The ground isn't flattened: the pylons stand on what's there."""
    ch = 2
    L = length // 2
    if cy is None:
        cy = max(w.top(x + a, z) for a in range(-L, L + 1, 4)) + half + 6
    for s in range(-L, L + 1):
        for u in range(-half - 2, half + 3):
            for v in range(-half - 2, half + 3):
                p = (x + s, cy + v, z + u)
                inside = octagon(u, v, half, ch)
                shell = inside and not all(octagon(u + a, v + b, half, ch) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                if shell:
                    if s % 8 == 0:
                        w.set(p, BAND)
                    elif v == -half and abs(u) <= 1:
                        w.set(p, 'relicforge:heat_seam')
                    else:
                        w.set(p, PLATE)
                elif s % 48 == 24 % 48 or s in (-24, 24):
                    if octagon(u, v, half + 1, ch) and not inside:
                        w.set(p, BAND)
        if s in (-24, 24):
            gy = w.top(x + s, z)
            for y in range(gy - 2, cy - half - 1):
                for a in (-1, 0, 1):
                    for b in (-1, 0, 1):
                        w.set((x + s + a, y, z + b), BAND if (y - gy) % 6 == 0 else PLATE)
            for a in range(-3, 4):
                for b in range(-3, 4):
                    w.set((x + s + a, gy - 1, z + b), 'polished_blackstone_bricks')
    # blind flanges: a collar two proud and a bolted cap
    for end, sgn in ((-L, -1), (L, 1)):
        for u in range(-half - 3, half + 4):
            for v in range(-half - 3, half + 4):
                if octagon(u, v, half + 2, ch):
                    w.set((x + end + sgn, cy + v, z + u), BAND)
                    if octagon(u, v, half, ch):
                        w.set((x + end + sgn * 2, cy + v, z + u), PLATE if (u + v) % 3 else BAND)
    w.set((x + 12, cy + half - ch, z + half + 1), 'relicforge:main_gauge', facing='south', level='4')
    # the manway in the east cap, and a plate stair up to it
    dp = (x + L + 2, cy - 1, z)
    for dy in range(-1, 2):
        for du in (-1, 0, 1):
            w.set((dp[0] - 1, dp[1] + dy, z + du), None)
    door(w, dp, 'east')
    gy = w.top(dp[0] + 3, z)
    for k in range(0, 60):
        sx = dp[0] + 1 + 0
        y = dp[1] - 1 - k
        zz = z + 2 + k
        if y < w.top(sx, zz) - 1:
            break
        for a in (0, 1, 2):
            w.set((sx + a, y, zz), 'relicforge:mainsteel_plate')
        if k == 0:
            for a in (0, 1, 2):
                for b in (-2, -1, 0, 1):
                    w.set((sx + a, y, z + b + 1), PLATE)
    return dp


def nether_ground(w, half=56, seed=5, base=40):
    from vox import heights
    n = 2 * half + 1
    H = heights(n, seed, base, 9.0)
    for i in range(n):
        for k in range(n):
            x, z = i - half, k - half
            top = int(round(H[i, k]))
            sea = 33
            for y in range(min(top, sea) - 5, max(top, sea)):
                if y < top:
                    k2 = (x * 13 + z * 7 + y) % 9
                    b = 'netherrack' if k2 > 2 or y < top - 1 else 'basalt' if k2 else 'soul_soil'
                    w.set((x, y, z), b, **({'axis': 'y'} if b == 'basalt' else {}))
                else:
                    w.set((x, y, z), 'magma_block' if y == sea - 1 else None)


# --- V4: a knot tied out of real Strands ---------------------------------------------------------------------------

def strand(w, p, axis, room='parkade', binding=False, twist=0):
    w.set(p, 'relicforge:strand_binding' if binding else 'relicforge:strand_bundle', axis=axis, room=room,
          **({} if binding else {'twist': str(twist % 4)}))


def knot(w, x, y, z, size=11.0, width=3, loose=0.75):
    """A trefoil tied in a Strand as thick as the web's own (three across), hanging under an island on its standing
    part; one lobe has come untied and its end trails off over the void, frayed. The door is in the binding where the
    three crossings meet, reached along the loose end."""
    pts = []
    n = 900
    for i in range(n):
        t = i / n * math.tau * loose
        px = math.sin(t) + 2 * math.sin(2 * t)
        pz = math.cos(t) - 2 * math.cos(2 * t)
        py = -math.sin(3 * t)
        pts.append((x + px * size / 2.2, y + py * size / 3.2, z + pz * size / 2.2))
    # the untied end runs out straight and sags
    ex, ey, ez = pts[-1]
    tx, ty, tz = (pts[-1][0] - pts[-8][0], 0, pts[-1][2] - pts[-8][2])
    m = math.hypot(tx, tz)
    tx, tz = tx / m, tz / m
    for k in range(1, 70):
        sag = 6 * math.sin(math.pi * k / 70)
        pts.append((ex + tx * k, ey - sag, ez + tz * k))
    done = set()
    for i, (px, py, pz) in enumerate(pts):
        if i + 1 < len(pts):
            dx, dz = pts[i + 1][0] - px, pts[i + 1][2] - pz
        axis = 'x' if abs(dx) >= abs(dz) else 'z'
        for a in range(width):
            for b in range(width):
                o = a - width // 2
                q = (int(round(px)) + (0 if axis == 'x' else o), int(round(py)) + b - width // 2, int(round(pz)) + (o if axis == 'x' else 0))
                if q in done:
                    continue
                done.add(q)
                strand(w, q, axis, binding=(i // 40) % 7 == 3, twist=i // 6)
    # the standing part up into the island
    sx, sy, sz = pts[0]
    for yy in range(int(sy) + 1, int(sy) + 18):
        for a in range(width):
            for b in range(width):
                w.set((int(sx) + a - 1, yy, int(sz) + b - 1), 'relicforge:strand_bundle', axis='x', room='parkade', twist='0')
    # the binding collar round the standing part over the knot (as KnotPath / UnwovenKnot build it), the door in it
    cx, cy, cz = int(sx), int(sy) + 6, int(sz)
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            for dy in range(-3, 4):
                if max(abs(dx), abs(dz)) == 3 or abs(dy) == 3:
                    strand(w, (cx + dx, cy + dy, cz + dz), 'x', binding=True)
    door(w, (cx + 3, cy - 2, cz), 'east')
    for k in range(1, 6):
        for b in (-1, 0, 1):
            w.set((cx + 3 + k, cy - 3, cz + b), 'purpur_block')


def island(w, x, y, z, r=22, seed=7):
    rng = random.Random(seed)
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            d = math.hypot(dx, dz) / r
            if d > 1:
                continue
            depth = int((1 - d) ** 0.7 * 16) + rng.randrange(2)
            for dy in range(-depth, 2 - int(d * 2)):
                w.set((x + dx, y + dy, z + dz), 'end_stone')
