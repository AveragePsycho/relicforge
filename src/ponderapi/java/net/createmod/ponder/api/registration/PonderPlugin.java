package net.createmod.ponder.api.registration;

import net.minecraft.resources.ResourceLocation;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface PonderPlugin {
	String getModId();

	default void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {}

	default void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {}
}
