package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.WireGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Forging rework step 4: the Wire Bench ({@link WireGame}). The draw plate stands on the left, the drum on the right, the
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

    public WireScreen(StageOpenPacket open) {
        super(open);
        int level = 1;
        try {
            level = Integer.parseInt(open.options().get(1));
        } catch (RuntimeException ignored) {
        }
        String m = open.options().size() > 2 ? open.options().get(2) : "";
        metal = switch (m) {
            case "gold" -> 0xFFF2C94A;
            case "iron" -> 0xFFC8CCD2;
            case "lattice" -> 0xFF9FE6F0;
            default -> 0xFFD9824A;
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
        boolean pull = GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS
                || down(GLFW.GLFW_KEY_SPACE);
        double before = game.drawn();
        game.tick(pull, anneal);
        anneal = false;
        view.tick(game, pull, scene());
        if (pull && game.tension() > 0.75 && ticks() % 3 == 0) sound(SoundEvents.CHAIN_STEP, 0.6f + (float) game.tension() * 0.3f, 0.35f);
        else if (game.drawn() > before && ticks() % 5 == 0) sound(SoundEvents.CHAIN_HIT, 1.4f, 0.12f);
        if (game.snaps() > lastSnaps) {
            sound(SoundEvents.ITEM_BREAK, 0.8f, 0.8f);
            hit(0.4f);
        }
        if (game.die() > lastDie) sound(SoundEvents.ANVIL_LAND, 1.8f, 0.2f);
        if (game.annealing() && ticks() % 6 == 0) sound(SoundEvents.FIRE_AMBIENT, 1.2f, 0.4f);
        lastSnaps = game.snaps();
        lastDie = game.die();
        if (game.done()) finish();
    }

    private void finish() {
        if (finished()) return;
        send(false, game.score(), 0, "", List.of(), List.of(), 0, List.of(), game.encode(), Component.translatable("screen.relicforge.workshop.result",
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
        view.draw(canvas(g, mx, my), scene(), game, metal, partialTick, ticks() + partialTick);
    }
}
