#!/usr/bin/env python3
"""The Fly Loft's room kit (Vault dungeons step 5): V1's wing in the Stacks, as vanilla structure files.

  data/relicforge/structures/withheld/rigging/<kind>_<name>.nbt

Each room is stone brick round a dark oak floor under a spruce ceiling, with catwalks, ladders, chains, lanterns and
sandbags; its sockets are jigsaw blocks named relicforge:door_3x3/<main|side|secret> in its outer wall, facing out
(the Stacks open them, gate them or wall them up). The files can be loaded with a structure block, changed in game
and saved back over these; this script is only their first draft. Puzzle pieces:

  puzzle_counterweight  two sandbags hang on chains over a three-block arbor; a pin rail on the catwalk at each side
                        lets one go. Two on the arbor fly out the flown doors the wing drops across its ways on.
  puzzle_flown          a pit between two ledges; a flown deck waits at the far side. The near ledge's hand line
                        calls it over; the line on the deck hauls it back across.

Deterministic. Run from the repo root:
    python3 tools/gen_fly_loft_rooms.py
"""
import gzip
import os
import random
import struct

OUT = os.path.join('src', 'main', 'resources', 'data', 'relicforge', 'structures', 'withheld', 'rigging')
DATA_VERSION = 3465   # 1.20.1
SOCKET = 'door_3x3'


# ---- NBT --------------------------------------------------------------------------------------------------------

class Int(int):
    pass


class NList(list):
    def __init__(self, kind, items=()):
        super().__init__(items)
        self.kind = kind


def _name(b, s):
    e = s.encode('utf-8')
    b += struct.pack('>H', len(e)) + e


def _kind(v):
    if isinstance(v, dict):
        return 10
    if isinstance(v, NList):
        return 9
    if isinstance(v, str):
        return 8
    if isinstance(v, int):
        return 3
    raise TypeError(type(v))


def _payload(b, v):
    k = _kind(v)
    if k == 10:
        for key, val in v.items():
            b.append(_kind(val))
            _name(b, key)
            _payload(b, val)
        b.append(0)
    elif k == 9:
        b.append(v.kind if v else 0)
        b += struct.pack('>i', len(v))
        for item in v:
            _payload(b, item)
    elif k == 8:
        _name(b, v)
    else:
        b += struct.pack('>i', v)


def nbt_bytes(root):
    b = bytearray([10])
    _name(b, '')
    _payload(b, root)
    return bytes(b)


# ---- rooms ------------------------------------------------------------------------------------------------------

AIR = ('minecraft:air', ())


def st(name, **props):
    return ('minecraft:' + name if ':' not in name else name, tuple(sorted(props.items())))


