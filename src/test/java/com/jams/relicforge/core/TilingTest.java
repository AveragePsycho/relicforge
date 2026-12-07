package com.jams.relicforge.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Visual QA layer 1 (2026-12-07): a texture that covers walls and floors must not show its 16 px period. A FIELD
 * texture (on 4 or more faces of a full-cube element of some block) fails when the step across its wrap edge stands out
 * from the lines inside it (a grid on the wall), or when one half is brighter than the other (bands or a checker), past
 * vanilla's 97th percentile. The same measures as {@code tools/tiling_check.py}, which also prints a report and draws a
 * tiled sheet of the worst for a person or the judge to look at; small standout spots are only reported there.
 * Textures meant to join others (wallpaper rows, panel sets) stay on {@code src/test/resources/tiling_allowlist.txt}
 * with a reason. The list only shrinks.
 */
class TilingTest {
    static final Path BLOCK = Path.of("src/main/resources/assets/relicforge/textures/block");
    static final Path ALLOW = Path.of("src/test/resources/tiling_allowlist.txt");
    /** Vanilla 1.20.1's 97th percentile over its opaque 16 px block textures (tools/tiling_check.py BAND). */
    static final double SEAM_X = 2.83, SEAM_Y = 2.90, DRIFT = 0.22;
    static final String[] FACES = {"down", "up", "north", "south", "west", "east"};

    @Test
    void fieldTexturesDoNotShowTheirTile() throws IOException {
        Map<String, String> allowed = allowList();
        List<String> bad = new ArrayList<>(), fixed = new ArrayList<>();
        TreeSet<String> field = fieldTextures();
        for (String rel : field) {
            Path p = BLOCK.resolve(rel + ".png");
            if (!Files.exists(p)) continue;
            String why = problem(ImageIO.read(p.toFile()));
            if (why != null && !allowed.containsKey(rel)) bad.add(rel + ": " + why);
            if (why == null && allowed.containsKey(rel)) fixed.add(rel);
        }
        List<String> stale = allowed.keySet().stream().filter(a -> !field.contains(a)).toList();
        assertTrue(bad.isEmpty(), bad.size() + " wall and floor textures show their tile when they repeat (python3 "
                + "tools/tiling_check.py sheet out.png; repaint, or list a texture meant to join others in " + ALLOW
                + " with the reason):\n  " + String.join("\n  ", bad));
        assertTrue(fixed.isEmpty(), fixed.size() + " textures on the tiling allow-list now pass: take their lines out:\n  "
                + String.join("\n  ", fixed));
        assertTrue(stale.isEmpty(), stale.size() + " tiling allow-list lines name no field texture: take them out:\n  "
                + String.join("\n  ", stale));
    }

    @Test
    void measuresSeeWhatTheyShould() {
        int[][] calm = new int[16][16], grid = new int[16][16], banded = new int[16][16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            calm[y][x] = 120 + ((x * 7 + y * 13) % 5) * 4;
            grid[y][x] = x == 0 ? 40 : calm[y][x];
            banded[y][x] = calm[y][x] - (y < 8 ? 0 : 50);
        }
        assertEquals(null, problem(image(calm)));
        assertTrue(problem(image(grid)).contains("seam_x"));
        assertTrue(problem(image(banded)).contains("drift"));
    }

