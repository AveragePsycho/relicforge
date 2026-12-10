#!/usr/bin/env python3
"""rf765: a purpose-made block for every station part, and better models for the station body blocks.

Jams 2026-11-07: "the models for the various bench components & upgrades need to be substantially improved", and
every part gets its own block (the vanilla stand-ins already placed keep counting, workshop.Stations.part).

Writes, for each part in PARTS: its block model (blocky cuboids on the workshop textures and vanilla ones), blockstate
(faces its placer), item model, loot table and shapeless recipe (the old stand-in plus what makes it the real thing);
and src/main/java/com/jams/relicforge/registry/StationPartBlocks.java (the registrations, shapes from the models).
Also rewrites the body block models in BODIES and the hammer rack and chimney. Lang names are added to en_us.json.
Run from the repo root: python3 tools/gen_station_parts.py. Deterministic.
"""
import json, os, re, sys

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402
from gen_backrooms import fit_uvs  # noqa: E402  (keeps uvs on their texture; ModelUvTest)

ROOT = 'src/main/resources'
A = f'{ROOT}/assets/relicforge'
D = f'{ROOT}/data/relicforge'
W = 'relicforge:block/workshop/'
V = 'minecraft:block/'
FACES = ('north', 'south', 'east', 'west', 'up', 'down')


def box(frm, to, tex, faces=FACES, rot=None, shade=True, **per):
    """A cuboid. per= gives some faces another texture (up='top'). rot=(axis, angle, origin)."""
    el = {'from': list(frm), 'to': list(to), 'faces': {f: {'texture': '#' + per.get(f, tex)} for f in faces}}
    if rot:
        el['rotation'] = {'axis': rot[0], 'angle': rot[1], 'origin': list(rot[2])}
    if not shade:
        el['shade'] = False
    return el


def plane_z(x0, y0, x1, y1, z, tex):
    """A flat cross piece facing north and south (a flame, a thread)."""
    return box((x0, y0, z), (x1, y1, z), tex, faces=('north', 'south'), shade=False)


def plane_x(z0, y0, z1, y1, x, tex):
    return box((x, y0, z0), (x, y1, z1), tex, faces=('east', 'west'), shade=False)


def tub(frm, to, tex, t=1.0):
    """An open-topped box: a floor and four walls of thickness t, each with its own top (so the rim shows from above)."""
    (x0, y0, z0), (x1, y1, z1) = frm, to
    return [box((x0, y0, z0), (x1, y0 + t, z1), tex),
            box((x0, y0 + t, z0), (x1, y1, z0 + t), tex), box((x0, y0 + t, z1 - t), (x1, y1, z1), tex),
            box((x0, y0 + t, z0 + t), (x0 + t, y1, z1 - t), tex), box((x1 - t, y0 + t, z0 + t), (x1, y1, z1 - t), tex)]


def rim(x0, z0, x1, z1, y0, y1, tex, t=1.0):
    """A band round a box's top: four bars."""
    return [box((x0, y0, z0), (x1, y1, z0 + t), tex), box((x0, y0, z1 - t), (x1, y1, z1), tex),
            box((x0, y0, z0 + t), (x0 + t, y1, z1 - t), tex), box((x1 - t, y0, z0 + t), (x1, y1, z1 - t), tex)]


def legs(x0, z0, x1, z1, h, tex, w=1.5, y=0):
    return [box((x0, y, z0), (x0 + w, h, z0 + w), tex), box((x1 - w, y, z0), (x1, h, z0 + w), tex),
            box((x0, y, z1 - w), (x0 + w, h, z1), tex), box((x1 - w, y, z1 - w), (x1, h, z1), tex)]


def disc_x(x0, x1, cy, cz, r, tex, rim=None):
    """A wheel standing in the y-z plane (turning about x): an octagon of three boxes."""
    k = round(r * 0.42 * 2) / 2
    els = [box((x0, cy - r, cz - k), (x1, cy + r, cz + k), tex), box((x0, cy - k, cz - r), (x1, cy + k, cz + r), tex),
           box((x0 + 0.01, cy - r + 1, cz - r + 1), (x1 - 0.01, cy + r - 1, cz + r - 1), rim or tex)]
    return els


def disc_y(y0, y1, cx, cz, r, tex):
    """A flat disc lying down: an octagon of three boxes."""
    k = round(r * 0.42 * 2) / 2
    return [box((cx - r, y0, cz - k), (cx + r, y1, cz + k), tex), box((cx - k, y0, cz - r), (cx + k, y1, cz + r), tex),
            box((cx - r + 1, y0 + 0.01, cz - r + 1), (cx + r - 1, y1 - 0.01, cz + r - 1), tex)]


def ring_z(cx, cy, r, z0, z1, tex, t=1.0):
    """A square-ish ring standing in the x-y plane (a lens rim, a wheel rim)."""
    return [box((cx - r, cy + r - t, z0), (cx + r, cy + r, z1), tex), box((cx - r, cy - r, z0), (cx + r, cy - r + t, z1), tex),
            box((cx - r, cy - r + t, z0), (cx - r + t, cy + r - t, z1), tex), box((cx + r - t, cy - r + t, z0), (cx + r, cy + r - t, z1), tex)]


def moving(name, *els):
    """Plan 01 (living blocks): marks elements as the moving part `name`. The block's model leaves them out; they go in
    block/<id>__<name> (drawn by client.living.LivingRenderer, pivots in core.living.LivingSpecs) and block/<id>__whole."""
    out = []
    for e in els:
        for el in (e if isinstance(e, list) else [e]):
            el['_part'] = name
            out.append(el)
    return out


def living_split(elements):
    """(static elements, {part name: its elements}) for elements marked by moving()."""
    static, parts = [], {}
    for el in elements:
        if '_part' in el:
            parts.setdefault(el['_part'], []).append(el)
        else:
            static.append(el)
    return static, parts


def write_living(name, textures, elements, models_dir, part_name=None):
    """Writes block/<name> (static), block/<name>__<part> and block/<name>__whole; returns True if anything moves.
    part_name: the name the part models go under (a tiered station's tiers share the base name's parts)."""
    static, parts = living_split(elements)
    write(f'{models_dir}/{name}.json', model(textures, static))
    if not parts:
        return False
    for pn, els in parts.items():
        write(f'{models_dir}/{part_name or name}__{pn}.json', model(textures, els))
    write(f'{models_dir}/{name}__whole.json', model(textures, elements))
    return True


T = {  # shared texture names
    'iron': W + 'iron', 'dark': W + 'stone_dark', 'stone': W + 'stone', 'planks': W + 'planks', 'log': W + 'log_side',
    'log_top': W + 'log_top', 'trim': W + 'trim', 'brass': W + 'brass', 'copper': W + 'copper', 'leather': W + 'leather',
    'coal': W + 'coal', 'embers': W + 'embers', 'flame': W + 'flame', 'glass': W + 'glass', 'wax': W + 'wax',
    'candle': W + 'candle', 'water': W + 'water', 'marble': W + 'marble', 'anvil': W + 'anvil', 'face': W + 'anvil',
    'pages': W + 'pages', 'paper': W + 'paper', 'ink': W + 'ink', 'amethyst': W + 'amethyst', 'chip': W + 'chip_resonant',
    'cork': W + 'cork', 'sack': W + 'sack', 'powder': W + 'powder', 'rune': W + 'rune_plate',
    'book_r': W + 'book_red', 'book_g': W + 'book_green', 'book_b': W + 'book_blue',
}


def tex(*names, **extra):
    t = {n: T[n] for n in names}
    t.update(extra)
    return t


# ---- the parts ------------------------------------------------------------------------------------------------
# part id -> block id, name, textures, elements, recipe (shapeless ingredients), sound, map colour, light, tool

PARTS = {}


def part(pid, block, name, textures, elements, recipe, sound='METAL', colour='METAL', light=0, tool='pickaxe'):
    PARTS[pid] = dict(block=block, name=name, textures=textures, elements=elements, recipe=recipe, sound=sound,
                      colour=colour, light=light, tool=tool)


I = lambda i: {'item': 'minecraft:' + i}
G = lambda t: {'tag': 'minecraft:' + t}

# The Forge Anvil's.
part('horn', 'anvil_horn', 'Anvil Horn', tex('iron', 'dark', 'face', 'trim'), [
    box((3, 0, 6), (13, 2, 16), 'dark'), box((4, 2, 7), (12, 6, 15), 'dark'),               # the block it sits in
    box((4.5, 6, 7.5), (11.5, 7, 14.5), 'trim'),
    box((5, 7, 8), (11, 12, 15), 'iron', up='face'),                                        # the horn's root
    box((5.5, 7.5, 4.5), (10.5, 11.5, 8), 'iron', up='face'),
    box((6.25, 8.25, 2), (9.75, 11, 4.5), 'iron', up='face'),
    box((7, 9, 0.25), (9, 10.5, 2), 'iron'),                                                # the point
], [I('pointed_dripstone'), I('iron_ingot')])

part('hardy', 'hardy_tool', 'Hardy Tool', tex('iron', 'log', 'log_top', 'face', 'dark'), [
    box((3, 0, 3), (13, 9, 13), 'log', up='log_top', down='log_top'),                       # the stump
    box((2.5, 9, 2.5), (13.5, 10.5, 13.5), 'iron', up='face'),                              # the hardy plate
    box((3, 10.5, 3), (4, 11, 4), 'dark'), box((12, 10.5, 3), (13, 11, 4), 'dark'),         # its rivets
    box((3, 10.5, 12), (4, 11, 13), 'dark'), box((12, 10.5, 12), (13, 11, 13), 'dark'),
    box((7, 10.5, 7), (9, 12.5, 9), 'iron'),                                                # the shank
    box((5, 12.5, 6.5), (11, 14, 9.5), 'iron', up='face'),                                  # the cutting wedge
    box((6, 14, 7.25), (10, 15.25, 8.75), 'face'),
], [I('iron_trapdoor'), I('iron_ingot')])

