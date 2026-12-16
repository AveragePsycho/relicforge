package com.jams.relicforge.bloom.dress;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Trap: a crier cap (thread G v3, Jams V3 A). A pale fleshy trumpet in a room's middle. When a player comes within
 * {@link #RANGE} blocks without sneaking it swells for a second ({@link #SWELL}, its own sound) and then cries: a wail
 * the Bloom hears 48 blocks off. Hitting or shooting it while it swells (or any time) bursts it quietly. Once it has
 * cried it rests a few seconds. It checks for players twice a second, on scheduled ticks.
 */
public class CrierCapBlock extends GrowthBlock {
    public static final BooleanProperty SWELL = BooleanProperty.create("swell");
    static final double RANGE = 5;
    static final int LOOK = 10, SWELLING = 20, REST = 120;
    static final double NOISE = 48;
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 12, 12), SWOLLEN = Block.box(2, 0, 2, 14, 15, 14);

    public CrierCapBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ASHEN, false).setValue(SWELL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SWELL);
    }

    @Override
    protected Direction support(BlockState state) {
        return Direction.DOWN;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(SWELL) ? SWOLLEN : SHAPE;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!old.is(this) && !level.isClientSide) level.scheduleTick(pos, this, LOOK + level.random.nextInt(LOOK));
    }

    /** A cap whose scheduled look was lost (an old save, a cut-off tick list) starts looking again. */
    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, LOOK);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(SWELL)) {
            level.setBlock(pos, state.setValue(SWELL, false), Block.UPDATE_CLIENTS);
            var s = BloomSounds.get("crier_cry");
            if (s != null) level.playSound(null, pos, s, SoundSource.BLOCKS, 3.0f, 0.9f + random.nextFloat() * 0.15f);
            BloomNoise.make(level, pos, NOISE, 0.8f);
            level.scheduleTick(pos, this, REST);
            return;
        }
        if (someoneNear(level, pos)) {
            level.setBlock(pos, state.setValue(SWELL, true), Block.UPDATE_CLIENTS);
            var s = BloomSounds.get("crier_swell");
            if (s != null) level.playSound(null, pos, s, SoundSource.BLOCKS, 1.0f, 0.95f + random.nextFloat() * 0.1f);
            level.scheduleTick(pos, this, SWELLING);
            return;
        }
        level.scheduleTick(pos, this, LOOK);
    }

    static boolean someoneNear(ServerLevel level, BlockPos pos) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isSteppingCarefully() || !p.isAlive()) continue;
            if (p.distanceToSqr(cx, cy, cz) <= RANGE * RANGE) return true;
        }
        return false;
    }

    @Override
    public void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level instanceof ServerLevel sl) hush(sl, pos);
    }

    @Override
    public void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel sl) hush(sl, hit.getBlockPos());
    }

    /** Burst quietly: gone, a wet pop, no cry. */
    static void hush(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof CrierCapBlock)) return;
        level.removeBlock(pos, false);
        level.playSound(null, pos, BloomSounds.SAC_BURST.get(), SoundSource.BLOCKS, 0.5f, 1.3f);
    }
}
