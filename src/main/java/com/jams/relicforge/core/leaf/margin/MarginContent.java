package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the Margin's places do (New Leaf depth pass, Jams all A). Glosses are a stat bundle that holds while a
 * condition does, sometimes with a proc and sometimes shared with the crew round you; Hands are three choices per
 * sector pair of clusters; Rubrics (PoE's keystones) and Seals (PoE's unique items) are rule changes with a cost, coded
 * one by one in {@code leaf.margin}. Strokes take a small stat from their sector's pool.
 *
 * <p>Sectors, clockwise from the top: Might, Finesse, Vitality, Intellect, Spirit, Resolve. Each has four clusters of
 * four Glosses; the crew clusters (Kin) sit either side of the Spirit and Resolve border.
 */
public final class MarginContent {
    private MarginContent() {}

    public static final String[] SECTORS = {"might", "finesse", "vitality", "intellect", "spirit", "resolve"};

    /** When a Gloss's stats hold. */
    public enum Cond {
        ALWAYS, LOW_HEALTH, FULL_HEALTH, STILL, SPRINTING, AIRBORNE, IN_WATER, NEAR_CREW, ALONE, NIGHT, IN_BACKROOMS,
        IN_BLIGHT, RECENT_KILL, RECENT_HIT_TAKEN, RECENT_CAST, SHIELD, OUT_OF_COMBAT,
        /** Nine tenths of max health or more (the Ascendancies'). */
        HIGH_HEALTH,
        /** A ward (absorption) up; or none left. */
        WARDED, WARD_BROKEN,
        /** Rain falling on you; deep under water; a dose's strength on you (the Ascendancies'). */
        IN_RAIN, DEEP_WATER, DOSED
    }

    /** Something a Gloss does when it happens. */
    public enum Proc {
        NONE,
        /** On a kill: heal this share of max health. */
        KILL_HEAL,
        /** On a kill: restore this share of max Mana. */
        KILL_MANA,
        /** On a kill: restore this share of max Stamina. */
        KILL_STAMINA,
        /** On a crit: every cooldown recovers this share. */
        CRIT_REFUND,
        /** Hurt for more than a quarter of max health: push foes within this many blocks away. */
        HURT_PUSH,
        /** Hurt for more than a quarter of max health: this many hearts of absorption (once per 20 s). */
        HURT_WARD,
        /** Healing past full becomes absorption, up to this many hearts. */
        OVERHEAL_ABSORB
    }

    /**
     * @param id    content id (lang "margin.relicforge.gloss.<id>")
     * @param when  when its stats hold
     * @param stats what it gives while they do
     * @param proc  what it does on its event
     * @param value the proc's number
     * @param crew  its stats also go to crewmates within {@link #CREW_RANGE} blocks
     */
    public record Gloss(String id, Cond when, Map<String, Double> stats, Proc proc, double value, boolean crew) {}

    /** How far a crew Gloss reaches. */
    public static final double CREW_RANGE = 8;

    /** One of a Hand's three choices: always on while the Hand is lit and chosen. */
    public record HandChoice(String id, Map<String, Double> stats) {}

    // ---- Glosses: [sector][cluster][4] -------------------------------------------------------------------------------

