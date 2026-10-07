package com.jams.relicforge.rite;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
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
 * Every waygate checkpoint in the world (rf118), saved with the overworld: whose it is, which relic
 * keeps it, where it stands and which way it faces, and (Mythic) where its permanent portal leads.
 * Beside them, per relic, what its portals need to work with nobody holding it: who may pass, whether
 * they cross dimensions, the slingshot and waystation motifs, its colours, and which checkpoint
 * sneak-cast opens to.
 */
public final class WaygateSavedData extends SavedData {
    private static final String NAME = "relicforge_waygates";

    /**
     * One checkpoint.
     *
     * @param key    stable id, unique per relic
     * @param pos    its floor (a gate's mouth stands on it)
     * @param yaw    the way it faces (the way its owner looked when they set it): walkers come out that way
     * @param target the key of the checkpoint its portal leads to, "" for none
     */
    public record Checkpoint(UUID owner, long relic, String key, String name, ResourceKey<Level> dimension, Vec3 pos, float yaw,
                             String target) {
        public Checkpoint named(String n) {
            return new Checkpoint(owner, relic, key, n, dimension, pos, yaw, target);
        }

        public Checkpoint leading(String t) {
            return new Checkpoint(owner, relic, key, name, dimension, pos, yaw, t);
        }

        public Checkpoint moved(ResourceKey<Level> d, Vec3 p, float y) {
            return new Checkpoint(owner, relic, key, name, d, p, y, target);
        }

        public Vec3 facing() {
            double r = Math.toRadians(yaw);
            return new Vec3(-Math.sin(r), 0, Math.cos(r));
        }
    }

    /** A relic's gate settings, as of the last time its owner used it. */
    public record Keeper(UUID owner, long relic, String home, String passage, boolean far, double fling, int rest, int rarity,
                         String delivery, List<String> elements) {
        public Keeper {
            elements = List.copyOf(elements);
        }

        public Keeper homed(String h) {
            return new Keeper(owner, relic, h, passage, far, fling, rest, rarity, delivery, elements);
        }
    }

    private final List<Checkpoint> checkpoints = new ArrayList<>();
    private final Map<String, Keeper> keepers = new LinkedHashMap<>();
    private int next;

    public static WaygateSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WaygateSavedData::load, WaygateSavedData::new, NAME);
    }

    private static String id(UUID owner, long relic) {
        return owner + "|" + relic;
    }

    public List<Checkpoint> all() {
        return List.copyOf(checkpoints);
    }

    /** A relic's checkpoints in the order they were set. */
    public List<Checkpoint> of(UUID owner, long relic) {
        return checkpoints.stream().filter(c -> c.owner().equals(owner) && c.relic() == relic).toList();
    }

    @Nullable
    public Checkpoint get(UUID owner, long relic, String key) {
        for (Checkpoint c : checkpoints) if (c.owner().equals(owner) && c.relic() == relic && c.key().equals(key)) return c;
        return null;
    }

    @Nullable
    public Keeper keeper(UUID owner, long relic) {
        return keepers.get(id(owner, relic));
    }

    public void keep(Keeper k) {
        if (!k.equals(keepers.get(id(k.owner(), k.relic())))) {
            keepers.put(id(k.owner(), k.relic()), k);
            setDirty();
        }
    }

    /** A new checkpoint for this relic (its key is new). */
    public Checkpoint add(UUID owner, long relic, ResourceKey<Level> dimension, Vec3 pos, float yaw) {
        Checkpoint c = new Checkpoint(owner, relic, "c" + (next++), "", dimension, pos, yaw, "");
        checkpoints.add(c);
        setDirty();
        return c;
    }

    public void replace(Checkpoint old, Checkpoint next) {
        int i = checkpoints.indexOf(old);
        if (i >= 0) {
            checkpoints.set(i, next);
            setDirty();
        }
    }

    /** Removes a checkpoint, and every portal of its relic that led to it. */
    public void remove(Checkpoint c) {
        if (!checkpoints.remove(c)) return;
        for (int i = 0; i < checkpoints.size(); i++) {
            Checkpoint o = checkpoints.get(i);
            if (o.owner().equals(c.owner()) && o.relic() == c.relic() && o.target().equals(c.key())) checkpoints.set(i, o.leading(""));
        }
        setDirty();
    }

    // --- saving -------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Checkpoint c : checkpoints) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Owner", c.owner());
            t.putLong("Relic", c.relic());
            t.putString("Key", c.key());
            if (!c.name().isEmpty()) t.putString("Name", c.name());
            t.putString("Dim", c.dimension().location().toString());
            t.putDouble("X", c.pos().x);
            t.putDouble("Y", c.pos().y);
            t.putDouble("Z", c.pos().z);
            t.putFloat("Yaw", c.yaw());
            if (!c.target().isEmpty()) t.putString("Target", c.target());
            list.add(t);
        }
        tag.put("Checkpoints", list);
        ListTag ks = new ListTag();
        for (Keeper k : keepers.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Owner", k.owner());
            t.putLong("Relic", k.relic());
            t.putString("Home", k.home());
            t.putString("Passage", k.passage());
            t.putBoolean("Far", k.far());
            t.putDouble("Fling", k.fling());
            t.putInt("Rest", k.rest());
            t.putInt("Rarity", k.rarity());
            t.putString("Delivery", k.delivery());
            ListTag els = new ListTag();
            for (String e : k.elements()) els.add(StringTag.valueOf(e));
            t.put("Elements", els);
            ks.add(t);
        }
        tag.put("Keepers", ks);
        tag.putInt("Next", next);
        return tag;
    }

    public static WaygateSavedData load(CompoundTag tag) {
        WaygateSavedData d = new WaygateSavedData();
        ListTag list = tag.getList("Checkpoints", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
            if (dim == null || !t.hasUUID("Owner")) continue;
            d.checkpoints.add(new Checkpoint(t.getUUID("Owner"), t.getLong("Relic"), t.getString("Key"), t.getString("Name"),
                    ResourceKey.create(Registries.DIMENSION, dim), new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")),
                    t.getFloat("Yaw"), t.getString("Target")));
        }
        ListTag ks = tag.getList("Keepers", Tag.TAG_COMPOUND);
        for (int i = 0; i < ks.size(); i++) {
            CompoundTag t = ks.getCompound(i);
            if (!t.hasUUID("Owner")) continue;
            List<String> els = new ArrayList<>();
            ListTag et = t.getList("Elements", Tag.TAG_STRING);
            for (int j = 0; j < et.size(); j++) els.add(et.getString(j));
            Keeper k = new Keeper(t.getUUID("Owner"), t.getLong("Relic"), t.getString("Home"), t.getString("Passage"), t.getBoolean("Far"),
                    t.getDouble("Fling"), t.getInt("Rest"), t.getInt("Rarity"), t.getString("Delivery"), els);
            d.keepers.put(id(k.owner(), k.relic()), k);
        }
        d.next = tag.getInt("Next");
        // A key is never handed out twice, whatever the counter says.
        for (Checkpoint c : d.checkpoints) {
            try {
                d.next = Math.max(d.next, Integer.parseInt(c.key().substring(1)) + 1);
            } catch (RuntimeException ignored) {
                // a key from elsewhere: leave the counter be
            }
        }
        return d;
    }
}
