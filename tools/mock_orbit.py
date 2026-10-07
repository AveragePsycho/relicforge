#!/usr/bin/env python3
"""Mockup of orbiting constructs as real objects (rf89). Run from the repo root:
python3 tools/mock_orbit.py [out_dir]  ->  orbit.gif, orbit_still.png

Uses the software rasteriser in mock_physical_vfx.py and the real conjured block textures. Timings follow
core.conjure.OrbitSpec: earth boulders tear up out of the turf and grind round the caster at 0.11 rad/tick,
batter a zombie away and scrape chips off a cobblestone post they pass through; one is hurled at the back
wall, lobs, and crumbles there. Then a ring of four blades (0.25 rad/tick) cuts the zombie as it comes back.
"""
import math, os, sys
import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M

TEXDIR = 'src/main/resources/assets/relicforge/textures/block/conjured'
ASSEMBLE, ARRIVE, OVERSHOOT = 8, 6, 0.08
CENTRE = np.array((0.5, 0.0, 1.5))
RADIUS = 2.5


def progress(age):
    if age <= 0: return 0.0
    if age >= ARRIVE: return 1.0
    t = age / ARRIVE; s = 1.70158 * OVERSHOOT / 0.1; u = t - 1
    return 1 + u * u * ((s + 1) * u + s)


def solid(rgb, var=0.06, seed=1):
    rng = np.random.default_rng(seed)
    t = np.ones((16, 16, 4)); t[..., :3] = np.clip(np.array(rgb) + rng.normal(0, var, (16, 16, 1)), 0, 1)
    return t


def body(r, feet, skin, shirt, pants, face=0.0, lean=0.0):
    """A blocky figure: legs, torso, arms, head; faces -z (towards the camera) turned by `face` radians."""
    Mf = M.rot((0, 1, 0), face) @ M.rot((1, 0, 0), lean)
    f = np.asarray(feet, float)
    def box(off, size, tex):
        S = np.diag(size)
        M.cube_mesh(r, f + Mf @ np.array(off), 1.0, Mf @ S, tex)
    box((-0.12, 0.375, 0), (0.24, 0.75, 0.24), pants); box((0.12, 0.375, 0), (0.24, 0.75, 0.24), pants)
    box((0, 1.125, 0), (0.5, 0.75, 0.25), shirt)
    box((-0.37, 1.125, 0), (0.24, 0.75, 0.24), skin); box((0.37, 1.125, 0), (0.24, 0.75, 0.24), skin)
    box((0, 1.75, 0), (0.5, 0.5, 0.5), skin)


class Chunks:
    def __init__(self): self.items = []

    def add(self, p, v, s, tex, shard=None):
        rng = np.random.default_rng(len(self.items))
        self.items.append(dict(p=np.array(p, float), v=np.array(v, float), M=M.rot(rng.normal(size=3), rng.random() * 6),
                               axis=M.norm(rng.normal(size=3)), w=0.4, s=s, tex=tex, rest=False, shard=shard, age=0))

    def step_draw(self, r):
        for ch in self.items:
            ch['age'] += 1
            if not ch['rest']:
                ch['v'][1] -= 0.045; ch['v'] *= 0.98
                ch['p'] = ch['p'] + ch['v']
                ch['M'] = M.rot(ch['axis'], ch['w']) @ ch['M']
                floor = ch['s'] * 0.4
                if ch['p'][1] < floor:
                    ch['p'][1] = floor
                    if abs(ch['v'][1]) < 0.1: ch['rest'] = True; ch['v'][:] = 0
                    else: ch['v'][1] = -ch['v'][1] * 0.35; ch['v'][[0, 2]] *= 0.65; ch['w'] *= 0.55
            if ch['age'] > 70: continue
            M.shadow(r, ch['p'], ch['s'], ch['p'][1])
            if ch['shard'] is not None: M.tetra(r, ch['p'], ch['s'], ch['M'], ch['shard'], 0.6)
            else: M.cube_mesh(r, ch['p'], ch['s'], ch['M'], ch['tex'])