    private static final Gloss[][][] GLOSSES = {
            { // Might: arts, the forge, brawn, breaking
                    {g("iron_palm", Cond.ALWAYS, Stats.PHYSICAL_POWER, 0.10, Stats.MAX_STAMINA, 10),
                            g("flowing_form", Cond.RECENT_KILL, Stats.STAMINA_REGEN, 0.40, Stats.ATTACK_SPEED, 0.10),
                            g("stone_stance", Cond.STILL, Stats.ARMOR, 4, Stats.KNOCKBACK_RES, 0.3, Stats.MELEE_DAMAGE, 0.10),
                            g("thunder_step", Cond.SPRINTING, Stats.MELEE_DAMAGE, 0.15, Stats.PHYSICAL_POWER, 0.05)},
                    {g("anvil_hands", Cond.ALWAYS, Stats.MELEE_DAMAGE, 0.12, Stats.ARMOR_PEN, 0.05),
                            p("quench", Proc.KILL_HEAL, 0.03, Stats.PHYSICAL_POWER, 0.05),
                            g("tempered_grip", Cond.ALWAYS, Stats.ATTACK_SPEED, 0.06, Stats.ARMOR_PEN, 0.06),
                            g("smiths_wrath", Cond.LOW_HEALTH, Stats.MELEE_DAMAGE, 0.25, Stats.PHYSICAL_POWER, 0.10)},
                    {g("broad_back", Cond.ALWAYS, Stats.MAX_STAMINA, 20, Stats.TOUGHNESS, 0.05),
                            p("second_breath", Proc.KILL_STAMINA, 0.25, Stats.STAMINA_REGEN, 0.10),
                            g("bull_rush", Cond.SPRINTING, Stats.KNOCKBACK_RES, 0.4, Stats.MELEE_DAMAGE, 0.10),
                            g("heavy_hand", Cond.ALWAYS, Stats.MELEE_DAMAGE, 0.10, Stats.PHYSICAL_POWER, 0.10, Stats.ATTACK_SPEED, -0.04)},
                    {g("sunder", Cond.ALWAYS, Stats.ARMOR_PEN, 0.12),
                            g("crack_the_shell", Cond.FULL_HEALTH, Stats.ARMOR_PEN, 0.10, Stats.MELEE_DAMAGE, 0.10),
                            g("shatterpoint", Cond.ALWAYS, Stats.CRIT_DAMAGE, 0.20, Stats.PHYSICAL_POWER, 0.05),
                            g("grinding_blow", Cond.RECENT_KILL, Stats.ARMOR_PEN, 0.10, Stats.PHYSICAL_POWER, 0.10)}},
            { // Finesse: footwork, the edge, the wing, quickness
                    {g("light_feet", Cond.ALWAYS, Stats.MOVE_SPEED, 0.05),
                            g("second_wind", Cond.SPRINTING, Stats.COOLDOWN_RECOVERY, 0.15),
                            g("sidestep", Cond.RECENT_HIT_TAKEN, Stats.MOVE_SPEED, 0.15, Stats.KNOCKBACK_RES, 0.1),
                            g("dancers_line", Cond.ALWAYS, Stats.MOVE_SPEED, 0.03, Stats.ATTACK_SPEED, 0.05)},
                    {g("keen_edge", Cond.ALWAYS, Stats.CRIT_CHANCE, 0.04),
                            g("cruel_point", Cond.ALWAYS, Stats.CRIT_DAMAGE, 0.25),
                            g("opening", Cond.FULL_HEALTH, Stats.CRIT_CHANCE, 0.06, Stats.CRIT_DAMAGE, 0.10),
                            p("bleed_out", Proc.CRIT_REFUND, 0.05, Stats.CRIT_CHANCE, 0.02)},
                    {g("updraft", Cond.AIRBORNE, Stats.ELEMENT_POWER, 0.15, Stats.PHYSICAL_POWER, 0.15),
                            g("hawks_eye", Cond.AIRBORNE, Stats.CRIT_CHANCE, 0.08),
                            g("tailwind", Cond.AIRBORNE, Stats.MOVE_SPEED, 0.10, Stats.KNOCKBACK_RES, 0.1),
                            g("stoop", Cond.AIRBORNE, Stats.MELEE_DAMAGE, 0.20)},
                    {g("quicksilver", Cond.ALWAYS, Stats.COOLDOWN_RECOVERY, 0.06),
                            g("hair_trigger", Cond.ALWAYS, Stats.ATTACK_SPEED, 0.08),
                            g("rhythm", Cond.RECENT_CAST, Stats.COOLDOWN_RECOVERY, 0.08, Stats.ATTACK_SPEED, 0.05),
                            g("flurry", Cond.RECENT_KILL, Stats.ATTACK_SPEED, 0.15, Stats.MOVE_SPEED, 0.03)}},
            { // Vitality: the hearth, draughts, the bulwark, second wind
                    {g("warm_hearth", Cond.OUT_OF_COMBAT, Stats.HEALTH_REGEN, 1.0),
                            g("homeward", Cond.OUT_OF_COMBAT, Stats.MOVE_SPEED, 0.10, Stats.STAMINA_REGEN, 0.30),
                            g("deep_sleep", Cond.ALWAYS, Stats.HEALTH_REGEN, 0.3),
                            g("banked_coals", Cond.ALWAYS, Stats.TOUGHNESS, 0.05, Stats.HEALTH_REGEN, 0.2)},
                    {g("iron_gut", Cond.ALWAYS, Stats.STATUS_RESIST, 0.08, Stats.resistance("corrosive"), 0.10),
                            g("steady_blood", Cond.ALWAYS, Stats.HEALING_POWER, 0.10),
                            p("restorative", Proc.KILL_HEAL, 0.02, Stats.HEALTH_REGEN, 0.1),
                            g("sip_and_swing", Cond.RECENT_HIT_TAKEN, Stats.HEALING_POWER, 0.20)},
                    {p("bulwark_pulse", Proc.HURT_PUSH, 4, Stats.TOUGHNESS, 0.05),
                            g("thick_hide", Cond.ALWAYS, Stats.ARMOR, 3, Stats.TOUGHNESS, 0.06),
                            g("bedrock", Cond.STILL, Stats.TOUGHNESS, 0.15),
                            g("shield_wall", Cond.SHIELD, Stats.ARMOR, 6, Stats.KNOCKBACK_RES, 0.3)},
                    {g("last_stand", Cond.LOW_HEALTH, Stats.TOUGHNESS, 0.20, Stats.RESISTANCE, 0.10),
                            g("grit", Cond.LOW_HEALTH, Stats.HEALTH_REGEN, 1.0),
                            g("stubborn", Cond.ALWAYS, Stats.MAX_STAMINA, 10, Stats.TOUGHNESS, 0.04),
                            p("deathless", Proc.HURT_WARD, 4, Stats.TOUGHNESS, 0.03)}},
            { // Intellect: flame, frost and spark; earth and tide; the strange elements; the script
                    {g("kindling", Cond.ALWAYS, Stats.power("fire"), 0.18),
                            g("hoarfrost", Cond.ALWAYS, Stats.power("ice"), 0.18),
                            g("static", Cond.ALWAYS, Stats.power("lightning"), 0.18),
                            g("spill", Cond.RECENT_KILL, Stats.ELEMENT_POWER, 0.15)},
                    {g("deep_root", Cond.ALWAYS, Stats.power("earth"), 0.15, Stats.power("verdant"), 0.10),
                            g("tidecaller", Cond.ALWAYS, Stats.power("water"), 0.18),
                            g("riptide", Cond.IN_WATER, Stats.ELEMENT_POWER, 0.20),
                            g("gale_force", Cond.ALWAYS, Stats.power("force"), 0.18)},
                    {g("hollow_voice", Cond.ALWAYS, Stats.power("void"), 0.15, Stats.power("spatial"), 0.10),
                            g("mind_spike", Cond.ALWAYS, Stats.power("psychic"), 0.18),
                            g("grave_ink", Cond.ALWAYS, Stats.power("necrotic"), 0.15, Stats.power("blood"), 0.10),
                            g("acid_wash", Cond.ALWAYS, Stats.power("corrosive"), 0.18)},
                    {g("deep_reserves", Cond.ALWAYS, Stats.MAX_MANA, 20),
                            g("clean_cast", Cond.ALWAYS, Stats.COOLDOWN_RECOVERY, 0.05, Stats.MANA_REGEN, 0.15),
                            g("focused_mind", Cond.STILL, Stats.ELEMENT_POWER, 0.20),
                            g("overcharge", Cond.FULL_HEALTH, Stats.ELEMENT_POWER, 0.12)}},
            { // Spirit: mending, boons, the wellspring, and the crew (Kin)
                    {p("overflowing_cup", Proc.OVERHEAL_ABSORB, 4, Stats.HEALING_POWER, 0.05),
                            g("gentle_hands", Cond.ALWAYS, Stats.HEALING_POWER, 0.15),
                            g("mend_and_move", Cond.RECENT_CAST, Stats.HEALING_POWER, 0.10, Stats.MOVE_SPEED, 0.05),
                            g("rally", Cond.LOW_HEALTH, Stats.HEALING_POWER, 0.30)},
                    {g("light_burden", Cond.ALWAYS, Stats.BOON_EFFICIENCY, 0.10),
                            g("quick_answer", Cond.ALWAYS, Stats.REACTIVE_RECOVERY, 0.10),
                            g("generous", Cond.ALWAYS, Stats.BOON_EFFICIENCY, 0.06, Stats.REACTIVE_RECOVERY, 0.06),
                            g("favoured", Cond.FULL_HEALTH, Stats.BOON_EFFICIENCY, 0.10, Stats.ELEMENT_POWER, 0.06)},
                    {g("wellspring", Cond.ALWAYS, Stats.MANA_REGEN, 0.30),
                            p("tide_of_will", Proc.KILL_MANA, 0.15, Stats.MANA_REGEN, 0.05),
                            g("quiet_mind", Cond.OUT_OF_COMBAT, Stats.MANA_REGEN, 0.60),
                            g("brimming", Cond.ALWAYS, Stats.MAX_MANA, 15, Stats.MANA_REGEN, 0.10)},
                    {crew("shared_breath", Cond.ALWAYS, Stats.STAMINA_REGEN, 0.10),
                            crew("warm_presence", Cond.ALWAYS, Stats.HEALTH_REGEN, 0.3),
                            crew("chorus", Cond.ALWAYS, Stats.HEALING_POWER, 0.08, Stats.ELEMENT_POWER, 0.04),
                            crew("lantern_bearer", Cond.ALWAYS, Stats.STATUS_RESIST, 0.06, Stats.MOVE_SPEED, 0.03)}},
            { // Resolve: the crew (Kin), the ward, the night shift (Backrooms), the Blight
                    {crew("shield_brother", Cond.ALWAYS, Stats.ARMOR, 2),
                            g("stand_together", Cond.NEAR_CREW, Stats.TOUGHNESS, 0.12, Stats.RESISTANCE, 0.06),
                            crew("watchful", Cond.ALWAYS, Stats.KNOCKBACK_RES, 0.1, Stats.RESISTANCE, 0.03),
                            g("rearguard", Cond.NEAR_CREW, Stats.STATUS_RESIST, 0.12)},
                    {g("iron_root", Cond.STILL, Stats.KNOCKBACK_RES, 0.5, Stats.STATUS_RESIST, 0.10),
                            g("unbending", Cond.ALWAYS, Stats.STATUS_RESIST, 0.10),
                            g("warded", Cond.ALWAYS, Stats.RESISTANCE, 0.08),
                            g("stoic", Cond.RECENT_HIT_TAKEN, Stats.RESISTANCE, 0.12)},
                    {g("fluorescent", Cond.IN_BACKROOMS, Stats.ELEMENT_POWER, 0.10, Stats.PHYSICAL_POWER, 0.10),
                            g("wallpaper_eyes", Cond.IN_BACKROOMS, Stats.MOVE_SPEED, 0.10, Stats.CRIT_CHANCE, 0.04),
                            g("overtime_pay", Cond.IN_BACKROOMS, Stats.STAMINA_REGEN, 0.30, Stats.MANA_REGEN, 0.30),
                            g("no_exit", Cond.ALONE, Stats.TOUGHNESS, 0.10, Stats.RESISTANCE, 0.06)},
                    {g("chitin_breaker", Cond.IN_BLIGHT, Stats.ARMOR_PEN, 0.12, Stats.PHYSICAL_POWER, 0.08),
                            g("ichor_proof", Cond.IN_BLIGHT, Stats.STATUS_RESIST, 0.15, Stats.resistance("corrosive"), 0.20),
                            g("hivebane", Cond.IN_BLIGHT, Stats.ELEMENT_POWER, 0.12),
                            g("night_watch", Cond.NIGHT, Stats.CRIT_CHANCE, 0.05, Stats.MOVE_SPEED, 0.04)}}};

