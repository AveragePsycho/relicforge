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

    /** Secrets step 6: a page torn from the building's own files, a clue of the world's secret on it. */
    public static ItemStack clue(int clue, int roll) {
        ItemStack st = new ItemStack(ModItems.TORN_PAGE.get());
        st.getOrCreateTag().putInt("Clue", clue);
        st.getOrCreateTag().putInt("Roll", roll);
        return st;
    }

    /** Secrets step 10: the last page, left in the author's case in the Annex's Index, signed by whoever stood there. */
    public static ItemStack last(String by) {
        ItemStack st = new ItemStack(ModItems.TORN_PAGE.get());
        st.getOrCreateTag().putBoolean("Last", true);
        st.getOrCreateTag().putString("From", by);
        return st;
    }

    /** A page of a canon book (Jams 2026-11-01): a forging rhythm in the House Script, fallen from a boss. */
    public static ItemStack canon(int[] glyphs, int roll) {
        ItemStack st = new ItemStack(ModItems.TORN_PAGE.get());
        st.getOrCreateTag().putIntArray("Canon", glyphs);
        st.getOrCreateTag().putInt("Roll", roll);
        return st;
    }

    public static boolean canon(ItemStack st) {
        return st.hasTag() && st.getTag().contains("Canon");
    }

    public static boolean last(ItemStack st) {
        return st.hasTag() && st.getTag().getBoolean("Last");
    }

    /** The clue a page carries, or -1 for an Encroachment page. */
    public static int clue(ItemStack st) {
        return st.hasTag() && st.getTag().contains("Clue") ? st.getTag().getInt("Clue") : -1;
    }

    public static int page(ItemStack st) {
        return TornPageSet.clamp(st.hasTag() ? st.getTag().getInt("Page") : 1);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (last(st) || canon(st)) {   // kept: read again whenever
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 0.6f);
            return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
        }
        if (clue(st) >= 0) {
            // A clue page is kept: read it again whenever (an old season's page is only a keepsake).
            if (player instanceof ServerPlayer sp && st.getTag().getInt("Roll") == com.jams.relicforge.secret.WorldSecrets.of(sp.server).roll()
                    && com.jams.relicforge.secret.Casebook.witnessClue(sp, clue(st)))
                level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.1f);
            return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
        }
        int n = page(st);
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.guide.GuideScreen.openOn(TornPageSet.unlock(n)));
        } else if (player instanceof ServerPlayer sp) {
            com.jams.relicforge.journey.Journeys.touch(sp, "torn_page");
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
        if (canon(st)) {
            tip.add(Component.translatable("item.relicforge.torn_page.canon").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            tip.add(Component.literal(com.jams.relicforge.core.secret.HouseScript.chars(st.getTag().getIntArray("Canon")))
                    .withStyle(s -> s.withFont(com.jams.relicforge.RelicForge.id("house")).withColor(ChatFormatting.GOLD)));
            return;
        }
        if (last(st)) {
            for (int i = 1; i <= com.jams.relicforge.core.secret.DeepRules.LAST_LINES; i++)
                tip.add(Component.translatable("item.relicforge.torn_page.last." + i).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            tip.add(Component.translatable("item.relicforge.torn_page.from", st.getTag().getString("From")).withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        if (clue(st) >= 0) {
            tip.add(Component.translatable("item.relicforge.torn_page.clue").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            // Step 8: a page a Facsimile kept: the name of whoever read it last, on its corner.
            if (st.getTag().contains("From"))
                tip.add(Component.translatable("item.relicforge.torn_page.from", st.getTag().getString("From")).withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        tip.add(Component.translatable("item.relicforge.torn_page.desc").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
