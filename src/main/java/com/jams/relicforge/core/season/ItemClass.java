package com.jams.relicforge.core.season;

import java.util.Locale;

/** What a Relicforge item is, as a season wipe sorts it: each falls under one {@link WipeSection}. */
public enum ItemClass {
    RELIC(WipeSection.RELICS),
    /** An emblem holding relics: goes with the relics, ranked by its best member. */
    EMBLEM(WipeSection.RELICS),
    ARTIFACT(WipeSection.ARTIFACTS),
    SHARD(WipeSection.MATERIALS),
    MATERIAL(WipeSection.MATERIALS);

    public final WipeSection section;

    ItemClass(WipeSection section) {
        this.section = section;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ItemClass byId(String id) {
        for (ItemClass c : values()) if (c.id().equals(id.toLowerCase(Locale.ROOT))) return c;
        return null;
    }
}
