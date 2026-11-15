package com.jams.relicforge.backrooms;

import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * An office door set flush in a Backrooms wall. Nearly all of them are locked; now and then one
 * isn't, and it opens onto where you came from ({@link #EXIT}), or onto another level of the
 * Backrooms ({@link #PASSAGE}, rf150). They look the same: you have to try them. The deeper levels
 * hang their own doors (a stairwell's, a boiler room's, a changing room's) on this same block.
 */
public class OfficeDoorBlock extends Block {

    // Plan 07 (block feel): turns with a structure or schematic (block.Turn).
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState rotate(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Rotation rotation) {
        return com.jams.relicforge.block.Turn.rotate(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.level.block.state.BlockState mirror(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.Mirror mirror) {
        return com.jams.relicforge.block.Turn.mirror(state, mirror);
    }
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** The side the door is on; from behind it's just wallpaper ({@link #PATTERN}). */
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty EXIT = BooleanProperty.create("exit");
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty PATTERN = WallpaperBlock.PATTERN;
    /** Hung upside down (the upside-down room). */
    public static final BooleanProperty FLIPPED = BooleanProperty.create("flipped");
    /** Opens onto another level (see {@link BackroomsPassages}). */
    public static final BooleanProperty PASSAGE = BooleanProperty.create("passage");

    public OfficeDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(FACING, net.minecraft.core.Direction.SOUTH).setValue(EXIT, false)
                .setValue(PATTERN, 0).setValue(FLIPPED, false).setValue(PASSAGE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HALF, FACING, EXIT, PATTERN, FLIPPED, PASSAGE);
    }

    /**
     * Door tells (Backrooms audit E, BR8 A), never explained: under an exit a thin line of daylight and now and then a bird;
     * under a passage the light of the level it opens onto and a whisper of that level's sound. A locked door shows nothing.
     * Client side only, from the blockstate (a passage's level as BackroomsPassages.destination works it out).
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER || !(state.getValue(EXIT) || state.getValue(PASSAGE))) return;
        net.minecraft.core.Direction out = state.getValue(FACING);
        int rgb;
        net.minecraft.sounds.SoundEvent whisper;
        float pitch;
        if (state.getValue(EXIT) && com.jams.relicforge.plenum.PlantDoors.plantDoor(level, pos)) {
            // Nether step 2: a staff door onto the plant: a firebox's glow under it, and its crackle.
            rgb = 0xFF5A10;
            whisper = SoundEvents.BLASTFURNACE_FIRE_CRACKLE;
            pitch = 0.6f;
            plantTell(level, pos, out, random);
        } else if (state.getValue(EXIT)) {
            rgb = 0xFFF4D6;
            whisper = SoundEvents.PARROT_AMBIENT;
            pitch = 1.8f;
        } else {
            BackroomsLevels.Def here = BackroomsLevels.of(level);
            String to = here == null ? null : BackroomsPassages.destination(here.id(), pos);
            if (to == null) return;
            rgb = com.jams.relicforge.core.backrooms.FloorStock.colour(to);
            whisper = whisper(to);
            pitch = 0.7f;
        }
        if (random.nextInt(3) == 0) {
            // A sliver of light along the gap under the door, on its face side.
            double along = random.nextDouble() - 0.5;
            double x = pos.getX() + 0.5 + out.getStepX() * 0.53 + out.getStepZ() * along * 0.8;
            double z = pos.getZ() + 0.5 + out.getStepZ() * 0.53 + out.getStepX() * along * 0.8;
            org.joml.Vector3f c = new org.joml.Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
            level.addParticle(new net.minecraft.core.particles.DustParticleOptions(c, 0.45f), x, pos.getY() + 0.04, z,
                    out.getStepX() * 0.01, 0, out.getStepZ() * 0.01);
        }
        if (random.nextInt(500) == 0) {
            level.playLocalSound(pos.getX() + 0.5 + out.getStepX() * 0.5, pos.getY() + 0.1, pos.getZ() + 0.5 + out.getStepZ() * 0.5,
                    whisper, SoundSource.BLOCKS, 0.12f, pitch, false);
        }
    }

    /**
     * rf603: a staff door runs hot, so it reads at a glance from a plain exit: a brighter glow along the gap, embers spat
     * out onto the floor, and a heat draught of smoke curling up the face of the door, with a firebox's crackle more often.
     */
    private static void plantTell(Level level, BlockPos pos, net.minecraft.core.Direction out, net.minecraft.util.RandomSource random) {
        double along = random.nextDouble() - 0.5;
        double x = pos.getX() + 0.5 + out.getStepX() * 0.55 + out.getStepZ() * along * 0.8;
        double z = pos.getZ() + 0.5 + out.getStepZ() * 0.55 + out.getStepX() * along * 0.8;
        level.addParticle(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1f, 0.55f, 0.15f), 0.7f),
                x, pos.getY() + 0.05, z, out.getStepX() * 0.02, 0, out.getStepZ() * 0.02);
        if (random.nextInt(6) == 0) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, x, pos.getY() + 0.04, z,
                    out.getStepX() * 0.015, 0.005, out.getStepZ() * 0.015);
        }
        if (random.nextInt(14) == 0) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA, x, pos.getY() + 0.1, z, 0, 0, 0);
        }
        if (random.nextInt(4) == 0) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, x + out.getStepX() * 0.1, pos.getY() + 0.1 + random.nextDouble() * 0.3,
                    z + out.getStepZ() * 0.1, out.getStepX() * 0.01, 0.03, out.getStepZ() * 0.01);
        }
        if (random.nextInt(160) == 0) {
            level.playLocalSound(pos.getX() + 0.5 + out.getStepX() * 0.5, pos.getY() + 0.1, pos.getZ() + 0.5 + out.getStepZ() * 0.5,
                    SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.35f, 0.7f, false);
        }
    }

    /** The faint sound through a passage door: something of the level on the other side. */
    private static net.minecraft.sounds.SoundEvent whisper(String level) {
        return switch (level) {
            case "boiler_rooms" -> SoundEvents.BLASTFURNACE_FIRE_CRACKLE;
            case "pool_rooms", "abyss" -> SoundEvents.WATER_AMBIENT;
            case "mall" -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case "hotel" -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case "school" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "library" -> SoundEvents.BOOK_PAGE_TURN;
            case "parkade" -> SoundEvents.MINECART_RIDING;
            default -> SoundEvents.BEACON_AMBIENT;
        };
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (state.getValue(EXIT)) {
            // Asks Leave / Stay first; the answer comes back as a packet, well clear of this click.
            LeaveConfirm.ask(sp, pos, () -> {
                if (!level.getBlockState(pos).is(this) || !level.getBlockState(pos).getValue(EXIT)) return;
                LevelDoors.play(level, pos, true, SoundSource.BLOCKS, 0.8f);
                com.jams.relicforge.blight.LedgerErrands.escaped(sp); // rf234
                BlockPos lower = level.getBlockState(pos).getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
                if (com.jams.relicforge.plenum.PlantDoors.plantDoor(level, lower) && com.jams.relicforge.plenum.PlantDoors.through(sp)) return;
                DimensionTravel.returnHome(sp);
            });
        } else if (state.getValue(PASSAGE) && level instanceof net.minecraft.server.level.ServerLevel sl) {
            BlockPos lower = state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
            // A door in a seep (rf153), out in the world: it opens onto the Lobby.
            Runnable go = Backrooms.inside(sl) ? () -> BackroomsPassages.through(sp, sl, lower) : () -> Backrooms.drop(sp, Backrooms.Cause.SEEPAGE);
            sp.server.tell(new net.minecraft.server.TickTask(sp.server.getTickCount() + 1, go));
        } else {
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 0.6f + level.random.nextFloat() * 0.2f);
        }
        return InteractionResult.CONSUME;
    }
}
