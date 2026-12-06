#!/usr/bin/env python3
"""Swatch items (create-tier plan 05): one small bound sample book per place, a 3D item model.

Same silhouette for every place, so the family reads: two cloth boards and a spine in the place's wall colour, a block of
page edges, the top board lifted open, three fanned sample cards sticking out of the fore-edge (each card's face a 4 x 3 px
chip of one of that place's textures) and a brass clasp, the one spot a hand goes. The chips tell the places apart.

Writes assets/relicforge/models/item/swatch_<place>.json and textures/item/swatch/{board,spine}_<place>.png, pages.png.
Run from the repo root: python3 tools/gen_swatches.py. Deterministic.
"""
import json, os, sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402
import soft_pass  # noqa: E402
from gen_backrooms import fit_uvs  # noqa: E402

A = 'src/main/resources/assets/relicforge'
T = f'{A}/textures/item/swatch'
B = 'relicforge:block/'

# place -> (wall texture its cloth takes its colour from, three chip textures with the 4x3 px spot each samples)
PLACES = {
    'lobby': ('backrooms_wallpaper_0', [('backrooms_wallpaper_0', 2, 6), ('backrooms_carpet', 5, 5), ('backrooms_ceiling', 3, 4)]),
    'pool_rooms': ('pool_tile_2', [('pool_tile_0', 0, 0), ('pool_tile_2', 0, 0), ('pool_tile_4', 0, 0)]),
    'hotel': ('hotel_wall_0', [('hotel_wall_0', 2, 2), ('hotel_carpet_0', 6, 6), ('hotel_marble', 4, 4)]),
    'boiler_rooms': ('boiler_brick_0', [('boiler_brick_0', 1, 1), ('steel_plate', 5, 5), ('boiler_floor_4', 0, 0)]),
    'parkade': ('parkade_floor_0', [('parkade_pillar_1', 2, 2), ('parkade_floor_0', 4, 4), ('sodium_lens_on', 6, 6)]),
    'library': ('library_wall_1', [('library_floor_0', 2, 2), ('library_bookshelf_0', 3, 2), ('library_baize', 4, 4)]),
    'school': ('school_wall_1', [('linoleum_0', 3, 3), ('chalkboard_0', 4, 4), ('locker_front_0', 2, 3)]),
    'mall': ('mall_wall_6', [('mall_tile_0', 3, 3), ('mall_wall_4', 4, 4), ('mall_tile_4', 4, 5)]),
}


def clamp(v):
    return max(8, min(247, int(round(v))))


def mean(tex):
    im = Image.open(f'{A}/textures/block/{tex}.png').convert('RGB')
    c = im.crop((0, 0, 16, 16))
    px = [c.getpixel((x, y)) for y in range(16) for x in range(16)]
    return tuple(sum(p[i] for p in px) / len(px) for i in range(3))


def cloth(base, seed, spine=False):
    """Bookcloth in vanilla's soft manner (plan 09 rev 2): one flat tone of the place's wall colour, lit top and left
    edge, shaded bottom and right edge, then soft_pass's weave (broad clumps and short horizontal streaks, no per-pixel
    noise). The spine is a step darker with two raised bands."""
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    k = 0.62 if spine else 0.82
    for y in range(16):
        for x in range(16):
            d = 0
            if y == 0 or x == 0:
                d = 24
            elif y == 15 or x == 15:
                d = -20
            if spine and y in (3, 12):
                d += 18
            elif spine and y in (4, 13):
                d -= 14
            px[x, y] = tuple(clamp(base[i] * k + d) for i in range(3)) + (255,)
    soft_pass._frame(im, 0, seed, 'grain', 0.045, 'v' if spine else 'h')
    return im


def pages(seed=77):
    """Page edges: thin cream leaves, every other one a shade under, a lit top edge, softened along the leaves."""
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        base = (226, 214, 186) if y % 2 == 0 else (206, 192, 162)
        for x in range(16):
            d = 22 if y == 0 else -18 if y == 15 else 0
            px[x, y] = tuple(clamp(base[i] + d) for i in range(3)) + (255,)
    soft_pass._frame(im, 0, seed, 'grain', 0.035, 'h')
    return im


def box(frm, to, faces, rot=None):
    e = {'from': list(frm), 'to': list(to), 'faces': faces}
    if rot:
        e['rotation'] = rot
    return e


def all_faces(tex, skip=()):
    return {f: {'texture': tex} for f in ('north', 'south', 'east', 'west', 'up', 'down') if f not in skip}


def model(place):
    chips = PLACES[place][1]
    textures = {'board': f'relicforge:item/swatch/board_{place}', 'spine': f'relicforge:item/swatch/spine_{place}',
                'pages': 'relicforge:item/swatch/pages', 'brass': B + 'kiln/brass'}
    els = [
        box((2, 0, 2), (14, 1, 14), all_faces('#board')),                                        # back board
        box((2.5, 1, 2.5), (13.5, 3, 13.5), all_faces('#pages', skip=('down', 'west'))),          # the leaves
        box((1, 0, 2), (2, 4, 14), all_faces('#spine')),                                          # spine
        box((2, 3, 2), (14, 4, 14), all_faces('#board'),                                          # front board, lifted
            {'angle': 22.5, 'axis': 'z', 'origin': [2, 3, 8]}),
        box((14, 0.25, 7), (14.75, 2, 9), all_faces('#brass')),                                   # the clasp
    ]
    for i, (tex, u, v) in enumerate(chips):
        key = f'chip{i}'
        textures[key] = B + tex
        y = 3 + 0.3 * i
        face = {'texture': f'#{key}', 'uv': [u, v, u + 4, v + 3], 'rotation': 90}
        edge = {'texture': '#pages'}
        els.append(box((7, y, 6), (16.5, y + 0.25, 10),
                       {'up': face, 'down': edge, 'east': edge, 'north': edge, 'south': edge},
                       {'angle': (-22.5, 0, 22.5)[i], 'axis': 'y', 'origin': [7, y, 8]}))
    m = {'parent': 'minecraft:block/block', 'textures': dict(textures, particle=textures['board']), 'elements': els}
    fit_uvs(m)
    return zfight.tidy(m)


def main():
    os.makedirs(T, exist_ok=True)
    pages().save(f'{T}/pages.png')
    for i, (place, (wall, _)) in enumerate(PLACES.items()):
        base = mean(wall)
        cloth(base, 100 + i).save(f'{T}/board_{place}.png')
        cloth(base, 200 + i, spine=True).save(f'{T}/spine_{place}.png')
        with open(f'{A}/models/item/swatch_{place}.json', 'w') as f:
            json.dump(model(place), f, indent=1)
            f.write('\n')
    print(f'{len(PLACES)} swatches')


if __name__ == '__main__':
    main()
