package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.hex.Effigy;
import com.jams.relicforge.core.hex.Hex;
import com.jams.relicforge.core.hex.HexAct;
import com.jams.relicforge.core.hex.HexPanel;
import com.jams.relicforge.core.hex.HexSpec;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.HexcraftRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.PanelAction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Hexcraft (cornerstone 42): its relics and tiers, the pouch and the shelf, wear, the panel and its presses. */
class HexcraftTest {
    private final AxisPool pool = DefaultAxisPool.create();

    static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs, List<String> modifiers,
                             List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static Effigy lock(String who, int grade) {
        return Effigy.lock(who, "minecraft:zombie", "Zombie " + who, grade, false, false, 0);
    }

    @Test
    void theDollCastsTheRiteAndTiersWidenTheShelfTheReachAndTheActs() {
        for (long seed = 0; seed < 100; seed++) {
            int lastShelf = 0;
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, HexcraftRite.DELIVERY, List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")).signature().rite();
                assertEquals(HexcraftRite.ID, rite.kind(), "seed " + seed);
                assertEquals(Rite.CAST, rite.trigger());
                HexSpec s = HexSpec.of(rite);
                assertTrue(s.shelf() > lastShelf, r + " shelf");
                lastShelf = s.shelf();
                assertEquals(r != Rarity.RARE, s.fabled());
                assertEquals(r == Rarity.MYTHIC, s.mythic());
                assertEquals(r == Rarity.MYTHIC, s.reaches(100_000), "Mythic reaches anywhere");
                assertEquals(r != Rarity.RARE, s.can(HexAct.CURSE));
                assertTrue(s.can(HexAct.PIN) && s.can(HexAct.BURN));
            }
        }
    }

    @Test
    void necroticRelicsLeanToHexcraftOnTheirHits() {
        int hex = 0;
        for (long seed = 0; seed < 2000; seed++) {
            Rite rite = relic(seed, Rarity.FABLED, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")).signature().rite();
            if (!rite.kind().equals(HexcraftRite.ID)) continue;
            hex++;
            assertEquals(Rite.HIT, rite.trigger());
            assertTrue(HexSpec.of(rite).lockChance() > 0);
        }
        assertTrue(hex > 20, "only " + hex + " necrotic relics leaned to hexcraft");
    }

    @Test
    void thePouchKeepsTheBestOfEachCreatureAndAFullOneTradesUp() {
        Hex h = Hex.EMPTY.withLock(lock("a", Effigy.LOCK));
        assertEquals(1, h.pouch().size());
        assertSame(h, h.withLock(lock("a", Effigy.LOCK)), "no better than the one waiting");
        h = h.withLock(lock("a", Effigy.BLOOD));
        assertEquals(1, h.pouch().size());
        assertEquals(Effigy.BLOOD, h.pouch().get(0).grade());
        for (String w : List.of("b", "c", "d")) h = h.withLock(lock(w, Effigy.LOCK));
        assertEquals(Hex.POUCH, h.pouch().size());
        assertSame(h, h.withLock(lock("e", Effigy.LOCK)), "a full pouch turns away a lock no better");
        Hex up = h.withLock(lock("e", Effigy.TOOTH));
        assertEquals(Hex.POUCH, up.pouch().size());
        assertTrue(up.pouch().stream().anyMatch(e -> e.target().equals("e")));
        assertEquals(Effigy.BLOOD, Hex.gradeFor(Effigy.LOCK, 0.2));
        assertEquals(Effigy.TOOTH, Hex.gradeFor(Effigy.TOOTH, 0.9));
    }

    @Test
    void effigiesWearThroughAndAShelfHoldsOnlySoMany() {
        HexSpec rare = new HexSpec(3, 1, 48, 1, 0, false, 0);
        Hex h = Hex.EMPTY.withLock(lock("a", Effigy.LOCK));
        h = h.make(0, rare, 0);
        assertEquals(1, h.shelf().size());
        assertTrue(h.pouch().isEmpty());
        int charges = h.shelf().get(0).charges();
        assertTrue(charges >= Effigy.GRADE_CHARGES[Effigy.LOCK]);
        for (int i = 0; i < charges - 1; i++) h = h.spend(0, HexAct.PIN.cost);
        assertEquals(1, h.shelf().size());
        assertFalse(Hex.affords(h.shelf().get(0), HexAct.CURSE, rare), "Rare can't curse");
        h = h.spend(0, HexAct.PIN.cost);
        assertTrue(h.shelf().isEmpty(), "worn through");
        for (String w : List.of("a", "b", "c", "d")) h = h.withLock(lock(w, Effigy.TOOTH));
        for (int i = 0; i < 3; i++) h = h.make(0, rare, 0);
        assertEquals(3, h.shelf().size());
        assertFalse(h.canMake(0, rare), "the shelf is full");
        assertEquals(h, Hex.fromJson(h.toJson()), "saves and loads");
    }

    @Test
    void thePanelReadsAndHandsActsToTheRuntime() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            HexSpec s = HexSpec.of(relic(3, r, HexcraftRite.DELIVERY, List.of("burst_damage"), List.of(), List.of(), List.of("necrotic")).signature().rite());
            Hex h = Hex.EMPTY.withLock(lock("a", Effigy.TOOTH)).withLock(lock("b", Effigy.LOCK));
            h = h.make(0, s, 0);
            PageLang.check(HexPanel.page(h, s, List.of(12), 0));
            PageLang.check(HexPanel.page(Hex.EMPTY, s, List.of(), 0));
            PageLang.check(HexPanel.page(h, s, List.of(HexPanel.FAR), 0));
            HexPanel.Result pin = HexPanel.apply(h, s, new PanelAction(HexPanel.PAGE, HexPanel.ACT + "0:pin", ""), 0);
            assertNotNull(pin.change());
            assertEquals(HexAct.PIN, pin.change().act());
            HexPanel.Result curse = HexPanel.apply(h, s, new PanelAction(HexPanel.PAGE, HexPanel.ACT + "0:curse", ""), 0);
            assertEquals(r == Rarity.RARE, curse.change() == null, r + " curse");
            HexPanel.Result place = HexPanel.apply(h, s, new PanelAction(HexPanel.PAGE, "place", ""), 0);
            assertEquals(r == Rarity.MYTHIC, place.change() != null, r + " place");
        }
    }

    @Test
    void everyPressHasAnInput() {
        var empty = CastBindings.assign(HexcraftRite.actions(false));
        assertEquals(HexcraftRite.SNIP, empty.idFor(Input.SNEAK_CAST));
        var shelved = CastBindings.assign(HexcraftRite.actions(true));
        assertEquals(HexcraftRite.WORK, shelved.idFor(Input.CAST));
        assertEquals(HexcraftRite.SNIP, shelved.idFor(Input.SNEAK_CAST));
    }

    @Test
    void entriesExistAndEveryLineReads() {
        assertTrue(pool.get(AxisType.DELIVERY, HexcraftRite.DELIVERY).isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, HexcraftRite.LOCK_OF_HAIR).isPresent());
        assertTrue(pool.get(AxisType.MOTIF, HexcraftRite.SYMPATHY).isPresent());
        assertTrue(pool.get(AxisType.MODIFIER, HexcraftRite.STRONG_LINK).isPresent());
        assertTrue(Primitives.EFFECTS.contains("take_lock"));
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (String delivery : List.of(HexcraftRite.DELIVERY, "bolt")) {
                RelicGenome g = relic(7, r, delivery, List.of("burst_damage"), List.of(HexcraftRite.SYMPATHY), List.of(HexcraftRite.STRONG_LINK),
                        List.of("necrotic"));
                if (!g.signature().rite().kind().equals(HexcraftRite.ID)) continue;
                for (SignatureText.Line l : new HexcraftRite().explain(g.signature().rite(), "x", 5)) TestLang.check(l.key(), l.args());
            }
        }
    }

    /** Polish P10: a player's effigy never reaches past 48 blocks, whatever the tier; a creature's still can. */
    @Test
    void aPlayersEffigyReachesOnlySoFar() {
        HexSpec anywhere = new HexSpec(5, 1, -1, 1, 0, true, 8);
        assertTrue(anywhere.reaches(4000, false));
        assertFalse(anywhere.reaches(HexSpec.PLAYER_RANGE + 1, true));
        assertTrue(anywhere.reaches(HexSpec.PLAYER_RANGE, true));
        HexSpec near = new HexSpec(3, 1, 24, 1, 0, false, 0);
        assertFalse(near.reaches(30, true), "the relic's own reach still holds");
    }
}
