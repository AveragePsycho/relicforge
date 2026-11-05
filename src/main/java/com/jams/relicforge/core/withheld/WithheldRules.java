package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The rules of the Withheld Index (design "How the lock works", Jams 2026-11-05: all A, 10 B). Pure.
 * <ul>
 *   <li><b>Withheld.</b> A suite's entries carry its origin and weigh 0 everywhere (core.axis.Provenance).</li>
 *   <li><b>Struck lines</b> (Q3 A). About one in {@link #STRUCK_IN} relics of Rare or better that drop in a Vault's
 *       dimension while its suite is withheld carry one of its payloads or motifs blacked out: the entry is kept on the
 *       stack, off the relic, so it does nothing (and fuses, ranks and casts as if it weren't there). When the suite is
 *       filed, every struck line in the world goes back onto its relic the next time its owner carries it.</li>
 *   <li><b>Filed</b> (Q1 A, Q2 A). Opening a Vault's Index Cabinet files its suite for the whole world: from then on its
 *       entries roll at their own weight on relics that drop in its dimension, or are forged from one carrying them.</li>
 *   <li><b>Index Cards</b> (Q7 A). One per player per Vault, from the cabinet's drawer: struck on a Forge Anvil, the next
 *       relic forged there is built round one of the suite's entries.</li>
 *   <li><b>Guardians</b> (Q10 B). Each Vault's guardian comes back once an in-game week has passed since it fell, so a
 *       player who joins late still meets it.</li>
 * </ul>
 */
public final class WithheldRules {
    private WithheldRules() {}

    /** One relic in this many (Rare or better, in a withheld suite's dimension) drops with a struck line. */
    public static final int STRUCK_IN = 60;
    /** The lowest rank a struck line drops on. */
    public static final Rarity STRUCK_RANK = Rarity.RARE;
    /** Ticks a fallen guardian stays down: an in-game week. */
    public static final long GUARDIAN_DOWN = 7L * 24000L;

    /** Whether a drop of {@code rarity} may carry a struck line (rolled at {@link #STRUCK_IN}). */
    public static boolean struckRank(Rarity rarity) {
        return rarity.atLeast(STRUCK_RANK);
    }

    /** Whether a guardian that fell at {@code downAt} (0: never) is back by {@code now}. */
    public static boolean guardianBack(long downAt, long now) {
        return downAt <= 0 || now - downAt >= GUARDIAN_DOWN;
    }

    /** A suite's entries on one axis, in pool order. */
    public static List<AxisEntry> entries(AxisPool pool, Suite s, AxisType axis) {
        List<AxisEntry> out = new ArrayList<>();
        String o = s.origin();
        for (AxisEntry e : pool.entries(axis)) if (o.equals(e.origin())) out.add(e);
        return out;
    }

    /** A suite's entries on every axis a relic rolls (deliveries, payloads, motifs, modifiers), in pool order. */
    public static List<AxisEntry> all(AxisPool pool, Suite s) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisType a : new AxisType[] {AxisType.DELIVERY, AxisType.PAYLOAD, AxisType.MOTIF, AxisType.MODIFIER}) out.addAll(entries(pool, s, a));
        return out;
    }

    /** The entries a struck line may hide at {@code rarity}: the suite's payloads and motifs a relic that rank can carry. */
    public static List<AxisEntry> strikable(AxisPool pool, Suite s, Rarity rarity) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisType a : new AxisType[] {AxisType.PAYLOAD, AxisType.MOTIF})
            for (AxisEntry e : entries(pool, s, a)) if (rarity.atLeast(e.minRarity()) && e.weight() > 0) out.add(e);
        return out;
    }

    /**
     * The entries an Index Card can build a relic round at {@code rarity}: every one of the suite a relic that rank can
     * carry (the cornerstone only from its own rank up).
     */
    public static List<AxisEntry> carded(AxisPool pool, Suite s, Rarity rarity) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisType a : new AxisType[] {AxisType.DELIVERY, AxisType.PAYLOAD, AxisType.MOTIF})
            for (AxisEntry e : entries(pool, s, a)) if (rarity.atLeast(e.minRarity()) && e.weight() > 0) out.add(e);
        return out;
    }

    /** The origins of the filed suites whose entries drop in dimension {@code dim}. */
    public static Set<String> filedOrigins(Set<Suite> filed, String dim, @Nullable String backroomsLevel) {
        Set<String> out = new TreeSet<>();
        for (Suite s : filed) if (homeAt(s, dim, backroomsLevel)) out.add(s.origin());
        return out;
    }

    /**
     * Whether {@code dim} is a suite's home, where its struck lines and filed entries drop. The Renovation's and the
     * Drawer's suites live in the Backrooms (any of its levels) and the Off-Plan floors.
     */
    public static boolean homeAt(Suite s, String dim, @Nullable String backroomsLevel) {
        if (!s.home.isEmpty()) return s.home.equals(dim);
        return switch (s) {
            case CONFISCATION -> backroomsLevel != null && java.util.Arrays.asList(com.jams.relicforge.core.secret.Word.LEVEL_IDS).contains(backroomsLevel);
            case EXTRUDE -> dim.equals("relicforge:off_plan");
            default -> false;
        };
    }

    /** Which list a struck entry goes back onto. */
    public enum Slot { PAYLOAD, MOTIF }

    /** A struck line kept on a stack: the suite, the entry and the list it came off. */
    public record Struck(Suite suite, Slot slot, String entry) {}

    /**
     * {@code g} with {@code entry} taken off it (a struck line), or {@code g} if it doesn't carry it. A relic keeps at
     * least one payload: a struck payload that is its only one is left on (the caller rolls again).
     */
    public static RelicGenome strike(RelicGenome g, Slot slot, String entry) {
        List<String> payloads = new ArrayList<>(g.payloads()), motifs = new ArrayList<>(g.motifs());
        boolean took = slot == Slot.PAYLOAD ? payloads.size() > 1 && payloads.remove(entry) : motifs.remove(entry);
        return took ? g.withEntries(payloads, motifs) : g;
    }

    /** {@code g} with a struck line put back on (filed): on the end of its list, unless it carries it already. */
    public static RelicGenome restore(RelicGenome g, Slot slot, String entry) {
        List<String> payloads = new ArrayList<>(g.payloads()), motifs = new ArrayList<>(g.motifs());
        List<String> into = slot == Slot.PAYLOAD ? payloads : motifs;
        if (into.contains(entry)) return g;
        into.add(entry);
        return g.withEntries(payloads, motifs);
    }

    /** A struck line's black bar: as long as the entry's id, so copies of one line match across relics. */
    public static int barLength(String entry) {
        return Math.max(4, Math.min(16, entry.length()));
    }
}
