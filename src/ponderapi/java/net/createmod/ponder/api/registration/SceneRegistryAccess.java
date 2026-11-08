package net.createmod.ponder.api.registration;

import net.minecraft.resources.ResourceLocation;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface SceneRegistryAccess {
	boolean doScenesExistForId(ResourceLocation id);

	java.util.List<net.createmod.ponder.foundation.PonderScene> compile(ResourceLocation id);
}
