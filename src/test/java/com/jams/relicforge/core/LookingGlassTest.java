package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.glass.GlassCollection;
import com.jams.relicforge.core.glass.GlassPanel;
import com.jams.relicforge.core.glass.GlassSpec;
import com.jams.relicforge.core.glass.MirrorSurfaces;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.LookingGlassRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Looking-Glass cornerstone: its rite, numbers, surfaces, what it collects, its panel page and its presses. */
class LookingGlassTest {
    private static RelicGenome relic(long seed, Rarity r, List<String> payloads, List<String> motifs, List<String> modifiers, String element) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, LookingGlassRite.DELIVERY, "", payloads, motifs, modifiers, List.of(element),
                List.of(), List.of(), "Test", List.of("active"), "", "");
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void theDeliveryAlwaysStepsIntoTheGlass() {
        assertEquals(Set.of(LookingGlassRite.ID), Rites.castKinds(LookingGlassRite.DELIVERY));
        for (long seed = 0; seed < 200; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                Rite rite = relic(seed, r, List.of("haste"), List.of(), List.of(), "ice").signature().rite();
                assertEquals(LookingGlassRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
            }
        }
        AxisEntry delivery = DefaultAxisPool.create().entries(AxisType.DELIVERY).stream()
                .filter(e -> e.id().equals(LookingGlassRite.DELIVERY)).findFirst().orElseThrow();
        assertEquals(Rarity.RARE, delivery.minRarity());
    }

    @Test
    void ranksAddPullTrophiesAndTheTrap() {
        for (long seed = 0; seed < 100; seed++) {
            GlassSpec rare = GlassSpec.of(relic(seed, Rarity.RARE, List.of("haste"), List.of(), List.of(), "ice").signature().rite(), Rarity.RARE);
            GlassSpec fabled = GlassSpec.of(relic(seed, Rarity.FABLED, List.of("haste"), List.of(), List.of(), "ice").signature().rite(), Rarity.FABLED);
            GlassSpec mythic = GlassSpec.of(relic(seed, Rarity.MYTHIC, List.of("haste"), List.of(), List.of(), "ice").signature().rite(), Rarity.MYTHIC);
            assertFalse(rare.pull() || rare.trap() || rare.keepsTrophies() || rare.far());
            assertTrue(rare.anchors() >= 2);
            assertTrue(fabled.pull() && fabled.keepsTrophies() && !fabled.trap() && !fabled.far());
            assertTrue(mythic.pull() && mythic.trap() && mythic.far() && mythic.trophies() >= fabled.trophies());
            assertTrue(rare.seconds() < mythic.seconds() && rare.cooldown() > mythic.cooldown());
            assertTrue(mythic.anchors() <= GlassSpec.MAX_ANCHORS && mythic.trophies() <= GlassSpec.MAX_TROPHIES);
        }
        GlassSpec m = GlassSpec.of(Rite.of(LookingGlassRite.ID, Rite.CAST, "trap", 1), Rarity.MYTHIC);
        assertTrue(m.traps(10, 20));
        assertFalse(m.traps(10.5, 20));
        assertFalse(m.traps(0, 20), "already dead");
        assertFalse(GlassSpec.of(Rite.of(LookingGlassRite.ID, Rite.CAST), Rarity.FABLED).traps(1, 20));
    }

    @Test
    void silveredStaysLongerAndThroughReachesOut() {
        double plain = 0, silvered = 0;
        for (long seed = 0; seed < 300; seed++) {
            plain += relic(seed, Rarity.FABLED, List.of("haste"), List.of(), List.of(), "ice").signature().rite().num("seconds", 0);
            Rite s = relic(seed, Rarity.FABLED, List.of("haste"), List.of(LookingGlassRite.THROUGH), List.of(LookingGlassRite.SILVERED), "ice")
                    .signature().rite();
            silvered += s.num("seconds", 0);
            assertTrue(GlassSpec.of(s, Rarity.FABLED).through());
        }
        assertTrue(silvered > 1.35 * plain, silvered + " vs " + plain);
        // The motif and modifier only roll on a Looking-Glass relic.
        var pool = DefaultAxisPool.create();
        AxisEntry through = pool.entries(AxisType.MOTIF).stream().filter(e -> e.id().equals(LookingGlassRite.THROUGH)).findFirst().orElseThrow();
        AxisEntry silver = pool.entries(AxisType.MODIFIER).stream().filter(e -> e.id().equals(LookingGlassRite.SILVERED)).findFirst().orElseThrow();
        assertEquals(Set.of("mirror"), through.requiresAny());
        assertEquals(Set.of("mirror"), silver.requiresAny());
        assertEquals(Rarity.FABLED, through.minRarity());
    }

    @Test
    void aLoneGlassIsStronger() {
        double with = 0, alone = 0;
        int nWith = 0, nAlone = 0;
        for (long seed = 0; seed < 600; seed++) {
            Signature s = relic(seed, Rarity.FABLED, List.of("haste"), List.of(), List.of(), "psychic").signature();
            double secs = s.rite().num("seconds", 0);
            if (s.riteOnly()) {
                alone += secs;
                nAlone++;
                assertEquals(6, s.rite().integer("anchors", 0));
            } else {
                with += secs;
                nWith++;
                assertEquals(4, s.rite().integer("anchors", 0));
            }
        }
        assertTrue(nAlone > 0 && nWith > 0);
        assertTrue(alone / nAlone > 1.3 * with / nWith);
    }

    @Test
    void everyLineHasText() throws Exception {
        String lang = lang();
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                RelicGenome g = relic(seed, r, List.of("haste"), r == Rarity.RARE ? List.of() : List.of(LookingGlassRite.THROUGH),
                        List.of(LookingGlassRite.SILVERED), "ice");
                for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) {
                    assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                }
            }
        }
        for (String k : List.of("relicforge.delivery.looking_glass", "relicforge.payload.reflect", "relicforge.motif.through_the_glass",
                "relicforge.modifier.silvered", "explain.relicforge.effect.reflect", "item.relicforge.trapped_reflection")) {
            assertTrue(lang.contains("\"" + k + "\""), k);
        }
    }

    @Test
    void mirrorsAreWhatShowsYourFace() {
        for (String id : List.of("minecraft:glass", "minecraft:glass_pane", "minecraft:red_stained_glass", "minecraft:tinted_glass",
                "minecraft:ice", "minecraft:packed_ice", "minecraft:blue_ice", "minecraft:polished_andesite", "minecraft:polished_blackstone",
                "minecraft:obsidian", "minecraft:iron_block", "somemod:frosted_glass")) {
            assertTrue(MirrorSurfaces.mirror(id, false), id);
        }
        for (String id : List.of("minecraft:stone", "minecraft:dirt", "minecraft:polished_andesite_slab", "minecraft:polished_blackstone_stairs",
                "minecraft:oak_planks", "", "minecraft:water")) {
            assertFalse(MirrorSurfaces.mirror(id, false), id);
        }
        assertTrue(MirrorSurfaces.mirror("minecraft:water", true), "still water");
    }

    @Test
    void theCollectionKeepsAnchorsAndTrophies() {
        GlassCollection c = GlassCollection.EMPTY;
        for (int i = 0; i < 4; i++) {
            c = c.withAnchor(new GlassCollection.Anchor(c.freshKey("a"), "", "minecraft:overworld", i, 64, 0), 3);
        }
        assertEquals(3, c.anchors().size(), "no more than the relic keeps");
        assertEquals("a1", c.homeAnchor().key(), "the first is home");
        c = c.withHome("a2").renamed("a2", "Pond");
        assertEquals("Pond", c.homeAnchor().name());
        c = c.withoutAnchor("a2");
        assertEquals("a1", c.homeAnchor().key(), "home falls back to the first");
        assertSame(c, c.withHome("nope"));

        for (int i = 0; i < 5; i++) {
            c = c.withTrophy(GlassCollection.Trophy.of(c.freshKey("t"), "minecraft:zombie", "entity.minecraft.zombie", false, "{}", false), 3);
        }
        assertEquals(3, c.trophies().size(), "the oldest go");
        assertEquals(List.of("t3", "t4", "t5"), c.trophies().stream().map(GlassCollection.Trophy::key).toList());
        assertEquals("t4", c.decoyTrophy().key(), "the decoy moved to the newest when its own went, and stays");
        c = c.withDecoy("t3").withoutTrophy("t3");
        assertEquals("t5", c.decoyTrophy().key(), "letting the decoy go picks the newest");
        assertSame(c, c.withTrophy(GlassCollection.Trophy.of("x", "a", "b", false, "", false), 0));
        assertEquals("", GlassCollection.Trophy.of("x", "a", "b", false, "x".repeat(GlassCollection.MAX_NBT + 1), true).nbt(),
                "a creature too big to keep goes out as a plain one of its kind");

        GlassCollection back = GlassCollection.fromJson(c.toJson());
        assertEquals(c, back);
        assertEquals(GlassCollection.EMPTY, GlassCollection.fromJson("{not json"));
    }

    @Test
    void thePanelPageOffersWhatItCan() throws Exception {
        String lang = lang();
        GlassSpec fabled = GlassSpec.of(Rite.of(LookingGlassRite.ID, Rite.CAST, "anchors", 2, "trophies", 4, "decoy", 8, "pull", 1), Rarity.FABLED);
        GlassCollection c = GlassCollection.EMPTY
                .withAnchor(new GlassCollection.Anchor("a1", "", "minecraft:overworld", 1, 64, 1), 2)
                .withTrophy(GlassCollection.Trophy.of("t1", "minecraft:zombie", "entity.minecraft.zombie", false, "", false), 4);
        List<GlassPanel.Point> points = List.of(new GlassPanel.Point(c.anchors().get(0), 12, true));
        GlassPanel.State inside = new GlassPanel.State(true, 9, "entity.minecraft.zombie", "panel.relicforge.glass.set_inside");
        Page page = GlassPanel.page(fabled, c, inside, points, Map.of());
        Panel panel = new Panel("relic", Txt.lit("x"), 0, List.of(page));
        assertNull(new PanelAction(GlassPanel.PAGE, GlassPanel.OUT, "").check(panel), "inside, an anchor in reach can be stepped out at");
        assertNotNull(new PanelAction(GlassPanel.PAGE, GlassPanel.ADD, "").check(panel), "no shard from inside");
        assertEquals(GlassPanel.OUT, GlassPanel.apply(c, points, new PanelAction(GlassPanel.PAGE, GlassPanel.OUT, ""), Map.of()).what());
        assertEquals(GlassPanel.RELEASE, GlassPanel.apply(c, points, new PanelAction(GlassPanel.PAGE, GlassPanel.RELEASE, ""), Map.of()).what());
        assertNull(GlassPanel.apply(c, points, new PanelAction(GlassPanel.PAGE, GlassPanel.DECOY, "t1"), Map.of()), "already the decoy");
        assertNull(GlassPanel.apply(c, points, new PanelAction(GlassPanel.PAGE, GlassPanel.NAME, " "), Map.of()), "same empty name");
        assertEquals("Pond", GlassPanel.apply(c, points, new PanelAction(GlassPanel.PAGE, GlassPanel.NAME, "  Pond "), Map.of()).value());

        // Outside, beside a mirror: a shard can be left; stepping out at an anchor can't.
        List<GlassPanel.Point> out = List.of(new GlassPanel.Point(c.anchors().get(0), 12, false));
        Page outside = GlassPanel.page(fabled, c, new GlassPanel.State(false, 0, "", null), out, Map.of());
        Panel p2 = new Panel("relic", Txt.lit("x"), 0, List.of(outside));
        assertNull(new PanelAction(GlassPanel.PAGE, GlassPanel.ADD, "").check(p2));
        assertNotNull(new PanelAction(GlassPanel.PAGE, GlassPanel.OUT, "").check(p2));

        // Every text the page shows has a lang line.
        List<String> keys = new ArrayList<>();
        collectKeys(page.toMap(), keys);
        collectKeys(outside.toMap(), keys);
        collectKeys(GlassPanel.page(GlassSpec.of(Rite.of(LookingGlassRite.ID, Rite.CAST), Rarity.RARE), GlassCollection.EMPTY,
                new GlassPanel.State(false, 5, "", "panel.relicforge.glass.set_no_surface"), List.of(), Map.of()).toMap(), keys);
        assertTrue(keys.size() > 15, keys.toString());
        for (String k : keys) if (k.startsWith("panel.") || k.startsWith("rite.")) assertTrue(lang.contains("\"" + k + "\""), k);
    }

    @SuppressWarnings("unchecked")
    private static void collectKeys(Object o, List<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collectKeys(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collectKeys(v, out);
        }
    }

    @Test
    void everyPressIsReachableWhereItMatters() {
        for (boolean inside : List.of(false, true))
            for (boolean pullable : List.of(false, true))
                for (boolean home : List.of(false, true))
                    for (boolean decoy : List.of(false, true))
                        for (boolean secondary : List.of(false, true)) {
                            if (inside && (pullable || decoy) || !inside && home) continue;
                            var where = new LookingGlassRite.Where(inside, pullable, home, decoy);
                            var acts = new ArrayList<>(LookingGlassRite.actions(where));
                            if (secondary) acts.add(CastBindings.Action.of(CastBindings.SECONDARY, 1, Input.SNEAK_CAST));
                            var b = CastBindings.assign(acts);
                            String state = where + " secondary " + secondary;
                            for (var a : acts) if (!a.id().equals(CastBindings.SECONDARY)) assertTrue(b.reachable(a.id()), a.id() + " at " + state);
                            if (inside) assertEquals(LookingGlassRite.STEP_OUT, b.idFor(Input.CAST), state);
                            if (inside && home) assertEquals(LookingGlassRite.TO_ANCHOR, b.idFor(Input.SNEAK_CAST), state);
                            if (!inside) assertEquals(pullable ? LookingGlassRite.PULL : LookingGlassRite.STEP_IN, b.idFor(Input.CAST), state);
                            if (!inside && decoy) assertEquals(LookingGlassRite.DECOY_OUT, b.idFor(Input.SNEAK_CAST), state);
                            // Nothing of the glass's to do on sneak-cast: the relic's own secondary keeps it.
                            if (secondary && !(inside && home) && !(!inside && decoy)) {
                                assertEquals(CastBindings.SECONDARY, b.idFor(Input.SNEAK_CAST), state);
                            }
                        }
    }
}
