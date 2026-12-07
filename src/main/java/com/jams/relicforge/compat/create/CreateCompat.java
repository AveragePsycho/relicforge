package com.jams.relicforge.compat.create;

import com.jams.relicforge.RelicForge;
import net.minecraftforge.fml.ModList;

/**
 * Create integration (design: "Create integration design (1.20.1)", Jams 2026-12-05). Optional: nothing here runs, and no
 * Create class is loaded, unless Create is installed. Every other class in this package may name Create types; this one
 * never does, so the mod loads without Create.
 * <p>
 * Built so far: step A, carved blocks stay put ({@link CreateMovement}); layer 2, the Mana Governor's shaft
 * ({@link CreateKinetics}).
 */
public final class CreateCompat {
    private CreateCompat() {}

    public static final String MODID = "create";

    private static boolean on;

    /** Whether Create is installed and the hooks registered. */
    public static boolean on() {
        return on;
    }

    /** Whether Create is installed (safe before setup, e.g. while registering). */
    public static boolean installed() {
        return ModList.get() != null && ModList.get().isLoaded(MODID);
    }

    /**
     * Called from the mod's constructor: registers the blocks that extend Create's classes, only when Create is there.
     */
    public static void registries(net.minecraftforge.eventbus.api.IEventBus modBus) {
        if (installed()) CreateKinetics.register(modBus);
    }

    /** Called once at common setup (on the main thread). */
    public static void init() {
        if (!installed()) return;
        try {
            CreateMovement.register();
            CreateKinetics.hook();
            on = true;
            RelicForge.LOGGER.info("Create found: Relicforge's Create hooks are on");
        } catch (RuntimeException | LinkageError ex) {
            RelicForge.LOGGER.warn("Create: no Relicforge hooks ({})", ex.toString()); // a Create we don't match
        }
    }
}
