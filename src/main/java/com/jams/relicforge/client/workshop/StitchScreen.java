package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.StitchGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * rf753 (forging rework step 3): the Stitching Frame ({@link StitchGame}). Pick what to sew, then for each awl hole: Space
 * on the frame's tick drives the needle through, and holding the mouse draws the thread taut, let go when it's snug.
 * Slack loops sag; overdrawn thread puckers the cloth.
 */
public class StitchScreen extends WorkshopScreen {
    private final int level;
    private final List<FittingSlot> slots = new ArrayList<>();
    private final List<Button> pickButtons = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private StitchGame game;
    private FittingSlot slot;
    private int t, pullFrom = -1, flash;
    private boolean lastGood;

    public StitchScreen(StageOpenPacket open) {
        super(open);
        List<String> o = open.options();
        int lvl = 1;
        try {
            lvl = Integer.parseInt(o.get(2));
        } catch (RuntimeException ignored) {
        }
        level = lvl;
        for (int i = 4; i < o.size(); i++) {
            FittingSlot s = FittingSlot.byId(o.get(i));
            if (s != null) slots.add(s);
        }
        panelH = 210;
    }

    @Override
    protected void init() {
        super.init();
        pickButtons.clear();
        for (int i = 0; i < slots.size(); i++) {
            FittingSlot s = slots.get(i);
            Button b = button(Component.translatable("fitting.relicforge.slot." + s.id()), btn -> pick(s), px + 20 + i * 76, py + 60, 70, 16);
            b.visible = game == null;
            pickButtons.add(addRenderableWidget(b));
        }
    }

    private void pick(FittingSlot s) {
        if (game != null) return;
        slot = s;
        game = new StitchGame(level, window);
        for (Button b : pickButtons) b.visible = false;
        sound(SoundEvents.WOOL_PLACE, 1f, 0.6f);
    }

    @Override
    protected Component hint() {
        return Component.translatable(game == null ? "screen.relicforge.workshop.hint.lathe.pick" : "screen.relicforge.workshop.hint.stitch");
    }

    @Override
    protected void tickGame() {
        if (game == null || finished()) return;
        t++;
        if (flash > 0) flash--;
        if (Math.floorMod(t, StitchGame.BEAT) == 0) sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f, 0.45f);
        if (pullFrom >= 0 && t - pullFrom > StitchGame.PULL * 3 / 2) release();
        if (game.done() || t > StitchGame.MAX_TICKS) finish();
    }

    private void drive() {
        if (game == null || finished() || game.driven() || game.done()) return;
        boolean good = game.drive(t);
        log.add("N," + t);
        lastGood = good;
        flash = 6;
        sound(good ? SoundEvents.ARMOR_EQUIP_LEATHER : SoundEvents.CHAIN_HIT, good ? 1.4f : 0.7f, 0.5f);
        if (!good) hit(0.3f);
    }

    private void release() {
        if (pullFrom < 0 || game == null) return;
        int held = t - pullFrom;
        pullFrom = -1;
        double tension = game.pull(held);
        log.add("P," + held);
        sound(SoundEvents.WOOL_HIT, (float) (0.8 + tension * 0.6), 0.5f);
        if (game.done()) finish();
    }

    private void finish() {
        if (finished() || game == null) return;
        send(false, game.score(), 0, slot.id(), List.of(), List.of(), 0, List.of(), StitchGame.lines(log), Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("fitting.relicforge.slot." + slot.id()), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected void sendSkip() {
        FittingSlot s = slot != null ? slot : slots.isEmpty() ? FittingSlot.WRAP : slots.get(0);
        com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.StageResultPacket(open.pos(), open.stage(),
                open.offhand(), true, false, 0, 0, s.id(), List.of(), List.of(), 0, List.of(), List.of()));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            drive();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected boolean clicked(double mx, double my, int button) {
        if (super.clicked(mx, my, button)) return true;
        if (button != 0 || game == null || finished() || !game.driven() || pullFrom >= 0) return false;
        pullFrom = t;
        return true;
    }

    @Override
    protected boolean released(double mx, double my, int button) {
        if (button == 0) release();
        return super.released(mx, my, button);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (game == null) {
            centred(g, Component.translatable("screen.relicforge.lathe.pick"), px + panelW / 2, py + 40, TEXT);
            return;
        }
        // The frame and the stretched hide.
        int fx = px + 24, fy = py + 40, fw = panelW - 48, fh = 100;
        g.fill(fx - 6, fy - 6, fx + fw + 6, fy + fh + 6, 0xFF5A4028);
        g.fill(fx, fy, fx + fw, fy + fh, 0xFF8A5A34);
        int sy = fy + fh / 2;
        double gap = fw / (double) (StitchGame.HOLES + 1);
        for (int i = 0; i < StitchGame.HOLES; i++) {
            int hx = fx + (int) Math.round((i + 1) * gap);
            g.fill(hx - 1, sy - 1, hx + 2, sy + 2, 0xFF2A1A10);
            if (i < game.hole()) {
                // A sewn stitch: straight when on the beat, crooked off it; sagging when slack, puckered when overdrawn.
                int nx = fx + (int) Math.round((i + 2) * gap);
                int skew = game.spacing(i) < 1 ? 4 : 0;
                int sag = game.tension(i) < 0.6 ? 5 : 0;
                line(g, hx, sy + skew, nx, sy - skew + sag, 0xFFE8E0C8, 1);
            }
        }
        // The needle at the next hole; the thread drawn up while pulling.
        if (!game.done()) {
            int hx = fx + (int) Math.round((game.hole() + 1) * gap);
            int c = flash > 0 ? (lastGood ? GOLD : BAD) : 0xFFD0D4DC;
            g.fill(hx, sy - 22, hx + 1, sy - (game.driven() ? 0 : 6), c);
            if (pullFrom >= 0) {
                double tension = Math.min(1.5, (t - pullFrom + partialTick) / StitchGame.PULL);
                line(g, hx, sy, hx + 30, sy - 40 * tension, 0xFFE8E0C8, 1);
            }
        }
        // The frame's tick: a peg that lights on the beat.
        boolean onTick = game.onBeat(t);
        g.fill(px + panelW - 22, py + 24, px + panelW - 14, py + 32, onTick ? GOLD : 0xFF6A5030);
        meter(g, px + 20, py + 186, 100, game.hole() / (double) StitchGame.HOLES, GOOD, Component.translatable("screen.relicforge.stitch.seam"));
    }
}
