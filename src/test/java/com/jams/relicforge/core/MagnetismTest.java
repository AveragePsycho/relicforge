package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.magnet.MagnetPanel;
import com.jams.relicforge.core.magnet.MagnetRules;
import com.jams.relicforge.core.magnet.MagnetSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.MagnetismRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.magnet.Armature;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Cornerstone 27, Magnetism: what binds it, what each rank rolls, how poles pull and push, its presses and its page. */
class MagnetismTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), List.of(), List.of("metal"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("metal"), Signature.Side.BLESSING, MagnetismRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new MagnetismRite().compose(ctx, new SeededRandom(3), 1);
    }

    @Test
    void thePolarityDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(MagnetismRite.ID), Rites.castKinds(MagnetismRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, MagnetismRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, MagnetismRite.POLARIZE);
        pool.require(AxisType.MOTIF, MagnetismRite.ATTRACTION);
        assertTrue(pool.require(AxisType.MODIFIER, MagnetismRite.FIELD_STRENGTH).requiresAny().contains("magnetism"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, MagnetismRite.DELIVERY, List.of("haste")).signature().rite();
                assertEquals(MagnetismRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertNotEquals(MagnetismRite.ID, relic(seed, r, "bolt", List.of(MagnetismRite.POLARIZE)).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksOpenBlocksThenTheFlip() {
        MagnetSpec rare = MagnetSpec.of(compose(Rarity.RARE, false, Set.of()));
        MagnetSpec fabled = MagnetSpec.of(compose(Rarity.FABLED, false, Set.of()));
        MagnetSpec mythic = MagnetSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertFalse(rare.blocks() || rare.flip());
        assertTrue(fabled.blocks() && !fabled.flip());
        assertTrue(mythic.blocks() && mythic.flip());
        assertTrue(rare.field() < fabled.field() && fabled.field() < mythic.field());
        MagnetSpec alone = MagnetSpec.of(compose(Rarity.RARE, true, Set.of()));
        assertTrue(alone.field() > rare.field() && alone.force() > rare.force());
        MagnetSpec strong = MagnetSpec.of(compose(Rarity.RARE, false, Set.of(MagnetismRite.FIELD_STRENGTH)));
        assertTrue(strong.strong() && strong.chargeSeconds() > rare.chargeSeconds() && strong.field() == rare.field() + 3);
    }

    @Test
    void oppositesPullLikesPushIronPullsHarder() {
        double pull = MagnetRules.push(MagnetRules.NORTH, 1, MagnetRules.SOUTH, 1, 3, 8, 0.5);
        double pushAway = MagnetRules.push(MagnetRules.NORTH, 1, MagnetRules.NORTH, 1, 3, 8, 0.5);
        assertTrue(pull > 0 && pushAway < 0);
        assertEquals(pull, -pushAway, 1e-12);
        assertEquals(0, MagnetRules.push(MagnetRules.NORTH, 1, MagnetRules.SOUTH, 1, 9, 8, 0.5), "beyond the field");
        assertEquals(0, MagnetRules.push(MagnetRules.NONE, 1, MagnetRules.SOUTH, 1, 3, 8, 0.5));
        assertTrue(MagnetRules.push(MagnetRules.NORTH, 1, MagnetRules.SOUTH, 1, 2, 8, 0.5) > pull, "closer is harder");
        assertTrue(MagnetRules.push(MagnetRules.NORTH, MagnetRules.ironFactor(4), MagnetRules.SOUTH, MagnetRules.METAL, 3, 8, 0.5) > pull);
        assertTrue(MagnetRules.push(MagnetRules.NORTH, 99, MagnetRules.SOUTH, 99, 1, 8, 9) <= MagnetSpec.MAX_PUSH);
        assertEquals(3.0, MagnetRules.ironFactor(9), 1e-12);
        assertEquals(MagnetRules.NORTH, MagnetRules.next(MagnetRules.NONE));
        assertEquals(MagnetRules.SOUTH, MagnetRules.next(MagnetRules.NORTH));
        assertEquals(MagnetRules.NONE, MagnetRules.next(MagnetRules.SOUTH));
        for (int p : new int[] {MagnetRules.NONE, MagnetRules.NORTH, MagnetRules.SOUTH}) assertEquals(p, MagnetRules.of(MagnetRules.name(p)));
    }

    @Test
    void everyPressIsReachable() {
        for (boolean aimed : List.of(false, true)) {
            for (boolean flip : List.of(false, true)) {
                var b = CastBindings.assign(new ArrayList<>(MagnetismRite.actions(aimed, flip)));
                assertEquals(aimed ? MagnetismRite.NORTH : MagnetismRite.SELF, b.idFor(CastBindings.Input.CAST));
                if (aimed) assertEquals(MagnetismRite.SOUTH, b.idFor(CastBindings.Input.SNEAK_CAST));
                else if (flip) assertEquals(MagnetismRite.FLIP, b.idFor(CastBindings.Input.SNEAK_CAST));
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(MagnetismRite.FIELD_STRENGTH));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new MagnetismRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                MagnetSpec s = MagnetSpec.of(rite);
                for (int pole : new int[] {MagnetRules.NONE, MagnetRules.NORTH, MagnetRules.SOUTH}) {
                    for (MagnetPanel.Field f : List.of(new MagnetPanel.Field(0, 0, 0), new MagnetPanel.Field(3, 2, 1))) {
                        Page page = MagnetPanel.page(s, pole, f);
                        Set<String> ids = new HashSet<>();
                        PanelTexts.walk(page.body(), ids);
                        assertTrue(ids.contains(MagnetPanel.POLE));
                        assertEquals(f.creatures() + f.blocks() > 0, ids.contains(MagnetPanel.CLEAR));
                    }
                }
            }
        }
        TestLang.assertHas("panel.relicforge.magnetism");
    }

    /** Polish P10: Magnetism's collection, metal attuned into its armature on the panel. */
    @Test
    void theArmatureHoldsItsMetalAndArmsTheField() {
        MagnetSpec rare = new MagnetSpec(10, 30, 8, 0.5, 0.6, false, false, false);
        MagnetSpec mythic = new MagnetSpec(10, 30, 8, 0.5, 0.6, true, true, false);
        assertEquals(3, Armature.slots(rare));
        assertEquals(7, Armature.slots(mythic));
        Armature a = Armature.EMPTY;
        for (int i = 0; i < 5; i++) a = a.attuned(Armature.Metal.IRON, Armature.slots(rare));
        assertEquals(3, a.metals().size(), "a Rare armature holds three");
        assertEquals(a, Armature.decode(a.encode()));
        assertEquals(Armature.EMPTY, Armature.decode("tin,,"));
        MagnetSpec armed = a.arm(rare);
        assertEquals(0.5 * 1.24, armed.force(), 1e-9, "iron pulls harder");
        assertEquals(rare.field(), armed.field(), 1e-9);
        Armature b = Armature.EMPTY.attuned(Armature.Metal.COPPER, 7).attuned(Armature.Metal.GOLD, 7).attuned(Armature.Metal.NETHERITE, 7);
        MagnetSpec c = b.arm(mythic);
        assertEquals(9, c.field(), 1e-9);
        assertEquals(0.6 * 1.15, c.snapShare(), 1e-9);
        assertEquals(13, c.chargeSeconds());
        assertSame(rare, Armature.EMPTY.arm(rare));
        // Its page has words for all of it.
        java.util.Map<Armature.Metal, Integer> have = new java.util.EnumMap<>(Armature.Metal.class);
        for (Armature.Metal m : Armature.Metal.values()) have.put(m, 2);
        Page p = MagnetPanel.page(mythic, MagnetRules.NORTH, new MagnetPanel.Field(1, 2, 3), b, have);
        String text = p.toMap().toString();
        for (Armature.Metal m : Armature.Metal.values()) {
            assertTrue(text.contains("panel.relicforge.magnetism.attune." + m.id()), m.id());
            TestLang.assertHas("panel.relicforge.magnetism.attune." + m.id(), "panel.relicforge.magnetism.metal." + m.id());
        }
        TestLang.assertHas("panel.relicforge.magnetism.armature", "panel.relicforge.magnetism.armed");
        assertEquals(3, TestLang.placeholders(TestLang.map().get("panel.relicforge.magnetism.armed")));
    }
}
