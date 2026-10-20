package com.jams.relicforge.client.advancement;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import net.minecraft.advancements.Advancement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ToastAddEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;

/**
 * Swaps in the advancement binder (2026-10-20): vanilla's advancements screen opens as a {@link BinderScreen}, and our
 * advancements' toasts become {@link BinderToast}s. Only the exact vanilla screen is replaced, so a mod that brings its
 * own advancements screen keeps it; the client setting advancementBinder turns all of it off.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BinderEvents {
    private BinderEvents() {}

    /** AdvancementToast's advancement, found by type (private, and its name differs between dev and release). */
    private static Field toastAdvancement;
    private static boolean toastFieldTried;
    /** binder.json for toasts, read once and dropped when resources reload. */
    private static BinderBook book;

    @SubscribeEvent
    public static void onOpen(ScreenEvent.Opening event) {
        if (!ClientConfig.ADVANCEMENT_BINDER.get() || event.getNewScreen() == null || event.getNewScreen().getClass() != AdvancementsScreen.class) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        event.setNewScreen(new BinderScreen(mc.player.connection.getAdvancements()));
    }

    @SubscribeEvent
    public static void onToast(ToastAddEvent event) {
        if (!ClientConfig.ADVANCEMENT_BINDER.get() || !(event.getToast() instanceof AdvancementToast toast)) return;
        Advancement a = advancement(toast);
        if (a == null || !a.getId().getNamespace().equals(RelicForge.MODID)) return;
        book().dividerOf(a).ifPresent(divider -> {
            event.setCanceled(true);
            Minecraft.getInstance().getToasts().addToast(new BinderToast(a, divider));
        });
    }

    private static BinderBook book() {
        if (book == null) book = BinderBook.load();
        return book;
    }

    /** Forget the cached binder.json on a resource reload (registered from the client mod bus). */
    public static void forget() {
        book = null;
    }

    private static Advancement advancement(AdvancementToast toast) {
        if (!toastFieldTried) {
            toastFieldTried = true;
            for (Field f : AdvancementToast.class.getDeclaredFields()) {
                if (f.getType() == Advancement.class) {
                    try {
                        f.setAccessible(true);
                        toastAdvancement = f;
                    } catch (RuntimeException e) {
                        RelicForge.LOGGER.warn("The advancement binder can't read advancement toasts, so they stay vanilla: {}", e.toString());
                    }
                    break;
                }
            }
        }
        if (toastAdvancement == null) return null;
        try {
            return (Advancement) toastAdvancement.get(toast);
        } catch (IllegalAccessException e) {
            return null;
        }
    }
}
