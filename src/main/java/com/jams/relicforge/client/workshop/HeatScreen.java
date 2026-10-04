package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The Bellows Furnace: pump (click the bellows, or Space) to hold the needle in the glowing band.
 * The band wanders up and down the gauge; follow it. The gauge runs to 1.2; past the red line the
 * work starts to melt, and the meltdown meter fills.
 */
public class HeatScreen extends WorkshopScreen {
    private static final double TOP = 1.2;
    private final HeatGame game;
    private int pumpAnim, lastFx = -10;

    public HeatScreen(StageOpenPacket open) {
        super(open);
        game = new HeatGame(open.volatility(), window, open.seed());
    }

    private void pump() {
        if (finished() || game.done()) return;
        game.pump();
        pumpAnim = 6;
        sound(SoundEvents.FIRECHARGE_USE, 1.5f + (float) Math.random() * 0.2f, 0.15f);
        if (ticks() - lastFx >= 3) {
            fx(ForgeFxPacket.Kind.PUMP);
            lastFx = ticks();
        }
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        game.tick();
        if (pumpAnim > 0) pumpAnim--;
        if (game.meltdown() > 0.3 && ticks() % 10 == 0) {
            fx(ForgeFxPacket.Kind.OVERHEAT);
            hit(0.3f);
            sound(SoundEvents.LAVA_POP, 0.8f, 0.6f);
        }
        if (game.inBand() && ticks() % 20 == 0) sound(SoundEvents.FIRE_AMBIENT, 1.2f, 0.4f);
        if (game.done()) {
            Component text = game.disaster() ? Component.translatable("screen.relicforge.workshop.meltdown")
                    : Component.translatable("screen.relicforge.workshop.result", Component.translatable("workshop.relicforge.measure.heat"),
                    Math.round(game.purity() * 100) + "%");
            if (game.disaster()) hit(1.0f);
            send(game.disaster(), game.purity(), 0, "", List.of(), List.of(), 0, text);
        }
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if (button == 0) {
            pump();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            pump();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // The gauge: a tall column, cold at the bottom.
        int gx = px + 30, gy = py + 26, gw = 22, gh = 130;
        g.fill(gx - 2, gy - 2, gx + gw + 2, gy + gh + 2, 0xFF3A3150);
        for (int i = 0; i < gh; i++) {
            double t = (gh - i) / (double) gh * TOP;
            g.fill(gx, gy + i, gx + gw, gy + i + 1, lerpColour(0x1A1420, 0x3A1A10, t));
        }
        int bandTop = gy + (int) ((1 - game.high() / TOP) * gh), bandBottom = gy + (int) ((1 - game.low() / TOP) * gh);
        g.fill(gx, bandTop, gx + gw, bandBottom, game.inBand() ? 0xC0F2C14E : 0x80B07A2E);
        int melt = gy + (int) ((1 - HeatGame.MELT / TOP) * gh);
        g.fill(gx - 4, melt, gx + gw + 4, melt + 1, BAD);
        double temp = Math.min(TOP, game.temperature());
        int fillTop = gy + (int) ((1 - temp / TOP) * gh);
        g.fill(gx + 7, fillTop, gx + gw - 7, gy + gh, lerpColour(0xFF8A2010, 0xFFFFF2C0, temp / TOP));
        g.fill(gx - 6, fillTop - 1, gx + gw + 6, fillTop + 1, 0xFFFFFFFF);

        // The bellows: squashes on each pump.
        int bx = px + 90, by = py + 60, squash = pumpAnim * 3;
        int top = by + squash, bottom = by + 60;
        g.fill(bx, top, bx + 70, top + 6, 0xFF6B4A2B);
        g.fill(bx + 4, top + 6, bx + 66, bottom - 6, 0xFF7A2E22);
        for (int y = top + 10; y < bottom - 8; y += 6) g.fill(bx + 4, y, bx + 66, y + 1, 0xFF4E1C16);
        g.fill(bx, bottom - 6, bx + 70, bottom, 0xFF6B4A2B);
        g.fill(bx + 70, bottom - 12, bx + 100, bottom - 8, 0xFF8C8C8C);
        g.fill(bx + 30, top - 16, bx + 36, top, 0xFF5A3A22);
        // Flames from the nozzle, taller when hot.
        int flames = (int) (game.temperature() * 18);
        for (int i = 0; i < flames; i++) {
            int fx = bx + 102 + (int) (Math.random() * 14), fy = bottom - 10 - (int) (Math.random() * (6 + game.temperature() * 30));
            g.fill(fx, fy, fx + 2, fy + 2, Math.random() < 0.5 ? EMBER : 0xFFFFE08A);
        }

        meter(g, px + 90, py + 146, 150, game.purity(), GOOD, Component.translatable("screen.relicforge.workshop.purity",
                Math.round(game.purity() * 100) + "%"));
        meter(g, px + 90, py + 170, 150, game.progress(), MUTED, Component.translatable("screen.relicforge.workshop.time"));
        if (game.meltdown() > 0) {
            meter(g, px + 90, py + 36, 150, game.meltdown(), BAD, Component.translatable("screen.relicforge.workshop.melting"));
        }
    }
}
