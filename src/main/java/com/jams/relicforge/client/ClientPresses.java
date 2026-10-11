package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.network.PressStatePacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Where the player's presses stand (rf258, from network.PressStatePacket), drawn by the core HUD on the picked relic:
 * a timed press filling the slot's frame (white once it counts as a hold, gold as it nears going off by itself), the
 * kit's steps as pips with its window running out along the bottom, and a waiting aim mark as a corner badge plus a
 * reticle where the mark lies in the world, with its time left.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientPresses {
    private ClientPresses() {}

    private static final PressStatePacket[] SLOTS = new PressStatePacket[SpatialCore.SLOTS];
    /** How long each slot's mark had left when it was set, for its timer. */
    private static final long[] MARK_TOTAL = new long[SpatialCore.SLOTS];
    /** Where each waiting mark is on screen this frame (x, y), or null behind the camera or with none. */
    private static final float[][] MARK_SPOTS = new float[SpatialCore.SLOTS][];

    public static void accept(PressStatePacket msg) {
        int slot = msg.slot();
        if (slot < 0 || slot >= SLOTS.length) return;
        PressStatePacket old = SLOTS[slot];
        if (msg.markUntil() > 0 && (old == null || old.markUntil() != msg.markUntil())) MARK_TOTAL[slot] = Math.max(1, msg.markUntil() - now());
        SLOTS[slot] = msg;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime();
    }

    // --- the slot ----------------------------------------------------------------------------------

    /** Draws slot {@code slot}'s presses over the panel's relic box at (x, y), {@code size} square. */
    static void drawSlot(GuiGraphics g, int x, int y, int size, int slot, float pt, long ms) {
        PressStatePacket s = slot >= 0 && slot < SLOTS.length ? SLOTS[slot] : null;
        if (s == null) return;
        double now = now() + pt;
        if (s.holdStart() >= 0) {
            double held = Math.max(0, now - s.holdStart());
            boolean ready = held >= PressRules.HOLD_TICKS;
            double share = ready ? (held - PressRules.HOLD_TICKS) / (PressRules.HOLD_MAX_TICKS - PressRules.HOLD_TICKS)
                    : held / PressRules.HOLD_TICKS;
            int colour = ready ? (share > 0.75 && (ms / 120) % 2 == 0 ? 0xFFFFFFFF : 0xFFFFD24A) : 0xC0FFFFFF;
            if (ready) frame(g, x, y, size, 1, 0x70FFFFFF); // it counts as a hold now: the whole frame lit, then filling in gold
            frame(g, x, y, size, Math.min(1, share), colour);
        }
        if (s.step() > 0 && s.steps() > 1) {
            double left = 1 - Math.min(1, (now - s.stepAt()) / PressRules.COMBO_WINDOW_TICKS);
            for (int i = 0; i < s.steps(); i++) {
                int px = x + size - 4 - (s.steps() - 1 - i) * 4, py = y + 3;
                boolean done = i < s.step(), next = i == s.step();
                int c = done ? 0xFF6FE0FF : next && (ms / 250) % 2 == 0 ? 0xFFFFFFFF : 0x80303848;
                g.fill(px - 1, py - 1, px + 2, py + 2, 0xFF0B0B10);
                g.fill(px, py, px + 1, py + 1, c);
                if (done || next) g.fill(px - 1, py, px + 2, py + 1, c);
            }
            g.fill(x + 2, y + size - 4, x + size - 2, y + size - 2, 0xC0000000);
            g.fill(x + 2, y + size - 4, x + 2 + (int) Math.round((size - 4) * left), y + size - 2, 0xFF6FE0FF);
        }
        if (s.markUntil() > now) {
            badge(g, x + 1, y + 1, (ms / 300) % 2 == 0 ? 0xFFFFB040 : 0xFFFFE0A0);
            double left = Math.min(1, (s.markUntil() - now) / MARK_TOTAL[slot]);
            g.fill(x + 2, y + size - 4, x + size - 2, y + size - 2, 0xC0000000);
            g.fill(x + 2, y + size - 4, x + 2 + (int) Math.round((size - 4) * left), y + size - 2, 0xFFFFB040);
        }
    }

    // --- the mark in the world ---------------------------------------------------------------------

    /** Where each waiting mark is on screen, with this frame's camera. */
    @SubscribeEvent
    public static void renderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        long now = now();
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f view = event.getPoseStack().last().pose(), projection = event.getProjectionMatrix();
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        for (int i = 0; i < SLOTS.length; i++) {
            MARK_SPOTS[i] = null;
            PressStatePacket s = SLOTS[i];
            if (s == null || s.markUntil() <= now) continue;
            Vec3 at = s.mark().add(0, 0.6, 0);
            Vector4f v = new Vector4f((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z), 1f);
            v.mul(view);
            v.mul(projection);
            if (v.w() <= 0.1f) continue; // behind the camera
            MARK_SPOTS[i] = new float[] {(v.x() / v.w() * 0.5f + 0.5f) * w, (0.5f - v.y() / v.w() * 0.5f) * h};
        }
    }

    /** A reticle over each waiting mark, turning as it waits, with the seconds it has left; the picked relic's brighter. */
    static void drawMarks(GuiGraphics g, int selected, float pt, long ms) {
        Minecraft mc = Minecraft.getInstance();
        double now = now() + pt;
        for (int i = 0; i < SLOTS.length; i++) {
            float[] spot = MARK_SPOTS[i];
            PressStatePacket s = SLOTS[i];
            if (spot == null || s == null || s.markUntil() <= now) continue;
            int x = Math.round(spot[0]), y = Math.round(spot[1]);
            int colour = i == selected ? 0xFFFFB040 : 0x90FFE0A0;
            int r = 6 + (int) ((ms / 150) % 2);
            g.fill(x - r, y, x - r + 3, y + 1, colour);
            g.fill(x + r - 2, y, x + r + 1, y + 1, colour);
            g.fill(x, y - r, x + 1, y - r + 3, colour);
            g.fill(x, y + r - 2, x + 1, y + r + 1, colour);
            g.fill(x, y, x + 1, y + 1, colour);
            String left = String.format(java.util.Locale.ROOT, "%.1f", Math.max(0, (s.markUntil() - now) / 20.0));
            g.drawString(mc.font, left, x - mc.font.width(left) / 2, y + r + 3, colour, true);
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        java.util.Arrays.fill(SLOTS, null);
        java.util.Arrays.fill(MARK_SPOTS, null);
    }

    /** {@code share} of the frame's edge, clockwise from the top left. */
    private static void frame(GuiGraphics g, int x, int y, int size, double share, int colour) {
        int side = size - 1, total = side * 4;
        int lit = (int) Math.round(total * Math.max(0, Math.min(1, share)));
        int run = Math.min(lit, side);
        if (run > 0) g.fill(x, y, x + run, y + 1, colour);                                   // top, left to right
        lit -= run;
        run = Math.min(lit, side);
        if (run > 0) g.fill(x + size - 1, y, x + size, y + run, colour);                     // right, downward
        lit -= run;
        run = Math.min(lit, side);
        if (run > 0) g.fill(x + size - run, y + size - 1, x + size, y + size, colour);       // bottom, right to left
        lit -= run;
        run = Math.min(lit, side);
        if (run > 0) g.fill(x, y + size - run, x + 1, y + size, colour);                     // left, upward
    }

    /** A tiny crosshair: an aim mark waits. */
    private static void badge(GuiGraphics g, int x, int y, int colour) {
        g.fill(x, y, x + 7, y + 7, 0xFF0B0B10);
        g.fill(x + 3, y + 1, x + 4, y + 6, colour);
        g.fill(x + 1, y + 3, x + 6, y + 4, colour);
        g.fill(x + 3, y + 3, x + 4, y + 4, 0xFF0B0B10);
    }
}
