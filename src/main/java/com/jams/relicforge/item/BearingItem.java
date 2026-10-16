package com.jams.relicforge.item;

import com.jams.relicforge.rune.Bearings;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A Bearing (grand works step 2, rf403): a place fixed for a Lodestar Gate. Blank, used in the air it writes where you
 * stand (sneaking, your waymark stake in this dimension). Written, used on a Lodestar Gate's keystone the gate keeps it.
 * See {@link Bearings}.
 */
public class BearingItem extends Item {
    public BearingItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(ctx.getPlayer() instanceof ServerPlayer p)) return InteractionResult.PASS;
        if (Bearings.useOn(p, ctx.getItemInHand(), ctx.getClickedPos(), ctx.getClickedFace())) return InteractionResult.CONSUME;
        return write(p, ctx.getHand()).getResult();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) return InteractionResultHolder.success(player.getItemInHand(hand));
        return player instanceof ServerPlayer p ? write(p, hand) : InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    /** Writes a blank: here, or (sneaking) the waymark stake. A written bearing says where it points. */
    private static InteractionResultHolder<ItemStack> write(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (Bearings.read(stack) != null) {
            var e = Bearings.read(stack);
            player.displayClientMessage(Component.translatable("message.relicforge.bearing.points", e.pos().getX(), e.pos().getY(), e.pos().getZ(),
                    e.dim().location().getPath()).withStyle(ChatFormatting.DARK_AQUA), true);
            return InteractionResultHolder.pass(stack);
        }
        ServerLevel level = player.serverLevel();
        BlockPos at = player.isShiftKeyDown() ? com.jams.relicforge.nav.Survey.waymark(player) : player.blockPosition();
        if (at == null) {
            player.displayClientMessage(Component.translatable("message.relicforge.bearing.no_waymark").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }
        String why = Bearings.closed(level, at);
        if (why != null) {
            player.displayClientMessage(Component.translatable("message.relicforge.bearing.closed." + why).withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        ItemStack one = stack.getCount() > 1 ? stack.split(1) : stack;
        Bearings.write(one, level, at);
        if (one != stack && !player.getInventory().add(one)) player.drop(one, false);
        level.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1f, 1.2f);
        player.displayClientMessage(Component.translatable("message.relicforge.bearing.written", at.getX(), at.getY(), at.getZ(),
                level.dimension().location().getPath()).withStyle(ChatFormatting.DARK_AQUA), true);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return Bearings.read(stack) != null;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        var e = Bearings.read(stack);
        if (e == null) {
            tip.add(Component.translatable("item.relicforge.bearing.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        tip.add(Component.translatable("item.relicforge.bearing.at", e.pos().getX(), e.pos().getY(), e.pos().getZ(), e.dim().location().getPath())
                .withStyle(ChatFormatting.GOLD));
        tip.add(Component.translatable("item.relicforge.bearing.use").withStyle(ChatFormatting.GRAY));
    }
}
