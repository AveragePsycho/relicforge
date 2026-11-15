package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * A floor's Lost Property (rf281; Jams, 91A): a filing cabinet with a LOST PROPERTY label in the Lobby, a lost-ticket kiosk
 * on the Parkade, a foreman's locker in the Boiler Rooms, and so on, {@link #FLOOR} in core.backrooms.FloorStock order.
 * Opened, it hands over one relic built around one of the floor's two finds (Uncommon, sometimes Rare) and stays
 * {@link #EMPTY} until its region shuffles away. backrooms.LostProperty places them. Polish audit P8: it also hands back
 * what you had on you when you died in here (backrooms.LostBelongings), and each player takes a find of their own from it
 * once (audit BR6/B), so it shows full to everyone else.
 */
public class LostPropertyBlock extends HorizontalDirectionalBlock {
    public static final IntegerProperty FLOOR = IntegerProperty.create("floor", 0, 7);
    public static final BooleanProperty EMPTY = BooleanProperty.create("empty");

    /** The chance a Lost Property also holds a Staff Key tagged with its floor. */
    public static final double KEY_CHANCE = 0.08;

    public LostPropertyBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(FLOOR, 0).setValue(EMPTY, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLOOR, EMPTY);
    }

    /** The floor a container's FLOOR number stands for. */
    public static FloorStock.Floor floor(BlockState state) {
        List<FloorStock.Floor> all = new ArrayList<>(FloorStock.all());
        return all.get(Math.min(all.size() - 1, state.getValue(FLOOR)));
    }

    /** A container for {@code floor}, facing {@code facing}. */
    public BlockState of(FloorStock.Floor floor, net.minecraft.core.Direction facing) {
        int i = new ArrayList<>(FloorStock.all()).indexOf(floor);
        return defaultBlockState().setValue(FLOOR, Math.max(0, i)).setValue(FACING, facing);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl)) return InteractionResult.PASS;
        FloorStock.Floor floor = floor(state);
        LostProperty data = LostProperty.get(sl);
        // Polish audit P8: what you had on you when you died in here waits in any Lost Property you open.
        boolean yours = player instanceof net.minecraft.server.level.ServerPlayer sp && LostBelongings.handBack(sp);
        java.util.UUID owner = data.owner(pos);
        if (yours) {
            level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1f, 0.9f);
            if (owner != null) {
                // Put out for these things alone: nothing else in it.
                data.claimed(pos);
                level.setBlock(pos, state.setValue(EMPTY, true), Block.UPDATE_ALL);
                return InteractionResult.CONSUME;
            }
        } else if (owner != null && !owner.equals(player.getUUID()) && LostBelongings.waiting(sl.getServer(), owner)) {
            // Someone else's things, labelled with their name: it won't open for you.
            level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.6f, 0.9f);
            return InteractionResult.CONSUME;
        }
        // Each player takes a find of their own from it, once (audit BR6/B); it shows full to the rest.
        if (state.getValue(EMPTY) || data.took(pos, player.getUUID())) {
            if (yours) return InteractionResult.CONSUME;
            player.displayClientMessage(Component.translatable("lost_property.relicforge.empty").withStyle(ChatFormatting.GRAY), true);
            level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.6f, 1.2f);
            return InteractionResult.CONSUME;
        }
        ItemStack relic = handIn(floor, sl.getRandom().nextLong());
        if (relic.isEmpty()) return InteractionResult.PASS;
        data.take(pos, player.getUUID());
        level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1f, 1.1f);
        if (!player.getInventory().add(relic)) player.drop(relic, false);
        // Now and then a Staff Key someone left here too, tagged with this floor (StaffKey.attune).
        if (sl.getRandom().nextDouble() < KEY_CHANCE) {
            com.jams.relicforge.loot.UtilityLootModifier.floorKey(sl, Rarity.UNCOMMON, null, sl.getRandom().nextLong()).ifPresent(key -> {
                if (!player.getInventory().add(key)) player.drop(key, false);
            });
        }
        // Sundries (design v2.1): often one too, the floor's own stock when it has one.
        if (sl.getRandom().nextDouble() < SUNDRY_CHANCE) {
            Rarity rank = sl.getRandom().nextDouble() < 0.25 ? Rarity.RARE : Rarity.UNCOMMON;
            long seed = sl.getRandom().nextLong();
            var g = sl.getRandom().nextBoolean() ? com.jams.relicforge.sundry.Sundries.stock(floor.level(), rank, seed,
                    com.jams.relicforge.core.artifact.Quality.PLAIN) : null;
            if (g == null) g = com.jams.relicforge.sundry.Sundries.found(rank, seed, floor.affinity(), com.jams.relicforge.core.artifact.Quality.PLAIN, floor.level());
            ItemStack sundry = com.jams.relicforge.sundry.SundryNbt.toStack(g);
            if (!player.getInventory().add(sundry)) player.drop(sundry, false);
        }
        // Decor (plan 05): now and then the place's Swatch, left behind by someone who had one.
        com.jams.relicforge.block.decor.Swatches.lostProperty(sl, floor.level(), player);
        player.displayClientMessage(Component.translatable("lost_property.relicforge." + floor.level())
                .withStyle(s -> s.withColor(floor.colour()).withItalic(true)), true);
        return InteractionResult.CONSUME;
    }

    /** The chance a Lost Property find comes with a sundry. */
    static final double SUNDRY_CHANCE = 0.35;

    /** What a floor's Lost Property holds: a relic built around one of its finds, marked as handed in. */
    public static ItemStack handIn(FloorStock.Floor floor, long seed) {
        SeededRandom rng = new SeededRandom(seed);
        AxisEntry find = FloorStock.pick(FloorStock.finds(RelicContent.pool(), floor), rng);
        if (find == null) return ItemStack.EMPTY;
        Rarity rarity = rng.chance(FloorStock.FIND_RARE_CHANCE) ? Rarity.RARE : Rarity.UNCOMMON;
        RelicGenome g = RelicContent.generator().generateWith(rarity, rng.nextLong(), floor.affinity(), find);
        ItemStack stack = RelicNbt.toStack(g);
        stack.getOrCreateTag().putBoolean(RelicItem.HANDED_IN, true);
        return stack;
    }
}
