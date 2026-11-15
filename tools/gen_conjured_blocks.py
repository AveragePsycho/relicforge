#!/usr/bin/env python3
"""Conjured walls and structures in each element's own material (rf82). Run from the repo root:
python3 tools/gen_conjured_blocks.py  ->  textures/block/conjured/<material>.png (+ _glow.png),
                                          models/block/relic_{wall,rampart}_<element>.json,
                                          blockstates/relic_{wall,rampart}.json,
                                          tools/preview/conjured_blocks.png

Every element raises its own stone: a see-through crystal (the wall delivery, bridges, domes) and an opaque
masonry (rampart, pillars, barricades). Nothing is tinted any more; the colour is in the texture. Materials
with something burning or charged inside (magma seams, lightning fractures, runes, void stars) carry a second
texture of just those pixels, drawn on a second, coplanar layer at full brightness (Forge face data
block_light/sky_light 15), the way vanilla draws grass over dirt. Each block picks one of four turns about Y
so long walls don't repeat. Deterministic: rerunning writes identical files.
"""
import json, math, os, random
import numpy as np
from PIL import Image
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

ROOT = 'src/main/resources/assets/relicforge'
TEXDIR = f'{ROOT}/textures/block/conjured'
# ElementStyle.INDEXED, in order: the block state's element property is an index into this.
ELEMENTS = ['', 'water', 'fire', 'ice', 'earth', 'corrosive', 'force', 'psychic', 'lightning', 'blood', 'void',
            'spatial', 'necrotic', 'verdant']
N = 16


def hexrgb(h):
    return np.array([(h >> 16) & 255, (h >> 8) & 255, h & 255], float) / 255


# --- pattern helpers (all return float arrays, 16x16) ----------------------------------------------------

def noise(rnd, amp):
    return (np.array([[rnd.random() for _ in range(N)] for _ in range(N)]) - 0.5) * 2 * amp


def smooth_noise(rnd, amp, cell=4):
    """Value noise on a coarse grid, wrapped so tiles meet."""
    g = N // cell
    pts = np.array([[rnd.random() for _ in range(g)] for _ in range(g)])
    out = np.zeros((N, N))
    for y in range(N):
        for x in range(N):
            fx, fy = x / cell, y / cell
            x0, y0 = int(fx) % g, int(fy) % g
            x1, y1 = (x0 + 1) % g, (y0 + 1) % g
            tx, ty = fx - int(fx), fy - int(fy)
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a = pts[y0, x0] * (1 - tx) + pts[y0, x1] * tx
            b = pts[y1, x0] * (1 - tx) + pts[y1, x1] * tx
            out[y, x] = a * (1 - ty) + b * ty
    return (out - 0.5) * 2 * amp


def bricks(h=4, w=8, offset=4):
    """(mortar mask, brick id, top-left highlight mask) for a running bond that tiles."""
    mortar = np.zeros((N, N), bool)
    ids = np.zeros((N, N), int)
    hi = np.zeros((N, N), bool)
    for y in range(N):
        row = y // h
        shift = (row % 2) * offset
        for x in range(N):
            col = ((x + shift) % N) // w
            ids[y, x] = row * 10 + col
            if y % h == h - 1 or (x + shift) % w == w - 1:
                mortar[y, x] = True
            elif y % h == 0 or (x + shift) % w == 0:
                hi[y, x] = True
    return mortar, ids, hi


def stones(rnd, count):
    """Voronoi field stones (wrapping): (mortar mask, stone id, highlight mask, distance to the stone's centre)."""
    seeds = [(rnd.random() * N, rnd.random() * N) for _ in range(count)]
    ids = np.zeros((N, N), int)
    d1 = np.zeros((N, N))
    d2 = np.zeros((N, N))
    for y in range(N):
        for x in range(N):
            ds = []
            for i, (sx, sy) in enumerate(seeds):
                dx = min(abs(x + 0.5 - sx), N - abs(x + 0.5 - sx))
                dy = min(abs(y + 0.5 - sy), N - abs(y + 0.5 - sy))
                ds.append((math.hypot(dx, dy * 1.15), i))
            ds.sort()
            ids[y, x] = ds[0][1]
            d1[y, x], d2[y, x] = ds[0][0], ds[1][0]
    mortar = (d2 - d1) < 1.1
    hi = np.zeros((N, N), bool)
    for y in range(N):
        for x in range(N):
            if mortar[y, x]: continue
            if mortar[(y - 1) % N, x] or mortar[y, (x - 1) % N]: hi[y, x] = True
    return mortar, ids, hi, d1


