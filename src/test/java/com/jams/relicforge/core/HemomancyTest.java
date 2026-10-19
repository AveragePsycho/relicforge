package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.hemo.BloodForm;
import com.jams.relicforge.core.hemo.BloodType;
import com.jams.relicforge.core.hemo.HemoPanel;
import com.jams.relicforge.core.hemo.HemoSpec;
import com.jams.relicforge.core.hemo.Reservoir;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.HemomancyRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf453 hemomancy: the rite by rank, the reservoir, the reservoir page and the companions' rolls. */
class HemomancyTest {
    private static final AxisPool POOL = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, String element) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, List.of(element), List.of(),
                List.of(), "Test", List.of("active"), "", "");
    }

    private static Panel panelOf(com.jams.relicforge.core.ui.panel.Page page) {
        return new Panel("relic:9", Txt.lit("Vein"), 0xB0141E, List.of(page));
    }

    @Test
    void bloodshapingAlwaysCastsHemomancyAndRanksAddTheRest() {
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, "bloodshaping", List.of("burst_damage"), List.of(), List.of(), "blood").signature().rite();
                assertEquals(HemomancyRite.ID, rite.kind(), r + " " + seed);
                assertEquals(Rite.CAST, rite.trigger());
                HemoSpec s = HemoSpec.of(rite);
                assertTrue(s.forms());
                assertEquals(r.atLeast(Rarity.FABLED), s.grip() > 0, "grip from Fabled");
                assertEquals(r == Rarity.MYTHIC, s.moon() > 0, "the Blood Moon at Mythic");
                assertEquals(r == Rarity.MYTHIC, s.sovereign(), "sovereign Mana at Mythic");
                assertTrue(s.ratio() > 0.2 && s.ratio() <= 0.55, "ratio " + s.ratio());
                assertTrue(s.capacity() >= 10 && s.capacity() <= 30, "capacity " + s.capacity());
                assertEquals(0, s.clot());
            }
        }
        Rite clotted = relic(5, Rarity.FABLED, "bloodshaping", List.of("burst_damage"), List.of(), List.of("clotting"), "blood")
                .signature().rite();
        assertTrue(HemoSpec.of(clotted).clot() > 0, "clotting sets the rite's clot");
    }

    @Test
    void aLoneRiteHoldsMoreAndCostsLess() {
        var ctx = Rites.context(Seeds.mix(1), Rarity.FABLED, List.of("active"), List.of("blood"), com.jams.relicforge.core.signature.Signature.Side.AFFLICTION,
                "bloodshaping", List.of("bloodshaping", "burst_damage"));
        HemomancyRite kind = new HemomancyRite();
        var rng = new com.jams.relicforge.core.random.SeededRandom(7);
        HemoSpec stacked = HemoSpec.of(kind.compose(ctx, rng.fork("a"), 1));
        HemoSpec alone = HemoSpec.of(kind.compose(ctx.alone(), new com.jams.relicforge.core.random.SeededRandom(7).fork("a"), 1));
        assertTrue(alone.capacity() > stacked.capacity());
        assertTrue(alone.ratio() < stacked.ratio());
        assertTrue(alone.grip() > stacked.grip());
    }

    @Test
    void bloodRelicsSometimesPayInBloodWithoutForms() {
        RelicGenerator gen = new RelicGenerator(POOL);
        int found = 0, shaping = 0;
        for (long seed = 0; seed < 40000 && found < 30; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, Seeds.mix(seed), Set.of());
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(HemomancyRite.ID)) continue;
            if (g.delivery().equals("bloodshaping")) {
                shaping++;
                continue;
            }
            found++;
            assertEquals(Rite.KILL, rite.trigger(), g.delivery());
            assertFalse(HemoSpec.of(rite).forms());
        }
        assertTrue(found > 0, "affinity hemomancy on other deliveries");
        assertTrue(shaping > 0, "bloodshaping relics generate");
    }

    @Test
    void theReservoirFillsToCapacityAndSpendsTheAttunedBloodFirst() {
        Reservoir r = Reservoir.EMPTY.fill(BloodType.RED, 6, 10).fill(BloodType.BLIGHT, 6, 10);
        assertEquals(10, r.total(), 1e-9);
        assertEquals(4, r.of(BloodType.BLIGHT), 1e-9);
        Reservoir.Draw d = r.withAttune(BloodType.BLIGHT).draw(5);
        assertEquals(5, d.taken(), 1e-9);
        assertEquals(0, d.after().of(BloodType.BLIGHT), 1e-9);
        assertEquals(5, d.after().of(BloodType.RED), 1e-9);
        assertEquals(BloodType.BLIGHT, d.main());
        Reservoir.Draw dry = Reservoir.EMPTY.draw(3);
        assertEquals(0, dry.taken(), 1e-9);
        // Saved and loaded whole; a smaller relic spills what it can't hold.
        Reservoir saved = r.withAttune(BloodType.NETHER).withForm(BloodForm.SHARDS);
        assertEquals(saved, Reservoir.decode(saved.encode()));
        assertEquals(Reservoir.EMPTY, Reservoir.decode(""));
        assertEquals(5, r.within(5).total(), 1e-9);
        assertEquals(Reservoir.EMPTY.withAttune(BloodType.RED), Reservoir.decode("attune=nonsense;red=abc"));
    }

    @Test
    void thePageOffersFormsByRankAndTheMoonOnlyWhenFull() {
        Rite rare = relic(3, Rarity.RARE, "bloodshaping", List.of("burst_damage"), List.of(), List.of(), "blood").signature().rite();
        Rite mythic = relic(3, Rarity.MYTHIC, "bloodshaping", List.of("burst_damage"), List.of(), List.of(), "blood").signature().rite();
        HemoSpec rs = HemoSpec.of(rare), ms = HemoSpec.of(mythic);
        Panel p = panelOf(HemoPanel.page(Reservoir.EMPTY, rs, 2, HemoPanel.Moon.RESTED));
        assertNull(new PanelAction(HemoPanel.PAGE, HemoPanel.FORM, "lash").check(p));
        assertNotNull(new PanelAction(HemoPanel.PAGE, HemoPanel.FORM, "ward").check(p), "Ward is Fabled");
        assertNotNull(new PanelAction(HemoPanel.PAGE, HemoPanel.MOON, "").check(p), "no moon below Mythic");
        assertNull(new PanelAction(HemoPanel.PAGE, HemoPanel.ATTUNE, "ender").check(p));
        assertEquals(BloodForm.LASH, HemoPanel.apply(Reservoir.EMPTY, rs, 2, new PanelAction(HemoPanel.PAGE, HemoPanel.FORM, "lash")).form());
        assertEquals(Reservoir.EMPTY, HemoPanel.apply(Reservoir.EMPTY, rs, 2, new PanelAction(HemoPanel.PAGE, HemoPanel.FORM, "ward")));
        // A Ward picked on a Fabled relic forged down to Rare casts a Lance.
        assertEquals(BloodForm.LANCE, HemoPanel.formIn(BloodForm.WARD, 2));

        Panel thirsty = panelOf(HemoPanel.page(Reservoir.EMPTY, ms, 4, HemoPanel.Moon.RESTED));
        assertNotNull(new PanelAction(HemoPanel.PAGE, HemoPanel.MOON, "").check(thirsty), "an empty reservoir can't raise it");
        Reservoir full = Reservoir.EMPTY.fill(BloodType.RED, ms.capacity(), ms.capacity());
        assertNull(new PanelAction(HemoPanel.PAGE, HemoPanel.MOON, "").check(panelOf(HemoPanel.page(full, ms, 4, HemoPanel.Moon.RESTED))));
        assertNotNull(new PanelAction(HemoPanel.PAGE, HemoPanel.MOON, "").check(panelOf(HemoPanel.page(full, ms, 4, new HemoPanel.Moon(false, 30)))),
                "it rests after rising");
        assertNotNull(new PanelAction(HemoPanel.PAGE, HemoPanel.MOON, "").check(panelOf(HemoPanel.page(full, ms, 4, new HemoPanel.Moon(true, 0)))));
    }

    @Test
    void companionsRollWhereTheyWork() {
        assertEquals(Set.of("blood_rite"), POOL.require(AxisType.MODIFIER, "clotting").requiresAny());
        assertTrue(POOL.require(AxisType.DELIVERY, "bloodshaping").provides().contains("rite:hemomancy"));
        assertTrue(POOL.require(AxisType.DELIVERY, "bloodshaping").minRarity().atLeast(Rarity.RARE));
        RelicGenerator gen = new RelicGenerator(POOL);
        for (long seed = 0; seed < 20000; seed++) {
            RelicGenome g = gen.generate(Rarity.FABLED, Seeds.mix(seed), Set.of());
            if (g.modifiers().contains("clotting")) assertEquals("bloodshaping", g.delivery());
        }
    }

    @Test
    void everyLineAndPageTextHasEnglish() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Rite mythic = relic(4, Rarity.MYTHIC, "bloodshaping", List.of("burst_damage"), List.of(), List.of("clotting"), "blood")
                .signature().rite();
        for (SignatureText.Line l : new HemomancyRite().explain(mythic, "the Crimson Vein", 6)) {
            assertTrue(lang.contains("\"" + l.key() + "\""), l.key());
        }
        for (BloodType t : BloodType.values()) {
            assertTrue(lang.contains("\"" + t.langKey() + "\""), t.langKey());
            assertTrue(lang.contains("\"hemo.relicforge.rider." + t.rider() + "\""), t.rider());
        }
        for (BloodForm f : BloodForm.values()) assertTrue(lang.contains("\"" + f.langKey() + ".what\""), f.langKey());
        Reservoir full = Reservoir.EMPTY.fill(BloodType.ENDER, 30, 30);
        String json = panelOf(HemoPanel.page(full, HemoSpec.of(mythic), 4, HemoPanel.Moon.RESTED)).toJson();
        var keys = java.util.regex.Pattern.compile("\"k\":\\s*\"([a-z0-9_.]+)\"").matcher(json);
        int n = 0;
        while (keys.find()) {
            n++;
            assertTrue(lang.contains("\"" + keys.group(1) + "\""), keys.group(1));
        }
        assertTrue(n > 5, json);
    }

    @Test
    void costsAndPoolsAreSane() {
        HemoSpec s = new HemoSpec(true, 10, 0.5, 0.25, 1, 0, 0, false, 0);
        assertEquals(5, s.cost(10), 1e-9);
        assertEquals(0.5, s.cost(0), 1e-9);
        assertEquals(HemoSpec.DRINK_MAX, s.drinkOf(500), 1e-9);
        assertEquals(1, s.drinkOf(1), 1e-9);
        assertTrue(HemoSpec.poolRadius(HemoSpec.POOL_MAX) <= 1.6 && HemoSpec.poolRadius(1) > 0.35);
        assertEquals(BloodType.RED, BloodType.of("nope"));
        assertNull(BloodType.orNull("nope"));
        assertEquals(List.of(BloodForm.LASH, BloodForm.LANCE), BloodForm.unlocked(2));
        assertEquals(4, BloodForm.unlocked(3).size());
    }
}
