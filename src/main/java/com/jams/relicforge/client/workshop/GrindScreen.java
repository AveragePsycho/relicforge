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
 * Instrument family. rf750 step 2 (forging rework): the Grindstone Mill ({@link GrindGame}). The edge lies along the bottom of the panel,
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
    /** Minigame visual pass: the wheel in its frame and the blade sliding under it, drawn in core. */
    private final com.jams.relicforge.core.workshop.view.GrindView view = new com.jams.relicforge.core.workshop.view.GrindView(open.seed());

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
        return scene()[0] + 10;
    }

    private int ew() {
        return scene()[2] - 20;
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
        // Plan 01 (living blocks): while the wheel turns, the mill in the world turns too, for everyone near it.
        if (game.speed() > 0.05 && ticks() % 10 == 0) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.GRIND);
        // Plan 01 phase B: the Treadle beside the mill rocks while the smith pedals.
        if (treadle && ticks() % 10 == 5) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.TREAD);
        view.tick(game, x(), angle, pressing, bite(), scene());
        if (pressing && game.speed() > 0.05) {
            double q = bite();
            if (q > 0.5) sound(com.jams.relicforge.registry.ModSounds.forge("grind"), 1.2f + (float) game.speed() * 0.3f, 0.25f);
            else if (q < 0) sound(SoundEvents.ARMOR_EQUIP_CHAIN, 0.6f, 0.4f);
            else if (ticks() % 3 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("grind"), 0.8f, 0.15f);
        }
        if (game.blue() > lastBlue) {
            // Steel just went blue: a hiss and a jolt.
            sound(com.jams.relicforge.registry.ModSounds.forge("hiss"), 1.6f, 0.4f);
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
                sound(com.jams.relicforge.registry.ModSounds.forge("treadle"), 0.6f + (float) game.speed() * 0.4f, 0.15f);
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
            sound(com.jams.relicforge.registry.ModSounds.forge("grind"), 0.7f, 0.3f);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mx, int my, float partialTick) {
        if (!finished()) mouseX = mx;
        if (done != null) done.visible = !finished();
        view.draw(canvas(g, mx, my), scene(), game, grit, partialTick, ticks() + partialTick);
    }
}
