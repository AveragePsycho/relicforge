package com.jams.relicforge.core.leaf.margin;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.stats.StatFormat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Margin on screen (New Leaf depth pass, step 2): the web drawn on a parchment page beside a walnut panel, pure
 * so it can be drawn offline. Drag the page to pan, scroll to zoom, type to search. Press a written place and draw the
 * quill on into the next ones to write them; click a far place to write the road to it; hold a Seal for three seconds
 * to press it; right-click a written place to erase it. At a Ledger board the quill writes in ink, anywhere else in
 * pencil (inked in at the next board, and rubbed out for nothing).
 *
 * <p>What it shows: faint roads where nothing is written, pencil grey where it is, and each place written in the Path
 * ink of the page it was inked on. A place inked but not yet lit (one lights per level) is outlined, not filled.
 * Rubrics are drawn red, Seals are wax.
 */
public final class MarginView {
    /** Everything the screen needs: the book, and where its reader stands. */
    public record Data(MarginBook book, int level, int pages, int[] pageInks, boolean atBoard, boolean freeErase, int slips,
                       com.jams.relicforge.core.leaf.ascend.AscendBook ascend, String path, List<String> stones) {
        public Data {
            pageInks = pageInks == null ? new int[0] : pageInks.clone();
            if (ascend == null) ascend = new com.jams.relicforge.core.leaf.ascend.AscendBook();
            stones = stones == null ? List.of() : List.copyOf(stones);
        }

        public Data(MarginBook book, int level, int pages, int[] pageInks, boolean atBoard, boolean freeErase, int slips,
                    com.jams.relicforge.core.leaf.ascend.AscendBook ascend, String path) {
            this(book, level, pages, pageInks, atBoard, freeErase, slips, ascend, path, null);
        }

        public Data(MarginBook book, int level, int pages, int[] pageInks, boolean atBoard, boolean freeErase, int slips) {
            this(book, level, pages, pageInks, atBoard, freeErase, slips, null, null, null);
        }

        Data erased(boolean freeErase, int slips) {
            return new Data(book, level, pages, pageInks, atBoard, freeErase, slips, ascend, path, stones);
        }

        /** The reader's Inkstones and Quires carried ("slot:stone"), by inventory slot. */
        public static String stoneEntry(int slot, String stone) {
            return slot + ":" + stone;
        }
    }

    /**
     * What a press asked the server for. OPEN: an Incipit (value its sector); WRITE: keys in order; ERASE; HAND (value
     * the choice); TAKE: an Ascendancy node, with a Mark; SOCKET: a stone (value its inventory slot, -1 to take it out)
     * set in the Well or Binding named.
     */
    public record Action(Kind kind, List<String> keys, int value) {
        public enum Kind { OPEN, WRITE, ERASE, HAND, TAKE, SOCKET }
    }

    /** A sound for the screen to play. */
    public enum Cue { QUILL, RUBRIC, SEAL, ERASE, REFUSE, OPEN, PICK }

    public static final int PANEL_W = 132;
    // The page.
    static final int PAGE = 0xFFE6D8B6, PAGE_DARK = 0xFFD8C69E, LATTICE = 0xFFCDBA90, FAINT = 0xFFBCA77C, REACH = 0xFF8E7A55,
            PENCIL = 0xFF7D776C, PENCIL_FILL = 0xFFCFC6B2, INK = 0xFF2B2118, RED = 0xFFA8261C, WAX = 0xFF8E1A17, WAX_HI = 0xFFC2443A,
            WELL = 0xFF3A2E22, BINDING = 0xFF3F6B3A, FIND = 0xFFC08A2A, HOVER = 0xFF5A4630;
    // The panel (the Ledger's walnut and brass).
    static final int WALNUT = 0xFF2A2018, WALNUT_EDGE = 0xFF7A6040, BRASS = 0xFFD9B25A, TEXT = Draw.TEXT, MUTED = Draw.MUTED,
            GOOD = Draw.GOOD, BAD = 0xFFE0705A;

    private final MarginWeb web = MarginWeb.standard();
    private Data data;
    private double camX, camY, zoom = 0.45;
    private int ticks;

    // Input.
    private enum Drag { NONE, PAN, QUILL }
    private Drag drag = Drag.NONE;
    private double lastMx, lastMy;
    private int quillAt = -1;
    private final List<String> quillKeys = new ArrayList<>();
    private int sealHold = -1, sealTicks;
    private int focus = -1;
    private String search = "";
    private String searchFor;
    private Set<Integer> found = Set.of();
    private final List<Cue> cues = new ArrayList<>();
    private Action pending;

    // Animations: a Rubric's red stroke drawing in, an erasure's scrape, a refusal's shake (key -> ticks left).
    private final Map<Integer, Integer> drawing = new HashMap<>(), scraping = new HashMap<>(), shaking = new HashMap<>();
    // The Ascendancy's page (step 5): shown in place of the web, its nodes shaking by id when refused.
    private boolean ascending;
    private final Map<String, Integer> ascendShaking = new HashMap<>();
    private com.jams.relicforge.core.leaf.ascend.AscendNode ascendFocus;
    static final int TAB_Y = 19, TAB_H = 11;
    static final int RUBRIC_TICKS = 30, SCRAPE_TICKS = 12, SHAKE_TICKS = 8, SEAL_TICKS = 60;

    // Where draw last put things (view coordinates).
    private int lastW = 400, lastH = 240;
    private int handTop = -1;

    public MarginView(Data data) {
        this.data = data;
        // Open on the latest written place, or the first open Incipit.
        MarginNode start = null;
        List<String> plan = data.book().plan();
        if (!plan.isEmpty()) start = web.node(plan.get(plan.size() - 1));
        else if (!data.book().incipits().isEmpty()) start = web.node(MarginWeb.incipit(data.book().incipits().get(0)));
        if (start != null) {
            camX = start.x() * 0.7;
            camY = start.y() * 0.7;
        }
    }

    public Data data() {
        return data;
    }

    public void update(Data d) {
        data = d;
    }

    /** Sounds asked for since the last call. */
    public List<Cue> cues() {
        List<Cue> out = new ArrayList<>(cues);
        cues.clear();
        return out;
    }

    /** An action finished by holding (a Seal pressed), or null. */
    public Action poll() {
        Action a = pending;
        pending = null;
        return a;
    }

