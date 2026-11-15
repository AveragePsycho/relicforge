#!/usr/bin/env python3
"""Plan 01 (living blocks): a GIF per living block, drawn offline from its static model plus its moving parts posed by the
real motion rules (core.living, run through tools/living_preview/LivingDump.java), one frame a tick (20 fps).

Each GIF is the block in its scene: the Kiln Bellows pumped once, then again; the Grindstone Mill and the Grinding Wheel
spun up by grinding beats, held, then let run down, with the embers off the rim; the Water Wheel turning in water.
Run from the repo root: python3 tools/living_preview.py OUT_DIR [b]   (b: phase B's blocks; needs VANILLA, see
workshop_preview.py)
"""
import math, os, random, subprocess, sys, tempfile

sys.path.insert(0, os.path.dirname(__file__))
import workshop_preview as wp  # noqa: E402
from PIL import Image, ImageDraw  # noqa: E402

J = 'src/main/java/com/jams/relicforge'


def dump(block, ticks, *events):
    """([(model, axis, motion, pivot)] per part, [(t, [(value, run) per part])]) from the core rules."""
    out = tempfile.mkdtemp()
    srcs = [f'{J}/core/living/{f}' for f in ('PartSpec.java', 'PartState.java', 'LivingSpec.java', 'LivingSpecs.java')]
    srcs += [f'{J}/core/workshop/bench/Spring.java', f'{J}/core/visual/StationMove.java', 'tools/living_preview/LivingDump.java']
    subprocess.run(['javac', '--release', '17', '-nowarn', '-d', out] + srcs, check=True, stderr=subprocess.DEVNULL)
    res = subprocess.run(['java', '-cp', out, 'LivingDump', block, str(ticks)] + list(events), check=True,
                         capture_output=True, text=True).stdout
    parts, rows = [], []
    for line in res.strip().splitlines():
        if line.startswith('#'):
            _, model, axis, motion, px, py, pz = line.split()
            parts.append((model, axis.lower(), motion, (float(px), float(py), float(pz))))
            continue
        v = [float(x) for x in line.split()]
        rows.append((int(v[0]), [(v[i], v[i + 1]) for i in range(1, len(v), 2)]))
    return parts, rows


def generic_moves(parts):
    """What each part's value does, as client.living.LivingRenderer.place does it."""
    def moves(vals):
        out = []
        for (model, axis, motion, pivot), (v, _) in zip(parts, vals):
            if motion in ('TURN', 'SWING', 'STEP'):
                out.append((model, (axis, v, pivot, None, None)))
            elif motion == 'SLIDE':
                off = [0, 0, 0]
                off['xyz'.index(axis)] = v
                out.append((model, (None, 0, pivot, off, None)))
            else:
                sc = [1, 1, 1]
                sc['xyz'.index(axis)] = max(0.05, 1 - v)
                out.append((model, (None, 0, pivot, None, sc)))
        return out
    return moves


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
            for sp in live:
                p, life = sp[0], sp[2]
                rgb = sp[3] if len(sp) > 3 else ((255, 226, 160) if life > 4 else (255, 138, 43))
                sc.point(p, rgb, sp[4] if len(sp) > 4 else 1.6)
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


def emitter(at, way, every, life, rgb, when=lambda t, vals: True, spread=(0, 0, 0), gravity=0.04, r=1.6):
    """Specks thrown from `at` (pixels) along `way` (blocks a tick) every `every` ticks while `when` holds: shavings, drops."""
    tick = [0]
    def step(vals, live, rnd):
        for sp in live:
            sp[0] = [sp[0][i] + sp[1][i] for i in range(3)]
            sp[1][1] -= gravity
            sp[2] -= 1
        live[:] = [sp for sp in live if sp[2] > 0]
        tick[0] += 1
        if tick[0] % every == 0 and when(tick[0], vals):
            p = [(at[i] + (rnd.random() - 0.5) * spread[i]) / 16 for i in range(3)]
            live.append([p, list(way), life, rgb, r])
    return step


def scene(out, block, ticks, *events, label, centre=(0.5, 0.5, 0.5), yaw=205, pitch=28, px=170, size=(320, 280), sparks=None,
          skip=0):
    """One block's GIF from its spec and the given beats."""
    parts, rows = dump(block, ticks, *events)
    save(frames(block, f'relicforge:{block}', generic_moves(parts), rows[skip:], centre=centre, yaw=yaw, pitch=pitch, px=px,
                size=size, sparks=sparks, label=label), f'{out}/{block}.gif')


