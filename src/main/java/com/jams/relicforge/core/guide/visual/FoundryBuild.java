package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * rf773 (liquids step 5): a whole foundry, turning: the kiln with its drain, faucet and tank, a second kiln joined by a
 * duct, and the pour's run: channels to a table under them, a spout over another, and a basin a block lower beside the run. Hovering a
 * line lights its blocks and says what they do.
 */
public final class FoundryBuild extends Anim {
    /** The lines, in the order listed: id (the block, or "body" for the walls), its name key. */
    public static final String[][] LINES = {
            {"", "block.relicforge.relic_forge"}, {"body", "guide.relicforge.ui.build.walls"},
            {"kiln_drain", "block.relicforge.kiln_drain"}, {"faucet", "block.relicforge.faucet"},
            {"pour_channel", "block.relicforge.pour_channel"}, {"output_spout", "block.relicforge.output_spout"},
            {"casting_table", "block.relicforge.casting_table"}, {"casting_basin", "block.relicforge.casting_basin"},
            {"kiln_tank", "block.relicforge.kiln_tank"}, {"kiln_duct", "block.relicforge.kiln_duct"}};

    private static final Map<String, int[]> LOOK = Map.of(
            "kiln_drain", new int[]{0xFF3A3A42, 100}, "faucet", new int[]{0xFF4A4A52, 55}, "pour_channel", new int[]{0xFFB8B8B8, 30},
            "output_spout", new int[]{0xFF4A4A52, 80}, "casting_table", new int[]{0xFF8A8A8A, 80}, "casting_basin", new int[]{0xFF4A4A52, 85},
            "kiln_tank", new int[]{0xFFE8742C, 100}, "kiln_duct", new int[]{0xFF2A2A32, 100});

    /** The build. */
    public static StationViewer.Example build() {
        List<StationViewer.Block> blocks = new ArrayList<>();
        java.util.Set<Long> used = new java.util.HashSet<>();
        int wall = 0xFF6A625A, footing = Draw.tier(0);
        // The main kiln: walls x 0-3, z 0-2, y 1-5 round a hollow x 1-2, z 1, y 1-4; the Casting Forge in its side wall,
        // facing out clear of the pour's pier in front.
        put(blocks, used, 3, 1, 1, 0xFFC8A060, 1, "");
        put(blocks, used, 1, 4, 2, LOOK.get("kiln_drain")[0], 1, "kiln_drain");
        put(blocks, used, 3, 2, 1, LOOK.get("kiln_tank")[0], 1, "kiln_tank");
        put(blocks, used, 0, 2, 1, LOOK.get("kiln_duct")[0], 1, "kiln_duct");
        for (int x = 0; x <= 3; x++) for (int y = 1; y <= 5; y++) for (int z = 0; z <= 2; z++) {
            boolean hollow = x >= 1 && x <= 2 && z == 1 && y <= 4;
            if (!hollow) put(blocks, used, x, y, z, wall, 1, "body");
        }
        // The kiln joined to it: a hollow x -1, z 1, y 1-2 behind the duct.
        for (int x = -2; x <= -1; x++) for (int y = 1; y <= 3; y++) for (int z = 0; z <= 2; z++) {
            boolean hollow = x == -1 && z == 1 && y <= 2;
            if (!hollow) put(blocks, used, x, y, z, wall, 1, "body");
        }
        // The pour: a faucet on the drain, channels on a brick pier, a table under one, a spout over another, a basin a block lower beside.
        put(blocks, used, 1, 4, 3, LOOK.get("faucet")[0], 0.55, "faucet");
        for (int z = 3; z <= 5; z++) put(blocks, used, 1, 3, z, LOOK.get("pour_channel")[0], 0.3, "pour_channel");
        put(blocks, used, 1, 2, 4, LOOK.get("casting_table")[0], 0.8, "casting_table");
        put(blocks, used, 1, 2, 5, LOOK.get("output_spout")[0], 0.8, "output_spout");
        put(blocks, used, 1, 1, 5, LOOK.get("casting_table")[0], 0.8, "casting_table");
        put(blocks, used, 2, 2, 3, LOOK.get("casting_basin")[0], 0.85, "casting_basin"); // rf779: a block lower, off the channel's side
        for (int y = 1; y <= 2; y++) put(blocks, used, 1, y, 3, wall, 1, "body");
        put(blocks, used, 2, 1, 3, wall, 1, "body");
        put(blocks, used, 1, 1, 4, wall, 1, "body");
        List<StationViewer.Block> under = new ArrayList<>();
        for (StationViewer.Block b : blocks) if (b.y() == 1) under.add(new StationViewer.Block(b.x(), 0, b.z(), footing, 1, "footing"));
        blocks.addAll(under);
        Map<String, Integer> parts = new LinkedHashMap<>();
        for (StationViewer.Block b : blocks) if (!b.line().isEmpty() && !b.line().equals("body") && !b.line().equals("footing"))
            parts.merge(b.line(), 1, Integer::sum);
        return new StationViewer.Example("relic_forge", 1, 6, blocks, parts);
    }

    private static void put(List<StationViewer.Block> blocks, java.util.Set<Long> used, int x, int y, int z, int colour, double h, String line) {
        long k = ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
        if (used.add(k)) blocks.add(new StationViewer.Block(x, y, z, colour, h, line));
    }

    private final StationViewer.Example shown = build();
    private final List<int[]> rows = new ArrayList<>();
    private String picked;
    private int originX, originY;

    @Override
    public boolean click(int x, int y) {
        for (int[] r : rows) {
            if (x < r[0] || y < r[1] || x >= r[0] + r[2] || y >= r[1] + r[3]) continue;
            String line = LINES[r[4]][0];
            picked = line.equals(picked) ? null : line;
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        rows.clear();
        originX = x;
        originY = y;
        float t = time(partial);
        int lx = x + 150, ly = y + 2, row = 11, lw = w - 150;
        String hover = null;
        for (int i = 0; i < LINES.length; i++) {
            String[] l = LINES[i];
            int ry = ly + i * row;
            boolean over = c.hovering(lx, ry, lw, row), lit = over || l[0].equals(picked);
            if (over) hover = l[0];
            if (lit) c.fill(lx, ry, lx + lw, ry + row, 0x30E8C77A);
            String item = l[0].isEmpty() ? "relic_forge" : l[0].equals("body") ? null : l[0];
            if (item != null) c.iconQuiet(Icon.of(item), lx + 1, ry + 1, 0.625f);
            int room = lw - 15, tw = c.width(l[1]);
            if (tw <= room) c.text(l[1], lx + 13, ry + 2, lit ? Draw.BRASS_LIGHT : Draw.TEXT);
            else c.scaled(l[1], lx + 13, ry + 3, Math.max(0.6f, room / (float) tw), lit ? Draw.BRASS_LIGHT : Draw.TEXT);
            rows.add(new int[]{lx - originX, ry - originY, lw, row, i});
        }
        String focus = hover != null ? hover : picked;
        // What the lit line does, under the model.
        String key = focus == null ? "guide.relicforge.ui.build.hover" : "guide.relicforge.foundry." + (focus.isEmpty() ? "core" : focus);
        c.paragraph(key, x + 2, y + h - 26, 144, Draw.MUTED);
        StationViewer.draw(c, shown, x + 2, y + 2, 144, h - 30, (t / 480.0) * Math.PI * 2 + 0.8, focus, t);
    }
}
