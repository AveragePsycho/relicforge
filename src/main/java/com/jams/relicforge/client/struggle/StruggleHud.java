package com.jams.relicforge.client.struggle;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StrugglePacket;
import com.jams.relicforge.network.StrugglePressPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The struggle prompt (core.struggle, Jams's reference screenshot): a key cap under the crosshair with a white ring that
 * fills as the held player mashes and drains in a lull. The key is the swap-hands key (F unless rebound), so nothing new
 * to bind and nothing to clash with: while held, its presses are taken for the struggle and the hands don't swap. No
 * words: the cap and its ring are the whole tell.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class StruggleHud {
    private StruggleHud() {}

    private static boolean active;
    /** The server's fill, and the one drawn (eased toward it). */
    private static float target, shown, shownO;
    /** Ticks since it showed (pops in), since the last press (the cap dips), and since breaking free (it bursts away). */
    private static int age, sincePress = 99, freeFor = -1;

    /** The key the struggle is mashed on. */
    public static KeyMapping key() {
        return Minecraft.getInstance().options.keySwapOffhand;
    }

    public static boolean active() {
        return active;
    }

    public static void receive(byte op, float share) {
        switch (op) {
            case StrugglePacket.SHOW -> {
                if (!active) {
                    active = true;
                    age = 0;
                    shown = shownO = share;
                    freeFor = -1;
                    // presses made before it showed don't count
                    while (key().consumeClick()) {}
                }
                target = share;
            }
            case StrugglePacket.FREE -> {
                active = false;
                target = 1;
                freeFor = 0;
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ARMOR_EQUIP_CHAIN, 1.5f, 0.7f));
            }
            default -> {
                active = false;
                freeFor = -1;
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START) {
            // Before vanilla reads its keys this tick: the swap-hands presses are the struggle's.
            if (!active) return;
            if (mc.player == null) {
                active = false;
                return;
            }
            while (key().consumeClick()) {
                if (mc.screen != null) continue;
                ModNetwork.CHANNEL.sendToServer(new StrugglePressPacket());
                sincePress = 0;
                target = Math.min(1, target + 0.02f); // feels immediate; the server's number takes over at once
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ARMOR_EQUIP_LEATHER, 0.8f + 0.6f * shown, 0.35f));
            }
            return;
        }
        shownO = shown;
        shown += (target - shown) * 0.4f;
        age++;
        sincePress++;
        if (freeFor >= 0 && ++freeFor > FREE_TICKS) freeFor = -1;
    }

    private static final int FREE_TICKS = 7;

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "struggle", StruggleHud::render);
        }
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.options.hideGui || mc.player == null || (!active && freeFor < 0)) return;
        float fill = shownO + (shown - shownO) * partial;
        float scale;
        int alpha = 255;
        if (freeFor >= 0) {
            float t = (freeFor + partial) / FREE_TICKS;
            scale = 1 + 0.6f * t;
            alpha = (int) (255 * (1 - t));
            fill = 1;
            if (alpha <= 8) return;
        } else {
            float in = Math.min(1, (age + partial) / 4f);
            float dip = sincePress < 3 ? 0.9f + 0.033f * (sincePress + partial) : 1f;
            scale = (0.6f + 0.4f * in) * dip;
        }
        int cx = width / 2, cy = height / 2 + 36;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0);
        pose.scale(scale, scale, 1);
        if (freeFor < 0 && sincePress < 2) pose.translate((sincePress % 2 == 0 ? 1 : -1) * 0.6f, 0, 0);
        drawCap(g, mc.font, alpha);
        drawRing(g, fill, alpha);
        pose.popPose();
    }

    private static int a(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    /** A grey key cap, lit from above, with the key's name on it. */
    private static void drawCap(GuiGraphics g, Font font, int alpha) {
        g.fill(-10, -10, 10, 11, a(0x1C1C20, alpha));     // outline
        g.fill(-9, -9, 9, 10, a(0x34343A, alpha));        // skirt (the lip shows at the bottom)
        g.fill(-8, -9, 8, 7, a(0x5A5A62, alpha));         // face
        g.fill(-8, -9, 8, -8, a(0x7A7A84, alpha));        // lit top edge
        String name = key().getTranslatedKeyMessage().getString();
        if (name.length() > 3) name = name.substring(0, 3);
        float s = name.length() > 1 ? 0.75f : 1f;
        g.pose().pushPose();
        g.pose().scale(s, s, 1);
        g.drawString(font, name, Math.round(-font.width(name) / 2f), -font.lineHeight / 2 - 1, a(0xF2F2F2, alpha), false);
        g.pose().popPose();
    }

    /** The ring round the cap: faint all round, white as far as it's filled, clockwise from the top. */
    private static void drawRing(GuiGraphics g, float fill, int alpha) {
        final int steps = 72;
        final float r = 15.5f;
        var pose = g.pose();
        for (int i = 0; i < steps; i++) {
            double ang = -Math.PI / 2 + 2 * Math.PI * i / steps;
            boolean lit = (i + 0.5f) / steps <= fill;
            // each bead placed off the pixel grid, so the ring reads round at any GUI scale
            pose.pushPose();
            pose.translate((float) (Math.cos(ang) * r), (float) (Math.sin(ang) * r), 0);
            pose.scale(0.8f, 0.8f, 1);
            g.fill(-1, -1, 1, 1, lit ? a(0xF4F4F4, alpha) : a(0x000000, alpha * 70 / 255));
            pose.popPose();
        }
    }
}
