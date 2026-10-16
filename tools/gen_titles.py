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


THEMES = {
    "unarmoured": dict(
        match=["unarmoured"], conduct="unarmoured", weight=10,
        names=["the Unarmoured", "Bare-Skinned", "the Unclad"],
        boons=[
            stat("armor", 4, 7, "toughness", 1, 2),
            gear("struck", [{"type": "ward", "share": 0.3, "seconds": 5, "target": "self"}], {"chance": 0.3}),
        ],
        quirks=[
            quirk("Iron golems take you for a stray and follow you about.", oddity=attitude("minecraft:iron_golem", "follow")),
            quirk("Armorers sell to you dearly; they take it personally.", oddity=trade("minecraft:armorer", 0.25)),
            quirk("You move a little lighter, and arrows find you a little easier.", stat("move_speed", 0.02, 0.04, "armor", -1, -1)),
        ]),
    "brink": dict(
        match=["brink"], weight=10,
        names=["Who Stood at the Edge", "Half-a-Heart", "the Unfinished"],
        boons=[
            gear("low_health", [{"type": "undying", "seconds": 4, "health": 0.25, "target": "self"}], {"cooldown": 600}),
            gear("low_health", [me("minecraft:speed", 5, 1), me("minecraft:resistance", 5, 0)], {"cooldown": 120}),
        ],
        quirks=[
            quirk("Your heart is loud when you are low: those near can hear it.", oddity=habit("minecraft:block.note_block.basedrum", "low")),
            quirk("Healing is a little slower on you, as if it doesn't quite believe you.", stat("healing_power", -0.06, -0.04)),
            quirk("Wolves won't hunt with you; they can smell how close you came.", oddity=attitude("minecraft:wolf", "fear")),
        ]),
    "bare_hands": dict(
        match=["bare_hands"], conduct="bare_handed", weight=10,
        names=["the Knuckle", "Fistwise", "{subject}-Puncher"],
        boons=[
            stat("melee_damage", 0.15, 0.25, "attack_speed", 0.06, 0.1),
            gear("hit", [{"type": "knockback", "strength": 1.2}], {"chance": 0.25}),
        ],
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
        quirks=[
            quirk("Relic bearers mark you as easy prey and come for you first.", oddity=attitude("@bearer", "resent")),
            quirk("The Ledger's clerks talk about you; its hunters find you from further off.", oddity=notice(0.25)),
            quirk("Facsimiles find you hard to read and lose interest sooner.", oddity=notice(-0.2)),
        ]),
    "heights": dict(
        match=["heights"], weight=10,
        names=["Who Fell From the Sky", "Featherless", "the Plummet"],
        boons=[
            gear("landing", [{"type": "area", "radius": 3.5, "effects": [{"type": "damage", "share": 0.5}, {"type": "launch", "strength": 0.8}]}]),
            gear("sprint_start", [{"type": "resist", "damage": "fall", "share": 1, "seconds": 8, "target": "self"}]),
        ],
        quirks=[
            quirk("Phantoms won't come near you.", oddity=attitude("minecraft:phantom", "fear")),
            quirk("Feathers drift off you as you run.", oddity=trace("minecraft:white_ash", "sprint")),
            quirk("Parrots perch on nothing near you; they follow you instead.", oddity=attitude("minecraft:parrot", "follow")),
        ]),
    "drowned": dict(
        match=["drowned", "abyss"], weight=10,
        names=["Twice-Drowned", "the Breathless", "Lungs of the Deep"],
        boons=[
            gear("interval", [me("minecraft:water_breathing", 4)], {"seconds": 3, "self": "underwater"}),
            gear("interval", [me("minecraft:dolphins_grace", 4)], {"seconds": 3, "self": "in_water"}, stats=[("water_power", 0.06, 0.1)]),
        ],
        quirks=[
            quirk("Rain mends you a little.", gear("interval", [{"type": "heal", "share": 0.02, "target": "self"}], {"seconds": 5, "world": "rain", "self": "wet"})),
            quirk("Drowned ignore you, mistaking you for one of their own.", oddity=attitude("minecraft:drowned", "ignore")),
            quirk("Fishermen sell to you cheaply; you smell of the sea.", oddity=trade("minecraft:fisherman", -0.2)),
        ]),
    "fire": dict(
        match=["fire", "nether", "element:fire"], weight=10,
        names=["the Scorched", "Ash-Walker", "Kindled"],
        boons=[
            gear("struck", [me("minecraft:fire_resistance", 6)], {"cooldown": 30, "self": "burning"}, stats=[("fire_power", 0.06, 0.1)]),
            gear("hit", [{"type": "ignite", "seconds": 3}], {"chance": 0.15}),
        ],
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
        quirks=[
            quirk("Bats follow you round like moths round a lamp.", oddity=attitude("minecraft:bat", "follow")),
            quirk("Bright sun makes you squint: a little weaker at noon.", gear("interval", [me("minecraft:weakness", 4)], {"seconds": 3, "world": ["day", "open_sky"]})),
            quirk("Spiders ignore you; you smell of their places.", oddity=attitude("minecraft:spider", "ignore")),
        ]),
    "odd_tool": dict(
        match=["odd_tool"], weight=10,
        names=["the Harvester", "Improviser", "{subject}'s Unlikely End"],
        boons=[
            gear("kill", [{"type": "restore", "resource": "stamina", "share": 0.15}], stats=[("crit_damage", 0.1, 0.15)]),
            stat("finesse", 3, 5, "crit_chance", 0.03, 0.05),
        ],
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
        quirks=[
            quirk("Pillagers single you out.", oddity=attitude("minecraft:pillager", "resent")),
            quirk("Alone you feel the quiet: slightly slower with no foes about.", stat("move_speed", -0.02, -0.01)),
            quirk("Villagers crowd round you when you are near.", oddity=attitude("minecraft:villager", "follow")),
        ]),
    "solo": dict(
        match=["solo"], weight=8,
        names=["the Lone", "Friend of Nothing", "Unaccompanied"],
        boons=[
            stat("vitality", 3, 5, "resolve", 3, 5),
            gear("interval", [{"type": "heal", "share": 0.03, "target": "self"}], {"seconds": 5}),
        ],
        quirks=[
            quirk("Cats will have nothing to do with you.", oddity=attitude("minecraft:cat", "fear")),
            quirk("Wandering traders sell to you dearly; they've heard about you.", oddity=trade("minecraft:wandering_trader", 0.2)),
            quirk("You talk to yourself, and things answer.", oddity=habit("minecraft:ambient.cave", "night")),
        ]),
    "blight": dict(
        match=["blight"], weight=10,
        names=["Unmaker", "Bane of {subject}", "the Uncorrupted"],
        boons=[
            stat("status_resist", 0.08, 0.12, "resolve", 3, 5),
            gear("kill", [{"type": "heal", "share": 0.15, "target": "self"}], {"target": "monster"}),
        ],
        quirks=[
            quirk("The Blight notices you from further away.", oddity=notice(0.3)),
            quirk("Blight Tenders hiss and come for you on sight.", oddity=attitude("@blight", "resent")),
            quirk("Clerics sell you their cures cheaply.", oddity=trade("minecraft:cleric", -0.15)),
        ]),
    "backrooms": dict(
        match=["backrooms"], weight=10,
        names=["the Uninvited", "Off the Clock", "Staff Only"],
        boons=[
            stat("move_speed", 0.04, 0.06, "stamina_regen", 0.1, 0.15),
            gear("dodge", [me("minecraft:speed", 3, 1)]),
        ],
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
        quirks=[
            quirk("Cartographers sell to you cheaply: you know your way round paperwork.", oddity=trade("minecraft:cartographer", -0.2)),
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
        quirks=[
            quirk("Witches leave you alone; you smell like them.", oddity=attitude("minecraft:witch", "ignore")),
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
        quirks=[
            quirk("Endermen can't stand to look at you, and leave.", oddity=attitude("minecraft:enderman", "fear")),
            quirk("Glints follow you around.", oddity=trace("minecraft:glow", "always")),
            quirk("Guardians come for you first.", oddity=attitude("minecraft:guardian", "resent")),
        ]),
    "the_end": dict(
        match=["end"], weight=10,
        names=["Voidtouched", "End-Walker", "Who Looked Back"],
        boons=[
            gear("dodge", [me("minecraft:slow_falling", 3)], stats=[("void_power", 0.06, 0.1)]),
            stat("finesse", 3, 5, "move_speed", 0.03, 0.05),
        ],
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
        quirks=[
            quirk("The first hit you take each fight rings like glass.", oddity=habit("minecraft:block.glass.break", "hurt")),
            quirk("Toolsmiths sell to you cheaply; you never wear anything out.", oddity=trade("minecraft:toolsmith", -0.15)),
            quirk("Vexes come for you first.", oddity=attitude("minecraft:vex", "resent")),
        ]),
    "noted": dict(
        any=True, weight=2,
        names=["the Noted", "Of Some Repute", "the Remarkable"],
        boons=[
            stat("vitality", 2, 4, "might", 2, 4, "intellect", 2, 4),
            stat("cooldown_recovery", 0.04, 0.06, "stamina_regen", 0.08, 0.12),
        ],
        quirks=[
            quirk("Villagers sell to you a little cheaper; they've heard of you.", oddity=trade("*", -0.05)),
            quirk("The Ledger's hunters find you from a little further.", oddity=notice(0.1)),
            quirk("A little brass glint follows you.", oddity=trace("minecraft:wax_on", "sprint")),
        ]),
}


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
        with open(os.path.join(OUT, tid + ".json"), "w") as fh:
            json.dump(j, fh, indent=2)
            fh.write("\n")
    with open(LANG) as fh:
        en = json.load(fh)
    for k in [k for k in en if k.startswith("title.relicforge.quirk.")]:
        del en[k]
    en.update(lang)
    with open(LANG, "w") as fh:
        json.dump(en, fh, indent=2, ensure_ascii=False)
        fh.write("\n")
    print(f"wrote {len(THEMES)} themes, {len(lang)} quirk lines")


if __name__ == "__main__":
    main()