part('brazier', 'forge_brazier', 'Forge Brazier', tex('iron', 'coal', 'embers', 'dark', fire=V + 'campfire_fire'), [
    box((3, 0, 3), (4.5, 5, 4.5), 'dark'), box((11.5, 0, 3), (13, 5, 4.5), 'dark'), box((7.25, 0, 11.5), (8.75, 5, 13), 'dark'),
    box((2, 5, 2), (14, 6, 14), 'iron'),                                                    # the bowl
    box((1.5, 6, 1.5), (14.5, 9, 2.5), 'iron'), box((1.5, 6, 13.5), (14.5, 9, 14.5), 'iron'),
    box((1.5, 6, 2.5), (2.5, 9, 13.5), 'iron'), box((13.5, 6, 2.5), (14.5, 9, 13.5), 'iron'),
    box((2.5, 6, 2.5), (13.5, 8, 13.5), 'coal', up='embers'),                              # the coals
    box((5, 8, 5), (8, 9, 8), 'embers'), box((8.5, 8, 7.5), (11, 9.5, 10.5), 'embers'),
    plane_z(3, 8, 13, 16, 8, 'fire'), plane_x(3, 8, 13, 16, 8, 'fire'),                     # the flames
], [I('campfire'), I('iron_ingot')], light=14)

part('slack_tub', 'slack_tub', 'Slack Tub', tex('planks', 'iron', 'water', 'dark', 'log'), [
    box((2, 0, 2), (14, 1, 14), 'planks'),
    box((2, 1, 2), (14, 11, 3), 'planks'), box((2, 1, 13), (14, 11, 14), 'planks'),         # the staves
    box((2, 1, 3), (3, 11, 13), 'planks'), box((13, 1, 3), (14, 11, 13), 'planks'),
    box((1.75, 2, 1.75), (14.25, 3, 14.25), 'iron'), box((1.75, 8, 1.75), (14.25, 9, 14.25), 'iron'),  # hoops
    box((3, 1, 3), (13, 9.5, 13), 'water', faces=('up',)),                                  # the slack water
    box((4, 9.5, 6), (12, 10, 7), 'dark'),                                                  # tongs across the rim
    box((11, 10, 5.5), (12, 13.5, 7.5), 'dark', rot=('x', -22.5, (11.5, 10, 6.5))),
    box((0.75, 6, 6.5), (2, 9, 9.5), 'log'), box((14, 6, 6.5), (15.25, 9, 9.5), 'log'),     # lugs
], [I('cauldron'), I('water_bucket')], sound='WOOD', colour='WOOD', tool='axe')

# The Quench Trough's.
part('oil_cask', 'oil_cask', 'Oil Cask', tex('planks', 'iron', 'dark', 'log', 'log_top', 'brass', 'ink'), [
    box((2, 0, 3), (4, 3.5, 13), 'log'), box((12, 0, 3), (14, 3.5, 13), 'log'),              # the cradle
    box((1, 4, 4), (15, 13, 12), 'planks', east='log_top', west='log_top'),                  # the cask on its side
    box((1.01, 3, 5), (14.99, 14, 11), 'planks', east='log_top', west='log_top'),
    box((2.5, 2.75, 3.75), (3.75, 14.25, 12.25), 'iron'), box((12.25, 2.75, 3.75), (13.5, 14.25, 12.25), 'iron'),
    box((7.25, 7, 2.75), (8.75, 8.5, 4), 'brass'),                                         # the spigot
    box((7.5, 5.5, 3), (8.5, 7, 3.75), 'brass'),
    box((7.75, 4.5, 3.1), (8.25, 5.5, 3.6), 'ink'),                                         # a drop of oil
    box((6, 13, 7), (10, 14.5, 9), 'cork'),                                                 # the bung
], [I('barrel'), I('honeycomb')], sound='WOOD', colour='WOOD', tool='axe')
PARTS['oil_cask']['textures']['cork'] = T['cork']

part('ice_chest', 'ice_chest', 'Ice Chest', tex('planks', 'iron', 'brass', 'log', ice=V + 'packed_ice', blue=V + 'blue_ice'), [
    *tub((1, 0, 2), (15, 9, 14), 'planks'),
    box((2, 1, 3), (14, 7.5, 13), 'ice', faces=('up',)),
    box((2, 8, 3), (6.5, 11, 7.5), 'ice'), box((7, 8, 4), (11, 10, 8), 'blue'),              # ice blocks heaped in it
    box((9, 8, 8.5), (13.5, 11.5, 12.5), 'ice'), box((3, 8, 8.5), (8, 9.5, 12.5), 'blue'),
    box((0.75, 0, 1.75), (2, 9.25, 3), 'iron'), box((14, 0, 1.75), (15.25, 9.25, 3), 'iron'),  # corner bands
    box((0.75, 0, 13), (2, 9.25, 14.25), 'iron'), box((14, 0, 13), (15.25, 9.25, 14.25), 'iron'),
    box((1, 9, 14), (15, 15, 15.5), 'planks'),                                              # the lid, thrown back
    box((6.5, 13, 13.5), (9.5, 14, 14), 'brass'),                                           # its hasp
    box((0, 4, 6.5), (1, 6, 9.5), 'iron'), box((15, 4, 6.5), (16, 6, 9.5), 'iron'),         # handles
], [I('chest'), I('packed_ice')], sound='WOOD', colour='ICE', tool='axe')

part('hoist', 'quench_hoist', 'Quench Hoist', tex('log', 'log_top', 'planks', 'iron', 'dark', 'brass'), [
    box((4, 0, 10), (12, 1.5, 16), 'dark'),                                                 # the foot
    box((6, 1.5, 12), (10, 16, 16), 'log', up='log_top'),                                   # the post
    box((7, 13.5, 1), (9, 15.5, 12), 'planks'),                                             # the jib
    box((7.5, 10, 9.5), (8.5, 13.5, 12), 'planks', rot=('x', 45, (8, 13.5, 12))),           # its brace
    box((6.75, 12, 2), (9.25, 13.5, 4.5), 'brass'),                                         # the pulley
    box((7.5, 10.5, 2.75), (8.5, 12, 3.75), 'iron'), box((7.6, 9.25, 2.85), (8.4, 10.5, 3.65), 'dark'),  # the chain's top links
    # Plan 01: the hook comes down 6 px while the work is dipped (core.living.LivingSpecs.HOIST_DROP). Its own chain is
    # thinner and runs up inside the links above, the pulley and the jib, so 6 px of it pays out with no gap.
    *moving('hook',
            box((7.7, 9.24, 2.95), (8.3, 15.4, 3.55), 'dark'),                                # the chain that pays out
            box((7.5, 8.5, 2.75), (8.5, 9.24, 3.75), 'iron'),                                 # its last link
            box((6.5, 7.5, 2.75), (9.5, 8.5, 3.75), 'iron'), box((6.5, 6.25, 2.75), (7.5, 7.5, 3.75), 'iron')),  # the hook
    box((5.5, 1, 10.5), (6, 9, 11), 'iron'),                                                # the haul rope's cleat
], [I('chain'), G('logs'), I('iron_ingot')], sound='WOOD', colour='WOOD', tool='axe')

# The Grindstone Mill's.
part('wheel', 'grinding_wheel', 'Grinding Wheel', tex('log', 'log_top', 'planks', 'iron', 'stone', grit=V + 'tuff'), [
    box((0.5, 0, 4), (15.5, 2, 12), 'planks'),                                              # the sill
    box((1, 2, 6), (3.5, 11, 10), 'log', up='log_top'), box((12.5, 2, 6), (15, 11, 10), 'log', up='log_top'),
    *moving('wheel',                                                                        # turns while a smith grinds
            box((0.5, 8.75, 7.25), (15.5, 10.25, 8.75), 'iron'),                            # the axle
            disc_x(5.5, 10.5, 9.5, 8, 6.5, 'grit'),                                         # the stone
            box((5.25, 8.75, 7.25), (10.75, 10.25, 8.75), 'iron'),
            box((15.5, 8.75, 7.25), (16, 13, 8.75), 'iron'), box((15.5, 12, 7.25), (16, 13, 11), 'iron')),  # the crank
], [I('grindstone'), I('sandstone')], sound='STONE', colour='STONE')

part('treadle', 'treadle', 'Treadle', tex('planks', 'log', 'iron', 'dark', 'leather'), [
    box((1, 0, 1), (15, 1, 15), 'dark'),                                                    # the floor frame
    box((2, 1, 2), (4, 3, 4), 'log'), box((12, 1, 2), (14, 3, 4), 'log'),                   # the pivot blocks
    *moving('pedal',                                                                        # rocks while the work runs
            box((3, 2, 2), (13, 3, 14), 'planks', rot=('x', -22.5, (8, 2.5, 3))),            # the pedal, tipped up
            box((4, 2.75, 4), (12, 3.5, 12), 'leather', rot=('x', -22.5, (8, 2.5, 3)))),
    *moving('rod',                                                                          # rides with the pedal's end
            box((7.5, 5, 12.5), (8.5, 14, 13.5), 'iron')),                                  # the pitman rod
    box((7.25, 12, 12), (8.75, 16, 14), 'iron'),                                            # its guide, the rod's top inside it
], [G('wooden_pressure_plates'), I('iron_nugget'), I('leather')], sound='WOOD', colour='WOOD', tool='axe')

