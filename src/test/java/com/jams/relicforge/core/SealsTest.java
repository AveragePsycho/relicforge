package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.RiteContext;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.SealsRite;
import com.jams.relicforge.core.seal.SealCase;
import com.jams.relicforge.core.seal.SealPanel;
import com.jams.relicforge.core.seal.SealSpec;
import com.jams.relicforge.core.seal.Sealed;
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

/** Cornerstone 26, Seals: what binds it, what each rank can seal, the case, its presses and its page. */
class SealsTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), List.of(), List.of("spatial"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("spatial"), Signature.Side.BLESSING, SealsRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new SealsRite().compose(ctx, new SeededRandom(3), 1);
    }

    private static Sealed sealed(String kind, int weight) {
        return new Sealed(kind, "minecraft:zombie", Txt.of("entity.minecraft.zombie"), weight, "{id:\"minecraft:zombie\"}", 0, -7L, 3, List.of("spatial"));
    }

    @Test
    void theSealDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(SealsRite.ID), Rites.castKinds(SealsRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, SealsRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, SealsRite.SEAL_MARK);
        pool.require(AxisType.MOTIF, SealsRite.TRAP_SEAL);
        assertTrue(pool.require(AxisType.MODIFIER, SealsRite.IRON_SEAL).requiresAny().contains("seals"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, SealsRite.DELIVERY, List.of("haste")).signature().rite();
                assertEquals(SealsRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertNotEquals(SealsRite.ID, relic(seed, r, "bolt", List.of(SealsRite.SEAL_MARK)).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksOpenWhatCanBeSealed() {
        SealSpec rare = SealSpec.of(compose(Rarity.RARE, false, Set.of()));
        SealSpec fabled = SealSpec.of(compose(Rarity.FABLED, false, Set.of()));
        SealSpec mythic = SealSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        for (String k : List.of(Sealed.PROJECTILE, Sealed.BLOCK, Sealed.FLUID)) assertTrue(rare.opens(k));
        for (String k : List.of(Sealed.CREATURE, Sealed.CAST, Sealed.LIGHTNING, Sealed.BOSS)) assertFalse(rare.opens(k), k);
        assertTrue(fabled.opens(Sealed.CREATURE) && fabled.opens(Sealed.CAST) && fabled.opens(Sealed.LIGHTNING) && !fabled.opens(Sealed.BOSS));
        assertTrue(mythic.opens(Sealed.BOSS) && mythic.holds(Sealed.weightOf(Sealed.BOSS, 0)));
        assertTrue(rare.strength() < fabled.strength() && fabled.strength() < mythic.strength());
        SealSpec alone = SealSpec.of(compose(Rarity.RARE, true, Set.of()));
        assertEquals(rare.slots() + 2, alone.slots());
        SealSpec iron = SealSpec.of(compose(Rarity.RARE, false, Set.of(SealsRite.IRON_SEAL)));
        assertTrue(iron.iron() && iron.strength() == rare.strength() + 4 && iron.slots() == rare.slots() + 1);
        // A zombie (20 health) weighs 2; worn down to 16 a Fabled seal takes it, marked it takes it from 32.
        assertEquals(2, Sealed.weightOf(Sealed.CREATURE, 20));
        assertTrue(fabled.subdued(fabled.strength() * SealSpec.HEALTH_PER, false));
        assertFalse(fabled.subdued(fabled.strength() * SealSpec.HEALTH_PER + 1, false));
        assertTrue(fabled.subdued(fabled.strength() * SealSpec.HEALTH_PER + 1, true));
        assertFalse(rare.holds(Sealed.weightOf(Sealed.CREATURE, 300)));
    }

    @Test
    void theCaseFillsChoosesAndSaves() {
        SealCase c = SealCase.EMPTY;
        assertNull(c.chosen());
        c = c.add(sealed(Sealed.BLOCK, 1), 2).add(sealed(Sealed.CREATURE, 2), 2);
        assertEquals(1, c.selected(), "the newest is chosen");
        assertNull(c.add(sealed(Sealed.FLUID, 2), 2), "full");
        assertEquals(Sealed.BLOCK, c.select(0).chosen().kind());
        assertEquals(Sealed.BLOCK, c.remove(1).chosen().kind());
        assertEquals(c, SealCase.fromJson(c.toJson()));
        assertEquals(SealCase.EMPTY, SealCase.fromJson("nope"));
        Sealed s = sealed(Sealed.CREATURE, 2);
        assertEquals(s, Sealed.fromJson(s.toJson()));
        assertNull(Sealed.fromJson("{\"kind\":\"cheese\"}"));
        assertEquals(List.of(), c.overflow(5));
        assertEquals(1, c.overflow(1).size());
    }

    @Test
    void everyPressIsReachable() {
        for (boolean holding : List.of(false, true)) {
            for (boolean secondary : List.of(false, true)) {
                var acts = new ArrayList<>(SealsRite.actions(holding));
                if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST));
                var b = CastBindings.assign(acts);
                assertEquals(SealsRite.SEAL, b.idFor(CastBindings.Input.CAST));
                if (holding) assertEquals(SealsRite.RELEASE, b.idFor(CastBindings.Input.SNEAK_CAST));
                else if (secondary) assertEquals(CastBindings.SECONDARY, b.idFor(CastBindings.Input.SNEAK_CAST));
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(SealsRite.IRON_SEAL));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new SealsRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                SealSpec s = SealSpec.of(rite);
                SealCase full = SealCase.EMPTY;
                for (String k : Sealed.KINDS) full = full.add(sealed(k, 1), 99);
                for (SealCase c : List.of(SealCase.EMPTY, full)) {
                    for (int carried : new int[] {0, 2}) {
                        Page page = SealPanel.page(s, c, carried);
                        Set<String> ids = new HashSet<>();
                        PanelTexts.walk(page.body(), ids);
                        assertEquals(!c.held().isEmpty(), ids.contains(SealPanel.TAKE + 0));
                        assertEquals(carried > 0, ids.contains(SealPanel.PUT));
                    }
                }
            }
        }
        for (String k : Sealed.KINDS) TestLang.assertHas("panel.relicforge.seals.kind." + k);
        TestLang.assertHas("panel.relicforge.seals", "item.relicforge.seal_talisman", "item.relicforge.seal_talisman.holds");
    }
}
