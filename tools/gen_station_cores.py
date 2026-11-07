#!/usr/bin/env python3
"""rf767 (smeltery pass, Jams 2026-11-07: "a modeling quality pass on benches, molds and matrixes"): the core block models of
the cast forge's stations, on the workshop textures the rf765 parts use, so a station and the parts built round it read as
one set. Tiered stations get crude/tempered/resonant models (the tier shows in the trim and the plaque, as the Casting
Forge's does); the Casting Table, Pattern Bench and Forge Shelf have one. Blockstates, items, loot and recipes are left
as they are. Every model goes through zfight.tidy. Run from the repo root: python3 tools/gen_station_cores.py. Deterministic.

The Casting Table's top stays at 13 px (the mold lies at 13.4 and ClientCastFx fills it from 13.05), and the Forge
Shelf's board at 6-7.5 px with the back at 13 (HeldItemsRenderer stands the metal there).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import gen_station_parts as gp  # noqa: E402
from gen_station_parts import box, tub, rim, legs, disc_x, W, V  # noqa: E402

A = 'src/main/resources/assets/relicforge'
TIERS = {'': ('trim', 'brass'), '_tempered': ('trim_tempered', 'plaque_tempered'), '_resonant': ('trim_resonant', 'plaque_resonant')}


def tx(tier, *names, **extra):
    trim, plaque = TIERS[tier]
    t = {n: gp.T[n] for n in names}
    t['trim'] = W + trim
    t['plaque'] = W + plaque
    t.update(extra)
    return t


def grindstone_mill(tier):
    """A stone wheel on an iron axle between two posts, its foot in a water trough, a crank on the right, a tool rest in front."""
    t = tx(tier, 'planks', 'log', 'iron', 'stone', 'dark', 'water', 'brass')
    els = [
        box((1, 0, 2), (15, 1.5, 14), 'planks'),                                                  # the sole
        box((1, 1.5, 2), (15, 2, 2.75), 'trim'), box((1, 1.5, 13.25), (15, 2, 14), 'trim'),
        box((6.5, 0.25, 1.5), (9.5, 1.25, 2), 'plaque'),
        box((2, 1.5, 7), (4, 8.5, 9), 'log'), box((12, 1.5, 7), (14, 8.5, 9), 'log'),           # the posts
        box((2, 1.5, 4), (4, 3, 7), 'log'), box((2, 1.5, 9), (4, 3, 12), 'log'),                 # their feet
        box((12, 1.5, 4), (14, 3, 7), 'log'), box((12, 1.5, 9), (14, 3, 12), 'log'),
        box((1.5, 8.5, 6.5), (4.5, 10.5, 9.5), 'iron'), box((11.5, 8.5, 6.5), (14.5, 10.5, 9.5), 'iron'),   # bearings
        box((1, 9, 7.5), (5.5, 10, 8.5), 'iron'), box((10.5, 9, 7.5), (15, 10, 8.5), 'iron'),   # the axle
        *disc_x(5.5, 10.5, 9.5, 8, 5, 'stone', rim='dark'),                                     # the wheel
        box((5.25, 8.5, 7), (5.5, 10.5, 9), 'iron'), box((10.5, 8.5, 7), (10.75, 10.5, 9), 'iron'),   # its washers
        *tub((4.5, 1.5, 3.25), (11.5, 5, 12.75), 'planks', t=0.75),                            # the trough under it
        box((5.25, 4, 4), (10.75, 4.1, 12), 'water', faces=('up',)),
        box((15, 9, 7.75), (16, 13.5, 8.75), 'iron'),                                           # the crank
        box((15, 12.5, 8.75), (16, 13.5, 11.5), 'log'),
        box((4.5, 10, 1.75), (11.5, 10.75, 2.75), 'iron'),                                      # the tool rest
        box((5, 2, 2), (6, 10, 2.75), 'iron'), box((10, 2, 2), (11, 10, 2.75), 'iron'),
    ]
    return t, els


def armourers_stand(tier):
    """A cuirass on a form, pauldrons and a gorget, on a stone plinth with a dome stake and a planishing hammer."""
    t = tx(tier, 'dark', 'log', 'iron', 'brass', 'leather', 'anvil')
    els = [
        box((1.5, 0, 1.5), (14.5, 1.5, 14.5), 'dark'),                                          # the plinth
        *rim(1.5, 1.5, 14.5, 14.5, 1.5, 2, 'trim', t=0.75),
        box((6.5, 0.25, 1), (9.5, 1.25, 1.5), 'plaque'),
        box((7, 2, 7), (9, 7, 9), 'log'),                                                       # the post
        box((4.5, 7, 6), (11.5, 9.5, 10), 'iron'),                                              # the cuirass, waist up
        box((4, 9.5, 5.5), (12, 12.5, 10.5), 'iron'),
        box((5, 9, 5), (11, 12, 5.5), 'anvil'),                                                 # the breastplate's face
        *[box((x, y, 4.5), (x + 0.75, y + 0.75, 5), 'brass') for x, y in ((5.5, 11), (9.75, 11), (5.5, 9.5), (9.75, 9.5))],
        box((2.5, 11.5, 6), (4, 13.5, 10), 'iron'), box((12, 11.5, 6), (13.5, 13.5, 10), 'iron'),   # pauldrons
        box((4, 12.5, 6.5), (12, 13, 9.5), 'leather'),                                          # the strap across
        box((6.5, 13, 6.5), (9.5, 14, 9.5), 'leather'),                                         # the gorget
        box((6, 14, 6), (10, 14.5, 10), 'trim'),
        box((11.5, 2, 2.5), (13.5, 4, 4.5), 'log'), box((11.75, 4, 2.75), (13.25, 5, 4.25), 'anvil'),   # the dome stake
        box((3.75, 2, 3), (7.5, 2.75, 3.75), 'log'), box((2.5, 2, 2.5), (3.75, 3.25, 4.25), 'iron'),   # the hammer
    ]
    return t, els


def balance_beam(tier):
    """A beam on a brass pivot over a post, a copper pan hung from each end: a weight in one, the head in the other."""
    t = tx(tier, 'dark', 'log', 'iron', 'brass', 'copper', 'anvil')
    els = [
        box((3, 0, 3), (13, 1.5, 13), 'dark'),                                                  # the base
        *rim(3, 3, 13, 13, 1.5, 2, 'trim', t=0.75),
        box((6.5, 0.25, 2.5), (9.5, 1.25, 3), 'plaque'),
        box((7, 2, 7), (9, 12.5, 9), 'log'),                                                    # the post
        box((6.5, 12.5, 6.5), (9.5, 13.5, 9.5), 'brass'),                                       # its cap
        box((0.5, 13.5, 7.5), (15.5, 14.5, 8.5), 'iron'),                                       # the beam
        box((7.25, 13.5, 6.75), (8.75, 15, 7.5), 'brass'), box((7.25, 13.5, 8.5), (8.75, 15, 9.25), 'brass'),   # the pivot cheeks
        box((7.75, 14.5, 7.75), (8.25, 16, 8.25), 'trim'),                                      # the needle
        box((1.75, 6.5, 7.75), (2.25, 13.5, 8.25), 'iron'), box((13.75, 6.5, 7.75), (14.25, 13.5, 8.25), 'iron'),   # hangers
        *tub((0.25, 5.5, 5.75), (3.75, 6.5, 10.25), 'copper', t=0.5),                           # the pans
        *tub((12.25, 5.5, 5.75), (15.75, 6.5, 10.25), 'copper', t=0.5),
        box((1, 6, 7), (2.5, 7.25, 8.5), 'brass'),                                              # the weight
        box((12.75, 6, 6.5), (15.25, 7, 9.5), 'anvil'),                                         # the head
    ]
    return t, els


def lathe(tier):
    """A pole lathe: two rails on legs, headstock and tailstock, a turned blank between them, a tool rest and a treadle."""
    t = tx(tier, 'log', 'planks', 'iron', 'brass')
    els = [
        *legs(1.5, 3.5, 14.5, 12.5, 8.5, 'log'),
        box((0.5, 8.5, 3.5), (15.5, 10, 5.5), 'log'), box((0.5, 8.5, 10.5), (15.5, 10, 12.5), 'log'),   # the rails
        box((1.5, 3, 5), (14.5, 4, 11), 'planks'),                                              # the low stretcher board
        box((1, 10, 4.5), (5, 14.5, 11.5), 'planks'), box((1, 14.5, 4.5), (5, 15, 11.5), 'trim'),   # the headstock
        box((5, 12, 7), (5.75, 14, 9), 'iron'),
        box((11.5, 10, 5.5), (14.5, 14.5, 10.5), 'planks'), box((11.5, 14.5, 5.5), (14.5, 15, 10.5), 'trim'),   # the tailstock
        box((10.75, 12.5, 7.5), (11.5, 13.5, 8.5), 'iron'),
        box((5.75, 12.25, 7.25), (10.75, 13.75, 8.75), 'log'),                                 # the blank, half turned
        box((7.25, 12, 7), (8.75, 14, 9), 'planks'),
        box((6.5, 10, 2.5), (9.5, 11, 5.5), 'iron'),                                            # the cross-slide and rest
        box((7.5, 11, 3), (8.5, 12, 4), 'iron'), box((5.5, 12, 3), (10.5, 12.75, 4), 'iron'),
        box((3, 0.5, 1), (13, 1.25, 4.5), 'planks'), box((3, 0, 3.5), (4, 0.5, 4.5), 'iron'),  # the treadle
        box((6.5, 0.25, 3), (9.5, 1.25, 3.5), 'plaque'),
    ]
    return t, els


def stitching_frame(tier):
    """A leather hide laced into a standing frame, a needle through it and a spool on top."""
    t = tx(tier, 'log', 'planks', 'leather', 'iron', 'paper')
    els = [
        box((1, 0, 5), (4.5, 1.5, 11), 'log'), box((11.5, 0, 5), (15, 1.5, 11), 'log'),        # feet
        box((2, 1.5, 7), (3.5, 15, 9), 'log'), box((12.5, 1.5, 7), (14, 15, 9), 'log'),        # uprights
        box((3.5, 13.5, 7), (12.5, 15, 9), 'planks'), box((3.5, 4, 7.25), (12.5, 5.5, 8.75), 'planks'),   # rails
        box((4.25, 5.5, 7.75), (11.75, 13.5, 8.25), 'leather'),                                 # the hide
        *[box((3.5, y, 7.875), (4.25, y + 0.5, 8.125), 'paper') for y in (6.5, 8.5, 10.5, 12.5)],    # its lacing
        *[box((11.75, y, 7.875), (12.5, y + 0.5, 8.125), 'paper') for y in (6.5, 8.5, 10.5, 12.5)],
        box((7, 9.5, 8.5), (10, 9.75, 8.75), 'paper'),                                          # a seam half sewn
        box((8, 9, 7.25), (8.25, 12, 7.75), 'iron'),                                            # the needle
        box((6.75, 15, 7.5), (9.25, 16, 8.5), 'paper'),                                         # the spool
        box((6.25, 15, 7.25), (6.75, 16, 8.75), 'planks'), box((9.25, 15, 7.25), (9.75, 16, 8.75), 'planks'),
        box((1.75, 15, 6.75), (3.75, 15.75, 9.25), 'trim'), box((12.25, 15, 6.75), (14.25, 15.75, 9.25), 'trim'),
        box((1.5, 0.25, 4.5), (4, 1.25, 5), 'plaque'),
    ]
    return t, els


def fitters_bench(tier):
    """A joiner's bench: a thick top with a trimmed edge, a vise, a tray of fittings, a rack of tools at the back."""
    t = tx(tier, 'planks', 'log', 'iron', 'brass', 'leather', 'copper')
    els = [
        box((0.5, 11, 1.5), (15.5, 13, 14.5), 'planks'),                                        # the top
        box((0.5, 11.5, 1), (15.5, 12.5, 1.5), 'trim'),
        *legs(1, 2, 15, 14, 11, 'log', w=1.75),
        box((2.75, 3, 2.25), (13.25, 4, 3.25), 'log'), box((2.75, 3, 12.75), (13.25, 4, 13.75), 'log'),   # stretchers
        box((2.75, 3, 3.25), (13.25, 3.75, 12.75), 'planks'),                                   # the low shelf
        box((4, 3.75, 5), (7, 5.5, 8), 'leather'), box((8.5, 3.75, 9), (11, 5, 11.5), 'planks'),   # stock on it
        box((11, 13, 1), (14.5, 15.5, 3), 'iron'), box((11, 13, 3.25), (14.5, 15.5, 4.25), 'iron'),   # the vise's jaws
        box((12.25, 13.75, 0.5), (13.25, 14.75, 1), 'iron'), box((10.75, 14, 0), (14.75, 14.5, 0.5), 'iron'),
        *tub((3.5, 13, 3.5), (9, 14, 8), 'planks', t=0.5),                                      # the tray of fittings
        box((4.25, 13.5, 4.25), (5.75, 14.5, 5.75), 'brass'), box((6.25, 13.5, 4.25), (8.25, 14.25, 6.5), 'leather'),
        box((4.25, 13.5, 6.25), (5.75, 14.25, 7.5), 'copper'),
        box((9.5, 13, 8.5), (13.5, 14, 9.5), 'log'), box((10.5, 13, 8.25), (11.5, 14.25, 9.75), 'leather'),   # a grip
        box((1, 13, 13.5), (15, 16, 14.5), 'planks'),                                           # the tool rack
        box((3, 14, 13), (5, 15, 13.5), 'iron'), box((7, 13.5, 13), (7.75, 15.75, 13.5), 'iron'),
        box((9.5, 13.5, 13), (10.25, 15.5, 13.5), 'log'), box((12, 14.25, 13), (13.5, 15.25, 13.5), 'brass'),
        box((6.5, 9.5, 1), (9.5, 10.75, 1.5), 'plaque'),
    ]
    return t, els


