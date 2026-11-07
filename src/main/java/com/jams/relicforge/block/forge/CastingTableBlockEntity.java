package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * rf750: the Casting Table: the mold the next pour fills (slot 0). rf779 (Jams 2026-11-07, "workpieces staying on tables
 * until they're right clicked out of the mold"): the casting itself lies in the mold while it sets (slot {@link #CAST}),
 * then {@link com.jams.relicforge.workshop.CastRelease} knocks it out by itself, into a hopper or chest under the table or
 * up out of the mold towards whoever poured it.
 */
public class CastingTableBlockEntity extends HeldItemsBlockEntity {
    /** The slot the finished casting sets in. */
    public static final int CAST = 1;

    private long readyAt;
    @Nullable
    private UUID pourer;

    public CastingTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CASTING_TABLE.get(), pos, state, 2);
    }

    /** Lays {@code cast} in the mold to set until {@code readyAt}; it then leaves on its own, towards {@code pourer}. */
    public void setCast(ItemStack cast, long readyAt, @Nullable UUID pourer) {
        this.readyAt = readyAt;
        this.pourer = pourer;
        set(CAST, cast);
    }

    /** Takes the casting out of the mold (it's gone from the table). */
    public ItemStack takeCast() {
        ItemStack s = get(CAST);
        if (!s.isEmpty()) set(CAST, ItemStack.EMPTY);
        return s;
    }

    public long readyAt() {
        return readyAt;
    }

    @Nullable
    public UUID pourer() {
        return pourer;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CastingTableBlockEntity be) {
        if (be.get(CAST).isEmpty() || level.getGameTime() < be.readyAt || !(level instanceof ServerLevel sl)) return;
        com.jams.relicforge.workshop.CastRelease.knockOut(sl, pos, be.takeCast(), be.pourer);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putLong("ReadyAt", readyAt);
        if (pourer != null) tag.putUUID("Pourer", pourer);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        readyAt = tag.getLong("ReadyAt");
        pourer = tag.hasUUID("Pourer") ? tag.getUUID("Pourer") : null;
    }
}
