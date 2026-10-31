package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.HouseScript;

/**
 * Every Backrooms region, at every epoch, has a code: {@link #LENGTH} House Script glyphs, shown on the split-flap
 * plaques at its border doorways (secrets design, "Region codes in the House Script", S22 A). Seals will live in codes.
 *
 * <p>Codes follow a pattern a player can learn (a layer 2 Fact): each level rolls one shuffled cycle through the glyphs
 * per slot, and a region's code moves one step along each slot's cycle every time the region shuffles. So the glyph
 * that follows another in a slot is the same in every region of the level; only where each region starts differs. Pure.
 */
public final class RegionCodes {
    private RegionCodes() {}

    /** Glyphs in a code. */
    public static final int LENGTH = 3;

    /** The epoch counter without its generation flag ({@link Epochs#MODERN}). */
    public static int count(int epoch) {
        return epoch & (Epochs.MODERN - 1);
    }

    /**
     * Slot {@code slot}'s cycle in a level: {@code next[g]} is the glyph that follows {@code g}. One cycle through every
     * glyph (Sattolo's shuffle), so a slot never sticks and comes back round only after all of them.
     */
    public static int[] cycle(long worldSeed, String level, int slot) {
        int n = HouseScript.COUNT;
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(worldSeed, Seeds.ofString("region_code:" + level)), slot));
        for (int i = n - 1; i > 0; i--) {
            int j = r.nextInt(i);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        int[] next = new int[n];
        for (int i = 0; i < n; i++) next[order[i]] = order[(i + 1) % n];
        return next;
    }

    /** Where region (rx, rz)'s code starts, at its first epoch. */
    static int[] start(long worldSeed, String level, int rx, int rz) {
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(worldSeed, Seeds.ofString("region_start:" + level)),
                Seeds.combine(rx, rz)));
        int[] out = new int[LENGTH];
        for (int i = 0; i < LENGTH; i++) out[i] = r.nextInt(HouseScript.COUNT);
        return out;
    }

    /** Region (rx, rz)'s code at {@code epoch} (the flag is ignored): glyph indices, left to right. */
    public static int[] code(long worldSeed, String level, int rx, int rz, int epoch) {
        int[] out = start(worldSeed, level, rx, rz);
        int steps = Math.floorMod(count(epoch), HouseScript.COUNT);
        for (int slot = 0; slot < LENGTH; slot++) {
            int[] next = cycle(worldSeed, level, slot);
            for (int i = 0; i < steps; i++) out[slot] = next[out[slot]];
        }
        return out;
    }

    /** A code packed in one int (eight bits a glyph), for block entities and packets. */
    public static int pack(int[] code) {
        int v = 0;
        for (int i = 0; i < LENGTH; i++) v |= (code[i] & 0xFF) << (8 * i);
        return v;
    }

    public static int[] unpack(int v) {
        int[] out = new int[LENGTH];
        for (int i = 0; i < LENGTH; i++) out[i] = (v >> (8 * i)) & 0xFF;
        return out;
    }
}
