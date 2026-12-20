#!/usr/bin/env python3
"""The Bloom's particulate film textures (thread G v3, approved by Jams 2026-12-15 as V1 A).

One speck field covers the whole world: every film face takes its texels from its place in a 256 px field that tiles
every 16 blocks (client/bloom/FilmModel), so neighbouring blocks carry the pattern on instead of each repeating it.
How much of the field shows is a threshold: thin film shows only the field's deep clumps, thick film nearly all of it.
The model blends the threshold across each block's corners in 4 px steps, picking one of LEVELS for each step, so this
writes one texture per level (alpha = film or none, cutout). Walls read the same textures half a period over.

Writes assets/relicforge/textures/block/bloom/film_field/{overgrown,ashen}_{0..5}.png and film_{,ashen_}{1,2,3}.png
(16 px crops: the fallback model, the item and the breaking particles), and the field itself as bytes
(assets/relicforge/bloom/film_field.bin, 256 x 256, row = v) for the near detail's raised specks
(client/bloom/FilmDetail). Keep LEVELS in step with core FilmPattern.LEVELS.

Run from the repo root: python3 tools/gen_bloom_film.py. Deterministic.
"""
import os
import numpy as np
from PIL import Image

ROOT = 'src/main/resources/assets/relicforge/textures/block/bloom'
PERIOD = 256
LEVELS = [0.16, 0.26, 0.36, 0.47, 0.60, 0.76]
FRINGE = 0.13
PAL = {
    'overgrown': dict(m1=0x66733F, m2=0x4E5E30, m3=0x8E9566, spot=0xE4DDB8, deep=0x3E4A26),
    # Ashen (Jams 2026-12-20: the pale mould read as pigeon droppings): soot and charcoal, ash grey highlights, ember specks.
    'ashen': dict(m1=0x3B3734, m2=0x2B2826, m3=0x67615B, spot=0xF2A050, deep=0x1F1D1C),
}


def _value(rng, scale):
    n = PERIOD // scale
    lat = rng.random((n, n))
    u = np.arange(PERIOD) / scale
    i0 = np.floor(u).astype(int) % n
    i1 = (i0 + 1) % n
    t = u - np.floor(u)
    t = t * t * (3 - 2 * t)
    a = lat[i0][:, i0] * (1 - t)[None, :] + lat[i0][:, i1] * t[None, :]
    b = lat[i1][:, i0] * (1 - t)[None, :] + lat[i1][:, i1] * t[None, :]
    return a * (1 - t)[:, None] + b * t[:, None]


def field():
    """[v, u] in 0..1, tileable: clumps (32 px), patches (8 px), grain (2 px)."""
    f = 0.55 * _value(np.random.default_rng(11), 32) + 0.30 * _value(np.random.default_rng(12), 8) \
        + 0.15 * _value(np.random.default_rng(13), 2)
    f = (f - f.mean()) / (f.std() * 3.2) + 0.5
    return np.clip(f, 0, 0.999)


def hashes(salt):
    return np.random.default_rng(1000 + salt).random((PERIOD, PERIOD))


def rgb(h):
    return np.array([(h >> 16) & 255, (h >> 8) & 255, h & 255], dtype=float)


def paint(biome, thr, F, H):
    """RGBA for one level: film where the field is under thr, its edge breaking into loose specks."""
    p = PAL[biome]
    out = np.zeros((PERIOD, PERIOD, 4), dtype=np.uint8)
    r_edge, r_col, r_mix, r_bright, r_pick = H
    depth = thr - F
    for v in range(PERIOD):
        for u in range(PERIOD):
            n, d = F[v, u], depth[v, u]
            if d <= 0:
                x = -d / FRINGE
                if x >= 1 or r_edge[v, u] > (1 - x) ** 2 * 0.45:
                    continue
                c = p['m3'] if r_pick[v, u] < 0.6 else p['spot']
            else:
                r = r_col[v, u]
                if r < 0.035:
                    c = p['spot']
                elif d > 0.28:
                    c = p['deep'] if r < 0.45 else p['m2']
                elif d > 0.12:
                    c = p['m2'] if r < 0.5 else p['m1']
                else:
                    c = p['m1'] if r < 0.6 else p['m3']
            col = rgb(c) * (0.92 + 0.16 * r_bright[v, u])
            out[v, u, :3] = np.clip(col, 0, 255).astype(np.uint8)
            out[v, u, 3] = 255
    return Image.fromarray(out, 'RGBA')


def main():
    F = field()
    H = [hashes(s) for s in range(5)]
    os.makedirs(f'{ROOT}/film_field', exist_ok=True)
    for biome in PAL:
        for i, thr in enumerate(LEVELS):
            im = paint(biome, thr, F, H)
            im.save(f'{ROOT}/film_field/{biome}_{i}.png')
            # fallbacks: tier 1..3 show levels 2, 4, 5
            if i in (2, 4, 5):
                t = {2: 1, 4: 2, 5: 3}[i]
                crop = im.crop((64, 64, 80, 80))
                crop.save(f'{ROOT}/film_{"ashen_" if biome == "ashen" else ""}{t}.png')
    os.makedirs('src/main/resources/assets/relicforge/bloom', exist_ok=True)
    with open('src/main/resources/assets/relicforge/bloom/film_field.bin', 'wb') as f:
        f.write(np.clip(F * 256, 0, 255).astype(np.uint8).tobytes())
    print('film field: %d levels x %d biomes' % (len(LEVELS), len(PAL)))


if __name__ == '__main__':
    main()
