"""Nether expansion step 2: the Stokers' own Facsimile parts (design 3.4), gated to the plant by the "level:plenum" tag
so they never roll on an ordinary body. Heat-shield heads (welder's visor, a gauge for a face, a firebox mouth), tongs and
shovel arms, an insulated mantle and a pressure tank, and a soot skin. Blocky, in the Mains' own steel and brass; the
motion comes from the rig. plenum.Stokers dresses a body in them.

Run from the repo root: python3 tools/gen_plenum_staff.py
"""
import json, os

OUT = "src/main/resources/data/relicforge/relicforge/facsimile"
PLATE = "relicforge:block/mainsteel_plate"
BAND = "relicforge:block/mainsteel_band"
SEAM = "relicforge:block/heat_seam"
PIPE = "relicforge:block/pipe_metal"
TAG = "level:plenum"


def cube(lo, hi, mat="dark", tex=None, **kw):
    c = {"from": list(lo), "to": list(hi), "mat": mat}
    if tex:
        c["tex"] = tex
    c.update(kw)
    return c


def gated(provides, affinity, bones, **extra):
    d = {"weight": 1, "provides": [TAG] + provides, "requires_any": [TAG], "excludes": ["sea"], "affinity": affinity, "bones": bones}
    d.update(extra)
    return d


def neck(h=3):
    return {"name": "neck", "pivot": [0, 0, 0], "stretch": [1.0, 1.3], "role": "neck", "cubes": [cube((-1, 0, -1), (1, h, 1), "skin")]}


def head(h, cubes):
    return {"name": "head", "parent": "neck", "pivot": [0, h, 0], "role": "head", "cubes": cubes}


CROWN = lambda y: {"crown": {"bone": "head", "pos": [0, y, 0], "rot": [0, 0, 0]}}

