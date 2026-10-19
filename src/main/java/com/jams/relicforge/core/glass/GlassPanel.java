package com.jams.relicforge.core.glass;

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
 * A Looking-Glass relic's page on its relic panel (G): whether you're in the glass, its anchors listed like a
 * waygate's checkpoints (leave a shard in the mirror beside you, name it, make it the one sneak-cast steps out
 * at, step out at it from inside, take it back), and from Fabled its trophies (pick the one sneak-cast sends
 * out as a decoy, or let one go). Pure: the runtime says what it knows in {@link State} and {@link Point}s and
 * carries out the {@link Change}.
 */
public final class GlassPanel {
    private GlassPanel() {}

    public static final String PAGE = "looking_glass";
    public static final String ADD = "add", POINT = "point", NAME = "name", HOME = "home", OUT = "out", REMOVE = "remove",
            DECOY = "decoy", RELEASE = "release";
    private static final int MUTED = 0x8A8070, SILVER = 0xC8D4E0;

    /**
     * The player as the runtime sees them.
     *
     * @param inside      they're in the glass
     * @param secondsLeft seconds left in the glass, or before they can step in again (0: ready)
     * @param partner     the creature in there with them (a translation key or name), or "" for none
     * @param setWhy      why no shard can be left where they stand (a translation key), or null
     */
    public record State(boolean inside, int secondsLeft, String partner, String setWhy) {}

    /**
     * One anchor as the runtime sees it.
     *
     * @param distance  blocks from the player, or -1 in another dimension
     * @param reachable whether they could step out at it from where they are now (in the glass, in reach)
     */
    public record Point(GlassCollection.Anchor anchor, double distance, boolean reachable) {}

    /** What the player asked for, about anchor or trophy {@code key} ("" for a new anchor). */
    public record Change(String what, String key, String value) {}

    public static Map<String, Object> title(GlassCollection.Anchor a, int index) {
        return a.name().isEmpty() ? Txt.of("panel.relicforge.glass.unnamed", index + 1) : Txt.lit(a.name());
    }

    public static Map<String, Object> trophyName(GlassCollection.Trophy t) {
        return t.custom() ? Txt.lit(t.name()) : Txt.of(t.name());
    }

