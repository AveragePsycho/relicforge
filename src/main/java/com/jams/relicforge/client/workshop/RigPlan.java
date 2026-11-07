package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.workshop.Rig;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

/**
 * Expandable stations: a small plan of the station beside a game, of only what is built: its body (one block each) and
 * the parts that count, as their blocks. Nothing hints at what isn't there.
 */
final class RigPlan {
    private RigPlan() {}

    private static final Map<String, Item> PART_ITEMS = Map.ofEntries(
            Map.entry("horn", Items.POINTED_DRIPSTONE), Map.entry("hardy", Items.IRON_TRAPDOOR), Map.entry("brazier", Items.CAMPFIRE),
            Map.entry("slack_tub", Items.CAULDRON), Map.entry("oil_cask", Items.BARREL), Map.entry("ice_chest", Items.PACKED_ICE),
            Map.entry("hoist", Items.CHAIN), Map.entry("wheel", Items.GRINDSTONE), Map.entry("treadle", Items.OAK_PRESSURE_PLATE),
            Map.entry("drip_cooler", Items.CAULDRON), Map.entry("water_wheel", Items.WATER_BUCKET), Map.entry("stake_flat", Items.ANVIL), Map.entry("stake_dome", Items.CHIPPED_ANVIL), Map.entry("stake_edge", Items.DAMAGED_ANVIL),
            Map.entry("rivet_set", Items.SMITHING_TABLE), Map.entry("counterweight", Items.HEAVY_WEIGHTED_PRESSURE_PLATE),
            Map.entry("lantern", Items.LANTERN), Map.entry("tool_rest", Items.BARREL), Map.entry("flywheel", Items.STONECUTTER),
            Map.entry("spool_rack", Items.WHITE_WOOL), Map.entry("loom", Items.LOOM), Map.entry("vise", Items.ANVIL),
            Map.entry("candles", Items.CANDLE), Map.entry("soul_lantern", Items.SOUL_LANTERN), Map.entry("spy_glass", Items.GLASS),
            // The relic thread's benches (E8).
            Map.entry("loupe", Items.TINTED_GLASS), Map.entry("cleaving_block", Items.STONECUTTER), Map.entry("iron_lap", Items.IRON_BLOCK),
            Map.entry("felt_buff", Items.WHITE_WOOL), Map.entry("angle_plate", Items.DAYLIGHT_DETECTOR), Map.entry("draw_plate", Items.LIGHTNING_ROD),
            Map.entry("annealing_furnace", Items.BLAST_FURNACE), Map.entry("tallow_pot", Items.CAULDRON), Map.entry("ratchet", Items.TRIPWIRE_HOOK),
            Map.entry("bookshelf", Items.BOOKSHELF), Map.entry("rune_book", Items.LECTERN), Map.entry("copper_tray", Items.CUT_COPPER),
            Map.entry("amethyst", Items.AMETHYST_CLUSTER));

    private static ItemStack part(String id) {
        if (id.equals("hammer_rack")) return new ItemStack(ModItems.HAMMER_RACK.get());
        if (id.equals(StationBody.BRACE.id())) return new ItemStack(ModItems.STATION_BRACE.get());
        // The kiln's parts (rf758: the Forge Shelf, up to three).
        if (id.equals("bellows")) return new ItemStack(ModItems.BELLOWS_FURNACE.get());
        if (id.equals("chimney")) return new ItemStack(ModItems.FORGE_CHIMNEY.get());
        if (id.equals("forge_shelf")) return new ItemStack(ModItems.FORGE_SHELF.get());
        Item i = PART_ITEMS.get(id);
        return i == null ? ItemStack.EMPTY : new ItemStack(i);
    }

    private static ItemStack body(Rig rig) {
        StationBody.Spec spec = StationBody.of(rig.station());
        if (spec == null) return ItemStack.EMPTY;
        Item i = ForgeRegistries.ITEMS.getValue(RelicForge.id(spec.body()));
        return i == null ? ItemStack.EMPTY : new ItemStack(i);
    }

    /** How wide the plan is, 0 for none. */
    static int width(Rig rig) {
        return rig == null || rig.station().isEmpty() ? 0 : 26;
    }

    /** Draws the plan as a column of icons from {@code (x, y)}, at most {@code maxH} tall. */
    static void draw(GuiGraphics g, Font font, Rig rig, int x, int y, int maxH, int frame, int ink) {
        if (width(rig) == 0) return;
        int rows = 1;
        for (Map.Entry<String, Integer> e : rig.parts().entrySet()) if (!Rig.NOTES.contains(e.getKey())) rows++;
        int h = Math.min(maxH, rows * 18 + 6);
        g.fill(x, y, x + 26, y + h, frame);
        g.fill(x + 1, y + 1, x + 25, y + h - 1, 0xC0140E0A);
        int cy = y + 4;
        ItemStack b = body(rig);
        if (!b.isEmpty()) {
            g.renderItem(b, x + 5, cy);
            if (rig.size() > 1) g.drawString(font, String.valueOf(rig.size()), x + 17, cy + 9, ink, true);
        }
        cy += 18;
        for (Map.Entry<String, Integer> e : rig.parts().entrySet()) {
            if (Rig.NOTES.contains(e.getKey())) continue;
            if (cy + 16 > y + h) break;
            ItemStack s = part(e.getKey());
            if (!s.isEmpty()) g.renderItem(s, x + 5, cy);
            if (e.getValue() > 1) g.drawString(font, String.valueOf(e.getValue()), x + 17, cy + 9, ink, true);
            cy += 18;
        }
    }
}
