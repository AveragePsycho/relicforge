package com.jams.relicforge.core.blight.works;

import com.jams.relicforge.core.blight.HoldPlan;
import com.jams.relicforge.core.blight.ThronePlan;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A Hold's floor built as Works underground (rf224, the Works step 8; project file blight/blight-works-design.md
 * section 4): the same block set and the same kinds of machine as on the surface, indoors. Each room is plated, with
 * pillars at its corners, a glyph band and a faceted plated roof ribbed with truss, set in chitin; what it is shows in
 * what stands in it:
 * <ul>
 * <li>a Nest is a Foundry bay: a glyph print bed under a truss gantry with a lens hung over it, comb print cells round
 *     its walls;</li>
 * <li>a Larder is a Siphon's rendering pit: a grille-floored pit under a turning rotor and a hung lens;</li>
 * <li>a Gut is a Refinery hall: a membrane tank with a rotor turning in it, grille vent stacks at its corners;</li>
 * <li>a Choir is a Mast's resonator: a truss column ringed with rotors floor to roof, lenses standing round it;</li>
 * <li>the Ossuary is the Index: comb shelves all round its walls;</li>
 * <li>the Knot is the floor's regulator: every conduit on the floor runs in under its floor to the middle, under the
 *     Knot, a rotor turning over it.</li>
 * </ul>
 * Walkways are plated corridors ribbed with grilles, a hung lens at every rib, a conduit flush down the middle of the
 * floor; ducts are crawlways only Tenders fit, a vent at each end, the conduit in their floor. Pure: positions are
 * blocks from the floor's origin; the game lays the blocks, the resin, the Ossuary's doors and the fittings it owns
 * (the Knot, seals, cocoons, the cache).
 */
public final class HoldWorks {
    private HoldWorks() {}

    /**
     * A floor: its blocks ({@link Part#AIR} for what is hollowed), where resin goes (a Gut's floor, a walled walkway),
     * the Ossuary's doors, its conduit pipes, and the plating sleepers may be folded into.
     */
    public record Layout(Shape shape, List<int[]> resin, List<int[]> doors, List<int[]> pipes, List<int[]> plates) {}

    /** Blocks between a walkway's ribs. */
    public static final int RIB = 6;

    public static Layout floor(HoldPlan.Floor plan) {
        Builder b = new Builder();
        b.index = plan.index();
        List<HoldPlan.Chamber> cs = plan.chambers();
        int knot = plan.knot();
        // Each room's ways out: its walkways, and its duct (or, for the Knot, every duct coming in).
        List<List<double[]>> ways = new ArrayList<>();
        for (int i = 0; i < cs.size(); i++) {
            List<double[]> w = new ArrayList<>();
            for (int n : plan.links(i)) w.add(dir(cs.get(i), cs.get(n)));
            if (plan.ducts().contains(i) && knot >= 0) w.add(dir(cs.get(i), cs.get(knot)));
            if (i == knot) for (int d : plan.ducts()) w.add(dir(cs.get(i), cs.get(d)));
            ways.add(w);
        }
        for (int i = 0; i < cs.size(); i++) b.room(cs.get(i));
        for (int i = 0; i < cs.size(); i++) b.fit(cs.get(i), ways.get(i));
        int oss = plan.ossuary();
        for (HoldPlan.Tunnel t : plan.tunnels()) b.walkway(cs.get(t.a()), cs.get(t.b()), t.walled(), oss >= 0 ? cs.get(oss) : null);
        if (knot >= 0) for (int d : plan.ducts()) b.duct(cs.get(d), cs.get(knot));
        b.loosePipes();
        return new Layout(b.shape, b.resin, b.doors, b.pipes(), b.plates);
    }

    private static double[] dir(HoldPlan.Chamber a, HoldPlan.Chamber b) {
        double dx = b.x() - a.x(), dz = b.z() - a.z(), len = Math.max(1e-6, Math.hypot(dx, dz));
        return new double[]{dx / len, dz / len};
    }

