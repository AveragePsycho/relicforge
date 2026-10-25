package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.MobLevels;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * The quiet mob-level tell (rf557, audit P11 H; Jams Q4 A): looked at with Jade, a mob the level scaling has hardened
 * shows one grey word under its name ("Seasoned", "Hardened", "Dread"), never a number. The level lives on the server
 * (MobLevels), so the server sends it with Jade's own request. Loaded only through {@link JadeCompat}.
 */
enum JadeMobLevel implements IEntityComponentProvider, IServerDataProvider<EntityAccessor> {
    INSTANCE;

    static final ResourceLocation UID = RelicForge.id("mob_level");
    private static final String KEY = "RelicforgeLevel";

    /** The tiers, from this level up; below the first nothing is shown. */
    static final int[] FROM = {10, 25, 45};

    /** The tier of a level: 0 for none, then 1 to 3. */
    static int tier(int level) {
        int t = 0;
        for (int from : FROM) if (level >= from) t++;
        return t;
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, EntityAccessor accessor) {
        if (accessor.getEntity() instanceof LivingEntity e) {
            int t = tier(MobLevels.level(e));
            if (t > 0) data.putInt(KEY, t);
        }
    }

    @Override
    public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        int t = data == null ? 0 : data.getInt(KEY);
        if (t > 0) tooltip.add(Component.translatable("jade.relicforge.mob_level." + Math.min(3, t)).withStyle(ChatFormatting.DARK_GRAY));
    }
}
