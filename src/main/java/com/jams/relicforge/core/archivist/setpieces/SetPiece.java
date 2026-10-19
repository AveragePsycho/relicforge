package com.jams.relicforge.core.archivist.setpieces;

/**
 * Act 3's set pieces (inside the Archivist, then the Heart; the older overworld pieces still run from the test command), fought in order by the whole server together (blight/archivist-finale-design.md Act 3, Jams F8 A),
 * reworked after Jams's playtest (blight/archivist-return-rework.md, R1-R10 A): the Fingers, the Wheels and the Heart.
 * The Rim and the Falling Sky are cut from the order (R7A: the Stare phase will fold them in) but still run from the
 * test command.
 */
public enum SetPiece {
    /**
     * Inside it (blight/archivist-inside-design.md, I13A replaces the Fingers, the Wheels, the Rim and the Falling Sky):
     * ride the ground it takes up into ring one, pour the Font into its doors, batteries, spawners and great eyes until
     * the ring's spoke inward opens.
     */
    INSIDE,
    /** One finger at a time drags through the ground: wrestle it, climb its back, sever it at the middle joint. */
    FINGERS,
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

    /** The next one, or null after the Heart (the Rim and the Falling Sky, run by hand, go on to the Wheels). */
    public SetPiece next() {
        return switch (this) {
            case INSIDE -> HEART;
            case FINGERS, RIM, FALLING_SKY -> WHEELS;
            case WHEELS -> HEART;
            case HEART -> null;
        };
    }

    public static SetPiece byId(String id) {
        if ("reach".equalsIgnoreCase(id)) return FINGERS; // saved before the rework
        for (SetPiece p : values()) if (p.id().equals(id) || p.name().equalsIgnoreCase(id)) return p;
        return null;
    }
}
