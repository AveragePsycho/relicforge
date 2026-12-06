package com.jams.relicforge.client.secret;

import com.jams.relicforge.core.secret.Board;
import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.Word;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Secrets step 3: evidence cards and House Script glyphs drawn flat in the GUI, blocky like the rest of the mod. A card
 * is drawn the way it was seen (a page, a plate, a sketch, a stave, a patch of sky, a polaroid) with its glyphs, a smudge
 * where its clue hides a word, and, on a board, the inked words pencilled under the glyphs they've been worked out for.
 */
public final class CardArt {
    private CardArt() {}

    public static final int INK = 0xFF2A2420, CREAM = 0xFFE8DDBF, SMUDGE = 0x90706458, YELLOWED = 0xFFD8C27E;

    /** The steel plates of the lift dial and the seal panel: plate, rim, keys, brass stops, amber lamps. */
    public static final class Plate {
        private Plate() {}

        public static final int STEEL = 0xFF34373A, RIM = 0xFF1C1E20, KEY = 0xFF26282A, KEY_HOVER = 0xFF3E4246, INK = 0xFFD9CCA4;
        public static final int STRIP = 0xFF12100E, AMBER = 0xFFF2B648, DARK_LAMP = 0xFF3A2A18, BRASS = 0xFFC9A257, BRASS_LIT = 0xFFF0CF7E;
        public static final int STAMP = 0xFF8A7A55, LEVER = 0xFF8A6E3A;
    }

    /** The casebook: leather cover, cream pages, blue rules, the pinned-badge row. */
    public static final class Casebook {
        private Casebook() {}

        public static final int COVER = 0xFF4A3020, PAGE = 0xFFEDE4CC, GUTTER = 0xFFB8A888, RULE = 0x308090B0;
        public static final int EMPTY = 0xFF807060, FOLIO = 0xFFD8C8A8;
        public static final int PIN_BRASS = 0xFFC9A24A, PIN_BRASS_OLD = 0xFF7E6A44, PIN_ENAMEL = 0xFF2A2018, PIN_ENAMEL_OLD = 0xFF3A3328;
    }

    /** The incident board: frame and tabs, cork, pins and red string, index cards, the blueprint sheet and the drawer. */
    public static final class Cork {
        private Cork() {}

        public static final int RED = 0xFFB02424, BRASS = 0xFFD2A62C;
        public static final int FRAME = 0xFF5A3C24, BACK = 0xFF6E4A2E, TAB = 0xFFC89A62, TAB_IDLE = 0xFF8A6440, TAB_INK = 0xFF2A1C10, TAB_INK_IDLE = 0xFFE0C8A0;
        public static final int STRIP = 0xFF3E2A1A, STRIP_TITLE = 0xFFD8C8A8, STRIP_EMPTY = 0xFF9A8870;
        public static final int CORK = 0xFFB0804E, CORK_DARK = 0xFF8E6238, CORK_LIGHT = 0xFFC4945E, PIN_SHADOW = 0xA0302018;
        public static final int PIN_HOLE = 0xFF301010, CLIP = 0xFF2A1A0C, CLIP_DARK = 0xFF120A04, STRING_TAUT = 0xFFD02020, STRING = 0xFF9A2020;
        public static final int CARD = 0xFFEDE4CC, KEY_INKED = 0xFFD8CCB0, KEY_HOVER = 0xFFF8F0DC, KEY = 0xFFF2EAD4;
        public static final int BLUE_INK = 0xFF102040, PEN = 0xFF102860, GUESS = 0xFF706050, BLANK = 0xFFB0A090;
        public static final int NOTE_EDGE = 0xFF3A2614, NOTE = 0xFFF8F0DC, WORD_HOVER = 0xFFE8D8B0, WORD_CURRENT = 0xFFEADFC4, WORD_USED = 0xFFB8AA90, WORD = 0xFF3A2C1E;
        public static final int BLUEPRINT = 0xFF1E3A66, LINE_INKED = 0xFFE0ECFF, LINE = 0x90C8D8F0, LINE_SHADOW = 0xFF0C1830, ROOM = 0xFF24426F;
        public static final int TILE_INKED = 0x24E0ECFF, TILE = 0x20C8D8F0, LAMP_GLOW = 0x40FFD27A, LAMP_INKED = 0xFF3A4A68, LAMP = 0x60C8D8F0;
        public static final int BREACH = 0xFFD04A3A, DRAWER = 0xFF4A3220, DRAWER_TEXT = 0xFFB0A080;
    }

