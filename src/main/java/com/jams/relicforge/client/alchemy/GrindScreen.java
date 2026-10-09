package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * The Mortar (rf113): circle the pestle in the bowl (hold the mouse and circle, or hold A/D) and watch the dial;
 * tip the reagent out (Tip, or Space) with the needle in the green band. Wild circles scatter powder over the rim;
 * past the band the powder scorches.
 */
public class GrindScreen extends LabScreen {
    private final GrindGame game;
    private int lastIndex;
    private double autoAngle, shown;
    private boolean warned;

    public GrindScreen(LabOpenPacket open) {
        super(open);
        game = new GrindGame(open.values(), window);
        panelH = 214;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(button(Component.translatable("screen.relicforge.alchemy.tip"), b -> tipOut(), px + 150, py + 156, 96, 16));
    }

    private void tipOut() {
        if (finished() || game.done()) return;
        game.tip();
    }

    @Override
    protected int bowlX() {
        return px + 72;
    }

    @Override
    protected int bowlY() {
        return py + 110;
    }

    @Override
    protected int bowlR() {
        return 48;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        double speed = circling();
        autoAngle += speed;
        game.grind(speed);
        game.tick();
        if (speed > 0.05 && ticks() % 6 == 0) sound(SoundEvents.GRINDSTONE_USE, 1.4f + (float) game.fineness() * 0.4f, 0.12f);
        if (speed > GrindGame.WILD && ticks() % 4 == 0) sound(SoundEvents.SAND_BREAK, 1.3f, 0.3f);
        boolean over = !game.done() && game.fineness() > game.target(game.index()) + game.half;
        if (over && !warned) {
            sound(SoundEvents.LAVA_POP, 1.2f, 0.4f);
            warned = true;
        }
        if (game.index() != lastIndex) {
            boolean scorch = game.scorched() && game.scoreOf(lastIndex) < 0.4;
            if (scorch) hit(0.5f);
            sound(scorch ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.SAND_PLACE, scorch ? 1.2f : 0.9f, 0.6f);
            lastIndex = game.index();
            warned = false;
            shown = 0;
        }
        if (game.done()) {
            sound(SoundEvents.BREWING_STAND_BREW, 1.2f, 0.6f);
            send(game.score(), game.scorched() ? 1 : 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("alchemy.relicforge.measure.grind"), Math.round(game.score() * 100) + "%"), game.report());
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            tipOut();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int cx = bowlX(), cy = bowlY(), r = bowlR();
        double f = game.done() ? 1 : game.fineness();
        shown += (f - shown) * 0.3;
        // The bowl: a stone rim, the hollow, the powder in it.
        disc(g, cx, cy + 3, r + 5, 0xFF2A2630);
        disc(g, cx, cy, r + 4, 0xFF8C8A90);
        disc(g, cx, cy, r, 0xFF4A4650);
        disc(g, cx, cy + 2, r - 6, 0xFF3A3640);
        int coarse = 0xFF8A6A44, fine = 0xFFE8DCC4;
        int powder = lerpColour(coarse, fine, shown);
        int dots = 70 + (int) (shown * 180);
        for (int i = 0; i < dots; i++) {
            long h = (i * 0x9E3779B97F4A7C15L) ^ (game.index() * 0xBF58476D1CE4E5B9L);
            double a = ((h >>> 11) & 0xFFFF) / 65536.0 * Math.PI * 2;
            double d = Math.sqrt(((h >>> 29) & 0xFFFF) / 65536.0) * (r - 12) * (0.6 + 0.4 * shown);
            int x = cx + (int) (Math.cos(a) * d), y = cy + 6 + (int) (Math.sin(a) * d * 0.55);
            int sz = shown > 0.6 ? 1 : shown > 0.3 ? 2 : 3;
            g.fill(x, y, x + sz, y + sz, (i & 3) == 0 ? lerpColour(powder, 0xFF000000, 0.25) : powder);
        }
        // Scattered powder over the rim.
        int lost = (int) (game.scatter() * 200);
        for (int i = 0; i < lost; i++) {
            long h = i * 0xD1B54A32D192ED03L;
            double a = ((h >>> 13) & 0xFFFF) / 65536.0 * Math.PI * 2;
            double d = r + 6 + ((h >>> 33) & 0xFF) / 255.0 * 18;
            g.fill(cx + (int) (Math.cos(a) * d), cy + (int) (Math.sin(a) * d * 0.7), cx + (int) (Math.cos(a) * d) + 1,
                    cy + (int) (Math.sin(a) * d * 0.7) + 1, powder);
        }
        // The pestle: a wooden haft from beyond the rim to a stone head.
        double[] head = toolAt(partialTick, autoAngle);
        double hx = cx + 40, hy = py + 24;
        line(g, hx, hy, head[0], head[1] - 4, 0xFF5A3A22, 5);
        line(g, hx, hy, head[0], head[1] - 4, 0xFF8A5A32, 3);
        disc(g, (int) head[0], (int) head[1], 7, 0xFF6E6A72);
        disc(g, (int) head[0] - 1, (int) head[1] - 1, 5, 0xFFA8A4AC);

        // The dial: coarse on the left, fine on the right; the band in green, the scorch zone in red.
        int dx = px + 196, dy = py + 76;
        double dr = 42;
        if (!game.done()) {
            double c = game.target(game.index()), lo = c - game.half, hi = c + game.half, sc = hi + GrindGame.SCORCH;
            for (int i = 0; i <= 120; i++) {
                double v = i / 120.0;
                double a = Math.PI + v * Math.PI;
                int colour = v >= lo && v <= hi ? GOOD : v > sc ? BAD : v > hi ? WARN : 0xFF3A3150;
                for (int k = 0; k < 6; k++) {
                    double rr = dr - k;
                    g.fill(dx + (int) (Math.cos(a) * rr), dy + (int) (Math.sin(a) * rr), dx + (int) (Math.cos(a) * rr) + 1,
                            dy + (int) (Math.sin(a) * rr) + 1, colour);
                }
            }
            double na = Math.PI + Math.min(1, shown) * Math.PI;
            line(g, dx, dy, dx + Math.cos(na) * (dr - 2), dy + Math.sin(na) * (dr - 2), 0xFFFFFFFF, 2);
            disc(g, dx, dy, 3, EMBER);
            centred(g, Component.translatable("screen.relicforge.alchemy.fineness"), dx, dy + 6, MUTED);
        }
        reagentList(g, px + 146, py + 98, panelW - 152, game.index(), game::scoreOf, 5);
        meter(g, px + 10, py + 196, 120, (double) game.left() / GrindGame.PER_REAGENT, MUTED, Component.translatable("screen.relicforge.workshop.time"));
        meter(g, px + 150, py + 196, 96, 1 - Math.min(0.5, game.scatter()) * 2, game.scatter() > 0.1 ? WARN : GOOD,
                Component.translatable("screen.relicforge.alchemy.yield"));
    }
}
