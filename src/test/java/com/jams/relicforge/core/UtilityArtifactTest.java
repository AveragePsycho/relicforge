package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.artifact.RebreatherRules;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * rf322 (utility artifacts, polish package 24b): the Staff Key, Sodium Lantern and Dowsing Compass roll only when asked
 * for, carry working numbers that grow with rank, take only utility affixes, and the key starts at uncommon. Abyss step 3:
 * the Rebreather is grown only from gills (which make no other utility piece), and its breath is about half a full one.
 */
class UtilityArtifactTest {
    private static final ArtifactPool POOL = DefaultArtifactPool.create();
    private static final ArtifactGenerator GEN = new ArtifactGenerator(POOL);

    @Test
    void utilityNeverDropsUnasked() {
        for (ArtifactGenerator.Source s : ArtifactGenerator.Source.values()) {
            for (long seed = 0; seed < 400; seed++) {
                Optional<ArtifactGenome> g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.RARE, s));
                g.ifPresent(a -> assertNotEquals(ArtifactCategory.UTILITY, a.kind().category, s + " rolled " + a.kind()));
            }
        }
    }

    @Test
    void everyUtilityKindRollsWithWorkingNumbers() {
        for (ArtifactKind k : ArtifactKind.values()) {
            if (k.category != ArtifactCategory.UTILITY) continue;
            for (long seed = 0; seed < 60; seed++) {
                ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE).kind(k))
                        .orElseThrow(() -> new AssertionError("no " + k));
                ArtifactProfile p = ArtifactProfile.of(g, POOL);
                assertTrue(p.number("charges") >= 1, k + " charges");
                assertTrue(p.number("recharge") > 0, k + " recharge");
                assertTrue(p.number("duration") > 0 || p.number("range") > 0 || p.number("air") > 0, k + " does something");
                assertEquals(p.number("charges"), p.number("durability"), k + ": durability is its charges");
                for (ArtifactGenome.Affix a : g.affixes()) {
                    assertTrue(a.id().startsWith("utility_"), k + " took a gear affix " + a.id());
                }
            }
        }
    }

    @Test
    void theKeyStartsAtUncommon() {
        assertTrue(GEN.generate(1, ArtifactGenerator.Request.of(Rarity.COMMON, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.KEY)).isEmpty());
        assertTrue(GEN.generate(1, ArtifactGenerator.Request.of(Rarity.UNCOMMON, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.KEY)).isPresent());
    }

    @Test
    void aDepartmentHeadsKeyCanBeMadeOfItsFixture() {
        for (String m : new String[]{"hotel_room_key", "locker_key", "headlight_lens", "pressure_gauge"}) {
            ArtifactGenome g = GEN.generate(7, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                    .kind(ArtifactKind.KEY).material(m)).orElseThrow(() -> new AssertionError("no key of " + m));
            assertEquals(m, g.material());
        }
    }

    @Test
    void betterRanksGiveMoreCharges() {
        double common = 0, rare = 0;
        for (long seed = 0; seed < 200; seed++) {
            var req = ArtifactGenerator.Request.of(Rarity.COMMON, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.LANTERN);
            common += ArtifactProfile.of(GEN.generate(seed, req).orElseThrow(), POOL).number("charges");
            rare += ArtifactProfile.of(GEN.generate(seed, req.rarity(Rarity.RARE)).orElseThrow(), POOL).number("charges");
        }
        assertTrue(rare > common, "rare " + rare + " vs common " + common);
        System.out.printf("  lantern charges over 200: common avg %.2f, rare avg %.2f%n", common / 200, rare / 200);
    }

    @Test
    void theRebreatherIsGrownOnlyFromGills() {
        ArtifactMaterial gill = POOL.material("facsimile_gill").orElseThrow();
        assertTrue(gill.fits(ArtifactKind.REBREATHER));
        for (ArtifactKind k : new ArtifactKind[]{ArtifactKind.KEY, ArtifactKind.LANTERN, ArtifactKind.COMPASS}) {
            assertFalse(gill.fits(k), "gills make no " + k);
        }
        assertTrue(gill.fits(ArtifactKind.RING), "gills still make trinkets");
        for (String m : DefaultArtifactPool.UTILITY_MATERIALS) {
            if (!m.equals("facsimile_gill")) assertFalse(POOL.material(m).orElseThrow().fits(ArtifactKind.REBREATHER), m + " made a rebreather");
        }
        for (Rarity r : new Rarity[]{Rarity.COMMON, Rarity.RARE, Rarity.MYTHIC}) {
            for (long seed = 0; seed < 40; seed++) {
                ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(r, ArtifactGenerator.Source.FORGE).kind(ArtifactKind.REBREATHER))
                        .orElseThrow(() -> new AssertionError("no rebreather at " + r));
                assertEquals("facsimile_gill", g.material());
                assertEquals("gill_rebreather", g.base());
            }
        }
        // Three gills at the Hearth (workshop.HearthPlan offers every kind its material fits): a Rebreather. Not of iron.
        assertTrue(GEN.generate(3, ArtifactGenerator.Request.of(Rarity.COMMON, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.REBREATHER).material("facsimile_gill")).isPresent());
        assertTrue(GEN.generate(3, ArtifactGenerator.Request.of(Rarity.RARE, ArtifactGenerator.Source.FORGE)
                .kind(ArtifactKind.REBREATHER).material("iron")).isEmpty(), "an iron rebreather");
    }

    @Test
    void aBreathIsAboutHalfAndDeepLungsGiveMore() {
        double plain = 0, deep = 0;
        int plainN = 0, deepN = 0;
        for (long seed = 0; seed < 300; seed++) {
            ArtifactGenome g = GEN.generate(seed, ArtifactGenerator.Request.of(Rarity.UNCOMMON, ArtifactGenerator.Source.FORGE)
                    .kind(ArtifactKind.REBREATHER)).orElseThrow();
            ArtifactProfile p = ArtifactProfile.of(g, POOL);
            double air = p.number("air");
            assertTrue(air >= 100 && air <= ArtifactProfile.MAX_AIR, "air " + air);
            assertTrue(p.number("charges") >= 2, "charges " + p.number("charges"));
            assertTrue(p.number("range") == 0 && p.number("duration") == 0, "a rebreather has no reach or duration");
            boolean lungs = g.affixes().stream().anyMatch(a -> a.id().equals("utility_deep_lungs"));
            if (lungs) {
                deep += air;
                deepN++;
            } else {
                plain += air;
                plainN++;
            }
            for (ArtifactGenome.Affix a : g.affixes()) {
                assertFalse(a.id().equals("utility_far_seeing") || a.id().equals("utility_long_burning"), "took " + a.id());
            }
        }
        assertTrue(deepN > 0 && plainN > 0, "deep " + deepN + ", plain " + plainN);
        assertTrue(deep / deepN > plain / plainN, "deep lungs " + deep / deepN + " vs " + plain / plainN);
        System.out.printf("  rebreather air over 300 uncommon: plain avg %.1f, deep-lunged avg %.1f%n", plain / plainN, deep / deepN);
    }

    @Test
    void breathingAndSeeping() {
        assertEquals(150, RebreatherRules.breathe(0, 300, 150));
        assertEquals(150, RebreatherRules.breathe(-15, 300, 150), "drowning counts as empty");
        assertEquals(300, RebreatherRules.breathe(250, 300, 150), "never past full");
        // Held under water: a point back every other tick, so twenty ticks of vanilla's drain cost ten.
        int air = 300;
        for (long t = 0; t < 20; t++) {
            air -= 1;
            if (RebreatherRules.seeps(true, air, 300, t)) air += 1;
        }
        assertEquals(290, air);
        assertFalse(RebreatherRules.seeps(false, 100, 300, 0), "only under water");
        assertFalse(RebreatherRules.seeps(true, 300, 300, 0), "not past full");
    }
}
