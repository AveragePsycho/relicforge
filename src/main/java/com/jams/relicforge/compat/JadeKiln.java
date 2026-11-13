package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlockEntity;
import com.jams.relicforge.block.forge.KilnTankBlockEntity;
import com.jams.relicforge.core.workshop.KilnStore;
import com.jams.relicforge.workshop.Drains;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

import java.util.Map;

/**
 * Workshop review (Jams 2026-11-13, item 6): looked at with Jade, a Casting Forge or one of its Kiln Tanks shows what
 * the kiln holds: how full the melt is, its top layers, what is still waiting to melt, and its fire. Pull-based, as the
 * Smith's Square is: nothing is told unless the player looks. The store lives on the server, so the server sends it
 * with Jade's own request. Loaded only through {@link JadeCompat}.
 */
enum JadeKiln implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    INSTANCE;

    static final ResourceLocation UID = RelicForge.id("kiln");
    private static final String KEY = "RelicforgeKiln";
    /** Layers listed, bottom (the next to pour) first. */
    private static final int LAYERS = 3;

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        BlockEntity at = accessor.getBlockEntity();
        RelicForgeBlockEntity forge = null;
        if (at instanceof RelicForgeBlockEntity f) forge = f;
        else if (at instanceof KilnTankBlockEntity && at.getLevel() != null) {
            BlockPos hearth = Drains.hearthOf(at.getLevel(), at.getBlockPos());
            if (hearth != null && at.getLevel().getBlockEntity(hearth) instanceof RelicForgeBlockEntity f) forge = f;
        }
        if (forge == null) return;
        KilnStore k = forge.kiln();
        CompoundTag t = new CompoundTag();
        t.putInt("Units", k.units());
        t.putInt("Capacity", Math.max(0, forge.kilnCapacity));
        t.putInt("Queued", k.queued());
        t.putInt("Burn", k.burn / 20);
        t.putBoolean("Lava", k.hot());
        t.putBoolean("Stoked", at.getLevel() != null && k.stoked(at.getLevel().getGameTime()));
        ListTag layers = new ListTag();
        int n = 0;
        for (Map.Entry<String, Integer> e : k.molten.entrySet()) {
            if (n++ >= LAYERS) break;
            CompoundTag l = new CompoundTag();
            l.putString("Id", e.getKey());
            l.putInt("Units", e.getValue());
            layers.add(l);
        }
        t.put("Layers", layers);
        data.put(KEY, t);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (data == null || !data.contains(KEY)) return;
        CompoundTag t = data.getCompound(KEY);
        if (!(accessor.getBlockEntity() instanceof KilnTankBlockEntity)) {
            tooltip.add(Component.translatable("jade.relicforge.kiln.melt", t.getInt("Units"), t.getInt("Capacity")).withStyle(ChatFormatting.GOLD));
            ListTag layers = t.getList("Layers", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < layers.size(); i++) {
                CompoundTag l = layers.getCompound(i);
                String id = l.getString("Id");
                Component name = KilnStore.essence(id) ? Component.translatable("jade.relicforge.kiln.essence")
                        : Component.translatable("artifact.relicforge.material." + id);
                tooltip.add(Component.translatable("jade.relicforge.kiln.layer", name, l.getInt("Units")).withStyle(ChatFormatting.GRAY));
            }
            if (t.getInt("Queued") > 0) tooltip.add(Component.translatable("jade.relicforge.kiln.queued", t.getInt("Queued")).withStyle(ChatFormatting.GRAY));
        }
        int burn = t.getInt("Burn");
        String fire = burn <= 0 ? "out" : t.getBoolean("Lava") ? "lava" : "burning";
        Component line = Component.translatable("jade.relicforge.kiln.fire." + fire, burn);
        if (burn > 0 && t.getBoolean("Stoked")) line = line.copy().append(" ").append(Component.translatable("jade.relicforge.kiln.stoked"));
        tooltip.add(line.copy().withStyle(burn <= 0 ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
    }
}
