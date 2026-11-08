package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.workshop.ResonanceGame;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The Resonance Altar: one ring per element, each with a notch. Turn the selected ring (drag,
 * scroll, or A/D; pick a ring by clicking it or with 1-5) until every notch points up at the
 * marker, then Seal. Clashing rings push each other away and strain the altar; lined-up
 * synergies hold steady. Turning a ring drags the rings it sings with along and pushes the ones it
 * clashes with back (rf191), and each ring hums its note of a chord, in tune when it's lined up.
 * rf516 twists: a tuning fork (one ring rings gold; keep its notch true) or a tremor (the rings shiver, then are knocked
 * askew). The Seal button waits until the twist has played out.
 */
public class ResonanceScreen extends WorkshopScreen {
    private final ResonanceGame game;
    private final boolean[] chimed;
    private int selected;
    private boolean left, right, dragging;
    private double dragX;

    public ResonanceScreen(StageOpenPacket open) {
        super(open);
        game = new ResonanceGame(open.elements(), RelicContent.synergies(), window, open.seed()).steady(stones(open.options())).twist(twist);
        chimed = new boolean[game.rings()];
        panelH = 230;
    }

    private Button sealButton;

    @Override
    protected void init() {
        super.init();
        sealButton = addRenderableWidget(button(Component.translatable("screen.relicforge.workshop.seal"), b -> {
            if (!finished()) game.seal();
        }, px + panelW - 70, py + panelH - 52, 60, 16));
    }

    @Override
    protected com.jams.relicforge.core.workshop.TwistRun twistRun() {
        return game.twistRun();
    }

    private int cx() {
        return px + 90;
    }

    private int cy() {
        return py + 100;
    }

