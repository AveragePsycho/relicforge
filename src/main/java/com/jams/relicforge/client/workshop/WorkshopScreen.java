package com.jams.relicforge.client.workshop;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.network.StageResultPacket;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * What every workshop minigame screen shares: the panel, the title and the hint line, a local
 * shake for hits, sounds, the effects everyone nearby sees ({@link ForgeFxPacket}), the optional
 * Skip button, and sending the result. The game itself never pauses: the world goes on around
 * the smith. Walking away, or losing the workpiece from the hand, closes it with no result (the
 * stage can be tried again; the furnace's fuel is spent).
 */
public abstract class WorkshopScreen extends Screen {
    protected static final int PANEL = 0xF01E1A26, PANEL_EDGE = 0xFF5B4A7A, TEXT = 0xFFD8CFEA, MUTED = 0xFF8E84A3;
    protected static final int GOOD = 0xFF6BE08A, WARN = 0xFFE8D25A, BAD = 0xFFE0524D, EMBER = 0xFFE89A3C, DEEP = 0xFF0F0D14;

    protected final StageOpenPacket open;
    /** The station tier's window times the accessibility setting. */
    protected final double window;
    protected int panelW = 260, panelH = 200, px, py;
    private float shake;
    private int ticks, closeIn = -1;
    protected Component outcome;
    private boolean sent;

    protected WorkshopScreen(StageOpenPacket open) {
        super(Component.translatable("workshop.relicforge.stage." + open.stage().id()));
        this.open = open;
        this.window = open.window() * ClientConfig.forgeWindow();
    }

    @Override
    protected void init() {
        px = (width - panelW) / 2;
        py = (height - panelH) / 2;
        if (ClientConfig.forgeSkip()) {
            addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.workshop.skip"), b -> skip())
                    .bounds(px + panelW - 64, py + 4, 58, 14).build());
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected InteractionHand hand() {
        return open.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
        shake *= 0.7f;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (closeIn >= 0) {
            if (--closeIn <= 0) onClose();
            return;
        }
        boolean far = mc.player.distanceToSqr(Vec3.atCenterOf(open.pos())) > 8 * 8;
        if (far || !WorkpieceNbt.is(mc.player.getItemInHand(hand()))) {
            onClose();
            return;
        }
        tickGame();
    }

    protected abstract void tickGame();

    protected int ticks() {
        return ticks;
    }

    protected boolean finished() {
        return sent;
    }

    // --- results and feedback ----------------------------------------------------------------

    protected void send(boolean disaster, double score, double aux, String lean, List<String> picks, List<Double> strengths, int medium,
                        Component outcomeText) {
        if (sent) return;
        sent = true;
        outcome = outcomeText;
        closeIn = disaster ? 40 : 25;
        ModNetwork.CHANNEL.sendToServer(new StageResultPacket(open.pos(), open.stage(), open.offhand(), false, disaster, score, aux,
                lean, picks, strengths, medium));
    }

    private void skip() {
        if (sent) return;
        sent = true;
        ModNetwork.CHANNEL.sendToServer(new StageResultPacket(open.pos(), open.stage(), open.offhand(), true, false, 0, 0, "",
                List.of(), List.of(), 0));
        onClose();
    }

    protected void fx(ForgeFxPacket.Kind kind) {
        ModNetwork.CHANNEL.sendToServer(new ForgeFxPacket(open.pos(), kind));
    }

    protected void sound(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** A hit: the panel jolts and the camera shakes. */
    protected void hit(float strength) {
        shake = Math.max(shake, strength * 6);
        ScreenFx.shake(strength * 0.5f, 6);
    }

    // --- drawing ------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int ox = shake > 0.3f ? (int) ((Math.random() - 0.5) * shake) : 0;
        int oy = shake > 0.3f ? (int) ((Math.random() - 0.5) * shake) : 0;
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        g.fill(px - 1, py - 1, px + panelW + 1, py + panelH + 1, PANEL_EDGE);
        g.fill(px, py, px + panelW, py + panelH, PANEL);
        g.drawString(font, title, px + 8, py + 7, TEXT, false);
        drawGame(g, mouseX, mouseY, partialTick);
        if (outcome != null) {
            int w = font.width(outcome);
            g.fill(px + panelW / 2 - w / 2 - 6, py + panelH - 30, px + panelW / 2 + w / 2 + 6, py + panelH - 14, 0xE0000000);
            g.drawString(font, outcome, px + panelW / 2 - w / 2, py + panelH - 26, 0xFFFFFFFF, false);
        } else {
            Component hint = Component.translatable("screen.relicforge.workshop.hint." + open.stage().id());
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(hint, panelW - 16);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                g.drawString(font, lines.get(i), px + 8, py + panelH - 22 + i * 10, MUTED, false);
            }
        }
        g.pose().popPose();
        super.render(g, mouseX, mouseY, partialTick);
    }

    protected abstract void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick);

    /** A horizontal meter with a label and a value in percent. */
    protected void meter(GuiGraphics g, int x, int y, int w, double value, int colour, Component label) {
        g.fill(x, y, x + w, y + 6, DEEP);
        g.fill(x, y, x + (int) Math.round(w * Math.max(0, Math.min(1, value))), y + 6, colour);
        g.drawString(font, label, x, y - 10, MUTED, false);
    }

    protected static void ring(GuiGraphics g, int cx, int cy, double r, int colour, int thickness) {
        int steps = Math.max(24, (int) (r * 4));
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    protected static void line(GuiGraphics g, double x0, double y0, double x1, double y1, int colour, int thickness) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) Math.ceil(len));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int x = (int) Math.round(x0 + (x1 - x0) * t), y = (int) Math.round(y0 + (y1 - y0) * t);
            g.fill(x - thickness / 2, y - thickness / 2, x + (thickness + 1) / 2, y + (thickness + 1) / 2, colour);
        }
    }

    protected static int lerpColour(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    protected static Stage stage(StageOpenPacket p) {
        return p.stage();
    }
}
