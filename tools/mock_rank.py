#!/usr/bin/env python3
"""Mockups of the rf124 Fabled set pieces and Mythic calamities. Run from the repo root:
python3 tools/mock_rank.py [out_dir]  ->  world_stops.gif, starfall.gif, armoury.gif, stasis.gif, inversion.gif (+ stills)

Uses the software rasteriser in mock_physical_vfx.py; numbers follow core.rank and core.rite. These show the look
and timing of each effect (client.vfx.StillTimeFx, StarfallFx, ArmouryFx, InversionFx), not the exact particles.
"""
import math, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M
from mock_orbit import body, Chunks, solid

CAM = ((0.3, 3.6, -6.0), (0.3, 0.8, 2.2))


def project(r, p):
    v = r.view(np.asarray(p, float))
    if v[2] < 0.1: return None
    return M.RW / 2 + v[0] / v[2] * r.F, M.RH / 2 - v[1] / v[2] * r.F, r.F / v[2]


def grade(r, centre, radius, grey, invert=0.0, ripple=None):
    """Stopped time's look as a screen-space mask around a world sphere (StillTimeShader)."""
    pr = project(r, centre)
    if pr is None: return
    cx, cy, scale = pr
    rad = radius * scale
    d = np.hypot(r.px - cx, r.py - cy)
    inside = np.clip((rad - d) / max(2.0, rad * 0.04), 0, 1)
    col = r.col
    lum = (col @ np.array((0.3, 0.59, 0.11)))[..., None]
    g = col * (1 - grey * inside[..., None]) + (lum * np.array((0.92, 0.94, 1.0))) * grey * inside[..., None]
    if invert > 0: g = g * (1 - invert * inside[..., None]) + (1 - g) * invert * inside[..., None]
    rim = np.exp(-((d - rad) / max(3.0, rad * 0.03)) ** 2)[..., None]
    g = np.minimum(1, g + rim * 0.35 * (grey > 0.05))
    if ripple is not None:
        rr = ripple * scale
        ring = np.exp(-((d - rr) / max(4.0, rr * 0.06)) ** 2)[..., None]
        g = np.minimum(1, g + ring * 0.4)
    r.col = g


def spark(r, p, size, color, alpha=1.0):
    r.billboard(p, size, np.asarray(color, float), 'puff', alpha, 'add')


def zombie(r, feet, face=0.0, lean=0.0, hurt=False):
    body(r, feet, 'zhurt' if hurt else 'zskin', 'zshirt', 'zpants', face=face, lean=lean)


def knife(r, p, d, tint=(0.85, 0.88, 0.95)):
    """A thrown blade: a thin box along its heading with a small guard."""
    d = M.norm(np.asarray(d, float))
    side = M.norm(np.cross(d, (0, 1, 0)) if abs(d[1]) < 0.95 else np.cross(d, (1, 0, 0)))
    up = np.cross(side, d)
    Mx = np.stack([side, up, d], 1)
    M.cube_mesh(r, p, 1.0, Mx @ np.diag((0.06, 0.02, 0.55)), 'blade', tint)
    M.cube_mesh(r, p - d * 0.3, 1.0, Mx @ np.diag((0.22, 0.05, 0.05)), 'guard')
    M.cube_mesh(r, p - d * 0.42, 1.0, Mx @ np.diag((0.05, 0.05, 0.18)), 'grip')


# --- The World Stops ---------------------------------------------------------------------------

