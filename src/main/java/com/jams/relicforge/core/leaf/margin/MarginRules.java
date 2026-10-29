package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.stats.Stats;

import java.util.Map;
import java.util.Set;

/**
 * The Rubrics' and Seals' numbers (New Leaf depth pass, step 4), pure: what they do to a relic's cast profile and to
 * the Margin's stats. The server side that hooks them into hits, kills and casts is {@code leaf.margin.MarginKeys}.
 */
public final class MarginRules {
    private MarginRules() {}

    // Might.
    /** Plain Strokes: the share of armour melee blows ignore. */
    public static final double PLAIN_PEN = 0.40;
    /** Borrowed Hours: a hit under this share of max health is spread over {@link #BORROW_TICKS}. */
    public static final double BORROW_UNDER = 1 / 3.0;
    public static final int BORROW_TICKS = 80;
    /** Turn Aside: armour per whole 1% of move speed. */
    public static final double TURN_ARMOUR = 1;
    /** Spellblade Pommel: hand casts cost this much more; the pommel's cast waits this long between. */
    public static final double SPELLBLADE_COST = 1.5;
    public static final int SPELLBLADE_EVERY = 10;
    /** Bare Knuckle: extra crit damage unarmed, and what anything held hits for. */
    public static final double KNUCKLE_CRIT = 2.0, KNUCKLE_HELD = 0.5;
    /** Wild Swing: a hit rolls between these. */
    public static final double WILD_LOW = 0.5, WILD_HIGH = 1.8;
    /** Hollow Core: toughness. */
    public static final double HOLLOW_TOUGHNESS = 0.40;

    // Finesse.
    /** Featherweight: the share of melee blows that glance off. */
    public static final double FEATHER_GLANCE = 0.25;
    /** Spent Spark: element power after a crit, and how long it lasts. */
    public static final double SPARK_POWER = 0.40;
    public static final int SPARK_TICKS = 160;
    /** Close Work: the near and far reach of its slope. */
    public static final double CLOSE_NEAR = 4, CLOSE_FAR = 24, CLOSE_SWING = 0.30;
    /** Untouched: how long unhit counts, and the two sides of it. */
    public static final int UNTOUCHED_AFTER = 80;
    public static final double UNTOUCHED_LESS = 0.8, UNTOUCHED_MORE = 1.2;
    /** Splinter and Twin Shot. */
    public static final int SPLINTER_SHOTS = 3, TWIN_EXTRA = 2;
    public static final double SPLINTER_SHARE = 0.4, TWIN_SHARE = 0.6;
    /** Shock Bloom: how far a burst reaches, how many it jumps to, and what it deals (of the dead foe's max health, capped). */
    public static final double BLOOM_REACH = 5, BLOOM_SHARE = 0.3, BLOOM_CAP = 12, BLOOM_WEAKER = 0.8;
    public static final int BLOOM_TARGETS = 3;

    // Vitality.
    /** Ward Eater: the most absorption (half-hearts) its hits' healing can pile up. */
    public static final double WARD_CAP = 20;
    /** Blood Debt: hits' healing multiplied. */
    public static final double BLOOD_DEBT_HEAL = 2;
    /** Shield First: what's left of element resistance. */
    public static final double SHIELD_RESIST = 0.5;
    /** Slipping Shots: projectiles that miss; melee hits taken. */
    public static final double SLIP_MISS = 1 / 3.0, SLIP_MELEE = 1.3;
    /** Quick Mend: a crit heals this share of what it dealt; all other healing is multiplied by the other. */
    public static final double QUICK_MEND = 0.10, QUICK_OTHER = 0.5;
    /** Rot Halo: reach, damage a second (base + per Vitality point), and what the wearer loses a second in a fight. */
    public static final double ROT_REACH = 4, ROT_BASE = 1, ROT_PER_VITALITY = 0.1, ROT_SELF = 0.01;
    /** Reserve Blood: health paid per point of Mana a toggle or channel would have cost; toughness while any is up. */
    public static final double RESERVE_HEALTH_PER_MANA = 0.1, RESERVE_TOUGHNESS = -0.20;
    /** Saturated: how toxic brews are. */
    public static final double SATURATED_TOXIC = 2;
    /** Mana Tithe: Mana per point of health it would have regenerated. */
    public static final double TITHE_MANA = 2;

