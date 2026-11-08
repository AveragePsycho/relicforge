package net.createmod.ponder.api.scene;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface SceneBuilder {
	OverlayInstructions overlay();

	WorldInstructions world();

	EffectInstructions effects();

	void title(String sceneId, String title);

	void configureBasePlate(int xOffset, int zOffset, int basePlateSize);

	void scaleSceneView(float factor);

	void showBasePlate();

	void idle(int ticks);

	void markAsFinished();

	void rotateCameraY(float degrees);

	void addInstruction(java.util.function.Consumer<net.createmod.ponder.foundation.PonderScene> callback);
}
