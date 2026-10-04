package com.jams.relicforge.core.cast;

public enum CastMode {
    /** Press once: pay, fire, cool down. */
    INSTANT,
    /** Hold the cast key: pays per second while held (beams). */
    CHANNEL,
    /** Press to switch on, press again to switch off: pays per second while on (auras, orbits, domains). */
    TOGGLE
}
