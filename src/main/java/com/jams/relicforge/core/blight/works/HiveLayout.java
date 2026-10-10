package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
