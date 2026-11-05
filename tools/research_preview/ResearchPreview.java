import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.ResearchPlan.Kind;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Renders the Research Floor offline (plan 3, the grand floor): the real plan (core ResearchPlan) ray-marched block by
 * block with the vanilla textures from client-extra.jar and the mod's own, block light flooded out from every lamp the
 * way Minecraft floods it, faces shaded as Minecraft shades them, glass and water see-through and tinted.
 *
 * <pre>
 *   shot &lt;x&gt; &lt;y&gt; &lt;z&gt; &lt;yaw&gt; &lt;pitch&gt; &lt;out.png&gt; [width height fov]   a first-person view (plan coordinates, eye height)
 *   iso  &lt;cutY&gt; &lt;yaw&gt; &lt;out.png&gt; [width height]               a cutaway from above at 35 degrees, everything over cutY gone
 *   plan &lt;cutY&gt; &lt;out.png&gt; [scale]                              straight down, everything over cutY gone
 * </pre>
 * Yaw as Minecraft's: 0 looks south (+z), 90 west (-x), 180 north. Run by render.sh (VANILLA: the unzipped client jar).
 * Defenders and the Head of Security can be stood in a shot with -Dfigures=x,y,z,yaw,kind;... (blocky stand-ins).
 */
public class ResearchPreview {
    // -Dlayout=<seed>: the unstable floor (core.secret.FloorLayout) rolled from that seed, instead of the first floor.
    // -Dshifts=<n>: then re-filed that many times (the building's shift), nobody inside.
    static final ResearchPlan P = System.getProperty("layout") == null ? ResearchPlan.PLAN : ResearchPlan.of(layout());

    static com.jams.relicforge.core.secret.FloorLayout layout() {
        long seed = Long.parseLong(System.getProperty("layout"));
        var l = com.jams.relicforge.core.secret.FloorLayout.roll(seed, 0);
        for (int i = 1; i <= Integer.getInteger("shifts", 0); i++) l = com.jams.relicforge.core.secret.FloorLayout.refile(l, seed, i, new boolean[8]);
        return l;
    }
    static final Path VANILLA = Path.of(System.getProperty("vanilla", "build/research_preview/vanilla/assets/minecraft/textures/block"));
    static final Path MOD = Path.of("src/main/resources/assets/relicforge/textures/block");
    static final int X = P.xs, Y = ResearchPlan.Y, Z = P.zs, B = P.bottom, H = Y - B;

    /** How a block looks: textures for its sides, top and bottom; how much light it gives; what shape; see-through tint. */
    record Look(String side, String top, String bottom, int emit, Shape shape, double[] tint) {}

    enum Shape { FULL, NONE, TOP_SLAB, PANE, CHAIN, STAIRS, BARS, WATER, LECTERN, MODEL }

    static Look full(String t) { return new Look(t, t, t, 0, Shape.FULL, null); }
    static Look full(String side, String top) { return new Look(side, top, top, 0, Shape.FULL, null); }
    static Look lamp(String t) { return new Look(t, t, t, 15, Shape.FULL, null); }
    static Look glass(String t, double r, double g, double b) { return new Look(t, t, t, 0, Shape.FULL, new double[] {r, g, b}); }

    static final String[] ALLOY_CUTS = {"m:house_alloy", "m:house_alloy_1", "m:house_alloy_2", "m:house_alloy_3"};

