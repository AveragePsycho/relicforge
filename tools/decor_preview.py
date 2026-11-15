#!/usr/bin/env python3
"""Decor palette previews (create-tier plan 05): tiling sheets, a room corner per place, and the Swatch items.

  python3 tools/decor_preview.py <out dir>

Writes tiling_walls.png (every full block as a 6 x 4 wall, seen straight on), tiling_floors.png (6 x 6, from above),
corner_<place>.png (floor, a 3-high wall with skirting and crown, ceiling, a lamp, stairs and a slab) and swatches.png.
Uses tools/workshop_preview.py's Scene (needs VANILLA, see there).
"""
import os, sys

sys.path.insert(0, os.path.dirname(__file__))
from workshop_preview import Scene, World, sheet  # noqa: E402
from PIL import Image, ImageDraw  # noqa: E402
import gen_decor  # noqa: E402

R = 'relicforge:'


def part(y, h):
    """The decor wallpaper's part for row y of a wall h high (DecorPanelBlock.Part.of)."""
    above, below = y < h - 1, y > 0
    return 'mid' if above and below else 'base' if above else 'crown' if below else 'single'


def full_blocks():
    return [e for e in gen_decor.DECOR if e['kind'] in ('cube', 'panel')]


def wall_sheet(path):
    cells = []
    for e in full_blocks():
        sc = Scene()
        for x in range(6):
            for y in range(4):
                props = {'part': part(y, 4)} if e['kind'] == 'panel' else {}
                sc.put((x, y, 0), R + e['id'], **props)
        cells.append(sc.render(size=(400, 280), px=60, yaw=180, pitch=0, ss=1, label=e['name']))
    sheet(cells, 3, path)


def floor_sheet(path):
    cells = []
    for e in full_blocks():
        sc = Scene()
        for x in range(6):
            for z in range(6):
                sc.put((x, 0, z), R + e['id'], **({'part': 'mid'} if e['kind'] == 'panel' else {}))
        cells.append(sc.render(size=(400, 400), px=60, yaw=180, pitch=90, ss=1, label=e['name']))
    sheet(cells, 4, path)


def room(floor, wall, ceiling=None, h=3, n=6, wall_props=None):
    """An L of wall on the north and west sides of an n x n floor, h high, with a 2-wide ceiling strip along the walls."""
    sc = Room()
    for x in range(n):
        for z in range(n):
            sc.put((x, 0, z), floor)
    for i in range(-1, n):
        for y in range(1, h + 1):
            props = wall_props(y - 1, h) if wall_props else {}
            sc.put((i, y, -1), wall, **props)
            sc.put((-1, y, i), wall, **props)
    if ceiling:
        for x in range(-1, n):
            for z in range(-1, n):
                if x <= 0 or z <= 0:
                    sc.put((x, h + 1, z), ceiling)
    return sc


class Room(World):
    """A World whose put() replaces what is at a position (a lamp set into a wall or ceiling)."""
    def put(self, pos, block, **props):
        self.set(pos, block, **props)
        return self

    def without_floor(self):
        w = Room()
        w.at = {p: v for p, v in self.at.items() if p[1] > 0}
        return w


def views(sc, path, label):
    """Two views of a corner: from inside the room looking down at it, and from the floor looking up into it."""
    down = sc.scene().render(size=(560, 520), px=52, yaw=315, pitch=30, label=label)
    up = sc.without_floor().scene().render(size=(560, 520), px=52, yaw=315, pitch=-25, label='looking up (floor left out)')
    sheet([down, up], 2, path)


