#!/usr/bin/env python3
"""rf770 (liquids step 2): the kiln's way out: the Kiln Drain, the Faucet and the Output Spout; rf771 the Kiln Tank.

Writes each block's model (blocky cuboids, facing north: the drain's front, the faucet's lip, point north), blockstate
(faces its placer), item model, loot table and recipe, adds them to the pickaxe tag and names them in en_us.json, and
prints the collision boxes for ModBlocks. Run from the repo root: python3 tools/gen_kiln_parts.py. Deterministic.
"""
import json, os, sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_station_parts import box, tub, write, model, facing_states, shape, num, ROOT, A, D, V, W  # noqa: E402


def drain():
    """A block of seared brick with an iron collar round a dark mouth on its front."""
    t = {'brick': V + 'deepslate_bricks', 'iron': W + 'iron', 'mouth': V + 'black_concrete'}
    els = [box((0, 0, 0), (16, 16, 16), 'brick'),
           box((4, 4, -1), (12, 5, 0), 'iron'), box((4, 11, -1), (12, 12, 0), 'iron'),
           box((4, 5, -1), (5, 11, 0), 'iron'), box((11, 5, -1), (12, 11, 0), 'iron'),
           box((5, 5, -0.5), (11, 11, 0), 'mouth', faces=('north',)),
           box((7, 12, -1.5), (9, 13, 0), 'iron')]  # the latch over the mouth
    return t, els


def faucet():
    """A back plate on the drain's face, a short open trough running out to a lip, a valve wheel on top."""
    t = {'stone': V + 'polished_deepslate', 'iron': W + 'iron', 'brass': W + 'brass'}
    els = [box((4, 4, 14), (12, 12, 16), 'stone')]
    trough = tub((5, 5, 3), (11, 9, 14), 'stone')
    els += [trough[0]] + trough[2:]  # open at the lip end
    els += [box((6, 4, 3), (10, 5, 5), 'stone'),  # the lip
            box((7.5, 9, 9), (8.5, 12, 10), 'iron'),  # the valve stem
            box((5.5, 12, 7), (10.5, 13, 12), 'brass'),
            box((4.5, 12, 9), (11.5, 13, 10), 'brass')]
    return t, els


def spout():
    """A cup under a channel narrowing to a nozzle that drops into the table below."""
    t = {'stone': V + 'polished_deepslate', 'iron': W + 'iron'}
    els = tub((4, 10, 4), (12, 16, 12), 'stone')
    els += [box((6, 4, 6), (10, 10, 10), 'stone'),
            box((5.5, 7, 5.5), (10.5, 8, 10.5), 'iron'),  # a band
            box((7, 0, 7), (9, 4, 9), 'iron')]  # the nozzle
    return t, els


def tank(fill=0, lava=False):
    """A brick tank with a glass window on its front; behind it the fuel stands at fill quarters, coal or lava."""
    t = {'brick': V + 'deepslate_bricks', 'iron': W + 'iron', 'glass': V + 'glass',
         'fuel': V + ('lava_still' if lava else 'coal_block')}
    els = [box((0, 0, 2), (16, 16, 16), 'brick'),
           box((0, 13, 0), (16, 16, 2), 'brick'), box((0, 0, 0), (16, 3, 2), 'brick'),
           box((0, 3, 0), (3, 13, 2), 'brick'), box((13, 3, 0), (16, 13, 2), 'brick'),
           box((-0.5, 15, -0.5), (16.5, 16, 0), 'iron'), box((-0.5, 0, -0.5), (16.5, 1, 0), 'iron'),
           box((3, 3, 0.5), (13, 13, 0.5), 'glass', faces=('north', 'south'), shade=False)]
    if fill > 0:
        els.append(box((3, 3, 1), (13, 3 + 10 * fill / 4, 2), 'fuel', faces=('north', 'up'), shade=not lava))
    return t, els


def duct():
    """rf772: a brick block with an iron-rimmed bore through it, front to back, joining two kilns."""
    t = {'brick': V + 'deepslate_bricks', 'iron': W + 'iron', 'bore': V + 'black_concrete'}
    els = [box((0, 0, 0), (16, 16, 16), 'brick')]
    for z0, z1 in ((-0.5, 0), (16, 16.5)):
        els += [box((4, 4, z0), (12, 5, z1), 'iron'), box((4, 11, z0), (12, 12, z1), 'iron'),
                box((4, 5, z0), (5, 11, z1), 'iron'), box((11, 5, z0), (12, 11, z1), 'iron')]
    els += [box((5, 5, -0.25), (11, 11, -0.25), 'bore', faces=('north',)), box((5, 5, 16.25), (11, 11, 16.25), 'bore', faces=('south',))]
    return t, els


def basin():
    """rf772: a deep stone basin on a plinth; a block of metal is cast in it."""
    t = {'stone': V + 'polished_deepslate', 'iron': W + 'iron'}
    els = [box((1, 0, 1), (15, 3, 15), 'stone')]
    els += tub((0, 3, 0), (16, 14, 16), 'stone', t=2)
    els += [box((-0.5, 12, -0.5), (16.5, 13, 0), 'iron'), box((-0.5, 12, 16), (16.5, 13, 16.5), 'iron'),
            box((-0.5, 12, 0), (0, 13, 16), 'iron'), box((16, 12, 0), (16.5, 13, 16), 'iron')]
    return t, els


