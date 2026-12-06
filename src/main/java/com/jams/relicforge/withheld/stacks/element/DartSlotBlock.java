package com.jams.relicforge.withheld.stacks.element;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;

/**
 * A slot in a wall that spits a bolt straight out across the room on a beat (rf797): it clicks, its mouth smokes, and
 * a few ticks later the bolt crosses to the first solid block, hurting what's in its line. Each slot keeps its own
 * place in the beat by where it stands, so a gallery of them is a rhythm to read. No arrows are left lying about.
 */
public class DartSlotBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty COCKED = BooleanProperty.create("cocked");
    /** Ticks a full beat takes, and the warning before the bolt; how far it flies; how much it hurts. */
    static final int BEAT = 56, WARN = 9, REACH = 14;
    static final float HURT = 5f;
    /** Slots sleep while no player is this near. */
    static final int NEAR = 28;

    public DartSlotBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(COCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, COCKED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    /** Each slot's place in the beat: slots along a wall fire in a run, one after the next. */
    static int wait(BlockPos pos) {
        return 1 + Math.floorMod((pos.getX() + pos.getZ()) * 8 + pos.getY() * 20, BEAT - WARN);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, wait(pos));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Direction f = state.getValue(FACING);
        if (!state.getValue(COCKED)) {
            if (level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, NEAR, false) == null) {
                level.scheduleTick(pos, this, BEAT);
                return;
            }
            level.setBlock(pos, state.setValue(COCKED, true), Block.UPDATE_CLIENTS);
            level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.5f, 1.6f);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, new Vec3(pos.getX() + 0.5 + f.getStepX() * 0.6, pos.getY() + 0.5, pos.getZ() + 0.5 + f.getStepZ() * 0.6), 0.2f, 1); // was SMOKE
            level.scheduleTick(pos, this, WARN);
            return;
        }
        level.setBlock(pos, state.setValue(COCKED, false), Block.UPDATE_CLIENTS);
        int far = 0;
        BlockPos.MutableBlockPos m = pos.mutable();
        while (far < REACH && level.getBlockState(m.move(f)).getCollisionShape(level, m).isEmpty()) far++;
        if (far > 0) {
            AABB line = new AABB(pos.relative(f)).expandTowards(f.getStepX() * (far - 1), 0, f.getStepZ() * (far - 1)).deflate(0.3, 0.3, 0.3)
                    .inflate(Math.abs(f.getStepX()) * 0.3, 0, Math.abs(f.getStepZ()) * 0.3);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, line)) e.hurt(level.damageSources().magic(), HURT);
            for (int i = 1; i <= far; i++)
                SceneFx.play(level, SceneVerb.SPARKS, SceneLook.HOUSE_INK, new Vec3(pos.getX() + 0.5 + f.getStepX() * i, pos.getY() + 0.5, pos.getZ() + 0.5 + f.getStepZ() * i), 0.45f, 1); // was CRIT
        }
        level.playSound(null, pos, SoundEvents.ARROW_SHOOT, SoundSource.BLOCKS, 0.7f, 1.3f);
        level.scheduleTick(pos, this, BEAT - WARN);
    }
}