class Room:
    def __init__(self, name, sx, sy, sz, seed):
        self.name, self.sx, self.sy, self.sz = name, sx, sy, sz
        self.rng = random.Random(seed)
        self.cells = {}
        self.sockets = {}
        for x in range(sx):
            for y in range(sy):
                for z in range(sz):
                    shell = x in (0, sx - 1) or z in (0, sz - 1)
                    if y == 0:
                        self.cells[x, y, z] = st('dark_oak_planks') if not shell else self.brick()
                    elif y == sy - 1:
                        self.cells[x, y, z] = st('spruce_planks') if not shell else self.brick()
                    else:
                        self.cells[x, y, z] = self.brick() if shell else AIR

    def brick(self):
        r = self.rng.random()
        return st('cracked_stone_bricks') if r < 0.08 else st('mossy_stone_bricks') if r < 0.14 else st('stone_bricks')

    def set(self, x, y, z, s):
        assert 0 <= x < self.sx and 0 <= y < self.sy and 0 <= z < self.sz, (self.name, x, y, z)
        self.cells[x, y, z] = s

    def fill(self, x0, y0, z0, x1, y1, z1, s):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, s() if callable(s) else s)

    def socket(self, x, y, z, facing, tag):
        self.sockets[x, y, z] = (facing, tag)
        self.cells[x, y, z] = st('jigsaw', orientation=facing + '_up')

    def sides(self, n='main', e='side', s='main', w='side', y=1):
        """A socket in the middle of each wall (None for none)."""
        mx, mz = self.sx // 2, self.sz // 2
        if n:
            self.socket(mx, y, 0, 'north', n)
        if e:
            self.socket(self.sx - 1, y, mz, 'east', e)
        if s:
            self.socket(mx, y, self.sz - 1, 'south', s)
        if w:
            self.socket(0, y, mz, 'west', w)

    def chain(self, x, z, top, bottom, lantern=False):
        """A chain down from the ceiling (or {@code top}) to {@code bottom}, a lantern on its end."""
        for y in range(bottom, top + 1):
            self.set(x, y, z, st('chain', axis='y'))
        if lantern:
            self.set(x, bottom - 1, z, st('lantern', hanging='true'))

    def ladder(self, x, z, y0, y1, facing):
        for y in range(y0, y1 + 1):
            self.set(x, y, z, st('ladder', facing=facing))

    def ring(self, y, inset, s):
        """A catwalk ring one wide, {@code inset} in from the walls."""
        for x in range(inset, self.sx - inset):
            for z in range(inset, self.sz - inset):
                if x in (inset, self.sx - 1 - inset) or z in (inset, self.sz - 1 - inset):
                    self.set(x, y, z, s)

    def write(self):
        palette, index = [], {}
        blocks = NList(10)
        for (x, y, z), s in sorted(self.cells.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
            if s not in index:
                index[s] = len(palette)
                entry = {'Name': s[0]}
                if s[1]:
                    entry['Properties'] = {k: v for k, v in s[1]}
                palette.append(entry)
            block = {'pos': NList(3, [Int(x), Int(y), Int(z)]), 'state': Int(index[s])}
            if (x, y, z) in self.sockets:
                block['nbt'] = {'id': 'minecraft:jigsaw', 'name': 'relicforge:%s/%s' % (SOCKET, self.sockets[x, y, z][1]),
                                'target': 'minecraft:empty', 'pool': 'minecraft:empty', 'final_state': 'minecraft:air',
                                'joint': 'rollable'}
            blocks.append(block)
        root = {'DataVersion': Int(DATA_VERSION), 'size': NList(3, [Int(self.sx), Int(self.sy), Int(self.sz)]),
                'palette': NList(10, palette), 'blocks': blocks, 'entities': NList(10)}
        with open(os.path.join(OUT, self.name + '.nbt'), 'wb') as f:
            f.write(gzip.compress(nbt_bytes(root), mtime=0))


SANDBAG = st('relicforge:sandbag')
PLANK = st('spruce_planks')
DECK = st('relicforge:fly_deck', axis='z')


def barrel():
    return st('barrel', facing='up', open='false')


# ---- the kit ----------------------------------------------------------------------------------------------------

def entry():
    r = Room('entry_loading_dock', 11, 9, 11, 1)
    r.sides('main', 'side', 'main', 'side')
    # The way back out, beside the north door.
    r.set(2, 1, 0, st('relicforge:vault_door', facing='south', half='lower', open='false'))
    r.set(2, 2, 0, st('relicforge:vault_door', facing='south', half='upper', open='false'))
    for x, y, z in ((1, 1, 1), (1, 2, 1), (1, 1, 2), (9, 1, 9), (8, 1, 9), (9, 2, 9)):
        r.set(x, y, z, SANDBAG)
    r.set(9, 1, 1, barrel())
    r.set(9, 2, 1, barrel())
    r.set(1, 1, 9, barrel())
    r.chain(3, 3, 7, 5, lantern=True)
    r.chain(7, 7, 7, 6, lantern=True)
    r.chain(7, 3, 7, 3)
    r.chain(3, 7, 7, 4)
    return r


def shaft():
    r = Room('junction_fly_shaft', 9, 22, 9, 2)
    r.sides('main', 'side', 'main', None)
    r.socket(0, 12, 4, 'west', 'side')
    r.ring(11, 1, PLANK)
    r.ladder(1, 2, 1, 11, 'east')
    r.chain(4, 4, 20, 14, lantern=True)
    r.chain(2, 6, 20, 16, lantern=True)
    r.chain(6, 2, 20, 17)
    r.set(6, 16, 2, SANDBAG)
    r.fill(1, 19, 3, 7, 19, 3, st('spruce_slab', type='top', waterlogged='false'))
    r.fill(1, 19, 5, 7, 19, 5, st('spruce_slab', type='top', waterlogged='false'))
    r.set(7, 1, 7, barrel())
    return r


def gallery():
    r = Room('junction_catwalk_gallery', 15, 12, 7, 3)
    r.socket(0, 6, 3, 'west', 'main')
    r.socket(14, 6, 3, 'east', 'main')
    r.socket(7, 1, 0, 'north', 'side')
    r.socket(7, 6, 6, 'south', 'side')
    r.fill(1, 5, 2, 13, 5, 4, PLANK)
    r.fill(6, 5, 5, 8, 5, 5, PLANK)
    r.ladder(12, 1, 1, 5, 'south')
    for x in (2, 5, 10):
        r.set(x, 1, 5, SANDBAG)
    r.set(3, 1, 1, barrel())
    r.chain(4, 3, 10, 9, lantern=True)
    r.chain(10, 3, 10, 9, lantern=True)
    r.chain(7, 1, 10, 7)
    return r


def counterweight():
    r = Room('puzzle_counterweight', 11, 16, 11, 4)
    r.sides('main', 'side', 'main', None)
    r.socket(0, 9, 5, 'west', 'side')
    r.ring(8, 1, PLANK)
    r.ladder(2, 1, 1, 8, 'south')
    # The arbor on the floor, its two sandbags hung over it.
    for x in (4, 5, 6):
        r.set(x, 1, 5, st('relicforge:arbor', need='2'))
    for x in (4, 6):
        r.chain(x, 5, 14, 10)
        r.set(x, 9, 5, SANDBAG)
    r.set(1, 9, 2, st('relicforge:pin_rail', facing='east', triggered='false'))
    r.set(9, 9, 8, st('relicforge:pin_rail', facing='west', triggered='false'))
    r.chain(2, 8, 14, 13, lantern=True)
    r.chain(8, 2, 14, 13, lantern=True)
    r.set(9, 1, 1, st('lantern', hanging='false'))
    r.set(1, 1, 9, st('lantern', hanging='false'))
    return r


def flown():
    r = Room('puzzle_flown', 9, 14, 17, 5)
    # Ledges at each end, the pit between.
    r.fill(1, 1, 1, 7, 6, 3, r.brick)
    r.fill(1, 1, 13, 7, 6, 15, r.brick)
    r.socket(4, 7, 0, 'north', 'main')
    r.socket(4, 7, 16, 'south', 'main')
    r.socket(8, 7, 14, 'east', 'side')
    r.socket(0, 1, 8, 'west', 'side')
    # The deck waits on the far side; a line on it hauls it, one on each ledge calls it.
    r.fill(3, 6, 10, 5, 6, 12, DECK)
    r.set(3, 7, 12, st('relicforge:hand_line', facing='north'))
    r.set(1, 7, 3, st('relicforge:hand_line', facing='south'))
    r.set(7, 7, 13, st('relicforge:hand_line', facing='north'))
    r.ladder(6, 4, 1, 6, 'south')
    for x, z in ((2, 6), (6, 9), (2, 10)):
        r.chain(x, z, 12, 10)
    r.chain(4, 8, 12, 11, lantern=True)
    r.set(7, 7, 1, st('lantern', hanging='false'))
    r.set(1, 7, 15, st('lantern', hanging='false'))
    for x, z in ((2, 7), (5, 5), (6, 11)):
        r.set(x, 1, z, SANDBAG)
    return r


def key():
    r = Room('key_prop_loft', 7, 9, 7, 6)
    r.sides('main', 'side', 'side', 'side')
    r.fill(1, 4, 5, 5, 4, 5, st('spruce_slab', type='top', waterlogged='false'))
    r.set(1, 5, 5, barrel())
    r.set(5, 5, 5, SANDBAG)
    r.set(1, 1, 1, barrel())
    r.set(5, 1, 1, SANDBAG)
    r.chain(3, 3, 7, 6, lantern=True)
    return r


def lock():
    r = Room('lock_rail_gate', 9, 8, 9, 7)
    r.sides('main', 'side', 'main', 'side')
    r.chain(2, 2, 6, 4, lantern=True)
    r.chain(6, 6, 6, 4, lantern=True)
    r.set(1, 1, 7, barrel())
    r.set(7, 1, 1, SANDBAG)
    r.set(7, 2, 1, SANDBAG)
    return r


def rest():
    r = Room('rest_green_room', 9, 6, 7, 8)
    r.sides('main', 'side', 'side', 'side')
    r.set(1, 1, 1, barrel())
    r.set(2, 1, 1, barrel())
    r.set(7, 1, 1, st('relicforge:staff_kettle', cups='4'))
    r.set(7, 1, 5, st('crafting_table'))
    r.set(1, 1, 5, st('lantern', hanging='false'))
    r.chain(4, 3, 4, 4, lantern=True)
    return r


def conservator():
    r = Room('conservator_gridiron', 9, 8, 9, 9)
    r.sides('main', 'side', 'side', 'side')
    r.fill(1, 0, 1, 7, 0, 7, st('stone_bricks'))
    for x, z in ((1, 1), (7, 1), (1, 7), (7, 7)):
        r.chain(x, z, 6, 1)
    r.chain(2, 4, 6, 5, lantern=True)
    r.chain(6, 4, 6, 5, lantern=True)
    return r


def font():
    r = Room('font_well', 7, 7, 7, 10)
    r.sides('main', 'side', 'side', 'side')
    r.chain(1, 1, 5, 4, lantern=True)
    r.set(5, 1, 5, SANDBAG)
    return r


def arena():
    r = Room('arena_stage', 25, 18, 25, 11)
    r.sides('main', 'side', 'main', 'side')
    # The stage across the south half, steps up its front.
    r.fill(3, 1, 16, 21, 1, 22, PLANK)
    r.fill(3, 1, 15, 21, 1, 15, st('spruce_slab', type='bottom', waterlogged='false'))
    r.ring(10, 1, PLANK)
    r.ladder(1, 6, 1, 10, 'east')
    r.ladder(23, 18, 1, 10, 'west')
    # Fly bars across the loft, lines and lanterns down from them.
    for z in (8, 16):
        r.fill(2, 14, z, 22, 14, z, st('spruce_log', axis='x'))
        for x in (5, 12, 19):
            r.chain(x, z, 13, 11, lantern=True)
    for x, z in ((4, 4), (20, 4), (4, 20), (20, 20)):
        r.chain(x, z, 16, 15)
        r.set(x, 14, z, SANDBAG)
    for x, z in ((2, 2), (22, 2)):
        r.set(x, 1, z, st('lantern', hanging='false'))
    return r


def cabinet():
    r = Room('cabinet_prompt_corner', 7, 6, 7, 12)
    r.sides('main', 'side', 'side', 'side')
    r.chain(1, 5, 4, 4, lantern=True)
    r.set(5, 1, 1, barrel())
    return r


ROOMS = [entry, shaft, gallery, counterweight, flown, key, lock, rest, conservator, font, arena, cabinet]

if __name__ == '__main__':
    # Create-tier plan 03 phase C: written dressed by the architecture kit (tools/gen_wing_rooms2.loft_rooms).
    os.makedirs(OUT, exist_ok=True)
    import gen_wing_rooms2
    for r in gen_wing_rooms2.loft_rooms():
        r.write_to()
