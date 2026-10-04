package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.TooltipWindow;
import com.mojang.datafixers.util.Either;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Tooltips taller than the screen (a relic with Shift held, a heavily rolled artifact) scroll with the
 * mouse wheel while hovered. The item's name stays on top; "▲ N more" and "▼ N more" mark what's cut.
 * Only the mod's own items scroll, and only when they overflow, so the wheel works as usual otherwise.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class TooltipScroll {
    private TooltipScroll() {}

    /** Lines moved per wheel notch. */
    private static final int STEP = 3;
    /** A tooltip drawn this recently is still the one under the mouse. */
    private static final long FRESH_MS = 200;

    private static ItemStack lastStack = ItemStack.EMPTY;
    private static long lastShown;
    private static int maxOffset;
    private static int offset;
    private static double wheel;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGather(RenderTooltipEvent.GatherComponents event) {
        ItemStack stack = event.getItemStack();
        List<Either<FormattedText, TooltipComponent>> elements = event.getTooltipElements();
        if (stack.isEmpty() || !ours(stack) || elements.size() < 2) return;
        for (Either<FormattedText, TooltipComponent> e : elements) if (e.right().isPresent()) return;

        if (!ItemStack.matches(stack, lastStack)) {
            lastStack = stack.copy();
            offset = 0;
            wheel = 0;
        }
        // Each text line is 10px plus a 2px gap under the name; the frame and its margin take ~12px.
        int rows = Math.max(TooltipWindow.MIN_ROWS, (event.getScreenHeight() - 12) / 10);
        int body = elements.size() - 1;
        lastShown = Util.getMillis();
        TooltipWindow w = TooltipWindow.of(body, rows, offset);
        maxOffset = w.scrolls() ? TooltipWindow.maxOffset(body, rows) : 0;
        offset = Math.min(offset, maxOffset);
        if (!w.scrolls()) return;

        List<Either<FormattedText, TooltipComponent>> kept = new ArrayList<>(rows);
        kept.add(elements.get(0));
        if (w.above() > 0) kept.add(Either.left(marker("tooltip.relicforge.scroll_up", w.above())));
        kept.addAll(elements.subList(1 + w.first(), 1 + w.first() + w.shown()));
        if (w.below() > 0) kept.add(Either.left(marker("tooltip.relicforge.scroll_down", w.below())));
        elements.clear();
        elements.addAll(kept);
    }

    @SubscribeEvent
    public static void onScroll(ScreenEvent.MouseScrolled.Pre event) {
        if (maxOffset <= 0 || Util.getMillis() - lastShown > FRESH_MS) return;
        wheel -= event.getScrollDelta() * STEP;
        int lines = (int) wheel;
        wheel -= lines;
        offset = Math.max(0, Math.min(maxOffset, offset + lines));
        event.setCanceled(true);
    }

    private static boolean ours(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.getNamespace().equals(RelicForge.MODID);
    }

    private static Component marker(String key, int count) {
        return Component.translatable(key, count).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC);
    }
}
