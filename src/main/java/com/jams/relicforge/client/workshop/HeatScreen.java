package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Instrument family. The Bellows Furnace: pump (click the bellows, or Space) to hold the needle in the glowing band.
 * The band wanders up and down the gauge; follow it (its next two seconds show faintly to the right,
 * rf191). Its white-hot middle counts extra. Embers flicker and crackle a second before a flare. The
 * gauge runs to 1.2; past the red line the work starts to melt, and the meltdown meter fills.
 * rf516 twists: a golden ember glows in the band (hold the needle on it, the gold fills as you do), or the fire roars
 * and a backdraft throws the band up or down the gauge (the preview shows where).
 */
public class HeatScreen extends WorkshopScreen {
    private static final double TOP = 1.2;
    private HeatGame game;
    private int pumpAnim, lastFx = -10;
    /** rf490: an alloy's materials in melt order (empty for one material), their colours and the items they are. */
    private List<String> melts;
    private int[] tints;
    private final List<net.minecraft.world.item.ItemStack> icons = new java.util.ArrayList<>();
    private int lastPhase;
    /** Minigame visual pass: the kiln, its bellows and pyrometer, drawn in core so previews match. */
    private final com.jams.relicforge.core.workshop.view.MeltView view = new com.jams.relicforge.core.workshop.view.MeltView(open.seed());

    public HeatScreen(StageOpenPacket open) {
        super(open);
        restart(open.stage() == com.jams.relicforge.core.workshop.Stage.HEAT ? open.options() : List.of(), open.volatility());
    }

    /** Expandable stations: whether the kiln has a spy glass in its wall. */
    protected boolean spyGlass() {
        return false;
    }

    /** Expandable stations: how many bellows the kiln has (a plain furnace has its one). */
    protected int bellows() {
        return 1;
    }

