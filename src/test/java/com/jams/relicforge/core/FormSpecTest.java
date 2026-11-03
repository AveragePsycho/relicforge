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
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.jams.relicforge.core.RulesFixture.*;
import static org.junit.jupiter.api.Assertions.*;

/** rf242: forms written as data (core.conjure.FormSpec): made like a built-in form, with their own numbers and trick. */
class FormSpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private FormSpec spec(String form) {
        return pool.require(AxisType.FORM, form).conjure();
    }

    /** The mod's own forms written as data. */
    private List<String> dataForms() {
        return pool.entries(AxisType.FORM).stream().filter(e -> !e.hasOrigin() && !FormSpec.builtIn(e.id())).map(AxisEntry::id).toList();
    }

    @Test
    void aWeaponIsMadeLikeAnotherWithItsOwnNumbersAndTrick() {
        RelicGenome g = demo("nodachi");
        ConjuredSpec s = ConjuredSpec.of(g, pool);
        FormSpec set = spec("nodachi");
        int tier = g.rarity().ordinal();
        assertEquals(set.like(), s.form(), "its item, model and handling");
        assertEquals(set.trick(), s.trick());
        assertEquals(set.num("damage", tier, -1) + tier, s.weaponDamage(), 1e-9);
        assertEquals(set.num("speed", tier, -1), s.attackSpeed(), 1e-9);
        assertEquals(set.num("reach", tier, -1), s.reachBonus(), 1e-9);
        // A built-in weapon is as it was.
        ConjuredSpec katana = ConjuredSpec.of(demo("katana"), pool);
        assertEquals("draw_cut", katana.trick());
        assertEquals(ConjuredSpec.baseDamage("katana") + demo("katana").rarity().ordinal(), katana.weaponDamage(), 1e-9);
        assertTrue(s.attackSpeed() < katana.attackSpeed() && s.hitIntensity() > katana.hitIntensity(), "slower, so more of the relic per hit");
        assertFalse(FormSpec.own(pool, "katana"));
        assertTrue(FormSpec.own(pool, "nodachi"));
    }

    @Test
    void throwablesAndTrapsTakeTheirCountsAndShares() {
        RelicGenome h = demo("hatchet");
        ConjuredSpec hatchet = ConjuredSpec.of(h, pool);
        int tier = h.rarity().ordinal();
        assertEquals(ConjuredSpec.Kind.THROWABLE, hatchet.kind());
        assertEquals(spec("hatchet").like(), hatchet.form());
        assertEquals((int) spec("hatchet").num("charges", tier, -1), hatchet.charges());
        assertTrue(spec("hatchet").num("charges", 4, -1) > spec("hatchet").num("charges", 0, -1), "grows with rarity");
        assertEquals(spec("hatchet").num("share", tier, -1), hatchet.hitIntensity(), 1e-9);
        assertEquals("none", hatchet.trick());
        // It flies like the javelin it's made like.
        assertEquals(ProjectileSpec.of(demo("javelin"), pool).look(), ProjectileSpec.of(h, pool).look());
        RelicGenome c = demo("caltrops");
        ConjuredSpec caltrops = ConjuredSpec.of(c, pool);
        assertEquals(ConjuredSpec.Kind.TRAP, caltrops.kind());
        assertEquals((int) spec("caltrops").num("charges", c.rarity().ordinal(), -1), caltrops.charges());
        assertEquals((int) Math.round(20 * spec("caltrops").num("lifetime", 0, -1) * DeliveryRules.durationScale(c)), caltrops.lifetimeTicks());
    }

    @Test
    void badSettingsAndLooksAreRefused() {
        assertCases(List.of(
                bad("x", Set.of("wielded"), Map.of()), // a new form needs settings
                bad("x", Set.of("wielded"), Map.of("damage", 5)), // and like
                bad("x", Set.of("wielded"), Map.of("like", "warhammer")), // not a built-in form
                bad("x", Set.of("placed"), Map.of("like", "katana")), // a katana needs a wielded delivery
                bad("x", Set.of("hurled"), Map.of("like", "javelin", "trick", "cleave")), // only melee weapons have tricks
                bad("x", Set.of("wielded"), Map.of("like", "bow", "trick", "cleave")), // a bow handles its own way
                bad("x", Set.of("wielded"), Map.of("like", "katana", "trick", "explode")),
                bad("x", Set.of("placed"), Map.of("like", "glyph", "damage", 4)), // damage is for weapons
                bad("x", Set.of("wielded"), Map.of("like", "katana", "charges", 3)), // weapons don't run out
                bad("x", Set.of("orbiting"), Map.of("like", "blades", "share", 0.5)), // orbits take like alone
                bad("x", Set.of("wielded"), Map.of("like", "katana", "speed", grow("base", 1, "per_level", 0.1))),
                bad("x", Set.of("wielded"), Map.of("like", "katana", "damage", grow("base", 12, "per_tier", 3))), // 24 at Mythic
                bad("x", Set.of("wielded"), Map.of("like", "katana", "hilt", 2)),
                ok("x", Set.of("orbiting"), Map.of("like", "shards")),
                ok("katana", Set.of("wielded"), Map.of("trick", "reap", "damage", 6)), // a built-in form may change itself
                // rf252: its own look
                ok("x", Set.of("hurled"), Map.of("like", "javelin", "model", "mypack:item/conjured_form/x", "sound", "mypack:x.throw",
                        "spin", "tumble")),
                bad("x", Set.of("hurled"), Map.of("like", "javelin", "model", "mypack:item/x")), // under conjured_form/
                bad("x", Set.of("hurled"), Map.of("like", "javelin", "model", "Not An Id")),
                bad("x", Set.of("hurled"), Map.of("like", "javelin", "sound", "no namespace")),
                bad("x", Set.of("hurled"), Map.of("like", "javelin", "spin", "wobble")),
                bad("x", Set.of("wielded"), Map.of("like", "katana", "spin", "tumble")), // only thrown forms spin
                bad("katana", Set.of("wielded"), Map.of("model", "relicforge:item/conjured_form/katana")), // a built-in keeps its model
                ok("x", Set.of("placed"), Map.of("like", "snare", "trick", "jaws")),
                bad("x", Set.of("placed"), Map.of("like", "snare", "trick", "cleave")), // a weapon's trick isn't a trap's
                bad("x", Set.of("wielded"), Map.of("like", "katana", "trick", "jaws")), // nor the other way
                bad("x", Set.of("hurled"), Map.of("like", "javelin", "model", 3))));
    }

    private static Case ok(String id, Set<String> requires, Map<String, Object> settings) {
        return RulesFixture.ok(id + " " + requires + " " + settings, problem(id, requires, settings));
    }

    private static Case bad(String id, Set<String> requires, Map<String, Object> settings) {
        return RulesFixture.bad(id + " " + requires + " " + settings, problem(id, requires, settings));
    }

    private static String problem(String id, Set<String> requires, Map<String, Object> settings) {
        AxisEntry e = new AxisEntry(id, AxisType.FORM, 1, Rarity.COMMON, Set.of(), requires, Set.of(), List.of("Thing"))
                .withConjure(FormSpec.read(settings));
        return AxisJson.problem(e);
    }

    @Test
    void theExplanationNamesWhatItsMadeLikeAndItsTrick() {
        List<PowerExplainer.Line> lines = PowerExplainer.explain(demo("nodachi"), pool);
        assertTrue(lines.stream().anyMatch(l -> l.key().equals("explain.relicforge.form.like") && l.args().get(0).equals("Nodachi")));
        assertTrue(lines.stream().noneMatch(l -> l.key().equals("explain.relicforge.form.katana")), "not the katana's draw cut");
        List<PowerExplainer.Line> hatchet = PowerExplainer.explain(demo("hatchet"), pool);
        assertTrue(hatchet.stream().anyMatch(l -> l.key().equals("explain.relicforge.form.javelin")), "thrown like a javelin");
    }

    @Test
    void dataFormsHaveTheirOwnLookSoundAndTricks() {
        Set<String> sounds = new HashSet<>();
        for (String id : dataForms()) {
            FormSpec set = spec(id);
            assertEquals(set.model().isEmpty() ? "relicforge:item/conjured_form/" + id : set.model(), FormSpec.modelOf(pool, id), id);
            assertTrue(sounds.add(FormSpec.soundOf(pool, id)), id + " sounds like another");
            ConjuredSpec s = ConjuredSpec.of(demo(id), pool);
            assertNotNull(s, id);
            assertEquals(FormSpec.trick(pool, id), s.trick(), id);
            if (!set.trick().isEmpty()) {
                assertTrue(PowerExplainer.explain(demo(id), pool).stream().anyMatch(l -> l.key().equals("explain.relicforge.form.trick." + set.trick())),
                        id + " explains its trick");
            }
        }
        assertFalse(sounds.contains(""), "every data form has a sound");
        // Polish P6: the built-in forms have their own too (tools/gen_form_sounds.py BUILTIN_SOUNDS).
        for (String id : FormSpec.BUILT_IN.values().stream().flatMap(List::stream).toList()) {
            assertEquals("relicforge:form." + id, FormSpec.soundOf(pool, id), id + " has its own sound");
            BossFixture.assertSubtitled("form." + id);
        }
        assertEquals("", FormSpec.modelOf(pool, "katana"), "a built-in form keeps its item's model");
        assertEquals("none", FormSpec.spinOf(pool, "javelin"));
        assertEquals("none", ConjuredSpec.of(demo("glyph"), pool).trick(), "a built-in trap has none");
        // The thrown ones fly their own way, and take the shot modifiers.
        ProjectileSpec javelin = ProjectileSpec.of(demo("javelin"), pool);
        assertTrue(ProjectileSpec.of(demo("hatchet"), pool).bounces() > javelin.bounces(), "the hatchet glances on");
        assertTrue(ProjectileSpec.of(demo("throwing_knives"), pool).count() > 1);
        assertEquals(ProjectileSpec.Look.DISC, ProjectileSpec.of(demo("shuriken"), pool).look());
        assertTrue(ProjectileSpec.of(demo("shuriken"), pool).bounces() > javelin.bounces());
        for (String id : List.of("hatchet", "throwing_knives", "shuriken")) {
            assertTrue(pool.require(AxisType.FORM, id).provides().contains("missile"), id + " takes the shot modifiers");
        }
        List<PowerExplainer.Line> bear = PowerExplainer.explain(demo("bear_trap"), pool);
        assertTrue(bear.stream().noneMatch(l -> l.key().equals("explain.relicforge.form.snare")), "jaws hold one, not all");
        assertTrue(PowerExplainer.explain(demo("minefield"), pool).stream().anyMatch(l -> l.key().equals("explain.relicforge.form.mine.share")));
    }
}
