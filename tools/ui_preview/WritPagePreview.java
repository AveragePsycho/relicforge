import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.RuneBook;
import com.jams.relicforge.core.rune.RuneData;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Glyph;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Quill;
import com.jams.relicforge.core.rune.works.WritBook;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritLattice;
import com.jams.relicforge.core.rune.works.WritPage;
import com.jams.relicforge.core.rune.works.WritPanel;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelLayout;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renders the writ language's Writ page offline (design automation/writ-language): a real WritPage built from the
 * shipped glyphs and a real quill run, laid out by PanelLayout and drawn the way PanelScreen draws it.
 * args: outDir stoneTexture.png [scale]. Writes page_step*.png for each beat of the doc's sorter, ore and stone.
 */
public class WritPagePreview {
    static final int W = 372, PAD = 10, HEADER = 24, TAB_H = 16;
    static final int ACCENT = 0xB08A5A, INK = 0xFFE8DCC4, MUTED = 0xFF8A8070, BRASS = 0xFFB08A5A, BRASS_DARK = 0xFF6B5236, EDGE = 0xFF120C08;
    static final Map<String, String> LANG = new HashMap<>();
    static BufferedImage stone;
    static Graphics2D g;
    static int S;
    static Font font;

    /** The hand: so many of an item, of a kind. */
    static final class Hand {
        String item, kind;
        int n;

        Hand(String item, String kind, int n) {
            this.item = item;
            this.kind = kind;
            this.n = n;
        }
    }

    /** A Crusher in miniature, as QuillTest's. */
    static final class Mill implements Quill.Machine<Hand> {
        final Deque<Hand> waiting = new ArrayDeque<>();

        public int waiting() {
            return waiting.size();
        }

        public Hand take(int port) {
            return waiting.poll();
        }

        public String deed(Hand h, int which, Quill.Bend bend) {
            if (which == 0 && h.kind.equals("ore")) {
                h.item = "Iron Grit";
                h.kind = "grit";
                h.n *= 2;
                return null;
            }
            if (which == 1 && h.kind.equals("stone")) {
                h.item = "Sand";
                h.kind = "sand";
                return null;
            }
            return "cant_work";
        }

        public boolean give(Hand h, int port) {
            return true;
        }

        public boolean is(Hand h, String kind) {
            return h.kind.equals(kind);
        }

        public Hand split(Hand h) {
            return null;
        }

        public void putBack(Hand h) {
            waiting.addFirst(h);
        }

        public String name(Hand h) {
            return h.item + " x" + h.n;
        }
    }

