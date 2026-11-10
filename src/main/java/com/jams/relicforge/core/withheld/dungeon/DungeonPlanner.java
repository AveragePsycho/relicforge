package com.jams.relicforge.core.withheld.dungeon;

import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Kind;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Room;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Socket;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit.Tag;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan.Link;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan.Placed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Grows a Vault's wing from its suite's kit (Vault dungeons step 3; Jams 2026-11-07 all A: 15-30 rooms, a fresh layout
 * each week). The way lock-and-key dungeon generators work: a main path from the entry to the arena (8-14 rooms, a
 * cabinet past the arena), one to three locks on it, and for each lock a branch off the path before it ending in its
 * key; then side rooms until the wing is big enough, a loop or two between rooms on the same side of every lock, and a
 * Conservator room behind a secret join with its Font somewhere in the wing. Rooms join socket to socket, face to face,
 * the same size; code-drawn corridors fill gaps. Collisions are checked on a coarse 8-block grid, then exactly.
 * Deterministic in its seed. Pure.
 */
public final class DungeonPlanner {
    private DungeonPlanner() {}

    /** How big a wing grows. */
    public record Shape(int minRooms, int maxRooms, int minMain, int maxMain, int reach, int depth) {
        /** Jams's answer to Q2: 15-30 rooms, a main path of 8-14; within 160 blocks of the entry, 40 up or down. */
        public static final Shape WING = new Shape(15, 30, 8, 14, 160, 40);
    }

    /** Fresh tries before giving up (each on the next seed along). */
    static final int TRIES = 60;
    /** Tries per room set down. */
    static final int PICKS = 24;
    /** Coarse collision grid. */
    static final int GRID = 8;

    /** The wing for {@code seed}, or null if the kit can't make one (the caller keeps last week's). */
    public static DungeonPlan grow(DungeonKit kit, long seed, Shape shape) {
        for (int t = 0; t < TRIES; t++) {
            DungeonPlan p = new Growth(kit, seed, seed * 31 + t, shape).run();
            if (p != null) return p;
        }
        return null;
    }

    /** A wing's seed: the world's roll, the suite, and the week. */
    public static long seed(long roll, int suite, long week) {
        long h = roll * 0x9E3779B97F4A7C15L + suite * 0xC2B2AE3D27D4EB4FL + week * 0x165667B19E3779F9L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        return h ^ (h >>> 32);
    }

    /** One try. */
    private static final class Growth {
        final DungeonKit kit;
        final long seed;
        final Random rng;
        final Shape shape;
        final List<Placed> rooms = new ArrayList<>();
        final List<Link> links = new ArrayList<>();
        final Map<String, Integer> keys = new LinkedHashMap<>();
        /** Sockets taken: room to socket indices. */
        final Map<Integer, Set<Integer>> used = new HashMap<>();
        /** How many locks lie between the entry and each room. */
        final Map<Integer, Integer> zone = new HashMap<>();
        final Map<Long, List<Integer>> grid = new HashMap<>();

        Growth(DungeonKit kit, long seed, long tried, Shape shape) {
            this.kit = kit;
            this.seed = seed;
            this.rng = new Random(tried);
            this.shape = shape;
        }

