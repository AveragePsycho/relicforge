package com.jams.relicforge.secret.lab;

import com.jams.relicforge.core.secret.Evidence;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.core.secret.Word;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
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

import javax.annotation.Nullable;
import java.util.List;

/**
 * A House Slip ("a working lab" step 4, Jams 2026-11-04): what the Linguistics loom press prints, one House word set
 * beside its glyph, the way a primer prints them. Read, it goes in the Casebook as a page with that glyph and word
 * (the floor's real clue system); it isn't used up, and one printed under an older season's script is a keepsake.
 */
public class HouseSlipItem extends Item {
    public HouseSlipItem(Properties p) {
        super(p);
    }

    /** A slip printing {@code word}, whose glyph is {@code glyph} in the script of season {@code roll}. */
    public static ItemStack of(Item item, Word word, int glyph, int roll) {
        ItemStack st = new ItemStack(item);
        CompoundTag t = st.getOrCreateTag();
        t.putString("Word", word.name());
        t.putInt("Glyph", glyph);
        t.putInt("Roll", roll);
        return st;
    }

    @Nullable
    static Word word(ItemStack st) {
        CompoundTag t = st.getTag();
        if (t == null || !t.contains("Word")) return null;
        try {
            return Word.valueOf(t.getString("Word"));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        Word w = word(st);
        if (w != null && player instanceof ServerPlayer sp) {
            CompoundTag t = st.getTag();
            boolean fresh = com.jams.relicforge.secret.Casebook.witness(sp, new Evidence(Evidence.Kind.PAGE, -1, t.getInt("Roll"),
                    new int[] {t.getInt("Glyph")}, "slip:" + w.name(), true, ""));
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, fresh ? 1.1f : 0.7f);
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack st, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        Word w = word(st);
        if (w == null) return;
        tip.add(Component.literal(HouseScript.chars(st.getTag().getInt("Glyph")))
                .withStyle(s -> s.withFont(com.jams.relicforge.RelicForge.id("house")).withColor(ChatFormatting.GOLD))
                .append(Component.literal("  " + w.english()).withStyle(s -> s.withFont(net.minecraft.network.chat.Style.DEFAULT_FONT).withColor(ChatFormatting.GRAY))));
    }
}