part('drip_cooler', 'drip_cooler', 'Drip Cooler', tex('copper', 'iron', 'water', 'brass', 'dark'), [
    *legs(3, 3, 13, 13, 8, 'iron', w=1.25),
    *tub((3, 8, 3), (13, 15, 13), 'copper'),                                                # the tank
    box((4, 9, 4), (12, 13.5, 12), 'water', faces=('up',)),
    *rim(2.75, 2.75, 13.25, 13.25, 14, 15.25, 'brass', t=1.25),
    box((7.25, 9, 0.5), (8.75, 10.5, 3), 'brass'),                                          # the spout
    box((7.25, 8, 0.5), (8.75, 9, 1.75), 'brass'),
    box((7.75, 6, 0.9), (8.25, 7, 1.4), 'water', shade=False),                              # the drip
    box((5, 0, 0), (11, 1, 3), 'dark'),                                                     # the drip tray
], [I('cauldron'), I('copper_ingot')], colour='COLOR_ORANGE', sound='MOD:GLASSWARE')

def _octagon_wheel():
    """Plan 01: the Water Wheel turns, so its rim is an octagon (eight bars, every corner inside the block at any turn)
    with eight paddles round it, all at 0 or 45 degrees about the axle."""
    c = (8, 8, 8)
    els = []
    for rot in (None, ('z', 45, c)):
        els += [box((5.25, 13.25, 6.5), (10.75, 14.75, 9.5), 'planks', rot=rot),     # rim bars, top and bottom
                box((5.25, 1.25, 6.5), (10.75, 2.75, 9.5), 'planks', rot=rot),
                box((1.25, 5.25, 6.5), (2.75, 10.75, 9.5), 'planks', rot=rot),       # and the sides
                box((13.25, 5.25, 6.5), (14.75, 10.75, 9.5), 'planks', rot=rot),
                box((6.5, 14.75, 5), (9.5, 15.75, 11), 'planks', rot=rot),          # paddles
                box((6.5, 0.25, 5), (9.5, 1.25, 11), 'planks', rot=rot),
                box((0.25, 6.5, 5), (1.25, 9.5, 11), 'planks', rot=rot),
                box((14.75, 6.5, 5), (15.75, 9.5, 11), 'planks', rot=rot),
                box((7.25, 2.75, 7.25), (8.75, 13.25, 8.75), 'log', rot=rot),       # spokes
                box((2.75, 7.25, 7.25), (13.25, 8.75, 8.75), 'log', rot=rot)]
    return els


part('water_wheel', 'water_wheel', 'Water Wheel', tex('planks', 'log', 'log_top', 'iron', 'dark'), [
    *moving('wheel',                                                                        # turns while water touches it
            _octagon_wheel(),
            box((6, 6, 5.5), (10, 10, 10.5), 'iron')),                                      # the hub
    box((7.25, 7.25, 0), (8.75, 8.75, 16), 'dark'),                                         # the axle (still: its bearings)
], [G('planks'), G('planks'), I('iron_ingot'), I('water_bucket')], sound='WOOD', colour='WOOD', tool='axe')

# The Armourer's Stand's three stakes and the rivet set.
STUMP = [box((4, 0, 4), (12, 6, 12), 'log', up='log_top', down='log_top'), box((3.5, 0, 3.5), (12.5, 1, 12.5), 'dark'),
         box((7, 6, 7), (9, 11, 9), 'iron')]
part('stake_flat', 'flat_stake', 'Flat Stake', tex('log', 'log_top', 'iron', 'face', 'dark'), STUMP + [
    box((6, 10, 6), (10, 11, 10), 'iron'),
    box((3, 11, 3), (13, 12.5, 13), 'iron', up='face'),                                     # the flat head
], [I('anvil'), I('iron_ingot')], sound='ANVIL')
part('stake_dome', 'dome_stake', 'Dome Stake', tex('log', 'log_top', 'iron', 'face', 'dark'), STUMP + [
    box((4, 11, 4), (12, 12.5, 12), 'iron', up='face'), box((5, 12.5, 5), (11, 13.75, 11), 'face'),  # the dome, stepped
    box((6, 13.75, 6), (10, 14.5, 10), 'face'),
], [I('chipped_anvil'), I('iron_ingot')], sound='ANVIL')
part('stake_edge', 'edge_stake', 'Edge Stake', tex('log', 'log_top', 'iron', 'face', 'dark'), STUMP + [
    box((2, 11, 6), (14, 12.5, 10), 'iron'), box((2, 12.5, 7), (14, 13.5, 9), 'iron', up='face'),  # the long edge
    box((2, 13.5, 7.5), (14, 14, 8.5), 'face'),
], [I('damaged_anvil'), I('iron_ingot')], sound='ANVIL')

part('rivet_set', 'rivet_set', 'Rivet Set', tex('dark', 'iron', 'face', 'brass', 'planks', 'log'), [
    box((1, 0, 3), (15, 5, 13), 'dark'),                                                    # the block
    box((1.5, 5, 3.5), (9.5, 6, 12.5), 'iron', up='face'),                                  # the dolly
    box((2.5, 6, 5), (3.5, 6.5, 6), 'brass'), box((4.5, 6, 5), (5.5, 6.5, 6), 'brass'),     # rivets set in a row
    box((6.5, 6, 5), (7.5, 6.5, 6), 'brass'),
    box((10.5, 5, 4), (14.5, 7, 12), 'planks'),                                             # the rivet box
    box((11, 6.5, 4.5), (14, 7.5, 11.5), 'brass', faces=('up',)),
    box((3, 6, 8.5), (4, 13, 9.5), 'iron'), box((2.75, 12, 8.25), (4.25, 13, 9.75), 'face'),  # the header punch
    box((5, 6, 9), (12, 7, 10), 'log'), box((11, 6, 8), (13, 8.5, 11), 'iron'),             # its hammer lying by
], [I('smithing_table'), I('iron_nugget')], sound='METAL', colour='METAL')

# The Balance Beam's.
part('counterweight', 'counterweight', 'Counterweight', tex('iron', 'face', 'brass', 'dark'), [
    *disc_y(0, 3, 8, 8, 5.5, 'iron'), box((4, 2.99, 4), (12, 3.01, 12), 'face', faces=('up',)),
    *disc_y(3, 5.5, 8, 8, 4.5, 'dark'),
    *disc_y(5.5, 7.5, 8, 8, 3.5, 'iron'),
    box((7, 7.5, 7), (9, 10, 9), 'iron'),                                                   # the knob
    box((6, 10, 7.5), (10, 11, 8.5), 'brass'), box((6, 11, 7.5), (7, 13, 8.5), 'brass'),     # the lifting ring
    box((9, 11, 7.5), (10, 13, 8.5), 'brass'), box((6, 13, 7.5), (10, 14, 8.5), 'brass'),
], [I('heavy_weighted_pressure_plate'), I('iron_ingot')])

LANTERN = lambda inner: [
    box((5, 0, 5), (11, 1, 11), 'iron'),                                                    # the foot
    box((7.5, 1, 11), (8.5, 15, 12), 'iron'), box((7, 0.5, 10.5), (9, 2, 12.5), 'iron'),     # the stand
    box((7.5, 14, 4), (8.5, 15, 11), 'iron'),                                               # the arm
    box((7.75, 12, 6.75), (8.25, 14, 7.25), 'iron'),
    box((5.5, 5.5, 4.5), (10.5, 6.5, 9.5), 'iron'), box((5.5, 11, 4.5), (10.5, 12, 9.5), 'iron'),  # the cage
    box((6.5, 12, 5.5), (9.5, 12.5, 8.5), 'iron'),
    box((5.5, 6.5, 4.5), (6.25, 11, 5.25), 'iron'), box((9.75, 6.5, 4.5), (10.5, 11, 5.25), 'iron'),
    box((5.5, 6.5, 8.75), (6.25, 11, 9.5), 'iron'), box((9.75, 6.5, 8.75), (10.5, 11, 9.5), 'iron'),
    box((6.25, 6.5, 5.25), (9.75, 11, 8.75), 'glass'),
    box((7, 6.5, 6), (9, 9.5, 8), inner, shade=False),                                      # the flame
]
part('lantern', 'beam_lantern', 'Beam Lantern', tex('iron', 'glass', 'flame'), LANTERN('flame'),
     [I('lantern'), I('iron_nugget')], light=15)

# The Lathe's.
part('tool_rest', 'tool_rest', 'Tool Rest', tex('iron', 'dark', 'face', 'planks', 'log'), [
    box((3, 0, 3), (13, 3, 13), 'dark'),                                                    # the banjo
    box((2, 0, 6), (14, 1.5, 10), 'iron'),
    box((7, 3, 7), (9, 10, 9), 'iron'), box((6.5, 4, 6.5), (9.5, 5, 9.5), 'iron'),           # the post and its clamp
    box((9.5, 4, 7.5), (12, 5, 8.5), 'iron'),
    box((1, 10, 7), (15, 11.5, 9), 'iron', up='face'),                                      # the rest bar
    box((2, 11.5, 6), (10, 12.25, 7), 'iron'), box((10, 11.5, 5.75), (14, 12.5, 7.25), 'log'),  # a gouge laid on it
], [I('barrel'), I('iron_ingot')])

