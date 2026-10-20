package com.jams.relicforge.core.archivist.inside.layout;

/**
 * What a block of a district's walking layer is, in a seeded {@link DistrictLayout}: open floor, something you can't
 * cross, or one of a ring's obstacles (blight/archivist-inside-design.md G3A). An obstacle that is solved with Font,
 * movement or a fight counts as walkable; one that only a bridge or a detour gets you past does not.
 */
public enum Ground {
    /** Nothing to stand on (open air over a lower floor, the dark under the band). */
    VOID(false),
    /** Tissue, plate or a bulkhead: never crossed. */
    WALL(false),
    /** Plain floor (the only ground an organ is set on). */
    FLOOR(true),
    /** A bulkhead's iris door. */
    DOOR(true),

    // ring one, the flesh ring
    /** A sphincter gate: opens and shuts on the Heart's beat. */
    GATE(true),
    /** A crust wall: burnt through by pouring Font. */
    CRUST(true),
    /** A vein canal: its current carries you on, or holds you back. */
    CANAL(true),
    /** A canal running against you (holds you back). */
    CANAL_BACK(true),
    /** A cyst: bursts into cells as you pass. */
    CYST(true),
    /** A scar pit: drop in, climb out. */
    PIT(true),
    /** A rift, open to the dark. */
    RIFT(false),
    /** A rift's light bridge (stands while a battery either side is lit). */
    BRIDGE(true),

    // ring two, the Stacks
    /** A shelf (the maze's walls). */
    SHELF(false),
    /** A gallery's rail over the drop. */
    RAIL(false),
    /** A maze section that reshelves on the Page-turn (its shelves slide). */
    RESHELF(true),
    /** A collapsed gallery, or a book lift's shaft. */
    HOLE(false),
    /** A catalogue lock: opens when the index stones are lit in the margin notes' order. */
    LOCK(true),
    /** Leaning stacks that fall as you pass. */
    STACKFALL(true),
    /** A reading room's floor: noise wakes Censors. */
    READING(true),
    /** A shelf pulled out across a gap to make a bridge. */
    PULL(true),

    // ring three, the Scriptorium
    /** The drop between pages, down to ring two. */
    GAP(false),
    /** A quill shaft laid across a gap. */
    SHAFT(true),
    /** Ink rising in a page's gutter. */
    INK(true),
    /** A blotted word: the page erased, nothing to stand on. */
    BLOT(false),
    /** A quill's stem standing in a thicket. */
    STEM(false),
    /** The thicket's undergrowth of fallen quills (slow, cut through). */
    THICKET(true),
    /** A wax wall. */
    WAX(false),
    /** A seal standing as a gate in a wax wall: poured into, it opens. */
    SEAL_GATE(true),
    /** A page that folds up into a wall or a ramp on a timer. */
    FOLD(true),
    /** The crease a folding page hinges on. */
    CREASE(true);

    public final boolean walk;

    Ground(boolean walk) {
        this.walk = walk;
    }

    static final Ground[] VALUES = values();
}
