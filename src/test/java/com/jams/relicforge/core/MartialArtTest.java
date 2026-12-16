package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.LeapPlan;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.MartialRules;
import com.jams.relicforge.core.martial.WeaponClass;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MartialArtTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    private static RelicGenome with(String delivery, Rarity r) {
        return new RelicGenome(1, r, 1, 1.0, delivery, List.of("burst_damage"), List.of(), List.of(),
                List.of("fire"), List.of(), List.of(), "Test");
    }

    @Test
    void everyArtIsAStaminaDeliveryInThePool() {
        for (MartialArt a : MartialArt.values()) {
            AxisEntry e = pool.get(AxisType.DELIVERY, a.id).orElseThrow(() -> new AssertionError(a.id + " missing"));
            assertTrue(e.provides().containsAll(Set.of("physical", "martial")), a.id + " tags " + e.provides());
            assertEquals(a.minRarity, e.minRarity(), a.id);
            CastProfile cp = CastProfile.of(with(a.id, Rarity.MYTHIC), pool);
            assertEquals(ResourceKind.STAMINA, cp.resource(), a.id);
            assertTrue(cp.cooldownTicks() >= a.cooldown, a.id + " cooldown " + cp.cooldownTicks());
            assertEquals(a.mode == MartialArt.Mode.CHANNEL ? CastMode.CHANNEL : CastMode.INSTANT, cp.mode(), a.id);
        }
    }

    @Test
    void theAttacksNowMatchTheCasters() {
        // Jams: as many attack deliveries as caster ones. Stamina deliveries that strike are the martial arts plus the
        // older physical ones (dash strike, thrown spear); the casters are the combat deliveries that cost Mana.
        long attacks = pool.entries(AxisType.DELIVERY).stream().filter(e -> e.provides().contains("physical")).count();
        assertTrue(attacks >= 20, "only " + attacks + " physical deliveries");
    }

    @Test
    void everyArtRollsAndTheMythicsOnlyAtMythic() {
        Set<String> seen = new HashSet<>();
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 3000; seed++) {
                RelicGenome g = generator.generate(r, seed, Set.of());
                seen.add(g.delivery());
                if (r != Rarity.MYTHIC) {
                    assertNotEquals("severance", g.delivery());
                    assertNotEquals("thousand_cuts", g.delivery());
                }
            }
        }
        for (MartialArt a : MartialArt.values()) {
            // The Bloom's two carry their strains' origins: they never roll on an ordinary relic.
            if (a.bloom()) assertTrue(!seen.contains(a.id), a.id + " rolled without its origin");
            else assertTrue(seen.contains(a.id), a.id + " never rolled");
        }
    }

    @Test
    void echoesNeverRepeatAnArt() {
        for (long seed = 0; seed < 3000; seed++) {
            RelicGenome g = generator.generate(Rarity.FABLED, seed, Set.of());
            if (MartialArt.is(g.delivery())) assertFalse(g.activeMotifs().contains("echo_recast"), g.delivery());
        }
    }

    @Test
    void favouredWeaponsHitHarder() {
        assertTrue(MartialRules.affinity(MartialArt.HEAVY_BLOW, WeaponClass.HAMMER) > 1);
        assertEquals(1.0, MartialRules.affinity(MartialArt.HEAVY_BLOW, WeaponClass.DAGGER), 1e-9, "no bonus off its weapons");
        assertTrue(MartialArt.WARCRY.affinity.isEmpty());
        assertEquals(WeaponClass.FISTS, WeaponClass.ofForm("gauntlet"));
        assertEquals(WeaponClass.POLEARM, WeaponClass.ofForm("halberd"));
        assertTrue(MartialRules.heavyWeapon(2) > MartialRules.heavyWeapon(1));
        assertEquals(MartialRules.heavyWeapon(2), MartialRules.heavyWeapon(5), 1e-9, "capped");
        assertEquals(1.0, MartialRules.executeScale(0), 1e-9, "nothing extra on a fresh foe");
        assertTrue(MartialRules.executeScale(0.9) > MartialRules.executeScale(0.5));
    }

    @Test
    void everyMotionPlays() {
        for (MartialArt a : MartialArt.values()) {
            for (ArtMotion.Phase p : ArtMotion.Phase.values()) {
                ArtMotion m = ArtMotion.of(a, p, 5, false);
                assertTrue(m.duration() > 0, a + " " + p);
                boolean cuts = false;
                for (float t = 0; t <= m.duration(); t += 0.25f) cuts |= m.cutting(t);
                // A warcry is a shout, a riposte's strike is its guard (the counter is its follow-up), and a leap
                // slam's blow is the landing (its follow-up).
                if (p == ArtMotion.Phase.STRIKE && a != MartialArt.WARCRY && a != MartialArt.RIPOSTE && a != MartialArt.LEAP_SLAM)
                    assertTrue(cuts, a + " strikes without a cut");
            }
        }
        // A flurry throws as many cuts as it's told.
        ArtMotion f = ArtMotion.of(MartialArt.FLURRY, ArtMotion.Phase.STRIKE, 7, false);
        int strokes = 0;
        boolean was = false;
        for (float t = 0; t <= f.duration(); t += 0.1f) {
            boolean c = f.cutting(t);
            if (c && !was) strokes++;
            was = c;
        }
        assertEquals(7, strokes);
    }

    @Test
    void theWeaponTipFollowsTheArm() {
        // At rest the hand is at the right hip and the blade points ahead of it, as the model holds a sword.
        double[] rest = ArtMotion.weapon(ArtMotion.Pose.REST, 1.0, false);
        assertTrue(rest[0] < 0, "the right hand is on the body's right");
        assertTrue(rest[1] > 0.7 && rest[1] < 1.1, "the hand is at the hip: " + rest[1]);
        assertTrue(rest[5] > rest[2] + 0.3, "the point is ahead of the hand");
        // Wound up overhead, the hand is above the head and the blade hangs back behind it.
        ArtMotion heavy = ArtMotion.of(MartialArt.HEAVY_BLOW, ArtMotion.Phase.DRAW, 0, true);
        double[] up = ArtMotion.weapon(heavy.pose(10), 1.0, false);
        assertTrue(up[1] > 1.85, "the hand is overhead: " + up[1]);
        assertTrue(up[5] < -0.5, "the blade hangs behind: " + up[5]);
        // The blow comes down in front.
        ArtMotion strike = ArtMotion.of(MartialArt.HEAVY_BLOW, ArtMotion.Phase.STRIKE, 0, true);
        double[] down = ArtMotion.weapon(strike.pose(4), 1.0, false);
        assertTrue(down[5] > 0.6, "the blow ends in front: z " + down[5]);
        // Facing +z (yaw 0) the body's left is +x; facing +x (yaw -90) it's -z.
        double[] w = ArtMotion.toWorld(1, 0, 0, -90);
        assertEquals(0, w[0], 1e-9);
        assertEquals(-1, w[2], 1e-9);
    }

    @Test
    void aLeapLandsWhereItWasAimed() {
        for (double d : new double[]{2, 5, 10}) {
            for (double drop : new double[]{-3, 0, 2}) {
                LeapPlan.Plan p = LeapPlan.plan(d, drop);
                assertEquals(d, LeapPlan.distance(p.horizontal(), p.ticks()), 1e-6, "distance " + d);
                if (p.vertical() > 0.42 + 1e-9 && p.vertical() < 1.6 - 1e-9)
                    assertEquals(drop, LeapPlan.height(p.vertical(), p.ticks()), 1e-3, "drop " + drop + " over " + d);
            }
        }
    }
}
