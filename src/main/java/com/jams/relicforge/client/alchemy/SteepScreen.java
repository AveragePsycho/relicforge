package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.alchemy.SteepGame;
import com.jams.relicforge.core.alchemy.scene.CrucibleScene;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The Crucible (rf113): the brew swirls round the colour wheel; drop the next reagent in (Drop, or Space) as the
 * pointer passes its window, best in the gold heart, which settles the foam. Stir (circle the mouse in the pot, or
 * hold A/D) to keep the foam down, or the pot boils over. The panel is {@link CrucibleScene} (rf210); this screen
 * feeds it input and plays its sounds.
 */
public class SteepScreen extends LabScreen {
    private final CrucibleScene scene;
    private final SteepGame game;

    public SteepScreen(LabOpenPacket open) {
        super(open);
        scene = new CrucibleScene(open.values(), open.volatility(), open.clashes(), window, open.seed(), reagentNames(), reagentIcons(), open.colour());
        game = scene.game();
        panelH = CrucibleScene.H;
    }

    @Override
    protected void init() {
        super.init();
        int[] b = CrucibleScene.DROP;
        addRenderableWidget(button(Component.translatable("screen.relicforge.alchemy.drop"), x -> drop(), px + b[0], py + b[1], b[2], b[3]));
    }

    private void drop() {
        if (finished() || game.done()) return;
        scene.drop();
        cues();
    }

    @Override
    protected int bowlX() {
        return px + scene.bowlX();
    }

    @Override
    protected int bowlY() {
        return py + scene.bowlY();
    }

    @Override
    protected int bowlR() {
        return scene.bowlR();
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        feedTool(scene);
        scene.tick(circling());
        cues();
    }

    private void cues() {
        for (CrucibleScene.Cue cue : scene.cues()) {
            switch (cue) {
                case BUBBLE -> sound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 0.8f + (float) game.foam() * 0.6f, 0.2f + (float) game.foam() * 0.4f);
                case WINDOW -> sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.3f, 0.2f);
                case HEART -> sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.8f, 0.35f);
                case DROP -> sound(SoundEvents.GENERIC_SPLASH, 1.4f, 0.35f);
                case DROP_PERFECT -> {
                    sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 0.7f);
                    sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.7f, 0.4f);
                }
                case DROP_GOOD -> sound(SoundEvents.BREWING_STAND_BREW, 1.2f, 0.5f);
                case DROP_POOR -> sound(SoundEvents.LAVA_EXTINGUISH, 1.0f, 0.5f);
                case FOAM_WARN -> sound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.4f, 0.6f);
                case BOIL_OVER -> {
                    hit(0.6f);
                    sound(SoundEvents.LAVA_EXTINGUISH, 0.8f, 0.9f);
                }
                case DONE -> send(game.score(), 0, Component.translatable("screen.relicforge.workshop.result",
                        Component.translatable("alchemy.relicforge.measure.steep"), Math.round(game.score() * 100) + "%"), game.report());
            }
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            drop();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawScene(g, scene, partialTick);
    }
}
