package com.jams.relicforge.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Visual QA layer 1 (2026-12-07): the asset files hang together, so the game never draws the magenta-and-black
 * missing texture or a sliver of a neighbour's pixels. Every blockstate names models that exist; every model's parent
 * exists; every texture a model names exists; every face of a model that is drawn (reached from a blockstate, an item
 * model, or named in code) resolves its texture variable; no face's uv, given or Minecraft's default, reads off its
 * texture (rf464: elements standing proud of their block drew green and red edges; generators run fit_uvs from
 * tools/gen_backrooms.py); and every animated texture's .mcmeta matches the frames in its png.
 * Vanilla models and textures are checked when the Minecraft assets are on the test classpath, and skipped when not.
 */
class ModelAssetsTest {
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");
    static final Path SRC = Path.of("src/main/java");
    /** Pixels a uv may run past its texture's edge before it reads a neighbour (generators round to 0.01). */
    static final double SLACK = 0.1;

    @Test
    void blockstatesNameModelsThatExist() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path p : files(ASSETS.resolve("blockstates"), ".json"))
            for (String m : stateModels(p)) if (model(m) == null && !vanillaMissing(m)) bad.add(p.getFileName() + " -> " + m);
        assertTrue(bad.isEmpty(), bad.size() + " blockstate models do not exist:\n  " + String.join("\n  ", bad));
    }

    @Test
    void modelsNameParentsAndTexturesThatExist() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, Path> e : models().entrySet()) {
            JsonObject m = read(e.getValue());
            if (m.has("parent")) {
                String parent = m.get("parent").getAsString();
                if (!parent.startsWith("builtin/") && !parent.startsWith("minecraft:builtin/") && model(parent) == null
                        && !vanillaMissing(parent)) bad.add(e.getKey() + ": parent " + parent);
            }
            if (m.has("textures")) for (Map.Entry<String, JsonElement> t : m.getAsJsonObject("textures").entrySet()) {
                String v = t.getValue().getAsString();
                if (!v.startsWith("#") && !textureExists(v)) bad.add(e.getKey() + ": texture " + t.getKey() + " = " + v);
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " model parents or textures do not exist:\n  " + String.join("\n  ", bad));
    }

    @Test
    void drawnFacesResolveTheirTextures() throws IOException {
        List<String> bad = new ArrayList<>();
        for (String ref : drawnModels()) {
            if (!ref.startsWith("relicforge:") || model(ref) == null) continue;
            Map<String, String> tex = new HashMap<>();
            JsonArray els = chain(ref, tex, 0);
            if (els == null) continue;
            for (int i = 0; i < els.size(); i++) {
                JsonObject faces = els.get(i).getAsJsonObject().getAsJsonObject("faces");
                if (faces == null) continue;
                for (String face : faces.keySet()) {
                    String v = faces.getAsJsonObject(face).get("texture").getAsString();
                    for (int n = 0; v.startsWith("#") && n < 16; n++) v = tex.getOrDefault(v.substring(1), "#missing");
                    if (v.startsWith("#")) bad.add(ref + ": element " + i + " " + face + " face texture "
                            + faces.getAsJsonObject(face).get("texture").getAsString() + " is never set");
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " drawn faces have no texture (the game draws them magenta and black):\n  "
                + String.join("\n  ", bad));
    }

    @Test
    void uvsStayOnTheirTexture() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Map.Entry<String, Path> e : models().entrySet()) {
            JsonObject m = read(e.getValue());
            if (!m.has("elements")) continue;
            JsonArray els = m.getAsJsonArray("elements");
            for (int i = 0; i < els.size(); i++) {
                JsonObject el = els.get(i).getAsJsonObject();
                JsonObject faces = el.getAsJsonObject("faces");
                if (faces == null) continue;
                double[] f = vec(el.getAsJsonArray("from")), t = vec(el.getAsJsonArray("to"));
                for (String face : faces.keySet()) {
                    JsonObject d = faces.getAsJsonObject(face);
                    double[] uv = d.has("uv") ? vec(d.getAsJsonArray("uv")) : defaultUv(face, f, t);
                    for (double v : uv) if (v < -SLACK || v > 16 + SLACK) {
                        bad.add(e.getKey() + ": element " + i + " " + face + (d.has("uv") ? " uv " : " default uv ")
                                + java.util.Arrays.toString(uv));
                        break;
                    }
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " faces read off their texture and draw a neighbour's pixels "
                + "(give them a uv, or run the model through fit_uvs in tools/gen_backrooms.py):\n  " + String.join("\n  ", bad));
    }

    /** The game refuses a whole model whose element turns by any other angle, or about two axes (photo booth, 2026-12-07). */
    @Test
    void elementRotationsAreOnesTheGameAccepts() throws IOException {
        List<String> bad = new ArrayList<>();
        for (var e : models().entrySet()) {
            JsonObject m = read(e.getValue());
            if (!m.has("elements")) continue;
            JsonArray els = m.getAsJsonArray("elements");
            for (int i = 0; i < els.size(); i++) {
                JsonObject r = els.get(i).getAsJsonObject().getAsJsonObject("rotation");
                if (r == null) continue;
                double angle = r.has("angle") ? r.get("angle").getAsDouble() : 0;
                String axis = r.has("axis") ? r.get("axis").getAsString() : "";
                if (!(angle == 0 || Math.abs(angle) == 22.5 || Math.abs(angle) == 45) || !axis.matches("[xyz]"))
                    bad.add(e.getKey() + " element " + i + ": angle " + angle + " axis '" + axis + "'");
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " element rotations the game rejects (only -45/-22.5/0/22.5/45 about x, y or z):\n  "
                + String.join("\n  ", bad));
    }

    @Test
    void animationsMatchTheirFrames() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path meta : files(ASSETS.resolve("textures"), ".png.mcmeta")) {
            Path png = Path.of(meta.toString().substring(0, meta.toString().length() - ".mcmeta".length()));
            String rel = ASSETS.relativize(meta).toString().replace('\\', '/');
            if (!Files.exists(png)) { bad.add(rel + ": no png beside it"); continue; }
            BufferedImage im = ImageIO.read(png.toFile());
            JsonObject a = read(meta).getAsJsonObject("animation");
            if (a == null) continue;
            int fw = a.has("width") ? a.get("width").getAsInt() : Math.min(im.getWidth(), im.getHeight());
            int fh = a.has("height") ? a.get("height").getAsInt() : fw;
            if (im.getWidth() % fw != 0 || im.getHeight() % fh != 0) {
                bad.add(rel + ": " + im.getWidth() + "x" + im.getHeight() + " is not whole " + fw + "x" + fh + " frames");
                continue;
            }
            int frames = (im.getWidth() / fw) * (im.getHeight() / fh);
            if (a.has("frames")) for (JsonElement fr : a.getAsJsonArray("frames")) {
                int idx = fr.isJsonObject() ? fr.getAsJsonObject().get("index").getAsInt() : fr.getAsInt();
                if (idx < 0 || idx >= frames) bad.add(rel + ": frame " + idx + " of " + frames);
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " animated textures do not match their frames:\n  " + String.join("\n  ", bad));
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    /** Minecraft's own uv for a face with none given, in pixels (net.minecraft.client.renderer.block.model.BlockElement). */
    static double[] defaultUv(String face, double[] f, double[] t) {
        return switch (face) {
            case "north" -> new double[]{16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case "south" -> new double[]{f[0], 16 - t[1], t[0], 16 - f[1]};
            case "west" -> new double[]{f[2], 16 - t[1], t[2], 16 - f[1]};
            case "east" -> new double[]{16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
            case "up" -> new double[]{f[0], f[2], t[0], t[2]};
            default -> new double[]{f[0], 16 - t[2], t[0], 16 - f[2]};
        };
    }

    /** Models the game draws: every blockstate's, every item model, and every model named in code. */
    static TreeSet<String> drawnModels() throws IOException {
        TreeSet<String> out = new TreeSet<>();
        for (Path p : files(ASSETS.resolve("blockstates"), ".json")) for (String m : stateModels(p)) out.add(full(m));
        for (String ref : models().keySet()) if (ref.startsWith("relicforge:item/")) out.add(ref);
        java.util.regex.Pattern named = java.util.regex.Pattern.compile("\"(?:relicforge:)?((?:block|item)/[a-z0-9_/]+)\"");
        for (Path p : files(SRC, ".java")) {
            var m = named.matcher(Files.readString(p));
            while (m.find()) out.add("relicforge:" + m.group(1));
        }
        return out;
    }

    /** Walks a model's parents, filling textures (child wins) and returning the nearest elements. */
    static JsonArray chain(String ref, Map<String, String> tex, int depth) throws IOException {
        JsonObject m = model(ref);
        if (m == null || depth > 16) return null;
        JsonArray els = null;
        if (m.has("parent") && !m.get("parent").getAsString().contains("builtin/")) els = chain(m.get("parent").getAsString(), tex, depth + 1);
        if (m.has("textures")) for (Map.Entry<String, JsonElement> t : m.getAsJsonObject("textures").entrySet())
            tex.put(t.getKey(), t.getValue().getAsString());
        return m.has("elements") ? m.getAsJsonArray("elements") : els;
    }

    static List<String> stateModels(Path p) throws IOException {
        JsonObject s = read(p);
        List<String> out = new ArrayList<>();
        if (s.has("variants")) for (Map.Entry<String, JsonElement> v : s.getAsJsonObject("variants").entrySet()) addModels(v.getValue(), out);
        if (s.has("multipart")) for (JsonElement part : s.getAsJsonArray("multipart")) addModels(part.getAsJsonObject().get("apply"), out);
        return out;
    }

    static void addModels(JsonElement e, List<String> out) {
        if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) out.add(x.getAsJsonObject().get("model").getAsString());
        else out.add(e.getAsJsonObject().get("model").getAsString());
    }

    static String full(String ref) {
        return ref.contains(":") ? ref : "minecraft:" + ref;
    }

    static Map<String, Path> MODELS;

    static Map<String, Path> models() throws IOException {
        if (MODELS == null) {
            MODELS = new java.util.TreeMap<>();
            Path root = ASSETS.resolve("models");
            for (Path p : files(root, ".json")) {
                String rel = root.relativize(p).toString().replace('\\', '/');
                MODELS.put("relicforge:" + rel.substring(0, rel.length() - 5), p);
            }
        }
        return MODELS;
    }

    /** A model's json: the mod's from its folder, vanilla's from the classpath; null when there is none. */
    static JsonObject model(String ref) throws IOException {
        ref = full(ref);
        if (ref.startsWith("relicforge:")) {
            Path p = models().get(ref);
            return p == null ? null : read(p);
        }
        String[] r = ref.split(":", 2);
        try (InputStream in = ModelAssetsTest.class.getClassLoader().getResourceAsStream("assets/" + r[0] + "/models/" + r[1] + ".json")) {
            return in == null ? null : JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /** True when a model of another mod or of vanilla can't be checked here (its assets are not on the classpath). */
    static boolean vanillaMissing(String ref) {
        ref = full(ref);
        if (ref.startsWith("relicforge:")) return false;
        if (!ref.startsWith("minecraft:")) return true;
        return ModelAssetsTest.class.getClassLoader().getResource("assets/minecraft/models/block/stone.json") == null;
    }

    static boolean textureExists(String ref) {
        ref = full(ref);
        String[] r = ref.split(":", 2);
        if (r[0].equals("relicforge")) return Files.exists(ASSETS.resolve("textures").resolve(r[1] + ".png"));
        ClassLoader cl = ModelAssetsTest.class.getClassLoader();
        if (!r[0].equals("minecraft") || cl.getResource("assets/minecraft/textures/block/stone.png") == null) return true;
        return cl.getResource("assets/minecraft/textures/" + r[1] + ".png") != null;
    }

    static JsonObject read(Path p) throws IOException {
        return JsonParser.parseString(Files.readString(p)).getAsJsonObject();
    }

    static double[] vec(JsonArray a) {
        double[] v = new double[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsDouble();
        return v;
    }

    static List<Path> files(Path root, String suffix) throws IOException {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(f -> f.toString().endsWith(suffix)).sorted().toList();
        }
    }
}
