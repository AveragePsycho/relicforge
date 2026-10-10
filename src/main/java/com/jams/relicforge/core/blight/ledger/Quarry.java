package com.jams.relicforge.core.blight.ledger;

/**
 * A Hunt's quarry (rf231): one named creature a Hive fields in its territory, the same name every time it turns up
 * (its name comes from its Hive), much stronger than the Hive's ordinary creatures.
 */
public final class Quarry {
    private Quarry() {}

    /** How much stronger than its Hive, and how many times the health. */
    public static final int STRAIN_BONUS = 20;
    public static final double HEALTH = 3;

    private static final String[] NAMES = {"Gnash", "Mother Hollow", "Old Seam", "Tallow", "the Ninth", "Rasp", "Grey Abbot", "Lantern",
            "Widow Comb", "Husk", "Chime", "Shiver", "the Listener", "Patchwork", "Knell", "Murmur"};
    private static final String[] EPITHETS = {"Who Walks Twice", "of the Long Seam", "Without a Face", "the Patient", "of Many Mouths",
            "the Unpaid", "Who Was Somebody's", "the Stitched", "of the Low Light", "the Unasked", "Who Counts Doors", "the Kept"};

    public static String name(long hive) {
        long h = mix(hive);
        return NAMES[(int) Math.floorMod(h, NAMES.length)] + " " + EPITHETS[(int) Math.floorMod(h >>> 20, EPITHETS.length)];
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}
