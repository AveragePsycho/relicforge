#!/usr/bin/env python3
"""The variety pass over every wing's room kit (rf797): sixteen more rooms for each of the eight suites, in its palette.

  data/relicforge/structures/withheld/<suite>/<kind>_<name>.nbt

Shares the NBT writer and Room of tools/gen_fly_loft_rooms.py and the wing palettes of tools/gen_wing_rooms.py. Rooms on
more than one level (stair corridors, a split junction, a bridge over a pit, a sunken arena), corridors with some shape
to them, and the rooms every wing has:

  puzzle_lamps    five House lamps wired in a ring; a hand on one turns it and its neighbours over; all lit opens it
  puzzle_tiles    a tiled floor over a pit; the false tiles give (the wing deals the true path afresh each growth)
  puzzle_darts    a gallery of dart slots firing across it in a run
  puzzle_watch    a muster plate in the floor: cross it and the wing's watch turns out; the ways on open when they're down
  cache_*         behind a secret join (a dust sheet), a chest the wing fills
  rest_mess       a staff kettle

Deterministic. Run from the repo root (after gen_fly_loft_rooms.py and gen_wing_rooms.py):
    python3 tools/gen_wing_rooms2.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_fly_loft_rooms as fly  # noqa: E402
import gen_wing_rooms as wings  # noqa: E402
import wing_suites as suites  # noqa: E402
from gen_wing_rooms import Room, Wing, mod, barrel  # noqa: E402
from gen_fly_loft_rooms import st, AIR  # noqa: E402

RIGGING = Wing('rigging', [(st('stone_bricks'), 1.0)], st('dark_oak_planks'), st('spruce_planks'), st('ochre_froglight'),
               [barrel(), mod('sandbag')], roles=suites.RIGGING)
LOFT_STONE = {'minecraft:stone_bricks', 'minecraft:cracked_stone_bricks', 'minecraft:mossy_stone_bricks'}


def loft_rooms():
    """The Fly Loft's first twelve rooms (tools/gen_fly_loft_rooms.py), dressed by the architecture kit like the rest:
    their stone brick (shell, ledges, banks) becomes wall mass, then the rigging's roles course and dress it."""
    out = []
    for make in fly.ROOMS:
        old = make()
        r = Room.__new__(Room)
        r.__dict__.update(old.__dict__)
        r.wing, r.lamps = RIGGING, []
        for k, s in r.cells.items():
            if s[0] in LOFT_STONE:
                r.cells[k] = wings.MASS
        out.append(r.finish())
    return out

SLAB = {'rigging': 'spruce_slab', 'confiscation': 'smooth_stone_slab', 'pipework': 'polished_blackstone_brick_slab',
        'cradle': 'purpur_slab', 'ballast': 'waxed_cut_copper_slab', 'ablative': 'deepslate_tile_slab',
        'refiling': 'smooth_stone_slab', 'extrude': 'oak_slab'}
PILLAR = {'rigging': st('spruce_log', axis='y'), 'confiscation': st('white_concrete'), 'pipework': st('polished_basalt', axis='y'),
          'cradle': st('purpur_pillar', axis='y'), 'ballast': st('waxed_copper_block'), 'ablative': st('polished_deepslate'),
          'refiling': st('black_concrete'), 'extrude': st('stripped_oak_log', axis='y')}

TILE, FALSE = mod('house_tile'), st('relicforge:false_tile', gone='false')


def slab(w):
    return st(SLAB[w.suite], type='bottom', waterlogged='false')


def ramp(r, across, start, step, y0, rise, along='z'):
    """Half-block steps: 2*rise cells from `start` going `step` along an axis, `across` the cells beside each other.
    The first step's top is half a block over y0's floor; the last is level with y0 + rise."""
    w = r.wing
    for i in range(2 * rise):
        a = start + i * step
        full = (i + 1) // 2
        for c in across:
            x, z = (c, a) if along == 'z' else (a, c)
            for y in range(y0, y0 + full):
                r.set(x, y, z, r.brick())
            if i % 2 == 0:
                r.set(x, y0 + full, z, slab(w))


def lamp(r, n, x, y, z, facing):
    r.set(x, y, z, st('relicforge:wing_lamp', facing=facing, lit='false', number=str(n)))


def slot(r, x, y, z, facing):
    r.set(x, y, z, st('relicforge:dart_slot', facing=facing, cocked='false'))


