#!/usr/bin/env python3
"""The mod's advancements (polish package 18). Run from the repo root: python3 tools/gen_advancements.py

Writes, deterministically:
  - data/relicforge/advancements/main/*.json: the guidance tree. From the root it branches four ways: the workshop
    (a shard, the Hearth, a relic, an artifact, a utility artifact, the station tiers, the Athanor), Facsimiles (a kill,
    a Mutant, a megalodon jaw), the Backrooms (falling in, a Staff Key, a Department Head, a Requisition) and the Blight (ichor, the Ledger, a
    Sovereign, a Hegemon, the Annex, a Lattice ingot).
  - data/relicforge/advancements/recipes/<category>/<id>.json: one per crafting recipe, so the recipe book unlocks it
    once you hold any of its ingredients (vanilla's pattern).
  - The tree's titles and descriptions into assets/relicforge/lang/en_us.json: missing keys are appended before the
    closing brace, nothing else is touched (the lang file is shared, append-only).
Vanilla triggers where they reach; the rest are minecraft:impossible, granted from code: 'recirculated' (rf373,
BackroomsEvents, when the Abyss's loop takes a player round), and since rf393 'runeworks' (InscriptionService, a module's
keystone carved), rf401 'grand_works' (rune.WorksBuilt, half the module kinds formed), 'emblem' and 'full_emblem' (rune.Concords, a bind made), 'works' (Tenders, a Work broken), 'hold' (Holds, a player on a Hold floor) and 'the_wall'
(CodeAdvancements, near the dome wall). Some of these also unlock Smith's Guide pages (GuideContent).
"""
import glob
import json
import os
import re

RES = 'src/main/resources'
ADV = f'{RES}/data/relicforge/advancements'
RECIPES = f'{RES}/data/relicforge/recipes'
LANG = f'{RES}/assets/relicforge/lang/en_us.json'

KINDS = re.findall(r'^\s+([A-Z_]+)\(ArtifactCategory', open('src/main/java/com/jams/relicforge/core/artifact/ArtifactKind.java').read(), re.M)
ARTIFACTS = [f'relicforge:artifact_{k.lower()}' for k in KINDS]
STATIONS = ['relicforge:' + s for s in ('relic_forge', 'bellows_furnace', 'forge_anvil', 'resonance_altar', 'inscription_table',
                                        'quench_trough', 'athanor', 'mortar', 'crucible', 'alembic', 'sealing_bench')]
BACKROOMS = ['relicforge:' + d for d in ('backrooms', 'parkade', 'boiler_rooms', 'pool_rooms', 'mall', 'hotel', 'school', 'library', 'abyss')]
FACSIMILES = ['relicforge:' + f for f in ('facsimile', 'sunken_facsimile', 'winged_facsimile', 'mimic_facsimile')]
REQUISITIONS = ['relicforge:requisition_' + l for l in ('lobby', 'parkade', 'boiler_rooms', 'pool_rooms', 'mall', 'hotel', 'school', 'library', 'abyss')]


