#!/usr/bin/env python3
"""Mockups of the rf125 Fabled rites and Mythic calamities. Run from the repo root:
python3 tools/mock_rank2.py [out_dir] [scene...]  ->  singularity.gif, fault_line.gif, tidal_wall.gif (rf125),
blight.gif, second_sky.gif (rf126) (+ stills)

Same rasteriser and helpers as mock_rank.py; numbers follow core.rank.SingularityCalamity, core.rite.FaultLineRite
and core.rite.TidalWallRite. These show the look and timing (client.vfx.SingularityFx, FaultFx, TideFx), not the
exact particles.
"""
import math, os, sys
import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
import mock_physical_vfx as M
from mock_orbit import body, Chunks, solid
from mock_rank import spark, zombie


def pit(r, holes, depth, glow=None):
    """Holes in the stage: a floor at -depth and walls wherever the neighbour isn't a hole (you see the far wall)."""
    for (x, z) in holes:
        r.quad((x, -depth, z), (x + 1, -depth, z), (x + 1, -depth, z + 1), (x, -depth, z + 1), np.full(3, 0.3), 'dirt')
        if glow is not None:
            r.quad((x, -depth + 0.02, z), (x + 1, -depth + 0.02, z), (x + 1, -depth + 0.02, z + 1), (x, -depth + 0.02, z + 1),
                   np.asarray(glow, float), alpha=0.5, mode='add')
        for (nx, nz), (ax, az), (bx, bz) in ((((x - 1, z)), (x, z), (x, z + 1)), (((x + 1, z)), (x + 1, z), (x + 1, z + 1)),
                                             (((x, z - 1)), (x, z), (x + 1, z)), (((x, z + 1)), (x, z + 1), (x + 1, z + 1))):
            if (nx, nz) in holes: continue
            for y in range(int(math.ceil(depth))):
                y0, y1 = -y, max(-depth, -y - 1)
                shade = 0.55 - 0.1 * y
                r.quad((ax, y0, az), (bx, y0, bz), (bx, y1, bz), (ax, y1, az), np.full(3, shade), 'dirt' if y < 2 else 'stone')


def sphere(r, c, radius, base, alpha, emissive=0.0, fres=0.3):
    V, F = M.ICO2
    P = [np.asarray(c, float) + v * radius for v in V]
    for a, b, cc in F:
        M.shiny(r, (P[a], P[b], P[cc]), base, alpha, emissive, fres=fres)


# --- Singularity -------------------------------------------------------------------------------