def more(w, seed):
    out = []
    pillar = PILLAR[w.suite]

    # --- corridors with some shape to them ---------------------------------------------------------------
    r = Room(w, 'corridor_stair', 5, 11, 12, seed + 1)
    r.socket(2, 1, 0, 'north', 'main')
    r.socket(2, 6, 11, 'south', 'main')
    ramp(r, (1, 2, 3), 1, 1, 1, 5)
    r.lamp(2, 3, 1)
    r.lamp(2, 8, 1)
    out.append(r)

    r = Room(w, 'corridor_gallery', 7, 7, 13, seed + 2)
    r.socket(3, 1, 0, 'north', 'main')
    r.socket(3, 1, 12, 'south', 'main')
    for z in (2, 6, 10):
        for x in (1, 5):
            r.fill(x, 1, z, x, 5, z, pillar)
    r.lamp(3, 4, 1)
    r.lamp(3, 8, 1)
    for x, z in ((1, 4), (5, 8)):
        r.set(x, 1, z, r.rng.choice(w.deco))
    out.append(r)

    r = Room(w, 'corridor_crook', 9, 6, 9, seed + 3)
    r.socket(2, 1, 0, 'north', 'main')
    r.socket(8, 1, 6, 'east', 'main')
    r.fill(4, 1, 1, 7, 4, 4, r.brick)
    r.lamp(2, 6, 1)
    r.set(1, 1, 7, r.rng.choice(w.deco))
    out.append(r)

    # --- junctions ---------------------------------------------------------------------------------------
    r = Room(w, 'junction_rotunda', 13, 10, 13, seed + 4)
    r.sides('main', 'side', 'main', 'side')
    for a, b in ((1, 1), (1, 2), (2, 1)):
        for fx, fz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
            x = a if fx > 0 else 12 - a
            z = b if fz > 0 else 12 - b
            r.fill(x, 1, z, x, 8, z, r.brick)
    for x, z in ((4, 4), (8, 4), (4, 8), (8, 8)):
        r.fill(x, 1, z, x, 8, z, pillar)
    r.lamp(6, 6, 4)
    r.set(6, 1, 6, r.rng.choice(w.deco))
    r.scatter(3)
    out.append(r)

    r = Room(w, 'junction_split', 11, 12, 11, seed + 5)
    r.socket(5, 1, 0, 'north', 'main')
    r.socket(0, 1, 5, 'west', 'side')
    r.socket(5, 7, 10, 'south', 'main')
    r.socket(10, 7, 5, 'east', 'side')
    r.fill(1, 6, 7, 9, 6, 9, w.floor)      # the upper floor: a band along the south
    r.fill(7, 6, 1, 9, 6, 6, w.floor)      # and along the east
    for x, z in ((6, 6), (6, 2), (2, 6)):
        r.fill(x, 1, z, x, 5, z, pillar)
    r.set(1, 6, 8, AIR)
    r.ladder(1, 8, 1, 6, 'east')
    r.lamp(3, 3, 3)
    r.lamp(8, 8, 1)
    r.set(8, 7, 1, r.rng.choice(w.deco))
    r.scatter(3)
    out.append(r)

    r = Room(w, 'junction_bridge', 9, 12, 15, seed + 6)
    r.socket(4, 6, 0, 'north', 'main')
    r.socket(4, 6, 14, 'south', 'main')
    r.socket(8, 1, 7, 'east', 'side')
    r.socket(0, 1, 9, 'west', 'secret')
    r.fill(1, 1, 1, 7, 5, 2, r.brick)
    r.fill(1, 1, 12, 7, 5, 13, r.brick)
    r.fill(4, 5, 3, 4, 5, 11, w.floor)     # the bridge, one wide
    r.ladder(1, 3, 1, 5, 'south')
    r.lamp(2, 7, 2)
    r.lamp(6, 7, 2)
    for x, z in ((2, 5), (6, 9), (5, 4)):
        r.set(x, 1, z, r.rng.choice(w.deco))
    out.append(r)

    # --- the rooms every wing has ------------------------------------------------------------------------
    r = Room(w, 'puzzle_lamps', 11, 8, 11, seed + 7)
    r.sides('main', 'side', 'main', 'side')
    for x in range(1, 10):                   # no light but the lamps' own
        for z in range(1, 10):
            r.set(x, 7, z, w.ceiling)
    lamp(r, 0, 2, 2, 1, 'south')
    lamp(r, 1, 8, 2, 1, 'south')
    lamp(r, 2, 9, 2, 8, 'west')
    lamp(r, 3, 3, 2, 9, 'north')
    lamp(r, 4, 1, 2, 3, 'east')
    r.set(5, 1, 5, st('lantern', hanging='false'))
    out.append(r)

    r = Room(w, 'puzzle_tiles', 9, 11, 15, seed + 8)
    r.socket(4, 5, 0, 'north', 'main')
    r.socket(4, 5, 14, 'south', 'main')
    r.socket(8, 1, 7, 'east', 'side')
    r.fill(1, 1, 1, 7, 4, 2, r.brick)
    r.fill(1, 1, 12, 7, 4, 13, r.brick)
    r.fill(1, 4, 1, 7, 4, 2, TILE)
    r.fill(1, 4, 12, 7, 4, 13, TILE)
    r.fill(1, 4, 3, 7, 4, 11, FALSE)
    x = 4
    for z in range(3, 12):                   # a first true path; the wing deals a fresh one each growth
        r.set(x, 4, z, TILE)
        nx = max(1, min(7, x + r.rng.choice((-1, 0, 1))))
        r.set(nx, 4, z, TILE)
        x = nx
    r.set(1, 4, 3, AIR)
    r.ladder(1, 3, 1, 4, 'south')
    r.lamp(4, 1, 1)
    r.lamp(4, 13, 1)
    r.lamp(4, 7, 1)
    out.append(r)

    r = Room(w, 'puzzle_darts', 7, 7, 17, seed + 9)
    r.socket(3, 1, 0, 'north', 'main')
    r.socket(3, 1, 16, 'south', 'main')
    for z in range(3, 14, 2):
        slot(r, 0, 2, z, 'east')
    for z in range(4, 13, 4):
        slot(r, 6, 1, z, 'west')
    for z in (6, 10):                        # two bays to stand in out of the line
        r.fill(1, 1, z, 1, 3, z, pillar)
        r.fill(5, 1, z, 5, 3, z, pillar)
    r.lamp(3, 1, 1)
    r.lamp(3, 15, 1)
    out.append(r)

    r = Room(w, 'puzzle_watch', 13, 8, 13, seed + 10)
    r.sides('main', 'side', 'main', 'side')
    r.set(6, 1, 6, st('relicforge:muster_plate', stage='0'))
    for x, z in ((3, 3), (9, 3), (3, 9), (9, 9)):
        r.fill(x, 1, z, x, 6, z, pillar)
    for x, z in ((4, 6), (8, 6), (6, 3), (6, 9)):
        r.set(x, 1, z, r.rng.choice(w.deco))
    for x, z in ((2, 6), (10, 6), (6, 2), (6, 10)):
        r.lamp(x, z, 1)
    out.append(r)

    r = Room(w, 'cache_strongroom', 7, 6, 7, seed + 11)
    r.socket(3, 1, 0, 'north', 'secret')
    r.socket(3, 1, 6, 'south', 'secret')
    for x, z in ((1, 1), (5, 1), (1, 5), (5, 5)):
        r.fill(x, 1, z, x, 4, z, pillar)
    r.lamp(3, 3, 1)
    for x, z in ((1, 3), (5, 3)):
        r.set(x, 1, z, r.rng.choice(w.deco))
    out.append(r)

    r = Room(w, 'cache_niche', 5, 5, 5, seed + 12)
    r.socket(2, 1, 0, 'north', 'secret')
    r.socket(4, 1, 2, 'east', 'secret')
    r.set(1, 1, 3, st('lantern', hanging='false'))
    out.append(r)

    r = Room(w, 'rest_mess', 9, 6, 9, seed + 13)
    r.sides('main', 'side', 'side', 'side')
    r.set(4, 1, 4, barrel())
    r.set(4, 2, 4, st('relicforge:staff_kettle', cups='4'))
    for x, z in ((3, 4), (5, 4), (4, 3), (4, 5)):
        r.set(x, 1, z, slab(w))
    r.set(1, 1, 1, st('crafting_table'))
    r.set(7, 1, 7, st('water_cauldron', level='3'))
    r.lamp(2, 6, 1)
    r.lamp(6, 2, 1)
    r.scatter(2)
    out.append(r)

    r = Room(w, 'key_strongbox', 9, 8, 9, seed + 14)
    r.socket(4, 1, 0, 'north', 'main')
    r.socket(4, 1, 8, 'south', 'side')
    slot(r, 0, 1, 3, 'east')
    slot(r, 8, 1, 5, 'west')
    slot(r, 0, 2, 5, 'east')
    slot(r, 8, 2, 3, 'west')
    for x, z in ((2, 2), (6, 2), (2, 6), (6, 6)):
        r.fill(x, 1, z, x, 6, z, pillar)
    r.lamp(4, 2, 2)
    r.lamp(4, 6, 2)
    out.append(r)

    r = Room(w, 'entry_lobby', 13, 8, 9, seed + 15)
    r.socket(6, 1, 8, 'south', 'main')
    r.socket(12, 1, 4, 'east', 'side')
    r.socket(0, 1, 4, 'west', 'side')
    r.set(6, 1, 0, st('relicforge:vault_door', facing='south', half='lower', open='false'))
    r.set(6, 2, 0, st('relicforge:vault_door', facing='south', half='upper', open='false'))
    for x in (3, 9):
        r.fill(x, 1, 2, x, 6, 2, pillar)
        r.fill(x, 1, 6, x, 6, 6, pillar)
        r.lamp(x, 4, 2)
    r.scatter(4)
    out.append(r)

    # A sunken arena: in on a gallery round it, down the steps to the floor where its guardian stands.
    r = Room(w, 'arena_pit', 31, 14, 31, seed + 16)
    r.socket(15, 4, 0, 'north', 'main')
    r.socket(15, 4, 30, 'south', 'main')
    r.socket(30, 4, 15, 'east', 'side')
    r.socket(0, 4, 15, 'west', 'side')
    for x in range(1, 30):
        for z in range(1, 30):
            if x <= 4 or x >= 26 or z <= 4 or z >= 26:
                for y in range(1, 3):
                    r.set(x, y, z, r.brick())
                r.set(x, 3, z, w.floor)
    ramp(r, (14, 15, 16), 10, -1, 1, 3)
    ramp(r, (14, 15, 16), 20, 1, 1, 3)
    ramp(r, (14, 15, 16), 10, -1, 1, 3, along='x')
    ramp(r, (14, 15, 16), 20, 1, 1, 3, along='x')
    for x, z in ((9, 9), (21, 9), (9, 21), (21, 21)):
        r.fill(x, 1, z, x, 7, z, pillar)
    for x in (2, 15, 28):
        for z in (2, 15, 28):
            if (x, z) != (15, 15):
                r.lamp(x, z, 2)
    for x, z in ((11, 11), (19, 19), (11, 19), (19, 11)):
        r.lamp(x, z, 3)
    for x, z in ((2, 5), (28, 5), (2, 25), (28, 25)):
        r.set(x, 4, z, r.rng.choice(w.deco))
    out.append(r)
    out += OWN.get(w.suite, lambda w: [])(w)
    return out