def _flywheel():
    """Plan 01: the Flywheel's wheel turns about its hub, so its heavy rim is an octagon (eight bars at 0 and 45 degrees,
    every corner inside the block at any turn) with spokes at 0 and 45 degrees."""
    c = (8, 8.75, 8)
    els = []
    for rot in (None, ('z', 45, c)):
        els += [box((5.5, 13.75, 9.5), (10.5, 15.25, 12), 'iron', rot=rot), box((5.5, 2.25, 9.5), (10.5, 3.75, 12), 'iron', rot=rot),
                box((1.5, 6.25, 9.5), (3, 11.25, 12), 'iron', rot=rot), box((13, 6.25, 9.5), (14.5, 11.25, 12), 'iron', rot=rot),
                box((7.25, 3.75, 10), (8.75, 13.75, 11.5), 'dark', rot=rot), box((3, 8, 10), (13, 9.5, 11.5), 'dark', rot=rot)]
    return els + [box((6.5, 7.25, 9.4), (9.5, 10.25, 12.6), 'iron')]                         # the hub


part('flywheel', 'flywheel', 'Flywheel', tex('iron', 'dark', 'planks', 'log', 'log_top'), [
    box((1, 0, 4), (15, 2, 12), 'planks'),                                                  # the bed
    box((1, 2, 6.5), (3, 9.5, 9.5), 'log', up='log_top'),                                   # the bearing post
    box((0.5, 8, 7.25), (10, 9.5, 8.75), 'dark'),                                           # the shaft
    *moving('wheel', _flywheel()),                                                          # turns with the work
], [I('stonecutter'), I('iron_block')])

# The Stitching Frame's.
SPOOL = lambda x, y, z, wool: [box((x, y, z), (x + 3, y + 0.75, z + 3), 'planks'), box((x + 0.5, y + 0.75, z + 0.5), (x + 2.5, y + 3.25, z + 2.5), wool),
                               box((x, y + 3.25, z), (x + 3, y + 4, z + 3), 'planks')]
part('spool_rack', 'spool_rack', 'Spool Rack', tex('planks', 'log', 'iron', w1=V + 'white_wool', w2=V + 'red_wool', w3=V + 'light_blue_wool',
                                                    w4=V + 'yellow_wool'), [
    box((1, 0, 3), (15, 1, 13), 'planks'), box((1, 1, 11), (15, 15, 13), 'planks'),         # base and back board
    box((1, 7, 4), (15, 8, 11), 'planks'),                                                  # the shelf
    *SPOOL(2, 1, 5, 'w1'), *SPOOL(6.5, 1, 5, 'w2'), *SPOOL(11, 1, 5, 'w3'),
    *SPOOL(3.5, 8, 6, 'w4'), *SPOOL(9, 8, 6, 'w1'),
    box((7.75, 12, 6.5), (8.25, 15, 7), 'iron'), box((7.5, 14, 6), (8.5, 15, 11), 'iron'),   # a needle on its pin
], [G('wool'), I('string'), G('planks')], sound='WOOD', colour='WOOL', tool='axe')

part('loom', 'frame_loom', 'Frame Loom', tex('planks', 'log', 'log_top', 'iron', thread=V + 'white_wool', cloth=V + 'blue_wool'), [
    box((1, 0, 3), (15, 1.5, 13), 'planks'),
    box((1, 1.5, 9), (3, 15, 11), 'log', up='log_top'), box((13, 1.5, 9), (15, 15, 11), 'log', up='log_top'),  # uprights
    box((1, 13, 8.5), (15, 15, 11.5), 'planks'),                                            # the warp beam
    box((1, 3, 8.5), (15, 5, 11.5), 'planks'),                                              # the cloth beam
    box((3, 5, 9.5), (13, 7.5, 10.5), 'cloth'),                                             # woven cloth
    *[box((3.5 + i * 1.5, 7.5, 9.75), (4 + i * 1.5, 13, 10.25), 'thread') for i in range(7)],          # the warp threads
    *moving('beater', box((2.5, 9, 7.5), (13.5, 10, 9), 'planks')),                          # the beater, down with each stitch
    box((4, 3.5, 3), (12, 4.5, 6), 'planks'), box((6, 4.5, 3.5), (10, 5.25, 5.5), 'cloth'),  # the shuttle on the bench
], [I('loom'), I('string')], sound='WOOD', colour='WOOD', tool='axe')

# The Fitter's Bench's.
part('vise', 'bench_vise', 'Bench Vise', tex('iron', 'dark', 'face', 'log', 'log_top', 'brass'), [
    box((3, 0, 4), (13, 2, 12), 'dark'),                                                    # the base
    box((5, 2, 5), (11, 7, 11), 'iron'),                                                    # the body
    box((3, 7, 6), (7, 13, 10), 'iron', up='face'), box((9, 7, 6), (13, 13, 10), 'iron', up='face'),  # the jaws
    box((7, 7, 6.5), (9, 10, 9.5), 'dark'),
    box((2.5, 11, 6.5), (3, 13, 9.5), 'brass'), box((13, 11, 6.5), (13.5, 13, 9.5), 'brass'),  # jaw faces
    box((0, 9.5, 7.5), (3, 10.5, 8.5), 'iron'),                                             # the screw
    box((0, 6.5, 7.5), (1, 13.5, 8.5), 'iron'),                                             # the tommy bar
    box((0, 6, 7.25), (1.5, 6.75, 8.75), 'iron'), box((0, 13.25, 7.25), (1.5, 14, 8.75), 'iron'),
], [I('anvil'), I('iron_ingot')], sound='METAL')

# The Assembly Bench's (Assemblies step 3): a strain gauge bolted on, and in its room a parts rack, a test butt and
# a rune lamp.
part('strain_gauge', 'strain_gauge', 'Strain Gauge', tex('iron', 'dark', 'brass', 'paper', 'ink'), [
    box((4, 0, 5), (12, 2, 11), 'dark'),                                                    # the foot
    box((7, 2, 7), (9, 6, 9), 'iron'),                                                      # the post
    box((3.5, 6, 6.5), (12.5, 15, 9.5), 'brass'),                                           # the case
    box((4.5, 7, 6.25), (11.5, 14, 6.5), 'paper', faces=('north',)),                        # the dial face
    box((7.5, 10, 6), (8.5, 13.5, 6.25), 'ink', faces=('north', 'south', 'east', 'west')),  # the needle
    box((7, 9.5, 5.75), (9, 10.5, 6.25), 'dark'),
    box((4, 15, 7.25), (12, 15.75, 8.75), 'iron'),                                          # the spring housing
], [I('comparator'), I('iron_ingot')], sound='METAL')

part('parts_rack', 'parts_rack', 'Parts Rack', tex('planks', 'iron', 'dark', 'brass', 'log'), [
    box((1, 0, 12), (15, 16, 14), 'planks'),                                                # the board
    box((1, 0, 10), (15, 1.5, 14), 'log'),                                                  # the foot rail
    box((2.5, 13, 9), (3.5, 14, 12), 'iron'), box((7.5, 13, 9), (8.5, 14, 12), 'iron'),     # pegs
    box((12.5, 13, 9), (13.5, 14, 12), 'iron'), box((2.5, 6, 9), (3.5, 7, 12), 'iron'),
    box((12.5, 6, 9), (13.5, 7, 12), 'iron'),
    box((7.5, 6, 9), (8.5, 7, 12), 'iron'),                                                 # (parts hang on the pegs: PartsRackBlock)
    box((1, 15, 11), (15, 16, 12), 'brass'),                                                # the top rail
], [I('barrel'), I('iron_ingot')], sound='WOOD', colour='WOOD', tool='axe')

part('test_butt', 'test_butt', 'Test Butt', tex('sack', 'planks', 'dark', 'paper', 'ink'), [
    box((1, 0, 4), (15, 4, 12), 'sack'), box((2, 4, 4.5), (14, 8, 11.5), 'sack'),           # sandbags
    box((1.5, 8, 5), (14.5, 12, 11), 'sack'),
    box((3, 12, 5.5), (13, 15, 10.5), 'planks'),                                            # the board on top
    box((5, 8.5, 4.75), (11, 14.5, 5), 'paper', faces=('north',)),                          # the target sheet
    box((7, 10.5, 4.5), (9, 12.5, 4.75), 'ink', faces=('north',)),
], [I('target'), I('sand')], sound='WOOL', colour='WOOD', tool='axe')

part('rune_lamp', 'rune_lamp', 'Rune Lamp', tex('brass', 'dark', 'glass', 'rune'), [
    box((5, 0, 5), (11, 1, 11), 'dark'),                                                    # the base
    box((7.25, 1, 7.25), (8.75, 3, 8.75), 'brass'),
    box((5.5, 3, 5.5), (10.5, 10, 10.5), 'rune', shade=False),                              # the glowing rune plate
    box((5, 3, 5), (11, 10, 11), 'glass'),                                                  # the lantern glass
    box((4.75, 10, 4.75), (11.25, 11, 11.25), 'brass'),                                     # the cap
    box((7.5, 11, 7.5), (8.5, 13, 8.5), 'brass'),
], [I('sea_lantern'), I('amethyst_shard')], sound='GLASS', colour='COLOR_CYAN', light=13)

