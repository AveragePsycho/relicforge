#!/usr/bin/env python3
"""Mockup of the rf200 shot deliveries: python3 tools/mock_shots.py [out_dir] -> shots.gif (+ shots.png).

Six panels, one per new shot delivery, simulated tick by tick with the numbers in core.axis.DefaultAxisPool and the
rules in entity.RelicProjectile (speed and gravity per tick, drag, bounces mirrored in the surface and slowed, a
creature passed costs falloff, fragments thrown in a ring round the burst's normal). Side views except the
scattershot, which is seen from above. It shows paths and timing, not the in-game particles.
"""
import math, os, random, sys
from PIL import Image, ImageDraw

W, H = 1080, 640
COLS, ROWS = 3, 2
PW, PH = W // COLS, H // ROWS
SCALE = 11  # pixels per block
FRAMES = 80

BG = (22, 20, 28)
GROUND = (70, 62, 52)
WALL = (90, 80, 66)
MOB = (88, 140, 88)
MOB_HIT = (230, 90, 70)
TEXT = (225, 220, 210)
DIM = (130, 125, 120)


def P(panel, x, y):
    """Block coordinates (x right, y up, ground at 0) to pixels in a panel."""
    c, r = panel % COLS, panel // COLS
    return c * PW + 24 + x * SCALE, r * PH + PH - 40 - y * SCALE


class Shot:
    def __init__(self, pos, vel, gravity=0.0, drag=0.99, colour=(255, 200, 90), r=3):
        self.pos, self.vel = list(pos), list(vel)
        self.g, self.drag, self.colour, self.r = gravity, drag, colour, r
        self.trail, self.alive = [], True

    def step(self):
        self.trail.append(tuple(self.pos))
        self.trail = self.trail[-9:]
        self.pos[0] += self.vel[0]
        self.pos[1] += self.vel[1]
        self.vel = [self.vel[0] * self.drag, self.vel[1] * self.drag - self.g]


def mob(x, w=0.6, h=1.95):
    return [x - w / 2, 0, x + w / 2, h]


def inside(m, p, pad=0.3):
    return m[0] - pad <= p[0] <= m[2] + pad and m[1] - pad <= p[1] <= m[3] + pad


def sim_lance():
    """Piercing lance (Rare): pierce 4, falloff 0.8, speed 2.8 flat."""
    mobs = [mob(x) for x in (9, 13, 17, 21)]
    s = Shot((1, 1.3), (2.8 * 0.5, 0), drag=1.0, colour=(250, 250, 255))
    frames, hits, passed = [], {}, 0
    for t in range(FRAMES):
        if s.alive:
            s.step()
            for i, m in enumerate(mobs):
                if i not in hits and inside(m, s.pos):
                    hits[i] = (t, 0.8 ** passed)
                    passed += 1
            if s.pos[0] > 27:
                s.alive = False
                hits['wall'] = (t, 0)
        frames.append((list(s.trail), list(s.pos), s.alive, dict(hits)))
    return mobs, frames


def sim_orb():
    """Rebound orb (Uncommon): gravity 0.035, bounciness 0.75, 4 bounces; off a mob it caroms to the next."""
    mobs = [mob(14), mob(20)]
    s = Shot((1, 2), (1.1 * 0.55, 0.35), gravity=0.035 * 0.55, drag=0.99, colour=(170, 200, 255), r=5)
    frames, bounces, events, last = [], 4, [], -1
    wall_x = 27
    for t in range(FRAMES):
        if s.alive:
            s.step()
            if s.pos[1] < 0.3:
                s.pos[1] = 0.3
                s.vel = [s.vel[0] * 0.75, -s.vel[1] * 0.75]
                bounces -= 1
                events.append((t, tuple(s.pos)))
            if s.pos[0] > wall_x - 0.3:
                s.pos[0] = wall_x - 0.3
                s.vel = [-s.vel[0] * 0.75, s.vel[1] * 0.75]
                bounces -= 1
                events.append((t, tuple(s.pos)))
            for i, m in enumerate(mobs):
                if i != last and inside(m, s.pos):
                    last = i
                    events.append((t, tuple(s.pos)))
                    other = mobs[1 - i]
                    tx = (other[0] + other[2]) / 2
                    dx = tx - s.pos[0]
                    sp = math.hypot(*s.vel) * 0.75
                    ticks = abs(dx) / max(sp, 0.1)
                    s.vel = [math.copysign(sp, dx), 0.5 * s.g * ticks]
                    bounces -= 1
            if bounces < 0 or math.hypot(*s.vel) < 0.06:
                s.alive = False
        frames.append((list(s.trail), list(s.pos), s.alive, list(events)))
    return mobs, frames, wall_x


