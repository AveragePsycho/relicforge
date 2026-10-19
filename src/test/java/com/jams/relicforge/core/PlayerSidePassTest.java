package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.Scaling;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.DataBoons;
import com.jams.relicforge.core.role.TriggerSpec;
import com.jams.relicforge.core.role.Triggers;
import com.jams.relicforge.core.visual.ProcTheme;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.jams.relicforge.core.RulesFixture.demo;
import static org.junit.jupiter.api.Assertions.*;

/** rf261: the player-side pass (package 10): cues, growing chances and tweaks, mob boons, caster level, new triggers. */
class PlayerSidePassTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void dataNamesTheLookOfAFlash() {
        MotifRule frost = pool.require(AxisType.MODIFIER, "rallying_howl").rules().get(0);
        assertEquals(ProcTheme.WILDS, ProcTheme.of(frost), "the named look wins over what its actions suggest");
        assertEquals(ProcTheme.TIDE, ProcTheme.ofTrigger("struck", Map.of(), 4, 4, Triggers.of("tidebound", pool).cue()));
        assertEquals(ProcTheme.SHADOW, ProcTheme.ofTrigger("dodge", Map.of(), 4, 4, Triggers.of("substitution", pool).cue()));
        assertEquals(ProcTheme.MOON, ProcTheme.ofTrigger("struck", Map.of("world", "night"), 4, 4, ""), "no name: read from its conditions");
        assertNotNull(ProcTheme.cueProblem(EffectSpec.of("ignite", "seconds", 3, "cue", "sparkles")));
        assertNotNull(ProcTheme.cueProblem(EffectSpec.of("ignite", "seconds", 3, "cue", "none")), "NONE is never named");
        assertNull(ProcTheme.cueProblem(EffectSpec.of("ignite", "seconds", 3, "cue", "fire")));
        assertNotNull(TriggerSpec.problem("x", TriggerSpec.read(Map.of("on", "struck", "cue", "sparkles"))));
        assertNull(TriggerSpec.problem("x", TriggerSpec.read(Map.of("on", "struck", "cue", "tide"))));
    }

    @Test
    void aChanceGrowsWithRarity() {
        MotifRule r = pool.require(AxisType.MODIFIER, "frostbitten").rules().get(0);
        double common = Scaling.resolve(r, new Scaling.Scale(0, 1)).cond("chance", 0);
        double mythic = Scaling.resolve(r, new Scaling.Scale(4, 1)).cond("chance", 0);
        assertTrue(common > 0 && mythic > common, common + " to " + mythic);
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
    void aDodgeIsAPlayersTrigger() {
        // A dodge is a player's, like a sprint: kept off creatures.
        assertFalse(BearerRules.rolesSuitMob(demo("substitution"), pool));
        assertTrue(BearerRules.rolesSuitMob(demo("executioners"), pool));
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
        assertTrue(com.jams.relicforge.core.generation.RelicComposer.relevantToBoon(pool.require(AxisType.MODIFIER, "frugal_boon"), stoneskin));
        var dash = com.jams.relicforge.core.role.Boons.get("dash").orElseThrow();
        assertFalse(com.jams.relicforge.core.generation.RelicComposer.relevantToBoon(pool.require(AxisType.MODIFIER, "frugal_boon"), dash), "paid per use");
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

}
