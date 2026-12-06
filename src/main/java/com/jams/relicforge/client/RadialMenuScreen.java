package com.jams.relicforge.client;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.emblem.Seats;
import com.jams.relicforge.core.ui.EmblemFan;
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
 * Instrument family. Hold the radial key to open, point at a relic, release to select it. The ring is drawn by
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
    /** The open emblem fan (Emblems step 4), its slot, the member pointed at (-1: its hub), when it opened. */
    private EmblemFan.Geometry fan;
    private int fanSlot = -1, hoveredMember = -1;
    private long fanOpenedAt;
    /** Where the pointer was when the fan opened: until it moves, release picks the member last used. */
    private double fanMouseX, fanMouseY;
    private boolean fanMoved;
    private final float[] fanPush = new float[Seats.MEMBERS];
    /** The emblem wedge the pointer is resting on, and since when (its fan opens after {@link EmblemFan#DWELL_MS}). */
    private int dwellSlot = -1;
    private long dwellSince;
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
        if (!radialKeyHeld()) pickAndClose();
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

    static boolean isPhysicallyDown(KeyMapping mapping) {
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
            pickAndClose();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // While a fan is open, 1-6 pick its members; otherwise 1-0 pick a slot (an emblem's last-used member).
        if (fan != null && keyCode >= GLFW.GLFW_KEY_1 && keyCode < GLFW.GLFW_KEY_1 + fan.members()) {
            pickSeat(Seats.seat(fanSlot, keyCode - GLFW.GLFW_KEY_1));
            return true;
        }
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9) {
            pickSlot(keyCode - GLFW.GLFW_KEY_1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_0) {
            pickSlot(9);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (fan != null && fan.onFan(mouseX, mouseY)) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                int member = fan.memberAt(mouseX, mouseY);
                if (member < 0) {
                    // Sneak + right-click on the fan's hub takes the whole emblem off.
                    if (hasShiftDown()) {
                        ModNetwork.CHANNEL.sendToServer(new UnequipPacket(fanSlot));
                        UiSounds.click(0.8f);
                    }
                    return true;
                }
                int seat = Seats.seat(fanSlot, member);
                RelicGenome g = ClientCoreState.genome(seat);
                if (g != null && (g.isReactive() || g.isPassive())) {
                    ModNetwork.CHANNEL.sendToServer(new MutePacket(seat));
                    UiSounds.click(0.8f);
                }
                return true;
            }
            pickAndClose();
            return true;
        }
        int slot = wheelSlotAt(mouseX, mouseY);
        if (slot < 0) return super.mouseClicked(mouseX, mouseY, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (ClientCoreState.slotStack(slot).isEmpty()) return true;
            int seat = ClientCoreState.seatOf(slot);
            RelicGenome g = ClientCoreState.genome(seat);
            boolean mutable = !ClientCoreState.isEmblem(slot) && g != null && (g.isReactive() || g.isPassive());
            if (mutable && !hasShiftDown()) ModNetwork.CHANNEL.sendToServer(new MutePacket(seat));
            else if (!ClientCoreState.isEmblem(slot) || hasShiftDown()) ModNetwork.CHANNEL.sendToServer(new UnequipPacket(slot));
            UiSounds.click(0.8f);
            return true;
        }
        pickSlot(slot);
        return true;
    }

    /** Picks what's pointed at: a fan's member (its hub: the member last used), else the pointed wedge. */
    private void pickAndClose() {
        if (fan != null && hovered == fanSlot) {
            if (hoveredMember >= 0) pickSeat(Seats.seat(fanSlot, hoveredMember));
            else pickSlot(fanSlot);
            return;
        }
        pickSlot(hovered);
    }

    /** Picks slot {@code slot}: its relic, or its emblem's last-used member. */
    private void pickSlot(int slot) {
        if (closing) return;
        closing = true;
        if (slot >= 0 && slot < SpatialCore.SLOTS) {
            ClientCoreState.select(ClientCoreState.seatOf(slot)); // optimistic; the server confirms in its next state packet
            ModNetwork.CHANNEL.sendToServer(new SelectSlotPacket(Seats.first(slot), true));
            UiSounds.click(1.0f);
            if (ClientCoreState.isEmblem(slot)) CoreHudOverlay.flashPicked();
        }
        onClose();
    }

    /** Picks one member of an emblem. */
    private void pickSeat(int seat) {
        if (closing) return;
        closing = true;
        if (Seats.valid(seat) && !ClientCoreState.stack(seat).isEmpty()) {
            ClientCoreState.select(seat);
            ModNetwork.CHANNEL.sendToServer(new SelectSlotPacket(seat, false));
            UiSounds.click(1.1f);
            CoreHudOverlay.flashPicked();
        }
        onClose();
    }

    private boolean radialKeyHeld() {
        if (minecraft == null) return false;
        return isPhysicallyDown(ModKeys.RADIAL);
    }

    /** The main wheel's wedge under a point (the shrunken wheel's while a fan is open), or -1. */
    private int wheelSlotAt(double mouseX, double mouseY) {
        RadialArt.Layout l = RadialArt.layout(width, height);
        if (fan == null) return RadialArt.slotAt(l, SpatialCore.SLOTS, mouseX, mouseY);
        if (!fan.onWheel(l, mouseX, mouseY)) return -1;
        double[] p = fan.toWheel(l, mouseX, mouseY);
        return RadialArt.slotAt(l, SpatialCore.SLOTS, p[0], p[1]);
    }

    private void openFan(RadialArt.Layout l, int slot, long now, double mouseX, double mouseY) {
        fanMouseX = mouseX;
        fanMouseY = mouseY;
        fanMoved = false;
        fanSlot = slot;
        fan = EmblemFan.of(l, slot, SpatialCore.SLOTS, ClientCoreState.members(slot), Seats.member(ClientCoreState.seatOf(slot)), width, height);
        fanOpenedAt = now;
        hoveredMember = -1;
        java.util.Arrays.fill(fanPush, 0);
        UiSounds.click(1.25f);
    }

    private void closeFan() {
        fan = null;
        fanSlot = -1;
        hoveredMember = -1;
        dwellSlot = -1;
    }

    /** Works out what the pointer is on this frame: a fan's member or hub, a wedge, and whether a fan opens or closes. */
    private void point(RadialArt.Layout l, int mouseX, int mouseY, long now) {
        int n = SpatialCore.SLOTS;
        if (fan != null) {
            if (!fanMoved && Math.hypot(mouseX - fanMouseX, mouseY - fanMouseY) > 4) fanMoved = true;
            if (!fanMoved) {
                hovered = fanSlot;
                hoveredMember = -1;
                return;
            }
            if (fan.onFan(mouseX, mouseY)) {
                int was = hoveredMember;
                hovered = fanSlot;
                hoveredMember = fan.memberAt(mouseX, mouseY);
                if (hoveredMember != was && hoveredMember >= 0) UiSounds.tick(hoveredMember, fan.members());
                return;
            }
            if (fan.onWheel(l, mouseX, mouseY)) {
                double[] p = fan.toWheel(l, mouseX, mouseY);
                int s = RadialArt.slotAt(l, n, p[0], p[1]);
                if (s < 0 || s == fanSlot) {
                    hovered = fanSlot;
                    hoveredMember = -1;
                    return;
                }
                // Pointing back at another wedge leaves the fan.
                closeFan();
                hovered = s;
                UiSounds.tick(s, n);
            }
            return;
        }
        int was = hovered;
        hovered = RadialArt.slotAt(l, n, mouseX, mouseY);
        if (hovered != was && hovered >= 0) UiSounds.tick(hovered, n);
        if (hovered >= 0 && ClientCoreState.isEmblem(hovered) && ClientCoreState.members(hovered) > 1) {
            if (dwellSlot != hovered) {
                dwellSlot = hovered;
                dwellSince = now;
            } else if (now - dwellSince >= EmblemFan.DWELL_MS) {
                openFan(l, hovered, now, mouseX, mouseY);
            }
        } else {
            dwellSlot = -1;
        }
    }

    private static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int n = SpatialCore.SLOTS;
        RadialArt.Layout l = RadialArt.layout(width, height);
        long now = Util.getMillis();
        point(l, mouseX, mouseY, now);
        int cx = l.cx(), cy = l.cy();

        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float k = 1 - (float) Math.exp(-22 * dt);
        for (int i = 0; i < n; i++) push[i] += ((i == hovered && fan == null ? 1 : 0) - push[i]) * k;
        for (int i = 0; i < fanPush.length; i++) fanPush[i] += ((fan != null && i == hoveredMember ? 1 : 0) - fanPush[i]) * k;

        RadialArt.Slot[] slots = new RadialArt.Slot[n];
        for (int i = 0; i < n; i++) slots[i] = slot(i);

        // Opens with a quick grow from the middle; with a fan open the wheel shrinks and slides away from it.
        float t = Math.min(1, (now - openedAt) / (float) OPEN_MS), grow = 1 - (1 - t) * (1 - t) * (1 - t);
        float f = fan == null ? 0 : ease((now - fanOpenedAt) / (float) EmblemFan.OPEN_MS);
        float scale = (0.86f + 0.14f * grow) * (1 - f * (1 - EmblemFan.WHEEL_SCALE));
        float wx = fan == null ? cx : cx + (fan.wheelX() - cx) * f, wy = fan == null ? cy : cy + (fan.wheelY() - cy) * f;
        g.pose().pushPose();
        g.pose().translate(wx, wy, 0);
        g.pose().scale(scale, scale, 1);
        g.pose().translate(-cx, -cy, 0);
        g.drawManaged(() -> RadialArt.draw(g::fill, l, slots, fan != null ? fanSlot : hovered, push));

        for (int i = 0; i < n; i++) {
            int[] p = RadialArt.at(l, i, n, l.iconRadius() + RadialArt.PUSH * push[i]);
            ItemStack stack = ClientCoreState.slotStack(i);
            if (!stack.isEmpty()) {
                g.renderItem(stack, p[0] - 8, p[1] - 8);
                if (ClientCoreState.isEmblem(i)) memberPips(g, i, p[0], p[1] + 10);
                if (slots[i].muted()) {
                    for (int q = -7; q < 7; q++) g.fill(p[0] + q, p[1] - q - 1, p[0] + q + 1, p[1] - q + 1, ForgeKit.Wheel.BLOCKED);
                }
            }
            int[] q = RadialArt.at(l, i, n, l.numberRadius() + RadialArt.PUSH * push[i]);
            String num = String.valueOf((i + 1) % 10);
            int colour = slots[i].selected() ? ForgeKit.Wheel.PICKED : i == hovered ? ForgeKit.WHITE : stack.isEmpty() ? ForgeKit.Wheel.NUMBER_EMPTY : ForgeKit.Wheel.NUMBER;
            g.drawString(font, num, q[0] - font.width(num) / 2 + 1, q[1] - 4, colour, true);
        }

        // The hub shows the pointed-at relic (or the selected one) large.
        int info = fan != null && hovered == fanSlot
                ? (hoveredMember >= 0 ? Seats.seat(fanSlot, hoveredMember) : ClientCoreState.seatOf(fanSlot))
                : hovered >= 0 ? ClientCoreState.seatOf(hovered) : ClientCoreState.selected;
        if (fan == null) hub(g, l, info);
        g.pose().popPose();

        if (fan != null) drawFan(g, f, info);
        drawInfo(g, l, info);
        super.render(g, mouseX, mouseY, partialTick);
    }

    /** The relic {@code seat} large in a ring's hub (or the slot's number when it's empty). */
    private void hub(GuiGraphics g, RadialArt.Layout l, int seat) {
        ItemStack shown = ClientCoreState.stack(seat);
        g.pose().pushPose();
        if (!shown.isEmpty()) {
            float s = Math.min(2f, (l.hub() - 4) / 9f);
            g.pose().translate(l.cx() - 8 * s, l.cy() - 8 * s, 0);
            g.pose().scale(s, s, 1);
            g.renderItem(shown, 0, 0);
        } else {
            String num = String.valueOf((Seats.slot(seat) + 1) % 10);
            g.pose().translate(l.cx() - font.width(num) + 1, l.cy() - 8, 0);
            g.pose().scale(2, 2, 1);
            g.drawString(font, num, 0, 0, ForgeKit.Wheel.NUMBER_FAINT, false);
        }
        g.pose().popPose();
    }

    /** Small pips under an emblem's medallion, one per member in its rank's colour, the one it would pick lit. */
    private void memberPips(GuiGraphics g, int slot, int cx, int y) {
        int k = ClientCoreState.members(slot), pick = Seats.member(ClientCoreState.seatOf(slot));
        int x0 = cx - (k * 4 - 1) / 2;
        for (int m = 0; m < k; m++) {
            RelicGenome gm = ClientCoreState.genome(Seats.seat(slot, m));
            int c = ForgeKit.BLACK | RankColours.of(gm, ForgeKit.rgb(ForgeKit.Wheel.UNRANKED));
            if (m != pick) c = ForgeFrame.mix(c, ForgeKit.BLACK, 0.5);
            g.fill(x0 + m * 4 - (m == pick ? 1 : 0), y - (m == pick ? 1 : 0), x0 + m * 4 + 3 + (m == pick ? 1 : 0), y + 3 + (m == pick ? 1 : 0),
                    m == pick ? ForgeKit.Wheel.HEART : ForgeFrame.FIELD);
            g.fill(x0 + m * 4, y, x0 + m * 4 + 3, y + 3, c);
        }
    }

    /**
     * The open fan: the emblem's members as a ring of their own, near the middle and larger than the shrunken wheel,
     * grown in over {@link EmblemFan#OPEN_MS}, with a brass stem back to the emblem's wedge.
     */
    private void drawFan(GuiGraphics g, float f, int info) {
        RadialArt.Layout fl = fan.fan();
        int k = fan.members();
        RadialArt.Slot[] members = new RadialArt.Slot[k];
        for (int m = 0; m < k; m++) members[m] = seatSlot(Seats.seat(fanSlot, m));
        // The stem: from the fan's rim back toward the wheel.
        double sx = fan.wheelX() - fl.cx(), sy = fan.wheelY() - fl.cy(), len = Math.max(1, Math.hypot(sx, sy));
        var contents = ClientCoreState.emblem(fanSlot);
        int colour = contents == null ? ForgeFrame.BRASS : com.jams.relicforge.RelicContent.purposes().get(contents.purpose())
                .map(com.jams.relicforge.core.emblem.Purpose::colour).orElse(ForgeFrame.BRASS);
        g.pose().pushPose();
        float s = 0.6f + 0.4f * f;
        g.pose().translate(fl.cx(), fl.cy(), 0);
        g.pose().scale(s, s, 1);
        g.pose().translate(-fl.cx(), -fl.cy(), 0);
        double wheelRim = RadialArt.layout(width, height).rOut() * fan.wheelScale();
        for (double d = fl.rOut() + RadialArt.PUSH; d < len - wheelRim; d += 1) {
            int x = fl.cx() + (int) Math.round(sx / len * d), y = fl.cy() + (int) Math.round(sy / len * d);
            g.fill(x - 1, y - 1, x + 1, y + 1, ForgeKit.alpha(colour, (int) (0xC0 * f)));
        }
        g.drawManaged(() -> RadialArt.draw(g::fill, fl, members, hoveredMember, fanPush, fan.turn()));
        // The resonance ring round the hub (step 5): brighter the fuller the emblem; a full six breathes.
        double pulse = 0.5 + 0.5 * Math.sin(net.minecraft.Util.getMillis() / 300.0);
        g.drawManaged(() -> RadialArt.resonance(g::fill, fl, colour, com.jams.relicforge.core.emblem.EmblemRules.ringLight(k), pulse));
        for (int m = 0; m < k; m++) {
            int[] p = RadialArt.at(fl, m, k, fl.iconRadius() + RadialArt.PUSH * fanPush[m], fan.turn());
            ItemStack stack = ClientCoreState.stack(Seats.seat(fanSlot, m));
            g.pose().pushPose();
            g.pose().translate(p[0] - 10, p[1] - 10, 0);
            g.pose().scale(1.25f, 1.25f, 1);
            g.renderItem(stack, 0, 0);
            g.pose().popPose();
            if (members[m].muted()) {
                for (int q = -8; q < 8; q++) g.fill(p[0] + q, p[1] - q - 1, p[0] + q + 1, p[1] - q + 1, ForgeKit.Wheel.BLOCKED);
            }
            int[] q = RadialArt.at(fl, m, k, fl.numberRadius() + RadialArt.PUSH * fanPush[m], fan.turn());
            String num = String.valueOf(m + 1);
            int c = members[m].selected() ? ForgeKit.Wheel.PICKED : m == hoveredMember ? ForgeKit.WHITE : ForgeKit.Wheel.NUMBER;
            g.drawString(font, num, q[0] - font.width(num) / 2 + 1, q[1] - 4, c, true);
        }
        hub(g, fl, info);
        g.pose().popPose();
    }

    /** Wedge {@code slot}: an emblem's wedge shows the member it would pick (Emblems). */
    private static RadialArt.Slot slot(int slot) {
        ItemStack stack = ClientCoreState.slotStack(slot);
        boolean active = ClientCoreState.slotActive(slot);
        boolean selected = slot == ClientCoreState.selectedSlot();
        if (stack.isEmpty()) return new RadialArt.Slot(false, ForgeKit.rgb(ForgeKit.WHITE), selected, false, false, 0);
        RadialArt.Slot s = seatSlot(ClientCoreState.seatOf(slot));
        return new RadialArt.Slot(true, s.rgb(), selected, active, s.muted(), s.cooldown());
    }

    /** One relic's wedge: its rank colour, picked, switched on, switched off, its cooldown. */
    private static RadialArt.Slot seatSlot(int seat) {
        RelicGenome genome = ClientCoreState.genome(seat);
        if (genome == null) return RadialArt.Slot.EMPTY;
        int rgb = RankColours.of(genome, ForgeKit.rgb(ForgeKit.WHITE));
        CastProfile profile = ClientCoreState.profile(seat);
        int cd = ClientCoreState.cooldown(seat);
        double cooldown = cd > 0 && profile != null && profile.cooldownTicks() > 0 ? Math.min(1.0, cd / (double) profile.cooldownTicks()) : 0;
        boolean active = ClientCoreState.isToggled(seat) || ClientCoreState.channeling == seat;
        return new RadialArt.Slot(true, rgb, seat == ClientCoreState.selected, active, ClientCoreState.isMuted(seat), cooldown);
    }

    /** A plaque under the ring naming the relic and what it does, with the key hints under a rule. */
    private void drawInfo(GuiGraphics g, RadialArt.Layout l, int slot) {
        RelicGenome genome = ClientCoreState.genome(slot);
        CastProfile profile = ClientCoreState.profile(slot);
        List<Component> lines = new ArrayList<>();
        int accent = ForgeKit.rgb(ForgeFrame.BRASS_DARK);
        if (genome == null || profile == null) {
            lines.add(Component.translatable("screen.relicforge.empty_slot", com.jams.relicforge.core.emblem.Seats.slot(slot) + 1).withStyle(ChatFormatting.GRAY));
        } else {
            accent = RankColours.of(genome, accent);
            lines.add(Component.literal(genome.name()).withStyle(RelicItem.style(genome)));
            lines.add(genome.isActive() ? describe(profile) : describeRole(genome, slot));
            if (genome.isActive() && (genome.isReactive() || genome.isPassive())) lines.add(roleState(genome, slot));
            // An emblem's member: which emblem, which member, and the resonance it shares.
            var e = ClientCoreState.emblem(Seats.slot(slot));
            if (e != null) {
                lines.add(Component.translatable("screen.relicforge.radial.member", com.jams.relicforge.item.EmblemItem.purposeName(e.purpose()),
                        Seats.member(slot) + 1, e.members().size(), String.format(Locale.ROOT, "%.1f", e.resonance() * 100)).withStyle(ChatFormatting.GRAY));
            }
        }
        // The right-click hint fits the relic pointed at: reactives and passives switch, cast relics unequip.
        boolean member = ClientCoreState.isEmblem(Seats.slot(slot));
        boolean mutable = genome != null && (genome.isReactive() || genome.isPassive());
        String rightClick = genome == null ? null
                : member ? (fan != null ? (mutable ? "screen.relicforge.radial_hint.fan_switch" : "screen.relicforge.radial_hint.fan_unequip")
                        : "screen.relicforge.radial_hint.emblem_unequip")
                : mutable ? "screen.relicforge.radial_hint.switch" : "screen.relicforge.radial_hint.unequip";
        List<Component> hints = new ArrayList<>();
        hints.add(fan != null ? Component.translatable("screen.relicforge.radial_hint.fan_pick", fan.members())
                : Component.translatable(member ? "screen.relicforge.radial_hint.emblem_pick" : "screen.relicforge.radial_hint.pick"));
        if (rightClick != null) hints.add(Component.translatable(rightClick));
        List<FormattedCharSequence> top = wrap(lines, width - 24), hint = wrap(hints, Math.min(width - 24, RadialArt.HINT_W));
        int w = plaqueWidth(top, hint), h = plaqueHeight(top, hint);
        int x = Math.max(4, Math.min(width - 4 - w, l.cx() - w / 2));
        int y = Math.max(2, Math.min(l.plaqueY(), height - 2 - h));
        if (fan != null) {
            // With a fan open the plaque finds room round the fan, clear of both rings; with the fan and wheel one
            // over the other, it wraps narrow and stands beside the fan.
            int[] at = EmblemFan.spot(fan, l, w, h, width, height);
            int narrow = Math.max(120, EmblemFan.sideRoom(fan, width)) - 16;
            // Failing that, wrapped narrow; on a small screen, narrow without the key hints.
            for (int tries = 0; at == null && tries < 2; tries++) {
                List<FormattedCharSequence> nTop = wrap(lines, narrow), nHint = tries == 0 ? wrap(hints, narrow) : List.of();
                int nw = plaqueWidth(nTop, nHint), nh = plaqueHeight(nTop, nHint);
                at = EmblemFan.spot(fan, l, nw, nh, width, height);
                if (at != null) {
                    top = nTop;
                    hint = nHint;
                    w = nw;
                    h = nh;
                }
            }
            if (at == null) at = EmblemFan.plaque(fan, l, w, h, width, height);
            x = at[0];
            y = at[1];
        }
        ForgeFrame.plaque(g::fill, x, y, w, h, accent);
        int ty = y + 5;
        for (int i = 0; i < top.size(); i++, ty += 10) {
            g.drawCenteredString(font, top.get(i), x + w / 2, ty, i == 0 ? ForgeKit.WHITE : ForgeFrame.INK);
        }
        if (!hint.isEmpty()) ForgeFrame.rule(g::fill, x + 8, x + w - 8, ty + 1);
        ty += 5;
        for (FormattedCharSequence line : hint) {
            g.drawString(font, line, x + w / 2 - font.width(line) / 2, ty, ForgeFrame.MUTED, false);
            ty += 10;
        }
    }

    private List<FormattedCharSequence> wrap(List<Component> lines, int width) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component c : lines) out.addAll(font.split(c, Math.max(40, width)));
        return out;
    }

    private int plaqueWidth(List<FormattedCharSequence> top, List<FormattedCharSequence> hint) {
        int w = 0;
        for (FormattedCharSequence c : top) w = Math.max(w, font.width(c));
        for (FormattedCharSequence c : hint) w = Math.max(w, font.width(c));
        return Math.min(width - 8, w + 16);
    }

    private static int plaqueHeight(List<FormattedCharSequence> top, List<FormattedCharSequence> hint) {
        return top.size() * 10 + (hint.isEmpty() ? 0 : 10 + hint.size() * 10) + 2;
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
        if (ClientCoreState.isSilent(slot)) return Component.translatable("screen.relicforge.role.silent").withStyle(ChatFormatting.GRAY); // rf494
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
