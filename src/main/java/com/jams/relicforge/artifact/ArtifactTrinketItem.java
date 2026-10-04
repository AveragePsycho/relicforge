package com.jams.relicforge.artifact;

import com.jams.relicforge.core.artifact.ArtifactKind;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Rings, amulets and charms. They count from the Spatial Core's trinket slots (two rings, an
 * amulet, a charm); ArtifactService applies what they grant. They don't wear out.
 */
public class ArtifactTrinketItem extends Item implements ArtifactItem {
    private final ArtifactKind kind;

    public ArtifactTrinketItem(ArtifactKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public ArtifactKind kind() {
        return kind;
    }

    @Override
    public Component getName(ItemStack stack) {
        Component n = ArtifactItem.name(stack);
        return n != null ? n : super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ArtifactTooltip.append(stack, tooltip, flag);
    }
}