def casting_table():
    """A stone table with an iron-rimmed top for the mold, on four pillars with stretchers."""
    t = {'stone': gp.T['stone'], 'dark': gp.T['dark'], 'iron': gp.T['iron'], 'brass': gp.T['brass']}
    els = [
        *[box((x, 0, z), (x + 4, 1.5, z + 4), 'dark') for x, z in ((0.5, 0.5), (11.5, 0.5), (0.5, 11.5), (11.5, 11.5))],
        *[box((x, 1.5, z), (x + 3, 10, z + 3), 'stone') for x, z in ((1, 1), (12, 1), (1, 12), (12, 12))],
        box((4, 3, 1.5), (12, 4.5, 3.5), 'stone'), box((4, 3, 12.5), (12, 4.5, 14.5), 'stone'),
        box((1.5, 3, 4), (3.5, 4.5, 12), 'stone'), box((12.5, 3, 4), (14.5, 4.5, 12), 'stone'),
        box((0, 10, 0), (16, 12.5, 16), 'stone', up='dark'),                                    # the top
        box((0, 12.5, 0), (16, 13, 16), 'dark'),
        *rim(0, 0, 16, 16, 13, 14, 'iron', t=1),                                                # its rim
        box((7, 13, 14.5), (9, 14.25, 16), 'brass'),                                              # the gate the pour runs in by
        box((-0.01, 10.5, 6.5), (16.01, 11.5, 9.5), 'iron', faces=('east', 'west')),           # iron bands
        box((6.5, 10.5, -0.01), (9.5, 11.5, 16.01), 'iron', faces=('north', 'south')),
    ]
    return t, els