    static Look look(Kind k, int x, int y, int z) {
        return switch (k) {
            case VOID, AIR, TAG -> null;
            // The alien lab (Jams 2026-11-02): House alloy, raw rock overhead, pool lamps.
            case FLOOR -> full("m:house_alloy", "m:house_alloy_floor");
            case TRIM, BASE, PILLAR, FRIEZE, STRIP, SEAM, CRADLE -> model("house_alloy_trim", 3);
            case WALL, BALCONY, SUPPORT, BEAM, CAP, FRAME, VAULT -> full(ALLOY_CUTS[Math.floorMod(x * 73428767 ^ y * 912931 ^ z * 42317861, 4)]);   // (the game picks a cut at random too)
            case CEILING, ROCK -> full(rock(x, y, z));
            case LIGHT, DOCK_LIGHT, ROOF_LIGHT, SCREEN_BACK, RING_LIGHT -> new Look("m:house_lamp", "m:house_lamp", "m:house_lamp", 13, Shape.FULL, null);
            case VAT -> model("specimen_vat_lower", 6);
            case VAT_TOP -> model("specimen_vat_upper", 6);
            case LATHE -> model("rune_lathe", 4);
            case LINE_VALVE, MAIN_VALVE -> model("line_valve", 5);
            case HOPPER, OUTPUT -> full("v:hopper_outside", "v:hopper_top");
            case LOOM -> model("glyph_loom", 7);
            case ASSEMBLER -> model("assembly_cradle", 3);
            case JUNCTION -> model("conduit_junction", 7);
            case LENS -> model("lens_array", 9);
            case SAMPLES -> model("sample_rack", 0);
            case CONSOLE -> model("lab_console", 6);
            case TANK -> model("pressure_tank" + switch ((P.at(x, y - 1, z) == Kind.TANK ? 1 : 0) + (P.at(x, y + 1, z) == Kind.TANK ? 2 : 0)) {
                case 1 -> "_top"; case 2 -> "_bottom"; case 3 -> "_middle"; default -> ""; }, 0);
            case GRINDER -> model("grinder", 5);
            case CHUTE -> model("hopper_chute", 5);
            case BELT -> model("conveyor_belt", 0);
            case GLASS, CELL_GLASS -> glass("v:glass", 0.95, 0.97, 0.98);
            case FROSTED, SKY_GLASS -> glass("v:tinted_glass", 0.6, 0.55, 0.65);
            case COLUMN_GLASS, SCREEN -> glass("v:light_blue_stained_glass", 0.55, 0.78, 0.95);
            case SCREEN_RED -> glass("v:red_stained_glass", 0.95, 0.35, 0.3);
            case CELL_FLOOR, SILHOUETTE -> full("v:black_concrete");
            case HAZARD_DARK -> full("v:polished_blackstone");
            case HIVE -> full("m:blight_chitin", "m:blight_chitin");
            case HIVE_SPECIMEN -> full("m:blight_chitin");
            case WATER -> new Look("v:water_still", "v:water_still", "v:water_still", 0, Shape.WATER, new double[] {0.35, 0.55, 0.85});
            case TANK_FLOOR -> full("v:dark_prismarine");
            case CABINET -> full("m:records_cabinet_side", "m:records_cabinet_side");
            case DESK -> new Look("v:polished_deepslate", "v:polished_deepslate", "v:polished_deepslate", 0, Shape.TOP_SLAB, null);
            case CHAIR -> new Look("v:polished_deepslate", "v:polished_deepslate", "v:polished_deepslate", 0, Shape.STAIRS, null);
            case LECTERN -> new Look("v:lectern_sides", "v:lectern_top", "v:lectern_base", 0, Shape.LECTERN, null);
            case CART -> full("v:cauldron_side", "v:cauldron_top");
            case TESTING_DOOR, BLAST -> full("v:netherite_block");
            case LIFT, SERVICE_LIFT -> full("m:staff_lift_lower", "m:staff_lift_side");
            case LIFT_TOP, SERVICE_LIFT_TOP -> full("m:staff_lift_upper", "m:staff_lift_side");
            case VALVE -> full("m:containment_valve_steel");
            case INLAY -> full("v:cyan_terracotta");
            case GLOW_INLAY -> glass("v:light_blue_stained_glass", 0.55, 0.78, 0.95);
            case GLOW_RED -> glass("v:red_stained_glass", 0.95, 0.35, 0.3);
            case RAIL -> new Look("v:cyan_stained_glass", "v:cyan_stained_glass_pane_top", "v:cyan_stained_glass_pane_top", 0, Shape.PANE, new double[] {0.3, 0.6, 0.65});
            case STAIRS -> new Look("v:polished_deepslate", "v:polished_deepslate", "v:polished_deepslate", 0, Shape.STAIRS, null);
            case BUBBLER -> full("v:soul_sand");
            case PLINTH, SEC_FLOOR -> full("v:polished_deepslate");
            case CHAIN -> new Look("v:chain", "v:chain", "v:chain", 0, Shape.CHAIN, null);
            case HAZARD -> full("v:orange_terracotta");
            case DOCK -> full("v:polished_blackstone");
            case PANEL -> full("v:deepslate_tiles");
            case RUG -> full("v:blue_wool");
            case RUG_EDGE -> full("v:gray_wool");
            case BOOKSHELF -> full("v:bookshelf", "v:oak_planks");
            case SEAT_N, SEAT_S -> new Look("v:polished_deepslate", "v:polished_deepslate", "v:polished_deepslate", 0, Shape.STAIRS, null);
            case PLANT -> new Look("v:fern", "v:fern", "v:fern", 0, Shape.CHAIN, new double[] {0.45, 0.7, 0.35});
            case DESK_LAMP -> new Look("v:lantern", "v:lantern", "v:lantern", 15, Shape.CHAIN, null);
            case GRATE -> new Look("v:iron_trapdoor", "v:iron_trapdoor", "v:iron_trapdoor", 0, Shape.TOP_SLAB, null);
            case BARS -> new Look("v:iron_bars", "v:iron_bars", "v:iron_bars", 0, Shape.BARS, null);
            case HIVE_LIGHT -> new Look("v:ochre_froglight_side", "v:ochre_froglight_top", "v:ochre_froglight_top", 15, Shape.FULL, null);
            case SEC_WALL -> full("v:polished_blackstone_bricks");
            case ARCHIVE_FLOOR -> full("m:backrooms_carpet");
            case ARCHIVE_WALL -> full(y == 2 ? "m:backrooms_wallpaper_0_base" : "m:backrooms_wallpaper_0");
            case ARCHIVE_CEIL -> full("m:backrooms_ceiling");
            case ARCHIVE_LIGHT, ARCHIVE_FLICKER -> lamp("m:fluorescent_lens_on");
            case RUNE_PLATE -> full("m:house_alloy", "m:house_alloy_floor");   // (a hidden plate: only an awl shows it)
            case RUNE_FLOOR -> Math.floorMod(x + z, 2) != 0 ? full("m:house_alloy", "m:house_alloy_floor") : new Look("p:rune_calm_" + Math.floorMod(x * 7 + z * 5, 8), "p:rune_calm_" + Math.floorMod(x * 7 + z * 5, 8), "p:rune_calm_" + Math.floorMod(x * 7 + z * 5, 8), 7, Shape.FULL, null);
            case RUNE, RUNE_RING -> new Look("p:rune_calm_" + Math.floorMod(x * 7 + y * 3 + z * 5, 8), "p:rune_calm_" + Math.floorMod(x * 7 + y * 3 + z * 5, 8), "p:rune_calm_" + Math.floorMod(x * 7 + y * 3 + z * 5, 8), 7, Shape.FULL, null);
            case RUNE_RED -> Math.floorMod(x + z, 2) != 0 ? full("v:polished_deepslate") : new Look("p:rune_alarm_" + Math.floorMod(x * 7 + z * 5, 8), "p:rune_alarm_" + Math.floorMod(x * 7 + z * 5, 8), "p:rune_alarm_" + Math.floorMod(x * 7 + z * 5, 8), 7, Shape.FULL, null);
            case HOUSE_SIGN -> null;
            case ALARM -> ALARM_ON ? lamp("v:redstone_lamp_on") : full("v:redstone_lamp");
        };
    }

