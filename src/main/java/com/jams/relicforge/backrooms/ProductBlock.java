package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Tile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The goods a Boiler Rooms plant makes (rf164), one of the {@code GOODS_} kinds of {@link Tile}: nobody knows what they
 * are or who they are for. On a belt they ride it a block at a time; the band saw halves them as they pass, the press
 * stamps whatever is under it ({@link MachineBlock}), and the hatch at the line's end takes them. Off a belt (stacked
 * finished goods) they sit where they are.
 */
public class ProductBlock extends Block {
    public static final IntegerProperty VARIANT = BackroomsVariantBlock.VARIANT;
    /** Ticks a belt takes to carry goods one block. */
    static final int STEP = 20;

    private static final VoxelShape[] SHAPES = {
            Block.box(3, 0, 3, 13, 7, 13), // the lump
            Block.box(2, 0, 4, 14, 5, 12), // halved
            Block.box(3, 0, 4, 13, 5, 12), // pressed brick
            Block.box(1, 0, 1, 15, 14, 15), // papered parcels
            Block.box(4, 0, 4, 12, 8, 12), // the orb
            Block.box(5, 0, 5, 11, 7, 11), // the tin
            Block.box(1, 0, 1, 15, 14, 15)}; // labelled tins, a tray of them

    public ProductBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(VARIANT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(VARIANT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[Math.min(state.getValue(VARIANT), SHAPES.length - 1)];
    }

    /** Goods dropped or carried onto a belt start riding it. */
    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide && !old.is(this) && ProcessingBlock.carries(level.getBlockState(pos.below()))) {
            level.scheduleTick(pos, this, STEP);
        }
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    /** Goods the world was made with start riding when their chunk first ticks. */
    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (ProcessingBlock.carries(level.getBlockState(pos.below())) && !level.getBlockTicks().hasScheduledTick(pos, this)) {
            level.scheduleTick(pos, this, 1 + random.nextInt(STEP));
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        BlockState belt = level.getBlockState(pos.below());
        if (!ProcessingBlock.carries(belt)) return;
        Direction d = belt.getValue(ProcessingBlock.FACING);
        BlockPos next = pos.relative(d);
        BlockState there = level.getBlockState(next);
        if (there.getBlock() instanceof ProcessingBlock && ProcessingBlock.piece(there) == Tile.LINE_END_TOP) {
            // Into the hatch, through the curtain. Something on the other side takes it.
            level.removeBlock(pos, false);
            level.playSound(null, next, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 0.9f, 0.5f);
            level.playSound(null, next, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.5f);
            return;
        }
        BlockState onto = level.getBlockState(next.below());
        if (there.isAir() && ProcessingBlock.carries(onto)) {
            int goods = state.getValue(VARIANT);
            if (ProcessingBlock.piece(onto) == Tile.LINE_BLADE) {
                int cut = BoilerLevel.cut(goods);
                level.playSound(null, next, SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 0.9f, 0.5f);
                level.playSound(null, next, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.6f, 0.5f);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PINK_TERRACOTTA.defaultBlockState()),
                        next.getX() + 0.5, next.getY() + 0.3, next.getZ() + 0.5, 6, 0.2, 0.1, 0.2, 0.05);
                goods = cut;
            }
            level.removeBlock(pos, false);
            level.setBlock(next, state.setValue(VARIANT, goods), Block.UPDATE_ALL);
            return;
        }
        // Held up (goods ahead, someone standing in the way): wait.
        level.scheduleTick(pos, this, STEP);
    }

    /** The press came down on these goods: stamp them into whatever comes after. */
    static void stamp(ServerLevel level, BlockPos pos, BlockState state) {
        int goods = state.getValue(VARIANT), pressed = BoilerLevel.press(goods);
        if (pressed != goods) level.setBlock(pos, state.setValue(VARIANT, pressed), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.SLIME_BLOCK_FALL, SoundSource.BLOCKS, 1.0f, 0.5f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PINK_TERRACOTTA.defaultBlockState()),
                pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 10, 0.3, 0.05, 0.3, 0.1);
    }
}
