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
    /** Chunks a Main should cross but was left out of (something in the way); and chunks whose neighbours' cut ends are sealed. */
    private final LongSet leftOut = new LongOpenHashSet(), capped = new LongOpenHashSet();

    /** Step 2: a Main's pressure held up (a Valve Hall's master wheel): until when, by Main. */
    private final Map<Long, Long> floors = new HashMap<>();
    /** Step 2: each Valve Hall someone has touched, by its Main's id. */
    private final Map<Long, Hall> halls = new HashMap<>();

    /** A Valve Hall's state: its valve wheels, when it was opened, and who has opened their Plant Cache. */
    public static final class Hall {
        /** Bit i: wheel i open. */
        public int open;
        /** When the seal opened (game time), or -1 shut. */
        public long solvedAt = -1;
        /** The last turn of any wheel in it (game time). */
        public long lastTurn = Long.MIN_VALUE / 2;
        public final java.util.Set<java.util.UUID> opened = new java.util.HashSet<>();
    }

    /** A Valve Hall's state (made on first touch); call {@link #setDirty} after changing it. */
    public Hall hall(long id) {
        return halls.computeIfAbsent(id, k -> new Hall());
    }

    /** The halls anyone has touched (the ticker reseals them). */
    public Map<Long, Hall> halls() {
        return halls;
    }

    /** Until when a Main's pressure is held up (0: it isn't). */
    public long floorUntil(long edge) {
        return floors.getOrDefault(edge, 0L);
    }

    /** Holds a Main's pressure at {@link #HELD} or more until {@code until}. */
    public void hold(long edge, long until) {
        floors.put(edge, until);
        setDirty();
    }

    private double held(long edge, long now, double p) {
        p = now < floorUntil(edge) ? Math.max(p, HELD) : p;
        return com.jams.relicforge.core.plenum.Roots.plated(p, plated.containsKey(edge));
    }

    /** Step 3: Mains a Nether Hive has plated (the Blight drinks their pressure), by the Hive that plated them. */
    private final Map<Long, Long> plated = new HashMap<>();

    public boolean plated(long edge) {
        return plated.containsKey(edge);
    }

    public void plate(long edge, long hive) {
        if (!Long.valueOf(hive).equals(plated.put(edge, hive))) setDirty();
    }

    /** A Hive's plating comes away: its Mains climb again from where the Blight held them. */
    public void unplate(long hive) {
        if (plated.values().removeIf(h -> h == hive)) setDirty();
    }

    /** Step 2: a Main that has blown keeps quiet (no Blowdown) until when, by Main. */
    private final Map<Long, Long> quiet = new HashMap<>();

    public long quietUntil(long edge) {
        return quiet.getOrDefault(edge, 0L);
    }

    public void quiet(long edge, long until) {
        quiet.put(edge, until);
        setDirty();
    }

    /**
     * Starts keeping a Main a player has come near (until then it sits at its starting pressure; from now it regrows,
     * and an untapped Main climbs towards bursting).
     */
    public void track(long seed, long edge, long now) {
        if (mains.containsKey(edge)) return;
        main(seed, edge, now);
        setDirty();
    }

    /** Since when a Main's pressure has stood at {@code at} or more (game time), or -1 if it's below. */
    public long aboveSince(long seed, long edge, long now, double at) {
        Main m = mains.get(edge);
        if (m == null) return -1;
        double p = regrown(m.pressure, Math.max(0, now - m.at));
        if (p < at) return -1;
        return m.pressure >= at ? m.at : m.at + (long) Math.ceil((at - m.pressure) / (Pressure.REGROW_PER_TICK * boost));
    }

    /**
     * How fast pressure regrows, times: 2 once the Archivist is cured (design 5.5, the Mains run clean), set by
     * {@link MainsTicker} each look. Not saved: it follows the finale's state.
     */
    static volatile double boost = 1;
    /** How fast Mains regrow after the cure. */
    public static final double CURED_BOOST = 2;

    private static double regrown(double p, long ticks) {
        return Pressure.regrown(p, (long) (ticks * boost));
    }

        /** What a master wheel holds a Main's pressure at. */
    public static final double HELD = 60;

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
            m.pressure = regrown(m.pressure, now - m.at);
            m.at = now;
        }
        m.pressure = held(edge, now, m.pressure);
        return m;
    }

    /** A Main's pressure now. */
    public double pressure(long seed, long edge, long now) {
        Main m = mains.get(edge);
        if (m == null) return held(edge, now, Pressure.initial(seed, edge));
        return held(edge, now, regrown(m.pressure, Math.max(0, now - m.at)));
    }

    /** Sets a Main's pressure now (a Blowdown let it all out). */
    public void set(long seed, long edge, long now, double pressure) {
        Main m = main(seed, edge, now);
        m.pressure = Math.max(0, Math.min(Pressure.FULL, pressure));
        setDirty();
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

    public boolean leftOut(long chunk) {
        return leftOut.contains(chunk);
    }

    public void leaveOut(long chunk) {
        if (leftOut.add(chunk)) setDirty();
    }

    public boolean capped(long chunk) {
        return capped.contains(chunk);
    }

    public void cap(long chunk) {
        if (capped.add(chunk)) setDirty();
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
        CompoundTag pl = new CompoundTag();
        plated.forEach((edge, hive) -> pl.putLong(Long.toString(edge), hive));
        tag.put("plated", pl);
        tag.put("leftOut", new LongArrayTag(leftOut.toLongArray()));
        tag.put("capped", new LongArrayTag(capped.toLongArray()));
        CompoundTag fl = new CompoundTag();
        floors.forEach((edge, until) -> fl.putLong(Long.toString(edge), until));
        tag.put("floors", fl);
        CompoundTag qu = new CompoundTag();
        quiet.forEach((edge, until) -> qu.putLong(Long.toString(edge), until));
        tag.put("quiet", qu);
        ListTag hl = new ListTag();
        halls.forEach((id, h) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("id", id);
            t.putInt("open", h.open);
            t.putLong("solvedAt", h.solvedAt);
            ListTag who = new ListTag();
            for (java.util.UUID u : h.opened) who.add(net.minecraft.nbt.NbtUtils.createUUID(u));
            t.put("opened", who);
            hl.add(t);
        });
        tag.put("halls", hl);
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
        CompoundTag pl = tag.getCompound("plated");
        for (String k : pl.getAllKeys()) {
            try {
                d.plated.put(Long.parseLong(k), pl.getLong(k));
            } catch (NumberFormatException ignored) {
            }
        }
        for (long l : tag.getLongArray("leftOut")) d.leftOut.add(l);
        for (long l : tag.getLongArray("capped")) d.capped.add(l);
        CompoundTag fl = tag.getCompound("floors");
        for (String k : fl.getAllKeys()) {
            try {
                d.floors.put(Long.parseLong(k), fl.getLong(k));
            } catch (NumberFormatException ignored) {
            }
        }
        CompoundTag qu = tag.getCompound("quiet");
        for (String k : qu.getAllKeys()) {
            try {
                d.quiet.put(Long.parseLong(k), qu.getLong(k));
            } catch (NumberFormatException ignored) {
            }
        }
        for (Tag t : tag.getList("halls", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Hall h = new Hall();
            h.open = c.getInt("open");
            h.solvedAt = c.getLong("solvedAt");
            for (Tag u : c.getList("opened", Tag.TAG_INT_ARRAY)) h.opened.add(net.minecraft.nbt.NbtUtils.loadUUID(u));
            d.halls.put(c.getLong("id"), h);
        }
        return d;
    }
}
