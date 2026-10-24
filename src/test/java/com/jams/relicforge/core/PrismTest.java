package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.prism.PrismLight;
import com.jams.relicforge.core.prism.PrismOptics;
import com.jams.relicforge.core.prism.PrismPanel;
import com.jams.relicforge.core.prism.PrismSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.PrismRite;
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
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone 28, Prism: what binds it, what each rank rolls, how light is kept, how beams bend, its presses and its page. */
class PrismTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), List.of(), List.of("radiance"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("radiance"), Signature.Side.BLESSING, PrismRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new PrismRite().compose(ctx, new SeededRandom(3), 1);
    }

    @Test
    void thePrismDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(PrismRite.ID), Rites.castKinds(PrismRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, PrismRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, PrismRite.GLARE);
        pool.require(AxisType.MOTIF, PrismRite.PRISMATIC);
        assertTrue(pool.require(AxisType.MODIFIER, PrismRite.WIDE_LENS).requiresAny().contains("prism"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, PrismRite.DELIVERY, List.of("haste")).signature().rite();
                assertEquals(PrismRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertNotEquals(PrismRite.ID, relic(seed, r, "bolt", List.of(PrismRite.GLARE)).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksOpenPrismsThenNoon() {
        PrismSpec rare = PrismSpec.of(compose(Rarity.RARE, false, Set.of()));
        PrismSpec fabled = PrismSpec.of(compose(Rarity.FABLED, false, Set.of()));
        PrismSpec mythic = PrismSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertEquals(0, rare.prisms());
        assertFalse(rare.noon() || fabled.noon());
        assertTrue(fabled.prisms() > 0 && mythic.prisms() > fabled.prisms() && mythic.noon());
        assertTrue(rare.capacity() < fabled.capacity() && fabled.capacity() < mythic.capacity());
        PrismSpec alone = PrismSpec.of(compose(Rarity.RARE, true, Set.of()));
        assertTrue(alone.capacity() > rare.capacity() && alone.gain() > rare.gain());
        PrismSpec wide = PrismSpec.of(compose(Rarity.RARE, false, Set.of(PrismRite.WIDE_LENS)));
        assertTrue(wide.wide() && wide.cost() < rare.cost() && wide.reach() > rare.reach());
    }

    @Test
    void lightFillsSpendsAndKeepsItsLenses() {
        PrismLight l = PrismLight.NEW.soak(50, 40);
        assertEquals(40, l.light(), 1e-9);
        assertNull(PrismLight.NEW.spend(10));
        assertEquals(30, l.spend(10).light(), 1e-9);
        l = l.setIn(PrismLight.HEAT).setIn(PrismLight.CLEAR);
        assertEquals(Set.of(PrismLight.HEAT), l.lenses());
        assertEquals(PrismLight.HEAT, l.lens());
        assertEquals(PrismLight.CLEAR, l.withLens(PrismLight.BLINDING).lens(), "a lens not set in can't be used");
        l = l.withMode(PrismOptics.FOCUS);
        assertEquals(l, PrismLight.fromJson(l.toJson()));
        assertEquals(PrismLight.NEW, PrismLight.fromJson("not json"));
        for (String lens : PrismLight.LENSES) assertEquals(lens.equals(PrismLight.CLEAR), PrismLight.crystal(lens).isEmpty());
    }

    @Test
    void beamsBendSplitAndFocusThroughPrisms() {
        PrismOptics.V o = new PrismOptics.V(0, 0, 0), east = new PrismOptics.V(1, 0, 0), south = new PrismOptics.V(0, 0, 1);
        assertEquals(1, PrismOptics.trace(o, east, List.of(), 32, 3).size(), "no prisms, one straight run");
        var bend = new PrismOptics.Prism(1, new PrismOptics.V(10, 0, 0.3), south, PrismOptics.BEND);
        List<PrismOptics.Segment> runs = PrismOptics.trace(o, east, List.of(bend), 32, 3);
        assertEquals(2, runs.size());
        assertEquals(1, runs.get(0).into());
        assertEquals(1, runs.get(1).to().z() - runs.get(1).from().z() > 0 ? 1 : 0);
        var missed = new PrismOptics.Prism(1, new PrismOptics.V(10, 0, 3), south, PrismOptics.BEND);
        assertEquals(1, PrismOptics.trace(o, east, List.of(missed), 32, 3).size(), "too far off the beam");
        var split = new PrismOptics.Prism(2, new PrismOptics.V(10, 0, 0), south, PrismOptics.SPLIT);
        runs = PrismOptics.trace(o, east, List.of(split), 32, 3);
        assertEquals(4, runs.size());
        assertEquals(PrismSpec.SPLIT_SHARE, runs.get(1).power(), 1e-9);
        var focus = new PrismOptics.Prism(3, new PrismOptics.V(10, 0, 0), south, PrismOptics.FOCUS);
        runs = PrismOptics.trace(o, east, List.of(focus), 32, 3);
        assertTrue(runs.get(1).focused() && runs.get(1).power() > 1);
        // two prisms facing each other can't bounce the beam for ever
        var a = new PrismOptics.Prism(4, new PrismOptics.V(5, 0, 0), east, PrismOptics.BEND);
        var b = new PrismOptics.Prism(5, new PrismOptics.V(10, 0, 0), new PrismOptics.V(-1, 0, 0), PrismOptics.BEND);
        assertTrue(PrismOptics.trace(o, east, List.of(a, b), 32, 3).size() <= PrismSpec.HOPS + 1);
        assertEquals(1, PrismOptics.trace(o, east, List.of(bend), 32, 3, (x, y) -> false).size(), "a wall between: the prism catches nothing");
        assertEquals(PrismOptics.SPLIT, PrismOptics.next(PrismOptics.BEND));
        assertEquals(PrismOptics.BEND, PrismOptics.next(PrismOptics.FOCUS));
    }

    @Test
    void everyPressIsReachable() {
        for (boolean prisms : List.of(false, true)) {
            for (boolean up : List.of(false, true)) {
                var b = CastBindings.assign(new ArrayList<>(PrismRite.actions(prisms, up)));
                assertEquals(PrismRite.BEAM, b.idFor(CastBindings.Input.CAST));
                if (up) assertEquals(PrismRite.NOON, b.idFor(CastBindings.Input.SNEAK_CAST));
                else if (prisms) assertEquals(PrismRite.PLACE, b.idFor(CastBindings.Input.SNEAK_CAST));
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(PrismRite.WIDE_LENS));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new PrismRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                PrismSpec s = PrismSpec.of(rite);
                PrismLight full = new PrismLight(80, Set.of(PrismLight.HEAT, PrismLight.HEALING, PrismLight.BLINDING), PrismLight.HEALING, PrismOptics.SPLIT);
                for (PrismLight l : List.of(PrismLight.NEW, full)) {
                    for (boolean day : List.of(false, true)) {
                        List<PrismPanel.Standing> standing = List.of(new PrismPanel.Standing(1, PrismOptics.BEND, 4, null),
                                new PrismPanel.Standing(2, PrismOptics.FOCUS, 0, Map.of("s", "Ally")));
                        Page page = PrismPanel.page(s, l, List.of(PrismLight.HEAT), s.prisms() > 0 ? standing : List.of(), day);
                        Set<String> ids = new HashSet<>();
                        PanelTexts.walk(page.body(), ids);
                        assertEquals(s.prisms() > 0, ids.contains(PrismPanel.MODE));
                        assertEquals(s.prisms() > 0, ids.contains(PrismPanel.DOWN + 1));
                    }
                }
            }
        }
        TestLang.assertHas("panel.relicforge.prism");
    }
}