def corners(out):
    paper = lambda y, h: {'part': part(y, h)}
    # The workshop: seared tile floor, seared brick walls with a sooted course, stairs, a slab and a wall.
    sc = room(R + 'decor_seared_tile', R + 'decor_seared_brick')
    for i in range(6):
        sc.put((i, 3, -1), R + 'decor_sooted_seared_brick')
        sc.put((-1, 3, i), R + 'decor_sooted_seared_brick')
    for x in (1, 2, 3):
        sc.put((x, 1, 0), R + 'decor_seared_brick_stairs', facing='south', half='bottom', shape='straight')
    sc.put((4, 1, 0), R + 'decor_seared_tile_slab', type='bottom')
    sc.put((0, 1, 3), R + 'decor_sooted_seared_brick_wall', up='true', south='low', north='none', east='none', west='none')
    sc.put((0, 1, 4), R + 'decor_sooted_seared_brick_wall', up='true', north='low', south='none', east='none', west='none')
    views(sc, f'{out}/corner_workshop.png', 'Workshop')
    # The Lobby: carpet, wallpaper with skirting and crown, ceiling tiles with a light panel, a ceiling-tile step and slab.
    sc = room(R + 'decor_office_carpet', R + 'decor_yellowed_wallpaper', R + 'decor_ceiling_tile', wall_props=paper)
    for y in range(1, 4):
        sc.put((-1, y, 2), R + 'decor_yellowed_lattice_wallpaper', part=part(y - 1, 3))
        sc.put((-1, y, 3), R + 'decor_yellowed_lattice_wallpaper', part=part(y - 1, 3))
    sc.put((0, 4, 0), R + 'decor_light_panel', facing='down', powered='false')
    sc.put((3, 1, 0), R + 'decor_office_carpet_thin')
    sc.put((4, 1, 0), R + 'decor_office_carpet_thin')
    sc.put((2, 1, 2), R + 'decor_ceiling_tile_slab', type='bottom')
    sc.put((0, 1, 4), R + 'decor_ceiling_tile_stairs', facing='west', half='bottom', shape='straight')
    sc.put((3, 2, -1), R + 'decor_light_panel', facing='south', powered='true')
    views(sc, f'{out}/corner_lobby.png', 'Lobby (ceiling light lit, wall light switched off)')
    # The Pool Rooms: tile, a trim course, pool lights on the wall and the floor, steps down into the pool.
    sc = room(R + 'decor_pool_tile', R + 'decor_pool_tile')
    for i in range(6):
        sc.put((i, 2, -1), R + 'decor_pool_tile_trim')
        sc.put((-1, 2, i), R + 'decor_pool_tile_trim')
    sc.put((2, 3, 0), R + 'decor_pool_light', facing='south', powered='false', waterlogged='false')
    sc.put((0, 3, 3), R + 'decor_pool_light', facing='east', powered='false', waterlogged='false')
    sc.put((4, 1, 4), R + 'decor_pool_light', facing='up', powered='false', waterlogged='false')
    for x in (1, 2, 3):
        sc.put((x, 1, 0), R + 'decor_pool_tile_trim_stairs', facing='south', half='bottom', shape='straight')
    sc.put((0, 1, 2), R + 'decor_pool_tile_slab', type='bottom')
    sc.put((0, 1, 3), R + 'decor_pool_tile_wall', up='true', north='none', south='none', east='none', west='none')
    views(sc, f'{out}/corner_pool_rooms.png', 'Pool Rooms')


def swatches(out):
    cells = []
    for place in ('lobby', 'pool_rooms'):
        for yaw, pitch in ((225, 30), (135, 35), (200, 60)):
            sc = Scene().put_model((0, 0, 0), f'relicforge:item/swatch_{place}')
            cells.append(sc.render(size=(260, 220), px=170, yaw=yaw, pitch=pitch,
                                   label=gen_decor.SWATCH_NAMES[place] if yaw == 225 else ''))
    sheet(cells, 3, f'{out}/swatches.png')


def lamps(out):
    cells = []
    for name, extra in (('decor_light_panel', {}), ('decor_pool_light', {'waterlogged': 'false'})):
        for powered in ('false', 'true'):
            sc = Scene().put((0, 0, 0), R + name, facing='south', powered=powered, **extra)
            cells.append(sc.render(size=(220, 220), px=150, yaw=330, pitch=20,
                                   label=('lit' if powered == 'false' else 'switched off')))
    sheet(cells, 4, f'{out}/lamps.png')


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'build/decor'
    os.makedirs(out, exist_ok=True)
    wall_sheet(f'{out}/tiling_walls.png')
    floor_sheet(f'{out}/tiling_floors.png')
    corners(out)
    swatches(out)
    lamps(out)
    print(out)
