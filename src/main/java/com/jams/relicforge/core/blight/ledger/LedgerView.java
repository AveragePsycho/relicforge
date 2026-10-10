package com.jams.relicforge.core.blight.ledger;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ledger's book (drawn like the Smith's Guide, all fills, so it renders offline too): the board's contracts
 * nearest first with one opened on the right (its arc, its target, the risks to take on and what it pays), your own
 * contracts with their progress, and the Unmade: every Hegemon killed in the world.
 */
public final class LedgerView {
    public static final int W = 380, H = 238;
    private static final int PANEL = 0xF01E1A26, EDGE = 0xFF5B4A7A, PAPER = 0xFF2A2433, ROW = 18, LIST_Y = 46,
            LIST_X = 6, LIST_W = 170, SIDE_X = 182, SIDE_W = 192;

    public enum Tab { BOARD, CONTRACTS, UNMADE }

    /** A Hegemon killed: its name, strain, class, who killed it, and the day. */
    public record Unmade(String name, int strain, String kind, String party, long day) {}

    /**
     * What the book shows: the reader's Renown, the board (nearest first), their contracts and which one they track,
     * names for the targets (by offer key), the Unmade, and where they stand.
     */
    public record Data(int renown, List<Board.Offer> offers, List<Contract> contracts, String tracked, Map<String, String> names,
                       List<Unmade> unmade, String dim, double x, double z, String source) {}

    /** What a click asks of the server. */
    public record Action(Kind kind, String key, int mods) {
        public enum Kind { ACCEPT, ABANDON, TRACK }
    }

    private Data data;
    private Tab tab = Tab.BOARD;
    private int selected, scroll;
    private final Set<Modifier> mods = EnumSet.noneOf(Modifier.class);
    private int ticks;

    public LedgerView(Data data) {
        this.data = data;
    }

    public void update(Data d) {
        data = d;
        selected = Math.min(selected, Math.max(0, rows() - 1));
    }

    public Data data() {
        return data;
    }

    public void tab(Tab t) {
        tab = t;
        selected = 0;
        scroll = 0;
    }

    public Tab tab() {
        return tab;
    }

    public void select(int i) {
        selected = i;
    }

    public void tick() {
        ticks++;
    }

    private int rows() {
        return switch (tab) {
            case BOARD -> data.offers().size();
            case CONTRACTS -> data.contracts().size();
            case UNMADE -> data.unmade().size();
        };
    }

    private static int visible() {
        return (H - 8 - LIST_Y) / ROW;
    }

    public void scroll(int by) {
        scroll = Math.max(0, Math.min(Math.max(0, rows() - visible()), scroll + by));
    }

    // --- what things are called --------------------------------------------------------------------------------

    public static String kindKey(QuestKind k) {
        return "ledger.relicforge.kind." + k.key();
    }

    public static int colour(QuestKind k) {
        return switch (k) {
            case SURVEY -> 0xFF8FB8E0;
            case PURGE -> 0xFFE0A050;
            case CUT -> 0xFF6BE0C8;
            case DETHRONE -> 0xFFE0524D;
            case SEVER -> 0xFFB78BFF;
            case WITNESS -> 0xFFE8D25A;
            case UNMAKE -> 0xFF5FB0FF;
        };
    }

    private String name(Board.Offer o) {
        String n = data.names().get(o.key());
        return n != null ? "=" + n : "ledger.relicforge.target." + o.type().name().toLowerCase(java.util.Locale.ROOT);
    }

    /** "312 blocks NE", or "elsewhere" in another dimension. */
    public static String where(Board.Offer o, String dim, double x, double z) {
        if (!o.dim().equals(dim)) return "=" + "…";
        return "=" + (int) Math.round(o.distance(dim, x, z)) + " " + compass(o.x() - x, o.z() - z);
    }

    public static String compass(double dx, double dz) {
        if (Math.abs(dx) < 1 && Math.abs(dz) < 1) return "here";
        String[] n = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        double a = Math.atan2(-dx, dz); // 0 = south (+z), as Minecraft's yaw
        int i = (int) Math.round(a / (Math.PI / 4));
        return n[Math.floorMod(i, 8)];
    }

