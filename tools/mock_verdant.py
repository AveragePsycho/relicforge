#!/usr/bin/env python3
"""Mockup of the verdant element (rf94). Run from the repo root:
python3 tools/mock_verdant.py [out_dir]  ->  verdant.gif, verdant_still.png

Uses the software rasteriser in mock_physical_vfx.py. Shapes follow core.visual.VineShape: a verdant bolt
hits a zombie; vines burst out of the turf (throwing chunks of it), twist up its legs and hold it; then they
wither, shedding leaves, and sink back. A second bolt strikes a wheat patch: tendrils arch out of the ground
and the wheat ripens stage by stage.
"""
import math, os, random, sys
import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M
from mock_orbit import body, Chunks, solid

GROW, WITHER, SEG = 6, 10, 10


def reach(age, hold):
    if age <= 0: return 0.0
    if age < GROW: t = age / GROW; return 1 - (1 - t) ** 3
    end = max(GROW, hold)
    if age < end: return 1.0
    return max(0.0, 1 - (age - end) / WITHER)


def wrap(seed, width, height):
    rng = random.Random(seed)
    n = max(4, min(7, round(4 + width * 3)))
    r0 = width * 0.5 + 0.28
    out = []
    for i in range(n):
        a0 = i * math.tau / n + rng.uniform(-0.4, 0.4)
        turn = rng.choice((-1, 1)) * rng.uniform(1.4, 2.6)
        top = height * rng.uniform(0.35, 0.7)
        pts = []
        for k in range(SEG + 1):
            t = k / SEG
            r = r0 * (1 - 0.45 * math.sqrt(t)) + 0.05 * math.sin(t * math.pi)
            a = a0 + turn * t
            pts.append(np.array((math.cos(a) * r, top * t, math.sin(a) * r)))
        out.append((pts, rng.uniform(0.08, 0.12), [k for k in range(2, SEG) if rng.random() < 0.55]))
    return out


def sprout(seed, radius):
    rng = random.Random(seed)
    n = max(4, min(9, round(3 + radius * 1.5)))
    out = []
    for i in range(n):
        a = i * math.tau / n + rng.uniform(-0.3, 0.3)
        fr, rc = radius * rng.uniform(0.1, 0.45), radius * rng.uniform(0.35, 0.65)
        rise = rng.uniform(0.5, 1.0) * min(1.6, 0.6 + radius * 0.25)
        pts = []
        for k in range(SEG + 1):
            t = k / SEG
            r = fr + rc * t; w = math.sin(t * 5 + i) * 0.08
            pts.append(np.array((math.cos(a + w) * r, rise * math.sin(t * math.pi) - 0.05, math.sin(a + w) * r)))
        out.append((pts, rng.uniform(0.06, 0.1), [k for k in range(2, SEG) if rng.random() < 0.4]))
    return out


def draw_strand(r, base, strand, frac, wither):
    pts, thick, leaves = strand
    shown = frac * SEG
    full = int(shown)
    prev = None
    for k in range(min(SEG, full + 1) + 1):
        p = pts[k]
        if k == full + 1:
            p = pts[full] + (pts[k] - pts[full]) * (shown - full)
        d = (pts[k + 1] - pts[k]) if k < SEG else (pts[k] - pts[k - 1])
        d = M.norm(d)
        ref = np.array((1, 0, 0)) if abs(d[1]) > 0.9 else np.array((0, 1, 0))
        u = M.norm(np.cross(d, ref)); v = np.cross(d, u)
        rad = thick * max(0.15, 1 - k / SEG * 0.85) * (0.4 + 0.6 * wither)
        ring = [base + p + (u * math.cos(q) + v * math.sin(q)) * rad for q in (math.pi / 4 + i * math.pi / 2 for i in range(4))]
        if prev is not None:
            for s in range(4):
                n = (s + 1) % 4
                nrm = M.norm((prev[s] + prev[n]) / 2 - (base + pts[k - 1]))
                shade = (0.55 + 0.45 * max(0, nrm[1]) + 0.25 * abs(nrm[0])) * (0.55 + 0.45 * wither)
                r.quad(prev[s], prev[n], ring[n], ring[s], np.full(3, min(1, shade)), 'moss' if s % 2 else 'bark')
        prev = ring
        if k <= full and k in leaves and wither > 0.2:
            side = M.norm(np.cross(d, (0, 1, 0)))
            if k % 2: side = -side
            out = M.norm(side + np.array((0, 0.6, 0)))
            size = 0.3 * wither
            b0 = base + p + side * 0.05
            a, b = b0 + d * size * 0.5, b0 - d * size * 0.5
            r.quad(a, b, b + out * size, a + out * size, np.full(3, 0.95), 'leaf')


