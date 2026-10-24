package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneDef;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * A grand work's writ (design automation/inscriptions/writs-design.md section 7): several writs bound into one, a folio
 * on each wall of its frame. Writ 0 is the <b>crown</b>, on the keystone's wall: the work's seal, its matter mark and
 * five words, a girdle, and in the girdle the <b>countersign</b> (three beads read off the core: its element, its rank,
 * its trigger as a When word). Every other folio is Tempered-style, six words round the seal (or round an <b>eye</b>, a
 * conduit carved on its middle block), with a <b>bond</b> run out from its ring to the wall's edge. Two words of a
 * Fabled work's writ (three of a Mythic one) are <b>lost</b>: chosen per world from its seed, found on Writ Leaves, on
 * other players' works, or by trial. Pure.
 */
public final class GrandWrits {
    private GrandWrits() {}

    /** One lost word: which writ of the work (0 the crown), which chamber of it, the word this world wants there. */
    public record Lost(int writ, int chamber, String word) {}

    /** When words a relic's trigger is read as, for the countersign; a trigger not named here hashes into the list. */
    private static final Map<String, String> WHEN = Map.ofEntries(
            Map.entry("", "casting"),
            Map.entry("struck", "struck"), Map.entry("block", "struck"),
            Map.entry("kill", "blow"),
            Map.entry("low_health", "wounded"), Map.entry("desperate", "wounded"), Map.entry("last_breath", "wounded"),
            Map.entry("element_hit", "burning"), Map.entry("infernal", "burning"),
            Map.entry("pulsing", "pulse"), Map.entry("echo_chamber", "pulse"),
            Map.entry("proximity_sensor", "sight"), Map.entry("something_in_the_room", "sight"), Map.entry("overwatch", "sight"),
            Map.entry("landing", "pressure"), Map.entry("cratering", "pressure"), Map.entry("dust_settles", "pressure"),
            Map.entry("pressure_gauge", "pressure"),
            Map.entry("sprint_start", "tripwire"), Map.entry("flicker", "tripwire"), Map.entry("substitution", "tripwire"),
            Map.entry("nocturnal", "ward"), Map.entry("dawnbound", "ward"), Map.entry("tidebound", "ward"),
            Map.entry("duellist", "hearing"), Map.entry("opportune", "hearing"), Map.entry("class_dismissed", "hearing"),
            Map.entry("price_check", "hearing"));
    private static final List<String> WHENS = List.of("casting", "struck", "blow", "wounded", "burning", "pulse", "sight", "pressure",
            "tripwire", "ward", "hearing");

    /** How many writs the work's frame carries, the crown counted (0 when the packs give it none). */
    public static int count(ModuleKind kind, WritBook book) {
        WritBook.Grand g = book.grand(kind);
        return g == null ? 0 : 1 + g.folios().size();
    }

    /** How many of its words are lost: two for a Fabled work, three for a Mythic one. */
    public static int lostCount(ModuleKind kind) {
        return kind.grandRank >= 4 ? 3 : 2;
    }

    /** The When word a relic trigger reads as. */
    public static String whenOf(String trigger) {
        String t = trigger == null ? "" : trigger;
        String w = WHEN.get(t);
        return w != null ? w : WHENS.get(Math.floorMod(t.hashCode(), WHENS.size()));
    }

    /**
     * A relic core's countersign: its first element's mark, its rank's mark, its trigger's When word. Null for no
     * relic (the crown can't be whole without one).
     */
    public static List<String> countersign(String element, String rarity, String trigger, WritBook book) {
        String el = element == null ? WritBook.NONE : book.mark("element", element);
        String rank = rarity == null ? null : book.mark("rank", rarity.toLowerCase(Locale.ROOT));
        if (rank == null) rank = book.mark("rank", "mythic");
        return java.util.Arrays.asList(el == null ? WritBook.NONE : el, rank, whenOf(trigger));
    }

    /** The countersign a work with no relic core has in data, or null. */
    public static List<String> countersign(ModuleKind kind, WritBook book) {
        WritBook.Grand g = book.grand(kind);
        return g == null ? null : g.countersign();
    }

    /** This world's lost words for {@code kind}, from the world's seed. Never the matter mark; never twice one chamber. */
    public static List<Lost> lost(ModuleKind kind, long worldSeed, WritBook book) {
        WritBook.Grand g = book.grand(kind);
        List<String> pool = book.chamberWords();
        List<Lost> out = new ArrayList<>();
        if (g == null || pool.size() < 2) return out;
        List<int[]> spots = new ArrayList<>();
        for (int k = 1; k < 6; k++) spots.add(new int[] {0, k});
        for (int f = 0; f < g.folios().size(); f++) for (int k = 0; k < 6; k++) spots.add(new int[] {f + 1, k});
        Random rnd = new Random(worldSeed * 31 + kind.id.hashCode());
        for (int i = 0; i < lostCount(kind) && !spots.isEmpty(); i++) {
            int[] at = spots.remove(rnd.nextInt(spots.size()));
            String was = word(g, at[0], at[1]), now;
            do now = pool.get(rnd.nextInt(pool.size()));
            while (now.equals(was));
            out.add(new Lost(at[0], at[1], now));
        }
        return out;
    }

    /** The data's word for writ {@code writ}'s chamber {@code chamber} (the crown's 0 is its matter mark, not in data). */
    private static String word(WritBook.Grand g, int writ, int chamber) {
        if (writ == 0) return chamber == 0 ? null : g.crown().get(chamber - 1);
        return g.folios().get(writ - 1).get(chamber);
    }

    /** What writ {@code writ}'s chambers must hold in this world, clockwise from the top. */
    public static List<String> words(ModuleKind kind, int writ, int tier, List<Lost> lost, WritBook book) {
        WritBook.Grand g = book.grand(kind);
        List<String> out = new ArrayList<>();
        if (g == null || writ < 0 || writ > g.folios().size()) return out;
        for (int k = 0; k < 6; k++) out.add(writ == 0 && k == 0 ? book.mark("matter", WritBook.TIERS.get(Math.max(0, Math.min(2, tier)))) : word(g, writ, k));
        for (Lost l : lost) if (l.writ() == writ) out.set(l.chamber(), l.word());
        return out;
    }

    /**
     * What writ {@code writ} of a grand work must say: the crown (0) a girdled writ of its matter and five words with the
     * countersign as its beads (null countersign: none can be right); every other folio six words, bound to its wall's
     * edge, round the seal or, on an {@code eye}, round its middle block.
     */
    public static Writs.Spec spec(ModuleKind kind, int writ, int tier, boolean eye, List<String> countersign, List<Lost> lost, WritBook book,
                                  RuneBook runes) {
        RuneDef seal = Writs.seal(kind, runes);
        String shape = seal == null ? "" : seal.shape();
        List<String> words = words(kind, writ, tier, lost, book);
        if (writ == 0) {
            List<String> beads = countersign != null && countersign.stream().allMatch(java.util.Objects::nonNull) ? countersign : List.of("?", "?", "?");
            return new Writs.Spec(shape, 2, words, -1, false, beads, false);
        }
        return new Writs.Spec(shape, 1, words, -1, eye, null, true);
    }
}
