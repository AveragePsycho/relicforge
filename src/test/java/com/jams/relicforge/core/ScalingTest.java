package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Scaling;
import com.jams.relicforge.core.compose.Scaling.Scale;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf239: numbers that grow with rarity and level ({"base", "per_tier", "per_level", "min", "max"}). */
class ScalingTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static Map<String, Object> grow(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void aGrowingNumberIsWorkedOutByTierAndLevel() {
        Map<String, Object> m = grow("base", 4, "per_tier", 1, "per_level", 0.1, "max", 9);
        assertEquals(4, Scaling.value(m, Scale.BASE), 1e-9);
        assertEquals(6, Scaling.value(m, new Scale(2, 1)), 1e-9, "Rare: two tiers up");
        assertEquals(6, Scaling.value(m, new Scale(0, 21)), 1e-9, "level 21: twenty levels up");
        assertEquals(9, Scaling.value(m, new Scale(4, 60)), 1e-9, "held at its max");
        assertEquals(1, Scaling.value(grow("base", 3, "per_tier", -1, "min", 1), new Scale(4, 1)), 1e-9, "shrinks, held at its min");
    }

    @Test
    void effectsAndTheirChildrenResolveAndUnresolvedReadsAreTheBase() {
        EffectSpec e = EffectSpec.of("area", "radius", grow("base", 3, "per_tier", 1),
                "effects", List.of(EffectSpec.of("root", "seconds", grow("base", 2, "per_level", 0.05))));
        assertEquals(3, e.num("radius", 0), "not worked out yet: its base");
        assertTrue(Scaling.any(e));
        EffectSpec r = Scaling.resolve(e, new Scale(4, 41));
        assertEquals(7, r.num("radius", 0), 1e-9);
        assertEquals(4, r.children().get(0).num("seconds", 0), 1e-9, "a child grows too");
        assertFalse(Scaling.any(r));
        EffectSpec plain = EffectSpec.of("root", "seconds", 3);
        assertSame(plain, Scaling.resolve(plain, new Scale(4, 60)), "nothing to grow: the same effect");
        assertEquals(Map.of(), Scaling.byLevel(e));
        assertEquals(Map.of("seconds", 0.05), Scaling.byLevel(e.children().get(0)));
        MotifRule rule = MotifRule.of("hit", Map.of(), EffectSpec.of("hit_power", "multiplier", grow("base", 1.3, "per_level", 0.01)));
        assertEquals(1.5, Scaling.resolve(rule, new Scale(0, 21)).actions().get(0).num("multiplier", 0), 1e-9);
        List<MotifRule> rules = List.of(MotifRule.of("kill", Map.of(), EffectSpec.of("refund", "share", 0.5)));
        assertSame(rules, Scaling.resolveRules(rules, new Scale(3, 10)));
    }

    @Test
    void malformedOrOutOfRangeGrowthIsRefused() {
        assertNotNull(Scaling.problem(EffectSpec.of("root", "seconds", grow("per_tier", 1))), "needs a base");
        assertNotNull(Scaling.problem(EffectSpec.of("root", "seconds", grow("base", 1, "per_rank", 1))), "a typo");
        assertNotNull(Scaling.problem(EffectSpec.of("root", "seconds", grow("base", 1, "min", 5, "max", 2))));
        assertNull(Scaling.problem(EffectSpec.of("root", "seconds", grow("base", 1, "per_tier", 1))));
        // The primitive's own limits hold at every rarity and level: images is 1 to 5.
        AxisEntry tooMany = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(),
                List.of(EffectSpec.of("images", "count", grow("base", 2, "per_tier", 1), "seconds", 10, "target", "self")), List.of(), "");
        String p = AxisJson.problem(tooMany);
        assertNotNull(p, "6 images at Mythic");
        assertTrue(p.contains("tier 4"), p);
        AxisEntry capped = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(),
                List.of(EffectSpec.of("images", "count", grow("base", 2, "per_tier", 1, "max", 5), "seconds", 10, "target", "self")), List.of(), "");
        assertNull(AxisJson.problem(capped));
        for (AxisType axis : AxisType.values()) for (AxisEntry e : pool.entries(axis)) assertNull(AxisJson.problem(e), e.id());
    }

    @Test
    void growingNumbersSurviveTheDatapackRoundTrip() {
        AxisEntry e = pool.require(AxisType.PAYLOAD, "mirror_image");
        Map<String, Object> written = AxisJson.write(e, 0);
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "mirror_image", Json.parseObject(Json.write(written)));
        EffectSpec fx = back.effects().get(0);
        assertTrue(Scaling.scaled(fx.params().get("count")));
        assertEquals(3, Scaling.resolve(fx, new Scale(Rarity.RARE.ordinal(), 1)).integer("count", 0));
        assertEquals(4, Scaling.resolve(fx, new Scale(Rarity.MYTHIC.ordinal(), 1)).integer("count", 0));
    }

    @Test
    void ruleNumbersGrowWithTheCastersLevel() {
        RelicGenome wrath = demo("wrathful");
        double low = EffectProfile.of(wrath, pool, com.jams.relicforge.core.compose.RuleBook.EMPTY, 1).actions("hit", "hit_power").get(0).num("multiplier", 0);
        double high = EffectProfile.of(wrath, pool, com.jams.relicforge.core.compose.RuleBook.EMPTY, 30).actions("hit", "hit_power").get(0).num("multiplier", 0);
        assertEquals(1.3, low, 1e-9);
        assertEquals(1.3 + 29 * 0.004, high, 1e-9);
    }

    @Test
    void theExplanationShowsNumbersAtTheRelicsRarityAndTheHoldersLevel() {
        RelicGenome sight = demo("hunters_sight");
        String rare = String.valueOf(28 + 4 * sight.rarity().ordinal());
        assertTrue(args(PowerExplainer.explain(sight, pool)).contains(rare), args(PowerExplainer.explain(sight, pool)).toString());
        List<PowerExplainer.Line> respite = PowerExplainer.explain(demo("respite"), pool, 30);
        assertTrue(respite.stream().anyMatch(l -> l.key().equals("explain.relicforge.scale.grows")), "says it grows with level");
        assertNotEquals(args(PowerExplainer.explain(demo("respite"), pool, 1)), args(respite), "shown at the holder's level");
    }

    /** rf252: a number that grows with rank says so, the way level growth does. */
    @Test
    void rankGrowthGetsALine() {
        List<PowerExplainer.Line> sight = PowerExplainer.explain(demo("hunters_sight"), pool);
        assertTrue(sight.stream().anyMatch(l -> l.key().equals("explain.relicforge.scale.ranks")), "says it grows with rank");
        List<PowerExplainer.Line> respite = PowerExplainer.explain(demo("respite"), pool, 30);
        assertFalse(respite.stream().anyMatch(l -> l.key().equals("explain.relicforge.scale.ranks")), "respite grows only with level");
    }

    private RelicGenome demo(String id) {
        for (DemoRelics.Demo d : DemoRelics.all(pool)) if (d.id().equals(id)) return d.genome();
        throw new AssertionError(id);
    }

    private static List<String> args(List<PowerExplainer.Line> lines) {
        List<String> out = new java.util.ArrayList<>();
        for (PowerExplainer.Line l : lines) for (Object a : l.args()) collect(a, out);
        return out;
    }

    private static void collect(Object a, List<String> out) {
        if (a instanceof PowerExplainer.Key k) for (Object b : k.args()) collect(b, out);
        else out.add(String.valueOf(a));
    }
}
