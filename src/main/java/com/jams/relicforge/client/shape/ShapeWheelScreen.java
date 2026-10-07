package com.jams.relicforge.client.shape;

import com.jams.relicforge.client.ModKeys;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import com.jams.relicforge.core.shape.Worn;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShapeSelectPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * A metamorph relic's shape wheel (rf121): hold cast to open it, point at a shape and let go to grow it (or shed it, if
 * it's already out); its slot's other shape is shed. A Mythic relic's full body sits in the middle once there's
 * Biomass enough. Clicking picks too; number keys pick by position.
 */
public class ShapeWheelScreen extends Screen {
    private static final int RADIUS = 66;
    private static final int DEAD_ZONE = 20;
    private static final int BOX = 16;
    private static final String APEX = Shape.APEX;

    private final int slot;
    private final List<Shape> shapes;
    private int hovered = -1;
    private boolean closing;

    public ShapeWheelScreen(int slot, List<Shape> shapes) {
        super(Component.translatable("screen.relicforge.shape_wheel"));
        this.slot = slot;
        this.shapes = new ArrayList<>(shapes);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (!castHeld()) pickAndClose(hovered);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (ModKeys.CAST.matches(keyCode, scanCode)) {
            pickAndClose(hovered);
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode < GLFW.GLFW_KEY_1 + shapes.size()) {
            pickAndClose(keyCode - GLFW.GLFW_KEY_1);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        int at = at(mouseX, mouseY);
        if (at == -1) return super.mouseReleased(mouseX, mouseY, button);
        pickAndClose(at);
        return true;
    }

    /** @param i a shape's index, {@code shapes.size()} for the full body, -1 for nothing */
    private void pickAndClose(int i) {
        if (closing) return;
        closing = true;
        if (i >= 0 && i < shapes.size()) ModNetwork.CHANNEL.sendToServer(new ShapeSelectPacket(slot, shapes.get(i).id));
        else if (i == shapes.size() && apexOffered()) ModNetwork.CHANNEL.sendToServer(new ShapeSelectPacket(slot, APEX));
        onClose();
    }

    private boolean apexOffered() {
        return ClientShapes.canApex() && ClientShapes.ownWorn() != null;
    }

    private boolean castHeld() {
        if (minecraft == null) return false;
        InputConstants.Key key = ModKeys.CAST.getKey();
        long window = minecraft.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        return InputConstants.isKeyDown(window, key.getValue());
    }

    private int at(double mouseX, double mouseY) {
        double dx = mouseX - width / 2.0, dy = mouseY - height / 2.0;
        if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) return apexOffered() ? shapes.size() : -1;
        if (shapes.isEmpty()) return -1;
        double angle = Math.atan2(dy, dx) + Math.PI / 2;
        double step = Math.PI * 2 / shapes.size();
        angle = (angle + step / 2 + Math.PI * 2) % (Math.PI * 2);
        return (int) (angle / step) % shapes.size();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        hovered = at(mouseX, mouseY);
        int cx = width / 2, cy = height / 2;
        Worn worn = ClientShapes.ownWorn();
        boolean apex = ClientShapes.ownApex();
        for (int i = 0; i < shapes.size(); i++) {
            Shape s = shapes.get(i);
            double angle = -Math.PI / 2 + i * Math.PI * 2 / shapes.size();
            int x = cx + (int) Math.round(Math.cos(angle) * RADIUS), y = cy + (int) Math.round(Math.sin(angle) * RADIUS);
            boolean out = worn != null && worn.has(s);
            g.fill(x - BOX, y - BOX, x + BOX, y + BOX, i == hovered ? 0xD0402028 : 0xA0140A0C);
            g.drawCenteredString(font, Component.translatable("shape.relicforge." + s.id + ".short"), x, y - 4, slotColor(s.slot));
            g.renderOutline(x - BOX, y - BOX, 2 * BOX, 2 * BOX, out ? 0xFFFF5A4A : i == hovered ? 0xFFFFFFFF : 0x60FFFFFF);
            g.drawString(font, String.valueOf(i + 1), x + BOX - 6, y + BOX - 9, 0xFF888888, true);
        }
        if (apexOffered()) {
            boolean can = apex || ClientShapes.biomass() >= ShapeRules.APEX_BIOMASS;
            boolean hot = hovered == shapes.size();
            g.fill(cx - DEAD_ZONE, cy - 7, cx + DEAD_ZONE, cy + 7, hot ? 0xD0601010 : 0xA0200608);
            g.drawCenteredString(font, Component.translatable(apex ? "screen.relicforge.shape_wheel.apex_end" : "shape.relicforge.apex.short"),
                    cx, cy - 4, can ? 0xFFFF6A5A : 0xFF6A4040);
        }
        // What the hovered shape does, and the Biomass you have.
        int info = cy + RADIUS + BOX + 8;
        if (hovered >= 0 && hovered < shapes.size()) {
            Shape s = shapes.get(hovered);
            g.drawCenteredString(font, Component.translatable("shape.relicforge." + s.id).withStyle(ChatFormatting.RED), cx, info, 0xFFFFFFFF);
            g.drawCenteredString(font, Component.translatable("shape.relicforge." + s.id + ".desc").withStyle(ChatFormatting.GRAY), cx, info + 11, 0xFFFFFFFF);
        } else if (hovered == shapes.size()) {
            g.drawCenteredString(font, Component.translatable("shape.relicforge.apex").withStyle(ChatFormatting.DARK_RED), cx, info, 0xFFFFFFFF);
            g.drawCenteredString(font, Component.translatable("shape.relicforge.apex.desc", (int) ShapeRules.APEX_BIOMASS,
                    ShapeRules.APEX_TICKS / 20, ShapeRules.APEX_BURNOUT / 20).withStyle(ChatFormatting.GRAY), cx, info + 11, 0xFFFFFFFF);
        }
        int bw = 120, by = cy - RADIUS - BOX - 16;
        float frac = (float) (ClientShapes.biomass() / ShapeRules.BIOMASS_MAX);
        g.fill(cx - bw / 2, by, cx + bw / 2, by + 5, 0xA0200608);
        g.fill(cx - bw / 2, by, cx - bw / 2 + Math.round(bw * frac), by + 5, 0xFF9A1A1A);
        g.drawCenteredString(font, Component.translatable("screen.relicforge.shape_wheel.biomass", (int) ClientShapes.biomass()),
                cx, by - 10, 0xFFCC8888);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private static int slotColor(Shape.Slot slot) {
        return switch (slot) {
            case ARMS -> 0xFFFF8A70;
            case HIDE -> 0xFFD8C8A8;
            case SENSES -> 0xFFE8D060;
        };
    }
}
