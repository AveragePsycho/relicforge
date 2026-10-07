#!/usr/bin/env python3
"""Mockup of conjured blocks arriving and leaving (rf82). Run from the repo root:
python3 tools/mock_conjured_rise.py [out_dir]  ->  conjured_rise.gif, conjured_rise_still.png

Uses the software rasteriser in mock_physical_vfx.py and the real block textures written by
gen_conjured_blocks.py. Timings follow core.visual.ConjureMotion: each column of the wall shoves up out
of the ground as one piece (back ease-out with a small overshoot), the middle first and rippling outward;
the bottom of each column throws turf chunks and heaves the ground. Later the blocks crack through the
vanilla crack stages and crumble into chunks of themselves; the crystal wall shatters into shards.
"""
import math, os, sys
import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M

ARRIVE, SPREAD, OVERSHOOT, CRACK = 6, 2, 0.08, 60
TEXDIR = 'src/main/resources/assets/relicforge/textures/block/conjured'


def progress(age):
    if age <= 0: return 0.0
    if age >= ARRIVE: return 1.0
    t = age / ARRIVE; s = 1.70158 * OVERSHOOT / 0.1; u = t - 1
    return 1 + u * u * ((s + 1) * u + s)


def tex(name):
    return np.asarray(Image.open(f'{TEXDIR}/{name}.png').convert('RGBA'), float) / 255


def crack_tex(stage):
    """A vanilla-like crack overlay: more cracks per stage."""
    rng = np.random.default_rng(5)
    t = np.zeros((16, 16, 4)); t[..., :3] = 0.08
    paths = []
    for k in range(10):
        x, y, ang = 8 + rng.normal() * 2, 8 + rng.normal() * 2, rng.random() * math.tau
        pts = []
        for s in range(12):
            ang += (rng.random() - 0.5) * 1.1
            x = (x + math.cos(ang)) % 16; y = (y + math.sin(ang)) % 16
            pts.append((int(y), int(x)))
        paths.append(pts)
    for k in range(min(10, stage + 1)):
        for (y, x) in paths[k][: 4 + stage]:
            t[y, x, 3] = 0.85
    return t


