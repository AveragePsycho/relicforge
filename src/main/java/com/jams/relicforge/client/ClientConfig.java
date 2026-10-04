package com.jams.relicforge.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client-only settings, in config/relicforge-client.toml. */
public final class ClientConfig {
    private ClientConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.DoubleValue VFX_DENSITY = BUILDER
            .comment("Multiplier on relic particle counts. Lower it if big fights get heavy; raise it for more spectacle.",
                    "Stacks with the vanilla Particles video setting. Area borders never drop below a readable minimum.")
            .defineInRange("vfxDensity", 1.0, 0.1, 3.0);

    public static final ForgeConfigSpec.DoubleValue SCREEN_EFFECTS = BUILDER
            .comment("Strength of camera shake and screen flashes from relic powers. 0 turns them off.")
            .defineInRange("screenEffects", 1.0, 0.0, 2.0);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    public static double screenEffects() {
        try {
            return SCREEN_EFFECTS.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    /** Safe to call any time; falls back to 1 before the config has loaded. */
    public static double vfxDensity() {
        try {
            return VFX_DENSITY.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }
}
