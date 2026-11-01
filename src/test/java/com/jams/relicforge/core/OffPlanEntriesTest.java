package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Strange side step 3: the Off-Plan floors' odd payloads and motifs (RM1-RM16) stay on their origin and explain themselves. */
class OffPlanEntriesTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);

    static final Set<String> PAYLOADS = Set.of("redact", "upside_down", "scale_model", "wrong_number", "head_count", "trapdoor",
            "fold_over", "instant_replay");
    static final Set<String> MOTIFS = Set.of("wraparound", "strata", "misfiled", "house_rule", "rerun", "unfinished", "unread", "quorum");

    /** The key each one's explanation must say, where it has one of its own. */
    static final Map<String, String> SAYS = Map.ofEntries(Map.entry("redact", "effect.redact"), Map.entry("upside_down", "effect.fall_up"),
            Map.entry("wrong_number", "effect.wrong_number"), Map.entry("head_count", "effect.head_count"),
            Map.entry("fold_over", "effect.fold_over"), Map.entry("trapdoor", "effect.quicksand"), Map.entry("instant_replay", "effect.cloud"),
            Map.entry("wraparound", "do.wraparound"), Map.entry("strata", "if.depth_above"), Map.entry("misfiled", "do.misfile"),
            Map.entry("house_rule", "do.house_rule"), Map.entry("unread", "do.unread"), Map.entry("quorum", "if.crew_odd"),
            Map.entry("unfinished", "effect.later.stay"));

    @Test
    void allSixteenCarryTheOffPlanOrigin() {
        Set<String> payloads = new TreeSet<>(), motifs = new TreeSet<>();
        for (AxisEntry e : FloorStock.entries(pool, FloorStock.OFF_PLAN)) {
            assertEquals(Provenance.OFF_PLAN, e.origin());
            (e.axis() == AxisType.PAYLOAD ? payloads : motifs).add(e.id());
        }
        assertEquals(new TreeSet<>(PAYLOADS), payloads);
        assertEquals(new TreeSet<>(MOTIFS), motifs);
        assertFalse(FloorStock.all().contains(FloorStock.OFF_PLAN), "no Backrooms level's stock");
        assertNull(FloorStock.ofOrigin(Provenance.OFF_PLAN));
        for (AxisEntry e : FloorStock.entries(pool, FloorStock.OFF_PLAN)) {
            for (var fx : e.effects()) assertTrue(Primitives.known(fx.type()), fx.type());
            for (MotifRule r : e.rules()) {
                for (var a : r.actions()) assertTrue(Primitives.known(a.type()), a.type());
                for (String k : r.conditions().keySet()) assertTrue(Conditions.KEYS.contains(k), k);
            }
        }
    }

    @Test
    void theyNeverRollOnAnOrdinaryRelic() {
        for (long s = 1; s <= 400; s++) {
            RelicGenome g = gen.generate(Rarity.values()[(int) (s % Rarity.values().length)], s, Set.of());
            for (String p : g.payloads()) assertFalse(PAYLOADS.contains(p), "seed " + s + " " + p);
            for (String m : g.motifs()) assertFalse(MOTIFS.contains(m), "seed " + s + " " + m);
        }
    }

    @Test
    void anOffPlanRelicCarriesOne() {
        int carried = 0;
        for (long s = 1; s <= 60; s++) {
            RelicGenome g = gen.generate(Rarity.UNCOMMON, s, Set.of(), Provenance.OFF_PLAN);
            if (Provenance.originsOf(g, pool).contains(Provenance.OFF_PLAN)) carried++;
        }
        assertTrue(carried >= 55, "an Off-Plan relic is built round its own entries (" + carried + "/60)");
    }

    @Test
    void eachExplainsItself() {
        for (AxisEntry e : FloorStock.entries(pool, FloorStock.OFF_PLAN)) {
            RelicGenome g = null;
            for (long s = 1; s <= 40 && g == null; s++) {
                RelicGenome c = gen.generateWith(Rarity.UNCOMMON, s * 31 + e.id().hashCode(), Set.of(), e);
                if (c.payloads().contains(e.id()) || c.motifs().contains(e.id())) g = c;
            }
            assertNotNull(g, e.id() + " never fits a relic");
            List<PowerExplainer.Line> lines = PowerExplainer.explain(g, pool);
            TestLang.checkLines(lines, e.id());
            String says = SAYS.get(e.id());
            if (says != null) assertTrue(TestLang.flat(lines).contains("explain.relicforge." + says), e.id() + " says " + says);
            TestLang.assertHas("relicforge." + e.axis().id() + "." + e.id());
        }
    }

    /** Strata grow with depth, a Quorum wants an odd count. */
    @Test
    void depthAndQuorumConditions() {
        assertEquals(0, Conditions.depthOf(80));
        assertTrue(Conditions.depthOf(-64) > 3.5);
        AxisEntry strata = pool.require(AxisType.MOTIF, "strata");
        assertEquals(0, held(strata, 0, 1), "nothing at the surface");
        assertEquals(2, held(strata, Conditions.BACKROOMS_DEPTH, 1));
        assertEquals(5, held(strata, Conditions.OFF_PLAN_DEPTH + 20, 1), "B20 and on: every stratum");
        AxisEntry quorum = pool.require(AxisType.MOTIF, "quorum");
        assertEquals(1, held(quorum, 0, 1), "alone is one: odd");
        assertEquals(0, held(quorum, 0, 2));
        assertEquals(1, held(quorum, 0, 3));
    }

    /** How many of {@code e}'s rules hold at {@code depth} with {@code crew} near. */
    private static int held(AxisEntry e, double depth, int crew) {
        Conditions.World w = new Conditions.World() {
            public boolean is(String word) { return false; }
            public boolean inBiome(String idOrTag) { return false; }
            public boolean inDimension(String id) { return false; }
            public double light() { return 15; }
            public double y() { return 64; }
            public double depth() { return depth; }
            public int crewWithin(double radius) { return crew; }
        };
        MotifRule.Situation at = new MotifRule.Situation(0.5, 1, 1, 0, 0, null, null, w);
        return (int) e.rules().stream().filter(r -> r.passes(at)).count();
    }
}
