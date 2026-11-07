package com.jams.relicforge.item;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * rf750 (forging rework): a clay mold pressed at the Pattern Bench, for one artifact kind (and, pressed from a blueprint,
 * one base of it). Set on a Casting Table it takes {@link Mold#units} of metal. A plain mold lasts; a blueprint's mold
 * is broken out of the casting and spent.
 */
public class MoldItem extends Item {
    public static final String KIND = "Kind", BASE = "Base", ONCE = "Once";

    public MoldItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(ArtifactKind kind, String base) {
        ItemStack s = new ItemStack(ModItems.MOLD.get());
        s.getOrCreateTag().putString(KIND, kind.id());
        if (base != null && !base.isEmpty()) {
            s.getOrCreateTag().putString(BASE, base);
            s.getOrCreateTag().putBoolean(ONCE, true);
        }
        return s;
    }

    @Nullable
    public static ArtifactKind kind(ItemStack stack) {
        if (!(stack.getItem() instanceof MoldItem) || stack.getTag() == null) return null;
        return ArtifactKind.byId(stack.getTag().getString(KIND));
    }

    public static String base(ItemStack stack) {
        return stack.getItem() instanceof MoldItem && stack.getTag() != null ? stack.getTag().getString(BASE) : "";
    }

    /** A blueprint's mold breaks when the casting is knocked out of it. */
    public static boolean once(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().getBoolean(ONCE);
    }

    @Override
    public Component getName(ItemStack stack) {
        ArtifactKind k = kind(stack);
        if (k == null) return super.getName(stack);
        return Component.translatable("item.relicforge.mold.of", Component.translatable("artifact.relicforge.kind." + k.id()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ArtifactKind k = kind(stack);
        if (k == null) return;
        String b = base(stack);
        if (!b.isEmpty()) tooltip.add(BlueprintItem.baseName(b).copy().withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.relicforge.mold.units", Mold.units(k)).withStyle(ChatFormatting.GRAY));
    }
}
