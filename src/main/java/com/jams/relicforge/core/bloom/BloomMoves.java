package com.jams.relicforge.core.bloom;

import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Which of the Bloom's moves a body can make, and which one it goes for. Kept out of Minecraft: the entity reads its body
 * into a {@link Body} and asks.
 */
public final class BloomMoves {
    private BloomMoves() {}

    /**
     * What is left of a body, as the moves need it.
     *
     * @param torsoGrowths, torsoAtStart breakable growths on the torso now, and how many it grew with
     * @param headGrowths, headAtStart   the same on the head
     * @param head                       its head is still on
     * @param arms                       arms still working (not broken or gone)
     * @param growthArm                  the arm the strain grew (club, barrel, quills, sac, stalk) is still on and working
     * @param legs                       both legs still carry it (no leg broken or gone)
     */
    public record Body(int torsoGrowths, int torsoAtStart, int headGrowths, int headAtStart, boolean head, int arms,
                       boolean growthArm, boolean legs) {
        /** A whole body (for tests and for bodies whose limbs aren't tracked). */
        public static Body whole(int torso, int head) {
            return new Body(torso, torso, head, head, true, 2, true, true);
        }

        /** The share of the torso's growths still on it (1 for a torso that grew none). */
        public double torsoShare() {
            return torsoAtStart <= 0 ? 1 : (double) torsoGrowths / torsoAtStart;
        }
    }

    /**
     * Whether the growth a move needs is still there. A stage whose recipe grew none of that kind (a Turned Dweller's one
     * bracket, a Turned Blind's bloom that is its skull) counts the body part itself: what isn't a growth can't be shot off.
     */
    public static boolean has(BloomMove.Need need, Body b) {
        return switch (need) {
            case NONE -> true;
            case LEGS -> b.legs();
            case HEAD -> b.head();
            case TORSO_GROWTH -> b.torsoAtStart() == 0 ? true : b.torsoGrowths() > 0;
            case HEAD_GROWTH -> b.head() && (b.headAtStart() == 0 || b.headGrowths() > 0);
            case ANY_GROWTH -> b.torsoAtStart() + b.headAtStart() == 0 || b.torsoGrowths() + b.headGrowths() > 0;
            case GROWTH_ARM -> b.growthArm();
        };
    }

    /**
     * The strains whose own moves were dropped with the plain bodies (Jams 2026-12-19: they don't play well with the new
     * look). They keep the shared kit; the Dweller and the Blind keep theirs.
     */
    public static final Set<BloomStrain> NO_OWN_MOVES = EnumSet.of(BloomStrain.WARD, BloomStrain.STACK, BloomStrain.BULWARK,
            BloomStrain.QUILLGUNNER);

    /** Whether a strain move is still in the game (shared moves always are). */
    public static boolean kept(BloomMove m) {
        return m.strain == null || !NO_OWN_MOVES.contains(m.strain);
    }

    /** Every move a body of {@code kind} has, growths allowed for. */
    public static Set<BloomMove> moves(BloomKind kind, Body body) {
        Set<BloomMove> out = EnumSet.noneOf(BloomMove.class);
        for (BloomMove m : BloomMove.values()) {
            if (kept(m) && m.of(kind.strain(), kind.stage()) && has(m.need, body)) out.add(m);
        }
        return out;
    }

    /** Whether a body has {@code m} right now. */
    public static boolean can(BloomKind kind, Body body, BloomMove m) {
        return kept(m) && m.of(kind.strain(), kind.stage()) && has(m.need, body);
    }

    /**
     * How strong a move made from a set of growths is with only some of them left: a Smokestack with half its stalks shot
     * off vents half as long and half as high. At least a third while any remain.
     */
    public static double strength(BloomMove m, Body body) {
        if (m != BloomMove.SMOKESTACK && m != BloomMove.POD_VOLLEY) return 1;
        return Math.max(1 / 3.0, body.torsoShare());
    }

    /**
     * Where the fight stands.
     *
     * @param distance blocks to the target's near side (ordinary body)
     * @param sight    it can see its target (a Blind never can: it goes by ear)
     */
    public record Fight(double distance, boolean sight) {}

    /**
     * The active move it goes for, weighed among those it has, in range, seen (if they need it), off cooldown, and that
     * {@code ready} says the world allows (a curtain needs a doorway, mending needs someone hurt). {@code roll} is in 0..1.
     */
    public static Optional<BloomMove> choose(Set<BloomMove> have, Fight fight, Map<BloomMove, Integer> cooldowns,
                                             Predicate<BloomMove> ready, double roll) {
        List<BloomMove> options = new ArrayList<>();
        int total = 0;
        for (BloomMove m : have) {
            if (m.kind != BloomMove.Kind.ACTIVE || m.weight <= 0) continue;
            if (cooldowns.getOrDefault(m, 0) > 0) continue;
            if (fight.distance() < m.minRange || fight.distance() > m.maxRange) continue;
            if (m.needsSight && !fight.sight()) continue;
            if (!ready.test(m)) continue;
            options.add(m);
            total += m.weight;
        }
        if (options.isEmpty()) return Optional.empty();
        double at = roll * total;
        for (BloomMove m : options) {
            at -= m.weight;
            if (at < 0) return Optional.of(m);
        }
        return Optional.of(options.get(options.size() - 1));
    }
}
