package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Withheld Index cornerstones' relic panel pages: the Rigging Plot, the Lost Property shelf, the Pipe Plan, Figures,
 * the Dive Log, the Plating Sheet and the Index of Rooms. Each is built here from plain values (pure, cheap: a panel is
 * rebuilt a few times a second while open); its suite's service reads the world into them and carries out the presses.
 */
public final class WithheldPages {
    private WithheldPages() {}

    public static final int ROPE = 0xC9A26B, MUTED = 0x8A8070, GOOD = 0x7FD6A0, HOT = 0xFF8A6B, BRASS = 0xD8B45A, WATER = 0x6FB4E0,
            INK = 0xE8DDB5, STEEL = 0xA8B0B8;

    // --- a schematic, drawn in pips -----------------------------------------------------------------------------------

    /** A top-down schematic: lines (x1, z1, x2, z2, rgb) and marks (x, z, rgb) fitted into a grid of w by h pips. */
    public static Widget schematic(List<double[]> lines, List<double[]> marks, int w, int h) {
        int[][] cell = raster(lines, marks, w, h);
        List<Widget> rows = new ArrayList<>();
        for (int r = 0; r < h; r++) {
            Widget[] row = new Widget[w];
            for (int c = 0; c < w; c++) row[c] = Widgets.pips(1, cell[r][c] != 0 ? 1 : 0, cell[r][c] != 0 ? cell[r][c] : 0x2A2620);
            rows.add(Widgets.row(row).with("gap", 1));
        }
        return Widgets.column(rows).with("gap", 1);
    }

    /** The schematic's grid of colours (0 empty), rows north to south; lines first, marks over them. */
    public static int[][] raster(List<double[]> lines, List<double[]> marks, int w, int h) {
        int[][] cell = new int[h][w];
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (double[] l : lines) {
            minX = Math.min(minX, Math.min(l[0], l[2]));
            maxX = Math.max(maxX, Math.max(l[0], l[2]));
            minZ = Math.min(minZ, Math.min(l[1], l[3]));
            maxZ = Math.max(maxZ, Math.max(l[1], l[3]));
        }
        for (double[] m : marks) {
            minX = Math.min(minX, m[0]);
            maxX = Math.max(maxX, m[0]);
            minZ = Math.min(minZ, m[1]);
            maxZ = Math.max(maxZ, m[1]);
        }
        if (minX > maxX) return cell;
        // One scale for both axes (so a square stays square), centred.
        double span = Math.max(1, Math.max((maxX - minX) / (w - 1), (maxZ - minZ) / (h - 1)));
        double ox = (minX + maxX) / 2 - span * (w - 1) / 2.0, oz = (minZ + maxZ) / 2 - span * (h - 1) / 2.0;
        for (double[] l : lines) {
            int c0 = (int) Math.round((l[0] - ox) / span), r0 = (int) Math.round((l[1] - oz) / span);
            int c1 = (int) Math.round((l[2] - ox) / span), r1 = (int) Math.round((l[3] - oz) / span);
            int steps = Math.max(Math.abs(c1 - c0), Math.abs(r1 - r0));
            for (int s = 0; s <= steps; s++) {
                double t = steps == 0 ? 0 : s / (double) steps;
                put(cell, (int) Math.round(r0 + (r1 - r0) * t), (int) Math.round(c0 + (c1 - c0) * t), (int) l[4]);
            }
        }
        for (double[] m : marks) put(cell, (int) Math.round((m[1] - oz) / span), (int) Math.round((m[0] - ox) / span), (int) m[2]);
        return cell;
    }

    private static void put(int[][] cell, int r, int c, int rgb) {
        if (r >= 0 && r < cell.length && c >= 0 && c < cell[r].length) cell[r][c] = rgb;
    }

    private static Map<String, Object> muted(String key, Object... args) {
        return Txt.colored(Txt.of(key, args), MUTED);
    }

    // --- S1 Rigging: the Rigging Plot ---------------------------------------------------------------------------------

    public static final String RIGGING = "rigging_plot", CUT = "cut:", LET_GO = "let_go";