def sim_cluster():
    """Cluster shot (Rare): bursts on the ground (splash 1.5), 7 fragments in a ring tipped off the normal."""
    s = Shot((1, 2.5), (1.3 * 0.55, 0.25), gravity=0.03 * 0.55, colour=(255, 150, 70), r=5)
    frags, burst, frames = [], None, []
    rng = random.Random(4)
    for t in range(FRAMES):
        if s.alive:
            s.step()
            if s.pos[1] <= 0.2:
                s.alive = False
                burst = (t, (s.pos[0], 0.2))
                n = 7
                for i in range(n):
                    a = 2 * math.pi * i / n + rng.random() * 0.3
                    tilt = (0.55 + 0.2 * rng.random()) * math.pi / 2
                    vx, vy = math.sin(tilt) * math.cos(a), math.cos(tilt)  # side view: the ring seen edge-on
                    sp = 0.55
                    frags.append(Shot((s.pos[0], 0.4), (vx * sp, vy * sp + 0.1), gravity=0.05 * 0.6, drag=0.96,
                                      colour=(255, 200, 120), r=2))
        for f in frags:
            if f.alive:
                f.step()
                if f.pos[1] <= 0.1:
                    f.alive = False
        frames.append((list(s.trail), list(s.pos), s.alive, burst, [(list(f.trail), list(f.pos), f.alive) for f in frags]))
    return frames


def sim_boomerang():
    """Boomerang: out to 24 blocks, home again faster, through everything; each mob struck once a way."""
    mobs = [mob(8), mob(15)]
    pos, vel, out, frames, hits, turn = [3.0, 1.4], 1.3 * 0.6, True, [], [], None
    hand = (3.0, 1.4)
    trail = []
    for t in range(FRAMES):
        if pos is None:
            frames.append(([], None, list(hits), turn, frames[-1][4]))
            continue
        trail.append(tuple(pos)); trail = trail[-9:]
        if out:
            pos[0] += vel
            pos[1] = 1.4 + 0.6 * math.sin((pos[0] - 3) / 24 * math.pi)
            if pos[0] - 3 >= 24:
                out, turn = False, t
        else:
            dx = hand[0] - pos[0]
            if abs(dx) < 1.3:
                frames.append((list(trail), None, list(hits), turn, t))
                pos = None
                continue
            pos[0] += -vel * 1.15
            pos[1] = 1.4 - 0.4 * math.sin((pos[0] - 3) / 24 * math.pi)
        for i, m in enumerate(mobs):
            leg = 'out' if out else 'back'
            if inside(m, pos) and (i, leg) not in [(h[0], h[1]) for h in hits]:
                hits.append((i, leg, t))
        frames.append((list(trail), list(pos), list(hits), turn, None))
    return mobs, frames


def sim_sticky():
    """Sticky charge (Rare): clings to the zombie, fuse 1.5 s (30 ticks), bursts 3.5 blocks wide."""
    m = mob(16)
    s = Shot((1, 2), (1.2 * 0.6, 0.2), gravity=0.03 * 0.6, colour=(255, 120, 60), r=4)
    frames, stuck, burst = [], None, None
    for t in range(FRAMES):
        if stuck is None and s.alive:
            s.step()
            if inside(m, s.pos, 0.2):
                stuck = (t, (m[0] - 0.05, s.pos[1]))
        elif stuck is not None and burst is None and t - stuck[0] >= 30:
            burst = (t, stuck[1])
        frames.append((list(s.trail) if stuck is None else [], list(s.pos), stuck, burst))
    return m, frames


def sim_scatter():
    """Scattershot (Uncommon), from above: 7 pellets 5 degrees apart, 3 degrees of scatter, drag 0.94, 0.8 s."""
    rng = random.Random(9)
    pellets = []
    n = 7
    for i in range(n):
        deg = (i - (n - 1) / 2) * 5 + (rng.random() * 2 - 1) * 3
        a = math.radians(deg)
        pellets.append(Shot((1, 4), (1.8 * 0.6 * math.cos(a), 1.8 * 0.6 * math.sin(a)), drag=0.94, colour=(220, 190, 140), r=2))
    frames = []
    fresh = [Shot(tuple(p.pos), tuple(p.vel), drag=p.drag, colour=p.colour, r=p.r) for p in pellets]
    for t in range(FRAMES):
        if t % 32 == 0:  # fired again every 32 frames so the loop shows it more than once
            pellets = [Shot(tuple(p.pos), tuple(p.vel), drag=p.drag, colour=p.colour, r=p.r) for p in fresh]
        for p in pellets:
            if p.alive:
                p.step()
                if t % 32 >= 26:  # 16 ticks of life, drawn at 0.6 speed
                    p.alive = False
        frames.append([(list(p.trail), list(p.pos), p.alive) for p in pellets])
    return frames


