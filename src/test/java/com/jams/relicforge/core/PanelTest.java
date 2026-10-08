package com.jams.relicforge.core;

import com.jams.relicforge.core.realm.RoomsPanel;
import com.jams.relicforge.core.summon.Grafting;
import com.jams.relicforge.core.summon.Ossuary;
import com.jams.relicforge.core.summon.OssuaryPanel;
import com.jams.relicforge.core.summon.Remains;
import com.jams.relicforge.core.summon.ThrallRecipe;
import com.jams.relicforge.core.summon.ThrallSpec;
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

/** Relic panels (rf83): the widget model, action checking, layout, and the ossuary and rooms pages. */
class PanelTest {
    /** A fixed-width stand-in for the client's font: 6 px a character, 10 px a line. */
    private static final PanelLayout.Sizer SIZER = (t, w) -> {
        int chars = Math.max(1, Txt.plain(t).length());
        return 10 * Math.max(1, (int) Math.ceil(chars * 6.0 / Math.max(6, w)));
    };

    private static Ossuary ossuary(int n, ThrallRecipe recipe) {
        List<Remains> rs = new ArrayList<>();
        for (int i = 0; i < n; i++) rs.add(new Remains("minecraft:zombie", "entity.minecraft.zombie", 20, 3, 0.6, 1.95, Remains.LAND, "", 100 + i));
        return new Ossuary(rs, recipe);
    }

    private static ThrallSpec spec(int grafts) {
        return new ThrallSpec(2, 0.5, 60, 0.3, 6, grafts, "", 0);
    }

    /** Two doorways into the newest room (one with a door inside), and the player looking at a world door. */
    private static RoomsPanel.Doorways doors(String look, String lookRoom, String lookWhy, int max) {
        return new RoomsPanel.Doorways(max, Map.of("3:1", List.of(
                new RoomsPanel.Door("0", "", "overworld", 5, 64, 5, 12, false, false),
                new RoomsPanel.Door("4", "Back gate", "the_nether", 1, 70, 1, -1, true, true))), look, lookRoom, lookWhy);
    }

    private static List<RoomsPanel.Room> rooms() {
        return List.of(
                new RoomsPanel.Room("3:0", "", 0, "overworld", 10, 64, -20, 3.5, 7, 5, 7, 0, 2, RoomsPanel.ACCESS_ANYONE, null),
                new RoomsPanel.Room("3:1", "Larder", 1, "overworld", 40, 70, 12, 41, 11, 7, 11, 1, 2, RoomsPanel.ACCESS_OWNER,
                        "panel.relicforge.rooms.unfold_where"));
    }

    private static Panel panelOf(Page page) {
        return new Panel("relic:42", Txt.lit("Test relic"), 0x66CCFF, List.of(page));
    }

    /** Every action a page offers: each enabled active widget with each value it would accept. */
    private static List<PanelAction> offered(Page page) {
        List<PanelAction> out = new ArrayList<>();
        for (Widget w : page.body().flatten()) {
            if (w.id().isEmpty() || !Widgets.ACTIVE.contains(w.kind()) || !w.enabled()) continue;
            switch (w.kind()) {
                case Widgets.BUTTON -> out.add(new PanelAction(page.id(), w.id(), ""));
                case Widgets.CHOICE, Widgets.STRIP -> {
                    for (Map<String, Object> o : w.options()) out.add(new PanelAction(page.id(), w.id(), String.valueOf(o.get("value"))));
                }
                case Widgets.TOGGLE -> {
                    out.add(new PanelAction(page.id(), w.id(), "true"));
                    out.add(new PanelAction(page.id(), w.id(), "false"));
                }
                case Widgets.INPUT -> out.add(new PanelAction(page.id(), w.id(), "Name"));
                case Widgets.SLIDER -> out.add(new PanelAction(page.id(), w.id(), Txt.number(w.num("min", 0))));
                default -> {}
            }
        }
        return out;
    }

    private static void collectKeys(Object o, Set<String> out) {
        if (o instanceof Map<?, ?> m) {
            if (m.get("k") instanceof String k) out.add(k);
            for (Object v : m.values()) collectKeys(v, out);
        } else if (o instanceof List<?> l) {
            for (Object v : l) collectKeys(v, out);
        }
    }

