package com.jams.relicforge.core.transmute;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The price of a forbidden circle (Mythic Transmutation): human transmutation always takes something back. Each
 * forbidden circle a relic learns takes one part of its bearer for as long as the relic sits in their core: an arm
 * (they swing slower), a leg (they walk slower) or their heart (less health). Which part goes first is the relic's
 * own (its seed); the panel says which before you agree.
 *
 * @param amount the attribute it takes: a share of attack speed or movement speed, or hearts of max health
 */
public enum Toll {
    ARM(0.15),
    LEG(0.10),
    HEART(2);

    public final double amount;

    Toll(double amount) {
        this.amount = amount;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Toll> byId(String id) {
        for (Toll t : values()) if (t.id().equals(id)) return Optional.of(t);
        return Optional.empty();
    }

    /** The order a relic with {@code seed} takes its parts in. */
    public static List<Toll> order(long seed) {
        List<Toll> out = new ArrayList<>(List.of(values()));
        int shift = (int) Math.floorMod(seed ^ (seed >>> 29), out.size());
        java.util.Collections.rotate(out, shift);
        return out;
    }
}
