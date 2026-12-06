package com.jams.relicforge.withheld.stacks.element;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The staff kettle in a wing's rest room (rf797): a few cups to a growth. A cup mends whoever takes it over the next
 * ten seconds and settles their stomach. Empty, it only rattles. It steams while there's a cup left in it.
 */
public class KettleBlock extends Block {
    public static final IntegerProperty CUPS = IntegerProperty.create("cups", 0, 4);
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 10, 13);

    public KettleBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(CUPS, 4));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(CUPS);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(CUPS) > 0 && random.nextInt(4) == 0)
            // steam off the spout (was a vanilla CAMPFIRE_COSY_SMOKE)
            com.jams.relicforge.client.vfx.SceneVfx.local(level, com.jams.relicforge.core.visual.SceneVerb.JET,
                    com.jams.relicforge.core.visual.SceneLook.HOUSE_INK, new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 0.75, pos.getZ() + 0.5),
                    new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5), 0.2f, 1);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel)) return InteractionResult.SUCCESS;
        int cups = state.getValue(CUPS);
        if (cups == 0 || player.hasEffect(MobEffects.REGENERATION)) {
            level.playSound(null, pos, SoundEvents.LANTERN_HIT, SoundSource.BLOCKS, 0.6f, cups == 0 ? 0.6f : 1.2f);
            return InteractionResult.CONSUME;
        }
        level.setBlock(pos, state.setValue(CUPS, cups - 1), Block.UPDATE_ALL);
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
        player.getFoodData().eat(4, 0.6f);
        player.removeEffect(MobEffects.HUNGER);
        player.removeEffect(MobEffects.POISON);
        level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.8f, 0.8f);
        level.playSound(null, pos, SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6f, 1f);
        return InteractionResult.CONSUME;
    }
}
