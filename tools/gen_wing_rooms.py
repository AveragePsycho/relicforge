#!/usr/bin/env python3
"""Room kits for the other seven wings in the Stacks (Vault dungeons step 6), as vanilla structure files.

  data/relicforge/structures/withheld/<suite>/<kind>_<name>.nbt

Same rules as tools/gen_fly_loft_rooms.py (whose NBT writer and Room this shares): door_3x3 jigsaw sockets in the
outer wall facing out, a Vault door in the entry for the way back, files editable in game afterwards. Each wing has
its own palette and dressing over a shared set of rooms (entry, two junctions, key, lock, rest, Conservator, Font,
arena, cabinet) plus its puzzle rooms:

  confiscation  puzzle_signoff(_long)   sign-off sheets on the walls, signed in their order (the wing deals numbers)
  pipework      puzzle_valves(_gallery) valves on the pipe runs; turn them till none hiss
  cradle        puzzle_strands          strand pegs on pillars over a drop, all tied at once
  ballast       puzzle_ballast          a deep tank between two ledges, crossed afloat: a ballast cock on each ledge
  ablative      puzzle_press_line       a one-wide conveyor channel under four presses
  refiling      puzzle_cells(_wide)     cell plates by false doors, the one numbered as many as there are hidden high
  extrude       puzzle_drawers          eight drawers in a thick wall, pulled out into a stair to the high way on

Deterministic. Run from the repo root:
    python3 tools/gen_wing_rooms.py
"""
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_fly_loft_rooms as fly  # noqa: E402
from gen_fly_loft_rooms import st, AIR  # noqa: E402
from wing_architecture import Architecture, Roles, MASS, DIRS, bays, slab  # noqa: E402
import wing_suites as suites  # noqa: E402

BASE = os.path.join('src', 'main', 'resources', 'data', 'relicforge', 'structures', 'withheld')


class Wing:
    """A wing's palette. `roles` (tools/wing_architecture.py) converts it to the architecture kit; without them its
    walls are the old random mix of `walls`."""
    def __init__(self, suite, walls, floor, ceiling, light, deco, hang=True, roles=None):
        self.suite, self.walls, self.floor, self.ceiling, self.light, self.deco, self.hang = suite, walls, floor, ceiling, light, deco, hang
        self.roles = roles


