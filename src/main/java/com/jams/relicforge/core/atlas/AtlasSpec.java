package com.jams.relicforge.core.atlas;

import com.jams.relicforge.core.rite.Rite;

import java.util.ArrayList;
import java.util.List;

/**
 * An Atlas rite's numbers, read from its {@link Rite} (core.rite.AtlasRite composes them).
 *
 * @param marks        landmarks the map holds before any exploring
 * @param stormSeconds how long a storm called onto a mark rages
 * @param stormRadius  how far from the mark its bolts fall
 * @param stormShare   each bolt's share of the relic's damage, to what stands near where it falls
 * @param trapMinutes  how long a trap set on a mark waits
 * @param trapShare    a trap's bite, as a share of the relic's damage
 * @param fold         folding the map to step onto a mark (Fabled)
 * @param redraw       redrawing the land round a mark (Mythic)
 * @param fineNib      the fine_nib modifier: two more marks, wider storms, traps nobody sees
 */
public record AtlasSpec(int marks, int stormSeconds, double stormRadius, double stormShare, int trapMinutes, double trapShare,
                        boolean fold, boolean redraw, boolean fineNib) {
    /** Exploring adds a mark per this many regions charted, up to {@link #EXPLORED_MARKS} more. */
    public static final int REGIONS_PER_MARK = 48, EXPLORED_MARKS = 4;
    /** A charted region's side, in blocks (a 4 by 4 chunk square). */
    public static final int REGION = 64;
    /** A trap bites what comes this close to its mark, and roots it this many seconds. */
    public static final double TRAP_REACH = 2.5;
    public static final int TRAP_ROOT_SECONDS = 3;
    /** A bolt hurts what stands this near where it falls. */
    public static final double BOLT_REACH = 2.5;
    /** Redrawing reaches this far round a mark, and this high above and below it. */
    public static final int REDRAW_RADIUS = 6, REDRAW_HEIGHT = 6, RAISE_HEIGHT = 4;
    /** A creature the charted payload marks stays on the map this long (seconds) unless the payload says otherwise. */
    public static final int CHARTED_SECONDS = 30;
    /** Inking a mark looks this far for where you're pointing. */
    public static final double INK_REACH = 64;

    public static AtlasSpec of(Rite rite) {
        return new AtlasSpec(rite.integer("marks", 3), rite.integer("storm_seconds", 6), rite.num("storm_radius", 4),
                rite.num("storm_share", 0.5), rite.integer("trap_minutes", 10), rite.num("trap_share", 1.5), rite.flag("fold"),
                rite.flag("redraw"), rite.flag("fine_nib"));
    }

    /** Marks the map holds with {@code charted} regions explored. */
    public int capacity(int charted) {
        return marks + Math.min(EXPLORED_MARKS, Math.max(0, charted) / REGIONS_PER_MARK);
    }

    /** The orders it can give a mark, in the order the page lists them. */
    public List<String> orders() {
        List<String> out = new ArrayList<>(List.of(AtlasMap.STORM, AtlasMap.TRAP));
        if (fold) out.add(AtlasMap.FOLD);
        if (redraw) {
            out.add(AtlasMap.LEVEL);
            out.add(AtlasMap.RAISE);
        }
        return out;
    }

    /** Which orders a charted creature can be given (it's no place: no trap or redrawing). */
    public List<String> creatureOrders() {
        List<String> out = new ArrayList<>(List.of(AtlasMap.STORM));
        if (fold) out.add(AtlasMap.FOLD);
        return out;
    }
}
