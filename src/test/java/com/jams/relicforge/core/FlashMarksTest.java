package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.flash.FlashAim;
import com.jams.relicforge.core.flash.FlashNet;
import com.jams.relicforge.core.flash.FlashPanel;
import com.jams.relicforge.core.flash.FlashSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.FlashMarksRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone 30, Flash Marks: what binds it, what each rank rolls, which mark a flash picks, inks, its presses and its page. */
class FlashMarksTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), List.of(), List.of("lightning"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("lightning"), Signature.Side.BLESSING, FlashMarksRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new FlashMarksRite().compose(ctx, new SeededRandom(3), 1);
    }

    @Test
    void theFlashMarksDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(FlashMarksRite.ID), Rites.castKinds(FlashMarksRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, FlashMarksRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, FlashMarksRite.FLASH_MARK);
        pool.require(AxisType.MOTIF, FlashMarksRite.AFTERIMAGE);
        assertTrue(pool.require(AxisType.MODIFIER, FlashMarksRite.MANY_MARKS).requiresAny().contains("flash_marks"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, FlashMarksRite.DELIVERY, List.of("haste")).signature().rite();
                assertEquals(FlashMarksRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertNotEquals(FlashMarksRite.ID, relic(seed, r, "bolt", List.of(FlashMarksRite.FLASH_MARK)).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksCarryAlliesThenCrossWorlds() {
        FlashSpec rare = FlashSpec.of(compose(Rarity.RARE, false, Set.of()));
        FlashSpec fabled = FlashSpec.of(compose(Rarity.FABLED, false, Set.of()));
        FlashSpec mythic = FlashSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertFalse(rare.carry() || rare.worlds() || fabled.worlds());
        assertTrue(fabled.carry() && mythic.carry() && mythic.worlds());
        assertTrue(rare.marks() < fabled.marks() && fabled.marks() < mythic.marks());
        assertTrue(rare.reach() < fabled.reach() && fabled.reach() < mythic.reach());
        assertEquals(rare.marks() + 2, FlashSpec.of(compose(Rarity.RARE, true, Set.of())).marks());
        FlashSpec many = FlashSpec.of(compose(Rarity.RARE, false, Set.of(FlashMarksRite.MANY_MARKS)));
        assertTrue(many.many() && many.marks() == rare.marks() + 3 && many.seconds() == rare.seconds() * 2 && many.inks() > rare.inks());
    }

    @Test
    void aFlashPicksTheMarkNearestTheLook() {
        List<FlashAim.Candidate> marks = List.of(new FlashAim.Candidate("ahead", 10, 0, 0.5), new FlashAim.Candidate("beside", 0, 0, 10),
                new FlashAim.Candidate("far", 100, 0, 0), new FlashAim.Candidate("closer_in_line", 20, 0, 0));
        assertEquals("closer_in_line", FlashAim.pick(marks, 0, 0, 0, 1, 0, 0, 25, 48));
        assertEquals("beside", FlashAim.pick(marks, 0, 0, 0, 0, 0, 1, 25, 48));
        assertNull(FlashAim.pick(marks, 0, 0, 0, 0, 0, -1, 25, 48), "nothing behind");
        assertNull(FlashAim.pick(marks, 0, 0, 0, 0, 1, 0, 25, 48), "nothing above");
        assertEquals("far", FlashAim.pick(List.of(marks.get(2)), 0, 0, 0, 1, 0, 0, 25, 128));
        assertNull(FlashAim.pick(List.of(marks.get(2)), 0, 0, 0, 1, 0, 0, 25, 48), "out of reach");
        assertNull(FlashAim.pick(marks, 0, 0, 0, 0, 0, 0, 25, 48));
    }

    @Test
    void inksAreKeptAndWiped() {
        FlashNet n = FlashNet.NEW.ink("Sword", 2).ink("Axe", 2).ink("Trident", 2);
        assertEquals(List.of("Axe", "Trident"), n.inks().stream().map(FlashNet.Ink::name).toList());
        assertFalse(n.has(1));
        assertTrue(n.has(3));
        assertEquals(4, n.nextId());
        assertEquals(n, FlashNet.fromJson(n.toJson()));
        n = n.wipe(3);
        assertEquals(1, n.inks().size());
        assertEquals(4, n.nextId(), "ids never come back");
        assertEquals(FlashNet.NEW, FlashNet.fromJson("[]"));
    }

    @Test
    void everyPressIsReachable() {
        var b = CastBindings.assign(new ArrayList<>(FlashMarksRite.actions()));
        assertEquals(FlashMarksRite.THROW, b.idFor(CastBindings.Input.CAST));
        assertEquals(FlashMarksRite.FLASH, b.idFor(CastBindings.Input.SNEAK_CAST));
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(FlashMarksRite.MANY_MARKS));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new FlashMarksRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                FlashSpec s = FlashSpec.of(rite);
                List<FlashPanel.Spot> spots = List.of(new FlashPanel.Spot("m1", Txt.of("panel.relicforge.flash_marks.away", 12)),
                        new FlashPanel.Spot("m2", Txt.of("panel.relicforge.flash_marks.on", Txt.lit("Zombie"))),
                        new FlashPanel.Spot("m3", Txt.of("panel.relicforge.flash_marks.elsewhere", Txt.lit("the_nether"))),
                        new FlashPanel.Spot(FlashPanel.INK + 4, Txt.of("panel.relicforge.flash_marks.on", Txt.lit("Ally"))));
                List<FlashPanel.Inked> inks = List.of(new FlashPanel.Inked(4, "Sword", Txt.lit("Ally")), new FlashPanel.Inked(5, "Axe", null));
                for (List<FlashPanel.Spot> marks : List.of(List.<FlashPanel.Spot>of(), spots)) {
                    for (boolean holding : List.of(false, true)) {
                        Page page = FlashPanel.page(s, marks, marks.isEmpty() ? List.of() : inks, holding ? Txt.lit("Sword") : null, "m2");
                        Set<String> ids = new HashSet<>();
                        PanelTexts.walk(page.body(), ids);
                        assertEquals(holding, ids.contains(FlashPanel.INK));
                        assertEquals(!marks.isEmpty(), ids.contains(FlashPanel.AIM));
                        assertEquals(!marks.isEmpty(), ids.contains(FlashPanel.PULL + "m1"));
                        assertFalse(ids.contains(FlashPanel.PULL + FlashPanel.INK + 4), "an inked weapon isn't pulled out");
                        assertEquals(!marks.isEmpty(), ids.contains(FlashPanel.WIPE + 5));
                    }
                }
            }
        }
        TestLang.assertHas("panel.relicforge.flash_marks");
    }
}