def scene(out):
    T = M.TEX
    T['moss'] = solid((0.3, 0.5, 0.2), 0.08, 11); T['bark'] = solid((0.35, 0.25, 0.17), 0.08, 12)
    T['leaf'] = solid((0.42, 0.72, 0.28), 0.06, 13)
    T['skin'] = solid((0.78, 0.6, 0.45)); T['shirt'] = solid((0.2, 0.62, 0.68)); T['pants'] = solid((0.22, 0.24, 0.55))
    T['zskin'] = solid((0.32, 0.55, 0.3), seed=2); T['zshirt'] = solid((0.18, 0.5, 0.55), seed=3); T['zpants'] = solid((0.25, 0.22, 0.5), seed=4)
    T['bolt'] = solid((0.55, 0.95, 0.4), 0.05, 14)
    for s in range(4): T[f'wheat{s}'] = solid((0.35 + s * 0.15, 0.6 - s * 0.03, 0.15), 0.08, 20 + s)
    rng = np.random.default_rng(4)
    chunks = Chunks()
    leaves = []
    caster = np.array((-2.2, 0.0, 0.6))
    zombie = np.array((1.2, 0.0, 2.6))
    wheat_at = np.array((-1.6, 0.0, 4.2))
    wheat = {(int(wheat_at[0]) + dx, int(wheat_at[2]) + dz): 0 for dx in range(-1, 2) for dz in range(-1, 2)}
    hit1, hold = 10, 32
    hit2 = 62
    vines = wrap(5, 0.6, 1.95)
    tendrils = sprout(9, 2.0)
    frames = []
    for f in range(110):
        r = M.R((-0.2, 2.9, -2.2), (0.2, 0.8, 3.0), fov=55)
        M.stage(r, None, skip=set(wheat.keys()))
        # farmland and wheat
        for (x, z), st in wheat.items():
            r.quad((x, 0, z), (x + 1, 0, z), (x + 1, 0, z + 1), (x, 0, z + 1), np.full(3, 0.6), 'dirt')
            h = 0.25 + st * 0.22
            for k in range(3):
                ox = x + 0.25 + k * 0.25
                M.cube_mesh(r, (ox, h / 2, z + 0.5), 1.0, np.diag((0.06, h, 0.06)), f'wheat{st}')
                if st == 3: M.cube_mesh(r, (ox, h + 0.08, z + 0.5), 1.0, np.diag((0.1, 0.2, 0.1)), 'wheat3')
        body(r, caster, 'skin', 'shirt', 'pants', face=-0.8 if f < 50 else -0.1)
        lean = 0.0
        body(r, zombie, 'zskin', 'zshirt', 'zpants', face=math.atan2(caster[0] - zombie[0], -(caster[2] - zombie[2])), lean=lean)
        if f < hit1:  # zombie lurching forward until the vines catch it
            zombie = zombie + M.norm((caster - zombie) * (1, 0, 1)) * 0.05
        # bolts
        for (t0, frm, to) in ((0, caster + (0.4, 1.4, 0.3), zombie + (0, 1.0, 0)), (52, caster + (0.2, 1.4, 0.5), wheat_at + (0, 0.3, 0))):
            if t0 <= f < t0 + 10:
                p = frm + (to - frm) * ((f - t0) / 10)
                M.cube_mesh(r, p, 0.22, M.rot((1, 1, 0), f * 0.5), 'bolt', tint=(1.5, 1.5, 1.5))
        if f == hit1:
            for _ in range(4):
                ang = rng.random() * math.tau
                chunks.add(zombie + (math.cos(ang) * 0.5, 0.1, math.sin(ang) * 0.5), (math.cos(ang) * 0.1, 0.25, math.sin(ang) * 0.1),
                           0.1 + rng.random() * 0.1, ['dirt', 'grass_side'][rng.integers(0, 2)])
        age = f - hit1
        if age > 0:
            fr = reach(age, hold)
            wither = fr if age > max(GROW, hold) else 1.0
            if age == hold:
                for (pts, _, lv) in vines:
                    for k in lv: leaves.append(dict(p=zombie + pts[k], v=np.array((rng.normal() * 0.02, 0.0, rng.normal() * 0.02)), age=0, spin=rng.random() * 6))
            if fr > 0:
                for s in vines: draw_strand(r, zombie, s, fr, wither)
        if f == hit2:
            for _ in range(6):
                ang = rng.random() * math.tau
                chunks.add(wheat_at + (math.cos(ang) * 0.8, 0.1, math.sin(ang) * 0.8), (math.cos(ang) * 0.12, 0.28, math.sin(ang) * 0.12),
                           0.1 + rng.random() * 0.1, ['dirt', 'grass_side'][rng.integers(0, 2)])
        age2 = f - hit2
        if age2 > 0:
            fr = reach(age2, 24)
            wither = fr if age2 > 24 else 1.0
            if fr > 0:
                for s in tendrils: draw_strand(r, wheat_at + (0.5, 0, 0.5), s, fr, wither)
            if age2 in (3, 7, 11):
                for key in wheat:
                    if rng.random() < 0.8: wheat[key] = min(3, wheat[key] + 1)
        for lf in leaves:
            lf['age'] += 1; lf['v'][1] = max(-0.04, lf['v'][1] - 0.004)
            lf['p'] = lf['p'] + lf['v'] + (math.sin(lf['age'] * 0.3 + lf['spin']) * 0.01, 0, 0)
            lf['p'][1] = max(0.02, lf['p'][1])
            if lf['age'] < 40:
                q = lf['p']; s = 0.09
                a = M.rot((0, 1, 0), lf['spin'] + lf['age'] * 0.2) @ M.rot((1, 0, 0), 0.6)
                r.quad(q + a @ (-s, 0, -s), q + a @ (s, 0, -s), q + a @ (s, 0, s), q + a @ (-s, 0, s), np.full(3, 0.9), 'leaf')
        chunks.step_draw(r)
        r.flush()
        frames.append(r.image())
    os.makedirs(out, exist_ok=True)
    M.save_gif(frames, f'{out}/verdant.gif')
    frames[26].save(f'{out}/verdant_still.png')
    frames[80].save(f'{out}/verdant_growth_still.png')


if __name__ == '__main__':
    scene(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/conjured')