    public static void main(String[] a) throws Exception {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        var m = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        while (m.find()) LANG.put(m.group(1), m.group(2).replace("\\\"", "\""));
        File out = new File(a[0]);
        out.mkdirs();
        stone = ImageIO.read(new File(a[1]));
        S = a.length > 2 ? Integer.parseInt(a[2]) : 3;
        List<PoolLoader.RawFile> data = new ArrayList<>();
        for (String dir : List.of("rune", "writ", "writ_mark", "glyph")) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        RuneBook runes = RuneData.load(data).book();
        WritBook book = WritBook.load(data).book();
        // The doc's Tempered sorter, the keystone block at the seal: ore turns right at the Is to Deed I, stone runs on to Deed II.
        String[] rows = {
                ". . . . II . . . .",
                ". . . . G  . . . .",
                ". . . . 2  . . . .",
                ". . . . o  1 G I E",
                ". . . . ?  . . . .",
                ". . . . T  . . . .",
                ". . . . S  . . . .",
                ". . . . .  . . . ."};
        Map<String, String> words = Map.ofEntries(Map.entry("S", "crush"), Map.entry("T", "intake"), Map.entry("G", "outflow"), Map.entry("1", "struck"),
                Map.entry("2", "pressure"), Map.entry("?", "is"), Map.entry("o", "ore"), Map.entry("I", "num_1"), Map.entry("II", "num_2"),
                Map.entry("E", "end"));
        // Seal at column 4, row 6: block (2, 3) is the keystone, so everything shifts by (-4, -6).
        Map<Long, Stroke> cut = new LinkedHashMap<>();
        Set<WritLattice.Spot> wall = new LinkedHashSet<>();
        for (int r = 0; r < rows.length; r++) {
            String[] t = rows[r].trim().split("\\s+");
            for (int c = 0; c < t.length; c++) {
                int cc = c - 4, rr = r - 6;
                wall.add(new WritLattice.Spot(Math.floorDiv(cc, 2), Math.floorDiv(rr, 2)));
                String word = words.get(t[c]);
                if (word == null) continue;
                String shape = book.shape(word, runes);
                if (shape == null && runes.get(word) != null) shape = runes.get(word).shape();
                if (shape == null) throw new IllegalStateException("no shape for " + word);
                cut.put(WritGrid.key(cc, rr), centred(shape));
            }
        }
        // A scratch: someone's slip in a corner.
        cut.put(WritGrid.key(-3, -5), centred("qwqwq"));
        Map<Long, Glyph> glyphs = new LinkedHashMap<>();
        cut.forEach((k, st) -> {
            Glyph gl = book.glyph(st, ModuleKind.CRUSH, runes);
            if (gl != null) glyphs.put(k, gl);
        });
        WritGrid grid = WritGrid.of(wall, glyphs, new WritLattice.Spot(0, 0));
        int n = 0;
        for (String[] feed : new String[][] {{"Raw Iron", "ore", "8"}, {"Cobblestone", "stone", "4"}}) {
            Mill mill = new Mill();
            mill.waiting.add(new Hand(feed[0], feed[1], Integer.parseInt(feed[2])));
            Quill.Trace trace = Quill.run(grid, mill, Glyph.TEMPERED, 32, null);
            WritPage.State s = new WritPage.State("minecraft:polished_andesite", wall, cut, glyphs, grid.seal(), Glyph.TEMPERED, 32, true, true, trace);
            for (int step = 0; step < trace.steps().size(); step++) {
                Map<String, String> view = new HashMap<>();
                view.put(WritPage.STEP, Integer.toString(step));
                Quill.Step st = trace.steps().get(step);
                view.put(WritPage.PICKED, st.col() + "," + st.row());
                render(WritPage.page(s, view), new File(out, String.format("page_%02d.png", n++)), step);
            }
        }
        // And picking a bare cell to draw in: the slate is open.
        Mill mill = new Mill();
        Quill.Trace trace = Quill.run(grid, mill, Glyph.TEMPERED, 32, null);
        WritPage.State s = new WritPage.State("minecraft:polished_andesite", wall, cut, glyphs, grid.seal(), Glyph.TEMPERED, 32, true, true, trace);
        render(WritPage.page(s, new HashMap<>(Map.of(WritPage.PICKED, "1,-4"))), new File(out, "page_bare_cell.png"), -1);
        // With a Writ Stencil in the off hand: the palette of glyphs this carver has cut by hand.
        List<String> known = List.of("crush", "struck", "pressure", "intake", "outflow", "left", "right", "end", "is", "ore", "stone", "again", "num_1", "num_2", "hush");
        WritPage.Stencil stencil = new WritPage.Stencil(11, com.jams.relicforge.core.rune.works.WritStencil.palette(known, ModuleKind.CRUSH, Glyph.TEMPERED, book, runes), true);
        WritPage.State ss = new WritPage.State("minecraft:polished_andesite", wall, cut, glyphs, grid.seal(), Glyph.TEMPERED, 32, true, true, trace,
                null, null, Set.of(), stencil);
        render(WritPage.page(ss, new HashMap<>(Map.of(WritPage.PICKED, "1,-4"))), new File(out, "page_stencil.png"), -1);
        grand(book, runes, out);
        System.out.println("wrote " + (n + 1) + " pages to " + out);
    }

