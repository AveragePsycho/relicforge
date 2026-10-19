package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.nullspace.Hush;
import com.jams.relicforge.core.nullspace.NullRules;
import com.jams.relicforge.core.nullspace.NullSpec;
import com.jams.relicforge.core.nullspace.NullspacePanel;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.NullspaceRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.PanelLayout;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Nullspace (rf444): its tiers, the field's slowing, poise, points, the Hush and its panel page. */
class NullspaceTest {
    private static final PanelLayout.Sizer SIZER = (t, w) -> {
        int chars = Math.max(1, Txt.plain(t).length());
        return 10 * Math.max(1, (int) Math.ceil(chars * 6.0 / Math.max(6, w)));
    };
    private static final AxisPool POOL = DefaultAxisPool.create();

    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs, List<String> modifiers) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, List.of("spatial"), List.of(),
                List.of(), "Test", List.of("active"), "", "");
    }

    private static NullSpec field(long seed, Rarity r, List<String> motifs, List<String> modifiers) {
        Rite rite = relic(seed, r, NullspaceRite.DELIVERY, List.of("barrier"), motifs, modifiers).signature().rite();
        assertEquals(NullspaceRite.ID, rite.kind());
        assertEquals(Rite.CAST, rite.trigger());
        return NullSpec.of(rite);
    }

    @Test
    void tiersGrowTheFieldThenPointsThenErasure() {
        for (long seed = 0; seed < 100; seed++) {
            NullSpec rare = field(seed, Rarity.RARE, List.of(), List.of());
            NullSpec fabled = field(seed, Rarity.FABLED, List.of(), List.of());
            NullSpec mythic = field(seed, Rarity.MYTHIC, List.of(), List.of());
            assertTrue(rare.field() && rare.points() == 0 && !rare.erase());
            assertTrue(fabled.points() >= 2 && !fabled.erase());
            assertTrue(mythic.points() >= 3 && mythic.erase());
            assertTrue(rare.radius() >= 4 && mythic.radius() > rare.radius() - 1.01);
            assertTrue(fabled.hush() > rare.hush() - 3 && mythic.hush() >= 12);
        }
        // Vast widens it; refraction turns its param on.
        NullSpec plain = field(7, Rarity.FABLED, List.of(), List.of()), vast = field(7, Rarity.FABLED, List.of(), List.of(NullspaceRite.VAST));
        assertEquals(plain.radius() * 1.4, vast.radius(), 1e-2);
        assertTrue(vast.pointRadius() > plain.pointRadius());
        assertTrue(field(7, Rarity.FABLED, List.of(NullspaceRite.REFRACTION), List.of()).refract());
        assertFalse(plain.refract());
    }

    @Test
    void gravityPointCarriesTheRiteOnHits() {
        Rite rite = relic(3, Rarity.FABLED, "bolt", List.of("burst_damage", NullspaceRite.GRAVITY_POINT), List.of(), List.of()).signature().rite();
        assertEquals(NullspaceRite.ID, rite.kind());
        assertEquals(Rite.HIT, rite.trigger());
        NullSpec s = NullSpec.of(rite);
        assertFalse(s.field());
        assertTrue(s.chance() > 0 && s.chance() <= 0.45);
        assertTrue(s.points() >= 1);
    }

    @Test
    void companionsRollOnlyWhereTheyMean() {
        assertEquals(Set.of("rite:nullspace"), POOL.require(AxisType.MOTIF, NullspaceRite.REFRACTION).requiresAny());
        assertEquals(Set.of("nullspace"), POOL.require(AxisType.MODIFIER, NullspaceRite.VAST).requiresAny());
        RelicGenerator gen = new RelicGenerator(POOL);
        int fields = 0;
        Set<String> seen = new TreeSet<>();
        for (long seed = 0; seed < 30000 && fields < 200; seed++) {
            RelicGenome g = gen.generate(Rarity.MYTHIC, Seeds.mix(seed), Set.of());
            boolean ours = g.delivery().equals(NullspaceRite.DELIVERY) || g.payloads().contains(NullspaceRite.GRAVITY_POINT);
            if (g.motifs().contains(NullspaceRite.REFRACTION)) assertTrue(ours, g.delivery() + " rolled refraction");
            if (g.modifiers().contains(NullspaceRite.VAST)) assertTrue(ours, g.delivery() + " rolled vast");
            if (!g.delivery().equals(NullspaceRite.DELIVERY)) continue;
            fields++;
            assertEquals(NullspaceRite.ID, g.signature().rite().kind());
            seen.addAll(g.motifs());
            seen.addAll(g.modifiers());
        }
        assertTrue(fields > 20, "fields generated: " + fields);
        assertTrue(seen.contains(NullspaceRite.REFRACTION) && seen.contains(NullspaceRite.VAST), seen.toString());
    }

    @Test
    void sneakCastSetsPointsOnlyOnceThereAreAny() {
        assertTrue(NullspaceRite.actions(false).isEmpty());
        CastBindings.Bindings b = CastBindings.assign(NullspaceRite.actions(true));
        assertEquals(NullspaceRite.POINT_ACTION, b.idFor(CastBindings.Input.SNEAK_CAST));
        assertNull(b.idFor(CastBindings.Input.CAST), "a plain press still toggles the field");
    }

    @Test
    void theFieldSlowsWhatComesAtYouAndNothingElse() {
        double r = 5, slow = 0.9;
        assertEquals(1, NullRules.keep(5.5, r, slow, false));
        assertEquals(0, NullRules.keep(1.0, r, slow, false));
        double prev = 1;
        for (double d = r; d > NullRules.INNER; d -= 0.25) {
            double k = NullRules.keep(d, r, slow, false);
            assertTrue(k <= prev + 1e-9, "deeper keeps less");
            assertTrue(NullRules.keep(d, r, slow, true) <= k, "a known kind is held harder");
            prev = k;
        }
        // An arrow at 3 blocks a tick, aimed straight at you from the edge, never reaches the inner edge.
        double d = r, v = 3;
        for (int t = 0; t < 200; t++) {
            v *= NullRules.keep(d, r, slow, false);
            d -= v;
            assertTrue(d > NullRules.INNER - 0.75, "it got through at tick " + t);
        }
        // Going past: untouched.
        double[] past = NullRules.damp(new double[] {0, 0, 1}, new double[] {3, 0, 0}, 0.1);
        assertArrayEquals(new double[] {0, 0, 1}, past, 1e-9);
        // Coming in at an angle: only the approach is cut.
        double[] in = NullRules.damp(new double[] {-1, 0, 1}, new double[] {3, 0, 0}, 0);
        assertArrayEquals(new double[] {0, 0, 1}, in, 1e-9);
        assertTrue(NullRules.approach(new double[] {-1, 0, 0}, new double[] {3, 0, 0}) > 0);
    }

    @Test
    void poiseMakesItCheaperAndBluntsBlows() {
        assertEquals(0, NullRules.poise(0, 20), 1e-9);
        assertEquals(0.5, NullRules.poise(200, 20), 1e-9);
        assertEquals(1, NullRules.poise(10_000, 20), 1e-9);
        assertEquals(10, NullRules.upkeep(10, 0, 0.6), 1e-9);
        assertEquals(4, NullRules.upkeep(10, 1, 0.6), 1e-9);
        assertTrue(NullRules.upkeep(10, 1, 5) > 0, "never free");
        assertEquals(8, NullRules.blunted(10, 0.2, false), 1e-9);
        assertEquals(7, NullRules.blunted(10, 0.2, true), 1e-9);
        assertTrue(NullRules.blunted(10, 0.9, true) >= 1.99, "never a full block");
    }

    @Test
    void pointsPullPushAndFuse() {
        assertTrue(NullRules.radial(NullRules.Point.PULL, 2, 6, 1) < 0);
        assertTrue(NullRules.radial(NullRules.Point.PUSH, 2, 6, 1) > 0);
        assertEquals(0, NullRules.radial(NullRules.Point.PUSH, 7, 6, 1));
        assertTrue(Math.abs(NullRules.radial(NullRules.Point.PULL, 1, 6, 1)) > Math.abs(NullRules.radial(NullRules.Point.PULL, 5, 6, 1)));
        assertTrue(NullRules.bend(NullRules.Point.PULL, 3, 6) > 0);
        assertTrue(NullRules.bend(NullRules.Point.PUSH, 3, 6) < 0);
        assertEquals(0, NullRules.bend(NullRules.Point.PULL, 20, 6));
        assertTrue(NullRules.fuses(NullRules.Point.PUSH, NullRules.Point.PULL, 2, true));
        assertFalse(NullRules.fuses(NullRules.Point.PUSH, NullRules.Point.PULL, 2, false), "only at Mythic");
        assertFalse(NullRules.fuses(NullRules.Point.PUSH, NullRules.Point.PUSH, 2, true));
        assertFalse(NullRules.fuses(NullRules.Point.PUSH, NullRules.Point.PULL, NullRules.FUSE + 0.5, true));
        assertEquals(NullRules.Point.PUSH, NullRules.next("push", NullRules.Point.PUSH));
        assertEquals(NullRules.Point.PUSH, NullRules.next(Hush.ALTERNATE, NullRules.Point.PULL));
        assertEquals(NullRules.Point.PULL, NullRules.next(Hush.ALTERNATE, NullRules.Point.PUSH));
    }

    @Test
    void theHushLearnsKeepsAndForgets() {
        Hush h = Hush.EMPTY;
        h = h.stopped("minecraft:arrow", "entity.minecraft.arrow", 5, 2);
        h = h.stopped("minecraft:arrow", "entity.minecraft.arrow", 7, 2);
        assertTrue(h.known("minecraft:arrow", 12));
        h = h.stopped("minecraft:zombie", "entity.minecraft.zombie", 1, 2);
        Hush full = h.stopped("minecraft:skeleton", "entity.minecraft.skeleton", 1, 2);
        assertEquals(h, full, "a full Hush learns nothing new");
        assertTrue(full.full(2));
        h = h.forget("minecraft:zombie").stopped("minecraft:skeleton", "entity.minecraft.skeleton", 1, 2);
        assertNotNull(h.entry("minecraft:skeleton"));
        assertEquals(1, h.knownCount(12));
        assertEquals(Hush.CAP, h.stopped("minecraft:arrow", "x", 5000, 2).entry("minecraft:arrow").count());
        Hush tuned = h.tuned(new Hush.Tune(false, false, true, false, Hush.ALTERNATE)).placed(NullRules.Point.PULL);
        assertEquals(tuned, Hush.fromJson(tuned.toJson()));
        assertEquals(Hush.EMPTY, Hush.fromJson("not json"));
        assertEquals("pull", new Hush.Tune(true, true, true, true, "sideways").next());
    }

    private static List<Page> pages() {
        List<Page> out = new ArrayList<>();
        Hush h = Hush.EMPTY.stopped("minecraft:arrow", "entity.minecraft.arrow", 14, 9)
                .stopped("minecraft:zombie", "entity.minecraft.zombie", 3, 9);
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            NullSpec s = field(11, r, List.of(NullspaceRite.REFRACTION), List.of());
            out.add(NullspacePanel.page(s, Hush.EMPTY, NullspacePanel.State.OFF, false, Map.of()));
            out.add(NullspacePanel.page(s, h, new NullspacePanel.State(true, 0.6, 1), false, Map.of(NullspacePanel.KIND, "minecraft:arrow")));
            Rite hit = relic(3, r, "bolt", List.of("burst_damage", NullspaceRite.GRAVITY_POINT), List.of(), List.of()).signature().rite();
            out.add(NullspacePanel.page(NullSpec.of(hit), Hush.EMPTY, NullspacePanel.State.OFF, hit.integer("pushes", 0) > 0, Map.of()));
        }
        return out;
    }

    @Test
    void thePageOffersWhatTheTierAllowsAndAppliesIt() {
        NullSpec rare = field(11, Rarity.RARE, List.of(), List.of()), fabled = field(11, Rarity.FABLED, List.of(), List.of());
        Hush h = Hush.EMPTY.stopped("minecraft:arrow", "entity.minecraft.arrow", 3, 6);
        Page rp = NullspacePanel.page(rare, h, NullspacePanel.State.OFF, false, Map.of());
        assertNull(rp.body().find(NullspacePanel.NEXT), "no points below Fabled");
        Page fp = NullspacePanel.page(fabled, h, NullspacePanel.State.OFF, false, Map.of());
        assertNotNull(fp.body().find(NullspacePanel.NEXT));
        Panel panel = new Panel("relic:9", Txt.lit("Null"), 0xB8A8F0, List.of(fp));
        Map<String, String> view = new HashMap<>();
        PanelAction push = new PanelAction(NullspacePanel.PAGE, NullspacePanel.NEXT, "push");
        assertNull(push.check(panel));
        assertEquals("push", NullspacePanel.apply(h, push, view).tune().next());
        assertNotNull(new PanelAction(NullspacePanel.PAGE, NullspacePanel.NEXT, "sideways").check(panel));
        PanelAction off = new PanelAction(NullspacePanel.PAGE, NullspacePanel.ALLIES, "false");
        assertNull(off.check(panel));
        assertFalse(NullspacePanel.apply(h, off, view).tune().allies());
        PanelAction forget = new PanelAction(NullspacePanel.PAGE, NullspacePanel.FORGET, "");
        assertNull(forget.check(panel));
        assertTrue(NullspacePanel.apply(h, forget, view).entries().isEmpty());
    }

    @Test
    void pagesLayOutAndAreTranslated() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> keys = new TreeSet<>();
        for (Page page : pages()) {
            for (int width : new int[] {200, 352}) {
                List<PanelLayout.Placed> placed = PanelLayout.layout(page.body(), 10, 20, width, SIZER);
                PanelLayout.Placed root = placed.get(0);
                for (PanelLayout.Placed q : placed) {
                    assertTrue(q.x() >= root.x() && q.x() + q.w() <= root.x() + root.w(), q.widget().kind() + " spills sideways");
                }
            }
            Panel panel = new Panel("relic:9", Txt.lit("Null"), 0xB8A8F0, List.of(page));
            for (Widget w : page.body().flatten()) {
                if (w.id().isEmpty() || !w.kind().equals(Widgets.BUTTON) || !w.enabled()) continue;
                assertNull(new PanelAction(page.id(), w.id(), "").check(panel));
            }
            assertEquals(page.toMap().toString(), Page.fromMap(page.toMap()).toMap().toString());
            collect(page.toMap(), keys);
        }
        for (String k : keys) if (!k.startsWith("entity.")) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
        for (String e : List.of("relicforge.delivery.null_field", "relicforge.payload.gravity_point", "relicforge.motif.refraction",
                "relicforge.modifier.vast")) {
            assertTrue(lang.contains("\"" + e + "\""), e);
        }
    }

    private static void collect(Object o, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collect(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collect(v, out);
        }
    }
}
