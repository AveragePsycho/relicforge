package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.works.Estates;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Every player's Demesne (rf412): which square it has, its land, how far it's grown and its sky. Kept with the Overworld. */
public final class DemesneData extends SavedData {
    private static final String NAME = "relicforge_demesnes";

    /** One player's estate. */
    public static final class Estate {
        public final UUID owner;
        public final int index;
        public final long seed;
        public Estates.Land land = Estates.Land.MEADOW;
        /** Chunks it has paid for, and of those how many are grown so far (the rest wait their turn). */
        public int chunks = 1, built;
        /** Its land is being regrown: each chunk is cleared to the sky as it's grown again. */
        public boolean clearing;
        /** Mana saved toward its next chunk (or a regrowing). */
        public double fund;
        /** A regrowing paid for and waiting to start, onto this land (null: none asked). */
        public Estates.Land regrow;
        /** Its sky: "follow" the world's, or a fixed time and weather. */
        public String time = "follow", weather = "follow";

        Estate(UUID owner, int index, long seed) {
            this.owner = owner;
            this.index = index;
            this.seed = seed;
        }

        /** Its middle chunk: {x, z}. */
        public int[] centre() {
            return Estates.centre(index);
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Owner", owner);
            t.putInt("Index", index);
            t.putLong("Seed", seed);
            t.putString("Land", land.id);
            t.putInt("Chunks", chunks);
            t.putInt("Built", built);
            t.putBoolean("Clearing", clearing);
            t.putDouble("Fund", fund);
            if (regrow != null) t.putString("Regrow", regrow.id);
            t.putString("Time", time);
            t.putString("Weather", weather);
            return t;
        }

        static Estate load(CompoundTag t) {
            Estate e = new Estate(t.getUUID("Owner"), t.getInt("Index"), t.getLong("Seed"));
            e.land = Estates.Land.byId(t.getString("Land"));
            e.chunks = Math.max(1, Math.min(Estates.MOST, t.getInt("Chunks")));
            e.built = Math.max(0, Math.min(e.chunks, t.getInt("Built")));
            e.clearing = t.getBoolean("Clearing");
            e.fund = t.getDouble("Fund");
            e.regrow = t.contains("Regrow") ? Estates.Land.byId(t.getString("Regrow")) : null;
            e.time = t.contains("Time") ? t.getString("Time") : "follow";
            e.weather = t.contains("Weather") ? t.getString("Weather") : "follow";
            return e;
        }
    }

    private final Map<UUID, Estate> byOwner = new LinkedHashMap<>();
    private final Map<Integer, Estate> byIndex = new HashMap<>();
    private int next;

    public static DemesneData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(DemesneData::load, DemesneData::new, NAME);
    }

    public Estate of(UUID owner) {
        return byOwner.get(owner);
    }

    public Estate at(int index) {
        return index < 0 ? null : byIndex.get(index);
    }

    public Collection<Estate> all() {
        return byOwner.values();
    }

    /** A new estate for {@code owner} on the next free square. */
    public Estate claim(UUID owner, long worldSeed) {
        Estate e = byOwner.get(owner);
        if (e != null) return e;
        int index = next++;
        e = new Estate(owner, index, worldSeed ^ owner.getMostSignificantBits() ^ (owner.getLeastSignificantBits() * 31) ^ index);
        byOwner.put(owner, e);
        byIndex.put(index, e);
        setDirty();
        return e;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Estate e : byOwner.values()) list.add(e.save());
        tag.put("Estates", list);
        tag.putInt("Next", next);
        return tag;
    }

    public static DemesneData load(CompoundTag tag) {
        DemesneData d = new DemesneData();
        for (Tag t : tag.getList("Estates", Tag.TAG_COMPOUND)) {
            Estate e = Estate.load((CompoundTag) t);
            d.byOwner.put(e.owner, e);
            d.byIndex.put(e.index, e);
        }
        d.next = Math.max(tag.getInt("Next"), d.byIndex.keySet().stream().mapToInt(i -> i + 1).max().orElse(0));
        return d;
    }
}
