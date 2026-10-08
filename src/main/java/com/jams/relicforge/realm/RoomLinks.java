package com.jams.relicforge.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a fold's rooms are tied to beyond where they were taken (rf142), saved with the overworld beside
 * {@link RealmSavedData}: a threshold pitched somewhere else, and doorways (doors in the world anchored
 * to a room, each with an optional door inside the room that leads back out through it). Keyed by the
 * room's {@link RealmSavedData.Realm#key()}; unfolding a room forgets its links ({@link #forget}).
 */
public final class RoomLinks extends SavedData {
    private static final String NAME = "relicforge_room_links";

    /** A spot in a dimension, with the way to face on arriving there (a 2D data value). */
    public record Spot(ResourceKey<Level> dimension, BlockPos pos, int side) {}

    /**
     * One doorway.
     *
     * @param key   stable id
     * @param room  the room it opens into (cell:slot)
     * @param door  the lower half of the door in the world, and the side its doorstep is on
     * @param inner the lower half of the door in the pocket that leads back out through it, or null
     */
    public record Doorway(String key, UUID owner, long relic, String room, String name, Spot door, @Nullable Spot inner) {
        public Doorway named(String n) {
            return new Doorway(key, owner, relic, room, n, door, inner);
        }

        public Doorway withInner(@Nullable Spot in) {
            return new Doorway(key, owner, relic, room, name, door, in);
        }
    }

    private final Map<String, Spot> pitched = new HashMap<>();
    private final Map<String, Doorway> doorways = new LinkedHashMap<>();
    /** Every door (both halves) that is a doorway's, outside or in, for the walk-through check. */
    private final Map<String, Doorway> byDoor = new HashMap<>();
    private int nextKey;

    public static RoomLinks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RoomLinks::load, RoomLinks::new, NAME);
    }

    /** Where a room's threshold was pitched, or null if it's still where the space was taken. */
    @Nullable
    public Spot pitched(String room) {
        return pitched.get(room);
    }

    public void pitch(String room, Spot at) {
        pitched.put(room, at);
        setDirty();
    }

    public List<Doorway> doorways() {
        return List.copyOf(doorways.values());
    }

    public List<Doorway> of(UUID owner, long relic) {
        return doorways.values().stream().filter(d -> d.owner().equals(owner) && d.relic() == relic).toList();
    }

    public List<Doorway> ofRoom(String room) {
        return doorways.values().stream().filter(d -> d.room().equals(room)).toList();
    }

    @Nullable
    public Doorway get(String key) {
        return doorways.get(key);
    }

    /** The doorway whose world door has a half at {@code pos}, or null. */
    @Nullable
    public Doorway outerAt(ResourceKey<Level> dimension, BlockPos pos) {
        return byDoor.get(id("o", dimension, pos));
    }

    /** The doorway whose door inside a pocket has a half at {@code pos}, or null. */
    @Nullable
    public Doorway innerAt(ResourceKey<Level> dimension, BlockPos pos) {
        return byDoor.get(id("i", dimension, pos));
    }

    public Doorway add(UUID owner, long relic, String room, Spot door) {
        Doorway d = new Doorway(String.valueOf(nextKey++), owner, relic, room, "", door, null);
        doorways.put(d.key(), d);
        reindex();
        setDirty();
        return d;
    }

    public void replace(Doorway next) {
        if (doorways.containsKey(next.key())) {
            doorways.put(next.key(), next);
            reindex();
            setDirty();
        }
    }

    public void remove(String key) {
        if (doorways.remove(key) != null) {
            reindex();
            setDirty();
        }
    }

    /** A room was unfolded: its pitched threshold and doorways go with it. */
    public void forget(String room) {
        boolean changed = pitched.remove(room) != null;
        changed |= doorways.values().removeIf(d -> d.room().equals(room));
        if (changed) {
            reindex();
            setDirty();
        }
    }

    private void reindex() {
        byDoor.clear();
        for (Doorway d : doorways.values()) {
            byDoor.put(id("o", d.door().dimension(), d.door().pos()), d);
            byDoor.put(id("o", d.door().dimension(), d.door().pos().above()), d);
            if (d.inner() != null) {
                byDoor.put(id("i", d.inner().dimension(), d.inner().pos()), d);
                byDoor.put(id("i", d.inner().dimension(), d.inner().pos().above()), d);
            }
        }
    }

    private static String id(String side, ResourceKey<Level> dimension, BlockPos pos) {
        return side + "|" + dimension.location() + "|" + pos.asLong();
    }

    // --- saving -------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag p = new CompoundTag();
        pitched.forEach((room, spot) -> p.put(room, writeSpot(spot)));
        tag.put("Pitched", p);
        ListTag list = new ListTag();
        for (Doorway d : doorways.values()) {
            CompoundTag t = new CompoundTag();
            t.putString("Key", d.key());
            t.putUUID("Owner", d.owner());
            t.putLong("Relic", d.relic());
            t.putString("Room", d.room());
            if (!d.name().isEmpty()) t.putString("Name", d.name());
            t.put("Door", writeSpot(d.door()));
            if (d.inner() != null) t.put("Inner", writeSpot(d.inner()));
            list.add(t);
        }
        tag.put("Doorways", list);
        tag.putInt("Next", nextKey);
        return tag;
    }

    public static RoomLinks load(CompoundTag tag) {
        RoomLinks l = new RoomLinks();
        CompoundTag p = tag.getCompound("Pitched");
        for (String room : p.getAllKeys()) {
            Spot s = readSpot(p.getCompound(room));
            if (s != null) l.pitched.put(room, s);
        }
        ListTag list = tag.getList("Doorways", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            Spot door = readSpot(t.getCompound("Door"));
            if (door == null || !t.hasUUID("Owner")) continue;
            Spot inner = t.contains("Inner") ? readSpot(t.getCompound("Inner")) : null;
            Doorway d = new Doorway(t.getString("Key"), t.getUUID("Owner"), t.getLong("Relic"), t.getString("Room"), t.getString("Name"), door, inner);
            l.doorways.put(d.key(), d);
        }
        l.nextKey = tag.getInt("Next");
        for (String k : l.doorways.keySet()) {
            try {
                l.nextKey = Math.max(l.nextKey, Integer.parseInt(k) + 1);
            } catch (NumberFormatException ignored) {
                // not one of ours; it keeps its key
            }
        }
        l.reindex();
        return l;
    }

    private static CompoundTag writeSpot(Spot s) {
        CompoundTag t = new CompoundTag();
        t.putString("Dim", s.dimension().location().toString());
        t.put("Pos", NbtUtils.writeBlockPos(s.pos()));
        t.putInt("Side", s.side());
        return t;
    }

    @Nullable
    private static Spot readSpot(CompoundTag t) {
        ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
        if (dim == null || !t.contains("Pos")) return null;
        return new Spot(ResourceKey.create(Registries.DIMENSION, dim), NbtUtils.readBlockPos(t.getCompound("Pos")), t.getInt("Side"));
    }
}
