package com.jams.relicforge.archivist.fight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The far end of a crack in the dome's wall (Act 1): the dark outside the dish, showing through. Step into it and you
 * are out there ({@link CrackTravel}). Unbreakable, no item; the Godbox closes it with the rest of the crack.
 */
public class RiftBlock extends Block {
    public RiftBlock(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !(entity instanceof ServerPlayer player) || player.isSpectator() || player.isOnPortalCooldown()) return;
        player.setPortalCooldown();
        double angle = Math.atan2(pos.getZ() + 0.5, pos.getX() + 0.5); // now: pos is the mover's reused cursor
        // once the move is done, never mid-move (DimensionTravel.soon)
        com.jams.relicforge.dimension.DimensionTravel.soon(player, () -> {
            if (player.level() != level) return;
            if (player.isPassenger()) player.stopRiding();
            CrackTravel.through(player, angle);
        });
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) != 0) return;
        level.addParticle(random.nextBoolean() ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(),
                (random.nextDouble() - 0.5) * 0.02, 0.01, (random.nextDouble() - 0.5) * 0.02);
    }
}
