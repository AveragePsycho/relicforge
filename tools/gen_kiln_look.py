#!/usr/bin/env python3
"""Workshop look pass (Jams 2026-11-07): every kiln-side block rebuilt on one material set, Tinkers/Create style.

The family's signature is the kiln casing: seared brick (textures/block/kiln, tools/kiln_textures.py) held in a frame of
blackened iron along every edge, brass where a hand goes (valves, handles, gauges), embers glowing where the fire shows.
Blocks: the Casting Forge (block id relic_forge, now a kiln door), Kiln Drain, Kiln Tank (glass all round, its fuel seen
inside), Kiln Duct (bores where it joins: automatic corners), Faucet, Output Spout, Pour Channel (arms where it joins:
automatic corners), Casting Basin, Casting Table, Chimney.

Numbers other code draws against (keep them; the liquids thread's ClientCastFx uses them):
  Faucet outlet x 6-10, z 6-10 (facing north), bottom y 4.  Output Spout nozzle x 7-9, bottom y 0.
  Pour Channel floor top y 2, walls x 3-13 (inner 5-11), a 4x4 hole x 6-10 when down=true.
  Casting Table seat y 13 (HeldItemsRenderer).  Casting Basin floor y 3, rim y 14.  Kiln Tank inside 0.5-15.5 across, 2-14 up (to the edge where joined).

Writes models, blockstates and item models (recipes, loot and names stay with gen_kiln_parts.py / gen_station_parts.py,
which no longer write these models). Run from the repo root: python3 tools/gen_kiln_look.py. Deterministic.
"""
import copy, json, os, sys

sys.path.insert(0, os.path.dirname(__file__))
import zfight  # noqa: E402
import kiln_textures  # noqa: E402
from gen_backrooms import fit_uvs  # noqa: E402

A = 'src/main/resources/assets/relicforge'
K = 'relicforge:block/kiln/'
V = 'minecraft:block/'
FACES = ('north', 'south', 'east', 'west', 'up', 'down')
OPP = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'down', 'down': 'up'}

T = {'brick': K + 'brick', 'brick2': K + 'brick_alt', 'top': K + 'brick_top', 'iron': K + 'iron', 'plate': K + 'iron_plate',
     'band': K + 'band', 'brass': K + 'brass', 'grate': K + 'grate', 'glow': K + 'glow', 'mouth': K + 'mouth',
     'glass': K + 'glass', 'coal': K + 'coal', 'door': K + 'door', 'lava': V + 'lava_still'}


def box(frm, to, tex, faces=FACES, shade=True, uv=None, **per):
    """A cuboid; per= gives some faces another texture (up='top'); uv= pins a uv on every face."""
    el = {'from': list(frm), 'to': list(to), 'faces': {}}
    for f in faces:
        el['faces'][f] = {'texture': '#' + per.get(f, tex)}
        if uv:
            el['faces'][f]['uv'] = list(uv)
    if not shade:
        el['shade'] = False
    return el


def glow_plane(x0, y0, x1, y1, z, tex='glow', face='north'):
    """A flat lit face (embers behind a grate, down a bore): full bright, one face."""
    return box((x0, y0, z), (x1, y1, z), tex, faces=(face,), shade=False, uv=(0, 0, 16, 16))


def edges(skip=(), tex='iron', w=1.5, lo=0.0, hi=16.0):
    """The iron frame along a block's twelve edges, flush with its faces (the casing's brick sits 0.25 inside).
    skip names whole faces whose four edge bars are left off."""
    els = []
    a, b = lo, hi - w
    for x in (a, b):
        for z in (a, b):
            els.append(box((x, lo, z), (x + w, hi, z + w), tex))                        # uprights
    for y in (a, b):
        for z in (a, b):
            els.append(box((lo + w, y, z), (hi - w, y + w, z + w), tex))                # runs along x
        for x in (a, b):
            els.append(box((x, y, lo + w), (x + w, y + w, hi - w), tex))                # runs along z
    return els


def casing(open_faces=(), tex='brick', top='top'):
    """Seared brick 0.25 inside the iron edges; open_faces leaves those faces off (a door or bore is built there). The
    top and bottom are flush plates inside the edge bars (Jams 2026-11-08: the Casting Forge's underside showed through)."""
    faces = [f for f in FACES if f not in open_faces and f not in ('up', 'down')]
    els = [box((0.25, 0.25, 0.25), (15.75, 15.75, 15.75), tex, faces=faces)]
    els += [box((1.5, 0, 1.5), (14.5, 0, 14.5), top, faces=('down',)), box((1.5, 16, 1.5), (14.5, 16, 14.5), top, faces=('up',))]
    return els + edges()


