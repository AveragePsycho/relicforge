#!/usr/bin/env python3
"""The six Vault wings converted in create-tier plan 03 phase B: each one's Roles (tools/wing_architecture.py) and its set
pieces. The Unwoven Knot (cradle) was phase A and lives in tools/gen_wing_rooms.py; the Fly Loft (rigging) is phase C.

  ballast       the Bathysphere: a diving vessel's hull. Iron ribs across the ceiling over every pier, lit portholes,
                ballast tanks with a chain valve; soul light over the hatches
  pipework      the Blind Main: a Nether pumping station. Basalt pipe runs under the ceiling dropping down the piers,
                manifold walls of chain and valve plates, magma sumps under iron grates; flame over the doors
  ablative      the Decommissioned Line: a production line stopped mid-run. Hazard stripes round every floor, a dead
                belt under its press heads along a wall, a tool crib; a red work-light over the doors
  confiscation  the Renovation: a Clerk's evidence store. Shelving with numbered gaps, a caged corner, a counter and
                its bell; ceiling panels, almost no wear (it is kept too tidy)
  refiling      Cell Zero: a records prison. Cell fronts of iron bars with a shelf of files behind each, a card index,
                a dark observation slit; ceiling panels
  extrude       the Unfiled Drawer: the inside of a filing drawer grown to room size. Folder tabs standing off the walls,
                drawer fronts with iron pulls, a brass label holder over every door

Every set piece goes through Room.put / put_all, so none of them builds in a keep-clear zone (a socket's way in, the
space in front of a puzzle piece) or over anything already there; a piece that doesn't fit is skipped whole.
"""
from gen_fly_loft_rooms import st, AIR
from wing_architecture import Roles, DIRS, slab

BARS = 'minecraft:iron_bars'


def mod(n):
    return st('relicforge:' + n)


def barrel(facing='up'):
    return st('barrel', facing=facing, open='false')


def name_of(d):
    for n, v in DIRS.items():
        if v == d:
            return n
    raise ValueError(d)


# ---- shared helpers ------------------------------------------------------------------------------------------

def bays(r, doorless=False, wide=2, high=3, base=1):
    """Free runs of wall face, widest first: (wall, at, inward, along, p, q), the run being p+1 .. q-1 along the wall.
    A run is cells one in from the wall that are empty and outside every keep-clear zone from the floor up to `high`,
    so it ends at a pier, a door frame, a corner or anything already standing there. `doorless` keeps to walls with
    no socket at all."""
    doors = r.socket_walls()
    out = []
    for name, at, inward, along, n in r.walls_of():
        if doorless and doors[name]:
            continue
        p = 0
        for a in range(1, n):
            wx, wz = at(a)
            x, z = wx + inward[0], wz + inward[1]
            ok = a < n - 1 and r.interior(x, z) and all(r.free(x, y, z) for y in range(base, base + high))
            if not ok:
                if a - p - 1 >= wide:
                    out.append((name, at, inward, along, p, a))
                p = a
    out.sort(key=lambda b: (-(b[5] - b[4]), b[0], b[4]))
    return out


def bay_cells(b, layer=1):
    """(x, z) of each cell across a bay, `layer` in from the wall."""
    _, at, (ix, iz), _, p, q = b
    out = []
    for a in range(p + 1, q):
        wx, wz = at(a)
        out.append((wx + ix * layer, wz + iz * layer))
    return out


def corners(r):
    """The four inner corners with the way in from each: (x, z, sx, sz)."""
    return [(1, 1, 1, 1), (r.sx - 2, r.sz - 2, -1, -1), (r.sx - 2, 1, -1, 1), (1, r.sz - 2, 1, -1)]


def grounded(r, cells):
    """True if every cell at the bottom of a piece stands on something."""
    ys = {}
    for x, y, z, _ in cells:
        ys[x, z] = min(ys.get((x, z), y), y)
    return all(r.cells.get((x, y - 1, z), AIR) != AIR for (x, z), y in ys.items())


def bars_join(r, cells):
    """Iron bars just set join to the bars and solid blocks beside them."""
    for x, y, z, s in cells:
        if s[0] != BARS:
            continue
        props = {'waterlogged': 'false'}
        for n, (dx, dz) in DIRS.items():
            o = r.cells.get((x + dx, y, z + dz), AIR)
            props[n] = 'true' if o != AIR and (o[0] == BARS or not o[0].startswith('minecraft:chain') and 'trapdoor' not in o[0]
                                                    and 'lantern' not in o[0] and 'torch' not in o[0]) else 'false'
        r.cells[x, y, z] = st('iron_bars', **props)


