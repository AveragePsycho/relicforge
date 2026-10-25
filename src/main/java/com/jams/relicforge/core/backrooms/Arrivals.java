package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.List;

/**
 * Where on a level someone arriving at random lands (polish audit 2026-10-25 P8, Q10 A): near someone already on the
 * level, out of their sight ({@link #NEAR_MIN} to {@link #NEAR_MAX} regions from them), or with nobody there near the
 * level's middle (within {@link #MIDDLE} regions, as far out as its passage doors pair); now and then
 * ({@link #FAR_CHANCE}) anywhere at all, for the lost-and-alone feel. So a party that falls in one after another, or a
 * friend who joins later, can find each other, and the server keeps fewer far-apart rings of chunks loaded.
 */
public final class Arrivals {
    private Arrivals() {}

    /** The chance an arrival lands anywhere on the level (the old scatter). */
    public static final double FAR_CHANCE = 0.10;
    /** Regions from an occupant an arrival near them lands, at least and at most. */
    public static final int NEAR_MIN = 2, NEAR_MAX = 6;
    /** Regions from the level's middle an arrival with nobody there lands within (backrooms.BackroomsPassages REACH). */
    public static final int MIDDLE = 6;

    /** Where an arrival is looked for: round (x, z), up to {@code reach} blocks out each way. */
    public record Area(int x, int z, int reach) {}

    /**
     * The area to arrive in on a level with {@code span}-block regions, {@code occupants} the {x, z} of everyone already
     * there; null for anywhere (the level's own scatter).
     */
    public static Area pick(long salt, int span, List<int[]> occupants) {
        SeededRandom r = new SeededRandom(Seeds.combine(salt, 0x4152524956L)).fork("arrivals");
        if (r.chance(FAR_CHANCE)) return null;
        if (occupants.isEmpty()) return new Area(0, 0, MIDDLE * span);
        int[] o = occupants.get(r.nextInt(occupants.size()));
        double angle = r.nextDouble() * Math.PI * 2;
        double dist = r.nextDouble(NEAR_MIN * span, NEAR_MAX * span);
        int x = o[0] + (int) Math.round(Math.cos(angle) * dist), z = o[1] + (int) Math.round(Math.sin(angle) * dist);
        return new Area(x, z, span / 2);
    }
}
