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
 * as they're sewn together), and for the one picked its name, where its threshold is, who is inside,
 * who may step in, and unfolding it (only from its threshold or from inside it, as a cast would).
 * rf141 adds stepping into the room picked, pitching its threshold where you stand, sending guests out,
 * and at Fabled and Mythic its doorways: doors in the world anchored to the room (walk through one to
 * step in), each with an optional door inside that leads back out through it.
 * Pure: the realm runtime says what it knows in {@link Room}s and {@link Doorways} and carries out the
 * {@link Change}.
 */
public final class RoomsPanel {
    private RoomsPanel() {}

    public static final String PAGE = "rooms";
    public static final String ROOM = "room", NAME = "name", ACCESS = "access", UNFOLD = "unfold";
    /** rf141: step into the room picked, move its threshold to where you stand, send its guests out. */
    public static final String ENTER = "enter", PITCH = "pitch", EVICT = "evict";
    /** rf141 doorways: pick one (view), name it, anchor the door you're looking at, remove one. */
    public static final String DOOR = "door", DOOR_NAME = "door_name", ANCHOR = "anchor", DOOR_REMOVE = "door_remove";
    /** What the player was looking at when the panel opened: no door, a world door to anchor, a door inside the room. */
    public static final String LOOK_NONE = "none", LOOK_WORLD = "world", LOOK_INNER = "inner";
    /** Who may step in through a room's threshold besides its owner (still up to its guest limit). */
    public static final String ACCESS_OWNER = "owner", ACCESS_ALLIES = "allies", ACCESS_ANYONE = "anyone";
    public static final List<String> ACCESS_MODES = List.of(ACCESS_OWNER, ACCESS_ALLIES, ACCESS_ANYONE);
    public static final int MAX_NAME = 24;
    private static final int MUTED = 0x8A8070, COOLDOWN = 0x7FA8D8, MISSING = 0xD87F7F;

    /**
     * One room as the runtime sees it.
     *
     * @param key       stable id (cell:slot)
     * @param distance  blocks from the player to its threshold, or -1 in another dimension
     * @param unfoldWhy why it can't be unfolded from here (a translation key), or null if it can
     * @param enterWhy  why the player can't step into it from here (rf141), or null if they can
     * @param pitchWhy  why its threshold can't be pitched where the player stands (rf141), or null if it can
     * @param guestsIn  players inside it besides its owner (rf141)
     */
    public record Room(String key, String name, int slot, String dimension, int x, int y, int z, double distance, int width,
                       int height, int depth, int inside, int guests, String access, String unfoldWhy, String enterWhy,
                       String pitchWhy, int guestsIn) {
        /** A room as rf83 described it: stepping in goes as unfolding does, and nobody else is inside. */
        public Room(String key, String name, int slot, String dimension, int x, int y, int z, double distance, int width,
                    int height, int depth, int inside, int guests, String access, String unfoldWhy) {
            this(key, name, slot, dimension, x, y, z, distance, width, height, depth, inside, guests, access, unfoldWhy,
                    unfoldWhy, null, 0);
        }
    }

    /**
     * One doorway (rf141): a door in the world anchored to a room.
     *
     * @param distance blocks from the player to the door, or -1 in another dimension
     * @param inner    whether a door inside the room leads back out through it
     * @param missing  whether the door has gone from its spot (broken; it works again once a door is back)
     */
    public record Door(String key, String name, String dimension, int x, int y, int z, double distance, boolean inner, boolean missing) {}

    /**
     * A fold relic's doorways (rf141).
     *
     * @param max        doorways the relic may anchor in all (0 below Fabled: no doorway section)
     * @param byRoom     each room's doorways, by room key, oldest first
     * @param look       {@link #LOOK_NONE}, {@link #LOOK_WORLD} or {@link #LOOK_INNER}
     * @param lookRoom   for {@link #LOOK_INNER}, the room the door is in
     * @param lookWhy    why the door looked at can't be anchored, whatever the limits (a translation key), or null
     */
    public record Doorways(int max, Map<String, List<Door>> byRoom, String look, String lookRoom, String lookWhy) {
        public static final Doorways NONE = new Doorways(0, Map.of(), LOOK_NONE, "", null);

        public int used() {
            return byRoom.values().stream().mapToInt(List::size).sum();
        }

        public List<Door> of(String room) {
            return byRoom.getOrDefault(room, List.of());
        }
    }

