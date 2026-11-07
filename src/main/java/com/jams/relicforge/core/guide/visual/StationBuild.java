package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.workshop.StationBody;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Expandable stations (rf758/rf759): one station's build sheet. Its core stands on a footing and its body grows out
 * beside it; above, the parts it takes, each lit in turn and dropped against the body, its name and what it changes
 * written underneath. The parts come from {@link StationBody#SPECS}, so a new part shows here once it has a block.
 */
public final class StationBuild extends Anim {
    private static final int BLOCK = 16, PART_TICKS = 50;
    /** The block each part is, as an item (core.guide can't reach the registries). */
    public static final Map<String, String> PART_ITEMS = Map.ofEntries(
            Map.entry("horn", "minecraft:pointed_dripstone"), Map.entry("hardy", "minecraft:iron_trapdoor"), Map.entry("brazier", "minecraft:campfire"),
            Map.entry("hammer_rack", "hammer_rack"), Map.entry("slack_tub", "minecraft:cauldron"), Map.entry("oil_cask", "minecraft:barrel"),
            Map.entry("ice_chest", "minecraft:packed_ice"), Map.entry("hoist", "minecraft:chain"), Map.entry("wheel", "minecraft:grindstone"),
            Map.entry("treadle", "minecraft:oak_pressure_plate"), Map.entry("drip_cooler", "minecraft:cauldron"),
            Map.entry("water_wheel", "minecraft:water_bucket"), Map.entry("stake_flat", "minecraft:anvil"), Map.entry("stake_dome", "minecraft:chipped_anvil"),
            Map.entry("stake_edge", "minecraft:damaged_anvil"), Map.entry("rivet_set", "minecraft:smithing_table"),
            Map.entry("counterweight", "minecraft:heavy_weighted_pressure_plate"), Map.entry("lantern", "minecraft:lantern"),
            Map.entry("tool_rest", "minecraft:barrel"), Map.entry("flywheel", "minecraft:stonecutter"), Map.entry("spool_rack", "minecraft:white_wool"),
            Map.entry("loom", "minecraft:loom"), Map.entry("vise", "minecraft:anvil"), Map.entry("bellows", "bellows_furnace"),
            Map.entry("chimney", "forge_chimney"), Map.entry("forge_shelf", "forge_shelf"), Map.entry("spy_glass", "minecraft:glass"), Map.entry("candles", "minecraft:candle"),
            Map.entry("soul_lantern", "minecraft:soul_lantern"), Map.entry("loupe", "minecraft:tinted_glass"),
            Map.entry("cleaving_block", "minecraft:stonecutter"), Map.entry("iron_lap", "minecraft:iron_block"), Map.entry("felt_buff", "minecraft:white_wool"),
            Map.entry("angle_plate", "minecraft:daylight_detector"), Map.entry("draw_plate", "minecraft:lightning_rod"),
            Map.entry("annealing_furnace", "minecraft:blast_furnace"), Map.entry("tallow_pot", "minecraft:cauldron"),
            Map.entry("ratchet", "minecraft:tripwire_hook"), Map.entry("bookshelf", "minecraft:bookshelf"), Map.entry("rune_book", "minecraft:lectern"),
            Map.entry("copper_tray", "minecraft:cut_copper"), Map.entry("amethyst", "minecraft:amethyst_cluster"),
            Map.entry("brace", "station_brace"));

    private final String station;
    private final StationBody.Spec spec;
    private final List<StationBody.Part> parts = new ArrayList<>();

    public StationBuild(String station) {
        this.station = station;
        this.spec = StationBody.of(station);
        if (spec != null) for (StationBody.Part p : spec.parts()) if (!p.id().equals(StationBody.BRACE.id())) parts.add(p);
    }

    /** The parts this sheet shows (the brace, common to every station, is left to the Building out page). */
    public List<StationBody.Part> parts() {
        return parts;
    }

    /** The kiln's body is its walls, not a block of its own. */
    private boolean kiln() {
        return "relic_forge".equals(station);
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        if (spec == null) return;
        float t = time(partial);
        int n = Math.max(1, parts.size());
        int lit = (int) (t / PART_TICKS) % n;
        float into = (t % PART_TICKS) / PART_TICKS;
        // The body: shown up to four blocks long beside the core, growing as the sheet loops; longer bodies are counted.
        int shown = Math.min(4, Math.max(0, spec.maxSize() - 1));
        int grown = shown == 0 ? 0 : Math.min(shown, 1 + (int) ((t / (PART_TICKS * n)) % shown));
        int row = 1 + shown;
        int left = x + w / 2 - row * BLOCK / 2, ground = y + 74;
        for (int i = -1; i <= row; i++) Draw.box(c, left + i * BLOCK, ground, BLOCK, BLOCK / 2, Draw.tier(0), Draw.EDGE);
        if (kiln()) {
            // The kiln: walls round a hollow, the core set in the front wall.
            for (int i = 1; i <= shown; i++) Draw.box(c, left + i * BLOCK, ground - 2 * BLOCK, BLOCK, 2 * BLOCK, 0xFF5A5048, Draw.EDGE);
            c.fill(left + BLOCK + 3, ground - 2 * BLOCK + 4, left + (shown + 1) * BLOCK - 3, ground - 4, 0xFF1A120C);
        } else {
            for (int i = 1; i <= grown; i++) c.icon(Icon.of(spec.body()), left + i * BLOCK, ground - BLOCK, 1);
            if (spec.maxSize() - 1 > shown && grown == shown) Draw.centred(c, "guide.relicforge.ui.build.more", left + (shown + 1) * BLOCK + 10,
                    ground - BLOCK + 4, Draw.MUTED, spec.maxSize());
        }
        c.icon(Icon.block(station, "crude"), left, ground - BLOCK, 1);
        // The parts it takes, along the top; the lit one drops onto the body.
        int px0 = x + w / 2 - n * 20 / 2;
        for (int i = 0; i < parts.size(); i++) {
            StationBody.Part p = parts.get(i);
            Icon icon = Icon.of(PART_ITEMS.getOrDefault(p.id(), "minecraft:barrier"));
            int ix = px0 + i * 20 + 2, iy = y + 6;
            if (i == lit) {
                Draw.outline(c, ix - 2, iy - 2, 20, 20, Draw.BRASS_LIGHT);
                int tx = left + BLOCK * (1 + i % Math.max(1, kiln() ? shown : grown)), ty = ground - 2 * BLOCK - (kiln() ? BLOCK : 0);
                float drop = Math.min(1, into * 3);
                int dy = (int) (iy + 18 + (ty - iy - 18) * drop);
                Draw.line(c, ix + 8, iy + 18, tx + 8, dy, Draw.alpha(Draw.BRASS_LIGHT, 0.4), 1);
                c.iconQuiet(icon, tx, dy, 1);
            }
            c.icon(icon, ix, iy, 1);
        }
        if (parts.isEmpty()) return;
        String id = parts.get(lit).id();
        Draw.centred(c, "guide.relicforge.part." + id, x + w / 2, y + 92, Draw.BRASS_LIGHT);
        Draw.centred(c, "guide.relicforge.part." + id + ".does", x + w / 2, y + 104, Draw.MUTED);
    }
}
