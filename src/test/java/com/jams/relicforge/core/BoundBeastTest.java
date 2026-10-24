package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.beast.BeastBond;
import com.jams.relicforge.core.beast.BeastPanel;
import com.jams.relicforge.core.beast.BeastSpec;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.BoundBeastRite;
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

/** Cornerstone 29, Bound Beast: what binds it, what each rank rolls, how trust and strain work, its presses and its page. */
class BoundBeastTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), List.of(), List.of("blood"), List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    static Rite compose(Rarity r, boolean alone, Set<String> components) {
        RiteContext ctx = Rites.context(3, r, List.of("active"), List.of("blood"), Signature.Side.BLESSING, BoundBeastRite.DELIVERY, components);
        if (alone) ctx = ctx.alone();
        return new BoundBeastRite().compose(ctx, new SeededRandom(3), 1);
    }

    @Test
    void theBoundBeastDeliveryAlwaysBindsIt() {
        assertEquals(Set.of(BoundBeastRite.ID), Rites.castKinds(BoundBeastRite.DELIVERY));
        assertTrue(pool.require(AxisType.DELIVERY, BoundBeastRite.DELIVERY).minRarity().atLeast(Rarity.RARE));
        pool.require(AxisType.PAYLOAD, BoundBeastRite.BEAST_CLAW);
        pool.require(AxisType.MOTIF, BoundBeastRite.RAMPAGE);
        assertTrue(pool.require(AxisType.MODIFIER, BoundBeastRite.TAMED).requiresAny().contains("bound_beast"));
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, BoundBeastRite.DELIVERY, List.of("haste")).signature().rite();
                assertEquals(BoundBeastRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                assertNotEquals(BoundBeastRite.ID, relic(seed, r, "bolt", List.of(BoundBeastRite.BEAST_CLAW)).signature().rite().kind());
            }
        }
    }

    @Test
    void ranksGiveMoreTailsThenTheFormThenThePartner() {
        BeastSpec rare = BeastSpec.of(compose(Rarity.RARE, false, Set.of()));
        BeastSpec fabled = BeastSpec.of(compose(Rarity.FABLED, false, Set.of()));
        BeastSpec mythic = BeastSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertEquals(1, rare.maxTails());
        assertEquals(9, mythic.maxTails());
        assertTrue(fabled.maxTails() > rare.maxTails() && fabled.maxTails() >= BeastSpec.FORM_TAILS);
        assertFalse(rare.form() || rare.partner() || fabled.partner());
        assertTrue(fabled.form() && mythic.form() && mythic.partner());
        assertEquals(2, BeastSpec.of(compose(Rarity.RARE, true, Set.of())).maxTails(), "alone, one more tail");
        assertEquals(9, BeastSpec.of(compose(Rarity.MYTHIC, true, Set.of())).maxTails(), "never past nine");
        assertTrue(BeastSpec.of(compose(Rarity.RARE, false, Set.of(BoundBeastRite.TAMED))).tamed());
        assertTrue(fabled.inForm(BeastSpec.FORM_TAILS) && !fabled.inForm(BeastSpec.FORM_TAILS - 1) && !rare.inForm(9));
    }

    @Test
    void trustLetsYouHoldMoreTailsAndTheBeastPullsPastThem() {
        BeastSpec mythic = BeastSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        assertEquals(1, mythic.safeTails(0));
        assertEquals(9, mythic.safeTails(100));
        assertEquals(3, mythic.safeTails(25));
        assertTrue(mythic.strainPerSecond(1, 0) < 0, "within the safe tails the pull eases");
        assertTrue(mythic.strainPerSecond(5, 0) > mythic.strainPerSecond(3, 0));
        BeastSpec tamed = BeastSpec.of(compose(Rarity.MYTHIC, false, Set.of(BoundBeastRite.TAMED)));
        assertTrue(tamed.strainPerSecond(5, 0) < mythic.strainPerSecond(5, 0));
        assertTrue(mythic.rampageSeconds(9, 0) > mythic.rampageSeconds(2, 0));
        assertEquals(1, BeastSpec.of(compose(Rarity.RARE, false, Set.of())).safeTails(100), "never past what the relic gives");
    }

    @Test
    void theBondKeepsDailyTallies() {
        BeastSpec spec = BeastSpec.of(compose(Rarity.MYTHIC, false, Set.of()));
        BeastBond b = BeastBond.NEW.on(4);
        for (int i = 0; i < BeastSpec.FEEDS + 3; i++) b = b.feed(false, spec);
        assertEquals(BeastSpec.FEEDS, b.fed());
        assertEquals(BeastSpec.FEEDS * BeastSpec.FEED, b.trust(), 1e-9);
        assertFalse(b.hungry());
        BeastBond fav = BeastBond.NEW.on(4).feed(true, spec);
        assertEquals(2 * BeastSpec.FEED, fav.trust(), 1e-9);
        for (int i = 0; i < BeastSpec.KILLS + 5; i++) b = b.kill(spec);
        assertEquals(BeastSpec.KILLS, b.kills());
        b = b.meet(BeastSpec.MEET_WIN, spec);
        assertTrue(b.met());
        BeastBond tomorrow = b.on(5);
        assertTrue(tomorrow.hungry() && !tomorrow.met() && tomorrow.kills() == 0);
        assertEquals(b.trust(), tomorrow.trust(), 1e-9);
        assertEquals(b, BeastBond.fromJson(b.toJson()));
        assertEquals(BeastBond.NEW, BeastBond.fromJson("{"));
        assertEquals(0, BeastBond.NEW.rampaged().trust(), 1e-9);
        assertEquals(BeastSpec.TRUST_MAX, new BeastBond(500, 0, 0, 0, false).trust(), 1e-9);
        BeastSpec tamed = BeastSpec.of(compose(Rarity.MYTHIC, false, Set.of(BoundBeastRite.TAMED)));
        assertTrue(BeastBond.NEW.on(1).feed(false, tamed).trust() > BeastBond.NEW.on(1).feed(false, spec).trust());
        for (String k : BeastSpec.KINDS) assertTrue(BeastSpec.FOODS.contains(BeastSpec.favourite(k)));
        Set<String> seen = new HashSet<>();
        for (long s = 0; s < 200; s++) seen.add(BeastSpec.kindOf(Seeds.mix(s)));
        assertEquals(new HashSet<>(BeastSpec.KINDS), seen);
    }

    @Test
    void everyPressIsReachable() {
        for (boolean cloaked : List.of(false, true)) {
            for (boolean partner : List.of(false, true)) {
                for (boolean out : List.of(false, true)) {
                    var b = CastBindings.assign(new ArrayList<>(BoundBeastRite.actions(cloaked, partner, out)));
                    if (out) {
                        assertEquals(BoundBeastRite.RECALL, b.idFor(CastBindings.Input.CAST));
                        continue;
                    }
                    assertEquals(BoundBeastRite.DRAW, b.idFor(CastBindings.Input.CAST));
                    if (cloaked) assertEquals(BoundBeastRite.RELEASE, b.idFor(CastBindings.Input.SNEAK_CAST));
                    else if (partner) assertEquals(BoundBeastRite.LOOSE, b.idFor(CastBindings.Input.SNEAK_CAST));
                }
            }
        }
    }

    @Test
    void everyLineAndPanelTextHasWords() {
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            for (boolean alone : List.of(false, true)) {
                Rite rite = compose(r, alone, Set.of(BoundBeastRite.TAMED));
                List<String> keys = new ArrayList<>();
                for (SignatureText.Line line : new BoundBeastRite().explain(rite, "x", 40)) keys.add(line.key());
                TestLang.assertHas(keys);
                BeastSpec s = BeastSpec.of(rite);
                List<BeastPanel.Now> nows = List.of(BeastPanel.Now.IDLE, new BeastPanel.Now(3, 60, false, false, 0, 0),
                        new BeastPanel.Now(5, 100, true, false, 0, 0), new BeastPanel.Now(0, 0, false, true, 0, 0),
                        new BeastPanel.Now(0, 0, false, false, 40, 0), new BeastPanel.Now(0, 0, false, false, 0, 90));
                for (String kind : BeastSpec.KINDS) {
                    for (BeastBond bond : List.of(BeastBond.NEW, new BeastBond(80, 1, BeastSpec.FEEDS, 2, true))) {
                        for (BeastPanel.Now now : nows) {
                            Page page = BeastPanel.page(s, kind, bond, now, List.of(0, 6));
                            Set<String> ids = new HashSet<>();
                            PanelTexts.walk(page.body(), ids);
                            assertEquals(now.meeting(), ids.contains(BeastPanel.LEAVE));
                            assertEquals(!now.meeting() && !bond.met(), ids.contains(BeastPanel.MEET));
                            assertEquals(!now.meeting() && bond.hungry(), ids.contains(BeastPanel.FEED + 0));
                        }
                    }
                }
            }
        }
        TestLang.assertHas("panel.relicforge.bound_beast");
    }
}
