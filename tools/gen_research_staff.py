"""The Research Floor's defenders and its Head of Security (plan 3, 2026-10-31): Facsimile parts gated to the floor by the
"level:research_floor" tag, so they never roll on an ordinary body. Security robots the building made out of what it
learnt from Facsimiles: white lab plating over graphite joints, a single lit lens or a visor slit for a face, batons,
riot shields, arc emitters and clamps for hands, piston legs. Blocky; the motion comes from the rig. core.secret.
DefenderBodies dresses a body in them; the Head of Security (BossSheet.RESEARCH_FLOOR) wears the big pieces.

Also the Head's material, the Security Keycard (an item model on the boss loot palette).

Run from the repo root: python3 tools/gen_research_staff.py
"""
import json
import os
import random

from PIL import Image

OUT = "src/main/resources/data/relicforge/relicforge/facsimile"
TEX = "src/main/resources/assets/relicforge/textures/block/research"
ITEMS = "src/main/resources/assets/relicforge/models/item"
TAG = "level:research_floor"
PLATE = "relicforge:block/research/defender_plate"
JOINT = "relicforge:block/research/defender_joint"
LENS = "relicforge:block/research/defender_lens"
VISOR = "relicforge:block/research/defender_visor"
CORE = "relicforge:block/research/defender_core"
HAZARD = "relicforge:block/research/defender_hazard"
GRILLE = "relicforge:block/research/defender_grille"


def cube(lo, hi, tex=PLATE, mat="dark", **kw):
    c = {"from": [round(v, 2) for v in lo], "to": [round(v, 2) for v in hi], "mat": mat, "tex": tex}
    c.update(kw)
    return c


def lit(lo, hi, tex):
    return cube(lo, hi, tex, glow=True)


def gated(provides, affinity, bones, **extra):
    d = {"weight": 1, "provides": [TAG, "robot"] + provides, "requires_any": [TAG], "excludes": ["sea"], "affinity": affinity, "bones": bones}
    d.update(extra)
    return d


def neck(h=2.5):
    return {"name": "neck", "pivot": [0, 0, 0], "stretch": [1.0, 1.2], "role": "neck", "cubes": [
        cube((-1.1, 0, -1.1), (1.1, h, 1.1), JOINT),
        cube((-1.5, 0.6, -1.5), (1.5, 1.2, 1.5), JOINT)]}


def head(h, cubes):
    return {"name": "head", "parent": "neck", "pivot": [0, h, 0], "role": "head", "cubes": cubes}


def crown(y):
    return {"crown": {"bone": "head", "pos": [0, y, 0], "rot": [0, 0, 0]}}


def arm(end, upper_len=10, lower_len=8, **extra):
    bones = [
        {"name": "upper", "pivot": [0, 0, 0], "rot": [0, 0, -5], "stretch": [1.0, 1.2], "role": "upper", "cubes": [
            cube((-1.0, -upper_len, -1.0), (1.0, 0, 1.0), JOINT),
            cube((-1.9, -3.2, -1.7), (1.9, 0.5, 1.7)),           # a shoulder cap
            cube((-1.3, -upper_len + 1, -1.3), (1.3, -upper_len + 2.4, 1.3), JOINT)]},
        {"name": "lower", "parent": "upper", "pivot": [0, -upper_len, 0], "rot": [12, 0, 0], "stretch": [1.0, 1.2], "role": "lower", "cubes": [
            cube((-1.35, -lower_len, -1.35), (1.35, 0, 1.35)),
            cube((-1.45, -lower_len + 0.6, -1.45), (1.45, -lower_len + 1.4, 1.45), JOINT)]},
        {"name": "hand", "parent": "lower", "pivot": [0, -lower_len, 0], "role": "end", "cubes": end},
    ]
    d = {"bones": bones}
    d.update(extra)
    return d


def leg(upper, lower, foot, **extra):
    return {"bones": [
        {"name": "upper", "pivot": [0, 0, 0], "stretch": [1.0, 1.2], "role": "upper", "cubes": upper},
        {"name": "lower", "parent": "upper", "pivot": [0, -13, 0], "stretch": [1.0, 1.2], "role": "lower", "cubes": lower},
        {"name": "foot", "parent": "lower", "pivot": [0, -13, 0], "role": "end", "cubes": foot}], **extra}


