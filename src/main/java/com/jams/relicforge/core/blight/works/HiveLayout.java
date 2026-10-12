package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/**
 * Sets a Hive's plan on the land (part 4, the Works, step 2): each Work's shape and the height of its terrace, and the
 * conduits between them. Pure, so the game's builder and the offline pictures place a Hive the same way. Positions
 * are blocks from the Heart; the Apex stands on the Heart (its apron at the Heart's feet), the others on terraces cut
 * level at the middle height of the ground under them.
 */
public final class HiveLayout {
    private HiveLayout() {}

    /** A Work's shape at the given strain (only the Apex changes with it). */
    public static Shape shape(HivePlan.Plan p, HivePlan.Kind k, int strain) {
        return vented(bare(p, k, strain), p.order());
    }

    private static Shape bare(HivePlan.Plan p, HivePlan.Kind k, int strain) {
        return switch (k) {
            case APEX -> HivePlan.apex(p, strain);
            case SIPHON -> HivePlan.siphon(p);
            case FOUNDRY -> {
                HivePlan.Site s = p.site(k);
                yield HivePlan.foundry(p, Math.atan2(-s.z(), -s.x()));
            }
            case REFINERY -> HivePlan.refinery(p);
            case INDEX -> {
                HivePlan.Site s = p.site(k);
                yield HivePlan.index(p, Math.atan2(-s.z(), -s.x()));
            }
            case MAST -> HivePlan.mast(p);
        };
    }

    /** Wall stretch between vents (blocks, roughly), and the thickest wall a vent runs through. */
    public static final int VENT_EVERY = 7, VENT_DEEP = 2;

    /**
     * Vents (rf222): where a plated wall, one or two blocks thick, stands on a floor with open space on both sides of
     * it, a low vent runs through it every so often at floor height, for the Tenders to go through (they're too small
     * to need a door, and nothing else fits). Picked by place so they stay put as the Work grows.
     */
    static Shape vented(Shape s, int order) {
        List<int[]> vents = new ArrayList<>();
        for (Shape.Cell c : s.cells()) {
            if (!wall(s.at(c.x(), c.y(), c.z())) || !floor(s.at(c.x(), c.y() - 1, c.z())) || !wall(s.at(c.x(), c.y() + 1, c.z()))) continue;
            for (int axis = 0; axis < 2; axis++) {
                int dx = axis == 0 ? 1 : 0, dz = 1 - dx;
                // Only from the wall's low end, so a two-thick wall is one vent, not two.
                if (!open(s.at(c.x() - dx, c.y(), c.z() - dz))) continue;
                int deep = 1;
                while (deep <= VENT_DEEP && wall(s.at(c.x() + dx * deep, c.y(), c.z() + dz * deep))
                        && floor(s.at(c.x() + dx * deep, c.y() - 1, c.z() + dz * deep))) deep++;
                if (deep > VENT_DEEP || !open(s.at(c.x() + dx * deep, c.y(), c.z() + dz * deep))) continue;
                if (!open(s.at(c.x() + dx * deep, c.y() + 1, c.z() + dz * deep)) || !open(s.at(c.x() - dx, c.y() + 1, c.z() - dz))) continue;
                if (Math.floorMod(c.x() * 7 + c.z() * 13 + c.y() * 5 + order, VENT_EVERY) != 0) continue;
                for (int i = 0; i < deep; i++) vents.add(new int[]{c.x() + dx * i, c.y(), c.z() + dz * i});
            }
        }
        for (int[] v : vents) s.put(v[0], v[1], v[2], Part.VENT);
        return s;
    }

    private static boolean wall(Part p) {
        return p == Part.PLATE || p == Part.GLYPH || p == Part.CHITIN;
    }

    private static boolean floor(Part p) {
        return p != null && (p.built || p == Part.FILL);
    }

    private static boolean open(Part p) {
        return p == null || p == Part.AIR || p == Part.CUT;
    }

    /** How far down a Work's footing looks for the ground (blocks), and how far its skirt flares out round it. */
    public static final int FOOT_DEEP = 32, SKIRT = 6;

    /** The land under a Work, for its footing. */
    public interface Ground {
        /**
         * The height (from the Heart) of the top of the ground at (x, z), looking down from {@code y}: the first block
         * at or below it that a footing stands on. Anything below {@code y - FOOT_DEEP} means none was found.
         */
        int below(int x, int y, int z);
    }

