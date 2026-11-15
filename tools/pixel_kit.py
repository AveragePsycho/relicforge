#!/usr/bin/env python3
"""Pixel kit (plan 09, 2026-11-15): paint 16 x 16 block textures as steps on hue-shifted tone ramps, in code.

Revision 2 of plan 09: vanilla is the benchmark, so paint SOFTLY with it: ramps of 8 to 12 close steps at low
contrast (ramp(base, 10, contrast=...)), broad clumps a step up and down with smaller ones inside them and a few single
pixels at their edges, no large flat areas, no hard bands. Light comes from the top left. Deterministic: every random
choice comes from the Tex's own seeded random.Random. kiln_textures.py's SOFT painters are the reference.

  from pixel_kit import Tex, ramp
  R = ramp((72, 72, 82), 10, contrast=1.0)
  t = Tex(seed=1, fill=5)                           # every pixel starts on step 5 of ramp 0
  t.clumps(9, 1, (8, 18), rel=True)                 # broad patches a step lighter
  t.clumps(9, -1, (8, 18), rel=True)                # and a step darker
  t.image(R).save(path)
"""
import colorsys, random
from PIL import Image

N = 16
CLEAR = None


def ramp(base, steps=5, shadow_hue=-0.045, light_hue=0.03, contrast=0.55, sat_shift=0.18):
    """A hue-shifted ramp round `base` (r,g,b), darkest first; the middle step is the base.
    Darker steps rotate toward blue or purple and gain saturation; lighter ones rotate toward yellow and lose it."""
    h, s, v = colorsys.rgb_to_hsv(*(c / 255 for c in base))
    out = []
    mid = (steps - 1) / 2
    for i in range(steps):
        t = (i - mid) / mid                      # -1 darkest .. +1 lightest
        hh = (h + (shadow_hue * -t if t < 0 else light_hue * t)) % 1.0
        ss = min(1, max(0, s * (1 + sat_shift * -t) if t < 0 else s * (1 - sat_shift * 1.6 * t)))
        vv = min(1, max(0, v * (1 + contrast * t * (0.9 if t < 0 else 0.7))))
        out.append(tuple(round(c * 255) for c in colorsys.hsv_to_rgb(hh, ss, vv)))
    return out


