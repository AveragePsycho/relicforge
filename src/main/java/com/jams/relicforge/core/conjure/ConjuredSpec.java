package com.jams.relicforge.core.conjure;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Set;

/**
 * What casting a conjured relic hands you, as numbers. Pure function of genome + pool, shared by
 * the item runtime and the plain-language explanation so they can't disagree.
 *
 * @param kind           wielded weapon, throwable, trap device or placeable structure
 * @param form           the built-in form it looks and works like (greataxe, glyph...): its own id, or for a form
 *                       written as data (rf242, FormSpec) the one it's made like
 * @param lifetimeTicks  how long the conjured item lasts before it dissolves
 * @param charges        throws, traps or structures per cast (1 for weapons: they never run out of hits)
 * @param weaponDamage   melee attack damage on top of the fist (vanilla half-hearts)
 * @param attackSpeed    attacks per second
 * @param reachBonus     extra melee reach in blocks
 * @param hitIntensity   share of a full relic hit each melee hit, throw, trap or rise delivers
 * @param deviceTicks    how long a placed trap waits or a structure stands (0 for weapons and throwables)
 * @param shared         allies may pick up and use it (shared_conjuring); otherwise only the caster can
 * @param trick          what a weapon's hits do beside landing the relic (FormSpec.TRICKS; "none" for anything else)
 */
