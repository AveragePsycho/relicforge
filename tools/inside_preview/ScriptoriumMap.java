import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.Fold;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.function.LongPredicate;

/**
 * A district of ring three (the Scriptorium) from above, as the generator draws it ({@link InsidePlan#fill} through
 * {@link ScriptoriumPlan}) for a world seed's layout: once at rest (ink low, blots erased, the leaf flat, the seal gates
 * shut) and once with its ground turned (ink deep in the gutters, one set of blots written back, the leaf standing as a
 * wall, the gates poured open). The top block of each column under the canopies' roofs, coloured by fill and shaded by
 * height; the drop between the pages (to ring two) in black. Run: SEED=.. DISTRICT=.. tools/inside_preview/map.sh scriptorium.
 */
public class ScriptoriumMap {
    static final int K = 6, PAD = 6;
    static final int F = RingPlan.FLOOR;

    static InsidePlan.View view(long t, boolean gates) {
        ScriptoriumPlan.View three = new ScriptoriumPlan.View() {
            public long time() { return t; }
            public boolean gateOpen(int d, int i) { return gates; }
        };
        return new InsidePlan.View() {
            public boolean clean(int dd) { return false; }
            public boolean doorOpen(int dd) { return false; }
            public int battery(int dd, int i) { return 0; }
            public boolean spawnerClean(int dd, int i) { return false; }
            public boolean eyeOpen(int dd) { return false; }
            public int well(int dd, int i) { return 2; }
            public boolean padLit(int dd) { return false; }
            public ScriptoriumPlan.View three() { return three; }
        };
    }

    static long first(LongPredicate p) {
        for (long t = 0; t < 1_000_000; t++) if (p.test(t)) return t;
        return 0;
    }