def pattern_bench():
    """A cabinet with a stone top, a screw press over a block of clay, and two pressed molds beside it."""
    t = {'planks': gp.T['planks'], 'log': gp.T['log'], 'stone': gp.T['stone'], 'iron': gp.T['iron'], 'dark': gp.T['dark'],
         'brass': gp.T['brass'], 'clay': V + 'clay', 'copper': gp.T['copper']}
    els = [
        box((1, 0, 2), (15, 9, 14), 'planks'),                                                  # the cabinet
        *[box((x, 0, z), (x + 2, 9, z + 2), 'log') for x, z in ((0.5, 1.5), (13.5, 1.5), (0.5, 12.5), (13.5, 12.5))],
        box((4, 3, 1.5), (12, 6.5, 2), 'log'), box((7, 4.25, 1), (9, 5.25, 1.5), 'brass'),     # a drawer and its pull
        box((0.5, 9, 1.5), (15.5, 11, 14.5), 'stone', down='planks'),                           # the top
        box((3, 11, 6), (4.5, 16, 7.5), 'iron'), box((11.5, 11, 6), (13, 16, 7.5), 'iron'),    # the press frame
        box((4.5, 14.5, 6), (11.5, 16, 7.5), 'iron'),
        box((7.5, 12.5, 6.25), (8.5, 14.5, 7.25), 'iron'),                                      # its screw
        box((5, 15.25, 6.5), (11, 15.75, 7), 'brass'),                                          # the bar to turn it
        box((5, 12, 4.75), (11, 12.5, 8.75), 'iron'),                                           # the platen
        box((5.5, 11, 5.25), (10.5, 12, 8.25), 'clay'),                                         # the clay under it
        box((1.5, 11, 9.5), (6.5, 11.75, 13.5), 'clay'), box((2.5, 11.75, 10.5), (5.5, 12, 12.5), 'dark', faces=('up',)),   # molds
        box((9, 11, 10), (14.5, 11.75, 13.5), 'clay'), box((9.75, 11.75, 11.25), (13.75, 12, 12.25), 'dark', faces=('up',)),
    ]
    return t, els


