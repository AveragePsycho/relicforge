package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.workshop.WorkshopService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * The Hearth (once the forge station; the id stays relic_forge so worlds keep theirs). It starts
 * every forging: load it, and if the workshop around it has what the work needs, it hands back a
 * hot workpiece. All the logic lives in {@link RelicForgeBlockEntity} and {@link WorkshopService}.
 * Like the stations it faces its placer, has a tier, and upgrades with a diamond or netherite.
 */
public class RelicForgeBlock extends BaseEntityBlock {
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private final VoxelShape[] shapes = new VoxelShape[4];

    public RelicForgeBlock(Properties properties, double[][] boxes) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(StationTier.PROPERTY, StationTier.CRUDE));
        for (Direction d : Direction.Plane.HORIZONTAL) shapes[d.get2DDataValue()] = WorkshopStationBlock.shape(boxes, d);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, StationTier.PROPERTY);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL; // BaseEntityBlock defaults to invisible
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RelicForgeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null
                : createTickerHelper(type, ModBlockEntities.RELIC_FORGE.get(), RelicForgeBlockEntity::serverTick);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
            if (WorkshopService.tryUpgrade(serverPlayer, pos, state)) return InteractionResult.CONSUME;
            // rf767 (Jams: the Hearth replaced, "all jobs cast"): the Casting Forge is the kiln's controller. What an old
            // Hearth still held comes back out; otherwise it opens the cast at its nearest dressed Casting Table.
            if (level.getBlockEntity(pos) instanceof RelicForgeBlockEntity forge && forge.giveBack(serverPlayer)) return InteractionResult.CONSUME;
            // rf769 (liquids step 1): metal and fuel go into the kiln; sneaking empty-handed works the bellows.
            net.minecraft.world.item.ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty() && com.jams.relicforge.workshop.Kilns.feed(serverPlayer, pos, held, player.isShiftKeyDown())) return InteractionResult.CONSUME;
            if (held.isEmpty() && player.isShiftKeyDown() && com.jams.relicforge.workshop.Kilns.stoke(serverPlayer, pos)) return InteractionResult.CONSUME;
            com.jams.relicforge.workshop.CastingService.openFrom(serverPlayer, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof RelicForgeBlockEntity forge) {
            forge.dropContents();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        // rf779e (Jams 2026-11-09): the Casting Forge is a kiln door, not a hearth: no flames or molten spits off it. The melt
        // shows (and bubbles) in the kiln's hollow (client.workshop.ClientCastFx); the door only crackles.
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        if (random.nextInt(40) == 0) level.playLocalSound(x, y, z, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.7f, 0.9f, false);
    }

    /** Redstone: a comparator reads how full the kiln's store of molten metal is (1 as soon as it holds anything). */
    @Override
    @SuppressWarnings("deprecation")
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof RelicForgeBlockEntity be)) return 0;
        int units = be.kiln().units();
        return units <= 0 ? 0 : Math.max(1, Math.min(15, (int) Math.floor(units * 15.0 / Math.max(1, be.kilnCapacity))));
    }
}
