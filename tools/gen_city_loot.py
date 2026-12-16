#!/usr/bin/env python3
"""Ground Zero city loot and the city goods' recipes (zombie outbreak thread D, approved by Jams 2026-12-15: D1-D6).

Writes
  data/relicforge/loot_tables/chests/city/<kind>.json   our pool for each Ground Zero chest kind; city.CityLootModifier
                                                       rolls it on top of Ground Zero's own loot (thread C). Never refills (D3 B).
  data/relicforge/relicforge_chest_loot/city.json       the relic tier of each kind (D4 A)
  data/relicforge/recipes/city_*.json                   rags, bandages, wool, nuggets, warmed beans, boards, tape mending
  data/relicforge/loot_tables/blocks/barricade_boards.json

A tin can come bloated (NBT Bloated: its lid domes, the only tell); each kind has its own chance. In ashen cities food
and water come a third less often (the entries for the last third only roll away from groundzero:ashen_city).
Weights are the review page's (tools/ in the project library: goods_data.py) times 10.

Run from the repo root: python3 tools/gen_city_loot.py. Deterministic.
"""
import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'data', 'relicforge')

FOOD = {'tinned_beans', 'warmed_beans', 'tinned_peaches', 'sardine_tin', 'ration_bar', 'cracker_sleeve', 'preserve_jar',
        'bottled_water', 'chocolate_bar', 'noodle_brick'}
TINS = ['tinned_beans', 'tinned_peaches', 'sardine_tin']
ASHEN = 'groundzero:ashen_city'

