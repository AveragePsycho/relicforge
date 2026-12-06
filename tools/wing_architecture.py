#!/usr/bin/env python3
"""The Vault rooms' architecture kit (create-tier plan 03): what turns a wing room from a box of mixed blocks into a
place somebody built. Mixed into tools/gen_wing_rooms.py's Room; a wing with `roles` is dressed by it, the rest keep
their old random wall mix until they're converted.

Every block has a job, given by the wing's Roles:

  field      the wall face                      trim       base course, head-height band, cornice, copings
  structure  pilasters, beams, door frames      accent     floor runners and medallions only
  worn       the field's tired variant          rubble     slabs fallen from the ceiling
  shelf      niche sills and lintels            sconce     the light over every doorway
  glow       a medallion's centre

`Room.dress()` runs once the room's own function is done, in this order, each step writing only into air the room
left empty and never into a keep-clear zone (a 3 wide, 3 tall way from every socket to the room's middle; two blocks
in front of every puzzle piece, element, ladder and door):

  walls()       courses instead of noise; no randomness
  threshold()   jambs and a lintel one block inside every socket that isn't secret, a sconce over it
  pilasters()   a one-deep pier of structure every four blocks, floor to cornice (rooms 9 or more across)
  ceiling(kind) flat | beamed | stepped | coffered | trussed, by the room's size
  floor(kind)   plain | border | runner | inlay; the runner shows the main way through without a word
  setpiece()    the suite's own object, one or two a room 11 or more across (the wing's `setpiece` function)
  niches()      a sill and a lintel in every other bay of a wall with no socket; one prop on the sill
  lights()      the room's own lamps, moved onto the new beams and out of the ways through; fewer of them
  wear()        the only randomness: a few worn field blocks, a fallen ceiling block or two, cobwebs in corners
  check()       fails loudly if any socket lost its opening or its way to the middle, or the shell has a hole

Small rooms (under 9 across) get walls, a border floor, their lamps and wear only: nothing to crowd them.
"""
from gen_fly_loft_rooms import st, AIR

MASS = ('relicforge:__mass__', ())     # the generator's own stand-in for "wall here"; never written to a file

DIRS = {'north': (0, -1), 'south': (0, 1), 'east': (1, 0), 'west': (-1, 0)}
# Blocks a player has to reach or read: nothing new is built in front of them.
ELEMENTS = {'ladder', 'chest', 'trapped_chest', 'barrel', 'lantern', 'crafting_table', 'water_cauldron', 'cauldron', 'anvil',
            'scaffolding', 'iron_door', 'jigsaw', 'lever', 'stone_button'}
# What a player can pass through on a way in (a socket's way to the middle may hold these).
PASSABLE = {'minecraft:air', 'minecraft:ladder', 'minecraft:scaffolding'}


class Roles:
    def __init__(self, field, trim, structure, accent, worn, rubble, shelf, sconce, glow, props, setpiece=None, rooms=None,
                 lamp=None, border=None, lintel=None, kinds=None, wear=0.06, arena=None):
        self.field, self.trim, self.accent, self.worn, self.props = field, trim, accent, worn, props
        self.glow = glow or accent            # a medallion's centre
        self.lamp = lamp or st('lantern', hanging='true', waterlogged='false')   # what hangs on a lamp's chain
        self.border = border                  # (x, z, room) -> state for the floor's border ring, or None for structure
        self.lintel = lintel                  # the state in the middle of every door's lintel, or None for structure
        self.kinds = kinds                    # (room, kinds dict) -> None, to change a room's ceiling/floor kinds
        self.wear = wear                      # the share of field blocks worn
        self.arena = arena                    # (room) -> None: the guardian's own dressing in the wing's arenas
        self.structure = structure            # axis ('x' | 'y' | 'z') -> state
        self.rubble, self.shelf = rubble, shelf  # slab block names
        self.sconce = sconce                  # facing -> state, or None for no light over the doors
        self.setpiece = setpiece              # (room) -> None
        self.rooms = rooms or {}              # room name -> {'ceiling': ..., 'floor': ...} overrides


# Relicforge blocks that are only building material, not something to reach or read.
BUILDING = {'relicforge:backrooms_wallpaper', 'relicforge:backrooms_carpet', 'relicforge:backrooms_ceiling',
            'relicforge:fluorescent_panel'}


def element(s):
    n = s[0]
    if n == MASS[0] or n in BUILDING:
        return False
    if n.startswith('relicforge:'):
        return True
    return n.replace('minecraft:', '') in ELEMENTS


