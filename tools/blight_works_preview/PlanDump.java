import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.Finish;
import com.jams.relicforge.core.blight.SpirePlan;
import com.jams.relicforge.core.blight.ThronePlan;

import com.jams.relicforge.core.blight.works.HiveLayout;
import com.jams.relicforge.core.blight.works.HivePlan;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.Shape;

import java.io.PrintWriter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * rf205: writes a Throne, Crucible or Spire plan's solid blocks, each as the block its finish makes it, one per line
 * ("x y z block"), for works_render.py to draw with the real textures.
 *
 * <p>Usage: java PlanDump throne|crucible|spire|hive strain seed out.txt
 *
 * <p>rf208: "hive" lays a whole Hive (Apex, Siphon, Foundry, conduits) on made-up rolling land the way the game's
 * builder does, and writes the land too ("x y z part"; land as grass, dirt, stone).
 *
 * <p>rf275: a fifth argument "steep" lays it on a hillside with a drop instead, and "flat-foot" (or "steep,flat-foot")
 * leaves the footings out (how Hives stood before rf275), for before/after pictures.
 */
public class PlanDump {
    public static void main(String[] a) throws Exception {
        String kind = a[0];
        int strain = Integer.parseInt(a[1]);
        long seed = Long.parseLong(a[2]);
        String opt = a.length > 4 ? a[4] : "";
        STEEP = opt.contains("steep");
        FOOT = !opt.contains("flat-foot");
        try (PrintWriter out = new PrintWriter(a[3])) {
            switch (kind) {
                case "hive" -> hive(strain, seed, out);
                case "throne" -> {
                    ThronePlan.Plan p = ThronePlan.plan(strain);
                    int r = p.radius() + ThronePlan.WALL + 1;
                    for (int x = p.cx() - r; x <= p.cx() + r; x++)
                        for (int z = p.cz() - r; z <= p.cz() + r; z++)
                            for (int y = -ThronePlan.WALL; y < p.height() + ThronePlan.WALL; y++) {
                                ThronePlan.Block b = p.block(x, y, z);
                                if (b == ThronePlan.Block.SHELL) out.println(x + " " + y + " " + z + " " + name(p.finish(x, y, z)));
                                else if (b == ThronePlan.Block.COMB) out.println(x + " " + y + " " + z + " blight_comb");
                            }
                }
                case "crucible" -> {
                    CruciblePlan.Plan p = CruciblePlan.plan(strain, seed);
                    int r = p.radius() + CruciblePlan.WALL + 1;
                    for (int x = p.cx() - r; x <= p.cx() + r; x++)
                        for (int z = p.cz() - r; z <= p.cz() + r; z++)
                            for (int y = -CruciblePlan.WALL; y < p.height() + CruciblePlan.WALL; y++) {
                                CruciblePlan.Block b = p.block(x, y, z);
                                switch (b) {
                                    case SHELL -> out.println(x + " " + y + " " + z + " " + name(p.finish(x, y, z)));
                                    case COMB -> out.println(x + " " + y + " " + z + " blight_comb");
                                    case LATTICE -> out.println(x + " " + y + " " + z + " blight_lattice");
                                    default -> {}
                                }
                            }
                }
                default -> {
                    SpirePlan.Plan p = SpirePlan.plan(seed, strain);
                    int r = p.radius() + 3;
                    for (int x = -r; x <= r; x++)
                        for (int z = -r; z <= r; z++)
                            for (int y = -SpirePlan.PLINTH; y <= p.height() + 8; y++) {
                                SpirePlan.Block b = p.block(x, y, z);
                                switch (b) {
                                    case SHELL -> out.println(x + " " + y + " " + z + " " + name(p.finish(x, y, z)));
                                    case COMB -> out.println(x + " " + y + " " + z + " blight_comb");
                                    case LATTICE -> out.println(x + " " + y + " " + z + " blight_lattice");
                                    case CONDUIT -> out.println(x + " " + y + " " + z + " blight_conduit");
                                    default -> {}
                                }
                            }
                }
            }
        }
    }

    static boolean STEEP, FOOT = true;

    static int land(int x, int z) {
        // A hillside falling away to the south-east, with a ridge and a gully across it.
        if (STEEP) return (int) Math.round(-0.38 * (x + z) + 4 * Math.sin(x / 9.0) + 3 * Math.cos(z / 7.0 + 1) - 6 * Math.exp(-Math.pow((x - z) / 8.0, 2)));
        return (int) Math.round(3.5 * Math.sin(x / 11.0 + 1) + 2.5 * Math.cos(z / 8.0) + 1.5 * Math.sin((x + z) / 17.0));
    }