public record ConjuredSpec(Kind kind, String form, int lifetimeTicks, int charges, double weaponDamage,
                           double attackSpeed, double reachBonus, double hitIntensity, int deviceTicks, boolean shared,
                           String trick) {

    public enum Kind { WIELDED, THROWABLE, TRAP, PLACEABLE }

    // --- form behaviour numbers ----------------------------------------------------------------
    /** Blade: every third hit in a row sweeps everything around the target. */
    public static final int FLURRY_EVERY = 3;
    public static final double FLURRY_RADIUS = 2.5, FLURRY_SHARE = 0.5;
    /** Greataxe: each hit also cleaves others in front of you. */
    public static final double CLEAVE_RADIUS = 3.0, CLEAVE_SHARE = 0.5;
    /** Hammer: each hit sends a shockwave through the ground around the target. */
    public static final double SHOCKWAVE_RADIUS = 3.0, SHOCKWAVE_SHARE = 0.5;
    /** Gauntlet: every fourth hit in a row is a finisher. */
    public static final int COMBO_HITS = 4;
    public static final double COMBO_MULTIPLIER = 2.5;
    /** Hits count as "in a row" while they land within this many ticks of each other. */
    public static final int STREAK_WINDOW = 50;
    /** Bow: draw time for a full shot, and the share a full shot delivers. */
    public static final int BOW_DRAW_TICKS = 20;
    public static final double BOW_SHARE = 0.8;
    /** Chakram: thrown out and back, hitting each creature once each way. */
    public static final double CHAKRAM_RANGE = 14, CHAKRAM_SHARE = 0.6;
    public static final int CHAKRAM_COOLDOWN = 30;
    /** Shield: a blocked attack bashes the attacker with this share (riposte makes it a full hit). */
    public static final double BASH_SHARE = 0.4;
    /** Throwables: hold this long for a full-strength throw. */
    public static final int THROW_CHARGE_TICKS = 15;
    public static final double THROW_SHARE = 0.6;
    /** Grenades burst wider than flasks and leave no puddle. */
    public static final double GRENADE_RADIUS = 4.0, FLASK_RADIUS = 3.0;
    /** Traps. */
    public static final double MINE_RADIUS = 1.5, MINE_SHARE = 1.3, TRAP_SHARE = 0.8;
    public static final int SNARE_ROOT_TICKS = 60;
    public static final int TOTEM_INTERVAL = 40;
    public static final double TOTEM_RADIUS = 4.0, TOTEM_SHARE = 0.35;
    /** Structures: what they hit as they rise. */
    public static final double RISE_SHARE = 0.5;
    public static final int BRIDGE_LENGTH = 7, DOME_RADIUS = 3, PILLAR_HEIGHT = 3;

    // --- the rf84 forms ------------------------------------------------------------------------
    /** Dagger: a hit from behind (the target facing away from you) is a backstab. */
    public static final double BACKSTAB_MULTIPLIER = 2.0;
    /** How far behind counts: the dot of the target's facing and the line from you to it. */
    public static final double BACKSTAB_DOT = 0.35;
    /** Greatsword: a full-strength swing tears a rift along the ground ahead of you. */
    public static final double RIFT_LENGTH = 5, RIFT_WIDTH = 1.2, RIFT_SHARE = 0.6;
    /** Katana: sheathed this long without a hit, the next one is a draw cut that cuts through to whoever is behind. */
    public static final int SHEATHE_TICKS = 60;
    public static final double DRAW_MULTIPLIER = 2.0, DRAW_THROUGH = 3.0;
    /** Rapier: every third hit in a row on the same creature is a riposte thrust. */
    public static final int THRUST_EVERY = 3;
    public static final double THRUST_MULTIPLIER = 2.2;
    /** Scythe: each swing reaps everything in an arc around you and drags it a step closer; kills heal you. */
    public static final double REAP_RADIUS = 3.5, REAP_SHARE = 0.4, REAP_PULL = 0.35;
    public static final float REAP_HEAL = 2;
    /** Mace: a full-strength hit stuns (Vitality resists it). */
    public static final int CRUSH_STUN_TICKS = 20;
    /** Halberd: hits on a creature coming at you are braced: harder, and thrown back. */
    public static final double BRACE_SPEED = 0.08, BRACE_MULTIPLIER = 1.8;
    /** Staff: right-click looses the relic's bolt. */
    public static final double FOCUS_SHARE = 0.6;
    public static final int FOCUS_COOLDOWN = 25;
    /** Claws: right-click pounces on the creature you look at. */
    public static final double POUNCE_RANGE = 7, POUNCE_SHARE = 1.0;
    public static final int POUNCE_COOLDOWN = 40;
    /** "Full strength" for the forms whose trick needs a charged swing. */
    public static final float FULL_SWING = 0.9f;

    // --- rf252: the tricks of the forms written as data ------------------------------------------
    /** Kusarigama: a full swing hooks the creature and hauls it to {@code HOOK_STOP} blocks in front of you, slowed. */
    public static final double HOOK_STOP = 1.6;
    public static final int HOOK_SLOW_TICKS = 30, HOOK_COOLDOWN = 40;
    /** Sai: every {@code PIN_EVERY}th hit in a row on one creature pins it in place and lands harder. */
    public static final int PIN_EVERY = 3, PIN_TICKS = 25;
    public static final double PIN_MULTIPLIER = 1.6;
    /** Caltrops: what steps in is slowed (Slowness II) and can't sprint. */
    public static final int HOBBLE_TICKS = 100;
    /** Bear trap: the nearest creature is held fast. */
    public static final int JAWS_TICKS = 80;
    /** Nether/End step 7, gather (the strand knot): how hard what's in its burst is pulled to where it landed. */
    public static final double GATHER_PULL = 0.9;

    // --- form motif numbers -------------------------------------------------------------------
    public static final double MOMENTUM_STEP = 0.15, MOMENTUM_MAX = 0.6;
    public static final double RICOCHET_HOP = 6, RICOCHET_SHARE = 0.6;
    public static final int VOLLEY_ARROWS = 3;
    public static final int AFTERSHOCK_DELAY = 20;
    public static final double AFTERSHOCK_RADIUS = 3.0, AFTERSHOCK_SHARE = 0.5;
    public static final int TETHER_TICKS = 60;
    public static final int RESONANCE_INTERVAL = 40;
    public static final double RESONANCE_RADIUS = 3.0, RESONANCE_SHARE = 0.25;
    public static final double LAST_RITES_RADIUS = 3.0, LAST_RITES_SHARE = 1.0;
    public static final double TRIPWIRE_RADIUS = 12;

    /** Null when the relic isn't conjured or has no known form. */
    public static ConjuredSpec of(RelicGenome g, AxisPool pool) {
        if (!g.hasForm()) return null;
        Set<String> deliveryTags = pool.get(AxisType.DELIVERY, g.delivery()).map(e -> e.provides()).orElse(Set.of());
        if (!deliveryTags.contains("conjured")) return null;
        Kind kind = kindOf(deliveryTags);
        if (kind == null) return null;

        int tier = g.rarity().ordinal();
        boolean rarePlus = g.rarity().atLeast(Rarity.RARE);
        double dur = DeliveryRules.durationScale(g);
        boolean honed = g.activeModifiers().contains("honed");
        boolean stockpiled = g.activeModifiers().contains("stockpiled");
        boolean shared = g.activeModifiers().contains("shared_conjuring");
        // rf242: a form written as data looks and works like a built-in one, then sets its own numbers and trick.
        String f = FormSpec.look(pool, g.form());
        FormSpec set = FormSpec.of(pool, g.form());
        // rf252: a trap written as data may have a trick of its own too (FormSpec.TRAP_TRICKS).
        // Nether/End step 7: and a thrown one (FormSpec.THROWN_TRICKS).
        String trick = kind == Kind.WIELDED || kind == Kind.TRAP || kind == Kind.THROWABLE ? FormSpec.trick(pool, g.form()) : "none";

        ConjuredSpec base = switch (kind) {
            case WIELDED -> {
                double speed = attackSpeed(f);
                double damage = baseDamage(f) + tier + (honed ? 3 : 0);
                int life = (int) Math.round((400 + 50 * tier) * dur * (honed ? 0.75 : 1.0));
                double share = switch (f) {
                    case "bow" -> BOW_SHARE;
                    case "chakram" -> CHAKRAM_SHARE;
                    default -> Math.min(0.9, 0.4 * 1.6 / speed);   // slower weapons deliver more per hit
                };
                yield new ConjuredSpec(kind, f, life, 1, damage, speed, reach(f), share, 0, shared, trick);
            }
            case THROWABLE -> new ConjuredSpec(kind, f, (int) Math.round(600 * dur),
                    3 + (rarePlus ? 1 : 0) + (stockpiled ? 2 : 0), 0, 0, 0, THROW_SHARE, 0, shared, trick);
            case TRAP -> new ConjuredSpec(kind, f, (int) Math.round(900 * dur),
                    2 + (rarePlus ? 1 : 0) + (stockpiled ? 2 : 0), 0, 0, 0,
                    f.equals("mine") ? MINE_SHARE : f.equals("totem") ? TOTEM_SHARE : TRAP_SHARE,
                    (int) Math.round((f.equals("totem") ? 200 : DeliveryRules.TRAP_TICKS) * dur), shared, trick);
            case PLACEABLE -> new ConjuredSpec(kind, f, (int) Math.round(900 * dur),
                    2 + (rarePlus ? 1 : 0) + (stockpiled ? 2 : 0), 0, 0, 0, RISE_SHARE,
                    (int) Math.round(DeliveryRules.TERRAIN_TICKS * 2 * dur), shared, trick);
        };
        return set.isEmpty() ? base : base.with(set, tier, dur, honed, stockpiled);
    }

    /**
     * This spec with a form's own numbers (rf242, FormSpec): set ones replace its look's, before the modifiers that change
     * them (honed's extra damage and shorter life, stockpiled's extra charges, a duration's stretch).
     */
    private ConjuredSpec with(FormSpec set, int tier, double dur, boolean honed, boolean stockpiled) {
        double damage = set.has("damage") ? set.num("damage", tier, 0) + tier + (honed ? 3 : 0) : weaponDamage;
        int life = set.has("lifetime") ? (int) Math.round(20 * set.num("lifetime", tier, 20) * dur * (honed && kind == Kind.WIELDED ? 0.75 : 1.0))
                : lifetimeTicks;
        int n = set.has("charges") ? (int) Math.round(set.num("charges", tier, 1)) + (stockpiled ? 2 : 0) : charges;
        double speed = set.num("speed", tier, attackSpeed);
        // A weapon set to swing at another speed lands its share the way the built-in ones do: slower, more per hit.
        double share = set.has("share") ? set.num("share", tier, hitIntensity)
                : kind == Kind.WIELDED && set.has("speed") && !FormSpec.NO_TRICK.contains(form) ? Math.min(0.9, 0.4 * 1.6 / speed) : hitIntensity;
        return new ConjuredSpec(kind, form, life, n, damage, speed, set.num("reach", tier, reachBonus), share, deviceTicks, shared, trick);
    }

    public static Kind kindOf(Set<String> deliveryTags) {
        if (deliveryTags.contains("wielded")) return Kind.WIELDED;
        if (deliveryTags.contains("throwable")) return Kind.THROWABLE;
        if (deliveryTags.contains("placed")) return Kind.TRAP;
        if (deliveryTags.contains("placeable")) return Kind.PLACEABLE;
        return null;
    }

    /** Attack damage before rarity: heavy weapons hit hard, the bow barely at all in melee. */
    public static double baseDamage(String form) {
        return switch (form) {
            case "greataxe" -> 9;
            case "hammer", "greatsword" -> 8;
            case "halberd" -> 7.5;
            case "scythe", "mace" -> 7;
            case "spear" -> 6;
            case "blade", "katana" -> 5;
            case "chakram", "rapier", "staff" -> 4;
            case "shield", "gauntlet", "dagger", "claws" -> 3;
            default -> 1;
        };
    }

    public static double attackSpeed(String form) {
        return switch (form) {
            case "greataxe" -> 0.8;
            case "greatsword" -> 0.85;
            case "hammer", "halberd" -> 0.9;
            case "scythe" -> 1.0;
            case "mace", "spear" -> 1.1;
            case "shield" -> 1.2;
            case "chakram", "staff" -> 1.4;
            case "katana" -> 1.5;
            case "blade" -> 1.6;
            case "rapier" -> 1.9;
            case "gauntlet" -> 2.0;
            case "dagger", "claws" -> 2.2;
            default -> 1.0;
        };
    }

    public static double reach(String form) {
        return switch (form) {
            case "spear" -> 1.5;
            case "halberd" -> 1.25;
            case "scythe" -> 1.0;
            case "greataxe", "greatsword", "rapier", "staff" -> 0.5;
            case "katana" -> 0.25;
            default -> 0;
        };
    }

    /** Most placed traps share at once (the oldest fizzles), so stockpiled charges all fit. */
    public int maxDevices() {
        return Math.max(DeliveryRules.MAX_TRAPS, charges);
    }
}