# The Soul Font's.
def flame(cx, cz, y, h=4.0, w=2.5):
    """A whole soul flame on two crossed planes over a wick, the animated texture shown in full (uv 0-16), not sliced."""
    els = []
    for frm, to, faces in (((cx - w / 2, y, cz), (cx + w / 2, y + h, cz), ('north', 'south')),
                           ((cx, y, cz - w / 2), (cx, y + h, cz + w / 2), ('east', 'west'))):
        el = box(frm, to, 'soul', faces=faces, shade=False)
        for f in el['faces'].values():
            f['uv'] = [0, 0, 16, 16]
        els.append(el)
    return els


DRIP = [3, 4, 4, 7]  # a strip of the pool's ring on candle_top: drips are the melt, a shade under the body


def pin(el, face, uv):
    """Pin a uv on one face (or every face when face is None)."""
    for f, v in el['faces'].items():
        if face is None or f == face:
            v['uv'] = list(uv)
    return el


def candle(x0, z0, w, h, drips=()):
    """A pillar candle (Jams 2026-11-09: no red cap): cream body, a melted lip round its top, a pooled top with the wick
    standing in it, a soul flame over the wick, and cream drips down its sides."""
    x1, z1, top = x0 + w, z0 + w, 1.5 + h
    cx, cz = (x0 + x1) / 2, (z0 + z1) / 2
    els = [box((x0, 1.5, z0), (x1, top - 0.5, z1), 'candle', faces=('north', 'south', 'east', 'west')),
           pin(box((x0 - 0.25, top - 0.75, z0 - 0.25), (x1 + 0.25, top, z1 + 0.25), 'candle', up='melt'), 'up', [0, 0, 16, 16]),  # the melted lip
           box((cx - 0.25, top, cz - 0.25), (cx + 0.25, top + 1, cz + 0.25), 'dark')]                   # the wick
    for side, at, length in drips:
        if side == 'north':
            els.append(pin(box((at, top - 0.75 - length, z0 - 0.5), (at + 0.75, top - 0.75, z0), 'melt', faces=('north', 'east', 'west', 'down')), None, DRIP))
        elif side == 'west':
            els.append(pin(box((x0 - 0.5, top - 0.75 - length, at), (x0, top - 0.75, at + 0.75), 'melt', faces=('west', 'north', 'south', 'down')), None, DRIP))
    return els + flame(cx, cz, top + 0.5, h=3.5, w=2.25)


# The Soul Font's.
part('candles', 'font_candles', 'Font Candles', tex('dark', 'candle', 'trim', melt=W + 'candle_top', soul=V + 'soul_fire_0'), [
    *disc_y(0, 1.5, 8, 8, 6.5, 'dark'), box((2, 1.5, 2), (14, 2, 14), 'trim', faces=('up',)),
    *candle(3, 3, 3, 8.5, drips=(('west', 4, 3), ('north', 4.5, 1.5))),
    *candle(9.5, 3.5, 3, 6, drips=(('north', 10.25, 2),)),
    *candle(5.5, 9.5, 3, 11, drips=(('north', 7, 4), ('west', 10.5, 2))),
    *candle(10.5, 9.5, 2, 3.5),
], [G('candles'), I('soul_sand')], sound='CANDLE', colour='STONE', light=12)
part('soul_lantern', 'font_lantern', 'Font Lantern', tex('iron', 'glass', soul=V + 'soul_fire_0'), LANTERN('soul'),
     [I('soul_lantern'), I('iron_nugget')], light=10)

# The Jeweller's Bench's.
part('loupe', 'loupe_stand', 'Loupe Stand', tex('brass', 'iron', 'dark', lens=W + 'glass'), [
    *disc_y(0, 1.5, 8, 10, 4, 'dark'),
    box((7.5, 1.5, 9.5), (8.5, 11, 10.5), 'brass'), box((7.25, 11, 9.25), (8.75, 12.5, 10.75), 'iron'),  # the stalk, a joint
    box((7.5, 11.25, 3.75), (8.5, 12.25, 9.25), 'brass'),                                   # the arm, out to the loupe
    box((7.5, 10.5, 3), (8.5, 11.25, 4), 'brass'),
    *ring_z(8, 7, 3.5, 3, 4, 'brass'),                                                      # the loupe's rim, hung from it
    box((5.5, 4.5, 3.25), (10.5, 9.5, 3.75), 'lens'),
], [I('tinted_glass'), I('gold_ingot')], sound='MOD:BRASSWARE', colour='COLOR_YELLOW')
part('cleaving_block', 'cleaving_block', 'Cleaving Block', tex('marble', 'iron', 'planks', 'log', 'dark', amethyst=V + 'amethyst_block', chip=V + 'budding_amethyst'), [
    box((2, 0, 2), (14, 7, 14), 'marble'),                                                  # the block
    box((1.5, 7, 1.5), (14.5, 8, 14.5), 'marble'),
    # an iron stake clamps the crystal (photo booth 2026-12-07: the flat lilac lumps read as plastic)
    box((4.5, 8, 4), (11.5, 8.75, 9.5), 'iron'), box((4.5, 8.75, 4), (5.25, 10, 9.5), 'dark'),
    box((6, 8.75, 5), (9, 11, 8), 'chip'), box((9, 8.75, 6), (10.5, 10, 8.5), 'amethyst'),   # a split crystal
    box((7.25, 11, 6), (8.25, 14, 7), 'iron'), box((7, 13.5, 5.75), (8.5, 15, 7.25), 'log'),  # the cleaver standing in it
    box((2, 8, 10.5), (9, 9.5, 12), 'log'), box((9, 8, 9.5), (12.5, 11, 13), 'planks'),      # the mallet lying by
], [I('stonecutter'), I('calcite')], sound='STONE', colour='QUARTZ')
part('iron_lap', 'iron_lap', 'Iron Lap', tex('planks', 'iron', 'face', 'brass', 'dark', 'log'), [
    box((2, 0, 2), (14, 5, 14), 'planks'), box((2.5, 5, 2.5), (13.5, 6, 13.5), 'dark'),      # the case
    *moving('disc',                                                                         # spins while a facet is held to it
            disc_y(6, 7.5, 8, 8, 6.5, 'iron'), box((3.5, 7.49, 3.5), (12.5, 7.51, 12.5), 'face', faces=('up',)),
            box((7, 7.5, 7), (9, 8.5, 9), 'brass')),                                        # the spindle nut
    box((14, 2, 7), (15.5, 3, 9), 'iron'), box((15, 3, 7.5), (16, 7, 8.5), 'iron'),          # the crank
    box((14.5, 6, 7), (16, 7.5, 9), 'log'),
], [I('iron_block'), I('flint')])
part('felt_buff', 'felt_buff', 'Felt Buff', tex('planks', 'iron', 'brass', 'dark', 'log', felt=V + 'white_wool', rouge=V + 'red_terracotta'), [
    box((2, 0, 2), (14, 5, 14), 'planks'), box((2.5, 5, 2.5), (13.5, 6, 13.5), 'dark'),
    *moving('disc',                                                                         # spins while a facet is held to it
            disc_y(6, 7.25, 8, 8, 6, 'iron'),
            # the felt pad (photo booth 2026-12-07: its three tops shared a plane and showed seams): domed, so the
            # centre square stands a quarter higher than the octagon's arms and no two tops meet in one plane
            *disc_y(7.25, 8.75, 8, 8, 5.5, 'felt')[:2], box((3.5, 7.3, 3.5), (12.5, 9, 12.5), 'felt'),
            box((7, 9, 7), (9, 9.75, 9), 'brass')),
    # a cake of rouge on a bracket outside the case (it sat inside the wheel's sweep and clipped through the felt)
    box((14, 3, 10.5), (16, 4, 14.5), 'brass'), box((14.25, 4, 11), (15.75, 5, 14), 'rouge'),
], [G('wool'), I('iron_ingot')], sound='WOOL', colour='WOOL', tool='axe')
part('angle_plate', 'angle_plate', 'Angle Plate', tex('brass', 'dark', 'iron', 'ink'), [
    box((2, 0, 4), (14, 2, 12), 'dark'),
    box((2, 2, 7), (14, 5, 9), 'brass'), box((3.5, 5, 7), (12.5, 7, 9), 'brass'),            # the half-round dial
    box((5.5, 7, 7), (10.5, 8, 9), 'brass'),
    *[box((2.5 + i * 2.2, 4.9, 6.9), (3 + i * 2.2, 5.1, 7.1), 'ink') for i in range(6)],               # its ticks
    box((7.5, 2, 6), (8.5, 13, 7), 'iron', rot=('z', -22.5, (8, 2.5, 6.5))),                # the arm
    box((7, 1.5, 5.5), (9, 3.5, 7.5), 'iron'),                                              # the hinge
], [I('daylight_detector'), I('gold_ingot')], colour='COLOR_YELLOW')

