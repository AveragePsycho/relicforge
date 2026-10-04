package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.RelicTags;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The one effect language (rf33): scopes, triggers, profile modifiers, rule books, payoffs as data. */
class RuleLanguageTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(String delivery, List<String> payloads, List<String> motifs, String element, long seed) {
        return new RelicGenome(seed, Rarity.RARE, 1, 1.0, delivery, payloads, motifs, List.of(), List.of(element), List.of(),
                List.of(), "x");
    }

    @Test
    void scopesFilterByTag() {
        Set<String> tags = Set.of("bolt", "projectile", "element:fire", "role:active");
        assertTrue(Scope.ALL.matches(tags));
        assertTrue(Scope.anyOf("element:ice", "element:fire").matches(tags));
        assertFalse(Scope.anyOf("element:ice").matches(tags));
        assertFalse(new Scope(Set.of(), Set.of("projectile", "beam"), Set.of()).matches(tags));
        assertFalse(new Scope(Set.of(), Set.of(), Set.of("role:active")).matches(tags));
        assertEquals(Scope.anyOf("a", "b"), Scope.read(Scope.anyOf("a", "b").write()));
        assertEquals(Scope.anyOf("a"), Scope.read(List.of("a")), "a bare list means any");
    }

    @Test
    void relicTagsNameEverythingAScopeMightAskFor() {
        RelicGenome g = relic("bolt", List.of("burst_damage"), List.of(), "fire", 1);
        Set<String> t = RelicTags.of(g, pool);
        assertTrue(t.containsAll(Set.of("relic", "bolt", "burst_damage", "element:fire", "role:active", "rarity:rare")), t.toString());
        assertTrue(t.containsAll(pool.require(AxisType.DELIVERY, "bolt").provides()));
    }

    @Test
    void profileModifiersAddThenMultiplyWithinScope() {
        List<ProfileModifier> mods = List.of(
                ProfileModifier.multiply("cooldown", 0.5, Scope.anyOf("projectile")),
                ProfileModifier.add("cooldown", 10, Scope.ALL),
                ProfileModifier.multiply("cooldown", 0.1, Scope.anyOf("beam")));
        assertEquals((100 + 10) * 0.5, ProfileModifier.apply("cooldown", 100, mods, Set.of("projectile")), 1e-9);
        assertEquals(42, ProfileModifier.apply("cost", 42, mods, Set.of("projectile")), 1e-9);
        ProfileModifier m = ProfileModifier.multiply("radius", 1.5, Scope.anyOf("element:fire"));
        assertEquals(m, ProfileModifier.read(m.write()));
    }

    @Test
    void ruleBooksChangeCastAndRoleProfilesOnlyWhereTheyApply() {
        RelicGenome bolt = relic("bolt", List.of("burst_damage"), List.of(), "fire", 3);
        RelicGenome beam = relic("beam", List.of("burst_damage"), List.of(), "fire", 3);
        RuleBook book = new RuleBook(List.of(), List.of(
                ProfileModifier.add("targets", 1, Scope.anyOf("bolt")),
                ProfileModifier.multiply("cooldown", 0.8, Scope.anyOf("element:fire")),
                ProfileModifier.multiply("trigger_cooldown", 0.5, Scope.anyOf("role:reactive"))));
        CastProfile plain = CastProfile.of(bolt, pool), boosted = CastProfile.of(bolt, pool, book);
        assertEquals(plain.extraTargets() + 1, boosted.extraTargets());
        assertEquals(Math.round(plain.cooldownTicks() * 0.8), boosted.cooldownTicks());
        assertEquals(CastProfile.of(beam, pool).extraTargets(), CastProfile.of(beam, pool, book).extraTargets());
        assertEquals(plain, CastProfile.of(bolt, pool, RuleBook.EMPTY), "an empty book changes nothing");

        RelicGenome reactive = new RelicGenome(5, Rarity.RARE, 1, 1.0, "nova", "", List.of("burst_damage"), List.of(), List.of(),
                List.of("fire"), List.of(), List.of(), "x", List.of("reactive"), "struck", "");
        RoleProfile r0 = RoleProfile.of(reactive, pool), r1 = RoleProfile.of(reactive, pool, book);
        assertTrue(r1.triggerCooldownTicks() < r0.triggerCooldownTicks());
    }

    @Test
    void bookRulesJoinARelicsOwnAndBookModifiersMoveTheThreshold() {
        RelicGenome g = relic("bolt", List.of("stacking_affliction"), List.of("stack_threshold_payoff"), "fire", 9);
        MotifRule onFire = new MotifRule("stacks_applied", Map.of(), List.of(EffectSpec.of("ignite", "seconds", 2)), Scope.anyOf("element:fire"));
        MotifRule onIce = new MotifRule("hit", Map.of(), List.of(EffectSpec.of("root", "seconds", 1)), Scope.anyOf("element:ice"));
        RuleBook book = new RuleBook(List.of(onFire, onIce), List.of(ProfileModifier.add("threshold", -1, Scope.ALL),
                ProfileModifier.multiply("stack_duration", 2, Scope.ALL)));
        EffectProfile base = EffectProfile.of(g, pool), fx = EffectProfile.of(g, pool, book);
        assertTrue(fx.rules().contains(onFire) && !fx.rules().contains(onIce));
        assertEquals(base.threshold() - 1, fx.threshold());
        assertEquals(base.stackDurationTicks() * 2, fx.stackDurationTicks());
    }

    @Test
    void stackTriggersFireOncePerCrossing() {
        MotifRule at5 = MotifRule.of("stacks_reached", Map.of("stacks", 5), EffectSpec.of("consume_stacks"));
        assertTrue(at5.reachedBy(4, 5));
        assertTrue(at5.reachedBy(2, 7));
        assertFalse(at5.reachedBy(5, 6), "already past it");
        assertFalse(at5.reachedBy(3, 4));
        MotifRule many = MotifRule.of("stacks_applied", Map.of("stacks", 3), EffectSpec.of("ignite"));
        assertFalse(many.passes(new MotifRule.Situation(0, 0, 1, 0, 2)));
        assertTrue(many.passes(new MotifRule.Situation(0, 0, 1, 0, 3)));
    }

    @Test
    void payoffsAreDataAPackCanWrite() {
        AxisPool p = DefaultAxisPool.create();
        // A pack payoff: at 3 stacks, root and add two more stacks. Suits fire, so a fire relic leans to it.
        p.add(AxisJson.read(AxisType.PAYOFF, "snare", Map.of("weight", 50, "provides", List.of("suits:fire"), "words", List.of("Snare"),
                "rules", List.of(Map.of("when", "stacks_reached", "if", Map.of("stacks", 3),
                        "do", List.of(Map.of("type", "root", "seconds", 2), Map.of("type", "add_stacks", "amount", 2)))))));
        int snares = 0;
        for (long s = 0; s < 200; s++) {
            EffectProfile fx = EffectProfile.of(relic("bolt", List.of("stacking_affliction"), List.of("stack_threshold_payoff"), "fire", s), p);
            if (!fx.payoff().equals("snare")) continue;
            snares++;
            assertEquals(3, fx.threshold());
            assertEquals(3, fx.maxStacks());
            assertFalse(fx.cascades());
            assertTrue(fx.payoffName().endsWith("Snare"));
            PowerExplainer.explain(relic("bolt", List.of("stacking_affliction"), List.of("stack_threshold_payoff"), "fire", s), p);
        }
        assertTrue(snares > 150, "weighted 50 and suiting fire, it nearly always rolls: " + snares);
        for (AxisEntry e : p.entries(AxisType.PAYOFF)) assertNull(AxisJson.problem(e), e.id());
    }

    @Test
    void scopedRulesRoundTripThroughJson() {
        MotifRule r = new MotifRule("struck", Map.of("chance", 0.3), List.of(EffectSpec.of("cast_relic", "power", 0.5)), Scope.anyOf("role:active"));
        AxisEntry e = new AxisEntry("vengeance", AxisType.MOTIF, 5, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of("of Vengeance"),
                List.of(), List.of(r), "");
        AxisEntry back = AxisJson.read(AxisType.MOTIF, "vengeance", AxisJson.write(e, 0));
        assertEquals(r.scope(), back.rules().get(0).scope());
        assertEquals("struck", back.rules().get(0).when());
        assertNull(AxisJson.problem(back));
    }
}
