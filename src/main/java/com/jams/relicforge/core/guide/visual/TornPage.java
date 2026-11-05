package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * A page someone tore out of the guide and someone else tucked back in: damp, yellowed, a ragged edge, a few
 * pencilled lines (one crossed out), a water stain. Nothing on it says where it's from, only that whoever wrote
 * it had been somewhere with a hum. Now and then the whole page dips, as if the light it's read by flickered.
 * rf158: a few more of them, in other hands, about the places further in ({@link #deeper()}, {@link #shops()},
 * {@link #copies()}). rf292: and a staff notice torn off a corkboard in there, typed, in the building's own voice: its
 * Department Heads ({@link #staff()}, {@link #staffMore()}). rf373 (Abyss step 6): someone who went down the drain
 * ({@link #abyss()}), and the reservoir's own notice ({@link #reservoir()}). rf473: someone who stayed too long
 * ({@link #overtime()}).
 */
public final class TornPage extends Anim {
    private static final int PAPER = 0xFFD8C98E, PAPER_DARK = 0xFFB8A66A, STAIN = 0x30705A20, PENCIL = 0xFF4A4338,
            FAINT = 0xFF8A7E5E, TYPED = 0xFF2A2620;
    private final String[] lines;
    /** How far each line is indented and tilted (its drop over the line), for a hand that wasn't steady. */
    private final int[] indent, drop;
    /** The line crossed out (-1 for none). */
    private final int crossed;
    /** Typed rather than pencilled (rf292): square, in ink, its first line a heading ruled off from the rest. */
    private final boolean typed;

    public TornPage() {
        this(new String[] {"hum", "carpet", "doors", "stairs", "still"}, new int[] {6, 14, 4, 10, 8}, new int[] {1, 0, 2, 1, 0}, 3);
    }

    private TornPage(String[] lines, int[] indent, int[] drop, int crossed) {
        this(lines, indent, drop, crossed, false);
    }

    private TornPage(String[] lines, int[] indent, int[] drop, int crossed, boolean typed) {
        this.lines = lines;
        this.indent = indent;
        this.drop = drop;
        this.crossed = crossed;
        this.typed = typed;
    }

    /** A staff notice from in there (rf292): the Department Heads of the first four levels, as the building puts it. */
    public static TornPage staff() {
        return new TornPage(new String[] {"staff_header", "staff_custodian", "staff_attendant", "staff_foreman", "staff_lifeguard"},
                new int[] {4, 4, 4, 4, 4}, new int[5], -1, true);
    }

    /** The notice's other half: the four further in. */
    public static TornPage staffMore() {
        return new TornPage(new String[] {"staff_header_more", "staff_floorwalker", "staff_night_manager", "staff_principal", "staff_archivist"},
                new int[] {4, 4, 4, 4, 4}, new int[5], -1, true);
    }

    /** Someone who went down the drain in the deep end (rf373): where the Lobby's leaks come from, and the loop. */
    public static TornPage abyss() {
        return new TornPage(new String[] {"abyss_carpet", "abyss_drain", "abyss_bottom", "abyss_lamp", "abyss_exit"},
                new int[] {7, 4, 10, 6, 13}, new int[] {1, 0, 2, 1, 0}, -1);
    }

    /** The reservoir's notice (rf373), the Abyss as the building puts it. Its one name, the Leviathan, is ticked too. */
    public static TornPage reservoir() {
        return new TornPage(new String[] {"reservoir_header", "reservoir_flow", "reservoir_sunken", "reservoir_leviathan", "reservoir_stop"},
                new int[] {4, 4, 4, 4, 4}, new int[5], -1, true);
    }

    /**
     * Withheld Index (Q12 A): a suite's index card, typed in the building's voice, written in once the world files it.
     * Its lines are {@code filed_<suite>_header} and {@code _1} to {@code _4}.
     */
    public static TornPage filed(String suite) {
        String k = "filed_" + suite;
        return new TornPage(new String[] {k + "_header", k + "_1", k + "_2", k + "_3", k + "_4"}, new int[] {4, 4, 4, 4, 4}, new int[5], -1, true);
    }

    /** Someone who found the doors that aren't locked. */
    public static TornPage deeper() {
        return new TornPage(new String[] {"deeper_doors", "deeper_cars", "deeper_heat", "deeper_water", "deeper_back"},
                new int[] {4, 9, 6, 12, 5}, new int[] {0, 1, 1, 0, 2}, 4);
    }

    /** Someone who went shopping, and stayed somewhere, and went back to school. */
    public static TornPage shops() {
        return new TornPage(new String[] {"shops_music", "shops_rooms", "shops_bell", "shops_books", "shops_lift"},
                new int[] {8, 3, 11, 6, 9}, new int[] {1, 2, 0, 1, 0}, 1);
    }

    /** Someone who stayed in there too long (rf473), on the back of a timesheet: the place's Overtime, never named. */
    public static TornPage overtime() {
        return new TornPage(new String[] {"overtime_long", "overtime_lights", "overtime_more", "overtime_face", "overtime_paid"},
                new int[] {6, 10, 4, 12, 7}, new int[] {1, 0, 2, 0, 1}, 3);
    }

    /** Backrooms PvP (P11A): the only place that says other players are a danger in there, and that's on a noticeboard. */
    public static TornPage colleagues() {
        return new TornPage(new String[] {"colleagues_others", "colleagues_friends", "colleagues_not", "colleagues_new", "colleagues_red"},
                new int[] {4, 9, 6, 11, 5}, new int[] {0, 1, 2, 0, 1}, 1);
    }

    /**
     * Final review 4: the nudge toward the building's own script, in the voice of the other loose pages (Jams
     * 2026-11-03: plain things someone noticed, not advice): marks under the signs, the buttonless lift, a wait.
     */
    public static TornPage signs() {
        return new TornPage(new String[] {"signs_numbers", "signs_clocks", "signs_decoration", "signs_lift", "signs_wait"},
                new int[] {6, 11, 4, 9, 7}, new int[] {1, 0, 2, 0, 1}, 2);   // "it's just decoration", struck out
    }

    /** Final review 4: once a first clue is in the Casebook, that no one page says all of it. */
    public static TornPage halves() {
        return new TornPage(new String[] {"halves_twice", "halves_side", "halves_pinned", "halves_third", "halves_guessed"},
                new int[] {5, 10, 7, 3, 12}, new int[] {0, 2, 1, 1, 0}, -1);
    }

    /** Someone who found their own house in there. */
    public static TornPage copies() {
        return new TornPage(new String[] {"copies_house", "copies_learns", "copies_move", "copies_hill", "copies_mine"},
                new int[] {5, 12, 7, 3, 10}, new int[] {2, 0, 1, 1, 0}, -1);
    }

    /** Line indents, tilts and the crossed-out line of each Encroachment page. */
    private static final int[][] ENCROACH_INDENT = {{5, 11, 4, 9, 7}, {8, 4, 12, 6, 3}, {4, 10, 6, 13, 8}, {7, 3, 9, 5, 12}, {6, 12, 4, 8, 10}};
    private static final int[][] ENCROACH_DROP = {{1, 0, 2, 0, 1}, {0, 2, 1, 1, 0}, {2, 1, 0, 1, 2}, {1, 1, 0, 2, 0}, {0, 1, 2, 0, 1}};
    private static final int[] ENCROACH_CROSSED = {4, -1, 2, -1, 3};

    /**
     * Mid-game E1: the Encroachment set, page {@code n} of five, in the first loose page's hand: the Hives coming, the
     * Holds dug under them, the threads in the sky, the walkers under them, and where they go.
     */
    public static TornPage encroachment(int n) {
        int i = com.jams.relicforge.core.blight.TornPageSet.clamp(n) - 1;
        String[] lines = new String[5];
        for (int l = 0; l < 5; l++) lines[l] = "encroach_" + (i + 1) + "_" + (l + 1);
        return new TornPage(lines, ENCROACH_INDENT[i], ENCROACH_DROP[i], ENCROACH_CROSSED[i]);
    }

    /** A staff memo from a Backrooms floor (audit D, core.backrooms.Scavenging): its heading, then four lines. */
    public static TornPage memo(String id) {
        String[] lines = new String[5];
        for (int l = 0; l < 5; l++) lines[l] = "memo_" + id + "_" + (l + 1);
        return new TornPage(lines, new int[] {4, 8, 8, 8, 8}, new int[5], -1);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int px = x + 34, py = y + 6, pw = w - 68, ph = h - 12;
        // The page, its torn top edge and a dog-eared corner.
        c.fill(px + 3, py + 4, px + pw + 3, py + ph + 3, 0x50000000);
        c.fill(px, py + 4, px + pw, py + ph, PAPER);
        for (int i = 0; i < pw; i += 3) {
            int bite = (int) (Math.abs(Math.sin(i * 0.9) * 3 + Math.sin(i * 0.23) * 2));
            c.fill(px + i, py + bite, px + Math.min(pw, i + 3), py + 4, PAPER);
        }
        for (int i = 0; i < 10; i++) c.fill(px + pw - 10 + i, py + ph - 10 + (9 - i), px + pw, py + ph - 9 + (9 - i), Draw.STAGE);
        for (int i = 0; i < 10; i++) c.fill(px + pw - 10 + i, py + ph - 10 + (9 - i), px + pw - 10 + i + 1, py + ph, PAPER_DARK);
        // A water stain bleeding in from the left, and faint ruled lines.
        for (int r = 0; r < 4; r++) Draw.disc(c, px + 18 + r * 3, py + ph - 26 + r, 16 - r * 3, STAIN);
        for (int ly = py + 16; ly < py + ph - 6; ly += 15) c.fill(px + 6, ly + 10, px + pw - 6, ly + 11, 0x28506080);
        // The pencilled lines (a typed notice's all at one size, the size its longest entry fits at).
        float typeSize = 1;
        if (typed) {
            for (int i = 1; i < lines.length; i++)
                typeSize = Math.min(typeSize, (pw - 16 - indent[i]) / (float) c.width("guide.relicforge.ui.torn." + lines[i]));
        }
        for (int i = 0; i < lines.length; i++) {
            int lx = px + indent[i], ly = py + 14 + i * 15;
            String key = "guide.relicforge.ui.torn." + lines[i];
            int lw = c.width(key);
            float fit = Math.min(1, (pw - 10 - (typed ? 6 : 0) - indent[i]) / (float) lw);
            if (typed && i > 0) fit = typeSize;
            int ink = typed ? TYPED : i == crossed ? FAINT : PENCIL;
            c.scaled(key, lx, ly + drop[i] * 0.5f, fit, ink);
            if (i == crossed) c.fill(lx - 1, ly + 4, lx + (int) (lw * fit) + 1, ly + 5, PENCIL);
            // A typed notice rules its heading off twice, and someone has pencil-ticked every name under it.
            if (typed && i == 0) {
                c.fill(px + 4, ly + 10, px + pw - 4, ly + 11, TYPED);
                c.fill(px + 4, ly + 12, px + pw - 4, ly + 13, TYPED);
            } else if (typed) c.fill(px + pw - 9, ly + 2, px + pw - 6, ly + 5, PENCIL);
        }
        // The light it's read by flickers, rarely.
        float k = t % 97;
        if (k < 3 || (k > 5 && k < 6)) c.fill(x, y, x + w, y + h, 0x70000000);
    }
}