        DungeonPlan run() {
            if (!kit.has(Kind.ENTRY) || !kit.has(Kind.ARENA)) return null;
            Room entry = pick(kit.of(Kind.ENTRY));
            set(new Placed(0, entry, rng.nextInt(4), 0, 0, 0), 0);
            List<Integer> main = new ArrayList<>(List.of(0));
            int length = shape.minMain() + rng.nextInt(shape.maxMain() - shape.minMain() + 1);
            int lockCount = Math.min(kit.has(Kind.LOCK) && kit.has(Kind.KEY) ? 3 : 0, 1 + rng.nextInt(length >= 11 ? 3 : 2));
            List<Integer> lockAt = lockSlots(length, lockCount);
            int locks = 0;
            for (int i = 1; i < length; i++) {
                Kind k = i == length - 1 ? Kind.ARENA : lockAt.contains(i) ? Kind.LOCK : pathKind();
                // The join out of a lock room is the locked one.
                int prev = main.get(main.size() - 1);
                String lock = rooms.get(prev).kind() == Kind.LOCK ? "key_" + locks : null;
                Integer r = attach(prev, k, Tag.MAIN, lock, false, zone.get(prev) + (lock != null ? 1 : 0));
                if (r == null) r = bridge(prev, k, lock, zone.get(prev) + (lock != null ? 1 : 0));
                if (r == null) return null;
                if (lock != null) locks++;
                main.add(r);
            }
            int arena = main.get(main.size() - 1);
            if (kit.has(Kind.CABINET) && attach(arena, Kind.CABINET, Tag.MAIN, null, false, zone.get(arena)) == null
                    && bridge(arena, Kind.CABINET, null, zone.get(arena)) == null) return null;
            // Each lock's key: a branch off the main path between the last lock and this one.
            int lockNo = 0;
            for (int i = 0; i < main.size(); i++) {
                if (rooms.get(main.get(i)).kind() != Kind.LOCK) continue;
                int from = 0;
                for (int j = i - 1; j >= 0; j--) if (rooms.get(main.get(j)).kind() == Kind.LOCK) {
                    from = j + 1;
                    break;
                }
                if (!branch(main.subList(from, i + 1), "key_" + lockNo)) return null;
                lockNo++;
            }
            // Side rooms until it's big enough.
            int stuck = 0;
            while (count() < shape.minRooms() && stuck < 200) {
                int at = rng.nextInt(rooms.size());
                Kind k = rooms.get(at).kind();
                if (k == Kind.ARENA || k == Kind.CABINET || k == Kind.CONSERVATOR || k == Kind.CACHE) {
                    stuck++;
                    continue;
                }
                Kind side = rng.nextInt(3) == 0 ? Kind.REST : rng.nextBoolean() ? Kind.PUZZLE : Kind.JUNCTION;
                if (!kit.has(side) || side == Kind.REST && of(Kind.REST) >= 2) side = Kind.JUNCTION;
                // A kind the wing hasn't shown every room of yet, before more of one it has.
                if (side != Kind.REST && !fresh(side)) {
                    Kind other = side == Kind.PUZZLE ? Kind.JUNCTION : Kind.PUZZLE;
                    if (fresh(other)) side = other;
                }
                if (attach(at, side, Tag.SIDE, null, false, zone.get(at)) == null) stuck++;
            }
            if (count() < shape.minRooms()) return null;
            // The Conservator behind a secret join, and the Font that feeds it somewhere in the wing.
            if (kit.has(Kind.CONSERVATOR) && !hidden(Kind.CONSERVATOR)) return null;
            if (kit.has(Kind.FONT) && !hidden(Kind.FONT)) return null;
            // A cache or two behind secret joins (rf797): what a wing's dead ends and odd walls are worth searching for.
            if (kit.has(Kind.CACHE)) for (int i = 1 + rng.nextInt(2); i > 0 && count() < shape.maxRooms(); i--) hidden(Kind.CACHE);
            if (count() > shape.maxRooms()) return null;
            loops(1 + rng.nextInt(2));
            List<int[]> sealed = new ArrayList<>();
            for (Placed p : rooms) {
                for (int s = 0; s < p.room().sockets().size(); s++) {
                    if (!used.getOrDefault(p.index(), Set.of()).contains(s)) sealed.add(new int[] {p.index(), s});
                }
            }
            DungeonPlan plan = new DungeonPlan(seed, List.copyOf(rooms), List.copyOf(links), List.copyOf(main), Map.copyOf(keys), sealed);
            return plan.solvable() ? plan : null;
        }

        /** Whether the kit has a room of this kind the wing has none of yet. */
        boolean fresh(Kind k) {
            for (Room r : kit.of(k)) {
                boolean used = false;
                for (Placed p : rooms) if (p.room() == r) used = true;
                if (!used) return true;
            }
            return false;
        }

        int of(Kind k) {
            int n = 0;
            for (Placed p : rooms) if (p.kind() == k) n++;
            return n;
        }

        int count() {
            int n = 0;
            for (Placed p : rooms) if (!p.room().drawn()) n++;
            return n;
        }

        Kind pathKind() {
            int r = rng.nextInt(10);
            Kind k = r < 4 ? Kind.PUZZLE : r < 7 ? Kind.JUNCTION : Kind.CORRIDOR;
            return kit.has(k) ? k : Kind.JUNCTION;
        }

