package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.UiSounds;
import com.jams.relicforge.core.workshop.FacetGame;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. Relic forging rework step 2: the Jeweller's Bench ({@link FacetGame}). The rough crystal sits in the vise, its faces
 * round it; the face being worked shows its grain. Scroll (or W/S, A/D) turns the chisel, click strikes. Then hold the
 * mouse to put the face to the lap and let go as its shine peaks. Each face cut glints with the part it holds. From
 * level 2, right-click (or R) arms the recut on a face that can take it: strike across the grain to shatter it.
 */
public class FacetScreen extends WorkshopScreen {
    private final FacetGame game;
    private final List<StageOpenPacket.Choice> parts;
    private int angle, holding;
    /** Expandable stations: the lap the face goes to (Tab among the bench's laps). */
    private FacetGame.Lap lap = FacetGame.Lap.PLAIN;
    private boolean armed, grinding, fresh = true;
    private final com.jams.relicforge.core.workshop.view.FacetView view = new com.jams.relicforge.core.workshop.view.FacetView(open.seed());

    public FacetScreen(StageOpenPacket open) {
        super(open);
        int level = 1;
        try {
            level = Integer.parseInt(open.options().get(1));
        } catch (RuntimeException ignored) {
        }
        parts = open.choices().isEmpty() ? List.of() : open.choices().get(0);
        boolean[] rc = new boolean[parts.isEmpty() ? 3 : parts.size()];
        for (int i = 0; i < parts.size(); i++) rc[i] = "1".equals(parts.get(i).id());
        game = new FacetGame(open.seed(), level, window, rc, FacetGame.Lapidary.of(open.rigOf(), level));
        angle = game.bench.steps() / 2;
        panelH = 220;
    }

    /** A gem cut on its own (no workpiece): the gem was taken when the bench opened. */
    private boolean gem() {
        return !open.options().isEmpty() && open.options().get(0).equals(com.jams.relicforge.workshop.BenchCraft.GEM);
    }

    @Override
    protected boolean holding(net.minecraft.world.item.ItemStack inHand) {
        return gem() || super.holding(inHand);
    }

    @Override
    protected boolean cinderWouldSave() {
        return !gem() && super.cinderWouldSave();
    }

    @Override
    protected Component hint() {
        if (game.cleaved()) {
            net.minecraft.network.chat.MutableComponent h = Component.translatable("screen.relicforge.workshop.hint.facet.grind").copy();
            if (game.bench.ironLap() || game.bench.feltBuff()) h.append(" ").append(Component.translatable("screen.relicforge.workshop.hint.facet.lap"));
            return h;
        }
        return Component.translatable(game.canRecut() ? "screen.relicforge.workshop.hint.facet.recut" : "screen.relicforge.workshop.hint.facet");
    }

    private double chiselAngle() {
        return Math.toRadians(angle * 180.0 / game.bench.steps());
    }

    private double faceAngle(int f) {
        return -Math.PI / 2 + (f + 0.5) * 2 * Math.PI / game.faces;
    }

    @Override
    protected void tickGame() {
        if (finished() || game.done()) return;
        if (grinding) holding++;
        double shine = grinding ? game.shine(game.face(), holding, lap) : 0;
        view.tick(game, chiselAngle(), grinding, shine, faceAngle(game.face()), lap, scene());
        if (grinding) {
            if (holding % 10 == 1) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.FACET); // plan 01 phase B: the lap spins for onlookers
            if (holding % 4 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("grind"), 1.4f + (float) Math.min(0.5, shine * 0.4), 0.12f);
            if (shine > 1.25 || holding >= FacetGame.MAX_HOLD) release();
        }
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (finished() || game.done() || !inCrystal(x, y)) return super.clicked(x, y, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            toggleRecut();
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true;
        if (!game.cleaved()) {
            strike();
        } else if (fresh) {
            grinding = true;
            holding = 0;
        }
        return true;
    }

