import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Tile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders the Backrooms offline (rf136): the real layout (core BackroomsLayout), drawn with the mod's own
 * blockstates, block models and textures, lit the way Minecraft lights it (block light flooding out from
 * the panels, smooth lighting and ambient occlusion, face shading) and fogged as BackroomsClient fogs it.
 *
 * <pre>
 *   list  &lt;seed&gt; [regions]                         set pieces near the origin, with their showcase spots
 *   shot  &lt;seed&gt; &lt;x&gt; &lt;y&gt; &lt;z&gt; &lt;yaw&gt; &lt;pitch&gt; &lt;out.png&gt; [width height fov]
 *   piece &lt;seed&gt; &lt;id&gt; &lt;nth&gt; &lt;dx&gt; &lt;dy&gt; &lt;dz&gt; &lt;yaw&gt; &lt;pitch&gt; &lt;out.png&gt;   a shot from a piece's showcase spot
 * </pre>
 * Yaw as Minecraft's: 0 looks south (+z), 90 west (-x). Pitch: positive looks down. Run by render.sh.
 */
public class BackroomsPreview {
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");
    static final int R = 64; // blocks drawn round the camera each way
    static final double FOG_NEAR = 2, FOG_FAR = 44;
    static final double[] FOG = {0xBA / 255.0, 0xB4 / 255.0, 0x7A / 255.0};

    // ---- the world ------------------------------------------------------------------------------

    final BackroomsLayout layout;
    final int x0, z0, n, h = BackroomsLayout.HEIGHT;
    final int[] tiles;
    final byte[] light;

    BackroomsPreview(long seed, int cx, int cz) {
        layout = new BackroomsLayout(seed);
        x0 = cx - R;
        z0 = cz - R;
        n = 2 * R;
        tiles = new int[n * n * h];
        java.util.Arrays.fill(tiles, Tile.FILLER);
        for (int z = 0; z < n; z += 16) for (int x = 0; x < n; x += 16) {
            layout.fill(x0 + x, z0 + z, 16, 16, (bx, by, bz, t) -> {
                if (by >= 0 && by < h) tiles[idx(bx, by, bz)] = t;
            });
        }
        light = new byte[tiles.length];
        floodLight();
        // Bake every block in view up front: the render runs on many threads and the caches aren't shared-safe.
        for (int t : java.util.Arrays.stream(tiles).distinct().toArray()) baked(t);
    }

    int idx(int x, int y, int z) {
        return (x - x0) + n * ((z - z0) + n * y);
    }

    boolean in(int x, int y, int z) {
        return x >= x0 && x < x0 + n && z >= z0 && z < z0 + n && y >= 0 && y < h;
    }

    int at(int x, int y, int z) {
        return in(x, y, z) ? tiles[idx(x, y, z)] : Tile.FILLER;
    }

    /** Whether a block stops light and hides its neighbours' faces (a full opaque cube). */
    boolean opaque(int t) {
        int k = Tile.kind(t);
        if (k == Tile.CEILING && Tile.variant(t) == Tile.MISSING) return true;
        return switch (k) {
            case Tile.AIR, Tile.WATER, Tile.PARTITION, Tile.DESK, Tile.CHAIR, Tile.MONITOR, Tile.STAIR, Tile.STAIR_TOP -> false;
            default -> true;
        };
    }

    int emits(int t) {
        int k = Tile.kind(t);
        if (k == Tile.LIGHT || k == Tile.LIGHT_FLICKER) return 15;
        if (k == Tile.MONITOR && (Tile.variant(t) & 4) != 0) return 4;
        return 0;
    }

