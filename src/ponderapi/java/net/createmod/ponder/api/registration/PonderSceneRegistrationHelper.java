package net.createmod.ponder.api.registration;

import net.createmod.ponder.api.scene.PonderStoryBoard;
import net.minecraft.resources.ResourceLocation;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface PonderSceneRegistrationHelper<T> {
	StoryBoardEntry addStoryBoard(T component, ResourceLocation schematicLocation, PonderStoryBoard storyBoard, ResourceLocation... tags);

	MultiSceneBuilder forComponents(Iterable<? extends T> components);
}
