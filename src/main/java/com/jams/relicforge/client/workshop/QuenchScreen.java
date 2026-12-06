package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.Medium;
import com.jams.relicforge.core.workshop.QuenchGame;
import com.jams.relicforge.network.StageOpenPacket;
import com.jams.relicforge.workshop.WorkpieceNbt;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Instrument family. The Quench Trough: an interrupted quench. Pick a medium; the work hangs in the tongs over the
 * trough. Hold the mouse or Space to dip it, let go to lift it. Under the surface the skin cools
 * fast and runs ahead of the core; lifted, the core's heat soaks back and the gap closes. The top
 * gauge is that gap with the medium's line on it: past the line the work strains, and strain is
 * brittleness. The bar under it is the core falling through the hardening band; the faster it
 * falls, the harder the work sets. It ends when the core leaves the band.
 * rf516 twists: a golden draw (a gold stretch on the gap gauge just under the line; ride the gap in it) or a cold snap
 * (the bath frosts over and bites far harder for three seconds).
 */
public class QuenchScreen extends WorkshopScreen {
    private static final int TROUGH_W = 170, TROUGH_H = 64;
    /** The gap gauge runs from 0 to this. */
    private static final double GAP_SCALE = 0.4;

    private QuenchGame game;
    private Medium medium;
    private final List<Button> mediumButtons = new ArrayList<>();
    private final List<float[]> bubbles = new ArrayList<>(), steam = new ArrayList<>();
    private final Random random = new Random();
    private boolean spaceHeld;
    /** rf799: the tongs follow the mouse down into the bath and up out of it. Space still dips from the keyboard, and
     * then the mouse stands aside until it moves again. */
    private boolean keyMode;
    private double handDepth, handSide, lastMouseX = Double.NaN, lastMouseY = Double.NaN;
    /** 0 lifted, 1 under: eases toward where the tongs are. */
    private float depth, lastDepth;
    private double lastStrain;
    private float plungeFlash;
    /** Minigame visual pass: the trough, the bath and the work in the tongs, drawn in core. */
    private final com.jams.relicforge.core.workshop.view.QuenchView view = new com.jams.relicforge.core.workshop.view.QuenchView(open.seed());

    public QuenchScreen(StageOpenPacket open) {
        super(open);
        panelW = 280;
        panelH = 224;
    }

    @Override
    protected void init() {
        super.init();
        mediumButtons.clear();
        if (game != null) return;
        List<String> ids = open.options();
        int w = 84, gap = 6, x0 = px + (panelW - ids.size() * w - (ids.size() - 1) * gap) / 2;
        for (int i = 0; i < ids.size(); i++) {
            Medium m = Medium.byId(ids.get(i));
            Button b = button(Component.translatable("workshop.relicforge.medium." + m.id()), btn -> start(m), x0 + i * (w + gap), py + 36, w, 18);
            mediumButtons.add(addRenderableWidget(tip(b, Component.translatable("workshop.relicforge.medium." + m.id() + ".desc"))));
        }
    }

    private void start(Medium m) {
        medium = m;
        game = new QuenchGame(m, open.heat(), window, QuenchGame.Trough.of(open.rigOf())).twist(twist, open.seed());
        for (Button b : mediumButtons) removeWidget(b);
        mediumButtons.clear();
        spaceHeld = false;
        sound(SoundEvents.BUCKET_FILL, 1f, 0.6f);
    }

    @Override
    protected com.jams.relicforge.core.workshop.TwistRun twistRun() {
        return game == null ? null : game.twistRun();
    }

    /** Whether the hand has the work under: lowered past the surface (a little slack either way, so it doesn't chatter
     * at the waterline), or Space held. */
    private boolean under() {
        if (keyMode) return spaceHeld;
        boolean in = game != null && game.dipped();
        return in ? handDepth > 0.42 : handDepth > 0.58;
    }

    /** Dips while the work is held under, lifts when it's raised clear. */
    private void steer() {
        if (game == null || finished() || game.done() || holdGame()) return;
        boolean was = game.dipped();
        game.dip(under());
        if (game.dipped() != was) splash(game.dipped());
    }

    private void splash(boolean in) {
        if (game != null) view.plunged(in, game.skin(), medium);
        if (in) {
            sound(com.jams.relicforge.registry.ModSounds.forge("quench"), 1f + random.nextFloat() * 0.2f, 0.7f);
            sound(SoundEvents.GENERIC_SPLASH, 1.3f, 0.4f);
            plungeFlash = Math.max(plungeFlash, 0.35f);
            for (int i = 0; i < 8; i++) steam.add(new float[]{(random.nextFloat() - 0.5f) * 70, 0, 0, 16 + random.nextInt(12)});
        } else {
            sound(com.jams.relicforge.registry.ModSounds.forge("hiss"), 1.5f, 0.3f);
        }
    }