class Tex:
    """A 16 x 16 grid of (ramp, step) pairs. Steps are clamped to the ramp when drawn; CLEAR (None) is transparent."""

    def __init__(self, seed, fill=2, r=0, w=N, h=N):
        self.rng = random.Random(seed)
        self.w, self.h = w, h
        self.ix = [[fill] * w for _ in range(h)]
        self.rp = [[r] * w for _ in range(h)]

    # ---- single pixels ---------------------------------------------------------------------------------------------
    def set(self, x, y, step, r=None):
        x %= self.w; y %= self.h
        self.ix[y][x] = step
        if r is not None:
            self.rp[y][x] = r

    def get(self, x, y):
        return self.ix[y % self.h][x % self.w]

    def ramp_at(self, x, y):
        return self.rp[y % self.h][x % self.w]

    def nudge(self, x, y, d, lo=0, hi=9):
        """Move one pixel `d` steps along its own ramp (clear pixels stay clear)."""
        s = self.get(x, y)
        if s is not None:
            self.set(x, y, max(lo, min(hi, s + d)))

    # ---- shapes ----------------------------------------------------------------------------------------------------
    def rect(self, x0, y0, x1, y1, step, r=None):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, step, r)

    def hline(self, x0, x1, y, step, r=None):
        self.rect(x0, y, x1, y, step, r)

    def vline(self, x, y0, y1, step, r=None):
        self.rect(x, y0, x, y1, step, r)

    def line(self, x0, y0, x1, y1, step, r=None):
        """A pixel line (Bresenham), for scratches and veins."""
        dx, dy = abs(x1 - x0), -abs(y1 - y0)
        sx, sy = (1 if x0 < x1 else -1), (1 if y0 < y1 else -1)
        err = dx + dy
        while True:
            self.set(x0, y0, step, r)
            if x0 == x1 and y0 == y1:
                break
            e2 = 2 * err
            if e2 >= dy:
                err += dy; x0 += sx
            if e2 <= dx:
                err += dx; y0 += sy

    def bevel(self, x0, y0, x1, y1, hi, lo, r=None, corner=None):
        """Light from the top left: top and left edges `hi`, bottom and right edges `lo`; the two mixed corners halfway.
        `corner`: the top-left pixel (two steps up on a raised plate)."""
        for x in range(x0, x1 + 1):
            self.set(x, y0, hi, r); self.set(x, y1, lo, r)
        for y in range(y0, y1 + 1):
            self.set(x0, y, hi, r); self.set(x1, y, lo, r)
        self.set(x1, y0, (hi + lo) // 2, r); self.set(x0, y1, (hi + lo) // 2, r)
        if corner is not None:
            self.set(x0, y0, corner, r)

    def inset(self, x0, y0, x1, y1, hi, lo, r=None):
        """A recess: the reverse of bevel (dark top and left, lit bottom and right)."""
        self.bevel(x0, y0, x1, y1, lo, hi, r)

    def rivet(self, x, y, top, mid, low, shadow, r=None):
        """A 2 x 2 rivet head lit top left, with its shadow one pixel below and right."""
        self.set(x, y, top, r); self.set(x + 1, y, mid, r); self.set(x, y + 1, mid, r); self.set(x + 1, y + 1, low, r)
        self.set(x + 2, y + 1, shadow, r); self.set(x + 1, y + 2, shadow, r); self.set(x + 2, y + 2, shadow, r)

    def stud(self, x, y, top, shadow, r=None):
        """A 1 px nail head: one lit pixel, one shadow pixel below right."""
        self.set(x, y, top, r); self.set(x + 1, y + 1, shadow, r)

    def dent(self, x, y, dark, lip, r=None):
        """A small dent or pit: dark above, a lit lower lip."""
        self.set(x, y, dark, r); self.set(x + 1, y, dark, r); self.set(x, y + 1, lip, r)

    # ---- texture ---------------------------------------------------------------------------------------------------
    def clumps(self, count, step, size=(2, 5), only=None, region=None, r=None, rel=False):
        """Blobs of `step`: each starts at a random pixel and grows by random walk to `size` pixels. Wraps (tiles).
        `only`: replace only pixels currently at this step (or in this tuple). `region`: (x0,y0,x1,y1) to stay inside.
        rel=True: `step` is added to the pixel's step instead of replacing it (one step lighter or darker)."""
        only = (only,) if isinstance(only, int) else only
        for _ in range(count):
            if region:
                x, y = self.rng.randint(region[0], region[2]), self.rng.randint(region[1], region[3])
            else:
                x, y = self.rng.randrange(self.w), self.rng.randrange(self.h)
            seen = set()
            for _ in range(self.rng.randint(*size)):
                if region and not (region[0] <= x <= region[2] and region[1] <= y <= region[3]):
                    break
                cur = self.get(x, y)
                if (x % self.w, y % self.h) not in seen and cur is not None and (only is None or cur in only):
                    self.set(x, y, cur + step if rel else step, r)
                    seen.add((x % self.w, y % self.h))
                k = self.rng.randrange(4)
                x += (1, 0, -1, 0)[k]; y += (0, 1, 0, -1)[k]

    def streaks(self, count, step, length=(3, 7), only=None, vertical=False, region=None, r=None, rel=False):
        """Short straight runs (wood grain, brushed metal, tool marks, drips)."""
        only = (only,) if isinstance(only, int) else only
        for _ in range(count):
            if region:
                x, y = self.rng.randint(region[0], region[2]), self.rng.randint(region[1], region[3])
            else:
                x, y = self.rng.randrange(self.w), self.rng.randrange(self.h)
            for i in range(self.rng.randint(*length)):
                px, py = (x, y + i) if vertical else (x + i, y)
                if region and not (region[0] <= px <= region[2] and region[1] <= py <= region[3]):
                    break
                cur = self.get(px, py)
                if cur is not None and (only is None or cur in only):
                    self.set(px, py, cur + step if rel else step, r)

    def scatter(self, count, step, only=None, region=None, r=None):
        """Single chosen pixels (pores, stitches, pits): few, never a field of noise."""
        self.clumps(count, step, (1, 1), only, region, r)

    # ---- output ----------------------------------------------------------------------------------------------------
    def image(self, *ramps, alpha=None):
        """Draw with `ramps` (one per ramp index). `alpha`: {ramp index: 0..255} for see-through materials."""
        im = Image.new('RGBA', (self.w, self.h), (0, 0, 0, 0))
        for y in range(self.h):
            for x in range(self.w):
                s = self.ix[y][x]
                if s is None:
                    continue
                r = self.rp[y][x]
                rp = ramps[r]
                a = 255 if alpha is None else alpha.get(r, 255)
                im.putpixel((x, y), rp[max(0, min(len(rp) - 1, s))] + (a,))
        return im


def strip(frames):
    """Stack 16 x 16 frames into an animated strip (16 x 16*n)."""
    im = Image.new('RGBA', (N, N * len(frames)), (0, 0, 0, 0))
    for i, f in enumerate(frames):
        im.paste(f, (0, i * N))
    return im
