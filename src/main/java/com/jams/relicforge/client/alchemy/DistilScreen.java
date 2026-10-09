package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Alembic (rf113): set the flame with the lever (drag it, or W/S); the still drips into the waste jar first.
 * When the drips run clear, swap to the flask (Swap, or Space); when they turn brown, swap again to end the run.
 * Too much flame and the still bumps, spitting cloudy drops into the catch.
 */
public class DistilScreen extends LabScreen {
    private static final int HEADS = 0xFFE4E6EE, TAILS = 0xFF8A5A2A;
    private final DistilGame game;
    private final List<double[]> drips = new ArrayList<>(); // x, y, colour
    private final double[] fill = new double[3];
    private final int[] jarColour = {0xFF808088, 0xFF808088, 0xFF808088};
    private double shownReceiver, lastVolume;
    private boolean dragLever;
    private int dripClock;

    public DistilScreen(LabOpenPacket open) {
        super(open);
        game = new DistilGame(open.volatility(), window, open.seed());
        panelH = 222;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(button(Component.translatable("screen.relicforge.alchemy.swap"), b -> swap(), px + 112, py + 28, 74, 16));
    }

    private void swap() {
        if (finished() || game.done()) return;
        game.swap();
        sound(SoundEvents.GLASS_PLACE, 1.2f, 0.6f);
    }

    // The still has no bowl to circle: the lever is dragged instead.
    @Override
    protected int bowlX() {
        return -1000;
    }

    @Override
    protected int bowlY() {
        return -1000;
    }

    @Override
    protected int bowlR() {
        return 0;
    }

    private int leverX() {
        return px + panelW - 26;
    }

    private int leverTop() {
        return py + 52;
    }

    private int leverBottom() {
        return py + 182;
    }

    private int spoutX() {
        return px + 150;
    }

    private int spoutY() {
        return py + 104;
    }

