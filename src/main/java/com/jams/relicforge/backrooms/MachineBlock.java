package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A machine-shop machine in the Boiler Rooms (rf161), still running with nobody at it. The lathe, the table saw,
 * the bench grinder and the open flywheel catch whatever brushes them; the power press stamps on its own clock,
 * and stepping onto its die plate brings the ram down a moment later. {@link #ACTIVE}: a press ram that is down.
 */
public class MachineBlock extends BackroomsFurnitureBlock {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    /** Ticks a press ram stays down, and up between strokes (plus a little). */
    static final int DOWN = 6, UP = 34;

    public MachineBlock(Properties properties) {
        super(properties, null,
                Block.box(1, 0, 3, 15, 12, 13), // lathe (its chuck and bed inset: you get caught reaching in)
                Block.box(3, 0, 3, 13, 16, 13), // drill press pillar
                Block.box(2, 0, 2, 14, 12, 16), // drill head
                Block.box(1, 0, 1, 15, 12, 15), // table saw
                Block.box(0, 0, 0, 16, 3, 16), // press die plate
                Shapes.or(Block.box(3, 8, 3, 13, 16, 13)), // press ram, up
                Shapes.block(), // press crosshead
                Block.box(3, 0, 4, 13, 14, 12), // bench grinder
                Block.box(1, 0, 4, 15, 15, 12), // flywheel
                Block.box(0, 0, 3, 16, 16, 16)); // tool cabinet
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ACTIVE);
    }

    private static final VoxelShape RAM_DOWN = Block.box(3, 0, 3, 13, 16, 13);

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (piece(state) == Tile.MACH_PRESS_RAM && state.getValue(ACTIVE)) return RAM_DOWN;
        return super.getShape(state, level, pos, context);
    }

    /** How hard a running machine bites what touches it (0: it doesn't). */
    private static float bite(int piece) {
        return switch (piece) {
            case Tile.MACH_SAW -> 6;
            case Tile.MACH_FLYWHEEL -> 5;
            case Tile.MACH_LATHE -> 4;
            case Tile.MACH_GRINDER -> 3;
            default -> 0;
        };
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        float bite = bite(piece(state));
        if (bite <= 0 || level.isClientSide || !(entity instanceof LivingEntity living) || living.isSpectator()) return;
        if (living.hurt(ModDamageTypes.source(level, ModDamageTypes.MACHINERY, null), bite)) {
            PlantSound.play(level, pos, piece(state) == Tile.MACH_GRINDER ? SoundEvents.GRINDSTONE_USE : SoundEvents.PLAYER_ATTACK_SWEEP, 0.9f, 0.7f + level.random.nextFloat() * 0.2f);
            if (piece(state) == Tile.MACH_FLYWHEEL) {
                // The wheel flings you off it, the way it turns.
                Direction spin = state.getValue(FACING).getClockWise();
                living.push(spin.getStepX() * 0.6, 0.3, spin.getStepZ() * 0.6);
                living.hurtMarked = true;
            }
        }
    }

    /** Touching one from the side counts too: shapes stand in from the block's edge so walking into one is "inside". */
    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (level.isClientSide || piece(state) != Tile.MACH_PRESS_DIE) return;
        // The die plate feels the weight: the ram over it comes down in a moment.
        BlockPos ram = ram(level, pos);
        if (ram != null && !level.getBlockTicks().hasScheduledTick(ram, this)) level.scheduleTick(ram, this, 8);
    }

    /** The ram over a die plate (one or two blocks up), or null. */
    private BlockPos ram(Level level, BlockPos die) {
        for (int up = 1; up <= 3; up++) {
            BlockState s = level.getBlockState(die.above(up));
            if (s.is(this) && piece(s) == Tile.MACH_PRESS_RAM) return die.above(up);
        }
        return null;
    }

    /** A press set down by a shift starts its clock at once. */
    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide && !old.is(this) && piece(state) == Tile.MACH_PRESS_RAM && !level.getBlockTicks().hasScheduledTick(pos, this)) {
            level.scheduleTick(pos, this, 1 + level.random.nextInt(UP));
        }
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return piece(state) == Tile.MACH_PRESS_RAM;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // Start the press's clock (it runs on by itself from then on).
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 1 + random.nextInt(UP));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (piece(state) != Tile.MACH_PRESS_RAM) return;
        if (state.getValue(ACTIVE)) {
            level.setBlock(pos, state.setValue(ACTIVE, false), Block.UPDATE_CLIENTS);
            PlantSound.play(level, pos, SoundEvents.PISTON_CONTRACT, 0.8f, 0.6f);
            level.scheduleTick(pos, this, UP + random.nextInt(20));
            return;
        }
        level.setBlock(pos, state.setValue(ACTIVE, true), Block.UPDATE_CLIENTS);
        PlantSound.play(level, pos, SoundEvents.ANVIL_LAND, 0.9f, 0.5f + random.nextFloat() * 0.1f);
        PlantSound.play(level, pos, SoundEvents.PISTON_EXTEND, 0.8f, 0.5f);
        // The ram drives down through the gap to the die: whatever is in it is crushed. A plant's press (rf164) stands
        // over a belt instead and comes down on the goods riding it.
        BlockPos die = pos.below();
        while (die.getY() > pos.getY() - 3 && !(level.getBlockState(die).is(this) && piece(level.getBlockState(die)) == Tile.MACH_PRESS_DIE)) die = die.below();
        double floor = die.getY();
        if (!level.getBlockState(die).is(this) && level.getBlockState(pos.below(2)).getBlock() instanceof ProcessingBlock) {
            die = pos.below(2);
            floor = die.getY() + 0.75;
            BlockState goods = level.getBlockState(pos.below());
            if (goods.getBlock() instanceof ProductBlock) ProductBlock.stamp(level, pos.below(), goods);
        }
        AABB stroke = new AABB(die.getX() + 0.15, floor, die.getZ() + 0.15, die.getX() + 0.85, pos.getY(), die.getZ() + 0.85);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, stroke)) {
            if (e.isSpectator()) continue;
            e.hurt(ModDamageTypes.source(level, ModDamageTypes.MACHINERY, null), 14.0f);
            e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 0, 0.2));
            e.hurtMarked = true;
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()),
                die.getX() + 0.5, floor + 0.25, die.getZ() + 0.5, 12, 0.3, 0.05, 0.3, 0.1);
        level.scheduleTick(pos, this, DOWN);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int piece = piece(state);
        Vec3 c = Vec3.atCenterOf(pos);
        switch (piece) {
            case Tile.MACH_GRINDER -> {
                // Sparks off the wheels, both sides.
                Direction side = state.getValue(FACING).getClockWise();
                for (int s = -1; s <= 1; s += 2) {
                    if (random.nextInt(6) != 0) continue;
                    com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.FLICKER, SceneLook.MILL_SPARK, new Vec3(c.x + side.getStepX() * 0.35 * s, pos.getY() + 0.7, c.z + side.getStepZ() * 0.35 * s), new Vec3(c.x + side.getStepX() * 0.35 * s, pos.getY() + 0.7, c.z + side.getStepZ() * 0.35 * s).add(((random.nextDouble() - 0.5) * 0.2) * 12, (0.05) * 12, ((random.nextDouble() - 0.5) * 0.2) * 12), 0.3f, 1); // was ELECTRIC_SPARK
                }
                if (random.nextInt(6) == 0) PlantSound.local(level, pos, SoundEvents.GRINDSTONE_USE, 0.4f, 1.4f, random);
            }
            case Tile.MACH_SAW -> {
                if (random.nextInt(8) == 0) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.SPARKS, SceneLook.MILL_SPARK, new Vec3(c.x, pos.getY() + 0.85, c.z), new Vec3(c.x, pos.getY() + 0.85, c.z).add((0) * 12, (0.05) * 12, (0) * 12), 0.3f, 1); // was CRIT
                if (random.nextInt(10) == 0) PlantSound.local(level, pos, SoundEvents.MINECART_INSIDE, 0.15f, 1.8f, random);
            }
            case Tile.MACH_LATHE, Tile.MACH_FLYWHEEL, Tile.MACH_DRILL_HEAD -> {
                if (random.nextInt(8) == 0) PlantSound.local(level, pos, SoundEvents.MINECART_INSIDE, 0.12f, 0.6f, random);
            }
            case Tile.MACH_PRESS_RAM -> {
                if (state.getValue(ACTIVE) && random.nextInt(4) == 0) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(c.x, pos.getY() - 0.8, c.z), new Vec3(c.x, pos.getY() - 0.8, c.z).add((0) * 12, (0.02) * 12, (0) * 12), 0.3f, 1); // was SMOKE
            }
            default -> {}
        }
    }
}
