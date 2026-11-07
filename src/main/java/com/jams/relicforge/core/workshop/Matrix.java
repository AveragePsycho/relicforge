package com.jams.relicforge.core.workshop;

import java.util.List;

/**
 * Relic forging rework: a relic's matrix, the mold its lumen is poured into at the Casting Forge. A matrix leans the
 * relic's delivery the way the anvil's pattern did (a delivery that provides the lean is eight times likelier; R3 A),
 * and its channel shows the lean without a word: a straight run for a projectile, a star for an area, a hair-thin line
 * for a channel, an open palm for touch. A {@link #BLANK} matrix leans nothing and needs no pattern; every other one's
 * pattern is found in the wild like a blueprint and taught to a Pattern Bench (Jams's R3 change).
 *
 * <p>A shard cast takes {@link #SHARDS} shards of one rank; a fusion {@code Fusion.MIN_INPUTS} to {@code MAX_INPUTS}
 * relics. The pour fills the matrix along {@link #profile} ({@link Mold#COLUMNS} widths, like a mold's outline).
 */
public final class Matrix {
    private Matrix() {}

    /** The pattern id prefix a Pattern Bench learns a matrix by ("matrix:projectile"). */
    public static final String PREFIX = "matrix:";
    public static final String BLANK = "blank";
    /**
     * R13 A: the sundry matrix, three small cups. Three shards (a batch of three) or one relic (pressed into three uses)
     * cast in it take the short path: the pour, then the settle, and nothing else. Like a blank, it needs no pattern.
     */
    public static final String SUNDRY = "sundry";
    /** How many shards a sundry batch takes. */
    public static final int SUNDRY_SHARDS = 3;
    /** The delivery families a matrix can lean to (the anvil's old relic patterns). */
    public static final List<String> LEANS = List.of("projectile", "area", "touch", "conjured", "channel", "zone", "construct", "dash");
    public static final int SHARDS = 10;

    public static boolean known(String lean) {
        return BLANK.equals(lean) || SUNDRY.equals(lean) || LEANS.contains(lean);
    }

    /** The lean a matrix gives the fusion ("" for a blank one). */
    public static String leanOf(String lean) {
        return LEANS.contains(lean) ? lean : "";
    }

    public static String pattern(String lean) {
        return PREFIX + lean;
    }

    /** The lean in a pattern id, or null if it isn't a matrix pattern. */
    public static String fromPattern(String id) {
        if (id == null || !id.startsWith(PREFIX)) return null;
        String lean = id.substring(PREFIX.length());
        return known(lean) ? lean : null;
    }

    /** The matrix's channel, base (column 0, where the pour lands) to crown. Deterministic: client and server agree. */
    public static double[] profile(String lean) {
        double[] w = new double[Mold.COLUMNS];
        for (int i = 0; i < Mold.COLUMNS; i++) {
            double t = i / (Mold.COLUMNS - 1.0);
            w[i] = switch (lean == null ? BLANK : lean) {
                // A straight bore, flared at the mouth.
                case "projectile" -> t > 0.85 ? 0.45 : 0.26;
                // A star: points and hollows, round and round.
                case "area" -> 0.35 + 0.3 * Math.abs(Math.sin(Math.PI * 4 * t));
                // An open palm: a wide heel, then four narrow fingers.
                case "touch" -> t < 0.45 ? 0.75 : 0.2 + 0.2 * Math.abs(Math.sin(Math.PI * 6 * t));
                // A blade's fuller: a point that widens and runs long.
                case "conjured" -> t < 0.2 ? 0.12 + 2.4 * t : 0.55;
                // A hair-thin line the whole way: the slowest pour.
                case "channel" -> 0.1;
                // A field: a broad, even pan.
                case "zone" -> 0.82;
                // Blocks stacked: steps.
                case "construct" -> 0.3 + 0.15 * Math.floor(t * 4);
                // A chevron run: narrow, wide, narrow.
                case "dash" -> 0.18 + 0.5 * (1 - Math.abs(2 * t - 1));
                // Three small cups in a row.
                case "sundry" -> 0.22 + 0.4 * Math.abs(Math.sin(Math.PI * 3 * t));
                // A blank: a rough round crystal.
                default -> 0.3 + 0.45 * Math.sin(Math.PI * t);
            };
            w[i] = Math.max(0.08, Math.min(0.95, w[i]));
        }
        return w;
    }
}
