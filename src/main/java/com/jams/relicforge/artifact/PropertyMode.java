package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.ItemStackedOnOtherEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Whether a piece's property goes off (rf494, Jams): on, silent (it still works, with no sound), or off (its gear rules
 * don't run at all; its stat lines stay). Per piece, in the stack's tag beside the genome so the profile cache is
 * untouched. Right-clicking a piece with a property in an inventory, with nothing held on the cursor, steps it round.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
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

    /** Right-click with an empty cursor: the next mode. Runs on both sides, as the click does. */
    @SubscribeEvent
    public static void onClick(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() != ClickAction.SECONDARY || !event.getCarriedItem().isEmpty()) return;
        ItemStack stack = event.getStackedOnItem();
        if (!applies(stack) || !event.getSlot().allowModification(event.getPlayer())) return;
        PropertyMode next = of(stack).next();
        set(stack, next);
        event.getSlot().setChanged();
        if (event.getPlayer().level().isClientSide)
            event.getPlayer().playSound(next == OFF ? SoundEvents.STONE_BUTTON_CLICK_OFF : SoundEvents.STONE_BUTTON_CLICK_ON, 0.5f, next == SILENT ? 0.8f : 1.2f);
        event.setCanceled(true);
    }
}
