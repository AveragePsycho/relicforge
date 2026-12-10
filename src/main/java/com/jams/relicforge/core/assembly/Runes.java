package com.jams.relicforge.core.assembly;

import java.util.List;
import java.util.Set;

/**
 * Assemblies Q4 A: the awling runes that mean something on a component (design doc, rune table). A rune means one thing
 * everywhere: Kindle is fire whether it's in an array or a chamber. Runes outside this list don't take in a groove.
 */
public final class Runes {
    private Runes() {}

    public static final Set<String> COMPONENT = Set.of("kindle", "chill", "surge", "bolt", "extend", "widen", "fork",
            "repeat", "sustain", "delay", "latch", "pull", "push", "nearest", "muffle", "sight", "mend", "sift",
            "enemies", "monsters", "undead", "players");

    /** Target runes: on a source they filter who the payload lands on (ally safety still applies on top). */
    public static final Set<String> TARGETS = Set.of("enemies", "monsters", "undead", "players");

    /** Pairs that strain more on touching parts (or the same part). */
    public static final List<Set<String>> OPPOSED = List.of(Set.of("kindle", "chill"), Set.of("pull", "push"));

    public static boolean takes(String rune) {
        return COMPONENT.contains(rune);
    }

    public static boolean opposed(String a, String b) {
        for (Set<String> p : OPPOSED) if (!a.equals(b) && p.contains(a) && p.contains(b)) return true;
        return false;
    }

    /** Grooves a component gets by its mold grade (Crude 1, Tempered 2, Resonant 3); scavenged parts have one. */
    public static int grooves(int grade, boolean scavenged) {
        return scavenged ? 1 : Math.max(1, Math.min(3, grade + 1));
    }
}
