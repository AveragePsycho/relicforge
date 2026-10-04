package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Anvil: first pick the pattern (an artifact's shape, or the delivery family a relic leans
 * to), then strike (click or Space) as the marker crosses the glowing mark. Eight strikes; each
 * one quickens the marker.
 */
public class AnvilScreen extends WorkshopScreen {
    private final AnvilGame game;
    private final List<AnvilGame.Hit> hits = new ArrayList<>();
    private String lean = "";
    private boolean choosing;
    private final List<Button> patternButtons = new ArrayList<>();
    private double lastTime = -1;
    private int flash;

    public AnvilScreen(StageOpenPacket open) {
        super(open);
        game = new AnvilGame(window, open.seed());
        choosing = !open.options().isEmpty();
    }

    @Override
    protected void init() {
        super.init();
        patternButtons.clear();
        if (!choosing) return;
        boolean relic = open.job() != com.jams.relicforge.core.workshop.JobKind.ARTIFACT.ordinal();
        List<String> opts = new ArrayList<>(open.options());
        if (relic) opts.add("");
        int cols = 3, bw = 76, bh = 16;
        for (int i = 0; i < opts.size(); i++) {
            String id = opts.get(i);
            Component label = id.isEmpty() ? Component.translatable("workshop.relicforge.family.none")
                    : relic ? Component.translatable("workshop.relicforge.family." + id) : Component.translatable("artifact.relicforge.kind." + id);
            int bx = px + 10 + (i % cols) * (bw + 4), by = py + 40 + (i / cols) * (bh + 4);
            Button b = Button.builder(label, btn -> choose(id)).bounds(bx, by, bw, bh).build();
            patternButtons.add(addRenderableWidget(b));
        }
    }

    private void choose(String id) {
        lean = id;
        choosing = false;
        for (Button b : patternButtons) removeWidget(b);
        patternButtons.clear();
        sound(SoundEvents.ANVIL_PLACE, 1.2f, 0.4f);
    }

    private double now(float partialTick) {
        return ticks() + partialTick;
    }

    private void strike() {
        if (choosing || finished() || game.done()) return;
        record(game.strike());
    }

    private void record(AnvilGame.Hit h) {
        if (h == null) return;
        hits.add(h);
        switch (h) {
            case PERFECT -> {
                sound(SoundEvents.ANVIL_USE, 1.5f, 0.6f);
                hit(0.9f);
                flash = 6;
                fx(ForgeFxPacket.Kind.STRIKE_PERFECT);
            }
            case GOOD -> {
                sound(SoundEvents.ANVIL_LAND, 1.7f, 0.4f);
                hit(0.5f);
                fx(ForgeFxPacket.Kind.STRIKE_GOOD);
            }
            case MISS -> {
                sound(SoundEvents.ANVIL_PLACE, 0.6f, 0.3f);
                hit(0.2f);
                fx(ForgeFxPacket.Kind.STRIKE_MISS);
            }
        }
        if (game.done()) {
            send(false, game.form(), 0, lean, List.of(), List.of(), 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("workshop.relicforge.measure.shape"), Math.round(game.form() * 100) + "%"));
        }
    }

    @Override
    protected void tickGame() {
        if (flash > 0) flash--;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && !choosing) {
            strike();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && !choosing) {
            strike();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (choosing) {
            g.drawString(font, Component.translatable(open.job() == com.jams.relicforge.core.workshop.JobKind.ARTIFACT.ordinal()
                    ? "screen.relicforge.workshop.pattern" : "screen.relicforge.workshop.lean"), px + 10, py + 26, TEXT, false);
            return;
        }
        // Advance the clock every frame so the marker moves smoothly.
        double t = now(partialTick);
        if (lastTime >= 0 && !finished() && Minecraft.getInstance().player != null) record(game.advance(Math.max(0, t - lastTime)));
        lastTime = t;

        int bx = px + 20, by = py + 80, bw = panelW - 40, bh = 18;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, 0xFF3A3150);
        g.fill(bx, by, bx + bw, by + bh, 0xFF2A2230);
        double w = game.window;
        int m0 = bx + (int) ((game.mark() - w) * bw), m1 = bx + (int) ((game.mark() + w) * bw);
        int p0 = bx + (int) ((game.mark() - w / 3) * bw), p1 = bx + (int) ((game.mark() + w / 3) * bw);
        g.fill(Math.max(bx, m0), by, Math.min(bx + bw, m1), by + bh, 0xA0B07A2E);
        g.fill(Math.max(bx, p0), by, Math.min(bx + bw, p1), by + bh, flash > 0 ? 0xFFFFFFFF : 0xFFF2C14E);
        int mx = bx + (int) (game.marker() * bw);
        g.fill(mx - 1, by - 6, mx + 2, by + bh + 6, 0xFFFFFFFF);

        // The work on the anvil glows; each hit leaves a mark.
        int ax = px + panelW / 2 - 40, ay = py + 40;
        g.fill(ax, ay + 18, ax + 80, ay + 26, 0xFF4A4A52);
        g.fill(ax + 10, ay + 8, ax + 70, ay + 18, lerpColour(0xFFA82810, 0xFFFFE08A, 0.4 + 0.6 * Math.max(0, 1 - hits.size() / 10.0)));
        // Strikes so far.
        for (int i = 0; i < AnvilGame.STRIKES; i++) {
            int cx = px + panelW / 2 - AnvilGame.STRIKES * 9 + i * 18 + 4, cy = py + 122;
            int c = i >= hits.size() ? 0xFF3A3150 : switch (hits.get(i)) {
                case PERFECT -> GOOD;
                case GOOD -> WARN;
                case MISS -> BAD;
            };
            g.fill(cx, cy, cx + 10, cy + 10, c);
        }
        g.drawString(font, Component.translatable("screen.relicforge.workshop.streak", game.streak()), px + 20, py + 140, MUTED, false);
        g.drawString(font, Component.translatable("screen.relicforge.workshop.form", Math.round(game.form() * 100) + "%"), px + 20, py + 152, TEXT, false);
        if (!lean.isEmpty()) {
            Component l = open.job() == com.jams.relicforge.core.workshop.JobKind.ARTIFACT.ordinal()
                    ? Component.translatable("artifact.relicforge.kind." + lean) : Component.translatable("workshop.relicforge.family." + lean);
            g.drawString(font, l, px + panelW - 20 - font.width(l), py + 140, EMBER, false);
        }
    }
}
