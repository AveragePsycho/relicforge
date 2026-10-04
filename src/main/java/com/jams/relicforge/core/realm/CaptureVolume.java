package com.jams.relicforge.core.realm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Which blocks a realm takes, as offsets from its anchor (the block the caster stands in): x across,
 * y up (the floor layer, the blocks under the caster's feet, is y = -1), z front to back. The
 * Minecraft side turns them by the caster's facing (see {@link #rotate}).
 *
 * <ul>
 *   <li>box: every block of the width x height x depth box;</li>
 *   <li>tent: the floor, then each layer narrower across x toward a ridge, a blanket over a line;</li>
 *   <li>dome: the floor disc, then half an ellipsoid over it.</li>
 * </ul>
 * The floor layer is always the full footprint of the shape, so what you stood on comes with you.
 */
public final class CaptureVolume {
    private CaptureVolume() {}

    /** Offsets in the shape, in no particular order. */
    public static List<int[]> offsets(RealmSpec s) {
        List<int[]> out = new ArrayList<>();
        int hw = s.halfWidth(), hd = s.halfDepth();
        for (int y = -1; y <= s.height() - 2; y++) {
            for (int x = -hw; x <= hw; x++) {
                for (int z = -hd; z <= hd; z++) {
                    if (contains(s, x, y, z)) out.add(new int[]{x, y, z});
                }
            }
        }
        return out;
    }

    public static boolean contains(RealmSpec s, int x, int y, int z) {
        int hw = s.halfWidth(), hd = s.halfDepth();
        if (y < -1 || y > s.height() - 2 || Math.abs(x) > hw || Math.abs(z) > hd) return false;
        double layer = y + 1; // 0 for the floor
        double top = s.height() - 1; // layers above the floor
        return switch (s.shape()) {
            case RealmSpec.TENT -> {
                if (layer == 0) yield true;
                // The blanket slopes from full width at the floor to one block at the top.
                double reach = hw * (1 - (layer - 1) / top) + 0.5;
                yield Math.abs(x) <= reach;
            }
            case RealmSpec.DOME -> {
                double ex = (double) x / (hw + 0.5), ez = (double) z / (hd + 0.5);
                if (layer == 0) yield ex * ex + ez * ez <= 1;
                double ey = (layer - 0.5) / (top + 0.5);
                yield ex * ex + ez * ez + ey * ey <= 1;
            }
            default -> true;
        };
    }

    /** Taking blocks out: top layer first, so nothing falls or pops off what held it. */
    public static List<int[]> removalOrder(RealmSpec s) {
        List<int[]> out = offsets(s);
        out.sort(Comparator.<int[]>comparingInt(o -> -o[1]).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[2]));
        return out;
    }

    /** Putting blocks down: bottom layer first, so everything has its support when it lands. */
    public static List<int[]> placementOrder(RealmSpec s) {
        List<int[]> out = offsets(s);
        out.sort(Comparator.<int[]>comparingInt(o -> o[1]).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[2]));
        return out;
    }

    /**
     * An offset turned to face {@code quarter} quarter turns clockwise seen from above (0: the volume's
     * depth runs south). Width and depth swap on odd quarters, so shapes stay where the caster faced.
     */
    public static int[] rotate(int[] o, int quarter) {
        return switch (Math.floorMod(quarter, 4)) {
            case 1 -> new int[]{-o[2], o[1], o[0]};
            case 2 -> new int[]{-o[0], o[1], -o[2]};
            case 3 -> new int[]{o[2], o[1], -o[0]};
            default -> new int[]{o[0], o[1], o[2]};
        };
    }

    /** Undoes {@link #rotate}. */
    public static int[] unrotate(int[] o, int quarter) {
        return rotate(o, 4 - Math.floorMod(quarter, 4));
    }

    public static int size(RealmSpec s) {
        return offsets(s).size();
    }
}