def scene_world(frames):
    caster = np.array((-3.0, 0.0, 0.4))
    zs = [np.array((1.0, 0, 2.0)), np.array((2.6, 0, 3.4)), np.array((3.6, 0, 1.2))]
    stop, resume = 14, 58
    knives = []
    rng = np.random.default_rng(3)
    for f in range(76):
        r = M.R(*CAM, fov=58)
        M.stage(r)
        stopped = stop <= f < resume
        t_walk = min(f, stop) + max(0, f - resume)
        body(r, caster, 'skin', 'shirt', 'pants', face=-1.2)
        for i, z in enumerate(zs):
            step = np.array((-0.03, 0, -0.01)) * t_walk
            sway = 0.25 * math.sin(t_walk * 0.5 + i) if not stopped else 0.25 * math.sin(stop * 0.5 + i)
            zombie(r, z + step, face=1.6, lean=0.1 * sway, hurt=resume <= f < resume + 4)
        # Knives thrown while time is stopped hang a block and a half out, then all fly on resume.
        if stop + 6 <= f < resume - 8 and (f - stop) % 4 == 2:
            target = zs[len(knives) % 3] + np.array((-0.03, 0, -0.01)) * stop + (0, 1.2 + rng.uniform(-0.3, 0.3), 0)
            start = caster + (0.4, 1.4, 0.1)
            knives.append(dict(a=start, d=M.norm(target - start), dist=np.linalg.norm(target - start), born=f))
        for k in knives:
            age = f - k['born']
            if f < resume: s = min(1.5, age * 0.8)
            else: s = 1.5 + (f - resume) * 1.1
            if s >= k['dist']: continue
            knife(r, k['a'] + k['d'] * s, k['d'])
            if f >= resume: spark(r, k['a'] + k['d'] * (s - 0.4), 0.18, (0.6, 0.6, 0.7), 0.3)
        # A falling sand block that hangs.
        sy = 4.5 - 0.02 * (min(f, stop) + max(0, f - resume)) ** 1.6 * 0.6
        if sy > 0.5: M.block_mesh(r, (1.5, sy, 5.5), np.eye(3), 'sand', 'sand')
        # Dust motes that hang while stopped.
        if stopped:
            for i in range(10):
                p = np.array((-2 + i * 0.6, 0.8 + 0.4 * math.sin(i * 2.1), 1.0 + (i % 3)))
                spark(r, p, 0.05, (0.9, 0.9, 0.95), 0.6)
        r.flush()
        if stopped:
            age = f - stop
            grade(r, caster + (0, 1, 0), 30 * min(1, age / 6) ** 0.5, 0.92 * min(1, age / 4), invert=max(0, 1 - age / 7) * 0.95)
        elif resume <= f < resume + 8:
            c = (f - resume) / 8
            grade(r, caster + (0, 1, 0), 30, 0.92 * (1 - c), ripple=30 * (0.2 + c) * 0.4)
        frames.append(r.image())


# --- Starfall ---------------------------------------------------------------------------------

