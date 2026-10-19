package com.jams.relicforge.grove;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every Grove plant standing in the world, saved with the overworld: whose it is, which relic grew it, where it
 * stands, and which one is the relic's World Tree. The plants themselves are entities saved with their chunks; this is
 * the roll call that lets a relic count its plants anywhere, wither the oldest even when it's far away (a plant that
 * loads and finds itself struck off goes), and find its tree for the root road.
 */
public final class GroveSavedData extends SavedData {
    private static final String NAME = "relicforge_groves";

    public record Plant(UUID id, UUID owner, long relic, ResourceKey<Level> dimension, Vec3 pos, long planted, boolean tree, String species,
                        String graft) {}

    private final Map<String, List<Plant>> byRelic = new LinkedHashMap<>();
    private final Map<UUID, Plant> byId = new LinkedHashMap<>();
    /** Play time each relic has been away from its keeper (GroveKeeping), by owner|relic. */
    private final Map<String, Long> away = new LinkedHashMap<>();

    public static GroveSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(GroveSavedData::load, GroveSavedData::new, NAME);
    }

    private static String key(UUID owner, long relic) {
        return owner + "|" + relic;
    }

    public boolean has(UUID plant) {
        return byId.containsKey(plant);
    }

    @Nullable
    public Plant plant(UUID id) {
        return byId.get(id);
    }

    /** A relic's plants (its tree among them), oldest first. */
    public List<Plant> of(UUID owner, long relic) {
        return List.copyOf(byRelic.getOrDefault(key(owner, relic), List.of()));
    }

    @Nullable
    public Plant tree(UUID owner, long relic) {
        for (Plant p : byRelic.getOrDefault(key(owner, relic), List.of())) if (p.tree()) return p;
        return null;
    }

    /**
     * Records a new plant; past {@code most} plants (the tree aside) the oldest are struck off.
     *
     * @return the ids struck off, for the caller to wither if they're loaded
     */
    public List<UUID> add(Plant plant, int most) {
        List<Plant> list = byRelic.computeIfAbsent(key(plant.owner(), plant.relic()), k -> new ArrayList<>());
        list.add(plant);
        byId.put(plant.id(), plant);
        List<UUID> gone = new ArrayList<>();
        int count = 0;
        for (Plant p : list) if (!p.tree()) count++;
        for (Plant p : List.copyOf(list)) {
            if (count <= most) break;
            if (p.tree() || p.id().equals(plant.id())) continue;
            list.remove(p);
            byId.remove(p.id());
            gone.add(p.id());
            count--;
        }
        setDirty();
        return gone;
    }

    /** The relics {@code owner} has plants of. */
    public List<Long> relics(UUID owner) {
        List<Long> out = new ArrayList<>();
        String head = owner + "|";
        for (String k : byRelic.keySet()) if (k.startsWith(head)) out.add(Long.parseLong(k.substring(head.length())));
        return out;
    }

    /** The relic is on its keeper again: its away time starts over. */
    public void seen(UUID owner, long relic) {
        if (away.remove(key(owner, relic)) != null) setDirty();
    }

    /** Adds {@code ticks} of play to the relic's time away; returns the total. */
    public long away(UUID owner, long relic, long ticks) {
        setDirty();
        return away.merge(key(owner, relic), ticks, Long::sum);
    }

    /** Forgets the relic's away time (its plants are gone). */
    public void forget(UUID owner, long relic) {
        if (away.remove(key(owner, relic)) != null) setDirty();
    }

    public void remove(UUID id) {
        Plant p = byId.remove(id);
        if (p == null) return;
        List<Plant> list = byRelic.get(key(p.owner(), p.relic()));
        if (list != null) {
            list.removeIf(q -> q.id().equals(id));
            if (list.isEmpty()) {
                byRelic.remove(key(p.owner(), p.relic()));
                away.remove(key(p.owner(), p.relic()));
            }
        }
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Plant p : byId.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", p.id());
            t.putUUID("Owner", p.owner());
            t.putLong("Relic", p.relic());
            t.putString("Dim", p.dimension().location().toString());
            t.putDouble("X", p.pos().x);
            t.putDouble("Y", p.pos().y);
            t.putDouble("Z", p.pos().z);
            t.putLong("Planted", p.planted());
            t.putBoolean("Tree", p.tree());
            t.putString("Species", p.species());
            t.putString("Graft", p.graft());
            list.add(t);
        }
        tag.put("Plants", list);
        CompoundTag gone = new CompoundTag();
        away.forEach(gone::putLong);
        tag.put("Away", gone);
        return tag;
    }

    static GroveSavedData load(CompoundTag tag) {
        GroveSavedData d = new GroveSavedData();
        for (Tag raw : tag.getList("Plants", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            if (dim == null || !t.hasUUID("Id") || !t.hasUUID("Owner")) continue;
            Plant p = new Plant(t.getUUID("Id"), t.getUUID("Owner"), t.getLong("Relic"), ResourceKey.create(Registries.DIMENSION, dim),
                    new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")), t.getLong("Planted"), t.getBoolean("Tree"),
                    t.getString("Species"), t.getString("Graft"));
            d.byRelic.computeIfAbsent(key(p.owner(), p.relic()), k -> new ArrayList<>()).add(p);
            d.byId.put(p.id(), p);
        }
        CompoundTag gone = tag.getCompound("Away");
        for (String k : gone.getAllKeys()) if (d.byRelic.containsKey(k)) d.away.put(k, gone.getLong(k));
        return d;
    }
}