    // ---- Hands: [sector][2][3] ---------------------------------------------------------------------------------------

    private static final HandChoice[][][] HANDS = {
            {{h("hard_style", Stats.MELEE_DAMAGE, 0.10), h("soft_style", Stats.STAMINA_REGEN, 0.25), h("forgeborn", Stats.ARMOR_PEN, 0.08)},
                    {h("brute", Stats.PHYSICAL_POWER, 0.10), h("enduring", Stats.MAX_STAMINA, 15), h("splitting", Stats.CRIT_DAMAGE, 0.20)}},
            {{h("swift", Stats.MOVE_SPEED, 0.05), h("precise", Stats.CRIT_CHANCE, 0.04), h("deft", Stats.ATTACK_SPEED, 0.06)},
                    {h("ready", Stats.COOLDOWN_RECOVERY, 0.06), h("vicious", Stats.CRIT_DAMAGE, 0.25), h("restless", Stats.ATTACK_SPEED, 0.05, Stats.MOVE_SPEED, 0.02)}},
            {{h("hale", Stats.HEALTH_REGEN, 0.4), h("physic", Stats.HEALING_POWER, 0.12), h("hardy", Stats.STATUS_RESIST, 0.08)},
                    {h("stout", Stats.TOUGHNESS, 0.10), h("plated", Stats.ARMOR, 4), h("planted", Stats.KNOCKBACK_RES, 0.3)}},
            {{h("ardent", Stats.ELEMENT_POWER, 0.10), h("pointed", Stats.CRIT_CHANCE, 0.03), h("capacious", Stats.MAX_MANA, 15)},
                    {h("practised", Stats.ELEMENT_POWER, 0.06, Stats.COOLDOWN_RECOVERY, 0.04), h("flowing", Stats.MANA_REGEN, 0.20), h("insulated", Stats.RESISTANCE, 0.06)}},
            {{h("kindly", Stats.HEALING_POWER, 0.12), h("blessed", Stats.BOON_EFFICIENCY, 0.08), h("answering", Stats.REACTIVE_RECOVERY, 0.08)},
                    {h("brimful", Stats.MANA_REGEN, 0.25), h("deep", Stats.MAX_MANA, 15), h("mending", Stats.HEALTH_REGEN, 0.3)}},
            {{h("steadfast", Stats.TOUGHNESS, 0.08), h("warding", Stats.RESISTANCE, 0.06), h("bastion", Stats.ARMOR, 3)},
                    {h("unshaken", Stats.STATUS_RESIST, 0.10), h("rooted", Stats.KNOCKBACK_RES, 0.3),
                            h("grave_proof", Stats.resistance("corrosive"), 0.20, Stats.resistance("necrotic"), 0.20)}}};

