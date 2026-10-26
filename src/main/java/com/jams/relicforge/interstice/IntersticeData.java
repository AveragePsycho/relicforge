package com.jams.relicforge.interstice;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Interstice's saved state (overworld data, {@code relicforge_interstice}): the day each player last crossed each
 * Seam's Stitch (once per player per Seam per day), and which older End chunks the retrofit has settled. Strands
 * themselves keep nothing (rev 3).
 */
public final class IntersticeData extends SavedData {
    private static final String NAME = "relicforge_interstice";

    /** Seam id to player to the day they last crossed it. */
    private final Map<Long, Map<UUID, Long>> crossed = new HashMap<>();
    private final Set<Long> settled = new HashSet<>();
    /** Step 5: Strand blocks cut, waiting to grow back: where, what, and when. */
    public record Cut(long pos, String state, long due) {}
    private final java.util.List<Cut> cuts = new java.util.ArrayList<>();
    /** Step 5: End cities given their Splice Locker (by their start chunk), who has opened which locker, and the shulker
     *  boxes that have bitten. */
    private final Set<Long> cities = new HashSet<>(), bitten = new HashSet<>();
    private final Map<Long, Set<UUID>> opened = new HashMap<>();

    public java.util.List<Cut> cuts() {
        return cuts;
    }

    public void cut(Cut c) {
        cuts.add(c);
        setDirty();
    }

    public boolean stocked(long city) {
        return cities.contains(city);
    }

    public void stock(long city) {
        if (cities.add(city)) setDirty();
    }

    /** Whether {@code who} may open the locker at {@code pos} (and marks it opened). */
    public boolean open(long pos, UUID who) {
        boolean first = opened.computeIfAbsent(pos, k -> new HashSet<>()).add(who);
        if (first) setDirty();
        return first;
    }

    /** Whether the shulker box at {@code pos} has bitten already (and marks it). */
    public boolean bite(long pos) {
        boolean first = bitten.add(pos);
        if (first) setDirty();
        return first;
    }

    public static IntersticeData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(IntersticeData::load, IntersticeData::new, NAME);
    }

    public long lastCrossed(long seam, UUID who) {
        Map<UUID, Long> m = crossed.get(seam);
        Long d = m == null ? null : m.get(who);
        return d == null ? 0 : d;
    }

    public void cross(long seam, UUID who, long day) {
        crossed.computeIfAbsent(seam, k -> new HashMap<>()).put(who, day);
        setDirty();
    }

    /** Whether the retrofit has dealt with chunk {@code key} (ChunkPos.toLong). */
    public boolean settled(long key) {
        return settled.contains(key);
    }

    public void settle(long key) {
        if (settled.add(key)) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<Long, Map<UUID, Long>> e : crossed.entrySet()) {
            for (Map.Entry<UUID, Long> p : e.getValue().entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putLong("Seam", e.getKey());
                c.putUUID("Who", p.getKey());
                c.putLong("Day", p.getValue());
                list.add(c);
            }
        }
        tag.put("Crossed", list);
        tag.putLongArray("Settled", settled.stream().mapToLong(Long::longValue).toArray());
        ListTag cl = new ListTag();
        for (Cut c : cuts) {
            CompoundTag t = new CompoundTag();
            t.putLong("Pos", c.pos());
            t.putString("State", c.state());
            t.putLong("Due", c.due());
            cl.add(t);
        }
        tag.put("Cuts", cl);
        tag.putLongArray("Cities", cities.stream().mapToLong(Long::longValue).toArray());
        tag.putLongArray("Bitten", bitten.stream().mapToLong(Long::longValue).toArray());
        ListTag ol = new ListTag();
        for (Map.Entry<Long, Set<UUID>> e : opened.entrySet()) {
            for (UUID u : e.getValue()) {
                CompoundTag t = new CompoundTag();
                t.putLong("Pos", e.getKey());
                t.putUUID("Who", u);
                ol.add(t);
            }
        }
        tag.put("Opened", ol);
        return tag;
    }

    static IntersticeData load(CompoundTag tag) {
        IntersticeData d = new IntersticeData();
        for (Tag t : tag.getList("Crossed", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.crossed.computeIfAbsent(c.getLong("Seam"), k -> new HashMap<>()).put(c.getUUID("Who"), c.getLong("Day"));
        }
        for (long k : tag.getLongArray("Settled")) d.settled.add(k);
        for (Tag t : tag.getList("Cuts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.cuts.add(new Cut(c.getLong("Pos"), c.getString("State"), c.getLong("Due")));
        }
        for (long k : tag.getLongArray("Cities")) d.cities.add(k);
        for (long k : tag.getLongArray("Bitten")) d.bitten.add(k);
        for (Tag t : tag.getList("Opened", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            d.opened.computeIfAbsent(c.getLong("Pos"), k -> new HashSet<>()).add(c.getUUID("Who"));
        }
        return d;
    }

    /** Forgets crossings older than yesterday: they no longer bar anyone. */
    public void prune(long today) {
        boolean changed = crossed.values().removeIf(m -> {
            m.values().removeIf(day -> day < today - 1);
            return m.isEmpty();
        });
        if (changed) setDirty();
    }
}
