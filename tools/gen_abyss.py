"""Abyss step 1 (backrooms/abyss/abyss-design.md): the blocks the Abyss adds.

- air_bladder: a pale veined sac, full (faintly lit) or burst and hanging slack.
- deep_end_drain: the Pool Rooms' deep-end drain, a steel grate over dark moving water, set in the pool's blue tile.
- abyss_prop: a hanging chain, an upturned lifeboat's faded orange planking and its gunwale, a buoy's red and white
  bands (weathered paint, rust weeping from rivets), a caged brass lamp on a chain.
Abyss step 2: a black cable, a bare bulb on one (lit, dead), an anchor chain's rusted iron, the Riser's lift controls.
Run: python3 tools/gen_abyss.py
"""
import os, sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_backrooms import h, shade, mix, tex, state, model  # noqa: E402

SAC = (214, 206, 186)
VEIN = (168, 112, 108)


def bladder(x, y):
    c = shade(SAC, 0.86 + 0.12 * h(x, y, 401))
    # Veins: thin dark-pink lines wandering down the sac.
    if (x + int(3 * h(0, y // 3, 402))) % 5 == 0 and h(x, y, 403) > 0.25:
        c = mix(c, VEIN, 0.55)
    # A sheen high on one side.
    if 3 <= x <= 5 and 3 <= y <= 6:
        c = mix(c, (250, 248, 238), 0.45)
    return c


def bladder_spent(x, y):
    c = shade(mix(SAC, (120, 108, 96), 0.45), 0.8 + 0.15 * h(x, y, 404))
    if (x + y // 2) % 3 == 0:  # wrinkles
        c = shade(c, 0.78)
    return c


STEEL = (112, 118, 122)
DARK = (14, 26, 30)


def drain(x, y):
    # A square grate: a frame round the edge, slots running across, dark water moving under them.
    if x in (0, 15) or y in (0, 15):
        return shade(STEEL, 0.75 + 0.1 * h(x, y, 410))
    if y % 3 == 0:
        return shade(STEEL, 0.9 + 0.1 * h(x, y, 411))
    return shade(DARK, 0.8 + 0.4 * h(x // 2, y, 412))


ORANGE = (196, 104, 44)
PAINT_WORN = (150, 120, 96)


def hull(x, y):
    # Planks running across, faded orange paint flaking to grey wood, a dark seam between boards.
    if y % 4 == 3:
        return shade(ORANGE, 0.45)
    c = shade(ORANGE, 0.7 + 0.15 * h(x, y // 4, 420))
    if h(x // 2, y, 421) > 0.72:
        c = shade(PAINT_WORN, 0.8 + 0.15 * h(x, y, 422))
    return c


def buoy(paint):
    def fn(x, y):
        c = shade(paint, 0.72 + 0.14 * h(x, y // 2, 430))
        # Rivets along the seams, rust weeping down from them.
        if y in (1, 14) and x % 4 == 1:
            return shade((90, 60, 40), 0.9)
        if x % 4 == 1 and y > 1 and h(x, 0, 431) > 0.4 and y < 2 + 9 * h(x, 1, 432):
            return mix(c, (120, 64, 34), 0.5)
        return c
    return fn


IRON = (58, 62, 66)


def chain(x, y):
    # Two rows of links down the middle, seen side-on and edge-on in turn; clear round them.
    if not 6 <= x <= 9:
        return (0, 0, 0, 0)
    link = y % 8
    side_on = link < 5
    if side_on and (x in (6, 9) or link in (0, 4)):
        return shade(IRON, 0.85 + 0.25 * h(x, y, 440))
    if not side_on and x in (7, 8):
        return shade(IRON, 0.7 + 0.2 * h(x, y, 441))
    return (0, 0, 0, 0)


BRASS = (168, 132, 64)
GLOW = (255, 226, 160)


def lamp(x, y):
    # A brass cage over a frosted bulb: bars every third pixel, the glass glowing between them.
    if y < 2 or y > 13:
        return shade(BRASS, 0.75 + 0.2 * h(x, y, 450))
    if x % 4 == 0:
        return shade(BRASS, 0.85 + 0.2 * h(x, y, 451))
    return shade(GLOW, 0.9 + 0.1 * h(x, y, 452))


CABLE = (24, 24, 26)


def cable(x, y):
    # A black rubber cable down the middle, a faint highlight down one side.
    if not 7 <= x <= 8:
        return (0, 0, 0, 0)
    return shade(CABLE, (1.3 if x == 7 else 0.9) + 0.15 * h(x, y, 460))


def bulb(lit):
    def fn(x, y):
        # The glass: warm and glowing, or grey and dead with a dark filament.
        if lit:
            c = mix((255, 236, 180), (255, 250, 230), h(x, y, 470))
            return c if not (7 <= x <= 8 and 6 <= y <= 9) else (255, 255, 245, 255)
        c = shade((150, 150, 140), 0.8 + 0.15 * h(x, y, 471))
        return shade(c, 0.5) if 7 <= x <= 8 and 6 <= y <= 9 else c
    return fn


RUST = (112, 62, 38)


def iron(x, y):
    # Old iron gone to rust: dark mottled metal, orange blooms, pitting.
    c = shade((96, 88, 82), 0.8 + 0.3 * h(x // 2, y // 2, 480))
    if h(x // 3, y // 3, 481) > 0.55:
        c = mix(c, shade(RUST, 0.8 + 0.4 * h(x, y, 482)), 0.7)
    if h(x, y, 483) > 0.93:
        c = shade(c, 0.55)
    return c


def lift(x, y):
    # A steel panel in a brass frame: a dial at the top, two round buttons under it (up, lit; down).
    if x in (0, 15) or y in (0, 15):
        return shade(BRASS, 0.8 + 0.2 * h(x, y, 490))
    c = shade(STEEL, 0.85 + 0.1 * h(x, y, 491))
    if (x - 7.5) ** 2 + (y - 4.5) ** 2 < 9:
        return (230, 222, 196, 255) if not (x == 7 and 3 <= y <= 4) else (30, 30, 30, 255)
    if (x - 7.5) ** 2 + (y - 9) ** 2 < 3:
        return (255, 196, 96, 255)
    if (x - 7.5) ** 2 + (y - 12.5) ** 2 < 3:
        return shade(BRASS, 0.9)
    return c


def main():
    tex("air_bladder", bladder)
    tex("air_bladder_spent", bladder_spent)
    tex("deep_end_drain", drain)
    tex("lifeboat_hull", hull)
    tex("buoy_red", buoy((168, 40, 32)))
    tex("buoy_white", buoy((214, 210, 196)))
    tex("abyss_chain", chain)
    tex("abyss_lamp", lamp)
    tex("abyss_cable", cable)
    tex("abyss_bulb", bulb(True))
    tex("abyss_bulb_dead", bulb(False))
    tex("anchor_iron", iron)
    tex("riser_lift", lift)

    planes = [{"from": [8, 0, 0], "to": [8, 16, 16], "faces": {d: {"texture": "#chain"} for d in ("east", "west")}},
              {"from": [0, 0, 8], "to": [16, 16, 8], "faces": {d: {"texture": "#chain"} for d in ("north", "south")}}]
    model("abyss_chain", {"parent": "minecraft:block/block", "ambientocclusion": False, "render_type": "minecraft:cutout",
                          "textures": {"particle": "relicforge:block/abyss_chain", "chain": "relicforge:block/abyss_chain"},
                          "elements": planes})
    cage = {d: {"texture": "#lamp"} for d in ("north", "south", "east", "west", "up", "down")}
    model("abyss_lamp", {"parent": "minecraft:block/block", "ambientocclusion": False, "render_type": "minecraft:cutout",
                         "textures": {"particle": "relicforge:block/abyss_lamp", "lamp": "relicforge:block/abyss_lamp",
                                      "chain": "relicforge:block/abyss_chain"},
                         "elements": [{"from": [5, 1, 5], "to": [11, 9, 11], "faces": cage},
                                      {"from": [6, 9, 6], "to": [10, 10, 10], "faces": {d: {"texture": "#lamp", "uv": [0, 0, 4, 1]} for d in cage}},
                                      {"from": [8, 10, 4], "to": [8, 16, 12], "faces": {d: {"texture": "#chain", "uv": [4, 0, 12, 6]} for d in ("east", "west")}}]})

    model("abyss_cable", {"parent": "minecraft:block/block", "ambientocclusion": False, "render_type": "minecraft:cutout",
                          "textures": {"particle": "relicforge:block/abyss_cable", "c": "relicforge:block/abyss_cable"},
                          "elements": [{"from": [7, 0, 7], "to": [9, 16, 9],
                                        "faces": {d: {"texture": "#c", "uv": [7, 0, 9, 16]} for d in ("north", "south", "east", "west")}}]})
    for name in ("abyss_bulb", "abyss_bulb_dead"):
        all6 = ("north", "south", "east", "west", "up", "down")
        model(name, {"parent": "minecraft:block/block", "ambientocclusion": False, "render_type": "minecraft:cutout",
                     "textures": {"particle": "relicforge:block/" + name, "g": "relicforge:block/" + name, "c": "relicforge:block/abyss_cable",
                                  "s": "relicforge:block/abyss_chain"},
                     "elements": [{"from": [6, 2, 6], "to": [10, 7, 10], "faces": {d: {"texture": "#g", "uv": [4, 4, 12, 12]} for d in all6}},
                                  {"from": [6.5, 7, 6.5], "to": [9.5, 9, 9.5], "faces": {d: {"texture": "#s", "uv": [6, 0, 9, 2]} for d in all6}},
                                  {"from": [7, 9, 7], "to": [9, 16, 9], "faces": {d: {"texture": "#c", "uv": [7, 0, 9, 7]} for d in ("north", "south", "east", "west")}}]})
    model("anchor_iron", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/anchor_iron"}})
    model("riser_lift", {"parent": "minecraft:block/cube_bottom_top", "textures": {
        "side": "relicforge:block/riser_lift", "top": "relicforge:block/anchor_iron", "bottom": "relicforge:block/anchor_iron"}})

    def sac(name, lo, hi, texture):
        model(name, {"parent": "minecraft:block/block", "ambientocclusion": False,
                     "textures": {"particle": texture, "t": texture},
                     "elements": [
                         {"from": lo, "to": hi, "faces": {d: {"texture": "#t"} for d in ("north", "south", "east", "west", "up", "down")}},
                         # The neck it hangs by.
                         {"from": [7, hi[1], 7], "to": [9, 16, 9], "faces": {d: {"texture": "#t", "uv": [7, 0, 9, 2]} for d in ("north", "south", "east", "west", "up")}},
                     ]})
    sac("air_bladder", [3, 2, 3], [13, 14, 13], "relicforge:block/air_bladder")
    sac("air_bladder_spent", [5, 6, 5], [11, 14, 11], "relicforge:block/air_bladder_spent")
    state("air_bladder", {"variants": {
        f"full={f},waterlogged={w}": {"model": "relicforge:block/air_bladder" + ("" if f == "true" else "_spent")}
        for f in ("true", "false") for w in ("true", "false")}})

    model("deep_end_drain", {"parent": "minecraft:block/cube_bottom_top",
                             "textures": {"top": "relicforge:block/deep_end_drain", "bottom": "relicforge:block/pool_tile_2",
                                          "side": "relicforge:block/pool_tile_2"}})
    state("deep_end_drain", {"variants": {"": {"model": "relicforge:block/deep_end_drain"}}})

    model("lifeboat_hull", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/lifeboat_hull"}})
    model("lifeboat_gunwale", {"parent": "minecraft:block/slab_top", "textures": {
        "bottom": "relicforge:block/lifeboat_hull", "top": "relicforge:block/lifeboat_hull", "side": "relicforge:block/lifeboat_hull"}})
    model("buoy_red", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/buoy_red"}})
    model("buoy_white", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/buoy_white"}})
    looks = ["relicforge:block/abyss_chain", "relicforge:block/lifeboat_hull", "relicforge:block/lifeboat_gunwale",
             "relicforge:block/buoy_red", "relicforge:block/buoy_white", "relicforge:block/abyss_lamp",
             "relicforge:block/abyss_cable", "relicforge:block/abyss_bulb", "relicforge:block/abyss_bulb_dead",
             "relicforge:block/anchor_iron", "relicforge:block/riser_lift"]
    state("abyss_prop", {"variants": {
        f"variant={v},waterlogged={w}": {"model": m} for v, m in enumerate(looks) for w in ("true", "false")}})


if __name__ == "__main__":
    main()
