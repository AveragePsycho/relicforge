package com.jams.relicforge.core.swarm;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The Swarm cornerstone's rules, pure: what a press does from where the swarm is ({@link #actions}, for
 * core.cast.CastBindings), and the numbers behind stings, losses, flight and the shapes, as the queen's traits bend them.
 *
 * <p>Presses. With the swarm home (circling you), cast sends a squad where you aim and sneak-cast takes the panel's shape
 * (Fabled up). With squads out, cast sends the next one home or, all out, redirects them, and sneak-cast calls them all
 * back. Shaped, cast uses the shape (hurls the spear, beats the wings, bashes with the shield, surges scattered) and
 * sneak-cast lets it go. Calling back, redirecting and using or letting go of a shape are free.
 */
public final class SwarmRules {
    private SwarmRules() {}

    public static final String SEND = "swarm.send", RECALL = "swarm.recall", SHAPE = "swarm.shape", UNSHAPE = "swarm.unshape",
            USE = "swarm.use";
    public static final Set<String> ACTIONS = Set.of(SEND, RECALL, SHAPE, UNSHAPE, USE);
    /** Above the relic's secondary and a payload's sneak move: the swarm's own controls come first. */
    public static final int PRIORITY = 4;

    /**
     * Where the swarm is, for {@link #actions}.
     *
     * @param home   squads circling you
     * @param out    squads out in the world
     * @param shaped the shape it holds ("" for none)
     */
    public record Where(int home, int out, String shaped) {}

    public static List<Action> actions(Where w, SwarmSpec spec) {
        List<Action> out = new ArrayList<>();
        if (!w.shaped().isEmpty()) {
            out.add(Action.of(USE, PRIORITY, Input.CAST));
            out.add(Action.of(UNSHAPE, PRIORITY, Input.SNEAK_CAST));
            return out;
        }
        out.add(Action.of(SEND, PRIORITY, Input.CAST));
        if (w.out() > 0) out.add(Action.of(RECALL, PRIORITY, Input.SNEAK_CAST));
        else if (!spec.shapeList().isEmpty()) out.add(Action.of(SHAPE, PRIORITY, Input.SNEAK_CAST));
        return out;
    }

    /** Whether {@code action} costs nothing and ignores the relic's cooldown (a send only when it redirects squads already out). */
    public static boolean free(String action, Where w) {
        return switch (action) {
            case RECALL, UNSHAPE, USE -> true;
            case SEND -> w.home() == 0 && w.out() > 0;
            default -> false;
        };
    }

    // --- stinging --------------------------------------------------------------------------------------

    /** Ticks between a cloud's stings (Speed: quicker). */
    public static int stingTicks(Colony c) {
        return Math.max(5, 10 - 2 * c.trait(Trait.SPEED));
    }

    /**
     * One sting's share of a relic hit: the rite's sting share per second, for the ticks between stings, at the squad's
     * fullness (a thin cloud still stings, at a third), with Fury and Venom.
     *
     * @param fullness the squad's motes over the colony's cap, times the squads it's split into (each squad is a whole cloud)
     */
    public static double stingShare(SwarmSpec spec, Colony c, double fullness) {
        double f = Math.max(0, Math.min(1, fullness));
        return spec.sting() * stingTicks(c) / 20.0 * (0.35 + 0.65 * f) * (1 + 0.2 * c.trait(Trait.FURY)) * (1 + 0.1 * c.trait(Trait.VENOM));
    }

    /** How many creatures one sting round reaches: one, and one more for every 8 motes in the squad (at most 6). */
    public static int stingTargets(int motes) {
        return Math.max(1, Math.min(6, 1 + motes / 8));
    }

    /** The chance a mote dies on a sting (Armour: fewer). */
    public static double lossChance(Colony c) {
        return 0.08 * Math.max(0.1, 1 - 0.3 * c.trait(Trait.ARMOUR));
    }

    /** Seconds of poison a sting leaves with Venom (0 without). */
    public static int venomSeconds(Colony c) {
        int v = c.trait(Trait.VENOM);
        return v <= 0 ? 0 : 2 + v;
    }

    /** Seconds stung creatures glow with Light (0 without). */
    public static int glowSeconds(Colony c) {
        int l = c.trait(Trait.LIGHT);
        return l <= 0 ? 0 : 2 + 2 * l;
    }

    /** A cloud's flight speed, blocks a tick (Speed: faster). */
    public static double flightSpeed(Colony c) {
        return 0.55 * (1 + 0.35 * c.trait(Trait.SPEED));
    }

    /** How far an idle cloud looks for food to graze, in blocks. */
    public static double grazeRadius(SwarmSpec spec) {
        return spec.radius() + 2;
    }

    /** Ticks between bites when it grazes. */
    public static final int GRAZE_TICKS = 30;

    /** Motes split among {@code squads}: the first squads take the remainder. */
    public static int[] split(int motes, int squads) {
        int n = Math.max(1, squads);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = motes / n + (i < motes % n ? 1 : 0);
        return out;
    }

    // --- shapes ----------------------------------------------------------------------------------------

    /** The share of a blow the shield takes (Armour: more), at most 60%. */
    public static double shieldShare(Colony c) {
        return Math.min(0.6, 0.25 + 0.1 * c.trait(Trait.ARMOUR));
    }

    /** Motes a blocked blow of {@code damage} costs the shield (one per 3 damage taken, at least one). */
    public static int shieldCost(double damage) {
        return Math.max(1, (int) Math.ceil(damage / 3.0));
    }

    /** Motes a blow of {@code damage} costs you scattered (one per 2 damage, fewer with Armour, at least one). */
    public static int scatterCost(double damage, Colony c) {
        return Math.max(1, (int) Math.ceil(damage / (2.0 + c.trait(Trait.ARMOUR))));
    }

    /** Scattered, you pull yourself back together below this share of the cap. */
    public static final double SCATTER_FLOOR = 0.15;

    /** How far the spear flies (Light: farther). */
    public static double spearRange(SwarmSpec spec, Colony c) {
        return spec.range() * (1 + 0.3 * c.trait(Trait.LIGHT));
    }

    /** The spear's hit on each creature in its line, as a share of a relic hit: more the fuller the colony. */
    public static double spearShare(SwarmSpec spec, Colony c) {
        return (0.8 + 0.7 * c.fullness(spec)) * (1 + 0.2 * c.trait(Trait.FURY));
    }

    /** Ticks between wingbeats (and shield bashes, and surges). */
    public static final int USE_TICKS = 12;
    /** A surge scattered: blocks forward. */
    public static final double SURGE = 1.4;
}