        /** Where the locks go on a path {@code length} long: spread out, never the first two rooms or the arena. */
        List<Integer> lockSlots(int length, int n) {
            List<Integer> out = new ArrayList<>();
            if (n == 0) return out;
            int span = length - 4;
            for (int i = 0; i < n; i++) {
                int at = 3 + (span * (i + 1)) / (n + 1);
                if (!out.contains(at) && at < length - 1) out.add(at);
            }
            return out;
        }

        /** A branch off one of {@code along} (the main path between locks), 0-2 rooms long, ending in {@code key}'s room. */
        boolean branch(List<Integer> along, String key) {
            for (int t = 0; t < PICKS; t++) {
                int from = along.get(rng.nextInt(along.size()));
                int z = zone.get(from);
                int at = from;
                int steps = rng.nextInt(3);
                boolean ok = true;
                for (int s = 0; s < steps && ok; s++) {
                    Integer r = attach(at, kit.has(Kind.PUZZLE) && rng.nextBoolean() ? Kind.PUZZLE : Kind.JUNCTION, Tag.SIDE, null, false, z);
                    if (r == null) ok = false;
                    else at = r;
                }
                Integer k = attach(at, Kind.KEY, Tag.SIDE, null, false, z);
                if (k == null) k = bridge(at, Kind.KEY, null, z);
                if (k != null) {
                    keys.put(key, k);
                    return true;
                }
            }
            return false;
        }