def scene_singularity(frames):
    caster = np.array((-4.5, 0.0, -0.5))
    centre = np.array((1.5, 3.0, 3.5))
    pull, opens, collapse = 9.0, 6, 70
    rng = np.random.default_rng(3)
    chunks = Chunks()
    holes = set()
    zs = [dict(p=np.array(p, float), v=np.zeros(3)) for p in ((-1.0, 0, 2.0), (4.0, 0, 1.8), (3.2, 0, 6.0))]
    for f in range(100):
        r = M.R((-2.4, 3.6, -6.2), (1.4, 2.0, 3.4), fov=64)
        M.stage(r, skip=holes)
        pit(r, holes, 1)
        body(r, caster, 'skin', 'shirt', 'pants', face=-0.5)
        live = opens <= f < collapse
        for z in zs:
            to = centre - (z['p'] + (0, 1, 0))
            d = np.linalg.norm(to)
            if live and d < pull:
                inn = to / d
                around = np.array((-inn[2], 0, inn[0]))
                k = 0.05 + 0.08 * (1 - d / pull)
                if d < 2.2: z['v'] = z['v'] * 0.3 - inn * 0.02
                else: z['v'] = z['v'] + inn * k + around * k * 0.6 + (0, 0.05, 0)
                n = np.linalg.norm(z['v'])
                if n > 0.6: z['v'] *= 0.6 / n
            elif f == collapse:
                out = M.norm(-to)
                z['v'] = out * 0.9 + (0, 0.5, 0)
            else:
                z['v'][1] -= 0.08
                z['v'][[0, 2]] *= 0.85
            z['p'] = z['p'] + z['v']
            if z['p'][1] < 0: z['p'][1] = 0; z['v'][1] = 0
            zombie(r, z['p'], face=0.6, lean=-0.6 if live else 0, hurt=live and np.linalg.norm(to) < 2 and f % 10 < 2)
        if live:
            age = f - opens
            grow = min(1, age / 8) * (1 + 0.15 * (age / (collapse - opens)))
            # The black sphere, a faint coloured skin and the burning accretion ring.
            V, F = M.ICO2
            P = [centre + v * 0.9 * grow for v in V]
            for a, b, c in F: r.tri((P[a], P[b], P[c]), (0.02, 0.0, 0.04))
            sphere(r, centre, 1.15 * grow, (0.6, 0.3, 1.0), 0.06, 0.15, fres=0.9)
            for i in range(26):
                a = f * 0.35 + i / 26 * math.tau
                rr = 1.4 + 0.4 * math.sin(i * 1.7)
                p = centre + (math.cos(a) * rr, math.sin(a) * rr * 0.18, math.sin(a) * rr)
                spark(r, p, 0.18, (1.0, 0.75, 0.45) if i % 3 else (0.8, 0.5, 1.0), 0.9)
            for i in range(10):
                q = centre + M.norm(rng.normal(size=3)) * pull * rng.uniform(0.4, 0.9)
                inn = M.norm(centre - q)
                for k in range(4): spark(r, q + inn * k * 0.25, 0.05, (0.8, 0.7, 1.0), 0.6 - k * 0.12)
            # It tears blocks out of the ground every few ticks.
            if age % 3 == 0 and len(holes) < 24:
                for _ in range(8):
                    a, rr = rng.random() * math.tau, math.sqrt(rng.random()) * pull * 0.5
                    x, z = int(math.floor(centre[0] + math.cos(a) * rr)), int(math.floor(centre[2] + math.sin(a) * rr))
                    if (x, z) in holes or not (-10 <= x < 10 and -6 <= z < 7): continue
                    holes.add((x, z))
                    for i in range(3):
                        chunks.add((x + 0.5 + rng.uniform(-0.2, 0.2), -0.3, z + 0.5), (0, 0.25, 0), rng.uniform(0.3, 0.5),
                                   ['grass_side', 'dirt', 'dirt'][i])
                    break
        for ch in chunks.items:
            if live:
                to = centre - ch['p']
                d = np.linalg.norm(to)
                inn = to / max(d, 1e-3)
                around = M.norm(np.array((-inn[2], 0, inn[0])) + 1e-6)
                k = 0.03 + 0.09 * max(0, 1 - d / pull)
                radial = -(1.8 - d) * 0.12 if d < 1.8 else k
                ch['v'] = (ch['v'] + inn * radial + around * k * 0.9 + (0, 0.045, 0)) * 0.96
                ch['rest'] = False
            elif f == collapse:
                out = M.norm(ch['p'] - centre)
                ch['v'] = out * rng.uniform(0.5, 0.9) + (0, 0.3, 0)
                ch['rest'] = False; ch['age'] = 0
        chunks.step_draw(r)
        if collapse <= f < collapse + 14:
            k = (f - collapse) / 14
            spark(r, centre, 6 * (1 - k) + 0.5, (1.0, 0.9, 1.0), 1 - k)
            M.disc(r, centre - (0, 2.98, 0), 2 + 8 * k, (0.8, 0.6, 1.0), 0.3 * (1 - k) ** 2, y=0.03, mode='add', seg=28)
            for i in range(10):
                h = k * 4
                r.billboard(centre + M.norm(np.array((math.cos(i), 0.3 * math.sin(i * 3), math.sin(i)))) * (1 + h), 0.9 + h * 0.3,
                            np.full(3, 0.25), 'puff', 0.5 * (1 - k), 'alpha')
        r.flush()
        img = r.image()
        if collapse <= f < collapse + 4: img = img.rotate((f % 2) * 1.4 - 0.7)
        frames.append(img)


# --- Fault line ------------------------------------------------------------------------------