def try_corners(r, build):
    """Builds `build(r, x, z, sx, sz)`'s cells in the first corner they fit."""
    for x, z, sx, sz in corners(r):
        cells = build(r, x, z, sx, sz)
        if cells and grounded(r, cells) and r.put_all(cells):
            return cells
    return None


# ---- ballast: the Bathysphere ---------------------------------------------------------------------------------

def porthole(r, b):
    """A ring of copper standing a block off the hull round blue glass; the hull behind it lit."""
    _, at, (ix, iz), (ax, az), p, q = b
    if q - p - 1 < 3 or r.sy - 2 < 5:
        return False
    mid = (p + q) // 2
    wx, wz = at(mid)
    cy = 3
    cells = []
    for da in (-1, 0, 1):
        for dy in (-1, 0, 1):
            x, z = wx + ix + ax * da, wz + iz + az * da
            ring = (da, dy) != (0, 0)
            cells.append((x, cy + dy, z, st('waxed_cut_copper') if ring else st('light_blue_stained_glass')))
    if r.put_all(cells):
        r.cells[wx, cy, wz] = st('sea_lantern')     # still a solid hull block, lit
        return True
    return False


def ballast_tank(r):
    def build(r, x, z, sx, sz):
        cells = [(x + sx * i, y, z + sz * j, st('waxed_copper_block')) for i in (0, 1) for j in (0, 1) for y in (1, 2)]
        cells += [(x, 3, z, st('waxed_cut_copper_slab', type='bottom', waterlogged='false'))]
        cells += [(x + sx, 3, z + sz * j, st('waxed_cut_copper_slab', type='bottom', waterlogged='false')) for j in (0, 1)]
        cells += [(x, 3, z + sz, st('iron_trapdoor', facing='north', half='bottom', open='false', powered='false', waterlogged='false'))]
        cells += [(x, y, z + sz, st('chain', axis='y')) for y in range(4, r.sy - 2)]   # the valve's chain to the deckhead
        return cells
    return try_corners(r, build)


def ballast_setpiece(r):
    holes = 0
    for b in bays(r):
        if holes < 2 and porthole(r, b):
            holes += 1
    ballast_tank(r)


def ballast_kinds(r, k):
    if not k['small'] and k['ceiling'] != 'trussed':
        k['ceiling'] = 'beamed'      # ribs: every pier carries on across the deckhead


def iron(axis):
    return st('iron_block')


BALLAST = Roles(field=st('waxed_weathered_cut_copper'), trim=st('waxed_cut_copper'), structure=iron,
                accent=st('waxed_exposed_cut_copper'), worn=st('waxed_oxidized_cut_copper'), rubble='waxed_weathered_cut_copper_slab',
                shelf='waxed_cut_copper_slab', sconce=lambda f: st('soul_wall_torch', facing=f), glow=st('sea_lantern'),
                props=[barrel(), st('chain', axis='y')], setpiece=ballast_setpiece, kinds=ballast_kinds)


# ---- pipework: the Blind Main ---------------------------------------------------------------------------------

def pipe_runs(r):
    """Basalt pipes along every wall just under the ceiling; the basalt piers are where they drop to the floor."""
    top = r.sy - 2
    for name, at, (ix, iz), (ax, az), n in r.walls_of():
        axis = 'x' if ax else 'z'
        for a in range(1, n - 1):
            wx, wz = at(a)
            r.put(wx + ix, top, wz + iz, st('basalt', axis=axis))


def manifold(r, b):
    """A wall of chain runs and valve plates across a bay, on a blackstone ledge."""
    _, at, (ix, iz), (ax, az), p, q = b
    axis = 'x' if ax else 'z'
    top = r.sy - 3
    cells = []
    for i, (x, z) in enumerate(bay_cells(b)):
        cells.append((x, 1, z, st('polished_blackstone_brick_slab', type='top', waterlogged='false')))
        for y in range(2, top + 1):
            if y % 2:
                cells.append((x, y, z, st('iron_trapdoor', facing=name_of((ix, iz)), half='bottom', open='true',
                                           powered='false', waterlogged='false')))
            else:
                cells.append((x, y, z, st('chain', axis=axis)))
    return len(cells) and r.put_all(cells)