    // Intellect (and the afflictions of Resolve).
    /** Single Tongue: relics cast in any other element cost this much more. */
    public static final double TONGUE_COST = 1.2;
    /** Changing Tides: a foe struck by one element is weaker to every other (and harder to hurt with the same). */
    public static final double TIDES_OTHER = 1.25, TIDES_SAME = 0.75;
    public static final int TIDES_TICKS = 80;
    /** One Colour: void hits this much harder. */
    public static final double ONE_COLOUR = 1.15;
    /** Spent Will: relic power per point of Mana spent in the last {@link #WILL_TICKS}, capped; casts cost more. */
    public static final double WILL_PER_MANA = 0.01, WILL_CAP = 0.60, WILL_COST = 1.25;
    public static final int WILL_TICKS = 80;
    /** Starlit Relics: levels on every relic, cooldowns longer. */
    public static final int STARLIT_LEVELS = 2;
    public static final double STARLIT_COOLDOWN = 1.25;
    /** Favoured Relic: the first seated relic's levels, and every other's. */
    public static final int FAVOURED_LEVELS = 4, UNFAVOURED_LEVELS = -1;
    /** Many Ribbons: power per different element in the last {@link #RIBBON_TICKS}, capped; a repeat costs more. */
    public static final double RIBBON_STEP = 0.06, RIBBON_CAP = 0.36, RIBBON_REPEAT = 1.3;
    public static final int RIBBON_TICKS = 200;
    /** Shock Bloom's cost: lightning hits weaker. */
    public static final double BLOOM_LIGHTNING = 0.8;
    /** Long Agony: afflictions last longer, tick softer. Slow Fade: they last (almost) for ever, one fewer stack. */
    public static final double AGONY_LONGER = 2, AGONY_SOFTER = 0.7;
    public static final int FADE_TICKS = 20 * 60 * 10;
    /** Spreading Rot: afflictions jump to this many foes this near when their carrier dies; they last half as long. */
    public static final int ROT_JUMPS = 2;
    public static final double ROT_JUMP_REACH = 8, ROT_SHORTER = 0.5;
    /** Tainted Air: afflictions settle on foes this near every {@link #TAINT_EVERY} ticks, dealing less. */
    public static final double TAINT_REACH = 5, TAINT_SOFTER = 0.6;
    public static final int TAINT_EVERY = 40;

    /** Many Ribbons: relic power from {@code different} elements cast lately. */
    public static double ribbons(int different) {
        return 1 + Math.min(RIBBON_CAP, RIBBON_STEP * Math.max(0, different));
    }

    /** Spent Will: relic power from {@code mana} spent lately. */
    public static double will(double mana) {
        return 1 + Math.min(WILL_CAP, WILL_PER_MANA * Math.max(0, mana));
    }

    /** Changing Tides: a hit of {@code element} on a foe last struck by {@code marked} (null: none or gone). */
    public static double tides(String element, String marked) {
        if (marked == null || element == null || element.isEmpty()) return 1;
        return marked.equals(element) ? TIDES_SAME : TIDES_OTHER;
    }

    /** An affliction's stacks: how long they last and how many a foe can hold, as the caster's keystones have it. */
    public static int[] stacks(int duration, int max, Set<String> keys) {
        double d = duration;
        if (keys.contains("long_agony")) d *= AGONY_LONGER;
        if (keys.contains("spreading_rot")) d *= ROT_SHORTER;
        if (keys.contains("slow_fade")) {
            d = Math.max(d, FADE_TICKS);
            max = Math.max(1, max - 1);
        }
        return new int[] {(int) Math.round(d), max};
    }

    /** What an affliction's tick deals, as its caster's keystones have it. */
    public static double afflictionTick(Set<String> keys) {
        double f = 1;
        if (keys.contains("long_agony")) f *= AGONY_SOFTER;
        if (keys.contains("tainted_air")) f *= TAINT_SOFTER;
        return f;
    }

    /** A relic's cast level change under the keystones ({@code favoured}: it is the first seated relic). */
    public static int levels(Set<String> keys, boolean favoured) {
        int l = 0;
        if (keys.contains("starlit_relics")) l += STARLIT_LEVELS;
        if (keys.contains("favoured_relic")) l += favoured ? FAVOURED_LEVELS : UNFAVOURED_LEVELS;
        return l;
    }

    // Spirit.
    /** Hoarded Boons: boon efficiency; reactive recovery. */
    public static final double HOARD_BOONS = 0.50, HOARD_REACTIVE = -0.30;
    /** Falling Well: how long the well falls after a Mana cast, and how fast (a share of max Mana a second). */
    public static final int WELL_TICKS = 60;
    public static final double WELL_DRAIN = 0.10;
    // Resolve.
    /** Mind Ballast: the share of damage taken off Mana first (1 Mana a point); Mana regeneration lost. */
    public static final double BALLAST_SHARE = 0.30, BALLAST_REGEN = -0.20;
    /** Nerve Fire: below this share of health, relic hits are stronger; healing received is less. */
    public static final double NERVE_UNDER = 0.5, NERVE_POWER = 1.3, NERVE_HEAL = 0.85;
    /** Absent Hand: one more sentinel and summon; direct damage multiplied. */
    public static final int ABSENT_MORE = 1;
    public static final double ABSENT_DIRECT = 0.6;
    /** Volatile Kin: summons last shorter; their burst's reach and damage (flat + share of the summon's max health). */
    public static final double KIN_LIFE = 0.7, KIN_REACH = 3, KIN_FLAT = 4, KIN_SHARE = 0.2;
    /** Melded: general resistance lost. */
    public static final double MELDED_RESIST = -0.10;
    /** Grounding Rod: reach, relic power per point of armour (capped). */
    public static final double ROD_REACH = 6, ROD_PER_ARMOUR = 0.01, ROD_CAP = 0.30;