    private int dripColour() {
        double c = game.cloud();
        int heart = lerpColour(brewColour(), 0xFFFFFFFF, 0.25);
        return lerpColour(heart, game.late() ? TAILS : HEADS, Math.min(1, c * 1.4));
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        double before = game.volume();
        int receiver = game.receiver();
        game.tick();
        double dv = game.volume() - before;
        if (receiver < 3) {
            int colour = game.bumping() ? HEADS : dripColour();
            if (fill[receiver] + dv > 0) jarColour[receiver] = lerpColour(jarColour[receiver], colour, dv / (fill[receiver] + dv));
            fill[receiver] += dv;
        }
        // Drips fall from the spout, as often as the still runs.
        int every = Math.max(2, (int) (16 - game.heat() * 13));
        if (++dripClock >= every && dv > 0) {
            dripClock = 0;
            drips.add(new double[]{spoutX(), spoutY(), game.bumping() && ticks() % 3 == 0 ? HEADS : dripColour()});
            if (drips.size() % 3 == 0) sound(SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 1.4f + (float) game.heat() * 0.3f, 0.25f);
        }
        drips.removeIf(d -> (d[1] += 3.2) > py + 168);
        shownReceiver += (game.receiver() - shownReceiver) * 0.25;
        if (game.bumping() && ticks() % 6 == 0) {
            hit(0.2f);
            sound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.6f, 0.4f);
        }
        if (ticks() % 30 == 0 && game.heat() > 0.2) sound(SoundEvents.FIRE_AMBIENT, 1f, 0.3f);
        lastVolume = game.volume();
        if (game.done()) {
            send(game.score(), 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("alchemy.relicforge.measure.distil"), Math.round(game.score() * 100) + "%"), game.report());
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            swap();
            return true;
        }
        if (key == GLFW.GLFW_KEY_W || key == GLFW.GLFW_KEY_UP) {
            game.flame(game.flame() + 0.1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_S || key == GLFW.GLFW_KEY_DOWN) {
            game.flame(game.flame() - 0.1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (button == 0 && Math.abs(x - leverX()) <= 10 && y >= leverTop() - 6 && y <= leverBottom() + 6) {
            dragLever = true;
            setLever(y);
            return true;
        }
        return super.clicked(x, y, button);
    }

    @Override
    protected boolean dragged(double x, double y, int button, double dx, double dy) {
        if (dragLever) {
            setLever(y);
            return true;
        }
        return super.dragged(x, y, button, dx, dy);
    }

    @Override
    protected boolean released(double x, double y, int button) {
        dragLever = false;
        return super.released(x, y, button);
    }

    @Override
    protected boolean scrolled(double x, double y, double delta) {
        game.flame(game.flame() + delta * 0.05);
        return true;
    }

    private void setLever(double y) {
        if (!finished()) game.flame((leverBottom() - y) / (leverBottom() - leverTop()));
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int bx = px + 56, by = py + 132;
        // Burner and flame.
        g.fill(bx - 16, py + 176, bx + 16, py + 182, 0xFF3A3640);
        g.fill(bx - 4, py + 168, bx + 4, py + 176, 0xFF5A5660);
        double heat = game.heat();
        for (int i = 0; i < 9; i++) {
            double fh = (4 + heat * 16) * (0.6 + 0.4 * Math.sin(ticks() * 0.7 + i * 1.9));
            int x = bx - 8 + i * 2;
            g.fill(x, py + 168 - (int) fh, x + 2, py + 168, lerpColour(0xFFFFD27A, 0xFFE0602A, i % 3 / 2.0));
        }
        // The boiler: a round glass belly, the brew in it falling as the run goes on.
        disc(g, bx, by, 25, 0xFF6A5A4A);
        disc(g, bx, by, 23, 0x60A0C8D8);
        double level = 1 - game.volume();
        int top = by + 22 - (int) (44 * Math.max(0, level));
        for (int y = Math.max(top, by - 22); y <= by + 22; y++) {
            int w = (int) Math.sqrt(Math.max(0, 22 * 22 - (y - by) * (y - by)));
            g.fill(bx - w, y, bx + w + 1, y + 1, brewColour());
        }
        if (heat > 0.3) {
            for (int i = 0; i < (int) (heat * 8); i++) {
                int x = bx - 14 + (int) ((i * 37 + ticks() * 3) % 28);
                int y = by + 18 - (int) ((i * 13 + ticks() * (2 + heat * 3)) % Math.max(4, 36 * level + 2));
                if (y > top) disc(g, x, y, 1.2, 0xC0FFFFFF);
            }
        }
        // Neck, head and the arm down to the spout.
        g.fill(bx - 4, py + 58, bx + 4, by - 22, 0xFF7A6248);
        g.fill(bx - 2, py + 58, bx + 2, by - 22, 0xFFB08A5A);
        disc(g, bx, py + 54, 12, 0xFF7A6248);
        disc(g, bx, py + 54, 10, 0xFFB08A5A);
        if (heat > 0.2) disc(g, bx, py + 54, 6, lerpColour(0x00FFFFFF, 0x90FFFFFF, heat));
        line(g, bx + 10, py + 52, spoutX(), spoutY() - 2, 0xFF7A6248, 5);
        line(g, bx + 10, py + 52, spoutX(), spoutY() - 2, 0xFFB08A5A, 3);
        // Drips.
        for (double[] d : drips) g.fill((int) d[0] - 1, (int) d[1], (int) d[0] + 2, (int) d[1] + 3, (int) (long) d[2]);
        // The three receivers on a sliding rack: waste, the flask, tails.
        g.fill(px + 96, py + 182, px + 206, py + 186, 0xFF5A3A22);
        for (int i = 0; i < 3; i++) {
            int jx = spoutX() + (int) Math.round((i - shownReceiver) * 34);
            if (jx < px + 98 || jx > px + 204) continue;
            boolean flask = i == 1;
            int w = flask ? 11 : 9, h = flask ? 22 : 18, jy = py + 182 - h;
            g.fill(jx - w - 1, jy - 1, jx + w + 1, py + 182, 0xFFA0B0C0);
            g.fill(jx - w, jy, jx + w, py + 182, 0xFF20242C);
            int lvl = (int) Math.min(h - 2, fill[i] * (flask ? 60 : 50));
            if (lvl > 0) g.fill(jx - w, py + 182 - lvl, jx + w, py + 182, jarColour[i]);
            if (flask) g.fill(jx - 4, jy - 6, jx + 4, jy, 0xFFA0B0C0);
            centred(g, Component.translatable("screen.relicforge.alchemy.receiver." + i), jx, py + 188, game.receiver() == i ? 0xFFFFFFFF : MUTED);
        }
        // The flame lever.
        int lx = leverX();
        g.fill(lx - 2, leverTop(), lx + 2, leverBottom(), DEEP);
        int bump = leverBottom() - (int) ((leverBottom() - leverTop()) * DistilGame.BUMP);
        g.fill(lx - 2, leverTop(), lx + 2, bump, 0xFF6A2A2A);
        int ky = leverBottom() - (int) ((leverBottom() - leverTop()) * game.flame());
        g.fill(lx - 7, ky - 3, lx + 7, ky + 3, EMBER);
        g.fill(lx - 6, ky - 2, lx + 6, ky + 2, 0xFFFFD27A);
        centred(g, Component.translatable("screen.relicforge.alchemy.flame"), lx, leverTop() - 12, MUTED);
        // Heat gauge beside the boiler.
        g.fill(px + 14, py + 60, px + 18, py + 160, DEEP);
        int hy = py + 160 - (int) (100 * heat);
        g.fill(px + 14, hy, px + 18, py + 160, heat > DistilGame.BUMP ? BAD : EMBER);
        if (game.bumping()) centred(g, Component.translatable("screen.relicforge.alchemy.bumping"), bx, py + 30, BAD);
        meter(g, px + 10, py + 208, 120, 1 - (double) game.ticks() / DistilGame.LIMIT, MUTED, Component.translatable("screen.relicforge.workshop.time"));
        meter(g, px + 150, py + 208, 96, game.volume(), MUTED, Component.translatable("screen.relicforge.alchemy.run"));
    }
}
