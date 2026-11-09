#!/usr/bin/env python3
"""Writes the title themes (rf398, Research): data/relicforge/relicforge/title/<id>.json, and the quirk lines'
English text into assets/relicforge/lang/en_us.json. Edit themes here, not in the JSON.

A theme: match tags (what deeds it answers), names ({subject} is what was beaten), boons and quirks in the artifact
affix language (stats / rules), quirks optionally with an "oddity" (what the language can't say) and always a line of
text saying what they do (the boons' lines come from the artifact tooltip)."""
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources")
OUT = os.path.join(ROOT, "data", "relicforge", "relicforge", "title")
LANG = os.path.join(ROOT, "assets", "relicforge", "lang", "en_us.json")


def stat(*pairs):
    """stat("vitality", 2, 4, "move_speed", 0.02, 0.04) -> a stat boon."""
    lines = [{"stat": pairs[i], "min": pairs[i + 1], "max": pairs[i + 2]} for i in range(0, len(pairs), 3)]
    return {"kind": "stat", "stats": lines}


def gear(when, do, cond=None, stats=None):
    rule = {"when": when}
    if cond:
        rule["if"] = cond
    rule["do"] = do
    b = {"kind": "gear", "rules": [rule]}
    if stats:
        b["stats"] = [{"stat": s, "min": lo, "max": hi} for s, lo, hi in stats]
    return b


def me(effect, seconds, amp=0):
    return {"type": "mob_effect", "effect": effect, "seconds": seconds, "amplifier": amp, "target": "self"}


def quirk(text, base=None, oddity=None):
    q = dict(base or {"kind": "gear"})
    if oddity:
        q["oddity"] = oddity
    q["_text"] = text
    return q


def attitude(mob, how):
    return {"type": "attitude", "mob": mob, "attitude": how}


def trace(particle, when):
    return {"type": "trace", "particle": particle, "when": when}


def habit(sound, when):
    return {"type": "habit", "sound": sound, "when": when}


def trade(profession, share):
    return {"type": "trade", "profession": profession, "share": share}


def notice(share):
    return {"type": "notice", "share": share}


# rf402: quirks the artifact language can't say, new kinds.
def effect(eff, when="always", amp=0):
    return {"type": "effect", "effect": eff, "when": when, "amplifier": amp}


def find(item, every):
    """About once every `every` minutes the item turns up on you."""
    return {"type": "find", "item": item, "every": every}


def xp(share):
    return {"type": "xp", "share": share}


# rf402: marks, the power only titles carry. Rolled between lo and hi at Uncommon, x1.6 Rare, x2.5 Fabled, x3.6 Mythic;
# one mark at Uncommon/Rare, two at Fabled, three at Mythic (a First one more).
def dealt(of, lo, hi):
    return {"mark": "dealt", "of": of, "min": lo, "max": hi}


def taken(of, lo, hi):
    return {"mark": "taken", "of": of, "min": lo, "max": hi}


def attr(of, lo, hi):
    assert of in MARKABLE, of
    if ":" not in of:
        of = "minecraft:generic." + of if of in VANILLA else "relicforge:" + of
    return {"mark": "attribute", "of": of, "min": lo, "max": hi}


VANILLA = {"max_health", "armor", "armor_toughness", "attack_damage", "attack_speed", "movement_speed", "knockback_resistance"}  # not luck: its base is 0, so a multiplier does nothing

# Common rolls, so ranks feel the same across themes.
HP = ("max_health", 0.04, 0.07)
ARMOR = ("armor", 0.06, 0.10)
DMG = ("attack_damage", 0.04, 0.06)
SPEED = ("movement_speed", 0.02, 0.035)


# Attribute marks multiply attributes that hold real values: vanilla ones, the six core attributes (points live there)
# and Mana/Stamina. Derived shares (crit chance...) are worked out elsewhere and would barely move.
MARKABLE = VANILLA | {"might", "finesse", "vitality", "intellect", "spirit", "resolve", "max_mana", "max_stamina", "mana_regen",
                      "stamina_regen"}


def a(t):
    return attr(*t)


