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
    private double drum;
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
        if (game.drawn() > before) drum += (game.drawn() - before) * 40;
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
        int left = px + 30, right = px + panelW - 50, wy = py + 84;
        // The draw plate: one hole a die, the live one lit.
        g.fill(left - 14, wy - 40, left, wy + 40, 0xFF5A5E66);
        for (int d = 0; d < game.dies; d++) {
            int hy = wy - 30 + d * (60 / Math.max(1, game.dies - 1));
            int r = Math.max(1, 4 - d * 3 / Math.max(1, game.dies));
            int c = d < game.die() ? 0xFF2A2C30 : d == game.die() ? metal : 0xFF3A3C42;
            g.fill(left - 7 - r, hy - r, left - 7 + r, hy + r, c);
        }
        // The wire: taut, glowing with heat while annealing, darkening ahead of a flaw, thinner past each die.
        int thick = Math.max(1, 3 - game.die() * 2 / Math.max(1, game.dies));
        int wire = game.annealing() ? 0xFFFF7A2A : lerpColour(metal, 0xFF1E1A18, game.flawNear() * 0.7);
        if (game.tension() > 0.85) wire = lerpColour(wire, 0xFFFFFFFF, Math.min(1, (game.tension() - 0.85) * 5));
        int sag = (int) Math.round((1 - Math.min(1, game.tension())) * 10);
        line(g, left, wy, (left + right) / 2.0, wy + sag, wire, thick);
        line(g, (left + right) / 2.0, wy + sag, right - 18, wy, wire, thick);
        // The drum and its crank, turning as the wire comes on.
        int dx = right, dr = 18;
        for (int r = dr; r > 4; r -= 2) ring(g, dx, wy, r, r > dr - 3 ? 0xFF6A4A2C : lerpColour(metal, 0xFF3A2A1A, 0.3), 2);
        double a = drum;
        line(g, dx, wy, dx + Math.cos(a) * (dr + 8), wy + Math.sin(a) * (dr + 8), 0xFFB8BCC4, 2);
        // Tension: the groan you hear, drawn as a gauge with its sweet band.
        int gx = px + 20, gy = py + 150, gw = panelW - 40;
        g.fill(gx, gy, gx + gw, gy + 8, TRACK);
        g.fill(gx + (int) (gw * WireGame.SWEET_LO), gy, gx + (int) (gw * WireGame.SWEET_HI), gy + 8, 0x5066E08A);
        g.fill(gx + (int) (gw * WireGame.BITE) - 1, gy - 2, gx + (int) (gw * WireGame.BITE), gy + 10, MUTED);
        int t = gx + (int) (gw * Math.min(1, game.tension()));
        g.fill(t - 1, gy - 3, t + 2, gy + 11, game.tension() > WireGame.SWEET_HI ? BAD : GOOD);
        meter(g, px + 20, py + 26, 100, game.progress(), EMBER, Component.translatable("screen.relicforge.wire.drawn"));
        meter(g, px + 140, py + 26, 100, 1 - game.ticks() / (double) WireGame.MAX_TICKS, MUTED, Component.translatable("screen.relicforge.grind.time"));
        meter(g, px + 20, py + 176, 100, game.score(), GOOD, Component.translatable("screen.relicforge.wire.quality", Math.round(game.score() * 100) + "%"));
    }
}
