package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Sigil stones (rf269): rolling them, and the rules for setting them into artifacts. Pure.
 * <ul>
 *   <li><b>Sockets</b>: every artifact has one; Fabled and Mythic pieces have two.</li>
 *   <li><b>Single use</b>: setting a stone uses it up. A piece never carries the same sigil twice: a stone of a sigil
 *       it already has replaces that stone, in its socket (so a better copy is an upgrade). Otherwise, setting one into
 *       a piece whose sockets are full breaks the oldest stone in it.</li>
 *   <li><b>Fit</b>: each sigil names the categories (and kinds) it sets into.</li>
 *   <li><b>Rolls</b>: a stone rolls its sigil (by weight, among those its rank allows), an element if the sigil
 *       names one, where each stat line lands, and its twists ({@link #twists}).</li>
 * </ul>
 */
public final class Sigils {
    private Sigils() {}

    /** Sigil sockets a piece of this rank has. */
    public static int sockets(Rarity r) {
        return r.atLeast(Rarity.FABLED) ? 2 : 1;
    }

    /** Twists a stone of this rank rolls. */
    public static int twists(Rarity r) {
        return switch (r) {
            case COMMON, UNCOMMON -> 0;
            case RARE, FABLED -> 1;
            case MYTHIC -> 2;
        };
    }

    /** The lowest rank a Blighted stone comes in: they only drop in the Annex, and never small. */
    public static final Rarity BLIGHTED_MIN = Rarity.FABLED;

    /** Experience levels the anvil asks to set a stone of this rank. */
    public static int anvilCost(Rarity r) {
        return 5 + 3 * r.ordinal();
    }

    /**
     * What to roll.
     *
     * @param blighted true for Blighted stones only, false for plain ones only
     * @param kind     only sigils that fit this kind (null for any)
     */
    public record Request(Rarity rarity, boolean blighted, ArtifactKind kind) {
        public static Request of(Rarity r) {
            return new Request(r, false, null);
        }

        public static Request blighted(Rarity r) {
            return new Request(r.atLeast(BLIGHTED_MIN) ? r : BLIGHTED_MIN, true, null);
        }

        public Request kind(ArtifactKind k) {
            return new Request(rarity, blighted, k);
        }
    }

    /** The sigils a request can roll, in id order. */
    public static List<SigilDef> candidates(ArtifactPool pool, Request req) {
        List<SigilDef> out = new ArrayList<>();
        for (SigilDef d : pool.sigils()) {
            if (d.blighted() != req.blighted() || !req.rarity().atLeast(d.minRarity()) || d.weight() <= 0) continue;
            if (req.kind() != null && !d.fits(req.kind())) continue;
            out.add(d);
        }
        return out;
    }

    public static Optional<SigilGenome> generate(ArtifactPool pool, long seed, Request req) {
        List<SigilDef> open = candidates(pool, req);
        if (open.isEmpty()) return Optional.empty();
        SeededRandom root = new SeededRandom(seed);
        SigilDef def = root.fork("sigil").pickWeighted(open, SigilDef::weight);
        if (def == null) return Optional.empty();
        return Optional.of(roll(def, seed, req.rarity()));
    }

    /** A stone of one sigil at a rank (commands, tests and loot that names one). */
    public static SigilGenome roll(SigilDef def, long seed, Rarity rarity) {
        SeededRandom root = new SeededRandom(seed);
        String element = def.elemental() ? root.fork("element").pick(com.jams.relicforge.core.element.ElementBook.all()) : "";
        SeededRandom rr = root.fork("rolls");
        List<Double> rolls = rolls(rr, def.stats().size());
        List<SigilGenome.Twist> twists = new ArrayList<>();
        List<SigilDef.Twist> open = new ArrayList<>(def.twists());
        SeededRandom tr = root.fork("twists");
        for (int i = twists(rarity); i > 0 && !open.isEmpty(); i--) {
            SigilDef.Twist t = tr.pickWeighted(open, SigilDef.Twist::weight);
            if (t == null) break;
            open.remove(t);
            twists.add(new SigilGenome.Twist(t.id(), rolls(tr, t.stats().size())));
        }
        return new SigilGenome(seed, def.id(), rarity, element, rolls, twists);
    }

    private static List<Double> rolls(SeededRandom r, int n) {
        List<Double> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(Math.round(r.nextDouble() * 1000) / 1000.0);
        return out;
    }

    /** Why a stone can't be set into a piece, or null when it can. */
    public static String refusal(ArtifactGenome piece, SigilGenome stone, ArtifactPool pool) {
        SigilDef def = pool.sigil(stone.id()).orElse(null);
        if (def == null) return "unknown";
        if (!def.fits(piece.kind())) return "fit";
        return null;
    }

    /**
     * The piece with the stone set in it (replacing a stone of the same sigil in place, else breaking the oldest when
     * its sockets are full); empty if it can't be.
     */
    public static Optional<ArtifactGenome> embed(ArtifactGenome piece, SigilGenome stone, ArtifactPool pool) {
        if (refusal(piece, stone, pool) != null) return Optional.empty();
        List<SigilGenome> set = new ArrayList<>(piece.sigils());
        int same = same(set, stone);
        if (same >= 0) {
            set.set(same, stone);
            return Optional.of(piece.withSigils(set));
        }
        while (set.size() >= sockets(piece.rarity())) set.remove(0);
        set.add(stone);
        return Optional.of(piece.withSigils(set));
    }

    /** The stone that breaks when this one goes in, if any. */
    public static Optional<SigilGenome> displaced(ArtifactGenome piece, SigilGenome stone) {
        int same = same(piece.sigils(), stone);
        if (same >= 0) return Optional.of(piece.sigils().get(same));
        return piece.sigils().size() >= sockets(piece.rarity()) ? Optional.of(piece.sigils().get(0)) : Optional.empty();
    }

    private static int same(List<SigilGenome> set, SigilGenome stone) {
        for (int i = 0; i < set.size(); i++) if (set.get(i).id().equals(stone.id())) return i;
        return -1;
    }
}
