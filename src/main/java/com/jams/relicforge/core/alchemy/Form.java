package com.jams.relicforge.core.alchemy;

import java.util.Locale;

/**
 * How a brew reaches whoever it works on (rf106). Whatever it touches gets all of it: a draught works on the
 * drinker, a splash on everything in the burst, an oil on whatever the coated weapon strikes.
 */
public enum Form {
    /** Drunk: full stacks at once, the whole duration. */
    DRAUGHT("Draught"),
    /** Thrown: bursts on impact; everything within {@link Brewing#SPLASH_RADIUS} takes it for a third of the time. */
    SPLASH("Splash"),
    /** Coats a melee weapon for a number of blows; each blow lays a stack, like a relic affliction. */
    OIL("Oil");

    public final String title;

    Form(String title) {
        this.title = title;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Form byId(String id) {
        for (Form f : values()) if (f.id().equals(id)) return f;
        return DRAUGHT;
    }
}
