#!/usr/bin/env python3
"""Mockups of the rf127 batch: python3 tools/mock_rank3.py [out_dir] [scene...] -> undoing.gif, behemoth.gif,
siege.gif, slip_stream.gif (+ stills). Same rasteriser and helpers as mock_rank2.py; numbers follow
core.rank.UndoingCalamity, BehemothCalamity, core.rite.SiegeEngineRite and SlipStreamRite. These show the look and
timing (client.vfx.UndoingFx, RideFx, SiegeFx, SlipFx), not the exact particles.
"""
import math, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M
from mock_orbit import body, Chunks, solid
from mock_rank import spark, zombie


def sepia(r, k):
    lum = (r.col @ np.array((0.3, 0.59, 0.11)))[..., None]
    tone = lum * np.array((1.12, 0.92, 0.66))
    r.col = np.clip(r.col * (1 - k) + tone * k, 0, 1)


def giant(r, feet, s, face=0.0, lean=0.0, arm=0.0, sunk=0.0):
    """A blocky Mutant-sized body, s times a player's size; arm lifts both arms (radians); sunk lowers it."""
    Mf = M.rot((0, 1, 0), face) @ M.rot((1, 0, 0), lean)
    f = np.asarray(feet, float) - (0, sunk, 0)
    def box(off, size, tex, Mx=None):
        Mx = Mf if Mx is None else Mx
        M.cube_mesh(r, f + Mf @ (np.array(off) * s), 1.0, Mx @ np.diag(np.array(size) * s), tex)
    box((-0.16, 0.375, 0), (0.3, 0.75, 0.3), 'gpants'); box((0.16, 0.375, 0), (0.3, 0.75, 0.3), 'gpants')
    box((0, 1.15, 0.05), (0.75, 0.8, 0.42), 'gflesh')
    for side in (-1, 1):
        Ma = Mf @ M.rot((1, 0, 0), -arm)
        hang = Ma @ np.array((0, -0.45, 0)) * s
        M.cube_mesh(r, f + Mf @ (np.array((side * 0.52, 1.45, 0.05)) * s) + hang, 1.0, Ma @ np.diag(np.array((0.3, 0.95, 0.3)) * s), 'gskin')
    box((0, 1.8, -0.08), (0.48, 0.42, 0.48), 'gskin')
    box((0, 1.4, 0.32), (0.35, 0.3, 0.2), 'gflesh')


# --- Undoing -----------------------------------------------------------------------------------

