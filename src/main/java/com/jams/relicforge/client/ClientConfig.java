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

    public static final ForgeConfigSpec.BooleanValue PHYSICAL_VFX = BUILDER
            .comment("Relic impacts throw real chunks of the ground that bounce and settle, and heavy hits heave the turf.",
                    "Turn off to keep only the particle debris.")
            .define("physicalVfx", true);

    public static final ForgeConfigSpec.BooleanValue SCREEN_DISTORTION = BUILDER
            .comment("Force blasts and heavy shockwaves bend the air, warping what you see through them.",
                    "Stands down on its own while a shader pack is in use. Turn off if it misbehaves with other screen mods.")
            .define("screenDistortion", true);

    public static final ForgeConfigSpec.DoubleValue SCREEN_EFFECTS = BUILDER
            .comment("Strength of camera shake and screen flashes from relic powers. 0 turns them off.")
            .defineInRange("screenEffects", 1.0, 0.0, 2.0);

    public static final ForgeConfigSpec.DoubleValue FORGE_WINDOW = BUILDER
            .comment("Accessibility: widens every forge workshop minigame's timing window and target (1 = as designed, 2 = twice as forgiving).")
            .defineInRange("forgeWindow", 1.0, 1.0, 2.0);

    public static final ForgeConfigSpec.BooleanValue FORGE_SKIP = BUILDER
            .comment("Accessibility: show a Skip button on the forge workshop's minigames. Skipping finishes the work at once with a fixed Plain result.")
            .define("forgeSkip", false);

    public static final ForgeConfigSpec.BooleanValue SHOW_OWN_STACKS = BUILDER
            .comment("Show the blessings and afflictions stacking on you, above the relic panel.")
            .define("showOwnStacks", true);

    public static final ForgeConfigSpec.BooleanValue SHOW_CREATURE_STACKS = BUILDER
            .comment("Show what is stacking on other creatures over their heads. Look straight at one for the details.")
            .define("showCreatureStacks", true);

    public static final ForgeConfigSpec.IntValue CREATURE_STACK_RANGE = BUILDER
            .comment("How far away (blocks) creatures still show their stacks.")
            .defineInRange("creatureStackRange", 24, 4, 64);

    public static final ForgeConfigSpec.BooleanValue INDOOR_SKY = BUILDER
            .comment("The overworld stands inside a superstructure: a vast dome tiled with screens that pretend to be the sky and get",
                    "it slightly wrong, and the structure's wall rising from fog on the horizon. Purely visual. Turn off for the vanilla sky.",
                    "/skyscreen glitch|repair|refresh shows the screens' slips on demand.")
            .define("indoorSky", true);

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    public static boolean indoorSky() {
        try {
            return INDOOR_SKY.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean physicalVfx() {
        try {
            return PHYSICAL_VFX.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean screenDistortion() {
        try {
            return SCREEN_DISTORTION.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean showOwnStacks() {
        try {
            return SHOW_OWN_STACKS.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static boolean showCreatureStacks() {
        try {
            return SHOW_CREATURE_STACKS.get();
        } catch (IllegalStateException notLoadedYet) {
            return true;
        }
    }

    public static int creatureStackRange() {
        try {
            return CREATURE_STACK_RANGE.get();
        } catch (IllegalStateException notLoadedYet) {
            return 24;
        }
    }

    public static double forgeWindow() {
        try {
            return FORGE_WINDOW.get();
        } catch (IllegalStateException notLoadedYet) {
            return 1.0;
        }
    }

    public static boolean forgeSkip() {
        try {
            return FORGE_SKIP.get();
        } catch (IllegalStateException notLoadedYet) {
            return false;
        }
    }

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