    private boolean locked(Board.Offer o) {
        return o.strain() > Renown.maxStrain(Renown.rank(data.renown()));
    }

    private boolean taken(Board.Offer o) {
        for (Contract c : data.contracts()) if (c.offer().key().equals(o.key())) return true;
        return false;
    }

    private boolean full() {
        return data.contracts().size() >= Renown.slots(Renown.rank(data.renown()));
    }

    // --- drawing ---------------------------------------------------------------------------------------------------

    public void draw(Canvas c, int ox, int oy, double mouseX, double mouseY, float partial) {
        int mx = (int) Math.floor(mouseX) - ox, my = (int) Math.floor(mouseY) - oy;
        c.fill(ox - 1, oy - 1, ox + W + 1, oy + H + 1, EDGE);
        c.fill(ox, oy, ox + W, oy + H, PANEL);
        // Title: the Ledger, where it was opened, and the reader's standing.
        drawSeal(c, ox + 14, oy + 11, ticks + partial);
        c.text("ledger.relicforge.title", ox + 28, oy + 8, Draw.EMBER);
        if (data.source() != null && !data.source().isEmpty())
            c.text(data.source(), ox + 30 + c.width("ledger.relicforge.title"), oy + 8, Draw.MUTED);
        int rank = Renown.rank(data.renown());
        String rk = "ledger.relicforge.rank." + Renown.RANKS[rank];
        int rw = c.width(rk);
        c.text(rk, ox + W - 8 - rw, oy + 5, Draw.WARN);
        int next = Renown.toNext(data.renown());
        double fill = next == 0 ? 1 : (data.renown() - Renown.AT[rank]) / (double) (Renown.AT[rank + 1] - Renown.AT[rank]);
        Draw.bar(c, ox + W - 8 - 70, oy + 15, 70, 3, fill, Draw.WARN);
        c.text("ledger.relicforge.renown", ox + W - 82 - c.width("ledger.relicforge.renown", data.renown()), oy + 12, Draw.MUTED, data.renown());
        c.fill(ox + 4, oy + 22, ox + W - 4, oy + 23, 0xFF3A3150);
        // Tabs.
        for (Tab t : Tab.values()) {
            int tx = ox + 6 + t.ordinal() * 82, ty = oy + 26;
            boolean on = t == tab, hover = !on && in(mx, my, tx - ox, 26, 80, 14);
            c.fill(tx, ty, tx + 80, ty + 14, on ? 0xFF3A3150 : hover ? 0xFF2A2433 : 0xFF221C2B);
            if (on) c.fill(tx, ty + 12, tx + 80, ty + 14, Draw.EMBER);
            String key = "ledger.relicforge.tab." + t.name().toLowerCase(java.util.Locale.ROOT);
            Object arg = t == Tab.CONTRACTS ? data.contracts().size() + "/" + Renown.slots(rank) : t == Tab.BOARD ? data.offers().size() : data.unmade().size();
            c.text(key, tx + 40 - c.width(key, arg) / 2, ty + 3, on ? Draw.WHITE : Draw.MUTED, arg);
        }
        c.fill(ox + LIST_X, oy + LIST_Y - 2, ox + LIST_X + LIST_W, oy + H - 6, PAPER);
        c.fill(ox + SIDE_X, oy + LIST_Y - 2, ox + SIDE_X + SIDE_W, oy + H - 6, PAPER);
        switch (tab) {
            case BOARD -> drawBoard(c, ox, oy, mx, my);
            case CONTRACTS -> drawContracts(c, ox, oy, mx, my);
            case UNMADE -> drawUnmade(c, ox, oy, mx, my);
        }
    }