    /** Distance from a room's middle (hex) at which its floor conduits stop: short of what stands in the middle. */
    static double stop(HoldPlan.Room r) {
        return switch (r) {
            case KNOT -> -1; // right in, under the Knot
            case LARDER -> 3.6; // to the pit's rim
            case GUT -> 2.4; // to the tank
            case NEST -> 2.2; // to the print bed
            default -> 1.5;
        };
    }

    private static final class Builder {
        final Shape shape = new Shape();
        final Set<Long> inside = new HashSet<>(), floors = new HashSet<>(), pipe = new HashSet<>();
        final List<int[]> resin = new ArrayList<>(), doors = new ArrayList<>(), plates = new ArrayList<>();
        /** The floor's depth: deeper floors arm more of their machinery (rf233). */
        int index;

        Part at(int x, int y, int z) {
            return shape.at(x, y, z);
        }

        /** An outer wall block: only where nothing is yet. */
        void rock(int x, int y, int z) {
            if (at(x, y, z) == null) shape.put(x, y, z, Part.CHITIN);
        }

        /** A lining block: over rock, never into a hollow. */
        void line(int x, int y, int z, Part p) {
            Part was = at(x, y, z);
            if (was == null || was == Part.CHITIN) shape.put(x, y, z, p);
        }

        /** A fitting in a room: only into its hollow. */
        void put(HoldPlan.Chamber c, int dx, int dy, int dz, Part p) {
            int x = c.x() + dx, y = c.y() + dy, z = c.z() + dz;
            if (inside.contains(Shape.key(x, y, z)) && at(x, y, z) == Part.AIR) shape.put(x, y, z, p);
        }

        // --- rooms ---------------------------------------------------------------------------------------------

