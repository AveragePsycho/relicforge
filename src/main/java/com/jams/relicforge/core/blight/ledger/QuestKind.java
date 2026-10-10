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
    UNMAKE(90, 30, 3, 10),
    /** Get someone's villager, horse or pet out of the cocoon the Hive wrapped it in, alive (rf231). */
    RESCUE(8, 2, 0, 1),
    /** Reach the things a player dropped when they died in a Hold (rf231). */
    RECOVER(6, 2, 0, 1),
    /** Kill the named quarry that roams a Hive's territory; it moves on between visits (rf231). */
    HUNT(14, 5, 1, 2),
    /** Hold a village the Hive is coming for through the night: three waves at nightfall (rf231). */
    HOLD_LINE(16, 5, 1, 2),
    /** Close a Hive's Heart with a rune seal (a sealed flask): it stops spreading for days (rf231). */
    SEAL(10, 3, 0, 2);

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
