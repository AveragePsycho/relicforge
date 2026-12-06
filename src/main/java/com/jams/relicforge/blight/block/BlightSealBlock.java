package com.jams.relicforge.blight.block;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.blight.Holds;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A resin seal in a Hold (part 2): the way down to the next floor ({@link Kind#DOWN}), the way back up from a pocket
 * floor ({@link Kind#UP}), or a door on an Ossuary ({@link Kind#DOOR}). Sealed, nothing breaks it; its floor's Knot opens
 * it ({@link Holds#knotCut}). Open, a way down or up is a pit lined with light: crouch on it to go through. It stands in a gate of pillars and
 * glyphs under a lens (rf227), its light spiralling down into it (or up out of it).
 */
public class BlightSealBlock extends Block {
    public enum Kind implements StringRepresentable {
        DOWN, UP, DOOR,
        /** The way out of the Annex (part 5): an open pit on a Beachhead or where a site's boss died; crouch on it to go home. */
        EXIT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    private static final VoxelShape PIT = Block.box(0, 0, 0, 16, 2, 16);

    public BlightSealBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlightBlocks.ASPECT, 0).setValue(KIND, Kind.DOWN).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlightBlocks.ASPECT, KIND, OPEN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(OPEN) ? PIT : super.getShape(state, level, pos, ctx);
    }

    @Override
    @SuppressWarnings("deprecation")
    public float getDestroyProgress(BlockState state, net.minecraft.world.entity.player.Player player, BlockGetter level, BlockPos pos) {
        return 0; // only its Knot opens it
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        // Standing in the open pit (stepOn would see the block under it, the pit being so shallow).
        if (!level.isClientSide && e instanceof ServerPlayer p && state.getValue(OPEN) && state.getValue(KIND) != Kind.DOOR) {
            if (!p.isShiftKeyDown()) {
                Holds.hint(p, state);
                return;
            }
            // Not now, mid-move: once the move is done (a trip from here was undone into the void, see DimensionTravel.soon).
            Kind kind = state.getValue(KIND);
            BlockPos at = pos.immutable(); // the pos handed in is the mover's reused cursor, long moved on by then
            DimensionTravel.soon(p, () -> {
                BlockState now = level.getBlockState(at);
                if (p.level() != level || !now.is(this) || !now.getValue(OPEN) || now.getValue(KIND) != kind) {
                    com.jams.relicforge.RelicForge.LOGGER.warn("[Relicforge] seal at {}: {} moved off it or it changed ({}) before the trip",
                            at.toShortString(), p.getGameProfile().getName(), now);
                    return;
                }
                if (kind == Kind.EXIT) com.jams.relicforge.blight.annex.Breaches.leave(p, at);
                else Holds.travel(p, at, kind == Kind.DOWN);
            }, "a seal's trip");
        }
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity e) {
        // Standing on a shut way down: what opens it (rf227).
        if (!level.isClientSide && e instanceof ServerPlayer p && !state.getValue(OPEN) && state.getValue(KIND) == Kind.DOWN) Holds.hint(p, state);
        super.stepOn(level, pos, state, e);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(OPEN)) {
            for (int i = 0; i < 4; i++) BlightBlocks.flake(state, level, pos, random, 0.2 + random.nextDouble() * 2.5);
            if (state.getValue(KIND) != Kind.DOOR) com.jams.relicforge.client.vfx.SceneVfx.local(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5), new Vec3(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5).add((0) * 12, (0.06) * 12, (0) * 12), 0.3f, 1); // was END_ROD
        } else if (random.nextInt(8) == 0) {
            BlightBlocks.flake(state, level, pos, random, 1.05);
        }
    }
}
