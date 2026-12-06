package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.SealGame;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The Sealing Bench (rf113): pick the form (draught, splash or oil), then hold to pour wax into the neck (hold the
 * mouse on the flask, or Space) and let go at the line; then bring the stamp down (click, or Space) as it swings
 * past the mark and hold it while the wax sets, letting go when the setting ring reaches its green arc (rf191).
 */
public class SealScreen extends LabScreen {
    private final SealGame game;
    private final Button[] forms = new Button[Form.values().length];
    private Form form = Form.DRAUGHT;
    private boolean holdMouse, holdKey;
    private int pressedAt = -1, liftedAt = -1;

    public SealScreen(LabOpenPacket open) {
        super(open);
        game = new SealGame(window, open.seed());
        panelH = 214;
    }

    @Override
    protected void init() {
        super.init();
        for (Form f : Form.values()) {
            forms[f.ordinal()] = addRenderableWidget(tip(button(Component.translatable("alchemy.relicforge.form." + f.id()), b -> pick(f),
                    px + 8 + f.ordinal() * 62, py + 22, 58, 16), Component.translatable("screen.relicforge.alchemy.form_tip." + f.id())));
        }
        for (Form o : Form.values()) forms[o.ordinal()].active = o != form;
    }

    private void pick(Form f) {
        if (game.done()) return;
        form = f;
        for (Form o : Form.values()) forms[o.ordinal()].active = o != f;
        sound(SoundEvents.BOTTLE_FILL, 1.4f, 0.3f);
    }

    private int flaskX() {
        return px + 100;
    }

    private int flaskY() {
        return py + 140;
    }

    @Override
    protected int bowlX() {
        return flaskX();
    }

    @Override
    protected int bowlY() {
        return flaskY() - 20;
    }

