package com.jams.relicforge.withheld.stacks.puzzle;

import com.jams.relicforge.withheld.stacks.Rooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

import java.util.List;

/**
 * A strand peg (V4's wing, the Loom): tie a strand to it and the strand runs to every other tied peg in the room. Each
 * slips loose a while after it's tied, unless the figure is closed first: every peg in the room tied at once. Then it
 * holds, and the woven screens part.
 */
public class StrandPegBlock extends Block {
    public static final BooleanProperty TIED = BooleanProperty.create("tied");
    /** How many glints a strand has held for; it slips at {@link #SLIPS}. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty HELD =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("held", 0, 15);
    /** Ticks between the strand's glints, and the glints it holds on its own (15 s). */
    static final int GLINT = 20, SLIPS = 15;
    static final DustParticleOptions STRAND = new DustParticleOptions(new Vector3f(0.62f, 0.66f, 0.76f), 0.8f);
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 12, 11);

    public StrandPegBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(TIED, false).setValue(HELD, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(TIED, HELD);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    static boolean closed(Level level, List<BlockPos> pegs) {
        for (BlockPos q : pegs) if (!level.getBlockState(q).getValue(TIED)) return false;
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        if (state.getValue(TIED)) return InteractionResult.CONSUME;
        level.setBlock(pos, state.setValue(TIED, true).setValue(HELD, 0), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1f, 1.2f);
        level.scheduleTick(pos, this, GLINT);
        List<BlockPos> pegs = Rooms.find(level, pos, s -> s.getBlock() instanceof StrandPegBlock);
        if (closed(level, pegs)) {
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_HARP.value(), SoundSource.BLOCKS, 1.2f, 0.5f);
            Rooms.open(sl, pos, SoundEvents.WOOL_BREAK);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(TIED)) return;
        List<BlockPos> pegs = Rooms.find(level, pos, s -> s.getBlock() instanceof StrandPegBlock);
        // The strand runs from here to each other tied peg.
        Vec3 a = Vec3.atCenterOf(pos).add(0, 0.2, 0);
        for (BlockPos q : pegs) {
            if (q.equals(pos) || !level.getBlockState(q).getValue(TIED) || q.asLong() < pos.asLong()) continue;
            Vec3 b = Vec3.atCenterOf(q).add(0, 0.2, 0);
            int n = (int) Math.min(40, a.distanceTo(b) * 2);
            for (int i = 1; i < n; i++) {
                Vec3 p = a.lerp(b, i / (double) n);
                level.sendParticles(STRAND, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
        if (closed(level, pegs)) {   // the figure holds
            level.scheduleTick(pos, this, GLINT * 3);
            return;
        }
        int held = state.getValue(HELD) + 1;
        if (held >= SLIPS) {
            level.setBlock(pos, state.setValue(TIED, false).setValue(HELD, 0), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.8f, 1.4f);
            return;
        }
        level.setBlock(pos, state.setValue(HELD, held), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, GLINT);
    }
}
