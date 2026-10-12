package com.jams.relicforge.sigil;

import com.jams.relicforge.core.artifact.SigilProfile;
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
 * A sigil stone (rf269): single use, set into an artifact at an anvil (artifact on the left, stone on the right).
 * Its NBT is its {@link com.jams.relicforge.core.artifact.SigilGenome}; what it does comes from the live pool.
 */
public class SigilStoneItem extends Item {
    public SigilStoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        SigilProfile sp = SigilNbt.profile(stack);
        if (sp == null) return super.getName(stack);
        return Component.literal(sp.name()).withStyle(sp.def().blighted() ? ChatFormatting.AQUA : RelicItem.color(sp.genome().rarity()));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        SigilProfile sp = SigilNbt.profile(stack);
        if (sp == null) {
            tooltip.add(Component.translatable("tooltip.relicforge.sigil.blank").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        SigilTooltip.stone(sp, tooltip);
    }

    /** Mythic and Blighted stones glint. */
    @Override
    public boolean isFoil(ItemStack stack) {
        SigilProfile sp = SigilNbt.profile(stack);
        return sp != null && (sp.def().blighted() || sp.genome().rarity() == com.jams.relicforge.core.relic.Rarity.MYTHIC);
    }

    /** Model property {@code relicforge:blighted}: 1 for a Blighted stone (the lattice-seamed model). */
    public static float blighted(ItemStack stack) {
        SigilProfile sp = SigilNbt.profile(stack);
        return sp != null && sp.def().blighted() ? 1f : 0f;
    }

    /** Tints: 0 the stone (its sigil's colour), 1 the glyph (the rank's, or the Annex blue for a Blighted one). */
    public static int tint(ItemStack stack, int index) {
        SigilProfile sp = SigilNbt.profile(stack);
        if (index == 0) return sp == null ? 0x8A8A8A : sp.def().tint();
        if (index == 1) {
            if (sp == null) return 0xFFFFFF;
            if (sp.def().blighted()) return SigilTooltip.BLIGHT_BLUE;
            Integer c = RelicItem.color(sp.genome().rarity()).getColor();
            return c == null ? 0xFFFFFF : c;
        }
        return -1;
    }
}
