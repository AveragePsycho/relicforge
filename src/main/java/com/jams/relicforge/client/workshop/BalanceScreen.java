package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.BalanceGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. rf750 step 2 (forging rework): the Balance Beam ({@link BalanceGame}). The head hangs from the beam's pivot and tips
 * to its heavy side. Hold the left button over a side to file metal off it (the longer, the more); right-click a side
 * to tap a lead wedge into it. When it hangs level, Dress: the file sweeps once along the head and the smith holds the
 * button over the proud casting flash and lets go over clean metal.
 */
public class BalanceScreen extends WorkshopScreen {
    private final BalanceGame game;
    private final List<String> log = new ArrayList<>();
    private StringBuilder line = new StringBuilder();
    private int t, filing, fileSide, fileFrom, filedAt = -100;
    private boolean dressing, bearing;
    /** rf799: the file cuts on its strokes: while it's held to a side, how far the hand has scrubbed it back and forth
     * (not how long it sat there) is what comes off. This many pixels of travel is one tick of the old held file. */
    private static final double STROKE_PX = 7;
    private double mouseX, mouseY, strokeX, strokeY, travel, grabX;
    private int sweep;
    private final StringBuilder presses = new StringBuilder();
    private double tilt;
    private Button dressButton;
    /** Minigame visual pass: the beam, its spirit level, the file and the dress, drawn in core. */
    private final com.jams.relicforge.core.workshop.view.BalanceView view = new com.jams.relicforge.core.workshop.view.BalanceView(open.seed());

    public BalanceScreen(StageOpenPacket open) {
        super(open);
        game = new BalanceGame(open.seed(), window, BalanceGame.Beam.of(open.rigOf()));
        tilt = game.imbalance();
        panelH = 210;
    }

    @Override
    protected void init() {
        super.init();
        dressButton = addRenderableWidget(button(Component.translatable("screen.relicforge.balance.dress"), b -> startDress(), px + panelW - 74, py + panelH - 22, 64, 14));
    }

    @Override
    protected Component hint() {
        if (dressing) return Component.translatable("screen.relicforge.workshop.hint.dress");
        net.minecraft.network.chat.MutableComponent h = Component.translatable("screen.relicforge.workshop.hint.balance").copy();
        if (game.beam.weights() > 0) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.balance.weight"));
        return h;
    }

    private int cx() {
        return px + panelW / 2;
    }

    private int beamY() {
        return py + 60;
    }

    private void add(String e) {
        if (line.length() + e.length() + 1 > 500) {
            log.add(line.toString());
            line = new StringBuilder();
        }
        if (line.length() > 0) line.append(';');
        line.append(e);
    }

    /** The imbalance as it would stand with the file still on the metal. */
    private double shown() {
        double v = game.imbalance();
        if (filing > 0) v -= fileSide * BalanceGame.FILE_RATE * Math.min(BalanceGame.MAX_FILE, filing - 1);
        return v;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        t++;
        tilt += (shown() - tilt) * 0.2;
        view.tick(game, shown(), filing, fileSide, dressing, bearing, sweep, scene());
        if (filing > 0) {
            double moved = Math.abs(mouseX - strokeX) + Math.abs(mouseY - strokeY);
            strokeX = mouseX;
            strokeY = mouseY;
            travel += Math.min(40, moved);
            view.stroke(mouseX - grabX, moved > 0.5);
            int now = 1 + (int) (travel / STROKE_PX);
            if (now > filing && t - filedAt >= 8) {
                filedAt = t;
                fx(com.jams.relicforge.network.ForgeFxPacket.Kind.FILE); // plan 01 phase B: the beam tips with the stroke
            }
            if (now > filing && t % 2 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("file"), 0.8f + (float) Math.min(1, moved / 20) * 0.6f, 0.4f);
            filing = now;
            if (filing > BalanceGame.MAX_FILE) stopFile();
        }
        if (dressing) {
            presses.append(bearing ? '1' : '0');
            if (bearing && sweep % 3 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("file"), 1.3f, 0.35f);
            if (++sweep >= BalanceGame.DRESS_TICKS) {
                add("D," + presses);
                game.dress(presses.toString());
                finish();
            }
        }
    }

    private void stopFile() {
        if (filing <= 0) return;
        int held = Math.min(BalanceGame.MAX_FILE, filing - 1);
        if (held > 0) {
            game.file(fileSide, held);
            add("F," + fileFrom + "," + fileSide + "," + held);
        }
        filing = 0;
    }

    private void startDress() {
        if (dressing || finished()) return;
        stopFile();
        dressing = true;
        sweep = 0;
        if (dressButton != null) dressButton.visible = false;
        sound(SoundEvents.ARMOR_EQUIP_IRON, 1.0f, 0.5f);
    }

    private void finish() {
        if (finished()) return;
        if (line.length() > 0) log.add(line.toString());
        line = new StringBuilder();
        send(false, game.score(), 0, "", List.of(), List.of(), 0, List.of(), log, Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("workshop.relicforge.measure.finish"), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected boolean clicked(double mx, double my, int button) {
        if (super.clicked(mx, my, button)) return true;
        if (finished() || holdGame()) return false;
        if (dressing) {
            if (button == 0) bearing = true;
            return true;
        }
        if (my < py + 24 || my > py + panelH - 30) return false;
        int side = mx >= cx() ? 1 : -1;
        if (button == 0) {
            filing = 1;
            fileSide = side;
            fileFrom = t;
            travel = 0;
            grabX = mx;
            strokeX = mouseX = mx;
            strokeY = mouseY = my;
            return true;
        }
        if (button == 2 && game.weightsLeft() > 0) {
            game.counterweight(side);
            view.weighted(side);
            add("C," + t + "," + side);
            sound(SoundEvents.CHAIN_PLACE, 0.8f, 0.6f);
            hit(0.4f);
            return true;
        }
        if (button == 1 && game.wedges() < BalanceGame.MAX_WEDGES) {
            game.wedge(side);
            view.wedged(side);
            add("L," + t + "," + side);
            sound(com.jams.relicforge.registry.ModSounds.forge("strike_light"), 1.8f, 0.35f);
            hit(0.3f);
            return true;
        }
        return false;
    }

    @Override
    protected boolean released(double mx, double my, int button) {
        if (button == 0) {
            bearing = false;
            stopFile();
        }
        return super.released(mx, my, button);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        view.draw(canvas(g, mouseX, mouseY), scene(), game, dressing, bearing, sweep, presses.toString(), filing, fileSide, partialTick,
                ticks() + partialTick);
    }
}
