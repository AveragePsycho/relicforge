package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.cast.ProjectileSpec.Look;
import com.jams.relicforge.core.cast.ProjectileSpec.Tweak;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf201: shots as data (core.cast.ProjectileSpec). */
class ProjectileSpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(String delivery, String form, Rarity r, List<String> motifs, List<String> modifiers) {
        return new RelicGenome(7, r, 1, 1.0, delivery, form, List.of("burst_damage"), motifs, modifiers, List.of("fire"),
                List.of(), List.of(), "Test");
    }

    private ProjectileSpec shot(String delivery, Rarity r, String... modifiers) {
        return ProjectileSpec.of(relic(delivery, "", r, List.of(), List.of(modifiers)), pool);
    }

    @Test
    void aFormsShotWinsOverItsDeliverys() {
        ProjectileSpec grenade = ProjectileSpec.of(relic("lobbed_flask", "grenade", Rarity.COMMON, List.of(), List.of()), pool);
        assertEquals(Look.GRENADE, grenade.look());
        assertEquals(com.jams.relicforge.core.conjure.ConjuredSpec.GRENADE_RADIUS, grenade.splash(), 1e-9);
        assertEquals(Look.FLASK, ProjectileSpec.of(relic("lobbed_flask", "flask", Rarity.COMMON, List.of(), List.of()), pool).look());
        // Homing, a built-in modifier, says so as data.
        assertEquals(0, shot("bolt", Rarity.COMMON).homing(), 1e-9);
        assertTrue(shot("bolt", Rarity.COMMON, "homing").homing() > 0);
    }

    @Test
    void newShotsScaleWithRank() {
        assertTrue(shot("piercing_lance", Rarity.MYTHIC).pierce() > shot("piercing_lance", Rarity.UNCOMMON).pierce());
        assertTrue(shot("rebound_orb", Rarity.MYTHIC).bounces() > shot("rebound_orb", Rarity.COMMON).bounces());
        assertTrue(shot("scattershot", Rarity.MYTHIC).count() > shot("scattershot", Rarity.COMMON).count());
        assertTrue(shot("cluster_shot", Rarity.UNCOMMON).fragments() > 0);
        assertTrue(shot("boomerang", Rarity.UNCOMMON).returns());
        assertTrue(shot("sticky_charge", Rarity.UNCOMMON).fuseTicks() > 0 && shot("sticky_charge", Rarity.UNCOMMON).splash() > 0);
    }

    @Test
    void shotModifiersAdd() {
        assertEquals(shot("bolt", Rarity.UNCOMMON).pierce() + 1, shot("bolt", Rarity.UNCOMMON, "piercing").pierce());
        assertEquals(shot("piercing_lance", Rarity.UNCOMMON).pierce() + 1, shot("piercing_lance", Rarity.UNCOMMON, "piercing").pierce());
        assertTrue(shot("bolt", Rarity.UNCOMMON, "rebounding").bounces() > shot("bolt", Rarity.UNCOMMON).bounces());
        assertTrue(shot("bolt", Rarity.UNCOMMON, "splintering").fragments() > shot("bolt", Rarity.UNCOMMON).fragments());
        // Two of a modifier stack.
        assertEquals(shot("bolt", Rarity.UNCOMMON).pierce() + 2, shot("bolt", Rarity.UNCOMMON, "piercing", "piercing").pierce());
    }

    @Test
    void shotModifiersOnlyRollOnShotsTheyChange() {
        RelicGenerator gen = new RelicGenerator(pool);
        Set<String> withPiercing = new HashSet<>();
        for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
            for (long seed = 0; seed < 1500; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of("piercing", "rebounding", "splintering"));
                for (String m : List.of("piercing", "rebounding", "splintering")) {
                    if (!g.modifiers().contains(m)) continue;
                    assertTrue(PowerExplainer.firesShots(g, pool), m + " on " + g.delivery() + "/" + g.form());
                    if (m.equals("piercing")) withPiercing.add(g.delivery());
                    if (m.equals("splintering")) assertNotEquals("boomerang", g.delivery(), "a caught boomerang never bursts");
                    if (m.equals("rebounding")) assertNotEquals("sticky_charge", g.delivery(), "a charge clings, it doesn't glance");
                    if (m.equals("piercing")) assertNotEquals("sticky_charge", g.delivery(), "a charge clings to the first thing it hits");
                }
            }
        }
        assertTrue(withPiercing.contains("bolt"));
        assertFalse(withPiercing.contains("boomerang"), "a boomerang already passes through everything");
    }

    @Test
    void shotsExplainWhatTheyDo() {
        assertTrue(keys(relic("boomerang", "", Rarity.RARE, List.of(), List.of())).containsAll(List.of("shot.returns", "shot.pierce_all")));
        assertTrue(keys(relic("sticky_charge", "", Rarity.RARE, List.of(), List.of())).contains("shot.cling"));
        assertTrue(keys(relic("cluster_shot", "", Rarity.RARE, List.of(), List.of())).containsAll(List.of("shot.splash", "shot.fragments")));
        assertTrue(keys(relic("rebound_orb", "", Rarity.RARE, List.of(), List.of())).contains("shot.bounce"));
        assertTrue(keys(relic("scattershot", "", Rarity.RARE, List.of(), List.of())).contains("delivery.missile.share"));
        assertTrue(keys(relic("bolt", "", Rarity.RARE, List.of(), List.of("piercing"))).contains("shot.pierce"));
        // A plain bolt and a flask say nothing new: their own lines already cover them.
        assertTrue(keys(relic("bolt", "", Rarity.RARE, List.of(), List.of())).stream().noneMatch(k -> k.startsWith("shot.")));
        assertTrue(keys(relic("lobbed_flask", "flask", Rarity.RARE, List.of(), List.of())).stream().noneMatch(k -> k.startsWith("shot.")));
    }

    private List<String> keys(RelicGenome g) {
        return PowerExplainer.explain(g, pool).stream().map(l -> l.key().substring("explain.relicforge.".length())).toList();
    }

    @Test
    void aDatapackWritesItsOwnShot() {
        // A pack delivery: a slow, heavy, homing ball that bursts into fragments.
        AxisEntry e = AxisJson.read(AxisType.DELIVERY, "mypack:comet", Map.of("weight", 5, "provides", List.of("projectile", "missile"),
                "words", List.of("Comet"), "projectile", Map.of("look", "orb", "speed", 0.9, "homing", 0.1, "fragments", 4,
                        "per_tier", Map.of("fragments", 2))));
        assertNull(AxisJson.problem(e));
        AxisPool p = DefaultAxisPool.create();
        p.add(e);
        ProjectileSpec s = ProjectileSpec.of(relic("mypack:comet", "", Rarity.RARE, List.of(), List.of("piercing")), p);
        assertEquals(Look.ORB, s.look());
        assertEquals(0.9, s.speed(), 1e-9);
        assertEquals(0.1, s.homing(), 1e-9);
        assertEquals(8, s.fragments());
        assertEquals(1, s.pierce(), "pack shots take the shot modifiers too");
        // It survives a write and read back.
        AxisEntry back = AxisJson.read(AxisType.DELIVERY, "mypack:comet", AxisJson.write(e, 1));
        assertEquals(e.projectile(), back.projectile());
        // And a pack motif can change any shot: "times" multiplies.
        Tweak faster = Tweak.read(Map.of("times", Map.of("speed", 2.0), "add", Map.of("bounces", 1)));
        ProjectileSpec quick = faster.apply(ProjectileSpec.BOLT, 0);
        assertEquals(3.2, quick.speed(), 1e-9);
        assertEquals(1, quick.bounces());
    }

    @Test
    void typosAndNonsenseAreCaught() {
        AxisEntry typo = AxisJson.read(AxisType.DELIVERY, "typo", Map.of("projectile", Map.of("peirce", 2)));
        assertNotNull(AxisJson.problem(typo));
        AxisEntry badLook = AxisJson.read(AxisType.DELIVERY, "bad", Map.of("projectile", Map.of("look", "banana")));
        assertNotNull(AxisJson.problem(badLook));
        // Out-of-range numbers are held to sane limits rather than refused.
        ProjectileSpec wild = Tweak.read(Map.of("count", 500, "speed", -3, "life", 9999, "falloff", 0)).apply(ProjectileSpec.BOLT, 0);
        assertEquals(12, wild.count());
        assertEquals(0.1, wild.speed(), 1e-9);
        assertEquals(400, wild.lifeTicks());
        assertEquals(0.1, wild.falloff(), 1e-9);
    }

    @Test
    void valuesRoundTrip() {
        for (String d : List.of("bolt", "piercing_lance", "rebound_orb", "cluster_shot", "boomerang", "sticky_charge", "scattershot")) {
            ProjectileSpec s = shot(d, Rarity.FABLED);
            assertEquals(s, ProjectileSpec.fromValues(s.values()), d);
        }
    }

    @Test
    void fansAreCentredOnTheAim() {
        assertArrayEquals(new double[] {0}, ProjectileSpec.BOLT.fan(1), 1e-9);
        assertArrayEquals(new double[] {-3.5, 3.5}, ProjectileSpec.BOLT.fan(2), 1e-9);
        assertArrayEquals(new double[] {-7, 0, 7}, ProjectileSpec.BOLT.fan(3), 1e-9);
    }

    @Test
    void bouncesMirrorInTheSurface() {
        ProjectileSpec s = ProjectileSpec.BOLT.with("bounciness", 0.5);
        double[] r = s.reflect(1, -1, 0, 0, 1, 0); // down onto a floor
        assertArrayEquals(new double[] {0.5, 0.5, 0}, r, 1e-9);
        double[] w = s.reflect(1, 0, 0, -1, 0, 0); // straight into a wall
        assertArrayEquals(new double[] {-0.5, 0, 0}, w, 1e-9);
    }

    @Test
    void fragmentsRingTheNormal() {
        double[][] normals = {{0, 1, 0}, {1, 0, 0}, {0, 0, -1}, {0.6, 0.8, 0}};
        for (double[] n : normals) {
            for (int i = 0; i < 6; i++) {
                double[] d = ProjectileSpec.fragmentDirection(i, 6, n[0], n[1], n[2], 0.5);
                assertEquals(1, Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]), 1e-9);
                double along = d[0] * n[0] + d[1] * n[1] + d[2] * n[2];
                assertEquals(Math.cos(Math.PI / 4), along, 1e-9, "tipped 45 degrees off the normal");
            }
        }
        // Spread evenly: opposite fragments of an even ring cancel across the surface.
        double[] a = ProjectileSpec.fragmentDirection(0, 4, 0, 1, 0, 1), b = ProjectileSpec.fragmentDirection(2, 4, 0, 1, 0, 1);
        assertEquals(0, a[0] + b[0], 1e-9);
        assertEquals(0, a[2] + b[2], 1e-9);
    }

    @Test
    void forceFallsOffWithEachCreaturePassed() {
        ProjectileSpec s = ProjectileSpec.BOLT.with("falloff", 0.8);
        assertEquals(1, s.forceAfter(0), 1e-9);
        assertEquals(0.64, s.forceAfter(2), 1e-9);
        ProjectileSpec frag = shot("cluster_shot", Rarity.RARE).fragment();
        assertEquals(Look.PELLET, frag.look());
        assertEquals(0, frag.fragments(), "fragments never split again");
        assertEquals(0, frag.splash(), 1e-9);
        assertFalse(frag.clings());
    }
}
