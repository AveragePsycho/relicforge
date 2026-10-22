package com.jams.relicforge.client.guide;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The named alloys this player has made (rf489, from AlloyBookPacket): the Smith's Guide writes in their pages. */
public final class FoundAlloys {
    private static final Set<String> FOUND = ConcurrentHashMap.newKeySet();

    private FoundAlloys() {}

    public static void set(List<String> alloys) {
        FOUND.clear();
        FOUND.addAll(alloys);
    }

    public static boolean has(String alloy) {
        return FOUND.contains(alloy);
    }
}
