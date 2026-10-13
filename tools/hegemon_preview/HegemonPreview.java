import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.*;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;

/**
 * Offline Hegemon preview (part 3, step 1): poses genomes with core's HegemonPose and draws them as half-block voxels
 * in isometric, chitin dark and the lit parts in the Hive's colour, standing on a hex floor.
 *   sheet <out.png> [count]           a contact sheet across strains 100-400
 *   classes <out.png> [strain]       one of each way of moving, at rest and bringing a core into reach
 *   one <out.png> <seed> <strain> [time] [expose 0-1]
 */
public class HegemonPreview {
    static final int RES = 2; // voxels per block

    public static void main(String[] a) throws Exception {
        if (a[0].equals("sheet")) sheet(a[1], a.length > 2 ? Integer.parseInt(a[2]) : 50);
        else if (a[0].equals("classes")) classes(a[1], a.length > 2 ? Integer.parseInt(a[2]) : 250);
        else one(a[1], Long.parseLong(a[2]), Integer.parseInt(a[3]), a.length > 4 ? Double.parseDouble(a[4]) : 0,
                a.length > 5 ? Double.parseDouble(a[5]) : 0);
    }

    static final Aspect[] TINTS = {Aspect.HOLLOW, Aspect.OVERGROWN, Aspect.ABYSSAL, Aspect.CINDER, Aspect.VOID, Aspect.DROWNED};

