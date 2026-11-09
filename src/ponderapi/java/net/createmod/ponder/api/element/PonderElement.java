package net.createmod.ponder.api.element;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface PonderElement {
	default void tick(net.createmod.ponder.foundation.PonderScene scene) {}

	default void reset(net.createmod.ponder.foundation.PonderScene scene) {}

	boolean isVisible();

	void setVisible(boolean visible);
}