# kind: (relic tier, rolls, bloated tin chance, [(item, weight, min, max)])
TABLES = {
    'home': ('exclude', (2, 4), 0.08, [
        ('tinned_beans', 14, 1, 2), ('cracker_sleeve', 10, 1, 2), ('bottled_water', 10, 1, 2),
        ('noodle_brick', 8, 1, 2), ('tinned_peaches', 8, 1, 1), ('preserve_jar', 8, 1, 1), ('chocolate_bar', 6, 1, 1),
        ('cloth_scraps', 14, 1, 3), ('rag_strip', 6, 1, 2), ('painkillers', 4, 1, 1), ('antiseptic', 3, 1, 1),
        ('bandage_roll', 3, 1, 1), ('duct_tape', 3, 1, 1), ('box_of_nails', 3, 1, 1), ('lamp_oil', 2, 1, 1), ('empty_bottle', 6, 1, 2), ('loose_brick', 3, 1, 1)]),
    'shop': ('exclude', (3, 5), 0.06, [
        ('tinned_beans', 12, 1, 3), ('bottled_water', 12, 1, 3), ('tinned_peaches', 10, 1, 2), ('sardine_tin', 10, 1, 2),
        ('cracker_sleeve', 10, 1, 3), ('chocolate_bar', 10, 1, 2), ('noodle_brick', 10, 1, 3), ('cloth_scraps', 6, 1, 2),
        ('painkillers', 5, 1, 1), ('duct_tape', 4, 1, 1), ('charcoal_tablets', 3, 1, 1), ('lamp_oil', 3, 1, 1), ('empty_bottle', 8, 1, 2)]),
    'office': ('common', (1, 3), 0.06, [
        ('bottled_water', 12, 1, 2), ('cracker_sleeve', 10, 1, 2), ('chocolate_bar', 10, 1, 1), ('noodle_brick', 8, 1, 1),
        ('painkillers', 8, 1, 1), ('duct_tape', 6, 1, 1), ('copper_wire', 6, 1, 2), ('cloth_scraps', 6, 1, 2),
        ('clockwork_salvage', 4, 1, 1), ('rag_strip', 4, 1, 1), ('first_aid_tin', 2, 1, 1), ('empty_bottle', 5, 1, 1)]),
    'penthouse': ('dungeon', (2, 4), 0.04, [
        ('chocolate_bar', 10, 1, 2), ('preserve_jar', 8, 1, 2), ('tinned_peaches', 8, 1, 2), ('bottled_water', 8, 1, 2),
        ('painkillers', 6, 1, 1), ('antiseptic', 6, 1, 1), ('bandage_roll', 6, 1, 2), ('clockwork_salvage', 6, 1, 2),
        ('first_aid_tin', 3, 1, 1), ('suture_kit', 2, 1, 1), ('antifungal_capsules', 2, 1, 1), ('serum_syringe', 0.5, 1, 1)]),
    'garage': ('common', (2, 4), 0.10, [
        ('scrap_metal', 16, 1, 3), ('rubber_tubing', 12, 1, 2), ('lamp_oil', 12, 1, 2), ('copper_wire', 10, 1, 2),
        ('clockwork_salvage', 10, 1, 2), ('duct_tape', 10, 1, 1), ('box_of_nails', 10, 1, 2), ('rag_strip', 6, 1, 2),
        ('tinned_beans', 4, 1, 1), ('cast_shot', 4, 4, 8), ('empty_bottle', 5, 1, 2), ('loose_brick', 6, 1, 2)]),
    'industrial': ('common', (2, 5), 0.10, [
        ('scrap_metal', 18, 2, 4), ('copper_wire', 12, 1, 2), ('clockwork_salvage', 12, 1, 2), ('rubber_tubing', 10, 1, 2),
        ('box_of_nails', 10, 1, 2), ('lamp_oil', 8, 1, 2), ('duct_tape', 6, 1, 1), ('cloth_scraps', 6, 1, 3),
        ('charcoal_tablets', 3, 1, 1), ('loose_brick', 10, 1, 3), ('empty_bottle', 4, 1, 1)]),
    'hospital': ('default', (2, 4), 0.06, [
        ('bandage_roll', 14, 1, 2), ('antiseptic', 12, 1, 1), ('painkillers', 12, 1, 1), ('antifungal_capsules', 8, 1, 1),
        ('charcoal_tablets', 8, 1, 1), ('rag_strip', 6, 1, 3), ('suture_kit', 6, 1, 1), ('bottled_water', 6, 1, 2),
        ('first_aid_tin', 5, 1, 1), ('field_dressing', 4, 1, 2), ('cracker_sleeve', 4, 1, 2), ('serum_syringe', 1.5, 1, 1)]),
    'military': ('dungeon', (2, 4), 0.0, [
        ('ration_bar', 16, 1, 3), ('field_dressing', 10, 1, 2), ('bandage_roll', 8, 1, 2), ('bottled_water', 8, 1, 2),
        ('cast_shot', 8, 8, 16), ('sardine_tin', 6, 1, 2), ('painkillers', 6, 1, 1), ('clockwork_salvage', 6, 1, 2),
        ('first_aid_tin', 4, 1, 1), ('duct_tape', 4, 1, 1), ('lockwork_part', 3, 1, 1), ('suture_kit', 3, 1, 1),
        ('serum_syringe', 1, 1, 1)]),
    'metro': ('common', (1, 3), 0.15, [
        ('cloth_scraps', 10, 1, 3), ('bottled_water', 8, 1, 1), ('cracker_sleeve', 8, 1, 2), ('chocolate_bar', 8, 1, 1),
        ('scrap_metal', 8, 1, 2), ('copper_wire', 8, 1, 2), ('noodle_brick', 6, 1, 1), ('tinned_beans', 6, 1, 1),
        ('rag_strip', 6, 1, 2), ('lamp_oil', 6, 1, 1), ('painkillers', 4, 1, 1), ('duct_tape', 4, 1, 1)]),
    'sewer': ('default', (1, 3), 0.25, [
        ('scrap_metal', 12, 1, 3), ('rubber_tubing', 10, 1, 2), ('cloth_scraps', 8, 1, 2), ('tinned_beans', 6, 1, 1),
        ('sardine_tin', 6, 1, 1), ('copper_wire', 6, 1, 2), ('rag_strip', 6, 1, 2), ('charcoal_tablets', 4, 1, 1),
        ('clockwork_salvage', 4, 1, 1), ('lamp_oil', 4, 1, 1), ('antiseptic', 3, 1, 1)]),
}