PARTS = {
    'kiln_drain': ('Kiln Drain', drain, {'pattern': ['BIB', 'I I', 'BIB'],
                                          'key': {'B': {'item': 'minecraft:deepslate_bricks'}, 'I': {'item': 'minecraft:iron_ingot'}}, 'count': 1}),
    'faucet': ('Faucet', faucet, {'pattern': ['S S', ' S '],
                                  'key': {'S': {'item': 'minecraft:polished_deepslate'}}, 'count': 1}),
    'output_spout': ('Output Spout', spout, {'pattern': ['S S', ' S ', ' I '],
                                             'key': {'S': {'item': 'minecraft:polished_deepslate'}, 'I': {'item': 'minecraft:iron_ingot'}},
                                             'count': 1}),
    'kiln_duct': ('Kiln Duct', duct, {'pattern': ['BIB', 'B B', 'BIB'],
                                       'key': {'B': {'item': 'minecraft:deepslate_bricks'}, 'I': {'item': 'minecraft:iron_ingot'}}, 'count': 2}),
    'casting_basin': ('Casting Basin', basin, {'pattern': ['S S', 'S S', 'SSS'],
                                               'key': {'S': {'item': 'minecraft:polished_deepslate'}}, 'count': 1}),
}


def ingot_mold():
    """rf772: a clay plate with an ingot's hollow, the same clay and display as the cast molds."""
    with open(f'{A}/models/item/mold.json') as f:
        base = json.load(f)
    t = {'clay': base['textures']['clay'], 'groove': base['textures']['groove']}
    els = [box((2, 0, 2), (14, 1, 14), 'clay', up='groove'),
           box((2, 1, 2), (5, 2.5, 14), 'clay'), box((11, 1, 2), (14, 2.5, 14), 'clay'),
           box((5, 1, 2), (11, 2.5, 4), 'clay'), box((5, 1, 12), (11, 2.5, 14), 'clay')]
    mo = model(t, els)
    mo.pop('render_type', None)
    mo['display'] = base['display']
    return mo


def main():
    names = {}
    for b, (name, fn, recipe) in PARTS.items():
        t, els = fn()
        write(f'{A}/models/block/{b}.json', model(t, els))
        write(f'{A}/blockstates/{b}.json', facing_states(b))
        write(f'{A}/models/item/{b}.json', {'parent': f'relicforge:block/{b}'})
        write(f'{D}/loot_tables/blocks/{b}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
            'type': 'minecraft:item', 'name': f'relicforge:{b}'}]}]})
        write(f'{D}/recipes/{b}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': recipe['pattern'],
                                        'key': recipe['key'], 'result': {'item': f'relicforge:{b}', 'count': recipe['count']}})
        names[f'block.relicforge.{b}'] = name
        print(b, ', '.join('{' + ', '.join(num(v) for v in bx) + '}' for bx in shape(els)))
    # rf771: the Kiln Tank, a model per fill and fuel.
    b = 'kiln_tank'
    variants = {}
    for fill in range(5):
        for lava in (False, True):
            name = f'{b}_{fill}' + ('_lava' if lava else '')
            t, els = tank(fill, lava)
            write(f'{A}/models/block/{name}.json', model(t, els))
            for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
                v = {'model': f'relicforge:block/{name}'}
                if y:
                    v['y'] = y
                variants[f'facing={facing},fill={fill},lava={str(lava).lower()}'] = v
    write(f'{A}/blockstates/{b}.json', {'variants': variants})
    write(f'{A}/models/item/{b}.json', {'parent': f'relicforge:block/{b}_2'})
    write(f'{D}/loot_tables/blocks/{b}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
        'type': 'minecraft:item', 'name': f'relicforge:{b}'}]}]})
    write(f'{D}/recipes/{b}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['BIB', 'GCG', 'BIB'],
                                    'key': {'B': {'item': 'minecraft:deepslate_bricks'}, 'I': {'item': 'minecraft:iron_ingot'},
                                            'G': {'item': 'minecraft:glass'}, 'C': {'item': 'minecraft:cauldron'}},
                                    'result': {'item': f'relicforge:{b}', 'count': 1}})
    names[f'block.relicforge.{b}'] = 'Kiln Tank'
    write(f'{A}/models/item/ingot_mold.json', ingot_mold())
    write(f'{D}/recipes/ingot_mold.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['C C', 'CCC'],
                                         'key': {'C': {'item': 'minecraft:clay_ball'}}, 'result': {'item': 'relicforge:ingot_mold', 'count': 1}})
    names['item.relicforge.ingot_mold'] = 'Ingot Mold'
    p = f'{ROOT}/data/minecraft/tags/blocks/mineable/pickaxe.json'
    with open(p) as f:
        d = json.load(f)
    for b in list(PARTS) + ['kiln_tank']:
        if f'relicforge:{b}' not in d['values']:
            d['values'].append(f'relicforge:{b}')
    with open(p, 'w') as f:
        json.dump(d, f, indent=2)
        f.write('\n')
    p = f'{A}/lang/en_us.json'
    with open(p) as f:
        d = json.load(f)
    d.update(names)
    with open(p, 'w') as f:
        json.dump(d, f, indent=2, ensure_ascii=False)
        f.write('\n')


if __name__ == '__main__':
    main()
