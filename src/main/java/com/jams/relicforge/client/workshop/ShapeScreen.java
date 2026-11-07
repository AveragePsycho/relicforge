package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.ShapeGame;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.workshop.WorkpieceNbt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * rf750 (forging rework): the anvil for a cast piece ({@link ShapeGame}). The rough cast lies over its mold's ghost
 * outline. Aim with the mouse (or A/D) at the column to strike; hold the button (or Space) to lift the hammer and let go
 * to bring it down. Let go on the gold band for a clean blow; early is a tap, late a heavy blow that moves twice as much
 * and cracks a piece gone cool. The piece glows less as it cools; struck black, it cracks.
 *
 * <p>Expandable stations: the anvil as built. Shift held as the hammer falls draws over the horn, Ctrl cuts on the
 * hardy, Tab changes hammer from the rack, Q dips the piece in the slack tub. A piece too long for the bed hangs off
 * its end, drawn darker.
 */
public class ShapeScreen extends WorkshopScreen {
    private final ShapeGame game;
    private final List<String> log = new ArrayList<>();
    private int column = Mold.COLUMNS / 2;
    private boolean lifting;
    private int liftedAt, lastFall = -100, flash;
    private ShapeGame.Blow lastBlow;
    private int lastColumn = -1;
    private ShapeGame.Hammer hammer = ShapeGame.Hammer.HAND;

    public ShapeScreen(StageOpenPacket open) {
        super(open);
        List<String> o = open.options();
        ArtifactKind kind = ArtifactKind.byId(o.size() > 1 ? o.get(1) : "");
        double integrity = 1;
        int swings = 10;
        try {
            integrity = Double.parseDouble(o.get(2));
            swings = Integer.parseInt(o.get(3));
        } catch (RuntimeException ignored) {
        }
        game = new ShapeGame(kind == null ? ArtifactKind.BLADE : kind, open.seed(), integrity, swings, window, open.heat(),
                ShapeGame.Anvil.of(open.rigOf()));
        panelH = 220;
    }

    @Override
    protected Component hint() {
        net.minecraft.network.chat.MutableComponent h = Component.translatable("screen.relicforge.workshop.hint.shape_cast").copy();
        ShapeGame.Anvil a = game.anvil;
        if (a.horn()) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.shape.horn"));
        if (a.hardy()) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.shape.hardy"));
        if (a.hammers() > 0) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.shape.rack"));
        if (a.slack()) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.shape.slack"));
        return h;
    }

    private ShapeGame.Stroke stroke() {
        if (hasShiftDown() && game.anvil.horn()) return ShapeGame.Stroke.DRAW;
        if (hasControlDown() && game.anvil.hardy()) return ShapeGame.Stroke.CUT;
        return ShapeGame.Stroke.PLAIN;
    }

    private void nextHammer() {
        ShapeGame.Hammer[] all = ShapeGame.Hammer.values();
        for (int i = 1; i <= all.length; i++) {
            ShapeGame.Hammer h = all[(hammer.ordinal() + i) % all.length];
            if (game.anvil.has(h)) {
                hammer = h;
                break;
            }
        }
        sound(SoundEvents.CHAIN_PLACE, 1.2f, 0.4f);
    }

    private void dip() {
        if (finished() || game.done() || lifting || !game.anvil.slack() || game.dipped()) return;
        ShapeGame.Strike s = new ShapeGame.Strike(ticks(), 0, 0, ShapeGame.Stroke.DIP, ShapeGame.Hammer.HAND);
        game.strike(s);
        log.add(s.encode());
        sound(SoundEvents.GENERIC_EXTINGUISH_FIRE, 0.7f, 0.6f);
        sound(SoundEvents.BUCKET_EMPTY, 1.0f, 0.5f);
    }

    /** Where the meter stands now, 0 at rest to 1 at the top (it can overshoot, to 2, if held too long). */
    private double meter(float partialTick) {
        if (!lifting) return 0;
        return Math.min(2, (ticks() - liftedAt + partialTick) / (double) ShapeGame.LIFT);
    }

    private void lift() {
        if (finished() || game.done() || lifting || ticks() < lastFall + ShapeGame.LIFT / 3) return;
        lifting = true;
        liftedAt = ticks();
        sound(SoundEvents.ARMOR_EQUIP_IRON, 0.8f, 0.4f);
    }

