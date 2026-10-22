package com.jams.relicforge.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * rf485 (build-aware difficulty, D7A): a Formal Complaint. Carried into a Department Head's fight, it files itself on
 * the first blow (rf491, Jams: no using it on the Head first; DepartmentHead.fileComplaint), and the Head takes it badly: it means to give a longer fight, so it plates up, hardens and answers sooner, deeper and
 * more often (core.fight.FightRead's writ), and it pays an extra material and an extra relic for it. Never needed;
 * a player has to choose to carry it.
 */
public class ComplaintItem extends Item {
    public ComplaintItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.relicforge.formal_complaint.desc").withStyle(ChatFormatting.GRAY));
    }
}
