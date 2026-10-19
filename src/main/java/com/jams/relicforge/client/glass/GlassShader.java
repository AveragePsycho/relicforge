package com.jams.relicforge.client.glass;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.resources.ResourceLocation;
import team.lodestar.lodestone.systems.postprocess.PostProcessHandler;
import team.lodestar.lodestone.systems.postprocess.PostProcessor;

/**
 * The world as seen from behind the glass (Looking-Glass): flipped left to right (unless lookingGlassFlip is off),
 * drained to silver, its rim frosted. Fades in and out over half a second as you step through. Shader
 * shaders/program/looking_glass.fsh. Unlike the distortion passes it ignores screenDistortion: being in the glass
 * changes what you can do, so you should see that you're there. It still stands down under a shader pack.
 */
public final class GlassShader extends PostProcessor {
    public static final GlassShader INSTANCE = new GlassShader();
    /** Strength gained or lost a frame-tick. */
    private static final float FADE = 0.1f;
    private float strength, last;

    private GlassShader() {}

    public static void register() {
        PostProcessHandler.addInstance(INSTANCE);
    }

    /** Called each client tick: towards 1 while the local player is in the glass, towards 0 otherwise. */
    static void tick(boolean in) {
        INSTANCE.last = INSTANCE.strength;
        INSTANCE.strength = Math.max(0, Math.min(1, INSTANCE.strength + (in ? FADE : -FADE)));
        boolean on = INSTANCE.strength > 0 && !com.jams.relicforge.client.ShaderPacks.inUse();
        if (on != INSTANCE.isActive()) INSTANCE.setActive(on);
    }

    @Override
    public ResourceLocation getPostChainLocation() {
        return new ResourceLocation(RelicForge.MODID, "looking_glass");
    }

    @Override
    public void beforeProcess(PoseStack viewModelStack) {
        if (effects == null) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = mc.getFrameTime();
        float s = last + (strength - last) * partial;
        float time = mc.level == null ? 0 : (mc.level.getGameTime() + partial) / 20f;
        for (EffectInstance e : effects) {
            e.safeGetUniform("Strength").set(s);
            e.safeGetUniform("Flip").set(ClientConfig.lookingGlassFlip() ? 1f : 0f);
            e.safeGetUniform("GlassTime").set(time);
        }
    }

    @Override
    public void afterProcess() {}
}
