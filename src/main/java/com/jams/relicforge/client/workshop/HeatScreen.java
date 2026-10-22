package com.jams.relicforge.client.workshop;

import com.jams.relicforge.core.workshop.HeatGame;
import com.jams.relicforge.network.ForgeFxPacket;
import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The Bellows Furnace: pump (click the bellows, or Space) to hold the needle in the glowing band.
 * The band wanders up and down the gauge; follow it (its next two seconds show faintly to the right,
 * rf191). Its white-hot middle counts extra. Embers flicker and crackle a second before a flare. The
 * gauge runs to 1.2; past the red line the work starts to melt, and the meltdown meter fills.
 */
public class HeatScreen extends WorkshopScreen {
    private static final double TOP = 1.2;
    private final HeatGame game;
    private int pumpAnim, lastFx = -10;
    /** rf489: an alloy's materials in melt order (empty for one material), their colours and the items they are. */
    private final List<String> melts;
    private final int[] tints;
    private final List<net.minecraft.world.item.ItemStack> icons = new java.util.ArrayList<>();
    private int lastPhase;

    public HeatScreen(StageOpenPacket open) {
        super(open);
        melts = open.stage() == com.jams.relicforge.core.workshop.Stage.HEAT ? open.options() : List.of();
        game = melts.size() > 1 ? HeatGame.alloy(open.volatility(), window, open.seed(), melts.size())
                : new HeatGame(open.volatility(), window, open.seed());
        tints = new int[melts.size()];
        for (int i = 0; i < melts.size(); i++) {
            var m = com.jams.relicforge.RelicContent.artifacts().material(melts.get(i)).orElse(null);
            tints[i] = m == null ? 0xF2C14E : m.tint() & 0xFFFFFF;
            var item = m == null ? null : net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                    net.minecraft.resources.ResourceLocation.tryParse(m.repair()));
            icons.add(item == null ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(item));
        }
    }

    /** The band's colour: the furnace's gold, or the melting material's own (rf489). */
    private int bandColour(int phase) {
        return melts.size() > 1 ? lerpColour(0xF2C14E, tints[phase], 0.65) & 0xFFFFFF : 0xF2C14E;
    }

    private void pump() {
        if (finished() || game.done()) return;
        game.pump();
        pumpAnim = 6;
        sound(SoundEvents.FIRECHARGE_USE, 1.5f + (float) Math.random() * 0.2f, 0.15f);
        if (ticks() - lastFx >= 3) {
            fx(ForgeFxPacket.Kind.PUMP);
            lastFx = ticks();
        }
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        game.tick();
        if (pumpAnim > 0) pumpAnim--;
        // rf489: the next material starts to take: the fire roars up a note.
        if (game.phase() != lastPhase) {
            lastPhase = game.phase();
            sound(SoundEvents.BLAZE_SHOOT, 0.7f + 0.15f * lastPhase, 0.35f);
            fx(ForgeFxPacket.Kind.PUMP);
        }
        if (game.meltdown() > 0.3 && ticks() % 10 == 0) {
            fx(ForgeFxPacket.Kind.OVERHEAT);
            hit(0.3f);
            sound(SoundEvents.LAVA_POP, 0.8f, 0.6f);
        }
        if (game.inBand() && ticks() % 20 == 0) sound(SoundEvents.FIRE_AMBIENT, game.inCore() ? 1.6f : 1.2f, 0.4f);
        // The tell: a crackle as a flare gathers.
        if (game.flareIn() == HeatGame.TELL) sound(SoundEvents.CAMPFIRE_CRACKLE, 1.3f, 0.9f);
        if (game.flareIn() > 0 && game.flareIn() % 6 == 0) sound(SoundEvents.FIRE_AMBIENT, 1.8f, 0.5f);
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
            pump();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) {
            pump();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // The gauge: a tall column, cold at the bottom.
        int gx = px + 30, gy = py + 26, gw = 22, gh = 130;
        g.fill(gx - 2, gy - 2, gx + gw + 2, gy + gh + 2, FRAME);
        for (int i = 0; i < gh; i++) {
            double t = (gh - i) / (double) gh * TOP;
            g.fill(gx, gy + i, gx + gw, gy + i + 1, lerpColour(0x1A130D, 0x3A1A10, t));
        }
        int bandTop = gy + (int) ((1 - game.high() / TOP) * gh), bandBottom = gy + (int) ((1 - game.low() / TOP) * gh);
        int band = bandColour(game.phase());
        g.fill(gx, bandTop, gx + gw, bandBottom, game.inBand() ? 0xC0000000 | band : 0x80000000 | lerpColour(band, 0x5A3A1A, 0.4) & 0xFFFFFF);
        // The white-hot core of the band.
        double coreHalf = game.half / 3;
        int coreTop = gy + (int) ((1 - (game.centre() + coreHalf) / TOP) * gh), coreBottom = gy + (int) ((1 - (game.centre() - coreHalf) / TOP) * gh);
        g.fill(gx, coreTop, gx + gw, Math.max(coreTop + 1, coreBottom), game.inCore() ? 0xE0FFF8E0 : 0x60FFF0C8);
        // Where the band is heading: its next two seconds, fading out to the right.
        int ax = gx + gw + 3;
        for (int k = 1; k <= 20; k++) {
            double c = game.centreAt(game.ticks() + k * 2);
            int t0 = gy + (int) ((1 - (c + game.half) / TOP) * gh), t1 = gy + (int) ((1 - (c - game.half) / TOP) * gh);
            int alpha = (int) (0x70 * (1 - k / 21.0));
            g.fill(ax + k - 1, t0, ax + k, t1, alpha << 24 | bandColour(game.phaseAt(game.ticks() + k * 2)));
        }
        // rf489: the clutch, lowest melting point at the foot: what's melting now sits beside the band, the rest dimmed.
        for (int i = 0; i < icons.size(); i++) {
            int iy = gy + gh - 18 - i * 20;
            boolean now = i == game.phase(), done = i < game.phase();
            g.fill(gx - 22, iy - 1, gx - 4, iy + 17, now ? 0xFF000000 | tints[i] : done ? 0x60303030 : 0x40000000);
            g.renderItem(icons.get(i), gx - 21, iy);
            if (!now) g.fill(gx - 22, iy - 1, gx - 4, iy + 17, 0x90000000);
        }
        int melt = gy + (int) ((1 - HeatGame.MELT / TOP) * gh);
        g.fill(gx - 4, melt, gx + gw + 4, melt + 1, BAD);
        double temp = Math.min(TOP, game.temperature());
        int fillTop = gy + (int) ((1 - temp / TOP) * gh);
        g.fill(gx + 7, fillTop, gx + gw - 7, gy + gh, lerpColour(0xFF8A2010, 0xFFFFF2C0, temp / TOP));
        g.fill(gx - 6, fillTop - 1, gx + gw + 6, fillTop + 1, 0xFFFFFFFF);

        // A flare gathering: the embers at the gauge's foot flicker brighter as it nears.
        if (game.flareIn() >= 0) {
            float near = 1 - game.flareIn() / (float) HeatGame.TELL;
            for (int i = 0; i < 3 + (int) (near * 8); i++) {
                int ex = gx - 2 + (int) (Math.random() * (gw + 4)), ey = gy + gh - 2 - (int) (Math.random() * (6 + near * 26));
                g.fill(ex, ey, ex + 2, ey + 2, Math.random() < near ? 0xFFFFF2A0 : EMBER);
            }
            text(g, Component.translatable("screen.relicforge.workshop.flare"), gx - 6, gy + gh + 6, 62, lerpColour(WARN, BAD, near));
        }

        // The bellows: squashes on each pump.
        int bx = px + 90, by = py + 60, squash = pumpAnim * 3;
        int top = by + squash, bottom = by + 60;
        g.fill(bx, top, bx + 70, top + 6, 0xFF6B4A2B);
        g.fill(bx + 4, top + 6, bx + 66, bottom - 6, 0xFF7A2E22);
        for (int y = top + 10; y < bottom - 8; y += 6) g.fill(bx + 4, y, bx + 66, y + 1, 0xFF4E1C16);
        g.fill(bx, bottom - 6, bx + 70, bottom, 0xFF6B4A2B);
        g.fill(bx + 70, bottom - 12, bx + 100, bottom - 8, 0xFF8C8C8C);
        g.fill(bx + 30, top - 16, bx + 36, top, 0xFF5A3A22);
        // Flames from the nozzle, taller when hot.
        int flames = (int) (game.temperature() * 18);
        for (int i = 0; i < flames; i++) {
            int fx = bx + 102 + (int) (Math.random() * 14), fy = bottom - 10 - (int) (Math.random() * (6 + game.temperature() * 30));
            g.fill(fx, fy, fx + 2, fy + 2, Math.random() < 0.5 ? EMBER : 0xFFFFE08A);
        }

        meter(g, px + 90, py + 146, 150, game.purity(), GOOD, Component.translatable("screen.relicforge.workshop.purity",
                Math.round(game.purity() * 100) + "%"));
        meter(g, px + 90, py + 170, 150, game.progress(), MUTED, Component.translatable("screen.relicforge.workshop.time"));
        if (game.meltdown() > 0) {
            meter(g, px + 90, py + 36, 150, game.meltdown(), BAD, Component.translatable("screen.relicforge.workshop.melting"));
        }
    }
}