    public void tick() {
        ticks++;
        age(drawing);
        age(scraping);
        age(shaking);
        ascendShaking.replaceAll((k, v) -> v - 1);
        ascendShaking.values().removeIf(v -> v <= 0);
        if (sealHold >= 0 && ++sealTicks >= SEAL_TICKS) {
            MarginNode n = web.node(sealHold);
            sealHold = -1;
            pending = writeRoad(n);
        }
    }

    private static void age(Map<Integer, Integer> m) {
        m.replaceAll((k, v) -> v - 1);
        m.values().removeIf(v -> v <= 0);
    }

    // ---- where things are ------------------------------------------------------------------------------------------

    private double sx(MarginNode n) {
        return PANEL_W + (lastW - PANEL_W) / 2.0 + (n.x() - camX) * zoom;
    }

    private double sy(MarginNode n) {
        return lastH / 2.0 + (n.y() - camY) * zoom;
    }

    private double size() {
        return Math.max(0.55, Math.min(1.3, zoom * 1.6));
    }

    /** How far a place's mark reaches from its middle, at this zoom. */
    private double half(MarginNode n) {
        double s = size();
        return s * switch (n.kind()) {
            case STROKE, GRAFT -> 2.5;
            case GLOSS, HAND, GRAFT_GLOSS -> 5;
            case RUBRIC, SEAL -> 7;
            case WELL, BINDING -> 5.5;
            case INCIPIT -> 10;
        };
    }

    /** The place under (x, y), or -1. */
    private int at(double x, double y) {
        if (x < PANEL_W) return -1;
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (MarginNode n : web.nodes()) {
            if (!here(n)) continue;
            double d = Math.hypot(sx(n) - x, sy(n) - y);
            if (d <= Math.max(half(n) + 2, 5) && d < bestD) {
                best = n.index();
                bestD = d;
            }
        }
        return best;
    }

    /** Whether a place is on the page (a Quire's are only while one big enough is stitched in). */
    private boolean here(MarginNode n) {
        return MarginWeb.graftNeed(n.key()) == 0 || Margins.present(web, data.book(), n);
    }

    // ---- state of a place --------------------------------------------------------------------------------------------

    private enum State { LIT, WAITING, PENCIL, REACHABLE, FAR }

    /** Each place's state, worked out once per frame. */
    private State[] frame;

    private State state(MarginNode n, int litCount) {
        return frame != null ? frame[n.index()] : work(n, litCount, new HashSet<>(data.book().plan()));
    }

    private State work(MarginNode n, int litCount, Set<String> written) {
        MarginBook b = data.book();
        if (n.kind() == MarginNode.Kind.INCIPIT) return b.opened(sector(n)) ? State.LIT : State.FAR;
        int i = b.plan().indexOf(n.key());
        if (i >= 0) return b.pencilled(n.key()) ? State.PENCIL : i < litCount ? State.LIT : State.WAITING;
        return Margins.touches(web, b, n.index(), written) ? State.REACHABLE : State.FAR;
    }

    private static int sector(MarginNode n) {
        return n.sector() < 0 ? Margins.GUTTER : n.sector();
    }

