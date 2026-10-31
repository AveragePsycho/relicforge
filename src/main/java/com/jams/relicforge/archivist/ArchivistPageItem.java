package com.jams.relicforge.archivist;

import com.jams.relicforge.core.archivist.Journal;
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
 * A torn page of the Archivist's journal (rf418, design 3.3), dropped by an Under-Archivist in the prelude. Reading it
 * (use) shows the entry in chat, counts it as read in the Ledger, and the page crumbles.
 */
public class ArchivistPageItem extends Item {
    public ArchivistPageItem(Properties p) {
        super(p);
    }

    public static ItemStack of(int entry) {
        ItemStack st = new ItemStack(ModItems.ARCHIVIST_PAGE.get());
        st.getOrCreateTag().putInt("Entry", entry);
        return st;
    }

    public static int entry(ItemStack st) {
        int n = st.hasTag() ? st.getTag().getInt("Entry") : 0;
        return n >= 1 && n <= Journal.LAST ? n : 1;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        int n = entry(st);
        // Secrets step 10: crouched over a page, before Act 1, its name can be cut (if the world rolled that seal).
        if (player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer sp && com.jams.relicforge.secret.DeepSeals.journal(sp)) return InteractionResultHolder.consume(st);
            if (level.isClientSide) return InteractionResultHolder.success(st);
        }
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.prelude.TornPages.read(n));
        } else if (player instanceof ServerPlayer sp) {
            // It only crumbles when it counts (a page kept past the cure stays a keepsake).
            if (ArchivistState.markRead(sp.getServer(), sp.getUUID(), n)) {
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, "beyond/journal");
                if (ArchivistState.of(sp.getServer()).readMask(sp.getUUID()) == (1 << Journal.ENTRIES) - 1) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "beyond/all_journal");
                level.playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.3f, 1.6f);
                if (!player.getAbilities().instabuild) st.shrink(1);
            }
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack st, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("archivist.relicforge.journal." + entry(st) + ".title").withStyle(ChatFormatting.AQUA));
        tip.add(Component.translatable("item.relicforge.archivist_page.desc").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
