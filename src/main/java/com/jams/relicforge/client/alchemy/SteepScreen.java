package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.alchemy.SteepGame;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * The Crucible (rf113): the brew swirls round the colour wheel; drop the next reagent in (Drop, or Space) as the
 * pointer passes its bloom. Stir (circle the mouse in the pot, or hold A/D) to keep the foam down, or the pot boils
 * over.
 */
public class SteepScreen extends LabScreen {
    private final SteepGame game;
    private double swirl;
    private int ripple = -1, lastBoil;
    private float rippleColour;

    public SteepScreen(LabOpenPacket open) {
        super(open);
        game = new SteepGame(open.values(), open.volatility(), open.clashes(), window, open.seed());
        panelH = 214;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(button(Component.translatable("screen.relicforge.alchemy.drop"), b -> drop(), px + 150, py + 156, 96, 16));
    }

    private void drop() {
        if (finished() || game.done()) return;
        int i = game.index();
        game.drop();
        double acc = game.accuracy(i);
        ripple = 0;
        rippleColour = (float) game.blooms.get(i).doubleValue();
        sound(SoundEvents.GENERIC_SPLASH, 1.4f, 0.35f);
        sound(acc >= 0.8 ? SoundEvents.AMETHYST_BLOCK_CHIME : acc >= 0.4 ? SoundEvents.BREWING_STAND_BREW : SoundEvents.LAVA_EXTINGUISH,
                acc >= 0.8 ? 1.5f : 1.0f, 0.6f);
    }

    @Override
    protected int bowlX() {
        return px + 76;
    }

    @Override
    protected int bowlY() {
        return py + 106;
    }

    @Override
    protected int bowlR() {
        return 42;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        double speed = circling();
        swirl += 0.06 + speed * 0.6;
        game.stir(speed);
        game.tick();
        if (ripple >= 0 && ++ripple > 16) ripple = -1;
        if (ticks() % 9 == 0) sound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.8f + (float) game.foam() * 0.6f, 0.2f + (float) game.foam() * 0.4f);
        if (game.boilovers() != lastBoil) {
            lastBoil = game.boilovers();
            hit(0.6f);
            sound(SoundEvents.LAVA_EXTINGUISH, 0.8f, 0.9f);
        }
        if (game.done()) {
            send(game.score(), 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("alchemy.relicforge.measure.steep"), Math.round(game.score() * 100) + "%"), game.report());
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            drop();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** The wheel's angle for a hue: 0 at the top, clockwise. */
    private static double angle(double hue) {
        return -Math.PI / 2 + hue * Math.PI * 2;
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int cx = bowlX(), cy = bowlY(), r = bowlR();
        // The colour wheel round the pot, the next bloom's window marked on it.
        double wheel = r + 13;
        for (int i = 0; i < 180; i++) {
            double h = i / 180.0, a = angle(h);
            int colour = hueColour(h, 0.7f, 0.85f);
            for (int k = 0; k < 4; k++) {
                double rr = wheel + k;
                g.fill(cx + (int) Math.round(Math.cos(a) * rr), cy + (int) Math.round(Math.sin(a) * rr),
                        cx + (int) Math.round(Math.cos(a) * rr) + 1, cy + (int) Math.round(Math.sin(a) * rr) + 1, colour);
            }
        }
        if (!game.done()) {
            double bloom = game.blooms.get(game.index());
            for (double h = bloom - game.tolerance; h <= bloom + game.tolerance; h += 0.004) {
                double a = angle(h);
                for (int k = -2; k < 7; k += 8) {
                    double rr = wheel + k + (k < 0 ? 0 : -2);
                    g.fill(cx + (int) Math.round(Math.cos(a) * rr), cy + (int) Math.round(Math.sin(a) * rr),
                            cx + (int) Math.round(Math.cos(a) * rr) + 2, cy + (int) Math.round(Math.sin(a) * rr) + 2, 0xFFFFFFFF);
                }
            }
            // Later blooms, dimmer.
            for (int i = game.index() + 1; i < game.blooms.size(); i++) {
                double a = angle(game.blooms.get(i));
                disc(g, cx + (int) (Math.cos(a) * (wheel + 9)), cy + (int) (Math.sin(a) * (wheel + 9)), 2, MUTED);
            }
            double a = angle(bloom);
            disc(g, cx + (int) (Math.cos(a) * (wheel + 9)), cy + (int) (Math.sin(a) * (wheel + 9)), 3, 0xFFFFFFFF);
        }
        // The pointer: where the brew's colour stands.
        double pa = angle(game.hue());
        line(g, cx + Math.cos(pa) * (wheel - 3), cy + Math.sin(pa) * (wheel - 3), cx + Math.cos(pa) * (wheel + 7), cy + Math.sin(pa) * (wheel + 7),
                0xFFFFFFFF, 2);

        // The pot: an iron rim and the swirling brew.
        disc(g, cx, cy, r + 4, 0xFF2E2A30);
        disc(g, cx, cy, r + 2, 0xFF5A5660);
        int liquid = lerpColour(hueColour(game.hue(), 0.75f, 0.85f), brewColour(), 0.25);
        disc(g, cx, cy, r - 1, lerpColour(liquid, 0xFF000000, 0.3));
        disc(g, cx, cy, r - 4, liquid);
        for (int arm = 0; arm < 3; arm++) {
            double base = swirl + arm * Math.PI * 2 / 3;
            for (int s = 0; s < 26; s++) {
                double t = s / 26.0, a = base + t * 2.6, rr = 4 + t * (r - 10);
                int x = cx + (int) (Math.cos(a) * rr), y = cy + (int) (Math.sin(a) * rr);
                g.fill(x, y, x + 2, y + 2, lerpColour(liquid, 0xFFFFFFFF, 0.25 + 0.2 * (1 - t)));
            }
        }
        if (ripple >= 0) ring(g, cx, cy, 4 + ripple * 2.2, lerpColour(hueColour(rippleColour, 0.6f, 1f), 0xFFFFFFFF, ripple / 16.0), 1);
        // Foam creeping in from the rim.
        double foam = game.foam();
        int blobs = (int) (foam * 60);
        for (int i = 0; i < blobs; i++) {
            long h = i * 0x9E3779B97F4A7C15L;
            double a = ((h >>> 11) & 0xFFFF) / 65536.0 * Math.PI * 2 + Math.sin(ticks() * 0.05 + i) * 0.03;
            double depth = ((h >>> 31) & 0xFF) / 255.0 * foam * (r - 6);
            double rr = r - 3 - depth;
            disc(g, cx + (int) (Math.cos(a) * rr), cy + (int) (Math.sin(a) * rr), 2 + (i % 3), foam > 0.75 ? 0xFFF4E8E0 : 0xFFE8F0F4);
        }
        // The rod.
        double[] tip = toolAt(partialTick, swirl * 1.3);
        line(g, cx + 34, py + 24, tip[0], tip[1], 0xFF5A3A22, 4);
        line(g, cx + 34, py + 24, tip[0], tip[1], 0xFF9A6A3A, 2);

        reagentList(g, px + 150, py + 34, panelW - 156, game.index(), game::accuracy, 9);
        meter(g, px + 10, py + 196, 120, 1 - (double) game.ticks() / SteepGame.LIMIT, MUTED, Component.translatable("screen.relicforge.workshop.time"));
        meter(g, px + 150, py + 196, 96, foam, foam > 0.7 ? BAD : foam > 0.4 ? WARN : GOOD,
                Component.translatable("screen.relicforge.alchemy.foam", game.boilovers()));
    }
}
