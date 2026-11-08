package com.jams.relicforge.client.workshop;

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
 * Relic forging rework step 2: the Jeweller's Bench ({@link FacetGame}). The rough crystal sits in the vise, its faces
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
    private float flash;
    private int flashColour;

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

    private int cx() {
        return px + panelW / 2;
    }

    private int cy() {
        return py + 92;
    }

    private static final int R = 52;

    @Override
    protected void tickGame() {
        if (finished() || game.done()) return;
        if (flash > 0) flash -= 0.08f;
        if (grinding) {
            holding++;
            double shine = game.shine(game.face(), holding, lap);
            if (holding % 4 == 0) sound(SoundEvents.GRINDSTONE_USE, 1.4f + (float) Math.min(0.5, shine * 0.4), 0.12f);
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
            flash(0xFFE0524D);
        } else if (game.chipped(f)) {
            sound(SoundEvents.GLASS_HIT, 0.6f, 0.7f);
            hit(0.25f);
            flash(0xFFB07A40);
        } else {
            sound(SoundEvents.AMETHYST_BLOCK_HIT, 1.3f, 0.8f);
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1f, 0.5f);
            flash(0xFFFFFFFF);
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
        if (q >= 0.95) sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2f + 0.1f * f, 0.8f);
        else sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 0.4f);
        flash(colour(f));
        if (game.done()) finish();
    }

    private void flash(int colour) {
        flash = 1;
        flashColour = colour;
    }

    private void finish() {
        if (finished()) return;
        send(false, game.score(), 0, "", List.of(), List.of(), 0, List.of(), game.encode(), Component.translatable("screen.relicforge.workshop.result",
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
        sound(SoundEvents.UI_BUTTON_CLICK.value(), 1.8f, 0.08f);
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
        if (f >= parts.size()) return 0xFFE6E0F0;
        return switch (parts.get(f).tag()) {
            case "motif" -> GOLD;
            case "modifier" -> 0xFF7FD6E8;
            case "boon" -> LUCK;
            case "trigger" -> HAZARD;
            default -> 0xFFE6E0F0;
        };
    }

    @Override
    protected void drawGame(GuiGraphics g, int mx, int my, float partialTick) {
        int cx = cx(), cy = cy(), n = game.faces;
        // The lap behind the crystal: a turning disc while a face is held to it.
        if (game.cleaved()) {
            for (int r = R + 22; r > R + 14; r -= 2) ring(g, cx, cy, r, 0xFF5E5A66, 2);
            if (grinding) {
                double a = ticks() * 0.4;
                for (int k = 0; k < 4; k++) {
                    double t = a + k * Math.PI / 2;
                    line(g, cx + Math.cos(t) * (R + 15), cy + Math.sin(t) * (R + 15), cx + Math.cos(t) * (R + 21), cy + Math.sin(t) * (R + 21), 0xFF9A96A2, 1);
                }
            }
        }
        // The crystal: one wedge a face, rough lilac until cut, then clear and as bright as its grind, glinting its part.
        for (int f = 0; f < n; f++) {
            double a0 = -Math.PI / 2 + f * 2 * Math.PI / n, a1 = a0 + 2 * Math.PI / n;
            int fill;
            if (f < game.face()) {
                fill = lerpColour(0xFF6A5C88, colour(f), 0.35 + 0.5 * game.grindOf(f));
                if (game.chipped(f)) fill = lerpColour(fill, 0xFF4A4050, 0.4);
                if (game.recut() == f) fill = lerpColour(fill, 0xFFE0524D, 0.35);
            } else if (f == game.face() && game.cleaved()) {
                double shine = grinding ? game.shine(f, holding, lap) : 0;
                fill = shine > 1 ? lerpColour(0xFFB8B0C8, 0xFF5A4A40, Math.min(1, (shine - 1) * 3))
                        : lerpColour(0xFF7A6C98, 0xFFFFFFFF, Math.min(1, shine / FacetGame.PEAK) * 0.9);
                // The lap shows in the face's tint: iron grey-blue, felt warm.
                if (lap == FacetGame.Lap.IRON) fill = lerpColour(fill, 0xFF8C9AB0, 0.2);
                else if (lap == FacetGame.Lap.FELT) fill = lerpColour(fill, 0xFFC8A890, 0.2);
            } else {
                fill = f == game.face() ? 0xFF54487A : 0xFF3E3458;
            }
            for (int k = 0; k <= 14; k++) {
                double a = a0 + (a1 - a0) * k / 14.0;
                line(g, cx, cy, cx + Math.cos(a) * R, cy + Math.sin(a) * R, fill, 2);
            }
            line(g, cx + Math.cos(a0) * R, cy + Math.sin(a0) * R, cx + Math.cos(a1) * R, cy + Math.sin(a1) * R, 0xFF2A2238, 1);
            line(g, cx, cy, cx + Math.cos(a0) * R, cy + Math.sin(a0) * R, 0xFF2A2238, 1);
            // A cut face's glint: a small mark in its part's colour at the rim.
            if (f < game.face() && f < parts.size()) {
                double am = (a0 + a1) / 2;
                int gx = cx + (int) (Math.cos(am) * (R + 8)), gy = cy + (int) (Math.sin(am) * (R + 8));
                g.fill(gx - 2, gy - 2, gx + 2, gy + 2, colour(f));
            }
        }
        // The grain of the face being worked: faint lines, clearer under each loupe glass; none on a face past the board.
        if (!game.done() && !game.cleaved()) {
            double gr = Math.toRadians(game.grain(game.face()));
            int alpha = 0x40 + 0x24 * Math.min(3, game.bench.loupe());
            double ux = Math.cos(gr), uy = Math.sin(gr), nx = -uy, ny = ux;
            if (!game.blind(game.face())) {
                for (int k = -3; k <= 3; k++) {
                    double ox = cx + nx * k * 7, oy = cy + ny * k * 7;
                    line(g, ox - ux * 30, oy - uy * 30, ox + ux * 30, oy + uy * 30, (alpha << 24) | 0xE8E0FF, 1);
                }
            }
            // Three loupe glasses: the face's glint shows before the strike.
            if (game.bench.loupe() >= 3 && game.face() < parts.size() && !gem()) {
                double am = -Math.PI / 2 + (game.face() + 0.5) * 2 * Math.PI / n;
                int gx = cx + (int) (Math.cos(am) * (R + 8)), gy = cy + (int) (Math.sin(am) * (R + 8));
                g.fill(gx - 1, gy - 1, gx + 1, gy + 1, colour(game.face()));
            }
            // The chisel: steel, or red with the recut armed.
            double ca = Math.toRadians(angle * 180.0 / game.bench.steps());
            int steel = armed ? BAD : 0xFFD8DCE4;
            line(g, cx - Math.cos(ca) * (R + 16), cy - Math.sin(ca) * (R + 16), cx + Math.cos(ca) * (R + 16), cy + Math.sin(ca) * (R + 16), steel, armed ? 2 : 1);
            g.fill((int) (cx + Math.cos(ca) * (R + 16)) - 2, (int) (cy + Math.sin(ca) * (R + 16)) - 2,
                    (int) (cx + Math.cos(ca) * (R + 16)) + 2, (int) (cy + Math.sin(ca) * (R + 16)) + 2, steel);
        }
        if (flash > 0) {
            int a = (int) (Mth.clamp(flash, 0, 1) * 0x60);
            g.fill(px + 10, py + 24, px + panelW - 10, py + 170, (a << 24) | (flashColour & 0xFFFFFF));
        }
        // The parts the cut faces have shown so far.
        List<Component> shown = new ArrayList<>();
        int y = py + 172;
        for (int f = 0; f < Math.min(game.face(), parts.size()); f++) {
            Component label = parts.get(f).label();
            if (game.recut() == f) label = Component.translatable("screen.relicforge.facet.recut", label);
            shown.add(label);
        }
        // Three loupe glasses read the face ahead before it is struck.
        if (game.bench.loupe() >= 3 && !game.done() && game.face() < parts.size() && game.face() >= shown.size())
            shown.add(parts.get(game.face()).label().copy().withStyle(net.minecraft.ChatFormatting.ITALIC));
        int x = px + 14;
        for (int i = 0; i < shown.size(); i++) {
            int w = font.width(shown.get(i));
            if (x + w > px + panelW - 14) {
                x = px + 14;
                y += 10;
            }
            g.drawString(font, shown.get(i), x, y, colour(i), false);
            x += w + 8;
        }
        meter(g, px + 14, py + panelH - 16, 110, game.score(), GOOD,
                Component.translatable("screen.relicforge.facet.clarity", Math.round(game.score() * 100) + "%"));
    }

    @Override
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return com.jams.relicforge.core.workshop.bench.Surfaces.Kind.SLATE;
    }
}
