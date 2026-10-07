package com.jams.relicforge.realm;

import com.jams.relicforge.core.realm.RealmSpec;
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
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Every folded realm in the world (rf58), saved with the overworld: whose it is, which relic folded
 * it, which pocket cell holds it, and where in the world its threshold stands.
 */
public final class RealmSavedData extends SavedData {
    private static final String NAME = "relicforge_realms";

    /**
     * One folded realm.
     *
     * @param cell    its cell in the pocket dimension (core.realm.RealmGrid)
     * @param origin  the dimension it was taken from
     * @param anchor  the block the caster stood in when it was taken
     * @param quarter the caster's facing then (core.realm.CaptureVolume#rotate)
     * @param foldedAt game time it was folded (for the rite's cooldown)
     * @param slot    its room in the cell (rf64): 0, or further east for a fold joined onto earlier ones
     * @param name    what its owner called it on the relic's panel (rf83), "" for none
     * @param access  who besides its owner may step in (rf83): core.realm.RoomsPanel ACCESS_OWNER, _ALLIES or _ANYONE
     */
    public record Realm(UUID owner, long relic, int cell, RealmSpec spec, ResourceKey<Level> origin, BlockPos anchor, int quarter,
                        long foldedAt, int slot, String name, String access) {
        public Realm(UUID owner, long relic, int cell, RealmSpec spec, ResourceKey<Level> origin, BlockPos anchor, int quarter,
                     long foldedAt, int slot) {
            this(owner, relic, cell, spec, origin, anchor, quarter, foldedAt, slot, "", com.jams.relicforge.core.realm.RoomsPanel.ACCESS_ANYONE);
        }

        public Realm named(String n) {
            return new Realm(owner, relic, cell, spec, origin, anchor, quarter, foldedAt, slot, n, access);
        }

        public Realm withAccess(String a) {
            return new Realm(owner, relic, cell, spec, origin, anchor, quarter, foldedAt, slot, name, a);
        }

        /** Stable while it stands: its cell and room. */
        public String key() {
            return cell + ":" + slot;
        }

        /**
         * Where the threshold stands: in the floor layer under the anchor when the floor went with the
         * realm and left a hole, else at the anchor (a copy, or a space the world regrew).
         */
        public BlockPos threshold() {
            return spec.returns() ? anchor.below() : anchor;
        }
    }

    private final List<Realm> realms = new ArrayList<>();
    /** Cells given back by unfolded realms, reused lowest first. */
    private final TreeSet<Integer> free = new TreeSet<>();
    private int nextCell;
    /** owner|relic -> game time of the last fold or unfold, for the rite's cooldown. */
    private final CompoundTag lastFold = new CompoundTag();