PARTS = {
    "head/welder_visor": gated(["visor"], ["beam", "flare", "element:fire"], [
        neck(),
        head(3, [
            cube((-3.2, 0, -3.2), (3.2, 6.4, 3.2), "skin"),
            cube((-3.6, 1.4, -3.6), (3.6, 7.0, 3.5), tex=PLATE),
            # the visor's slit: lit from inside
            cube((-3.0, 3.4, -3.95), (3.0, 4.5, -3.55), tex=SEAM, glow=True),
            cube((-3.8, 6.8, -4.6), (3.8, 7.4, 3.7), tex=BAND),
            cube((-3.9, 2.4, -1.0), (-3.5, 4.4, 1.0), tex=BAND),
            cube((3.5, 2.4, -1.0), (3.9, 4.4, 1.0), tex=BAND),
        ]),
    ], sockets=CROWN(7.4)),
    "head/gauge_face": gated(["gauges", "eyes"], ["sentinel", "mark", "element:psychic"], [
        neck(2.5),
        head(2.5, [
            cube((-3.6, 0, -2.2), (3.6, 7.2, 2.4), tex=PLATE),
            # the face is a dial, its needle stuck near the red
            cube((-3.1, 0.5, -2.55), (3.1, 6.7, -2.2), tex="relicforge:block/main_gauge_3", fit=["north"]),
            cube((-3.9, -0.3, -2.7), (3.9, 0.5, 2.6), tex=BAND),
            cube((-3.9, 6.7, -2.7), (3.9, 7.5, 2.6), tex=BAND),
            cube((-0.6, 7.5, -0.6), (0.6, 9.6, 0.6), tex=PIPE),
            cube((-1.2, 9.6, -1.2), (1.2, 10.2, 1.2), tex="relicforge:block/valve_red"),
        ]),
    ], sockets=CROWN(10.2)),
    "head/firebox_mouth": gated(["boiler", "maw"], ["cone", "burst_damage", "element:fire"], [
        neck(2),
        head(2, [
            cube((-4.0, 0, -4.0), (4.0, 6.0, 3.5), tex="relicforge:block/boiler_shell"),
            # the firebox door it breathes through
            cube((-2.6, 0.8, -4.35), (2.6, 3.6, -4.0), tex="relicforge:block/boiler_firebox", glow=True),
            cube((-4.3, 4.2, -4.3), (4.3, 5.0, 3.8), tex="relicforge:block/boiler_band"),
            cube((-1.0, 6.0, 0.4), (1.0, 9.5, 2.4), tex=PIPE),
            cube((-1.4, 9.5, 0.0), (1.4, 10.1, 2.8), tex=BAND),
        ]),
    ], sockets=CROWN(6.0)),
    "arm/tongs_arm": gated(["tongs"], ["grab", "pull", "element:metal"], [
        {"name": "upper", "pivot": [0, 0, 0], "rot": [0, 0, -6], "stretch": [1.0, 1.2], "role": "upper",
         "cubes": [cube((-1.2, -11, -1.2), (1.2, 0, 1.2), "skin")]},
        {"name": "lower", "parent": "upper", "pivot": [0, -11, 0], "rot": [10, 0, 0], "stretch": [1.0, 1.2], "role": "lower",
         "cubes": [cube((-1.6, -7, -1.6), (1.6, 0, 1.6), tex=PLATE), cube((-1.8, -7.6, -1.8), (1.8, -6.6, 1.8), tex=BAND)]},
        {"name": "tongs", "parent": "lower", "pivot": [0, -7.6, 0], "role": "end", "cubes": [
            cube((-0.5, -1.4, -0.5), (0.5, 0, 0.5), tex=BAND),
            cube((-1.6, -10, -0.5), (-0.9, -1.0, 0.5), tex=PIPE),
            cube((0.9, -10, -0.5), (1.6, -1.0, 0.5), tex=PIPE),
            cube((-1.9, -10.6, -0.7), (-0.5, -9.6, 0.7), tex=PLATE),
            cube((0.5, -10.6, -0.7), (1.9, -9.6, 0.7), tex=PLATE),
        ]},
    ], stats={"attack": 1.5}),
    "arm/shovel_arm": gated(["shovel"], ["sweeping_arc", "knockback", "element:earth"], [
        {"name": "upper", "pivot": [0, 0, 0], "rot": [0, 0, -8], "stretch": [1.0, 1.2], "role": "upper",
         "cubes": [cube((-1.3, -10, -1.3), (1.3, 0, 1.3), "skin")]},
        {"name": "lower", "parent": "upper", "pivot": [0, -10, 0], "rot": [12, 0, 0], "stretch": [1.0, 1.2], "role": "lower",
         "cubes": [cube((-1.6, -7, -1.6), (1.6, 0, 1.6), tex=PLATE), cube((-1.8, -7.4, -1.8), (1.8, -6.4, 1.8), tex=BAND)]},
        {"name": "shovel", "parent": "lower", "pivot": [0, -7.4, 0], "role": "end", "cubes": [
            cube((-0.5, -6, -0.5), (0.5, 0, 0.5), tex=PIPE),
            # the blade, black from the firebox
            cube((-3.2, -12, -1.4), (3.2, -6, -0.6), tex="relicforge:block/boiler_shell"),
            cube((-3.5, -11.8, -1.0), (-3.0, -6.4, 0.6), tex=BAND),
            cube((3.0, -11.8, -1.0), (3.5, -6.4, 0.6), tex=BAND),
            cube((-3.0, -12.3, -1.6), (3.0, -11.7, -0.4), tex=SEAM, glow=True),
        ]},
    ], stats={"attack": 2.0, "speed": -0.01}, attacks=["slam"]),
    "fixture/insulation_mantle": {
        "weight": 10, "provides": [TAG, "mantle"], "stats": {"armor": 3, "health": 6},
        "affinity": ["shield", "rampart", "element:fire"], "attach": ["back", "chest", "nape"],
        "bones": [{"name": "mantle", "pivot": [0, 0, 0], "role": "growth", "cubes": [
            cube((-5.0, -1.0, -3.0), (5.0, 3.0, 3.0), tex=PLATE),
            cube((-5.4, 0.4, -3.4), (5.4, 1.4, 3.4), tex=BAND),
            cube((-4.6, -4.0, 1.6), (4.6, -1.0, 2.8), tex=PLATE),
        ]}]},
    "fixture/pressure_tank": {
        "weight": 10, "provides": [TAG, "tank"], "stats": {"health": 8, "speed": -0.01},
        "affinity": ["burst_damage", "area", "element:fire"], "attach": ["back", "belly", "chest"],
        "bones": [{"name": "tank", "pivot": [0, 0, 0], "role": "growth", "cubes": [
            cube((-3.0, 0, -3.0), (3.0, 9.0, 3.0), tex=PLATE),
            cube((-3.3, 1.5, -3.3), (3.3, 2.3, 3.3), tex=BAND),
            cube((-3.3, 6.7, -3.3), (3.3, 7.5, 3.3), tex=BAND),
            cube((-1.6, 3.2, -3.4), (1.6, 6.0, -3.0), tex="relicforge:block/main_gauge_4", fit=["north"]),
            cube((-0.6, 9.0, -0.6), (0.6, 11.0, 0.6), tex=PIPE),
            cube((-1.0, 11.0, -1.0), (1.0, 11.6, 1.0), tex="relicforge:block/valve_red"),
        ]}]},
    "fixture/coal_scuttle": {
        "weight": 6, "provides": [TAG, "scuttle"], "stats": {"health": 4},
        "affinity": ["lobbed_flask", "lingering_residue", "element:fire"], "attach": ["belly", "chest", "back"],
        "bones": [{"name": "scuttle", "pivot": [0, 0, 0], "role": "growth", "cubes": [
            cube((-3.0, 0, -2.4), (3.0, 3.6, 2.4), tex=PLATE),
            cube((-2.6, 3.0, -2.0), (2.6, 3.8, 2.0), tex=SEAM, glow=True),
            cube((-3.3, 1.2, -2.7), (3.3, 1.8, 2.7), tex=BAND),
        ]}]},
    "skin/soot": {
        "weight": 1, "provides": [TAG], "requires_any": [TAG], "excludes": ["sea"], "affinity": ["element:fire", "element:metal"],
        "skin": {"material": "skin_ashen", "tints": ["#5a524c", "#4a433e", "#64584e"]}},
}


def main():
    for path, part in PARTS.items():
        with open(f"{OUT}/{path}.json", "w") as f:
            json.dump(part, f, indent=1)
            f.write("\n")
    print(f"{len(PARTS)} Stoker parts written")


if __name__ == "__main__":
    main()
