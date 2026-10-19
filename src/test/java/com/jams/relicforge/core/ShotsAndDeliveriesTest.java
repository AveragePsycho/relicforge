package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.cast.ProjectileSpec.Look;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf257: the shots and delivery settings put to use (player-side package 7). */
class ShotsAndDeliveriesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    /** What the pass added; each has a demo relic. */
    private static final List<String> DELIVERIES = List.of("magic_missile", "arrow_storm", "death_orb", "limpet_mine",
            "dragons_breath", "nova", "railshot", "searing_lance", "long_blink", "tight_arc", "thornring", "meteor");
    private static final List<String> MOTIFS = List.of("velocity", "hail", "carom");
    private static final List<String> MODIFIERS = List.of("narrowed", "flared", "leaping");

    private static RelicGenome relic(String delivery, List<String> motifs, List<String> modifiers) {
        return new RelicGenome(7, Rarity.UNCOMMON, 1, 1.0, delivery, "", List.of("burst_damage"), motifs, modifiers,
                List.of("fire"), List.of(), List.of(), "Test");
    }

    private static RuleBook book(ProfileModifier... mods) {
        return new RuleBook(List.of(), List.of(mods));
    }

    @Test
    void everyNewEntryHasADemo() {
        List<String> demos = DemoRelics.ids();
        for (List<String> ids : List.of(DELIVERIES, MOTIFS, MODIFIERS)) for (String id : ids) assertTrue(demos.contains(id), id + " has a demo");
        assertEquals(Rarity.RARE, pool.get(AxisType.DELIVERY, "meteor").get().minRarity(), "sky powers stay rare");
    }

    @Test
    void theNewShotsFlyTheirOwnWay() {
        ProjectileSpec missile = ProjectileSpec.of(relic("magic_missile", List.of(), List.of()), pool);
        assertEquals(Look.DART, missile.look());
        assertTrue(missile.count() >= 3);
        assertTrue(missile.homing() > 0);
        ProjectileSpec storm = ProjectileSpec.of(relic("arrow_storm", List.of(), List.of()), pool);
        assertEquals(Look.ARROW, storm.look());
        assertTrue(storm.drops());
        ProjectileSpec mine = ProjectileSpec.of(relic("limpet_mine", List.of(), List.of()), pool);
        assertEquals(Look.MINE, mine.look());
        assertTrue(mine.trips(), "a mine trips when a creature comes near");
        assertEquals(Look.GLOBE, ProjectileSpec.of(relic("death_orb", List.of(), List.of()), pool).look());
        assertFalse(ProjectileSpec.of(relic("bolt", List.of(), List.of()), pool).drops());
    }

    @Test
    void rainLandsInsideItsPatch() {
        int n = 12;
        double patch = ProjectileSpec.dropPatch(n);
        for (int i = 0; i < n; i++) {
            double[] o = ProjectileSpec.dropOffset(i, n);
            assertTrue(Math.hypot(o[0], o[1]) <= patch + 1e-9, "shot " + i);
            assertArrayEquals(o, ProjectileSpec.dropOffset(i, n), 1e-12);
        }
    }

    @Test
    void shotMotifsTweakTheShot() {
        ProjectileSpec bolt = ProjectileSpec.of(relic("bolt", List.of(), List.of()), pool);
        assertTrue(ProjectileSpec.of(relic("bolt", List.of("velocity"), List.of()), pool).speed() > bolt.speed());
        assertTrue(ProjectileSpec.of(relic("bolt", List.of("hail"), List.of()), pool).count() > bolt.count());
        ProjectileSpec carom = ProjectileSpec.of(relic("bolt", List.of("carom"), List.of()), pool);
        assertTrue(carom.bounces() > bolt.bounces());
        assertTrue(carom.caromAfter(2) > carom.caromAfter(0));
    }

    @Test
    void artifactShotStatsRespectTheirScope() {
        Scope missiles = new Scope(Set.of("missile"), Set.of(), Set.of("clings"));
        RuleBook more = book(ProfileModifier.add("bounces", 1, missiles), ProfileModifier.add("pierce", 1, Scope.anyOf("missile")),
                ProfileModifier.add("fragments", 2, Scope.anyOf("missile")));
        RelicGenome bolt = relic("bolt", List.of(), List.of());
        ProjectileSpec plain = ProjectileSpec.of(bolt, pool);
        ProjectileSpec boosted = ProjectileSpec.of(bolt, pool, more);
        assertEquals(plain.bounces() + 1, boosted.bounces());
        assertEquals(plain.pierce() + 1, boosted.pierce());
        assertEquals(plain.fragments() + 2, boosted.fragments());

        RelicGenome boomerang = relic("boomerang", List.of(), List.of());
        assertEquals(ProjectileSpec.of(boomerang, pool).pierce(), ProjectileSpec.of(boomerang, pool, more).pierce(),
                "a returning shot doesn't pierce from gear");
        RelicGenome mine = relic("limpet_mine", List.of(), List.of());
        assertEquals(ProjectileSpec.of(mine, pool).bounces(), ProjectileSpec.of(mine, pool, more).bounces(),
                "a clinging shot doesn't bounce");
    }

    @Test
    void modifiersTuneAngleAndHop() {
        CastProfile cone = CastProfile.of(relic("cone", List.of(), List.of()), pool);
        CastProfile narrow = CastProfile.of(relic("cone", List.of(), List.of("narrowed")), pool);
        assertTrue(cone.angle() > 0);
        assertTrue(narrow.angle() < cone.angle() && narrow.range() > cone.range(), "narrower and longer");
        CastProfile chain = CastProfile.of(relic("chain", List.of(), List.of()), pool);
        assertTrue(CastProfile.of(relic("chain", List.of(), List.of("leaping")), pool).hop() > chain.hop());
        assertEquals(0, CastProfile.of(relic("bolt", List.of(), List.of()), pool).angle(), 1e-9);
        assertEquals(0, CastProfile.of(relic("bolt", List.of(), List.of()), pool).hop(), 1e-9);
    }

    @Test
    void looksOnlyFitTheirShapes() {
        assertNull(DeliverySpec.problem(DeliverySpec.of("cone", "breath")));
        assertNotNull(DeliverySpec.problem(DeliverySpec.of("ray", "breath")));
        assertNull(DeliverySpec.problem(DeliverySpec.of("area", "meteor")));
        assertNotNull(DeliverySpec.problem(DeliverySpec.of("touch", "meteor")));
    }

    @Test
    void theExplainerSaysHowTheyLand() {
        assertTrue(keys(relic("arrow_storm", List.of(), List.of())).contains("explain.relicforge.shot.drop"));
        assertTrue(keys(relic("limpet_mine", List.of(), List.of())).contains("explain.relicforge.shot.trip"));
        assertTrue(keys(relic("meteor", List.of(), List.of())).contains("explain.relicforge.delivery.look.meteor"));
        assertTrue(keys(relic("bolt", List.of("velocity"), List.of())).contains("explain.relicforge.motif.velocity"));
    }

    private List<String> keys(RelicGenome g) {
        return PowerExplainer.explain(g, pool).stream().map(PowerExplainer.Line::key).toList();
    }
}
