package com.jams.relicforge.core.backrooms.boss;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.List;

/**
 * The Floorwalker's puppets (rf284, design 3.5): the Mall's own mannequins, taken off their stands and worked on strings
 * by the knot hung over the atrium. They are its body as much as the knot is: they walk, grab and strike for it.
 *
 * <ul>
 *   <li>It strings 4 to 6 at the start (rolled from its seed) and one more at each stage, 8 at most.</li>
 *   <li>Each holds a share of its health ({@link #health}); breaking one cuts its strings and drops it, and a share of
 *   every blow a puppet takes runs up its strings to the knot ({@link #STRINGS}).</li>
 *   <li>While three or more stand, the knot takes half damage ({@link #knotHurt}): clear the floor, then the knot.</li>
 *   <li>A cut string grows back to a fresh mannequin every so often ({@link #regrowTicks}), from any shop front that isn't
 *   shuttered.</li>
 *   <li>The knot stays up on its track; it lowers itself to strike, and for good once two or fewer stand ({@link #low}).</li>
 * </ul>
 */
public final class Puppets {
    private Puppets() {}

    /** Puppets at the start: at least, at most (from its seed); one more each stage, never past {@link #MOST}. */
    public static final int FEWEST = 4, MOST_AT_START = 6, MOST = 8;
    /** Each puppet's health: this share of the knot's (its whole max, party scaling and all), at least {@link #MIN_HEALTH}. */
    public static final double SHARE = 0.06, MIN_HEALTH = 14;
    /** What a puppet takes, this share runs up its strings to the knot. */
    public static final double STRINGS = 0.3;
    /** While this many puppets stand, the knot takes {@link #SHIELDED} of every blow. */
    public static final int SHIELD_AT = 3;
    public static final double SHIELDED = 0.5;
    /** With this many or fewer it hangs low. */
    public static final int LOW_AT = 2;
    /** Ticks for a cut string to grow back to a fresh mannequin, a quarter quicker each stage. */
    public static final int REGROW = 300;

    /** How many it works at a stage. */
    public static int count(long seed, int stage) {
        int start = FEWEST + new SeededRandom(Seeds.combine(seed, Seeds.ofString("puppets"))).nextInt(MOST_AT_START - FEWEST + 1);
        return Math.min(MOST, start + Math.max(0, stage));
    }

    /** One puppet's health, for a knot of {@code knotMax}. */
    public static double health(double knotMax) {
        return Math.max(MIN_HEALTH, knotMax * SHARE);
    }

    /** What the knot takes of a blow while {@code standing} puppets stand. */
    public static float knotHurt(float amount, int standing) {
        return standing >= SHIELD_AT ? (float) (amount * SHIELDED) : amount;
    }

    /** Whether it hangs low (and fights from there) with {@code standing} puppets left. */
    public static boolean low(int standing) {
        return standing <= LOW_AT;
    }

    public static int regrowTicks(int stage) {
        return (int) Math.round(REGROW * (1 - 0.25 * Math.max(0, Math.min(2, stage))));
    }

    /** A puppet's dress, from its seed: bare (a third), a garment off the rails, a price tag, or both. */
    public static List<String> dress(long seed) {
        int r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("puppet_dress"))).nextInt(6);
        return switch (r) {
            case 0, 1 -> List.of();
            case 2, 3 -> List.of("rack_garment");
            case 4 -> List.of("price_tag");
            default -> List.of("rack_garment", "price_tag");
        };
    }
}