    static void sheet(String out, int count) throws Exception {
        int cols = 10, rows = (count + cols - 1) / cols, cw = 400, ch = 430;
        BufferedImage img = new BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x12, 0x11, 0x16));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        int[] strains = {100, 150, 200, 300, 400};
        for (int i = 0; i < count; i++) {
            int strain = strains[Math.min(strains.length - 1, i / cols)];
            long seed = 1000 + i * 7919L;
            HegemonGenome gen = HegemonGen.generate(seed, strain, TINTS[i % TINTS.length]);
            int x = (i % cols) * cw, y = (i / cols) * ch;
            draw(g, gen, x + cw / 2, y + ch - 70, 2, 30 + i * 13, 0);
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            g.drawString(gen.name(), x + 10, y + 20);
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g.setColor(new Color(0xb0b0c0));
            g.drawString(gen.locomotion().name().charAt(0) + gen.locomotion().name().substring(1).toLowerCase() + " x" + gen.symmetry()
                    + "  strain " + strain + "  " + gen.parts().size() + " parts, " + gen.hitboxes() + " boxes, " + gen.cores() + " cores"
                    + (gen.fallback() ? "  (template)" : ""), x + 10, y + 36);
        }
        ImageIO.write(img, "png", new File(out));
    }

    static void classes(String out, int strain) throws Exception {
        HegemonGenome.Locomotion[] all = HegemonGenome.Locomotion.values();
        int cw = 620, ch = 600;
        BufferedImage img = new BufferedImage(cw * 2 * 3, ch * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x12, 0x11, 0x16));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        for (int c = 0; c < all.length; c++) {
            HegemonGenome gen = null;
            for (long seed = 1; gen == null; seed++) {
                HegemonGenome t = HegemonGen.generate(seed * 104729, strain, TINTS[c]);
                if (t.locomotion() == all[c]) gen = t;
            }
            int x = (c % 3) * cw * 2, y = (c / 3) * ch;
            for (int e = 0; e < 2; e++) draw(g, gen, x + e * cw + cw / 2, y + ch - 120, 3, 40, e);
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 16));
            g.drawString(gen.name() + "  (" + gen.locomotion().name().toLowerCase() + ", strain " + strain + ")", x + 14, y + 26);
            g.setFont(new Font("SansSerif", Font.PLAIN, 13));
            g.setColor(new Color(0xb0b0c0));
            g.drawString("at rest", x + 14, y + 46);
            g.drawString("bringing a core into reach", x + cw + 14, y + 46);
        }
        ImageIO.write(img, "png", new File(out));
    }

    static void one(String out, long seed, int strain, double time, double expose) throws Exception {
        HegemonGenome gen = HegemonGen.generate(seed, strain, Aspect.HOLLOW);
        BufferedImage img = new BufferedImage(900, 820, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x12, 0x11, 0x16));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        draw(g, gen, 450, 700, 4, time, expose);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.drawString(gen.name() + "  (" + gen.locomotion() + ", strain " + strain + ")", 16, 28);
        ImageIO.write(img, "png", new File(out));
    }

    // --- voxels ------------------------------------------------------------------------------------------------

    /** 0 empty; 1 chitin; 2 lit; 3 floor; 4 floor lit. */
    static final class Grid {
        final Map<Long, Integer> v = new HashMap<>();

        static long key(int x, int y, int z) {
            return ((long) (x + 4096) << 42) | ((long) (y + 4096) << 21) | (z + 4096);
        }

        void put(int x, int y, int z, int c) {
            v.merge(key(x, y, z), c, Math::max);
        }

        boolean has(int x, int y, int z) {
            return v.containsKey(key(x, y, z));
        }
    }

    interface Shape {
        /** 0 outside, else the colour at that point. */
        int at(V3 p);
    }

    static void fill(Grid grid, V3 lo, V3 hi, Shape s) {
        for (int x = (int) Math.floor(lo.x() * RES); x <= Math.ceil(hi.x() * RES); x++)
            for (int y = (int) Math.floor(lo.y() * RES); y <= Math.ceil(hi.y() * RES); y++)
                for (int z = (int) Math.floor(lo.z() * RES); z <= Math.ceil(hi.z() * RES); z++) {
                    int c = s.at(new V3((x + 0.5) / RES, (y + 0.5) / RES, (z + 0.5) / RES));
                    if (c > 0) grid.put(x, y, z, c);
                }
    }

    static V3 lo(V3 a, V3 b, double r) {
        return new V3(Math.min(a.x(), b.x()) - r, Math.min(a.y(), b.y()) - r, Math.min(a.z(), b.z()) - r);
    }

    static V3 hi(V3 a, V3 b, double r) {
        return new V3(Math.max(a.x(), b.x()) + r, Math.max(a.y(), b.y()) + r, Math.max(a.z(), b.z()) + r);
    }

    static double hex(double x, double z) {
        double ax = Math.abs(x), az = Math.abs(z);
        return Math.max(az * 2 / Math.sqrt(3), ax + az / Math.sqrt(3));
    }

    static double frac(double v) {
        return v - Math.floor(v);
    }

    static void part(Grid grid, HegemonPose.Posed p, V3 parentAt) {
        HegemonPart part = p.part();
        V3 at = p.at(), ax = p.axis().unit(), u = ax.perpendicular(), w = ax.cross(u);
        double r = part.size();
        switch (part.kind()) {
            case CORE, BUD -> fill(grid, lo(at, at, r * 1.8), hi(at, at, r * 1.8), q -> {
                V3 d = q.sub(at);
                double h = d.dot(ax), hx = hex(d.dot(u), d.dot(w));
                if (hx / r + Math.abs(h) / (1.35 * r) <= 1) return 2;
                if (part.kind() == Kind.CORE && Math.abs(hx - 1.6 * r) < 0.3 && Math.abs(h) < 0.3) return frac(Math.atan2(d.dot(w), d.dot(u)) / Math.PI * 3) < 0.15 ? 2 : 1;
                return 0;
            });
            case NODE -> {
                double nr = part.radius();
                fill(grid, lo(at, at, nr), hi(at, at, nr), q -> {
                    V3 d = q.sub(at);
                    double m = Math.max(Math.abs(d.dot(u)), Math.max(Math.abs(d.dot(w)), Math.abs(d.dot(ax))));
                    return m <= nr ? (m <= nr * 0.5 ? 2 : 1) : 0;
                });
            }
            case SPAR -> {
                V3 end = p.end();
                double len = part.size();
                fill(grid, lo(at, end, 1), hi(at, end, 1), q -> {
                    V3 d = q.sub(at);
                    double t = d.dot(ax);
                    if (t < 0 || t > len) return 0;
                    V3 rad = d.sub(ax.mul(t));
                    double th = part.radius(), hx = hex(rad.dot(u), rad.dot(w)), f = frac(t / (1.2 + th));
                    if (hx <= th * 0.62) return 1;
                    if (hx <= th) return f < 0.16 ? 2 : (f > 0.5 && f < 0.66 ? 0 : 1); // ribbed: lit seams, cut grooves
                    if (hx <= th * 1.3 && f > 0.3 && f < 0.42) return 1;
                    return 0;
                });
            }
            case FILAMENT -> {
                V3 end = p.end();
                double len = part.size();
                double fr = part.radius();
                fill(grid, lo(at, end, fr + 1), hi(at, end, fr + 1), q -> {
                    V3 d = q.sub(at);
                    double t = d.dot(ax);
                    if (t < 0 || t > len + 0.4) return 0;
                    if (q.sub(end).length() < 0.45) return 2;
                    V3 rad = d.sub(ax.mul(t));
                    double rr = fr * (1 - 0.55 * t / len), strand = Math.max(0.3, rr * 0.5);
                    for (int k = 0; k < 3; k++) {
                        double phi = t * 0.9 + 2 * Math.PI * k / 3;
                        V3 c = u.mul(Math.cos(phi) * rr).add(w.mul(Math.sin(phi) * rr));
                        if (rad.sub(c).length() <= strand) return k == 0 ? 2 : 1;
                    }
                    return 0;
                });
            }
            case PLATE -> fill(grid, lo(at, at, r + 0.5), hi(at, at, r + 0.5), q -> {
                V3 d = q.sub(at);
                double h = d.dot(ax), hx = hex(d.dot(u), d.dot(w));
                if (Math.abs(h) <= 0.35 && hx <= r) return hx > r - 0.5 ? 2 : 1;
                if (h > 0.35 && h <= 0.8 && hx <= r * 0.66) return Math.abs(hx - r * 0.66) < 0.3 ? 2 : 1; // a second, smaller layer
                if (r > 2.5 && h > 0.8 && h <= 1.2 && hx <= r * 0.33) return 1;
                return 0;
            });
            case CROWN -> {
                int n = 6 + (p.index() % 4) * 2;
                for (int k = 0; k < n; k++) {
                    V3 dir = u.rotate(ax, 2 * Math.PI * k / n).mul(Math.cos(0.6)).add(ax.mul(Math.sin(0.6))).unit();
                    V3 end = at.add(dir.mul(r * 1.6));
                    fill(grid, lo(at, end, 0.6), hi(at, end, 0.6), q -> {
                        V3 d = q.sub(at);
                        double t = d.dot(dir);
                        if (t < 0 || t > r * 1.6) return 0;
                        double rad = d.sub(dir.mul(t)).length();
                        return rad <= 0.4 * (1 - 0.6 * t / (r * 1.6)) + 0.1 ? (t > r * 1.3 ? 2 : 1) : 0;
                    });
                }
            }
            case CAGE -> {
                List<V3> vs = new ArrayList<>();
                double ph = (1 + Math.sqrt(5)) / 2;
                for (int s1 = -1; s1 <= 1; s1 += 2)
                    for (int s2 = -1; s2 <= 1; s2 += 2) {
                        vs.add(new V3(0, s1, s2 * ph));
                        vs.add(new V3(s1, s2 * ph, 0));
                        vs.add(new V3(s2 * ph, 0, s1));
                    }
                double scale = r / Math.sqrt(1 + ph * ph);
                for (int i = 0; i < vs.size(); i++)
                    for (int j = i + 1; j < vs.size(); j++) {
                        if (Math.abs(vs.get(i).sub(vs.get(j)).length() - 2) > 0.01) continue;
                        V3 a1 = at.add(turn(vs.get(i), ax, u, w).mul(scale)), b1 = at.add(turn(vs.get(j), ax, u, w).mul(scale));
                        line(grid, a1, b1, 0.22, 1);
                    }
                for (V3 v : vs) line(grid, at.add(turn(v, ax, u, w).mul(scale)), at.add(turn(v, ax, u, w).mul(scale)), 0.35, 2);
            }
            case LOOM -> {
                V3 end = p.end();
                double len = part.size();
                fill(grid, lo(at, end, 2), hi(at, end, 2), q -> {
                    V3 d = q.sub(at);
                    double t = d.dot(ax);
                    if (t < 0 || t > len) return 0;
                    V3 rad = d.sub(ax.mul(t));
                    double rr = 1.6 - 0.8 * t / len, hx = hex(rad.dot(u), rad.dot(w));
                    double phi = t * 1.1;
                    V3 sp = u.mul(Math.cos(phi) * rr).add(w.mul(Math.sin(phi) * rr));
                    if (rad.sub(sp).length() < 0.35) return 2;
                    if (hx <= 0.45) return 1;
                    if (Math.abs(hx - rr) < 0.25 && frac(t / 1.3) < 0.3) return 1;
                    return 0;
                });
            }
        }
        // It hovers on a filament of light from what it hangs from.
        if (parentAt != null && (part.has(HegemonPart.ORBIT) || part.has(HegemonPart.RIM) || part.kind() == Kind.BUD || part.kind() == Kind.PLATE)) {
            V3 d = parentAt.sub(at);
            int n = (int) (d.length() * RES);
            for (int i = 0; i < n; i += 2) {
                V3 q = at.add(d.mul(i / (double) n));
                grid.put((int) Math.floor(q.x() * RES), (int) Math.floor(q.y() * RES), (int) Math.floor(q.z() * RES), 2);
            }
        }
    }

    static V3 turn(V3 v, V3 ax, V3 u, V3 w) {
        return u.mul(v.x()).add(ax.mul(v.y())).add(w.mul(v.z()));
    }

    static void line(Grid grid, V3 a, V3 b, double r, int c) {
        fill(grid, lo(a, b, r), hi(a, b, r), q -> {
            V3 d = b.sub(a);
            double l2 = Math.max(1e-9, d.dot(d)), t = Math.max(0, Math.min(1, q.sub(a).dot(d) / l2));
            return q.sub(a.add(d.mul(t))).length() <= r ? c : 0;
        });
    }

    // --- drawing -----------------------------------------------------------------------------------------------

    static void draw(Graphics2D g, HegemonGenome gen, int ox, int oy, int s, double time, double expose) {
        Grid grid = new Grid();
        List<HegemonPose.Posed> posed = HegemonPose.at(gen, expose > 0 ? HegemonPose.Act.EXPOSE : HegemonPose.Act.REST, expose, time);
        for (HegemonPose.Posed p : posed) part(grid, p, p.part().parent() >= 0 ? posed.get(p.part().parent()).at() : null);
        // The hall's floor: hex rings of comb in dark chitin.
        int fr = (int) ((Hegemon.span(gen.strain()) / 2 + 3) * RES);
        for (int x = -fr; x <= fr; x++)
            for (int z = -fr; z <= fr; z++) {
                double hx = hex(x + 0.5, z + 0.5) / RES;
                if (hx * RES > fr) continue;
                grid.put(x, -1, z, Math.floorMod((int) Math.round(hx), 6) == 0 ? 4 : 3);
            }
        drawGrid(g, grid, new Color(gen.aspect().colour), ox, oy, s);
    }

    /** Draws a voxel grid in isometric, {@code lit} the colour of its lit parts (ConstructWalk shares it). */
    static void drawGrid(Graphics2D g, Grid grid, Color lit, int ox, int oy, int s) {
        List<long[]> vs = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : grid.v.entrySet()) {
            long k = e.getKey();
            int x = (int) ((k >> 42) & 0x1FFFFF) - 4096, y = (int) ((k >> 21) & 0x1FFFFF) - 4096, z = (int) (k & 0x1FFFFF) - 4096;
            vs.add(new long[]{x, y, z, e.getValue()});
        }
        vs.sort(Comparator.comparingLong((long[] v) -> v[0] + v[2]).thenComparingLong(v -> v[1]));
        for (long[] v : vs) {
            int x = (int) v[0], y = (int) v[1], z = (int) v[2], c = (int) v[3];
            int px = ox + (x - z) * s, py = oy + (x + z) * s / 2 - y * s;
            Color base = switch (c) {
                case 2 -> lit;
                case 3 -> new Color(0x22, 0x21, 0x2c);
                case 4 -> shade(lit, 0.28f);
                case 5 -> new Color(0x5a, 0x58, 0x66);
                case 6 -> new Color(0x34, 0x33, 0x3d);
                case 7 -> new Color(0xff, 0xa0, 0x30);
                default -> new Color(0x3c, 0x3a, 0x52);
            };
            if (!grid.has(x, y + 1, z)) poly(g, shade(base, c == 2 ? 1.05f : 1.0f), px, py - s / 2, px + s, py, px, py + s / 2, px - s, py);
            if (!grid.has(x + 1, y, z)) poly(g, shade(base, c == 2 ? 0.85f : 0.68f), px, py + s / 2, px + s, py, px + s, py + s, px, py + s + s / 2);
            if (!grid.has(x, y, z + 1)) poly(g, shade(base, c == 2 ? 0.7f : 0.48f), px - s, py, px, py + s / 2, px, py + s + s / 2, px - s, py + s);
        }
    }

    static Color shade(Color c, float f) {
        return new Color(Math.min(255, (int) (c.getRed() * f)), Math.min(255, (int) (c.getGreen() * f)), Math.min(255, (int) (c.getBlue() * f)));
    }

    static void poly(Graphics2D g, Color c, int... xy) {
        int n = xy.length / 2;
        int[] xs = new int[n], ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = xy[2 * i];
            ys[i] = xy[2 * i + 1];
        }
        g.setColor(c);
        g.fillPolygon(xs, ys, n);
    }
}