def scene_fault(frames):
    caster = np.array((-1.0, 0.0, -4.0))
    length, width, depth = 12, 2, 4
    shut_at = 55
    rng = np.random.default_rng(7)
    chunks = Chunks()
    open_cols = []  # (z index) of crack rows, along +z from the caster
    zs = [dict(p=np.array(p, float), v=np.zeros(3), fell=False) for p in ((-0.5, 0, 1.5), (0.6, 0, 4.0), (-0.2, 0, 6.2))]
    for f in range(90):
        r = M.R((5.0, 4.6, -8.5), (-0.5, -1.4, 3.0), fov=58)
        holes = {(x, z) for z in open_cols for x in (-1, 0)}
        M.stage(r, skip=holes)
        pit(r, holes, depth, glow=(1.0, 0.5, 0.2))
        body(r, caster, 'skin', 'shirt', 'pants', face=0.0)
        # It opens one row a tick, from just ahead of the caster.
        if 4 <= f < 4 + length and f < shut_at:
            z = int(caster[2]) + 2 + (f - 4)
            open_cols.append(z)
            for x in (-1, 0):
                for i in range(2):
                    s = -1 if x < 0 else 1
                    chunks.add((x + 0.5, -0.3, z + 0.5), (s * rng.uniform(0.22, 0.38), rng.uniform(0.3, 0.55), rng.uniform(-0.05, 0.05)),
                               rng.uniform(0.25, 0.45), ['grass_side', 'dirt'][i])
                for i in range(2):
                    r.billboard((x + 0.5, 0.6, z + 0.5), 1.0, np.array((0.6, 0.55, 0.48)), 'puff', 0.5, 'alpha')
        # It grinds shut from the far end back, a row a tick.
        if f >= shut_at and open_cols:
            z = open_cols.pop()
            for i in range(4):
                r.billboard((rng.uniform(-1.2, 1.2), 0.5 + rng.random(), z + 0.5), 1.2, np.array((0.62, 0.56, 0.48)), 'puff', 0.6, 'alpha')
            for zz in zs:
                if zz['fell'] and int(math.floor(zz['p'][2])) == z:
                    zz['p'][1] = 0.1; zz['v'] = np.array((rng.uniform(-0.1, 0.1), 0.5, 0)); zz['fell'] = 'crushed'
        for zz in zs:
            over = int(math.floor(zz['p'][2])) in open_cols and -1.3 < zz['p'][0] < 1.3
            zz['v'][1] -= 0.08
            zz['p'] = zz['p'] + zz['v']
            floor = -depth if over else 0
            if zz['p'][1] < floor: zz['p'][1] = floor; zz['v'][1] = 0; zz['v'][[0, 2]] = 0
            if over and zz['fell'] is False: zz['fell'] = True
            crushed = zz['fell'] == 'crushed' and zz['v'][1] > 0
            zombie(r, zz['p'], face=3.1, hurt=crushed)
        chunks.step_draw(r)
        r.flush()
        img = r.image()
        if (f < 4 + length and f >= 4 and f % 3 == 0) or (shut_at <= f < shut_at + length and f % 2 == 0):
            img = img.rotate(0.5 if f % 2 else -0.5)
        frames.append(img)


# --- Tidal wall ------------------------------------------------------------------------------

