#!/usr/bin/env python3
"""Writes the empty plots the in-game tests build in, structure files with a size and nothing else:
data/relicforge/structures/workshop_empty.nbt (9x7x9, gametest/WorkshopGameTests and friends) and testbench_empty.nbt
(64x16x72, gametest/TestbenchGameTests: core.testbench.TestbenchPlan's MAX_X/Y/Z)."""
import gzip
import struct

DIR = 'src/main/resources/data/relicforge/structures/'
PLOTS = {'workshop_empty': (9, 7, 9), 'testbench_empty': (64, 16, 72)}
DATA_VERSION = 3465  # 1.20.1


def name(s):
    b = s.encode()
    return struct.pack('>H', len(b)) + b


def write(out_path, size):
    out = b'\x0a' + name('')
    out += b'\x03' + name('DataVersion') + struct.pack('>i', DATA_VERSION)
    out += b'\x09' + name('size') + b'\x03' + struct.pack('>i', 3) + b''.join(struct.pack('>i', v) for v in size)
    for key in ('blocks', 'palette', 'entities'):
        out += b'\x09' + name(key) + b'\x0a' + struct.pack('>i', 0)
    out += b'\x00'
    with gzip.GzipFile(out_path, 'wb', mtime=0) as f:
        f.write(out)


def main():
    for name, size in PLOTS.items():
        write(DIR + name + '.nbt', size)


if __name__ == '__main__':
    main()