def crack_path(rnd, mask, start, steps, turn=0.6, branch=0.12, width=1):
    """Draws a wandering crack into mask from start (x, y)."""
    x, y = start
    ang = rnd.random() * math.tau
    for _ in range(steps):
        ang += (rnd.random() - 0.5) * turn * 2
        x = (x + math.cos(ang)) % N
        y = (y + math.sin(ang)) % N
        mask[int(y), int(x)] = True
        if width > 1: mask[int(y), (int(x) + 1) % N] = True
        if rnd.random() < branch:
            crack_path(rnd, mask, (x, y), steps // 3, turn, 0, 1)


def blobs(rnd, count, rmin, rmax):
    """Round inclusions (bubbles, clots): (filled mask, rim highlight mask)."""
    fill = np.zeros((N, N), bool)
    rim = np.zeros((N, N), bool)
    for _ in range(count):
        cx, cy, r = rnd.random() * N, rnd.random() * N, rmin + rnd.random() * (rmax - rmin)
        for y in range(N):
            for x in range(N):
                dx = min(abs(x + 0.5 - cx), N - abs(x + 0.5 - cx))
                dy = min(abs(y + 0.5 - cy), N - abs(y + 0.5 - cy))
                d = math.hypot(dx, dy)
                if d <= r: fill[y, x] = True
                if r - 0.9 < d <= r and (x + 0.5 - cx) < 0.3 and (y + 0.5 - cy) < 0.3: rim[y, x] = True
    return fill, rim


def frame():
    """A one-pixel edge, brighter at top and left, for crystal panes."""
    top = np.zeros((N, N), bool); top[0, :] = True; top[:, 0] = True
    bot = np.zeros((N, N), bool); bot[N - 1, :] = True; bot[:, N - 1] = True
    return top, bot


class Tex:
    def __init__(self, rgb):
        self.rgb = np.ones((N, N, 3)) * rgb
        self.a = np.ones((N, N))
        self.glow = np.zeros((N, N, 4))

    def shade(self, mask, factor):
        self.rgb[mask] *= factor

    def paint(self, mask, rgb, alpha=None):
        self.rgb[mask] = rgb
        if alpha is not None: self.a[mask] = alpha

    def vary(self, field):
        self.rgb *= (1 + field)[..., None]

    def glowing(self, mask, rgb, alpha=1.0):
        self.glow[mask, :3] = rgb
        self.glow[mask, 3] = alpha

    def images(self):
        rgba = np.concatenate([np.clip(self.rgb, 0, 1), np.clip(self.a, 0, 1)[..., None]], -1)
        img = Image.fromarray((rgba * 255).round().astype(np.uint8), 'RGBA')
        g = None
        if self.glow[..., 3].any():
            g = Image.fromarray((np.clip(self.glow, 0, 1) * 255).round().astype(np.uint8), 'RGBA')
        return img, g


# --- masonry (opaque) ------------------------------------------------------------------------------------

def per_id(rnd, ids, amp):
    tones = {}
    out = np.zeros((N, N))
    for y in range(N):
        for x in range(N):
            k = ids[y, x]
            if k not in tones: tones[k] = (rnd.random() - 0.5) * 2 * amp
            out[y, x] = tones[k]
    return out


def masonry(el, rnd):
    if el == '':  # pale ashlar: big dressed blocks
        t = Tex(hexrgb(0xC9C6BF))
        m, ids, hi = bricks(8, 8, 4)
        t.vary(per_id(rnd, ids, 0.05) + noise(rnd, 0.04))
        t.shade(hi, 1.1); t.shade(m, 0.62)
    elif el == 'water':  # tide stone: rounded wet river stones in blue-grey
        t = Tex(hexrgb(0x5E7486))
        m, ids, hi, d = stones(rnd, 9)
        t.vary(per_id(rnd, ids, 0.12) + noise(rnd, 0.05) - d / 40)
        t.shade(hi, 1.25); t.paint(m, hexrgb(0x2A3946))
        wet = np.array([[rnd.random() < 0.06 for _ in range(N)] for _ in range(N)]) & ~m
        t.paint(wet, hexrgb(0xB8D8EE))
    elif el == 'fire':  # magma basalt: dark columns with burning seams
        t = Tex(hexrgb(0x3A3433))
        cols = np.zeros((N, N), int)
        for x in range(N): cols[:, x] = x // 4
        t.vary(per_id(rnd, cols, 0.1) + noise(rnd, 0.08))
        striae = np.zeros((N, N), bool); striae[:, 3::4] = True
        t.shade(striae, 0.65)
        seam = np.zeros((N, N), bool)
        crack_path(rnd, seam, (rnd.random() * N, 15), 16, 0.45, 0.1)
        crack_path(rnd, seam, (rnd.random() * N, 5), 9, 0.45, 0)
        t.paint(seam, hexrgb(0x7A2A0C))
        core = seam & np.array([[rnd.random() < 0.75 for _ in range(N)] for _ in range(N)])
        t.glowing(seam, hexrgb(0xFF7A1F), 0.85)
        t.glowing(core, hexrgb(0xFFC452), 1.0)
    elif el == 'ice':  # packed ice bricks
        t = Tex(hexrgb(0x9CC9EE))
        m, ids, hi = bricks(4, 8, 4)
        t.vary(per_id(rnd, ids, 0.06) + smooth_noise(rnd, 0.06))
        t.shade(hi, 1.18); t.paint(m, hexrgb(0x6E9CC8))
        fl = np.array([[rnd.random() < 0.05 for _ in range(N)] for _ in range(N)]) & ~m
        t.paint(fl, hexrgb(0xEAF7FF))
    elif el == 'earth':  # fieldstone: brown and grey stones in dark mortar
        t = Tex(hexrgb(0x8A7458))
        m, ids, hi, d = stones(rnd, 8)
        tones = per_id(rnd, ids, 0.16)
        t.vary(tones + noise(rnd, 0.07))
        grey = per_id(rnd, ids, 1.0) > 0.3
        t.rgb[grey & ~m] = t.rgb[grey & ~m] * 0.5 + hexrgb(0x8C8A86) * 0.5
        t.shade(hi, 1.2); t.paint(m, hexrgb(0x3B2E22))
    elif el == 'corrosive':  # acid-etched stone with green runs
        t = Tex(hexrgb(0x6E7563))
        m, ids, hi = bricks(5, 8, 4)
        t.vary(per_id(rnd, ids, 0.06) + noise(rnd, 0.07))
        t.shade(hi, 1.12); t.paint(m, hexrgb(0x2F3A26))
        runs = np.zeros((N, N), bool)
        for _ in range(4):
            x, y0, ln = rnd.randrange(N), rnd.randrange(N), 4 + rnd.randrange(8)
            for k in range(ln): runs[(y0 + k) % N, x] = True
        t.paint(runs, hexrgb(0x8FD13A))
        pits = np.array([[rnd.random() < 0.07 for _ in range(N)] for _ in range(N)])
        t.paint(pits & ~runs, hexrgb(0x3E4630))
    elif el == 'force':  # hewn white ashlar with chisel marks
        # Plan 09 phase B (2026-11-15): painted softly beside vanilla's quartz bricks. The old chisel dots on a
        # diagonal lattice read as static and the near-black joints as a grid; now the dressed faces carry broad soft
        # patches, a few short chisel strokes, a lit top-left edge and a shadowed bottom-right, in pale joints.
        t = Tex(hexrgb(0xE4E3DE))
        m, ids, hi = bricks(8, 16, 8)
        t.vary(per_id(rnd, ids, 0.025) + smooth_noise(rnd, 0.045, 4) + noise(rnd, 0.012))
        lo = np.zeros((N, N), bool)
        for y in range(N):
            for x in range(N):
                if not m[y, x] and (m[(y + 1) % N, x] or m[y, (x + 1) % N]): lo[y, x] = True
        chisel = np.zeros((N, N), bool)
        for _ in range(7):
            x, y = rnd.randrange(N), rnd.randrange(N)
            for k in range(rnd.randint(2, 3)):
                chisel[(y + k) % N, (x + k * 2 // 2) % N] = True
        chisel &= ~m & ~hi & ~lo
        t.shade(chisel, 0.93); t.shade(hi, 1.04); t.shade(lo, 0.9); t.paint(m, hexrgb(0xBEBBB3))
    elif el == 'psychic':  # dark violet bricks cut with glowing runes
        t = Tex(hexrgb(0x4A355E))
        m, ids, hi = bricks(8, 8, 4)
        t.vary(per_id(rnd, ids, 0.08) + noise(rnd, 0.06))
        t.shade(hi, 1.2); t.paint(m, hexrgb(0x241A2F))
        rune = np.zeros((N, N), bool)
        for (bx, by) in ((1, 1), (9, 9)):
            # A small angular glyph per brick: stem, arm, hook.
            x0, y0 = bx + rnd.randrange(2), by + rnd.randrange(2)
            for k in range(5): rune[y0 + k, x0 + 2] = True
            for k in range(3): rune[y0 + 1, x0 + k + 2] = True
            rune[y0 + 4, x0 + 1] = True; rune[y0 + 3, x0 + 4] = True
        t.paint(rune, hexrgb(0x8E5BC2))
        t.glowing(rune, hexrgb(0xD7A6FF), 0.8)
    elif el == 'lightning':  # fulgurite: charred sandstone with live fractures
        t = Tex(hexrgb(0xB49A6A))
        t.vary(smooth_noise(rnd, 0.1) + noise(rnd, 0.06))
        bands = np.zeros((N, N), bool); bands[::5, :] = True
        t.shade(bands, 0.85)
        char = smooth_noise(rnd, 1.0, 8) > 0.35
        t.shade(char, 0.45)
        bolt = np.zeros((N, N), bool)
        crack_path(rnd, bolt, (rnd.random() * N, 0), 15, 0.8, 0.15)
        t.paint(bolt, hexrgb(0x5A4A2A))
        t.glowing(bolt, hexrgb(0xFFF07A), 1.0)
    elif el == 'blood':  # clotted flesh-stone with dark veins
        t = Tex(hexrgb(0x7A1A24))
        m, ids, hi, d = stones(rnd, 7)
        t.vary(per_id(rnd, ids, 0.12) + smooth_noise(rnd, 0.1) - d / 30)
        t.shade(hi, 1.25); t.paint(m, hexrgb(0x3A0A10))
        veins = np.zeros((N, N), bool)
        for _ in range(3): crack_path(rnd, veins, (rnd.random() * N, rnd.random() * N), 10, 0.7, 0.2)
        t.paint(veins & ~m, hexrgb(0x4E0C16))
        sheen = np.array([[rnd.random() < 0.04 for _ in range(N)] for _ in range(N)]) & ~m
        t.paint(sheen, hexrgb(0xC4505E))
    elif el == 'void':  # starry obsidian
        t = Tex(hexrgb(0x1C1428))
        t.vary(smooth_noise(rnd, 0.25) + noise(rnd, 0.1))
        streak = np.zeros((N, N), bool)
        for y in range(N):
            for x in range(N):
                if (x * 3 + y * 5) % 13 == 0: streak[y, x] = True
        t.paint(streak, hexrgb(0x3A2A55))
        stars = np.array([[rnd.random() < 0.035 for _ in range(N)] for _ in range(N)])
        dim = np.array([[rnd.random() < 0.04 for _ in range(N)] for _ in range(N)]) & ~stars
        t.paint(stars, hexrgb(0xE8D8FF)); t.paint(dim, hexrgb(0x6A55A0))
        t.glowing(stars, hexrgb(0xF2E8FF), 1.0)
    elif el == 'spatial':  # teal tiles on bright grout
        t = Tex(hexrgb(0x3E8C86))
        m = np.zeros((N, N), bool); m[3::4, :] = True; m[:, 3::4] = True
        ids = np.zeros((N, N), int)
        for y in range(N):
            for x in range(N): ids[y, x] = (y // 4) * 4 + x // 4
        t.vary(per_id(rnd, ids, 0.1) + noise(rnd, 0.03))
        hi = np.zeros((N, N), bool); hi[0::4, :] = True; hi[:, 0::4] = True
        t.shade(hi & ~m, 1.2); t.paint(m, hexrgb(0x9FF2E6))
    elif el == 'verdant':  # root masonry (rf96): dark bark blocks bound in a weave of pale roots, moss in the joints
        t = Tex(hexrgb(0x4A3524))
        m, ids, hi = bricks(4, 8, 4)
        t.vary(per_id(rnd, ids, 0.1) + noise(rnd, 0.06))
        grain = np.zeros((N, N), bool)
        for y in range(N):
            for x in range(N):
                if (x * 7 + y // 4 * 3) % 5 == 0 and not m[y, x]: grain[y, x] = True
        t.shade(grain, 0.8); t.shade(hi, 1.12)
        t.paint(m, hexrgb(0x3F6B2A))
        moss = np.array([[rnd.random() < 0.3 for _ in range(N)] for _ in range(N)]) & m
        t.paint(moss, hexrgb(0x6FA040))
        roots = np.zeros((N, N), bool)
        crack_path(rnd, roots, (rnd.random() * N, 0), 16, 0.3, 0.06)
        t.paint(roots, hexrgb(0x9A7A52))
        rim = np.roll(roots, 1, 0) & ~roots
        t.paint(rim, hexrgb(0x2E2016))
    else:  # necrotic: bone bricks in grave-green mortar
        t = Tex(hexrgb(0xD8D0B4))
        m, ids, hi = bricks(4, 6, 3)
        t.vary(per_id(rnd, ids, 0.07) + noise(rnd, 0.05))
        t.shade(hi, 1.06); t.paint(m, hexrgb(0x56634A))
        ends = np.zeros((N, N), bool)
        for y in range(N):
            for x in range(N):
                if not m[y, x] and ((x + (y // 4 % 2) * 3) % 6 in (0, 4)) and y % 4 in (1, 2): ends[y, x] = True
        t.shade(ends, 0.86)
        cr = np.zeros((N, N), bool)
        crack_path(rnd, cr, (rnd.random() * N, rnd.random() * N), 8, 0.6, 0)
        t.paint(cr & ~m, hexrgb(0x8F8770))
    return t


# --- crystal (see-through) -------------------------------------------------------------------------------

def crystal(el, rnd):
    def pane(rgb, alpha):
        t = Tex(hexrgb(rgb))
        t.a[:] = alpha
        top, bot = frame()
        t.rgb[top] = np.minimum(1, t.rgb[top] * 1.35 + 0.08); t.a[top] = min(1, alpha + 0.25)
        t.rgb[bot] *= 0.8; t.a[bot] = min(1, alpha + 0.2)
        return t

    if el == '':  # clear quartz with facet lines
        t = pane(0xF1F0EE, 0.32)
        lines = np.zeros((N, N), bool)
        for i in range(N): lines[i, (i + 5) % N] = True; lines[i, (N - i + 9) % N] = True
        t.paint(lines, hexrgb(0xFFFFFF), 0.55)
    elif el == 'water':  # held water: blue with bright caustic ripples
        t = pane(0x2F7FD0, 0.5)
        f = smooth_noise(rnd, 1.0, 4)
        rip = np.abs(np.sin(f * 5)) < 0.18
        t.paint(rip, hexrgb(0x9FD4FF), 0.62)
        t.vary(smooth_noise(rnd, 0.08))
    elif el == 'fire':  # obsidian glass, smoky amber with embers
        t = pane(0x4A2416, 0.72)
        t.vary(smooth_noise(rnd, 0.2))
        emb = np.array([[rnd.random() < 0.05 for _ in range(N)] for _ in range(N)])
        t.paint(emb, hexrgb(0xFF9A3A), 0.9)
        t.glowing(emb, hexrgb(0xFFB54D), 0.9)
    elif el == 'ice':  # clear ice with bubbles and a crack
        t = pane(0xA9D8F7, 0.42)
        b, rim = blobs(rnd, 6, 0.6, 1.4)
        t.paint(b, hexrgb(0xD8F0FF), 0.55); t.paint(rim, hexrgb(0xFFFFFF), 0.8)
        cr = np.zeros((N, N), bool); crack_path(rnd, cr, (rnd.random() * N, rnd.random() * N), 14, 0.35, 0.2)
        t.paint(cr, hexrgb(0xF4FBFF), 0.75)
    elif el == 'earth':  # smoky quartz with dark inclusions
        t = pane(0xC88A34, 0.5)
        t.vary(smooth_noise(rnd, 0.15))
        inc = np.array([[rnd.random() < 0.025 for _ in range(N)] for _ in range(N)])
        t.paint(inc, hexrgb(0x4A3420), 0.85)
        lines = np.zeros((N, N), bool)
        for i in range(N): lines[i, (2 * i + 3) % N] = True
        t.paint(lines, hexrgb(0xD9BB8A), 0.66)
    elif el == 'corrosive':  # acid glass, rising bubbles
        t = pane(0x6CC22C, 0.5)
        b, rim = blobs(rnd, 8, 0.5, 1.1)
        t.paint(b, hexrgb(0xB9F070), 0.65); t.paint(rim, hexrgb(0xEFFFD0), 0.85)
    elif el == 'force':  # barely-there glass, bright refraction lines
        t = pane(0xFFFFFF, 0.18)
        f = smooth_noise(rnd, 1.0, 8)
        rings = np.abs(np.sin((f + 1) * 6)) < 0.12
        t.paint(rings, hexrgb(0xFFFFFF), 0.5)
    elif el == 'psychic':  # amethyst
        t = pane(0x9A5ED6, 0.55)
        fac = np.zeros((N, N), int)
        for y in range(N):
            for x in range(N): fac[y, x] = (x + y) // 6 + (x - y + N) // 7 * 3
        t.vary(per_id(rnd, fac, 0.16))
        sp = np.array([[rnd.random() < 0.04 for _ in range(N)] for _ in range(N)])
        t.paint(sp, hexrgb(0xF0D8FF), 0.9)
    elif el == 'lightning':  # fused glass with branching live veins
        t = pane(0xE8D46A, 0.42)
        v = np.zeros((N, N), bool)
        crack_path(rnd, v, (rnd.random() * N, 0), 24, 0.9, 0.35)
        t.paint(v, hexrgb(0xFFFBD0), 0.9)
        t.glowing(v, hexrgb(0xFFF59A), 1.0)
    elif el == 'blood':  # congealed blood, dark clots
        t = pane(0x8E0F22, 0.68)
        b, rim = blobs(rnd, 5, 0.8, 1.8)
        t.paint(b, hexrgb(0x4A0610), 0.88); t.paint(rim, hexrgb(0xD0505E), 0.85)
    elif el == 'void':  # void glass: deep violet with stars
        t = pane(0x24163A, 0.78)
        t.vary(smooth_noise(rnd, 0.3))
        st = np.array([[rnd.random() < 0.04 for _ in range(N)] for _ in range(N)])
        t.paint(st, hexrgb(0xEDE0FF), 1.0)
        t.glowing(st, hexrgb(0xF2E8FF), 1.0)
    elif el == 'spatial':  # faceted teal glass on a grid
        t = pane(0x5FD6C6, 0.4)
        g = np.zeros((N, N), bool); g[::4, :] = True; g[:, ::4] = True
        t.paint(g, hexrgb(0xC4FFF6), 0.62)
    elif el == 'verdant':  # living lattice (rf96): a weave of green vines with leaves, open between the strands
        t = pane(0x3E7A2A, 0.0)
        t.a[:] = 0.0
        vine = np.zeros((N, N), bool)
        for i in range(N):
            vine[i, (i * 2 // 3 + 2) % N] = True; vine[i, (N - i * 2 // 3 + 9) % N] = True
            vine[(i + 4) % N, i] = vine[(i + 4) % N, i] or i % 5 != 0
        t.paint(vine, hexrgb(0x4E8A30), 1.0)
        dark = np.roll(vine, 1, 1) & ~vine
        t.paint(dark, hexrgb(0x2C5418), 0.95)
        leaf = np.zeros((N, N), bool)
        for _ in range(7):
            x, y = rnd.randrange(N), rnd.randrange(N)
            for dy, dx in ((0, 0), (0, 1), (1, 0), (1, 1), (-1, 0)): leaf[(y + dy) % N, (x + dx) % N] = True
        t.paint(leaf, hexrgb(0x79C04A), 1.0)
        top, bot = frame()
        t.paint(top & ~vine, hexrgb(0x5E9A3A), 0.9); t.paint(bot & ~vine, hexrgb(0x2C5418), 0.9)
    else:  # necrotic: sickly glass with bone shards inside
        t = pane(0x8FA478, 0.5)
        sh = np.zeros((N, N), bool)
        for _ in range(4):
            x, y, ln, dx = rnd.randrange(N), rnd.randrange(N), 2 + rnd.randrange(3), rnd.choice((-1, 1))
            for k in range(ln): sh[(y + k) % N, (x + k * dx) % N] = True
        t.paint(sh, hexrgb(0xE6DEC2), 0.92)
    return t


def name(el):
    return el or 'neutral'


# --- models and blockstates ------------------------------------------------------------------------------

def cube(tex, glow=False):
    faces = {}
    for f in ('north', 'south', 'east', 'west', 'up', 'down'):
        spec = {'uv': [0, 0, 16, 16], 'texture': tex, 'cullface': f}
        if glow:
            spec['forge_data'] = {'block_light': 15, 'sky_light': 15}
        faces[f] = spec
    el = {'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}
    if glow: el['shade'] = False
    return el


def model(kind, el, has_glow):
    tex = f'relicforge:block/conjured/{kind}_{name(el)}'
    textures = {'particle': tex, 'all': tex}
    elements = [cube('#all')]
    if has_glow:
        textures['glow'] = tex + '_glow'
        elements.append(cube('#glow', True))
    render = 'minecraft:translucent' if kind == 'crystal' else 'minecraft:cutout' if has_glow else 'minecraft:solid'
    return {'parent': 'minecraft:block/block', 'render_type': render, 'textures': textures, 'elements': elements}


def main():
    os.makedirs(TEXDIR, exist_ok=True)
    out = {}
    for block, kind, make in (('relic_wall', 'crystal', crystal), ('relic_rampart', 'masonry', masonry)):
        variants = {}
        for i, el in enumerate(ELEMENTS):
            rnd = random.Random(f'{kind}:{name(el)}')
            t = make(el, rnd)
            img, glow = t.images()
            img.save(f'{TEXDIR}/{kind}_{name(el)}.png')
            gpath = f'{TEXDIR}/{kind}_{name(el)}_glow.png'
            if glow is not None:
                glow.save(gpath)
            elif os.path.exists(gpath):
                os.remove(gpath)
            out[(kind, el)] = (img, glow)
            mname = f'{block}_{name(el)}'
            with open(f'{ROOT}/models/block/{mname}.json', 'w') as f:
                json.dump(tidy(model(kind, el, glow is not None)), f, indent=2)
            variants[f'element={i}'] = [{'model': f'relicforge:block/{mname}', 'y': y} if y else
                                        {'model': f'relicforge:block/{mname}'} for y in (0, 90, 180, 270)]
        with open(f'{ROOT}/blockstates/{block}.json', 'w') as f:
            json.dump({'variants': variants}, f, indent=2)
        old = f'{ROOT}/models/block/{block}.json'
        if os.path.exists(old): os.remove(old)
        oldtex = f'{ROOT}/textures/block/{block}.png'
        if os.path.exists(oldtex): os.remove(oldtex)
    preview(out)


def preview(out):
    """Per element: a 2x2x3 masonry pillar and a crystal pane in front of a checker backdrop."""
    import importlib.util, sys
    spec = importlib.util.spec_from_file_location('mock', os.path.join(os.path.dirname(__file__), 'mock_physical_vfx.py'))
    mock = importlib.util.module_from_spec(spec)
    sys.argv = sys.argv[:1]
    spec.loader.exec_module(mock)
    cells = []
    for el in ELEMENTS:
        cells.append(render_cell(mock, out[('masonry', el)], out[('crystal', el)]))
    cols = 7
    w, h = cells[0].size
    sheet = Image.new('RGB', (cols * w, 2 * (h + 18)), (32, 34, 38))
    from PIL import ImageDraw
    d = ImageDraw.Draw(sheet)
    for i, (el, c) in enumerate(zip(ELEMENTS, cells)):
        x, y = (i % cols) * w, (i // cols) * (h + 18)
        sheet.paste(c, (x, y))
        d.text((x + 6, y + h + 3), name(el), fill=(220, 220, 220))
    os.makedirs('tools/preview', exist_ok=True)
    sheet.save('tools/preview/conjured_blocks.png')


def to_arr(img):
    return np.asarray(img.convert('RGBA'), float) / 255


def render_cell(mock, masonry_imgs, crystal_imgs):
    mock.W, mock.H, mock.SS = 200, 200, 2
    mock.RW, mock.RH = 400, 400
    r = mock.R((3.4, 3.4, -5.0), (0.4, 1.0, 0.4), fov=50)
    ms, mg = masonry_imgs
    cs, cg = crystal_imgs
    T = mock.TEX
    T['m'] = to_arr(ms); T['c'] = to_arr(cs)
    if mg is not None: T['mg'] = to_arr(mg)
    if cg is not None: T['cg'] = to_arr(cg)
    for i in range(-3, 4):
        for k in range(-2, 5):
            r.quad((i, 0, k), (i + 1, 0, k), (i + 1, 0, k + 1), (i, 0, k + 1), np.ones(3), 'grass_top')
    # masonry: two columns, three high, at the back left
    for (x, y, z) in [(-1, 0, 1), (-1, 1, 1), (-1, 2, 1), (0, 0, 1), (0, 1, 1), (-2, 0, 1)]:
        mock.block(r, (x, y, z), 'm', 'm', light=1.0, skip_bottom=True)
        if mg is not None:
            p = np.asarray((x, y, z), float)
            for n, cs_ in mock.CUBE_FACES:
                if n[1] < 0: continue
                q = [p + np.array(c) + np.array(n) * 0.002 for c in cs_]
                r.quad(*q, np.ones(3), 'mg', 1.0, 'alpha')
    # crystal: a pane three wide, two high, in front right
    for (x, y, z) in [(0, 0, -1), (1, 0, -1), (2, 0, -1), (1, 1, -1), (2, 1, -1), (0, 1, -1)]:
        p = np.asarray((x, y, z), float)
        for n, cs_ in mock.CUBE_FACES:
            nb = (x + n[0], y + n[1], z + n[2])
            if nb in [(0, 0, -1), (1, 0, -1), (2, 0, -1), (1, 1, -1), (2, 1, -1), (0, 1, -1)] or n[1] < 0: continue
            q = [p + np.array(c) for c in cs_]
            r.quad(*q, np.full(3, mock.block_shade(np.array(n))), 'c', 1.0, 'alpha')
            if cg is not None:
                q2 = [p + np.array(c) + np.array(n) * 0.002 for c in cs_]
                r.quad(*q2, np.ones(3), 'cg', 1.0, 'alpha')
    r.flush()
    return r.image()


if __name__ == '__main__':
    main()
