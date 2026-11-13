package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Casting Forge: the kiln's controller. It holds the kiln's store of molten metal ({@link #kiln}). The slots are
 * only what a Hearth from before rf767 still held when it became one; using the forge hands them back ({@link #giveBack}).
 */
public class RelicForgeBlockEntity extends BlockEntity {
    /** The old Hearth's ten inputs and its output. */
    public static final int SLOTS = 11;

    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };

    public RelicForgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RELIC_FORGE.get(), pos, state);
    }

    // --- loaded charges in safekeeping (a crash mid-cast) -------------------------------------------------------

    /** One smith's loaded charge: the items taken off the shelves and the metal drawn molten from the store. */
    private record Kept(List<ItemStack> items, java.util.Map<String, Integer> molten, java.util.Map<String, String> icons) {}

    private final java.util.Map<java.util.UUID, Kept> kept = new java.util.LinkedHashMap<>();
    /** Set when the forge is read from disk: whatever is kept then belongs to casts that no longer exist. */
    private boolean stale;

    /** A cast was loaded from this kiln: hold a copy of its charge until the cast ends ({@link #release}). */
    public void keep(java.util.UUID smith, List<ItemStack> items, java.util.Map<String, Integer> molten, java.util.Map<String, String> icons) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack s : items) if (!s.isEmpty()) copy.add(s.copy());
        kept.put(smith, new Kept(copy, new java.util.LinkedHashMap<>(molten), new java.util.LinkedHashMap<>(icons)));
        setChanged();
    }

    public void release(java.util.UUID smith) {
        if (kept.remove(smith) != null) setChanged();
    }

    /** After a restart: the molten metal of every cast that was cut off runs back into the store; the items wait for their smith. */
    private void settleStale() {
        stale = false;
        boolean any = false;
        for (java.util.Map.Entry<java.util.UUID, Kept> e : new ArrayList<>(kept.entrySet())) {
            Kept k = e.getValue();
            if (!k.molten().isEmpty()) kiln.putBack(k.molten(), k.icons());
            if (k.items().isEmpty()) kept.remove(e.getKey());
            else kept.put(e.getKey(), new Kept(k.items(), java.util.Map.of(), java.util.Map.of()));
            any = true;
        }
        if (any) setChanged();
    }

    // --- rf769: the kiln's store of molten metal (liquids step 1) ----------------------------------------------

    private final com.jams.relicforge.core.workshop.KilnStore kiln = new com.jams.relicforge.core.workshop.KilnStore();
    /** The kiln as last read (every few seconds): its level, the units its hollow holds, the heat it reaches. */
    public int kilnLevel, kilnCapacity, kilnCeiling, kilnTanks, kilnDucts;
    /** Kiln stones: what the kiln's walls make it (read with the rest, not saved). */
    public com.jams.relicforge.core.workshop.KilnStone.Mix kilnStone = com.jams.relicforge.core.workshop.KilnStone.Mix.NONE;
    public long kilnReadAt = Long.MIN_VALUE;

    public com.jams.relicforge.core.workshop.KilnStore kiln() {
        return kiln;
    }

    private final net.minecraftforge.common.util.LazyOptional<net.minecraftforge.items.IItemHandler> feeder =
            net.minecraftforge.common.util.LazyOptional.of(() -> new com.jams.relicforge.workshop.Kilns.Feeder(this));

    @Override
    public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(net.minecraftforge.common.capabilities.Capability<T> cap,
                                                                            @Nullable net.minecraft.core.Direction side) {
        if (cap == net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER) return feeder.cast();
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        feeder.invalidate();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RelicForgeBlockEntity be) {
        if (be.stale) be.settleStale();
        com.jams.relicforge.workshop.Kilns.tick((ServerLevel) level, pos, be);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.serializeNBT());
        CompoundTag k = new CompoundTag();
        net.minecraft.nbt.ListTag molten = new net.minecraft.nbt.ListTag(), queue = new net.minecraft.nbt.ListTag();
        for (String m : kiln.encodeMolten()) molten.add(net.minecraft.nbt.StringTag.valueOf(m));
        for (String q : kiln.encodeQueue()) queue.add(net.minecraft.nbt.StringTag.valueOf(q));
        k.put("Molten", molten);
        k.put("Queue", queue);
        k.putInt("Progress", kiln.progress);
        k.putInt("Burn", kiln.burn);
        k.putInt("Lava", kiln.lava);
        k.putDouble("Purity", kiln.purity);
        tag.put("Kiln", k);
        if (!kept.isEmpty()) {
            net.minecraft.nbt.ListTag all = new net.minecraft.nbt.ListTag();
            kept.forEach((smith, held) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("Smith", smith);
                net.minecraft.nbt.ListTag its = new net.minecraft.nbt.ListTag();
                for (ItemStack s : held.items()) its.add(s.save(new CompoundTag()));
                t.put("Items", its);
                CompoundTag m = new CompoundTag(), ic = new CompoundTag();
                held.molten().forEach(m::putInt);
                held.icons().forEach(ic::putString);
                t.put("Molten", m);
                t.put("Icons", ic);
                all.add(t);
            });
            tag.put("Kept", all);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        CompoundTag k = tag.getCompound("Kiln");
        List<String> molten = new ArrayList<>(), queue = new ArrayList<>();
        net.minecraft.nbt.ListTag ml = k.getList("Molten", net.minecraft.nbt.Tag.TAG_STRING), ql = k.getList("Queue", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < ml.size(); i++) molten.add(ml.getString(i));
        for (int i = 0; i < ql.size(); i++) queue.add(ql.getString(i));
        kiln.decode(molten, queue);
        kiln.progress = k.getInt("Progress");
        kiln.burn = k.getInt("Burn");
        kiln.lava = k.getInt("Lava");
        kiln.purity = k.contains("Purity") ? k.getDouble("Purity") : com.jams.relicforge.core.workshop.KilnStore.COLD;
        kept.clear();
        net.minecraft.nbt.ListTag all = tag.getList("Kept", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < all.size(); i++) {
            CompoundTag t = all.getCompound(i);
            List<ItemStack> its = new ArrayList<>();
            net.minecraft.nbt.ListTag il = t.getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int j = 0; j < il.size(); j++) its.add(ItemStack.of(il.getCompound(j)));
            java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
            java.util.Map<String, String> ic = new java.util.LinkedHashMap<>();
            for (String key : t.getCompound("Molten").getAllKeys()) m.put(key, t.getCompound("Molten").getInt(key));
            for (String key : t.getCompound("Icons").getAllKeys()) ic.put(key, t.getCompound("Icons").getString(key));
            if (t.hasUUID("Smith")) kept.put(t.getUUID("Smith"), new Kept(its, m, ic));
        }
        stale = !kept.isEmpty();
        // Forges from before the workshop held five relics and an output: move them into the new layout.
        ItemStackHandler saved = new ItemStackHandler();
        saved.deserializeNBT(tag.getCompound("Items"));
        for (int i = 0; i < SLOTS; i++) items.setStackInSlot(i, ItemStack.EMPTY);
        if (saved.getSlots() == SLOTS) {
            for (int i = 0; i < SLOTS; i++) items.setStackInSlot(i, saved.getStackInSlot(i));
        } else {
            int old = saved.getSlots();
            for (int i = 0; i < old - 1 && i < SLOTS - 1; i++) items.setStackInSlot(i, saved.getStackInSlot(i));
            if (old > 0) items.setStackInSlot(SLOTS - 1, saved.getStackInSlot(old - 1));
        }
    }

    /** rf767: hands back whatever an old Hearth still held (its inputs and output); true if there was any. */
    public boolean giveBack(net.minecraft.server.level.ServerPlayer player) {
        boolean any = false;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            items.setStackInSlot(i, ItemStack.EMPTY);
            if (!player.getInventory().add(stack)) player.drop(stack, false);
            any = true;
        }
        // A cast cut off by a restart: what its smith had loaded comes back to them.
        Kept mine = kept.get(player.getUUID());
        if (mine != null && !stale && !com.jams.relicforge.workshop.CastingService.pending(player.getUUID())) {
            kept.remove(player.getUUID());
            for (ItemStack stack : mine.items()) if (!player.getInventory().add(stack.copy())) player.drop(stack.copy(), false);
            any = true;
        }
        if (any) setChanged();
        return any;
    }

    public void dropContents() {
        if (level == null) return;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = items.getStackInSlot(i);
            if (!stack.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, stack);
        }
        // Items kept from casts a restart cut off (a live cast's own charge is the cast's to return, not the block's).
        for (java.util.Map.Entry<java.util.UUID, Kept> e : kept.entrySet()) {
            if (com.jams.relicforge.workshop.CastingService.pending(e.getKey())) continue;
            for (ItemStack stack : e.getValue().items())
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, stack.copy());
        }
        kept.clear();
    }
}
