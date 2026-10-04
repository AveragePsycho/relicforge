package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import team.lodestar.lodestone.handlers.ScreenshakeHandler;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.screenshake.ScreenshakeInstance;

/**
 * Screen-space feedback: camera shake and a tinted vignette flash, scaled by how strong the
 * power is and how close the local player is to it. Both respect the screenEffects setting.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ScreenFx {
    private ScreenFx() {}

    private static final ResourceLocation VIGNETTE = RelicForge.id("textures/vfx/vignette.png");

    private static int flashColor;
    private static float flashStrength;
    private static long flashStart;
    private static int flashTicks = 1;

    /**
     * A power went off at {@code at}. Shake and flash fall off linearly to nothing at {@code range}.
     *
     * @param power 0..1-ish: 0.2 for a bolt impact, 0.5 for an eruption, 1 for a domain or overcharge
     */
    public static void impact(Vec3 at, int color, float power, double range) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        double d = player.getEyePosition().distanceTo(at);
        if (d > range) return;
        float falloff = (float) (1 - d / range);
        shake(power * falloff, 6 + (int) (power * 10));
        if (power * falloff > 0.15f) flash(color, Math.min(0.85f, power * falloff), 8 + (int) (power * 8));
    }

    public static void shake(float intensity, int duration) {
        float scale = (float) ClientConfig.screenEffects();
        if (intensity * scale < 0.02f) return;
        ScreenshakeHandler.addScreenshake(new ScreenshakeInstance(duration)
                .setIntensity(Math.min(1.2f, intensity * scale * 0.9f), 0f).setEasing(Easing.EXPO_OUT));
    }

    /** A tinted flash around the screen edges. The stronger of overlapping flashes wins. */
    public static void flash(int color, float strength, int ticks) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        float s = strength * (float) ClientConfig.screenEffects();
        if (s <= current(level.getGameTime())) {
            return;
        }
        flashColor = color;
        flashStrength = s;
        flashStart = level.getGameTime();
        flashTicks = Math.max(1, ticks);
    }

    private static float current(float now) {
        float t = (now - flashStart) / flashTicks;
        if (t >= 1 || t < 0) return 0;
        return flashStrength * (1 - t) * (1 - t);
    }

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("relic_flash", ScreenFx::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        var level = Minecraft.getInstance().level;
        if (level == null || flashStrength <= 0) return;
        float a = current(level.getGameTime() + partialTick);
        if (a <= 0.005f) return;
        float r = ((flashColor >> 16) & 0xFF) / 255f, gr = ((flashColor >> 8) & 0xFF) / 255f, b = (flashColor & 0xFF) / 255f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(r, gr, b, Mth.clamp(a, 0, 1));
        g.blit(VIGNETTE, 0, 0, width, height, 0, 0, 256, 256, 256, 256);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        // The strongest flashes wash the whole view briefly.
        if (a > 0.4f) g.fill(0, 0, width, height, ((int) ((a - 0.4f) * 0.35f * 255) << 24) | (flashColor & 0xFFFFFF));
        RenderSystem.disableBlend();
    }
}
