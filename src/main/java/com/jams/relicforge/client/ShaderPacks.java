package com.jams.relicforge.client;

import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Whether a shader pack is drawing the world just now (Oculus, or OptiFine's shaders), reached by reflection so
 * neither is needed to build or run. A pack draws the world its own way: screen passes go wrong under it, and the
 * sky's flat-coloured geometry is replaced by the pack's own sky (see {@code indoorSkyUnderShaders}).
 */
public final class ShaderPacks {
    private ShaderPacks() {}

    private static boolean looked, irisWithoutApi;
    private static Object iris;
    private static Method irisInUse, irisShadowPass;
    private static Field optifineLoaded;

    public static boolean inUse() {
        if (!looked) look();
        if (irisWithoutApi) return true; // Oculus is there but can't say: assume the worst
        if (irisInUse != null) {
            try {
                return (Boolean) irisInUse.invoke(iris);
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
            return (Boolean) irisShadowPass.invoke(iris);
        } catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
            return false;
        }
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
