package com.jams.relicforge.blight.annex;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Breach Gate (part 5, section 3): set into the floor anywhere in your world. Use a Breach Key on it and it opens for
 * a minute onto a fresh region of the Annex, its seal's gate growing round it; crouch on it while it's open to go
 * through. Everyone who goes through it while it's open lands in the same region.
 */
public class BreachGateBlock extends Block {
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    private static final VoxelShape PIT = Block.box(0, 0, 0, 16, 2, 16);

    public BreachGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(OPEN) ? PIT : super.getShape(state, level, pos, ctx);
    }

    /** Empty-handed on a shut gate: a party member whose things wait in a cache goes back for them, no key needed. */
    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.world.InteractionResult use(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                     net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
        if (state.getValue(OPEN) || !player.getItemInHand(hand).isEmpty()) return net.minecraft.world.InteractionResult.PASS;
        if (level.isClientSide) return net.minecraft.world.InteractionResult.SUCCESS;
        if (!(level instanceof net.minecraft.server.level.ServerLevel sl) || !(player instanceof ServerPlayer p) || level.dimension().equals(Breaches.ANNEX))
            return net.minecraft.world.InteractionResult.PASS;
        if (Breaches.of(sl.getServer()).reopenFor(sl, pos, p)) return net.minecraft.world.InteractionResult.CONSUME;
        // Secrets step 10: while the world's word isn't cut into the frame, the frame takes it.
        if (com.jams.relicforge.secret.DeepSeals.gatePanel(p, pos)) return net.minecraft.world.InteractionResult.CONSUME;
        p.displayClientMessage(Component.translatable("annex.relicforge.gate_shut"), true);
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (level.isClientSide || !(e instanceof ServerPlayer p) || !state.getValue(OPEN)) return;
        if (p.isShiftKeyDown()) {
            // once the move is done, never mid-move (DimensionTravel.soon)
            BlockPos at = pos.immutable(); // the pos handed in is the mover's reused cursor
            com.jams.relicforge.dimension.DimensionTravel.soon(p, () -> {
                if (p.level() == level && level.getBlockState(at).is(this) && level.getBlockState(at).getValue(OPEN)) Breaches.enter(p, at);
                else com.jams.relicforge.RelicForge.LOGGER.warn("[Relicforge] Breach Gate at {}: {} moved off it or it shut before the trip",
                        at.toShortString(), p.getGameProfile().getName());
            }, "a Breach Gate's trip");
        } else if (p.tickCount % 40 == 0) p.displayClientMessage(Component.translatable("annex.relicforge.gate_hint"), true);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity e) {
        if (!level.isClientSide && e instanceof ServerPlayer p && !state.getValue(OPEN) && p.tickCount % 40 == 0)
            p.displayClientMessage(Component.translatable("annex.relicforge.gate_shut"), true);
        super.stepOn(level, pos, state, e);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(OPEN)) {
            com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5), new Vec3(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5).add((0) * 12, (0.06) * 12, (0) * 12), 0.3f, 1); // was END_ROD
        } else if (random.nextInt(6) == 0) {
            com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.SWIRL, SceneLook.CHITIN, new Vec3(pos.getX() + random.nextDouble(), pos.getY() + 1.05, pos.getZ() + random.nextDouble()), new Vec3(pos.getX() + random.nextDouble(), pos.getY() + 1.05, pos.getZ() + random.nextDouble()).add((0) * 12, (0.02) * 12, (0) * 12), 0.3f, 1); // was REVERSE_PORTAL
        }
    }
}
