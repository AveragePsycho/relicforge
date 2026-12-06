package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;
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
 * Instrument family. rf750 (forging rework), reworked rf789: the anvil for a cast piece ({@link ShapeGame}), seen from above. The cast lies
 * as a small thick lump inside its mold's chalked outline. The hammer goes wherever the mouse is (or WASD/arrows nudge
 * it); hold the button (or Space) to lift it and let go to bring it down: the metal under its face spreads out from
 * the blow. Lifted higher, the face covers more and moves more; held past the top it comes down heavy and cracks a piece
 * gone cool. The piece glows less as it cools; struck black, it cracks.
 *
 * <p>Expandable stations: the anvil as built. Shift held as the hammer falls draws over the horn, Ctrl cuts on the
 * hardy, Tab changes hammer from the rack, Q dips the piece in the slack tub. A piece too long for the bed hangs off
 * its end, drawn darker.
 */
public class ShapeScreen extends WorkshopScreen {
    private final ShapeGame game;
    private final List<String> log = new ArrayList<>();
    /** Where the hammer is aimed, in grid cells. */
    private double aimX = ShapeGame.GX / 2.0, aimY = ShapeGame.GY / 2.0;
    private boolean lifting;
    private int liftedAt, lastFall = -100, flash;
    private ShapeGame.Blow lastBlow;
    private ShapeGame.Hammer hammer = ShapeGame.Hammer.HAND;
    /** Minigame visual pass: the anvil, the piece and the swung hammer, drawn in core. */
    private final com.jams.relicforge.core.workshop.view.ShapeView view;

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
        view = new com.jams.relicforge.core.workshop.view.ShapeView(open.seed());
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
        ShapeGame.Strike s = new ShapeGame.Strike(ticks(), 0, 0, 0, ShapeGame.Stroke.DIP, ShapeGame.Hammer.HAND);
        game.strike(s);
        log.add(s.encode());
        view.dipped();
        sound(com.jams.relicforge.registry.ModSounds.forge("hiss"), 0.7f, 0.6f);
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
        // Read the lift before letting go: meter() is 0 once the hammer isn't lifting (that made every blow a whiff).
        double m = meter(0);
        lifting = false;
        ShapeGame.Strike s = new ShapeGame.Strike(ticks(), aimX, aimY, m, stroke(), hammer);
        ShapeGame.Blow b = game.strike(s);
        if (b == null) return;
        log.add(s.encode());
        lastFall = ticks();
        lastBlow = b;
        flash = 8;
        view.blow(game, b, s.x(), s.y(), game.radius(s.hammer(), m), ticks(), scene());
        switch (b) {
            case CLEAN -> {
                sound(com.jams.relicforge.registry.ModSounds.forge("strike"), 1.4f, 0.6f);
                hit(0.7f);
                fx(ForgeFxPacket.Kind.STRIKE_PERFECT);
            }
            case HEAVY -> {
                sound(com.jams.relicforge.registry.ModSounds.forge("strike_heavy"), 0.8f, 0.7f);
                hit(1.0f);
                fx(ForgeFxPacket.Kind.STRIKE_GOOD);
            }
            case TAP -> {
                sound(com.jams.relicforge.registry.ModSounds.forge("strike_light"), 1.6f, 0.35f);
                hit(0.25f);
                fx(ForgeFxPacket.Kind.STRIKE_MISS);
            }
            case WHIFF -> sound(com.jams.relicforge.registry.ModSounds.forge("whiff"), 1.2f, 0.3f);
        }
        if (game.cracks() > 0 && game.blows().size() == log.size() && (b == ShapeGame.Blow.HEAVY || game.heatAt(ticks()) < ShapeGame.BLACK)) {
            sound(com.jams.relicforge.registry.ModSounds.forge("shatter"), 0.7f, 0.5f);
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
        view.tick(game, ticks(), lifting, meter(0), scene());
    }

    private void aim(double mouseX, double mouseY) {
        int[] sc = scene();
        double x = com.jams.relicforge.core.workshop.view.ShapeView.cellX(sc, mouseX);
        double y = com.jams.relicforge.core.workshop.view.ShapeView.cellY(sc, mouseY);
        aimX = Math.max(-1, Math.min(ShapeGame.GX + 1, x));
        aimY = Math.max(-1, Math.min(ShapeGame.GY + 1, y));
    }

    private void nudge(double dx, double dy) {
        aimX = Math.max(-1, Math.min(ShapeGame.GX + 1, aimX + dx));
        aimY = Math.max(-1, Math.min(ShapeGame.GY + 1, aimY + dy));
        keyAim = true;
    }

    /** Aimed with the keys: the mouse doesn't take the hammer back until it moves. */
    private boolean keyAim;
    private double lastMouseX = Double.NaN, lastMouseY = Double.NaN;

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if (button == 0) {
            aim(mouseX, mouseY);
            keyAim = false;
            lift();
            return true;
        }
        return false;
    }

    @Override
    protected boolean dragged(double mouseX, double mouseY, int button, double dx, double dy) {
        aim(mouseX, mouseY);
        keyAim = false;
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
            nudge(-1, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_RIGHT) {
            nudge(1, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_W || key == GLFW.GLFW_KEY_UP) {
            nudge(0, -1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_S || key == GLFW.GLFW_KEY_DOWN) {
            nudge(0, 1);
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
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            if (!Double.isNaN(lastMouseX)) keyAim = false;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }
        if (!keyAim && !finished()) aim(mouseX, mouseY);
        view.draw(canvas(g, mouseX, mouseY), scene(), game, ticks(), meter(partialTick), aimX, aimY, stroke(), hammer, lifting, partialTick,
                ticks() + partialTick);
    }
}
