package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.item.KitTooltips;
import com.jams.relicforge.registry.StationPartBlocks;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * rf775 (W9 A): every workshop block says what it is for and how it is used, on the Forge Kit's tooltip ladder
 * ({@link ForgeKit.Ladder}): one grey role line always, a line per use with Shift. A block's lines are its lang keys
 * {@code tooltip.relicforge.kit.role.<id>} and {@code tooltip.relicforge.kit.use.<id>.1}, {@code .2}...; a station's body
 * blocks and parts say which station takes them and what they do there.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class WorkshopTooltips {
    private WorkshopTooltips() {}

    static final String ROLE = "tooltip.relicforge.kit.role.", USE = "tooltip.relicforge.kit.use.";

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(event.getItemStack().getItem());
        if (key == null) return;
        stone(event);
        if (!key.getNamespace().equals(RelicForge.MODID)) return;
        List<Component> lines = new ArrayList<>();
        String id = key.getPath();
        if (I18n.exists(ROLE + id)) {
            List<String> uses = new ArrayList<>();
            for (int i = 1; I18n.exists(USE + id + "." + i); i++) uses.add(USE + id + "." + i);
            KitTooltips.append(lines, ForgeKit.Ladder.of(ROLE + id, uses.toArray(String[]::new)));
        } else {
            built(id, lines);
        }
        if (lines.isEmpty()) return;
        List<Component> tip = event.getToolTip();
        tip.addAll(Math.min(1, tip.size()), lines);
    }

    /**
     * Kiln stones and workshop rooms (the design's stone tooltip): to a smith carrying a Smith's Square, holding Shift
     * over a block shows what it grades as a floor or a kiln wall, and what a kiln walled in its stone does. Nothing
     * without the Square or without Shift, so ordinary stone stays ordinary.
     */
    private static void stone(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem item)) return;
        if (!com.jams.relicforge.client.ClientHooks.shiftDown() || event.getEntity() == null) return;
        if (!event.getEntity().getInventory().contains(new net.minecraft.world.item.ItemStack(com.jams.relicforge.registry.ModItems.SMITHS_SQUARE.get()))) return;
        net.minecraft.world.level.block.state.BlockState state = item.getBlock().defaultBlockState();
        int grade = com.jams.relicforge.workshop.Stations.grade(state);
        if (grade <= 0) return;
        List<Component> tip = event.getToolTip();
        String g = grade >= 5 ? "resonant" : grade >= 3 ? "nether" : "stone";
        tip.add(Component.translatable("tooltip.relicforge.kit.stone.grade", Component.translatable("workshop.relicforge.survey.grade." + g))
                .withStyle(Style.EMPTY.withColor(ForgeKit.MUTED & 0xFFFFFF)));
        var family = com.jams.relicforge.workshop.Stations.family(state);
        if (family != null && com.jams.relicforge.core.workshop.KilnStone.quirky(family)) {
            String id = family.name().toLowerCase(java.util.Locale.ROOT);
            if (I18n.exists("workshop.relicforge.kilnstone." + id + ".does")) {
                tip.add(Component.translatable("tooltip.relicforge.kit.stone.kiln", Component.translatable("workshop.relicforge.kilnstone." + id + ".does"))
                        .withStyle(Style.EMPTY.withColor(ForgeKit.TEXT & 0xFFFFFF)));
            }
        }
    }

    /** A station's body block or part: which station takes it, and (with Shift) what it does there. */
    private static void built(String id, List<Component> lines) {
        for (StationBody.Spec spec : StationBody.SPECS.values()) {
            if (spec.body().equals(id) && !spec.body().equals(spec.station())) {
                lines.add(role("tooltip.relicforge.kit.role.body", station(spec)));
                more(lines, "tooltip.relicforge.kit.use.body.1", "tooltip.relicforge.kit.use.body.2");
                return;
            }
        }
        String part = null;
        for (Map.Entry<String, ? extends net.minecraftforge.registries.RegistryObject<?>> e : StationPartBlocks.ITEMS.entrySet()) {
            if (e.getValue().getId().getPath().equals(id)) part = e.getKey();
        }
        if (part == null) return;
        List<Component> at = new ArrayList<>();
        boolean room = false, bolted = false;
        for (StationBody.Spec spec : StationBody.SPECS.values()) {
            StationBody.Part sp = spec.part(part);
            if (sp == null) continue;
            at.add(station(spec));
            if (sp.room()) room = true;
            else bolted = true;
        }
        if (at.isEmpty()) return;
        Component where = at.get(0);
        for (int i = 1; i < at.size(); i++) where = Component.translatable("tooltip.relicforge.kit.or", where, at.get(i));
        lines.add(role("tooltip.relicforge.kit.role.part", where));
        // Workshop rooms (K4 A): bolted parts touch the body; room parts stand anywhere in the room.
        String kind = room && bolted ? "mixed" : room ? "room" : "bolted";
        lines.add(role("tooltip.relicforge.kit.kind." + kind, ""));
        more(lines, "tooltip.relicforge.kit.use.part." + kind, "guide.relicforge.part." + part + ".does");
    }

    private static Component station(StationBody.Spec spec) {
        return Component.translatable("block.relicforge." + spec.station());
    }

    private static Component role(String key, Object arg) {
        return Component.translatable(key, arg).withStyle(Style.EMPTY.withColor(ForgeKit.MUTED & 0xFFFFFF));
    }

    /** The summary lines under Shift, or the quiet hint, as the ladder draws them. */
    private static void more(List<Component> lines, String... keys) {
        boolean shift = com.jams.relicforge.client.ClientHooks.shiftDown();
        if (!shift) {
            lines.add(Component.translatable(ForgeKit.SHIFT_HINT).withStyle(Style.EMPTY.withColor(ForgeKit.EDGE_HINT & 0xFFFFFF)));
            return;
        }
        for (String k : keys) if (I18n.exists(k)) lines.add(Component.translatable(k).withStyle(Style.EMPTY.withColor(ForgeKit.TEXT & 0xFFFFFF)));
    }
}
