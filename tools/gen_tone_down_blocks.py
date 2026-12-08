#!/usr/bin/env python3
"""The tone-down's two Blight blocks (project files blight/blight-tone-down-design.md): the Summons (T6A) and the
planted Heart Seed (T3A), plus the Heart Seed item. Models, blockstates, the seed's loot table and lang lines; they
reuse the Hive's own textures (lattice, knot, heart), so no new art. Lit faces are tint index 0, painted in the Hive's
colour by the block colour handler. Blocky, no flesh. Run from the repository root: python3 tools/gen_tone_down_blocks.py
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from gen_backrooms import fit_uvs  # noqa: E402  (keeps uvs on their texture)
from zfight import tidy  # noqa: E402  (no two faces share a plane: no flicker)

RES = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")
ROOT = os.path.join(RES, "assets", "relicforge")
FACES = ("down", "up", "north", "south", "west", "east")
LIT = {"block_light": 15, "sky_light": 15}


def box(f, t, tex, lit=False):
    e = {"from": list(f), "to": list(t), "faces": {k: {"texture": tex} for k in FACES}}
    if lit:
        for d in e["faces"].values():
            d["tintindex"] = 0
        e["shade"] = False
        e["forge_data"] = dict(LIT)
    return e


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as fh:
        json.dump(data, fh, indent=2)
        fh.write("\n")


def model(name, textures, elements, item_display=None):
    data = {"parent": "block/block", "render_type": "minecraft:cutout", "textures": textures, "elements": elements}
    if item_display:
        data["display"] = item_display
    write(os.path.join(ROOT, "models", "block", name + ".json"), tidy(fit_uvs(data)))
    write(os.path.join(ROOT, "blockstates", name + ".json"), {"variants": {"": {"model": "relicforge:block/" + name}}})


def summons():
    """A knot core hung in a lattice cage on a chitin foot, a lit spine above it running up out of the top."""
    els = [box((3, 0, 3), (13, 1, 13), "#cage")]
    for x, z in ((3, 3), (11.5, 3), (3, 11.5), (11.5, 11.5)):
        els.append(box((x, 1, z), (x + 1.5, 13, z + 1.5), "#cage"))
    els += [box((3, 13, 3), (13, 14, 4.5), "#cage"), box((3, 13, 11.5), (13, 14, 13), "#cage"),
            box((3, 13, 4.5), (4.5, 14, 11.5), "#cage"), box((11.5, 13, 4.5), (13, 14, 11.5), "#cage")]
    els += [box((5.5, 4, 5.5), (10.5, 9, 10.5), "#core"), box((5.4, 6, 5.4), (10.6, 7, 10.6), "#glow", lit=True),
            box((7.5, 9, 7.5), (8.5, 15.5, 8.5), "#glow", lit=True), box((7.5, 1, 7.5), (8.5, 4, 8.5), "#glow", lit=True)]
    # the cage on solid strut (photo booth 2026-12-07: the lattice's holes on 1.5-px posts read as missing segments)
    model("blight_summons", {"particle": "relicforge:block/blight_knot", "cage": "relicforge:block/blight_strut",
                             "core": "relicforge:block/blight_knot", "glow": "relicforge:block/blight_knot_glow"}, els)


SEED_ITEM = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 3, 0], "scale": [1.1, 1.1, 1.1]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 1], "scale": [0.5, 0.5, 0.5]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 3, 0], "scale": [0.6, 0.6, 0.6]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 3, 0], "scale": [0.6, 0.6, 0.6]},
}


def heart_seed():
    """A squat lump of Heart chitin, stepped like a cut gem, its seam and crown lit."""
    els = [box((5, 0, 5), (11, 3, 11), "#base"), box((6, 3, 6), (10, 5, 10), "#base"),
           box((4.9, 1.2, 4.9), (11.1, 2, 11.1), "#glow", lit=True), box((7, 5, 7), (9, 6.5, 9), "#glow", lit=True)]
    model("blight_heart_seed", {"particle": "relicforge:block/blight_heart", "base": "relicforge:block/blight_heart",
                                "glow": "relicforge:block/blight_heart_glow"}, els, SEED_ITEM)
    write(os.path.join(ROOT, "models", "item", "heart_seed.json"), {"parent": "relicforge:block/blight_heart_seed"})
    write(os.path.join(RES, "data", "relicforge", "loot_tables", "blocks", "blight_heart_seed.json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "relicforge:heart_seed"}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


LANG = {
    "block.relicforge.blight_summons": "Summons",
    "block.relicforge.blight_heart_seed": "Heart Seed",
    "item.relicforge.heart_seed": "Heart Seed",
    "item.relicforge.heart_seed.desc": "What's left of a Heart. It wants open ground.",
}


def lang():
    path = os.path.join(ROOT, "lang", "en_us.json")
    with open(path) as fh:
        data = json.load(fh)
    data.update(LANG)
    with open(path, "w") as fh:
        json.dump(data, fh, indent=2, ensure_ascii=False)
        fh.write("\n")


def pickaxe():
    path = os.path.join(RES, "data", "minecraft", "tags", "blocks", "mineable", "pickaxe.json")
    with open(path) as fh:
        data = json.load(fh)
    for b in ("relicforge:blight_summons", "relicforge:blight_heart_seed"):
        if b not in data["values"]:
            data["values"].append(b)
    write(path, data)


if __name__ == "__main__":
    summons()
    heart_seed()
    lang()
    pickaxe()
    print("tone-down blocks written")
