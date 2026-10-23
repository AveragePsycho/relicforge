package com.jams.relicforge.item;

import com.jams.relicforge.core.blight.Aspect;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A piece of a Sovereign's Regalia (mid-game D1, {@link com.jams.relicforge.core.blight.Regalia}): one per Aspect, a
 * tier 5 forging material. The tooltip is shared; the name says whose Hold it came from.
 */
public class RegaliaItem extends Item {
    public final Aspect aspect;

    public RegaliaItem(Aspect aspect, Properties properties) {
        super(properties);
        this.aspect = aspect;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.relicforge.regalia.desc").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.relicforge.regalia.use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
