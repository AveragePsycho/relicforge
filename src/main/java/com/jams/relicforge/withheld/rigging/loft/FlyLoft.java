package com.jams.relicforge.withheld.rigging.loft;

import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.withheld.rigging.DomeFooting;
import com.jams.relicforge.withheld.stacks.Stacks;
import com.jams.relicforge.withheld.stacks.WingBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;

/**
 * V1's wing in the Stacks, the Fly Loft (Vault dungeons step 5): tall shafts, catwalks and rope lines in stone brick
 * and dark wood, its rooms in {@code structures/withheld/rigging/} (tools/gen_fly_loft_rooms.py). A counterweight room
 * drops flown doors across every way on until its arbor holds its sandbags; the flown-deck room is crossed on a
 * platform hauled by hand lines. The Flyman waits in the arena, let down on a line.
 */
public final class FlyLoft implements Stacks.Wing {
    /** The rooms whose ways on are barred by flown doors (their file's name). */
    static final String COUNTERWEIGHT = "puzzle_counterweight";
    /** The arena's height: the Flyman's line hangs from its roof. */
    static final int ARENA_TALL = 16;

    @Override
    public WingBuilder.Palette palette() {
        return new WingBuilder.Palette(Blocks.STONE_BRICKS.defaultBlockState(), Blocks.DARK_OAK_PLANKS.defaultBlockState(),
                Blocks.SPRUCE_PLANKS.defaultBlockState(), Blocks.OCHRE_FROGLIGHT.defaultBlockState());
    }

    @Override
    public void dress(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, BlockPos origin, int growth) {
        if (!room.room().id().endsWith("/" + COUNTERWEIGHT)) return;
        for (int socket : plan.onward(room.index())) {
            int[] c = room.cell(socket);
            var s = room.room().sockets().get(socket);
            for (BlockPos p : WingBuilder.opening(origin.offset(c[0], c[1], c[2]), room.facing(socket), s.width(), s.height()))
                level.setBlock(p, ModBlocks.FLY_DOOR.get().defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public net.minecraft.world.level.block.state.BlockState shutter() {
        return ModBlocks.FLY_DOOR.get().defaultBlockState();
    }

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos at, Suite s) {
        return DomeFooting.flyman(level, at, ARENA_TALL);
    }
}