    /** Lays a Hive on rolling land, the Heart standing on the land at (0, 0, 0). */
    static void hive(int strain, long seed, PrintWriter out) {
        HivePlan.Plan p = HivePlan.plan(seed);
        int h0 = land(0, 0) + 1;
        Map<Long, int[]> at = new HashMap<>();
        Map<Long, String> what = new HashMap<>();
        int R = 0;
        for (HivePlan.Site s : p.sites()) R = Math.max(R, (int) Math.hypot(s.x(), s.z()) + Shape.reach(p.order(), s.radius()) + 4);
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                int g = land(x, z) - h0;
                for (int y = g - 14; y <= g; y++) {
                    long k = Shape.key(x, y, z);
                    at.put(k, new int[]{x, y, z});
                    what.put(k, y == g ? "minecraft:grass_block" : y > g - 3 ? "minecraft:dirt" : "minecraft:stone");
                }
            }
        java.util.function.IntBinaryOperator ground = (x, z) -> land(x, z) - h0;
        for (HivePlan.Site s : p.sites()) {
            int oy = HiveLayout.terraceY(p, s, ground);
            out.println("# site " + s.kind() + " " + s.x() + " " + oy + " " + s.z()); // rf216: where each Work stands
            for (Shape.Cell c : HiveLayout.shape(p, s.kind(), strain).cells()) {
                int x = s.x() + c.x(), y = oy + c.y(), z = s.z() + c.z();
                long k = Shape.key(x, y, z);
                String cur = what.get(k);
                boolean natural = cur != null && cur.startsWith("minecraft:");
                switch (c.part()) {
                    case CUT -> { if (natural) what.remove(k); }
                    case AIR -> what.remove(k);
                    case FILL -> { if (cur == null) { what.put(k, "FILL"); at.put(k, new int[]{x, y, z}); } }
                    default -> { what.put(k, c.part().name()); at.put(k, new int[]{x, y, z}); }
                }
            }
            // rf275: its footing down to the land, as HiveWorks lays it.
            if (FOOT) {
                HiveLayout.Ground g = (x, y, z) -> {
                    for (int q = y; q >= y - HiveLayout.FOOT_DEEP; q--) {
                        String cur = what.get(Shape.key(x, q, z));
                        if (cur != null && !cur.equals("FILL")) return q;
                    }
                    return y - HiveLayout.FOOT_DEEP - 1;
                };
                for (int[] c : HiveLayout.footing(HiveLayout.shape(p, s.kind(), strain), s.x(), oy, s.z(), g)) {
                    long k = Shape.key(c[0], c[1], c[2]);
                    if (what.get(k) == null) { what.put(k, "FILL"); at.put(k, c); }
                }
            }
            if (s.kind() != HivePlan.Kind.APEX) {
                List<int[]> pipe = HiveLayout.conduit(p, s, oy);
                for (int i = 0; i < pipe.size(); i++) {
                    int[] c = pipe.get(i);
                    if (HivePlan.tether(pipe, i)) {
                        long kt = Shape.key(c[0], c[1] + 1, c[2]);
                        what.put(kt, "TETHER");
                        at.put(kt, new int[]{c[0], c[1] + 1, c[2]});
                    }
                    for (int y = c[1] + (HivePlan.tether(pipe, i) ? 2 : 1); y <= c[1] + 3; y++) {
                        String cur = what.get(Shape.key(c[0], y, c[2]));
                        if (cur != null && cur.startsWith("minecraft:")) what.remove(Shape.key(c[0], y, c[2]));
                    }
                    long k = Shape.key(c[0], c[1], c[2]);
                    what.put(k, "PIPE");
                    at.put(k, c);
                }
                for (int[] c : pipe) {
                    for (int y = c[1] - 1; y > c[1] - 24; y--) {
                        long k = Shape.key(c[0], y, c[2]);
                        String cur = what.get(k);
                        if (cur != null) break;
                        what.put(k, "STRUT");
                        at.put(k, new int[]{c[0], y, c[2]});
                    }
                }
            }
        }
        // rf214: the Ward's shield between its pylons, as the game raises it once they stand.
        for (int i = 0; i < p.order(); i++)
            for (int[] c : HivePlan.wardWall(p, i))
                for (int y = 0; y <= HivePlan.SHIELD_TOP; y++) {
                    long k = Shape.key(c[0], y, c[1]);
                    what.put(k, "SHIELD");
                    at.put(k, new int[]{c[0], y, c[1]});
                }
        out.println("# heart 0 0 0 order " + p.order());
        for (Map.Entry<Long, String> e : what.entrySet()) {
            int[] c = at.get(e.getKey());
            out.println(c[0] + " " + c[1] + " " + c[2] + " " + e.getValue());
        }
        out.println("0 0 0 HEART");
    }

    static String name(Finish f) {
        return switch (f) {
            case CHITIN -> "blight_chitin";
            case PLATE -> "blight_plating";
            case PILLAR -> "blight_pillar";
            case GLYPH -> "blight_glyph";
            case GRILLE -> "blight_grille";
            case TRUSS -> "blight_truss";
        };
    }
}
