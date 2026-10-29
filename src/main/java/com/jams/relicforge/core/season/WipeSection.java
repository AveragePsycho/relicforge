package com.jams.relicforge.core.season;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * The parts of a player's Relicforge progress a season wipe can take (season/soft-wipe design, Jams all A). Blocks,
 * builds, vanilla items and vanilla XP are never one of them.
 */
public enum WipeSection {
    /** Assimilation XP and level, spent points, peak level, boss first-kills. */
    LEVEL,
    /** New Leaf pages, Path, Echoes, the Margin web, the Hunted. */
    LEAF,
    /** Relics in reach (the Core, the Pocket, carried, Owed, offered) and what hangs off them. */
    RELICS,
    /** Artifacts in reach. */
    ARTIFACTS,
    /** Shards, emblems' blanks, boss materials, Regalia, Cinders, flasks, blueprints, writ leaves, the Pocket's size. */
    MATERIALS,
    /** Research dossier, findings, titles. */
    RESEARCH,
    /** Ledger book (Renown, contracts, masks), quarry and errands, the mid-game spine. */
    LEDGER,
    /** Cornerstone and rite states kept on the player (Covenant, Patron, Fortune, Seals, Phoenix and the rest). */
    RITES,
    /** What a player has learned: discoveries, alloy book, brews, sundries seen, glyphs cut, journal pages. */
    KNOWLEDGE,
    /** Backrooms Overtime and habits, Lost Belongings, PvP notice and grievances. */
    BACKROOMS,
    /** Only advancements in the relicforge namespace. */
    ADVANCEMENTS;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static WipeSection byId(String id) {
        for (WipeSection s : values()) if (s.id().equals(id.toLowerCase(Locale.ROOT))) return s;
        return null;
    }

    public static Set<WipeSection> all() {
        return EnumSet.allOf(WipeSection.class);
    }
}
