package com.jams.relicforge.compat;

import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.Selection;

/** Hooks other integrations fill in for the Ponder scenes (only Create's scene builder can turn a shaft). */
public final class PonderHooks {
    private PonderHooks() {}

    public interface Spinner {
        void spin(SceneBuilder scene, Selection at, float rpm);
    }

    /** Set by the Create integration's client side when Create is installed. */
    public static Spinner spinner;

    /** Whether a scene can be played here: one holding Create's blocks needs Create. */
    public static boolean playable(com.jams.relicforge.core.guide.demo.BuildDemo demo) {
        if (com.jams.relicforge.compat.create.CreateCompat.installed()) return true;
        if (demo.tag().equals(com.jams.relicforge.core.guide.demo.AwlDemo.GEARS)) return false;
        for (var b : demo.blocks()) if (b.id().startsWith("create:")) return false;
        return true;
    }
}
