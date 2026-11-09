package net.createmod.ponder.api.scene;

import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.TextElementBuilder;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface OverlayInstructions {
	TextElementBuilder showText(int duration);

	void showOutline(PonderPalette color, Object slot, Selection selection, int duration);

	net.createmod.ponder.api.element.InputElementBuilder showControls(net.minecraft.world.phys.Vec3 sceneSpace, net.createmod.catnip.math.Pointing direction, int duration);
}