def scene_tide(frames):
    caster = np.array((-1.0, 0.0, -2.5))
    width, height, distance, speed, rise = 8.0, 3.0, 11.0, 0.6, 6
    rng = np.random.default_rng(9)
    front = caster[2] - 1.5
    zs = [dict(p=np.array(p, float), carried=False, hit=-99) for p in ((-2.0, 0, 2.0), (1.5, 0, 3.5), (0.0, 0, 5.5))]
    chunks = Chunks()
    broke = None
    for f in range(80):
        r = M.R((7.0, 4.5, -4.5), (-0.5, 0.8, 3.0), fov=62)
        M.stage(r)
        body(r, caster, 'skin', 'shirt', 'pants', face=0.0)
        age = f - 4
        if 0 <= age and broke is None:
            phase = min(1.0, age / rise)
            if age > rise: front += speed
            h = height * phase
            if front - (caster[2] - 1.5) >= distance:
                broke = f
            else:
                # The face: a curling body of water, darker at the base, foam on the crest.
                for i in range(int(width * 3)):
                    x = caster[0] + (i / (width * 3) - 0.5) * width
                    for j in range(4):
                        y = h * (j + 0.5) / 4
                        p = (x + rng.uniform(-0.1, 0.1), y, front + y / height * 0.8)
                        c = np.array((0.15, 0.38, 0.75)) * (0.7 + 0.3 * j / 3)
                        r.billboard(p, 0.75, c, 'puff', 0.85, 'alpha')
                    spark(r, (x, h + 0.1, front + 0.9), 0.25, (0.9, 0.97, 1.0), 0.8)
                    if rng.random() < 0.15:
                        chunks.add((x, h, front + 0.8), (0, 0.15, speed + 0.1), rng.uniform(0.15, 0.25), 'water_glass')
                # Spray thrown forward off the crest.
                for i in range(10):
                    x = caster[0] + rng.uniform(-0.5, 0.5) * width
                    spark(r, (x, h + rng.uniform(0, 0.8), front + 1.0 + rng.random()), 0.12, (0.9, 0.97, 1.0), 0.7)
                for z in zs:
                    if not z['carried'] and abs(z['p'][2] - front) < 0.8 and abs(z['p'][0] - caster[0]) < width / 2 and phase >= 1:
                        z['carried'] = True; z['hit'] = f
                    if z['carried']:
                        z['p'] = np.array((z['p'][0], 0.6, front + 0.5))
        if broke is not None and f - broke < 16:
            k = (f - broke) / 16
            for i in range(30):
                x = caster[0] + (i / 30 - 0.5) * width
                spark(r, (x, height * (1 - k) * 0.8 + 0.2, front + 1 + k * 2.5), 0.3, (0.9, 0.97, 1.0), 1 - k)
                r.billboard((x, max(0.2, height * (1 - k) * 0.5), front + k * 1.5), 0.9, np.array((0.15, 0.38, 0.75)), 'puff',
                            0.7 * (1 - k), 'alpha')
            M.disc(r, (caster[0], 0, front + 1.5), 1 + width * 0.7 * k, (0.7, 0.85, 1.0), 0.3 * (1 - k), y=0.03, mode='add', seg=24)
        if broke is not None:
            for z in zs:
                if z['carried']:
                    z['carried'] = 'dropped'
                if z['p'][1] > 0: z['p'][1] = max(0, z['p'][1] - 0.15)
        for z in zs:
            zombie(r, z['p'], face=3.1, lean=0.5 if z['carried'] is True else 0, hurt=0 <= f - z['hit'] < 4)
        chunks.step_draw(r)
        r.flush()
        frames.append(r.image())


# --- Blight (rf126) --------------------------------------------------------------------------

def scene_blight(frames):
    caster = np.array((-1.0, 0.0, -4.5))
    origin = (0, 2)
    reach, per_tick = 9, 5
    rng = np.random.default_rng(13)
    cells, front = {}, []
    zs = [dict(p=np.array(p, float)) for p in ((2.5, 0, 4.5), (-2.5, 0, 5.5), (4.0, 0, 1.0))]
    look = np.array((0.35, 0.94))  # the caster looks ahead and a little right: the front races that way
    for f in range(90):
        r = M.R((5.5, 5.5, -8.0), (0.5, -0.5, 2.5), fov=60)
        M.stage(r, skip=set(cells))
        for (x, z), born in cells.items():
            k = min(1, (f - born) / 4)
            ending = f >= 70
            if ending and (f - 70) * 6 > len(cells) - list(cells).index((x, z)):
                r.quad((x, 0, z), (x + 1, 0, z), (x + 1, 0, z + 1), (x, 0, z + 1), np.ones(3), 'grass_top')
                continue
            moss = np.array((0.35, 0.55, 0.2)) * (0.6 + 0.4 * k) + np.array((0.0, 0.1, 0.0)) * (1 - k)
            r.quad((x, 0, z), (x + 1, 0, z), (x + 1, 0, z + 1), (x, 0, z + 1), moss, 'grass_top')
            if (x * 7 + z * 3) % 5 == 0 and k >= 1 and not ending:
                M.cube_mesh(r, (x + 0.5, 0.12, z + 0.5), 0.25, M.rot((0, 1, 0), x + z), 'grass_side', tint=(0.4, 0.8, 0.3))
        body(r, caster, 'skin', 'shirt', 'pants', face=0.35)
        if f == 4:
            cells[origin] = f; front.append(origin)
        if 4 < f < 70:
            took = 0
            for _ in range(per_tick * 8):
                if took >= per_tick: break
                fx, fz = front[rng.integers(len(front))]
                dx, dz = [(1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1)][rng.integers(8)]
                ln = math.hypot(dx, dz)
                steer = 1 + 3 * max(0, (dx * look[0] + dz * look[1]) / ln)
                if rng.random() * 4 > steer: continue
                c = (fx + dx, fz + dz)
                if c in cells or math.hypot(c[0] - origin[0], c[1] - origin[1]) > reach or not (-10 <= c[0] < 10 and -6 <= c[1] < 7): continue
                cells[c] = f; front.append(c); took += 1
                for i in range(2):
                    r.billboard((c[0] + 0.5 + rng.uniform(-0.3, 0.3), 0.3, c[1] + 0.5), 0.35, np.array((0.5, 0.85, 0.35)), 'puff', 0.6, 'alpha')
        if f == 4:
            M.disc(r, (origin[0] + 0.5, 0, origin[1] + 0.5), 3, (0.5, 1.0, 0.4), 0.4, y=0.03, mode='add')
        for z in zs:
            on = (int(math.floor(z['p'][0])), int(math.floor(z['p'][2]))) in cells and f < 70
            zombie(r, z['p'], face=3.6, hurt=on and f % 20 < 3)
            if on:
                for i in range(3):
                    spark(r, z['p'] + (rng.uniform(-0.3, 0.3), rng.uniform(0, 0.4), rng.uniform(-0.3, 0.3)), 0.08, (0.5, 0.9, 0.3), 0.7)
        r.flush()
        frames.append(r.image())


