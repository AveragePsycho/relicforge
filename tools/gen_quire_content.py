#!/usr/bin/env python3
"""New Leaf step 6c (rf627): the Quires' notables, family by family, as core/leaf/margin/QuireContent.java + lang.

Each family is one kind of play the mod has (a condition it waits on, the stats it leans on). A Quire of a family
grafts Strokes of the family's stat (STROKE) and one to three of its notables. Writes the Java file and prints the lang
entries as JSON (fed to the lang inserter). Deterministic. Run from the repo root:
    python3 tools/gen_quire_content.py > /tmp/quire_lang.json
"""
import json

S = {'cc': 'CRIT_CHANCE', 'cd': 'CRIT_DAMAGE', 'ep': 'ELEMENT_POWER', 'pp': 'PHYSICAL_POWER', 'ap': 'ARMOR_PEN', 'md': 'MELEE_DAMAGE',
     'as': 'ATTACK_SPEED', 'cr': 'COOLDOWN_RECOVERY', 'hp': 'HEALING_POWER', 'hr': 'HEALTH_REGEN', 'mm': 'MAX_MANA',
     'mr': 'MANA_REGEN', 'ms': 'MAX_STAMINA', 'sr': 'STAMINA_REGEN', 'to': 'TOUGHNESS', 'st': 'STATUS_RESIST',
     're': 'RESISTANCE', 'ar': 'ARMOR', 'kb': 'KNOCKBACK_RES', 'mv': 'MOVE_SPEED'}