    /** One Well: Mana and Stamina as one pool. Returns {mana, stamina} after a tick of the slower regeneration. */
    public static double[] oneWell(double mana, double manaMax, double manaRegen, double stamina, double staminaMax, double staminaRegen) {
        double total = Math.max(1e-6, manaMax + staminaMax);
        double frac = Math.max(0, Math.min(1, (mana + stamina) / total));
        double rate = Math.min(manaMax <= 0 ? 0 : manaRegen / manaMax, staminaMax <= 0 ? 0 : staminaRegen / staminaMax);
        frac = Math.min(1, frac + Math.max(0, rate) / 20.0);
        return new double[] {frac * manaMax, frac * staminaMax};
    }

    /** Even Keel: every attribute counts as the average of the six (changed in place). */
    public static void evenKeel(Map<com.jams.relicforge.core.stats.Attribute, Double> a) {
        double sum = 0;
        for (com.jams.relicforge.core.stats.Attribute x : com.jams.relicforge.core.stats.Attribute.values()) sum += a.getOrDefault(x, 0.0);
        double avg = sum / com.jams.relicforge.core.stats.Attribute.values().length;
        for (com.jams.relicforge.core.stats.Attribute x : com.jams.relicforge.core.stats.Attribute.values()) a.put(x, avg);
    }

    /** Mind Ballast: of {@code amount} damage, how much {@code mana} soaks up. */
    public static double ballast(double amount, double mana) {
        return Math.max(0, Math.min(mana, amount * BALLAST_SHARE));
    }

    /** Grounding Rod: a relic hit's factor from {@code armour}. */
    public static double rod(double armour) {
        return 1 + Math.min(ROD_CAP, ROD_PER_ARMOUR * Math.max(0, armour));
    }

    /** Melded: each element resistance raised to the highest of them (changes {@code margin}; {@code own} are the reader's own). */
    public static void melded(Map<String, Double> margin, Map<String, Double> own) {
        double best = 0;
        for (double v : own.values()) best = Math.max(best, v);
        for (Map.Entry<String, Double> e : own.entrySet()) if (best > e.getValue()) margin.merge(e.getKey(), best - e.getValue(), Double::sum);
        margin.merge(Stats.RESISTANCE, MELDED_RESIST, Double::sum);
    }

    /**
     * Heavy Casting: Might's melee damage raises element power as much, and Intellect raises none ({@code fed} the stats
     * fed from attributes, changed in place; {@code fedWithoutIntellect} the same with Intellect at nothing).
     */
    public static void heavyCasting(Map<String, Double> fed, Map<String, Double> fedWithoutIntellect) {
        fed.put(Stats.ELEMENT_POWER, fedWithoutIntellect.getOrDefault(Stats.ELEMENT_POWER, 0.0) + fed.getOrDefault(Stats.MELEE_DAMAGE, 0.0));
    }

    /** Shield First: element damage after resistance, with the resistance halved. */
    public static double shieldFirst(double raw, double afterResistance) {
        return raw - (raw - afterResistance) * SHIELD_RESIST;
    }

    /** Rot Halo: its damage a second at {@code vitality}. */
    public static double rot(double vitality) {
        return ROT_BASE + ROT_PER_VITALITY * Math.max(0, vitality);
    }

    /** Close Work: a relic hit's factor at {@code distance} blocks from its caster. */
    public static double close(double distance) {
        double t = Math.max(0, Math.min(1, (distance - CLOSE_NEAR) / (CLOSE_FAR - CLOSE_NEAR)));
        return 1 + CLOSE_SWING - 2 * CLOSE_SWING * t;
    }

    /** Untouched: damage taken, {@code sinceHit} ticks after the last hit. */
    public static double untouched(long sinceHit) {
        return sinceHit > UNTOUCHED_AFTER ? UNTOUCHED_LESS : UNTOUCHED_MORE;
    }

    /** Splinter and Twin Shot: a volley's shots and each one's share. */
    public static int shots(int shots, Set<String> keys) {
        if (keys.contains("splinter")) shots *= SPLINTER_SHOTS;
        if (keys.contains("twin_shot")) shots += TWIN_EXTRA;
        return shots;
    }

    public static double share(double share, Set<String> keys) {
        if (keys.contains("splinter")) share *= SPLINTER_SHARE;
        if (keys.contains("twin_shot")) share *= TWIN_SHARE;
        return share;
    }

