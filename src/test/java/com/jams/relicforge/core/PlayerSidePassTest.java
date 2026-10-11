package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProcCues;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.Scaling;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.DataBoons;
import com.jams.relicforge.core.role.TriggerSpec;
import com.jams.relicforge.core.role.Triggers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf254: the player-side pass (package 10): cues, growing chances and tweaks, mob boons, caster level, new triggers. */
class PlayerSidePassTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void aTriggersCueRidesBesideItsHappening() {
        int struck = Triggers.EVENTS.indexOf("struck");
        float plain = ProcCues.pack(struck, -1);
        assertEquals(struck, ProcCues.event(plain));
        assertEquals(-1, ProcCues.cue(plain), "no cue: the number it always sent");
        for (String cue : ProcCues.CUES) {
            float packed = ProcCues.pack(struck, ProcCues.index(cue));
            assertEquals(struck, ProcCues.event(packed), cue);
            assertEquals(cue, ProcCues.of(ProcCues.cue(packed)));
        }
        assertTrue(Triggers.EVENTS.size() <= ProcCues.SPREAD, "the happenings fit beside the cue");
        assertEquals("tide", Triggers.of("tidebound", pool).cue());
        assertEquals("night", Triggers.of("nocturnal", pool).cue(), "earlier data triggers got cues too");
    }

    @Test
    void anUnknownCueIsALoadError() {
        assertNotNull(ProcCues.problem(EffectSpec.of("ignite", "seconds", 3, "cue", "sparkles")));
        assertNull(ProcCues.problem(EffectSpec.of("ignite", "seconds", 3, "cue", "ember")));
        assertNotNull(TriggerSpec.problem("x", TriggerSpec.read(Map.of("on", "struck", "cue", "sparkles"))));
        assertNull(TriggerSpec.problem("x", TriggerSpec.read(Map.of("on", "struck", "cue", "tide"))));
    }

    @Test
    void aChanceGrowsWithRarity() {
        MotifRule r = pool.require(AxisType.MODIFIER, "frostbitten").rules().get(0);
        double common = Scaling.resolve(r, new Scaling.Scale(0, 1)).cond("chance", 0);
        double mythic = Scaling.resolve(r, new Scaling.Scale(4, 1)).cond("chance", 0);
        assertEquals(0.2, common, 1e-9);
        assertEquals(0.32, mythic, 1e-9);
        assertNull(Conditions.problem(r.conditions()), "a growing chance is a valid condition");
        assertNotNull(Conditions.problem(Map.of("chance", Map.of("base", 0.2, "per_tear", 1))));
    }

    @Test
    void aTweakGrowsPerTier() {
        ProfileModifier m = new ProfileModifier("damage", 0, 0.75, null, 0.025);
        assertEquals(0.75, m.at(0).multiply(), 1e-9);
        assertEquals(0.85, m.at(4).multiply(), 1e-9);
        ProfileModifier add = new ProfileModifier("targets", 1, 1, null, 0.5);
        assertEquals(3, add.at(4).add(), 1e-9);
        ProfileModifier back = ProfileModifier.read(Json.parseObject(Json.write(m.write())));
        assertEquals(m, back);
        // A tweak that would reach zero or below by Mythic is refused.
        AxisEntry bad = pool.require(AxisType.MODIFIER, "barrage").withTweaks(List.of(new ProfileModifier("damage", 0, 0.5, null, -0.2)));
        assertNotNull(AxisJson.problem(bad));
        for (AxisEntry e : pool.entries(AxisType.MODIFIER)) assertNull(AxisJson.problem(e), e.id());
    }

    @Test
    void creaturesWearOnlyBoonsTheyCanUse() {
        assertTrue(DataBoons.mobUsable(pool.require(AxisType.BOON, "giants_blood")));
        assertTrue(DataBoons.mobUsable(pool.require(AxisType.BOON, "aura_of_thorns")));
        assertFalse(DataBoons.mobUsable(pool.require(AxisType.BOON, "mender")), "repairs gear a creature doesn't mend");
        assertFalse(DataBoons.mobUsable(pool.require(AxisType.BOON, "third_eye")), "senses are players'");
        assertFalse(DataBoons.mobUsable(pool.require(AxisType.BOON, "beastfriend")), "a creature's wolves would be nobody's");
        assertTrue(BearerRules.mobDataBoon("lifebloom", pool));
        assertFalse(BearerRules.mobDataBoon("glide", pool), "a built-in boon goes by its own list");
    }

    @Test
    void aCreaturesCasterLevelRisesWithDifficultyDistanceAndRank() {
        assertEquals(1, BearerRules.casterLevel(0, 0, false));
        assertTrue(BearerRules.casterLevel(3, 0, false) > BearerRules.casterLevel(1, 0, false));
        assertTrue(BearerRules.casterLevel(2, 4000, false) > BearerRules.casterLevel(2, 0, false));
        assertTrue(BearerRules.casterLevel(2, 0, true) > BearerRules.casterLevel(2, 0, false));
        assertEquals(BearerRules.MAX_CASTER_LEVEL, BearerRules.casterLevel(3, 1e9, true));
    }

    @Test
    void theNewTriggersPlayAsWritten() {
        Triggers.Spec watch = Triggers.of("overwatch", pool);
        assertEquals("interval", watch.event());
        assertEquals(Triggers.Aim.NEAREST, watch.aim());
        assertEquals(60, watch.every());
        Triggers.Spec dodge = Triggers.of("substitution", pool);
        assertEquals("dodge", dodge.event());
        assertEquals(Triggers.Aim.SELF, dodge.aim());
        assertEquals(2400, Triggers.of("last_breath", pool).minCooldown());
        // A dodge is a player's, like a sprint: kept off creatures.
        assertFalse(BearerRules.rolesSuitMob(demo("substitution"), pool));
        assertTrue(BearerRules.rolesSuitMob(demo("executioners"), pool));
        for (String id : List.of("executioners", "desperate", "overwatch", "tidebound", "infernal", "dawnbound", "reapers",
                "duellist", "substitution", "last_breath")) {
            AxisEntry e = pool.require(AxisType.TRIGGER, id);
            AxisEntry back = AxisJson.read(AxisType.TRIGGER, id, Json.parseObject(Json.write(AxisJson.write(e, 0))));
            assertEquals(Triggers.of(id, pool), Triggers.of(id, poolWith(back)), id);
            assertNull(AxisJson.problem(back), id);
        }
        assertNotNull(TriggerSpec.problem("x", TriggerSpec.read(Map.of("on", "struck", "if", Map.of("foes_within", "near")))));
    }

    @Test
    void theExplanationsNameTheNewConditionAndAim() {
        assertTrue(says(demo("overwatch"), "explain.relicforge.if.foes_within"));
        assertTrue(says(demo("overwatch"), "explain.relicforge.trigger.aim.nearest"));
        assertTrue(says(demo("substitution"), "explain.relicforge.trigger.on.dodge")
                || says(demo("substitution"), "explain.relicforge.trigger.dodge"));
    }

    @Test
    void frugalOnlyRollsOnABoonHeldUp() {
        var stoneskin = com.jams.relicforge.core.role.Boons.get("stoneskin")
                .orElse(com.jams.relicforge.core.role.Boons.fallback("stoneskin"));
        assertTrue(com.jams.relicforge.core.generation.RelicComposer.relevantToBoon("frugal_boon", stoneskin));
        var dash = com.jams.relicforge.core.role.Boons.get("dash").orElseThrow();
        assertFalse(com.jams.relicforge.core.generation.RelicComposer.relevantToBoon("frugal_boon", dash), "paid per use");
    }

    private AxisPool poolWith(AxisEntry e) {
        AxisPool p = DefaultAxisPool.create();
        p.replace(e);
        return p;
    }

    private boolean says(RelicGenome g, String key) {
        return PowerExplainer.explain(g, pool).stream().anyMatch(l -> mentions(l.args(), key));
    }

    private static boolean mentions(List<Object> args, String key) {
        for (Object a : args) {
            if (a instanceof PowerExplainer.Key k && (k.key().equals(key) || mentions(k.args(), key))) return true;
        }
        return false;
    }

    private RelicGenome demo(String id) {
        for (DemoRelics.Demo d : DemoRelics.all(pool)) if (d.id().equals(id)) return d.genome();
        throw new AssertionError(id);
    }
}
