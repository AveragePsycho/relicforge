#!/usr/bin/env python3
"""Plan 01 (living blocks): a GIF per living block, drawn offline from its static model plus its moving parts posed by the
real motion rules (core.living, run through tools/living_preview/LivingDump.java), one frame a tick (20 fps).

Each GIF is the block in its scene: the Kiln Bellows pumped once, then again; the Grindstone Mill and the Grinding Wheel
spun up by grinding beats, held, then let run down, with the embers off the rim; the Water Wheel turning in water.
Run from the repo root: python3 tools/living_preview.py OUT_DIR   (needs VANILLA, see workshop_preview.py)
"""
import math, os, random, subprocess, sys, tempfile

sys.path.insert(0, os.path.dirname(__file__))
import workshop_preview as wp  # noqa: E402
from PIL import Image, ImageDraw  # noqa: E402

J = 'src/main/java/com/jams/relicforge'


def dump(block, ticks, *events):
    """[(t, [(value, run) per part])] from the core rules."""
    out = tempfile.mkdtemp()
    srcs = [f'{J}/core/living/{f}' for f in ('PartSpec.java', 'PartState.java', 'LivingSpec.java', 'LivingSpecs.java')]
    srcs += [f'{J}/core/workshop/bench/Spring.java', f'{J}/core/visual/StationMove.java', 'tools/living_preview/LivingDump.java']
    subprocess.run(['javac', '--release', '17', '-nowarn', '-d', out] + srcs, check=True, stderr=subprocess.DEVNULL)
    res = subprocess.run(['java', '-cp', out, 'LivingDump', block, str(ticks)] + list(events), check=True,
                         capture_output=True, text=True).stdout
    rows = []
    for line in res.strip().splitlines():
        v = [float(x) for x in line.split()]
        rows.append((int(v[0]), [(v[i], v[i + 1]) for i in range(1, len(v), 2)]))
    return rows



# Pivots and motions, mirroring core.living.LivingSpecs (the dump gives the values; these say what a value does).
PLEATS = (4.5, 6.875, 9.25, 11.625, 14)


def bellows_moves(vals):
    board, *bags = vals
    moves = [('kiln_bellows__board', ('x', board[0], (8, 7, 4), None, None))]
    for i, (v, _) in enumerate(bags):
        moves.append((f'kiln_bellows__bag{i}', (None, 0, (8, 3, 8), None, (1, max(0.05, 1 - v), 1))))
    return moves


def wheel_moves(name, pivot):
    return lambda vals: [(name, ('x', vals[0][0], pivot, None, None))]


def water_moves(vals):
    return [('water_wheel__wheel', ('z', vals[0][0], (8, 8, 8), None, None))]


def frames(block, static, moves, rows, centre, yaw=205, pitch=28, px=150, size=(300, 260), sparks=None, extra=None, label=''):
    out = []
    live = []  # sparks in flight: [pos, vel, life]
    rnd = random.Random(7)
    for t, vals in rows:
        sc = wp.Scene()
        if extra:
            extra(sc)
        sc.put((0, 0, 0), static, whole=False, facing='north', tier='crude')
        for model, mv in moves(vals):
            sc.put_model((0, 0, 0), 'relicforge:block/' + model, move=mv)
        if sparks:
            sparks(vals, live, rnd)
            for p, v, life in live:
                sc.point(p, (255, 226, 160) if life > 4 else (255, 138, 43), 1.6)
        im = sc.render(size=size, px=px, yaw=yaw, pitch=pitch, centre=centre)
        d = ImageDraw.Draw(im)
        d.text((8, 6), label, fill=(232, 220, 196))
        d.text((8, size[1] - 16), f'tick {t:3d}', fill=(150, 143, 124))
        out.append(im.convert('P', palette=Image.ADAPTIVE, colors=255))
    return out


def rim_sparks(radius, pivot=(8, 9.5, 8)):
    def step(vals, live, rnd):
        v, run = vals[0]
        for s in live:
            s[0] = [s[0][i] + s[1][i] for i in range(3)]
            s[1][1] -= 0.04
            s[2] -= 1
        live[:] = [s for s in live if s[2] > 0]
        if run > 0.5:
            for _ in range(2):
                x = (pivot[0] + (rnd.random() - 0.5) * 3) / 16
                p = [x, pivot[1] / 16, (pivot[2] - radius) / 16]
                live.append([p, [(rnd.random() - 0.5) * 0.04, -0.16 * run, -0.05 - rnd.random() * 0.04], 7 + rnd.randrange(6)])
    return step


def save(images, path, ms=50):
    images[0].save(path, save_all=True, append_images=images[1:], duration=ms, loop=0, disposal=2)
    print(path, len(images), 'frames')


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else 'build/living'
    os.makedirs(out, exist_ok=True)
    # The Kiln Bellows: pumped at tick 2 and again at tick 26; 48 frames.
    rows = dump('kiln_bellows', 48, 'kick:2', 'kick:26')
    save(frames('kiln_bellows', 'relicforge:kiln_bellows', bellows_moves, rows, centre=(0.5, 0.3, 0.5), yaw=250, pitch=16, px=190,
                size=(320, 240), label='Kiln Bellows: two pumps'), f'{out}/kiln_bellows.gif')
    # The Grindstone Mill: grinding beats every 10 ticks from 0 to 40, then let go; 100 frames.
    rows = dump('grindstone_mill', 100, 'beats:0-40/10')
    save(frames('grindstone_mill', 'relicforge:grindstone_mill', wheel_moves('grindstone_mill__wheel', (8, 9.5, 8)), rows,
                centre=(0.5, 0.45, 0.5), yaw=200, px=170, size=(320, 280), sparks=rim_sparks(5),
                label='Grindstone Mill: grinding, then let go'), f'{out}/grindstone_mill.gif')
    rows = dump('grinding_wheel', 100, 'beats:0-40/10')
    save(frames('grinding_wheel', 'relicforge:grinding_wheel', wheel_moves('grinding_wheel__wheel', (8, 9.5, 8)), rows,
                centre=(0.5, 0.5, 0.5), yaw=200, px=170, size=(320, 280), sparks=rim_sparks(6.5),
                label='Grinding Wheel part: grinding, then let go'), f'{out}/grinding_wheel.gif')
    # The Water Wheel in water from the start, turned for 30 ticks of its full speed after spinning up (one 45 degree step
    # of its spokes); shown from tick 40 so it loops.
    rows = dump('water_wheel', 70, 'wet:0-70')[40:]
    save(frames('water_wheel', 'relicforge:water_wheel', water_moves, rows, centre=(0.5, 0.5, 0.5), yaw=215, px=170,
                size=(300, 300), label='Water Wheel: in water'), f'{out}/water_wheel.gif')


if __name__ == '__main__':
    main()