# --- Second Sky (rf126) ----------------------------------------------------------------------

def scene_sky(frames):
    caster = np.array((-1.0, 0.0, -1.0))
    rng = np.random.default_rng(17)
    zs = [dict(p=np.array(p, float)) for p in ((3.0, 0, 4.0), (-3.0, 0, 5.0))]
    embers = []
    for f in range(84):
        r = M.R((2.0, 2.6, -7.5), (0.0, 2.6, 3.0), fov=66)
        # The wash over the sky: red-orange, darker at the top, fading in and out.
        k = min(1, max(0, (f - 6) / 20)) * (1 - min(1, max(0, (f - 66) / 16)))
        yy = np.linspace(0, 1, M.RH)[:, None, None]
        top, low = np.array((0.25, 0.04, 0.02)), np.array((0.85, 0.35, 0.1))
        wash = top * (1 - yy) + low * yy
        r.col = r.col * (1 - 0.85 * k) + wash * 0.85 * k
        M.stage(r)
        body(r, caster, 'skin', 'shirt', 'pants', face=0.0)
        for z in zs:
            zombie(r, z['p'], face=3.4, hurt=k > 0.5 and f % 40 < 3)
        if k > 0.05:
            for _ in range(int(14 * k)):
                embers.append(dict(p=np.array((rng.uniform(-9, 9), rng.uniform(7, 10), rng.uniform(-3, 9))), v=np.array((rng.uniform(-0.03, 0.03), -0.12, 0))))
        for e in embers:
            e['p'] = e['p'] + e['v']
        embers[:] = [e for e in embers if e['p'][1] > 0]
        for e in embers:
            spark(r, e['p'], 0.07, (1.0, 0.6, 0.2), 0.9)
        if f == 6:
            spark(r, caster + (0, 1, 0), 3.0, (1.0, 0.6, 0.3), 0.7)
        r.flush()
        img = r.image()
        frames.append(img)


def main(out):
    T = M.TEX
    T['skin'] = solid((0.78, 0.6, 0.45)); T['shirt'] = solid((0.2, 0.62, 0.68)); T['pants'] = solid((0.22, 0.24, 0.55))
    T['zskin'] = solid((0.32, 0.55, 0.3), seed=2); T['zshirt'] = solid((0.18, 0.5, 0.55), seed=3); T['zpants'] = solid((0.25, 0.22, 0.5), seed=4)
    T['zhurt'] = solid((0.85, 0.3, 0.3), seed=5)
    T['water_glass'] = solid((0.45, 0.7, 0.95), 0.05, seed=12)
    os.makedirs(out, exist_ok=True)
    only = sys.argv[2:] or ['singularity', 'fault', 'tide', 'blight', 'sky']
    stills = {'singularity': 50, 'fault': 40, 'tide': 26, 'blight': 60, 'sky': 50}
    names = {'singularity': 'singularity', 'fault': 'fault_line', 'tide': 'tidal_wall', 'blight': 'blight', 'sky': 'second_sky'}
    for key in only:
        frames = []
        globals()['scene_' + key](frames)
        M.save_gif(frames, f'{out}/{names[key]}.gif')
        frames[stills[key]].save(f'{out}/{names[key]}_still.png')
        print('wrote', names[key])


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else '/mnt/project-files/fabled-mythic')