    private void conclude() {
        sound(com.jams.relicforge.registry.ModSounds.forge("hiss"), 1f, 0.7f);
        hit(0.4f);
        send(false, game.score(), 0, "", List.of(), List.of(), medium.ordinal(), game.toggles(), List.of(),
                Component.translatable("screen.relicforge.workshop.quenched", pct(game.hardness()), pct(game.brittleness())), game.report());
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    @Override
    protected void tickGame() {
        plungeFlash *= 0.8f;
        lastDepth = depth;
        tickFx();
        view.tick(game, medium, open.heat(), scene());
        if (game == null || finished()) return;
        boolean was = game.dipped();
        boolean snapWas = game.coldSnap(), drawWas = game.goldenDraw();
        // The tongs follow the hands from the moment the game starts (input during the wheel waited).
        if (game.ticks() == 0) game.dip(under());
        steer();
        game.tick();
        // Plan 01 phase B: the Quench Hoist lets its hook down while the work is under.
        if (game.dipped() && ticks() % 10 == 0) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.DIP);
        // rf516: the bath freezing over, and thawing; the golden draw's chime and its twinkle while the gap rides in it.
        if (game.coldSnap() && !snapWas) {
            sound(SoundEvents.PLAYER_HURT_FREEZE, 1.2f, 0.8f);
            sound(SoundEvents.GLASS_BREAK, 1.6f, 0.4f);
            hit(0.4f);
        }
        if (!game.coldSnap() && snapWas) sound(SoundEvents.POWDER_SNOW_BREAK, 1.2f, 0.6f);
        if (game.goldenDraw() && !drawWas) sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.8f, 1f);
        if (game.goldenDraw() && game.inDraw() && ticks() % 4 == 0) {
            sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f + 0.8f * (float) game.twistRun().toward(), 0.25f);
        }
        // Left hanging too long it drops in on its own.
        if (!was && game.dipped()) splash(true);
        depth += ((game.dipped() ? 1 : 0) - depth) * 0.45f;
        // Strain: the work groans, and the panel jolts with each crack.
        if (game.strain() - lastStrain > 0.004) {
            if (ticks() % 4 == 0) sound(SoundEvents.ANVIL_LAND, 1.8f + random.nextFloat() * 0.2f, 0.15f);
            hit(0.15f);
        }
        lastStrain = game.strain();
        // The hiss (rf191): rises in pitch and loudness as the gap nears the line, so it can be played by ear.
        double near = game.gap() / Math.max(1e-6, game.line());
        if (game.dipped() && near > QuenchGame.EASE * 0.8 && ticks() % 3 == 0) {
            sound(com.jams.relicforge.registry.ModSounds.forge("hiss"), 0.9f + (float) Math.min(1, near) * 0.9f, 0.08f + 0.25f * (float) Math.min(1.2, near));
        }
        if (game.dipped() && ticks() % 5 == 0) sound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.8f + random.nextFloat() * 0.4f, 0.35f);
        else if (!game.dipped() && ticks() % 10 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("fire"), 1.6f, 0.15f);
        if (game.done()) conclude();
    }

    /** Bubbles rise from the work while it's under; steam puffs drift up and fade. */
    private void tickFx() {
        bubbles.removeIf(b -> (b[1] -= b[2]) < 0);
        steam.removeIf(s -> --s[3] <= 0);
        for (float[] s : steam) {
            s[1] -= 0.8f;
            s[2] += 0.25f;
        }
        if (game != null && game.dipped() && !finished()) {
            // Boils harder the hotter the skin.
            int n = random.nextFloat() < game.skin() * 1.6 * medium.rate ? 2 : 1;
            for (int i = 0; i < n; i++) {
                bubbles.add(new float[]{(random.nextFloat() - 0.5f) * 56, 26, 0.8f + random.nextFloat() * 1.4f, 1 + random.nextInt(2)});
            }
            if (game.skin() > 0.3 && random.nextFloat() < game.skin() * 0.4) steam.add(new float[]{(random.nextFloat() - 0.5f) * 60, 0, 0, 12});
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && game != null) {
            spaceHeld = true;
            keyMode = true;
            steer();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            spaceHeld = false;
            steer();
            return true;
        }
        return super.keyReleased(key, scan, mods);
    }

    // --- drawing --------------------------------------------------------------------------------

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float time = ticks() + partialTick;
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            if (!Double.isNaN(lastMouseX)) keyMode = false;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }
        handDepth = keyMode ? (spaceHeld ? 1 : 0) : view.depthAt(scene(), mouseY);
        handSide = keyMode ? 0 : view.sideAt(scene(), mouseX);
        view.hand(game == null ? -1 : handDepth, handSide);
        view.draw(canvas(g, mouseX, mouseY), scene(), game, medium, open.heat(), QuenchGame.Trough.of(open.rigOf()), partialTick, time);
        if (game == null) centred(g, Component.translatable("screen.relicforge.workshop.medium"), px + panelW / 2, py + 26, TEXT);
    }

    @Override
    public void removed() {
        spaceHeld = false;
        super.removed();
    }
}
