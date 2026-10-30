package com.jams.relicforge.core;

import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginContent;
import com.jams.relicforge.core.leaf.margin.MarginNode;
import com.jams.relicforge.core.leaf.margin.MarginView;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** New Leaf's Margin on screen: every word it draws exists, and the quill writes, pencils, erases and presses. */
class MarginViewTest {
    private static final MarginWeb WEB = MarginWeb.standard();
    private static final int W = 480, H = 270;

    private static Set<String> lang() throws Exception {
        Set<String> keys = new HashSet<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:").matcher(Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json")));
        while (m.find()) keys.add(m.group(1));
        return keys;
    }

    private static MarginView view(MarginBook b, int level, int pages, boolean board) {
        return new MarginView(new MarginView.Data(b, level, pages, new int[] {0xFFB0303A, 0xFF2A6AB0, 0xFF8A8F96, 0xFFD08A3A, 0xFF4A4A4A},
                board, true, 0));
    }

    /** A canvas that also looks words up, so stat names asked for by {@code words} are checked too. */
    private static final class Words implements com.jams.relicforge.core.guide.Canvas {
        final List<String> keys = new java.util.ArrayList<>();
        final List<String> asked = new java.util.ArrayList<>();

        public void fill(int x0, int y0, int x1, int y1, int argb) {}

        public int text(String key, int x, int y, int argb, Object... args) {
            keys.add(key);
            return key.length() * 6;
        }

        public int width(String key, Object... args) {
            return key.length() * 6;
        }

        public void scaled(String key, float x, float y, float scale, int argb, Object... args) {
            keys.add(key);
        }

        public int paragraph(String key, int x, int y, int w, int argb) {
            keys.add(key);
            return 10;
        }

        public void icon(com.jams.relicforge.core.guide.Icon icon, int x, int y, float scale) {}

        public void tip(int x, int y, int w, int h, String key, Object... args) {}

        @Override
        public String words(String key) {
            asked.add(key);
            return key;
        }
    }

    @Test
    void everyWordTheMarginDrawsIsWritten() throws Exception {
        Set<String> lang = lang();
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        Margins.open(b, 4, 5);
        for (String k : Margins.road(WEB, b, "h.might.0")) Margins.write(WEB, b, k, 5);
        Margins.write(WEB, b, Margins.road(WEB, b, "g.iron_palm").get(0), 5, false);
        MarginView v = view(b, 3, 5, false);
        Words c = new Words();
        for (MarginNode n : WEB.nodes()) {
            v.lookAt(n.key(), 1.0);
            v.focus(n.key());
            v.draw(c, 0, 0, W, H, -1, -1, 0);
        }
        v.searchFor("iron");
        v.draw(c, 0, 0, W, H, -1, -1, 0);
        Set<String> missing = new java.util.TreeSet<>();
        for (String k : c.keys) if (!k.startsWith("=") && !lang.contains(k)) missing.add(k);
        for (String k : c.asked) if (!lang.contains(k)) missing.add(k);
        for (String[] sector : MarginContent.RUBRICS) for (String r : sector) for (String suf : new String[] {"", ".desc", ".cost"})
            if (!lang.contains("margin.relicforge.rubric." + r + suf)) missing.add("margin.relicforge.rubric." + r + suf);
        for (String[] sector : MarginContent.SEALS) for (String r : sector) for (String suf : new String[] {"", ".desc", ".cost"})
            if (!lang.contains("margin.relicforge.seal." + r + suf)) missing.add("margin.relicforge.seal." + r + suf);
        for (MarginContent.Cond cond : MarginContent.Cond.values())
            if (cond != MarginContent.Cond.ALWAYS && !lang.contains("margin.relicforge.when." + cond.name().toLowerCase())) missing.add(cond.name());
        for (MarginContent.Proc pr : MarginContent.Proc.values())
            if (pr != MarginContent.Proc.NONE && !lang.contains("margin.relicforge.proc." + pr.name().toLowerCase())) missing.add(pr.name());
        assertTrue(missing.isEmpty(), "missing lang: " + missing);
    }

    /** A Quire stitched in a Binding: its places drawn and named, and Quires carried offered at a board. */
    @Test
    void aQuiresPlacesAreDrawnAndNamed() throws Exception {
        Set<String> lang = lang();
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        for (String k : Margins.road(WEB, b, "b.might")) Margins.write(WEB, b, k, 5);
        var q = new com.jams.relicforge.core.leaf.margin.Quire(com.jams.relicforge.core.relic.Rarity.FABLED, 3, "kin",
                List.of("one_crew", "hearth_tales", "call_and_answer"));
        Margins.stitch(WEB, b, "b.might", q);
        for (String k : Margins.road(WEB, b, "q.might.n0")) Margins.write(WEB, b, k, 5);
        MarginView v = new MarginView(new MarginView.Data(b, 30, 5, new int[] {0xFFB0303A}, true, true, 0, null, null,
                List.of(MarginView.Data.stoneEntry(4, q.encode()))));
        Words c = new Words();
        for (MarginNode n : WEB.nodes()) {
            if (MarginWeb.graftNeed(n.key()) == 0 && !n.key().equals("b.might")) continue;
            v.lookAt(n.key(), 1.0);
            v.focus(n.key());
            v.draw(c, 0, 0, W, H, -1, -1, 0);
        }
        assertTrue(c.keys.contains("quire.relicforge.notable.one_crew"), "the notable is named on the page");
        assertTrue(c.keys.contains("margin.relicforge.binding.take_out"));
        Set<String> missing = new java.util.TreeSet<>();
        for (String k : c.keys) if (!k.startsWith("=") && !lang.contains(k)) missing.add(k);
        for (String k : c.asked) if (!lang.contains(k)) missing.add(k);
        assertTrue(missing.isEmpty(), "missing lang: " + missing);
    }

    /** Jams: the Margin speaks the mod's words, not Path of Exile's (no hexes, leech, max health or Vaal anything). */
    @Test
    void theMarginUsesOnlyTheModsOwnWords() throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Matcher m = Pattern.compile("\"((?:margin|ascend)\\.relicforge\\.[^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        String[] foreign = {"hex", "vaal", "leech", "electrif", "max health", "cast level", "curse", "aura", "ascendancy", "keystone", "notable", "passive"};
        int seen = 0;
        while (m.find()) {
            seen++;
            String text = m.group(2).toLowerCase();
            for (String f : foreign) assertFalse(text.contains(f), m.group(1) + ": " + m.group(2));
        }
        assertTrue(seen > 300);
    }

    /** The Illumination (the Ascendancies, step 5): every word it draws is written, and a click gilds with a Mark. */
    @Test
    void theIlluminationDrawsAndGilds() throws Exception {
        Set<String> lang = lang();
        var tree = com.jams.relicforge.core.leaf.ascend.AscendTrees.tree(com.jams.relicforge.core.leaf.Path.BLOODCASTER);
        var a = new com.jams.relicforge.core.leaf.ascend.AscendBook();
        a.restore(List.of(), java.util.Map.of("blood_casts", 120), Set.of("blood_low_cast"), Set.of());
        MarginView v = new MarginView(new MarginView.Data(new MarginBook(), 30, 2, new int[] {0xFFB0303A, 0xFFB0303A}, true, true, 0, a, "bloodcaster"));
        v.draw(new TestCanvas(), 0, 0, W, H, -1, -1, 0);
        // The tab.
        assertNull(v.press(6 + (MarginView.PANEL_W - 12) * 0.75, 22, 0));
        assertTrue(v.ascending());
        Words c = new Words();
        v.draw(c, 0, 0, W, H, -1, -1, 0);
        // A branch's first place can't be gilded before a root.
        double[] open = find(v, tree, "open_wound");
        assertNull(v.press(open[0], open[1], 0));
        assertFalse(a.has("open_wound"));
        double[] root = find(v, tree, "vein_tap");
        MarginView.Action take = v.press(root[0], root[1], 0);
        assertEquals(MarginView.Action.Kind.TAKE, take.kind());
        assertEquals(List.of("vein_tap"), take.keys());
        assertEquals(MarginView.Action.Kind.TAKE, v.press(open[0], open[1], 0).kind());
        // Two Marks spent: the third is refused.
        double[] spear = find(v, tree, "clotted_spear");
        assertNull(v.press(spear[0], spear[1], 0));
        v.draw(c, 0, 0, W, H, open[0], open[1], 0);
        Set<String> missing = new java.util.TreeSet<>();
        for (String k : c.keys) if (!k.startsWith("=") && !lang.contains(k)) missing.add(k);
        for (String k : c.asked) if (!lang.contains(k)) missing.add(k);
        assertTrue(missing.isEmpty(), "missing lang: " + missing);
    }

    /** Where a node of the Illumination sits on screen (searched for by hovering, as a player would). */
    private static double[] find(MarginView v, com.jams.relicforge.core.leaf.ascend.AscendTree tree, String id) {
        for (int x = MarginView.PANEL_W; x < W; x += 2) for (int y = 0; y < H; y += 2) {
            Words c = new Words();
            v.draw(c, 0, 0, W, H, x, y, 0);
            if (c.keys.contains("ascend.relicforge.node." + id + ".desc")) return new double[] {x, y};
        }
        fail("no " + id);
        return null;
    }

    @Test
    void theQuillWritesRoadsAndDrawsOn() {
        MarginBook b = new MarginBook();
        MarginView v = view(b, 30, 2, true);
        v.lookAt("incipit.might", 1.0);
        v.draw(new TestCanvas(), 0, 0, W, H, -1, -1, 0);
        // Opening the Incipit.
        double[] at = v.screenOf("incipit.might");
        MarginView.Action open = v.press(at[0], at[1], 0);
        assertEquals(MarginView.Action.Kind.OPEN, open.kind());
        assertEquals(0, open.value());
        v.release(at[0], at[1], 0);
        // Clicking a Gloss writes the road to it, in order.
        v.lookAt("g.iron_palm", 1.0);
        v.draw(new TestCanvas(), 0, 0, W, H, -1, -1, 0);
        double[] g = v.screenOf("g.iron_palm");
        MarginView.Action w = v.press(g[0], g[1], 0);
        assertEquals(MarginView.Action.Kind.WRITE, w.kind());
        assertEquals("g.iron_palm", w.keys().get(w.keys().size() - 1));
        assertEquals(w.keys(), b.plan());
        v.release(g[0], g[1], 0);
        // Drawn on from it into a joined place.
        String next = null;
        for (int a : WEB.adjacent(WEB.node("g.iron_palm").index()))
            if (!b.planned(WEB.node(a).key()) && WEB.node(a).kind() == MarginNode.Kind.STROKE) next = WEB.node(a).key();
        assertNotNull(next);
        v.press(g[0], g[1], 0);
        double[] n = v.screenOf(next);
        v.drag((g[0] + n[0]) / 2, (g[1] + n[1]) / 2);
        v.drag(n[0], n[1]);
        MarginView.Action drawn = v.release(n[0], n[1], 0);
        assertEquals(List.of(next), drawn.keys());
        assertTrue(b.pencil().isEmpty(), "at a board the quill writes in ink");
        assertEquals(2, b.inkedOn(next));
        assertFalse(v.cues().isEmpty());
    }

    @Test
    void awayFromABoardItIsPencilAndRubsOutFree() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 1);
        MarginView v = new MarginView(new MarginView.Data(b, 30, 1, new int[] {0xFFB0303A}, false, false, 0));
        v.lookAt("s.might.spine.2", 1.0);
        v.draw(new TestCanvas(), 0, 0, W, H, -1, -1, 0);
        double[] at = v.screenOf("s.might.spine.2");
        v.press(at[0], at[1], 0);
        v.release(at[0], at[1], 0);
        assertTrue(b.pencilled("s.might.spine.2"));
        assertEquals(0, Margins.inked(b, 30, 1), "pencil doesn't light");
        MarginView.Action e = v.press(at[0], at[1], 1);
        assertEquals(MarginView.Action.Kind.ERASE, e.kind());
        assertFalse(b.planned("s.might.spine.2"));
        // Ink, though, can't be erased here with no Erasure left.
        Margins.write(WEB, b, "s.might.spine.2", 1, true);
        assertNull(v.press(at[0], at[1], 1));
        assertTrue(b.planned("s.might.spine.2"));
        // The next board inks the pencil in.
        Margins.write(WEB, b, Margins.road(WEB, b, "g.iron_palm").get(0), 1, false);
        Margins.inkIn(b, 1);
        assertTrue(b.pencil().isEmpty());
        assertEquals(2, Margins.inked(b, 30, 1));
    }

    @Test
    void aSealIsPressedByHoldingIt() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 5);
        MarginView v = view(b, 60, 5, true);
        v.lookAt("x.spellblade_pommel", 1.0);
        v.draw(new TestCanvas(), 0, 0, W, H, -1, -1, 0);
        double[] at = v.screenOf("x.spellblade_pommel");
        assertNull(v.press(at[0], at[1], 0));
        for (int i = 0; i < 59; i++) v.tick();
        assertNull(v.poll());
        v.tick();
        MarginView.Action a = v.poll();
        assertNotNull(a);
        assertTrue(b.planned("x.spellblade_pommel"));
        assertEquals(a.keys(), b.plan());
        // Let go early and nothing is pressed.
        MarginBook b2 = new MarginBook();
        Margins.open(b2, 0, 5);
        MarginView v2 = view(b2, 60, 5, true);
        v2.lookAt("x.spellblade_pommel", 1.0);
        v2.draw(new TestCanvas(), 0, 0, W, H, -1, -1, 0);
        v2.press(at[0], at[1], 0);
        for (int i = 0; i < 30; i++) v2.tick();
        v2.release(at[0], at[1], 0);
        for (int i = 0; i < 40; i++) v2.tick();
        assertNull(v2.poll());
        assertTrue(b2.plan().isEmpty());
    }

    @Test
    void aSavedBookKeepsPencilAndPages() {
        MarginBook b = new MarginBook();
        Margins.open(b, 0, 2);
        Margins.write(WEB, b, "s.might.spine.2", 1, true);
        Margins.write(WEB, b, "s.might.c0.road.0", 2, false);
        MarginBook back = new MarginBook();
        back.copyFrom(b);
        assertEquals(1, back.inkedOn("s.might.spine.2"));
        assertTrue(back.pencilled("s.might.c0.road.0"));
        // Erasing forgets both.
        Margins.erase(WEB, back, "s.might.c0.road.0");
        assertTrue(back.pencil().isEmpty());
    }
}
