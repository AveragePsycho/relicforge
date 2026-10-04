package com.jams.relicforge.artifact;

import com.jams.relicforge.cast.ElementStyle;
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
        if (p.material().elemental() && !p.genome().element().isEmpty()) return ElementStyle.of(p.genome().element()).color() & 0xFFFFFF;
        return p.material().tint() & 0xFFFFFF;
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
            case 0 -> material(stack);
            case 1 -> rarity(stack);
            default -> -1;
        };
    }
}