def sump(r):
    """Two by two of magma let into the floor in a corner, under closed iron grates you walk on."""
    for x, z, sx, sz in corners(r):
        spots = [(x + sx * i, z + sz * j) for i in (1, 2) for j in (1, 2)]
        grates = [(a, 1, c, st('iron_trapdoor', facing='north', half='bottom', open='false', powered='false', waterlogged='false'))
                  for a, c in spots]
        if all(r.interior(a, c) and r.cells[a, 0, c] == r.wing.floor for a, c in spots) and r.put_all(grates):
            for a, c in spots:
                r.cells[a, 0, c] = st('magma_block')
            return True
    return False


def pipework_setpiece(r):
    pipe_runs(r)
    for b in bays(r)[:1]:
        manifold(r, b)
    sump(r)


PIPEWORK = Roles(field=st('polished_blackstone_bricks'), trim=st('blackstone'), structure=lambda a: st('basalt', axis=a),
                 accent=st('gilded_blackstone'), worn=st('cracked_polished_blackstone_bricks'), rubble='polished_blackstone_brick_slab',
                 shelf='blackstone_slab', sconce=lambda f: st('wall_torch', facing=f), glow=st('shroomlight'),
                 props=[barrel(), st('chain', axis='y')], setpiece=pipework_setpiece)


# ---- ablative: the Decommissioned Line --------------------------------------------------------------------------

def hazard(x, z, r):
    return st('yellow_concrete') if (x + z) % 2 else st('black_concrete')


def dead_line(r):
    """A stopped belt along the longest free run of wall, under press heads hung from iron columns to the ceiling."""
    top = r.sy - 2
    for b in bays(r, wide=2):
        cs = bay_cells(b)
        cells = [(x, 1, z, st('black_carpet')) for x, z in cs]
        if top >= 5:
            for i, (x, z) in enumerate(cs):
                if i % 2 == 0:
                    cells.append((x, 3, z, st('piston', facing='down', extended='false')))
                    for y in range(4, top + 1):
                        if not r.free(x, y, z):
                            break      # (up to a beam)
                        cells.append((x, y, z, st('iron_block')))
        if r.put_all(cells):
            return True
    return False


def tool_crib(r):
    def build(r, x, z, sx, sz):
        return [(x, 1, z, barrel()), (x, 2, z, barrel()), (x + sx, 1, z, st('anvil', facing='east')),
                (x, 1, z + sz, st('anvil', facing='north')), (x + sx, 1, z + sz, barrel())]
    return try_corners(r, build)


def ablative_setpiece(r):
    if not r.name.startswith('arena'):
        dead_line(r)
    tool_crib(r)


ABLATIVE = Roles(field=st('polished_deepslate'), trim=st('deepslate_tiles'), structure=iron,
                 accent=st('verdant_froglight', axis='y'), worn=st('cobbled_deepslate'), rubble='deepslate_tile_slab',
                 shelf='polished_deepslate_slab', sconce=lambda f: st('redstone_wall_torch', facing=f, lit='true'),
                 glow=st('verdant_froglight', axis='y'), props=[st('anvil', facing='east'), barrel()], border=hazard,
                 setpiece=ablative_setpiece)


# ---- confiscation: the Renovation -----------------------------------------------------------------------------

def shelf(slot):
    return st('chiseled_bookshelf', facing=slot, **{'slot_%d_occupied' % i: 'true' if i % 3 else 'false' for i in range(6)})


def shelving(r, b):
    """A bay of shelves, three high, one gap left where something was taken."""
    _, at, inward, _, p, q = b
    f = name_of(inward)
    cs = bay_cells(b)
    gap = len(cs) // 2
    cells = []
    for i, (x, z) in enumerate(cs):
        for y in (1, 2, 3):
            if (i, y) == (gap, 2):
                continue
            cells.append((x, y, z, shelf(f) if y != 2 or i % 2 == 0 else barrel(f)))
    return r.put_all(cells)


