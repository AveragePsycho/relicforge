package com.jams.relicforge.backrooms;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * A step of one of the Mall's dead escalators (the polish pass): stairs with grooved treads, a steel skirt and a glass
 * balustrade with its black handrail along one side. {@link #FAR}: the balustrade is on the step's right, seen going up
 * (else its left); the layout puts each lane's on the flight's outside.
 */
public class EscalatorBlock extends StairBlock {
    public static final BooleanProperty FAR = BooleanProperty.create("far");

    public EscalatorBlock(java.util.function.Supplier<BlockState> base, Properties properties) {
        super(base, properties);
        registerDefaultState(defaultBlockState().setValue(FAR, false));
    }

    /**
     * Abyss step 4: a drowned one (under water: only the Abyss's are) is still running, carrying silt down its flight,
     * and hums.
     */
    @Override
    public void animateTick(BlockState state, net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
                            net.minecraft.util.RandomSource random) {
        if (!state.getValue(WATERLOGGED)) return;
        net.minecraft.core.Direction down = state.getValue(FACING).getOpposite();
        if (random.nextInt(3) == 0) {
            level.addParticle(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                            net.minecraft.world.level.block.Blocks.MUD.defaultBlockState()),
                    pos.getX() + random.nextDouble(), pos.getY() + 1.0, pos.getZ() + random.nextDouble(),
                    down.getStepX() * 0.12, -0.08, down.getStepZ() * 0.12);
        }
        if (random.nextInt(120) == 0)
            level.playLocalSound(pos, net.minecraft.sounds.SoundEvents.MINECART_INSIDE_UNDERWATER, net.minecraft.sounds.SoundSource.BLOCKS,
                    0.25f, 0.5f, false);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FAR);
    }
}
