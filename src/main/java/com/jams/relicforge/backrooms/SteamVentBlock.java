package com.jams.relicforge.backrooms;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * A floor grate in the boiler rooms (rf150) that now and then blows a jet of steam: a hiss, then a couple
 * of seconds of scalding vapour that hurts and shoves up whatever stands over it. Between bursts it only
 * breathes a wisp now and then, so you learn to read them. {@link #BURST}: 0 at rest, else the burst's
 * stage counting up.
 */
public class SteamVentBlock extends Block {
    public static final IntegerProperty BURST = IntegerProperty.create("burst", 0, 8);
    /** Ticks between a burst's stages: eight stages, about two seconds. */
    static final int STAGE = 5;

    public SteamVentBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BURST, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BURST);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return state.getValue(BURST) == 0;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(2) != 0) return; // every couple of minutes, on average
        level.setBlock(pos, state.setValue(BURST, 1), Block.UPDATE_CLIENTS);
        level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 1.0f, 0.5f + random.nextFloat() * 0.2f);
        level.scheduleTick(pos, this, STAGE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int stage = state.getValue(BURST);
        if (stage == 0) return;
        AABB jet = new AABB(pos.above()).expandTowards(0, 1.5, 0).inflate(-0.1, 0, -0.1);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, jet)) {
            e.hurt(level.damageSources().hotFloor(), 2.0f);
            e.push(0, 0.25, 0);
            e.hurtMarked = true;
        }
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5), 0.225f, 2); // was CLOUD
        if (stage % 3 == 1) level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7f, 0.6f);
        level.setBlock(pos, state.setValue(BURST, stage >= 8 ? 0 : stage + 1), Block.UPDATE_CLIENTS);
        if (stage < 8) level.scheduleTick(pos, this, STAGE);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(BURST) == 0 && random.nextInt(12) == 0) {
            com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.BOILER_STEAM, new Vec3(pos.getX() + 0.3 + random.nextDouble() * 0.4, pos.getY() + 1.02, pos.getZ() + 0.3 + random.nextDouble() * 0.4), new Vec3(pos.getX() + 0.3 + random.nextDouble() * 0.4, pos.getY() + 1.02, pos.getZ() + 0.3 + random.nextDouble() * 0.4).add((0) * 12, (0.02) * 12, (0) * 12), 0.3f, 1); // was WHITE_ASH
        }
    }
}
