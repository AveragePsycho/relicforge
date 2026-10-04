package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Quench Trough: pick a medium, then plunge the work (click or Space) as it cools past the
 * medium's mark. Hotter than the mark sets it harder but brittle; cooler, softer but sound.
 */
public class QuenchScreen extends WorkshopScreen {
    private QuenchGame game;
    private Medium medium;
    private final List<Button> mediumButtons = new ArrayList<>();

    public QuenchScreen(StageOpenPacket open) {
        super(open);
    }

    @Override
    protected void init() {
        super.init();
        mediumButtons.clear();
        if (game != null) return;
        int i = 0;
        for (String id : open.options()) {
            Medium m = Medium.byId(id);
            Button b = Button.builder(Component.translatable("workshop.relicforge.medium." + id), btn -> start(m))
                    .bounds(px + 14 + i * 80, py + 40, 74, 18)
                    .tooltip(Tooltip.create(Component.translatable("workshop.relicforge.medium." + id + ".desc"))).build();
            mediumButtons.add(addRenderableWidget(b));
            i++;
        }
    }

    private void start(Medium m) {
        medium = m;
        game = new QuenchGame(m, open.heat(), window);
        for (Button b : mediumButtons) removeWidget(b);
        mediumButtons.clear();
        sound(SoundEvents.BUCKET_FILL, 1f, 0.6f);
    }

    private void quench() {
        if (game == null || finished() || game.done()) return;
        game.quench();
        conclude();
    }

    private void conclude() {
        sound(SoundEvents.LAVA_EXTINGUISH, 1f, 1f);
        sound(SoundEvents.GENERIC_SPLASH, 1.2f, 0.6f);
        hit(0.6f);
        send(false, game.score(), game.temperature(), "", List.of(), List.of(), medium.ordinal(),
                Component.translatable("screen.relicforge.workshop.quenched", Math.round(game.hardness() * 100) + "%",
                        Math.round(game.brittleness() * 100) + "%"));
    }

    @Override
    protected void tickGame() {
        if (game == null || finished()) return;
        game.advance(1);
        if (game.done()) conclude();
        else if (ticks() % 8 == 0) sound(SoundEvents.FIRE_AMBIENT, 1.6f, 0.2f);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && game != null) {
            quench();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && game != null) {
            quench();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (game == null) {
            g.drawString(font, Component.translatable("screen.relicforge.workshop.medium"), px + 14, py + 26, TEXT, false);
            return;
        }
        // The cooling bar: hot on the left, the medium's mark, cold on the right.
        int bx = px + 20, by = py + 70, bw = panelW - 40, bh = 16;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, 0xFF3A3150);
        for (int i = 0; i < bw; i++) {
            double t = 1 - i / (double) bw;
            g.fill(bx + i, by, bx + i + 1, by + bh, lerpColour(0xFF3A1A10, 0xFFFFF2C0, t));
        }
        int ideal = bx + (int) ((1 - medium.ideal) * bw);
        int half = (int) (game.window * bw);
        g.fill(ideal - half, by - 4, ideal + half, by, 0xFF6BE08A);
        g.fill(ideal, by - 6, ideal + 1, by + bh + 2, 0xFFFFFFFF);
        int now = bx + (int) ((1 - game.temperature()) * bw);
        g.fill(now - 1, by - 8, now + 2, by + bh + 8, 0xFF5FD4E0);
        g.drawString(font, Component.translatable("screen.relicforge.workshop.harder"), bx, by + bh + 6, BAD, false);
        Component softer = Component.translatable("screen.relicforge.workshop.softer");
        g.drawString(font, softer, bx + bw - font.width(softer), by + bh + 6, 0xFF6FA8E0, false);

        // The trough, with the work hovering over it.
        int tx = px + panelW / 2 - 50, ty = py + 120;
        g.fill(tx, ty, tx + 100, ty + 34, 0xFF6B4A2B);
        g.fill(tx + 4, ty + 4, tx + 96, ty + 30, medium == Medium.OIL ? 0xFF3A3018 : medium == Medium.ESSENCE ? 0xFF6A3AA0 : 0xFF2A5AA0);
        g.fill(tx + 30, ty - 14, tx + 70, ty - 4, lerpColour(0xFFA82810, 0xFFFFF4C8, game.temperature()));
        g.drawString(font, Component.translatable("workshop.relicforge.medium." + medium.id()), px + 14, py + 26, TEXT, false);
        g.drawString(font, Component.translatable("screen.relicforge.workshop.preview", Math.round(QuenchGame.hardness(medium, game.temperature()) * 100) + "%",
                Math.round(QuenchGame.brittleness(medium, game.temperature()) * 100) + "%"), px + 14, py + 40, MUTED, false);
    }
}