def scene_starfall(frames):
    caster = np.array((-4.0, 0.0, -0.5))
    at = np.array((2.5, 0.0, 3.5))
    crater = 2.6
    fall_start, impact = 26, 40
    sky = at + np.array((-12, 26, 8))
    chunks = Chunks()
    rng = np.random.default_rng(5)
    holes = set()
    for f in range(90):
        r = M.R((-1.0, 4.4, -6.4), (1.2, 1.4, 3.0), fov=62)
        M.stage(r, skip=holes)
        for (x, z) in holes:
            d = math.hypot(x + 0.5 - at[0], z + 0.5 - at[2])
            depth = max(0.4, 1.6 * (1 - d / crater))
            r.quad((x, -depth, z), (x + 1, -depth, z), (x + 1, -depth, z + 1), (x, -depth, z + 1), np.full(3, 0.3), 'dirt')
            glow = max(0, 1 - (f - impact) / 50)
            if glow > 0: r.quad((x, -depth + 0.01, z), (x + 1, -depth + 0.01, z), (x + 1, -depth + 0.01, z + 1),
                                (x, -depth + 0.01, z + 1), np.array((1.0, 0.45, 0.1)) * glow, alpha=0.6 * glow, mode='add')
        body(r, caster, 'skin', 'shirt', 'pants', face=-0.6)
        zombie(r, at + (0.8, 0, -1.4) if f < impact else at + (2.4, 0.4 * max(0, 1 - (f - impact) / 6), -3.0), face=2.4)
        if f < impact:
            # The mark: a ring that tightens and a star that swells.
            k = f / impact
            M.disc(r, at, crater * (1.2 - 0.3 * k), (1.0, 0.55, 0.2), 0.25 + 0.3 * k, y=0.02, mode='add')
            M.disc(r, at, crater * 0.15, (1.0, 0.85, 0.5), 0.5, y=0.03, mode='add')
        if f < fall_start:
            spark(r, sky, 0.6 + f * 0.05, (1.0, 0.85, 0.6), 0.9)
        elif f < impact:
            k = (f - fall_start) / (impact - fall_start)
            p = sky + (at + (0, 0.8, 0) - sky) * k * k
            for i in range(6):
                ang = f * 0.5 + i
                off = np.array((math.cos(ang * 1.3 + i), math.sin(ang + i * 2), math.sin(ang * 0.7 + i))) * 0.45
                M.cube_mesh(r, p + off, 0.7, M.rot((1, 0.3, 0.2), ang), 'magma' if i % 2 else 'stone',
                            tint=(1.0, 0.9, 0.8), light=1.3)
            back = M.norm(sky - p)
            for i in range(10):
                spark(r, p + back * i * 0.7, 0.9 - i * 0.06, (1.0, 0.5 - i * 0.03, 0.15), 0.8 - i * 0.07)
                r.billboard(p + back * (i * 0.9 + 1.2), 0.6 + i * 0.15, np.full(3, 0.25), 'puff', 0.35, 'alpha')
        elif f == impact:
            for x in range(int(at[0] - crater) - 1, int(at[0] + crater) + 1):
                for z in range(int(at[2] - crater) - 1, int(at[2] + crater) + 1):
                    if math.hypot(x + 0.5 - at[0], z + 0.5 - at[2]) < crater: holes.add((x, z))
            for i in range(46):
                d = M.norm(rng.normal(size=3) * (1, 0.3, 1))
                chunks.add(at + d * 0.8 + (0, 0.3, 0), d * rng.uniform(0.12, 0.35) + (0, rng.uniform(0.25, 0.55), 0),
                           rng.uniform(0.18, 0.4), ['grass_side', 'dirt', 'stone', 'magma'][i % 4])
        if impact <= f < impact + 14:
            k = (f - impact) / 14
            M.disc(r, at, crater * (1 + 4 * k), (1.0, 0.7, 0.4), 0.25 * (1 - k) ** 2, y=0.05, mode='add', seg=24)
            spark(r, at + (0, 1.2, 0), 4.5 * (1 - k) + 0.5, (1.0, 0.8, 0.5), 1 - k)
        if f >= impact:
            for i in range(6):
                h = (f - impact) * 0.12 + i * 0.6
                r.billboard(at + (0.3 * math.sin(i + f * 0.05), h, 0.3 * math.cos(i)), 0.8 + h * 0.3, np.full(3, 0.3), 'puff',
                            max(0, 0.45 - (f - impact) * 0.006), 'alpha')
        chunks.step_draw(r)
        r.flush()
        img = r.image()
        if impact <= f < impact + 3:  # screen shake
            img = img.rotate((f % 2) * 1.2 - 0.6)
        frames.append(img)


# --- Armoury of Ages --------------------------------------------------------------------------

FORMS = [((0.08, 0.02, 1.0), 'blade'), ((0.06, 0.06, 1.5), 'shaft'), ((0.35, 0.12, 0.5), 'blade'), ((0.05, 0.05, 0.8), 'blade')]


def weapon(r, p, d, form, spin=0.0):
    d = M.norm(np.asarray(d, float))
    side = M.norm(np.cross(d, (0, 1, 0)))
    up = np.cross(side, d)
    Mx = M.rot(d, spin) @ np.stack([side, up, d], 1)
    size, tex = FORMS[form % len(FORMS)]
    M.cube_mesh(r, p, 1.0, Mx @ np.diag(size), tex, light=1.2)
    M.cube_mesh(r, p - d * size[2] * 0.5, 1.0, Mx @ np.diag((0.3, 0.06, 0.06)), 'guard')
    M.cube_mesh(r, p - d * (size[2] * 0.5 + 0.12), 1.0, Mx @ np.diag((0.06, 0.06, 0.24)), 'grip')


