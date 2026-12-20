package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Whether a shader pack is drawing the world just now (Oculus, or OptiFine's shaders), reached by reflection so
 * neither is needed to build or run. A pack draws the world its own way: screen passes go wrong under it, and the
 * sky's flat-coloured geometry is replaced by the pack's own sky (see {@code indoorSkyUnderShaders}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ShaderPacks {
    private ShaderPacks() {}

    private static boolean looked, irisWithoutApi;
    private static Object iris;
    private static Method irisInUse, irisShadowPass;
    private static Field optifineLoaded;

    /** One empty argument array (a bare invoke(iris) makes a new one each call, every frame). */
    private static final Object[] NO_ARGS = new Object[0];

    public static boolean inUse() {
        if (!looked) look();
        if (irisWithoutApi) return true; // Oculus is there but can't say: assume the worst
        if (irisInUse != null) {
            try {
                return (Boolean) irisInUse.invoke(iris, NO_ARGS);
            } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
                return true; // Oculus is there but won't say: assume the worst
            }
        }
        if (optifineLoaded != null) {
            try {
                return optifineLoaded.getBoolean(null);
            } catch (ReflectiveOperationException | LinkageError e) {
                return false;
            }
        }
        return false;
    }

    /**
     * Whether Oculus is drawing its shadow pass just now: the level's render stages run again for it, and flat
     * decals (glowing cuts and the like) cast no shadow worth the second draw (rf358).
     */
    public static boolean inShadowPass() {
        if (!looked) look();
        if (irisShadowPass == null) return false;
        try {
            return (Boolean) irisShadowPass.invoke(iris, NO_ARGS);
        } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
            return false;
        }
    }

    private static MultiBufferSource.BufferSource ownBuffers;

    /**
     * Where a level-stage renderer should put its geometry (rf395). Under a shader pack Oculus swaps the shared buffer
     * source for its own batching one, whose {@code endBatch(type)} does nothing: what was drawn waits for Oculus's one
     * flush, at the start of the translucent pass. Anything drawn after that (AFTER_TRANSLUCENT_BLOCKS, AFTER_PARTICLES)
     * sat there until the next frame and was drawn with that frame's camera, a frame behind as you turn; anything
     * before it waited on whatever flushed next. Under a pack this hands out a buffer source of our own, so
     * {@code endBatch(type)} draws right there, in the stage and frame it was meant for. Without a pack it is the shared
     * one, as before.
     */
    public static MultiBufferSource.BufferSource levelBuffers() {
        if (!inUse()) return Minecraft.getInstance().renderBuffers().bufferSource();
        if (ownBuffers == null) ownBuffers = MultiBufferSource.immediate(new BufferBuilder(1 << 16));
        return ownBuffers;
    }

    /**
     * Draws whatever a level-stage renderer left in our own buffers before the stage is over (rf483): a renderer that
     * only ends some of its types, or none, would otherwise carry them into the next frame, the very lag
     * {@link #levelBuffers()} is there to stop. Under a pack Oculus also moves view bobbing out of the projection and
     * into the stage's pose stack, so geometry drawn a frame late doesn't just trail the camera, it bobs out of step
     * with the ground it sits on.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void flushStage(RenderLevelStageEvent event) {
        if (ownBuffers != null) ownBuffers.endBatch();
    }

    private static void look() {
        ModList mods = ModList.get();
        if (mods == null) return; // too early to tell: ask again next time
        looked = true;
        if (mods.isLoaded("oculus") || mods.isLoaded("iris")) {
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                iris = api.getMethod("getInstance").invoke(null);
                irisInUse = api.getMethod("isShaderPackInUse");
                try {
                    irisShadowPass = api.getMethod("isRenderingShadowPass");
                } catch (NoSuchMethodException e) {
                    irisShadowPass = null;
                }
            } catch (ReflectiveOperationException | LinkageError e) {
                irisWithoutApi = true;
            }
            return;
        }
        try {
            optifineLoaded = Class.forName("net.optifine.shaders.Shaders").getField("shaderPackLoaded");
        } catch (ReflectiveOperationException | LinkageError e) {
            optifineLoaded = null;
        }
    }
}
