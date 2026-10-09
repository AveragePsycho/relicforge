package com.jams.relicforge.blight.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.MultifaceSpreader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * Blight veins: strands of chitin with the Hive's light in them, crawling over the floors, walls and ceilings of a
 * territory like slime mould (Jams's answer 3A; rf194: continuous, linking block to block like redstone on any face).
 * They take nothing: they grow into air over what's there, and when the Heart dies they recede, newest first. Each
 * face draws a node, and an arm to each edge a neighbouring vein meets ({@link #links}).
 */
public class BlightVeinBlock extends MultifaceBlock {
    private final MultifaceSpreader spreader = new MultifaceSpreader(this);

    public BlightVeinBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlightBlocks.ASPECT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlightBlocks.ASPECT);
    }

    @Override
    public MultifaceSpreader getSpreader() {
        return spreader;
    }

    /** Veins for {@code pos} in the given aspect, on every face that can hold them, or null if none can. */
    public BlockState grown(BlockGetter level, BlockPos pos, int aspect) {
        BlockState s = defaultBlockState().setValue(BlightBlocks.ASPECT, aspect);
        boolean any = false;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (MultifaceBlock.canAttachTo(level, d, n, level.getBlockState(n))) {
                s = s.setValue(MultifaceBlock.getFaceProperty(d), true);
                any = true;
            }
        }
        return any ? s : null;
    }

    /** The bit for an arm on {@code face}'s vein running to its {@code edge}. */
    public static long bit(Direction face, Direction edge) {
        return 1L << (face.ordinal() * 6 + edge.ordinal());
    }

    /**
     * Where this block's veins join their neighbours', as {@link #bit}s: on each face it holds, toward each edge, when
     * the strand runs on there: round an inner corner (this block holds that side's face too), flat onto the next
     * block's same face, or over an outer edge onto the face round the corner of the block it lies on.
     */
    public static long links(BlockGetter level, BlockPos pos, BlockState state) {
        long out = 0;
        if (!(state.getBlock() instanceof BlightVeinBlock)) return 0;
        for (Direction face : Direction.values()) {
            if (!hasFace(state, face)) continue;
            for (Direction edge : Direction.values()) {
                if (edge.getAxis() == face.getAxis()) continue;
                boolean joined = hasFace(state, edge);
                if (!joined) {
                    BlockPos side = pos.relative(edge);
                    BlockState n = level.getBlockState(side);
                    if (n.getBlock() instanceof BlightVeinBlock) joined = hasFace(n, face);
                    if (!joined && (n.isAir() || n.getBlock() instanceof BlightVeinBlock || !n.isSolidRender(level, side))) {
                        BlockState over = level.getBlockState(side.relative(face));
                        joined = over.getBlock() instanceof BlightVeinBlock && hasFace(over, edge.getOpposite());
                    }
                }
                if (joined) out |= bit(face, edge);
            }
        }
        return out;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(60) == 0) BlightBlocks.flake(state, level, pos, random, 0.1);
    }
}
