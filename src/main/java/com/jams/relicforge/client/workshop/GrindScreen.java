package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.GrindGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Random;

/**
 * rf750 step 2 (forging rework): the Grindstone Mill ({@link GrindGame}). The edge lies along the bottom of the panel,
 * the wheel above it. Hold the mouse to press the blade to the wheel where the cursor is; the scroll wheel (or W/S) tilts
 * the blade. Turn the crank by tapping A and D in turn; from level 2 hold Space to pedal the treadle; from level 4 the
 * wheel runs by itself. The sparks tell the angle: a bright fan when it bites, a few dull ones when it's too flat, a
 * scrape and no fan when it's too steep. Steel held too long in one place goes straw, then blue.
 */
public class GrindScreen extends WorkshopScreen {
    private final GrindGame game;
    private int angle = GrindGame.ANGLE_STEPS / 2, crank, lastCrankKey = -1;
    private double mouseX;
    private double wheel, lastBlue;
    private boolean pressing;
    private final Random sparks = new Random();
    private Button done;
    private GrindGame.Grit grit = GrindGame.Grit.MEDIUM;

    public GrindScreen(StageOpenPacket open) {
        super(open);
        List<String> o = open.options();
        int level = 1;
        try {
            level = Integer.parseInt(o.get(2));
        } catch (RuntimeException ignored) {
        }
        // Expandable stations: the mill as built (a station still on its level reads as before).
        game = new GrindGame(open.seed(), GrindGame.Mill.of(open.rigOf(), level), window);
        panelH = 210;
    }

    @Override
    protected void init() {
        super.init();
        done = addRenderableWidget(button(Component.translatable("screen.relicforge.grind.done"), b -> finish(), px + panelW - 74, py + panelH - 22, 64, 14));
    }

    @Override
    protected Component hint() {
        net.minecraft.network.chat.MutableComponent h = Component.translatable("screen.relicforge.workshop.hint.grind"
                + (game.mill.powered() ? ".powered" : game.mill.treadle() ? ".treadle" : "")).copy();
        if (game.mill.grits() > 0) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.grind.grits"));
        return h;
    }

    private int ex() {
        return px + 20;
    }

    private int ew() {
        return panelW - 40;
    }

    private int ey() {
        return py + 150;
    }

    private int x() {
        return Mth.clamp((int) Math.floor((mouseX - ex()) / (ew() / (double) GrindGame.X_STEPS)), 0, GrindGame.X_STEPS - 1);
    }

