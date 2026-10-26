package com.jams.relicforge.plenum;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.plenum.Pressure;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * The Mains' saved state, kept on the Nether (design 3.2): each Main's pressure, which every player on the server shares
 * (a Main nobody has touched sits at its starting pressure, so only touched Mains are stored), and the chunks the
 * retrofit has settled.
 */
public final class MainsData extends SavedData {
    private static final String NAME = RelicForge.MODID + "_plenum_mains";

    /** A Main someone has drawn on: its pressure as of {@code at} (game time). */
    private static final class Main {
        double pressure;
        long at;
    }

    private final Map<Long, Main> mains = new HashMap<>();
    private final LongSet settled = new LongOpenHashSet();

    public static MainsData of(ServerLevel nether) {
        return nether.getDataStorage().computeIfAbsent(MainsData::load, MainsData::new, NAME);
    }

    private Main main(long seed, long edge, long now) {
        Main m = mains.get(edge);
        if (m == null) {
            m = new Main();
            m.pressure = Pressure.initial(seed, edge);
            m.at = now;
            mains.put(edge, m);
        } else if (now > m.at) {
            m.pressure = Pressure.regrown(m.pressure, now - m.at);
            m.at = now;
        }
        return m;
    }

    /** A Main's pressure now. */
    public double pressure(long seed, long edge, long now) {
        Main m = mains.get(edge);
        if (m == null) return Pressure.initial(seed, edge);
        return Pressure.regrown(m.pressure, Math.max(0, now - m.at));
    }

    /** Draws up to {@code want} Mana off a Main; returns what came. */
    public double draw(long seed, long edge, long now, double want) {
        if (want <= 0) return 0;
        Main m = main(seed, edge, now);
        // Pressure can't go below empty: what's there is all that comes.
        double most = m.pressure / Pressure.PER_MANA;
        double got = Math.min(want, most);
        m.pressure = Pressure.drawn(m.pressure, got);
        setDirty();
        return got;
    }

    public boolean settled(long chunk) {
        return settled.contains(chunk);
    }

    public void settle(long chunk) {
        if (settled.add(chunk)) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        mains.forEach((edge, m) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("edge", edge);
            t.putDouble("pressure", m.pressure);
            t.putLong("at", m.at);
            list.add(t);
        });
        tag.put("mains", list);
        tag.put("settled", new LongArrayTag(settled.toLongArray()));
        return tag;
    }

    private static MainsData load(CompoundTag tag) {
        MainsData d = new MainsData();
        for (Tag t : tag.getList("mains", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Main m = new Main();
            m.pressure = c.getDouble("pressure");
            m.at = c.getLong("at");
            d.mains.put(c.getLong("edge"), m);
        }
        for (long l : tag.getLongArray("settled")) d.settled.add(l);
        return d;
    }
}
