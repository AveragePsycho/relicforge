import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Link;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.core.archivist.inside.layout.RingOneLayout;
import com.jams.relicforge.core.archivist.inside.layout.ScriptoriumLayout;
import com.jams.relicforge.core.archivist.inside.layout.StacksLayout;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Previews of the seeded district layouts (blight/archivist-inside-design.md G8A), straight from the pure prototype in
 * core/archivist/inside/layout: ring two's four floors for two world seeds side by side and a view into its maze, and
 * the segment pools and a seeded district of rings one and three. Run: tools/inside_preview/region5.sh OUTDIR.
 */
public class Region5 {
    static final Color BG = new Color(0x141210), TEXT = new Color(0xEBE1CD), DIM = new Color(0xB4A890), LINE = new Color(0xFFF2C0);
    static final Font H1 = new Font(Font.SANS_SERIF, Font.BOLD, 16), H2 = new Font(Font.SANS_SERIF, Font.BOLD, 13),
            BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 12), TAG = new Font(Font.SANS_SERIF, Font.BOLD, 11);
    static final long SEED_A = 20261020L, SEED_B = 8675309L;

    public static void main(String[] a) throws Exception {
        String out = a[0];
        new File(out).mkdirs();
        for (int i = 1; i < a.length; i++) {
            switch (a[i]) {
                case "ring2" -> ring2(out + "/ring2-seedA-vs-B.png", 2);
                case "ring2view" -> Region5View.render(out + "/ring2-maze-view.png", SEED_A, 2);
                case "ring1pool" -> ring1Pool(out + "/ring1-pool.png");
                case "ring1district" -> ring1District(out + "/ring1-district.png", SEED_A, 1);
                case "ring3pool" -> ring3Pool(out + "/ring3-pool.png");
                case "ring3district" -> ring3District(out + "/ring3-district.png", SEED_A, 3);
                default -> throw new IllegalArgumentException(a[i]);
            }
            System.out.println(a[i]);
        }
    }

    // ---- colours ----------------------------------------------------------------------------------------------------

    static int ground(DistrictLayout L, int f, int l, int z) {
        Ground g = L.ground(f, l, z);
        float n = RingPlan.hash(l, z * 7 + f, 77) * 0.08f - 0.04f;
        int c = switch (L.ring) {
            case 1 -> one(g, l, z);
            case 2 -> two(L, g, f, l, z);
            default -> three(g, l, z);
        };
        // rims: a pit's lip, a cyst's skin, a rift's lit seam, a page's crease
        if (g == Ground.PIT && next(L, f, l, z, g, null)) c = 0x8E7666;
        else if (g == Ground.CYST && next(L, f, l, z, g, null)) c = 0xA89A50;
        else if (g == Ground.RIFT && next(L, f, l, z, g, Ground.BRIDGE)) c = 0x2E9BFF;
        return shade(c, 1 + n);
    }

    /** Whether a neighbour is not {@code same} (when given) and is not {@code but}; with same null, whether one is {@code but}. */
    static boolean next(DistrictLayout L, int f, int l, int z, Ground same, Ground but) {
        int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] q : d) {
            Ground o = L.ground(f, l + q[0], z + q[1]);
            if (!L.in(f, l + q[0], z + q[1])) continue;
            if (same == null ? o == but : o != same && o != but) return true;
        }
        return false;
    }

    static int one(Ground g, int l, int z) {
        return switch (g) {
            case FLOOR -> RingPlan.vein(l, z) ? 0x3E86E0 : (RingPlan.hash(l / 3, z / 3, 5) > 0.82f ? 0xA9917E : 0xB49D8B);
            case WALL -> 0x6E4A42;
            case DOOR -> 0xC9AE74;
            case GATE -> 0xD8506E;
            case CRUST -> RingPlan.hash(l, z, 9) > 0.8f ? 0x2E9BFF : 0x15171E;
            case CANAL -> 0x2E86FF;
            case CANAL_BACK -> 0x5040B8;
            case CYST -> 0xD8CF8A;
            case PIT -> 0x5E4A42;
            case RIFT -> 0x050308;
            case BRIDGE -> 0xEAF6FF;
            default -> 0x888888;
        };
    }

    static int two(DistrictLayout L, Ground g, int f, int l, int z) {
        return switch (g) {
            case FLOOR -> vellum(l, z, f);
            case SHELF -> (l + z) % 3 == 0 ? 0x4A2E1A : 0x5E3C22;
            case RAIL -> 0x2A1C10;
            case WALL -> 0x3A3A44;
            case DOOR -> 0xC9AE74;
            case RESHELF -> 0xE8B060;
            case HOLE -> 0x050308;
            case LOCK -> 0xFF5AD8;
            case STACKFALL -> 0xB0442C;
            case READING -> 0xC6B4E6;
            case PULL -> 0x9A6A3A;
            case VOID -> {
                // open air: the floor below, dim
                for (int b = f - 1; b >= 0; b--) {
                    Ground u = L.ground(b, l, z);
                    if (u != Ground.VOID) yield shade(two(L, u, b, l, z), 0.28f);
                }
                yield 0x0A0908;
            }
            default -> 0x888888;
        };
    }

    static int vellum(int l, int z, int f) {
        int base = f == 0 ? 0xE6D7B4 : f == 1 ? 0xDCCCA6 : f == 2 ? 0xD2C29C : 0xC8B892;
        return Math.floorMod(z, 3) == 0 && RingPlan.hash(l / 5, z, 41 + f) > 0.55f ? shade(base, 0.86f) : base;
    }

    static int three(Ground g, int l, int z) {
        return switch (g) {
            case FLOOR -> Math.floorMod(z, 3) == 0 && RingPlan.hash(l / 4, z, 61) > 0.45f ? 0x3A3028 : 0xE2D4B2;
            case GAP -> 0x050308;
            case WALL -> 0xB08A50;
            case DOOR -> 0x9A1E1E;
            case SHAFT -> 0xD9DCE6;
            case INK -> RingPlan.hash(l, z, 3) > 0.85f ? 0x3A3470 : 0x1C1A36;
            case BLOT -> 0x0B0A12;
            case STEM -> 0x262634;
            case THICKET -> 0x9C907C;
            case WAX -> 0x9A1E1E;
            case SEAL_GATE -> 0xF08A2E;
            case FOLD -> 0xCDB98E;
            case CREASE -> 0x4A3C24;
            default -> 0x888888;
        };
    }

    static int shade(int c, float k) {
        int r = Math.min(255, Math.max(0, (int) (((c >> 16) & 255) * k))), g = Math.min(255, Math.max(0, (int) (((c >> 8) & 255) * k))),
                b = Math.min(255, Math.max(0, (int) ((c & 255) * k)));
        return (r << 16) | (g << 8) | b;
    }

    /** Hatching and marks over a ground, per pixel. */
    static int pattern(DistrictLayout L, Ground g, int f, int c, int px, int py) {
        return switch (g) {
            case RESHELF -> (px + py) % 6 < 2 ? shade(c, 0.62f) : c;
            case STACKFALL -> (px - py) % 5 == 0 ? 0x5A1A10 : c;
            case READING -> (px % 6 == 0 && py % 6 == 0) ? 0x6A4AA0 : c;
            case HOLE -> ((px * 7 + py * 13) % 11 == 0) ? 0x3A2818 : c;
            case PULL -> py % 3 == 0 ? 0x5A3A1E : c;
            case GATE -> (px + py) % 4 < 2 ? shade(c, 0.7f) : c;
            case PIT -> (px % 5 == 0 || py % 5 == 0) ? shade(c, 0.82f) : c;
            case THICKET -> (px * 3 + py) % 7 == 0 ? 0x6A604E : c;
            case FOLD -> (px + py) % 7 < 2 ? shade(c, 0.84f) : c;
            case LOCK -> (px + py) % 3 == 0 ? 0x7A1A66 : c;
            default -> c;
        };
    }

    /** Draws floor f of L at (ox, oy), K pixels a block, blocks l0..l1. */
    static void paint(BufferedImage img, DistrictLayout L, int f, int ox, int oy, int K, int l0, int l1) {
        for (int l = l0; l < l1; l++) {
            for (int z = -L.half; z < L.half; z++) {
                Ground g = L.ground(f, l, z);
                int c = ground(L, f, l, z);
                for (int i = 0; i < K; i++) {
                    for (int j = 0; j < K; j++) {
                        int px = ox + (l - l0) * K + i, py = oy + (z + L.half) * K + j;
                        if (px < 0 || py < 0 || px >= img.getWidth() || py >= img.getHeight()) continue;
                        img.setRGB(px, py, pattern(L, g, f, c, px, py));
                    }
                }
            }
        }
        // a canal's current, in chevrons
        if (L.ring == 1) {
            Graphics2D g = img.createGraphics();
            for (int l = l0 + 2; l < l1 - 2; l += 9) {
                for (int z = -L.half; z < L.half; z++) {
                    Ground here = L.ground(f, l, z);
                    if ((here != Ground.CANAL && here != Ground.CANAL_BACK) || L.ground(f, l, z - 1) == here) continue;
                    int w = 0;
                    while (L.ground(f, l, z + w) == here) w++;
                    int cx = ox + (l - l0) * K, cy = oy + (z + L.half) * K + w * K / 2, s = Math.max(3, K * 2);
                    int dir = here == Ground.CANAL ? 1 : -1;
                    g.setColor(here == Ground.CANAL ? new Color(0xCFE6FF) : new Color(0xB0A8FF));
                    g.setStroke(new BasicStroke(Math.max(1.5f, K / 2f)));
                    g.drawLine(cx - dir * s / 2, cy - s, cx + dir * s / 2, cy);
                    g.drawLine(cx + dir * s / 2, cy, cx - dir * s / 2, cy + s);
                }
            }
            g.dispose();
        }
    }

    // ---- organs, links, labels ------------------------------------------------------------------------------------

    static String name(int ring, Thing t) {
        return switch (t) {
            case DOOR -> ring == 3 ? "folio door" : "door";
            case EYE -> "great eye";
            case BATTERY -> ring == 1 ? "battery" : ring == 2 ? "reading lamp" : "inkwell";
            case SPAWNER -> ring == 1 ? "spawner" : ring == 2 ? "copying desk" : "quill rack";
            case WELL -> "Font well";
            case PAD -> "pad";
            case INDEX -> ring == 2 ? "index stone" : "seal";
            case GRAFT -> "graft slot";
        };
    }

    static int[] organColour(int ring, Thing t) {
        // {outer, core}
        return switch (t) {
            case DOOR -> new int[] {0xC9AE74, 0x8A6A3A};
            case EYE -> new int[] {0xC9AE74, 0x1A1C23};
            case BATTERY -> ring == 3 ? new int[] {0x22283E, 0x9FE8FF} : new int[] {0x6FC8E8, 0xE8FBFF};
            case SPAWNER -> ring == 2 ? new int[] {0x6B4A2E, 0x7A90FF} : ring == 3 ? new int[] {0x3A5AA8, 0xC8D4FF} : new int[] {0x5A6A98, 0x9AB0FF};
            case WELL -> new int[] {0xEEE8E0, 0xFFFFFF};
            case PAD -> new int[] {0x8C8C94, 0xD8D8E0};
            case INDEX -> ring == 2 ? new int[] {0xBAB4AC, 0xFF5AD8} : new int[] {0x9A1E1E, 0xF08A2E};
            case GRAFT -> new int[] {0x6A8A4A, 0xB8D48A};
        };
    }

    /** An organ drawn blocky at its footprint. */
    static void organ(BufferedImage img, DistrictLayout L, Spot s, int ox, int oy, int K, int l0) {
        if (s.thing() == Thing.DOOR) return;
        int[] c = organColour(L.ring, s.thing());
        int r = s.radius();
        for (int dl = -r; dl <= r; dl++) {
            for (int dz = -r; dz <= r; dz++) {
                double q = Math.hypot(dl, dz);
                if (q > r + 0.3) continue;
                int col;
                if (s.thing() == Thing.EYE) col = q > r - 1.2 ? 0xC9AE74 : Math.abs(dz) < 1 && q < r - 1.2 ? 0x2E9BFF : q > r - 2.2 ? 0x2E9BFF : 0x1A1C23;
                else if (s.thing() == Thing.GRAFT) col = q > r - 1 ? c[0] : ((dl + dz) % 2 == 0 ? c[1] : shade(c[1], 0.8f));
                else if (s.thing() == Thing.PAD) col = q > r - 1 ? c[0] : q < 1.5 ? 0xFFFFFF : c[1];
                else col = q <= Math.max(0.5, r * 0.45) ? c[1] : c[0];
                int px = ox + (s.l() + dl - l0) * K, py = oy + (s.z() + dz + L.half) * K;
                for (int i = 0; i < K; i++) for (int j = 0; j < K; j++) {
                    int x = px + i, y = py + j;
                    if (x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()) img.setRGB(x, y, col);
                }
            }
        }
        // a dark rim so it reads on any ground
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0, 0, 0, 150));
        int px = ox + (s.l() - r - l0) * K, py = oy + (s.z() - r + L.half) * K;
        g.drawRect(px - 1, py - 1, (2 * r + 1) * K + 1, (2 * r + 1) * K + 1);
        g.dispose();
    }

    /** A way between floors: stairs (steps), rolling ladder (rails and rungs), book lift (a cage with arrows). */
    static void link(Graphics2D g, Link k, int f, int ox, int oy, int K, int l0, int half) {
        int l = k.floorA() == f ? k.la() : k.lb(), z = k.floorA() == f ? k.za() : k.zb();
        int other = k.floorA() == f ? k.floorB() : k.floorA();
        int cx = ox + (l - l0) * K + K / 2, cy = oy + (z + half) * K + K / 2, s = Math.max(5, K * 2);
        g.setStroke(new BasicStroke(1.4f));
        switch (k.way()) {
            case STAIRS -> {
                g.setColor(new Color(0xF4F0E4));
                g.fillRect(cx - s, cy - s, 2 * s, 2 * s);
                g.setColor(new Color(0x3A2818));
                for (int i = 0; i < 4; i++) g.drawLine(cx - s + i * s / 2, cy - s, cx - s + i * s / 2, cy + s);
                g.drawRect(cx - s, cy - s, 2 * s, 2 * s);
            }
            case LADDER -> {
                g.setColor(new Color(0x1A1008));
                g.fillRect(cx - s, cy - s, 2 * s, 2 * s);
                g.setColor(new Color(0xFFC860));
                g.drawLine(cx - s + 2, cy - s + 1, cx - s + 2, cy + s - 1);
                g.drawLine(cx + s - 2, cy - s + 1, cx + s - 2, cy + s - 1);
                for (int i = -s + 3; i < s; i += 3) g.drawLine(cx - s + 2, cy + i, cx + s - 2, cy + i);
            }
            case LIFT -> {
                g.setColor(new Color(0x0E3A48));
                g.fillRect(cx - s - 1, cy - s - 1, 2 * s + 2, 2 * s + 2);
                g.setColor(new Color(0x7AF0FF));
                g.drawRect(cx - s - 1, cy - s - 1, 2 * s + 2, 2 * s + 2);
                g.fillPolygon(new int[] {cx - 4, cx + 4, cx}, new int[] {cy - 1, cy - 1, cy - 6}, 3);
                g.fillPolygon(new int[] {cx - 4, cx + 4, cx}, new int[] {cy + 1, cy + 1, cy + 6}, 3);
            }
        }
        // which floor it goes to
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        String t = (other > f ? "↑" : "↓") + other;
        g.setColor(Color.BLACK);
        g.drawString(t, cx + s + 2, cy + 4);
        g.setColor(new Color(0x9FFFE0));
        g.drawString(t, cx + s + 1, cy + 3);
    }

    /** Labels placed so they don't sit on each other: right, left, above, below of their point. */
    static final class Tags {
        final List<Rectangle> used = new ArrayList<>();
        final Rectangle bounds;

        Tags(Rectangle bounds) {
            this.bounds = bounds;
        }

        void block(Rectangle r) {
            used.add(r);
        }

        void tag(Graphics2D g, int px, int py, int reach, String text, Color colour) {
            g.setFont(TAG);
            FontMetrics m = g.getFontMetrics();
            int w = m.stringWidth(text) + 4, h = m.getAscent() + 2;
            int[][] tries = {{reach + 4, -h / 2}, {-reach - 4 - w, -h / 2}, {-w / 2, -reach - 4 - h}, {-w / 2, reach + 4},
                    {reach + 4, -h - reach}, {reach + 4, reach}, {-reach - 4 - w, -h - reach}, {-reach - 4 - w, reach},
                    {reach + 18, -h / 2}, {-reach - 18 - w, -h / 2}, {-w / 2, -reach - 16 - h}, {-w / 2, reach + 16}};
            Rectangle best = null;
            for (int[] t : tries) {
                Rectangle r = new Rectangle(px + t[0], py + t[1], w, h);
                if (!bounds.contains(r)) continue;
                boolean free = true;
                for (Rectangle u : used) if (u.intersects(r)) { free = false; break; }
                if (free) { best = r; break; }
            }
            if (best == null) best = new Rectangle(px + reach + 4, py - h / 2, w, h);
            used.add(best);
            int ax = Math.max(best.x, Math.min(best.x + best.width, px)), ay = Math.max(best.y, Math.min(best.y + best.height, py));
            g.setStroke(new BasicStroke(1f));
            g.setColor(new Color(0, 0, 0, 140));
            g.fillRect(best.x, best.y, best.width, best.height);
            g.setColor(colour);
            if (Math.hypot(ax - px, ay - py) > reach + 2) g.drawLine(px, py, ax, ay);
            g.drawString(text, best.x + 2, best.y + m.getAscent());
        }
    }

    /** The route as a line through block middles on floor f. */
    static void route(Graphics2D g, List<int[]> path, int f, int ox, int oy, int K, int l0, int half, Color c, boolean dashed) {
        g.setColor(c);
        float w = Math.max(1.6f, K * 0.6f);
        g.setStroke(dashed ? new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] {w * 2.5f, w * 2.5f}, 0)
                : new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int[] prev = null;
        for (int[] p : path) {
            if (prev != null && prev[0] == f && p[0] == f) {
                g.drawLine(ox + (prev[1] - l0) * K + K / 2, oy + (prev[2] + half) * K + K / 2, ox + (p[1] - l0) * K + K / 2, oy + (p[2] + half) * K + K / 2);
            }
            prev = p;
        }
    }

    // ---- legend -----------------------------------------------------------------------------------------------------

    record Key(String name, int colour, Ground pattern) {}

    /** Swatches in rows across the width; returns the height used. */
    static int legend(Graphics2D g, BufferedImage img, DistrictLayout L, int x, int y, int w, List<Key> keys, String title) {
        g.setFont(H2);
        g.setColor(TEXT);
        g.drawString(title, x, y + 13);
        int cx = x, cy = y + 22, colW = 0;
        g.setFont(BODY);
        FontMetrics m = g.getFontMetrics();
        for (Key k : keys) {
            int tw = 22 + m.stringWidth(k.name()) + 18;
            if (cx + tw > x + w) { cx = x; cy += 20; }
            for (int i = 0; i < 15; i++) for (int j = 0; j < 13; j++) {
                int c = k.pattern() == null ? k.colour() : pattern(L, k.pattern(), 0, k.colour(), cx + i, cy + j);
                img.setRGB(cx + i, cy + j, c);
            }
            g.setColor(new Color(0, 0, 0));
            g.drawRect(cx, cy, 15, 13);
            g.setColor(TEXT);
            g.drawString(k.name(), cx + 21, cy + 11);
            cx += tw;
            colW = Math.max(colW, tw);
        }
        return cy + 20 - y;
    }

    static void glyphKeys(Graphics2D g, int x, int y, boolean routes, boolean links) {
        g.setFont(BODY);
        int cx = x;
        if (links) {
            Link[] ks = {new Link(DistrictLayout.Way.STAIRS, 0, 0, 0, 1, 0, 0), new Link(DistrictLayout.Way.LADDER, 1, 0, 0, 2, 0, 0),
                    new Link(DistrictLayout.Way.LIFT, 0, 0, 0, 3, 0, 0)};
            String[] names = {"stairs (to floor 1)", "rolling ladder", "book lift (nave to the upper stacks)"};
            for (int i = 0; i < 3; i++) {
                link(g, ks[i], ks[i].floorA(), cx + 6, y + 4, 1, 0, 0);
                g.setFont(BODY);
                g.setColor(TEXT);
                g.drawString(names[i], cx + 34, y + 9);
                cx += 52 + g.getFontMetrics().stringWidth(names[i]);
            }
        }
        if (routes) {
            g.setStroke(new BasicStroke(2.4f));
            g.setColor(new Color(0xFFE14A));
            g.drawLine(cx, y + 5, cx + 26, y + 5);
            g.setColor(TEXT);
            g.drawString("shortest way, door to eye (braving the guard)", cx + 32, y + 9);
            cx += 60 + g.getFontMetrics().stringWidth("shortest way, door to eye (braving the guard)");
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] {6, 6}, 0));
            g.setColor(new Color(0x7CF0A0));
            g.drawLine(cx, y + 5, cx + 26, y + 5);
            g.setColor(TEXT);
            g.drawString("the long safe way, where it differs", cx + 32, y + 9);
        }
    }

    static List<Key> organKeys(int ring) {
        List<Key> out = new ArrayList<>();
        Thing[] ts = ring == 1 ? new Thing[] {Thing.BATTERY, Thing.SPAWNER, Thing.WELL, Thing.GRAFT, Thing.PAD, Thing.EYE}
                : new Thing[] {Thing.BATTERY, Thing.SPAWNER, Thing.WELL, Thing.INDEX, Thing.PAD, Thing.EYE};
        for (Thing t : ts) out.add(new Key(name(ring, t), organColour(ring, t)[t == Thing.EYE ? 0 : 1], null));
        return out;
    }

    // ---- ring two ---------------------------------------------------------------------------------------------------

    static void ring2(String file, int d) throws Exception {
        int K = 3, pw = StacksLayout.LEN * K, ph = StacksLayout.HALF * 2 * K, head = 22, gap = 26, top = 64;
        int w = pw * 2 + gap + 24, rows = 4;
        int legendH = 150;
        int h = top + rows * (ph + head + 10) + legendH;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        g.setFont(H1);
        g.setColor(TEXT);
        g.drawString("Ring two, the Stacks: district " + d + " rolled from two world seeds, its four floors from above (" + StacksLayout.LEN
                + " long, " + StacksLayout.HALF * 2 + " across; door on the left, the eye closing it off on the right)", 12, 22);
        g.setFont(BODY);
        g.setColor(DIM);
        g.drawString("Each floor's wings are a seeded shelf maze (4-block cells, recursive backtracker plus loops); the nave is parted into halls by shelf screens, "
                + "one with a guarded gap (the short way). Open air shows the floor below, dimmed.", 12, 42);
        long[] seeds = {SEED_A, SEED_B};
        String[] names = {"A", "B"};
        for (int c = 0; c < 2; c++) {
            DistrictLayout L = StacksLayout.build(seeds[c], d);
            Spot eye = L.spot(Thing.EYE, 0);
            List<int[]> brave = L.route(0, eye.l(), eye.z(), true), safe = L.route(0, eye.l(), eye.z(), false);
            Spot index = L.spot(Thing.INDEX, 0);
            List<int[]> toIndex = L.route(0, index.l(), index.z(), true);
            int ox = 12 + c * (pw + gap);
            StringBuilder halls = new StringBuilder();
            for (Segment s : L.segments) if (s.lane() == Lane.MAIN) halls.append(halls.length() == 0 ? "" : ", ").append(s.type());
            g.setFont(H2);
            g.setColor(new Color(0xFFE7A8));
            g.drawString("seed " + names[c] + " (" + seeds[c] + "):", ox, top - 6);
            g.setFont(BODY);
            g.setColor(TEXT);
            g.drawString("halls: " + halls, ox + g.getFontMetrics(H2).stringWidth("seed " + names[c] + " (" + seeds[c] + "):") + 8, top - 6);
            for (int f = 0; f < 4; f++) {
                int oy = top + f * (ph + head + 10) + head;
                g.setFont(H2);
                g.setColor(TEXT);
                g.drawString((f) + ": " + StacksLayout.FLOOR_NAMES[f] + (f == 0 ? "" : ", " + StacksLayout.HEIGHT[f] + " up"), ox, oy - 6);
                paint(img, L, f, ox, oy, K, 0, L.len);
                Tags tags = new Tags(new Rectangle(ox, oy, pw, ph));
                for (Spot s : L.spots) if (s.floor() == f) organ(img, L, s, ox, oy, K, 0);
                route(g, toIndex, f, ox, oy, K, 0, L.half, new Color(255, 90, 216, 210), false);
                route(g, safe, f, ox, oy, K, 0, L.half, new Color(0x7CF0A0), true);
                route(g, brave, f, ox, oy, K, 0, L.half, new Color(0xFFE14A), false);
                for (Link k : L.links) if (k.floorA() == f || k.floorB() == f) link(g, k, f, ox, oy, K, 0, L.half);
                for (Spot s : L.spots) {
                    if (s.floor() != f || s.thing() == Thing.DOOR) continue;
                    int r = s.radius();
                    tags.block(new Rectangle(ox + (s.l() - r) * K, oy + (s.z() - r + L.half) * K, (2 * r + 1) * K, (2 * r + 1) * K));
                }
                for (Link k : L.links) {
                    if (k.floorA() != f && k.floorB() != f) continue;
                    int l = k.floorA() == f ? k.la() : k.lb(), z = k.floorA() == f ? k.za() : k.zb();
                    tags.block(new Rectangle(ox + l * K - 6, oy + (z + L.half) * K - 6, 26, 13));
                }
                for (Spot s : L.spots) {
                    if (s.floor() != f) continue;
                    if (s.thing() == Thing.DOOR) continue;
                    tags.tag(g, ox + s.l() * K + K / 2, oy + (s.z() + L.half) * K + K / 2, s.radius() * K + 2, name(2, s.thing()), LINE);
                }
                if (f == 0) {
                    for (Segment s : L.segments) {
                        if (s.lane() != Lane.MAIN) continue;
                        tags.tag(g, ox + ((s.l0() + s.l1()) / 2) * K, oy + (L.half + 6) * K, 0, "hall: " + s.type(), new Color(0xD8C8A0));
                    }
                }
                List<String> said = new ArrayList<>();
                for (Obstacle o : L.obstacles) {
                    if (o.floor() != f) continue;
                    String t = o.type();
                    if (t.equals("catalogue lock") && said.contains(t)) continue;
                    said.add(t);
                    int px = ox + ((o.l0() + o.l1()) / 2) * K, py = oy + ((o.z0() + o.z1()) / 2 + L.half) * K;
                    tags.tag(g, px, py, 4, t, o.guard() ? new Color(0xFF9A7A) : new Color(0xFFD9A0));
                }
            }
        }
        // the legend
        DistrictLayout L = StacksLayout.build(SEED_A, d);
        int ly = top + 4 * (ph + head + 10) + 6;
        List<Key> keys = new ArrayList<>(List.of(
                new Key("vellum floor", 0xE6D7B4, null), new Key("shelf (maze wall)", 0x5E3C22, null), new Key("gallery rail", 0x2A1C10, null),
                new Key("open air (floor below)", shade(0xE6D7B4, 0.28f), null), new Key("collapsed / lift shaft", 0x050308, Ground.HOLE),
                new Key("reshelves on the Page-turn", 0xE8B060, Ground.RESHELF), new Key("catalogue lock", 0xFF5AD8, Ground.LOCK),
                new Key("falling stacks", 0xB0442C, Ground.STACKFALL), new Key("reading room (noise wakes Censors)", 0xC6B4E6, Ground.READING),
                new Key("pulled shelf (bridge)", 0x9A6A3A, Ground.PULL)));
        keys.addAll(organKeys(2));
        int used = legend(g, img, L, 12, ly, w - 24, keys, "Legend");
        glyphKeys(g, 12, ly + used + 4, true, true);
        g.setStroke(new BasicStroke(2.4f));
        g.setColor(new Color(255, 90, 216));
        int ix = 12, iy = ly + used + 28;
        g.drawLine(ix, iy, ix + 26, iy);
        g.setColor(TEXT);
        g.setFont(BODY);
        g.drawString("the walk to the index stone (deepest dead end of the nave maze)", ix + 32, iy + 4);
        g.dispose();
        ImageIO.write(img, "png", new File(file));
    }

    // ---- ring one ---------------------------------------------------------------------------------------------------

    static final String[][] ONE_NOTES = {
            {"sphincter", "Sphincter gates", "a wall of tissue; its gates open and", "shut on the Heart's beat"},
            {"crust", "Crust walls", "right across the band; pour Font", "to burn a way through"},
            {"canal", "Vein canals", "through a bank of tissue: blue carries", "you on, violet holds you back"},
            {"cyst", "Cyst field", "cysts burst into cells as you", "pass; thread between or fight"},
            {"scar", "Scar pits", "sunken scars: drop in and climb", "out, or walk the long way round"},
            {"rift", "Rift", "open to the dark; its light bridge", "stands while a battery is lit"},
    };

    static void ring1Pool(String file) throws Exception {
        int K = 3, seg = 90, forkLen = 150, half = RingOneLayout.HALF;
        int th = half * 2 * K, head = 44, foot = 4, gap = 18;
        int w = 12 + 4 * (seg * K + gap);
        int rowH = head + th + foot + 20;
        int h = 70 + rowH * 2 + 40;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        g.setFont(H1);
        g.setColor(TEXT);
        g.drawString("Ring one, the flesh ring: the segment pool (each " + seg + " blocks along, " + half * 2 + " across, from above)", 12, 22);
        g.setFont(BODY);
        g.setColor(DIM);
        g.drawString("A district chains 3 to 5 of these between its entry and the eye's chamber; one of them forks (bottom right). "
                + "Each obstacle is solved with Font, movement or a fight.", 12, 42);
        int[] xs = new int[8], ys = new int[8];
        for (int i = 0; i < 4; i++) { xs[i] = 12 + i * (seg * K + gap); ys[i] = 64; }
        xs[4] = 12; xs[5] = 12 + (seg * K + gap); xs[6] = 12 + 2 * (seg * K + gap);
        for (int i = 4; i < 7; i++) ys[i] = 64 + rowH;
        for (int i = 0; i < 6; i++) {
            DistrictLayout L = RingOneLayout.segment(ONE_NOTES[i][0], 11, seg, false);
            tile(g, img, L, xs[i], ys[i], K, ONE_NOTES[i][1], ONE_NOTES[i][2], ONE_NOTES[i][3]);
        }
        // the fork: drawn wider, across the last two columns
        DistrictLayout F = RingOneLayout.segment("cyst", 4, forkLen, true);
        int fx = xs[6];
        tile(g, img, F, fx, ys[6], 2, "A forked segment (here a cyst field)", "a spine splits it: the short way holds the",
                "obstacle and a spawner; the long way is safe");
        Segment sh = null, lo = null;
        for (Segment s : F.segments) { if (s.lane() == Lane.SHORT) sh = s; if (s.lane() == Lane.LONG) lo = s; }
        lane(g, sh, fx, ys[6] + head, 2, half, new Color(0xFF9A7A), "short way (guarded)");
        lane(g, lo, fx, ys[6] + head, 2, half, new Color(0x7CF0A0), "long way (safe)");
        // every district ends in the eye's chamber (not in the pool)
        DistrictLayout D = RingOneLayout.build(SEED_A, 0);
        int ex = fx + forkLen * 2 + gap, ey = ys[6], c0 = D.len - RingOneLayout.CHAMBER;
        g.setFont(H2);
        g.setColor(new Color(0xFFE7A8));
        g.drawString("The eye's chamber", ex, ey + 12);
        g.setFont(BODY);
        g.setColor(TEXT);
        g.drawString("closes off every district", ex, ey + 27);
        g.drawString("(fixed, not rolled)", ex, ey + 41);
        paint(img, D, 0, ex, ey + head, K, c0, D.len);
        organ(img, D, D.spot(Thing.EYE, 0), ex, ey + head, K, c0);
        g.setColor(new Color(0x3A3A44));
        g.drawRect(ex - 1, ey + head - 1, RingOneLayout.CHAMBER * K + 1, th + 1);
        g.dispose();
        ImageIO.write(img, "png", new File(file));
    }

    static void tile(Graphics2D g, BufferedImage img, DistrictLayout L, int x, int y, int K, String title, String a, String b) {
        g.setFont(H2);
        g.setColor(new Color(0xFFE7A8));
        g.drawString(title, x, y + 12);
        g.setFont(BODY);
        g.setColor(TEXT);
        g.drawString(a, x, y + 27);
        g.drawString(b, x, y + 41);
        paint(img, L, 0, x, y + 44, K, 0, L.len);
        g.setColor(new Color(0x3A3A44));
        g.drawRect(x - 1, y + 43, L.len * K + 1, L.half * 2 * K + 1);
    }

    static void lane(Graphics2D g, Segment s, int ox, int oy, int K, int half, Color c, String text) {
        g.setColor(c);
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1, new float[] {6, 4}, 0));
        int x = ox + s.l0() * K, y = oy + (s.z0() + half) * K, w = (s.l1() - s.l0()) * K, h = (s.z1() - s.z0()) * K;
        g.drawRect(x + 1, y + 1, w - 2, h - 2);
        g.setFont(TAG);
        int tw = g.getFontMetrics().stringWidth(text) + 6;
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(x + 4, y + 4, tw, 14);
        g.setColor(c);
        g.drawString(text, x + 7, y + 15);
    }

    static void ring1District(String file, long seed, int d) throws Exception {
        DistrictLayout L = RingOneLayout.build(seed, d);
        int K = 3, pw = L.len * K, ph = L.half * 2 * K, top = 92;
        int w = pw + 24, h = top + ph + 140;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        g.setFont(H1);
        g.setColor(TEXT);
        g.drawString("Ring one: district " + d + " rolled from world seed " + seed + " (" + L.len + " long, " + L.half * 2 + " across)", 12, 22);
        g.setFont(BODY);
        g.setColor(DIM);
        g.drawString("Entry (door, pad), a chain of segments from the pool with one fork, then the eye's chamber closing it off. Organs in sockets: "
                + "a battery per third, a spawner on the short way.", 12, 40);
        district(g, img, L, 12, top, K, 1);
        int ly = top + ph + 12;
        List<Key> keys = new ArrayList<>(List.of(new Key("tissue floor", 0xB49D8B, null), new Key("tissue mass", 0x6E4A42, null),
                new Key("sphincter gate", 0xD8506E, Ground.GATE), new Key("crust wall", 0x15171E, null), new Key("canal, with you", 0x2E86FF, null),
                new Key("canal, against you", 0x5040B8, null), new Key("cyst", 0xD8CF8A, null), new Key("scar pit", 0x5E4A42, Ground.PIT),
                new Key("rift", 0x050308, null), new Key("light bridge", 0xEAF6FF, null)));
        keys.addAll(organKeys(1));
        int used = legend(g, img, L, 12, ly, w - 24, keys, "Legend");
        glyphKeys(g, 12, ly + used + 4, true, false);
        g.dispose();
        ImageIO.write(img, "png", new File(file));
    }

    /** A whole district on floor 0: segments named over it, the fork's lanes, the routes, the organs and their names. */
    static void district(Graphics2D g, BufferedImage img, DistrictLayout L, int ox, int oy, int K, int ring) {
        int pw = L.len * K, ph = L.half * 2 * K;
        paint(img, L, 0, ox, oy, K, 0, L.len);
        // the chain over the map
        g.setFont(TAG);
        for (Segment s : L.segments) {
            if (s.lane() != Lane.MAIN) continue;
            int x0 = ox + s.l0() * K, x1 = ox + s.l1() * K;
            g.setColor(new Color(0x8A7A60));
            g.setStroke(new BasicStroke(1.2f));
            g.drawLine(x0, oy - 22, x0, oy - 4);
            g.drawLine(x0, oy - 13, x1 - 2, oy - 13);
            g.setColor(new Color(0xFFE7A8));
            String t = s.type();
            for (Segment q : L.segments) if (q.lane() == Lane.SHORT && q.l0() >= s.l0() && q.l1() <= s.l1() && !t.contains("eye")) t += " (forks)";
            int tw = g.getFontMetrics().stringWidth(t);
            g.setColor(BG);
            g.fillRect((x0 + x1) / 2 - tw / 2 - 3, oy - 22, tw + 6, 14);
            g.setColor(new Color(0xFFE7A8));
            g.drawString(t, (x0 + x1) / 2 - tw / 2, oy - 11);
        }
        Segment sh = null, lo = null;
        for (Segment s : L.segments) { if (s.lane() == Lane.SHORT) sh = s; if (s.lane() == Lane.LONG) lo = s; }
        Spot eye = L.spot(Thing.EYE, 0);
        List<int[]> brave = L.route(0, eye.l(), eye.z(), true), safe = L.route(0, eye.l(), eye.z(), false);
        for (Spot s : L.spots) organ(img, L, s, ox, oy, K, 0);
        route(g, safe, 0, ox, oy, K, 0, L.half, new Color(0x7CF0A0), true);
        route(g, brave, 0, ox, oy, K, 0, L.half, new Color(0xFFE14A), false);
        lane(g, sh, ox, oy, K, L.half, new Color(0xFF9A7A), "short way (guarded)");
        lane(g, lo, ox, oy, K, L.half, new Color(0x7CF0A0), "long way (safe)");
        Tags tags = new Tags(new Rectangle(ox, oy, pw, ph));
        for (Segment s : new Segment[] {sh, lo}) tags.block(new Rectangle(ox + s.l0() * K + 4, oy + (s.z0() + L.half) * K + 4, 130, 14));
        for (Spot s : L.spots) {
            if (s.thing() == Thing.DOOR) {
                tags.tag(g, ox + 2 * K, oy + L.half * K, 4, name(ring, s.thing()), LINE);
                continue;
            }
            tags.tag(g, ox + s.l() * K + K / 2, oy + (s.z() + L.half) * K + K / 2, s.radius() * K + 2, name(ring, s.thing()) + (s.thing() == Thing.BATTERY ? " " + s.index() : ""), LINE);
        }
    }

    // ---- ring three -------------------------------------------------------------------------------------------------

    static final String[][] THREE_NOTES = {
            {"ink flood", "Ink floods", "ink rises in the page's gutters", "on a tide; cross before it tops"},
            {"blotted", "Blotted words", "the page erased in blots: nothing", "to stand on; find the way through"},
            {"quill thicket", "Quill thicket", "stems standing thick over fallen", "quills: cut through, or thread it"},
            {"seal gate", "Seal gates", "a wall of wax; pour into a seal", "and its gate opens"},
            {"folding", "Folding page", "the leaf past the crease folds up", "into a wall, then lies as a ramp"},
    };

    static void ring3Pool(String file) throws Exception {
        int K = 6, page = 30, forkPage = 44, gapL = ScriptoriumLayout.GAP, half = ScriptoriumLayout.HALF;
        int tw = (page + 2 * gapL) * K, th = half * 2 * K, head = 44, gap = 20;
        int fw = (forkPage + 2 * gapL) * K;
        int w = Math.max(12 + 3 * (tw + gap), 12 + 2 * (tw + gap) + fw + gap);
        int rowH = head + th + 24;
        int h = 84 + rowH * 2 + 20;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        g.setFont(H1);
        g.setColor(TEXT);
        g.drawString("Ring three, the Scriptorium: the page pool (each page " + page + " along, " + ScriptoriumLayout.PAGE_HALF * 2
                + " across)", 12, 22);
        g.setFont(BODY);
        g.setColor(DIM);
        g.drawString("Pages hang over the drop (black) with quill shafts across the gaps. A district chains 3 to 5 between its landing", 12, 42);
        g.drawString("and the eye's page; one page forks (bottom right). Falling between pages drops you to ring two.", 12, 57);
        for (int i = 0; i < 5; i++) {
            int x = 12 + (i % 3) * (tw + gap), y = 78 + (i / 3) * rowH;
            DistrictLayout L = ScriptoriumLayout.segment(THREE_NOTES[i][0], 5, page, false);
            tile(g, img, L, x, y, K, THREE_NOTES[i][1], THREE_NOTES[i][2], THREE_NOTES[i][3]);
        }
        DistrictLayout F = ScriptoriumLayout.segment("seal gate", 3, forkPage, true);
        int fx = 12 + 2 * (tw + gap), fy = 78 + rowH;
        tile(g, img, F, fx, fy, K, "A forked page (here a seal gate)", "a gap splits it: the short side holds the gate and a rack;",
                "the long side switchbacks over cross gaps");
        Segment sh = null, lo = null;
        for (Segment s : F.segments) { if (s.lane() == Lane.SHORT) sh = s; if (s.lane() == Lane.LONG) lo = s; }
        lane(g, sh, fx, fy + head, K, half, new Color(0xFF9A7A), "short (guarded)");
        lane(g, lo, fx, fy + head, K, half, new Color(0x7CF0A0), "long (safe)");
        g.dispose();
        ImageIO.write(img, "png", new File(file));
    }

    static void ring3District(String file, long seed, int d) throws Exception {
        DistrictLayout L = ScriptoriumLayout.build(seed, d);
        int K = 6, pw = L.len * K, ph = L.half * 2 * K, top = 92;
        int w = pw + 24, h = top + ph + 150;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, w, h);
        g.setFont(H1);
        g.setColor(TEXT);
        g.drawString("Ring three: district " + d + " rolled from world seed " + seed + " (" + L.len + " long, " + L.half * 2 + " across)", 12, 22);
        g.setFont(BODY);
        g.setColor(DIM);
        g.drawString("Landing (folio door, pad), a chain of pages from the pool with one fork, then the eye's page. Black is the drop to ring two.", 12, 40);
        district(g, img, L, 12, top, K, 3);
        int ly = top + ph + 12;
        List<Key> keys = new ArrayList<>(List.of(new Key("page", 0xE2D4B2, null), new Key("drop to ring two", 0x050308, null),
                new Key("quill shaft", 0xD9DCE6, null), new Key("ink gutter", 0x1C1A36, null), new Key("blotted (erased)", 0x0B0A12, null),
                new Key("thicket", 0x9C907C, Ground.THICKET), new Key("quill stem", 0x262634, null), new Key("wax wall", 0x9A1E1E, null),
                new Key("seal gate", 0xF08A2E, null), new Key("folding leaf", 0xCDB98E, Ground.FOLD), new Key("its crease", 0x4A3C24, null)));
        keys.addAll(organKeys(3));
        int used = legend(g, img, L, 12, ly, w - 24, keys, "Legend");
        glyphKeys(g, 12, ly + used + 4, true, false);
        g.dispose();
        ImageIO.write(img, "png", new File(file));
    }
}