def scene_undoing(frames):
    rng = np.random.default_rng(21)
    house = {(x, y, 3) for x in (-1, 0, 1) for y in (0, 1, 2)} | {(x, 0, 4) for x in (-1, 1)}
    blast_at, unleash, wind = 10, 44, 24
    centre = np.array((0.5, 1.0, 2.6))
    chunks, history = [], []
    gone = set()
    z = dict(p=np.array((2.5, 0, 0.5)), v=np.zeros(3))
    zpath = []
    for f in range(blast_at + 30):
        if f == blast_at:
            for (x, y, zz) in sorted(house):
                if math.dist((x + 0.5, y + 0.5, zz + 0.5), centre) < 2.2:
                    gone.add((x, y, zz))
                    out = M.norm(np.array((x + 0.5, y + 0.5, zz + 0.5)) - centre + rng.normal(0, 0.3, 3))
                    chunks.append(dict(home=(x, y, zz), p=np.array((x + 0.5, y + 0.5, zz + 0.5)), v=out * 0.5 + (0, 0.35, 0),
                                       M=M.rot(rng.normal(size=3), 0), w=rng.uniform(0.2, 0.5), axis=M.norm(rng.normal(size=3))))
            z['v'] = np.array((0.45, 0.4, -0.3))
        for c in chunks:
            c['v'][1] -= 0.045; c['v'] *= 0.98; c['p'] = c['p'] + c['v']
            c['M'] = M.rot(c['axis'], c['w']) @ c['M']
            if c['p'][1] < 0.45: c['p'][1] = 0.45; c['v'][:] = c['v'] * (0.3, -0.3, 0.3); c['w'] *= 0.5
        history.append([(c['p'].copy(), c['M'].copy()) for c in chunks])
        z['v'][1] -= 0.08; z['p'] = z['p'] + z['v']
        if z['p'][1] < 0: z['p'][1] = 0; z['v'][:] = 0
        if f < blast_at: z['p'] = z['p'] + (0, 0, 0.05)
        zpath.append(z['p'].copy())
    total = blast_at + 30
    for f in range(unleash + wind + 20):
        r = M.R((6.5, 4.2, -6.0), (0.3, 1.0, 2.5), fov=58)
        M.stage(r)
        if f < unleash:
            i, gone_now = min(f, total - 1), (f >= blast_at)
        elif f < unleash + wind:
            k = (f - unleash) / wind
            i = int(round((total - 1) - k * (total - 1)))
            gone_now = i >= blast_at
        else:
            i, gone_now = 0, False
        if not gone_now: i = min(i, blast_at - 1)
        for b in sorted(house):
            if gone_now and b in gone: continue
            M.block(r, b, 'cobble', 'cobble')
        if gone_now:
            for (p, Mx) in history[i]: M.cube_mesh(r, p, 0.9, Mx, 'cobble')
        zombie(r, zpath[min(i, total - 1)] if f >= unleash else zpath[min(f, total - 1)], face=3.4, hurt=blast_at <= f < blast_at + 4)
        body(r, (-3.5, 0, -1.5), 'skin', 'shirt', 'pants', face=0.6)
        if blast_at <= f < blast_at + 8:
            k = (f - blast_at) / 8
            spark(r, centre, 4 * (1 - k) + 0.5, (1.0, 0.85, 0.5), 1 - k)
            for j in range(6): r.billboard(centre + rng.normal(0, 1, 3) * k * 2, 1.2, np.full(3, 0.3), 'puff', 0.6 * (1 - k), 'alpha')
        if unleash <= f < unleash + wind:
            k = (f - unleash) / wind
            for j in range(16):
                a = -f * 0.4 - j / 16 * math.tau
                spark(r, centre + (math.cos(a) * 5, 0.3 + (j % 4) * 0.6, math.sin(a) * 5), 0.2, (1.0, 0.85, 0.55), 0.8)
            M.disc(r, (centre[0], 0, centre[2]), 6, (1.0, 0.8, 0.5), 0.12, y=0.03, mode='add', seg=28)
            if gone_now:
                for (p, _) in history[i]:
                    for j in range(2): spark(r, p + rng.normal(0, 0.5, 3), 0.1, (0.9, 0.8, 0.6), 0.7)
        r.flush()
        if unleash <= f < unleash + wind + 6: sepia(r, min(1, (f - unleash) / 4) * (1 - max(0, (f - unleash - wind) / 6)) * 0.8)
        frames.append(r.image())


# --- Behemoth ----------------------------------------------------------------------------------

