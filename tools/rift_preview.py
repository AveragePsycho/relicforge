#!/usr/bin/env python3
"""Offline preview of the Transcendence Trial's rift (core/visual/RiftShape.java, mirrored here).

Renders the tear opening (front view) and a walk round it (perspective, stars seen through it with parallax), and
writes tools/rift_preview/rift.gif plus a contact sheet. Usage: python3 tools/rift_preview.py
"""
import math
import os

from PIL import Image, ImageDraw

HALF_HEIGHT, HALF_WIDTH, FLAPS = 4.5, 2.2, 7
SEED = 12345
RGB = (0xFF, 0xF1, 0xC4)
OUT = os.path.join(os.path.dirname(__file__), "rift_preview")


def tri(x):
    f = x / (2 * math.pi)
    f -= math.floor(f)
    return 4 * abs(f - 0.5) - 1


def edge(t, side, opn, seed=SEED):
    if t <= -1 or t >= 1 or opn <= 0:
        return 0
    p1 = (seed % 97) * 0.37 + (1.9 if side > 0 else 0)
    p2 = (seed % 89) * 0.53 + (4.1 if side > 0 else 0)
    jag = 0.55 * math.sin(13 * t + p1) + 0.45 * tri(23 * t + p2)
    body = (1 - t * t) ** 0.9
    return HALF_WIDTH * opn ** 0.8 * body * (1 + 0.22 * jag)


def spine(t, seed=SEED):
    return 0.25 * math.sin(2.3 * t + (seed % 31) * 0.2)


def flap(i, side, opn, seed=SEED):
    t = -0.8 + 1.6 * (i + 0.5) / FLAPS + 0.04 * math.sin(i * 7.3 + seed % 13)
    dt = 0.09
    mid = spine(t, seed)
    ua = mid + side * edge(t - dt, side, opn, seed)
    ub = mid + side * edge(t + dt, side, opn, seed)
    ut = mid + side * edge(t, side, opn, seed)
    ln = 0.9 * opn ** 0.7 * (1 - t * t) * (0.7 + 0.3 * abs(math.sin(i * 3.1 + seed % 7)))
    curl = opn * math.radians(70)
    return [(ua, (t - dt) * HALF_HEIGHT, 0), (ub, (t + dt) * HALF_HEIGHT, 0),
            (ut + side * ln * math.cos(curl), t * HALF_HEIGHT + 0.15 * math.sin(i * 5.7), ln * math.sin(curl))]


def inside(u, v, opn, seed=SEED):
    t = v / HALF_HEIGHT
    if t <= -1 or t >= 1:
        return False
    d = u - spine(t, seed)
    return -d < edge(t, -1, opn, seed) if d < 0 else d < edge(t, 1, opn, seed)


def opening(age):
    if age <= 0:
        return 0
    x = min(1, age / 60.0)
    return 0.08 + 0.92 * (1 - (1 - x) ** 3)


M64 = (1 << 64) - 1


def star(i, seed=SEED):
    h = (seed * 0x9E3779B97F4A7C15 + i * 0xC2B2AE3D27D4EB4F) & M64
    h ^= h >> 31
    a = ((h & 0xFFFF) / 65535.0) * 2 * math.pi
    r = math.sqrt(((h >> 16) & 0xFFFF) / 65535.0)
    depth = 40 + 40 * (((h >> 32) & 0xFFFF) / 65535.0)
    size = 0.5 + 1.5 * ((((h >> 48) & 0xFFFF) / 65535.0) ** 3)
    return (math.cos(a) * r * depth * 0.9, math.sin(a) * r * depth * 0.9, depth, size)


STARS = [star(i) for i in range(520)]
W, H = 360, 360


