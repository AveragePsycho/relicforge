"""rf281: the Backrooms floors' Lost Property containers (backrooms/floor-relics/floor-relics-design.md, 91A).

One block, lost_property, with a floor (0-7, core.backrooms.FloorStock order), a facing and whether it's been emptied.
Each floor's container has its own body (a beige filing cabinet in the Lobby, a ticket kiosk on the Parkade, a foreman's
locker in the Boiler Rooms...) and a label in the floor's colour; emptied, its door is gone, leaving a dark, bare inside framed evenly on both sides.
"""
import os, sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_backrooms import h, shade, mix, tex, state  # noqa: E402
from gen_backrooms import model  # noqa: E402

TURN = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}

# level, body colour, label (floor) colour, kind
FLOORS = [
    ("lobby", (184, 172, 138), (232, 212, 77), "drawers"),
    ("parkade", (118, 124, 130), (240, 138, 36), "kiosk"),
    ("boiler_rooms", (112, 92, 82), (181, 65, 44), "locker"),
    ("pool_rooms", (206, 218, 222), (79, 214, 196), "bin"),
    ("mall", (168, 138, 100), (30, 158, 143), "shelf"),
    ("hotel", (92, 56, 40), (142, 31, 54), "hatch"),
    ("school", (190, 150, 100), (63, 138, 74), "box"),
    ("library", (138, 98, 60), (184, 164, 67), "trolley"),
]
DARK = (22, 20, 18)
CARD = (226, 220, 200)
INK = (40, 36, 34)


def side(body, seed):
    def fn(x, y):
        c = shade(body, 0.8 + 0.08 * h(x, y // 3, seed))
        return shade(c, 0.75) if x in (0, 15) or y in (0, 15) else c
    return fn


def front(body, label, kind, empty, seed):
    def fn(x, y):
        c = shade(body, 0.9 + 0.08 * h(x, y // 2, seed))
        if x in (0, 15) or y in (0, 15):
            return shade(c, 0.68)
        # The label: a card in the floor's colour, "LOST PROPERTY" in two inked rows.
        if 3 <= x <= 12 and 2 <= y <= 5:
            if x in (3, 12) or y in (2, 5):
                return shade(label, 0.8)
            if y in (3, 4) and h(x, y, seed + 1) > 0.35:
                return shade(INK, 1.0)
            return shade(CARD, 0.95 + 0.05 * h(x, y, seed + 2))
        # The door (drawer, hatch, flap...) below it.
        if 2 <= x <= 13 and 7 <= y <= 13:
            edge = x in (2, 13) or y in (7, 13)
            if empty:
                if edge:
                    return shade(c, 0.6)
                return shade(DARK, 0.9 + 0.2 * h(x, y, seed + 3))  # a bare, dark inside
            if edge:
                return shade(c, 0.72)
            if kind == "drawers" and y == 10:
                return shade(c, 0.7)
            if kind in ("kiosk", "box") and y == 9 and 5 <= x <= 10:
                return shade(DARK, 1.0)  # a ticket slot, a taped seam
            if kind in ("bin", "trolley") and (x - 2) % 3 == 0:
                return shade(c, 0.78)  # slats
            if kind == "locker" and y in (8, 9) and 4 <= x <= 11 and x % 2 == 0:
                return shade(DARK, 1.0)  # vents
            if x in (11, 12) and y in (10, 11):
                return shade((190, 186, 170), 1.0)  # the handle
            return c
        return c
    return fn


def main():
    rf = "relicforge:block/"
    variants = {}
    for i, (level, body, label, kind) in enumerate(FLOORS):
        seed = 900 + i * 11
        tex("lost_property_side_%s" % level, side(body, seed))
        for empty in (False, True):
            suffix = "_empty" if empty else ""
            tex("lost_property_front_%s%s" % (level, suffix), front(body, label, kind, empty, seed))
            sd = rf + "lost_property_side_%s" % level
            model("lost_property_%s%s" % (level, suffix), {"parent": "minecraft:block/cube", "textures": {
                "particle": sd, "north": rf + "lost_property_front_%s%s" % (level, suffix),
                "south": sd, "east": sd, "west": sd, "up": sd, "down": sd}})
            for f, turn in TURN.items():
                variants["empty=%s,facing=%s,floor=%d" % (str(empty).lower(), f, i)] = dict(
                    {"model": rf + "lost_property_%s%s" % (level, suffix)}, **turn)
    state("lost_property", {"variants": variants})


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
