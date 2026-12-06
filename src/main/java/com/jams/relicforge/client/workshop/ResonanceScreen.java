package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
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
 * Instrument family. The Resonance Altar: one ring per element, each with a notch. Turn the selected ring (drag,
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
    private final com.jams.relicforge.core.workshop.view.ResonanceView view = new com.jams.relicforge.core.workshop.view.ResonanceView(open.seed());

    public ResonanceScreen(StageOpenPacket open) {
        super(open);
        game = new ResonanceGame(open.elements(), RelicContent.synergies(), window, open.seed()).circle(open.rigOf()).steady(stones(open.options())).twist(twist);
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
        return com.jams.relicforge.core.workshop.view.ResonanceView.cx(scene());
    }

    private int cy() {
        return com.jams.relicforge.core.workshop.view.ResonanceView.cy(scene());
    }

    private double radius(int ring) {
        return com.jams.relicforge.core.workshop.view.ResonanceView.radius(ring);
    }

    private int[] colours() {
        int[] c = new int[game.rings()];
        for (int i = 0; i < c.length; i++) c[i] = ForgeKit.BLACK | ElementStyle.of(game.elements.get(i)).color();
        return c;
    }

    /** The Soul Font's looks (blue slate, cold light) over the altar's. */
    protected boolean soulLook() {
        return false;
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
        view.tick(game, colours(), scene());
        for (int i = 0; i < game.rings(); i++) {
            boolean aligned = game.alignment(i) >= 0.85;
            if (aligned && !chimed[i]) {
                sound(com.jams.relicforge.registry.ModSounds.forge("ring_true"), 0.9f + i * 0.15f, 0.8f);
                fx(ForgeFxPacket.Kind.RING);
            }
            chimed[i] = aligned;
        }
        // The hum: each ring's note in turn, sharp or flat as it's out of line.
        int beat = ticks() % 24;
        if (beat % 6 == 0 && beat / 6 < game.rings()) {
            int i = beat / 6;
            sound(com.jams.relicforge.registry.ModSounds.forge("ring"), (float) game.pitch(i), 0.25f + 0.25f * (float) game.alignment(i));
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
        view.draw(canvas(g, mouseX, mouseY), scene(), game, colours(), selected, soulLook(), partialTick, ticks() + partialTick);
        // The legend: each ring's element, and who clashes or sings with whom.
        int lx = scene()[0] + 172, ly = scene()[1] + 8;
        for (int i = 0; i < game.rings(); i++) {
            int colour = ForgeKit.BLACK | ElementStyle.of(game.elements.get(i)).color();
            g.fill(lx, ly + i * 12 + 1, lx + 6, ly + i * 12 + 7, colour);
            Component name = Component.literal((i + 1) + " ").append(RelicItem.entry(AxisType.ELEMENT, game.elements.get(i)));
            g.drawString(font, name, lx + 10, ly + i * 12, i == selected ? ForgeKit.WHITE : TEXT, false);
        }
        // The pairs, in two columns, stopping above the strain meter (its label sits at py + 118).
        int ry = ly + game.rings() * 12 + 4, rows = Math.max(1, (scene()[1] + 128 - ry) / 10), n = 0;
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
}