# The Wire Bench's.
part('draw_plate', 'draw_plate', 'Draw Plate', tex('iron', 'face', 'dark', 'log', 'log_top', 'copper', 'ink'), [
    box((1, 0, 4), (4, 4, 12), 'log', up='log_top'), box((12, 0, 4), (15, 4, 12), 'log', up='log_top'),
    box((1, 4, 6.5), (15, 15, 9.5), 'iron', north='face', south='face'),                    # the plate
    *[box((2.5 + i * 2.2, 11.5 - s, 6.4), (2.5 + i * 2.2 + s, 11.5, 6.5), 'ink')             # its holes, finer each one
      for i, s in enumerate((1.5, 1.25, 1, 0.75, 0.5, 0.5))],
    *[box((2.5 + i * 2.2, 7.5 - s, 6.4), (2.5 + i * 2.2 + s, 7.5, 6.5), 'ink') for i, s in enumerate((1.25, 1, 0.75, 0.5, 0.5, 0.25))],
    # the same holes where they come out the back (photo booth 2026-12-07: they showed from the front only)
    *[box((2.5 + i * 2.2, 11.5 - s, 9.5), (2.5 + i * 2.2 + s, 11.5, 9.6), 'ink') for i, s in enumerate((1.5, 1.25, 1, 0.75, 0.5, 0.5))],
    *[box((2.5 + i * 2.2, 7.5 - s, 9.5), (2.5 + i * 2.2 + s, 7.5, 9.6), 'ink') for i, s in enumerate((1.25, 1, 0.75, 0.5, 0.5, 0.25))],
    *moving('wire', box((3.25, 10.25, 1), (3.75, 10.75, 7.5), 'copper')),                    # wire coming through, tugged with each draw
    box((1, 15, 6), (15, 16, 10), 'dark'),
], [I('lightning_rod'), I('iron_ingot')], sound='MOD:BRASSWARE')
part('annealing_furnace', 'annealing_furnace', 'Annealing Furnace', tex('iron', 'dark', 'embers', 'coal', bricks='relicforge:block/kiln/brick', top='relicforge:block/kiln/brick_top'), [
    box((1, 0, 2), (15, 10, 15), 'bricks'), box((0.5, 10, 1.5), (15.5, 11.5, 15.5), 'top'),  # the body and its slab
    box((5, 2, 1.9), (11, 7, 2), 'embers', faces=('north',), shade=False),                  # the glowing mouth
    box((4, 1, 1.5), (12, 2, 2), 'dark'), box((4, 7, 1.5), (12, 8, 2), 'dark'),
    box((4, 2, 1.5), (5, 7, 2), 'dark'), box((11, 2, 1.5), (12, 7, 2), 'dark'),
    box((11.5, 1.5, 0), (12.5, 7.5, 1.5), 'iron'),                                          # the door, swung open
    box((7, 11.5, 9), (11, 16, 13), 'bricks'), box((6.5, 15, 8.5), (11.5, 16, 13.5), 'dark'),  # the flue
    box((2.5, 11.5, 3), (6, 12.5, 7), 'coal'),                                              # a coil of wire warming
], [I('blast_furnace'), I('bricks')], sound='STONE', colour='COLOR_RED', light=9)
part('tallow_pot', 'tallow_pot', 'Tallow Pot', tex('iron', 'dark', 'wax', 'flame', 'candle', 'brass'), [
    box((4, 0, 4), (5, 4, 5), 'iron'), box((11, 0, 4), (12, 4, 5), 'iron'), box((7.5, 0, 11), (8.5, 4, 12), 'iron'),
    box((3, 4, 3), (13, 4.75, 13), 'iron'),                                                 # the trivet
    box((6.5, 0, 6.5), (9.5, 2.5, 9.5), 'candle', up='wax'),                                # the warming candle
    box((7.5, 2.5, 7.5), (8.5, 3.75, 8.5), 'flame', shade=False),
    *tub((3.5, 4.75, 3.5), (12.5, 11, 12.5), 'dark'),                                       # the pot
    *rim(3, 3, 13, 13, 10, 11.25, 'iron'),
    box((4.5, 5.75, 4.5), (11.5, 9.5, 11.5), 'wax', faces=('up',)),                                 # the tallow
    box((6, 9.5, 10), (7, 15, 11), 'brass', rot=('x', 22.5, (6.5, 9.5, 10.5))),             # a dipping stick
    box((2, 8, 7), (3, 10, 9), 'iron'), box((13, 8, 7), (14, 10, 9), 'iron'),            # handles
], [I('cauldron'), I('honeycomb')], colour='COLOR_BLACK')
part('ratchet', 'wire_ratchet', 'Wire Ratchet', tex('iron', 'dark', 'copper', 'planks', 'log', 'log_top', 'brass'), [
    box((1, 0, 3), (15, 2, 13), 'planks'),
    box((1, 2, 6), (3, 11, 10), 'log', up='log_top'), box((13, 2, 6), (15, 11, 10), 'log', up='log_top'),
    # Plan 01: drum, axle, ratchet wheel and crank click round a tooth with each draw; the pawl stays.
    *moving('drum',
            box((3, 6, 5.5), (11, 11, 10.5), 'copper'), box((3, 5.5, 6), (11, 11.5, 10), 'copper'),  # the drum, wound with wire
            box((0.5, 8, 7.5), (16, 9, 8.5), 'iron'),                                       # the axle
            disc_x(11, 12.5, 8.5, 8, 4, 'iron'),                                            # the ratchet wheel
            [box((11, 8 + dy, 7.5 + dz), (12.5, 9 + dy, 8.5 + dz), 'iron') for dy, dz in ((4, 0), (-4, 0), (0, 4), (0, -4))],
            box((15.5, 8, 7.5), (16, 13, 8.5), 'iron'), box((14.75, 12, 7.25), (16, 14.5, 8.75), 'log')),  # the crank
    box((12.4, 9.5, 8.75), (13, 13.25, 9.75), 'brass'),                                      # the pawl, on the post's top, its
    box((11.2, 12.55, 8.6), (13.1, 13.3, 9.9), 'brass'),                                     # nose resting on the wheel's rim
], [I('tripwire_hook'), I('copper_ingot'), I('iron_ingot')], sound='MOD:BRASSWARE', colour='WOOD', tool='axe')

# The Inlay Bench's.
part('bookshelf', 'rune_shelf', 'Rune Shelf', tex('planks', 'book_r', 'book_g', 'book_b', 'rune', 'pages', 'brass'), [
    box((1, 0, 3), (15, 1, 13), 'planks'), box((1, 15, 3), (15, 16, 13), 'planks'),         # the case
    box((1, 1, 3), (2, 15, 13), 'planks'), box((14, 1, 3), (15, 15, 13), 'planks'),
    box((2, 1, 12), (14, 15, 13), 'planks'), box((2, 7.5, 3), (14, 8.5, 12), 'planks'),
    box((2, 1, 5), (4, 7, 12), 'book_r', up='pages'), box((4, 1, 5), (5.5, 6, 12), 'book_g', up='pages'),
    box((5.5, 1, 5), (7.5, 7.25, 12), 'book_b', up='pages'), box((7.5, 1, 5.5), (9, 5.5, 12), 'book_r', up='pages'),
    box((9.25, 1, 5), (13.5, 6.5, 12), 'rune', rot=('z', 22.5, (13.5, 1, 8))),              # a rune plate leant over
    box((2, 8.5, 5), (3.5, 14, 12), 'book_g', up='pages'), box((3.5, 8.5, 5), (6, 14.5, 12), 'book_b', up='pages'),
    box((6, 8.5, 5.5), (7.5, 13, 12), 'book_r', up='pages'), box((7.5, 8.5, 5), (9.5, 14.25, 12), 'book_g', up='pages'),
    box((10, 8.5, 5), (14, 10, 11), 'book_b', up='book_b'), box((10.5, 10, 5.5), (13.5, 11.25, 10.5), 'book_r', up='book_r'),
], [I('bookshelf'), I('lapis_lazuli')], sound='WOOD', colour='WOOD', tool='axe')
part('rune_book', 'rune_book_stand', 'Rune Book Stand', tex('planks', 'log', 'log_top', 'pages', 'paper', 'leather', 'brass', 'book_r'), [
    box((3, 0, 3), (13, 1.5, 13), 'planks'), box((6, 1.5, 6), (10, 11, 10), 'log', up='log_top'),  # foot and post
    box((2, 11, 3), (14, 12, 13), 'planks', rot=('x', -22.5, (8, 11.5, 8))),                 # the slanted rest
    box((2.5, 12, 3.5), (13.5, 12.5, 12.5), 'book_r', rot=('x', -22.5, (8, 11.5, 8))),       # the open book
    box((3, 12.5, 4), (7.9, 13.25, 12), 'paper', rot=('x', -22.5, (8, 11.5, 8))),
    box((8.1, 12.5, 4), (13, 13.25, 12), 'paper', rot=('x', -22.5, (8, 11.5, 8))),
    box((7.75, 9, 4.5), (8.25, 12.5, 5), 'book_r'),                                         # the ribbon
    box((2, 9.25, 2.5), (14, 10.5, 3.5), 'brass'),                                          # the book ledge
], [I('lectern'), I('writable_book')], sound='WOOD', colour='WOOD', tool='axe')
part('copper_tray', 'copper_tray', 'Copper Tray', tex('copper', 'brass', 'iron', 'planks'), [
    box((1, 0, 3), (15, 1, 13), 'copper'),
    box((1, 1, 3), (15, 2, 4), 'copper'), box((1, 1, 12), (15, 2, 13), 'copper'),           # the raised rim
    box((1, 1, 4), (2, 2, 12), 'copper'), box((14, 1, 4), (15, 2, 12), 'copper'),
    *disc_y(1, 2, 5.5, 8, 2.5, 'brass'), box((4.5, 1, 7), (6.5, 2.25, 9), 'copper'),         # a coil of inlay wire
    box((9, 1, 5.5), (13, 1.75, 6.5), 'iron'), box((9, 1, 9.5), (12, 1.75, 10.5), 'iron'),   # gravers
    box((12, 1, 9.25), (13.5, 2.25, 10.75), 'planks'),
], [I('cut_copper'), I('copper_ingot')], colour='COLOR_ORANGE')
part('amethyst', 'amethyst_focus', 'Amethyst Focus', tex('brass', 'dark', 'amethyst', 'chip'), [
    *disc_y(0, 2, 8, 8, 4.5, 'dark'), box((4, 2, 4), (12, 3, 12), 'brass'),                 # the cradle
    box((4, 3, 7.5), (5, 7, 8.5), 'brass'), box((11, 3, 7.5), (12, 7, 8.5), 'brass'),        # its prongs
    box((7.5, 3, 4), (8.5, 7, 5), 'brass'), box((7.5, 3, 11), (8.5, 7, 12), 'brass'),
    box((6, 3, 6), (10, 12, 10), 'chip'), box((6.75, 12, 6.75), (9.25, 14.5, 9.25), 'amethyst'),  # the crystal
    box((9, 3, 9), (11.5, 9, 11.5), 'amethyst', rot=('z', -22.5, (10, 3, 10))),
    box((4.5, 3, 5), (7, 8, 7.5), 'amethyst', rot=('x', -22.5, (6, 3, 6))),
], [I('amethyst_cluster'), I('gold_nugget')], sound='AMETHYST', colour='COLOR_PURPLE', light=5)


