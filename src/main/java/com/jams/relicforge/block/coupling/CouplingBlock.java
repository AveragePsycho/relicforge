package com.jams.relicforge.block.coupling;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A Coupling (Create integration, Jams 2026-12-06): the carved frame stone of a Runeworks port, swapped in by itself
 * when a Create funnel or pipe is set against the port ({@link Couplings}). Carved stone has no block entity, so a
 * funnel or pipe has nothing to reach; this block keeps the stone it replaced ({@link CouplingBlockEntity#held}), looks
 * and breaks like it, and adds the small buffer a funnel or pipe can fill or empty. Players never hold one: it drops
 * the stone, and turns back into the stone when the Create part goes.
 */
public class CouplingBlock extends BaseEntityBlock {
    public CouplingBlock(Properties props) {
        super(props);
    }

    /** The stone a Coupling stands for, or {@code state} itself for any other block. */
    public static BlockState seen(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof CouplingBlock && level.getBlockEntity(pos) instanceof CouplingBlockEntity c) return c.held();
        return state;
    }

    /** The stone at {@code pos}, seen through a Coupling. */
    public static BlockState seen(BlockGetter level, BlockPos pos) {
        return seen(level, pos, level.getBlockState(pos));
    }

    private static BlockState held(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CouplingBlockEntity c ? c.held() : CouplingBlockEntity.FALLBACK;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CouplingBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, com.jams.relicforge.registry.ModBlockEntities.COUPLING.get(),
                CouplingBlockEntity::serverTick);
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return held(level, pos).getDestroyProgress(player, level, pos);
    }

    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
        return held(level, pos).getExplosionResistance(level, pos, explosion);
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        return held(level, pos).getSoundType(level, pos, entity);
    }

    @Override
    public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
        return held(level, pos).canHarvestBlock(level, pos, player);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
        BlockState h = held(level, pos);
        return h.getCloneItemStack(target, level, pos, player);
    }

    /** Drops the stone it stands for (the buffers spill in {@link #onRemove}). */
    @Override
    @SuppressWarnings("deprecation")
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        BlockEntity be = builder.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY);
        BlockState h = be instanceof CouplingBlockEntity c ? c.held() : CouplingBlockEntity.FALLBACK;
        return h.getDrops(builder);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        // Moved by a contraption (Create carries the block entity and its buffers along): nothing spills.
        if (!moved && !state.is(now.getBlock()) && level.getBlockEntity(pos) instanceof CouplingBlockEntity c) c.spill();
        super.onRemove(state, level, pos, now, moved);
    }
}
