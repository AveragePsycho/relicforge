package com.jams.relicforge.client.pocket;

import com.jams.relicforge.core.ui.ForgeFrame;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A small walnut toast when pickups go straight into the Pocket (auto-stow, P6 B). Pickups in quick succession join
 * the one toast already showing instead of stacking up new ones.
 */
public class PocketToast implements Toast {
    private static final Object TOKEN = new Object();
    private static final long SHOW_MS = 3000;

    private final List<ItemStack> kinds = new ArrayList<>();
    private int total;
    private boolean changed = true;
    private long shownSince;

    public static void stowed(ItemStack stack, int count) {
        if (stack.isEmpty() || count <= 0) return;
        ToastComponent toasts = Minecraft.getInstance().getToasts();
        PocketToast t = toasts.getToast(PocketToast.class, TOKEN);
        if (t == null) {
            t = new PocketToast();
            toasts.addToast(t);
        }
        t.add(stack, count);
    }

    private void add(ItemStack stack, int count) {
        total += count;
        if (kinds.stream().noneMatch(k -> ItemStack.isSameItemSameTags(k, stack))) kinds.add(0, stack.copyWithCount(1));
        changed = true;
    }

    @Override
    public Object getToken() {
        return TOKEN;
    }

    @Override
    public int height() {
        return 26;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent component, long time) {
        if (changed) {
            shownSince = time;
            changed = false;
        }
        int w = width(), h = height();
        ForgeFrame.plaque(g::fill, 0, 0, w, h, 0x8A6AE0);
        var font = component.getMinecraft().font;
        g.drawString(font, Component.translatable("toast.relicforge.pocket.title"), 6, 5, ForgeFrame.VALUE, false);
        Component line = kinds.size() == 1
                ? Component.translatable("toast.relicforge.pocket.one", total, kinds.get(0).getHoverName())
                : Component.translatable("toast.relicforge.pocket.many", total, kinds.size());
        g.pose().pushPose();
        g.pose().translate(6, 15, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, font.plainSubstrByWidth(line.getString(), (int) ((w - 52) / 0.75f)), 0, 0, ForgeFrame.INK, false);
        g.pose().popPose();
        for (int i = 0; i < Math.min(2, kinds.size()); i++) g.renderItem(kinds.get(i), w - 22 - i * 17, 5);
        return time - shownSince >= SHOW_MS ? Visibility.HIDE : Visibility.SHOW;
    }
}
