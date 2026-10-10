package com.jams.relicforge.core.blight.ledger;

import java.util.Set;

/** A risk taken on with a contract for better pay (question 14A): the endless dial the player sets. */
public enum Modifier {
    /** Nothing heals you near the target. */
    NO_HEALING(1.4),
    /** One death and the contract is torn up. */
    ONE_LIFE(1.6),
    /** The Hive always knows where you are near the target: its creatures come for you first. */
    HUNTED(1.3);

    public final double pay;

    Modifier(double pay) {
        this.pay = pay;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static double pay(Set<Modifier> mods) {
        double m = 1;
        for (Modifier x : mods) m *= x.pay;
        return m;
    }

    public static int bits(Set<Modifier> mods) {
        int b = 0;
        for (Modifier x : mods) b |= 1 << x.ordinal();
        return b;
    }

    public static Set<Modifier> of(int bits) {
        Set<Modifier> s = java.util.EnumSet.noneOf(Modifier.class);
        for (Modifier x : values()) if ((bits & (1 << x.ordinal())) != 0) s.add(x);
        return s;
    }
}
