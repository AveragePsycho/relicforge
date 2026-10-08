package com.jams.relicforge.artifact;

import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.artifact.ArmorClass;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.world.item.ItemStack;

/**
 * An artifact's colours: its material's tint (an elemental material takes its element's colour)
 * for the body of the icon and the armour layer, and its rank's colour for the accent.
 */
public final class ArtifactColors {
    private ArtifactColors() {}

    public static int material(ItemStack stack) {
        ArtifactProfile p = ArtifactNbt.profile(stack);
        if (p == null) return 0xA0A0A0;
        int tint = p.material().elemental() && !p.genome().element().isEmpty()
                ? ElementStyle.of(p.genome().element()).color() & 0xFFFFFF : p.material().tint() & 0xFFFFFF;
        // Leather stays leathery: its material only stains the hide.
        return p.armorClass() == ArmorClass.LEATHER ? blend(tint, LEATHER, 0.55) : tint;
    }

    private static final int LEATHER = 0x9A6640;

    private static int blend(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    public static int rarity(ItemStack stack) {
        return ArtifactNbt.fromStack(stack).map(g -> {
            Integer c = RelicItem.color(g.rarity()).getColor();
            return c == null ? 0xFFFFFF : c;
        }).orElse(0x808080);
    }

    /** For item models: layer 0 is the body (material), layer 1 the accent (rank). */
    public static int tint(ItemStack stack, int layer) {
        return switch (layer) {
            case 0 -> stack.getItem() instanceof net.minecraft.world.item.DyeableLeatherItem d && d.hasCustomColor(stack)
                    ? d.getColor(stack) : material(stack);   // a dyed armour piece shows its dye in the inventory too
            case 1 -> rarity(stack);
            default -> -1;
        };
    }
}
