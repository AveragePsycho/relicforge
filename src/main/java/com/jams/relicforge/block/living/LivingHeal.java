package com.jams.relicforge.block.living;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Plan 01 (living blocks): blocks placed before their parts moved were saved without a block entity, so their moving
 * part would never be drawn. When a chunk loads, every living block in it that has none gets one (on the next server
 * tick, not inside the load). Breaking and placing the block again does the same by hand.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LivingHeal {
    private LivingHeal() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (!mayHold(chunk)) return;
        long at = chunk.getPos().toLong();
        level.getServer().tell(new TickTask(level.getServer().getTickCount(), () -> {
            LevelChunk now = level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(at), net.minecraft.world.level.ChunkPos.getZ(at));
            if (now != null) heal(now);
        }));
    }

    private static boolean living(BlockState s) {
        return s.getBlock() instanceof LivingPartBlock;
    }

    private static boolean mayHold(LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) if (!section.hasOnlyAir() && section.maybeHas(LivingHeal::living)) return true;
        return false;
    }

    /** Gives every living block in the chunk that has no block entity its own; returns how many it healed. */
    public static int heal(LevelChunk chunk) {
        int healed = 0;
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(LivingHeal::living)) continue;
            int by = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!living(section.getBlockState(x, y, z))) continue;
                        p.set(bx + x, by + y, bz + z);
                        if (chunk.getBlockEntity(p, LevelChunk.EntityCreationType.CHECK) == null
                                && chunk.getBlockEntity(p.immutable(), LevelChunk.EntityCreationType.IMMEDIATE) != null) healed++;
                    }
                }
            }
        }
        return healed;
    }
}
