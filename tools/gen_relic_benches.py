#!/usr/bin/env python3
"""Forging rework step 4 (relic thread): the Jeweller's Bench, the Inlay Bench and the Wire Bench.

Also writes the benches' body blocks for expandable stations (BODIES). Writes each bench's crude/tempered/resonant block models (blocky cuboids on the workshop's material set since the look pass; the tier shows in the
trim: deepslate, gold, amethyst, as the rf752 finishing stations do), its blockstate, item model, loot table (keeps the
tier) and crafting recipe. Run from the repo root: python3 tools/gen_relic_benches.py. Deterministic.
"""
import json, os, sys

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402
from gen_backrooms import fit_uvs  # noqa: E402

ROOT = 'src/main/resources'
A = f'{ROOT}/assets/relicforge'
D = f'{ROOT}/data/relicforge'
TRIMS = {'': 'minecraft:block/polished_deepslate', '_tempered': 'minecraft:block/gold_block', '_resonant': 'minecraft:block/amethyst_block'}

# Workshop look pass (2026-11-07): the benches are drawn on the workshop's one material set (one wood, the kiln's blackened
# iron, its brass), not a different vanilla wood each; the tier still shows in the trim.
W, K = 'relicforge:block/workshop/', 'relicforge:block/kiln/'
FAMILY = {'minecraft:block/oak_planks': W + 'planks', 'minecraft:block/dark_oak_planks': W + 'planks',
          'minecraft:block/spruce_planks': W + 'planks', 'minecraft:block/stripped_oak_log': W + 'log_side',
          'minecraft:block/stripped_dark_oak_log': W + 'log_side', 'minecraft:block/stripped_spruce_log': W + 'log_side',
          'minecraft:block/iron_block': K + 'iron', 'minecraft:block/polished_deepslate': K + 'iron',
          'minecraft:block/gold_block': K + 'brass', 'minecraft:block/cut_copper': W + 'copper',
          'minecraft:block/smooth_stone': W + 'stone'}


def family(tex):
    return {k: FAMILY.get(v, v) for k, v in tex.items()}


def bench_model(tex, elements):
    import copy
    mo = {'parent': 'block/block', 'textures': family(tex), 'elements': copy.deepcopy(elements)}
    fit_uvs(mo)
    return zfight.tidy(mo)


def box(frm, to, tex):
    return {'from': list(frm), 'to': list(to), 'faces': {f: {'texture': '#' + tex} for f in ('north', 'south', 'east', 'west', 'up', 'down')}}


def legs(x0, z0, x1, z1, h, tex, w=1.5):
    return [box((x0, 0, z0), (x0 + w, h, z0 + w), tex), box((x1 - w, 0, z0), (x1, h, z0 + w), tex),
            box((x0, 0, z1 - w), (x0 + w, h, z1), tex), box((x1 - w, 0, z1 - w), (x1, h, z1), tex)]


