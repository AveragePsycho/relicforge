package com.jams.relicforge.rune.conserve;

import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.rune.Conservators;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * The House's own Conservator (Vault dungeons step 2): a block the dungeons place, its box and orders kept in its block
 * entity ({@link HouseConservatorBlockEntity}; set with {@code /relicforge conservator}). While House Conduits join it to
 * a House Font it keeps a Preservation Order that binds everyone. Nothing protects it unless another order covers it:
 * break it and its order drops at once.
 */
public class HouseConservatorBlock extends BaseEntityBlock {
    public HouseConservatorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HouseConservatorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.HOUSE_CONSERVATOR.get(), HouseConservatorBlockEntity::serverTick);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel sl) Conservators.lift(sl, HouseConservatorBlockEntity.key(pos));
        super.onRemove(state, level, pos, next, moved);
    }
}
