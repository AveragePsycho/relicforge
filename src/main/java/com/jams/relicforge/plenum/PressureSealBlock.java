package com.jams.relicforge.plenum;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Valve Hall's sealed door (design 3.3), in the valve room's floor over the control room: a pressure door nobody can
 * break or pry. It opens when the valve wall's needles all stand at the mark (plenum.Halls), and is only a rim then, the
 * ladder running on down through it. From underneath (someone come in by a staff door) it opens by hand, like a crash bar.
 */
public class PressureSealBlock extends Block {
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    private static final VoxelShape RIM = Shapes.or(box(0, 12, 0, 16, 16, 2), box(0, 12, 14, 16, 16, 16),
            box(0, 12, 2, 2, 16, 14), box(14, 12, 2, 16, 16, 14));

    public PressureSealBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? RIM : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.InteractionResult use(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                     net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (state.getValue(OPEN)) return net.minecraft.world.InteractionResult.PASS;
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            if (player.getEyeY() < pos.getY()) Halls.pushSeal(sl, pos);
            else level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.HATCH, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 0.5f);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource rng) {
        // Shut, it weeps a little steam round its rim: something's held back behind it.
        if (state.getValue(OPEN) || rng.nextInt(6) != 0) return;
        double x = pos.getX() + (rng.nextBoolean() ? 0.05 : 0.95), z = pos.getZ() + rng.nextDouble();
        if (rng.nextBoolean()) {
            double t = x;
            x = pos.getX() + rng.nextDouble();
            z = pos.getZ() + (t - pos.getX() < 0.5 ? 0.05 : 0.95);
        }
        com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.PIPE_HEAT, new Vec3(x, pos.getY() + 1.02, z), new Vec3(x, pos.getY() + 1.02, z).add((0) * 12, (0.02) * 12, (0) * 12), 0.3f, 1); // was WHITE_ASH
    }
}