BELLOWS_PLEATS = (4.5, 6.875, 9.25, 11.625, 14)  # matches core.living.LivingSpecs

# rf775 (W7 A): the kiln's own bellows, set against its wall (the old Bellows Furnace is the Reheating Forge now).
part('bellows', 'kiln_bellows', 'Kiln Bellows', tex('planks', 'leather', 'iron', 'brass', 'dark'), [
    box((2, 0, 2), (14, 2, 14), 'planks'),                                                  # the board it rests on
    box((3, 2, 4), (13, 3, 15), 'planks'),                                                  # the bottom cheek
    *moving('board', box((3, 7, 4), (13, 8, 15), 'planks'),                                 # the top cheek, hinged at the nozzle
            box((7, 8, 13), (9, 9, 16), 'brass'), box((6, 9, 15), (10, 10.5, 16), 'planks')),  # its handle
    # The hide between them in four pleats (core.living.LivingSpecs.BELLOWS_PLEATS), each squashing to meet the board.
    *[moving(f'bag{i}', box((3.5 + (i % 2) * 0.25, 3, z0), (12.5 - (i % 2) * 0.25, 7, z1), 'leather'))[0]
      for i, (z0, z1) in enumerate(zip(BELLOWS_PLEATS, BELLOWS_PLEATS[1:]))],
    box((6, 3, 0), (10, 6, 4), 'iron'), box((6.5, 3.5, -0.5), (9.5, 5.5, 0), 'dark'),       # the nozzle into the wall
], [I('leather'), G('planks'), I('iron_ingot')], sound='WOOD', colour='WOOD', tool='axe')

# ---- the body blocks, the hammer rack and the chimney (models only; their blocks already exist) --------------
BODIES = {
    # The anvil bed: a heavy dark block with a face plate, the hardy line along its top.
    'anvil_bed': (tex('dark', 'iron', 'face', 'brass', 'trim'), [
        box((0, 0, 1), (16, 1.5, 15), 'dark'), box((0.5, 1.5, 2), (15.5, 7, 14), 'dark'),
        box((0, 7, 1.5), (16, 8, 14.5), 'trim'),
        *moving('head', box((0, 8, 2), (16, 10.5, 14), 'iron', up='face')),                  # the face, down under a blow
        box((2, 2.5, 1.9), (3, 3.5, 2), 'brass', faces=('north',)), box((13, 2.5, 1.9), (14, 3.5, 2), 'brass', faces=('north',)),
        box((2, 2.5, 14), (3, 3.5, 14.1), 'brass', faces=('south',)), box((13, 2.5, 14), (14, 3.5, 14.1), 'brass', faces=('south',)),
    ]),
    # The axle frame: a sill with two bearing blocks and the shaft running through.
    'axle_frame': (tex('log', 'log_top', 'planks', 'iron', 'dark', 'brass'), [
        box((0, 0, 3), (16, 2, 13), 'log'),
        box((2, 2, 5.5), (5, 9, 10.5), 'planks'), box((11, 2, 5.5), (14, 9, 10.5), 'planks'),
        box((1.5, 9, 5), (5.5, 10.5, 11), 'iron'), box((10.5, 9, 5), (14.5, 10.5, 11), 'iron'),  # bearing caps
        box((0, 8.25, 7), (16, 10, 9), 'dark'),                                                  # the shaft
        box((7, 7.75, 6.5), (9, 10.5, 9.5), 'brass'),                                            # a collar
    ]),
    # The planishing floor and the font rim (Font Dais): tools/gen_station_floors.py (joined floors the core stands on).
    # The beam span: a post on a cross foot carrying a run of beam, with hooks under it.
    'beam_span': (tex('log', 'log_top', 'planks', 'iron', 'brass', 'dark'), [
        box((3, 0, 7), (13, 1.5, 9), 'dark'), box((7, 0, 3), (9, 1.5, 13), 'dark'),
        box((6.5, 1.5, 6.5), (9.5, 12, 9.5), 'log', up='log_top'),
        box((0, 12, 6), (16, 14.5, 10), 'planks'), box((0, 14.5, 6.5), (16, 15, 9.5), 'iron'),
        box((5, 10, 6.5), (6.5, 12, 9.5), 'planks', rot=('z', 45, (6.5, 12, 8))),                # knee braces
        box((9.5, 10, 6.5), (11, 12, 9.5), 'planks', rot=('z', -45, (9.5, 12, 8))),
        box((2, 10, 7.5), (3, 12, 8.5), 'brass'), box((13, 10, 7.5), (14, 12, 8.5), 'brass'),     # hooks
        box((2, 10, 8.5), (3, 11, 9.5), 'brass'), box((13, 10, 8.5), (14, 11, 9.5), 'brass'),
    ]),
    # The lathe bed: two iron ways on a timber trestle.
    'lathe_bed': (tex('log', 'log_top', 'planks', 'iron', 'face', 'dark'), [
        box((6, 0, 4), (10, 1.5, 12), 'dark'), box((6.5, 1.5, 5), (9.5, 7, 11), 'log', up='log_top'),
        box((0, 7, 3.5), (16, 8, 12.5), 'planks'),
        box((0, 8, 4), (16, 10, 6.5), 'iron', up='face'), box((0, 8, 9.5), (16, 10, 12), 'iron', up='face'),  # the ways
        box((0, 8, 7), (16, 8.75, 9), 'dark'),                                                   # the lead screw
        box((7, 10, 4), (9, 10.5, 12), 'iron'),
    ]),
    # The frame rail: a rail and upright of the stitching frame, with a stretched hide between.
    'frame_rail': (tex('log', 'log_top', 'planks', 'leather', 'iron', 'brass', thread=V + 'white_wool'), [
        box((0, 0, 5.5), (16, 2, 10.5), 'planks'),
        box((6.5, 2, 6.5), (9.5, 15, 9.5), 'log', up='log_top'),
        box((0, 13, 6.5), (16, 15, 9.5), 'planks'), box((0, 15, 7), (16, 15.5, 9), 'iron'),
        box((0, 3, 7.5), (6.5, 12.5, 8.5), 'leather'), box((9.5, 3, 7.5), (16, 12.5, 8.5), 'leather'),  # the hide
        *[box((1 + i * 2.5, 12.5, 7.75), (1.5 + i * 2.5, 13, 8.25), 'thread') for i in range(2)],
        *[box((10.5 + i * 2.5, 12.5, 7.75), (11 + i * 2.5, 13, 8.25), 'thread') for i in range(2)],
        box((7, 7, 5.5), (9, 9, 6.5), 'brass'),                                                  # a clamp
    ]),
    # The bench section: a thick top with a front apron and a drawer, on a pedestal.
    'bench_section': (tex('planks', 'log', 'log_top', 'iron', 'brass', 'dark'), [
        box((0, 9, 1), (16, 11, 15), 'planks'),
        box((0, 7, 1.5), (16, 9, 3), 'log'),                                                     # the apron
        box((5, 7.25, 1.25), (11, 8.75, 1.5), 'dark'), box((7.25, 7.75, 0.75), (8.75, 8.25, 1.25), 'brass'),  # a drawer pull
        box((6, 0, 6), (10, 7, 10), 'log', up='log_top'), box((4, 0, 4), (12, 1.5, 12), 'dark'),
        box((0, 3, 7), (16, 4, 9), 'planks'),                                                    # the stretcher
        box((1, 11, 12), (4, 12, 14), 'iron'), box((12, 11, 2.5), (14.5, 11.5, 4), 'brass'),      # a few tools on top
    ]),
    # The lapidary board: a stone-topped table section, a dop block and stick standing in it.
    'lapidary_board': (tex('marble', 'log', 'log_top', 'planks', 'iron', 'brass', 'dark'), [
        box((0, 9, 3), (16, 11, 13), 'planks'), box((0, 11, 3.5), (16, 11.5, 12.5), 'marble'),
        box((0, 11, 3), (16, 12, 3.5), 'brass'),                                                 # the lip
        box((6, 0, 6), (10, 9, 10), 'log', up='log_top'), box((4, 0, 4), (12, 1.5, 12), 'dark'),
        box((2, 3, 7), (14, 4, 9), 'planks'),
        box((11, 11.5, 5), (13, 13, 7), 'planks'), box((11.6, 13, 5.6), (12.4, 15, 6.4), 'iron'),  # dop block and stick
        box((3, 11.5, 8), (6, 12, 11), 'dark'),                                                  # a grit tray
    ]),
    # The draw run: a long low bench with an iron rail the wire runs along.
    'draw_run': (tex('planks', 'log', 'log_top', 'iron', 'copper', 'dark'), [
        box((0, 7, 4), (16, 9, 12), 'planks'),
        box((0, 9, 4.5), (16, 9.75, 5.5), 'iron'), box((0, 9, 10.5), (16, 9.75, 11.5), 'iron'),  # the rails
        box((6.5, 0, 5), (9.5, 7, 11), 'log', up='log_top'), box((5, 0, 4), (11, 1.5, 12), 'dark'),
        box((7, 9, 7), (9, 11, 9), 'iron'), box((7.25, 10, 6.5), (8.75, 11.5, 9.5), 'dark'),     # the guide roller
        box((0, 10.25, 7.75), (16, 10.75, 8.25), 'copper'),                                      # the wire
    ]),
    # The inlay desk: a leather-topped desk section with a brass edge and a back rail holding ink.
    'inlay_desk': (tex('planks', 'log', 'log_top', 'leather', 'brass', 'ink', 'glass'), [
        box((0, 8, 2), (16, 10, 14), 'planks'),
        box((0.5, 10, 3), (15.5, 10.5, 11), 'leather'), box((0, 10, 2), (16, 10.75, 2.75), 'brass'),
        box((0, 10, 11.5), (16, 12, 14), 'planks'),                                              # the back rail
        box((3, 12, 12), (5, 13.5, 13.5), 'glass'), box((3.25, 12, 12.25), (4.75, 12.75, 13.25), 'ink'),  # an inkwell
        box((6, 0, 6), (10, 8, 10), 'log', up='log_top'), box((4, 0, 4), (12, 1.5, 12), 'planks'),
    ]),
    # The hammer rack: a wall board with a cross-peen, a ball-peen and a sledge.
    'hammer_rack': (tex('planks', 'log', 'iron', 'face', 'dark', 'brass'), [
        box((1, 0, 13), (15, 14, 16), 'planks'), box((1, 2, 12), (15, 3, 13), 'log'),            # board and peg rail
        box((1, 10, 11), (15, 11.5, 13), 'log'),
        box((3, 3, 10.5), (4, 10, 11.5), 'log'), box((2, 10, 9.5), (5, 12, 12.5), 'iron', up='face'),   # cross-peen
        box((7.5, 3, 10.5), (8.5, 10, 11.5), 'log'), box((6, 10, 9.75), (10, 12.5, 12.25), 'iron'),     # ball-peen
        box((7, 12.5, 10.25), (9, 13.25, 11.75), 'face'),
        box((11.5, 1.5, 10.5), (12.5, 10, 11.5), 'log'), box((10, 10, 9), (14, 13, 13), 'dark', up='face'),  # sledge
        box((2, 4, 12.5), (3, 5, 13), 'brass'), box((13, 4, 12.5), (14, 5, 13), 'brass'),
    ]),
    # The chimney: tools/gen_kiln_look.py (the kiln family) since the workshop look pass.
}


