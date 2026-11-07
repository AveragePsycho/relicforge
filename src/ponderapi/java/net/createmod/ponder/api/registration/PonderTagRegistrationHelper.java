package net.createmod.ponder.api.registration;

import net.minecraft.resources.ResourceLocation;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface PonderTagRegistrationHelper<T> {
	TagBuilder registerTag(String id);

	MultiTagBuilder.Tag<T> addToTag(ResourceLocation tag);
}