def phase_b(out):
    """Plan 01 phase B: the rest of the motion table."""
    scene(out, 'treadle', 90, 'beats:0-50/10', label='Treadle: worked, then let go', centre=(0.5, 0.4, 0.5), yaw=235, pitch=22)
    scene(out, 'flywheel', 140, 'beats:0-60/10', label='Flywheel: run, then a long run-down', yaw=215)
    scene(out, 'lathe', 80, 'beats:0-40/10', label='Lathe: turning, then let go', centre=(0.5, 0.65, 0.5), yaw=200, px=190,
          sparks=emitter((8, 12.75, 7.1), (0, 0.06, -0.07), 3, 14, (184, 148, 95), spread=(3, 0, 0),
                         when=lambda t, vals: vals[0][1] > 0.5))
    scene(out, 'forge_anvil', 40, 'kick:2:1.5', 'kick:16:1', 'kick:30:0.5', label='Forge Anvil: perfect, good, glancing blows',
          centre=(0.5, 0.75, 0.5), yaw=200, pitch=12, px=320)
    scene(out, 'anvil_bed', 40, 'kick:2:1.5', 'kick:16:1', 'kick:30:0.5', label='Anvil Bed: perfect, good, glancing blows',
          centre=(0.5, 0.55, 0.5), yaw=200, pitch=8, px=260)
    scene(out, 'quench_hoist', 80, 'beats:0-40/10', 'stop:50', label='Quench Hoist: work dipped, then done', yaw=235)
    scene(out, 'balance_beam', 90, 'beats:0-40/40', label='Balance Beam: two file strokes', centre=(0.5, 0.65, 0.5), yaw=190, pitch=10)
    scene(out, 'stitching_frame', 40, 'kick:2', 'kick:14', 'kick:26', label='Stitching Frame: three stitches', yaw=200, pitch=10,
          px=200, centre=(0.5, 0.65, 0.5))
    scene(out, 'frame_loom', 40, 'kick:2', 'kick:14', 'kick:26', label='Frame Loom: three stitches', yaw=200, pitch=14, px=190,
          centre=(0.5, 0.6, 0.5))
    scene(out, 'wire_ratchet', 70, 'beats:0-50/10', label='Wire Ratchet: wire drawn, a tooth a beat', yaw=240, px=180)
    scene(out, 'draw_plate', 40, 'beats:0-30/10', label='Draw Plate: the wire tugged with each draw', yaw=210, px=190)
    scene(out, 'iron_lap', 80, 'beats:0-30/10', label='Iron Lap: a facet held to it, then let go', yaw=205, pitch=40)
    scene(out, 'felt_buff', 80, 'beats:0-30/10', label='Felt Buff: polishing, then let go', yaw=205, pitch=40)
    scene(out, 'resonance_altar', 70, 'kick:2', 'kick:24', 'kick:46', label='Resonance Altar: three rings', yaw=205, pitch=18)
    scene(out, 'mortar', 80, 'beats:0-40/10', label='Mortar: grinding, then let go', centre=(0.5, 0.6, 0.5), yaw=205, pitch=30, px=190)
    scene(out, 'alembic', 90, label='Alembic: a drop into the receiver', centre=(0.5, 0.45, 0.5), yaw=200, px=200,
          sparks=emitter((13, 7.9, 7), (0, -0.01, 0), 40, 12, (127, 224, 176), gravity=0.006, r=2.0))
    scene(out, 'drip_cooler', 90, label='Drip Cooler: a drop from the spout', centre=(0.5, 0.45, 0.5), yaw=200, px=190,
          sparks=emitter((8, 7.5, 1.15), (0, -0.01, 0), 40, 16, (127, 224, 176), gravity=0.02, r=2.0))


def save(images, path, ms=50):
    images[0].save(path, save_all=True, append_images=images[1:], duration=ms, loop=0, disposal=2)
    print(path, len(images), 'frames')


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else 'build/living'
    os.makedirs(out, exist_ok=True)
    if len(sys.argv) > 2 and sys.argv[2] == 'b':
        phase_b(out)
        return
    # The Kiln Bellows: pumped at tick 2 and again at tick 26; 48 frames.
    _, rows = dump('kiln_bellows', 48, 'kick:2', 'kick:26')
    save(frames('kiln_bellows', 'relicforge:kiln_bellows', bellows_moves, rows, centre=(0.5, 0.3, 0.5), yaw=250, pitch=16, px=190,
                size=(320, 240), label='Kiln Bellows: two pumps'), f'{out}/kiln_bellows.gif')
    # The Grindstone Mill: grinding beats every 10 ticks from 0 to 40, then let go; 100 frames.
    _, rows = dump('grindstone_mill', 100, 'beats:0-40/10')
    save(frames('grindstone_mill', 'relicforge:grindstone_mill', wheel_moves('grindstone_mill__wheel', (8, 9.5, 8)), rows,
                centre=(0.5, 0.45, 0.5), yaw=200, px=170, size=(320, 280), sparks=rim_sparks(5),
                label='Grindstone Mill: grinding, then let go'), f'{out}/grindstone_mill.gif')
    _, rows = dump('grinding_wheel', 100, 'beats:0-40/10')
    save(frames('grinding_wheel', 'relicforge:grinding_wheel', wheel_moves('grinding_wheel__wheel', (8, 9.5, 8)), rows,
                centre=(0.5, 0.5, 0.5), yaw=200, px=170, size=(320, 280), sparks=rim_sparks(6.5),
                label='Grinding Wheel part: grinding, then let go'), f'{out}/grinding_wheel.gif')
    # The Water Wheel in water from the start, turned for 30 ticks of its full speed after spinning up (one 45 degree step
    # of its spokes); shown from tick 40 so it loops.
    rows = dump('water_wheel', 70, 'wet:0-70')[1][40:]
    save(frames('water_wheel', 'relicforge:water_wheel', water_moves, rows, centre=(0.5, 0.5, 0.5), yaw=215, px=170,
                size=(300, 300), label='Water Wheel: in water'), f'{out}/water_wheel.gif')


if __name__ == '__main__':
    main()
