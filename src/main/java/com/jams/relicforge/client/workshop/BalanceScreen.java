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
 * rf750 step 2 (forging rework): the Balance Beam ({@link BalanceGame}). The head hangs from the beam's pivot and tips
 * to its heavy side. Hold the left button over a side to file metal off it (the longer, the more); right-click a side
 * to tap a lead wedge into it. When it hangs level, Dress: the file sweeps once along the head and the smith holds the
 * button over the proud casting flash and lets go over clean metal.
 */
public class BalanceScreen extends WorkshopScreen {
    private final BalanceGame game;
    private final List<String> log = new ArrayList<>();
    private StringBuilder line = new StringBuilder();
    private int t, filing, fileSide, fileFrom;
    private boolean dressing, bearing;
    private int sweep;
    private final StringBuilder presses = new StringBuilder();
    private double tilt;
    private Button dressButton;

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
        if (filing > 0) v -= fileSide * BalanceGame.FILE_RATE * Math.min(BalanceGame.MAX_FILE, filing);
        return v;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        t++;
        tilt += (shown() - tilt) * 0.2;
        if (filing > 0) {
            filing++;
            if (filing % 4 == 0) sound(SoundEvents.BRUSH_GENERIC, 0.8f + filing * 0.01f, 0.4f);
            if (filing > BalanceGame.MAX_FILE) stopFile();
        }
        if (dressing) {
            presses.append(bearing ? '1' : '0');
            if (bearing && sweep % 3 == 0) sound(SoundEvents.BRUSH_GENERIC, 1.3f, 0.35f);
            if (++sweep >= BalanceGame.DRESS_TICKS) {
                add("D," + presses);
                game.dress(presses.toString());
                finish();
            }
        }
    }

    private void stopFile() {
        if (filing <= 0) return;
        int held = Math.min(BalanceGame.MAX_FILE, filing);
        game.file(fileSide, held);
        add("F," + fileFrom + "," + fileSide + "," + held);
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
            return true;
        }
        if (button == 2 && game.weightsLeft() > 0) {
            game.counterweight(side);
            add("C," + t + "," + side);
            sound(SoundEvents.CHAIN_PLACE, 0.8f, 0.6f);
            hit(0.4f);
            return true;
        }
        if (button == 1 && game.wedges() < BalanceGame.MAX_WEDGES) {
            game.wedge(side);
            add("L," + t + "," + side);
            sound(SoundEvents.ANVIL_PLACE, 1.8f, 0.35f);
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
        int cx = cx(), by = beamY();
        // The post and pivot.
        g.fill(cx - 3, by, cx + 3, py + panelH - 30, 0xFF5A4028);
        g.fill(cx - 30, py + panelH - 32, cx + 30, py + panelH - 28, 0xFF4A3420);
        if (!dressing) {
            // The head on the beam, tipped by how heavy each side is.
            // A longer beam tips further for the same imbalance: it reads finer.
            double a = Math.max(-0.5, Math.min(0.5, tilt * 0.6 * game.beam.gain()));
            double cos = Math.cos(a), sin = Math.sin(a);
            int half = 80;
            for (int k = -half; k <= half; k += 2) {
                int hx = cx + (int) Math.round(k * cos), hy = by + (int) Math.round(k * sin);
                int thick = Math.abs(k) > half - 26 ? 14 : 5;
                int c = Math.abs(k) > half - 26 ? 0xFF8C9098 : 0xFF6A4A2E;
                g.fill(hx - 1, hy - thick / 2, hx + 2, hy + thick / 2, c);
            }
            g.fill(cx - 4, by - 4, cx + 4, by + 4, 0xFFB08A48);
            // The level mark the head should hang at.
            g.fill(cx - half - 10, by, cx - half - 4, by + 1, MUTED);
            g.fill(cx + half + 4, by, cx + half + 10, by + 1, MUTED);
            // The file at work.
            if (filing > 0) {
                int fx = cx + (int) Math.round(fileSide * (half - 12) * cos), fy = by + (int) Math.round(fileSide * (half - 12) * sin);
                g.fill(fx - 8, fy - 12, fx + 8, fy - 9, 0xFFD0D4DC);
            }
            for (int i = 0; i < game.wedges(); i++) g.fill(px + 20 + i * 8, py + 26, px + 26 + i * 8, py + 32, 0xFF6A6E7A);
            for (int i = 0; i < game.weightsLeft(); i++) g.fill(px + 20 + i * 10, py + 36, px + 28 + i * 10, py + 40, 0xFF8C8C96);
        } else {
            // The dress: the head's outline unrolled, the flash standing proud, the file's sweep moving along it.
            int x0 = px + 20, w = panelW - 40, y0 = py + 90;
            double cw = w / (double) BalanceGame.CELLS;
            for (int c = 0; c < BalanceGame.CELLS; c++) {
                int a = x0 + (int) Math.round(c * cw), b = x0 + (int) Math.round((c + 1) * cw);
                g.fill(a, y0, b, y0 + 20, 0xFF8C9098);
                // The lantern lights the flash: it glints where it stands proud.
                if (game.flash(c)) g.fill(a, y0 - 5, b, y0, game.beam.lantern() ? 0xFFF4F0DC : 0xFFB8BCC4);
            }
            int fileX = x0 + (int) Math.round((sweep + partialTick) / BalanceGame.DRESS_TICKS * w);
            g.fill(fileX - 1, y0 - 18, fileX + 2, y0 - (bearing ? 3 : 8), bearing ? 0xFFFFFFFF : MUTED);
            // What the sweep has already passed: cut where the file bore down.
            for (int k = 0; k < presses.length(); k++) {
                if (presses.charAt(k) != '1') continue;
                int c = k * BalanceGame.CELLS / BalanceGame.DRESS_TICKS;
                int a = x0 + (int) Math.round(c * cw), b = x0 + (int) Math.round((c + 1) * cw);
                g.fill(a, y0, b, y0 + 2, 0xFFE6E8EE);
            }
        }
        meter(g, px + 20, py + 186, 100, game.balance(), GOOD, Component.translatable("screen.relicforge.balance.level", Math.round(game.balance() * 100) + "%"));
    }
}