def fixture(provides, attach, cubes, stats, affinity, weight=10):
    return {"weight": weight, "provides": [TAG] + provides, "stats": stats, "affinity": affinity, "attach": attach,
            "bones": [{"name": "fixture", "pivot": [0, 0, 0], "role": "growth", "cubes": cubes}]}


PARTS = {
    # --- heads -----------------------------------------------------------------------------------------------------
    # A Sentry's: a boxy helmet with one big red lens.
    "head/sentry_lens": gated(["lens", "eyes"], ["beam", "mark", "element:lightning"], [
        neck(),
        head(2.5, [
            cube((-3.2, 0, -3.0), (3.2, 6.2, 3.0)),
            cube((-2.3, 0.9, -3.4), (2.3, 5.3, -3.0), JOINT),
            lit((-1.6, 1.6, -3.7), (1.6, 4.6, -3.4), LENS),
            cube((-3.5, 1.2, -1.6), (-3.2, 4.6, 1.6), GRILLE),
            cube((3.2, 1.2, -1.6), (3.5, 4.6, 1.6), GRILLE),
            cube((-0.4, 6.2, -0.4), (0.4, 8.0, 0.4), JOINT),
            lit((-0.6, 8.0, -0.6), (0.6, 8.8, 0.6), LENS),
        ]),
    ], sockets=crown(8.8)),
    # A Sentinel's: a helmet with a brow, a lit visor slit and fins.
    "head/visor_helm": gated(["visor", "eyes"], ["sentinel", "shield", "element:lightning"], [
        neck(),
        head(2.5, [
            cube((-3.0, 0, -3.0), (3.0, 5.8, 3.0)),
            cube((-3.3, 4.2, -3.4), (3.3, 6.4, 3.2)),
            lit((-2.6, 2.4, -3.3), (2.6, 3.5, -3.05), VISOR),
            cube((-2.4, 0, -3.3), (2.4, 1.6, -3.0), GRILLE),
            cube((-3.7, 2.6, -1.4), (-3.0, 7.0, 2.2)),
            cube((3.0, 2.6, -1.4), (3.7, 7.0, 2.2)),
        ]),
    ], sockets=crown(6.4)),
    # A Seeker's: a low, wide scanner dome ringed with lit sensors.
    "head/scanner_dome": gated(["scanner", "eyes"], ["mark", "flare", "element:lightning"], [
        neck(1.5),
        head(1.5, [
            cube((-3.6, 0, -3.6), (3.6, 2.8, 3.6), JOINT),
            cube((-3.0, 2.8, -3.0), (3.0, 5.0, 3.0)),
            cube((-2.0, 5.0, -2.0), (2.0, 5.8, 2.0)),
            lit((-2.8, 1.0, -3.85), (2.8, 1.9, -3.6), VISOR),
            lit((-3.85, 1.0, -2.8), (-3.6, 1.9, 2.8), VISOR),
            lit((3.6, 1.0, -2.8), (3.85, 1.9, 2.8), VISOR),
        ]),
    ], sockets=crown(5.8)),
    # The Head of Security's: a great helm, a red bar of a visor, a searchlight housing on its crown.
    "head/security_head": gated(["visor", "eyes", "searchlight"], ["beam", "mark", "sentinel", "element:lightning"], [
        neck(3),
        head(3, [
            cube((-4.2, 0, -3.8), (4.2, 7.2, 3.8)),
            cube((-4.5, 5.6, -4.1), (4.5, 7.8, 3.6), JOINT),
            lit((-3.6, 3.0, -4.1), (3.6, 4.4, -3.8), LENS),
            cube((-3.0, 0, -4.1), (3.0, 2.2, -3.8), GRILLE),
            cube((-4.8, 1.0, -2.0), (-4.2, 6.4, 2.6), HAZARD),
            cube((4.2, 1.0, -2.0), (4.8, 6.4, 2.6), HAZARD),
            cube((-2.2, 7.8, -2.6), (2.2, 10.4, 2.2), JOINT),
            lit((-1.7, 8.2, -2.9), (1.7, 10.0, -2.6), VISOR),
        ]),
    ], sockets=crown(10.4)),
    # --- arms ------------------------------------------------------------------------------------------------------
    "arm/stun_baton": gated(["baton"], ["chain", "root", "element:lightning"], **arm([
        cube((-0.9, -2.2, -0.9), (0.9, 0, 0.9), JOINT),
        cube((-0.5, -10.5, -0.5), (0.5, -2.2, 0.5), JOINT),
        cube((-0.75, -3.4, -0.75), (0.75, -2.6, 0.75), HAZARD),
        lit((-0.7, -12.0, -0.7), (0.7, -10.4, 0.7), VISOR),
    ]), stats={"attack": 2.0}, attacks=["slam"]),
    "arm/riot_shield": gated(["shield_arm"], ["shield", "rampart", "element:force"], **arm([
        # Jams 2026-10-31: a real riot shield, near a block wide and a block and a half tall, rimmed, a visor slot.
        cube((-1.0, -2.0, -1.0), (1.0, 0, 1.0), JOINT),
        cube((-6.5, -18.0, -2.8), (6.5, 4.0, -1.6)),
        cube((-7.0, -18.4, -3.0), (-6.0, 4.4, -1.4), JOINT),
        cube((6.0, -18.4, -3.0), (7.0, 4.4, -1.4), JOINT),
        cube((-5.9, -18.5, -2.95), (5.9, -16.0, -2.8), HAZARD),
        cube((-5.9, 3.6, -2.95), (5.9, 4.5, -2.8), JOINT),
        lit((-4.0, -1.0, -2.95), (4.0, 0.6, -2.8), VISOR),
        cube((-0.8, -8.0, -1.6), (0.8, -1.0, -0.9), JOINT),
    ]), stats={"armor": 3, "health": 4, "attack": 1.0}, attacks=["ram"]),
    "arm/arc_emitter": gated(["emitter"], ["beam", "chain", "element:lightning"], **arm([
        cube((-1.2, -1.6, -1.2), (1.2, 0, 1.2), JOINT),
        cube((-1.3, -7.0, -0.45), (-0.55, -1.6, 0.45), JOINT),
        cube((0.55, -7.0, -0.45), (1.3, -1.6, 0.45), JOINT),
        lit((-0.35, -6.2, -0.35), (0.35, -2.0, 0.35), CORE),
        cube((-1.5, -2.6, -0.6), (1.5, -1.9, 0.6), HAZARD),
    ]), stats={"attack": 1.5}),
    "arm/clamp_arm": gated(["clamp"], ["grab", "bind", "element:force"], **arm([
        cube((-1.4, -2.0, -1.2), (1.4, 0, 1.2), JOINT),
        cube((-1.8, -6.5, -1.0), (-0.7, -2.0, 1.0)),
        cube((0.7, -6.5, -1.0), (1.8, -2.0, 1.0)),
        cube((-1.6, -7.2, -1.4), (-0.4, -6.0, 0.6), JOINT),
        cube((0.4, -7.2, -1.4), (1.6, -6.0, 0.6), JOINT),
    ]), stats={"attack": 2.0}, attacks=["grab"]),
    # --- legs ------------------------------------------------------------------------------------------------------
    "leg/piston_leg": gated(["pistons"], ["dash_strike", "element:force"], **leg(
        [cube((-1.5, -13, -1.5), (1.5, 0, 1.5)), cube((-0.45, -12, 1.5), (0.45, -1.5, 2.2), JOINT),
         cube((-1.7, -2.4, -1.7), (1.7, 0.4, 1.7), JOINT)],
        [cube((-1.0, -13, -1.0), (1.0, 0, 1.0), JOINT), cube((-1.35, -11, -1.7), (1.35, -2, -1.0)),
         lit((-0.4, -4.5, -1.8), (0.4, -3.5, -1.7), VISOR)],
        [cube((-1.9, -1.6, -3.2), (1.9, 0, 1.6), JOINT), cube((-1.7, -1.7, -3.4), (1.7, -0.6, -3.1), HAZARD)],
        stats={"speed": 0.02, "health": 2}), attacks=[]),
    "leg/strut_leg": gated(["struts"], ["rampart", "element:force"], **leg(
        [cube((-1.6, -13, -1.6), (1.6, 0, 1.6)), cube((-1.8, -2.2, -1.8), (1.8, 0.4, 1.8), JOINT)],
        [cube((-1.25, -13, -1.25), (1.25, 0, 1.25)), cube((-1.5, -1.4, -1.5), (1.5, 0.6, 1.5), JOINT)],
        [cube((-2.3, -1.8, -2.8), (2.3, 0, 2.3), JOINT), cube((-2.1, -1.9, -3.0), (2.1, -0.9, -2.8), HAZARD)],
        stats={"health": 3, "armor": 1}), attacks=[]),
    # --- skin ------------------------------------------------------------------------------------------------------
    "skin/lab_white": {
        "weight": 1, "provides": [TAG], "requires_any": [TAG], "excludes": ["sea"], "affinity": ["element:lightning"],
        "skin": {"material": "skin_mannequin", "tints": ["#f2f4f6", "#e6e9ec", "#dfe3e6"]}},
    # --- a defender's kit ------------------------------------------------------------------------------------------
    "fixture/power_cell": fixture(["cell", "kit"], ["back"], [
        cube((-2.6, 0, -2.0), (2.6, 1.0, 2.0), JOINT),
        cube((-2.2, 1.0, -1.6), (2.2, 6.6, 1.6), GRILLE),
        lit((-1.6, 1.4, -1.7), (1.6, 6.2, 1.7), CORE),
        cube((-2.6, 6.6, -2.0), (2.6, 7.4, 2.0), JOINT),
    ], {"health": 4}, ["chain", "element:lightning"]),
    "fixture/sensor_mast": fixture(["mast", "kit"], ["back", "nape"], [
        cube((-1.4, 0, -1.4), (1.4, 1.2, 1.4), JOINT),
        cube((-0.35, 1.2, -0.35), (0.35, 9.0, 0.35), JOINT),
        cube((-1.6, 6.0, -0.2), (1.6, 6.6, 0.2), JOINT),
        lit((-0.6, 9.0, -0.6), (0.6, 10.2, 0.6), LENS),
    ], {"health": 2}, ["flare", "mark", "element:lightning"]),
    "fixture/chest_plate": fixture(["plate", "kit"], ["chest", "belly"], [
        cube((-3.6, 0, -2.6), (3.6, 1.1, 2.6)),
        cube((-3.0, 1.1, -0.5), (3.0, 1.5, 0.5), HAZARD),
        cube((-3.8, 0, 2.6), (3.8, 0.9, 3.2), JOINT),
    ], {"armor": 2, "health": 2}, ["rampart", "element:force"]),
    "fixture/shoulder_lamp": fixture(["lamp", "kit"], ["side_l", "side_r"], [
        cube((-1.8, 0, -1.8), (1.8, 1.4, 1.8), JOINT),
        cube((-1.4, 1.4, -2.2), (1.4, 3.4, 1.6)),
        lit((-1.0, 1.8, -2.5), (1.0, 3.0, -2.2), VISOR),
    ], {"health": 1}, ["beam", "element:light"]),
    # --- the Head of Security's -------------------------------------------------------------------------------------
    "fixture/blast_shutter": fixture(["shutter"], ["chest"], [
        cube((-5.2, 0, -4.6), (5.2, 1.2, 4.6), JOINT),
        cube((-4.8, 1.2, -4.2), (4.8, 2.0, 4.2), tex="relicforge:block/research/defender_joint"),
        cube((-4.8, 2.0, -4.2), (4.8, 2.4, -3.2), HAZARD),
        cube((-4.8, 2.0, 3.2), (4.8, 2.4, 4.2), HAZARD),
        cube((-0.4, 2.0, -3.2), (0.4, 2.3, 3.2), JOINT),
    ], {"armor": 5, "health": 10}, ["shield", "rampart", "element:force"], weight=1),
    "fixture/searchlight": fixture(["searchlight", "lights"], ["back", "nape", "crown"], [
        cube((-1.6, 0, -1.6), (1.6, 3.0, 1.6), JOINT),
        cube((-3.4, 3.0, -3.0), (3.4, 8.0, 3.4)),
        lit((-2.8, 3.6, -3.4), (2.8, 7.4, -3.0), VISOR),
        cube((-3.6, 7.6, -3.2), (3.6, 8.3, 3.6), JOINT),
        cube((-3.8, 4.6, -0.6), (-3.4, 6.4, 0.6), JOINT),
        cube((3.4, 4.6, -0.6), (3.8, 6.4, 0.6), JOINT),
    ], {"health": 6}, ["beam", "mark", "element:light"], weight=1),
    "fixture/arc_coils": fixture(["coils"], ["back"], [
        cube((-4.4, 0, -2.4), (4.4, 1.4, 2.4), JOINT),
        cube((-3.8, 1.4, -0.6), (-2.6, 10.0, 0.6), JOINT),
        cube((2.6, 1.4, -0.6), (3.8, 10.0, 0.6), JOINT),
        lit((-4.2, 3.0, -1.0), (-2.2, 4.0, 1.0), CORE),
        lit((-4.2, 6.0, -1.0), (-2.2, 7.0, 1.0), CORE),
        lit((2.2, 3.0, -1.0), (4.2, 4.0, 1.0), CORE),
        lit((2.2, 6.0, -1.0), (4.2, 7.0, 1.0), CORE),
        lit((-3.6, 9.4, -0.3), (3.6, 9.9, 0.3), CORE),
    ], {"health": 6, "attack": 1}, ["chain", "element:lightning"], weight=1),
    "fixture/turret_pod": fixture(["turret"], ["side_l", "side_r"], [
        cube((-2.2, 0, -2.2), (2.2, 1.6, 2.2), JOINT),
        cube((-2.6, 1.6, -3.0), (2.6, 5.2, 3.0)),
        cube((-1.6, 2.2, -7.4), (-0.6, 3.2, -3.0), JOINT),
        cube((0.6, 2.2, -7.4), (1.6, 3.2, -3.0), JOINT),
        cube((-1.6, 3.6, -7.4), (-0.6, 4.6, -3.0), JOINT),
        cube((0.6, 3.6, -7.4), (1.6, 4.6, -3.0), JOINT),
        cube((-2.6, 5.2, -3.0), (2.6, 5.6, 3.0), HAZARD),
    ], {"health": 5, "attack": 1}, ["pierce", "element:force"], weight=1),
    "fixture/alarm_beacon": fixture(["beacon", "lights"], ["crown", "nape", "back"], [
        cube((-2.0, 0, -2.0), (2.0, 1.2, 2.0), JOINT),
        cube((-1.6, 1.2, -1.6), (1.6, 1.8, 1.6), HAZARD),
        lit((-1.3, 1.8, -1.3), (1.3, 4.4, 1.3), LENS),
        cube((-1.6, 4.4, -1.6), (1.6, 5.0, 1.6), JOINT),
    ], {"health": 3}, ["flare", "mark", "element:lightning"], weight=1),
}


