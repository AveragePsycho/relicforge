package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.RoleProfile;
import com.jams.relicforge.core.role.Roles;
import com.jams.relicforge.core.role.Triggers;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The role axis: active, reactive and passive relics, hybrids, boons and triggers. */
class RoleTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);
    private final Fusion fusion = new Fusion(pool);

    private RelicGenome relic(Rarity r, long seed) {
        return gen.generate(r, Seeds.mix(seed), Set.of());
    }

    @Test
    void everyRoleRollsMostAreCastAndHybridsStartAtRare() {
        Map<String, Integer> roles = new HashMap<>();
        Map<Rarity, Integer> hybrids = new HashMap<>();
        Set<String> boons = new HashSet<>(), triggers = new HashSet<>(), pairs = new HashSet<>();
        int n = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 2000; seed++) {
                RelicGenome g = relic(r, seed);
                assertNull(CoreTestSupport.firstIncoherence(pool, g), g.toString());
                for (String role : g.roles()) roles.merge(role, 1, Integer::sum);
                if (g.isHybrid()) {
                    hybrids.merge(r, 1, Integer::sum);
                    pairs.add(String.join("+", g.roles()));
                }
                if (g.isPassive()) boons.add(g.boon());
                if (g.isReactive()) triggers.add(g.trigger());
                n++;
            }
        }
        System.out.printf("  roles over %d relics: %s; hybrids by rarity %s; pairs %s%n", n, roles, hybrids, pairs);
        assertTrue(roles.get("active") > n * 0.6, "most relics are cast");
        assertTrue(roles.get("reactive") > n * 0.1 && roles.get("passive") > n * 0.1);
        assertFalse(hybrids.containsKey(Rarity.COMMON) || hybrids.containsKey(Rarity.UNCOMMON));
        assertTrue(hybrids.get(Rarity.MYTHIC) > hybrids.get(Rarity.RARE), "hybrids grow commoner with rarity");
        assertTrue(pairs.contains("active+reactive") || pairs.contains("reactive+active"));
        assertTrue(pairs.contains("passive+reactive") || pairs.contains("reactive+passive"));
        assertFalse(pairs.contains("active+passive") || pairs.contains("passive+active"), "never cast and always on at once");
        Set<String> all = new HashSet<>(Boons.ids());
        all.addAll(Boons.dataIds());
        // (rf281: a Backrooms floor's boons and triggers roll only on its own relics, FloorStockTest.)
        all.removeIf(id -> pool.get(com.jams.relicforge.core.axis.AxisType.BOON, id).filter(com.jams.relicforge.core.axis.AxisEntry::hasOrigin).isPresent());
        assertEquals(all, boons, "every boon rolls");
        Set<String> allTriggers = new HashSet<>();
        for (com.jams.relicforge.core.axis.AxisEntry e : pool.entries(com.jams.relicforge.core.axis.AxisType.TRIGGER)) if (!e.hasOrigin()) allTriggers.add(e.id());
        assertEquals(allTriggers, triggers, "every trigger rolls (rf241: the data ones too)");
    }

    @Test
    void reactiveRelicsFireOnceAndPassivesHaveNothingToFire() {
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 2000; seed++) {
                RelicGenome g = relic(r, seed);
                if (g.isReactive()) {
                    AxisEntry d = pool.require(AxisType.DELIVERY, g.delivery());
                    for (String t : Roles.REACTIVE_EXCLUDES) assertFalse(d.provides().contains(t), g.delivery() + " on a reactive relic");
                    assertFalse(g.hasForm());
                }
                if (!g.hasDelivery()) {
                    assertTrue(g.isPassive() && g.roles().size() == 1);
                    // rf386: its only motifs are its boon's own (the minimap's), and a shift may add one of those.
                    assertTrue(g.payloads().isEmpty());
                    for (String m : g.motifs()) assertNotNull(com.jams.relicforge.core.nav.MapMotif.byId(m), m + " on a pure passive");
                    for (Mutation m : g.dormant()) {
                        if (m.kind() == Mutation.Kind.ADD_ENTRY) {
                            assertEquals("minimap", g.boon(), "only a minimap's shifts add entries");
                            assertNotNull(com.jams.relicforge.core.nav.MapMotif.byId(m.entryId()));
                        }
                        assertNotEquals(Mutation.Kind.EXTRA_TARGET, m.kind());
                    }
                }
            }
        }
    }

    @Test
    void boonsCostWhatTheirUsageSaysAndRarerIsCheaperAndStronger() {
        for (String boon : Boons.ids()) {
            Boons.Spec spec = Boons.get(boon).orElseThrow();
            double lastPrice = Double.MAX_VALUE, lastMagnitude = -1;
            for (Rarity r : Rarity.values()) {
                RelicGenome g = new RelicGenome(1, r, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of("fire"), List.of(),
                        List.of(), "x", List.of("passive"), "", boon);
                RoleProfile rp = RoleProfile.of(g, pool);
                double price = switch (spec.usage()) {
                    case ALWAYS -> rp.reserveShare();
                    case PER_USE -> rp.useCost();
                    case SUSTAINED -> rp.costPerSecond();
                };
                assertTrue(price > 0, boon + " costs something");
                assertTrue(price < lastPrice, boon + " is cheaper at " + r);
                assertTrue(rp.reserveShare() <= RoleProfile.MAX_RESERVE);
                assertTrue(rp.magnitude() >= lastMagnitude && rp.magnitude() <= spec.cap() + 1e-9, boon + " grows to its cap");
                lastPrice = price;
                lastMagnitude = rp.magnitude();
            }
        }
        RelicGenome plain = new RelicGenome(1, Rarity.RARE, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of("earth"),
                List.of(), List.of(), "x", List.of("passive"), "", "ore_sense");
        RelicGenome wide = new RelicGenome(1, Rarity.RARE, 1, 1.0, "", "", List.of(), List.of(), List.of("widened"), List.of("earth"),
                List.of(), List.of(), "x", List.of("passive"), "", "ore_sense");
        assertTrue(RoleProfile.of(wide, pool).magnitude() > RoleProfile.of(plain, pool).magnitude());
    }

    @Test
    void triggersWaitLongerThanACastWould() {
        for (long seed = 0; seed < 3000; seed++) {
            RelicGenome g = relic(Rarity.RARE, seed);
            if (!g.isReactive()) continue;
            RoleProfile rp = RoleProfile.of(g, pool);
            CastProfile cp = CastProfile.of(g, pool);
            int min = Triggers.of(g.trigger(), pool).minCooldown();
            assertTrue(rp.triggerCooldownTicks() >= min && rp.triggerCooldownTicks() >= cp.cooldownTicks(), g.toString());
            assertTrue(rp.triggerCost() > 0);
        }
    }

    @Test
    void forgingMixedRolesMakesHybridsFromRareUp() {
        RelicGenome active = null, reactive = null, passive = null;
        for (long seed = 0; seed < 5000 && (active == null || reactive == null || passive == null); seed++) {
            RelicGenome g = relic(Rarity.UNCOMMON, seed);
            if (g.roles().equals(List.of("active")) && active == null) active = g;
            if (g.roles().equals(List.of("reactive")) && reactive == null) reactive = g;
            if (g.roles().equals(List.of("passive")) && passive == null) passive = g;
        }
        // Uncommon + Uncommon forges a Rare: two roles that can share a relic both come through.
        RelicGenome hybrid = fusion.fuse(List.of(active, reactive), 7);
        assertEquals(Rarity.RARE, hybrid.rarity());
        assertEquals(2, hybrid.roles().size(), hybrid.toString());
        assertTrue(hybrid.isActive() && hybrid.isReactive());
        assertNull(CoreTestSupport.firstIncoherence(pool, hybrid));
        assertEquals(hybrid, fusion.fuse(List.of(reactive, active), 7), "order never matters");

        RelicGenome glide = fusion.fuse(List.of(passive, reactive), 7);
        assertTrue(glide.isPassive() && glide.isReactive(), glide.toString());
        assertEquals(passive.boon(), glide.boon(), "the boon comes through");
        assertEquals(reactive.trigger(), glide.trigger(), "the trigger comes through");
        assertNull(CoreTestSupport.firstIncoherence(pool, glide));

        RelicGenome cast = fusion.fuse(List.of(active, passive), 7);
        assertEquals(1, cast.roles().size(), "cast and always-on never share a relic");
        assertNull(CoreTestSupport.firstIncoherence(pool, cast));

        // Two pure passives forge a pure passive with one of their boons.
        RelicGenome other = null;
        for (long seed = 5000; seed < 20000 && other == null; seed++) {
            RelicGenome g = relic(Rarity.UNCOMMON, seed);
            if (g.roles().equals(List.of("passive"))) other = g;
        }
        RelicGenome both = fusion.fuse(List.of(passive, other), 3);
        assertEquals(List.of("passive"), both.roles());
        assertFalse(both.hasDelivery());
        assertTrue(both.boon().equals(passive.boon()) || both.boon().equals(other.boon()));
        assertNull(CoreTestSupport.firstIncoherence(pool, both));

        // Lots of random forgings stay coherent.
        for (long s = 0; s < 400; s++) {
            List<RelicGenome> in = new ArrayList<>();
            for (int i = 0; i < 2 + (int) (s % 4); i++) in.add(relic(Rarity.values()[(int) ((s + i) % 3)], s * 7 + i));
            RelicGenome out = fusion.fuse(in, s);
            assertNull(CoreTestSupport.firstIncoherence(pool, out), out.toString());
        }
    }

    @Test
    void namesAndExplanationsSayHowARelicIsUsed() {
        int checked = 0;
        for (long seed = 0; seed < 3000; seed++) {
            RelicGenome g = relic(Rarity.FABLED, seed);
            List<PowerExplainer.Line> lines = PowerExplainer.explain(g, pool);
            String first = lines.get(0).key();
            if (g.isPassive()) {
                assertTrue(first.startsWith("explain.relicforge.role.passive."), first);
                String noun = g.name().substring(g.name().lastIndexOf(' ') + 1);
                assertTrue(pool.require(AxisType.BOON, g.boon()).words().contains(noun), "named for its boon: " + g.name());
            }
            if (g.isReactive()) {
                assertTrue(lines.stream().anyMatch(l -> l.key().equals("explain.relicforge.role.reactive")));
                String word = g.name().split(" ")[0];
                assertTrue(pool.require(AxisType.TRIGGER, g.trigger()).words().contains(word), "named for its trigger: " + g.name());
            }
            if (!g.isActive()) assertTrue(lines.stream().noneMatch(l -> l.key().startsWith("explain.relicforge.cast.")), "not cast: " + g.name());
            checked++;
        }
        assertTrue(checked > 0);
    }

    @Test
    void relicsFromBeforeRolesAreActive() {
        RelicGenome old = new RelicGenome(5, Rarity.COMMON, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), List.of(),
                List.of("fire"), List.of(), List.of(), "Old Bolt");
        assertEquals(List.of("active"), old.roles());
        assertTrue(old.isActive() && !old.isReactive() && !old.isPassive());
        assertEquals(old.roles(), old.withLevel(4).roles());
    }
}