    /**
     * What the player asked for about the room {@code room}: rename, change access, unfold, step in, pitch,
     * send guests out; or about one of its doorways ({@code value} its key, "" to anchor a new one).
     */
    public record Change(String room, String what, String value) {}

    /** Shown when a room has no name of its own: "Room 1", "Room 2", ... */
    public static Map<String, Object> title(Room r, int index) {
        return r.name().isEmpty() ? Txt.of("panel.relicforge.rooms.unnamed", index + 1) : Txt.lit(r.name());
    }

    public static Page page(List<Room> rooms, int maxRooms, double cooldownLeft, double cooldown, Map<String, String> view) {
        return page(rooms, maxRooms, cooldownLeft, cooldown, Doorways.NONE, view);
    }

    public static Page page(List<Room> rooms, int maxRooms, double cooldownLeft, double cooldown, Doorways doors,
                            Map<String, String> view) {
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
        right.add(Widgets.button(ENTER, Txt.of("panel.relicforge.rooms.enter"), sel.enterWhy() == null).with("style", "primary"));
        right.add(Widgets.button(PITCH, Txt.of("panel.relicforge.rooms.pitch"), sel.pitchWhy() == null).with("confirm", true));
        if (sel.guestsIn() > 0) right.add(Widgets.button(EVICT, Txt.of("panel.relicforge.rooms.evict", sel.guestsIn()), true));
        right.add(Widgets.button(UNFOLD, Txt.of("panel.relicforge.rooms.unfold"), sel.unfoldWhy() == null && cooldownLeft <= 0)
                .with("style", "danger").with("confirm", true));
        if (cooldownLeft > 0) {
            right.add(Widgets.gauge(Txt.of("panel.relicforge.rooms.resting", (int) Math.ceil(cooldownLeft)),
                    Math.max(0, cooldown - cooldownLeft), Math.max(1, cooldown), COOLDOWN));
        }
        if (sel.unfoldWhy() != null) right.add(Widgets.text(Txt.colored(Txt.of(sel.unfoldWhy()), MUTED)));
        col.add(Widgets.row(new double[] {1.6, 1}, Widgets.column(left), Widgets.column(right)));
        if (doors.max() > 0) doorways(col, sel, doors, view);
        return new Page(PAGE, Txt.of("panel.relicforge.rooms"), Widgets.column(col));
    }