    private double radius(int ring) {
        return 22 + ring * 13;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        if (sealButton != null) sealButton.active = !game.twistPending();
        // rf516: the tremor's shiver and its blow; the tuning fork's tone while its ring holds true.
        if (game.tremorIn() == ResonanceGame.TELL) sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.5f, 1f);
        if (game.tremorIn() > 0 && game.tremorIn() % 5 == 0) sound(SoundEvents.AMETHYST_CLUSTER_STEP, 0.6f, 0.8f);
        if (game.tremorIn() == 0) {
            sound(SoundEvents.ANVIL_LAND, 0.5f, 0.6f);
            sound(SoundEvents.AMETHYST_BLOCK_BREAK, 0.7f, 0.8f);
            hit(0.8f);
        }
        int fork = game.forkRing();
        if (fork >= 0 && ticks() % 8 == 0 && game.alignment(fork) >= 0.8) sound(SoundEvents.NOTE_BLOCK_BELL.value(), (float) game.pitch(fork) * 1.5f, 0.35f);
        if (left) game.turn(selected, -3);
        if (right) game.turn(selected, 3);
        game.tick();
        for (int i = 0; i < game.rings(); i++) {
            boolean aligned = game.alignment(i) >= 0.85;
            if (aligned && !chimed[i]) {
                sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.9f + i * 0.15f, 0.8f);
                fx(ForgeFxPacket.Kind.RING);
            }
            chimed[i] = aligned;
        }
        // The hum: each ring's note in turn, sharp or flat as it's out of line.
        int beat = ticks() % 24;
        if (beat % 6 == 0 && beat / 6 < game.rings()) {
            int i = beat / 6;
            sound(SoundEvents.NOTE_BLOCK_CHIME.value(), (float) game.pitch(i), 0.25f + 0.25f * (float) game.alignment(i));
        }
        if (game.strain() > 0.6 && ticks() % 12 == 0) {
            hit(0.25f + (float) game.strain() * 0.4f);
            sound(SoundEvents.AMETHYST_BLOCK_BREAK, 0.6f, 0.5f);
        }
        if (game.done()) {
            Component text = game.collapsed() ? Component.translatable("screen.relicforge.workshop.collapse")
                    : Component.translatable("screen.relicforge.workshop.result", Component.translatable("workshop.relicforge.measure.resonance"),
                    Math.round(game.stability() * 100) + "%");
            if (game.collapsed()) hit(1.0f);
            else sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1f);
            send(game.collapsed(), game.stability(), game.synergies(), lean(), List.of(), List.of(), 0, text, game.report());
        }
    }

    /** rf750: what the result carries as its lean (the Soul Font's echo pick); nothing at the altar. */
    protected String lean() {
        return "";
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        double d = Math.hypot(mouseX - cx(), mouseY - cy());
        for (int i = 0; i < game.rings(); i++) {
            if (Math.abs(d - radius(i)) <= 6) {
                selected = i;
                break;
            }
        }
        dragging = button == 0;
        dragX = mouseX;
        return true;
    }

    @Override
    protected boolean dragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (dragging && !finished() && !holdGame()) {
            game.turn(selected, (mouseX - dragX) * 1.5);
            dragX = mouseX;
            return true;
        }
        return super.dragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    protected boolean released(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.released(mouseX, mouseY, button);
    }

    @Override
    protected boolean scrolled(double mouseX, double mouseY, double delta) {
        if (!finished() && !holdGame()) game.turn(selected, delta * 4);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + game.rings()) {
            selected = key - GLFW.GLFW_KEY_1;
            return true;
        }
        if (key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_LEFT) {
            left = true;
            return true;
        }
        if (key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_RIGHT) {
            right = true;
            return true;
        }
        if (key == GLFW.GLFW_KEY_W || key == GLFW.GLFW_KEY_UP) {
            selected = Math.min(game.rings() - 1, selected + 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_S || key == GLFW.GLFW_KEY_DOWN) {
            selected = Math.max(0, selected - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE) {
            if (!finished()) game.seal();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_A || key == GLFW.GLFW_KEY_LEFT) left = false;
        if (key == GLFW.GLFW_KEY_D || key == GLFW.GLFW_KEY_RIGHT) right = false;
        return super.keyReleased(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int cx = cx(), cy = cy();
        // rf516: rings shiver before a tremor.
        if (game.tremorIn() >= 0) {
            float near = 1 - game.tremorIn() / (float) ResonanceGame.TELL;
            cx += (int) Math.round((Math.random() - 0.5) * 3 * near);
            cy += (int) Math.round((Math.random() - 0.5) * 3 * near);
        }
        // The marker the notches aim at.
        double outer = radius(game.rings() - 1) + 10;
        g.fill(cx - 1, cy - (int) outer - 6, cx + 2, cy - (int) outer + 2, 0xFFFFFFFF);
        // Synergy links and clashes between rings, as arcs at the side.
        for (int i = 0; i < game.rings(); i++) {
            int colour = 0xFF000000 | ElementStyle.of(game.elements.get(i)).color();
            double r = radius(i);
            int base = lerpColour(WELL, colour, 0.35 + 0.35 * game.alignment(i));
            ring(g, cx, cy, r, base, i == selected ? 3 : 2);
            // rf516: the tuning fork's ring rings gold, brighter as it holds true, the gold filling round it.
            if (i == game.forkRing()) {
                var run = game.twistRun();
                ring(g, cx, cy, r + 3, lerpColour(0xFF6A5420, GOLD, game.alignment(i)), 1);
                int steps = (int) (48 * run.toward());
                for (int k = 0; k < steps; k++) {
                    double ka = Math.PI * 2 * k / 48 - Math.PI / 2;
                    int kx = cx + (int) Math.round(Math.cos(ka) * (r + 5)), ky = cy + (int) Math.round(Math.sin(ka) * (r + 5));
                    g.fill(kx, ky, kx + 1, ky + 1, 0xFFFFF4B0);
                }
            }
            double a = Math.toRadians(game.angle(i)) - Math.PI / 2;
            int nx = cx + (int) Math.round(Math.cos(a) * r), ny = cy + (int) Math.round(Math.sin(a) * r);
            int notch = game.alignment(i) >= 0.85 ? 0xFFFFFFFF : colour;
            g.fill(nx - 3, ny - 3, nx + 4, ny + 4, notch);
            if (i == selected) g.fill(nx - 1, ny - 1, nx + 2, ny + 2, 0xFF000000);
        }
        // Centre crystal, brighter as the rings line up.
        int glow = lerpColour(0xFF4A3A28, 0xFFFFE6A0, game.meanAlignment());
        g.fill(cx - 5, cy - 8, cx + 6, cy + 9, glow);

        // The legend: each ring's element, and who clashes or sings with whom.
        int lx = px + 175, ly = py + 30;
        for (int i = 0; i < game.rings(); i++) {
            int colour = 0xFF000000 | ElementStyle.of(game.elements.get(i)).color();
            g.fill(lx, ly + i * 12 + 1, lx + 6, ly + i * 12 + 7, colour);
            Component name = Component.literal((i + 1) + " ").append(RelicItem.entry(AxisType.ELEMENT, game.elements.get(i)));
            g.drawString(font, name, lx + 10, ly + i * 12, i == selected ? 0xFFFFFFFF : TEXT, false);
        }
        // The pairs, in two columns, stopping above the strain meter (its label sits at py + 118).
        int ry = ly + game.rings() * 12 + 4, rows = Math.max(1, (py + 116 - ry) / 10), n = 0;
        for (int i = 0; i < game.rings(); i++) {
            for (int j = i + 1; j < game.rings(); j++) {
                if (!game.clashes(i, j) && !game.synergise(i, j)) continue;
                if (n < rows * 2) {
                    boolean clash = game.clashes(i, j);
                    g.drawString(font, (i + 1) + (clash ? " ✕ " : " ↔ ") + (j + 1), lx + (n / rows) * 40, ry + (n % rows) * 10, clash ? BAD : GOOD, false);
                }
                n++;
            }
        }
        meter(g, px + 175, py + 150, 70, game.stability(), GOOD, Component.translatable("screen.relicforge.workshop.stability",
                Math.round(game.stability() * 100) + "%"));
        meter(g, px + 10, py + 186, 150, game.progress(), MUTED, Component.translatable("screen.relicforge.workshop.time"));
        // rf516: where on the clock the twist comes.
        var run = game.twistRun();
        if (run.any() && run.twist != com.jams.relicforge.core.workshop.Twist.LUCKY) {
            int mx0 = px + 10 + (int) (150.0 * run.start / ResonanceGame.DURATION), mx1 = px + 10 + (int) (150.0 * (run.start + run.length) / ResonanceGame.DURATION);
            g.fill(mx0, py + 184, Math.max(mx0 + 1, mx1), py + 185, colour(twist));
            g.fill(mx0, py + 182, mx0 + 1, py + 194, colour(twist));
        }
        if (game.strain() > 0) meter(g, px + 175, py + 128, 70, game.strain(), BAD, Component.translatable("screen.relicforge.workshop.strain"));
    }

    /** Relic forging rework (R6 A): the Attunement Circle's standing stones, or -1 for an altar that plays as it always did. */
    private static int stones(java.util.List<String> o) {
        int i = o.indexOf("@stones");
        if (i < 0 || i + 1 >= o.size()) return -1;
        try {
            return Integer.parseInt(o.get(i + 1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Override
    protected com.jams.relicforge.core.workshop.bench.Surfaces.Kind sceneSurface() {
        return com.jams.relicforge.core.workshop.bench.Surfaces.Kind.STONE;
    }
}