class Room(Architecture, fly.Room):
    def __init__(self, wing, name, sx, sy, sz, seed):
        self.wing = wing
        self.lamps = []
        super().__init__(name, sx, sy, sz, seed)
        for x in range(1, sx - 1):
            for z in range(1, sz - 1):
                self.cells[x, 0, z] = wing.floor
                lit = (x - sx // 2) % 4 == 0 and (z - sz // 2) % 4 == 0
                self.cells[x, sy - 1, z] = wing.light if lit and not wing.hang else wing.ceiling
        self.cells.update({})

    def brick(self):
        if self.wing.roles:
            return MASS       # coursed by dress()
        r, acc = self.rng.random(), 0
        for s, w in self.wing.walls:
            acc += w
            if r < acc:
                return s
        return self.wing.walls[0][0]

    def lamp(self, x, z, drop=1):
        """A light hung from the ceiling (or set in it, for wings whose lights are ceiling panels). A converted wing
        only notes it: dress() hangs it once the beams are in."""
        if self.wing.roles:
            self.lamps.append((x, z, drop))
        elif self.wing.hang:
            self.chain(x, z, self.sy - 2, self.sy - 1 - drop, lantern=True)
        else:
            self.set(x, self.sy - 1, z, self.wing.light)

    def scatter(self, n, y=1):
        """A few of the wing's props along the walls."""
        spots = [(x, z) for x in range(1, self.sx - 1) for z in range(1, self.sz - 1)
                 if (x in (1, self.sx - 2) or z in (1, self.sz - 2)) and abs(x - self.sx // 2) > 1 and abs(z - self.sz // 2) > 1]
        self.rng.shuffle(spots)
        for x, z in spots[:n]:
            if self.cells[x, y, z] == AIR:
                self.set(x, y, z, self.rng.choice(self.wing.deco))

    def finish(self):
        if self.wing.roles:
            self.dress()
        return self

    def write_to(self):
        out = os.path.join(BASE, self.wing.suite)
        os.makedirs(out, exist_ok=True)
        old = fly.OUT
        fly.OUT = out
        try:
            self.write()
        finally:
            fly.OUT = old


def barrel():
    return st('barrel', facing='up', open='false')


# ---- the rooms every wing shares ----------------------------------------------------------------------------------

def common(w, seed):
    rooms = []
    r = Room(w, 'entry_antechamber', 11, 8, 11, seed + 1)
    r.sides('main', 'side', 'main', 'side')
    r.set(2, 1, 0, st('relicforge:vault_door', facing='south', half='lower', open='false'))
    r.set(2, 2, 0, st('relicforge:vault_door', facing='south', half='upper', open='false'))
    r.lamp(5, 5, 2)
    r.lamp(3, 8)
    r.scatter(4)
    rooms.append(r)

    r = Room(w, 'junction_crossing', 9, 7, 9, seed + 2)
    r.sides('main', 'side', 'main', 'side')
    r.lamp(4, 4, 2)
    r.scatter(3)
    rooms.append(r)

    r = Room(w, 'junction_hall', 15, 9, 7, seed + 3)
    r.socket(0, 1, 3, 'west', 'main')
    r.socket(14, 1, 3, 'east', 'main')
    r.socket(7, 1, 0, 'north', 'side')
    r.socket(7, 1, 6, 'south', 'secret')
    for x in (3, 11):
        r.lamp(x, 3, 2)
    r.scatter(5)
    rooms.append(r)

    r = Room(w, 'key_closet', 7, 7, 7, seed + 4)
    r.sides('main', 'side', 'side', 'side')
    r.lamp(3, 3, 3)
    r.scatter(2)
    rooms.append(r)

    r = Room(w, 'lock_vestibule', 9, 7, 9, seed + 5)
    r.sides('main', 'side', 'main', 'side')
    r.lamp(2, 2)
    r.lamp(6, 6)
    r.scatter(3)
    rooms.append(r)

    r = Room(w, 'rest_alcove', 9, 6, 7, seed + 6)
    r.sides('main', 'side', 'side', 'side')
    r.set(7, 1, 1, st('relicforge:staff_kettle', cups='4'))
    r.lamp(4, 3, 1)
    r.scatter(3)
    rooms.append(r)

    r = Room(w, 'conservator_keep', 9, 8, 9, seed + 7)
    r.sides('main', 'side', 'side', 'side')
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7)):
        r.chain(x, z, 6, 1)
    r.lamp(4, 2)
    rooms.append(r)

    r = Room(w, 'font_spring', 7, 7, 7, seed + 8)
    r.sides('main', 'side', 'side', 'side')
    r.lamp(1, 1, 2)
    rooms.append(r)

    r = Room(w, 'arena_hall', 25, 16, 25, seed + 9)
    r.sides('main', 'side', 'main', 'side')
    r.ring(9, 1, w.walls[0][0])
    r.ladder(1, 6, 1, 9, 'east')
    r.ladder(23, 18, 1, 9, 'west')
    for x, z in ((6, 6), (18, 6), (6, 18), (18, 18)):
        r.fill(x, 1, z, x, 8, z, w.walls[0][0])
    for x in (5, 12, 19):
        for z in (5, 12, 19):
            if (x, z) != (12, 12):
                r.lamp(x, z, 2)
    r.scatter(10)
    rooms.append(r)

    r = Room(w, 'cabinet_records', 7, 6, 7, seed + 10)
    r.sides('main', 'side', 'side', 'side')
    r.lamp(1, 5, 1)
    r.scatter(1)
    rooms.append(r)
    return rooms


# ---- each wing's puzzles ----------------------------------------------------------------------------------------

def plate(name, facing, **props):
    return st('relicforge:' + name, facing=facing, **props)


def signoff(w):
    out = []
    r = Room(w, 'puzzle_signoff', 11, 7, 11, 201)
    r.sides('main', 'side', 'main', 'side')
    r.set(1, 2, 3, plate('signoff_sheet', 'east', number='2', signed='false'))
    r.set(9, 2, 7, plate('signoff_sheet', 'west', number='1', signed='false'))
    r.set(3, 2, 9, plate('signoff_sheet', 'north', number='3', signed='false'))
    for x, z in ((2, 2), (8, 2), (8, 8)):
        r.fill(x, 1, z, x, 3, z, st('scaffolding', bottom='false', distance='0', waterlogged='false'))
    r.scatter(4)
    out.append(r)
    r = Room(w, 'puzzle_signoff_long', 9, 7, 15, 202)
    r.sides('main', 'side', 'main', 'side')
    r.set(1, 2, 3, plate('signoff_sheet', 'east', number='1', signed='false'))
    r.set(7, 2, 5, plate('signoff_sheet', 'west', number='2', signed='false'))
    r.set(1, 3, 10, plate('signoff_sheet', 'east', number='3', signed='false'))
    r.set(7, 2, 12, plate('signoff_sheet', 'west', number='4', signed='false'))
    r.fill(4, 1, 7, 4, 4, 7, st('scaffolding', bottom='false', distance='0', waterlogged='false'))
    r.scatter(5)
    out.append(r)
    return out


def valves(w):
    out = []
    r = Room(w, 'puzzle_valves', 11, 8, 11, 301)
    r.sides('main', 'side', 'main', 'side')
    for z in range(1, 10):
        r.set(1, 3, z, st('chain', axis='z'))
        r.set(9, 3, z, st('chain', axis='z'))
    for z, side in ((3, 1), (7, 1), (3, 9), (7, 9)):
        r.set(side, 2, z, plate('valve', 'east' if side == 1 else 'west', open='false', want='true'))
    r.fill(4, 0, 4, 6, 0, 6, st('magma_block'))
    r.fill(4, 1, 4, 6, 1, 6, st('iron_bars', east='true', north='true', south='true', west='true', waterlogged='false'))
    out.append(r)
    r = Room(w, 'puzzle_valves_gallery', 15, 8, 7, 302)
    r.socket(0, 1, 3, 'west', 'main')
    r.socket(14, 1, 3, 'east', 'main')
    r.socket(7, 1, 0, 'north', 'side')
    for x in range(1, 14):
        r.set(x, 4, 1, st('chain', axis='x'))
        r.set(x, 4, 5, st('chain', axis='x'))
    for x, z, f in ((3, 1, 'south'), (11, 1, 'south'), (5, 5, 'north'), (9, 5, 'north'), (7, 5, 'north')):
        r.set(x, 2, z, plate('valve', f, open='false', want='true'))
    out.append(r)
    return out


def strands(w):
    r = Room(w, 'puzzle_strands', 13, 12, 13, 401)
    r.fill(1, 1, 1, 11, 6, 2, r.brick)
    r.fill(1, 1, 10, 11, 6, 11, r.brick)
    r.socket(6, 7, 0, 'north', 'main')
    r.socket(6, 7, 12, 'south', 'main')
    r.socket(12, 1, 6, 'east', 'side')
    r.socket(0, 7, 6, 'west', 'side')
    for x in (3, 6, 9):
        for z in (4, 6, 8):
            r.fill(x, 1, z, x, 6, z, st('purpur_pillar', axis='y'))
    for x, z in ((3, 4), (9, 4), (3, 8), (9, 8)):
        r.set(x, 7, z, st('relicforge:strand_peg', tied='false', held='0'))
    r.ladder(6, 3, 1, 6, 'south')
    r.fill(1, 6, 5, 2, 6, 7, r.brick)   # a step out from the west way in
    for x in (2, 10):
        r.lamp(x, 6, 2)
    r.set(6, 10, 6, st('end_rod', facing='down'))
    return [r]


def ballast(w):
    r = Room(w, 'puzzle_ballast', 11, 14, 13, 501)
    r.fill(1, 1, 1, 9, 9, 2, r.brick)
    r.fill(1, 1, 10, 9, 9, 11, r.brick)
    r.socket(5, 10, 0, 'north', 'main')
    r.socket(5, 10, 12, 'south', 'main')
    r.socket(10, 10, 6, 'east', 'side')
    r.set(2, 10, 1, plate('ballast_cock', 'south', flooded='false'))
    r.set(8, 10, 11, plate('ballast_cock', 'north', flooded='false'))
    for z in (4, 8):
        r.chain(5, z, 12, 11)
    r.lamp(2, 6, 1)
    r.lamp(8, 6, 1)
    r.set(4, 1, 6, barrel())
    r.set(6, 1, 5, st('chain', axis='x'))
    return [r]


def press_line(w):
    r = Room(w, 'puzzle_press_line', 7, 8, 19, 601)
    r.socket(3, 1, 0, 'north', 'main')
    r.socket(3, 1, 18, 'south', 'main')
    r.socket(6, 1, 1, 'east', 'side')
    # The channel: one wide, two tall, under its presses; open floor at each end.
    r.fill(1, 1, 3, 2, 3, 15, r.brick)
    r.fill(4, 1, 3, 5, 3, 15, r.brick)
    r.fill(3, 3, 3, 3, 3, 15, r.brick)
    for z in range(1, 18):
        r.set(3, 0, z, st('relicforge:conveyor', facing='south'))
    for z in (5, 8, 11, 14):
        r.set(3, 3, z, st('relicforge:press'))
    r.lamp(3, 1, 2)
    r.lamp(3, 17, 2)
    r.set(1, 1, 1, st('anvil', facing='north'))
    r.set(5, 1, 17, st('anvil', facing='east'))
    return [r]


def door(r, x, z, facing):
    """A false door: an iron door with nothing to open it."""
    for half, y in (('lower', 1), ('upper', 2)):
        r.set(x, y, z, st('iron_door', facing=facing, half=half, hinge='left', open='false', powered='false'))


def cells(w):
    out = []
    r = Room(w, 'puzzle_cells', 11, 7, 11, 701)
    r.sides('main', 'side', 'main', 'side')
    # False doors in the wall, a plate by each; the plate that counts is up in a corner.
    for (x, z, f, n) in ((2, 0, 'south', 1), (10, 3, 'west', 2), (8, 10, 'north', 3)):
        door(r, x, z, f)
        px, pz = (x + 1, z + 1) if f == 'south' else (x - 1, z + 1) if f == 'west' else (x + 1, z - 1)
        r.set(px, 2, pz, plate('cell_plate', f, number=str(n)))
    r.set(1, 5, 9, plate('cell_plate', 'east', number='4'))
    r.lamp(5, 5)
    r.scatter(3)
    out.append(r)
    r = Room(w, 'puzzle_cells_wide', 15, 7, 9, 702)
    r.socket(0, 1, 4, 'west', 'main')
    r.socket(14, 1, 4, 'east', 'main')
    r.socket(7, 1, 0, 'north', 'side')
    for i, x in enumerate((3, 6, 9, 12)):
        door(r, x, 8, 'north')
        r.set(x + 1, 2, 7, plate('cell_plate', 'north', number=str(i + 1)))
    r.set(13, 5, 1, plate('cell_plate', 'south', number='5'))
    r.lamp(4, 4)
    r.lamp(10, 4)
    out.append(r)
    return out


def drawers(w):
    r = Room(w, 'puzzle_drawers', 11, 13, 11, 801)
    r.socket(5, 1, 0, 'north', 'main')
    r.socket(5, 9, 10, 'south', 'main')
    r.socket(10, 1, 3, 'east', 'side')
    # The chest of drawers: a thick wall across the south, its top a walk to the high way on.
    r.fill(1, 1, 7, 9, 8, 9, st('stripped_oak_wood', axis='y'))
    for i in range(8):
        x, y = 1 + i, 1 + i
        r.fill(x, y, 7, x, y, 9, st('relicforge:drawer'))
        r.set(x, y, 6, plate('drawer_handle', 'north', out='false'))
    r.lamp(5, 3, 2)
    r.lamp(2, 8, 1)
    r.scatter(3)
    return [r]


# ---- the Unwoven Knot's set pieces (cradle: a weaver's hall under an End island) ----------------------------------

def pillar(axis):
    return st('purpur_pillar', axis=axis)


def hanging_cradle(r, x, z):
    """Chains from the ceiling to a hub and a cross of slab arms, four chains down from the arms, a froglight held
    between them on a slab cradle. Hung high: its basket is at least four over the floor and out of every way."""
    top = r.sy - 2
    while top > 1 and r.cells[x, top, z] != AIR:   # under a beam
        top -= 1
    yc = top - 3
    if yc - 1 < 4:
        return False
    arms = [(x + dx, z + dz) for dx, dz in DIRS.values()]
    cells = [(x, h, z, st('chain', axis='y')) for h in range(yc + 3, top + 1)]
    cells.append((x, yc + 2, z, pillar('y')))
    for ax, az in arms:
        cells += [(ax, yc + 2, az, slab('purpur_slab', 'top')), (ax, yc + 1, az, st('chain', axis='y')),
                  (ax, yc, az, st('chain', axis='y')), (ax, yc - 1, az, slab('purpur_slab', 'top'))]
    cells += [(x, yc + 1, z, st('chain', axis='y')), (x, yc, z, st('pearlescent_froglight', axis='y')),
              (x, yc - 1, z, slab('purpur_slab', 'top'))]
    if r.put_all(cells):
        r.lit.append((x, z))
        return True
    return False


def loom(r, lattice):
    """A loom against a wall, in the widest bay between two piers away from the doors: a cloth beam along the floor,
    a top beam under the cornice, warp chains hung between them. `lattice` crosses them with diagonal threads (not in
    puzzle rooms or arenas, where the threads would make a ladder)."""
    doors = r.socket_walls()
    best = None
    for name, at, (ix, iz), (ax, az), n in r.walls_of():
        ps = r.piers.get(name, [])
        for p, q in zip(ps, ps[1:]):
            if q - p - 1 < 2 or any(p - 1 <= a <= q + 1 for a, _, _ in doors[name]):
                continue
            key = (q - p, name, p)
            if best is None or key > best[0]:
                best = (key, at, (ix, iz), (ax, az), p, q)
    if not best:
        return False
    _, at, (ix, iz), (ax, az), p, q = best
    top = r.sy - 3
    axis = 'x' if ax else 'z'
    cells = []
    for a in range(p + 1, q):
        wx, wz = at(a)
        x, z = wx + ix, wz + iz
        cells += [(x, 1, z, pillar(axis)), (x, top, z, pillar(axis))]
        for y in range(2, top):
            woven = lattice and ((a + y) % 3 == 0 or (a - y) % 3 == 0)
            cells.append((x, y, z, st('chain', axis=axis) if woven else st('chain', axis='y')))
    return r.put_all(cells)


def spools(r):
    """Bolts of thread stacked in a corner: two spools on their sides, a third laid across them."""
    for cx, cz, sx, sz in ((1, 1, 1, 1), (r.sx - 2, r.sz - 2, -1, -1), (r.sx - 2, 1, -1, 1), (1, r.sz - 2, 1, -1)):
        floor = 1
        while floor < r.sy - 2 and r.cells[cx, floor, cz] != AIR:
            floor += 1
        cells = []
        for i in (0, 1):
            for j in (0, 1):
                cells.append((cx + sx * i, floor, cz + sz * j, pillar('x')))
            cells.append((cx, floor + 1, cz + sz * i, pillar('x')))
        cells += [(cx + sx * 2, floor, cz + sz * j, st('end_rod', facing='east' if sx > 0 else 'west')) for j in (0, 1)]
        if all(r.cells.get((x, y - 1, z), AIR) != AIR for x, y, z, _ in cells if y == floor) and r.put_all(cells):
            return True
    return False


def cradle_setpiece(r):
    """One or two a large room: a hanging cradle where the ceiling is high enough, else a loom, else spools."""
    puzzle = r.name.startswith('puzzle')
    if r.name.startswith('arena'):
        hanging_cradle(r, r.sx // 2, r.sz // 2)
        spools(r)
        return
    if puzzle and r.name.startswith('puzzle_strands'):
        return      # the pillar field is the set piece; threads near the pegs would be a way across
    if r.sy >= 10 and hanging_cradle(r, r.sx // 2, r.sz // 2):
        return
    if not loom(r, lattice=not puzzle):
        spools(r)


CRADLE = Roles(field=st('end_stone_bricks'), trim=st('purpur_block'), structure=pillar, accent=st('purpur_block'),
               worn=st('end_stone'), rubble='end_stone_brick_slab', shelf='purpur_slab',
               sconce=lambda f: st('end_rod', facing=f), glow=st('pearlescent_froglight', axis='y'),
               props=[st('end_rod', facing='up'), pillar('y')], setpiece=cradle_setpiece)


# ---- the wings ----------------------------------------------------------------------------------------------------

def mod(n):
    return st('relicforge:' + n)


WINGS = [
    (Wing('confiscation', [(mod('backrooms_wallpaper'), 0.75), (st('white_concrete'), 0.25)], mod('backrooms_carpet'),
          mod('backrooms_ceiling'), mod('fluorescent_panel'), [barrel(), st('white_wool'), st('scaffolding', bottom='false', distance='0', waterlogged='false')],
          hang=False, roles=suites.CONFISCATION), signoff),
    (Wing('pipework', [(st('polished_blackstone_bricks'), 0.5), (st('blackstone'), 0.3), (st('basalt', axis='y'), 0.2)],
          st('smooth_basalt'), st('blackstone'), st('shroomlight'), [barrel(), st('magma_block'), st('chain', axis='y')], roles=suites.PIPEWORK), valves),
    (Wing('cradle', [(st('end_stone_bricks'), 0.6), (st('purpur_block'), 0.3), (st('end_stone'), 0.1)], st('end_stone_bricks'),
          st('end_stone_bricks'), st('pearlescent_froglight'), [st('purpur_pillar', axis='y'), st('end_rod', facing='up')],
          roles=CRADLE), strands),
    (Wing('ballast', [(st('waxed_weathered_cut_copper'), 0.5), (st('waxed_cut_copper'), 0.3), (st('iron_block'), 0.2)],
          st('waxed_cut_copper'), st('iron_block'), st('sea_lantern'), [barrel(), st('chain', axis='y'), st('anvil', facing='north')],
          roles=suites.BALLAST), ballast),
    (Wing('ablative', [(st('polished_deepslate'), 0.5), (st('deepslate_tiles'), 0.3), (st('iron_block'), 0.2)], st('deepslate_tiles'),
          st('deepslate_tiles'), st('verdant_froglight'), [st('anvil', facing='east'), barrel(), st('iron_block')], roles=suites.ABLATIVE), press_line),
    (Wing('refiling', [(st('black_concrete'), 0.6), (mod('backrooms_wallpaper'), 0.4)], mod('backrooms_carpet'), mod('backrooms_ceiling'),
          mod('fluorescent_panel'), [barrel(), st('chiseled_bookshelf', facing='north', slot_0_occupied='false', slot_1_occupied='false',
                                                  slot_2_occupied='false', slot_3_occupied='false', slot_4_occupied='false', slot_5_occupied='false')],
          hang=False, roles=suites.REFILING), cells),
    (Wing('extrude', [(st('oak_planks'), 0.5), (st('stripped_oak_wood', axis='y'), 0.3), (st('spruce_planks'), 0.2)], st('white_wool'),
          st('smooth_stone'), st('ochre_froglight'), [barrel(), st('chiseled_bookshelf', facing='south', slot_0_occupied='true', slot_1_occupied='false',
                                                                    slot_2_occupied='true', slot_3_occupied='false', slot_4_occupied='true', slot_5_occupied='false')], roles=suites.EXTRUDE),
     drawers),
]


def all_rooms():
    out = []
    for i, (w, puzzles) in enumerate(WINGS):
        out.append((w, [r.finish() for r in common(w, 1000 * (i + 2)) + puzzles(w)]))
    return out


if __name__ == '__main__':
    for w, rooms in all_rooms():
        for r in rooms:
            r.write_to()
