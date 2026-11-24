"""Abyss step 1 (backrooms/abyss/abyss-design.md): the blocks the Abyss adds.

- air_bladder: a pale veined sac, full (faintly lit) or burst and hanging slack.
- deep_end_drain: the Pool Rooms' deep-end drain, a steel grate over dark moving water, set in the pool's blue tile.
- abyss_prop: a hanging chain, an upturned lifeboat's faded orange planking and its gunwale, a buoy's red and white
  bands (weathered paint, rust weeping from rivets), a caged brass lamp on a chain.
Abyss step 2: a black cable, a bare bulb on one (lit, dead), an anchor chain's rusted iron, the Riser's lift controls.
Abyss step 4: a filter screen's rusted grille, the Aquarium tunnel's green-tinged glass, a whale fall's heap of picked
parts (and picked over), a bubble vent's grating.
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


LIFEBOAT = (236, 112, 30)


def hull(x, y):
    # A lifeboat's hull: bright safety-orange paint over fibreglass, a white stripe along it, a faint seam, a few scrapes.
    if y in (6, 7):
        return shade((226, 222, 210), 0.85 + 0.1 * h(x, y, 423))
    c = shade(LIFEBOAT, 0.88 + 0.12 * h(x // 3, y // 2, 420))
    if y % 8 == 3:
        c = shade(c, 0.82)
    if h(x, y, 421) > 0.93:
        c = shade(PAINT_WORN, 0.85)
    return c


def fender(x, y):
    # The gunwale's grey rubber fender, a grab line looped along it.
    if y in (5, 6) or (y in (7, 8, 9) and x % 8 in (0, 7)):
        return shade((214, 206, 180), 0.85 + 0.1 * h(x, y, 424))
    return shade((70, 72, 74), 0.85 + 0.2 * h(x // 2, y, 425))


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


def screen(x, y):
    # A heavy grille: bars every four pixels each way, rusted, with the dark water through the gaps.
    if x % 4 == 1 or y % 4 == 1:
        return iron(x, y)
    return (0, 0, 0, 0)


def glass(x, y):
    # Thick old aquarium glass: green-blue, nearly clear, a faint streak of scum, a bright edge.
    if x in (0, 15) or y in (0, 15):
        return (150, 196, 186, 120)
    a = 46 + int(24 * h(x // 4, y // 4, 500))
    if (x + y) % 11 == 0 and h(x, y, 501) > 0.4:
        a += 40
    return (120, 178, 170, a)


BONE = (216, 208, 186)


def heap(picked):
    def fn(x, y):
        # Pale picked parts in grey silt: fangs, scale plates, rib ends; fewer once it's been sifted.
        silt = shade((84, 78, 66), 0.8 + 0.3 * h(x // 2, y // 2, 510))
        k = h(x // 3, y // 3, 511 + (7 if picked else 0))
        if k > (0.72 if picked else 0.4):
            c = BONE if h(x // 3, y // 3, 512) > 0.4 else (150, 168, 160)
            return shade(c, 0.75 + 0.3 * h(x, y, 513))
        return silt
    return fn


def vent(x, y):
    # A grating over a dark shaft: slots across, a rusted frame, a glint of bubbles in the dark.
    if x in (0, 15) or y in (0, 15):
        return iron(x, y)
    if y % 3 == 0:
        return shade(STEEL, 0.7 + 0.15 * h(x, y, 520))
    if h(x, y, 521) > 0.9:
        return (190, 220, 225, 255)
    return shade(DARK, 0.7 + 0.3 * h(x // 2, y, 522))


def main():
    tex("air_bladder", bladder)
    tex("air_bladder_spent", bladder_spent)
    tex("deep_end_drain", drain)
    tex("lifeboat_hull", hull)
    tex("lifeboat_fender", fender)
    tex("buoy_red", buoy((168, 40, 32)))
    tex("buoy_white", buoy((214, 210, 196)))
    tex("abyss_chain", chain)
    tex("abyss_lamp", lamp)
    tex("abyss_cable", cable)
    tex("abyss_bulb", bulb(True))
    tex("abyss_bulb_dead", bulb(False))
    tex("anchor_iron", iron)
    tex("riser_lift", lift)
    tex("filter_screen", screen)
    tex("aquarium_glass", glass)
    tex("whale_heap", heap(False))
    tex("whale_heap_picked", heap(True))
    tex("bubble_vent", vent)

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
    # The Riser's lift controls (Jams, after rf373: a real console, not a cube): a riveted iron pedestal against the shaft's
    # west wall, its head a sloped panel facing into the car (east) with the dial and the two buttons, a brass lip, a
    # conduit into the wall, a call lamp on its back and a brake lever by its side.
    six = ("north", "south", "east", "west", "up", "down")

    def box(lo, hi, t, faces=six, **kw):
        el = {"from": lo, "to": hi, "faces": {d: {"texture": t} for d in faces}}
        el.update(kw)
        return el
    model("riser_lift", {"parent": "minecraft:block/block", "textures": {
        "particle": "relicforge:block/anchor_iron", "iron": "relicforge:block/anchor_iron", "panel": "relicforge:block/riser_lift",
        "brass": "relicforge:block/hotel_brass", "bulb": "relicforge:block/abyss_bulb"},
        "elements": [
            box([2, 0, 3], [11, 2, 13], "#iron"),                       # its foot, bolted down
            box([3, 2, 5], [9, 9, 11], "#iron"),                         # the pedestal
            box([0, 9, 7], [3, 11, 9], "#iron", ("north", "south", "up", "down", "east")),   # conduit into the wall
            box([1, 9, 3], [11, 12, 13], "#iron"),                       # the head
            {"from": [2, 11, 3.5], "to": [12, 12, 12.5], "rotation": {"origin": [7, 11.5, 8], "axis": "z", "angle": -22.5},
             "faces": {"up": {"texture": "#panel", "rotation": 90}, "east": {"texture": "#brass", "uv": [0, 0, 9, 1]},
                       "north": {"texture": "#iron", "uv": [0, 0, 10, 1]}, "south": {"texture": "#iron", "uv": [0, 0, 10, 1]},
                       "down": {"texture": "#iron"}}},
            box([11, 9, 3], [12.5, 11, 13], "#brass"),                   # the brass lip
            box([2, 12, 7], [4, 14, 9], "#bulb"),                        # the call lamp
            box([6, 9.5, 13], [7, 15, 14], "#iron"),                     # the brake lever
            box([5.5, 15, 12.5], [7.5, 16, 14.5], "#brass"),             # its knob
        ]})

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
        "bottom": "relicforge:block/lifeboat_fender", "top": "relicforge:block/lifeboat_hull", "side": "relicforge:block/lifeboat_fender"}})
    model("buoy_red", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/buoy_red"}})
    model("buoy_white", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/buoy_white"}})
    model("filter_screen", {"parent": "minecraft:block/cube_all", "render_type": "minecraft:cutout",
                             "textures": {"all": "relicforge:block/filter_screen"}})
    model("aquarium_glass", {"parent": "minecraft:block/cube_all", "render_type": "minecraft:translucent",
                              "textures": {"all": "relicforge:block/aquarium_glass"}})
    for name, top in (("whale_heap", 9), ("whale_heap_picked", 4)):
        lo = 1 if top == 9 else 2
        model(name, {"parent": "minecraft:block/block", "textures": {"particle": "relicforge:block/" + name, "t": "relicforge:block/" + name},
                     "elements": [{"from": [lo, 0, lo], "to": [16 - lo, top, 16 - lo],
                                   "faces": {d: {"texture": "#t"} for d in ("north", "south", "east", "west", "up", "down")}},
                                  {"from": [lo + 3, top, lo + 4], "to": [16 - lo - 4, top + 3, 16 - lo - 3],
                                   "faces": {d: {"texture": "#t"} for d in ("north", "south", "east", "west", "up")}}] if top == 9 else
                     [{"from": [lo, 0, lo], "to": [16 - lo, top, 16 - lo], "faces": {d: {"texture": "#t"} for d in ("north", "south", "east", "west", "up", "down")}}]})
    model("bubble_vent", {"parent": "minecraft:block/cube_bottom_top", "textures": {
        "top": "relicforge:block/bubble_vent", "bottom": "relicforge:block/anchor_iron", "side": "relicforge:block/anchor_iron"}})
    looks = ["relicforge:block/abyss_chain", "relicforge:block/lifeboat_hull", "relicforge:block/lifeboat_gunwale",
             "relicforge:block/buoy_red", "relicforge:block/buoy_white", "relicforge:block/abyss_lamp",
             "relicforge:block/abyss_cable", "relicforge:block/abyss_bulb", "relicforge:block/abyss_bulb_dead",
             "relicforge:block/anchor_iron", "relicforge:block/riser_lift", "relicforge:block/filter_screen",
             "relicforge:block/aquarium_glass", "relicforge:block/whale_heap", "relicforge:block/whale_heap_picked",
             "relicforge:block/bubble_vent"]
    state("abyss_prop", {"variants": {
        f"variant={v},waterlogged={w}": {"model": m} for v, m in enumerate(looks) for w in ("true", "false")}})


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
