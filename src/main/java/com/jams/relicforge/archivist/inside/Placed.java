package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What players put inside the Archivist, told from its own body: a block where the body as generated has nothing
 * ({@link InsidePlan#at}), outside the taken ground grafted on (that's the body's now, though it may be broken). Ring
 * three's Redactors strike these out.
 */
public final class Placed {
    private Placed() {}

    /** Whether the block at {@code pos} is one a player placed: something there where the body has air, not in a graft. */
    public static boolean placed(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        MinecraftServer server = level.getServer();
        return !grafted(server, pos) && !InsidePlan.solid(InsidePlan.at(pos.getX(), pos.getY(), pos.getZ(), InsideState.of(server).view()));
    }

    /** Whether {@code pos} lies in taken ground grafted onto ring one (as {@link InsideWork#breakable} measures it). */
    public static boolean grafted(MinecraftServer server, BlockPos pos) {
        for (InsideState.Graft g : InsideState.of(server).grafts()) {
            int[] at = g.at();
            int dr = RingPlan.toward(at[0], RingPlan.wrap(pos.getX())), dz = pos.getZ() - at[1];
            if (dr * dr + dz * dz <= g.radius() * g.radius() && pos.getY() > RingPlan.FLOOR - g.depth()) return true;
        }
        return false;
    }
}
