package com.jams.relicforge.compat.create;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The Mana Brazier (Create integration, layer 2): a brass firebox set against a frame block with a Conduit carved on it.
 * It draws Mana off that network (rune.ManaSink) and heats what stands on it the way a Blaze Burner does: it carries
 * Create's own HEAT_LEVEL, so a Basin above reads it, and it is a BoilerHeater for Steam Engine boilers. Kindled by
 * default; used with an empty hand it turns to seething (and back), at three times the Mana. Its grate glows by its heat.
 */
public class ManaBrazierBlock extends Block implements EntityBlock {
    public static final BooleanProperty FIERCE = BooleanProperty.create("fierce");

    public ManaBrazierBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.NONE).setValue(FIERCE, false));
    }

    /** Drops itself from code: a loot table would name an item that is only registered with Create,
     *  and loot tables can't carry a mod_loaded condition on 1.20.1, so it would fail to load without Create. */
    @Override
    @SuppressWarnings("deprecation")
    public java.util.List<net.minecraft.world.item.ItemStack> getDrops(BlockState state,
            net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return java.util.List.of(new net.minecraft.world.item.ItemStack(this));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlazeBurnerBlock.HEAT_LEVEL, FIERCE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            boolean fierce = !state.getValue(FIERCE);
            level.setBlock(pos, state.setValue(FIERCE, fierce), Block.UPDATE_ALL);
            level.playSound(null, pos, fierce ? SoundEvents.FIRECHARGE_USE : SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, fierce ? 1.2f : 1.6f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ManaBrazierBlockEntity(CreateKinetics.MANA_BRAZIER_BE.get(), pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != CreateKinetics.MANA_BRAZIER_BE.get()) return null;
        return (l, p, s, be) -> ((ManaBrazierBlockEntity) be).serverTick();
    }

    /** Boiler heat as Create's Blaze Burner gives it: none, 1 kindled, 2 seething. */
    static int boilerHeat(BlockState state) {
        if (!state.hasProperty(BlazeBurnerBlock.HEAT_LEVEL)) return -1;
        HeatLevel h = state.getValue(BlazeBurnerBlock.HEAT_LEVEL);
        return h == HeatLevel.SEETHING ? 2 : h.isAtLeast(HeatLevel.FADING) ? 1 : -1;
    }

    /** Light by heat. */
    static int light(BlockState state) {
        HeatLevel h = state.getValue(BlazeBurnerBlock.HEAT_LEVEL);
        return h == HeatLevel.SEETHING ? 15 : h.isAtLeast(HeatLevel.FADING) ? 12 : 0;
    }
}
