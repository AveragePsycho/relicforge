#!/usr/bin/env python3
"""Station floors (Jams 2026-11-08): the bodies a station's core stands on, joined into one floor side by side.

  "The soul font rim ... let's change it to be a font dais with the font resting on top of a floor/pyramid of them."
  "A similar change is needed for the planishing floor ... but a dais doesn't work for their aesthetic."

Both are full blocks (block.forge.JoinedFloorBlock) with north/east/south/west joins: a side touching another of the same
block has no edge, so a floor of them reads as one floor and a stepped pyramid as steps, its border only round the
outside. workshop.Stations reads the body under the core (core.workshop.StationBody.Spec.under).

  Font Dais (block id font_rim, kept so placed blocks stay): polished blackstone, a plinth and a cap moulding round the
  outside with a soul-fire band glowing under the cap, a stone pillar on each outer corner.
  Circle Flagstone (the Attunement Circle's floor): polished deepslate, a line of amethyst under its kerb.
  Planishing Floor: a hammered steel deck over seared stone (the workshop set), an iron kerb with brass rivets round the
  outside.

Pieces are north/north-west based; the multipart blockstate turns them (corner logic as the Kiln Tank's).
Writes textures workshop/planish.png and workshop/soul_band.png (+ .mcmeta), models, blockstates, item models.
Run from the repo root: python3 tools/gen_station_floors.py. Deterministic.
"""
import copy, json, os, random, sys

from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402
from gen_backrooms import fit_uvs  # noqa: E402

A = 'src/main/resources/assets/relicforge'
W = 'relicforge:block/workshop/'
K = 'relicforge:block/kiln/'
V = 'minecraft:block/'
FACES = ('north', 'south', 'east', 'west', 'up', 'down')
ROT = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
CORNER = {'north': 'west', 'east': 'north', 'south': 'east', 'west': 'south'}   # each side's corner partner, turned


def box(frm, to, tex, faces=FACES, shade=True, **per):
    el = {'from': list(frm), 'to': list(to), 'faces': {f: {'texture': '#' + per.get(f, tex)} for f in faces}}
    if not shade:
        el['shade'] = False
    return el


def west(els):
    """North-side pieces turned to the west side (about the block centre), for a corner's other run."""
    out = []
    for e in copy.deepcopy(els):
        (x0, y0, z0), (x1, y1, z1) = e['from'], e['to']
        e['from'], e['to'] = [z0, y0, 16 - x1], [z1, y1, 16 - x0]
        m = {'north': 'west', 'west': 'south', 'south': 'east', 'east': 'north'}
        e['faces'] = {m.get(f, f): v for f, v in e['faces'].items()}
        out.append(e)
    return out


# ---- textures --------------------------------------------------------------------------------------------------------
def textures():
    """Hammered steel for the planishing deck; a soul-fire band (animated) for the dais."""
    rnd = random.Random(786)
    im = Image.new('RGBA', (16, 16))
    for x in range(16):
        for y in range(16):
            v = 104 + rnd.randint(-5, 5)
            im.putpixel((x, y), (v - 6, v - 2, v + 6, 255))
    for _ in range(9):  # hammer dimples: a lit rim up-left, a shadow down-right
        cx, cy = rnd.randrange(16), rnd.randrange(16)
        for dx, dy, d in ((-1, -1, 22), (0, -1, 16), (-1, 0, 16), (1, 1, -20), (0, 1, -12), (1, 0, -12), (0, 0, -6)):
            x, y = (cx + dx) % 16, (cy + dy) % 16
            r, g, b, a = im.getpixel((x, y))
            im.putpixel((x, y), (max(0, min(255, r + d)), max(0, min(255, g + d)), max(0, min(255, b + d)), a))
    im.save(f'{A}/textures/block/workshop/planish.png')

    frames = 4
    band = Image.new('RGBA', (16, 16 * frames))
    for f in range(frames):
        for x in range(16):
            flick = rnd.randint(-18, 18)
            for y in range(16):
                t = abs(y - 7.5) / 8  # bright at the middle line
                base = 1 - t
                r = int(40 + 50 * base + flick * 0.3)
                g = int(150 + 90 * base + flick)
                b = int(170 + 80 * base + flick)
                band.putpixel((x, f * 16 + y), (max(0, min(255, r)), max(0, min(255, g)), max(0, min(255, b)), 255))
    band.save(f'{A}/textures/block/workshop/soul_band.png')
    write(f'{A}/textures/block/workshop/soul_band.png.mcmeta', {'animation': {'frametime': 4, 'interpolate': True}})


