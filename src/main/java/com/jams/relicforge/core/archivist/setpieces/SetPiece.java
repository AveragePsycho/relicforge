package com.jams.relicforge.core.archivist.setpieces;

/**
 * Act 3's set pieces, fought in order by the whole server together (blight/archivist-finale-design.md Act 3, Jams F8 A):
 * the Reach, the Rim, the Falling Sky, the Wheels and the Heart.
 */
public enum SetPiece {
    /** A blighted arm drags a trench; hold its wrist while the others break the seams up its length. */
    REACH,
    /** It tries to lift the dome off: hold the rim at the stair Pillars while the rest clear what climbs the wall. */
    RIM,
    /** Its ring of taken ground falls as meteors: catch them and throw them into the pinned blighted limbs. */
    FALLING_SKY,
    /** Up into its body: each ring an arena, the Blight growing across it, sealed eyes to open. */
    WHEELS,
    /** The Blight's root, where the sun was: break it down and finish it with the Recall. */
    HEART;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The next one, or null after the Heart. */
    public SetPiece next() {
        return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null;
    }

    public static SetPiece byId(String id) {
        for (SetPiece p : values()) if (p.id().equals(id) || p.name().equalsIgnoreCase(id)) return p;
        return null;
    }
}