    @Test
    void panelSurvivesJson() {
        Page page = OssuaryPanel.page(ossuary(3, ThrallRecipe.NONE.withBase(1)), spec(2), "{\"x\":1}", List.of("no room"), Map.of());
        Panel p = new Panel("relic:-1234567890123", Txt.lit("Hollow Choir"), 0xA0FF40, List.of(page));
        Panel back = Panel.fromJson(p.toJson());
        assertEquals(p.toJson(), back.toJson());
        assertEquals("relic:-1234567890123", back.subject());
    }

    @Test
    void actionsAreCheckedAgainstThePanel() {
        Page page = Page.class.cast(new Page("p", Txt.lit("P"), Widgets.column(
                Widgets.button("go", Txt.lit("Go"), true),
                Widgets.button("off", Txt.lit("Off"), false),
                Widgets.choice("pick", null, List.of(Widgets.option("a", Txt.lit("A")), Widgets.option("b", Txt.lit("B"))), "a", true),
                Widgets.slider("amount", Txt.lit("Amount"), 0, 10, 2, 4, true),
                Widgets.input("name", Txt.lit("Name"), "", 8, true),
                Widgets.text(Txt.lit("words")))));
        Panel panel = panelOf(page);
        assertNull(new PanelAction("p", "go", "").check(panel));
        assertNotNull(new PanelAction("q", "go", "").check(panel), "unknown page");
        assertNotNull(new PanelAction("p", "nope", "").check(panel), "unknown widget");
        assertNotNull(new PanelAction("p", "off", "").check(panel), "disabled");
        assertNull(new PanelAction("p", "pick", "b").check(panel));
        assertNotNull(new PanelAction("p", "pick", "c").check(panel), "not an option");
        assertNull(new PanelAction("p", "amount", "6").check(panel));
        assertNotNull(new PanelAction("p", "amount", "5").check(panel), "off the step");
        assertNotNull(new PanelAction("p", "amount", "12").check(panel), "out of range");
        assertNotNull(new PanelAction("p", "amount", "NaN").check(panel), "not a number");
        assertNull(new PanelAction("p", "name", "Den").check(panel));
        assertNotNull(new PanelAction("p", "name", "much too long").check(panel), "past max");
        assertNotNull(new PanelAction("p", "name", "a\nb").check(panel), "control characters");
    }

    @Test
    void layoutStaysInsideAndNeverOverlaps() {
        Map<String, String> view = new HashMap<>();
        List<Page> pages = List.of(
                OssuaryPanel.page(ossuary(6, ThrallRecipe.NONE), spec(3), "{}", List.of("a refused graft, explained at length"), view),
                OssuaryPanel.page(ossuary(1, ThrallRecipe.NONE), spec(0), null, List.of(), view),
                RoomsPanel.page(rooms(), 3, 12, 30, view),
                RoomsPanel.page(rooms(), 3, 0, 30, doors(RoomsPanel.LOOK_WORLD, "", null, 4), view),
                RoomsPanel.page(List.of(), 1, 0, 30, view));
        for (Page page : pages) {
            for (int width : new int[] {200, 352}) {
                List<PanelLayout.Placed> placed = PanelLayout.layout(page.body(), 10, 20, width, SIZER);
                PanelLayout.Placed root = placed.get(0);
                for (PanelLayout.Placed p : placed) {
                    assertTrue(p.x() >= root.x() && p.x() + p.w() <= root.x() + root.w(), page.id() + ": " + p.widget().kind() + " spills sideways");
                    assertTrue(p.y() >= root.y() && p.y() + p.h() <= root.y() + root.h(), page.id() + ": " + p.widget().kind() + " spills down");
                }
                // Siblings of every column stack without touching; of every row, sit side by side.
                for (PanelLayout.Placed parent : placed) {
                    List<PanelLayout.Placed> kids = new ArrayList<>();
                    for (Widget c : parent.widget().children()) {
                        for (PanelLayout.Placed q : placed) if (q.widget() == c) kids.add(q);
                    }
                    for (int i = 1; i < kids.size(); i++) {
                        if (parent.widget().kind().equals(Widgets.COLUMN)) assertTrue(kids.get(i).y() >= kids.get(i - 1).y() + kids.get(i - 1).h());
                        else assertTrue(kids.get(i).x() >= kids.get(i - 1).x() + kids.get(i - 1).w());
                    }
                }
            }
        }
    }

