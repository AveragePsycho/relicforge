#!/usr/bin/env python3
"""Before/after preview of channelled beams (rf476), rendered offline from the same numbers the game uses.

Side view, one row per power (Common, Rare, Mythic and a levelled Mythic beam's damage per second). The left column is
the old look: a fresh 7-tick ribbon every 5-tick pulse (WorldFx.Beam's envelope). The right column is the held beam
(client.vfx.HeldBeams): lit once with a flare, held steady with a slight wobble, square pressure frames running down
it for the stronger ones, a swell out of the hand, the view shaking for the heaviest, and thinned out on release.

    python3 tools/beam_preview.py OUT_DIR
"""
import math
import os
import random
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
TEX = os.path.join(HERE, "..", "src", "main", "resources", "assets", "relicforge", "textures", "vfx")

PX = 34            # pixels per block
LEN = 10.0         # beam length in blocks
W, H = 470, 120    # one panel
TICKS = 46         # channel for 36 ticks, then let go
HELD_UNTIL = 36
SUB = 2            # frames per tick

# --- core.visual.BeamLook, mirrored ---------------------------------------------------------------
REF = 40.0


def scale(p): return max(0.0, p) / REF
def clamp(v, lo, hi): return lo if v < lo else hi if v > hi else v
def width(p): return clamp(0.22 + 0.5 * math.sqrt(scale(p)), 0.3, 2.0)
def shake(p): return clamp((scale(p) - 1.5) * 0.08, 0, 0.35)


def frames(p):
    s = scale(p)
    return 0 if s < 1 else int(min(6, math.floor(1 + (s - 1) * 1.5)))


HOLD, FADE, IGNITE = 7, 5, 4

ROWS = [  # label, rarity, dps, primary, secondary, highlight
    ("Common fire, 15/s", 0, 15, 0xFF6A2B, 0xB8321A, 0xFFD27A),
    ("Rare frost, 40/s", 2, 40, 0x6EC8FF, 0x2C5FA8, 0xD8F4FF),
    ("Mythic void, 110/s", 4, 110, 0x9B5BFF, 0x3A1A6B, 0xE2C8FF),
    ("Levelled Mythic radiant, 300/s", 4, 300, 0xFFC93A, 0xC0661A, 0xFFF4C8),
]


def rgb(c): return np.array([(c >> 16) & 255, (c >> 8) & 255, c & 255], dtype=np.float32) / 255.0


def mix(a, b, t):
    ca, cb = rgb(a), rgb(b)
    return ca * (1 - t) + cb * t