    /** The Path ink a written place is drawn in. */
    private int ink(MarginNode n) {
        int page = data.book().inkedOn(n.key());
        if (page <= 0) page = data.pages();
        int[] inks = data.pageInks();
        if (inks.length == 0) return INK;
        int c = inks[Math.max(0, Math.min(inks.length - 1, page - 1))];
        // Darkened so pale Paths still read on the parchment.
        return Draw.lerp(c, INK, 0.35);
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------

    public void draw(Canvas c, int ox, int oy, int w, int h, double mx, double my, float pt) {
        lastW = w;
        lastH = h;
        double lx = mx - ox, ly = my - oy;
        if (ascending) {
            int pw = w - PANEL_W;
            var tree = AscendPage.tree(data);
            var hover = lx >= PANEL_W ? AscendPage.at(tree, pw, h, lx - PANEL_W, ly) : null;
            c.batch(() -> AscendPage.draw(c, data, ox + PANEL_W, oy, pw, h, hover, ascendShaking, ticks, pt));
            c.batch(() -> drawPanel(c, ox, oy, h, lx, ly, 0, -1, hover != null ? hover : ascendFocus));
            return;
        }
        int lit = Margins.inked(data.book(), data.level(), data.pages());
        frame = null;
        State[] states = new State[web.nodes().size()];
        Set<String> written = new HashSet<>(data.book().plan());
        for (MarginNode n : web.nodes()) states[n.index()] = work(n, lit, written);
        frame = states;
        findAll(c);
        int hover = drag == Drag.PAN ? -1 : at(lx, ly);
        c.clip(ox + PANEL_W, oy, w - PANEL_W, h);
        c.batch(() -> {
            drawPage(c, ox, oy, w, h);
            drawRoads(c, ox, oy, lit, pt);
            drawPlaces(c, ox, oy, lit, hover, pt);
            drawLabels(c, ox, oy);
        });
        c.unclip();
        c.batch(() -> drawPanel(c, ox, oy, h, lx, ly, lit, hover >= 0 ? hover : focus, null));
        frame = null;
    }

    private void drawPage(Canvas c, int ox, int oy, int w, int h) {
        c.fill(ox + PANEL_W, oy, ox + w, oy + h, PAGE);
        // The dot lattice, fixed to the page so it moves as it pans.
        double step = 40 * zoom;
        if (step >= 6) {
            double x0 = PANEL_W + (w - PANEL_W) / 2.0 - camX * zoom, y0 = h / 2.0 - camY * zoom;
            double fx = x0 - Math.floor((x0 - PANEL_W) / step) * step, fy = y0 - Math.floor(y0 / step) * step;
            for (double x = fx; x < w; x += step)
                for (double y = fy; y < h; y += step) c.fill(ox + (int) x, oy + (int) y, ox + (int) x + 1, oy + (int) y + 1, LATTICE);
        }
        // A worn edge.
        c.fill(ox + PANEL_W, oy, ox + w, oy + 2, PAGE_DARK);
        c.fill(ox + PANEL_W, oy + h - 2, ox + w, oy + h, PAGE_DARK);
        c.fill(ox + w - 2, oy, ox + w, oy + h, PAGE_DARK);
    }

    private void drawRoads(Canvas c, int ox, int oy, int lit, float pt) {
        List<com.jams.relicforge.core.rune.works.GlyphArt.Prim> lines = new ArrayList<>();
        double s = size();
        for (MarginNode a : web.nodes()) {
            for (int bi : web.adjacent(a.index())) {
                if (bi < a.index()) continue;
                MarginNode b = web.node(bi);
                if (!here(a) || !here(b)) continue;
                double x0 = ox + sx(a), y0 = oy + sy(a), x1 = ox + sx(b), y1 = oy + sy(b);
                if (Math.max(x0, x1) < ox + PANEL_W || Math.min(y0, y1) > oy + lastH || Math.max(y0, y1) < oy || Math.min(x0, x1) > ox + lastW) continue;
                State sa = state(a, lit), sb = state(b, lit);
                int colour;
                double width;
                if (written(sa) && written(sb)) {
                    boolean pencil = sa == State.PENCIL || sb == State.PENCIL;
                    MarginNode inkFrom = b.kind() == MarginNode.Kind.INCIPIT ? a : b;
                    colour = pencil ? PENCIL : sa == State.LIT && sb == State.LIT ? ink(inkFrom) : Draw.alpha(ink(inkFrom), 0.55);
                    width = 2 * s;
                    // A Rubric's road draws itself in red, slowly, the moment it is written.
                    Integer left = drawing.get(b.kind() == MarginNode.Kind.RUBRIC ? b.index() : a.kind() == MarginNode.Kind.RUBRIC ? a.index() : -1);
                    if (left != null) {
                        double t = 1 - (left - pt) / RUBRIC_TICKS;
                        MarginNode from = b.kind() == MarginNode.Kind.RUBRIC ? a : b, to = from == a ? b : a;
                        double fx = ox + sx(from), fy = oy + sy(from);
                        double tx = fx + (ox + sx(to) - fx) * Math.max(0, t), ty = fy + (oy + sy(to) - fy) * Math.max(0, t);
                        lines.add(new com.jams.relicforge.core.rune.works.GlyphArt.Line(x0, y0, x1, y1, 1, FAINT));
                        lines.add(new com.jams.relicforge.core.rune.works.GlyphArt.Line(fx, fy, tx, ty, width, RED));
                        continue;
                    }
                } else if ((written(sa) && sb == State.REACHABLE) || (written(sb) && sa == State.REACHABLE)) {
                    colour = REACH;
                    width = 1;
                } else {
                    colour = FAINT;
                    width = 1;
                }
                if (b.kind().keystone() || a.kind().keystone()) {
                    if (!written(sa) || !written(sb)) colour = Draw.lerp(colour, RED, 0.35);
                }
                lines.add(new com.jams.relicforge.core.rune.works.GlyphArt.Line(x0, y0, x1, y1, width, colour));
            }
        }
        c.shapes(lines);
    }

    private static boolean written(State s) {
        return s == State.LIT || s == State.WAITING || s == State.PENCIL;
    }

    private void drawPlaces(Canvas c, int ox, int oy, int lit, int hover, float pt) {
        for (MarginNode n : web.nodes()) {
            if (!here(n)) continue;
            double cx = ox + sx(n), cy = oy + sy(n), r = half(n);
            if (cx + r < ox + PANEL_W || cx - r > ox + lastW || cy + r < oy || cy - r > oy + lastH) continue;
            Integer shake = shaking.get(n.index());
            if (shake != null) cx += Math.sin((shake - pt) * 2.4) * 2;
            State st = state(n, lit);
            if (found.contains(n.index())) Draw.ring(c, cx, cy, r + 3 + Math.sin((ticks + pt) * 0.25), FIND, 1);
            if (n.index() == hover || n.index() == focus) Draw.ring(c, cx, cy, r + 2.5, HOVER, 1);
            switch (n.kind()) {
                case INCIPIT -> drawIncipit(c, n, cx, cy, r, st == State.LIT);
                case STROKE, GRAFT -> square(c, cx, cy, r, st, n);
                case GLOSS, GRAFT_GLOSS -> diamond(c, cx, cy, r, st, n);
                case HAND -> {
                    square(c, cx, cy, r, st, n);
                    Draw.ring(c, cx, cy, r + 1.5, st == State.FAR ? FAINT : written(st) ? ink(n) : REACH, 1);
                }
                case RUBRIC -> {
                    // Drawn in red: a red frame whatever its state, filled with ink when lit.
                    box(c, cx, cy, r, RED, st == State.LIT ? ink(n) : st == State.WAITING || st == State.PENCIL ? PENCIL_FILL : PAGE);
                    box(c, cx, cy, r - 2 * size(), st == State.LIT ? ink(n) : st == State.WAITING ? Draw.alpha(ink(n), 0.4) : st == State.PENCIL ? PENCIL_FILL : PAGE, 0);
                }
                case SEAL -> drawSeal(c, n, cx, cy, r, st, pt);
                case WELL -> box(c, cx, cy, r, st == State.FAR ? FAINT : WELL, written(st) ? WELL : PAGE);
                case BINDING -> box(c, cx, cy, r, st == State.FAR ? Draw.lerp(BINDING, PAGE, 0.5) : BINDING, written(st) ? BINDING : PAGE);
            }
            Integer scrape = scraping.get(n.index());
            if (scrape != null) {
                // Scraped back to parchment: a few pale scratches across where it was.
                for (int i = 0; i < 3; i++) {
                    double yy = cy - r + (i + 1) * r / 2;
                    c.fill((int) (cx - r - 2), (int) yy, (int) (cx + r + 2), (int) yy + 1, Draw.alpha(PAGE_DARK, scrape / (double) SCRAPE_TICKS));
                }
            }
        }
    }

    private void square(Canvas c, double cx, double cy, double r, State st, MarginNode n) {
        switch (st) {
            case LIT -> box(c, cx, cy, r, ink(n), ink(n));
            case WAITING -> box(c, cx, cy, r, ink(n), PAGE);
            case PENCIL -> box(c, cx, cy, r, PENCIL, PENCIL_FILL);
            case REACHABLE -> box(c, cx, cy, r, REACH, PAGE);
            case FAR -> box(c, cx, cy, r, FAINT, PAGE);
        }
    }

    private void diamond(Canvas c, double cx, double cy, double r, State st, MarginNode n) {
        int edge = switch (st) {
            case LIT, WAITING -> ink(n);
            case PENCIL -> PENCIL;
            case REACHABLE -> REACH;
            case FAR -> FAINT;
        };
        int fill = switch (st) {
            case LIT -> ink(n);
            case PENCIL -> PENCIL_FILL;
            default -> PAGE;
        };
        diamondFill(c, cx, cy, r, edge);
        diamondFill(c, cx, cy, r - Math.max(1, size()), fill);
    }

    private static void diamondFill(Canvas c, double cx, double cy, double r, int colour) {
        int ri = (int) Math.round(r);
        for (int dy = -ri; dy <= ri; dy++) {
            int half = ri - Math.abs(dy);
            c.fill((int) Math.round(cx) - half, (int) Math.round(cy) + dy, (int) Math.round(cx) + half + 1, (int) Math.round(cy) + dy + 1, colour);
        }
    }

    /** A square mark: an edge and, inside it, a fill (0: none). */
    private void box(Canvas c, double cx, double cy, double r, int edge, int fill) {
        int x0 = (int) Math.round(cx - r), y0 = (int) Math.round(cy - r), x1 = (int) Math.round(cx + r) + 1, y1 = (int) Math.round(cy + r) + 1;
        if (edge != 0) c.fill(x0, y0, x1, y1, edge);
        int t = (int) Math.max(1, Math.round(size()));
        if (fill != 0 && x1 - x0 > 2 * t) c.fill(x0 + t, y0 + t, x1 - t, y1 - t, fill);
    }

    private void drawIncipit(Canvas c, MarginNode n, double cx, double cy, double r, boolean open) {
        // A drop capital: the sector's letter, boxed, gilt when open.
        int s = sector(n);
        box(c, cx, cy, r, open ? BRASS : FAINT, open ? INK : PAGE);
        String letter = s == Margins.GUTTER ? "G" : MarginContent.SECTORS[s].substring(0, 1).toUpperCase(Locale.ROOT);
        float sc = (float) (size() * 1.4);
        c.scaled("=" + letter, (float) (cx - c.width("=" + letter) * sc / 2 + 0.5), (float) (cy - 3.5 * sc), sc, open ? BRASS : REACH);
    }

    private void drawSeal(Canvas c, MarginNode n, double cx, double cy, double r, State st, float pt) {
        if (st == State.LIT || st == State.WAITING) {
            Draw.disc(c, cx, cy, r, st == State.LIT ? WAX : Draw.alpha(WAX, 0.5));
            Draw.disc(c, cx - r * 0.25, cy - r * 0.25, r * 0.35, WAX_HI);
            Draw.ring(c, cx, cy, r * 0.6, Draw.lerp(WAX, INK, 0.4), 1);
        } else if (st == State.PENCIL) {
            Draw.disc(c, cx, cy, r, PENCIL_FILL);
            Draw.ring(c, cx, cy, r, PENCIL, 1);
        } else {
            Draw.disc(c, cx, cy, r, PAGE);
            Draw.ring(c, cx, cy, r, st == State.REACHABLE ? WAX : Draw.lerp(FAINT, WAX, 0.3), 1);
            Draw.ring(c, cx, cy, r * 0.55, Draw.alpha(st == State.REACHABLE ? WAX : FAINT, 0.5), 1);
        }
        // Held: the wax spreads round the ring until it sets.
        if (sealHold == n.index()) {
            double t = Math.min(1, (sealTicks + pt) / SEAL_TICKS);
            int steps = (int) (48 * t);
            for (int i = 0; i < steps; i++) {
                double a = -Math.PI / 2 + Math.PI * 2 * i / 48;
                double x = cx + Math.cos(a) * (r + 3), y = cy + Math.sin(a) * (r + 3);
                c.fill((int) x - 1, (int) y - 1, (int) x + 1, (int) y + 1, WAX);
            }
        }
    }

    /** Names under Glosses, Hands, Rubrics and Seals when near enough to read. */
    private void drawLabels(Canvas c, int ox, int oy) {
        if (zoom < 0.8) return;
        float sc = 0.5f;
        for (MarginNode n : web.nodes()) {
            if (n.kind() == MarginNode.Kind.STROKE || n.kind() == MarginNode.Kind.GRAFT || n.kind() == MarginNode.Kind.INCIPIT || !here(n)) continue;
            double cx = ox + sx(n), cy = oy + sy(n) + half(n) + 3;
            if (cx < ox + PANEL_W + 20 || cx > ox + lastW - 20 || cy < oy || cy > oy + lastH - 6) continue;
            String key = label(n);
            c.scaled(key, (float) (cx - c.width(key) * sc / 2), (float) cy, sc, n.kind() == MarginNode.Kind.RUBRIC ? RED : INK);
        }
    }

    // ---- the panel -----------------------------------------------------------------------------------------------------

    private void drawPanel(Canvas c, int ox, int oy, int h, double mx, double my, int lit, int shown,
                           com.jams.relicforge.core.leaf.ascend.AscendNode ascendShown) {
        c.fill(ox, oy, ox + PANEL_W, oy + h, WALNUT);
        c.fill(ox + PANEL_W - 1, oy, ox + PANEL_W, oy + h, WALNUT_EDGE);
        int x = ox + 6, w = PANEL_W - 12, y = oy + 6;
        MarginBook b = data.book();
        c.scaled("margin.relicforge.title", x, y, 1f, BRASS);
        // Two tabs: the web, and the Path's Ascendancy.
        int half = w / 2;
        tab(c, "margin.relicforge.tab.margin", x, oy + TAB_Y, half - 1, !ascending, mx, my, ox, oy);
        tab(c, "margin.relicforge.tab.ascend", x + half + 1, oy + TAB_Y, w - half - 1, ascending, mx, my, ox, oy);
        y = oy + TAB_Y + TAB_H + 4;
        if (ascending) {
            AscendPage.panel(c, data, x, y, w, ascendShown);
            return;
        }
        line(c, "margin.relicforge.ink", x, y, TEXT, b.plan().size(), Margins.ink(data.pages()));
        y += 9;
        line(c, "margin.relicforge.inked", x, y, TEXT, lit);
        y += 9;
        line(c, "margin.relicforge.keystones", x, y, TEXT, Margins.keystonesWritten(web, b), Margins.keystones(b, data.pages()));
        y += 9;
        int rim = 0;
        for (int s : b.incipits()) if (s != Margins.GUTTER) rim++;
        line(c, "margin.relicforge.incipits", x, y, TEXT, rim, Margins.rimIncipits(data.pages()));
        y += 9;
        String erase = data.freeErase() || data.level() <= 1 ? "margin.relicforge.erase_free"
                : data.slips() > 0 ? "margin.relicforge.erase_slips" : "margin.relicforge.erase_none";
        line(c, erase, x, y, data.freeErase() || data.level() <= 1 || data.slips() > 0 ? GOOD : MUTED, data.slips());
        y += 11;
        y += c.paragraph(data.atBoard() ? "margin.relicforge.at_board" : "margin.relicforge.away", x, y, w, data.atBoard() ? BRASS : MUTED, 0.75f) + 4;
        c.fill(x, y, x + w, y + 1, WALNUT_EDGE);
        y += 5;
        handTop = -1;
        wellRows.clear();
        if (shown >= 0) drawFocus(c, web.node(shown), x, y, w, ox, oy, mx, my, lit);
        int fy = oy + h - 24;
        if (!search.isEmpty()) {
            c.fill(x - 2, fy - 12, x + w + 2, fy - 2, 0xFF1A140E);
            c.scaled("margin.relicforge.search", x, fy - 10, 0.75f, FIND, search, found.size());
        }
        c.paragraph("margin.relicforge.help", x, fy, w, MUTED, 0.5f);
    }

    private void tab(Canvas c, String key, int x, int y, int w, boolean on, double mx, double my, int ox, int oy) {
        boolean over = mx >= x - ox && mx < x - ox + w && my >= y - oy && my < y - oy + TAB_H;
        c.fill(x, y, x + w, y + TAB_H, on ? 0xFF4A3A26 : over ? 0xFF3A2E20 : 0xFF1F1812);
        c.fill(x, y + TAB_H - 1, x + w, y + TAB_H, on ? BRASS : WALNUT_EDGE);
        c.scaled(key, (float) (x + w / 2.0 - c.width(key) * 0.6 / 2), y + 3, 0.6f, on ? BRASS : MUTED);
    }

    private static void line(Canvas c, String key, int x, int y, int colour, Object... args) {
        c.scaled(key, x, y, 0.75f, colour, args);
    }

    private void drawFocus(Canvas c, MarginNode n, int x, int y, int w, int ox, int oy, double mx, double my, int lit) {
        State st = state(n, lit);
        int head = n.kind() == MarginNode.Kind.RUBRIC ? RED : n.kind() == MarginNode.Kind.SEAL ? WAX_HI : BRASS;
        y += c.paragraph(label(n), x, y, w, head, 0.9f) + 1;
        line(c, "margin.relicforge.kind." + n.kind().name().toLowerCase(Locale.ROOT), x, y, MUTED);
        y += 10;
        switch (n.kind()) {
            case STROKE, GRAFT -> y = stats(c, Margins.strokeStats(data.book(), n), x, y);
            case GLOSS, GRAFT_GLOSS -> {
                MarginContent.Gloss g = Margins.glossAt(data.book(), n);
                if (g != null) {
                    if (g.when() != MarginContent.Cond.ALWAYS) {
                        y += c.paragraph("margin.relicforge.when." + g.when().name().toLowerCase(Locale.ROOT), x, y, w, MUTED, 0.75f);
                    }
                    y = stats(c, g.stats(), x, y);
                    if (g.proc() != MarginContent.Proc.NONE) {
                        String v = g.value() < 1 ? StatFormat.num(g.value() * 100) + "%" : StatFormat.num(g.value());
                        // Wrapped: a proc's line runs longer than the panel is wide.
                        String said = c.words("margin.relicforge.proc." + g.proc().name().toLowerCase(Locale.ROOT)).replace("%s", v);
                        y += c.paragraph(com.jams.relicforge.core.guide.Canvas.literal(said), x, y, w, TEXT, 0.75f);
                    }
                    if (g.crew()) {
                        y += c.paragraph("margin.relicforge.crew", x, y, w, GOOD, 0.75f);
                    }
                }
            }
            case HAND -> y = drawHand(c, n, x, y, w, ox, oy, mx, my, written(st));
            case RUBRIC, SEAL -> {
                String base = nameKey(n);
                y += c.paragraph(base + ".desc", x, y, w, TEXT, 0.75f) + 2;
                y += c.paragraph(base + ".cost", x, y, w, BAD, 0.75f) + 2;
            }
            case WELL -> y = drawWell(c, n, x, y, w, ox, oy, mx, my);
            case BINDING -> y = drawBinding(c, n, x, y, w, ox, oy, mx, my);
            case INCIPIT -> y += c.paragraph("margin.relicforge.incipit.desc", x, y, w, MUTED, 0.75f) + 2;
        }
        y += 3;
        // Where it stands.
        MarginBook b = data.book();
        if (n.kind() == MarginNode.Kind.INCIPIT) {
            line(c, st == State.LIT ? "margin.relicforge.state.open" : "margin.relicforge.state.closed", x, y, st == State.LIT ? GOOD : MUTED);
            return;
        }
        int i = b.plan().indexOf(n.key());
        switch (st) {
            case LIT -> line(c, "margin.relicforge.state.lit", x, y, GOOD);
            case PENCIL -> line(c, "margin.relicforge.state.pencil", x, y, MUTED);
            case WAITING -> {
                if (i >= Margins.ink(data.pages())) line(c, "margin.relicforge.state.past_ink", x, y, MUTED);
                else line(c, "margin.relicforge.state.waiting", x, y, MUTED, i + 1);
            }
            default -> {
                List<String> road = Margins.road(web, b, n.key());
                if (road == null) line(c, "margin.relicforge.state.far", x, y, MUTED);
                else {
                    line(c, "margin.relicforge.state.road", x, y, MUTED, road.size());
                    if (n.kind() == MarginNode.Kind.SEAL) line(c, "margin.relicforge.state.hold", x, y + 9, WAX_HI);
                }
            }
        }
    }

    private int stats(Canvas c, Map<String, Double> stats, int x, int y) {
        for (Map.Entry<String, Double> e : stats.entrySet()) {
            c.scaled("margin.relicforge.stat_line", x, y, 0.75f, TEXT, StatFormat.amount(e.getKey(), e.getValue()),
                    c.words("stat.relicforge." + e.getKey()));
            y += 9;
        }
        return y;
    }

    /** The Well panel's rows: their top (in view coordinates) and what a press there sets (an inventory slot, -1 out). */
    private final List<int[]> wellRows = new ArrayList<>();
    static final int WELL_ROW = 10;

    /** A stone's lines: name (rank-coloured by the client's words), what a named one does, its stats. */
    static int stoneLines(Canvas c, Inkstone st, int x, int y, int w, int colour) {
        y += c.paragraph(st.nameKey(), x, y, w, colour, 0.8f) + 1;
        if (!st.plain()) {
            String arg = st.arg().isEmpty() ? "" : c.words(st.is("forbidden_margin") ? "ascend.relicforge.node." + st.arg() : "margin.relicforge.rubric." + st.arg());
            y += c.paragraph(Canvas.literal(c.words(st.nameKey() + ".desc").replace("%s", arg)), x, y, w, TEXT, 0.7f) + 1;
        }
        for (Map.Entry<String, Double> e : st.mods().entrySet()) {
            c.scaled("margin.relicforge.stat_line", x, y, 0.7f, TEXT, StatFormat.amount(e.getKey(), e.getValue()), c.words("stat.relicforge." + e.getKey()));
            y += 8;
        }
        return y;
    }

    /** A Well: the stone set in it, and (written, at a board) the stones carried to set, or take it out. */
    private int drawWell(Canvas c, MarginNode n, int x, int y, int w, int ox, int oy, double mx, double my) {
        MarginBook b = data.book();
        Inkstone st = Margins.stone(b, n.key());
        if (st == null) y += c.paragraph(nameKey(n) + ".desc", x, y, w, MUTED, 0.75f) + 2;
        else y = stoneLines(c, st, x, y, w, BRASS) + 2;
        if (!b.planned(n.key())) return y;
        focus = n.index();
        if (!data.atBoard()) return y + c.paragraph("margin.relicforge.well.at_board", x, y, w, MUTED, 0.7f) + 2;
        y += 2;
        if (st != null) y = wellRow(c, "margin.relicforge.well.take_out", -1, x, y, w, ox, oy, mx, my, MUTED);
        int any = 0;
        for (String e : data.stones()) {
            int colon = e.indexOf(':');
            Inkstone o = colon > 0 ? Inkstone.decode(e.substring(colon + 1)) : null;
            if (o == null) continue;
            any++;
            y = wellRow(c, o.nameKey(), Integer.parseInt(e.substring(0, colon)), x, y, w, ox, oy, mx, my, TEXT);
        }
        if (any == 0) y += c.paragraph("margin.relicforge.well.none", x, y, w, MUTED, 0.7f) + 2;
        return y + 2;
    }

    /** A Quire's lines: its name, family and rank, and its notables. */
    static int quireLines(Canvas c, Quire q, int x, int y, int w, int colour) {
        y += c.paragraph(q.nameKey(), x, y, w, colour, 0.8f) + 1;
        c.scaled("quire.relicforge.line", x, y, 0.7f, TEXT, c.words("quire.relicforge.family." + q.family()), c.words("rarity.relicforge." + q.rank().id()));
        y += 9;
        Map<String, Double> per = q.stroke();
        for (Map.Entry<String, Double> e : per.entrySet()) {
            c.scaled("quire.relicforge.stroke_line", x, y, 0.7f, TEXT, StatFormat.amount(e.getKey(), e.getValue()), c.words("stat.relicforge." + e.getKey()));
            y += 8;
        }
        for (String id : q.notables()) {
            c.scaled("quire.relicforge.notable." + id, x, y, 0.7f, BRASS);
            y += 8;
        }
        return y;
    }

    /** A Binding: the Quire stitched in it, and (written, at a board) the Quires carried to stitch, or take it out. */
    private int drawBinding(Canvas c, MarginNode n, int x, int y, int w, int ox, int oy, double mx, double my) {
        MarginBook b = data.book();
        Quire q = Margins.quire(b, n.key());
        if (q == null) y += c.paragraph(nameKey(n) + ".desc", x, y, w, MUTED, 0.75f) + 2;
        else y = quireLines(c, q, x, y, w, BRASS) + 2;
        if (!b.planned(n.key())) return y;
        focus = n.index();
        if (!data.atBoard()) return y + c.paragraph("margin.relicforge.binding.at_board", x, y, w, MUTED, 0.7f) + 2;
        y += 2;
        if (q != null) y = wellRow(c, "margin.relicforge.binding.take_out", -1, x, y, w, ox, oy, mx, my, MUTED);
        int any = 0;
        for (String e : data.stones()) {
            int colon = e.indexOf(':');
            Quire o = colon > 0 ? Quire.decode(e.substring(colon + 1)) : null;
            if (o == null) continue;
            any++;
            y = wellRow(c, Canvas.literal(c.words(o.nameKey()) + " · " + c.words("quire.relicforge.family." + o.family())),
                    Integer.parseInt(e.substring(0, colon)), x, y, w, ox, oy, mx, my, TEXT);
        }
        if (any == 0) y += c.paragraph("margin.relicforge.binding.none", x, y, w, MUTED, 0.7f) + 2;
        return y + 2;
    }

    private int wellRow(Canvas c, String key, int value, int x, int y, int w, int ox, int oy, double mx, double my, int colour) {
        boolean over = mx >= x - ox - 2 && mx < x - ox + w + 2 && my >= y - oy - 1 && my < y - oy + WELL_ROW - 1;
        if (over) c.fill(x - 2, y - 1, x + w + 2, y + WELL_ROW - 1, 0xFF33281C);
        c.fill(x, y + 2, x + 3, y + 5, value < 0 ? MUTED : BRASS);
        c.scaled(key, x + 6, y, 0.7f, colour);
        wellRows.add(new int[] {y - oy, value});
        return y + WELL_ROW;
    }

    private int drawHand(Canvas c, MarginNode n, int x, int y, int w, int ox, int oy, double mx, double my, boolean written) {
        String[] parts = n.id().split("\\.");
        int s = java.util.Arrays.asList(MarginContent.SECTORS).indexOf(parts[0]);
        if (s < 0) return y;
        List<MarginContent.HandChoice> choices = MarginContent.hand(s, Integer.parseInt(parts[1]));
        int chosen = data.book().hand(n.key());
        handTop = y - oy;
        focus = n.index();
        for (int i = 0; i < choices.size(); i++) {
            MarginContent.HandChoice ch = choices.get(i);
            boolean on = i == chosen, over = written && mx >= x - ox - 2 && mx < x - ox + w + 2 && my >= y - oy - 1 && my < y - oy + 20;
            if (on) c.fill(x - 2, y - 1, x + w + 2, y + 19, 0xFF3A2E20);
            else if (over) c.fill(x - 2, y - 1, x + w + 2, y + 19, 0xFF33281C);
            c.fill(x, y + 2, x + 4, y + 6, on ? GOOD : written ? BRASS : MUTED);
            c.scaled("margin.relicforge.hand_choice." + ch.id(), x + 7, y, 0.75f, on ? GOOD : TEXT);
            int yy = y + 9;
            StringBuilder sb = new StringBuilder("=");
            for (Map.Entry<String, Double> e : ch.stats().entrySet()) {
                if (sb.length() > 1) sb.append(", ");
                sb.append(StatFormat.amount(e.getKey(), e.getValue())).append(' ').append(c.words("stat.relicforge." + e.getKey()));
            }
            c.scaled(sb.toString(), x + 7, yy, 0.6f, MUTED);
            y += 21;
        }
        return y;
    }

    // ---- search -----------------------------------------------------------------------------------------------------

    private void findAll(Canvas c) {
        if (search.equals(searchFor)) return;
        searchFor = search;
        if (search.isBlank()) {
            found = Set.of();
            return;
        }
        String q = search.toLowerCase(Locale.ROOT);
        Set<Integer> out = new HashSet<>();
        for (MarginNode n : web.nodes()) {
            if (!here(n)) continue;
            StringBuilder hay = new StringBuilder(c.words(label(n)));
            for (String st : Margins.strokeStats(data.book(), n).keySet()) hay.append(' ').append(c.words("stat.relicforge." + st));
            if (n.kind() == MarginNode.Kind.GLOSS || n.kind() == MarginNode.Kind.GRAFT_GLOSS) {
                MarginContent.Gloss g = Margins.glossAt(data.book(), n);
                if (g != null) for (String st : g.stats().keySet()) hay.append(' ').append(c.words("stat.relicforge." + st));
            }
            if (n.kind().keystone()) hay.append(' ').append(c.words(nameKey(n) + ".desc"));
            if (hay.toString().toLowerCase(Locale.ROOT).contains(q)) out.add(n.index());
        }
        found = out;
    }

    public void type(char ch) {
        if (search.length() < 24 && (Character.isLetterOrDigit(ch) || ch == ' ' || ch == '\'')) search += ch;
    }

    public void backspace() {
        if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
    }

    /** Escape: clears the search first; true when it did (the screen stays open). */
    public boolean escape() {
        if (search.isEmpty()) return false;
        search = "";
        return true;
    }

    public String search() {
        return search;
    }

    // ---- the mouse ---------------------------------------------------------------------------------------------------

    /** A press at (x, y) in view coordinates; button 0 left, 1 right. */
    public Action press(double x, double y, int button) {
        lastMx = x;
        lastMy = y;
        if (x < PANEL_W && button == 0 && y >= TAB_Y && y < TAB_Y + TAB_H && x >= 6 && x < PANEL_W - 6) {
            boolean want = x >= 6 + (PANEL_W - 12) / 2;
            if (want != ascending) {
                ascending = want;
                cues.add(Cue.OPEN);
            }
            return null;
        }
        if (ascending) return button != 0 ? null : x >= PANEL_W ? pressAscend(x - PANEL_W, y) : pressBorrow(y);
        if (x < PANEL_W) return button == 0 ? pressPanel(x, y) : null;
        int i = at(x, y);
        if (button == 1) return i >= 0 ? erase(web.node(i)) : null;
        if (i < 0) {
            drag = Drag.PAN;
            return null;
        }
        MarginNode n = web.node(i);
        focus = i;
        MarginBook b = data.book();
        if (n.kind() == MarginNode.Kind.INCIPIT) {
            int s = sector(n);
            if (b.opened(s)) {
                drag = Drag.QUILL;
                quillAt = i;
                quillKeys.clear();
                return null;
            }
            if (Margins.open(b, s, data.pages()) != Margins.Result.OK) return refuse(n);
            cues.add(Cue.OPEN);
            return new Action(Action.Kind.OPEN, List.of(), s);
        }
        if (b.planned(n.key())) {
            drag = Drag.QUILL;
            quillAt = i;
            quillKeys.clear();
            return null;
        }
        if (n.kind() == MarginNode.Kind.SEAL) {
            if (Margins.road(web, b, n.key()) == null) return refuse(n);
            sealHold = i;
            sealTicks = 0;
            return null;
        }
        return writeRoad(n);
    }

    /** A press on the Ascendancy's page: take the node under it with a Mark, if it can be. */
    private Action pressAscend(double x, double y) {
        var tree = AscendPage.tree(data);
        var n = AscendPage.at(tree, lastW - PANEL_W, lastH, x, y);
        if (n == null) return null;
        ascendFocus = n;
        var r = com.jams.relicforge.core.leaf.ascend.Ascends.take(tree, data.ascend(), n.id());
        if (r == com.jams.relicforge.core.leaf.ascend.Ascends.Result.ALREADY) return null;
        if (r != com.jams.relicforge.core.leaf.ascend.Ascends.Result.OK) {
            ascendShaking.put(n.id(), SHAKE_TICKS);
            cues.add(Cue.REFUSE);
            return null;
        }
        cues.add(n.capstone() ? Cue.RUBRIC : Cue.QUILL);
        return new Action(Action.Kind.TAKE, List.of(n.id()), 0);
    }

    /** A press on the panel's Borrower list (Unbound): wear a kept Crown, or give it back. */
    private Action pressBorrow(double y) {
        String id = AscendPage.borrowAt(data, y - (TAB_Y + TAB_H + 4));
        if (id == null) return null;
        var r = com.jams.relicforge.core.leaf.ascend.Ascends.borrow(AscendPage.tree(data), data.ascend(), id);
        if (r != com.jams.relicforge.core.leaf.ascend.Ascends.Result.OK) {
            cues.add(Cue.REFUSE);
            return null;
        }
        cues.add(Cue.RUBRIC);
        return new Action(Action.Kind.TAKE, List.of("borrow:" + id), 0);
    }

    /** Whether the Ascendancy's page is showing. */
    public boolean ascending() {
        return ascending;
    }

    /** Shows the Ascendancy's page (or the web). */
    public void ascending(boolean on) {
        ascending = on;
    }

    /** The mouse moved with a button down. */
    public void drag(double x, double y) {
        if (ascending) return;
        if (drag == Drag.PAN) {
            camX -= (x - lastMx) / zoom;
            camY -= (y - lastMy) / zoom;
            clampCam();
        } else if (drag == Drag.QUILL) {
            // The quill writes each place it is drawn into from the one it is on.
            int i = at(x, y);
            if (i >= 0 && i != quillAt) {
                MarginNode n = web.node(i);
                // (at() only finds places on the page: a Quire's missing ones can't be drawn into.)
                MarginBook b = data.book();
                if (b.planned(n.key()) || (n.kind() == MarginNode.Kind.INCIPIT && b.opened(sector(n)))) quillAt = i;
                else if (web.joined(quillAt, i) && n.kind() != MarginNode.Kind.SEAL && n.kind() != MarginNode.Kind.INCIPIT) {
                    Margins.Result r = Margins.write(web, b, n.key(), data.pages(), data.atBoard());
                    if (r == Margins.Result.OK) {
                        quillKeys.add(n.key());
                        quillAt = i;
                        wrote(n);
                    } else refuse(n);
                }
            }
        } else if (sealHold >= 0 && at(x, y) != sealHold) {
            sealHold = -1;
        }
        lastMx = x;
        lastMy = y;
    }

    /** The button came up: what the quill wrote on its way, if anything. */
    public Action release(double x, double y, int button) {
        sealHold = -1;
        Drag was = drag;
        drag = Drag.NONE;
        if (was == Drag.QUILL && !quillKeys.isEmpty()) {
            Action a = new Action(Action.Kind.WRITE, List.copyOf(quillKeys), 0);
            quillKeys.clear();
            return a;
        }
        return null;
    }

    /** Zooms about the mouse. */
    public void scroll(double x, double y, double delta) {
        if (x < PANEL_W || ascending) return;
        double before = zoom;
        zoom = Math.max(0.15, Math.min(1.6, zoom * (delta > 0 ? 1.15 : 1 / 1.15)));
        double cx = PANEL_W + (lastW - PANEL_W) / 2.0, cy = lastH / 2.0;
        // Keep the place under the mouse where it was.
        camX += (x - cx) / before - (x - cx) / zoom;
        camY += (y - cy) / before - (y - cy) / zoom;
        clampCam();
    }

    private void clampCam() {
        camX = Math.max(-950, Math.min(950, camX));
        camY = Math.max(-950, Math.min(950, camY));
    }

    private Action pressPanel(double x, double y) {
        if (focus >= 0 && (web.node(focus).kind() == MarginNode.Kind.WELL || web.node(focus).kind() == MarginNode.Kind.BINDING)) {
            for (int[] r : wellRows)
                if (y >= r[0] - 1 && y < r[0] + WELL_ROW - 1) {
                    cues.add(Cue.PICK);
                    return new Action(Action.Kind.SOCKET, List.of(web.node(focus).key()), r[1]);
                }
            return null;
        }
        if (handTop < 0 || focus < 0) return null;
        MarginNode n = web.node(focus);
        if (n.kind() != MarginNode.Kind.HAND || !data.book().planned(n.key())) return null;
        int i = (int) Math.floor((y - handTop + 1) / 21);
        if (i < 0 || i > 2 || y < handTop - 1) return null;
        int was = data.book().hand(n.key());
        if (was == i) return null;
        // A Hand chosen once is changed only at a board.
        if (was >= 0 && !data.atBoard()) return refuse(n);
        Margins.choose(web, data.book(), n.key(), i);
        cues.add(Cue.PICK);
        return new Action(Action.Kind.HAND, List.of(n.key()), i);
    }

    private Action writeRoad(MarginNode n) {
        MarginBook b = data.book();
        List<String> road = Margins.road(web, b, n.key());
        if (road == null || road.isEmpty()) return refuse(n);
        List<String> done = new ArrayList<>();
        for (String k : road) {
            if (Margins.write(web, b, k, data.pages(), data.atBoard()) != Margins.Result.OK) {
                refuse(web.node(k));
                break;
            }
            done.add(k);
            wrote(web.node(k));
        }
        return done.isEmpty() ? null : new Action(Action.Kind.WRITE, done, 0);
    }

    private void wrote(MarginNode n) {
        if (n.kind() == MarginNode.Kind.RUBRIC) {
            drawing.put(n.index(), RUBRIC_TICKS);
            cues.add(Cue.RUBRIC);
        } else cues.add(n.kind() == MarginNode.Kind.SEAL ? Cue.SEAL : Cue.QUILL);
    }

    private Action erase(MarginNode n) {
        MarginBook b = data.book();
        if (!b.planned(n.key())) return null;
        boolean pencil = Margins.rubsOut(b, n.key(), data.level(), data.pages());
        boolean free = pencil || data.freeErase() || data.level() <= 1;
        if (!free && data.slips() <= 0) return refuse(n);
        if (Margins.erase(web, b, n.key()) != Margins.Result.OK) return refuse(n);
        if (!pencil && data.level() > 1) {
            if (data.freeErase()) data = data.erased(false, data.slips());
            else data = data.erased(false, data.slips() - 1);
        }
        scraping.put(n.index(), SCRAPE_TICKS);
        cues.add(Cue.ERASE);
        return new Action(Action.Kind.ERASE, List.of(n.key()), 0);
    }

    private Action refuse(MarginNode n) {
        shaking.put(n.index(), SHAKE_TICKS);
        cues.add(Cue.REFUSE);
        return null;
    }

    // ---- names -------------------------------------------------------------------------------------------------------

    /** The lang key naming a place. */
    public static String nameKey(MarginNode n) {
        return switch (n.kind()) {
            case STROKE, GRAFT -> "margin.relicforge.stroke";
            case GLOSS -> "margin.relicforge.gloss." + n.id();
            case GRAFT_GLOSS -> "margin.relicforge.graft_gloss";
            case HAND -> "margin.relicforge.hand." + n.id();
            case RUBRIC -> "margin.relicforge.rubric." + n.id();
            case SEAL -> "margin.relicforge.seal." + n.id();
            case WELL -> "margin.relicforge.well";
            case BINDING -> "margin.relicforge.binding";
            case INCIPIT -> "margin.relicforge.incipit." + n.id();
        };
    }

    /** The lang key naming a place as this book has it: a Quire's notable by its own name. */
    String label(MarginNode n) {
        if (n.kind() == MarginNode.Kind.GRAFT_GLOSS) {
            MarginContent.Gloss g = Margins.glossAt(data.book(), n);
            if (g != null) return "quire.relicforge.notable." + g.id();
        }
        return nameKey(n);
    }

    // For tests and previews.
    void look(double x, double y, double z) {
        camX = x;
        camY = y;
        zoom = z;
    }

    /** Points the view at a place, zoomed (previews). */
    public void lookAt(String key, double z) {
        MarginNode n = web.node(key);
        if (n != null) look(n.x(), n.y(), z);
        else look(0, 0, z);
    }

    /** Shows an Illumination place's details in the panel (previews). */
    public void focusAscend(String id) {
        var tree = AscendPage.tree(data);
        ascendFocus = tree == null ? null : tree.node(id);
    }

    /** Shows a place's details in the panel (previews). */
    public void focus(String key) {
        MarginNode n = web.node(key);
        focus = n == null ? -1 : n.index();
    }

    /** Where a place sits in the view as last drawn (tests and previews). */
    public double[] screenOf(String key) {
        MarginNode n = web.node(key);
        return new double[] {sx(n), sy(n)};
    }

    public void searchFor(String q) {
        search = q;
    }
}