    @Override
    protected boolean released(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (grinding) release();
            fresh = true;
        }
        return super.released(x, y, button);
    }

    private boolean inCrystal(double x, double y) {
        return x >= px + 10 && x < px + panelW - 10 && y >= py + 24 && y < py + 170;
    }

    private void toggleRecut() {
        if (!game.canRecut()) {
            armed = false;
            return;
        }
        armed = !armed;
        sound(SoundEvents.AMETHYST_BLOCK_STEP, armed ? 0.6f : 1.2f, 0.5f);
    }

    private void strike() {
        int f = game.face();
        boolean r = armed;
        game.strike(angle, r);
        armed = false;
        fresh = false;
        if (game.recut() == f) {
            sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7f, 0.9f);
            sound(SoundEvents.GLASS_BREAK, 0.8f, 0.5f);
            hit(0.4f);
            view.struck(2, chiselAngle(), scene());
        } else if (game.chipped(f)) {
            sound(SoundEvents.GLASS_HIT, 0.6f, 0.7f);
            hit(0.25f);
            view.struck(1, chiselAngle(), scene());
        } else {
            sound(com.jams.relicforge.registry.ModSounds.forge("cleave"), 1.3f, 0.8f);
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1f, 0.5f);
            view.struck(0, chiselAngle(), scene());
        }
    }

    private void release() {
        if (!grinding) return;
        grinding = false;
        int f = game.face();
        game.grind(holding, lap);
        holding = 0;
        double q = game.grindOf(f);
        // The glint: what this face holds, rung out as it catches the light.
        if (q >= 0.95) sound(com.jams.relicforge.registry.ModSounds.forge("facet"), 1.2f + 0.1f * f, 0.8f);
        else sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 0.4f);
        view.polished(colour(f), q >= 0.95, faceAngle(f), scene());
        if (game.done()) finish();
    }

    private void finish() {
        if (finished()) return;
        send(false, game.score(), 0, open.options().size() > 3 ? open.options().get(3) : "", List.of(), List.of(), 0, List.of(), game.encode(), Component.translatable("screen.relicforge.workshop.result",
                Component.translatable("workshop.relicforge.measure.facet"), Math.round(game.score() * 100) + "%"), game.report());
    }

    @Override
    protected boolean scrolled(double x, double y, double delta) {
        turn(delta > 0 ? 1 : -1);
        return true;
    }

    private void turn(int by) {
        if (game.cleaved()) return;
        angle = Math.floorMod(angle + by, game.bench.steps());
        UiSounds.click(1.8f, 0.08f);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_W || key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_RIGHT) {
            turn(1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_S || key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_LEFT) {
            turn(-1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_R) {
            toggleRecut();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            // Expandable stations: the next lap the bench has (not mid-grind).
            FacetGame.Lap next = game.bench.next(lap);
            if (!grinding && next != lap) {
                lap = next;
                sound(next == FacetGame.Lap.IRON ? SoundEvents.ANVIL_STEP : next == FacetGame.Lap.FELT ? SoundEvents.WOOL_STEP : SoundEvents.STONE_STEP, 1.2f, 0.4f);
            }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    /** A face's glint: the colour of the kind of part it holds. */
    private int colour(int f) {
        if (f >= parts.size()) return ForgeKit.Workshop.BARE;
        return switch (parts.get(f).tag()) {
            case "motif" -> GOLD;
            case "modifier" -> ForgeKit.Workshop.MODIFIER;
            case "boon" -> LUCK;
            case "trigger" -> HAZARD;
            default -> ForgeKit.Workshop.BARE;
        };
    }

    @Override
    protected void drawGame(GuiGraphics g, int mx, int my, float partialTick) {
        int n = game.faces;
        int[] colours = new int[n];
        for (int f = 0; f < n; f++) colours[f] = colour(f);
        int ahead = game.bench.loupe() >= 3 && !game.done() && game.face() < parts.size() && !gem() ? colour(game.face()) : 0;
        double shine = grinding ? game.shine(game.face(), holding, lap) : 0;
        view.draw(canvas(g, mx, my), scene(), game, armed, grinding, shine, lap, colours, ahead, partialTick, ticks() + partialTick);
        // The parts the cut faces have shown so far.
        List<Component> shown = new ArrayList<>();
        int y = scene()[1] + scene()[3] - 30;
        for (int f = 0; f < Math.min(game.face(), parts.size()); f++) {
            Component label = parts.get(f).label();
            if (game.recut() == f) label = Component.translatable("screen.relicforge.facet.recut", label);
            shown.add(label);
        }
        // Three loupe glasses read the face ahead before it is struck.
        if (game.bench.loupe() >= 3 && !game.done() && game.face() < parts.size() && game.face() >= shown.size())
            shown.add(parts.get(game.face()).label().copy().withStyle(net.minecraft.ChatFormatting.ITALIC));
        int x = scene()[0] + 8;
        for (int i = 0; i < shown.size(); i++) {
            int w = font.width(shown.get(i));
            if (x + w > scene()[0] + scene()[2] - 8) {
                x = scene()[0] + 8;
                y += 10;
            }
            g.drawString(font, shown.get(i), x, y, colour(i), false);
            x += w + 8;
        }
    }
}