    static final boolean ALARM_ON = Boolean.getBoolean("alarm");
    /** The mains' conduit faces (idx * 8 + this renderer's face: 0 -x, 1 +x, 2 -y, 3 +y, 4 -z, 5 +z); -Dmains=off draws them dark. */
    static final java.util.Set<Long> CONDUITS = new java.util.HashSet<>(), KILNS = new java.util.HashSet<>();
    static final boolean MAINS_LIT = !"off".equals(System.getProperty("mains"));

    // --- the alien lab's models (tools/gen_lab_blocks.py writes lab_models.txt) ----------------------

    /** A model element: box in pixels, unlit (glows), textures on -x +x -y +y -z +z (null: no face). */
    record Elem(double[] box, boolean glow, String[] tex) {}

    static final Map<String, java.util.List<Elem>> MODELS = new HashMap<>();

    static {
        try {
            java.util.List<Elem> cur = null;
            for (String line : Files.readAllLines(Path.of("tools/research_preview/lab_models.txt"))) {
                String[] p = line.trim().split(" ");
                if (p[0].equals("model")) { cur = new java.util.ArrayList<>(); MODELS.put(p[1], cur); continue; }
                if (cur == null || p.length < 13) continue;
                double[] b = new double[6];
                for (int i = 0; i < 6; i++) b[i] = Double.parseDouble(p[i]);
                String[] t = new String[6];
                for (int i = 0; i < 6; i++) t[i] = p[7 + i].equals("-") ? null : p[7 + i];
                cur.add(new Elem(b, p[6].equals("1"), t));
            }
        } catch (IOException e) {
            System.err.println("no lab models: " + e);
        }
    }

    /** A modelled block: the model's name rides in side; emit is its block light. */
    static Look model(String name, int emit) {
        return new Look(name, null, null, emit, Shape.MODEL, null);
    }

    /** As ResearchFloor.rock: deepslate with seams of tuff and basalt. */
    static String rock(int x, int y, int z) {
        long h = (x * 3129871L) ^ (z * 116129781L) ^ (y * 0x9E3779B9L);
        h = h * h * 42317861L + h * 11L;
        int n = (int) Math.floorMod(h >> 16, 20L);
        int band = Math.floorMod((x + z * 2) / 5 + y, 7);
        if (band == 0 || n == 0) return "v:tuff";
        if (band == 3 && n < 12) return "v:smooth_basalt";
        return n < 3 ? "v:cobbled_deepslate" : "v:deepslate";
    }

    /** Quarter turns from north a modelled block is turned (as ResearchFloor.open and its belts). */
    static int turns(int x, int y, int z) {
        Kind k = P.at(x, y, z);
        if (k == Kind.BELT) return P.at(x + 1, y, z) == Kind.BELT || P.at(x - 1, y, z) == Kind.BELT ? 1 : 0;
        if (k == Kind.VAT_TOP) y--;
        int[][] ways = {{0, 1, 2}, {1, 0, 1}, {-1, 0, 3}, {0, -1, 0}};   // south, east, west, north (ResearchFloor.open's order)
        for (int[] w : ways) if (P.at(x + w[0], y, z + w[1]) == Kind.AIR) return w[2];
        return 2;
    }

    /** One clockwise quarter turn (looking down) of a point in pixels. */
    static double[] turn(double x, double z) { return new double[] {16 - z, x}; }

    /** The element's box turned r quarters, in block units. */
    static double[] turned(double[] b, int r) {
        double ax = b[0], az = b[2], bx = b[3], bz = b[5];
        for (int i = 0; i < r; i++) {
            double[] p = turn(ax, az), q = turn(bx, bz);
            ax = Math.min(p[0], q[0]); bx = Math.max(p[0], q[0]); az = Math.min(p[1], q[1]); bz = Math.max(p[1], q[1]);
        }
        return new double[] {ax / 16, b[1] / 16, az / 16, bx / 16, b[4] / 16, bz / 16};
    }

    /** A world face (0..5: -x,+x,-y,+y,-z,+z) back in the model's own frame, r quarters turned. */
    static int modelFace(int face, int r) {
        for (int i = 0; i < r; i++) face = switch (face) { case 1 -> 4; case 5 -> 1; case 0 -> 5; case 4 -> 0; default -> face; };
        return face;
    }
    static final Look[] LOOKS = new Look[X * H * Z];
    static final int[] LIGHT = new int[X * H * Z];

    static int idx(int x, int y, int z) { return ((y - B) * Z + z) * X + x; }

    static boolean in(int x, int y, int z) { return x >= 0 && y >= B && z >= 0 && x < X && y < Y && z < Z; }

    static Look at(int x, int y, int z) { return in(x, y, z) ? LOOKS[idx(x, y, z)] : null; }

    static boolean opaque(Look l) {
        return l != null && l.tint == null && (l.shape == Shape.FULL || l.shape == Shape.LECTERN || l.shape == Shape.MODEL && l.side.equals("house_alloy_trim"));
    }

