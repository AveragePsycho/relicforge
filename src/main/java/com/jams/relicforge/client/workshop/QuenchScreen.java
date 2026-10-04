package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.workshop.WorkpieceNbt;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The Quench Trough. Pick a medium; the work hangs in the tongs over the trough, cooling, and the
 * player plunges it (click or Space) as it passes the medium's mark. Then it's under: the medium
 * boils against it and shoves it about, and the player leans against the boil (A/D, the arrow
 * keys, or holding the mouse on either side of the trough) to hold it level for the count.
 */
public class QuenchScreen extends WorkshopScreen {
    private static final int TROUGH_W = 170, TROUGH_H = 64;

    private QuenchGame game;
    private Medium medium;
    private final List<Button> mediumButtons = new ArrayList<>();
    private final List<float[]> bubbles = new ArrayList<>(), steam = new ArrayList<>();
    private final Random random = new Random();
    private boolean mouseHeld;
    private int mouseX, lean;
    private double lastTilt, lastDelta;
    private float plungeFlash;

    public QuenchScreen(StageOpenPacket open) {
        super(open);
        panelW = 280;
    }

    @Override
    protected void init() {
        super.init();
        mediumButtons.clear();
        if (game != null) return;
        List<String> ids = open.options();
        int w = 84, gap = 6, x0 = px + (panelW - ids.size() * w - (ids.size() - 1) * gap) / 2;
        for (int i = 0; i < ids.size(); i++) {
            Medium m = Medium.byId(ids.get(i));
            Button b = Button.builder(Component.translatable("workshop.relicforge.medium." + m.id()), btn -> start(m))
                    .bounds(x0 + i * (w + gap), py + 36, w, 18).build();
            mediumButtons.add(addRenderableWidget(tip(b, Component.translatable("workshop.relicforge.medium." + m.id() + ".desc"))));
        }
    }

    private void start(Medium m) {
        medium = m;
        game = new QuenchGame(m, open.heat(), window, open.seed());
        for (Button b : mediumButtons) removeWidget(b);
        mediumButtons.clear();
        sound(SoundEvents.BUCKET_FILL, 1f, 0.6f);
    }

    private void plunge() {
        if (game == null || finished() || game.plunged()) return;
        game.quench();
        plunged();
    }

    private void plunged() {
        sound(SoundEvents.LAVA_EXTINGUISH, 1f, 1f);
        sound(SoundEvents.GENERIC_SPLASH, 1.2f, 0.6f);
        hit(0.6f);
        plungeFlash = 1;
        for (int i = 0; i < 14; i++) steam.add(new float[]{(random.nextFloat() - 0.5f) * 80, 0, 0, 20 + random.nextInt(14)});
    }

    private void conclude() {
        sound(SoundEvents.FIRE_EXTINGUISH, 1f, 0.7f);
        send(false, game.score(), game.temperature(), "", List.of(), List.of(game.steadiness()), medium.ordinal(),
                Component.translatable("screen.relicforge.workshop.quenched", pct(game.hardness()), pct(game.brittleness()), pct(game.steadiness())));
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    @Override
    protected void tickGame() {
        plungeFlash *= 0.85f;
        tickFx();
        if (game == null || finished()) return;
        if (!game.plunged()) {
            game.advance(1);
            if (game.plunged()) plunged();
            else if (ticks() % 8 == 0) sound(SoundEvents.FIRE_AMBIENT, 1.6f, 0.2f);
            return;
        }
        lean = leanInput();
        game.lean(lean);
        game.advance(1);
        // A burst of boiling jolts the work: a sudden change in how fast it's tipping.
        double delta = game.tilt() - lastTilt;
        if (Math.abs(delta - lastDelta) > 0.025) {
            sound(SoundEvents.FIRE_EXTINGUISH, 1.4f + random.nextFloat() * 0.3f, 0.25f);
            hit(0.2f);
            for (int i = 0; i < 3; i++) steam.add(new float[]{(float) game.tilt() * 40 + (random.nextFloat() - 0.5f) * 30, 0, 0, 16});
        }
        lastTilt = game.tilt();
        lastDelta = delta;
        if (ticks() % 6 == 0) sound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.8f + random.nextFloat() * 0.4f, 0.35f);
        if (game.done()) conclude();
    }

