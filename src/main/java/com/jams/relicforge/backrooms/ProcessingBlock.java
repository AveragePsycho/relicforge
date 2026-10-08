package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

/**
 * A processing line's fittings in the Boiler Rooms' plants (rf164), the {@code LINE_} parts of {@link Tile}. Belts run
 * the way they face and carry whatever stands on them (goods, items, you); the belt under the band saw cuts what passes
 * and whoever stands on it; the curtained hatch at the line's end swallows the goods ({@link ProductBlock} does the
 * moving); the chute in the ceiling drops fresh goods onto its belt on its own clock; the vats scald. The wrapped forms
 * hung from the rail and the strip curtains have nothing to stop you walking through them.
 */
public class ProcessingBlock extends BackroomsFurnitureBlock {
    /** How hard a belt pulls what stands on it each tick (blocks per tick, before friction). */
    static final double PULL = 0.025;
    /** Ticks between a chute's drops (plus up to as many again). */
    static final int FEED = 70;

    private static final VoxelShape FORM = Block.box(4, 0, 4, 12, 16, 12), CURTAIN = Block.box(0, 0, 7, 16, 16, 9);

    public ProcessingBlock(Properties properties) {
        super(properties, new int[] {0, 0, 0, 0, 0, 0, 0, 0, 6, 0},
                Block.box(0, 0, 0, 16, 15, 16), // belt
                Block.box(0, 0, 0, 16, 15, 16), // the belt under the band saw
                Shapes.block(), // the hatch's housing
                Shapes.block(), // its top
                Block.box(5, 11, 0, 11, 16, 16), // the overhead rail
                FORM, FORM, // a wrapped form on its hook, its lower half
                CURTAIN, // strip curtain
                Block.box(1, 0, 1, 15, 14, 15), // vat
                Block.box(3, 0, 3, 13, 16, 13)); // feed chute
    }

    /** Whether a state is a belt that carries goods (a plain belt or the saw's). */
    public static boolean carries(BlockState state) {
        return state.getBlock() instanceof ProcessingBlock && (piece(state) == Tile.LINE_BELT || piece(state) == Tile.LINE_BLADE);
    }

    private static boolean walkThrough(int piece) {
        return piece == Tile.LINE_FORM || piece == Tile.LINE_FORM_LOW || piece == Tile.LINE_CURTAIN;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return walkThrough(piece(state)) ? Shapes.empty() : getShape(state, level, pos, context);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        int piece = piece(state);
        if (piece == Tile.LINE_BELT || piece == Tile.LINE_BLADE) {
            // Both sides pull, so the belt carries a player as smoothly as anything else.
            if (entity.getY() >= pos.getY() + 0.85 && !entity.isSpectator()) {
                Direction d = state.getValue(FACING);
                entity.setDeltaMovement(entity.getDeltaMovement().add(d.getStepX() * PULL, 0, d.getStepZ() * PULL));
            }
            if (piece == Tile.LINE_BLADE && !level.isClientSide && entity instanceof LivingEntity living && !living.isSpectator()
                    && living.hurt(ModDamageTypes.source(level, ModDamageTypes.MACHINERY, null), 5.0f)) {
                level.playSound(null, pos, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.BLOCKS, 0.9f, 0.6f);
            }
        } else if (piece == Tile.LINE_VAT && !level.isClientSide && entity instanceof LivingEntity living && !living.isSpectator()
                && living.hurt(level.damageSources().hotFloor(), 3.0f)) {
            level.playSound(null, pos, SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.BLOCKS, 0.6f, 0.7f);
        }
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return piece(state) == Tile.LINE_CHUTE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // Start the chute's clock (it runs on by itself from then on).
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1 + random.nextInt(FEED));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (piece(state) != Tile.LINE_CHUTE) return;
        // Down through the gap under the chute to the belt; goods drop onto it if there is room.
        BlockPos at = pos.below();
        for (int i = 0; i < 4 && level.getBlockState(at).isAir(); i++) {
            if (carries(level.getBlockState(at.below()))) {
                level.setBlock(at, ModBlocks.LINE_GOODS.get().defaultBlockState()
                        .setValue(ProductBlock.VARIANT, BoilerLevel.chuteGoods(pos.getX(), pos.getY(), pos.getZ())), Block.UPDATE_ALL);
                level.playSound(null, at, SoundEvents.HONEY_BLOCK_FALL, SoundSource.BLOCKS, 1.0f, 0.5f + random.nextFloat() * 0.1f);
                level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.5f, 0.6f);
                break;
            }
            at = at.below();
        }
        level.scheduleTick(pos, this, FEED + random.nextInt(FEED));
    }

    private static final DustParticleOptions DRIP = new DustParticleOptions(new Vector3f(0.36f, 0.04f, 0.05f), 0.7f);

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Vec3 c = Vec3.atCenterOf(pos);
        switch (piece(state)) {
            case Tile.LINE_FORM_LOW -> {
                // It drips.
                if (random.nextInt(4) == 0) level.addParticle(DRIP, c.x + (random.nextDouble() - 0.5) * 0.3, pos.getY() - 0.3, c.z + (random.nextDouble() - 0.5) * 0.3, 0, -0.1, 0);
                if (random.nextInt(60) == 0) level.playLocalSound(c.x, c.y, c.z, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.3f, 0.5f, false);
            }
            case Tile.LINE_VAT -> {
                if (random.nextInt(2) == 0) level.addParticle(ParticleTypes.BUBBLE_POP, c.x + (random.nextDouble() - 0.5) * 0.7, pos.getY() + 0.85, c.z + (random.nextDouble() - 0.5) * 0.7, 0, 0.02, 0);
                if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.CLOUD, c.x + (random.nextDouble() - 0.5) * 0.6, pos.getY() + 0.9, c.z + (random.nextDouble() - 0.5) * 0.6, 0, 0.03, 0);
                if (random.nextInt(12) == 0) level.playLocalSound(c.x, c.y, c.z, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.4f, 0.6f, false);
            }
            case Tile.LINE_BLADE -> {
                if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.CRIT, c.x, pos.getY() + 1.2, c.z, 0, 0.05, 0);
                if (random.nextInt(8) == 0) level.playLocalSound(c.x, c.y, c.z, SoundEvents.MINECART_INSIDE, SoundSource.BLOCKS, 0.15f, 1.9f, false);
            }
            case Tile.LINE_BELT -> {
                if (random.nextInt(24) == 0) level.playLocalSound(c.x, c.y, c.z, SoundEvents.MINECART_INSIDE, SoundSource.BLOCKS, 0.06f, 0.5f, false);
            }
            default -> {}
        }
    }
}