    /** The Ledger's mark: a hex with a slow light going round it. */
    private static void drawSeal(Canvas c, int cx, int cy, float t) {
        for (int i = 0; i < 6; i++) {
            double a0 = Math.PI / 3 * i, a1 = Math.PI / 3 * (i + 1);
            Draw.line(c, cx + Math.cos(a0) * 7, cy + Math.sin(a0) * 7, cx + Math.cos(a1) * 7, cy + Math.sin(a1) * 7, Draw.EMBER, 1);
        }
        double a = t * 0.08;
        Draw.disc(c, cx + Math.cos(a) * 7, cy + Math.sin(a) * 7, 1.5, Draw.WHITE);
        Draw.disc(c, cx, cy, 2, 0xFF5FB0FF);
    }

    private void drawRowFrame(Canvas c, int ox, int oy, int i, int mx, int my) {
        int ry = oy + LIST_Y + (i - scroll) * ROW;
        boolean on = i == selected, hover = !on && in(mx, my, LIST_X, ry - oy, LIST_W, ROW - 1);
        if (on) c.fill(ox + LIST_X, ry, ox + LIST_X + LIST_W, ry + ROW - 1, 0xFF3A3150);
        else if (hover) c.fill(ox + LIST_X, ry, ox + LIST_X + LIST_W, ry + ROW - 1, 0xFF332B3E);
    }

    private void drawScroll(Canvas c, int ox, int oy) {
        int n = rows(), v = visible();
        if (n <= v) return;
        int h = H - 8 - LIST_Y, bar = Math.max(8, h * v / n), top = (h - bar) * scroll / Math.max(1, n - v);
        c.fill(ox + LIST_X + LIST_W - 2, oy + LIST_Y + top, ox + LIST_X + LIST_W, oy + LIST_Y + top + bar, EDGE);
    }