def scene_behemoth(frames):
    rng = np.random.default_rng(23)
    chunks = Chunks()
    rise, slam1 = 24, 58
    s = 2.3
    pos = np.array((-1.0, 0.0, -2.0))
    zs = [dict(p=np.array(p, float), v=np.zeros(3), hit=-99) for p in ((-2.0, 0, 4.5), (1.0, 0, 5.5), (3.0, 0, 3.8))]
    for f in range(96):
        r = M.R((8.0, 5.5, -7.5), (0.0, 2.0, 2.0), fov=60)
        M.stage(r)
        sunk = max(0.0, 1 - f / rise) * s * 2.1
        if f < 4: sunk = s * 2.1
        if 4 <= f < rise and f % 3 == 0:
            for _ in range(3):
                chunks.add(pos + (rng.uniform(-1.2, 1.2), 0.1, rng.uniform(-1.2, 1.2)), (rng.uniform(-0.2, 0.2), rng.uniform(0.25, 0.45), rng.uniform(-0.2, 0.2)),
                           rng.uniform(0.25, 0.45), rng.choice(['grass_side', 'dirt']))
            r.billboard(pos + (0, 0.5, 0), 3.0, np.array((0.55, 0.5, 0.42)), 'puff', 0.5, 'alpha')
        walking = rise + 6 <= f < slam1 - 6
        if walking: pos = pos + (0.02, 0, 0.08)
        arm = 0.0
        if slam1 - 8 <= f < slam1: arm = 2.6 * (f - (slam1 - 8)) / 8
        elif slam1 <= f < slam1 + 3: arm = 2.6 * (1 - (f - slam1) / 3) + 0.4
        lean = 0.25 if slam1 <= f < slam1 + 6 else 0.0
        if f >= 4: giant(r, pos, s, face=3.14 + 0.0, lean=lean, arm=arm, sunk=sunk)
        rider = pos + (0, 2.1 * s - sunk, -0.15 * s)
        if f < rise: rider = np.array((-1.0, max(0.0, 2.1 * s - sunk), -2.0))
        body(r, rider, 'skin', 'shirt', 'pants', face=3.14, lean=0.2)
        at = pos + (0, 0, 2.5 + 0.6 * s)
        if f == slam1:
            for i in range(14):
                a = i / 14 * math.tau
                chunks.add(at + (math.cos(a) * 2, 0.1, math.sin(a) * 2), (math.cos(a) * 0.25, rng.uniform(0.35, 0.55), math.sin(a) * 0.25),
                           rng.uniform(0.3, 0.5), rng.choice(['grass_side', 'dirt']))
            for zz in zs:
                d = zz['p'] - at; d[1] = 0
                if np.linalg.norm(d) < 4.5:
                    out = M.norm(d + 1e-6); zz['v'] = out * 0.55 + (0, 0.55, 0); zz['hit'] = f
        if slam1 <= f < slam1 + 12:
            k = (f - slam1) / 12
            M.disc(r, at, 0.5 + 4.5 * k, (0.75, 0.55, 1.0), 0.45 * (1 - k), y=0.03, mode='add', seg=30)
            for i in range(8): r.billboard(at + (rng.uniform(-2, 2) * k * 2, 0.4 + k, rng.uniform(-2, 2) * k * 2), 1.4, np.full(3, 0.5), 'puff', 0.5 * (1 - k), 'alpha')
        for zz in zs:
            zz['v'][1] -= 0.08; zz['p'] = zz['p'] + zz['v']
            if zz['p'][1] < 0: zz['p'][1] = 0; zz['v'][:] = 0
            zombie(r, zz['p'], face=3.4, lean=-0.5 if f - zz['hit'] < 10 else 0, hurt=0 <= f - zz['hit'] < 4)
        if f >= 84:
            k = (f - 84) / 12
            for i in range(10): r.billboard(pos + (rng.uniform(-1.5, 1.5), rng.uniform(0, 4) * (1 - k), rng.uniform(-1.5, 1.5)), 1.2, np.full(3, 0.45), 'puff', 0.6, 'alpha')
        chunks.step_draw(r)
        r.flush()
        img = r.image()
        if slam1 <= f < slam1 + 4 or (4 <= f < rise and f % 4 == 0): img = img.rotate(0.8 if f % 2 else -0.8)
        frames.append(img)


# --- Siege engine ------------------------------------------------------------------------------

TREB = [(-1, 0, -1), (-1, 0, 1), (1, 0, -1), (1, 0, 1), (-1, 1, 0), (1, 1, 0), (-1, 2, 0), (1, 2, 0), (0, 2, 0), (0, 1, 1),
        (0, 3, -1), (0, 4, -2)]