def scene_armoury(frames):
    caster = np.array((-4.0, 0.0, 1.0))
    target = np.array((2.5, 0.0, 2.0))
    gates = []
    for i in range(6):
        gates.append(caster + np.array((-1.2 + 0.25 * abs(i - 2.5), 2.0 + 1.0 * math.sin(math.pi * i / 5), -2.0 + 0.85 * i)))
    rng = np.random.default_rng(9)
    shots, lodged = [], []
    for f in range(80):
        r = M.R((-1.2, 3.0, -5.2), (-0.8, 1.7, 2.4), fov=72)
        M.stage(r)
        body(r, caster, 'skin', 'shirt', 'pants', face=-1.3)
        zombie(r, target, face=1.7, hurt=any(0 <= f - s['hit'] < 2 for s in shots if s.get('hit')))
        open_k = min(1, f / 8) * (1 if f < 66 else max(0, 1 - (f - 66) / 8))
        for i, g in enumerate(gates):
            rad = 0.55 * open_k
            if rad < 0.02: continue
            for k in range(14):
                ang = k / 14 * math.tau + f * 0.08
                spark(r, g + np.array((0, math.sin(ang), math.cos(ang))) * rad, 0.12, (1.0, 0.8, 0.35), 0.8)
            spark(r, g, rad * 1.2, (1.0, 0.75, 0.3), 0.35)
            r.billboard(g, rad * 0.8, np.array((0.15, 0.08, 0.02)), 'puff', 0.7, 'alpha')
        if 8 <= f < 64 and f % 2 == 0:
            g = gates[rng.integers(len(gates))]
            aim = target + (rng.uniform(-0.8, 0.8), rng.uniform(0.2, 1.8), rng.uniform(-0.8, 0.8))
            shots.append(dict(a=g.copy(), b=aim, born=f, form=int(rng.integers(4)), ticks=int(np.linalg.norm(aim - g) / 1.3) + 1,
                              hit=None))
        for s in shots:
            k = (f - s['born']) / s['ticks']
            d = M.norm(s['b'] - s['a'])
            if k < 1:
                weapon(r, s['a'] + (s['b'] - s['a']) * k, d, s['form'], spin=f * 0.6 if s['form'] == 2 else 0)
                spark(r, s['a'] + (s['b'] - s['a']) * max(0, k - 0.15), 0.12, (1.0, 0.85, 0.5), 0.4)
            elif s['hit'] is None:
                s['hit'] = f
                if s['b'][1] < 0.9 or rng.random() < 0.5:
                    lodged.append(dict(p=np.array((s['b'][0], max(0.35, min(s['b'][1], 0.6)), s['b'][2])) + d * 0.2, d=d, form=s['form'], born=f))
                spark(r, s['b'], 0.5, (1.0, 0.9, 0.7), 0.9)
        for l in lodged:
            if f - l['born'] < 50: weapon(r, l['p'], l['d'] * np.array((1, 1.6, 1)), l['form'])
        r.flush()
        frames.append(r.image())


# --- Stasis field -----------------------------------------------------------------------------

