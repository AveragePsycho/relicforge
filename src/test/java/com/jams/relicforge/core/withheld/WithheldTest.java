package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.secret.ActRules;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import com.jams.relicforge.core.secret.Word;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Withheld Index's lock: Vault seals join the web without moving anything, and their way Facts lead to the Vault. */
class WithheldTest {
    @Test
    void vaultSealsJoinOnTheEndAndLeaveTheRestAlone() {
        for (long seed = 0; seed < 300; seed++) {
            SecretWeb base = SecretWeb.roll(seed * 31 + 7, Tuning.STANDARD);
            SecretWeb one = base.withVaults(EnumSet.of(Suite.RIGGING));
            SecretWeb two = base.withVaults(EnumSet.of(Suite.RIGGING, Suite.PIPEWORK));
            assertEquals(base.seals.size() + 1, one.seals.size());
            assertEquals(base.seals.size() + 2, two.seals.size());
            for (int i = 0; i < base.seals.size(); i++) assertEquals(base.seals.get(i).kind(), two.seals.get(i).kind());
            for (int i = 0; i < base.facts.size(); i++) assertArrayEquals(base.facts.get(i).line(), two.facts.get(i).line());
            // A Vault's Facts are the same whichever other Vaults are built (its own stream).
            SecretWeb.Seal r1 = one.seals.get(one.seals.size() - 1), r2 = two.seals.get(base.seals.size());
            assertEquals(SealKind.VAULT_DOME, r1.kind());
            assertEquals(r1.facts().length, r2.facts().length);
            for (int j = 0; j < r1.facts().length; j++) assertArrayEquals(one.facts.get(r1.facts()[j]).line(), two.facts.get(r2.facts()[j]).line());
            assertTrue(one.valid() && two.valid(), "still valid with Vaults on the end");
            assertTrue(two.solve().all(), "every Vault opens from outside");
        }
    }

    @Test
    void everyVaultLeadsToItsVault() {
        for (long seed = 0; seed < 300; seed++) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.GENTLE).withVaults(EnumSet.allOf(Suite.class));
            for (SecretWeb.Seal s : w.seals) {
                Suite v = Suite.ofSeal(s.kind());
                if (v == null) continue;
                SecretWeb.Fact lead = w.facts.get(s.facts()[0]);
                assertEquals(s.kind().facts[0], lead.kind(), v + ": its first Fact is its lead");
                assertTrue(ActRules.act(lead.kind()) || lead.kind() == FactKind.MISSING_FLOOR, v + ": the lead is found by going there");
                assertNotNull(SealRules.site(s.kind()), v + " has a site");
                if (lead.kind() != FactKind.WAY) continue;
                assertEquals(v.frame, ActRules.wayFrame(lead.line()), v + ": the frame names the dimension");
                int[] at = ActRules.way(lead.line());
                int dist = Math.abs(at[0]) + Math.abs(at[1]);
                assertTrue(dist >= v.nearest * 100 && dist <= 490, v + " at " + dist);
                assertTrue(ActRules.atWay(lead.line(), at[0] + 5, at[1] - 5), "near enough counts");
                assertFalse(ActRules.atWay(lead.line(), at[0] + 40, at[1]), "too far doesn't");
                for (int c : lead.clues()) assertEquals(-1, w.clues.get(c).behind(), "found from outside");
            }
        }
    }

    @Test
    void framedWaysReadPastTheirFrame() {
        int[] line = {Word.POOL.ordinal(), Word.DOWN.ordinal(), Word.EAST.ordinal(), Word.TWO.ordinal(), Word.FIVE.ordinal()};
        assertEquals(2, ActRules.wayStart(line));
        assertEquals(List.of(Word.POOL, Word.DOWN), ActRules.wayFrame(line));
        assertArrayEquals(new int[] {250, 0}, ActRules.way(line));
        int[] plain = {Word.NORTH.ordinal(), Word.ONE.ordinal(), Word.ZERO.ordinal()};
        assertArrayEquals(new int[] {0, -100}, ActRules.way(plain));
        assertTrue(ActRules.wayFrame(plain).isEmpty());
    }

    @Test
    void struckLinesComeOffAndGoBack() {
        RelicGenome g = new RelicGenome(5, Rarity.RARE, 1, 1.0, "bolt", List.of("burst", "hoist"), List.of("counterweight"),
                List.of(), List.of("fire"), List.of(), List.of(), "x");
        RelicGenome cut = WithheldRules.strike(g, WithheldRules.Slot.PAYLOAD, "hoist");
        assertEquals(List.of("burst"), cut.payloads());
        RelicGenome back = WithheldRules.restore(cut, WithheldRules.Slot.PAYLOAD, "hoist");
        assertEquals(List.of("burst", "hoist"), back.payloads());
        assertSame(back, WithheldRules.restore(back, WithheldRules.Slot.PAYLOAD, "hoist"), "never twice");
        RelicGenome noMotif = WithheldRules.strike(g, WithheldRules.Slot.MOTIF, "counterweight");
        assertTrue(noMotif.motifs().isEmpty());
        RelicGenome only = new RelicGenome(5, Rarity.RARE, 1, 1.0, "bolt", List.of("hoist"), List.of(), List.of(), List.of(), List.of(), List.of(), "x");
        assertSame(only, WithheldRules.strike(only, WithheldRules.Slot.PAYLOAD, "hoist"), "a relic keeps one payload");
        assertEquals(WithheldRules.barLength("hoist"), WithheldRules.barLength("hoist"));
    }

    @Test
    void homesAndGuardians() {
        assertTrue(WithheldRules.homeAt(Suite.RIGGING, "minecraft:overworld", null));
        assertFalse(WithheldRules.homeAt(Suite.RIGGING, "minecraft:the_nether", null));
        assertTrue(WithheldRules.homeAt(Suite.CONFISCATION, "relicforge:hotel", "hotel"));
        assertFalse(WithheldRules.homeAt(Suite.CONFISCATION, "relicforge:abyss", "abyss"));
        assertEquals(Set.of(Suite.RIGGING.origin()), WithheldRules.filedOrigins(EnumSet.of(Suite.RIGGING, Suite.PIPEWORK), "minecraft:overworld", null));
        assertTrue(WithheldRules.guardianBack(0, 10));
        assertFalse(WithheldRules.guardianBack(100, 100 + WithheldRules.GUARDIAN_DOWN - 1));
        assertTrue(WithheldRules.guardianBack(100, 100 + WithheldRules.GUARDIAN_DOWN));
        for (Suite s : Suite.values()) {
            assertSame(s, Suite.ofOrigin(s.origin()));
            assertSame(s, Suite.ofSeal(s.seal));
        }
    }
}