def wall_cells(width=7, height=3):
    return [(k, h) for k in range(-(width // 2), width // 2 + 1) for h in range(height)]


def draw_block(r, p, T, glow=None, light=1.0, crack=None, faces=None):
    p = np.asarray(p, float)
    for n, cs in M.CUBE_FACES:
        if n[1] < 0: continue
        if faces is not None and not faces(n): continue
        q = [p + np.array(c) for c in cs]
        r.quad(*q, np.full(3, M.block_shade(np.array(n)) * light), T)
        if glow is not None:
            r.quad(*[x + np.array(n) * 0.003 for x in q], np.ones(3), glow, 1.0, 'alpha')
        if crack is not None:
            r.quad(*[x + np.array(n) * 0.005 for x in q], np.ones(3), crack, 1.0, 'alpha')


def scene(out):
    T = M.TEX
    T['basalt'] = tex('masonry_fire'); T['basalt_glow'] = tex('masonry_fire_glow')
    T['ice'] = tex('crystal_ice')
    for s in range(10): T[f'crack{s}'] = crack_tex(s)
    z_fire, z_ice = 2, -1
    fire = wall_cells(7, 3)
    ice = wall_cells(5, 2)
    rng = np.random.default_rng(3)
    chunks, shards, puffs = [], [], []
    frames = []
    # Timeline: 0..26 rising (fire wall, then ice wall 6 ticks later); 27..36 standing; then a jump to the
    # last three seconds: 37..56 cracking (3 ticks per frame), 57..95 crumbling and settling.
    crumble_at = {}
    for i, (k, h) in enumerate(fire): crumble_at[('f', k, h)] = 58 + rng.integers(0, 14) + abs(k)
    for i, (k, h) in enumerate(ice): crumble_at[('i', k, h)] = 60 + rng.integers(0, 12) + abs(k)
    for f in range(96):
        def lift_of(i, kk):
            # small heave ring around each fire column foot as it starts (1.6 radius, amplitude 0.35)
            best = 0.0
            for (k, z0, delay0) in [(k, z_fire, abs(k) * SPREAD) for k in range(-3, 4)] + \
                                   [(k, z_ice, 6 + abs(k) * SPREAD) for k in range(-2, 3)]:
                d = math.hypot(i + 0.5 - (k + 0.5), kk + 0.5 - (z0 + 0.5))
                if d < 0.8 or d > 1.6: continue
                ph = (f - delay0) - d * 1.4
                if 0 < ph < 6: best = max(best, 0.35 * 0.75 * (1 - 0.6 * d / 1.6) * math.sin(math.pi * ph / 6))
            return best
        r = M.R((6.0, 4.2, -7.5), (0.2, 1.1, 1.2), fov=48)
        M.stage(r, lift_of if f < 30 else None)
        # fire wall
        for (k, h) in fire:
            key = ('f', k, h)
            delay = abs(k) * SPREAD
            if f < 37:
                y = h - 3 * (1 - progress(f - delay))
                if f - delay < 0: continue
                if f - delay == 0 and h == 0:
                    for _ in range(3):
                        ang = rng.random() * math.tau
                        chunks.append(dict(p=np.array((k + 0.5 + math.cos(ang) * 0.45, 0.15, z_fire + 0.5 + math.sin(ang) * 0.45)),
                                           v=np.array((math.cos(ang) * 0.12, 0.25 + rng.random() * 0.15, math.sin(ang) * 0.12)),
                                           M=M.rot(rng.normal(size=3), rng.random() * 6), axis=M.norm(rng.normal(size=3)), w=0.4,
                                           s=0.12 + rng.random() * 0.12, tex=['dirt', 'grass_side'][rng.integers(0, 2)], rest=False))
                    for _ in range(2):
                        puffs.append(dict(p=np.array((k + 0.5 + rng.normal() * 0.5, 0.2, z_fire + 0.5 + rng.normal() * 0.5)),
                                          v=np.array((rng.normal() * 0.03, 0.03, rng.normal() * 0.03)), s=0.45, born=f, spin=rng.random() * 6))
                if y < -0.999: continue
                draw_block(r, (k, y, z_fire), 'basalt', 'basalt_glow')
            elif f < crumble_at[key]:
                stage = -1 if f < 39 else min(9, (f - 39) // 2)
                draw_block(r, (k, h, z_fire), 'basalt', 'basalt_glow', crack=f'crack{stage}' if stage >= 0 else None)
            elif f == crumble_at[key]:
                for _ in range(7):
                    chunks.append(dict(p=np.array((k + 0.5, h + 0.5, z_fire + 0.5)) + rng.normal(size=3) * 0.25,
                                       v=np.array((rng.normal() * 0.06, rng.random() * 0.12, rng.normal() * 0.06)),
                                       M=M.rot(rng.normal(size=3), rng.random() * 6), axis=M.norm(rng.normal(size=3)), w=0.3,
                                       s=0.18 + rng.random() * 0.16, tex='basalt', rest=False))
        # ice wall (crystal)
        cells = set()
        for (k, h) in ice:
            key = ('i', k, h)
            delay = 6 + abs(k) * SPREAD
            if f < 37:
                if f - delay < 0: continue
                y = h - 2 * (1 - progress(f - delay))
                if y < -0.999: continue
                cells.add((k, y, None))
            elif f < crumble_at[key]:
                stage = -1 if f < 39 else min(9, (f - 39) // 2)
                cells.add((k, h, stage))
            elif f == crumble_at[key]:
                for _ in range(9):
                    d = M.norm(rng.normal(size=3))
                    shards.append(dict(p=np.array((k + 0.5, h + 0.5, z_ice + 0.5)) + d * 0.3,
                                       v=np.array((d[0] * 0.12, 0.08 + rng.random() * 0.18, d[2] * 0.12)),
                                       M=M.rot(rng.normal(size=3), rng.random() * 6), axis=M.norm(rng.normal(size=3)), w=0.5,
                                       s=0.12 + rng.random() * 0.14, rest=False, age=0))
        occupied = {(k, round(y)) for (k, y, _) in cells if abs(y - round(y)) < 1e-6}
        for (k, y, stage) in cells:
            def faces(n, k=k, y=y):
                if abs(y - round(y)) > 1e-6: return True
                return (k + n[0], round(y) + n[1]) not in occupied or n[2] != 0
            p = np.asarray((k, y, z_ice), float)
            for n, cs in M.CUBE_FACES:
                if n[1] < 0 or not faces(n): continue
                q = [p + np.array(c) for c in cs]
                r.quad(*q, np.full(3, M.block_shade(np.array(n))), 'ice', 1.0, 'alpha')
                if stage is not None and stage >= 0:
                    r.quad(*[x + np.array(n) * 0.004 for x in q], np.ones(3), f'crack{stage}', 1.0, 'alpha')
        # rubble and shards
        for ch in chunks:
            if not ch['rest']:
                ch['v'][1] -= 0.045; ch['v'] *= 0.98
                ch['p'] = ch['p'] + ch['v']
                ch['M'] = M.rot(ch['axis'], ch['w']) @ ch['M']
                floor = ch['s'] * 0.4
                if ch['p'][1] < floor:
                    ch['p'][1] = floor
                    if abs(ch['v'][1]) < 0.1: ch['rest'] = True; ch['v'][:] = 0
                    else: ch['v'][1] = -ch['v'][1] * 0.35; ch['v'][[0, 2]] *= 0.65; ch['w'] *= 0.55
            M.shadow(r, ch['p'], ch['s'], ch['p'][1])
            M.cube_mesh(r, ch['p'], ch['s'], ch['M'], ch['tex'])
        for sh in shards:
            sh['age'] += 1
            if not sh['rest']:
                sh['v'][1] -= 0.045; sh['p'] = sh['p'] + sh['v']; sh['M'] = M.rot(sh['axis'], sh['w']) @ sh['M']
                if sh['p'][1] < sh['s'] * 0.3:
                    sh['p'][1] = sh['s'] * 0.3
                    if abs(sh['v'][1]) < 0.1: sh['rest'] = True
                    else: sh['v'][1] = -sh['v'][1] * 0.35; sh['v'][[0, 2]] *= 0.65
            s = sh['s'] * (1 if sh['age'] < 18 else max(0, 1 - (sh['age'] - 18) / 12))
            if s > 0.01: M.tetra(r, sh['p'], s, sh['M'], np.array((0.66, 0.85, 0.97)), 0.6)
        for p in puffs:
            age = f - p['born']
            p['p'] = p['p'] + p['v']; p['v'] *= 0.93
            a = 0.5 * max(0, 1 - age / 24)
            if a > 0.02: r.billboard(p['p'], p['s'] * (1 + age / 20), np.array((0.62, 0.56, 0.48)), alpha=a, spin=p['spin'])
        r.flush()
        img = r.image()
        if 37 <= f < 58:
            from PIL import ImageDraw
            ImageDraw.Draw(img).text((8, 8), 'last 3 seconds', fill=(255, 255, 255))
        frames.append(img)
    os.makedirs(out, exist_ok=True)
    M.save_gif(frames, f'{out}/conjured_rise.gif')
    frames[12].save(f'{out}/conjured_rise_still.png')


if __name__ == '__main__':
    scene(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/conjured')
