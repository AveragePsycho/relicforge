package com.jams.relicforge.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.client.color.item.ItemColor;
import net.minecraft.nbt.CompoundTag;

import java.util.Arrays;

/**
 * rf497: item tints worked out from NBT, remembered per stack tag. Vanilla asks an item's colour for every tinted quad
 * of every frame, and relics and artifacts read their whole genome to answer (~4% of frame time in Jams's client Spark
 * profile, more with an inventory open). Keys are the tag objects themselves (weak, by identity): a stack synced or
 * changed gets a new tag, so its colour is worked out again. Only for tints that depend on the tag alone.
 */
final class TintCache {
    private TintCache() {}

    private static final int UNSET = Integer.MIN_VALUE;

    /** {@code inner} remembered for tint layers 0 to {@code layers - 1}; other layers and untagged stacks go straight through. */
    static ItemColor of(int layers, ItemColor inner) {
        Cache<CompoundTag, int[]> cache = CacheBuilder.newBuilder().weakKeys().maximumSize(2048).build();
        return (stack, tint) -> {
            CompoundTag tag = stack.getTag();
            if (tag == null || tint < 0 || tint >= layers) return inner.getColor(stack, tint);
            int[] known = cache.getIfPresent(tag);
            if (known == null) {
                known = new int[layers];
                Arrays.fill(known, UNSET);
                cache.put(tag, known);
            }
            if (known[tint] == UNSET) known[tint] = inner.getColor(stack, tint);
            return known[tint];
        };
    }
}