# ---- textures ------------------------------------------------------------------------------------------------------

def clamp(v):
    return max(0, min(255, int(round(v))))


def shade(c, k):
    return tuple(clamp(v * k) for v in c)


def plate():
    """Lab plating: off-white, a bevelled panel with a seam across it and two rivets."""
    r = random.Random(71)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    base = (226, 229, 232)
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(base, 1 + r.uniform(-0.025, 0.025) - y * 0.004)
    for i in range(16):
        px[i, 0] = px[0, i] = shade(base, 1.05)
        px[i, 15] = px[15, i] = shade(base, 0.72)
    for x in range(1, 15):
        px[x, 9] = shade(base, 0.8)
        px[x, 10] = shade(base, 1.04)
    for x, y in ((3, 3), (12, 3)):
        px[x, y] = shade(base, 0.68)
        px[x + 1, y] = shade(base, 1.08)
    return img


def joint():
    """Graphite: dark grey, ribbed across like a hose."""
    r = random.Random(72)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    base = (62, 66, 74)
    for y in range(16):
        for x in range(16):
            k = 1.0 + r.uniform(-0.04, 0.04)
            if y % 4 == 0:
                k *= 0.72
            elif y % 4 == 1:
                k *= 1.18
            px[x, y] = shade(base, k)
    return img