    private boolean down(int key) {
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key);
    }

    @Override
    protected void tickGame() {
        if (finished() || game.done()) return;
        pressing = GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean treadle = down(GLFW.GLFW_KEY_SPACE);
        game.tick(new GrindGame.Input(crank, treadle, pressing, x(), angle, grit));
        crank = 0;
        wheel += game.speed() * 0.6;
        if (pressing && game.speed() > 0.05) {
            double q = bite();
            if (q > 0.5) sound(SoundEvents.GRINDSTONE_USE, 1.2f + (float) game.speed() * 0.3f, 0.25f);
            else if (q < 0) sound(SoundEvents.ARMOR_EQUIP_CHAIN, 0.6f, 0.4f);
            else if (ticks() % 3 == 0) sound(SoundEvents.GRINDSTONE_USE, 0.8f, 0.15f);
        }
        if (game.blue() > lastBlue) {
            // Steel just went blue: a hiss and a jolt.
            sound(SoundEvents.FIRE_EXTINGUISH, 1.6f, 0.4f);
            hit(0.3f);
        }
        lastBlue = game.blue();
        if (game.done()) finish();
    }

    /** How the blade bites at this angle: 1 true, 0.3 too flat, -0.6 too steep (the game's own rule). */
    private double bite() {
        double off = angle / (double) (GrindGame.ANGLE_STEPS - 1) - game.bevel, tol = 0.1 * game.window;
        return Math.abs(off) <= tol ? 1 : off < 0 ? 0.3 : -0.6;
    }

    private void finish() {
        if (finished()) return;
        send(false, game.score(), 0, "", List.of(), List.of(), 0, List.of(), game.encode(), Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("workshop.relicforge.measure.finish"), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected boolean scrolled(double x, double y, double delta) {
        angle = Mth.clamp(angle + (delta > 0 ? 1 : -1), 0, GrindGame.ANGLE_STEPS - 1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_D) {
            // The crank turns on alternate strokes; the same key twice does nothing.
            if (key != lastCrankKey && !game.mill.powered()) {
                crank = Math.min(15, crank + 6);
                sound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.6f + (float) game.speed() * 0.4f, 0.15f);
            }
            lastCrankKey = key;
            return true;
        }
        if (key == GLFW.GLFW_KEY_W || key == GLFW.GLFW_KEY_UP) {
            angle = Math.min(GrindGame.ANGLE_STEPS - 1, angle + 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_S || key == GLFW.GLFW_KEY_DOWN) {
            angle = Math.max(0, angle - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_SPACE) return true;
        if (key == GLFW.GLFW_KEY_TAB && game.mill.grits() > 0) {
            // The next wheel on the axle: the mill's own, then coarse, then fine.
            GrindGame.Grit[] order = {GrindGame.Grit.MEDIUM, GrindGame.Grit.COARSE, GrindGame.Grit.FINE};
            int at = java.util.Arrays.asList(order).indexOf(grit);
            for (int i = 1; i <= order.length; i++) {
                GrindGame.Grit gr = order[(at + i) % order.length];
                if (game.mill.has(gr)) {
                    grit = gr;
                    break;
                }
            }
            sound(SoundEvents.GRINDSTONE_USE, 0.7f, 0.3f);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mx, int my, float partialTick) {
        if (!finished()) mouseX = mx;
        if (done != null) done.visible = !finished();
        int ex = ex(), ew = ew(), ey = ey();
        double sw = ew / (double) GrindGame.SEGMENTS;
        // The wheel: a stone disc turning over the contact point, its spokes showing its speed.
        int wx = ex + (int) Math.round((x() + 0.5) * ew / (double) GrindGame.X_STEPS), wy = py + 82, wr = 42;
        g.fill(px + 12, wy - 2, px + panelW - 12, wy + 2, 0xFF4A3A28);
        // The wheel in use: coarse is darker and pitted, fine pale and smooth.
        int face = grit == GrindGame.Grit.COARSE ? 0xFF6A645A : grit == GrindGame.Grit.FINE ? 0xFFB4B0A6 : 0xFF8C887E;
        for (int r = wr; r > 0; r -= 2) ring(g, wx, wy, r, r > wr - 4 ? 0xFF6E6A62 : (grit == GrindGame.Grit.COARSE && r % 6 == 0 ? 0xFF4E4A42 : face), 2);
        double turn = wheel + game.speed() * 0.6 * partialTick;
        for (int k = 0; k < 6; k++) {
            double a = turn + k * Math.PI / 3;
            line(g, wx, wy, wx + Math.cos(a) * (wr - 4), wy + Math.sin(a) * (wr - 4), 0xFF5A564E, 1);
        }
        g.fill(wx - 3, wy - 3, wx + 3, wy + 3, 0xFF3A3530);
        // The edge: each segment brighter the keener, straw then blue with heat.
        for (int i = 0; i < GrindGame.SEGMENTS; i++) {
            int x0 = ex + (int) Math.round(i * sw), x1 = ex + (int) Math.round((i + 1) * sw);
            int steel = lerpColour(0xFF3C3E44, 0xFFF2F4F8, game.keen(i));
            if (game.blued(i)) steel = lerpColour(steel, 0xFF3A5EC8, 0.7);
            else if (game.heat(i) > 0.4) steel = lerpColour(steel, 0xFFE0C068, Math.min(1, (game.heat(i) - 0.4) / 0.6));
            g.fill(x0, ey, x1, ey + 14, steel);
            g.fill(x0, ey + 14, x1, ey + 22, 0xFF55575E);
        }
        g.fill(ex, ey - 1, ex + ew, ey, 0x60FFFFFF);
        // The blade's tilt, beside the edge.
        int ax = px + panelW - 26, ay = ey + 6;
        double tilt = (angle / (double) (GrindGame.ANGLE_STEPS - 1)) * Math.PI / 2.2;
        line(g, ax, ay, ax - Math.cos(tilt) * 14, ay - Math.sin(tilt) * 14, 0xFFE8E8F0, 2);
        line(g, ax - 16, ay, ax + 2, ay, MUTED, 1);
        // Sparks off the contact point, by how the blade bites.
        if (pressing && !finished() && game.speed() > 0.05) {
            double q = bite();
            int n = q > 0.5 ? 10 + (int) (game.speed() * 10) : q > 0 ? 3 : 0;
            int cy = wy + wr;
            for (int k = 0; k < n; k++) {
                double a = Math.PI * (0.05 + 0.4 * sparks.nextDouble()), len = 6 + sparks.nextDouble() * (q > 0.5 ? 26 : 8);
                int c = q > 0.5 ? 0xFFFFE08A : 0xFFB07A40;
                line(g, wx + 2, cy, wx + 2 + Math.cos(a) * len, cy + Math.sin(a) * len * 0.5, c, 1);
            }
        }
        // Speed, time and the edge so far.
        meter(g, px + 20, py + 26, 100, Math.min(1, game.speed()), EMBER, Component.translatable("screen.relicforge.grind.speed"));
        meter(g, px + 140, py + 26, 100, 1 - game.ticks() / (double) GrindGame.MAX_TICKS, MUTED, Component.translatable("screen.relicforge.grind.time"));
        meter(g, px + 20, py + 186, 100, game.score(), GOOD, Component.translatable("screen.relicforge.grind.edge", Math.round(game.score() * 100) + "%"));
    }
}
