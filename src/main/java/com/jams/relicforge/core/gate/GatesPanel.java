package com.jams.relicforge.core.gate;

import com.jams.relicforge.core.realm.RoomsPanel;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A waygate relic's page on its relic panel (rf118): the gates it has open (and closing them), and from
 * Fabled its checkpoints: set one where you stand, name it, move it, open a gate to it, and at Mythic
 * pick where each one's permanent portal leads and which one sneak-cast opens to. Pure: the waygate
 * runtime says what it knows in {@link Open} and {@link Point}s and carries out the {@link Change}.
 */
public final class GatesPanel {
    private GatesPanel() {}

    public static final String PAGE = "gates";
    public static final String CLOSE = "close", POINT = "point", NAME = "name", TARGET = "target", HOME = "home", OPEN = "open",
            MOVE = "move", REMOVE = "remove", ADD = "add";
    /** A portal leading nowhere. */
    public static final String NOWHERE = "none";
    /** What the open gates are doing. */
    public static final String NONE = "none", WAITING = "waiting", LINKED = "linked", HOMEWARD = "homeward";
    public static final int MAX_NAME = RoomsPanel.MAX_NAME;
    private static final int MUTED = 0x8A8070, OPEN_RGB = 0x7FD8C8;

    /** The player's open gates: {@link #NONE}, {@link #WAITING}, {@link #LINKED} or {@link #HOMEWARD}, and seconds left. */
    public record Open(String state, int secondsLeft) {
        public static final Open CLOSED = new Open(NONE, 0);
    }

    /**
     * One checkpoint as the runtime sees it.
     *
     * @param key       stable id
     * @param distance  blocks from the player, or -1 in another dimension
     * @param target    the key of the checkpoint its portal leads to, or "" for none
     * @param reachable whether a gate can open to it from where the player stands
     */
    public record Point(String key, String name, String dimension, int x, int y, int z, double distance, String target, boolean reachable) {}

    /** What the player asked for, about checkpoint {@code key} ("" for the gates or a new checkpoint). */
    public record Change(String what, String key, String value) {}

    /** Shown when a checkpoint has no name of its own: "Checkpoint 1", ... */
    public static Map<String, Object> title(Point p, int index) {
        return p.name().isEmpty() ? Txt.of("panel.relicforge.gates.unnamed", index + 1) : Txt.lit(p.name());
    }