def forge_shelf():
    """A rack for the kiln's metal: two posts, a back, a board at the height the metal stands, a top board, iron brackets."""
    t = {'planks': gp.T['planks'], 'log': gp.T['log'], 'iron': gp.T['iron'], 'brass': gp.T['brass']}
    els = [
        box((0, 0, 13), (16, 16, 16), 'planks'),                                                # the back
        box((0, 0, 3.5), (2, 16, 13), 'log'), box((14, 0, 3.5), (16, 16, 13), 'log'),          # the posts
        box((2, 6, 4), (14, 7.5, 13), 'planks'),                                                # the board the metal stands on
        box((2, 0, 4), (14, 1.5, 13), 'planks'),
        box((2, 14.5, 4), (14, 16, 13), 'planks'),
        box((2, 5, 4.5), (3, 6, 12.5), 'iron'), box((13, 5, 4.5), (14, 6, 12.5), 'iron'),     # brackets
        box((6, 6.25, 3.5), (10, 7.25, 4), 'brass'),                                            # a label plate
        box((2, 7.5, 12.5), (14, 8, 13), 'iron'),                                               # a rail behind the bars
    ]
    return t, els


TIERED = {'grindstone_mill': grindstone_mill, 'armourers_stand': armourers_stand, 'balance_beam': balance_beam,
          'lathe': lathe, 'stitching_frame': stitching_frame, 'fitters_bench': fitters_bench}
SINGLE = {'casting_table': casting_table, 'pattern_bench': pattern_bench, 'forge_shelf': forge_shelf}


def main():
    for name, fn in TIERED.items():
        for tier in TIERS:
            gp.write(f'{A}/models/block/{name}{tier}.json', gp.model(*fn(tier)))
    for name, fn in SINGLE.items():
        gp.write(f'{A}/models/block/{name}.json', gp.model(*fn()))


if __name__ == '__main__':
    main()
