import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.works.Part;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;

/**
 * Part 5, step 1: an Annex region's plan, offline.
 *
 * <p>Usage: java AnnexDump box seed tier cell x0 z0 w d out.txt   ("x y z PART" per block, the ground's top layer only)
 * <br>      java AnnexDump map seed tier cell out.png             (the whole region from above, a pixel a block)
 */
public class AnnexDump {
    public static void main(String[] a) throws Exception {
        AnnexPlan p = AnnexPlan.of(Long.parseLong(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        if (a[0].equals("near")) {
            // The Foundry nearest (x, z): "x z" of its middle.
            int x = Integer.parseInt(a[4]), z = Integer.parseInt(a[5]);
            AnnexPlan.Yard best = null;
            for (AnnexPlan.Yard y : p.yards()) {
                if (y.kind() != AnnexPlan.Kind.FOUNDRY) continue;
                if (best == null || Math.hypot(y.x() - x, y.z() - z) < Math.hypot(best.x() - x, best.z() - z)) best = y;
            }
            System.out.println(best.x() + " " + best.z());
            return;
        }
        if (a[0].equals("map")) {
            map(p, a[4]);
            return;
        }
        int x0 = Integer.parseInt(a[4]), z0 = Integer.parseInt(a[5]), w = Integer.parseInt(a[6]), d = Integer.parseInt(a[7]);
        try (PrintWriter out = new PrintWriter(a[8])) {
            p.fill(x0, z0, w, d, (x, y, z, part, fill) -> {
                if (y < AnnexPlan.GROUND - 1) return;
                switch (fill) {
                    case EXIT -> out.println(x + " " + y + " " + z + " EXIT");
                    case PART -> {
                        if (part != Part.AIR && part != Part.CUT) out.println(x + " " + y + " " + z + " " + part.name());
                        else out.println(x + " " + y + " " + z + " AIR");
                    }
                    default -> {}
                }
            });
        }
    }

    static void map(AnnexPlan p, String out) throws Exception {
        int r = AnnexRegions.RADIUS + 2, n = 2 * r + 1;
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                int top = -1;
                Part part = null;
                AnnexPlan.Fill fill = null;
                for (int y = 140; y >= AnnexPlan.FLOOR; y--) {
                    AnnexPlan.Cell c = p.at(x, y, z);
                    if (c != null) {
                        top = y;
                        part = c.part();
                        fill = c.fill();
                        break;
                    }
                }
                int rgb = 0x05060A;
                if (fill == AnnexPlan.Fill.BARRIER) rgb = 0x2E9BFF;
                else if (fill == AnnexPlan.Fill.EXIT) rgb = 0xFFFFFF;
                else if (part != null) {
                    int base = switch (part) {
                        case GLYPH, LENS, LENS_DOWN, COMB -> 0x2E9BFF;
                        case PIPE -> 0x5A7FB0;
                        case MEMBRANE -> 0x3A6C8C;
                        case THORN -> 0x7A3050;
                        default -> 0x3A3848;
                    };
                    double k = Math.min(1.6, 0.55 + (top - AnnexPlan.GROUND) / 18.0);
                    int rr = (int) Math.min(255, ((base >> 16) & 255) * k), gg = (int) Math.min(255, ((base >> 8) & 255) * k), bb = (int) Math.min(255, (base & 255) * k);
                    rgb = (rr << 16) | (gg << 8) | bb;
                }
                img.setRGB(x + r, z + r, rgb);
            }
        }
        javax.imageio.ImageIO.write(img, "png", new File(out));
    }
}
