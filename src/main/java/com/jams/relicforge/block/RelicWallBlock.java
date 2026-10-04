package com.jams.relicforge.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A conjured wall segment. Behaves like a spike: tinted by element, melts on a timer unless
 * permanent, can shatter into its relic's on-shatter blast when broken. Two kinds:
 *  - crystal (the wall delivery): translucent, so you can see what's behind it;
 *  - masonry (the rampart delivery): opaque, blocking sight as well as movement.
 * Unlike spikes, walls shrug off projectiles: they're there to stop them.
 */
public class RelicWallBlock extends RelicSpikeBlock {
    private final boolean opaque;

    public RelicWallBlock(Properties properties, boolean opaque) {
        super(properties);
        this.opaque = opaque;
    }

    public boolean opaque() {
        return opaque;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbour, Direction side) {
        return (!opaque && neighbour.is(this)) || super.skipRendering(state, neighbour, side);
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !opaque;
    }

    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        // Walls stop projectiles rather than breaking on them.
    }
}
