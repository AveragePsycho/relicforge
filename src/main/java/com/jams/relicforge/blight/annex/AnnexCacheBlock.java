package com.jams.relicforge.blight.annex;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.blight.Aspect;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * A death cache (part 5, section 5.3; step 2): where a player fell in the Annex, their own things (never their haul)
 * wait in a sealed crate. The region stays open for three days while it does, and the Ledger posts a Recover for it.
 * Anyone who reaches it can open it; it can't be broken.
 */
public class AnnexCacheBlock extends BaseEntityBlock {
    public AnnexCacheBlock(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AnnexCacheBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer p) || !(level.getBlockEntity(pos) instanceof AnnexCacheBlockEntity cache)) return InteractionResult.PASS;
        String owner = cache.owner();
        int n = 0;
        java.util.List<ItemStack> left = new java.util.ArrayList<>();
        // Only what fits: the rest stays in the cache (dropped on the ground here, it would turn into haul).
        for (ItemStack s : cache.take()) {
            int before = s.getCount();
            p.getInventory().add(s);
            n += before - s.getCount();
            if (!s.isEmpty()) left.add(s);
        }
        level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1f, 0.7f);
        if (!left.isEmpty()) {
            cache.fill(left, owner, cache.ownerId());
            p.displayClientMessage(Component.translatable("annex.relicforge.cache_full", owner, n, left.stream().mapToInt(ItemStack::getCount).sum()), true);
            return InteractionResult.CONSUME;
        }
        level.removeBlock(pos, false);
        level.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.BLOCKS, 0.8f, 1.4f);
        p.displayClientMessage(Component.translatable("annex.relicforge.cache_opened", owner, n), true);
        return InteractionResult.CONSUME;
    }

    /** However it goes (opened, or broken in creative), the region stops waiting for it; anything left spills, its owner's. */
    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel sl) {
            if (sl.getBlockEntity(pos) instanceof AnnexCacheBlockEntity cache) {
                for (ItemStack s : cache.take()) {
                    net.minecraft.world.entity.item.ItemEntity e = new net.minecraft.world.entity.item.ItemEntity(sl, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
                    e.setThrower(cache.ownerId());
                    sl.addFreshEntity(e);
                }
            }
            Breaches.of(sl.getServer()).fetched(sl, pos);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int c = Aspect.ANNEX.colour;
        for (int i = 0; i < 2; i++)
            com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.MILL_SPARK, new Vec3(pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.6, pos.getY() + 1.1 + random.nextDouble() * 2.5, pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.6), new Vec3(pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.6, pos.getY() + 1.1 + random.nextDouble() * 2.5, pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.6).add((0) * 12, (0.05) * 12, (0) * 12), 0.3f, 1); // was dust
    }
}
