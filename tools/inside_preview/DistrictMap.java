import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * A district of ring one from above, straight from {@link InsidePlan} (what the generator lays down for the seeded
 * layout): the top block of each column, coloured by its fill, shaded by height, its organs tagged. {@code held} as it
 * starts (gates shut, crust whole, cysts whole); {@code changed} with its obstacles worked (gates open, crust burnt
 * through, cysts burst, the bridge up); {@code won} that and its door open, batteries lit and spawners cleansed.
 * Run: [SEED=..] [DISTRICT=..] [SLICE=..] tools/inside_preview/map.sh held|changed|won.
 */
public class DistrictMap {
    public static void main(String[] a) throws Exception {
        String state = a[0];
        long seed = a.length > 2 ? Long.parseLong(a[2]) : 0;
        int d = a.length > 3 ? Integer.parseInt(a[3]) : 1;
        // a slice: look down from this many blocks over the floor (under the mass, say, to see its gates)
        int from = a.length > 4 && !a[4].isEmpty() ? RingPlan.FLOOR + Integer.parseInt(a[4]) : RingPlan.FLOOR + RingPlan.WALL + 2;
        RingLayouts.seed(seed);
        boolean won = state.equals("won"), changed = won || state.equals("changed");
        InsidePlan.View v = !changed ? InsidePlan.FRESH : new InsidePlan.View() {
            public boolean clean(int d) { return won; }
            public boolean doorOpen(int d) { return won; }
            public int battery(int d, int i) { return won ? 3 : 0; }
            public boolean spawnerClean(int d, int i) { return won; }
            public boolean eyeOpen(int d) { return false; }
            public int well(int d, int i) { return 2; }
            public boolean padLit(int d) { return won; }
            public boolean bridge(int d) { return true; }
            public boolean gatesOpen(int d) { return true; }
            public boolean crustBurnt(int d, int wall) { return true; }
            public boolean cystBurst(int d, int i) { return true; }
        };
        int s = RingPlan.start(d) - 4, len = RingPlan.len(d) + 8, half = RingPlan.HALF + RingPlan.WALL_THICK + 1, k = 3;
        BufferedImage img = new BufferedImage(len * k, half * 2 * k + 20, BufferedImage.TYPE_INT_RGB);
        for (int l = 0; l < len; l++) {
            for (int z = -half; z < half; z++) {
                int x = s + l, top = -1;
                Fill f = null;
                for (int y = from; y >= InsidePlan.BASE; y--) {
                    f = InsidePlan.at(x, y, z, v);
                    if (f != null && f != Fill.HOLLOW && f != Fill.BARRIER) { top = y; break; }
                }
                int rgb = top < 0 ? 0x050308 : colour(f);
                float shade = top < 0 ? 1 : 0.6f + 0.4f * Math.max(0, Math.min(1, (top - RingPlan.FLOOR + 5) / 12f));
                Color c = new Color(rgb);
                int out = new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)),
                        Math.min(255, (int) (c.getBlue() * shade))).getRGB();
                for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) img.setRGB(l * k + i, 20 + (z + half) * k + j, out);
            }
        }
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        FleshPlan.District m = FleshPlan.of(d);
        g.drawString("seed " + seed + ", district " + d + ", " + state + (m.rift == null ? ", no rift" : "") + "  (walls "
                + m.walls.size() + ", gates " + m.gates.size() + ", cysts " + m.cysts.size() + ")", 8, 14);
        for (RingPlan.Feature f : RingPlan.features()) {
            if (f.district() != d) continue;
            int l = RingPlan.wrap(f.r() - s);
            g.setColor(Color.BLACK);
            g.drawString(f.kind().name().toLowerCase(), l * k + 1, 20 + (f.z() + half) * k + 1);
            g.setColor(Color.WHITE);
            g.drawString(f.kind().name().toLowerCase(), l * k, 20 + (f.z() + half) * k);
        }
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
            case CYST -> 0xE8C85A;
            case CANAL -> 0x3A6CFF;
            default -> 0x888888;
        };
    }
}
