package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.workshop.WorkpieceNbt;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The Quench Trough: an interrupted quench. Pick a medium; the work hangs in the tongs over the
 * trough. Hold the mouse or Space to dip it, let go to lift it. Under the surface the skin cools
 * fast and runs ahead of the core; lifted, the core's heat soaks back and the gap closes. The top
 * gauge is that gap with the medium's line on it: past the line the work strains, and strain is
 * brittleness. The bar under it is the core falling through the hardening band; the faster it
 * falls, the harder the work sets. It ends when the core leaves the band.
 * rf516 twists: a golden draw (a gold stretch on the gap gauge just under the line; ride the gap in it) or a cold snap
 * (the bath frosts over and bites far harder for three seconds).
 */
public class QuenchScreen extends WorkshopScreen {
    private static final int TROUGH_W = 170, TROUGH_H = 64;
    /** The gap gauge runs from 0 to this. */
    private static final double GAP_SCALE = 0.4;

    private QuenchGame game;
    private Medium medium;
    private final List<Button> mediumButtons = new ArrayList<>();
    private final List<float[]> bubbles = new ArrayList<>(), steam = new ArrayList<>();
    private final Random random = new Random();
    private boolean mouseHeld, spaceHeld;
    /** 0 lifted, 1 under: eases toward where the tongs are. */
    private float depth, lastDepth;
    private double lastStrain;
    private float plungeFlash;

    public QuenchScreen(StageOpenPacket open) {
        super(open);
        panelW = 280;
        panelH = 224;
    }

    @Override
    protected void init() {
        super.init();
        mediumButtons.clear();
        if (game != null) return;
        List<String> ids = open.options();
        int w = 84, gap = 6, x0 = px + (panelW - ids.size() * w - (ids.size() - 1) * gap) / 2;
        for (int i = 0; i < ids.size(); i++) {
            Medium m = Medium.byId(ids.get(i));
            Button b = button(Component.translatable("workshop.relicforge.medium." + m.id()), btn -> start(m), x0 + i * (w + gap), py + 36, w, 18);
            mediumButtons.add(addRenderableWidget(tip(b, Component.translatable("workshop.relicforge.medium." + m.id() + ".desc"))));
        }
    }

    private void start(Medium m) {
        medium = m;
        game = new QuenchGame(m, open.heat(), window, QuenchGame.Trough.of(open.rigOf())).twist(twist, open.seed());
        for (Button b : mediumButtons) removeWidget(b);
        mediumButtons.clear();
        mouseHeld = spaceHeld = false;
        sound(SoundEvents.BUCKET_FILL, 1f, 0.6f);
    }

    @Override
    protected com.jams.relicforge.core.workshop.TwistRun twistRun() {
        return game == null ? null : game.twistRun();
    }

    /** Dips while the mouse or Space is held, lifts when neither is. */
    private void steer() {
        if (game == null || finished() || game.done() || holdGame()) return;
        boolean was = game.dipped();
        game.dip(mouseHeld || spaceHeld);
        if (game.dipped() != was) splash(game.dipped());
    }

    private void splash(boolean in) {
        if (in) {
            sound(SoundEvents.LAVA_EXTINGUISH, 1f + random.nextFloat() * 0.2f, 0.7f);
            sound(SoundEvents.GENERIC_SPLASH, 1.3f, 0.4f);
            plungeFlash = Math.max(plungeFlash, 0.35f);
            for (int i = 0; i < 8; i++) steam.add(new float[]{(random.nextFloat() - 0.5f) * 70, 0, 0, 16 + random.nextInt(12)});
        } else {
            sound(SoundEvents.FIRE_EXTINGUISH, 1.5f, 0.3f);
        }
    }

