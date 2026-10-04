package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.Rune;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * The Inscription Table: trace each rune in one stroke, from the green start to the end, holding
 * the mouse button down. Precision sets that slot's strength; a clean trace (80%) offers three
 * candidates to choose from, a decent one (55%) two, a sloppy one only the roll as it came.
 * One try per rune.
 */
public class InscriptionScreen extends WorkshopScreen {
    private static final int CANVAS = 120;
    private final List<Rune> runes = new ArrayList<>();
    private final List<Double> strengths = new ArrayList<>();
    private final List<String> picks = new ArrayList<>();
    private final List<double[]> trace = new ArrayList<>();
    private final List<Button> choiceButtons = new ArrayList<>();
    private int current;
    private boolean tracing, choosing;
    private double lastPrecision = -1;
    private int offered;

    public InscriptionScreen(StageOpenPacket open) {
        super(open);
        int n = Math.max(1, open.choices().size());
        for (int i = 0; i < n; i++) runes.add(Rune.of(open.seed(), i, window));
        panelW = 340;
        panelH = 230;
    }

    private int cx0() {
        return px + 12;
    }

    private int cy0() {
        return py + 26;
    }

    @Override
    protected void init() {
        super.init();
        // A resize rebuilds the widgets: put the choice buttons back if they were showing.
        choiceButtons.clear();
        if (choosing) addChoiceButtons();
    }

    private List<StageOpenPacket.Choice> candidates(int rune) {
        return rune < open.choices().size() ? open.choices().get(rune) : List.of();
    }

    @Override
    protected void tickGame() {
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && !choosing && !finished() && inCanvas(mouseX, mouseY)) {
            tracing = true;
            trace.clear();
            addSample(mouseX, mouseY);
            return true;
        }
        return false;
    }

    private boolean inCanvas(double x, double y) {
        return x >= cx0() && x < cx0() + CANVAS && y >= cy0() && y < cy0() + CANVAS;
    }

    private void addSample(double x, double y) {
        double u = (x - cx0()) / CANVAS, v = (y - cy0()) / CANVAS;
        if (!trace.isEmpty()) {
            double[] last = trace.get(trace.size() - 1);
            if (Math.hypot(u - last[0], v - last[1]) < 0.008) return;
        }
        trace.add(new double[]{u, v});
        if (trace.size() % 6 == 0) sound(SoundEvents.BOOK_PAGE_TURN, 1.6f + (float) Math.random() * 0.3f, 0.12f);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (tracing) {
            addSample(mouseX, mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (tracing && button == 0) {
            tracing = false;
            if (trace.size() < 5) {
                trace.clear();
                return true;
            }
            double p = runes.get(current).precision(trace);
            lastPrecision = p;
            strengths.add(p);
            fx(ForgeFxPacket.Kind.RUNE);
            sound(SoundEvents.ENCHANTMENT_TABLE_USE, 1.0f + (float) p * 0.5f, 0.8f);
            if (p >= 0.8) hit(0.3f);
            offerChoices(p);
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void offerChoices(double precision) {
        List<StageOpenPacket.Choice> c = candidates(current);
        int allowed = Math.min(c.size(), Rune.choices(precision));
        if (allowed <= 1) {
            picks.add(c.isEmpty() ? "" : c.get(0).id());
            next();
            return;
        }
        choosing = true;
        offered = allowed;
        addChoiceButtons();
    }

    private void addChoiceButtons() {
        List<StageOpenPacket.Choice> c = candidates(current);
        int bw = panelW - CANVAS - 34;
        for (int i = 0; i < Math.min(offered, c.size()); i++) {
            StageOpenPacket.Choice choice = c.get(i);
            Button b = Button.builder(choice.label(), btn -> pick(choice.id()))
                    .bounds(cx0() + CANVAS + 12, cy0() + 34 + i * 22, bw, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(choice.label())).build();
            choiceButtons.add(addRenderableWidget(b));
        }
    }

    private void pick(String id) {
        picks.add(id);
        for (Button b : choiceButtons) removeWidget(b);
        choiceButtons.clear();
        choosing = false;
        sound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.2f, 0.6f);
        next();
    }

    private void next() {
        current++;
        trace.clear();
        if (current >= runes.size()) {
            double sum = 0;
            for (double s : strengths) sum += s;
            double mean = strengths.isEmpty() ? 0 : sum / strengths.size();
            send(false, mean, 0, "", picks, strengths, 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("workshop.relicforge.measure.inscribe"), Math.round(mean * 100) + "%"));
        }
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x0 = cx0(), y0 = cy0();
        g.fill(x0 - 2, y0 - 2, x0 + CANVAS + 2, y0 + CANVAS + 2, 0xFF6B4A2B);
        g.fill(x0, y0, x0 + CANVAS, y0 + CANVAS, 0xFFE8DCC0);
        int shown = Math.min(current, runes.size() - 1);
        Rune rune = runes.get(shown);
        // The rune to trace: a faint guide, with its tolerance as a soft band.
        int band = Math.max(2, (int) Math.round(rune.tolerance * CANVAS * 2));
        for (int i = 1; i < rune.points.size(); i++) {
            double[] a = rune.points.get(i - 1), b = rune.points.get(i);
            line(g, x0 + a[0] * CANVAS, y0 + a[1] * CANVAS, x0 + b[0] * CANVAS, y0 + b[1] * CANVAS, 0x40A07CFF, band);
            line(g, x0 + a[0] * CANVAS, y0 + a[1] * CANVAS, x0 + b[0] * CANVAS, y0 + b[1] * CANVAS, 0xFF7A5AC0, 1);
        }
        double[] s = rune.points.get(0), e = rune.points.get(rune.points.size() - 1);
        g.fill((int) (x0 + s[0] * CANVAS) - 3, (int) (y0 + s[1] * CANVAS) - 3, (int) (x0 + s[0] * CANVAS) + 4, (int) (y0 + s[1] * CANVAS) + 4, 0xFF3FB55A);
        g.fill((int) (x0 + e[0] * CANVAS) - 2, (int) (y0 + e[1] * CANVAS) - 2, (int) (x0 + e[0] * CANVAS) + 3, (int) (y0 + e[1] * CANVAS) + 3, 0xFFB5523F);
        // The ink.
        for (int i = 1; i < trace.size(); i++) {
            double[] a = trace.get(i - 1), b = trace.get(i);
            line(g, x0 + a[0] * CANVAS, y0 + a[1] * CANVAS, x0 + b[0] * CANVAS, y0 + b[1] * CANVAS, 0xFF1A1020, 2);
        }
        int rx = x0 + CANVAS + 12;
        g.drawString(font, Component.translatable("screen.relicforge.workshop.rune", Math.min(current + 1, runes.size()), runes.size()), rx, y0, TEXT, false);
        if (lastPrecision >= 0) {
            g.drawString(font, Component.translatable("screen.relicforge.workshop.precision", Math.round(lastPrecision * 100) + "%"), rx, y0 + 12,
                    lastPrecision >= 0.8 ? GOOD : lastPrecision >= 0.55 ? WARN : BAD, false);
        }
        if (choosing) g.drawString(font, Component.translatable("screen.relicforge.workshop.choose"), rx, y0 + 24, EMBER, false);
        else if (!finished() && !candidates(shown).isEmpty()) {
            g.drawString(font, Component.translatable("screen.relicforge.workshop.offered", candidates(shown).size()), rx, y0 + 24, MUTED, false);
        }
    }
}