    /**
     * A Gatehouse's crown: the countersign, then its words up the middle, a Call to folio I, its End. Folio I speaks four
     * of its six words, so the crown's page says which it never speaks.
     */
    static void grand(WritBook book, RuneBook runes, File out) throws Exception {
        String[] crownRows = {
                ".  E      .  .",
                ".  I      .  .",
                ".  C      .  .",
                ".  extend .  .",
                ".  pull   .  .",
                ".  push   .  .",
                ".  latch  .  .",
                ".  ferry  .  .",
                ".  matter_tempered . .",
                ".  casting .  .",
                ".  rank_rare . .",
                ".  el_fire .  .",
                ".  S      .  .",
                ".  .      .  ."};
        String[] folioRows = {
                ".  and    .",
                ".  lead   .",
                ".  far_ward .",
                ".  signal .",
                ".  I      .",
                ".  F      ."};
        Map<Long, Stroke> crownCut = cut(book, runes, crownRows, 1, 12);
        Map<Long, Stroke> folioCut = cut(book, runes, folioRows, 1, 5);
        Set<WritLattice.Spot> crownWall = wall(crownRows, 1, 12), folioWall = wall(folioRows, 1, 5);
        Map<Long, Glyph> cg = read(book, runes, crownCut), fg = read(book, runes, folioCut);
        WritGrid crown = WritGrid.of(crownWall, cg, new WritLattice.Spot(0, 0));
        WritGrid folio = com.jams.relicforge.core.rune.works.GrandLang.folio(folioWall, fg);
        Map<Integer, WritGrid> folios = Map.of(1, folio);
        Quill.Trace t = Quill.run(crown, folios, com.jams.relicforge.core.rune.works.GrandLang.DRY, Glyph.GRAND, 256, "fire");
        var wanted = List.of(List.of("matter_tempered", "ferry", "latch", "push", "pull", "extend"), List.of("signal", "far_ward", "lead", "ferry", "widen", "and"));
        var v = com.jams.relicforge.core.rune.works.GrandLang.check(t, folios, List.of("el_fire", "rank_rare", "casting"), wanted, Set.of());
        System.out.println("grand verdict: " + v);
        Map<String, Object> line = com.jams.relicforge.core.ui.panel.Txt.colored(com.jams.relicforge.core.ui.panel.Txt.lit(
                v.whole() ? "The grand writ holds." : "Folio I never speaks " + v.word().substring(0, 1).toUpperCase() + v.word().substring(1) + "."), 0xFF6B5E);
        WritPage.State s = new WritPage.State("minecraft:deepslate_bricks", crownWall, crownCut, cg, crown.seal(), Glyph.GRAND, 256, true, true, t, null, line);
        render(WritPage.page(s, new HashMap<>(Map.of(WritPage.PICKED, "0,-2"))), new File(out, "grand_crown.png"), -1);
    }

    static Map<Long, Stroke> cut(WritBook book, RuneBook runes, String[] rows, int sc, int sr) {
        Map<Long, Stroke> cut = new LinkedHashMap<>();
        Map<String, String> sym = Map.of("S", "gatehouse", "E", "end", "I", "num_1", "C", "call", "F", "folio", ">", "right", "<", "left", "^", "left");
        for (int r = 0; r < rows.length; r++) {
            String[] t = rows[r].trim().split("\\s+");
            for (int c = 0; c < t.length; c++) {
                if (t[c].equals(".")) continue;
                String word = sym.getOrDefault(t[c], t[c]);
                String shape = book.shape(word, runes);
                if (shape == null && runes.get(word) != null) shape = runes.get(word).shape();
                if (shape == null) throw new IllegalStateException("no shape for " + word);
                cut.put(WritGrid.key(c - sc, r - sr), centred(shape));
            }
        }
        return cut;
    }

    static Set<WritLattice.Spot> wall(String[] rows, int sc, int sr) {
        Set<WritLattice.Spot> wall = new LinkedHashSet<>();
        for (int r = 0; r < rows.length; r++) {
            int cols = rows[r].trim().split("\\s+").length;
            for (int c = 0; c < Math.max(cols, 4); c++) wall.add(new WritLattice.Spot(Math.floorDiv(c - sc, 2), Math.floorDiv(r - sr, 2)));
        }
        return wall;
    }

    static Map<Long, Glyph> read(WritBook book, RuneBook runes, Map<Long, Stroke> cut) {
        Map<Long, Glyph> out = new LinkedHashMap<>();
        cut.forEach((k, st) -> {
            Glyph g = book.glyph(st, ModuleKind.GATEHOUSE, runes);
            if (g != null) out.put(k, g);
        });
        return out;
    }

    /** A shape drawn about the slate's middle. */
    static Stroke centred(String shape) {
        Stroke s = Stroke.draw(shape, new Hex(0, 0), 0);
        double su = 0, sv = 0;
        for (Hex h : s.points()) {
            double[] uv = Slate.uv(h);
            su += uv[0];
            sv += uv[1];
        }
        su = su / s.points().size() - 0.5;
        sv = sv / s.points().size() - 0.5;
        Hex shift = Hex.nearest(-su, -sv, Slate.SPACING);
        return Stroke.draw(shape, shift, 0);
    }