    private void drawBoard(Canvas c, int ox, int oy, int mx, int my) {
        List<Board.Offer> offers = data.offers();
        if (offers.isEmpty()) {
            c.paragraph("ledger.relicforge.board_empty", ox + LIST_X + 4, oy + LIST_Y + 2, LIST_W - 8, Draw.MUTED);
            c.paragraph("ledger.relicforge.board_empty_more", ox + SIDE_X + 6, oy + LIST_Y + 2, SIDE_W - 12, Draw.MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(offers.size(), scroll + visible()); i++) {
            Board.Offer o = offers.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + LIST_Y + (i - scroll) * ROW;
            boolean locked = locked(o);
            c.fill(ox + LIST_X + 2, ry + 2, ox + LIST_X + 5, ry + ROW - 3, locked ? 0xFF5B4A7A : colour(o.kind()));
            fit(c, kindKey(o.kind()), ox + LIST_X + 8, ry + 1, 78, locked ? Draw.MUTED : Draw.TEXT);
            String w = where(o, data.dim(), data.x(), data.z());
            c.scaled(w, ox + LIST_X + LIST_W - 4 - c.width(w) * 0.75f, ry + 2, 0.75f, Draw.MUTED);
            fit(c, name(o), ox + LIST_X + 8, ry + 9, LIST_W - 14, Draw.MUTED, 0.75f);
            if (taken(o)) c.scaled("ledger.relicforge.taken", ox + LIST_X + 90, ry + 2, 0.75f, Draw.GOOD);
        }
        drawScroll(c, ox, oy);
        Board.Offer o = offers.get(Math.min(selected, offers.size() - 1));
        int sx = ox + SIDE_X + 6, sy = oy + LIST_Y + 2, sw = SIDE_W - 12;
        c.text(kindKey(o.kind()), sx, sy, colour(o.kind()));
        // The arc: a dot per step, this one lit.
        for (int s = 1; s <= o.of(); s++) {
            int dx = sx + sw - (o.of() - s + 1) * 9;
            c.fill(dx, sy + 3, dx + 6, sy + 6, s == o.step() ? colour(o.kind()) : s < o.step() ? 0xFF6E6380 : 0xFF3A3150);
        }
        fit(c, name(o), sx, sy + 11, sw, Draw.TEXT);
        c.scaled("ledger.relicforge.facts", sx, sy + 22, 0.75f, Draw.MUTED, o.strain(), where(o, data.dim(), data.x(), data.z()).substring(1),
                o.step(), o.of());
        int h = c.paragraph("ledger.relicforge.desc." + o.kind().key(), sx, sy + 32, sw, Draw.TEXT);
        int y = sy + 34 + h;
        c.scaled("ledger.relicforge.goal." + o.kind().key(), sx, y, 0.75f, Draw.WARN, o.goal());
        y += 10;
        // Risks.
        c.scaled("ledger.relicforge.risks", sx, y, 0.75f, Draw.MUTED);
        y += 8;
        lastRiskTop = y - oy;
        for (Modifier m : Modifier.values()) {
            boolean on = mods.contains(m), hover = in(mx, my, sx - ox, y - oy, sw, 9);
            c.fill(sx, y + 1, sx + 7, y + 8, hover ? 0xFF6E6380 : EDGE);
            c.fill(sx + 1, y + 2, sx + 6, y + 7, on ? Draw.BAD : PAPER);
            c.scaled("ledger.relicforge.mod." + m.key(), sx + 10, y + 1, 0.75f, on ? Draw.TEXT : Draw.MUTED, Math.round((m.pay - 1) * 100));
            y += 9;
        }
        // Pay.
        Pay pay = Pay.of(o.kind(), o.strain(), o.goal(), mods);
        y += 2;
        c.scaled("ledger.relicforge.pay", sx, y, 0.75f, Draw.MUTED);
        y += 8;
        c.scaled("ledger.relicforge.pay_line", sx, y, 0.75f, Draw.GOOD, pay.renown(), pay.xp());
        y += 8;
        if (pay.relics() > 0 || pay.ichor() > 0) c.scaled("ledger.relicforge.pay_items", sx, y, 0.75f, Draw.GOOD, pay.relics(), pay.ichor());
        // Accept.
        String why = locked(o) ? "ledger.relicforge.needs_rank" : taken(o) ? "ledger.relicforge.already" : full() ? "ledger.relicforge.full" : null;
        int bx = sx, by = oy + H - 24, bw = sw;
        boolean hover = why == null && in(mx, my, bx - ox, by - oy, bw, 14);
        c.fill(bx, by, bx + bw, by + 14, why != null ? 0xFF241E2E : hover ? 0xFF6E5A30 : 0xFF4A3C22);
        if (why != null) {
            c.scaled(why, bx + 4, by + 4, 0.75f, Draw.MUTED, rankName(Renown.needed(o.strain())));
        } else {
            c.text("ledger.relicforge.accept", bx + bw / 2 - c.width("ledger.relicforge.accept") / 2, by + 3, Draw.EMBER);
        }
    }

    /** A rank's display name, for drawing inside another line (the canvas formats args as given). */
    private static String rankName(int r) {
        String n = Renown.RANKS[r];
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private void drawContracts(Canvas c, int ox, int oy, int mx, int my) {
        List<Contract> cs = data.contracts();
        if (cs.isEmpty()) {
            c.paragraph("ledger.relicforge.contracts_empty", ox + LIST_X + 4, oy + LIST_Y + 2, LIST_W - 8, Draw.MUTED);
            drawRanks(c, ox + SIDE_X + 6, oy + LIST_Y + 2);
            return;
        }
        for (int i = scroll; i < Math.min(cs.size(), scroll + visible()); i++) {
            Contract k = cs.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + LIST_Y + (i - scroll) * ROW;
            c.fill(ox + LIST_X + 2, ry + 2, ox + LIST_X + 5, ry + ROW - 3, colour(k.offer().kind()));
            fit(c, kindKey(k.offer().kind()), ox + LIST_X + 8, ry + 1, 100, Draw.TEXT);
            if (k.offer().key().equals(data.tracked())) c.scaled("ledger.relicforge.tracking", ox + LIST_X + 112, ry + 2, 0.75f, Draw.WARN);
            Draw.bar(c, ox + LIST_X + 8, ry + 12, LIST_W - 40, 3, k.progress() / (double) k.offer().goal(), colour(k.offer().kind()));
            c.scaled("=" + k.progress() + "/" + k.offer().goal(), ox + LIST_X + LIST_W - 28, ry + 10, 0.75f, Draw.MUTED);
        }
        drawScroll(c, ox, oy);
        Contract k = cs.get(Math.min(selected, cs.size() - 1));
        Board.Offer o = k.offer();
        int sx = ox + SIDE_X + 6, sy = oy + LIST_Y + 2, sw = SIDE_W - 12;
        c.text(kindKey(o.kind()), sx, sy, colour(o.kind()));
        fit(c, name(o), sx, sy + 11, sw, Draw.TEXT);
        c.scaled("ledger.relicforge.facts", sx, sy + 22, 0.75f, Draw.MUTED, o.strain(), where(o, data.dim(), data.x(), data.z()).substring(1),
                o.step(), o.of());
        int y = sy + 34;
        c.scaled("ledger.relicforge.goal." + o.kind().key(), sx, y, 0.75f, Draw.WARN, o.goal());
        y += 9;
        Draw.bar(c, sx, y, sw, 4, k.progress() / (double) o.goal(), colour(o.kind()));
        y += 8;
        for (Modifier m : k.modifiers()) {
            c.scaled("ledger.relicforge.mod." + m.key(), sx, y, 0.75f, Draw.BAD, Math.round((m.pay - 1) * 100));
            y += 8;
        }
        Pay pay = k.pay();
        c.scaled("ledger.relicforge.pay_line", sx, y + 2, 0.75f, Draw.GOOD, pay.renown(), pay.xp());
        if (pay.relics() > 0 || pay.ichor() > 0) c.scaled("ledger.relicforge.pay_items", sx, y + 10, 0.75f, Draw.GOOD, pay.relics(), pay.ichor());
        int by = oy + H - 24, half = (sw - 4) / 2;
        boolean th = in(mx, my, sx - ox, by - oy, half, 14), ah = in(mx, my, sx + half + 4 - ox, by - oy, half, 14);
        c.fill(sx, by, sx + half, by + 14, th ? 0xFF6E5A30 : 0xFF4A3C22);
        c.text("ledger.relicforge.track", sx + half / 2 - c.width("ledger.relicforge.track") / 2, by + 3, Draw.EMBER);
        c.fill(sx + half + 4, by, sx + sw, by + 14, ah ? 0xFF6A2A2A : 0xFF3E2222);
        c.text("ledger.relicforge.abandon", sx + half + 4 + half / 2 - c.width("ledger.relicforge.abandon") / 2, by + 3, Draw.BAD);
    }

    /** The ranks and what each opens. */
    private void drawRanks(Canvas c, int x, int y) {
        c.text("ledger.relicforge.ranks", x, y, Draw.EMBER);
        int r = Renown.rank(data.renown());
        for (int i = 0; i < Renown.AT.length; i++) {
            int yy = y + 13 + i * 11;
            int col = i == r ? Draw.WARN : i < r ? Draw.TEXT : Draw.MUTED;
            c.scaled("ledger.relicforge.rank." + Renown.RANKS[i], x, yy, 0.75f, col);
            String max = i == Renown.AT.length - 1 ? "=∞" : "=" + Renown.maxStrain(i);
            c.scaled("ledger.relicforge.rank_line", x + 56, yy, 0.75f, col, Renown.AT[i], max.substring(1), Renown.slots(i));
        }
    }

    private void drawUnmade(Canvas c, int ox, int oy, int mx, int my) {
        List<Unmade> us = data.unmade();
        c.paragraph("ledger.relicforge.unmade_intro", ox + SIDE_X + 6, oy + LIST_Y + 2, SIDE_W - 12, Draw.MUTED);
        if (us.isEmpty()) {
            c.paragraph("ledger.relicforge.unmade_empty", ox + LIST_X + 4, oy + LIST_Y + 2, LIST_W - 8, Draw.MUTED);
            return;
        }
        for (int i = scroll; i < Math.min(us.size(), scroll + visible()); i++) {
            Unmade u = us.get(i);
            drawRowFrame(c, ox, oy, i, mx, my);
            int ry = oy + LIST_Y + (i - scroll) * ROW;
            fit(c, "=" + u.name(), ox + LIST_X + 4, ry + 1, LIST_W - 8, 0xFF5FB0FF);
            c.scaled("ledger.relicforge.unmade_line", ox + LIST_X + 4, ry + 10, 0.75f, Draw.MUTED, u.strain(), u.kind(), u.day());
        }
        drawScroll(c, ox, oy);
        Unmade u = us.get(Math.min(selected, us.size() - 1));
        int sx = ox + SIDE_X + 6, sy = oy + LIST_Y + 50;
        fit(c, "=" + u.name(), sx, sy, SIDE_W - 12, 0xFF5FB0FF);
        c.scaled("ledger.relicforge.unmade_line", sx, sy + 12, 0.75f, Draw.TEXT, u.strain(), u.kind(), u.day());
        c.scaled("ledger.relicforge.unmade_party", sx, sy + 22, 0.75f, Draw.TEXT, u.party());
    }

    private static void fit(Canvas c, String key, int x, int y, int maxW, int colour) {
        fit(c, key, x, y, maxW, colour, 1f);
    }

    private static void fit(Canvas c, String key, int x, int y, int maxW, int colour, float scale) {
        float w = c.width(key) * scale;
        if (w <= maxW) {
            if (scale == 1f) c.text(key, x, y, colour);
            else c.scaled(key, x, y + 1, scale, colour);
            return;
        }
        c.tip(x, y - 2, maxW, 12, key);
        c.scaled(key, x, y + 1, Math.max(0.5f, maxW / (float) c.width(key)), colour);
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // --- clicks ----------------------------------------------------------------------------------------------------

    /** A click at (x, y) in book coordinates: switches tab or row, toggles a risk, or returns what to ask the server. */
    public Action click(int x, int y) {
        if (y >= 26 && y < 40) {
            for (Tab t : Tab.values()) if (in(x, y, 6 + t.ordinal() * 82, 26, 80, 14)) tab(t);
            return null;
        }
        if (in(x, y, LIST_X, LIST_Y, LIST_W, visible() * ROW)) {
            int i = scroll + (y - LIST_Y) / ROW;
            if (i < rows()) selected = i;
            return null;
        }
        int sx = SIDE_X + 6, sw = SIDE_W - 12, by = H - 24;
        if (tab == Tab.BOARD && !data.offers().isEmpty()) {
            Board.Offer o = data.offers().get(Math.min(selected, data.offers().size() - 1));
            // The risks' rows sit under the description: find them the way draw lays them out.
            int ry = lastRiskTop;
            for (Modifier m : Modifier.values()) {
                if (in(x, y, sx, ry, sw, 9)) {
                    if (!mods.remove(m)) mods.add(m);
                    return null;
                }
                ry += 9;
            }
            if (in(x, y, sx, by, sw, 14) && !locked(o) && !taken(o) && !full()) {
                Action a = new Action(Action.Kind.ACCEPT, o.key(), Modifier.bits(mods));
                mods.clear();
                return a;
            }
        }
        if (tab == Tab.CONTRACTS && !data.contracts().isEmpty()) {
            Contract k = data.contracts().get(Math.min(selected, data.contracts().size() - 1));
            int half = (sw - 4) / 2;
            if (in(x, y, sx, by, half, 14)) return new Action(Action.Kind.TRACK, k.offer().key(), 0);
            if (in(x, y, sx + half + 4, by, half, 14)) return new Action(Action.Kind.ABANDON, k.offer().key(), 0);
        }
        return null;
    }

    /** Where draw last put the first risk row (it follows the description, whose height the canvas measured). */
    private int lastRiskTop;

    public List<Modifier> risks() {
        return new ArrayList<>(mods);
    }
}
