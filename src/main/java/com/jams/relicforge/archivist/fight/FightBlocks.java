package com.jams.relicforge.archivist.fight;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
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
        if (be != null) {
            data = be.saveWithFullMetadata();
            Clearable.tryClear(be); // its contents are in the journal; nothing spills
        }
        DamageJournal.of(level).note(pos, was, data, state);
        level.setBlock(pos, state, flags);
        return true;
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
