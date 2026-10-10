package com.jams.relicforge.blight.block;

import com.jams.relicforge.entity.BlightTender;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A vent (rf222): a low mouth through a Work's wall at floor height, hung with a curtain of strips. Tenders slip
 * through it (it has no collision for them, and their pathfinding counts it open: see {@link BlightTender}); to
 * anything else it is wall.
 */
public class BlightVentBlock extends BlightLitBlock {
    public BlightVentBlock(Properties properties) {
        super(properties);
    }

    /** Whether {@code context} is a Tender's (which passes through). */
    public static boolean tender(CollisionContext context) {
        return context instanceof EntityCollisionContext e && e.getEntity() instanceof BlightTender;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return tender(context) ? Shapes.empty() : Shapes.block();
    }
}
