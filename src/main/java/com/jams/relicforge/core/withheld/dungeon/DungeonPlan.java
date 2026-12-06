package com.jams.relicforge.core.withheld.dungeon;

import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Kind;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Room;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Socket;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A grown wing (Vault dungeons step 3): every room where it stands, the joins between them (some locked, some
 * secret), the main path from the entry to the arena, where each key lies, and the sockets left unused (walled).
 * Pure; {@link DungeonPlanner} grows it.
 *
 * @param main   room indices along the main path, entry first, arena last (the cabinet hangs off the arena)
 * @param keys   each key's id to the room it lies in
 * @param sealed unused sockets: {room, socket index}
 */
public record DungeonPlan(long seed, List<Placed> rooms, List<Link> links, List<Integer> main, Map<String, Integer> keys, List<int[]> sealed) {

    /**
     * A room set down: its template turned {@code rot} quarter turns clockwise (seen from above), its turned box's
     * lowest corner at x, y, z.
     */
    public record Placed(int index, Room room, int rot, int x, int y, int z) {
        public int sx() {
            return rot % 2 == 0 ? room.sx() : room.sz();
        }

        public int sy() {
            return room.sy();
        }

        public int sz() {
            return rot % 2 == 0 ? room.sz() : room.sx();
        }

        public Kind kind() {
            return room.kind();
        }

        /** A cell of the template, turned and set down. */
        public int[] at(int lx, int ly, int lz) {
            int[] c = turned(lx, lz, room.sx(), room.sz(), rot);
            return new int[] {x + c[0], y + ly, z + c[1]};
        }

        /** A socket's cell in the world. */
        public int[] cell(int socket) {
            Socket s = room.sockets().get(socket);
            return at(s.x(), s.y(), s.z());
        }

        public Facing facing(int socket) {
            return room.sockets().get(socket).facing().turn(rot);
        }

        public boolean overlaps(Placed o) {
            return x < o.x + o.sx() && o.x < x + sx() && y < o.y + o.sy() && o.y < y + sy() && z < o.z + o.sz() && o.z < z + sz();
        }

        public boolean contains(int px, int py, int pz) {
            return px >= x && px < x + sx() && py >= y && py < y + sy() && pz >= z && pz < z + sz();
        }
    }

    /** A join between room a's socket and room b's: locked by a key (or null), or secret. */
    public record Link(int a, int socketA, int b, int socketB, String lock, boolean secret) {
        public int other(int room) {
            return room == a ? b : a;
        }
    }

    /** (lx, lz) in a box sx by sz turned {@code rot} quarter turns clockwise: its place in the turned box. */
    public static int[] turned(int lx, int lz, int sx, int sz, int rot) {
        int x = lx, z = lz, w = sx, d = sz;
        for (int i = 0; i < Math.floorMod(rot, 4); i++) {
            int nx = d - 1 - z, nz = x;
            x = nx;
            z = nz;
            int t = w;
            w = d;
            d = t;
        }
        return new int[] {x, z};
    }

    public Placed room(int i) {
        return rooms.get(i);
    }

    /** Rooms of a kind. */
    public List<Placed> of(Kind k) {
        List<Placed> out = new ArrayList<>();
        for (Placed p : rooms) if (p.kind() == k) out.add(p);
        return out;
    }

    /**
     * Whether the wing can be walked whole from its entry, picking up keys as they're reached and opening a lock only
     * with its key in hand: every room is reached.
     */
    public boolean solvable() {
        return reach().size() == rooms.size();
    }

    /** The rooms reached from the entry with the keys found on the way. */
    public Set<Integer> reach() {
        Set<String> held = new HashSet<>();
        Set<Integer> seen = new HashSet<>();
        boolean more = true;
        while (more) {
            more = false;
            seen.clear();
            Deque<Integer> open = new ArrayDeque<>();
            open.add(0);
            seen.add(0);
            while (!open.isEmpty()) {
                int r = open.poll();
                for (Map.Entry<String, Integer> k : keys.entrySet()) if (k.getValue() == r && held.add(k.getKey())) more = true;
                for (Link l : links) {
                    if (l.a != r && l.b != r) continue;
                    if (l.lock != null && !held.contains(l.lock)) continue;
                    int o = l.other(r);
                    if (seen.add(o)) open.add(o);
                }
            }
        }
        return seen;
    }

    /** Whether any two rooms share a block. */
    public boolean overlapping() {
        for (int i = 0; i < rooms.size(); i++) for (int j = i + 1; j < rooms.size(); j++) if (rooms.get(i).overlaps(rooms.get(j))) return true;
        return false;
    }

    /** Whether every join meets face to face: its sockets side by side, facing each other, the same size. */
    public boolean joinsMeet() {
        for (Link l : links) {
            Placed a = rooms.get(l.a), b = rooms.get(l.b);
            int[] ca = a.cell(l.socketA), cb = b.cell(l.socketB);
            Facing fa = a.facing(l.socketA);
            if (b.facing(l.socketB) != fa.opposite()) return false;
            if (ca[0] + fa.dx != cb[0] || ca[1] + fa.dy != cb[1] || ca[2] + fa.dz != cb[2]) return false;
            if (!a.room().sockets().get(l.socketA).size().equals(b.room().sockets().get(l.socketB).size())) return false;
        }
        return true;
    }

