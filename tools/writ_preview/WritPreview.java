import com.jams.relicforge.core.guide.visual.QuillDemo;
import com.jams.relicforge.core.guide.visual.WritDemo;
import com.jams.relicforge.core.rune.works.GlyphArt;
import com.jams.relicforge.core.rune.works.WritGrid;
import com.jams.relicforge.core.rune.works.WritJoins;
import com.jams.relicforge.core.rune.works.WritLook;
import com.jams.relicforge.core.rune.works.WritPage;
import com.jams.relicforge.core.rune.works.WritScene;
import com.jams.relicforge.core.rune.works.Writs;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

/**
 * A writ on a wall as the game draws it (client.rune.ClientWrits + WritFx), offline: the stone, the grooves and their fills,
 * the thread, cartouches and glow (core.rune.works.WritLook), the bead running the quill's path, frame by frame. To set beside the
 * previews in automation/writ-language/previews. Run through render.sh.
 *   WritPreview <scene> <feed> <frames> <ticks per frame> <out dir> [day|night] [block texture] [px per block]
 */
public final class WritPreview {
    static final double HALF = 0.021, WALL = 0.009;
    static int P;
    static double minU, minV;
    static float light;

    public static void main(String[] a) throws Exception {
        List<com.jams.relicforge.core.data.PoolLoader.RawFile> data = new ArrayList<>();
        for (String dir : new String[] {"rune", "writ", "writ_mark", "glyph"}) {
            try (var list = Files.list(Path.of("src/main/resources/data/relicforge/relicforge", dir))) {
                for (Path f : list.sorted().toList()) data.add(new com.jams.relicforge.core.data.PoolLoader.RawFile("relicforge", dir + "/" + f.getFileName(), Files.readString(f)));
            }
        }
        var runeBook = com.jams.relicforge.core.rune.RuneData.load(data).book();
        var writBook = com.jams.relicforge.core.rune.works.WritBook.load(data).book();
        WritDemo.source(() -> runeBook, () -> writBook);

        String[] scene = QuillDemo.scene(a[0], Integer.parseInt(a[1]));
        int frames = Integer.parseInt(a[2]), step = Integer.parseInt(a[3]);
        File out = new File(a[4]);
        out.mkdirs();
        light = a.length > 5 && a[5].equals("night") ? 0.22f : 1f;
        String texture = a.length > 6 ? a[6] : "stone_bricks";
        P = a.length > 7 ? Integer.parseInt(a[7]) : 64;
        List<WritScene.Cell> cells = new ArrayList<>(WritScene.cells(scene[0]));
        // -Ddialect=fire draws it in that dialect; -Dhot=all heats every lit cell white (p9).
        String dialect = System.getProperty("dialect");
        if ("all".equals(System.getProperty("hot"))) cells.replaceAll(c -> c.mark() == Writs.LIT ? new WritScene.Cell(c.col(), c.row(), Writs.HOT, c.look(), c.great(), c.stroke()) : c);
        List<WritScene.Beat> path = WritScene.path(scene[1]);
        int colour = Integer.parseInt(scene[2]);
        BufferedImage stone = texture(texture);
        List<WritLook.Part> parts = new ArrayList<>(WritLook.trim(cells, path, WritLook.trimOn(average(stone))));
        parts.addAll(WritLook.thread(cells, path, colour, dialect));
        parts.addAll(WritLook.parts(cells, colour));
        parts.addAll(WritLook.ligatures(cells, colour));
        parts.addAll(WritLook.great(cells, colour));
        BufferedImage glowTex = ImageIO.read(new File("src/main/resources/assets/relicforge/textures/vfx/glow.png"));

        // The wall's blocks: every block a cell lies on.
        Set<Long> blocks = new HashSet<>();
        double lu = 1e9, lv = 1e9, hu = -1e9, hv = -1e9;
        List<double[]> spots = new ArrayList<>();
        for (WritScene.Cell c : cells) spots.add(c.corner());
        for (WritScene.Beat b : path) spots.add(new double[] {b.u(), b.v()});
        for (double[] k : spots) {
            int bu = (int) Math.floor(k[0]), bv = (int) Math.floor(k[1]);
            blocks.add(((long) bu << 32) | (bv & 0xFFFFFFFFL));
            lu = Math.min(lu, bu);
            lv = Math.min(lv, bv);
            hu = Math.max(hu, bu + 1);
            hv = Math.max(hv, bv + 1);
        }
        minU = lu - 0.25;
        minV = lv - 0.25;
        int w = (int) Math.round((hu - lu + 0.5) * P), h = (int) Math.round((hv - lv + 0.5) * P);

        // Grooves, each tagged with its mark, ligatures joining glyphs as the client joins them.
        List<double[]> segs = new ArrayList<>();
        Map<Long, com.jams.relicforge.core.rune.Stroke> strokes = new LinkedHashMap<>();
        Map<Long, double[]> ends = new HashMap<>();
        Map<Long, Integer> marks = new HashMap<>();
        Set<Long> great = new HashSet<>(), joinable = new HashSet<>();
        for (WritScene.Cell c : cells) {
            List<double[]> dots = c.dots();
            for (int i = 0; i + 1 < dots.size(); i++) segs.add(new double[] {dots.get(i)[0], dots.get(i)[1], dots.get(i + 1)[0], dots.get(i + 1)[1], c.mark()});
            long key = WritGrid.key(c.col(), c.row());
            strokes.put(key, c.stroke());
            marks.put(key, c.mark());
            if (c.great()) great.add(key);
            if (c.mark() != Writs.DARK && c.mark() != Writs.CRACKED) joinable.add(key);
            double[] f = dots.get(0), l = dots.get(dots.size() - 1);
            ends.put(key, new double[] {f[0], f[1], l[0], l[1]});
        }
        WritJoins.ligatures(strokes, joinable, WritJoins.covered(great), Set.of()).forEach((from, to) -> {
            double[] x = ends.get(from), y = ends.get(to);
            segs.add(new double[] {x[2], x[3], y[0], y[1], marks.get(from)});
        });

        for (int f = 0; f < frames; f++) {
            long tick = (long) f * step;
            boolean flame = ((tick * 7 + (tick >> 2) * 13) % 5) < 3;
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0x101014));
            g.fillRect(0, 0, w, h);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            for (long b : blocks) {
                int bu = (int) (b >> 32), bv = (int) b;
                g.drawImage(stone, x(bu), y(bv), P, P, null);
            }
            // Grooves: shadowed walls and a sunk floor.
            for (double[] s : segs) {
                line(g, s, 2 * (HALF + WALL), 0x8C000000);
                line(g, s, 2 * HALF, 0x5A000000);
            }
            // Fills by how each glyph read; what the quill lit glows as bright in the dark.
            for (double[] s : segs) {
                int mark = (int) s[4];
                if (mark == Writs.GUTTER && !flame) continue;
                int c = WritLook.fill(mark, colour);
                if (c == 0) continue;
                float k = WritLook.bright(mark) ? 1 : light;
                line(g, s, 2 * HALF * 0.78, 0xFF000000 | shade(c, 0.6f * k));
                line(g, s, 2 * HALF * 0.28, 0xFF000000 | shade(lift(c, 40), k));
            }
            WritLook.Detail detail = WritLook.Detail.FULL;
            double time = tick / 20.0;
            List<WritLook.Part> now = new ArrayList<>(parts);
            now.addAll(WritLook.running(cells, path, colour, time));
            for (WritLook.Layer layer : new WritLook.Layer[] {WritLook.Layer.BASE, WritLook.Layer.BRIGHT}) {
                for (WritLook.Part p : now) {
                    if (p.layer() != layer || !WritLook.shows(p, detail) || p.flicker() && !flame) continue;
                    prim(g, p.prim(), layer == WritLook.Layer.BASE ? light : 1);
                }
            }
            String item = WritLook.carried(path, time);
            double[] bead = WritLook.bead(path, time);
            if (item != null && bead != null) icon(g, item, bead[0], bead[1] - WritLook.ICON_RISE);
            g.dispose();
            // Glows added on top, as the game's additive pass.
            float[] add = new float[w * h * 3];
            for (WritLook.Part p : now) {
                if (p.layer() != WritLook.Layer.GLOW || !WritLook.shows(p, detail) || p.flicker() && !flame) continue;
                glow(add, w, h, p.prim(), glowTex);
            }
            for (int i = 0; i < w * h; i++) {
                int rgb = img.getRGB(i % w, i / w);
                int r = Math.min(255, ((rgb >> 16) & 255) + Math.round(add[i * 3] * 255));
                int gg = Math.min(255, ((rgb >> 8) & 255) + Math.round(add[i * 3 + 1] * 255));
                int bb = Math.min(255, (rgb & 255) + Math.round(add[i * 3 + 2] * 255));
                img.setRGB(i % w, i / w, 0xFF000000 | r << 16 | gg << 8 | bb);
            }
            ImageIO.write(img, "png", new File(out, String.format("f%04d.png", f)));
        }
    }

    static int x(double u) {
        return (int) Math.round((u - minU) * P);
    }

    static int y(double v) {
        return (int) Math.round((v - minV) * P);
    }

    static double px(double u) {
        return (u - minU) * P;
    }

    static double py(double v) {
        return (v - minV) * P;
    }

    static void line(Graphics2D g, double[] s, double width, int argb) {
        g.setStroke(new BasicStroke((float) (width * P), BasicStroke.CAP_SQUARE, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(argb, true));
        g.draw(new Line2D.Double(px(s[0]), py(s[1]), px(s[2]), py(s[3])));
    }

    static void prim(Graphics2D g, GlyphArt.Prim p, float k) {
        int c = WritLook.argb(p);
        g.setColor(new Color((c & 0xFF000000) | shade(c & 0xFFFFFF, k), true));
        if (p instanceof GlyphArt.Disc d) {
            g.fill(new Ellipse2D.Double(px(d.cx() - d.r()), py(d.cy() - d.r()), d.r() * 2 * P, d.r() * 2 * P));
        } else if (p instanceof GlyphArt.Annulus an) {
            double r = (an.r0() + an.r1()) / 2;
            g.setStroke(new BasicStroke((float) ((an.r1() - an.r0()) * P)));
            g.draw(new Ellipse2D.Double(px(an.cx() - r), py(an.cy() - r), r * 2 * P, r * 2 * P));
        } else if (p instanceof GlyphArt.Line l) {
            g.setStroke(new BasicStroke((float) (l.width() * P), BasicStroke.CAP_SQUARE, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(px(l.x0()), py(l.y0()), px(l.x1()), py(l.y1())));
        }
    }

    /** An item's texture, 0.16 of a block, centred on wall point (u, v), as WritFx draws what the bead carries. */
    static void icon(Graphics2D g, String item, double u, double v) {
        String jar = System.getenv().getOrDefault("JARS", "/mnt/project-files/build-jars") + "/client-extra.jar";
        try (ZipFile z = new ZipFile(jar)) {
            var e = z.getEntry("assets/minecraft/textures/item/" + item.substring(item.indexOf(':') + 1) + ".png");
            if (e == null) return;
            BufferedImage t = ImageIO.read(z.getInputStream(e));
            int s = (int) Math.round(WritLook.ICON * P);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(t, x(u) - s / 2, y(v) - s / 2, s, s, null);
        } catch (Exception ignored) {
        }
    }

    /** Adds {@code p} as a soft glow (the glow texture's falloff) into {@code add}. */
    static void glow(float[] add, int w, int h, GlyphArt.Prim p, BufferedImage tex) {
        int c = WritLook.argb(p);
        float a = (c >>> 24) / 255f, r = ((c >> 16) & 255) / 255f * a, g = ((c >> 8) & 255) / 255f * a, b = (c & 255) / 255f * a;
        int tw = tex.getWidth();
        if (p instanceof GlyphArt.Disc d) {
            int x0 = Math.max(0, x(d.cx() - d.r())), x1 = Math.min(w - 1, x(d.cx() + d.r())), y0 = Math.max(0, y(d.cy() - d.r())), y1 = Math.min(h - 1, y(d.cy() + d.r()));
            for (int py = y0; py <= y1; py++) for (int px = x0; px <= x1; px++) {
                double tu = ((px + 0.5) / P + minU - (d.cx() - d.r())) / (2 * d.r()), tv = ((py + 0.5) / P + minV - (d.cy() - d.r())) / (2 * d.r());
                put(add, w, px, py, texAlpha(tex, tu, tv), r, g, b);
            }
            return;
        }
        // A line or ring: falloff across its band, from the texture's middle column.
        double[][] bands;
        if (p instanceof GlyphArt.Line l) {
            bands = new double[][] {{l.x0(), l.y0(), l.x1(), l.y1(), l.width()}};
        } else {
            GlyphArt.Annulus an = (GlyphArt.Annulus) p;
            int n = 24;
            bands = new double[n][];
            double rm = (an.r0() + an.r1()) / 2;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                bands[i] = new double[] {an.cx() + Math.cos(a0) * rm, an.cy() + Math.sin(a0) * rm, an.cx() + Math.cos(a1) * rm, an.cy() + Math.sin(a1) * rm, an.r1() - an.r0()};
            }
        }
        for (double[] s : bands) {
            double hw = s[4] / 2, du = s[2] - s[0], dv = s[3] - s[1], len = Math.hypot(du, dv);
            if (len < 1e-6) continue;
            du /= len;
            dv /= len;
            int x0 = Math.max(0, x(Math.min(s[0], s[2]) - s[4])), x1 = Math.min(w - 1, x(Math.max(s[0], s[2]) + s[4]));
            int y0 = Math.max(0, y(Math.min(s[1], s[3]) - s[4])), y1 = Math.min(h - 1, y(Math.max(s[1], s[3]) + s[4]));
            for (int py = y0; py <= y1; py++) for (int px = x0; px <= x1; px++) {
                double u = (px + 0.5) / P + minU - s[0], v = (py + 0.5) / P + minV - s[1];
                double along = u * du + v * dv, across = -u * dv + v * du;
                if (along < -hw || along > len + hw || Math.abs(across) > hw) continue;
                put(add, w, px, py, texAlpha(tex, 0.5, (across + hw) / (2 * hw)), r, g, b);
            }
        }
    }

    static float texAlpha(BufferedImage tex, double u, double v) {
        if (u < 0 || u >= 1 || v < 0 || v >= 1) return 0;
        return (tex.getRGB((int) (u * tex.getWidth()), (int) (v * tex.getHeight())) >>> 24) / 255f;
    }

    static void put(float[] add, int w, int px, int py, float k, float r, float g, float b) {
        int i = (py * w + px) * 3;
        add[i] += r * k;
        add[i + 1] += g * k;
        add[i + 2] += b * k;
    }

    /** A texture's average colour, standing in for its block's map colour (brightened back from the night's dimming). */
    static int average(BufferedImage t) {
        long r = 0, g = 0, b = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int c = t.getRGB(x, y);
            r += (c >> 16) & 255;
            g += (c >> 8) & 255;
            b += c & 255;
        }
        return shade((int) (r / 256) << 16 | (int) (g / 256) << 8 | (int) (b / 256), 1 / light);
    }

    static int shade(int rgb, float k) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 255) * k)), g = Math.min(255, Math.round(((rgb >> 8) & 255) * k)), b = Math.min(255, Math.round((rgb & 255) * k));
        return r << 16 | g << 8 | b;
    }

    static int lift(int rgb, int by) {
        return Math.min(255, ((rgb >> 16) & 255) + by) << 16 | Math.min(255, ((rgb >> 8) & 255) + by) << 8 | Math.min(255, (rgb & 255) + by);
    }

    /** A vanilla block texture from the client jar, darkened by the world's light. */
    static BufferedImage texture(String name) throws Exception {
        String jar = System.getenv().getOrDefault("JARS", "/mnt/project-files/build-jars") + "/client-extra.jar";
        try (ZipFile z = new ZipFile(jar)) {
            BufferedImage t = ImageIO.read(z.getInputStream(z.getEntry("assets/minecraft/textures/block/" + name + ".png")));
            BufferedImage out = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) out.setRGB(x, y, 0xFF000000 | shade(t.getRGB(x, y) & 0xFFFFFF, light));
            return out;
        }
    }
}
