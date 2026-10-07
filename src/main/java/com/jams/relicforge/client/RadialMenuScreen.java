package com.jams.relicforge.client;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.MutePacket;
import com.jams.relicforge.network.SelectSlotPacket;
import com.jams.relicforge.network.UnequipPacket;
import com.jams.relicforge.spatial.SpatialCore;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * Hold the radial key to open, point at a relic, release to select it.
 * Left-click also selects and number keys 1-0 pick a slot directly. Right-click switches a reactive
 * or passive relic off or back on (a cast relic has nothing to switch, so right-click unequips it);
 * sneak + right-click always unequips. Muted slots are greyed out.
 * Movement keys keep working while it is open, so a relic can be picked mid-stride.
 */
public class RadialMenuScreen extends Screen {
    private static final int RADIUS = 72;
    private static final int DEAD_ZONE = 22;
    private static final int BOX = 12;

    private int hovered = -1;
    private boolean closing;

    public RadialMenuScreen() {
        super(Component.translatable("screen.relicforge.radial"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        // Screen ticks before the player does, so the synced keys drive this tick's movement.
        syncMovementKeys();
        if (!radialKeyHeld()) selectAndClose(hovered);
    }

    @Override
    public void removed() {
        // A key let go while the menu was open never reached its mapping; settle it on the way out.
        syncMovementKeys();
        super.removed();
    }

    /** Opening a screen releases every key mapping and routes key events here; hand movement back. */
    private void syncMovementKeys() {
        if (minecraft == null) return;
        Options o = minecraft.options;
        for (KeyMapping k : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight,
                o.keyJump, o.keySprint, o.keyShift}) {
            k.setDown(isPhysicallyDown(k));
        }
    }

    private boolean isPhysicallyDown(KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        if (key.equals(InputConstants.UNKNOWN)) return false;
        long window = minecraft.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return InputConstants.isKeyDown(window, key.getValue());
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (ModKeys.RADIAL.matches(keyCode, scanCode)) {
            selectAndClose(hovered);
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9) {
            selectAndClose(keyCode - GLFW.GLFW_KEY_1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_0) {
            selectAndClose(9);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int slot = slotAt(mouseX, mouseY);
        if (slot < 0) return super.mouseClicked(mouseX, mouseY, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (ClientCoreState.stack(slot).isEmpty()) return true;
            RelicGenome g = ClientCoreState.genome(slot);
            boolean mutable = g != null && (g.isReactive() || g.isPassive());
            if (mutable && !hasShiftDown()) ModNetwork.CHANNEL.sendToServer(new MutePacket(slot));
            else ModNetwork.CHANNEL.sendToServer(new UnequipPacket(slot));
            return true;
        }
        selectAndClose(slot);
        return true;
    }

    private void selectAndClose(int slot) {
        if (closing) return;
        closing = true;
        if (slot >= 0 && slot < SpatialCore.SLOTS) {
            ClientCoreState.selected = slot; // optimistic; the server confirms in its next state packet
            ModNetwork.CHANNEL.sendToServer(new SelectSlotPacket(slot));
        }
        onClose();
    }

    private boolean radialKeyHeld() {
        if (minecraft == null) return false;
        return isPhysicallyDown(ModKeys.RADIAL);
    }

    private int slotAt(double mouseX, double mouseY) {
        double dx = mouseX - width / 2.0;
        double dy = mouseY - height / 2.0;
        if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) return -1;
        double angle = Math.atan2(dy, dx) + Math.PI / 2;        // 0 at the top, clockwise
        double step = Math.PI * 2 / SpatialCore.SLOTS;
        angle = (angle + step / 2 + Math.PI * 2) % (Math.PI * 2);
        return (int) (angle / step) % SpatialCore.SLOTS;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hovered = slotAt(mouseX, mouseY);
        int cx = width / 2;
        int cy = height / 2;

        for (int i = 0; i < SpatialCore.SLOTS; i++) {
            double angle = -Math.PI / 2 + i * Math.PI * 2 / SpatialCore.SLOTS;
            int x = cx + (int) Math.round(Math.cos(angle) * RADIUS);
            int y = cy + (int) Math.round(Math.sin(angle) * RADIUS);
            boolean isHovered = i == hovered;

            g.fill(x - BOX, y - BOX, x + BOX, y + BOX, isHovered ? 0xC0404060 : 0x90101018);

            ItemStack stack = ClientCoreState.stack(i);
            CastProfile profile = ClientCoreState.profile(i);
            if (!stack.isEmpty()) {
                g.renderItem(stack, x - 8, y - 8);
                int cd = ClientCoreState.cooldown(i);
                if (cd > 0 && profile != null && profile.cooldownTicks() > 0) {
                    int h = (int) Math.ceil(2 * BOX * Math.min(1.0, cd / (double) profile.cooldownTicks()));
                    g.fill(x - BOX, y + BOX - h, x + BOX, y + BOX, 0x90000000);
                }
                if (ClientCoreState.isMuted(i)) {
                    // Switched off: greyed over, with a slash (lighter for a cast relic, which still casts).
                    RelicGenome mg = ClientCoreState.genome(i);
                    g.fill(x - BOX, y - BOX, x + BOX, y + BOX, mg != null && mg.isActive() ? 0x50202020 : 0xA0202020);
                    for (int k = -BOX + 2; k < BOX - 2; k++) g.fill(x + k, y - k - 1, x + k + 1, y - k + 1, 0xC0FF5050);
                }
            }
            int outline = ClientCoreState.isToggled(i) || ClientCoreState.channeling == i ? 0xFF55FF77
                    : i == ClientCoreState.selected ? 0xFFFFD24A
                    : isHovered ? 0xFFFFFFFF : 0x60FFFFFF;
            g.renderOutline(x - BOX, y - BOX, 2 * BOX, 2 * BOX, outline);
            g.drawString(font, String.valueOf((i + 1) % 10), x + BOX - 6, y + BOX - 8, 0xFFAAAAAA, true);
        }

        int info = hovered >= 0 ? hovered : ClientCoreState.selected;
        drawInfo(g, cx, cy, info);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawInfo(GuiGraphics g, int cx, int cy, int slot) {
        RelicGenome genome = ClientCoreState.genome(slot);
        CastProfile profile = ClientCoreState.profile(slot);
        if (genome == null || profile == null) {
            g.drawCenteredString(font, Component.translatable("screen.relicforge.empty_slot", slot + 1)
                    .withStyle(ChatFormatting.GRAY), cx, cy - 4, 0xFFFFFFFF);
        } else {
            g.drawCenteredString(font, Component.literal(genome.name()).withStyle(RelicItem.color(genome.rarity())),
                    cx, cy - 10, 0xFFFFFFFF);
            g.drawCenteredString(font, genome.isActive() ? describe(profile) : describeRole(genome, slot), cx, cy + 2, 0xFFBBBBBB);
            if (genome.isActive() && (genome.isReactive() || genome.isPassive())) {
                g.drawCenteredString(font, roleState(genome, slot), cx, cy + 14, 0xFF999999);
            }
        }
        g.drawCenteredString(font, Component.translatable("screen.relicforge.radial_hint").withStyle(ChatFormatting.DARK_GRAY),
                cx, cy + RADIUS + BOX + 8, 0xFFFFFFFF);
    }

    /** What a relic that isn't cast does, and whether it's on. */
    private static Component describeRole(RelicGenome g, int slot) {
        Component what = g.isPassive() && !g.boon().isEmpty()
                ? RelicItem.entry(AxisType.BOON, g.boon())
                : RelicItem.entry(AxisType.TRIGGER, g.trigger());
        return Component.translatable("screen.relicforge.role_line", what, roleState(g, slot));
    }

    private static Component roleState(RelicGenome g, int slot) {
        if (ClientCoreState.isMuted(slot)) return Component.translatable("screen.relicforge.role.off").withStyle(ChatFormatting.RED);
        if (g.isPassive() && !g.boon().isEmpty() && !ClientCoreState.loadout().working(slot)) {
            return Component.translatable("screen.relicforge.role.idle").withStyle(ChatFormatting.YELLOW);
        }
        if (g.isReactive() && !g.isPassive()) {
            return Component.translatable("screen.relicforge.role.reacts", RelicItem.entry(AxisType.TRIGGER, g.trigger()))
                    .withStyle(ChatFormatting.GREEN);
        }
        return Component.translatable("screen.relicforge.role.on").withStyle(ChatFormatting.GREEN);
    }

    private static Component describe(CastProfile p) {
        Component resource = Component.translatable("resource.relicforge." + p.resource().name().toLowerCase(Locale.ROOT));
        return switch (p.mode()) {
            case INSTANT -> Component.translatable("screen.relicforge.mode.instant",
                    fmt(p.cost()), resource, fmt(p.cooldownTicks() / 20.0));
            case CHANNEL -> Component.translatable("screen.relicforge.mode.channel", fmt(p.costPerSecond()), resource);
            case TOGGLE -> Component.translatable("screen.relicforge.mode.toggle", fmt(p.costPerSecond()), resource);
        };
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, v == Math.rint(v) ? "%.0f" : "%.1f", v);
    }
}