        /** A room of {@code kind} hung off any room by a secret join (a secret socket where there is one). */
        boolean hidden(Kind kind) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < rooms.size(); i++) order.add(i);
            Collections.shuffle(order, rng);
            for (Tag want : new Tag[] {Tag.SECRET, Tag.SIDE}) {
                for (int from : order) {
                    Kind k = rooms.get(from).kind();
                    if (k == Kind.ARENA || k == Kind.CABINET || k == Kind.CONSERVATOR || k == Kind.FONT || k == Kind.CACHE || rooms.get(from).room().drawn()) continue;
                    if (attachVia(from, kind, want, null, kind == Kind.CONSERVATOR || kind == Kind.CACHE, zone.get(from)) != null) return true;
                }
            }
            return false;
        }

        Integer attach(int from, Kind kind, Tag tag, String lock, boolean secret, int z) {
            Integer r = attachVia(from, kind, tag, lock, secret, z);
            // A main or side join can use any socket that isn't secret.
            if (r == null && tag == Tag.MAIN) r = attachVia(from, kind, Tag.SIDE, lock, secret, z);
            if (r == null && tag == Tag.SIDE) r = attachVia(from, kind, Tag.MAIN, lock, secret, z);
            return r;
        }

        /** Sets a room of {@code kind} against one of {@code from}'s open {@code tag} sockets; its index, or null. */
        Integer attachVia(int from, Kind kind, Tag tag, String lock, boolean secret, int z) {
            List<Room> pool = kind == Kind.CORRIDOR && !kit.has(Kind.CORRIDOR) ? List.of() : kit.of(kind);
            if (pool.isEmpty()) return null;
            Placed a = rooms.get(from);
            List<Integer> open = open(from, tag);
            if (open.isEmpty()) return null;
            for (int t = 0; t < PICKS; t++) {
                int sa = open.get(rng.nextInt(open.size()));
                Room room = pick(pool);
                Integer r = fit(a, sa, room, lock, secret, z);
                if (r != null) return r;
            }
            return null;
        }

        /**
         * A code-drawn corridor (straight, 3 to 9 long, or a bend) out of {@code from} and then a room of {@code kind}
         * on its far end: for when nothing fits flush.
         */
        Integer bridge(int from, Kind kind, String lock, int z) {
            Placed a = rooms.get(from);
            List<Integer> open = open(from, Tag.MAIN);
            open.addAll(open(from, Tag.SIDE));
            if (open.isEmpty() || kit.of(kind).isEmpty()) return null;
            for (int t = 0; t < PICKS; t++) {
                int sa = open.get(rng.nextInt(open.size()));
                Socket s = a.room().sockets().get(sa);
                if (s.facing().vertical()) continue;
                Room c = rng.nextInt(3) == 0 ? DungeonKit.bend(s.size()) : DungeonKit.corridor(s.size(), 3 + rng.nextInt(7));
                int before = rooms.size();
                Integer cr = fit(a, sa, c, lock, false, z);
                if (cr == null) continue;
                Integer r = attachVia(cr, kind, Tag.MAIN, null, false, z);
                if (r != null) return r;
                undo(before);
            }
            return null;
        }

        /** Joins {@code room} to a's socket {@code sa}, turned and moved to meet it; its index, or null if it won't fit. */
        Integer fit(Placed a, int sa, Room room, String lock, boolean secret, int z) {
            Socket at = a.room().sockets().get(sa);
            Facing out = a.facing(sa);
            int[] cell = a.cell(sa);
            List<Integer> socks = new ArrayList<>();
            for (int i = 0; i < room.sockets().size(); i++) socks.add(i);
            Collections.shuffle(socks, rng);
            int[] rots = {0, 1, 2, 3};
            for (int i = 3; i > 0; i--) {
                int j = rng.nextInt(i + 1), tmp = rots[i];
                rots[i] = rots[j];
                rots[j] = tmp;
            }
            for (int sb : socks) {
                Socket s = room.sockets().get(sb);
                if (!s.size().equals(at.size()) || s.tag() == Tag.SECRET && !secret) continue;
                for (int rot : rots) {
                    if (s.facing().turn(rot) != out.opposite()) continue;
                    int[] local = DungeonPlan.turned(s.x(), s.z(), room.sx(), room.sz(), rot);
                    int x = cell[0] + out.dx - local[0], y = cell[1] + out.dy - s.y(), zz = cell[2] + out.dz - local[1];
                    Placed b = new Placed(rooms.size(), room, rot, x, y, zz);
                    if (!fits(b)) continue;
                    set(b, z);
                    used.computeIfAbsent(a.index(), k -> new HashSet<>()).add(sa);
                    used.computeIfAbsent(b.index(), k -> new HashSet<>()).add(sb);
                    links.add(new Link(a.index(), sa, b.index(), sb, lock, secret));
                    return b.index();
                }
            }
            return null;
        }

        /** Within reach of the entry, clear of every room. */
        boolean fits(Placed b) {
            if (Math.abs(b.x()) > shape.reach() || Math.abs(b.x() + b.sx()) > shape.reach() || Math.abs(b.z()) > shape.reach()
                    || Math.abs(b.z() + b.sz()) > shape.reach() || Math.abs(b.y()) > shape.depth() || Math.abs(b.y() + b.sy()) > shape.depth()) return false;
            for (long g : cells(b)) {
                for (int o : grid.getOrDefault(g, List.of())) if (rooms.get(o).overlaps(b)) return false;
            }
            return true;
        }

        void set(Placed p, int z) {
            rooms.add(p);
            zone.put(p.index(), z);
            for (long g : cells(p)) grid.computeIfAbsent(g, k -> new ArrayList<>()).add(p.index());
        }

        /** Takes back every room from index {@code size} on, and their joins. */
        void undo(int size) {
            while (rooms.size() > size) {
                Placed p = rooms.remove(rooms.size() - 1);
                zone.remove(p.index());
                used.remove(p.index());
                for (long g : cells(p)) {
                    List<Integer> l = grid.get(g);
                    if (l != null) l.remove((Integer) p.index());
                }
                for (int i = links.size() - 1; i >= 0; i--) {
                    Link l = links.get(i);
                    if (l.a() != p.index() && l.b() != p.index()) continue;
                    links.remove(i);
                    int o = l.other(p.index());
                    Set<Integer> u = used.get(o);
                    if (u != null) u.remove(o == l.a() ? l.socketA() : l.socketB());
                }
                keys.values().removeIf(k -> k == p.index());
            }
        }

        List<Long> cells(Placed p) {
            List<Long> out = new ArrayList<>();
            for (int gx = Math.floorDiv(p.x(), GRID); gx <= Math.floorDiv(p.x() + p.sx() - 1, GRID); gx++)
                for (int gy = Math.floorDiv(p.y(), GRID); gy <= Math.floorDiv(p.y() + p.sy() - 1, GRID); gy++)
                    for (int gz = Math.floorDiv(p.z(), GRID); gz <= Math.floorDiv(p.z() + p.sz() - 1, GRID); gz++)
                        out.add(((long) gx & 0x1FFFFF) << 42 | ((long) gy & 0x1FFFFF) << 21 | ((long) gz & 0x1FFFFF));
            return out;
        }

        List<Integer> open(int room, Tag tag) {
            List<Integer> out = new ArrayList<>();
            Placed p = rooms.get(room);
            Set<Integer> u = used.getOrDefault(room, Set.of());
            for (int s = 0; s < p.room().sockets().size(); s++) {
                if (!u.contains(s) && p.room().sockets().get(s).tag() == tag) out.add(s);
            }
            return out;
        }

        /**
         * Loops: two open sockets on rooms the same side of every lock that face each other across a straight gap of 3
         * to 9 blocks get a corridor between them, so the map isn't a tree.
         */
        void loops(int want) {
            int made = 0;
            List<int[]> open = new ArrayList<>();
            for (Placed p : rooms) {
                if (p.room().drawn() || p.kind() == Kind.CONSERVATOR || p.kind() == Kind.FONT || p.kind() == Kind.CABINET || p.kind() == Kind.CACHE) continue;
                for (int s : open(p.index(), Tag.SIDE)) open.add(new int[] {p.index(), s});
                for (int s : open(p.index(), Tag.MAIN)) open.add(new int[] {p.index(), s});
            }
            Collections.shuffle(open, rng);
            for (int i = 0; i < open.size() && made < want; i++) {
                for (int j = i + 1; j < open.size() && made < want; j++) {
                    int[] u = open.get(i), v = open.get(j);
                    if (u[0] == v[0] || !zone.get(u[0]).equals(zone.get(v[0]))) continue;
                    Placed a = rooms.get(u[0]), b = rooms.get(v[0]);
                    if (used.getOrDefault(u[0], Set.of()).contains(u[1]) || used.getOrDefault(v[0], Set.of()).contains(v[1])) continue;
                    Socket sa = a.room().sockets().get(u[1]), sb = b.room().sockets().get(v[1]);
                    Facing fa = a.facing(u[1]);
                    if (fa.vertical() || b.facing(v[1]) != fa.opposite() || !sa.size().equals(sb.size())) continue;
                    int[] ca = a.cell(u[1]), cb = b.cell(v[1]);
                    int gap = (cb[0] - ca[0]) * fa.dx + (cb[2] - ca[2]) * fa.dz - 1;
                    int side = (cb[0] - ca[0]) * fa.dz + (cb[2] - ca[2]) * fa.dx;
                    if (gap < 3 || gap > 9 || side != 0 || ca[1] != cb[1]) continue;
                    int before = rooms.size();
                    Integer c = fit(a, u[1], DungeonKit.corridor(sa.size(), gap), null, false, zone.get(u[0]));
                    if (c == null) continue;
                    Placed cp = rooms.get(c);
                    int far = links.get(links.size() - 1).socketB() == 0 ? 1 : 0;
                    int[] end = cp.cell(far);
                    Facing fe = cp.facing(far);
                    if (end[0] + fe.dx != cb[0] || end[1] != cb[1] || end[2] + fe.dz != cb[2]) {
                        undo(before);
                        continue;
                    }
                    used.computeIfAbsent(c, k -> new HashSet<>()).add(far);
                    used.computeIfAbsent(v[0], k -> new HashSet<>()).add(v[1]);
                    links.add(new Link(c, far, v[0], v[1], null, false));
                    made++;
                }
            }
        }

        /**
         * A room from the pool: three times in four one of those the wing has fewest of so far, so a wing shows its
         * whole kit before it repeats a room (rf797).
         */
        Room pick(List<Room> pool) {
            if (pool.size() < 2 || rng.nextInt(4) == 0) return pool.get(rng.nextInt(pool.size()));
            int least = Integer.MAX_VALUE;
            int[] n = new int[pool.size()];
            for (int i = 0; i < n.length; i++) {
                for (Placed p : rooms) if (p.room() == pool.get(i)) n[i]++;
                least = Math.min(least, n[i]);
            }
            List<Room> fresh = new ArrayList<>();
            for (int i = 0; i < n.length; i++) if (n[i] == least) fresh.add(pool.get(i));
            return fresh.get(rng.nextInt(fresh.size()));
        }
    }
}
