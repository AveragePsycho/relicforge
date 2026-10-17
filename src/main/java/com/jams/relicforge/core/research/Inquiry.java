package com.jams.relicforge.core.research;

import com.jams.relicforge.core.archivist.PostDoc;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Research (rf398, R2A): a line of inquiry, a theme the Ledger is curious about in one player. Each player holds three,
 * rolled from their own seed; deeds on one score {@link Notability#INQUIRY} more and earn titles twice as often. A line
 * closes when it pays out a Discovery or better, and a new one is rolled that leans toward what the player has already
 * been doing (the tags of their past Findings). The Research page shows them only as a clerk's vague margin notes
 * ("research.relicforge.inquiry.&lt;id&gt;").
 */
public record Inquiry(String id, Set<String> tags) {
    public static final int HELD = 3;

    public static final List<Inquiry> ALL = List.of(
            new Inquiry("unarmoured", Set.of("unarmoured")),
            new Inquiry("drowned", Set.of("drowned", "abyss")),
            new Inquiry("fire", Set.of("fire", "element:fire", "nether")),
            new Inquiry("bare_hands", Set.of("bare_hands")),
            new Inquiry("dark", Set.of("dark")),
            new Inquiry("heights", Set.of("heights")),
            new Inquiry("blight", Set.of("blight")),
            new Inquiry("backrooms", Set.of("backrooms")),
            new Inquiry("beasts", Set.of("animal", "arthropod")),
            new Inquiry("undead", Set.of("undead")),
            new Inquiry("brink", Set.of("brink")),
            new Inquiry("odd_tool", Set.of("odd_tool")),
            new Inquiry("alone", Set.of("solo")),
            new Inquiry("ledger", Set.of("ledger")),
            new Inquiry("deep", Set.of("deep")),
            new Inquiry("wanderer", Set.of("wanderer")),
            new Inquiry("marksman", Set.of("marksman")),
            new Inquiry("hazard", Set.of("hazard")),
            new Inquiry("giants", Set.of("boss")),
            new Inquiry("bare_core", Set.of("bare_core")),
            new Inquiry("crowds", Set.of("outnumbered")),
            new Inquiry("the_end", Set.of("end")));

    /**
     * rf423: the cured Archivist's own lines (post-doctoral, design 7.3), only rolled from a deed done in a cured world
     * ({@link PostDoc#TAG}), and favoured there: it has a lot it wants to know.
     */
    public static final List<Inquiry> POSTDOC = List.of(
            new Inquiry("finished_dish", Set.of(PostDoc.FINISHED_DISH)),
            new Inquiry("dormant", Set.of(PostDoc.DORMANT)),
            new Inquiry("marked", Set.of(PostDoc.MARKED)),
            new Inquiry("tending", Set.of("tamer")));
    static final int POSTDOC_WEIGHT = 60;

    public static Inquiry byId(String id) {
        for (Inquiry i : ALL) if (i.id.equals(id)) return i;
        for (Inquiry i : POSTDOC) if (i.id.equals(id)) return i;
        return null;
    }

    /** Whether {@code id} is one of the cured Archivist's own lines. */
    public static boolean postdoc(String id) {
        for (Inquiry i : POSTDOC) if (i.id.equals(id)) return true;
        return false;
    }

    public boolean matches(Set<String> deedTags) {
        for (String t : tags) if (deedTags.contains(t)) return true;
        return false;
    }

    public String langKey() {
        return "research.relicforge.inquiry." + id;
    }

    /**
     * A new line, not one of {@code held} (or just closed): weighted toward the tags of past Findings ({@code history},
     * tag to count), so a player who plays with fire makes the Ledger curious about fire.
     */
    public static Inquiry roll(SeededRandom r, Set<String> held, Map<String, Integer> history) {
        return roll(r, held, history, false);
    }

    /** As above; {@code cured}: the post-doctoral lines are open too. */
    public static Inquiry roll(SeededRandom r, Set<String> held, Map<String, Integer> history, boolean cured) {
        List<Inquiry> open = new ArrayList<>();
        for (Inquiry i : ALL) if (!held.contains(i.id)) open.add(i);
        if (cured) for (Inquiry i : POSTDOC) if (!held.contains(i.id)) open.add(i);
        return r.pickWeighted(open, i -> {
            int w = POSTDOC.contains(i) ? POSTDOC_WEIGHT : 10;
            for (String t : i.tags) w += 5 * Math.min(20, history.getOrDefault(t, 0));
            return w;
        });
    }

    /** A new player's three: seeded from them alone, no history. */
    public static List<String> first(long seed) {
        SeededRandom r = new SeededRandom(seed).fork("inquiry");
        List<String> out = new ArrayList<>();
        while (out.size() < HELD) {
            Inquiry i = roll(r, Set.copyOf(out), Map.of());
            if (i == null) break;
            out.add(i.id);
        }
        return out;
    }
}