def cage(r):
    def build(r, x, z, sx, sz):
        cells = []
        for i in range(2):
            for j in range(2):
                if i == 1 or j == 1:
                    for y in (1, 2, 3):
                        cells.append((x + sx * i, y, z + sz * j, st('iron_bars')))
        cells.append((x, 1, z, barrel()))
        return cells
    cells = try_corners(r, build)
    if cells:
        bars_join(r, cells)
    return cells


def counter(r):
    """A counter in front of a wall, a bell on it."""
    for b in bays(r, doorless=False):
        cs = bay_cells(b, 1)[:3]
        _, _, inward, (ax, az), _, _ = b
        along = name_of((ax, az))
        bell = len(cs) // 2
        cells = [(x, 1, z, st('white_concrete')) for x, z in cs]
        cells += [(x, 2, z, st('smooth_quartz_slab', type='bottom', waterlogged='false')) for i, (x, z) in enumerate(cs) if i != bell]
        cells.append((cs[bell][0], 2, cs[bell][1], st('bell', attachment='floor', facing=along, powered='false')))
        if r.put_all(cells):
            return True
    return False


def confiscation_setpiece(r):
    if not r.name.startswith('arena'):
        counter(r)
    n = 0
    for b in bays(r):
        if n < 2 and shelving(r, b):
            n += 1
    cage(r)


CONFISCATION = Roles(field=mod('backrooms_wallpaper'), trim=st('white_concrete'),
                     structure=lambda a: st('quartz_pillar', axis='y') if a == 'y' else st('smooth_quartz'),
                     accent=st('light_gray_wool'), worn=st('smooth_sandstone'), rubble='smooth_stone_slab',
                     shelf='smooth_quartz_slab', sconce=None, glow=None, props=[barrel(), shelf('north')],
                     setpiece=confiscation_setpiece, wear=0.02)


# ---- refiling: Cell Zero ----------------------------------------------------------------------------------------

def cell_front(r, b):
    """A cell: files on a shelf against the wall, iron bars across the bay a block in front of them."""
    _, _, inward, _, p, q = b
    top = min(4, r.sy - 3)
    cells = [(x, y, z, st('bookshelf')) for x, z in bay_cells(b, 1) for y in (1, 2)]
    cells += [(x, y, z, st('iron_bars')) for x, z in bay_cells(b, 2) for y in range(1, top + 1)]
    if r.put_all(cells):
        bars_join(r, cells)
        return True
    return False


def card_index(r, b):
    f = name_of(b[2])
    return r.put_all([(x, y, z, barrel(f)) for x, z in bay_cells(b) for y in (1, 2, 3)])


def slit(r, b):
    """A dark strip of glass in the wall at eye height: somebody on the other side could be looking."""
    _, at, _, _, p, q = b
    done = False
    for a in range(p + 1, q):
        wx, wz = at(a)
        if r.cells[wx, 2, wz] in (r.wing.roles.field, r.wing.roles.worn):
            r.cells[wx, 2, wz] = st('tinted_glass')
            done = True
    return done


def refiling_setpiece(r):
    bs = bays(r)
    for i, b in enumerate(bs[:3]):
        if i == 2:
            slit(r, b)
        elif not (cell_front(r, b) if i == 0 else card_index(r, b)):
            continue


REFILING = Roles(field=st('black_concrete'), trim=mod('backrooms_wallpaper'), structure=lambda a: st('gray_concrete'),
                 accent=st('gray_wool'), worn=st('black_terracotta'), rubble='smooth_stone_slab', shelf='smooth_stone_slab',
                 sconce=None, glow=None, props=[barrel(), st('bookshelf')], setpiece=refiling_setpiece)


# ---- extrude: the Unfiled Drawer --------------------------------------------------------------------------------

def folder_tabs(r):
    """Paper tabs standing off the walls above head height, each bay's a step higher or lower than the last."""
    if r.sy - 2 < 6:
        return
    for i, b in enumerate(bays(r)):
        y = 4 + i % 2 if r.sy - 2 >= 6 else 4
        r.put_all([(x, y, z, st('white_wool')) for x, z in bay_cells(b)])


