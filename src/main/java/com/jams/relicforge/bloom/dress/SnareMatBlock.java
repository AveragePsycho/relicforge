package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trap: a snare mat (thread G v3, Jams V3 A). Root loops over the floor. Walk onto it and they close: held fast for
 * 1.5 s, with a creak the Bloom hears 16 blocks off; then it lets you go and only drags for a while before it can close
 * again. Sneaking, you pick your way across slowly and it never closes.
 */
public class SnareMatBlock extends GrowthBlock {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 4, 16);
    private static final String HELD = "relicforge_snare_held";
    static final int HOLD = 30, REARM = 70;
    static final Vec3 HOLDING = new Vec3(0.02, 0.4, 0.02), PICKING = new Vec3(0.45, 1.0, 0.45);

    public SnareMatBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false));
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.DOWN;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!disturbs(e)) return;
        if (e.getY() > pos.getY() + 0.3) return;
        long now = level.getGameTime();
        long since = now - e.getPersistentData().getLong(HELD);
        if (since < HOLD) {
            e.makeStuckInBlock(state, HOLDING);
            return;
        }
        if (e.isSteppingCarefully() || since < REARM) {
            e.makeStuckInBlock(state, PICKING);
            return;
        }
        // both sides hold the body still; only the server makes the sound and the noise
        e.getPersistentData().putLong(HELD, now);
        e.makeStuckInBlock(state, HOLDING);
        if (level instanceof ServerLevel sl) {
            var s = BloomSounds.get("snare");
            if (s != null) level.playSound(null, pos, s, SoundSource.BLOCKS, 1.0f, 0.9f + level.random.nextFloat() * 0.2f);
            BloomNoise.make(sl, pos, 16, 0.35f);
        }
    }
}