    /**
     * The footing (rf275): chitin from the underside of a Work's floor all the way down to the ground, so a Hive on a
     * slope, a cliff edge or over a dip stands on the land instead of hanging off a four-block slab. Every column of
     * the Work whose lowest solid cell is on or under its floor is filled down to the ground; round them a skirt
     * flares out and down (two blocks down for each one out), filling only where the land falls away under it, so it
     * reads as a talus the Hive grew rather than a sheer prism. Columns that hang (a gallery, a gantry arm) get none.
     * Cells from the Heart, the Work's floor at (ox, oy, oz); none where no ground is found within {@link #FOOT_DEEP}.
     */
    public static List<int[]> footing(Shape s, int ox, int oy, int oz, Ground g) {
        // Each column's lowest cell, as {x, z, y, solid}: it stands on a footing only if that cell is solid (not a bore
        // or a cut) and on or under the floor.
        Map<Long, int[]> base = new HashMap<>();
        for (Shape.Cell c : s.cells()) {
            int[] b = base.computeIfAbsent(Shape.key(c.x(), 0, c.z()), k -> new int[]{c.x(), c.z(), Integer.MAX_VALUE, 0});
            if (c.y() < b[2]) {
                b[2] = c.y();
                b[3] = floor(c.part()) ? 1 : 0;
            }
        }
        java.util.Set<Long> columns = new java.util.HashSet<>(base.keySet());
        base.values().removeIf(b -> b[3] == 0 || b[2] > -1);
        List<int[]> out = new ArrayList<>();
        Map<Long, int[]> skirt = new HashMap<>();
        for (int[] b : base.values()) {
            fill(out, g, ox + b[0], oy + b[2] - 1, oz + b[1]);
            for (int dx = -SKIRT; dx <= SKIRT; dx++)
                for (int dz = -SKIRT; dz <= SKIRT; dz++) {
                    double d = Math.hypot(dx, dz);
                    int x = b[0] + dx, z = b[1] + dz;
                    if (d > SKIRT + 0.5 || columns.contains(Shape.key(x, 0, z))) continue;
                    int top = -1 - (int) Math.round(2 * d); // from under the floor's plating
                    int[] k = skirt.computeIfAbsent(Shape.key(x, 0, z), q -> new int[]{x, z, top});
                    k[2] = Math.max(k[2], top);
                }
        }
        for (int[] k : skirt.values()) fill(out, g, ox + k[0], oy + k[2], oz + k[1]);
        return out;
    }

    /** A footing column at (x, z) from {@code top} down to the ground, if the ground is near enough. */
    private static void fill(List<int[]> out, Ground g, int x, int top, int z) {
        int ground = g.below(x, top, z);
        if (ground < top - FOOT_DEEP) return;
        for (int y = top; y > ground; y--) out.add(new int[]{x, y, z});
    }

    /**
     * The height of a Work's terrace floor from the Heart: the Apex's is the Heart's own (0); another's is the middle
     * (median) of the ground's top under its terrace, {@code ground(x, z)} giving the top solid block's height there.
     */
    public static int terraceY(HivePlan.Plan p, HivePlan.Site s, IntBinaryOperator ground) {
        if (s.kind() == HivePlan.Kind.APEX) return 0;
        int n = p.order(), r = s.radius(), reach = Shape.reach(n, r);
        List<Integer> hs = new ArrayList<>();
        for (int x = -reach; x <= reach; x += 2)
            for (int z = -reach; z <= reach; z += 2)
                if (Shape.poly(x, z, n, p.turn()) <= r) hs.add(ground.applyAsInt(s.x() + x, s.z() + z));
        int[] a = hs.stream().mapToInt(Integer::intValue).toArray();
        Arrays.sort(a);
        return a.length == 0 ? 0 : a[a.length / 2];
    }

    /**
     * The conduit from the Apex to a Work whose terrace floor is at {@code y}: on the apron, climbing to stand on the
     * terrace. Each end runs on (rf215) over the apron and across the terrace until it meets the Work itself, so the
     * pipe plugs into a wall rather than stopping in the open a block or two short.
     */
    public static List<int[]> conduit(HivePlan.Plan p, HivePlan.Site s, int y) {
        List<int[]> run = HivePlan.conduit(p, s, 0, y + 1);
        if (run.isEmpty()) return run;
        double d = Math.hypot(s.x(), s.z());
        double ux = s.x() / d, uz = s.z() / d;
        List<int[]> head = onward(run.get(0), -ux, -uz, HivePlan.apex(p, 0), 0, 0, 0);
        List<int[]> tail = onward(run.get(run.size() - 1), ux, uz, shape(p, s.kind(), 0), s.x(), y, s.z());
        List<int[]> out = new ArrayList<>(head.size() + run.size() + tail.size());
        for (int i = head.size() - 1; i >= 0; i--) out.add(head.get(i));
        out.addAll(run);
        out.addAll(tail);
        return out;
    }

    /** How far a conduit's end may run on to meet its Work (blocks). */
    static final int ONWARD = 24;

    /**
     * The cells a conduit's end at {@code from} runs on through along (ux, uz) at its height, stepping one axis at a
     * time, until the next would be a built block of {@code w} (whose floor is at (ox, oy, oz)); none if it meets
     * nothing within {@link #ONWARD}.
     */
    static List<int[]> onward(int[] from, double ux, double uz, Shape w, int ox, int oy, int oz) {
        List<int[]> out = new ArrayList<>();
        int y = from[1], px = from[0], pz = from[2];
        // Carry on along the line from the end's own cell (the line runs through the Heart).
        double s = from[0] * ux + from[2] * uz;
        double ax = -uz, az = ux, off = from[0] * ax + from[2] * az;
        for (double t = 0.25; t <= ONWARD; t += 0.25) {
            int x = (int) Math.round(ux * (s + t) + ax * off), z = (int) Math.round(uz * (s + t) + az * off);
            if (x == px && z == pz) continue;
            int[][] steps = x != px && z != pz ? new int[][]{{x, pz}, {x, z}} : new int[][]{{x, z}};
            for (int[] c : steps) {
                Part at = w.at(c[0] - ox, y - oy, c[1] - oz);
                if (at != null && at.built) return out;
                out.add(new int[]{c[0], y, c[1]});
            }
            px = x;
            pz = z;
        }
        return List.of();
    }
}
