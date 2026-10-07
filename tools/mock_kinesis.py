#!/usr/bin/env python3
"""Mockup of element kinesis (rf99). Run from the repo root:
python3 tools/mock_kinesis.py [out_dir]  ->  kinesis.gif, kinesis_earth_still.png, kinesis_water_still.png

Uses the software rasteriser in mock_physical_vfx.py; shapes follow core.visual.KinesisShape and numbers
core.kinesis.KinesisRules. Earth: holding the cast tears blocks out of the ground one by one; each flies on an
arc into a grinding clump in front of the caster; letting go hurls it at a zombie, where it bursts into rubble;
a few seconds later the holes grind back up. Water: gouts rise out of a pond into a wobbling ball, then a
sneaking release cracks it as a whip across two zombies and the pond fills back in.
"""
import math, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M
from mock_orbit import body, Chunks, solid

PULL = 10
GOLDEN = math.pi * (3 - math.sqrt(5))


def radius(volume):
    return 0.25 + 0.5 * volume ** (1 / 3)


def chunks(seed, n):
    rng = np.random.default_rng(seed)
    out = []
    for i in range(n):
        if i == 0:
            off = np.zeros(3)
        else:
            y = 1 - 2 * (i - 0.5) / max(1, n - 1)
            rr = math.sqrt(max(0, 1 - y * y)); a = GOLDEN * i
            d = 0.55 + rng.uniform(-0.08, 0.12)
            off = np.array((math.cos(a) * rr * d, y * d, math.sin(a) * rr * d))
        out.append(dict(off=off, scale=(0.8 if i == 0 else 0.5) + rng.uniform(0, 0.2), axis=M.norm(rng.normal(size=3)),
                        spin=rng.choice((-1, 1)) * rng.uniform(0.02, 0.06)))
    return out


def pull(a, b, t, lift):
    k = min(1, max(0, t)); s = k * k * (3 - 2 * k)
    return a + (b - a) * s + np.array((0, lift * 4 * k * (1 - k), 0))


def lash(t, reach, half, n=24):
    out = min(1, t * 3)
    pts = []
    for k in range(n):
        s = k / (n - 1)
        lag = min(1, max(0, t * 1.25 - 0.25 * s)); e = lag * lag * (3 - 2 * lag)
        a = -half + 2 * half * e
        d = reach * s * out
        sag = -0.35 * s * s * reach / 6 + 0.12 * math.sin(s * math.pi * 2 + t * 9) * s
        pts.append(np.array((math.cos(a) * d, sag, math.sin(a) * d)))
    return pts


def hole(r, x, z, fill=0.0):
    """An empty block cell in the ground: dark sides and a dirt floor (fill lifts a block back up into it)."""
    r.quad((x, -1, z), (x + 1, -1, z), (x + 1, -1, z + 1), (x, -1, z + 1), np.full(3, 0.35), 'dirt')
    for (a, b) in (((x, z), (x + 1, z)), ((x + 1, z), (x + 1, z + 1)), ((x + 1, z + 1), (x, z + 1)), ((x, z + 1), (x, z))):
        r.quad((a[0], 0, a[1]), (b[0], 0, b[1]), (b[0], -1, b[1]), (a[0], -1, a[1]), np.full(3, 0.45), 'dirt')
    if fill > 0:
        M.block_mesh(r, (x + 0.5, -0.5 - (1 - fill) * 0.9, z + 0.5), np.eye(3), 'grass_top', 'grass_side')


def clump(r, center, vol, t, seed, texes):
    rad = radius(vol)
    n = max(1, min(16, round(vol * 1.5)))
    roll = M.rot((0, 1, 0), t * 0.04) @ M.rot((1, 0, 0), math.sin(t * 0.05) * 0.3)
    M.shadow(r, center, rad, center[1])
    for i, c in enumerate(chunks(seed, n)):
        own = roll @ M.rot(c['axis'], c['spin'] * t * 4)
        p = center + roll @ (c['off'] * rad)
        tex = texes[i % len(texes)]
        M.cube_mesh(r, p, c['scale'] * rad, own, tex[1] if i % 2 else tex[0])


