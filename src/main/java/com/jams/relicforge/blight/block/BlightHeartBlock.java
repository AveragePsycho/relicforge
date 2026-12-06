package com.jams.relicforge.blight.block;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.Hives;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * A Hive's Heart: a pulsing core in a cradle of comb (step 4). Strike it and the whole territory turns on you; break
 * it and the Hive collapses ({@link Hives#heartGone}).
 */
public class BlightHeartBlock extends Block {
    /** Its Hive Lord lives nearby: it can't be broken (or blown up) until the Lord dies ({@link Hives}). */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty WARDED =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("warded");

    public BlightHeartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0).setValue(WARDED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT, WARDED);
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getDestroyProgress(BlockState state, Player player, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        return state.getValue(WARDED) ? 0 : super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public float getExplosionResistance(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        return state.getValue(WARDED) ? 3_600_000f : super.getExplosionResistance(state, level, pos, explosion);
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel server) Hives.heartStruck(server, pos, player);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server) Hives.breaking(server, pos, player);
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level instanceof ServerLevel server && !next.is(this)) Hives.heartGone(server, pos);
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        for (int i = 0; i < 2; i++) BlightBlocks.flake(state, level, pos, random, 0.5 + random.nextDouble() * 0.6);
        if (state.getValue(WARDED)) {
            // Warded: motes of its light drawn in from all round, as if held shut.
            for (int i = 0; i < 3; i++) {
                double a = random.nextDouble() * Math.PI * 2, b = random.nextDouble() * Math.PI - Math.PI / 2, r = 1.6;
                double x = Math.cos(a) * Math.cos(b) * r, y = Math.sin(b) * r, z = Math.sin(a) * Math.cos(b) * r;
                com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.SWIRL, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5 + x, pos.getY() + 0.5 + y, pos.getZ() + 0.5 + z), new Vec3(pos.getX() + 0.5 + x, pos.getY() + 0.5 + y, pos.getZ() + 0.5 + z).add((-x * 0.05) * 12, (-y * 0.05) * 12, (-z * 0.05) * 12), 0.3f, 1); // was REVERSE_PORTAL
            }
        }
    }
}