    /** Wit to Speed: the attributes as the stats are fed from them (changed in place). */
    public static void attributes(Map<com.jams.relicforge.core.stats.Attribute, Double> a, Set<String> keys) {
        if (keys.contains("even_keel")) evenKeel(a);
        if (keys.contains("wit_to_speed")) {
            a.merge(com.jams.relicforge.core.stats.Attribute.FINESSE, a.getOrDefault(com.jams.relicforge.core.stats.Attribute.INTELLECT, 0.0), Double::sum);
            a.put(com.jams.relicforge.core.stats.Attribute.MIGHT, 0.0);
        }
    }

    /** A relic's profile as the lit Rubrics and Seals bend it. Null stays null. */
    public static CastProfile cast(CastProfile p, Set<String> keys) {
        return cast(p, keys, false, false);
    }

    /**
     * As above; {@code repeat}: the relic's element is the one cast last (Many Ribbons); {@code offTongue}: it isn't the
     * reader's most-cast element (Single Tongue).
     */
    public static CastProfile cast(CastProfile p, Set<String> keys, boolean repeat, boolean offTongue) {
        return cast(p, keys, repeat, offTongue, false);
    }

    /** As above; {@code falling}: Falling Well's Mana is draining (Mana casts cost nothing). */
    public static CastProfile cast(CastProfile p, Set<String> keys, boolean repeat, boolean offTongue, boolean falling) {
        if (p == null || keys.isEmpty()) return p;
        double cost = 1, cooldown = 1;
        if (falling && keys.contains("falling_well") && p.resource() == com.jams.relicforge.core.cast.ResourceKind.MANA) cost = 0;
        if (keys.contains("spellblade_pommel")) cost *= SPELLBLADE_COST;
        if (keys.contains("spent_will")) cost *= WILL_COST;
        if (repeat && keys.contains("many_ribbons")) cost *= RIBBON_REPEAT;
        if (offTongue && keys.contains("single_tongue")) cost *= TONGUE_COST;
        if (keys.contains("starlit_relics")) cooldown *= STARLIT_COOLDOWN;
        if (cost == 1 && cooldown == 1) return p;
        return new CastProfile(p.mode(), p.resource(), p.cost() * cost, p.costPerSecond() * cost, (int) Math.round(p.cooldownTicks() * cooldown),
                p.damage(), p.range(), p.radius(), p.extraTargets(), p.enemiesOnly(), p.lifestealFraction(), p.angle(), p.hop());
    }

    /**
     * The Margin's stats as the lit Rubrics and Seals change them ({@code margin} is changed in place). {@code moveElse}
     * is the move speed the reader has from everything but the Margin's own Turn Aside swap.
     */
    public static void stats(Map<String, Double> margin, Set<String> keys, double moveElse) {
        stats(margin, keys, moveElse, false);
    }

    /** As above; {@code sustaining}: a toggle or channel is up (Reserve Blood). */
    public static void stats(Map<String, Double> margin, Set<String> keys, double moveElse, boolean sustaining) {
        if (sustaining && keys.contains("reserve_blood")) margin.merge(Stats.TOUGHNESS, RESERVE_TOUGHNESS, Double::sum);
        if (keys.contains("hoarded_boons")) {
            margin.merge(Stats.BOON_EFFICIENCY, HOARD_BOONS, Double::sum);
            margin.merge(Stats.REACTIVE_RECOVERY, HOARD_REACTIVE, Double::sum);
        }
        if (keys.contains("mind_ballast")) margin.merge(Stats.MANA_REGEN, BALLAST_REGEN, Double::sum);
        if (keys.contains("hollow_core")) margin.merge(Stats.TOUGHNESS, HOLLOW_TOUGHNESS, Double::sum);
        if (keys.contains("turn_aside") && moveElse > 0) {
            // Every 1% of move speed is a point of armour instead.
            margin.merge(Stats.ARMOR, Math.floor(moveElse * 100) * TURN_ARMOUR, Double::sum);
            margin.merge(Stats.MOVE_SPEED, -moveElse, Double::sum);
        }
    }

    /** Plain Strokes: what a melee blow is worth against {@code armour} when 40% of it is ignored. */
    public static double plainStrokes(double armour) {
        return 1 + Math.min(0.8, 0.04 * armour) * PLAIN_PEN;
    }

    /** Wild Swing: a roll in [0, 1) made a damage factor. */
    public static double wild(double roll) {
        return WILD_LOW + (WILD_HIGH - WILD_LOW) * roll;
    }

    /** Borrowed Hours: whether a hit of {@code amount} is spread out. */
    public static boolean borrows(double amount, double maxHealth) {
        return amount > 0 && amount < maxHealth * BORROW_UNDER;
    }
}
