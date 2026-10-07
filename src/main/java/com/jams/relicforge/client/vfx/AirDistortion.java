package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.AirWave;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import team.lodestar.lodestone.systems.postprocess.DynamicShaderFxInstance;
import team.lodestar.lodestone.systems.postprocess.MultiInstancePostProcessor;
import team.lodestar.lodestone.systems.postprocess.PostProcessHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Bent-air shockwaves (rf79): a screen pass that bends what is seen through the shell of a blast,
 * and along the ground where it sweeps. Lodestone runs it after the level is drawn (before the hand),
 * with a copy of the depth buffer so a wave behind a wall stays hidden. Timing in {@link AirWave};
 * the shader is shaders/program/air_distortion.fsh. Client only; off with a shader pack in use or
 * when screenDistortion is off.
 */
public final class AirDistortion extends MultiInstancePostProcessor<AirDistortion.Wave> {
    public static final AirDistortion INSTANCE = new AirDistortion();

    private static final int MAX_WAVES = 16;
    private static final int FLOATS_PER_WAVE = 8;
    /** Waves further than this from the camera aren't worth a screen pass. */
    private static final double RANGE = 96;

    private final List<Wave> live = new ArrayList<>();

    private AirDistortion() {}

    /** Called once from client setup. */
    public static void register() {
        PostProcessHandler.addInstance(INSTANCE);
    }

    /**
     * A wave of {@code radius} blocks from {@code centre}. {@code strength} 1 is a full force blast;
     * {@code ground} adds the sweep along the surface for blasts that hit the ground.
     */
    public static void wave(Vec3 centre, float radius, float strength, boolean ground) {
        float s = strength * (float) ClientConfig.screenEffects();
        if (s <= 0 || !ClientConfig.screenDistortion() || shaderPackInUse()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(centre) > RANGE * RANGE) return;
        INSTANCE.live.removeIf(Wave::isRemoved);
        if (INSTANCE.live.size() >= MAX_WAVES) return;
        Wave w = new Wave(centre, radius, s, ground);
        if (INSTANCE.addFxInstance(w) != null) INSTANCE.live.add(w);
    }

    @Override
    public ResourceLocation getPostChainLocation() {
        return new ResourceLocation(RelicForge.MODID, "air_distortion");
    }

    @Override
    protected int getMaxInstances() {
        return MAX_WAVES;
    }

    @Override
    protected int getDataSizePerInstance() {
        return FLOATS_PER_WAVE;
    }

    @Override
    public void beforeProcess(PoseStack viewModelStack) {
        camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        super.beforeProcess(viewModelStack);
        if (effects != null && effects.length > 0) setDataBufferUniform(effects[0], "DataBuffer", "InstanceCount");
    }

    @Override
    public void afterProcess() {}

    /** Camera position this frame: waves are sent relative to it, so floats keep their precision far from spawn. */
    private static Vec3 camera = Vec3.ZERO;

    private static Boolean irisPresent;

    /** Oculus draws the world its own way and screen passes like this one go wrong under it, so we stand down. */
    private static boolean shaderPackInUse() {
        if (irisPresent == null) irisPresent = ModList.get() != null && ModList.get().isLoaded("oculus");
        if (!irisPresent) return false;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object iris = api.getMethod("getInstance").invoke(null);
            return (Boolean) api.getMethod("isShaderPackInUse").invoke(iris);
        } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
            return true;
        }
    }

    public static final class Wave extends DynamicShaderFxInstance {
        private final Vec3 centre;
        private final float radius, strength;
        private final boolean ground;

        Wave(Vec3 centre, float radius, float strength, boolean ground) {
            this.centre = centre;
            this.radius = radius;
            this.strength = strength;
            this.ground = ground;
        }

        @Override
        public void writeDataToBuffer(BiConsumer<Integer, Float> buffer) {
            float age = getTime() * 20f;
            if (AirWave.done(age, radius)) remove();
            buffer.accept(0, (float) (centre.x - camera.x));
            buffer.accept(1, (float) (centre.y - camera.y));
            buffer.accept(2, (float) (centre.z - camera.z));
            buffer.accept(3, AirWave.radius(age, radius));
            buffer.accept(4, AirWave.thickness(age, radius));
            buffer.accept(5, AirWave.strength(age, radius, strength));
            buffer.accept(6, ground ? 1f : 0f);
            buffer.accept(7, 0f);
        }
    }
}