    @Test
    void everyOssuaryActionDoesWhatItOffersAndStaysWithinLimits() {
        for (int grafts = 0; grafts <= 3; grafts++) {
            ThrallSpec spec = spec(grafts);
            Ossuary o = ossuary(4, ThrallRecipe.NONE.withBase(2).withGraft(Grafting.HEAD, 0));
            if (grafts == 0) o = o.withRecipe(ThrallRecipe.NONE);
            Map<String, String> view = new HashMap<>();
            // Walk a few rounds of every offered action, applying each, as a player clicking around would.
            for (int round = 0; round < 3; round++) {
                Page page = OssuaryPanel.page(o, spec, null, List.of(), view);
                Panel panel = panelOf(page);
                for (PanelAction a : offered(page)) {
                    assertNull(a.check(panel), "offered but refused: " + a);
                    if (a.viewOnly(panel)) {
                        view.put(a.widget(), a.value());
                        continue;
                    }
                    Ossuary next = OssuaryPanel.apply(o, spec, a, view);
                    ThrallRecipe r = next.recipe();
                    assertTrue(r.grafts().size() <= grafts, "over the graft limit after " + a);
                    int base = r.baseIn(4);
                    for (ThrallRecipe.Graft g : r.grafts()) {
                        assertTrue(g.donor() >= 0 && g.donor() < 4);
                        if (!g.slot().equals(Grafting.GROWTH)) assertNotEquals(base, g.donor(), "a part from the body itself after " + a);
                    }
                    if (a.widget().equals(OssuaryPanel.BODY)) assertEquals(Integer.parseInt(a.value()), base);
                    if (a.widget().equals(OssuaryPanel.RESET)) assertTrue(r.none());
                    assertEquals(o.remains(), next.remains(), "the remains never change");
                    o = next;
                }
            }
        }
    }

    @Test
    void forgedOssuaryActionsChangeNothing() {
        ThrallSpec spec = spec(1);
        Ossuary o = ossuary(3, ThrallRecipe.NONE.withBase(0).withGraft(Grafting.HEAD, 1));
        Page page = OssuaryPanel.page(o, spec, null, List.of(), Map.of());
        Panel panel = panelOf(page);
        // Over the limit: with the one graft used, the other slots are shut.
        PanelAction second = new PanelAction(OssuaryPanel.PAGE, OssuaryPanel.SLOT + Grafting.ARM_L, "2");
        assertNotNull(second.check(panel));
        assertNotNull(new PanelAction(OssuaryPanel.PAGE, OssuaryPanel.BODY, "9").check(panel));
        assertNotNull(new PanelAction(OssuaryPanel.PAGE, OssuaryPanel.SLOT + Grafting.HEAD, "0").check(panel), "the body's own remains");
        assertNotNull(new PanelAction(OssuaryPanel.PAGE, OssuaryPanel.GROWTH_ADD, "").check(panel));
        // Even if one slipped past the check, apply keeps to the rules.
        assertEquals(1, OssuaryPanel.apply(o, spec, second, Map.of()).recipe().grafts().size());
        assertEquals(o, OssuaryPanel.apply(o, spec, new PanelAction(OssuaryPanel.PAGE, OssuaryPanel.SLOT + "tail", "1"), Map.of()));
    }

    @Test
    void roomsPageOffersOnlyWhatTheRoomAllows() {
        Map<String, String> view = new HashMap<>();
        Page page = RoomsPanel.page(rooms(), 3, 0, 30, view);
        Panel panel = panelOf(page);
        // The newest room is open by default; it can't be unfolded from here.
        assertNotNull(new PanelAction(RoomsPanel.PAGE, RoomsPanel.UNFOLD, "").check(panel));
        PanelAction pickFirst = new PanelAction(RoomsPanel.PAGE, RoomsPanel.ROOM, "3:0");
        assertNull(pickFirst.check(panel));
        assertTrue(pickFirst.viewOnly(panel));
        view.put(RoomsPanel.ROOM, "3:0");
        panel = panelOf(RoomsPanel.page(rooms(), 3, 0, 30, view));
        PanelAction unfold = new PanelAction(RoomsPanel.PAGE, RoomsPanel.UNFOLD, "");
        assertNull(unfold.check(panel));
        assertEquals(new RoomsPanel.Change("3:0", RoomsPanel.UNFOLD, ""), RoomsPanel.apply(rooms(), unfold, view));
        // Resting: unfolding waits.
        assertNotNull(unfold.check(panelOf(RoomsPanel.page(rooms(), 3, 5, 30, view))));
        // Names are tidied; access must be a known mode.
        assertEquals(new RoomsPanel.Change("3:0", RoomsPanel.NAME, "The Den"),
                RoomsPanel.apply(rooms(), new PanelAction(RoomsPanel.PAGE, RoomsPanel.NAME, "  The   Den "), view));
        assertNull(RoomsPanel.apply(rooms(), new PanelAction(RoomsPanel.PAGE, RoomsPanel.NAME, " "), view), "same (empty) name");
        assertNotNull(new PanelAction(RoomsPanel.PAGE, RoomsPanel.ACCESS, "everyone").check(panel));
        assertEquals(new RoomsPanel.Change("3:0", RoomsPanel.ACCESS, RoomsPanel.ACCESS_ALLIES),
                RoomsPanel.apply(rooms(), new PanelAction(RoomsPanel.PAGE, RoomsPanel.ACCESS, RoomsPanel.ACCESS_ALLIES), view));
        assertEquals(RoomsPanel.ACCESS_ANYONE, RoomsPanel.access(""), "rooms from before rf83 stay open");
        assertEquals(RoomsPanel.MAX_NAME, RoomsPanel.tidyName("x".repeat(60)).length());
        // Every offered action passes its own check.
        for (PanelAction a : offered(panel.pages().get(0))) assertNull(a.check(panel), a.toString());
    }

