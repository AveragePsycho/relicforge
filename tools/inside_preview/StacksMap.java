import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * A district of ring two (the Stacks) from above, straight from {@link StacksPlan}: three slices, the hall floor (what
 * stands under the first gallery), the first gallery, the second, each the top block under that level's ceiling,
 * coloured by fill and shaded by height, with the organs named. Run: tools/inside_preview/map.sh stacks.
 */
public class StacksMap {
    static final int K = 3, PAD = 6;

    public static void main(String[] a) throws Exception {
        int d = 1, s = StacksPlan.start(d) - PAD, len = StacksPlan.DLEN + PAD * 2;
        int half = Bands.TWO_HALF + RingPlan.WALL_THICK + 1;
        int top = RingPlan.FLOOR + RingPlan.WALL + 1;
        int[][] cut = {{StacksPlan.G1 - 1, RingPlan.FLOOR}, {StacksPlan.G2 - 1, StacksPlan.G1}, {top, StacksPlan.G2}};
        String[] names = {"the hall floor (under the first gallery)", "the first gallery, " + (StacksPlan.G1 - RingPlan.FLOOR) + " up",
                "the second gallery, " + (StacksPlan.G2 - RingPlan.FLOOR) + " up"};
        int panelH = half * 2 * K, head = 26, w = len * K, h = (panelH + head) * 3 + 40;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x141210));
        g.fillRect(0, 0, w, h);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.setColor(new Color(0xEBE1CD));
        g.drawString("Ring two, the Stacks: district " + d + " from above (" + StacksPlan.DLEN + " blocks long, "
                + Bands.TWO_HALF * 2 + " wide; its bulkhead on the left, the next district's on the right)", 8, 22);
        for (int p = 0; p < 3; p++) {
            int oy = 40 + p * (panelH + head);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[p], 8, oy + 17);
            oy += head;
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    int x = s + l, y0 = -1;
                    Fill f = null;
                    for (int y = cut[p][0]; y >= cut[p][1]; y--) {
                        f = InsidePlan.at(x, y, Bands.TWO_Z + z, InsidePlan.FRESH);
                        if (f != null && f != Fill.HOLLOW && f != Fill.BARRIER) { y0 = y; break; }
                    }
                    int rgb = y0 < 0 ? 0x050308 : colour(f);
                    float shade = y0 < 0 ? 1 : 0.62f + 0.38f * Math.min(1, (y0 - cut[p][1] + 1) / 12f);
                    Color c = new Color(rgb);
                    int out = new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)),
                            Math.min(255, (int) (c.getBlue() * shade))).getRGB();
                    for (int i = 0; i < K; i++) for (int j = 0; j < K; j++) img.setRGB(l * K + i, oy + (z + half) * K + j, out);
                }
            }
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            label(g, StacksPlan.BATTERIES, p, "battery", oy, half);
            label(g, StacksPlan.DESKS, p, "copying desk", oy, half);
            label(g, StacksPlan.WELLS, p, "Font well", oy, half);
            label(g, new int[][]{StacksPlan.INDEX}, p, "index stone", oy, half);
            if (p == 0) {
                tag(g, StacksPlan.EYE_AT, 0, "great eye", oy, half);
                tag(g, 1, 0, "door", oy, half);
                for (int st : StacksPlan.STAIRS_UP) tag(g, st + 6, StacksPlan.NAVE + 1, "stair up", oy, half);
            }
            if (p == 1) for (int st : StacksPlan.STAIRS_HIGH) tag(g, st + 6, StacksPlan.G2_IN - 1, "stair up", oy, half);
        }
        g.dispose();
        ImageIO.write(img, "png", new File(a[0]));
    }

    static void label(Graphics2D g, int[][] at, int level, String name, int oy, int half) {
        for (int[] b : at) if (b[2] == level) tag(g, b[0], b[1], name, oy, half);
    }

    static void tag(Graphics2D g, int l, int zl, String name, int oy, int half) {
        int px = (l + PAD) * K, py = oy + (zl + half) * K;
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(Color.BLACK);
        g.drawString(name, px + 9, py + 5);
        g.setColor(new Color(0xFFF2C0));
        g.drawLine(px, py, px + 7, py);
        g.drawString(name, px + 8, py + 4);
    }

    static int colour(Fill f) {
        return switch (f) {
            case VELLUM -> 0xE6D7B4;
            case INK -> 0x2A2420;
            case SHELF -> 0x5A3A22;
            case BOOKS -> 0x8A3B2E;
            case SPECIMEN -> 0xA9E0E8;
            case RAIL -> 0x3A2818;
            case INDEX -> 0xFF5AD8;
            case DESK -> 0x6B4A2E;
            case TISSUE_DEEP -> 0xA88B6A;
            case PLATE, PLATE_RIB, SOCKET_RIM -> 0xC9AE74;
            case PLATE_DARK -> 0x3A3A44;
            case LAMP -> 0xFFE7A8;
            case DOOR_LID, DOOR_RIM -> 0xB08A50;
            case SOCKET_SEAM -> 0x2E9BFF;
            case SOCKET_LID -> 0x1A1C23;
            case BATTERY_SHELL, BATTERY_CORE -> 0x9FE8FF;
            case MARROW, MARROW_CORE -> 0x7A90C0;
            case WELL_RIM, WELL_BED -> 0xEEE8E0;
            case FONT -> 0xFFFFFF;
            default -> 0x888888;
        };
    }
}
