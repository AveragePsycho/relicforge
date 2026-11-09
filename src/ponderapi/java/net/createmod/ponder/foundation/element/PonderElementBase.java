package net.createmod.ponder.foundation.element;

import net.createmod.ponder.api.element.PonderElement;

/** Compile-only stand-in (src/ponderapi/README.md). */
public abstract class PonderElementBase implements PonderElement {
	@Override
	public boolean isVisible() {
		return true;
	}

	@Override
	public void setVisible(boolean visible) {}
}
