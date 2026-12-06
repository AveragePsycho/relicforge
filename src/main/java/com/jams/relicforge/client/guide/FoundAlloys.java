package com.jams.relicforge.client.guide;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The named alloys this player has made (rf490, from AlloyBookPacket): the Smith's Guide writes in their pages. */
public final class FoundAlloys {
    private static final Set<String> FOUND = ConcurrentHashMap.newKeySet();

    private FoundAlloys() {}

    /** Told when the set changes (the recipe viewer adds the newly made alloys' rows); no viewer types here. */
    private static volatile Runnable listener = () -> {};

    public static void set(List<String> alloys) {
        FOUND.clear();
        FOUND.addAll(alloys);
        listener.run();
    }

    public static void listen(Runnable r) {
        listener = r == null ? () -> {} : r;
    }

    public static Set<String> all() {
        return Set.copyOf(FOUND);
    }

    public static boolean has(String alloy) {
        return FOUND.contains(alloy);
    }
}
