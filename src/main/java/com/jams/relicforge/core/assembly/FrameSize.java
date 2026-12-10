package com.jams.relicforge.core.assembly;

import java.util.Locale;

/**
 * Assemblies Q22 A: a Lockwork frame is one family in three sizes, and the gun type comes from its parts. The size sets
 * the mount every slot takes, the strain budget and how the piece is carried. Bellows, Drive and Tool frames are always
 * {@link #STANDARD}.
 */
public enum FrameSize {
    COMPACT(Mount.LIGHT, -1), STANDARD(Mount.STANDARD, 0), HEAVY(Mount.HEAVY, 1);

    public final Mount mount;
    /** What this size adds to the rank's strain budget. */
    public final int budget;

    FrameSize(Mount mount, int budget) {
        this.mount = mount;
        this.budget = budget;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static FrameSize byId(String id) {
        for (FrameSize s : values()) if (s.id().equals(id)) return s;
        return null;
    }
}