def has(*items):
    return {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': list(items)}]}}


def has_nbt(item, nbt):
    return {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': [item], 'nbt': nbt}]}}


def code():
    """Granted from the mod's code (CodeAdvancements.award), not by a vanilla trigger."""
    return {'trigger': 'minecraft:impossible'}


def kill(entity):
    return {'trigger': 'minecraft:player_killed_entity', 'conditions': {'entity': {'type': entity}}}


def enter(dim):
    return {'trigger': 'minecraft:changed_dimension', 'conditions': {'to': dim}}


def upgrade(tier, item):
    """A station's tier raised: the station (now at that tier) used with the item that raises it."""
    return {'trigger': 'minecraft:item_used_on_block', 'conditions': {'location': [
        {'condition': 'minecraft:location_check', 'predicate': {'block': {'blocks': STATIONS, 'state': {'tier': tier}}}},
        {'condition': 'minecraft:match_tool', 'predicate': {'items': [item]}}]}}


def any_of(prefix, criteria):
    """Several criteria, any one of which grants it."""
    named = {f'{prefix}_{i}': c for i, c in enumerate(criteria)}
    return named, [list(named)]


# id: (parent, icon, frame, title, description, criteria, requirements or None, hidden)
TREE = {
    'root': (None, 'relicforge:smiths_guide', 'task', 'Relic Forge',
             'Shards, relics, and the things that guard them. The Smith\'s Guide explains the rest.',
             {'tick': {'trigger': 'minecraft:tick'}}, None, False),
    # The workshop.
    'shard': ('root', 'relicforge:relic_shard', 'task', 'Splinters',
              'Pick up a relic shard. Monsters drop them; hold use with ten of one rank to fuse a relic.',
              {'shard': has('relicforge:relic_shard')}, None, False),
    'hearth': ('shard', 'relicforge:relic_forge', 'task', 'Kindling',
               'Build the Hearth, the Relic Forge itself.', {'hearth': has('relicforge:relic_forge')}, None, False),
    # rf393: the first relic usually comes off a bearer, long before a Hearth, so it hangs off the root.
    'relic': ('root', 'relicforge:relic', 'goal', 'A Relic of Your Own',
              'Hold a relic. Open your Spatial Core (K) and socket it to cast it.', {'relic': has('relicforge:relic')}, None, False),
    'minimap': ('relic', 'minecraft:map', 'task', 'You Are Here',
                'Hold a Minimap relic.', {'minimap': has_nbt('relicforge:relic', '{Relic:{Boon:"minimap"}}')}, None, False),
    'artifact': ('hearth', 'relicforge:artifact_blade', 'task', 'Smithing',
                 'Forge an artifact at the Hearth: three of a material, and the stations\' minigames.',
                 *any_of('artifact', [has(a) for a in ARTIFACTS]), False),
    'tempered': ('artifact', 'minecraft:diamond', 'task', 'Tempered',
                 'Temper a workshop or lab station with a diamond and two relic shards.',
                 {'tempered': upgrade('tempered', 'minecraft:diamond')}, None, False),
    'resonant': ('tempered', 'minecraft:netherite_ingot', 'goal', 'Resonant',
                 'Make a Tempered station Resonant with a netherite ingot and Rare shards.',
                 {'resonant': upgrade('resonant', 'minecraft:netherite_ingot')}, None, False),
    'utility': ('artifact', 'relicforge:artifact_lantern', 'task', 'Tools of the Trade',
                'Get a utility artifact: a Sodium Lantern, a Dowsing Compass, a Staff Key or a Rebreather. Found in chests, or forged at the anvil.',
                *any_of('utility', [has(f'relicforge:artifact_{k}') for k in ('lantern', 'compass', 'key', 'rebreather')]), False),
    # Runeworks (rf393): the first module carved, and a rubbing to copy it with.
    'runeworks': ('hearth', 'relicforge:artifact_awl', 'task', 'Works in Progress',
                  'Carve a Runeworks module\'s keystone with an awl.', {'module': code()}, None, False),
    'rubbing': ('runeworks', 'minecraft:paper', 'task', 'Brass Rubbing',
                'Make a Rubbing to copy carved faces.', {'rubbing': has('relicforge:rubbing')}, None, False),
    # Emblems step 5: the first emblem bound at a Concord, and a full one (rune.Concords).
    'emblem': ('runeworks', 'relicforge:emblem', 'goal', 'Of One Mind',
               'Bind relics that share a purpose into an emblem at a Concord.', {'bound': code()}, None, False),
    'full_emblem': ('emblem', 'relicforge:emblem_blank', 'challenge', 'Six of a Kind',
                    'Bind six relics into one emblem at a Resonant Concord.', {'six': code()}, None, False),
    # rf401: half the kinds of ordinary module formed (rune.WorksBuilt): writes the Grand Works pages into the guide.
    'grand_works': ('rubbing', 'minecraft:lodestone', 'goal', 'Master of Works',
                    'Build half of the kinds of Runeworks module. The Smith\'s Guide learns of the grand works.', {'built': code()}, None, False),
    'athanor': ('hearth', 'relicforge:athanor', 'task', 'Bitter Science',
                'Build the Athanor, the heart of an alchemy lab.', {'athanor': has('relicforge:athanor')}, None, False),
    # Facsimiles.
    'facsimile': ('root', 'relicforge:facsimile_remains', 'task', 'Not Quite Right',
                  'Kill a Facsimile: on land, at sea, on the wing, or pretending to be furniture.',
                  *any_of('kill', [kill(f) for f in FACSIMILES]), False),
    'mutant': ('facsimile', 'relicforge:mutant_heart', 'goal', 'Something Came Up',
               'Kill a Mutant Facsimile. A Mutant Effigy in the dark calls one.',
               {'mutant': kill('relicforge:mutant_facsimile')}, None, False),
    'megalodon': ('facsimile', 'relicforge:megalodon_jaw', 'challenge', 'Bigger Boat',
                  'Take the jaw of a megalodon-sized Sunken Facsimile.', {'jaw': has('relicforge:megalodon_jaw')}, None, False),
    # The Backrooms.
    'backrooms': ('root', 'relicforge:name_badge', 'task', 'No Clip',
                  'Fall through the world into the Backrooms.', *any_of('level', [enter(d) for d in BACKROOMS]), False),
    'staff_key': ('backrooms', 'relicforge:artifact_key', 'goal', 'Staff Only',
                  'Get a Staff Key. Turned in a wooden door, it opens onto the Lobby; turned in a locked office door inside, it leads out.',
                  {'key': has('relicforge:artifact_key')}, None, False),
    'department_head': ('backrooms', 'relicforge:ceiling_tile_scrap', 'goal', 'Management',
                        'Defeat a Department Head in its lair.', {'head': kill('relicforge:department_head')}, None, False),
    'requisition': ('department_head', 'relicforge:requisition_lobby', 'task', 'Requisitioned',
                    'Fill in a Requisition with a Department Head\'s material.', *any_of('form', [has(r) for r in REQUISITIONS]), False),
    # The Abyss (rf373).
    'abyss': ('backrooms', 'relicforge:leviathan_baleen', 'task', 'Deep End',
              'Go down the drain in the deep end.', {'abyss': enter('relicforge:abyss')}, None, False),
    'recirculated': ('abyss', 'minecraft:heart_of_the_sea', 'goal', 'Recirculated',
                     'Swim out of the bottom of the Abyss and come back past where you started.',
                     {'loop': {'trigger': 'minecraft:impossible'}}, None, False),
    'leviathan': ('abyss', 'relicforge:leviathan_jaw', 'challenge', 'Intake',
                  'Defeat the Leviathan in its Sump.', {'leviathan': kill('relicforge:leviathan')}, None, False),
    # The wall at the edge of the sky (rf393; hidden until found).
    'the_wall': ('root', 'minecraft:gray_concrete', 'goal', 'Edge of the World',
                 'Reach the wall at the edge of the sky.', {'wall': code()}, None, True),
    'down_stairs': ('the_wall', 'minecraft:stone_brick_stairs', 'task', 'Staff Stairwell',
                    'Take the stairs down.', {'down': {'trigger': 'minecraft:changed_dimension',
                                                        'conditions': {'from': 'minecraft:overworld', 'to': 'relicforge:boiler_rooms'}}},
                    None, True),
    # The Blight and the Annex.
    'ichor': ('root', 'relicforge:blight_ichor', 'task', 'Hive Mind',
              'Bleed Hive ichor from a blighted creature.', {'ichor': has('relicforge:blight_ichor')}, None, False),
    'ledger': ('ichor', 'relicforge:ledger_board', 'task', 'On the Books',
               'Build a Ledger Board and take its contracts.', {'board': has('relicforge:ledger_board')}, None, False),
    # rf393: these also write the Blight's and the Annex's later guide pages into the book.
    'works': ('ichor', 'relicforge:blight_chitin', 'task', 'Demolition',
              'Break one of a Hive\'s Works.', {'works': code()}, None, False),
    'hold': ('works', 'relicforge:blight_heart', 'task', 'Undercroft',
             'Go down into a Hive\'s Hold.', {'hold': code()}, None, False),
    'sovereign': ('hold', 'relicforge:blight_chitin', 'goal', 'Regicide',
                  'Kill a Blight Sovereign.', {'sovereign': kill('relicforge:blight_sovereign')}, None, False),
    'kernel_shard': ('sovereign', 'relicforge:hegemon_kernel_shard', 'task', 'Splinter of the Colossus',
                     'Pick up a Hegemon Kernel Shard.', {'shard': has('relicforge:hegemon_kernel_shard')}, None, False),
    'hegemon': ('sovereign', 'relicforge:hegemon_kernel', 'challenge', 'Unmade',
                'Kill a Hegemon, a Hive\'s grown colossus.', {'hegemon': kill('relicforge:blight_hegemon')}, None, False),
    'annex': ('hegemon', 'relicforge:breach_key', 'goal', 'Breach',
              'Open a Breach Gate and step into the Annex.', {'annex': enter('relicforge:annex')}, None, False),
    'key_imprint': ('annex', 'relicforge:key_imprint', 'task', 'Fine Print',
                    'Get a Key Imprint from the Bargainer.', {'imprint': has('relicforge:key_imprint')}, None, False),
    'lattice': ('annex', 'relicforge:lattice_ingot', 'challenge', 'Lattice',
                'Bring a Lattice ingot out of the Annex.', {'lattice': has('relicforge:lattice_ingot')}, None, False),
}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        f.write(json.dumps(data, indent=2) + '\n')


def tree():
    lang = {}
    for name, (parent, icon, frame, title, desc, criteria, reqs, hidden) in TREE.items():
        key = f'advancements.relicforge.{name}'
        lang[key + '.title'] = title
        lang[key + '.description'] = desc
        display = {'icon': {'item': icon}, 'title': {'translate': key + '.title'},
                   'description': {'translate': key + '.description'}, 'frame': frame,
                   'show_toast': parent is not None, 'announce_to_chat': parent is not None, 'hidden': hidden}
        if parent is None:
            display['background'] = 'minecraft:textures/block/deepslate_tiles.png'
        adv = {'display': display}
        if parent is not None:
            adv['parent'] = f'relicforge:main/{parent}'
        adv['criteria'] = criteria
        if reqs:
            adv['requirements'] = reqs
        write(f'{ADV}/main/{name}.json', adv)
    return lang


def ingredients(recipe):
    """Each ingredient as an item predicate ({'items': [...]} or {'tag': ...}), duplicates dropped."""
    raw = list(recipe.get('key', {}).values()) + recipe.get('ingredients', [])
    out = []
    for ing in raw:
        for one in ing if isinstance(ing, list) else [ing]:
            pred = {'tag': one['tag']} if 'tag' in one else {'items': [one['item']]} if 'item' in one else None
            if pred and pred not in out:
                out.append(pred)
    return out


def recipes():
    for path in sorted(glob.glob(f'{RECIPES}/*.json')):
        rid = os.path.basename(path)[:-5]
        recipe = json.load(open(path))
        criteria = {'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipe': f'relicforge:{rid}'}}}
        for i, pred in enumerate(ingredients(recipe)):
            criteria[f'has_{i}'] = {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [pred]}}
        write(f'{ADV}/recipes/{recipe.get("category", "misc")}/{rid}.json', {
            'parent': 'minecraft:recipes/root', 'criteria': criteria, 'requirements': [list(criteria)],
            'rewards': {'recipes': [f'relicforge:{rid}']}})


def add_lang(entries):
    text = open(LANG, encoding='utf-8').read()
    have = json.loads(text)
    missing = {k: v for k, v in entries.items() if k not in have}
    if not missing:
        return 0
    body = text.rstrip()
    assert body.endswith('}')
    body = body[:-1].rstrip()
    lines = ',\n'.join(f'  {json.dumps(k)}: {json.dumps(v, ensure_ascii=False)}' for k, v in missing.items())
    with open(LANG, 'w', encoding='utf-8') as f:
        f.write(body + ',\n' + lines + '\n}\n')
    return len(missing)


if __name__ == '__main__':
    lang = tree()
    recipes()
    print(f'{len(TREE)} advancements, {len(glob.glob(RECIPES + "/*.json"))} recipe unlocks, {add_lang(lang)} lang keys added')