    public static RealmSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(RealmSavedData::load, RealmSavedData::new, NAME);
    }

    public List<Realm> realms() {
        return List.copyOf(realms);
    }

    public List<Realm> of(UUID owner, long relic) {
        return realms.stream().filter(r -> r.owner().equals(owner) && r.relic() == relic).toList();
    }

    @Nullable
    public Realm inCell(int cell) {
        for (Realm r : realms) if (r.cell() == cell) return r;
        return null;
    }

    /** Every realm in a cell (more than one when folds were joined, rf64), west to east. */
    public List<Realm> allInCell(int cell) {
        return realms.stream().filter(r -> r.cell() == cell).sorted(java.util.Comparator.comparingInt(Realm::slot)).toList();
    }

    /** The realm whose room in {@code cell} is {@code slot}, or null. */
    @Nullable
    public Realm inRoom(int cell, int slot) {
        for (Realm r : realms) if (r.cell() == cell && r.slot() == slot) return r;
        return null;
    }

    /** The lowest room of a cell no realm holds. */
    public int freeSlot(int cell) {
        int slot = 0;
        while (inRoom(cell, slot) != null) slot++;
        return slot;
    }

    /** The realm whose threshold is at (or right by) a position. */
    @Nullable
    public Realm atThreshold(ResourceKey<Level> dimension, BlockPos pos) {
        for (Realm r : realms) {
            if (r.origin().equals(dimension) && r.threshold().distManhattan(pos) <= 1) return r;
        }
        return null;
    }

    public int allocate() {
        Integer cell = free.pollFirst();
        int out = cell != null ? cell : nextCell++;
        setDirty();
        return out;
    }

    public void add(Realm r) {
        realms.add(r);
        setDirty();
    }

    /** Puts {@code next} in the place of {@code old} (a rename or new access, rf83). */
    public void replace(Realm old, Realm next) {
        int i = realms.indexOf(old);
        if (i >= 0) {
            realms.set(i, next);
            setDirty();
        }
    }

    /** Forgets a realm and frees its cell once no joined room is left in it (its blocks are already gone). */
    public void remove(Realm r) {
        if (realms.remove(r)) {
            if (inCell(r.cell()) == null) free.add(r.cell());
            setDirty();
        }
    }

    public long lastFold(UUID owner, long relic) {
        String k = owner + "|" + relic;
        return lastFold.contains(k) ? lastFold.getLong(k) : Long.MIN_VALUE / 2;
    }

    public void markFold(UUID owner, long relic, long now) {
        lastFold.putLong(owner + "|" + relic, now);
        setDirty();
    }

    // --- saving -------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Realm r : realms) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Owner", r.owner());
            t.putLong("Relic", r.relic());
            t.putInt("Cell", r.cell());
            t.put("Spec", writeSpec(r.spec()));
            t.putString("Origin", r.origin().location().toString());
            t.put("Anchor", NbtUtils.writeBlockPos(r.anchor()));
            t.putInt("Quarter", r.quarter());
            t.putLong("FoldedAt", r.foldedAt());
            t.putInt("Slot", r.slot());
            if (!r.name().isEmpty()) t.putString("Name", r.name());
            t.putString("Access", r.access());
            list.add(t);
        }
        tag.put("Realms", list);
        tag.putIntArray("Free", free.stream().mapToInt(Integer::intValue).toArray());
        tag.putInt("Next", nextCell);
        tag.put("LastFold", lastFold.copy());
        return tag;
    }

    public static RealmSavedData load(CompoundTag tag) {
        RealmSavedData d = new RealmSavedData();
        ListTag list = tag.getList("Realms", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            ResourceLocation origin = ResourceLocation.tryParse(t.getString("Origin"));
            if (origin == null || !t.hasUUID("Owner")) continue;
            d.realms.add(new Realm(t.getUUID("Owner"), t.getLong("Relic"), t.getInt("Cell"), readSpec(t.getCompound("Spec")),
                    ResourceKey.create(Registries.DIMENSION, origin), NbtUtils.readBlockPos(t.getCompound("Anchor")),
                    t.getInt("Quarter"), t.getLong("FoldedAt"), t.getInt("Slot"), t.getString("Name"),
                    // Rooms saved before rf83 let anyone in, up to the guest limit.
                    com.jams.relicforge.core.realm.RoomsPanel.access(t.getString("Access"))));
        }
        for (int c : tag.getIntArray("Free")) d.free.add(c);
        d.nextCell = tag.getInt("Next");
        // A realm's cell is never handed out again while it stands, whatever the counters say.
        for (Realm r : d.realms) {
            d.free.remove(r.cell());
            d.nextCell = Math.max(d.nextCell, r.cell() + 1);
        }
        d.lastFold.merge(tag.getCompound("LastFold"));
        return d;
    }

    private static CompoundTag writeSpec(RealmSpec s) {
        CompoundTag t = new CompoundTag();
        t.putInt("Width", s.width());
        t.putInt("Height", s.height());
        t.putInt("Depth", s.depth());
        t.putString("Shape", s.shape());
        t.putInt("Rooms", s.rooms());
        t.putInt("Guests", s.guests());
        t.putString("Entry", s.entry());
        t.putDouble("Sanctuary", s.sanctuary());
        t.putInt("Cooldown", s.cooldownSeconds());
        t.putString("Capture", s.capture());
        t.putBoolean("Joined", s.joined());
        t.putBoolean("Regrow", s.regrow());
        return t;
    }

    private static RealmSpec readSpec(CompoundTag t) {
        return new RealmSpec(t.getInt("Width"), t.getInt("Height"), t.getInt("Depth"), t.getString("Shape"), t.getInt("Rooms"),
                t.getInt("Guests"), t.getString("Entry"), t.getDouble("Sanctuary"), t.getInt("Cooldown"), t.getString("Capture"),
                // Realms saved before rf64 never regrew: their spaces are still out of the world, waiting to go back.
                t.getBoolean("Joined"), t.getBoolean("Regrow"));
    }
}