BENCHES = {
    # A low jeweller's table: a lap disc on its left, a vise holding the rough crystal, a loupe on a stalk.
    'jewellers_bench': {
        'textures': {'top': 'minecraft:block/dark_oak_planks', 'frame': 'minecraft:block/stripped_dark_oak_log',
                     'lap': 'minecraft:block/smooth_stone', 'metal': 'minecraft:block/iron_block',
                     'crystal': 'minecraft:block/amethyst_block', 'glass': 'minecraft:block/tinted_glass'},
        'elements': legs(1, 3, 15, 13, 9, 'frame') + [
            box((1, 9, 3), (15, 11, 13), 'top'),
            box((1.5, 11, 4.5), (8.5, 11.75, 11.5), 'trim'),          # the lap's rim
            box((2, 11.75, 5), (8, 12.75, 11), 'lap'),               # the lap
            box((4.5, 12.75, 7.5), (5.5, 13.5, 8.5), 'metal'),       # its spindle
            box((10, 11, 6), (14, 12, 10), 'metal'),                 # the vise's jaw plate
            box((10, 12, 6), (11, 14, 10), 'metal'),
            box((13, 12, 6), (14, 14, 10), 'metal'),
            box((11, 12, 7), (13, 14.5, 9), 'crystal'),              # the rough crystal
            box((9, 11, 11.5), (9.75, 15, 12.25), 'metal'),          # the loupe's stalk
            box((8, 14.5, 11), (10.5, 15.5, 12.75), 'trim'),         # its ring
            box((8.5, 14.75, 11.25), (10, 15.25, 12.5), 'glass'),
        ],
    },
    # A slanted desk: the work rests on it, a copper tray of inlay wire, a spool and a stylus.
    'inlay_bench': {
        'textures': {'top': 'minecraft:block/spruce_planks', 'frame': 'minecraft:block/stripped_spruce_log',
                     'copper': 'minecraft:block/cut_copper', 'metal': 'minecraft:block/iron_block',
                     'cloth': 'minecraft:block/black_wool'},
        'elements': legs(1, 2, 15, 14, 9, 'frame') + [
            box((1, 9, 2), (15, 10, 14), 'top'),
            box((2, 10, 3), (14, 11, 12), 'cloth'),                   # the felt the work lies on
            box((2, 11, 3), (14, 12, 4.5), 'trim'),                   # the desk's raised back
            box((2, 10, 12), (7, 11, 13.5), 'copper'),                # the tray
            box((9, 10, 12.25), (11, 12, 13.25), 'copper'),           # the spool
            box((9.5, 12, 12.5), (10.5, 13, 13), 'metal'),
            box((11, 11, 9), (13.5, 11.5, 9.5), 'metal'),             # the stylus, laid on the felt
        ],
    },
    # A long bench: the draw plate at one end, the winding drum at the other, a coil of drawn wire between.
    'wire_bench': {
        'textures': {'top': 'minecraft:block/oak_planks', 'frame': 'minecraft:block/stripped_oak_log',
                     'drum': 'minecraft:block/stripped_oak_log', 'metal': 'minecraft:block/iron_block',
                     'copper': 'minecraft:block/cut_copper', 'chain': 'minecraft:block/chain'},
        'elements': legs(0, 4, 16, 12, 8, 'frame') + [
            box((0, 8, 4), (16, 9, 12), 'top'),
            box((1, 9, 6), (4, 15, 10), 'metal'),                     # the draw plate
            box((1.5, 13, 5.5), (3.5, 14, 10.5), 'trim'),             # its dies
            box((4, 11.5, 7.75), (9, 12, 8.25), 'copper'),            # the wire, drawn taut
            box((9, 9, 5), (10, 15, 11), 'frame'),                    # the drum's cheeks
            box((14, 9, 5), (15, 15, 11), 'frame'),
            box((10, 10, 6), (14, 14, 10), 'drum'),                   # the drum
            box((10.5, 10.5, 5.75), (13.5, 13.5, 10.25), 'copper'),   # wire wound on it
            box((15, 11.5, 7.5), (16, 12.5, 8.5), 'metal'),           # the crank
        ],
    },
}

# Expandable stations (E8): each bench's body block, built out in a line from the bench. No tiers (the footing grades them).
BODIES = {
    # A lapidary board: a stone-topped table section with a dop stick standing in its block.
    'lapidary_board': {
        'textures': {'top': 'minecraft:block/smooth_stone', 'frame': 'minecraft:block/stripped_dark_oak_log',
                     'wood': 'minecraft:block/dark_oak_planks', 'metal': 'minecraft:block/iron_block'},
        'elements': [
            box((0, 9, 3), (16, 11, 13), 'top'),
            box((6, 0, 6), (10, 9, 10), 'frame'),                    # the pedestal
            box((2, 3, 7), (14, 4, 9), 'wood'),                     # the stretcher
            box((11, 11, 5), (13, 12, 7), 'wood'),                  # the dop block
            box((11.5, 12, 5.5), (12.5, 14.5, 6.5), 'metal'),       # the dop stick
        ],
        'shape': [[0, 9, 3, 16, 11, 13], [6, 0, 6, 10, 9, 10]],
        'sound': 'WOOD', 'colour': 'STONE',
    },
    # A draw run: a low long bench the wire runs along, through a guide roller.
    'draw_run': {
        'textures': {'top': 'minecraft:block/oak_planks', 'frame': 'minecraft:block/stripped_oak_log',
                     'copper': 'minecraft:block/cut_copper', 'metal': 'minecraft:block/iron_block'},
        'elements': [
            box((0, 8, 4), (16, 9, 12), 'top'),
            box((6.5, 0, 5), (9.5, 8, 11), 'frame'),                # the trestle
            box((7, 9, 6), (9, 11, 10), 'metal'),                   # the guide roller's yoke
            box((0, 10, 7.75), (16, 10.5, 8.25), 'copper'),         # the wire running along
        ],
        'shape': [[0, 8, 4, 16, 9, 12], [6.5, 0, 5, 9.5, 8, 11]],
        'sound': 'WOOD', 'colour': 'WOOD',
    },
    # An inlay desk: a felt-topped desk section with a raised back rail.
    'inlay_desk': {
        'textures': {'top': 'minecraft:block/spruce_planks', 'frame': 'minecraft:block/stripped_spruce_log',
                     'cloth': 'minecraft:block/black_wool'},
        'elements': [
            box((0, 9, 2), (16, 10, 14), 'top'),
            box((1, 10, 3), (15, 10.5, 11), 'cloth'),               # the felt
            box((0, 10, 11.5), (16, 11.5, 14), 'top'),              # the back rail
            box((6, 0, 6), (10, 9, 10), 'frame'),
        ],
        'shape': [[0, 9, 2, 16, 11.5, 14], [6, 0, 6, 10, 9, 10]],
        'sound': 'WOOD', 'colour': 'WOOD',
    },
}

