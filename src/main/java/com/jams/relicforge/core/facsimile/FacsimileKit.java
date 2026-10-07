package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What a Facsimile's parts let it do in a fight, beyond a plain blow: its moves, how each one
 * goes (a wind-up you can read and get out of the way of, the move itself, a recovery you can
 * punish), and which one it goes for given where you are.
 *
 * <ul>
 *   <li><b>blade</b> (blade arms): the blade goes up, then sweeps an arc in front, hitting everything
 *       in it, and what it cuts bleeds;</li>
 *   <li><b>grab</b> (grasping hands): both hands come in and pin you, squeezing, until you hurt it
 *       enough to break free or it lets go;</li>
 *   <li><b>lunge</b> (a lamprey or a long neck): the head draws back, then shoots out on its neck to
 *       bite from several blocks off and drag you in;</li>
 *   <li><b>spit</b> (a spit gland): the gland swells, then lobs a glob of acid at range;</li>
 *   <li><b>brood</b> (a brood sac): the sac swells and heaves, and births a small Facsimile.</li>
 *   <li><b>swoop</b> (wings): the wings spread and beat, it climbs into the air, then dives on you;</li>
 *   <li><b>drown</b> (a fin): in the water, it seizes you and drags you down, deeper, until you hurt it
 *       enough or it runs out of patience;</li>
 *   <li><b>devour</b> (a rib maw): its chest gapes, ribs wide, and snaps shut on you; it feeds on what it
 *       tears out;</li>
 *   <li><b>tether</b> (a cord): the cord's hooked hand whips out, catches you, and reels you in;</li>
 *   <li><b>ram</b> (a shark's tail, a hammerhead): in the water, it draws back with its body bent, then
 *       drives straight at you at speed, and what it hits is thrown;</li>
 *   <li><b>thrash</b> (jaws): it clamps on, then shakes you side to side like a dog with a rag, and
 *       won't let go until you hurt it enough.</li>
 * </ul>
 * A Mutant Facsimile has four more of its own ({@link #BOSS}), whatever its parts:
 * <ul>
 *   <li><b>slam</b>: both arms go up over its head, then come down on the ground in front, sending a
 *       shockwave out along the ground that throws whatever is standing on it (jump it);</li>
 *   <li><b>leap</b>: it crouches low, growling, then jumps at you and crushes what's under it where it
 *       lands;</li>
 *   <li><b>throw</b>: its hands come in either side of you like a grab, and after a moment it hurls you;</li>
 *   <li><b>roar</b>: head back and arms flung wide, then a roar that knocks you back, cracks your shield
 *       and shatters glass and leaves.</li>
 * </ul>
 * Ranges are for an ordinary body; a bigger one scales them (see {@code Fight.distance}).
 */
public final class FacsimileKit {
    private FacsimileKit() {}

    /** At most this many of its brood alive at once. */
    public static final int MAX_MINIONS = 3;

    /**
     * @param minRange, maxRange how far off the target can be, blocks
     * @param windup             the tell, ticks
     * @param active             how long the move itself lasts (for a grab: the longest it holds on)
     * @param recover            how long it's open afterwards
     * @param cooldown           before it can do this again, from the end of the move
     * @param weight             how keen it is on this move when it can do it
     */
    public enum Move {
        BLADE("blade", 0, 3.4, 12, 3, 12, 50, true, 5),
        GRAB("grab", 0, 2.6, 10, 50, 14, 160, true, 3),
        LUNGE("lunge", 2.5, 7.5, 16, 8, 14, 90, true, 4),
        SPIT("spit", 4.5, 16, 16, 2, 10, 80, true, 3),
        BROOD("brood", 0, 24, 40, 2, 16, 360, false, 4),
        // A mutant's own (never from parts, but for a hammerfist's slam, rf121).
        SLAM("slam", 0, 3.2, 18, 4, 18, 120, false, 5),
        LEAP("leap", 4, 12, 22, 40, 22, 200, true, 4),
        THROW("throw", 0, 2.2, 12, 20, 16, 220, true, 3),
        ROAR("roar", 0, 7, 16, 10, 20, 320, false, 2),
        // rf49 (parts again). The synced MOVE byte holds ordinals up to 14.
        SWOOP("swoop", 4, 14, 14, 40, 16, 90, true, 8),
        DROWN("drown", 0, 2.6, 10, 60, 14, 180, true, 5),
        DEVOUR("devour", 0, 2.0, 14, 6, 16, 140, true, 4),
        TETHER("tether", 4, 12, 14, 24, 14, 150, true, 3),
        // rf54, the sea's. (That's fifteen: the MOVE byte is full.)
        RAM("ram", 3, 14, 14, 22, 18, 120, true, 5),
        THRASH("thrash", 0, 2.4, 9, 40, 14, 160, true, 4);

        public final String id;
        public final double minRange, maxRange;
        public final int windup, active, recover, cooldown;
        public final boolean needsSight;
        public final int weight;

        Move(String id, double minRange, double maxRange, int windup, int active, int recover, int cooldown, boolean needsSight,
             int weight) {
            this.id = id;
            this.minRange = minRange;
            this.maxRange = maxRange;
            this.windup = windup;
            this.active = active;
            this.recover = recover;
            this.cooldown = cooldown;
            this.needsSight = needsSight;
            this.weight = weight;
        }

        public static Optional<Move> byId(String id) {
            for (Move m : values()) if (m.id.equals(id)) return Optional.of(m);
            return Optional.empty();
        }

        public int length(Phase p) {
            return switch (p) {
                case WINDUP -> windup;
                case ACTIVE -> active;
                case RECOVER -> recover;
                case NONE -> 0;
            };
        }
    }

    public enum Phase { NONE, WINDUP, ACTIVE, RECOVER }

    /** A mutant's own moves, on top of whatever its parts give it. */
    public static final Set<Move> BOSS = java.util.Collections.unmodifiableSet(EnumSet.of(Move.SLAM, Move.LEAP, Move.THROW, Move.ROAR));

    /** Whether the move holds on to its victim (grab, throw, drown and thrash all pin you). */
    public static boolean pins(Move m) {
        return m == Move.GRAB || m == Move.THROW || m == Move.DROWN || m == Move.THRASH;
    }

    /**
     * Where the fight stands.
     *
     * @param distance      to the target's near side, in an ordinary body's blocks (divided by its range scale)
     * @param minions       how many of its brood are alive
     * @param targetPinned  its prey is already held (by it or another)
     * @param submerged     it and its prey are both in water (drowning needs it)
     * @param inWater       it is in water (ramming needs it)
     */
    public record Fight(double distance, boolean sight, int minions, boolean targetPinned, boolean submerged, boolean inWater) {
        public Fight(double distance, boolean sight, int minions, boolean targetPinned) {
            this(distance, sight, minions, targetPinned, false, false);
        }

        public Fight(double distance, boolean sight, int minions, boolean targetPinned, boolean submerged) {
            this(distance, sight, minions, targetPinned, submerged, submerged);
        }
    }

    /** The moves a body's parts give it. */
    public static Set<Move> kit(Collection<String> attacks) {
        Set<Move> out = EnumSet.noneOf(Move.class);
        for (String a : attacks) Move.byId(a).ifPresent(out::add);
        return out;
    }

    public static boolean usable(Move m, Fight f) {
        if (f.distance() < m.minRange || f.distance() > m.maxRange) return false;
        if (m.needsSight && !f.sight()) return false;
        if (m == Move.BROOD && f.minions() >= MAX_MINIONS) return false;
        if (pins(m) && f.targetPinned()) return false;
        if (m == Move.DROWN && !f.submerged()) return false;
        if (m == Move.RAM && !f.inWater()) return false;
        return true;
    }

    /**
     * Picks a move to make now, or none: among the moves it has that are off cooldown and fit the
     * fight, weighted (spitting is likelier the further off you are, birthing likelier with no brood
     * about). {@code roll} is uniform in [0, 1).
     */
    public static Optional<Move> choose(Set<Move> kit, Fight f, Map<Move, Integer> cooldowns, double roll) {
        List<Move> options = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (Move m : kit) {
            if (cooldowns.getOrDefault(m, 0) > 0 || !usable(m, f)) continue;
            double w = m.weight;
            if (m == Move.SPIT) w *= 0.5 + f.distance() / 8;
            if (m == Move.BROOD) w *= f.minions() == 0 ? 1.5 : 0.6;
            if (m == Move.DROWN) w *= 2;   // in the water it would much rather do this
            options.add(m);
            weights.add(w);
            total += w;
        }
        if (options.isEmpty()) return Optional.empty();
        double at = roll * total;
        for (int i = 0; i < options.size(); i++) {
            at -= weights.get(i);
            if (at < 0) return Optional.of(options.get(i));
        }
        return Optional.of(options.get(options.size() - 1));
    }
}
