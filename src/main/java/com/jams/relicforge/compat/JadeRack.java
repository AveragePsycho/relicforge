package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Assemblies step 7: looked at with Jade, a Parts Rack names the parts hung on it (the rack's items are already on the
 * client for drawing, so no server data is asked for). Pull-based, as the kiln readout is.
 */
enum JadeRack implements IBlockComponentProvider {
    INSTANCE;

    static final ResourceLocation UID = RelicForge.id("parts_rack");
    private static final int SHOWN = 4;

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (!(accessor.getBlockEntity() instanceof com.jams.relicforge.block.forge.PartsRackBlockEntity rack)) return;
        int n = 0, more = 0;
        for (ItemStack s : rack.all()) {
            if (s.isEmpty()) continue;
            if (n++ < SHOWN) tooltip.add(s.getHoverName().copy().withStyle(ChatFormatting.GRAY));
            else more++;
        }
        if (more > 0) tooltip.add(Component.translatable("jade.relicforge.rack.more", more).withStyle(ChatFormatting.DARK_GRAY));
    }
}
