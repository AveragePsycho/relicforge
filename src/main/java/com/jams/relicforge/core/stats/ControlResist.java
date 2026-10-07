package com.jams.relicforge.core.stats;

import java.util.EnumMap;
import java.util.Map;

/**
 * Stat-based resistance to crowd control (rf81). Each kind of control is resisted by one core
 * attribute: Resolve shrugs off fear, Might tears free of roots, Intellect sees through confusion,
 * Vitality stays on its feet through a stun. The general status resistance (Resolve, gear) still
 * shortens every harmful effect on top of this.
 *
 * <p>Every point helps twice: a chance to shrug the control off entirely when it first lands
 * (easing toward {@link #MAX_SHRUG}), and, when it does land, a shorter hold (easing toward
 * {@link #MAX_CUT} off). A creature that shrugs a control off is spared that control for as long as
 * it would have lasted ({@link #graceTicks}), so a zone re-applying it every few ticks can't simply
 * reroll until it sticks.
 *
 * <p>Other systems plug in through the Minecraft-side {@code effect.ControlResistance.register}
 * (an effect and the {@link Control} it counts as); see HANDOFF "rf81".
 */
public final class ControlResist {
    private ControlResist() {}

    /** The kinds of control, and the attribute that resists each. */
    public enum Control {
        FEAR(Attribute.RESOLVE),
        ROOT(Attribute.MIGHT),
        CONFUSION(Attribute.INTELLECT),
        STUN(Attribute.VITALITY);

        public final Attribute attribute;

        Control(Attribute attribute) {
            this.attribute = attribute;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** The highest chance of shrugging a control off entirely. */
    public static final double MAX_SHRUG = 0.6;
    /** The most a control's hold is cut by (it never drops below 1 - MAX_CUT of its length). */
    public static final double MAX_CUT = 0.5;
    /** Points at which the shrug chance reaches about 63% of its maximum. */
    public static final double SHRUG_SCALE = 45;
    /** Points at which the cut reaches about 63% of its maximum. */
    public static final double CUT_SCALE = 60;
    /** The longest grace after a shrug, in ticks. */
    public static final int MAX_GRACE = 100;

    /** Chance (0..MAX_SHRUG) to shrug off a fresh control, for this many points in its attribute. */
    public static double shrugChance(double points) {
        if (points <= 0) return 0;
        return MAX_SHRUG * (1 - Math.exp(-points / SHRUG_SCALE));
    }

    /** What a landed control's duration is multiplied by (1 down to 1 - MAX_CUT). */
    public static double durationFactor(double points) {
        if (points <= 0) return 1;
        return 1 - MAX_CUT * (1 - Math.exp(-points / CUT_SCALE));
    }

    /** A landed control's duration after the cut (at least 1 tick). */
    public static int ticks(double points, int ticks) {
        return (int) Math.max(1, Math.round(ticks * durationFactor(points)));
    }

    /** How long a creature that shrugged a control off is spared it. */
    public static int graceTicks(int wouldHaveLasted) {
        return Math.max(10, Math.min(MAX_GRACE, wouldHaveLasted));
    }

    /** Whether a fresh control is shrugged off, given a uniform roll in [0, 1). */
    public static boolean shrugs(double points, double roll) {
        return roll < shrugChance(points);
    }

    /**
     * A Facsimile's attribute points, read off its body: it has no level or gear, so its numbers
     * stand in. Strong arms and a heavy frame give Might, a deep health pool Vitality, a big
     * armoured body Resolve, and the rarest relic it carries Intellect. A Mutant counts half again.
     *
     * @param relicRarity ordinal of the rarest relic it carries (0 common .. 5 mythic), -1 for none
     */
    public static Map<Attribute, Double> facsimile(double health, double attack, double armor, double knockbackResistance,
                                                   double height, int relicRarity, boolean mutant) {
        Map<Attribute, Double> out = new EnumMap<>(Attribute.class);
        double scale = mutant ? 1.5 : 1;
        out.put(Attribute.MIGHT, scale * Math.max(0, (attack - 2) * 3 + knockbackResistance * 20));
        out.put(Attribute.VITALITY, scale * Math.max(0, health / 4));
        out.put(Attribute.RESOLVE, scale * Math.max(0, 6 + armor * 1.5 + Math.max(0, height - 1.8) * 10));
        out.put(Attribute.INTELLECT, scale * Math.max(0, 4 + 7 * relicRarity));
        out.put(Attribute.FINESSE, 0.0);
        out.put(Attribute.SPIRIT, 0.0);
        return out;
    }
}