THEMES = {
    "unarmoured": dict(
        match=["unarmoured"], conduct="unarmoured", weight=10,
        names=["the Unarmoured", "Bare-Skinned", "the Unclad"],
        boons=[
            stat("armor", 4, 7, "toughness", 1, 2),
            gear("struck", [{"type": "ward", "share": 0.3, "seconds": 5, "target": "self"}], {"chance": 0.3}),
        ],
        marks=[taken("any", -0.05, -0.08), a(HP), dealt("melee", 0.06, 0.09), a(SPEED)],
        quirks=[
            quirk("Iron golems take you for a stray and follow you about.", oddity=attitude("minecraft:iron_golem", "follow")),
            quirk("Armorers sell to you dearly. They take it personally.", oddity=trade("minecraft:armorer", 0.25)),
            quirk("You move a little lighter, and arrows find you a little easier.", stat("move_speed", 0.02, 0.04, "armor", -1, -1)),
        ]),
    "brink": dict(
        match=["brink"], weight=10,
        names=["Who Stood at the Edge", "Half-a-Heart", "the Unfinished"],
        boons=[
            gear("low_health", [{"type": "undying", "seconds": 4, "health": 0.25, "target": "self"}], {"cooldown": 600}),
            gear("low_health", [me("minecraft:speed", 5, 1), me("minecraft:resistance", 5, 0)], {"cooldown": 120}),
        ],
        marks=[taken("any", -0.04, -0.07), dealt("any", 0.05, 0.08), attr("vitality", 0.05, 0.08)],
        quirks=[
            quirk("Your heart is loud when you are low: those near can hear it.", oddity=habit("minecraft:block.note_block.basedrum", "low")),
            quirk("Healing is a little slower on you, as if it doesn't quite believe you.", stat("healing_power", -0.06, -0.04)),
            quirk("Wolves won't hunt with you. They can smell how close you came.", oddity=attitude("minecraft:wolf", "fear")),
        ]),
    "bare_hands": dict(
        match=["bare_hands"], conduct="bare_handed", weight=10,
        names=["the Knuckle", "Fistwise", "{subject}-Puncher"],
        boons=[
            stat("melee_damage", 0.15, 0.25, "attack_speed", 0.06, 0.1),
            gear("hit", [{"type": "knockback", "strength": 1.2}], {"chance": 0.25}),
        ],
        marks=[dealt("melee", 0.08, 0.12), a(DMG), attr("attack_speed", 0.04, 0.06)],
        quirks=[
            quirk("Your fists leave little puffs of dust in the air.", oddity=trace("minecraft:crit", "fight")),
            quirk("Butchers give you a fair deal, one tradesman to another.", oddity=trade("minecraft:butcher", -0.15)),
            quirk("Your grip is so used to nothing that tools slip: you mine slower.", stat("attack_speed", -0.04, -0.02)),
        ]),
    "bare_core": dict(
        match=["bare_core"], conduct="bare_core", weight=10,
        names=["the Unrelicked", "Plain-Handed", "Coreless"],
        boons=[
            stat("might", 3, 6, "finesse", 3, 6, "vitality", 3, 6),
            stat("health_regen", 0.3, 0.5, "max_stamina", 6, 10),
        ],
        marks=[a(HP), a(DMG), attr("might", 0.05, 0.08), attr("vitality", 0.05, 0.08)],
        quirks=[
            quirk("Relic bearers mark you as easy prey and come for you first.", oddity=attitude("@bearer", "resent")),
            quirk("The Ledger's clerks talk about you, so its hunters find you from further off.", oddity=notice(0.25)),
            quirk("Facsimiles find you hard to read and lose interest sooner.", oddity=notice(-0.2)),
        ]),
    "heights": dict(
        match=["heights"], weight=10,
        names=["Who Fell From the Sky", "Featherless", "the Plummet"],
        boons=[
            gear("landing", [{"type": "area", "radius": 3.5, "effects": [{"type": "damage", "share": 0.5}, {"type": "launch", "strength": 0.8}]}]),
            gear("sprint_start", [{"type": "resist", "damage": "fall", "share": 1, "seconds": 8, "target": "self"}]),
        ],
        marks=[taken("fall", -0.15, -0.22), dealt("vs:monster", 0.05, 0.08), a(SPEED)],
        quirks=[
            quirk("Phantoms won't come near you.", oddity=attitude("minecraft:phantom", "fear")),
            quirk("Feathers drift off you as you run.", oddity=trace("minecraft:white_ash", "sprint")),
            quirk("Parrots perch on nothing near you. They follow you instead.", oddity=attitude("minecraft:parrot", "follow")),
        ]),
    "drowned": dict(
        match=["drowned", "abyss", "aquatic"], weight=10,
        names=["Twice-Drowned", "the Breathless", "Lungs of the Deep"],
        boons=[
            gear("interval", [me("minecraft:water_breathing", 4)], {"seconds": 3, "self": "underwater"}),
            gear("interval", [me("minecraft:dolphins_grace", 4)], {"seconds": 3, "self": "in_water"}, stats=[("water_power", 0.06, 0.1)]),
        ],
        marks=[taken("drown", -0.15, -0.2), dealt("vs:aquatic", 0.08, 0.12), attr("max_stamina", 0.06, 0.1)],
        quirks=[
            quirk("Rain mends you a little.", gear("interval", [{"type": "heal", "share": 0.02, "target": "self"}], {"seconds": 5, "world": "rain", "self": "wet"})),
            quirk("Drowned ignore you, mistaking you for one of their own.", oddity=attitude("minecraft:drowned", "ignore")),
            quirk("Fishermen sell to you cheaply. You smell of the sea.", oddity=trade("minecraft:fisherman", -0.2)),
        ]),
    "fire": dict(
        match=["fire", "nether", "element:fire"], weight=10,
        names=["the Scorched", "Ash-Walker", "Kindled"],
        boons=[
            gear("struck", [me("minecraft:fire_resistance", 6)], {"cooldown": 30, "self": "burning"}, stats=[("fire_power", 0.06, 0.1)]),
            gear("hit", [{"type": "ignite", "seconds": 3}], {"chance": 0.15}),
        ],
        marks=[taken("fire", -0.1, -0.15), dealt("fire", 0.08, 0.12), dealt("relicforge:scalding", 0.08, 0.12)],
        quirks=[
            quirk("Ash falls off you when you walk at night.", oddity=trace("minecraft:ash", "night")),
            quirk("Blazes take you for kin and leave you be, unless you strike first.", oddity=attitude("minecraft:blaze", "ignore")),
            quirk("Water stings: you are a touch slower when wet.", gear("interval", [me("minecraft:slowness", 4)], {"seconds": 3, "self": "wet"})),
        ]),
    "dark": dict(
        match=["dark"], weight=10,
        names=["Lightless", "Who Walks Unlit", "the Dimmed"],
        boons=[
            gear("interval", [me("minecraft:night_vision", 24)], {"seconds": 12, "light_below": 5}),
            stat("crit_chance", 0.04, 0.07),
        ],
        marks=[dealt("vs:monster", 0.05, 0.08), taken("from:monster", -0.04, -0.06), attr("finesse", 0.05, 0.08)],
        quirks=[
            quirk("Bats follow you around like moths around a lamp.", oddity=attitude("minecraft:bat", "follow")),
            quirk("Bright sun makes you squint: a little weaker at noon.", gear("interval", [me("minecraft:weakness", 4)], {"seconds": 3, "world": ["day", "open_sky"]})),
            quirk("Spiders ignore you. You smell of their places.", oddity=attitude("minecraft:spider", "ignore")),
        ]),
    "odd_tool": dict(
        match=["odd_tool"], weight=10,
        names=["the Harvester", "Improviser", "{subject}'s Unlikely End"],
        boons=[
            gear("kill", [{"type": "restore", "resource": "stamina", "share": 0.15}], stats=[("crit_damage", 0.1, 0.15)]),
            stat("finesse", 3, 5, "crit_chance", 0.03, 0.05),
        ],
        marks=[a(DMG), attr("attack_speed", 0.04, 0.07), attr("finesse", 0.05, 0.08)],
        quirks=[
            quirk("Farmers like you: they sell to you cheaply.", oddity=trade("minecraft:farmer", -0.2)),
            quirk("Weaponsmiths don't trust you and charge you more.", oddity=trade("minecraft:weaponsmith", 0.2)),
            quirk("Crops near you sprout tiny green sparks.", oddity=trace("minecraft:happy_villager", "walk")),
        ]),
    "marksman": dict(
        match=["marksman"], weight=10,
        names=["Long-Eye", "the Far Shot", "Distant Hand"],
        boons=[
            gear("hit", [{"type": "mob_effect", "effect": "minecraft:glowing", "seconds": 6, "amplifier": 0}], {"distance_above": 24}),
            stat("crit_chance", 0.05, 0.08, "range", 0.08, 0.12),
        ],
        marks=[dealt("projectile", 0.08, 0.12), taken("projectile", -0.06, -0.1), attr("finesse", 0.05, 0.08)],
        quirks=[
            quirk("Skeletons take it personally and come for you first.", oddity=attitude("minecraft:skeleton", "resent")),
            quirk("Fletchers sell to you cheaply.", oddity=trade("minecraft:fletcher", -0.2)),
            quirk("Close up, you fumble: a little weaker when foes crowd you.", gear("interval", [me("minecraft:weakness", 4)], {"seconds": 3, "foes_within": 3})),
        ]),
    "hazard": dict(
        match=["hazard"], weight=10,
        names=["the Pusher", "Ledge-Keeper", "Who Lets the World Do It"],
        boons=[
            gear("hit", [{"type": "knockback", "strength": 1.6}], {"chance": 0.2}),
            gear("block", [{"type": "area", "radius": 3, "effects": [{"type": "knockback", "strength": 1.4}]}]),
        ],
        marks=[taken("explosion", -0.1, -0.15), attr("knockback_resistance", 0.1, 0.15), dealt("any", 0.04, 0.06)],
        quirks=[
            quirk("Creepers keep their distance from you.", oddity=attitude("minecraft:creeper", "fear")),
            quirk("Goats glare at you and charge when they can.", oddity=attitude("minecraft:goat", "resent")),
            quirk("You hum when you stand at a drop.", oddity=habit("minecraft:block.note_block.chime", "edge")),
        ]),
    "outnumbered": dict(
        match=["outnumbered"], weight=10,
        names=["the Crowd-Breaker", "One Against Many", "the Surrounded"],
        boons=[
            gear("interval", [me("minecraft:resistance", 4)], {"seconds": 3, "foes_within": 4}),
            gear("kill", [{"type": "area", "radius": 4, "effects": [{"type": "knockback", "strength": 1}]}]),
        ],
        marks=[taken("from:monster", -0.05, -0.08), a(ARMOR), dealt("melee", 0.05, 0.08)],
        quirks=[
            quirk("Pillagers single you out.", oddity=attitude("minecraft:pillager", "resent")),
            quirk("Alone you feel the quiet: slightly slower with no foes about.", stat("move_speed", -0.02, -0.01)),
            quirk("Villagers crowd around you when you are near.", oddity=attitude("minecraft:villager", "follow")),
        ]),
    "solo": dict(
        match=["solo"], weight=8,
        names=["the Lone", "Friend of Nothing", "Unaccompanied"],
        boons=[
            stat("vitality", 3, 5, "resolve", 3, 5),
            gear("interval", [{"type": "heal", "share": 0.03, "target": "self"}], {"seconds": 5}),
        ],
        marks=[a(HP), dealt("any", 0.04, 0.07), attr("max_mana", 0.06, 0.1)],
        quirks=[
            quirk("Cats will have nothing to do with you.", oddity=attitude("minecraft:cat", "fear")),
            quirk("Wandering traders sell to you dearly. They've heard about you.", oddity=trade("minecraft:wandering_trader", 0.2)),
            quirk("You talk to yourself, and things answer.", oddity=habit("minecraft:ambient.cave", "night")),
        ]),
    "blight": dict(
        match=["blight"], weight=10,
        names=["Unmaker", "Bane of {subject}", "the Uncorrupted"],
        boons=[
            stat("status_resist", 0.08, 0.12, "resolve", 3, 5),
            gear("kill", [{"type": "heal", "share": 0.15, "target": "self"}], {"target": "monster"}),
        ],
        marks=[dealt("vs:blight", 0.1, 0.14), taken("from:blight", -0.06, -0.1), attr("resolve", 0.05, 0.08)],
        quirks=[
            quirk("The Blight notices you from further away.", oddity=notice(0.3)),
            quirk("Blight Tenders hiss and come for you on sight.", oddity=attitude("@blight", "resent")),
            quirk("Clerics sell you their cures cheaply.", oddity=trade("minecraft:cleric", -0.15)),
        ]),
    "backrooms": dict(
        match=["backrooms", "facsimile"], weight=10,
        names=["the Uninvited", "Off the Clock", "Staff Only"],
        boons=[
            stat("move_speed", 0.04, 0.06, "stamina_regen", 0.1, 0.15),
            gear("dodge", [me("minecraft:speed", 3, 1)]),
        ],
        marks=[dealt("vs:facsimile", 0.1, 0.14), taken("from:facsimile", -0.06, -0.1), a(SPEED)],
        quirks=[
            quirk("A fluorescent hum follows you even outside.", oddity=habit("minecraft:block.beacon.ambient", "always")),
            quirk("Facsimiles find you curious and come closer.", oddity=notice(0.2)),
            quirk("Your footprints are damp, as if from carpet.", oddity=trace("minecraft:falling_water", "walk")),
        ]),
    "undead": dict(
        match=["undead"], weight=10,
        names=["Gravewarden", "the Unburying", "Rest-Giver"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.2}], {"target": "undead"}),
            stat("healing_power", 0.06, 0.1, "resolve", 2, 4),
        ],
        marks=[dealt("vs:undead", 0.1, 0.14), taken("from:undead", -0.06, -0.1), taken("wither", -0.1, -0.15)],
        quirks=[
            quirk("Zombies come for you before anyone else.", oddity=attitude("minecraft:zombie", "resent")),
            quirk("Clerics give you a fair price.", oddity=trade("minecraft:cleric", -0.2)),
            quirk("A chill comes off you at night.", oddity=trace("minecraft:soul", "night")),
        ]),
    "beasts": dict(
        match=["animal", "arthropod"], weight=10,
        names=["the Hunter", "Pelt-Taker", "{subject}'s Dread"],
        boons=[
            gear("kill", [me("minecraft:speed", 4, 0)], stats=[("finesse", 2, 4)]),
            stat("crit_damage", 0.1, 0.15, "move_speed", 0.02, 0.03),
        ],
        marks=[dealt("vs:animal", 0.1, 0.14), dealt("vs:arthropod", 0.1, 0.14), a(SPEED)],
        quirks=[
            quirk("Wild animals bolt when you come near.", oddity=attitude("@animal", "fear")),
            quirk("Foxes follow you, hoping for scraps.", oddity=attitude("minecraft:fox", "follow")),
            quirk("Leatherworkers sell to you cheaply.", oddity=trade("minecraft:leatherworker", -0.2)),
        ]),
    "giants": dict(
        match=["boss"], weight=8,
        names=["Giantfeller", "Bane of {subject}", "the Toppler"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.15}], {"target": "boss"}),
            gear("struck", [{"type": "ward", "share": 0.25, "seconds": 6, "target": "self"}], {"cooldown": 20, "target": "boss"}),
        ],
        marks=[dealt("vs:boss", 0.08, 0.12), taken("from:boss", -0.05, -0.08), a(HP)],
        quirks=[
            quirk("Small things fear you: silverfish and endermites scatter.", oddity=attitude("minecraft:silverfish", "fear")),
            quirk("The Ledger's hunters find you from further away.", oddity=notice(0.2)),
            quirk("Your step is heavy: you make a little thud when you land.", oddity=habit("minecraft:entity.iron_golem.step", "land")),
        ]),
    "ledger": dict(
        match=["ledger"], weight=10,
        names=["the Contracted", "Fine-Print Survivor", "On the Books"],
        boons=[
            stat("resolve", 3, 5, "status_resist", 0.06, 0.1),
            gear("kill", [{"type": "restore", "resource": "mana", "share": 0.1}]),
        ],
        marks=[dealt("any", 0.04, 0.06), taken("any", -0.03, -0.05), attr("resolve", 0.06, 0.09)],
        quirks=[
            quirk("Cartographers sell to you cheaply: you know your way around paperwork.", oddity=trade("minecraft:cartographer", -0.2)),
            quirk("Librarians want nothing to do with your paperwork: they charge more.", oddity=trade("minecraft:librarian", 0.2)),
            quirk("You hear a page turn now and then.", oddity=habit("minecraft:item.book.page_turn", "always")),
        ]),
    "deep": dict(
        match=["deep"], weight=10,
        names=["the Delver", "Bedrock-Born", "Down-Dweller"],
        boons=[
            gear("interval", [me("minecraft:haste", 4)], {"seconds": 3, "y_below": 0}),
            stat("toughness", 1, 2, "vitality", 2, 4),
        ],
        marks=[a(ARMOR), attr("armor_toughness", 0.1, 0.15), taken("from:monster", -0.04, -0.06)],
        quirks=[
            quirk("Masons sell to you cheaply.", oddity=trade("minecraft:mason", -0.2)),
            quirk("The open sky makes you uneasy: slower under it.", gear("interval", [me("minecraft:slowness", 4)], {"seconds": 3, "world": "open_sky"})),
            quirk("Dust trickles off you.", oddity=trace("minecraft:mycelium", "walk")),
        ]),
    "wanderer": dict(
        match=["wanderer"], weight=10,
        names=["the Far-Gone", "Wayfarer", "Who Forgot Home"],
        boons=[
            stat("move_speed", 0.04, 0.07, "max_stamina", 6, 10),
            gear("sprint_start", [me("minecraft:speed", 4, 0)]),
        ],
        marks=[a(SPEED), attr("max_stamina", 0.08, 0.12), attr("stamina_regen", 0.08, 0.12)],
        quirks=[
            quirk("Cartographers sell to you cheaply.", oddity=trade("minecraft:cartographer", -0.2)),
            quirk("Llamas follow you, for some reason.", oddity=attitude("minecraft:llama", "follow")),
            quirk("You whistle on the road.", oddity=habit("minecraft:block.note_block.flute", "sprint")),
        ]),
    "poison": dict(
        match=["poison", "hunger"], weight=10,
        names=["the Bitter", "Wormwood", "Empty-Bellied"],
        boons=[
            stat("status_resist", 0.1, 0.15),
            gear("struck", [{"type": "cleanse", "target": "self"}], {"cooldown": 45}),
        ],
        marks=[taken("magic", -0.1, -0.15), attr("spirit", 0.05, 0.08), dealt("magic", 0.08, 0.12)],
        quirks=[
            quirk("Witches leave you alone. You smell like them.", oddity=attitude("minecraft:witch", "ignore")),
            quirk("You eat like a bird: food fills you a little less.", stat("health_regen", -0.1, -0.05)),
            quirk("Spores drift off you.", oddity=trace("minecraft:spore_blossom_air", "walk")),
        ]),
    "reflect": dict(
        match=["reflect"], weight=10,
        names=["the Mirror", "Turnabout", "Sender-Back"],
        boons=[
            gear("struck", [{"type": "damage", "share": 0.3}], {"chance": 0.25}),
            gear("block", [{"type": "ward", "share": 0.4, "seconds": 5, "target": "self"}]),
        ],
        marks=[taken("projectile", -0.08, -0.12), dealt("any", 0.04, 0.07), a(ARMOR)],
        quirks=[
            quirk("Endermen can't stand to look at you, and leave.", oddity=attitude("minecraft:enderman", "fear")),
            quirk("Glints follow you around.", oddity=trace("minecraft:glow", "always")),
            quirk("Guardians come for you first.", oddity=attitude("minecraft:guardian", "resent")),
        ]),
    "the_end": dict(
        match=["end", "ender"], weight=10,
        names=["Voidtouched", "End-Walker", "Who Looked Back"],
        boons=[
            gear("dodge", [me("minecraft:slow_falling", 3)], stats=[("void_power", 0.06, 0.1)]),
            stat("finesse", 3, 5, "move_speed", 0.03, 0.05),
        ],
        marks=[dealt("vs:ender", 0.1, 0.14), dealt("relicforge:void", 0.08, 0.12), taken("fall", -0.1, -0.15)],
        quirks=[
            quirk("Endermen ignore your gaze.", oddity=attitude("minecraft:enderman", "ignore")),
            quirk("Purple motes drift off you at night.", oddity=trace("minecraft:portal", "night")),
            quirk("Shulkers take it personally.", oddity=attitude("minecraft:shulker", "resent")),
        ]),
    "untouched": dict(
        match=["untouched"], conduct="untouched", weight=10,
        names=["Untouched", "the Unmarked", "Clean-Hands"],
        boons=[
            stat("finesse", 4, 6, "crit_chance", 0.04, 0.06),
            gear("dodge", [me("minecraft:speed", 2, 1)], stats=[("move_speed", 0.02, 0.03)]),
        ],
        marks=[dealt("any", 0.05, 0.08), attr("finesse", 0.05, 0.08), a(SPEED)],
        quirks=[
            quirk("The first hit you take each fight rings like glass.", oddity=habit("minecraft:block.glass.break", "hurt")),
            quirk("Toolsmiths sell to you cheaply. You never wear anything out.", oddity=trade("minecraft:toolsmith", -0.15)),
            quirk("Vexes come for you first.", oddity=attitude("minecraft:vex", "resent")),
        ]),
    # --- rf402: new themes ---------------------------------------------------------------------------------------
    "storm": dict(
        match=["storm"], weight=10,
        names=["Stormcaller", "the Lightning-Kissed", "Who Walks in Thunder", "Thunder's Guest"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.25}], {"chance": 0.2, "world": "thunder"}, stats=[("lightning_power", 0.08, 0.12)]),
            gear("interval", [me("minecraft:speed", 4, 0), me("minecraft:strength", 4, 0)], {"seconds": 3, "world": "rain"}),
        ],
        marks=[taken("lightning", -0.3, -0.45), dealt("lightning", 0.1, 0.14), dealt("relicforge:shock", 0.08, 0.12), a(SPEED)],
        quirks=[
            quirk("Your hair stands on end in the rain.", oddity=trace("minecraft:electric_spark", "rain")),
            quirk("Thunder rolls for you alone now and then.", oddity=habit("minecraft:entity.lightning_bolt.thunder", "rain")),
            quirk("You find copper on you, warm to the touch.", oddity=find("minecraft:copper_ingot", 25)),
        ]),
    "rider": dict(
        match=["rider"], weight=10,
        names=["Saddle-Born", "the Cavalier", "Who Rode It Down", "the Lancer"],
        boons=[
            gear("hit", [{"type": "knockback", "strength": 1.4}], {"self": "mounted"}, stats=[("melee_damage", 0.08, 0.12)]),
            gear("interval", [me("minecraft:resistance", 4)], {"seconds": 3, "self": "mounted"}),
        ],
        marks=[dealt("melee", 0.06, 0.1), a(SPEED), attr("knockback_resistance", 0.1, 0.15), a(HP)],
        quirks=[
            quirk("Horses and llamas wander over to you.", oddity=attitude("minecraft:horse", "follow")),
            quirk("On foot you feel slow, and you are, a little.", stat("move_speed", -0.02, -0.01)),
            quirk("You find a carrot in your pocket now and then, just in case.", oddity=find("minecraft:carrot", 15)),
        ]),
    "shadow": dict(
        match=["shadow"], weight=10,
        names=["the Unseen", "Shadowstep", "Nobody", "the Quiet Knife"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.3}], {"self": "sneaking"}, stats=[("crit_damage", 0.12, 0.18)]),
            stat("crit_chance", 0.05, 0.08, "finesse", 3, 5),
        ],
        marks=[dealt("melee", 0.08, 0.12), attr("finesse", 0.06, 0.09), taken("from:monster", -0.04, -0.06)],
        quirks=[
            quirk("While you sneak you are hard to see.", oddity=effect("minecraft:invisibility", "sneak")),
            quirk("Sunlight glares off you: you glow by day.", oddity=effect("minecraft:glowing", "day")),
            quirk("Cats follow you. They know one of their own.", oddity=attitude("minecraft:cat", "follow")),
        ]),
    "wither": dict(
        match=["wither"], weight=10,
        names=["Wither-Proof", "the Ashen", "Blackened", "Who Rotted and Rose"],
        boons=[
            stat("status_resist", 0.1, 0.14, "necrotic_power", 0.08, 0.12),
            gear("struck", [{"type": "cleanse", "target": "self"}], {"cooldown": 30}),
        ],
        marks=[taken("wither", -0.25, -0.35), dealt("vs:undead", 0.08, 0.12), dealt("relicforge:necrotic", 0.08, 0.12), a(HP)],
        quirks=[
            quirk("Wither skeletons come for you before anyone else.", oddity=attitude("minecraft:wither_skeleton", "resent")),
            quirk("Soot falls off you at night.", oddity=trace("minecraft:smoke", "night")),
            quirk("You find coal on you, still warm.", oddity=find("minecraft:coal", 15)),
        ]),
    "frost": dict(
        match=["frost"], weight=10,
        names=["Frostbitten", "the Rime", "Cold-Blooded", "Who Came In From the Snow"],
        boons=[
            stat("ice_power", 0.08, 0.12, "toughness", 1, 2),
            gear("hit", [me("minecraft:slowness", 3, 1)], {"chance": 0.2}),
        ],
        marks=[taken("freeze", -0.4, -0.6), dealt("relicforge:cold", 0.1, 0.14), attr("vitality", 0.05, 0.08), a(ARMOR)],
        quirks=[
            quirk("Snowflakes drift off you.", oddity=trace("minecraft:snowflake", "walk")),
            quirk("Strays leave you be. You're as cold as they are.", oddity=attitude("minecraft:stray", "ignore")),
            quirk("Warm places make you sluggish.", gear("interval", [me("minecraft:slowness", 4)], {"seconds": 3, "dimension": "minecraft:the_nether"})),
        ]),
    "blind": dict(
        match=["blind"], weight=10,
        names=["the Blindfold", "Who Fought Unseeing", "Dark-Eyed", "Sightless"],
        boons=[
            gear("struck", [{"type": "ward", "share": 0.3, "seconds": 5, "target": "self"}], {"cooldown": 20, "light_below": 5}),
            stat("crit_chance", 0.04, 0.06, "resolve", 3, 5),
        ],
        marks=[taken("from:monster", -0.05, -0.08), dealt("melee", 0.06, 0.1), attr("resolve", 0.06, 0.09)],
        quirks=[
            quirk("In the dark you see a little: night vision in dim places.", oddity=effect("minecraft:night_vision", "dark")),
            quirk("Wardens and sensors hear you less, and the Warden's dark doesn't bother you as much.", oddity=notice(-0.15)),
            quirk("Your eyes water in bright sun.", gear("interval", [me("minecraft:weakness", 4)], {"seconds": 3, "world": ["day", "open_sky"]})),
        ]),
    "executioner": dict(
        match=["executioner"], weight=10,
        names=["the Executioner", "One-Stroke", "Headsman of {subject}", "the Clean Cut"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.5}], {"target_health_below": 0.3}),
            stat("crit_damage", 0.15, 0.22, "melee_damage", 0.06, 0.1),
        ],
        marks=[dealt("melee", 0.1, 0.14), a(DMG), dealt("vs:boss", 0.06, 0.09)],
        quirks=[
            quirk("A bell tolls when you take a life, quietly.", oddity=habit("minecraft:block.bell.use", "fight")),
            quirk("Villagers keep a wary distance and charge a little more.", oddity=trade("*", 0.08)),
            quirk("You find bones on you.", oddity=find("minecraft:bone", 15)),
        ]),
    "tamer": dict(
        match=["tamer"], weight=10,
        names=["Beastfriend", "the Tamer", "Kennel-Keeper", "Who Speaks Wolf"],
        boons=[
            stat("healing_power", 0.08, 0.12, "vitality", 3, 5),
            gear("struck", [{"type": "heal", "share": 0.05, "target": "self"}], {"chance": 0.25}),
        ],
        marks=[a(HP), dealt("vs:monster", 0.05, 0.08), a(SPEED)],
        quirks=[
            quirk("Wild animals no longer bolt from you, and some even follow.", oddity=attitude("@animal", "follow")),
            quirk("Shepherds sell to you cheaply.", oddity=trade("minecraft:shepherd", -0.2)),
            quirk("You find wheat seeds in your pockets.", oddity=find("minecraft:wheat_seeds", 10)),
        ]),
    "cheat_death": dict(
        match=["cheat_death"], weight=12,
        names=["Deathless", "Who Paid the Ferryman Twice", "the Owed", "Not Today"],
        boons=[
            gear("low_health", [{"type": "undying", "seconds": 5, "health": 0.3, "target": "self"}], {"cooldown": 900}),
            stat("vitality", 4, 6, "health_regen", 0.3, 0.5),
        ],
        marks=[a(HP), taken("any", -0.04, -0.07), attr("vitality", 0.06, 0.09), dealt("any", 0.04, 0.06)],
        quirks=[
            quirk("Evokers and vexes hold a grudge: they come for you first.", oddity=attitude("minecraft:evoker", "resent")),
            quirk("A little green glimmer clings to you.", oddity=trace("minecraft:totem_of_undying", "fight")),
            quirk("Experience comes easier to the twice-living.", oddity=xp(0.1)),
        ]),
    "raid": dict(
        match=["raid", "illager"], weight=10,
        names=["Village-Warden", "Bane of Raiders", "Hero of the Hamlet", "the Bell-Ringer"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.25}], {"target": "illager"}),
            gear("interval", [me("minecraft:resistance", 4)], {"seconds": 3, "foes_within": 3}),
        ],
        marks=[dealt("vs:illager", 0.1, 0.14), taken("from:illager", -0.06, -0.1), a(ARMOR)],
        quirks=[
            quirk("Every villager sells to you a little cheaper.", oddity=trade("*", -0.08)),
            quirk("Ravagers come for you first.", oddity=attitude("minecraft:ravager", "resent")),
            quirk("You find emeralds now and then: thanks you never asked for.", oddity=find("minecraft:emerald", 40)),
        ]),
    "piglin": dict(
        match=["piglin"], weight=10,
        names=["Gold-Shy", "the Hoglin-Breaker", "Bastion-Breaker", "Who Took the Gold"],
        boons=[
            gear("hit", [{"type": "ignite", "seconds": 3}], {"chance": 0.2}, stats=[("fire_power", 0.06, 0.1)]),
            stat("armor", 3, 5, "toughness", 1, 2),
        ],
        marks=[dealt("vs:piglin", 0.1, 0.14), taken("fire", -0.08, -0.12), a(ARMOR)],
        quirks=[
            quirk("Piglins ignore you, as if you were wearing gold.", oddity=attitude("minecraft:piglin", "ignore")),
            quirk("Hoglins come for you first.", oddity=attitude("minecraft:hoglin", "resent")),
            quirk("You find gold nuggets on you.", oddity=find("minecraft:gold_nugget", 12)),
        ]),
    "alchemist": dict(
        match=["alchemist"], weight=10,
        names=["the Alchemist", "Iron-Gut", "Many-Potioned", "the Philter"],
        boons=[
            stat("status_resist", 0.12, 0.16, "healing_power", 0.08, 0.12),
            stat("intellect", 3, 5, "cooldown_recovery", 0.04, 0.06),
        ],
        marks=[taken("magic", -0.12, -0.18), dealt("magic", 0.1, 0.14), attr("max_mana", 0.08, 0.12), attr("mana_regen", 0.08, 0.12)],
        quirks=[
            quirk("Witches take you for one of their own.", oddity=attitude("minecraft:witch", "ignore")),
            quirk("Clerics sell their wares to you cheaply.", oddity=trade("minecraft:cleric", -0.2)),
            quirk("Little bubbles rise off you.", oddity=trace("minecraft:effect", "walk")),
        ]),
    "smith": dict(
        match=["smith"], weight=10,
        names=["Master of the Forge", "the Anvil", "Netherite-Clad", "Hammer-Hand"],
        boons=[
            stat("armor", 3, 5, "toughness", 1, 2, "might", 2, 4),
            gear("struck", [{"type": "ward", "share": 0.25, "seconds": 5, "target": "self"}], {"chance": 0.2}),
        ],
        marks=[a(ARMOR), attr("armor_toughness", 0.1, 0.15), a(DMG), attr("might", 0.05, 0.08)],
        quirks=[
            quirk("Armorers, toolsmiths and weaponsmiths sell to you cheaply.", oddity=trade("minecraft:toolsmith", -0.2)),
            quirk("Sparks fly off you when you run.", oddity=trace("minecraft:lava", "sprint")),
            quirk("You find iron nuggets on you.", oddity=find("minecraft:iron_nugget", 10)),
        ]),
    "builder": dict(
        match=["builder"], weight=8,
        names=["the Beacon-Raiser", "Architect", "Mason of Light", "the Keystone"],
        boons=[
            stat("vitality", 3, 5, "resolve", 3, 5),
            gear("interval", [me("minecraft:haste", 4)], {"seconds": 3}),
        ],
        marks=[a(HP), attr("resolve", 0.06, 0.09), taken("fall", -0.1, -0.15)],
        quirks=[
            quirk("Masons sell to you cheaply.", oddity=trade("minecraft:mason", -0.2)),
            quirk("A faint beacon hum follows you.", oddity=habit("minecraft:block.beacon.ambient", "always")),
            quirk("Iron golems follow you around like foremen.", oddity=attitude("minecraft:iron_golem", "follow")),
        ]),
    "hunter": dict(
        match=["hunter"], weight=8,
        names=["Monster Hunter", "the Collector of Heads", "the Completionist", "Who Has Seen Them All"],
        boons=[
            gear("kill", [{"type": "heal", "share": 0.08, "target": "self"}], {"target": "monster"}),
            stat("crit_chance", 0.05, 0.08, "crit_damage", 0.1, 0.15),
        ],
        marks=[dealt("vs:monster", 0.08, 0.12), taken("from:monster", -0.05, -0.08), a(DMG), dealt("vs:animal", 0.08, 0.12)],
        quirks=[
            quirk("Every monster within sight wants a word: they come for you first.", oddity=attitude("#minecraft:skeletons", "resent")),
            quirk("Monsters leave you more of themselves: more experience.", oddity=xp(0.15)),
            quirk("You find a trophy tooth now and then.", oddity=find("minecraft:bone_meal", 12)),
        ]),
    "mimic": dict(
        match=["facsimile"], weight=10,
        names=["Mimic-Breaker", "Who Saw Through It", "the Unfooled", "Not Quite Right"],
        boons=[
            gear("hit", [{"type": "damage", "share": 0.25}], {"chance": 0.3}),
            stat("finesse", 3, 5, "status_resist", 0.06, 0.1),
        ],
        marks=[dealt("vs:facsimile", 0.12, 0.16), taken("from:facsimile", -0.08, -0.12), a(SPEED)],
        quirks=[
            quirk("Facsimiles notice you less.", oddity=notice(-0.25)),
            quirk("A chair creaks behind you sometimes. It's nothing.", oddity=habit("minecraft:block.wood.step", "dark")),
            quirk("You find a scrap of paper on you, with your name on it.", oddity=find("minecraft:paper", 15)),
        ]),
    "sea": dict(
        match=["aquatic"], weight=10,
        names=["the Tidebreaker", "Sea-Scourge", "Guardian-Bane", "Salt-Blooded"],
        boons=[
            gear("interval", [me("minecraft:dolphins_grace", 4), me("minecraft:conduit_power", 4)], {"seconds": 3, "self": "underwater"}),
            stat("water_power", 0.08, 0.12, "max_stamina", 6, 10),
        ],
        marks=[dealt("vs:aquatic", 0.1, 0.14), taken("drown", -0.2, -0.3), taken("from:aquatic", -0.06, -0.1)],
        quirks=[
            quirk("Dolphins swim alongside you.", oddity=attitude("minecraft:dolphin", "follow")),
            quirk("Guardians come for you first.", oddity=attitude("minecraft:guardian", "resent")),
            quirk("You find a prismarine shard on you.", oddity=find("minecraft:prismarine_shard", 20)),
        ]),
    "explorer": dict(
        match=["explorer"], weight=8,
        names=["the Cartographer", "Map-Maker", "Every Road", "the Far Corner"],
        boons=[
            stat("move_speed", 0.05, 0.08, "stamina_regen", 0.1, 0.15),
            gear("sprint_start", [me("minecraft:jump_boost", 4, 0), me("minecraft:speed", 4, 0)]),
        ],
        marks=[a(SPEED), attr("max_stamina", 0.08, 0.12), taken("fall", -0.1, -0.15)],
        quirks=[
            quirk("Cartographers sell to you cheaply.", oddity=trade("minecraft:cartographer", -0.25)),
            quirk("You find a map scrap now and then.", oddity=find("minecraft:paper", 20)),
            quirk("Your footsteps raise little puffs of dust.", oddity=trace("minecraft:cloud", "sprint")),
        ]),
    "eccentric": dict(
        match=["odd"], weight=10,
        names=["the Eccentric", "Peculiar", "Strange Company", "the Odd One"],
        boons=[
            stat("intellect", 3, 5, "spirit", 3, 5),
            gear("kill", [{"type": "restore", "resource": "mana", "share": 0.12}], {"chance": 0.5}),
        ],
        marks=[attr("intellect", 0.05, 0.08), attr("max_mana", 0.06, 0.1), dealt("any", 0.04, 0.06)],
        quirks=[
            quirk("Note blocks play themselves near you.", oddity=habit("minecraft:block.note_block.harp", "walk")),
            quirk("Bees follow you about.", oddity=attitude("minecraft:bee", "follow")),
            quirk("You find odd things on you: a feather, a button, a stick.", oddity=find("minecraft:feather", 10)),
        ]),
    "noted": dict(
        any=True, weight=2,
        names=["the Noted", "Of Some Repute", "the Remarkable"],
        boons=[
            stat("vitality", 2, 4, "might", 2, 4, "intellect", 2, 4),
            stat("cooldown_recovery", 0.04, 0.06, "stamina_regen", 0.08, 0.12),
        ],
        marks=[a(HP), a(DMG), attr("max_mana", 0.05, 0.08), attr("max_stamina", 0.05, 0.08)],
        quirks=[
            quirk("Villagers sell to you a little cheaper. They've heard of you.", oddity=trade("*", -0.05)),
            quirk("The Ledger's hunters find you from a little further.", oddity=notice(0.1)),
            quirk("A little brass glint follows you.", oddity=trace("minecraft:wax_on", "sprint")),
        ]),
    # rf423: the cured Archivist's post-doctoral themes (design 7.3); their tags only exist in a cured world.
    "fellow": dict(
        match=["postdoc"], weight=3,
        names=["Fellow of the Premises", "the Archivist's Correspondent", "Post-Doctoral"],
        boons=[
            stat("intellect", 3, 5, "resolve", 3, 5),
            gear("kill", [{"type": "restore", "resource": "mana", "share": 0.1}]),
        ],
        marks=[attr("intellect", 0.05, 0.08), dealt("any", 0.04, 0.06), a(HP)],
        quirks=[
            quirk("Now and then a page turns somewhere far above you.", oddity=habit("minecraft:item.book.page_turn", "always")),
            quirk("Librarians treat you as a colleague.", oddity=trade("minecraft:librarian", -0.2)),
            quirk("Loose notes in a careful hand turn up in your pockets.", oddity=find("minecraft:paper", 20)),
        ]),
    "dormant": dict(
        match=["dormant"], weight=12,
        names=["Sleep-Keeper", "Who Let It Lie", "the Quiet Hand"],
        boons=[
            stat("vitality", 3, 5, "status_resist", 0.06, 0.1),
            gear("kill", [me("minecraft:regeneration", 3)]),
        ],
        marks=[dealt("vs:blight", 0.1, 0.14), taken("from:blight", -0.08, -0.12), a(ARMOR)],
        quirks=[
            quirk("Spores drift after you, sleepy and harmless.", oddity=trace("minecraft:spore_blossom_air", "walk")),
            quirk("You walk softly, and your steps barely sound.", oddity=habit("minecraft:block.wood.step", "dark")),
            quirk("Ash settles on you at night.", oddity=trace("minecraft:ash", "night")),
        ]),
    "finished_dish": dict(
        match=["finished_dish"], weight=12,
        names=["Who Went Back In", "Lattice-Walker", "Of the Finished Dish"],
        boons=[
            stat("might", 3, 5, "toughness", 2, 3),
            gear("struck", [{"type": "ward", "share": 0.3, "seconds": 4, "target": "self"}], {"chance": 0.2}),
        ],
        marks=[dealt("vs:blight", 0.08, 0.12), dealt("vs:facsimile", 0.06, 0.1), taken("from:blight", -0.06, -0.1)],
        quirks=[
            quirk("A faint glow hangs about you, like lattice light.", oddity=trace("minecraft:glow", "always")),
            quirk("Copper turns up on you, warm, as if from a machine.", oddity=find("minecraft:copper_ingot", 30)),
            quirk("A low hum follows you, like a Works far off.", oddity=habit("minecraft:block.beacon.ambient", "always")),
        ]),
    "marked": dict(
        match=["marked"], weight=14,
        names=["Countersigned", "Clerk-Breaker", "Countersigned by {subject}"],
        boons=[
            stat("crit_chance", 0.04, 0.06, "crit_damage", 0.08, 0.12),
            stat("finesse", 3, 5, "cooldown_recovery", 0.04, 0.06),
        ],
        marks=[dealt("vs:department_head", 0.1, 0.15), dealt("vs:boss", 0.05, 0.08), taken("from:boss", -0.05, -0.08)],
        quirks=[
            quirk("A bell rings once when you start a fight, like a desk bell.", oddity=habit("minecraft:block.bell.use", "fight")),
            quirk("Librarians want more from you. They know what you did to their clerks.", oddity=trade("minecraft:librarian", 0.2)),
            quirk("Paper turns up on you, stamped with a seal that isn't the Ledger's.", oddity=find("minecraft:paper", 15)),
        ]),
    # Backrooms PvP (pvp/backrooms-pvp-design.md section 6, P9A): titles from killing players in the Backrooms. Their tags
    # only come from pvp.PvpKills: giant_killer (stood 15+ above you), hostile_workplace (3+ on one trip), grievance
    # (the one who struck you down), holdout (outnumbered by players, or at a fifth of your health).
    "giant_killer": dict(
        match=["giant_killer"], weight=14,
        names=["Who Felled a Director", "Giant-Killer", "the Upstart"],
        boons=[
            stat("crit_damage", 0.1, 0.16, "might", 2, 4),
            gear("kill", [{"type": "restore", "resource": "mana", "share": 0.12}], stats=[("crit_chance", 0.03, 0.05)]),
        ],
        marks=[dealt("vs:player", 0.06, 0.1), dealt("vs:boss", 0.05, 0.08), a(HP)],
        quirks=[
            quirk("The Ledger's clerks talk about you, so its hunters find you from further off.", oddity=notice(0.2)),
            quirk("Gold flecks drift off you as you run.", oddity=trace("minecraft:wax_on", "sprint")),
            quirk("Librarians make an upstart pay full price, and then some.", oddity=trade("minecraft:librarian", 0.15)),
        ]),
    "hostile_workplace": dict(
        match=["hostile_workplace"], weight=14,
        names=["the Hostile Colleague", "Office Politician", "Who Clocked Others Out"],
        boons=[
            gear("kill", [{"type": "restore", "resource": "stamina", "share": 0.15}]),
            stat("attack_speed", 0.05, 0.08, "move_speed", 0.02, 0.03),
        ],
        marks=[dealt("vs:player", 0.05, 0.08), a(SPEED), attr("max_stamina", 0.06, 0.1)],
        quirks=[
            quirk("Somewhere a door creaks open when you start a fight.", oddity=habit("minecraft:block.wooden_door.open", "fight")),
            quirk("A whiff of burnt coffee follows you about.", oddity=trace("minecraft:smoke", "walk")),
            quirk("Memos turn up in your pockets, all addressed to someone else.", oddity=find("minecraft:paper", 20)),
        ]),
    "grievance": dict(
        match=["grievance"], weight=14,
        names=["Who Filed a Complaint", "the Aggrieved", "Countersigned in Red"],
        boons=[
            gear("struck", [{"type": "ward", "share": 0.3, "seconds": 4, "target": "self"}], {"chance": 0.25}),
            stat("resolve", 3, 5, "status_resist", 0.06, 0.1),
        ],
        marks=[dealt("vs:player", 0.08, 0.12), taken("any", -0.04, -0.06), attr("resolve", 0.05, 0.08)],
        quirks=[
            quirk("Carbon copies of your complaint turn up on you.", oddity=find("minecraft:paper", 15)),
            quirk("Pages rustle about you when you are badly hurt.", oddity=habit("minecraft:item.book.page_turn", "low")),
            quirk("Clerics hear you out, and charge you less for it.", oddity=trade("minecraft:cleric", -0.15)),
        ]),
    # Nether/End step 7: plant staff and line crew.
    "stoker": dict(
        match=["stoker", "plenum"], weight=10,
        names=["the Stoker", "Plant Hand", "Who Turned the Valves"],
        boons=[
            gear("hit", [{"type": "ignite", "seconds": 2}], {"chance": 0.15}, stats=[("fire_power", 0.06, 0.1)]),
            stat("armor", 3, 5, "toughness", 1, 2),
        ],
        marks=[taken("fire", -0.1, -0.15), dealt("relicforge:scalding", 0.08, 0.12), a(ARMOR)],
        quirks=[
            quirk("Steam rises off you in the rain.", oddity=trace("minecraft:cloud", "rain")),
            quirk("Magma cubes take you for plant staff and leave you be.", oddity=attitude("minecraft:magma_cube", "ignore")),
            quirk("Somewhere a pipe knocks when you fight.", oddity=habit("minecraft:block.iron_trapdoor.close", "fight")),
        ]),
    "splicer": dict(
        match=["splicer", "interstice"], weight=10,
        names=["the Splicer", "Line Crew", "Who Walked the Strands"],
        boons=[
            gear("interval", [me("minecraft:slow_falling", 4)], {"seconds": 3, "self": "in_transit"}),
            stat("move_speed", 0.03, 0.05, "finesse", 3, 5),
        ],
        marks=[dealt("relicforge:void", 0.08, 0.12), taken("fall", -0.1, -0.15), a(SPEED)],
        quirks=[
            quirk("Pale threads trail off you as you walk.", oddity=trace("minecraft:end_rod", "walk")),
            quirk("Shulkers take you for line crew and let you pass.", oddity=attitude("minecraft:shulker", "ignore")),
            quirk("A taut hum follows you at night.", oddity=habit("minecraft:block.amethyst_block.resonate", "night")),
        ]),
    "holdout": dict(
        match=["holdout"], weight=14,
        names=["the Holdout", "Last One Standing", "Who Stayed Late"],
        boons=[
            gear("low_health", [me("minecraft:speed", 5, 1)], {"cooldown": 90}),
            stat("armor", 3, 5, "toughness", 1, 2),
        ],
        marks=[taken("any", -0.05, -0.08), dealt("vs:player", 0.05, 0.08), attr("vitality", 0.05, 0.08)],
        quirks=[
            quirk("A tube light's buzz follows you in the dark.", oddity=habit("minecraft:block.beacon.ambient", "dark")),
            quirk("Wolves that see you fight won't leave your side.", oddity=attitude("minecraft:wolf", "follow")),
            quirk("You heal a touch slower. You've learned not to count on it.", stat("healing_power", -0.06, -0.04)),
        ]),
}


