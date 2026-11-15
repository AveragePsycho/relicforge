import com.jams.relicforge.core.data.Json;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Draws a block or item model's cuboids into a 16 x 16 GUI slot, as the game's item renderer poses them (the model's
 * "gui" display: rotation X then Y then Z, translation, scale), textured face by face with a flat light per face.
 * Offline previews only: close to the game, not exact (no element rotation, no culling between elements).
 */
final class ModelIcon {
    private ModelIcon() {}

    private record Face(double[][] corners, BufferedImage tex, double depth, double light) {}

    /** A full textured cube in the block pose (cube_all). */
    static void cube(GuidePreview.Img c, BufferedImage tex, int x, int y) {
        Map<String, BufferedImage> faces = new HashMap<>();
        for (String d : new String[] {"up", "down", "north", "south", "east", "west"}) faces.put(d, top(tex));
        List<Face> out = new ArrayList<>();
        element(out, new double[] {0, 0, 0}, new double[] {16, 16, 16}, faces, new double[] {30, 225, 0}, new double[3], new double[] {0.625, 0.625, 0.625});
        paint(c, out, x, y);
    }

    /** A Relicforge model JSON, its textures from the mod's assets, tinted by {@code tint} (white for none). */
    @SuppressWarnings("unchecked")
    static void draw(GuidePreview.Img c, Path json, int tint, int x, int y) throws Exception {
        Map<String, Object> m = Json.parseObject(Files.readString(json));
        Map<String, Object> textures = (Map<String, Object>) m.getOrDefault("textures", Map.of());
        Map<String, Object> gui = (Map<String, Object>) ((Map<String, Object>) m.getOrDefault("display", Map.of())).getOrDefault("gui", Map.of());
        double[] rot = vec(gui.get("rotation"), 30, 225, 0), tr = vec(gui.get("translation"), 0, 0, 0), sc = vec(gui.get("scale"), 0.625, 0.625, 0.625);
        Map<String, BufferedImage> cache = new HashMap<>();
        List<Face> out = new ArrayList<>();
        for (Object eo : (List<Object>) m.getOrDefault("elements", List.of())) {
            Map<String, Object> e = (Map<String, Object>) eo;
            double[] from = vec(e.get("from"), 0, 0, 0), to = vec(e.get("to"), 16, 16, 16);
            Map<String, BufferedImage> faces = new HashMap<>();
            for (var fe : ((Map<String, Object>) e.getOrDefault("faces", Map.of())).entrySet()) {
                Map<String, Object> f = (Map<String, Object>) fe.getValue();
                String ref = String.valueOf(f.get("texture"));
                while (ref.startsWith("#")) ref = String.valueOf(textures.get(ref.substring(1)));
                String key = ref;
                BufferedImage tex = cache.computeIfAbsent(key, k -> load(k));
                if (tex == null) continue;
                double[] uv = vec(f.get("uv"), 0, 0, 16, 16);
                BufferedImage sub = region(tex, uv);
                if (f.containsKey("tintindex") && tint != 0xFFFFFFFF) sub = tinted(sub, tint);
                faces.put(fe.getKey(), sub);
            }
            element(out, from, to, faces, rot, tr, sc);
        }
        paint(c, out, x, y);
    }