# family: (name, stroke stat, stroke value, [(id, name, cond, crew, stat, value, stat, value), ...15])
F = [
 ('storm', 'Storm', 'ep', 0.012, [
  ('thunderhead', 'Thunderhead', 'IN_RAIN', 0, 'ep', .14, 'cc', .04),
  ('downpour', 'Downpour', 'IN_RAIN', 0, 'mr', .30, 'cr', .06),
  ('gale_rider', 'Gale Rider', 'AIRBORNE', 0, 'ep', .12, 'mv', .05),
  ('static_skin', 'Static Skin', 'ALWAYS', 0, 'ep', .05, 'st', .04),
  ('lightning_rod', 'Lightning Rod', 'IN_RAIN', 0, 'cd', .20, 're', .03),
  ('squall', 'Squall', 'SPRINTING', 0, 'ep', .10, 'mv', .04),
  ('eye_of_the_storm', 'Eye of the Storm', 'STILL', 0, 'ep', .14, 'to', .04),
  ('rolling_thunder', 'Rolling Thunder', 'RECENT_KILL', 0, 'ep', .12, 'as', .05),
  ('crosscurrent', 'Crosscurrent', 'AIRBORNE', 0, 'cc', .06, 'cd', .12),
  ('stormcaller', 'Stormcaller', 'RECENT_CAST', 0, 'ep', .10, 'cr', .06),
  ('petrichor', 'Petrichor', 'IN_RAIN', 0, 'hr', .40, 'hp', .08),
  ('sheet_lightning', 'Sheet Lightning', 'ALWAYS', 0, 'cc', .03, 'ep', .04),
  ('hailstones', 'Hailstones', 'IN_RAIN', 0, 'pp', .10, 'ep', .06),
  ('weathervane', 'Weathervane', 'ALWAYS', 0, 'mv', .03, 'kb', .10),
  ('the_long_rain', 'The Long Rain', 'IN_RAIN', 0, 'to', .08, 'ep', .08)]),
 ('tide', 'Tide', 'mr', 0.05, [
  ('undertow_grip', 'Undertow Grip', 'IN_WATER', 0, 'pp', .12, 'kb', .20),
  ('pearl_diver', 'Pearl Diver', 'DEEP_WATER', 0, 'mm', 15, 'mr', .40),
  ('saltblood', 'Saltblood', 'ALWAYS', 0, 'hr', .20, 'st', .05),
  ('rip_current', 'Rip Current', 'IN_WATER', 0, 'mv', .08, 'as', .06),
  ('brine_ward', 'Brine Ward', 'IN_WATER', 0, 'to', .10, 're', .04),
  ('fathom_line', 'Fathom Line', 'DEEP_WATER', 0, 'ep', .14, 'cc', .04),
  ('tidepool', 'Tidepool', 'STILL', 0, 'mr', .35, 'hr', .25),
  ('wave_breaker', 'Wave Breaker', 'IN_WATER', 0, 'md', .14, 'ar', 2),
  ('coral_crown', 'Coral Crown', 'ALWAYS', 0, 'ar', 1.5, 'mr', .10),
  ('drowned_bell', 'Drowned Bell', 'DEEP_WATER', 0, 'cd', .20, 'to', .05),
  ('ebb', 'Ebb', 'LOW_HEALTH', 0, 'hr', .50, 'mr', .20),
  ('flow', 'Flow', 'FULL_HEALTH', 0, 'ep', .10, 'mv', .03),
  ('kelp_bind', 'Kelp Bind', 'IN_WATER', 0, 'cc', .05, 'ap', .06),
  ('spring_tide', 'Spring Tide', 'NIGHT', 0, 'ep', .10, 'mr', .20),
  ('sea_legs', 'Sea Legs', 'ALWAYS', 0, 'kb', .12, 'sr', .10)]),
 ('night', 'Night', 'cd', 0.025, [
  ('moonlit', 'Moonlit', 'NIGHT', 0, 'cc', .06, 'mv', .04),
  ('dusk_blade', 'Dusk Blade', 'NIGHT', 0, 'cd', .22, 'pp', .06),
  ('owl_eyes', 'Owl Eyes', 'NIGHT', 0, 'cc', .05, 'ap', .08),
  ('lone_wolf', 'Lone Wolf', 'ALONE', 0, 'pp', .12, 'ep', .12),
  ('shadow_step', 'Shadow Step', 'SPRINTING', 0, 'mv', .06, 'cc', .04),
  ('night_terror', 'Night Terror', 'NIGHT', 0, 'md', .15, 'cd', .12),
  ('lamplighter', 'Lamplighter', 'ALWAYS', 0, 'cc', .03, 'st', .05),
  ('graveyard_shift_q', 'Late Shift', 'NIGHT', 0, 'sr', .30, 'as', .06),
  ('quiet_hours', 'Quiet Hours', 'OUT_OF_COMBAT', 0, 'mv', .08, 'hr', .30),
  ('new_moon', 'New Moon', 'ALONE', 0, 'cd', .25, 'to', .04),
  ('starless', 'Starless', 'NIGHT', 0, 'ep', .12, 'cr', .05),
  ('nightjar', 'Nightjar', 'AIRBORNE', 0, 'cc', .07, 'mv', .03),
  ('sleepless', 'Sleepless', 'ALWAYS', 0, 'sr', .12, 'mr', .08),
  ('witching_hour', 'Witching Hour', 'NIGHT', 0, 'cr', .08, 'mm', 10),
  ('cold_moon', 'Cold Moon', 'NIGHT', 0, 'to', .08, 're', .04)]),
 ('martial', 'Martial', 'pp', 0.012, [
  ('iron_knuckles', 'Iron Knuckles', 'ALWAYS', 0, 'md', .08, 'ap', .04),
  ('deep_breath', 'Deep Breath', 'LOW_HEALTH', 0, 'sr', .50, 'to', .06),
  ('counterweight', 'Counterweight', 'RECENT_HIT_TAKEN', 0, 'md', .15, 'kb', .15),
  ('footwork', 'Footwork', 'SPRINTING', 0, 'as', .08, 'mv', .04),
  ('long_form', 'Long Form', 'ALWAYS', 0, 'ms', 10, 'sr', .10),
  ('pressure_point', 'Pressure Point', 'FULL_HEALTH', 0, 'cc', .06, 'ap', .08),
  ('rooted_stance', 'Rooted Stance', 'STILL', 0, 'pp', .12, 'kb', .25),
  ('whirl', 'Whirl', 'RECENT_KILL', 0, 'as', .10, 'md', .08),
  ('breaker', 'Breaker', 'ALWAYS', 0, 'ap', .08, 'pp', .03),
  ('iron_shirt', 'Iron Shirt', 'RECENT_HIT_TAKEN', 0, 'ar', 3, 'to', .06),
  ('tiger_claw', 'Tiger Claw', 'ALWAYS', 0, 'cd', .10, 'md', .04),
  ('crane_balance', 'Crane Balance', 'AIRBORNE', 0, 'md', .12, 'cc', .04),
  ('drilled', 'Drilled', 'ALWAYS', 0, 'sr', .15, 'as', .03),
  ('last_round', 'Last Round', 'LOW_HEALTH', 0, 'md', .20, 'pp', .08),
  ('open_palm', 'Open Palm', 'OUT_OF_COMBAT', 0, 'sr', .40, 'ms', 10)]),
 ('conjury', 'Conjury', 'cr', 0.012, [
  ('quick_study', 'Quick Study', 'RECENT_CAST', 0, 'cr', .08, 'mr', .15),
  ('deep_reserve', 'Deep Reserve', 'ALWAYS', 0, 'mm', 15, 'mr', .08),
  ('focused_will', 'Focused Will', 'STILL', 0, 'ep', .14, 'cc', .03),
  ('overchannel', 'Overchannel', 'FULL_HEALTH', 0, 'ep', .12, 'cd', .10),
  ('spell_echo', 'Spell Echo', 'RECENT_CAST', 0, 'ep', .10, 'cc', .04),
  ('runic_memory', 'Runic Memory', 'ALWAYS', 0, 'cr', .05, 'mm', 5),
  ('cantrip', 'Cantrip', 'OUT_OF_COMBAT', 0, 'mr', .50, 'cr', .05),
  ('arc_flash', 'Arc Flash', 'RECENT_KILL', 0, 'ep', .12, 'mr', .20),
  ('sigil_hand', 'Sigil Hand', 'ALWAYS', 0, 'ep', .05, 'cr', .03),
  ('wellspring_q', 'Bottomless Well', 'LOW_HEALTH', 0, 'mr', .60, 'ep', .06),
  ('summoners_patience', "Caller's Patience", 'STILL', 0, 'cr', .10, 'mm', 10),
  ('grand_gesture', 'Grand Gesture', 'RECENT_CAST', 0, 'cd', .18, 'ep', .05),
  ('mana_tide', 'Mana Tide', 'ALWAYS', 0, 'mr', .12, 'mm', 5),
  ('word_of_power', 'Word of Power', 'FULL_HEALTH', 0, 'cc', .06, 'ep', .06),
  ('slow_burn', 'Slow Burn', 'ALWAYS', 0, 'ep', .06, 'cr', -.02)]),
 ('doses', 'Doses', 'hp', 0.02, [
  ('strong_stomach', 'Strong Stomach', 'DOSED', 0, 'st', .12, 'to', .05),
  ('tincture', 'Tincture', 'DOSED', 0, 'hr', .50, 'hp', .10),
  ('bitter_draught', 'Bitter Draught', 'DOSED', 0, 'pp', .12, 'ep', .12),
  ('apothecary', 'Apothecary', 'ALWAYS', 0, 'hp', .08, 'st', .04),
  ('steady_dose', 'Steady Dose', 'DOSED', 0, 'cr', .08, 'mr', .20),
  ('hair_of_the_dog', 'Hair of the Dog', 'LOW_HEALTH', 0, 'hp', .20, 'hr', .30),
  ('tonic_blood', 'Tonic Blood', 'ALWAYS', 0, 'hr', .20, 'hp', .05),
  ('quickening', 'Quickening', 'DOSED', 0, 'as', .08, 'mv', .05),
  ('smelling_salts', 'Smelling Salts', 'RECENT_HIT_TAKEN', 0, 'st', .10, 'kb', .15),
  ('distilled', 'Distilled', 'DOSED', 0, 'cc', .06, 'cd', .12),
  ('philter', 'Philter', 'ALWAYS', 0, 'mr', .08, 'hp', .05),
  ('antidote', 'Antidote', 'ALWAYS', 0, 'st', .08, 're', .02),
  ('second_cup', 'Second Cup', 'DOSED', 0, 'to', .08, 'hr', .30),
  ('bloodwine', 'Bloodwine', 'DOSED', 0, 'md', .12, 'hp', .08),
  ('stillroom', 'Stillroom', 'STILL', 0, 'hp', .12, 'mr', .20)]),
 ('forge', 'Forge', 'ar', 0.5, [
  ('anvil_back', 'Anvil Back', 'ALWAYS', 0, 'ar', 2, 'kb', .10),
  ('quenched', 'Quenched', 'FULL_HEALTH', 0, 'to', .08, 'ar', 2),
  ('phalanx', 'Phalanx', 'SHIELD', 0, 'to', .12, 'kb', .30),
  ('riveted_q', 'Rivet and Plate', 'ALWAYS', 0, 'ar', 1.5, 're', .02),
  ('ward_smith', 'Ward Smith', 'WARDED', 0, 'to', .10, 'pp', .06),
  ('forge_heat', 'Forge Heat', 'RECENT_HIT_TAKEN', 0, 'pp', .12, 'md', .08),
  ('bellows', 'Bellows', 'SPRINTING', 0, 'sr', .30, 'ar', 2),
  ('tempered_edge', 'Tempered Edge', 'ALWAYS', 0, 'ap', .06, 'md', .04),
  ('slag', 'Slag', 'WARD_BROKEN', 0, 'pp', .14, 'to', .06),
  ('hammer_fall', 'Hammer Fall', 'STILL', 0, 'md', .14, 'ap', .06),
  ('heavy_plate', 'Heavy Plate', 'ALWAYS', 0, 'ar', 3, 'mv', -.02),
  ('cooling_rack', 'Cooling Rack', 'OUT_OF_COMBAT', 0, 'hr', .40, 'ar', 1),
  ('master_smith', 'Master Smith', 'ALWAYS', 0, 'to', .04, 'pp', .04),
  ('ember_bed', 'Ember Bed', 'LOW_HEALTH', 0, 'ar', 4, 'to', .08),
  ('chainmail_q', 'Chain and Ring', 'ALWAYS', 0, 'kb', .15, 'ar', 1)]),
 ('backrooms', 'Backrooms', 'mv', 0.008, [
  ('buzzing_tubes', 'Buzzing Tubes', 'IN_BACKROOMS', 0, 'cc', .06, 'mv', .05),
  ('carpet_burn', 'Carpet Burn', 'IN_BACKROOMS', 0, 'pp', .12, 'md', .08),
  ('hum', 'The Hum', 'IN_BACKROOMS', 0, 'st', .12, 'to', .06),
  ('wet_carpet', 'Wet Carpet', 'IN_BACKROOMS', 0, 'hr', .40, 'hp', .08),
  ('no_clip', 'No-Clip', 'IN_BACKROOMS', 0, 'mv', .08, 'kb', .15),
  ('fire_exit', 'Fire Exit', 'LOW_HEALTH', 0, 'mv', .10, 'to', .06),
  ('office_supplies', 'Office Supplies', 'IN_BACKROOMS', 0, 'cr', .08, 'mr', .20),
  ('timecard', 'Timecard', 'IN_BACKROOMS', 0, 'sr', .30, 'ms', 10),
  ('level_zero', 'Level Zero', 'ALWAYS', 0, 'mv', .02, 'st', .04),
  ('yellow_walls', 'Yellow Walls', 'IN_BACKROOMS', 0, 'ep', .12, 'cc', .04),
  ('almond_water', 'Almond Water', 'IN_BACKROOMS', 0, 'hr', .30, 'mr', .20),
  ('endless_halls', 'Endless Halls', 'SPRINTING', 0, 'sr', .25, 'mv', .03),
  ('breakroom', 'Breakroom', 'OUT_OF_COMBAT', 0, 'hr', .30, 'sr', .20),
  ('lost_and_found', 'Lost and Found', 'IN_BACKROOMS', 0, 'cd', .20, 'ap', .06),
  ('after_hours', 'After Hours', 'IN_BACKROOMS', 0, 'ar', 3, 're', .04)]),
 ('blight', 'Blight', 'st', 0.015, [
  ('chitin_skin', 'Chitin Skin', 'IN_BLIGHT', 0, 'ar', 3, 'to', .06),
  ('ichor_veins', 'Ichor Veins', 'IN_BLIGHT', 0, 'hr', .40, 'st', .10),
  ('hive_mind_q', 'Hive Sense', 'IN_BLIGHT', 0, 'cc', .06, 'mv', .04),
  ('root_cutter', 'Root Cutter', 'IN_BLIGHT', 0, 'ap', .10, 'md', .10),
  ('spore_lung', 'Spore Lung', 'ALWAYS', 0, 'st', .08, 'hr', .10),
  ('knot_breaker', 'Knot Breaker', 'IN_BLIGHT', 0, 'pp', .12, 'ep', .12),
  ('resin_coat', 'Resin Coat', 'IN_BLIGHT', 0, 're', .05, 'kb', .15),
  ('plague_doctor', 'Plague Doctor', 'ALWAYS', 0, 'st', .06, 'hp', .06),
  ('strain_reader', 'Strain Reader', 'IN_BLIGHT', 0, 'cd', .20, 'cc', .03),
  ('scorched_earth', 'Scorched Earth', 'IN_BLIGHT', 0, 'ep', .14, 'cr', .05),
  ('hold_breaker', 'Hold Breaker', 'IN_BLIGHT', 0, 'to', .10, 'md', .06),
  ('quarantine', 'Quarantine', 'ALONE', 0, 'st', .12, 'to', .06),
  ('lattice_step', 'Lattice Step', 'IN_BLIGHT', 0, 'mv', .06, 'sr', .20),
  ('burn_it_out', 'Burn It Out', 'RECENT_KILL', 0, 'ep', .10, 'hr', .20),
  ('immune', 'Immune', 'ALWAYS', 0, 're', .03, 'st', .05)]),
 ('kin', 'Kin', 'to', 0.012, [
  ('shoulder_to_shoulder', 'Shoulder to Shoulder', 'NEAR_CREW', 1, 'to', .06, 'kb', .10),
  ('war_song', 'War Song', 'NEAR_CREW', 1, 'pp', .05, 'ep', .05),
  ('campfire', 'Campfire', 'NEAR_CREW', 1, 'hr', .25, 'sr', .10),
  ('watch_my_back', 'Watch My Back', 'NEAR_CREW', 0, 'cc', .06, 'cd', .12),
  ('shared_load', 'Shared Load', 'NEAR_CREW', 1, 'ms', 8, 'mm', 8),
  ('rallying_cry', 'Rallying Cry', 'LOW_HEALTH', 0, 'to', .10, 'hr', .40),
  ('banner_bearer', 'Banner Bearer', 'NEAR_CREW', 1, 'st', .06, 're', .02),
  ('pack_tactics', 'Pack Tactics', 'NEAR_CREW', 0, 'md', .12, 'as', .06),
  ('brothers_keeper', "Keeper's Oath", 'NEAR_CREW', 0, 'hp', .15, 'to', .05),
  ('lead_from_front', 'Lead from the Front', 'NEAR_CREW', 1, 'mv', .03, 'as', .03),
  ('old_friends', 'Old Friends', 'NEAR_CREW', 1, 'cr', .04, 'mr', .10),
  ('newcomer', 'Newcomer', 'ALWAYS', 0, 'hr', .15, 'to', .03),
  ('hearth_tales', 'Hearth Tales', 'OUT_OF_COMBAT', 1, 'mr', .20, 'hr', .20),
  ('call_and_answer', 'Call and Answer', 'NEAR_CREW', 0, 'ep', .12, 'cc', .03),
  ('one_crew', 'One Crew', 'NEAR_CREW', 1, 'to', .04, 'pp', .03)]),
]


