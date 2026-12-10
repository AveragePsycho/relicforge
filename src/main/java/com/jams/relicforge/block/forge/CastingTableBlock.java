package com.jams.relicforge.block.forge;

import com.jams.relicforge.item.MoldItem;
import com.jams.relicforge.workshop.CastingService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * rf750: the Casting Table, where the mold sits. Use it with a mold to set the mold (swapping the one there); with an
 * empty hand to cast into it (the Casting Forge's game opens); sneaking, with anything in hand, to take the mold back
 * ({@link SneakTake}). rf779:
 * a casting still setting in the mold is taken out first by an empty hand (it would leave by itself in a moment).
 */
public class CastingTableBlock extends HeldItemsBlock {
    public CastingTableBlock(Properties properties, double[][] boxes) {
        super(properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CastingTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide() || type != com.jams.relicforge.registry.ModBlockEntities.CASTING_TABLE.get()) return null;
        return (l, p, s, be) -> CastingTableBlockEntity.serverTick(l, p, s, (CastingTableBlockEntity) be);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(level.getBlockEntity(pos) instanceof CastingTableBlockEntity table)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack held = player.getMainHandItem();
        ItemStack mold = table.get(0);
        // relic forging rework: a matrix sits there too; rf767: and an Exo Schematic, cast into its module.
        if (held.getItem() instanceof MoldItem || held.getItem() instanceof com.jams.relicforge.item.MatrixItem
                || held.getItem() instanceof com.jams.relicforge.item.IngotMoldItem // rf772
                || held.getItem() instanceof com.jams.relicforge.item.PartMoldItem // Assemblies
                || com.jams.relicforge.workshop.HearthPlan.schematic(held)) {
            table.set(0, held.split(1));
            if (!mold.isEmpty() && !player.getInventory().add(mold)) player.drop(mold, false);
            level.playSound(null, pos, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.7f, 1.2f);
            return InteractionResult.CONSUME;
        }
        if (!held.isEmpty()) return InteractionResult.PASS;
        if (!table.get(CastingTableBlockEntity.CAST).isEmpty()) {
            ItemStack cast = table.takeCast();
            if (!player.getInventory().add(cast)) player.drop(cast, false);
            level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.6f, 1.4f);
            return InteractionResult.CONSUME;
        }
        if (player instanceof ServerPlayer sp) CastingService.open(sp, pos);
        return InteractionResult.CONSUME;
    }

    /** Takes the mold off the table into the player's inventory, and any casting still setting in it first. */
    public static void takeMold(Level level, BlockPos pos, Player player, CastingTableBlockEntity table) {
        ItemStack cast = table.get(CastingTableBlockEntity.CAST).isEmpty() ? ItemStack.EMPTY : table.takeCast();
        ItemStack mold = table.get(0).copy();
        table.set(0, ItemStack.EMPTY);
        for (ItemStack s : new ItemStack[]{cast, mold}) {
            if (s.isEmpty()) continue;
            if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, s);
            else if (!player.getInventory().add(s)) player.drop(s, false);
        }
        level.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.6f, 1.2f);
    }

    /**
     * Jams 2026-11-09: sneak-use takes the mold off the table whatever is in hand. Vanilla skips a block's use when a
     * sneaking player holds an item, so this runs on the click event, before that.
     */
    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.jams.relicforge.RelicForge.MODID)
    public static final class SneakTake {
        private SneakTake() {}

        @net.minecraftforge.eventbus.api.SubscribeEvent
        public static void onUse(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
            Player player = event.getEntity();
            if (event.getHand() != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive()) return;
            Level level = event.getLevel();
            BlockPos pos = event.getPos();
            if (!(level.getBlockEntity(pos) instanceof CastingTableBlockEntity table) || table.get(0).isEmpty()) return;
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            if (!level.isClientSide()) takeMold(level, pos, player, table);
        }
    }

    /** Redstone: a comparator reads the table: 0 bare, 7 a mold waiting, 15 a casting setting in it. */
    @Override
    @SuppressWarnings("deprecation")
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof CastingTableBlockEntity table)) return 0;
        return !table.get(CastingTableBlockEntity.CAST).isEmpty() ? 15 : table.get(0).isEmpty() ? 0 : 7;
    }
}
