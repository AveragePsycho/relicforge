#!/usr/bin/env python3
"""rf779: the molten metal textures ClientCastFx draws with, in place of vanilla lava.

Greyscale (the client tints them to each melt's colour and glow, see ClientCastFx.molten), tileable, animated:
  block/molten_still.png  a slow churning surface: bright liquid cells with a darker crust drifting between them.
  block/molten_flow.png   running metal: streaks along the flow that scroll one pixel a frame towards +v, so a quad
                          whose v runs with the flow (top to bottom on a falling stream) moves the right way.
Run from the repo root: python3 tools/gen_molten.py. Deterministic.
"""
import json, os
import numpy as np
from PIL import Image

OUT = 'src/main/resources/assets/relicforge/textures/block'
N = 16


def waves(rng, size, terms, freqs):
    """A tileable field: a sum of plane waves with whole-number frequencies over size px, random phases."""
    y, x = np.mgrid[0:size, 0:size] / size * 2 * np.pi
    v = np.zeros((size, size))
    for _ in range(terms):
        fx, fy = rng.integers(-freqs, freqs + 1, 2)
        if fx == 0 and fy == 0:
            fx = 1
        v += np.cos(fx * x + fy * y + rng.random() * 2 * np.pi) / np.hypot(fx, fy)
    return (v - v.min()) / (v.max() - v.min())


def to_img(v):
    v = np.clip(v, 0, 1)
    px = (v * 255).astype(np.uint8)
    return np.stack([px, px, px, np.full_like(px, 255)], -1)


def down(v):
    n = v.shape[0] // 16
    return v.reshape(16, n, 16, n).mean(axis=(1, 3))


def still():
    """Churning: a warped wave field whose warp loops over the frames; thin dim crust veins, bright hot cores."""
    rng = np.random.default_rng(778)
    frames, big = 32, 64
    base = [waves(rng, big, 10, 3) for _ in range(2)]
    warp = [waves(rng, big, 6, 2) for _ in range(4)]
    y, x = np.mgrid[0:big, 0:big]
    out = []
    for k in range(frames):
        t = k / frames * 2 * np.pi
        wx = (warp[0] * np.cos(t) + warp[1] * np.sin(t)) * big * 0.18
        wy = (warp[2] * np.cos(t) + warp[3] * np.sin(t)) * big * 0.18
        xi = (x + wx).astype(int) % big
        yi = (y + wy).astype(int) % big
        v = 0.6 * base[0][yi, xi] + 0.4 * base[1][(yi + 17) % big, (xi + 9) % big]
        vein = np.exp(-((v - 0.42) / 0.035) ** 2)
        lum = 0.74 + 0.26 * np.clip((v - 0.5) * 2.5, -1, 1) - 0.22 * vein
        out.append(to_img(down(lum)))
    return np.concatenate(out, 0), 2


def flow():
    """Running: streaks along v, wrapped at 16 px; each frame is the last moved one pixel towards +v."""
    rng = np.random.default_rng(779)
    big = 64
    y, x = np.mgrid[0:big, 0:big] / big * 2 * np.pi
    v = np.zeros((big, big))
    for _ in range(9):
        fx = rng.integers(1, 6)
        fy = rng.integers(-1, 2)
        v += np.cos(fx * x + fy * y + rng.random() * 6.283) / fx
    v = (v - v.min()) / (v.max() - v.min())
    lum = 0.72 + 0.28 * np.clip((v - 0.5) * 2.2, -1, 1)
    lum = down(lum)
    out = [to_img(np.roll(lum, k, axis=0)) for k in range(16)]
    return np.concatenate(out, 0), 1


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, fn in (('molten_still', still), ('molten_flow', flow)):
        px, frametime = fn()
        Image.fromarray(px, 'RGBA').save(f'{OUT}/{name}.png')
        with open(f'{OUT}/{name}.png.mcmeta', 'w') as f:
            json.dump({'animation': {'frametime': frametime, 'interpolate': True}}, f, indent=1)
            f.write('\n')
        print(name, px.shape)


if __name__ == '__main__':
    main()
