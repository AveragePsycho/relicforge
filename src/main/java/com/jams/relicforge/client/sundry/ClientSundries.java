package com.jams.relicforge.client.sundry;

import java.util.Set;

/** The client's side of sundries: the kinds this player has seen used (S7 A), for tooltips. */
public final class ClientSundries {
    private ClientSundries() {}

    private static volatile Set<String> known = Set.of();

    public static void known(Set<String> kinds) {
        known = Set.copyOf(kinds);
    }

    public static boolean knows(String kind) {
        return known.contains(kind);
    }
}