    private static BufferedImage load(String ref) {
        String ns = ref.contains(":") ? ref.substring(0, ref.indexOf(':')) : "minecraft";
        String path = ref.substring(ref.indexOf(':') + 1);
        File f = ns.equals("relicforge") ? Path.of("src/main/resources/assets/relicforge/textures/" + path + ".png").toFile()
                : ViewerPreview.ICONS.resolve(path.substring(path.indexOf('/') + 1) + ".png").toFile();
        try {
            return f.exists() ? top(ImageIO.read(f)) : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static BufferedImage top(BufferedImage im) {
        return im.getHeight() > im.getWidth() ? im.getSubimage(0, 0, im.getWidth(), im.getWidth()) : im;
    }

    private static BufferedImage region(BufferedImage tex, double[] uv) {
        double k = tex.getWidth() / 16.0;
        int x0 = (int) Math.floor(Math.min(uv[0], uv[2]) * k), y0 = (int) Math.floor(Math.min(uv[1], uv[3]) * k);
        int x1 = (int) Math.ceil(Math.max(uv[0], uv[2]) * k), y1 = (int) Math.ceil(Math.max(uv[1], uv[3]) * k);
        x0 = Math.max(0, Math.min(tex.getWidth() - 1, x0));
        y0 = Math.max(0, Math.min(tex.getHeight() - 1, y0));
        x1 = Math.max(x0 + 1, Math.min(tex.getWidth(), x1));
        y1 = Math.max(y0 + 1, Math.min(tex.getHeight(), y1));
        return tex.getSubimage(x0, y0, x1 - x0, y1 - y0);
    }

    private static BufferedImage tinted(BufferedImage im, int rgb) {
        BufferedImage o = new BufferedImage(im.getWidth(), im.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int yy = 0; yy < im.getHeight(); yy++) for (int xx = 0; xx < im.getWidth(); xx++) {
            int p = im.getRGB(xx, yy);
            int r = (p >> 16 & 255) * (rgb >> 16 & 255) / 255, g = (p >> 8 & 255) * (rgb >> 8 & 255) / 255, b = (p & 255) * (rgb & 255) / 255;
            o.setRGB(xx, yy, (p & 0xFF000000) | r << 16 | g << 8 | b);
        }
        return o;
    }

    private static double[] vec(Object o, double... def) {
        if (!(o instanceof List<?> l)) return def;
        double[] v = new double[l.size()];
        for (int i = 0; i < v.length; i++) v[i] = ((Number) l.get(i)).doubleValue();
        return v;
    }

    /** Model space (0 to 16) to the slot: centred, scaled, rotated X then Y then Z (as Quaternionf.rotationXYZ), moved. */
    private static double[] pose(double[] p, double[] rot, double[] tr, double[] sc) {
        double x = (p[0] / 16 - 0.5) * sc[0], y = (p[1] / 16 - 0.5) * sc[1], z = (p[2] / 16 - 0.5) * sc[2];
        double[] v = {x, y, z};
        v = rz(v, Math.toRadians(rot[2]));
        v = ry(v, Math.toRadians(rot[1]));
        v = rx(v, Math.toRadians(rot[0]));
        return new double[] {v[0] + tr[0] / 16, v[1] + tr[1] / 16, v[2] + tr[2] / 16};
    }

    private static double[] rx(double[] v, double a) {
        return new double[] {v[0], v[1] * Math.cos(a) - v[2] * Math.sin(a), v[1] * Math.sin(a) + v[2] * Math.cos(a)};
    }

    private static double[] ry(double[] v, double a) {
        return new double[] {v[0] * Math.cos(a) + v[2] * Math.sin(a), v[1], -v[0] * Math.sin(a) + v[2] * Math.cos(a)};
    }

    private static double[] rz(double[] v, double a) {
        return new double[] {v[0] * Math.cos(a) - v[1] * Math.sin(a), v[0] * Math.sin(a) + v[1] * Math.cos(a), v[2]};
    }

    private static void element(List<Face> out, double[] f, double[] t, Map<String, BufferedImage> faces, double[] rot, double[] tr, double[] sc) {
        double x0 = f[0], y0 = f[1], z0 = f[2], x1 = t[0], y1 = t[1], z1 = t[2];
        Map<String, double[][]> corners = Map.of(
                "up", new double[][] {{x0, y1, z0}, {x1, y1, z0}, {x0, y1, z1}},
                "down", new double[][] {{x0, y0, z1}, {x1, y0, z1}, {x0, y0, z0}},
                "north", new double[][] {{x1, y1, z0}, {x0, y1, z0}, {x1, y0, z0}},
                "south", new double[][] {{x0, y1, z1}, {x1, y1, z1}, {x0, y0, z1}},
                "west", new double[][] {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z0}},
                "east", new double[][] {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z1}});
        Map<String, double[]> normals = Map.of("up", new double[] {0, 1, 0}, "down", new double[] {0, -1, 0}, "north", new double[] {0, 0, -1},
                "south", new double[] {0, 0, 1}, "west", new double[] {-1, 0, 0}, "east", new double[] {1, 0, 0});
        for (var e : faces.entrySet()) {
            double[][] cs = corners.get(e.getKey());
            if (cs == null) continue;
            double[] n = normals.get(e.getKey());
            double[] nn = rx(ry(rz(n, Math.toRadians(rot[2])), Math.toRadians(rot[1])), Math.toRadians(rot[0]));
            if (nn[2] <= 1e-6) continue; // faces away from the viewer
            double[][] p = new double[4][];
            p[0] = pose(cs[0], rot, tr, sc);
            p[1] = pose(cs[1], rot, tr, sc);
            p[2] = pose(cs[2], rot, tr, sc);
            p[3] = new double[] {p[1][0] + p[2][0] - p[0][0], p[1][1] + p[2][1] - p[0][1], p[1][2] + p[2][2] - p[0][2]};
            double depth = (p[0][2] + p[3][2]) / 2;
            // The game's GUI light: tops full, sides by how much they face the light from the front left.
            double light = 0.55 + 0.45 * Math.max(0, nn[1]) + 0.2 * Math.max(0, -nn[0]) + 0.1 * Math.max(0, nn[0]);
            out.add(new Face(p, e.getValue(), depth, Math.min(1, light)));
        }
    }

