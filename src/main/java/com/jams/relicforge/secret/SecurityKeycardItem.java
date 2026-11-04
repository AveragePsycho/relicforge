package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.core.secret.SecurityRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Head of Security's material (plan 3): its own keycard. Swiped in the Security hall it wakes the Head in its cradle
 * whether or not it has had its rest (the card is used up); anywhere else it only buzzes. The tooltip says nothing of it.
 */
public class SecurityKeycardItem extends Item {
    public SecurityKeycardItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
        BlockPos l = player.blockPosition().subtract(ResearchFloor.ORIGIN);
        boolean inHall = ResearchFloor.is(level) && SecurityRules.inHall(ResearchPlan.PLAN, l.getX(), l.getY(), l.getZ());
        if (inHall && Security.wakeHead(sl, sp, true)) {
            level.playSound(null, player.blockPosition(), com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.PLAYERS, 1f, 1.6f);
            if (!player.getAbilities().instabuild) stack.shrink(1);
            player.getCooldowns().addCooldown(this, 40);
            return InteractionResultHolder.consume(stack);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.8f, 0.5f);
        player.getCooldowns().addCooldown(this, 20);
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.relicforge.security_keycard.desc").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