def scene_stasis(frames):
    caster = np.array((-4.0, 0.0, 0.0))
    centre = np.array((2.0, 1.2, 3.0))
    radius = 3.2
    zs = [np.array((1.2, 0, 2.4)), np.array((2.9, 0, 3.6)), np.array((2.0, 0, 1.6))]
    opens, closes = 8, 56
    arrows = []
    for f in range(72):
        r = M.R((-1.6, 3.4, -6.0), (1.2, 1.0, 2.6), fov=60)
        M.stage(r)
        held = opens <= f < closes
        walk = min(f, opens) + max(0, f - closes)
        body(r, caster, 'skin', 'shirt', 'pants', face=-1.25)
        for i, z in enumerate(zs):
            zombie(r, z + np.array((-0.04, 0, -0.01)) * walk, face=1.5, lean=0 if held else 0.15 * math.sin(walk * 0.5 + i),
                   hurt=closes <= f < closes + 4)
        if opens + 4 <= f < closes - 10 and f % 5 == 0:
            tgt = zs[len(arrows) % 3] + (0, 1.3, 0)
            start = caster + (0.4, 1.45, 0.1)
            d = M.norm(tgt - start)
            # It flies until it meets the field's edge, then hangs there.
            a, b, c = d @ d, 2 * d @ (start - centre), (start - centre) @ (start - centre) - radius * radius
            edge = (-b - math.sqrt(max(0, b * b - 4 * a * c))) / (2 * a) + 0.3
            arrows.append(dict(a=start, d=d, edge=edge, dist=np.linalg.norm(tgt - start), born=f))
        for ar in arrows:
            s = min(ar['edge'], (f - ar['born']) * 1.6) if f < closes else ar['edge'] + (f - closes) * 1.4
            if s >= ar['dist']: continue
            knife(r, ar['a'] + ar['d'] * s, ar['d'], tint=(0.75, 0.6, 0.45))
        if held:
            grow = min(1, (f - opens) / 8)
            # The bubble's skin: faint glass with a rim.
            V, F = M.ICO2
            P = [centre + v * radius * (1 - (1 - grow) ** 3) for v in V]
            for a, b, c in F:
                M.shiny(r, (P[a], P[b], P[c]), (0.8, 0.85, 1.0), 0.06, 0.2, fres=0.5)
        r.flush()
        if held:
            grade(r, centre, radius * (1 - (1 - min(1, (f - opens) / 8)) ** 3), 0.9 * min(1, (f - opens) / 4))
        elif closes <= f < closes + 8:
            c = (f - closes) / 8
            grade(r, centre, radius, 0.9 * (1 - c), ripple=radius * (0.2 + c))
        frames.append(r.image())


# --- Inversion -------------------------------------------------------------------------------

