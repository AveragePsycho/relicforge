package com.jams.relicforge.core.assembly;

import java.util.Locale;

/**
 * Assemblies: the hand gesture that seats a part at the bench. Thread, press and pin seat components (design doc,
 * "Seating a part"); peen, wind, buckle and set seat a forged piece's fittings ("One bench for every forged piece").
 */
public enum Gesture {
    /** Circle the mouse a turn and a half; too fast cross-threads. */
    THREAD,
    /** Hold and let go as the part bottoms out. */
    PRESS,
    /** Tap when the holes line up as the part rocks. */
    PIN,
    /** Tap the hammer on the glowing spot (a pommel or rivet). */
    PEEN,
    /** Circle the mouse to wind (a wrap or a haft binding). */
    WIND,
    /** Drag the strap through its buckle and let go at the notch. */
    BUCKLE,
    /** Press the stone into its bezel and hold still. */
    SET;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