# --- a second room of its own for the wings that had one ---------------------------------------------------------

def strands_span(w):
    """Cat's Cradle: five pegs on a field of pillars between two banks; tie them all before the first slips."""
    r = Room(w, 'puzzle_strands_span', 15, 12, 11, 451)
    r.fill(1, 1, 1, 2, 6, 9, r.brick)
    r.fill(12, 1, 1, 13, 6, 9, r.brick)
    r.socket(0, 7, 5, 'west', 'main')
    r.socket(14, 7, 5, 'east', 'main')
    r.socket(7, 1, 10, 'south', 'side')
    for x in (4, 6, 8, 10):
        for z in (3, 5, 7):
            r.fill(x, 1, z, x, 6, z, st('purpur_pillar', axis='y'))
    for x, z in ((4, 3), (10, 3), (6, 7), (8, 7), (6, 5)):
        r.set(x, 7, z, st('relicforge:strand_peg', tied='false', held='0'))
    r.ladder(3, 2, 1, 6, 'east')
    r.lamp(7, 1, 2)
    r.lamp(7, 9, 2)
    r.set(7, 10, 5, st('end_rod', facing='down'))
    return [r]


def press_floor(w):
    """Ablative: a low deck of presses over the whole floor, belts under it running both ways."""
    r = Room(w, 'puzzle_press_floor', 11, 7, 13, 651)
    r.socket(5, 1, 0, 'north', 'main')
    r.socket(5, 1, 12, 'south', 'main')
    r.socket(10, 1, 6, 'east', 'side')
    r.fill(1, 3, 3, 9, 3, 9, r.brick)
    for x in range(1, 10):
        for z in range(3, 10):
            if (x + z) % 2 == 0:
                r.set(x, 3, z, st('relicforge:press'))
    for z, f in ((4, 'east'), (6, 'west'), (8, 'east')):
        for x in range(1, 10):
            r.set(x, 0, z, st('relicforge:conveyor', facing=f))
    r.lamp(5, 1, 1)
    r.lamp(5, 11, 1)
    r.set(1, 1, 1, st('anvil', facing='north'))
    r.set(9, 1, 11, barrel())
    return [r]


OWN = {'cradle': strands_span, 'ablative': press_floor}


def all_wings():
    return [RIGGING] + [w for w, _ in wings.WINGS]


def all_rooms():
    return [(w, [r.finish() for r in more(w, 5000 + 100 * i)]) for i, w in enumerate(all_wings())]


if __name__ == '__main__':
    for w, rooms in all_rooms():
        for r in rooms:
            r.write_to()
