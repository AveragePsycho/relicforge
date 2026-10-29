package com.jams.relicforge.plague;

import com.jams.relicforge.core.plague.Strain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Every Contagion strain as its owner has evolved it (cornerstone 20), saved with the overworld: per owner and relic
 * seed, the strain's tiers, unspent points, how many it has taken and whether the pandemic is on ({@link Strain#encode}).
 * A relic's strain is its owner's: hand it to someone else and their plague starts from the rite's roll.
 */
public final class StrainBook extends SavedData {
    private static final String NAME = "relicforge_strains";

    private final Map<String, String> strains = new LinkedHashMap<>();

    public static StrainBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(StrainBook::load, StrainBook::new, NAME);
    }

    /** Season wipe: takes the strains {@code owner} evolved with these relics, as they save. */
    public CompoundTag seasonTake(UUID owner, java.util.Collection<Long> relics) {
        CompoundTag t = new CompoundTag();
        for (long r : relics) {
            String k = key(owner, r), v = strains.remove(k);
            if (v != null) t.putString(k, v);
        }
        if (!t.isEmpty()) setDirty();
        return t;
    }

    /** Season undo: puts back strains {@link #seasonTake} took. */
    public void seasonGive(CompoundTag t) {
        for (String k : t.getAllKeys()) strains.put(k, t.getString(k));
        if (!t.isEmpty()) setDirty();
    }

    static String key(UUID owner, long relic) {
        return owner + "/" + Long.toHexString(relic);
    }

    /** The strain, or {@code base} if it has never spread; never below what the rite gives. */
    public Strain of(UUID owner, long relic, Strain base) {
        return Strain.decode(strains.get(key(owner, relic)), base).atLeast(base);
    }

    public void put(UUID owner, long relic, Strain strain) {
        String k = key(owner, relic), v = strain.encode();
        if (v.equals(strains.get(k))) return;
        strains.put(k, v);
        setDirty();
    }

    private static StrainBook load(CompoundTag tag) {
        StrainBook b = new StrainBook();
        CompoundTag s = tag.getCompound("strains");
        for (String k : s.getAllKeys()) b.strains.put(k, s.getString(k));
        return b;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag s = new CompoundTag();
        strains.forEach(s::putString);
        tag.put("strains", s);
        return tag;
    }
}