    private void conclude() {
        sound(SoundEvents.FIRE_EXTINGUISH, 1f, 0.7f);
        hit(0.4f);
        send(false, game.score(), 0, "", List.of(), List.of(), medium.ordinal(), game.toggles(), List.of(),
                Component.translatable("screen.relicforge.workshop.quenched", pct(game.hardness()), pct(game.brittleness())), game.report());
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    @Override
    protected void tickGame() {
        plungeFlash *= 0.8f;
        lastDepth = depth;
        tickFx();
        if (game == null || finished()) return;
        boolean was = game.dipped();
        boolean snapWas = game.coldSnap(), drawWas = game.goldenDraw();
        // The tongs follow the hands from the moment the game starts (input during the wheel waited).
        if (game.ticks() == 0) game.dip(mouseHeld || spaceHeld);
        game.tick();
        // rf516: the bath freezing over, and thawing; the golden draw's chime and its twinkle while the gap rides in it.
        if (game.coldSnap() && !snapWas) {
            sound(SoundEvents.PLAYER_HURT_FREEZE, 1.2f, 0.8f);
            sound(SoundEvents.GLASS_BREAK, 1.6f, 0.4f);
            hit(0.4f);
        }
        if (!game.coldSnap() && snapWas) sound(SoundEvents.POWDER_SNOW_BREAK, 1.2f, 0.6f);
        if (game.goldenDraw() && !drawWas) sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.8f, 1f);
        if (game.goldenDraw() && game.inDraw() && ticks() % 4 == 0) {
            sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f + 0.8f * (float) game.twistRun().toward(), 0.25f);
        }
        // Left hanging too long it drops in on its own.
        if (!was && game.dipped()) splash(true);
        depth += ((game.dipped() ? 1 : 0) - depth) * 0.45f;
        // Strain: the work groans, and the panel jolts with each crack.
        if (game.strain() - lastStrain > 0.004) {
            if (ticks() % 4 == 0) sound(SoundEvents.ANVIL_LAND, 1.8f + random.nextFloat() * 0.2f, 0.15f);
            hit(0.15f);
        }
        lastStrain = game.strain();
        // The hiss (rf191): rises in pitch and loudness as the gap nears the line, so it can be played by ear.
        double near = game.gap() / Math.max(1e-6, game.line());
        if (game.dipped() && near > QuenchGame.EASE * 0.8 && ticks() % 3 == 0) {
            sound(SoundEvents.FIRE_EXTINGUISH, 0.9f + (float) Math.min(1, near) * 0.9f, 0.08f + 0.25f * (float) Math.min(1.2, near));
        }
        if (game.dipped() && ticks() % 5 == 0) sound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.8f + random.nextFloat() * 0.4f, 0.35f);
        else if (!game.dipped() && ticks() % 10 == 0) sound(SoundEvents.FIRE_AMBIENT, 1.6f, 0.15f);
        if (game.done()) conclude();
    }

    /** Bubbles rise from the work while it's under; steam puffs drift up and fade. */
    private void tickFx() {
        bubbles.removeIf(b -> (b[1] -= b[2]) < 0);
        steam.removeIf(s -> --s[3] <= 0);
        for (float[] s : steam) {
            s[1] -= 0.8f;
            s[2] += 0.25f;
        }
        if (game != null && game.dipped() && !finished()) {
            // Boils harder the hotter the skin.
            int n = random.nextFloat() < game.skin() * 1.6 * medium.rate ? 2 : 1;
            for (int i = 0; i < n; i++) {
                bubbles.add(new float[]{(random.nextFloat() - 0.5f) * 56, 26, 0.8f + random.nextFloat() * 1.4f, 1 + random.nextInt(2)});
            }
            if (game.skin() > 0.3 && random.nextFloat() < game.skin() * 0.4) steam.add(new float[]{(random.nextFloat() - 0.5f) * 60, 0, 0, 12});
        }
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (super.clicked(x, y, button)) return true;
        if (button != 0 || game == null) return false;
        mouseHeld = true;
        steer();
        return true;
    }

    @Override
    protected boolean released(double x, double y, int button) {
        if (button == 0 && mouseHeld) {
            mouseHeld = false;
            steer();
        }
        return super.released(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && game != null) {
            spaceHeld = true;
            steer();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            spaceHeld = false;
            steer();
            return true;
        }
        return super.keyReleased(key, scan, mods);
    }

    // --- drawing --------------------------------------------------------------------------------

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float time = ticks() + partialTick;
        int cx = px + panelW / 2, ty = py + 132;
        if (game == null) {
            Component pick = Component.translatable("screen.relicforge.workshop.medium");
            centred(g, pick, cx, py + 24, TEXT);
            drawTrough(g, cx, ty, Medium.WATER, time, 0.35f);
            drawWork(g, cx, ty - 20, 0, open.heat(), time);
            return;
        }
        Component name = Component.translatable("workshop.relicforge.medium." + medium.id());
        text(g, name, px + 20, py + 22, panelW - 40, EMBER);
        drawGap(g, time);
        drawBand(g);
        float d = lastDepth + (depth - lastDepth) * partialTick;
        drawTrough(g, cx, ty, medium, time, 1);
        if (game.coldSnap()) drawFrost(g, cx, ty, time);
        drawWork(g, cx, ty - 20 + 50 * d + (1 - d) * (float) Math.sin(time * 0.2) * 1.2f, 0, game.skin(), time);
        if (d > 0.5f) drawSurface(g, cx, ty, medium, time);
        drawSteam(g, cx, ty);
        drawResult(g);
        if (plungeFlash > 0.05f) {
            int a = (int) (plungeFlash * 140);
            g.fill(px, py, px + panelW, py + panelH, a << 24 | 0xFFFFFF);
        }
    }

    /** The gap between skin and core, with the medium's line (strain past it) and where to dip again. */
    private void drawGap(GuiGraphics g, float time) {
        int bx = px + 20, by = py + 46, bw = panelW - 40, bh = 10;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, FRAME);
        g.fill(bx, by, bx + bw, by + bh, DEEP);
        int line = bx + (int) Math.min(bw, game.line() / GAP_SCALE * bw);
        int ease = bx + (int) Math.min(bw, game.line() * QuenchGame.EASE / GAP_SCALE * bw);
        g.fill(bx, by, ease, by + bh, 0xFF24452F);
        g.fill(ease, by, line, by + bh, 0xFF4A4424);
        g.fill(line, by, bx + bw, by + bh, 0xFF4A2224);
        g.fill(line, by - 4, line + 1, by + bh + 4, 0xFFFFFFFF);
        // rf516: the golden draw, just under the line, its gold border filling as the gap rides in it.
        if (game.goldenDraw()) {
            int d0 = bx + (int) Math.min(bw, game.line() * QuenchGame.DRAW_LOW / GAP_SCALE * bw);
            boolean in = game.inDraw();
            g.fill(d0, by - 3, line, by - 1, in ? 0xFFFFFFFF : GOLD);
            g.fill(d0, by + bh + 1, line, by + bh + 3, GOLD);
            g.fill(d0, by, line, by + bh, in ? 0xA0FFD86B : 0x60FFD86B);
            int fill = (int) Math.round((line - d0) * game.twistRun().toward());
            g.fill(d0, by + bh + 1, d0 + fill, by + bh + 3, 0xFFFFFFFF);
        }
        double gap = Math.max(0, game.gap());
        boolean over = gap > game.line();
        int fill = bx + (int) Math.min(bw, gap / GAP_SCALE * bw);
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.9);
        g.fill(bx, by + 2, fill, by + bh - 2, over ? lerpColour(BAD, 0xFFFFFFFF, pulse * 0.4) : gap > game.line() * QuenchGame.EASE ? WARN : GOOD);
        // The state on the right gets the room it needs (up to half), the caption the rest.
        Component state = Component.translatable(over ? "screen.relicforge.workshop.quench.straining"
                : game.dipped() ? "screen.relicforge.workshop.quench.under" : "screen.relicforge.workshop.quench.lifted");
        int sw = Math.min(bw / 2, font.width(state));
        text(g, state, bx + bw - sw, by - 11, sw, over ? BAD : game.dipped() ? 0xFF5FD4E0 : EMBER);
        text(g, Component.translatable("screen.relicforge.workshop.quench.gap"), bx, by - 11, bw - sw - 6, MUTED);
    }

    /** The core falling through the hardening band, hot on the left; the skin rides ahead of it. */
    private void drawBand(GuiGraphics g) {
        int bx = px + 20, by = py + 72, bw = panelW - 40, bh = 8;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, FRAME);
        for (int i = 0; i < bw; i++) {
            double t = 1 - i / (double) bw;
            g.fill(bx + i, by, bx + i + 1, by + bh, lerpColour(0xFF2A1410, 0xFFFFE8B0, t));
        }
        int top = bx + (int) ((1 - QuenchGame.BAND_TOP) * bw), bottom = bx + (int) ((1 - QuenchGame.BAND_BOTTOM) * bw);
        g.fill(top, by - 4, bottom, by - 2, 0xFF5FD4E0);
        g.fill(bottom, by - 5, bottom + 1, by + bh + 2, 0xFFFFFFFF);
        int skin = bx + (int) ((1 - Math.max(0, game.skin())) * bw), core = bx + (int) ((1 - game.core()) * bw);
        g.fill(skin - 1, by + 1, skin + 1, by + bh - 1, 0xFF6FA8E0);
        g.fill(core - 2, by - 3, core + 3, by + bh + 3, 0xFF101018);
        g.fill(core - 1, by - 2, core + 2, by + bh + 2, EMBER);
        text(g, Component.translatable("screen.relicforge.workshop.quench.band"), bx, by + bh + 4, bw, MUTED);
    }

    /** Hardness so far, and the strain it has taken. */
    private void drawResult(GuiGraphics g) {
        int y = py + panelH - 12, w = (panelW - 50) / 2;
        meter(g, px + 20, y, w, game.hardness(), 0xFF5FD4E0,
                Component.translatable("screen.relicforge.workshop.quench.hardness", pct(game.hardness())));
        double b = game.brittleness();
        meter(g, px + 30 + w, y, w, b, b >= 0.5 ? BAD : b >= 0.25 ? WARN : GOOD,
                Component.translatable("screen.relicforge.workshop.quench.strain", pct(b)));
    }

    private static int liquid(Medium m) {
        return switch (m) {
            case WATER -> 0xFF2A5AA0;
            case OIL -> 0xFF5A4818;
            case ESSENCE -> 0xFF6A3AA0;
        };
    }

    /** The trough: banded planks, the liquid with a moving sheen. */
    private void drawTrough(GuiGraphics g, int cx, int ty, Medium m, float time, float alpha) {
        int x0 = cx - TROUGH_W / 2, x1 = cx + TROUGH_W / 2, y1 = ty + TROUGH_H;
        g.fill(x0 + 6, y1, x1 + 6, y1 + 5, 0x60000000);
        g.fill(x0, ty, x1, y1, 0xFF6B4A2B);
        g.fill(x0, ty, x1, ty + 2, 0xFF8A6238);
        for (int x = x0 + 18; x < x1 - 4; x += 22) g.fill(x, ty + 2, x + 1, y1, 0xFF5A3D22);
        g.fill(x0 - 2, ty + 12, x1 + 2, ty + 16, 0xFF8C8C96);
        g.fill(x0 - 2, y1 - 14, x1 + 2, y1 - 10, 0xFF8C8C96);
        int liq = liquid(m);
        int top = ty + 6;
        g.fill(x0 + 6, top, x1 - 6, y1 - 6, liq);
        g.fill(x0 + 6, y1 - 20, x1 - 6, y1 - 6, lerpColour(liq, 0xFF000000, 0.35));
        int sheen = (int) ((time * 1.5f) % (TROUGH_W + 40)) - 20;
        if (sheen > 6 && sheen < TROUGH_W - 26) g.fill(x0 + sheen, top + 2, x0 + sheen + 14, top + 3, 0x50FFFFFF);
        // Expandable stations: a bath still warm from the last quench runs murky and steams.
        int warm = QuenchGame.Trough.of(open.rigOf()).warmth();
        if (warm > 0) {
            g.fill(x0 + 6, top, x1 - 6, y1 - 6, (int) (warm * 9) << 24 | 0x8A5A3A);
            for (int i = 0; i < warm + 2; i++) {
                int sx = x0 + 10 + (int) ((i * 37 + time * 0.7f) % (TROUGH_W - 20));
                int sy = top - 3 - (int) ((time * 0.4f + i * 5) % 10);
                g.fill(sx, sy, sx + 2, sy + 1, 0x50E8E8F0);
            }
        }
        if (alpha < 1) g.fill(x0 + 6, top, x1 - 6, y1 - 6, (int) ((1 - alpha) * 160) << 24 | 0x1E1A26);
    }

    /** The surface line drawn over a plunged work, with bubbles rising to it. */
    private void drawSurface(GuiGraphics g, int cx, int ty, Medium m, float time) {
        int x0 = cx - TROUGH_W / 2 + 6, x1 = cx + TROUGH_W / 2 - 6, top = ty + 6;
        int liq = liquid(m);
        g.fill(x0, top + 1, x1, ty + TROUGH_H - 6, (0x70 << 24) | (liq & 0xFFFFFF));
        for (int x = x0; x < x1; x += 2) {
            int dy = (int) Math.round(Math.sin(x * 0.25 + time * 0.5) * 1.2 * (1 + (game.dipped() ? 1 : 0)));
            g.fill(x, top + dy, x + 2, top + dy + 1, lerpColour(liq, 0xFFFFFFFF, 0.55));
        }
        for (float[] b : bubbles) {
            int bx = cx + (int) b[0], by = top + (int) b[1];
            int s = (int) b[3];
            g.fill(bx - s, by - s, bx + s + 1, by + s + 1, 0xA0E8F4FF);
        }
    }

    /** The billet in the tongs, glowing with its heat, turned {@code degrees}. */
    private void drawWork(GuiGraphics g, int cx, float cy, float degrees, double heat, float time) {
        int colour = 0xFF000000 | WorkpieceNbt.heatColor(heat);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        if (heat > 0.25) {
            int glow = (int) (60 + 80 * heat + 30 * Math.sin(time * 0.4));
            g.fill(-34, -8, 34, 8, Math.max(0, Math.min(255, glow)) / 3 << 24 | (colour & 0xFFFFFF));
        }
        g.fill(-28, -4, 28, 4, colour);
        g.fill(-28, -4, 28, -3, lerpColour(colour, 0xFFFFFFFF, 0.4));
        // Temper colours (rf191): as the core falls through the hardening band, its bright face runs straw to bronze
        // to purple to blue, in from the ends.
        if (game != null && game.core() <= QuenchGame.BAND_TOP) {
            double t = Math.max(0, Math.min(1, (QuenchGame.BAND_TOP - game.core()) / (QuenchGame.BAND_TOP - QuenchGame.BAND_BOTTOM)));
            int temper = t < 0.33 ? lerpColour(0xFFE8D27A, 0xFFB8783A, t / 0.33) : t < 0.66 ? lerpColour(0xFFB8783A, 0xFF7A4AA8, (t - 0.33) / 0.33)
                    : lerpColour(0xFF7A4AA8, 0xFF3A6AC8, (t - 0.66) / 0.34);
            int reach = (int) Math.round(6 + 22 * t);
            g.fill(-28, -3, -28 + reach, 0, temper);
            g.fill(28 - reach, -3, 28, 0, temper);
        }
        g.fill(-28, 3, 28, 4, lerpColour(colour, 0xFF000000, 0.4));
        // The tongs: jaws on the billet, reins up out of the panel.
        g.fill(-4, -7, 4, -4, 0xFF4A4A52);
        g.fill(-3, -24, -1, -7, 0xFF3A3A42);
        g.fill(1, -24, 3, -7, 0xFF3A3A42);
        g.pose().popPose();
        if (heat > 0.4 && game != null && !game.dipped()) {
            for (int i = 0; i < 4; i++) {
                float ph = (time * 0.7f + i * 9) % 30;
                int x = cx - 18 + i * 12 + (int) (Math.sin(time * 0.3 + i) * 2);
                g.fill(x, (int) (cy - 8 - ph), x + 1, (int) (cy - 4 - ph), (int) (120 * (1 - ph / 30)) << 24 | 0xFFE0B0);
            }
        }
    }

    /** rf516: a cold snap: the bath goes icy pale, with frost creeping in from the trough's sides. */
    private void drawFrost(GuiGraphics g, int cx, int ty, float time) {
        int x0 = cx - TROUGH_W / 2 + 6, x1 = cx + TROUGH_W / 2 - 6, top = ty + 6, bottom = ty + TROUGH_H - 6;
        g.fill(x0, top, x1, bottom, 0x70BFE8FF);
        Random r = new Random(516);
        for (int i = 0; i < 40; i++) {
            boolean left = i % 2 == 0;
            int reach = 4 + r.nextInt(18);
            int y = top + r.nextInt(Math.max(1, bottom - top));
            int x = left ? x0 + r.nextInt(reach) : x1 - r.nextInt(reach);
            g.fill(x, y, x + 2, y + 1, (int) (180 + 60 * Math.sin(time * 0.3 + i)) << 24 | 0xF0FAFF);
        }
        text(g, Component.translatable("screen.relicforge.workshop.cold_snap"), x0 + 4, top + 2, x1 - x0 - 8, 0xFFDDF4FF);
    }

    private void drawSteam(GuiGraphics g, int cx, int ty) {
        for (float[] s : steam) {
            int a = (int) Math.min(150, s[3] * 8);
            int r = 3 + (int) s[2];
            int x = cx + (int) s[0], y = ty + 4 + (int) s[1];
            g.fill(x - r, y - r, x + r, y + r, a << 24 | 0xD8DCE4);
        }
    }

    @Override
    public void removed() {
        mouseHeld = spaceHeld = false;
        super.removed();
    }
}