def slab(name, kind):
    return st(name, type=kind, waterlogged='false')


def bays(n):
    """Pier positions along a wall n long (shell included): every 4 from the middle, the corners when there's room."""
    c = n // 2
    ps = {p for p in range(1, n - 1) if (p - c) % 4 == 2}
    for corner in (1, n - 2):
        if all(abs(corner - p) >= 3 for p in ps):
            ps.add(corner)
    return sorted(ps)


class Architecture:
    """Mixed into a wing Room (needs sx, sy, sz, cells, sockets, rng, wing, set)."""

    # ---- setup ----------------------------------------------------------------------------------------------

    def interior(self, x, z):
        return 1 <= x <= self.sx - 2 and 1 <= z <= self.sz - 2

    def shell(self, x, y, z):
        return x in (0, self.sx - 1) or z in (0, self.sz - 1) or y in (0, self.sy - 1)

    def walls_of(self):
        """(name, wall-cell for along a, inward step, along step, length) for the four walls."""
        sx, sz = self.sx, self.sz
        return [('north', lambda a: (a, 0), (0, 1), (1, 0), sx), ('south', lambda a: (a, sz - 1), (0, -1), (1, 0), sx),
                ('west', lambda a: (0, a), (1, 0), (0, 1), sz), ('east', lambda a: (sx - 1, a), (-1, 0), (0, 1), sz)]

    def socket_walls(self):
        """wall name -> [(along, y, tag)] for the room's horizontal sockets."""
        out = {'north': [], 'south': [], 'west': [], 'east': []}
        for (x, y, z), (f, tag) in self.sockets.items():
            if f in out:
                out[f].append((x if f in ('north', 'south') else z, y, tag))
        return out

    def ways(self):
        """Each socket's way to the room's middle: its 3 x 3 opening carried straight in."""
        out = {}
        for (x, y, z), (f, tag) in sorted(self.sockets.items()):
            if f not in DIRS:
                continue
            dx, dz = DIRS[f]
            ix, iz = -dx, -dz
            ax, az = (1, 0) if f in ('north', 'south') else (0, 1)
            steps = abs((self.sz // 2 - z) if dz else (self.sx // 2 - x))
            cells = []
            for d in range(1, max(steps, 2) + 1):
                for a in (-1, 0, 1):
                    for h in range(3):
                        cx, cz = x + ix * d + ax * a, z + iz * d + az * a
                        if self.interior(cx, cz) and y + h < self.sy - 1:
                            cells.append((cx, y + h, cz))
            out[x, y, z] = cells
        return out

    def keep_clear(self):
        keep = set()
        for cells in self.ways().values():
            keep.update(cells)
        for (x, y, z), s in self.cells.items():
            if not element(s) or s[0] == 'minecraft:jigsaw':   # (a socket's own way is kept above)
                continue
            props = dict(s[1])
            f = props.get('facing')
            if f in DIRS:
                dx, dz = DIRS[f]
                for d in (1, 2):
                    for h in (0, 1):
                        keep.add((x + dx * d, y + h, z + dz * d))
            else:
                for dx in range(-2, 3):
                    for dz in range(-2, 3):
                        for h in (0, 1, 2):
                            keep.add((x + dx, y + h, z + dz))
        return keep

    def free(self, x, y, z):
        return (x, y, z) in self.cells and self.cells[x, y, z] == AIR and (x, y, z) not in self.keep \
            and not self.shell(x, y, z)

    def put(self, x, y, z, s):
        """Sets a cell if it's free; True if it did."""
        if self.free(x, y, z):
            self.cells[x, y, z] = s
            return True
        return False

    def put_all(self, cells):
        """Sets every (x, y, z, state) or none of them."""
        if all(self.free(x, y, z) for x, y, z, _ in cells):
            for x, y, z, s in cells:
                self.cells[x, y, z] = s
            return True
        return False

    # ---- the kit --------------------------------------------------------------------------------------------

    def walls(self):
        R, top = self.wing.roles, self.sy - 2
        band = 3 if top - 3 >= 4 else None    # a head-height band only where the wall is tall enough to need one
        for (x, y, z), s in list(self.cells.items()):
            if s != MASS:
                continue
            if self.shell(x, y, z):
                trim = y == 1 or y == top or y == band
                if y in (0, self.sy - 1):
                    trim = False
                self.cells[x, y, z] = R.trim if trim else R.field
            else:   # a mass inside the room (a bank, a step): field with a trim coping on top
                above = self.cells.get((x, y + 1, z))
                self.cells[x, y, z] = R.field if above == MASS else R.trim

    def threshold(self, sconces=True):
        R = self.wing.roles
        for (x, y, z), (f, tag) in sorted(self.sockets.items()):
            if f not in DIRS or tag == 'secret':
                continue
            dx, dz = DIRS[f]
            ix, iz = -dx, -dz
            ax, az = (1, 0) if f in ('north', 'south') else (0, 1)
            axis = 'x' if ax else 'z'
            bx, bz = x + ix, z + iz
            for side in (-2, 2):
                jx, jz = bx + ax * side, bz + az * side
                if not self.interior(jx, jz):
                    continue
                col = [(jx, h, jz, R.structure('y')) for h in range(y, y + 3)]
                h = y - 1
                while h >= 1 and self.free(jx, h, jz):    # carry the jamb down to something to stand on
                    col.append((jx, h, jz, R.structure('y')))
                    h -= 1
                self.put_all(col)
            if y + 3 <= self.sy - 2:
                for a in range(-2, 3):
                    lx, lz = bx + ax * a, bz + az * a
                    if self.interior(lx, lz):
                        self.put(lx, y + 3, lz, R.lintel if a == 0 and R.lintel else R.structure(axis))
                if sconces and R.sconce:
                    self.put(x + 2 * ix, y + 3, z + 2 * iz, R.sconce(_name((ix, iz))))

    def pilasters(self):
        R, top = self.wing.roles, self.sy - 2
        built = {}
        doors = self.socket_walls()
        for name, at, (ix, iz), _, n in self.walls_of():
            built[name] = []
            if n < 9:
                continue
            for p in bays(n):
                if any(abs(p - a) <= 1 for a, _, _ in doors[name]):
                    continue
                wx, wz = at(p)
                x, z = wx + ix, wz + iz
                starts = [1] + [y for y in range(2, top) if self.cells.get((x, y - 1, z)) == self.wing.floor]
                frame = {R.structure(a) for a in 'xyz'}
                for y0 in starts:
                    col, y = [], y0
                    while y <= top and (self.cells[x, y, z] in frame or self.cells[x, y, z] == AIR and (x, y, z) not in self.keep):
                        if self.cells[x, y, z] == AIR:     # (through a door frame's jamb and lintel)
                            col.append((x, y, z, R.structure('y')))
                        y += 1
                    stop = self.cells.get((x, y, z))
                    ok = y > top or (stop is not None and stop != AIR and not element(stop) and (x, y, z) not in self.keep)
                    if ok and y - y0 >= 3 and self.put_all(col):
                        built[name].append(p)
                        break
        self.piers = built

    def ceiling(self, kind):
        R, top = self.wing.roles, self.sy - 2
        lx = [p for p in bays(self.sx) if 2 <= p <= self.sx - 3]
        lz = [p for p in bays(self.sz) if 2 <= p <= self.sz - 3]
        self.crossings = []
        if kind == 'coffered':
            for x in lx:
                for z in range(1, self.sz - 1):
                    self.put(x, top, z, R.structure('y' if z in lz else 'z'))
            for z in lz:
                for x in range(1, self.sx - 1):
                    self.put(x, top, z, R.structure('x'))
            self.crossings = [(x, z) for x in lx for z in lz]
        elif kind == 'stepped':
            w = 2 if min(self.sx, self.sz) >= 13 else 1
            for x in range(1, self.sx - 1):
                for z in range(1, self.sz - 1):
                    if min(x, z, self.sx - 1 - x, self.sz - 1 - z) <= w:
                        self.put(x, top, z, R.field)
        elif kind in ('trussed', 'beamed'):
            long_x = self.sx >= self.sz
            for p in (lx if long_x else lz):
                for q in range(1, (self.sz if long_x else self.sx) - 1):
                    x, z = (p, q) if long_x else (q, p)
                    self.put(x, top, z, R.structure('z' if long_x else 'x'))
            mid = self.sz // 2 if long_x else self.sx // 2
            if kind == 'trussed':
                for q in range(1, (self.sx if long_x else self.sz) - 1):   # the ridge along the length
                    x, z = (q, mid) if long_x else (mid, q)
                    self.put(x, top, z, R.structure('x' if long_x else 'z'))
            self.crossings = [((p, mid) if long_x else (mid, p)) for p in (lx if long_x else lz)]

    def floor(self, kind):
        R, f = self.wing.roles, self.wing.floor
        sx, sz = self.sx, self.sz

        def lay(x, z, s):
            if self.interior(x, z) and self.cells[x, 0, z] in (f,) + tuple(self.laid):
                self.cells[x, 0, z] = s
        self.laid = set()
        if kind in ('border', 'runner', 'inlay'):
            for x in range(1, sx - 1):
                for z in range(1, sz - 1):
                    ex, ez = x in (1, sx - 2), z in (1, sz - 2)
                    if ex or ez:
                        s = R.border(x, z, self) if R.border else R.structure('y' if ex and ez else 'z' if ex else 'x')
                        lay(x, z, s)
                        self.laid.add(s)
        if kind == 'runner':
            for (x, y, z), (fc, tag) in sorted(self.sockets.items()):
                if tag != 'main' or y != 1 or fc not in DIRS:
                    continue
                dx, dz = DIRS[fc]
                ix, iz = -dx, -dz
                ax, az = (1, 0) if fc in ('north', 'south') else (0, 1)
                steps = abs((sz // 2 - z) if dz else (sx // 2 - x))
                for d in range(1, steps + 2):
                    for a in (-1, 1):
                        s = R.structure('z' if dz else 'x')
                        lay(x + ix * d + ax * a, z + iz * d + az * a, s)
                        self.laid.add(s)
                for d in range(1, steps + 2):
                    lay(x + ix * d, z + iz * d, R.accent)
            self.laid.add(R.accent)
        if kind == 'inlay':
            cx, cz = sx // 2, sz // 2
            r = 2 if min(sx, sz) >= 13 else 1
            for x in range(cx - r, cx + r + 1):
                for z in range(cz - r, cz + r + 1):
                    edge = max(abs(x - cx), abs(z - cz)) == r
                    s = R.glow if (x, z) == (cx, cz) else (R.structure('y') if edge and r == 2 else R.accent)
                    if self.cells[x, 0, z] == f or self.cells[x, 0, z] in self.laid:
                        self.cells[x, 0, z] = s

    def niches(self):
        R = self.wing.roles
        doors = self.socket_walls()
        i = 0
        for name, at, (ix, iz), (ax, az), n in self.walls_of():
            if doors[name] or len(self.piers.get(name, [])) < 2:
                continue
            ps = self.piers[name]
            for b, (p, q) in enumerate(zip(ps, ps[1:])):
                if b % 2 or q - p - 1 < 2:
                    continue
                cells = []
                for a in range(p + 1, q):
                    wx, wz = at(a)
                    x, z = wx + ix, wz + iz
                    cells += [(x, 1, z, slab(R.shelf, 'top')), (x, 3, z, slab(R.shelf, 'top'))]
                mx, mz = at((p + q) // 2)
                cells.append((mx + ix, 2, mz + iz, R.props[i % len(R.props)]))
                if all(self.free(x, 2, z) for x, _, z, _ in cells) and self.put_all(cells):
                    i += 1

    def lights(self):
        """The room's own lamps (asked for by lamp()), moved onto the beams and out of the ways; about one a 40 blocks."""
        cap = max(1, (self.sx - 2) * (self.sz - 2) // 40)
        placed = []
        taken = getattr(self, 'lit', [])
        for x, z, drop in self.lamps:
            if len(placed) >= cap:
                break
            if any(abs(x - a) <= 2 and abs(z - b) <= 2 for a, b in taken + placed):
                continue
            near = sorted((abs(cx - x) + abs(cz - z), cx, cz) for cx, cz in self.crossings
                          if abs(cx - x) + abs(cz - z) <= 4) if self.crossings else []
            spots = [(cx, cz) for _, cx, cz in near] + [(cx, cz) for _, cx, cz in sorted(
                (abs(a) + abs(b), x + a, z + b) for a in range(-3, 4) for b in range(-3, 4))]
            for cx, cz in spots:
                if self.hang(cx, cz, drop):
                    placed.append((cx, cz))
                    break

    def hang(self, x, z, drop):
        if not self.interior(x, z):
            return False
        if not self.wing.hang:      # a wing lit by ceiling panels: set one into the ceiling, clear of the beams
            if self.cells[x, self.sy - 2, z] == AIR and self.cells[x, self.sy - 1, z] == self.wing.ceiling:
                self.cells[x, self.sy - 1, z] = self.wing.light
                return True
            return False
        y = self.sy - 2
        while y > 1 and self.cells[x, y, z] != AIR and not element(self.cells[x, y, z]):   # under a beam
            y -= 1
        bottom = self.sy - 2 - drop
        if bottom >= y or bottom < 2:
            bottom = y - 1
        cells = [(x, h, z, st('chain', axis='y')) for h in range(bottom + 1, y + 1)]
        cells.append((x, bottom, z, self.wing.roles.lamp))
        return bottom >= 2 and self.put_all(cells)

    def wear(self, amount=0.06):
        R, rng, top = self.wing.roles, self.rng, self.sy - 2
        field = sorted(k for k, s in self.cells.items() if s == R.field and 1 <= k[1] <= top)
        for k in field:
            if rng.random() < amount:
                self.cells[k] = R.worn
        spots = sorted((x, z) for x in range(1, self.sx - 1) for z in range(1, self.sz - 1)
                       if 1 <= min(x - 1, z - 1, self.sx - 2 - x, self.sz - 2 - z) <= 1)
        rng.shuffle(spots)
        fell = 0
        want = 1 + (rng.random() < 0.5)
        for x, z in spots:
            if fell >= want:
                break
            if self.cells[x, self.sy - 1, z] == self.wing.ceiling and self.cells[x, 1, z] == AIR \
                    and self.cells[x, 2, z] == AIR and self.put(x, 1, z, slab(R.rubble, 'bottom')):
                self.cells[x, self.sy - 1, z] = R.worn
                fell += 1
        corners = [(1, 1), (self.sx - 2, 1), (1, self.sz - 2), (self.sx - 2, self.sz - 2)]
        rng.shuffle(corners)
        webs = 0
        for x, z in corners:
            if webs < 2 and self.put(x, top, z, st('cobweb')):
                webs += 1

    # ---- the whole pass --------------------------------------------------------------------------------------

    def kinds(self):
        small = min(self.sx, self.sz) < 9
        arena = self.name.startswith('arena')
        mains = [k for k, (f, t) in self.sockets.items() if t == 'main' and k[1] == 1]
        if small:
            ceiling, floor = 'flat', 'border'
        else:
            m = min(self.sx, self.sz)
            ceiling = 'trussed' if self.sy >= 11 and m >= 11 else 'coffered' if m >= 13 else 'stepped' if m >= 11 else 'beamed'
            floor = 'inlay' if arena else 'runner' if len(mains) >= 2 else 'inlay' if min(self.sx, self.sz) >= 11 else 'border'
        k = {'ceiling': ceiling, 'floor': floor, 'small': small, 'arena': arena, 'sconces': not self.name.startswith('puzzle_lamps')}
        if self.wing.roles.kinds:
            self.wing.roles.kinds(self, k)
        k.update(self.wing.roles.rooms.get(self.name, {}))
        return k

    def dress(self):
        k = self.kinds()
        self.before = dict(self.cells)
        self.keep = self.keep_clear()
        self.piers, self.crossings, self.lit = {}, [], []
        self.walls()
        if not k['small']:
            self.threshold(k['sconces'])
            self.pilasters()
        self.ceiling(k['ceiling'])
        self.floor(k['floor'])
        if not k['small'] and min(self.sx, self.sz) >= 11 and self.wing.roles.setpiece:
            self.wing.roles.setpiece(self)
        if k['arena'] and self.wing.roles.arena:
            self.wing.roles.arena(self)
        if not k['small'] and not k['arena']:
            self.niches()
        self.lights()
        self.wear(self.wing.roles.wear)
        self.check()

    def check(self):
        bad = [k for k, s in self.cells.items() if s == MASS]
        assert not bad, '%s: wall stand-ins left at %s' % (self.name, bad[:3])
        holes = [k for k, s in self.cells.items() if self.shell(*k) and s == AIR]
        assert not holes, '%s: the shell has holes at %s' % (self.name, holes[:3])
        for (x, y, z), (f, tag) in self.sockets.items():
            assert self.cells[x, y, z][0] == 'minecraft:jigsaw', (self.name, x, y, z)
            if f not in DIRS:
                continue
            ax, az = (1, 0) if f in ('north', 'south') else (0, 1)
            for a in (-1, 0, 1):
                for h in range(3):
                    c = (x + ax * a, y + h, z + az * a)
                    assert self.shell(*c) and self.cells[c] != AIR and (not element(self.cells[c]) or c == (x, y, z)), \
                        '%s: socket %s lost its opening at %s (%s)' % (self.name, (x, y, z), c, self.cells.get(c))
        for s, cells in self.ways().items():
            for c in cells:
                if self.before[c][0] in PASSABLE:   # (a puzzle's own pieces may stand in a way: that's the puzzle)
                    assert self.cells[c][0] in PASSABLE, '%s: the way in from %s is shut at %s by %s' % (self.name, s, c, self.cells[c][0])


def _name(d):
    for n, v in DIRS.items():
        if v == d:
            return n
    raise ValueError(d)