def trail(d, panel, pts, colour, width):
    if len(pts) < 2:
        return
    for i in range(1, len(pts)):
        k = i / len(pts)
        c = tuple(int(BG[j] + (colour[j] - BG[j]) * k) for j in range(3))
        d.line([P(panel, *pts[i - 1]), P(panel, *pts[i])], fill=c, width=max(1, int(width * k)))


def dot(d, panel, p, colour, r):
    x, y = P(panel, *p)
    d.ellipse([x - r - 3, y - r - 3, x + r + 3, y + r + 3], fill=tuple(int(c * 0.35) for c in colour))
    d.ellipse([x - r, y - r, x + r, y + r], fill=colour)
    d.ellipse([x - r / 2, y - r / 2, x + r / 2, y + r / 2], fill=(255, 255, 255))


def flash(d, panel, p, age, colour, size=1.0):
    if age < 0 or age > 6:
        return
    x, y = P(panel, *p)
    rr = (4 + age * 4) * size
    a = 1 - age / 7
    c = tuple(int(BG[j] + (colour[j] - BG[j]) * a) for j in range(3))
    d.ellipse([x - rr, y - rr, x + rr, y + rr], outline=c, width=2)


def draw_mob(d, panel, m, hit=False):
    d.rectangle([P(panel, m[0], m[3]), P(panel, m[2], m[1])], fill=MOB_HIT if hit else MOB)


def floor(d, panel, x0=0, x1=30):
    d.line([P(panel, x0, 0), P(panel, x1, 0)], fill=GROUND, width=3)


def label(d, panel, title, sub):
    c, r = panel % COLS, panel // COLS
    d.text((c * PW + 14, r * PH + 10), title, fill=TEXT)
    d.text((c * PW + 14, r * PH + 26), sub, fill=DIM)