def scene_siege(frames):
    rng = np.random.default_rng(29)
    chunks = Chunks()
    base = np.array((-6, 0, -1))
    up_at, fire, flight = 4, 30, 34
    muzzle = base + (0.5, 4.6, 0.5 - 2)
    target = np.array((5.5, 0.0, 5.0))
    d, g = 0.98, 0.045
    S = d * (1 - d ** flight) / (1 - d)
    delta = target - muzzle
    v0 = np.array((delta[0] / S, (delta[1] + g * d / (1 - d) * (flight - S)) / S, delta[2] / S))
    zs = [dict(p=np.array(p, float), v=np.zeros(3), hit=-99) for p in ((4.5, 0, 4.0), (6.5, 0, 5.5), (5.0, 0, 6.5))]
    for f in range(84):
        r = M.R((-2.0, 6.0, -9.5), (0.0, 1.5, 2.5), fov=66)
        M.stage(r)
        for i, (x, y, z) in enumerate(TREB):
            if f < up_at + y * 2 + abs(x): continue
            rise_k = min(1, (f - (up_at + y * 2 + abs(x))) / 4)
            pz = z
            if (x, y, z) in ((0, 3, -1), (0, 4, -2)) and fire <= f < fire + 6:
                # The arm swings over: the cocked-back blocks are drawn swung up and forward.
                k = (f - fire) / 6
                ang = -k * 2.4
                rel = np.array((0, y - 2, z))
                rel = M.rot((1, 0, 0), ang) @ rel
                M.cube_mesh(r, base + (x + 0.5, 2.5, 0.5) + rel, 1.0, M.rot((1, 0, 0), ang), 'stone', tint=(0.8, 0.75, 0.95))
                continue
            M.cube_mesh(r, base + (x + 0.5, y + 0.5 - (1 - rise_k) * (y + 1), pz + 0.5), 1.0, np.eye(3), 'stone', tint=(0.8, 0.75, 0.95))
        body(r, base + (2.6, 0, -0.8), 'skin', 'shirt', 'pants', face=0.4)
        if fire <= f < fire + flight:
            k = f - fire
            Sk = d * (1 - d ** k) / (1 - d) if k > 0 else 0
            p = muzzle + (v0[0] * Sk, v0[1] * Sk - g * d / (1 - d) * (k - Sk), v0[2] * Sk)
            M.cube_mesh(r, p, 1.1, M.rot((1, 0.3, 0), k * 0.3), 'cobble')
            for j in range(4): r.billboard(p - M.norm(v0) * j * 0.6, 0.7, np.full(3, 0.35), 'puff', 0.5 - j * 0.1, 'alpha')
            spark(r, p, 0.6, (0.8, 0.6, 1.0), 0.4)
        if f == fire + flight:
            for i in range(14):
                a = i / 14 * math.tau
                chunks.add(target + (math.cos(a) * 0.8, 0.2, math.sin(a) * 0.8), (math.cos(a) * 0.25, rng.uniform(0.35, 0.6), math.sin(a) * 0.25),
                           rng.uniform(0.3, 0.5), rng.choice(['grass_side', 'dirt', 'cobble']))
            for zz in zs:
                dd = zz['p'] - target; dd[1] = 0
                if np.linalg.norm(dd) < 3.5: zz['v'] = M.norm(dd + 1e-6) * 0.4 + (0, 0.45, 0); zz['hit'] = f
        if fire + flight <= f < fire + flight + 12:
            k = (f - fire - flight) / 12
            spark(r, target + (0, 0.6, 0), 3.5 * (1 - k) + 0.3, (1.0, 0.85, 0.6), 1 - k)
            M.disc(r, target, 0.5 + 4.5 * k, (0.8, 0.6, 1.0), 0.4 * (1 - k), y=0.03, mode='add', seg=28)
            for i in range(6): r.billboard(target + (rng.uniform(-2, 2) * k, 0.6 + 1.5 * k, rng.uniform(-2, 2) * k), 1.5, np.full(3, 0.45), 'puff', 0.55 * (1 - k), 'alpha')
        for zz in zs:
            zz['v'][1] -= 0.08; zz['p'] = zz['p'] + zz['v']
            if zz['p'][1] < 0: zz['p'][1] = 0; zz['v'][:] = 0
            zombie(r, zz['p'], face=3.6, hurt=0 <= f - zz['hit'] < 4)
        chunks.step_draw(r)
        r.flush()
        img = r.image()
        if fire + flight <= f < fire + flight + 4: img = img.rotate(0.7 if f % 2 else -0.7)
        frames.append(img)


# --- Slip Stream -------------------------------------------------------------------------------

def scene_slip(frames):
    rng = np.random.default_rng(31)
    wall = {(x, y, z) for x in range(-2, 3) for y in range(0, 3) for z in (2, 3, 4)}
    start, sink, out_at = 12, 8, 26
    for f in range(64):
        r = M.R((5.5, 3.2, -4.5), (0.0, 1.0, 2.5), fov=60) if f < out_at - 4 else M.R((5.5, 3.2, 11.0), (0.0, 1.0, 5.0), fov=60)
        M.stage(r)
        for b in sorted(wall): M.block(r, b, 'stone', 'stone')
        if f < start: p = np.array((0.5, 0, 0.2 + f * 0.08))
        elif f < start + sink: p = np.array((0.5, 0, 1.2 + (f - start) / sink * 0.9))
        elif f < out_at: p = None
        else: p = np.array((0.5, 0, 5.4 + min(1, (f - out_at) / 10) * 1.2))
        if p is not None: body(r, p, 'skin', 'shirt', 'pants', face=3.14)
        for face_z, t0 in ((2.0, start), (5.0, out_at - 2)):
            if t0 <= f < t0 + 16:
                k = (f - t0) / 16
                for ring in (1, 2, 3):
                    rr = (0.4 + k * 1.2) * ring * 0.6
                    for j in range(20):
                        a = j / 20 * math.tau
                        spark(r, (0.5 + math.cos(a) * rr * 0.7, 1.0 + math.sin(a) * rr, face_z - 0.02 if face_z < 3 else face_z + 0.02),
                              0.24, (0.55, 0.85, 1.0), min(1, (1 - k) * (1.3 - ring * 0.25)))
                for j in range(8):
                    spark(r, (0.5 + rng.uniform(-0.35, 0.35), rng.uniform(0, 1.9), face_z + (-0.05 if face_z < 3 else 0.05)), 0.18, (0.85, 0.95, 1.0), 0.7 * (1 - k))
        r.flush()
        frames.append(r.image())