def tub(frm, to, tex, t=1.0, floor=True, **per):
    (x0, y0, z0), (x1, y1, z1) = frm, to
    els = [box((x0, y0, z0), (x1, y0 + t, z1), tex, **per)] if floor else []
    yb = y0 + t if floor else y0
    els += [box((x0, yb, z0), (x1, y1, z0 + t), tex, **per), box((x0, yb, z1 - t), (x1, y1, z1), tex, **per),
            box((x0, yb, z0 + t), (x0 + t, y1, z1 - t), tex, **per), box((x1 - t, yb, z0 + t), (x1, y1, z1 - t), tex, **per)]
    return els


def ring_z(x0, y0, x1, y1, z0, z1, tex, t=1.0):
    """A square collar standing in the x-y plane."""
    return [box((x0, y1 - t, z0), (x1, y1, z1), tex), box((x0, y0, z0), (x1, y0 + t, z1), tex),
            box((x0, y0 + t, z0), (x0 + t, y1 - t, z1), tex), box((x1 - t, y0 + t, z0), (x1, y1 - t, z1), tex)]


def bore(z_face, depth, side='north', r=(4, 12), solid=False):
    """A bore into a block face at z_face (north face at 0, south at 16): an iron collar standing 0.75 proud, the bore's
    walls running depth px in, a dark end lit with embers. Returns elements for a north-facing bore (z grows inward)."""
    a, b = r
    els = ring_z(a - 1, a - 1, b + 1, b + 1, -0.75, 0.75, 'iron', t=1.5)               # the collar
    # The bore's walls: solid sooted slabs drawn on every side (Jams 2026-11-09: one-sided walls let the bricks round
    # the drain show through), on the dark middle of the mouth texture, not its brick-coloured rim.
    # (A duct's bores from several sides would cross as solid slabs, so its walls stay one-sided.)
    soot = (5, 5, 11, 11)
    f = lambda inner: FACES if solid else (inner,)
    # The walls' inner faces sit flush with the collar's inner edge (a + 0.5): photo booth 2026-12-07, a half-pixel slot
    # between collar and wall let the sky show through the bore.
    els += [box((a, a, 0.75), (b, a + 0.5, depth), 'mouth', faces=f('up'), uv=soot),
            box((a, b - 0.5, 0.75), (b, b, depth), 'mouth', faces=f('down'), uv=soot),
            box((a, a + 0.5, 0.75), (a + 0.5, b - 0.5, depth), 'mouth', faces=f('east'), uv=soot),
            box((b - 0.5, a + 0.5, 0.75), (b, b - 0.5, depth), 'mouth', faces=f('west'), uv=soot),
            box((a + 0.5, a + 0.5, depth), (b - 0.5, b - 0.5, depth), 'mouth', faces=('north',), uv=(0, 0, 16, 16))]
    return els