# rf402: advancements the Ledger takes note of (relicforge/deed/<id>.json). (id, advancement, base, tags, words)
DEED_OUT = os.path.join(ROOT, "data", "relicforge", "relicforge", "deed")
DEEDS = [
    ("respawn_dragon", "minecraft:end/respawn_dragon", 60, ["end", "boss"], "Called the Ender Dragon back to be killed again"),
    ("elytra", "minecraft:end/elytra", 50, ["end", "heights"], "Took wing from the End Cities"),
    ("levitate", "minecraft:end/levitate", 40, ["end", "heights"], "Floated fifty blocks on a Shulker's spite"),
    ("dragon_breath", "minecraft:end/dragon_breath", 25, ["end", "alchemist"], "Bottled the Dragon's breath"),
    ("spyglass_at_dragon", "minecraft:adventure/spyglass_at_dragon", 20, ["end", "odd"], "Looked the Dragon in the eye through a spyglass"),
    ("return_to_sender", "minecraft:nether/return_to_sender", 45, ["reflect", "nether", "marksman"], "Sent a Ghast's fireball home"),
    ("uneasy_alliance", "minecraft:nether/uneasy_alliance", 70, ["odd", "nether"], "Brought a Ghast to the Overworld, then killed it"),
    ("fast_travel", "minecraft:nether/fast_travel", 30, ["nether", "wanderer"], "Crossed seven kilometres of Overworld through the Nether"),
    ("all_potions", "minecraft:nether/all_potions", 80, ["alchemist"], "Bore every potion's effect at once"),
    ("all_effects", "minecraft:nether/all_effects", 150, ["alchemist", "poison"], "Bore every effect there is at once"),
    ("create_full_beacon", "minecraft:nether/create_full_beacon", 80, ["builder"], "Raised a full Beacon"),
    ("summon_wither", "minecraft:nether/summon_wither", 60, ["boss", "wither"], "Summoned the Wither"),
    ("ride_strider", "minecraft:nether/ride_strider_in_overworld_lava", 40, ["rider", "fire"], "Rode a Strider across Overworld lava"),
    ("explore_nether", "minecraft:nether/explore_nether", 60, ["explorer", "nether"], "Walked every Nether biome"),
    ("netherite_armor", "minecraft:nether/netherite_armor", 50, ["smith"], "Wore a full suit of Netherite"),
    ("hero_of_the_village", "minecraft:adventure/hero_of_the_village", 90, ["raid", "illager", "outnumbered"], "Turned back a raid"),
    ("kill_all_mobs", "minecraft:adventure/kill_all_mobs", 150, ["hunter"], "Killed one of every monster"),
    ("adventuring_time", "minecraft:adventure/adventuring_time", 150, ["explorer", "wanderer"], "Saw every biome of the Overworld"),
    ("sniper_duel", "minecraft:adventure/sniper_duel", 40, ["marksman"], "Shot a Skeleton from fifty blocks"),
    ("two_birds_one_arrow", "minecraft:adventure/two_birds_one_arrow", 50, ["marksman", "odd"], "Felled two Phantoms with one arrow"),
    ("arbalistic", "minecraft:adventure/arbalistic", 70, ["marksman"], "Killed five kinds of creature with one crossbow bolt"),
    ("very_very_frightening", "minecraft:adventure/very_very_frightening", 40, ["storm"], "Struck a villager with lightning"),
    ("surge_protector", "minecraft:adventure/lightning_rod_with_villager_no_fire", 35, ["storm", "builder"], "Kept a village safe from lightning"),
    ("whos_the_pillager_now", "minecraft:adventure/whos_the_pillager_now", 30, ["illager", "marksman"], "Gave a Pillager a taste of its own crossbow"),
    ("bullseye", "minecraft:adventure/bullseye", 30, ["marksman"], "Hit a target's bullseye from thirty blocks"),
    ("powder_snow", "minecraft:adventure/walk_on_powder_snow_with_leather_boots", 15, ["frost"], "Walked on powder snow"),
    ("fall_from_world_height", "minecraft:adventure/fall_from_world_height", 80, ["heights", "brink"], "Fell from the top of the world to the bottom and lived"),
    ("avoid_vibration", "minecraft:adventure/avoid_vibration", 30, ["shadow", "deep"], "Crept past a Sculk Sensor unheard"),
    ("all_exclusive_trims", "minecraft:adventure/trim_with_all_exclusive_armor_patterns", 60, ["smith", "explorer"], "Wore every rare armour trim"),
    ("jukebox_in_meadows", "minecraft:adventure/play_jukebox_in_meadows", 10, ["odd"], "Played music in the meadows"),
    ("complete_catalogue", "minecraft:husbandry/complete_catalogue", 80, ["tamer", "animal"], "Tamed every kind of cat"),
    ("bred_all_animals", "minecraft:husbandry/bred_all_animals", 80, ["tamer", "animal"], "Bred every kind of animal"),
    ("balanced_diet", "minecraft:husbandry/balanced_diet", 80, ["hunger", "odd"], "Ate everything that can be eaten"),
    ("netherite_hoe", "minecraft:husbandry/obtain_netherite_hoe", 40, ["odd_tool", "smith"], "Made a Netherite Hoe, for some reason"),
    ("axolotl_in_a_bucket", "minecraft:husbandry/axolotl_in_a_bucket", 10, ["aquatic", "tamer"], "Caught an Axolotl in a bucket"),
    ("kill_axolotl_target", "minecraft:husbandry/kill_axolotl_target", 25, ["aquatic"], "Fought beside an Axolotl"),
    ("leash_all_frogs", "minecraft:husbandry/leash_all_frog_variants", 40, ["tamer", "animal"], "Led every kind of frog on a lead"),
    ("silk_touch_nest", "minecraft:husbandry/silk_touch_nest", 25, ["odd"], "Moved a bee nest with its bees inside"),
    ("cure_zombie_villager", "minecraft:story/cure_zombie_villager", 40, ["undead", "alchemist"], "Cured a Zombie Villager"),
    ("athanor", "relicforge:main/athanor", 40, ["alchemist"], "Built an Athanor"),
    ("resonant", "relicforge:main/resonant", 50, ["smith"], "Made a station Resonant"),
    ("lattice", "relicforge:main/lattice", 80, ["smith", "blight"], "Brought a Lattice Ingot out of the Annex"),
    ("the_wall", "relicforge:main/the_wall", 60, ["explorer", "heights"], "Reached the wall at the edge of the sky"),
    ("megalodon", "relicforge:main/megalodon", 70, ["aquatic", "abyss", "facsimile"], "Took the jaw of a megalodon"),
    ("kernel_shard", "relicforge:main/kernel_shard", 70, ["blight", "boss"], "Took a shard of a Hegemon's Kernel"),
    ("down_stairs", "relicforge:main/down_stairs", 40, ["backrooms", "deep"], "Took the stairs down"),
    ("works", "relicforge:main/works", 40, ["blight"], "Broke one of a Hive's Works"),
    # Nether/End step 7 (design 5.3): the Plenum's and the Interstice's deeds.
    ("lava_sea", "relicforge:plenum/lava_sea", 40, ["stoker", "heights"], "Walked a Main's roof across a lava sea"),
    ("main_inside", "relicforge:plenum/inside", 35, ["stoker", "explorer"], "Walked the inside of a Main"),
    ("blowdown", "relicforge:plenum/blowdown", 50, ["stoker"], "Closed a Blowdown before it emptied"),
    ("root_cut", "relicforge:plenum/root_cut", 70, ["stoker", "blight"], "Cut a Blight root under a Hive"),
    ("strand_walk", "relicforge:interstice/strand_walk", 45, ["splicer", "heights"], "Walked a Strand from one island to the next"),
    ("every_room", "relicforge:interstice/every_room", 120, ["splicer", "explorer"], "Came through a Stitch into every kind of room"),
    ("own_seam", "relicforge:interstice/own_seam", 60, ["splicer", "blight"], "Cut the plating back by your own world's Seam"),
    ("courier", "relicforge:interstice/courier", 60, ["splicer", "blight"], "Caught a Courier on the Annex's Strand"),
    ("keeper", "relicforge:interstice/keeper", 60, ["end", "boss"], "Struck the Keeper of the Knot down"),
    ("incinerator", "relicforge:plenum/incinerator", 60, ["stoker", "boss"], "Struck the Incinerator down"),
    ("stoked", "relicforge:plenum/stoked", 70, ["stoker", "boss"], "Struck down a Wither stoked by a Main"),
    ("tear_closed", "relicforge:interstice/tear_closed", 50, ["end", "boss"], "Cut the knots holding a tear in the Knot"),
    ("dragon_crew", "relicforge:interstice/dragon_crew", 70, ["end", "boss"], "Killed a respawned Dragon with a Crew"),
    ("ashen", "relicforge:plenum/ashen", 50, ["stoker", "boss"], "Had the Wither burn something off a relic"),
    ("knotted", "relicforge:interstice/knotted", 50, ["end", "boss"], "Had the Dragon tie two relics together"),
]