    // ---- Rubrics and Seals: [sector][4] ------------------------------------------------------------------------------

    /** PoE's keystones, our way (rule changes with a cost). */
    public static final String[][] RUBRICS = {
            {"plain_strokes", "unflinching", "borrowed_hours", "turn_aside"},
            {"featherweight", "spent_spark", "close_work", "untouched"},
            {"ward_eater", "blood_debt", "shield_first", "slipping_shots"},
            {"single_tongue", "changing_tides", "long_agony", "slow_fade"},
            {"one_well", "mana_tithe", "heavy_casting", "hoarded_boons"},
            {"mind_ballast", "nerve_fire", "absent_hand", "volatile_kin"}};

    /** PoE's unique items made nodes (rule changes with a cost, at the end of long roads). */
    public static final String[][] SEALS = {
            {"spellblade_pommel", "bare_knuckle", "wild_swing", "hollow_core"},
            {"splinter", "twin_shot", "shock_bloom", "wit_to_speed"},
            {"saturated", "quick_mend", "rot_halo", "reserve_blood"},
            {"one_colour", "spent_will", "starlit_relics", "many_ribbons"},
            {"favoured_relic", "falling_well", "blank_page", "even_keel"},
            {"melded", "grounding_rod", "spreading_rot", "tainted_air"}};

