#!/usr/bin/env python3
"""Ring one's obstacle blocks (the flesh ring's seeded segments): the vein canal (the cyst moved to the blocks redo).

Run from the repository root: python3 tools/gen_flesh_blocks.py
Writes textures, block models and blockstates beside gen_inside_blocks.py's, in the same look (its palette and helpers).

archivist_cyst   no longer here: Jams' stepped blisters (pixel domes with a lit yolk eye, low dark blisters at a
                 patch's edge, the burst husk a torn hollow) are drawn by tools/gen_inside_blocks_v2.py.
archivist_canal  a vein canal's bed: dark lumen, its up face carrying chevrons of the Blight's light that stream the way
                 the current runs (+x, blue); back=true runs against the ring (-x, violet).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from gen_inside_blocks import (FACES, FRAMES, MODELS, STATES, TISSUE_DEEP, CHITIN, ANNEX, beat,  # noqa: E402
                               img, mix, model, noise, px, save_png, shade, write)

LUMEN = (0x1A, 0x1C, 0x2A)
BACK_GLOW = (0xA8, 0x6C, 0xFF)


def canal_side():
    """The canal bed's sides and underside: dark lumen wall in soft rings."""
    im = img()
    n = noise(631)
    for y in range(16):
        for x in range(16):
            c = shade(mix(LUMEN, CHITIN, 0.4), 1.0 + 0.12 * n[y][x] + (0.1 if y % 4 == 0 else 0))
            im.putpixel((x, y), px(c))
    return im


def chevron(x, y, back):
    """Strength 0..1 of the chevron lines at a pixel: two chevrons a block, pointing +x (or -x when back)."""
    u = (15 - x) if back else x
    d = (u + abs(y - 7.5)) % 8
    return 1.0 if d < 2 else (0.35 if d < 3 else 0.0)


def canal_top(back):
    base = img()
    n = noise(641 + back)
    for y in range(16):
        for x in range(16):
            c = shade(LUMEN, 1.0 + 0.1 * n[y][x])
            if y in (0, 15):
                c = shade(mix(TISSUE_DEEP, LUMEN, 0.5), 0.9)
            elif chevron(x, y, back) > 0.5:
                c = mix(c, BACK_GLOW if back else ANNEX, 0.45)
            base.putpixel((x, y), px(c))
    return base


def canal_glow(back):
    """The chevrons' light, streaming one block along the current over the animation, brightening on the beat."""
    colour = BACK_GLOW if back else ANNEX
    out = img(16 * FRAMES)
    for t in range(FRAMES):
        shift = (t * 8) // FRAMES  # one chevron's spacing a cycle, so the loop is seamless
        b = 0.6 + 0.4 * beat(t)
        for y in range(1, 15):
            for x in range(16):
                sx = (x - shift) % 16 if not back else (x + shift) % 16
                m = chevron(sx, y, back) * b
                if m <= 0.02:
                    continue
                c = mix(colour, (255, 255, 255), max(0.0, m - 0.8) * 1.6)
                out.putpixel((x, y + 16 * t), px(c, int(255 * min(1.0, 0.25 + m * 0.8))))
    return out


def main():
    save_png(canal_side(), 'archivist_canal_side', False)
    for back in (False, True):
        sfx = '_back' if back else ''
        save_png(canal_top(back), 'archivist_canal_top' + sfx, False)
        save_png(canal_glow(back), 'archivist_canal_top' + sfx + '_glow', True)

    # the canal: its lit top only; the chevrons point along +x, the way the ring runs
    canal = {}
    for back in (False, True):
        sfx = '_back' if back else ''
        top, side = 'relicforge:block/archivist_canal_top' + sfx, 'relicforge:block/archivist_canal_side'
        faces = {f: ('top' if f == 'up' else 'side') for f in FACES}
        m = model(faces)
        m['elements'].append({'from': [-0.01, -0.01, -0.01], 'to': [16.01, 16.01, 16.01], 'shade': False,
                              'forge_data': {'block_light': 15, 'sky_light': 15},
                              'faces': {'up': {'texture': '#top_glow', 'cullface': 'up'}}})
        m['render_type'] = 'minecraft:cutout'
        m['textures'] = {'particle': top, 'top': top, 'side': side, 'top_glow': top + '_glow'}
        write(os.path.join(MODELS, 'archivist_canal' + sfx + '.json'), m)
        canal['back=' + str(back).lower()] = {'model': 'relicforge:block/archivist_canal' + sfx}
    write(os.path.join(STATES, 'archivist_canal.json'), {'variants': canal})


if __name__ == '__main__':
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
