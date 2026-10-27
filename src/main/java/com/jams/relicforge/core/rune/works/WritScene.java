package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;

import java.util.ArrayList;
import java.util.List;

/**
 * A writ-language writ as the world draws it (design automation/writ-language, the in-game look): its cells, each with how it
 * read last cycle and its cartouche's look, and the quill's last path, all in wall units (blocks from the anchor block's
 * top-left corner, u across, v down). The server encodes it (rune.WritService.encodedLang), the client and the offline
 * writ preview (tools/writ_preview) decode it, so both draw the same writ. Pure.
 */
public final class WritScene {
    private WritScene() {}

    /** How far in from a cell's edge its glyph is cut (of the cell's width); a great glyph's half that. */
    public static final double CELL_INSET = 0.2;

    /**
     * One cell: where it is, how it read ({@link Writs#LIT} and the rest, without {@link Writs#GREAT}), its cartouche's look
     * (WritPage.look: s seal, v verb, m mark, n numeral, x scratch, d one the frame can't read), whether it's a great glyph
     * (drawn across its whole block face, its cell the face's top-left), and its stroke.
     */
    public record Cell(int col, int row, int mark, char look, boolean great, Stroke stroke) {
        /** Its square's top-left corner on the wall: u, v. */
        public double[] corner() {
            int per = WritGrid.PER_BLOCK;
            return great ? new double[] {Math.floorDiv(col, per), Math.floorDiv(row, per)} : new double[] {col / (double) per, row / (double) per};
        }

        /** Its square's side, in blocks. */
        public double span() {
            return great ? 1 : 1.0 / WritGrid.PER_BLOCK;
        }

        public double[] centre() {
            double[] c = corner();
            return new double[] {c[0] + span() / 2, c[1] + span() / 2};
        }

        /** Its glyph's dots on the wall, grown to fill the cell's middle (WritPage.fit). */
        public List<double[]> dots() {
            double[] c = corner(), fit = WritPage.fit(stroke, great ? CELL_INSET / 2 : CELL_INSET);
            double span = span();
            List<double[]> out = new ArrayList<>();
            for (Hex h : stroke.points()) {
                double[] uv = Slate.uv(h);
                out.add(new double[] {c[0] + (fit[0] + uv[0] * fit[2]) * span, c[1] + (fit[1] + uv[1] * fit[2]) * span});
            }
            return out;
        }

        /** Whether the quill went through it last cycle (or it glows with heat). */
        public boolean lit() {
            return mark == Writs.LIT || mark == Writs.HOT || mark == Writs.GUTTER;
        }
    }

    /**
     * A beat of the quill's last path: the middle of the cell it stood on (wall u, v), its flask's grade (-1 none), how far
     * it had cooled, what happened there (the step's note: "took", "gave", "worked", "gate", "rang"...; null for nothing),
     * and the item in hand after it (null for none).
     */
    public record Beat(double u, double v, int grade, double cool, String note, String item) {
        public Beat(double u, double v, int grade, double cool, String item) {
            this(u, v, grade, cool, null, item);
        }

        public Beat(double u, double v, int grade, double cool) {
            this(u, v, grade, cool, null, null);
        }

        /** Whether the quill steps from this beat to {@code next} along the wall (not a Gate's hop or a folio's call). */
        public boolean stepsTo(Beat next) {
            return stepsTo(next, 1);
        }

        /** {@link #stepsTo}, a step up to {@code reach} cells in a straight line (a lightning writ leaps two). */
        public boolean stepsTo(Beat next, int reach) {
            double du = Math.abs(next.u - u), dv = Math.abs(next.v - v), cell = 1.0 / WritGrid.PER_BLOCK;
            if (du > 1e-6 && dv > 1e-6) return false;
            double cells = (du + dv) / cell;
            return cells > 0.5 && cells < reach + 0.5 && Math.abs(cells - Math.round(cells)) < 1e-6;
        }
    }

    /** A cell as the server sends it: "col:row:mark:look:stroke", {@code mark} with {@link Writs#GREAT} for a great glyph. */
    public static String encode(int col, int row, int mark, char look, Stroke st) {
        return col + ":" + row + ":" + mark + ":" + look + ":" + st.encode();
    }

    /** A beat as the server sends it: "col:row:grade:cooled%:note:item", the note and item left empty when there's none. */
    public static String encode(int col, int row, int grade, double cool, String note, String item) {
        String n = note == null || !note.matches("[a-z_]+") ? "" : note, i = item == null || item.contains(";") || item.contains("|") ? "" : item;
        return col + ":" + row + ":" + grade + ":" + Math.round(cool * 100) + ":" + n + ":" + i;
    }

    public static String encode(int col, int row, int grade, double cool) {
        return encode(col, row, grade, cool, null, null);
    }

    /** The cells of an encoded writ ("|" between), any that won't read left out. */
    public static List<Cell> cells(String encoded) {
        List<Cell> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return out;
        for (String one : encoded.split("\\|")) {
            String[] q = one.split(":", 5);
            if (q.length < 5 || q[3].length() != 1) continue;
            int c, r, mark;
            try {
                c = Integer.parseInt(q[0]);
                r = Integer.parseInt(q[1]);
                mark = Integer.parseInt(q[2]);
            } catch (NumberFormatException e) {
                continue;
            }
            Stroke st = Stroke.decode(q[4], WritPanel.LINE_CHARS);
            if (st == null || st.points().isEmpty()) continue;
            out.add(new Cell(c, r, mark & (Writs.GREAT - 1), q[3].charAt(0), (mark & Writs.GREAT) != 0, st));
        }
        return out;
    }

    /** The quill's last path (";" between beats). */
    public static List<Beat> path(String encoded) {
        List<Beat> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return out;
        double per = WritGrid.PER_BLOCK;
        for (String one : encoded.split(";")) {
            String[] q = one.split(":", 6);
            if (q.length < 2) continue;
            try {
                out.add(new Beat((Integer.parseInt(q[0]) + 0.5) / per, (Integer.parseInt(q[1]) + 0.5) / per,
                        q.length >= 4 ? Integer.parseInt(q[2]) : -1, q.length >= 4 ? Integer.parseInt(q[3]) / 100.0 : 0,
                        q.length >= 5 && !q[4].isEmpty() ? q[4] : null, q.length >= 6 && !q[5].isEmpty() ? q[5] : null));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /** Where wall point (u, v) of a writ on face {@code face} ("north" and so on) lies, from its anchor block's corner. */
    public static double[] world(String face, double u, double v) {
        // The wall's blocks step the same way its face's own u and v run (WritLattice.axes), so one face's mapping spans the wall.
        return Slate.point(face, u, v);
    }
}
