package com.jams.relicforge.artifact;

import com.jams.relicforge.core.artifact.ArtifactProfile;
import net.minecraft.world.item.ItemStack;

/**
 * Whether a piece's property goes off (rf494, Jams): on, muted (it still works, with no sound), or off (its gear rules
 * don't run at all; its stat lines stay). Per piece, in the stack's tag beside the genome so the profile cache is
 * untouched. A reactive or passive relic carries the same tag (SpatialCore reads it when the relic is seated). The Mute
 * key (default M), pressed over a stack in any inventory, steps it round (QuietPacket); right-click is left to vanilla.
 */
public enum PropertyMode {
    ON, SILENT, OFF;

    private static final String TAG = "PropertyMode";

    public static PropertyMode of(ItemStack stack) {
        var tag = stack.getTag();
        int i = tag == null ? 0 : tag.getByte(TAG);
        return i > 0 && i < values().length ? values()[i] : ON;
    }

    public static void set(ItemStack stack, PropertyMode mode) {
        if (mode == ON) {
            if (stack.getTag() != null) stack.getTag().remove(TAG);
        } else {
            stack.getOrCreateTag().putByte(TAG, (byte) mode.ordinal());
        }
    }

    public PropertyMode next() {
        return values()[(ordinal() + 1) % values().length];
    }

    /** Whether the piece has a property whose rules a mode would change. */
    public static boolean applies(ItemStack stack) {
        if (!(stack.getItem() instanceof ArtifactItem)) return false;
        ArtifactProfile p = ArtifactNbt.profile(stack);
        return p != null && p.trait() != null && !p.trait().rules().isEmpty();
    }

    /** Whether a relic is one whose effects go off by themselves (reactive or passive), so it can be muted or off. */
    public static boolean relic(ItemStack stack) {
        return com.jams.relicforge.item.RelicNbt.fromStack(stack).map(g -> g.isReactive() || g.isPassive()).orElse(false);
    }

    /** Whether the Mute key does anything to this stack: an artifact with property rules, or a reactive/passive relic. */
    public static boolean toggles(ItemStack stack) {
        return applies(stack) || relic(stack);
    }
}
