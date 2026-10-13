package com.jams.relicforge.block;

import com.jams.relicforge.backrooms.Backrooms;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * An open doorway in the dome's wall (rf334): the service doors that stand open, and the doorways off the stair
 * pillars' back landings. Nothing is behind them but dark; step in and you are in the Backrooms. With accidental
 * entry switched off in the server config, they lead nowhere. Unbreakable; no item.
 */
public class PremisesPassageBlock extends Block {
    public PremisesPassageBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!Backrooms.accidents() || player.isOnPortalCooldown()) return;
        if (player.isPassenger()) player.stopRiding();
        if (!Backrooms.drop(player, Backrooms.Cause.NOCLIP)) player.setPortalCooldown();
    }
}
