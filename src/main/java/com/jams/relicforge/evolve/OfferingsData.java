package com.jams.relicforge.evolve;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Offered relics waiting to go back (overworld data, {@code relicforge_offerings}; step 8, {@link BossOfferings}): whose,
 * which altar (dimension and position), and the relic. Each lands at its owner's feet the next time they're within
 * {@link #NEAR} of that altar.
 */
public final class OfferingsData extends SavedData {
    private static final String NAME = "relicforge_offerings";
    static final double NEAR = 24;

    private record Held(UUID owner, String dim, long altar, ItemStack stack) {}

    private final List<Held> held = new ArrayList<>();

    public static OfferingsData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(OfferingsData::load, OfferingsData::new, NAME);
    }

    /** Season wipe: takes the offered relics waiting for {@code owner} that {@code goes}, and hands them back. */
    public List<ItemStack> seasonTake(UUID owner, java.util.function.Predicate<ItemStack> goes) {
        List<ItemStack> out = new ArrayList<>();
        held.removeIf(h -> h.owner().equals(owner) && goes.test(h.stack()) && out.add(h.stack()));
        if (!out.isEmpty()) setDirty();
        return out;
    }

    public boolean empty() {
        return held.isEmpty();
    }

    public void hold(UUID owner, String dim, long altar, ItemStack stack) {
        held.add(new Held(owner, dim, altar, stack.copy()));
        setDirty();
    }

    /** What waits for {@code owner} at an altar within reach of where they stand, taken out of keeping. */
    public List<ItemStack> collect(UUID owner, String dim, BlockPos at) {
        List<ItemStack> out = new ArrayList<>();
        for (Iterator<Held> it = held.iterator(); it.hasNext(); ) {
            Held h = it.next();
            if (!h.owner().equals(owner) || !h.dim().equals(dim)) continue;
            if (BlockPos.of(h.altar()).distSqr(at) > NEAR * NEAR) continue;
            out.add(h.stack());
            it.remove();
        }
        if (!out.isEmpty()) setDirty();
        return out;
    }

    public static OfferingsData load(CompoundTag tag) {
        OfferingsData d = new OfferingsData();
        for (Tag x : tag.getList("Held", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            ItemStack s = ItemStack.of(c.getCompound("Item"));
            if (!s.isEmpty() && c.hasUUID("Owner")) d.held.add(new Held(c.getUUID("Owner"), c.getString("Dim"), c.getLong("Altar"), s));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Held h : held) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Owner", h.owner());
            c.putString("Dim", h.dim());
            c.putLong("Altar", h.altar());
            c.put("Item", h.stack().save(new CompoundTag()));
            list.add(c);
        }
        tag.put("Held", list);
        return tag;
    }
}
