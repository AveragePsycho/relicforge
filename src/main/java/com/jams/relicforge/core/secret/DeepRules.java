package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The deep layer's seals (secrets step 10): where each is answered and what opening it does. Pure.
 * <ul>
 *   <li><b>The Sky Hatch</b> ({@link SealRules.Site#HATCH}): the world wall's stonework up under the build limit, reached
 *   by climbing a stair pillar. Open, the same stonework lets you up through the roof onto the gantry along the wall's
 *   top, and back down.</li>
 *   <li><b>The Breach word</b> ({@link SealRules.Site#BREACH_GATE}): a shut Breach Gate's frame. Until it's cut no key
 *   opens a gate (a world that has already been to the Annex counts it cut).</li>
 *   <li><b>The Archivist's name</b> ({@link SealRules.Site#JOURNAL}): cut on a page of its own journal, crouching, any
 *   time before Act 1. When the fight opens one of the Blight's anchors beyond the wall is already cut.</li>
 *   <li><b>A canon recipe</b> ({@link SealRules.Site#ANVIL}): a Forge Anvil. Open, striking its rhythm on an anvil
 *   readies the striker's next relic to roll the world's canon power ({@link #canon}).</li>
 *   <li><b>The author</b> ({@link SealRules.Site#INDEX}): a specimen case in the Annex's Index. Open, the case holds the
 *   author's effigy (whoever answered it) and leaves the last page.</li>
 * </ul>
 */
public final class DeepRules {
    private DeepRules() {}

    /** How far under the build limit the wall's stonework is the hatch. */
    public static final int HATCH_BELOW = 24;
    /** Slack round the wall's band (blocks). */
    static final int HATCH_SLACK = 2;

    /**
     * Whether a block of the wall at {@code r} blocks from the dome's centre and height {@code y} is the hatch: high up
     * (within {@link #HATCH_BELOW} of {@code maxBuild}) and in the wall's band, a stair pillar's outer face included.
     */
    public static boolean hatch(double r, int radius, int pillarOut, int thick, int y, int maxBuild) {
        return y >= maxBuild - HATCH_BELOW && r >= radius - pillarOut - HATCH_SLACK && r <= radius + thick + HATCH_SLACK;
    }

    /** Whether the Archivist's name can still be cut: before Act 1 opens. */
    public static boolean beforeActOne(Stage s) {
        return s.ordinal() < Stage.OPENING.ordinal();
    }

    /** The anchor already cut when the fight opens, for a world whose name seal is {@code seal}. */
    public static int anchor(int roll, int seal, int anchors) {
        return new SeededRandom(Seeds.combine(Seeds.combine(roll, seal), 0x4E414D45L)).nextInt(anchors);
    }

    /**
     * The world's canon power for a canon seal: one of {@code payloads} (the ones any relic can roll), the same pick for
     * the same roll and seal however the list is ordered. Null for none.
     */
    @Nullable
    public static String canon(List<String> payloads, int roll, int seal) {
        if (payloads.isEmpty()) return null;
        List<String> sorted = new ArrayList<>(payloads);
        Collections.sort(sorted);
        return new SeededRandom(Seeds.combine(Seeds.combine(roll, seal), 0x43414E4FL)).pick(sorted);
    }

    /** Variants searched for a canon relic; they start past the table's three candidates. */
    public static final int CANON_TRIES = 400, CANON_FIRST = 3;

    /** The last page's lines (lang keys {@code item.relicforge.torn_page.last.1..N}). */
    public static final int LAST_LINES = 6;
}
