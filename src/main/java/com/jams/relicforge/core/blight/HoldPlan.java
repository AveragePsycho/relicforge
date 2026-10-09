package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A Hold's floors (part 2, step 1 of project files blight/blight-dungeons-design.md): a Hive that has fed long enough
 * digs in, and its floors are grown passages of comb chambers. The first floor is carved into the world under its
 * Heart; deeper ones are grown in the pocket behind a resin seal (Jams's answer 9C).
 *
 * <p>A floor is rooms joined by tunnels: an entry (where you arrive), Nests (its population), Larders (cocooned
 * victims), Guts (a resin floor that burns, a resin wall to cut through), Choirs (creatures that call the whole floor
 * when they see you), an Ossuary (a loot cache, sealed until the Knot is cut) and the Knot chamber, the farthest room,
 * whose Knot holds shut the seal down. Pure and seeded: the same Hold, floor and strain always grow the same floor.
 * Positions are blocks from the floor's origin; a room is a hex prism {@code rx} out to its corners, {@code ry} up
 * to its faceted roof, its floor at {@code y}.
 */
public final class HoldPlan {
    private HoldPlan() {}

    public enum Room { ENTRY, NEST, LARDER, GUT, CHOIR, OSSUARY, KNOT }

    public record Chamber(Room type, int x, int y, int z, int rx, int ry) {
        /** Whether two chambers (with a wall of {@code gap} between) overlap. */
        boolean touches(Chamber o, int gap) {
            long dx = x - o.x, dz = z - o.z;
            int need = rx + o.rx + gap;
            return dx * dx + dz * dz < (long) need * need && Math.abs(y - o.y) < ry + o.ry + gap;
        }
    }

    /** A tunnel between chambers {@code a} and {@code b} (indexes); {@code walled}: a resin wall to cut through. */
    public record Tunnel(int a, int b, boolean walled) {}

    public record Floor(int index, List<Chamber> chambers, List<Tunnel> tunnels) {
        public Chamber entry() {
            return chambers.get(0);
        }

        public int knot() {
            for (int i = 0; i < chambers.size(); i++) if (chambers.get(i).type == Room.KNOT) return i;
            return -1;
        }

        public int ossuary() {
            for (int i = 0; i < chambers.size(); i++) if (chambers.get(i).type == Room.OSSUARY) return i;
            return -1;
        }

        /** Every chamber linked to {@code i}. */
        public List<Integer> links(int i) {
            List<Integer> out = new ArrayList<>();
            for (Tunnel t : tunnels) {
                if (t.a == i) out.add(t.b);
                else if (t.b == i) out.add(t.a);
            }
            return out;
        }

        /** Tunnel steps from the entry to each chamber (-1 unreachable). */
        public int[] depths() {
            int[] d = new int[chambers.size()];
            java.util.Arrays.fill(d, -1);
            d[0] = 0;
            Deque<Integer> q = new ArrayDeque<>(List.of(0));
            while (!q.isEmpty()) {
                int c = q.poll();
                for (int n : links(c)) {
                    if (d[n] >= 0) continue;
                    d[n] = d[c] + 1;
                    q.add(n);
                }
            }
            return d;
        }
    }

    /** Food a Hive must have eaten, and ticks it must have lived (a day), before it digs in. */
    public static final int DIG_FOOD = 40;
    public static final long DIG_AGE = 24_000;
    /** How far below its Heart the first floor's rooms sit. */
    public static final int FIRST_DEPTH = 18;
    /** Tunnel size, and the wall left round every room and tunnel. */
    public static final int TUNNEL_WIDTH = 3, TUNNEL_HEIGHT = 4, WALL = 2;

    /** How many floors a Hold of {@code strain} has: 1, one more every 30 strain, up to 5. */
    public static int floors(int strain) {
        return Math.min(5, 1 + Math.max(0, strain) / 30);
    }

    /** Rooms on floor {@code index} (0 = the first): 6, one more a floor deeper and every 40 strain, up to 12. */
    public static int rooms(int index, int strain) {
        return Math.min(12, 6 + index + Math.max(0, strain) / 40);
    }

    private static final int[][] HEX = {{2, 0}, {1, 2}, {-1, 2}, {-2, 0}, {-1, -2}, {1, -2}};

    /** Grows floor {@code index} of the Hold with {@code seed}. */
    public static Floor floor(long seed, int index, int strain) {
        SeededRandom rng = new SeededRandom(seed * 0x9E3779B97F4A7C15L + index * 7919L + 1);
        int want = rooms(index, strain);
        List<Chamber> rooms = new ArrayList<>();
        List<Tunnel> tunnels = new ArrayList<>();
        rooms.add(new Chamber(Room.ENTRY, 0, 0, 0, 5, 4));
        int flat = index == 0 ? 2 : 4; // the first floor keeps to its depth; the pocket's wander up and down
        for (int tries = 0; rooms.size() < want && tries < 400; tries++) {
            // Grow from a recent room mostly, so the floor branches and reaches out.
            int from = rooms.size() - 1 - Math.min(rooms.size() - 1, (int) Math.floor(Math.pow(rng.nextDouble(), 1.6) * rooms.size()));
            Chamber f = rooms.get(from);
            int[] dir = HEX[rng.nextInt(HEX.length)];
            int rx = 4 + rng.nextInt(3), ry = 4 + rng.nextInt(3);
            double len = (f.rx + rx + 5 + rng.nextInt(5)) / Math.hypot(dir[0], dir[1]);
            Chamber c = new Chamber(Room.NEST, f.x + (int) Math.round(dir[0] * len), f.y + rng.nextInt(2 * flat + 1) - flat,
                    f.z + (int) Math.round(dir[1] * len), rx, ry);
            boolean clear = true;
            for (Chamber o : rooms) if (c.touches(o, WALL * 2)) clear = false;
            if (!clear) continue;
            rooms.add(c);
            tunnels.add(new Tunnel(from, rooms.size() - 1, false));
        }
        // A few loops, so it isn't one corridor.
        for (int i = 0; i < rooms.size(); i++) {
            for (int j = i + 1; j < rooms.size(); j++) {
                Chamber a = rooms.get(i), b = rooms.get(j);
                double d = Math.hypot(a.x - b.x, a.z - b.z);
                if (d > a.rx + b.rx + 10 || linked(tunnels, i, j) || !rng.chance(0.3)) continue;
                tunnels.add(new Tunnel(i, j, false));
            }
        }
        Floor floor = new Floor(index, rooms, tunnels);
        int[] depth = floor.depths();
        // The Knot: the farthest room (made big); the Ossuary: a dead end, the one nearest the Knot.
        int knot = 1;
        for (int i = 1; i < rooms.size(); i++) if (depth[i] > depth[knot]) knot = i;
        Chamber k = rooms.get(knot);
        rooms.set(knot, new Chamber(Room.KNOT, k.x, k.y, k.z, Math.max(k.rx, 6), Math.max(k.ry, 6)));
        int ossuary = -1;
        double best = Double.MAX_VALUE;
        for (int i = 1; i < rooms.size(); i++) {
            if (i == knot || floor.links(i).size() != 1) continue;
            Chamber c = rooms.get(i);
            double d = Math.hypot(c.x - k.x, c.z - k.z);
            if (d < best) {
                best = d;
                ossuary = i;
            }
        }
        if (ossuary < 0) {
            // No dead end (a small, looped floor): the Ossuary buds off the room nearest the Knot.
            List<Integer> near = new ArrayList<>();
            for (int i = 1; i < rooms.size(); i++) if (i != knot) near.add(i);
            near.sort((x, y) -> Double.compare(Math.hypot(rooms.get(x).x - k.x, rooms.get(x).z - k.z),
                    Math.hypot(rooms.get(y).x - k.x, rooms.get(y).z - k.z)));
            near.add(knot);
            outer:
            for (int from : near) {
                Chamber f = rooms.get(from);
                for (int d = 0; d < HEX.length; d++) {
                    int[] dir = HEX[(d + from) % HEX.length];
                    double len = (f.rx + 4 + 6) / Math.hypot(dir[0], dir[1]);
                    Chamber c = new Chamber(Room.OSSUARY, f.x + (int) Math.round(dir[0] * len), f.y, f.z + (int) Math.round(dir[1] * len), 4, 3);
                    boolean clear = true;
                    for (Chamber o : rooms) if (c.touches(o, WALL * 2)) clear = false;
                    if (!clear) continue;
                    rooms.add(c);
                    tunnels.add(new Tunnel(from, rooms.size() - 1, false));
                    ossuary = rooms.size() - 1;
                    depth = java.util.Arrays.copyOf(depth, rooms.size());
                    depth[ossuary] = depth[from] + 1;
                    break outer;
                }
            }
        }
        if (ossuary > 0) {
            Chamber o = rooms.get(ossuary);
            rooms.set(ossuary, new Chamber(Room.OSSUARY, o.x, o.y, o.z, Math.min(o.rx, 4), Math.min(o.ry, 3)));
        }
        // The rest: mostly Nests, with Larders, Guts and Choirs between.
        boolean nest = false;
        for (int i = 1; i < rooms.size(); i++) {
            Chamber c = rooms.get(i);
            if (c.type != Room.NEST) continue;
            double r = rng.nextDouble();
            Room t = r < 0.42 ? Room.NEST : r < 0.62 ? Room.LARDER : r < 0.8 ? Room.GUT : Room.CHOIR;
            if (t == Room.NEST) nest = true;
            rooms.set(i, new Chamber(t, c.x, c.y, c.z, c.rx, c.ry));
        }
        if (!nest) {
            for (int i = 1; i < rooms.size(); i++) {
                Chamber c = rooms.get(i);
                if (c.type == Room.KNOT || c.type == Room.OSSUARY) continue;
                rooms.set(i, new Chamber(Room.NEST, c.x, c.y, c.z, c.rx, c.ry));
                break;
            }
        }
        // A Gut on the way through is sealed by a resin wall to cut.
        for (int t = 0; t < tunnels.size(); t++) {
            Tunnel tu = tunnels.get(t);
            if (rooms.get(tu.b).type == Room.GUT && depth[tu.b] > depth[tu.a]) tunnels.set(t, new Tunnel(tu.a, tu.b, true));
        }
        return new Floor(index, List.copyOf(rooms), List.copyOf(tunnels));
    }

    private static boolean linked(List<Tunnel> tunnels, int a, int b) {
        for (Tunnel t : tunnels) if ((t.a == a && t.b == b) || (t.a == b && t.b == a)) return true;
        return false;
    }

    /** What a block of a room is: nothing (outside it), chitin, lit comb, or open air. */
    public enum Cell { NONE, SHELL, COMB, AIR }

    /**
     * A room's roof height at hex distance {@code hd} from its middle: {@code ry} over the middle, faceted down to
     * about six tenths of it at the walls (a hex pyramid, not a dome: Jams, 2026-10-09, the Blight builds, it doesn't
     * grow).
     */
    public static double roof(Chamber c, double hd) {
        double t = Math.max(0, hd / c.rx - 0.4) / 0.6;
        return c.ry + 0.5 - t * c.ry * 0.4;
    }

    /** Whether ({@code dx}, {@code dy}, {@code dz}) from a chamber's floor centre is inside it: a hex prism, faceted roof. */
    public static boolean inside(Chamber c, double dx, double dy, double dz) {
        if (dy < 0) return false;
        double hd = ThronePlan.hex(dx, dz);
        return hd <= c.rx + 0.3 && dy < roof(c, hd);
    }

    /**
     * A room's block at ({@code dx}, {@code dy}, {@code dz}) from its floor centre, walls included. The protomolecule's
     * built look: lit comb columns up the six corners, ribs round the walls (lit at intervals), six spokes under the
     * roof running in from the corners, a floor inlaid with nested hex rings of comb.
     */
    public static Cell cell(Chamber c, int dx, int dy, int dz) {
        double hd = ThronePlan.hex(dx, dz);
        if (inside(c, dx, dy, dz)) {
            boolean skin = hd > c.rx - 0.7;
            double corner = 9;
            for (int k = 0; k < 6; k++) {
                double a = k * Math.PI / 3, cos = Math.cos(a), sin = Math.sin(a);
                if (dx * cos + dz * sin <= 0) continue;
                corner = Math.min(corner, Math.abs(-sin * dx + cos * dz));
            }
            if (skin && corner < 0.6) return Cell.COMB;
            if (skin) {
                int ribs = 6 * Math.max(2, c.rx / 2);
                double rib = Math.abs(frac(Math.atan2(dz, dx) / (Math.PI * 2) * ribs) - 0.5);
                if (rib > 0.38) return dy % 3 == 1 && rib > 0.45 ? Cell.COMB : Cell.SHELL;
            }
            if (!inside(c, dx, dy + 1, dz) && hd > 1.2 && corner < 0.6) {
                return Math.floorMod((int) Math.round(hd), 2) == 0 ? Cell.COMB : Cell.SHELL;
            }
            return Cell.AIR;
        }
        if (dy == -1 && hd <= c.rx + 0.3) {
            int ring = (int) Math.round(hd);
            return ring > 0 && ring % 3 == 0 ? Cell.COMB : Cell.SHELL;
        }
        // The wall: WALL thick all round, over the faceted roof too (its height a WALL in from here, and WALL more).
        return dy >= -WALL && hd <= c.rx + 0.3 + WALL && dy < roof(c, Math.max(0, hd - WALL)) + WALL ? Cell.SHELL : Cell.NONE;
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    /** How many creatures a room holds: a Nest 3 + strain/30 (max 7), a Choir 2, the Knot's guard 2; others none. */
    public static int population(Room type, int strain) {
        return switch (type) {
            case NEST -> Math.min(7, 3 + Math.max(0, strain) / 30);
            case CHOIR, KNOT -> 2;
            default -> 0;
        };
    }

    /** Cocoons in a Larder. */
    public static int cocoons(int strain) {
        return Math.min(8, 3 + Math.max(0, strain) / 25);
    }

    /** Rune traps cut into a floor's rooms: 2, one more a floor down and every 40 strain, up to 10. */
    public static int traps(int index, int strain) {
        return Math.min(10, 2 + index + Math.max(0, strain) / 40);
    }

    /** How dangerous a floor's traps are (0 to 4, as rune trap sites): 1, one more a floor down and every 50 strain. */
    public static int trapDanger(int index, int strain) {
        return Math.min(4, 1 + index + Math.max(0, strain) / 50);
    }

    /** Strain of a floor's creatures: the Hold's, plus 8 a floor deeper. */
    public static int floorStrain(int strain, int index) {
        return Math.max(0, strain) + 8 * index;
    }
}
