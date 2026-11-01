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

    /** How many canon powers a canon seal's book holds (Jams 2026-11-01: more than one a world). */
    public static final int CANON_POWERS = 6;

    /** One page of a canon book: the rhythm struck on an anvil (blows 1 light .. 3 heavy) and the power it brings. */
    public record Canon(int[] blows, String payload) {}

    /**
     * A canon seal's book: its first page is the seal's own rhythm ({@code first}) and the power {@link #canon} always
     * gave it; the rest are rhythms of {@link FactKind#FORGE_BLOWS_MIN} to {@link FactKind#FORGE_BLOWS_MAX} blows, each its
     * own, with powers of their own. Each canon relic forged shows the next page's rhythm (DeepSeals), so the book is
     * read a page at a time. Fewer pages if there are fewer powers. Stable for a roll and seal however {@code payloads}
     * is ordered.
     */
    public static List<Canon> canonBook(List<String> payloads, int roll, int seal, int[] first) {
        List<Canon> out = new ArrayList<>();
        String head = canon(payloads, roll, seal);
        if (head == null) return out;
        out.add(new Canon(first.clone(), head));
        List<String> rest = new ArrayList<>(payloads);
        Collections.sort(rest);
        rest.remove(head);
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(roll, seal), 0x424F4F4BL));
        while (out.size() < CANON_POWERS && !rest.isEmpty()) {
            String power = rest.remove(r.nextInt(rest.size()));
            int[] blows;
            do {
                blows = new int[FactKind.FORGE_BLOWS_MIN + r.nextInt(FactKind.FORGE_BLOWS_MAX - FactKind.FORGE_BLOWS_MIN + 1)];
                for (int i = 0; i < blows.length; i++) blows[i] = 1 + r.nextInt(3);
            } while (page(out, blows) >= 0);
            out.add(new Canon(blows, power));
        }
        return out;
    }

    /** The page of {@code book} struck by {@code blows}, or -1. */
    public static int page(List<Canon> book, int[] blows) {
        for (int i = 0; i < book.size(); i++) if (java.util.Arrays.equals(book.get(i).blows(), blows)) return i;
        return -1;
    }

    /** Variants searched for a canon relic; they start past the table's three candidates. */
    public static final int CANON_TRIES = 400, CANON_FIRST = 3;

    /**
     * Picks for a recipe from digits: digit {@code d} names the {@code d}-th id of {@code ids} in name order (counting from
     * one, round again past the end); a repeat takes the next one along, so every pick is different.
     */
    public static List<String> picks(int[] digits, List<String> ids) {
        List<String> sorted = new ArrayList<>(ids);
        Collections.sort(sorted);
        List<String> out = new ArrayList<>();
        if (sorted.isEmpty()) return out;
        for (int d : digits) {
            int i = Math.floorMod(d - 1, sorted.size());
            for (int t = 0; t < sorted.size() && out.contains(sorted.get(i)); t++) i = (i + 1) % sorted.size();
            if (!out.contains(sorted.get(i))) out.add(sorted.get(i));
        }
        return out;
    }

    /** Whether {@code want} appears in {@code made} in its order (other things may come between). */
    public static boolean inOrder(List<String> made, List<String> want) {
        int i = 0;
        for (String m : made) if (i < want.size() && m.equals(want.get(i))) i++;
        return !want.isEmpty() && i == want.size();
    }

    /** The last page's lines (lang keys {@code item.relicforge.torn_page.last.1..N}). */
    public static final int LAST_LINES = 6;
}
