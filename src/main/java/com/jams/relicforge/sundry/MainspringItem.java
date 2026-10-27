package com.jams.relicforge.sundry;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The Mainspring (S15 A): a rare boss drop, the only way to make a sundry that keeps its uses. Its rank is rolled when it
 * drops (mostly Rare, now and then Fabled, seldom Mythic) and the sundry made with it at a Hearth is that rank.
 */
public class MainspringItem extends Item {
    static final String RANK = "MainspringRank";

    public MainspringItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(Rarity rank) {
        ItemStack s = new ItemStack(com.jams.relicforge.registry.ModItems.MAINSPRING.get());
        s.getOrCreateTag().putString(RANK, rank.id());
        return s;
    }

    /** Its rank; Rare when it carries none (one from the creative tab). */
    public static Rarity rank(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains(RANK)) return Rarity.RARE;
        try {
            Rarity r = Rarity.byId(tag.getString(RANK));
            return r.atLeast(Rarity.RARE) ? r : Rarity.RARE;
        } catch (IllegalArgumentException e) {
            return Rarity.RARE;
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        Rarity r = rank(stack);
        return Component.translatable("item.relicforge.mainspring.ranked", Component.translatable("rarity.relicforge." + r.id()))
                .withStyle(RelicItem.color(r));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return rank(stack) == Rarity.MYTHIC;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.relicforge.mainspring.tip").withStyle(ChatFormatting.GRAY));
    }
}
