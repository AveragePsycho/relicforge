package com.jams.relicforge.withheld.stacks.puzzle;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * A plating press over the line (V6's wing, the Plating Shop): it slams its head down into the block under it and
 * lifts it again, over and over, each press on its own beat. Its head hurts and throws back whatever it catches.
 */
public class PressBlock extends Block {
    /** Ticks a full beat takes, and how long the head stays down; how much a slam hurts. */
    static final int BEAT = 50, DOWN = 14;
    static final float HURT = 6f;

    public PressBlock(Properties p) {
        super(p);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, wait(pos));
    }

    /** Each press keeps its own place in the beat, by where it stands. */
    static int wait(BlockPos pos) {
        return 1 + Math.floorMod(pos.getX() * 7 + pos.getZ() * 13, BEAT - DOWN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        BlockPos head = pos.below();
        BlockState there = level.getBlockState(head);
        if (there.is(ModBlocks.PRESS_HEAD.get())) {
            level.setBlock(head, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.7f, 0.6f);
            level.scheduleTick(pos, this, BEAT - DOWN);
            return;
        }
        if (there.isAir()) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(head))) {
                e.hurt(level.damageSources().anvil(null), HURT);
                e.push(-e.getDeltaMovement().x * 2, 0.3, -e.getDeltaMovement().z * 2);
                e.hurtMarked = true;
            }
            level.setBlock(head, ModBlocks.PRESS_HEAD.get().defaultBlockState(), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.7f, 0.5f);
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.MILL_SPARK, new Vec3(head.getX() + 0.5, head.getY() + 0.1, head.getZ() + 0.5), 0.45f, 3); // was CRIT
        }
        level.scheduleTick(pos, this, DOWN);
    }
}
