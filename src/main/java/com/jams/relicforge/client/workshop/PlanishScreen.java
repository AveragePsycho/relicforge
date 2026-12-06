package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.PlanishGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. rf750 step 2 (forging rework): the Armourer's Stand ({@link PlanishGame}). The plate hangs on the stand with the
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
    /** Minigame visual pass: the plate on its stake, the hammer and the metronome, drawn in core. */
    private final com.jams.relicforge.core.workshop.view.PlanishView view = new com.jams.relicforge.core.workshop.view.PlanishView(open.seed());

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
        view.tick(scene());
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
        if (target >= PlanishGame.RIVET) view.tapped(rivetX(target - PlanishGame.RIVET), rivetY(target - PlanishGame.RIVET), good, true);
        else view.tapped((int) Math.round(plX() + game.dents().get(target).x * plW()), (int) Math.round(plY() + game.dents().get(target).y * plH()), good, false);
        if (good) {
            sound(com.jams.relicforge.registry.ModSounds.forge(target >= PlanishGame.RIVET ? "strike" : "strike_light"), target >= PlanishGame.RIVET ? 1.3f : 1.1f, 0.45f);
            hit(0.25f);
        } else {
            sound(com.jams.relicforge.registry.ModSounds.forge("whiff"), 0.8f, 0.5f);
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
        view.aim(mouseX, mouseY);
        view.draw(canvas(g, mouseX, mouseY), scene(), game, t, partialTick, ticks() + partialTick);
    }
}
