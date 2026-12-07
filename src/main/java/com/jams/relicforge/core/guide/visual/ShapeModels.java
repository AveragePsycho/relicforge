package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Terrain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runeworks module shapes as small 3D models turning on the page, three at a time (rf352): the frame blocks a
 * player lays, the keystone with its carved face glowing, and what the shape works in (a basin's water, a sifter's
 * grates, a chiller's ice, the fire under a still). A hollow's lid lifts to show it's empty inside, and a press's
 * ram drops into its gap. Each layout is checked against {@link Shapes#find} by the tests, so the book never shows
 * a shape that wouldn't form.
 */
public final class ShapeModels extends Anim {
    public static final List<ModuleKind> FIRST = List.of(ModuleKind.CRUSH, ModuleKind.WASH, ModuleKind.SIFT),
            SECOND = List.of(ModuleKind.KILN, ModuleKind.CISTERN, ModuleKind.ANCHOR),
            THIRD = List.of(ModuleKind.MILL, ModuleKind.PRESS, ModuleKind.MOULD),
            FOURTH = List.of(ModuleKind.CHILL, ModuleKind.STILL, ModuleKind.CAULDRON),
            FIFTH = List.of(ModuleKind.ETCHER, ModuleKind.RELIQUARY, ModuleKind.CONCORD),
            SIXTH = List.of(ModuleKind.BORE, ModuleKind.REAPER),
            // The Plenum Tap, on its own page once the reader has stood on a Main.
            PLENUM = List.of(ModuleKind.TAP),
            // The Tender, beside the writ language's pages.
            TENDER = List.of(ModuleKind.TENDER),
            // The Ticker, beside it.
            TICKER = List.of(ModuleKind.TICKER),
            // The Conservator (Vault dungeons step 2), on its own page.
            CONSERVATOR = List.of(ModuleKind.CONSERVATOR),
            // The Mana Governor (Create integration), on its own page, shown only with Create installed.
            GOVERNOR = List.of(ModuleKind.GOVERNOR),
            // rf401: the grand works, on pages that wait until half the ordinary modules have been built.
            GRAND_FIRST = List.of(ModuleKind.GATEHOUSE),
            GRAND_SECOND = List.of(ModuleKind.LODESTAR),
            GRAND_THIRD = List.of(ModuleKind.ORRERY),
            GRAND_FOURTH = List.of(ModuleKind.WELLSPRING),
            GRAND_FIFTH = List.of(ModuleKind.REACTOR),
            GRAND_SIXTH = List.of(ModuleKind.SPIRE),
            GRAND_SEVENTH = List.of(ModuleKind.WARD),
            GRAND_EIGHTH = List.of(ModuleKind.QUICKENING),
            GRAND_NINTH = List.of(ModuleKind.GARDEN),
            GRAND_TENTH = List.of(ModuleKind.DEMESNE),
            GRAND_ELEVENTH = List.of(ModuleKind.CHOIR),
            GRAND_TWELFTH = List.of(ModuleKind.BREACH),
            GRAND_THIRTEENTH = List.of(ModuleKind.APOTHEOSIS),
            GRAND_FOURTEENTH = List.of(ModuleKind.WITNESS);

    private static final double TILT = Math.toRadians(32), COS = Math.cos(TILT), SIN = Math.sin(TILT);
    private static final double[] LIGHT = norm(-0.45, 0.8, 0.4);
    private static final int TURN = 360, LIFT = 120;
    private static final int STONE = 0xFF8A867E, STONE_EDGE = 0xFF4E4A46, WATER = 0x9A3F76E4, GRATE = 0xFF6B4A2A, ICE = 0xFFA8D8F0,
            FIRE = 0xFFE8742C, GLOW = 0x40E8742C, COIL = 0xFF5FB8C8, TABLE = 0xFF8A5A30, ALTAR = 0xFF4A3E5A,
            ROCK = 0xFF5E5A56, SOIL = 0xFF6A4628, CROP = 0xFF7FB23A,
            GLASS = 0x50C8E4F0, MAIN = 0xFF3A383C, HATCH = 0xFF60544A;

    private final List<Model> models = new ArrayList<>();

    public ShapeModels(List<ModuleKind> kinds) {
        for (ModuleKind k : kinds) models.add(model(k));
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial);
        int slot = w / models.size();
        for (int i = 0; i < models.size(); i++) {
            Model m = models.get(i);
            int sx = x + i * slot, cx = sx + slot / 2;
            Draw.pill(c, "works.relicforge.module." + m.kind.id, cx, y + 4, m.kind == ModuleKind.ANCHOR ? Draw.tier(2) : Draw.BRASS_LIGHT);
            Draw.centred(c, "guide.relicforge.ui.works.size." + m.kind.id, cx, y + h - 10, Draw.MUTED);
            // Each model turns at its own phase so the three never line up.
            double yaw = (t / TURN + i * 0.21) * Math.PI * 2;
            render(c, m, sx + 2, y + 16, slot - 4, h - 30, yaw, t);
            c.tip(sx, y, slot, h, "guide.relicforge.ui.works.shape." + m.kind.id);
        }
    }

    // --- Models ------------------------------------------------------------------------------------

    /** One voxel: its cell, colour, how tall (1 a full block), and which group it moves with (1 the lid, 2 a ram). */
    private record Voxel(int x, int y, int z, int colour, double height, int group, boolean key, Side face, boolean coil) {
        boolean clear() {
            return (colour >>> 24) < 0xFF;
        }
    }

    private record Model(ModuleKind kind, List<Voxel> voxels, Map<Long, Voxel> at, double cx, double cy, double cz, double radius,
                         double height, Icon icon, int frame, Cell key, int tier) {}

    /** uv corners in {@link #CORNERS} order: top-left, top-right, bottom-right, bottom-left. */
    private static final double[][] UV = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};

    /** A frame face's inscriptions ({@link FrameGlyphs}) laid onto its drawn corners. */
    private static List<double[]> glyph(Model m, Voxel v, Side side, double[] xs, double[] ys) {
        int[] corner = CORNERS[side.ordinal()];
        boolean[] open = new boolean[4]; // top, right, bottom, left: the uv edges between corners k and k + 1
        for (Side e : side.across()) {
            Voxel n = m.at.get(pack(v.x + e.dx, v.y + e.dy, v.z + e.dz));
            boolean continues = n != null && n.colour == m.frame && !hidden(m, n, side);
            if (continues) continue;
            // Which drawn edge lies toward e: the one whose corners both sit on that side of the cube.
            for (int k = 0; k < 4; k++) {
                int a = corner[k], b = corner[(k + 1) % 4];
                if (bit(a, e) && bit(b, e)) open[k] = true;
            }
        }
        List<double[]> uv = FrameGlyphs.face(pack(v.x, v.y, v.z) * 6 + side.ordinal(),
                new FrameGlyphs.Edges(open[0], open[2], open[3], open[1]), m.tier);
        List<double[]> out = new ArrayList<>(uv.size());
        for (double[] l : uv) {
            double[] p = bilinear(xs, ys, l[0], l[1]), q = bilinear(xs, ys, l[2], l[3]);
            out.add(new double[] {p[0], p[1], q[0], q[1]});
        }
        return out;
    }

    /** Corner bits {@code b} (x, y, z) lie on side {@code e} of the unit cube. */
    private static boolean bit(int b, Side e) {
        int x = (b >> 2) & 1, y = (b >> 1) & 1, z = b & 1;
        return e.dx != 0 ? x == (e.dx > 0 ? 1 : 0) : e.dy != 0 ? y == (e.dy > 0 ? 1 : 0) : z == (e.dz > 0 ? 1 : 0);
    }

    private static double[] bilinear(double[] xs, double[] ys, double u, double v) {
        double x = (1 - v) * ((1 - u) * xs[0] + u * xs[1]) + v * ((1 - u) * xs[3] + u * xs[2]);
        double y = (1 - v) * ((1 - u) * ys[0] + u * ys[1]) + v * ((1 - u) * ys[3] + u * ys[2]);
        return new double[] {x, y};
    }

    /**
     * Layers from the bottom up, rows north to south, columns west to east: {@code #} a frame block, {@code K} the
     * keystone (carved on {@code face}), {@code ~} water, {@code g} a trapdoor grate, {@code i} ice, {@code f} a fire,
     * {@code t} an Inscription Table, {@code a} any other block (a Reliquary's centre), {@code s} stone (under a Bore), {@code d} farmland and {@code c} a crop
     * (a Reaper's field), {@code o} glass (an Orrery's dome), {@code .} or a space nothing.
     */
    private record Layout(ModuleKind kind, Side face, int tier, String[][] layers) {}

    static Layout layout(ModuleKind kind) {
        return switch (kind) {
            case CRUSH -> new Layout(kind, Side.SOUTH, 0, new String[][] {{" ### "}, {"#####"}, {"##K##"}, {"#####"}, {" ### "}});
            case WASH -> new Layout(kind, Side.EAST, 0, new String[][] {
                    {".....", ".###.", ".###.", "....."},
                    {".###.", "#~~~K", "#~~~#", ".###."}});
            case SIFT -> new Layout(kind, Side.WEST, 0, new String[][] {{"#..", "...", "..."}, {"Kgg", ".gg", ".gg"}});
            case KILN -> new Layout(kind, Side.EAST, 0, new String[][] {
                    {"...", ".#.", "..."}, {".#.", "#.K", ".#."}, {".#.", "#.#", ".#."}, {".#.", "#.#", ".#."}});
            case CISTERN -> new Layout(kind, Side.SOUTH, 0, new String[][] {
                    {"####", "####", "####", "####"}, {"####", "#..#", "#..#", "#K##"}, {"####", "#..#", "#..#", "####"},
                    {"####", "####", "####", "####"}});
            case ANCHOR -> new Layout(kind, Side.SOUTH, 2, anchorLayers());
            case MILL -> new Layout(kind, Side.UP, 0, new String[][] {
                    {".....", ".....", "..#..", ".....", "....."}, {".###.", "#####", "##K##", "#####", ".###."}});
            case PRESS -> new Layout(kind, Side.UP, 0, new String[][] {{"##", "##"}, {"..", ".."}, {"K#", "##"}});
            case MOULD -> new Layout(kind, Side.UP, 0, new String[][] {{"K"}});
            case CHILL -> new Layout(kind, Side.UP, 0, new String[][] {{"###", "#i#", "##K"}});
            case STILL -> new Layout(kind, Side.EAST, 0, new String[][] {{"f"}, {"K"}, {"#"}, {"#"}, {"#"}});
            case CAULDRON -> new Layout(kind, Side.EAST, 0, new String[][] {
                    {".....", ".###.", ".#f#.", ".###.", "....."}, {".....", ".###.", ".###.", ".###.", "....."},
                    {".###.", "#~~~#", "#~~~K", "#~~~#", ".###."}});
            case ETCHER -> new Layout(kind, Side.EAST, 0, new String[][] {{".#.", "#tK", "..."}});
            case RELIQUARY -> new Layout(kind, Side.WEST, 0, new String[][] {
                    {"..#..", ".....", "#.a.K", ".....", "..#.."}, {"..#..", ".....", "#...#", ".....", "..#.."}});
            case CONCORD -> new Layout(kind, Side.UP, 1, new String[][] {
                    {"..#..", ".....", "#.K.#", ".....", "..#.."}, {".....", ".....", "#...#", ".....", "..#.."},
                    {".....", ".....", "#....", ".....", "..#.."}, {".....", ".....", "#....", ".....", "....."}});
            case BORE -> new Layout(kind, Side.UP, 0, new String[][] {
                    {".....", ".sss.", ".sss.", ".sss.", "....."}, {"#####", "#...#", "#...#", "#...#", "##K##"}});
            case TAP -> new Layout(kind, Side.UP, 0, new String[][] {
                    {"mmmmm", "mmmmm", "mmmmm", "mmmmm", "mmmmm"}, {".....", ".###.", ".#h#.", ".#K#.", "....."}});
            case REAPER -> new Layout(kind, Side.SOUTH, 0, new String[][] {
                    {"#####", "#ddd#", "#ddd#", "#ddd#", "##K##"}, {".....", ".ccc.", ".ccc.", ".ccc.", "....."}});
            case TENDER -> new Layout(kind, Side.EAST, 1, new String[][] {{"K"}, {"#"}, {"#"}});
            case TICKER -> new Layout(kind, Side.SOUTH, 0, new String[][] {{"###"}, {"#K#"}});
            case GOVERNOR -> new Layout(kind, Side.SOUTH, 0, new String[][] {{"...", "###"}, {".#.", "#K#"}, {"...", "###"}});
            case CONSERVATOR -> new Layout(kind, Side.SOUTH, 1, new String[][] {{"###", "###", "#K#"}, {"#.#", "...", "#.#"}});
            case GATEHOUSE -> new Layout(kind, Side.SOUTH, 1, new String[][] {
                    {"#####"}, {"#...#"}, {"#...#"}, {"#...#"}, {"#...#"}, {"##K##"}});
            case LODESTAR -> new Layout(kind, Side.SOUTH, 2, lodestarLayers());
            case ORRERY -> new Layout(kind, Side.UP, 1, orreryLayers());
            case WELLSPRING -> new Layout(kind, Side.SOUTH, 2, wellLayers());
            case REACTOR -> new Layout(kind, Side.SOUTH, 2, reactorLayers());
            case SPIRE -> new Layout(kind, Side.SOUTH, 1, spireLayers());
            case WARD -> new Layout(kind, Side.SOUTH, 1, wardLayers());
            case QUICKENING -> new Layout(kind, Side.SOUTH, 1, clockLayers());
            case GARDEN -> new Layout(kind, Side.SOUTH, 2, gardenLayers());
            case DEMESNE -> new Layout(kind, Side.SOUTH, 2, new String[][] {
                    {"#####"}, {"#...#"}, {"#...#"}, {"#...#"}, {"#...#"}, {"##K##"}});
            case CHOIR -> new Layout(kind, Side.UP, 1, choirLayers());
            case BREACH -> new Layout(kind, Side.UP, 2, new String[][] {
                    {"sssss", "s...s", "s...s", "s...s", "sssss"}, {"sssss", "s...s", "s...s", "s...s", "sssss"},
                    {"#####", "#...#", "#...#", "#...#", "##K##"}});
            case APOTHEOSIS -> new Layout(kind, Side.SOUTH, 2, crucibleLayers());
            case WITNESS -> new Layout(kind, Side.SOUTH, 2, witnessLayers());
        };
    }

    /** A Witness Spire: a solid 3 by 3 frame column 40 rows tall, keystone in the middle of its lowest row's south side. */
    private static String[][] witnessLayers() {
        int h = com.jams.relicforge.core.rank.EmpyreanArray.WITNESS_MIN;
        String[][] layers = new String[h][];
        for (int y = 0; y < h; y++) layers[y] = y == 0 ? new String[] {"###", "###", "#K#"} : new String[] {"###", "###", "###"};
        return layers;
    }

    /** An Apotheosis Engine's crucible: a 9 by 9 frame floor and walls 20 rows tall round a 7 by 7 inside, keystone low on the south wall. */
    private static String[][] crucibleLayers() {
        int w = Shapes.MIN_CRUCIBLE + 2, h = Shapes.MIN_CRUCIBLE_H;
        String[][] layers = new String[h + 1][];
        for (int y = 0; y <= h; y++) {
            layers[y] = new String[w];
            for (int z = 0; z < w; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < w; x++) {
                    boolean wall = y == 0 || z == 0 || z == w - 1 || x == 0 || x == w - 1;
                    row.append(y == 1 && z == w - 1 && x == w / 2 ? 'K' : wall ? '#' : '.');
                }
                layers[y][z] = row.toString();
            }
        }
        return layers;
    }

    /** A Lodestar Gate (rf403): a 7 by 8 frame (a 5 by 6 opening) and above its keystone the Lodestar's three rings. */
    private static String[][] lodestarLayers() {
        int size = 11, mid = 5, keyY = 7;
        Cell key = new Cell(mid, keyY, mid);
        java.util.Set<Cell> rings = Shapes.lodestarRings(key, Side.SOUTH);
        Cell core = Shapes.lodestarCore(key);
        int top = core.y() + Shapes.LODE_RINGS[1];
        String[][] layers = new String[top + 1][];
        for (int y = 0; y <= top; y++) {
            layers[y] = new String[size];
            for (int z = 0; z < size; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < size; x++) {
                    Cell c = new Cell(x, y, z);
                    boolean frame = z == mid && x >= mid - 3 && x <= mid + 3 && y <= keyY
                            && (y == 0 || y == keyY || x == mid - 3 || x == mid + 3);
                    row.append(c.equals(key) ? 'K' : frame || rings.contains(c) || c.equals(core) ? '#' : '.');
                }
                layers[y][z] = row.toString();
            }
        }
        return layers;
    }

    /** A Scrying Orrery (rf404): a plinth, a floor ring 9 across round it, and a glass dome over the lot. */
    private static String[][] orreryLayers() {
        int r = Shapes.MIN_ORRERY_R, size = 2 * r + 1;
        Cell key = new Cell(r, 0, r);
        java.util.Set<Cell> dome = Shapes.orreryDome(key, r);
        java.util.Set<Cell> ring = new java.util.HashSet<>();
        for (int[] uv : Shapes.ring(r)) ring.add(new Cell(r + uv[0], 0, r + uv[1]));
        String[][] layers = new String[r + 1][];
        for (int y = 0; y <= r; y++) {
            layers[y] = new String[size];
            for (int z = 0; z < size; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < size; x++) {
                    Cell c = new Cell(x, y, z);
                    row.append(c.equals(key) ? 'K' : ring.contains(c) ? '#' : dome.contains(c) ? 'o' : '.');
                }
                layers[y][z] = row.toString();
            }
        }
        return layers;
    }

    /** A Ley Wellspring's Tap (rf405): a shaft 3 across inside and 16 deep, its keystone at the top of a wall. */
    private static String[][] wellLayers() {
        int depth = Shapes.MIN_WELL_DEPTH;
        String[][] layers = new String[depth + 1][];
        for (int y = 0; y <= depth; y++) {
            layers[y] = new String[5];
            for (int z = 0; z < 5; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < 5; x++) {
                    boolean wall = y == 0 || z == 0 || z == 4 || x == 0 || x == 4;
                    row.append(y == depth && z == 0 && x == 2 ? 'K' : wall ? '#' : '.');
                }
                layers[y][z] = row.toString();
            }
        }
        return layers;
    }

    /** A Stormspire (rf407): a column of frame 24 tall, its keystone at the foot. */
    private static String[][] spireLayers() {
        String[][] layers = new String[Shapes.MIN_SPIRE][];
        for (int y = 0; y < Shapes.MIN_SPIRE; y++) layers[y] = new String[] {y == 0 ? "K" : "#"};
        return layers;
    }

    /** An Aegis Ward's spire (rf408): a column of frame 9 tall, its keystone at the foot. */
    private static String[][] wardLayers() {
        String[][] layers = new String[Shapes.MIN_WARD][];
        for (int y = 0; y < Shapes.MIN_WARD; y++) layers[y] = new String[] {y == 0 ? "K" : "#"};
        return layers;
    }

    /** A Quickening Engine (rf409): a 3 by 3 tower round a shaft 12 tall, its keystone at the shaft's foot. */
    private static String[][] clockLayers() {
        int h = Shapes.MIN_CLOCK;
        String[][] layers = new String[h + 2][];
        for (int y = 0; y < h + 2; y++) {
            boolean solid = y == 0 || y == h + 1;
            layers[y] = new String[] {y == 1 ? "#K#" : "###", solid ? "###" : "#.#", "###"};
        }
        return layers;
    }

    /** A Reliquary Choir (rf413): a 5 by 11 frame floor, its keystone at the south end, four stalls 3 tall along its sides. */
    private static String[][] choirLayers() {
        String[][] layers = new String[4][];
        for (int y = 0; y < 4; y++) {
            String[] rows = new String[11];
            for (int z = 0; z < 11; z++) {
                if (y == 0) rows[z] = z == 10 ? "##K##" : "#####";
                else rows[z] = z == 3 || z == 7 ? "#...#" : ".....";
            }
            layers[y] = rows;
        }
        return layers;
    }

    /** A Lode Garden (rf410): a 5 by 5 by 5 vault round 3 by 3 by 3 of stone, the keystone mid-wall on its south side. */
    private static String[][] gardenLayers() {
        String[][] layers = new String[5][];
        for (int y = 0; y < 5; y++) {
            boolean shell = y == 0 || y == 4;
            String[] rows = new String[5];
            for (int z = 0; z < 5; z++) {
                boolean wall = shell || z == 0 || z == 4;
                rows[z] = wall ? (y == 2 && z == 4 ? "##K##" : "#####") : "#sss#";
            }
            layers[y] = rows;
        }
        return layers;
    }

    /** A Kernel Reactor (rf406): a 5 by 5 by 5 shell, a pedestal in its floor, the keystone mid-face. */
    private static String[][] reactorLayers() {
        String[][] layers = new String[5][];
        for (int y = 0; y < 5; y++) {
            boolean shell = y == 0 || y == 4;
            layers[y] = new String[5];
            for (int z = 0; z < 5; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < 5; x++) {
                    boolean wall = shell || z == 0 || z == 4 || x == 0 || x == 4;
                    boolean pedestal = y == 1 && x == 2 && z == 2;
                    row.append(y == 2 && z == 4 && x == 2 ? 'K' : wall || pedestal ? '#' : '.');
                }
                layers[y][z] = row.toString();
            }
        }
        return layers;
    }

    private static String[][] anchorLayers() {
        String[][] layers = new String[5][];
        for (int y = 0; y < 5; y++) {
            boolean shell = y == 0 || y == 4;
            layers[y] = new String[5];
            for (int z = 0; z < 5; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < 5; x++) {
                    boolean wall = shell || z == 0 || z == 4 || x == 0 || x == 4;
                    row.append(!wall ? '.' : y == 2 && z == 4 && x == 2 ? 'K' : '#');
                }
                layers[y][z] = row.toString();
            }
        }
        return layers;
    }

    /** The layout as the works core sees it, for checking it forms. */
    static Terrain terrain(Layout l) {
        Map<Cell, Character> cells = cells(l);
        return new Terrain() {
            @Override
            public Kind kind(Cell c) {
                Character ch = cells.get(c);
                if (ch == null) return Kind.AIR;
                return switch (ch) {
                    case '#', 'K' -> Kind.FRAME;
                    case '~' -> Kind.WATER;
                    case 'g', 'h' -> Kind.GRATE;
                    case 'i', 'f', 't', 'a', 's', 'd', 'o', 'm' -> Kind.SOLID;
                    default -> Kind.AIR;
                };
            }

            @Override
            public int tier(Cell c) {
                return kind(c) == Kind.FRAME ? l.tier : -1;
            }

            @Override
            public boolean table(Cell c) {
                Character ch = cells.get(c);
                return ch != null && ch == 't';
            }

            @Override
            public boolean hatch(Cell c) {
                Character ch = cells.get(c);
                return ch != null && ch == 'h';
            }

            @Override
            public boolean heat(Cell c) {
                Character ch = cells.get(c);
                return ch != null && ch == 'f';
            }

            @Override
            public int chill(Cell c) {
                Character ch = cells.get(c);
                return ch != null && ch == 'i' ? 2 : 0;
            }
        };
    }

    private static Map<Cell, Character> cells(Layout l) {
        Map<Cell, Character> out = new HashMap<>();
        for (int y = 0; y < l.layers.length; y++) {
            String[] rows = l.layers[y];
            for (int z = 0; z < rows.length; z++) {
                for (int x = 0; x < rows[z].length(); x++) {
                    char ch = rows[z].charAt(x);
                    if (ch != ' ' && ch != '.') out.put(new Cell(x, y, z), ch);
                }
            }
        }
        return out;
    }

    /**
     * rf800: a machine's example frame for the Ponder scenes (core.guide.demo.FrameDemo): each cell's mark ('#' frame, 'K'
     * the keystone, '~' water, 'g' grate, 'i' ice, 'f' fire, 't' the bench, 'a' a solid block, 's' rock, 'd' soil, 'c' a
     * crop), layer 0 lowest, with the face the keystone is carved on and the frame's grade.
     */
    public record Plan(Map<Cell, Character> cells, Cell key, Side face, int tier) {}

    public static Plan plan(ModuleKind kind) {
        Layout l = layout(kind);
        return new Plan(cells(l), keystone(l), l.face, l.tier);
    }

    /** A layout's keystone. */
    static Cell keystone(Layout l) {
        for (int y = 0; y < l.layers.length; y++) {
            for (int z = 0; z < l.layers[y].length; z++) {
                int x = l.layers[y][z].indexOf('K');
                if (x >= 0) return new Cell(x, y, z);
            }
        }
        throw new IllegalStateException("no keystone in " + l.kind);
    }

    /** One block of a ghost outline (rf391): where it goes from the keystone, and what goes there (a layout mark: '#' a frame block). */
    public record Ghost(int dx, int dy, int dz, char what) {}

    /** A {@link Ghost}'s mark for the frame tablet a column's writ needs, and the tablet's size (a narrow crown's wall). */
    public static final char TABLET = 'w';
    public static final int TABLET_WIDE = 5, TABLET_TALL = 9;

    /**
     * The ghost an awl shows round an unformed keystone (rf391, designed in the Runeworks plan's section 3): the book's
     * smallest shape for {@code kind}, turned to face the way the keystone is carved, as offsets from it (the keystone
     * itself left out). Empty when the book carves that keystone another way (on top, say, where this one's on a side).
     */
    public static List<Ghost> ghost(ModuleKind kind, Side carved) {
        Layout l = layout(kind);
        int turns = turns(l.face, carved);
        if (turns < 0) return List.of();
        Cell key = keystone(l);
        List<Ghost> out = new ArrayList<>();
        cells(l).forEach((c, ch) -> {
            if (ch == 'K') return;
            int dx = c.x() - key.x(), dz = c.z() - key.z();
            for (int i = 0; i < turns; i++) {
                int t = dx;
                dx = -dz;
                dz = t;
            }
            out.add(new Ghost(dx, c.y() - key.y(), dz, ch));
        });
        if (kind == ModuleKind.SPIRE || kind == ModuleKind.WARD) {
            // A 1-wide column has no wall a writ fits on (audit finding 19): the ghost adds the frame tablet beside its
            // foot, five across and nine up in the keystone's own plane, that a narrow crown or folio is cut on.
            for (int dy = 0; dy < TABLET_TALL; dy++) {
                for (int across = -TABLET_WIDE / 2; across <= TABLET_WIDE / 2; across++) {
                    if (across == 0) continue;
                    int dx = across, dz = 0;
                    for (int i = 0; i < turns; i++) {
                        int t = dx;
                        dx = -dz;
                        dz = t;
                    }
                    out.add(new Ghost(dx, dy, dz, TABLET));
                }
            }
        }
        out.sort(java.util.Comparator.comparingInt(Ghost::dy).thenComparingInt(Ghost::dz).thenComparingInt(Ghost::dx));
        return out;
    }

    /** Quarter turns (north to east) that bring side {@code from} round to {@code to}, or -1 when no turn about the upright does. */
    static int turns(Side from, Side to) {
        if (from.vertical() || to.vertical()) return from == to ? 0 : -1;
        Side s = from;
        for (int i = 0; i < 4; i++) {
            if (s == to) return i;
            s = switch (s) {
                case NORTH -> Side.EAST;
                case EAST -> Side.SOUTH;
                case SOUTH -> Side.WEST;
                default -> Side.NORTH;
            };
        }
        return -1;
    }

    /** Why a turned ghost wouldn't form if built, empty when every one does (the tests hold the ghosts to the works core too). */
    public static List<String> ghostProblems() {
        List<String> out = new ArrayList<>();
        for (ModuleKind k : ModuleKind.values()) {
            Layout l = layout(k);
            Map<Cell, Character> base = cells(l);
            Terrain plain = terrain(l);
            for (Side side : Side.values()) {
                List<Ghost> g = ghost(k, side);
                if (g.isEmpty()) continue;
                Map<Cell, Character> cells = new HashMap<>();
                cells.put(new Cell(0, 0, 0), 'K');
                for (Ghost one : g) cells.put(new Cell(one.dx(), one.dy(), one.dz()), one.what());
                Terrain t = new Terrain() {
                    @Override
                    public Kind kind(Cell c) {
                        return plain.kind(back(c));
                    }

                    @Override
                    public int tier(Cell c) {
                        return plain.tier(back(c));
                    }

                    @Override
                    public boolean table(Cell c) {
                        return plain.table(back(c));
                    }

                    @Override
                    public boolean hatch(Cell c) {
                        return plain.hatch(back(c));
                    }

                    @Override
                    public boolean heat(Cell c) {
                        return plain.heat(back(c));
                    }

                    @Override
                    public int chill(Cell c) {
                        return plain.chill(back(c));
                    }

                    /** Where a cell of the turned ghost was in the book's layout (or somewhere empty). */
                    private Cell back(Cell c) {
                        Character ch = cells.get(c);
                        if (ch == null) return new Cell(-1000, -1000, -1000);
                        // Undo the turn: three more quarter turns bring it back.
                        int dx = c.x(), dz = c.z();
                        for (int i = 0; i < (4 - turns(l.face, side)) % 4; i++) {
                            int tmp = dx;
                            dx = -dz;
                            dz = tmp;
                        }
                        Cell key = keystone(l);
                        Cell was = new Cell(key.x() + dx, key.y() + c.y(), key.z() + dz);
                        return base.containsKey(was) ? was : new Cell(-1000, -1000, -1000);
                    }
                };
                Shapes.Shape s = Shapes.find(k, t, new Cell(0, 0, 0), side);
                if (!s.ok()) out.add(k.id + " on " + side.id() + ": " + s.problem());
            }
        }
        return out;
    }

    /** Why each shown shape wouldn't form, empty when they all do: the tests hold the book to the works core. */
    public static List<String> problems() {
        List<String> out = new ArrayList<>();
        for (ModuleKind k : ModuleKind.values()) {
            Layout l = layout(k);
            Shapes.Shape s = Shapes.find(k, terrain(l), keystone(l), l.face);
            if (!s.ok()) out.add(k.id + ": " + s.problem());
            else if (k == ModuleKind.STILL && !Shapes.heated(s, terrain(l))) out.add(k.id + ": not heated");
            else if (k == ModuleKind.CAULDRON && !Shapes.heated(s, terrain(l))) out.add(k.id + ": not heated");
        }
        return out;
    }

    private static Model model(ModuleKind kind) {
        Layout l = layout(kind);
        Cell key = keystone(l);
        int top = l.layers.length - 1;
        boolean lidded = kind == ModuleKind.CISTERN || kind == ModuleKind.ANCHOR;
        int frame = l.tier == 2 ? Draw.lerp(STONE, Draw.tier(2), 0.35) : STONE;
        List<Voxel> voxels = new ArrayList<>();
        Map<Long, Voxel> at = new HashMap<>();
        double minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9;
        for (Map.Entry<Cell, Character> e : cells(l).entrySet()) {
            Cell c = e.getKey();
            char ch = e.getValue();
            int group = lidded && c.y() == top ? 1 : kind == ModuleKind.PRESS && c.y() == top ? 2 : 0;
            Voxel v = switch (ch) {
                case '~' -> new Voxel(c.x(), c.y(), c.z(), WATER, 0.88, 0, false, null, false);
                case 'g' -> new Voxel(c.x(), c.y(), c.z(), GRATE, 0.2, 0, false, null, false);
                case 'i' -> new Voxel(c.x(), c.y(), c.z(), ICE, 1, 0, false, null, false);
                case 'f' -> new Voxel(c.x(), c.y(), c.z(), FIRE, 0.45, 0, false, null, false);
                case 't' -> new Voxel(c.x(), c.y(), c.z(), TABLE, 0.85, 0, false, null, false);
                case 'a' -> new Voxel(c.x(), c.y(), c.z(), ALTAR, 1, 0, false, null, false);
                case 's' -> new Voxel(c.x(), c.y(), c.z(), ROCK, 1, 0, false, null, false);
                case 'm' -> new Voxel(c.x(), c.y(), c.z(), MAIN, 1, 0, false, null, false);
                case 'h' -> new Voxel(c.x(), c.y(), c.z(), HATCH, 0.9, 0, false, null, false);
                case 'd' -> new Voxel(c.x(), c.y(), c.z(), SOIL, 0.94, 0, false, null, false);
                case 'c' -> new Voxel(c.x(), c.y(), c.z(), CROP, 0.6, 0, false, null, false);
                case 'o' -> new Voxel(c.x(), c.y(), c.z(), GLASS, 1, 0, false, null, false);
                default -> new Voxel(c.x(), c.y(), c.z(), frame, 1, group, c.equals(key),
                        ch == 'K' ? l.face : null, kind == ModuleKind.STILL && c.y() > 0);
            };
            voxels.add(v);
            at.put(pack(c.x(), c.y(), c.z()), v);
            minX = Math.min(minX, c.x());
            maxX = Math.max(maxX, c.x() + 1);
            minZ = Math.min(minZ, c.z());
            maxZ = Math.max(maxZ, c.z() + 1);
        }
        boolean floats = kind == ModuleKind.MOULD || kind == ModuleKind.ETCHER || kind == ModuleKind.RELIQUARY || kind == ModuleKind.CONCORD;
        double height = l.layers.length + (lidded ? 2 : 0) + (floats ? 1 : 0);
        double radius = Math.hypot(maxX - minX, maxZ - minZ) / 2;
        return new Model(kind, voxels, at, (minX + maxX) / 2, height / 2, (minZ + maxZ) / 2, radius, height,
                kind == ModuleKind.MOULD ? Icon.of("minecraft:iron_ingot") : kind == ModuleKind.ETCHER ? Icon.artifact("blade", "iron", "rare")
                        : kind == ModuleKind.RELIQUARY ? Icon.shard("rare", 10) : kind == ModuleKind.CONCORD ? Icon.of("relicforge:emblem_blank") : null, frame, key, l.tier);
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
    }

    // --- Drawing -----------------------------------------------------------------------------------

    private record Face(double depth, double[] xs, double[] ys, int colour, int edge, int mark, boolean band, List<double[]> glyph, int glow) {}

    private static final int[][] CORNERS = {
            // Per side (DOWN, UP, NORTH, SOUTH, WEST, EAST): four corners of the unit cube, as x, y, z bits.
            {0b000, 0b100, 0b101, 0b001}, {0b010, 0b011, 0b111, 0b110}, {0b000, 0b010, 0b110, 0b100},
            {0b001, 0b101, 0b111, 0b011}, {0b000, 0b001, 0b011, 0b010}, {0b100, 0b110, 0b111, 0b101}};

    private static void render(Canvas c, Model m, int x, int y, int w, int h, double yaw, float t) {
        double s = Math.min(13, Math.min((w - 2) / (2 * m.radius), (h - 2) / (m.height * COS + 2 * m.radius * SIN)));
        double ox = x + w / 2.0, oy = y + h / 2.0;
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        // The lid floats up and settles back; the ram drops into its gap and rises.
        float lp = (t % LIFT) / LIFT;
        double lift = lp < 0.25 ? 0 : lp < 0.45 ? (lp - 0.25) / 0.2 : lp < 0.8 ? 1 : lp < 0.95 ? 1 - (lp - 0.8) / 0.15 : 0;
        lift = lift * lift * (3 - 2 * lift);
        double ram = lp < 0.6 ? 0 : lp < 0.7 ? -(lp - 0.6) / 0.1 : lp < 0.75 ? -1 : lp < 0.95 ? -1 + (lp - 0.75) / 0.2 : 0;
        float pulse = (float) (0.55 + 0.45 * Math.sin(t * 0.15));
        List<Face> faces = new ArrayList<>();
        for (Voxel v : m.voxels) {
            double dy = v.group == 1 ? lift * 2 : v.group == 2 ? ram * 0.85 : 0;
            for (Side side : Side.values()) {
                if (hidden(m, v, side)) continue;
                double nx = side.dx * cos - side.dz * sin, nz = side.dx * sin + side.dz * cos;
                if (side.dy * SIN + nz * COS <= 1e-6) continue;
                double[] xs = new double[4], ys = new double[4];
                double depth = 0;
                for (int k = 0; k < 4; k++) {
                    int b = CORNERS[side.ordinal()][k];
                    double px = v.x + ((b >> 2) & 1) - m.cx, py = v.y + ((b >> 1) & 1) * v.height + dy - m.cy, pz = v.z + (b & 1) - m.cz;
                    double rx = px * cos - pz * sin, rz = px * sin + pz * cos;
                    xs[k] = ox + rx * s;
                    ys[k] = oy - (py * COS - rz * SIN) * s;
                    depth += py * SIN + rz * COS;
                }
                double lit = 0.55 + 0.45 * Math.max(0, nx * LIGHT[0] + side.dy * LIGHT[1] + nz * LIGHT[2]);
                int col = shade(v.colour, lit);
                int mark = 0;
                boolean band = false;
                if (v.key && side == v.face) mark = Draw.lerp(Draw.EMBER, Draw.BRASS_LIGHT, pulse);
                else if (v.coil && side.dy == 0) {
                    mark = shade(COIL, lit);
                    band = true;
                }
                // rf355: a formed frame wears its inscriptions, as in the world.
                List<double[]> glyph = List.of();
                int glow = 0;
                if (mark == 0 && v.colour == m.frame && s >= 9) {
                    glyph = glyph(m, v, side, xs, ys);
                    float b = (float) (0.6 + 0.4 * Math.pow(Math.max(0, Math.cos((t / 20.0 - Math.hypot(v.x - m.key.x(), v.z - m.key.z()) / 5) * Math.PI * 2)), 6));
                    glow = shade(0xFF000000 | FrameGlyphs.colour(m.kind), b);
                }
                faces.add(new Face(depth / 4, xs, ys, col, v.clear() ? col : shade(STONE_EDGE, lit), mark, band, glyph, glow));
            }
        }
        faces.sort((a, b) -> Double.compare(a.depth, b.depth));
        for (Face f : faces) {
            polygon(c, f.xs, f.ys, f.edge);
            double inset = Math.max(0.6, 1 - 2.2 / s);
            if (f.edge != f.colour) polygon(c, shrink(f.xs, inset), shrink(f.ys, inset), f.colour);
            if (f.band) {
                // A conduit's groove round the column: a band across the middle of the side face.
                polygon(c, band(f.xs, f.ys, true), band(f.xs, f.ys, false), f.mark);
            } else if (f.mark != 0) {
                polygon(c, shrink(f.xs, 0.5), shrink(f.ys, 0.5), f.mark);
            }
            for (double[] g : f.glyph) Draw.line(c, g[0], g[1], g[2], g[3], f.glow, 1);
        }
        if (m.kind == ModuleKind.KILN) {
            // Heat shimmering up the flue's mouth.
            for (int k = 0; k < 3; k++) {
                float ph = ((t + k * 9) % 27) / 27f;
                Draw.disc(c, ox + Math.sin(t * 0.1 + k) * 2, oy - m.height / 2 * COS * s - ph * 8, 2, Draw.alpha(GLOW, 1 - ph));
            }
        }
        if (m.icon != null) {
            double bob = Math.sin(t * 0.12) * 1.5;
            c.icon(m.icon, (int) Math.round(ox - 6), (int) Math.round(oy - (m.height / 2 + 0.2) * COS * s - 6 + bob), 0.75f);
        }
    }

    /** A face is hidden when the block beside it covers it whole (water hides only against water and solid blocks). */
    private static boolean hidden(Model m, Voxel v, Side side) {
        Voxel n = m.at.get(pack(v.x + side.dx, v.y + side.dy, v.z + side.dz));
        if (n == null || n.group != v.group) return false;
        if (side == Side.UP && v.height < 1) return false;
        if (side == Side.DOWN && n.height < 1) return false;
        if (side.dy == 0 && n.height < v.height) return false;
        if (n.clear()) return v.clear();
        return true;
    }

    private static int shade(int argb, double k) {
        int a = argb >>> 24, r = (int) (((argb >> 16) & 0xFF) * k), g = (int) (((argb >> 8) & 0xFF) * k), b = (int) ((argb & 0xFF) * k);
        return (a << 24) | (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    /**
     * The middle band of a side face, x or y coordinates. A block's upright edge is taller on the page than any tilt
     * of its bottom edge, so the two lowest corners are the bottom ones, and each top corner sits straight over one.
     */
    private static double[] band(double[] xs, double[] ys, boolean wantX) {
        double[] p = wantX ? xs : ys;
        int b0 = -1, b1 = -1;
        for (int i = 0; i < 4; i++) {
            if (b0 < 0 || ys[i] > ys[b0]) {
                b1 = b0;
                b0 = i;
            } else if (b1 < 0 || ys[i] > ys[b1]) b1 = i;
        }
        int t0 = -1, t1 = -1;
        for (int i = 0; i < 4; i++) {
            if (i == b0 || i == b1) continue;
            if (t0 < 0) t0 = i;
            else t1 = i;
        }
        if (Math.abs(xs[t0] - xs[b0]) > Math.abs(xs[t1] - xs[b0])) {
            int k = t0;
            t0 = t1;
            t1 = k;
        }
        return new double[] {lerp(p[b0], p[t0], 0.38), lerp(p[b1], p[t1], 0.38), lerp(p[b1], p[t1], 0.62), lerp(p[b0], p[t0], 0.62)};
    }

    private static double lerp(double a, double b, double k) {
        return a + (b - a) * k;
    }

    private static double[] shrink(double[] p, double k) {
        double mid = (p[0] + p[1] + p[2] + p[3]) / 4;
        double[] out = new double[4];
        for (int i = 0; i < 4; i++) out[i] = mid + (p[i] - mid) * k;
        return out;
    }

    /** A filled convex polygon, a row of pixels at a time. */
    static void polygon(Canvas c, double[] xs, double[] ys, int colour) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double v : ys) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        int n = xs.length;
        for (int row = (int) Math.floor(lo); row < Math.ceil(hi); row++) {
            double sy = row + 0.5, left = Double.MAX_VALUE, right = -Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                double y0 = ys[i], y1 = ys[j];
                if ((sy < y0) == (sy < y1)) continue;
                double px = xs[i] + (sy - y0) / (y1 - y0) * (xs[j] - xs[i]);
                left = Math.min(left, px);
                right = Math.max(right, px);
            }
            int l = (int) Math.round(left), r = (int) Math.round(right);
            if (r > l) c.fill(l, row, r, row + 1, colour);
        }
    }

    private static double[] norm(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[] {x / l, y / l, z / l};
    }
}