beam_tex = np.array(Image.open(os.path.join(TEX, "beam.png")).convert("RGBA"), dtype=np.float32)[:, :, 3] / 255.0
PROFILE = beam_tex[:, beam_tex.shape[1] // 2]  # across the ribbon
glow_tex = np.array(Image.open(os.path.join(TEX, "glow.png")).convert("RGBA"), dtype=np.float32)[:, :, 3] / 255.0

YS = np.arange(H, dtype=np.float32)[:, None]
XS = np.arange(W, dtype=np.float32)[None, :]


def ribbon(img, x0, x1, cy, w0, w1, col, a0, a1):
    """A horizontal ribbon from x0 to x1 (pixels), width running w0 to w1 (blocks), across-profile from beam.png."""
    if x1 <= x0:
        return
    k = np.clip((XS - x0) / (x1 - x0), 0, 1)
    inside = (XS >= x0) & (XS <= x1)
    half = (w0 + (w1 - w0) * k) * PX / 2
    a = a0 + (a1 - a0) * k
    v = (YS - cy) / np.maximum(half, 0.5)  # -1..1 across
    idx = np.clip((v + 1) / 2 * (len(PROFILE) - 1), 0, len(PROFILE) - 1)
    prof = np.interp(idx, np.arange(len(PROFILE)), PROFILE) * (np.abs(v) <= 1)
    img += (prof * a * inside)[:, :, None] * col[None, None, :]


def glow(img, cx, cy, r, col, a):
    """A camera-facing glow billboard of half-size r blocks."""
    rp = max(1.0, r * PX)
    u = (XS - cx) / rp
    v = (YS - cy) / rp
    m = (np.abs(u) <= 1) & (np.abs(v) <= 1)
    gx = np.clip((u + 1) / 2 * 63, 0, 63).astype(int)
    gy = np.clip((v + 1) / 2 * 63, 0, 63).astype(int)
    img += (glow_tex[gy, gx] * m * a)[:, :, None] * col[None, None, :]


def bar(img, cx, cy, half_h, thick, col, a):
    m = (np.abs(XS - cx) <= thick) & (np.abs(YS - cy) <= half_h)
    img += (m * a)[:, :, None] * col[None, None, :]


def envelope(t, i):
    if t < i:
        return t / i
    k = (t - i) / (1 - i)
    return 1 - k * k


def ease_out(t):
    k = 1 - t
    return 1 - k * k * k


def scene(draw, ox, oy):
    """A blocky caster on the left, a blocky creature where the beam lands."""
    cx, gy = ox + 36, oy + H - 14
    draw.rectangle([ox, gy, ox + W, oy + H], fill=(32, 30, 38))
    for x in range(ox, ox + W, PX):
        draw.line([x, gy, x, oy + H], fill=(40, 38, 48))
    draw.rectangle([cx - 8, gy - 34, cx + 8, gy], fill=(70, 74, 92))       # body
    draw.rectangle([cx - 7, gy - 50, cx + 7, gy - 35], fill=(196, 160, 128))  # head
    tx = ox + 36 + int(LEN * PX) + 10
    draw.rectangle([tx - 9, gy - 40, tx + 9, gy], fill=(64, 112, 64))
    draw.rectangle([tx - 8, gy - 56, tx + 8, gy - 41], fill=(84, 140, 84))


def hand(ox, oy):
    return ox + 36 + 10, oy + H - 14 - 38


def old_frame(img, row, tick):
    _, rarity, dps, pri, sec, hi = row
    hx, hy = hand(0, 0)
    x1 = hx + LEN * PX
    wbase = 0.32 + 0.06 * rarity
    for start in range(0, HELD_UNTIL, 5):  # one ribbon per pulse
        age = tick - start
        if age < 0 or age >= 7:
            continue
        t = age / 7
        w = wbase * (0.6 + 0.4 * envelope(t, 0.15))
        a = envelope(t, 0.1)
        ribbon(img, hx, x1, hy, w * 1.9, w * 1.9, rgb(pri), a * 0.55, a * 0.55)
        ribbon(img, hx, x1, hy, w * 0.75, w * 0.75, rgb(hi), a, a)
        glow(img, hx, hy, w * 1.6, rgb(pri), a * 0.7)
        glow(img, x1, hy, w * 2.2, rgb(hi), a * 0.8)


def new_frame(img, row, tick, rng):
    _, rarity, dps, pri, sec, hi = row
    hx, hy = hand(0, 0)
    x1 = hx + LEN * PX
    # The last pulse renews it at HELD_UNTIL - 1; it holds HOLD ticks more, then thins out over FADE.
    out = clamp((tick - (HELD_UNTIL - 1) - HOLD) / FADE, 0, 1) if tick >= HELD_UNTIL else 0
    if out >= 1:
        return
    age = tick
    ign = ease_out(age / IGNITE) * 1.35 if age < IGNITE else 1 + 0.35 * max(0, 1 - (age - IGNITE) / 5)
    wob = 1 + 0.05 * math.sin(tick * 1.9) + 0.03 * math.sin(tick * 5.3)
    w = width(dps) * ign * wob * (1 - out * out)
    a = 1 - out
    core = mix(hi, 0xFFFFFF, 0.55)
    taper = min(LEN * 0.4, 1.5) * PX
    for mul, col, al in ((2.6, rgb(sec), 0.4), (1.4, rgb(pri), 0.8), (0.5, core, 1.0)):
        ribbon(img, hx, hx + taper, hy, w * mul * 0.55, w * mul, col, a * al * 0.7, a * al)
        ribbon(img, hx + taper, x1, hy, w * mul, w * mul, col, a * al, a * al)
    n = frames(dps)
    speed = 0.5 + 0.15 * scale(dps)
    for i in range(n):
        k = (tick * speed / LEN + i / n) % 1.0
        half = w * (0.5 + 0.3 * k)
        edge = min(1, min(k * 6, (1 - k) * 4))
        bar(img, hx + k * LEN * PX, hy, half * 1.41 * PX, max(1.0, w * 0.07 * PX), rgb(hi), a * edge * 0.75)
    fl = 0.85 + 0.15 * math.sin(tick * 3.1)
    glow(img, hx, hy, w * 2.0 * fl, rgb(pri), a * 0.8)
    glow(img, hx, hy, w * 0.9, np.ones(3, np.float32), a * 0.7)
    glow(img, x1, hy, w * 3.0 * fl, rgb(hi), a * 0.85)
    glow(img, x1, hy, w * 1.3, core, a)


def blocky_motes(draw, ox, oy, row, tick, rng, new):
    """Element motes streaming down the beam (new) or flicked off each pulse (old), drawn as little squares."""
    _, rarity, dps, pri, sec, hi = row
    hx, hy = hand(ox, oy)
    if new:
        if tick >= HELD_UNTIL:
            return
        n = int(3 + LEN * (0.2 + 0.1 * min(3, scale(dps))))
        for i in range(n):
            x = hx + ((tick * 9 + i * 53) % int(LEN * PX))
            y = hy + rng.uniform(-1, 1) * width(dps) * PX * 0.5
            s = 2 + int(min(2, scale(dps)))
            c = tuple(int(v * 255) for v in rgb(hi if i % 2 else pri))
            draw.rectangle([x - s, y - s, x + s, y + s], fill=c)
        tx = hx + LEN * PX
        for i in range(int(1 + 1.2 * min(4, scale(dps)))):
            x = tx - rng.uniform(2, 18)
            y = hy + rng.uniform(-14, 14)
            c = tuple(int(v * 255) for v in rgb(sec))
            draw.rectangle([x - 2, y - 2, x + 2, y + 2], fill=c)
    else:
        if tick % 5 > 2 or tick >= HELD_UNTIL:
            return
        for i in range(6):
            x = hx + rng.uniform(0, LEN * PX)
            y = hy + rng.uniform(-6, 6) - (tick % 5) * 2
            c = tuple(int(v * 255) for v in rgb(pri))
            draw.rectangle([x - 2, y - 2, x + 2, y + 2], fill=c)


def render(out_dir):
    os.makedirs(out_dir, exist_ok=True)
    gap, head = 8, 26
    full_w = W * 2 + gap * 3
    full_h = head + (H + gap + 14) * len(ROWS) + gap
    frames_out = []
    rng = random.Random(4)
    for f in range(TICKS * SUB):
        tick = f / SUB
        canvas = Image.new("RGB", (full_w, full_h), (18, 17, 22))
        d = ImageDraw.Draw(canvas)
        d.text((gap + 4, 7), "before: a fresh ribbon every pulse", fill=(200, 200, 210))
        d.text((gap * 2 + W + 4, 7), "after (rf476): one held beam, as wide as it hits", fill=(200, 200, 210))
        for r, row in enumerate(ROWS):
            y0 = head + r * (H + gap + 14)
            d.text((gap + 4, y0), row[0], fill=(160, 160, 172))
            for col in (0, 1):
                ox = gap + col * (W + gap)
                panel = Image.new("RGB", (W, H), (0, 0, 0))
                pd = ImageDraw.Draw(panel)
                scene(pd, 0, 0)
                blocky_motes(pd, 0, 0, row, tick, rng, col == 1)
                base = np.array(panel, dtype=np.float32) / 255.0
                light = np.zeros((H, W, 3), np.float32)
                if col == 0:
                    old_frame(light, row, tick)
                else:
                    new_frame(light, row, tick, rng)
                img = np.clip(base + light, 0, 1)
                out = Image.fromarray((img * 255).astype(np.uint8))
                dx = dy = 0
                if col == 1 and tick < HELD_UNTIL + HOLD:
                    s = shake(row[2]) * (1.6 if tick < IGNITE else 1)
                    if s > 0:
                        dx = int(round(rng.uniform(-1, 1) * s * 14))
                        dy = int(round(rng.uniform(-1, 1) * s * 10))
                canvas.paste(out, (ox + dx, y0 + 14 + dy))
                if col == 1 and shake(row[2]) > 0:
                    d.text((ox + W - 120, y0), "view shakes", fill=(230, 170, 120))
        frames_out.append(canvas)
    gif = os.path.join(out_dir, "beams_before_after.gif")
    frames_out[0].save(gif, save_all=True, append_images=frames_out[1:], duration=int(1000 / (20 * SUB)), loop=0)
    frames_out[int(22 * SUB)].save(os.path.join(out_dir, "beams_before_after.png"))
    print(gif)


if __name__ == "__main__":
    render(sys.argv[1] if len(sys.argv) > 1 else ".")