    public static void main(String[] a) throws Exception {
        long seed = a.length > 1 ? Long.parseLong(a[1]) : 20261020L;
        int d = a.length > 2 ? Integer.parseInt(a[2]) : 3;
        RingLayouts.seed(seed);
        long rest = first(t -> !ScriptoriumPlan.inkDeep(d, t) && !ScriptoriumPlan.blotBack(d, 0, t) && !ScriptoriumPlan.blotBack(d, 1, t)
                && ScriptoriumPlan.fold(d, t) == Fold.FLAT);
        long turned = first(t -> ScriptoriumPlan.inkDeep(d, t) && ScriptoriumPlan.fold(d, t) == Fold.WALL
                && (ScriptoriumPlan.blotBack(d, 0, t) || ScriptoriumPlan.blotBack(d, 1, t)));
        long ramp = first(t -> ScriptoriumPlan.fold(d, t) == Fold.RAMP);
        if (turned == 0) turned = first(t -> ScriptoriumPlan.inkDeep(d, t) && ScriptoriumPlan.fold(d, t) == Fold.WALL);
        int s = ScriptoriumPlan.start(d) - PAD, len = ScriptoriumPlan.DLEN + PAD * 2;
        int half = Bands.THREE_HALF + RingPlan.WALL_THICK + 1;
        int top = F + ScriptoriumPlan.CANOPY_H - 1;
        InsidePlan.View[] views = {view(rest, false), view(turned, true), view(ramp, true)};
        String[] names = {"at rest: ink low in its sunk gutters, the blots erased, the leaf flat, the seal gates shut (t " + rest + ")",
                "turned: ink deep, a set of blots written back, the leaf standing as a wall at its crease, the gates poured open (t " + turned + ")",
                "the leaf half up as a ramp, stairs climbing off its crease (t " + ramp + ")"};
        int panelH = half * 2 * K, head = 22, w = len * K + 16, top0 = 70, h = top0 + (panelH + head + 8) * views.length + 10;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x141210));
        g.fillRect(0, 0, w, h);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g.setColor(new Color(0xEBE1CD));
        g.drawString("Ring three in game: district " + d + " of world seed " + seed + ", drawn by the generator (" + ScriptoriumPlan.DLEN
                + " long, " + Bands.THREE_HALF * 2 + " across)", 8, 22);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.setColor(new Color(0xB4A890));
        g.drawString("Top block of each column under the lecterns' roofs; black is the drop to ring two. Labels from ScriptoriumPlan's features and the layout's segments.", 8, 40);
        // the chain's segments along the top
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        for (Segment sg : ScriptoriumPlan.pages(d).layout.segments) {
            if (sg.lane() != Lane.MAIN) continue;
            int x0 = 8 + (sg.l0() + PAD) * K, x1 = 8 + (sg.l1() + PAD) * K;
            g.setColor(new Color(0xFFF2C0));
            g.drawLine(x0, 58, x1 - 4, 58);
            g.drawString(sg.type(), x0 + 2, 54);
        }
        for (int p = 0; p < views.length; p++) {
            int oy = top0 + p * (panelH + head + 8);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            g.setColor(new Color(0xEBE1CD));
            g.drawString(names[p], 8, oy + 15);
            oy += head;
            for (int l = 0; l < len; l++) {
                for (int z = -half; z < half; z++) {
                    int x = s + l, wz = Bands.THREE_Z + z;
                    Fill[] col = new Fill[top - (F - 6) + 1];
                    int[] tags = new int[col.length];
                    InsidePlan.fill(x, wz, 1, 1, F - 6, top + 1, views[p], (bx, by, bz, f, tg) -> { col[by - (F - 6)] = f; tags[by - (F - 6)] = tg; });
                    int y0 = -1;
                    for (int y = top; y >= F - 6; y--) {
                        Fill f = col[y - (F - 6)];
                        if (f != null && f != Fill.HOLLOW && f != Fill.BARRIER && f != Fill.CHAIN) { y0 = y; break; }
                    }
                    int rgb;
                    if (y0 < 0) rgb = 0x050308;
                    else {
                        Fill f = col[y0 - (F - 6)];
                        int tg = tags[y0 - (F - 6)];
                        rgb = colour(f, tg, y0);
                        // a seal gate: wax under a dark lintel (orange shut, gold once poured)
                        Fill lintel = col[F + ScriptoriumPlan.GATE_H + 1 - (F - 6)];
                        if (f == Fill.PLATE_DARK && y0 == F + ScriptoriumPlan.WAX_H && lintel == Fill.WAX) {
                            rgb = tags[F + ScriptoriumPlan.GATE_H + 1 - (F - 6)] == 1 ? 0xFFD07A : 0xF08A2E;
                        }
                    }
                    float shade = y0 < 0 ? 1 : 0.72f + 0.28f * Math.min(1, Math.max(0, (y0 - F + 2) / 10f));
                    Color c = new Color(rgb);
                    int out = new Color(Math.min(255, (int) (c.getRed() * shade)), Math.min(255, (int) (c.getGreen() * shade)),
                            Math.min(255, (int) (c.getBlue() * shade))).getRGB();
                    for (int i = 0; i < K; i++) for (int j = 0; j < K; j++) img.setRGB(8 + l * K + i, oy + (z + half) * K + j, out);
                }
            }
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            for (Feature f : ScriptoriumPlan.features()) {
                if (f.district() != d) continue;
                int l = ScriptoriumPlan.local(f.r());
                String n = switch (f.kind()) {
                    case DOOR -> "folio door";
                    case SOCKET -> "great eye";
                    case BATTERY -> "inkwell " + f.index();
                    case SPAWNER -> "quill rack";
                    case WELL -> "Font well";
                    case PAD -> "pad";
                    case INDEX -> "seal";
                };
                tag(g, l, f.z(), n, oy, half);
            }
            for (int[] c : ScriptoriumPlan.pages(d).canopies) tag(g, c[0] + ScriptoriumPlan.CANOPY, c[1], "lectern", oy, half);
        }
        g.dispose();
        ImageIO.write(img, "png", new File(a[0]));
    }

    static void tag(Graphics2D g, int l, int zl, String name, int oy, int half) {
        int px = 8 + (l + PAD) * K + K / 2, py = oy + (zl + half) * K + K / 2;
        g.setColor(Color.BLACK);
        g.drawString(name, px + 9, py + 5);
        g.setColor(new Color(0xFFF2C0));
        g.drawLine(px, py, px + 7, py);
        g.drawString(name, px + 8, py + 4);
    }

    static int colour(Fill f, int tag, int y) {
        return switch (f) {
            case VELLUM -> 0xE2D4B2;
            case INK -> y < F ? 0x1C1A36 : 0x4A3E34;
            case INK_FLOOD -> 0x2A2050;
            case CHAIN -> 0x4A4A52;
            case QUILL -> tag == 1 ? 0x3A3E46 : tag == 0 ? 0x4C4A44 : tag == 3 ? 0xBDB3A0 : 0xD9DCE6;
            case WAX -> tag == 1 ? 0xFF8A3A : 0x9A1E1E;
            case SHELF -> 0x4A3C24;
            case FOLD_STAIR -> 0xCDB98E;
            case BATTERY_SHELL, BATTERY_CORE -> tag >= 3 ? 0xFFF4C0 : 0x6FB6FF;
            case MARROW, MARROW_CORE -> tag == 1 ? 0xE6C35A : 0x4A6CC0;
            case PAD, PAD_RING, PAD_CORE -> tag == 1 ? 0xFFFFFF : 0xB8B0A0;
            case LENS, LENS_RIM -> 0x9AD8FF;
            case PLATE -> 0xC9AE74;
            default -> StacksMap.colour(f);
        };
    }
}
