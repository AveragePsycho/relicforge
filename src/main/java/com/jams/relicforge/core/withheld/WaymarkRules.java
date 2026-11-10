package com.jams.relicforge.core.withheld;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Waymarks (rf797): the small things standing out in the land round a Vault that lean toward it, so a Vault can be
 * walked up on from any side without being told where it is. Four to a Vault, one in each quarter of the compass, the
 * nearest the plainest to read. Pure.
 */
public final class WaymarkRules {
    private WaymarkRules() {}

    /** How many stand round a Vault, and how far out each ring is (blocks, give or take {@link #SLACK}). */
    public static final int COUNT = 4;
    static final int[] OUT = {26, 44, 68, 96};
    static final int SLACK = 6;

    /** One mark: where it stands from the Vault's door, and its tier (0 the nearest). */
    public record Mark(int dx, int dz, int tier) {
        /** The compass step (x, z each -1, 0 or 1, one of them 0) from it toward the Vault. */
        public int[] toward() {
            return Math.abs(dx) >= Math.abs(dz) ? new int[] {-Integer.signum(dx), 0} : new int[] {0, -Integer.signum(dz)};
        }
    }

    /** A Vault's marks for a world: each tier in a different quarter, dealt by the world's seed and the suite. */
    public static List<Mark> marks(long seed, int suite) {
        Random rng = new Random(seed * 0x9E3779B97F4A7C15L + suite * 7919L + 17);
        int[] quarter = {0, 1, 2, 3};
        for (int i = 3; i > 0; i--) {
            int j = rng.nextInt(i + 1), t = quarter[i];
            quarter[i] = quarter[j];
            quarter[j] = t;
        }
        List<Mark> out = new ArrayList<>();
        for (int tier = 0; tier < COUNT; tier++) {
            double a = Math.toRadians(quarter[tier] * 90 + 15 + rng.nextInt(60));
            int r = OUT[tier] + rng.nextInt(2 * SLACK + 1) - SLACK;
            out.add(new Mark((int) Math.round(Math.cos(a) * r), (int) Math.round(Math.sin(a) * r), tier));
        }
        return out;
    }

    /** How tall a mark of {@code tier} stands: the nearer, the taller. */
    public static int height(int tier) {
        return 4 + 3 * (COUNT - 1 - tier);
    }
}
