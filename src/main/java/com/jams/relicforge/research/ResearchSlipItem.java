package com.jams.relicforge.research;

import com.jams.relicforge.blight.Ledger;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Research (rf398, R1A): a Research Slip, the clerk's copy of a Finding. Every satchel holds one; used on a Ledger board
 * it is filed, and the Ledger pays its grade's Renown. That is what brings players back to the board without holding up
 * their reward.
 */
public class ResearchSlipItem extends Item {
    public ResearchSlipItem(Properties p) {
        super(p);
    }

    public static ItemStack create(Grade g) {
        ItemStack s = new ItemStack(ModItems.RESEARCH_SLIP.get());
        s.getOrCreateTag().putString(ResearchSatchelItem.GRADE, g.id());
        return s;
    }

    /**
     * At a Ledger board or a Warden: the slips in hand are filed (the whole stack), for their Renown. False when the hand
     * holds no slip.
     */
    public static boolean file(ServerPlayer p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        if (!(stack.getItem() instanceof ResearchSlipItem)) return false;
        int n = stack.getCount();
        int renown = ResearchSatchelItem.grade(stack).renown * n;
        stack.shrink(n);
        Ledger.earnRenown(p, renown);
        p.displayClientMessage(Component.translatable("research.relicforge.slip_filed", n, renown), true);
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1.0f);
        return true;
    }

    @Override
    public Component getName(ItemStack stack) {
        Grade g = ResearchSatchelItem.grade(stack);
        return Component.translatable("item.relicforge.research_slip.graded", Component.translatable(g.langKey()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.research_slip.tip", ResearchSatchelItem.grade(stack).renown).withStyle(ChatFormatting.GRAY));
    }
}
