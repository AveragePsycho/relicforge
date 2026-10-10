package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.List;

/**
 * What a Hive learns of a player (the Works design section 6 "Printed copies", rf219): where they walked, where they
 * mined and where they stood, in order, so that a copy printed later can do the same. Positions are packed block
 * positions; the game samples a player now and then and adds each block they break.
 */
public final class Pattern {
    /** What a copy does at a point: walks through it, mines there, stands there a while. */
    public static final byte WALK = 0, MINE = 1, STAND = 2;
    /** The most points it keeps (the oldest go first). */
    public static final int KEEP = 48;
    /** Ticks a copy spends mining or standing at a point. */
    public static final int MINE_FOR = 60, STAND_FOR = 100;

    private final List<Long> points = new ArrayList<>();
    private final List<Byte> flags = new ArrayList<>();

    /** Where the player is now: the same block as the last sample makes that point somewhere they stood. */
    public void sample(long pos) {
        int n = points.size();
        if (n > 0 && points.get(n - 1) == pos) {
            if (flags.get(n - 1) == WALK) flags.set(n - 1, STAND);
            return;
        }
        add(pos, WALK);
    }

    /** A block they broke. */
    public void mined(long pos) {
        int n = points.size();
        if (n > 0 && points.get(n - 1) == pos && flags.get(n - 1) == MINE) return;
        add(pos, MINE);
    }

    private void add(long pos, byte flag) {
        points.add(pos);
        flags.add(flag);
        while (points.size() > KEEP) {
            points.remove(0);
            flags.remove(0);
        }
    }

    public int size() {
        return points.size();
    }

    public long[] points() {
        return points.stream().mapToLong(Long::longValue).toArray();
    }

    public byte[] flags() {
        byte[] f = new byte[flags.size()];
        for (int i = 0; i < f.length; i++) f[i] = flags.get(i);
        return f;
    }

    /** How long a copy stays at a point with this flag. */
    public static int dwell(byte flag) {
        return flag == MINE ? MINE_FOR : flag == STAND ? STAND_FOR : 0;
    }
}
