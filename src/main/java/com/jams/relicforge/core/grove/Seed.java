package com.jams.relicforge.core.grove;

import java.util.Locale;

/**
 * One seed in a Grove relic's library: what it grows into ({@link Species}), what it was crossed with (its
 * {@code graft}, which it also does at {@link #GRAFT_STRENGTH}), and three bred traits. A wild or starting seed has no
 * graft and plain traits; crossing ({@link Crossing}) breeds the rest.
 *
 * @param species what it grows into
 * @param graft   the species crossed into it ("" for none): the plant does that one's work too, more weakly
 * @param vigour  how hard it works and how much it takes (health and strength), 0.7 to 1.5
 * @param haste   how fast it grows, 0.7 to 1.6
 * @param reach   how far it reaches, 0.8 to 1.4
 * @param gen     how many crossings made it (0 for a wild seed)
 */
public record Seed(String species, String graft, double vigour, double haste, double reach, int gen) {
    public static final double GRAFT_STRENGTH = 0.6;
    public static final double MIN_VIGOUR = 0.7, MAX_VIGOUR = 1.5, MIN_HASTE = 0.7, MAX_HASTE = 1.6, MIN_REACH = 0.8, MAX_REACH = 1.4;

    public Seed {
        species = species == null || species.isEmpty() ? Species.THORN.id() : species;
        graft = graft == null || graft.equals(species) ? "" : graft;
        vigour = clamp(vigour, MIN_VIGOUR, MAX_VIGOUR);
        haste = clamp(haste, MIN_HASTE, MAX_HASTE);
        reach = clamp(reach, MIN_REACH, MAX_REACH);
        gen = Math.max(0, gen);
    }

    /** A plain seed of {@code species}, as found wild. */
    public static Seed wild(String species) {
        return new Seed(species, "", 1, 1, 1, 0);
    }

    public Species kind() {
        return Species.of(species);
    }

    public boolean grafted() {
        return !graft.isEmpty();
    }

    /** Whether two seeds are the same plant (what a library won't keep twice): the same species and graft and traits. */
    public boolean same(Seed o) {
        return species.equals(o.species) && graft.equals(o.graft) && encode().equals(o.encode());
    }

    /** Compact text for the relic stack: {@code species/graft/vigour/haste/reach/gen}. */
    public String encode() {
        return species + "/" + graft + "/" + fmt(vigour) + "/" + fmt(haste) + "/" + fmt(reach) + "/" + gen;
    }

    /** A seed from {@link #encode}, or null if it isn't one. */
    public static Seed decode(String s) {
        if (s == null) return null;
        String[] p = s.split("/", -1);
        if (p.length != 6 || p[0].isEmpty()) return null;
        try {
            return new Seed(p[0], p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]), Integer.parseInt(p[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? 1 : Math.max(lo, Math.min(hi, v));
    }
}
