package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.Rites;
import com.jams.relicforge.core.rite.TransmutationRite;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.transmute.Circle;
import com.jams.relicforge.core.transmute.CircleBook;
import com.jams.relicforge.core.transmute.Ground;
import com.jams.relicforge.core.transmute.Plan;
import com.jams.relicforge.core.transmute.Shape;
import com.jams.relicforge.core.transmute.Toll;
import com.jams.relicforge.core.transmute.TransmutePanel;
import com.jams.relicforge.core.transmute.TransmuteSpec;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Panel;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The Transmutation cornerstone: its rite, grounds, shapes, circle book and panel page. */
class TransmuteTest {
    private static RelicGenome relic(long seed, Rarity r, String delivery, List<String> payloads, List<String> motifs,
                                     List<String> modifiers, List<String> elements) {
        return new RelicGenome(Seeds.mix(seed), r, 1, 1.0, delivery, "", payloads, motifs, modifiers, elements, List.of(), List.of(),
                "Test", List.of("active"), "", "");
    }

    private static Rite transmute(long seed, Rarity r, List<String> motifs, List<String> modifiers) {
        return relic(seed, r, TransmutationRite.DELIVERY, List.of("burst_damage"), motifs, modifiers, List.of("earth")).signature().rite();
    }

    private static String lang() throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
    }

    @Test
    void theDeliveryAlwaysTransmutesAndGrowsWithRarity() {
        int lastSlots = 0;
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            int most = 0;
            for (long seed = 0; seed < 200; seed++) {
                Rite rite = transmute(seed, r, List.of(), List.of());
                assertEquals(TransmutationRite.ID, rite.kind());
                assertEquals(Rite.CAST, rite.trigger());
                TransmuteSpec s = TransmuteSpec.of(rite);
                assertEquals(r == Rarity.MYTHIC, s.forbidden(), "only Mythic learns the forbidden circles");
                assertEquals(r, s.rarity());
                assertTrue(s.start().contains(Shape.SPEAR) && s.start().size() >= 2);
                assertTrue(s.slots() >= s.start().size() - 1 && s.slots() >= 2);
                most = Math.max(most, s.slots());
            }
            assertTrue(most > lastSlots, r + " holds more circles than the rarity below");
            lastSlots = most;
        }
        assertEquals(Set.of(TransmutationRite.ID), Rites.castKinds(TransmutationRite.DELIVERY));
        AxisEntry d = DefaultAxisPool.create().require(AxisType.DELIVERY, TransmutationRite.DELIVERY);
        assertTrue(d.minRarity().atLeast(Rites.get(TransmutationRite.ID).orElseThrow().minRarity()));
    }

    @Test
    void supportingEntriesChangeTheRiteAndOnlyRollAlongsideIt() {
        TransmuteSpec plain = TransmuteSpec.of(transmute(7, Rarity.FABLED, List.of(), List.of()));
        TransmuteSpec both = TransmuteSpec.of(transmute(7, Rarity.FABLED, List.of(TransmutationRite.EXCHANGE), List.of(TransmutationRite.CIRCLELESS)));
        assertFalse(plain.exchange() || plain.circleless());
        assertTrue(both.exchange() && both.circleless());
        assertTrue(both.reach() > plain.reach(), "circleless reaches further");
        var pool = DefaultAxisPool.create();
        assertTrue(pool.require(AxisType.MOTIF, TransmutationRite.EXCHANGE).requiresAny().contains("rite:transmutation"));
        assertTrue(pool.require(AxisType.MODIFIER, TransmutationRite.CIRCLELESS).requiresAny().contains("rite:transmutation"));
        assertTrue(pool.require(AxisType.PAYLOAD, TransmutationRite.DECONSTRUCT).effects().stream().anyMatch(e -> e.type().equals("deconstruct")));
        assertTrue(com.jams.relicforge.core.compose.Primitives.EFFECTS.contains("deconstruct"));
    }

    @Test
    void earthReliesSometimesTransmuteOnAHit() {
        int hits = 0;
        for (long seed = 0; seed < 3000; seed++) {
            Rite rite = relic(seed, Rarity.FABLED, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("earth")).signature().rite();
            if (!rite.kind().equals(TransmutationRite.ID)) continue;
            hits++;
            assertEquals(Rite.HIT, rite.trigger());
            assertTrue(rite.cooldownSeconds() > 0);
        }
        assertTrue(hits > 0, "an earth relic can lean into transmutation");
    }

    @Test
    void groundsAreWhatTheBlocksAre() {
        assertEquals(Ground.METAL, Ground.classify("minecraft:iron_ore", Set.of("forge:ores")));
        assertEquals(Ground.METAL, Ground.classify("minecraft:deepslate_copper_ore", Set.of()));
        assertEquals(Ground.SAND, Ground.classify("minecraft:sand", Set.of("minecraft:sand")));
        assertEquals(Ground.SAND, Ground.classify("minecraft:red_sandstone", Set.of()));
        assertEquals(Ground.NETHER, Ground.classify("minecraft:soul_sand", Set.of()));
        assertEquals(Ground.NETHER, Ground.classify("minecraft:netherrack", Set.of("minecraft:base_stone_nether")));
        assertEquals(Ground.EARTH, Ground.classify("minecraft:grass_block", Set.of("minecraft:dirt")));
        assertEquals(Ground.EARTH, Ground.classify("minecraft:gravel", Set.of()));
        assertEquals(Ground.WOOD, Ground.classify("minecraft:oak_log", Set.of("minecraft:logs")));
        assertEquals(Ground.ICE, Ground.classify("minecraft:packed_ice", Set.of("minecraft:ice")));
        assertEquals(Ground.CRYSTAL, Ground.classify("minecraft:amethyst_block", Set.of()));
        assertEquals(Ground.STONE, Ground.classify("minecraft:deepslate", Set.of()));
        assertEquals(Ground.STONE, Ground.classify("somemod:weird_rock", Set.of()));
        // Sand runs into glass; anything else that falls is made firm; the rest stays itself.
        assertEquals("minecraft:glass", Ground.madeAs("minecraft:sand", Ground.SAND, true));
        assertEquals("minecraft:orange_stained_glass", Ground.madeAs("minecraft:red_sand", Ground.SAND, true));
        assertEquals("minecraft:coarse_dirt", Ground.madeAs("minecraft:gravel", Ground.EARTH, true));
        assertEquals("", Ground.madeAs("minecraft:stone", Ground.STONE, false));
        for (Ground g : Ground.values()) assertTrue(g.power > 0);
        assertTrue(Ground.METAL.power > Ground.STONE.power && Ground.STONE.power > Ground.WOOD.power);
    }

    @Test
    void shapesCostWhatTheyAreMadeOf() {
        for (Shape s : Shape.values()) {
            for (int size = 1; size <= 3; size++) {
                int cost = s.cost(size);
                assertTrue(cost > 0, s + " " + size);
                assertTrue(s.least(size) <= cost, s + " can be made at all");
                if (size > 1) assertTrue(cost >= s.cost(size - 1), s + " grows with size");
                List<Plan.Cell> cells = Plan.of(s, size);
                switch (s) {
                    case WALL, PILLAR, LANCE, DOME -> assertEquals(cost, cells.size(), s + " costs its cells");
                    case CANNON -> assertEquals(Plan.CANNON_BODY, cells.size());
                    default -> assertTrue(cells.isEmpty());
                }
                assertEquals(cells.size(), new HashSet<>(cells.stream().map(c -> c.x() + "," + c.y() + "," + c.z()).toList()).size(),
                        s + " never puts two blocks in one place");
                for (Plan.Cell c : cells) assertTrue(c.y() >= 0 && c.delay() >= 0);
                for (int i = 1; i < cells.size(); i++) assertTrue(cells.get(i).delay() >= cells.get(i - 1).delay(), "cells rise in order");
            }
        }
        // A lance races away from you, never through your feet.
        for (Plan.Cell c : Plan.of(Shape.LANCE, 3)) assertTrue(c.z() >= 1);
        // Thin ground: the cells that rise first.
        List<Plan.Cell> wall = Plan.of(Shape.WALL, 2);
        List<Plan.Cell> low = Plan.truncate(wall, 7);
        assertEquals(7, low.size());
        assertEquals(wall.subList(0, 7), low);
        assertTrue(low.stream().allMatch(c -> c.y() <= 1), "a short wall comes out lower, not narrower");
        assertEquals(wall, Plan.truncate(wall, 1000));
        // The ground for it is drawn nearest first.
        List<int[]> order = Plan.harvestOrder(4);
        for (int i = 1; i < order.size(); i++) {
            assertTrue(order.get(i)[0] * order.get(i)[0] + order.get(i)[1] * order.get(i)[1]
                    >= order.get(i - 1)[0] * order.get(i - 1)[0] + order.get(i - 1)[1] * order.get(i - 1)[1]);
        }
        assertTrue(order.size() >= Shape.WALL.cost(2), "a Rare circle's reach holds enough ground for its shapes");
        // Rarity gates the shapes.
        for (Shape s : Shape.values()) assertEquals(s.forbidden(), s.min == Rarity.MYTHIC);
        assertTrue(Shape.LANCE.min.atLeast(Rarity.FABLED) && Shape.SPEAR.min == Rarity.RARE);
    }

    private static TransmuteSpec spec(Rarity r) {
        return TransmuteSpec.of(transmute(3, r, List.of(), List.of()));
    }

    @Test
    void theBookLearnsFromGroundAndKills() {
        TransmuteSpec spec = spec(Rarity.FABLED);
        CircleBook b = spec.fresh();
        assertEquals(spec.slots(), b.circles().size());
        assertEquals(Shape.SPEAR.id(), b.ready().shape());
        assertEquals(spec.insight(), b.insight());
        for (Shape s : spec.start()) assertTrue(b.knows(s));

        CircleBook.Studied first = b.used(Ground.SAND);
        assertTrue(first.firstTime());
        assertEquals(TransmuteSpec.STUDY_INSIGHT, first.gained());
        CircleBook book = first.book();
        int insight = book.insight();
        for (int i = 1; i < TransmuteSpec.MASTERY; i++) {
            CircleBook.Studied st = book.used(Ground.SAND);
            book = st.book();
            assertEquals(i == TransmuteSpec.MASTERY - 1, st.masteredNow());
        }
        assertTrue(book.mastered(Ground.SAND));
        assertFalse(book.mastered(Ground.STONE));
        assertEquals(insight + TransmuteSpec.MASTER_INSIGHT, book.insight());
        assertEquals(TransmuteSpec.MAX_INSIGHT, book.withInsight(500).insight());

        // Learning costs insight; without it nothing changes.
        CircleBook poor = book.withInsight(0);
        assertSame(poor, poor.learn(Shape.LANCE, null));
        CircleBook rich = book.withInsight(20).learn(Shape.LANCE, null);
        assertTrue(rich.knows(Shape.LANCE));
        assertEquals(20 - Shape.LANCE.insight, rich.insight());
        assertTrue(rich.tolls().isEmpty());

        // It survives the trip through the relic's NBT.
        CircleBook drawn = rich.draw(1, new Circle(Shape.LANCE.id(), 3, true));
        assertEquals(drawn, CircleBook.fromJson(drawn.toJson()));
        assertNull(CircleBook.fromJson("not json"));
    }

    @Test
    void readyingTheNextCircleSkipsBlanksAndFitTrimsToTheRite() {
        CircleBook b = new CircleBook(List.of("spear", "wall", "lance"),
                List.of(new Circle("spear", 1, false), Circle.EMPTY, new Circle("wall", 3, false), new Circle("lance", 2, true)),
                0, 0, Map.of(), List.of());
        assertEquals(2, b.next().selected());
        assertEquals(3, b.next().next().selected());
        assertEquals(0, b.next().next().next().selected());
        // A Rare rite: fewer slots, size 2 at most, and nothing it doesn't know.
        TransmuteSpec rare = spec(Rarity.RARE);
        CircleBook fitted = b.fit(rare);
        assertEquals(rare.slots(), fitted.circles().size());
        for (Circle c : fitted.circles()) assertTrue(c.empty() || c.size() <= rare.maxSize());
        CircleBook stranger = new CircleBook(List.of("spear"), List.of(new Circle("dome", 1, false), Circle.EMPTY), 0, 0, Map.of(), List.of());
        assertTrue(stranger.fit(rare).circles().get(0).empty(), "a circle of a shape it never learned is wiped");
        assertEquals("spear:2:far", new Circle("spear", 2, true).encode());
        assertEquals(new Circle("wall", 3, false), Circle.decode("wall:3:near"));
        assertTrue(Circle.decode("nonsense:1:near").empty());
    }

    @Test
    void forbiddenCirclesTakeAPartOfYouEachAndRunOut() {
        long seed = 12345;
        assertEquals(Toll.values().length, new HashSet<>(Toll.order(seed)).size());
        TransmuteSpec mythic = spec(Rarity.MYTHIC);
        TransmuteSpec fabled = spec(Rarity.FABLED);
        assertTrue(mythic.allows(Shape.PETRIFY) && !fabled.allows(Shape.PETRIFY) && !fabled.allows(Shape.REBUILD));
        assertFalse(spec(Rarity.RARE).allows(Shape.DOME));

        CircleBook b = mythic.fresh().withInsight(60);
        Toll expect = b.nextToll(seed);
        assertEquals(Toll.order(seed).get(0), expect);
        TransmutePanel.Applied a = TransmutePanel.apply(b, mythic, seed, new PanelAction(TransmutePanel.PAGE, TransmutePanel.LEARN + "petrify", ""));
        assertEquals(expect, a.toll());
        assertTrue(a.book().knows(Shape.PETRIFY));
        assertEquals(List.of(expect.id()), a.book().tolls());
        TransmutePanel.Applied a2 = TransmutePanel.apply(a.book(), mythic, seed, new PanelAction(TransmutePanel.PAGE, TransmutePanel.LEARN + "rebuild", ""));
        assertEquals(Toll.order(seed).get(1), a2.toll());
        assertEquals(2, a2.book().tolls().size());
        // A Fabled relic can't learn them, whatever is sent.
        TransmutePanel.Applied refused = TransmutePanel.apply(fabled.fresh().withInsight(60), fabled, seed,
                new PanelAction(TransmutePanel.PAGE, TransmutePanel.LEARN + "petrify", ""));
        assertNull(refused.toll());
        assertFalse(refused.book().knows(Shape.PETRIFY));
        // With every part gone there's nothing left to give.
        CircleBook spent = new CircleBook(List.of("spear"), List.of(Circle.EMPTY), 0, 60, Map.of(), List.of("arm", "leg", "heart"));
        assertNull(spent.nextToll(seed));
    }

    /** Every action a page offers: each enabled active widget with each value it would accept. */
    private static List<PanelAction> offered(Page page) {
        List<PanelAction> out = new ArrayList<>();
        for (Widget w : page.body().flatten()) {
            if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled()) continue;
            if (w.kind().equals(Widgets.BUTTON)) out.add(new PanelAction(page.id(), w.id(), ""));
            else if (w.kind().equals(Widgets.CHOICE)) {
                for (Map<String, Object> o : w.options()) out.add(new PanelAction(page.id(), w.id(), String.valueOf(o.get("value"))));
            }
        }
        return out;
    }

    private static void keys(Object text, Set<String> out) {
        if (text instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            if (m.get("a") instanceof List<?> args) for (Object a : args) keys(a, out);
            for (Object v : m.values()) if (v instanceof Map<?, ?> || v instanceof List<?>) keys(v, out);
        } else if (text instanceof List<?> l) {
            for (Object o : l) keys(o, out);
        }
    }

    @Test
    void thePanelOffersOnlyWhatItDoesAndEveryWordHasText() throws Exception {
        String lang = lang();
        Set<String> keys = new HashSet<>();
        for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
            TransmuteSpec spec = spec(r);
            long seed = 99;
            CircleBook book = spec.fresh().withInsight(30).used(Ground.STONE).book();
            for (int round = 0; round < 3; round++) {
                Page page = TransmutePanel.page(book, spec, seed);
                Panel panel = new Panel("relic:1", Txt.lit("Test"), 0xA07A4A, List.of(page));
                keys(page.toMap(), keys);
                List<PanelAction> actions = offered(page);
                assertFalse(actions.isEmpty());
                CircleBook next = book;
                for (PanelAction a : actions) {
                    assertNull(a.check(panel), a.widget() + "=" + a.value());
                    TransmutePanel.Applied applied = TransmutePanel.apply(book, spec, seed, a);
                    CircleBook after = applied.book();
                    assertEquals(spec.slots(), after.circles().size());
                    for (Circle c : after.circles()) assertTrue(c.empty() || after.knows(c.kind()) && c.size() <= spec.maxSize());
                    assertTrue(after.insight() <= book.insight());
                    if (a.widget().startsWith(TransmutePanel.LEARN)) next = after;
                }
                book = next;
            }
            // Forged or stale clicks change nothing.
            Page page = TransmutePanel.page(book, spec, seed);
            Panel panel = new Panel("relic:1", Txt.lit("Test"), 0xA07A4A, List.of(page));
            assertNotNull(new PanelAction(TransmutePanel.PAGE, TransmutePanel.CIRCLE + "0" + TransmutePanel.SIZE, "9").check(panel));
            assertNotNull(new PanelAction(TransmutePanel.PAGE, TransmutePanel.CIRCLE + "9" + TransmutePanel.SHAPE, "spear").check(panel));
            assertSame(book, TransmutePanel.apply(book, spec, seed, new PanelAction(TransmutePanel.PAGE, "circle:x.size", "1")).book());
        }
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
        for (Shape s : Shape.values()) {
            assertTrue(lang.contains("\"panel.relicforge.circles.shape." + s.id() + "\""));
            assertTrue(lang.contains("\"panel.relicforge.circles.about." + s.id() + "\""));
        }
        for (Ground g : Ground.values()) assertTrue(lang.contains("\"panel.relicforge.ground." + g.id() + "\""));
        for (Toll t : Toll.values()) {
            assertTrue(lang.contains("\"panel.relicforge.circles.toll." + t.id() + "\""));
            assertTrue(lang.contains("\"panel.relicforge.circles.taken." + t.id() + "\""));
            assertTrue(lang.contains("\"message.relicforge.transmute.toll." + t.id() + "\""));
        }
    }

    @Test
    void blankingTheReadyCircleReadiesAnother() {
        TransmuteSpec spec = spec(Rarity.FABLED);
        CircleBook b = spec.fresh();
        assertEquals(0, b.selected());
        TransmutePanel.Applied a = TransmutePanel.apply(b, spec, 1, new PanelAction(TransmutePanel.PAGE, TransmutePanel.CIRCLE + "0" + TransmutePanel.SHAPE, ""));
        assertTrue(a.book().circles().get(0).empty());
        assertFalse(a.book().ready().empty());
        // A targeted or self circle never crawls out.
        CircleBook mythic = spec(Rarity.MYTHIC).fresh().withInsight(40).learn(Shape.PETRIFY, Toll.ARM)
                .draw(0, new Circle("spear", 1, true));
        CircleBook pet = TransmutePanel.apply(mythic, spec(Rarity.MYTHIC), 1,
                new PanelAction(TransmutePanel.PAGE, TransmutePanel.CIRCLE + "0" + TransmutePanel.SHAPE, "petrify")).book();
        assertFalse(pet.circles().get(0).far());
    }

    @Test
    void everyTransmutationLineHasText() throws Exception {
        String lang = lang();
        int lines = 0;
        for (long seed = 0; seed < 100; seed++) {
            for (Rarity r : List.of(Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                for (RelicGenome g : List.of(
                        relic(seed, r, TransmutationRite.DELIVERY, List.of("burst_damage"), List.of(TransmutationRite.EXCHANGE),
                                List.of(TransmutationRite.CIRCLELESS), List.of("earth")),
                        relic(seed, r, TransmutationRite.DELIVERY, List.of("deconstruct"), List.of(), List.of(), List.of("ice")),
                        relic(seed, r, "bolt", List.of("burst_damage"), List.of(), List.of(), List.of("earth")))) {
                    for (SignatureText.Line line : SignatureText.explain(g.signature(), 40)) {
                        assertTrue(lang.contains("\"" + line.key() + "\""), "missing lang key " + line.key());
                        lines++;
                    }
                }
            }
        }
        assertTrue(lines > 300);
        for (String k : List.of("relicforge.delivery.transmute", "explain.relicforge.delivery.transmute", "relicforge.motif.exchange",
                "relicforge.modifier.circleless", "relicforge.payload.deconstruct", "explain.relicforge.effect.deconstruct",
                "demo.relicforge.transmute", "demo.relicforge.transmute_mythic")) {
            assertTrue(lang.contains("\"" + k + "\""), k);
        }
    }
}