    // ---- Strokes: [sector] a small pool, taken in turn ---------------------------------------------------------------

    private static final Object[][] STROKE_POOLS = {
            {Stats.MELEE_DAMAGE, 0.03, Stats.PHYSICAL_POWER, 0.03, Stats.MAX_STAMINA, 5.0, Stats.ARMOR_PEN, 0.02},
            {Stats.MOVE_SPEED, 0.015, Stats.CRIT_CHANCE, 0.01, Stats.ATTACK_SPEED, 0.025, Stats.COOLDOWN_RECOVERY, 0.015},
            {Stats.TOUGHNESS, 0.025, Stats.HEALTH_REGEN, 0.1, Stats.ARMOR, 1.0, Stats.HEALING_POWER, 0.03},
            {Stats.ELEMENT_POWER, 0.03, Stats.MAX_MANA, 5.0, Stats.COOLDOWN_RECOVERY, 0.015, Stats.CRIT_CHANCE, 0.008},
            {Stats.HEALING_POWER, 0.03, Stats.MANA_REGEN, 0.06, Stats.BOON_EFFICIENCY, 0.02, Stats.REACTIVE_RECOVERY, 0.02},
            {Stats.STATUS_RESIST, 0.025, Stats.RESISTANCE, 0.02, Stats.KNOCKBACK_RES, 0.05, Stats.ARMOR, 1.0}};

