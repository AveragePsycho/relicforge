package com.jams.relicforge.client.alchemy;

import java.util.Set;

/** The client's copy of the reagents this player has used in a brew (alchemy.ReagentKnowledge), for the recipe viewer. */
public final class ClientReagents {
    private ClientReagents() {}

    private static volatile Set<String> known = Set.of();

    public static void known(Set<String> reagents) {
        known = Set.copyOf(reagents);
    }

    public static boolean knows(String reagent) {
        return known.contains(reagent);
    }
}
