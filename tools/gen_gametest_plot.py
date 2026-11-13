#!/usr/bin/env python3
"""Writes data/relicforge/structures/workshop_empty.nbt: the empty 9x7x9 plot the workshop's in-game tests
(gametest/WorkshopGameTests) build in. A structure file with a size and nothing else."""
import gzip
import struct

OUT = 'src/main/resources/data/relicforge/structures/workshop_empty.nbt'
SIZE = (9, 7, 9)
DATA_VERSION = 3465  # 1.20.1


def name(s):
    b = s.encode()
    return struct.pack('>H', len(b)) + b


def main():
    out = b'\x0a' + name('')
    out += b'\x03' + name('DataVersion') + struct.pack('>i', DATA_VERSION)
    out += b'\x09' + name('size') + b'\x03' + struct.pack('>i', 3) + b''.join(struct.pack('>i', v) for v in SIZE)
    for key in ('blocks', 'palette', 'entities'):
        out += b'\x09' + name(key) + b'\x0a' + struct.pack('>i', 0)
    out += b'\x00'
    with gzip.GzipFile(OUT, 'wb', mtime=0) as f:
        f.write(out)


if __name__ == '__main__':
    main()