    @Test
    void everyPanelTextIsTranslated() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Set<String> keys = new TreeSet<>();
        Map<String, String> view = new HashMap<>();
        List<Page> pages = List.of(
                OssuaryPanel.page(ossuary(3, ThrallRecipe.NONE), spec(2), "{}", List.of(), view),
                OssuaryPanel.page(ossuary(2, ThrallRecipe.NONE), spec(0), null, List.of(), view),
                RoomsPanel.page(rooms(), 3, 5, 30, view),
                RoomsPanel.page(rooms(), 3, 0, 30, Map.of(RoomsPanel.ROOM, "3:0")),
                RoomsPanel.page(List.of(), 1, 0, 30, view),
                RoomsPanel.page(rooms(), 3, 0, 30, doors(RoomsPanel.LOOK_WORLD, "", null, 2), view),
                RoomsPanel.page(rooms(), 3, 0, 30, doors(RoomsPanel.LOOK_INNER, "3:1", null, 4), view),
                RoomsPanel.page(rooms(), 3, 0, 30, doors(RoomsPanel.LOOK_INNER, "3:0", null, 4), view),
                RoomsPanel.page(rooms(), 3, 0, 30, doors(RoomsPanel.LOOK_NONE, "", null, 4), Map.of(RoomsPanel.ROOM, "3:0")),
                RoomsPanel.page(rooms(), 3, 0, 30, doors(RoomsPanel.LOOK_WORLD, "", "panel.relicforge.rooms.anchor_taken", 4), view));
        for (Page p : pages) {
            collectKeys(p.toMap(), keys);
        }
        for (String k : List.of("anchor_not_yours", "anchor_not_here", "pitch_not_here", "pitch_ground", "enter_inside")) {
            keys.add("panel.relicforge.rooms." + k);
        }
        for (String k : List.of("company", "pitched", "evicted", "anchored", "anchored_inner", "door_gone")) keys.add("message.relicforge.fold." + k);
        keys.add("rite.relicforge.pocket_realm.doorways");
        keys.removeIf(k -> k.startsWith("entity.minecraft."));
        keys.add("panel.relicforge.confirm");
        keys.add("panel.relicforge.input.hint");
        keys.add("key.relicforge.panel");
        for (String k : keys) assertTrue(lang.contains("\"" + k + "\""), "missing lang key " + k);
    }

    @Test
    void roomsPageStepsInPitchesAndAnchorsDoors() {
        Map<String, String> view = new HashMap<>();
        List<RoomsPanel.Room> rooms = new ArrayList<>(rooms());
        // The newest room: could step in, pitch here, has a guest inside.
        RoomsPanel.Room r = rooms.get(1);
        rooms.set(1, new RoomsPanel.Room(r.key(), r.name(), r.slot(), r.dimension(), r.x(), r.y(), r.z(), r.distance(), r.width(),
                r.height(), r.depth(), 2, r.guests(), r.access(), r.unfoldWhy(), null, null, 1));
        RoomsPanel.Doorways doors = doors(RoomsPanel.LOOK_WORLD, "", null, 4);
        Panel panel = panelOf(RoomsPanel.page(rooms, 3, 0, 30, doors, view));
        for (PanelAction a : offered(panel.pages().get(0))) assertNull(a.check(panel), a.toString());
        assertEquals(new RoomsPanel.Change("3:1", RoomsPanel.ENTER, ""),
                RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.ENTER, ""), view));
        assertEquals(new RoomsPanel.Change("3:1", RoomsPanel.EVICT, ""),
                RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.EVICT, ""), view));
        // A world door anchors a new doorway; the newest doorway is open by default.
        assertEquals(new RoomsPanel.Change("3:1", RoomsPanel.ANCHOR, ""),
                RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, ""), view));
        assertEquals(new RoomsPanel.Change("3:1", RoomsPanel.DOOR_REMOVE, "4"),
                RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.DOOR_REMOVE, ""), view));
        view.put(RoomsPanel.DOOR, "0");
        assertEquals(new RoomsPanel.Change("3:1", RoomsPanel.DOOR_NAME, "0|Pantry"),
                RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.DOOR_NAME, " Pantry "), view));
        // Full: no more world doors.
        RoomsPanel.Doorways full = doors(RoomsPanel.LOOK_WORLD, "", null, 2);
        assertNotNull(new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, "").check(panelOf(RoomsPanel.page(rooms, 3, 0, 30, full, view))));
        assertNull(RoomsPanel.apply(rooms, full, new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, ""), view));
        // A door inside the room becomes the way out of the doorway picked.
        RoomsPanel.Doorways inner = doors(RoomsPanel.LOOK_INNER, "3:1", null, 2);
        assertNull(new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, "").check(panelOf(RoomsPanel.page(rooms, 3, 0, 30, inner, view))));
        assertEquals(new RoomsPanel.Change("3:1", RoomsPanel.ANCHOR, "0"),
                RoomsPanel.apply(rooms, inner, new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, ""), view));
        // ... but not from another room, nor in a room with no doorway yet.
        assertNull(RoomsPanel.apply(rooms, doors(RoomsPanel.LOOK_INNER, "3:0", null, 4), new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, ""), view));
        Map<String, String> first = Map.of(RoomsPanel.ROOM, "3:0");
        assertNull(RoomsPanel.apply(rooms, doors(RoomsPanel.LOOK_INNER, "3:0", null, 4), new PanelAction(RoomsPanel.PAGE, RoomsPanel.ANCHOR, ""), first));
        // A room made with rf83's constructor steps in as it unfolds (from its threshold), and has nobody to send out.
        assertEquals(new RoomsPanel.Change("3:0", RoomsPanel.ENTER, ""),
                RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.ENTER, ""), first));
        assertNull(RoomsPanel.apply(rooms(), doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.ENTER, ""), view), "too far from its threshold");
        assertNull(RoomsPanel.apply(rooms, doors, new PanelAction(RoomsPanel.PAGE, RoomsPanel.EVICT, ""), first));
        // Below Fabled there's no doorway section at all.
        assertFalse(RoomsPanel.page(rooms, 3, 0, 30, view).toMap().toString().contains(RoomsPanel.ANCHOR));
        assertTrue(RoomsPanel.page(rooms, 3, 0, 30, doors, view).toMap().toString().contains(RoomsPanel.ANCHOR));
    }

    @Test
    void doorstepsAndDoorwayLimits() {
        // A door facing south (0): standing south of it (+z) is its south side; north of it, its north side.
        assertEquals(0, com.jams.relicforge.core.realm.Doorstep.side(0, 0.1, 0.8));
        assertEquals(2, com.jams.relicforge.core.realm.Doorstep.side(0, 0.1, -0.8));
        assertEquals(3, com.jams.relicforge.core.realm.Doorstep.side(1, 0.9, 0));
        assertArrayEquals(new int[] {-1, 0}, com.jams.relicforge.core.realm.Doorstep.step(1));
        com.jams.relicforge.core.rite.Rite old = com.jams.relicforge.core.rite.Rite.of("pocket_realm", "cast", "width", 7);
        assertEquals(0, com.jams.relicforge.core.realm.Doorstep.limit(old, com.jams.relicforge.core.relic.Rarity.RARE));
        assertEquals(2, com.jams.relicforge.core.realm.Doorstep.limit(old, com.jams.relicforge.core.relic.Rarity.FABLED));
        assertEquals(4, com.jams.relicforge.core.realm.Doorstep.limit(old, com.jams.relicforge.core.relic.Rarity.MYTHIC));
        com.jams.relicforge.core.rite.Rite set = com.jams.relicforge.core.rite.Rite.of("pocket_realm", "cast", "doorways", 5);
        assertEquals(5, com.jams.relicforge.core.realm.Doorstep.limit(set, com.jams.relicforge.core.relic.Rarity.RARE));
    }
}