    private void fall() {
        if (!lifting) return;
        lifting = false;
        ShapeGame.Strike s = new ShapeGame.Strike(ticks(), column, meter(0), stroke(), hammer);
        ShapeGame.Blow b = game.strike(s);
        if (b == null) return;
        log.add(s.encode());
        lastFall = ticks();
        lastBlow = b;
        lastColumn = column;
        flash = 8;
        switch (b) {
            case CLEAN -> {
                sound(SoundEvents.ANVIL_USE, 1.4f, 0.6f);
                hit(0.7f);
                fx(ForgeFxPacket.Kind.STRIKE_PERFECT);
            }
            case HEAVY -> {
                sound(SoundEvents.ANVIL_LAND, 0.8f, 0.7f);
                hit(1.0f);
                fx(ForgeFxPacket.Kind.STRIKE_GOOD);
            }
            case TAP -> {
                sound(SoundEvents.ANVIL_PLACE, 1.6f, 0.35f);
                hit(0.25f);
                fx(ForgeFxPacket.Kind.STRIKE_MISS);
            }
            case WHIFF -> sound(SoundEvents.CHAIN_HIT, 1.2f, 0.3f);
        }
        if (game.cracks() > 0 && game.blows().size() == log.size() && (b == ShapeGame.Blow.HEAVY || game.heatAt(ticks()) < ShapeGame.BLACK)) {
            sound(SoundEvents.ITEM_BREAK, 0.7f, 0.5f);
        }
        if (game.done()) {
            send(false, game.form(), 0, "", List.of(), List.of(), 0, List.of(), log, Component.translatable("screen.relicforge.workshop.result",
                    Component.translatable("workshop.relicforge.measure.shape"), Math.round(game.form() * 100) + "%"), game.report());
        }
    }

    @Override
    protected void tickGame() {
        if (flash > 0) flash--;
        if (lifting && meter(0) >= 2) fall(); // held to the very top: it falls on its own, heavy
    }

    private int ax() {
        return px + 20;
    }

    private int aw() {
        return panelW - 40;
    }

    private int ay() {
        return py + 92;
    }

    private void aim(double mouseX) {
        int c = (int) Math.floor((mouseX - ax()) / (aw() / (double) Mold.COLUMNS));
        if (c >= 0 && c < Mold.COLUMNS) column = c;
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if (button == 0) {
            aim(mouseX);
            lift();
            return true;
        }
        return false;
    }

    @Override
    protected boolean dragged(double mouseX, double mouseY, int button, double dx, double dy) {
        aim(mouseX);
        return true;
    }

