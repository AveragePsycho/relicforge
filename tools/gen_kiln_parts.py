#!/usr/bin/env python3
"""rf770 (liquids step 2): the kiln's way out: the Kiln Drain, the Faucet and the Output Spout; rf771 the Kiln Tank.

Writes each block's model (blocky cuboids, facing north: the drain's front, the faucet's lip, point north), blockstate
(faces its placer), item model, loot table and recipe, adds them to the pickaxe tag and names them in en_us.json, and
prints the collision boxes for ModBlocks. Run from the repo root: python3 tools/gen_kiln_parts.py. Deterministic.
"""
import json, os, sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_station_parts import box, tub, write, model, facing_states, shape, num, ROOT, A, D, V, W  # noqa: E402


# Models and blockstates: tools/gen_kiln_look.py (the workshop look pass); this keeps recipes, loot, tags and names.


PARTS = {
    'kiln_drain': ('Kiln Drain', None, {'pattern': ['BIB', 'I I', 'BIB'],
                                          'key': {'B': {'item': 'minecraft:deepslate_bricks'}, 'I': {'item': 'minecraft:iron_ingot'}}, 'count': 1}),
    'faucet': ('Faucet', None, {'pattern': ['S S', ' S '],
                                  'key': {'S': {'item': 'minecraft:polished_deepslate'}}, 'count': 1}),
    'output_spout': ('Output Spout', None, {'pattern': ['S S', ' S ', ' I '],
                                             'key': {'S': {'item': 'minecraft:polished_deepslate'}, 'I': {'item': 'minecraft:iron_ingot'}},
                                             'count': 1}),
    'kiln_duct': ('Kiln Duct', None, {'pattern': ['BIB', 'B B', 'BIB'],
                                       'key': {'B': {'item': 'minecraft:deepslate_bricks'}, 'I': {'item': 'minecraft:iron_ingot'}}, 'count': 2}),
    'casting_basin': ('Casting Basin', None, {'pattern': ['S S', 'S S', 'SSS'],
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
        write(f'{D}/loot_tables/blocks/{b}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
            'type': 'minecraft:item', 'name': f'relicforge:{b}'}]}]})
        write(f'{D}/recipes/{b}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': recipe['pattern'],
                                        'key': recipe['key'], 'result': {'item': f'relicforge:{b}', 'count': recipe['count']}})
        names[f'block.relicforge.{b}'] = name
    b = 'kiln_tank'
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