    @Override
    protected int bowlR() {
        return 40;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        boolean wasPouring = game.pouring();
        game.pour(holdMouse || holdKey);
        game.tick();
        if (game.pouring() && ticks() % 5 == 0) sound(SoundEvents.HONEY_BLOCK_SLIDE, 1.3f, 0.35f);
        if (wasPouring && game.poured()) sound(SoundEvents.CANDLE_EXTINGUISH, 1f, 0.6f);
        if (game.setting() && game.held() == SealGame.SET) sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.4f);
        if (game.setting() && game.held() > SealGame.SET + game.setHalf && ticks() % 4 == 0) sound(SoundEvents.GLASS_HIT, 1.4f, 0.4f);
        if (game.done()) {
            if (liftedAt < 0) liftedAt = ticks();
            if (ticks() - liftedAt >= 8) {
                send(game.score(), form.ordinal(), Component.translatable("screen.relicforge.workshop.result",
                        Component.translatable("alchemy.relicforge.measure.seal"), Math.round(game.score() * 100) + "%"), game.report());
            }
        }
    }

    private void press() {
        if (!game.poured() || game.setting() || game.done() || finished()) return;
        game.pressDown();
        pressedAt = ticks();
        hit(0.3f);
        sound(SoundEvents.ANVIL_PLACE, 1.6f, 0.4f);
    }

    private void lift() {
        if (!game.setting() || finished()) return;
        game.pressUp();
        sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3f, 0.6f);
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (button == 0 && Math.abs(x - flaskX()) < 60 && y > py + 44 && y < py + 186) {
            if (!game.poured()) holdMouse = true;
            else press();
            return true;
        }
        return super.clicked(x, y, button);
    }

    @Override
    protected boolean released(double x, double y, int button) {
        holdMouse = false;
        if (button == 0) lift();
        return super.released(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            if (!game.poured()) holdKey = true;
            else press();
            return true;
        }
        if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + Form.values().length) {
            pick(Form.values()[key - GLFW.GLFW_KEY_1]);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            holdKey = false;
            lift();
        }
        return super.keyReleased(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int fx = flaskX(), fy = flaskY();
        // The bench top.
        g.fill(px + 8, fy + 30, px + 196, fy + 36, ForgeKit.Seal.BENCH);
        g.fill(px + 8, fy + 36, px + 196, fy + 38, ForgeKit.Seal.BENCH_SHADOW);
        // The flask by form: a round draught, a ribbed splash flask, a slim oil vial.
        int body = brewColour(), glass = ForgeKit.Seal.GLASS;
        switch (form) {
            case DRAUGHT -> {
                disc(g, fx, fy + 6, 25, glass);
                disc(g, fx, fy + 6, 23, body);
                disc(g, fx - 9, fy - 4, 4, ForgeKit.light(0x70));
            }
            case SPLASH -> {
                oval(g, fx, fy + 8, 22, 21, glass);
                oval(g, fx, fy + 8, 20, 19, body);
                for (int i = -2; i <= 2; i++) g.fill(fx + i * 7, fy - 8, fx + i * 7 + 1, fy + 24, ForgeKit.light(0x50));
            }
            case OIL -> {
                g.fill(fx - 13, fy - 18, fx + 13, fy + 30, glass);
                g.fill(fx - 11, fy - 16, fx + 11, fy + 30, body);
                g.fill(fx - 8, fy - 14, fx - 5, fy + 24, ForgeKit.light(0x60));
            }
        }
        // The neck, and the wax in it.
        int neckTop = fy - 58, neckBottom = fy - 18;
        g.fill(fx - 8, neckTop, fx + 8, neckBottom + 2, glass);
        g.fill(fx - 6, neckTop, fx + 6, neckBottom + 2, ForgeKit.Seal.NECK);
        int waxH = (int) ((neckBottom - neckTop) * game.wax());
        int wax = ForgeKit.Seal.WAX;
        if (waxH > 0) g.fill(fx - 6, neckBottom - waxH, fx + 6, neckBottom, wax);
        if (game.wax() >= 1) g.fill(fx - 10, neckTop - 3, fx + 10, neckTop + 2, wax); // spilled over the lip
        // The line the wax should come to, with its band.
        int lineY = neckBottom - (int) ((neckBottom - neckTop) * SealGame.POUR_TARGET);
        int bandH = (int) ((neckBottom - neckTop) * game.pourHalf);
        g.fill(fx + 10, lineY - bandH, fx + 14, lineY + bandH, game.poured() ? ForgeKit.Seal.BAND_DONE : GOOD);
        g.fill(fx + 8, lineY, fx + 18, lineY + 1, ForgeKit.WHITE);
        // The ladle, pouring while held.
        if (!game.poured()) {
            int lx = fx - 34, ly = neckTop - 26;
            line(g, lx - 20, ly - 10, lx, ly, ForgeKit.Seal.LEVER, 3);
            oval(g, lx + 6, ly + 2, 9, 5, ForgeKit.Seal.KNOB);
            oval(g, lx + 6, ly, 7, 3, wax);
            if (game.pouring()) {
                line(g, lx + 13, ly + 2, fx, neckTop, wax, 2);
                line(g, fx, neckTop, fx, neckBottom - waxH, wax, 2);
            }
        }
        // The stamp: swinging across once the wax is in; pressed, it sits on the neck.
        int armL = px + 40, armR = px + 160, armY = py + 52;
        g.fill(armL, armY - 1, armR, armY + 1, ForgeKit.Seal.ARM);
        g.fill(fx, armY - 4, fx + 1, armY + 4, ForgeKit.WHITE);
        int mark = (int) ((armR - armL) * game.pressHalf);
        g.fill(fx - mark, armY + 2, fx + mark, armY + 4, game.poured() && !game.done() ? GOOD : ForgeKit.Seal.BAND_DONE);
        int sx = armL + (int) ((armR - armL) * game.cursor());
        int drop = game.setting() || game.done() ? Math.min(14, (ticks() - pressedAt) * 4) : 0;
        if (game.done() && liftedAt >= 0) drop = Math.max(0, 14 - (ticks() - liftedAt) * 3);
        g.fill(sx - 1, armY, sx + 2, armY + 8 + drop, ForgeKit.Seal.STEM);
        g.fill(sx - 7, armY + 8 + drop, sx + 8, armY + 13 + drop, ForgeKit.Seal.STAMP);
        g.fill(sx - 5, armY + 13 + drop, sx + 6, armY + 15 + drop, ForgeKit.Seal.STAMP_SHADOW);
        if ((game.setting() && drop >= 14) || game.done()) g.fill(fx - 9, neckTop - 2, fx + 9, neckTop + 1, lerpColour(wax, ForgeKit.Seal.STAMP, 0.3));
        // The setting ring beside the stamp: fills while held; let go on the green arc (rf191).
        if (game.setting() || game.done()) {
            int rcx = fx + 34, rcy = neckTop - 8;
            double f = Math.min(1, game.held() / (2.0 * SealGame.SET));
            for (int k = 0; k < 40; k++) {
                double at = k / 40.0, a = -Math.PI / 2 + at * Math.PI * 2;
                boolean green = Math.abs(at - 0.5) * 2 * SealGame.SET <= game.setHalf;
                int col = at <= f ? (green ? GOOD : at > 0.5 ? BAD : EMBER) : green ? ForgeKit.Seal.TRACK_GREEN : TRACK;
                int rx0 = rcx + (int) Math.round(Math.cos(a) * 11), ry0 = rcy + (int) Math.round(Math.sin(a) * 11);
                g.fill(rx0 - 1, ry0 - 1, rx0 + 1, ry0 + 1, col);
            }
        }

        // Right: the form's note and the steps.
        int rx = px + 168;
        text(g, Component.translatable("alchemy.relicforge.form." + form.id()), rx, py + 70, panelW - 174, ForgeKit.WHITE);
        var lines = font.split(Component.translatable("screen.relicforge.alchemy.form_tip." + form.id()), panelW - 174);
        for (int i = 0; i < Math.min(5, lines.size()); i++) g.drawString(font, lines.get(i), rx, py + 82 + i * 10, MUTED, false);
        g.drawString(font, (game.poured() ? "✔ " : "1 ") + Component.translatable("screen.relicforge.alchemy.pour").getString(), rx, py + 148,
                game.poured() ? GOOD : TEXT, false);
        g.drawString(font, (game.done() ? "✔ " : "2 ") + Component.translatable("screen.relicforge.alchemy.press").getString(), rx, py + 160,
                game.done() ? GOOD : game.poured() ? TEXT : MUTED, false);
        meter(g, px + 10, py + 200, 120, 1 - (double) game.ticks() / SealGame.LIMIT, MUTED, Component.translatable("screen.relicforge.workshop.time"));
    }
}
