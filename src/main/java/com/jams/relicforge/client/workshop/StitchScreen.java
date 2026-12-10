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
 * Instrument family. rf753 (forging rework step 3): the Stitching Frame ({@link StitchGame}). Pick what to sew, then for each awl hole: Space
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
    /** Assemblies step 2: what the station was asked to make, sent back as the result's lean ("" for a plain fitting). */
    private String make = "";
    private int t;
    /** rf799: the thread in the hand. After a drive the mouse, still held, drags the thread out from where it took hold:
     * how far it's drawn is how tight the stitch sets when it's let go. The thread gives a little (a spring), so a
     * snatched pull overshoots. */
    private boolean pulling;
    private double grabX, grabY, mouseX, mouseY, pull, pullVel;
    /** Drawn this far (in pixels) the thread is at the game's full pull ({@link StitchGame#PULL} ticks of the old hold). */
    private static final double PULL_PX = 60;
    private final com.jams.relicforge.core.workshop.view.StitchView view = new com.jams.relicforge.core.workshop.view.StitchView(open.seed());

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
            // Assemblies step 2: the station was asked to make one thing (a shaped fitting or a component); it plays the
            // game of the fitting nearest its size.
            com.jams.relicforge.core.assembly.Makes m = o.get(i).contains(":") ? com.jams.relicforge.core.assembly.Makes.decode(o.get(i)) : null;
            if (m != null && m.game() != null) {
                make = o.get(i);
                slots.clear();
                slots.add(m.game());
                break;
            }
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
        if (!make.isEmpty() && game == null && !slots.isEmpty()) pick(slots.get(0));
    }

    /** What the result says was made: the component, or the fitting's slot. */
    private Component madeName() {
        com.jams.relicforge.core.assembly.Makes m = make.isEmpty() ? null : com.jams.relicforge.core.assembly.Makes.decode(make);
        if (m != null && m.isPart()) return Component.translatable("assembly.relicforge.variant." + m.what() + "." + m.shape());
        return Component.translatable("fitting.relicforge.slot." + slot.id());
    }

    private void pick(FittingSlot s) {
        if (game != null) return;
        slot = s;
        game = new StitchGame(StitchGame.Frame.of(open.rigOf(), level), window);
        for (Button b : pickButtons) b.visible = false;
        sound(SoundEvents.WOOL_PLACE, 1f, 0.6f);
    }

    @Override
    protected Component hint() {
        if (game == null) return Component.translatable("screen.relicforge.workshop.hint.lathe.pick");
        net.minecraft.network.chat.MutableComponent h = Component.translatable("screen.relicforge.workshop.hint.stitch").copy();
        if (game.frame.spools() > 0 && game.hole() == 0) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.stitch.thread"));
        return h;
    }

    @Override
    protected void tickGame() {
        if (game == null || finished()) return;
        t++;
        view.tick(scene());
        if (Math.floorMod(t, StitchGame.BEAT) == 0) sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f, 0.45f);
        if (pulling) {
            double want = Math.min(1.5, Math.hypot(mouseX - grabX, mouseY - grabY) / PULL_PX);
            pullVel += (want - pull) * 0.35 - pullVel * 0.45;
            pull = Math.max(0, Math.min(1.5, pull + pullVel));
            if (Math.abs(pullVel) > 0.02 && t % 3 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("thread"), 0.9f + (float) pull * 0.7f, 0.2f);
        }
        if (game.done() || t > StitchGame.MAX_TICKS) finish();
    }

    private void drive() {
        if (game == null || finished() || game.driven() || game.done()) return;
        boolean good = game.drive(t);
        log.add("N," + t);
        fx(com.jams.relicforge.network.ForgeFxPacket.Kind.STITCH); // plan 01 phase B: the needle and the loom's beater come down with it
        int[] h = com.jams.relicforge.core.workshop.view.StitchView.hide(scene());
        double gap = h[2] / (double) (game.holes() + 1);
        view.drove(good, h[0] + (game.hole() + 1) * gap, h[1] + h[3] / 2.0);
        sound(good ? SoundEvents.ARMOR_EQUIP_LEATHER : SoundEvents.CHAIN_HIT, good ? 1.4f : 0.7f, 0.5f);
        if (!good) hit(0.3f);
    }

    private void release() {
        if (!pulling || game == null) return;
        int held = (int) Math.round(pull * StitchGame.PULL);
        pulling = false;
        pull = pullVel = 0;
        double tension = game.pull(held);
        log.add("P," + held);
        fx(com.jams.relicforge.network.ForgeFxPacket.Kind.STITCH);
        view.pulled(tension);
        sound(com.jams.relicforge.registry.ModSounds.forge("stitch"), (float) (0.8 + tension * 0.6), 0.5f);
        if (game.done()) finish();
    }

    private void finish() {
        if (finished() || game == null) return;
        send(false, game.score(), 0, make.isEmpty() ? slot.id() : make, List.of(), List.of(), 0, List.of(), StitchGame.lines(log),
                Component.translatable("screen.relicforge.workshop.result", madeName(), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected void sendSkip() {
        FittingSlot s = slot != null ? slot : slots.isEmpty() ? FittingSlot.WRAP : slots.get(0);
        com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.StageResultPacket(open.pos(), open.stage(),
                open.offhand(), true, false, 0, 0, make.isEmpty() ? s.id() : make, List.of(), List.of(), 0, List.of(), List.of()));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            drive();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB && game != null && game.frame.spools() > 0 && game.hole() == 0 && !game.driven()) {
            // The next spool on the rack, before the first stitch.
            StitchGame.Thread[] all = StitchGame.Thread.values();
            for (int i = 1; i <= all.length; i++) {
                StitchGame.Thread th = all[(game.thread().ordinal() + i) % all.length];
                if (game.frame.has(th)) {
                    game.thread(th);
                    break;
                }
            }
            log.removeIf(e -> e.startsWith("T,"));
            log.add(0, "T," + game.thread().ordinal());
            sound(com.jams.relicforge.registry.ModSounds.forge("stitch"), 1.3f, 0.4f);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected boolean clicked(double mx, double my, int button) {
        if (super.clicked(mx, my, button)) return true;
        if (button != 0 || game == null || finished() || game.done() || pulling) return false;
        if (!game.driven()) {
            // The needle goes in where it's put: on the next awl hole.
            int[] h = com.jams.relicforge.core.workshop.view.StitchView.hide(scene());
            double gap = h[2] / (double) (game.holes() + 1);
            if (Math.hypot(mx - (h[0] + (game.hole() + 1) * gap), my - (h[1] + h[3] / 2.0)) > 12) return false;
            drive();
        }
        if (!game.driven()) return true;
        pulling = true;
        grabX = mouseX = mx;
        grabY = mouseY = my;
        pull = pullVel = 0;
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
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (pulling) view.hand(mouseX, mouseY);
        else view.hand(Double.NaN, 0);
        view.draw(canvas(g, mouseX, mouseY), scene(), game, t, pulling ? pull : -1, partialTick, ticks() + partialTick);
    }

    @Override
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return game == null ? com.jams.relicforge.core.workshop.bench.Surfaces.Kind.DARK_OAK : null;
    }
}
