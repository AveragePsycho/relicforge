package com.jams.relicforge.core.withheld.dungeon;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A suite's room kit (Vault dungeons step 3): every room template a wing can be grown from, by kind. In game each is a
 * structure file under {@code data/relicforge/structures/withheld/<suite>/<kind>_<name>.nbt}, built and saved with a
 * structure block; its sockets are jigsaw blocks whose name is {@code relicforge:<shape>_<w>x<h>/<tag>} (an opening
 * w wide and h tall, tagged main, side or secret), set in the room's outermost layer facing out. Plain corridors are
 * drawn by code ({@link #corridor}), so a kit needs no fillers. Pure.
 */
public final class DungeonKit {
    /** What a room is for in the wing. */
    public enum Kind { ENTRY, CORRIDOR, JUNCTION, PUZZLE, KEY, LOCK, CONSERVATOR, FONT, REST, ARENA, CABINET, CACHE }

    /** How a socket may be used: on the way through, off to the side, or hidden. */
    public enum Tag { MAIN, SIDE, SECRET }

    /**
     * An opening: the cell at the bottom middle of it in the room's outer layer, which way it faces, its size
     * ("shape_WxH", W odd) and its tag.
     */
    public record Socket(int x, int y, int z, Facing facing, String size, Tag tag) {
        public Socket {
            int[] wh = DungeonKit.size(size);
            if (wh == null || wh[0] % 2 == 0) throw new IllegalArgumentException("socket size " + size);
            if (facing.vertical() && wh[0] != wh[1]) throw new IllegalArgumentException("an up/down socket must be square: " + size);
        }

        public int width() {
            return DungeonKit.size(size)[0];
        }

        public int height() {
            return DungeonKit.size(size)[1];
        }
    }

    /** A room template: its size (walls included), its sockets, and whether code draws it (a corridor). */
    public record Room(String id, Kind kind, int sx, int sy, int sz, List<Socket> sockets, boolean drawn) {
        public Room {
            if (sx < 1 || sy < 1 || sz < 1) throw new IllegalArgumentException("room " + id + " has no size");
            for (Socket s : sockets) {
                boolean edge = switch (s.facing()) {
                    case NORTH -> s.z() == 0;
                    case SOUTH -> s.z() == sz - 1;
                    case WEST -> s.x() == 0;
                    case EAST -> s.x() == sx - 1;
                    case DOWN -> s.y() == 0;
                    case UP -> s.y() == sy - 1;
                };
                if (!edge || s.x() < 0 || s.x() >= sx || s.y() < 0 || s.y() >= sy || s.z() < 0 || s.z() >= sz) {
                    throw new IllegalArgumentException("room " + id + ": socket " + s + " isn't on its face");
                }
            }
            sockets = List.copyOf(sockets);
        }
    }

    private final Map<Kind, List<Room>> rooms = new EnumMap<>(Kind.class);

    public DungeonKit add(Room r) {
        rooms.computeIfAbsent(r.kind(), k -> new ArrayList<>()).add(r);
        return this;
    }

    public List<Room> of(Kind k) {
        return rooms.getOrDefault(k, List.of());
    }

    public boolean has(Kind k) {
        return !of(k).isEmpty();
    }

    /** W and H of a size "shape_WxH", or null. */
    public static int[] size(String size) {
        int u = size.lastIndexOf('_'), x = size.lastIndexOf('x');
        if (x <= u + 1 || x == size.length() - 1) return null;
        try {
            int w = Integer.parseInt(size.substring(u + 1, x)), h = Integer.parseInt(size.substring(x + 1));
            return w < 1 || h < 1 ? null : new int[] {w, h};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * A straight corridor drawn by code: an opening of {@code size} at each end, {@code length} blocks long inside its
     * end walls, walled one thick round the opening. Its sockets face north (z 0) and south.
     */
    public static Room corridor(String size, int length) {
        int[] wh = size(size);
        int w = wh[0] + 2, h = wh[1] + 2, mid = w / 2;
        return new Room("corridor_" + size + "_" + length, Kind.CORRIDOR, w, h, length, List.of(
                new Socket(mid, 1, 0, Facing.NORTH, size, Tag.MAIN),
                new Socket(mid, 1, length - 1, Facing.SOUTH, size, Tag.MAIN)), true);
    }

    /** A corridor drawn by code that turns: in at the north, out to the east. */
    public static Room bend(String size) {
        int[] wh = size(size);
        int w = wh[0] + 2, h = wh[1] + 2, mid = w / 2;
        return new Room("bend_" + size, Kind.CORRIDOR, w, h, w, List.of(
                new Socket(mid, 1, 0, Facing.NORTH, size, Tag.MAIN),
                new Socket(w - 1, 1, mid, Facing.EAST, size, Tag.MAIN)), true);
    }

    /**
     * A stand-in kit for previews and tests until a suite's rooms are built in game: plain boxes of each kind with
     * door sockets round their sides ("door_3x3"), a few side and secret ones.
     */
    public static DungeonKit standIn() {
        DungeonKit k = new DungeonKit();
        String d = "door_3x3";
        k.add(box("entry", Kind.ENTRY, 9, 6, 9, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SIDE));
        k.add(box("junction", Kind.JUNCTION, 9, 6, 9, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SIDE));
        k.add(box("hall", Kind.JUNCTION, 13, 8, 7, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SECRET));
        k.add(box("puzzle", Kind.PUZZLE, 11, 7, 11, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SECRET));
        k.add(box("puzzle_long", Kind.PUZZLE, 9, 7, 15, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SIDE));
        k.add(box("key", Kind.KEY, 7, 6, 7, d, Tag.MAIN, Tag.SIDE, Tag.SIDE, Tag.SIDE));
        k.add(box("lock", Kind.LOCK, 9, 7, 9, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SIDE));
        k.add(box("rest", Kind.REST, 7, 6, 7, d, Tag.MAIN, Tag.SIDE, Tag.SIDE, Tag.SIDE));
        k.add(box("conservator", Kind.CONSERVATOR, 7, 6, 7, d, Tag.MAIN, Tag.SIDE, Tag.SIDE, Tag.SIDE));
        k.add(box("font", Kind.FONT, 7, 6, 7, d, Tag.MAIN, Tag.SIDE, Tag.SIDE, Tag.SIDE));
        k.add(box("arena", Kind.ARENA, 21, 12, 21, d, Tag.MAIN, Tag.MAIN, Tag.SIDE, Tag.SIDE));
        k.add(box("cabinet", Kind.CABINET, 7, 6, 7, d, Tag.MAIN, Tag.SIDE, Tag.SIDE, Tag.SIDE));
        k.add(box("cache", Kind.CACHE, 7, 6, 7, d, Tag.MAIN, Tag.SIDE, Tag.SIDE, Tag.SIDE));
        return k;
    }

    /** A box room with a socket in the middle of each side (north, east, south, west), tagged in that order. */
    static Room box(String id, Kind kind, int sx, int sy, int sz, String size, Tag n, Tag e, Tag s, Tag w) {
        return new Room(id, kind, sx, sy, sz, List.of(
                new Socket(sx / 2, 1, 0, Facing.NORTH, size, n),
                new Socket(sx - 1, 1, sz / 2, Facing.EAST, size, e),
                new Socket(sx / 2, 1, sz - 1, Facing.SOUTH, size, s),
                new Socket(0, 1, sz / 2, Facing.WEST, size, w)), false);
    }
}