def grille():
    """A vent: graphite slats over black."""
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = (22, 24, 28) if y % 3 == 0 else (70, 74, 82) if y % 3 == 1 else (52, 56, 62)
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = (96, 100, 108)
    return img


def lens():
    """A red lens: hot white in the middle, red out to a dark rim."""
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5 / 8
            if d < 0.22:
                c = (255, 236, 222)
            elif d < 0.55:
                c = (255, 70 + int(120 * (0.55 - d)), 52)
            elif d < 0.85:
                c = (196, 24, 26)
            else:
                c = (92, 12, 16)
            px[x, y] = c
    return img


def visor():
    """A cyan light bar, brightest along its middle."""
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = abs(y - 7.5) / 8
            px[x, y] = (clamp(140 + 115 * (1 - d) ** 3), clamp(236 + 19 * (1 - d)), 255) if d < 0.9 else (40, 120, 150)
    return img


def core():
    """A power cell's glass: cyan, with a white filament up its middle."""
    r = random.Random(73)
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) / 8
            c = (60 + 180 * (1 - d) ** 4, 200 + 55 * (1 - d) ** 2, 255)
            if 6 <= x <= 9 and (y + x) % 5 != 0:
                c = (236, 252, 255)
            px[x, y] = shade(c, 1 + r.uniform(-0.04, 0.04))
    return img