def scene_inversion(frames):
    caster = np.array((-4.0, 0.0, 0.5))
    centre = np.array((1.5, 1.5, 4.2))
    radius = 3.6
    down = np.array((0.0, 0.0, 1.0))  # cast looking ahead: everything falls into the back wall
    opens, closes = 8, 58
    rng = np.random.default_rng(11)
    zs = [dict(p=np.array((0.6, 0, 3.2)), v=np.zeros(3), slam=None), dict(p=np.array((2.2, 0, 2.6)), v=np.zeros(3), slam=None)]
    chips = Chunks()
    for f in range(84):
        r = M.R((-2.6, 3.0, -5.0), (1.4, 1.4, 3.6), fov=62)
        M.stage(r)
        # A taller back wall here so there is something to fall onto.
        for x in range(-2, 5):
            for y in range(0, 4):
                M.block(r, (x, y, 7), 'cobble', 'cobble')
        body(r, caster, 'skin', 'shirt', 'pants', face=-0.9)
        inside = opens <= f < closes
        for z in zs:
            if inside:
                z['v'] = z['v'] + down * 0.1
                z['v'][1] = max(z['v'][1], 0.0) + (0.02 if z['p'][1] < 0.6 else -0.01)
                z['v'] *= 0.94
            else:
                z['v'][1] -= 0.08
                z['v'][[0, 2]] *= 0.6
            before = z['v'] @ down
            z['p'] = z['p'] + z['v']
            if z['p'][2] > 6.3:  # the wall
                z['p'][2] = 6.3
                if before > 0.3 and z['slam'] is None: z['slam'] = f
                z['v'][2] = 0
            if z['p'][1] < 0: z['p'][1] = 0; z['v'][1] = 0
            lean = -1.3 * min(1, max(0, (z['p'][2] - 3) / 3)) if inside else 0
            zombie(r, z['p'], face=0.3, lean=lean, hurt=z['slam'] is not None and 0 <= f - z['slam'] < 4)
            if z['slam'] is not None and f - z['slam'] < 12:
                k = (f - z['slam']) / 12
                for i in range(6):
                    ang = i / 6 * math.tau
                    r.billboard(z['p'] + (math.cos(ang) * (0.4 + k), 1.0 + math.sin(ang) * (0.4 + k), -0.3 - k * 0.5), 0.35 + k * 0.4,
                                np.array((0.72, 0.69, 0.63)), 'puff', 0.5 * (1 - k), 'alpha')
        if inside:
            age = f - opens
            grow = min(1, age / 6)
            V, F = M.ICO2
            P = [centre + v * radius * grow for v in V]
            for a, b, c in F:
                M.shiny(r, (P[a], P[b], P[c]), (0.85, 0.8, 1.0), 0.05, 0.2, fres=0.45)
            for i in range(14):
                q = M.norm(rng.normal(size=3)) * radius * rng.random() ** 0.33
                p = centre + q
                for k in range(4):
                    spark(r, p - down * k * 0.15, 0.05, (0.85, 0.8, 1.0), 0.5 - k * 0.1)
            if age < 3 or rng.random() < 0.4:
                for _ in range(5 if age < 3 else 1):
                    x, zc = centre[0] + rng.uniform(-radius, radius) * 0.8, centre[2] + rng.uniform(-radius, radius) * 0.6
                    chips.add((x, 0.1, zc), down * rng.uniform(0.15, 0.3) + (0, 0.12, 0), rng.uniform(0.12, 0.25), 'grass_side')
        # Chips fall the bubble's way while it stands, then drop.
        for ch in chips.items:
            if inside and not ch['rest']:
                ch['v'][1] += 0.045 - 0.004
                ch['v'] = ch['v'] + down * 0.05
                if ch['p'][2] > 6.8: ch['p'][2] = 6.8; ch['v'][2] = -ch['v'][2] * 0.3
        chips.step_draw(r)
        r.flush()
        frames.append(r.image())


def main(out):
    T = M.TEX
    T['skin'] = solid((0.78, 0.6, 0.45)); T['shirt'] = solid((0.2, 0.62, 0.68)); T['pants'] = solid((0.22, 0.24, 0.55))
    T['zskin'] = solid((0.32, 0.55, 0.3), seed=2); T['zshirt'] = solid((0.18, 0.5, 0.55), seed=3); T['zpants'] = solid((0.25, 0.22, 0.5), seed=4)
    T['zhurt'] = solid((0.85, 0.3, 0.3), seed=5)
    T['blade'] = solid((0.86, 0.88, 0.92), 0.03, seed=6); T['guard'] = solid((0.75, 0.6, 0.2), seed=7)
    T['grip'] = solid((0.35, 0.22, 0.12), seed=8); T['shaft'] = solid((0.55, 0.4, 0.25), seed=9)
    T['sand'] = solid((0.86, 0.8, 0.55), 0.05, seed=10); T['magma'] = solid((0.95, 0.45, 0.12), 0.12, seed=11)
    os.makedirs(out, exist_ok=True)
    only = sys.argv[2:] or ['world', 'starfall', 'armoury', 'stasis', 'inversion']
    stills = {'world': 40, 'starfall': 43, 'armoury': 40, 'stasis': 40, 'inversion': 36}
    names = {'world': 'world_stops', 'starfall': 'starfall', 'armoury': 'armoury', 'stasis': 'stasis', 'inversion': 'inversion'}
    for key in only:
        frames = []
        globals()['scene_' + key](frames)
        M.save_gif(frames, f'{out}/{names[key]}.gif')
        frames[stills[key]].save(f'{out}/{names[key]}_still.png')
        print('wrote', names[key])


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/fabled-mythic')