    /** {min x, min y, min z, max x, max y, max z} round every room. */
    public int[] bounds() {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Placed p : rooms) {
            b[0] = Math.min(b[0], p.x); b[1] = Math.min(b[1], p.y); b[2] = Math.min(b[2], p.z);
            b[3] = Math.max(b[3], p.x + p.sx() - 1); b[4] = Math.max(b[4], p.y + p.sy() - 1); b[5] = Math.max(b[5], p.z + p.sz() - 1);
        }
        return b;
    }

    /** Each room's distance from the entry in joins (any join, locked or secret), -1 if unjoined. */
    public int[] depths() {
        int[] d = new int[rooms.size()];
        java.util.Arrays.fill(d, -1);
        if (rooms.isEmpty()) return d;
        Deque<Integer> open = new ArrayDeque<>(List.of(0));
        d[0] = 0;
        while (!open.isEmpty()) {
            int r = open.poll();
            for (Link l : links) {
                if (l.a != r && l.b != r) continue;
                int o = l.other(r);
                if (d[o] >= 0) continue;
                d[o] = d[r] + 1;
                open.add(o);
            }
        }
        return d;
    }

    /** The sockets of {@code room} whose joins lead on, away from the entry (not secret ones). */
    public List<Integer> onward(int room) {
        int[] d = depths();
        List<Integer> out = new ArrayList<>();
        for (Link l : links) {
            if (l.secret || l.a != room && l.b != room) continue;
            int o = l.other(room);
            if (d[o] > d[room]) out.add(l.a == room ? l.socketA : l.socketB);
        }
        return out;
    }

    /**
     * Create-tier plan 03 phase C: one-way shortcuts. A socket nothing joins, in a room three joins or more from the
     * entry, that faces a nearer room's wall straight on (side by side, or across up to {@link #SHORTCUT_REACH} blocks of
     * open ground no room stands in) with that room's floor level with it, as {deep room, its socket, near room, the
     * cell just inside the near room's wall (x, y, z), passage length}: the wing digs through there and hangs a door
     * that opens only from the deep side, a way back
     * toward the entry once you're through. The near room must be at least three joins nearer. Never from or into a
     * cache, an arena or an entry; no room in more than one; the longest way saved first.
     */
    public List<int[]> shortcuts(int max) {
        int[] d = depths();
        List<int[]> found = new ArrayList<>();
        for (int[] s : sealed) {
            Placed a = rooms.get(s[0]);
            Facing f = a.facing(s[1]);
            if (f.vertical() || d[s[0]] < 0 || !shortcutRoom(a)) continue;
            int[] c = a.cell(s[1]);
            for (Placed b : rooms) {
                if (b.index == a.index || d[b.index] < 0 || d[s[0]] - d[b.index] < 3 || !shortcutRoom(b) || b.room().drawn()) continue;
                int[] in = through(b, rooms, c, f);
                if (in != null) {
                    found.add(new int[] {s[0], s[1], b.index, in[0], in[1], in[2], in[3]});
                    break;
                }
            }
        }
        found.sort((x, y) -> {
            int gx = d[x[0]] - d[x[2]], gy = d[y[0]] - d[y[2]];
            return gx != gy ? Integer.compare(gy, gx) : x[0] != y[0] ? Integer.compare(x[0], y[0]) : Integer.compare(x[1], y[1]);
        });
        List<int[]> out = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        for (int[] f : found) {
            if (out.size() >= max || used.contains(f[0]) || used.contains(f[2])) continue;
            used.add(f[0]);
            used.add(f[2]);
            out.add(f);
        }
        return out;
    }

    /**
     * Where a cut from socket cell {@code c} facing {@code f} comes out inside {@code b}: b's wall one or two blocks
     * on, its inside the block after, its floor level with the socket's bottom, the whole three wide opening in a
     * straight run of b's wall clear of its corners. Null if it doesn't.
     */
    static int[] through(Placed b, List<Placed> all, int[] c, Facing f) {
        for (int gap = 1; gap <= SHORTCUT_REACH; gap++) {
            int wx = c[0] + f.dx * gap, wz = c[2] + f.dz * gap, y = c[1];
            if (!b.contains(wx, y, wz)) {
                if (tunnelClear(all, wx, y, wz, f)) continue;   // open ground between: a passage is dug through it
                return null;
            }
            int lx = wx - b.x, ly = y - b.y, lz = wz - b.z;
            if (ly != 1 || ly + 2 >= b.sy() - 1) return null;
            boolean xWall = lx == 0 || lx == b.sx() - 1, zWall = lz == 0 || lz == b.sz() - 1;
            if (f.dx != 0 ? !xWall : !zWall) return null;
            int along = f.dx != 0 ? lz : lx, len = f.dx != 0 ? b.sz() : b.sx();
            if (along < 3 || along > len - 4) return null;
            int ix = wx + f.dx, iz = wz + f.dz;
            return b.contains(ix, y, iz) ? new int[] {ix, y, iz, gap - 1} : null;
        }
        return null;
    }

    /** How far a shortcut's passage may run between two rooms' walls. */
    public static final int SHORTCUT_REACH = 14;

    /** No room in a passage's slice five wide and five tall round its middle cell (floor, walls and roof included). */
    static boolean tunnelClear(List<Placed> all, int x, int y, int z, Facing f) {
        int ax = f.dx == 0 ? 1 : 0, az = f.dz == 0 ? 1 : 0;
        for (Placed p : all) for (int a = -2; a <= 2; a++) for (int h = -1; h <= 3; h++)
            if (p.contains(x + ax * a, y + h, z + az * a)) return false;
        return true;
    }

    static boolean shortcutRoom(Placed p) {
        return p.kind() != Kind.CACHE && p.kind() != Kind.ARENA && p.kind() != Kind.ENTRY;
    }

    /** Rooms that aren't code-drawn corridors (what "15-30 rooms" counts). */
    public int roomCount() {
        int n = 0;
        for (Placed p : rooms) if (!p.room().drawn()) n++;
        return n;
    }
}
