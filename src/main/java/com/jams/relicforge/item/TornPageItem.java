package com.jams.relicforge.item;

import com.jams.relicforge.core.blight.TornPageSet;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A page of the Encroachment set (mid-game E1, {@link TornPageSet}), found in Holds and Spire sites. Reading it (use)
 * tucks it into the reader's Smith's Guide, among the loose pages, and opens the book on it. Only a page that counts is
 * used up; one already in the book stays a keepsake.
 */
public class TornPageItem extends Item {
    public TornPageItem(Properties p) {
        super(p);
    }

    public static ItemStack of(int page) {
        ItemStack st = new ItemStack(ModItems.TORN_PAGE.get());
        st.getOrCreateTag().putInt("Page", TornPageSet.clamp(page));
        return st;
    }

    public static int page(ItemStack st) {
        return TornPageSet.clamp(st.hasTag() ? st.getTag().getInt("Page") : 1);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        int n = page(st);
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.guide.GuideScreen.openOn(TornPageSet.unlock(n)));
        } else if (player instanceof ServerPlayer sp) {
            String id = TornPageSet.ADVANCEMENT, criterion = TornPageSet.criterion(n);
            if (!com.jams.relicforge.advancement.CodeAdvancements.has(sp, id, criterion)) {
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, id, criterion);
                // secrets step 3: the page goes in the Casebook too, as read
                com.jams.relicforge.secret.Casebook.witness(sp, new com.jams.relicforge.core.secret.Evidence(
                        com.jams.relicforge.core.secret.Evidence.Kind.PAGE, -1, com.jams.relicforge.secret.WorldSecrets.of(sp.server).roll(),
                        new int[0], "torn_page:" + n, true, ""));
                level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 0.8f);
                if (!player.getAbilities().instabuild) st.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack st, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.relicforge.torn_page.desc").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
