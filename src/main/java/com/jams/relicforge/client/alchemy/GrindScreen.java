package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.core.alchemy.scene.MortarScene;
import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Instrument family. The Mortar (rf113): circle the pestle in the bowl (hold the mouse and circle, or hold A/D) at a steady pace and
 * watch the dial; tip the reagent out (Tip, or Space) with the needle in the green band, best in its gold heart.
 * Wild circles scatter powder over the rim; past the band the powder scorches. The panel is {@link MortarScene}
 * (rf210); this screen feeds it input and plays its sounds.
 */
public class GrindScreen extends LabScreen {
    private final MortarScene scene;
    private final GrindGame game;

    public GrindScreen(LabOpenPacket open) {
        super(open);
        scene = new MortarScene(open.values(), window, reagentNames(), reagentIcons(), open.colour());
        game = scene.game();
        panelH = MortarScene.H;
    }

    @Override
    protected void init() {
        super.init();
        int[] b = MortarScene.TIP;
        addRenderableWidget(button(Component.translatable("screen.relicforge.alchemy.tip"), x -> tipOut(), px + b[0], py + b[1], b[2], b[3]));
    }

    private void tipOut() {
        if (finished() || game.done()) return;
        scene.tip();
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
        double going = circling();
        scene.tick(going);
        if (Math.abs(going) > 0.05 && ticks() % 10 == 0) fx(com.jams.relicforge.network.ForgeFxPacket.Kind.LAB_GRIND);
        cues();
    }

    private void cues() {
        for (MortarScene.Cue cue : scene.cues()) {
            switch (cue) {
                case GRIND -> sound(SoundEvents.GRINDSTONE_USE, 1.4f + (float) game.fineness() * 0.4f, 0.12f);
                case SCATTER -> sound(SoundEvents.SAND_BREAK, 1.3f, 0.3f);
                case BAND -> sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.2f, 0.25f);
                case HEART -> sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.7f, 0.5f);
                case PAST -> sound(SoundEvents.LAVA_POP, 1.2f, 0.4f);
                case TIP_PERFECT -> {
                    sound(SoundEvents.SAND_PLACE, 1.0f, 0.6f);
                    sound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6f, 0.55f);
                }
                case TIP_GOOD -> sound(SoundEvents.SAND_PLACE, 0.9f, 0.6f);
                case TIP_POOR -> sound(SoundEvents.GRAVEL_PLACE, 0.8f, 0.6f);
                case SCORCHED -> {
                    hit(0.5f);
                    sound(SoundEvents.FIRE_EXTINGUISH, 1.2f, 0.6f);
                }
                case DONE -> {
                    sound(SoundEvents.BREWING_STAND_BREW, 1.2f, 0.6f);
                    send(game.score(), game.scorched() ? 1 : 0, Component.translatable("screen.relicforge.workshop.result",
                            Component.translatable("alchemy.relicforge.measure.grind"), Math.round(game.score() * 100) + "%"), game.report());
                }
            }
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            tipOut();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        drawScene(g, scene, partialTick);
    }
}
