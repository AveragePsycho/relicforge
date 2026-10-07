package com.jams.relicforge.core.realm;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A fold relic's rooms as a relic panel page (rf83): every space it holds (quilted rooms side by side,
 * as they're sewn together), and for the one picked its name, where it was taken from, who is inside,
 * who may step in, and unfolding it (only from its threshold or from inside it, as a cast would).
 * Pure: the realm runtime says what it knows in {@link Room}s and carries out the {@link Change}.
 */
public final class RoomsPanel {
    private RoomsPanel() {}

    public static final String PAGE = "rooms";
    public static final String ROOM = "room", NAME = "name", ACCESS = "access", UNFOLD = "unfold";
    /** Who may step in through a room's threshold besides its owner (still up to its guest limit). */
    public static final String ACCESS_OWNER = "owner", ACCESS_ALLIES = "allies", ACCESS_ANYONE = "anyone";
    public static final List<String> ACCESS_MODES = List.of(ACCESS_OWNER, ACCESS_ALLIES, ACCESS_ANYONE);
    public static final int MAX_NAME = 24;
    private static final int MUTED = 0x8A8070, COOLDOWN = 0x7FA8D8;

    /**
     * One room as the runtime sees it.
     *
     * @param key       stable id (cell:slot)
     * @param distance  blocks from the player to its threshold, or -1 in another dimension
     * @param unfoldWhy why it can't be unfolded from here (a translation key), or null if it can
     */
    public record Room(String key, String name, int slot, String dimension, int x, int y, int z, double distance, int width,
                       int height, int depth, int inside, int guests, String access, String unfoldWhy) {}

    /** What the player asked for: rename, change access or unfold the room {@code room}. */
    public record Change(String room, String what, String value) {}

    /** Shown when a room has no name of its own: "Room 1", "Room 2", ... */
    public static Map<String, Object> title(Room r, int index) {
        return r.name().isEmpty() ? Txt.of("panel.relicforge.rooms.unnamed", index + 1) : Txt.lit(r.name());
    }

    public static Page page(List<Room> rooms, int maxRooms, double cooldownLeft, double cooldown, Map<String, String> view) {
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.of("panel.relicforge.rooms.count", rooms.size(), maxRooms)));
        if (rooms.isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.rooms.none"), MUTED)));
            return new Page(PAGE, Txt.of("panel.relicforge.rooms"), Widgets.column(col));
        }
        Room sel = selected(rooms, view);
        List<Map<String, Object>> tiles = new ArrayList<>();
        for (int i = 0; i < rooms.size(); i++) {
            Map<String, Object> t = Widgets.option(rooms.get(i).key(), title(rooms.get(i), i));
            t.put("w", (double) Math.max(3, rooms.get(i).width()));
            tiles.add(t);
        }
        col.add(Widgets.strip(ROOM, tiles, sel.key(), 26).with("view", true));

        Widget where = Widgets.text(sel.distance() < 0
                ? Txt.of("panel.relicforge.rooms.where_far", sel.dimension(), sel.x(), sel.y(), sel.z())
                : Txt.of("panel.relicforge.rooms.where", sel.dimension(), sel.x(), sel.y(), sel.z(), (int) Math.round(sel.distance())));
        Widget size = Widgets.text(Txt.of("panel.relicforge.rooms.size", sel.width(), sel.height(), sel.depth()));
        Widget inside = Widgets.text(Txt.of("panel.relicforge.rooms.inside", sel.inside(), sel.guests()));
        List<Map<String, Object>> modes = new ArrayList<>();
        for (String m : ACCESS_MODES) modes.add(Widgets.option(m, Txt.of("panel.relicforge.rooms.access." + m)));
        Widget access = Widgets.cycle(ACCESS, Txt.of("panel.relicforge.rooms.access"), modes, sel.access(), sel.guests() > 0);

        List<Widget> left = new ArrayList<>(List.of(
                Widgets.input(NAME, Txt.of("panel.relicforge.rooms.name"), sel.name(), MAX_NAME, true), where, size, inside, access));
        List<Widget> right = new ArrayList<>();
        right.add(Widgets.button(UNFOLD, Txt.of("panel.relicforge.rooms.unfold"), sel.unfoldWhy() == null && cooldownLeft <= 0)
                .with("style", "danger").with("confirm", true));
        if (cooldownLeft > 0) {
            right.add(Widgets.gauge(Txt.of("panel.relicforge.rooms.resting", (int) Math.ceil(cooldownLeft)),
                    Math.max(0, cooldown - cooldownLeft), Math.max(1, cooldown), COOLDOWN));
        }
        if (sel.unfoldWhy() != null) right.add(Widgets.text(Txt.colored(Txt.of(sel.unfoldWhy()), MUTED)));
        col.add(Widgets.row(new double[] {1.6, 1}, Widgets.column(left), Widgets.column(right)));
        return new Page(PAGE, Txt.of("panel.relicforge.rooms"), Widgets.column(col));
    }

    /** The room the view has open (the newest if none, or if it's gone). */
    public static Room selected(List<Room> rooms, Map<String, String> view) {
        String key = view.get(ROOM);
        for (Room r : rooms) if (r.key().equals(key)) return r;
        return rooms.get(rooms.size() - 1);
    }

    /**
     * What {@code action} (already checked against the page) asks the runtime to do, or null for
     * nothing (a view change, or a name that's no different once tidied).
     */
    public static Change apply(List<Room> rooms, PanelAction action, Map<String, String> view) {
        if (rooms.isEmpty()) return null;
        Room sel = selected(rooms, view);
        return switch (action.widget()) {
            case NAME -> {
                String n = tidyName(action.value());
                yield n.equals(sel.name()) ? null : new Change(sel.key(), NAME, n);
            }
            case ACCESS -> ACCESS_MODES.contains(action.value()) && !action.value().equals(sel.access())
                    ? new Change(sel.key(), ACCESS, action.value()) : null;
            case UNFOLD -> sel.unfoldWhy() == null ? new Change(sel.key(), UNFOLD, "") : null;
            default -> null;
        };
    }

    /** A room name as kept: trimmed, inner runs of spaces made one, control characters dropped, capped. */
    public static String tidyName(String raw) {
        StringBuilder b = new StringBuilder();
        for (char c : raw.toCharArray()) if (!Character.isISOControl(c)) b.append(c);
        String s = b.toString().trim().replaceAll("\\s+", " ");
        return s.length() > MAX_NAME ? s.substring(0, MAX_NAME).trim() : s;
    }

    /** A known access mode, or anyone (what every room allowed before rf83). */
    public static String access(String raw) {
        String a = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        return ACCESS_MODES.contains(a) ? a : ACCESS_ANYONE;
    }
}
