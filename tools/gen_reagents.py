#!/usr/bin/env python3
"""Writes the shipped reagent JSON (data/relicforge/relicforge/reagent/<id>.json) for alchemy (rf106).
Edit the table here, not the JSON. Aspects are core.alchemy.Aspects ids (signature facets, mana/stamina/health,
the six attributes and mana_regen/stamina_regen/status_resist, cleanse, the oddities, invert, potency); about 1
per item is a normal dose and 3 is full strength. Fineness is where the mortar's band sits (0 coarse, 1 fine),
bloom the crucible hue it goes in at (0..1, red..violet), volatility how much it foams."""
import json, os, sys

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "data", "relicforge", "relicforge", "reagent")

# id: (item, aspects, element, rarity, toxicity, fineness, bloom, volatility)   None = default
R = {
    # bases (lend nothing but the liquid)
    "water":            ("minecraft:water_bucket", {}, "", None, 0, 0.5, 0.55, 0.0),
    "honey":            ("minecraft:honey_bottle", {}, "", None, 0, 0.5, 0.12, 0.0),
    "spirit":           ("minecraft:experience_bottle", {}, "", None, 0, 0.5, 0.3, 0.25),
    # blessings
    "shulker_shell":    ("minecraft:shulker_shell", {"ward": 1.5}, "spatial", None, 2, 0.35, 0.72, None),
    "blaze_powder":     ("minecraft:blaze_powder", {"fervor": 1.2}, "fire", None, 2, 0.8, 0.04, 0.4),
    "rabbit_foot":      ("minecraft:rabbit_foot", {"quicken": 1.5}, "", None, 1, 0.4, 0.35, 0.1),
    "ghast_tear":       ("minecraft:ghast_tear", {"mend": 1.5}, "", None, 1, 0.6, 0.58, 0.05),
    "cactus":           ("minecraft:cactus", {"spite": 1.0}, "verdant", None, 1, 0.3, 0.32, 0.05),
    "flint":            ("minecraft:flint", {"keen": 1.0}, "earth", None, 1, 0.75, 0.1, 0.05),
    "scute":            ("minecraft:scute", {"shell": 1.4, "ward": 0.3}, "water", None, 1, 0.3, 0.45, 0.0),
    "glowstone":        ("minecraft:glowstone_dust", {"radiance": 1.0, "potency": 0.5}, "", None, 2, 0.9, 0.16, 0.15),
    "glow_berries":     ("minecraft:glow_berries", {"thirst": 1.0}, "verdant", None, 1, 0.2, 0.22, 0.05),
    # afflictions
    "cobweb":           ("minecraft:cobweb", {"slow": 1.5}, "", None, 1, 0.2, 0.9, 0.0),
    "quartz":           ("minecraft:quartz", {"expose": 1.0}, "force", None, 1, 0.85, 0.66, 0.05),
    "rotten_flesh":     ("minecraft:rotten_flesh", {"rot": 1.0}, "necrotic", None, 3, 0.25, 0.38, 0.1),
    "prismarine_shard": ("minecraft:prismarine_shard", {"shred": 1.0}, "water", None, 1, 0.7, 0.52, 0.0),
    "ink_sac":          ("minecraft:ink_sac", {"leech": 1.0}, "", None, 2, 0.3, 0.85, 0.05),
    "spider_eye":       ("minecraft:spider_eye", {"sour": 1.0, "weaken": 0.4}, "corrosive", None, 3, 0.35, 0.26, 0.2),
    "sweet_berries":    ("minecraft:sweet_berries", {"bleed": 1.0}, "verdant", None, 1, 0.2, 0.02, 0.05),
    "pointed_dripstone":("minecraft:pointed_dripstone", {"sting": 1.0}, "earth", None, 1, 0.8, 0.08, 0.05),
    "slime_ball":       ("minecraft:slime_ball", {"anchor": 1.0, "slow": 0.4}, "", None, 1, 0.15, 0.28, 0.05),
    "wither_rose":      ("minecraft:wither_rose", {"doom": 1.5}, "necrotic", None, 4, 0.4, 0.95, 0.3),
    "nether_wart":      ("minecraft:nether_wart", {"weaken": 1.2}, "", None, 2, 0.45, 0.0, 0.1),
    "pufferfish":       ("minecraft:pufferfish", {"water_breathing": 1.0, "falter": 0.8}, "water", None, 3, 0.3, 0.5, 0.15),
    "phantom_membrane": ("minecraft:phantom_membrane", {"falter": 1.2}, "psychic", None, 2, 0.5, 0.8, 0.1),
    # reserves
    "lapis":            ("minecraft:lapis_lazuli", {"mana": 1.0}, "", None, 1, 0.85, 0.65, 0.05),
    "sugar":            ("minecraft:sugar", {"stamina": 1.0, "quicken": 0.3}, "", None, 1, 0.95, 0.18, 0.05),
    "cocoa":            ("minecraft:cocoa_beans", {"stamina": 0.8}, "", None, 0.5, 0.6, 0.06, 0.0),
    "glistering_melon": ("minecraft:glistering_melon_slice", {"health": 1.2}, "", None, 1, 0.4, 0.02, 0.0),
    "apple":            ("minecraft:apple", {"health": 0.5}, "", None, 0.5, 0.3, 0.0, 0.0),
    "golden_apple":     ("minecraft:golden_apple", {"health": 2.0, "shell": 0.6}, "", "uncommon", 1, 0.3, 0.15, 0.0),
    # elixirs
    "blaze_rod":        ("minecraft:blaze_rod", {"might": 1.0}, "fire", None, 2, 0.55, 0.06, 0.35),
    "feather":          ("minecraft:feather", {"finesse": 1.0}, "", None, 0.5, 0.65, 0.6, 0.0),
    "golden_carrot":    ("minecraft:golden_carrot", {"vitality": 1.0, "health": 0.3}, "", None, 1, 0.4, 0.12, 0.0),
    "amethyst":         ("minecraft:amethyst_shard", {"intellect": 1.0, "mana": 0.3}, "psychic", None, 1, 0.8, 0.8, 0.1),
    "echo_shard":       ("minecraft:echo_shard", {"spirit": 2.0}, "void", "uncommon", 2, 0.9, 0.76, 0.3),
    "iron_ingot":       ("minecraft:iron_ingot", {"resolve": 1.0, "poise": 0.6}, "", None, 1, 0.9, 0.62, 0.0),
    "prismarine_crystals": ("minecraft:prismarine_crystals", {"mana_regen": 1.0}, "water", None, 1, 0.85, 0.54, 0.0),
    "honeycomb":        ("minecraft:honeycomb", {"stamina_regen": 1.0}, "", None, 0.5, 0.5, 0.13, 0.0),
    "nautilus_shell":   ("minecraft:nautilus_shell", {"status_resist": 1.5}, "water", None, 1, 0.6, 0.5, 0.0),
    # cleanse, oddities
    "milk":             ("minecraft:milk_bucket", {"cleanse": 1.5}, "", None, 0, 0.5, 0.5, 0.0),
    "chorus_fruit":     ("minecraft:chorus_fruit", {"cleanse": 0.8}, "spatial", None, 1, 0.3, 0.74, 0.2),
    "kelp":             ("minecraft:dried_kelp", {"water_breathing": 1.0}, "water", None, 0.5, 0.4, 0.48, 0.0),
    "glow_ink_sac":     ("minecraft:glow_ink_sac", {"night_vision": 1.2}, "", None, 1, 0.3, 0.46, 0.05),
    "magma_cream":      ("minecraft:magma_cream", {"fire_resist": 1.2}, "fire", None, 1, 0.3, 0.05, 0.25),
    "brown_mushroom":   ("minecraft:brown_mushroom", {"shrink": 1.2}, "verdant", None, 2, 0.5, 0.1, 0.1),
    "red_mushroom":     ("minecraft:red_mushroom", {"grow": 1.2}, "verdant", None, 2, 0.5, 0.0, 0.1),
    # special
    "fermented_eye":    ("minecraft:fermented_spider_eye", {"invert": 1.0, "weaken": 0.3}, "corrosive", None, 3, 0.35, 0.25, 0.3),
    "redstone":         ("minecraft:redstone", {"potency": 1.0}, "lightning", None, 1, 0.95, 0.03, 0.2),
    # Facsimile parts: strong, a little toxic
    "facsimile_plate":  ("relicforge:facsimile_plate", {"shell": 1.5, "ward": 0.6}, "earth", None, 2, 0.6, 0.11, 0.05),
    "facsimile_sinew":  ("relicforge:facsimile_sinew", {"stamina": 1.5, "might": 0.6}, "blood", None, 2, 0.25, 0.01, 0.15),
    "facsimile_tooth":  ("relicforge:facsimile_tooth", {"keen": 1.5, "bleed": 0.5}, "", None, 2, 0.85, 0.92, 0.05),
    "facsimile_eye":    ("relicforge:facsimile_eye", {"night_vision": 1.2, "intellect": 0.8}, "psychic", None, 3, 0.3, 0.82, 0.15),
    "facsimile_membrane": ("relicforge:facsimile_membrane", {"quicken": 1.2, "finesse": 0.6}, "", None, 2, 0.4, 0.68, 0.1),
    "facsimile_gill":   ("relicforge:facsimile_gill", {"water_breathing": 2.0}, "water", None, 2, 0.3, 0.5, 0.05),
    "facsimile_fin":    ("relicforge:facsimile_fin", {"quicken": 1.0, "stamina_regen": 0.8}, "water", None, 2, 0.45, 0.56, 0.05),
    "facsimile_fang":   ("relicforge:facsimile_fang", {"sting": 1.5, "sour": 0.5}, "corrosive", None, 3, 0.85, 0.27, 0.2),
    "facsimile_scale":  ("relicforge:facsimile_scale", {"ward": 1.2, "resolve": 0.5}, "water", None, 2, 0.7, 0.47, 0.0),
    "facsimile_fluke":  ("relicforge:facsimile_fluke", {"leech": 1.5}, "blood", None, 3, 0.35, 0.98, 0.15),
    "facsimile_lure":   ("relicforge:facsimile_lure", {"radiance": 1.5, "night_vision": 0.5}, "", None, 2, 0.4, 0.2, 0.2),
    "facsimile_barbel": ("relicforge:facsimile_barbel", {"thirst": 1.5}, "blood", None, 3, 0.3, 0.96, 0.15),
    "megalodon_jaw":    ("relicforge:megalodon_jaw", {"thirst": 2.0, "fervor": 1.0}, "blood", "rare", 4, 0.8, 0.99, 0.25),
    "facsimile_rib":    ("relicforge:facsimile_rib", {"poise": 1.5, "vitality": 0.5}, "", None, 2, 0.8, 0.86, 0.0),
    "facsimile_bile":   ("relicforge:facsimile_bile", {"rot": 1.5, "sour": 0.8}, "corrosive", None, 5, 0.1, 0.24, 0.35),
    "facsimile_cord":   ("relicforge:facsimile_cord", {"anchor": 1.5}, "", None, 2, 0.2, 0.88, 0.05),
    "facsimile_remains":("relicforge:facsimile_remains", {"doom": 1.0, "spite": 0.8}, "necrotic", None, 4, 0.5, 0.4, 0.2),
    "mutant_carapace":  ("relicforge:mutant_carapace", {"shell": 2.0, "ward": 1.2, "resolve": 0.8}, "earth", "rare", 4, 0.7, 0.09, 0.1),
    "mutant_heart":     ("relicforge:mutant_heart", {"health": 2.5, "vitality": 1.5, "mend": 1.0}, "blood", "rare", 5, 0.2, 0.0, 0.3),
    # the Blight (rf185, rf189): ichor corrupts a brew (core.alchemy.BlightBrews); comb and chitin ward against it
    "blight_ichor":     ("relicforge:blight_ichor", {"corrupt": 1.5, "spite": 1.2, "potency": 0.6, "resolve": 0.6}, "psychic", "rare", 5, 0.75, 0.5, 0.35),
    "blight_comb":      ("relicforge:blight_comb", {"blightward": 1.6, "cleanse": 0.6, "resolve": 0.5}, "", "uncommon", 2, 0.55, 0.47, 0.1),
    "blight_chitin":    ("relicforge:blight_chitin", {"blightward": 0.8, "shell": 0.8}, "earth", None, 1, 0.8, 0.84, 0.0),
}

def main():
    os.makedirs(OUT, exist_ok=True)
    for f in os.listdir(OUT):
        if f.endswith(".json"):
            os.remove(os.path.join(OUT, f))
    items = set()
    for rid, (item, aspects, element, rarity, tox, fine, bloom, vol) in R.items():
        assert item not in items, f"{rid}: {item} twice"
        items.add(item)
        e = {"item": item}
        if rid in ("water", "honey", "spirit"):
            e["base"] = rid
        if aspects:
            e["aspects"] = aspects
        if element:
            e["element"] = element
        if rarity:
            e["rarity"] = rarity
        e["toxicity"] = tox
        e["fineness"] = fine
        e["bloom"] = bloom
        if vol is not None:
            e["volatility"] = vol
        with open(os.path.join(OUT, rid + ".json"), "w") as fh:
            json.dump(e, fh, indent=2)
            fh.write("\n")
    print(f"wrote {len(R)} reagents to {os.path.normpath(OUT)}")

if __name__ == "__main__":
    main()
