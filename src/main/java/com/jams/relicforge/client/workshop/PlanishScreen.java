package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.PlanishGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 step 2 (forging rework): the Armourer's Stand ({@link PlanishGame}). The plate hangs on the stand with the
 * anvil's hammer marks catching the light. The stand's metronome ticks; click a dent on the tick to planish it flat
 * (off the tick, the hammer leaves a new mark beside it). Then peen the four rivets at the plate's corners, three
 * strikes each, on the tick or they go in skewed. The piece is done when the last rivet is set.
 */
public class PlanishScreen extends WorkshopScreen {
    private final PlanishGame game;
    private final List<String> log = new ArrayList<>();
    private StringBuilder line = new StringBuilder();
    private int t, flash, lastTarget = -1, taps;
    private boolean lastGood;
    private static final int MAX_TAPS = 900;

    public PlanishScreen(StageOpenPacket open) {
        super(open);
        double form = 0.7;
        try {
            form = Double.parseDouble(open.options().get(3));
        } catch (RuntimeException ignored) {
        }
        game = new PlanishGame(open.seed(), form, window, PlanishGame.Stand.of(open.rigOf()));
        panelH = 210;
    }

    @Override
    protected Component hint() {
        return Component.translatable("screen.relicforge.workshop.hint.planish");
    }

    private int plX() {
        return px + 40;
    }

    private int plY() {
        return py + 34;
    }

    private int plW() {
        return panelW - 80;
    }

    private int plH() {
        return 130;
    }

    private int rivetX(int i) {
        // Expandable stations: a rivet set's extra rivets sit midway along the top and bottom edges.
        if (i >= 4) return plX() + plW() / 2;
        return plX() + (i % 2 == 0 ? 10 : plW() - 10);
    }

    private int rivetY(int i) {
        if (i >= 4) return plY() + (i == 4 ? 10 : plH() - 10);
        return plY() + (i < 2 ? 10 : plH() - 10);
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        t++;
        if (flash > 0) flash--;
        if (Math.floorMod(t, PlanishGame.BEAT) == 0) sound(SoundEvents.NOTE_BLOCK_HAT.value(), 1.0f, 0.5f);
        if (game.done() || t > PlanishGame.MAX_TICKS) finish();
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
        if (button != 0 || finished() || holdGame() || taps >= MAX_TAPS) return false;
        int target = -1;
        double best = 7 * 7;
        for (int i = 0; i < game.rivetCount(); i++) {
            if (game.strikes(i) >= PlanishGame.STRIKES) continue;
            double d = sq(mx - rivetX(i), my - rivetY(i));
            if (d < best) {
                best = d;
                target = PlanishGame.RIVET + i;
            }
        }
        List<PlanishGame.Dent> dents = game.dents();
        for (int i = 0; i < dents.size(); i++) {
            PlanishGame.Dent d = dents.get(i);
            if (d.flat()) continue;
            double dd = sq(mx - (plX() + d.x * plW()), my - (plY() + d.y * plH()));
            if (dd < best) {
                best = dd;
                target = i;
            }
        }
        if (target < 0) return false;
        boolean good = game.tap(t, target);
        taps++;
        String e = PlanishGame.encode(t, target);
        if (line.length() + e.length() + 1 > 500) {
            log.add(line.toString());
            line = new StringBuilder();
        }
        if (line.length() > 0) line.append(';');
        line.append(e);
        lastTarget = target;
        lastGood = good;
        flash = 6;
        if (good) {
            sound(target >= PlanishGame.RIVET ? SoundEvents.ANVIL_USE : SoundEvents.ANVIL_PLACE, target >= PlanishGame.RIVET ? 1.6f : 1.3f, 0.45f);
            hit(0.25f);
        } else {
            sound(SoundEvents.CHAIN_HIT, 0.8f, 0.5f);
            hit(0.5f);
        }
        if (game.done()) finish();
        return true;
    }

    private static double sq(double x, double y) {
        return x * x + y * y;
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = plX(), y = plY(), w = plW(), h = plH();
        // The stand's post behind the plate, and the plate.
        g.fill(x + w / 2 - 4, y + h, x + w / 2 + 4, py + panelH - 30, 0xFF5A4028);
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF3E4048);
        g.fill(x, y, x + w, y + h, 0xFF9AA0AA);
        g.fill(x, y, x + w, y + 3, 0xFFC8CDD6);
        // The dents: dark pits with a bright lip where they catch the light; flattened ones leave a faint ring.
        List<PlanishGame.Dent> dents = game.dents();
        for (int i = 0; i < dents.size(); i++) {
            PlanishGame.Dent d = dents.get(i);
            int dx = x + (int) Math.round(d.x * w), dy = y + (int) Math.round(d.y * h);
            if (d.flat()) {
                ring(g, dx, dy, 3, 0x30FFFFFF, 1);
                continue;
            }
            g.fill(dx - 3, dy - 2, dx + 3, dy + 3, 0xFF5C626C);
            g.fill(dx - 3, dy - 3, dx + 3, dy - 2, 0xFFE6EAF0);
        }
        // The rivets: a head that grows flush as it's peened, crooked when struck off the tick.
        for (int i = 0; i < game.rivetCount(); i++) {
            int rx = rivetX(i), ry = rivetY(i), s = game.strikes(i);
            int r = 5 - s;
            int c = game.skew(i) > 0 ? 0xFFB0703C : 0xFF6A6E78;
            g.fill(rx - r, ry - r + game.skew(i), rx + r, ry + r, c);
            g.fill(rx - r, ry - r + game.skew(i), rx + r, ry - r + game.skew(i) + 1, 0xFFDADDE4);
        }
        // The metronome: a pendulum swinging across the beat, its bob lit on the tick.
        double phase = (t + partialTick) / PlanishGame.BEAT * Math.PI;
        int mx = px + panelW - 18, my = py + 30;
        double sw = Math.sin(phase);
        line(g, mx, my, mx + sw * 10, my + 40, 0xFFB08A48, 1);
        boolean onTick = game.onBeat(t);
        g.fill((int) (mx + sw * 10) - 3, my + 38, (int) (mx + sw * 10) + 3, my + 44, onTick ? GOLD : 0xFF6A5030);
        if (flash > 0 && lastTarget >= 0) {
            int fx, fy;
            if (lastTarget >= PlanishGame.RIVET) {
                fx = rivetX(lastTarget - PlanishGame.RIVET);
                fy = rivetY(lastTarget - PlanishGame.RIVET);
            } else if (lastTarget < dents.size()) {
                fx = x + (int) Math.round(dents.get(lastTarget).x * w);
                fy = y + (int) Math.round(dents.get(lastTarget).y * h);
            } else {
                fx = fy = 0;
            }
            if (fx != 0) ring(g, fx, fy, 6 + (6 - flash), ((flash * 40) << 24) | ((lastGood ? 0xFFF2A0 : 0xE0522E) & 0xFFFFFF), 1);
        }
        meter(g, px + 20, py + 186, 100, game.planish(), GOOD, Component.translatable("screen.relicforge.planish.plate", Math.round(game.planish() * 100) + "%"));
        meter(g, px + 140, py + 186, 100, game.rivets(), GOLD, Component.translatable("screen.relicforge.planish.rivets", Math.round(game.rivets() * 100) + "%"));
    }
}
