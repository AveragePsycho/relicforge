package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Helpers the axis, rule and spec tests share. */
final class RulesFixture {
    private static Map<String, RelicGenome> demos;

    private RulesFixture() {}

    /** Why a payload carrying just {@code fx} would be refused at load, or null. */
    static String problem(EffectSpec fx) {
        return AxisJson.problem(new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx),
                List.of(), ""));
    }

    /** A growing number: {"base": 4, "per_tier": 1...}, in the order given. */
    static Map<String, Object> grow(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Datapack files (path to text) as the mod's own namespace. */
    static List<PoolLoader.RawFile> raw(Map<String, String> files) {
        List<PoolLoader.RawFile> out = new ArrayList<>();
        files.forEach((path, text) -> out.add(new PoolLoader.RawFile("relicforge", path, text)));
        return out;
    }

    /** The demo relic of that id (core.explain.DemoRelics), built once against the shipped pool. */
    static synchronized RelicGenome demo(String id) {
        if (demos == null) {
            demos = new LinkedHashMap<>();
            for (DemoRelics.Demo d : DemoRelics.all(DefaultAxisPool.create())) demos.put(d.id(), d.genome());
        }
        RelicGenome g = demos.get(id);
        if (g == null) throw new AssertionError("no demo " + id);
        return g;
    }

    /** One row of a validation table: what was checked, why it was refused (null if it wasn't), and whether it should pass. */
    record Case(Object input, String problem, boolean valid) {}

    static Case ok(EffectSpec fx) {
        return new Case(fx, problem(fx), true);
    }

    static Case bad(EffectSpec fx) {
        return new Case(fx, problem(fx), false);
    }

    static Case ok(Object input, String problem) {
        return new Case(input, problem, true);
    }

    static Case bad(Object input, String problem) {
        return new Case(input, problem, false);
    }

    /** Fails naming every row whose verdict is wrong. */
    static void assertCases(List<Case> cases) {
        StringBuilder wrong = new StringBuilder();
        for (Case c : cases) {
            if ((c.problem() == null) == c.valid()) continue;
            wrong.append("\n  ").append(c.valid() ? "refused: " : "allowed: ").append(c.input());
            if (c.problem() != null) wrong.append(" (").append(c.problem()).append(')');
        }
        assertEquals("", wrong.toString());
    }
}
