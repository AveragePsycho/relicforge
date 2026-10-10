package com.jams.relicforge.core.blight.ledger;

/**
 * What a Ledger contract asks (part 2 section 5, part 3 section 9): every one points at a real Hive, Hold, Spire or
 * Crucible standing in the world now. The numbers are the base pay; {@link Pay} scales them by strain and risk.
 */
public enum QuestKind {
    /** Walk a Hold's first floor (every room), or come within sight of a Spire: the rumour that starts an arc. */
    SURVEY(4, 1, 0, 0),
    /** Thin a Hive before it digs in: kill its creatures in its territory. */
    PURGE(6, 2, 0, 1),
    /** Cut the Knots on a Hold's floors. */
    CUT(12, 4, 1, 2),
    /** Kill a Hold's Sovereign (on the board once its Knots are cut). */
    DETHRONE(30, 10, 2, 4),
    /** Cut a Spire's lit veins on the surface before its Crucible opens (each one lowers its Hegemon by 5). */
    SEVER(8, 3, 0, 1),
    /** Watch a Crucible's Hegemon take shape from its threshold, unseen: its class and plan go in the Ledger. */
    WITNESS(10, 3, 0, 1),
    /** Kill a Hegemon: the end of the deepest arcs. */
    UNMAKE(90, 30, 3, 10);

    /** Base Renown, Assimilation XP in hundreds, relics, ichor. */
    public final int renown, xp, relics, ichor;

    QuestKind(int renown, int xp, int relics, int ichor) {
        this.renown = renown;
        this.xp = xp;
        this.relics = relics;
        this.ichor = ichor;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