    private static void paint(GuidePreview.Img c, List<Face> faces, int x, int y) {
        faces.sort(Comparator.comparingDouble(Face::depth));
        Graphics2D g = (Graphics2D) c.g.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        double S = c.S, cx = (x + 8) * S, cy = (y + 8) * S, k = 16 * S;
        for (Face f : faces) {
            double[] a = {cx + f.corners[0][0] * k, cy - f.corners[0][1] * k};
            double[] b = {cx + f.corners[1][0] * k, cy - f.corners[1][1] * k};
            double[] d = {cx + f.corners[2][0] * k, cy - f.corners[2][1] * k};
            double area = (b[0] - a[0]) * (d[1] - a[1]) - (b[1] - a[1]) * (d[0] - a[0]);
            if (Math.abs(area) < 0.5) continue;
            int iw = f.tex.getWidth(), ih = f.tex.getHeight();
            AffineTransform at = new AffineTransform((b[0] - a[0]) / iw, (b[1] - a[1]) / iw, (d[0] - a[0]) / ih, (d[1] - a[1]) / ih, a[0], a[1]);
            g.drawImage(f.tex, at, null);
            if (f.light < 0.999) {
                Path2D.Double poly = new Path2D.Double();
                poly.moveTo(a[0], a[1]);
                poly.lineTo(b[0], b[1]);
                poly.lineTo(b[0] + d[0] - a[0], b[1] + d[1] - a[1]);
                poly.lineTo(d[0], d[1]);
                poly.closePath();
                Shape clip = g.getClip();
                g.setColor(new Color(0, 0, 0, (int) Math.round((1 - f.light) * 255)));
                // Shade only the texture's opaque pixels: draw the shade through the face's alpha.
                BufferedImage mask = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
                for (int yy = 0; yy < ih; yy++) for (int xx = 0; xx < iw; xx++)
                    mask.setRGB(xx, yy, (f.tex.getRGB(xx, yy) >>> 24) > 0 ? ((int) Math.round((1 - f.light) * 255) << 24) : 0);
                g.drawImage(mask, at, null);
                g.setClip(clip);
            }
        }
        g.dispose();
    }
}
