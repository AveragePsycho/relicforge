package com.jams.relicforge.client;

import com.jams.relicforge.block.RelicForgeBlockEntity;
import com.jams.relicforge.core.fusion.ForgeHint;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.menu.RelicForgeMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.util.List;

/**
 * The forge station. Relics go in down the left, the dial in the middle sets how fast mana
 * pours in while infusing, and the smell line underneath says how close the brew is. The target
 * itself is never shown: the player learns it by nose.
 */
public class RelicForgeScreen extends AbstractContainerScreen<RelicForgeMenu> {
    // Dial geometry, relative to the panel.
    private static final int DIAL_X = 90, DIAL_Y = 46, DIAL_R = 20;
    private static final float SWEEP_START = (float) Math.toRadians(135); // 0 sits bottom-left
    private static final float SWEEP = (float) Math.toRadians(270);

    private static final int PANEL = 0xFF1E1A26, PANEL_EDGE = 0xFF5B4A7A, SLOT_BG = 0xFF0F0D14, SLOT_EDGE = 0xFF3A3150;
    private static final int TEXT = 0xFFD8CFEA, MUTED = 0xFF8E84A3;

    private Button infuseButton;
    private Button sealButton;
    private int localDial;
    private boolean dragging;
    private int ticksSinceSend = 100;

    public RelicForgeScreen(RelicForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = RelicForgeMenu.INVENTORY_Y + 58 + 24;
        localDial = menu.get(RelicForgeBlockEntity.DATA_DIAL);
    }

