package snownee.jade.api;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public interface BlockAccessor extends Accessor<BlockHitResult> {
    net.minecraft.world.level.block.entity.BlockEntity getBlockEntity();

    net.minecraft.core.BlockPos getPosition();

    interface Builder {
        Builder level(Level level);

        Builder player(Player player);

        Builder serverConnected(boolean connected);

        Builder showDetails(boolean showDetails);

        Builder hit(BlockHitResult hit);

        Builder blockState(BlockState state);

        BlockAccessor build();
    }
}
