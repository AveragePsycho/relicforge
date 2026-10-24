package com.jams.relicforge.core;

import com.jams.relicforge.core.atlas.AtlasMap;
import com.jams.relicforge.core.atlas.AtlasPanel;
import com.jams.relicforge.core.atlas.AtlasSpec;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.AtlasRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone 24, the Atlas: what binds it, what each rank rolls, how the map inks, holds and saves, its presses and its page. */
class AtlasTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs, List<String> modifiers) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, List.of("earth"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("earth"), Signature.Side.BLESSING, AtlasRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new AtlasRite().compose(ctx, new SeededRandom(3), 1);
    }

    @Test
    void theAtlasDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(AtlasRite.ID), Rites.castKinds(AtlasRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, AtlasRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, AtlasRite.CHARTED);
        pool.require(AxisType.MOTIF, AtlasRite.CARTOGRAPHER);
        assertTrue(pool.require(AxisType.MODIFIER, AtlasRite.FINE_NIB).requiresAny().contains("atlas"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, AtlasRite.DELIVERY, List.of("haste"), List.of(), List.of()).signature().rite();
                assertEquals(AtlasRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                // The payload alone doesn't make a relic an Atlas: it feeds the one you carry.
                assertNotEquals(AtlasRite.ID, relic(seed, r, "bolt", List.of(AtlasRite.CHARTED), List.of(), List.of()).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksOpenTheOrders() {
        AtlasSpec rare = AtlasSpec.of(compose(Rarity.RARE, false, Set.of()));
        AtlasSpec fabled = AtlasSpec.of(compose(Rarity.FABLED, false, Set.of()));
        AtlasSpec mythic = AtlasSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertEquals(List.of(AtlasMap.STORM, AtlasMap.TRAP), rare.orders());
        assertTrue(fabled.fold() && !fabled.redraw());
        assertEquals(AtlasMap.ORDERS, mythic.orders());
        assertTrue(rare.marks() < fabled.marks() && fabled.marks() < mythic.marks());
        assertEquals(List.of(AtlasMap.STORM, AtlasMap.FOLD), mythic.creatureOrders());
        AtlasSpec alone = AtlasSpec.of(compose(Rarity.RARE, true, Set.of()));
        assertEquals(rare.marks() + 2, alone.marks());
        assertTrue(alone.stormSeconds() > rare.stormSeconds());
        AtlasSpec nib = AtlasSpec.of(compose(Rarity.RARE, false, Set.of(AtlasRite.FINE_NIB)));
        assertTrue(nib.fineNib() && nib.marks() == rare.marks() + 2 && nib.stormRadius() > rare.stormRadius());
    }

    @Test
    void exploringGrowsTheMap() {
        AtlasSpec s = AtlasSpec.of(compose(Rarity.RARE, false, Set.of()));
        assertEquals(s.marks(), s.capacity(0));
        assertEquals(s.marks() + 1, s.capacity(AtlasSpec.REGIONS_PER_MARK));
        assertEquals(s.marks() + AtlasSpec.EXPLORED_MARKS, s.capacity(1_000_000));
    }

    @Test
    void marksInkFillEraseAndSave() {
        AtlasMap m = AtlasMap.NEW;
        m = m.ink("minecraft:overworld", 10, 64, -20, "minecraft:plains", 2);
        assertEquals("m:1", m.selected());
        m = m.ink("minecraft:overworld", 100, 70, 40, "minecraft:desert", 2);
        assertNull(m.ink("minecraft:overworld", 0, 0, 0, "", 2), "full");
        assertEquals(2, m.selectedMark().id());
        // An ink not yet found draws plain; found, it draws in it.
        AtlasMap ruin = m.withInk(AtlasMap.RUIN);
        assertEquals(AtlasMap.PLAIN, ruin.ink());
        ruin = m.found(AtlasMap.RUIN).withInk(AtlasMap.RUIN).erase(1).ink("minecraft:overworld", 5, 5, 5, "", 3);
        assertEquals(AtlasMap.RUIN, ruin.selectedMark().ink());
        assertNull(ruin.mark(1));
        assertEquals(3, ruin.selectedMark().id(), "ids never come back");
        AtlasMap trapped = ruin.trap(3, 5000).withOrder(AtlasMap.TRAP).withCharted(77);
        assertTrue(trapped.mark(3).trapped(4999));
        assertFalse(trapped.mark(3).trapped(5000));
        assertEquals(trapped, AtlasMap.fromJson(trapped.toJson()));
        assertEquals(AtlasMap.NEW, AtlasMap.fromJson("not json"));
        assertEquals(1, trapped.fit(1).marks().size());
        assertEquals("c:abc", trapped.select("c:abc").selected());
        assertEquals("abc", trapped.select("c:abc").selectedCreature());
        assertNull(trapped.select("c:abc").selectedMark());
    }

    @Test
    void everyPressIsReachable() {
        for (boolean target : List.of(false, true)) {
            for (boolean secondary : List.of(false, true)) {
                var acts = new ArrayList<>(AtlasRite.actions(target));
                if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST));
                var b = CastBindings.assign(acts);
                assertEquals(AtlasRite.INK, b.idFor(CastBindings.Input.SNEAK_CAST));
                assertEquals(target ? AtlasRite.ORDER : AtlasRite.INK, b.idFor(CastBindings.Input.CAST));
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(AtlasRite.FINE_NIB));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new AtlasRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                AtlasSpec s = AtlasSpec.of(rite);
                boolean[] cells = new boolean[(2 * AtlasPanel.REACH + 1) * (2 * AtlasPanel.REACH + 1)];
                cells[3] = cells[100] = true;
                List<AtlasPanel.Creature> creatures = List.of(new AtlasPanel.Creature("u-1", com.jams.relicforge.core.ui.panel.Txt.of("entity.minecraft.zombie"), 30, 40, 12));
                AtlasMap m = AtlasMap.NEW.found(AtlasMap.BLIGHT).found(AtlasMap.LIMINAL)
                        .ink("minecraft:overworld", 10, 64, 10, "minecraft:plains", 9).ink("minecraft:the_nether", 0, 64, 0, "minecraft:basalt_deltas", 9)
                        .trap(1, 900);
                for (String order : s.orders()) {
                    for (AtlasMap map : List.of(AtlasMap.NEW, m.withOrder(order), m.select("c:u-1").withOrder(order))) {
                        Page page = AtlasPanel.page(s, map, new AtlasPanel.View("minecraft:overworld", 0, 0, 90, cells, creatures), 100);
                        Set<String> ids = new HashSet<>();
                        PanelTexts.walk(page.body(), ids);
                        assertTrue(ids.contains(AtlasPanel.ORDER));
                        if (!map.marks().isEmpty()) assertTrue(ids.contains(AtlasPanel.ERASE + 1));
                    }
                }
            }
        }
        TestLang.assertHas("panel.relicforge.atlas");
        for (String o : AtlasMap.ORDERS) TestLang.assertHas("panel.relicforge.atlas.order." + o, "panel.relicforge.atlas.does." + o);
        for (String i : AtlasMap.INKS) TestLang.assertHas("panel.relicforge.atlas.ink." + i, "panel.relicforge.atlas.ink_does." + i);
    }

    @Test
    void theMapDrawsWhatsCharted() {
        int side = 2 * AtlasPanel.REACH + 1;
        boolean[] cells = new boolean[side * side];
        cells[0] = true;
        cells[side * side - 1] = true;
        AtlasMap m = AtlasMap.NEW.ink("minecraft:overworld", 64 * 3, 64, 0, "", 4);
        String data = AtlasPanel.mapData(m, new AtlasPanel.View("minecraft:overworld", 10, 10, 0, cells, List.of()), 0);
        String[] parts = data.split("\\|", -1);
        assertEquals(String.valueOf(AtlasPanel.REACH), parts[0]);
        assertEquals((side * side + 3) / 4, parts[1].length());
        assertEquals('8', parts[1].charAt(0));
        assertEquals("2.5,-0.5," + AtlasPanel.PEN, parts[2]);
        assertEquals("n", AtlasPanel.compass(0, -10));
        assertEquals("se", AtlasPanel.compass(10, 10));
    }
}
