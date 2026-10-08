package com.jams.relicforge.block;

import com.jams.relicforge.realm.RealmService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The rune a fold realm left where its space was taken (rf58 to rf139). Folds no longer leave one
 * (rf142: the relic panel shows where a threshold is, and it only got in the way), so any still
 * standing in an old world takes itself away on a random tick; used first, it steps you in as before.
 * Kept registered so old worlds load cleanly.
 */
public class FoldThresholdBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    public FoldThresholdBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) RealmService.useThreshold(sp, pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.removeBlock(pos, false);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) != 0) return;
        double a = random.nextDouble() * Math.PI * 2, r = 0.4 + random.nextDouble() * 0.6;
        level.addParticle(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5 + Math.cos(a) * r, pos.getY() + 0.1, pos.getZ() + 0.5 + Math.sin(a) * r,
                0, 0.02 + random.nextDouble() * 0.03, 0);
    }
}