# ---- Font Dais ----------------------------------------------------------------------------------------------------------
DAIS_T = {'stone': V + 'polished_blackstone', 'brick': V + 'polished_blackstone_bricks', 'pillar': V + 'chiseled_polished_blackstone',
          'soul': W + 'soul_band'}


def dais_profile(x0, x1):
    """The outside face of a dais along north between x0 and x1: plinth, recessed brick wall, soul band, cap."""
    return [box((x0, 0, 0), (x1, 2, 1), 'stone', faces=('north', 'up', 'down')),
            box((x0, 2, 1), (x1, 11, 1), 'brick', faces=('north',)),
            box((x0, 11, 1), (x1, 12.5, 1), 'soul', faces=('north',), shade=False),
            box((x0, 12.5, 0), (x1, 16, 1), 'stone', faces=('north', 'up', 'down'))]


def dais():
    core = [box((1, 0, 1), (15, 16, 15), 'stone', faces=('up', 'down'))]
    joined = [box((1, 0, 0), (15, 16, 1), 'stone', faces=('up', 'down'))]
    edge = dais_profile(1, 15)
    fill = [box((0, 0, 0), (1, 16, 1), 'stone', faces=('up', 'down'))]
    post = [box((0, 0, 0), (1, 16, 1), 'pillar', faces=FACES)]
    run_n = dais_profile(0, 1)            # north unjoined, west joined: the north face runs on through the corner
    run_w = west(dais_profile(15, 16))    # west unjoined, north joined
    return DAIS_T, core, joined, edge, fill, post, run_n, run_w


# ---- Planishing Floor ---------------------------------------------------------------------------------------------------
PLANISH_T = {'deck': W + 'planish', 'stone': W + 'stone', 'iron': K + 'iron', 'brass': K + 'brass'}


def planish_profile(x0, x1, rivets=()):
    """The outside of the floor along north: seared stone side, an iron kerb round the deck's edge, brass rivets on it."""
    els = [box((x0, 0, 0.5), (x1, 13, 0.5), 'stone', faces=('north',)),
           box((x0, 13, 0), (x1, 16, 1), 'iron', faces=('north', 'up', 'down')),
           box((x0, 0, 0.5), (x1, 0, 1), 'stone', faces=('down',))]
    for x in rivets:
        els.append(box((x, 14, -0.25), (x + 1, 15, 0), 'brass', faces=('north', 'up', 'down', 'east', 'west')))
    return els


def planish():
    core = [box((1, 0, 1), (15, 16, 15), 'deck', faces=('up', 'down'), down='stone')]
    joined = [box((1, 0, 0), (15, 16, 1), 'deck', faces=('up', 'down'), down='stone')]
    edge = planish_profile(1, 15, rivets=(3.5, 7.5, 11.5))
    fill = [box((0, 0, 0), (1, 16, 1), 'deck', faces=('up', 'down'), down='stone')]
    post = [box((0, 0, 0), (1, 16, 1), 'iron', faces=FACES)]
    run_n = planish_profile(0, 1)
    run_w = west(planish_profile(15, 16))
    return PLANISH_T, core, joined, edge, fill, post, run_n, run_w