    /** rf750: (re)builds the melt for a charge: its materials in melt order and their volatility (the Casting Forge's load). */
    protected void restart(List<String> melts, double volatility) {
        this.melts = melts;
        game = (melts.size() > 1 ? HeatGame.alloy(volatility, window, open.seed(), melts.size())
                : new HeatGame(volatility, window, open.seed())).twist(twist).bellows(bellows());
        icons.clear();
        lastPhase = 0;
        tints = new int[melts.size()];
        for (int i = 0; i < melts.size(); i++) {
            var m = com.jams.relicforge.RelicContent.artifacts().material(melts.get(i)).orElse(null);
            tints[i] = ForgeKit.rgb(m == null ? ForgeKit.Workshop.MOLTEN : m.tint());
            var item = m == null ? null : net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                    net.minecraft.resources.ResourceLocation.tryParse(m.repair()));
            icons.add(item == null ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(item));
        }
        List<com.jams.relicforge.core.guide.Icon> marks = new java.util.ArrayList<>();
        for (var st : icons) {
            var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(st.getItem());
            marks.add(com.jams.relicforge.core.guide.Icon.of(id == null || st.isEmpty() ? "minecraft:barrier" : id.toString()));
        }
        view.alloy(melts.size() > 1 ? tints : new int[0], melts.size() > 1 ? marks : List.of());
    }

    /** Relic forging rework: a relic's lumen melts violet-white. */
    protected boolean lumen() {
        return false;
    }

    /** The band's colour: the furnace's gold, or the melting material's own (rf490). */
    private int bandColour(int phase) {
        return ForgeKit.rgb(melts.size() > 1 ? lerpColour(ForgeKit.rgb(ForgeKit.Workshop.MOLTEN), tints[phase], 0.65) : ForgeKit.Workshop.MOLTEN);
    }

    @Override
    protected com.jams.relicforge.core.workshop.TwistRun twistRun() {
        return game.twistRun();
    }

    /** rf799: the hand on the bellows (mouse or Space held): squeezed they blow, let go they breathe back in. */
    private boolean mouseDown, spaceDown;

    private void bellowsTick() {
        boolean held = (mouseDown || spaceDown) && !holdGame();
        double before = game.air();
        game.squeeze(held);
        boolean blowing = held && before > 1e-6;
        view.squeezed(1 - game.air(), blowing);
        if (blowing) {
            pumpAnim = 6;
            // The start of a stroke whooshes, deeper the fuller the bellows; the rest of it hisses on.
            if (before - game.air() > 0 && (before > 0.99 || ticks() % 2 == 0)) {
                sound(com.jams.relicforge.registry.ModSounds.forge("bellows"), 1.1f + (float) (1 - before) * 0.8f, 0.08f + 0.12f * (float) before);
            }
            if (ticks() - lastFx >= 3) {
                fx(ForgeFxPacket.Kind.PUMP);
                lastFx = ticks();
            }
        } else if (held && ticks() % 6 == 0) {
            // Shut and empty: nothing left to give until it's let go.
            sound(com.jams.relicforge.registry.ModSounds.forge("treadle"), 0.7f, 0.12f);
        }
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        bellowsTick();
        game.tick();
        view.tick(game, scene());
        if (pumpAnim > 0) pumpAnim--;
        // rf490: the next material starts to take: the fire roars up a note.
        if (game.phase() != lastPhase) {
            lastPhase = game.phase();
            sound(com.jams.relicforge.registry.ModSounds.forge("flare"), 0.7f + 0.15f * lastPhase, 0.35f);
            fx(ForgeFxPacket.Kind.PUMP);
        }
        if (game.meltdown() > 0.3 && ticks() % 10 == 0) {
            fx(ForgeFxPacket.Kind.OVERHEAT);
            hit(0.3f);
            sound(com.jams.relicforge.registry.ModSounds.forge("drip"), 0.8f, 0.6f);
        }
        if (game.inBand() && ticks() % 20 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("fire"), game.inCore() ? 1.6f : 1.2f, 0.4f);
        // The tell: a crackle as a flare gathers.
        if (game.flareIn() == HeatGame.TELL) sound(SoundEvents.CAMPFIRE_CRACKLE, 1.3f, 0.9f);
        if (game.flareIn() > 0 && game.flareIn() % 6 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("fire"), 1.8f, 0.5f);
        // rf516: the backdraft's roar, then the blast as the band is thrown; the ember's chime, and a twinkle while held.
        if (game.backdraftIn() == HeatGame.TELL) sound(com.jams.relicforge.registry.ModSounds.forge("flare"), 0.5f, 0.9f);
        if (game.backdraftIn() > 0 && game.backdraftIn() % 4 == 0) sound(com.jams.relicforge.registry.ModSounds.forge("fire"), 0.6f, 0.8f);
        if (game.backdraftIn() == 0) {
            sound(SoundEvents.GENERIC_EXPLODE, 1.6f, 0.3f);
            hit(0.7f);
            fx(ForgeFxPacket.Kind.OVERHEAT);
        }
        var run = game.twistRun();
        if (run.twist == com.jams.relicforge.core.workshop.Twist.GOLDEN_EMBER && game.ticks() == run.start + 1) {
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.8f, 1f);
        }
        if (game.ember() && run.open() && game.onEmber() && ticks() % 4 == 0) {
            sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f + 0.8f * (float) run.toward(), 0.25f);
        }
        if (game.done()) {
            Component text = game.disaster() ? Component.translatable("screen.relicforge.workshop.meltdown")
                    : Component.translatable("screen.relicforge.workshop.result", Component.translatable("workshop.relicforge.measure.heat"),
                    Math.round(game.purity() * 100) + "%");
            if (game.disaster()) hit(1.0f);
            send(game.disaster(), game.purity(), 0, "", List.of(), melts.size() > 1 ? game.melts() : List.of(), 0, text, game.report());
        }
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY, int button) {
        if (super.clicked(mouseX, mouseY, button)) return true;
        if (button == 0) {
            mouseDown = true;
            return true;
        }
        return false;
    }

    @Override
    protected boolean released(double mouseX, double mouseY, int button) {
        if (button == 0) mouseDown = false;
        return super.released(mouseX, mouseY, button);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) spaceDown = false;
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public void removed() {
        mouseDown = spaceDown = false;
        super.removed();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            spaceDown = true;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        view.spyGlass(spyGlass()).lumen(lumen()).twistColour(colour(twist));
        view.draw(canvas(g, mouseX, mouseY), scene(), game, partialTick, ticks() + partialTick);
    }
}
