package com.jams.relicforge.withheld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Vault's door (Withheld Index): two blocks of riveted plate with no handle. Shut, a hand on it brings up its seal's
 * House Script panel and a knock is a knock (core.secret.SealRules); once the seal is open it swings back and stands
 * open until swung again. It can't be broken.
 */
public class VaultDoorBlock extends Block {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

    public VaultDoorBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, HALF, OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (!state.getValue(OPEN)) return Shapes.block();
        // Swung back against the frame: a thin plate along one side.
        return switch (state.getValue(FACING)) {
            case NORTH -> Block.box(0, 0, 0, 3, 16, 16);
            case SOUTH -> Block.box(13, 0, 0, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, 16, 16, 3);
            default -> Block.box(0, 0, 13, 16, 16, 16);
        };
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        BlockPos lower = state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
        Vaults.door(sp, lower, level.getBlockState(lower));
        return InteractionResult.CONSUME;
    }

    /** Swings an open Vault's door (both halves) and lets it be heard. */
    static void swing(ServerLevel level, BlockPos lower, BlockState state) {
        if (!(state.getBlock() instanceof VaultDoorBlock)) return;
        boolean open = !state.getValue(OPEN);
        level.setBlock(lower, state.setValue(OPEN, open), Block.UPDATE_ALL);
        BlockState up = level.getBlockState(lower.above());
        if (up.getBlock() instanceof VaultDoorBlock) level.setBlock(lower.above(), up.setValue(OPEN, open), Block.UPDATE_ALL);
        level.playSound(null, lower, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.55f);
        level.playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 0.6f, 0.7f);
    }

    /** Sets a shut door up at {@code lower}, facing {@code facing} (out of the Vault). */
    public static void place(Level level, BlockPos lower, Direction facing, BlockState door) {
        level.setBlock(lower, door.setValue(FACING, facing).setValue(HALF, DoubleBlockHalf.LOWER).setValue(OPEN, false), Block.UPDATE_ALL);
        level.setBlock(lower.above(), door.setValue(FACING, facing).setValue(HALF, DoubleBlockHalf.UPPER).setValue(OPEN, false), Block.UPDATE_ALL);
    }
}
