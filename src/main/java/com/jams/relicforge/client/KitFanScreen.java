package com.jams.relicforge.client;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.ui.RadialArt;
import com.jams.relicforge.network.KitUsePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.sundry.SundryNbt;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The Kit's fan (sundries, S8 A): hold the Kit key, point at one of the three sundries kept in the Spatial Core, let go to
 * use it, so a sundry needs no hotbar slot. Drawn as the radial menu is, three wedges in their ranks' colours with the
 * wait sweeping each; 1-3 or a click pick too. Movement keeps working while it is open.
 */
public class KitFanScreen extends Screen {
    private static final long OPEN_MS = 100;
    private final float[] push = new float[SpatialCore.KIT];
    private final long openedAt = Util.getMillis();
    private long lastFrame;
    private int hovered = -1;
    private boolean closing;

    public KitFanScreen() {
        super(Component.translatable("screen.relicforge.kit"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        syncMovementKeys();
        if (!RadialMenuScreen.isPhysicallyDown(ModKeys.KIT)) pick(hovered);
    }

    @Override
    public void removed() {
        syncMovementKeys();
        super.removed();
    }

    private void syncMovementKeys() {
        if (minecraft == null) return;
        Options o = minecraft.options;
        for (KeyMapping k : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyShift}) {
            k.setDown(RadialMenuScreen.isPhysicallyDown(k));
        }
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (ModKeys.KIT.matches(keyCode, scanCode)) {
            pick(hovered);
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode < GLFW.GLFW_KEY_1 + SpatialCore.KIT) {
            pick(keyCode - GLFW.GLFW_KEY_1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int i = RadialArt.slotAt(RadialArt.layout(width, height), SpatialCore.KIT, mouseX, mouseY);
        if (i < 0) return super.mouseClicked(mouseX, mouseY, button);
        pick(i);
        return true;
    }

    /** Uses Kit slot {@code i} (nothing for -1 or an empty slot) and closes. The server checks everything again. */
    private void pick(int i) {
        if (closing) return;
        closing = true;
        if (i >= 0 && i < SpatialCore.KIT && !ClientCoreState.kit(i).isEmpty()) {
            ModNetwork.CHANNEL.sendToServer(new KitUsePacket(i));
            UiSounds.click(1.0f);
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int n = SpatialCore.KIT;
        RadialArt.Layout l = RadialArt.layout(width, height);
        int was = hovered;
        hovered = RadialArt.slotAt(l, n, mouseX, mouseY);
        if (hovered != was && hovered >= 0) UiSounds.tick(hovered, n);
        long now = Util.getMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float k = 1 - (float) Math.exp(-22 * dt);
        for (int i = 0; i < n; i++) push[i] += ((i == hovered ? 1 : 0) - push[i]) * k;

        long tick = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0;
        RadialArt.Slot[] slots = new RadialArt.Slot[n];
        for (int i = 0; i < n; i++) {
            ItemStack s = ClientCoreState.kit(i);
            SundryGenome sg = SundryNbt.fromStack(s).orElse(null);
            if (sg == null) {
                slots[i] = RadialArt.Slot.EMPTY;
                continue;
            }
            long ready = SundryNbt.readyAt(s), used = SundryNbt.usedAt(s);
            double wait = ready > tick && ready > used ? (ready - tick) / (double) (ready - used) : 0;
            boolean spent = SundryNbt.uses(s) <= 0;
            slots[i] = new RadialArt.Slot(true, RankColours.of(sg.relic(), ForgeKit.rgb(ForgeKit.Wheel.UNRANKED)), false, SundryNbt.armed(s), spent, spent ? 1 : wait);
        }

        float t = Math.min(1, (now - openedAt) / (float) OPEN_MS), grow = 1 - (1 - t) * (1 - t) * (1 - t);
        float scale = 0.8f + 0.2f * grow;
        int cx = l.cx(), cy = l.cy();
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-cx, -cy, 0);
        g.drawManaged(() -> RadialArt.draw(g::fill, l, slots, hovered, push));
        for (int i = 0; i < n; i++) {
            int[] p = RadialArt.at(l, i, n, l.iconRadius() + RadialArt.PUSH * push[i]);
            ItemStack s = ClientCoreState.kit(i);
            if (!s.isEmpty()) g.renderItem(s, p[0] - 8, p[1] - 8);
            if (!s.isEmpty()) g.renderItemDecorations(font, s, p[0] - 8, p[1] - 8);
            int[] q = RadialArt.at(l, i, n, l.numberRadius() + RadialArt.PUSH * push[i]);
            String num = String.valueOf(i + 1);
            g.drawString(font, num, q[0] - font.width(num) / 2 + 1, q[1] - 4, i == hovered ? ForgeKit.WHITE : s.isEmpty() ? ForgeKit.Wheel.NUMBER_EMPTY : ForgeKit.Wheel.NUMBER, true);
        }
        // The hub: the pointed-at sundry large, its name under the ring.
        ItemStack shown = hovered >= 0 ? ClientCoreState.kit(hovered) : ItemStack.EMPTY;
        if (!shown.isEmpty()) {
            float s = Math.min(2f, (l.hub() - 4) / 9f);
            g.pose().pushPose();
            g.pose().translate(cx - 8 * s, cy - 8 * s, 0);
            g.pose().scale(s, s, 1);
            g.renderItem(shown, 0, 0);
            g.pose().popPose();
        }
        g.pose().popPose();
        if (!shown.isEmpty()) {
            g.drawCenteredString(font, shown.getHoverName(), cx, l.plaqueY() + 4, ForgeKit.WHITE);
        } else if (hovered < 0 && allEmpty()) {
            g.drawCenteredString(font, Component.translatable("screen.relicforge.kit.empty"), cx, l.plaqueY() + 4, ForgeKit.Wheel.UNRANKED);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private static boolean allEmpty() {
        for (int i = 0; i < SpatialCore.KIT; i++) if (!ClientCoreState.kit(i).isEmpty()) return false;
        return true;
    }
}
