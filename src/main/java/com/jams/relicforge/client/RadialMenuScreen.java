package com.jams.relicforge.client;

import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.MutePacket;
import com.jams.relicforge.network.SelectSlotPacket;
import com.jams.relicforge.network.UnequipPacket;
import com.jams.relicforge.spatial.SpatialCore;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Hold the radial key to open, point at a relic, release to select it. The ring is drawn by
 * {@link RadialArt} (walnut wedges in the forge's brass, the pointed-at one pushed out in its rank's
 * colour); a plaque under it names the relic and what it does, with the key hints.
 * Left-click also selects and number keys 1-0 pick a slot directly. Right-click switches a reactive
 * or passive relic off or back on (a cast relic has nothing to switch, so right-click unequips it);
 * sneak + right-click always unequips. Muted slots are greyed out.
 * Movement keys keep working while it is open, so a relic can be picked mid-stride.
 */
public class RadialMenuScreen extends Screen {
    /** How long the ring takes to grow open. */
    private static final long OPEN_MS = 120;

    private int hovered = -1;
    /** How far each wedge sits pushed out, eased towards 1 for the pointed-at one. */
    private final float[] push = new float[SpatialCore.SLOTS];
    private final long openedAt = Util.getMillis();
    private long lastFrame;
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

    /**
     * Opening a screen releases every key mapping and routes key events here, so put the physical
     * state back on the mappings. That alone doesn't move the player: Forge gives the movement keys
     * the IN_GAME conflict context, whose isDown() reads false while any screen is open, so
     * {@link #steer} also writes the input straight onto the player's movement each tick.
     */
    private void syncMovementKeys() {
        if (minecraft == null) return;
        Options o = minecraft.options;
        for (KeyMapping k : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight,
                o.keyJump, o.keySprint, o.keyShift}) {
            k.setDown(isPhysicallyDown(k));
        }
    }

    /** Called from the movement input event while this menu is open: the held keys move the player. */
    static void steer(Input in, LocalPlayer player) {
        Options o = Minecraft.getInstance().options;
        in.up = isPhysicallyDown(o.keyUp);
        in.down = isPhysicallyDown(o.keyDown);
        in.left = isPhysicallyDown(o.keyLeft);
        in.right = isPhysicallyDown(o.keyRight);
        in.jumping = isPhysicallyDown(o.keyJump);
        in.shiftKeyDown = isPhysicallyDown(o.keyShift);
        in.forwardImpulse = in.up == in.down ? 0 : in.up ? 1 : -1;
        in.leftImpulse = in.left == in.right ? 0 : in.left ? 1 : -1;
        if (player.isMovingSlowly()) {
            float slow = Mth.clamp(0.3F + EnchantmentHelper.getSneakingSpeedBonus(player), 0, 1);
            in.forwardImpulse *= slow;
            in.leftImpulse *= slow;
        }
        // The player's own sprint check reads the sprint mapping too, so start the sprint here.
        if (isPhysicallyDown(o.keySprint) && in.hasForwardImpulse() && !player.isSprinting()
                && !player.isUsingItem() && !player.isShiftKeyDown() && !player.hasEffect(MobEffects.BLINDNESS)
                && (player.getFoodData().getFoodLevel() > 6 || player.getAbilities().mayfly)) {
            player.setSprinting(true);
        }
    }

    private static boolean isPhysicallyDown(KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        if (key.equals(InputConstants.UNKNOWN)) return false;
        long window = Minecraft.getInstance().getWindow().getWindow();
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
            if (ClientCoreState.slotStack(slot).isEmpty()) return true;
            int seat = ClientCoreState.seatOf(slot);
            RelicGenome g = ClientCoreState.genome(seat);
            boolean mutable = g != null && (g.isReactive() || g.isPassive());
            if (mutable && !hasShiftDown()) ModNetwork.CHANNEL.sendToServer(new MutePacket(seat));
            else ModNetwork.CHANNEL.sendToServer(new UnequipPacket(slot));
            UiSounds.click(0.8f);
            return true;
        }
        selectAndClose(slot);
        return true;
    }

    private void selectAndClose(int slot) {
        if (closing) return;
        closing = true;
        if (slot >= 0 && slot < SpatialCore.SLOTS) {
            ClientCoreState.select(ClientCoreState.seatOf(slot)); // optimistic; the server confirms in its next state packet
            ModNetwork.CHANNEL.sendToServer(new SelectSlotPacket(com.jams.relicforge.core.emblem.Seats.first(slot), true));
            UiSounds.click(1.0f);
        }
        onClose();
    }

    private boolean radialKeyHeld() {
        if (minecraft == null) return false;
        return isPhysicallyDown(ModKeys.RADIAL);
    }

    private int slotAt(double mouseX, double mouseY) {
        return RadialArt.slotAt(RadialArt.layout(width, height), SpatialCore.SLOTS, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int n = SpatialCore.SLOTS;
        RadialArt.Layout l = RadialArt.layout(width, height);
        int was = hovered;
        hovered = RadialArt.slotAt(l, n, mouseX, mouseY);
        if (hovered != was && hovered >= 0) UiSounds.tick(hovered, n);
        int cx = l.cx(), cy = l.cy();

        long now = Util.getMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        for (int i = 0; i < n; i++) push[i] += ((i == hovered ? 1 : 0) - push[i]) * (1 - (float) Math.exp(-22 * dt));

        RadialArt.Slot[] slots = new RadialArt.Slot[n];
        for (int i = 0; i < n; i++) slots[i] = slot(i);

        // Opens with a quick grow from the middle.
        float t = Math.min(1, (now - openedAt) / (float) OPEN_MS), grow = 1 - (1 - t) * (1 - t) * (1 - t);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(0.86f + 0.14f * grow, 0.86f + 0.14f * grow, 1);
        g.pose().translate(-cx, -cy, 0);
        g.drawManaged(() -> RadialArt.draw(g::fill, l, slots, hovered, push));

        for (int i = 0; i < n; i++) {
            int[] p = RadialArt.at(l, i, n, l.iconRadius() + RadialArt.PUSH * push[i]);
            ItemStack stack = ClientCoreState.slotStack(i);
            if (!stack.isEmpty()) {
                g.renderItem(stack, p[0] - 8, p[1] - 8);
                if (slots[i].muted()) {
                    for (int k = -7; k < 7; k++) g.fill(p[0] + k, p[1] - k - 1, p[0] + k + 1, p[1] - k + 1, 0xD0FF5050);
                }
            }
            int[] q = RadialArt.at(l, i, n, l.numberRadius() + RadialArt.PUSH * push[i]);
            String num = String.valueOf((i + 1) % 10);
            int colour = slots[i].selected() ? 0xFFFFD24A : i == hovered ? 0xFFFFFFFF : stack.isEmpty() ? 0xFF6A6058 : 0xFFB8AE9C;
            g.drawString(font, num, q[0] - font.width(num) / 2 + 1, q[1] - 4, colour, true);
        }

        // The hub shows the pointed-at relic (or the selected one) large.
        int info = hovered >= 0 ? ClientCoreState.seatOf(hovered) : ClientCoreState.selected;
        ItemStack shown = ClientCoreState.stack(info);
        g.pose().pushPose();
        if (!shown.isEmpty()) {
            float s = Math.min(2f, (l.hub() - 4) / 9f);
            g.pose().translate(cx - 8 * s, cy - 8 * s, 0);
            g.pose().scale(s, s, 1);
            g.renderItem(shown, 0, 0);
        } else {
            String num = String.valueOf((com.jams.relicforge.core.emblem.Seats.slot(info) + 1) % 10);
            g.pose().translate(cx - font.width(num) + 1, cy - 8, 0);
            g.pose().scale(2, 2, 1);
            g.drawString(font, num, 0, 0, 0xFF5A4E44, false);
        }
        g.pose().popPose();
        g.pose().popPose();

        drawInfo(g, l, info);
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** Wedge {@code slot}: an emblem's wedge shows the member it would pick (Emblems). */
    private static RadialArt.Slot slot(int slot) {
        int i = ClientCoreState.seatOf(slot);
        ItemStack stack = ClientCoreState.slotStack(slot);
        boolean active = ClientCoreState.slotActive(slot);
        boolean selected = slot == ClientCoreState.selectedSlot();
        if (stack.isEmpty()) return new RadialArt.Slot(false, 0xFFFFFF, selected, false, false, 0);
        RelicGenome genome = ClientCoreState.genome(i);
        Integer rgb = genome == null ? null : RelicItem.color(genome.rarity()).getColor();
        CastProfile profile = ClientCoreState.profile(i);
        int cd = ClientCoreState.cooldown(i);
        double cooldown = cd > 0 && profile != null && profile.cooldownTicks() > 0 ? Math.min(1.0, cd / (double) profile.cooldownTicks()) : 0;
        return new RadialArt.Slot(true, rgb == null ? 0xFFFFFF : rgb, selected, active, ClientCoreState.isMuted(i), cooldown);
    }

    /** A plaque under the ring naming the relic and what it does, with the key hints under a rule. */
    private void drawInfo(GuiGraphics g, RadialArt.Layout l, int slot) {
        RelicGenome genome = ClientCoreState.genome(slot);
        CastProfile profile = ClientCoreState.profile(slot);
        List<Component> lines = new ArrayList<>();
        int accent = ForgeFrame.BRASS_DARK & 0xFFFFFF;
        if (genome == null || profile == null) {
            lines.add(Component.translatable("screen.relicforge.empty_slot", com.jams.relicforge.core.emblem.Seats.slot(slot) + 1).withStyle(ChatFormatting.GRAY));
        } else {
            ChatFormatting rank = RelicItem.color(genome.rarity());
            if (rank.getColor() != null) accent = rank.getColor();
            lines.add(Component.literal(genome.name()).withStyle(rank));
            lines.add(genome.isActive() ? describe(profile) : describeRole(genome, slot));
            if (genome.isActive() && (genome.isReactive() || genome.isPassive())) lines.add(roleState(genome, slot));
        }
        List<FormattedCharSequence> hint = new ArrayList<>();
        int wrap = Math.min(width - 24, RadialArt.HINT_W);
        // The right-click hint fits the relic pointed at: reactives and passives switch, cast relics unequip.
        String rightClick = genome == null ? null : genome.isReactive() || genome.isPassive()
                ? "screen.relicforge.radial_hint.switch" : "screen.relicforge.radial_hint.unequip";
        for (String key : rightClick == null ? new String[] {"screen.relicforge.radial_hint.pick"}
                : new String[] {"screen.relicforge.radial_hint.pick", rightClick}) {
            hint.addAll(font.split(Component.translatable(key), wrap));
        }
        int w = 0;
        for (Component c : lines) w = Math.max(w, font.width(c));
        for (FormattedCharSequence c : hint) w = Math.max(w, font.width(c));
        w = Math.min(width - 8, w + 16);
        int h = lines.size() * 10 + 10 + hint.size() * 10 + 2, x = l.cx() - w / 2, y = l.plaqueY();
        ForgeFrame.plaque(g::fill, x, y, w, h, accent);
        int ty = y + 5;
        for (int i = 0; i < lines.size(); i++, ty += 10) {
            g.drawCenteredString(font, lines.get(i), l.cx(), ty, i == 0 ? 0xFFFFFFFF : ForgeFrame.INK);
        }
        ForgeFrame.rule(g::fill, x + 8, x + w - 8, ty + 1);
        ty += 5;
        for (FormattedCharSequence line : hint) {
            g.drawString(font, line, l.cx() - font.width(line) / 2, ty, ForgeFrame.MUTED, false);
            ty += 10;
        }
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
