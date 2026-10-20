#!/usr/bin/env python3
"""Ring one's obstacle blocks (the flesh ring's seeded segments): the cyst and the vein canal.

Run from the repository root: python3 tools/gen_flesh_blocks.py
Writes textures, block models and blockstates beside gen_inside_blocks.py's, in the same look (its palette and helpers).

archivist_cyst   a yellow pustule in a collar of tissue, its fluid glowing on the beat; open=true: the burst husk.
archivist_canal  a vein canal's bed: dark lumen, its up face carrying chevrons of the Blight's light that stream the way
                 the current runs (+x, blue); back=true runs against the ring (-x, violet).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from gen_inside_blocks import (FACES, FRAMES, MODELS, STATES, TISSUE, TISSUE_DEEP, CHITIN, ANNEX, beat, glow_from,  # noqa: E402
                               img, mix, model, noise, px, save_png, shade, smooth, write)

CYST_SKIN = (0xE8, 0xC8, 0x5A)
CYST_FLUID = (0xFF, 0xE0, 0x5C)
CYST_GLOW = (0xFF, 0xD2, 0x40)
CYST_GREEN = (0x9C, 0xB8, 0x3A)
HUSK = (0x6E, 0x5A, 0x34)
LUMEN = (0x1A, 0x1C, 0x2A)
BACK_GLOW = (0xA8, 0x6C, 0xFF)


def cyst():
    """A pustule: a tissue collar at the block's edge, inside it taut yellow skin, a greener blush, the fluid lit."""
    im = img()
    mask = [[0.0] * 16 for _ in range(16)]
    n = noise(611)
    s = smooth(612, 4)
    for y in range(16):
        for x in range(16):
            r = max(abs(x - 7.5), abs(y - 7.5)) * 0.55 + ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5 * 0.45
            if r > 7.0:
                c = shade(mix(TISSUE, TISSUE_DEEP, 0.4), 0.92 + 0.05 * n[y][x])
            elif r > 6.0:
                c = shade(mix(CYST_SKIN, TISSUE_DEEP, 0.55), 0.85)
            else:
                c = mix(CYST_SKIN, CYST_GREEN, max(0.0, s[y][x]) * 0.6)
                c = shade(c, 1.08 - 0.05 * r / 6 + 0.04 * n[y][x])
                if (x - 5) ** 2 + (y - 5) ** 2 < 3:
                    c = mix(c, (0xFF, 0xF6, 0xD0), 0.7)  # the sheen
                mask[y][x] = max(0.0, 0.75 - r / 9) + 0.1 * max(0.0, s[y][x])
            im.putpixel((x, y), px(c))
    return im, mask


def cyst_open():
    """The burst husk: torn skin curled back round a dark wet hollow."""
    im = img()
    n = noise(621)
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if r > 7.0:
                c = shade(mix(TISSUE, TISSUE_DEEP, 0.4), 0.92 + 0.05 * n[y][x])
            elif r > 4.5 + 1.2 * n[y][x]:
                c = shade(mix(HUSK, CYST_SKIN, 0.35), 0.85 + 0.1 * n[y][x])  # the curled lip
            else:
                c = shade(mix(LUMEN, HUSK, 0.3), 0.8 + 0.15 * (r / 5))
            im.putpixel((x, y), px(c))
    return im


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
    im, mask = cyst()
    save_png(im, 'archivist_cyst', False)
    save_png(glow_from(mask, CYST_GLOW, True), 'archivist_cyst_glow', True)
    save_png(cyst_open(), 'archivist_cyst_open', False)
    save_png(canal_side(), 'archivist_canal_side', False)
    for back in (False, True):
        sfx = '_back' if back else ''
        save_png(canal_top(back), 'archivist_canal_top' + sfx, False)
        save_png(canal_glow(back), 'archivist_canal_top' + sfx + '_glow', True)

    t = 'relicforge:block/archivist_cyst'
    m = model({f: 'all' for f in FACES}, {f: 'glow' for f in FACES})
    m['textures'] = {'particle': t, 'all': t, 'glow': t + '_glow'}
    write(os.path.join(MODELS, 'archivist_cyst.json'), m)
    t = 'relicforge:block/archivist_cyst_open'
    m = model({f: 'all' for f in FACES})
    m['textures'] = {'particle': t, 'all': t}
    write(os.path.join(MODELS, 'archivist_cyst_open.json'), m)
    write(os.path.join(STATES, 'archivist_cyst.json'), {'variants': {
        'open=false': {'model': 'relicforge:block/archivist_cyst'},
        'open=true': {'model': 'relicforge:block/archivist_cyst_open'}}})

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
