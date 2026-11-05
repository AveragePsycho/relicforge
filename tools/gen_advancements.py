#!/usr/bin/env python3
"""The mod's advancements (polish package 18). Run from the repo root: python3 tools/gen_advancements.py

Writes, deterministically:
  - data/relicforge/advancements/<divider>/*.json: the binder's seven dividers (see the TREE and NEW tables below; the
    first 38 keep their main/ ids), and assets/relicforge/binder.json, which root is which divider and which pages stay
    redacted until earned (client/advancement/BinderScreen).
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
BACKROOM_FLOORS = ('lobby', 'parkade', 'boiler_rooms', 'pool_rooms', 'mall', 'hotel', 'school', 'library')  # Backrooms audit D (core.backrooms.Scavenging order)
FACSIMILES = ['relicforge:' + f for f in ('facsimile', 'sunken_facsimile', 'winged_facsimile', 'mimic_facsimile')]
REQUISITIONS = ['relicforge:requisition_' + l for l in ('lobby', 'parkade', 'boiler_rooms', 'pool_rooms', 'mall', 'hotel', 'school', 'library', 'abyss')]


# Kinds of room a Stitch opens into (core.interstice.Room, the Annex aside): interstice/every_room's criteria.
ROOM_KINDS = ('overworld', 'plenum', 'lobby', 'parkade', 'boiler_rooms', 'pool_rooms', 'mall', 'hotel', 'school', 'library', 'abyss')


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


# id: (parent, icon (an item id, or (item id, nbt) for a model variant), frame, title, description, criteria, requirements or None, hidden)
TREE = {
    'main/root': (None, 'relicforge:smiths_guide', 'task', 'Relic Forge',
             'Shards, relics, and the things that guard them. The Smith\'s Guide explains the rest.',
             {'tick': {'trigger': 'minecraft:tick'}}, None, False),
    # The workshop.
    'main/shard': ('main/root', 'relicforge:relic_shard', 'task', 'Splinters',
              'Pick up a relic shard. Monsters drop them; hold use with ten of one rank to fuse a relic.',
              {'shard': has('relicforge:relic_shard')}, None, False),
    'main/hearth': ('main/shard', 'relicforge:relic_forge', 'task', 'Kindling',
               'Build the Hearth, the Relic Forge itself.', {'hearth': has('relicforge:relic_forge')}, None, False),
    # rf393: the first relic usually comes off a bearer, long before a Hearth, so it hangs off the root.
    'main/relic': (None, 'relicforge:relic', 'goal', 'A Relic of Your Own',
              'Hold a relic. Open your Spatial Core ({key.relicforge.core}) and socket it to cast it.', {'relic': has('relicforge:relic')}, None, False),
    'main/minimap': ('main/relic', 'minecraft:map', 'task', 'You Are Here',
                'Hold a Minimap relic.', {'minimap': has_nbt('relicforge:relic', '{Relic:{Boon:"minimap"}}')}, None, False),
    'main/artifact': ('main/hearth', 'relicforge:artifact_blade', 'task', 'Smithing',
                 'Forge an artifact at the Hearth: three of a material, and the stations\' minigames.',
                 *any_of('artifact', [has(a) for a in ARTIFACTS]), False),
    'main/tempered': ('main/artifact', 'minecraft:diamond', 'task', 'Tempered',
                 'Temper a workshop or lab station with a diamond and two relic shards.',
                 {'tempered': upgrade('tempered', 'minecraft:diamond')}, None, False),
    'main/resonant': ('main/tempered', 'minecraft:netherite_ingot', 'goal', 'Resonant',
                 'Make a Tempered station Resonant with a netherite ingot, Rare shards and a Pressure Core.',
                 {'resonant': upgrade('resonant', 'minecraft:netherite_ingot')}, None, False),
    'main/utility': ('main/artifact', 'relicforge:artifact_lantern', 'task', 'Tools of the Trade',
                'Get a utility artifact: a Sodium Lantern, a Dowsing Compass, a Staff Key or a Rebreather. Found in chests, or forged at the anvil.',
                *any_of('utility', [has(f'relicforge:artifact_{k}') for k in ('lantern', 'compass', 'key', 'rebreather')]), False),
    # Runeworks (rf393): the first module carved, and a rubbing to copy it with.
    'main/runeworks': ('main/hearth', 'relicforge:artifact_awl', 'task', 'Works in Progress',
                  'Carve a Runeworks module\'s keystone with an awl.', {'module': code()}, None, False),
    'main/rubbing': ('main/runeworks', 'minecraft:paper', 'task', 'Brass Rubbing',
                'Make a Rubbing to copy carved faces.', {'rubbing': has('relicforge:rubbing')}, None, False),
    # Emblems step 5: the first emblem bound at a Concord, and a full one (rune.Concords).
    'main/emblem': ('main/runeworks', 'relicforge:emblem', 'goal', 'Of One Mind',
               'Bind relics that share a purpose into an emblem at a Concord.', {'bound': code()}, None, False),
    'main/full_emblem': ('main/emblem', 'relicforge:emblem_blank', 'challenge', 'Six of a Kind',
                    'Bind six relics into one emblem at a Resonant Concord.', {'six': code()}, None, False),
    # rf401: half the kinds of ordinary module formed (rune.WorksBuilt): writes the Grand Works pages into the guide.
    'main/grand_works': ('main/rubbing', 'minecraft:lodestone', 'goal', 'Master of Works',
                    'Build half of the kinds of Runeworks module. The Smith\'s Guide learns of the grand works.', {'built': code()}, None, False),
    # Nether expansion step 1: standing on one of the Plenum's Mains (plenum.MainsTicker) writes the Plenum Tap into the guide.
    'main/mains': ('plenum/root', 'relicforge:main_gauge', 'task', 'Under Pressure',
              'Stand on a Main in the Nether.', {'main': code()}, None, False),
    'main/athanor': ('main/hearth', 'relicforge:athanor', 'task', 'Bitter Science',
                'Build the Athanor, the heart of an alchemy lab.', {'athanor': has('relicforge:athanor')}, None, False),
    # Facsimiles.
    'main/facsimile': (None, 'relicforge:facsimile_remains', 'task', 'Not Quite Right',
                  'Kill a Facsimile: on land, at sea, on the wing, or pretending to be furniture.',
                  *any_of('kill', [kill(f) for f in FACSIMILES]), False),
    'main/mutant': ('main/facsimile', 'relicforge:mutant_heart', 'goal', 'Something Came Up',
               'Kill a Mutant Facsimile. A Mutant Effigy in the dark calls one.',
               {'mutant': kill('relicforge:mutant_facsimile')}, None, False),
    'main/megalodon': ('main/facsimile', 'relicforge:megalodon_jaw', 'challenge', 'Bigger Boat',
                  'Take the jaw of a megalodon-sized Sunken Facsimile.', {'jaw': has('relicforge:megalodon_jaw')}, None, False),
    # The Backrooms.
    'main/backrooms': (None, 'relicforge:name_badge', 'task', 'No Clip',
                  'Fall through the world into the Backrooms.', *any_of('level', [enter(d) for d in BACKROOMS]), False),
    'main/staff_key': ('main/backrooms', 'relicforge:artifact_key', 'goal', 'Staff Only',
                  'Get a Staff Key.',
                  {'key': has('relicforge:artifact_key')}, None, False),
    'main/department_head': ('main/backrooms', 'relicforge:ceiling_tile_scrap', 'goal', 'Management',
                        'Defeat a Department Head in its lair.', {'head': kill('relicforge:department_head')}, None, False),
    'main/requisition': ('main/department_head', 'relicforge:requisition_lobby', 'task', 'Requisitioned',
                    'Fill in a Requisition with a Department Head\'s material.', *any_of('form', [has(r) for r in REQUISITIONS]), False),
    # The Abyss (rf373).
    'main/abyss': ('main/backrooms', 'relicforge:leviathan_baleen', 'task', 'Deep End',
              'Go down the drain in the deep end.', {'abyss': enter('relicforge:abyss')}, None, False),
    'main/recirculated': ('main/abyss', 'minecraft:heart_of_the_sea', 'goal', 'Recirculated',
                     'Swim out of the bottom of the Abyss and come back past where you started.',
                     {'loop': {'trigger': 'minecraft:impossible'}}, None, False),
    'main/leviathan': ('main/abyss', 'relicforge:leviathan_jaw', 'challenge', 'Intake',
                  'Defeat the Leviathan in its Sump.', {'leviathan': kill('relicforge:leviathan')}, None, False),
    # The Interstice (Nether/End expansion 4.2; StitchService): writes the Stitch page into the guide. Moves to the
    # Interstice's own divider (step 7).
    'main/stitch': ('interstice/root', 'relicforge:strand_fibre', 'goal', 'Unpicked',
               'Unpick a Stitch in the Interstice and step through.', {'stitch': code()}, None, False),
    # The wall at the edge of the sky (rf393; hidden until found).
    'main/the_wall': (None, 'minecraft:gray_concrete', 'goal', 'Edge of the World',
                 'Reach the wall at the edge of the sky.', {'wall': code()}, None, True),
    'main/down_stairs': ('main/the_wall', 'minecraft:stone_brick_stairs', 'task', 'Staff Stairwell',
                    'Take the stairs down.', {'down': {'trigger': 'minecraft:changed_dimension',
                                                        'conditions': {'from': 'minecraft:overworld', 'to': 'relicforge:boiler_rooms'}}},
                    None, True),
    # The Blight and the Annex.
    'main/ichor': (None, 'relicforge:blight_ichor', 'task', 'Hive Mind',
              'Bleed Hive ichor from a blighted creature.', {'ichor': has('relicforge:blight_ichor')}, None, False),
    'main/ledger': ('main/ichor', 'relicforge:ledger_board', 'task', 'On the Books',
               'Build a Ledger Board and take its contracts.', {'board': has('relicforge:ledger_board')}, None, False),
    # rf393: these also write the Blight's and the Annex's later guide pages into the book.
    'main/works': ('main/ichor', 'relicforge:blight_chitin', 'task', 'Demolition',
              'Break one of a Hive\'s Works.', {'works': code()}, None, False),
    'main/hold': ('main/works', 'relicforge:blight_heart', 'task', 'Undercroft',
             'Go down into a Hive\'s Hold.', {'hold': code()}, None, False),
    'main/sovereign': ('main/hold', 'relicforge:blight_chitin', 'goal', 'Regicide',
                  'Kill a Blight Sovereign.', {'sovereign': kill('relicforge:blight_sovereign')}, None, False),
    # Mid-game E1: the Encroachment pages, one criterion each (each writes its own loose page into the guide).
    'main/encroachment': ('main/hold', 'relicforge:torn_page', 'goal', 'Encroachment',
                     'Read every page someone tore out about the Blight\'s coming.',
                     {f'page_{n}': code() for n in range(1, 6)}, [[f'page_{n}'] for n in range(1, 6)], False),
    'main/kernel_shard': ('main/sovereign', 'relicforge:hegemon_kernel_shard', 'task', 'Splinter of the Colossus',
                     'Pick up a Hegemon Kernel Shard.', {'shard': has('relicforge:hegemon_kernel_shard')}, None, False),
    'main/hegemon': ('main/sovereign', 'relicforge:hegemon_kernel', 'challenge', 'Unmade',
                'Kill a Hegemon, a Hive\'s grown colossus.', {'hegemon': kill('relicforge:blight_hegemon')}, None, False),
    'main/annex': ('main/hegemon', 'relicforge:breach_key', 'goal', 'Breach',
              'Open a Breach Gate and step into the Annex.', {'annex': enter('relicforge:annex')}, None, False),
    'main/key_imprint': ('main/annex', 'relicforge:key_imprint', 'task', 'Fine Print',
                    'Get a Key Imprint from the Bargainer.', {'imprint': has('relicforge:key_imprint')}, None, False),
    'main/lattice': ('main/annex', 'relicforge:lattice_ingot', 'challenge', 'Lattice',
                'Bring a Lattice ingot out of the Annex.', {'lattice': has('relicforge:lattice_ingot')}, None, False),
}


# --- The binder (2026-10-20, advancements expansion; design in project files advancements/) ---------------------------
# Seven dividers, one per root: the Workshop (main/root), Relics and Casting (main/relic), Cornerstones
# (cornerstones/root), Field Notes (main/facsimile), the Personnel File (main/backrooms), the Ledger (main/ichor) and
# Beyond the Wall (main/the_wall, hidden, so the whole divider stays out of sight until someone reaches the wall).
# The first 38 keep their main/ ids (GuideContent unlocks and Research deeds key on them); only their parents moved.
# Ids outside main/ are '<divider>/<name>'. Code-granted ones ({'done': code()}) are awarded with
# CodeAdvancements.award(player, '<divider>/<name>'); multi-criterion code ones name the criterion too.

LEVELS = {'parkade': 'Parking Validated', 'boiler_rooms': 'Boiler Plate', 'pool_rooms': 'Lap Lane', 'mall': 'Window Shopping',
          'hotel': 'Checked In', 'school': 'Tardy', 'library': 'Quiet Please'}
LEVEL_NAMES = {'backrooms': 'the Lobby', 'parkade': 'the Parkade', 'boiler_rooms': 'the Boiler Rooms', 'pool_rooms': 'the Pool Rooms',
               'mall': 'the Mall', 'hotel': 'the Hotel', 'school': 'the School', 'library': 'the Library'}
LEVEL_ICONS = {'parkade': 'relicforge:headlight_lens', 'boiler_rooms': 'relicforge:pressure_gauge', 'pool_rooms': 'relicforge:lane_rope_float',
               'mall': 'relicforge:mannequin_hand', 'hotel': 'relicforge:hotel_room_key', 'school': 'relicforge:locker_key',
               'library': 'relicforge:library_card'}
# Department Head -> (level dimension, title, requisition icon)
HEADS = {'custodian': ('backrooms', 'Mopped Up', 'relicforge:requisition_lobby'),
         'foreman': ('boiler_rooms', 'Clocked Out', 'relicforge:requisition_boiler_rooms'),
         'attendant': ('parkade', 'Towed', 'relicforge:requisition_parkade'),
         'lifeguard': ('pool_rooms', 'Whistleblower', 'relicforge:requisition_pool_rooms'),
         'night_manager': ('hotel', 'Late Checkout', 'relicforge:requisition_hotel'),
         'floorwalker': ('mall', 'Closing Down Sale', 'relicforge:requisition_mall'),
         'under_archivist': ('library', 'Overdue Fines', 'relicforge:requisition_library'),
         'principal': ('school', 'Detention', 'relicforge:requisition_school')}
HEAD_NAMES = {'custodian': 'the Custodian', 'foreman': 'the Foreman', 'attendant': 'the Attendant', 'lifeguard': 'the Lifeguard',
              'night_manager': 'the Night Manager', 'floorwalker': 'the Floorwalker', 'under_archivist': 'the Under-Archivist',
              'principal': 'the Principal'}
FACSIMILE_PARTS = ['relicforge:facsimile_' + p for p in ('barbel', 'bile', 'cord', 'eye', 'fang', 'fin', 'fluke', 'gill', 'lure',
                                                         'membrane', 'plate', 'rib', 'scale', 'sinew', 'tooth')]
FORGE_STATIONS = ['relicforge:' + s for s in ('relic_forge', 'bellows_furnace', 'forge_anvil', 'resonance_altar', 'inscription_table', 'quench_trough')]
LAB_STATIONS = ['relicforge:' + s for s in ('athanor', 'mortar', 'crucible', 'alembic', 'sealing_bench')]
# core/conjure/FormSpec.BUILT_IN["wielded"]; a datapack form counts as the built-in one it's made like (cast/Conjured).
CONJURED_FORMS = ['blade', 'greataxe', 'hammer', 'spear', 'bow', 'chakram', 'shield', 'gauntlet', 'dagger', 'greatsword', 'katana', 'rapier',
                  'scythe', 'mace', 'halberd', 'staff', 'claws']
# Cornerstone rite -> (icon, first-use title, description, Mythic title, description)
RITES = {
    'necromancy': ('minecraft:bone', 'Night Shift', 'Raise the dead.', 'Graveyard Shift', 'Hold ten raised dead at once.'),
    'fold': ('minecraft:paper', 'Origami', 'Fold a room away.', 'Pocket Universe', 'Sew a second room onto your pocket.'),
    'mimicry': ('minecraft:echo_shard', 'Copycat', 'Copy a move you watched.', 'Mixtape', 'Fuse two copied moves into one.'),
    'puppetry': ('minecraft:string', 'Strings Attached', 'Build a puppet.', 'Ventriloquist', 'Build a puppet from a boss.'),
    'nullspace': ('minecraft:black_concrete', 'Shh', 'Raise a null field or open a point.', 'Clean Slate', 'Fuse two points into an erasure.'),
    'manifest': ('minecraft:totem_of_undying', 'Stand Proud', 'Call your Manifest spirit.', 'Requiem', 'Evolve your Manifest spirit.'),
    'covenant': ('minecraft:lead', 'Pinky Swear', 'Pass a spirit\'s trial.', 'Second Skin', 'Wear a spirit\'s mantle.'),
    'patron': ('minecraft:gold_nugget', 'Sponsored', 'Strike a pact with a Patron.', 'Divine Intervention', 'Make the Mythic call to your Patron.'),
    'exosuit': ('relicforge:exo_module', 'Suit Up', 'Deploy an Exosuit.', 'Hunker Down', 'Plant the siege guns or pull the phantom cloak.'),
    'grove': ('minecraft:oak_sapling', 'Green Thumb', 'Plant the Grove.', 'Yggdrasil', 'Raise the World Tree.'),
    'contagion': ('minecraft:fermented_spider_eye', 'Patient Zero', 'Release a strain.', 'Pandemic', 'Start a pandemic.'),
    'umbral': ('minecraft:black_dye', 'Lights Out', 'Sink into a shadow.', 'Eclipse', 'Call the Mythic eclipse.'),
    'fortune': ('minecraft:rabbit_foot', 'Lucky Break', 'Fill your luck meter.', 'Second Roll', 'Reroll a shift on your relic.'),
    'hemomancy': ('minecraft:redstone', 'Blood Bank', 'Cast with blood instead of Mana.', 'Blood Moon', 'Raise the Blood Moon.'),
    'release': ('minecraft:iron_sword', 'Unsheathed', 'Release your sealed blade.', 'Union', 'Release your blade to Union.'),
    'arcana': ('minecraft:paper', 'Pick a Card', 'Draw from your deck.', 'Major Arcana', 'Play a major card.'),
    'swarm': ('minecraft:honeycomb', 'Bee Line', 'Lead a swarm.', 'Blot Out the Sun', 'Scatter into your swarm.'),
    'looking_glass': ('relicforge:trapped_reflection', 'Through the Glass', 'Step through a mirror.', 'Trophy Case', 'Trap a creature in a reflection.'),
    'transmutation': ('minecraft:gold_ingot', 'Clap', 'Transmute a circle you drew.', 'Equivalent Exchange', 'Pay a Mythic toll.'),
    'sonance': ('minecraft:note_block', 'Feedback', 'Tune a frequency.', 'Resonance Cascade', 'Sound the world\'s note.'),
    'atlas': ('minecraft:filled_map', 'Here Be Dragons', 'Give an order to a mark on your Atlas.', 'Redrawn', 'Redraw the land from your Atlas.'),
    'dreamwalker': ('minecraft:white_bed', 'Sweet Dreams', 'Walk into a creature\'s dream.', 'Shared Dream', 'Take your party into a dream.'),
    'seals': ('relicforge:seal_talisman', 'Sealed Away', 'Seal something into a talisman.', 'Power Outage', 'Seal part of a boss\'s power.'),
    'magnetism': ('minecraft:lodestone', 'Opposites Attract', 'Charge something with a pole.', 'Pole Shift', 'Flip the poles of a whole area.'),
    'prism': ('minecraft:amethyst_shard', 'Light Show', 'Bend stored sunlight through a prism.', 'High Noon', 'Call noon down on one spot.'),
    'flash_marks': ('minecraft:iron_sword', 'Yellow Flash', 'Flash to one of your marks.', 'Anywhere', 'Flash to a mark in another world.'),
    'hexcraft': ('minecraft:wither_rose', 'Pins and Needles', 'Work an effigy.', 'Genius Loci', 'Work an effigy of a place.'),
    'fateweaver': ('minecraft:cobweb', 'Red String', 'Tie a thread of fate.', 'Cut the Cord', 'Cut a boss\'s thread and doom it.'),
    'clay_art': ('minecraft:clay_ball', 'Art Is a Blast', 'Loose a clay figure.', 'Self-Portrait', 'Burst a clay likeness of yourself.'),
    'cultivation': ('minecraft:bamboo', 'First Realm', 'Survive a heavenly tribulation.', 'Ascension', 'Ascend past the ninth realm.'),
    # The rf525 seven (polish P10): every cornerstone in core.rite.Rites.cornerstones has its pair (RitesTest checks).
    'ritualist': ('minecraft:candle', 'Candlelight', 'Finish a ritual.', 'Lay of the Land', 'Finish the great rite.'),
    'warband': ('minecraft:white_banner', 'Fall In', 'Recruit a soldier.', 'Hold the Line', 'Order a company to hold its banner while you\'re away.'),
    'ravenous': ('minecraft:bone', 'Appetiser', 'Grow a branch on a Ravenous Edge.', 'Full Course', 'Feed a Ravenous Edge to its final form.'),
    'phoenix': ('minecraft:blaze_powder', 'From the Ashes', 'Rise from a fatal blow.', 'Kindred Flame', 'Rise with a crew-mate in the fire\'s healing.'),
    'starchart': ('minecraft:spyglass', 'Stargazer', 'Chart a star.', 'Shooting Star', 'Bring a star down to the ground.'),
    'mindlink': ('minecraft:ender_eye', 'Party Line', 'Link a mind to yours.', 'One Mind', 'Make your web act as one mind.'),
    'barrier': ('minecraft:glass', 'Boxed In', 'Box a creature in.', 'Outside the Box', 'Erase what a closing box holds.'),
    # The Withheld Index's cornerstones (filed at their Vaults before any relic can roll them).
    'rigging': ('minecraft:lead', 'Fly Loft', 'Hoist a creature on a Rigging line.', 'Flown Set', 'Lift a block of ground on lines and drop it.'),
    'confiscation': ('minecraft:name_tag', 'Lost Property', 'Take something off a creature and shelve it.', 'Amnesty', 'Hand out a full Lost Property shelf at once.'),
    'refile': ('minecraft:bookshelf', 'Misfiled', 'Swap two folders whole.', 'Misfile', 'Misfile a room into the Lobby.'),
    'ablative': ('minecraft:iron_chestplate', 'Plated', 'Bolt two plates on.', 'Full Plating', 'Go into Full Plating with every plate on.'),
    'ballast': ('minecraft:heart_of_the_sea', 'Trimmed', 'Trim your ballast two steps Heavy or Light.', 'Crush Depth', 'Let go Crush Depth at full Heavy.'),
    'cradle': ('minecraft:string', 'String Figure', 'String a strand between two things.', 'Netted', 'Close a figure of strands round a foe.'),
    'pipework': ('minecraft:hopper', 'Plumbed In', 'Feed a cast through a Pipework run.', 'Tapped Main', 'Feed a run tapped into a Plenum Main.'),
}


def t(parent, icon, frame, title, desc, criteria=None, reqs=None, hidden=False):
    return (parent, icon, frame, title, desc, criteria or {'done': code()}, reqs, hidden)


def all_of(prefix, criteria):
    """Several criteria, all of which must be met (each stays met once it is)."""
    named = {f'{prefix}_{i}': c for i, c in enumerate(criteria)}
    return named, [[k] for k in named]


def rank(r):
    return has_nbt('relicforge:relic', '{Relic:{Rarity:"%s"}}' % r)


def head_kill(level):
    return {'trigger': 'minecraft:player_killed_entity', 'conditions': {'entity': {'type': 'relicforge:department_head',
                                                                                     'location': {'dimension': f'relicforge:{level}'}}}}


REGALIA = ('overgrown', 'hollow', 'abyssal', 'drowned', 'cinder', 'void', 'wallpaper', 'engine', 'furnace', 'chlorine',
           'mannequin', 'host', 'lesson', 'index', 'echo', 'annex')


NEW = {
    # The Workshop
    'workshop/fuse': t('main/shard', 'relicforge:relic_shard', 'task', 'Some Assembly Required', 'Fuse ten shards into a relic.'),
    'workshop/quench_perfect': t('main/artifact', 'relicforge:quench_trough', 'task', 'Hiss', 'Land a perfect quench.'),
    'workshop/all_stations': t('main/hearth', 'relicforge:forge_anvil', 'goal', 'Fully Equipped', 'Build every workshop station.',
                               *all_of('station', [has(s) for s in FORGE_STATIONS])),
    'workshop/every_artifact': t('main/artifact', 'relicforge:artifact_greatsword', 'challenge', 'Armoury', 'Forge one of every kind of artifact.',
                                 *all_of('kind', [has(a) for a in ARTIFACTS])),
    'workshop/full_set': t('main/artifact', 'relicforge:artifact_chestplate', 'goal', 'Matching Set', 'Wear four armour artifacts of the same class.'),
    'workshop/mythic_artifact': t('workshop/every_artifact', 'relicforge:artifact_katana', 'challenge', 'Heirloom', 'Forge a Mythic artifact.'),
    # Sundries (design v2.1): one used; one made with a Mainspring.
    'workshop/sundry_first': t('main/artifact', 'relicforge:sundry_stone', 'task', 'Odds and Ends', 'Use a sundry.'),
    'workshop/sundry_wound': t('workshop/sundry_first', 'relicforge:mainspring', 'goal', 'Wound Up', 'Make a sundry with a Mainspring.'),
    'workshop/resonant_all': t('main/resonant', 'relicforge:resonance_altar', 'challenge', 'Overengineered', 'Make every workshop station Resonant.'),
    'workshop/pocket': t('main/root', 'relicforge:pocket_seam', 'task', 'Deep Pockets', 'Open your Sub-space Pocket ({key.relicforge.pocket}).'),
    'workshop/pocket_full': t('workshop/pocket', 'relicforge:resonant_pocket_seam', 'goal', 'Packrat', 'Keep 1000 items in your Pocket.'),
    'workshop/lab_complete': t('main/athanor', 'relicforge:alembic', 'task', 'Fume Hood', 'Build all four lab stations to go with an Athanor.',
                               *all_of('lab', [has(s) for s in LAB_STATIONS])),
    'workshop/first_brew': t('main/athanor', 'relicforge:flask', 'task', 'House Blend', 'Brew your first flask.'),
    'workshop/splash_oil': t('workshop/first_brew', ('relicforge:flask', '{Brew:{Form:"splash",Rarity:"common",Quality:"plain",Effects:[]}}'), 'task', 'To Go', 'Brew a splash flask and an oil.',
                             {'splash': code(), 'oil': code()}, [['splash'], ['oil']]),
    'workshop/sealed': t('workshop/first_brew', ('relicforge:flask', '{RelicforgeSeal:{}}'), 'goal', 'Signed and Sealed', 'Seal a flask with runes at the Wax Bench.'),
    'workshop/dose': t('workshop/sealed', 'relicforge:sealing_bench', 'task', 'Measured Dose', 'Dose a creature with a brew through an array\'s Dose rune.'),
    'workshop/toxic': t('workshop/first_brew', 'minecraft:spider_eye', 'task', 'Side Effects', 'Fill your toxicity meter.'),
    'workshop/tonic': t('main/athanor', 'relicforge:assimilation_tonic', 'goal', 'Assimilated', 'Drink an Assimilation Tonic.'),
    'workshop/grand_work_built': t('main/grand_works', 'minecraft:beacon', 'challenge', 'Monument', 'Form one of the twelve Grand Runeworks.'),
    # Writ logic step 4 (rune.WorksQuill.coiled): a writ's flask Pressed at all, and to grade III within 14 cells walked.
    'workshop/condensed': t('main/runeworks', 'minecraft:packed_ice', 'task', 'Head of Steam', 'Press Mana in a writ\'s flask.'),
    'workshop/tight_coil': t('workshop/condensed', 'minecraft:blue_ice', 'challenge', 'Tight Coil', 'Press a flask to grade 3 in a writ that walks no more than 14 cells.'),
    # rf531: hidden and quiet (no toast, no chat); it writes the Smith's Guide's element ring into the reader's book.
    'workshop/out_of_tune': t('main/hearth', 'relicforge:resonance_altar', 'task', 'Out of Tune',
                              'Lose a work at the Resonance Altar, or lock one badly.', hidden=True),
    'workshop/ink_blot': t('main/root', 'minecraft:ink_sac', 'challenge', 'Stain Remover', 'Fill the binder: earn every other Relic Forge advancement.'),
    # Relics and Casting
    'relics/socket': t('main/relic', 'relicforge:relic', 'task', 'Plugged In', 'Socket a relic in your Spatial Core ({key.relicforge.core}).'),
    'relics/cast': t('relics/socket', 'minecraft:blaze_powder', 'task', 'Abracadabra', 'Cast a relic.'),
    'relics/radial': t('relics/cast', 'minecraft:clock', 'task', 'Wheel of Fortune', 'Pick a relic from the radial menu.'),
    'relics/full_core': t('relics/socket', 'minecraft:ender_eye', 'goal', 'Ten Fingers', 'Fill all ten slots of your Spatial Core.'),
    'relics/sacrifice': t('relics/socket', 'relicforge:resonance_altar', 'task', 'Offering', 'Sacrifice a relic to level up another.'),
    'relics/level_10': t('relics/sacrifice', 'minecraft:experience_bottle', 'goal', 'Seasoned', 'Reach Assimilation level 10.'),
    'relics/level_30': t('relics/level_20', 'minecraft:enchanted_book', 'challenge', 'Veteran', 'Reach Assimilation level 30.'),
    'relics/uncommon': t('main/relic', 'minecraft:emerald', 'task', 'Green', 'Hold an Uncommon relic.', {'rank': rank('uncommon')}),
    'relics/rare': t('relics/uncommon', 'minecraft:lapis_lazuli', 'task', 'Blue', 'Hold a Rare relic.', {'rank': rank('rare')}),
    'relics/fabled': t('relics/rare', 'minecraft:amethyst_shard', 'goal', 'Purple', 'Hold a Fabled relic.', {'rank': rank('fabled')}),
    'relics/mythic': t('relics/fabled', 'minecraft:blaze_rod', 'challenge', 'Orange', 'Hold a Mythic relic.', {'rank': rank('mythic')}),
    'relics/every_rank': t('relics/mythic', 'minecraft:nether_star', 'challenge', 'Full Spectrum', 'Hold a relic of every rank, Common to Mythic.',
                           *all_of('rank', [rank(r) for r in ('common', 'uncommon', 'rare', 'fabled', 'mythic')])),
    'relics/martial': t('relics/cast', 'relicforge:artifact_claws', 'task', 'Hands On', 'Use a martial art.'),
    'relics/severance': t('relics/martial', 'relicforge:artifact_katana', 'challenge', 'Thousand Cuts', 'Land Severance.'),
    'relics/parry': t('relics/cast', 'minecraft:phantom_membrane', 'task', 'Not Today', 'Parry a blow in an intangible form.'),
    'relics/bane': t('relics/parry', 'minecraft:fire_charge', 'task', 'Achilles', 'Get hit through your form by its bane element.'),
    'relics/shrink': t('relics/cast', 'minecraft:brown_mushroom', 'task', 'Honey, I', 'Shrink yourself.'),
    'relics/grow': t('relics/shrink', 'minecraft:red_mushroom', 'task', 'Big Deal', 'Grow yourself.'),
    'relics/flight': t('relics/cast', 'minecraft:feather', 'goal', 'Up, Up', 'Fly with True Flight.'),
    'relics/vanish': t('relics/cast', 'minecraft:glass_pane', 'task', 'Now You Don\'t', 'Strike from a vanish.'),
    'relics/waymark': t('main/minimap', 'minecraft:compass', 'task', 'X Marks the Spot', 'Drive a waymark stake.'),
    'relics/world_shaper': t('relics/waymark', 'minecraft:grass_block', 'challenge', 'Landscaping', 'Raise land with World Shaper.'),
    'relics/stack_5': t('main/relic', 'minecraft:bookshelf', 'goal', 'High Score', 'Build a stack five high.'),
    'relics/sigil': t('main/relic', 'relicforge:sigil_stone', 'task', 'Set in Stone', 'Invoke a sigil stone.'),
    'relics/blighted_sigil': t('relics/sigil', ('relicforge:sigil_stone', '{Sigil:{Id:"tessellate",Rarity:"fabled"}}'), 'goal', 'Bad Omen', 'Invoke a blighted sigil stone.'),
    'relics/emblem_fan': t('relics/cast', 'relicforge:emblem', 'task', 'Shuffle', 'Pick a single relic inside an emblem.'),
    'relics/conjure_weapon': t('relics/cast', 'relicforge:conjured_blade', 'task', 'Pocket Knife', 'Conjure a weapon.'),
    'relics/conjure_all': t('relics/conjure_weapon', 'relicforge:conjured_greatsword', 'challenge', 'Arsenal', 'Conjure every kind of weapon.',
                            {f: code() for f in CONJURED_FORMS}, [[f] for f in CONJURED_FORMS]),
    'relics/kinesis': t('relics/cast', 'minecraft:piston', 'task', 'Heavy Lifting', 'Hurl a held mass with kinesis.'),
    'relics/no_refunds': t('relics/sacrifice', 'minecraft:lava_bucket', 'goal', 'No Refunds', 'Sacrifice a Mythic relic.'),
    # Cornerstones
    'cornerstones/root': (None, 'relicforge:emblem', 'task', 'Cornerstones', 'Hold a relic with a cornerstone rite.', {'done': code()}, None, False),
    'cornerstones/card_catalogue': t('cornerstones/root', 'minecraft:bookshelf', 'goal', 'Card Catalogue', 'Use six different cornerstone rites.'),
    'cornerstones/polymath': t('cornerstones/card_catalogue', 'minecraft:knowledge_book', 'challenge', 'Polymath', 'Use every cornerstone rite.'),
    # Field Notes
    'field/sunken': t('main/facsimile', 'relicforge:facsimile_fin', 'task', 'Wet Work', 'Kill a Sunken Facsimile.', {'kill': kill('relicforge:sunken_facsimile')}),
    'field/winged': t('main/facsimile', 'relicforge:facsimile_membrane', 'task', 'Clipped', 'Kill a Winged Facsimile.', {'kill': kill('relicforge:winged_facsimile')}),
    'field/mimic': t('main/facsimile', 'minecraft:chest', 'task', 'It Was a Chair', 'Kill a Mimic Facsimile.', {'kill': kill('relicforge:mimic_facsimile')}),
    'field/all_kinds': t('main/facsimile', 'relicforge:facsimile_eye', 'goal', 'Taxonomy', 'Kill every kind of Facsimile.', *all_of('kill', [kill(f) for f in FACSIMILES])),
    'field/frozen': t('main/facsimile', 'minecraft:ender_eye', 'task', 'Red Light', 'Stare a Facsimile still in mid-stride.'),
    'field/limb': t('main/facsimile', 'relicforge:facsimile_sinew', 'task', 'Disarmed', 'Hit a Facsimile\'s limb with a relic.'),
    'field/nine_legs': t('field/all_kinds', 'relicforge:facsimile_rib', 'goal', 'Arachnophobia', 'Kill a Facsimile with nine legs or more.'),
    'field/camo': t('field/mimic', 'minecraft:oak_planks', 'task', 'Spot the Difference', 'Hit a disguised mimic before it moves.'),
    'field/parts': t('main/facsimile', 'relicforge:facsimile_tooth', 'goal', 'Spare Parts', 'Collect every kind of Facsimile part.', *all_of('part', [has(p) for p in FACSIMILE_PARTS])),
    'field/effigy': t('main/mutant', 'relicforge:mutant_effigy', 'task', 'Knock Knock', 'Set down a Mutant Effigy.'),
    'field/bearer': t('main/facsimile', 'minecraft:zombie_head', 'task', 'Dual Wielder', 'Kill a creature carrying a relic.'),
    'field/behemoth': t('main/facsimile', 'minecraft:saddle', 'goal', 'Saddle Sore', 'Ride a Behemoth.'),
    'field/metamorph': t('main/facsimile', 'relicforge:facsimile_fang', 'task', 'Shapeshifter', 'Grow Metamorph arms.'),
    # The Personnel File
    'personnel/all_levels': t('main/backrooms', 'minecraft:filled_map', 'goal', 'Floor Plan', 'Visit every level of the Backrooms.', *all_of('level', [enter(d) for d in BACKROOMS])),
    'personnel/all_heads': t('main/department_head', 'minecraft:wither_skeleton_skull', 'challenge', 'Restructuring', 'Defeat every Department Head.',
                             *all_of('head', [head_kill(h[0]) for h in HEADS.values()])),
    'personnel/all_requisitions': t('main/requisition', 'minecraft:paper', 'challenge', 'Paperwork', 'Fill in all nine Requisitions.', *all_of('form', [has(r) for r in REQUISITIONS])),
    'personnel/fixtures': t('main/backrooms', 'minecraft:redstone_lamp', 'task', 'Perks of the Job', 'Set off a Fixture\'s perk.'),
    'personnel/warden_shop': t('main/backrooms', 'minecraft:emerald', 'task', 'Company Store', 'Buy something from the Warden.'),
    'personnel/regrow': t('main/backrooms', 'minecraft:yellow_wool', 'task', 'Wet Paint', 'Come back to find the rooms have moved.'),
    'personnel/staff_slipstream': t('main/staff_key', 'minecraft:oak_door', 'goal', 'Shortcut', 'Ride the slipstream out of a staff door.'),
    'personnel/nap': t('main/backrooms', 'minecraft:yellow_bed', 'task', 'Overtime', 'Try to sleep in the Backrooms.'),
    # Backrooms audit D: the staff memos, one criterion each (each files its own page in the guide's Staff Memos).
    'personnel/staff_memos': t('main/backrooms', 'relicforge:staff_memo', 'goal', 'Internal Correspondence',
                               'Read every staff memo left in the Backrooms.',
                               {f'memo_{f}_{n}': code() for f in BACKROOM_FLOORS for n in (1, 2)},
                               [[f'memo_{f}_{n}'] for f in BACKROOM_FLOORS for n in (1, 2)]),
    # The Ledger
    'ledger/contract': t('main/ledger', 'minecraft:writable_book', 'task', 'Signed', 'Finish a Ledger contract.'),
    'ledger/risky_contract': t('ledger/contract', 'minecraft:tnt', 'goal', 'Small Print', 'Finish a contract that carried a risk.'),
    'ledger/finding': t('main/ledger', 'relicforge:research_slip', 'task', 'Eureka', 'Make a research Finding.'),
    'ledger/legend': t('ledger/finding', 'minecraft:nether_star', 'challenge', 'Peer Reviewed', 'Make a Legend-grade Finding.'),
    'ledger/satchel': t('ledger/finding', 'relicforge:research_satchel', 'task', 'Grant Money', 'Open a research satchel.'),
    'ledger/title': t('ledger/finding', 'minecraft:name_tag', 'task', 'Styled', 'Wear a Title.'),
    'ledger/title_mythic': t('ledger/title', 'minecraft:golden_helmet', 'challenge', 'Your Majesty', 'Earn a Mythic Title.'),
    'ledger/hive_cleared': t('main/hold', 'relicforge:blight_comb', 'goal', 'Pest Control', 'Destroy a whole Hive.'),
    'ledger/blight_mob': t('main/ichor', 'minecraft:rotten_flesh', 'task', 'Under the Weather', 'Kill a creature the Blight has taken.'),
    'ledger/bargainer': t('main/annex', 'minecraft:emerald', 'task', 'Haggle', 'Trade with the Bargainer.'),
    'ledger/construct': t('main/annex', 'relicforge:bearing', 'goal', 'Scrap', 'Destroy an Annex Construct.', {'kill': kill('relicforge:annex_construct')}),
    'ledger/extraction': t('main/annex', 'relicforge:recall_flare', 'goal', 'Extraction', 'Get out of the Annex with a haul.'),
    # Beyond the Wall (redacted in the binder until earned)
    'beyond/journal': t('main/ledger', 'relicforge:archivist_page', 'task', 'Marginalia', 'Read an entry of the Archivist\'s journal.'),
    'beyond/all_journal': t('beyond/journal', 'minecraft:written_book', 'goal', 'Required Reading', 'Read every entry of the journal.'),
    'beyond/kernel_sent': t('beyond/journal', 'relicforge:hegemon_kernel', 'goal', 'Return to Sender', 'Send a Hegemon Kernel through the Ledger.'),
    'beyond/crack': t('main/the_wall', 'minecraft:glass_pane', 'task', 'Hairline', 'Find a crack in the sky.'),
    'beyond/beyond': t('beyond/crack', 'minecraft:end_portal_frame', 'goal', 'Out of Bounds', 'Step beyond the wall.'),
    'beyond/anchor': t('beyond/beyond', 'minecraft:chain', 'task', 'Cut Loose', 'Cut one of the void anchors.'),
    'beyond/ascend': t('beyond/beyond', 'minecraft:red_mushroom', 'goal', 'Growth Spurt', 'Ascend to a giant\'s size.'),
    'beyond/finger': t('beyond/ascend', 'minecraft:bone', 'challenge', 'Pull My Finger', 'Sever one of the Archivist\'s fingers.'),
    'beyond/archivist': t('beyond/finger', 'relicforge:sun_shard', 'challenge', 'Closing Time', 'Defeat the Blighted Archivist.'),
    'beyond/ink': t('beyond/archivist', 'relicforge:original_ink', 'goal', 'Penmanship', 'Write a relic with Original Ink.'),
    'beyond/godbox': t('beyond/archivist', 'relicforge:godbox', 'challenge', 'Rewind', 'Open the Godbox.'),
    # The Plenum (Nether/End step 7, design 5.3): the Nether's plant. Walks are watched by interstice.NetherEndDeeds.
    'plenum/root': (None, 'relicforge:mainsteel_plate', 'task', 'The Plenum', 'Go down into the Nether.',
                    {'nether': enter('minecraft:the_nether')}, None, False),
    'plenum/lava_sea': t('main/mains', 'minecraft:lava_bucket', 'goal', 'Mind the Gap', 'Walk the roof of a Main across a lava sea.'),
    'plenum/inside': t('main/mains', 'relicforge:main_hatch', 'goal', 'Service Tunnel', 'Walk a long way inside a Main.'),
    'plenum/tap': t('main/mains', 'relicforge:pressure_core', 'task', 'Line Pressure', 'Draw from a Main with a Plenum Tap.'),
    'plenum/valve_hall': t('main/mains', 'relicforge:hall_gauge', 'goal', 'Balanced', 'Bring a Valve Hall\'s gauges into the green.'),
    'plenum/plant_cache': t('plenum/valve_hall', 'relicforge:plant_cache', 'task', 'Petty Cash', 'Open a plant cache.'),
    'plenum/blowdown': t('main/mains', 'relicforge:pressure_seal', 'goal', 'Blowdown', 'Close a Blowdown before it empties.'),
    'plenum/root_cut': t('main/mains', 'minecraft:crimson_roots', 'goal', 'Weeding', 'Cut a Blight root off a Main.'),
    'plenum/incinerator': t('plenum/root', 'minecraft:wither_skeleton_skull', 'challenge', 'The Incinerator', 'Strike the Wither in a fight it lost.'),
    'plenum/flue': t('plenum/incinerator', 'relicforge:hall_gauge', 'goal', 'Open the Flue', 'Blast a Wither with steam from a fed flue.'),
    'plenum/stoked': t('plenum/incinerator', 'minecraft:soul_sand', 'challenge', 'Stoked', 'Strike down a Wither summoned in an Incinerator.'),
    'plenum/ashen': t('plenum/incinerator', 'relicforge:incinerator_ash', 'goal', 'Burnt Offering', 'Burn something off a relic the Wither carried.'),
    'plenum/stoker': t('plenum/root', 'minecraft:blaze_powder', 'task', 'Disgruntled Staff', 'Kill a Stoker.'),
    'plenum/mainsteel': t('main/mains', 'relicforge:mainsteel_plate', 'task', 'Salvage', 'Take a Mainsteel plate.',
                          {'plate': has('relicforge:mainsteel_plate')}),
    'plenum/barter': t('plenum/root', 'minecraft:gold_ingot', 'task', 'Gold Standard', 'Barter a relic away to the piglins.'),
    'plenum/hoard': t('plenum/barter', 'minecraft:gilded_blackstone', 'goal', 'Hoarder\'s Share', 'Open a bastion\'s Hoard.'),
    # The Interstice (step 7): the End's lines between the rooms.
    'interstice/root': (None, 'relicforge:strand_fibre', 'task', 'The Interstice', 'Go through to the End.',
                        {'end': enter('minecraft:the_end')}, None, False),
    'interstice/strand_walk': t('interstice/root', 'relicforge:strand_bundle', 'goal', 'Tightrope', 'Walk a Strand from one island to the next.'),
    'interstice/fibre': t('interstice/root', 'relicforge:strand_fibre', 'task', 'Loose Thread', 'Take Strand fibre.',
                          {'fibre': has('relicforge:strand_fibre')}),
    'interstice/splicer': t('interstice/root', 'minecraft:shears', 'task', 'Line Crew', 'Kill a Splicer.'),
    'interstice/locker': t('interstice/root', 'relicforge:splice_locker', 'task', 'Lost Property', 'Open a Splice Locker.'),
    'interstice/every_room': t('main/stitch', 'minecraft:ender_eye', 'challenge', 'Every Room in the House',
                               'Come through a Stitch into every kind of room.',
                               {r: code() for r in ROOM_KINDS}, [[r] for r in ROOM_KINDS]),
    'interstice/lost': t('interstice/strand_walk', 'minecraft:compass', 'task', 'Wrong Turn', 'Get lost on a Strand.'),
    'interstice/plating': t('interstice/root', 'relicforge:lattice_filings', 'goal', 'Stripped', 'Cut a stretch of Strand plating clean.'),
    'interstice/own_seam': t('interstice/plating', 'minecraft:grass_block', 'goal', 'Home Front', 'Cut plating back by your own world\'s Seam.'),
    'interstice/courier': t('interstice/plating', 'relicforge:hegemon_kernel_shard', 'goal', 'Intercepted', 'Break a Courier on the Annex\'s Strand.'),
    'interstice/filings': t('interstice/plating', 'relicforge:lattice_filings', 'task', 'Filed Down', 'File a Breach Key with Lattice Filings.'),
    'interstice/keeper': t('interstice/root', 'minecraft:dragon_egg', 'challenge', 'Keeper of the Knot', 'Strike the Ender Dragon in a fight it lost.'),
    'interstice/tear_closed': t('interstice/keeper', 'relicforge:strand_binding', 'goal', 'Slammed Shut', 'Cut the knots holding a tear in the Knot.'),
    'interstice/seam_gate': t('interstice/keeper', 'minecraft:dragon_egg', 'challenge', 'Town Square', 'Be there when a Gatehouse keyed with the Dragon Egg tears open onto a Seam.'),
    'interstice/knotted': t('interstice/keeper', 'relicforge:knot_scale', 'goal', 'Tied Off', 'Tie a relic the Dragon carried to another.'),
    'interstice/dragon_crew': t('interstice/root', 'minecraft:dragon_head', 'challenge', 'Again, Together', 'Kill a respawned Dragon with your Crew.'),
    'interstice/strand_up': t('interstice/root', 'minecraft:chain', 'goal', 'Loose End', 'Find the Strand that goes up.', hidden=True),

    # Guide pass (2026-10-27, Q6 A): steps the playtest server reached with nothing to mark them.
    'workshop/crew': t('main/root', 'minecraft:white_banner', 'task', 'Strength in Numbers', 'Join a Crew.'),
    'workshop/revive': t('workshop/crew', 'minecraft:golden_apple', 'goal', 'Back on Your Feet', 'Pick a downed crew-mate up.'),
    'workshop/hand_off': t('workshop/crew', 'minecraft:bundle', 'task', 'Here, Take This', 'Hand something to a crew-mate.'),
    'workshop/forged_fabled': t('main/tempered', 'minecraft:amethyst_shard', 'goal', 'Masterwork', 'Forge something of Fabled rank.'),
    'workshop/alloy': t('main/artifact', 'minecraft:copper_ingot', 'task', 'Mixed Metals', 'Make a named alloy.'),
    'workshop/blueprint': t('main/artifact', 'minecraft:paper', 'task', 'By the Book', 'Forge an artifact from a blueprint.'),
    'workshop/cinder': t('main/artifact', 'relicforge:phoenix_cinder', 'task', 'Second Wind', 'Burn a Phoenix Cinder to try a stage again.'),
    'workshop/apotheosis': t('main/grand_works', 'minecraft:totem_of_undying', 'challenge', 'Apotheosis', 'See a piece rise a rank in a crucible.'),
    'relics/level_20': t('relics/level_10', 'minecraft:experience_bottle', 'goal', 'Journeyman', 'Reach Assimilation level 20.'),
    'relics/level_40': t('relics/level_30', 'minecraft:enchanted_book', 'challenge', 'Old Hand', 'Reach Assimilation level 40.'),
    'relics/level_50': t('relics/level_40', 'minecraft:enchanted_book', 'challenge', 'Grizzled', 'Reach Assimilation level 50.'),
    'relics/level_60': t('relics/level_50', 'minecraft:nether_star', 'challenge', 'Assimilated', 'Reach Assimilation level 60.'),
    'relics/paragon': t('relics/level_60', 'minecraft:nether_star', 'challenge', 'Past the Margin', 'Earn a Paragon level.'),
    'relics/new_leaf': t('relics/level_60', 'minecraft:book', 'challenge', 'New Leaf', 'Turn over a new leaf.'),
    # New Leaf depth pass step 7: the Margin's deeds, granted by MarginLive (Margins.deeds).
    'relics/margin_ink': t('relics/new_leaf', 'minecraft:feather', 'task', 'Marginalia', 'Light a place in the Margin.'),
    'relics/rubric': t('relics/margin_ink', 'minecraft:red_dye', 'goal', 'Red Letter Day', 'Light a Rubric or a Seal.'),
    'relics/gutter': t('relics/margin_ink', 'minecraft:ink_sac', 'challenge', 'In the Gutter', 'Open the Gutter.'),
    'relics/illumination': t('relics/new_leaf', 'minecraft:glow_ink_sac', 'goal', 'Illuminated', 'Take a place in your Path\'s Illumination.'),
    'relics/inkstone': t('relics/margin_ink', 'relicforge:inkstone', 'task', 'Set in Stone', 'Light a Well with an Inkstone in it.'),
    'relics/named_inkstone': t('relics/inkstone', 'relicforge:inkstone', 'goal', 'Strange Ink', 'Light a Well holding a named Inkstone.'),
    'relics/quire': t('relics/margin_ink', 'relicforge:quire', 'task', 'Stitched In', 'Stitch a Quire into a Binding.'),
    'relics/large_quire': t('relics/quire', 'relicforge:quire', 'challenge', 'Bound Volume', 'Light all three Glosses of a Large Quire.'),
    'relics/transcendent': t('relics/mythic', 'minecraft:end_crystal', 'challenge', 'Transcendent', 'Bear a relic past Mythic.'),
    'ledger/awoken': t('main/ichor', 'relicforge:blight_chitin', 'task', 'Something in the Sky', 'Wake the Blight.', hidden=True),
    'ledger/heart_seed': t('main/works', 'relicforge:heart_seed', 'goal', 'Sown', 'Plant a Heart Seed.'),
    'ledger/summons': t('main/works', 'relicforge:blight_heart', 'goal', 'Answered', 'Answer a Summons.'),
    'ledger/courier': t('ledger/summons', 'relicforge:hegemon_kernel_shard', 'goal', 'Return Address', 'See a Courier set out.'),
    'ledger/regalia': t('main/sovereign', 'minecraft:golden_helmet', 'goal', 'Crown Jewels', 'Take a piece of a Sovereign\'s regalia.',
                        *any_of('regalia', [has('relicforge:regalia_' + a) for a in REGALIA])),
}
for _rite, (_icon, _t1, _d1, _t2, _d2) in RITES.items():
    NEW[f'cornerstones/{_rite}'] = t('cornerstones/root', _icon, 'task', _t1, _d1)
    NEW[f'cornerstones/{_rite}_mythic'] = t(f'cornerstones/{_rite}', _icon, 'challenge', _t2, _d2)
for _lvl, _title in LEVELS.items():
    NEW[f'personnel/level_{_lvl}'] = t('main/backrooms', LEVEL_ICONS[_lvl], 'task', _title, f'Find your way into {LEVEL_NAMES[_lvl]}.',
                                       {'enter': enter(f'relicforge:{_lvl}')}, hidden=True)
for _head, (_lvl, _title, _icon) in HEADS.items():
    NEW[f'personnel/head_{_head}'] = t('main/department_head', _icon, 'goal', _title,
                                       f'Defeat {HEAD_NAMES[_head]} in {LEVEL_NAMES[_lvl]}.', {'kill': head_kill(_lvl)})
TREE.update(NEW)

# Secrets step 9: the Incidents divider, one page per kind of seal (core.secret.SealKind), granted to whoever stands
# there when it gives (secret.Seals.open), and the outbreak to the hands on the valve. Redacted until earned; the binder
# draws the redaction in this world's House Script (client/advancement/BinderScreen, IncidentGlyphs).
INCIDENTS = {
    'research_door': ('minecraft:iron_door', 'goal', 'Staff Only Beyond This Point', 'Be there when the Staff Lift first runs.'),
    'off_plan_door': ('minecraft:chain', 'goal', 'Not on the Plan', 'Be there when the service lifts first run.'),
    'staff_lounge': ('minecraft:oak_door', 'task', 'Break Room', 'Be there when the door with no handle opens.'),
    'sky_hatch': ('minecraft:glass_pane', 'goal', 'Maintenance Access', 'Be there when the hatch in the sky opens.'),
    'breach_word': ('minecraft:name_tag', 'challenge', 'The Word for It', 'Be there when the Breach learns the world\'s word.'),
    'archivist_name': ('minecraft:writable_book', 'challenge', 'Called by Name', 'Be there when the Archivist\'s name is cut.'),
    'head_weakness': ('minecraft:bell', 'task', 'Weak Spot', 'Be there when a Department Head\'s weakness is learnt.'),
    'thin_place': ('minecraft:cobweb', 'task', 'Thin Walls', 'Be there when a thin place opens.'),
    'canon_recipe': ('relicforge:relic', 'challenge', 'By the Book', 'Be there when a canon recipe is found.'),
    'unwritten_glyphs': ('minecraft:ink_sac', 'challenge', 'Unwritten', 'Be there when the unwritten glyphs are read.'),
    'named_alloy': ('minecraft:iron_ingot', 'goal', 'Off the Books', 'Be there when an unlisted alloy is named.'),
    'hidden_brew': ('minecraft:potion', 'goal', 'House Blend', 'Be there when an unlisted brew is named.'),
    'the_author': ('minecraft:written_book', 'challenge', 'The Author', 'Be there when the pages are signed.'),
    'hive_cell': ('minecraft:glass', 'goal', 'Specimen', 'Be there when the Hive culture\'s cell is unsealed.'),
    'release': ('relicforge:blight_comb', 'challenge', 'Outbreak', 'Have a hand on the wheel when a cell is let out.'),
    # "A working lab" step 5: a groove of your own run into the House's mains (secret.FloorMains.siphon).
    'house_tap': ('relicforge:house_alloy', 'task', 'Off the Mains', 'Be there when the House\'s Mana is drawn off.'),
    # The Withheld Index: each suite filed (the world's, so everyone gets it, late joiners too; writes its guide page).
    'filed_rigging': ('minecraft:lead', 'goal', 'Rigging, Filed', 'Be in a world where the Dome Footing is opened.'),
    'filed_confiscation': ('minecraft:name_tag', 'goal', 'Confiscation, Filed', 'Be in a world where the Renovation is opened.'),
    'filed_pipework': ('minecraft:lightning_rod', 'goal', 'Pipework, Filed', 'Be in a world where the Blind Main is opened.'),
    'filed_cradle': ('minecraft:string', 'goal', 'Cat\'s Cradle, Filed', 'Be in a world where the Unwoven Knot is opened.'),
    'filed_ballast': ('minecraft:heart_of_the_sea', 'goal', 'Ballast, Filed', 'Be in a world where the Bathysphere is opened.'),
    'filed_ablative': ('minecraft:iron_chestplate', 'goal', 'Ablative, Filed', 'Be in a world where the Decommissioned Line is opened.'),
    'filed_refiling': ('minecraft:bookshelf', 'goal', 'Re-filing, Filed', 'Be in a world where Cell Zero is opened.'),
    'filed_extrude': ('minecraft:piston', 'challenge', 'Extrude, Filed', 'Be in a world where the Unfiled Drawer is opened.'),
}
TREE['incidents/root'] = t(None, 'relicforge:casebook', 'task', 'Incidents', 'The building has started a file on you.')
for _k, (_icon, _frame, _title, _desc) in INCIDENTS.items():
    TREE[f'incidents/{_k}'] = t('incidents/root', _icon, _frame, _title, _desc)

# Each divider's paper, which the binder screen draws (client/advancement/BinderArt); the JSON background is its 16x16 _tile.
ROOTS = {'main/root': 'workshop', 'main/relic': 'relics', 'cornerstones/root': 'cornerstones', 'main/facsimile': 'field',
         'main/backrooms': 'personnel', 'main/ichor': 'ledger', 'main/the_wall': 'beyond', 'plenum/root': 'plenum',
         'interstice/root': 'interstice', 'incidents/root': 'incidents'}
# Shown as a redacted bar in the binder until earned (the Beyond the Wall pages and the jokes); see BinderScreen.
# Earned without a toast or a chat line (rf531: a page's unlock the player shouldn't be told about).
QUIET = {'workshop/out_of_tune', 'ledger/awoken'}
REDACTED = {k for k in TREE if k.startswith('beyond/') or k.startswith('incidents/') and k != 'incidents/root' or k in ('workshop/ink_blot', 'relics/no_refunds', 'personnel/nap',
                                                                  'relics/transcendent', 'relics/paragon')}


KEY_TOKEN = re.compile(r'\{(key\.[a-z0-9_.]+)\}')


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        f.write(json.dumps(data, indent=2) + '\n')


def lang_key(path):
    """main/hearth keeps its old key advancements.relicforge.hearth; workshop/fuse is advancements.relicforge.workshop.fuse."""
    return 'advancements.relicforge.' + (path[5:] if path.startswith('main/') else path.replace('/', '.'))


# P4 (audit 2026-10-25, Q24 A): the binder redacts these until earned, so chat must not name them to the whole server.
SECRET = ('beyond/', 'personnel/', 'incidents/')


def tree():
    lang = {}
    for path, (parent, icon, frame, title, desc, criteria, reqs, hidden) in TREE.items():
        key = lang_key(path)
        lang[key + '.title'] = title
        # A key named in a description is written {key.relicforge.core}: it becomes a keybind argument, so it reads as
        # the key the player has bound (rf558), never a hard-coded letter.
        keys = KEY_TOKEN.findall(desc)
        lang[key + '.description'] = KEY_TOKEN.sub('%s', desc)
        description = {'translate': key + '.description'}
        if keys:
            description['with'] = [{'keybind': k} for k in keys]
        ticked = list(criteria.values()) == [{'trigger': 'minecraft:tick'}] or path in QUIET
        # An icon must be a registered item; a model variant is the item plus the nbt its override reads.
        icon = {'item': icon[0], 'nbt': icon[1]} if isinstance(icon, tuple) else {'item': icon}
        display = {'icon': icon, 'title': {'translate': key + '.title'},
                   'description': description, 'frame': frame,
                   'show_toast': not ticked, 'announce_to_chat': not ticked and frame != 'task' and not path.startswith(SECRET),
                   'hidden': hidden}
        if parent is None:
            display['background'] = f'relicforge:textures/gui/binder/bg_{ROOTS[path]}_tile.png'
        adv = {'display': display}
        if parent is not None:
            assert parent in TREE, (path, parent)
            adv['parent'] = f'relicforge:{parent}'
        adv['criteria'] = criteria
        if reqs:
            adv['requirements'] = reqs
        write(f'{ADV}/{path}.json', adv)
    # The binder's own data: which root is which divider, and which pages stay redacted until earned.
    write(f'{RES}/assets/relicforge/binder.json', {'dividers': {f'relicforge:{k}': v for k, v in ROOTS.items()},
                                                   'redacted': sorted(f'relicforge:{k}' for k in REDACTED)})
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
    """Appends missing keys before the closing brace; the generator's own advancement keys that changed are rewritten
    in place (nothing else in the shared lang file is touched)."""
    text = open(LANG, encoding='utf-8').read()
    have = json.loads(text)
    changed = {k: v for k, v in entries.items() if k in have and have[k] != v}
    for k, v in changed.items():
        line = re.compile(r'^(\s*)' + re.escape(json.dumps(k)) + r': .*?(,?)$', re.M)
        text, n = line.subn(lambda m: f'{m.group(1)}{json.dumps(k)}: {json.dumps(v, ensure_ascii=False)}{m.group(2)}', text, count=1)
        assert n == 1, k
    missing = {k: v for k, v in entries.items() if k not in have}
    if missing:
        body = text.rstrip()
        assert body.endswith('}')
        body = body[:-1].rstrip()
        lines = ',\n'.join(f'  {json.dumps(k)}: {json.dumps(v, ensure_ascii=False)}' for k, v in missing.items())
        text = body + ',\n' + lines + '\n}\n'
    with open(LANG, 'w', encoding='utf-8') as f:
        f.write(text)
    json.loads(text)
    return len(missing) + len(changed)

if __name__ == '__main__':
    lang = tree()
    recipes()
    print(f'{len(TREE)} advancements, {len(glob.glob(RECIPES + "/*.json"))} recipe unlocks, {add_lang(lang)} lang keys added')
