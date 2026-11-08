package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.AnvilGame;
import com.jams.relicforge.core.workshop.Blueprints;
import com.jams.relicforge.item.BlueprintItem;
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
 * to), then strike as the marker crosses the glowing mark: light (left click or Space) on a gold
 * mark, heavy (right click or H) on a red one (rf191). Eight strikes; each one quickens the
 * marker, and three perfect strikes in a row set the anvil ringing. The work on the face takes
 * the pattern's shape a strike at a time. An artifact pattern the smith carries a blueprint for
 * asks a second question first: which drawn-up base, or leave it to chance.
 * rf516 twists: the golden strike (its pip gold from the start; land its narrow white heart) or double time (three
 * striped pips: the marker races with a trail).
 */
public class AnvilScreen extends WorkshopScreen {
    private final AnvilGame game;
    private final List<AnvilGame.Hit> hits = new ArrayList<>();
    private String lean = "";
    private boolean choosing;
    /** The kind picked while its blueprints are on offer, else null. */
    private String kindPicked;
    private final List<Button> patternButtons = new ArrayList<>();
    private double lastTime = -1;
    private int flash, wrongFlash, ringing;
    private boolean lastHeavy;
    private double lastMarker;
    private boolean wasDouble, wasGolden;
    private final AnvilArt art = new AnvilArt();
    /** The blueprint's ink, on the patterns it can lead. */
    private static final int BLUEPRINT = 0x8CC4F0;

    public AnvilScreen(StageOpenPacket open) {
        super(open);
        game = new AnvilGame(window, open.seed()).twist(twist);
        choosing = !open.options().isEmpty();
    }

    @Override
    protected void init() {
        super.init();
        patternButtons.clear();
        if (choosing) addPatternButtons();
    }

    /** The pattern buttons: the kinds or families, or once a kind with blueprints is picked, its blueprints and chance. */
    private void addPatternButtons() {
        com.jams.relicforge.core.workshop.JobKind job = job();
        boolean relic = job.relic();
        List<String> opts = new ArrayList<>();
        if (kindPicked != null) {
            opts.addAll(blueprints(kindPicked));
            opts.add(kindPicked);
        } else {
            for (String o : open.options()) if (Blueprints.base(o).isEmpty()) opts.add(o);
        }
        if (relic) opts.add("");
        // Three wide while they fit; the full armoury (iron makes 22 kinds) packs four to a row.
        int cols = opts.size() > 15 ? 4 : 3, bw = cols == 4 ? 58 : 76, bh = 16, gap = cols == 4 ? 2 : 4;
        for (int i = 0; i < opts.size(); i++) {
            String id = opts.get(i);
            Component label = id.isEmpty() ? Component.translatable("workshop.relicforge.family.none")
                    : kindPicked != null ? (Blueprints.base(id).isEmpty() ? Component.translatable("screen.relicforge.workshop.by_chance")
                    : BlueprintItem.baseName(Blueprints.base(id))) : Component.translatable(job.patternKey(id));
            // Blueprint ink: a kind the smith carries a blueprint for, and the blueprints themselves.
            if (!Blueprints.base(id).isEmpty() || kindPicked == null && !blueprints(id).isEmpty()) {
                label = label.copy().withStyle(st -> st.withColor(BLUEPRINT));
            }
            int bx = px + 10 + (i % cols) * (bw + gap), by = py + 40 + (i / cols) * (bh + gap);
            Button b = button(label, btn -> choose(id), bx, by, bw, bh);
            patternButtons.add(addRenderableWidget(b));
        }
    }

    /** The kind of work on the anvil. */
    private com.jams.relicforge.core.workshop.JobKind job() {
        int j = open.job();
        var kinds = com.jams.relicforge.core.workshop.JobKind.values();
        return j >= 0 && j < kinds.length ? kinds[j] : com.jams.relicforge.core.workshop.JobKind.ARTIFACT;
    }

    /** The blueprint options the anvil offered for an artifact kind. */
    private List<String> blueprints(String kind) {
        List<String> out = new ArrayList<>();
        if (job().relic()) return out;
        for (String o : open.options()) if (!Blueprints.base(o).isEmpty() && Blueprints.kind(o).equals(kind)) out.add(o);
        return out;
    }

