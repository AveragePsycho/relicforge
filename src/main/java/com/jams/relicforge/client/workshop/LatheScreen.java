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
 * rf753 (forging rework step 3): the Lathe ({@link LatheGame}). Pick what to turn, then: tap Space to pump the treadle
 * (a powered lathe turns by itself), hold the mouse to rest the chisel in. Left and right picks the column, up and down
 * how deep it reaches. Reach too far below the surface at once and the tool catches.
 */
public class LatheScreen extends WorkshopScreen {
    private final int level;
    private final List<FittingSlot> slots = new ArrayList<>();
    private final List<Button> pickButtons = new ArrayList<>();
    private LatheGame game;
    private FittingSlot slot;
    private Button done;
    private double mouseX, mouseY;
    private int pump, lastCatches;
    private double turn;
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
        return px + 24;
    }

    private int lw() {
        return panelW - 48;
    }

    private int cy() {
        return py + 100;
    }

    private static final double SCALE = 40;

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
        pump = 0;
        turn += game.spin() * 0.8;
        if (press && game.spin() > 0.05 && ticks() % 3 == 0) sound(SoundEvents.AXE_STRIP, 1.4f + (float) game.spin() * 0.4f, 0.2f);
        if (game.catches() > lastCatches) {
            sound(SoundEvents.SHIELD_BREAK, 0.7f, 0.6f);
            hit(0.8f);
        }
        lastCatches = game.catches();
        if (game.done()) finish();
    }

    private void finish() {
        if (finished() || game == null) return;
        send(false, game.score(), 0, slot.id(), List.of(), List.of(), 0, List.of(), game.encode(), Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("fitting.relicforge.slot." + slot.id()), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected void sendSkip() {
        FittingSlot s = slot != null ? slot : slots.isEmpty() ? FittingSlot.GRIP : slots.get(0);
        com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.StageResultPacket(open.pos(), open.stage(),
                open.offhand(), true, false, 0, 0, s.id(), List.of(), List.of(), 0, List.of(), List.of()));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            if (game != null && !turner.powered()) {
                pump = 15;
                sound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.7f, 0.25f);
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
        int lx = lx(), lw = lw(), cy = cy();
        double cw = lw / (double) LatheGame.COLUMNS;
        // Headstock and tailstock.
        g.fill(lx - 14, cy - 18, lx - 4, cy + 18, 0xFF5A4028);
        g.fill(lx + lw + 4, cy - 10, lx + lw + 12, cy + 10, 0xFF5A4028);
        double t = turn + game.spin() * 0.8 * partialTick;
        for (int c = 0; c < LatheGame.COLUMNS; c++) {
            int x0 = lx + (int) Math.round(c * cw), x1 = lx + (int) Math.round((c + 1) * cw);
            int h = (int) Math.round(game.radius(c) * SCALE);
            // The turning blank: a band of grain that rolls with the spin.
            int grain = ((int) Math.floor(t + c * 0.3)) % 2 == 0 ? 0xFFB08850 : 0xFFA07840;
            g.fill(x0, cy - h, x1, cy + h, grain);
            g.fill(x0, cy - h, x1, cy - h + 1, 0xFFD8B880);
            int tg = (int) Math.round(game.target(c) * SCALE);
            g.fill(x0, cy - tg, x1, cy - tg + 1, 0xA0FFFFFF);
            g.fill(x0, cy + tg, x1, cy + tg + 1, 0xA0FFFFFF);
        }
        // The tool rest and the chisel where it reaches.
        if (!finished()) {
            int cx = lx + (int) Math.round((column() + 0.5) * cw);
            int reach = (int) Math.round(LatheGame.aimRadius(aim()) * SCALE);
            g.fill(lx - 4, cy + 46, lx + lw + 4, cy + 49, 0xFF6A6E78);
            // The chisel's tip: a gouge's round, a skew's slant, a parting tool's thin blade, a scraper's flat.
            int tw = chisel == LatheGame.Chisel.PARTING ? 0 : chisel == LatheGame.Chisel.SCRAPER ? 3 : 1;
            g.fill(cx - tw, cy + reach, cx + 1 + tw, cy + 46, 0xFFD0D4DC);
            if (chisel == LatheGame.Chisel.SKEW) g.fill(cx + 1, cy + reach, cx + 3, cy + reach + 2, 0xFFD0D4DC);
            if (chisel != LatheGame.Chisel.GOUGE) {
                Component cn = Component.translatable("screen.relicforge.lathe.chisel." + chisel.name().toLowerCase(java.util.Locale.ROOT));
                g.drawString(font, cn, px + panelW - 20 - font.width(cn), py + 60, MUTED, false);
            }
        }
        meter(g, px + 20, py + 26, 100, game.spin(), EMBER, Component.translatable("screen.relicforge.lathe.spin"));
        meter(g, px + 140, py + 26, 100, 1 - game.ticks() / (double) LatheGame.MAX_TICKS, MUTED, Component.translatable("screen.relicforge.grind.time"));
        meter(g, px + 20, py + 186, 100, game.match(), GOOD, Component.translatable("screen.relicforge.lathe.match", Math.round(game.match() * 100) + "%"));
    }
}