def scene_earth(frames, rng):
    caster = np.array((-3.0, 0.0, 0.2))
    zombie = np.array((3.2, 0.0, 2.6))
    cells = [(-1, 1), (0, 1), (-1, 2), (0, 2), (-2, 2), (1, 1), (-1, 3), (0, 3)]
    taken, chunk_list = {}, Chunks()
    pulls = []
    vol, mass = 0.0, None
    hurl_at, land_at = 52, None
    flight = None
    for f in range(100):
        r = M.R((-0.4, 3.4, -4.6), (0.4, 0.9, 2.2), fov=58)
        M.stage(r, None, skip=set(taken.keys()))
        hold = caster + (1.9, 1.55, 0.7)
        # pulses: one block torn up every 5 ticks
        if 4 <= f < 44 and f % 5 == 4 and len(taken) < len(cells):
            cx, cz = cells[len(taken)]
            taken[(cx, cz)] = f
            pulls.append(dict(p=np.array((cx + 0.5, -0.5, cz + 0.5)), born=f, axis=M.norm(rng.normal(size=3))))
            for _ in range(3):
                ang = rng.random() * math.tau
                chunk_list.add((cx + 0.5 + math.cos(ang) * 0.4, 0.15, cz + 0.5 + math.sin(ang) * 0.4),
                               (math.cos(ang) * 0.06, 0.2, math.sin(ang) * 0.06), 0.1 + rng.random() * 0.08, 'dirt')
        for (cx, cz), born in taken.items():
            back = 82 + 2 * list(taken).index((cx, cz))
            fill = min(1, max(0, (f - back) / 6))
            if fill < 1: hole(r, cx, cz, fill)
        for p in list(pulls):
            t = (f - p['born']) / PULL
            if t >= 1:
                vol += 1; pulls.remove(p); continue
            at = pull(p['p'], hold, t, 1.2)
            s = 0.95 + (0.5 - 0.95) * t
            M.cube_mesh(r, at, s, M.rot(p['axis'], f * 0.25), 'grass_side')
        body(r, caster, 'skin', 'shirt', 'pants', face=-0.9)
        zfeet = zombie
        if land_at is not None and f >= land_at:
            k = min(1, (f - land_at) / 8)
            zfeet = zombie + np.array((0.9, 0, 0.5)) * k
        body(r, zfeet, 'zskin', 'zshirt', 'zpants', face=math.atan2(caster[0] - zombie[0], -(caster[2] - zombie[2])),
             lean=-0.5 * (1 if land_at is not None and land_at <= f < land_at + 6 else 0))
        texes = [('grass_side', 'dirt'), ('dirt', 'grass_side')]
        if f < hurl_at:
            if vol > 0: clump(r, hold + (0, math.sin(f * 0.15) * 0.04, 0), vol, f, 3, texes)
        elif flight is None:
            ticks = max(3, math.ceil(np.linalg.norm(zombie + (0, 1, 0) - hold) / 1.4))
            flight = (hold.copy(), zombie + np.array((0, 1.0, 0)), f, ticks, vol)
            land_at = f + ticks
        if flight and f < land_at:
            a, b, t0, ticks, v = flight
            t = (f - t0) / ticks
            at = a + (b - a) * t + np.array((0, 0.05 * np.linalg.norm(b - a) * 4 * t * (1 - t), 0))
            clump(r, at, v, f * 2.5, 3, texes)
        if land_at is not None and f == land_at:
            a, b, t0, ticks, v = flight
            for i in range(4 + round(v * 2)):
                d = M.norm(rng.normal(size=3) * (1, 0.4, 1) + M.norm(b - a) * 0.6)
                chunk_list.add(b + d * 0.3, d * (0.12 + rng.random() * 0.15) + (0, 0.18 + rng.random() * 0.12, 0),
                               0.2 + rng.random() * 0.25, ['grass_side', 'dirt'][i % 2])
        chunk_list.step_draw(r)
        r.flush()
        frames.append(r.image())