    /** A line up: what hangs on it (a name), how high above where it was taken, seconds left, and its key. */
    public record Hung(Map<String, Object> name, double height, int seconds, String key) {}

    public static Page riggingPlot(List<Hung> lines, int maxLines, int sandbags, double weight, boolean flownSet) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.rigging.intro"), ROPE)));
        body.add(Widgets.heading(Txt.of("panel.relicforge.rigging.lines", lines.size(), maxLines)));
        body.add(Widgets.pips(maxLines, lines.size(), ROPE));
        if (lines.isEmpty()) body.add(Widgets.text(muted("panel.relicforge.rigging.none")));
        for (Hung l : lines)
            body.add(Widgets.row(new double[] {2.4, 1}, Widgets.text(Txt.of("panel.relicforge.rigging.line", l.name(), Txt.number(Math.round(l.height())),
                    Txt.number(l.seconds()))), Widgets.button(CUT + l.key(), Txt.of("panel.relicforge.rigging.cut"), true)));
        body.add(Widgets.button(LET_GO, Txt.of("panel.relicforge.rigging.let_go"), !lines.isEmpty()).with("style", "danger"));
        body.add(Widgets.heading(Txt.of("panel.relicforge.rigging.counterweights")));
        body.add(Widgets.text(Txt.of("panel.relicforge.rigging.weight", Txt.number(Math.round(weight * 10) / 10.0))));
        body.add(Widgets.text(Txt.of("panel.relicforge.rigging.sandbags", sandbags)));
        if (flownSet) body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.rigging.flown_set"), BRASS)));
        return new Page(RIGGING, Txt.of("panel.relicforge.rigging"), Widgets.column(body));
    }

    // --- S2 Confiscation: the Lost Property shelf ---------------------------------------------------------------------

    public static final String SHELF = "lost_property", REISSUE = "reissue:", AMNESTY = "amnesty";

    /** A lot's label: the effect it was, or what it was taken from. */
    public static Map<String, Object> lot(ConfiscationRules.Lot l) {
        if (l.kind() == ConfiscationRules.Kind.EFFECT) {
            String[] id = l.effect().split(":", 2);
            Map<String, Object> e = id.length == 2 ? Txt.of("effect." + id[0] + "." + id[1]) : Txt.lit(l.effect());
            return l.amplifier() > 0 ? Txt.of("tooltip.relicforge.shelf.effect_level", e, l.amplifier() + 1) : e;
        }
        String[] from = l.from().split(":", 2);
        Map<String, Object> who = from.length == 2 ? Txt.of("entity." + from[0] + "." + from[1]) : Txt.lit("?");
        return Txt.of("tooltip.relicforge.shelf." + l.kind().id(), who);
    }

    public static Page shelf(List<ConfiscationRules.Lot> shelf, int slots, long now, boolean returns, boolean amnesty, int kindsEver) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.shelf.intro"), BRASS)));
        body.add(Widgets.heading(Txt.of("panel.relicforge.shelf.lots", shelf.size(), slots)));
        body.add(Widgets.pips(slots, shelf.size(), BRASS));
        if (shelf.isEmpty()) body.add(Widgets.text(muted("panel.relicforge.shelf.none")));
        for (int i = 0; i < shelf.size(); i++) {
            ConfiscationRules.Lot l = shelf.get(i);
            long left = Math.max(0, l.auction() - now);
            body.add(Widgets.row(new double[] {2.4, 1}, Widgets.column(Widgets.text(lot(l)),
                            Widgets.text(muted("panel.relicforge.shelf.auction", Txt.number(Math.ceil(left / 24000.0 * 10) / 10.0)))),
                    Widgets.button(REISSUE + i, Txt.of("panel.relicforge.shelf.reissue"), true)));
        }
        if (returns) body.add(Widgets.text(muted("panel.relicforge.shelf.returns")));
        if (amnesty) body.add(Widgets.button(AMNESTY, Txt.of("panel.relicforge.shelf.amnesty"), shelf.size() >= slots && slots > 0)
                .with("style", "primary"));
        body.add(Widgets.text(muted("panel.relicforge.shelf.ledger", kindsEver)));
        return new Page(SHELF, Txt.of("panel.relicforge.shelf"), Widgets.column(body));
    }

    // --- S3 Pipework: the Pipe Plan -----------------------------------------------------------------------------------

    public static final String PIPES = "pipe_plan", TAKE_DOWN = "take_down";

    /** {@code joints}: x, y, z of each joint in order (the first is the inlet). */
    public static Page pipePlan(List<double[]> joints, int maxJoints, boolean tees, double pressure, double maxPressure, boolean tapped) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.pipes.intro"), BRASS)));
        int n = joints.size();
        body.add(Widgets.heading(Txt.of("panel.relicforge.pipes.joints", n, maxJoints)));
        if (n < 2) {
            body.add(Widgets.text(muted(n == 0 ? "panel.relicforge.pipes.none" : "panel.relicforge.pipes.one")));
        } else {
            List<double[]> lines = new ArrayList<>(), marks = new ArrayList<>();
            int outlets = 0;
            for (int i = 1; i < n; i++)
                lines.add(new double[] {joints.get(i - 1)[0], joints.get(i - 1)[2], joints.get(i)[0], joints.get(i)[2], STEEL});
            for (int i = 1; i < n; i++)
                if (PipeworkRules.outlet(i, n, tees)) {
                    outlets++;
                    marks.add(new double[] {joints.get(i)[0], joints.get(i)[2], GOOD});
                }
            marks.add(new double[] {joints.get(0)[0], joints.get(0)[2], BRASS});
            body.add(schematic(lines, marks, 21, 11));
            double rise = joints.get(n - 1)[1] - joints.get(0)[1], length = 0;
            for (int i = 1; i < n; i++) {
                double[] a = joints.get(i - 1), b = joints.get(i);
                length += Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
            }
            body.add(Widgets.text(Txt.of("panel.relicforge.pipes.run", Txt.number(Math.round(length)), outlets, Txt.number(Math.round(rise)))));
            body.add(Widgets.gauge(Txt.of("panel.relicforge.pipes.pressure", Txt.number(Math.round(pressure * 100) / 100.0)), pressure, maxPressure,
                    pressure > 1.5 ? HOT : BRASS));
            if (tapped) body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.pipes.tapped"), HOT)));
        }
        body.add(Widgets.text(muted("panel.relicforge.pipes.key")));
        body.add(Widgets.button(TAKE_DOWN, Txt.of("panel.relicforge.pipes.take_down"), n > 0).with("style", "danger"));
        return new Page(PIPES, Txt.of("panel.relicforge.pipes"), Widgets.column(body));
    }

    // --- S4 Cat's Cradle: Figures -------------------------------------------------------------------------------------

    public static final String FIGURES = "figures", LOOSE = "loose:";

    /** A strand: its two ends (names), where they are (x, z each), its length, and seconds left (-1: stays). */
    public record Strung(Map<String, Object> a, Map<String, Object> b, double ax, double az, double bx, double bz, double length, int seconds) {}

    /** The figures one can make: a loop of this many ends, by name. */
    public static String figure(int ends) {
        return switch (ends) {
            case 3 -> "triangle";
            case 4 -> "square";
            case 5 -> "star";
            default -> "web";
        };
    }

    public static final List<String> FIGURE_NAMES = List.of("triangle", "square", "star", "web");

    public static Page figures(List<Strung> strands, int maxStrands, boolean figures, Set<String> found) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.figures.intro"), INK)));
        body.add(Widgets.heading(Txt.of("panel.relicforge.figures.strands", strands.size(), maxStrands)));
        body.add(Widgets.pips(maxStrands, strands.size(), INK));
        if (strands.isEmpty()) body.add(Widgets.text(muted("panel.relicforge.figures.none")));
        else {
            List<double[]> lines = new ArrayList<>(), marks = new ArrayList<>();
            for (Strung s : strands) {
                lines.add(new double[] {s.ax(), s.az(), s.bx(), s.bz(), INK});
                marks.add(new double[] {s.ax(), s.az(), BRASS});
                marks.add(new double[] {s.bx(), s.bz(), BRASS});
            }
            body.add(schematic(lines, marks, 21, 9));
        }
        for (int i = 0; i < strands.size(); i++) {
            Strung s = strands.get(i);
            Map<String, Object> left = s.seconds() < 0 ? Txt.of("panel.relicforge.figures.stays") : Txt.of("panel.relicforge.figures.left", s.seconds());
            body.add(Widgets.row(new double[] {2.4, 1}, Widgets.text(Txt.of("panel.relicforge.figures.strand", s.a(), s.b(),
                    Txt.number(Math.round(s.length())), left)), Widgets.button(LOOSE + i, Txt.of("panel.relicforge.figures.loose"), true)));
        }
        body.add(Widgets.heading(Txt.of("panel.relicforge.figures.found", found.size(), FIGURE_NAMES.size())));
        if (!figures) body.add(Widgets.text(muted("panel.relicforge.figures.locked")));
        for (String f : FIGURE_NAMES)
            body.add(Widgets.text(found.contains(f) ? Txt.colored(Txt.of("panel.relicforge.figures." + f), GOOD) : muted("panel.relicforge.figures.unknown")));
        return new Page(FIGURES, Txt.of("panel.relicforge.figures"), Widgets.column(body));
    }

    // --- S5 Ballast: the Dive Log -------------------------------------------------------------------------------------

    public static final String DIVES = "dive_log", LEVEL_OFF = "level_off";

    public record Log(int dives, double fathoms, double best, double abyssBest) {}

    public static Page diveLog(int trim, int range, int deepBonus, Log log) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.dives.intro"), WATER)));
        body.add(Widgets.heading(Txt.of("panel.relicforge.dives.trim")));
        Map<String, Object> state = trim == 0 ? Txt.of("panel.relicforge.dives.level") : trim > 0 ? Txt.of("panel.relicforge.dives.heavy", trim)
                : Txt.of("panel.relicforge.dives.light", -trim);
        body.add(Widgets.gauge(state, trim + range + deepBonus, 2.0 * (range + deepBonus), trim > 0 ? STEEL : WATER));
        body.add(Widgets.text(muted("panel.relicforge.dives.range", range + deepBonus)));
        body.add(Widgets.button(LEVEL_OFF, Txt.of("panel.relicforge.dives.level_off"), trim != 0));
        body.add(Widgets.heading(Txt.of("panel.relicforge.dives.log")));
        if (log.dives() == 0) body.add(Widgets.text(muted("panel.relicforge.dives.none")));
        else {
            body.add(Widgets.text(Txt.of("panel.relicforge.dives.count", log.dives(), Txt.number(Math.round(log.fathoms())))));
            body.add(Widgets.text(Txt.of("panel.relicforge.dives.best", Txt.number(Math.round(log.best())))));
            body.add(Widgets.text(Txt.of("panel.relicforge.dives.abyss", Txt.number(Math.round(log.abyssBest())))));
        }
        body.add(Widgets.gauge(Txt.of("panel.relicforge.dives.deep", Txt.number(Math.round(Math.min(log.abyssBest(), BallastRules.DEEP_DIVE))),
                        Txt.number(BallastRules.DEEP_DIVE)), Math.min(log.abyssBest(), BallastRules.DEEP_DIVE), BallastRules.DEEP_DIVE,
                deepBonus > 0 ? GOOD : WATER));
        return new Page(DIVES, Txt.of("panel.relicforge.dives"), Widgets.column(body));
    }

    // --- S6 Ablative: the Plating Sheet -------------------------------------------------------------------------------

    public static final String PLATING = "plating_sheet";
    /** The sockets plates bolt into, in the order they fill. */
    public static final List<String> SOCKETS = List.of("left_shoulder", "right_shoulder", "chest", "back", "left_shin", "right_shin",
            "left_arm", "right_arm", "helm", "belt");

    public static Page platingSheet(int plates, int max, int stock, int stockCap, boolean full, int fullSeconds) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.plating.intro"), STEEL)));
        body.add(Widgets.heading(Txt.of("panel.relicforge.plating.plates", plates, max)));
        body.add(Widgets.pips(max, plates, STEEL));
        for (int i = 0; i < max && i < SOCKETS.size(); i++) {
            Map<String, Object> socket = Txt.of("panel.relicforge.plating.socket." + SOCKETS.get(i));
            body.add(Widgets.text(i < plates ? Txt.of("panel.relicforge.plating.on", socket) : muted("panel.relicforge.plating.bare", socket)));
        }
        body.add(Widgets.text(Txt.of("panel.relicforge.plating.armour", Txt.number(AblativeRules.ARMOUR * plates))));
        body.add(Widgets.heading(Txt.of("panel.relicforge.plating.stock_head")));
        body.add(Widgets.gauge(Txt.of("panel.relicforge.plating.stock", stock, stockCap), stock, Math.max(1, stockCap), BRASS));
        body.add(Widgets.text(muted("panel.relicforge.plating.restock")));
        if (full) body.add(Widgets.text(fullSeconds > 0 ? Txt.colored(Txt.of("panel.relicforge.plating.full_on", fullSeconds), HOT)
                : plates >= max ? Txt.colored(Txt.of("panel.relicforge.plating.full_ready"), GOOD) : muted("panel.relicforge.plating.full_wait")));
        return new Page(PLATING, Txt.of("panel.relicforge.plating"), Widgets.column(body));
    }

    // --- S7 Re-filing: the Index of Rooms -----------------------------------------------------------------------------

    public static final String ROOMS = "index_of_rooms", FILE_A = "file_a", CLEAR = "clear", OPEN = "open:", FORGET = "forget:";

    /** {@code a}, {@code b}: the marked folders (x, y, z) or null; {@code rooms}: filed rooms (x, y, z, distance from you). */
    public static Page indexOfRooms(int[] a, int[] b, int half, List<int[]> rooms, int cap) {
        List<Widget> body = new ArrayList<>();
        body.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.rooms.intro"), INK)));
        int w = half * 2 + 1;
        body.add(Widgets.heading(Txt.of("panel.relicforge.rooms.folders", w + "x" + w + "x" + w)));
        body.add(Widgets.text(a == null ? muted("panel.relicforge.rooms.unmarked", "A") : Txt.of("panel.relicforge.rooms.folder", "A", a[0], a[1], a[2])));
        body.add(Widgets.text(b == null ? muted("panel.relicforge.rooms.unmarked", "B") : Txt.of("panel.relicforge.rooms.folder", "B", b[0], b[1], b[2])));
        body.add(Widgets.row(Widgets.button(FILE_A, Txt.of("panel.relicforge.rooms.file"), a != null && cap > 0 && rooms.size() < cap),
                Widgets.button(CLEAR, Txt.of("panel.relicforge.rooms.clear"), a != null)));
        body.add(Widgets.heading(Txt.of("panel.relicforge.rooms.index", rooms.size(), cap)));
        if (cap == 0) body.add(Widgets.text(muted("panel.relicforge.rooms.locked")));
        else if (rooms.isEmpty()) body.add(Widgets.text(muted("panel.relicforge.rooms.none")));
        for (int i = 0; i < rooms.size(); i++) {
            int[] r = rooms.get(i);
            boolean near = r[3] >= 0 && r[3] <= RefilingRules.ROOM_REACH;
            body.add(Widgets.row(new double[] {2, 1, 1}, Widgets.text(near ? Txt.of("panel.relicforge.rooms.room", i + 1, r[0], r[1], r[2], r[3])
                            : muted("panel.relicforge.rooms.far", i + 1, r[0], r[1], r[2])),
                    Widgets.button(OPEN + i, Txt.of("panel.relicforge.rooms.open"), near && (a == null || b == null)),
                    Widgets.button(FORGET + i, Txt.of("panel.relicforge.rooms.forget"), true).with("style", "danger")));
        }
        return new Page(ROOMS, Txt.of("panel.relicforge.rooms"), Widgets.column(body));
    }
}