        void room(HoldPlan.Chamber c) {
            int w = HoldPlan.WALL, r = c.rx() + w + 1;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    for (int dy = -w - 1; dy <= c.ry() + w + 1; dy++) {
                        if (!HoldPlan.inside(c, dx, dy, dz)) continue;
                        int x = c.x() + dx, y = c.y() + dy, z = c.z() + dz;
                        shape.put(x, y, z, Part.AIR);
                        inside.add(Shape.key(x, y, z));
                    }
                }
            }
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    double hd = ThronePlan.hex(dx, dz);
                    for (int dy = -w - 1; dy <= c.ry() + w + 1; dy++) {
                        if (HoldPlan.inside(c, dx, dy, dz) || HoldPlan.cell(c, dx, dy, dz) == HoldPlan.Cell.NONE) continue;
                        int x = c.x() + dx, y = c.y() + dy, z = c.z() + dz;
                        if (HoldPlan.inside(c, dx, dy + 1, dz)) {
                            // The floor: plating, glyph rings, a grille ring a step in from the wall.
                            int ring = (int) Math.round(hd);
                            Part p = ring == c.rx() - 1 ? Part.GRILLE : ring > 0 && ring % 3 == 0 ? Part.GLYPH : Part.PLATE;
                            line(x, y, z, p);
                            floors.add(Shape.key(x, y, z));
                        } else if (HoldPlan.inside(c, dx, dy - 1, dz)) {
                            line(x, y, z, Part.PLATE); // the roof
                        } else if (touches(c, dx, dy, dz)) {
                            boolean corner = corner(dx, dz) < 0.6;
                            Part p = corner ? Part.PILLAR : dy == 2 ? Part.GLYPH : Part.PLATE;
                            line(x, y, z, p);
                            if (p == Part.PLATE && dy >= 0) plates.add(new int[]{x, y, z});
                        } else {
                            rock(x, y, z);
                        }
                    }
                }
            }
        }

        static boolean touches(HoldPlan.Chamber c, int dx, int dy, int dz) {
            return HoldPlan.inside(c, dx + 1, dy, dz) || HoldPlan.inside(c, dx - 1, dy, dz) || HoldPlan.inside(c, dx, dy, dz + 1)
                    || HoldPlan.inside(c, dx, dy, dz - 1);
        }

        /** Distance across from the nearest of a hex room's six corner lines. */
        static double corner(double dx, double dz) {
            double best = 9;
            for (int k = 0; k < 6; k++) {
                double a = k * Math.PI / 3, cos = Math.cos(a), sin = Math.sin(a);
                if (dx * cos + dz * sin <= 0) continue;
                best = Math.min(best, Math.abs(-sin * dx + cos * dz));
            }
            return best;
        }

        /** The top of a room's hollow over (dx, dz). */
        static int top(HoldPlan.Chamber c, int dx, int dz) {
            int y = 0;
            while (HoldPlan.inside(c, dx, y + 1, dz)) y++;
            return y;
        }

        /** What stands in a room, kept clear of an aisle from every way in to the middle. */
        void fit(HoldPlan.Chamber c, List<double[]> ways) {
            int rx = c.rx(), top = top(c, 0, 0);
            java.util.function.BiPredicate<Integer, Integer> aisle = (dx, dz) -> {
                for (double[] w : ways) {
                    double along = dx * w[0] + dz * w[1], off = Math.abs(-w[1] * dx + w[0] * dz);
                    if (along > 0 && off < 2.2) return true;
                }
                return false;
            };
            // Ribs of truss under the roof along the six corner lines.
            for (int dx = -rx; dx <= rx; dx++) {
                for (int dz = -rx; dz <= rx; dz++) {
                    double hd = ThronePlan.hex(dx, dz);
                    if (hd < 1.5 || corner(dx, dz) >= 0.6 || !HoldPlan.inside(c, dx, 0, dz)) continue;
                    int t = top(c, dx, dz);
                    if (t >= 3) put(c, dx, t, dz, Part.TRUSS);
                }
            }
            switch (c.type()) {
                case ENTRY -> {
                    put(c, 0, top, 0, Part.ROTOR);
                    put(c, 0, top - 1, 0, Part.LENS_DOWN);
                    ring(c, 1.6, 2.4, Part.GLYPH); // rf233: a lit ring under the rotor
                }
                case NEST -> {
                    // The print bed in the floor, a gantry over it on two posts, a lens hung from its beam.
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) floor(c, dx, dz, Part.GLYPH);
                    // rf233: a ring of thorn cells round the bed; what it prints never minds them, you will.
                    ring(c, 1.6, 2.4, Part.THORN);
                    int beam = Math.min(top - 1, 4), span = rx - 2;
                    boolean alongX = ways.isEmpty() || Math.abs(ways.get(0)[1]) > Math.abs(ways.get(0)[0]);
                    for (int s = -span; s <= span; s++) {
                        int dx = alongX ? s : 0, dz = alongX ? 0 : s;
                        if (Math.abs(s) == span && !aisle.test(dx, dz)) for (int y = 0; y < beam; y++) put(c, dx, y, dz, Part.PILLAR);
                        put(c, dx, beam, dz, Part.TRUSS);
                    }
                    put(c, 0, beam - 1, 0, Part.LENS_DOWN);
                    // Comb print cells round the walls, where its creatures stand printed.
                    cells(c, aisle, Part.COMB, 1, rx - 0.6, rx - 1.6);
                }
                case LARDER -> {
                    // The pit: two deep, grille at its bottom, a step down one side; a grille rim; a rotor over it.
                    for (int dx = -3; dx <= 3; dx++) {
                        for (int dz = -3; dz <= 3; dz++) {
                            double hd = ThronePlan.hex(dx, dz);
                            int x = c.x() + dx, z = c.z() + dz;
                            if (hd <= 2.3) {
                                for (int y = -2; y <= -1; y++) {
                                    shape.put(x, c.y() + y, z, Part.AIR);
                                    floors.remove(Shape.key(x, c.y() + y, z));
                                }
                                shape.put(x, c.y() - 3, z, Part.GRILLE);
                            } else if (hd <= 3.3) {
                                for (int y = -3; y <= -2; y++) shape.put(x, c.y() + y, z, Part.PLATE);
                                floor(c, dx, dz, Part.GRILLE);
                            }
                        }
                    }
                    shape.put(c.x() + 2, c.y() - 2, c.z(), Part.PLATE); // a step to climb out by
                    put(c, 0, top, 0, Part.ROTOR);
                    put(c, 0, top - 1, 0, Part.LENS_DOWN);
                    // rf233: hooks of strut hung over the pit's rim, a lens at each, and a tether post deeper down.
                    for (int k = 0; k < 6; k++) {
                        double a = (k + 0.5) * Math.PI / 3;
                        int dx = (int) Math.round(Math.cos(a) * 2.6), dz = (int) Math.round(Math.sin(a) * 2.6);
                        int t = top(c, dx, dz);
                        if (t < 4) continue;
                        put(c, dx, t, dz, Part.STRUT);
                        put(c, dx, t - 1, dz, Part.STRUT);
                        put(c, dx, t - 2, dz, k % 2 == 0 ? Part.LENS_DOWN : Part.STRUT);
                    }
                }
                case GUT -> {
                    // A membrane tank with a rotor turning in it, capped; vent stacks at three corners.
                    int h = Math.max(2, top - 2);
                    for (int dx = -2; dx <= 2; dx++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            double r = Math.hypot(dx, dz);
                            if (r > 1.9) continue;
                            for (int y = 0; y < h; y++) put(c, dx, y, dz, r > 0.9 ? Part.MEMBRANE : y == h / 2 ? Part.ROTOR : Part.AIR);
                            put(c, dx, h, dz, Part.PLATE);
                        }
                    }
                    for (int k = 0; k < 6; k += 2) {
                        double a = k * Math.PI / 3;
                        int dx = (int) Math.round(Math.cos(a) * (rx - 1.5)), dz = (int) Math.round(Math.sin(a) * (rx - 1.5));
                        if (aisle.test(dx, dz)) continue;
                        int h2 = top(c, dx, dz) - 1;
                        for (int y = 0; y < h2; y++) put(c, dx, y, dz, Part.GRILLE);
                        // rf233: the stacks are capped with mortars that lob what the tank brews at whoever is below.
                        if (h2 >= 4 && (k == 0 || index >= 1)) put(c, dx, h2 - 1, dz, Part.MORTAR);
                    }
                }
                case CHOIR -> {
                    // A truss column floor to roof ringed with rotors; lenses standing round it.
                    for (int y = 0; y <= top; y++) put(c, 0, y, 0, y % 2 == 1 ? Part.ROTOR : Part.TRUSS);
                    for (int k = 0; k < 6; k++) {
                        double a = (k + 0.5) * Math.PI / 3;
                        int dx = (int) Math.round(Math.cos(a) * (rx - 2)), dz = (int) Math.round(Math.sin(a) * (rx - 2));
                        // rf233: the lenses that stand round it are turrets that wake when the Choir screams (one on the
                        // first floor, all of them deeper), on a pillar so they see over the floor.
                        if (aisle.test(dx, dz)) continue;
                        if (k % 2 == 0) {
                            boolean armed = k == 0 || index >= 1;
                            put(c, dx, 0, dz, armed ? Part.PILLAR : Part.LENS);
                            if (armed) put(c, dx, 1, dz, Part.TURRET);
                        } else {
                            put(c, dx, 0, dz, Part.COMB);
                        }
                    }
                    // Membrane baffles hung on the walls between the ribs: it listens.
                    for (int dx = -rx; dx <= rx; dx++) {
                        for (int dz = -rx; dz <= rx; dz++) {
                            double hd = ThronePlan.hex(dx, dz);
                            if (hd < rx - 1.1 || hd > rx - 0.4 || aisle.test(dx, dz) || corner(dx, dz) < 1.2) continue;
                            for (int y = 2; y <= Math.min(4, top(c, dx, dz) - 1); y++) put(c, dx, y, dz, Part.MEMBRANE);
                        }
                    }
                }
                case OSSUARY -> {
                    cells(c, aisle, Part.COMB, top - 1, rx - 0.6, rx - 1.4);
                    // rf233: the cache stands in a ring of thorn cells under a lens, and deeper down a mortar keeps it.
                    ring(c, 1.6, 2.4, Part.THORN);
                    put(c, 0, top, 0, index >= 1 && top >= 5 ? Part.MORTAR : Part.LENS_DOWN);
                    if (index >= 1 && top >= 5) put(c, 0, top - 1, 0, Part.LENS_DOWN);
                }
                case KNOT -> {
                    put(c, 0, top, 0, Part.ROTOR);
                    put(c, 0, top - 1, 0, Part.LENS_DOWN);
                    for (int k = 0; k < 6; k++) {
                        double a = k * Math.PI / 3;
                        int dx = (int) Math.round(Math.cos(a) * (rx - 1.5)), dz = (int) Math.round(Math.sin(a) * (rx - 1.5));
                        // rf233: deeper down, every other pylon's lens is a turret.
                        Part head = index >= 1 && k % 2 == 1 ? Part.TURRET : Part.LENS;
                        if (!aisle.test(dx, dz)) for (int y = 0; y <= 1; y++) put(c, dx, y, dz, y == 1 ? head : Part.PILLAR);
                    }
                }
            }
        }

        /** A ring of a room's floor (hex distance {@code from} to {@code to}) set to {@code p}, aisles and all. */
        void ring(HoldPlan.Chamber c, double from, double to, Part p) {
            for (int dx = -c.rx(); dx <= c.rx(); dx++) {
                for (int dz = -c.rx(); dz <= c.rx(); dz++) {
                    double hd = ThronePlan.hex(dx, dz);
                    if (hd >= from && hd <= to) floor(c, dx, dz, p);
                }
            }
        }

        /** Sets a room's floor block at (dx, dz). */
        void floor(HoldPlan.Chamber c, int dx, int dz, Part p) {
            int x = c.x() + dx, y = c.y() - 1, z = c.z() + dz;
            if (floors.contains(Shape.key(x, y, z))) shape.put(x, y, z, p);
        }

        /** Fills a band round a room's walls (hex distance {@code from} down to {@code to}) up to {@code high}. */
        void cells(HoldPlan.Chamber c, java.util.function.BiPredicate<Integer, Integer> aisle, Part p, int high, double from, double to) {
            for (int dx = -c.rx(); dx <= c.rx(); dx++) {
                for (int dz = -c.rx(); dz <= c.rx(); dz++) {
                    double hd = ThronePlan.hex(dx, dz);
                    if (hd > from || hd < to || aisle.test(dx, dz) || corner(dx, dz) < 0.6) continue;
                    for (int y = 0; y <= high; y++) put(c, dx, y, dz, p);
                }
            }
        }

        // --- walkways and ducts --------------------------------------------------------------------------------

        void walkway(HoldPlan.Chamber a, HoldPlan.Chamber b, boolean walled, HoldPlan.Chamber oss) {
            int half = HoldPlan.TUNNEL_WIDTH / 2, w = HoldPlan.WALL, h = HoldPlan.TUNNEL_HEIGHT;
            List<int[]> path = path(a, b);
            for (int s = 0; s < path.size(); s++) {
                int[] p = path.get(s);
                boolean rib = s % RIB == RIB / 2;
                double k = s / (double) Math.max(1, path.size() - 1);
                boolean resinWall = walled && Math.abs(k - 0.5) < 0.04;
                // rf233: some ways have a band of thorn cells across the floor a third of the way along (more, deeper).
                boolean thorns = !walled && path.size() > 16 && s == path.size() / 3
                        && Math.floorMod(a.x() * 31 + b.z() * 17 + a.z(), index >= 2 ? 2 : 3) == 0;
                for (int dx = -half - w; dx <= half + w; dx++) {
                    for (int dz = -half - w; dz <= half + w; dz++) {
                        for (int dy = -w; dy < h + w; dy++) {
                            int x = p[0] + dx, y = p[1] + dy, z = p[2] + dz;
                            long key = Shape.key(x, y, z);
                            if (inside.contains(key)) continue;
                            boolean hollow = Math.abs(dx) <= half && Math.abs(dz) <= half && dy >= 0 && dy < h;
                            if (hollow) {
                                if (at(x, y, z) != Part.AIR) {
                                    shape.put(x, y, z, Part.AIR);
                                    if (resinWall) resin.add(new int[]{x, y, z});
                                    if (oss != null && Math.hypot(x - oss.x(), z - oss.z()) <= oss.rx() + 1.6
                                            && Math.abs(y - oss.y()) < h + 1) doors.add(new int[]{x, y, z});
                                }
                                continue;
                            }
                            if (at(x, y, z) == Part.AIR) continue;
                            boolean lining = Math.abs(dx) <= half + 1 && Math.abs(dz) <= half + 1 && dy >= -1 && dy <= h;
                            if (lining) {
                                Part part = rib ? Part.GRILLE : dy == -1 ? (thorns && Math.abs(dx) <= half && Math.abs(dz) <= half ? Part.THORN : Part.PLATE)
                                        : dy == h ? Part.PLATE : dy == 2 ? Part.GLYPH : Part.PLATE;
                                if (part == Part.THORN) {
                                    Part was = at(x, y, z);
                                    if (!floors.contains(key) && (was == null || was == Part.CHITIN || was == Part.PLATE)) shape.put(x, y, z, part);
                                } else if (!floors.contains(key)) line(x, y, z, part);
                            } else {
                                rock(x, y, z);
                            }
                        }
                    }
                }
                if (rib) put(p[0], p[1] + h - 1, p[2], Part.LENS_DOWN);
            }
            conduit(path, a, b);
        }

        /** A lens hung in a walkway: only into its hollow. */
        void put(int x, int y, int z, Part p) {
            if (at(x, y, z) == Part.AIR && !inside.contains(Shape.key(x, y, z))) shape.put(x, y, z, p);
        }

        /** A duct: a crawlway at floor height from a room in to the Knot, a vent at each end, the conduit in its floor. */
        void duct(HoldPlan.Chamber a, HoldPlan.Chamber knot) {
            // Level with the room the whole way (the Knot's floor is the floor's lowest: its vent may stand above it).
            HoldPlan.Chamber in = new HoldPlan.Chamber(knot.type(), knot.x(), a.y(), knot.z(), knot.rx(), knot.ry());
            List<int[]> path = path(a, in);
            List<int[]> crawl = new ArrayList<>();
            for (int[] p : path) {
                if (inside.contains(Shape.key(p[0], p[1], p[2]))) continue;
                crawl.add(p);
            }
            for (int i = 0; i < crawl.size(); i++) {
                int[] p = crawl.get(i);
                boolean mouth = nextToRoom(p);
                shape.put(p[0], p[1], p[2], mouth ? Part.VENT : Part.AIR);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dy = -1; dy <= 1; dy++) {
                            if (dx == 0 && dz == 0 && dy == 0) continue;
                            int x = p[0] + dx, y = p[1] + dy, z = p[2] + dz;
                            if (!inside.contains(Shape.key(x, y, z)) && at(x, y, z) != Part.AIR && at(x, y, z) != Part.VENT)
                                line(x, y, z, dy == 1 ? Part.PLATE : Part.CHITIN);
                        }
                    }
                }
            }
            conduit(path, a, in);
        }

        boolean nextToRoom(int[] p) {
            return inside.contains(Shape.key(p[0] + 1, p[1], p[2])) || inside.contains(Shape.key(p[0] - 1, p[1], p[2]))
                    || inside.contains(Shape.key(p[0], p[1], p[2] + 1)) || inside.contains(Shape.key(p[0], p[1], p[2] - 1));
        }

        /** The conduit down a way's floor, on into the rooms at both ends as far as their middles let it. */
        void conduit(List<int[]> path, HoldPlan.Chamber a, HoldPlan.Chamber b) {
            for (int[] p : path) {
                int x = p[0], y = p[1] - 1, z = p[2];
                long key = Shape.key(x, y, z);
                HoldPlan.Chamber room = null;
                for (HoldPlan.Chamber c : new HoldPlan.Chamber[]{a, b}) {
                    if (ThronePlan.hex(x - c.x(), z - c.z()) <= c.rx() + 0.3 && Math.abs(p[1] - c.y()) <= 0) room = c;
                }
                if (room != null) {
                    if (ThronePlan.hex(x - room.x(), z - room.z()) <= stop(room.type()) || !floors.contains(key)) continue;
                } else if (at(x, y, z) == Part.VENT || at(x, y, z) == Part.THORN || inside.contains(key)) {
                    continue; // (over hollow is fine: where the way steps up, the step is the pipe; it dives under thorns)
                }
                shape.put(x, y, z, Part.PIPE);
                pipe.add(key);
            }
        }

        /** A pipe the thorns cut off from the rest (rf233) is plating: the conduit dives under there. */
        void loosePipes() {
            boolean changed = true;
            while (changed) {
                changed = false;
                for (Shape.Cell c : shape.cells()) {
                    if (c.part() != Part.PIPE) continue;
                    boolean joined = false;
                    for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}})
                        joined |= at(c.x() + d[0], c.y() + d[1], c.z() + d[2]) == Part.PIPE;
                    if (!joined) {
                        shape.put(c.x(), c.y(), c.z(), Part.PLATE);
                        changed = true;
                    }
                }
            }
        }

        List<int[]> pipes() {
            List<int[]> out = new ArrayList<>();
            for (Shape.Cell c : shape.cells()) if (c.part() == Part.PIPE) out.add(new int[]{c.x(), c.y(), c.z()});
            return out;
        }

        /** A way's middle line from one room's middle to another's, one block step at a time (x, z or y). */
        static List<int[]> path(HoldPlan.Chamber a, HoldPlan.Chamber b) {
            List<int[]> out = new ArrayList<>();
            int x = a.x(), y = a.y(), z = a.z();
            out.add(new int[]{x, y, z});
            int tx = b.x(), ty = b.y(), tz = b.z();
            double len = Math.max(1, Math.hypot(tx - a.x(), tz - a.z()));
            while (x != tx || z != tz || y != ty) {
                // Step whichever way the straight line is furthest behind, so the line stays close to straight.
                // Level inside both rooms, the climb all between them.
                double run = Math.max(1, len - a.rx() - b.rx() - 2);
                double done = Math.max(0, Math.min(1, (Math.hypot(x - a.x(), z - a.z()) - a.rx() - 1) / run));
                int wantY = (int) Math.round(a.y() + (ty - a.y()) * done);
                if (y != wantY || (x == tx && z == tz)) {
                    y += Integer.signum(ty - y);
                } else {
                    double ex = Math.abs(tx - x), ez = Math.abs(tz - z);
                    // The axis furthest behind the straight line steps.
                    if (ex * Math.abs(tz - a.z()) >= ez * Math.abs(tx - a.x()) && x != tx) x += Integer.signum(tx - x);
                    else if (z != tz) z += Integer.signum(tz - z);
                    else x += Integer.signum(tx - x);
                }
                out.add(new int[]{x, y, z});
            }
            return out;
        }
    }
}
