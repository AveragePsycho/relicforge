package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.WireGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Instrument family. Forging rework step 4: the Wire Bench ({@link WireGame}). The draw plate stands on the left, the drum on the right, the
 * wire taut between them. Hold the mouse (or Space) to turn the crank: the wire groans as the tension climbs and runs
 * once it bites; ease off before it snaps. The wire darkens just before a flaw catches it. From level 3, press E to put
 * the hardened wire through the annealing furnace.
 */
public class WireScreen extends WorkshopScreen {
    private final WireGame game;
    private final int metal;
    private final com.jams.relicforge.core.workshop.view.WireView view = new com.jams.relicforge.core.workshop.view.WireView(open.seed());
    private int lastDie, lastSnaps;
    private boolean anneal;
    /** rf799: the crank is turned by hand: hold the mouse and circle it round the drum. How fast it goes round (smoothed
     * over a few ticks) is how hard the wire is pulled. Space still gives a plain steady turn. */
    private double mouseX, mouseY, lastAngle = Double.NaN, turning, crankAngle;
    /** A full-force turn is this many radians a tick (about a turn and a quarter a second). */
    private static final double FULL_TURN = 0.4;

    public WireScreen(StageOpenPacket open) {
        super(open);
        int level = 1;
        try {
            level = Integer.parseInt(open.options().get(1));
        } catch (RuntimeException ignored) {
        }
        String m = open.options().size() > 2 ? open.options().get(2) : "";
        metal = switch (m) {
            case "gold" -> ForgeKit.Workshop.WIRE_GOLD;
            case "iron" -> ForgeKit.Workshop.WIRE_IRON;
            case "lattice" -> ForgeKit.Workshop.WIRE_LATTICE;
            default -> ForgeKit.Workshop.WIRE_COPPER;
        };
        game = new WireGame(open.seed(), level, window, WireGame.Drawbench.of(open.rigOf(), level));
        panelH = 200;
    }

    /** The ingot was taken when the bench opened: nothing has to stay in hand. */
    @Override
    protected boolean holding(net.minecraft.world.item.ItemStack inHand) {
        return true;
    }

    @Override
    protected boolean cinderWouldSave() {
        return false;
    }

    @Override
    protected Component hint() {
        return Component.translatable(game.bench.furnace() ? "screen.relicforge.workshop.hint.wire.anneal" : "screen.relicforge.workshop.hint.wire");
    }

    private boolean down(int key) {
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key);
    }

    @Override
    protected void tickGame() {
        if (finished() || game.done()) return;
        boolean grab = GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        int force = 0;
        if (grab) {
            double[] hub = view.hub(scene());
            double dx = mouseX - hub[0], dy = mouseY - hub[1];
            double step = 0;
            if (dx * dx + dy * dy >= 36) {
                // Only a hand out on the handle turns it: at the hub there's no telling which way it's going.
                double a = Math.atan2(dy, dx);
                if (!Double.isNaN(lastAngle)) {
                    step = a - lastAngle;
                    while (step > Math.PI) step -= 2 * Math.PI;
                    while (step < -Math.PI) step += 2 * Math.PI;
                }
                lastAngle = a;
                crankAngle = a;
            }
            // Either way round winds it, but it has to keep going round: waggling it back and forth comes to nothing.
            turning += (step - turning) * 0.45;
            force = (int) Math.round(Math.min(1, Math.abs(turning) / FULL_TURN) * WireGame.FORCE_STEPS);
            view.crank(crankAngle);
            if (force > 0 && ticks() % 4 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("treadle"), 0.8f + (float) Math.min(1, Math.abs(turning) / FULL_TURN) * 0.6f, 0.12f);
        } else {
            lastAngle = Double.NaN;
            turning = 0;
            view.crank(Double.NaN);
            if (down(GLFW.GLFW_KEY_SPACE)) force = WireGame.STEADY;
        }
        boolean pull = force > 0;
        double before = game.drawn();
        game.tick(force, anneal);
        anneal = false;
        if (pull && ticks() % 10 == 0) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.DRAW); // plan 01 phase B: the ratchet clicks round for onlookers
        view.tick(game, pull, scene());
        if (pull && game.tension() > 0.75 && ticks() % 3 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("wire"), 0.6f + (float) game.tension() * 0.3f, 0.35f);
        else if (game.drawn() > before && ticks() % 5 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("wire"), 1.4f, 0.12f);
        if (game.snaps() > lastSnaps) {
            sound(com.jams.relicforge.registry.ModSounds.forge("shatter"), 0.8f, 0.8f);
            hit(0.4f);
        }
        if (game.die() > lastDie) sound(com.jams.relicforge.registry.ModSounds.forge("die"), 1.8f, 0.2f);
        if (game.annealing() && ticks() % 6 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("fire"), 1.2f, 0.4f);
        lastSnaps = game.snaps();
        lastDie = game.die();
        if (game.done()) finish();
    }

    private void finish() {
        if (finished()) return;
        send(false, game.score(), 0, open.options().size() > 3 ? open.options().get(3) : "", List.of(), List.of(), 0, List.of(), game.encode(), Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("workshop.relicforge.measure.draw"), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_E && game.bench.furnace()) {
            anneal = true;
            return true;
        }
        if (key == GLFW.GLFW_KEY_SPACE) return true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mx, int my, float partialTick) {
        mouseX = mx;
        mouseY = my;
        view.draw(canvas(g, mx, my), scene(), game, metal, partialTick, ticks() + partialTick);
    }
}
