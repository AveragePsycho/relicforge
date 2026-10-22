package com.jams.relicforge.client.crew;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.StackCellArt;
import com.jams.relicforge.core.ui.StackEntry;
import com.jams.relicforge.network.CrewStatusPacket;
import com.jams.relicforge.network.CrewSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Crew on the HUD (Crews, G6A/G7A): a small walnut frame per Crew-mate (their health, Mana and Stamina, up to four
 * lasting status cells, and a red bleed-out bar when they're down), wherever the player moved them with
 * {@link CrewHudMover} (left edge by default), a diamond pip at the screen's
 * edge pointing to each Crew-mate in your dimension (none in the Backrooms: there you find each other by sound and
 * sight), and their names tinted in the Crew's colour over their heads. Only while you're in a Crew.
 */
public final class CrewHud {
    private CrewHud() {}

    private static final int FRAME_W = 96, FRAME_H = 24, GAP = 3, CELL = 11;
    /** Pips for Crew-mates nearer than this (blocks) and on screen aren't drawn: you can see them. */
    private static final double NEAR = 24, FAR = 256;

    /** Where each Crew-mate is on screen this frame: x, y (GUI pixels), whether it's in front, distance. */
    private record Pip(UUID id, float x, float y, boolean front, double distance) {}

    private static final List<Pip> PIPS = new ArrayList<>();

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "crew", CrewHud::render);
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeBus {
        private ForgeBus() {}

        /** Where each Crew-mate is on screen, with this frame's camera. */
        @SubscribeEvent
        public static void renderLevel(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            PIPS.clear();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || !ClientCrew.inCrew()) return;
            Vec3 cam = event.getCamera().getPosition();
            Matrix4f view = event.getPoseStack().last().pose();
            Matrix4f projection = event.getProjectionMatrix();
            int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
            String dim = mc.level.dimension().location().toString();
            for (CrewSyncPacket.Member m : ClientCrew.members()) {
                if (m.id().equals(mc.player.getUUID())) continue;
                CrewStatusPacket.Status s = ClientCrew.status(m.id());
                if (s == null || !s.placed() || !s.dim().equals(dim)) continue;
                // A Crew-mate the client has in hand moves smoothly; otherwise the last place the server said.
                Player seen = mc.level.getPlayerByUUID(m.id());
                Vec3 at = seen != null ? seen.getPosition(event.getPartialTick()).add(0, seen.getBbHeight() + 0.5, 0) : new Vec3(s.x(), s.y() + 2.3, s.z());
                double d = at.distanceTo(cam);
                Vector4f v = new Vector4f((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z), 1f);
                v.mul(view);
                v.mul(projection);
                boolean front = v.w() > 0.1f;
                float nx = v.x() / Math.abs(v.w()), ny = v.y() / Math.abs(v.w());
                if (!front) {
                    nx = -nx;
                    ny = -ny;
                }
                PIPS.add(new Pip(m.id(), (nx * 0.5f + 0.5f) * w, (0.5f - ny * 0.5f) * h, front, d));
            }
        }

        /** Crew-mates' names over their heads in the Crew's colour (their title keeps its own). */
        @SubscribeEvent
        public static void nameTag(RenderNameTagEvent event) {
            if (!(event.getEntity() instanceof Player p) || !ClientCrew.inCrew()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || p == mc.player || !ClientCrew.mate(p.getUUID())) return;
            int colour = ClientCrew.colour();
            event.setContent(event.getContent().copy().withStyle(st -> st.withColor(colour)));
        }

        @SubscribeEvent
        public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientCrew.clear();
            PIPS.clear();
        }
    }

    // --- drawing ---------------------------------------------------------------------------------------------------

    private static void render(ForgeGui gui, GuiGraphics g, float pt, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.player == null || mc.options.hideGui) return;
        if (previewing) return; // the mover draws them itself, over its own screen
        if (!ClientCrew.inCrew() || !ClientConfig.showCrew()) return;
        frames(mc, g, width, height);
        pips(mc, g, width, height);
    }

    /** The mover (the Crew page's Move button) shows sample frames while you place them, even alone. */
    static boolean previewing;

    /** How many frames to draw and lay out: one per other member, or two samples while previewing alone. */
    static int frameCount(Minecraft mc) {
        int n = 0;
        if (mc.player != null) for (CrewSyncPacket.Member m : ClientCrew.members()) if (!m.id().equals(mc.player.getUUID())) n++;
        return previewing ? Math.max(2, n) : n;
    }

    /** The frames' block (frames only, not the status cells): x, y, width, height on a {@code width} x {@code height} screen. */
    static int[] block(int count, int width, int height) {
        double[] at = ClientConfig.crewPosition();
        int total = Math.max(FRAME_H, count * (FRAME_H + GAP) - GAP);
        int x = 4 + (int) Math.round(at[0] * Math.max(0, width - FRAME_W - 8));
        int y = 4 + (int) Math.round(at[1] * Math.max(0, height - total - 8));
        return new int[]{x, y, FRAME_W, total};
    }

    static void frames(Minecraft mc, GuiGraphics g, int width, int height) {
        List<CrewSyncPacket.Member> others = new ArrayList<>();
        for (CrewSyncPacket.Member m : ClientCrew.members()) if (!m.id().equals(mc.player.getUUID())) others.add(m);
        int count = frameCount(mc);
        if (count == 0) return;
        GuiCanvas c = GuiCanvas.fills(g);
        int[] b = block(count, width, height);
        int x = b[0], y = b[1];
        // Frames on the right half carry their status cells on their left, so the cells stay on screen.
        boolean cellsLeft = x + FRAME_W / 2 > width / 2;
        long ms = net.minecraft.Util.getMillis();
        for (int i = 0; i < count; i++) {
            CrewSyncPacket.Member m = i < others.size() ? others.get(i) : null;
            if (m == null) {
                // A sample frame for the mover: a full, unnamed Crew-mate.
                ForgeFrame.plaque(c::fill, x, y, FRAME_W, FRAME_H, ClientCrew.inCrew() ? ClientCrew.colour() : CrewRules.colour(0));
                g.drawString(mc.font, Component.translatable("screen.relicforge.crew.sample"), x + 7, y + 3, ForgeFrame.MUTED, false);
                ForgeFrame.bar(c::fill, x + 7, y + 13, FRAME_W - 12, 3, 1, 0xFFE05050, 0xFF902828);
                y += FRAME_H + GAP;
                continue;
            }
            frame(mc, g, c, m, x, y, cellsLeft, ms);
            y += FRAME_H + GAP;
        }
    }

    private static void frame(Minecraft mc, GuiGraphics g, GuiCanvas c, CrewSyncPacket.Member m, int x, int y, boolean cellsLeft, long ms) {
        int colour = 0xFF000000 | ClientCrew.colour();
        CrewStatusPacket.Status s = m.online() ? ClientCrew.status(m.id()) : null;
        boolean down = s != null && s.downed() > 0;
        ForgeFrame.plaque(c::fill, x, y, FRAME_W, FRAME_H, down ? 0xC04040 : ClientCrew.colour());
        c.fill(x + 2, y + 2, x + 4, y + FRAME_H - 2, down && (ms / 300) % 2 == 0 ? 0xFFE07060 : colour);
        String name = m.name();
        while (mc.font.width(name) > FRAME_W - 30 && name.length() > 2) name = name.substring(0, name.length() - 1);
        g.drawString(mc.font, name, x + 7, y + 3, m.online() ? ForgeFrame.INK : ForgeFrame.MUTED, false);
        if (s == null) {
            if (!m.online()) {
                Component away = Component.translatable("screen.relicforge.crew.away");
                g.drawString(mc.font, away, x + FRAME_W - 4 - mc.font.width(away), y + 3, ForgeFrame.MUTED, false);
            }
            return;
        }
        String lv = Integer.toString(s.level());
        g.drawString(mc.font, lv, x + FRAME_W - 4 - mc.font.width(lv), y + 3, 0xFFC9A0FF, false);
        int bx = x + 7, bw = FRAME_W - 12;
        if (down) {
            // Bleeding out: a red bar running down, and over it the pick-up filling in the Crew's colour.
            ForgeFrame.bar(c::fill, bx, y + 13, bw, 3, s.downed() / (double) CrewRules.DOWNED_TICKS, 0xFFE07060, 0xFF902828);
            ForgeFrame.bar(c::fill, bx, y + 18, bw, 2, s.revive(), colour, colour);
        } else {
            ForgeFrame.bar(c::fill, bx, y + 13, bw, 3, s.maxHealth() <= 0 ? 0 : s.health() / s.maxHealth(), 0xFFE05050, 0xFF902828);
            int half = (bw - 2) / 2;
            ForgeFrame.bar(c::fill, bx, y + 18, half, 2, s.maxMana() <= 0 ? 0 : s.mana() / s.maxMana(), 0xFF7FB8FF, 0xFF3A62B0);
            ForgeFrame.bar(c::fill, bx + half + 2, y + 18, bw - half - 2, 2, s.maxStamina() <= 0 ? 0 : s.stamina() / s.maxStamina(), 0xFFB6EA7A, 0xFF5E9A30);
        }
        // Up to four lasting status cells beside the frame, at half size.
        int step = CELL + 1;
        int cx = cellsLeft ? x - 3 - CELL : x + FRAME_W + 3;
        for (StackEntry e : s.cells()) {
            g.pose().pushPose();
            g.pose().translate(cx, y + 1, 0);
            g.pose().scale(0.5f, 0.5f, 1);
            StackCellArt.draw(g::fill, 0, 0, e, 1.0, false);
            g.pose().popPose();
            cx += cellsLeft ? -step : step;
        }
    }

    /** A diamond at the screen's edge toward each Crew-mate you can't see, fading with distance. */
    private static void pips(Minecraft mc, GuiGraphics g, int width, int height) {
        int colour = ClientCrew.colour();
        for (Pip p : PIPS) {
            boolean onScreen = p.front && p.x >= 0 && p.x <= width && p.y >= 0 && p.y <= height;
            if (onScreen && p.distance < NEAR) continue;
            float px = p.x, py = p.y;
            if (!onScreen) {
                // Clamp toward the point from the centre, onto a margin inside the screen.
                float cx = width / 2f, cy = height / 2f, dx = px - cx, dy = py - cy;
                float sx = (cx - 10) / Math.max(1e-3f, Math.abs(dx)), sy = (cy - 10) / Math.max(1e-3f, Math.abs(dy));
                float s = Math.min(sx, sy);
                px = cx + dx * s;
                py = cy + dy * s;
            }
            double fade = Math.max(0.25, 1 - (p.distance - NEAR) / (FAR - NEAR));
            int a = (int) (255 * fade) << 24;
            int x = Math.round(px), y = Math.round(py);
            g.fill(x - 1, y - 4, x + 1, y + 4, a | 0x0A0705);
            g.fill(x - 4, y - 1, x + 4, y + 1, a | 0x0A0705);
            g.fill(x - 2, y - 3, x + 2, y + 3, a | colour);
            g.fill(x - 3, y - 2, x + 3, y + 2, a | colour);
            g.fill(x - 1, y - 1, x + 1, y + 1, a | 0xFFFFFF);
            if (onScreen) {
                String d = Math.round(p.distance) + "m";
                g.drawString(mc.font, d, x - mc.font.width(d) / 2, y + 6, a | 0xE9DFC8, true);
            }
        }
    }
}