def turn(els, side):
    """Rotate north-facing elements to face another side (about the block centre; y and x turns as Minecraft's)."""
    if side == 'north':
        return els
    out = []
    for e in copy.deepcopy(els):
        f, t = e['from'], e['to']
        pts = [(f[0], f[1], f[2]), (t[0], t[1], t[2])]

        def tr(p):
            x, y, z = p
            if side == 'south':
                return (16 - x, y, 16 - z)
            if side == 'east':
                return (16 - z, y, x)
            if side == 'west':
                return (z, y, 16 - x)
            if side == 'up':
                return (x, 16 - z, y)
            if side == 'down':
                return (x, z, 16 - y)
        p0, p1 = tr(pts[0]), tr(pts[1])
        e['from'] = [min(p0[i], p1[i]) for i in range(3)]
        e['to'] = [max(p0[i], p1[i]) for i in range(3)]
        remap = {'south': {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'},
                 'east': {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north'},
                 'west': {'north': 'west', 'west': 'south', 'south': 'east', 'east': 'north'},
                 'up': {'north': 'up', 'up': 'south', 'south': 'down', 'down': 'north'},
                 'down': {'north': 'down', 'down': 'south', 'south': 'up', 'up': 'north'}}[side]
        nf = {}
        for k, v in e['faces'].items():
            v = dict(v)
            v.pop('uv', None) if 'uv' in v and v['uv'] != [0, 0, 16, 16] else None
            nf[remap.get(k, k)] = v
        e['faces'] = nf
        out.append(e)
    return out


# ---- the blocks ------------------------------------------------------------------------------------------------
def casting_forge(tier=''):
    """The Casting Forge as a kiln door: a brick arch with an iron door set 1.5 px back in it, a grated peep window
    glowing with the fire behind, two hinge straps and a ring handle. Tiers change the door's metal and its studs."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'brass', 'grate', 'glow', 'mouth')}
    t['door'] = K + 'forge_door' + tier
    t['strap'] = {'': K + 'iron', '_tempered': K + 'brass', '_resonant': K + 'iron_resonant'}[tier]
    t['stud'] = {'': K + 'brass', '_tempered': K + 'brass', '_resonant': 'relicforge:block/workshop/amethyst'}[tier]
    els = casing(open_faces=('north',))
    # The front: a stepped brick arch round a door 12 px wide, set 1.25 px back; a brick sill.
    els += [box((1.5, 1.5, 0.25), (2, 14.5, 1.25), 'brick', faces=('north', 'east')),
            box((14, 1.5, 0.25), (14.5, 14.5, 1.25), 'brick', faces=('north', 'west')),
            box((2, 13.5, 0.25), (14, 14.5, 1.25), 'brick', faces=('north', 'down')),
            box((2, 12.5, 0.25), (3.5, 13.5, 1.25), 'brick', faces=('north', 'down', 'east')),
            box((12.5, 12.5, 0.25), (14, 13.5, 1.25), 'brick', faces=('north', 'down', 'west')),
            box((2, 1.5, 0.25), (14, 1.5, 1.25), 'brick', faces=('up',))]
    # The door, painted 1:1 (kiln/forge_door*): its peep window (y 6-10) is see-through to the glow 1.5 px behind it.
    els += [box((2, 1.5, 1.25), (14, 13.5, 1.25), 'door', faces=('north',), uv=(2, 2.5, 14, 14.5)),
            glow_plane(5, 6, 11, 10, 2.75),
            box((5, 6, 1.25), (11, 6, 2.75), 'mouth', faces=('up',)), box((5, 10, 1.25), (11, 10, 2.75), 'mouth', faces=('down',)),
            box((5, 6, 1.25), (5, 10, 2.75), 'mouth', faces=('east',)), box((11, 6, 1.25), (11, 10, 2.75), 'mouth', faces=('west',))]
    els += [box((x, 6, 1.5), (x + 0.75, 10, 2.0), 'iron') for x in (6.75, 8.5)]                  # the window's bars
    # Hinge straps across from the jamb, standing proud, with studs; a ring handle on the right leaf.
    for y in (3, 10.75):
        els += [box((2, y, 0.5), (6.5, y + 1.25, 1.25), 'strap'), box((1.5, y - 0.25, 0.25), (2.5, y + 1.5, 1.25), 'strap')]
        els += [box((x, y + 0.375, 0.25), (x + 0.5, y + 0.875, 0.5), 'stud') for x in (3, 5)]
    els += [box((11, 5.25, 0.75), (12, 6.25, 1.25), 'iron'),                                      # the handle's boss
            box((10.75, 3.25, 0.5), (12.25, 3.75, 1.0), 'brass'), box((10.75, 3.75, 0.5), (11.25, 5.25, 1.0), 'brass'),
            box((11.75, 3.75, 0.5), (12.25, 5.25, 1.0), 'brass')]                                     # its ring
    # A keystone plate in the arch (the tier shows here too) and a smoke vent on top.
    els += [box((6.5, 13.5, 0), (9.5, 14.75, 0.25), 'stud')]
    els += [box((5, 15.75, 5), (11, 16.25, 11), 'iron', faces=('up', 'north', 'south', 'east', 'west')),
            box((6, 16.25, 6), (10, 16.25, 10), 'mouth', faces=('up',), uv=(0, 0, 16, 16))]
    return t, els


def drain():
    """A kiln casing bored through front to back: an iron collar round the bore, embers at its end (the kiln side
    bored too, so the metal's way out shows from inside)."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'mouth', 'brass')}
    t['glow'] = T['glow']
    els = casing(open_faces=('north', 'south'))
    for side in ('north', 'south'):
        face = [box((0.25, 0.25, 0.25), (15.75, 3, 0.25), 'brick', faces=('north',)),
                box((0.25, 13, 0.25), (15.75, 15.75, 0.25), 'brick', faces=('north',)),
                box((0.25, 3, 0.25), (3, 13, 0.25), 'brick', faces=('north',)),
                box((13, 3, 0.25), (15.75, 13, 0.25), 'brick', faces=('north',))]
        face += bore(0, 8, r=(4, 12), solid=True)
        els += turn(face, side)
    # A brass drip lip under the front collar.
    els += [box((6, 1.5, -1.25), (10, 2.5, 0.25), 'brass')]
    return t, els


def tank_parts():
    """The Kiln Tank as multipart pieces, so tanks that share a face read as one tank (Jams 2026-11-08): a lid when
    nothing is joined above, a floor when nothing is joined below, glass on each unjoined side (at 0.1, facing out), and
    iron corner posts only where neither of the corner's sides is joined (the post's top and bottom thirds only where the
    lid or floor is gone, so they never sit in the slabs). All north/west-based; the blockstate turns them. The contents
    are drawn by the liquids thread's renderer across a joined group (inner box 0.5-15.5 across; 2-14 up, or to the
    block's edge where joined)."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'glass')}
    lid = [box((0, 14, 0), (16, 16, 16), 'iron', up='top', down='top')]
    floor = [box((0, 0, 0), (16, 2, 16), 'iron', up='top', down='top')]
    # At 0.1, clear of the contents' faces at 0.5 (KilnTankRenderer.IN; same plane, same facing = flicker, Jams 2026-11-09).
    glass = [box((0, 0, 0.1), (16, 16, 0.1), 'glass', faces=('north',))]
    post = [box((0, 2, 0), (1.5, 14, 1.5), 'iron')]
    post_top = [box((0, 14, 0), (1.5, 16, 1.5), 'iron')]
    post_bottom = [box((0, 0, 0), (1.5, 2, 1.5), 'iron')]
    return t, lid, floor, glass, post, post_top, post_bottom


def tank_item(lid, floor, glass, post, post_top, post_bottom):
    """A lone tank for the hand and the inventory, lava standing three quarters up (no renderer draws an item's fill)."""
    els = lid + floor + glass + turn(glass, 'east') + turn(glass, 'south') + turn(glass, 'west')
    for side in ('north', 'east', 'south', 'west'):
        els += turn(post, side)
    els += [box((0.75, 2, 0.75), (15.25, 11, 15.25), 'fuel', faces=('north', 'south', 'east', 'west', 'up'), shade=False,
                uv=(0, 0, 16, 16))]
    return els


def duct_parts():
    """The Kiln Duct as multipart pieces: the iron edges, and for each side either a plain brick face or a port.

    Jams 2026-12-12: everything stays inside the block's own cell (the old collar stood 0.75 out with brass bolts past it,
    and the zfight pass stretched the old bores' crossing walls out of the block as dark slabs), and the inside is one
    closed passage of 7 x 7 px. A port is a recessed brick ring, an iron collar flush with the frame (bolts on its face),
    and a tunnel running in to the middle chamber (4.5-11.5 each way); every side not joined closes that chamber with a
    riveted iron plate, so a straight run is a tube, a corner an elbow, a tee a tee. No two pieces' faces share a plane over any
    area, so tools/zfight.py leaves them alone."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'plate', 'brass')}
    a, b, mid = 4.5, 11.5, 4.5           # tunnel bore and where the chamber starts
    core = edges()
    plain = {}
    port = {}
    for side in FACES:
        cap = [box((a, a, mid), (b, b, mid), 'plate', faces=('south',), uv=(0, 0, 16, 16))]
        plain[side] = [box((0.25, 0.25, 0.25), (15.75, 15.75, 0.25), 'brick' if side not in ('up', 'down') else 'top',
                           faces=('north',))] + cap
        z = 1.0                               # the port's brick sits back inside the frame
        face = [box((0.25, 0.25, z), (15.75, 3, z), 'brick', faces=('north',)),
                box((0.25, 13, z), (15.75, 15.75, z), 'brick', faces=('north',)),
                box((0.25, 3, z), (3, 13, z), 'brick', faces=('north',)),
                box((13, 3, z), (15.75, 13, z), 'brick', faces=('north',))]
        face += ring_z(3, 3, 13, 13, 0.25, 1.75, 'iron', t=1.5)                         # the collar
        face += [box((x, y, 0), (x + 1, y + 1, 0.25), 'brass') for x in (3.25, 11.75) for y in (3.25, 11.75)]  # bolts
        # The tunnel in to the chamber: four walls of riveted iron plate facing inward, each its own facet (the
        # face shading tells floor, walls and roof apart; the old soot was one flat black).
        w = (0, 10, 16, 16)                  # the plate's lower band, rivets along its foot
        face += [box((a, a, 1.75), (b, a, mid), 'plate', faces=('up',), uv=w),
                 box((a, b, 1.75), (b, b, mid), 'plate', faces=('down',), uv=w),
                 box((a, a, 1.75), (a, b, mid), 'plate', faces=('east',), uv=w),
                 box((b, a, 1.75), (b, b, mid), 'plate', faces=('west',), uv=w)]
        port[side] = face
    return t, core, plain, port


def faucet():
    """Hangs on a drain's face (back toward z 16, pointing north), one iron body (Jams 2026-11-08: the spigot looked loose):
    a bolted flange that stops at z 15.2, clear of the drain's collar standing 0.75 into this cell (it fought the collar);
    an open iron trough running out over the block's middle, and the spigot turned straight down under its end, its mouth
    x 6-10, z 6-10, bottom y 4, with a brass collar; a brass valve wheel on a valve body bridging the trough's walls."""
    t = {k: T[k] for k in ('iron', 'plate', 'brass', 'mouth', 'top')}
    els = [box((3.5, 4.5, 14), (12.5, 12.5, 15.2), 'plate')]
    els += [box((x, y, 13.75), (x + 1, y + 1, 14), 'brass') for x in (4, 11) for y in (5, 11)]        # flange bolts
    # The trough: floor y 7-8 from the flange to the spigot, walls to y 10.
    els += [box((5.5, 7, 6), (10.5, 8, 14), 'iron', up='top'),
            box((5.5, 8, 6), (6.5, 10, 14), 'iron'), box((9.5, 8, 6), (10.5, 10, 14), 'iron'),
            box((6.5, 8, 6), (9.5, 10, 7), 'iron')]                                                    # its end wall
    # The spigot: straight down from under the trough's end; dark inside at its mouth.
    els += [box((6, 4, 6), (10, 7, 10), 'iron', down='mouth'),
            box((5.75, 5, 5.75), (10.25, 6, 10.25), 'brass')]
    # The valve: a stem across the trough's middle, a wheel of four spokes over it.
    els += [box((5.5, 10, 10.25), (10.5, 11, 11.75), 'iron'),                # a bridge across the trough's walls
            box((7.25, 11, 10.25), (8.75, 12, 11.75), 'iron'),             # the valve body on it
            box((7.5, 12, 10.5), (8.5, 12.25, 11.5), 'iron'),
            box((5.5, 12.25, 10.5), (10.5, 13.25, 11.5), 'brass'), box((7.5, 12.25, 8.5), (8.5, 13.25, 13.5), 'brass'),
            box((7, 12.5, 10), (9, 13.5, 12), 'iron')]
    return t, els


def spout():
    """Hangs under a channel: a brick cup taking the run (top at 16), an iron band, a neck narrowing to a brass-tipped
    iron nozzle centred over the table below (x 7-9, bottom y 0)."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'brass', 'mouth')}
    els = tub((4, 11, 4), (12, 16, 12), 'brick', t=1.25, up='top')
    els += [box((5.25, 12.24, 5.25), (10.75, 12.26, 10.75), 'mouth', faces=('up',), uv=(0, 0, 16, 16))]
    els += [box((3.75, 13, 3.75), (12.25, 14, 12.25), 'iron', faces=('north', 'south', 'east', 'west', 'down')),
            box((3.75, 15, 3.75), (12.25, 15.5, 12.25), 'iron', faces=('north', 'south', 'east', 'west', 'down'))]
    els += [box((5.5, 7, 5.5), (10.5, 11, 10.5), 'iron', up='mouth'),                         # the neck
            box((5.25, 8.5, 5.25), (10.75, 9.5, 10.75), 'brass'),
            box((6.5, 3, 6.5), (9.5, 7, 9.5), 'iron'),
            box((7, 0, 7), (9, 3, 9), 'brass', down='mouth')]                                    # the nozzle
    return t, els


def channel_parts():
    """The Pour Channel as multipart pieces (all facing north; turned for the other sides): its middle (floor, or the
    floor round a 4x4 hole when something waits below), a corner post at each corner, and per side either an open arm
    (floor, two walls, an iron clamp) or a closed end."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'mouth')}
    floor = [box((5, 0, 5), (11, 2, 11), 'brick', up='top')]
    hole = [box((5, 0, 5), (11, 2, 6), 'brick', up='top'), box((5, 0, 10), (11, 2, 11), 'brick', up='top'),
            box((5, 0, 6), (6, 2, 10), 'brick', up='top'), box((10, 0, 6), (11, 2, 10), 'brick', up='top'),
            box((6, 0.01, 6), (10, 0.01, 10), 'mouth', faces=('up',), uv=(0, 0, 16, 16))]
    posts = [box((x, 0, z), (x + 2, 5, z + 2), 'brick', up='top') for x in (3, 11) for z in (3, 11)]
    arm = [box((5, 0, 0), (11, 2, 5), 'brick', up='top', faces=('up', 'down', 'north')),
           box((3, 0, 0), (5, 5, 3), 'brick', up='top'), box((11, 0, 0), (13, 5, 3), 'brick', up='top'),
           box((2.75, 0.5, 0.75), (3, 4.5, 2), 'iron', faces=('west', 'north', 'south', 'up', 'down')),
           box((13, 0.5, 0.75), (13.25, 4.5, 2), 'iron', faces=('east', 'north', 'south', 'up', 'down'))]
    end = [box((5, 0, 3), (11, 5, 5), 'brick', up='top')]
    return t, floor, hole, posts, arm, end


def basin():
    """A deep brick basin (floor y 3, rim y 14) on a plinth, iron corners and a band under the rim, brass feet."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'brass')}
    els = [box((1, 0, 1), (15, 3, 15), 'brick', up='top')]
    els += tub((0, 3, 0), (16, 14, 16), 'brick', t=2, floor=False, up='top')
    els += [box((x, 3, z), (x + 1.5, 14.5, z + 1.5), 'iron') for x in (-0.25, 14.75) for z in (-0.25, 14.75)]
    els += [box((1.25, 12, -0.25), (14.75, 13, 0), 'iron', faces=('north', 'up', 'down')),
            box((1.25, 12, 16), (14.75, 13, 16.25), 'iron', faces=('south', 'up', 'down')),
            box((-0.25, 12, 1.25), (0, 13, 14.75), 'iron', faces=('west', 'up', 'down')),
            box((16, 12, 1.25), (16.25, 13, 14.75), 'iron', faces=('east', 'up', 'down'))]
    els += [box((x, 0, z), (x + 3, 1, z + 3), 'brass') for x in (0, 13) for z in (0, 13)]
    els += [box((x + 0.5, 1, z + 0.5), (x + 2.5, 3, z + 2.5), 'iron') for x in (0, 13) for z in (0, 13)]
    return t, els


def casting_table():
    """A thick brick top (seat at y 13, inside an iron rim) on four brick legs with iron feet and a cross stretcher;
    a brass pour gate notched in the rim's front."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'brass')}
    els = [box((0, 9, 0), (16, 13, 16), 'brick', up='top')]
    els += [box((0, 13, 0), (16, 14, 1), 'iron'), box((0, 13, 15), (16, 14, 16), 'iron'),
            box((0, 13, 1), (1, 14, 15), 'iron'), box((15, 13, 1), (16, 14, 15), 'iron')]
    els += [box((-0.25, 9.5, -0.25), (16.25, 10.5, 16.25), 'iron', faces=('north', 'south', 'east', 'west', 'down'))]
    for x, z in ((1, 1), (12, 1), (1, 12), (12, 12)):
        els += [box((x, 1, z), (x + 3, 9, z + 3), 'brick'),
                box((x - 0.5, 0, z - 0.5), (x + 3.5, 1.5, z + 3.5), 'iron')]
    els += [box((4, 3.5, 2), (12, 5, 3.5), 'brick', up='top'), box((4, 3.5, 12.5), (12, 5, 14), 'brick', up='top'),
            box((2, 3.5, 4), (3.5, 5, 12), 'brick', up='top'), box((12.5, 3.5, 4), (14, 5, 12), 'brick', up='top')]
    els += [box((7, 13, -0.25), (9, 14.25, 1), 'brass')]
    return t, els


def chimney():
    """A seared brick stack: a broad foot, the flue, iron bands, an iron cap over a glowing throat."""
    t = {k: T[k] for k in ('brick', 'top', 'iron', 'mouth', 'brass')}
    t['glow'] = T['glow']
    els = [box((1, 0, 1), (15, 5, 15), 'brick', up='top')]
    els += [box((0.75, 4, 0.75), (15.25, 5, 15.25), 'iron', faces=('north', 'south', 'east', 'west', 'up', 'down'))]
    els += [box((3, 5, 3), (13, 14, 13), 'brick', up='top', faces=('north', 'south', 'east', 'west', 'down'))]
    els += [box((2.75, 9, 2.75), (13.25, 10, 13.25), 'iron', faces=('north', 'south', 'east', 'west', 'up', 'down'))]
    els += tub((2.5, 13, 2.5), (13.5, 16, 13.5), 'iron', t=1.25, floor=False)
    els += [box((3.75, 13.5, 3.75), (12.25, 13.5, 12.25), 'mouth', faces=('up',), uv=(0, 0, 16, 16))]
    els += [box((x, 12.5, z), (x + 1, 13, z + 1), 'brass') for x in (3, 12) for z in (3, 12)]
    return t, els


# ---- writing -----------------------------------------------------------------------------------------------------
# Workshop review (2026-11-13): the look a Kiln Drain or Duct takes from the wall stone round it (block.forge.KilnWall
# names the same looks): the brick and top textures swapped for the stone's own, the iron, brass and bore kept.
STONES = {'mossy': 'mossy_stone_bricks', 'andesite': 'polished_andesite', 'granite': 'polished_granite',
          'diorite': 'polished_diorite', 'bricks': 'bricks', 'mud': 'mud_bricks', 'sandstone': 'cut_sandstone', 'tuff': 'tuff',
          'calcite': 'calcite', 'netherrack': 'netherrack', 'deepslate': 'deepslate_bricks', 'copper': 'cut_copper',
          'nether_bricks': 'nether_bricks', 'blackstone': 'polished_blackstone_bricks', 'basalt': 'smooth_basalt',
          'quartz': 'quartz_bricks', 'dripstone': 'dripstone_block', 'amethyst': 'amethyst_block',
          'prismarine': 'prismarine_bricks', 'gilded': 'gilded_blackstone', 'obsidian': 'obsidian', 'magma': 'magma',
          'end_stone': 'end_stone_bricks', 'netherite': 'netherite_block', 'sculk': 'sculk'}


def stone_model(parent, stone):
    """A fitting's model in a wall stone's look: the parent with its brick swapped."""
    tex = V + STONES[stone]
    return {'parent': f'relicforge:block/{parent}', 'render_type': 'minecraft:cutout', 'textures': {'brick': tex, 'top': tex, 'particle': tex}}


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=1)
        f.write('\n')


def model(textures, elements, translucent=False):
    t = dict(textures)
    t.setdefault('particle', textures.get('brick', next(iter(textures.values()))))
    mo = {'parent': 'block/block', 'render_type': 'minecraft:cutout', 'textures': t, 'elements': copy.deepcopy(elements)}
    fit_uvs(mo)
    return zfight.tidy(mo)


def part_model(textures, elements):
    """A multipart piece: no parent (display comes from the item model), still cutout."""
    mo = model(textures, elements)
    mo.pop('parent')
    mo['textures'].pop('particle', None)
    mo['textures']['particle'] = textures.get('brick')
    return mo


def facing_variants(name, extra='', y_of=None):
    out = {}
    for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        v = {'model': f'relicforge:block/{name}'}
        if y:
            v['y'] = y
        out[f'facing={facing}' + extra] = v
    return out


ROT = {'north': (0, 0), 'east': (0, 90), 'south': (0, 180), 'west': (0, 270), 'up': (270, 0), 'down': (90, 0)}


def main():
    kiln_textures.write_all()
    # Casting Forge, three tiers.
    variants = {}
    for tier, name in (('', 'crude'), ('_tempered', 'tempered'), ('_resonant', 'resonant')):
        t, els = casting_forge(tier)
        write(f'{A}/models/block/relic_forge{tier}.json', model(t, els))
        for k, v in facing_variants(f'relic_forge{tier}').items():
            variants[f'{k},tier={name}'] = v
    write(f'{A}/blockstates/relic_forge.json', {'variants': variants})

    # Kiln Drain: one model a wall stone look.
    t, els = drain()
    write(f'{A}/models/block/kiln_drain.json', model(t, els))
    write(f'{A}/models/item/kiln_drain.json', {'parent': 'relicforge:block/kiln_drain'})
    variants = facing_variants('kiln_drain', ',wall=seared')
    for stone in STONES:
        write(f'{A}/models/block/kiln/stone/kiln_drain_{stone}.json', stone_model('kiln_drain', stone))
        variants.update(facing_variants(f'kiln/stone/kiln_drain_{stone}', f',wall={stone}'))
    write(f'{A}/blockstates/kiln_drain.json', {'variants': variants})

    singles = {'faucet': faucet, 'output_spout': spout, 'casting_basin': basin,
               'casting_table': casting_table, 'forge_chimney': chimney}
    for name, fn in singles.items():
        t, els = fn()
        write(f'{A}/models/block/{name}.json', model(t, els))
        write(f'{A}/blockstates/{name}.json', {'variants': facing_variants(name)})
        write(f'{A}/models/item/{name}.json', {'parent': f'relicforge:block/{name}'})

    # Kiln Tank: multipart, joined tanks read as one (no frames or glass between them); no contents in the models.
    t, lid, floor, glass, post, post_top, post_bottom = tank_parts()
    for n, els in (('lid', lid), ('floor', floor), ('glass', glass), ('post', post), ('post_top', post_top),
                   ('post_bottom', post_bottom)):
        write(f'{A}/models/block/kiln_tank_{n}.json', part_model(t, els))
    for fill in range(5):  # the old per-fill models are gone
        for lava in ('', '_lava'):
            old = f'{A}/models/block/kiln_tank_{fill}{lava}.json'
            if os.path.exists(old):
                os.remove(old)
    mp = [{'when': {'up': 'false'}, 'apply': {'model': 'relicforge:block/kiln_tank_lid'}},
          {'when': {'down': 'false'}, 'apply': {'model': 'relicforge:block/kiln_tank_floor'}}]
    corner = {'north': 'west', 'east': 'north', 'south': 'east', 'west': 'south'}   # a piece's two sides, turned
    for side in ('north', 'east', 'south', 'west'):
        y = ROT[side][1]
        a = lambda m: dict({'model': f'relicforge:block/kiln_tank_{m}'}, **({'y': y} if y else {}))
        mp.append({'when': {side: 'false'}, 'apply': a('glass')})
        both = {side: 'false', corner[side]: 'false'}
        mp.append({'when': both, 'apply': a('post')})
        mp.append({'when': dict(both, up='true'), 'apply': a('post_top')})
        mp.append({'when': dict(both, down='true'), 'apply': a('post_bottom')})
    write(f'{A}/blockstates/kiln_tank.json', {'multipart': mp})
    t['fuel'] = T['lava']
    write(f'{A}/models/block/kiln_tank.json', model(t, tank_item(lid, floor, glass, post, post_top, post_bottom)))
    write(f'{A}/models/item/kiln_tank.json', {'parent': 'relicforge:block/kiln_tank'})

    # Kiln Duct: multipart, a bore on every joined side (automatic corners), plain brick elsewhere.
    t, core, plain, port = duct_parts()
    write(f'{A}/models/block/kiln_duct_core.json', part_model(t, core))
    write(f'{A}/models/block/kiln_duct_plain.json', part_model(t, plain['north']))
    write(f'{A}/models/block/kiln_duct_plain_top.json', part_model(t, plain['up']))
    write(f'{A}/models/block/kiln_duct_port.json', part_model(t, port['north']))
    mp = [{'apply': {'model': 'relicforge:block/kiln_duct_core'}}]
    for stone in ['seared'] + list(STONES):
        if stone != 'seared':
            for piece in ('plain', 'plain_top', 'port'):
                write(f'{A}/models/block/kiln/stone/kiln_duct_{piece}_{stone}.json', stone_model(f'kiln_duct_{piece}', stone))
        for side in FACES:
            x, y = ROT[side]
            for on, piece in (('true', 'port'), ('false', 'plain_top' if side in ('up', 'down') else 'plain')):
                a = {'model': f'relicforge:block/kiln_duct_{piece}' if stone == 'seared'
                     else f'relicforge:block/kiln/stone/kiln_duct_{piece}_{stone}'}
                if x:
                    a['x'] = x
                if y:
                    a['y'] = y
                mp.append({'when': {side: on, 'wall': stone}, 'apply': a})
    write(f'{A}/blockstates/kiln_duct.json', {'multipart': mp})
    # The item: a duct bored front to back (a straight run).
    whole = core + turn(plain['north'], 'east') + turn(plain['north'], 'west') \
        + turn(plain['up'], 'up') + turn(plain['up'], 'down') + port['north'] + turn(port['north'], 'south')
    write(f'{A}/models/block/kiln_duct.json', model(t, whole))
    write(f'{A}/models/item/kiln_duct.json', {'parent': 'relicforge:block/kiln_duct'})

    # Pour Channel: multipart, an arm on every joined side (automatic corners), a hole when something waits below.
    t, floor, hole, posts, arm, end = channel_parts()
    for n, els in (('floor', floor), ('hole', hole), ('posts', posts), ('arm', arm), ('end', end)):
        write(f'{A}/models/block/pour_channel_{n}.json', part_model(t, els))
    mp = [{'apply': {'model': 'relicforge:block/pour_channel_posts'}},
          {'when': {'down': 'false'}, 'apply': {'model': 'relicforge:block/pour_channel_floor'}},
          {'when': {'down': 'true'}, 'apply': {'model': 'relicforge:block/pour_channel_hole'}}]
    for side in ('north', 'east', 'south', 'west'):
        _, y = ROT[side]
        for on, piece in (('true', 'arm'), ('false', 'end')):
            a = {'model': f'relicforge:block/pour_channel_{piece}'}
            if y:
                a['y'] = y
            mp.append({'when': {side: on}, 'apply': a})
    write(f'{A}/blockstates/pour_channel.json', {'multipart': mp})
    whole = floor + posts + arm + turn(arm, 'south') + turn(end, 'east') + turn(end, 'west')
    write(f'{A}/models/block/pour_channel.json', model(t, whole))
    write(f'{A}/models/item/pour_channel.json', {'parent': 'relicforge:block/pour_channel'})


if __name__ == '__main__':
    main()