    static String text(Object t) {
        if (!(t instanceof Map<?, ?> m)) return String.valueOf(t);
        if (m.get("s") instanceof String s) return s;
        String f = LANG.getOrDefault(String.valueOf(m.get("k")), String.valueOf(m.get("k")));
        List<Object> args = new ArrayList<>();
        if (m.get("a") instanceof List<?> l) for (Object o : l) args.add(o instanceof Map ? text(o) : o instanceof Double d && d == Math.rint(d) ? (Object) (long) (double) d : o);
        try {
            return String.format(f.replace("%%", "%%"), args.toArray());
        } catch (RuntimeException e) {
            return f;
        }
    }

    static int colour(Object t) {
        return t instanceof Map<?, ?> m && m.get("c") instanceof Number n ? 0xFF000000 | n.intValue() : INK;
    }

    static List<String> wrap(String s, int width) {
        FontMetrics fm = g.getFontMetrics(font);
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String tryLine = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(tryLine) > width && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else line = new StringBuilder(tryLine);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** The body's room on the screen the preview stands for (rf writ pan: -Droom=). */
    static final int ROOM = Integer.getInteger("room", 360 - 16 - (24 + 16 + 4 + 20));

    static void render(Page page, File file, int step) throws Exception {
        int SW = 420;
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        g = probe.createGraphics();
        font = new Font(Font.SANS_SERIF, Font.PLAIN, 8);
        PanelLayout.Sizer sizer = (t, w) -> Math.max(1, wrap(text(t), Math.max(10, w)).size()) * 10;
        int bodyW = W - PAD * 2;
        // As the game fills it on a 1080p screen at GUI scale 3 (360 high), less the panel's frame and tabs.
        Widget body = PanelLayout.filled(page.body(), bodyW, ROOM, sizer);
        int contentH = PanelLayout.height(body, bodyW, sizer);
        int panelH = HEADER + TAB_H + 4 + contentH + PAD * 2;
        int SH = panelH + 20;
        BufferedImage img = new BufferedImage(SW * S, SH * S, BufferedImage.TYPE_INT_ARGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(font);
        g.scale(S, S);
        fill(0, 0, SW, SH, 0xFF1A1D22);
        int left = (SW - W) / 2, top = 10;
        // The window: walnut with a brass rule.
        fill(left, top, left + W, top + panelH, 0xFF2A1F17);
        outline(left, top, W, panelH, BRASS);
        outline(left + 2, top + 2, W - 4, panelH - 4, BRASS_DARK);
        centred("Polished Andesite", left + W / 2, top + 9, 0xFF000000 | ACCENT);
        // Tabs: the Writ page first on a wall face that has nothing else carved.
        int tx = left + PAD, ty = top + HEADER - 2;
        for (String[] tab : new String[][] {{"Writ", "1"}, {"Works", "0"}, {"Slate", "0"}}) {
            int tw = g.getFontMetrics().stringWidth(tab[0]) + 14;
            boolean sel = tab[1].equals("1");
            fill(tx, ty, tx + tw, ty + TAB_H, sel ? 0xFF4A3A2A : 0xFF231912);
            outline(tx, ty, tw, TAB_H, sel ? BRASS : BRASS_DARK);
            if (sel) fill(tx + 1, ty + TAB_H - 2, tx + tw - 1, ty + TAB_H - 1, 0xFF000000 | ACCENT);
            centred(tab[0], tx + tw / 2, ty + 4, sel ? 0xFFF0D9A0 : MUTED);
            tx += tw + 3;
        }
        int bodyTop = top + HEADER + TAB_H + 4 + PAD / 2;
        for (PanelLayout.Placed p : PanelLayout.layout(body, left + PAD, bodyTop, bodyW, sizer)) draw(p, sizer);
        ImageIO.write(img, "png", file);
    }

    static void draw(PanelLayout.Placed p, PanelLayout.Sizer sizer) {
        Widget w = p.widget();
        switch (w.kind()) {
            case Widgets.COLUMN -> {
                if (!w.bool("card", false)) break;
                int x = p.x(), y = p.y(), r = x + p.w(), b = y + p.h();
                fill(x, y, r, b, 0xE01C140E);
                outline(x, y, p.w(), p.h(), BRASS);
                outline(x + 2, y + 2, p.w() - 4, p.h() - 4, 0x60B08A5A);
                for (int[] c : new int[][] {{x, y}, {r - 3, y}, {x, b - 3}, {r - 3, b - 3}}) {
                    fill(c[0], c[1], c[0] + 3, c[1] + 3, BRASS_DARK);
                    fill(c[0] + 1, c[1] + 1, c[0] + 2, c[1] + 2, 0xFFF0D9A0);
                }
                Font was = g.getFont();
                g.setFont(was.deriveFont(Font.BOLD));
                string(text(w.prop("title")).toUpperCase(java.util.Locale.ROOT), x + PanelLayout.CARD_PAD, y + 4, 0xFFF0D9A0);
                g.setFont(was);
            }
            case Widgets.TEXT -> {
                int y = p.y(), x = p.x(), width = p.w();
                if (w.prop("item") != null) {
                    int side = PanelLayout.ICON;
                    fill(x, y, x + side, y + side, 0xFF120C08);
                    outline(x, y, side, side, BRASS);
                    // Stand-in for the item's icon: a nugget in its colour.
                    fillD(x + 5, y + 5, 8, 8, 0xFFB0A090);
                    fillD(x + 6, y + 6, 3, 3, 0xFFD8C8B0);
                    x += side + 4;
                    width -= side + 4;
                    y += Math.max(0, (side - wrap(text(w.prop("text")), Math.max(10, width)).size() * 10) / 2 + 1);
                }
                for (String line : wrap(text(w.prop("text")), Math.max(10, width))) {
                    string(line, x, y, colour(w.prop("text")));
                    y += 10;
                }
            }
            case Widgets.PIPS -> {
                int n = (int) w.num("count", 0), at = (int) w.num("at", 0), step = PanelLayout.PIP + PanelLayout.PIP_GAP;
                int per = Math.max(1, (p.w() + PanelLayout.PIP_GAP) / step), color = 0xFF000000 | (int) w.num("color", ACCENT);
                for (int i = 0; i < n; i++) {
                    int x = p.x() + (i % per) * step, y = p.y() + (i / per) * step;
                    fill(x, y, x + PanelLayout.PIP, y + PanelLayout.PIP, i < at ? color : 0xFF2A2018);
                    if (i < at) fill(x, y, x + PanelLayout.PIP, y + 1, 0x50FFFFFF);
                    else outline(x, y, PanelLayout.PIP, PanelLayout.PIP, BRASS_DARK);
                }
            }
            case Widgets.GAUGE -> {
                double max = Math.max(1e-6, w.num("max", 1)), f = Math.max(0, Math.min(1, w.num("value", 0) / max));
                int color = 0xFF000000 | (int) w.num("color", ACCENT);
                fill(p.x(), p.y() + 2, p.x() + p.w(), p.y() + p.h() - 2, 0xFF120C08);
                fill(p.x() + 1, p.y() + 3, p.x() + 1 + (int) ((p.w() - 2) * f), p.y() + p.h() - 3, color);
                outline(p.x(), p.y() + 2, p.w(), p.h() - 4, BRASS_DARK);
                centred(text(w.prop("text")), p.x() + p.w() / 2, p.y() + (p.h() - 8) / 2, INK);
            }
            case Widgets.BUTTON -> {
                boolean on = w.enabled(), danger = "danger".equals(w.str("style", ""));
                fill(p.x(), p.y(), p.x() + p.w(), p.y() + p.h(), on ? 0xFF3A2C20 : 0xFF261C14);
                outline(p.x(), p.y(), p.w(), p.h(), on ? (danger ? 0xFFB0503C : BRASS) : BRASS_DARK);
                centred(text(w.prop("text")), p.x() + p.w() / 2, p.y() + (p.h() - 8) / 2, on ? INK : MUTED);
            }
            case Widgets.SLATE -> slate(p, w);
            case Widgets.WRIT_GRID -> grid(p, w);
            case Widgets.STRIP -> strip(p, w);
            default -> {
            }
        }
    }

    /** A Writ Stencil's palette row: each tile a glyph's stroke. */
    static void strip(PanelLayout.Placed p, Widget w) {
        List<Map<String, Object>> tiles = w.options();
        int n = tiles.size();
        for (int i = 0; i < n; i++) {
            int x0 = p.x() + i * p.w() / n, x1 = p.x() + (i + 1) * p.w() / n - 2;
            fill(x0, p.y(), x1, p.y() + p.h(), 0x40000000);
            outline(x0, p.y(), x1 - x0, p.h(), BRASS_DARK);
            if (!(tiles.get(i).get("stroke") instanceof String enc)) continue;
            Stroke st = Stroke.decode(enc, WritPanel.LINE_CHARS);
            if (st == null) continue;
            int side = Math.min(x1 - x0, p.h()), sx = (x0 + x1 - side) / 2, sy = p.y() + (p.h() - side) / 2;
            art(com.jams.relicforge.core.rune.works.GlyphArt.cartouche('v', st, sx, sy, side, ACCENT & 0xFFFFFF));
        }
    }

    static void slate(PanelLayout.Placed p, Widget w) {
        int side = Math.min(p.w(), p.h());
        int x = p.x() + (p.w() - side) / 2, y = p.y();
        fill(x - 1, y - 1, x + side + 1, y + side + 1, EDGE);
        g.drawImage(stone, x, y, side, side, null);
        fill(x, y, x + side, y + side, 0x40000000);
        java.util.function.Function<Hex, double[]> at = h -> {
            double[] uv = Slate.uv(h);
            return new double[] {x + uv[0] * side, y + uv[1] * side};
        };
        if (w.enabled()) for (Hex h : Slate.dots()) {
            double[] d = at.apply(h);
            fillD(d[0] - 0.6, d[1] - 0.6, 1.2, 1.2, 0xB0E8DCC4);
        }
        String look = w.str("look", "");
        if (!look.isEmpty() && look.charAt(0) != 'x' && !w.list("carved").isEmpty())
            art(com.jams.relicforge.core.rune.works.GlyphArt.frame(look.charAt(0), x, y, side, 0xFF000000 | ACCENT));
        for (Object o : w.list("carved")) {
            Stroke st = Stroke.decode(String.valueOf(o), WritPanel.LINE_CHARS);
            if (st == null) continue;
            path(at, st.points(), 3.2f, 0xE0140E08);
            path(at, st.points(), 1.6f, 0xFF000000 | ACCENT);
        }
    }

    static void grid(PanelLayout.Placed p, Widget w) {
        Set<WritLattice.Spot> wall = new LinkedHashSet<>();
        for (Object o : w.list("wall")) {
            var s = WritPanel.spot(String.valueOf(o));
            if (s != null) wall.add(s);
        }
        Set<Long> cells = WritGrid.cells(wall);
        int minC = Integer.MAX_VALUE, maxC = Integer.MIN_VALUE, minR = Integer.MAX_VALUE, maxR = Integer.MIN_VALUE;
        for (long k : cells) {
            minC = Math.min(minC, WritGrid.col(k));
            maxC = Math.max(maxC, WritGrid.col(k));
            minR = Math.min(minR, WritGrid.row(k));
            maxR = Math.max(maxR, WritGrid.row(k));
        }
        int wide = maxC - minC + 1, high = maxR - minR + 1;
        int[] seal = cellOf(w.str("seal", ""));
        var v = com.jams.relicforge.core.rune.works.WritView.box(p.x(), p.y(), p.w(), p.h(), wide, high,
                seal == null ? -1 : seal[0] - minC, seal == null ? -1 : seal[1] - minR, new double[] {Double.NaN, Double.NaN});
        double cell = v.cell(), x0 = v.x0(), y0 = v.y0();
        fill(p.x(), p.y(), p.x() + p.w(), p.y() + p.h(), 0x40000000);
        outline(p.x(), p.y(), p.w(), p.h(), BRASS_DARK);
        java.awt.Shape clipWas = g.getClip();
        g.clip(new java.awt.geom.Rectangle2D.Double(p.x() + 1, p.y() + 1, p.w() - 2, p.h() - 2));
        final int mc = minC, mr = minR;
        java.util.function.BiFunction<Integer, Integer, double[]> corner = (c, r) -> new double[] {x0 + (c - mc) * cell, y0 + (r - mr) * cell};
        double tile = cell * 2;
        for (long k : cells) {
            int c = WritGrid.col(k), r = WritGrid.row(k);
            if (Math.floorMod(c, 2) != 0 || Math.floorMod(r, 2) != 0) continue;
            double[] at = corner.apply(c, r);
            g.drawImage(stone, (int) Math.round(at[0]), (int) Math.round(at[1]), (int) Math.round(tile), (int) Math.round(tile), null);
            int x = (int) Math.round(at[0]), y = (int) Math.round(at[1]), t = (int) Math.floor(tile);
            fill(x, y, x + t, y + t, 0xD0000000 | com.jams.relicforge.core.rune.works.GlyphArt.PARCHMENT);
            outline(x, y, t + 1, t + 1, 0xC0000000 | com.jams.relicforge.core.rune.works.GlyphArt.SEPIA);
            fill(x + t / 2, y + 1, x + t / 2 + 1, y + t, 0x50000000 | com.jams.relicforge.core.rune.works.GlyphArt.SEPIA);
            fill(x + 1, y + t / 2, x + t, y + t / 2 + 1, 0x50000000 | com.jams.relicforge.core.rune.works.GlyphArt.SEPIA);
        }
        double[] rose = seal != null ? new double[] {x0 + (seal[0] - mc + 0.5) * cell, y0 + (seal[1] - mr + 0.5) * cell}
                : new double[] {p.x() + p.w() / 2.0, p.y() + p.h() / 2.0};
        art(com.jams.relicforge.core.rune.works.GlyphArt.compass(rose[0], rose[1], Math.min(p.w(), p.h()) * 0.46,
                0x40000000 | com.jams.relicforge.core.rune.works.GlyphArt.SEPIA));
        List<Object> path = w.list("path");
        float thread = (float) Math.max(1.2, cell * 0.06);
        for (int i = 0; i + 1 < path.size(); i++) {
            int[] a = cellOf(String.valueOf(path.get(i))), b = cellOf(String.valueOf(path.get(i + 1)));
            if (a == null || b == null || Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) != 1) continue;
            double[] pa = corner.apply(a[0], a[1]), pb = corner.apply(b[0], b[1]);
            String[] f = String.valueOf(path.get(i + 1)).split(",");
            int grade = f.length >= 4 ? Integer.parseInt(f[2]) : -1;
            double cool = f.length >= 4 ? Double.parseDouble(f[3]) : 0;
            int colour = WritPage.thread(grade, cool, com.jams.relicforge.core.rune.works.GlyphArt.WIRE);
            float width = (float) (thread * WritPage.threadWidth(grade));
            if (grade >= 0) line(pa[0] + cell / 2, pa[1] + cell / 2, pb[0] + cell / 2, pb[1] + cell / 2, width * 3, colour | 0x40000000);
            line(pa[0] + cell / 2, pa[1] + cell / 2, pb[0] + cell / 2, pb[1] + cell / 2, width, colour | 0xE0000000);
        }
        Set<String> glyphCells = new java.util.HashSet<>(), numbered = new java.util.HashSet<>();
        for (Object o : w.list("cells")) {
            String[] parts = String.valueOf(o).split(",", 3);
            if (parts.length >= 2) glyphCells.add(parts[0] + "," + parts[1]);
        }
        for (int i = 0; i < path.size(); i++) {
            int[] a = cellOf(String.valueOf(path.get(i)));
            if (a == null || !numbered.add(a[0] + "," + a[1])) continue;
            double[] c = corner.apply(a[0], a[1]);
            if (!glyphCells.contains(a[0] + "," + a[1])) {
                double r = Math.max(2, cell * 0.1), cx = c[0] + cell / 2, cy = c[1] + cell / 2;
                Path2D.Double d = new Path2D.Double();
                d.moveTo(cx, cy - r);
                d.lineTo(cx + r, cy);
                d.lineTo(cx, cy + r);
                d.lineTo(cx - r, cy);
                d.closePath();
                g.setColor(new Color(0xFF000000 | com.jams.relicforge.core.rune.works.GlyphArt.WIRE, true));
                g.fill(d);
            }
            if (cell >= 14) {
                Font was = g.getFont();
                g.setFont(was.deriveFont(4f));
                g.setColor(new Color(0xFF000000 | com.jams.relicforge.core.rune.works.GlyphArt.WIRE, true));
                g.drawString(Integer.toString(i + 1), (float) c[0] + 1.5f, (float) c[1] + 5.5f);
                g.setFont(was);
            }
        }
        float groove = (float) Math.max(1.2, cell * 0.05);
        for (Object o : w.list("cells")) {
            String[] parts = String.valueOf(o).split(",", 4);
            int[] at = cellOf(parts[0] + "," + parts[1]);
            Stroke st = Stroke.decode(parts[3], WritPanel.LINE_CHARS);
            if (at == null || st == null) continue;
            char look = parts[2].isEmpty() ? 'x' : parts[2].charAt(0);
            double[] c0 = corner.apply(at[0], at[1]);
            art(com.jams.relicforge.core.rune.works.GlyphArt.cartouche(look, st, c0[0], c0[1], cell, ACCENT & 0xFFFFFF));
        }
        if (!path.isEmpty()) {
            int[] at = cellOf(String.valueOf(path.get(path.size() - 1)));
            if (at != null) {
                double[] c = corner.apply(at[0], at[1]);
                g.setColor(new Color(0xFFFFF6E0, true));
                g.fill(new Ellipse2D.Double(c[0] + cell / 2 - 2.5, c[1] + cell / 2 - 2.5, 5, 5));
            }
        }
        for (String[] mark : new String[][] {{w.str("error", ""), "E"}, {w.str("picked", ""), "P"}}) {
            int[] at = mark[0].isEmpty() ? null : cellOf(mark[0]);
            if (at == null) continue;
            double[] c = corner.apply(at[0], at[1]);
            g.setColor(new Color(mark[1].equals("E") ? 0xFFFF6B5E : 0xFFE8C46A, true));
            g.setStroke(new BasicStroke(1f));
            g.draw(new java.awt.geom.Rectangle2D.Double(c[0] + 0.5, c[1] + 0.5, cell - 1, cell - 1));
        }
        g.setClip(clipWas);
        if (v.pans()) {
            String hint = LANG.getOrDefault("panel.relicforge.writ.pan", "pan");
            string(hint, p.x() + p.w() - g.getFontMetrics().stringWidth(hint) - 4, p.y() + p.h() - 11, 0xA0E8DCC4);
        }
    }

    static int[] cellOf(String s) {
        String[] p = s.split(",");
        try {
            return new int[] {Integer.parseInt(p[0]), Integer.parseInt(p[1])};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The game panel's shapes (core.rune.works.GlyphArt), drawn smooth as it draws them. */
    static void art(List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> prims) {
        for (var p : prims) {
            if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Line l) line(l.x0(), l.y0(), l.x1(), l.y1(), (float) l.width(), l.argb());
            else if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Disc d) {
                g.setColor(new Color(d.argb(), true));
                g.fill(new Ellipse2D.Double(d.cx() - d.r(), d.cy() - d.r(), d.r() * 2, d.r() * 2));
            } else if (p instanceof com.jams.relicforge.core.rune.works.GlyphArt.Annulus a) {
                java.awt.geom.Area ring = new java.awt.geom.Area(new Ellipse2D.Double(a.cx() - a.r1(), a.cy() - a.r1(), a.r1() * 2, a.r1() * 2));
                ring.subtract(new java.awt.geom.Area(new Ellipse2D.Double(a.cx() - a.r0(), a.cy() - a.r0(), a.r0() * 2, a.r0() * 2)));
                g.setColor(new Color(a.argb(), true));
                g.fill(ring);
            }
        }
    }

    static void ring(double cx, double cy, double rad, int sides, double turn, float width, int color) {
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i <= sides; i++) {
            double an = turn + i * Math.PI * 2 / sides;
            if (i == 0) path.moveTo(cx + Math.cos(an) * rad, cy + Math.sin(an) * rad);
            else path.lineTo(cx + Math.cos(an) * rad, cy + Math.sin(an) * rad);
        }
        g.setColor(new Color(color, true));
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
    }

