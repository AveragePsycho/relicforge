package com.jams.relicforge.horde;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.horde.CityField;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * A level's Bloom city counts (core rules "Hordes in the world": a city's crowd is a count): per 32-block city cell its
 * count, the base it grows back to and how sheltered it is. While a city horde runs, saving reads the live field and
 * counts its walking bodies back into the cells they stand in, so a restart loses and copies nothing (the real Bloomed
 * near players save with their chunks, as any mob does). A season turn starts it over.
 */
public final class CityHordeData extends SavedData {
    static final String NAME = RelicForge.MODID + "_city_horde";

    long[] keys = new long[0];
    int[] counts = new int[0], base = new int[0];
    float[] shelter = new float[0];
    /** The live field to save from, while one runs. */
    HordeService.Instance live;

    public static CityHordeData of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(CityHordeData::load, CityHordeData::new, NAME);
    }

    /** The saved counts into a fresh field. */
    void into(CityField f) {
        f.load(keys, counts, shelter, base);
    }

    /** Takes the live field's numbers now (agents counted back into their cells) and marks the file for saving. */
    void capture(HordeService.Instance in) {
        CityField f = in.city();
        keys = f.saveKeys();
        counts = f.saveCounts();
        base = f.saveBase();
        shelter = f.saveShelter();
        var h = in.director.horde;
        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap at0 = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap(keys.length);
        at0.defaultReturnValue(-1);
        for (int j = 0; j < keys.length; j++) at0.put(keys[j], j);
        for (int i = 0; i < h.size(); i++) {
            long k = CityField.keyAt(h.x(i), h.z(i));
            int at = at0.get(k);
            if (at < 0) at = nearest(k);
            if (at >= 0) counts[at]++;
        }
        for (var m : in.director.marches()) {
            long k = CityField.keyAt(m.x, m.z);
            int at = at0.get(k);
            if (at < 0) at = nearest(k);
            if (at >= 0) counts[at] += m.count;
        }
        setDirty();
    }

    private int nearest(long k) {
        int best = -1;
        long bd = Long.MAX_VALUE;
        for (int j = 0; j < keys.length; j++) {
            long dx = CityField.cellX(keys[j]) - CityField.cellX(k), dz = CityField.cellZ(keys[j]) - CityField.cellZ(k);
            if (dx * dx + dz * dz < bd) { bd = dx * dx + dz * dz; best = j; }
        }
        return best;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        if (live != null && !live.stopped) capture(live);
        ListTag cells = new ListTag();
        for (int i = 0; i < keys.length; i++) {
            CompoundTag c = new CompoundTag();
            c.putLong("k", keys[i]);
            c.putInt("n", counts[i]);
            c.putInt("b", i < base.length ? base[i] : 0);
            c.putFloat("s", i < shelter.length ? shelter[i] : 0);
            cells.add(c);
        }
        tag.put("cells", cells);
        return tag;
    }

    static CityHordeData load(CompoundTag tag) {
        CityHordeData d = new CityHordeData();
        ListTag cells = tag.getList("cells", Tag.TAG_COMPOUND);
        int n = cells.size();
        d.keys = new long[n];
        d.counts = new int[n];
        d.base = new int[n];
        d.shelter = new float[n];
        for (int i = 0; i < n; i++) {
            CompoundTag c = cells.getCompound(i);
            d.keys[i] = c.getLong("k");
            d.counts[i] = c.getInt("n");
            d.base[i] = c.getInt("b");
            d.shelter[i] = c.getFloat("s");
        }
        return d;
    }

    /** A new season: every level's city counts start over (the cities fill again as players find them). */
    public static void seasonReset(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            HordeService.Instance in = HordeService.get(level);
            if (in != null && in.cityMode) HordeService.stop(level);
            CityHordeData d = of(level);
            d.live = null;
            d.keys = new long[0];
            d.counts = new int[0];
            d.base = new int[0];
            d.shelter = new float[0];
            d.setDirty();
        }
    }
}
