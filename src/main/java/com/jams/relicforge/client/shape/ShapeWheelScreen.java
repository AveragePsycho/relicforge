package com.jams.relicforge.client.shape;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.ModKeys;
import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;
import com.jams.relicforge.core.shape.Worn;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShapeSelectPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. A metamorph relic's shape wheel (rf122; rf137 in the radial menu's walnut and brass, {@link RadialArt}): hold cast to
 * open it, point at a shape and let go to grow it (or shed it, if it's already out); its slot's other shape is shed.
 * Each wedge is tinted by its slot (arms, hide, senses) and rimmed gold while worn. A Mythic relic's full body sits in
 * the hub once there's Biomass enough, and is only ever chosen by clicking it (or its number key): letting go over the
 * middle, where the cursor starts, picks nothing, so a quick tap of cast can't spend your Biomass and burn your relics.
 * Clicking picks too; number keys pick by position. A plaque under the ring names the shape and holds the Biomass bar.
 */
public class ShapeWheelScreen extends Screen {
    private static final String APEX = Shape.APEX;
    private static final int OPEN_MS = 110;

    private final int slot;
    private final List<Shape> shapes;
    private final float[] push;
    /** A shape's index, {@code shapes.size()} for the hub (the full body), or -1. */
    private int hovered = -1;
    private boolean closing;
    private final long openedAt = Util.getMillis();
    private long lastFrame;

    public ShapeWheelScreen(int slot, List<Shape> shapes) {
        super(Component.translatable("screen.relicforge.shape_wheel"));
        this.slot = slot;
        this.shapes = new ArrayList<>(shapes);
        this.push = new float[Math.max(1, shapes.size())];
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (!castHeld()) release();
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (ModKeys.CAST.matches(keyCode, scanCode)) {
            release();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int n = shapes.size() + (apexOffered() ? 1 : 0);
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode < GLFW.GLFW_KEY_1 + n) {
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

    /** Letting go of cast: grows the shape pointed at; never the full body (that takes a click). */
    private void release() {
        pickAndClose(hovered >= 0 && hovered < shapes.size() ? hovered : -1);
    }

    /** @param i a shape's index, {@code shapes.size()} for the full body, -1 for nothing */
    private void pickAndClose(int i) {
        if (closing) return;
        closing = true;
        if (i >= 0 && i < shapes.size()) {
            ModNetwork.CHANNEL.sendToServer(new ShapeSelectPacket(slot, shapes.get(i).id));
            UiSounds.click(1.0f);
        } else if (i == shapes.size() && apexOffered()) {
            ModNetwork.CHANNEL.sendToServer(new ShapeSelectPacket(slot, APEX));
            UiSounds.click(0.7f);
        }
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
        if (shapes.isEmpty()) return -1;
        RadialArt.Layout l = RadialArt.layout(width, height);
        int i = RadialArt.slotAt(l, shapes.size(), mouseX, mouseY);
        if (i >= 0) return i;
        double dx = mouseX - l.cx(), dy = mouseY - l.cy();
        return apexOffered() && dx * dx + dy * dy <= l.hub() * l.hub() ? shapes.size() : -1;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int n = shapes.size();
        if (n == 0) return;
        RadialArt.Layout l = RadialArt.layout(width, height);
        int was = hovered;
        hovered = at(mouseX, mouseY);
        if (hovered != was && hovered >= 0) UiSounds.tick(hovered, n + 1);
        int cx = l.cx(), cy = l.cy();
        long now = Util.getMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        for (int i = 0; i < n; i++) push[i] += ((i == hovered ? 1 : 0) - push[i]) * (1 - (float) Math.exp(-22 * dt));

        Worn worn = ClientShapes.ownWorn();
        RadialArt.Slot[] wedges = new RadialArt.Slot[n];
        for (int i = 0; i < n; i++) {
            Shape s = shapes.get(i);
            wedges[i] = new RadialArt.Slot(true, ForgeKit.rgb(slotColor(s.slot)), worn != null && worn.has(s), false, false, 0);
        }
        float t = Math.min(1, (now - openedAt) / (float) OPEN_MS), grow = 1 - (1 - t) * (1 - t) * (1 - t);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(0.86f + 0.14f * grow, 0.86f + 0.14f * grow, 1);
        g.pose().translate(-cx, -cy, 0);
        g.drawManaged(() -> RadialArt.draw(g::fill, l, wedges, hovered < n ? hovered : -1, push));

        for (int i = 0; i < n; i++) {
            Shape s = shapes.get(i);
            int[] p = RadialArt.at(l, i, n, l.iconRadius() + RadialArt.PUSH * push[i]);
            g.drawCenteredString(font, Component.translatable("shape.relicforge." + s.id + ".short"), p[0], p[1] - 8,
                    i == hovered ? ForgeKit.WHITE : slotColor(s.slot));
            g.drawCenteredString(font, Component.translatable("screen.relicforge.shape_wheel.slot." + s.slot.name().toLowerCase()), p[0], p[1] + 2,
                    ForgeFrame.MUTED);
            int[] q = RadialArt.at(l, i, n, l.numberRadius() + RadialArt.PUSH * push[i]);
            String num = String.valueOf(i + 1);
            g.drawString(font, num, q[0] - font.width(num) / 2 + 1, q[1] - 4, wedges[i].selected() ? ForgeKit.Wheel.PICKED : i == hovered ? ForgeKit.WHITE : ForgeKit.Wheel.NUMBER, true);
        }
        // The hub: the full body, when the relic can let it go.
        if (apexOffered()) {
            boolean apex = ClientShapes.ownApex();
            boolean can = apex || ClientShapes.biomass() >= ShapeRules.APEX_BIOMASS;
            boolean hot = hovered == n;
            if (hot) g.fill(cx - l.hub() + 4, cy - 6, cx + l.hub() - 4, cy + 7, ForgeKit.Wheel.SHED_WASH);
            g.drawCenteredString(font, Component.translatable(apex ? "screen.relicforge.shape_wheel.apex_end" : "shape.relicforge.apex.short"),
                    cx, cy - 4, !can ? ForgeKit.Wheel.SHED_OFF : hot ? ForgeKit.WHITE : ForgeKit.Wheel.SHED);
            String num = String.valueOf(n + 1);
            g.drawString(font, num, cx - font.width(num) / 2 + 1, cy + 6, ForgeKit.Wheel.NUMBER_DIM, false);
        }
        g.pose().popPose();
        drawInfo(g, l);
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** The plaque under the ring: what the pointed-at shape (or the full body) does, the Biomass bar, and how to pick. */
    private void drawInfo(GuiGraphics g, RadialArt.Layout l) {
        int n = shapes.size();
        List<Component> lines = new ArrayList<>();
        int accent = ForgeKit.rgb(ForgeFrame.BRASS_DARK);
        if (hovered >= 0 && hovered < n) {
            Shape s = shapes.get(hovered);
            accent = ForgeKit.rgb(slotColor(s.slot));
            lines.add(Component.translatable("shape.relicforge." + s.id).withStyle(ChatFormatting.RED));
            lines.add(Component.translatable("shape.relicforge." + s.id + ".desc"));
        } else if (hovered == n) {
            accent = ForgeKit.rgb(ForgeKit.Wheel.FLESH);
            lines.add(Component.translatable("shape.relicforge.apex").withStyle(ChatFormatting.DARK_RED));
            lines.add(Component.translatable("shape.relicforge.apex.desc", (int) ShapeRules.APEX_BIOMASS, ShapeRules.APEX_TICKS / 20,
                    ShapeRules.APEX_BURNOUT / 20));
        } else {
            lines.add(Component.translatable("screen.relicforge.shape_wheel").withStyle(ChatFormatting.RED));
        }
        List<FormattedCharSequence> hint = new ArrayList<>();
        int wrap = Math.min(width - 24, RadialArt.HINT_W);
        hint.addAll(font.split(Component.translatable("screen.relicforge.shape_wheel.hint"), wrap));
        if (apexOffered()) hint.addAll(font.split(Component.translatable("screen.relicforge.shape_wheel.apex_hint"), wrap));
        Component biomass = Component.translatable("screen.relicforge.shape_wheel.biomass", (int) ClientShapes.biomass());
        int w = 140;
        for (Component c : lines) w = Math.max(w, font.width(c));
        for (FormattedCharSequence c : hint) w = Math.max(w, font.width(c));
        w = Math.min(width - 8, w + 16);
        int h = lines.size() * 10 + 10 + 14 + hint.size() * 10 + 2, x = l.cx() - w / 2, y = l.plaqueY();
        ForgeFrame.plaque(g::fill, x, y, w, h, accent);
        int ty = y + 5;
        for (int i = 0; i < lines.size(); i++, ty += 10) {
            g.drawCenteredString(font, lines.get(i), l.cx(), ty, i == 0 ? ForgeKit.WHITE : ForgeFrame.INK);
        }
        // Biomass: the bar, with how much the full body costs marked on it when the relic has one.
        int bw = Math.min(110, w - 70), bx = x + 8, by = ty + 2;
        float frac = (float) (ClientShapes.biomass() / ShapeRules.BIOMASS_MAX);
        ForgeFrame.bar(g::fill, bx, by, bw, 5, frac, ForgeKit.Wheel.BIOMASS_TOP, ForgeKit.Wheel.BIOMASS_BOTTOM);
        if (ClientShapes.canApex()) {
            int mark = bx + (int) Math.round(bw * ShapeRules.APEX_BIOMASS / ShapeRules.BIOMASS_MAX);
            g.fill(mark, by - 2, mark + 1, by + 7, ForgeFrame.BRASS_LIGHT);
        }
        g.drawString(font, biomass, bx + bw + 6, by - 1, ForgeKit.Wheel.BIOMASS_TEXT, false);
        ty += 14;
        ForgeFrame.rule(g::fill, x + 8, x + w - 8, ty + 1);
        ty += 5;
        for (FormattedCharSequence line : hint) {
            g.drawString(font, line, l.cx() - font.width(line) / 2, ty, ForgeFrame.MUTED, false);
            ty += 10;
        }
    }

    private static int slotColor(Shape.Slot slot) {
        return switch (slot) {
            case ARMS -> ForgeKit.Wheel.ARMS;
            case HIDE -> ForgeKit.Wheel.HIDE;
            case SENSES -> ForgeKit.Wheel.SENSES;
            case LEGS -> ForgeKit.Wheel.LEGS;
        };
    }
}