    void floodLight() {
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int y = 0; y < h; y++) for (int z = z0; z < z0 + n; z++) for (int x = x0; x < x0 + n; x++) {
            int e = emits(at(x, y, z));
            if (e > 0) {
                light[idx(x, y, z)] = (byte) e;
                q.add(new int[] {x, y, z});
            }
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int l = light[idx(p[0], p[1], p[2])] - 1;
            if (l <= 0) continue;
            for (int[] d : dirs) {
                int x = p[0] + d[0], y = p[1] + d[1], z = p[2] + d[2];
                if (!in(x, y, z) || opaque(at(x, y, z))) continue;
                int i = idx(x, y, z);
                if (light[i] >= l) continue;
                light[i] = (byte) l;
                q.add(new int[] {x, y, z});
            }
        }
    }

    double lightAt(int x, int y, int z) {
        return in(x, y, z) ? light[idx(x, y, z)] : 0;
    }

    // ---- tiles to blockstates (as BackroomsPalette) --------------------------------------------------

    static final String[] DIR = {"north", "east", "south", "west", "up", "down"};

    /** {block name, property map} for a tile, or null for air. */
    static Object[] state(int code) {
        int v = Tile.variant(code);
        Map<String, String> p = new HashMap<>();
        String b;
        switch (Tile.kind(code)) {
            case Tile.AIR -> { return null; }
            case Tile.WATER -> { return new Object[] {"water", p}; }
            case Tile.CARPET -> { b = "backrooms_carpet"; p.put("damp", "" + Math.min(2, v)); }
            case Tile.CEILING -> { b = "backrooms_ceiling"; p.put("tile", new String[] {"plain", "stained", "missing", "vent"}[Math.min(3, v)]); }
            case Tile.FILLER -> { b = "backrooms_ceiling"; p.put("tile", "plain"); }
            case Tile.LEDGE -> b = "backrooms_ledge";
            case Tile.WALL, Tile.BASEBOARD, Tile.CROWN -> {
                b = "backrooms_wallpaper";
                p.put("pattern", "" + Math.min(2, Tile.pattern(code)));
                p.put("trim", Tile.kind(code) == Tile.BASEBOARD ? "base" : Tile.kind(code) == Tile.CROWN ? "crown" : "none");
                p.put("decor", new String[] {"none", "outlet", "vent", "streak", "streak_end", "peel"}[Math.min(5, Tile.decor(code))]);
                p.put("axis", Tile.alongZ(code) ? "z" : "x");
            }
            case Tile.STAIR, Tile.STAIR_TOP -> {
                b = "backrooms_stairs";
                p.put("facing", DIR[v]);
                p.put("half", Tile.kind(code) == Tile.STAIR_TOP ? "top" : "bottom");
                p.put("shape", "straight");
            }
            case Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> {
                b = "fluorescent_panel";
                p.put("facing", DIR[v & 7]);
                p.put("pattern", "" + Math.min(2, (v >> 3) & 3));
                p.put("lit", "" + (Tile.kind(code) != Tile.LIGHT_DEAD));
                p.put("flickers", "" + (Tile.kind(code) == Tile.LIGHT_FLICKER));
            }
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER -> {
                b = "office_door";
                p.put("half", Tile.kind(code) == Tile.DOOR_UPPER ? "upper" : "lower");
                p.put("facing", DIR[v & 3]);
                p.put("exit", "" + ((v & 4) != 0));
                p.put("pattern", "" + Math.min(2, (v >> 3) & 3));
                p.put("flipped", "" + ((v & 32) != 0));
            }
            case Tile.PARTITION -> {
                b = "cubicle_partition";
                p.put("north", "" + ((v & 1) != 0));
                p.put("east", "" + ((v & 2) != 0));
                p.put("south", "" + ((v & 4) != 0));
                p.put("west", "" + ((v & 8) != 0));
            }
            case Tile.DESK, Tile.CHAIR, Tile.MONITOR -> {
                b = Tile.kind(code) == Tile.DESK ? "office_desk" : Tile.kind(code) == Tile.CHAIR ? "office_chair" : "office_monitor";
                p.put("facing", DIR[v & 3]);
                p.put("lit", "" + (Tile.kind(code) == Tile.MONITOR && (v & 4) != 0));
                p.put("waterlogged", "" + ((v & Tile.WET) != 0));
                if (Tile.kind(code) == Tile.DESK) p.put("section", new String[] {"single", "leg", "middle", "pedestal"}[Tile.deskSection(v)]);
            }
            default -> { b = "backrooms_ceiling"; p.put("tile", "plain"); }
        }
        return new Object[] {b, p};
    }

    // ---- models ---------------------------------------------------------------------------------------

    /** One box of a model, in block units 0..1, with a texture and uv per face (null: no face). */
    record Face(BufferedImage tex, double[] uv) {}

    record Box(double[] from, double[] to, Face[] faces) {}

    /** A placed model: its boxes and the blockstate's x and y turns. */
    record Part(List<Box> boxes, int rx, int ry) {}

    static final Map<String, BufferedImage> TEXTURES = new HashMap<>();
    static final Map<String, List<Box>> MODELS = new HashMap<>();
    static final Map<Integer, List<Part>> BAKED = new HashMap<>();

    static BufferedImage texture(String ref) {
        BufferedImage img = TEXTURES.get(ref);
        if (img != null) return img;
        String path = ref.replace("relicforge:", "").replace("minecraft:", "");
        try {
            img = ImageIO.read(ASSETS.resolve("textures/" + path + ".png").toFile());
        } catch (IOException e) {
            throw new RuntimeException("texture " + ref, e);
        }
        TEXTURES.put(ref, img);
        return img;
    }

    static JsonObject json(String rel) {
        try {
            return JsonParser.parseString(Files.readString(ASSETS.resolve(rel))).getAsJsonObject();
        } catch (IOException e) {
            throw new RuntimeException(rel, e);
        }
    }

    static String resolve(Map<String, String> tex, String key) {
        String v = key;
        for (int i = 0; i < 8 && v != null && v.startsWith("#"); i++) v = tex.get(v.substring(1));
        return v;
    }

    static double[] vec(JsonArray a) {
        return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    /** Minecraft's default uv for a face of a box (pixels). */
    static double[] defaultUv(String face, double[] f, double[] t) {
        return switch (face) {
            case "north" -> new double[] {16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case "south" -> new double[] {f[0], 16 - t[1], t[0], 16 - f[1]};
            case "west" -> new double[] {f[2], 16 - t[1], t[2], 16 - f[1]};
            case "east" -> new double[] {16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
            case "up" -> new double[] {f[0], f[2], t[0], t[2]};
            default -> new double[] {f[0], 16 - t[2], t[0], 16 - f[2]};
        };
    }

    static List<Box> model(String ref) {
        List<Box> cached = MODELS.get(ref);
        if (cached != null) return cached;
        String r = ref;
        {
            Map<String, String> tex = new HashMap<>();
            JsonArray elements = null;
            String parent = r;
            List<JsonObject> chain = new ArrayList<>();
            while (parent != null && parent.startsWith("relicforge:")) {
                JsonObject m = json("models/" + parent.substring("relicforge:".length()) + ".json");
                chain.add(m);
                parent = m.has("parent") ? m.get("parent").getAsString() : null;
            }
            for (int i = chain.size() - 1; i >= 0; i--) {
                JsonObject m = chain.get(i);
                if (m.has("textures")) for (var e : m.getAsJsonObject("textures").entrySet()) tex.put(e.getKey(), e.getValue().getAsString());
                if (m.has("elements")) elements = m.getAsJsonArray("elements");
            }
            if (elements == null) elements = builtin(parent);
            List<Box> boxes = new ArrayList<>();
            for (JsonElement el : elements) {
                JsonObject o = el.getAsJsonObject();
                double[] f = vec(o.getAsJsonArray("from")), t = vec(o.getAsJsonArray("to"));
                Face[] faces = new Face[6];
                for (var e : o.getAsJsonObject("faces").entrySet()) {
                    JsonObject fo = e.getValue().getAsJsonObject();
                    String tr = resolve(tex, fo.get("texture").getAsString());
                    double[] uv = fo.has("uv") ? new double[] {fo.getAsJsonArray("uv").get(0).getAsDouble(), fo.getAsJsonArray("uv").get(1).getAsDouble(),
                            fo.getAsJsonArray("uv").get(2).getAsDouble(), fo.getAsJsonArray("uv").get(3).getAsDouble()} : defaultUv(e.getKey(), f, t);
                    faces[List.of(DIR).indexOf(e.getKey())] = new Face(texture(tr), uv);
                }
                boxes.add(new Box(new double[] {f[0] / 16, f[1] / 16, f[2] / 16}, new double[] {t[0] / 16, t[1] / 16, t[2] / 16}, faces));
            }
            MODELS.put(ref, boxes);
            return boxes;
        }
    }

    /** The vanilla parents our models use, written out (their elements aren't in this repository). */
    static JsonArray builtin(String parent) {
        String all = "{\"north\":{\"texture\":\"#%1$s\"},\"south\":{\"texture\":\"#%1$s\"},\"east\":{\"texture\":\"#%1$s\"},\"west\":{\"texture\":\"#%1$s\"},";
        String cube = switch (parent) {
            case "minecraft:block/cube_all" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "all")
                    + "\"up\":{\"texture\":\"#all\"},\"down\":{\"texture\":\"#all\"}}}]";
            case "minecraft:block/cube_column" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side")
                    + "\"up\":{\"texture\":\"#end\"},\"down\":{\"texture\":\"#end\"}}}]";
            case "minecraft:block/cube_bottom_top" -> "[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side")
                    + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}}]";
            case "minecraft:block/stairs", "minecraft:block/inner_stairs", "minecraft:block/outer_stairs" ->
                    "[{\"from\":[0,0,0],\"to\":[16,8,16],\"faces\":" + String.format(all, "side") + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}},"
                    + "{\"from\":[8,8,0],\"to\":[16,16,16],\"faces\":" + String.format(all, "side") + "\"up\":{\"texture\":\"#top\"},\"down\":{\"texture\":\"#bottom\"}}}]";
            default -> throw new IllegalStateException("no built-in for " + parent);
        };
        return JsonParser.parseString(cube).getAsJsonArray();
    }

    static List<Part> baked(int code) {
        List<Part> cached = BAKED.get(code);
        if (cached != null) return cached;
        {
            Object[] s = state(code);
            List<Part> parts = new ArrayList<>();
            BAKED.put(code, parts);
            if (s == null || s[0].equals("water")) return parts;
            @SuppressWarnings("unchecked") Map<String, String> props = (Map<String, String>) s[1];
            JsonObject bs = json("blockstates/" + s[0] + ".json");
            if (bs.has("variants")) {
                for (var e : bs.getAsJsonObject("variants").entrySet()) {
                    if (!matches(e.getKey(), props)) continue;
                    JsonElement v = e.getValue();
                    parts.add(part(v.isJsonArray() ? v.getAsJsonArray().get(0).getAsJsonObject() : v.getAsJsonObject()));
                    break;
                }
                if (parts.isEmpty()) throw new IllegalStateException("no variant for " + s[0] + " " + props);
            } else {
                for (JsonElement e : bs.getAsJsonArray("multipart")) {
                    JsonObject o = e.getAsJsonObject();
                    boolean ok = true;
                    if (o.has("when")) for (var w : o.getAsJsonObject("when").entrySet()) ok &= w.getValue().getAsString().equals(props.get(w.getKey()));
                    if (ok) parts.add(part(o.getAsJsonObject("apply")));
                }
            }
            return parts;
        }
    }

    static boolean matches(String key, Map<String, String> props) {
        if (key.isEmpty()) return true;
        for (String kv : key.split(",")) {
            String[] a = kv.split("=");
            if (!a[1].equals(props.get(a[0]))) return false;
        }
        return true;
    }

    static Part part(JsonObject v) {
        return new Part(model(v.get("model").getAsString()), v.has("x") ? v.get("x").getAsInt() : 0, v.has("y") ? v.get("y").getAsInt() : 0);
    }

    // ---- tracing ----------------------------------------------------------------------------------------

    /** World point/direction (block-local, 0..1) into a part's model space: undo its y turn, then its x turn. */
    static double[] toModel(double[] p, int rx, int ry, boolean point) {
        double x = p[0] - (point ? 0.5 : 0), y = p[1] - (point ? 0.5 : 0), z = p[2] - (point ? 0.5 : 0);
        // Blockstate turns are clockwise seen from above (y) and from the east (x); undo y first.
        for (int i = 0; i < ((ry / 90) & 3); i++) { double t = x; x = z; z = -t; }
        for (int i = 0; i < ((rx / 90) & 3); i++) { double t = y; y = -z; z = t; }
        return point ? new double[] {x + 0.5, y + 0.5, z + 0.5} : new double[] {x, y, z};
    }

    static double[] fromModel(double[] d, int rx, int ry) {
        double x = d[0], y = d[1], z = d[2];
        for (int i = 0; i < ((rx / 90) & 3); i++) { double t = z; z = -y; y = t; }
        for (int i = 0; i < ((ry / 90) & 3); i++) { double t = z; z = x; x = -t; }
        return new double[] {x, y, z};
    }

    /** The nearest hit in one block: {t, face index (model), u, v, world normal x, y, z} and the face. */
    record Hit(double t, double[] normal, int rgb, double alpha) {}

    Hit traceBlock(int code, int bx, int by, int bz, double[] o, double[] d, double tMin, double tMax) {
        Hit best = null;
        for (Part part : baked(code)) {
            double[] lo = toModel(new double[] {o[0] - bx, o[1] - by, o[2] - bz}, part.rx, part.ry, true);
            double[] ld = toModel(d, part.rx, part.ry, false);
            for (Box b : part.boxes) {
                double t0 = tMin - 1e-6, t1 = tMax + 1e-6;
                int axis = -1;
                boolean neg = false;
                for (int a = 0; a < 3; a++) {
                    if (Math.abs(ld[a]) < 1e-12) {
                        if (lo[a] < b.from[a] || lo[a] > b.to[a]) { t0 = 1; t1 = 0; }
                        continue;
                    }
                    double ta = (b.from[a] - lo[a]) / ld[a], tb = (b.to[a] - lo[a]) / ld[a];
                    boolean n = ld[a] > 0;
                    if (ta > tb) { double t = ta; ta = tb; tb = t; }
                    if (ta > t0) { t0 = ta; axis = a; neg = n; }
                    if (tb < t1) t1 = tb;
                }
                if (t0 > t1 || axis < 0 || (best != null && t0 >= best.t)) continue;
                // Which face: entering through the min side means the face looking the negative way.
                int face = switch (axis) {
                    case 0 -> neg ? 3 : 1;
                    case 1 -> neg ? 5 : 4;
                    default -> neg ? 0 : 2;
                };
                Face f = b.faces[face];
                if (f == null) continue;
                double[] p = {lo[0] + ld[0] * t0, lo[1] + ld[1] * t0, lo[2] + ld[2] * t0};
                // Where on the face, 0..1 across it in Minecraft's uv orientation.
                double s, tt;
                switch (face) {
                    case 0 -> { s = (b.to[0] - p[0]) / (b.to[0] - b.from[0]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 2 -> { s = (p[0] - b.from[0]) / (b.to[0] - b.from[0]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 3 -> { s = (p[2] - b.from[2]) / (b.to[2] - b.from[2]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 1 -> { s = (b.to[2] - p[2]) / (b.to[2] - b.from[2]); tt = (b.to[1] - p[1]) / (b.to[1] - b.from[1]); }
                    case 4 -> { s = (p[0] - b.from[0]) / (b.to[0] - b.from[0]); tt = (p[2] - b.from[2]) / (b.to[2] - b.from[2]); }
                    default -> { s = (p[0] - b.from[0]) / (b.to[0] - b.from[0]); tt = (b.to[2] - p[2]) / (b.to[2] - b.from[2]); }
                }
                double u = f.uv[0] + (f.uv[2] - f.uv[0]) * clamp(s), v = f.uv[1] + (f.uv[3] - f.uv[1]) * clamp(tt);
                int tw = f.tex.getWidth();
                int px = Math.min(tw - 1, Math.max(0, (int) Math.floor(u / 16 * tw))), py = Math.min(tw - 1, Math.max(0, (int) Math.floor(v / 16 * tw)));
                int argb = f.tex.getRGB(px, py);
                if ((argb >>> 24) < 128) continue;
                double[] nm = new double[3];
                nm[axis] = neg ? -1 : 1;
                best = new Hit(t0, fromModel(nm, part.rx, part.ry), argb & 0xFFFFFF, 1);
            }
        }
        return best;
    }

    static double clamp(double v) {
        return Math.max(0, Math.min(0.99999, v));
    }

    /** Minecraft's lightmap for block light alone (no sky), with its warm tint and the default gamma. */
    static double[] lightmap(double level) {
        double f = level / 15.0, b = f / (4 - 3 * f);
        double r = b, g = b * ((b * 0.6 + 0.4) * 0.6 + 0.4), bl = b * (b * b * 0.6 + 0.4);
        double[] c = {r, g, bl};
        for (int i = 0; i < 3; i++) {
            double x = Math.max(0.03 + c[i] * 0.97, 0);
            double notGamma = 1 - Math.pow(1 - x, 4);
            c[i] = Math.min(1, x + (notGamma - x) * 0.5);
        }
        return c;
    }

    /** Smooth light and ambient occlusion at a hit point on a face with world normal nm. */
    double[] shade(double[] p, double[] nm) {
        int ax = Math.abs(nm[0]) > 0.5 ? 0 : Math.abs(nm[1]) > 0.5 ? 1 : 2;
        double[] q = {p[0] + nm[0] * 0.01, p[1] + nm[1] * 0.01, p[2] + nm[2] * 0.01};
        int[] c = {(int) Math.floor(q[0]), (int) Math.floor(q[1]), (int) Math.floor(q[2])};
        // A face set into a full block (a recessed door leaf, a lens) takes its light from the block it looks at,
        // as Minecraft does for full-collision blocks.
        if (opaque(at(c[0], c[1], c[2]))) c[ax] += nm[ax] > 0 ? 1 : -1;
        // The two in-plane axes, and where in the cell we are along them (from the cell's centre, -0.5..0.5).
        int a1 = (ax + 1) % 3, a2 = (ax + 2) % 3;
        double f1 = q[a1] - c[a1] - 0.5, f2 = q[a2] - c[a2] - 0.5;
        int s1 = f1 >= 0 ? 1 : -1, s2 = f2 >= 0 ? 1 : -1;
        // Bilinear over the 2x2 cells nearest the point, each sampled in front of the face.
        double sum = 0, wsum = 0, ao = 0;
        for (int i = 0; i <= 1; i++) for (int j = 0; j <= 1; j++) {
            int[] cc = c.clone();
            cc[a1] += i * s1;
            cc[a2] += j * s2;
            double w = (i == 0 ? 1 - Math.abs(f1) : Math.abs(f1)) * (j == 0 ? 1 - Math.abs(f2) : Math.abs(f2));
            int t = at(cc[0], cc[1], cc[2]);
            if (opaque(t) && (i | j) != 0) {
                ao += w;
                continue;
            }
            sum += lightAt(cc[0], cc[1], cc[2]) * w;
            wsum += w;
        }
        double level = wsum > 0 ? sum / wsum : lightAt(c[0], c[1], c[2]);
        double[] lm = lightmap(level);
        double faceShade = ax == 1 ? (nm[1] > 0 ? 1.0 : 0.5) : ax == 2 ? 0.8 : 0.6;
        double k = faceShade * (1 - 0.45 * ao);
        return new double[] {lm[0] * k, lm[1] * k, lm[2] * k};
    }

    static final int[][] NEIGHBOURS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    static boolean protrudes(int code) {
        return switch (Tile.kind(code)) {
            case Tile.DOOR_LOWER, Tile.DOOR_UPPER, Tile.LIGHT, Tile.LIGHT_FLICKER, Tile.LIGHT_DEAD -> true;
            case Tile.CEILING -> Tile.variant(code) == Tile.VENT;
            case Tile.WALL, Tile.BASEBOARD, Tile.CROWN -> Tile.decor(code) == Tile.OUTLET || Tile.decor(code) == Tile.WALL_VENT;
            default -> false;
        };
    }

    /** Water in the cell: open water, or furniture or a partition standing in it. */
    static boolean wet(int code) {
        return switch (Tile.kind(code)) {
            case Tile.WATER -> true;
            case Tile.DESK, Tile.CHAIR, Tile.MONITOR -> (Tile.variant(code) & Tile.WET) != 0;
            case Tile.PARTITION -> (Tile.variant(code) & Tile.PARTITION_WET) != 0;
            default -> false;
        };
    }

    /** Traces one ray: colour 0..1. */
    double[] trace(double[] o, double[] d) {
        double[] col = {0, 0, 0};
        double through = 1; // how much still shows (water in front)
        int x = (int) Math.floor(o[0]), y = (int) Math.floor(o[1]), z = (int) Math.floor(o[2]);
        int sx = d[0] > 0 ? 1 : -1, sy = d[1] > 0 ? 1 : -1, sz = d[2] > 0 ? 1 : -1;
        double ix = Math.abs(1 / d[0]), iy = Math.abs(1 / d[1]), iz = Math.abs(1 / d[2]);
        double mx = (sx > 0 ? x + 1 - o[0] : o[0] - x) * ix, my = (sy > 0 ? y + 1 - o[1] : o[1] - y) * iy, mz = (sz > 0 ? z + 1 - o[2] : o[2] - z) * iz;
        double t = 0;
        boolean inWater = wet(at(x, y, z));
        for (int step = 0; step < 400 && t < FOG_FAR + 2; step++) {
            double next = Math.min(mx, Math.min(my, mz));
            int code = at(x, y, z);
            if (wet(code) && !inWater) {
                // The surface: a translucent blue skin over whatever's under it (water's top sits at 14/16).
                double ty = (y + 14 / 16.0 - o[1]) / d[1];
                if (d[1] < 0 && ty >= t - 1e-6 && ty <= next) {
                    double[] p = {o[0] + d[0] * ty, o[1] + d[1] * ty, o[2] + d[2] * ty};
                    double[] l = shade(p, new double[] {0, 1, 0});
                    double ripple = 0.9 + 0.1 * Math.sin(p[0] * 3.1 + Math.sin(p[2] * 2.3) * 2);
                    double[] w = {0.22 * ripple, 0.40 * ripple, 0.72 * ripple};
                    double a = 0.55 * through, f = fog(ty);
                    for (int i = 0; i < 3; i++) col[i] += a * (w[i] * l[i] * 1.6 * (1 - f) + FOG[i] * f);
                    through *= 0.45;
                    inWater = true;
                }
            } else if (!wet(code)) {
                inWater = false;
            }
            // Partitions stand a block and a half tall: their top half shows in the cell above.
            int under = at(x, y - 1, z);
            Hit tall = Tile.kind(under) == Tile.PARTITION ? traceBlock(under, x, y - 1, z, o, d, t, next) : null;
            if (tall != null) {
                code = under;
            }
            // Doors, lamps, vents and outlets stand a little proud of their block, into this one.
            if (tall == null && (Tile.kind(code) == Tile.AIR || Tile.kind(code) == Tile.WATER)) {
                for (int[] n : NEIGHBOURS) {
                    int nc = at(x + n[0], y + n[1], z + n[2]);
                    if (!protrudes(nc)) continue;
                    Hit h = traceBlock(nc, x + n[0], y + n[1], z + n[2], o, d, t, next);
                    if (h != null && (tall == null || h.t < tall.t)) { tall = h; code = nc; }
                }
            }
            if (tall != null || Tile.kind(code) != Tile.AIR && Tile.kind(code) != Tile.WATER) {
                Hit hit = tall != null ? tall : traceBlock(code, x, y, z, o, d, t, next);
                if (hit != null) {
                    double[] p = {o[0] + d[0] * hit.t, o[1] + d[1] * hit.t, o[2] + d[2] * hit.t};
                    double[] l = emits(code) >= 15 && Tile.kind(code) != Tile.MONITOR ? new double[] {1.05, 1.05, 1.02} : shade(p, hit.normal);
                    if (Tile.kind(code) == Tile.MONITOR && emits(code) > 0) l = new double[] {Math.max(l[0], 0.8), Math.max(l[1], 0.8), Math.max(l[2], 0.8)};
                    double f = fog(hit.t);
                    for (int i = 0; i < 3; i++) {
                        double c = ((hit.rgb >> (16 - 8 * i)) & 255) / 255.0 * l[i];
                        col[i] += through * (c * (1 - f) + FOG[i] * f);
                    }
                    return col;
                }
            }
            if (mx < my && mx < mz) { t = mx; x += sx; mx += ix; }
            else if (my < mz) { t = my; y += sy; my += iy; }
            else { t = mz; z += sz; mz += iz; }
        }
        for (int i = 0; i < 3; i++) col[i] += through * FOG[i];
        return col;
    }

    static double fog(double dist) {
        return Math.max(0, Math.min(1, (dist - FOG_NEAR) / (FOG_FAR - FOG_NEAR)));
    }

    BufferedImage render(double ex, double ey, double ez, double yawDeg, double pitchDeg, int w, int hgt, double fov) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        // Minecraft: yaw 0 looks +z, 90 looks -x; pitch positive looks down.
        double[] fwd = {-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
        double[] right = {-Math.cos(yaw), 0, -Math.sin(yaw)};
        double[] cross = {right[1] * fwd[2] - right[2] * fwd[1], right[2] * fwd[0] - right[0] * fwd[2], right[0] * fwd[1] - right[1] * fwd[0]};
        double[] up = cross[1] < 0 ? new double[] {-cross[0], -cross[1], -cross[2]} : cross;
        double tan = Math.tan(Math.toRadians(fov) / 2);
        BufferedImage img = new BufferedImage(w, hgt, BufferedImage.TYPE_INT_RGB);
        int ss = 2;
        java.util.stream.IntStream.range(0, hgt).parallel().forEach(py -> {
            for (int px = 0; px < w; px++) {
                double[] acc = new double[3];
                for (int sy = 0; sy < ss; sy++) for (int sx = 0; sx < ss; sx++) {
                    double nx = ((px + (sx + 0.5) / ss) / w * 2 - 1) * tan * w / hgt;
                    double ny = (1 - (py + (sy + 0.5) / ss) / hgt * 2) * tan;
                    double[] d = {fwd[0] + right[0] * nx + up[0] * ny, fwd[1] + right[1] * nx + up[1] * ny, fwd[2] + right[2] * nx + up[2] * ny};
                    double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
                    double[] c = trace(new double[] {ex, ey, ez}, new double[] {d[0] / len, d[1] / len, d[2] / len});
                    for (int i = 0; i < 3; i++) acc[i] += c[i];
                }
                int r = (int) Math.min(255, acc[0] / (ss * ss) * 255), g = (int) Math.min(255, acc[1] / (ss * ss) * 255), b = (int) Math.min(255, acc[2] / (ss * ss) * 255);
                img.setRGB(px, py, (r << 16) | (g << 8) | b);
            }
        });
        return img;
    }

    public static void main(String[] a) throws IOException {
        long seed = Long.parseLong(a[1]);
        switch (a[0]) {
            case "list" -> {
                BackroomsLayout l = new BackroomsLayout(seed);
                int r = a.length > 2 ? Integer.parseInt(a[2]) : 3;
                for (int rz = -r; rz <= r; rz++) for (int rx = -r; rx <= r; rx++) {
                    BackroomsLayout.Placed last = null;
                    for (BackroomsLayout.Placed p : l.placements(rx, rz)) {
                        if (p == null || p == last) continue;
                        last = p;
                        int[] s = p.piece().showcase(p.ctx());
                        System.out.printf("%-18s floor %d  showcase %d %d %d  box %d,%d to %d,%d  mood %s%n", p.piece().id(), p.floor(), s[0], s[1], s[2],
                                p.ctx().bx0, p.ctx().bz0, p.ctx().bx1, p.ctx().bz1, p.ctx().mood);
                    }
                }
            }
            case "shot" -> {
                double x = Double.parseDouble(a[2]), y = Double.parseDouble(a[3]), z = Double.parseDouble(a[4]);
                shot(seed, x, y, z, a, 5);
            }
            case "piece" -> {
                BackroomsLayout l = new BackroomsLayout(seed);
                String id = a[2];
                int nth = Integer.parseInt(a[3]);
                outer:
                for (int r = 0; r < 12; r++) for (int rz = -r; rz <= r; rz++) for (int rx = -r; rx <= r; rx++) {
                    if (Math.max(Math.abs(rx), Math.abs(rz)) != r) continue;
                    BackroomsLayout.Placed last = null;
                    for (BackroomsLayout.Placed p : l.placements(rx, rz)) {
                        if (p == null || p == last || !p.piece().id().equals(id)) continue;
                        last = p;
                        if (nth-- > 0) continue;
                        int[] s = p.piece().showcase(p.ctx());
                        Piece.Ctx c = p.ctx();
                        System.out.println(id + " at " + c.bx0 + "," + c.bz0 + " to " + c.bx1 + "," + c.bz1 + " floor " + p.floor() + " showcase " + java.util.Arrays.toString(s));
                        shot(seed, s[0] + 0.5 + Double.parseDouble(a[4]), s[1] + 1.62 + Double.parseDouble(a[5]), s[2] + 0.5 + Double.parseDouble(a[6]), a, 7);
                        break outer;
                    }
                }
            }
            default -> throw new IllegalArgumentException(a[0]);
        }
    }

    static void shot(long seed, double x, double y, double z, String[] a, int i) throws IOException {
        BackroomsPreview p = new BackroomsPreview(seed, (int) Math.floor(x), (int) Math.floor(z));
        int w = a.length > i + 3 ? Integer.parseInt(a[i + 3]) : 960, h = a.length > i + 4 ? Integer.parseInt(a[i + 4]) : 540;
        double fov = a.length > i + 5 ? Double.parseDouble(a[i + 5]) : 70;
        BufferedImage img = p.render(x, y, z, Double.parseDouble(a[i]), Double.parseDouble(a[i + 1]), w, h, fov);
        File out = new File(a[i + 2]);
        if (out.getParentFile() != null) out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        System.out.println("wrote " + out);
    }
}
