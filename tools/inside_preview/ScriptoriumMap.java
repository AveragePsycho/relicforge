import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * A district of ring three (the Scriptorium) from above, straight from {@link ScriptoriumPlan}: held, and won back (its
 * door poured open, inkwells lit, racks gold, seal poured, eye open). The top block of each column, coloured by fill and
 * shaded by height; the drop between the pages (to ring two) in black. Run: tools/inside_preview/map.sh scriptorium.
 */
public class ScriptoriumMap {
    static final int K = 6, PAD = 6;

    public static void main(String[] a) throws Exception {
        int d = 1, s = ScriptoriumPlan.start(d) - PAD, len = ScriptoriumPlan.DLEN + PAD * 2;
        int half = Bands.THREE_HALF + RingPlan.WALL_THICK + 1;
        int top = RingPlan.FLOOR + ScriptoriumPlan.CANOPY_H + 2;
        InsidePlan.View held = InsidePlan.FRESH;
        ScriptoriumPlan.View wonThree = new ScriptoriumPlan.View() {
            public boolean clean(int dd) { return true; }
            public boolean doorOpen(int dd) { return true; }
            public int inkwell(int dd, int i) { return 3; }
            public boolean rackClean(int dd, int i) { return true; }
            public boolean eyeOpen(int dd) { return true; }
            public boolean sealed(int dd) { return true; }
            public boolean padLit(int dd) { return true; }
        };
        InsidePlan.View won = new InsidePlan.View() {
            public boolean clean(int dd) { return false; }
            public boolean doorOpen(int dd) { return false; }
            public int battery(int dd, int i) { return 0; }
            public boolean spawnerClean(int dd, int i) { return false; }
            public boolean eyeOpen(int dd) { return false; }
            public int well(int dd, int i) { return 2; }
            public boolean padLit(int dd) { return false; }
            public ScriptoriumPlan.View three() { return wonThree; }
        };
        InsidePlan.View[] views = {held, won};
        String[] names = {"held by the Blight (its writing crawls)", "won back (door open, inkwells lit, racks gold, seal poured, eye open)"};
        int panelH = half * 2 * K, head = 26, w = len * K, h = (panelH + head) * 2 + 40;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x141210));
        g.fillRect(0, 0, w, h);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.setColor(new Color(0xEBE1CD));
        g.drawString("Ring three, the Scriptorium: district " + d + " from above (" + ScriptoriumPlan.DLEN + " blocks long, "
                + Bands.THREE_HALF * 2 + " wide). Pages hung on chains over the drop to ring two; quill shafts across the gaps.", 8, 22);
        for (int p = 0; p < 2; p++) {
            int oy = 40 + p * (panelH + head);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[p], 8, oy + 17);
            oy += head;
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    int x = s + l, y0 = -1;
                    Fill f = null;
                    for (int y = top; y >= RingPlan.FLOOR - 6; y--) {
                        f = InsidePlan.at(x, y, Bands.THREE_Z + z, views[p]);
                        if (f != null && f != Fill.HOLLOW && f != Fill.BARRIER && f != Fill.CHAIN) { y0 = y; break; }
                    }
                    int rgb = y0 < 0 ? 0x020104 : colour(f, InsidePlan.at(x, y0, Bands.THREE_Z + z, views[p]) == f ? tag(x, y0, Bands.THREE_Z + z, views[p]) : 0);
                    float shade = y0 < 0 ? 1 : 0.7f + 0.3f * Math.min(1, (y0 - RingPlan.FLOOR + 2) / 10f);
                    Color c = new Color(rgb);
                    int out = new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)),
                            Math.min(255, (int) (c.getBlue() * shade))).getRGB();
                    for (int i = 0; i < K; i++) for (int j = 0; j < K; j++) img.setRGB(l * K + i, oy + (z + half) * K + j, out);
                }
            }
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
            for (int[] b : ScriptoriumPlan.INKWELLS) tag(g, b[0], b[1], "inkwell", oy, half);
            for (int[] b : ScriptoriumPlan.RACKS) tag(g, b[0], b[1], "quill rack", oy, half);
            for (int[] b : ScriptoriumPlan.WELLS) tag(g, b[0], b[1], "Font well", oy, half);
            for (int[] b : ScriptoriumPlan.CANOPIES) tag(g, b[0] + ScriptoriumPlan.CANOPY, b[1], "lectern (cover)", oy, half);
            tag(g, ScriptoriumPlan.SEAL[0], ScriptoriumPlan.SEAL[1], "seal", oy, half);
            tag(g, ScriptoriumPlan.PAD[0], ScriptoriumPlan.PAD[1] + 4, "pad", oy, half);
            tag(g, ScriptoriumPlan.EYE_AT + ScriptoriumPlan.SOCKET_R, 0, "great eye", oy, half);
            tag(g, 1, -ScriptoriumPlan.PAGE_HALF + 4, "door", oy, half);
        }
        g.dispose();
        ImageIO.write(img, "png", new File(a[0]));
    }

    static void tag(Graphics2D g, int l, int zl, String name, int oy, int half) {
        int px = (l + PAD) * K, py = oy + (zl + half) * K;
        g.setColor(Color.BLACK);
        g.drawString(name, px + 9, py + 5);
        g.setColor(new Color(0xFFF2C0));
        g.drawLine(px, py, px + 7, py);
        g.drawString(name, px + 8, py + 4);
    }

    static int tag(int x, int y, int z, InsidePlan.View v) {
        int[] t = {0};
        InsidePlan.fill(x, z, 1, 1, y, y + 1, v, (bx, by, bz, f, tg) -> t[0] = tg);
        return t[0];
    }

    static int colour(Fill f, int tag) {
        return switch (f) {
            case CHAIN -> 0x4A4A52;
            case QUILL -> tag == 1 ? 0x9AA4B0 : 0xF2EEE2;
            case WAX -> tag == 1 ? 0xFF8A3A : 0xA81E1E;
            case BATTERY_SHELL, BATTERY_CORE -> tag >= 3 ? 0xFFF4C0 : 0x2A3A5A;
            case MARROW, MARROW_CORE -> tag == 1 ? 0xE6C35A : 0x4A6CC0;
            case PAD, PAD_RING, PAD_CORE -> tag == 1 ? 0xFFFFFF : 0xB8B0A0;
            case LENS, LENS_RIM -> 0x9AD8FF;
            default -> StacksMap.colour(f);
        };
    }
}