    /** The picked room's doorways, and anchoring the door the player looked at (rf141). */
    private static void doorways(List<Widget> col, Room sel, Doorways doors, Map<String, String> view) {
        col.add(Widgets.heading(Txt.of("panel.relicforge.rooms.doorways", doors.used(), doors.max())));
        List<Door> list = doors.of(sel.key());
        Door door = selectedDoor(list, view);
        String why = anchorWhy(sel, doors, door);
        Map<String, Object> label = switch (anchorMode(sel, doors)) {
            case LOOK_INNER -> door == null ? Txt.of("panel.relicforge.rooms.anchor_inner_none")
                    : Txt.of("panel.relicforge.rooms.anchor_inner", doorTitle(door, list.indexOf(door)));
            case LOOK_WORLD -> Txt.of("panel.relicforge.rooms.anchor_world");
            default -> Txt.of("panel.relicforge.rooms.anchor");
        };
        Widget anchor = Widgets.button(ANCHOR, label, why == null).with("style", "primary");
        if (list.isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.rooms.doorways_none"), MUTED)));
            col.add(anchor);
            if (why != null) col.add(Widgets.text(Txt.colored(Txt.of(why), MUTED)));
            return;
        }
        if (list.size() > 1) {
            List<Map<String, Object>> tiles = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) tiles.add(Widgets.option(list.get(i).key(), doorTitle(list.get(i), i)));
            col.add(Widgets.strip(DOOR, tiles, door.key(), 22).with("view", true));
        }
        List<Widget> left = new ArrayList<>();
        left.add(Widgets.input(DOOR_NAME, Txt.of("panel.relicforge.rooms.door_name"), door.name(), MAX_NAME, true));
        left.add(Widgets.text(door.distance() < 0
                ? Txt.of("panel.relicforge.rooms.door_where_far", door.dimension(), door.x(), door.y(), door.z())
                : Txt.of("panel.relicforge.rooms.door_where", door.dimension(), door.x(), door.y(), door.z(), (int) Math.round(door.distance()))));
        left.add(Widgets.text(Txt.colored(Txt.of(door.inner() ? "panel.relicforge.rooms.door_inner" : "panel.relicforge.rooms.door_no_inner"), MUTED)));
        if (door.missing()) left.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.rooms.door_missing"), MISSING)));
        List<Widget> right = new ArrayList<>();
        right.add(anchor);
        right.add(Widgets.button(DOOR_REMOVE, Txt.of("panel.relicforge.rooms.door_remove"), true).with("style", "danger").with("confirm", true));
        if (why != null) right.add(Widgets.text(Txt.colored(Txt.of(why), MUTED)));
        col.add(Widgets.row(new double[] {1.6, 1}, Widgets.column(left), Widgets.column(right)));
    }

    /** Shown when a doorway has no name of its own: "Door 1", ... */
    public static Map<String, Object> doorTitle(Door d, int index) {
        return d.name().isEmpty() ? Txt.of("panel.relicforge.rooms.door_unnamed", index + 1) : Txt.lit(d.name());
    }

    /** The doorway the view has open (the newest if none, or if it's gone), or null when the room has none. */
    public static Door selectedDoor(List<Door> doors, Map<String, String> view) {
        if (doors.isEmpty()) return null;
        String key = view.get(DOOR);
        for (Door d : doors) if (d.key().equals(key)) return d;
        return doors.get(doors.size() - 1);
    }

    /** What anchoring would do for the picked room: a world door, a door inside it, or nothing to anchor. */
    static String anchorMode(Room sel, Doorways doors) {
        if (doors.look().equals(LOOK_INNER)) return doors.lookRoom().equals(sel.key()) ? LOOK_INNER : LOOK_NONE;
        return doors.look().equals(LOOK_WORLD) ? LOOK_WORLD : LOOK_NONE;
    }

    /** Why the door looked at can't be anchored to the picked room (a translation key), or null. */
    static String anchorWhy(Room sel, Doorways doors, Door door) {
        if (doors.lookWhy() != null) return doors.lookWhy();
        return switch (anchorMode(sel, doors)) {
            case LOOK_WORLD -> doors.used() >= doors.max() ? "panel.relicforge.rooms.doorways_full" : null;
            case LOOK_INNER -> door == null ? "panel.relicforge.rooms.anchor_outer_first" : null;
            default -> doors.look().equals(LOOK_INNER) ? "panel.relicforge.rooms.anchor_other_room" : "panel.relicforge.rooms.anchor_look";
        };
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
        return apply(rooms, Doorways.NONE, action, view);
    }

    public static Change apply(List<Room> rooms, Doorways doors, PanelAction action, Map<String, String> view) {
        if (rooms.isEmpty()) return null;
        Room sel = selected(rooms, view);
        List<Door> list = doors.of(sel.key());
        Door door = selectedDoor(list, view);
        return switch (action.widget()) {
            case NAME -> {
                String n = tidyName(action.value());
                yield n.equals(sel.name()) ? null : new Change(sel.key(), NAME, n);
            }
            case ACCESS -> ACCESS_MODES.contains(action.value()) && !action.value().equals(sel.access())
                    ? new Change(sel.key(), ACCESS, action.value()) : null;
            case UNFOLD -> sel.unfoldWhy() == null ? new Change(sel.key(), UNFOLD, "") : null;
            case ENTER -> sel.enterWhy() == null ? new Change(sel.key(), ENTER, "") : null;
            case PITCH -> sel.pitchWhy() == null ? new Change(sel.key(), PITCH, "") : null;
            case EVICT -> sel.guestsIn() > 0 ? new Change(sel.key(), EVICT, "") : null;
            case ANCHOR -> {
                if (doors.max() <= 0 || anchorWhy(sel, doors, door) != null) yield null;
                yield anchorMode(sel, doors).equals(LOOK_INNER) ? new Change(sel.key(), ANCHOR, door.key()) : new Change(sel.key(), ANCHOR, "");
            }
            case DOOR_NAME -> {
                if (door == null) yield null;
                String n = tidyName(action.value());
                yield n.equals(door.name()) ? null : new Change(sel.key(), DOOR_NAME, door.key() + "|" + n);
            }
            case DOOR_REMOVE -> door == null ? null : new Change(sel.key(), DOOR_REMOVE, door.key());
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