    static void build() {
        int[] toPreview = {2, 3, 4, 5, 0, 1};   // (Minecraft's face ids: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east)
        for (ResearchPlan.Carving c : P.carvings)
            if (c.role() == com.jams.relicforge.core.secret.HouseArrays.Role.CONDUIT && in(c.x(), c.y(), c.z()))
                CONDUITS.add(((long) idx(c.x(), c.y(), c.z())) * 8 + toPreview[c.face()]);
            else if (c.role() == com.jams.relicforge.core.secret.HouseArrays.Role.KILN && in(c.x(), c.y(), c.z()))
                KILNS.add(((long) idx(c.x(), c.y(), c.z())) * 8 + toPreview[c.face()]);
        for (int x = 0; x < X; x++) for (int y = B; y < Y; y++) for (int z = 0; z < Z; z++)
            LOOKS[idx(x, y, z)] = P.buried(x, y, z) ? null : look(P.at(x, y, z), x, y, z);
        // Block light, flooded out as Minecraft floods it: one less a block, stopped by anything opaque.
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < X; x++) for (int y = B; y < Y; y++) for (int z = 0; z < Z; z++) {
            Look l = LOOKS[idx(x, y, z)];
            if (l != null && l.emit > 0) { LIGHT[idx(x, y, z)] = l.emit; q.add(new int[] {x, y, z}); }
        }
        int[][] ds = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int v = LIGHT[idx(c[0], c[1], c[2])] - 1;
            if (v <= 0) continue;
            for (int[] d : ds) {
                int x = c[0] + d[0], y = c[1] + d[1], z = c[2] + d[2];
                if (!in(x, y, z) || opaque(LOOKS[idx(x, y, z)])) continue;
                int w = LOOKS[idx(x, y, z)] != null && LOOKS[idx(x, y, z)].shape == Shape.WATER ? v - 1 : v;
                if (LIGHT[idx(x, y, z)] >= w) continue;
                LIGHT[idx(x, y, z)] = w;
                q.add(new int[] {x, y, z});
            }
        }
        // -Dcut=<y>: a cutaway, everything from y up taken off after the light is flooded (to look down into a room).
        if (System.getProperty("cut") != null) {
            int cut = Integer.getInteger("cut");
            for (int x = 0; x < X; x++) for (int y = Math.max(B, cut); y < Y; y++) for (int z = 0; z < Z; z++) LOOKS[idx(x, y, z)] = null;
        }
    }

    // --- textures --------------------------------------------------------------------------------

    static final Map<String, BufferedImage> TEX = new java.util.concurrent.ConcurrentHashMap<>();

    static BufferedImage tex(String ref) {
        return TEX.computeIfAbsent(ref, r -> {
            Path p = r.startsWith("m:") ? MOD.resolve(r.substring(2) + ".png") : r.startsWith("p:") ? Path.of("build/research_preview/tex", r.substring(2) + ".png")
                    : VANILLA.resolve(r.substring(2) + ".png");
            try {
                if (Files.exists(p)) return ImageIO.read(p.toFile());
            } catch (IOException ignored) {
            }
            BufferedImage b = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) b.setRGB(i, j, ((i / 4 + j / 4) % 2 == 0) ? 0xFF00FF : 0x202020);
            return b;
        });
    }

    static double[] sample(String ref, double u, double v) {
        BufferedImage b = tex(ref);
        int w = b.getWidth();
        int px = Math.floorMod((int) Math.floor(u * w), w), py = Math.floorMod((int) Math.floor(v * w), w);   // (animated strips: the first frame)
        int c = b.getRGB(px, py);
        int a = (c >>> 24) & 255;
        if (b.getColorModel().hasAlpha() && a < 16) return null;
        return new double[] {((c >> 16) & 255) / 255.0, ((c >> 8) & 255) / 255.0, (c & 255) / 255.0, b.getColorModel().hasAlpha() ? a / 255.0 : 1};
    }

    // --- shapes ----------------------------------------------------------------------------------

    /** The boxes a shape is made of, in block units. */
    static double[][] boxes(Look l, int x, int y, int z) {
        return switch (l.shape) {
            case FULL, WATER, LECTERN, NONE, MODEL -> new double[][] {{0, 0, 0, 1, 1, 1}};
            case TOP_SLAB -> new double[][] {{0, 0.5, 0, 1, 1, 1}};
            case CHAIN -> new double[][] {{0.4, 0, 0.4, 0.6, 1, 0.6}};
            case PANE, BARS -> pane(x, y, z);
            case STAIRS -> stairs(P.at(x, y, z) == Kind.CHAIR ? 1 : P.at(x, y, z) == Kind.SEAT_N ? 0 : P.at(x, y, z) == Kind.SEAT_S ? 2 : P.dir(x, y, z));
        };
    }

    static double[][] pane(int x, int y, int z) {
        boolean ex = joins(x + 1, y, z), wx = joins(x - 1, y, z), sz = joins(x, y, z + 1), nz = joins(x, y, z - 1);
        java.util.List<double[]> out = new java.util.ArrayList<>();
        out.add(new double[] {0.44, 0, 0.44, 0.56, 1, 0.56});
        if (ex) out.add(new double[] {0.5, 0, 0.44, 1, 1, 0.56});
        if (wx) out.add(new double[] {0, 0, 0.44, 0.5, 1, 0.56});
        if (sz) out.add(new double[] {0.44, 0, 0.5, 0.56, 1, 1});
        if (nz) out.add(new double[] {0.44, 0, 0, 0.56, 1, 0.5});
        return out.toArray(new double[0][]);
    }

    static boolean joins(int x, int y, int z) {
        Look l = at(x, y, z);
        return l != null && (l.shape == Shape.PANE || l.shape == Shape.BARS || l.shape == Shape.FULL);
    }

    /** A step climbing {@code dir} (0 north, 1 east, 2 south, 3 west): the bottom half, and the back half above it. */
    static double[][] stairs(int dir) {
        double[] back = switch (dir) {
            case 0 -> new double[] {0, 0.5, 0, 1, 1, 0.5};
            case 1 -> new double[] {0.5, 0.5, 0, 1, 1, 1};
            case 2 -> new double[] {0, 0.5, 0.5, 1, 1, 1};
            default -> new double[] {0, 0.5, 0, 0.5, 1, 1};
        };
        return new double[][] {{0, 0, 0, 1, 0.5, 1}, back};
    }

    // --- figures (blocky stand-ins for defenders and the Head) -------------------------------------

    record Fig(double x, double y, double z, double yaw, String kind) {}

    static final java.util.List<double[]> FIG_BOXES = new java.util.ArrayList<>();   // x0,y0,z0,x1,y1,z1,r,g,b,glow

    static void figures() {
        // "A working lab" step 4: a running lens array's beams (in game, block displays drawn by secret.FloorWorks).
        if (MAINS_LIT) for (ResearchPlan.Works w : P.works) {
            if (!w.kind().equals("beam")) continue;
            double cx = w.focus()[0] + 0.5, cz = w.focus()[2] + 0.5, y0 = w.focus()[1], y1 = w.box()[4] - 1;
            double[] core = {0.85, 0.97, 1.0}, ray = {0.4, 0.85, 1.0};
            fig(cx - 0.3, y0, cz - 0.3, cx + 0.3, y1, cz + 0.3, core, 1);
            for (int[] l : w.parts()) {
                double lx = l[0] + 0.5, ly = l[1] + 0.5, lz = l[2] + 0.5, ty = Math.max(y0 + 1, Math.min(y1 - 1, ly));
                double len = Math.hypot(Math.hypot(cx - lx, cz - lz), ty - ly);
                for (double t = 0.6; t < len - 0.3; t += 0.12) {
                    double f = t / len, x = lx + (cx - lx) * f, y = ly + (ty - ly) * f, z = lz + (cz - lz) * f;
                    fig(x - 0.06, y - 0.06, z - 0.06, x + 0.06, y + 0.06, z + 0.06, ray, 1);
                }
            }
        }
        String s = System.getProperty("figures", "");
        if (s.isEmpty()) return;
        for (String f : s.split(";")) {
            String[] p = f.split(",");
            double x = Double.parseDouble(p[0]), y = Double.parseDouble(p[1]), z = Double.parseDouble(p[2]);
            String kind = p.length > 4 ? p[4] : "sentinel";
            double[] w = {0.88, 0.89, 0.9}, d = {0.18, 0.19, 0.22}, g = {0.35, 0.85, 1.0}, r = {1.0, 0.2, 0.15};
            switch (kind) {
                case "sentry" -> {
                    fig(x - 0.6, y, z - 0.6, x + 0.6, y + 0.5, z + 0.6, d, 0);
                    fig(x - 0.1, y + 0.5, z - 0.1, x + 0.1, y + 1.4, z + 0.1, w, 0);
                    fig(x - 0.45, y + 1.4, z - 0.45, x + 0.45, y + 2.1, z + 0.45, w, 0);
                    fig(x - 0.2, y + 1.55, z - 0.5, x + 0.2, y + 1.95, z - 0.44, r, 1);
                }
                case "seeker" -> {
                    fig(x - 0.4, y + 0.5, z - 0.8, x + 0.4, y + 1.0, z + 0.8, w, 0);
                    for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) fig(x + i * 0.45 - 0.08, y, z + j * 0.55 - 0.08, x + i * 0.45 + 0.08, y + 0.6, z + j * 0.55 + 0.08, d, 0);
                    fig(x - 0.25, y + 0.7, z - 1.1, x + 0.25, y + 1.05, z - 0.8, w, 0);
                    fig(x - 0.12, y + 0.8, z - 1.14, x + 0.12, y + 0.95, z - 1.1, g, 1);
                }
                case "head" -> {
                    fig(x - 1.2, y + 2.2, z - 0.9, x + 1.2, y + 4.2, z + 0.9, w, 0);
                    fig(x - 0.7, y, z - 0.3, x - 0.3, y + 2.2, z + 0.3, d, 0);
                    fig(x + 0.3, y, z - 0.3, x + 0.7, y + 2.2, z + 0.3, d, 0);
                    fig(x - 1.9, y + 1.6, z - 0.4, x - 1.2, y + 4.0, z + 0.4, d, 0);
                    fig(x + 1.2, y + 1.6, z - 0.4, x + 1.9, y + 4.0, z + 0.4, d, 0);
                    fig(x - 0.6, y + 4.2, z - 0.6, x + 0.6, y + 5.0, z + 0.6, w, 0);
                    fig(x - 0.4, y + 4.4, z - 0.66, x + 0.4, y + 4.8, z - 0.6, r, 1);
                    fig(x - 1.0, y + 3.0, z - 0.96, x + 1.0, y + 3.3, z - 0.9, r, 1);
                }
                default -> {   // sentinel
                    fig(x - 0.25, y, z - 0.15, x - 0.05, y + 0.9, z + 0.15, d, 0);
                    fig(x + 0.05, y, z - 0.15, x + 0.25, y + 0.9, z + 0.15, d, 0);
                    fig(x - 0.35, y + 0.9, z - 0.22, x + 0.35, y + 1.6, z + 0.22, w, 0);
                    fig(x - 0.5, y + 0.95, z - 0.12, x - 0.35, y + 1.55, z + 0.12, d, 0);
                    fig(x + 0.35, y + 0.95, z - 0.12, x + 0.5, y + 1.55, z + 0.12, d, 0);
                    fig(x - 0.22, y + 1.6, z - 0.22, x + 0.22, y + 2.0, z + 0.22, w, 0);
                    fig(x - 0.18, y + 1.75, z - 0.25, x + 0.18, y + 1.85, z - 0.22, g, 1);
                }
            }
        }
    }

    static void fig(double x0, double y0, double z0, double x1, double y1, double z1, double[] c, double glow) {
        FIG_BOXES.add(new double[] {x0, y0, z0, x1, y1, z1, c[0], c[1], c[2], glow});
    }

    // --- marching --------------------------------------------------------------------------------

    static double cutY = 999;

    /** The colour seen along a ray from (ox, oy, oz) in direction d. */
    static double[] trace(double ox, double oy, double oz, double dx, double dy, double dz, double far) {
        double[] acc = {0, 0, 0};
        double[] trans = {1, 1, 1};
        if (!in((int) Math.floor(ox), (int) Math.floor(oy), (int) Math.floor(oz))) {
            // From outside: start where the ray enters the plan's box.
            double[] e = hitBox(ox, oy, oz, dx, dy, dz, 0, B, 0, X, Math.min(Y, cutY + 1), Z);
            if (e == null) return acc;
            double s = e[0] + 1e-4;
            ox += dx * s; oy += dy * s; oz += dz * s;
        }
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tdx = Math.abs(1 / dx), tdy = Math.abs(1 / dy), tdz = Math.abs(1 / dz);
        double tx = (dx > 0 ? (x + 1 - ox) : (ox - x)) * tdx, ty = (dy > 0 ? (y + 1 - oy) : (oy - y)) * tdy, tz = (dz > 0 ? (z + 1 - oz) : (oz - z)) * tdz;
        double t = 0;
        // Figures first: the nearest figure box along the ray, if any.
        double figT = 1e9;
        double[] figC = null;
        for (double[] b : FIG_BOXES) {
            double[] h = hitBox(ox, oy, oz, dx, dy, dz, b[0], b[1], b[2], b[3], b[4], b[5]);
            if (h != null && h[0] < figT) {
                figT = h[0];
                double shade = faceShade((int) h[1]);
                double li = b[9] > 0 ? 1 : bright(lightAt(ox + dx * h[0], oy + dy * h[0], oz + dz * h[0])) * shade;
                figC = new double[] {b[6] * li, b[7] * li, b[8] * li};
            }
        }
        boolean inWater = false;
        for (int step = 0; step < 600 && t < far; step++) {
            if (t > figT) {
                for (int i = 0; i < 3; i++) acc[i] += trans[i] * figC[i];
                return acc;
            }
            Look l = in(x, y, z) && y <= cutY ? LOOKS[idx(x, y, z)] : null;
            if (l != null && l.shape == Shape.WATER) {
                // Through water: tinted a little more each block.
                double li = bright(LIGHT[idx(x, y, z)]);
                for (int i = 0; i < 3; i++) { acc[i] += trans[i] * 0.06 * l.tint[i] * li; trans[i] *= 0.86 + 0.1 * l.tint[i]; }
                inWater = true;
            } else if (l != null) {
                double[] hit = hitBlock(l, x, y, z, ox, oy, oz, dx, dy, dz);
                if (hit != null && hit[0] < figT) {
                    double[] c = shadeHit(l, x, y, z, hit, ox + dx * hit[0], oy + dy * hit[0], oz + dz * hit[0], dx, dy, dz);
                    if (c != null) {
                        if (l.tint != null) {
                            double a = l.shape == Shape.PANE ? 0.35 : 0.3;
                            for (int i = 0; i < 3; i++) { acc[i] += trans[i] * a * c[i]; trans[i] *= (1 - a) * l.tint[i] + a * 0.2; }
                        } else {
                            for (int i = 0; i < 3; i++) acc[i] += trans[i] * c[i];
                            return acc;
                        }
                    }
                }
            }
            if (trans[0] + trans[1] + trans[2] < 0.03) return acc;
            if (tx < ty && tx < tz) { x += sx; t = tx; tx += tdx; }
            else if (ty < tz) { y += sy; t = ty; ty += tdy; }
            else { z += sz; t = tz; tz += tdz; }
            if (x < -2 || z < -2 || y < B - 2 || x > X + 1 || z > Z + 1 || y > Y + 1) break;
        }
        if (figC != null) for (int i = 0; i < 3; i++) acc[i] += trans[i] * figC[i];
        return acc;
    }

    /** The nearest hit of the ray on the block's boxes: {t, face (0..5: -x,+x,-y,+y,-z,+z), u, v}. */
    static double[] hitBlock(Look l, int bx, int by, int bz, double ox, double oy, double oz, double dx, double dy, double dz) {
        double[] best = null;
        if (l.shape == Shape.MODEL) {
            java.util.List<Elem> els = MODELS.getOrDefault(l.side, java.util.List.of());
            int r = turns(bx, by, bz);
            for (int i = 0; i < els.size(); i++) {
                double[] b = turned(els.get(i).box(), r);
                double[] h = hitBox(ox, oy, oz, dx, dy, dz, bx + b[0], by + b[1], bz + b[2], bx + b[3], by + b[4], bz + b[5]);
                if (h == null || (best != null && h[0] >= best[0])) continue;
                String ft = els.get(i).tex()[modelFace((int) h[1], r)];
                if (ft == null || ft.equals("m:lab_glass")) continue;   // (vat glass: see through it to the murk)
                best = new double[] {h[0], h[1], i, r};
            }
            return best;
        }
        for (double[] b : boxes(l, bx, by, bz)) {
            double[] h = hitBox(ox, oy, oz, dx, dy, dz, bx + b[0], by + b[1], bz + b[2], bx + b[3], by + b[4], bz + b[5]);
            if (h != null && (best == null || h[0] < best[0])) best = h;
        }
        return best;
    }

    static double[] hitBox(double ox, double oy, double oz, double dx, double dy, double dz, double x0, double y0, double z0, double x1, double y1, double z1) {
        double tmin = -1e9, tmax = 1e9;
        int face = -1;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (o[a] < lo[a] || o[a] > hi[a]) return null;
                continue;
            }
            double t1 = (lo[a] - o[a]) / d[a], t2 = (hi[a] - o[a]) / d[a];
            int f1 = a * 2, f2 = a * 2 + 1;
            if (t1 > t2) { double s = t1; t1 = t2; t2 = s; int fs = f1; f1 = f2; f2 = fs; }
            if (t1 > tmin) { tmin = t1; face = f1; }
            if (t2 < tmax) tmax = t2;
            if (tmin > tmax) return null;
        }
        if (tmax < 1e-6 || tmin < 1e-6) return null;
        return new double[] {tmin, face};
    }

    static double faceShade(int face) {
        return switch (face) { case 2 -> 0.5; case 3 -> 1.0; case 4, 5 -> 0.8; default -> 0.6; };
    }

    static double[] shadeHit(Look l, int bx, int by, int bz, double[] hit, double px, double py, double pz, double dx, double dy, double dz) {
        int face = (int) hit[1];
        String t = face == 3 ? l.top : face == 2 ? l.bottom : l.side;
        boolean glow = false;
        double u, v;
        if (l.shape == Shape.MODEL) {
            Elem e = MODELS.get(l.side).get((int) hit[2]);
            int r = (int) hit[3];
            int mf = modelFace(face, r);
            t = e.tex()[mf];
            glow = e.glow();
            // The hit back in the model's frame, in pixels, and Minecraft's default uv for that face.
            double mx = (px - bx) * 16, my = (py - by) * 16, mz = (pz - bz) * 16;
            for (int i = 0; i < r; i++) { double nx = mz, nz = 16 - mx; mx = nx; mz = nz; }
            switch (mf) {
                case 0 -> { u = mz; v = 16 - my; }
                case 1 -> { u = 16 - mz; v = 16 - my; }
                case 4 -> { u = 16 - mx; v = 16 - my; }
                case 5 -> { u = mx; v = 16 - my; }
                case 3 -> { u = mx; v = mz; }
                default -> { u = mx; v = 16 - mz; }
            }
            double[] c = sample(t, Math.min(15.99, Math.max(0, u)) / 16, Math.min(15.99, Math.max(0, v)) / 16);
            if (c == null || c[3] < 0.3) return null;   // (vat glass: see through it)
            int nx = (int) Math.floor(px - dx * 1e-3), ny = (int) Math.floor(py - dy * 1e-3), nz = (int) Math.floor(pz - dz * 1e-3);
            double li = glow ? 1.0 : bright(Math.max(smoothLight(nx, ny, nz, face, px, py, pz), in(bx, by, bz) ? LIGHT[idx(bx, by, bz)] * 0.8 : 0)) * faceShade(face);
            return new double[] {c[0] * li, c[1] * li, c[2] * li};
        }
        switch (face / 2) {
            case 0 -> { u = pz - Math.floor(pz); v = 1 - (py - Math.floor(py)); }
            case 1 -> { u = px - Math.floor(px); v = pz - Math.floor(pz); }
            default -> { u = px - Math.floor(px); v = 1 - (py - Math.floor(py)); }
        }
        if (l.shape == Shape.FULL && face / 2 != 1 && (P.at(bx, by, bz) == Kind.PILLAR)) { /* (column texture runs up) */ }
        double[] c = sample(t, u, v);
        if (c == null) return null;
        // A machine's House writ (a working lab step 3): a glyph in each quarter of the catwalk floor, lit while it runs.
        if (face == 3) for (ResearchPlan.MachineWrit mw : P.machineWrits)
            if (by == ResearchPlan.FLOOR && bx >= mw.x0() && bx <= mw.x1() && bz >= mw.z0() && bz <= mw.z1()) {
                double cu = (u * 2) % 1, cv = (v * 2) % 1, m = Math.max(Math.abs(cu - 0.5), Math.abs(cv - 0.5));
                int g = Math.floorMod((bx * 31 + bz * 17) + (int) (u * 2) * 5 + (int) (v * 2) * 3, 4);
                boolean mark = m > 0.28 && m < 0.36 && (g != 0 || cu > 0.5) || m < 0.12 && g >= 2 || Math.abs(cu - cv) < 0.05 && m < 0.28 && g == 1;
                if (mark) return MAINS_LIT ? new double[] {0.37, 0.70, 1.0} : new double[] {0.10, 0.12, 0.16};
            }
        // A boiler's Kiln keystone: a lit ring with a cross in it.
        if (KILNS.contains(((long) idx(bx, by, bz)) * 8 + face)) {
            double m = Math.max(Math.abs(u - 0.5), Math.abs(v - 0.5));
            if (m > 0.26 && m < 0.34 || m < 0.2 && (Math.abs(u - v) < 0.05 || Math.abs(u + v - 1) < 0.05)) return MAINS_LIT ? new double[] {0.37, 0.70, 1.0} : new double[] {0.10, 0.12, 0.16};
        }
        // The House mains' conduit grooves (a working lab): a lit channel along the face, notched every quarter.
        if (CONDUITS.contains(((long) idx(bx, by, bz)) * 8 + face)) {
            boolean up = face / 2 != 1 && (in(bx, by + 1, bz) && CONDUITS.contains(((long) idx(bx, by + 1, bz)) * 8 + face)
                    || in(bx, by - 1, bz) && CONDUITS.contains(((long) idx(bx, by - 1, bz)) * 8 + face));
            // (on a floor: along x when the run goes on along x, else along z)
            boolean alongX = face / 2 == 1 && (in(bx + 1, by, bz) && CONDUITS.contains(((long) idx(bx + 1, by, bz)) * 8 + face)
                    || in(bx - 1, by, bz) && CONDUITS.contains(((long) idx(bx - 1, by, bz)) * 8 + face));
            double w = face / 2 == 1 ? Math.abs((alongX ? v : u) - 0.5) : Math.abs((up ? u : v) - 0.5), a2 = face / 2 == 1 ? (alongX ? u : v) : up ? v : u;
            boolean notch = Math.abs(a2 * 4 - Math.round(a2 * 4)) < 0.06 && w < 0.16;
            if (w < 0.05 || notch) return MAINS_LIT ? new double[] {0.37, 0.70, 1.0} : new double[] {0.10, 0.12, 0.16};
        }
        // The light on the face: the block the face looks into, smoothed with its neighbours along the face.
        int nx = bx + (face == 0 ? -1 : face == 1 ? 1 : 0), ny = by + (face == 2 ? -1 : face == 3 ? 1 : 0), nz = bz + (face == 4 ? -1 : face == 5 ? 1 : 0);
        if (l.shape != Shape.FULL) { nx = (int) Math.floor(px - dx * 1e-3); ny = (int) Math.floor(py - dy * 1e-3); nz = (int) Math.floor(pz - dz * 1e-3); }
        double li = l.emit > 0 ? 1.0 : bright(smoothLight(nx, ny, nz, face, px, py, pz)) * faceShade(face);
        return new double[] {c[0] * li, c[1] * li, c[2] * li};
    }

    static double lightAt(double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        return in(ix, iy, iz) ? LIGHT[idx(ix, iy, iz)] : 0;
    }

    /** Light interpolated across the face (smooth lighting, roughly). */
    static double smoothLight(int nx, int ny, int nz, int face, double px, double py, double pz) {
        double sum = 0, w = 0;
        int axis = face / 2;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int x = nx, y = ny, z = nz;
            double fx, fy;
            if (axis == 0) { y += a; z += b; fx = py - Math.floor(py) - 0.5 - a; fy = pz - Math.floor(pz) - 0.5 - b; }
            else if (axis == 1) { x += a; z += b; fx = px - Math.floor(px) - 0.5 - a; fy = pz - Math.floor(pz) - 0.5 - b; }
            else { x += a; y += b; fx = px - Math.floor(px) - 0.5 - a; fy = py - Math.floor(py) - 0.5 - b; }
            if (!in(x, y, z)) continue;
            if (opaque(LOOKS[idx(x, y, z)])) continue;
            double k = Math.max(0, 1 - Math.abs(fx)) * Math.max(0, 1 - Math.abs(fy));
            sum += LIGHT[idx(x, y, z)] * k;
            w += k;
        }
        return w > 0 ? sum / w : in(nx, ny, nz) ? LIGHT[idx(nx, ny, nz)] : 0;
    }

    /** Minecraft's light curve (gamma "moody" to "bright" halfway). */
    static double bright(double level) {
        double f = Math.max(0, level) / 15.0;
        double v = f / (4 - 3 * f);
        double g = 1 - Math.pow(1 - v, 4);
        return 0.06 + 0.94 * (0.5 * v + 0.5 * g);
    }

    static int rgb(double[] c) {
        int r = (int) Math.round(255 * Math.min(1, Math.pow(Math.max(0, c[0]), 1 / 1.1)));
        int g = (int) Math.round(255 * Math.min(1, Math.pow(Math.max(0, c[1]), 1 / 1.1)));
        int b = (int) Math.round(255 * Math.min(1, Math.pow(Math.max(0, c[2]), 1 / 1.1)));
        return (r << 16) | (g << 8) | b;
    }

    // --- views -----------------------------------------------------------------------------------

    static void shot(double x, double y, double z, double yaw, double pitch, String out, int w, int h, double fov) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double[] fwd = {-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr)};
        double[] right = {-Math.cos(yr), 0, -Math.sin(yr)};
        double[] up = cross(right, fwd);
        double tan = Math.tan(Math.toRadians(fov) / 2);
        int ss = 2;
        java.util.stream.IntStream.range(0, h).parallel().forEach(j -> {
            for (int i = 0; i < w; i++) {
                double[] c = {0, 0, 0};
                for (int a = 0; a < ss; a++) for (int b = 0; b < ss; b++) {
                    double sx = ((i + (a + 0.5) / ss) / w * 2 - 1) * tan * w / h, sy = (1 - (j + (b + 0.5) / ss) / h * 2) * tan;
                    double dx = fwd[0] + right[0] * sx + up[0] * sy, dy = fwd[1] + right[1] * sx + up[1] * sy, dz = fwd[2] + right[2] * sx + up[2] * sy;
                    double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    double[] r = trace(x, y, z, dx / n, dy / n, dz / n, 200);
                    for (int k = 0; k < 3; k++) c[k] += r[k] / (ss * ss);
                }
                img.setRGB(i, j, rgb(c));
            }
        });
        ImageIO.write(img, "png", new File(out));
    }

    /** A cutaway from above: orthographic, looking down at 35 degrees from {@code yaw}, nothing over {@code cut}. */
    static void iso(double cut, double yaw, String out, int w, int h) throws IOException {
        cutY = cut;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        double yr = Math.toRadians(yaw), pr = Math.toRadians(Double.parseDouble(System.getProperty("pitch", "35")));
        double[] fwd = {-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr)};
        double[] right = {-Math.cos(yr), 0, -Math.sin(yr)};
        double[] up = cross(right, fwd);
        double cx = X / 2.0, cy = 4, cz = Z / 2.0;
        double span = Math.max(X, Z) * Double.parseDouble(System.getProperty("span", "1.3"));
        int ss = 2;
        java.util.stream.IntStream.range(0, h).parallel().forEach(j -> {
            for (int i = 0; i < w; i++) {
                double[] c = {0, 0, 0};
                for (int a = 0; a < ss; a++) for (int b = 0; b < ss; b++) {
                    double sx = ((i + (a + 0.5) / ss) / w - 0.5) * span, sy = (0.5 - (j + (b + 0.5) / ss) / h) * span * h / w;
                    double back = Math.max(X, Z) * 1.4;
                    double ox = cx + right[0] * sx + up[0] * sy - fwd[0] * back, oy = cy + right[1] * sx + up[1] * sy - fwd[1] * back,
                            oz = cz + right[2] * sx + up[2] * sy - fwd[2] * back;
                    double[] r = trace(ox, oy, oz, fwd[0], fwd[1], fwd[2], back * 3);
                    if (r[0] + r[1] + r[2] == 0) r = new double[] {0.07, 0.07, 0.09};
                    for (int k = 0; k < 3; k++) c[k] += r[k] / (ss * ss);
                }
                img.setRGB(i, j, rgb(c));
            }
        });
        ImageIO.write(img, "png", new File(out));
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    public static void main(String[] a) throws IOException {
        build();
        figures();
        switch (a[0]) {
            case "shot" -> shot(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Double.parseDouble(a[4]),
                    Double.parseDouble(a[5]), a[6], a.length > 7 ? Integer.parseInt(a[7]) : 1280, a.length > 8 ? Integer.parseInt(a[8]) : 720,
                    a.length > 9 ? Double.parseDouble(a[9]) : 70);
            case "iso" -> iso(Double.parseDouble(a[1]), Double.parseDouble(a[2]), a[3], a.length > 4 ? Integer.parseInt(a[4]) : 1600,
                    a.length > 5 ? Integer.parseInt(a[5]) : 1100);
            default -> throw new IllegalArgumentException(a[0]);
        }
    }
}
