package com.jams.relicforge.block;

import com.jams.relicforge.core.control.QuicksandRules;
import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Ground turned to quicksand by a relic (rf97d; numbers in core.control.QuicksandRules). It remembers
 * the block it was ({@link QuicksandBlockEntity}) and is drawn as that block, slumped and heaving, with a
 * wet sheen. Creatures sink through it and wade slowly; its caster walks on it as ground. It sets back
 * into the block it was on its own, even after a restart. No item, no drops, can't be mined.
 */
public class QuicksandBlock extends BaseEntityBlock {
    public QuicksandBlock(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new QuicksandBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.QUICKSAND.get(), QuicksandBlockEntity::serverTick);
    }

    @Nullable
    static QuicksandBlockEntity sand(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof QuicksandBlockEntity q ? q : null;
    }

    /** Living creatures sink through it (all but the caster); everything else rests on it. */
    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext ec && ec.getEntity() instanceof LivingEntity e) {
            QuicksandBlockEntity q = sand(level, pos);
            // Owners walk on it; a creature that shrugs the pull off (Might, rf81) keeps its footing.
            if (q == null || !(q.spares(e) || com.jams.relicforge.effect.Quicksand.resists(e))) return Shapes.empty();
        }
        return Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(entity instanceof LivingEntity e)) return;
        QuicksandBlockEntity q = sand(level, pos);
        if (q == null || q.spares(e) || com.jams.relicforge.effect.Quicksand.resists(e)) return;
        double sink = q.deep() ? QuicksandRules.DEEP_SINK : QuicksandRules.SINK;
        e.makeStuckInBlock(state, new Vec3(QuicksandRules.WADE, sink, QuicksandRules.WADE));
        if (level.isClientSide()) {
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.jams.relicforge.client.vfx.Sand.inside(e, pos));
            return;
        }
        // Head under the surface: it smothers.
        BlockPos eye = BlockPos.containing(e.getX(), e.getEyeY(), e.getZ());
        if (level.getBlockState(eye).is(ModBlocks.QUICKSAND.get()) && e.tickCount % QuicksandRules.SMOTHER_TICKS == 0) {
            e.hurt(level.damageSources().inWall(), QuicksandRules.SMOTHER);
        }
        if (e.tickCount % 23 == 0 && e.getDeltaMovement().horizontalDistanceSqr() > 1e-4 && level instanceof ServerLevel sl) {
            com.jams.relicforge.effect.RelicSounds.play(sl, e.getX(), e.getY(), e.getZ(), SoundEvents.MUD_STEP, SoundSource.BLOCKS, 0.7f, 0.6f + e.getRandom().nextFloat() * 0.2f);
        }
    }

    /**
     * rf295: a creative player (or anything that can break the unbreakable) breaking loose ground sets it back into
     * what it was rather than deleting it, so quicksand can never be used to erase someone's block.
     */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                       boolean willHarvest, net.minecraft.world.level.material.FluidState fluid) {
        if (level instanceof ServerLevel sl && sand(level, pos) != null) {
            sand(level, pos).set(sl);
            return false;
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.jams.relicforge.client.vfx.Sand.bubble(level, pos, random));
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }
}