def render(opn, yaw_deg, dist=12.0, t=0.0):
    """The rift in a sky-blue world, seen from yaw_deg round it at dist blocks (perspective, eye level with its middle)."""
    img = Image.new("RGB", (W, H), (140, 180, 230))
    d = ImageDraw.Draw(img)
    # Ground far below and a hint of the ladder top platform.
    yaw = math.radians(yaw_deg)
    cam = (math.sin(yaw) * dist, 0.5, math.cos(yaw) * dist)  # rift plane is z=0, normal +z
    fwd = (-cam[0], -cam[1] * 0, -cam[2])
    fl = math.hypot(fwd[0], fwd[2])
    fwd = (fwd[0] / fl, 0, fwd[2] / fl)
    right = (fwd[2], 0, -fwd[0])
    f = 300.0

    def proj(p):
        rel = (p[0] - cam[0], p[1] - cam[1], p[2] - cam[2])
        z = rel[0] * fwd[0] + rel[2] * fwd[2]
        if z <= 0.1:
            return None
        x = rel[0] * right[0] + rel[2] * right[2]
        y = rel[1]
        return (W / 2 + f * x / z, H / 2 - f * y / z)

    # Platform disc.
    for k in range(48):
        a0, a1 = 2 * math.pi * k / 48, 2 * math.pi * (k + 1) / 48
        pts = [proj((0, -5.6, 0)), proj((7 * math.cos(a0), -5.6, 7 * math.sin(a0))), proj((7 * math.cos(a1), -5.6, 7 * math.sin(a1)))]
        if None not in pts:
            d.polygon(pts, fill=(222, 214, 196))

    # The void: horizontal strips.
    steps = 72
    side_sign = 1 if cam[2] >= 0 else -1
    for k in range(steps):
        t0, t1 = -1 + 2 * k / steps, -1 + 2 * (k + 1) / steps
        quad = []
        for (tt, sd) in ((t0, -1), (t0, 1), (t1, 1), (t1, -1)):
            u = spine(tt) + sd * edge(tt, sd, opn)
            quad.append(proj((u, tt * HALF_HEIGHT, 0)))
        if None not in quad:
            d.polygon(quad, fill=(10, 8, 24))
    # Stars behind the plane, on the far side from the camera: drawn where the ray to them passes through the tear.
    for (su, sv, depth, size) in STARS:
        p = (su, sv, -side_sign * depth)
        # ray from cam to p crosses z=0 at s
        s = cam[2] / (cam[2] - p[2])
        hit = (cam[0] + (p[0] - cam[0]) * s, cam[1] + (p[1] - cam[1]) * s)
        if not inside(hit[0], hit[1], opn):
            continue
        q = proj((hit[0], hit[1], 0))
        if q is None:
            continue
        tw = 0.6 + 0.4 * math.sin(t * 0.2 + su)
        r = max(0.6, size * 1.2)
        c = (int(255 * tw), int(250 * tw), int(235 * tw))
        d.ellipse([q[0] - r, q[1] - r, q[0] + r, q[1] + r], fill=c)
    # Glowing rim.
    for sd in (-1, 1):
        prev = None
        for k in range(steps + 1):
            tt = -1 + 2 * k / steps
            u = spine(tt) + sd * edge(tt, sd, opn)
            q = proj((u, tt * HALF_HEIGHT, 0))
            if prev and q:
                d.line([prev, q], fill=RGB, width=3)
            prev = q
    # Peeling flaps (a lighter, see-through-ish air).
    for sd in (-1, 1):
        for i in range(FLAPS):
            pts = [proj((p[0], p[1], p[2] * side_sign)) for p in flap(i, sd, opn)]
            if None not in pts:
                d.polygon(pts, fill=(205, 222, 245), outline=RGB)
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    frames = []
    for age in range(0, 80, 4):
        frames.append(render(opening(age), 0, t=age))
    for yaw in range(0, 360, 12):
        frames.append(render(1.0, yaw, t=80 + yaw))
    frames[0].save(os.path.join(OUT, "rift.gif"), save_all=True, append_images=frames[1:], duration=80, loop=0)
    sheet = Image.new("RGB", (W * 4, H * 2))
    picks = [render(opening(a), 0) for a in (4, 16, 32, 80)] + [render(1.0, y) for y in (30, 70, 110, 180)]
    for i, im in enumerate(picks):
        sheet.paste(im, ((i % 4) * W, (i // 4) * H))
    sheet.save(os.path.join(OUT, "rift_sheet.png"))
    print("wrote", OUT)


if __name__ == "__main__":
    main()
