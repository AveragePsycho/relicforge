package com.jams.relicforge.core.star;

import java.util.Locale;

/**
 * What a constellation's shape makes it do when called (core.rite.StarchartRite): by how many stars it links and
 * whether its line closes on itself. Pure.
 */
public enum Shape {
    /** Two stars: a short leap the way you look. */
    PAIR,
    /** Three, open: a falling star on what you look at. */
    ARROW,
    /** Three, closed: a ward on you and allies near (resistance and absorption). */
    WARD,
    /** Four or more, open, up to five: a road (speed and leaping). */
    ROAD,
    /** Four or more, closed: a crown (night sight and mending, allies near too). */
    CROWN,
    /** Six or more, open: the hunter (falling stars on every foe near). */
    HUNTER;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Shape of(int stars, boolean closed) {
        if (stars <= 2) return PAIR;
        if (stars == 3) return closed ? WARD : ARROW;
        if (closed) return CROWN;
        return stars >= 6 ? HUNTER : ROAD;
    }

    public static Shape byId(String id) {
        for (Shape s : values()) if (s.id().equals(id)) return s;
        return null;
    }
}
