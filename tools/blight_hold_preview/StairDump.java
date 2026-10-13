import com.jams.relicforge.core.blight.HoldPlan;
import com.jams.relicforge.core.blight.works.HiveLayout;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.HoldStair;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.Shape;

import java.io.PrintWriter;
import java.util.HashMap;
import java.util.Map;

/**
 * rf330: the way down from a Hive's Heart into its Hold, as the game builds it under an Apex that stood first: the
 * Apex (Heart at 0 0 0), the shaft dug at x 3, and its stair. Lines "x y z PART" (as HoldDump) or "x y z STAIR facing".
 *
 * <p>Usage: java StairDump before|after strain seed out.txt. "before" builds it as rf233 did: the dig leaves built
 * blocks (the Apex's floor plating) where they are, the stair goes only into air, and each wedge faces one way.
 */
public class StairDump {
    public static void main(String[] a) throws Exception {
        boolean before = a[0].equals("before");
        int strain = Integer.parseInt(a[1]);
        HivePlan.Plan p = HivePlan.plan(Long.parseLong(a[2]));
        Map<Long, String> at = new HashMap<>();
        Map<Long, int[]> pos = new HashMap<>();
        int cx = 3, top = -1, bottom = -HoldPlan.FIRST_DEPTH;
        // The ground round the shaft, then the Apex on it.
        for (int x = -12; x <= 14; x++)
            for (int z = -12; z <= 12; z++)
                for (int y = bottom - 1; y <= -2; y++) put(at, pos, x, y, z, "minecraft:stone");
        for (Shape.Cell c : HiveLayout.shape(p, HivePlan.Kind.APEX, strain).cells()) {
            switch (c.part()) {
                case AIR, CUT -> { at.remove(Shape.key(c.x(), c.y(), c.z())); }
                case FILL -> { if (!at.containsKey(Shape.key(c.x(), c.y(), c.z()))) put(at, pos, c.x(), c.y(), c.z(), "FILL"); }
                default -> put(at, pos, c.x(), c.y(), c.z(), c.part().name());
            }
        }
        at.remove(Shape.key(0, 0, 0));
        put(at, pos, 0, 0, 0, "HEART");
        // The shaft (Holds.shaft): carved inside 2.5, chitin shell to 3.6; the dig only takes natural blocks.
        for (int y = bottom + 1; y <= top; y++)
            for (int dx = -3; dx <= 3; dx++)
                for (int dz = -3; dz <= 3; dz++) {
                    double r = Math.hypot(dx, dz);
                    long k = Shape.key(cx + dx, y, dz);
                    String was = at.get(k);
                    boolean natural = was == null || was.startsWith("minecraft:") || was.equals("FILL") || was.equals("CHITIN") || was.equals("COMB");
                    if (r <= 2.5) { if (natural) at.remove(k); }
                    else if (r <= 3.6 && natural && was != null) put(at, pos, cx + dx, y, dz, "CHITIN");
                }
        Map<Long, String> want = new HashMap<>();
        for (HoldStair.Cell c : HoldStair.cells(top, bottom)) {
            int fx = c.fx(), fz = c.fz();
            HoldStair.Kind kind = before && c.kind() == HoldStair.Kind.LANDING ? HoldStair.Kind.STEP : c.kind();
            if (before && kind == HoldStair.Kind.STEP) {
                // rf233: the whole wedge faced from its ring cell to the one above.
                int[][] ring = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
                int k = Math.floorMod(top - c.y(), 8);
                int[] in = ring[k], up = ring[Math.floorMod(k - 1, 8)];
                fx = Integer.signum(up[0] - in[0]);
                fz = Integer.signum(up[1] - in[1]);
            }
            String s = switch (kind) {
                case PILLAR -> "PILLAR";
                case GLYPH -> "GLYPH";
                case STEP -> "STAIR " + (fx > 0 ? "east" : fx < 0 ? "west" : fz > 0 ? "south" : "north");
                case LANDING -> "SLAB";
            };
            want.put(Shape.key(cx + c.dx(), c.y(), c.dz()), s);
            pos.put(Shape.key(cx + c.dx(), c.y(), c.dz()), new int[]{cx + c.dx(), c.y(), c.dz()});
        }
        for (int y = top; y >= bottom; y--)
            for (int dx = -3; dx <= 3; dx++)
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.hypot(dx, dz) > HoldStair.RADIUS) continue;
                    long k = Shape.key(cx + dx, y, dz);
                    String w = want.get(k);
                    if (before || y == bottom) { if (w != null && !at.containsKey(k)) at.put(k, w); }
                    else if (w != null) at.put(k, w);
                    else at.remove(k); // rf330: the whole shaft as the stair wants it, the Apex's floor over it too
                }
        try (PrintWriter out = new PrintWriter(a[3])) {
            for (Map.Entry<Long, String> e : at.entrySet()) {
                int[] q = pos.get(e.getKey());
                out.println(q[0] + " " + q[1] + " " + q[2] + " " + e.getValue());
            }
        }
    }

    private static void put(Map<Long, String> at, Map<Long, int[]> pos, int x, int y, int z, String s) {
        at.put(Shape.key(x, y, z), s);
        pos.put(Shape.key(x, y, z), new int[]{x, y, z});
    }
}
