package com.jams.relicforge.item;

import com.jams.relicforge.core.backrooms.Scavenging;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * A staff memo found searching a Backrooms floor's fixtures (audit D, core.backrooms.Scavenging): each floor's voice,
 * never instructions. Reading it (use) files it in the reader's Smith's Guide, in the Staff Memos binder, and opens the
 * book on it. Only a memo that counts is used up; one already filed stays a keepsake.
 */
public class StaffMemoItem extends Item {
    public StaffMemoItem(Properties p) {
        super(p);
    }

    public static ItemStack of(String memo) {
        ItemStack st = new ItemStack(ModItems.STAFF_MEMO.get());
        st.getOrCreateTag().putString("Memo", memo);
        return st;
    }

    public static String memo(ItemStack st) {
        String m = st.hasTag() ? st.getTag().getString("Memo") : "";
        return Scavenging.memos().contains(m) ? m : Scavenging.memos().get(0);
    }

    @Override
    public void appendHoverText(ItemStack st, @javax.annotation.Nullable Level level, java.util.List<net.minecraft.network.chat.Component> tip,
                                net.minecraft.world.item.TooltipFlag flag) {
        tip.add(net.minecraft.network.chat.Component.translatable("item.relicforge.staff_memo.desc")
                .withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        String m = memo(st);
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.guide.GuideScreen.openOn(Scavenging.unlock(m)));
        } else if (player instanceof ServerPlayer sp) {
            String criterion = Scavenging.criterion(m);
            if (!com.jams.relicforge.advancement.CodeAdvancements.has(sp, Scavenging.MEMO_ADVANCEMENT, criterion)) {
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, Scavenging.MEMO_ADVANCEMENT, criterion);
                level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.1f);
                if (!player.getAbilities().instabuild) st.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }
}
