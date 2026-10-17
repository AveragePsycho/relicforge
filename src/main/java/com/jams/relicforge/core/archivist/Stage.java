package com.jams.relicforge.core.archivist;

/**
 * Where a world stands in the Archivist's finale (blight/archivist-finale-design.md). One per world, kept by
 * {@code archivist.ArchivistState} on the overworld and mirrored to clients ({@link ArchivistClient}). Stages only go
 * forward in play; {@code /relicforge archivist stage} jumps for testing.
 */
public enum Stage {
    /** The gate isn't met: not every Department Head, the Dragon and an Annex Hegemon. */
    DORMANT,
    /** The gate is met; the Ledger wants a Hegemon Kernel sent upstairs. Nothing happens until one is. */
    GATED,
    /** A Kernel went up: the Archivist's journal surfaces on the Ledger board, the world glitches more and more. */
    PRELUDE,
    /** Act 1 (and Act 2 once the wall cracks): the sky is smashed open, ground taken, the Backrooms bleed in. */
    OPENING,
    /** Act 3: the players are back with the means; the set pieces and the Recall. */
    RETURN,
    /** It's beaten. The world stays scarred and the sky open until the Godbox is used. */
    AFTERMATH,
    /** The Godbox was used: the fight's damage undone, the Archivist cured. */
    CURED;

    public boolean atLeast(Stage s) {
        return ordinal() >= s.ordinal();
    }

    /** Whether the fight itself is on (the sky open with the Archivist in it, still blighted). */
    public boolean fighting() {
        return this == OPENING || this == RETURN;
    }

    /** Whether the sky stays open over the world (the fight, and after it until the Godbox). */
    public boolean skyOpen() {
        return this == OPENING || this == RETURN || this == AFTERMATH;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Stage byId(String id) {
        for (Stage s : values()) if (s.id().equals(id)) return s;
        return null;
    }
}
