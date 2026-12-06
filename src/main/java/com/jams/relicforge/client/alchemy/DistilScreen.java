package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.alchemy.DistilGame;
import com.jams.relicforge.core.alchemy.scene.AlembicScene;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The Alembic (rf113): set the flame with the lever (drag it, scroll, or W/S); the still drips into the waste jar
 * first. When the drips run clear, swap to the flask (Swap, or Space); when they turn brown, swap again to end the
 * run. Too much flame and the still bumps, spitting cloudy drops into the catch. The panel is {@link AlembicScene}
 * (rf210); this screen feeds it input and plays its sounds.
 */
public class DistilScreen extends LabScreen {
    private final AlembicScene scene;
    private final DistilGame game;
    private boolean dragLever;

    public DistilScreen(LabOpenPacket open) {
        super(open);
        scene = new AlembicScene(open.volatility(), window, open.seed(), open.colour());
        game = scene.game();
        panelH = AlembicScene.H;
    }

    @Override
    protected void init() {
        super.init();
        int[] b = AlembicScene.SWAP;
        addRenderableWidget(button(Component.translatable("screen.relicforge.alchemy.swap"), x -> swap(), px + b[0], py + b[1], b[2], b[3]));
    }

    private void swap() {
        if (finished() || game.done()) return;
        scene.swap();
        cues();
    }

    // The still has no bowl to circle: the lever is dragged instead.
    @Override
    protected int bowlX() {
        return -1000;
    }

    @Override
    protected int bowlY() {
        return -1000;
    }

    @Override
    protected int bowlR() {
        return 0;
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        scene.tick();
        cues();
    }

    private void cues() {
        for (AlembicScene.Cue cue : scene.cues()) {
            switch (cue) {
                // Clearer drips ring higher.
                case DRIP -> {
                    fx(com.jams.relicforge.network.ForgeFxPacket.Kind.LAB_DRIP);
                    sound(SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 1.2f + (float) game.heat() * 0.3f + (float) (1 - game.cloud()) * 0.3f, 0.25f);
                }
                case BUMP -> {
                    hit(0.2f);
                    sound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.6f, 0.4f);
                }
                case FIRE -> sound(SoundEvents.FIRE_AMBIENT, 1f, 0.3f);
                case SWAP -> sound(SoundEvents.GLASS_PLACE, 1.2f, 0.6f);
                case DONE -> send(game.score(), 0, Component.translatable("screen.relicforge.workshop.result",
                        Component.translatable("alchemy.relicforge.measure.distil"), Math.round(game.score() * 100) + "%"), game.report());
            }
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            swap();
            return true;
        }
        if (key == GLFW.GLFW_KEY_W || key == GLFW.GLFW_KEY_UP) {
            if (!finished()) game.flame(game.flame() + 0.1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_S || key == GLFW.GLFW_KEY_DOWN) {
            if (!finished()) game.flame(game.flame() - 0.1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        int lx = px + AlembicScene.LEVER_X;
        if (button == 0 && Math.abs(x - lx) <= 10 && y >= py + AlembicScene.LEVER_TOP - 6 && y <= py + AlembicScene.LEVER_BOTTOM + 6) {
            dragLever = true;
            setLever(y);
            return true;
        }
        return super.clicked(x, y, button);
    }

    @Override
    protected boolean dragged(double x, double y, int button, double dx, double dy) {
        if (dragLever) {
            setLever(y);
            return true;
        }
        return super.dragged(x, y, button, dx, dy);
    }

    @Override
    protected boolean released(double x, double y, int button) {
        dragLever = false;
        return super.released(x, y, button);
    }

    @Override
    protected boolean scrolled(double x, double y, double delta) {
        if (!finished()) game.flame(game.flame() + delta * 0.05);
        return true;
    }

    private void setLever(double y) {
        if (!finished()) scene.lever(y - py);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawScene(g, scene, partialTick);
    }
}
