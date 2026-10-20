package com.jams.relicforge.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No z-fighting: no two faces of a model (or of two parts of a multipart block that can show together, or of two
 * cubes on one Facsimile bone) lie in the same plane, face the same way and overlap. Where they do the renderer
 * can't tell which is in front and their textures flicker through each other. Faces are compared in block space,
 * after element rotations and blockstate turns, the same way tools/zfight.py does; that script fixes what this
 * finds ({@code python3 tools/zfight.py}), and every model generator runs it on the way out.
 */
class ModelZFightTest {
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");
    static final Path FACSIMILE = Path.of("src/main/resources/data/relicforge/relicforge/facsimile");
    static final String[] FACES = {"west", "east", "down", "up", "north", "south"};
    static final double MIN_OVERLAP = 0.001;

    record Face(String owner, int element, String name, double[][] pts, double[] n) {}

    @Test
    void modelsHaveNoCoplanarOverlappingFaces() throws IOException {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(ASSETS.resolve("models"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonObject m = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (!m.has("elements")) continue;
                for (Face[] f : fights(faces(m.getAsJsonArray("elements"), identity(), p.toString(), true)))
                    bad.add(p + ": elements " + f[0].element + " and " + f[1].element + " on their " + f[0].name + " face");
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " pairs of faces z-fight (run python3 tools/zfight.py):\n" + summary(bad));
    }

    @Test
    void multipartBlocksHaveNoCoplanarOverlappingFaces() throws IOException {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.list(ASSETS.resolve("blockstates"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonObject state = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (!state.has("multipart")) continue;
                JsonArray parts = state.getAsJsonArray("multipart");
                List<Face> all = new ArrayList<>();
                List<JsonElement> whens = new ArrayList<>();
                for (int i = 0; i < parts.size(); i++) {
                    JsonObject part = parts.get(i).getAsJsonObject();
                    whens.add(part.get("when"));
                    JsonElement ap = part.get("apply");
                    JsonObject apply = ap.isJsonArray() ? ap.getAsJsonArray().get(0).getAsJsonObject() : ap.getAsJsonObject();
                    JsonArray els = elementsOf(apply.get("model").getAsString());
                    if (els == null) continue;
                    double[][] xf = stateRot(intOr(apply, "x"), intOr(apply, "y"));
                    all.addAll(faces(els, xf, i + "|" + apply.get("model").getAsString(), true));
                }
                for (Face[] f : fights(all)) {
                    String[] a = f[0].owner.split("\\|"), b = f[1].owner.split("\\|");
                    if (a[0].equals(b[0])) continue;
                    if (a[1].equals(b[1]) && f[0].element == f[1].element && f[0].name.equals(f[1].name)) continue;
                    if (!canCoexist(whens.get(Integer.parseInt(a[0])), whens.get(Integer.parseInt(b[0])))) continue;
                    bad.add(p + ": " + a[1] + " element " + f[0].element + " and " + b[1] + " element " + f[1].element + " on " + f[0].name);
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " pairs of multipart faces z-fight (run python3 tools/zfight.py):\n" + summary(bad));
    }

    @Test
    void facsimileBonesHaveNoCoplanarOverlappingCubes() throws IOException {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(FACSIMILE)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonObject part = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (!part.has("bones")) continue;
                for (JsonElement b : part.getAsJsonArray("bones")) {
                    JsonObject bone = b.getAsJsonObject();
                    if (!bone.has("cubes")) continue;
                    for (Face[] f : fights(faces(bone.getAsJsonArray("cubes"), identity(), "", false)))
                        bad.add(p + ": bone " + bone.get("name").getAsString() + " cubes " + f[0].element + " and " + f[1].element
                                + " on their " + f[0].name + " face");
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " pairs of Facsimile cube faces z-fight (run python3 tools/zfight.py):\n" + summary(bad));
    }

    static String summary(List<String> bad) {
        return String.join("\n", bad.subList(0, Math.min(40, bad.size()))) + (bad.size() > 40 ? "\n..." : "");
    }

    // ---- loading ----

    static final Map<String, JsonArray> ELEMENTS = new HashMap<>();

    /** A relicforge model's elements, its own or the parent's it inherits; null for vanilla or none. */
    static JsonArray elementsOf(String ref) throws IOException {
        Set<String> seen = new HashSet<>();
        while (ref != null && ref.startsWith("relicforge:") && seen.add(ref)) {
            Path p = ASSETS.resolve("models").resolve(ref.substring("relicforge:".length()) + ".json");
            if (!Files.exists(p)) return null;
            JsonObject m = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
            if (m.has("elements")) return m.getAsJsonArray("elements");
            ref = m.has("parent") ? m.get("parent").getAsString() : null;
        }
        return null;
    }

    static int intOr(JsonObject o, String k) {
        return o.has(k) ? o.get(k).getAsInt() : 0;
    }

    static Set<String> values(JsonElement v) {
        return Set.of(v.getAsString().toLowerCase(java.util.Locale.ROOT).split("\\|"));
    }

    /** A multipart 'when' as alternatives, each a property -> allowed values map (an OR of ANDs). */
    static List<Map<String, Set<String>>> clauses(JsonElement when) {
        List<Map<String, Set<String>>> out = new ArrayList<>();
        if (when == null || when.isJsonNull()) {
            out.add(Map.of());
            return out;
        }
        JsonObject w = when.getAsJsonObject();
        if (w.has("OR")) {
            for (JsonElement e : w.getAsJsonArray("OR")) out.addAll(clauses(e));
            return out;
        }
        if (w.has("AND")) {
            out.add(Map.of());
            for (JsonElement e : w.getAsJsonArray("AND")) {
                List<Map<String, Set<String>>> next = new ArrayList<>();
                for (Map<String, Set<String>> a : out) {
                    for (Map<String, Set<String>> b : clauses(e)) {
                        Map<String, Set<String>> m = new HashMap<>(a);
                        boolean ok = true;
                        for (var en : b.entrySet()) {
                            Set<String> s = new HashSet<>(en.getValue());
                            if (m.containsKey(en.getKey())) s.retainAll(m.get(en.getKey()));
                            if (s.isEmpty()) ok = false;
                            m.put(en.getKey(), s);
                        }
                        if (ok) next.add(m);
                    }
                }
                out = next;
            }
            return out;
        }
        Map<String, Set<String>> m = new HashMap<>();
        for (var en : w.entrySet()) m.put(en.getKey(), values(en.getValue()));
        out.add(m);
        return out;
    }

    static boolean canCoexist(JsonElement w1, JsonElement w2) {
        for (Map<String, Set<String>> a : clauses(w1)) {
            outer:
            for (Map<String, Set<String>> b : clauses(w2)) {
                for (var en : a.entrySet()) {
                    Set<String> other = b.get(en.getKey());
                    if (other != null && other.stream().noneMatch(en.getValue()::contains)) continue outer;
                }
                return true;
            }
        }
        return false;
    }

    // ---- geometry ----

    static double[][] identity() {
        return new double[][]{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
    }

    /** Right-handed rotation about x, y or z (FaceBakery's setAngleAxis). */
    static double[][] rot(String axis, double deg) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
        return switch (axis) {
            case "x" -> new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}};
            case "y" -> new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
            default -> new double[][]{{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
        };
    }

    static double[][] mul(double[][] a, double[][] b) {
        double[][] o = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) o[i][j] += a[i][k] * b[k][j];
        return o;
    }

    static double[] mul(double[][] m, double[] v) {
        return new double[]{m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2], m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2],
                m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2]};
    }

    /** A blockstate variant's turn (BlockModelRotation: Y(-y) after X(-x)), about the block centre. */
    static double[][] stateRot(int x, int y) {
        return mul(rot("y", -y), rot("x", -x));
    }

    static double[] vec(JsonArray a) {
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    /** Every face of the elements in block space; model: only the faces it lists (Facsimile cubes draw all six). */
    static List<Face> faces(JsonArray elements, double[][] xf, String owner, boolean model) {
        List<Face> out = new ArrayList<>();
        for (int i = 0; i < elements.size(); i++) {
            JsonObject e = elements.get(i).getAsJsonObject();
            double[] f = vec(e.getAsJsonArray("from")), t = vec(e.getAsJsonArray("to"));
            double[][] em = identity();
            double[] origin = {8, 8, 8};
            double scale = 1;
            int rax = -1;
            JsonObject r = e.has("rotation") ? e.getAsJsonObject("rotation") : null;
            if (r != null && r.get("angle").getAsDouble() != 0) {
                String axis = r.get("axis").getAsString();
                double angle = r.get("angle").getAsDouble();
                em = rot(axis, angle);
                if (r.has("origin")) origin = vec(r.getAsJsonArray("origin"));
                rax = "xyz".indexOf(axis);
                if (r.has("rescale") && r.get("rescale").getAsBoolean()) scale = 1 / Math.cos(Math.toRadians(angle));
            }
            for (int fi = 0; fi < 6; fi++) {
                String name = FACES[fi];
                if (model && !(e.has("faces") && e.getAsJsonObject("faces").has(name))) continue;
                int ax = fi / 2;
                boolean side = fi % 2 == 1;
                int u = ax == 0 ? 1 : 0, v = ax == 2 ? 1 : 2;
                double w = side ? t[ax] : f[ax];
                double[][] uv = {{f[u], f[v]}, {t[u], f[v]}, {t[u], t[v]}, {f[u], t[v]}};
                double[][] pts = new double[4][];
                for (int k = 0; k < 4; k++) {
                    double[] p = new double[3];
                    p[ax] = w;
                    p[u] = uv[k][0];
                    p[v] = uv[k][1];
                    double[] d = mul(em, new double[]{p[0] - origin[0], p[1] - origin[1], p[2] - origin[2]});
                    for (int c = 0; c < 3; c++) if (c != rax) d[c] *= scale;
                    double[] q = {d[0] + origin[0] - 8, d[1] + origin[1] - 8, d[2] + origin[2] - 8};
                    q = mul(xf, q);
                    pts[k] = new double[]{q[0] + 8, q[1] + 8, q[2] + 8};
                }
                double[] n = new double[3];
                n[ax] = side ? 1 : -1;
                out.add(new Face(owner, i, name, pts, mul(xf, mul(em, n))));
            }
        }
        return out;
    }

    static List<Face[]> fights(List<Face> faces) {
        Map<String, List<Face>> buckets = new HashMap<>();
        for (Face f : faces) {
            double d = f.n[0] * f.pts[0][0] + f.n[1] * f.pts[0][1] + f.n[2] * f.pts[0][2];
            String key = String.format(java.util.Locale.ROOT, "%.3f,%.3f,%.3f,%.3f", f.n[0] + 0.0, f.n[1] + 0.0, f.n[2] + 0.0, d + 0.0);
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(f);
        }
        List<Face[]> out = new ArrayList<>();
        for (List<Face> g : buckets.values()) {
            for (int i = 0; i < g.size(); i++) {
                for (int j = i + 1; j < g.size(); j++) {
                    Face a = g.get(i), b = g.get(j);
                    if (a.owner.equals(b.owner) && a.element == b.element) continue;
                    if (overlap(a, b) > MIN_OVERLAP) out.add(new Face[]{a, b});
                }
            }
        }
        return out;
    }

    static double[][] project(Face f, double[] u, double[] v) {
        double[][] p = new double[4][];
        for (int k = 0; k < 4; k++) {
            double[] q = f.pts[k];
            p[k] = new double[]{q[0] * u[0] + q[1] * u[1] + q[2] * u[2], q[0] * v[0] + q[1] * v[1] + q[2] * v[2]};
        }
        return ccw(List.of(p)).toArray(new double[0][]);
    }

    static double signed(List<double[]> poly) {
        double s = 0;
        for (int i = 0; i < poly.size(); i++) {
            double[] a = poly.get((i + poly.size() - 1) % poly.size()), b = poly.get(i);
            s += a[0] * b[1] - b[0] * a[1];
        }
        return s / 2;
    }

    static List<double[]> ccw(List<double[]> poly) {
        if (signed(poly) >= 0) return poly;
        List<double[]> r = new ArrayList<>(poly);
        java.util.Collections.reverse(r);
        return r;
    }

    /** Area two coplanar quads share (Sutherland-Hodgman). */
    static double overlap(Face a, Face b) {
        double[] n = a.n, h = Math.abs(n[0]) < 0.9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0};
        double[] u = cross(n, h);
        double l = Math.sqrt(u[0] * u[0] + u[1] * u[1] + u[2] * u[2]);
        u = new double[]{u[0] / l, u[1] / l, u[2] / l};
        double[] v = cross(n, u);
        double[][] clip = project(b, u, v);
        List<double[]> poly = new ArrayList<>(List.of(project(a, u, v)));
        for (int i = 0; i < clip.length && !poly.isEmpty(); i++) {
            double[] p0 = clip[(i + clip.length - 1) % clip.length], p1 = clip[i];
            List<double[]> in = poly;
            poly = new ArrayList<>();
            for (int j = 0; j < in.size(); j++) {
                double[] s = in.get((j + in.size() - 1) % in.size()), e = in.get(j);
                boolean ein = side(p0, p1, e) >= -1e-9, sin = side(p0, p1, s) >= -1e-9;
                if (ein) {
                    if (!sin) poly.add(cut(s, e, p0, p1));
                    poly.add(e);
                } else if (sin) poly.add(cut(s, e, p0, p1));
            }
        }
        return poly.size() < 3 ? 0 : Math.abs(signed(poly));
    }

    static double side(double[] a, double[] b, double[] p) {
        return (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]);
    }

    static double[] cut(double[] p, double[] q, double[] a, double[] b) {
        double dx1 = q[0] - p[0], dy1 = q[1] - p[1], dx2 = b[0] - a[0], dy2 = b[1] - a[1];
        double den = dx1 * dy2 - dy1 * dx2;
        if (Math.abs(den) < 1e-12) return q;
        double t = ((a[0] - p[0]) * dy2 - (a[1] - p[1]) * dx2) / den;
        return new double[]{p[0] + t * dx1, p[1] + t * dy1};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
