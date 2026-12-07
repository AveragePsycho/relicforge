package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Visual;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Stroke;

import java.util.List;

/**
 * Every shipped rune, by clause: When, Who, What, How. Hovering one shows how it's drawn, carved into a
 * patch of stone, with a dot where the stroke starts. Shapes are the shipped runes' (RuneTableTest keeps
 * them in step with data/relicforge/relicforge/rune).
 */
public final class RuneTable implements Visual {
    private static final String[] CLAUSES = {"when", "who", "what", "how"};
    private static final int[] COLOURS = {Draw.WARN, Draw.ICE, Draw.EMBER, Draw.GOOD};
    /** Rune id and shape, by clause, in reading order. */
    public static final String[][][] RUNES = {
            {{"ward", "qaq"}, {"far_ward", "qaqw"}, {"tripwire", "ww"}, {"pressure", "aa"}, {"sight", "wqw"}, {"pulse", "qqqqq"},
                    {"hearing", "wdw"}, {"struck", "eae"}, {"powered", "wwqa"}, {"stocked", "qwwq"}, {"ripe", "aqwqa"}, {"and", "a"},
                    {"not", "q"}, {"wounded", "dqdq"}, {"casting", "wqqw"}, {"burning", "eqwqe"}, {"blow", "dwe"}},
            {{"enemies", "dad"}, {"monsters", "dwd"}, {"players", "qqa"}, {"animals", "awe"}, {"undead", "dqd"}, {"items", "wwew"},
                    {"nearest", "w"}, {"weakest", "ea"}, {"strongest", "qd"}, {"all", "aqa"}},
            {{"emit", "qwq"}, {"bolt", "wwqww"}, {"spike", "adaa"}, {"sustain", "wwqqqww"}, {"snare", "eqe"}, {"slow", "qeeq"}, {"pull", "waa"}, {"push", "wdd"},
                    {"signal", "awaw"}, {"pulse_out", "wwe"}, {"latch", "wwaw"}, {"shove", "awwa"}, {"ferry", "qwwwq"},
                    {"harvest", "aeaea"}, {"sow", "eaeqe"}, {"craft", "adada"}, {"kindle", "qqqq"}, {"dose", "qeqe"}, {"mend", "wqwq"},
                    {"harden", "deed"}, {"surge", "wewe"}},
            {{"amplify", "wawaw"}, {"repeat", "qq"}, {"delay", "eww"}, {"fork", "aw"}, {"lead", "wwqq"}, {"widen", "dwa"},
                    {"extend", "qwe"}, {"quicken", "ewq"}, {"hidden", "dwdw"}, {"every", "qaqd"}, {"muffle", "qeew"}}};
    /**
     * The Runeworks runes (core.rune.works) on one page (rf377 folded the second page in): modules in the order
     * the shape pages show them, then the ports and grooves that move things between them.
     */
    public static final String[][][] WORKS = {
            {{"measure", "eweq"}},
            {{"filter", "dwqwd"}, {"appraise", "dwqqwd"}, {"cull", "ewaawe"}},
            {{"crush", "dwdwd"}, {"wash", "eqeqe"}, {"sift", "wawwa"}, {"kiln", "qwqwq"}, {"cistern", "awwwa"}, {"anchor", "adwwda"},
                    {"mill", "eweqe"}, {"press", "ddwdd"}, {"mould", "qwwqw"}, {"chill", "eaee"}, {"still", "wqwqw"}, {"cauldron", "awdwa"},
                    {"etcher", "dqwqd"}, {"reliquary", "awqwa"}, {"bore", "dwdwwd"}, {"reaper", "eqwqeq"}, {"concord", "aqwwqa"},
                    {"intake", "wwaa"}, {"outflow", "wwdd"}, {"gather", "wwee"}, {"channel", "www"}, {"trough", "wwwww"}, {"conduit", "wwww"}},
            {{"split", "wdaw"}, {"overflow", "qwqe"}}};
    /** The Plenum Tap's rune, on a page written in once the reader has stood on a Main. */
    public static final String[][][] TAP = {{}, {}, {{"tap", "qdwdq"}}, {}};
    /** The Tender's keystone (design automation/writ-language), on its own page. */
    public static final String[][][] TENDER = {{}, {}, {{"tender", "eqaqe"}}, {}};
    /** The Ticker's keystone (Jams 2026-10-27), on its own page. */
    public static final String[][][] TICKER = {{}, {}, {{"ticker", "wqeqw"}}, {}};
    /** The Mana Governor (Create integration), shown only with Create installed. */
    public static final String[][][] GOVERNOR = {{}, {}, {{"governor", "wweeww"}}, {}};
    /** The Conservator's keystone (Vault dungeons step 2), on its own page. */
    public static final String[][][] CONSERVATOR = {{}, {}, {{"conservator", "qwdwq"}}, {}};
    /** The grand works' runes (rf401), on a page that waits until the reader has built half the ordinary modules. */
    public static final String[][][] GRAND = {{}, {}, {{"gatehouse", "wqwwqw"}, {"lodestar", "eqwweq"}, {"orrery", "qeqqeq"}, {"wellspring", "wqeeqw"}, {"reactor", "eqeqwe"}, {"spire", "wewqww"}, {"aegis", "qwqqwq"}, {"quickening", "wqqwee"}, {"garden", "eweqww"}, {"demesne", "qwewqe"}, {"choir", "ewqqwe"}, {"breach", "wqewqe"}, {"apotheosis", "qewwqe"}, {"witness", "eqqweq"}}, {}};
    private final String[][][] table;

    public RuneTable() {
        this(RUNES);
    }

