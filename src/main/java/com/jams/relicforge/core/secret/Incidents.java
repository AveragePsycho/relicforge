package com.jams.relicforge.core.secret;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.jams.relicforge.core.secret.Word.*;

/**
 * The Incidents divider's redactions (secrets step 9): each page, until earned, is blacked out with a line of House
 * Script instead of a bar, a few of the building's words for what happened there. Earned, the page shows its title in
 * plain English beside them, so the binder itself is a Rosetta stone. Pure.
 */
public final class Incidents {
    private Incidents() {}

    /** The words over each page (by advancement name under incidents/). */
    public static final Map<String, Word[]> WORDS = new LinkedHashMap<>();

    static {
        WORDS.put("research_door", new Word[] {OPEN, DOOR, UP});
        WORDS.put("off_plan_door", new Word[] {OPEN, DOOR, DOWN, DOWN});
        WORDS.put("staff_lounge", new Word[] {KNOCK, DOOR, SLEEP});
        WORDS.put("sky_hatch", new Word[] {OPEN, SKY});
        WORDS.put("breach_word", new Word[] {BURN, WALL});
        WORDS.put("archivist_name", new Word[] {NOT, SLEEP});
        WORDS.put("head_weakness", new Word[] {RING, BELL});
        WORDS.put("thin_place", new Word[] {WALL, NOT, WALL});
        WORDS.put("canon_recipe", new Word[] {BURN, FOUR});
        WORDS.put("unwritten_glyphs", new Word[] {NOT, OPEN});
        WORDS.put("named_alloy", new Word[] {BURN, TWO});
        WORDS.put("hidden_brew", new Word[] {WAIT, THREE});
        WORDS.put("the_author", new Word[] {DOOR, NOT, DOOR});
        WORDS.put("hive_cell", new Word[] {OPEN, NOT});
        // The Withheld Index's Vault doors.
        WORDS.put("vault_dome", new Word[] {OPEN, SKY, DOOR});
        WORDS.put("vault_renovation", new Word[] {NOT, WALL, OPEN});
        WORDS.put("vault_blind_main", new Word[] {BURN, DOOR, DOWN});
        WORDS.put("vault_knot", new Word[] {SKY, NOT, SKY});
        WORDS.put("vault_bathysphere", new Word[] {POOL, DOWN, OPEN});
        WORDS.put("vault_line", new Word[] {WAIT, WALL, WAIT});
        WORDS.put("vault_cell_zero", new Word[] {ZERO, DOOR});
        WORDS.put("vault_drawer", new Word[] {OPEN, FLOOR, NOT});
        WORDS.put("release", new Word[] {OPEN, SKY, BURN});
    }

    /** Every page's redaction in this world's script: its words' glyphs. */
    public static Map<String, int[]> glyphs(Script script) {
        Map<String, int[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, Word[]> e : WORDS.entrySet()) {
            int[] g = new int[e.getValue().length];
            for (int i = 0; i < g.length; i++) g[i] = script.glyph(e.getValue()[i]);
            out.put(e.getKey(), g);
        }
        return out;
    }
}
