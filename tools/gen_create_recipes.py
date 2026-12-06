#!/usr/bin/env python3
"""Create integration: recipes Create's own machines run on Relicforge items (Create 6.0.8 for 1.20.1).

Every recipe carries a forge:mod_loaded condition, so without Create none of them load.

Fan washing (create:splashing) turns grit into washed grit, one for one: less than a Runeworks Wash (WASH_YIELD, 1.33),
so the rune line stays the better one. Grit carries its metal in NBT ("Source"), so there is one recipe per metal:
the metals the mod knows byproducts for, and Create's zinc. A metal not listed here still washes in a Runeworks Wash.

Run from the repo root: python3 tools/gen_create_recipes.py
"""
import json
import os

OUT = "src/main/resources/data/relicforge/recipes/compat/create"
# The smelted item grit names as its Source.
SOURCES = [
    "minecraft:iron_ingot",
    "minecraft:gold_ingot",
    "minecraft:copper_ingot",
    "minecraft:netherite_scrap",
    "create:zinc_ingot",
]
CONDITION = [{"type": "forge:mod_loaded", "modid": "create"}]


def nbt(source):
    return '{Source:"%s"}' % source


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main():
    for source in SOURCES:
        name = source.split(":")[1].replace("_ingot", "").replace("_scrap", "")
        write(f"{OUT}/splashing/grit_{name}.json", {
            "conditions": CONDITION,
            "type": "create:splashing",
            "ingredients": [{"type": "forge:partial_nbt", "item": "relicforge:grit", "nbt": nbt(source)}],
            "results": [{"item": "relicforge:washed_grit", "count": 1, "nbt": nbt(source)}],
        })


if __name__ == "__main__":
    main()