def render(out_dir):
    lance_mobs, lance = sim_lance()
    orb_mobs, orb, wall_x = sim_orb()
    cluster = sim_cluster()
    boom_mobs, boom = sim_boomerang()
    sticky_mob, sticky = sim_sticky()
    scatter = sim_scatter()
    images = []
    for t in range(FRAMES):
        im = Image.new('RGB', (W, H), BG)
        d = ImageDraw.Draw(im)
        for c in range(1, COLS):
            d.line([(c * PW, 0), (c * PW, H)], fill=(40, 38, 46))
        d.line([(0, PH), (W, PH)], fill=(40, 38, 46))

        # 0: piercing lance
        label(d, 0, 'Piercing Lance', 'passes through 4, -20% force each')
        floor(d, 0)
        tr, pos, alive, hits = lance[t]
        for i, m in enumerate(lance_mobs):
            draw_mob(d, 0, m, i in hits and t - hits[i][0] < 6)
            if i in hits:
                x, y = P(0, (m[0] + m[2]) / 2, 2.3)
                d.text((x - 10, y - 12), '%d%%' % round(hits[i][1] * 100), fill=TEXT)
        d.line([P(0, 27.3, 0), P(0, 27.3, 4)], fill=WALL, width=5)
        if alive:
            trail(d, 0, tr, (250, 250, 255), 4)
            dot(d, 0, pos, (250, 250, 255), 2)
        if 'wall' in hits:
            flash(d, 0, (27, 1.3), t - hits['wall'][0], (250, 250, 255), 1.5)

        # 1: rebound orb
        label(d, 1, 'Rebound Orb', 'bounces off walls; caroms mob to mob')
        floor(d, 1)
        d.line([P(1, wall_x, 0), P(1, wall_x, 6)], fill=WALL, width=5)
        tr, pos, alive, events = orb[t]
        for m in orb_mobs:
            draw_mob(d, 1, m, any(inside(m, e[1], 0.4) and t - e[0] < 6 for e in events))
        for e in events:
            flash(d, 1, e[1], t - e[0], (170, 200, 255))
        if alive:
            trail(d, 1, tr, (170, 200, 255), 6)
            dot(d, 1, pos, (170, 200, 255), 5)

        # 2: cluster shot
        label(d, 2, 'Cluster Shot', 'bursts, then a ring of 7 fragments')
        floor(d, 2)
        tr, pos, alive, burst, frags = cluster[t]
        if alive:
            trail(d, 2, tr, (255, 150, 70), 6)
            dot(d, 2, pos, (255, 150, 70), 5)
        if burst:
            flash(d, 2, burst[1], t - burst[0], (255, 150, 70), 2.0)
        for ftr, fpos, falive in frags:
            if falive:
                trail(d, 2, ftr, (255, 200, 120), 3)
                dot(d, 2, fpos, (255, 200, 120), 3)

        # 3: boomerang
        label(d, 3, 'Boomerang', 'out 24 blocks and home; each mob once a way')
        floor(d, 3)
        tr, pos, hits, turn, caught = boom[t]
        for i, m in enumerate(boom_mobs):
            draw_mob(d, 3, m, any(h[0] == i and t - h[2] < 6 for h in hits))
            n = sum(1 for h in hits if h[0] == i)
            if n:
                x, y = P(3, (m[0] + m[2]) / 2, 2.3)
                d.text((x - 6, y - 12), 'x%d' % n, fill=TEXT)
        d.rectangle([P(3, 2.6, 1.9), P(3, 3.4, 0)], fill=(120, 110, 160))
        if pos:
            trail(d, 3, tr, (160, 220, 255), 5)
            x, y = P(3, *pos)
            spin = t * 1.3
            for k in range(2):
                a = spin + k * math.pi
                d.arc([x - 8, y - 4, x + 8, y + 4], math.degrees(a), math.degrees(a) + 120, fill=(230, 245, 255), width=3)
            d.ellipse([x - 8, y - 4, x + 8, y + 4], outline=(160, 220, 255), width=1)
        if turn is not None:
            flash(d, 3, (27, 1.4), t - turn, (160, 220, 255))
        if caught is not None:
            flash(d, 3, (3, 1.4), t - caught, (230, 245, 255))

        # 4: sticky charge
        label(d, 4, 'Sticky Charge', 'clings, ticks faster, bursts 3.5 wide')
        floor(d, 4)
        tr, pos, stuck, burst = sticky[t]
        draw_mob(d, 4, sticky_mob, burst is not None and t - burst[0] < 8)
        if burst is None:
            if stuck is None:
                trail(d, 4, tr, (255, 120, 60), 5)
                dot(d, 4, pos, (255, 120, 60), 4)
            else:
                left = 1 - (t - stuck[0]) / 30
                gap = 2 + round(10 * left)
                beat = (t - stuck[0]) % gap == 0
                col = tuple(int(255 * (1 - left) + c * left) for c in (255, 120, 60))
                dot(d, 4, stuck[1], col, 6 if beat else 4)
                x, y = P(4, *stuck[1])
                d.ellipse([x - 10, y - 10, x + 10, y + 10], outline=col, width=1)
        else:
            age = t - burst[0]
            if age < 10:
                x, y = P(4, burst[1][0], 0)
                rr = 3.5 * SCALE * min(1, (age + 1) / 4)
                d.ellipse([x - rr, y - rr * 0.35, x + rr, y + rr * 0.35], outline=(255, 160, 80), width=3)
                flash(d, 4, burst[1], age, (255, 200, 120), 2.5)

        # 5: scattershot (from above)
        label(d, 5, 'Scattershot (from above)', '7 pellets, 30 deg fan, ~18 blocks')
        for ptr, ppos, palive in scatter[t]:
            if palive:
                trail(d, 5, ptr, (220, 190, 140), 3)
                dot(d, 5, ppos, (220, 190, 140), 2)
        d.rectangle([P(5, 0.6, 4.4), P(5, 1.4, 3.6)], fill=(120, 110, 160))
        images.append(im)
    os.makedirs(out_dir, exist_ok=True)
    images[0].save(os.path.join(out_dir, 'shots.gif'), save_all=True, append_images=images[1:], duration=60, loop=0)
    images[50].save(os.path.join(out_dir, 'shots.png'))
    print('wrote', os.path.join(out_dir, 'shots.gif'))


if __name__ == '__main__':
    render(sys.argv[1] if len(sys.argv) > 1 else '.')
