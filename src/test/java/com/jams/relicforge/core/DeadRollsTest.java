package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.ItemRules;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.resource.ResourceRules;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.Roles;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf259: rolls that would do nothing never happen, and the balance fixes from the player-side audit. */
class DeadRollsTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private static List<RelicGenome> many;

    /** Relics of every rank, rolled once for the tests that look for a dead roll. */
    private static synchronized List<RelicGenome> many() {
        if (many == null) {
            RelicGenerator gen = new RelicGenerator(DefaultAxisPool.create());
            many = new java.util.ArrayList<>();
            for (Rarity r : Rarity.values()) for (long seed = 0; seed < 1500; seed++) many.add(gen.generate(r, seed * 7919 + r.ordinal(), Set.of()));
        }
        return many;
    }

    @Test
    void payloadsThatOnlyWorkOnWhatTheyHitNeverRollOnSelfOnlyPowers() {
        List<String> wrong = new java.util.ArrayList<>();
        for (AxisEntry e : pool.entries(AxisType.PAYLOAD)) {
            if (e.effects().isEmpty() || e.excludes().contains("self_only")) continue;
            // (A navigation sense does nothing itself: the survey reads it.)
            boolean onlyTheHit = e.effects().stream().allMatch(fx -> fx.target().equals("target") && !fx.type().equals("aim")
                    && !fx.type().equals("spend") && !fx.type().equals("gain") && !fx.type().equals("sense"));
            if (onlyTheHit) wrong.add(e.id());
        }
        assertEquals(List.of(), wrong, "these act only on what the power hits, so they must exclude self_only");
        for (String id : List.of("challenge", "lull", "beast_bond", "phantom_double")) {
            assertTrue(pool.require(AxisType.PAYLOAD, id).excludes().contains("self_only"), id);
        }
    }

    @Test
    void reactiveRelicsNeverRollMovesTheyCantPressOrSpendsTheyWouldntPay() {
        int reactive = 0;
        for (RelicGenome g : many()) {
            if (!g.isReactive()) continue;
            reactive++;
            for (String id : g.payloads()) {
                List<EffectSpec> fx = pool.require(AxisType.PAYLOAD, id).effects();
                assertFalse(PressRules.pressed(fx), id + " has moves a reactive relic can't press: " + g);
            }
            for (String id : g.payloads()) {
                AxisEntry e = pool.require(AxisType.PAYLOAD, id);
                assertTrue(ResourceRules.named(e).isEmpty(), id + " spends or gains on a reactive relic: " + g);
            }
        }
        assertTrue(reactive > 100);
    }

    @Test
    void playerOnlyRelicsAreKeptOffBearers() {
        for (String id : List.of("rain_call", "eclipse", "quiver", "pickpocket", "wolfskin", "beast_bond", "hunters_sight", "clairvoyance",
                "sleight", "mirror_image", "resurrection", "soulfire", "overdrive", "quickdraw")) {
            RelicGenome g = bolt(List.of(id), List.of());
            assertTrue(BearerRules.forPlayers(g, pool), id + " should be for players only");
        }
        // rf260: bearers press kits, holds, sneak moves and aims themselves.
        for (String id : List.of("burst_damage", "challenge", "lull", "renewal", "deathless", "emberskin", "thunderhead",
                "cadence", "heavy_hand", "feint", "heavens_mark", "blade_flurry", "meteor_strike")) {
            RelicGenome g = bolt(List.of(id), List.of());
            assertFalse(BearerRules.forPlayers(g, pool), id + " works on a mob");
        }
        RelicGenome midas = bolt(List.of("burst_damage"), List.of("midas"));
        assertTrue(BearerRules.forPlayers(midas, pool), "a transmuting motif works only for a player");
        RelicGenome wrath = bolt(List.of("burst_damage"), List.of("wrathful"));
        assertTrue(BearerRules.forPlayers(wrath, pool), "a mob has no rage to read");
    }

    private static RelicGenome bolt(List<String> payloads, List<String> motifs) {
        return new RelicGenome(1, Rarity.RARE, 1, 1.0, "bolt", payloads, motifs, List.of(), List.of("fire"), List.of(), List.of(), "Test Bolt");
    }

    @Test
    void healersAndBuffsAreCastAsSupportByBearers() {
        for (String id : List.of("renewal", "respite", "deathless", "guardian_angel", "bodyguard", "emberskin", "stormproof", "ironhide", "heal", "ward")) {
            assertTrue(BearerRules.supportive(List.of(id), pool), id);
        }
        for (String id : List.of("burst_damage", "brittle", "enfeeble", "challenge", "pain_split")) {
            assertFalse(BearerRules.supportive(List.of(id), pool), id);
        }
        assertFalse(BearerRules.supportive(List.of("renewal", "burst_damage"), pool), "a mixed relic is aimed at the foe");
        assertFalse(BearerRules.supportive(List.of(), pool));
    }

    @Test
    void homingOnlyRollsWhereThereIsAShotToSteer() {
        for (RelicGenome g : many()) {
            if (!g.modifiers().contains("homing")) continue;
            Set<String> tags = new java.util.HashSet<>(pool.require(AxisType.DELIVERY, g.delivery()).provides());
            if (g.hasForm()) tags.addAll(pool.require(AxisType.FORM, g.form()).provides());
            assertTrue(tags.contains("missile") || tags.contains("turret") || tags.contains("steerable"), "homing on " + g.delivery() + "/" + g.form());
        }
        assertTrue(pool.require(AxisType.FORM, "chakram").provides().contains("steerable"), "a thrown chakram is a real shot");
        for (String id : List.of("chain", "forking_chain")) {
            assertFalse(pool.require(AxisType.MODIFIER, "homing").fits(Rarity.MYTHIC, pool.require(AxisType.DELIVERY, id).provides()), id);
        }
    }

    @Test
    void aDataModifierNeverStacksWithItsBuiltInTwin() {
        List<List<String>> twins = List.of(List.of("featherweight", "reduced_cost"), List.of("overcharged", "costly_amplify"),
                List.of("broadened", "widened"));
        for (RelicGenome g : many()) {
            for (List<String> pair : twins) {
                List<String> mods = new java.util.ArrayList<>(g.modifiers());
                for (var m : g.dormant()) if (m.kind() == com.jams.relicforge.core.relic.Mutation.Kind.ADD_ENTRY) mods.add(m.entryId());
                assertFalse(mods.containsAll(pair), pair + " on " + g);
            }
        }
    }

    @Test
    void passiveModifiersAreChosenByTagNotByList() {
        Boons.Spec glide = Boons.get("glide").orElseThrow();
        assertTrue(RelicComposer.relevantToBoon(pool.require(AxisType.MODIFIER, "reduced_cost"), glide));
        assertFalse(RelicComposer.relevantToBoon(pool.require(AxisType.MODIFIER, "featherweight"), glide), "its cost cut isn't a boon's price");
        assertFalse(RelicComposer.relevantToBoon(pool.require(AxisType.MODIFIER, "homing"), glide));
        // A pack modifier that tweaks what a boon reads changes every boon without a tag.
        AxisEntry frugal = new AxisEntry("frugal", AxisType.MODIFIER, 3, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of())
                .withTweaks(List.of(com.jams.relicforge.core.compose.ProfileModifier.multiply("reserve", 0.8, null)));
        Boons.Spec always = pool.entries(AxisType.BOON).stream().map(e -> Boons.get(e.id()).orElse(null))
                .filter(b -> b != null && b.usage() == Boons.Usage.ALWAYS).findFirst().orElseThrow();
        assertTrue(RelicComposer.relevantToBoon(frugal, always), "a reserve tweak changes an always-on boon");
        Boons.Spec used = pool.entries(AxisType.BOON).stream().map(e -> Boons.get(e.id()).orElse(null))
                .filter(b -> b != null && b.usage() != Boons.Usage.ALWAYS).findFirst().orElseThrow();
        assertFalse(RelicComposer.relevantToBoon(frugal, used), "a boon paid as it's used holds no reserve");
        for (String m : List.of("reduced_cost", "widened", "extended_range", "extended_duration")) {
            assertTrue(pool.require(AxisType.MODIFIER, m).provides().stream().anyMatch(Roles.BOON_MODIFIER_TAGS::contains), m);
        }
    }

    @Test
    void skyPowersAreRareSneakMoves() {
        for (String id : List.of("rain_call", "clear_skies", "stormcall", "eclipse", "dawnbreak")) {
            AxisEntry e = pool.require(AxisType.PAYLOAD, id);
            assertTrue(e.minRarity().atLeast(Rarity.RARE), id);
            assertTrue(PressRules.sneaks(e.effects()), id + " is a sneak move");
            assertTrue(e.excludes().contains(Roles.tag(Roles.REACTIVE)), id);
        }
        assertTrue(pool.require(AxisType.PAYLOAD, "thunderhead").minRarity().atLeast(Rarity.RARE), "as rare as heaven's mark");
    }

    @Test
    void givesTopUpAndTransmutesHaveAnAllowance() {
        EffectSpec quiver = pool.require(AxisType.PAYLOAD, "quiver").effects().get(0);
        int count = quiver.integer("count", 1);
        assertEquals(count, ItemRules.toGive(quiver, 0));
        assertEquals(count - 2, ItemRules.toGive(quiver, 2), "tops up");
        assertEquals(0, ItemRules.toGive(quiver, 40), "a full quiver gets nothing");
        assertEquals(8, ItemRules.toGive(EffectSpec.of("give", "item", "arrow", "count", 8, "top_up", false, "target", "self"), 40));
        assertNotNull(ItemRules.problem(EffectSpec.of("give", "item", "arrow", "top_up", "yes", "target", "self")));
        long gap = (long) (ItemRules.GIVE_GAP_SECONDS * 20);
        assertTrue(ItemRules.giveCooling(0) && ItemRules.giveCooling(gap - 1));
        assertFalse(ItemRules.giveCooling(gap) || ItemRules.giveCooling(-5));

        ItemRules.Budget b = new ItemRules.Budget();
        assertEquals(10, b.take(100, 10));
        assertEquals(ItemRules.TRANSMUTE_BUDGET - 10, b.take(110, 10), "the allowance runs out");
        assertEquals(0, b.take(120, 1));
        b.give(2);
        assertEquals(2, b.take(130, 5), "a stack that didn't turn gives its share back");
        assertEquals(5, b.take(100 + (long) (ItemRules.TRANSMUTE_WINDOW_SECONDS * 20), 5), "a new window, a fresh allowance");
    }

    @Test
    void conditionMotifsThatAlmostAlwaysApplyAreTamed() {
        for (String id : List.of("smiting", "ambush")) {
            EffectSpec fx = pool.require(AxisType.MOTIF, id).rules().get(0).actions().get(0);
            assertTrue(fx.num("multiplier", 2) <= 1.4, id + " starts at most x1.4");
        }
    }
}
