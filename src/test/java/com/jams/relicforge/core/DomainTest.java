package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.DomainRite;
import com.jams.relicforge.core.rite.DomainRules;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.SignatureText;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Domain establishment (rf89): the rite, its shell and its rules. */
class DomainTest {

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", List.of("burst_damage"), List.of(), List.of(), elements,
                List.of(), List.of(), "Test", List.of("active"), "", "");
    }

    @Test
    void theExpansionDeliveryEstablishesADomainOnMythicRelicsOnly() {
        assertEquals(Set.of(DomainRite.ID), Rites.castKinds("domain_expansion"));
        assertEquals(Rarity.MYTHIC, DefaultAxisPool.create().require(AxisType.DELIVERY, "domain_expansion").minRarity());
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome g = relic(seed, Rarity.MYTHIC, "domain_expansion", List.of(seed % 2 == 0 ? "earth" : "void"));
            Rite rite = g.signature().rite();
            assertEquals(DomainRite.ID, rite.kind(), g.signature().describe());
            assertEquals(Rite.CAST, rite.trigger());
            assertTrue(rite.integer("radius", 0) >= 8 && rite.integer("radius", 0) <= 11);
            assertTrue(rite.num("beat", 0) >= 1.25 && rite.num("beat", 0) <= 2.0);
            assertTrue(rite.num("share", 0) >= 0.5 && rite.num("share", 0) <= 0.8);
            assertTrue(rite.integer("burnout", 0) >= 26 && rite.integer("burnout", 0) <= 40);
            assertEquals(0, rite.cooldownSeconds());
            assertTrue(g.signature().name().toLowerCase(java.util.Locale.ROOT).startsWith("the "), g.signature().name());
            for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) {
                assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
            }
            // Nothing else ever rolls it by affinity.
            Rite other = relic(seed, Rarity.MYTHIC, "bolt", List.of("earth")).signature().rite();
            assertNotEquals(DomainRite.ID, other.kind());
        }
    }

    @Test
    void theShellSealsTheBallWithNoGaps() {
        for (int r = 6; r <= 12; r++) {
            List<DomainRules.Cell> shell = DomainRules.shell(r);
            Set<Long> walls = new HashSet<>();
            for (DomainRules.Cell c : shell) walls.add(key(c.dx(), c.dy(), c.dz()));
            // Flood from the centre through open blocks (face to face): it never leaves the ball.
            int bound = r + 3;
            Set<Long> seen = new HashSet<>();
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            queue.add(new int[]{0, 0, 0});
            seen.add(key(0, 0, 0));
            while (!queue.isEmpty()) {
                int[] p = queue.poll();
                assertTrue(p[0] * p[0] + p[1] * p[1] + p[2] * p[2] <= (r + 0.5) * (r + 0.5), "leak at radius " + r);
                int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                for (int[] s : steps) {
                    int x = p[0] + s[0], y = p[1] + s[1], z = p[2] + s[2];
                    if (Math.abs(x) > bound || Math.abs(y) > bound || Math.abs(z) > bound) fail("escaped at radius " + r);
                    long k = key(x, y, z);
                    if (walls.contains(k) || !seen.add(k)) continue;
                    queue.add(new int[]{x, y, z});
                }
            }
            // inShell agrees with the shell, block for block.
            for (int x = -r - 2; x <= r + 2; x++) for (int y = -r - 2; y <= r + 2; y++) for (int z = -r - 2; z <= r + 2; z++) {
                assertEquals(walls.contains(key(x, y, z)), DomainRules.inShell(x, y, z, r));
            }
            // A room to stand in: everything within r - 1 of the centre is open.
            for (DomainRules.Cell c : shell) {
                assertTrue(c.dx() * c.dx() + c.dy() * c.dy() + c.dz() * c.dz() > (r - 1.0) * (r - 1.0));
            }
            // It closes from the ground up, the crown last, and the crown is the top of it.
            int maxWall = 0, minCrown = Integer.MAX_VALUE;
            for (DomainRules.Cell c : shell) {
                if (c.crown()) minCrown = Math.min(minCrown, c.delay());
                else maxWall = Math.max(maxWall, c.delay());
                if (c.dy() <= 0) assertEquals(0, c.delay());
                assertEquals(c.dy() >= DomainRules.CROWN_FROM * r, c.crown());
            }
            assertTrue(minCrown >= maxWall - 3, "the crown closes after the walls");
            assertEquals(DomainRules.CLOSE_TICKS, shell.get(shell.size() - 1).delay());
        }
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 20) | ((long) (y + 512) << 10) | (z + 512);
    }

    @Test
    void insideAndOutsideLeaveTheShellBetweenThem() {
        assertTrue(DomainRules.inside(8, 9));
        assertFalse(DomainRules.inside(8.6, 9));
        assertFalse(DomainRules.outside(9.4, 9));
        assertTrue(DomainRules.outside(9.6, 9));
        assertTrue(DomainRules.overlap(18, 9, 9));
        assertFalse(DomainRules.overlap(20, 9, 9));
    }

    @Test
    void theStrongerDomainWinsAClash() {
        double weak = DomainRules.power(20, 0.1, 60), strong = DomainRules.power(30, 0.3, 80);
        assertEquals(-1, DomainRules.clash(weak, strong));
        assertEquals(1, DomainRules.clash(strong, weak));
        assertEquals(0, DomainRules.clash(strong, strong * 0.97), "too close to call: both fall");
        assertEquals(0, DomainRules.clash(0, 0));
        // A cracked domain is weaker than a whole one.
        assertTrue(DomainRules.power(30, 0.3, 20) < DomainRules.power(30, 0.3, 80));
    }

    @Test
    void cracksDeepenAsTheShellWears() {
        assertEquals(-1, DomainRules.crackStage(60, 60));
        assertEquals(0, DomainRules.crackStage(59, 60));
        assertEquals(4, DomainRules.crackStage(30, 60));
        assertEquals(9, DomainRules.crackStage(1, 60));
        assertEquals(9, DomainRules.crackStage(-5, 60));
        int last = -1;
        for (int i = 60; i >= 0; i--) {
            int s = DomainRules.crackStage(i, 60);
            assertTrue(s >= last);
            last = s;
        }
        assertEquals(30, DomainRules.beatTicks(1.5));
        assertEquals(10, DomainRules.beatTicks(0.1));
    }
}
