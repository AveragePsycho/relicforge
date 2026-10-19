package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.UmbralRite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.umbral.ShadowHold;
import com.jams.relicforge.core.umbral.ShadowHoldPanel;
import com.jams.relicforge.core.umbral.UmbralSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Umbral, the shadow cornerstone: its relics, tiers, presses, connected darkness and the shadow's hold. */
class UmbralTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, List.of(), modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    @Test
    void theUmbralDeliveryAlwaysCastsTheRiteAndTiersAddTheHoldThenTheEclipse() {
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, "umbral", List.of("burst_damage"), List.of(), List.of("shadow")).signature().rite();
                assertEquals(UmbralRite.ID, rite.kind(), "seed " + seed);
                assertEquals(Rite.CAST, rite.trigger());
                UmbralSpec s = UmbralSpec.of(rite);
                assertTrue(s.dark() >= 7 && s.reach() >= 16 && s.seconds() >= 8);
                assertEquals(r == Rarity.RARE, !s.hold(), r + " hold");
                assertEquals(r == Rarity.MYTHIC, s.eclipse(), r + " eclipse");
                if (r != Rarity.RARE) assertTrue(s.creatures() >= 2 && s.items() >= 6 && s.servantSeconds() >= 30);
            }
        }
    }

    @Test
    void deepShadowSinksIntoBrighterLight() {
        int plain = 0, deep = 0;
        for (long seed = 0; seed < 50; seed++) {
            plain = Math.min(plain == 0 ? 99 : plain, UmbralSpec.of(relic(seed, Rarity.FABLED, "umbral", List.of("burst_damage"), List.of(), List.of("shadow"))
                    .signature().rite()).dark());
            deep = Math.min(deep == 0 ? 99 : deep, UmbralSpec.of(relic(seed, Rarity.FABLED, "umbral", List.of("burst_damage"),
                    List.of("deep_shadow"), List.of("shadow")).signature().rite()).dark());
        }
        assertTrue(deep >= plain + 4, plain + " vs " + deep);
    }

    @Test
    void shadowRelicsLeanToUmbralOnTheirHits() {
        int umbral = 0;
        for (long seed = 0; seed < 2000; seed++) {
            Rite rite = relic(seed, Rarity.FABLED, "bolt", List.of("burst_damage"), List.of(), List.of("shadow")).signature().rite();
            if (!rite.kind().equals(UmbralRite.ID)) continue;
            umbral++;
            assertEquals(Rite.HIT, rite.trigger());
            assertTrue(rite.num("chance", 0) > 0 && rite.cooldownSeconds() > 0);
        }
        assertTrue(umbral > 20, "only " + umbral + " shadow relics leaned to umbral");
    }

    @Test
    void everyPressHasAnInputWhereItApplies() {
        for (boolean sunk : new boolean[] {false, true}) {
            for (boolean swallow : new boolean[] {false, true}) {
                for (boolean raise : new boolean[] {false, true}) {
                    for (boolean eclipse : new boolean[] {false, true}) {
                        var b = CastBindings.assign(UmbralRite.actions(new UmbralRite.Where(sunk, swallow, raise, eclipse)));
                        assertTrue(b.unbound().isEmpty(), b.unbound().toString());
                        if (sunk) {
                            assertEquals(UmbralRite.EMERGE, b.idFor(Input.CAST));
                            assertEquals(eclipse ? UmbralRite.ECLIPSE : null, b.idFor(Input.SNEAK_CAST));
                        } else {
                            assertEquals(UmbralRite.SINK, b.idFor(Input.CAST));
                            String sneak = swallow ? UmbralRite.SWALLOW : raise ? UmbralRite.RAISE : null;
                            assertEquals(sneak, b.idFor(Input.SNEAK_CAST));
                        }
                    }
                }
            }
        }
    }

    @Test
    void theDarkMustRunUnbroken() {
        UmbralSpec s = new UmbralSpec(7, 16, 8, 0, 0, 0, 0, 0, 0, 0, 90, 0);
        assertTrue(s.connected(new int[] {3, 4, 5, 6, 7, 2, 1, 0}, null));
        assertTrue(s.connected(new int[] {3, 4, 5, 12, 7, 2, 1, 0}, null), "one lamp in eight is let through");
        assertFalse(s.connected(new int[] {3, 12, 13, 2, 1, 0, 0, 0}, null), "never two in a row");
        assertFalse(s.connected(new int[] {3, 12, 2, 12, 1, 0, 0, 0}, null), "nor two in eight");
        assertTrue(s.connected(new int[] {3, 12, 13, 2}, new boolean[] {false, true, true, false}), "a nightfall is dark");
    }

    @Test
    void swallowingTakesTheWornDownOrTheBound() {
        UmbralSpec s = new UmbralSpec(7, 24, 12, 6, 2, 30, 0.3, 60, 0, 0, 90, 0);
        assertTrue(s.swallowable(5, 20, false));
        assertFalse(s.swallowable(15, 20, false));
        assertTrue(s.swallowable(15, 20, true));
        assertFalse(s.swallowable(5, 100, true), "too big for the shadow");
        assertFalse(new UmbralSpec(7, 16, 8, 0, 0, 0, 0.3, 60, 0, 0, 90, 0).swallowable(1, 20, true), "Rare keeps no creatures");
        assertEquals(0, UmbralSpec.bond(2));
        assertEquals(1, UmbralSpec.bond(3));
        assertEquals(UmbralSpec.MAX_BOND, UmbralSpec.bond(999));
        assertEquals(1.2, UmbralSpec.bondBoost(6), 1e-9);
    }

    private static ShadowHold.Kept kept(String key) {
        return new ShadowHold.Kept(key, "minecraft:wolf", "entity.minecraft.wolf", "", 4, 8, 0, "{Health:4.0f}", "", 0);
    }

    @Test
    void theHoldKeepsWhatItHasRoomForAndRoundTrips() {
        ShadowHold h = ShadowHold.EMPTY.withCreature(kept("a"), 2).withCreature(kept("b"), 2);
        assertNull(h.withCreature(kept("c"), 2));
        h = h.withItem(new ShadowHold.Item("minecraft:torch", 16, "block.minecraft.torch", "", "{Count:16b,id:\"minecraft:torch\"}"), 6);
        h = h.with("a", h.creature("a").sentOut("1234").withKill()).withReady("b");
        ShadowHold back = ShadowHold.fromJson(h.toJson());
        assertEquals(h, back);
        assertEquals("a", back.servingAs("1234").key());
        assertEquals("b", back.next(0).key());
        // Out or resting, it can't rise; the ready one let go, the next one answers.
        ShadowHold rest = back.with("b", back.creature("b").back(4, "{}", 100));
        assertNull(rest.next(50));
        assertEquals("b", rest.next(100).key());
        ShadowHold freed = back.with("b", null);
        assertEquals("", freed.ready());
        assertNull(freed.next(0));
    }

    @Test
    void thePageOffersOnlyWhatItCanDo() {
        UmbralSpec s = new UmbralSpec(7, 24, 12, 6, 2, 30, 0.3, 60, 0, 0, 90, 0);
        assertNull(ShadowHoldPanel.page(ShadowHold.EMPTY, new UmbralSpec(7, 16, 8, 0, 0, 0, 0, 0, 0, 0, 90, 0), 0, true));
        ShadowHold h = ShadowHold.EMPTY.withCreature(kept("a"), 2).withCreature(kept("b"), 2);
        h = h.with("a", h.creature("a").sentOut("1234"));
        Page page = ShadowHoldPanel.page(h, s, 0, false);
        var panel = new com.jams.relicforge.core.ui.panel.Panel("relic", com.jams.relicforge.core.ui.panel.Txt.lit("x"), 0, List.of(page));
        assertNull(new PanelAction(ShadowHoldPanel.PAGE, "raise:b", "").check(panel));
        assertNotNull(new PanelAction(ShadowHoldPanel.PAGE, "raise:a", "").check(panel), "a is out already");
        assertNull(new PanelAction(ShadowHoldPanel.PAGE, "call:a", "").check(panel));
        assertNotNull(new PanelAction(ShadowHoldPanel.PAGE, "free:a", "").check(panel), "can't let go of one that's out");
        assertNotNull(new PanelAction(ShadowHoldPanel.PAGE, "stash", "").check(panel), "nothing in hand");
        assertNull(new PanelAction(ShadowHoldPanel.PAGE, "ready", "b").check(panel));
        var c = ShadowHoldPanel.apply(h, new PanelAction(ShadowHoldPanel.PAGE, "ready", "b"));
        assertEquals("b", c.hold().ready());
        assertEquals("", c.verb());
        c = ShadowHoldPanel.apply(h, new PanelAction(ShadowHoldPanel.PAGE, "raise:b", ""));
        assertEquals("raise", c.verb());
        assertEquals("b", c.arg());
        assertEquals("", ShadowHoldPanel.apply(h, new PanelAction(ShadowHoldPanel.PAGE, "take:5", "")).verb(), "no such stack");
    }

    @Test
    void entriesExistAndPrimitivesAreKnown() throws Exception {
        assertTrue(pool.get(AxisType.DELIVERY, "umbral").isPresent());
        assertTrue(pool.get(AxisType.PAYLOAD, "shadow_bind").isPresent());
        assertTrue(pool.get(AxisType.MOTIF, "nightfall").isPresent());
        assertTrue(pool.get(AxisType.MODIFIER, "deep_shadow").isPresent());
        assertTrue(Primitives.EFFECTS.contains("shadow_bind") && Primitives.EFFECTS.contains("nightfall"));
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (Rarity r : List.of(Rarity.FABLED, Rarity.MYTHIC)) {
            RelicGenome g = relic(7, r, "umbral", List.of("burst_damage"), List.of(), List.of("shadow"));
            for (SignatureText.Line l : new UmbralRite().explain(g.signature().rite(), "x", 5)) {
                assertTrue(lang.contains("\"" + l.key() + "\""), l.key());
            }
        }
    }
}
