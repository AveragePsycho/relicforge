"""The Vault entrances as master builds them (2026-12-10), ported to the preview World for the audit: same numbers as
withheld/rigging/DomeFooting, pipework/BlindMain, cradle/UnwovenKnot, ballast/Bathysphere."""
import math
import random


def _brick(r):
    k = r.randrange(10)
    return 'cracked_stone_bricks' if k == 0 else 'mossy_stone_bricks' if k == 1 else 'stone_bricks'


def dome_footing(w, x=0, z=0):
    HALF, DEPTH, TALL, DOWN, RIB, DIRT = 5, 11, 9, 12, 16, 3
    r = random.Random(1)
    gy = w.top(x, z)
    floor = gy - DOWN
    for dx in range(-HALF - 1, HALF + 2):
        for dz in range(0, DEPTH + 2):
            for dy in range(-1, TALL + 1):
                shell = dx in (-HALF - 1, HALF + 1) or dz in (0, DEPTH + 1) or dy in (-1, TALL)
                w.set((x + dx, floor + dy, z + 1 + dz), _brick(r) if shell else None)
    wz = z - 1
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for y in range(floor - 1, gy):
                edge = abs(dx) == 2 or abs(dz) == 2 or y == floor - 1
                p = (x + dx, y, wz + dz)
                if y >= gy - DIRT:
                    w.set(p, 'grass_block' if y == gy - 1 else 'dirt', **({'snowy': 'false'} if y == gy - 1 else {}))
                else:
                    w.set(p, _brick(r) if edge else None)
    for y in range(floor, gy - DIRT):
        w.set((x, y, wz - 1), 'ladder', facing='south')
    w.set((x, floor, z + 1), 'relicforge:vault_door', facing='north', half='lower', open='false')
    w.set((x, floor + 1, z + 1), 'relicforge:vault_door', facing='north', half='upper', open='false')
    zc, yc = z + 4 + RIB, gy - 5
    for step in range(81):
        th = math.radians(step * 0.9)
        rz, ry = round(zc - RIB * math.cos(th)), round(yc + RIB * math.sin(th))
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                p = (x + dx, ry + dy, rz)
                if p[1] <= floor + TALL and z + 1 <= p[2] <= z + DEPTH + 2 and p[1] >= floor - 1:
                    continue
                low = p[1] < gy + 2
                w.set(p, 'moss_block' if low and dy == 1 else _brick(r))
    for dx in range(-4, 5):
        for dz in range(0, 9):
            h = 2 - (abs(dx) + abs(dz - 4)) // 3
            for dy in range(h):
                p = (x + dx, gy + dy, z + 2 + dz)
                if w.air(p):
                    w.set(p, 'grass_block' if dy == h - 1 else 'dirt', **({'snowy': 'false'} if dy == h - 1 else {}))
    return (x, floor, z + 1)


def blind_main(w, x=0, z=0, gy=None):
    HALF = 7
    r = random.Random(2)
    gy = w.top(x, z) if gy is None else gy
    def field():
        k = r.randrange(6)
        return 'smooth_basalt' if k == 0 else 'basalt' if k < 3 else 'blackstone'
    for dx in range(-12, 13):
        for dz in range(-9, 10):
            if dx * dx / 144 + dz * dz / 81 > 1:
                continue
            if w.get((x + dx, gy - 1, z + dz)):
                w.set((x + dx, gy - 1, z + dz), field())
            for dy in range(5):
                if dy < 4 and abs(dz) <= 3 and abs(dx) <= HALF + 2:
                    w.set((x + dx, gy + dy, z + dz), None)
    for dx in range(-HALF, HALF + 1):
        for dz in range(-2, 3):
            for dy in range(-1, 4):
                shell = abs(dz) == 2 or dy in (-1, 3) or abs(dx) == HALF
                w.set((x + dx, gy + dy, z + dz),
                      ('relicforge:mainsteel_band' if dx % 4 == 0 and abs(dx) != HALF else 'relicforge:mainsteel_plate') if shell else None)
    for end in (-HALF, HALF):
        for dz in range(-3, 4):
            for dy in range(-2, 5):
                if abs(dz) == 3 or dy in (-2, 4):
                    w.set((x + end, gy + dy, z + dz), 'relicforge:mainsteel_band')
    w.set((x + 2, gy + 1, z + 3), 'relicforge:main_gauge', facing='south', level='4')
    w.set((x + HALF, gy, z), 'relicforge:vault_door', facing='east', half='lower', open='false')
    w.set((x + HALF, gy + 1, z), 'relicforge:vault_door', facing='east', half='upper', open='false')