    /** Why a texture shows its tile, or null (also for one the rule doesn't cover: not 16 px wide, not fully opaque). */
    static String problem(BufferedImage im) {
        if (im == null || im.getWidth() != 16 || im.getHeight() % 16 != 0) return null;
        double[][] L = new double[16][16];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int c = im.getRGB(x, y);
            if ((c >>> 24) != 255) return null;
            L[y][x] = 0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255);
        }
        double[] col = new double[16], row = new double[16];
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            col[i] += Math.abs(L[j][i] - L[j][(i + 1) % 16]) / 16;
            row[i] += Math.abs(L[i][j] - L[(i + 1) % 16][j]) / 16;
        }
        double[] flat = new double[256];
        double left = 0, right = 0, top = 0, bottom = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            flat[y * 16 + x] = L[y][x];
            if (x < 8) left += L[y][x]; else right += L[y][x];
            if (y < 8) top += L[y][x]; else bottom += L[y][x];
        }
        Arrays.sort(flat);
        double range = flat[243] - flat[12] + 1;
        double drift = Math.max(Math.abs(left - right), Math.abs(top - bottom)) / 128 / range;
        List<String> out = new ArrayList<>();
        double sx = seam(col), sy = seam(row);
        if (sx > SEAM_X) out.add(String.format("seam_x %.2f over %.2f", sx, SEAM_X));
        if (sy > SEAM_Y) out.add(String.format("seam_y %.2f over %.2f", sy, SEAM_Y));
        if (drift > DRIFT) out.add(String.format("drift %.3f over %.2f", drift, DRIFT));
        return out.isEmpty() ? null : String.join("; ", out);
    }

    /** The wrap line's mean step against the 90th percentile of the 15 interior lines' (index 12 of 15). */
    static double seam(double[] lines) {
        double[] inner = Arrays.copyOf(lines, 15);
        Arrays.sort(inner);
        return lines[15] / (inner[12] + 1.0);
    }

    /** Textures (paths under textures/block, no .png) on 4 or more faces of a full-cube element of some block. */
    static TreeSet<String> fieldTextures() throws IOException {
        TreeSet<String> out = new TreeSet<>();
        for (Path p : ModelAssetsTest.files(ModelAssetsTest.ASSETS.resolve("blockstates"), ".json")) {
            for (String ref : new TreeSet<>(ModelAssetsTest.stateModels(p))) {
                Map<String, String> tex = new HashMap<>();
                JsonArray els = chain(ref, tex, 0);
                if (els == null) continue;
                for (JsonElement e : els) {
                    JsonObject el = e.getAsJsonObject();
                    if (!full(el.getAsJsonArray("from"), 0) || !full(el.getAsJsonArray("to"), 16) || !el.has("faces")) continue;
                    Map<String, Integer> count = new HashMap<>();
                    for (Map.Entry<String, JsonElement> f : el.getAsJsonObject("faces").entrySet()) {
                        String v = f.getValue().getAsJsonObject().get("texture").getAsString();
                        for (int n = 0; v.startsWith("#") && n < 16; n++) v = tex.getOrDefault(v.substring(1), "#?");
                        count.merge(v, 1, Integer::sum);
                    }
                    count.forEach((t, n) -> {
                        if (n >= 4 && t.startsWith("relicforge:block/")) out.add(t.substring("relicforge:block/".length()));
                    });
                }
            }
        }
        return out;
    }

    /** Like ModelAssetsTest.chain, with vanilla's full-cube parents written out (their json is not in the repo). */
    static JsonArray chain(String ref, Map<String, String> tex, int depth) throws IOException {
        String r = ModelAssetsTest.full(ref);
        Map<String, String> cube = CUBES.get(r);
        if (cube != null) {
            JsonObject faces = new JsonObject();
            cube.forEach((f, v) -> {
                JsonObject d = new JsonObject();
                d.addProperty("texture", v);
                faces.add(f, d);
            });
            JsonObject el = new JsonObject();
            el.add("from", vec(0));
            el.add("to", vec(16));
            el.add("faces", faces);
            JsonArray a = new JsonArray();
            a.add(el);
            return a;
        }
        if (!r.startsWith("relicforge:")) return null;
        JsonObject m = ModelAssetsTest.model(r);
        if (m == null || depth > 16) return null;
        JsonArray els = null;
        if (m.has("parent") && !m.get("parent").getAsString().contains("builtin/")) els = chain(m.get("parent").getAsString(), tex, depth + 1);
        if (m.has("textures")) for (Map.Entry<String, JsonElement> t : m.getAsJsonObject("textures").entrySet())
            tex.put(t.getKey(), t.getValue().getAsString());
        return m.has("elements") ? m.getAsJsonArray("elements") : els;
    }

    static final Map<String, Map<String, String>> CUBES = new HashMap<>();

    static {
        Map<String, String> all = new TreeMap<>(), cube = new TreeMap<>(), column = new TreeMap<>(), bottomTop = new TreeMap<>(),
                orientable = new TreeMap<>();
        for (String f : FACES) {
            boolean end = f.equals("up") || f.equals("down");
            all.put(f, "#all");
            cube.put(f, "#" + f);
            column.put(f, end ? "#end" : "#side");
            bottomTop.put(f, f.equals("up") ? "#top" : f.equals("down") ? "#bottom" : "#side");
            orientable.put(f, end ? "#top" : f.equals("north") ? "#front" : "#side");
        }
        CUBES.put("minecraft:block/cube_all", all);
        CUBES.put("minecraft:block/cube", cube);
        CUBES.put("minecraft:block/cube_column", column);
        CUBES.put("minecraft:block/cube_bottom_top", bottomTop);
        CUBES.put("minecraft:block/orientable", orientable);
    }

    static boolean full(JsonArray a, double v) {
        for (JsonElement e : a) if (e.getAsDouble() != v) return false;
        return true;
    }

    static JsonArray vec(double v) {
        JsonArray a = new JsonArray();
        for (int i = 0; i < 3; i++) a.add(v);
        return a;
    }

    static BufferedImage image(int[][] lum) {
        BufferedImage im = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int v = Math.max(0, Math.min(255, lum[y][x]));
            im.setRGB(x, y, 0xFF000000 | v << 16 | v << 8 | v);
        }
        return im;
    }

    static Map<String, String> allowList() throws IOException {
        Map<String, String> out = new TreeMap<>();
        if (!Files.exists(ALLOW)) return out;
        for (String line : Files.readAllLines(ALLOW)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int hash = line.indexOf('#');
            out.put((hash < 0 ? line : line.substring(0, hash)).strip(), hash < 0 ? "" : line.substring(hash + 1).strip());
        }
        return out;
    }
}
