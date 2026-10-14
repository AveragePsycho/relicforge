package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import team.lodestar.lodestone.systems.postprocess.DynamicShaderFxInstance;
import team.lodestar.lodestone.systems.postprocess.MultiInstancePostProcessor;
import team.lodestar.lodestone.systems.postprocess.PostProcessHandler;

import java.util.function.BiConsumer;

/**
 * The screen pass behind stopped time (rf124, {@link StillTimeFx}): inside a field the world turns grey
 * (inverted for a moment first when the world stops) and the field's edge bends the air as it sweeps
 * out. Shader shaders/program/still_time.fsh. Off with a shader pack in use or with screenDistortion off;
 * the freezing itself doesn't need it.
 */
public final class StillTimeShader extends MultiInstancePostProcessor<StillTimeShader.Instance> {
    public static final StillTimeShader INSTANCE = new StillTimeShader();

    private static final int MAX = 8;
    private static Vec3 camera = Vec3.ZERO;

    private StillTimeShader() {}

    public static void register() {
        PostProcessHandler.addInstance(INSTANCE);
    }

    static void add(StillTimeFx.Field field) {
        if (!ClientConfig.screenDistortion() || ClientConfig.screenEffects() <= 0 || com.jams.relicforge.client.ShaderPacks.inUse()) return;
        INSTANCE.addFxInstance(new Instance(field));
    }

    @Override
    public ResourceLocation getPostChainLocation() {
        return new ResourceLocation(RelicForge.MODID, "still_time");
    }

    @Override
    protected int getMaxInstances() {
        return MAX;
    }

    @Override
    protected int getDataSizePerInstance() {
        return 8;
    }

    @Override
    public void beforeProcess(PoseStack viewModelStack) {
        camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        super.beforeProcess(viewModelStack);
        if (effects != null && effects.length > 0) setDataBufferUniform(effects[0], "DataBuffer", "InstanceCount");
    }

    @Override
    public void afterProcess() {}

    public static final class Instance extends DynamicShaderFxInstance {
        private final StillTimeFx.Field field;

        Instance(StillTimeFx.Field field) {
            this.field = field;
        }

        @Override
        public void writeDataToBuffer(BiConsumer<Integer, Float> buffer) {
            Minecraft mc = Minecraft.getInstance();
            float now = mc.level == null ? 0 : mc.level.getGameTime() + mc.getFrameTime();
            StillTimeFx.Look look = field.look(now);
            if (look == null) {
                remove();
                look = StillTimeFx.Look.NONE;
            }
            buffer.accept(0, (float) (field.centre.x - camera.x));
            buffer.accept(1, (float) (field.centre.y - camera.y));
            buffer.accept(2, (float) (field.centre.z - camera.z));
            buffer.accept(3, look.radius());
            buffer.accept(4, look.width());
            buffer.accept(5, look.grey());
            buffer.accept(6, look.invert());
            buffer.accept(7, look.ripple());
        }
    }
}
