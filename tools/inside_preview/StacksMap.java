import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * A district of ring two (the Stacks) from above, as the generator draws it: {@link StacksPlan}'s blocks (through
 * {@link InsidePlan}, the same path the chunk generator takes) for a world seed, one panel per floor (the nave, the
 * first gallery, the second, the upper stacks), each the top block under that floor's ceiling, open air showing what is
 * below it dimmed, coloured by fill and shaded by height, the organs named.
 * Run: tools/inside_preview/map.sh stacks [SEED [DISTRICT [OUT]]], or java StacksMap OUT SEED DISTRICT.
 */
public class StacksMap {
    static final int K = 3, PAD = 4;

    public static void main(String[] a) throws Exception {
        long seed = a.length > 1 ? Long.parseLong(a[1]) : 20261020L;
        int d = a.length > 2 ? Integer.parseInt(a[2]) : 2;
        RingLayouts.seed(seed);
        int s = StacksPlan.start(d) - PAD, len = StacksPlan.DLEN + PAD * 2;
        int half = Bands.TWO_HALF + RingPlan.WALL_THICK;
        String[] names = {"0: the nave", "1: the first gallery, 13 up", "2: the second gallery, 27 up", "3: the upper stacks, 40 up"};
        int panelH = half * 2 * K, head = 24, w = len * K + 16, h = (panelH + head) * 4 + 44;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x141210));
        g.fillRect(0, 0, w, h);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.setColor(new Color(0xEBE1CD));
        g.drawString("Ring two as the generator draws it: district " + d + ", seed " + seed + " (" + StacksPlan.DLEN + " long, "
                + Bands.TWO_HALF * 2 + " across; door on the left)", 8, 22);
        DistrictLayout L = StacksPlan.layout(d);
        for (int f = 0; f < 4; f++) {
            int oy = 40 + f * (panelH + head);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[f], 8, oy + 16);
            oy += head;
            int top = f == 3 ? RingPlan.FLOOR + RingPlan.WALL : StacksPlan.levelY(f + 1) - 1, base = StacksPlan.levelY(f);
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    int x = s + l, y0 = -1;
                    Fill fill = null;
                    for (int y = top; y >= RingPlan.FLOOR - 1; y--) {
                        fill = InsidePlan.at(x, y, Bands.TWO_Z + z, InsidePlan.FRESH);
                        if (fill != null && fill != Fill.HOLLOW && fill != Fill.BARRIER) { y0 = y; break; }
                    }
                    int rgb = y0 < 0 ? 0x050308 : colour(fill);
                    float shade = y0 < 0 ? 1 : y0 < base ? 0.3f : 0.62f + 0.38f * Math.min(1, (y0 - base + 1) / 12f);
                    Color c = new Color(rgb);
                    int out = new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)),
                            Math.min(255, (int) (c.getBlue() * shade))).getRGB();
                    for (int i = 0; i < K; i++) for (int j = 0; j < K; j++) img.setRGB(8 + l * K + i, oy + (z + half) * K + j, out);
                }
            }
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            for (DistrictLayout.Spot sp : L.spots) {
                if (sp.floor() != f || sp.thing() == DistrictLayout.Thing.DOOR) continue;
                tag(g, sp.l(), sp.z(), sp.thing().name().toLowerCase(), oy, half);
            }
            for (DistrictLayout.Link k : L.links) {
                if (k.floorA() != f && k.floorB() != f) continue;
                tag(g, k.la(), k.za(), k.way().name().toLowerCase() + " " + k.floorA() + "-" + k.floorB(), oy, half);
            }
        }
        g.dispose();
        ImageIO.write(img, "png", new File(a.length > 0 ? a[0] : "stacks-ingen.png"));
    }

    static void tag(Graphics2D g, int l, int zl, String name, int oy, int half) {
        int px = 8 + (l + PAD) * K + 1, py = oy + (zl + half) * K + 1;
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
            case INK -> 0x8A7A62;
            case SHELF -> 0x5A3A22;
            case BOOKS -> 0xB0442C;
            case SPECIMEN -> 0xFF5AD8;
            case RAIL -> 0x2A1C10;
            case INDEX -> 0xFF5AD8;
            case DESK -> 0x6B4A2E;
            case TISSUE_DEEP -> 0xA88B6A;
            case PLATE, SOCKET_RIM -> 0xD8C89C;
            case PLATE_RIB -> 0x60D8FF;
            case PLATE_DARK -> 0x3A3A44;
            case LAMP -> 0xFFE7A8;
            case DOOR_LID, DOOR_RIM -> 0xB08A50;
            case SOCKET_SEAM -> 0x2E9BFF;
            case SOCKET_LID -> 0x1A1C23;
            case BATTERY_SHELL, BATTERY_CORE -> 0x60B8FF;
            case MARROW, MARROW_CORE -> 0x7A90C0;
            case WELL_RIM, WELL_BED -> 0xEEE8E0;
            case FONT -> 0xFFFFFF;
            case PAD, PAD_RING, PAD_CORE -> 0xC8C8D0;
            case STAIR, LADDER -> 0xF0B040;
            default -> 0x888888;
        };
    }
}