def scene(out):
    T = M.TEX
    T['earth'] = np.asarray(Image.open(f'{TEXDIR}/masonry_earth.png').convert('RGBA'), float) / 255
    T['skin'] = solid((0.78, 0.6, 0.45)); T['shirt'] = solid((0.2, 0.62, 0.68)); T['pants'] = solid((0.22, 0.24, 0.55))
    T['zskin'] = solid((0.32, 0.55, 0.3), seed=2); T['zshirt'] = solid((0.18, 0.5, 0.55), seed=3); T['zpants'] = solid((0.25, 0.22, 0.5), seed=4)
    T['blade'] = solid((1.0, 0.62, 0.25), 0.05, 5); T['edge'] = solid((1.0, 0.9, 0.7), 0.03, 6)
    T['hilt'] = solid((0.3, 0.2, 0.15), 0.04, 7); T['guard'] = solid((0.8, 0.65, 0.25), 0.04, 8)
    rng = np.random.default_rng(9)
    chunks = Chunks()
    frames = []
    post = (3, 0, 1)                          # a cobblestone post the boulders grind through
    zombie = np.array((-1.6, 0.0, 3.6)); zv = np.zeros(3)
    loosed_at, loose_from, loose_to, flight = 40, None, np.array((-0.5, 1.2, 7.0)), 9
    for f in range(130):
        r = M.R((0.6, 4.6, -6.2), (0.5, 0.7, 2.2), fov=50)
        blades = f >= 78
        t0 = 78 if blades else 0
        age = f - t0
        # ground heave under each boulder as it tears up
        def lift(i, k):
            if blades or age > 12: return 0.0
            best = 0.0
            for j in range(3):
                a = 0.11 * ASSEMBLE + j * math.tau / 3
                gx, gz = CENTRE[0] + math.cos(a) * RADIUS * 0.6, CENTRE[2] + math.sin(a) * RADIUS * 0.6
                d = math.hypot(i + 0.5 - gx, k + 0.5 - gz)
                if 0.4 < d < 1.2 and 0 < age < 7: best = max(best, 0.25 * math.sin(math.pi * age / 7) * (1 - d / 1.2))
            return best
        M.stage(r, lift)
        M.block(r, post, 'cobble', 'cobble')
        body(r, CENTRE, 'skin', 'shirt', 'pants', face=0.3)
        # zombie walks in, is knocked away, walks back
        to_c = (CENTRE - zombie) * np.array((1, 0, 1)); dist = np.linalg.norm(to_c)
        if dist > 1.0: zombie = zombie + to_c / dist * 0.045
        zombie = zombie + zv; zv *= 0.8
        if zombie[1] > 0: zv[1] -= 0.05
        zombie[1] = max(0.0, zombie[1])
        body(r, zombie, 'zskin', 'zshirt', 'zpants', face=math.atan2(to_c[0], -to_c[2]) if dist > 1e-3 else 0, lean=0.1)
        if not blades:
            count, speed = 3, 0.11
            for j in range(count):
                if loose_from is not None and j == 0 and loosed_at <= f: continue
                a = speed * f + j * math.tau / count
                p = progress(age * ARRIVE / ASSEMBLE)
                y = -0.6 + (0.9 + 0.12 * math.sin(f * 0.09 + j * 1.7) + 0.6) * p
                rad = RADIUS * (0.6 + 0.4 * p)
                c = CENTRE + np.array((math.cos(a) * rad, y, math.sin(a) * rad))
                if age == 0:
                    for _ in range(3):
                        ang = rng.random() * math.tau
                        chunks.add(c * (1, 0, 1) + (math.cos(ang) * 0.4, 0.1, math.sin(ang) * 0.4),
                                   (math.cos(ang) * 0.1, 0.25 + rng.random() * 0.15, math.sin(ang) * 0.1), 0.1 + rng.random() * 0.12,
                                   ['dirt', 'grass_side'][rng.integers(0, 2)])
                Mr = M.rot((0, 0, 1), f * 0.12 + j) @ M.rot((1, 0, 0), f * 0.07)
                M.shadow(r, c, 0.62, c[1])
                M.cube_mesh(r, c, 0.62, Mr, 'earth')
                along = np.array((-math.sin(a), 0, math.cos(a)))
                # scraping the post
                if f % 2 == 0 and post[0] <= c[0] < post[0] + 1 and post[2] <= c[2] < post[2] + 1 and 0 <= c[1] < 1:
                    chunks.add(c - along * 0.2, -along * 0.12 + (rng.normal() * 0.05, 0.16, rng.normal() * 0.05), 0.08 + rng.random() * 0.06, 'cobble')
                # battering the zombie
                zc = zombie + (0, 1, 0)
                if np.linalg.norm((c - zc) * (1, 0.6, 1)) < 1.0 and zv @ zv < 0.01:
                    away = M.norm((zombie - CENTRE) * (1, 0, 1))
                    zv = (away * 0.6 + along * 0.4) * 0.5 + np.array((0, 0.25, 0))
                    for _ in range(3):
                        chunks.add(c, along * 0.1 + (rng.normal() * 0.06, 0.15, rng.normal() * 0.06), 0.1 + rng.random() * 0.08, 'earth')
                if j == 0 and f == loosed_at - 1: loose_from = c.copy()
            # the hurled one: lobs to the back wall and crumbles
            if loose_from is not None and loosed_at <= f < loosed_at + flight:
                t = (f - loosed_at) / flight
                c = loose_from + (loose_to - loose_from) * t + np.array((0, 0.6 * 4 * t * (1 - t), 0))
                M.cube_mesh(r, c, 0.62, M.rot((1, 0, 0), f * 0.3), 'earth')
            if f == loosed_at + flight:
                for _ in range(7):
                    chunks.add(loose_to + rng.normal(size=3) * 0.25, (rng.normal() * 0.1, 0.1 + rng.random() * 0.15, -0.1 + rng.normal() * 0.05),
                               0.16 + rng.random() * 0.16, 'earth')
                for _ in range(3):
                    chunks.add(loose_to + (0, 0, -0.1), (rng.normal() * 0.08, 0.15, -0.15), 0.08 + rng.random() * 0.1, 'cobble')
            if f == 77:  # switched off: the stones fall with the speed they had and break
                for j in range(1, 3):
                    a = 0.11 * f + j * math.tau / 3
                    c = CENTRE + np.array((math.cos(a) * RADIUS, 0.9, math.sin(a) * RADIUS))
                    along = np.array((-math.sin(a), 0, math.cos(a))) * 0.11 * RADIUS
                    for _ in range(4):
                        chunks.add(c + rng.normal(size=3) * 0.2, along + (0, rng.random() * 0.08, 0), 0.16 + rng.random() * 0.14, 'earth')
        else:
            count, speed = 4, 0.25
            for j in range(count):
                a = speed * f + j * math.tau / count
                g = min(1.0, max(0.05, age / ASSEMBLE))
                c = CENTRE + np.array((math.cos(a) * RADIUS, 1.05 + 0.08 * math.sin(f * 0.09 + j * 1.7), math.sin(a) * RADIUS))
                R = np.array((math.cos(a), 0, math.sin(a))); Tn = np.array((-math.sin(a), 0, math.cos(a)))
                # flat blade, edge out: length along R, width along T, thin vertically, tipped 15 degrees
                tilt = M.rot(R, 0.26)
                frame = tilt @ np.column_stack((R, np.array((0, 1, 0)), Tn))
                def part(off, size, tex, glow=1.0):
                    M.cube_mesh(r, c + frame @ np.array(off) * g, 1.0, frame @ np.diag(np.array(size) * g), tex, tint=(glow,) * 3)
                part((-0.55, 0, 0), (0.35, 0.06, 0.09), 'hilt')
                part((-0.36, 0, 0), (0.06, 0.08, 0.36), 'guard')
                part((0.15, 0, 0), (1.0, 0.05, 0.3), 'blade', 1.6)
                part((0.15, 0, 0.16), (0.95, 0.04, 0.05), 'edge', 1.6)
                M.shadow(r, c, 0.5, c[1])
                zc = zombie + (0, 1, 0)
                if np.linalg.norm((c - zc) * (1, 0.6, 1)) < 0.8 and f % 3 == 0:
                    for _ in range(4):
                        chunks.add(c, Tn * 0.15 + rng.normal(size=3) * 0.08 + (0, 0.1, 0), 0.05, None, shard=np.array((1.0, 0.85, 0.5)))
                    zv = zv + M.norm((zombie - CENTRE) * (1, 0, 1)) * 0.08
        chunks.step_draw(r)
        r.flush()
        frames.append(r.image())
    os.makedirs(out, exist_ok=True)
    M.save_gif(frames, f'{out}/orbit.gif')
    frames[30].save(f'{out}/orbit_still.png')
    frames[46].save(f'{out}/orbit_hurl_still.png')
    frames[100].save(f'{out}/orbit_blades_still.png')


if __name__ == '__main__':
    scene(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/conjured')
