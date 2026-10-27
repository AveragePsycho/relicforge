package com.jams.relicforge.core.sundry;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rolls sundries (S2 A, S5 A, S15 A): the ordinary relic generator over the sundry pool, tried again until the roll fits a
 * chassis. Three ways in: a plain roll (loot, a shard batch), pressing a relic (its own ability, re-rolled into the pool)
 * and a set piece. Seeded throughout, so the same seed is the same sundry on every machine.
 */
public final class SundryRoller {
    /** Seeds tried for a roll that fits a chassis before the last is given up on. */
    public static final int TRIES = 32;

    private final AxisPool full;
    private final AxisPool pool;
    private final RelicGenerator generator;
    private final RelicComposer composer;

    /** {@code full} is the live relic pool (what a sundry is cast against), {@code sundries} its sundry pool. */
    public SundryRoller(AxisPool full, AxisPool sundries) {
        this.full = full;
        this.pool = sundries;
        this.generator = new RelicGenerator(sundries);
        this.composer = new RelicComposer(sundries);
    }

    public AxisPool pool() {
        return pool;
    }

    /** A sundry of {@code rarity} from {@code seed}, leaning on {@code affinity} as shards steer a relic. */
    public SundryGenome roll(Rarity rarity, long seed, Set<String> affinity, Quality quality) {
        for (int k = 0; k < TRIES; k++) {
            long s = k == 0 ? seed : Seeds.combine(seed, Seeds.ofString("sundry#" + k));
            RelicGenome g = generator.generate(rarity, s, affinity);
            SundryGenome out = wrap(g, quality, "");
            if (out != null) return out;
        }
        throw new IllegalStateException("no sundry fits at " + rarity.id());
    }

    /**
     * Sundries of {@code relic}'s own ability (S5 A, pressing): built around its first payload the sundry pool has (else
     * its delivery, else its tags as an affinity), at {@code rank}.
     */
    public SundryGenome press(RelicGenome relic, Rarity rank, long seed, Quality quality) {
        AxisEntry around = null;
        for (String p : relic.payloads()) {
            around = pool.get(AxisType.PAYLOAD, p).orElse(null);
            if (around != null && rank.atLeast(around.minRarity())) break;
            around = null;
        }
        if (around == null && !relic.delivery().isEmpty()) {
            around = pool.get(AxisType.DELIVERY, relic.delivery()).filter(e -> rank.atLeast(e.minRarity())).orElse(null);
        }
        Set<String> affinity = Chassis.tags(relic, full);
        affinity.addAll(relic.elements());
        if (around != null) {
            for (int k = 0; k < TRIES; k++) {
                long s = k == 0 ? seed : Seeds.combine(seed, Seeds.ofString("press#" + k));
                SundryGenome out = wrap(generator.generateWith(rank, s, affinity, around), quality, "");
                if (out != null && carries(out.relic(), around)) return out.asMade();
            }
        }
        return roll(rank, seed, affinity, quality).asMade();
    }

    /** A set piece's sundry at {@code rarity} (raised to its least rank if under it). */
    public SundryGenome setPiece(SetPiece sp, Rarity rarity, long seed, Quality quality) {
        Rarity r = rarity.atLeast(sp.minRarity()) ? rarity : sp.minRarity();
        Set<String> tags = new LinkedHashSet<>();
        tags.addAll(composer.tagsOf(AxisType.DELIVERY, List.of(sp.delivery())));
        tags.addAll(composer.tagsOf(AxisType.PAYLOAD, sp.payloads()));
        RelicGenome g = composer.build(seed, r, 1, sp.delivery(), sp.form(), sp.payloads(), sp.motifs(), sp.modifiers(),
                elements(sp, r, seed), tags, List.of(), new SeededRandom(seed).fork("set_piece"), sp.roles(), sp.trigger(), sp.boon());
        int uses = sp.uses() > 0 ? sp.uses() : SundryRules.uses(g, quality, full);
        return new SundryGenome(g, sp.chassis(), uses, quality, sp.id(), false, false);
    }

    /** A set piece without elements of its own takes one the pool rolls, as any relic of its rank would. */
    private List<String> elements(SetPiece sp, Rarity r, long seed) {
        if (!sp.elements().isEmpty()) return sp.elements();
        List<String> out = new ArrayList<>();
        composer.fill(pool.entries(AxisType.ELEMENT), r, new java.util.HashSet<>(), out, 1, new SeededRandom(seed).fork("element"), AxisEntry::weight);
        return out;
    }

    /** The sundry {@code g} makes, or null if it rolled into no chassis. */
    private SundryGenome wrap(RelicGenome g, Quality quality, String setPiece) {
        Chassis c = Chassis.of(g, full);
        if (c == null) return null;
        return new SundryGenome(g, c, SundryRules.uses(g, quality, full), quality, setPiece, false, false);
    }

    private static boolean carries(RelicGenome g, AxisEntry e) {
        return switch (e.axis()) {
            case PAYLOAD -> g.payloads().contains(e.id());
            case DELIVERY -> g.delivery().equals(e.id());
            default -> true;
        };
    }

    /** The affinity a batch's shards give its roll: the three tags most common across them (as ten shards steer a relic). */
    public static Set<String> affinity(Collection<Set<String>> shards) {
        Map<String, Integer> counts = new HashMap<>();
        for (Set<String> s : shards) for (String t : s) counts.merge(t, 1, Integer::sum);
        List<Map.Entry<String, Integer>> ranked = new ArrayList<>(counts.entrySet());
        ranked.sort(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(3, ranked.size()); i++) out.add(ranked.get(i).getKey());
        return out;
    }
}