def drawer_front(r, b, y0=1):
    """A bay closed by a spruce drawer front, an iron pull in the middle of it."""
    _, _, inward, _, p, q = b
    cs = bay_cells(b)
    cells = [(x, y, z, st('spruce_planks')) for x, z in cs for y in (y0, y0 + 1)]
    mx, mz = cs[len(cs) // 2]
    cells.append((mx + inward[0], y0 + 1, mz + inward[1], st('iron_trapdoor', facing=name_of(inward), half='bottom', open='true',
                                                        powered='false', waterlogged='false')))
    return r.put_all(cells)


def extrude_setpiece(r):
    folder_tabs(r)
    for b in bays(r, doorless=False)[:2]:
        drawer_front(r, b)


EXTRUDE = Roles(field=st('oak_planks'), trim=st('stripped_oak_wood', axis='y'), structure=lambda a: st('spruce_log', axis=a),
                accent=st('smooth_sandstone'), worn=st('birch_planks'), rubble='smooth_stone_slab', shelf='spruce_slab',
                sconce=None, glow=st('ochre_froglight', axis='y'), props=[barrel(), st('chiseled_bookshelf', facing='north')],
                lintel=st('gold_block'), setpiece=extrude_setpiece)


# ---- rigging: the Dome Footing's fly loft (phase C) -------------------------------------------------------------

def fence(axis):
    if axis == 'x':
        return st('dark_oak_fence', east='true', west='true', north='false', south='false', waterlogged='false')
    return st('dark_oak_fence', north='true', south='true', east='false', west='false', waterlogged='false')


def pin_rail(r, b):
    """A rail of dark oak across a bay at hand height, lines from every other pin up to the gridiron."""
    _, _, _, (ax, az), p, q = b
    axis = 'x' if ax else 'z'
    top = r.sy - 2
    cells = []
    for i, (x, z) in enumerate(bay_cells(b)):
        cells.append((x, 2, z, fence(axis)))
        if i % 2 == 0:
            for y in range(3, top + 1):
                if not r.free(x, y, z):
                    break
                cells.append((x, y, z, st('chain', axis='y')))
    return r.put_all(cells)


def paint_frame(r, b):
    """A backcloth stretched on the wall (white wool), a dark oak batten across its top and bottom."""
    _, _, _, (ax, az), p, q = b
    axis = 'x' if ax else 'z'
    hi = min(r.sy - 3, 6)
    if hi < 4:
        return False
    cells = []
    for x, z in bay_cells(b):
        cells.append((x, 1, z, st('dark_oak_log', axis=axis)))
        cells += [(x, y, z, st('white_wool')) for y in range(2, hi)]
        cells.append((x, hi, z, st('dark_oak_log', axis=axis)))
    return r.put_all(cells)


def sandbag_stack(r):
    def build(r, x, z, sx, sz):
        return [(x, 1, z, mod('sandbag')), (x, 2, z, mod('sandbag')), (x + sx, 1, z, barrel()),
                (x, 1, z + sz, mod('sandbag')), (x + sx, 1, z + sz, mod('sandbag'))]
    return try_corners(r, build)


def rigging_setpiece(r):
    bs = bays(r)
    if bs:
        pin_rail(r, bs[0])
    if len(bs) > 1:
        paint_frame(r, bs[1])
    sandbag_stack(r)


RIGGING = Roles(field=st('stone_bricks'), trim=st('polished_andesite'), structure=lambda a: st('dark_oak_log', axis=a),
                accent=st('spruce_planks'), worn=st('cracked_stone_bricks'), rubble='stone_brick_slab', shelf='spruce_slab',
                sconce=None, glow=st('ochre_froglight', axis='y'), props=[barrel(), mod('sandbag')], setpiece=rigging_setpiece)


# ---- each guardian's own arena dressing (phase C) ---------------------------------------------------------------
# Hard constraint 4: nothing new stands on the floor in an arena's middle two thirds, and nothing makes a ledge a
# walking guardian can't reach. So floor pieces keep to the outer band, and anything over the middle hangs high.

def outer(r, x, z):
    """True outside the middle two thirds of the room's floor."""
    return not (r.sx // 6 <= x < r.sx - r.sx // 6 and r.sz // 6 <= z < r.sz - r.sz // 6)


def floor_y(r, x, z):
    y = 1
    while y < r.sy - 2 and r.cells[x, y, z] != AIR:
        y += 1
    return y


def hang_weights(r, block, every=6, low=5):
    """Weights on chains from the ceiling over the outer band, their bottoms `low` or more over the floor below."""
    top = r.sy - 2
    for x in range(2, r.sx - 2, every):
        for z in range(2, r.sz - 2, every):
            if not outer(r, x, z):
                continue
            ceil = top
            while ceil > 1 and r.cells[x, ceil, z] != AIR:
                ceil -= 1
            bottom = max(floor_y(r, x, z) + low, ceil - 3)
            if bottom >= ceil:
                continue
            r.put_all([(x, y, z, st('chain', axis='y')) for y in range(bottom + 1, ceil + 1)] + [(x, bottom, z, block)])


def flyman_arena(r):
    """The Flyman's: sandbags flown out over the edges of the floor, where it drops them."""
    hang_weights(r, mod('sandbag'))


def gallery(r):
    """The height an arena's walls start at: its floor, or the gallery round a sunken one."""
    return floor_y(r, 1, r.sz // 2 - 3)


def clerk_arena(r):
    """The Clerk's: lockers of confiscated kit all round the walls, barrels behind iron bars."""
    y0 = gallery(r)
    for b in bays(r, base=y0):
        cells = [(x, y, z, barrel(name_of(b[2]))) for x, z in bay_cells(b, 1) for y in (y0, y0 + 1)]
        cells += [(x, y, z, st('iron_bars')) for x, z in bay_cells(b, 2) for y in (y0, y0 + 1, y0 + 2)]
        if r.put_all(cells):
            bars_join(r, cells)


def pipefitter_arena(r):
    """The Pipefitter's: an outlet in every run of wall, a grate glowing at its foot, its pipe up to the main."""
    top, y0 = r.sy - 2, gallery(r)
    for b in bays(r, base=y0):
        _, at, inward, _, p, q = b
        a = (p + q) // 2
        wx, wz = at(a)
        x, z = wx + inward[0], wz + inward[1]
        cells = [(x, y0, z, st('iron_bars'))] + [(x, y, z, st('basalt', axis='y')) for y in range(y0 + 1, top + 1) if r.free(x, y, z)]
        if r.put_all(cells):
            bars_join(r, cells[:1])
            if r.cells[wx, y0, wz] in (r.wing.roles.trim, r.wing.roles.field, r.wing.roles.worn):
                r.cells[wx, y0, wz] = st('magma_block')    # a hot outlet behind the grate (still solid wall)


def weaver_arena(r):
    """The Weaver's: strands strung wall to wall high over the floor, a third and two thirds across each way."""
    y = r.sy - 4
    for x in (r.sx // 3, r.sx - 1 - r.sx // 3):
        for z in range(1, r.sz - 1):
            r.put(x, y, z, st('chain', axis='z'))
    for z in (r.sz // 3, r.sz - 1 - r.sz // 3):
        for x in range(1, r.sx - 1):
            r.put(x, y, z, st('chain', axis='x'))


def diver_arena(r):
    """The Diver's: shot weights hung on chains round the edge, the depth it drops from."""
    hang_weights(r, st('iron_block'), every=5)


def prototype_arena(r):
    """The Prototype's: plates it has shed lie about the edges of the floor."""
    rng = r.rng
    spots = sorted((x, z) for x in range(1, r.sx - 1) for z in range(1, r.sz - 1) if outer(r, x, z))
    rng.shuffle(spots)
    n = 0
    for x, z in spots:
        if n >= 14:
            break
        y = floor_y(r, x, z)
        if r.put(x, y, z, st('iron_trapdoor', facing=rng.choice(['north', 'east', 'south', 'west']), half='bottom',
                             open='false', powered='false', waterlogged='false')):
            n += 1


def works_clerk_arena(r):
    """The Clerk of Works's: the floor ruled into the three-by-three squares it files out."""
    f = r.wing.floor
    for x in range(1, r.sx - 1):
        for z in range(1, r.sz - 1):
            if (x % 3 == 0 or z % 3 == 0) and r.cells[x, 0, z] == f:
                r.cells[x, 0, z] = st('gray_concrete')


def drawer_arena(r):
    """The Unfiled Drawer's: every run of wall a drawer front, the walls that punch."""
    y0 = gallery(r)
    for b in bays(r, base=y0):
        drawer_front(r, b, y0)


BALLAST.arena, PIPEWORK.arena, ABLATIVE.arena = diver_arena, pipefitter_arena, prototype_arena
CONFISCATION.arena, REFILING.arena, EXTRUDE.arena, RIGGING.arena = clerk_arena, works_clerk_arena, drawer_arena, flyman_arena