def write_deeds(lang):
    os.makedirs(DEED_OUT, exist_ok=True)
    for f in os.listdir(DEED_OUT):
        if f.endswith(".json"):
            os.remove(os.path.join(DEED_OUT, f))
    for did, adv, base, tags, words in DEEDS:
        key = f"research.relicforge.deed.{did}"
        lang[key] = words
        with open(os.path.join(DEED_OUT, did + ".json"), "w") as fh:
            json.dump({"advancement": adv, "base": base, "tags": tags, "words": key}, fh, indent=2)
            fh.write("\n")


def main():
    os.makedirs(OUT, exist_ok=True)
    for f in os.listdir(OUT):
        if f.endswith(".json"):
            os.remove(os.path.join(OUT, f))
    lang = {}
    for tid, t in THEMES.items():
        j = {}
        if t.get("any"):
            j["any"] = True
        if t.get("match"):
            j["match"] = t["match"]
        if t.get("verbs"):
            j["verbs"] = t["verbs"]
        j["weight"] = t["weight"]
        if t.get("conduct"):
            j["conduct"] = t["conduct"]
        j["names"] = t["names"]
        j["boons"] = t["boons"]
        qs = []
        for i, q in enumerate(t["quirks"]):
            q = dict(q)
            key = f"title.relicforge.quirk.{tid}.{i}"
            lang[key] = q.pop("_text")
            q["text"] = key
            qs.append(q)
        j["quirks"] = qs
        if t.get("marks"):
            j["marks"] = t["marks"]
        with open(os.path.join(OUT, tid + ".json"), "w") as fh:
            json.dump(j, fh, indent=2)
            fh.write("\n")
    write_deeds(lang)
    with open(LANG) as fh:
        en = json.load(fh)
    for k in [k for k in en if k.startswith("title.relicforge.quirk.") or k.startswith("research.relicforge.deed.")]:
        del en[k]
    en.update(lang)
    with open(LANG, "w") as fh:
        json.dump(en, fh, indent=2, ensure_ascii=False)
        fh.write("\n")
    print(f"wrote {len(THEMES)} themes, {len(DEEDS)} deeds, {len(lang)} lang lines")


if __name__ == "__main__":
    main()