    private void choose(String id) {
        if (kindPicked == null && !blueprints(id).isEmpty()) {
            kindPicked = id;
            for (Button b : patternButtons) removeWidget(b);
            patternButtons.clear();
            sound(SoundEvents.BOOK_PAGE_TURN, 1f, 0.6f);
            addPatternButtons();
            return;
        }
        lean = id;
        choosing = false;
        for (Button b : patternButtons) removeWidget(b);
        patternButtons.clear();
        sound(SoundEvents.ANVIL_PLACE, 1.2f, 0.4f);
    }

    private double now(float partialTick) {
        return ticks() + partialTick;
    }

    @Override
    protected com.jams.relicforge.core.workshop.TwistRun twistRun() {
        return game.twistRun();
    }

    private void strike(boolean heavy) {
        if (choosing || finished() || game.done() || holdGame()) return;
        boolean wrong = heavy != game.heavy();
        lastHeavy = heavy;
        record(game.strike(heavy));
        if (wrong && !hits.isEmpty() && hits.get(hits.size() - 1) != AnvilGame.Hit.MISS) {
            sound(SoundEvents.CHAIN_HIT, 0.7f, 0.6f);
            wrongFlash = 10;
        }
    }

    private void record(AnvilGame.Hit h) {
        if (h == null) return;
        hits.add(h);
        switch (h) {
            case PERFECT -> {
                art.strike(lastHeavy ? 1.3f : 1f);
                sound(SoundEvents.ANVIL_USE, lastHeavy ? 1.1f : 1.5f, 0.6f);
                // The anvil rings from the third perfect strike in a row, higher each time.
                if (game.perfectRun() >= 3) {
                    ringing = 30;
                    sound(SoundEvents.BELL_BLOCK, 1.2f + 0.1f * Math.min(5, game.perfectRun() - 3), 0.5f);
                }
                hit(0.9f);
                flash = 6;
                fx(ForgeFxPacket.Kind.STRIKE_PERFECT);
            }
            case GOOD -> {
                art.strike(0.55f);
                sound(SoundEvents.ANVIL_LAND, 1.7f, 0.4f);
                hit(0.5f);
                fx(ForgeFxPacket.Kind.STRIKE_GOOD);
            }
            case MISS -> {
                art.strike(0.15f);
                sound(SoundEvents.ANVIL_PLACE, 0.6f, 0.3f);
                hit(0.2f);
                fx(ForgeFxPacket.Kind.STRIKE_MISS);
            }
        }
        if (game.done()) {
            send(false, game.form(), 0, lean, List.of(), List.of(), 0, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("workshop.relicforge.measure.shape"), Math.round(game.form() * 100) + "%"), game.report());
        }
    }

    @Override
    protected void tickGame() {
        // rf516: double time starts with a drum roll; the golden strike's turn with a glint.
        boolean dbl = game.doubleTime(), gold = game.golden();
        if (dbl && !wasDouble && !choosing) sound(SoundEvents.NOTE_BLOCK_SNARE.value(), 1.4f, 0.8f);
        if (gold && !wasGolden && !choosing) sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.9f, 1f);
        wasDouble = dbl;
        wasGolden = gold;
        if (flash > 0) flash--;
        if (wrongFlash > 0) wrongFlash--;
        if (ringing > 0) ringing--;
        art.tick();
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if ((button == 0 || button == 1) && !choosing) {
            strike(button == 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_H) && !choosing) {
            strike(key == GLFW.GLFW_KEY_H);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (choosing) {
            g.drawString(font, Component.translatable(job().relic() ? "screen.relicforge.workshop.lean"
                            : kindPicked != null ? "screen.relicforge.workshop.blueprint" : "screen.relicforge.workshop.pattern"),
                    px + 10, py + 26, TEXT, false);
            art.draw(g, px + panelW / 2 - AnvilArt.W, py + panelH - 34, 2, ticks() + partialTick, -1, false);
            return;
        }
        // Advance the clock every frame so the marker moves smoothly.
        double t = now(partialTick);
        if (lastTime >= 0 && !finished() && !holdGame() && Minecraft.getInstance().player != null) record(game.advance(Math.max(0, t - lastTime)));
        lastTime = t;

        // The anvil, struck with each hit; the work glows on its face, cooling as the strikes add up.
        double glow = Math.max(0.3, open.heat() - hits.size() * 0.04);
        art.draw(g, px + panelW / 2 - AnvilArt.W, py + 66, 2, (float) t, com.jams.relicforge.workshop.WorkpieceNbt.heatColor(glow), true);

        int bx = px + 20, by = py + 104, bw = panelW - 40, bh = 18;
        g.fill(bx - 2, by - 2, bx + bw + 2, by + bh + 2, FRAME);
        g.fill(bx, by, bx + bw, by + bh, WELL);
        double w = game.window;
        int m0 = bx + (int) ((game.mark() - w) * bw), m1 = bx + (int) ((game.mark() + w) * bw);
        int p0 = bx + (int) ((game.mark() - w / 3) * bw), p1 = bx + (int) ((game.mark() + w / 3) * bw);
        boolean heavy = game.heavy();
        g.fill(Math.max(bx, m0), by, Math.min(bx + bw, m1), by + bh, heavy ? 0xA0A03A24 : 0xA0B07A2E);
        g.fill(Math.max(bx, p0), by, Math.min(bx + bw, p1), by + bh, flash > 0 ? 0xFFFFFFFF : heavy ? 0xFFE0522E : 0xFFF2C14E);
        // rf516: the golden strike's heart (half the perfect zone), glinting; double time's racing frame.
        if (game.golden()) {
            int g0 = bx + (int) ((game.mark() - w / 6) * bw), g1 = bx + (int) ((game.mark() + w / 6) * bw);
            g.fill(Math.max(bx, g0), by - 3, Math.min(bx + bw, Math.max(g0 + 1, g1)), by + bh + 3, (ticks() / 3) % 2 == 0 ? 0xFFFFFFFF : GOLD);
            for (int i = 0; i < 4; i++) {
                int sx = g0 - 6 + (int) (Math.random() * (g1 - g0 + 12)), sy = by - 6 + (int) (Math.random() * (bh + 12));
                g.fill(sx, sy, sx + 1, sy + 1, 0xFFFFF4B0);
            }
        }
        if (game.doubleTime() && (ticks() / 2) % 2 == 0) {
            g.fill(bx - 2, by - 2, bx + bw + 2, by - 1, HAZARD);
            g.fill(bx - 2, by + bh + 1, bx + bw + 2, by + bh + 2, HAZARD);
        }
        // The hammer the mark calls for, over it.
        int hx = bx + (int) (game.mark() * bw);
        hammerIcon(g, hx, by - 10, heavy);
        if (ringing > 0) {
            int a = ringing * 6;
            g.fill(bx - 2, by - 2, bx + bw + 2, by, a << 24 | 0xFFF2C8);
            g.fill(bx - 2, by + bh, bx + bw + 2, by + bh + 2, a << 24 | 0xFFF2C8);
        }
        if (wrongFlash > 0) centred(g, Component.translatable("screen.relicforge.workshop.wrong_hammer"), px + panelW / 2, by + bh + 4, BAD);
        int mx = bx + (int) (game.marker() * bw);
        if (game.doubleTime()) {
            // A trail behind the racing marker.
            for (int k = 1; k <= 4; k++) {
                double back = game.marker() - k * 0.012 * (lastMarker < game.marker() ? 1 : -1);
                int tx = bx + (int) (Math.max(0, Math.min(1, back)) * bw);
                g.fill(tx, by - 3, tx + 1, by + bh + 3, (0x90 - k * 0x20) << 24 | 0xFFC090);
            }
        }
        lastMarker = game.marker();
        g.fill(mx - 1, by - 6, mx + 2, by + bh + 6, 0xFFFFFFFF);

        drawWork(g, px + panelW - 64, py + 40);

        // Strikes so far.
        for (int i = 0; i < AnvilGame.STRIKES; i++) {
            int cx = px + panelW / 2 - AnvilGame.STRIKES * 9 + i * 18 + 4, cy = py + 134;
            int c = i >= hits.size() ? TRACK : switch (hits.get(i)) {
                case PERFECT -> GOOD;
                case GOOD -> WARN;
                case MISS -> BAD;
            };
            // rf516: the twist's strikes are marked from the start, like spaces on a board.
            if (game.twisted(i)) {
                int tc = colour(twist);
                g.fill(cx - 2, cy - 2, cx + 12, cy + 12, tc);
                if (twist == com.jams.relicforge.core.workshop.Twist.DOUBLE_TIME) {
                    for (int k = 0; k < 14; k += 4) g.fill(cx - 2 + k, cy + 12, cx + k, cy + 14, tc);
                }
            }
            g.fill(cx, cy, cx + 10, cy + 10, c);
        }
        g.drawString(font, Component.translatable(game.perfectRun() >= 3 ? "screen.relicforge.workshop.ringing" : "screen.relicforge.workshop.streak",
                game.streak()), px + 20, py + 152, game.perfectRun() >= 3 ? 0xFFFFE8A0 : MUTED, false);
        g.drawString(font, Component.translatable("screen.relicforge.workshop.form", Math.round(game.form() * 100) + "%"), px + 20, py + 164, TEXT, false);
        if (!lean.isEmpty()) {
            Component kind = Component.translatable(job().patternKey(Blueprints.kind(lean)));
            Component l = Blueprints.base(lean).isEmpty() ? kind
                    : Component.translatable("tooltip.relicforge.workpiece.drawn", kind, BlueprintItem.baseName(Blueprints.base(lean)));
            g.drawString(font, l, px + panelW - 20 - font.width(l), py + 152, EMBER, false);
        }
    }

    /** A small hammer: a light one, or a heavy one with a broad red head. */
    private static void hammerIcon(GuiGraphics g, int x, int y, boolean heavy) {
        g.fill(x, y, x + 1, y + 7, 0xFF8A6238);
        if (heavy) g.fill(x - 4, y - 3, x + 5, y + 1, 0xFFE0522E);
        else g.fill(x - 2, y - 2, x + 3, y, 0xFFF2C14E);
    }

    /**
     * The work as it takes shape: a lump that draws out towards a long, tapered bar strike by strike (good strikes
     * draw it further; misses leave it lumpy), glowing with its heat.
     */
    private void drawWork(GuiGraphics g, int cx, int cy) {
        double shaped = 0, lumps = 0;
        for (AnvilGame.Hit h : hits) {
            shaped += h == AnvilGame.Hit.PERFECT ? 1 : h == AnvilGame.Hit.GOOD ? 0.6 : 0.1;
            if (h == AnvilGame.Hit.MISS) lumps++;
        }
        double f = shaped / AnvilGame.STRIKES;
        int len = (int) Math.round(14 + 34 * f), thick = (int) Math.round(10 - 6 * f);
        double glow = Math.max(0.3, open.heat() - hits.size() * 0.04);
        int colour = 0xFF000000 | com.jams.relicforge.workshop.WorkpieceNbt.heatColor(glow);
        g.fill(cx - 30, cy - 14, cx + 30, cy + 14, 0x50000000);
        for (int x = -len / 2; x <= len / 2; x++) {
            double t = (x + len / 2.0) / Math.max(1, len);
            // Tapers to a point on the right as it's drawn out; a missed strike leaves a bulge.
            int h = (int) Math.max(1, Math.round(thick * (1 - f * 0.7 * Math.max(0, t - 0.4) / 0.6)));
            if (lumps > 0 && Math.abs(Math.sin(t * Math.PI * (1 + lumps))) > 0.85) h += 2;
            g.fill(cx + x, cy - h / 2, cx + x + 1, cy - h / 2 + h, colour);
            g.fill(cx + x, cy - h / 2, cx + x + 1, cy - h / 2 + 1, lerpColour(colour, 0xFFFFFFFF, 0.4));
        }
    }

    @Override
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return com.jams.relicforge.core.workshop.bench.Surfaces.Kind.STONE;
    }
}