# ---- Circle Flagstone ---------------------------------------------------------------------------------------------------
CIRCLE_T = {'deck': V + 'polished_deepslate', 'tile': V + 'deepslate_tiles', 'ring': V + 'amethyst_block', 'pillar': V + 'chiseled_deepslate'}


def circle_profile(x0, x1):
    """The outside of the circle's floor along north: deepslate tile side, an amethyst line under a polished kerb."""
    return [box((x0, 0, 0.5), (x1, 11, 0.5), 'tile', faces=('north',)),
            box((x0, 11, 0.5), (x1, 12.5, 0.5), 'ring', faces=('north',), shade=False),
            box((x0, 12.5, 0), (x1, 16, 1), 'deck', faces=('north', 'up', 'down')),
            box((x0, 0, 0.5), (x1, 0, 1), 'tile', faces=('down',))]


def circle():
    core = [box((1, 0, 1), (15, 16, 15), 'deck', faces=('up', 'down'))]
    joined = [box((1, 0, 0), (15, 16, 1), 'deck', faces=('up', 'down'))]
    edge = circle_profile(1, 15)
    fill = [box((0, 0, 0), (1, 16, 1), 'deck', faces=('up', 'down'))]
    post = [box((0, 0, 0), (1, 16, 1), 'pillar', faces=FACES)]
    run_n = circle_profile(0, 1)
    run_w = west(circle_profile(15, 16))
    return CIRCLE_T, core, joined, edge, fill, post, run_n, run_w


# ---- writing -----------------------------------------------------------------------------------------------------------
def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=1)
        f.write('\n')


def model(textures, elements, parent=True):
    t = dict(textures)
    t['particle'] = next(iter(textures.values()))
    mo = {'render_type': 'minecraft:cutout', 'textures': t, 'elements': copy.deepcopy(elements)}
    if parent:
        mo = {'parent': 'block/block', **mo}
    fit_uvs(mo)
    return zfight.tidy(mo)


def turn_els(els, side):
    """North pieces turned to face side (for the item model, a lone block)."""
    out = els
    for _ in range(ROT[side] // 90):
        out = west(west(west(out)))  # three quarter turns west = one turn east
    return out


def floor_block(name, parts):
    t, core, joined, edge, fill, post, run_n, run_w = parts
    pieces = {'core': core, 'joined': joined, 'edge': edge, 'fill': fill, 'post': post, 'run_n': run_n, 'run_w': run_w}
    for n, els in pieces.items():
        write(f'{A}/models/block/{name}_{n}.json', model(t, els, parent=False))
    mp = [{'apply': {'model': f'relicforge:block/{name}_core'}}]
    for side in ('north', 'east', 'south', 'west'):
        y = ROT[side]
        a = lambda m: dict({'model': f'relicforge:block/{name}_{m}'}, **({'y': y} if y else {}))
        other = CORNER[side]
        mp.append({'when': {side: 'true'}, 'apply': a('joined')})
        mp.append({'when': {side: 'false'}, 'apply': a('edge')})
        mp.append({'when': {side: 'true', other: 'true'}, 'apply': a('fill')})
        mp.append({'when': {side: 'false', other: 'false'}, 'apply': a('post')})
        mp.append({'when': {side: 'false', other: 'true'}, 'apply': a('run_n')})
        mp.append({'when': {side: 'true', other: 'false'}, 'apply': a('run_w')})
    write(f'{A}/blockstates/{name}.json', {'multipart': mp})
    # The lone block, for the hand and the inventory.
    whole = list(core)
    for side in ('north', 'east', 'south', 'west'):
        whole += turn_els(edge, side) + turn_els(post, side)
    write(f'{A}/models/block/{name}.json', model(t, whole))
    write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})


def main():
    textures()
    floor_block('font_rim', dais())
    floor_block('planishing_floor', planish())
    floor_block('circle_floor', circle())


if __name__ == '__main__':
    main()