    /** -1, 0 or 1 from the keys, or from the mouse held on one side of the trough. */
    private int leanInput() {
        long win = minecraft.getWindow().getWindow();
        int l = 0;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_A) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT)) l--;
        if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_D) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT)) l++;
        if (l == 0 && mouseHeld) {
            int cx = px + panelW / 2;
            if (mouseX < cx - 6) l = -1;
            else if (mouseX > cx + 6) l = 1;
        }
        return l;
    }

    /** Bubbles rise from the work and pop at the surface; steam puffs drift up and fade. */
    private void tickFx() {
        bubbles.removeIf(b -> (b[1] -= b[2]) < 0);
        steam.removeIf(s -> --s[3] <= 0);
        for (float[] s : steam) {
            s[1] -= 0.8f;
            s[2] += 0.25f;
        }
        if (game != null && game.plunged() && !finished()) {
            double v = QuenchGame.violence(medium, game.temperature());
            int n = random.nextFloat() < v * 0.8 ? 2 : 1;
            for (int i = 0; i < n; i++) {
                float x = (float) (game.tilt() * 20 + (random.nextFloat() - 0.5f) * 56);
                bubbles.add(new float[]{x, 26, 0.8f + random.nextFloat() * 1.4f, 1 + random.nextInt(2)});
            }
        }
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (super.clicked(x, y, button)) return true;
        if (button != 0 || game == null) return false;
        if (!game.plunged()) plunge();
        else {
            mouseHeld = true;
            mouseX = (int) x;
        }
        return true;
    }

    @Override
    protected boolean dragged(double x, double y, int button, double dx, double dy) {
        mouseX = (int) x;
        return super.dragged(x, y, button, dx, dy);
    }

    @Override
    protected boolean released(double x, double y, int button) {
        if (button == 0) mouseHeld = false;
        return super.released(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && game != null) {
            plunge();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    // --- drawing --------------------------------------------------------------------------------

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float time = ticks() + partialTick;
        int cx = px + panelW / 2, ty = py + 118;
        if (game == null) {
            Component pick = Component.translatable("screen.relicforge.workshop.medium");
            g.drawString(font, pick, cx - font.width(pick) / 2, py + 24, TEXT, false);
            drawTrough(g, cx, ty, Medium.WATER, time, 0.35f);
            drawWork(g, cx, ty - 20, 0, open.heat(), time);
            return;
        }
        Component name = Component.translatable("workshop.relicforge.medium." + medium.id());
        g.drawString(font, name, px + 10, py + 22, EMBER, false);
        if (!game.plunged()) {
            drawCooling(g, time);
            drawTrough(g, cx, ty, medium, time, 1);
            drawWork(g, cx, ty - 20 + (float) Math.sin(time * 0.2) * 1.2f, 0, game.temperature(), time);
        } else {
            drawLevel(g);
            drawTrough(g, cx, ty, medium, time, 1);
            drawWork(g, cx, ty + 30, (float) game.tilt() * 32, game.temperature() * (1 - game.holdProgress()), time);
            drawSurface(g, cx, ty, medium, time);
            drawHold(g);
        }
        drawSteam(g, cx, ty);
        if (plungeFlash > 0.05f) {
            int a = (int) (plungeFlash * 140);
            g.fill(px, py, px + panelW, py + panelH, a << 24 | 0xFFFFFF);
        }
    }

    /** The cooling bar: hot on the left, the medium's mark and its window, cold on the right. */
    private void drawCooling(GuiGraphics g, float time) {
        int bx = px + 20, by = py + 46, bw = panelW - 40, bh = 12;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, 0xFF3A3150);
        for (int i = 0; i < bw; i++) {
            double t = 1 - i / (double) bw;
            g.fill(bx + i, by, bx + i + 1, by + bh, lerpColour(0xFF3A1A10, 0xFFFFF2C0, t));
        }
        int ideal = bx + (int) ((1 - medium.ideal) * bw);
        int half = Math.max(2, (int) (game.window * bw));
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.3);
        g.fill(ideal - half, by - 5, ideal + half, by - 2, lerpColour(0xFF3F8A55, GOOD, pulse));
        g.fill(ideal, by - 7, ideal + 1, by + bh + 2, 0xFFFFFFFF);
        int now = bx + (int) ((1 - game.temperature()) * bw);
        boolean inWindow = Math.abs(game.temperature() - medium.ideal) <= game.window;
        g.fill(now - 2, by - 9, now + 3, by + bh + 4, 0xFF101018);
        g.fill(now - 1, by - 8, now + 2, by + bh + 3, inWindow ? GOOD : 0xFF5FD4E0);
        g.drawString(font, Component.translatable("screen.relicforge.workshop.harder"), bx, by + bh + 5, BAD, false);
        Component softer = Component.translatable("screen.relicforge.workshop.softer");
        g.drawString(font, softer, bx + bw - font.width(softer), by + bh + 5, 0xFF6FA8E0, false);
        Component now2 = Component.translatable(inWindow ? "screen.relicforge.workshop.quench.now" : "screen.relicforge.workshop.quench.wait");
        g.drawString(font, now2, px + panelW / 2 - font.width(now2) / 2, by + bh + 5, inWindow ? GOOD : MUTED, false);
    }

    /** The level gauge: the band to keep the needle in, and arrows showing which way you lean. */
    private void drawLevel(GuiGraphics g) {
        int bx = px + 30, by = py + 44, bw = panelW - 60, bh = 10, mid = bx + bw / 2;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, 0xFF3A3150);
        g.fill(bx, by, bx + bw, by + bh, DEEP);
        int half = (int) (game.band * bw / 2);
        g.fill(mid - half, by, mid + half, by + bh, game.level() ? 0xFF2F7A47 : 0xFF2A4A36);
        for (int i = 1; i < 8; i++) g.fill(bx + i * bw / 8, by + bh - 3, bx + i * bw / 8 + 1, by + bh, 0xFF5B4A7A);
        int needle = mid + (int) (game.tilt() * bw / 2);
        g.fill(needle - 2, by - 5, needle + 3, by + bh + 5, 0xFF101018);
        g.fill(needle - 1, by - 4, needle + 2, by + bh + 4, game.level() ? GOOD : WARN);
        g.drawString(font, "<", bx - 12, by + 1, lean < 0 ? EMBER : MUTED, false);
        g.drawString(font, ">", bx + bw + 6, by + 1, lean > 0 ? EMBER : MUTED, false);
        Component hold = Component.translatable(game.level() ? "screen.relicforge.workshop.quench.level" : "screen.relicforge.workshop.quench.tilting");
        g.drawString(font, hold, px + panelW / 2 - font.width(hold) / 2, by + bh + 6, game.level() ? GOOD : WARN, false);
    }

    /** How long is left to hold, and how steady it's been so far. */
    private void drawHold(GuiGraphics g) {
        int x = px + 20, y = py + panelH - 12, w = panelW - 40;
        meter(g, x, y, w, game.holdProgress(), 0xFF5FD4E0,
                Component.translatable("screen.relicforge.workshop.quench.steady", pct(game.steadiness())));
    }

    private static int liquid(Medium m) {
        return switch (m) {
            case WATER -> 0xFF2A5AA0;
            case OIL -> 0xFF5A4818;
            case ESSENCE -> 0xFF6A3AA0;
        };
    }

    /** The trough: banded planks, the liquid with a moving sheen. */
    private void drawTrough(GuiGraphics g, int cx, int ty, Medium m, float time, float alpha) {
        int x0 = cx - TROUGH_W / 2, x1 = cx + TROUGH_W / 2, y1 = ty + TROUGH_H;
        g.fill(x0 + 6, y1, x1 + 6, y1 + 5, 0x60000000);
        g.fill(x0, ty, x1, y1, 0xFF6B4A2B);
        g.fill(x0, ty, x1, ty + 2, 0xFF8A6238);
        for (int x = x0 + 18; x < x1 - 4; x += 22) g.fill(x, ty + 2, x + 1, y1, 0xFF5A3D22);
        g.fill(x0 - 2, ty + 12, x1 + 2, ty + 16, 0xFF8C8C96);
        g.fill(x0 - 2, y1 - 14, x1 + 2, y1 - 10, 0xFF8C8C96);
        int liq = liquid(m);
        int top = ty + 6;
        g.fill(x0 + 6, top, x1 - 6, y1 - 6, liq);
        g.fill(x0 + 6, y1 - 20, x1 - 6, y1 - 6, lerpColour(liq, 0xFF000000, 0.35));
        int sheen = (int) ((time * 1.5f) % (TROUGH_W + 40)) - 20;
        if (sheen > 6 && sheen < TROUGH_W - 26) g.fill(x0 + sheen, top + 2, x0 + sheen + 14, top + 3, 0x50FFFFFF);
        if (alpha < 1) g.fill(x0 + 6, top, x1 - 6, y1 - 6, (int) ((1 - alpha) * 160) << 24 | 0x1E1A26);
    }

    /** The surface line drawn over a plunged work, with bubbles rising to it. */
    private void drawSurface(GuiGraphics g, int cx, int ty, Medium m, float time) {
        int x0 = cx - TROUGH_W / 2 + 6, x1 = cx + TROUGH_W / 2 - 6, top = ty + 6;
        int liq = liquid(m);
        g.fill(x0, top + 1, x1, ty + TROUGH_H - 6, (0x70 << 24) | (liq & 0xFFFFFF));
        for (int x = x0; x < x1; x += 2) {
            int dy = (int) Math.round(Math.sin(x * 0.25 + time * 0.5) * 1.2 * (1 + Math.abs(game.tilt())));
            g.fill(x, top + dy, x + 2, top + dy + 1, lerpColour(liq, 0xFFFFFFFF, 0.55));
        }
        for (float[] b : bubbles) {
            int bx = cx + (int) b[0], by = top + (int) b[1];
            int s = (int) b[3];
            g.fill(bx - s, by - s, bx + s + 1, by + s + 1, 0xA0E8F4FF);
        }
    }

    /** The billet in the tongs, glowing with its heat, turned {@code degrees}. */
    private void drawWork(GuiGraphics g, int cx, float cy, float degrees, double heat, float time) {
        int colour = 0xFF000000 | WorkpieceNbt.heatColor(heat);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        if (heat > 0.25) {
            int glow = (int) (60 + 80 * heat + 30 * Math.sin(time * 0.4));
            g.fill(-34, -8, 34, 8, Math.max(0, Math.min(255, glow)) / 3 << 24 | (colour & 0xFFFFFF));
        }
        g.fill(-28, -4, 28, 4, colour);
        g.fill(-28, -4, 28, -3, lerpColour(colour, 0xFFFFFFFF, 0.4));
        g.fill(-28, 3, 28, 4, lerpColour(colour, 0xFF000000, 0.4));
        // The tongs: jaws on the billet, reins up out of the panel.
        g.fill(-4, -7, 4, -4, 0xFF4A4A52);
        g.fill(-3, -24, -1, -7, 0xFF3A3A42);
        g.fill(1, -24, 3, -7, 0xFF3A3A42);
        g.pose().popPose();
        if (heat > 0.4 && game != null && !game.plunged()) {
            for (int i = 0; i < 4; i++) {
                float ph = (time * 0.7f + i * 9) % 30;
                int x = cx - 18 + i * 12 + (int) (Math.sin(time * 0.3 + i) * 2);
                g.fill(x, (int) (cy - 8 - ph), x + 1, (int) (cy - 4 - ph), (int) (120 * (1 - ph / 30)) << 24 | 0xFFE0B0);
            }
        }
    }

    private void drawSteam(GuiGraphics g, int cx, int ty) {
        for (float[] s : steam) {
            int a = (int) Math.min(150, s[3] * 8);
            int r = 3 + (int) s[2];
            int x = cx + (int) s[0], y = ty + 4 + (int) s[1];
            g.fill(x - r, y - r, x + r, y + r, a << 24 | 0xD8DCE4);
        }
    }

    @Override
    public void removed() {
        mouseHeld = false;
        super.removed();
    }
}
