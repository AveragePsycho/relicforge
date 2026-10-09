import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.SpirePlan;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Offline pictures of a Convergence's Spire (part 3, step 6) from {@link SpirePlan}, standing on flat ground with its
 * veins running out: from the ground some way off, and from above. Uses {@link CrucibleShot}'s voxel ray caster.
 *
 * <p>Usage: java SpireShot out.png strain seed
 */
public class SpireShot {
    public static void main(String[] a) throws Exception {
        int strain = Integer.parseInt(a[1]);
        long seed = Long.parseLong(a[2]);
        SpirePlan.Plan p = SpirePlan.plan(seed, strain);
        int r = 40;
        CrucibleShot.ox = -r;
        CrucibleShot.oz = -r;
        CrucibleShot.sx = 2 * r;
        CrucibleShot.sz = 2 * r;
        CrucibleShot.h = p.height() + 12;
        CrucibleShot.sy = CrucibleShot.h + 8;
        CrucibleShot.grid = new byte[CrucibleShot.sx * CrucibleShot.sy * CrucibleShot.sz];
        for (int x = -r; x < r; x++) {
            for (int z = -r; z < r; z++) {
                for (int y = -3; y < CrucibleShot.h + 4; y++) {
                    SpirePlan.Block b = p.block(x, y, z);
                    byte v = switch (b) {
                        case SHELL -> CrucibleShot.SHELL;
                        case COMB -> CrucibleShot.COMB;
                        case LATTICE -> CrucibleShot.BUILT;
                        case CONDUIT -> CrucibleShot.CONDUIT;
                        case AIR -> CrucibleShot.AIR;
                        default -> y < 0 ? CrucibleShot.GROUND : CrucibleShot.AIR;
                    };
                    CrucibleShot.set(x, y, z, v);
                }
            }
        }
        CrucibleShot.set(0, -1, 0, CrucibleShot.COMB); // its seal
        for (SpirePlan.Vein v : p.veins()) for (int[] c : v.cells()) CrucibleShot.set(c[0], -1, c[1], CrucibleShot.CONDUIT);
        System.out.println("height " + p.height() + ", radius " + p.radius() + ", twist " + p.twist() + ", " + p.veins().size() + " veins");
        int W = 720, H = 900;
        BufferedImage img = new BufferedImage(W * 2, H, BufferedImage.TYPE_INT_RGB);
        int col = Aspect.HOLLOW.colour;
        CrucibleShot.render(img, 0, W, H, new double[]{36, 6, 22}, new double[]{0, p.height() * 0.45, 0}, 80, false, col);
        CrucibleShot.render(img, W, W, H, new double[]{30, p.height() + 30, -26}, new double[]{0, 4, 0}, 70, false, col);
        ImageIO.write(img, "png", new File(a[0]));
    }
}