def num(v):
    return repr(float(v))


def java():
    out = []
    out.append('package com.jams.relicforge.core.leaf.margin;\n')
    out.append('import com.jams.relicforge.core.leaf.margin.MarginContent.Cond;')
    out.append('import com.jams.relicforge.core.leaf.margin.MarginContent.Gloss;')
    out.append('import com.jams.relicforge.core.stats.Stats;\n')
    out.append('import java.util.LinkedHashMap;\nimport java.util.List;\nimport java.util.Map;\n')
    out.append('/**\n * The Quires\' notables, family by family (New Leaf step 6c). Generated by tools/gen_quire_content.py; edit there.\n'
               ' * Each family is one kind of play: its Strokes give {@link #STROKE}, its notables wait on its conditions.\n */')
    out.append('public final class QuireContent {\n    private QuireContent() {}\n')
    out.append('    /** The families, in order. */')
    out.append('    public static final List<String> FAMILIES = List.of(' + ', '.join('"%s"' % f[0] for f in F) + ');\n')
    out.append('    /** What one of a family\'s grafted Strokes gives on a Common Quire (more by rank). */')
    out.append('    public static final Map<String, Map<String, Double>> STROKE = new LinkedHashMap<>();')
    out.append('    /** Each family\'s notables. */')
    out.append('    public static final Map<String, List<Gloss>> NOTABLES = new LinkedHashMap<>();\n')
    out.append('    private static Gloss g(String id, Cond when, boolean crew, String a, double av, String b, double bv) {')
    out.append('        Map<String, Double> m = new LinkedHashMap<>();\n        m.put(a, av);\n        m.put(b, bv);')
    out.append('        return new Gloss(id, when, m, MarginContent.Proc.NONE, 0, crew);\n    }\n')
    out.append('    static {')
    for fid, _, st, sv, ns in F:
        assert len(ns) == 15, fid
        out.append('        STROKE.put("%s", Map.of(Stats.%s, %s));' % (fid, S[st], num(sv)))
        out.append('        NOTABLES.put("%s", List.of(' % fid)
        rows = []
        for (i, _, c, crew, a, av, b, bv) in ns:
            rows.append('                g("%s", Cond.%s, %s, Stats.%s, %s, Stats.%s, %s)' % (i, c, 'true' if crew else 'false', S[a], num(av), S[b], num(bv)))
        out.append(',\n'.join(rows) + '));')
    out.append('    }\n')
    out.append('    /** The notable {@code id} of any family, or null. */')
    out.append('    public static Gloss notable(String id) {')
    out.append('        for (List<Gloss> l : NOTABLES.values()) for (Gloss g : l) if (g.id().equals(id)) return g;')
    out.append('        return null;\n    }\n}')
    open('src/main/java/com/jams/relicforge/core/leaf/margin/QuireContent.java', 'w').write('\n'.join(out) + '\n')


def lang():
    items = []
    for fid, fname, _, _, ns in F:
        items.append(['quire.relicforge.family.' + fid, fname])
        for (i, name, *_rest) in ns:
            items.append(['quire.relicforge.notable.' + i, name])
    print(json.dumps(items, ensure_ascii=False))


if __name__ == '__main__':
    ids = [n[0] for f in F for n in f[4]]
    assert len(ids) == len(set(ids)) == 150
    java()
    lang()