# --- Twin relics ------------------------------------------------------------------------------

def scene_twin(frames):
    rng = np.random.default_rng(37)
    A, B = np.array((-4.0, 0, 1.0)), np.array((4.0, 0, 3.0))
    hit, swap = 22, 48
    z = dict(p=np.array((-5.5, 0, 3.0)))
    motes = []
    for f in range(80):
        r = M.R((0.0, 4.5, -8.0), (0.0, 1.2, 2.0), fov=60)
        M.stage(r)
        pa, pb = (A, B) if f < swap + 8 else (B, A)
        if not (swap <= f < swap + 8):
            body(r, pa, 'skin', 'shirt', 'pants', face=-0.8)
            body(r, pb, 'skin', 'tshirt', 'pants', face=0.8)
        zombie(r, z['p'], face=2.2, hurt=hit <= f < hit + 4)
        a, b = pa + (0, 1.1, 0), pb + (0, 1.1, 0)
        n = 40
        for i in range(n + 1):
            t = i / n
            p = a + (b - a) * t - (0, math.sin(t * math.pi) * 0.35, 0)
            spark(r, p, 0.09, (0.85, 0.75, 1.0), 0.75)
            if hit <= f < hit + 10 and abs(t - (f - hit) / 10) < 0.08:
                spark(r, p, 0.3, (1.0, 0.8, 1.0), 0.8)
        if f == swap:
            for (src, dst) in ((A, B), (B, A)):
                for i in range(40):
                    p = src + (rng.uniform(-0.35, 0.35), rng.uniform(0, 1.9), rng.uniform(-0.35, 0.35))
                    motes.append(dict(p=p, v=(dst + (0, 1, 0) - p) / 8))
        for m in motes:
            m['p'] = m['p'] + m['v']
            spark(r, m['p'], 0.15, (0.85, 0.75, 1.0), 0.8)
        if f == swap + 8: motes.clear()
        r.flush()
        frames.append(r.image())


def main(out):
    T = M.TEX
    T['skin'] = solid((0.78, 0.6, 0.45)); T['shirt'] = solid((0.2, 0.62, 0.68)); T['pants'] = solid((0.22, 0.24, 0.55))
    T['zskin'] = solid((0.32, 0.55, 0.3), seed=2); T['zshirt'] = solid((0.18, 0.5, 0.55), seed=3); T['zpants'] = solid((0.25, 0.22, 0.5), seed=4)
    T['zhurt'] = solid((0.85, 0.3, 0.3), seed=5)
    T['gskin'] = solid((0.62, 0.55, 0.6), 0.08, seed=6); T['gflesh'] = solid((0.55, 0.2, 0.28), 0.1, seed=7)
    T['gpants'] = solid((0.3, 0.27, 0.32), 0.08, seed=8)
    T['tshirt'] = solid((0.7, 0.3, 0.6), seed=9)
    os.makedirs(out, exist_ok=True)
    only = sys.argv[2:] or ['undoing', 'behemoth', 'siege', 'slip', 'twin']
    stills = {'undoing': 56, 'behemoth': 60, 'siege': 50, 'slip': 15, 'twin': 26}
    names = {'undoing': 'undoing', 'behemoth': 'behemoth', 'siege': 'siege', 'slip': 'slip_stream', 'twin': 'twin_relics'}
    for key in only:
        frames = []
        globals()['scene_' + key](frames)
        M.save_gif(frames, f'{out}/{names[key]}.gif')
        frames[stills[key]].save(f'{out}/{names[key]}_still.png')
        print('wrote', names[key])


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/fabled-mythic')