def write(rel, obj):
    path = os.path.join(ROOT, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def count(lo, hi):
    if lo == hi == 1:
        return []
    return [{'function': 'minecraft:set_count', 'count': lo if lo == hi else {'type': 'minecraft:uniform', 'min': lo, 'max': hi}}]


NOT_ASHEN = {'condition': 'minecraft:inverted', 'term': {
    'condition': 'minecraft:location_check', 'predicate': {'biome': ASHEN}}}


def entries(item, weight, lo, hi, bloated):
    """The entries for one row: weights x10; a tin split plain/bloated; food split so its last third skips ashen cities."""
    if item == 'cast_shot':
        return [{'type': 'minecraft:item', 'name': 'relicforge:cast_shot', 'weight': round(weight * 10),
                 'functions': [{'function': 'minecraft:set_nbt', 'tag': '{Metal:"iron"}'}] + count(lo, hi)}]
    if item == 'lockwork_part':
        return [{'type': 'minecraft:item', 'name': 'relicforge:component', 'weight': round(weight * 10),
                 'functions': [{'function': 'relicforge:scavenged_part', 'family': 'lockwork'}]}]
    parts = [(weight * 10, None)]
    if item in TINS and bloated > 0:
        parts = [(weight * 10 * (1 - bloated), None), (weight * 10 * bloated, '{Bloated:1b}')]
    out = []
    for w, nbt in parts:
        fns = ([{'function': 'minecraft:set_nbt', 'tag': nbt}] if nbt else []) + count(lo, hi)
        shares = [(w * 2 / 3, None), (w / 3, NOT_ASHEN)] if item in FOOD else [(w, None)]
        for sw, cond in shares:
            e = {'type': 'minecraft:item', 'name': f'relicforge:{item}', 'weight': max(1, round(sw))}
            if cond:
                e['conditions'] = [cond]
            if fns:
                e['functions'] = fns
            out.append(e)
    return out


def tables():
    rules = {}
    for kind, (tier, (lo, hi), bloated, rows) in TABLES.items():
        es = [e for row in rows for e in entries(*row, bloated)]
        write(f'loot_tables/chests/city/{kind}.json', {
            'type': 'minecraft:chest',
            'pools': [{'rolls': {'type': 'minecraft:uniform', 'min': lo, 'max': hi}, 'entries': es}],
        })
        rules.setdefault(tier, []).append(f'groundzero:chests/{kind}')
    write('relicforge_chest_loot/city.json', {
        '_comment': 'Outbreak thread D (D4 A): relics in Ground Zero city chests by kind. Cities hold many chests, so homes '
                    'and shops give none, ordinary sites Common, hospitals and sewers Default, tower tops and bases Dungeon. '
                    'Written by tools/gen_city_loot.py.',
        'rules': [{'tier': t, 'match': sorted(m)} for t, m in rules.items()],
    })


def recipes():
    rf = lambda i: {'item': f'relicforge:{i}'}
    planks = {'tag': 'minecraft:planks'}
    out = {
        'city_rag_strip': {'type': 'minecraft:crafting_shapeless', 'category': 'misc',
                           'ingredients': [rf('cloth_scraps'), rf('cloth_scraps')], 'result': {'item': 'relicforge:rag_strip'}},
        # The antiseptic stays in the grid a use lighter (GoodsMedicineItem#getCraftingRemainingItem).
        'city_bandage_roll': {'type': 'minecraft:crafting_shapeless', 'category': 'misc',
                              'ingredients': [rf('cloth_scraps')] * 3 + [rf('antiseptic')],
                              'result': {'item': 'relicforge:bandage_roll', 'count': 3}},
        'city_white_wool': {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['CC', 'CC'],
                            'key': {'C': rf('cloth_scraps')}, 'result': {'item': 'minecraft:white_wool'}},
        'city_iron_nuggets_smelting': {'type': 'minecraft:smelting', 'category': 'misc', 'ingredient': rf('scrap_metal'),
                                       'result': {'item': 'minecraft:iron_nugget', 'count': 3}, 'experience': 0.1, 'cookingtime': 200},
        'city_iron_nuggets_blasting': {'type': 'minecraft:blasting', 'category': 'misc', 'ingredient': rf('scrap_metal'),
                                       'result': {'item': 'minecraft:iron_nugget', 'count': 3}, 'experience': 0.1, 'cookingtime': 100},
        'city_warmed_beans': {'type': 'minecraft:campfire_cooking', 'category': 'food', 'ingredient': rf('tinned_beans'),
                              'result': 'relicforge:warmed_beans', 'experience': 0.1, 'cookingtime': 600},
        'city_barricade_boards': {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['PPP', ' N ', 'PPP'],
                                  'key': {'P': planks, 'N': rf('box_of_nails')},
                                  'result': {'item': 'relicforge:barricade_boards', 'count': 4}},
        # Tape binds them too, and stays in the grid a use lighter (DuctTapeItem).
        'city_barricade_boards_taped': {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['PPP', ' T ', 'PPP'],
                                        'key': {'P': planks, 'T': rf('duct_tape')},
                                        'result': {'item': 'relicforge:barricade_boards', 'count': 4}},
        'city_tape_mend': {'type': 'relicforge:tape_mend', 'category': 'equipment'},
    }
    for name, r in out.items():
        write(f'recipes/{name}.json', r)


def block_loot():
    write('loot_tables/blocks/barricade_boards.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'relicforge:barricade_boards'}]}],
    })


if __name__ == '__main__':
    tables()
    recipes()
    block_loot()
    print(f'{len(TABLES)} city tables, chest tiers, recipes, barricade loot')