def hazard():
    """Yellow and black, diagonal."""
    img = Image.new("RGB", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = (236, 196, 32) if ((x + y) // 4) % 2 == 0 else (30, 30, 32)
    return img


# ---- the Security Keycard (the Head's material) -----------------------------------------------------------------------

def keycard_textures():
    os.makedirs("src/main/resources/assets/relicforge/textures/item/research", exist_ok=True)
    card = Image.new("RGBA", (16, 16))
    px = card.load()
    for y in range(16):
        for x in range(16):
            c = (232, 236, 240)
            if y in (3, 4):
                c = (36, 38, 44)          # the magnetic stripe
            if 9 <= y <= 12 and 2 <= x <= 5:
                c = (214, 176, 60)        # the chip
            if y >= 14:
                c = (200, 40, 36)         # the clearance band
            px[x, y] = c + (255,)
    card.save("src/main/resources/assets/relicforge/textures/item/research/keycard.png")


def keycard_model():
    """A flat card on a short lanyard clip: three boxes, the card's face textured."""
    tex = "relicforge:item/research/keycard"
    faces = lambda t: {k: {"texture": "#" + t, "uv": [0, 0, 16, 16]} for k in ("north", "south", "east", "west", "up", "down")}
    model = {
        "credit": "Relic Forge, generated by tools/gen_research_staff.py (the grand Research Floor)",
        "textures": {"card": tex, "clip": JOINT, "particle": tex},
        "elements": [
            {"from": [3, 1, 7.5], "to": [13, 15, 8.5], "faces": faces("card")},
            {"from": [6.5, 15, 7.4], "to": [9.5, 16, 8.6], "faces": faces("clip")},
        ],
        "display": {
            "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 180, 0], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [0, 90, -35], "translation": [0, 1.25, -2.5], "scale": [0.6, 0.6, 0.6]},
            "firstperson_righthand": {"rotation": [0, -100, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.6, 0.6, 0.6]},
        },
    }
    with open(f"{ITEMS}/security_keycard.json", "w") as f:
        json.dump(model, f, indent=1)
        f.write("\n")


def plating_model():
    """A cube of the defenders' plating (block/research/defender_plating): names every texture the parts use, so the
    block atlas has them (FixtureTest)."""
    names = ["defender_plate", "defender_joint", "defender_grille", "defender_lens", "defender_visor", "defender_core", "defender_hazard"]
    tex = {n: f"relicforge:block/research/{n}" for n in names}
    tex["particle"] = tex["defender_plate"]
    faces = ["down", "up", "north", "south", "west", "east"]
    model = {"credit": "Relic Forge, generated by tools/gen_research_staff.py (the grand Research Floor)", "parent": "block/block",
             "textures": tex,
             "elements": [{"from": [0, 0, 0], "to": [16, 16, 16],
                           "faces": {f: {"texture": "#" + names[i]} for i, f in enumerate(faces)}},
                          {"from": [4, 4, 4], "to": [12, 12, 12], "faces": {"up": {"texture": "#defender_hazard"}}}]}
    os.makedirs("src/main/resources/assets/relicforge/models/block/research", exist_ok=True)
    with open("src/main/resources/assets/relicforge/models/block/research/defender_plating.json", "w") as f:
        json.dump(model, f, indent=1)
        f.write("\n")


def main():
    os.makedirs(TEX, exist_ok=True)
    plating_model()
    plate().save(f"{TEX}/defender_plate.png")
    joint().save(f"{TEX}/defender_joint.png")
    grille().save(f"{TEX}/defender_grille.png")
    lens().save(f"{TEX}/defender_lens.png")
    visor().save(f"{TEX}/defender_visor.png")
    core().save(f"{TEX}/defender_core.png")
    hazard().save(f"{TEX}/defender_hazard.png")
    keycard_textures()
    keycard_model()
    for path, part in PARTS.items():
        with open(f"{OUT}/{path}.json", "w") as f:
            json.dump(part, f, indent=1)
            f.write("\n")
    print(f"{len(PARTS)} Research Floor parts written")


if __name__ == "__main__":
    main()
    import soft_pass  # plan 09 phases C-D: give the triaged flat textures their soft tone (once)
    soft_pass.apply_all()
