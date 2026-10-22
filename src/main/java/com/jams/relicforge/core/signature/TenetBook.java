package com.jams.relicforge.core.signature;

import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The profile changes a loadout's tenets make (rf119), as a {@link RuleBook} the Spatial Core adds to
 * its stat and artifact books: a bond's gift to its own relic (or, bound, to the relics it counts), a
 * legacy's growth in its relic's damage, cost, cooldown or boon, and a kept vow's thrift and celerity
 * for every relic. Pure, so it can be tested; the bearer's own changes (a vow's might, a legacy's
 * vigour...) are applied in play.
 */
public final class TenetBook {
    private TenetBook() {}

    /**
     * One equipped relic.
     * @param tally   its legacy's deeds so far (0 for none)
     * @param vowHeld its vow is kept and holding
     * @param ardent  its vow has been kept long enough for the ardent twist
     */
    public record Held(RelicGenome genome, double tally, boolean vowHeld, boolean ardent) {
        public Held(RelicGenome genome) {
            this(genome, 0, false, false);
        }
    }

    /** The tag a scope names one relic by (see {@link com.jams.relicforge.core.compose.RelicTags}). */
    public static String tag(RelicGenome g) {
        return "relic:" + g.seed();
    }

    /** Its tenet, or {@link Tenet#NONE} while it has none or it sleeps. */
    public static Tenet awake(RelicGenome g) {
        Signature s = g.signature();
        return s.hasTenet() && !s.asleep(g.rarity(), g.level()) ? s.tenet() : Tenet.NONE;
    }

    /**
     * @param equipped the relics equipped and switched on
     * @param slots    how many slots the loadout has (a bond counting solitude counts the empty ones)
     */
    public static RuleBook of(List<Held> equipped, int slots) {
        return of(equipped, slots, 0);
    }

    /** As {@link #of(List, int)}, with {@code crew} Crew-mates near the bearer (what a bond counting crew counts). */
    public static RuleBook of(List<Held> equipped, int slots, int crew) {
        List<RelicGenome> genomes = new ArrayList<>();
        for (Held h : equipped) genomes.add(h.genome());
        List<ProfileModifier> mods = new ArrayList<>();
        for (Held h : equipped) {
            RelicGenome g = h.genome();
            Tenet t = awake(g);
            switch (t.kind()) {
                case Tenet.BOND -> {
                    double v = gift(t, count(t, g, genomes, slots, crew));
                    if (v > 0) mods.add(modifier(t.str("gift"), Tenets.GIFT_STAT.get(t.str("gift")), v, bondScope(t, g)));
                }
                case Tenet.LEGACY -> {
                    for (String sfx : List.of("", "2")) {
                        String growth = t.str("growth" + sfx);
                        String stat = Tenets.GROWTH_STAT.get(growth);
                        double v = Tenets.grown(t, h.tally(), sfx);
                        if (stat != null && v > 0) mods.add(modifier(growth, stat, v, Scope.anyOf(tag(g))));
                    }
                }
                case Tenet.VOW -> {
                    if (!h.vowHeld()) break;
                    double boost = h.ardent() && t.twist().equals(Tenets.ARDENT) ? 1 + Tenets.ARDENT_BONUS : 1;
                    for (String sfx : List.of("", "2")) {
                        String reward = t.str("reward" + sfx);
                        double v = t.num("value" + sfx) * boost;
                        if (reward.equals("thrift")) mods.add(modifier(reward, "cost", v, Scope.ALL));
                        if (reward.equals("celerity")) mods.add(modifier(reward, "cooldown", v, Scope.ALL));
                    }
                }
                default -> {}
            }
        }
        return mods.isEmpty() ? RuleBook.EMPTY : new RuleBook(List.of(), mods);
    }

    /** What a bond counts in this loadout (never past its most). */
    public static int count(Tenet t, RelicGenome self, List<RelicGenome> equipped, int slots) {
        return count(t, self, equipped, slots, 0);
    }

    /** As above, with {@code crew} Crew-mates near the bearer. */
    public static int count(Tenet t, RelicGenome self, List<RelicGenome> equipped, int slots, int crew) {
        int n = 0;
        switch (t.str("count")) {
            case "kindred" -> {
                for (RelicGenome o : equipped) {
                    if (o.seed() != self.seed() && o.elements().stream().anyMatch(self.elements()::contains)) n++;
                }
            }
            case "contrast" -> {
                Set<String> others = new HashSet<>();
                for (RelicGenome o : equipped) if (o.seed() != self.seed()) others.addAll(o.elements());
                others.removeAll(self.elements());
                n = others.size();
            }
            case "crew" -> n = Math.max(0, crew);
            case "solitude" -> {
                int held = 0;
                for (RelicGenome o : equipped) if (o.seed() != self.seed()) held++;
                n = Math.max(0, slots - 1 - held);
            }
            default -> {}
        }
        return Math.min(n, (int) t.num("most"));
    }

    /** A bond's gift with {@code count} counted. */
    public static double gift(Tenet t, int count) {
        double most = Math.max(1, t.num("most"));
        return t.num("value") * Math.min(count, most) / most;
    }

    /** A bond's gift goes to its own relic; bound (Mythic), to the relics it counts too. */
    private static Scope bondScope(Tenet t, RelicGenome g) {
        if (!t.twist().equals(Tenets.BOUND)) return Scope.anyOf(tag(g));
        if (!t.str("count").equals("kindred")) return Scope.ALL;
        List<String> tags = new ArrayList<>();
        tags.add(tag(g));
        for (String e : g.elements()) tags.add("element:" + e);
        return Scope.anyOf(tags.toArray(String[]::new));
    }

    private static ProfileModifier modifier(String part, String stat, double v, Scope scope) {
        return ProfileModifier.multiply(stat, Tenets.LOWERING.contains(part) ? Math.max(0, 1 - v) : 1 + v, scope);
    }
}
