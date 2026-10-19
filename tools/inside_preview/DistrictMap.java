import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * A district of ring one from above, straight from {@link InsidePlan} (what the generator lays down): the top block of
 * each column, coloured by its fill, shaded by height. {@code held} as it starts; {@code won} with its rift's bridge up,
 * its door open, batteries lit and spawners cleansed. Run: tools/inside_preview/map.sh held|won.
 */
public class DistrictMap {
    public static void main(String[] a) throws Exception {
        boolean won = a[0].equals("won");
        InsidePlan.View v = won ? new InsidePlan.View() {
            public boolean clean(int d) { return true; }
            public boolean doorOpen(int d) { return true; }
            public int battery(int d, int i) { return 3; }
            public boolean spawnerClean(int d, int i) { return true; }
            public boolean eyeOpen(int d) { return false; }
            public int well(int d, int i) { return 2; }
            public boolean padLit(int d) { return true; }
            public boolean bridge(int d) { return true; }
        } : InsidePlan.FRESH;
        int d = 1, s = RingPlan.start(d) - 4, len = 350, half = RingPlan.HALF + RingPlan.WALL_THICK + 1, k = 3;
        BufferedImage img = new BufferedImage(len * k, half * 2 * k, BufferedImage.TYPE_INT_RGB);
        for (int l = 0; l < len; l++) {
            for (int z = -half; z < half; z++) {
                int x = s + l, top = -1;
                Fill f = null;
                for (int y = RingPlan.FLOOR + RingPlan.WALL + 2; y >= InsidePlan.BASE; y--) {
                    f = InsidePlan.at(x, y, z, v);
                    if (f != null && f != Fill.HOLLOW && f != Fill.BARRIER) { top = y; break; }
                }
                int rgb = top < 0 ? 0x050308 : colour(f);
                float shade = top < 0 ? 1 : 0.75f + 0.25f * Math.min(1, (top - RingPlan.FLOOR + 4) / 12f);
                Color c = new Color(rgb);
                int out = new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)),
                        Math.min(255, (int) (c.getBlue() * shade))).getRGB();
                for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) img.setRGB(l * k + i, (z + half) * k + j, out);
            }
        }
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.drawString("district " + d + (won ? ", won: bridge up, door open" : ", held: the rift open to the dark") + " (rift at " + RingPlan.RIFT_AT + ")", 8, 14);
        g.dispose();
        ImageIO.write(img, "png", new File(a[1]));
    }

    static int colour(Fill f) {
        return switch (f) {
            case TISSUE -> 0xD8C3A2;
            case TISSUE_DEEP -> 0xA88B6A;
            case CRUST -> 0x22242C;
            case VEIN -> 0x2E9BFF;
            case PLATE, PLATE_RIB, SOCKET_RIM -> 0xC9AE74;
            case PLATE_DARK, PAD, RIFT_LIP -> 0x3A3A44;
            case LAMP, LENS_RIM -> 0xFFE7A8;
            case DOOR_LID, DOOR_RIM -> 0xB08A50;
            case SOCKET_SEAM -> 0x2E9BFF;
            case SOCKET_LID -> 0x1A1C23;
            case BATTERY_SHELL, BATTERY_CORE -> 0x9FE8FF;
            case MARROW, MARROW_CORE -> 0x7A90C0;
            case WELL_RIM, WELL_BED -> 0xEEE8E0;
            case FONT -> 0xFFFFFF;
            case PAD_RING, PAD_CORE -> 0x9AD8E8;
            case BRIDGE -> 0xF4FBFF;
            default -> 0x888888;
        };
    }
}
