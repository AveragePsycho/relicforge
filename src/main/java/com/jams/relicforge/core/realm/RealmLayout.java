package com.jams.relicforge.core.realm;

import java.util.ArrayList;
import java.util.List;

/**
 * How a captured volume sits in its pocket: the membrane that closes it in, and where someone
 * stepping in lands.
 */
public final class RealmLayout {
    private RealmLayout() {}

    /** Answers whether the block at an offset (in the pocket, unrotated) is solid enough to stand on. */
    @FunctionalInterface
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    /**
     * The membrane: every block one step outside the volume's bounding box (walls, roof and the layer
     * under the floor), so nothing falls into the void and nothing walks off the edge.
     */
    public static List<int[]> membrane(RealmSpec s) {
        List<int[]> out = new ArrayList<>();
        int hw = s.halfWidth() + 1, hd = s.halfDepth() + 1, lo = -2, hi = s.height() - 1;
        for (int y = lo; y <= hi; y++) {
            for (int x = -hw; x <= hw; x++) {
                for (int z = -hd; z <= hd; z++) {
                    boolean shell = y == lo || y == hi || Math.abs(x) == hw || Math.abs(z) == hd;
                    if (shell) out.add(new int[]{x, y, z});
                }
            }
        }
        return out;
    }

    /**
     * The opening between two joined rooms (rf64): the stretch of a room's east wall (x = half width + 1)
     * from the floor up to under the roof, which is the next room's west wall too. Taking it out makes
     * the two one space; the floor seam under it and the roof over it stay.
     */
    public static List<int[]> seam(RealmSpec s) {
        List<int[]> out = new ArrayList<>();
        int x = s.halfWidth() + 1;
        for (int y = 0; y <= s.height() - 2; y++) {
            for (int z = -s.halfDepth(); z <= s.halfDepth(); z++) out.add(new int[]{x, y, z});
        }
        return out;
    }

    /**
     * Where to put someone stepping in: the standing spot (solid below, two free blocks) nearest the
     * centre, searching ring by ring outward and from the floor up; the centre above the floor if the
     * volume has nowhere to stand (a pocket of air: the membrane under the floor catches them).
     *
     * @return offset {x, y, z} of the block their feet are in
     */
    public static int[] entryPoint(RealmSpec s, Solid solid) {
        int maxRing = Math.max(s.halfWidth(), s.halfDepth());
        for (int ring = 0; ring <= maxRing; ring++) {
            for (int y = 0; y <= s.height() - 3; y++) {
                for (int x = -ring; x <= ring; x++) {
                    for (int z = -ring; z <= ring; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
                        if (!CaptureVolume.contains(s, x, y, z) || !CaptureVolume.contains(s, x, y + 1, z)) continue;
                        if (solid.at(x, y - 1, z) && !solid.at(x, y, z) && !solid.at(x, y + 1, z)) return new int[]{x, y, z};
                    }
                }
            }
        }
        return new int[]{0, 0, 0};
    }
}
