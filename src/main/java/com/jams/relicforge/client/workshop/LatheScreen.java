package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.LatheGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. rf753 (forging rework step 3): the Lathe ({@link LatheGame}). Pick what to turn, then: tap Space to pump the treadle
 * (a powered lathe turns by itself), hold the mouse to rest the chisel in. Left and right picks the column, up and down
 * how deep it reaches. Reach too far below the surface at once and the tool catches.
 */
public class LatheScreen extends WorkshopScreen {
    private final int level;
    private final List<FittingSlot> slots = new ArrayList<>();
    private final List<Button> pickButtons = new ArrayList<>();
    private LatheGame game;
    private FittingSlot slot;
    /** Assemblies step 2: what the station was asked to make, sent back as the result's lean ("" for a plain fitting). */
    private String make = "";
    private Button done;
    private double mouseX, mouseY;
    private int pump, lastCatches, pumpedAt = -100;
    private final com.jams.relicforge.core.workshop.view.LatheView view = new com.jams.relicforge.core.workshop.view.LatheView(open.seed());
    private final LatheGame.Turner turner;
    private LatheGame.Chisel chisel = LatheGame.Chisel.GOUGE;

    public LatheScreen(StageOpenPacket open) {
        super(open);
        List<String> o = open.options();
        int lvl = 1;
        try {
            lvl = Integer.parseInt(o.get(2));
        } catch (RuntimeException ignored) {
        }
        level = lvl;
        turner = LatheGame.Turner.of(open.rigOf(), lvl);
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
            Button b = button(Component.translatable("fitting.relicforge.slot." + s.id()), btn -> pick(s), px + 20 + (i % 3) * 76, py + 60 + (i / 3) * 20, 70, 16);
            b.visible = game == null;
            // A part longer than the bed can't be turned on it.
            b.active = turner.fits(s);
            pickButtons.add(addRenderableWidget(b));
        }
        done = addRenderableWidget(button(Component.translatable("screen.relicforge.grind.done"), b -> finish(), px + panelW - 74, py + panelH - 22, 64, 14));
        done.visible = game != null;
        if (!make.isEmpty() && game == null && !slots.isEmpty()) pick(slots.get(0));
    }

    /** What the result says was made: the component, or the fitting's slot. */
    private Component madeName() {
        com.jams.relicforge.core.assembly.Makes m = make.isEmpty() ? null : com.jams.relicforge.core.assembly.Makes.decode(make);
        if (m != null && m.isPart()) return Component.translatable("assembly.relicforge.variant." + m.what() + "." + m.shape());
        return Component.translatable("fitting.relicforge.slot." + slot.id());
    }

    private void pick(FittingSlot s) {
        if (game != null || !turner.fits(s)) return;
        slot = s;
        game = new LatheGame(open.seed(), s, turner, window);
        for (Button b : pickButtons) b.visible = false;
        if (done != null) done.visible = true;
        sound(SoundEvents.WOOD_PLACE, 1f, 0.6f);
    }

    @Override
    protected Component hint() {
        if (game == null) return Component.translatable("screen.relicforge.workshop.hint.lathe.pick");
        net.minecraft.network.chat.MutableComponent h = Component.translatable(turner.powered()
                ? "screen.relicforge.workshop.hint.lathe.powered" : "screen.relicforge.workshop.hint.lathe").copy();
        if (turner.rests() > 0) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.lathe.chisel"));
        return h;
    }

    private int lx() {
        return com.jams.relicforge.core.workshop.view.LatheView.lx(scene());
    }

    private int lw() {
        return com.jams.relicforge.core.workshop.view.LatheView.lw(scene());
    }

    private int cy() {
        return com.jams.relicforge.core.workshop.view.LatheView.cy(scene());
    }

    private static final double SCALE = com.jams.relicforge.core.workshop.view.LatheView.SCALE;

    private int column() {
        return Mth.clamp((int) Math.floor((mouseX - lx()) / (lw() / (double) LatheGame.COLUMNS)), 0, LatheGame.COLUMNS - 1);
    }

    private int aim() {
        double r = Math.abs(mouseY - cy()) / SCALE;
        return Mth.clamp((int) Math.round(r * (LatheGame.AIM_STEPS - 1)), 0, LatheGame.AIM_STEPS - 1);
    }

    @Override
    protected void tickGame() {
        if (game == null || finished() || game.done()) return;
        boolean press = GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        game.tick(new LatheGame.Input(pump, press, column(), aim(), chisel));
        if (pump > 0) pumpedAt = ticks();
        pump = 0;
        // Plan 01 phase B: the lathe's spindle turns for onlookers, and the treadle rocks while the smith pumps it.
        if (game.spin() > 0.05 && ticks() % 10 == 0) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.TURN);
        if (ticks() - pumpedAt < 10 && ticks() % 10 == 5) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.TREAD);
        view.tick(game, column(), aim(), press, scene());
        if (press && game.spin() > 0.05 && ticks() % 3 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("lathe"), 1.4f + (float) game.spin() * 0.4f, 0.2f);
        if (game.catches() > lastCatches) {
            sound(com.jams.relicforge.registry.ModSounds.forge("shatter"), 0.7f, 0.6f);
            hit(0.8f);
        }
        lastCatches = game.catches();
        if (game.done()) finish();
    }

    private void finish() {
        if (finished() || game == null) return;
        send(false, game.score(), 0, make.isEmpty() ? slot.id() : make, List.of(), List.of(), 0, List.of(), game.encode(),
                Component.translatable("screen.relicforge.workshop.result", madeName(), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected void sendSkip() {
        FittingSlot s = slot != null ? slot : slots.isEmpty() ? FittingSlot.GRIP : slots.get(0);
        com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.StageResultPacket(open.pos(), open.stage(),
                open.offhand(), true, false, 0, 0, make.isEmpty() ? s.id() : make, List.of(), List.of(), 0, List.of(), List.of()));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            if (game != null && !turner.powered()) {
                pump = 15;
                sound(com.jams.relicforge.registry.ModSounds.forge("treadle"), 0.7f, 0.25f);
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB && game != null && turner.rests() > 0) {
            LatheGame.Chisel[] all = LatheGame.Chisel.values();
            for (int i = 1; i <= all.length; i++) {
                LatheGame.Chisel c = all[(chisel.ordinal() + i) % all.length];
                if (turner.has(c)) {
                    chisel = c;
                    break;
                }
            }
            sound(SoundEvents.CHAIN_PLACE, 1.3f, 0.35f);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mx, int my, float partialTick) {
        mouseX = mx;
        mouseY = my;
        if (game == null) {
            centred(g, Component.translatable("screen.relicforge.lathe.pick"), px + panelW / 2, py + 40, TEXT);
            return;
        }
        view.draw(canvas(g, mx, my), scene(), game, chisel, partialTick, ticks() + partialTick);
        if (chisel != LatheGame.Chisel.GOUGE && !finished()) {
            Component cn = Component.translatable("screen.relicforge.lathe.chisel." + chisel.name().toLowerCase(java.util.Locale.ROOT));
            g.drawString(font, cn, scene()[0] + scene()[2] - 40 - font.width(cn), scene()[1] + 8, MUTED, false);
        }
    }

    @Override
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return game == null ? com.jams.relicforge.core.workshop.bench.Surfaces.Kind.OAK : null;
    }
}