    public static Page page(GlassSpec spec, GlassCollection c, State state, List<Point> points, Map<String, String> view) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.of("panel.relicforge.glass.status")));
        Map<String, Object> status;
        if (state.inside()) {
            status = Txt.colored(state.partner().isEmpty() ? Txt.of("panel.relicforge.glass.inside", state.secondsLeft())
                    : Txt.of("panel.relicforge.glass.inside_with", state.secondsLeft(), Txt.of(state.partner())), SILVER);
        } else {
            status = state.secondsLeft() > 0 ? Txt.colored(Txt.of("panel.relicforge.glass.resting", state.secondsLeft()), MUTED)
                    : Txt.of("panel.relicforge.glass.ready");
        }
        col.add(Widgets.text(status));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.glass.reach", spec.seconds(), spec.cooldown()), MUTED)));

        // --- anchors
        col.add(Widgets.heading(Txt.of("panel.relicforge.glass.anchors", points.size(), spec.anchors())));
        Widget add = Widgets.button(ADD, Txt.of("panel.relicforge.glass.add"), state.setWhy() == null && points.size() < spec.anchors())
                .with("style", "primary");
        if (points.isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.glass.no_anchors"), MUTED)));
        } else {
            Point sel = selected(points, view);
            GlassCollection.Anchor home = c.homeAnchor();
            if (points.size() > 1) {
                List<Map<String, Object>> tiles = new ArrayList<>();
                for (int i = 0; i < points.size(); i++) tiles.add(Widgets.option(points.get(i).anchor().key(), title(points.get(i).anchor(), i)));
                col.add(Widgets.strip(POINT, tiles, sel.anchor().key(), 26).with("view", true));
            }
            GlassCollection.Anchor a = sel.anchor();
            List<Widget> left = new ArrayList<>();
            left.add(Widgets.input(NAME, Txt.of("panel.relicforge.glass.name"), a.name(), GlassCollection.MAX_NAME, true));
            left.add(Widgets.text(sel.distance() < 0
                    ? Txt.of("panel.relicforge.glass.where_far", a.dimension(), a.x(), a.y(), a.z())
                    : Txt.of("panel.relicforge.glass.where", a.dimension(), a.x(), a.y(), a.z(), (int) Math.round(sel.distance()))));
            List<Widget> right = new ArrayList<>();
            right.add(Widgets.button(OUT, Txt.of("panel.relicforge.glass.out"), sel.reachable()).with("style", "primary"));
            if (points.size() > 1) {
                boolean isHome = home != null && home.key().equals(a.key());
                right.add(Widgets.button(HOME, Txt.of(isHome ? "panel.relicforge.glass.is_home" : "panel.relicforge.glass.make_home"), !isHome));
            }
            right.add(Widgets.button(REMOVE, Txt.of("panel.relicforge.glass.remove"), true).with("style", "danger").with("confirm", true));
            col.add(Widgets.row(new double[] {1.6, 1}, Widgets.column(left), Widgets.column(right)));
            if (!state.inside()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.glass.out_inside"), MUTED)));
            else if (!sel.reachable()) col.add(Widgets.text(Txt.colored(Txt.of(spec.far() ? "panel.relicforge.glass.unreachable"
                    : "panel.relicforge.glass.unreachable_dim"), MUTED)));
            if (home != null) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.glass.sneak", title(home, c.anchors().indexOf(home))), MUTED)));
        }
        if (points.size() < spec.anchors()) col.add(add);
        if (state.setWhy() != null && points.size() < spec.anchors()) col.add(Widgets.text(Txt.colored(Txt.of(state.setWhy()), MUTED)));

        // --- trophies
        if (!spec.keepsTrophies()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.glass.no_trophies_rare"), MUTED)));
            return new Page(PAGE, Txt.of("panel.relicforge.glass"), Widgets.column(col));
        }
        col.add(Widgets.heading(Txt.of("panel.relicforge.glass.trophies", c.trophies().size(), spec.trophies())));
        GlassCollection.Trophy decoy = c.decoyTrophy();
        if (decoy == null) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.glass.no_trophies"), MUTED)));
        } else {
            List<Map<String, Object>> tiles = new ArrayList<>();
            for (GlassCollection.Trophy t : c.trophies()) {
                Map<String, Object> o = Widgets.option(t.key(), trophyName(t));
                if (t.boss()) o.put("color", (double) 0xE0B050);
                tiles.add(o);
            }
            col.add(Widgets.strip(DECOY, tiles, decoy.key(), 26));
            col.add(Widgets.row(new double[] {1.6, 1},
                    Widgets.text(Txt.of("panel.relicforge.glass.decoy", trophyName(decoy), spec.decoySeconds())),
                    Widgets.button(RELEASE, Txt.of("panel.relicforge.glass.release"), true).with("style", "danger").with("confirm", true)));
        }
        return new Page(PAGE, Txt.of("panel.relicforge.glass"), Widgets.column(col));
    }

    /** The anchor the view has open (the newest if none, or if it's gone). */
    public static Point selected(List<Point> points, Map<String, String> view) {
        String key = view.get(POINT);
        for (Point p : points) if (p.anchor().key().equals(key)) return p;
        return points.get(points.size() - 1);
    }

    /** What {@code action} (already checked against the page) asks the runtime to do, or null for nothing. */
    public static Change apply(GlassCollection c, List<Point> points, PanelAction action, Map<String, String> view) {
        switch (action.widget()) {
            case ADD -> {
                return new Change(ADD, "", "");
            }
            case DECOY -> {
                return c.trophy(action.value()) == null || action.value().equals(c.decoy()) ? null : new Change(DECOY, action.value(), "");
            }
            case RELEASE -> {
                GlassCollection.Trophy t = c.decoyTrophy();
                return t == null ? null : new Change(RELEASE, t.key(), "");
            }
            default -> {}
        }
        if (points.isEmpty()) return null;
        Point sel = selected(points, view);
        String key = sel.anchor().key();
        return switch (action.widget()) {
            case NAME -> {
                String n = RoomsPanel.tidyName(action.value());
                if (n.length() > GlassCollection.MAX_NAME) n = n.substring(0, GlassCollection.MAX_NAME);
                yield n.equals(sel.anchor().name()) ? null : new Change(NAME, key, n);
            }
            case HOME -> c.homeAnchor() != null && c.homeAnchor().key().equals(key) ? null : new Change(HOME, key, "");
            case OUT -> sel.reachable() ? new Change(OUT, key, "") : null;
            case REMOVE -> new Change(REMOVE, key, "");
            default -> null;
        };
    }
}