    /** The hub's Strokes (round the Gutter): a little of everything. */
    private static final Object[] HUB_POOL = {Stats.ELEMENT_POWER, 0.02, Stats.PHYSICAL_POWER, 0.02, Stats.TOUGHNESS, 0.015, Stats.MOVE_SPEED, 0.01};

    /** Gloss {@code i} (0-3) of cluster {@code c} (0-3) of sector {@code s}. */
    public static Gloss gloss(int s, int c, int i) {
        return GLOSSES[s][c][i];
    }

    /** The Gloss with this id (a Quire's notables too), or null. */
    public static Gloss gloss(String id) {
        for (Gloss[][] sector : GLOSSES) for (Gloss[] cluster : sector) for (Gloss g : cluster) if (g.id().equals(id)) return g;
        return QuireContent.notable(id); // a Quire's notable (a crewmate's crew one, say)
    }

    /** Every Gloss, sector by sector. */
    public static List<Gloss> glosses() {
        List<Gloss> out = new ArrayList<>();
        for (Gloss[][] sector : GLOSSES) for (Gloss[] cluster : sector) Collections.addAll(out, cluster);
        return out;
    }

    /** Hand {@code h} (0-1) of sector {@code s}: its three choices. */
    public static List<HandChoice> hand(int s, int h) {
        return List.of(HANDS[s][h]);
    }

    /** The stats of the {@code n}th Stroke drawn in sector {@code s} (-1: the hub). */
    public static Map<String, Double> stroke(int s, int n) {
        Object[] pool = s < 0 ? HUB_POOL : STROKE_POOLS[s];
        int pairs = pool.length / 2;
        int k = Math.floorMod(n, pairs) * 2;
        return Map.of((String) pool[k], ((Number) pool[k + 1]).doubleValue());
    }

    private static Gloss g(String id, Cond when, Object... stats) {
        return new Gloss(id, when, stats(stats), Proc.NONE, 0, false);
    }

    private static Gloss p(String id, Proc proc, double value, Object... stats) {
        return new Gloss(id, Cond.ALWAYS, stats(stats), proc, value, false);
    }

    private static Gloss crew(String id, Cond when, Object... stats) {
        return new Gloss(id, when, stats(stats), Proc.NONE, 0, true);
    }

    private static HandChoice h(String id, Object... stats) {
        return new HandChoice(id, stats(stats));
    }

    private static Map<String, Double> stats(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return Collections.unmodifiableMap(m);
    }
}
