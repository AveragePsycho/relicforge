"""Generates the fold blocks' textures (rf58): the membrane that walls a pocket realm in (animated)
and the threshold rune left where folded space was. Pure Python, no PIL: python3 tools/gen_fold_textures.py"""
import math, os, struct, zlib

OUT = os.path.join(os.path.dirname(__file__), "..", "src/main/resources/assets/relicforge/textures/block")


def png(path, w, h, px):
    raw = b"".join(b"\x00" + bytes(c for p in px[y * w:(y + 1) * w] for c in p) for y in range(h))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(data)


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(len(a)))


DEEP = (8, 14, 22, 235)
TEAL = (127, 224, 208, 255)
PALE = (220, 255, 250, 255)
VOID = (5, 4, 12, 255)
CREASE = (52, 34, 92, 255)


def hash2(x, y, s):
    n = (x * 374761393 + y * 668265263 + s * 2147483647) & 0xffffffff
    n = (n ^ (n >> 13)) * 1274126177 & 0xffffffff
    return (n ^ (n >> 16)) / 0xffffffff


def membrane(frames=16):
    w, h = 16, 16 * frames
    px = []
    for f in range(frames):
        t = f / frames
        for y in range(16):
            for x in range(16):
                # Folded lines: two sets of slow sine creases drifting across, and faint stars.
                a = math.sin((x * 0.55 + y * 0.25) + t * 2 * math.pi)
                b = math.sin((y * 0.6 - x * 0.2) - t * 2 * math.pi * 2 + 1.3)
                # photo booth 2026-12-07: a dark motif, the void showing through (in the world FoldMembraneRenderer
                # draws the end portal's starfield; this is its item and its particles)
                crease = max(0.0, 1 - abs(a + b) * 1.6)
                c = mix(VOID, CREASE, crease * 0.6)
                star = hash2(x, y, 7)
                if star > 0.94:
                    tw = 0.5 + 0.5 * math.sin(t * 2 * math.pi * 3 + star * 40)
                    c = mix(c, PALE, tw)
                px.append(c)
    png(os.path.join(OUT, "fold_membrane.png"), w, h, px)
    with open(os.path.join(OUT, "fold_membrane.png.mcmeta"), "w") as fh:
        fh.write('{\n  "animation": {\n    "frametime": 3,\n    "interpolate": true\n  }\n}\n')


def threshold(frames=8):
    w, h = 16, 16 * frames
    px = []
    for f in range(frames):
        t = f / frames
        for y in range(16):
            for x in range(16):
                dx, dy = x - 7.5, y - 7.5
                r = math.hypot(dx, dy)
                ang = math.atan2(dy, dx)
                c = (0, 0, 0, 0)
                ring = max(0.0, 1 - abs(r - 6.5) * 1.4)
                inner = max(0.0, 1 - abs(r - 3.5) * 1.6)
                spokes = max(0.0, math.cos(ang * 4 + t * 2 * math.pi)) ** 6 * (1 if 3.5 < r < 6.5 else 0)
                glow = max(ring, inner * 0.8, spokes * 0.9)
                if r < 3:
                    c = mix(DEEP, TEAL, 0.25 + 0.2 * math.sin(t * 2 * math.pi))
                if glow > 0.05:
                    c = mix(TEAL, PALE, glow * (0.6 + 0.4 * math.sin(t * 2 * math.pi + r)))
                    c = (c[0], c[1], c[2], int(120 + 135 * glow))
                px.append(c)
    png(os.path.join(OUT, "fold_threshold.png"), w, h, px)
    with open(os.path.join(OUT, "fold_threshold.png.mcmeta"), "w") as fh:
        fh.write('{\n  "animation": {\n    "frametime": 4,\n    "interpolate": true\n  }\n}\n')


if __name__ == "__main__":
    membrane()
    threshold()
