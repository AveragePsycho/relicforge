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
    SEAL(10, 3, 0, 2),

    // Errands (rf234): the Ledger's work away from the Blight; see Errands. Their strain is a difficulty.
    /** Bring the Ledger a relic it asks for (used on the board or the Warden; the relic is given up). */
    COMMISSION(10, 3, 1, 0, true),
    /** Raise a relic to a level at the Spatial Core. */
    TEMPER(8, 4, 0, 0, true),
    /** Forge a relic of a rarity or better. */
    FORGE(6, 3, 0, 0, true),
    /** Forge an artifact of a kind at a quality or better. */
    ARMOURER(6, 3, 0, 0, true),
    /** Bring the Ledger an artifact made from a material (given up). */
    REQUISITION(8, 3, 1, 0, true),
    /** Walk a Backrooms level: visit some of its regions. */
    CHART(6, 3, 0, 0, true),
    /** Reach one of the Backrooms' deeper levels. */
    DESCEND(8, 3, 1, 0, true),
    /** Leave the Backrooms through an EXIT door. */
    WAY_OUT(6, 2, 0, 0, true),
    /** Kill Facsimiles in the Backrooms, or a Mutant Facsimile. */
    CULL(6, 3, 0, 0, true),
    /** Take the focus relic out of a wild rune trap with an awl. */
    DISARM(8, 3, 0, 1, true),
    /** Reach a structure: a stronghold, a fortress, an ancient city... */
    DELVE(8, 3, 1, 0, true),
    /** Kill elite relic bearers. */
    BOUNTY(8, 3, 1, 0, true),
    /** Brew a draught of a rarity or better (or of a kind). */
    BREW(5, 2, 0, 0, true),
    /** Read the gauges on three different Mains in the Plenum (Nether expansion step 3). */
    GAUGES(6, 3, 0, 0, true),
    /** Break the Blight's plating off the Plenum's Mains. */
    SALVAGE(8, 3, 0, 1, true),
    /** Cut a root: break the Heart of a Nether Hive an overworld Hive draws on. */
    ROOT_CUT(16, 6, 1, 2, true),
    /** Bring the Ledger Strand fibre from the Interstice (handed in at the board; Nether/End step 7). */
    FIBRE(6, 3, 0, 0, true),
    /** Cut the Blight's plating clean on one named Strand in the Interstice (posted while it stands). */
    PLATING(12, 4, 1, 1, true);

    /** Base Renown, Assimilation XP in hundreds, relics, ichor. */
    public final int renown, xp, relics, ichor;
    /** An errand: not about the Blight, and it stands in a book for {@link Errands#LIFE} once taken. */
    public final boolean errand;

    QuestKind(int renown, int xp, int relics, int ichor) {
        this(renown, xp, relics, ichor, false);
    }

    QuestKind(int renown, int xp, int relics, int ichor, boolean errand) {
        this.renown = renown;
        this.xp = xp;
        this.relics = relics;
        this.ichor = ichor;
        this.errand = errand;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