    public RuneTable(String[][][] table) {
        this.table = table;
    }

    private static final float ROW = 6.2f, TEXT = 0.6f;
    private static final int CARD_W = 72, CARD_H = 70;
    /** A clause with more runes than this splits into side-by-side runs, its column wider to match (rf377). */
    private static final int RUN = 15;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        // Each clause's width is shared out by how many runs its list needs, so long lists stay readable.
        int[] runs = new int[4];
        int units = 0, longest = 1;
        for (int i = 0; i < 4; i++) {
            runs[i] = Math.max(1, (table[i].length + RUN - 1) / RUN);
            units += runs[i];
            longest = Math.max(longest, (table[i].length + runs[i] - 1) / runs[i]);
        }
        int unit = w / units;
        float row = Math.min(ROW, (h - 17f - TEXT * 8) / Math.max(1, longest - 1));
        int hoverX = 0, hoverY = 0, cx = x + 4;
        String[] hoverRune = null;
        int hoverColour = 0;
        for (int i = 0; i < 4; i++) {
            int colW = unit * runs[i], perRun = (table[i].length + runs[i] - 1) / runs[i];
            c.text("guide.relicforge.ui.rune." + CLAUSES[i], cx, y + 2, COLOURS[i]);
            c.fill(cx, y + 12, cx + colW - 8, y + 13, Draw.FRAME);
            for (int k = 0; k < table[i].length; k++) {
                String key = "rune.relicforge.name." + table[i][k][0];
                int rx = cx + (k / Math.max(1, perRun)) * unit;
                float ry = y + 16 + (k % Math.max(1, perRun)) * row;
                boolean over = c.hovering(rx - 1, (int) ry - 1, unit - 6, (int) Math.ceil(row));
                if (over) {
                    hoverRune = table[i][k];
                    hoverColour = COLOURS[i];
                    boolean right = rx + unit / 2 < x + w / 2;
                    hoverX = right ? rx + unit - 6 : rx - CARD_W - 2;
                    hoverY = (int) ry;
                    c.fill(rx - 2, (int) ry - 1, rx + unit - 8, (int) (ry + row - 1), Draw.alpha(COLOURS[i], 0.25));
                }
                c.scaled(key, rx, ry, TEXT, over ? COLOURS[i] : Draw.TEXT);
            }
            cx += colW;
        }
        if (hoverRune != null) {
            int cardX = Math.max(x, Math.min(x + w - CARD_W, hoverX));
            int cardY = Math.max(y, Math.min(y + h - CARD_H, hoverY - CARD_H / 2));
            card(c, cardX, cardY, hoverRune, hoverColour);
        }
    }

    /** The rune carved into a patch of stone, its name above. */
    private static void card(Canvas c, int x, int y, String[] rune, int colour) {
        Draw.box(c, x, y, CARD_W, CARD_H, Draw.DEEP, colour);
        c.scaled("rune.relicforge.name." + rune[0], x + 4, y + 3, 0.7f, colour);
        int sx = x + 4, sy = y + 12, sw = CARD_W - 8, sh = CARD_H - 16;
        int cell = 6;
        for (int i = 0; i * cell < sw; i++) {
            for (int j = 0; j * cell < sh; j++) {
                int n = (int) ((i * 73 + j * 151 + rune[0].hashCode()) * 2654435761L >>> 28) & 15;
                int g = 0x6A + n * 2;
                c.fill(sx + i * cell, sy + j * cell, Math.min(sx + sw, sx + (i + 1) * cell), Math.min(sy + sh, sy + (j + 1) * cell),
                        0xFF000000 | g << 16 | g << 8 | g);
            }
        }
        List<Hex> pts = Stroke.draw(rune[1], new Hex(0, 0), 0).points();
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (Hex p : pts) {
            double[] s = p.screen(1);
            minX = Math.min(minX, s[0]);
            maxX = Math.max(maxX, s[0]);
            minY = Math.min(minY, s[1]);
            maxY = Math.max(maxY, s[1]);
        }
        double step = Math.min(14, Math.min((sw - 12) / Math.max(1e-6, maxX - minX), (sh - 12) / Math.max(1e-6, maxY - minY)));
        double ox = sx + sw / 2.0 - (minX + maxX) / 2 * step, oy = sy + sh / 2.0 - (minY + maxY) / 2 * step;
        // The lattice around it, faintly, so the turns read.
        int reach = (int) Math.ceil(Math.max(sw, sh) / step) + 2;
        for (int q = -reach; q <= reach; q++) {
            for (int r = -reach; r <= reach; r++) {
                double[] s = new Hex(q, r).screen(step);
                int dx = (int) (ox + s[0]), dy = (int) (oy + s[1]);
                if (dx > sx + 1 && dx < sx + sw - 2 && dy > sy + 1 && dy < sy + sh - 2) c.fill(dx, dy, dx + 1, dy + 1, 0x60F0EAD8);
            }
        }
        for (int k = 0; k + 1 < pts.size(); k++) {
            double[] a = pts.get(k).screen(step), b = pts.get(k + 1).screen(step);
            Draw.line(c, ox + a[0], oy + a[1] + 1, ox + b[0], oy + b[1] + 1, 0xFFB4B0A8, 2);
        }
        for (int k = 0; k + 1 < pts.size(); k++) {
            double[] a = pts.get(k).screen(step), b = pts.get(k + 1).screen(step);
            Draw.line(c, ox + a[0], oy + a[1], ox + b[0], oy + b[1], 0xFF2C2A28, 2);
        }
        double[] start = pts.get(0).screen(step);
        Draw.disc(c, ox + start[0], oy + start[1], 2.2, Draw.GOOD);
    }
}