    @Override
    protected void init() {
        super.init();
        infuseButton = addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.forge.infuse"),
                b -> press(RelicForgeBlockEntity.BUTTON_TOGGLE_INFUSE)).bounds(leftPos + 36, topPos + 94, 54, 16).build());
        sealButton = addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.forge.seal"),
                b -> press(RelicForgeBlockEntity.BUTTON_SEAL)).bounds(leftPos + 94, topPos + 94, 48, 16).build());
        refreshButtons();
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private void sendDial(int value) {
        value = Mth.clamp(value, 0, ForgeHint.DIAL_MAX);
        if (value == localDial) return;
        localDial = value;
        ticksSinceSend = 0;
        press(RelicForgeBlockEntity.BUTTON_DIAL_BASE + value);
    }

    private ForgeHint hint() {
        int i = menu.get(RelicForgeBlockEntity.DATA_HINT);
        ForgeHint[] all = ForgeHint.values();
        return i >= 0 && i < all.length ? all[i] : ForgeHint.EMPTY;
    }

    private boolean infusing() {
        return menu.get(RelicForgeBlockEntity.DATA_INFUSING) != 0;
    }

    private void refreshButtons() {
        if (infuseButton == null) return;
        boolean infusing = infusing();
        int inputs = menu.get(RelicForgeBlockEntity.DATA_INPUT_COUNT);
        boolean outputFree = !menu.getSlot(RelicForgeBlockEntity.OUTPUT).hasItem();
        infuseButton.setMessage(Component.translatable(infusing ? "screen.relicforge.forge.stop" : "screen.relicforge.forge.infuse"));
        infuseButton.active = infusing || (outputFree && inputs >= 2 && hint().infusable);
        sealButton.active = outputFree && inputs >= 2;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (ticksSinceSend < 100) ticksSinceSend++;
        // Follow the server once our own changes have had time to round-trip.
        if (!dragging && ticksSinceSend > 10) localDial = menu.get(RelicForgeBlockEntity.DATA_DIAL);
        refreshButtons();
    }

    // --- dial input --------------------------------------------------------------------------

    private boolean overDial(double mouseX, double mouseY) {
        double dx = mouseX - (leftPos + DIAL_X), dy = mouseY - (topPos + DIAL_Y);
        return dx * dx + dy * dy <= (DIAL_R + 4) * (DIAL_R + 4);
    }

    /** Maps the mouse angle onto the 270 degree sweep; the dead zone at the bottom snaps to the nearer end. */
    private int dialFromMouse(double mouseX, double mouseY) {
        double angle = Math.atan2(mouseY - (topPos + DIAL_Y), mouseX - (leftPos + DIAL_X)); // 0 = right, clockwise
        double rel = angle - SWEEP_START;
        while (rel < 0) rel += Math.PI * 2;
        if (rel > SWEEP) rel = rel - SWEEP < (Math.PI * 2 - SWEEP) / 2 ? SWEEP : 0;
        return (int) Math.round(rel / SWEEP * ForgeHint.DIAL_MAX);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overDial(mouseX, mouseY)) {
            dragging = true;
            sendDial(dialFromMouse(mouseX, mouseY));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            int v = dialFromMouse(mouseX, mouseY);
            if (v != localDial) sendDial(v);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging && button == 0) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (overDial(mouseX, mouseY)) {
            int step = Screen.hasShiftDown() ? 10 : 1;
            sendDial(localDial + (delta > 0 ? step : -step));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    // --- drawing -----------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        if (overDial(mouseX, mouseY)) {
            g.renderTooltip(font, Component.translatable("screen.relicforge.forge.dial_tip"), mouseX, mouseY);
        } else {
            renderTooltip(g, mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, PANEL_EDGE);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PANEL);
        for (Slot slot : menu.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            boolean output = slot.index == RelicForgeBlockEntity.OUTPUT;
            int edge = output ? 0xFFB08A2E : SLOT_EDGE;
            int pad = output ? 3 : 1;
            g.fill(sx - pad, sy - pad, sx + 16 + pad, sy + 16 + pad, edge);
            g.fill(sx - pad + 1, sy - pad + 1, sx + 16 + pad - 1, sy + 16 + pad - 1, SLOT_BG);
        }
        drawDial(g, x + DIAL_X, y + DIAL_Y, partialTick);
        // Arrow from the dial to the output.
        int ay = y + RelicForgeMenu.OUTPUT_Y + 8;
        int arrow = infusing() ? hintColor(hint()) : SLOT_EDGE;
        g.fill(x + 118, ay - 1, x + 142, ay + 1, arrow);
        for (int i = 0; i < 4; i++) g.fill(x + 142 - i, ay - 1 - i, x + 143 - i, ay + 1 + i, arrow);
    }

    private void drawDial(GuiGraphics g, int cx, int cy, float partialTick) {
        ForgeHint hint = hint();
        int lit = infusing() ? hintColor(hint) : 0xFF9B7FD1;
        float fraction = localDial / (float) ForgeHint.DIAL_MAX;
        // Face.
        for (int r = DIAL_R - 3; r >= 0; r -= 1) {
            int shade = r > DIAL_R - 6 ? 0xFF2C2540 : 0xFF221C31;
            fillRing(g, cx, cy, r, shade);
        }
        // Track and the lit arc up to the setting.
        int steps = 72;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            double a = SWEEP_START + SWEEP * t;
            int px = cx + (int) Math.round(Math.cos(a) * DIAL_R), py = cy + (int) Math.round(Math.sin(a) * DIAL_R);
            g.fill(px - 1, py - 1, px + 1, py + 1, t <= fraction ? lit : SLOT_EDGE);
        }
        // Ticks every 10%.
        for (int i = 0; i <= 10; i++) {
            double a = SWEEP_START + SWEEP * i / 10.0;
            int px = cx + (int) Math.round(Math.cos(a) * (DIAL_R + 3)), py = cy + (int) Math.round(Math.sin(a) * (DIAL_R + 3));
            g.fill(px, py, px + 1, py + 1, MUTED);
        }
        // Needle, with a slight shiver while mana is flowing.
        double a = SWEEP_START + SWEEP * fraction;
        if (infusing() && minecraft != null && minecraft.level != null) {
            a += Math.sin((minecraft.level.getGameTime() + partialTick) * 1.7) * 0.03;
        }
        for (int r = 0; r <= DIAL_R - 4; r++) {
            int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, TEXT);
        }
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, lit);
    }

    private static void fillRing(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.sqrt(r * r - dy * dy);
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, TEXT, false);

        double flow = ForgeHint.flowPerSecond(localDial);
        Component flowText = Component.translatable("screen.relicforge.forge.flow", String.format("%.1f", flow));
        g.drawString(font, flowText, DIAL_X - font.width(flowText) / 2, 70, MUTED, false);
        double infused = menu.get(RelicForgeBlockEntity.DATA_INFUSION_TENTHS) / 10.0;
        Component infusedText = Component.translatable("screen.relicforge.forge.infused", String.format("%.0f", infused));
        g.drawString(font, infusedText, DIAL_X - font.width(infusedText) / 2, 80, TEXT, false);

        // Predicted result, under the output slot.
        int rarityIndex = menu.get(RelicForgeBlockEntity.DATA_RESULT_RARITY);
        if (rarityIndex >= 0 && rarityIndex < Rarity.values().length && !menu.getSlot(RelicForgeBlockEntity.OUTPUT).hasItem()) {
            Rarity rarity = Rarity.values()[rarityIndex];
            Component r = Component.translatable("rarity.relicforge." + rarity.id()).withStyle(RelicItem.color(rarity));
            int cx = RelicForgeMenu.OUTPUT_X + 8;
            Component label = Component.translatable("screen.relicforge.forge.forms");
            int lx = Math.min(cx - font.width(label) / 2, imageWidth - 4 - font.width(label));
            int rx = Math.min(cx - font.width(r) / 2, imageWidth - 4 - font.width(r));
            g.drawString(font, label, lx, RelicForgeMenu.OUTPUT_Y + 24, MUTED, false);
            g.drawString(font, r, rx, RelicForgeMenu.OUTPUT_Y + 34, 0xFFFFFFFF, false);
        }

        // The smell.
        ForgeHint hint = hint();
        List<FormattedCharSequence> lines = font.split(Component.translatable("hint.relicforge.forge." + hint.id()), imageWidth - 44);
        int ly = 116;
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            FormattedCharSequence line = lines.get(i);
            g.drawString(font, line, 34 + (imageWidth - 44 - font.width(line)) / 2, ly + i * 10, hintColor(hint), false);
        }
    }

    private static int hintColor(ForgeHint hint) {
        return switch (hint) {
            case EMPTY -> MUTED;
            case UNSTABLE, DESTABILIZED, PARTIAL_FORMATION -> 0xFFE0524D;
            case FAR_UNDER, FAR_OVER -> 0xFFE08A3C;
            case UNDER, OVER -> 0xFFE8D25A;
            case READY -> 0xFF6BE08A;
        };
    }
}
