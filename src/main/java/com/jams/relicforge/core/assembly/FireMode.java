package com.jams.relicforge.core.assembly;

import java.util.Locale;

/** Assemblies: how a lock cycles (Q22 A, "Lock"). */
public enum FireMode {
    /** One shot a click. */
    SEMI,
    /** One shot, then rack (Shift + right click) before the next. */
    BOLT,
    /** One shot, then pump; the lock works itself after a short pause. */
    PUMP,
    /** A burst of shots a click. */
    BURST,
    /** Fires while held. */
    AUTO,
    /** Spins up while held, then fires very fast. */
    ROTARY,
    /** A held stream (sprayers, beams). */
    HELD;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether holding the fire button keeps firing. */
    public boolean held() {
        return this == AUTO || this == ROTARY || this == HELD;
    }

    /** The modes a selector (B) cycles through on this lock: a burst or auto lock can also fire single shots. */
    public FireMode[] selectable() {
        return switch (this) {
            case BURST -> new FireMode[]{BURST, SEMI};
            case AUTO -> new FireMode[]{AUTO, BURST, SEMI};
            default -> new FireMode[]{this};
        };
    }
}