def scene_water(frames, rng):
    water = np.array((0.24, 0.5, 0.88))
    caster = np.array((-3.0, 0.0, 0.0))
    zombies = [np.array((1.6, 0.0, 1.0)), np.array((2.0, 0.0, 3.0))]
    pond = [(x, z) for x in range(-2, 1) for z in range(3, 6)]
    drained, gouts, drops = {}, [], []
    vol = 0.0
    crack, refill = 44, 70
    for f in range(96):
        r = M.R((-0.6, 3.6, -4.4), (0.2, 0.9, 2.6), fov=58)
        M.stage(r, None, skip=set(pond))
        hold = caster + (1.9, 1.55, 0.8)
        for i, (x, z) in enumerate(pond):
            empty = (x, z) in drained and not (f >= refill + i * 2)
            r.quad((x, -0.9, z), (x + 1, -0.9, z), (x + 1, -0.9, z + 1), (x, -0.9, z + 1), np.full(3, 0.45), 'dirt')
            if not empty:
                y = -0.12
                M.shiny(r, ((x, y, z), (x + 1, y, z), (x + 1, y, z + 1)), water, 0.7, 0.1, fres=0.5)
                M.shiny(r, ((x, y, z), (x + 1, y, z + 1), (x, y, z + 1)), water, 0.7, 0.1, fres=0.5)
        if 3 <= f < 38 and f % 5 == 3:
            for _ in range(2):
                cell = pond[len(drained) % len(pond)]
                drained[cell] = f
                gouts.append(dict(p=np.array((cell[0] + 0.5, 0.0, cell[1] + 0.5)), born=f))
        for g in list(gouts):
            t = (f - g['born']) / PULL
            if t >= 1.3:
                vol += 1; gouts.remove(g); continue
            for i in range(4):
                tt = t - i * 0.08
                if 0 <= tt <= 1:
                    at = pull(g['p'], hold, tt, 0.9)
                    M.blob(r, at, 0.2 - i * 0.035, M.norm(hold - g['p']) * 0.6, f, water, 0.8, M.ICO1, seed=i)
        body(r, caster, 'skin', 'shirt', 'pants', face=-1.0)
        pushed = f >= crack + 5
        for i, z0 in enumerate(zombies):
            shove = np.array((0.4, 0, -1.0)) * min(1, (f - crack - 5) / 6) if pushed else 0
            body(r, z0 + shove, 'zskin', 'zshirt', 'zpants', face=math.atan2(caster[0] - z0[0], -(caster[2] - z0[2])))
        if f < crack:
            if vol > 0:
                rad = radius(vol)
                M.shadow(r, hold, rad, hold[1])
                M.blob(r, hold + (0, math.sin(f * 0.15) * 0.04, 0), rad, np.zeros(3), f, water, 0.78)
                if f % 3 == 0:
                    drops.append(dict(p=hold + (rng.normal() * rad * 0.3, -rad * 0.8, rng.normal() * rad * 0.3), v=np.array((0, -0.02, 0)), s=0.06))
        elif f < crack + 9:
            t = (f - crack) / 8
            fill = min(1, vol / 9)
            reach = 3 + 4 * fill
            origin = caster + (0, 1.1, 0)
            ahead = M.norm(np.array((1.0, 0, 0.45)))
            right = np.array((-ahead[2], 0, ahead[0]))
            pts = lash(min(1, t), reach, math.radians(70))
            thick = 0.16 + 0.025 * reach
            for k, p in enumerate(pts):
                s = k / (len(pts) - 1)
                at = origin + ahead * p[0] + right * p[2] + (0, p[1], 0)
                nxt = pts[min(k + 1, len(pts) - 1)] if k + 1 < len(pts) else 2 * p - pts[k - 1]
                along = ahead * (nxt[0] - p[0]) + right * (nxt[2] - p[2]) + (0, nxt[1] - p[1], 0)
                M.blob(r, at, thick * (1 - 0.6 * s), M.norm(along) * 0.9, f + k, water, 0.8, M.ICO1 if s > 0.7 else M.ICO2, seed=k)
                if t >= 0.4 and k >= 7 and k % 2 == 0:
                    drops.append(dict(p=at, v=right * 0.15 + ahead * 0.05 + (0, 0.06, 0), s=0.06 + rng.random() * 0.05))
        alive = []
        for d in drops:
            d['v'] = d['v'] + (0, -0.04, 0); d['p'] = d['p'] + d['v']
            if d['p'][1] < 0.03: continue
            alive.append(d)
            M.blob(r, d['p'], d['s'], d['v'], f, water, 0.85, M.ICO1, seed=1)
        drops = alive
        r.flush()
        frames.append(r.image())


def main(out):
    T = M.TEX
    T['skin'] = solid((0.78, 0.6, 0.45)); T['shirt'] = solid((0.2, 0.62, 0.68)); T['pants'] = solid((0.22, 0.24, 0.55))
    T['zskin'] = solid((0.32, 0.55, 0.3), seed=2); T['zshirt'] = solid((0.18, 0.5, 0.55), seed=3); T['zpants'] = solid((0.25, 0.22, 0.5), seed=4)
    rng = np.random.default_rng(7)
    earth, water = [], []
    scene_earth(earth, rng)
    scene_water(water, rng)
    os.makedirs(out, exist_ok=True)
    M.save_gif(earth + water, f'{out}/kinesis.gif')
    earth[40].save(f'{out}/kinesis_earth_still.png')
    water[47].save(f'{out}/kinesis_water_still.png')


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/conjured')
