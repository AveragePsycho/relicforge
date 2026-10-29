package com.jams.relicforge.season;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * The season a relic, artifact or emblem was made in, on its stack (season soft wipe, Q3 A). Nothing is stamped in
 * season 0, so worlds that never turn a season never carry the tag; an unstamped piece counts as season 0. Stackable
 * things (shards, materials) are never stamped: they'd stop stacking with their own kind.
 */
public final class SeasonStamp {
    private SeasonStamp() {}

    public static final String KEY = "RelicforgeSeason";
    /** The running server's season (0 when none is running). */
    static volatile int current;

    /** Stamps a freshly made piece with this season (RelicNbt, ArtifactNbt and EmblemNbt toStack). */
    public static ItemStack stamp(ItemStack stack) {
        if (current > 0 && !stack.isEmpty()) stack.getOrCreateTag().putInt(KEY, current);
        return stack;
    }

    public static int of(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t == null ? 0 : t.getInt(KEY);
    }
}