    /** Glyph {@code g} with its nodes {@code s} apart from (x, y), strokes {@code t} thick. */
    public static void glyph(GuiGraphics g, int glyph, int x, int y, int s, int t, int colour) {
        for (int[] k : HouseScript.strokes(glyph)) {
            int ax = x + k[0] * s, ay = y + k[1] * s, bx = x + k[2] * s, by = y + k[3] * s;
            g.fill(Math.min(ax, bx), Math.min(ay, by), Math.max(ax, bx) + t, Math.max(ay, by) + t, colour);
        }
    }

    /** Blends {@code a} toward {@code b} by {@code f}. */
    public static int mix(int a, int b, float f) {
        int r = (int) ((a >> 16 & 0xFF) * (1 - f) + (b >> 16 & 0xFF) * f), gg = (int) ((a >> 8 & 0xFF) * (1 - f) + (b >> 8 & 0xFF) * f);
        int bl = (int) ((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return a & 0xFF000000 | r << 16 | gg << 8 | bl;
    }

    private static int paper(Evidence.Kind k) {
        return switch (k) {
            case PAGE -> CREAM;
            case SIGN -> 0xFF2E2C28;
            case PLACE -> 0xFFC8D6AE;
            case SOUND -> 0xFFD3DFE8;
            case SKY -> 0xFF1D2338;
            case FACE -> 0xFFF2F0EA;
        };
    }

    private static int ink(Evidence.Kind k) {
        return switch (k) {
            case SIGN -> 0xFFE8DDB0;
            case SKY -> 0xFF7FE0E8;
            default -> INK;
        };
    }

    /**
     * Card {@code e} in the box (x, y, w, h). {@code roll}: the current secret (an older card is yellowed);
     * {@code board}: whose inked Key to pencil words from, or null.
     */
    public static void card(GuiGraphics g, Font font, Evidence e, int x, int y, int w, int h, int roll, Board board, boolean big) {
        boolean old = e.roll() != roll;
        int paper = paper(e.kind()), ink = ink(e.kind());
        if (old) {
            paper = mix(paper, YELLOWED, 0.55f);
            ink = mix(ink, 0xFF7A6440, 0.4f);
        }
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x50000000);   // shadow on the cork
        if (e.kind() == Evidence.Kind.FACE) {
            g.fill(x, y, x + w, y + h, paper);
            g.fill(x + 2, y + 2, x + w - 2, y + h - h / 4, old ? 0xFF7A6E58 : 0xFF5A5E66);
        } else {
            g.fill(x, y, x + w, y + h, paper);
        }
        if (e.kind() == Evidence.Kind.PAGE) for (int i = 0; i < w; i += 3) g.fill(x + i, y, x + i + 2, y + 1 + (i * 7 % 3 == 0 ? 1 : 0), 0xFFB8AC90);
        if (e.kind() == Evidence.Kind.SOUND) for (int i = 1; i <= 4; i++) g.fill(x + 2, y + i * h / 5, x + w - 2, y + i * h / 5 + 1, 0x60405060);
        if (e.kind() == Evidence.Kind.PLACE) for (int i = 0; i < 5; i++) g.fill(x + 3 + i * w / 6, y + h - 4 - (i * 5 % 4), x + 5 + i * w / 6, y + h - 2, 0xFF6E8A50);
        if (!e.firsthand()) for (int i = 0; i < w; i += 4) {   // secondhand: a dashed edge
            g.fill(x + i, y, x + i + 2, y + 1, 0xFF8A2A2A);
            g.fill(x + i, y + h - 1, x + i + 2, y + h, 0xFF8A2A2A);
        }
        int[] gl = e.glyphs();
        if (gl.length > 0) {
            // The glyphs in a row (two if they won't fit), each 3 nodes, a node's worth apart.
            int n = gl.length, rows = 1, per = n;
            int s = Math.max(1, Math.min((w - 6) / (per * 3), (h - 8) / 3));
            if (s < 2 && n > 3) {
                rows = 2;
                per = (n + 1) / 2;
                s = Math.max(1, Math.min((w - 6) / (per * 3), (h - 8) / 7));
            }
            int t = Math.max(1, s / 2), cell = s * 3;
            for (int i = 0; i < n; i++) {
                int row = i / per, col = i % per;
                int rowN = row == rows - 1 ? n - per * row : per;
                int gx = x + (w - rowN * cell + s) / 2 + col * cell, gy = y + (rows == 1 ? (h - 2 * s) / 2 - (big ? 4 : 1) : 3 + row * (2 * s + 6));
                if (gl[i] < 0) {
                    g.fill(gx - 1, gy - 1, gx + 2 * s + t + 1, gy + 2 * s + t + 1, SMUDGE);
                    continue;
                }
                glyph(g, gl[i], gx, gy, s, t, ink);
                Word known = board == null ? null : board.inkedWord(gl[i]);
                // A House Slip off the loom press (step 4 of "a working lab"): its word printed under the glyph, in ink.
                if (n == 1 && e.label().startsWith("slip:")) small(g, font, e.label().substring(5).toLowerCase(java.util.Locale.ROOT), gx + s, gy + 2 * s + t + 2, ink);
                else if (known != null && big) small(g, font, known.english(), gx + s, gy + 2 * s + t + 2, 0xFF5A5040);
            }
        } else {
            String label = label(e);
            if (big) g.drawCenteredString(font, label, x + w / 2, y + h / 2 - 4, ink);
            else small(g, font, label, x + w / 2, y + h / 2 - 2, ink);
        }
        if (e.stamp() >= 0) stamp(g, e.stamp(), x + w - (big ? 14 : 8), y + 2, big ? 2 : 1, mix(STAMP, paper, old ? 0.45f : 0.15f));
        if (big && !e.finder().isEmpty()) small(g, font, e.finder() + (e.firsthand() ? "" : " (" + Component.translatable("relicforge.secret.card.secondhand").getString() + ")"),
                x + w / 2, y + h - 6, mix(ink, paper, 0.35f));
    }

    /** Rubber-stamp red: a seal's mark on its clues' cards. */
    static final int STAMP = 0xFFA8332B;

    /**
     * Final review Q1 A: seal stamp {@code m} at (x, y), {@code s} pixels a cell, in a square rim, as a rubber stamp
     * leaves it ({@link com.jams.relicforge.core.secret.SealStamps}).
     */
    public static void stamp(GuiGraphics g, int m, int x, int y, int s, int colour) {
        int n = com.jams.relicforge.core.secret.SealStamps.SIZE, side = (n + 2) * s;
        g.fill(x, y, x + side, y + s, colour);
        g.fill(x, y + side - s, x + side, y + side, colour);
        g.fill(x, y, x + s, y + side, colour);
        g.fill(x + side - s, y, x + side, y + side, colour);
        for (int r = 0; r < n; r++)
            for (int c = 0; c < n; c++)
                if (com.jams.relicforge.core.secret.SealStamps.inked(m, c, r)) g.fill(x + (c + 1) * s, y + (r + 1) * s, x + (c + 2) * s, y + (r + 2) * s, colour);
    }

    /** What a card that isn't a clue says. */
    static String label(Evidence e) {
        String l = e.label();
        if (l.startsWith("torn_page:")) return Component.translatable("relicforge.secret.card.page", l.substring(10)).getString();
        if (l.startsWith("house_rule:")) return Component.translatable("relicforge.secret.card.house_rule." + l.substring(11)).getString();
        if (l.startsWith("plaque:")) return Component.translatable("relicforge.secret.card.plaque", l.substring(7).replace('_', ' ')).getString();
        return l;
    }

    /** Text at half size, centred on x. */
    public static void small(GuiGraphics g, Font font, String s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.5f, 0.5f, 1);
        g.drawString(font, s, -font.width(s) / 2, 0, colour, false);
        g.pose().popPose();
    }

    /** A sticky note in the box. */
    public static void note(GuiGraphics g, Font font, Board.Pin p, int x, int y, int w, int h, boolean big) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x50000000);
        g.fill(x, y, x + w, y + h, 0xFFF4E37A);
        g.fill(x, y, x + w, y + 2, 0xFFE6D060);
        if (!big) {
            small(g, font, p.note.length() > 10 ? p.note.substring(0, 9) + "…" : p.note, x + w / 2, y + h / 2 - 2, 0xFF403820);
            return;
        }
        int ly = y + 4;
        for (var line : font.split(Component.literal(p.note), w - 6)) {
            g.drawString(font, line, x + 3, ly, 0xFF403820, false);
            ly += 9;
        }
        small(g, font, p.by, x + w / 2, y + h - 6, 0xFF806830);
    }
}