    /**
     * @param home   the key sneak-cast opens to (the first checkpoint if it's gone)
     * @param setWhy why a checkpoint can't be set where the player stands (a translation key), or null
     */
    public static Page page(GateSpec spec, Open open, List<Point> points, String home, String setWhy, Map<String, String> view) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.of("panel.relicforge.gates.open")));
        Map<String, Object> status = switch (open.state()) {
            case WAITING -> Txt.of("panel.relicforge.gates.waiting", open.secondsLeft());
            case LINKED -> Txt.of("panel.relicforge.gates.linked", open.secondsLeft());
            case HOMEWARD -> Txt.of("panel.relicforge.gates.homeward", open.secondsLeft());
            default -> Txt.colored(Txt.of("panel.relicforge.gates.closed"), MUTED);
        };
        col.add(Widgets.row(new double[] {1.6, 1}, Widgets.text(open.state().equals(NONE) ? status : Txt.colored(status, OPEN_RGB)),
                Widgets.button(CLOSE, Txt.of("panel.relicforge.gates.close"), !open.state().equals(NONE))));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.gates.reach", spec.range(), spec.seconds(),
                Txt.of("rite.relicforge.waygate.passage." + spec.passage())), MUTED)));

        if (!spec.homeGates()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.gates.no_checkpoints"), MUTED)));
            return new Page(PAGE, Txt.of("panel.relicforge.gates"), Widgets.column(col));
        }
        col.add(Widgets.heading(Txt.of("panel.relicforge.gates.count", points.size(), spec.checkpoints())));
        Widget add = Widgets.button(ADD, Txt.of("panel.relicforge.gates.add"), setWhy == null).with("style", "primary");
        if (points.isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of(spec.checkpoints() == 1 ? "panel.relicforge.gates.none_one" : "panel.relicforge.gates.none"), MUTED)));
            col.add(add);
            if (setWhy != null) col.add(Widgets.text(Txt.colored(Txt.of(setWhy), MUTED)));
            return new Page(PAGE, Txt.of("panel.relicforge.gates"), Widgets.column(col));
        }
        Point sel = selected(points, view);
        Point homePoint = home(points, home);
        if (points.size() > 1) {
            List<Map<String, Object>> tiles = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) tiles.add(Widgets.option(points.get(i).key(), title(points.get(i), i)));
            col.add(Widgets.strip(POINT, tiles, sel.key(), 26).with("view", true));
        }

        List<Widget> left = new ArrayList<>();
        left.add(Widgets.input(NAME, Txt.of("panel.relicforge.gates.name"), sel.name(), MAX_NAME, true));
        left.add(Widgets.text(sel.distance() < 0
                ? Txt.of("panel.relicforge.gates.where_far", sel.dimension(), sel.x(), sel.y(), sel.z())
                : Txt.of("panel.relicforge.gates.where", sel.dimension(), sel.x(), sel.y(), sel.z(), (int) Math.round(sel.distance()))));
        if (spec.network()) {
            List<Map<String, Object>> leads = new ArrayList<>();
            leads.add(Widgets.option(NOWHERE, Txt.of("panel.relicforge.gates.nowhere")));
            for (int i = 0; i < points.size(); i++) {
                Point p = points.get(i);
                if (p.key().equals(sel.key())) continue;
                Map<String, Object> o = Widgets.option(p.key(), title(p, i));
                if (!spec.far() && !p.dimension().equals(sel.dimension())) o.put("enabled", false);
                leads.add(o);
            }
            left.add(Widgets.cycle(TARGET, Txt.of("panel.relicforge.gates.leads"), leads, sel.target().isEmpty() ? NOWHERE : sel.target(), true));
            long from = points.stream().filter(p -> p.target().equals(sel.key())).count();
            if (from > 0) left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.gates.from", (int) from), MUTED)));
        }

        List<Widget> right = new ArrayList<>();
        right.add(Widgets.button(OPEN, Txt.of("panel.relicforge.gates.open_here"), sel.reachable()).with("style", "primary"));
        if (points.size() > 1 || spec.checkpoints() > 1) {
            boolean isHome = homePoint.key().equals(sel.key());
            right.add(Widgets.button(HOME, Txt.of(isHome ? "panel.relicforge.gates.is_home" : "panel.relicforge.gates.make_home"), !isHome));
        }
        right.add(Widgets.button(MOVE, Txt.of("panel.relicforge.gates.move"), setWhy == null).with("confirm", true));
        right.add(Widgets.button(REMOVE, Txt.of("panel.relicforge.gates.remove"), true).with("style", "danger").with("confirm", true));
        if (!sel.reachable()) right.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.gates.unreachable"), MUTED)));
        col.add(Widgets.row(new double[] {1.6, 1}, Widgets.column(left), Widgets.column(right)));

        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.gates.sneak", title(homePoint, points.indexOf(homePoint))), MUTED)));
        if (points.size() < spec.checkpoints()) col.add(add);
        if (setWhy != null) col.add(Widgets.text(Txt.colored(Txt.of(setWhy), MUTED)));
        return new Page(PAGE, Txt.of("panel.relicforge.gates"), Widgets.column(col));
    }

    /** The checkpoint the view has open (the newest if none, or if it's gone). */
    public static Point selected(List<Point> points, Map<String, String> view) {
        String key = view.get(POINT);
        for (Point p : points) if (p.key().equals(key)) return p;
        return points.get(points.size() - 1);
    }

    /** The checkpoint sneak-cast opens to: {@code home}, or the first if that's gone. */
    public static Point home(List<Point> points, String home) {
        for (Point p : points) if (p.key().equals(home)) return p;
        return points.get(0);
    }

    /**
     * What {@code action} (already checked against the page) asks the runtime to do, or null for
     * nothing (a view change, or a name or portal that's no different).
     */
    public static Change apply(List<Point> points, String home, PanelAction action, Map<String, String> view) {
        switch (action.widget()) {
            case CLOSE -> {
                return new Change(CLOSE, "", "");
            }
            case ADD -> {
                return new Change(ADD, "", "");
            }
            default -> {}
        }
        if (points.isEmpty()) return null;
        Point sel = selected(points, view);
        return switch (action.widget()) {
            case NAME -> {
                String n = RoomsPanel.tidyName(action.value());
                yield n.equals(sel.name()) ? null : new Change(NAME, sel.key(), n);
            }
            case TARGET -> {
                String to = action.value().equals(NOWHERE) ? "" : action.value();
                if (to.equals(sel.target()) || to.equals(sel.key())) yield null;
                if (!to.isEmpty() && points.stream().noneMatch(p -> p.key().equals(to))) yield null;
                yield new Change(TARGET, sel.key(), to);
            }
            case HOME -> home(points, home).key().equals(sel.key()) ? null : new Change(HOME, sel.key(), "");
            case OPEN -> sel.reachable() ? new Change(OPEN, sel.key(), "") : null;
            case MOVE -> new Change(MOVE, sel.key(), "");
            case REMOVE -> new Change(REMOVE, sel.key(), "");
            default -> null;
        };
    }
}
