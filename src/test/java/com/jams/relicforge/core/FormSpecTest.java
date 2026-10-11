package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.conjure.FormSpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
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

/** rf242: forms written as data (core.conjure.FormSpec): made like a built-in form, with their own numbers and trick. */
class FormSpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void settingsSurviveTheDatapackRoundTrip() {
        for (String id : List.of("nodachi", "war_fan", "hatchet", "caltrops", "earthsplitter", "kusarigama", "sai", "cestus",
                "throwing_knives", "shuriken", "bear_trap", "minefield")) {
            AxisEntry e = pool.require(AxisType.FORM, id);
            assertFalse(e.conjure().isEmpty(), id);
            AxisEntry back = AxisJson.read(AxisType.FORM, id, Json.parseObject(Json.write(AxisJson.write(e, 0))));
            assertEquals(e.conjure().like(), back.conjure().like(), id);
            assertEquals(e.conjure().trick(), back.conjure().trick(), id);
            assertEquals(e.conjure().sound(), back.conjure().sound(), id);
            assertEquals(e.conjure().spin(), back.conjure().spin(), id);
            for (int tier = 0; tier <= 4; tier++) {
                for (String n : FormSpec.NUMBERS) assertEquals(e.conjure().num(n, tier, -1), back.conjure().num(n, tier, -1), 1e-9, id + " " + n);
            }
            assertNull(AxisJson.problem(back), id);
        }
        assertFalse(AxisJson.write(pool.require(AxisType.FORM, "katana"), 0).containsKey("settings"), "a built-in form needs none");
    }

    @Test
    void aWeaponIsMadeLikeAnotherWithItsOwnNumbersAndTrick() {
        RelicGenome g = demo("nodachi");
        ConjuredSpec s = ConjuredSpec.of(g, pool);
        int tier = g.rarity().ordinal();
        assertEquals("katana", s.form(), "its item, model and handling");
        assertEquals("cleave", s.trick());
        assertEquals(7 + tier, s.weaponDamage(), 1e-9);
        assertEquals(1.1, s.attackSpeed(), 1e-9);
        assertEquals(0.75, s.reachBonus(), 1e-9);
        assertEquals(Math.min(0.9, 0.4 * 1.6 / 1.1), s.hitIntensity(), 1e-9, "slower, so more of the relic per hit");
        // A built-in weapon is as it was.
        ConjuredSpec katana = ConjuredSpec.of(demo("katana"), pool);
        assertEquals("draw_cut", katana.trick());
        assertEquals(ConjuredSpec.baseDamage("katana") + demo("katana").rarity().ordinal(), katana.weaponDamage(), 1e-9);
        assertFalse(FormSpec.own(pool, "katana"));
        assertTrue(FormSpec.own(pool, "nodachi"));
    }

    @Test
    void throwablesAndTrapsTakeTheirCountsAndShares() {
        RelicGenome h = demo("hatchet");
        ConjuredSpec hatchet = ConjuredSpec.of(h, pool);
        assertEquals(ConjuredSpec.Kind.THROWABLE, hatchet.kind());
        assertEquals("javelin", hatchet.form());
        assertEquals(4 + h.rarity().ordinal(), hatchet.charges(), "grows with rarity");
        assertEquals(0.45, hatchet.hitIntensity(), 1e-9);
        assertEquals("none", hatchet.trick());
        // It flies like the javelin it's made like.
        assertEquals(ProjectileSpec.of(demo("javelin"), pool).look(), ProjectileSpec.of(h, pool).look());
        RelicGenome c = demo("caltrops");
        ConjuredSpec caltrops = ConjuredSpec.of(c, pool);
        assertEquals(ConjuredSpec.Kind.TRAP, caltrops.kind());
        assertEquals(4, caltrops.charges());
        assertEquals((int) Math.round(1200 * DeliveryRules.durationScale(c)), caltrops.lifetimeTicks());
    }

    @Test
    void badSettingsAreRefused() {
        assertNotNull(problem("x", Set.of("wielded"), Map.of()), "a new form needs settings");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("damage", 5)), "and like");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "warhammer")), "not a built-in form");
        assertNotNull(problem("x", Set.of("placed"), Map.of("like", "katana")), "a katana needs a wielded delivery");
        assertNotNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "trick", "cleave")), "only melee weapons have tricks");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "bow", "trick", "cleave")), "a bow handles its own way");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "trick", "explode")));
        assertNotNull(problem("x", Set.of("placed"), Map.of("like", "glyph", "damage", 4)), "damage is for weapons");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "charges", 3)), "weapons don't run out");
        assertNotNull(problem("x", Set.of("orbiting"), Map.of("like", "blades", "share", 0.5)), "orbits take like alone");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "speed", grow("base", 1, "per_level", 0.1))), "not level");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "damage", grow("base", 12, "per_tier", 3))), "24 at Mythic");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "hilt", 2)), "a typo");
        assertNull(problem("x", Set.of("orbiting"), Map.of("like", "shards")));
        assertNull(problem("katana", Set.of("wielded"), Map.of("trick", "reap", "damage", 6)), "a built-in form may change itself");
        for (AxisEntry e : pool.entries(AxisType.FORM)) assertNull(AxisJson.problem(e), e.id());
    }

    @Test
    void theExplanationNamesWhatItsMadeLikeAndItsTrick() {
        List<PowerExplainer.Line> lines = PowerExplainer.explain(demo("nodachi"), pool);
        assertTrue(lines.stream().anyMatch(l -> l.key().equals("explain.relicforge.form.like") && l.args().get(0).equals("Nodachi")));
        assertTrue(lines.stream().anyMatch(l -> l.key().equals("explain.relicforge.form.trick.cleave")));
        assertTrue(lines.stream().noneMatch(l -> l.key().equals("explain.relicforge.form.katana")), "not the katana's draw cut");
        List<PowerExplainer.Line> hatchet = PowerExplainer.explain(demo("hatchet"), pool);
        assertTrue(hatchet.stream().anyMatch(l -> l.key().equals("explain.relicforge.form.javelin")), "thrown like a javelin");
    }

    @Test
    void rf252FormsHaveTheirOwnLookSoundAndTricks() {
        for (String id : List.of("nodachi", "war_fan", "hatchet", "caltrops", "earthsplitter", "kusarigama", "sai", "cestus",
                "throwing_knives", "shuriken", "bear_trap", "minefield")) {
            assertEquals("relicforge:item/conjured_form/" + id, FormSpec.modelOf(pool, id), id);
            assertEquals("relicforge:form." + id, FormSpec.soundOf(pool, id), id);
            assertNotNull(ConjuredSpec.of(demo(id), pool), id);
        }
        assertEquals("", FormSpec.modelOf(pool, "katana"), "a built-in form keeps its item's model");
        assertEquals("tumble", FormSpec.spinOf(pool, "hatchet"));
        assertEquals("flat", FormSpec.spinOf(pool, "shuriken"));
        assertEquals("none", FormSpec.spinOf(pool, "javelin"));
        assertEquals("hook", ConjuredSpec.of(demo("kusarigama"), pool).trick());
        assertEquals("pin", ConjuredSpec.of(demo("sai"), pool).trick());
        assertEquals("crush", ConjuredSpec.of(demo("cestus"), pool).trick());
        assertEquals("rift", ConjuredSpec.of(demo("earthsplitter"), pool).trick());
        assertEquals("hobble", ConjuredSpec.of(demo("caltrops"), pool).trick(), "a trap's trick");
        assertEquals("jaws", ConjuredSpec.of(demo("bear_trap"), pool).trick());
        assertEquals("none", ConjuredSpec.of(demo("glyph"), pool).trick(), "a built-in trap has none");
        // The thrown ones fly their own way: the hatchet glances on, three knives a throw, the star bounces twice.
        assertEquals(1, ProjectileSpec.of(demo("hatchet"), pool).bounces());
        assertEquals(3, ProjectileSpec.of(demo("throwing_knives"), pool).count());
        assertEquals(ProjectileSpec.Look.DISC, ProjectileSpec.of(demo("shuriken"), pool).look());
        assertEquals(2, ProjectileSpec.of(demo("shuriken"), pool).bounces());
        for (String id : List.of("hatchet", "throwing_knives", "shuriken")) {
            assertTrue(pool.require(AxisType.FORM, id).provides().contains("missile"), id + " takes the shot modifiers");
        }
        // Each explains its trick.
        assertTrue(PowerExplainer.explain(demo("kusarigama"), pool).stream().anyMatch(l -> l.key().equals("explain.relicforge.form.trick.hook")));
        assertTrue(PowerExplainer.explain(demo("sai"), pool).stream().anyMatch(l -> l.key().equals("explain.relicforge.form.trick.pin")));
        assertTrue(PowerExplainer.explain(demo("caltrops"), pool).stream().anyMatch(l -> l.key().equals("explain.relicforge.form.trick.hobble")));
        List<PowerExplainer.Line> bear = PowerExplainer.explain(demo("bear_trap"), pool);
        assertTrue(bear.stream().anyMatch(l -> l.key().equals("explain.relicforge.form.trick.jaws")));
        assertTrue(bear.stream().noneMatch(l -> l.key().equals("explain.relicforge.form.snare")), "jaws hold one, not all");
        assertTrue(PowerExplainer.explain(demo("minefield"), pool).stream().anyMatch(l -> l.key().equals("explain.relicforge.form.mine.share")));
    }

    @Test
    void badLooksAreRefused() {
        assertNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "model", "mypack:item/conjured_form/x", "sound", "mypack:x.throw",
                "spin", "tumble")));
        assertNotNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "model", "mypack:item/x")), "under conjured_form/");
        assertNotNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "model", "Not An Id")));
        assertNotNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "sound", "no namespace")));
        assertNotNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "spin", "wobble")));
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "spin", "tumble")), "only thrown forms spin");
        assertNotNull(problem("katana", Set.of("wielded"), Map.of("model", "relicforge:item/conjured_form/katana")), "a built-in keeps its model");
        assertNull(problem("x", Set.of("placed"), Map.of("like", "snare", "trick", "jaws")));
        assertNotNull(problem("x", Set.of("placed"), Map.of("like", "snare", "trick", "cleave")), "a weapon's trick isn't a trap's");
        assertNotNull(problem("x", Set.of("wielded"), Map.of("like", "katana", "trick", "jaws")), "nor the other way");
        assertNotNull(problem("x", Set.of("hurled"), Map.of("like", "javelin", "model", 3)), "text, not a number");
    }

    private String problem(String id, Set<String> requires, Map<String, Object> settings) {
        AxisEntry e = new AxisEntry(id, AxisType.FORM, 1, Rarity.COMMON, Set.of(), requires, Set.of(), List.of("Thing"))
                .withConjure(FormSpec.read(settings));
        return AxisJson.problem(e);
    }

    private static Map<String, Object> grow(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private RelicGenome demo(String id) {
        for (DemoRelics.Demo d : DemoRelics.all(pool)) if (d.id().equals(id)) return d.genome();
        throw new AssertionError(id);
    }
}
