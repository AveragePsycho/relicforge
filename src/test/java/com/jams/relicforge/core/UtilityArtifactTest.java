package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.DefaultArtifactPool;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * rf322 (utility artifacts, polish package 24b): the Staff Key, Sodium Lantern and Dowsing Compass roll only when asked
 * for, carry working numbers that grow with rank, take only utility affixes, and the key starts at uncommon.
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
                assertTrue(p.number("duration") > 0 || p.number("range") > 0, k + " does something");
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
}