    static void path(java.util.function.Function<Hex, double[]> at, List<Hex> pts, float width, int color) {
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i < pts.size(); i++) {
            double[] d = at.apply(pts.get(i));
            if (i == 0) path.moveTo(d[0], d[1]);
            else path.lineTo(d[0], d[1]);
        }
        g.setColor(new Color(color, true));
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
    }

    static void line(double x0, double y0, double x1, double y1, float width, int color) {
        g.setColor(new Color(color, true));
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(x0, y0, x1, y1));
    }

    static void fill(int x0, int y0, int x1, int y1, int c) {
        g.setColor(new Color(c, true));
        g.fillRect(x0, y0, x1 - x0, y1 - y0);
    }

    static void fillD(double x, double y, double w, double h, int c) {
        g.setColor(new Color(c, true));
        g.fill(new java.awt.geom.Rectangle2D.Double(x, y, w, h));
    }

    static void outline(int x, int y, int w, int h, int c) {
        g.setColor(new Color(c, true));
        g.setStroke(new BasicStroke(1f));
        g.drawRect(x, y, w - 1, h - 1);
    }

    static void string(String s, int x, int y, int c) {
        g.setColor(new Color(c, true));
        g.drawString(s, x, y + 7);
    }

    static void centred(String s, int x, int y, int c) {
        int w = g.getFontMetrics().stringWidth(s);
        string(s, x - w / 2, y, c);
    }
}