# ---- writing --------------------------------------------------------------------------------------------------
def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=1)
        f.write('\n')


def model(textures, elements):
    t = dict(textures)
    t['particle'] = next(iter(textures.values()))
    import copy
    els = [{k: v for k, v in copy.deepcopy(el).items() if not k.startswith('_')} for el in elements]
    return zfight.tidy(fit_uvs({'parent': 'block/block', 'render_type': 'minecraft:cutout', 'textures': t, 'elements': els}))


def facing_states(name):
    variants = {}
    for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        v = {'model': f'relicforge:block/{name}'}
        if y:
            v['y'] = y
        variants[f'facing={facing}'] = v
    return {'variants': variants}


def shape(elements):
    """Collision boxes: each unrotated element's box clipped to the block, small ones dropped, rounded to halves."""
    out = []
    for el in elements:
        f, t = el['from'], el['to']
        if 'rotation' in el or any(t[i] - f[i] < 0.75 for i in range(3)):
            continue
        b = [max(0.0, min(16.0, round(v * 2) / 2)) for v in f + t]
        if b[3] > b[0] and b[4] > b[1] and b[5] > b[2] and b not in out:
            out.append(b)
    return out


def num(v):
    return str(int(v)) if v == int(v) else str(v)


# Plan 01: parts that throw something off on their own with nothing that moves (the Drip Cooler's drop), so they get a
# block entity like the moving ones (core.living.LivingSpecs).
LIVING_STILL = {'drip_cooler'}


def java():
    lines = []
    for pid, p in PARTS.items():
        boxes = ', '.join('{' + ', '.join(num(v) for v in b) + '}' for b in shape(p['elements']))
        living = 'true' if living_split(p['elements'])[1] or p['block'] in LIVING_STILL else 'false'
        sound = f'ModSoundTypes.{p["sound"][4:]}' if p['sound'].startswith('MOD:') else f'SoundType.{p["sound"]}'
        lines.append(f'        part("{pid}", "{p["block"]}", {sound}, MapColor.{p["colour"]}, {p["light"]}, {living}, new double[][]{{{boxes}}});')
    src = f'''package com.jams.relicforge.registry;

import com.jams.relicforge.block.forge.StationPartBlock;
import com.jams.relicforge.block.living.LivingPartBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * rf765: every station part's own block (written by tools/gen_station_parts.py; edit the generator, not this file).
 * A part block counts as its part at any station that takes that part ({{@link com.jams.relicforge.workshop.Stations}}).
 */
public final class StationPartBlocks {{
    private StationPartBlocks() {{}}

    /** Part id to its block, in the generator's order. */
    public static final Map<String, RegistryObject<StationPartBlock>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, RegistryObject<BlockItem>> ITEMS = new LinkedHashMap<>();

    static void blocks() {{
{chr(10).join(lines)}
    }}

    static void items() {{
        BLOCKS.forEach((part, block) -> ITEMS.put(part, ModItems.ITEMS.register(block.getId().getPath(),
                () -> new BlockItem(block.get(), new Item.Properties()))));
    }}

    /** living: a part that moves (plan 01), drawn by its block entity's renderer (block.living.LivingPartBlock). */
    private static void part(String part, String id, SoundType sound, MapColor colour, int light, boolean living, double[][] shape) {{
        BLOCKS.put(part, ModBlocks.BLOCKS.register(id, () -> {{
            BlockBehaviour.Properties props = BlockBehaviour.Properties.of().mapColor(colour)
                    .strength(1.5f, 4.0f).sound(sound).noOcclusion().lightLevel(s -> light);
            // Assemblies step 3: the Parts Rack holds what hangs on it.
            if ("parts_rack".equals(part)) return new com.jams.relicforge.block.forge.PartsRackBlock(props, shape, part);
            return living ? new LivingPartBlock(props, shape, part) : new StationPartBlock(props, shape, part);
        }}));
    }}
}}
'''
    with open('src/main/java/com/jams/relicforge/registry/StationPartBlocks.java', 'w') as f:
        f.write(src)


def tags():
    for tool in ('axe', 'pickaxe'):
        p = f'{ROOT}/data/minecraft/tags/blocks/mineable/{tool}.json'
        with open(p) as f:
            d = json.load(f)
        mine = [f'relicforge:{pp["block"]}' for pp in PARTS.values() if pp['tool'] == tool]
        others = [f'relicforge:{pp["block"]}' for pp in PARTS.values() if pp['tool'] != tool]
        vals = [v for v in d['values'] if v not in others]
        vals += [m for m in mine if m not in vals]
        d['values'] = vals
        with open(p, 'w') as f:
            json.dump(d, f, indent=2)
            f.write('\n')


def lang():
    p = f'{A}/lang/en_us.json'
    with open(p) as f:
        text = f.read()
    d = json.loads(text)
    for pp in PARTS.values():
        d[f'block.relicforge.{pp["block"]}'] = pp['name']
    with open(p, 'w') as f:
        json.dump(d, f, indent=2, ensure_ascii=False)
        f.write('\n')


def candle_top():
    """workshop/candle_top.png: a candle's pooled top. Painted by tools/kiln_textures.py since plan 09."""
    import kiln_textures
    kiln_textures.write_workshop({'candle_top'})


def main():
    candle_top()
    for pid, p in PARTS.items():
        b = p['block']
        living = write_living(b, p['textures'], p['elements'], f'{A}/models/block')
        write(f'{A}/blockstates/{b}.json', facing_states(b))
        write(f'{A}/models/item/{b}.json', {'parent': f'relicforge:block/{b}' + ('__whole' if living else '')})
        write(f'{D}/loot_tables/blocks/{b}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{
            'type': 'minecraft:item', 'name': f'relicforge:{b}'}]}]})
        write(f'{D}/recipes/{b}.json', {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'ingredients': p['recipe'],
                                        'result': {'item': f'relicforge:{b}'}})
    for name, (textures, elements) in BODIES.items():
        if write_living(name, textures, elements, f'{A}/models/block'):
            write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}__whole'})
    # The Casting Forge (relic_forge) is drawn by tools/gen_kiln_look.py since the workshop look pass.
    java()
    tags()
    lang()
    import qa_booth_fixes                 # photo booth 2026-12-07: glass faces show the whole pane, not a sliver
    qa_booth_fixes.glass_full_uv()


if __name__ == '__main__':
    main()