    @Override
    protected boolean released(double mouseX, double mouseY, int button) {
        if (button == 0) fall();
        return super.released(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            lift();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB && game.anvil.hammers() > 0) {
            nextHammer();
            return true;
        }
        if (key == GLFW.GLFW_KEY_Q) {
            dip();
            return true;
        }
        if (key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_LEFT) {
            column = Math.max(0, column - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_RIGHT) {
            column = Math.min(Mold.COLUMNS - 1, column + 1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) fall();
        return super.keyReleased(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!lifting && !finished()) aim(mouseX);
        int ax = ax(), aw = aw(), cy = ay();
        double cw = aw / (double) Mold.COLUMNS, scale = 34;
        double heat = game.heatAt(ticks());
        int glow = 0xFF000000 | WorkpieceNbt.heatColor(Math.max(0.2, heat));
        // The anvil's face.
        int bedEnd = game.overhang() >= Mold.COLUMNS ? ax + aw + 6 : ax + (int) Math.round(game.overhang() * cw);
        g.fill(ax - 6, cy + 40, bedEnd, cy + 50, 0xFF3A3A40);
        if (game.anvil.horn()) g.fill(bedEnd, cy + 42, bedEnd + 12, cy + 46, 0xFF4A4A52);
        g.fill(ax + aw / 4, cy + 50, ax + aw * 3 / 4, cy + 70, 0xFF2A2A30);
        for (int i = 0; i < Mold.COLUMNS; i++) {
            int x0 = ax + (int) Math.round(i * cw), x1 = ax + (int) Math.round((i + 1) * cw);
            // The piece, mirrored about its centre line.
            int h = (int) Math.round(game.width(i) * scale);
            // Past the bed's end the piece hangs off, in shadow.
            g.fill(x0, cy - h, x1, cy + h, i >= game.overhang() ? lerpColour(glow, 0xFF101014, 0.45) : glow);
            g.fill(x0, cy - h, x1, cy - h + 1, lerpColour(glow, 0xFFFFFFFF, 0.35));
            // The mold's ghost outline.
            int t = (int) Math.round(game.target(i) * scale);
            g.fill(x0, cy - t - 1, x1, cy - t + 1, 0xE05FD4E0);
            g.fill(x0, cy + t, x1, cy + t + 2, 0xE05FD4E0);
        }
        // Where the hammer will fall.
        int hx = ax + (int) Math.round((column + 0.5) * cw);
        ShapeGame.Stroke st = stroke();
        int mark = st == ShapeGame.Stroke.DRAW ? 0xFF8FD0FF : st == ShapeGame.Stroke.CUT ? 0xFFFF9A5A : lifting ? 0xFFFFFFFF : MUTED;
        int hw = hammer == ShapeGame.Hammer.SLEDGE ? 3 : hammer == ShapeGame.Hammer.LIGHT ? 0 : 1;
        g.fill(hx - 1 - hw, cy - 44, hx + 2 + hw, cy - 38, mark);
        if (hammer != ShapeGame.Hammer.HAND) {
            Component hn = Component.translatable("screen.relicforge.shape.hammer." + hammer.name().toLowerCase(java.util.Locale.ROOT));
            g.drawString(font, hn, px + panelW - 22 - font.width(hn), py + 84, MUTED, false);
        }
        if (flash > 0 && lastColumn >= 0) {
            int fx = ax + (int) Math.round((lastColumn + 0.5) * cw);
            int c = lastBlow == ShapeGame.Blow.CLEAN ? 0xFFFFF2A0 : lastBlow == ShapeGame.Blow.HEAVY ? HAZARD : 0xFFB0B0B0;
            g.fill(fx - 4, cy - 40, fx + 5, cy + 40, (flash * 20) << 24 | c & 0xFFFFFF);
        }
        // The lift meter: rest at the foot, the gold band near the top, red past it.
        int mx = px + panelW - 16, my = py + 26, mh = 56;
        g.fill(mx - 2, my - 2, mx + 8, my + mh + 2, FRAME);
        g.fill(mx, my, mx + 6, my + mh, WELL);
        int gTop = my + mh - (int) Math.round(Math.min(1, game.goldTop(hammer)) * mh), gBot = my + mh - (int) Math.round(ShapeGame.GOLD * mh);
        g.fill(mx, gTop, mx + 6, gBot, GOLD);
        g.fill(mx, my, mx + 6, gTop, 0x80E0522E);
        double m = meter(partialTick);
        int level = my + mh - (int) Math.round(Math.min(1, m) * mh);
        g.fill(mx - 3, level - 1, mx + 9, level + 1, m > 1 ? BAD : 0xFFFFFFFF);
        // Swings left, heat, form.
        for (int i = 0; i < game.swings; i++) {
            int sx = px + 20 + i * 12, sy = py + 26;
            int c = i >= game.blows().size() ? TRACK : switch (game.blows().get(i)) {
                case CLEAN -> GOOD;
                case HEAVY -> HAZARD;
                case TAP -> WARN;
                case WHIFF -> BAD;
            };
            g.fill(sx, sy, sx + 9, sy + 9, c);
        }
        meter(g, px + 20, py + 170, 100, heat, heat < ShapeGame.COOL ? BAD : EMBER, Component.translatable("screen.relicforge.shape.heat"));
        meter(g, px + 140, py + 170, 100, game.form(), GOOD, Component.translatable("screen.relicforge.workshop.form", Math.round(game.form() * 100) + "%"));
        if (game.cracks() > 0) {
            g.drawString(font, Component.translatable("screen.relicforge.shape.cracks", game.cracks()), px + 20, py + 186, BAD, false);
        }
    }
}
