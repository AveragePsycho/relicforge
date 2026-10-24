package com.jams.relicforge.atlas;

import com.jams.relicforge.core.atlas.AtlasSpec;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * Which regions each Atlas relic has charted (cornerstone 24), by relic seed and dimension: a region is a
 * {@link AtlasSpec#REGION}-block square. Kept with the world rather than on the relic's stack (there can be
 * thousands, and a stack is sent to the client every time it changes); the stack keeps only the count.
 */
public final class AtlasCharts extends SavedData {
    static final String NAME = "relicforge_atlas";
    /** A relic charts at most this many regions in all (about 1,700 km² of world). */
    static final int MAX = 20_000;

    private final Map<Long, Map<String, LongOpenHashSet>> charts = new HashMap<>();

    public static AtlasCharts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(AtlasCharts::load, AtlasCharts::new, NAME);
    }

    static long key(int rx, int rz) {
        return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
    }

    public static int region(double coord) {
        return (int) Math.floor(coord / AtlasSpec.REGION);
    }

    /** Charts the region round {@code x, z} for the relic: whether it was new. */
    boolean chart(long seed, String dim, double x, double z) {
        if (count(seed) >= MAX) return false;
        boolean added = charts.computeIfAbsent(seed, k -> new HashMap<>()).computeIfAbsent(dim, k -> new LongOpenHashSet())
                .add(key(region(x), region(z)));
        if (added) setDirty();
        return added;
    }

    boolean charted(long seed, String dim, int rx, int rz) {
        Map<String, LongOpenHashSet> by = charts.get(seed);
        LongOpenHashSet set = by == null ? null : by.get(dim);
        return set != null && set.contains(key(rx, rz));
    }

    int count(long seed) {
        Map<String, LongOpenHashSet> by = charts.get(seed);
        if (by == null) return 0;
        int n = 0;
        for (LongOpenHashSet s : by.values()) n += s.size();
        return n;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        charts.forEach((seed, dims) -> {
            CompoundTag d = new CompoundTag();
            dims.forEach((dim, cells) -> d.putLongArray(dim, cells.toLongArray()));
            all.put(Long.toString(seed), d);
        });
        tag.put("Charts", all);
        return tag;
    }

    public static AtlasCharts load(CompoundTag tag) {
        AtlasCharts out = new AtlasCharts();
        CompoundTag all = tag.getCompound("Charts");
        for (String seed : all.getAllKeys()) {
            long s;
            try {
                s = Long.parseLong(seed);
            } catch (NumberFormatException e) {
                continue;
            }
            CompoundTag d = all.getCompound(seed);
            Map<String, LongOpenHashSet> dims = new HashMap<>();
            for (String dim : d.getAllKeys()) dims.put(dim, new LongOpenHashSet(d.getLongArray(dim)));
            out.charts.put(s, dims);
        }
        return out;
    }
}
