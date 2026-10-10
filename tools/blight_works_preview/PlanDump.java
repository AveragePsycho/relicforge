import com.jams.relicforge.core.blight.CruciblePlan;
import com.jams.relicforge.core.blight.Finish;
import com.jams.relicforge.core.blight.SpirePlan;
import com.jams.relicforge.core.blight.ThronePlan;

import java.io.PrintWriter;

/**
 * rf205: writes a Throne, Crucible or Spire plan's solid blocks, each as the block its finish makes it, one per line
 * ("x y z block"), for works_render.py to draw with the real textures.
 *
 * <p>Usage: java PlanDump throne|crucible|spire strain seed out.txt
 */
public class PlanDump {
    public static void main(String[] a) throws Exception {
        String kind = a[0];
        int strain = Integer.parseInt(a[1]);
        long seed = Long.parseLong(a[2]);
        try (PrintWriter out = new PrintWriter(a[3])) {
            switch (kind) {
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
