package com.jams.relicforge.archivist.fight;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * The one way the fight changes the world: every block it sets goes through here, so it is written in the
 * {@link DamageJournal} first (with the block entity's data, whose contents are kept for the Godbox, not dropped).
 * Everything it spawns is marked, so the Godbox can take it away again ({@link #mark}).
 */
public final class FightBlocks {
    private FightBlocks() {}

    /** Quiet: no drops, no neighbour shape updates (a whole hill at a time), clients told. */
    public static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    /** The mark on everything the fight spawns. */
    public static final String MARK = "relicforge_archivist_fight";

    /** Sets a block for the fight, noted in the journal. False if it was that already, or out of the world. */
    public static boolean set(ServerLevel level, BlockPos pos, BlockState state) {
        return set(level, pos, state, QUIET);
    }

    public static boolean set(ServerLevel level, BlockPos pos, BlockState state, int flags) {
        if (!level.isInWorldBounds(pos)) return false;
        BlockState was = level.getBlockState(pos);
        if (was == state) return false;
        CompoundTag data = null;
        BlockEntity be = level.getBlockEntity(pos);
        DamageJournal journal = DamageJournal.of(level);
        if (be != null) {
            boolean first = !journal.has(pos);
            if (first && be instanceof Container) {
                data = be.saveWithFullMetadata();
                Clearable.tryClear(be); // its contents are in the journal; nothing spills
            } else {
                // Contents the journal can't keep (another mod's inventory, or a block already written down) spill out,
                // so nothing is copied twice or lost. Another mod's inventory block comes back empty-handed: its data could
                // still carry what its own removal drops.
                spill(level, pos, be);
                if (first && !be.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent()) data = be.saveWithFullMetadata();
            }
        }
        journal.note(pos, was, data, state);
        level.setBlock(pos, state, flags);
        return true;
    }

    /** Empties a block entity's inventory onto the ground at {@code pos}. */
    static void spill(ServerLevel level, BlockPos pos, BlockEntity be) {
        if (be instanceof Container c) {
            Containers.dropContents(level, pos, c);
            return;
        }
        be.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(h -> {
            for (int i = 0; i < h.getSlots(); i++) {
                for (int guard = 0; guard < 64 && !h.getStackInSlot(i).isEmpty(); guard++) {
                    ItemStack out = h.extractItem(i, Integer.MAX_VALUE, false);
                    if (out.isEmpty()) break;
                    Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), out);
                }
            }
        });
    }

    public static boolean clear(ServerLevel level, BlockPos pos) {
        return set(level, pos, Blocks.AIR.defaultBlockState());
    }

    /** Marks an entity as the fight's (the Godbox removes it). */
    public static <T extends Entity> T mark(T e) {
        e.getPersistentData().putBoolean(MARK, true);
        return e;
    }

    public static boolean marked(@Nullable Entity e) {
        return e != null && e.getPersistentData().getBoolean(MARK);
    }
}