def unwoven_knot(w, x, z, bottom):
    ROOM, TALL, HANG, RUN, SAG, LEDGE = 4, 6, 3, 22, 5, 5
    r = random.Random(3)
    top = bottom - HANG
    floor = top - TALL
    for y in range(floor - 4, bottom + 1):
        f = (y - (floor - 4)) / (bottom + 1 - (floor - 4))
        rad = 2 + (ROOM + 3) * math.sin(math.pi * min(1, f * 1.15)) + (3 if y >= bottom - 1 else 0)
        ri = math.ceil(rad)
        for dx in range(-ri, ri + 1):
            for dz in range(-ri, ri + 1):
                if dx * dx + dz * dz > rad * rad:
                    continue
                hollow = abs(dx) <= ROOM and abs(dz) <= ROOM and floor <= y < top
                if hollow:
                    w.set((x + dx, y, z + dz), None)
                elif w.air((x + dx, y, z + dz)):
                    w.set((x + dx, y, z + dz), 'end_stone_bricks')
    lx = x + ROOM + 1
    for dx in range(LEDGE + 1):
        for dz in (-1, 0, 1):
            w.set((lx + dx, floor - 1, z + dz), 'purpur_block')
    w.set((lx, floor, z), 'relicforge:vault_door', facing='east', half='lower', open='false')
    w.set((lx, floor + 1, z), 'relicforge:vault_door', facing='east', half='upper', open='false')
    sx = lx + LEDGE + 1
    ex = sx + RUN
    for i in range(RUN + 1):
        t = i / RUN
        y = floor - 1 - round(SAG * 4 * t * (1 - t))
        w.set((sx + i, y, z), 'relicforge:strand_binding' if i % 5 == 4 else 'relicforge:strand_bundle', axis='x', room='parkade',
              twist=str(i % 4))
    for dy in range(-1, 6):
        for dz in (-3, 3):
            w.set((ex + 1, floor - 1 + dy, z + dz), 'purpur_pillar', axis='y')
    for dz in range(-3, 4):
        w.set((ex + 1, floor + 5, z + dz), 'purpur_pillar', axis='z')
        w.set((ex + 1, floor - 2, z + dz), 'purpur_pillar', axis='z')
    for dy in (1, 3):
        for dz in range(-2, 3):
            w.set((ex + 1, floor - 1 + dy, z + dz), 'relicforge:strand_bundle', axis='z', room='parkade', twist='0')


def bathysphere(w, x, y, z):
    R, SLAB, ANCHOR = 6, 12, 16
    r = random.Random(4)
    for dx in range(-14, 15):
        for dz in range(-14, 15):
            for dy in range(-ANCHOR - 3, SLAB + 3):
                w.set((x + dx, y + dy, z + dz), None)   # cleared to water (drawn as nothing: the water is see-through)
    for dx in range(-12, 13):
        for dz in range(-12, 13):
            if dx * dx + dz * dz > 150 + r.randrange(30):
                continue
            crack = round(math.sin(dx * 0.4) * 1.5)
            if abs(dz - crack) <= 0 and abs(dx) < 11:
                continue
            w.set((x + dx, y + SLAB, z + dz), 'cracked_deepslate_tiles' if r.randrange(5) == 0 else 'deepslate_tiles')
            if r.randrange(3) > 0:
                w.set((x + dx, y + SLAB + 1, z + dz), 'relicforge:backrooms_carpet')
    for dx in range(-R, R + 1):
        for dz in range(-R, R + 1):
            for dy in range(-R, R + 1):
                d = math.sqrt(dx * dx + dy * dy + dz * dz)
                if d > R + 0.5:
                    continue
                if d > R - 0.5:
                    port = dy == 1 and (dx == 0 or dz == 0) and abs(dx) + abs(dz) >= R - 1
                    w.set((x + dx, y + dy, z + dz), 'glass' if port else 'relicforge:mainsteel_band' if dy == 0 else 'iron_block')
                elif dy < -1:
                    w.set((x + dx, y + dy, z + dz), 'iron_block')
    for dy in range(R + 1, ANCHOR):
        w.set((x - 1, y - dy, z), 'chain', axis='y')
        w.set((x + 1, y - dy, z), 'chain', axis='y')
    for dx in range(-3, 4):
        for dz in range(-2, 3):
            for dy in range(3):
                if abs(dx) + abs(dz) + dy <= 4:
                    w.set((x + dx, y - ANCHOR - dy, z + dz), 'polished_blackstone_bricks' if dy == 0 else 'blackstone')
    for dz in (-3, 3):
        for dx in range(-2, 3):
            w.set((x + dx, y + R, z + dz), 'relicforge:mainsteel_band')
    w.set((x + R, y - 1, z), 'relicforge:vault_door', facing='east', half='lower', open='false')
    w.set((x + R, y, z), 'relicforge:vault_door', facing='east', half='upper', open='false')
