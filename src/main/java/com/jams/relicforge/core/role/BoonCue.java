package com.jams.relicforge.core.role;

/**
 * The visual and sound moments of boons and triggers (phase 3). Each is drawn in the colours of the
 * relic it comes from. On-use cues play once; idle cues are a faint pulse every half second while
 * the boon is on; the trigger cue is a reactive relic going off.
 */
public enum BoonCue {
    // On use.
    DOUBLE_JUMP, DASH, GLIDE, CLING, KICK, EVADE, THORNS, BLOODTHIRST,
    // Idle (faint, occasional).
    MAGNET, EMBERS, FROST, LANTERN,
    // A reactive relic answering its trigger (which trigger rides along as an index into Triggers.ids()).
    TRIGGER;

    /** Cues the wearer's own client plays at once (the server sends them to everyone else). */
    public boolean predicted() {
        return this == DOUBLE_JUMP || this == DASH || this == GLIDE || this == CLING || this == KICK;
    }

    public static BoonCue of(int ordinal) {
        BoonCue[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : DOUBLE_JUMP;
    }
}
