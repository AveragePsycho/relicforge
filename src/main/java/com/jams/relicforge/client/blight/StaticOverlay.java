package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The Static (rf214): a faint grain over the screen while a Hive's Crown sees you (your relics' cooldowns run slow). */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class StaticOverlay {
    private StaticOverlay() {}

    private static final RandomSource RNG = RandomSource.create();

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("blight_static", StaticOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics graphics, float partial, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        if (mc.player == null) return;
        MobEffectInstance fx = mc.player.getEffect(ModEffects.BLIGHT_STATIC.get());
        if (fx == null) return;
        float fade = Math.min(1, fx.getDuration() / 20f);
        // A new grain every other tick, as on a screen losing its signal.
        RNG.setSeed((mc.player.tickCount / 2) * 0x9E3779B97F4A7C15L);
        int specks = width * height / 90;
        for (int i = 0; i < specks; i++) {
            int x = RNG.nextInt(width), y = RNG.nextInt(height);
            int v = 120 + RNG.nextInt(136);
            int a = (int) ((18 + RNG.nextInt(40)) * fade);
            graphics.fill(x, y, x + 1, y + 1, (a << 24) | (v << 16) | (v << 8) | v);
        }
        // Now and then a band of it rolls down the screen.
        int band = (int) ((mc.player.tickCount * 3L) % (height + 40)) - 20;
        graphics.fill(0, band, width, band + 2, ((int) (14 * fade) << 24) | 0xC8C8D2);
    }
}
