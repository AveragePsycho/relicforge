"""Stand-ins for the vanilla blocks a Backrooms level uses, for the offline renderer only (it has no vanilla assets):
Abyss step 4's bone blocks (a whale fall) and mud (silt). Run: python3 tools/backrooms_preview/stand_ins.py
"""
import json, os, sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from gen_backrooms import h, shade, png  # noqa: E402

OUT = os.path.join(os.path.dirname(__file__), "stand_ins")
BONE = (220, 214, 190)


def put(rel, obj):
    path = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=1)


def tex(name, fn):
    path = os.path.join(OUT, "textures/block", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    png(path, [fn(x, y) for y in range(16) for x in range(16)])


def main():
    tex("stand_in_bone_side", lambda x, y: shade(BONE, (0.78 if x in (0, 15) else 0.92) + 0.1 * h(x, y // 3, 900)))
    tex("stand_in_bone_top", lambda x, y: shade(BONE, 0.7 if 4 <= x <= 11 and 4 <= y <= 11 and (x in (4, 11) or y in (4, 11)) else 0.95))
    tex("stand_in_mud", lambda x, y: shade((60, 56, 52), 0.8 + 0.35 * h(x // 2, y // 2, 901)))
    put("models/block/stand_in_bone.json", {"parent": "minecraft:block/cube_column", "textures": {
        "side": "relicforge:block/stand_in_bone_side", "end": "relicforge:block/stand_in_bone_top"}})
    put("models/block/stand_in_mud.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "relicforge:block/stand_in_mud"}})
    put("blockstates/bone_block.json", {"variants": {
        "axis=y": {"model": "relicforge:block/stand_in_bone"},
        "axis=x": {"model": "relicforge:block/stand_in_bone", "x": 90, "y": 90},
        "axis=z": {"model": "relicforge:block/stand_in_bone", "x": 90}}})
    put("blockstates/mud.json", {"variants": {"": {"model": "relicforge:block/stand_in_mud"}}})


if __name__ == "__main__":
    main()