BODY_RECIPES = {
    'lapidary_board': (['SSS', 'P P'], {'S': {'item': 'minecraft:smooth_stone_slab'}, 'P': {'tag': 'minecraft:planks'}}),
    'draw_run': (['PIP', 'S S'], {'P': {'tag': 'minecraft:wooden_slabs'}, 'I': {'item': 'minecraft:iron_nugget'},
                                  'S': {'item': 'minecraft:stick'}}),
    'inlay_desk': (['WWW', 'P P'], {'W': {'tag': 'minecraft:wool_carpets'}, 'P': {'tag': 'minecraft:planks'}}),
}

RECIPES = {
    'jewellers_bench': (['GAG', 'PSP', 'P P'], {'G': {'item': 'minecraft:glass_pane'}, 'A': {'item': 'minecraft:amethyst_shard'},
                                                'S': {'item': 'minecraft:smooth_stone_slab'}, 'P': {'tag': 'minecraft:planks'}}),
    'inlay_bench': (['CBC', 'PWP', 'P P'], {'C': {'item': 'minecraft:copper_ingot'}, 'B': {'item': 'minecraft:book'},
                                            'W': {'tag': 'minecraft:wool'}, 'P': {'tag': 'minecraft:planks'}}),
    'wire_bench': (['IC ', 'PPP', 'P P'], {'I': {'item': 'minecraft:iron_ingot'}, 'C': {'item': 'minecraft:copper_ingot'},
                                           'P': {'tag': 'minecraft:planks'}}),
}


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=1)


def main():
    for name, spec in BENCHES.items():
        for suffix, trim in TRIMS.items():
            tex = dict(spec['textures'])
            tex['trim'] = trim
            tex['particle'] = spec['textures']['top']
            write(f'{A}/models/block/{name}{suffix}.json', bench_model(tex, spec['elements']))
        variants = {}
        for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
            for tier, suffix in (('crude', ''), ('tempered', '_tempered'), ('resonant', '_resonant')):
                v = {'model': f'relicforge:block/{name}{suffix}'}
                if y:
                    v['y'] = y
                variants[f'facing={facing},tier={tier}'] = v
        write(f'{A}/blockstates/{name}.json', {'variants': variants})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
        write(f'{D}/loot_tables/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
            'type': 'minecraft:item', 'name': f'relicforge:{name}',
            'functions': [{'function': 'minecraft:copy_state', 'block': f'relicforge:{name}', 'properties': ['tier']}]}]}]})
        pattern, key = RECIPES[name]
        write(f'{D}/recipes/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern, 'key': key,
                                           'result': {'item': f'relicforge:{name}'}})


def bodies():
    for name, spec in BODIES.items():
        tex = dict(spec['textures'])
        tex['particle'] = spec['textures']['top']
        write(f'{A}/models/block/{name}.json', bench_model(tex, spec['elements']))
        variants = {}
        for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
            v = {'model': f'relicforge:block/{name}'}
            if y:
                v['y'] = y
            variants[f'facing={facing}'] = v
        write(f'{A}/blockstates/{name}.json', {'variants': variants})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})
        write(f'{D}/loot_tables/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
            'type': 'minecraft:item', 'name': f'relicforge:{name}'}]}]})
        pattern, key = BODY_RECIPES[name]
        write(f'{D}/recipes/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern, 'key': key,
                                           'result': {'item': f'relicforge:{name}', 'count': 2}})


if __name__ == '__main__':
    bodies()
    main()
