package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.StationBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Expandable stations (rf758/rf759; Jams 2026-11-07: a 3D block view like the Runeworks pages, viewed granularly): any
 * station, built three example ways (on a Crude, Tempered or Resonant footing, with as many parts as that footing
 * carries), turning as a small 3D model. Arrows pick the station and the build; the list beside it names the body and
 * each part, and hovering (or clicking) a line lights those blocks in the model and says what they change. Every
 * example is checked against {@link StationBody#assemble} by the tests, so each part shown is one that counts.
 */
public final class StationViewer extends Anim {
    /** Every station that builds out, in the order the workshop chapter meets them. */
    public static final List<String> STATIONS = List.of("relic_forge", "forge_anvil", "quench_trough", "soul_font", "resonance_altar", "grindstone_mill",
            "armourers_stand", "balance_beam", "lathe", "stitching_frame", "fitters_bench", "jewellers_bench", "wire_bench", "inlay_bench");
    public static final String[] GRADES = {"crude", "tempered", "resonant"};

    /** The block each part is, as an item (core.guide can't reach the registries). */
    public static final Map<String, String> PART_ITEMS = Map.ofEntries(
            Map.entry("horn", "anvil_horn"), Map.entry("hardy", "hardy_tool"), Map.entry("brazier", "forge_brazier"),
            Map.entry("hammer_rack", "hammer_rack"), Map.entry("slack_tub", "slack_tub"), Map.entry("oil_cask", "oil_cask"),
            Map.entry("ice_chest", "ice_chest"), Map.entry("hoist", "quench_hoist"), Map.entry("wheel", "grinding_wheel"),
            Map.entry("treadle", "treadle"), Map.entry("drip_cooler", "drip_cooler"),
            Map.entry("water_wheel", "water_wheel"), Map.entry("stake_flat", "flat_stake"), Map.entry("stake_dome", "dome_stake"),
            Map.entry("stake_edge", "edge_stake"), Map.entry("rivet_set", "rivet_set"),
            Map.entry("counterweight", "counterweight"), Map.entry("lantern", "beam_lantern"),
            Map.entry("tool_rest", "tool_rest"), Map.entry("flywheel", "flywheel"), Map.entry("spool_rack", "spool_rack"),
            Map.entry("loom", "frame_loom"), Map.entry("vise", "bench_vise"), Map.entry("bellows", "kiln_bellows"),
            Map.entry("chimney", "forge_chimney"), Map.entry("forge_shelf", "forge_shelf"), Map.entry("spy_glass", "minecraft:glass"),
            Map.entry("candles", "font_candles"), Map.entry("soul_lantern", "font_lantern"), Map.entry("loupe", "loupe_stand"),
            Map.entry("cleaving_block", "cleaving_block"), Map.entry("iron_lap", "iron_lap"), Map.entry("felt_buff", "felt_buff"),
            Map.entry("angle_plate", "angle_plate"), Map.entry("draw_plate", "draw_plate"),
            Map.entry("annealing_furnace", "annealing_furnace"), Map.entry("tallow_pot", "tallow_pot"),
            Map.entry("ratchet", "wire_ratchet"), Map.entry("bookshelf", "rune_shelf"), Map.entry("rune_book", "rune_book_stand"),
            Map.entry("copper_tray", "copper_tray"), Map.entry("amethyst", "amethyst_focus"),
            Map.entry("brace", "station_brace"),
            // Assemblies step 3: the Assembly Bench's.
            Map.entry("strain_gauge", "strain_gauge"), Map.entry("parts_rack", "parts_rack"), Map.entry("test_butt", "test_butt"),
            Map.entry("rune_lamp", "rune_lamp"),
            // rf773: the foundry's blocks (FoundryBuild).
            Map.entry("kiln_drain", "kiln_drain"), Map.entry("faucet", "faucet"), Map.entry("pour_channel", "pour_channel"),
            Map.entry("output_spout", "output_spout"), Map.entry("casting_table", "casting_table"), Map.entry("casting_basin", "casting_basin"),
            Map.entry("kiln_tank", "kiln_tank"), Map.entry("kiln_duct", "kiln_duct"));

    /** How each part looks in the model: its colour and how tall it stands (1 a full block). */
    private static final Map<String, double[]> PART_LOOK = Map.ofEntries(
            look("horn", 0xFF9A8470, 0.7), look("hardy", 0xFF9A9CA4, 0.25), look("brazier", 0xFFE8742C, 0.45), look("hammer_rack", 0xFF6A4A2E, 0.9),
            look("slack_tub", 0xFF4A86E8, 0.8), look("oil_cask", 0xFF7A5230, 1), look("ice_chest", 0xFFA8D8F0, 1), look("hoist", 0xFF5A5E66, 1),
            look("wheel", 0xFF8A8A92, 0.9), look("treadle", 0xFFB08A58, 0.12), look("drip_cooler", 0xFF4A86E8, 0.8), look("water_wheel", 0x9A3F76E4, 0.85),
            look("stake_flat", 0xFF4A4C52, 0.8), look("stake_dome", 0xFF5A5C62, 0.8), look("stake_edge", 0xFF6A6C72, 0.8), look("rivet_set", 0xFF5A3E2A, 1),
            look("counterweight", 0xFFB8BCC4, 0.12), look("lantern", 0xFFF2C94A, 0.55), look("tool_rest", 0xFF7A5230, 1), look("flywheel", 0xFF8A867E, 0.6),
            look("spool_rack", 0xFFE8E4DC, 1), look("loom", 0xFF9A7A50, 1), look("vise", 0xFF4A4C52, 0.8), look("bellows", 0xFF6A4A2E, 1),
            look("chimney", 0xFF6A5A50, 1), look("forge_shelf", 0xFF7A5A3A, 0.6), look("spy_glass", 0x70C8E4F0, 1), look("candles", 0xFFE8D8B0, 0.4),
            look("soul_lantern", 0xFF6AD8E0, 0.55), look("loupe", 0xC03A2A4A, 1), look("cleaving_block", 0xFF8A867E, 0.6), look("iron_lap", 0xFFD8DCE4, 1),
            look("felt_buff", 0xFFE8E4DC, 1), look("angle_plate", 0xFFC8B090, 0.4), look("draw_plate", 0xFFD9824A, 1), look("annealing_furnace", 0xFF5A5A62, 1),
            look("tallow_pot", 0xFF4A4C52, 0.8), look("ratchet", 0xFF8A6A40, 0.5), look("bookshelf", 0xFF8A5A30, 1), look("rune_book", 0xFFB08A58, 0.8),
            look("copper_tray", 0xFFD9824A, 1), look("amethyst", 0xFFB070E0, 0.7), look("brace", 0xFFE8C77A, 0.5),
            look("strain_gauge", 0xFFC8A040, 1), look("parts_rack", 0xFF8A6A40, 1), look("test_butt", 0xFFC8B48A, 1),
            look("rune_lamp", 0xFF6AE0D8, 0.7));

    /** Each body block's colour in the model. */
    private static final Map<String, Integer> BODY_COLOUR = Map.ofEntries(
            Map.entry("anvil_bed", 0xFF4A4C52), Map.entry("quench_trough", 0xFF5A5E66), Map.entry("axle_frame", 0xFF8A6A40),
            Map.entry("planishing_floor", 0xFF7A7670), Map.entry("beam_span", 0xFF9A7A50), Map.entry("lathe_bed", 0xFF8A6A40),
            Map.entry("frame_rail", 0xFF9A7A50), Map.entry("bench_section", 0xFF7A5A3A), Map.entry("font_rim", 0xFF5A5468), Map.entry("circle_floor", 0xFF4E4A5C),
            Map.entry("lapidary_board", 0xFF9A968E), Map.entry("draw_run", 0xFFB08A58), Map.entry("inlay_desk", 0xFF6A4E34),
            Map.entry("relic_forge", 0xFF6A625A));

    private static Map.Entry<String, double[]> look(String id, int colour, double height) {
        return Map.entry(id, new double[]{colour, height});
    }

    private static final double TILT = Math.toRadians(30), COS = Math.cos(TILT), SIN = Math.sin(TILT);
    private static final double[] LIGHT = {-0.45, 0.8, 0.4};
    private static final int CORE = 0xFFC8A060, EDGE = 0xFF2A221C, GLOW = 0xFFE8C77A;

    // --- the examples ------------------------------------------------------------------------------

    /** One block of an example: where, its colour, how tall, and the line it belongs to ("" the core, "body", a part id). */
    public record Block(int x, int y, int z, int colour, double height, String line) {}

    /** An example build: its footing grade (1, 3, 5), the body's size, its blocks, and the parts placed (id to how many). */
    public record Example(String station, int grade, int size, List<Block> blocks, Map<String, Integer> parts) {
        /** What the station reads this build as. */
        public Rig rig() {
            StationBody.Spec spec = StationBody.of(station);
            List<String> found = new ArrayList<>();
            for (Map.Entry<String, Integer> e : parts.entrySet()) for (int i = 0; i < e.getValue(); i++) found.add(e.getKey());
            return StationBody.assemble(spec, size, grade, found);
        }
    }

    /** The example of {@code station} on footing {@code g} (0 Crude, 1 Tempered, 2 Resonant). */
    public static Example example(String station, int g) {
        StationBody.Spec spec = StationBody.of(station);
        int grade = g == 0 ? 1 : g == 1 ? 3 : 5, slots = StationBody.slots(grade);
        List<Block> blocks = new ArrayList<>();
        List<int[]> body = new ArrayList<>();
        boolean kiln = station.equals("relic_forge");
        int size = 0;
        if (kiln) {
            // The kiln: walls round a hollow, the core set in the front wall; the hollow is its size.
            int wx = 3 + g, wz = g == 2 ? 4 : 3, wy = g == 0 ? 2 : 3;
            for (int x = 0; x < wx; x++) for (int y = 1; y <= wy; y++) for (int z = 0; z < wz; z++) {
                boolean wall = x == 0 || x == wx - 1 || z == 0 || z == wz - 1 || y == wy;
                if (!wall || (x == wx / 2 && y == 1 && z == wz - 1)) continue;
                body.add(new int[]{x, y, z});
            }
            size = (wx - 2) * (wy - 1) * (wz - 2);
            blocks.add(new Block(wx / 2, 1, wz - 1, CORE, 1, ""));
        } else {
            int max = spec.maxSize();
            int want = g == 0 ? Math.min(max, 2) : g == 1 ? Math.min(max, Math.max(2, (max + 2) / 2)) : max;
            boolean grid = station.equals("stitching_frame");
            List<int[]> cells = new ArrayList<>();
            if (spec.under()) {
                // Jams 2026-11-08: the core stands on its body. The Soul Font on a dais that steps up a level a grade
                // (one block, a 3 x 3 floor, then a 5 x 5 / 3 x 3 / 1 pyramid); the Armourer's Stand on its floor.
                int top = 1;
                if (station.equals("soul_font")) {
                    int steps = g == 0 ? 1 : g == 1 ? 1 : 3, r0 = g == 0 ? 0 : g == 1 ? 1 : 2;
                    for (int s = 0; s < steps; s++) {
                        int r = r0 - s;
                        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) body.add(new int[]{x, 1 + s, z});
                    }
                    top = steps + 1;
                } else {
                    // A rectangle of floor: one block, 3 x 2, then 3 x 3.
                    int w = g == 0 ? 1 : 3, d = g == 0 ? 1 : g == 1 ? 2 : 3;
                    for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) body.add(new int[]{x - w / 2, 1, z - d / 2});
                    top = 2;
                }
                size = body.size() + 1;
                blocks.add(new Block(0, top, 0, CORE, 1, ""));
                int bodyColour = BODY_COLOUR.getOrDefault(spec.body(), 0xFF6A625A);
                for (int[] b : body) blocks.add(new Block(b[0], b[1], b[2], bodyColour, 0.9, "body"));
            } else if (grid) {
                int side = (int) Math.ceil(Math.sqrt(want));
                for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) if (cells.size() < want) cells.add(new int[]{x, z});
            } else {
                for (int x = 0; x < Math.min(want, 5); x++) cells.add(new int[]{x, 0});
            }
            if (!spec.under()) {
                size = cells.size();
                int bodyColour = BODY_COLOUR.getOrDefault(spec.body(), 0xFF6A625A);
                for (int i = 0; i < cells.size(); i++) {
                    int[] c = cells.get(i);
                    if (i == 0) blocks.add(new Block(c[0], 1, c[1], CORE, 1, ""));
                    else body.add(new int[]{c[0], 1, c[1]});
                }
                for (int[] b : body) blocks.add(new Block(b[0], b[1], b[2], bodyColour, 0.9, "body"));
            }
        }
        if (kiln) for (int[] b : body) blocks.add(new Block(b[0], b[1], b[2], BODY_COLOUR.get("relic_forge"), 1, "body"));
        int footing = Draw.tier(g);
        // The parts: one of each first, then the extras, as many as the footing carries; each set against the body.
        List<String> order = new ArrayList<>();
        int bodySize = size;
        for (int round = 0; round < 6 && order.size() < slots; round++) {
            for (StationBody.Part p : spec.parts()) {
                if (order.size() >= slots) break;
                if (p.id().equals(StationBody.BRACE.id())) continue;
                if (round < p.cap(kiln ? StationBody.CHAMBER_MAX : bodySize)) order.add(p.id());
            }
        }
        // A station with fewer parts than its footing carries takes a Station Brace in the spare slot.
        if (order.size() < slots) order.add(StationBody.BRACE.id());
        Map<String, Integer> placed = new LinkedHashMap<>();
        for (String id : order) {
            double[] look = PART_LOOK.getOrDefault(id, new double[]{0xFF8A8A92, 1});
            if (id.equals("spy_glass") && kiln) {
                // The kiln's spy glass is a pane in its own front wall, beside the core.
                Block core = blocks.get(0);
                for (int i = 0; i < blocks.size(); i++) {
                    Block b = blocks.get(i);
                    if ("body".equals(b.line) && b.y == 2 && b.z == core.z && b.x == core.x) {
                        blocks.set(i, new Block(b.x, b.y, b.z, (int) look[0], 1, id));
                        break;
                    }
                }
            } else if (spec.part(id) != null && spec.part(id).room()) {
                // Workshop rooms (K4 A): a room part stands apart from the station, anywhere in its room.
                int[] at = apart(blocks, kiln);
                blocks.add(new Block(at[0], at[1], at[2], (int) look[0], look[1], id));
            } else {
                // A kiln's chimney stands on its roof; every other part beside the body.
                List<int[]> spots = spots(blocks, kiln, kiln && id.equals("chimney"));
                if (spots.isEmpty()) continue;
                int[] at = spots.get(0);
                blocks.add(new Block(at[0], at[1], at[2], (int) look[0], look[1], id));
            }
            placed.merge(id, 1, Integer::sum);
        }
        // Workshop rooms (K1 A): the floor is the footing, laid under everything and a block round it, with a rug on it.
        int minX = 99, maxX = -99, minZ = 99, maxZ = -99;
        java.util.Set<Long> taken = new java.util.HashSet<>();
        for (Block b : blocks) {
            minX = Math.min(minX, b.x);
            maxX = Math.max(maxX, b.x);
            minZ = Math.min(minZ, b.z);
            maxZ = Math.max(maxZ, b.z);
            taken.add(pack(b.x, b.y, b.z));
        }
        List<Block> floor = new ArrayList<>();
        for (int x = minX - 1; x <= maxX + 1; x++) for (int z = minZ - 1; z <= maxZ + 1; z++) floor.add(new Block(x, 0, z, footing, 1, "footing"));
        blocks.addAll(floor);
        int rx = kiln ? maxX : minX, rz = kiln ? maxZ + 1 : maxZ + 1;
        if (!taken.contains(pack(rx, 1, rz))) blocks.add(new Block(rx, 1, rz, RUG, 0.06, "rug"));
        return new Example(station, grade, size, blocks, placed);
    }

    /** The rug's colour in the model. */
    private static final int RUG = 0xFF9A3A32;

    /**
     * Where the next room part stands: a row two blocks off the station (so it plainly doesn't touch), in front of a kiln
     * (its room is the one its Casting Forge faces), behind anything else; along the row from one end.
     */
    private static int[] apart(List<Block> blocks, boolean kiln) {
        java.util.Set<Long> taken = new java.util.HashSet<>();
        int minX = 99, maxX = -99, minZ = 99, maxZ = -99;
        for (Block b : blocks) {
            taken.add(pack(b.x, b.y, b.z));
            if (b.y < 1 || !(b.line.isEmpty() || b.line.equals("body"))) continue;
            minX = Math.min(minX, b.x);
            maxX = Math.max(maxX, b.x);
            minZ = Math.min(minZ, b.z);
            maxZ = Math.max(maxZ, b.z);
        }
        int z = kiln ? maxZ + 2 : minZ - 2;
        for (int i = 0; ; i++) {
            int x = minX + i;
            if (!taken.contains(pack(x, 1, z))) return new int[]{x, 1, z};
        }
    }

    /** Spots a part can stand touching the body: beside it first (front, then back), then on top; never on the footing. */
    private static List<int[]> spots(List<Block> blocks, boolean kiln, boolean roof) {
        java.util.Set<Long> taken = new java.util.HashSet<>();
        int minX = 99, maxX = -99, minZ = 99, maxZ = -99, top = 0;
        for (Block b : blocks) {
            taken.add(pack(b.x, b.y, b.z));
            // The body's own bounds (the core and its body blocks), not the parts already set against it.
            if (b.y < 1 || !(b.line.isEmpty() || b.line.equals("body"))) continue;
            minX = Math.min(minX, b.x);
            maxX = Math.max(maxX, b.x);
            minZ = Math.min(minZ, b.z);
            maxZ = Math.max(maxZ, b.z);
            top = Math.max(top, b.y);
        }
        List<int[]> out = new ArrayList<>();
        java.util.function.Consumer<int[]> add = p -> {
            if (taken.add(pack(p[0], p[1], p[2]))) out.add(p);
        };
        if (kiln) {
            // A kiln's parts: chimneys stacked on its roof, bellows and shelves beside its walls.
            if (roof) {
                int x = (minX + maxX) / 2, z = (minZ + maxZ) / 2, y = top + 1;
                while (taken.contains(pack(x, y, z))) y++;
                add.accept(new int[]{x, y, z});
                return out;
            }
            for (int z = maxZ; z >= minZ; z--) add.accept(new int[]{maxX + 1, 1, z});
            for (int z = maxZ; z >= minZ; z--) add.accept(new int[]{minX - 1, 1, z});
            return out;
        }
        for (int x = minX; x <= maxX; x++) add.accept(new int[]{x, 1, minZ - 1});
        for (int x = minX; x <= maxX; x++) add.accept(new int[]{x, 1, maxZ + 1});
        add.accept(new int[]{maxX + 1, 1, minZ});
        add.accept(new int[]{minX - 1, 1, minZ});
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) add.accept(new int[]{x, 2, z});
        return out;
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
    }

    // --- the page ----------------------------------------------------------------------------------

    private int stationAt, gradeAt = 1;
    private String picked;
    private Example shown;
    private int originX, originY;
    private final List<int[]> buttons = new ArrayList<>();
    private final List<String> rowLines = new ArrayList<>();

    public StationViewer() {
        shown = example(STATIONS.get(stationAt), gradeAt);
    }

    /** Picks what the page shows (the preview's way in; a reader clicks the arrows). */
    public StationViewer showing(String station, int grade) {
        stationAt = Math.max(0, STATIONS.indexOf(station));
        gradeAt = Math.max(0, Math.min(2, grade));
        shown = example(STATIONS.get(stationAt), gradeAt);
        picked = null;
        return this;
    }

    @Override
    public boolean click(int x, int y) {
        for (int[] b : buttons) {
            if (x < b[0] || y < b[1] || x >= b[0] + b[2] || y >= b[1] + b[3]) continue;
            switch (b[4]) {
                case 0 -> stationAt = Math.floorMod(stationAt - 1, STATIONS.size());
                case 1 -> stationAt = Math.floorMod(stationAt + 1, STATIONS.size());
                case 2 -> gradeAt = Math.floorMod(gradeAt - 1, 3);
                case 3 -> gradeAt = Math.floorMod(gradeAt + 1, 3);
                default -> {
                    String line = rowLines.get(b[4] - 10);
                    picked = line.equals(picked) ? null : line;
                    return true;
                }
            }
            shown = example(STATIONS.get(stationAt), gradeAt);
            picked = null;
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        buttons.clear();
        rowLines.clear();
        originX = x;
        originY = y;
        float t = time(partial);
        String station = STATIONS.get(stationAt);
        picker(c, x, y, 150, station.equals("relic_forge") ? "guide.relicforge.ui.build.casting_forge" : "block.relicforge." + station, 0);
        picker(c, x + 156, y, w - 156, "guide.relicforge.ui.build.grade.name." + GRADES[gradeAt], 2);
        // The list: the body, then each part as built, with how many.
        int lx = x + 150, ly = y + 16, row = 12, lw = w - 150;
        List<String[]> rows = new ArrayList<>();
        StationBody.Spec spec = StationBody.of(station);
        rows.add(new String[]{"body", station.equals("relic_forge") ? "guide.relicforge.ui.build.walls" : "block.relicforge." + spec.body(),
                String.valueOf(shown.size), spec.body()});
        for (Map.Entry<String, Integer> e : shown.parts.entrySet())
            rows.add(new String[]{e.getKey(), "guide.relicforge.part." + e.getKey(), String.valueOf(e.getValue()), PART_ITEMS.get(e.getKey())});
        String hover = null;
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            int ry = ly + i * row;
            boolean over = c.hovering(lx, ry, lw, row), lit = over || r[0].equals(picked);
            if (over) hover = r[0];
            if (lit) c.fill(lx, ry, lx + lw, ry + row, 0x30E8C77A);
            // The kiln's body is its walls, not a block of its own: no icon for it.
            boolean icon = r[3] != null && !(r[0].equals("body") && station.equals("relic_forge"));
            if (icon) c.iconQuiet(Icon.of(r[3]), lx + 1, ry + 1, 0.625f);
            String n = "1".equals(r[2]) ? null : "=x" + r[2];
            int room = lw - 15 - (n == null ? 0 : c.width(n) + 3);
            int tw = c.width(r[1]);
            if (tw <= room) c.text(r[1], lx + 13, ry + 2, lit ? Draw.BRASS_LIGHT : Draw.TEXT);
            else c.scaled(r[1], lx + 13, ry + 3, Math.max(0.6f, room / (float) tw), lit ? Draw.BRASS_LIGHT : Draw.TEXT);
            if (n != null) c.text(n, x + w - 2 - c.width(n), ry + 2, Draw.MUTED);
            rowLines.add(r[0]);
            buttons.add(new int[]{lx - originX, ry - originY, lw, row, 10 + i});
        }
        String focus = hover != null ? hover : picked;
        // What the lit line does, under the list.
        int dy = ly + rows.size() * row + 4;
        if (focus != null) {
            String key = focus.equals("body") ? "guide.relicforge.part.body." + station : "guide.relicforge.part." + focus + ".does";
            c.paragraph(key, lx + 1, dy, lw - 2, Draw.MUTED);
        } else {
            c.paragraph("guide.relicforge.ui.build.hover", lx + 1, dy, lw - 2, Draw.MUTED);
        }
        // The model, turning.
        render(c, shown, x + 2, y + 16, 144, h - 18, (t / 420.0) * Math.PI * 2 + 0.6, focus, t);
    }

    private void picker(Canvas c, int x, int y, int w, String key, int what) {
        int bw = 11;
        arrow(c, x + 1, y + 1, bw, "=<", what);
        arrow(c, x + w - bw - 1, y + 1, bw, "=>", what + 1);
        Draw.centred(c, key, x + w / 2, y + 3, Draw.TEXT);
    }

    private void arrow(Canvas c, int x, int y, int bw, String label, int what) {
        boolean over = c.hovering(x, y, bw, 11);
        Draw.box(c, x, y, bw, 11, over ? Draw.INSET : Draw.CARD, over ? Draw.BRASS_LIGHT : Draw.EDGE);
        Draw.centred(c, label, x + bw / 2 + 1, y + 2, over ? Draw.BRASS_LIGHT : Draw.BRASS);
        buttons.add(new int[]{x - originX, y - originY, bw, 11, what});
    }

    // --- drawing the model --------------------------------------------------------------------------

    private record Face(double depth, double[] xs, double[] ys, int colour, int edge) {}

    private static final int[][] CORNERS = {
            {0b000, 0b100, 0b101, 0b001}, {0b010, 0b011, 0b111, 0b110}, {0b000, 0b010, 0b110, 0b100},
            {0b001, 0b101, 0b111, 0b011}, {0b000, 0b001, 0b011, 0b010}, {0b100, 0b110, 0b111, 0b101}};

    /** rf773: draws any build of blocks the way this page draws a station (FoundryBuild's way in). */
    static void draw(Canvas c, Example ex, int x, int y, int w, int h, double yaw, String focus, float t) {
        render(c, ex, x, y, w, h, yaw, focus, t);
    }

    private static void render(Canvas c, Example ex, int x, int y, int w, int h, double yaw, String focus, float t) {
        double minX = 1e9, maxX = -1e9, minZ = 1e9, maxZ = -1e9, maxY = 0;
        Map<Long, Block> at = new java.util.HashMap<>();
        for (Block b : ex.blocks) {
            minX = Math.min(minX, b.x);
            maxX = Math.max(maxX, b.x + 1);
            minZ = Math.min(minZ, b.z);
            maxZ = Math.max(maxZ, b.z + 1);
            maxY = Math.max(maxY, b.y + b.height);
            at.put(pack(b.x, b.y, b.z), b);
        }
        double cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2, cy = maxY / 2;
        double radius = Math.hypot(maxX - minX, maxZ - minZ) / 2;
        double s = Math.min(16, Math.min((w - 4) / (2 * radius), (h - 4) / (maxY * COS + 2 * radius * SIN)));
        double ox = x + w / 2.0, oy = y + h / 2.0;
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        float pulse = (float) (0.5 + 0.5 * Math.sin(t * 0.25));
        // In the game: the real blocks, with their models (rf765). Offline, the coloured stand-ins below.
        if (c.blocks(placed(ex, focus, pulse, cx, cy, cz), ox, oy, s, yaw, TILT)) return;
        List<Face> faces = new ArrayList<>();
        for (Block b : ex.blocks) {
            boolean lit = focus != null && focus.equals(b.line);
            boolean dim = focus != null && !lit && !b.line.equals("footing");
            for (Side side : Side.values()) {
                Block n = at.get(pack(b.x + side.dx, b.y + side.dy, b.z + side.dz));
                if (n != null && n.height >= 1 && b.height >= 1 && (n.colour >>> 24) == 0xFF) continue;
                if (side == Side.DOWN) continue;
                double nx = side.dx * cos - side.dz * sin, nz = side.dx * sin + side.dz * cos;
                if (side.dy * SIN + nz * COS <= 1e-6) continue;
                double inset = b.height < 1 && b.line.length() > 0 && !b.line.equals("body") && !b.line.equals("footing") ? 0.18 : 0;
                double[] xs = new double[4], ys = new double[4];
                double depth = 0;
                for (int k = 0; k < 4; k++) {
                    int bit = CORNERS[side.ordinal()][k];
                    double px = b.x + inset + ((bit >> 2) & 1) * (1 - 2 * inset) - cx;
                    double py = b.y + ((bit >> 1) & 1) * b.height - cy;
                    double pz = b.z + inset + (bit & 1) * (1 - 2 * inset) - cz;
                    double rx = px * cos - pz * sin, rz = px * sin + pz * cos;
                    xs[k] = ox + rx * s;
                    ys[k] = oy - (py * COS - rz * SIN) * s;
                    depth += py * SIN + rz * COS;
                }
                double light = 0.55 + 0.45 * Math.max(0, nx * LIGHT[0] + side.dy * LIGHT[1] + nz * LIGHT[2]);
                int col = shade(b.colour, light);
                if (lit) col = Draw.lerp(col, GLOW, 0.25 + 0.35 * pulse);
                if (dim) col = Draw.lerp(col, 0xFF1A1410, 0.45);
                int edge = lit ? GLOW : shade(EDGE, light + 0.3);
                faces.add(new Face(depth / 4, xs, ys, col, edge));
            }
        }
        faces.sort((a, b) -> Double.compare(a.depth, b.depth));
        for (Face f : faces) {
            ShapeModels.polygon(c, f.xs, f.ys, f.edge);
            double inset = Math.max(0.6, 1 - 2 / s);
            ShapeModels.polygon(c, shrink(f.xs, inset), shrink(f.ys, inset), f.colour);
        }
    }

    /** The example as real blocks: which block each is, which way it faces (parts face out from the body), how lit. */
    public static List<Canvas.Placed> placed(Example ex, String focus, float pulse, double cx, double cy, double cz) {
        boolean kiln = ex.station.equals("relic_forge");
        String grade = FOOTING[ex.grade >= 5 ? 2 : ex.grade >= 3 ? 1 : 0];
        int minX = 99, maxX = -99, minZ = 99, maxZ = -99;
        for (Block b : ex.blocks) {
            if (b.y < 1 || !(b.line.isEmpty() || b.line.equals("body"))) continue;
            minX = Math.min(minX, b.x);
            maxX = Math.max(maxX, b.x);
            minZ = Math.min(minZ, b.z);
            maxZ = Math.max(maxZ, b.z);
        }
        java.util.Set<Long> taken = new java.util.HashSet<>();
        for (Block b : ex.blocks) taken.add(key(b.x, b.y, b.z));
        List<Canvas.Placed> out = new ArrayList<>();
        for (Block b : ex.blocks) {
            String id = switch (b.line) {
                case "" -> ex.station;
                case "body" -> kiln ? grade : StationBody.of(ex.station).body();
                case "footing" -> grade;
                case "rug" -> "minecraft:red_carpet";
                default -> PART_ITEMS.get(b.line);
            };
            if (id == null) continue;
            int facing = 0;
            if (!b.line.isEmpty() && !b.line.equals("body") && !b.line.equals("footing") && b.y == 1)
                facing = b.z > maxZ ? 2 : b.x > maxX ? 1 : b.x < minX ? 3 : 0;
            if (b.line.equals("faucet")) facing = 2; // rf773: the foundry's faucet points out of the kiln's front
            if (b.line.isEmpty()) facing = outward(b, taken, minX, maxX, minZ, maxZ);
            boolean lit = focus != null && focus.equals(b.line);
            boolean dim = focus != null && !lit && !b.line.equals("footing") && !b.line.equals("rug");
            float tint = lit ? 1.1f + 0.25f * pulse : dim ? 0.45f : 1f;
            out.add(new Canvas.Placed(id, b.x - cx, b.y - cy, b.z - cz, facing, tint));
        }
        return out;
    }

    /** A core faces a free side that leads out of the build, so no part stands in front of it; a kiln's core faces out of its wall, not into the hollow (north if none). */
    private static int outward(Block b, java.util.Set<Long> taken, int minX, int maxX, int minZ, int maxZ) {
        int[][] steps = {{0, 1, 2}, {1, 0, 1}, {-1, 0, 3}, {0, -1, 0}}; // dx, dz, facing: south, east, west, north
        for (int[] d : steps) {
            int x = b.x + d[0], z = b.z + d[1];
            if (taken.contains(key(x, b.y, z))) continue;
            if (x < minX || x > maxX || z < minZ || z > maxZ) return d[2];
        }
        return 0;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
    }

    /** A block of each grade's footing (and the kiln's walls): stone bricks, nether bricks, obsidian. */
    private static final String[] FOOTING = {"minecraft:stone_bricks", "minecraft:nether_bricks", "minecraft:obsidian"};

    private static double[] shrink(double[] p, double k) {
        double mid = (p[0] + p[1] + p[2] + p[3]) / 4;
        double[] out = new double[4];
        for (int i = 0; i < 4; i++) out[i] = mid + (p[i] - mid) * k;
        return out;
    }

    private static int shade(int argb, double k) {
        int a = argb >>> 24, r = (int) (((argb >> 16) & 0xFF) * k), g = (int) (((argb >> 8) & 0xFF) * k), b = (int) ((argb & 0xFF) * k);
        return (a << 24) | (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }
}
